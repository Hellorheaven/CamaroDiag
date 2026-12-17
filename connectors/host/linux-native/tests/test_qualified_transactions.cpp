#include "qualified_transactions.hpp"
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
    bool owner_stationary_consented()const override{return mode!=6;}
    std::optional<Identity> read_identity()override{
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
    assert(qualified_parameters().empty()&&qualified_actuators().empty());
}
