#include "../src/firmware_update_wire.h"
#include <cassert>
#include <vector>
using namespace cd::firmware_update;
namespace w=cd::firmware_update::wire;
struct Gate:Verifier{
    unsigned calls{};bool used{};
    bool verify(const Manifest&,const std::uint8_t*,std::size_t)override{++calls;return true;}
    bool consume_nonce(const Nonce&)override{if(used)return false;used=true;return true;}
};
struct MediumMock:Medium{
    Identity id{};unsigned writes{},aborts{},activations{};std::vector<std::uint8_t> bytes;
    MediumMock(){id.board[0]=8;id.version=1;id.inactive_capacity=2048;id.recovery_available=true;}
    Identity identity()override{return id;}
    bool begin(std::uint32_t n)override{bytes.reserve(n);return true;}
    bool append(std::uint32_t o,const std::uint8_t* p,std::size_t n)override{
        if(o!=bytes.size())return false;
        bytes.insert(bytes.end(),p,p+n);++writes;return true;
    }
    bool verify(std::uint32_t n,const Digest&)override{return n==bytes.size();}
    bool activate(const Manifest&)override{++activations;return true;}
    void abort()override{++aborts;}
};
constexpr Admission usb{Route::usb,true,true,true};
std::vector<std::uint8_t> begin_payload(){
    Manifest m{};m.board[0]=8;m.version=2;m.image_bytes=1025;m.digest[0]=1;m.nonce[0]=2;
    const auto c=w::canonical(m);const auto signed_bytes=w::signing_bytes(m);
    assert(signed_bytes[0]=='C'&&signed_bytes[7]=='N'&&signed_bytes[8]==8&&signed_bytes[24]==2);
    std::vector<std::uint8_t> b(c.begin(),c.end());b.resize(c.size()+2+64);
    w::put16(b.data()+c.size(),64);return b;
}
std::vector<std::uint8_t> block_payload(std::uint32_t seq,std::uint32_t offset,std::size_t n){
    std::vector<std::uint8_t> b(n+8,7);w::put32(b.data(),seq);w::put32(b.data()+4,offset);return b;
}
Reply dispatch(w::Endpoint& e,w::Op op,std::uint32_t id,const std::vector<std::uint8_t>& p){
    std::array<std::uint8_t,w::max_frame> request{},response{};
    const auto n=w::encode(static_cast<std::uint8_t>(op),id,p.data(),p.size(),request.data(),request.size());
    assert(n);w::Frame f{};assert(w::decode(request.data(),n,f));
    const auto len=e.dispatch(usb,f,response.data(),response.size());assert(len);
    assert(w::decode(response.data(),len,f));Reply r{};assert(w::parse_ack(f,op,id,r));return r;
}
int main(){
    auto b=begin_payload();
    {
        Gate g;MediumMock m;Session s(g,m);w::Endpoint e(s);
        assert(dispatch(e,w::Op::begin,1,b).phase==Phase::receiving);
        assert(dispatch(e,w::Op::begin,1,b).phase==Phase::receiving&&g.calls==1);
        auto first=block_payload(0,0,1024);
        assert(dispatch(e,w::Op::block,2,first).accepted_bytes==1024);
        assert(dispatch(e,w::Op::block,2,first).accepted_bytes==1024&&m.writes==1);
        assert(dispatch(e,w::Op::block,3,block_payload(1,1024,1)).accepted_bytes==1025);
        assert(dispatch(e,w::Op::finalize,4,{}).phase==Phase::staged);
        assert(dispatch(e,w::Op::activate,5,{}).phase==Phase::awaiting_reboot);
        assert(dispatch(e,w::Op::activate,5,{}).phase==Phase::awaiting_reboot&&m.activations==1);
    }
    {
        Gate g;MediumMock m;Session s(g,m);w::Endpoint e(s);
        assert(dispatch(e,w::Op::begin,1,b).result==Result::ok);
        b.back()=1;
        std::array<std::uint8_t,64> out{};
        assert(!e.dispatch(usb,{1,1,b.data(),static_cast<std::uint16_t>(b.size())},out.data(),out.size()));
        assert(e.closed()&&m.aborts==1&&m.activations==0);
        b.back()=0;
    }
    {
        Gate g;MediumMock m;Session s(g,m);w::Endpoint e(s);std::array<std::uint8_t,64> out{};
        auto invalid=usb;invalid.authenticated=false;
        assert(!e.dispatch(invalid,{1,1,b.data(),static_cast<std::uint16_t>(b.size())},out.data(),out.size()));
        assert(!g.calls&&!g.used);
    }
    {
        std::array<std::uint8_t,w::max_frame> frame{};w::Receiver rx;
        const auto n=w::encode(1,1,b.data(),b.size(),frame.data(),frame.size());assert(n);
        for(std::size_t i=0;i<n;++i)assert(rx.feed(frame[i],static_cast<std::uint32_t>(i))==
            (i+1==n?w::Receiver::State::ready:w::Receiver::State::pending));
        assert(rx.frame()->id==1&&rx.consume());
        frame[n-1]^=1;
        for(std::size_t i=0;i<n-1;++i)assert(rx.feed(frame[i],1)==w::Receiver::State::pending);
        assert(rx.feed(frame[n-1],1)==w::Receiver::State::fault);
        assert(!rx.consume());
        w::Receiver timeout;assert(timeout.feed('C',0xffffffffu)==w::Receiver::State::pending);
        assert(timeout.poll(2000)==w::Receiver::State::fault);
    }
}
