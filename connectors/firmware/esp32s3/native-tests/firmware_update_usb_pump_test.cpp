#include "../src/firmware_update_usb_pump.h"
#include <cassert>
#include <deque>
#include <vector>
using namespace cd::firmware_update;
namespace w=cd::firmware_update::wire;
struct Gate:Verifier{
    bool used{};
    bool verify(const Manifest&,const std::uint8_t*,std::size_t)override{return true;}
    bool consume_nonce(const Nonce&)override{if(used)return false;used=true;return true;}
};
struct Mem:Medium{
    Identity id{};unsigned opened{},aborts{},activations{},writes{};
    Mem(){id.board[0]=8;id.version=1;id.inactive_capacity=2048;id.recovery_available=true;}
    Identity identity()override{return id;}
    bool begin(std::uint32_t)override{++opened;return true;}
    bool append(std::uint32_t,const std::uint8_t*,std::size_t)override{++writes;return true;}
    bool verify(std::uint32_t,const Digest&)override{return true;}
    bool activate(const Manifest&)override{++activations;return true;}
    void abort()override{++aborts;}
};
struct Usb:QualifiedUsb{
    Admission a{Route::usb,true,true,true};
    std::deque<std::uint8_t> rx;
    std::vector<std::vector<std::uint8_t>> acks;
    unsigned reads{},closes{};
    bool fail_write{},lost{};
    Admission admission()const override{return a;}
    Read read(std::uint8_t& b)override{
        ++reads;if(lost)return Read::disconnected;
        if(rx.empty())return Read::empty;
        b=rx.front();rx.pop_front();return Read::byte;
    }
    bool write_ack(const std::uint8_t* p,std::size_t n)override{
        if(fail_write)return false;
        acks.emplace_back(p,p+n);return true;
    }
    void close()override{++closes;}
    void push(w::Op op,std::uint32_t id,const std::vector<std::uint8_t>& data){
        std::array<std::uint8_t,w::max_frame> frame{};
        auto n=w::encode(static_cast<std::uint8_t>(op),id,data.data(),data.size(),frame.data(),frame.size());
        assert(n);rx.insert(rx.end(),frame.begin(),frame.begin()+n);
    }
    Reply ack(w::Op op,std::uint32_t id){
        assert(!acks.empty());const auto& b=acks.back();w::Frame f{};Reply r{};
        assert(w::decode(b.data(),b.size(),f)&&w::parse_ack(f,op,id,r));return r;
    }
};
std::vector<std::uint8_t> manifest(){
    Manifest m{};m.board[0]=8;m.version=2;m.image_bytes=1;m.digest[0]=9;m.nonce[0]=2;
    const auto bytes=w::canonical(m);std::vector<std::uint8_t> p(bytes.begin(),bytes.end());
    p.resize(90+256);w::put16(p.data()+88,256);return p;
}
void drain(UsbUpdatePump& p,Usb& l,std::uint32_t now){
    for(unsigned n=0;!l.rx.empty()&&p.state()==UsbUpdatePump::State::active&&n<32;++n){
        const auto before=l.reads;p.poll(now);assert(l.reads-before<=UsbUpdatePump::byte_budget);
    }
    assert(l.rx.empty()||p.state()!=UsbUpdatePump::State::active);
}
int main(){
    {
        Gate g;Mem m;Session s(g,m);Usb l;UsbUpdatePump p(s,l,0);
        l.push(w::Op::begin,1,manifest());drain(p,l,10);
        assert(l.ack(w::Op::begin,1).phase==Phase::receiving&&m.opened==1);
        std::vector<std::uint8_t> b(9);b.back()=7;
        l.push(w::Op::block,2,b);drain(p,l,20);
        l.push(w::Op::block,2,b);drain(p,l,21);assert(m.writes==1);
        l.push(w::Op::finalize,3,{});drain(p,l,30);assert(l.ack(w::Op::finalize,3).phase==Phase::staged);
        l.push(w::Op::activate,4,{});drain(p,l,40);
        assert(p.state()==UsbUpdatePump::State::activation_acknowledged&&m.activations==1);
        assert(l.ack(w::Op::activate,4).phase==Phase::awaiting_reboot);
    }
    {
        Gate g;Mem m;Session s(g,m);Usb l;UsbUpdatePump p(s,l,0);
        l.push(w::Op::begin,1,manifest());l.a.authenticated=false;
        assert(p.poll(0)==UsbUpdatePump::State::closed&&m.opened==0&&l.reads==0&&l.closes==1);
    }
    {
        Gate g;Mem m;Session s(g,m);Usb l;UsbUpdatePump p(s,l,0);
        l.push(w::Op::begin,1,manifest());l.fail_write=true;drain(p,l,0);
        assert(p.state()==UsbUpdatePump::State::closed&&m.opened==1&&m.aborts==1&&m.activations==0);
    }
    {
        Gate g;Mem m;Session s(g,m);Usb l;UsbUpdatePump p(s,l,0);
        l.push(w::Op::begin,1,manifest());drain(p,l,1);
        l.lost=true;assert(p.poll(2)==UsbUpdatePump::State::closed&&m.aborts==1);
    }
    {
        Gate g;Mem m;Session s(g,m);Usb l;UsbUpdatePump p(s,l,0xfffffff0u);
        l.rx.push_back('C');p.poll(0xfffffff1u);
        assert(p.poll(2000)==UsbUpdatePump::State::closed&&m.opened==0);
    }
    {
        Gate g;Mem m;Session s(g,m);Usb l;UsbUpdatePump p(s,l,0);
        assert(p.poll(UsbUpdatePump::inactivity_ms)==UsbUpdatePump::State::closed&&l.closes==1);
    }
}
