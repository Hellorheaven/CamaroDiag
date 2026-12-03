#include "gmlan_identity.hpp"
#include "j1979_policy.h"
#include <utility>
namespace cd::gmlan {
Field decode(std::uint8_t did,Bytes r){
    Field out{};
    if(did!=0x90&&did!=0xc1&&did!=0xc9)return out;
    if(r.size()==3&&r[0]==0x7f&&r[1]==0x1a&&r[2]&&r[2]!=0x78){
        out.nrc=r[2];
        out.state=(r[2]==0x11||r[2]==0x12||r[2]==0x31)?State::unsupported:State::denied;
        return out;
    }
    if(r.size()<3||r[0]!=0x5a||r[1]!=did)return out;
    if(did==0x90){
        if(r.size()!=19||!cd_j1979_native_vin(reinterpret_cast<const char*>(r.data()+2),17))return out;
        out.vin.assign(r.begin()+2,r.end());
    }else{
        if(r.size()!=6)return out;
        for(unsigned i=2;i<6;++i)out.osid=(out.osid<<8)|r[i];
        if(!out.osid||out.osid==0xffffffffu){
            out.osid=0;out.state=State::empty_slot;return out;
        }
    }
    out.state=State::positive;return out;
}
Result read_stable(std::string_view expected,const Exchange& exchange,const Current& current){
    Result out{};
    if(!exchange||!current||!cd_j1979_native_vin(expected.data(),expected.size())){
        out.stop_reason="INVALID_SCOPE";return out;
    }
    const auto read=[&](std::uint8_t did)->Field{
        if(!current()){out.stop_reason="CONTEXT_CHANGED";return {};}
        Observation row{};row.request={0x1a,did};
        row.transport_result=exchange(row.request,row.response);
        if(row.response.size()>4095){row.response.clear();row.transport_result=-1;}
        out.steps.push_back(std::move(row));
        const auto& saved=out.steps.back();
        if(!current()){out.stop_reason="CONTEXT_CHANGED";return {};}
        if(saved.transport_result){
            out.stop_reason=saved.transport_result==1?"TIMEOUT":"TRANSPORT_ERROR";return {};
        }
        const auto result=decode(did,saved.response);
        if(result.state==State::denied)out.stop_reason="IDENTITY_DENIED";
        if(result.state==State::malformed)out.stop_reason="MALFORMED_IDENTITY";
        return result;
    };
    const auto pass=[&](Identity& identity){
        const auto vin=read(0x90);
        if(!out.stop_reason.empty())return false;
        if(vin.state!=State::positive){out.stop_reason="VIN_UNAVAILABLE";return false;}
        identity.vin=vin.vin;
        if(identity.vin!=expected){out.stop_reason="VIN_MISMATCH";return false;}
        for(const std::uint8_t did:{std::uint8_t{0xc1},std::uint8_t{0xc9}}){
            const auto os=read(did);
            if(!out.stop_reason.empty())return false;
            if(os.state==State::positive){identity.osid=os.osid;identity.did=did;return true;}
        }
        out.stop_reason="OSID_UNAVAILABLE";return false;
    };
    if(!pass(out.first)||!pass(out.second))return out;
    if(!current()){out.stop_reason="CONTEXT_CHANGED";return out;}
    if(out.first!=out.second){out.stop_reason="IDENTITY_CHANGED";return out;}
    out.completed=true;return out;
}
}
