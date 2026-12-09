#pragma once
#include "firmware_integrity_esp32.h"

namespace cd::firmware_integrity {
// Poll only the dedicated physical USB channel. No CDA handshake or keys.
// After any malformed frame or lost isolation, stop the transaction.
class UsbRuntime {
    cd::firmware_update::PhysicalUpdateUsb& usb_;
    Esp32Medium medium_;
    Session session_;
    wire::Endpoint endpoint_;
    std::array<std::uint8_t,wire::max_frame> input_{};
    std::array<std::uint8_t,wire::header_bytes+12+wire::crc_bytes> ack_{};
    std::size_t used_{},expected_{};
    std::uint32_t activity_{},started_{};
    bool closed_{};
    void stop(){
        if(closed_)return;
        closed_=true;endpoint_.close();usb_.close();
    }
public:
    explicit UsbRuntime(cd::firmware_update::PhysicalUpdateUsb& usb,std::uint32_t now):
        usb_(usb),medium_(usb),session_(medium_),endpoint_(session_),activity_(now){}
    ~UsbRuntime(){stop();}
    void poll(std::uint32_t now){
        if(closed_)return;
        if(!usb_.exclusive_isolated_usb()||std::uint32_t(now-activity_)>=120000||
            (used_&&std::uint32_t(now-started_)>=2000)){stop();return;}
        for(unsigned count=0;count<64;++count){
            std::uint8_t b{};
            using Read=cd::firmware_update::PhysicalUpdateUsb::Read;
            const auto read=usb_.read(b);
            if(read==Read::empty)return;
            if(read!=Read::byte||used_>=input_.size()){stop();return;}
            if(!used_)started_=now;
            input_[used_++]=b;
            if((used_==1&&b!='C')||(used_==2&&b!='D')||(used_==3&&b!='I')||
               (used_==4&&b!=1)){stop();return;}
            if(used_==wire::header_bytes){
                const auto n=wire::base::read16(input_.data()+10);
                if(n>wire::max_payload){stop();return;}
                expected_=wire::header_bytes+n+wire::crc_bytes;
            }
            if(!expected_||used_!=expected_)continue;
            wire::Frame frame{};
            if(!wire::decode(input_.data(),used_,frame)){stop();return;}
            const auto n=endpoint_.dispatch(frame,ack_.data(),ack_.size());
            if(!n||!usb_.exclusive_isolated_usb()||!usb_.write_all(ack_.data(),n)){stop();return;}
            used_=expected_=0;activity_=now;
            if(endpoint_.closed()){stop();return;}
        }
    }
};
}
