#include "../src/firmware_update_auth.h"
#include <cassert>
#include <openssl/hmac.h>
using namespace cd::firmware_update;
namespace a=cd::firmware_update::auth;
namespace w=cd::firmware_update::wire;
struct Crypto:a::Crypto{
    std::uint8_t marker=1;
    bool mac(const a::Key& k,const std::uint8_t* p,std::size_t n,a::Tag& out)override{
        unsigned len{};
        return HMAC(EVP_sha256(),k.data(),static_cast<int>(k.size()),p,n,out.data(),&len)&&len==32;
    }
    bool random(Nonce& n)override{n.fill(marker++);return true;}
};
int main(){
    a::Key key{};key.fill(7);Identity id{};id.board[0]=8;id.version=2;id.running_digest[0]=9;
    id.inactive_capacity=2048;id.recovery_available=true;
    Crypto crypto;
    a::HostHandshake host(crypto,key,id.board);a::DeviceHandshake device(crypto,key,id);
    a::Hello hello{};a::Challenge challenge{};a::Proof proof{},ready{};
    a::Key host_key{},device_key{};Identity received{};Nonce hn{},dn{};
    assert(!host.export_session(host_key,received,hn));
    assert(host.hello(hello)&&device.challenge(hello,challenge)&&host.proof(challenge,proof));
    assert(!host.export_session(host_key,received,hn));
    assert(device.accept(proof,ready)&&host.accept(ready));
    assert(host.export_session(host_key,received,hn)&&device.export_session(device_key,dn));
    assert(equal(host_key,device_key)&&equal(hn,dn)&&equal(received.board,id.board)&&received.version==2);
    assert(!equal(host_key,key));
    a::Channel hc(crypto,host_key,a::Direction::host),dc(crypto,device_key,a::Direction::device);
    device.retire();
    a::Key retired{};Nonce retired_nonce{};
    assert(!device.export_session(retired,retired_nonce));
    assert(!device.challenge(hello,challenge));
    assert(!nonzero(retired));
    std::array<std::uint8_t,w::max_frame> raw{};std::array<std::uint8_t,a::max_packet> packet{};
    auto n=w::encode(3,1,nullptr,0,raw.data(),raw.size());assert(n);
    auto size=hc.seal(raw.data(),n,packet.data(),packet.size());assert(size);
    w::Frame decoded{};assert(dc.open(packet.data(),size,decoded)&&decoded.id==1);
    const auto reply=w::ack_payload({Result::ok,Phase::staged,1,1});
    n=w::encode(3|w::ack_bit,1,reply.data(),reply.size(),raw.data(),raw.size());assert(n);
    size=dc.seal(raw.data(),n,packet.data(),packet.size());assert(size);
    assert(hc.open(packet.data(),size,decoded));
    assert(!hc.open(packet.data(),size,decoded)&&!hc.healthy());
    {
        a::HostHandshake bad(crypto,key,id.board);a::DeviceHandshake d(crypto,key,id);
        assert(bad.hello(hello)&&d.challenge(hello,challenge));challenge.back()^=1;
        assert(!bad.proof(challenge,proof)&&!bad.export_session(host_key,received,hn));
    }
    {
        a::HostHandshake h(crypto,key,id.board);a::DeviceHandshake d(crypto,key,id);
        assert(h.hello(hello)&&d.challenge(hello,challenge)&&h.proof(challenge,proof));proof[4]^=1;
        assert(!d.accept(proof,ready)&&!d.export_session(device_key,dn));
    }
    {
        a::Channel h(crypto,key,a::Direction::host),d(crypto,key,a::Direction::device);
        n=w::encode(3,1,nullptr,0,raw.data(),raw.size());size=h.seal(raw.data(),n,packet.data(),packet.size());
        assert(size);packet[size-1]^=1;assert(!d.open(packet.data(),size,decoded)&&!d.healthy());
    }
}
