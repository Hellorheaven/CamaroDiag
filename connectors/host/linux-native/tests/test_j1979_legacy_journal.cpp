#include "j1979_legacy_journal.hpp"
#include "j1979_legacy_live_journal.hpp"
#include <cassert>
#include <cstdlib>
#include <filesystem>
#include <fstream>
#include <iterator>
#include <stdexcept>
#include <unistd.h>
using namespace cd::legacy;
namespace {
constexpr auto protocol=Protocol::vpw;
constexpr unsigned source=0x10;
constexpr const char* vin="1G1FA1E30D1234567";
struct Temporary {
    std::filesystem::path directory;
    Temporary(){char name[]="/tmp/camarodiag-lj-XXXXXX";const auto result=mkdtemp(name);assert(result);directory=result;}
    ~Temporary(){std::error_code ec;std::filesystem::remove_all(directory,ec);}
    std::string file(const char* name)const{return (directory/name).string();}
};
Data load(const std::string& path){
    std::ifstream file(path,std::ios::binary);assert(file);
    return Data(std::istreambuf_iterator<char>(file),{});
}
template<class F>void rejects(F f){bool failed=false;try{f();}catch(const std::exception&){failed=true;}assert(failed);}
void check_torn(const Data& bytes,size_t header,unsigned count,JournalKind kind){
    for(size_t n=header;n<bytes.size();++n){
        auto e=inspect_journal(Bytes(bytes).first(n),protocol,source,vin);
        assert(!e.terminal&&e.kind==kind&&e.observations<=count&&e.verified_bytes<=n);
        assert(e.verified_bytes+e.torn_bytes==n);
        assert(e.prefix_progress&&e.prefix_progress->consumed==e.observations);
        if(e.observations==0)assert(e.prefix_progress->next_command&&*e.prefix_progress->next_command=="0100");
        if(e.observations==count)assert(e.prefix_progress->recipe_ended&&!e.prefix_progress->next_command);
    }
}
void check_complete(const Data& bytes,const Data& expected,JournalKind kind,unsigned count,size_t header){
    const auto e=inspect_journal(bytes,protocol,source,vin);
    assert(e.kind==kind&&e.terminal&&e.observations==count&&e.capture==expected);
    assert(e.verified_bytes==bytes.size()&&e.torn_bytes==0&&!e.prefix_progress);
    const auto proof=verify_journal_capture(bytes,expected,protocol,source,vin);
    assert(proof.at("consistent").boolean()&&proof.at("candidate_capture_verified").boolean());
    assert(proof.at("journal_terminal_verified").boolean()&&!proof.at("execution_completed").boolean());
    assert(proof.at("observations").unsigned_integer()==count);
    assert(proof.at("candidate_capture_sha256").string()==proof.at("recovered_capture_sha256").string());
    assert(!proof.at("authenticated").boolean()&&!proof.at("physical_vehicle_verified").boolean());
    std::string report;
    switch(kind){
    case JournalKind::scan:report=scan_report(inspect_scan_capture(expected,protocol,source,vin));break;
    case JournalKind::freeze:report=freeze_report(inspect_freeze_capture(expected,protocol,source,vin));break;
    case JournalKind::live:report=live_report(inspect_live_capture(expected,protocol,source,vin));break;
    }
    const auto full=verify_journal_report(bytes,expected,report,protocol,source,vin);
    assert(full.at("consistent").boolean()&&full.at("report_verified").boolean());
    assert(!full.at("execution_completed").boolean());
    assert(full.at("report_sha256").string().size()==64);
    assert(!verify_journal_report(bytes,expected,report+"\n",protocol,source,vin).at("consistent").boolean());
    auto bad_capture=expected;bad_capture.back()^=1;
    const auto mismatch=verify_journal_capture(bytes,bad_capture,protocol,source,vin);
    assert(!mismatch.at("consistent").boolean()&&!mismatch.at("candidate_capture_verified").boolean());
    assert(!mismatch.at("identity_rechecked").boolean());
    assert(!verify_journal_report(bytes,bad_capture,report,protocol,source,vin).at("report_verified").boolean());
    rejects([&]{(void)verify_journal_capture(bytes,bytes,protocol,source,vin);});
    rejects([&]{(void)verify_journal_capture(Bytes(bytes).first(bytes.size()-1),expected,protocol,source,vin);});
    rejects([&]{(void)verify_journal_capture(bytes,expected,protocol,0x11,vin);});
    check_torn(bytes,header,count,kind);
    auto bad_tail=Data(bytes.begin(),bytes.begin()+header+1);
    bad_tail.back()=0xFF;
    rejects([&]{(void)inspect_journal(bad_tail,protocol,source,vin);});
    auto bad_terminal=Data(bytes.begin(),bytes.end()-5);
    bad_terminal[bytes.size()-12+4]^=1;
    rejects([&]{(void)inspect_journal(bad_terminal,protocol,source,vin);});
    rejects([&]{(void)inspect_journal(bytes,protocol,0x11,vin);});
    rejects([&]{(void)inspect_journal(bytes,protocol,source,"1G1FA1E30D1234568");});
    auto altered=bytes;altered[header+9]^=1;rejects([&]{(void)inspect_journal(altered,protocol,source,vin);});
    altered=bytes;altered.back()^=1;rejects([&]{(void)inspect_journal(altered,protocol,source,vin);});
    altered=bytes;altered.push_back(0);rejects([&]{(void)inspect_journal(altered,protocol,source,vin);});
}
void scan(){
    Temporary t;const auto path=t.file("scan.lj");
    ScanCapture scope{protocol,source,60000,vin,{}};
    const ScanExchange row{"0100","",ScanOutcome::cancelled,0,0,false};
    {
        CaptureJournal writer(path.c_str(),scope);
        auto prefix=inspect_journal(load(path),protocol,source,vin);
        assert(!prefix.terminal&&prefix.observations==0&&prefix.capture.empty());
        rejects([&]{CaptureJournal second(path.c_str(),scope);});
        writer.append(row);
        prefix=inspect_journal(load(path),protocol,source,vin);
        assert(prefix.observations==1&&!prefix.terminal);
        writer.finish();
        rejects([&]{writer.finish();});
    }
    scope.trace.push_back(row);
    check_complete(load(path),encode_scan_capture(scope),JournalKind::scan,1,44);
}
void freeze(){
    Temporary t;
    for(bool strict:{false,true}){
        const auto path=t.file(strict?"freeze-v2.lj":"freeze-v1.lj");
        FreezeCapture scope{protocol,source,{vin,{0},{12},60000,strict},{}};
        const FreezeExchange row{"0100","",FreezeOutcome::cancelled,0,false};
        {CaptureJournal writer(path.c_str(),scope);writer.append(row);writer.finish();}
        scope.trace.push_back(row);
        const auto capture=encode_freeze_capture(scope);
        check_complete(load(path),capture,JournalKind::freeze,1,116);
        assert(decode_freeze_capture(capture).plan.strict_frozen_widths==strict);
        const auto proof=verify_journal_capture(load(path),capture,protocol,source,vin);
        assert(proof.at("capture_kind").string()==(strict?"LFR/2":"LFR/1"));
        auto alternate=scope;alternate.plan.strict_frozen_widths=!strict;
        assert(!verify_journal_capture(load(path),encode_freeze_capture(alternate),
            protocol,source,vin).at("consistent").boolean());
    }
}
void live(){
    Temporary t;const auto path=t.file("live.lj");
    LivePlan plan{};plan.vin=vin;plan.pids={12};
    LiveCapture scope{protocol,source,plan,{}};
    const LiveExchange row{{"0100","",FreezeOutcome::cancelled,0,false},LivePhase::initial,0,0,0};
    {CaptureJournal writer(path.c_str(),scope);writer.append(row);writer.finish();}
    scope.trace.push_back(row);
    check_complete(load(path),encode_live_capture(scope),JournalKind::live,1,84);
    const auto original=load(path);
    const auto projection=project_live_journal(original,protocol,source,vin);
    assert(!projection.completed&&projection.report.at("journal_terminal_verified").boolean());
    assert(!projection.report.at("identity_rechecked").boolean());
    assert(projection.report.at("journal_sha256").string()==projection.journal_sha256);
    assert(projection.report.at("capture_sha256").string()==projection.capture_sha256);
    assert(projection.csv.starts_with("cycle,pid_hex"));
    const auto csv_proof=verify_live_journal_csv(projection,projection.csv);
    assert(csv_proof.at("consistent").boolean()&&!csv_proof.at("execution_completed").boolean());
    assert(csv_proof.at("journal_sha256").string()==projection.journal_sha256);
    assert(csv_proof.at("capture_sha256").string()==projection.capture_sha256);
    assert(csv_proof.at("csv_sha256").string().size()==64);
    assert(!csv_proof.at("authenticated").boolean()&&!csv_proof.at("physical_vehicle_verified").boolean());
    const auto altered_csv=verify_live_journal_csv(projection,projection.csv+"\n");
    assert(!altered_csv.at("consistent").boolean());
    assert(altered_csv.at("csv_sha256").string()!=csv_proof.at("csv_sha256").string());
    assert(!verify_live_journal_csv(projection,"").at("consistent").boolean());
    auto invalid_projection=projection;invalid_projection.csv.clear();
    rejects([&]{(void)verify_live_journal_csv(invalid_projection,projection.csv);});
    assert(verify_live_journal(projection,projection.report,std::string(64,'a')).at("consistent").boolean());
    auto changed=projection.report.object();
    changed["journal_sha256"]=cd::json::Value{std::string(64,'b')};
    assert(!verify_live_journal(projection,cd::json::Value{changed},std::string(64,'a')).at("consistent").boolean());
    rejects([&]{(void)project_live_journal(original,protocol,0x11,vin);});
    const auto interrupted=t.file("interrupted.lj");scope.trace.clear();
    {CaptureJournal writer(interrupted.c_str(),scope);writer.append(row);}
    const auto e=inspect_journal(load(interrupted),protocol,source,vin);
    assert(!e.terminal&&e.observations==1&&e.torn_bytes==0);
    rejects([&]{(void)project_live_journal(load(interrupted),protocol,source,vin);});
    rejects([&]{(void)verify_raw_live_journal_csv(projection,projection.csv,std::string(64,'a'));});
    scope.plan.raw_only=true;
    const auto raw_path=t.file("raw.lj");
    {CaptureJournal writer(raw_path.c_str(),scope);writer.append(row);writer.finish();}
    const auto raw=project_live_journal(load(raw_path),protocol,source,vin);
    assert(raw.raw_only&&raw.samples==0&&!raw.completed);
    assert(raw.raw_csv=="cycle,pid_hex,started_elapsed_ms,elapsed_ms,duration_ms,status,value,unit,request_hex,response_hex,detail\r\n");
    const auto proof=verify_raw_live_journal_csv(raw,raw.raw_csv,std::string(64,'a'));
    assert(proof.at("consistent").boolean()&&!proof.at("execution_completed").boolean());
    assert(proof.at("journal_sha256").string()==raw.journal_sha256&&proof.at("capture_sha256").string()==raw.capture_sha256);
    assert(!proof.at("physical_vehicle_verified").boolean());
    assert(!verify_raw_live_journal_csv(raw,raw.raw_csv+"\n",std::string(64,'b')).at("consistent").boolean());
    rejects([&]{(void)verify_raw_live_journal_csv(raw,raw.raw_csv,raw.journal_sha256);});
}
}
int main(){scan();freeze();live();}
