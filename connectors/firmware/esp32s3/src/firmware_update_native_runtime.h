#pragma once
// The native update image is a separate boot mode. No discovery, CAN,
// Bluetooth, Wi-Fi or ECU service is started in this mode.
#if defined(CD_SECURE_USB_UPDATE) || defined(CD_INTEGRITY_USB_UPDATE)
#include "firmware_update_secure_esp32.h"
#include <Arduino.h>
#include <driver/gpio.h>
#include <driver/usb_serial_jtag.h>
#include <nvs.h>
#include <memory>
#include <new>
#include <sdkconfig.h>

namespace cd::firmware_update {
class NativeUpdateUsb final:public PhysicalUpdateUsb {
    gpio_num_t isolation_;
    bool installed_{},closed_{};
public:
    explicit NativeUpdateUsb(gpio_num_t isolation):isolation_(isolation){}
    NativeUpdateUsb(const NativeUpdateUsb&)=delete;
    NativeUpdateUsb& operator=(const NativeUpdateUsb&)=delete;
    ~NativeUpdateUsb()override{close();}
    bool begin(){
        // The selected board profile MUST wire this input to an independent
        // USB-exclusive / vehicle-isolated hardware interlock. A floating,
        // unspecified or inaccessible input must not admit an update.
        if(installed_||closed_||!GPIO_IS_VALID_GPIO(isolation_)||
           isolation_==GPIO_NUM_19||isolation_==GPIO_NUM_20)return false;
        gpio_config_t config{};
        config.pin_bit_mask=std::uint64_t{1}<<static_cast<unsigned>(isolation_);
        config.mode=GPIO_MODE_INPUT;
        config.pull_down_en=GPIO_PULLDOWN_ENABLE;
        config.pull_up_en=GPIO_PULLUP_DISABLE;
        config.intr_type=GPIO_INTR_DISABLE;
        if(gpio_config(&config)!=ESP_OK||!gpio_get_level(isolation_))return false;
        usb_serial_jtag_driver_config_t usb{};
        usb.rx_buffer_size=2048;usb.tx_buffer_size=2048;
        if(usb_serial_jtag_driver_install(&usb)!=ESP_OK)return false;
        installed_=true;
        if(!exclusive_isolated_usb()){close();return false;}
        return true;
    }
    bool exclusive_isolated_usb()const override{
        return installed_&&!closed_&&gpio_get_level(isolation_)==1;
    }
    Read read(std::uint8_t& byte)override{
        if(!exclusive_isolated_usb())return Read::disconnected;
        const auto n=usb_serial_jtag_read_bytes(&byte,1,0);
        if(!exclusive_isolated_usb())return Read::disconnected;
        return n==1?Read::byte:n==0?Read::empty:Read::fault;
    }
    bool write_all(const std::uint8_t* bytes,std::size_t size)override{
        if(!bytes||!size||size>auth::max_packet||!exclusive_isolated_usb())return false;
        const auto start=millis();
        for(std::size_t offset=0;offset<size;){
            if(!exclusive_isolated_usb()||std::uint32_t(millis()-start)>=1000u)return false;
            const auto n=std::min<std::size_t>(64,size-offset);
            // Do not retry a partially accepted or ambiguous transport write.
            if(usb_serial_jtag_write_bytes(bytes+offset,n,pdMS_TO_TICKS(20))!=static_cast<int>(n))
                return false;
            offset+=n;
        }
        return exclusive_isolated_usb();
    }
    void close()override{
        if(closed_)return;
        closed_=true;
        if(installed_){(void)usb_serial_jtag_driver_uninstall();installed_=false;}
    }
};

// Independent factory provision; this code neither generates keys nor
// writes the provisioning namespace. No Firebase or discovery descriptor
// is consulted. The private credential is erased after composition.
struct NativeUpdateProvision {
    Board board{};
    auth::Key credential{};
    Digest publisher_pin{};
    std::array<std::uint8_t,2048> publisher_der{};
    std::size_t der_size{};
    ~NativeUpdateProvision(){auth::clear(credential);}
    bool load(){
        nvs_handle_t handle{};
        if(nvs_open("cdu_provision",NVS_READONLY,&handle)!=ESP_OK)return false;
        auto exact=[&](const char* name,auto& dest){
            std::size_t size=dest.size();
            return nvs_get_blob(handle,name,dest.data(),&size)==ESP_OK&&size==dest.size();
        };
        der_size=publisher_der.size();
        const bool ok=exact("board",board)&&exact("credential",credential)&&exact("publisher_pin",publisher_pin)&&
            nvs_get_blob(handle,"publisher_der",publisher_der.data(),&der_size)==ESP_OK&&
            der_size>0&&der_size<=publisher_der.size();
        nvs_close(handle);
        return ok&&nonzero(board)&&nonzero(credential)&&nonzero(publisher_pin);
    }
};
class NativeUpdateRuntime {
    NativeUpdateUsb usb_;
    std::unique_ptr<Esp32SecureUpdate> session_;
    bool attempted_{};
public:
    explicit NativeUpdateRuntime(gpio_num_t isolation):usb_(isolation){}
    bool begin(std::uint32_t now){
        if(attempted_)return false;
        attempted_=true;
        NativeUpdateProvision provision{};
        Identity running{};
        if(!provision.load()||!load_running_slot_identity(provision.board,running))return false;
        // The publisher pin and cryptography must be operational before a
        // newly booted maintenance image is accepted. Do not mark a pending
        // image valid if the independently wired USB interlock is absent.
        Esp32PublisherSignature publisher(provision.publisher_der.data(),provision.der_size,
            provision.publisher_pin);
        auth::EspCrypto crypto;
        Nonce challenge{};auth::Tag tag{};
        if(!publisher.ready()||!crypto.random(challenge)||
           !crypto.mac(provision.credential,challenge.data(),challenge.size(),tag)||
           !nonzero(tag)||!usb_.begin())return false;
        auth::clear(tag);
        const auto* partition=esp_ota_get_running_partition();
        esp_ota_img_states_t status{};
        if(!partition||esp_ota_get_state_partition(partition,&status)!=ESP_OK){usb_.close();return false;}
        // Verify that a distinct, usable recovery/update slot exists before
        // acknowledging a pending boot. A partition count alone is not enough.
        const auto* alternate=esp_ota_get_next_update_partition(partition);
        if(!alternate||alternate->type!=ESP_PARTITION_TYPE_APP||
           alternate->subtype<ESP_PARTITION_SUBTYPE_APP_OTA_0||
           alternate->subtype>ESP_PARTITION_SUBTYPE_APP_OTA_15||
           alternate->address==partition->address||!alternate->size){
            usb_.close();return false;
        }
        if(status==ESP_OTA_IMG_PENDING_VERIFY){
#if defined(CONFIG_BOOTLOADER_APP_ROLLBACK_ENABLE) && CONFIG_BOOTLOADER_APP_ROLLBACK_ENABLE && \
    (!defined(CONFIG_BOOTLOADER_APP_ANTI_ROLLBACK) || !CONFIG_BOOTLOADER_APP_ANTI_ROLLBACK)
            // Dedicated update-only image: independently measured signed
            // image, trusted configuration, working crypto and USB driver.
            // Anti-rollback can burn secure-version eFuses; never invoke this
            // API in such a build without explicit provisioning approval.
            if(!usb_.exclusive_isolated_usb()||esp_ota_mark_app_valid_cancel_rollback()!=ESP_OK){
                usb_.close();return false;
            }
#else
            usb_.close();return false;
#endif
        }else if(status!=ESP_OTA_IMG_VALID){usb_.close();return false;}
        Esp32OtaMedium gate(running,usb_);
        if(!auth::valid(gate.identity())||!usb_.exclusive_isolated_usb()){usb_.close();return false;}
        // Allocate the bounded session on heap, not the Arduino loop stack.
        session_.reset(new(std::nothrow) Esp32SecureUpdate(usb_,provision.credential,
            provision.publisher_der.data(),provision.der_size,provision.publisher_pin,running,now));
        if(!session_){usb_.close();return false;}
        return usb_.exclusive_isolated_usb();
    }
    void poll(std::uint32_t now){
        if(!session_)return;
        const auto state=session_->poll(now);
        if(state==SecureUsbUpdateSession::State::closed||
           state==SecureUsbUpdateSession::State::activation_unconfirmed)session_.reset();
        // Acknowledged activation remains terminal until local manual restart;
        // this runtime does not automatically reset or rearm a transfer.
    }
};
}
#endif
