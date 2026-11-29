#include "j1979_legacy_live_journal.hpp"
#include "j1979_native_report_detail.hpp"
#include <openssl/evp.h>
#include <array>
#include <algorithm>

namespace cd::legacy {
namespace {
using cd::network::history::detail::require;
using json::Value;
Value str(std::string_view s){return Value{std::string(s)};}
Value flag(bool b){return Value{b};}
bool digest_ok(std::string_view s){
    return s.size()==64&&std::all_of(s.begin(),s.end(),[](char c){
        return (c>='0'&&c<='9')||(c>='a'&&c<='f');
    });
}
std::string digest(Bytes b){
    std::array<unsigned char,32> hash{};unsigned length{};
    require(EVP_Digest(b.data(),b.size(),hash.data(),&length,EVP_sha256(),nullptr)==1&&length==hash.size(),
        "Legacy live SHA-256 unavailable");
    constexpr char digits[]="0123456789abcdef";
    std::string result;
    for(auto x:hash){result+=digits[x>>4];result+=digits[x&15];}
    return result;
}
}
json::Value verify_journal_capture(Bytes journal,Bytes candidate,Protocol protocol,unsigned source,std::string_view vin){
    const auto evidence=inspect_journal(journal,protocol,source,vin);
    require(evidence.terminal&&!evidence.torn_bytes&&!evidence.capture.empty(),"Sealed original legacy journal required");
    require(!candidate.empty()&&candidate.size()<=journal_max_bytes,"Bounded legacy candidate capture required");
    const auto journal_hash=digest(journal),recovered_hash=digest(evidence.capture),candidate_hash=digest(candidate);
    require(journal_hash!=candidate_hash,"Journal and candidate must be distinct evidence");
    bool execution_completed=false,identity_rechecked=false;
    std::string_view kind;
    switch(evidence.kind){
    case JournalKind::scan:{
        kind="LSR/1";
        const auto r=inspect_scan_capture(evidence.capture,protocol,source,vin);
        execution_completed=r.completed;identity_rechecked=r.identity_rechecked;
        break;
    }
    case JournalKind::freeze:{
        kind="LFR/1";
        const auto r=inspect_freeze_capture(evidence.capture,protocol,source,vin);
        execution_completed=r.completed;identity_rechecked=r.identity_rechecked;
        break;
    }
    case JournalKind::live:{
        kind="LLR/1";
        const auto r=inspect_live_capture(evidence.capture,protocol,source,vin);
        execution_completed=r.completed;identity_rechecked=r.identity_rechecked;
        break;
    }
    }
    const bool equal=std::ranges::equal(candidate,evidence.capture);
    return Value{Value::Object{
        {"schema",str("camarodiag-j1979-legacy-journal-capture-verification-v1")},
        {"capture_kind",str(kind)},{"consistent",flag(equal)},
        {"journal_sha256",str(journal_hash)},{"recovered_capture_sha256",str(recovered_hash)},
        {"candidate_capture_sha256",str(candidate_hash)},
        {"observations",Value{json::Integer{std::to_string(evidence.observations)}}},
        {"journal_terminal_verified",flag(true)},{"candidate_capture_verified",flag(equal)},
        {"execution_completed",flag(equal&&execution_completed&&identity_rechecked)},
        {"identity_rechecked",flag(equal&&identity_rechecked)},
        {"scope_independently_supplied",flag(true)},
        {"physical_vehicle_verified",flag(false)},{"authenticated",flag(false)},{"permits_programming",flag(false)}
    }};
}
json::Value verify_journal_report(Bytes journal,Bytes candidate,std::string_view report,
    Protocol protocol,unsigned source,std::string_view vin){
    require(!report.empty()&&report.size()<=64u*1024u*1024u,"Bounded legacy report required");
    auto proof=verify_journal_capture(journal,candidate,protocol,source,vin).object();
    const auto report_hash=digest(Bytes(reinterpret_cast<const std::uint8_t*>(report.data()),report.size()));
    require(report_hash!=proof.at("journal_sha256").string()&&report_hash!=proof.at("candidate_capture_sha256").string(),
        "Report must be separate from original binary evidence");
    const bool capture_matches=proof.at("consistent").boolean();
    std::string expected;
    std::optional<bool> stable_frames;
    if(capture_matches){
        const auto kind=proof.at("capture_kind").string();
        if(kind=="LSR/1")expected=scan_report(inspect_scan_capture(candidate,protocol,source,vin));
        else if(kind=="LFR/1"){
            const auto result=inspect_freeze_capture(candidate,protocol,source,vin);
            stable_frames=result.all_frames_stable;
            expected=freeze_report(result);
        }else if(kind=="LLR/1")expected=live_report(inspect_live_capture(candidate,protocol,source,vin));
        else throw std::invalid_argument("Unexpected legacy capture kind");
        require(!expected.empty()&&expected.size()<=64u*1024u*1024u,"Native report reconstruction exceeds bound");
    }
    const bool report_matches=capture_matches&&report==expected;
    const bool completed=report_matches&&proof.at("execution_completed").boolean();
    const bool identity=report_matches&&proof.at("identity_rechecked").boolean();
    proof["schema"]=str("camarodiag-j1979-legacy-journal-report-verification-v1");
    proof["consistent"]=flag(report_matches);
    proof["report_verified"]=flag(report_matches);
    proof["report_sha256"]=str(report_hash);
    proof["execution_completed"]=flag(completed);
    proof["identity_rechecked"]=flag(identity);
    proof["all_frames_stable"]=report_matches&&stable_frames?flag(*stable_frames):Value{};
    return Value{std::move(proof)};
}
LiveJournalProjection project_live_journal(Bytes bytes,Protocol protocol,unsigned source,std::string_view vin){
    const auto evidence=inspect_journal(bytes,protocol,source,vin);
    require(evidence.kind==JournalKind::live&&evidence.terminal&&!evidence.torn_bytes&&!evidence.capture.empty(),
        "Sealed original legacy live journal required");
    const auto replay=inspect_live_capture(evidence.capture,protocol,source,vin);
    auto report=json::parse_report(live_report(replay),64u*1024u*1024u).object();
    LiveJournalProjection out{};
    out.journal_sha256=digest(bytes);out.capture_sha256=digest(evidence.capture);
    out.completed=replay.completed&&replay.identity_rechecked;
    report.emplace("journal_sha256",str(out.journal_sha256));
    report.emplace("capture_sha256",str(out.capture_sha256));
    report.emplace("original_capture_replayed",flag(true));
    report.emplace("transport_recipe_replayed",flag(true));
    report.emplace("journal_terminal_verified",flag(true));
    report.emplace("scope_independently_supplied",flag(true));
    out.report=Value{std::move(report)};
    out.csv=live_csv(replay);out.raw_only=replay.plan.raw_only;out.samples=replay.samples.size();
    if(out.raw_only)out.raw_csv=raw_live_csv(replay);
    return out;
}
json::Value verify_live_journal_csv(const LiveJournalProjection& expected,std::string_view csv){
    require(csv.size()<=64u*1024u*1024u&&!expected.csv.empty(),"Legacy long-form CSV byte limit or missing projection");
    const auto csv_sha256=digest(Bytes(reinterpret_cast<const std::uint8_t*>(csv.data()),csv.size()));
    require(digest_ok(expected.journal_sha256)&&digest_ok(expected.capture_sha256)&&
        csv_sha256!=expected.journal_sha256&&csv_sha256!=expected.capture_sha256,
        "Distinct legacy evidence digests required");
    const bool consistent=csv==expected.csv;
    return Value{Value::Object{
        {"schema",str("camarodiag-j1979-legacy-journal-csv-verification-v1")},
        {"consistent",flag(consistent)},{"execution_completed",flag(consistent&&expected.completed)},
        {"journal_sha256",str(expected.journal_sha256)},{"capture_sha256",str(expected.capture_sha256)},
        {"csv_sha256",str(csv_sha256)},{"samples",Value{json::Integer{std::to_string(expected.samples)}}},
        {"raw_only",flag(expected.raw_only)},{"journal_terminal_verified",flag(true)},
        {"physical_vehicle_verified",flag(false)},{"authenticated",flag(false)},{"permits_programming",flag(false)}
    }};
}
json::Value verify_raw_live_journal_csv(const LiveJournalProjection& expected,std::string_view csv,std::string_view csv_sha256){
    require(expected.raw_only&&!expected.raw_csv.empty(),"Raw-only legacy journal required");
    require(digest_ok(csv_sha256)&&digest_ok(expected.journal_sha256)&&digest_ok(expected.capture_sha256)&&
        csv_sha256!=expected.journal_sha256&&csv_sha256!=expected.capture_sha256,"Distinct legacy evidence digests required");
    require(csv.size()<=64u*1024u*1024u,"Raw CSV byte limit");
    const bool consistent=csv==expected.raw_csv;
    return Value{Value::Object{
        {"schema",str("camarodiag-j1979-legacy-journal-raw-csv-verification-v1")},
        {"consistent",flag(consistent)},{"execution_completed",flag(consistent&&expected.completed)},
        {"journal_sha256",str(expected.journal_sha256)},{"capture_sha256",str(expected.capture_sha256)},
        {"csv_sha256",str(csv_sha256)},{"samples",Value{json::Integer{std::to_string(expected.samples)}}},
        {"journal_terminal_verified",flag(true)},{"physical_vehicle_verified",flag(false)},
        {"authenticated",flag(false)},{"permits_programming",flag(false)}
    }};
}
json::Value verify_live_journal(const LiveJournalProjection& expected,const json::Value& candidate,
    std::string_view report_sha256){
    using cd::network::history::detail::compare;
    using cd::network::history::detail::no_claims;
    require(digest_ok(report_sha256)&&digest_ok(expected.journal_sha256)&&digest_ok(expected.capture_sha256)&&
        report_sha256!=expected.journal_sha256&&report_sha256!=expected.capture_sha256,"Distinct legacy evidence digests required");
    no_claims(candidate);
    const bool equal=compare(candidate,expected.report);
    return Value{Value::Object{
        {"schema",str("camarodiag-j1979-legacy-live-journal-verification-v1")},
        {"consistent",flag(equal)},{"journal_sha256",str(expected.journal_sha256)},
        {"capture_sha256",str(expected.capture_sha256)},{"report_sha256",str(report_sha256)},
        {"completed",flag(equal&&expected.completed)},{"journal_terminal_verified",flag(equal)},
        {"physical_vehicle_verified",flag(false)},{"authenticated",flag(false)},{"permits_programming",flag(false)}
    }};
}
}
