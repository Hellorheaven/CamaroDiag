#include "j1979_socket_campaign.hpp"
#include "j1979_live_export.hpp"
#include "j1979_live_evidence.hpp"
#include "j1979_catalogue_projection.hpp"
#include "j1979_native_live_inspection.hpp"
#include "j1979_live_history.hpp"
#include <fstream>
#include <filesystem>
#include <algorithm>
#include <array>
#include <cassert>
#include <cstdlib>
#include <stdexcept>
#include <sys/stat.h>
#include <unistd.h>
using namespace cd::socketcampaign;
namespace {
constexpr std::string_view vin="1G1FA1RXXR0123456";
struct File{
    int fd{-1};
    File(){
        char named[]="/tmp/camarodiag-scj-XXXXXX";
        fd=mkstemp(named);assert(fd>=0);name=named;
        assert(fchmod(fd,0600)==0);
    }
    std::string name;
    ~File(){if(fd>=0)close(fd);if(!name.empty())unlink(name.c_str());}
    Data read()const{
        struct stat s{};assert(fstat(fd,&s)==0&&s.st_size>=0);
        Data out(static_cast<std::size_t>(s.st_size));
        std::size_t at=0;
        while(at<out.size()){
            auto n=pread(fd,out.data()+at,out.size()-at,static_cast<off_t>(at));
            assert(n>0);at+=static_cast<std::size_t>(n);
        }
        return out;
    }
};
struct Fake{
    std::uint64_t time{1000};
    unsigned calls{},vin_calls{},clock_calls{},stall_at{},stall_ms{};
    unsigned context_calls{},context_stall_at{},context_stall_ms{},context_throw_at{};
    bool revoked{},timeout_speed{},bad_final{},oversize{},fail_persistence{},continuation{};
    int fd{-1};
    unsigned channel_fixture{},sample_count{},wait_calls{},wait_behavior{};
};
std::uint64_t clock(void* p){auto& f=*static_cast<Fake*>(p);if(++f.clock_calls==f.stall_at)f.time+=f.stall_ms;return f.time;}
bool current(void* p){
    auto& f=*static_cast<Fake*>(p);
    ++f.context_calls;
    if(f.context_calls==f.context_stall_at)f.time+=f.context_stall_ms;
    if(f.context_calls==f.context_throw_at)throw std::runtime_error("context unavailable");
    return !f.revoked;
}
bool wait(void* p,unsigned n){
    auto& f=*static_cast<Fake*>(p);++f.wait_calls;
    if(f.wait_behavior==2)throw std::runtime_error("scheduler interrupted");
    if(f.wait_behavior!=1)f.time+=n;
    return true;
}
int exchange(void* context,const uint8_t* q,std::size_t n,uint8_t* r,std::size_t* size,unsigned timeout){
    auto& f=*static_cast<Fake*>(context);
    assert(j1979_can_allowed_read(q,n)&&timeout&&timeout<=2500);
    ++f.calls;f.time+=5;
    if(f.fail_persistence){assert(fchmod(f.fd,0644)==0);return -1;}
    Data out;
    if(n==2&&q[0]==9&&q[1]==2){
        ++f.vin_calls;out={0x49,2,1};
        const std::string_view identity=f.bad_final&&f.vin_calls>1?"2G1FA1RXXR0123456":vin;
        out.insert(out.end(),identity.begin(),identity.end());
    }else if(n==1)out={static_cast<uint8_t>(q[0]+0x40),0};
    else if(n==3&&q[0]==2&&q[1]==2)out={0x42,2,0,0,0};
    else if(f.channel_fixture&&q[0]==1){
        const auto pid=q[1];
        if(f.channel_fixture<=2){
            if(pid==0)out={0x41,0,4,0,0,static_cast<uint8_t>(f.channel_fixture==1?8:0)};
            else if(pid==0x1d){assert(f.channel_fixture==1);out={0x41,0x1d,0x30};}
            else if(pid==6)out=++f.sample_count==1?Data{0x41,6,0x80,0x90}:Data{0x41,6,0x90};
            else assert(false);
        }else{
            if(pid==0||pid==0x20||pid==0x40)out={0x41,pid,0,0,0,1};
            else if(pid==0x60)out={0x41,pid,2,0,0,0};
            else if(pid==0x67){
                ++f.sample_count;
                out=f.channel_fixture==4?Data{0x41,pid,0,0xff,0xff}:
                    f.sample_count==1?Data{0x41,pid,3,90,40}:Data{0x41,pid,1,100,40};
            }else assert(false);
        }
    }
    else if(q[1]==0)out={static_cast<uint8_t>(q[0]+0x40),0,0,static_cast<uint8_t>(q[0]==1?0x18:0),0,static_cast<uint8_t>(f.continuation&&q[0]==1?1:0)};
    else if(q[0]==1&&q[1]==0x20&&f.continuation)out={0x41,0x20,0,0,0,0};
    else if(q[0]==1&&q[1]==12){
        if(f.oversize){*size=4096;return 0;}
        out={0x41,12,0x1a,0xf8};
    }else if(q[0]==1&&q[1]==13){
        if(f.timeout_speed){*size=0;return 1;}
        out={0x41,13,42};
    }else assert(false);
    assert(out.size()<=*size);std::copy(out.begin(),out.end(),r);*size=out.size();return 0;
}
Plan plan(bool live){
    Plan p{};p.operation=live?Operation::live:Operation::scan;p.tx=0x7e0;p.rx=0x7e8;
    p.vin=vin;p.interface="vcan0";p.budget_ms=90000;
    if(live){p.pids={12,13};p.cycles=2;p.interval_ms=500;}
    assert(p.valid());return p;
}
Link link(Fake& f){return {exchange,clock,current,wait,&f};}
template<class F>void rejects(F f){
    bool rejected=false;try{f();}catch(const std::exception&){rejected=true;}assert(rejected);
}
Data rebuilt(const Journal& j){
    auto result=encode_header(j.plan);
    for(std::size_t i=0;i<j.events.size();++i){
        auto frame=encode_event(j.events[i],i);result.insert(result.end(),frame.begin(),frame.end());
    }
    return result;
}

// Synthetic documented definition; not a claim about a licensed SAE edition.
cd::catalogue::Catalogue test_catalogue(){
    using namespace cd::catalogue;
    Catalogue c{};c.edition="Synthetic";c.reference_sha256=std::string(64,'a');
    Definition d{};d.pid=12;d.width=2;d.protocols={Transport::can};d.reference="Synthetic RPM";
    Signal s{};s.name="rpm";s.unit="rpm";s.reference="Synthetic RPM";s.bits={0,16,Order::msb0};
    s.scale={1,4};s.offset={0,1};d.signals.push_back(s);c.definitions.push_back(d);
    return c;
}

void complete(bool live,Fake f={}){
    File file;
    Writer w(file.fd,plan(live));
    const auto r=record(plan(live),link(f),w);
    const auto prefix=decode(file.read(),true);
    assert(!prefix.terminal);
    const auto interrupted=replay(prefix);
    assert(interrupted.prefix&&!interrupted.completed&&interrupted.report.empty());
    rejects([&]{(void)decode(file.read(),false);});
    finish(w,r);
    const auto data=file.read();
    const auto j=decode(data,false);
    assert(j.terminal&&!j.torn&&j.plan==plan(live)&&j.verified_bytes==data.size());
    assert(rebuilt(j)==data);
    const auto same=replay(j);
    assert(same.report==r.report&&same.completed==r.completed&&same.stop==r.stop&&same.exchanges==f.calls);
    assert(same.dispatch_calls==f.calls&&same.response_records==f.calls);
    assert(r.completed==(!f.timeout_speed&&!f.bad_final&&!f.oversize));
    const auto checked=proof(j,same,sha256(data));
    assert(checked.at("report_sha256").string()==sha256(std::string_view(r.report)));
    assert(!checked.at("physical_vehicle_verified").boolean()&&!checked.at("permits_automatic_retry").boolean());
    using cd::network::history::LiveEvidenceKind;
    if(live){
        const auto projected=cd::network::history::project_live_evidence(LiveEvidenceKind::socket_journal,data,{0x7e0,0x7e8},vin);
        assert(projected.source_sha256==sha256(data)&&projected.raw_report_sha256==sha256(r.report));
        assert(projected.projection.report.at("transport_recipe_replayed").boolean());
        assert(projected.projection.report.at("evidence_kind").string()=="SCJ/1");
        const auto cat=test_catalogue();
        const auto exact=cd::catalogue::project_can_recording(data,vin,0x7e0,0x7e8,0,cat,sha256(data),std::string(64,'b'));
        assert(exact.transport_recording_kind=="SCJ/1"&&exact.raw_report_sha256==sha256(r.report));
        if(exact.identity_rechecked){
            for(const auto& row:exact.rows)if(row.pid==12&&row.source_status=="RAW")
                assert(row.signals.size()==1&&row.signals[0].value->numerator=="1726");
        }else for(const auto& row:exact.rows)assert(row.signals.empty());
        const auto exact_report=cd::json::parse_report(cd::catalogue::report(cat,exact));
        assert(exact_report.at("transport_recipe_replayed").boolean());
        assert(cd::catalogue::projection_csv(cat,exact).find(exact.raw_report_sha256)!=std::string::npos);
        rejects([&]{cd::catalogue::project_can_recording(data,vin,0x7e0,0x7e8,0,cat,std::string(64,'c'),std::string(64,'b'));});
        const auto csv=cd::network::history::native_live_csv(projected.projection);
        const auto checked_csv=cd::network::history::verify_live_evidence_csv(projected,csv);
        assert(checked_csv.at("consistent").boolean());
        assert(checked_csv.at("csv_sha256").string()==sha256(csv));
        assert(checked_csv.at("original_capture_replayed").boolean());
        assert(!checked_csv.at("physical_vehicle_verified").boolean());
        assert(checked_csv.at("numeric_projection_complete").boolean()==projected.projection.complete);
        const auto edited=cd::network::history::verify_live_evidence_csv(projected,csv+"\n");
        assert(!edited.at("consistent").boolean()&&!edited.at("numeric_projection_complete").boolean());
        assert(!edited.at("transport_recipe_replayed").boolean());
        rejects([&]{(void)cd::network::history::verify_live_evidence_csv(projected,"");});
        assert(csv.find("evidence_kind,source_sha256,raw_report_sha256")!=std::string::npos);
        assert(csv.find(projected.source_sha256)!=std::string::npos&&csv.find(projected.raw_report_sha256)!=std::string::npos);
        assert(csv.find(vin)!=std::string::npos);
        const auto report=cd::network::history::project_live_evidence(LiveEvidenceKind::report,
            {reinterpret_cast<const std::uint8_t*>(r.report.data()),r.report.size()},{0x7e0,0x7e8},vin);
        assert(!report.projection.report.at("original_capture_replayed").boolean());
        const auto report_bytes=std::span<const std::uint8_t>{
            reinterpret_cast<const std::uint8_t*>(r.report.data()),r.report.size()};
        const auto application=cd::catalogue::project_can_recording(report_bytes,vin,0x7e0,0x7e8,0,cat,
            sha256(r.report),std::string(64,'b'),true);
        assert(application.application_report_only&&application.transport_recording_kind=="NATIVE_REPORT");
        assert(application.rows.size()==exact.rows.size()&&application.identity_rechecked==exact.identity_rechecked);
        for(std::size_t i=0;i<application.rows.size();++i){
            assert(application.rows[i].response==exact.rows[i].response);
            assert(application.rows[i].status==exact.rows[i].status);
        }
        const auto app_json=cd::json::parse_report(cd::catalogue::report(cat,application));
        assert(app_json.at("source_report_sha256").string()==sha256(r.report));
        assert(!app_json.find("source_capture_sha256"));
        assert(app_json.at("source_application_replay_verified").boolean());
        assert(!app_json.at("native_capture_replayed").boolean());
        assert(!app_json.at("transport_recipe_replayed").boolean());
        assert(!app_json.at("physical_vehicle_verified").boolean());
        const auto app_csv=cd::catalogue::projection_csv(cat,application);
        assert(app_csv.find("source_report_sha256")!=std::string::npos);
        assert(app_csv.find("source_capture_sha256")==std::string::npos);
        rejects([&]{cd::catalogue::project_can_recording(report_bytes,vin,0x7e0,0x7e8,6,cat,
            sha256(r.report),std::string(64,'b'),true);});
        rejects([&]{cd::catalogue::project_can_recording(report_bytes,vin,0x7e1,0x7e9,0,cat,
            sha256(r.report),std::string(64,'b'),true);});
        auto mislabeled=application;
        mislabeled.application_report_only=false;
        rejects([&]{cd::catalogue::report(cat,mislabeled);});
        rejects([&]{cd::catalogue::projection_csv(cat,mislabeled);});
        const std::array duplicate{projected.projection,report.projection};
        const std::array digests{projected.source_sha256,report.source_sha256};
        rejects([&]{(void)cd::network::history::compare_native_live(duplicate,digests);});
        const auto proof=cd::network::history::verify_live_evidence(projected,projected.projection.report,std::string(64,'a'));
        assert(proof.at("consistent").boolean());
        auto tampered=projected.projection.report.object();
        tampered["raw_report_sha256"]=cd::json::Value{std::string(64,'b')};
        assert(!cd::network::history::verify_live_evidence(projected,cd::json::Value{tampered},std::string(64,'a')).at("consistent").boolean());
        rejects([&]{cd::network::history::project_live_evidence(LiveEvidenceKind::socket_journal,data,{0x7e1,0x7e9},vin);});
        auto torn=data;torn.pop_back();
        rejects([&]{cd::network::history::project_live_evidence(LiveEvidenceKind::socket_journal,torn,{0x7e0,0x7e8},vin);});
    }else rejects([&]{cd::network::history::project_live_evidence(LiveEvidenceKind::socket_journal,data,{0x7e0,0x7e8},vin);});
    auto corrupt=data;corrupt.back()^=1;rejects([&]{(void)decode(corrupt,true);});
    auto extra=data;extra.push_back('E');rejects([&]{(void)decode(extra,true);});
    auto short_tail=data;short_tail.pop_back();
    const auto torn=decode(short_tail,true);
    assert(torn.torn&&!torn.terminal&&replay(torn).prefix);
    auto wrong=j;wrong.events.back().bytes[0]^=1;
    rejects([&]{(void)replay(decode(rebuilt(wrong),false));});
    auto changed=j;
    auto intent=std::find_if(changed.events.begin(),changed.events.end(),[](const Event& e){return e.kind==Kind::intent;});
    assert(intent!=changed.events.end());
    intent->bytes={1,0};
    rejects([&]{(void)replay(decode(rebuilt(changed),false));});
    // Cut exactly after intent: the outcome is unknown, not a timeout.
    const auto first=std::find_if(j.events.begin(),j.events.end(),[](const Event& e){return e.kind==Kind::intent;});
    auto pending=j;pending.events.resize(static_cast<std::size_t>(first-j.events.begin())+1);
    const auto prefix_check=replay(decode(rebuilt(pending),true));
    assert(prefix_check.prefix&&prefix_check.pending_exchange&&!prefix_check.completed&&prefix_check.exchanges==1);
    rejects([&]{w.append({Kind::clock,1,0,{}});});
}
}
int main(int argc,char** argv){
    using cd::network::history::historical_socket_live;
    using cd::network::history::historical_live_csv;
    if(argc==4&&std::string_view(argv[1])=="--write-historical-live-fixture"){
        const std::string_view variant(argv[2]);
        auto scope=plan(true);Fake transport{};
        if(variant=="raw")scope.raw_recording_only=true;
        else if(variant=="timeout")transport.timeout_speed=true;
        else if(variant=="wrong-vin")transport.bad_final=true;
        else if(variant!="numeric"&&variant!="prefix")return 2;
        File file;Writer w(file.fd,scope);
        const auto result=record(scope,link(transport),w);
        if(variant!="prefix")finish(w,result);
        const auto bytes=file.read();
        std::ofstream out(argv[3],std::ios::binary);
        out.write(reinterpret_cast<const char*>(bytes.data()),static_cast<std::streamsize>(bytes.size()));
        out.close();return out?0:2;
    }
    if(argc!=1)return 2;
    // Real native scheduler callbacks, independent SCJ replay, and the
    // historical application export must agree on each signal, including
    // a missing bank, an absent second coolant sensor and an empty mask.
    for(unsigned fixture=1;fixture<=4;++fixture){
        File file;auto scope=plan(true);scope.pids={static_cast<uint8_t>(fixture<=2?6:0x67)};
        scope.interval_ms=100;scope.selected_inventory_only=true;
        Fake transport{};transport.channel_fixture=fixture;
        Writer w(file.fd,scope);const auto result=record(scope,link(transport),w);finish(w,result);
        assert(result.completed&&transport.sample_count==2);
        const auto bytes=file.read();const auto history=historical_socket_live(bytes,{0x7e0,0x7e8},vin);
        const auto& channels=history.at("multi_signal_summary").array();
        assert(history.at("summary").array()[0].at("mean").null());
        assert(history.at("completed").boolean()==(fixture!=4));
        const auto csv=historical_live_csv(history);
        if(fixture==4){
            assert(channels.empty()&&history.at("stop_reason").string()=="NO_VERIFIED_MEASUREMENT");
            assert(history.at("observations").array().size()==2);
            assert(csv.find("RAW,,,0167,416700FFFF,")!=std::string::npos);
        }else{
            assert(channels.size()==(fixture==2?1:2));
            assert(channels[0].at("mean").finite_number()==(fixture<=2?6.25:55.0));
            if(fixture!=2){
                assert(channels[1].at("mean").finite_number()==(fixture==1?12.5:0.0));
                assert(channels[1].at("missing").unsigned_integer()==1);
            }else assert(history.at("observations").array()[0].at("detail").string()=="UPPER_BANK_UNVERIFIED");
            assert(std::count(csv.begin(),csv.end(),'\n')==(fixture==2?3:4));
        }
        assert(file.read()==bytes);
    }
    // The policy is part of the journal header and changes the exact
    // expected request sequence. Old headers continue to require all pages.
    for(bool selected:{false,true}){
        File file;auto scope=plan(true);scope.selected_inventory_only=selected;
        Fake transport{};transport.continuation=true;
        Writer w(file.fd,scope);const auto result=record(scope,link(transport),w);finish(w,result);
        const auto bytes=file.read();const auto journal=decode(bytes,false);
        assert(journal.plan==scope&&result.completed);
        assert(replay(journal).report==result.report);
        assert(transport.calls==(selected?7:8));
        const auto report=historical_socket_live(bytes,{0x7e0,0x7e8},vin);
        assert(report.at("completed").boolean()&&report.at("inventory_complete").boolean()!=selected);
        assert(report.at("inventory_pages").array().size()==(selected?1:2));
        assert(report.at("summary").array()[0].at("mean").finite_number()==1726);
        auto changed=journal;changed.plan.selected_inventory_only=!selected;
        rejects([&]{(void)replay(changed);});
        assert(file.read()==bytes);
    }
    auto invalid_selection=plan(false);invalid_selection.selected_inventory_only=true;assert(!invalid_selection.valid());
    // One acquisition, two representations. No transport is reopened and
    // the historical report remains bound to its original SCJ bytes.
    for(const bool raw:{false,true})for(const bool timeout:{false,true}){
        File file;auto scope=plan(true);scope.raw_recording_only=raw;
        Writer w(file.fd,scope);Fake transport{};transport.timeout_speed=timeout;
        const auto result=record(scope,link(transport),w);
        const auto prefix=file.read();
        rejects([&]{(void)historical_socket_live(prefix,{0x7e0,0x7e8},vin);});
        finish(w,result);
        const auto bytes=file.read();const auto calls=transport.calls;
        const auto report=historical_socket_live(bytes,{0x7e0,0x7e8},vin);
        assert(report.at("schema").string()=="camarodiag-j1979-live-v1");
        assert(report.at("completed").boolean()==!timeout);
        assert(report.at("raw_only").boolean()==raw);
        assert(report.at("native_capture_replayed").boolean());
        assert(report.at("source_capture_sha256").string()==sha256(bytes));
        assert(report.at("source_report_sha256").string()==sha256(result.report));
        assert(report.at("observations").array().size()==4);
        assert(report.at("admission").array().size()==3);
        assert(report.at("observed_vin").string()==vin);
        assert(!report.at("physical_vehicle_verified").boolean());
        const auto& rpm=report.at("summary").array()[0];
        assert(rpm.at("attempted").unsigned_integer()==2);
        if(raw)assert(rpm.at("mean").null());
        else assert(rpm.at("mean").finite_number()==1726);
        const auto& speed=report.at("summary").array()[1];
        if(timeout)assert(speed.at("status_counts").at("TIMEOUT").unsigned_integer()==2&&speed.at("mean").null());
        const auto csv=historical_live_csv(report,std::string(vin));
        assert(csv.find(raw?"RAW,,,010C,410C1AF8,RAW_UNINTERPRETED":"PASSED,1726.0,rpm,010C,410C1AF8,")!=std::string::npos);
        assert(transport.calls==calls&&file.read()==bytes);
        rejects([&]{(void)historical_socket_live(bytes,{0x7e1,0x7e9},vin);});
        rejects([&]{(void)historical_socket_live(bytes,{0x7e0,0x7e8},"2G1FA1RXXR0123456");});
    }
    // On-device publication binds both the original journal and exact raw
    // JSON bytes, and never overwrites a pre-existing destination.
    {
        File capture,raw;auto scope=plan(true);Writer w(capture.fd,scope);Fake transport{};
        const auto result=record(scope,link(transport),w);
        assert(write(raw.fd,result.report.data(),result.report.size())==static_cast<ssize_t>(result.report.size()));
        finish(w,result);
        const auto bytes=capture.read();
        const auto path=raw.name+".historical.json";
        {
            cd::liveexport::Destination destination(path.c_str());
            const auto publish=[&](std::string_view expected,cd::network::Pair pair){
                return cd::liveexport::publish_historical_socket(capture.fd,capture.name.c_str(),
                    raw.fd,raw.name.c_str(),expected,pair,vin,destination);
            };
            rejects([&]{(void)publish(result.report+" ",{0x7e0,0x7e8});});destination.check_empty();
            rejects([&]{(void)publish(result.report,{0x7e1,0x7e9});});destination.check_empty();
            const auto exported=publish(result.report,{0x7e0,0x7e8});
            assert(exported.complete&&exported.samples==4&&exported.source_sha256==sha256(bytes));
            const auto canonical=cd::json::serialize(historical_socket_live(bytes,{0x7e0,0x7e8},vin))+"\n";
            destination.check_preserved(canonical);
            rejects([&]{(void)publish(result.report,{0x7e0,0x7e8});});
            destination.check_preserved(canonical);
            assert(capture.read()==bytes);
        }
        assert(unlink(path.c_str())==0);
    }
    // A changed final identity may retain raw evidence but cannot produce
    // attributed historical numeric measurements.
    {
        File file;auto scope=plan(true);Writer w(file.fd,scope);
        Fake transport{};transport.bad_final=true;
        const auto result=record(scope,link(transport),w);finish(w,result);
        rejects([&]{(void)historical_socket_live(file.read(),{0x7e0,0x7e8},vin);});
        assert(!result.completed);
    }
    complete(false);complete(true);
    Fake f{};f.timeout_speed=true;complete(true,f);
    f={};f.bad_final=true;complete(true,f);complete(false,f);
    f={};f.oversize=true;complete(true,f);complete(false,f);
    // A raw-only campaign has an independent mode commitment, preserves
    // timeout rows, and must not publish engineering projections.
    for(bool timeout:{false,true}){
        File file,raw;
        auto scope=plan(true);scope.raw_recording_only=true;
        Writer w(file.fd,scope);Fake transport{};transport.timeout_speed=timeout;
        const auto result=record(scope,link(transport),w);
        assert(result.completed==!timeout);
        assert(write(raw.fd,result.report.data(),result.report.size())==static_cast<ssize_t>(result.report.size()));
        finish(w,result);
        const auto j=decode(file.read(),false);
        assert(j.plan.raw_recording_only&&replay(j).report==result.report);
        const auto offline=cd::liveexport::replay_raw(file.read(),cd::network::history::LiveEvidenceKind::socket_journal,{0x7e0,0x7e8},vin);
        assert(offline.report==result.report&&offline.completed==!timeout&&offline.samples==4);
        rejects([&]{(void)cd::network::history::project_live_evidence(cd::network::history::LiveEvidenceKind::socket_journal,file.read(),{0x7e0,0x7e8},vin);});
        assert(offline.report_sha256==sha256(result.report)&&offline.source_sha256==sha256(file.read()));
        rejects([&]{(void)cd::liveexport::replay_raw(file.read(),cd::network::history::LiveEvidenceKind::socket_journal,{0x7e1,0x7e9},vin);});
        auto changed=j;changed.plan.raw_recording_only=false;
        rejects([&]{(void)replay(changed);});
        const auto root=cd::json::parse_report(result.report);
        assert(root.at("raw_recording_only").boolean()&&root.at("operating_context").null());
        for(const auto& row:root.at("steps").array())assert(row.at("measurement").null());
        const auto csv=raw.name+".raw.csv";
        {
            cd::liveexport::Destination none(nullptr),table(csv.c_str());
            using cd::network::history::LiveEvidenceKind;
            rejects([&]{(void)cd::liveexport::publish_recorded(file.fd,file.name.c_str(),
                LiveEvidenceKind::socket_journal,{},raw.fd,raw.name.c_str(),result.report,
                {0x7e1,0x7e9},vin,0,none,table,true);});
            table.check_empty();
            const auto exported=cd::liveexport::publish_recorded(file.fd,file.name.c_str(),
                LiveEvidenceKind::socket_journal,{},raw.fd,raw.name.c_str(),result.report,
                {0x7e0,0x7e8},vin,0,none,table,true);
            assert(exported.complete==!timeout&&exported.samples==4&&exported.source_sha256==sha256(file.read()));
            char contents[4096]{};
            const auto n=pread(table.descriptor(),contents,sizeof(contents),0);
            assert(n>0);
            const std::string_view csv_text(contents,static_cast<std::size_t>(n));
            assert(csv_text.starts_with("cycle,pid_hex,started_elapsed_ms,elapsed_ms,duration_ms,status,value,unit,request_hex,response_hex,detail\r\n"));
            assert(csv_text.find(",,,010C,410C")!=std::string_view::npos);
            assert(csv_text.find("engine-rpm")==std::string_view::npos&&csv_text==offline.csv);
        }
        assert(unlink(csv.c_str())==0);
    }
    auto invalid_raw_scan=plan(false);invalid_raw_scan.raw_recording_only=true;assert(!invalid_raw_scan.valid());
    // Numeric exports are based on durable raw bytes, never on a second
    // acquisition or a caller-supplied numeric summary.
    {
        File file,raw;
        Writer w(file.fd,plan(true));Fake transport{};
        unsigned observed=0;
        const auto observer=[](void* context,const j1979_live_step* row){
            assert(row&&std::string_view(row->phase)=="SAMPLE"&&row->cycle>0);
            ++*static_cast<unsigned*>(context);
        };
        const auto result=record(plan(true),link(transport),w,observer,&observed);
        assert(observed==4);
        assert(write(raw.fd,result.report.data(),result.report.size())==static_cast<ssize_t>(result.report.size()));
        finish(w,result);
        const auto json=raw.name+".json",csv=raw.name+".csv";
        {
            cd::liveexport::Destination projection(json.c_str()),table(csv.c_str());
            rejects([&]{cd::liveexport::Destination collision(json.c_str());});
            rejects([&]{(void)cd::liveexport::publish(raw.fd,raw.name.c_str(),result.report+" ",
                {0x7e0,0x7e8},vin,projection,table);});
            rejects([&]{(void)cd::liveexport::publish(raw.fd,raw.name.c_str(),result.report,
                {0x7e1,0x7e9},vin,projection,table);});
            projection.check_empty();table.check_empty();
            const auto exported=cd::liveexport::publish(raw.fd,raw.name.c_str(),result.report,
                {0x7e0,0x7e8},vin,projection,table);
            assert(exported.complete&&exported.samples==4&&exported.source_sha256==sha256(result.report));
            assert(std::filesystem::file_size(json)>0&&std::filesystem::file_size(csv)>0);
            rejects([&]{(void)cd::liveexport::publish(raw.fd,raw.name.c_str(),result.report,
                {0x7e0,0x7e8},vin,projection,table);});
        }
        assert(unlink(json.c_str())==0&&unlink(csv.c_str())==0);
        {
            cd::liveexport::Destination projection(json.c_str()),table(csv.c_str());
            using cd::network::history::LiveEvidenceKind;
            rejects([&]{(void)cd::liveexport::publish_recorded(file.fd,file.name.c_str(),
                LiveEvidenceKind::socket_journal,std::string(64,'a'),raw.fd,raw.name.c_str(),result.report,
                {0x7e0,0x7e8},vin,0,projection,table);});
            projection.check_empty();table.check_empty();
            const auto bound=cd::liveexport::publish_recorded(file.fd,file.name.c_str(),
                LiveEvidenceKind::socket_journal,sha256(file.read()),raw.fd,raw.name.c_str(),result.report,
                {0x7e0,0x7e8},vin,0,projection,table);
            assert(bound.complete&&bound.source_sha256==sha256(file.read()));
            assert(bound.source_sha256!=sha256(result.report));
        }
        assert(unlink(json.c_str())==0&&unlink(csv.c_str())==0);
        assert(symlink(raw.name.c_str(),json.c_str())==0);
        rejects([&]{cd::liveexport::Destination forbidden(json.c_str());});
        assert(unlink(json.c_str())==0);
    }
    for(bool bad_identity:{false,true}){
        File file,raw;
        Writer w(file.fd,plan(true));Fake transport{};
        transport.bad_final=bad_identity;transport.timeout_speed=!bad_identity;
        const auto result=record(plan(true),link(transport),w);
        assert(!result.completed);
        assert(write(raw.fd,result.report.data(),result.report.size())==static_cast<ssize_t>(result.report.size()));
        finish(w,result);
        const auto json=raw.name+".json";
        {
            cd::liveexport::Destination projection(json.c_str()),none(nullptr);
            const auto exported=cd::liveexport::publish(raw.fd,raw.name.c_str(),result.report,
                {0x7e0,0x7e8},vin,projection,none);
            assert(!exported.complete&&exported.samples==4);
            const auto root=cd::network::history::project_native_live(cd::json::parse_report(result.report),
                {0x7e0,0x7e8},vin).report;
            assert(root.at("identity_rechecked").boolean()==!bad_identity);
            assert(!root.at("all_requested_samples_interpreted").boolean());
            for(const auto& summary:root.at("summary").array()){
                assert(summary.at("requested_samples").unsigned_integer()==2);
                if(bad_identity)assert(summary.at("engineering_samples").unsigned_integer()==0);
            }
            if(bad_identity)for(const auto& sample:root.at("samples").array())
                assert(sample.at("signals").array().empty());
        }
        assert(unlink(json.c_str())==0);
    }
    // A reserved report whose path or permissions change cannot be
    // silently replaced. This is also the CU/3 report publication path.
    {
        File raw;
        const auto report=raw.name+".report";
        const auto moved=report+".moved";
        {
            cd::liveexport::Destination destination(report.c_str());
            assert(rename(report.c_str(),moved.c_str())==0);
            assert(symlink(raw.name.c_str(),report.c_str())==0);
            rejects([&]{destination.persist("report");});
            assert(std::filesystem::file_size(raw.name)==0);
            assert(unlink(report.c_str())==0&&rename(moved.c_str(),report.c_str())==0);
            assert(chmod(report.c_str(),0644)==0);
            rejects([&]{destination.persist("report");});
            assert(chmod(report.c_str(),0600)==0);
            destination.persist("report");
            rejects([&]{destination.persist("replacement");});
        }
        assert(std::filesystem::file_size(report)==6&&unlink(report.c_str())==0);
    }
    auto p=plan(true);p.pids={12,12};assert(!p.valid());
    p=plan(true);p.tx=0x7df;assert(!p.valid());
    p=plan(true);p.vin="INVALID";assert(!p.valid());
    rejects([]{(void)encode_event({Kind::intent,100,0,{4}},0);});
    rejects([]{(void)encode_event({Kind::response,1,0,{0x41,0}},0);});
    rejects([]{(void)encode_event({Kind::response,0,0,{0x41,0}},0);});
    // The fourth clock read (two engine checks after the initial clock) is the pre-dispatch
    // recheck after intent fsync. A stall there must prevent dispatch.
    {
        File file;Writer w(file.fd,plan(true));Fake transport{};
        transport.stall_at=4;transport.stall_ms=3000;
        const auto r=record(plan(true),link(transport),w);
        assert(transport.calls==0&&!r.completed&&r.exchanges==1&&r.response_records==1&&r.dispatch_calls==0);
        finish(w,r);
        const auto j=decode(file.read(),false);
        const auto checked=replay(j);
        assert(checked.report==r.report&&!checked.completed&&checked.dispatch_calls==0);
    }
    // The third context check (after two engine checks) is immediately before the first physical
    // dispatch, after durable intent. Its latency must not renew the timeout.
    for(bool failure:{false,true}){
        File file;Writer w(file.fd,plan(true));Fake transport{};
        if(failure)transport.context_throw_at=3;
        else {transport.context_stall_at=3;transport.context_stall_ms=3000;}
        const auto r=record(plan(true),link(transport),w);
        assert(transport.calls==0&&!r.completed&&r.exchanges==1&&
            r.dispatch_calls==0&&r.response_records==1);
        finish(w,r);
        const auto j=decode(file.read(),false);
        const auto checked=replay(j);
        assert(checked.report==r.report&&!checked.completed&&checked.dispatch_calls==0);
        const auto response=std::find_if(j.events.begin(),j.events.end(),[](const Event& e){
            return e.kind==Kind::response;
        });
        assert(response!=j.events.end()&&response->value==2&&response->aux==0);
    }
    // Scheduler failure remains a sealed partial journal, with no second
    // cycle requests and a reproducible terminal cancellation.
    for(unsigned behavior:{1u,2u}){
        File file;auto scope=plan(true);Writer w(file.fd,scope);Fake transport{};
        transport.wait_behavior=behavior;
        const auto r=record(scope,link(transport),w);
        assert(!r.completed&&r.stop=="CANCELLED");
        assert(transport.calls==4&&transport.vin_calls==1);
        // The first unchanged sample counts toward the 32-sample stall
        // limit; the final sample cancels before another wait is issued.
        assert(transport.wait_calls==(behavior==1?31u:1u));
        finish(w,r);
        const auto j=decode(file.read(),false);const auto checked=replay(j);
        assert(j.terminal&&!checked.completed&&checked.report==r.report);
        assert(checked.stop==r.stop&&checked.dispatch_calls==transport.calls);
        const auto terminal_wait=std::find_if(j.events.rbegin(),j.events.rend(),
            [](const Event& e){return e.kind==Kind::wait;});
        assert(terminal_wait!=j.events.rend()&&terminal_wait->aux==(behavior==1?1u:0u));
    }
    // A writer for a different plan is rejected before any ECU exchange.
    {
        File file;Writer w(file.fd,plan(true));Fake transport{};
        rejects([&]{(void)record(plan(false),link(transport),w);});
        assert(transport.calls==0);
    }
    // A same-length corruption in a previously persisted frame is
    // detected by the full replay before the terminal can be sealed.
    {
        File file;Writer w(file.fd,plan(true));Fake transport{};
        const auto result=record(plan(true),link(transport),w);
        const auto header=encode_header(plan(true));
        unsigned char byte{};
        assert(pread(file.fd,&byte,1,static_cast<off_t>(header.size()+15))==1);
        byte^=1;
        assert(pwrite(file.fd,&byte,1,static_cast<off_t>(header.size()+15))==1);
        rejects([&]{finish(w,result);});
        assert(!w.healthy());
    }
    {
        File file;Writer w(file.fd,plan(true));Fake transport{};
        auto result=record(plan(true),link(transport),w);
        result.report+=" ";
        rejects([&]{finish(w,result);});
        assert(!decode(file.read(),true).terminal);
    }
    // Failure before first intent does not dispatch an ECU request.
    {
        File file;Writer w(file.fd,plan(true));Fake transport{};
        assert(fchmod(file.fd,0644)==0);
        rejects([&]{(void)record(plan(true),link(transport),w);});
        assert(transport.calls==0);
    }
    // Failure after dispatch leaves a recoverable intent with no reply.
    {
        File file;Writer w(file.fd,plan(true));Fake transport{};
        transport.fail_persistence=true;transport.fd=file.fd;
        rejects([&]{(void)record(plan(true),link(transport),w);});
        assert(transport.calls==1);
        const auto j=decode(file.read(),true);
        const auto r=replay(j);
        assert(r.pending_exchange&&r.prefix&&!r.completed);
    }
}
