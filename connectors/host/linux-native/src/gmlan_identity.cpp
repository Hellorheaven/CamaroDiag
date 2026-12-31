#include "gmlan_identity.hpp"
#include "j1979_policy.h"
#include <utility>
#include <algorithm>
#include <set>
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

FlexFuelResult read_flexfuel_candidates(std::string_view expected,const Exchange& exchange,const Current& current,bool include_memory,bool include_boot_part){
    FlexFuelResult out{};out.memory_transport_available=include_memory;
    out.boot_part_transport_available=include_boot_part;
    out.before=read_stable(expected,exchange,current);
    if(!out.before.completed){out.stop_reason=out.before.stop_reason;return out;}
    if(out.before.first.osid!=12648907u){out.stop_reason="OTHER_OS";return out;}
    const auto observe_boot=[&](std::optional<BootPartObservation>& slot){
        BootPartObservation row{};
        if(!current())row.status="CONTEXT_CHANGED";
        else {
            Data response;
            row.transport_result=exchange(Data{0x1a,0xc0},response);
            if(!current())row.status="CONTEXT_CHANGED";
            else if(row.transport_result)row.status=row.transport_result==1?"TIMEOUT":"TRANSPORT_ERROR";
            else if(response.size()==3&&response[0]==0x7f&&response[1]==0x1a&&response[2]!=0){
                row.negative_code=response[2];row.status=response[2]==0x78?"PENDING":"NEGATIVE";
            }else if(const auto part=decode_boot_part(response)){
                row.part_number=part;row.status="POSITIVE";
            }else row.status="MALFORMED";
        }
        slot=std::move(row);
        if(slot->status!="POSITIVE"&&slot->status!="NEGATIVE"){
            out.stop_reason=slot->status;return false;
        }
        return true;
    };
    if(include_boot_part&&!observe_boot(out.boot_part_before))return out;
    for(const Data& q:{Data{0x22,0x20,0xa3},Data{0x22,0x4d,0x04}}){
        if(!current()){out.stop_reason="CONTEXT_CHANGED";return out;}
        FlexFuelObservation row{};row.request=q;row.transport_result=exchange(q,row.response);
        if(!current()){row.response.clear();row.status="CONTEXT_CHANGED";}
        else if(row.transport_result){row.response.clear();row.status=row.transport_result==1?"TIMEOUT":"TRANSPORT_ERROR";}
        else if(row.response.size()==3&&row.response[0]==0x7f&&row.response[1]==0x22&&row.response[2]!=0)
            row.status=row.response[2]==0x78?"PENDING":"NEGATIVE";
        else if(row.response.size()>=4&&row.response.size()<=67&&
                (q[1]!=0x20||row.response.size()==4)&&row.response[0]==0x62&&row.response[1]==q[1]&&row.response[2]==q[2])
            row.status="POSITIVE";
        else {row.response.clear();row.status="MALFORMED";}
        out.observations.push_back(std::move(row));
        const auto& status=out.observations.back().status;
        if(status!="POSITIVE"&&status!="NEGATIVE"){out.stop_reason=status;return out;}
    }
    if(include_memory)for(const auto& field:calibration_windows){
        if(!current()){out.stop_reason="CONTEXT_CHANGED";return out;}
        CalibrationObservation row{};row.field=field;
        const auto q=calibration_request(field);Data response;
        row.transport_result=exchange(q,response);
        if(!current())row.status="CONTEXT_CHANGED";
        else if(row.transport_result)row.status=row.transport_result==1?"TIMEOUT":"TRANSPORT_ERROR";
        else if(response.size()==3&&response[0]==0x7f&&response[1]==0x23&&response[2]!=0){
            row.negative_code=response[2];row.status=response[2]==0x78?"PENDING":"NEGATIVE";
        }else if(matches_e39_memory_reply(q,response)){
            row.status="POSITIVE";
            for(std::size_t i=5;i<response.size();++i)row.unsigned_raw=(row.unsigned_raw<<8)|response[i];
        }else row.status="MALFORMED";
        out.memory_observations.push_back(std::move(row));
        const auto& status=out.memory_observations.back().status;
        if(status!="POSITIVE"&&status!="NEGATIVE"){out.stop_reason=status;return out;}
    }
    if(include_boot_part){
        if(!observe_boot(out.boot_part_after))return out;
        if(out.boot_part_before!=out.boot_part_after){out.stop_reason="BOOT_PART_CHANGED";return out;}
    }
    out.after=read_stable(expected,exchange,current);
    if(!out.after.completed){out.stop_reason=out.after.stop_reason;return out;}
    if(!current()||out.before.first!=out.after.first){out.stop_reason="IDENTITY_CHANGED";return out;}
    out.completed=true;return out;
}

