#include "j1979_can_network.hpp"
#include <algorithm>
#include <cassert>
#include <stdexcept>
using namespace cd::network;
namespace {
constexpr std::string_view vin="1G1YY22G965109876";
Frame positive(unsigned id,bool ext=false){
    return {id,ext,false,false,{6,0x41,0,0x80,0,0,1,0xcc}};
}
Frame negative(unsigned id,unsigned nrc,bool ext=false){
    return {id,ext,false,false,{3,0x7f,1,static_cast<std::uint8_t>(nrc),0xcc,0xcc,0xcc,0xcc}};
}
void address_families(){
    assert(functional_request(false).id==0x7df&&functional_request(true).id==0x18db33f1);
    assert(functional_request(false).data==std::vector<std::uint8_t>({2,1,0,0xcc,0xcc,0xcc,0xcc,0xcc}));
    for(unsigned i=0;i<8;++i){
        const auto pair=response_pair(0x7e8+i,false);
        assert(pair&&pair->tx==0x7e0+i&&pair->rx==0x7e8+i);
    }
    for(unsigned i=0;i<0xf0;++i){
        const auto pair=response_pair(0x18daf100|i,true);
        assert(pair&&pair->tx==(0x18da00f1|(i<<8))&&pair->rx==(0x18daf100|i));
    }
    assert(!response_pair(0x7df,false)&&!response_pair(0x7e7,false));
    assert(!response_pair(0x18daf1f0,true)&&!response_pair(0x18daf110,false)&&!response_pair(0x7e8,true));
}
void classification(){
    auto a=positive(0x7e8),b=positive(0x7e9),c=negative(0x7ea,0x11);
    auto pending=negative(0x7e8,0x78),unresolved=negative(0x7eb,0x78);
    auto conflicting=b;conflicting.data[3]=0;
    auto invalid=positive(0x7ec);invalid.data.pop_back();
    auto first_frame=positive(0x7e8);first_frame.data.assign(8,0x10);
    auto short_frame=positive(0x7e8);short_frame.data={6,0x41,0};
    assert(classify(first_frame,false)->state==State::invalid);
    assert(classify(short_frame,false)->state==State::invalid);
    auto unrelated=positive(0x100),rtr=a;rtr.rtr=true;
    auto ext=positive(0x18daf110,true);
    auto error=a;error.error=true;
    std::vector<Frame> frames{pending,a,a,b,conflicting,c,unresolved,invalid,unrelated,rtr,ext,error};
    const auto d=replay_discovery(false,true,frames,"",123);
    assert(d.completed&&d.eligible==std::vector<std::uint32_t>{0x7e8});
    assert(d.ignored==4&&d.responders.size()==5&&d.responders[0].frames.size()==3);
    assert(d.responders[1].classification.state==State::conflicting);
    assert(d.responders[2].classification.state==State::negative);
    assert(d.responders[3].classification.state==State::pending);
    assert(d.responders[4].classification.state==State::invalid);
    assert(report(d).find("\"physical_vehicle_verified\":false")!=std::string::npos);
    assert(report(d).find("CONFLICTING_RESPONSES")!=std::string::npos);
    assert(summary(d)=="7E8 [PASSED] \n7E9 [FAILED] CONFLICTING_RESPONSES\n"
        "7EA [NOT_TESTED] NRC_11\n7EB [NOT_TESTED] PENDING_WITHOUT_FINAL_RESPONSE\n"
        "7EC [FAILED] INVALID_PID00_FRAME\n");
    auto small_nrc=negative(0x7e8,1);
    assert(summary(replay_discovery(false,true,std::array{small_nrc},"",1))=="7E8 [NOT_TESTED] NRC_01\n");
    assert(summary(replay_discovery(true,true,std::array{ext},"",1))=="18DAF110 [PASSED] \n");
    CaptureMetadata meta{"can0","2026-02-28T15:00:00Z","2026-02-28T15:00:01Z",1500,180000};
    assert(valid_capture_metadata(meta));
    const auto contextual=report(d,&meta);
    assert(contextual.find("\"acquisition\":"+capture_metadata_json(meta))!=std::string::npos);
    assert(contextual.find("\"physical_context_verified\":false")!=std::string::npos);
    assert(report(d).find("\"acquisition\"")==std::string::npos);
    meta.started_at_utc="2024-02-29T23:59:60Z";assert(valid_capture_metadata(meta));
    meta.started_at_utc="2026-02-29T00:00:00Z";assert(!valid_capture_metadata(meta));
    meta.started_at_utc="2026-01-01T24:00:00Z";assert(!valid_capture_metadata(meta));
    meta.started_at_utc.clear();meta.finished_at_utc.clear();
    assert(capture_metadata_json(meta).find("\"started_at_utc\":null")!=std::string::npos);
    meta.interface="can0\n";
    assert(!valid_capture_metadata(meta));
    meta.interface="can0";meta.budget_ms=1499;assert(!valid_capture_metadata(meta));
    bool bad_metadata=false;
    try{(void)report(d,&meta);}catch(const std::invalid_argument&){bad_metadata=true;}
    assert(bad_metadata);
    auto forged=d;forged.eligible.push_back(0x7e9);
    const std::array<std::uint32_t,1> bad{0x7e9},good{0x7e8};
    assert(!valid_targets(forged,bad)&&!valid_targets(forged,good)&&valid_targets(d,good));
    assert(checked_discovery(d)==d);
    const auto rejects_discovery=[&](const Discovery& candidate){
        bool rejected=false;
        try{(void)checked_discovery(candidate);}catch(const std::invalid_argument&){rejected=true;}
        assert(rejected);
        rejected=false;
        try{(void)report(candidate);}catch(const std::invalid_argument&){rejected=true;}
        assert(rejected);
    };
    rejects_discovery(forged);
    auto wrong_count=d;++wrong_count.ignored;rejects_discovery(wrong_count);
    auto wrong_state=d;wrong_state.responders.front().classification.state=State::negative;rejects_discovery(wrong_state);
    auto wrong_frames=d;wrong_frames.responders.front().frames.clear();rejects_discovery(wrong_frames);
    auto no_answer=replay_discovery(false,true,{},"",20);
    assert(!no_answer.completed&&checked_discovery(no_answer)==no_answer);
    auto stopped=replay_discovery(false,true,frames,"CANCELLED",20);
    assert(checked_discovery(stopped)==stopped);
    const std::array<std::uint32_t,2> duplicate{0x7e8,0x7e8};
    assert(!valid_targets(d,duplicate));
    const std::array<std::uint32_t,1> functional{0x7df},other_family{0x18daf110};
    assert(!valid_targets(d,functional)&&!valid_targets(d,other_family));
    auto cancelled=replay_discovery(false,true,frames,"CANCELLED",10);
    assert(!cancelled.completed&&cancelled.eligible.empty()&&!valid_targets(cancelled,good));
    auto limited=replay_discovery(false,true,std::vector<Frame>(max_frames,a),"FRAME_LIMIT",10);
    assert(!limited.completed&&limited.eligible.empty());
    auto forged_limit=limited;forged_limit.completed=true;forged_limit.stop.clear();
    forged_limit.eligible={0x7e8};
    assert(!valid_targets(forged_limit,good));
    auto malformed=d;malformed.frames.front().data.resize(9);
    assert(!valid_targets(malformed,good));
    bool rejected=false;
    try{(void)replay_discovery(false,true,limited.frames,"",10);}
    catch(const std::invalid_argument&){rejected=true;}
    assert(rejected);
    auto negative_mixture=replay_discovery(false,true,std::array{a,negative(0x7e8,0x22)},"",10);
    assert(!negative_mixture.completed&&negative_mixture.responders[0].classification.state==State::conflicting);
}
void socket_context_refusal(){
    // Neither case may open a CAN socket or transmit a functional request.
    // These checks need no interface, CAN hardware or privileged process.
    unsigned checks=0;
    const auto cancelled=discover_socket("can0",false,100,[&]{
        ++checks;return false;
    });
    assert(checks==1&&!cancelled.sent&&!cancelled.completed&&
        cancelled.stop=="CANCELLED"&&cancelled.frames.empty()&&cancelled.eligible.empty());
    checks=0;
    const auto unavailable=discover_socket("can0",true,100,[&]()->bool{
        ++checks;throw std::runtime_error("context unavailable");
    });
    assert(checks==1&&!unavailable.sent&&!unavailable.completed&&
        unavailable.stop=="CANCELLED"&&unavailable.frames.empty()&&unavailable.eligible.empty());
    assert(checked_discovery(unavailable)==unavailable);
    assert(report(unavailable).find("\"stop_reason\":\"CANCELLED\"")!=std::string::npos);
}
void multi_ecu(){
    const auto d=replay_discovery(false,true,std::array{positive(0x7e8),positive(0x7e9)},"",100);
    const std::array<std::uint32_t,2> ids{0x7e8,0x7e9};
    std::uint64_t tick=100;
    unsigned opened=0;
    auto current=[](){return true;};
    auto clock=[&]{return tick;};
    auto scan=[&](Pair pair,unsigned left){
        assert(pair.rx==ids[opened]&&left==10000-opened*100);
        ++opened;tick+=100;
        return EcuReport{pair,"PASSED","","{\"completed\":true}"};
    };
    auto result=scan_selected(d,ids,vin,10000,clock,current,scan);
    assert(result.completed&&opened==2&&result.ecus.size()==2);
    assert(result.budget_ms==10000&&!result.budget_includes_discovery);
    assert(report(result).find("\"budget_scope\":\"PHYSICAL_ONLY\"")!=std::string::npos);
    assert(report(result).find("EXPLICIT_PHYSICAL_RESPONDER_SET")!=std::string::npos);
    const auto rejects_report=[](const Scan& candidate){
        bool rejected=false;
        try{(void)report(candidate);}catch(const std::invalid_argument&){rejected=true;}
        assert(rejected);
    };
    auto changed=result;changed.discovery.eligible.push_back(0x7ea);rejects_report(changed);
    changed=result;changed.ecus.pop_back();rejects_report(changed);
    changed=result;std::swap(changed.ecus[0],changed.ecus[1]);rejects_report(changed);
    changed=result;changed.selected[1]=changed.selected[0];rejects_report(changed);
    changed=result;changed.selected[1]=0x7ea;changed.ecus[1].pair={0x7e2,0x7ea};rejects_report(changed);
    changed=result;changed.ecus[0].status="UNKNOWN";rejects_report(changed);
    changed=result;changed.ecus[0].json.clear();rejects_report(changed);
    changed=result;changed.ecus[0].error="CANCELLED";rejects_report(changed);
    changed=result;changed.duration_ms=*changed.budget_ms;rejects_report(changed);
    changed=result;changed.budget_ms=0;rejects_report(changed);
    changed=result;changed.budget_ms.reset();changed.budget_includes_discovery=true;rejects_report(changed);
    changed=result;changed.vin="INVALID";rejects_report(changed);
    changed=result;changed.completed=false;rejects_report(changed);
    changed=result;changed.stop="CANCELLED";rejects_report(changed);
    const std::array<std::uint32_t,2> bad{0x7e8,0x7ea};
    opened=0;
    const std::array<std::uint32_t,2> duplicate{0x7e8,0x7e8};
    bool duplicate_denied=false;
    try{(void)scan_selected(d,duplicate,vin,10000,clock,current,scan);}
    catch(const std::invalid_argument&){duplicate_denied=true;}
    assert(duplicate_denied&&opened==0);
    auto forged=d;forged.eligible.push_back(0x7ea);
    bool forged_denied=false;
    try{(void)scan_selected(forged,ids,vin,10000,clock,current,scan);}
    catch(const std::invalid_argument&){forged_denied=true;}
    assert(forged_denied&&opened==0);
    auto refused=scan_selected(d,bad,vin,10000,clock,current,scan);
    assert(!refused.completed&&opened==0&&refused.stop=="SELECTED_RESPONDER_UNVERIFIED");
    assert(report(refused).find("SELECTED_RESPONDER_UNVERIFIED")!=std::string::npos);
    changed=refused;changed.ecus[0].json="{}";rejects_report(changed);
    auto fault=scan_selected(d,ids,vin,10000,clock,current,[&](Pair pair,unsigned){
        ++opened;return EcuReport{pair,"NOT_TESTED","VIN_MISMATCH","{}"};
    });
    assert(!fault.completed&&opened==1&&fault.ecus[1].error=="VIN_MISMATCH");
    assert(report(fault).find("VIN_MISMATCH")!=std::string::npos);
    changed=fault;changed.ecus[1].status="PASSED";changed.ecus[1].json="{}";changed.ecus[1].error.clear();rejects_report(changed);
    changed=fault;changed.ecus[1].error="CANCELLED";rejects_report(changed);
    changed=fault;changed.stop="CANCELLED";rejects_report(changed);
    changed=fault;changed.ecus[0].json.clear();rejects_report(changed);
    changed=fault;changed.ecus[0].status="FAILED";rejects_report(changed);
    assert(summary(fault)=="7E8 [PASSED] \n7E9 [PASSED] \n"
        "7E8 [NOT_TESTED] VIN_MISMATCH\n7E9 [NOT_TESTED] VIN_MISMATCH\n");
    opened=0;
    auto timeout=scan_selected(d,ids,vin,10000,clock,current,[&](Pair pair,unsigned){
        ++opened;tick+=10000;return EcuReport{pair,"PASSED","","{}"};
    });
    assert(!timeout.completed&&opened==1&&timeout.stop=="BUDGET_EXHAUSTED");
    opened=0;
    auto cancelled=scan_selected(d,ids,vin,10000,clock,[]{return false;},scan);
    assert(!cancelled.completed&&opened==0&&cancelled.stop=="CANCELLED");

    // A context provider can fail before or after a completed physical read.
    // The failure stops the sequence, but must not erase already returned bytes.
    opened=0;tick=1000;
    const auto context_unavailable=scan_selected(d,ids,vin,10000,clock,[]()->bool{
        throw std::runtime_error("context unavailable");
    },scan);
    assert(!context_unavailable.completed&&opened==0&&context_unavailable.stop=="CANCELLED");
    for(const auto& ecu:context_unavailable.ecus)
        assert(ecu.status=="NOT_TESTED"&&ecu.json.empty()&&ecu.error=="CANCELLED");
    unsigned context_reads=0;
    const auto context_lost=scan_selected(d,ids,vin,10000,clock,[&]()->bool{
        if(++context_reads==2)throw std::runtime_error("context lost");
        return true;
    },scan);
    assert(!context_lost.completed&&opened==1&&context_lost.stop=="CANCELLED");
    assert(context_lost.ecus[0].status=="NOT_TESTED"&&
        context_lost.ecus[0].json=="{\"completed\":true}");
    assert(context_lost.ecus[1].error=="CANCELLED"&&context_lost.ecus[1].json.empty());
    assert(report(context_lost).find("\"report\":{\"completed\":true}")!=std::string::npos);

    opened=0;
    const auto physical_failure=scan_selected(d,ids,vin,10000,clock,current,[&](Pair pair,unsigned){
        if(++opened==2)throw std::runtime_error("second physical read failed");
        return EcuReport{pair,"PASSED","","{}"};
    });
    assert(!physical_failure.completed&&opened==2&&physical_failure.stop=="PHYSICAL_SCAN_FAILED");
    assert(physical_failure.ecus[0].status=="PASSED"&&physical_failure.ecus[0].json=="{}");
    assert(physical_failure.ecus[1].status=="FAILED"&&physical_failure.ecus[1].json.empty());

    // A clock exception before any request and a regression after a
    // completed ECU both produce a bounded incomplete report.
    opened=0;
    auto clock_failure=scan_selected(d,ids,vin,10000,[]()->std::uint64_t{
        throw std::runtime_error("no clock");
    },current,scan);
    assert(!clock_failure.completed&&opened==0&&clock_failure.stop=="CLOCK_INVALID");
    assert(clock_failure.ecus[0].error=="CLOCK_INVALID"&&clock_failure.ecus[1].error=="CLOCK_INVALID");
    tick=1000;
    auto clock_regression=scan_selected(d,ids,vin,10000,clock,current,[&](Pair pair,unsigned){
        ++opened;--tick;
        return EcuReport{pair,"PASSED","","{\"completed\":true}"};
    });
    assert(!clock_regression.completed&&opened==1&&clock_regression.stop=="CLOCK_INVALID");
    assert(clock_regression.ecus[0].status=="NOT_TESTED"&&!clock_regression.ecus[0].json.empty());
    assert(clock_regression.ecus[1].error=="CLOCK_INVALID"&&clock_regression.ecus[1].json.empty());
    assert(report(clock_regression).find("CLOCK_INVALID")!=std::string::npos);

    // The native network API preserves the historical optional-VIN
    // read-only path, with a null declaration rather than a fabricated VIN.
    opened=0;tick=1000;
    const auto raw_network=scan_selected(d,ids,{},10000,clock,current,scan);
    assert(raw_network.completed&&opened==2&&raw_network.vin.empty());
    assert(report(raw_network).find("\"declared_vin\":null")!=std::string::npos);
    opened=0;
    bool invalid_vin=false;
    try{(void)scan_selected(d,ids,"INVALID",10000,clock,current,scan);}
    catch(const std::invalid_argument&){invalid_vin=true;}
    assert(invalid_vin&&opened==0);

    // The caller can carry its earlier discovery and persistence time
    // into the same clock budget, rather than renew it for physical reads.
    opened=0;tick=1500;
    auto whole=scan_selected(d,ids,vin,10000,clock,current,[&](Pair pair,unsigned remaining){
        assert(remaining==9500-opened*100);
        ++opened;tick+=100;
        return EcuReport{pair,"PASSED","","{}"};
    },1000);
    assert(whole.completed&&opened==2&&whole.duration_ms==700);
    assert(whole.budget_ms==10000&&whole.budget_includes_discovery);
    changed=whole;changed.duration_ms=99;rejects_report(changed);
    const auto whole_report=report(whole);
    assert(whole_report.find("\"budget_ms\":10000")!=std::string::npos);
    assert(whole_report.find("\"budget_scope\":\"TOTAL_DISCOVERY_AND_PHYSICAL\"")!=std::string::npos);
    CaptureMetadata context{"can0","2026-11-30T14:00:00Z","2026-11-30T14:00:01Z",1500,10000};
    const auto contextual=report(whole,&context);
    assert(contextual.find("\"acquisition\":"+capture_metadata_json(context))!=std::string::npos);
    assert(contextual.find("\"discovery\":"+report(whole.discovery))!=std::string::npos);
    context.budget_ms=10001;
    bool bad_context=false;
    try{(void)report(whole,&context);}catch(const std::invalid_argument&){bad_context=true;}
    assert(bad_context);
    opened=0;tick=11000;
    auto expired=scan_selected(d,ids,vin,10000,clock,current,scan,1000);
    assert(!expired.completed&&opened==0&&expired.duration_ms==10000);
    assert(expired.stop=="BUDGET_EXHAUSTED");
    tick=999;
    auto future_start=scan_selected(d,ids,vin,10000,clock,current,scan,1000);
    assert(!future_start.completed&&opened==0&&future_start.stop=="CLOCK_INVALID");
    tick=1050;
    auto contradictory_start=scan_selected(d,ids,vin,10000,clock,current,scan,1000);
    assert(!contradictory_start.completed&&opened==0&&contradictory_start.stop=="CLOCK_INVALID");
    tick=1500;
    auto unverified=scan_selected(d,bad,vin,10000,clock,current,scan,1000);
    assert(!unverified.completed&&opened==0&&unverified.duration_ms==500);
    assert(unverified.stop=="SELECTED_RESPONDER_UNVERIFIED");

    // Context revalidation is not free time. No ECU opens if admission
    // consumes the budget, and a slow final check cannot promote a row.
    opened=0;tick=1000;
    const auto before_deadline=scan_selected(d,ids,vin,10000,clock,[&]{
        tick+=10000;return true;
    },[&](Pair pair,unsigned){
        ++opened;return EcuReport{pair,"PASSED","","{}"};
    });
    assert(!before_deadline.completed&&opened==0&&before_deadline.duration_ms==10000);
    assert(before_deadline.stop=="BUDGET_EXHAUSTED");

    opened=0;tick=1000;
    unsigned checks=0;
    const auto after_deadline=scan_selected(d,ids,vin,10000,clock,[&]{
        if(++checks==2)tick+=10000;
        else tick+=25;
        return true;
    },[&](Pair pair,unsigned remaining){
        assert(remaining==9975);
        ++opened;tick+=10;
        return EcuReport{pair,"PASSED","","{}"};
    });
    assert(!after_deadline.completed&&opened==1&&after_deadline.stop=="BUDGET_EXHAUSTED");
    assert(after_deadline.duration_ms==10035);
    assert(after_deadline.ecus[0].status=="NOT_TESTED"&&!after_deadline.ecus[0].json.empty());
    assert(after_deadline.ecus[1].error=="BUDGET_EXHAUSTED");

    for(const auto& response:std::array{
        EcuReport{{0x7e0,0x7e8},"PASSED","",""},
        EcuReport{{0x7e0,0x7e8},"PASSED","TRANSPORT_ERROR","{}"},
        EcuReport{{0x7e0,0x7e8},"UNKNOWN","","{}"},
        EcuReport{{0x7e0,0x7e8},"NOT_TESTED","","{}"},
        EcuReport{{0x7e0,0x7e8},"NOT_TESTED","VIN_MISMATCH",""},
        EcuReport{{0x7e0,0x7e8},"FAILED","TRANSPORT_UNAVAILABLE",""},
        EcuReport{{0x7e0,0x7e8},"FAILED","PHYSICAL_SCAN_FAILED","{}"},
        EcuReport{{0x7e0,0x7e8},"NOT_TESTED","PHYSICAL_SCAN_FAILED",""},
        EcuReport{{0x7e1,0x7e9},"PASSED","","{}"}}){
        opened=0;tick=1000;
        const auto invalid=scan_selected(d,ids,vin,10000,clock,current,[&](Pair,unsigned){
            ++opened;return response;
        });
        assert(!invalid.completed&&opened==1&&invalid.stop=="PHYSICAL_SCAN_FAILED");
        assert(invalid.ecus[0].status=="FAILED"&&invalid.ecus[0].json.empty());
        assert(invalid.ecus[1].status=="NOT_TESTED"&&invalid.ecus[1].error==invalid.stop);
    }
}
}
int main(){address_families();classification();socket_context_refusal();multi_ecu();}
