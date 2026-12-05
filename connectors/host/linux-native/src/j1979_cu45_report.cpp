#include "j1979_cu45_session.hpp"
#include "native_json.hpp"
#include <algorithm>
#include <charconv>
#include <locale>
#include <sstream>
namespace cd::cu45 {
namespace {
void quoted(std::ostream& o,std::string_view s){
    constexpr char hex[]="0123456789abcdef";
    o<<'"';
    for(unsigned char c:s){
        if(c=='"'||c=='\\')o<<'\\'<<char(c);
        else if(c<32||c>126)o<<"\\u00"<<hex[c>>4]<<hex[c&15];
        else o<<char(c);
    }
    o<<'"';
}
const char* tf(bool b){return b?"true":"false";}
}
std::string pending_report(const cm1::Scope& scope,std::string_view journal_name){
    if(!valid_scope(scope)||journal_name.empty()||journal_name.size()>255||
        journal_name=="."||journal_name==".."||journal_name.find('/')!=std::string_view::npos||
        journal_name.find('\0')!=std::string_view::npos)
        throw std::invalid_argument("Valid scope and simple journal name required");
    std::ostringstream o;o.imbue(std::locale::classic());
    o<<"{\"schema\":\"camarodiag-j1979-maintenance-host-pending-v1\",\"scope\":{\"operation\":";
    quoted(o,scope.operation==1?"CLEAR":"EVAP");
    o<<",\"extended\":"<<tf(scope.extended)<<",\"request_can_id\":\""<<std::uppercase<<std::hex<<scope.tx
     <<"\",\"response_can_id\":\""<<scope.rx<<"\""<<std::dec<<",\"budget_ms\":"<<scope.budget
     <<",\"expected_vin\":";quoted(o,scope.vin);o<<"},\"raw_journal_name\":";quoted(o,journal_name);
    o<<",\"proof_transmission_attempted\":null,\"command_outcome_unknown\":true,"
       "\"physical_vehicle_verified\":false,\"permits_automatic_retry\":false,\"permits_programming\":false}\n";
    return o.str();
}
std::string report(const Result& r,std::string_view digest){
    std::ostringstream o;o.imbue(std::locale::classic());
    const bool archive=r.mode==Mode::archive;
    o<<"{\"schema\":";
    quoted(o,archive?"camarodiag-j1979-native-maintenance-archive-linux-v1":
        "camarodiag-functional-j1979-native-maintenance-linux-v1");
    o<<",\"protocol\":\"SAE-J1979\",\"source\":";
    quoted(o,archive?"READ_ONLY_USB_CU5":"LIVE_USB_CU4");
    o<<",\"scope\":{\"operation\":";
    quoted(o,r.scope.operation==1?"CLEAR":"EVAP");
    o<<",\"extended\":"<<tf(r.scope.extended)<<",\"request_can_id\":\""<<std::uppercase<<std::hex<<r.scope.tx
        <<"\",\"response_can_id\":\""<<r.scope.rx<<"\""<<std::dec<<",\"budget_ms\":"<<r.scope.budget
        <<",\"expected_vin\":";quoted(o,r.scope.vin);o<<'}';
    o<<",\"device_credential_authenticated\":"<<tf(r.authenticated)
     <<",\"proof_transmission_attempted\":"<<tf(r.proof_attempted)
     <<",\"client_proof_sent\":"<<tf(r.proof_sent)
     <<",\"cancelled\":"<<tf(r.cancelled)
     <<",\"journal_file_created\":"<<tf(r.file_created)
     <<",\"journal_bytes_received\":"<<r.journal.size()
     <<",\"recovery_required\":"<<tf(r.recovery_required());
    if(archive){
        o<<",\"maintenance_command_sent\":false,\"archive_transfer_verified\":"<<tf(r.verified())
         <<",\"archive_close_receipt_verified\":"<<tf(r.verified()&&r.receipt_verified)
         <<",\"declared_archive\":";
        if(r.declared){
            const auto& d=*r.declared;
            o<<"{\"bytes\":"<<d.length<<",\"records\":"<<d.records<<",\"terminal_present\":"<<tf(d.terminal)
             <<",\"damaged_tail\":"<<tf(d.damaged)<<",\"recovery_required\":"<<tf(d.recovery)<<'}';
        }else o<<"null";
    }else{
        const bool terminal=r.verified()&&r.inspection->terminal.has_value();
        o<<",\"journal_transfer_verified\":"<<tf(r.verified())<<",\"terminal_present\":"<<tf(terminal)
         <<",\"command_outcome_unknown\":"<<tf(r.proof_attempted&&(!terminal||r.inspection->terminal->outcome==3))
         <<",\"declared_recovery_in_envelope\":";
        if(r.declared)o<<tf(r.declared->recovery);else o<<"null";
    }
    o<<",\"physical_vehicle_verified\":false,\"physical_stop_independently_verified\":false,"
        "\"evidence_authenticated\":false,\"operator_consent_independently_verified\":false,"
        "\"permits_automatic_retry\":false,\"permits_programming\":false,\"host_elapsed_ms\":"<<r.elapsed_ms
        <<",\"journal_sha256\":";
    if(digest.empty())o<<"null";else quoted(o,digest);
    o<<",\"inspection\":";
    if(r.verified()&&!digest.empty()){
        auto json=cm1::report(*r.inspection,digest);
        if(!json.empty()&&json.back()=='\n')json.pop_back();
        o<<json;
    }else o<<"null";
    o<<",\"error\":";
    if(r.error.empty())o<<"null";else quoted(o,r.error);
    o<<"}\n";return o.str();
}
std::string historical_report(const Result& r,std::string_view digest,std::string_view connector,
    std::string_view journal_name,std::string_view started,std::string_view finished){
    using V=cd::json::Value;
    auto fields=cd::json::parse(report(r,digest),cm1::max_report).object();
    const auto str=[](std::string_view s){return V{std::string(s)};};
    if(!cd::json::valid_text(connector,1024)||!cd::json::valid_text(journal_name,255))
        throw std::invalid_argument("Invalid historical CU/4 or CU/5 labels");
    fields.erase("journal_file_created");
    fields["declared_connector"]=str(connector);fields["raw_journal_name"]=str(journal_name);
    if(!digest.empty()&&!fields.at("inspection").null()){
        auto inner=fields.at("inspection").object();
        inner.erase("journal_sha256");
        fields["inspection"]=V{std::move(inner)};
    }
    if(digest.empty())fields.erase("journal_sha256");
    if(r.mode==Mode::maintenance){
        fields["schema"]=str("camarodiag-functional-j1979-native-maintenance-v1");
        fields.erase("physical_stop_independently_verified");
        fields["version"]=str("CU/4");fields["started_at_utc"]=str(started);fields["finished_at_utc"]=str(finished);
    }else{
        fields["schema"]=str("camarodiag-j1979-native-maintenance-archive-v1");
        fields.erase("proof_transmission_attempted");fields.erase("client_proof_sent");
        fields.erase("cancelled");fields.erase("operator_consent_independently_verified");
        // Preserve the historical archive admission contract. Torn archive
        // recovery remains available via the canonical native CU/5 command.
        if(r.inspection&&r.inspection->prefix){
            fields["archive_transfer_verified"]=V{false};fields["archive_close_receipt_verified"]=V{false};
            fields["inspection"]=V{};fields["recovery_required"]=V{true};
            fields["error"]=str("TORN_ARCHIVE_USE_NATIVE_PREFIX_REVIEW");
        }
    }
    return cd::json::serialize(V{std::move(fields)},cm1::max_report-1)+"\n";
}
std::string historical_summary(const Result& r){
    using V=cd::json::Value;
    V::Object fields;
    const bool archive=r.mode==Mode::archive;
    const bool torn=archive&&r.inspection&&r.inspection->prefix;
    fields[archive?"archive_transfer_verified":"journal_transfer_verified"]=V{r.verified()&&!torn};
    fields["recovery_required"]=V{r.recovery_required()||torn};
    if(!archive)fields["command_outcome_unknown"]=V{r.proof_attempted&&(!r.verified()||
        !r.inspection->terminal||r.inspection->terminal->outcome==3)};
    fields["error"]=torn?V{std::string("TORN_ARCHIVE_USE_NATIVE_PREFIX_REVIEW")}:
        r.error.empty()?V{}:V{r.error};
    return cd::json::serialize(V{std::move(fields)},cm1::max_report);
}
namespace {
using V=cd::json::Value;
void need(bool ok,const char* reason){if(!ok)throw std::invalid_argument(reason);}
V str(std::string_view s){return V{std::string(s)};}
V num(std::uint64_t n){return V{cd::json::Integer{std::to_string(n)}};}
bool sha(std::string_view s){
    return s.size()==64&&std::all_of(s.begin(),s.end(),[](char c){
        return (c>='0'&&c<='9')||(c>='a'&&c<='f');
    });
}
std::uint32_t hex_id(const V& v){
    const auto& s=v.string();std::uint32_t n{};
    const auto [end,err]=std::from_chars(s.data(),s.data()+s.size(),n,16);
    need(!s.empty()&&s.size()<=8&&err==std::errc{}&&end==s.data()+s.size()&&
        std::all_of(s.begin(),s.end(),[](char ch){return (ch>='0'&&ch<='9')||(ch>='A'&&ch<='F');}),
        "Invalid canonical CU/5 CAN ID");
    std::ostringstream canonical;canonical.imbue(std::locale::classic());canonical<<std::uppercase<<std::hex<<n;
    need(canonical.str()==s,"Noncanonical CU/5 CAN ID");
    return n;
}
cm1::Scope read_scope(const V& value,std::string_view vin){
    cd::json::fields(value,{"operation","extended","request_can_id","response_can_id","budget_ms","expected_vin"});
    const auto& operation=value.at("operation").string();
    const auto budget=value.at("budget_ms").unsigned_integer();
    need((operation=="CLEAR"||operation=="EVAP")&&budget>=1000&&budget<=60000&&
        value.at("expected_vin").string()==vin,"CU/5 independent scope differs");
    cm1::Scope scope{operation=="CLEAR"?1u:2u,value.at("extended").boolean(),
        hex_id(value.at("request_can_id")),hex_id(value.at("response_can_id")),
        static_cast<std::uint32_t>(budget),std::string(vin)};
    need(valid_scope(scope),"Invalid CU/5 physical scope");return scope;
}
Declaration read_declaration(const V& value,std::size_t size){
    cd::json::fields(value,{"bytes","records","terminal_present","damaged_tail","recovery_required"});
    const auto n=value.at("bytes").unsigned_integer(),records=value.at("records").unsigned_integer();
    need(n==size&&n>=47&&n<=cm1::max_journal&&records>=1&&records<=4,
        "CU/5 archive size or record count differs");
    Declaration out{static_cast<std::size_t>(n),static_cast<unsigned>(records),
        value.at("terminal_present").boolean(),value.at("damaged_tail").boolean(),
        value.at("recovery_required").boolean()};
    need((!out.terminal||out.records>=2)&&((out.terminal&&!out.damaged)||out.recovery),
        "Impossible CU/5 archive declaration");
    return out;
}
}
ArchiveReview review_archive(cm1::Bytes journal,std::string_view vin,std::string_view journal_digest,
    std::string_view saved,std::string_view report_digest){
    need(sha(journal_digest)&&sha(report_digest)&&journal.size()>=47&&journal.size()<=cm1::max_journal&&
        !saved.empty()&&saved.size()<=cm1::max_report,"Invalid CU/5 snapshot bounds");
    const auto root=cd::json::parse(saved,cm1::max_report);
    cd::json::fields(root,{"schema","protocol","source","scope","device_credential_authenticated",
        "proof_transmission_attempted","client_proof_sent","cancelled","journal_file_created",
        "journal_bytes_received","recovery_required","maintenance_command_sent","archive_transfer_verified",
        "archive_close_receipt_verified","declared_archive","physical_vehicle_verified",
        "physical_stop_independently_verified","evidence_authenticated","operator_consent_independently_verified",
        "permits_automatic_retry","permits_programming","host_elapsed_ms","journal_sha256","inspection","error"});
    need(root.at("schema").string()=="camarodiag-j1979-native-maintenance-archive-linux-v1"&&
        root.at("protocol").string()=="SAE-J1979"&&root.at("source").string()=="READ_ONLY_USB_CU5",
        "Unsupported CU/5 report schema");
    for(const auto key:{"device_credential_authenticated","proof_transmission_attempted","client_proof_sent",
        "journal_file_created","archive_transfer_verified","archive_close_receipt_verified"})
        need(root.at(key).boolean(),"CU/5 report does not declare completed archive transfer");
    for(const auto key:{"cancelled","maintenance_command_sent","physical_vehicle_verified",
        "physical_stop_independently_verified","evidence_authenticated","operator_consent_independently_verified",
        "permits_automatic_retry","permits_programming"})
        need(!root.at(key).boolean(),"Unsafe or contradictory CU/5 report claim");
    need(root.at("error").null()&&root.at("journal_bytes_received").unsigned_integer()==journal.size()&&
        root.at("journal_sha256").string()==journal_digest,"CU/5 report does not match the journal snapshot");
    (void)root.at("host_elapsed_ms").unsigned_integer();
    const auto scope=read_scope(root.at("scope"),vin);
    const auto declared=read_declaration(root.at("declared_archive"),journal.size());
    const auto replay=inspect(Mode::archive,scope,declared,journal);
    need(replay.has_value(),"Independent CM/1 replay differs from archive declaration");
    need(root.at("recovery_required").boolean()==declared.recovery,"CU/5 recovery flag differs");
    const auto original_inspection=cd::json::serialize(root.at("inspection"),cm1::max_report);
    need(cm1::report_matches(*replay,journal_digest,original_inspection),"Stored CU/5 inspection differs from CM/1 replay");
    const auto canonical=cd::json::parse(cm1::report(*replay,journal_digest),cm1::max_report);
    // The wire challenge and receipt are not independently recoverable from
    // the saved application journal. Never upgrade producer claims to facts.
    const V proof{V::Object{
        {"schema",str("camarodiag-j1979-cu5-archive-review-v1")},
        {"protocol",str("SAE-J1979")},{"result",str("CONSISTENT_OFFLINE")},
        {"journal_sha256",str(journal_digest)},{"report_sha256",str(report_digest)},
        {"journal_bytes",num(journal.size())},{"verified_bytes",num(replay->verified_bytes)},
        {"record_count",num(replay->records.size())},{"damaged_tail",V{declared.damaged}},
        {"terminal_present",V{declared.terminal}},{"recovery_required",V{declared.recovery}},
        {"archive_claims_consistent",V{true}},{"device_credential_independently_verified",V{false}},
        {"archive_receipt_independently_verified",V{false}},{"physical_vehicle_verified",V{false}},
        {"maintenance_command_sent",V{false}},{"authenticity_verified",V{false}},
        {"permits_automatic_retry",V{false}},{"permits_programming",V{false}},
        {"inspection",canonical}
    }};
    return {cd::json::serialize(proof,cm1::max_report-1)+"\n",declared.recovery};
}

}
