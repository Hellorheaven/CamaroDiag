#include "j1979_legacy_freeze_wire.hpp"
#include "j1979_legacy_freeze_history.hpp"
#include "j1979_legacy_journal.hpp"
#include <cstdio>
#include <algorithm>
#include <cassert>
#include <deque>
#include <utility>
using namespace cd::legacy;
namespace {
constexpr std::string_view VIN="1G1FA1E30D1234567";
constexpr std::string_view DIFFERENT="1G1FA1E30D1234568";
std::string wire(Protocol p,unsigned source,const Data& payload){
    Data frame;
    if(p==Protocol::kwp_slow||p==Protocol::kwp_fast)frame={std::uint8_t(0x80|payload.size()),0xf1,std::uint8_t(source)};
    else frame={std::uint8_t(p==Protocol::pwm?0x41:0x48),0x6b,std::uint8_t(source)};
    frame.insert(frame.end(),payload.begin(),payload.end());frame.push_back(checksum(p,frame));
    return hex(frame)+"\r";
}
std::string vin_rows(Protocol p,std::string_view value,unsigned source=0x10){
    Data bytes(3,0);bytes.insert(bytes.end(),value.begin(),value.end());
    std::string raw;
    for(unsigned i=0;i<5;++i){
        Data payload{0x49,2,std::uint8_t(i+1)};
        payload.insert(payload.end(),bytes.begin()+4*i,bytes.begin()+4*(i+1));
        raw+=wire(p,source,payload);
    }
    return raw;
}
using Trace=std::vector<FreezeExchange>;
void add(Trace& trace,std::string command,std::string raw){
    trace.push_back({std::move(command),std::move(raw),FreezeOutcome::received,10,true});
}
void identity(Trace& trace,Protocol p,std::string_view vin){
    add(trace,"0100",wire(p,0x10,{0x41,0,0,0,0,0})+wire(p,0x20,{0x41,0,0,0,0,0}));
    add(trace,"ATDPN",std::to_string(static_cast<unsigned>(p)));
    add(trace,"0900",wire(p,0x10,{0x49,0,1,0xc0,0,0,0}));
    add(trace,"0901",wire(p,0x10,{0x49,1,5}));
    add(trace,"0902",vin_rows(p,vin));
}
FreezePlan plan(){return {std::string(VIN),{0,7},{5,12},60000};}
Trace fixture(Protocol p){
    Trace t;identity(t,p,VIN);
    add(t,"020000",wire(p,0x10,{0x42,0,0,0x48,0x10,0,0}));
    add(t,"020200",wire(p,0x10,{0x42,2,0,1,0x33}));
    add(t,"020500",wire(p,0x10,{0x42,5,0,0x5a}));
    add(t,"020C00",wire(p,0x10,{0x42,12,0,0x1f,0x40}));
    add(t,"020200",wire(p,0x10,{0x42,2,0,1,0x33}));
    add(t,"020007",wire(p,0x10,{0x42,0,7,0x40,0,0,0}));
    add(t,"020207",wire(p,0x10,{0x42,2,7,0,0}));
    identity(t,p,VIN);return t;
}
template<class F>void rejects(F f){bool rejected=false;try{f();}catch(const std::invalid_argument&){rejected=true;}assert(rejected);}
struct Sim:Link{
    Trace trace;
    std::size_t index{};
    unsigned configured{};
    Protocol protocol;
    explicit Sim(Protocol p,Trace t):trace(std::move(t)),protocol(p){}
    std::string command(std::string_view request,unsigned timeout)override{
        assert(timeout>=1&&timeout<=4000);
        if(configured<7){
            const std::array<std::string,7> setup{"ATZ","ATE0","ATL0","ATS1","ATH1",
                "ATSP"+std::to_string(static_cast<unsigned>(protocol)),
                protocol==Protocol::pwm?"ATSH616AF1":protocol==Protocol::kwp_slow||protocol==Protocol::kwp_fast?"ATSHC033F1":"ATSH686AF1"};
            assert(setup[configured]==request);
            return configured++==0?"ELM327":"OK";
        }
        assert(index<trace.size()&&trace[index].command==request);
        const auto& row=trace[index++];
        if(row.outcome==FreezeOutcome::late)throw LateResponse(row.raw);
        return row.raw;
    }
};
void all_variants(){
    for(unsigned n=1;n<=5;++n){
        const auto p=static_cast<Protocol>(n);
        const auto t=fixture(p);
        for(std::size_t count=0;count<=t.size();++count){
            const auto progress=replay_freeze_prefix(p,0x10,plan(),std::span<const FreezeExchange>(t).first(count));
            assert(progress.consumed==count&&progress.recipe_ended==(count==t.size()));
            if(count<t.size())assert(progress.next_command&&*progress.next_command==t[count].command);
            else assert(!progress.next_command);
        }
        auto wrong_order=t;wrong_order.front().command="0900";
        rejects([&]{(void)replay_freeze_prefix(p,0x10,plan(),wrong_order);});
        const auto result=replay_freeze(p,0x10,plan(),t);
        assert(result.completed&&result.all_frames_stable&&result.identity_rechecked);
        assert(result.initial_vin==VIN&&result.final_vin==VIN);
        assert(result.frames.size()==2&&result.frames[0].state=="COMPLETE"&&result.frames[1].state=="ABSENT");
        assert(result.frames[0].read==std::set<unsigned>({5,12}));
        assert(result.other_sources==std::set<unsigned>{0x20});
        const auto capture=encode_freeze_capture({p,0x10,plan(),t});
        const auto decoded=decode_freeze_capture(capture);
        assert(decoded.plan==plan()&&decoded.trace==t&&decoded.protocol==p&&decoded.source==0x10);
        const auto verified=inspect_freeze_capture(capture,p,0x10,VIN);
        const cd::network::history::FreezeHostMetadata host{"/dev/ttyTEST","native-test",
            "2026-11-30T12:00:00Z","2026-11-30T12:00:01Z",""};
        const auto historical=cd::legacy::history::historical_legacy_freeze(capture,p,0x10,VIN,38400,host);
        const auto checked=cd::legacy::history::inspect_historical_freeze(historical,std::string(VIN));
        assert(checked.execution_completed&&checked.all_frames_stable&&checked.protocol_verified);
        assert(checked.link_checksum_verified);
        assert(historical.at("transport_exchanges").array().size()==t.size());
        assert(historical.at("result").at("steps").array().size()==result.steps.size());
        assert(historical.at("other_response_sources").array().front().string()=="20");
        assert(historical.at("observed_protocol").unsigned_integer()==n);
        for(bool cancelled:{false,true}){
            auto failure_host=host;failure_host.transport_problem=cancelled?"CANCELLED":"TRANSPORT_ERROR";
            const auto startup=cd::legacy::history::historical_legacy_freeze_startup_failure(plan(),p,0x10,38400,failure_host,cancelled);
            assert(!startup.at("execution_completed").boolean());
            assert(startup.at("observed_protocol").null()&&startup.at("transport_exchanges").array().empty());
            const auto checked_startup=cd::legacy::history::inspect_historical_freeze(startup,std::string(VIN));
            assert(!checked_startup.link_checksum_verified&&!checked_startup.protocol_verified);
            const auto proof=cd::json::parse_report(cd::legacy::history::historical_freeze_report(checked_startup));
            assert(!proof.at("legacy_checksums_independently_verified").boolean());
            const auto& row=startup.at("result").at("steps").array().front();
            assert(!row.at("transmission_attempted").boolean()&&row.at("response_hex").null());
        }
        rejects([&]{(void)cd::legacy::history::historical_legacy_freeze(capture,p,0x20,VIN,38400,host);});
        rejects([&]{(void)cd::legacy::history::historical_legacy_freeze(capture,p,0x10,DIFFERENT,38400,host);});
        rejects([&]{(void)cd::legacy::history::historical_legacy_freeze(capture,p,0x10,VIN,12345,host);});
        auto forged=historical.object();
        auto exchanges=forged.at("transport_exchanges").array();
        auto first=exchanges.front().object();first["selected_records_hex"]=cd::json::Value{cd::json::Value::Array{}};
        exchanges.front()=cd::json::Value{std::move(first)};forged["transport_exchanges"]=cd::json::Value{std::move(exchanges)};
        rejects([&]{(void)cd::legacy::history::inspect_historical_freeze(cd::json::Value{forged},std::string(VIN));});

        assert(freeze_report(result)==freeze_report(verified));
        assert(freeze_report(result).find("\"number\":2000")!=std::string::npos);
        assert(freeze_report(result).find("\"physical_vehicle_verified\":false")!=std::string::npos);
        rejects([&]{inspect_freeze_capture(capture,p,0x20,VIN);});
        rejects([&]{inspect_freeze_capture(capture,p,0x10,DIFFERENT);});
        auto corrupted=capture;corrupted[16]^=1;rejects([&]{decode_freeze_capture(corrupted);});
        corrupted=capture;corrupted.back()^=1;rejects([&]{decode_freeze_capture(corrupted);});
        corrupted=capture;corrupted.pop_back();rejects([&]{decode_freeze_capture(corrupted);});
        corrupted=capture;corrupted.push_back(0);rejects([&]{decode_freeze_capture(corrupted);});
        auto missing=t;missing.erase(missing.begin()+7);rejects([&]{replay_freeze(p,0x10,plan(),missing);});
        auto extra=t;extra.push_back(t.back());rejects([&]{replay_freeze(p,0x10,plan(),extra);});
        Sim sim(p,t);
        Elm elm(sim,p,true,[]{return true;});elm.configure();
        std::uint64_t now=100;
        const auto acquired=acquire_freeze(elm,0x10,plan(),[&]{return now++;},[]{return true;});
        assert(acquired.completed&&acquired.all_frames_stable&&sim.index==t.size());
        assert(replay_freeze(p,0x10,plan(),acquired.trace).all_frames_stable);
    }
}
void exact_request_deadline(){
    for(unsigned n=1;n<=5;++n){
        const auto p=static_cast<Protocol>(n);
        for(unsigned delay:{3999u,4000u,4001u}){
            auto t=fixture(p);
            if(delay>=4000)t.resize(1);
            Sim sim(p,t);
            Elm elm(sim,p,true,[]{return true;});elm.configure();
            const auto result=acquire_freeze(elm,0x10,plan(),[&]()->std::uint64_t{
                return 100u+(sim.index?delay:0u);
            },[]{return true;});
            assert(sim.index==t.size());
            if(delay<4000){
                assert(result.completed&&result.all_frames_stable&&result.identity_rechecked);
                assert(elm.ready());
                assert(result.trace.front().outcome==FreezeOutcome::received);
            }else{
                assert(!result.completed&&!result.identity_rechecked&&!elm.ready());
                assert(result.error=="BUDGET_EXHAUSTED"&&result.initial_vin.empty());
                assert(result.trace.size()==1&&result.trace.front().outcome==FreezeOutcome::late);
                assert(result.trace.front().raw==t.front().raw);
                const auto raw=encode_freeze_capture({p,0x10,plan(),result.trace});
                const auto checked=inspect_freeze_capture(raw,p,0x10,VIN);
                assert(!checked.completed&&checked.error==result.error);
            }
        }
    }
}
void outer_acquisition_failures(){
    for(unsigned n=1;n<=5;++n){
        const auto p=static_cast<Protocol>(n);
        // ATDPN has a shorter deadline than a diagnostic request.
        for(unsigned delay:{1999u,2000u,2001u}){
            auto t=fixture(p);
            if(delay>=2000)t.resize(2);
            Sim sim(p,t);
            Elm elm(sim,p,true,[]{return true;});elm.configure();
            const auto result=acquire_freeze(elm,0x10,plan(),[&]()->std::uint64_t{
                return 100u+(sim.index>=2?delay:0u);
            },[]{return true;});
            assert(sim.index==t.size());
            if(delay<2000){
                assert(elm.ready()&&result.completed&&result.identity_rechecked);
            }else{
                assert(!elm.ready()&&!result.completed&&!result.identity_rechecked);
                assert(result.error=="BUDGET_EXHAUSTED"&&result.trace.size()==2);
                assert(result.trace.back().outcome==FreezeOutcome::late);
                assert(result.trace.back().raw==t.back().raw&&result.trace.back().attempted);
                const auto raw=encode_freeze_capture({p,0x10,plan(),result.trace});
                assert(inspect_freeze_capture(raw,p,0x10,VIN).error==result.error);
                rejects([&]{(void)elm.exchange(Data{1,0},100);});
            }
        }
        // Context cancellation and a regressed campaign clock can occur
        // after a valid prompt. Neither must leave a usable Elm session.
        for(bool regress:{false,true}){
            auto t=fixture(p);t.resize(1);
            Sim sim(p,t);
            Elm elm(sim,p,true,[]{return true;});elm.configure();
            const auto result=acquire_freeze(elm,0x10,plan(),[&]()->std::uint64_t{
                return regress&&sim.index?99u:100u;
            },[&]{return regress||sim.index==0;});
            assert(sim.index==1&&!elm.ready()&&!result.completed);
            assert(result.error=="CONTEXT_CHANGED"&&result.initial_vin.empty());
            assert(result.trace.size()==1&&result.trace.front().attempted);
            assert(result.trace.front().outcome==FreezeOutcome::cancelled);
            assert(result.trace.front().raw.empty());
            const auto raw=encode_freeze_capture({p,0x10,plan(),result.trace});
            assert(inspect_freeze_capture(raw,p,0x10,VIN).error==result.error);
            rejects([&]{(void)elm.exchange(Data{1,0},100);});
        }
    }
}
void invalid_freeze_clock_evidence(){
    for(unsigned n=1;n<=5;++n){
        const auto p=static_cast<Protocol>(n);
        for(bool before:{false,true}){
            auto t=fixture(p);
            Sim sim(p,t);Elm elm(sim,p,true,[]{return true;});elm.configure();
            unsigned reads=0;
            Trace journal;
            const auto result=acquire_freeze(elm,0x10,plan(),[&]()->std::uint64_t{
                ++reads;
                // Reject a clock jump beyond the capture duration bound
                // before transmission or after the second prompt.
                return (before?reads>=4:sim.index>=2)?3600101u:100u;
            },[]{return true;},[&](const FreezeExchange& row){journal.push_back(row);});
            assert(!result.completed&&!elm.ready()&&result.error=="CONTEXT_CHANGED");
            assert(result.trace==journal&&journal.size()==2);
            assert(sim.index==(before?1u:2u));
            assert(journal.back().command=="ATDPN");
            assert(journal.back().outcome==FreezeOutcome::cancelled);
            assert(journal.back().attempted!=before&&journal.back().raw.empty());
            const auto capture=encode_freeze_capture({p,0x10,plan(),journal});
            assert(inspect_freeze_capture(capture,p,0x10,VIN).error==result.error);
        }
    }
}
void strict_frozen_width_revision(){
    for(unsigned n=1;n<=5;++n){
        const auto p=static_cast<Protocol>(n);
        for(std::uint8_t frame:{std::uint8_t(0),std::uint8_t(7)})
        for(unsigned width:{1u,2u,3u,4u}){
            Trace t;identity(t,p,VIN);
            const auto command=[&](std::uint8_t pid){return hex(Data{2,pid,frame});};
            add(t,command(0),wire(p,0x10,{0x42,0,frame,0xc0,0,0,0}));
            add(t,command(2),wire(p,0x10,{0x42,2,frame,1,0x33}));
            Data reply{0x42,1,frame};reply.resize(3+width,0);
            add(t,command(1),wire(p,0x10,reply));
            add(t,command(2),wire(p,0x10,{0x42,2,frame,1,0x33}));
            identity(t,p,VIN);
            const FreezePlan historic{std::string(VIN),{frame},{1},60000};
            auto strict=historic;strict.strict_frozen_widths=true;
            const auto old=encode_freeze_capture({p,0x10,historic,t});
            const auto current=encode_freeze_capture({p,0x10,strict,t});
            assert(old[3]==1&&current[3]==2);
            assert(decode_freeze_capture(old).plan==historic);
            assert(decode_freeze_capture(current).plan==strict);
            auto invalid=current;invalid[3]=3;
            rejects([&]{(void)decode_freeze_capture(invalid);});
            const auto legacy=inspect_freeze_capture(old,p,0x10,VIN);
            const auto checked=inspect_freeze_capture(current,p,0x10,VIN);
            assert(legacy.completed&&legacy.all_frames_stable);
            assert(checked.completed&&checked.identity_rechecked);
            assert(checked.all_frames_stable==(width==4));
            const auto& step=checked.steps[checked.frames[0].measurement_steps.front()];
            assert(step.status==(width==4?"RAW":"FAILED")&&step.response==reply);
            assert(freeze_report(checked).find("legacy-freeze-linux-v2")!=std::string::npos);
            assert(freeze_report(legacy).find("legacy-freeze-linux-v1")!=std::string::npos);
            const cd::network::history::FreezeHostMetadata host{"/dev/ttyTEST","native-test",
                "2026-12-08T12:00:00Z","2026-12-08T12:00:01Z",""};
            const auto v2=cd::legacy::history::historical_legacy_freeze(current,p,0x10,VIN,38400,host);
            assert(v2.at("schema").string()=="camarodiag-functional-j1979-legacy-freeze-v2");
            assert(v2.at("result").at("plan").at("strict_frozen_widths").boolean());
            const auto projected=cd::legacy::history::inspect_historical_freeze(v2,std::string(VIN));
            assert(projected.execution_completed==(width==4)&&projected.all_frames_stable==(width==4));
            assert(v2.at("execution_completed").boolean()==(width==4));
            if(width!=4){
                // Previous v2 exports could claim the loop completed. The
                // original archive remains readable, but no current success.
                auto archived=v2.object();
                archived["execution_completed"]=cd::json::Value{true};
                const auto old_status=cd::legacy::history::inspect_historical_freeze(
                    cd::json::Value{archived},std::string(VIN));
                assert(!old_status.execution_completed&&!old_status.all_frames_stable);
                archived["transport_problem"]=cd::json::Value{std::string("CANCELLED")};
                rejects([&]{(void)cd::legacy::history::inspect_historical_freeze(
                    cd::json::Value{archived},std::string(VIN));});
            }
            // The original native and historical recipes did not have
            // identical admission for malformed PID 01 on frame 00.
            if(frame!=0||width==4){
                const auto v1=cd::legacy::history::historical_legacy_freeze(old,p,0x10,VIN,38400,host);
                assert(v1.at("schema").string()=="camarodiag-functional-j1979-legacy-freeze-v1");
                assert(cd::legacy::history::inspect_historical_freeze(v1,std::string(VIN)).all_frames_stable);
            }else rejects([&]{(void)cd::legacy::history::historical_legacy_freeze(old,p,0x10,VIN,38400,host);});
            auto downgrade=v2.object();
            downgrade["schema"]=cd::json::Value{std::string("camarodiag-functional-j1979-legacy-freeze-v1")};
            rejects([&]{(void)cd::legacy::history::inspect_historical_freeze(cd::json::Value{downgrade},std::string(VIN));});
            const auto failure_host=cd::network::history::FreezeHostMetadata{host.label,host.version,
                host.started_at_utc,host.finished_at_utc,"TRANSPORT_ERROR"};
            const auto startup=cd::legacy::history::historical_legacy_freeze_startup_failure(
                strict,p,0x10,38400,failure_host,false);
            assert(startup.at("schema").string()=="camarodiag-functional-j1979-legacy-freeze-v2");
            assert(!cd::legacy::history::inspect_historical_freeze(startup,std::string(VIN)).execution_completed);
            for(std::size_t count=0;count<=t.size();++count){
                const auto prefix=replay_freeze_prefix(p,0x10,strict,std::span<const FreezeExchange>(t).first(count));
                assert(prefix.consumed==count&&prefix.recipe_ended==(count==t.size()));
            }
            Sim sim(p,t);Elm elm(sim,p,true,[]{return true;});elm.configure();
            std::uint64_t clock=100;
            const auto actual=acquire_freeze(elm,0x10,strict,[&]{return clock++;},[]{return true;});
            assert(actual.completed&&actual.identity_rechecked&&sim.index==t.size());
            assert(actual.all_frames_stable==checked.all_frames_stable);
            const auto sealed=encode_freeze_capture({p,0x10,strict,actual.trace});
            assert(freeze_report(actual)==freeze_report(inspect_freeze_capture(sealed,p,0x10,VIN)));
        }
    }
}
void numbered_frame(){
    for(unsigned n=1;n<=5;++n){
        const auto p=static_cast<Protocol>(n);
        Trace t;identity(t,p,VIN);
        add(t,"020007",wire(p,0x10,{0x42,0,7,0x40,0x10,0,0}));
        add(t,"020207",wire(p,0x10,{0x42,2,7,1,0x33}));
        add(t,"020C07",wire(p,0x10,{0x42,12,7,0x1f,0x40}));
        add(t,"020207",wire(p,0x10,{0x42,2,7,1,0x33}));
        identity(t,p,VIN);
        const FreezePlan selected{std::string(VIN),{7},{12},60000};
        const auto result=replay_freeze(p,0x10,selected,t);
        assert(result.completed&&result.frames[0].state=="COMPLETE");
        const auto json=freeze_report(result);
        assert(json.find("\"mode\":2,\"frame\":7,\"pid\":12")!=std::string::npos);
        assert(json.find("\"number\":2000")!=std::string::npos);
        t[7].raw=wire(p,0x10,{0x42,12,0,0x1f,0x40});
        const auto wrong=replay_freeze(p,0x10,selected,t);
        assert(wrong.frames[0].state=="PARTIAL");
        assert(freeze_report(wrong).find("\"number\":2000")==std::string::npos);
    }
}
void interrupted_and_corrupt(){
    const auto p=Protocol::vpw;
    auto trace=fixture(p);
    trace[9].raw=wire(p,0x10,{0x42,2,0,1,0x34});
    auto changed=replay_freeze(p,0x10,plan(),trace);
    assert(changed.completed&&!changed.all_frames_stable&&changed.frames[0].state=="CHANGED");
    assert(freeze_report(changed).find("\"number\":2000")==std::string::npos);
    trace=fixture(p);trace[8].raw=wire(p,0x10,{0x42,12,0,0x1f});
    auto malformed=replay_freeze(p,0x10,plan(),trace);
    assert(malformed.completed&&!malformed.all_frames_stable&&malformed.frames[0].state=="PARTIAL");
    trace=fixture(p);trace[8].raw=wire(p,0x20,{0x42,12,0,0x1f,0x40});
    auto other=replay_freeze(p,0x10,plan(),trace);
    assert(other.completed&&!other.all_frames_stable);
    trace=fixture(p);trace[1].raw="A2";trace.resize(2);
    auto mismatch=replay_freeze(p,0x10,plan(),trace);
    assert(!mismatch.completed&&mismatch.error=="PROTOCOL_MISMATCH");
    trace=fixture(p);trace[4].raw=vin_rows(p,DIFFERENT);trace.resize(5);
    auto wrong=replay_freeze(p,0x10,plan(),trace);
    assert(!wrong.completed&&wrong.error=="VIN_MISMATCH");
    trace=fixture(p);trace.back().raw=vin_rows(p,DIFFERENT);
    auto wrong_final=replay_freeze(p,0x10,plan(),trace);
    assert(!wrong_final.completed&&wrong_final.error=="FINAL_VIN_MISMATCH"&&!wrong_final.identity_rechecked);
    assert(freeze_report(wrong_final).find("\"number\":2000")==std::string::npos);
    trace=fixture(p);trace.resize(8);
    trace.back()={"020500","",FreezeOutcome::cancelled,0,false};
    auto cancelled=replay_freeze(p,0x10,plan(),trace);
    assert(!cancelled.completed&&cancelled.error=="CONTEXT_CHANGED");
    trace=fixture(p);trace.resize(6);trace.back().raw="NOT HEX";
    auto bad=replay_freeze(p,0x10,plan(),trace);
    assert(!bad.completed&&bad.error=="MALFORMED_LEGACY_RESPONSE");
    trace=fixture(p);trace[0].duration_ms=60000;
    rejects([&]{replay_freeze(p,0x10,plan(),trace);});
}
void ambiguous_selected_replies(){
    for(unsigned n=1;n<=5;++n){
        const auto p=static_cast<Protocol>(n);
        for(const std::size_t index:{std::size_t{0},std::size_t{2},std::size_t{3},std::size_t{8}}){
            auto trace=fixture(p);
            // Preserve a second checksum-valid record from the selected source;
            // it is ambiguous even if the application bytes are identical.
            const auto payload=index==0?Data{0x41,0,0,0,0,0}:
                index==2?Data{0x49,0,1,0xc0,0,0,0}:
                index==3?Data{0x49,1,5}:Data{0x42,12,0,0x1f,0x40};
            trace[index].raw+=wire(p,0x10,payload);
            const auto extra=trace;
            trace.resize(index+1);
            const auto replay=replay_freeze(p,0x10,plan(),trace);
            assert(!replay.completed&&!replay.identity_rechecked&&!replay.all_frames_stable);
            assert(replay.error=="AMBIGUOUS_SELECTED_RESPONSE");
            assert(replay.trace==trace&&replay.steps.back().response.empty());
            assert(replay_freeze_prefix(p,0x10,plan(),trace).recipe_ended);
            rejects([&]{(void)replay_freeze(p,0x10,plan(),extra);});
            const auto original=encode_freeze_capture({p,0x10,plan(),trace});
            assert(inspect_freeze_capture(original,p,0x10,VIN).error==replay.error);
            const cd::network::history::FreezeHostMetadata host{"/dev/ttyTEST","native-test",
                "2026-11-30T12:00:00Z","2026-11-30T12:00:01Z",""};
            const auto report=cd::legacy::history::historical_legacy_freeze(original,p,0x10,VIN,38400,host);
            const auto checked=cd::legacy::history::inspect_historical_freeze(report,std::string(VIN));
            assert(!checked.execution_completed&&!checked.all_frames_stable);
            assert(checked.link_checksum_verified);
            assert(report.at("transport_exchanges").array().size()==trace.size());
            const auto& terminal=report.at("transport_exchanges").array().back();
            assert(terminal.at("status").string()=="FAILED");
            assert(terminal.at("selected_records_hex").array().size()==2);
            Sim sim(p,trace);
            Elm elm(sim,p,true,[]{return true;});elm.configure();
            std::uint64_t now=100;
            const auto actual=acquire_freeze(elm,0x10,plan(),[&]{return now++;},[]{return true;});
            assert(actual.error==replay.error&&sim.index==trace.size());
        }
    }
}
void late_historical_measurement(){
    for(unsigned n=1;n<=5;++n){
        const auto p=static_cast<Protocol>(n);
        auto t=fixture(p);
        // Keep the first freeze measurement; the next reply arrived
        // after its deadline. Its bytes must not enter the measurements.
        t.resize(9);
        t.back().outcome=FreezeOutcome::late;
        const auto native=replay_freeze(p,0x10,plan(),t);
        assert(!native.completed&&native.error=="BUDGET_EXHAUSTED");
        Sim sim(p,t);
        Elm elm(sim,p,true,[]{return true;});elm.configure();
        std::uint64_t now=100;
        Trace journal;
        const auto acquired=acquire_freeze(elm,0x10,plan(),[&]{return now++;},[]{return true;},
            [&](const FreezeExchange& row){journal.push_back(row);});
        assert(!elm.ready()&&sim.index==t.size()&&!acquired.completed);
        assert(acquired.error=="BUDGET_EXHAUSTED"&&acquired.trace==journal);
        assert(journal.back().outcome==FreezeOutcome::late&&journal.back().raw==t.back().raw);
        assert(journal.back().attempted&&!journal.back().raw.empty());
        const auto replayed=replay_freeze(p,0x10,plan(),journal);
        assert(replayed.error==acquired.error&&!replayed.completed);
        const auto capture=encode_freeze_capture({p,0x10,plan(),t});
        const cd::network::history::FreezeHostMetadata host{"/dev/ttyTEST","native-test",
            "2026-11-30T12:00:00Z","2026-11-30T12:00:05Z",""};
        const auto doc=cd::legacy::history::historical_legacy_freeze(capture,p,0x10,VIN,38400,host);
        const auto checked=cd::legacy::history::inspect_historical_freeze(doc,std::string(VIN));
        assert(!checked.execution_completed&&!checked.all_frames_stable);
        const auto& row=doc.at("result").at("steps").array().back();
        assert(row.at("transport_outcome").string()=="LATE_RESPONSE");
        assert(row.at("response_hex").string()=="420C001F40");
        assert(row.at("status").string()=="NOT_TESTED");
        assert(row.at("evidence").null());
        const auto& raw=doc.at("transport_exchanges").array().back();
        assert(raw.at("raw_response").string()==t.back().raw);
        assert(raw.at("detail").string()=="LATE_CORRELATED_RESPONSE");
        // A normalized late response is distinct from an old transcript
        // without decoded frames. Removing its payload must be detected.
        using V=cd::json::Value;
        auto altered=doc.object();
        auto rows=altered.at("transport_exchanges").array();
        auto last=rows.back().object();
        last["selected_records_hex"]=V{V::Array{}};
        rows.back()=V{last};altered["transport_exchanges"]=V{rows};
        rejects([&]{(void)cd::legacy::history::inspect_historical_freeze(V{altered},std::string(VIN));});
        last=raw.object();
        last["detail"]=V{std::string("LATE_RESPONSE")};
        rows.back()=V{last};altered["transport_exchanges"]=V{rows};
        rejects([&]{(void)cd::legacy::history::inspect_historical_freeze(V{altered},std::string(VIN));});
        // Late traffic with multiple selected or foreign frames is not
        // representable as a verified logical response in this format.
        auto mixed=t;
        mixed.back().raw+=wire(p,0x20,{0x42,12,0,0x1f,0x40});
        const auto mixed_capture=encode_freeze_capture({p,0x10,plan(),mixed});
        rejects([&]{(void)cd::legacy::history::historical_legacy_freeze(mixed_capture,p,0x10,VIN,38400,host);});
        mixed=t;
        mixed.back().raw+=t.back().raw;
        const auto ambiguous=encode_freeze_capture({p,0x10,plan(),mixed});
        rejects([&]{(void)cd::legacy::history::historical_legacy_freeze(ambiguous,p,0x10,VIN,38400,host);});
        // A VIN interrupted during any subquery is a historical logical
        // timeout. Preserve the actual terminal subquery without making
        // the earlier accepted fragments into a verified VIN.
        for(const unsigned index:{1u,2u,3u,4u,13u,14u,15u,16u}){
            for(const auto outcome:{FreezeOutcome::late,FreezeOutcome::budget}){
                auto partial=fixture(p);partial.resize(index+1);
                auto& terminal=partial.back();terminal.outcome=outcome;
                if(outcome==FreezeOutcome::budget){
                    terminal.raw.clear();terminal.attempted=false;terminal.duration_ms=0;
                }
                const auto identity_capture=encode_freeze_capture({p,0x10,plan(),partial});
                const auto native_result=inspect_freeze_capture(identity_capture,p,0x10,VIN);
                assert(!native_result.completed&&native_result.error=="BUDGET_EXHAUSTED");
                const auto exported=cd::legacy::history::historical_legacy_freeze(identity_capture,p,0x10,VIN,38400,host);
                const auto proof=cd::legacy::history::inspect_historical_freeze(exported,std::string(VIN));
                assert(!proof.execution_completed&&!proof.all_frames_stable);
                const auto& logical=exported.at("result").at("steps").array().back();
                assert(logical.at("request_hex").string()=="0902");
                assert(logical.at("transport_outcome").string()=="TIMEOUT");
                assert(logical.at("transmission_attempted").boolean()&&logical.at("response_hex").null());
                const auto& subquery=exported.at("transport_exchanges").array().back();
                assert(subquery.at("request_hex").string()==terminal.command);
                assert(subquery.at("selected_records_hex").array().empty());
                if(outcome==FreezeOutcome::late){
                    assert(subquery.at("raw_response").string()==terminal.raw);
                    assert(subquery.at("detail").string()==(terminal.command=="ATDPN"?"LATE_PROTOCOL":"LATE_RESPONSE"));
                }else{
                    assert(subquery.at("raw_response").null()&&subquery.at("detail").string()=="BUDGET");
                }
            }
        }
    }
}
void late_historical_transcript(){
    for(unsigned n=1;n<=5;++n){
        const auto p=static_cast<Protocol>(n);
        auto trace=fixture(p);
        trace[8]={"020C00","",FreezeOutcome::timeout,10,true};
        const auto original=encode_freeze_capture({p,0x10,plan(),trace});
        const cd::network::history::FreezeHostMetadata host{"/dev/ttyTEST","native-test",
            "2026-11-30T12:00:00Z","2026-11-30T12:00:01Z",""};
        const auto baseline=cd::legacy::history::historical_legacy_freeze(original,p,0x10,VIN,38400,host);
        using V=cd::json::Value;
        for(const auto& raw:{std::string("INCOMPLETE HEX"),wire(p,0x10,{0x42,12,0,0x1f,0x40})}){
            auto root=baseline.object();
            auto rows=root.at("transport_exchanges").array();
            auto late=rows[8].object();
            late["raw_response"]=V{raw};
            late["detail"]=V{std::string("LATE_RESPONSE")};
            rows[8]=V{late};root["transport_exchanges"]=V{rows};
            const auto checked=cd::legacy::history::inspect_historical_freeze(V{root},std::string(VIN));
            assert(!checked.execution_completed&&!checked.all_frames_stable);
            // Neither parseability nor a changed status authorizes a late value.
            late["status"]=V{std::string("CORRELATED")};
            rows[8]=V{late};root["transport_exchanges"]=V{rows};
            rejects([&]{(void)cd::legacy::history::inspect_historical_freeze(V{root},std::string(VIN));});
            late["status"]=V{std::string("TIMEOUT")};
            late["selected_records_hex"]=V{V::Array{V{std::string("420C001F40")}}};
            rows[8]=V{late};root["transport_exchanges"]=V{rows};
            rejects([&]{(void)cd::legacy::history::inspect_historical_freeze(V{root},std::string(VIN));});
        }
    }
}
// Port of the remaining Python LegacyFreezeTests cases, using the same
// acquisition, checksum, trace and replay engines as the product CLI.
void legacy_identity_and_absence_regressions(){
    for(unsigned n=1;n<=5;++n){
        const auto p=static_cast<Protocol>(n);
        for(bool reverse:{false,true}){
            auto t=fixture(p);
            if(reverse){
                // All five records remain checksum-valid, but their
                // sequence no longer describes a canonical numbered VIN.
                std::vector<std::string> rows;
                const auto& raw=t[4].raw;
                std::size_t offset=0;
                while(offset<raw.size()){
                    const auto end=raw.find('\r',offset);
                    assert(end!=std::string::npos);
                    rows.push_back(raw.substr(offset,end-offset+1));
                    offset=end+1;
                }
                assert(rows.size()==5);
                t[4].raw.clear();
                for(auto it=rows.rbegin();it!=rows.rend();++it)t[4].raw+=*it;
                t.resize(5);
            }else{
                // Alter one checksum digit without changing the source or
                // application payload; no protocol probe/Mode 02 follows.
                auto& raw=t.front().raw;
                const auto end=raw.find('\r');
                assert(end!=std::string::npos&&end>0);
                raw[end-1]=raw[end-1]=='0'?'1':'0';
                t.resize(1);
            }
            Sim sim(p,t);
            Elm elm(sim,p,true,[]{return true;});elm.configure();
            std::uint64_t clock=100;
            const auto actual=acquire_freeze(elm,0x10,plan(),[&]{return clock++;},[]{return true;});
            assert(!actual.completed&&!actual.identity_rechecked&&!actual.all_frames_stable);
            assert(actual.initial_vin.empty()&&actual.frames.empty()&&sim.index==t.size());
            assert(actual.error==(reverse?"VIN_UNVERIFIED":"MALFORMED_LEGACY_RESPONSE"));
            assert(std::none_of(actual.trace.begin(),actual.trace.end(),[](const auto& x){return x.command.starts_with("02");}));
            const auto raw=encode_freeze_capture({p,0x10,plan(),actual.trace});
            assert(inspect_freeze_capture(raw,p,0x10,VIN).error==actual.error);
        }
        // Every selected frame has a zero trigger. No measurement or
        // final trigger re-read is permitted for an absent freeze frame.
        Trace t;identity(t,p,VIN);
        for(const unsigned frame:{0u,7u}){
            const auto f=static_cast<std::uint8_t>(frame);
            add(t,hex(Data{2,0,f}),wire(p,0x10,{0x42,0,f,0x48,0x10,0,0}));
            add(t,hex(Data{2,2,f}),wire(p,0x10,{0x42,2,f,0,0}));
        }
        identity(t,p,VIN);
        Sim sim(p,t);
        Elm elm(sim,p,true,[]{return true;});elm.configure();
        std::uint64_t clock=100;
        const auto actual=acquire_freeze(elm,0x10,plan(),[&]{return clock++;},[]{return true;});
        assert(actual.completed&&actual.all_frames_stable&&actual.identity_rechecked&&sim.index==t.size());
        assert(actual.frames.size()==2);
        for(const auto& frame:actual.frames)
            assert(frame.state=="ABSENT"&&frame.read.empty()&&frame.measurement_steps.empty());
        const auto raw=encode_freeze_capture({p,0x10,plan(),actual.trace});
        const cd::network::history::FreezeHostMetadata host{"/dev/ttyTEST","native-test",
            "2026-12-01T04:50:00Z","2026-12-01T04:50:01Z",""};
        const auto historical=cd::legacy::history::historical_legacy_freeze(raw,p,0x10,VIN,38400,host);
        const auto verified=cd::legacy::history::inspect_historical_freeze(historical,std::string(VIN));
        assert(verified.execution_completed&&verified.all_frames_stable);
        for(const auto& frame:historical.at("result").at("frames").array()){
            assert(frame.at("status").string()=="ABSENT"&&frame.at("trigger_dtc").null());
            assert(frame.at("read_pids").array().empty()&&frame.at("measurement_steps").array().empty());
        }
    }
}
void negative_identity_evidence(){
    for(unsigned n=1;n<=5;++n){
        const auto p=static_cast<Protocol>(n);
        const cd::network::history::FreezeHostMetadata host{"/dev/ttyTEST","native-test",
            "2026-12-01T04:40:00Z","2026-12-01T04:40:01Z",""};
        for(bool final:{false,true}){
            const auto full=fixture(p);
            const auto offset=final?full.size()-5:0;
            for(unsigned index:{2u,3u,4u}){
                auto t=full;
                t.resize(offset+index+1);
                t.back().raw=wire(p,0x10,{0x7f,9,0x11});
                const auto native=replay_freeze(p,0x10,plan(),t);
                assert(!native.completed&&!native.identity_rechecked);
                assert(native.error==(final?"FINAL_VIN_UNVERIFIED":"VIN_UNVERIFIED"));
                assert(native.steps.back().response==Data({0x7f,9,0x11}));
                assert(native.steps.back().detail=="NRC_11");
                const auto capture=encode_freeze_capture({p,0x10,plan(),t});
                const auto doc=cd::legacy::history::historical_legacy_freeze(capture,p,0x10,VIN,38400,host);
                const auto verified=cd::legacy::history::inspect_historical_freeze(doc,std::string(VIN));
                assert(!verified.execution_completed&&!verified.all_frames_stable);
                const auto& row=doc.at("result").at("steps").array().back();
                assert(row.at("response_hex").string()=="7F0911");
                assert(row.at("detail").string()=="NRC_11");
                assert(doc.at("transport_exchanges").array().back().at("status").string()=="NEGATIVE");
                auto extra=t;
                extra.push_back(full[offset+index]);
                rejects([&]{(void)replay_freeze(p,0x10,plan(),extra);});
            }
        }
    }
}
void plan_admission(){
    const auto valid=plan();
    assert(valid.valid()&&valid.allows(Data{2,12,7}));
    for(const Data& q:{Data{4},Data{8,1,0,0,0,0,0},Data{2,12,8},Data{2,13,7},Data{1,12}})
        assert(!valid.allows(q));
    auto invalid=valid;invalid.frames.push_back(0);assert(!invalid.valid());
    invalid=valid;invalid.pids.push_back(0x20);assert(!invalid.valid());
    invalid=valid;invalid.pids.push_back(2);assert(!invalid.valid());
    invalid=valid;invalid.budget_ms=999;assert(!invalid.valid());
    invalid=valid;invalid.vin[0]='I';assert(!invalid.valid());
}
}
int main(int argc,char** argv){
    if(argc==5&&std::string_view(argv[1])=="--write-historical-freeze-fixture"){
        const std::string_view profile(argv[2]),kind(argv[3]);
        if(profile.size()!=1||profile[0]<'1'||profile[0]>'5')return 2;
        const auto p=static_cast<Protocol>(profile[0]-'0');
        auto trace=fixture(p);
        if(kind=="changed")trace[9].raw=wire(p,0x10,{0x42,2,0,1,0x34});
        else if(kind=="wrong-vin"){trace[4].raw=vin_rows(p,DIFFERENT);trace.resize(5);}
        else if(kind=="timeout")trace[8]={"020C00","",FreezeOutcome::timeout,10,true};
        else if(kind!="complete"&&kind!="journal"&&kind!="prefix")return 2;
        if(kind=="journal"||kind=="prefix"){
            CaptureJournal journal(argv[4],FreezeCapture{p,0x10,plan(),{}});
            for(const auto& row:trace)journal.append(row);
            if(kind=="journal")journal.finish();
            return 0;
        }
        const auto raw=encode_freeze_capture({p,0x10,plan(),trace});
        auto* file=fopen(argv[4],"wbx");if(!file)return 2;
        const bool ok=fwrite(raw.data(),1,raw.size(),file)==raw.size();
        const bool closed=fclose(file)==0;
        return ok&&closed?0:2;
    }
    if(argc!=1)return 2;
    plan_admission();all_variants();exact_request_deadline();outer_acquisition_failures();invalid_freeze_clock_evidence();strict_frozen_width_revision();numbered_frame();interrupted_and_corrupt();late_historical_measurement();ambiguous_selected_replies();late_historical_transcript();negative_identity_evidence();legacy_identity_and_absence_regressions();
}
