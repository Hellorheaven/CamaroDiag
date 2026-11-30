#pragma once
#include <Arduino.h>
#include <optional>
#include "firmware_integrity_usb_runtime.h"

#if !defined(ARDUINO_USB_CDC_ON_BOOT) || !ARDUINO_USB_CDC_ON_BOOT || !defined(ARDUINO_USB_MODE) || ARDUINO_USB_MODE != 1
#error "The ESP32-S3 bench maintenance router requires native USB Serial/JTAG CDC"
#endif

namespace cd::firmware_integrity {
// This adapter is only for the current USB-only discovery/bench firmware.
// That firmware never initializes CAN, BLE, Wi-Fi, or vehicle transceivers.
// Isolation from vehicle wiring is explicitly confirmed by the operator;
// this class does not claim to measure electrical isolation. Do not reuse
// it unchanged in a vehicle-capable firmware.
class BenchUsb final:public cd::firmware_update::PhysicalUpdateUsb{
    std::array<std::uint8_t,3> prefix_{{'C','D','I'}};
    std::size_t cursor_{3};
    bool active_{};
public:
    void begin(){cursor_=0;active_=true;}
    bool exclusive_isolated_usb()const override{return active_;}
    Read read(std::uint8_t& value)override{
        if(!active_)return Read::disconnected;
        if(cursor_<prefix_.size()){value=prefix_[cursor_++];return Read::byte;}
        if(Serial.available()<=0)return Read::empty;
        const auto b=Serial.read();
        if(b<0)return Read::empty;
        value=static_cast<std::uint8_t>(b);return Read::byte;
    }
    bool write_all(const std::uint8_t* bytes,std::size_t size)override{
        return active_&&bytes&&size&&size<=wire::max_frame&&Serial.write(bytes,size)==size;
    }
    void close()override{active_=false;}
};
class BenchRouter {
    enum class Mode{undecided,discovery,maintenance};
    Mode mode_{Mode::undecided};
    BenchUsb usb_;
    std::optional<UsbRuntime> runtime_;
    std::array<std::uint8_t,3> prefix_{};
    std::size_t used_{};
    std::uint32_t started_{};
    template<class Deliver>void discovery(Deliver& deliver){
        mode_=Mode::discovery;
        for(std::size_t i=0;i<used_;++i)deliver(prefix_[i]);
        used_=0;
    }
public:
    // Only the first frame after a fresh boot can select maintenance. Once
    // either mode is selected, no mid-stream switch or vehicle fallback exists.
    template<class Deliver>void poll(std::uint32_t now,Deliver deliver){
        if(mode_==Mode::maintenance){runtime_->poll(now);return;}
        if(mode_==Mode::undecided&&used_&&std::uint32_t(now-started_)>=2000)discovery(deliver);
        constexpr std::array<std::uint8_t,3> magic{{'C','D','I'}};
        for(unsigned count=0;count<64&&Serial.available()>0;++count){
            const int read=Serial.read();
            if(read<0)break;
            const auto b=static_cast<std::uint8_t>(read);
            if(mode_==Mode::discovery){deliver(b);continue;}
            if(!used_)started_=now;
            prefix_[used_++]=b;
            if(b!=magic[used_-1]){discovery(deliver);continue;}
            if(used_==magic.size()){
                mode_=Mode::maintenance;usb_.begin();runtime_.emplace(usb_,now);
                runtime_->poll(now);return;
            }
        }
    }
};
}
