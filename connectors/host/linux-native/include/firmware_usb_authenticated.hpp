#pragma once
#include "firmware_usb_serial.hpp"
#include "connector_firmware_update.hpp"
#include "../../../firmware/esp32s3/src/firmware_update_auth.h"
#include <openssl/hmac.h>
#include <openssl/rand.h>

namespace cd::firmware_usb {
namespace fw=cd::firmware_update;
namespace auth=fw::auth;
using fw::host::require;

// Firmware-only authentication uses the same canonical CDA/1 implementation as the ESP32.
class OpenSslCrypto final:public auth::Crypto {
public:
    bool mac(const auth::Key& key,const std::uint8_t* data,std::size_t n,auth::Tag& out)override{
        unsigned length{};
        return data&&n&&HMAC(EVP_sha256(),key.data(),static_cast<int>(key.size()),data,n,out.data(),&length)
            &&length==out.size();
    }
    bool random(fw::Nonce& out)override{
        return RAND_bytes(out.data(),static_cast<int>(out.size()))==1&&fw::nonzero(out);
    }
};
class AuthenticatedSession {
    using Clock=std::chrono::steady_clock;
    std::unique_ptr<esp32_rom_probe::UsbRomLink> link_;
    std::function<bool()> current_;
    OpenSslCrypto crypto_;
    std::unique_ptr<auth::Channel> channel_;
    fw::host::HostAdmission observed_{};
    bool closed_{};
    void check()const{
        require(!closed_&&link_&&current_&&current_(),"USB firmware admission lost");
    }
    static Clock::time_point deadline(unsigned timeout){
        require(timeout>0&&timeout<=120000,"Firmware USB deadline bounds");
        return Clock::now()+std::chrono::milliseconds(timeout);
    }
    unsigned remaining(Clock::time_point end)const{
        check();
        const auto left=std::chrono::duration_cast<std::chrono::milliseconds>(end-Clock::now()).count();
        require(left>0,"Firmware USB deadline");
        return static_cast<unsigned>(std::min<std::int64_t>(left,120000));
    }
    void read(std::span<std::uint8_t> out,Clock::time_point end){
        for(auto& byte:out){
            const auto value=link_->read_byte(remaining(end));
            require(value>=0&&value<=255,"Firmware USB disconnected");
            byte=static_cast<std::uint8_t>(value);
        }
        check();
    }
public:
    AuthenticatedSession(std::unique_ptr<esp32_rom_probe::UsbRomLink> link,const auth::Key& key,
        const fw::Board& board,std::function<bool()> current,unsigned timeout=10000):link_(std::move(link)),current_(std::move(current)){
        auth::Key session{};
        try{
            check();
            auth::HostHandshake handshake(crypto_,key,board);
            auth::Hello hello{};auth::Challenge challenge{};auth::Proof proof{},ready{};
            require(handshake.hello(hello),"Cannot create firmware USB challenge");
            const auto end=deadline(timeout);link_->write(hello,remaining(end));
            read(challenge,end);require(handshake.proof(challenge,proof),"Connector authentication failed");
            link_->write(proof,remaining(end));read(ready,end);
            require(handshake.accept(ready)&&handshake.export_session(session,observed_.identity,observed_.nonce),
                "Connector authentication confirmation failed");
            channel_=std::make_unique<auth::Channel>(crypto_,session,auth::Direction::host);
            auth::clear(session);(void)remaining(end);
        }catch(...){auth::clear(session);close();throw;}
    }
    AuthenticatedSession(const AuthenticatedSession&)=delete;
    AuthenticatedSession& operator=(const AuthenticatedSession&)=delete;
    ~AuthenticatedSession(){close();}
    fw::host::HostAdmission admission()const{check();return observed_;}
    std::vector<std::uint8_t> exchange(std::span<const std::uint8_t> frame,unsigned timeout){
        try{
            check();require(channel_&&channel_->healthy(),"USB firmware channel unavailable");
            const auto end=deadline(timeout);
            std::array<std::uint8_t,auth::max_packet> packet{};
            const auto count=channel_->seal(frame.data(),frame.size(),packet.data(),packet.size());
            require(count>0,"Invalid authenticated CDU request");
            link_->write({packet.data(),count},remaining(end));
            read({packet.data(),auth::mac_header},end);
            const auto length=fw::wire::read16(packet.data()+10);
            require(length>=fw::wire::header_bytes+fw::wire::crc_bytes&&length<=fw::wire::max_frame,
                "Invalid authenticated CDU response length");
            read({packet.data()+auth::mac_header,length+auth::Tag{}.size()},end);
            fw::wire::Frame decoded{};
            require(channel_->open(packet.data(),auth::mac_header+length+auth::Tag{}.size(),decoded),
                "Invalid authenticated CDU response");
            return {packet.begin()+auth::mac_header,packet.begin()+auth::mac_header+length};
        }catch(...){close();throw;}
    }
    void close()noexcept{
        if(closed_)return;
        closed_=true;channel_.reset();
        if(link_)link_->close();
        link_.reset();
    }
};

// Explicit physical native USB routing; no unqualified ROM, Bluetooth, network or ECU fallback.
// Reconnect callback must observe the operator's physical restart and supply the selected native USB path.
class AuthenticatedSerial final:public fw::host::AuthenticatedUsb {
    auth::Key key_;
    fw::Board board_;
    std::function<bool()> current_;
    std::function<std::string(unsigned)> reconnect_;
    std::unique_ptr<AuthenticatedSession> session_;
    bool closed_{},reboot_attempted_{};
    std::unique_ptr<AuthenticatedSession> connect(const std::string& path,unsigned timeout=10000){
        return std::make_unique<AuthenticatedSession>(std::make_unique<Serial>(path,current_),key_,board_,current_,timeout);
    }
public:
    AuthenticatedSerial(const std::string& path,const auth::Key& key,const fw::Board& board,
        std::function<bool()> current,std::function<std::string(unsigned)> reconnect):
        key_(key),board_(board),current_(std::move(current)),reconnect_(std::move(reconnect)){
        try{require(bool(reconnect_),"Explicit physical restart required");session_=connect(path);}
        catch(...){auth::clear(key_);throw;}
    }
    AuthenticatedSerial(const AuthenticatedSerial&)=delete;
    AuthenticatedSerial& operator=(const AuthenticatedSerial&)=delete;
    ~AuthenticatedSerial()override{close();}
    fw::host::HostAdmission admission()override{
        require(!closed_&&bool(session_),"Firmware USB session closed");return session_->admission();
    }
    std::vector<std::uint8_t> exchange(std::span<const std::uint8_t> frame,unsigned timeout)override{
        require(!closed_&&bool(session_),"Firmware USB session closed");return session_->exchange(frame,timeout);
    }
    fw::Identity reboot_and_read_authenticated_identity(unsigned timeout)override{
        require(!closed_&&!reboot_attempted_&&current_&&current_()&&timeout>0&&timeout<=60000,
            "Firmware restart not admitted");
        reboot_attempted_=true;
        const auto end=std::chrono::steady_clock::now()+std::chrono::milliseconds(timeout);
        const auto before=admission();
        session_.reset();
        try{
            const auto path=reconnect_(timeout);
            require(current_()&&std::chrono::steady_clock::now()<end,"Firmware reconnection deadline");
            const auto remaining=std::chrono::duration_cast<std::chrono::milliseconds>(end-std::chrono::steady_clock::now()).count();
            require(remaining>0,"Firmware reconnection deadline");
            session_=connect(path,static_cast<unsigned>(std::min<std::int64_t>(remaining,10000)));
            const auto after=session_->admission();
            require(std::chrono::steady_clock::now()<end&&!fw::equal(before.nonce,after.nonce),
                "Fresh authenticated USB session not proved");
            return after.identity;
        }catch(...){close();throw;}
    }
    void close()noexcept override{
        if(closed_)return;
        closed_=true;auth::clear(key_);session_.reset();
    }
};

