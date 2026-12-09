#include "firmware_update_esp32.h"
#include "firmware_update_secure_usb.h"
#include <esp_secure_boot.h>
#include <sdkconfig.h>
#include <mbedtls/md.h>
#include <algorithm>
#include <array>
#include <nvs.h>
#include <cstdio>

namespace cd::firmware_update {
namespace {
bool same(const esp_partition_t* a,const esp_partition_t* b){
    return a&&b&&a->address==b->address&&a->size==b->size&&
        a->type==b->type&&a->subtype==b->subtype;
}
bool application_slot(const esp_partition_t* p){
    return p&&p->type==ESP_PARTITION_TYPE_APP&&
        p->subtype>=ESP_PARTITION_SUBTYPE_APP_OTA_0&&p->subtype<=ESP_PARTITION_SUBTYPE_APP_OTA_15;
}
bool read_digest(const esp_partition_t* partition,std::uint32_t size,Digest& out){
    if(!partition||!size||size>partition->size)return false;
    mbedtls_md_context_t ctx;
    mbedtls_md_init(&ctx);
    const auto* info=mbedtls_md_info_from_type(MBEDTLS_MD_SHA256);
    bool ok=info&&mbedtls_md_setup(&ctx,info,0)==0&&mbedtls_md_starts(&ctx)==0;
    std::array<unsigned char,1024> bytes{};
    for(std::uint32_t off=0;ok&&off<size;){
        const auto n=std::min<std::uint32_t>(size-off,static_cast<std::uint32_t>(bytes.size()));
        ok=esp_partition_read(partition,off,bytes.data(),n)==ESP_OK&&mbedtls_md_update(&ctx,bytes.data(),n)==0;
        off+=n;
    }
    ok=ok&&mbedtls_md_finish(&ctx,out.data())==0;
    mbedtls_md_free(&ctx);
    if(!ok)out.fill(0);
    return ok;
}
}
namespace {
struct SlotRecord {
    std::uint32_t version{},bytes{};
    Digest digest{};
};
static_assert(sizeof(SlotRecord)==40,"Unexpected slot record layout");
bool slot_key(const esp_partition_t* p,char (&key)[12]){
    if(!application_slot(p))return false;
    return std::snprintf(key,sizeof(key),"slot%02x",static_cast<unsigned>(p->subtype))==6;
}
bool read_record(const esp_partition_t* p,SlotRecord& record){
    char key[12]{};
    if(!slot_key(p,key))return false;
    nvs_handle_t handle{};
    if(nvs_open("cdu_slots",NVS_READONLY,&handle)!=ESP_OK)return false;
    std::size_t n=sizeof(record);
    const auto status=nvs_get_blob(handle,key,&record,&n);
    nvs_close(handle);
    return status==ESP_OK&&n==sizeof(record)&&record.version&&record.bytes&&
        record.bytes<=p->size&&record.bytes<=max_image_bytes&&nonzero(record.digest);
}
}
bool load_running_slot_identity(const Board& board,Identity& out){
    out={};
    if(!nonzero(board)||!esp_secure_boot_enabled())return false;
    const auto* running=esp_ota_get_running_partition();
    if(!same(running,esp_ota_get_boot_partition())||esp_ota_get_app_partition_count()<2)return false;
    SlotRecord record{};
    Digest actual{};
    if(!read_record(running,record)||!read_digest(running,record.bytes,actual)||!equal(actual,record.digest))return false;
    out.board=board;
    out.version=record.version;
    out.running_digest=actual;
    // Recovery capability is still checked by Esp32OtaMedium against
    // actual bootloader configuration, active slot status and geometry.
    out.recovery_available=true;
    return true;
}
bool persist_verified_slot_identity(const esp_partition_t* target,const Manifest& manifest){
    char key[12]{};
    if(!slot_key(target,key)||same(target,esp_ota_get_running_partition())||
       !manifest.version||!manifest.image_bytes||manifest.image_bytes>target->size||
       manifest.image_bytes>max_image_bytes||!nonzero(manifest.digest))return false;
    SlotRecord record{manifest.version,manifest.image_bytes,manifest.digest};
    nvs_handle_t handle{};
    if(nvs_open("cdu_slots",NVS_READWRITE,&handle)!=ESP_OK)return false;
    const bool saved=nvs_set_blob(handle,key,&record,sizeof(record))==ESP_OK&&nvs_commit(handle)==ESP_OK;
    nvs_close(handle);
    SlotRecord reread{};
    return saved&&read_record(target,reread)&&reread.version==record.version&&
        reread.bytes==record.bytes&&equal(reread.digest,record.digest);
}
bool Esp32OtaMedium::eligible()const{
#if defined(CONFIG_BOOTLOADER_APP_ROLLBACK_ENABLE) && CONFIG_BOOTLOADER_APP_ROLLBACK_ENABLE
    // The standard discovery build has no qualified secure boot/rollback
    // provisioning. Do not silently weaken this check to enable writes there.
    if(!usb_.exclusive_isolated_usb()||!esp_secure_boot_enabled()||!installed_.recovery_available||
       !nonzero(installed_.board)||!installed_.version||!nonzero(installed_.running_digest))return false;
    const auto* running=esp_ota_get_running_partition();
    const auto* boot=esp_ota_get_boot_partition();
    if(!application_slot(running)||!same(running,boot)||esp_ota_get_app_partition_count()<2)return false;
    esp_ota_img_states_t state{};
    return esp_ota_get_state_partition(running,&state)==ESP_OK&&state==ESP_OTA_IMG_VALID;
#else
    return false;
#endif
}
Identity Esp32OtaMedium::identity(){
    auto id=installed_;
    id.inactive_capacity=0;
    id.recovery_available=false;
    if(!eligible())return id;
    const auto* running=esp_ota_get_running_partition();
    const auto* candidate=esp_ota_get_next_update_partition(running);
    if(!application_slot(candidate)||same(running,candidate))return id;
    id.inactive_capacity=std::min<std::uint32_t>(candidate->size,max_image_bytes);
    id.recovery_available=id.inactive_capacity>0;
    return id;
}
bool Esp32OtaMedium::begin(std::uint32_t size){
    if(opened_||verified_||activated_||!size||size>max_image_bytes||!eligible())return false;
    const auto* running=esp_ota_get_running_partition();
    target_=esp_ota_get_next_update_partition(running);
    if(!application_slot(target_)||same(running,target_)||size>target_->size){
        target_=nullptr;return false;
    }
    if(esp_ota_begin(target_,size,&handle_)!=ESP_OK){target_=nullptr;return false;}
    expected_=size;written_=0;opened_=true;return true;
}
bool Esp32OtaMedium::append(std::uint32_t offset,const std::uint8_t* data,std::size_t n){
    if(!opened_||verified_||!target_||!data||!n||n>block_bytes||
       offset!=written_||n>expected_-written_||!eligible())return false;
    if(esp_ota_write(handle_,data,n)!=ESP_OK)return false;
    written_+=static_cast<std::uint32_t>(n);
    return true;
}
bool Esp32OtaMedium::verify(std::uint32_t size,const Digest& digest){
    if(!opened_||!target_||size!=expected_||written_!=expected_||!nonzero(digest)||!eligible())return false;
    // esp_ota_end closes the handle on success AND failure. It validates the
    // ESP application image; secure boot also checks its boot signature.
    const auto result=esp_ota_end(handle_);
    opened_=false;handle_=0;
    if(result!=ESP_OK)return false;
    Digest actual{};
    if(!read_digest(target_,size,actual)||!equal(actual,digest))return false;
    verified_digest_=actual;verified_=true;return true;
}
bool Esp32OtaMedium::activate(const Manifest& m){
    if(opened_||!verified_||activated_||!target_||!eligible()||
       !equal(m.board,installed_.board)||m.version<=installed_.version||
       m.image_bytes!=expected_||!equal(m.digest,verified_digest_)||
       same(target_,esp_ota_get_running_partition()))return false;
    // Deliberately no esp_restart() here: the USB owner must deliver the ACK,
    // then orchestrate an authenticated reboot and validate the new identity.
    if(!persist_verified_slot_identity(target_,m)||!eligible())return false;
    if(esp_ota_set_boot_partition(target_)!=ESP_OK)return false;
    activated_=true;return true;
}
void Esp32OtaMedium::abort(){
    if(opened_){(void)esp_ota_abort(handle_);opened_=false;}
    handle_=0;
    // Never erase the running image or change boot selection on cancellation.
    target_=nullptr;expected_=written_=0;verified_=false;verified_digest_.fill(0);
}
}
