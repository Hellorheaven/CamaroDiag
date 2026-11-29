#include "firmware_update_esp32.h"
#include <esp_secure_boot.h>
#include <sdkconfig.h>
#include <mbedtls/md.h>
#include <algorithm>
#include <array>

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
bool Esp32OtaMedium::eligible()const{
#if defined(CONFIG_BOOTLOADER_APP_ROLLBACK_ENABLE) && CONFIG_BOOTLOADER_APP_ROLLBACK_ENABLE
    // The standard discovery build has no qualified secure boot/rollback
    // provisioning. Do not silently weaken this check to enable writes there.
    if(!esp_secure_boot_enabled()||!installed_.recovery_available||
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
