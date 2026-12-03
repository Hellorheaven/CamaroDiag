#include "gmlan_identity.hpp"
#include <cassert>
using namespace cd::gmlan;
namespace {
constexpr std::string_view vin="1G1FA1RXXR0123456";
Data vin_reply(){Data d{0x5a,0x90};d.insert(d.end(),vin.begin(),vin.end());return d;}
struct Fake {
    unsigned calls{},mode{};
    bool active=true;
    int exchange(Bytes q,Data& r){
        assert(allowed_identity(q));++calls;
        if(q[1]==0x90)r=vin_reply();
        else if(q[1]==0xc1){
            r={0x5a,0xc1,0,0xc1,0x3d,0x3d};
            if(mode==1)r={0x7f,0x1a,0x31};
            if(mode==2)r={0x7f,0x1a,0x33};
            if(mode==3)r={0x5a,0xc1,1};
            if(mode==4&&calls>2)r.back()=0x3e;
        }else r={0x5a,0xc9,0,0xc1,0x3d,0x3d};
        if(mode==5&&calls==1)active=false;
        if(mode==6&&calls==1){r.clear();return 1;}
        return 0;
    }
};
Result run(Fake& f,std::string_view expected=vin){
    return read_stable(expected,[&](Bytes q,Data& r){return f.exchange(q,r);},[&]{return f.active;});
}
}
int main(){
    assert(allowed_identity(Data{0x1a,0x90}));
    for(const auto& bad:{Data{4},Data{0x1a,0x91},Data{0x1a,0xc1,0},Data{0x27,1}})
        assert(!allowed_identity(bad));
    assert(decode(0x90,vin_reply()).vin==vin);
    assert(decode(0xc1,Data{0x5a,0xc1,0,0,0,0}).state==State::empty_slot);
    assert(decode(0xc1,Data{0x5a,0xc1,0xff,0xff,0xff,0xff}).state==State::empty_slot);
    assert(decode(0xc1,Data{0x7f,0x1a,0x78}).state==State::malformed);
    for(unsigned mode=0;mode<=6;++mode){
        Fake f{};f.mode=mode;const auto r=run(f);
        assert(r.steps.size()==f.calls);
        if(mode<2){
            assert(r.completed&&r.first==r.second&&r.first.osid==0x00c13d3d);
            assert(r.first.did==(mode?0xc9:0xc1)&&f.calls==(mode?6:4));
        }else{
            constexpr std::string_view errors[]{"","","IDENTITY_DENIED","MALFORMED_IDENTITY",
                "IDENTITY_CHANGED","CONTEXT_CHANGED","TIMEOUT"};
            assert(!r.completed&&r.stop_reason==errors[mode]);
            if(mode==2||mode==3)assert(f.calls==2);
            if(mode>=5)assert(f.calls==1);
        }
    }
    Fake wrong{};const auto mismatch=run(wrong,"2G1FA1RXXR0123456");
    assert(!mismatch.completed&&mismatch.stop_reason=="VIN_MISMATCH"&&wrong.calls==1);
    Fake invalid{};assert(run(invalid,"bad").stop_reason=="INVALID_SCOPE"&&invalid.calls==0);
}
