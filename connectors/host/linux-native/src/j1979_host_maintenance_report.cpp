#include <algorithm>
#include <initializer_list>
#include "j1979_host_maintenance.hpp"
#include "j1979_policy.h"
#include "native_json.hpp"
#include <iomanip>
#include <locale>
#include <sstream>
namespace cd::hostmaint {
namespace {
void quote(std::ostream& o,std::string_view s){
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
std::string_view outcome(Campaign::Outcome value){
    switch(value){
    case Campaign::Outcome::Running:return "RUNNING";
    case Campaign::Outcome::NotTested:return "NOT_TESTED";
    case Campaign::Outcome::Refused:return "REFUSED";
    case Campaign::Outcome::Uncertain:return "UNCERTAIN";
    case Campaign::Outcome::AcknowledgedPartial:return "ACKNOWLEDGED_PARTIAL";
    case Campaign::Outcome::AcknowledgedReadback:return "ACKNOWLEDGED_READBACK";
    case Campaign::Outcome::AcknowledgedEvap:return "ACKNOWLEDGED_EVAP";
    }
    return "INVALID";
}
void bytes(std::ostream& o,const uint8_t* p,size_t n){
    constexpr char digits[]="0123456789ABCDEF";
    o<<'"';for(size_t i=0;i<n;++i)o<<digits[p[i]>>4]<<digits[p[i]&15];o<<'"';
}
}
namespace {
const char* reason_name(Campaign::Reason reason){
    using R=Campaign::Reason;
    switch(reason){
    case R::None:return nullptr;
    case R::InvalidScope:return "INVALID_SCOPE";
    case R::Context:return "CONTEXT_REVOKED";
    case R::Deadline:return "DEADLINE_EXCEEDED";
    case R::Sequence:return "INVALID_SEQUENCE";
    case R::Identity:return "IDENTITY_UNVERIFIED";
    case R::Stationary:return "STATIONARY_EVIDENCE_REQUIRED";
    case R::Unsupported:return "EVAP_NOT_SUPPORTED";
    case R::Baseline:return "BASELINE_UNAVAILABLE";
    case R::Journal:return "JOURNAL_UNAVAILABLE";
    case R::Transport:return "TRANSPORT_FAILURE";
    case R::Negative:return "NEGATIVE_RESPONSE";
    case R::Readback:return "READBACK_UNAVAILABLE";
    case R::DtcRemaining:return "DTCS_STILL_PRESENT";
    }
    return "INVALID_REASON";
}
const Campaign::Observation* observation(const Campaign::Evidence& evidence,Campaign::Stage stage,
    std::initializer_list<uint8_t> request){
    const Campaign::Observation* found=nullptr;
    for(size_t i=0;i<evidence.count&&i<Campaign::MaxRows;++i){
        const auto& row=evidence.rows[i];
        if(row.stage!=stage||row.requestSize!=request.size()||
           !std::equal(request.begin(),request.end(),row.request))continue;
        if(found)return nullptr; // A duplicate cannot be treated as trustworthy evidence.
        found=&row;
    }
    if(!found||found->status!=Campaign::Status::Positive||
        found->responseSize>Campaign::MaxReply||
        evidence.scope.classify(found->request,found->requestSize,
            found->response,found->responseSize)!=Scope::Shape::Positive)return nullptr;
    return found;
}
void dtc_codes(std::ostream& out,const Campaign::Observation& row){
    out<<'[';
    for(size_t i=2;i<row.responseSize;i+=2){
        if(i!=2)out<<',';
        char code[6]{};
        if(cd_j1979_native_dtc_code(row.response+i,code))quote(out,code);
        else out<<"null";
    }
    out<<']';
}
void readiness_value(std::ostream& out,const Campaign::Observation& row){
    out<<"{\"mil_on\":"<<tf((row.response[2]&0x80)!=0)
       <<",\"confirmed_dtc_count\":"<<unsigned(row.response[2]&0x7f)
       <<",\"readiness_bcd\":";
    bytes(out,row.response+3,3);out<<'}';
}
const char* stage_name(const Campaign::Observation& row){
    using S=Campaign::Stage;
    switch(row.stage){
    case S::Initial:return "PRECONDITION";
    case S::Baseline:
        return row.requestSize==2&&row.request[0]==1&&
            (row.request[1]==0x0c||row.request[1]==0x0d)?"PRECONDITION":"BEFORE";
    case S::Recheck:return "RECHECK";
    case S::Command:return row.requestSize==1&&row.request[0]==4?"RESET":"COMMAND";
    case S::Readback:return "AFTER";
    default:return "INVALID_STAGE";
    }
}
const char* observation_error(const Scope& scope,const Campaign::Observation& row){
    using S=Campaign::Status;
    if(!row.requestSize||row.requestSize>2||row.responseSize>Campaign::MaxReply)
        return "INVALID_OBSERVATION";
    if(row.status==S::Timeout)return row.responseSize?"INVALID_OBSERVATION":"TIMEOUT";
    if(row.status==S::Fault)return "TRANSPORT_FAULT";
    const auto shape=scope.classify(row.request,row.requestSize,row.response,row.responseSize);
    if((row.status==S::Positive&&shape==Scope::Shape::Positive)||
       (row.status==S::Negative&&shape==Scope::Shape::Negative))return nullptr;
    return "INVALID_OBSERVATION";
}
void interpretation(std::ostream& out,const Scope& scope,const Campaign::Observation& row){
    if(observation_error(scope,row)){out<<"null";return;}
    if(row.status==Campaign::Status::Negative){
        constexpr char hex[]="0123456789ABCDEF";
        const char nrc[]={'N','R','C','_',hex[row.response[2]>>4],hex[row.response[2]&15]};
        quote(out,{nrc,sizeof(nrc)});return;
    }
    if(row.requestSize==1&&(row.request[0]==3||row.request[0]==7||row.request[0]==10)){
        dtc_codes(out,row);return;
    }
    if(row.requestSize==2&&row.request[0]==1&&row.request[1]==1&&row.responseSize==6){
        readiness_value(out,row);return;
    }
    // Raw evidence is retained; an ACK does not prove monitor completion.
    out<<"null";
}
void dtc_snapshot(std::ostream& out,const Campaign::Evidence& e,Campaign::Stage stage){
    out<<'{';
    bool first=true;
    for(uint8_t mode:{uint8_t(3),uint8_t(7),uint8_t(10)}){
        if(!first)out<<',';
        first=false;bytes(out,&mode,1);out<<':';
        const auto* row=observation(e,stage,{mode});
        if(!row){out<<"null";continue;}
        // The shared response classifier has already checked the count,
        // frame size and individual nonzero DTC words.
        dtc_codes(out,*row);
    }
    out<<'}';
}
void readiness(std::ostream& out,const Campaign::Evidence& e,Campaign::Stage stage){
    const auto* row=observation(e,stage,{1,1});
    if(!row||row->responseSize!=6){out<<"null";return;}
    readiness_value(out,*row);
}
void identity(std::ostream& out,const Campaign::Evidence& e,Campaign::Stage stage){
    const auto* row=observation(e,stage,{9,2});
    if(!row||row->responseSize!=20){out<<"null";return;}
    quote(out,{reinterpret_cast<const char*>(row->response+3),17});
}
}
std::string report(const Result& r,std::string_view digest,std::string_view replay){
    const auto& e=r.evidence;const auto& s=e.summary;
    std::ostringstream o;o.imbue(std::locale::classic());
    o<<"{\"schema\":";
    quote(o,r.elm_transport?"camarodiag-j1979-elm-maintenance-v1":"camarodiag-j1979-socketcan-maintenance-v1");
    o<<",\"protocol\":\"SAE-J1979\",\"transport\":";
    quote(o,r.elm_transport?"ELM_SERIAL_CLASSIC_ISOTP":"SOCKETCAN_ISOTP");
    o<<",\"scope\":\"PHYSICAL_PRIMARY_ECM\",\"operation\":";
    quote(o,e.scope.operation==Scope::Operation::Clear?"CLEAR":"EVAP");
    o<<",\"expected_vin\":";quote(o,{reinterpret_cast<const char*>(e.scope.vin),17});
    o<<",\"tx_can_id\":\""<<std::uppercase<<std::hex<<e.scope.tx<<"\",\"rx_can_id\":\""<<e.scope.rx
      <<"\""<<std::dec<<",\"extended\":"<<tf(e.scope.extended)<<",\"budget_ms\":"<<e.scope.budgetMs;
    o<<",\"outcome\":";quote(o,outcome(s.outcome));
    o<<",\"reason_code\":"<<unsigned(s.reason)<<",\"negative_response_code\":"<<unsigned(s.nrc)
      <<",\"duration_ms\":"<<s.durationMs
      <<",\"initial_vin_verified\":"<<tf(s.initialVin)<<",\"rechecked_vin_verified\":"<<tf(s.recheckedVin)
      <<",\"final_vin_verified\":"<<tf(s.finalVin)
      <<",\"baseline_persisted\":"<<tf(s.baselinePersisted)<<",\"intent_persisted\":"<<tf(s.intentPersisted)
      <<",\"command_attempted\":"<<tf(s.attempted)<<",\"acknowledged\":"<<tf(s.acknowledged)
      <<",\"after_confirmed_verified\":"<<tf(s.afterConfirmed)<<",\"after_pending_verified\":"<<tf(s.afterPending)
      <<",\"after_confirmed_empty\":"<<tf(s.afterConfirmedEmpty)<<",\"after_pending_empty\":"<<tf(s.afterPendingEmpty)
      <<",\"local_socket_closed\":"<<tf(r.local_socket_closed)<<",\"local_serial_closed\":"<<tf(r.local_serial_closed)
      <<",\"physical_stop_independently_verified\":false,\"physical_vehicle_verified\":false,"
        "\"physical_transceiver_disabled_verified\":false,\"monitor_completion_verified\":false,"
        "\"whole_vehicle_coverage_verified\":false,\"permits_automatic_retry\":false,\"permits_programming\":false,"
        "\"recovery_marker_requires_operator_review\":"<<tf(r.journal_created)
      <<",\"recovery_required\":"<<tf(r.recovery_latched)
      <<",\"journal_created\":"<<tf(r.journal_created)<<",\"terminal_persisted\":"<<tf(e.terminalPersisted)
      <<",\"independent_replay_verified\":"<<tf(!replay.empty())
      <<",\"journal_sha256\":";
    if(digest.empty())o<<"null";else quote(o,digest);
    o<<",\"error\":";if(r.error.empty())o<<"null";else quote(o,r.error);
    o<<",\"observations\":[";
    for(size_t i=0;i<e.count&&i<Campaign::MaxRows;++i){
        if(i)o<<',';
        const auto& row=e.rows[i];
        o<<"{\"stage\":"<<unsigned(row.stage)<<",\"status\":"<<unsigned(row.status)
          <<",\"request_hex\":";bytes(o,row.request,std::min<size_t>(row.requestSize,2));
        o<<",\"response_hex\":";bytes(o,row.response,std::min<size_t>(row.responseSize,Campaign::MaxReply));
        o<<",\"start_ms\":"<<row.startMs<<",\"end_ms\":"<<row.endMs<<",\"timeout_ms\":"<<row.timeoutMs
         <<",\"legacy_stage\":";
        quote(o,stage_name(row));
        o<<",\"interpretation\":";interpretation(o,e.scope,row);
        o<<",\"error\":";
        if(const auto* error=observation_error(e.scope,row))quote(o,error);else o<<"null";
        o<<'}';
    }
    o<<"],\"reason\":";
    if(const auto* reason=reason_name(s.reason))quote(o,reason);else o<<"null";
    o<<",\"observed_vin\":";identity(o,e,Campaign::Stage::Initial);
    o<<",\"rechecked_vin\":";identity(o,e,Campaign::Stage::Recheck);
    o<<",\"final_observed_vin\":";identity(o,e,Campaign::Stage::Readback);
    if(e.scope.operation==Scope::Operation::Clear){
        o<<",\"before_dtcs\":";dtc_snapshot(o,e,Campaign::Stage::Baseline);
        o<<",\"after_dtcs\":";dtc_snapshot(o,e,Campaign::Stage::Readback);
        o<<",\"before_readiness\":";readiness(o,e,Campaign::Stage::Baseline);
        o<<",\"after_readiness\":";readiness(o,e,Campaign::Stage::Readback);
    }
    o<<",\"independent_journal\":";
    if(replay.empty())o<<"null";else o<<replay;
    o<<"}\n";return o.str();
}
std::string baseline_report(const Campaign::Evidence& e){
    using Outcome=Campaign::Outcome;
    const auto& s=e.summary;
    if(!e.scope.valid()||s.outcome!=Outcome::Running||s.attempted||
       s.acknowledged||s.intentPersisted||s.baselinePersisted||!s.initialVin||
       e.count!=s.observations||e.count!=(e.scope.operation==Scope::Operation::Clear?7u:4u))
        throw std::invalid_argument("Complete pre-command baseline required");
    // Reconstruct admission using the same state machine, independently of
    // the supplied summary. Exporting a reference must not turn a forged
    // VIN, malformed row or moving vehicle into a complete baseline.
    Campaign::Sequence replay(e.scope);
    if(!replay.begin(0))throw std::invalid_argument("Invalid baseline scope");
    uint32_t previous=0;
    for(size_t i=0;i<e.count;++i){
        const auto& row=e.rows[i];
        const auto next=replay.next();
        if(row.stage!=next.stage||!next.size||!next.same(row.request,row.requestSize)||
           row.responseSize>Campaign::MaxReply||row.startMs<previous||row.endMs<row.startMs||
           !replay.admit(row.request,row.requestSize,row.startMs,row.timeoutMs)||
           !replay.observe(row.request,row.requestSize,row.status,row.response,row.responseSize,row.endMs)||
           replay.finished())
            throw std::invalid_argument("Invalid pre-command baseline evidence");
        previous=row.endMs;
    }
    const auto& reconstructed=replay.summary();
    if(replay.stage()!=Campaign::Stage::Persist||
       reconstructed.observations!=s.observations||reconstructed.durationMs!=s.durationMs||
       reconstructed.initialVin!=s.initialVin||reconstructed.beforeConfirmed!=s.beforeConfirmed||
       s.recheckedVin||s.finalVin||s.reason!=Campaign::Reason::None||s.nrc||
       s.afterConfirmed||s.afterPending||s.afterConfirmedEmpty||s.afterPendingEmpty)
        throw std::invalid_argument("Inconsistent pre-command baseline summary");
    Result copy{};copy.evidence=e;
    auto fields=json::parse(report(copy,"",{})).object();
    fields["schema"]=json::Value{std::string("camarodiag-j1979-native-maintenance-baseline-v1")};
    fields["outcome"]=json::Value{std::string("BASELINE_SAVED")};
    // This export is made before the independent CM/1 baseline is written.
    // It does not claim that the journal/intent or command was persisted.
    fields.erase("transport");fields.erase("local_socket_closed");fields.erase("local_serial_closed");
    return json::serialize(json::Value{std::move(fields)})+"\n";
}

}
