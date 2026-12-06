#pragma once
#include "firmware_update_wire.h"

namespace cd::firmware_update {
// USB security is a prerequisite of the byte transport. No unauthenticated
// CDC stream is implicitly admitted. The provider owns peer authentication,
// USB endpoint exclusivity and electrical/vehicle isolation.
class QualifiedUsb {
public:
    enum class Read { empty, byte, disconnected, fault };
    virtual ~QualifiedUsb()=default;
    virtual Admission admission()const=0;
    virtual Read read(std::uint8_t& value)=0;
    // A complete ACK must be delivered to the qualified USB transport. False
    // means the transfer is indeterminate; do not automatically reboot.
    virtual bool write_ack(const std::uint8_t*,std::size_t)=0;
    virtual void close()=0;
};
class UsbUpdatePump {
public:
    enum class State { active, closed, activation_acknowledged };
    static constexpr unsigned byte_budget=64;
    static constexpr std::uint32_t inactivity_ms=120000;
private:
    Session& session_;
    QualifiedUsb& link_;
    wire::Endpoint endpoint_;
    wire::Receiver receiver_;
    std::array<std::uint8_t,wire::header_bytes+12+wire::crc_bytes> reply_{};
    std::uint32_t last_activity_;
    State state_{State::active};
    bool link_closed_{};
    static bool allowed(const Admission& a){
        return a.route==Route::usb&&a.exclusive&&a.authenticated&&a.isolated_from_vehicle;
    }
    void close_link(){
        if(!link_closed_){link_closed_=true;link_.close();}
    }
    State fail(){endpoint_.close();close_link();state_=State::closed;return state_;}
public:
    UsbUpdatePump(Session& s,QualifiedUsb& l,std::uint32_t now):
        session_(s),link_(l),endpoint_(s),last_activity_(now){}
    ~UsbUpdatePump(){endpoint_.close();close_link();}
    UsbUpdatePump(const UsbUpdatePump&)=delete;
    UsbUpdatePump& operator=(const UsbUpdatePump&)=delete;
    State state()const{return state_;}
    State poll(std::uint32_t now){
        if(state_!=State::active)return state_;
        using Rx=wire::Receiver::State;
        if(!allowed(link_.admission())||std::uint32_t(now-last_activity_)>=inactivity_ms||
           receiver_.poll(now)==Rx::fault)return fail();
        for(unsigned i=0;i<byte_budget;++i){
            if(!allowed(link_.admission()))return fail();
            std::uint8_t b{};
            switch(link_.read(b)){
            case QualifiedUsb::Read::empty:return state_;
            case QualifiedUsb::Read::disconnected:
            case QualifiedUsb::Read::fault:return fail();
            case QualifiedUsb::Read::byte:break;
            }
            const auto status=receiver_.feed(b,now);
            if(status==Rx::fault)return fail();
            if(status!=Rx::ready)continue;
            const auto* f=receiver_.frame();
            if(!f)return fail();
            const auto n=endpoint_.dispatch(link_.admission(),*f,reply_.data(),reply_.size());
            if(!n||!allowed(link_.admission())||!link_.write_ack(reply_.data(),n)||!receiver_.consume())return fail();
            last_activity_=now;
            if(endpoint_.closed()){close_link();state_=State::closed;return state_;}
            // No automatic restart: only the independently authenticated
            // lifecycle may act on this status, after delivering the ACK.
            if(session_.phase()==Phase::awaiting_reboot){
                state_=State::activation_acknowledged;return state_;
            }
        }
        return state_;
    }
    void disconnect(){if(state_==State::active)(void)fail();else close_link();}
};
}
