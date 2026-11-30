#pragma once
#include "firmware_integrity_wire.h"
#include "firmware_update_secure_usb.h"
#include <esp_ota_ops.h>
#include <esp_partition.h>
#include <mbedtls/md.h>

namespace cd::firmware_integrity {
// Dedicated maintenance runtime only. Does not require secure boot, keys,
// or a pre-provisioned NVS identity. Never writes bootloader or eFuses.
class Esp32Medium final:public Medium {
    cd::firmware_update::PhysicalUpdateUsb& usb_;
    const esp_partition_t* target_{};
    esp_ota_handle_t handle_{};
    std::uint32_t expected_{},written_{};
    bool opened_{},verified_{},activated_{};
    static bool ota(const esp_partition_t* p){
        return p&&p->type==ESP_PARTITION_TYPE_APP&&
            p->subtype>=ESP_PARTITION_SUBTYPE_APP_OTA_0&&p->subtype<=ESP_PARTITION_SUBTYPE_APP_OTA_15;
    }
    const esp_partition_t* candidate()const{
        if(!isolated_usb())return nullptr;
        const auto* running=esp_ota_get_running_partition();
        const auto* boot=esp_ota_get_boot_partition();
        if(!ota(running)||!boot||running->address!=boot->address||esp_ota_get_app_partition_count()<2)return nullptr;
        const auto* next=esp_ota_get_next_update_partition(running);
        return ota(next)&&next->address!=running->address?next:nullptr;
    }
public:
    explicit Esp32Medium(cd::firmware_update::PhysicalUpdateUsb& usb):usb_(usb){}
    ~Esp32Medium()override{abort();}
    bool isolated_usb()const override{return usb_.exclusive_isolated_usb();}
    std::uint32_t capacity()const override{
        const auto* p=candidate();return p?std::min<std::uint32_t>(p->size,max_image_bytes):0;
    }
    bool begin(std::uint32_t n)override{
        if(opened_||verified_||activated_||!n||n>capacity())return false;
        target_=candidate();
        if(!target_||esp_ota_begin(target_,n,&handle_)!=ESP_OK)return false;
        opened_=true;expected_=n;written_=0;return true;
    }
    bool append(std::uint32_t offset,const std::uint8_t* data,std::size_t n)override{
        if(!isolated_usb()||!opened_||offset!=written_||!data||!n||n>block_bytes||n>expected_-written_)return false;
        if(esp_ota_write(handle_,data,n)!=ESP_OK)return false;
        written_+=static_cast<std::uint32_t>(n);return isolated_usb();
    }
    bool verify(std::uint32_t n,const Digest& expected)override{
        if(!isolated_usb()||!opened_||!target_||n!=expected_||written_!=n)return false;
        const auto result=esp_ota_end(handle_);opened_=false;handle_=0;
        if(result!=ESP_OK)return false;
        mbedtls_md_context_t ctx;mbedtls_md_init(&ctx);
        const auto* info=mbedtls_md_info_from_type(MBEDTLS_MD_SHA256);
        bool ok=info&&mbedtls_md_setup(&ctx,info,0)==0&&mbedtls_md_starts(&ctx)==0;
        std::array<std::uint8_t,1024> bytes{};Digest actual{};
        for(std::uint32_t offset=0;ok&&offset<n;){
            const auto count=std::min<std::uint32_t>(n-offset,bytes.size());
            ok=isolated_usb()&&esp_partition_read(target_,offset,bytes.data(),count)==ESP_OK&&
                mbedtls_md_update(&ctx,bytes.data(),count)==0;
            offset+=count;
        }
        ok=ok&&mbedtls_md_finish(&ctx,actual.data())==0;mbedtls_md_free(&ctx);
        verified_=ok&&isolated_usb()&&equal(actual,expected);
        return verified_;
    }
    bool activate()override{
        const auto* p=candidate();
        if(!verified_||opened_||activated_||!p||!target_||p->address!=target_->address)return false;
        if(esp_ota_set_boot_partition(target_)!=ESP_OK)return false;
        activated_=true;return true; // no automatic reboot
    }
    void abort()override{
        if(opened_)(void)esp_ota_abort(handle_);
        opened_=false;handle_=0;target_=nullptr;verified_=false;expected_=written_=0;
    }
};
}
