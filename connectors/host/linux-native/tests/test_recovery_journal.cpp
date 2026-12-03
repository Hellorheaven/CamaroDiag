#include "recovery_bundle.hpp"
#include "native_evidence_io.hpp"
#include <algorithm>
#include <array>
#include <cstdlib>
#include <cassert>
#include <cerrno>
#include <fcntl.h>
#include <fstream>
#include <initializer_list>
#include <iterator>
#include <spawn.h>
#include <sys/wait.h>
#include <stdexcept>
#include <vector>
extern char** environ;
using namespace cd::recovery;
namespace {
using Bytes=std::vector<std::uint8_t>;
std::span<const std::uint8_t> bytes(std::string_view s){
    return {reinterpret_cast<const std::uint8_t*>(s.data()),s.size()};
}
const AndroidIdentity target{"E39","ECM","OS-A","1G1FA1RXXR0123456"};
const std::string original="original";
const auto digest=sha256(bytes(original));
const auto changed=sha256(bytes("changed!"));
template<class F> void rejects(F operation){
    bool denied=false;try{operation();}catch(const std::invalid_argument&){denied=true;}assert(denied);
}
std::string android(std::initializer_list<std::string_view> stages,
    std::string_view controller64="RUNN",std::uint64_t address=4096){
    std::string out="CAMARODIAG-ECU-JOURNAL-V1\tRTM5\t"+std::string(controller64)+"\tT1MtQQ\t"+target.vin;
    auto tail=sha256(bytes(out));out+='\n';
    unsigned count=0;
    for(const auto stage:stages){
        const auto row=std::to_string(++count)+"\t123\t"+std::string(stage)+"\tCALIBRATION\t"+
            std::to_string(address)+"\t"+digest+"\t"+changed;
        tail=sha256(bytes(tail+"\t"+row));out+=row+"\t"+tail+"\n";
    }
    return out;
}
void number(Bytes& out,std::uint64_t value,unsigned width){
    for(unsigned i=width;i>0;--i)out.push_back(static_cast<std::uint8_t>(value>>(8*(i-1))));
}
void utf(Bytes& out,std::string_view modified){
    number(out,modified.size(),2);out.insert(out.end(),modified.begin(),modified.end());
}
Bytes envelope(std::string_view controller="ECM"){
    Bytes data;
    for(const auto s:{std::string_view("CAMARODIAG-PHYSICAL-BLOCK-V1"),std::string_view(target.family),
        controller,std::string_view(target.firmware),std::string_view(target.vin),std::string_view("CALIBRATION")})utf(data,s);
    number(data,4096,8);number(data,original.size(),8);utf(data,digest);number(data,original.size(),4);
    data.insert(data.end(),original.begin(),original.end());return data;
}
std::string windows_row(std::string_view phase,std::string_view detail,std::uint64_t address=4096){
    using V=cd::json::Value;
    return cd::json::serialize(V{V::Object{{"Schema",V{cd::json::Integer{"3"}}},
        {"UtcTimestamp",V{std::string("2026-11-27T12:00:00+00:00")}},{"Phase",V{std::string(phase)}},
        {"Address",V{cd::json::Integer{std::to_string(address)}}},{"Detail",V{std::string(detail)}}}})+"\n";
}
std::string windows(){
    return windows_row("Prepared",digest)+windows_row("OriginalCrcVerified","1234ABCD")+
        windows_row("OriginalBytesVerified",digest);
}
std::string windows_envelope_bytes(){
    return "{\"Schema\":1,\"Region\":\"E39_MAIN_FLASH\",\"Address\":4096,\"Length\":8,\"OriginalSha256\":\""+
        digest+"\"}\n"+original;
}
void android_cases(){
    const auto empty=android_journal(android({}),target);
    assert(empty.originals.empty()&&empty.audit.at("records").unsigned_integer()==0);
    const auto initial=android_journal(android({"BASELINE_CHECKED"}),target);
    assert(initial.originals.size()==1&&initial.audit.at("recovery_disposition").string()=="NO_ERASE_RECORDED");
    const auto pending=android_journal(android({"BASELINE_CHECKED","BEFORE_ERASE"}),target);
    assert(pending.audit.at("uncertain_address").unsigned_integer()==4096);
    assert(pending.audit.at("uncertain_region").string()=="CALIBRATION");
    const auto completed=android_journal(android({"BASELINE_CHECKED","BEFORE_ERASE","VERIFIED_AFTER_WRITE",
        "FINAL_READBACK_VERIFIED","TRANSACTION_COMPLETED"}),target);
    assert(completed.audit.at("completion_recorded").boolean());
    assert(completed.audit.at("final_readback_sectors").unsigned_integer()==1);
    rejects([&]{android_journal(android({"BEFORE_ERASE"}),target);});
    rejects([&]{android_journal(android({"BASELINE_CHECKED","TRANSACTION_COMPLETED"}),target);});
    rejects([&]{android_journal(android({"BASELINE_CHECKED","BASELINE_CHECKED"}),target);});
    rejects([&]{android_journal(android({"BASELINE_CHECKED","BEFORE_ERASE","VERIFIED_AFTER_WRITE",
        "FINAL_READBACK_VERIFIED","TRANSACTION_COMPLETED","BEFORE_ERASE"}),target);});
    auto bad=android({"BASELINE_CHECKED"});bad.pop_back();
    rejects([&]{android_journal(bad,target);});
    bad=android({"BASELINE_CHECKED"});bad[bad.find("CALIBRATION")]='X';
    rejects([&]{android_journal(bad,target);});
    auto other=target;other.controller="OTHER";
    rejects([&]{android_journal(android({"BASELINE_CHECKED"}),other);});
    auto data=envelope();
    const auto parsed=android_envelope("CALIBRATION-1000-8.ecu-block",data,target,initial.originals);
    assert(parsed.key.address==4096&&parsed.payload.size()==8&&parsed.original_sha256==digest);
    rejects([&]{android_envelope("CALIBRATION-1000-9.ecu-block",data,target,initial.originals);});
    data.push_back(1);
    rejects([&]{android_envelope("CALIBRATION-1000-8.ecu-block",data,target,initial.originals);});
    data=envelope();data.back()^=1;
    rejects([&]{android_envelope("CALIBRATION-1000-8.ecu-block",data,target,initial.originals);});
    data=envelope();data.resize(data.size()-1);
    rejects([&]{android_envelope("CALIBRATION-1000-8.ecu-block",data,target,initial.originals);});
    // Java modified UTF-8 represents the car emoji as a surrogate pair.
    auto unicode=target;unicode.controller="ECM-\xC3\xA9-\xF0\x9F\x9A\x97";
    data=envelope("ECM-\xC3\xA9-\xED\xA0\xBD\xED\xBA\x97");
    assert(android_envelope("CALIBRATION-1000-8.ecu-block",data,unicode,initial.originals).payload.size()==8);
    data=envelope("ECM-\xC3\xA9-\xED\xA0\xBD");
    rejects([&]{android_envelope("CALIBRATION-1000-8.ecu-block",data,unicode,initial.originals);});
}
void windows_cases(){
    auto raw=windows();
    const auto initial=windows_journal(raw);
    assert(initial.audit.at("sequence_valid").boolean()&&initial.originals.size()==1);
    assert(initial.audit.at("recovery_disposition").string()=="INTERRUPTED");
    rejects([&]{windows_journal(windows_row("Prepared",digest));});
    rejects([&]{windows_journal(raw+windows_row("EraseStarted",""));});
    rejects([&]{windows_journal(raw+windows_row("Completed","",0));});
    const auto active=raw+windows_row("TestWriteAccepted","ok")+windows_row("EraseStarted","");
    const auto pending=windows_journal(active);
    assert(pending.audit.at("uncertain_address").unsigned_integer()==4096);
    const auto recovery=windows_journal(active+windows_row("RecoveryRequired","fault",0));
    assert(!recovery.audit.at("sequence_valid").boolean());
    assert(recovery.audit.at("uncertain_address").unsigned_integer()==0);
    rejects([&]{windows_journal(active+windows_row("RecoveryRequired","fault")+windows_row("WriteStarted",""));});
    const auto complete=active+windows_row("EraseAcknowledged","")+windows_row("WriteStarted","")+
        windows_row("WrittenCrcVerified","ABCD1234")+windows_row("WrittenBytesVerified","x")+
        windows_row("FinalBytesVerified","x")+windows_row("Completed","",0);
    assert(windows_journal(complete).audit.at("completion_recorded").boolean());
    rejects([&]{windows_journal(complete+windows_row("RecoveryRequired",""));});
    auto duplicate=raw;duplicate.insert(1,"\"Schema\":3,");
    rejects([&]{windows_journal(duplicate);});
    auto data=windows_envelope_bytes();
    assert(windows_envelope("00001000-8.ecu-block",bytes(data),initial.originals).payload.size()==8);
    rejects([&]{windows_envelope("00001001-8.ecu-block",bytes(data),initial.originals);});
    data.back()^=1;
    rejects([&]{windows_envelope("00001000-8.ecu-block",bytes(data),initial.originals);});
    data=windows_envelope_bytes();data.push_back('x');
    rejects([&]{windows_envelope("00001000-8.ecu-block",bytes(data),initial.originals);});
}
void fingerprints(){
    const auto zero=std::string(64,'0');
    // SHA-256 of exactly 32 zero bytes, no filenames.
    assert(snapshot_digest(zero,{})=="66687AADF862BD776C8FC18B8E9F8E20089714856EE233B3902A591D0D5F2925");
    assert(normalize_digest(std::string(64,'A'))==std::string(64,'a'));
    const auto a=snapshot_digest(zero,{{"b",digest},{"a",changed}});
    const auto b=snapshot_digest(zero,{{"a",changed},{"b",digest}});
    assert(a==b&&a.size()==64);
    assert(a!=snapshot_digest(zero,{{"a",digest},{"b",changed}}));
    rejects([&]{snapshot_digest(zero,{{"../a",digest}});});
    rejects([&]{snapshot_digest("x",{});});
}

struct Temp {
    std::filesystem::path root;
    Temp(){
        char name[]="/tmp/cd-recovery-XXXXXX";
        const auto* p=mkdtemp(name);assert(p);root=p;
    }
    ~Temp(){std::error_code e;std::filesystem::remove_all(root,e);}
};
void save(const std::filesystem::path& path,std::span<const std::uint8_t> data){
    assert(cd::evidenceio::create_new(path.c_str(),data));
}
void save(const std::filesystem::path& path,std::string_view text){save(path,bytes(text));}
void safe_report(const cd::json::Value& v){
    for(auto key:{"physical_vehicle_verified","physical_restore_qualified","restore_authorized","authenticated"})
        assert(!v.at(key).boolean());
}
void bundle_cases(){
    using namespace std::filesystem;
    Temp tmp;
    const auto journal=tmp.root/"journal.tsv";
    const path blocks=journal.string()+".blocks";
    create_directory(blocks);
    save(journal,android({"BASELINE_CHECKED","BEFORE_ERASE"}));
    const auto file=blocks/"CALIBRATION-1000-8.ecu-block";
    save(file,envelope());
    Options options;options.platform="android";options.android=target;options.expected_vin=target.vin;
    const auto report=inspect_bundle(journal,options);
    assert(report.at("verified").boolean());safe_report(report);
    auto stopping=options;unsigned active_calls=0;
    stopping.current=[&]{return ++active_calls!=16;};
    const auto cancelled=inspect_bundle(journal,stopping);
    assert(!cancelled.at("verified").boolean()&&cancelled.at("problem").string()=="CANCELLED");
    assert(active_calls==16);safe_report(cancelled);
    assert(inspect_bundle(journal,options).at("verified").boolean());

    assert(report.at("verified_bytes").unsigned_integer()==8);
    assert(report.at("journal_audit").at("uncertain_address").unsigned_integer()==4096);
    const auto digest_value=report.at("snapshot_sha256").string();
    options.expected_snapshot=digest_value;
    assert(inspect_bundle(journal,options).at("snapshot_matches").boolean());
    options.expected_snapshot=std::string(64,'F');
    const auto mismatch=inspect_bundle(journal,options);
    assert(!mismatch.at("verified").boolean()&&!mismatch.at("snapshot_matches").boolean());safe_report(mismatch);
    options.expected_snapshot.reset();
    save(blocks/"extra","unexpected");
    assert(!inspect_bundle(journal,options).at("verified").boolean());
    remove(blocks/"extra");
    const std::array<path,1> journals{journal};
    validate_output(tmp.root/"assessment.json",journals);
    rejects([&]{validate_output(journal,journals);});
    rejects([&]{validate_output(blocks/"report.json",journals);});
    create_directory_symlink(blocks,tmp.root/"alias");
    rejects([&]{validate_output(tmp.root/"alias"/"report.json",journals);});
    remove(file);create_symlink(journal,file);
    assert(!inspect_bundle(journal,options).at("verified").boolean());
    remove(file);save(file,envelope());
    assert(inspect_bundle(journal,options).at("verified").boolean());
    // Windows target metadata and independent original full-image check.
    const auto wjournal=tmp.root/"journal.jsonl";
    const path wblocks=wjournal.string()+".blocks";
    create_directory(wblocks);save(wjournal,windows());
    const auto wfile=wblocks/"00001000-8.ecu-block";
    save(wfile,windows_envelope_bytes());
    Bytes image(e39_image_bytes);
    std::copy(original.begin(),original.end(),image.begin()+4096);
    const auto bin=tmp.root/"original.bin";save(bin,image);
    const auto meta=wjournal.string()+".meta.json";
    const auto hash=sha256(image);
    const std::string metadata="{\"Schema\":1,\"Utc\":\"2026-11-27T12:00:00+00:00\",\"Family\":\"E39\","
        "\"ExpectedVin\":\""+target.vin+"\",\"ExpectedOsId\":123,\"RegistryView\":\"Registry64\","
        "\"OriginalSha256\":\""+hash+"\",\"TargetSha256\":\""+digest+"\",\"ProfileSha256\":\""+digest+
        "\",\"DriverSha256\":\""+digest+"\",\"KernelSha256\":\""+digest+"\"}";
    save(meta,metadata);
    Options w;w.platform="windows";w.expected_vin=target.vin;w.expected_osid=123;w.original_bin=bin;
    const auto verified=inspect_bundle(wjournal,w);
    assert(verified.at("verified").boolean()&&verified.at("original_bin").at("verified").boolean());
    assert(verified.at("identity").at("declared_identity_matches").boolean());safe_report(verified);
    w.expected_osid=124;
    assert(!inspect_bundle(wjournal,w).at("verified").boolean());
    w.expected_osid=123;
    remove(bin);image[4096]^=1;save(bin,image);
    const auto corrupted=inspect_bundle(wjournal,w);
    assert(!corrupted.at("verified").boolean()&&!corrupted.at("original_bin").at("verified").boolean());
    w.original_bin.reset();remove(wfile);create_hard_link(wjournal,wfile);
    assert(!inspect_bundle(wjournal,w).at("verified").boolean());
}

using V=cd::json::Value;
using Object=V::Object;
using Array=V::Array;
V s(std::string_view value){return V{std::string(value)};}
V b(bool value){return V{value};}
V n(std::uint64_t value){return V{cd::json::Integer{std::to_string(value)}};}
V android_export(const V& fresh){
    const auto& audit=fresh.at("journal_audit");
    Object projected;
    for(const auto& [dest,src]:std::initializer_list<std::pair<const char*,const char*>>{
        {"valid","sequence_valid"},{"records","records"},{"lastStage","last_stage"},{"baselineSectors","baseline_sectors"},
        {"verifiedSectors","verified_sectors"},{"finalReadbackSectors","final_readback_sectors"},
        {"completionRecorded","completion_recorded"},{"recoveryDisposition","recovery_disposition"}})
        projected.emplace(dest,audit.at(src));
    Array rows;
    for(const auto& row:fresh.at("sectors").array())
        rows.push_back(V{Object{{"region",row.at("region")},{"address",row.at("address")},{"length",row.at("length")},
            {"sha256",row.at("original_sha256")},{"envelopeSha256",row.at("envelope_sha256")}}});
    return V{Object{{"schema",s("camarodiag-ecu-recovery-inspection-v1")},{"identity",fresh.at("identity")},{"verified",b(true)},
        {"expectedSectors",fresh.at("expected_sectors")},{"verifiedBytes",fresh.at("verified_bytes")},
        {"snapshotSha256",fresh.at("snapshot_sha256")},{"snapshotAlgorithm",fresh.at("snapshot_algorithm")},
        {"journalSha256",fresh.at("journal_sha256")},{"journalAudit",V{std::move(projected)}},
        {"uncertainAddress",audit.at("uncertain_address")},{"uncertainRegion",audit.at("uncertain_region")},
        {"journalDisposition",audit.at("recovery_disposition")},{"sourceRevalidatedBeforePublication",b(true)},
        {"sectors",V{std::move(rows)}},{"physicalVehicleVerified",b(false)},{"restoreAuthorized",b(false)},{"authenticated",b(false)}}};
}
// Exercise the installed command path without a shell or any device.
using Path=std::filesystem::path;
std::string load(const Path& path){
    std::ifstream input(path,std::ios::binary);
    assert(input.is_open());
    return {std::istreambuf_iterator<char>(input),{}};
}
struct Cli {
    Path binary;
    Path root;
    std::string run(std::vector<std::string> args,int expected=0)const{
        args.insert(args.begin(),binary.string());
        std::vector<char*> argv;
        for(auto& arg:args)argv.push_back(arg.data());
        argv.push_back(nullptr);
        const auto out=root/"cli.stdout",err=root/"cli.stderr";
        posix_spawn_file_actions_t actions;
        assert(posix_spawn_file_actions_init(&actions)==0);
        assert(posix_spawn_file_actions_addopen(&actions,1,out.c_str(),O_WRONLY|O_CREAT|O_TRUNC,0600)==0);
        assert(posix_spawn_file_actions_addopen(&actions,2,err.c_str(),O_WRONLY|O_CREAT|O_TRUNC,0600)==0);
        pid_t pid;
        const int started=posix_spawn(&pid,binary.c_str(),&actions,nullptr,argv.data(),environ);
        posix_spawn_file_actions_destroy(&actions);
        assert(started==0);
        int status;
        pid_t waited;
        do{waited=waitpid(pid,&status,0);}while(waited<0&&errno==EINTR);
        assert(waited==pid&&WIFEXITED(status)&&WEXITSTATUS(status)==expected);
        return load(out);
    }
    V publish(std::vector<std::string> args,const Path& output,int expected=0)const{
        args.insert(args.end(),{"--output",output.string()});
        const auto written=run(args,expected);
        assert(written==load(output));
        const auto report=cd::json::parse(written);
        safe_report(report);
        assert(run(args,2).empty());
        assert(load(output)==written);
        return report;
    }
    void reject_output(std::vector<std::string> args,const Path& output)const{
        args.insert(args.end(),{"--output",output.string()});
        assert(run(args,2).empty());
    }
};
void history_cases(const Path& binary){
    using namespace std::filesystem;
    Temp tmp;
    auto fixture=[&](std::string_view name,std::string_view raw){
        const auto journal=tmp.root/std::string(name);save(journal,raw);
        const path blocks=journal.string()+".blocks";create_directory(blocks);
        save(blocks/"CALIBRATION-1000-8.ecu-block",envelope());return journal;
    };
    const auto first=fixture("first.tsv",android({"BASELINE_CHECKED"}));
    const auto second=fixture("second.tsv",android({"BASELINE_CHECKED","BEFORE_ERASE"}));
    const auto final=fixture("final.tsv",android({"BASELINE_CHECKED","BEFORE_ERASE","VERIFIED_AFTER_WRITE",
        "FINAL_READBACK_VERIFIED","TRANSACTION_COMPLETED"}));
    Options options;options.platform="android";options.android=target;options.expected_vin=target.vin;
    const std::array<path,3> ordered{first,second,final};
    std::vector<HistoryDetail> details;
    auto result=inspect_history(ordered,options,&details);
    assert(result.at("verified").boolean()&&result.at("ordered_prefix_verified").boolean());safe_report(result);
    auto stopping=options;unsigned active_calls=0;
    stopping.current=[&]{return ++active_calls!=25;};
    std::vector<HistoryDetail> incomplete_details;
    const auto cancelled=inspect_history(ordered,stopping,&incomplete_details);
    assert(!cancelled.at("verified").boolean()&&!cancelled.at("ordered_prefix_verified").boolean());
    assert(cancelled.at("problem").string()=="CANCELLED"&&incomplete_details.empty());
    safe_report(cancelled);

    assert(details.size()==3&&result.at("transitions").array().size()==2);
    assert(result.at("latest_recorded_disposition").string()=="TRANSACTION_COMPLETION_RECORDED");
    assert(!result.at("current_ecu_state_verified").boolean());
    const std::array<path,2> reverse{second,first};
    assert(!inspect_history(reverse,options).at("verified").boolean());
    const auto duplicate=fixture("duplicate.tsv",android({"BASELINE_CHECKED"}));
    const std::array<path,2> duplicates{first,duplicate};
    assert(!inspect_history(duplicates,options).at("verified").boolean());
    const std::array<path,2> same{first,first};
    rejects([&]{inspect_history(same,options);});
    const auto history_report=tmp.root/"history.json";
    save(history_report,cd::json::serialize(result));
    assert(verify_history_report(history_report,ordered,options).at("report_matches").boolean());
    auto historical=result.object();
    historical.at("schema")=s("camaradiag-offline-recovery-history-v1");
    const auto python_report=tmp.root/"historic-python.json";
    save(python_report,cd::json::serialize(V{historical}));
    const auto replay=verify_history_report(python_report,ordered,options);
    assert(replay.at("report_matches").boolean());
    assert(replay.at("source_schema").string()=="camaradiag-offline-recovery-history-v1");
    safe_report(replay);
    historical.at("restore_authorized")=b(true);
    const auto python_tampered=tmp.root/"historic-python-tampered.json";
    save(python_tampered,cd::json::serialize(V{historical}));
    rejects([&]{verify_history_report(python_tampered,ordered,options);});
    historical.at("restore_authorized")=b(false);
    historical.at("schema")=s("camaradiag-offline-recovery-history-v2");
    const auto unknown_schema=tmp.root/"unknown-python-schema.json";
    save(unknown_schema,cd::json::serialize(V{historical}));
    rejects([&]{verify_history_report(unknown_schema,ordered,options);});
    auto altered=result.object();altered["restore_authorized"]=b(true);
    const auto forged=tmp.root/"forged.json";save(forged,cd::json::serialize(V{altered}));
    rejects([&]{verify_history_report(forged,ordered,options);});
    altered=result.object();auto& rows=std::get<Array>(altered.at("transitions").data);
    std::get<Object>(rows.front().data)["added_records"]=n(99);
    const auto tampered=tmp.root/"tampered.json";save(tampered,cd::json::serialize(V{altered}));
    rejects([&]{verify_history_report(tampered,ordered,options);});
    const auto imported=tmp.root/"android-export.json";
    auto export_value=android_export(inspect_bundle(second,options));
    save(imported,cd::json::serialize(export_value));
    bool cancelled_report=false;
    try{(void)verify_recovery_report(imported,second,{},target.vin,[]{return false;});}
    catch(const std::runtime_error& e){cancelled_report=std::string_view(e.what())=="CANCELLED";}
    assert(cancelled_report);
    const auto checked=verify_recovery_report(imported,second,{},target.vin);
    assert(checked.at("report_matches").boolean());safe_report(checked);
    assert(checked.at("expected_vin_independently_supplied").boolean());
    rejects([&]{verify_recovery_report(imported,first);});
    auto bad_export=export_value.object();bad_export["restoreAuthorized"]=b(true);
    const auto bad=tmp.root/"invalid-export.json";save(bad,cd::json::serialize(V{bad_export}));
    rejects([&]{verify_recovery_report(bad,second);});
    bad_export=export_value.object();bad_export["verifiedBytes"]=n(7);
    const auto mismatch=tmp.root/"wrong-bytes.json";save(mismatch,cd::json::serialize(V{bad_export}));
    rejects([&]{verify_recovery_report(mismatch,second);});
    // Remaining historical Python verifier cases: changing a recovery
    // address or the journal digest cannot be hidden by a matching export.
    bad_export=export_value.object();bad_export["uncertainAddress"]=V{};
    const auto wrong_address=tmp.root/"wrong-address.json";
    save(wrong_address,cd::json::serialize(V{bad_export}));
    rejects([&]{verify_recovery_report(wrong_address,second);});
    bad_export=export_value.object();bad_export["journalSha256"]=s(std::string(64,'a'));
    const auto wrong_hash=tmp.root/"wrong-journal-digest.json";
    save(wrong_hash,cd::json::serialize(V{bad_export}));
    rejects([&]{verify_recovery_report(wrong_hash,second);});
    if(!binary.empty()){
        const Cli cli{binary,tmp.root};
        const path blocks=second.string()+".blocks",meta=second.string()+".meta.json";
        const auto initial_journal=load(second);
        const auto initial_sector=load(blocks/"CALIBRATION-1000-8.ecu-block");
        const auto initial_export=load(imported);
        const std::vector<std::string> identity{"--platform","android","--family",target.family,
            "--controller",target.controller,"--firmware",target.firmware,"--vin",target.vin};
        std::vector<std::string> bundle{"verify-recovery","--journal",second.string()};
        bundle.insert(bundle.end(),identity.begin(),identity.end());
        const auto inspected=cli.publish(bundle,tmp.root/"cli-bundle.json");
        assert(inspected.at("verified").boolean());
        assert(inspected.at("snapshot_sha256").string()==inspect_bundle(second,options).at("snapshot_sha256").string());
        cli.reject_output(bundle,blocks/"extra.json");
        cli.reject_output(bundle,meta);
        cli.reject_output(bundle,second);
        assert(!exists(blocks/"extra.json")&&!exists(meta));
        const std::vector<std::string> replay_cmd{"verify-recovery-report","--report",imported.string(),
            "--journal",second.string(),"--vin",target.vin};
        const auto proof=cli.publish(replay_cmd,tmp.root/"cli-assessment-proof.json");
        assert(proof.at("report_matches").boolean());
        cli.reject_output(replay_cmd,imported);
        cli.reject_output(replay_cmd,blocks/"report.json");
        assert(!exists(blocks/"report.json"));
        assert(load(second)==initial_journal&&load(imported)==initial_export);
        assert(load(blocks/"CALIBRATION-1000-8.ecu-block")==initial_sector);
    }
    save(path(second.string()+".blocks")/"extra","unexpected");
    assert(!inspect_history(ordered,options).at("verified").boolean());
    rejects([&]{verify_history_report(history_report,ordered,options);});
}

V windows_export(const V& fresh){
    const auto& id=fresh.at("identity");const auto& audit=fresh.at("journal_audit");
    const auto& disposition=audit.at("recovery_disposition").string();
    const auto state=disposition=="RECOVERY_REQUIRED"?"RecoveryRequired":disposition=="COMPLETED"?"Completed":"Interrupted";
    const bool valid=audit.at("sequence_valid").boolean();
    auto count=[&](const char* key){return valid?audit.at(key):n(0);};
    Array rows;
    for(const auto& row:fresh.at("sectors").array())
        rows.push_back(V{Object{{"address",row.at("address")},{"length",row.at("length")},
            {"originalSha256",row.at("original_sha256")},{"envelopeSha256",row.at("envelope_sha256")}}});
    return V{Object{{"schema",s("camarodiag-offline-e39-recovery-assessment-v1")},
        {"physicalVehicleVerified",b(false)},{"restoreAuthorized",b(false)},{"authenticated",b(false)},
        {"target",V{Object{{"verified",b(true)},{"family",id.at("family")},{"vin",id.at("vin")},
            {"osId",id.at("osid")},{"problem",s("")},{"metadataSnapshotSha256",id.at("metadata_sha256")},
            {"originalImageSha256",id.at("original_image_sha256")}}}},
        {"journal",V{Object{{"state",s(state)},{"sequenceValid",b(valid)},{"preparedSectors",count("baseline_sectors")},
            {"writtenSectors",count("verified_sectors")},{"finalReadbackSectors",count("final_readback_sectors")},
            {"possiblyIncompleteAddress",audit.at("uncertain_address")},{"lastPhase",audit.at("last_stage")},
            {"sha256",fresh.at("journal_sha256")}}}},
        {"backup",V{Object{{"verified",b(true)},{"expectedSectors",fresh.at("expected_sectors")},
            {"verifiedBytes",fresh.at("verified_bytes")},{"snapshotSha256",fresh.at("snapshot_sha256")},
            {"problem",s("")},{"sectors",V{std::move(rows)}},{"siliconGeometryMatches",b(false)}}}},
        {"originalBin",V{}},{"originalBinName",V{}}}};
}
void windows_report_cases(const Path& binary){
    using namespace std::filesystem;
    Temp tmp;
    const auto metadata="{\"Schema\":1,\"Utc\":\"2026-11-27T12:00:00+00:00\",\"Family\":\"E39\","
        "\"ExpectedVin\":\""+target.vin+"\",\"ExpectedOsId\":123,\"RegistryView\":\"Registry64\","
        "\"OriginalSha256\":\""+digest+"\",\"TargetSha256\":\""+digest+"\",\"ProfileSha256\":\""+digest+
        "\",\"DriverSha256\":\""+digest+"\",\"KernelSha256\":\""+digest+"\"}";
    auto fixture=[&](std::string_view name,std::string_view raw){
        const auto journal=tmp.root/std::string(name);save(journal,raw);save(journal.string()+".meta.json",metadata);
        const path blocks=journal.string()+".blocks";create_directory(blocks);
        save(blocks/"00001000-8.ecu-block",windows_envelope_bytes());return journal;
    };
    const auto raw=windows();
    const auto first=fixture("first.jsonl",raw);
    const auto active=raw+windows_row("TestWriteAccepted","ok")+windows_row("EraseStarted","");
    const auto second=fixture("second.jsonl",active+windows_row("RecoveryRequired","fault"));
    Options options;options.platform="windows";options.expected_vin=target.vin;options.expected_osid=123;
    const std::array<path,2> ordered{first,second};
    const auto fresh=inspect_bundle(second,options);
    assert(fresh.at("verified").boolean()&&!fresh.at("journal_audit").at("sequence_valid").boolean());
    auto exported=windows_export(fresh);
    const auto report=tmp.root/"assessment.json";save(report,cd::json::serialize(exported));
    assert(verify_recovery_report(report,second,{},target.vin).at("report_matches").boolean());
    auto altered=exported.object();
    std::get<Object>(altered.at("journal").data)["preparedSectors"]=n(1);
    const auto wrong=tmp.root/"wrong.json";save(wrong,cd::json::serialize(V{altered}));
    rejects([&]{verify_recovery_report(wrong,second);});
    // Translate the original-BIN Python verifier: a positive exported
    // comparison requires an independent BIN supplied by the caller, and
    // any forged sector count is rejected by the native re-inspection.
    // The original sector is eight bytes, but an independently supplied
    // E39 image must contain the complete 0x300000-byte memory region.
    // Do not weaken the verifier to accept a synthetic sector as a BIN.
    Bytes full_image(e39_image_bytes,0xff);
    std::copy(original.begin(),original.end(),full_image.begin()+4096);
    const auto image_digest=sha256(std::span<const std::uint8_t>(full_image));
    const auto image_journal=fixture("image-evidence.jsonl",raw);
    auto image_metadata=metadata;
    const auto original_field=std::string("\"OriginalSha256\":\"")+digest+"\"";
    const auto position=image_metadata.find(original_field);
    assert(position!=std::string::npos);
    image_metadata.replace(position,original_field.size(),
        std::string("\"OriginalSha256\":\"")+image_digest+"\"");
    // Fixture metadata was created exclusively by fixture(). Replace it
    // only in this private temporary test directory, never on a user backup.
    const auto image_meta_path=std::filesystem::path(image_journal.string()+".meta.json");
    assert(std::filesystem::remove(image_meta_path));
    save(image_meta_path,image_metadata);
    const auto image_path=tmp.root/"original.bin";
    save(image_path,std::span<const std::uint8_t>(full_image));
    auto with_image=options;with_image.original_bin=image_path;
    const auto fresh_image=inspect_bundle(image_journal,with_image);
    assert(fresh_image.at("verified").boolean());
    auto image_export=windows_export(fresh_image).object();
    const auto& original_proof=fresh_image.at("original_bin");
    image_export["originalBin"]=V{Object{
        {"verified",b(true)},
        {"verifiedSectors",original_proof.at("verified_sectors")},
        {"verifiedBytes",original_proof.at("verified_bytes")},
        {"snapshotSha256",fresh_image.at("snapshot_sha256")},
        {"metadataSnapshotSha256",fresh_image.at("identity").at("metadata_sha256")},
        {"originalImageSha256",original_proof.at("sha256")},
        {"failedSectorAddress",V{}}
    }};
    image_export["originalBinName"]=s(image_path.filename().string());
    const auto declared_image=tmp.root/"assessment-with-image.json";
    save(declared_image,cd::json::serialize(V{image_export}));
    rejects([&]{verify_recovery_report(declared_image,image_journal);});
    assert(verify_recovery_report(declared_image,image_journal,image_path,target.vin)
        .at("report_matches").boolean());
    auto forged_image=image_export;
    std::get<Object>(forged_image.at("originalBin").data)["verifiedSectors"]=n(2);
    const auto forged_image_path=tmp.root/"forged-original-bin.json";
    save(forged_image_path,cd::json::serialize(V{forged_image}));
    rejects([&]{verify_recovery_report(forged_image_path,image_journal,image_path);});
    const auto history=inspect_history(ordered,options);
    assert(history.at("verified").boolean()&&history.at("latest_recorded_disposition").string()=="RECOVERY_REQUIRED");
    // Build the historical native desktop export independently from the two
    // inspected snapshots; zero counters after RecoveryRequired are preserved.
    Array rows;
    for(std::size_t i=0;i<ordered.size();++i){
        auto bundle=inspect_bundle(ordered[i],options);
        const auto audit=windows_export(bundle);
        rows.push_back(V{Object{{"ordinal",n(i+1)},{"journalName",s(ordered[i].filename().string())},
            {"journalBytes",n(file_size(ordered[i]))},{"records",bundle.at("journal_audit").at("records")},
            {"journal",audit.at("journal")},{"target",audit.at("target")},{"backup",audit.at("backup")}}});
    }
    const auto& transition=history.at("transitions").array().front();
    Object native{{"schema",s("camarodiag-windows-recovery-history-v1")},{"verified",b(true)},
        {"orderedPrefixVerified",b(true)},{"inspectedAtUtc",s("2026-11-27T12:00:00Z")},{"snapshots",V{std::move(rows)}},
        {"transitions",V{Array{V{Object{{"fromOrdinal",n(1)},{"toOrdinal",n(2)},
            {"addedBytes",transition.at("added_bytes")},{"addedRecords",transition.at("added_records")},
            {"originalEnvelopesUnchanged",b(true)},{"previousState",s("Interrupted")},{"recordedState",s("RecoveryRequired")}}}}}},
        {"latestRecordedState",s("RecoveryRequired")},{"latestRecordedUncertainAddress",n(4096)},
        {"problemCode",V{}},{"failedOrdinal",V{}},{"authenticated",b(false)},{"physicalVehicleVerified",b(false)},
        {"currentEcuStateVerified",b(false)},{"physicalRestoreQualified",b(false)},{"restoreAuthorized",b(false)}};
    const auto native_report=tmp.root/"native-history.json";save(native_report,cd::json::serialize(V{native}));
    assert(verify_history_report(native_report,ordered,options).at("report_matches").boolean());
    if(!binary.empty()){
        const Cli cli{binary,tmp.root};
        const auto initial_history=load(native_report);
        const auto initial_report=load(report);
        const std::array<std::string,2> originals{load(first),load(second)};
        const std::array<Path,2> blocks{first.string()+".blocks",second.string()+".blocks"};
        const std::array<std::string,2> initial_sectors{
            load(blocks[0]/"00001000-8.ecu-block"),load(blocks[1]/"00001000-8.ecu-block")};
        const std::vector<std::string> compare{"verify-recovery-history","--platform","windows","--vin",target.vin,
            "--osid","0x7B","--journal",first.string(),"--journal",second.string()};
        const auto cli_history=tmp.root/"cli-history.json";
        const auto inspected=cli.publish(compare,cli_history);
        assert(inspected.at("ordered_prefix_verified").boolean());
        assert(inspected.at("schema").string()=="camarodiag-offline-recovery-history-v1");
        for(const auto& journal:ordered)cli.reject_output(compare,journal);
        for(const auto& inventory:blocks){
            cli.reject_output(compare,inventory/"extra.json");
            assert(!exists(inventory/"extra.json"));
        }

        auto reverse=compare;
        std::swap(*(reverse.end()-3),reverse.back());
        const auto negative=cli.publish(reverse,tmp.root/"cli-rollback.json",2);
        assert(!negative.at("verified").boolean());

        auto replay=compare;
        replay.front()="verify-recovery-history-report";
        replay.insert(replay.end(),{"--report",native_report.string()});
        const auto native_proof=cli.publish(replay,tmp.root/"cli-native-proof.json");
        assert(native_proof.at("report_matches").boolean());
        cli.reject_output(replay,native_report);
        replay.back()=cli_history.string();
        const auto history_proof=cli.publish(replay,tmp.root/"cli-history-proof.json");
        assert(history_proof.at("report_matches").boolean());
        auto old_history=inspected.object();
        old_history.at("schema")=s("camarodiag-offline-recovery-history-v1");
        const auto old_report=tmp.root/"cli-old-history.json";
        save(old_report,cd::json::serialize(V{old_history}));
        replay.back()=old_report.string();
        const auto old_proof=cli.publish(replay,tmp.root/"cli-old-proof.json");
        assert(old_proof.at("report_matches").boolean());
        assert(old_proof.at("source_schema").string()=="camarodiag-offline-recovery-history-v1");

        const std::vector<std::string> assessment{"verify-recovery-report","--report",report.string(),
            "--journal",second.string()};
        const auto assessment_proof=cli.publish(assessment,tmp.root/"cli-windows-proof.json");
        assert(assessment_proof.at("report_matches").boolean());
        assert(!assessment_proof.at("expected_vin_independently_supplied").boolean());
        const auto bin=tmp.root/"original.bin";
        save(bin,original);
        auto compare_image=assessment;
        compare_image.insert(compare_image.end(),{"--original-bin",bin.string()});
        for(const auto& dest:{bin,report,second,blocks[1]/"extra.json"})cli.reject_output(compare_image,dest);
        assert(!exists(blocks[1]/"extra.json")&&load(bin)==original);
        assert(load(report)==initial_report&&load(native_report)==initial_history);
        for(std::size_t i=0;i<ordered.size();++i){
            assert(load(ordered[i])==originals[i]);
            assert(load(ordered[i].string()+".meta.json")==metadata);
            assert(load(blocks[i]/"00001000-8.ecu-block")==initial_sectors[i]);
        }
    }
    native["latestRecordedUncertainAddress"]=n(4097);
    const auto forged=tmp.root/"native-forged.json";save(forged,cd::json::serialize(V{native}));
    rejects([&]{verify_history_report(forged,ordered,options);});
}
}
int main(int argc,char** argv){
    assert(argc<=2);
    const Path binary=argc==2?std::filesystem::absolute(argv[1]):Path{};
    android_cases();windows_cases();fingerprints();bundle_cases();history_cases(binary);windows_report_cases(binary);
}
