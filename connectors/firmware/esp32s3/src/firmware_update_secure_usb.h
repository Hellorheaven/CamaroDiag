#pragma once
#include "firmware_update_auth.h"
#include "firmware_update_trust.h"
#include <optional>

namespace cd::firmware_update {
class PhysicalUpdateUsb{
public:
    enum class Read{empty,byte,disconnected,fault};
    virtual ~PhysicalUpdateUsb()=default;
    // These properties must come from the device lifecycle, not a remote
    // command: exclusive native USB, vehicle power/transceivers isolated.
    virtual bool exclusive_isolated_usb()const=0;
    virtual Read read(std::uint8_t&)=0;
    virtual bool write_all(const std::uint8_t*,std::size_t)=0;
    virtual void close()=0;
};
// Recheck the physical interlock immediately before each medium operation,
// including after potentially expensive signature verification and nonce commit.
class IsolatedUpdateMedium final:public Medium{
    PhysicalUpdateUsb& usb_;Medium& medium_;
public:
    IsolatedUpdateMedium(PhysicalUpdateUsb& usb,Medium& medium):usb_(usb),medium_(medium){}
    Identity identity()override{
        if(!usb_.exclusive_isolated_usb())return {};
        const auto id=medium_.identity();return usb_.exclusive_isolated_usb()?id:Identity{};
    }
    bool begin(std::uint32_t n)override{return usb_.exclusive_isolated_usb()&&medium_.begin(n)&&usb_.exclusive_isolated_usb();}
    bool append(std::uint32_t off,const std::uint8_t* b,std::size_t n)override{
        return usb_.exclusive_isolated_usb()&&medium_.append(off,b,n)&&usb_.exclusive_isolated_usb();
    }
    bool verify(std::uint32_t n,const Digest& digest)override{
        return usb_.exclusive_isolated_usb()&&medium_.verify(n,digest)&&usb_.exclusive_isolated_usb();
    }
    // Activation changes boot selection. If the interlock is lost after that
    // operation, retain the fact of activation; the ACK path detects the loss.
    bool activate(const Manifest& m)override{return usb_.exclusive_isolated_usb()&&medium_.activate(m);}
    void abort()override{medium_.abort();}
};
// Bounded authenticated USB state machine. No update Session exists before
// mutual authentication; a bad frame or lost physical admission closes it.
class SecureUsbUpdateSession{
public:
    enum class State{hello,proof,transfer,activation_acknowledged,activation_unconfirmed,closed};
private:
    PhysicalUpdateUsb& usb_;
    auth::Crypto& crypto_;
    PublisherSignature& publisher_;
    NonceLedger& ledger_;
    IsolatedUpdateMedium medium_;
    auth::DeviceHandshake handshake_;
    std::optional<auth::Channel> channel_;
    std::optional<BoundManifestVerifier> verifier_;
    std::optional<Session> session_;
    std::optional<wire::Endpoint> endpoint_;
    std::array<std::uint8_t,auth::max_packet> input_{},output_{};
    std::array<std::uint8_t,wire::header_bytes+12+wire::crc_bytes> ack_{};
    std::size_t used_{},expected_{auth::hello_bytes};
    std::uint32_t activity_,packet_started_{};
    State state_{State::hello};
    bool closed_{};
    void retire_protocol(){
        if(endpoint_)endpoint_->close();
        endpoint_.reset();session_.reset();verifier_.reset();
        handshake_.retire();channel_.reset();
        input_.fill(0);output_.fill(0);ack_.fill(0);used_=0;
    }
    void close_link(){
        retire_protocol();
        if(!closed_){closed_=true;usb_.close();}
    }
    State fail(){
        close_link();state_=State::closed;return state_;
    }
    bool emit(const std::uint8_t* p,std::size_t n){
        return usb_.exclusive_isolated_usb()&&usb_.write_all(p,n)&&usb_.exclusive_isolated_usb();
    }
    bool process(){
        if(state_==State::hello){
            auth::Hello hello{};auth::Challenge challenge{};
            std::copy_n(input_.data(),hello.size(),hello.begin());
            if(!handshake_.challenge(hello,challenge)||!emit(challenge.data(),challenge.size()))return false;
            state_=State::proof;expected_=auth::proof_bytes;
        }else if(state_==State::proof){
            auth::Proof proof{},ready{};
            std::copy_n(input_.data(),proof.size(),proof.begin());
            if(!handshake_.accept(proof,ready))return false;
            auth::Key key{};Nonce nonce{};
            if(!handshake_.export_session(key,nonce))return false;
            channel_.emplace(crypto_,key,auth::Direction::device);auth::clear(key);handshake_.retire();
            verifier_.emplace(publisher_,ledger_,nonce);
            session_.emplace(*verifier_,medium_);
            endpoint_.emplace(*session_);
            if(!emit(ready.data(),ready.size()))return false;
            state_=State::transfer;expected_=auth::mac_header;
        }else if(state_==State::transfer){
            wire::Frame frame{};
            if(!channel_->open(input_.data(),used_,frame))return false;
            const auto n=endpoint_->dispatch({Route::usb,true,true,true},frame,ack_.data(),ack_.size());
            if(!n)return false;
            const auto m=channel_->seal(ack_.data(),n,output_.data(),output_.size());
            if(!m||!emit(output_.data(),m)){
                if(session_->phase()==Phase::awaiting_reboot){
                    // Boot selection changed but host has no authenticated ACK.
                    // Never retry or automatically reboot an uncertain activation.
                    close_link();state_=State::activation_unconfirmed;used_=0;return true;
                }
                return false;
            }
            if(endpoint_->closed()){close_link();state_=State::closed;}
            else if(session_->phase()==Phase::awaiting_reboot){
                // The ACK has been accepted by the physical transport. Keep the
                // link open briefly for delivery, but retain no session keys or
                // command buffers and accept no additional host commands.
                state_=State::activation_acknowledged;
                retire_protocol();
            }
            expected_=auth::mac_header;
        }else return false;
        used_=0;return true;
    }
public:
    SecureUsbUpdateSession(PhysicalUpdateUsb& usb,auth::Crypto& crypto,const auth::Key& credential,
        PublisherSignature& publisher,NonceLedger& ledger,Medium& medium,std::uint32_t now):
        usb_(usb),crypto_(crypto),publisher_(publisher),ledger_(ledger),medium_(usb,medium),
        handshake_(crypto,credential,medium_.identity()),activity_(now){}
    ~SecureUsbUpdateSession(){close_link();}
    SecureUsbUpdateSession(const SecureUsbUpdateSession&)=delete;
    SecureUsbUpdateSession& operator=(const SecureUsbUpdateSession&)=delete;
    State state()const{return state_;}
    State poll(std::uint32_t now){
        if(state_==State::activation_acknowledged){
            if(!closed_&&(!usb_.exclusive_isolated_usb()||std::uint32_t(now-activity_)>=60000u))close_link();
            return state_;
        }
        if(state_==State::closed||state_==State::activation_unconfirmed)return state_;
        const auto idle=state_==State::transfer?120000u:10000u;
        if(!usb_.exclusive_isolated_usb()||std::uint32_t(now-activity_)>=idle||
           (used_&&std::uint32_t(now-packet_started_)>=2000u))return fail();
        for(unsigned budget=0;budget<64;++budget){
            if(!usb_.exclusive_isolated_usb())return fail();
            std::uint8_t byte{};
            switch(usb_.read(byte)){
            case PhysicalUpdateUsb::Read::empty:return state_;
            case PhysicalUpdateUsb::Read::disconnected:
            case PhysicalUpdateUsb::Read::fault:return fail();
            case PhysicalUpdateUsb::Read::byte:break;
            }
            if(used_==0)packet_started_=now;
            if(used_>=input_.size())return fail();
            input_[used_++]=byte;
            if(state_==State::transfer&&used_==auth::mac_header){
                const auto size=wire::read16(input_.data()+10);
                if(!auth::prefix(static_cast<const std::uint8_t*>(input_.data()),5)||
                    size<wire::header_bytes+wire::crc_bytes||size>wire::max_frame)return fail();
                expected_=auth::mac_header+size+32;
            }
            if(used_==expected_){
                if(!process())return fail();
                activity_=now;
                if(state_==State::closed||state_==State::activation_acknowledged||state_==State::activation_unconfirmed)return state_;
            }
        }
        return state_;
    }
    // The lifecycle must deliver the authenticated ACK and orchestrate the
    // reboot/re-identification. This class never resets a board or enables CAN.
    void disconnect(){if(state_!=State::closed&&state_!=State::activation_acknowledged&&state_!=State::activation_unconfirmed)(void)fail();else close_link();}
};
}
