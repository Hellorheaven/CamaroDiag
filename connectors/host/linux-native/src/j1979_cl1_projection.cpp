#include "j1979_live_projection_detail.hpp"
#include "cl1.h"
#include "j1979_native_report_detail.hpp"
#include <algorithm>
#include <chrono>
#include <optional>
#include <array>
#include <stdexcept>
#include <string>

namespace cd::network::history {
namespace {
using json::Value;
using Object=Value::Object;
using Array=Value::Array;
using Bytes=std::span<const std::uint8_t>;
void require(bool b,const char* reason){if(!b)throw std::invalid_argument(reason);}
Value number(std::uint64_t n){return Value{json::Integer{std::to_string(n)}};}
Value text(std::string_view s){return Value{std::string(s)};}
Value object(Object o){return Value{std::move(o)};}
std::string hex(Bytes bytes){
    constexpr char digits[]="0123456789ABCDEF";
    std::string out;out.reserve(bytes.size()*2);
    for(auto b:bytes){out+=digits[b>>4];out+=digits[b&15];}
    return out;
}
std::string address(std::uint32_t n){
    constexpr char digits[]="0123456789ABCDEF";
    std::string out;
    do{out.insert(out.begin(),digits[n&15]);n>>=4;}while(n);
    return out;
}
unsigned u16(Bytes b,std::size_t at){
    return unsigned(b[at])|(unsigned(b[at+1])<<8);
}
std::uint32_t u32(Bytes b,std::size_t at){
    return std::uint32_t(b[at])|(std::uint32_t(b[at+1])<<8)|
        (std::uint32_t(b[at+2])<<16)|(std::uint32_t(b[at+3])<<24);
}
std::string_view phase(unsigned n){
    switch(n){
    case 1:return "INITIAL_VIN";
    case 2:return "INVENTORY";
    case 3:return "PERIODIC_VIN";
    case 4:return "SAMPLE";
    case 5:return "FINAL_VIN";
    default:throw std::invalid_argument("Invalid CL/1 phase");
    }
}
std::string_view status(unsigned n,bool accepted){
    if(!accepted)return "FAILED";
    switch(n){
    case 1:return "PASSED";
    case 2:return "RAW";
    case 3:return "NEGATIVE";
    case 4:return "TIMEOUT";
    default:throw std::invalid_argument("Invalid CL/1 observation state");
    }
}
std::string_view stop(unsigned n){
    switch(n){
    case 0:return "";
    case 2:return "BUDGET_EXHAUSTED";
    case 3:return "CANCELLED";
    case 4:return "TRANSPORT_ERROR";
    case 5:return "VIN_UNVERIFIED";
    case 6:return "VIN_MISMATCH";
    case 7:return "INVENTORY_INCOMPLETE";
    case 8:return "INCOMPLETE_SAMPLES";
    case 11:return "CAPACITY_LIMIT";
    default:throw std::invalid_argument("Invalid CL/1 terminal reason");
    }
}
Value observation(Bytes body){
    require(body.size()>=CL1_EVENT_SIZE,"Truncated CL/1 event");
    const auto response=body.subspan(CL1_EVENT_SIZE);
    const auto request=body.subspan(24,2);
    const bool accepted=body[2]==1;
    const auto state=status(body[1],accepted);
    const unsigned start=u32(body,8),end=u32(body,12);
    require(end>=start&&u16(body,18)==response.size(),"CL/1 event shape changed");
    Value detail;
    if(!accepted)detail=text("REJECTED_BY_RECORDER");
    else if(state=="NEGATIVE")detail=text("NRC_"+hex(response.last(1)));
    return object({{"phase",text(phase(body[0]))},{"status",text(state)},
        {"cycle",number(u16(body,4))},{"request_hex",text(hex(request))},
        {"response_hex",response.empty()?Value{}:text(hex(response))},
        {"started_elapsed_ms",number(start)},{"elapsed_ms",number(end)},
        {"duration_ms",number(end-start)},{"detail",std::move(detail)}});
}
}
namespace {
Value boolean(bool value){return Value{value};}
bool digest_valid(std::string_view value){
    return value.size()==64&&std::all_of(value.begin(),value.end(),[](char c){
        return (c>='0'&&c<='9')||(c>='a'&&c<='f');
    });
}
Value portable_observation(Bytes body){
    require(body.size()>=CL1_EVENT_SIZE,"Truncated prefix observation");
    const auto response=body.subspan(CL1_EVENT_SIZE);
    const unsigned start=u32(body,8),end=u32(body,12);
    require(end>=start&&u16(body,18)==response.size(),"Invalid prefix observation shape");
    // The full replay has already checked accepted/rejected wire state.
    constexpr std::array<std::string_view,6> states{"","PASSED","RAW","NEGATIVE","TIMEOUT","FAILED"};
    require(body[1]>=1&&body[1]<=5,"Invalid recorded observation state");
    const bool sample=body[0]==4;
    return object({{"phase",text(phase(body[0]))},{"status",text(states[body[1]])},
        {"accepted",boolean(body[2]==1)},{"cycle",sample?number(u16(body,4)):Value{}},
        {"pid",sample?number(body[6]):Value{}},{"started_elapsed_ms",number(start)},
        {"elapsed_ms",number(end)},{"duration_ms",number(end-start)},
        {"exchange_duration_ms",number(u32(body,20))},{"timeout_ms",number(u16(body,16))},
        {"request_hex",text(hex(body.subspan(24,2)))},
        {"response_hex",response.empty()?Value{}:text(hex(response))}});
}
}
namespace {
struct PortableRows { Value profile;Array observations,samples; };
Value portable_profile(const cl1_plan& plan){
    Array pids;
    for(unsigned i=0;i<plan.pid_count;++i)pids.push_back(number(plan.pids[i]));
    return object({{"request_can_id",text(address(plan.tx))},
        {"response_can_id",text(address(plan.rx))},{"extended",boolean(plan.extended)},
        {"expected_vin",text(plan.vin)},{"selected_pids",Value{std::move(pids)}},
        {"requested_cycles",number(plan.cycles)},{"interval_ms",number(plan.interval_ms)},
        {"budget_ms",number(plan.budget_ms)},{"raw_only",boolean(true)}});
}
PortableRows portable_rows(Bytes capture,const cl1_result& replay,bool terminal){
    Array observations,samples;
    observations.reserve(replay.steps);samples.reserve(replay.samples);
    require(replay.last_complete_offset<=capture.size()&&replay.records>=1&&replay.steps<=CL1_MAX_STEPS,
        "Invalid complete record boundary or count");
    const auto complete=capture.first(replay.last_complete_offset);
    std::size_t count=0;
    bool saw_terminal=false;
    for(std::size_t at=0;at<complete.size();){
        require(complete.size()-at>=12,"Truncated complete CL/1 record");
        const auto h=complete.subspan(at,8);
        const auto size=u16(h,6);
        require(size>=1&&size<=CL1_MAX_BODY&&size<=complete.size()-at-12,
            "CL/1 record exceeds complete boundary");
        if(h[3]==2){
            const auto body=complete.subspan(at+8,size);
            auto row=portable_observation(body);
            if(body[0]==4&&body[2]==1)
                samples.push_back(object({{"cycle",row.at("cycle")},{"pid",row.at("pid")},
                    {"elapsed_ms",row.at("elapsed_ms")},{"status",row.at("status")},
                    {"response_hex",row.at("response_hex")}}));
            observations.push_back(std::move(row));
        }else if(h[3]==3){
            require(terminal&&!saw_terminal&&at+size+12==complete.size(),"Unexpected portable terminal");
            saw_terminal=true;
        }else require(h[3]==1&&count==0,"Unexpected portable CL/1 record");
        at+=size+12;++count;
    }
    require(saw_terminal==terminal&&count==replay.records&&observations.size()==replay.steps&&
        samples.size()==replay.samples,"Portable CL/1 evidence counters differ from replay");
    return {portable_profile(replay.plan),std::move(observations),std::move(samples)};
}
}

json::Value portable_cl1_prefix(Bytes capture,std::string_view independent_vin,std::string_view digest){
    require(digest_valid(digest),"Independent CL/1 digest required");
    const std::string vin(independent_vin);
    require(vin.size()==17&&vin.find('\0')==std::string::npos,"Independent CL/1 VIN required");
    cl1_result replay{};
    std::array<char,256> failure{};
    if(cl1_inspect_prefix(capture.data(),capture.size(),vin.c_str(),&replay,failure.data(),failure.size())!=0)
        throw std::invalid_argument(failure.data());
    require(replay.prefix_integrity_verified&&!replay.terminal_present&&!replay.capture_integrity_verified&&
        !replay.completed&&replay.last_complete_offset<=capture.size(),"Interrupted CL/1 required");
    auto rows=portable_rows(capture,replay,false);
    return object({
        {"schema",text("camarodiag-j1979-native-live-prefix-v1")},
        {"protocol",text("SAE-J1979")},{"source",text("OFFLINE_CL1_PREFIX")},
        {"profile",std::move(rows.profile)},
        {"initial_identity_verified_in_prefix",boolean(replay.initial_vin)},
        {"final_identity_observed_in_prefix",boolean(replay.final_vin)},
        {"complete_observations",number(replay.steps)},{"last_elapsed_ms",number(replay.duration_ms)},
        {"raw_bytes",number(replay.raw_bytes)},{"completed_cycles_in_prefix",number(replay.completed_cycles)},
        {"raw_samples_in_prefix",number(replay.raw_samples)},{"negative_samples_in_prefix",number(replay.negative_samples)},
        {"timeout_samples_in_prefix",number(replay.timeout_samples)},
        {"observations",Value{std::move(rows.observations)}},{"samples",Value{std::move(rows.samples)}},
        {"prefix_integrity_verified",boolean(true)},{"capture_integrity_verified",boolean(false)},
        {"execution_completed",boolean(false)},{"terminal_present",boolean(false)},
        {"expected_vin_independently_supplied",boolean(true)},{"complete_records",number(replay.records)},
        {"last_complete_offset",number(replay.last_complete_offset)},
        {"discarded_tail_bytes",number(replay.discarded_tail_bytes)},{"interruption",text(replay.interruption)},
        {"physical_vehicle_verified",boolean(false)},{"hardware_provenance_verified",boolean(false)},
        {"evidence_authenticated",boolean(false)},{"permits_programming",boolean(false)},
        {"capture_sha256",text(digest)}});
}
json::Value verify_portable_cl1_prefix(Bytes capture,std::string_view vin,std::string_view capture_digest,
    const json::Value& saved,std::string_view report_digest){
    require(digest_valid(report_digest)&&report_digest!=capture_digest,"Distinct prefix report digest required");
    const auto expected=portable_cl1_prefix(capture,vin,capture_digest);
    detail::no_claims(saved);
    require(detail::compare(saved,expected),"Saved CL/1 prefix differs from original replay");
    return object({{"schema",text("camarodiag-j1979-native-live-prefix-verification-v1")},
        {"consistent",boolean(true)},{"prefix_integrity_verified",boolean(true)},
        {"capture_integrity_verified",boolean(false)},{"execution_completed",boolean(false)},
        {"terminal_present",boolean(false)},{"physical_vehicle_verified",boolean(false)},
        {"hardware_provenance_verified",boolean(false)},{"evidence_authenticated",boolean(false)},
        {"permits_programming",boolean(false)},{"capture_sha256",text(capture_digest)},
        {"report_sha256",text(report_digest)},{"complete_records",expected.at("complete_records")},
        {"discarded_tail_bytes",expected.at("discarded_tail_bytes")}});
}

namespace {
Value portable_stop(unsigned code){
    constexpr std::array<std::string_view,12> stops{"","INVALID_SCOPE","BUDGET_EXHAUSTED","CONTEXT_CHANGED",
        "TRANSPORT_ERROR","VIN_UNVERIFIED","VIN_MISMATCH","SELECTED_PID_NOT_VERIFIED",
        "SELECTED_RAW_PID_NO_RESPONSE","SINK_STOPPED","INVALID_SEQUENCE","EVIDENCE_LIMIT"};
    require(code<stops.size(),"Invalid portable CL/1 stop code");
    return code?text(stops[code]):Value{};
}
bool metadata_text(const Value& value,std::size_t max){
    const auto& s=value.string();
    return !s.empty()&&s.size()<=max&&std::none_of(s.begin(),s.end(),[](unsigned char c){
        return c<32||c==127;
    });
}
// Normalize declared UTC timestamps without treating them as recorded ECU time.
// Both ISO forms emitted by the historical Python/Kotlin and C# hosts are accepted.
std::pair<std::chrono::sys_seconds,std::uint32_t> metadata_utc(const Value& value){
    const auto& s=value.string();
    require(s.size()>=20&&s.size()<=64&&s[4]=='-'&&s[7]=='-'&&s[10]=='T'&&s[13]==':'&&s[16]==':',
        "Invalid CL/1 declared UTC time");
    auto digits=[&](std::size_t pos,std::size_t len){
        unsigned n=0;
        require(pos+len<=s.size(),"Incomplete UTC field");
        for(std::size_t i=pos;i<pos+len;++i){
            require(s[i]>='0'&&s[i]<='9',"Nondecimal UTC field");
            n=n*10+static_cast<unsigned>(s[i]-'0');
        }
        return n;
    };
    const std::chrono::year_month_day day{std::chrono::year(static_cast<int>(digits(0,4))),
        std::chrono::month(digits(5,2)),std::chrono::day(digits(8,2))};
    const auto hours=digits(11,2),minutes=digits(14,2),seconds=digits(17,2);
    require(day.ok()&&int(day.year())>=1&&hours<24&&minutes<60&&seconds<60,"Invalid declared UTC calendar time");
    std::size_t at=19;
    std::uint32_t fractional=0;
    if(s[at]=='.'){
        ++at;std::size_t count=0;
        while(at<s.size()&&s[at]>='0'&&s[at]<='9'){
            require(count<9,"Too many declared UTC fractional digits");
            fractional=fractional*10+static_cast<unsigned>(s[at++]-'0');++count;
        }
        require(count>0,"Missing fractional seconds");
        for(;count<9;++count)fractional*=10;
    }
    require(s.substr(at)=="Z"||s.substr(at)=="+00:00","UTC declaration required");
    return {std::chrono::sys_days(day)+std::chrono::hours(hours)+std::chrono::minutes(minutes)+
        std::chrono::seconds(seconds),fractional};
}
}
json::Value portable_cl1_complete(Bytes capture,std::string_view independent_vin,std::string_view digest,bool retain_failure){
    require(digest_valid(digest),"Independent CL/1 digest required");
    const std::string vin(independent_vin);
    require(vin.size()==17&&vin.find('\0')==std::string::npos,"Independent CL/1 VIN required");
    cl1_result replay{};std::array<char,256> failure{};
    if(cl1_inspect_complete(capture.data(),capture.size(),vin.c_str(),&replay,failure.data(),failure.size())!=0){
        // The historical inspect action exported an error-only receipt when
        // the plan was known but the recording was torn or corrupted. It is
        // never a verified prefix, a measurement report or a completed scan.
        if(!retain_failure||!replay.records||!cl1_valid_plan(&replay.plan)||vin!=replay.plan.vin)
            throw std::invalid_argument(failure.data());
        return object({{"schema",text("camarodiag-functional-j1979-native-live-v1")},
            {"protocol",text("SAE-J1979")},{"source",text("OFFLINE_CL1")},{"profile",portable_profile(replay.plan)},
            {"capture_integrity_verified",boolean(false)},{"device_credential_authenticated",boolean(false)},
            {"hardware_provenance_verified",boolean(false)},{"evidence_authenticated",boolean(false)},
            {"physical_vehicle_verified",boolean(false)},{"permits_programming",boolean(false)},
            {"observations_received",number(replay.observations_received)},{"summary",Value{}},
            {"result",Value{}},{"error",text(failure.data())},{"capture_sha256",text(digest)}});
    }
    require(replay.capture_integrity_verified&&replay.terminal_present&&replay.last_complete_offset==capture.size(),
        "Valid complete terminal CL/1 required");
    auto rows=portable_rows(capture,replay,true);
    Array advertised,per_pid;
    for(unsigned pid=1;pid<256;++pid)if(replay.advertised[pid])advertised.push_back(number(pid));
    for(unsigned i=0;i<replay.plan.pid_count;++i)
        per_pid.push_back(object({{"pid",number(replay.plan.pids[i])},{"count",number(replay.raw_per_pid[i])}}));
    auto summary=object({{"stop_reason",portable_stop(replay.stop)},{"completed",boolean(replay.completed)},
        {"initial_identity_verified",boolean(replay.initial_vin)},{"final_identity_verified",boolean(replay.final_vin)},
        {"inventory_complete",boolean(replay.inventory_complete)},{"completed_cycles",number(replay.completed_cycles)},
        {"steps",number(replay.steps)},{"samples",number(replay.samples)},{"raw",number(replay.raw_samples)},
        {"negative",number(replay.negative_samples)},{"timeout",number(replay.timeout_samples)},
        {"duration_ms",number(replay.duration_ms)},{"raw_bytes",number(replay.raw_bytes)},
        {"advertised_pids",Value{std::move(advertised)}},{"raw_per_pid",Value{std::move(per_pid)}}});
    auto result=object({{"schema",text("camarodiag-j1979-live-inspection-v1")},{"verified",boolean(true)},
        {"raw_only",boolean(true)},{"declared_vin",text(vin)},
        {"channel",object({{"kind",text("can")},{"tx",number(replay.plan.tx)},{"rx",number(replay.plan.rx)}})},
        {"completed",boolean(replay.completed)},{"final_identity_verified",boolean(replay.final_vin)},
        {"samples",Value{std::move(rows.samples)}},{"observations",Value{std::move(rows.observations)}},
        {"physical_vehicle_verified",boolean(false)},{"authenticated",boolean(false)}});
    return object({{"schema",text("camarodiag-functional-j1979-native-live-v1")},
        {"protocol",text("SAE-J1979")},{"source",text("OFFLINE_CL1")},{"profile",std::move(rows.profile)},
        {"capture_integrity_verified",boolean(true)},{"device_credential_authenticated",boolean(false)},
        {"hardware_provenance_verified",boolean(false)},{"evidence_authenticated",boolean(false)},
        {"physical_vehicle_verified",boolean(false)},{"permits_programming",boolean(false)},
        {"observations_received",number(replay.steps)},{"summary",std::move(summary)},
        {"result",std::move(result)},{"error",Value{}},{"capture_sha256",text(digest)}});
}
json::Value verify_portable_cl1_complete(Bytes capture,std::string_view vin,std::string_view capture_digest,
    const json::Value& saved,std::string_view report_digest,bool retain_failure){
    require(digest_valid(report_digest)&&report_digest!=capture_digest,"Distinct full report digest required");
    const auto expected=portable_cl1_complete(capture,vin,capture_digest,retain_failure);
    const bool original_valid=expected.at("capture_integrity_verified").boolean();
    const bool original_completed=original_valid&&expected.at("summary").at("completed").boolean();
    auto candidate=saved.object();
    detail::no_claims(saved);
    const auto& source=saved.at("source").string();
    const bool live=source=="LIVE_USB_CU3";
    require(live||source=="OFFLINE_CL1","Unknown CL/1 report source");
    const bool declared=saved.at("device_credential_authenticated").boolean();
    auto optional_flag=[&](std::string_view key,bool required){
        const auto* v=saved.find(key);
        require(v||!required,"Missing live declaration");
        return v&&v->boolean();
    };
    const bool sent=optional_flag("client_proof_sent",live),cancelled=optional_flag("cancelled",live);
    // A complete original may accompany a host report marked unverified after a
    // failed or cancelled CU/3 session. That report can be consistent without
    // inheriting the independently replayed terminal's success or credential.
    const bool claimed=saved.at("capture_integrity_verified").boolean();
    const auto& host_error=saved.at("error");
    require(!sent||declared,"Client proof cannot precede declared server authentication");
    require(!claimed||original_valid,"Invalid CL/1 original cannot support integrity");
    if(!live){
        require(claimed==original_valid&&!declared&&!sent&&!cancelled&&detail::compare(host_error,expected.at("error")),
            "Offline CL/1 must retain original replay result or error");
    }else if(claimed){
        require(declared&&sent&&!cancelled&&host_error.null(),
            "Claimed live CL/1 receipt lacks host credential declaration");
    }else{
        require(saved.at("summary").null()&&saved.at("result").null()&&
            (host_error.null()||metadata_text(host_error,8192))&&
            (cancelled||!host_error.null()),
            "Failed live host requires cancellation or an explicit bounded error; verified results forbidden");
    }
    for(auto key:{"version","declared_connector","declared_ecu"})
        if(const auto* value=saved.find(key))require(metadata_text(*value,1024),"Invalid declared CL/1 metadata");
    if(const auto* v=saved.find("connection_generation"))
        require(v->unsigned_integer()>0&&v->unsigned_integer()<=0x7fffffffffffffffull,"Invalid connection generation");
    if(const auto* v=saved.find("host_elapsed_ms"))
        require(v->unsigned_integer()<=0x7fffffffffffffffull,"Invalid host duration");
    if(const auto* v=saved.find("raw_capture_name"))
        require(v->null()||metadata_text(*v,1024),"Invalid capture filename declaration");
    if(const auto* v=saved.find("observed_vin")){
        const auto observed=(claimed&&expected.at("summary").at("initial_identity_verified").boolean())?text(vin):Value{};
        require(detail::compare(*v,observed),"Observed VIN declaration differs from replay");
    }
    const auto* start=saved.find("started_at_utc");const auto* finish=saved.find("finished_at_utc");
    const auto started=start?std::optional{metadata_utc(*start)}:std::nullopt;
    const auto finished=finish?std::optional{metadata_utc(*finish)}:std::nullopt;
    if(started&&finished)require(*started<=*finished,"Declared UTC timestamps reversed");
    for(auto key:{"client_proof_sent","cancelled","host_elapsed_ms","raw_capture_name","version","declared_connector",
        "declared_ecu","connection_generation","started_at_utc","finished_at_utc","observed_vin"})candidate.erase(key);
    candidate["source"]=text("OFFLINE_CL1");
    candidate["device_credential_authenticated"]=boolean(false);
    auto normalized=expected.object();
    if(!claimed){
        normalized["capture_integrity_verified"]=boolean(false);
        normalized["summary"]=Value{};
        normalized["result"]=Value{};
        normalized["error"]=host_error;
    }
    require(detail::compare(Value{std::move(candidate)},Value{std::move(normalized)}),
        "CL/1 host report differs from original replay or its declared failure");
    return object({{"schema",text("camarodiag-j1979-native-live-verification-v1")},
        {"consistent",boolean(true)},{"verified",boolean(claimed)},
        {"execution_completed",boolean(claimed&&original_completed)},
        {"original_terminal_completed",boolean(original_completed)},
        {"host_failure_declared",boolean(live&&!claimed)},
        {"host_cancellation_declared",boolean(live&&cancelled)},
        {"capture_sha256",text(capture_digest)},{"report_sha256",text(report_digest)},
        {"expected_vin_independently_supplied",boolean(true)},
        {"declared_live_credential_authenticated",boolean(live&&declared)},
        {"credential_independently_verified",boolean(false)},{"physical_vehicle_verified",boolean(false)},
        {"hardware_provenance_verified",boolean(false)},{"permits_programming",boolean(false)},
        {"replayed",expected}});
}

Cl1RawCsv export_cl1_raw_csv(Bytes capture,std::string_view expected_vin){
    const std::string vin(expected_vin);
    require(vin.size()==17&&vin.find('\0')==std::string::npos,"Independent CL/1 VIN required");
    cl1_result state{};std::array<char,256> failure{};
    if(cl1_inspect_complete(capture.data(),capture.size(),vin.c_str(),&state,
        failure.data(),failure.size())!=0)throw std::invalid_argument(failure.data());
    require(state.capture_integrity_verified&&state.terminal_present,"Complete CL/1 receipt required");
    Cl1RawCsv out{};
    out.source_completed=state.completed;
    out.content="cycle,pid_hex,elapsed_ms,status,response_hex,request_can_id,response_can_id,vin,source_completed\r\n";
    const auto scope=","+address(state.plan.tx)+","+address(state.plan.rx)+","+vin+","+
        (state.completed?"true":"false")+"\r\n";
    constexpr std::size_t max_csv=40u*1024u*1024u;
    for(std::size_t at=0;at<capture.size();){
        require(capture.size()-at>=12,"Truncated CL/1 record");
        const auto h=capture.subspan(at,8);
        const auto size=u16(h,6);
        require(size<=capture.size()-at-12,"CL/1 record length exceeds capture");
        if(h[3]==2){
            const auto b=capture.subspan(at+8,size);
            require(b.size()>=CL1_EVENT_SIZE,"Truncated CL/1 event");
            // Match the historical decoder's sample_rows: rejected events
            // are not accepted application observations, even if bytes exist.
            if(b[0]==4&&b[2]==1){
                require(b[1]>=2&&b[1]<=4&&u16(b,18)==b.size()-CL1_EVENT_SIZE,
                    "Invalid CL/1 sample shape");
                const auto pid=hex(b.subspan(6,1));
                const auto response=hex(b.subspan(CL1_EVENT_SIZE));
                const auto row=std::to_string(u16(b,4))+","+pid+","+std::to_string(u32(b,12))+","+
                    std::string(status(b[1],true))+","+response+scope;
                require(row.size()<=max_csv-out.content.size(),"Raw CL/1 CSV byte limit");
                out.content+=row;
                ++out.samples;
            }
        }
        at+=size+12;
    }
    require(out.samples==state.samples,"CL/1 accepted sample count differs");
    return out;
}
NativeLiveProjection project_cl1_live(Bytes capture,Pair pair,std::string_view expected_vin){
    const std::string vin(expected_vin);
    require(vin.size()==17&&vin.find('\0')==std::string::npos,"Independent CL/1 VIN required");
    cl1_result state{};std::array<char,256> failure{};
    if(cl1_inspect_complete(capture.data(),capture.size(),vin.c_str(),&state,
        failure.data(),failure.size())!=0)throw std::invalid_argument(failure.data());
    require(state.capture_integrity_verified&&state.terminal_present,
        "Complete CL/1 receipt required");
    require(state.plan.tx==pair.tx&&state.plan.rx==pair.rx,
        "CL/1 capture differs from independently selected CAN pair");
    Array rows,pids;
    rows.reserve(state.steps);
    for(unsigned i=0;i<state.plan.pid_count;++i)pids.push_back(number(state.plan.pids[i]));
    // The original bytes have passed full CRC, order, plan, observation and
    // terminal replay. Still bound every slice independently for this adapter.
    for(std::size_t at=0;at<capture.size();){
        require(capture.size()-at>=12,"Truncated CL/1 record");
        const auto h=capture.subspan(at,8);
        const auto size=u16(h,6);
        require(size<=capture.size()-at-12,"CL/1 record length exceeds capture");
        if(h[3]==2)rows.push_back(observation(capture.subspan(at+8,size)));
        at+=size+12;
    }
    require(rows.size()==state.steps,"CL/1 replay observation count differs");
    const auto reason=stop(state.stop);
    const auto root=object({{"steps",Value{std::move(rows)}},
        {"selected_pids",Value{std::move(pids)}},{"requested_cycles",number(state.plan.cycles)},
        {"tx_can_id",text(address(pair.tx))},{"rx_can_id",text(address(pair.rx))},
        {"stop_reason",reason.empty()?Value{}:text(reason)}});
    LiveInspection replay{};
    replay.pair=pair;replay.vin=vin;replay.transport="OFFLINE_CL1";
    replay.stop_reason=reason;replay.cycles=state.completed_cycles;
    replay.raw_samples=static_cast<unsigned>(state.raw_samples);
    replay.missing_samples=static_cast<unsigned>(state.negative_samples+state.timeout_samples);
    replay.completed=state.completed;replay.initial_identity=state.initial_vin;
    replay.final_identity=state.final_vin;
    return projection_detail::project_replayed_rows(root,replay,vin);
}
}
