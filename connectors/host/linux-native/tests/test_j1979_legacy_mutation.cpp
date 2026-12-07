#include "j1979_legacy_mutation_inspection.hpp"
#include <algorithm>
#include <cassert>
#include <deque>
#include <cstdio>
#include "native_json.hpp"
#include <utility>
using namespace cd::legacy;
namespace {
constexpr std::string_view vin="1G1YY22G965109876";
std::string wire(Protocol p,unsigned s,Data payload){
    Data raw;
    if(p==Protocol::kwp_slow||p==Protocol::kwp_fast)
        raw={std::uint8_t(0x80|payload.size()),0xf1,std::uint8_t(s)};
    else raw={std::uint8_t(p==Protocol::pwm?0x41:0x48),0x6b,std::uint8_t(s)};
    raw.insert(raw.end(),payload.begin(),payload.end());raw.push_back(checksum(p,raw));return hex(raw)+"\r";
}
struct Fake:Link{
    Protocol p;
    std::deque<std::pair<std::string,std::string>> script;
    unsigned mutation_count{};
    bool baseline{},intent{},fail_mutation{},delay_intent{},fail_baseline{},cancel_after_intent{},revoked{},metadata{};
    std::string baseline_json,intent_json;
    explicit Fake(Protocol protocol):p(protocol){}
    void add(std::string cmd,std::string raw){script.emplace_back(std::move(cmd),std::move(raw));}
    void configure(){
        add("ATZ","ELM327");
        for(const char* cmd:{"ATE0","ATL0","ATS1","ATH1"})add(cmd,"OK");
        add("ATSP"+std::to_string(static_cast<unsigned>(p)),"OK");
        add(p==Protocol::pwm?"ATSH616AF1":p==Protocol::kwp_slow||p==Protocol::kwp_fast?"ATSHC033F1":"ATSH686AF1","OK");
    }
    std::string command(std::string_view cmd,unsigned timeout)override{
        assert(timeout>0&&timeout<=4000&&!script.empty()&&script.front().first==cmd);
        auto answer=std::move(script.front().second);script.pop_front();
        if(cmd=="04"||cmd=="08010000000000"){
            assert(baseline&&intent&&mutation_count==0);++mutation_count;
            if(fail_mutation)throw TransportError("SIMULATED_DISCONNECT");
        }
        return answer;
    }
    std::string pair(Data payload){
        return wire(p,0x10,payload)+wire(p,0x20,payload);
    }
    void scope(bool extra=false){add("0100",pair({0x41,0,0,0,0,0})+
        (extra?wire(p,0x30,{0x41,0,0,0,0,0}):std::string{}));}
    void probe(){add("ATDPN",std::to_string(static_cast<unsigned>(p)));}
    void identity(std::string_view value=vin){
        add("0901",pair({0x49,1,5}));
        Data raw(3,0);raw.insert(raw.end(),value.begin(),value.end());
        std::string rows;
        for(unsigned i=0;i<5;++i){
            Data data{0x49,2,std::uint8_t(i+1)};data.insert(data.end(),raw.begin()+4*i,raw.begin()+4*i+4);
            rows+=pair(data);
        }
        add("0902",rows);
    }
    void parked(bool moving=false){
        add("010D",wire(p,0x10,{0x41,0x0d,std::uint8_t(moving?5:0)})+wire(p,0x20,{0x7f,1,0x12}));
        if(!moving)add("010C",wire(p,0x10,{0x41,0x0c,0,0}));
    }
    void snapshot(bool remaining=false,bool missing_pending=false,bool permanent=false,bool pending=false){
        add("03",pair({0x43,0,std::uint8_t(remaining?0x33:0),0,0,0,0}));
        add("07",missing_pending?"NO DATA":wire(p,0x10,{0x47,0,0,0,0,0,0})+
            wire(p,0x20,{0x47,0,std::uint8_t(pending?0x33:0),0,0,0,0}));
        add("0A",permanent?wire(p,0x10,{0x4a,0x01,0x23,0,0,0,0}):"NO DATA");
        add("0101",pair({0x41,1,0,0,0,0}));
    }
    void admission(MutationOperation op){
        configure();scope();probe();identity();
        if(op==MutationOperation::clear)snapshot(true);
        else add("08000000000000",wire(p,0x10,{0x48,0,0,0x80,0,0,0})+wire(p,0x20,{0x48,0,0,0,0,0,0}));
        scope();parked();
    }
    void recheck(MutationOperation op=MutationOperation::clear){
        probe();scope();identity();
        if(op==MutationOperation::evap)add("08000000000000",wire(p,0x10,{0x48,0,0,0x80,0,0,0})+wire(p,0x20,{0x48,0,0,0,0,0,0}));
        parked();
    }
    void after(bool remaining=false,bool pending_missing=false,std::string_view final_vin=vin){snapshot(remaining,pending_missing);scope();identity(final_vin);}
};
MutationPlan plan(Protocol p,MutationOperation op){
    return {p,op,std::string(vin),0x10,60000,{0x10,0x20}};
}
template<class F>void rejects(F f){bool rejected=false;try{f();}catch(const std::invalid_argument&){rejected=true;}assert(rejected);}
MutationResult run(Fake& f,MutationOperation op,bool fail_intent=false){
    Elm elm(f,f.p,true,[]{return true;});elm.configure();
    MutationSession session(elm);
    std::uint64_t tick=100;
    const auto p=plan(f.p,op);
    auto clock=[&]{return tick++;};
    const auto current=[&](){return !f.revoked;};
    auto add_metadata=[&](MutationResult& r,std::string finish){
        if(f.metadata)r.host=MutationHostMetadata{"/dev/ttyUSB0","native-cxx20",
            "2026-12-02T09:00:00Z",std::move(finish),38400};
    };
    auto journal=[&](std::string_view stage,const MutationResult& r){
        assert(!r.attempted);
        auto saved=r;saved.outcome=stage;
        add_metadata(saved,stage=="BASELINE"?"2026-12-02T09:00:01Z":"2026-12-02T09:00:02Z");
        if(stage=="BASELINE"){
            assert(!f.baseline&&!f.intent);
            if(f.fail_baseline)throw TransportError("SIMULATED_BASELINE_FAILURE");
            f.baseline=true;f.baseline_json=mutation_report(saved);
        }
        else{
            assert(stage=="INTENT"&&f.baseline&&!f.intent&&r.baseline_saved);
            if(fail_intent)throw TransportError("SIMULATED_DISK_FAILURE");
            f.intent=true;f.intent_json=mutation_report(saved);
            if(f.delay_intent)tick+=5001;
            if(f.cancel_after_intent)f.revoked=true;
        }
    };
    rejects([&]{session.run(p,false,true,clock,current,journal);});
    rejects([&]{session.run(p,true,false,clock,current,journal);});
    auto result=session.run(p,true,true,clock,current,journal);
    add_metadata(result,"2026-12-02T09:00:03Z");
    rejects([&]{session.run(p,true,true,clock,current,journal);});
    const auto checked=inspect_mutation(mutation_report(result),f.baseline_json,f.intent_json,vin);
    assert(checked.result.outcome==result.outcome&&checked.result.attempted==result.attempted);
    assert(checked.baseline_correlated==f.baseline&&checked.intent_correlated==f.intent);
    MutationSession another(elm);
    rejects([&]{another.run(p,true,true,clock,current,journal);});
    return result;
}

void scope_validation(){
    const auto good=plan(Protocol::vpw,MutationOperation::clear);
    assert(good.valid());
    auto p=good;p.protocol=static_cast<Protocol>(6);assert(!p.valid());
    p=good;p.operation=static_cast<MutationOperation>(0);assert(!p.valid());
    p=good;p.sources.clear();assert(!p.valid());
    p=good;p.engine=0x30;assert(!p.valid());
    for(auto invalid:{0u,0xf1u,0xffu,256u}){p=good;p.sources.insert(invalid);assert(!p.valid());}
    p=good;p.budget_ms=999;assert(!p.valid());p.budget_ms=60001;assert(!p.valid());
    p=good;p.vin[0]='Q';assert(!p.valid());
    p=good;p.vin.pop_back();assert(!p.valid());
    p=good;for(unsigned i=1;i<=33;++i)p.sources.insert(i);assert(!p.valid());
}

void variants(){
    for(unsigned n=1;n<=5;++n){
        const auto p=static_cast<Protocol>(n);
        Fake clear(p);clear.admission(MutationOperation::clear);clear.recheck();
        clear.add("04",clear.pair({0x44}));clear.after();
        const auto result=run(clear,MutationOperation::clear);
        assert(result.attempted&&result.complete_ack&&result.baseline_saved&&result.intent_saved);
        assert(result.outcome=="ACKNOWLEDGED_READBACK"&&result.reason.empty()&&clear.mutation_count==1&&clear.script.empty());
        assert(result.before.at(0x10).at(3)->size()==1&&result.after.at(0x10).at(3)->empty());
        assert(!result.after.at(0x10).at(10));
        const auto json=mutation_report(result);
        assert(json.find("\"whole_vehicle_coverage_verified\":false")!=std::string::npos);
        assert(json.find("\"permits_automatic_retry\":false")!=std::string::npos);
        const auto checked=inspect_mutation(json,clear.baseline_json,clear.intent_json,vin);
        assert(checked.sequence_complete&&checked.fresh_checks&&checked.baseline_correlated&&checked.intent_correlated);
        rejects([&]{inspect_mutation(json,clear.baseline_json,{},vin);});
        rejects([&]{inspect_mutation(json,{},clear.intent_json,vin);});
        rejects([&]{inspect_mutation(json,clear.baseline_json,clear.intent_json,"1G1YY22G965109877");});
        auto forged=result;forged.after.at(0x10).at(3)=std::vector<std::string>{"P0133"};
        rejects([&]{inspect_mutation(mutation_report(forged),clear.baseline_json,clear.intent_json,vin);});
        forged=result;forged.observations.back().frames.clear();
        rejects([&]{inspect_mutation(mutation_report(forged),clear.baseline_json,clear.intent_json,vin);});
        forged=result;forged.observations.push_back(forged.observations.back());
        rejects([&]{inspect_mutation(mutation_report(forged),clear.baseline_json,clear.intent_json,vin);});
        Fake evap(p);evap.admission(MutationOperation::evap);evap.recheck(MutationOperation::evap);
        evap.add("08010000000000",wire(p,0x10,{0x48,1,0,0,0,0,0}));
        auto e=run(evap,MutationOperation::evap);
        assert(e.outcome=="ACKNOWLEDGED"&&e.reason=="LEAK_TEST_NOT_PERFORMED"&&evap.mutation_count==1);
        assert(mutation_report(e).find("\"leak_test_performed\":false")!=std::string::npos);
        Fake refusal(p);refusal.admission(MutationOperation::evap);refusal.recheck(MutationOperation::evap);
        refusal.add("08010000000000",wire(p,0x10,{0x48,1,0x9a,0,0,0,0}));
        auto refused=run(refusal,MutationOperation::evap);
        assert(refused.outcome=="UNCERTAIN"&&refusal.mutation_count==1&&!refused.complete_ack);
        assert(refused.acknowledgments.at(0x10)=="REFUSED_LEGACY_DATA_A_9A");
        inspect_mutation(mutation_report(refused),refusal.baseline_json,refusal.intent_json,vin);
        auto old=refused;old.acknowledgments[0x10]="UNCERTAIN";
        inspect_mutation(mutation_report(old),refusal.baseline_json,refusal.intent_json,vin);
        auto forged_refusal=refused;forged_refusal.acknowledgments[0x10]="REFUSED_LEGACY_DATA_A_9B";
        rejects([&]{inspect_mutation(mutation_report(forged_refusal),refusal.baseline_json,refusal.intent_json,vin);});
        Fake malformed(p);malformed.admission(MutationOperation::evap);malformed.recheck(MutationOperation::evap);
        malformed.add("08010000000000",wire(p,0x10,{0x48,1,0x9a,1,0,0,0}));
        auto invalid=run(malformed,MutationOperation::evap);
        assert(invalid.outcome=="UNCERTAIN"&&malformed.mutation_count==1);
        assert(invalid.acknowledgments.at(0x10)=="UNCERTAIN");
    }
}
void failures(){
    constexpr auto p=Protocol::vpw;
    Fake disk(p);disk.admission(MutationOperation::clear);disk.recheck();
    auto d=run(disk,MutationOperation::clear,true);
    assert(d.baseline_saved&&!d.intent_saved&&!d.attempted&&disk.mutation_count==0);
    Fake stale(p);stale.admission(MutationOperation::clear);stale.recheck();stale.delay_intent=true;
    auto late=run(stale,MutationOperation::clear);
    assert(late.intent_saved&&!late.attempted&&stale.mutation_count==0&&late.reason=="STALE_STATIONARY_OR_IDENTITY_EVIDENCE");
    Fake moving(p);moving.admission(MutationOperation::clear);moving.probe();moving.scope();moving.identity();moving.parked(true);
    auto m=run(moving,MutationOperation::clear);
    assert(m.baseline_saved&&!m.attempted&&moving.mutation_count==0);
    Fake disconnected(p);disconnected.admission(MutationOperation::clear);disconnected.recheck();
    disconnected.add("04","NO DATA");disconnected.fail_mutation=true;
    auto x=run(disconnected,MutationOperation::clear);
    assert(x.attempted&&x.outcome=="UNCERTAIN"&&disconnected.mutation_count==1);
    Fake unknown(p);unknown.admission(MutationOperation::clear);unknown.recheck();
    unknown.add("04",wire(p,0x30,{0x44}));
    auto u=run(unknown,MutationOperation::clear);
    assert(u.attempted&&u.outcome=="UNCERTAIN"&&u.unexpected_sources.contains(0x30));
    Fake refused(p);refused.admission(MutationOperation::clear);refused.recheck();
    refused.add("04",wire(p,0x10,{0x44})+wire(p,0x20,{0x7f,4,0x22}));refused.after();
    auto r=run(refused,MutationOperation::clear);
    assert(r.outcome=="UNCERTAIN"&&r.acknowledgments.at(0x20)=="REFUSED_22");
    Fake remaining(p);remaining.admission(MutationOperation::clear);remaining.recheck();
    remaining.add("04",remaining.pair({0x44}));remaining.after(true);
    auto residual=run(remaining,MutationOperation::clear);
    assert(residual.reason=="DTCS_STILL_PRESENT"&&residual.outcome=="ACKNOWLEDGED_READBACK");
    Fake optional(p);optional.admission(MutationOperation::clear);optional.recheck();
    optional.add("04",optional.pair({0x44}));optional.after(false,true);
    assert(run(optional,MutationOperation::clear).reason=="PENDING_READBACK_UNAVAILABLE");
    Fake changed(p);changed.admission(MutationOperation::clear);changed.recheck();
    changed.add("04",changed.pair({0x44}));changed.after(false,false,"1G1YY22G965109877");
    auto identity=run(changed,MutationOperation::clear);
    assert(identity.complete_ack&&identity.outcome=="ACKNOWLEDGED_PARTIAL"&&identity.reason=="FINAL_IDENTITY_UNVERIFIED");
    auto bad=plan(p,MutationOperation::clear);bad.engine=0x30;assert(!bad.valid());
    bad=plan(p,MutationOperation::clear);bad.sources.insert(0xff);assert(!bad.valid());
    rejects([&]{mutation_response_frames(plan(p,MutationOperation::clear),Data{8,1,0,0,0,0,0},"NO DATA");});
    assert(!read_allowed(Data{4}));
}

void migrated_regressions(){
    constexpr auto p=Protocol::vpw;
    Fake baseline_failed(p);baseline_failed.admission(MutationOperation::clear);
    baseline_failed.fail_baseline=true;
    auto b=run(baseline_failed,MutationOperation::clear);
    assert(!b.baseline_saved&&!b.attempted&&baseline_failed.mutation_count==0&&b.outcome=="NOT_TESTED");
    Fake wrong_vin(p);wrong_vin.configure();wrong_vin.scope();wrong_vin.probe();
    wrong_vin.identity("1G1YY22G965109877");
    assert(!run(wrong_vin,MutationOperation::clear).attempted&&wrong_vin.mutation_count==0);
    Fake foreign(p);foreign.configure();foreign.scope(true);
    assert(!run(foreign,MutationOperation::clear).attempted&&foreign.mutation_count==0);
    Fake changed_scope(p);changed_scope.admission(MutationOperation::clear);changed_scope.probe();changed_scope.scope(true);
    auto changed=run(changed_scope,MutationOperation::clear);
    assert(changed.baseline_saved&&!changed.intent_saved&&!changed.attempted&&changed_scope.mutation_count==0);
    Fake cancel(p);cancel.admission(MutationOperation::clear);cancel.recheck();cancel.cancel_after_intent=true;
    auto stopped=run(cancel,MutationOperation::clear);
    assert(stopped.intent_saved&&!stopped.attempted&&cancel.mutation_count==0);
    Fake missing(p);missing.admission(MutationOperation::clear);missing.recheck();
    missing.add("04",wire(p,0x10,{0x44}));missing.after();
    auto uncertain=run(missing,MutationOperation::clear);
    assert(uncertain.attempted&&!uncertain.complete_ack&&uncertain.outcome=="UNCERTAIN"&&missing.mutation_count==1);
    Fake lost(p);lost.admission(MutationOperation::clear);lost.recheck();
    lost.add("04",lost.pair({0x44}));lost.add("03","BROKEN");
    auto partial=run(lost,MutationOperation::clear);
    assert(partial.attempted&&partial.complete_ack&&partial.outcome=="ACKNOWLEDGED_PARTIAL"&&lost.mutation_count==1);
    Fake second_evap(p);second_evap.configure();second_evap.scope();second_evap.probe();second_evap.identity();
    second_evap.add("08000000000000",second_evap.pair({0x48,0,0,0x80,0,0,0}));
    assert(!run(second_evap,MutationOperation::evap).attempted&&second_evap.mutation_count==0);
    for(unsigned n=1;n<=5;++n){
        const auto protocol=static_cast<Protocol>(n);
        Fake permanent(protocol);permanent.admission(MutationOperation::clear);permanent.recheck();
        permanent.add("04",permanent.pair({0x44}));permanent.snapshot(false,false,true);permanent.scope();permanent.identity();
        auto result=run(permanent,MutationOperation::clear);
        assert(result.outcome=="ACKNOWLEDGED_READBACK"&&result.reason.empty());
        assert(result.after.at(0x10).at(10)==std::vector<std::string>{"P0123"}&&!result.after.at(0x20).at(10));
        Fake pending(protocol);pending.admission(MutationOperation::clear);pending.recheck();
        pending.add("04",pending.pair({0x44}));pending.snapshot(false,false,false,true);pending.scope();pending.identity();
        auto residual=run(pending,MutationOperation::clear);
        assert(residual.reason=="DTCS_STILL_PRESENT"&&residual.after.at(0x20).at(7)==std::vector<std::string>{"P0033"});
    }
}
MutationResult metadata_fixture(Fake& f){
    f.metadata=true;f.admission(MutationOperation::clear);f.recheck();
    f.add("04",f.pair({0x44}));f.after();
    return run(f,MutationOperation::clear);
}
void metadata_regressions(){
    Fake f(Protocol::vpw);const auto result=metadata_fixture(f);
    const auto report=mutation_report(result);
    const auto checked=inspect_mutation(report,f.baseline_json,f.intent_json,vin);
    assert(checked.result.host&&checked.result.host->baud==38400&&checked.result.host->port=="/dev/ttyUSB0");
    auto bad=result;bad.host->baud=115200;
    rejects([&]{inspect_mutation(mutation_report(bad),f.baseline_json,f.intent_json,vin);});
    bad=result;bad.host->finished_at_utc="2026-02-30T09:00:03Z";
    rejects([&]{parse_mutation_report(mutation_report(bad));});
    bad=result;bad.host->finished_at_utc="2026-12-02T09:00:00Z";
    rejects([&]{inspect_mutation(mutation_report(bad),f.baseline_json,f.intent_json,vin);});
    bad=result;bad.host.reset();
    rejects([&]{inspect_mutation(mutation_report(bad),f.baseline_json,f.intent_json,vin);});
    auto fields=cd::json::parse(report).object();
    fields["variant"]=cd::json::Value{cd::json::Integer{"3"}};
    rejects([&]{parse_mutation_report(cd::json::serialize(cd::json::Value{fields}));});
    fields=cd::json::parse(report).object();fields.erase("port");
    rejects([&]{parse_mutation_report(cd::json::serialize(cd::json::Value{fields}));});
}
bool write_fixture(const char* path,std::string_view text){
    FILE* file=fopen(path,"wbx");if(!file)return false;
    const bool ok=fwrite(text.data(),1,text.size(),file)==text.size();
    return fclose(file)==0&&ok;
}
}
int main(int argc,char** argv){
    if(argc==5&&std::string_view(argv[1])=="--write-native-cli-fixture"){
        Fake f(Protocol::vpw);const auto result=metadata_fixture(f);
        return write_fixture(argv[2],mutation_report(result))&&write_fixture(argv[3],f.baseline_json)&&
            write_fixture(argv[4],f.intent_json)?0:2;
    }
    if(argc!=1)return 2;
    scope_validation();variants();failures();migrated_regressions();metadata_regressions();
    return 0;
}
