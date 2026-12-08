#include "j1979_legacy_live_wire.hpp"
#include "j1979_live_history.hpp"
#include "j1979_socket_campaign.hpp"
#include "j1979_legacy_live_journal.hpp"
#include <filesystem>
#include <fstream>
#include <iterator>
#include <cstdlib>
#include <algorithm>
#include <array>
#include <cassert>
#include <utility>
using namespace cd::legacy;
namespace {
constexpr std::string_view VIN="1G1FA1E30D1234567";
constexpr std::string_view OTHER="1G1FA1E30D1234568";
std::string wire(Protocol p,unsigned source,const Data& payload){
    Data frame;
    if(p==Protocol::kwp_slow||p==Protocol::kwp_fast)
        frame={std::uint8_t(0x80|payload.size()),0xf1,std::uint8_t(source)};
    else frame={std::uint8_t(p==Protocol::pwm?0x41:0x48),0x6b,std::uint8_t(source)};
    frame.insert(frame.end(),payload.begin(),payload.end());
    frame.push_back(checksum(p,frame));return hex(frame)+"\r";
}
std::string vin_rows(Protocol p,std::string_view vin){
    Data raw(3,0);raw.insert(raw.end(),vin.begin(),vin.end());
    std::string rows;
    for(unsigned i=0;i<5;++i){
        Data payload{0x49,2,std::uint8_t(i+1)};
        payload.insert(payload.end(),raw.begin()+4*i,raw.begin()+4*i+4);
        rows+=wire(p,0x10,payload);
    }
    return rows;
}
using Trace=std::vector<LiveExchange>;
unsigned trace_end_ms(const Trace& t){return t.empty()?0:t.back().ended_ms;}
void add(Trace& t,LivePhase phase,unsigned cycle,std::string command,std::string raw,unsigned duration=10){
    auto start=trace_end_ms(t);bool attempted=command!="WAIT";
    t.push_back({{std::move(command),std::move(raw),FreezeOutcome::received,duration,attempted},
        phase,cycle,start,start+duration});
}
void identity(Trace& t,Protocol p,LivePhase phase,unsigned cycle,std::string_view vin){
    add(t,phase,cycle,"0100",wire(p,0x10,{0x41,0,0,0x10,0,0})+
        wire(p,0x20,{0x41,0,0,0,0,0}));
    add(t,phase,cycle,"ATDPN",std::to_string(static_cast<unsigned>(p)));
    add(t,phase,cycle,"0900",wire(p,0x10,{0x49,0,1,0xc0,0,0,0}));
    add(t,phase,cycle,"0901",wire(p,0x10,{0x49,1,5}));
    add(t,phase,cycle,"0902",vin_rows(p,vin));
}
LivePlan plan(bool raw=false,unsigned interval=100){return {std::string(VIN),{12},2,interval,60000,raw};}
Trace fixture(Protocol p,unsigned interval=100){
    Trace t;identity(t,p,LivePhase::initial,0,VIN);
    add(t,LivePhase::inventory,0,"0100",wire(p,0x10,{0x41,0,0,0x10,0,0}));
    add(t,LivePhase::sample,1,"WAIT","",0);
    add(t,LivePhase::sample,1,"010C",wire(p,0x10,{0x41,12,0x1f,0x40}));
    add(t,LivePhase::sample,2,"WAIT","",interval-10);
    if(interval>=30000)identity(t,p,LivePhase::periodic,2,VIN);
    add(t,LivePhase::sample,2,"010C",wire(p,0x10,{0x41,12,0x20,0xd0}));
    identity(t,p,LivePhase::final,0,VIN);return t;
}
template<class F>void rejects(F f){bool caught=false;try{f();}catch(const std::invalid_argument&){caught=true;}assert(caught);}
struct Sim:Link{
    Trace trace;std::size_t index{};unsigned configured{};Protocol protocol;
    std::uint64_t* advance_clock{};
    Sim(Protocol p,Trace t):trace(std::move(t)),protocol(p){}
    std::string command(std::string_view request,unsigned timeout)override{
        assert(timeout>=1&&timeout<=4000);
        if(configured<7){
            const std::array<std::string,7> setup{"ATZ","ATE0","ATL0","ATS1","ATH1",
                "ATSP"+std::to_string(static_cast<unsigned>(protocol)),
                protocol==Protocol::pwm?"ATSH616AF1":protocol==Protocol::kwp_slow||protocol==Protocol::kwp_fast?"ATSHC033F1":"ATSH686AF1"};
            assert(setup[configured]==request);return configured++==0?"ELM327":"OK";
        }
        while(index<trace.size()&&trace[index].exchange.command=="WAIT")++index;
        assert(index<trace.size()&&trace[index].exchange.command==request);
        if(advance_clock)*advance_clock+=timeout;
        const auto& row=trace[index++].exchange;
        if(row.outcome==FreezeOutcome::late)throw LateResponse(row.raw);
        return row.raw;
    }
};
void acquisition_deadlines(){
    for(unsigned n=1;n<=5;++n){
        const auto p=static_cast<Protocol>(n);
        for(unsigned delay:{3999u,4000u,4001u}){
            auto t=fixture(p);
            if(delay>=4000)t.resize(1);
            Sim sim(p,t);Elm elm(sim,p,true,[]{return true;});elm.configure();
            unsigned waited=0;
            const auto result=acquire_live(elm,0x10,plan(),[&]()->std::uint64_t{
                return 100u+(sim.index?delay:0u)+waited;
            },[]{return true;},[&](unsigned ms){waited+=ms;});
            assert(sim.index==t.size());
            if(delay<4000){
                assert(elm.ready()&&result.completed&&result.identity_rechecked);
                assert(result.samples.size()==2);
            }else{
                assert(!elm.ready()&&!result.completed&&result.samples.empty());
                assert(result.error=="BUDGET_EXHAUSTED"&&result.trace.size()==1);
                assert(result.trace.front().exchange.outcome==FreezeOutcome::late);
                assert(result.trace.front().exchange.raw==t.front().exchange.raw);
                assert(replay_live(p,0x10,plan(),result.trace).error==result.error);
                rejects([&]{(void)elm.exchange(Data{1,0},100);});
            }
        }
        // The Link can retire the connection and return the late prompt
        // with the exception. Retain its bytes, not its decoded RPM.
        auto t=fixture(p);t.resize(8);
        t.back().exchange.outcome=FreezeOutcome::late;
        Sim sim(p,t);Elm elm(sim,p,true,[]{return true;});elm.configure();
        std::uint64_t now=100;
        const auto result=acquire_live(elm,0x10,plan(),[&]{return now++;},
            []{return true;},[&](unsigned ms){now+=ms;});
        assert(!elm.ready()&&!result.completed&&result.error=="BUDGET_EXHAUSTED");
        assert(sim.index==t.size()&&result.samples.size()==1);
        assert(result.samples.front().status=="FAILED"&&result.samples.front().response.empty());
        assert(result.trace.back().exchange.outcome==FreezeOutcome::late);
        assert(result.trace.back().exchange.raw==t.back().exchange.raw);
        const auto capture=encode_live_capture({p,0x10,plan(),result.trace});
        assert(inspect_live_capture(capture,p,0x10,VIN).error==result.error);
        for(bool regress:{false,true}){
            auto first=fixture(p);first.resize(1);
            Sim interrupted(p,first);
            Elm link(interrupted,p,true,[]{return true;});link.configure();
            const auto cancelled=acquire_live(link,0x10,plan(),[&]()->std::uint64_t{
                return regress&&interrupted.index?99u:100u;
            },[&]{return regress||interrupted.index==0;},[](unsigned){});
            assert(!link.ready()&&!cancelled.completed&&cancelled.error=="CONTEXT_CHANGED");
            assert(interrupted.index==1&&cancelled.trace.size()==1&&cancelled.samples.empty());
            assert(cancelled.trace.front().exchange.raw.empty());
            assert(cancelled.trace.front().exchange.attempted);
            assert(replay_live(p,0x10,plan(),cancelled.trace).error==cancelled.error);
        }
    }
}
void scheduler_failure_evidence(){
    for(unsigned n=1;n<=5;++n){
        const auto p=static_cast<Protocol>(n);
        for(unsigned failure:{0u,1u,2u}){
            auto t=fixture(p);
            // After the first sample, the next WAIT must terminate without
            // sending the second PID or the final identity requests.
            Sim sim(p,t);Elm elm(sim,p,true,[]{return true;});elm.configure();
            std::uint64_t clock=100;
            unsigned waits=0;
            Trace journal;
            const auto result=acquire_live(elm,0x10,plan(),[&]{return clock;},
                []{return true;},[&](unsigned){
                    ++waits;
                    if(failure==0)clock=99;
                    else if(failure==1)clock=3600101;
                    else throw std::runtime_error("Scheduler interrupted");
                },[&](const LiveExchange& row){journal.push_back(row);});
            assert(waits==1&&sim.index==8&&!elm.ready());
            assert(!result.completed&&result.completed_cycles==1&&result.samples.size()==1);
            assert(result.error=="CONTEXT_CHANGED"&&result.trace==journal);
            const auto& terminal=journal.back();
            assert(terminal.exchange.command=="WAIT"&&!terminal.exchange.attempted);
            assert(terminal.exchange.outcome==FreezeOutcome::cancelled&&terminal.exchange.raw.empty());
            assert(terminal.ended_ms==terminal.started_ms&&terminal.exchange.duration_ms==0);
            const auto capture=encode_live_capture({p,0x10,plan(),journal});
            assert(inspect_live_capture(capture,p,0x10,VIN).error==result.error);
        }
        // Clock failure between two requests is an unattempted terminal
        // observation, not an exception escaping the evidence collector.
        auto t=fixture(p);Sim sim(p,t);
        Elm elm(sim,p,true,[]{return true;});elm.configure();
        unsigned reads=0;
        const auto result=acquire_live(elm,0x10,plan(),[&]()->std::uint64_t{
            return ++reads<=3?100u:99u;
        },[]{return true;},[](unsigned){});
        assert(!result.completed&&!elm.ready()&&sim.index==1);
        assert(result.error=="CONTEXT_CHANGED"&&result.trace.size()==2);
        assert(result.trace.back().exchange.command=="ATDPN");
        assert(!result.trace.back().exchange.attempted);
        assert(replay_live(p,0x10,plan(),result.trace).error==result.error);
    }
}
struct TemporaryJournal {
    std::filesystem::path path;
    TemporaryJournal(){
        char directory[]="/tmp/camarodiag-legacy-live-XXXXXX";
        auto result=mkdtemp(directory);assert(result);path=std::filesystem::path(result)/"live.lj";
    }
    ~TemporaryJournal(){std::error_code ec;std::filesystem::remove_all(path.parent_path(),ec);}
    Data bytes()const{
        std::ifstream file(path,std::ios::binary);assert(file);
        return Data(std::istreambuf_iterator<char>(file),{});
    }
};
void journal_round_trip(Protocol protocol,const LivePlan& plan,const Trace& trace,const std::string& csv){
    TemporaryJournal file;
    const auto path=file.path.string();
    {
        CaptureJournal journal(path.c_str(),LiveCapture{protocol,0x10,plan,{}});
        for(const auto& row:trace)journal.append(row);
        journal.finish();
    }
    const auto original=file.bytes();
    const auto projected=project_live_journal(original,protocol,0x10,VIN);
    assert(projected.completed&&projected.samples==2&&projected.csv==csv);
    const auto capture=encode_live_capture({protocol,0x10,plan,trace});
    const auto correlation=verify_journal_capture(original,capture,protocol,0x10,VIN);
    assert(correlation.at("consistent").boolean()&&correlation.at("execution_completed").boolean());
    assert(correlation.at("identity_rechecked").boolean());
    assert(correlation.at("capture_kind").string()=="LLR/1");
    const auto report=live_report(inspect_live_capture(capture,protocol,0x10,VIN));
    const auto triple=verify_journal_report(original,capture,report,protocol,0x10,VIN);
    assert(triple.at("consistent").boolean()&&triple.at("execution_completed").boolean());
    assert(triple.at("all_frames_stable").null());
    assert(!verify_journal_report(original,capture,report+" ",protocol,0x10,VIN).at("execution_completed").boolean());
    const auto proof=verify_live_journal_csv(projected,csv);
    assert(proof.at("consistent").boolean()&&proof.at("execution_completed").boolean());
    assert(!proof.at("physical_vehicle_verified").boolean());
    auto changed=csv;
    const auto value=changed.find("2000");
    if(value!=std::string::npos)changed.replace(value,4,"2001");
    else changed+="\n";
    const auto rejected=verify_live_journal_csv(projected,changed);
    assert(!rejected.at("consistent").boolean()&&!rejected.at("execution_completed").boolean());
    assert(rejected.at("csv_sha256").string()!=proof.at("csv_sha256").string());
}
void compare_recordings(Protocol p){
    const auto first_trace=fixture(p);
    auto second_trace=first_trace;
    second_trace[7].exchange.raw=wire(p,0x10,{0x41,12,0x22,0x60});
    second_trace[9].exchange.raw=wire(p,0x10,{0x41,12,0x23,0xf0});
    const auto first=encode_live_capture({p,0x10,plan(),first_trace});
    const auto second=encode_live_capture({p,0x10,plan(),second_trace});
    std::array<Bytes,2> input{first,second};
    const auto result=compare_live_recordings(input,p,0x10,VIN);
    assert(result.at("all_identities_rechecked").boolean()&&result.at("all_recordings_complete").boolean());
    assert(result.at("all_recordings_numeric_coverage_complete").boolean());
    assert(!result.at("time_aligned").boolean()&&!result.at("physical_vehicle_verified").boolean());
    assert(result.at("shared_pids").array().size()==1);
    const auto& channel=result.at("channel_comparison").array().at(0);
    assert(channel.at("comparable").boolean()&&channel.at("mean_range").finite_number()==200);
    assert(channel.at("recordings").array().at(0).at("mean").finite_number()==2050);
    assert(channel.at("recordings").array().at(1).at("mean").finite_number()==2250);
    const auto canonical=cd::json::serialize(result)+"\n";
    const auto bytes=[](const std::string& value){return Bytes(reinterpret_cast<const std::uint8_t*>(value.data()),value.size());};
    const auto verified=verify_live_comparison(input,bytes(canonical),p,0x10,VIN);
    assert(verified.at("consistent").boolean()&&verified.at("all_recordings_complete").boolean());
    assert(verified.at("comparison_sha256").string().size()==64);
    auto changed_report=canonical;changed_report+=' ';
    const auto mismatch=verify_live_comparison(input,bytes(changed_report),p,0x10,VIN);
    assert(!mismatch.at("consistent").boolean()&&!mismatch.at("all_recordings_complete").boolean());
    rejects([&]{(void)verify_live_comparison(input,first,p,0x10,VIN);});
    auto reversed=input;std::swap(reversed[0],reversed[1]);
    assert(!verify_live_comparison(reversed,bytes(canonical),p,0x10,VIN).at("consistent").boolean());
    TemporaryJournal file;
    {
        const auto path=file.path.string();
        CaptureJournal journal(path.c_str(),LiveCapture{p,0x10,plan(),{}});
        for(const auto& row:second_trace)journal.append(row);
        journal.finish();
    }
    const auto journal=file.bytes();
    input={first,journal};
    const auto mixed=compare_live_recordings(input,p,0x10,VIN);
    assert(mixed.at("recordings").array().at(1).at("source_kind").string()=="LJ/1");
    assert(mixed.at("channel_comparison").array().at(0).at("mean_range").finite_number()==200);
    input={second,journal};
    rejects([&]{(void)compare_live_recordings(input,p,0x10,VIN);});
    input={first,first};
    rejects([&]{(void)compare_live_recordings(input,p,0x10,VIN);});
    input={first,second};
    rejects([&]{(void)compare_live_recordings(input,p,0x20,VIN);});
    rejects([&]{(void)compare_live_recordings(input,p,0x10,OTHER);});
    auto wrong=second_trace;wrong.back().exchange.raw=vin_rows(p,OTHER);
    const auto unidentified=encode_live_capture({p,0x10,plan(),wrong});
    input={first,unidentified};
    const auto unverified=compare_live_recordings(input,p,0x10,VIN);
    assert(!unverified.at("all_identities_rechecked").boolean());
    assert(unverified.at("channel_comparison").array().at(0).at("mean_range").null());
    assert(unverified.at("channel_comparison").array().at(0).at("recordings").array().at(1).null());
    assert(!unverified.at("all_recordings_numeric_coverage_complete").boolean());
    // One valid response is sufficient for the transport recipe to finish,
    // but a missed sample cannot be counted as full engineering coverage.
    auto missed=second_trace;
    missed[7].exchange.raw=wire(p,0x20,{0x41,12,0x22,0x60});
    const auto partial=encode_live_capture({p,0x10,plan(),missed});
    input={first,partial};
    const auto partial_comparison=compare_live_recordings(input,p,0x10,VIN);
    assert(partial_comparison.at("all_recordings_complete").boolean());
    assert(!partial_comparison.at("all_recordings_numeric_coverage_complete").boolean());
    const auto& coverage=partial_comparison.at("pid_coverage").array().at(0).at("recordings").array().at(1);
    assert(coverage.at("attempted").unsigned_integer()==2);
    assert(coverage.at("samples_with_numeric_values").unsigned_integer()==1);
    assert(coverage.at("attempts_without_numeric_values").unsigned_integer()==1);
    assert(coverage.at("status_counts").at("TIMEOUT").unsigned_integer()==1);
    const auto raw=encode_live_capture({p,0x10,plan(true),second_trace});
    input={first,raw};
    rejects([&]{(void)compare_live_recordings(input,p,0x10,VIN);});
    auto torn=journal;torn.pop_back();input={first,torn};
    rejects([&]{(void)compare_live_recordings(input,p,0x10,VIN);});
}
void compare_trim_context(Protocol p){
    auto make=[&](std::uint8_t layout){
        Trace trace;identity(trace,p,LivePhase::initial,0,VIN);
        add(trace,LivePhase::inventory,0,"0100",wire(p,0x10,{0x41,0,4,0,0,8}));
        add(trace,LivePhase::context,0,"011D",wire(p,0x10,{0x41,0x1d,layout}));
        add(trace,LivePhase::sample,1,"WAIT","",0);
        add(trace,LivePhase::sample,1,"0106",wire(p,0x10,{0x41,6,128,144}));
        add(trace,LivePhase::sample,2,"WAIT","",90);
        add(trace,LivePhase::sample,2,"0106",wire(p,0x10,{0x41,6,144,160}));
        identity(trace,p,LivePhase::final,0,VIN);
        return encode_live_capture({p,0x10,LivePlan{std::string(VIN),{6},2,100,60000,false},trace});
    };
    const auto a=make(0x30),b=make(0x10),c=make(0);
    const auto historical=cd::network::history::historical_legacy_live(a,p,0x10,VIN);
    const auto native=cd::json::parse_report(live_report(inspect_live_capture(a,p,0x10,VIN)));
    const auto& operating=historical.at("operating_context");
    assert(cd::json::serialize(operating)==cd::json::serialize(native.at("operating_context")));
    const auto& trims=operating.at("fuel_trims").array();
    assert(trims.size()==2);
    assert(trims.front().at("signals").array().at(1).at("number").finite_number()==12.5);
    std::array<Bytes,2> originals{a,b};
    const auto changed=compare_live_recordings(originals,p,0x10,VIN);
    const auto& channels=changed.at("channel_comparison").array();
    assert(channels.size()==2);
    assert(channels[0].at("comparable").boolean());
    assert(!channels[1].at("comparable").boolean()&&channels[1].at("mean_range").null());
    originals={a,c};
    const auto absent=compare_live_recordings(originals,p,0x10,VIN);
    const auto& upper=absent.at("channel_comparison").array().at(1);
    assert(!upper.at("all_recordings_have_channel").boolean()&&upper.at("recordings").array().at(1).null());
}
void variants(){
    for(unsigned n=1;n<=5;++n){
        auto p=static_cast<Protocol>(n);auto t=fixture(p);
        compare_recordings(p);compare_trim_context(p);
        for(std::size_t count=0;count<=t.size();++count){
            const auto prefix=replay_live_prefix(p,0x10,plan(),std::span<const LiveExchange>(t).first(count));
            assert(prefix.consumed==count);
            assert(prefix.recipe_ended==(count==t.size()));
            if(count<t.size())assert(prefix.next_command&&*prefix.next_command==t[count].exchange.command);
            else assert(!prefix.next_command);
        }
        auto invalid_prefix=t;invalid_prefix[1].exchange.command="010C";
        rejects([&]{(void)replay_live_prefix(p,0x10,plan(),std::span<const LiveExchange>(invalid_prefix).first(2));});
        auto r=replay_live(p,0x10,plan(),t);
        assert(r.completed&&r.identity_rechecked&&r.inventory_complete&&r.completed_cycles==2);
        assert(r.samples.size()==2&&r.samples[0].status=="PASSED"&&r.advertised.contains(12));
        assert(r.other_sources==std::set<unsigned>{0x20});
        auto report=live_report(r);
        const auto csv=live_csv(r);
        assert(csv.find("cycle,pid_hex,started_elapsed_ms,elapsed_ms")!=std::string::npos);
        assert(csv.find("2000,\"rpm\",\"010C\",\"410C1F40\"")!=std::string::npos);
        assert(csv.find("2100,\"rpm\",\"010C\",\"410C20D0\"")!=std::string::npos);
        assert(report.find("2000")!=std::string::npos&&report.find("2100")!=std::string::npos);
        assert(report.find("\"physical_vehicle_verified\":false")!=std::string::npos);
        auto raw=encode_live_capture({p,0x10,plan(),t});
        auto decoded=decode_live_capture(raw);
        assert(decoded.plan==plan()&&decoded.trace==t&&decoded.source==0x10&&decoded.protocol==p);
        const auto reconstructed=inspect_live_capture(raw,p,0x10,VIN);
        assert(live_report(reconstructed)==report);
        assert(live_csv(reconstructed)==csv);
        journal_round_trip(p,plan(),t,csv);
        rejects([&]{inspect_live_capture(raw,p,0x20,VIN);});
        rejects([&]{inspect_live_capture(raw,p,0x10,OTHER);});
        auto corrupt=raw;corrupt.back()^=1;rejects([&]{decode_live_capture(corrupt);});
        corrupt=raw;corrupt.pop_back();rejects([&]{decode_live_capture(corrupt);});
        corrupt=raw;corrupt.push_back(0);rejects([&]{decode_live_capture(corrupt);});
        auto raw_result=replay_live(p,0x10,plan(true),t);
        assert(raw_result.completed&&raw_result.samples[0].status=="RAW");
        const auto raw_csv=live_csv(raw_result);
        journal_round_trip(p,plan(true),t,raw_csv);
        assert(raw_csv.find("\"RAW\",,,\"010C\"")!=std::string::npos);
        assert(raw_csv.find("\"rpm\"")==std::string::npos);
        const std::string expected="cycle,pid_hex,started_elapsed_ms,elapsed_ms,duration_ms,status,value,unit,request_hex,response_hex,detail\r\n"
            "1,0C,60,70,10,RAW,,,010C,410C1F40,\r\n"
            "2,0C,160,170,10,RAW,,,010C,410C20D0,\r\n";
        assert(raw_live_csv(raw_result)==expected);
        auto raw_capture=encode_live_capture({p,0x10,plan(true),t});
        assert(raw_live_csv(inspect_live_capture(raw_capture,p,0x10,VIN))==expected);
        rejects([&]{(void)raw_live_csv(r);});
        auto forged=raw_result;forged.samples[0].status="PASSED";
        rejects([&]{(void)raw_live_csv(forged);});
        forged=raw_result;forged.samples.pop_back();
        rejects([&]{(void)raw_live_csv(forged);});
        forged=raw_result;forged.samples[0].detail="comma, quote\"";
        assert(raw_live_csv(forged).find("\"comma, quote\"\"\"\r\n")!=std::string::npos);
        auto periodic=replay_live(p,0x10,plan(false,31000),fixture(p,31000));
        assert(periodic.completed&&periodic.trace.size()==t.size()+5);
        Sim sim(p,t);Elm elm(sim,p,true,[]{return true;});elm.configure();
        std::uint64_t clock=100;
        auto acquired=acquire_live(elm,0x10,plan(),[&]{return clock++;},[]{return true;},[&](unsigned ms){clock+=ms;});
        assert(acquired.completed&&sim.index==t.size());
        assert(replay_live(p,0x10,plan(),acquired.trace).completed);
    }
}
void historical_source_isolation(Protocol protocol){
    using namespace cd::network::history;
    using cd::json::Value;
    auto trace=fixture(protocol);
    // Simulate a selected ECU responding first, followed by an alternate
    // responder. During the next sample only the alternate ECU responds.
    trace[7].exchange.raw+=wire(protocol,0x20,{0x41,12,0x33,0x33});
    trace[9].exchange.raw=wire(protocol,0x20,{0x41,12,0x7f,0x7f});
    const auto scope=plan();
    const auto raw=encode_live_capture({protocol,0x10,scope,trace});
    const auto historical=historical_legacy_live(raw,protocol,0x10,VIN);
    const auto inspected=inspect_historical_live(historical,std::string(VIN));
    assert(inspected.completed&&inspected.final_identity);
    const auto& samples=historical.at("observations").array();
    assert(samples.size()==2&&samples[0].at("status").string()=="PASSED"&&samples[1].at("status").string()=="TIMEOUT");
    assert(samples[0].at("measurement").at("number").finite_number()==2000);
    assert(samples[1].at("measurement").null());
    assert(historical.at("summary").array()[0].at("mean").finite_number()==2000);
    const auto& others=historical.at("other_response_sources").array();
    assert(others.size()==1&&others[0].string()=="20");
    for(const auto& json:{"[]","[\"12\"]","[\"20\",\"20\"]","[\"10\"]"}){
        auto bad=historical.object();bad["other_response_sources"]=cd::json::parse_report(json);
        rejects([&]{inspect_historical_live(Value{bad},std::string(VIN));});
    }
    auto wrong=historical.object();wrong["observed_protocol"]=Value{cd::json::Integer{"0"}};
    rejects([&]{inspect_historical_live(Value{wrong},std::string(VIN));});
    wrong=historical.object();wrong.erase("other_response_sources");
    assert(inspect_historical_live(Value{wrong},std::string(VIN)).completed);

    auto incomplete=fixture(protocol);
    incomplete[4].exchange.raw=vin_rows(protocol,OTHER);
    incomplete.resize(5);
    const auto mismatch=replay_live(protocol,0x10,scope,incomplete);
    assert(!mismatch.completed&&mismatch.samples.empty()&&mismatch.error=="VIN_MISMATCH");
}
void failures(){
    auto p=Protocol::vpw;auto t=fixture(p);
    auto missing=t;missing.erase(missing.begin()+7);rejects([&]{replay_live(p,0x10,plan(),missing);});
    auto extra=t;extra.push_back(t.back());rejects([&]{replay_live(p,0x10,plan(),extra);});
    auto early=t;early[8].ended_ms=early[8].started_ms;early[8].exchange.duration_ms=0;
    rejects([&]{replay_live(p,0x10,plan(),early);});
    auto wrong=t;wrong.back().exchange.raw=vin_rows(p,OTHER);
    auto changed=replay_live(p,0x10,plan(),wrong);
    assert(!changed.completed&&!changed.identity_rechecked&&changed.error=="FINAL_VIN_MISMATCH");
    assert(live_csv(changed).find("\"rpm\"")==std::string::npos);
    wrong=t;wrong[7].exchange.raw+=wrong[7].exchange.raw;wrong.resize(8);
    auto duplicate=replay_live(p,0x10,plan(),wrong);
    assert(!duplicate.completed&&duplicate.error=="AMBIGUOUS_SELECTED_SOURCE");
    wrong=t;wrong[7].exchange.raw=wire(p,0x10,{0x41,12,0x1f});wrong.resize(8);
    assert(replay_live(p,0x10,plan(),wrong).error=="INVALID_MEASUREMENT");
    wrong=t;wrong[7].exchange.raw=wire(p,0x20,{0x41,12,0x1f,0x40});
    wrong[9].exchange.raw=wire(p,0x20,{0x41,12,0x20,0xd0});
    assert(replay_live(p,0x10,plan(),wrong).error=="SELECTED_PID_NO_RESPONSE");
    auto cancelled=t;cancelled.resize(7);auto& row=cancelled.back();
    row.exchange.outcome=FreezeOutcome::cancelled;
    assert(replay_live(p,0x10,plan(),cancelled).error=="CONTEXT_CHANGED");
    // Retire Python transport regressions only after covering the native
    // selected-source admission, checksum, protocol and width decisions.
    wrong=t;wrong[1].exchange.raw="3";wrong.resize(2);
    auto protocol_changed=replay_live(p,0x10,plan(),wrong);
    assert(!protocol_changed.completed&&protocol_changed.samples.empty()&&
        protocol_changed.error=="PROTOCOL_UNVERIFIED_OR_CHANGED");
    wrong=t;wrong[4].exchange.raw=wrong[4].exchange.raw.substr(wrong[4].exchange.raw.find('\r')+1);
    wrong.resize(5);
    const auto missing_vin=replay_live(p,0x10,plan(),wrong);
    assert(!missing_vin.completed&&missing_vin.samples.empty()&&missing_vin.error=="VIN_UNVERIFIED");
    wrong=t;wrong[7].exchange.raw[wrong[7].exchange.raw.size()-2]=
        wrong[7].exchange.raw[wrong[7].exchange.raw.size()-2]=='0'?'1':'0';
    wrong.resize(8);
    const auto checksum_failure=replay_live(p,0x10,plan(),wrong);
    assert(!checksum_failure.completed&&checksum_failure.error=="MALFORMED_LEGACY_RESPONSE");
    for(unsigned pid:{0x14,0x24,0x64,0x66,0x67,0x68,0x6d,0x78,0x7f,0x81,0x82,0x89,0x8a}){
        auto candidate=plan();candidate.pids={static_cast<uint8_t>(pid)};
        assert(candidate.valid()==(pid==0x14||pid==0x24||pid==0x64||pid==0x66||pid==0x67));
        candidate.raw_only=true;assert(candidate.valid());
    }
    {
        Sim sim(p,t);Elm elm(sim,p,true,[]{return true;});elm.configure();
        std::uint64_t clock=100;unsigned waits=0;
        const auto stalled=acquire_live(elm,0x10,plan(),[&]{return clock;},[]{return true;},
            [&](unsigned){++waits;});
        assert(waits==32&&!stalled.completed&&stalled.completed_cycles==1&&stalled.samples.size()==1);
        assert(stalled.trace.back().exchange.command=="WAIT"&&
            stalled.trace.back().exchange.outcome==FreezeOutcome::cancelled);
        assert(sim.index==8);
        assert(replay_live(p,0x10,plan(),stalled.trace).error==stalled.error);
    }
    {
        Sim sim(p,t);Elm elm(sim,p,true,[]{return true;});elm.configure();
        std::uint64_t clock=100;sim.advance_clock=&clock;
        auto limited=plan();limited.budget_ms=3000;
        const auto expired=acquire_live(elm,0x10,limited,[&]{return clock;},[]{return true;},
            [&](unsigned ms){clock+=ms;});
        assert(!expired.completed&&expired.samples.empty()&&sim.index==1);
        assert(expired.error=="BUDGET_EXHAUSTED"&&expired.trace.size()==1);
        assert(expired.trace.front().exchange.outcome==FreezeOutcome::late);
        assert(replay_live(p,0x10,limited,expired.trace).error==expired.error);
    }
    auto invalid=plan();invalid.pids={12,12};assert(!invalid.valid());
    invalid=plan();invalid.pids={0};assert(!invalid.valid());
    invalid=plan();invalid.interval_ms=99;assert(!invalid.valid());
    assert(!plan().allows(Data{4})&&!plan().allows(Data{1,13}));
}
}
int main(int argc,char** argv){
    using cd::network::history::historical_legacy_live;
    using cd::network::history::historical_live_csv;
    if(argc==5&&std::string_view(argv[1])=="--write-historical-live-fixture"){
        const std::string_view profile(argv[2]),kind(argv[3]);
        if(profile.size()!=1||profile[0]<'1'||profile[0]>'5')return 2;
        const auto protocol=static_cast<Protocol>(profile[0]-'0');
        auto scope=plan(kind=="raw");
        auto trace=fixture(protocol);
        if(kind=="timeout")trace[7].exchange.raw=wire(protocol,0x20,{0x41,12,0x1f,0x40});
        else if(kind=="wrong-vin")trace.back().exchange.raw=vin_rows(protocol,OTHER);
        else if(kind!="numeric"&&kind!="raw"&&kind!="journal"&&kind!="prefix")return 2;
        if(kind=="journal"||kind=="prefix"){
            CaptureJournal journal(argv[4],LiveCapture{protocol,0x10,scope,{}});
            for(const auto& row:trace)journal.append(row);
            if(kind=="journal")journal.finish();
            return 0;
        }
        const auto capture=encode_live_capture({protocol,0x10,scope,trace});
        std::ofstream out(argv[4],std::ios::binary);
        out.write(reinterpret_cast<const char*>(capture.data()),static_cast<std::streamsize>(capture.size()));
        out.close();return out?0:2;
    }
    if(argc!=1)return 2;
    for(const auto protocol:{Protocol::pwm,Protocol::vpw,Protocol::iso9141,Protocol::kwp_slow,Protocol::kwp_fast}){
        historical_source_isolation(protocol);
        // The original LLR header binds early inventory termination.
        // LJ reconstruction must retain the same policy and source bytes.
        {
            auto scope=plan();scope.selected_inventory_only=true;
            auto trace=fixture(protocol);
            trace[5].exchange.raw=wire(protocol,0x10,{0x41,0,0,0x10,0,1});
            const auto capture=encode_live_capture({protocol,0x10,scope,trace});
            assert(capture[6]==2&&decode_live_capture(capture).plan==scope);
            const auto result=inspect_live_capture(capture,protocol,0x10,VIN);
            assert(result.completed&&!result.inventory_complete&&result.advertised.contains(12));
            assert(cd::json::parse_report(live_report(result)).at("selected_inventory_only").boolean());
            const auto report=historical_legacy_live(capture,protocol,0x10,VIN);
            assert(report.at("completed").boolean()&&!report.at("inventory_complete").boolean());
            assert(report.at("inventory_pages").array().size()==1);
            assert(report.at("summary").array()[0].at("mean").finite_number()==2050);
            journal_round_trip(protocol,scope,trace,live_csv(result));
            auto strict=scope;strict.selected_inventory_only=false;
            rejects([&]{(void)replay_live(protocol,0x10,strict,trace);});
            // Another source's advertisement cannot admit the selected ECU.
            auto unadvertised=trace;
            unadvertised[5].exchange.raw=wire(protocol,0x10,{0x41,0,0,0,0,0})+
                wire(protocol,0x20,{0x41,0,0,0x10,0,0});
            unadvertised.resize(6);
            const auto denied=replay_live(protocol,0x10,scope,unadvertised);
            assert(!denied.completed&&denied.samples.empty()&&denied.error=="SELECTED_PID_NOT_VERIFIED");
        }
        for(const bool raw:{false,true}){
            const auto scope=plan(raw);
            const auto trace=fixture(protocol);
            const auto capture=encode_live_capture({protocol,0x10,scope,trace});
            const auto original=cd::legacy::inspect_live_capture(capture,protocol,0x10,VIN);
            const auto report=historical_legacy_live(capture,protocol,0x10,VIN);
            assert(report.at("schema").string()=="camarodiag-j1979-legacy-live-v1");
            assert(report.at("completed").boolean()&&report.at("raw_only").boolean()==raw);
            assert(report.at("transport_exchanges").array().size()==13);
            assert(report.at("admission").array().size()==3&&report.at("observations").array().size()==2);
            assert(report.at("source_capture_sha256").string()==cd::socketcampaign::sha256(capture));
            assert(report.at("source_report_sha256").string()==cd::socketcampaign::sha256(live_report(original)));
            assert(!report.at("physically_addressed").boolean()&&!report.at("physical_vehicle_verified").boolean());
            assert(report.at("other_response_sources").array().at(0).string()=="20");
            const auto& operating=report.at("operating_context");
            assert(operating.at("identity_rechecked").boolean()==!raw);
            assert(!operating.at("physical_vehicle_verified").boolean());
            assert(operating.at("fuel_trims").array().empty());
            const auto& summary=report.at("summary").array().front();
            if(raw)assert(summary.at("mean").null());
            else assert(summary.at("mean").finite_number()==2050);
            const auto csv=historical_live_csv(report,std::string(VIN));
            assert(csv.find(raw?"RAW,,,010C,410C1F40,RAW_UNINTERPRETED":"PASSED,2000.0,rpm,010C,410C1F40,")!=std::string::npos);
            TemporaryJournal file;
            const auto path=file.path.string();
            {
                CaptureJournal journal(path.c_str(),LiveCapture{protocol,0x10,scope,{}});
                for(const auto& row:trace)journal.append(row);
                rejects([&]{(void)historical_legacy_live(file.bytes(),protocol,0x10,VIN);});
                journal.finish();
            }
            const auto journal=file.bytes();
            const auto from_journal=historical_legacy_live(journal,protocol,0x10,VIN);
            assert(from_journal.at("source_kind").string()=="LJ/1");
            assert(from_journal.at("source_capture_sha256").string()==cd::socketcampaign::sha256(journal));
            assert(from_journal.at("original_capture_sha256").string()==cd::socketcampaign::sha256(capture));
            assert(historical_live_csv(from_journal)==csv);
            rejects([&]{(void)historical_legacy_live(capture,protocol,0x20,VIN);});
            rejects([&]{(void)historical_legacy_live(capture,protocol,0x10,OTHER);});
            auto truncated=capture;truncated.pop_back();
            rejects([&]{(void)historical_legacy_live(truncated,protocol,0x10,VIN);});
        }
        auto partial=fixture(protocol);partial[7].exchange.raw=wire(protocol,0x20,{0x41,12,0x1f,0x40});
        const auto capture=encode_live_capture({protocol,0x10,plan(),partial});
        const auto report=historical_legacy_live(capture,protocol,0x10,VIN);
        assert(report.at("completed").boolean());
        const auto& summary=report.at("summary").array().front();
        assert(summary.at("status_counts").at("TIMEOUT").unsigned_integer()==1);
        assert(summary.at("mean").finite_number()==2100);
        auto wrong=fixture(protocol);wrong.back().exchange.raw=vin_rows(protocol,OTHER);
        const auto wrong_numeric=encode_live_capture({protocol,0x10,plan(),wrong});
        rejects([&]{(void)historical_legacy_live(wrong_numeric,protocol,0x10,VIN);});
        const auto wrong_raw=encode_live_capture({protocol,0x10,plan(true),wrong});
        const auto unverified=historical_legacy_live(wrong_raw,protocol,0x10,VIN);
        assert(!unverified.at("completed").boolean());
        assert(unverified.at("stop_reason").string()=="FINAL_VIN_MISMATCH");
        assert(unverified.at("summary").array().front().at("mean").null());
    }
    variants();failures();acquisition_deadlines();scheduler_failure_evidence();
}
