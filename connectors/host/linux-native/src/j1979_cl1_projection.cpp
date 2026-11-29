#include "j1979_live_projection_detail.hpp"
#include "cl1.h"
#include "j1979_native_report_detail.hpp"
#include <algorithm>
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
    Array observations,samples,pids;
    observations.reserve(replay.steps);
    samples.reserve(replay.samples);
    for(unsigned i=0;i<replay.plan.pid_count;++i)pids.push_back(number(replay.plan.pids[i]));
    const auto complete=capture.first(replay.last_complete_offset);
    std::size_t count=0;
    for(std::size_t at=0;at<complete.size();){
        require(complete.size()-at>=12,"Invalid complete prefix offset");
        const auto h=complete.subspan(at,8);
        const auto size=u16(h,6);
        require(size<=complete.size()-at-12,"Prefix record exceeds complete boundary");
        if(h[3]==2){
            const auto body=complete.subspan(at+8,size);
            auto row=portable_observation(body);
            if(body[0]==4&&body[2]==1){
                samples.push_back(object({{"cycle",row.at("cycle")},{"pid",row.at("pid")},
                    {"elapsed_ms",row.at("elapsed_ms")},{"status",row.at("status")},
                    {"response_hex",row.at("response_hex")}}));
            }
            observations.push_back(std::move(row));
        }else require(h[3]==1&&count==0,"Unexpected record in prefix");
        at+=size+12;++count;
    }
    require(count==replay.records&&observations.size()==replay.steps&&samples.size()==replay.samples,
        "Portable prefix counters differ from native replay");
    return object({
        {"schema",text("camarodiag-j1979-native-live-prefix-v1")},
        {"protocol",text("SAE-J1979")},{"source",text("OFFLINE_CL1_PREFIX")},
        {"profile",object({{"request_can_id",text(address(replay.plan.tx))},
            {"response_can_id",text(address(replay.plan.rx))},{"extended",boolean(replay.plan.extended)},
            {"expected_vin",text(vin)},{"selected_pids",Value{std::move(pids)}},
            {"requested_cycles",number(replay.plan.cycles)},{"interval_ms",number(replay.plan.interval_ms)},
            {"budget_ms",number(replay.plan.budget_ms)},{"raw_only",boolean(true)}})},
        {"initial_identity_verified_in_prefix",boolean(replay.initial_vin)},
        {"final_identity_observed_in_prefix",boolean(replay.final_vin)},
        {"complete_observations",number(replay.steps)},{"last_elapsed_ms",number(replay.duration_ms)},
        {"raw_bytes",number(replay.raw_bytes)},{"completed_cycles_in_prefix",number(replay.completed_cycles)},
        {"raw_samples_in_prefix",number(replay.raw_samples)},{"negative_samples_in_prefix",number(replay.negative_samples)},
        {"timeout_samples_in_prefix",number(replay.timeout_samples)},
        {"observations",Value{std::move(observations)}},{"samples",Value{std::move(samples)}},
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
