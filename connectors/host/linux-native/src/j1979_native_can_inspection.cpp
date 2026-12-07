#include "j1979_native_can_inspection.hpp"
#include "j1979_can.h"
#include "j1979_native_report_detail.hpp"
#include <algorithm>
#include <array>
#include <charconv>
#include <cmath>
#include <cstdlib>
#include <cstring>
#include <memory>
#include <locale>
#include <iomanip>
#include <sstream>
#include <stdexcept>

namespace cd::network::history {
namespace {
using namespace detail;
struct Recorded {
    Bytes request;
    std::optional<Bytes> response;
    std::string status,detail;
    std::uint32_t duration{};
};
Recorded parse_step(const Value& v){
    Recorded out{};
    out.request=bytes(v.at("request_hex"),3);
    require(j1979_can_allowed_read(out.request.data(),out.request.size()),"Non-read request in native report");
    const auto& r=v.at("response_hex");
    if(!r.null())out.response=bytes(r,J1979_CAN_MAX_PAYLOAD);
    out.status=v.at("status").string();
    require(out.status=="PASSED"||out.status=="RAW"||out.status=="NOT_TESTED"||out.status=="FAILED",
            "Invalid native observation status");
    out.detail=nullable(v.at("detail"),79);
    const auto ms=v.at("duration_ms").unsigned_integer();
    require(ms<=3600000,"Native observation duration exceeds limit");
    out.duration=static_cast<std::uint32_t>(ms);
    return out;
}
class Replay {
    std::vector<Recorded>& recorded_;
    std::vector<j1979_can_step> rows_;
    std::uint8_t empty_payload_{};
    std::size_t index_{};
    std::string declared_stop_,expected_vin_;
    j1979_can_result result_{};
    bool declared_cancelled_{};
    bool cross_host_positive_only_{};
    enum class Role {member,inventory,initial_vin,final_vin,freeze_trigger};
    void stop(std::string_view reason){if(!result_.stop_reason[0])set(result_.stop_reason,reason);}
    bool stopped()const{return result_.stop_reason[0]!=0;}
    bool raw(const j1979_can_step* s)const{return s&&std::string_view(s->status)=="RAW";}
    void positive_vin(j1979_can_step& s,bool final){
        bool valid=false;
        if(s.response_size==20&&s.response[2]==1){
            auto* target=final?result_.final_vin:result_.observed_vin;
            std::memcpy(target,s.response+3,17);target[17]=0;
            valid=j1979_can_valid_vin(target);
            if(!valid)std::memset(target,0,18);
        }
        if(final)result_.final_vin_valid=valid;else result_.vin_valid=valid;
        if(valid)set(s.status,"PASSED");
        else if(!final){set(s.status,"FAILED");set(s.detail,"INVALID_VIN_RECORD");}
    }
    void apply_role(j1979_can_step& s,Role role){
        if(!raw(&s))return;
        switch(role){
        case Role::initial_vin:positive_vin(s,false);break;
        case Role::final_vin:positive_vin(s,true);break;
        case Role::freeze_trigger:
            if(s.response_size==5){
                result_.freeze_trigger_verified=true;
                result_.freeze_present=s.response[3]!=0||s.response[4]!=0;
                set(s.status,"PASSED");
            }else{set(s.status,"FAILED");set(s.detail,"INVALID_FREEZE_TRIGGER");}
            break;
        case Role::inventory:
            if(s.response_size!=s.request_size+4u||
                (s.request[1]==0xe0&&(s.response[s.response_size-1]&1))){
                set(s.status,"FAILED");set(s.detail,"INVALID_SUPPORT_BITMAP");
            }else set(s.status,"PASSED");
            break;
        case Role::member:break;
        }
    }
    void classify(j1979_can_step& s,const Recorded& source,Role role){
        const std::string_view detail=source.detail;
        set(s.status,"NOT_TESTED");
        if(detail=="LATE_RESPONSE"||detail=="CONTEXT_CHANGED"){
            set(s.detail,detail);stop(detail=="LATE_RESPONSE"?"BUDGET_EXHAUSTED":"CONTEXT_CHANGED");
        }else if(detail=="TRANSPORT_ERROR"||detail=="UNBOUNDED_TRANSPORT_REPLY"){
            require(!source.response,"Transport failure must not contain response payload");
            set(s.status,"FAILED");set(s.detail,detail);stop("TRANSPORT_ERROR");
        }else if(detail=="EXCHANGE_DEADLINE_EXCEEDED"){
            // A bounded reply can be retained as evidence, but must never
            // become a positive observation after a transport deadline.
            set(s.status,"FAILED");set(s.detail,detail);stop("TRANSPORT_ERROR");
        }else if(detail=="TIMEOUT"){
            require(!source.response,"Timed out native request must not contain response");
            set(s.detail,"TIMEOUT");
        }else if(!source.response&&detail.empty()&&declared_stop_=="MEMORY_EXHAUSTED"){
            stop("MEMORY_EXHAUSTED");
        }else{
            require(source.response.has_value(),"Missing native response or transport outcome");
            const bool classified=j1979_can_classify_read(s.request,s.request_size,s.response,s.response_size,&s);
            // The acquisition engine terminates on contradictory selected
            // Mode 06 records, but retains the complete offending payload.
            // Other malformed records keep their historical nonterminal path.
            if(!classified&&std::string_view(s.detail)=="INVALID_MODE06_SELECTED_DATA")
                stop(s.detail);
            apply_role(s,role);
        }
        if(cross_host_positive_only_){
            require((source.status=="PASSED"||source.status=="RAW")&&
                (std::string_view(s.status)=="PASSED"||std::string_view(s.status)=="RAW"),
                "Cross-host exchange must independently decode as positive");
        }else require(source.status==s.status&&source.detail==s.detail,"Native status or detail differs from raw reply");
    }
    j1979_can_step* read(Bytes q,Role role=Role::member){
        if(stopped())return nullptr;
        if(index_==recorded_.size()){
            // Timing and context withdrawal outside a recorded exchange
            // cannot be reconstructed. Only these exact bounded prefix
            // causes may end the recipe before its next request.
            require(declared_stop_=="CONTEXT_CHANGED"||declared_stop_=="BUDGET_EXHAUSTED"||
                (declared_stop_=="RECORD_LIMIT"&&index_==J1979_CAN_MAX_STEPS),
                "Native report ends before next required request");
            stop(declared_stop_);return nullptr;
        }
        auto& src=recorded_[index_];
        require(src.request==q,"Unexpected native request or service order");
        auto& step=rows_[index_++];
        step.request_size=static_cast<std::uint8_t>(q.size());
        std::copy(q.begin(),q.end(),step.request);
        if(src.response){
            // Borrow the owned mutable replay buffer; no cast or transfer of ownership.
            step.response=src.response->empty()?&empty_payload_:src.response->data();
            step.response_size=src.response->size();
        }
        step.duration_ms=src.duration;
        classify(step,src,role);return &step;
    }
    void inventory(unsigned mode,bool members){
        if(stopped())return;
        const auto req=[&](unsigned id){
            Bytes q{static_cast<std::uint8_t>(mode),static_cast<std::uint8_t>(id)};
            if(mode==2)q.push_back(0);
            return q;
        };
        bool complete=false;
        for(unsigned base=0;base<=0xe0&&!stopped();base+=32){
            const auto* row=read(req(base),Role::inventory);
            if(!row||std::string_view(row->status)!="PASSED")break;
            const auto* data=row->response+row->request_size;
            for(unsigned i=0;i<31;++i)if(data[i/8]&(0x80u>>(i%8))){
                result_.advertised[mode][base+i+1]=1;++result_.advertised_count[mode];
            }
            if(!(data[3]&1)){complete=true;break;}
        }
        result_.inventory_state[mode]=complete?1:2;
        if(!complete||!members)return;
        for(unsigned id=1;id<=255&&!stopped();++id)
            if(result_.advertised[mode][id]&&id%32!=0&&!(mode==9&&id==2))read(req(id));
    }
public:
    Replay(std::vector<Recorded>& rows,std::string stop_reason,std::string expected,bool cancelled,
           bool cross_host_positive_only=false):
        recorded_(rows),rows_(std::max<std::size_t>(1,rows.size())),
        declared_stop_(std::move(stop_reason)),expected_vin_(std::move(expected)),declared_cancelled_(cancelled),
        cross_host_positive_only_(cross_host_positive_only){
        result_.steps=rows_.data();
        set(result_.vin_match,expected_vin_.empty()?"NOT_REQUESTED":"UNVERIFIED");
        set(result_.final_vin_match,"NOT_TESTED");
    }
    const j1979_can_result& run(std::uint64_t duration){
        read({9,2},Role::initial_vin);
        if(!result_.vin_valid)stop("VIN_UNVERIFIED");
        else if(!expected_vin_.empty()){
            if(result_.observed_vin==expected_vin_)set(result_.vin_match,"MATCH");
            else{set(result_.vin_match,"MISMATCH");stop("VIN_MISMATCH");}
        }
        for(auto mode:{3,7,10})read({static_cast<std::uint8_t>(mode)});
        inventory(1,true);
        read({2,2,0},Role::freeze_trigger);
        if(result_.freeze_present)inventory(2,true);
        inventory(6,true);inventory(8,false);inventory(9,true);
        if(!stopped()&&result_.vin_valid){
            auto* s=read({9,2},Role::final_vin);
            result_.final_vin_checked=s!=nullptr;
            if(!result_.final_vin_valid){
                set(result_.final_vin_match,"UNVERIFIED");stop("FINAL_VIN_UNVERIFIED");
            }else if(std::strcmp(result_.final_vin,result_.observed_vin)!=0||
                (!expected_vin_.empty()&&result_.final_vin!=expected_vin_)){
                set(result_.final_vin_match,"MISMATCH");stop("VIN_CHANGED");
            }else set(result_.final_vin_match,"MATCH");
        }
        require(index_==recorded_.size(),"Native exchanges after terminal campaign state");
        for(std::size_t i=0;i<index_;++i){
            const auto& s=rows_[i];const std::string_view state=s.status;
            if(state=="FAILED")++result_.failed_responses;
            else if(state=="NOT_TESTED"){
                if(std::string_view(s.detail).starts_with("NRC_"))++result_.negative_responses;
                else ++result_.timeout_responses;
            }
        }
        if(!stopped()&&(result_.inventory_state[1]!=1||
            (result_.freeze_present&&result_.inventory_state[2]!=1)||
            result_.inventory_state[6]!=1||result_.inventory_state[8]!=1||result_.inventory_state[9]!=1))
            stop("INVENTORY_INCOMPLETE");
        if(!stopped()&&!result_.freeze_trigger_verified)stop("FREEZE_TRIGGER_UNVERIFIED");
        if(!stopped()&&(result_.negative_responses||result_.timeout_responses||result_.failed_responses))
            stop("OBSERVATION_INCOMPLETE");
        // A host close failure can turn a fully traversed scan into a
        // failure without deleting its observations. It cannot explain
        // missing requests, an earlier stop or the absence of a final VIN.
        if(declared_stop_=="TRANSPORT_CLOSE_ERROR"){
            require(!stopped()&&result_.final_vin_valid,"Close error requires a complete scan sequence");
            j1979_can_note_transport_close_failure(&result_);
        }
        require(declared_stop_==result_.stop_reason,"Native stop reason differs from replay");
        result_.step_count=index_;result_.duration_ms=duration;
        // The local signal itself is host metadata, not replay-proven.
        // It may accompany an observed context withdrawal only.
        require(!declared_cancelled_||declared_stop_=="CONTEXT_CHANGED","Invalid cancellation claim");
        result_.cancelled=declared_cancelled_;
        result_.completed=!stopped()&&result_.final_vin_valid;
        return result_;
    }
};
std::string serialize(const j1979_can_plan& plan,const j1979_can_result& result,
                      const std::string& interface,const std::string& transport){
    char* buffer=nullptr;std::size_t count=0;
    auto* stream=open_memstream(&buffer,&count);
    if(!stream)throw std::runtime_error("Cannot allocate native report replay");
    const bool ok=j1979_can_write_json_transport(stream,&plan,&result,interface.c_str(),transport.c_str());
    const bool closed=fclose(stream)==0;
    const std::unique_ptr<char,decltype(&std::free)> owned(buffer,&std::free);
    require(ok&&closed&&buffer&&count&&count<=32u*1024u*1024u,"Native report serialization failed");
    return std::string(buffer,count);
}
}
namespace {
NativeInspection inspect_plan(const Value& root,Pair pair,std::string_view expected_vin,bool discovery){
    no_claims(root);
    require(root.at("schema").string()=="camarodiag-functional-j1979-can-linux-c-v1"&&
        root.at("protocol").string()=="SAE-J1979","Unsupported native physical report schema");
    require(j1979_can_physical_pair(pair.tx,pair.rx)&&address(root.at("tx_can_id"))==pair.tx&&
        address(root.at("rx_can_id"))==pair.rx,"Native physical pair differs from selection");
    if(discovery){
        require(expected_vin.empty()&&root.at("declared_vin").null(),
            "Raw discovery requires a report without a declared VIN");
    }else{
        require(expected_vin.size()==17&&j1979_can_valid_vin(std::string(expected_vin).c_str())&&
            !root.at("declared_vin").null()&&root.at("declared_vin").string()==expected_vin,
            "Native VIN differs from independent scope");
    }
    const auto transport=root.at("transport").string();
    require(transport=="LINUX_SOCKETCAN_ISOTP"||(!discovery&&transport=="ELM_SERIAL_CLASSIC_ISOTP"),
        "Unsupported native report transport");
    const auto interface=root.at("interface").string();
    require(!interface.empty()&&interface.size()<=4096&&interface.find('\0')==std::string::npos,
        "Invalid native interface label");
    const auto duration=root.at("duration_ms").unsigned_integer();
    require(duration<=3600000,"Native scan duration exceeds bound");
    const auto stop=nullable(root.at("stop_reason"),39);
    require(stop!="TRANSPORT_CLOSE_ERROR"||transport=="LINUX_SOCKETCAN_ISOTP",
        "Host close error requires a SocketCAN scan");
    const auto& steps=root.at("steps").array();
    require(steps.size()<=J1979_CAN_MAX_STEPS,"Native scan observation limit");
    std::vector<Recorded> recorded;recorded.reserve(steps.size());
    std::uint64_t summed_duration=0;
    for(const auto& row:steps){recorded.push_back(parse_step(row));summed_duration+=recorded.back().duration;}
    require(summed_duration<=duration,"Native exchange durations exceed campaign duration");
    j1979_can_plan plan{};const std::string vin(expected_vin);
    plan.tx=pair.tx;plan.rx=pair.rx;plan.expected_vin=discovery?nullptr:vin.c_str();
    // A local startup failure has a scope but no recorded exchange. It is
    // replayable only as an empty, unverified outcome, never as a completed
    // campaign or as authenticated evidence of a host/transport failure.
    j1979_can_result startup{};
    const bool never_started=transport=="LINUX_SOCKETCAN_ISOTP"&&steps.empty()&&
        (stop=="TRANSPORT_UNAVAILABLE"||stop=="CAMPAIGN_FAILED");
    Replay replay(recorded,stop,vin,root.at("cancelled").boolean());
    if(never_started)j1979_can_startup_failure(&startup,!discovery,stop=="TRANSPORT_UNAVAILABLE");
    const auto& result=never_started?startup:replay.run(duration);
    auto canonical=serialize(plan,result,interface,transport);
    auto expected=json::parse_report(canonical,32u*1024u*1024u);
    // Older v1 native reports left classic InfoTypes null even when their
    // raw record was valid. Accept only that exact omission, recomputing
    // the identification in the returned canonical report. A non-null
    // supplied value must still match the wire evidence field for field.
    auto comparable=expected;
    auto& expected_rows=std::get<Value::Array>(
        std::get<Value::Object>(comparable.data).at("steps").data);
    for(std::size_t i=0;i<recorded.size();++i){
        const auto& q=recorded[i].request;
        if(q.size()!=2||q[0]!=9||(q[1]!=2&&q[1]!=4&&q[1]!=6&&q[1]!=10))continue;
        const auto& saved=steps[i].at("vehicle_info");
        if(saved.null())
            std::get<Value::Object>(expected_rows[i].data).at("vehicle_info")=Value{};
    }
    require(compare(root,comparable),
        "Native report fields or derived projections differ from replay");
    std::vector<cd::j1979::mode08::DpfObservation> dpf;
    for(const auto& row:recorded){
        const std::string_view status=row.status;
        dpf.push_back({row.request,row.response?std::span<const std::uint8_t>(*row.response):
            std::span<const std::uint8_t>{},status=="PASSED"||status=="RAW"});
    }
    return {pair,vin,transport,stop,result.completed,static_cast<unsigned>(result.step_count),
        std::move(canonical),cd::j1979::mode08::assess_dpf(dpf)};
}
}
NativeInspection inspect_native_plan(const Value& root,Pair pair,std::string_view expected_vin){
    return inspect_plan(root,pair,expected_vin,false);
}
NativeInspection inspect_native_discovery(const Value& root,Pair pair){
    return inspect_plan(root,pair,{},true);
}
NativeInspection inspect_dpf_archive(const Value& root,Pair pair,std::string_view expected_vin){
    using namespace detail;
    if(root.at("schema").string()=="camarodiag-functional-j1979-can-linux-c-v1")
        return inspect_native_plan(root,pair,expected_vin);
    no_claims(root);
    require(root.at("schema").string()=="camarodiag-functional-j1979-can-v1"&&
        root.at("protocol").string()=="SAE-J1979","Unsupported DPF archive schema");
    require(j1979_can_physical_pair(pair.tx,pair.rx)&&address(root.at("requestCanId"))==pair.tx&&
        address(root.at("responseCanId"))==pair.rx,"Windows CAN pair differs from selection");
    const auto profile=root.at("protocolNumber").unsigned_integer();
    require((pair.tx<=0x7ffu&&(profile==33||profile==35))||
        (pair.tx>0x7ffu&&(profile==34||profile==36)),"Invalid Windows CAN protocol");
    const std::string vin(expected_vin);
    require(vin.size()==17&&j1979_can_valid_vin(vin.c_str()),"Independent VIN required");
    const auto& saved=root.at("result");
    require(saved.at("completed").boolean()&&!saved.at("cancelled").boolean()&&
        saved.at("stopReason").null()&&saved.at("nativeFinalIdentityRequired").boolean()&&
        saved.at("finalVinChecked").boolean()&&saved.at("declaredVin").string()==vin&&
        saved.at("observedVin").string()==vin&&saved.at("finalVin").string()==vin&&
        !saved.at("physicalVehicleVerified").boolean(),"Complete Windows reference-VIN campaign required");
    const auto& steps=saved.at("steps").array();
    require(!steps.empty()&&steps.size()<=J1979_CAN_MAX_STEPS,"Invalid Windows archive size");
    const auto duration=saved.at("durationMs").unsigned_integer();
    require(duration<=3600000,"Windows campaign duration exceeds bound");
    std::vector<Recorded> rows;rows.reserve(steps.size());
    std::uint64_t total=0;
    for(const auto& item:steps){
        Recorded row;
        row.request=bytes(item.at("requestHex"),3);
        require(j1979_can_allowed_read(row.request.data(),row.request.size()),"Non-read Windows archive request");
        row.status=item.at("status").string();
        require((row.status=="PASSED"||row.status=="RAW")&&!item.at("responseHex").null(),
            "Cross-host import requires positive observations");
        row.response=bytes(item.at("responseHex"),J1979_CAN_MAX_PAYLOAD);
        const auto ms=item.at("durationMs").unsigned_integer();
        require(ms<=3600000,"Windows exchange duration exceeds bound");
        row.duration=static_cast<std::uint32_t>(ms);
        total+=ms;rows.push_back(std::move(row));
    }
    require(total<=duration,"Windows exchange durations exceed campaign duration");
    Replay replay(rows,{},vin,false,true);
    const auto& result=replay.run(duration);
    require(result.completed&&result.final_vin_valid&&result.vin_valid,"Incomplete Windows archive replay");
    j1979_can_plan plan{};plan.tx=pair.tx;plan.rx=pair.rx;plan.expected_vin=vin.c_str();
    // Internal canonical reconstruction for comparison only. Never return
    // this as an independently verified Linux acquisition report.
    auto canonical=serialize(plan,result,"cross-host-replay","LINUX_SOCKETCAN_ISOTP");
    std::vector<cd::j1979::mode08::DpfObservation> dpf;
    for(const auto& row:rows)
        dpf.push_back({row.request,std::span<const std::uint8_t>(*row.response),true});
    NativeInspection inspection{pair,vin,"WINDOWS_J2534_ARCHIVE",{},true,
        static_cast<unsigned>(result.step_count),std::move(canonical),cd::j1979::mode08::assess_dpf(dpf)};
    inspection.source_schema="camarodiag-functional-j1979-can-v1";
    inspection.declared_protocol=static_cast<unsigned>(profile);
    return inspection;
}
std::string native_dpf_report(const NativeInspection& r){
    const auto& d=r.dpf;
    std::ostringstream out;
    out.imbue(std::locale::classic());
    out<<"{\"schema\":\"camarodiag-j1979-dpf-assessment-v1\","
        "\"verification_scope\":\"HISTORICAL_OBSERVATIONS_ONLY\","
        "\"declared_vin\":"<<(r.vin.empty()?"null":json::quote(r.vin))
        <<",\"request_can_id\":"<<r.pair.tx<<",\"response_can_id\":"<<r.pair.rx
        <<",\"source_schema\":"<<json::quote(r.source_schema)
        <<",\"serialized_projections_verified\":"<<(r.source_schema=="camarodiag-functional-j1979-can-linux-c-v1"?"true":"false")
        <<",\"declared_protocol\":"<<(r.declared_protocol?std::to_string(*r.declared_protocol):"null")
        <<",\"source_completed\":"<<(r.completed?"true":"false")
        <<",\"source_stop_reason\":"<<(r.stop_reason.empty()?"null":json::quote(r.stop_reason))
        <<",\"source_steps\":"<<r.steps
        <<",\"independent_plan_replay\":"<<(r.steps?"true":"false")
        <<",\"physical_vehicle_verified\":false,\"transport_provenance_verified\":false,"
          "\"activation_authorized\":false,\"regeneration_completion_verified\":false,"
          "\"support\":"<<json::quote(d.support)
        <<",\"fuel_type_encoded\":";
    if(d.fuel_type)out<<*d.fuel_type;else out<<"null";
    out<<",\"regeneration\":"<<json::quote(d.regeneration)
        <<",\"regeneration_type\":"<<json::quote(d.regeneration_type)
        <<",\"speed_kmh\":";
    if(d.speed_kmh)out<<*d.speed_kmh;else out<<"null";
    out<<",\"rpm\":";
    if(d.rpm)out<<*d.rpm;else out<<"null";
    out<<",\"measurements\":[";
    bool first=true;
    for(const auto& row:d.measurements){
        if(!first)out<<',';
        first=false;
        out<<"{\"pid\":"<<row.pid<<",\"name\":"<<json::quote(row.signal.name)
            <<",\"unit\":"<<json::quote(row.signal.unit)<<",\"raw_encoded\":"<<row.signal.raw
            <<",\"number\":";
        if(row.signal.number)out<<std::setprecision(15)<<*row.signal.number;else out<<"null";
        out<<'}';
    }
    out<<"],\"reason\":"<<json::quote(d.reason())<<"}";
    return out.str();
}
std::string native_dpf_comparison(const NativeInspection& first,const NativeInspection& second){
    if(first.vin.empty()||first.vin!=second.vin||first.pair.tx!=second.pair.tx||
        first.pair.rx!=second.pair.rx)
        throw std::invalid_argument("Two reports with the same independent VIN and CAN pair required");
    if(first.declared_protocol&&second.declared_protocol&&first.declared_protocol!=second.declared_protocol)
        throw std::invalid_argument("Declared CAN protocols differ");
    // Disregard file formatting, timing and interface metadata when detecting
    // a duplicate capture, including re-exports from a different host.
    const auto exchanges=[](const NativeInspection& source){
        const auto parsed=json::parse_report(source.canonical,32u*1024u*1024u);
        std::vector<std::pair<std::string,std::optional<std::string>>> result;
        for(const auto& row:parsed.at("steps").array()){
            const auto& response=row.at("response_hex");
            result.emplace_back(row.at("request_hex").string(),
                response.null()?std::nullopt:std::optional<std::string>{response.string()});
        }
        return result;
    };
    if(exchanges(first)==exchanges(second))
        throw std::invalid_argument("Two distinct sets of replayed exchanges required");
    const auto state=first.completed&&second.completed&&first.steps&&second.steps?
        cd::j1979::mode08::compare_dpf_state(first.dpf,second.dpf):"INSUFFICIENT_EVIDENCE";
    return "{\"schema\":\"camarodiag-j1979-dpf-comparison-v1\","
        "\"verification_scope\":\"ORDERED_HISTORICAL_OBSERVATIONS_ONLY\","
        "\"chronology_verified\":false,\"physical_vehicle_verified\":false,"
        "\"activation_authorized\":false,\"regeneration_completion_verified\":false,"
        "\"command_causality_verified\":false,\"can_rate_verified\":false,"
        "\"transport_provenance_verified\":false,\"both_can_rates_declared\":"+
        std::string(first.declared_protocol&&second.declared_protocol?"true":"false")+
        ",\"state_change\":"+json::quote(state)+
        ",\"first\":"+native_dpf_report(first)+",\"second\":"+native_dpf_report(second)+"}";
}
std::string native_plan_report(const NativeInspection& r){
    std::ostringstream out;
    out<<"{\"schema\":\"camarodiag-j1979-native-can-plan-inspection-v1\","
        "\"consistent\":true,\"verification_scope\":"
        <<json::quote(r.steps?"NATIVE_SEQUENCE_AND_SERIALIZED_PROJECTIONS":"UNVERIFIED_EMPTY_STARTUP_OUTCOME")
        <<",\"independent_plan_replay\":"<<(r.steps?"true":"false")
        <<",\"shared_application_decoder\":"<<(r.steps?"true":"false")<<","
        "\"physical_vehicle_verified\":false,\"authenticated\":false,"
        "\"transport_provenance_verified\":false,\"timing_provenance_verified\":false,"
        "\"permits_programming\":false,\"replayed_report\":"<<r.canonical<<"}";
    return out.str();
}
}