 // Owns native USB and the immutable publisher trust for a single update.
class UpdateOperation final {
    using PublicKey=std::unique_ptr<EVP_PKEY,decltype(&EVP_PKEY_free)>;
    static PublicKey trusted_key(EVP_PKEY& publisher,const fw::Digest& pin){
        const int length=i2d_PUBKEY(&publisher,nullptr);
        require(length>0&&length<=8192&&EVP_PKEY_base_id(&publisher)==EVP_PKEY_RSA&&
            EVP_PKEY_bits(&publisher)>=2048&&EVP_PKEY_bits(&publisher)<=4096,"Invalid publisher key");
        std::vector<std::uint8_t> der(static_cast<std::size_t>(length));
        auto* p=der.data();
        require(i2d_PUBKEY(&publisher,&p)==length,"Publisher encoding failed");
        fw::Digest digest{};unsigned n{};
        require(EVP_Digest(der.data(),der.size(),digest.data(),&n,EVP_sha256(),nullptr)==1&&
            n==digest.size()&&fw::equal(pin,digest),"Untrusted publisher key");
        const unsigned char* input=der.data();
        PublicKey key(d2i_PUBKEY(nullptr,&input,length),&EVP_PKEY_free);
        require(key&&input==der.data()+der.size(),"Invalid publisher encoding");
        return key;
    }
    static std::function<bool()> checked_admission(std::function<bool()> current){
        require(current&&current(),"Firmware admission unavailable");return current;
    }
    PublicKey publisher_;
    fw::Digest pin_;
    std::function<bool()> admitted_;
    AuthenticatedSerial usb_;
    fw::host::UpdateTransaction transaction_;
public:
    UpdateOperation(const std::string& path,const auth::Key& credential,const fw::Board& board,
        EVP_PKEY& publisher,const fw::Digest& pin,std::function<bool()> admitted,
        std::function<std::string(unsigned)> reconnect):
        publisher_(trusted_key(publisher,pin)),pin_(pin),admitted_(checked_admission(std::move(admitted))),
        usb_(path,credential,board,admitted_,std::move(reconnect)),transaction_(usb_,admitted_){}
    UpdateOperation(const UpdateOperation&)=delete;
    UpdateOperation& operator=(const UpdateOperation&)=delete;
    fw::host::UpdateTransaction::Challenge challenge(){return transaction_.challenge();}
    fw::Identity install(std::istream& stream,const std::function<bool()>& transfer,
        const std::function<bool()>& activate,const std::function<void(std::uint32_t,std::uint32_t)>& progress={}){
        try{
            const auto package=fw::host::UpdatePackage::read(stream);
            return transaction_.install(package,*publisher_,pin_,transfer,activate,progress);
        }catch(...){close();throw;}
    }
    void cancel()noexcept{transaction_.cancel();}
    void close()noexcept{transaction_.close();}
};
}
