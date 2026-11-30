#include "../src/firmware_integrity_wire.h"
#include <cassert>
#include <vector>
#include <deque>
#include "../../../host/linux-native/include/firmware_integrity_host.hpp"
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
// The real Linux host speaks the same CDI wire protocol as this endpoint.
class Loopback final:public cd::esp32_rom_probe::UsbRomLink{
    fi::Session session_;
    wire::Endpoint endpoint_;
    std::deque<std::uint8_t> rx_;
public:
    bool closed=false;
    explicit Loopback(Fake& medium):session_(medium),endpoint_(session_){}
    void write(std::span<const std::uint8_t> bytes,unsigned)override{
        wire::Frame frame{};assert(!closed&&wire::decode(bytes.data(),bytes.size(),frame));
        std::array<std::uint8_t,wire::max_frame> reply{};
        const auto n=endpoint_.dispatch(frame,reply.data(),reply.size());assert(n);
        rx_.insert(rx_.end(),reply.begin(),reply.begin()+static_cast<std::ptrdiff_t>(n));
    }
    int read_byte(unsigned)override{if(rx_.empty())return -1;const auto b=rx_.front();rx_.pop_front();return b;}
    void close()noexcept override{closed=true;endpoint_.close();}
};
void host_roundtrip(){
    std::vector<std::uint8_t> image(1025,0x42);image[0]=0xe9;image[12]=9;image[13]=0;
    fw::Digest digest{};unsigned n{};
    assert(EVP_Digest(image.data(),image.size(),digest.data(),&n,EVP_sha256(),nullptr)==1&&n==32);
    Fake good;Loopback link(good);fi::host::update(link,image,digest,[]{return true;});
    assert(link.closed&&good.activated&&good.bytes==image);
    Fake bad;bad.corrupt=true;Loopback corrupt(bad);bool denied=false;
    try{fi::host::update(corrupt,image,digest,[]{return true;});}catch(const std::runtime_error&){denied=true;}
    assert(denied&&corrupt.closed&&bad.aborted&&!bad.activated);
    Fake invalid;Loopback wrong(invalid);digest[0]^=1;denied=false;
    try{fi::host::update(wrong,image,digest,[]{return true;});}catch(const std::runtime_error&){denied=true;}
    assert(denied&&wrong.closed&&invalid.bytes.empty()&&!invalid.activated);
}
int main(){
    host_roundtrip();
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
