#include "connector_checkpoint.hpp"
#include "native_evidence_io.hpp"
#include "../../../firmware/esp32s3/src/journal_record.h"
#include <algorithm>
#include <array>
#include <filesystem>
#include <stdexcept>
#include <utility>
namespace cd::checkpoint {
namespace {
using V=json::Value;
using Object=V::Object;
using Array=V::Array;
using cd::journal::Record;
using cd::journal::Stage;
using Snapshot=cd::evidenceio::Snapshot;
constexpr std::array<std::string_view,10> stages{
    "PREPARED","ERASE_INTENT","PROGRAM_INTENT","VERIFY_INTENT","VERIFIED",
    "RESTART_INTENT","POSTCHECK","COMPLETED","ABORTED","RECOVERY_REQUIRED"};
constexpr std::array<std::string_view,4> flags{"authenticated","physical_vehicle_verified",
    "permits_programming","permits_automatic_recovery"};
void require(bool ok,const char* why){if(!ok)throw std::invalid_argument(why);}
V str(std::string_view s){return V{std::string(s)};}
V number(std::uint64_t n){return V{json::Integer{std::to_string(n)}};}
V boolean(bool b){return V{b};}
V optional(const std::optional<std::string>& s){return s?str(*s):V{};}
V object(Object fields){
    for(auto key:flags)fields.emplace(std::string(key),boolean(false));
    return V{std::move(fields)};
}
std::string hex(std::span<const std::uint8_t> bytes){
    constexpr char alphabet[]="0123456789abcdef";
    std::string text; text.reserve(bytes.size()*2);
    for(auto b:bytes){text+=alphabet[b>>4];text+=alphabet[b&15];}
    return text;
}
std::optional<std::string> canonical(std::optional<std::string> s,std::size_t n){
    if(!s)return {};
    require(s->size()==n,"Expected complete hexadecimal identity");
    for(auto& c:*s){
        if(c>='A'&&c<='F')c=static_cast<char>(c-'A'+'a');
        require((c>='0'&&c<='9')||(c>='a'&&c<='f'),"Expected complete hexadecimal identity");
    }
    return s;
}
std::string stage_name(Stage s){return std::string(stages.at(static_cast<unsigned>(s)-1));}
bool terminal(Stage s){return s==Stage::Completed||s==Stage::Aborted||s==Stage::RecoveryRequired;}
std::optional<Record> decode(const Snapshot& snapshot){
    Record r{};
    if(!cd::journal::decode(snapshot.bytes.get(),snapshot.length,r))return {};
    return r;
}
V record_json(const std::optional<Record>& r){
    if(!r)return {};
    return V{Object{{"stage",str(stage_name(r->stage))},{"sequence",number(r->sequence)},
        {"transaction_hex",str(hex(r->transaction))},{"manifest_sha256",str(hex(r->manifestDigest))}}};
}
std::string classify(const std::optional<Record>& r,const Identity& identity){
    if(!r)return "UNAVAILABLE_OR_CORRUPT";
    if((identity.transaction&&*identity.transaction!=hex(r->transaction))||
        (identity.manifest&&*identity.manifest!=hex(r->manifestDigest)))return "IDENTITY_MISMATCH";
    return cd::journal::classify(*r)==cd::journal::BootDisposition::SafeButBlocked?
        "SAFE_BUT_BLOCKED":"RECOVERY_REQUIRED";
}
std::string filename(const std::string& path){return std::filesystem::path(path).filename().string();}
Snapshot read(const std::string& path,std::size_t limit){
    Snapshot raw{};
    require(cd::evidenceio::read_snapshot(path.c_str(),limit,raw),"Unavailable bounded regular input");
    return raw;
}
Snapshot checkpoint(const std::string& path){
    auto raw=read(path,cd::journal::RecordSize);
    require(raw.length==cd::journal::RecordSize,"Expected exactly 64 checkpoint bytes");
    return raw;
}
Snapshot acquire(const std::string& path){
    auto first=checkpoint(path),second=checkpoint(path);
    require(cd::evidenceio::same_snapshot(first,second),"Checkpoint changed during inspection");
    return first;
}
V report(const std::string& path,const Snapshot* raw,const Identity& identity,std::string_view problem={}){
    const auto r=raw?decode(*raw):std::optional<Record>{};
    return object({{"schema",str("camarodiag-offline-connector-checkpoint-v1")},{"platform",str("HOST")},
        {"file_name",str(filename(path))},{"snapshot_sha256",raw?str(raw->digest):V{}},
        {"expected_transaction",optional(identity.transaction)},{"expected_manifest",optional(identity.manifest)},
        {"inspection",object({{"status",str(classify(r,identity))},{"record",record_json(r)}})},
        {"problem",problem.empty()?V{}:str(problem)}});
}
std::string camel(std::string_view name){
    std::string out;bool upper=false;
    for(char c:name){
        if(c=='_'){upper=true;continue;}
        if(upper&&c>='a'&&c<='z')c=static_cast<char>(c-'a'+'A');
        out+=c;upper=false;
    }
    return out;
}
const V* field(const V& v,std::string_view name){
    const auto* snake=v.find(name);
    const auto* alternate=v.find(camel(name));
    // Refuse ambiguous dual declarations; never prefer a false flag over
    // a differently spelled true claim.
    if(snake&&alternate&&snake!=alternate)
        require(json::serialize(*snake)==json::serialize(*alternate),"Conflicting checkpoint field aliases");
    return snake?snake:alternate;
}
const V& required(const V& v,std::string_view name){
    const auto* p=field(v,name);require(p,"Missing checkpoint field");return *p;
}
std::optional<std::string> identity_field(const V& v,std::string_view key,std::size_t n){
    const auto* p=field(v,key);
    return canonical(p&&!p->null()?std::optional<std::string>{p->string()}:std::nullopt,n);
}
std::string enum_name(std::string_view s){
    std::string out;char previous=0;
    for(char c:s){
        if(c>='A'&&c<='Z'&&((previous>='a'&&previous<='z')||(previous>='0'&&previous<='9')))out+='_';
        previous=c;
        out+=c>='a'&&c<='z'?static_cast<char>(c-'a'+'A'):c;
    }
    if(out=="POST_CHECK")out="POSTCHECK";
    return out;
}
void verify_flags(const V& v){
    for(auto key:flags)if(const auto* p=field(v,key))require(!p->boolean(),"Unsupported authorization or provenance claim");
}
}
void Identity::normalize(){
    transaction=canonical(std::move(transaction),32);
    manifest=canonical(std::move(manifest),64);
}
json::Value inspect_file(const std::string& path,Identity identity){
    identity.normalize();
    try{const auto raw=acquire(path);return report(path,&raw,identity);}
    catch(const std::invalid_argument& e){return report(path,nullptr,identity,e.what());}
}
json::Value verify_report(const std::string& path,const std::string& report_path){
    constexpr std::size_t max_report=64*1024;
    const auto imported=read(report_path,max_report);
    const auto saved=json::parse_report({reinterpret_cast<const char*>(imported.bytes.get()),imported.length},max_report);
    require(saved.at("schema").string()=="camarodiag-offline-connector-checkpoint-v1","Unsupported checkpoint report");
    Identity identity{identity_field(saved,"expected_transaction",32),identity_field(saved,"expected_manifest",64)};
    const auto raw=acquire(path);
    require(cd::evidenceio::separate(raw,imported),"Distinct checkpoint and report required");
    auto fresh=report(path,&raw,identity).object();
    require(identity_field(saved,"snapshot_sha256",64)==std::optional<std::string>{raw.digest},
        "Checkpoint digest differs from report");
    const auto& inspection=saved.at("inspection");
    require(enum_name(inspection.at("status").string())==fresh.at("inspection").at("status").string(),
        "Checkpoint disposition differs");
    verify_flags(saved);verify_flags(inspection);
    const auto r=decode(raw);
    const auto& declared=inspection.at("record");
    if(!r)require(declared.null(),"Corrupt checkpoint contains decoded record");
    else require(!declared.null()&&enum_name(declared.at("stage").string())==stage_name(r->stage)&&
        declared.at("sequence").unsigned_integer()==r->sequence&&
        identity_field(declared,"transaction_hex",32)==std::optional<std::string>{hex(r->transaction)}&&
        identity_field(declared,"manifest_sha256",64)==std::optional<std::string>{hex(r->manifestDigest)},
        "Checkpoint decoded record differs");
    const auto again=checkpoint(path),report_again=read(report_path,max_report);
    require(cd::evidenceio::same_snapshot(raw,again)&&cd::evidenceio::same_snapshot(imported,report_again),
        "Checkpoint or report changed during verification");
    fresh.emplace("report_matches",boolean(true));fresh.emplace("report_sha256",str(imported.digest));
    return V{std::move(fresh)};
}
json::Value inspect_history(std::span<const std::string> paths,Identity identity){
    identity.normalize();
    require(!paths.empty()&&paths.size()<=8,"Expected one to eight ordered checkpoint files");
    Array rows;
    std::vector<Snapshot> snapshots;
    std::optional<Record> last;
    bool prepared=false;
    std::string problem;
    for(const auto& path:paths){
        try{
            auto raw=acquire(path);
            rows.push_back(report(path,&raw,identity));
            const auto r=decode(raw);
            snapshots.push_back(std::move(raw));
            if(!r){problem="UNAVAILABLE_OR_CORRUPT";break;}
            if(classify(r,identity)=="IDENTITY_MISMATCH"){problem="IDENTITY_MISMATCH";break;}
            if(last&&!cd::journal::successor(*last,*r)){problem="INVALID_SUCCESSOR";break;}
            if(!last)prepared=r->stage==Stage::Prepared;
            last=r;
        }catch(const std::invalid_argument& e){
            problem="ACQUISITION_FAILED";
            rows.push_back(V{Object{{"file_name",str(filename(path))},{"problem",str(e.what())},{"snapshot_sha256",V{}}}});
            break;
        }
    }
    if(problem.empty())for(std::size_t i=0;i<snapshots.size();++i){
        try{
            const auto current=checkpoint(paths[i]);
            require(cd::evidenceio::same_snapshot(snapshots[i],current),"Checkpoint changed");
        }catch(const std::invalid_argument&){problem="CHANGED_DURING_INSPECTION";break;}
    }
    const bool consistent=problem.empty()&&snapshots.size()==paths.size();
    const bool ended=consistent&&last&&terminal(last->stage);
    const auto inspected=rows.size();
    return object({{"schema",str("camarodiag-offline-connector-checkpoint-history-v1")},
        {"expected_transaction",optional(identity.transaction)},{"expected_manifest",optional(identity.manifest)},
        {"ordered_inputs",number(paths.size())},{"inspected_inputs",number(inspected)},{"records",V{std::move(rows)}},
        {"consistent",boolean(consistent)},{"starts_at_prepared",boolean(prepared)},{"terminal_record_observed",boolean(ended)},
        {"complete_history",boolean(consistent&&prepared&&ended)},{"last_consistent_record",record_json(last)},
        {"disposition",str(consistent?classify(last,identity):"UNAVAILABLE_OR_CORRUPT")},
        {"problem",problem.empty()?V{}:str(problem)}});
}
}
