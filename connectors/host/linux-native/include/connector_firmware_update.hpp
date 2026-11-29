#pragma once
#include "../../../firmware/esp32s3/src/firmware_update_wire.h"
#include <openssl/evp.h>
#include <openssl/rsa.h>
#include <functional>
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
}
