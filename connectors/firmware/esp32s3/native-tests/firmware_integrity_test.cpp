#include "../src/firmware_integrity_wire.h"
#include <cassert>
#include <vector>
#include <openssl/evp.h>

namespace fi=cd::firmware_integrity;
namespace fw=cd::firmware_update;
namespace wire=fi::wire;
struct Fake final:fi::Medium{
    bool isolated=true,opened=false,activated=false,aborted=false,corrupt=false;
    std::vector<std::uint8_t> bytes;
    std::uint32_t capacity()const override{return 4096;}
    bool isolated_usb()const override{return isolated;}
    bool begin(std::uint32_t n)override{opened=true;bytes.reserve(n);return true;}
    bool append(std::uint32_t offset,const std::uint8_t* p,std::size_t n)override{
        if(!opened||offset!=bytes.size())return false;
        bytes.insert(bytes.end(),p,p+n);return true;
    }
    bool verify(std::uint32_t n,const fw::Digest& expected)override{
        if(corrupt&&!bytes.empty())bytes[0]^=1;
        fw::Digest actual{};unsigned size{};
        return n==bytes.size()&&EVP_Digest(bytes.data(),bytes.size(),actual.data(),&size,EVP_sha256(),nullptr)==1&&
            size==actual.size()&&fw::equal(expected,actual);
    }
    bool activate()override{activated=true;opened=false;return true;}
    void abort()override{opened=false;aborted=true;}
};
int main(){
    std::vector<std::uint8_t> source(1025,0x42);fw::Digest digest{};unsigned size{};
    assert(EVP_Digest(source.data(),source.size(),digest.data(),&size,EVP_sha256(),nullptr)==1&&size==32);
    auto transfer=[&](fi::Session& session){
        assert(session.begin(static_cast<std::uint32_t>(source.size()),digest).result==fw::Result::ok);
        assert(session.block(0,0,source.data(),1024).result==fw::Result::ok);
        assert(session.block(1,1024,source.data()+1024,1).result==fw::Result::ok);
    };
    Fake good;fi::Session valid(good);transfer(valid);
    assert(valid.activate().result==fw::Result::invalid_state&&!good.activated);
    assert(valid.finalize().phase==fw::Phase::staged&&!good.activated);
    assert(valid.activate().phase==fw::Phase::awaiting_reboot&&good.activated&&good.bytes==source);
    Fake bad;bad.corrupt=true;fi::Session mismatch(bad);transfer(mismatch);
    assert(mismatch.finalize().result==fw::Result::digest&&bad.aborted&&!bad.activated);
    assert(mismatch.activate().result==fw::Result::invalid_state);
    Fake lost;fi::Session interrupted(lost);transfer(interrupted);lost.isolated=false;
    assert(interrupted.finalize().result==fw::Result::wrong_route&&lost.aborted&&!lost.activated);
    Fake sequence;fi::Session wrong(sequence);
    assert(wrong.begin(1025,digest).result==fw::Result::ok);
    assert(wrong.block(1,0,source.data(),1024).result==fw::Result::sequence&&sequence.aborted);
    Fake no_usb;no_usb.isolated=false;fi::Session denied(no_usb);
    assert(denied.begin(1025,digest).result==fw::Result::wrong_route&&!no_usb.opened);
    Fake endpoint_medium;fi::Session endpoint_session(endpoint_medium);wire::Endpoint endpoint(endpoint_session);
    std::array<std::uint8_t,36> payload{};wire::base::put32(payload.data(),1025);
    std::copy(digest.begin(),digest.end(),payload.begin()+4);
    std::array<std::uint8_t,wire::max_frame> frame{},ack{};
    const auto n=wire::encode(1,1,payload.data(),payload.size(),frame.data(),frame.size());
    wire::Frame f{};assert(n&&wire::decode(frame.data(),n,f));
    assert(!wire::base::decode(frame.data(),n,f)); // no silent legacy fallback
    assert(wire::decode(frame.data(),n,f));
    const auto a=endpoint.dispatch(f,ack.data(),ack.size());fw::Reply reply{};
    assert(a&&wire::decode(ack.data(),a,f)&&wire::base::parse_ack(f,wire::Op::begin,1,reply));
    assert(reply.result==fw::Result::ok);
    assert(wire::decode(frame.data(),n,f));
    assert(!endpoint.dispatch(f,ack.data(),ack.size())&&endpoint.closed()&&endpoint_medium.aborted);
}
