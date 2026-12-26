#include "qualified_transactions.hpp"
#include "../../../../tools/ecm-lab/synthetic_ecu.hpp"
#include <cassert>
namespace {
using namespace cd::qualified;
const Identity fixture{"1G1FA1RXXR0123456","E39","fixture-hw",12648907,"fixture-cal","fixture-cvn"};
struct ParamFake final:ParameterSession{
    int mode,writes{},reads{},backups{};bool entered{},changed{};
    explicit ParamFake(int m):mode(m){}
    WriteResult exclusive(const std::function<WriteResult()>& f)override{
        assert(!entered);entered=true;auto r=f();entered=false;return r;
    }
    bool same_connection()const override{return entered&&!(mode==5&&writes>0);}
    bool owner_stationary_consented()const override{return mode!=6&&!(mode==7&&reads>=2);}
    std::optional<Identity> read_identity()override{
        if(mode==8)throw std::runtime_error("Synthetic identity failure");
        if(!entered)return {};
        auto i=fixture;if(changed)i.cvn="changed-cvn";return i;
    }
    Data exchange(Bytes q,unsigned timeout)override{
        assert(entered&&timeout>0);
        const Data request(q.begin(),q.end());
        if(request==Data{0x22,0x12,0x34}){
            ++reads;return {0x62,0x12,0x34,static_cast<std::uint8_t>(mode==2&&reads==2?2:changed&&mode!=4?1:0)};
        }
        assert((request==Data{0x3b,0xa1,1}));++writes;changed=true;
        return mode==3?Data{0x7f,0x3b,0x31}:Data{0x7b,0xa1};
    }
    bool persist_original(const Parameter& d,Bytes original)override{
        ++backups;return entered&&mode!=1&&d.editor()==201&&original.size()==1&&original[0]==0;
    }
};
// Exercise the real transaction engine against the same independent stateful
// lab responder used by the standalone virtual ISO-TP tool. In-memory only.
struct LabParam final:ParameterSession {
    cd::lab::Ecu ecu;bool entered{};unsigned writes{},backups{};
    const bool admitted;
    explicit LabParam(cd::lab::Fault fault,bool allowed=true):ecu(fault,allowed),admitted(allowed){}
    WriteResult exclusive(const std::function<WriteResult()>& f)override{
        assert(!entered);entered=true;auto result=f();entered=false;return result;
    }
    bool same_connection()const override{return entered;}
    bool owner_stationary_consented()const override{return admitted;}
    std::optional<Identity> read_identity()override{return entered?std::optional<Identity>{fixture}:std::nullopt;}
    Data exchange(Bytes q,unsigned timeout)override{
        assert(entered&&timeout>0);
        if(!q.empty()&&(q[0]==0x3b||q[0]==0x2e))++writes;
        return ecu.exchange(q).value_or(Data{});
    }
    bool persist_original(const Parameter&,Bytes original)override{
        ++backups;return entered&&original.size()==1&&original[0]==0;
    }
};
struct LabActuator final:ActuatorSession {
    cd::lab::Ecu ecu;bool entered{};std::vector<Data> requests;
    explicit LabActuator(cd::lab::Fault fault,bool admitted=true):ecu(fault,admitted){}
    ControlResult exclusive(const std::function<ControlResult()>& f)override{
        assert(!entered);entered=true;auto result=f();entered=false;return result;
    }
    bool same_connection()const override{return entered;}
    bool fresh_admission(const Actuator&)override{
        return entered&&ecu.exchange(Data{0x22,0x12,0x36})==Data{0x62,0x12,0x36,1};
    }
    Data exchange(Bytes q,unsigned timeout)override{
        assert(entered&&timeout>0);requests.emplace_back(q.begin(),q.end());
        return ecu.exchange(q).value_or(Data{});
    }
    bool observe_effect(const Actuator&,unsigned budget)override{
        return entered&&budget<=750&&ecu.exchange(Data{0x22,0x12,0x35})==Data{0x62,0x12,0x35,1};
    }
};
struct ActFake final:ActuatorSession{
    int mode;bool entered{};std::vector<Data> requests;
    explicit ActFake(int m):mode(m){}
    ControlResult exclusive(const std::function<ControlResult()>& f)override{
        entered=true;auto r=f();entered=false;return r;
    }
    bool same_connection()const override{return entered&&!(mode==4&&!requests.empty());}
    bool fresh_admission(const Actuator&)override{return entered&&mode!=5;}
    Data exchange(Bytes q,unsigned timeout)override{
        assert(same_connection()&&timeout>0);requests.emplace_back(q.begin(),q.end());
        const auto& r=requests.back();
        if(r==Data{0xae,0x63,1})return mode==2?Data{0x7f,0xae,0x31}:Data{0xee,0x63};
        if(r==Data{0xae,0})return mode==3?Data{0x7f,0xae,0x31}:Data{0xee,0};
        assert((r==Data{0x20}));return {0x60};
    }
    bool observe_effect(const Actuator&,unsigned budget)override{return budget<=750&&mode==0;}
};
}
int main(){
    using namespace cd::qualified;
    // Synthetic response shapes: a write ACK echoes identifiers, not data.
    assert(matches_reply(Data{0x3b,0xa1,1},Data{0x7b,0xa1}));
    assert(!matches_reply(Data{0x3b,0xa1,1},Data{0x7b,0xa1,1}));
    assert(matches_reply(Data{0x2e,0x12,0x34,1},Data{0x6e,0x12,0x34}));
    assert(!matches_reply(Data{0x2e,0x12,0x34,1},Data{0x6e,0x12,0x35}));
    assert(matches_reply(Data{0xae,0x63,1},Data{0xee,0x63}));
    assert(!matches_reply(Data{0xae,0x63,1},Data{0xee,0x64}));
    assert(matches_reply(Data{0xae,0},Data{0xee,0}));
    assert(matches_reply(Data{0x20},Data{0x60}));
    assert(!matches_reply(Data{0x20},Data{0x60,0}));
    assert(matches_reply(Data{0x22,0x12,0x34},Data{0x62,0x12,0x34,1}));
    assert(!matches_reply(Data{0x22,0x12,0x34},Data{0x62,0x12,0x34}));
    assert(matches_reply(Data{0xae,0x63,1},Data{0x7f,0xae,0x78}));
    assert(!matches_reply(Data{0xae,0x63,1},Data{0x7f,0x22,0x78}));
    const Parameter p(201,fixture,0x1234,0xa1,Dialect::gmlan3b,1,{{0},{1}},"synthetic");
    const Data original{0},target{1};
    constexpr std::array<std::string_view,7> outcomes{"REQUESTED_VALUE_OBSERVED","BACKUP_FAILED","ORIGINAL_CHANGED",
        "WRITE_UNCONFIRMED","READBACK_MISMATCH","READBACK_UNCONFIRMED","REFUSED"};
    for(int mode=0;mode<static_cast<int>(outcomes.size());++mode){
        ParamFake f(mode);auto r=execute(p,original,target,f);
        assert(r.outcome==outcomes[mode]&&f.writes==((mode==0||mode==3||mode==4||mode==5)?1:0));
        assert(!r.flexfuel_activation_verified());
    }
    for(int mode:{7,8}){
        ParamFake f(mode);auto r=execute(p,original,target,f);
        assert(r.outcome=="REFUSED"&&f.writes==0&&f.backups==(mode==7?1:0)&&f.reads==(mode==7?2:0));
    }
    ParamFake unavailable(0);
    assert(execute_qualified(201,fixture,original,target,unavailable).outcome=="REFUSED");
    assert(unavailable.reads==0&&unavailable.writes==0&&unavailable.backups==0);
    ActFake no_actuator(0);
    assert(execute_qualified("HVAC_FIXTURE",fixture,no_actuator).outcome=="REFUSED"&&no_actuator.requests.empty());
    const Actuator a("HVAC_FIXTURE",fixture,0x63,{1},500,"synthetic");
    constexpr std::array<std::string_view,6> controls{"OBSERVED_ACTUATION","ECU_ACK_ONLY","ECU_REJECTED",
        "CLEANUP_FAILED","CLEANUP_FAILED","REFUSED"};
    for(int mode=0;mode<static_cast<int>(controls.size());++mode){
        ActFake f(mode);auto r=execute(a,f);
        assert(r.outcome==controls[mode]&&f.requests.size()==(mode==5?0u:mode==4?1u:3u));
    }
    using cd::lab::Fault;
    const Parameter uds(201,fixture,0x1234,0x1234,Dialect::uds2e,1,{{0},{1}},"synthetic");
    for(const auto fault:{Fault::normal,Fault::reject,Fault::wrong_ack,Fault::lost_ack,Fault::no_effect}){
        for(const auto* definition:{&p,&uds}){
            LabParam lab(fault);
            const auto result=execute(*definition,original,target,lab);
            const auto expected=fault==Fault::normal?"REQUESTED_VALUE_OBSERVED":
                fault==Fault::no_effect?"READBACK_MISMATCH":"WRITE_UNCONFIRMED";
            assert(result.outcome==expected&&lab.writes==1&&lab.backups==1);
            assert(!result.flexfuel_activation_verified());
        }
        LabActuator lab(fault);
        const auto result=execute(a,lab);
        assert(result.restored);
        assert(lab.ecu.exchange(Data{0x22,0x12,0x35})==Data({0x62,0x12,0x35,0}));
        if(fault==Fault::normal)assert(result.outcome=="OBSERVED_ACTUATION");
        if(fault==Fault::no_effect)assert(result.outcome=="ECU_ACK_ONLY");
        if(fault==Fault::reject)assert(result.outcome=="ECU_REJECTED");
        if(fault==Fault::lost_ack||fault==Fault::wrong_ack)assert(result.outcome=="ACTUATION_UNCONFIRMED");
    }
    for(const auto fault:{Fault::normal,Fault::reject,Fault::wrong_ack,Fault::lost_ack,Fault::no_effect}){
        for(const auto* definition:{&p,&uds}){
            LabParam denied_param(fault,false);
            const auto write=execute(*definition,original,target,denied_param);
            assert(write.outcome=="REFUSED"&&denied_param.writes==0&&denied_param.backups==0);
            assert(denied_param.ecu.exchange(Data{0x22,0x12,0x36})==Data({0x62,0x12,0x36,0}));
            assert(denied_param.ecu.exchange(Data{0x22,0x12,0x34})==Data({0x62,0x12,0x34,0}));
        }
        LabActuator denied(fault,false);
        const auto result=execute(a,denied);
        assert(result.outcome=="REFUSED"&&!result.acknowledged&&!result.effect);
        assert(denied.requests.empty());
        assert(denied.ecu.exchange(Data{0x22,0x12,0x35})==Data({0x62,0x12,0x35,0}));
    }
    assert(qualified_parameters().empty()&&qualified_actuators().empty());
}
