#pragma once
#include "../../../firmware/esp32s3/src/firmware_update_wire.h"
#include <openssl/evp.h>
#include <openssl/rsa.h>
#include <openssl/x509.h>
#include <functional>
#include <atomic>
#include <istream>
#include <memory>
#include <span>
#include <stdexcept>
#include <vector>
namespace cd::firmware_update::host {
struct HostAdmission{Identity identity;Nonce nonce;};
class AuthenticatedUsb {
public:
    virtual ~AuthenticatedUsb()=default;
    virtual HostAdmission admission()=0;
    virtual std::vector<std::uint8_t> exchange(std::span<const std::uint8_t>,unsigned timeout_ms)=0;
    virtual Identity reboot_and_read_authenticated_identity(unsigned timeout_ms)=0;
    virtual void close()noexcept=0;
};
inline void require(bool ok,const char* reason){if(!ok)throw std::runtime_error(reason);}
inline Identity update(AuthenticatedUsb& usb,EVP_PKEY& publisher,std::span<const std::uint8_t> image,
    Manifest m,std::span<const std::uint8_t> signature,const std::function<bool()>& confirm,
    const std::function<void(std::uint32_t,std::uint32_t)>& progress={}){
    struct Guard{AuthenticatedUsb& usb;~Guard(){usb.close();}} guard{usb};
    require(image.size()>0&&image.size()<=max_image_bytes&&image.size()==m.image_bytes&&
        m.version>0&&nonzero(m.board)&&nonzero(m.digest)&&nonzero(m.nonce),"Invalid firmware package");
    const std::vector<std::uint8_t> snapshot(image.begin(),image.end()),proof(signature.begin(),signature.end());
    const auto bits=EVP_PKEY_bits(&publisher);
    require(EVP_PKEY_base_id(&publisher)==EVP_PKEY_RSA&&bits>=2048&&bits<=4096&&
        proof.size()==static_cast<std::size_t>((bits+7)/8),"Invalid trusted publisher key or signature length");
    Digest digest{};unsigned size{};
    require(EVP_Digest(snapshot.data(),snapshot.size(),digest.data(),&size,EVP_sha256(),nullptr)==1&&
        size==digest.size()&&equal(digest,m.digest),"Firmware image digest invalid");
    const auto canonical=wire::signing_bytes(m);
    std::unique_ptr<EVP_MD_CTX,decltype(&EVP_MD_CTX_free)> ctx(EVP_MD_CTX_new(),&EVP_MD_CTX_free);
    EVP_PKEY_CTX* keyctx=nullptr;
    require(ctx&&EVP_DigestVerifyInit(ctx.get(),&keyctx,EVP_sha256(),nullptr,&publisher)==1&&keyctx&&
        EVP_PKEY_CTX_set_rsa_padding(keyctx,RSA_PKCS1_PADDING)==1&&
        EVP_DigestVerify(ctx.get(),proof.data(),proof.size(),canonical.data(),canonical.size())==1,
        "Firmware publisher signature invalid");
    const auto admission=usb.admission();const auto& before=admission.identity;
    require(equal(before.board,m.board)&&before.version>0&&before.version<m.version&&
        nonzero(before.running_digest)&&equal(admission.nonce,m.nonce)&&
        before.recovery_available&&before.inactive_capacity>=m.image_bytes,"Wrong connector or session");
    std::uint32_t id=0;
    const auto send=[&](wire::Op op,std::span<const std::uint8_t> payload){
        std::array<std::uint8_t,wire::max_frame> bytes{};
        const auto n=wire::encode(static_cast<std::uint8_t>(op),++id,payload.data(),payload.size(),bytes.data(),bytes.size());
        require(n>0,"Invalid CDU frame");const auto response=usb.exchange({bytes.data(),n},10000);
        wire::Frame f{};Reply r{};
        require(wire::decode(response.data(),response.size(),f)&&wire::parse_ack(f,op,id,r),"Invalid CDU acknowledgement");
        return r;
    };
    const auto request=[&](wire::Op op,std::span<const std::uint8_t> data,Phase phase,std::uint32_t seq,std::uint32_t off){
        const auto r=send(op,data);
        require(r.result==Result::ok&&r.phase==phase&&r.next_sequence==seq&&r.accepted_bytes==off,"Firmware transfer rejected");
    };
    const auto manifest=wire::canonical(m);std::vector<std::uint8_t> begin(90+proof.size());
    std::copy(manifest.begin(),manifest.end(),begin.begin());wire::put16(begin.data()+88,static_cast<std::uint16_t>(proof.size()));
    std::copy(proof.begin(),proof.end(),begin.begin()+90);
    request(wire::Op::begin,begin,Phase::receiving,0,0);
    std::uint32_t off=0,seq=0;
    while(off<m.image_bytes){
        const auto n=std::min<std::uint32_t>(block_bytes,m.image_bytes-off);
        std::vector<std::uint8_t> block(8+n);wire::put32(block.data(),seq);wire::put32(block.data()+4,off);
        std::copy_n(snapshot.data()+off,n,block.data()+8);
        request(wire::Op::block,block,Phase::receiving,seq+1,off+n);
        ++seq;off+=n;if(progress)progress(off,m.image_bytes);
    }
    request(wire::Op::finalize,{},Phase::staged,seq,off);
    if(!confirm||!confirm()){
        const auto r=send(wire::Op::cancel,{});
        require(r.result==Result::recovery&&r.phase==Phase::recovery_required&&r.next_sequence==seq&&r.accepted_bytes==off,"Cancellation not acknowledged");
        throw std::runtime_error("Firmware activation cancelled");
    }
    request(wire::Op::activate,{},Phase::awaiting_reboot,seq,off);
    const auto fresh=usb.reboot_and_read_authenticated_identity(60000);
    require(equal(fresh.board,m.board)&&fresh.version==m.version&&equal(fresh.running_digest,digest),"Post-reboot identity mismatch");
    return fresh;
}

// Signed update container. No USB I/O during parsing and no trust key in the file.
class UpdatePackage {
    Manifest manifest_;
    std::vector<std::uint8_t> image_,signature_;
    UpdatePackage(Manifest m,std::vector<std::uint8_t> image,std::vector<std::uint8_t> signature):
        manifest_(m),image_(std::move(image)),signature_(std::move(signature)){}
    static std::vector<std::uint8_t> exact(std::istream& input,std::size_t size){
        require(size>0&&size<=max_image_bytes,"Firmware package bounds");
        std::vector<std::uint8_t> data(size);
        require(bool(input.read(reinterpret_cast<char*>(data.data()),static_cast<std::streamsize>(size))),
            "Truncated firmware package");
        return data;
    }
public:
    static UpdatePackage read(std::istream& input){
        const auto canonical=exact(input,96);
        require(std::memcmp(canonical.data(),"CDU1-MAN",8)==0,"Not a connector update package");
        const auto m=wire::manifest(canonical.data()+8);
        require(m.version>0&&m.version<=0x7fffffffu&&m.image_bytes>0&&m.image_bytes<=max_image_bytes&&
            nonzero(m.board)&&nonzero(m.nonce)&&nonzero(m.digest),"Invalid firmware manifest");
        const auto length=exact(input,2);
        const auto size=wire::read16(length.data());
        require(size>=256&&size<=512,"Invalid publisher signature length");
        auto signature=exact(input,size);
        auto image=exact(input,m.image_bytes);
        require(input.peek()==std::char_traits<char>::eof()&&input.eof()&&!input.bad(),"Trailing or unreadable package bytes");
        Digest digest{};unsigned n{};
        require(EVP_Digest(image.data(),image.size(),digest.data(),&n,EVP_sha256(),nullptr)==1&&
            n==digest.size()&&equal(digest,m.digest),"Firmware image digest mismatch");
        const auto expected=wire::signing_bytes(m);
        require(CRYPTO_memcmp(canonical.data(),expected.data(),expected.size())==0,"Noncanonical firmware package");
        return UpdatePackage(m,std::move(image),std::move(signature));
    }
    // The manifest is a value snapshot, not an authorization or live identity.
    Manifest details()const{return manifest_;}
    void verify(EVP_PKEY& publisher,const HostAdmission& admission)const{
        const auto bits=EVP_PKEY_bits(&publisher);
        require(EVP_PKEY_base_id(&publisher)==EVP_PKEY_RSA&&bits>=2048&&bits<=4096&&
            signature_.size()==static_cast<std::size_t>((bits+7)/8),"Invalid publisher key");
        const auto& id=admission.identity;
        require(equal(id.board,manifest_.board)&&equal(admission.nonce,manifest_.nonce)&&id.version>0&&
            id.version<manifest_.version&&nonzero(id.running_digest)&&id.recovery_available&&
            id.inactive_capacity>=manifest_.image_bytes,"Firmware package does not match authenticated connector");
        const auto canonical=wire::signing_bytes(manifest_);
        std::unique_ptr<EVP_MD_CTX,decltype(&EVP_MD_CTX_free)> ctx(EVP_MD_CTX_new(),&EVP_MD_CTX_free);
        EVP_PKEY_CTX* k=nullptr;
        require(ctx&&EVP_DigestVerifyInit(ctx.get(),&k,EVP_sha256(),nullptr,&publisher)==1&&k&&
            EVP_PKEY_CTX_set_rsa_padding(k,RSA_PKCS1_PADDING)==1&&
            EVP_DigestVerify(ctx.get(),signature_.data(),signature_.size(),canonical.data(),canonical.size())==1,
            "Invalid firmware publisher signature");
    }
    Identity install(AuthenticatedUsb& usb,EVP_PKEY& publisher,const std::function<bool()>& confirm,
        const std::function<void(std::uint32_t,std::uint32_t)>& progress={})const{
        return update(usb,publisher,image_,manifest_,signature_,confirm,progress);
    }
};


// Single-threaded operator transaction owns one authenticated USB session.
class UpdateTransaction {
public:
    enum class State { waiting_package,transferring,complete,closed };
    struct Challenge{Board board;Nonce nonce;std::uint32_t version,capacity;};
private:
    AuthenticatedUsb& usb_;
    std::function<bool()> admitted_;
    HostAdmission initial_{};
    State state_{State::waiting_package};
    bool released_{};
    std::atomic_bool cancelled_{false};
    void current()const{require(!cancelled_.load()&&admitted_&&admitted_(),"Firmware USB authorization lost");}
    void release()noexcept{if(!released_){released_=true;usb_.close();}}
    class Guarded final:public AuthenticatedUsb{
        UpdateTransaction& owner_;
    public:
        explicit Guarded(UpdateTransaction& owner):owner_(owner){}
        HostAdmission admission()override{owner_.current();return owner_.usb_.admission();}
        std::vector<std::uint8_t> exchange(std::span<const std::uint8_t> frame,unsigned timeout)override{
            owner_.current();auto response=owner_.usb_.exchange(frame,timeout);owner_.current();return response;
        }
        Identity reboot_and_read_authenticated_identity(unsigned timeout)override{
            owner_.current();auto result=owner_.usb_.reboot_and_read_authenticated_identity(timeout);owner_.current();return result;
        }
        void close()noexcept override{owner_.release();}
    };
public:
    UpdateTransaction(AuthenticatedUsb& usb,std::function<bool()> admitted):usb_(usb),admitted_(std::move(admitted)){
        try{
            current();initial_=usb_.admission();const auto& id=initial_.identity;
            require(nonzero(id.board)&&nonzero(id.running_digest)&&id.version>0&&id.recovery_available&&
                nonzero(initial_.nonce)&&id.inactive_capacity>0&&id.inactive_capacity<=max_image_bytes,
                "Invalid authenticated admission");
        }catch(...){release();throw;}
    }
    UpdateTransaction(const UpdateTransaction&)=delete;
    UpdateTransaction& operator=(const UpdateTransaction&)=delete;
    ~UpdateTransaction(){close();}
    State status()const noexcept{return state_;}
    Challenge challenge(){
        require(state_==State::waiting_package,"Firmware transaction is not awaiting a package");
        try{
            current();const auto a=usb_.admission();const auto& id=a.identity;const auto& old=initial_.identity;
            require(equal(id.board,old.board)&&id.version==old.version&&equal(id.running_digest,old.running_digest)&&
                equal(a.nonce,initial_.nonce)&&id.inactive_capacity==old.inactive_capacity&&id.recovery_available,
                "USB session changed");
            return {old.board,initial_.nonce,old.version,old.inactive_capacity};
        }catch(...){close();throw;}
    }
    Identity install(const UpdatePackage& package,EVP_PKEY& publisher,const Digest& publisher_pin,
        const std::function<bool()>& confirm_transfer,
        const std::function<bool()>& confirm_activation,const std::function<void(std::uint32_t,std::uint32_t)>& progress={}){
        require(state_==State::waiting_package,"Firmware transaction is not awaiting a package");
        try{
            (void)challenge();
            const int length=i2d_PUBKEY(&publisher,nullptr);
            require(length>0&&length<=8192,"Publisher public key encoding unavailable");
            std::vector<std::uint8_t> encoded(static_cast<std::size_t>(length));
            auto* write=encoded.data();
            require(i2d_PUBKEY(&publisher,&write)==length,"Publisher public key encoding failed");
            Digest digest{};unsigned n{};
            require(EVP_Digest(encoded.data(),encoded.size(),digest.data(),&n,EVP_sha256(),nullptr)==1&&
                n==digest.size()&&equal(publisher_pin,digest),"Untrusted publisher key");
            package.verify(publisher,initial_);current();
            require(confirm_transfer&&confirm_transfer(),"Firmware transfer cancelled before writing");
            (void)challenge();state_=State::transferring;
            Guarded guarded(*this);
            auto result=package.install(guarded,publisher,[&]{current();return confirm_activation&&confirm_activation();},progress);
            state_=State::complete;release();return result;
        }catch(...){close();throw;}
    }
    // May be called from another thread; all other operations remain on the owning worker.
    void cancel()noexcept{cancelled_.store(true);}
    void close()noexcept{cancel();if(state_!=State::complete)state_=State::closed;release();}
};

}
