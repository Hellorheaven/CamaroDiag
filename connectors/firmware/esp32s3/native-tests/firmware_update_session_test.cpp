#include "../src/firmware_update_session.h"
#include <cassert>
#include <vector>
using namespace cd::firmware_update;
struct Gate:Verifier{
    bool valid=true,used=false;
    bool verify(const Manifest&,const std::uint8_t*,std::size_t)override{return valid;}
    bool consume_nonce(const Nonce&)override{if(used)return false;used=true;return true;}
};
struct Memory:Medium{
    Identity id{};
    std::vector<std::uint8_t> staged;
    unsigned writes=0,aborts=0,activations=0;
    bool can_write=true,digest_ok=true,can_activate=true;
    Memory(){id.board[0]=7;id.version=1;id.inactive_capacity=4096;id.recovery_available=true;}
    Identity identity()override{return id;}
    bool begin(std::uint32_t n)override{staged.reserve(n);return true;}
    bool append(std::uint32_t offset,const std::uint8_t* b,std::size_t n)override{
        if(!can_write||offset!=staged.size())return false;
        staged.insert(staged.end(),b,b+n);++writes;return true;
    }
    bool verify(std::uint32_t n,const Digest&)override{return digest_ok&&n==staged.size();}
    bool activate(const Manifest&)override{if(!can_activate)return false;++activations;return true;}
    void abort()override{++aborts;}
};
Manifest package(){Manifest m{};m.board[0]=7;m.version=2;m.image_bytes=1025;m.digest[0]=9;m.nonce[0]=5;return m;}
int main(){
    const Admission usb{Route::usb,true,true,true};
    std::array<std::uint8_t,64> signature{};
    std::array<std::uint8_t,1024> block{};block[0]=1;
    const std::uint8_t last=2;
    {
        Gate g;Memory mem;Session s(g,mem);const auto m=package();
        assert(s.begin(usb,m,signature.data(),signature.size()).result==Result::ok);
        assert(s.block(usb,0,0,block.data(),block.size()).accepted_bytes==1024);
        assert(s.block(usb,0,0,block.data(),block.size()).result==Result::duplicate);
        assert(mem.writes==1);
        assert(s.block(usb,1,1024,&last,1).accepted_bytes==1025);
        assert(s.finalize(usb).phase==Phase::staged);
        assert(mem.activations==0);
        assert(s.activate(usb).phase==Phase::awaiting_reboot);
        assert(mem.activations==1);
        auto fresh=mem.id;fresh.version=m.version;fresh.running_digest=m.digest;
        assert(s.confirm_reboot(usb,fresh).phase==Phase::complete);
        assert(s.activate(usb).result==Result::invalid_state);
    }
    for(auto route:{Route::bluetooth,Route::wifi,Route::vehicle,Route::unknown}){
        Gate g;Memory mem;Session s(g,mem);auto a=usb;a.route=route;
        assert(s.begin(a,package(),signature.data(),signature.size()).result==Result::wrong_route);
        assert(mem.writes==0&&!g.used);
    }
    {
        Gate g;Memory mem;Session s(g,mem);g.valid=false;
        assert(s.begin(usb,package(),signature.data(),signature.size()).result==Result::authentication);
        assert(!g.used&&mem.writes==0);
    }
    {
        Gate g;Memory mem;Session s(g,mem);auto m=package();m.version=1;
        assert(s.begin(usb,m,signature.data(),signature.size()).result==Result::rollback);
        assert(!g.used);
    }
    {
        Gate g;Memory mem;Session s(g,mem);g.used=true;
        assert(s.begin(usb,package(),signature.data(),signature.size()).result==Result::authentication);
    }
    {
        Gate g;Memory mem;Session s(g,mem);assert(s.begin(usb,package(),signature.data(),signature.size()).result==Result::ok);
        assert(s.block(usb,0,0,block.data(),block.size()).result==Result::ok);
        auto modified=block;modified[0]=99;
        assert(s.block(usb,0,0,modified.data(),modified.size()).result==Result::sequence);
        assert(s.phase()==Phase::recovery_required&&mem.aborts==1&&mem.activations==0);
    }
    {
        Gate g;Memory mem;Session s(g,mem);assert(s.begin(usb,package(),signature.data(),signature.size()).result==Result::ok);
        assert(s.finalize(usb).result==Result::length&&mem.aborts==1);
    }
    {
        Gate g;Memory mem;Session s(g,mem);assert(s.begin(usb,package(),signature.data(),signature.size()).result==Result::ok);
        assert(s.block(usb,0,0,block.data(),block.size()).result==Result::ok);
        assert(s.block(usb,1,1024,&last,1).result==Result::ok);
        mem.digest_ok=false;
        assert(s.finalize(usb).result==Result::digest&&mem.activations==0);
    }
    {
        Gate g;Memory mem;Session s(g,mem);assert(s.begin(usb,package(),signature.data(),signature.size()).result==Result::ok);
        assert(s.disconnect().phase==Phase::recovery_required&&mem.aborts==1);
    }
    {
        Gate g;Memory mem;Session s(g,mem);assert(s.begin(usb,package(),signature.data(),signature.size()).result==Result::ok);
        assert(s.block(usb,0,0,block.data(),block.size()).result==Result::ok);
        assert(s.block(usb,1,1024,&last,1).result==Result::ok);
        assert(s.finalize(usb).result==Result::ok&&s.activate(usb).result==Result::ok);
        assert(s.confirm_reboot(usb,mem.id).result==Result::reboot_identity);
        assert(s.phase()==Phase::recovery_required);
    }
}
