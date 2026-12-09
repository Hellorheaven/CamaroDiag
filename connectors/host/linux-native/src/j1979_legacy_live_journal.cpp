#include "j1979_legacy_live_journal.hpp"
#include "j1979_native_report_detail.hpp"
#include <openssl/evp.h>
#include <array>
#include <algorithm>
#include <cmath>
#include <iomanip>
#include <iterator>
#include <locale>
#include <map>
#include <set>
#include <sstream>
#include <tuple>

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
        const auto r=inspect_freeze_capture(evidence.capture,protocol,source,vin);
        kind=r.plan.strict_frozen_widths?"LFR/2":"LFR/1";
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
        else if(kind=="LFR/1"||kind=="LFR/2"){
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
namespace {
using Object=Value::Object;
using Array=Value::Array;
using Key=std::tuple<unsigned,std::string,std::string>;
Value integer(std::size_t n){return Value{json::Integer{std::to_string(n)}};}
Value decimal(double n){
    require(std::isfinite(n),"Nonfinite legacy comparison value");
    std::ostringstream text;text.imbue(std::locale::classic());
    text<<std::scientific<<std::setprecision(16)<<n;
    return Value{json::Decimal{text.str()}};
}
Value ids(const std::set<unsigned>& values){
    Array result;for(auto value:values)result.push_back(integer(value));
    return Value{std::move(result)};
}
struct ComparisonRecording {
    std::string source_sha,capture_sha;
    bool journal{},complete{},identity{},numeric_coverage_complete{};
    unsigned cycles{},completed_cycles{};
    std::set<unsigned> selected;
    std::map<unsigned,unsigned> attempted,numeric_samples;
    std::map<unsigned,std::map<std::string,unsigned>> statuses;
    std::map<Key,Value> channels;
    cd::j1979::Context context;
};
// Compare only the configuration used by the channel's PID, not unrelated
// ECU parameters. An upper bank requires the same positively observed layout.
std::optional<std::string> scale_signature(const ComparisonRecording& r,const Key& key){
    const auto& [pid,name,unit]=key;(void)unit;
    if(cd::j1979::trim_pid(pid)){
        if(name.ends_with("-bank-3")||name.ends_with("-bank-4")){
            if(r.context.layout.state!=cd::j1979::LayoutState::verified||!r.context.layout.value)return {};
            return "VERIFIED_LAYOUT:"+std::to_string(*r.context.layout.value);
        }
        return "DEFINED_LOWER_BANK";
    }
    if(const auto dep=cd::j1979::dependency(pid)){
        const auto& configuration=*dep==0x4f?r.context.scaling.pid4f:r.context.scaling.pid50;
        if(configuration.state==cd::j1979::RangeState::unverified)return {};
        if(configuration.state==cd::j1979::RangeState::default_unsupported)return "DEFAULT";
        return "ECU_CONFIGURATION:"+hex(configuration.data);
    }
    return "STANDARD";
}
ComparisonRecording read_recording(Bytes bytes,Protocol protocol,unsigned source,std::string_view vin){
    require(bytes.size()>=4&&bytes.size()<=journal_max_bytes,"Bounded original legacy live recording required");
    ComparisonRecording out{};out.source_sha=digest(bytes);
    Data recovered;
    if(bytes[0]=='L'&&bytes[1]=='J'&&bytes[2]==1){
        const auto evidence=inspect_journal(bytes,protocol,source,vin);
        require(evidence.kind==JournalKind::live&&evidence.terminal&&!evidence.torn_bytes&&!evidence.capture.empty(),
            "Sealed original live journal required");
        recovered=evidence.capture;bytes=recovered;out.journal=true;
    }
    out.capture_sha=digest(bytes);
    const auto run=inspect_live_capture(bytes,protocol,source,vin);
    require(!run.plan.raw_only,"Numeric comparison requires original numeric recording");
    out.identity=run.identity_rechecked;
    out.complete=run.completed&&out.identity;
    out.cycles=run.plan.cycles;out.completed_cycles=run.completed_cycles;
    out.selected.insert(run.plan.pids.begin(),run.plan.pids.end());
    require(run.context_requests.size()==run.context_responses.size(),"Legacy context evidence length differs");
    std::vector<cd::j1979::Observation> admission;
    for(std::size_t i=0;i<run.context_requests.size();++i)
        admission.push_back({run.context_requests[i],run.context_responses[i],!run.context_responses[i].empty(),true});
    if(out.identity)out.context=cd::j1979::derive_context(admission);
    for(const auto& sample:run.samples)++out.attempted[sample.pid];
    const auto report=json::parse_report(live_report(run),64u*1024u*1024u);
    for(const auto& sample:report.at("observations").array()){
        const auto p=sample.at("pid").unsigned_integer();
        require(p<=255&&out.selected.contains(static_cast<unsigned>(p)),"Legacy sample outside comparison scope");
        const auto pid=static_cast<unsigned>(p);
        ++out.statuses[pid][sample.at("status").string()];
        bool usable=false;
        for(const auto& signal:sample.at("signals").array())
            if(!signal.at("number").null()){
                require(out.identity&&sample.at("status").string()=="PASSED","Numeric sample lacks verified identity");
                (void)signal.at("number").finite_number();usable=true;
            }
        if(usable)++out.numeric_samples[pid];
    }
    out.numeric_coverage_complete=out.complete&&std::all_of(out.selected.begin(),out.selected.end(),
        [&](unsigned p){return out.numeric_samples[p]==out.cycles;});
    for(const auto& row:report.at("signal_summary").array()){
        const auto raw_pid=row.at("pid").unsigned_integer();
        require(raw_pid>0&&raw_pid<=255&&out.selected.contains(static_cast<unsigned>(raw_pid)),
            "Legacy comparison channel outside scope");
        const auto p=static_cast<unsigned>(raw_pid);
        const auto count=row.at("count").unsigned_integer(),attempted=row.at("attempted").unsigned_integer();
        require(out.identity&&count>0&&count<=attempted&&attempted==out.attempted[p]&&
            row.at("missing").unsigned_integer()==attempted-count,"Invalid legacy channel coverage");
        const auto mean=row.at("mean").finite_number();
        require(row.at("minimum").finite_number()<=mean&&mean<=row.at("maximum").finite_number(),
            "Invalid legacy channel statistics");
        Key key{p,row.at("name").string(),row.at("unit").string()};
        require(out.channels.emplace(std::move(key),row).second,"Duplicate legacy channel");
    }
    require(out.channels.size()<=1024,"Legacy comparison channel limit");
    return out;
}
}
json::Value compare_live_recordings(std::span<const Bytes> originals,Protocol protocol,unsigned source,std::string_view vin){
    require(originals.size()>=2&&originals.size()<=16&&valid_protocol(protocol)&&valid_source(source),
        "Select two to sixteen original legacy live recordings");
    std::vector<ComparisonRecording> runs;
    std::set<std::string> source_digests,capture_digests;
    std::set<Key> keys;
    std::set<unsigned> shared,selected;
    Array sources;
    bool all_complete=true,all_identity=true,all_numeric=true;
    std::size_t total=0;
    for(auto original:originals){
        require(original.size()<=128u*1024u*1024u-total,"Legacy comparison total input limit");
        total+=original.size();
        auto run=read_recording(original,protocol,source,vin);
        require(source_digests.insert(run.source_sha).second&&capture_digests.insert(run.capture_sha).second,
            "Duplicate original or recovered legacy capture");
        if(runs.empty())shared=run.selected;
        else{
            std::set<unsigned> intersection;
            std::set_intersection(shared.begin(),shared.end(),run.selected.begin(),run.selected.end(),
                std::inserter(intersection,intersection.end()));
            shared=std::move(intersection);
        }
        selected.insert(run.selected.begin(),run.selected.end());
        for(const auto& [key,row]:run.channels){(void)row;keys.insert(key);}
        all_complete=all_complete&&run.complete;all_identity=all_identity&&run.identity;
        all_numeric=all_numeric&&run.numeric_coverage_complete;
        sources.push_back(Value{Object{
            {"source_sha256",str(run.source_sha)},{"capture_sha256",str(run.capture_sha)},
            {"source_kind",str(run.journal?"LJ/1":"LLR/1")},{"journal_terminal_verified",flag(run.journal)},
            {"original_capture_replayed",flag(true)},{"identity_rechecked",flag(run.identity)},
            {"execution_completed",flag(run.complete)},{"numeric_coverage_complete",flag(run.numeric_coverage_complete)},
            {"requested_cycles",integer(run.cycles)},
            {"completed_cycles",integer(run.completed_cycles)},{"selected_pids",ids(run.selected)}
        }});
        runs.push_back(std::move(run));
    }
    Array coverage,channels;
    for(auto p:selected){
        Array recordings;
        for(const auto& run:runs){
            if(!run.selected.contains(p)){recordings.emplace_back();continue;}
            const auto pos=run.attempted.find(p);
            const unsigned attempted=pos==run.attempted.end()?0:pos->second;
            require(attempted<=run.cycles,"Legacy attempted samples exceed planned cycles");
            const auto numeric_pos=run.numeric_samples.find(p);
            const unsigned numeric=numeric_pos==run.numeric_samples.end()?0:numeric_pos->second;
            require(numeric<=attempted,"Legacy numeric sample count exceeds attempts");
            Object counts;
            const auto status_pos=run.statuses.find(p);
            if(status_pos!=run.statuses.end())for(const auto& [status,count]:status_pos->second)counts.emplace(status,integer(count));
            recordings.push_back(Value{Object{{"requested",integer(run.cycles)},
                {"attempted",integer(attempted)},{"unattempted",integer(run.cycles-attempted)},
                {"samples_with_numeric_values",integer(numeric)},{"attempts_without_numeric_values",integer(attempted-numeric)},
                {"status_counts",Value{std::move(counts)}}}});
        }
        coverage.push_back(Value{Object{{"pid",integer(p)},{"recordings",Value{std::move(recordings)}}}});
    }
    for(const auto& key:keys){
        const auto& [pid,name,unit]=key;
        Array rows;
        std::set<std::string> scales;
        std::vector<double> means;
        bool known_scale=true;
        for(const auto& run:runs){
            const auto it=run.channels.find(key);
            if(it==run.channels.end()){rows.emplace_back();continue;}
            auto row=it->second.object();
            const auto scale=scale_signature(run,key);
            known_scale=known_scale&&scale.has_value();
            if(scale)scales.insert(*scale);
            row.emplace("scale_signature",scale?str(*scale):Value{});
            means.push_back(it->second.at("mean").finite_number());
            rows.push_back(Value{std::move(row)});
        }
        const bool comparable=all_identity&&known_scale&&means.size()==runs.size()&&scales.size()==1;
        Value range;
        if(comparable){
            const auto [lo,hi]=std::minmax_element(means.begin(),means.end());
            range=decimal(*hi-*lo);
        }
        channels.push_back(Value{Object{{"pid",integer(pid)},{"name",str(name)},{"unit",str(unit)},
            {"recordings",Value{std::move(rows)}},{"recordings_with_channel",integer(means.size())},
            {"all_recordings_have_channel",flag(means.size()==runs.size())},
            {"comparable",flag(comparable)},{"mean_range",std::move(range)}}});
    }
    return Value{Object{
        {"schema",str("camarodiag-j1979-legacy-live-comparison-v1")},{"protocol",str("SAE-J1979")},
        {"expected_protocol",integer(static_cast<unsigned>(protocol))},{"declared_vin",str(vin)},
        {"selected_response_source",str(hex(std::array<std::uint8_t,1>{static_cast<std::uint8_t>(source)}))},
        {"recordings",Value{std::move(sources)}},{"shared_pids",ids(shared)},
        {"pid_coverage",Value{std::move(coverage)}},{"channel_comparison",Value{std::move(channels)}},
        {"all_identities_rechecked",flag(all_identity)},{"all_recordings_complete",flag(all_complete)},
        {"all_recordings_numeric_coverage_complete",flag(all_numeric)},
        {"physically_addressed",flag(false)},{"physical_vehicle_verified",flag(false)},
        {"scope_independently_supplied",flag(true)},{"time_aligned",flag(false)},
        {"authenticated",flag(false)},{"permits_programming",flag(false)},{"diagnostic_verdict",Value{}}
    }};
}
json::Value verify_live_comparison(std::span<const Bytes> originals,Bytes candidate,Protocol protocol,unsigned source,std::string_view vin){
    require(!candidate.empty()&&candidate.size()<=64u*1024u*1024u,"Bounded comparison report required");
    const auto canonical=compare_live_recordings(originals,protocol,source,vin);
    const auto hash=digest(candidate);
    Array sources;
    for(const auto& row:canonical.at("recordings").array()){
        require(hash!=row.at("source_sha256").string()&&hash!=row.at("capture_sha256").string(),
            "Comparison report cannot be an original recording");
        sources.push_back(row);
    }
    const auto expected=json::serialize(canonical)+"\n";
    const bool consistent=std::string_view(reinterpret_cast<const char*>(candidate.data()),candidate.size())==expected;
    return Value{Object{
        {"schema",str("camarodiag-j1979-legacy-live-comparison-verification-v1")},
        {"consistent",flag(consistent)},{"comparison_sha256",str(hash)},{"recordings",Value{std::move(sources)}},
        {"all_identities_rechecked",flag(consistent&&canonical.at("all_identities_rechecked").boolean())},
        {"all_recordings_complete",flag(consistent&&canonical.at("all_recordings_complete").boolean())},
        {"all_recordings_numeric_coverage_complete",flag(consistent&&canonical.at("all_recordings_numeric_coverage_complete").boolean())},
        {"original_captures_replayed",flag(true)},{"physical_vehicle_verified",flag(false)},
        {"authenticated",flag(false)},{"permits_programming",flag(false)}
    }};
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