bool decode_failure_index(Bytes reply,FailureIndex& index){
    index={};
    if(reply.size()<3||reply.size()>131||reply[0]!=0x52||reply[1]!=1||
        reply[2]>1||(reply.size()-3)%4!=0)return false;
    FailureIndex parsed{};parsed.status=reply[2];
    std::set<RecordId> unique;
    for(std::size_t i=3;i<reply.size();i+=4){
        RecordId id{reply[i],reply[i+1],reply[i+2],reply[i+3]};
        if(!unique.insert(id).second)return false;
        parsed.ids.push_back(id);
    }
    index=std::move(parsed);return true;
}
bool matches_failure_record(const RecordId& id,Bytes reply) noexcept {
    return reply.size()>=6&&reply.size()<=4095&&reply[0]==0x52&&reply[1]==2&&
        std::equal(id.begin(),id.end(),reply.begin()+2);
}
FailureResult read_failure_records(std::string_view expected,const Exchange& exchange,const Current& current){
    FailureResult out{};
    if(!exchange||!current||!cd_j1979_native_vin(expected.data(),expected.size())){
        out.stop_reason="INVALID_SCOPE";return out;
    }
    const auto read=[&](Data request)->const Data*{
        if(!current()){out.stop_reason="CONTEXT_CHANGED";return nullptr;}
        FailureObservation row{};row.request=std::move(request);
        row.transport_result=exchange(row.request,row.response);
        if(row.response.size()>4095){row.response.clear();row.transport_result=-1;}
        out.steps.push_back(std::move(row));
        const auto& saved=out.steps.back();
        if(!current()){out.stop_reason="CONTEXT_CHANGED";return nullptr;}
        if(saved.transport_result){out.stop_reason=saved.transport_result==1?"TIMEOUT":"TRANSPORT_ERROR";return nullptr;}
        const auto& r=saved.response;
        if(r.size()==3&&r[0]==0x7f&&r[1]==saved.request[0]&&r[2]&&r[2]!=0x78){
            out.stop_reason=(r[2]==0x11||r[2]==0x12||r[2]==0x31)?"SERVICE_UNAVAILABLE":"SERVICE_DENIED";
            return nullptr;
        }
        return &r;
    };
    const auto vin=[&](std::string& target){
        const auto* r=read({0x1a,0x90});
        if(!r)return false;
        const auto field=decode(0x90,*r);
        if(field.state!=State::positive){out.stop_reason="MALFORMED_VIN";return false;}
        target=field.vin;
        if(target!=expected){out.stop_reason="VIN_MISMATCH";return false;}
        return true;
    };
    if(!vin(out.first_vin))return out;
    const auto* index=read({0x12,1});
    if(!index)return out;
    if(!decode_failure_index(*index,out.index)){
        out.stop_reason="MALFORMED_FAILURE_INDEX";return out;
    }
    out.index_observed=true;
    for(const auto& id:out.index.ids){
        Data request{0x12,2};request.insert(request.end(),id.begin(),id.end());
        const auto* record=read(std::move(request));
        if(!record)return out;
        if(!matches_failure_record(id,*record)){
            out.stop_reason="MALFORMED_FAILURE_RECORD";return out;
        }
    }
    if(!vin(out.final_vin))return out;
    if(!current()){out.stop_reason="CONTEXT_CHANGED";return out;}
    out.completed=true;return out;
}
}
