#include "j1979_historical_can_plan.hpp"
#include "j1979_policy.h"
#include "j1979_context.hpp"
#include "j1979_status.hpp"
#include "j1979_multi.hpp"
#include "j1979_vehicle_info.h"
#include "j1979_monitor_scaling.h"
#include <algorithm>
#include <charconv>
#include <map>
#include <sstream>
#include <stdexcept>
namespace cd::network::history {
namespace {
using json::Value;
void require(bool b,const char* reason){if(!b)throw std::invalid_argument(reason);}
const Value* get(const Value& v,std::string_view key){
    std::string camel;bool upper=false;
    for(char c:key){
        if(c=='_'){upper=true;continue;}
        if(upper&&c>='a'&&c<='z')c=static_cast<char>(c-'a'+'A');
        upper=false;camel+=c;
    }
    const auto* a=v.find(key);const auto* b=camel==key?nullptr:v.find(camel);
    require(!a||!b,"Ambiguous physical report field");return a?a:b;
}
const Value& field(const Value& v,std::string_view key){
    const auto* p=get(v,key);require(p,"Missing physical report field");return *p;
}
std::string text(const Value& v,std::string_view key,std::size_t max=256){
    const auto* p=get(v,key);if(!p||p->null())return {};
    const auto& s=p->string();require(s.size()<=max,"Physical report string exceeds limit");return s;
}
std::optional<std::string> vin_field(const Value& v,std::string_view key){
    const auto* p=get(v,key);if(!p||p->null())return {};
    const auto& s=p->string();require(cd_j1979_native_vin(s.data(),s.size()),"Invalid reported VIN");return s;
}
void no_claims(const Value& v){
    for(auto k:{"physical_vehicle_verified","whole_vehicle_coverage_verified","authenticated",
                "evidence_authenticated","permits_programming","permits_automatic_recovery"}){
        const auto* p=get(v,k);require(!p||!p->boolean(),"Unsupported physical proof claim");
    }
}
Bytes bytes(const Value& v,std::size_t maximum){
    const auto& s=v.string();
    require(s.size()%2==0&&s.size()<=maximum*2,"Invalid physical payload width");
    Bytes out;
    for(std::size_t i=0;i<s.size();i+=2){
        unsigned n{};
        const auto [end,ec]=std::from_chars(s.data()+i,s.data()+i+2,n,16);
        require(ec==std::errc{}&&end==s.data()+i+2&&n<=255,"Invalid physical payload hex");
        out.push_back(static_cast<std::uint8_t>(n));
    }
    return out;
}
std::string hex(std::span<const std::uint8_t> bytes){
    constexpr char digits[]="0123456789ABCDEF";
    std::string out;out.reserve(bytes.size()*2);
    for(auto b:bytes){out+=digits[b>>4];out+=digits[b&15];}
    return out;
}
enum class Shape {invalid,passed,raw,negative};
unsigned width(unsigned mode,unsigned p){
    if(mode==2&&p==2)return 2;
    if(p==1||p==0xa6)return 4;
    switch(p){
    case 0x04:case 0x05:case 0x0a:case 0x0b:case 0x0d:case 0x0e:case 0x0f:
    case 0x11:case 0x13:case 0x1d:case 0x2c:case 0x2d:case 0x2e:case 0x2f:
    case 0x30:case 0x33:case 0x45:case 0x46:case 0x47:case 0x48:case 0x49:
    case 0x4a:case 0x4b:case 0x4c:case 0x52:case 0x5a:case 0x5b:case 0x5c:
    case 0x61:case 0x62:return 1;
    case 0x0c:case 0x10:case 0x1f:case 0x21:case 0x22:case 0x23:case 0x31:
    case 0x32:case 0x3c:case 0x3d:case 0x3e:case 0x3f:case 0x42:case 0x43:
    case 0x44:case 0x4d:case 0x4e:case 0x53:case 0x54:case 0x59:case 0x5d:
    case 0x5e:case 0x63:return 2;
    default:return 0;
    }
}
Shape shape(const Bytes& q,const Bytes& r){
    if(r.empty()||q.empty())return Shape::invalid;
    if(r[0]==0x7f)return r.size()==3&&r[1]==q[0]&&r[2]&&r[2]!=0x78?Shape::negative:Shape::invalid;
    if(r[0]!=q[0]+0x40)return Shape::invalid;
    const auto mode=q[0];
    if(mode==3||mode==7||mode==10){
        return cd::j1979::valid_can_dtcs(mode,r)?Shape::passed:Shape::invalid;
    }
    if(r.size()<=q.size()||!std::equal(q.begin()+1,q.end(),r.begin()+1))return Shape::invalid;
    const auto pid=q[1];const auto n=r.size()-q.size();
    if(pid%32==0)return cd::j1979::support_page(q,r)?Shape::passed:Shape::invalid;
    if(mode==1||mode==2){
        if(cd::j1979::trim_pid(pid))return n==1&&pid<0x55?Shape::passed:n==1||n==2?Shape::raw:Shape::invalid;
        // Preserve the historical PASSED/RAW classification of valid
        // replies, but reject malformed known categorical data.
        if(mode==1&&cd::j1979::status_width(pid)&&!cd::j1979::status_record({q,r,true,true}))
            return Shape::invalid;
        if(mode==1&&pid==0x41&&!cd::j1979::drive_cycle(cd::j1979::Bytes(r).subspan(q.size()),{}))
            return Shape::invalid;
        if(mode==1&&pid==0x4f&&n!=4)return Shape::invalid;
        if(mode==1&&pid==0x50&&(n!=4||r[3]||r[4]||r[5]))return Shape::invalid;
        const auto w=width(mode,pid);
        return w?(w==n?Shape::passed:Shape::invalid):Shape::raw;
    }
    if(mode==6){
        if(r.size()<10||(r.size()-1)%9)return Shape::invalid;
        for(std::size_t i=1;i<r.size();i+=9)if(r[i]!=pid)return Shape::invalid;
        return Shape::passed;
    }
    if(mode==9){
        if(pid==2)return r.size()==20&&r[2]==1&&cd_j1979_native_vin(
            reinterpret_cast<const char*>(r.data()+3),17)?Shape::passed:Shape::invalid;
        const unsigned w=pid==4?16:pid==6?4:pid==10?20:0;
        return w?(r.size()>=3&&r[2]&&r.size()==3u+r[2]*w?Shape::passed:Shape::invalid):Shape::raw;
    }
    return Shape::invalid;
}
std::string status(Shape s){
    switch(s){
    case Shape::passed:return "PASSED";case Shape::raw:return "RAW";
    case Shape::negative:return "NEGATIVE";case Shape::invalid:return "INVALID";
    }
    return "INVALID";
}
bool positive(const Step* s){return s&&s->status=="PASSED"&&s->response.has_value();}
std::optional<std::string> observed(const Step* s){
    if(!positive(s))return {};
    const auto& r=*s->response;
    if(s->request!=Bytes{9,2}||r.size()!=20||r[2]!=1)return {};
    return std::string(r.begin()+3,r.end());
}
bool terminal(const Step& s,PlanOrder order){
    if(s.detail=="LATE_RESPONSE"||s.detail=="CANCELLED"||s.detail=="BUDGET_EXHAUSTED")return true;
    if(s.status!="FAILED")return false;
    return order==PlanOrder::android||s.detail.starts_with("TRANSPORT_ERROR")||
        s.detail=="OSError"||s.detail=="ConnectionError"||s.detail=="BrokenPipeError"||s.detail=="ConnectionResetError";
}
Step read_step(const Value& v){
    Step s{};s.request=bytes(field(v,"request_hex"),3);
    require(cd_j1979_native_read_only(s.request.data(),s.request.size()),"Mutation or invalid request in read campaign");
    const auto& r=field(v,"response_hex");if(!r.null())s.response=bytes(r,4095);
    s.status=field(v,"status").string();
    // Successful multi-record Mode 06 descriptions grow with the number
    // of actual RX records. They are presentation text, not proof.
    // Keep the 256-byte cap for failure reasons and other observations.
    std::size_t detail_limit=256;
    if(s.status=="PASSED"&&s.response&&s.request.size()==2&&s.request[0]==6&&s.request[1]%32!=0){
        const auto count=j1979_monitor_count(s.request.data(),s.response->data(),s.response->size());
        // Standard and manufacturer reference descriptions are both retained.
        detail_limit+=count*512;
    }
    if(s.response&&s.status=="PASSED"&&shape(s.request,*s.response)==Shape::passed){
        const auto& q=s.request;const auto& r=*s.response;
        // Counted DTCs and identification lists can legitimately exceed
        // the base description bound. These lengths are already correlated.
        if(q.size()==1&&(q[0]==3||q[0]==7||q[0]==10))
            detail_limit+=std::size_t(r[1])*8;
        if(q.size()==2&&q[0]==9&&(q[1]==4||q[1]==6))
            detail_limit+=std::size_t(r[2])*(q[1]==4?17:9);
    }
    if(s.response&&s.status=="RAW"&&s.request.size()==2&&s.request[0]==1&&
        shape(s.request,*s.response)==Shape::raw){
        // A single correlated multi-signal PID can contain several
        // independently formatted measurements and categorical states.
        const cd::j1979::Observation observation{s.request,*s.response,true,true};
        if(const auto multi=cd::j1979::historical_multi_signal(observation))
            detail_limit+=multi->signals.size()*128;
        if(const auto states=cd::j1979::status_record(observation))
            detail_limit+=states->states.size()*128;
    }
    s.detail=text(v,"detail",detail_limit);
    require(s.status=="PASSED"||s.status=="RAW"||s.status=="NEGATIVE"||s.status=="TIMEOUT"||
        s.status=="FAILED"||s.status=="NOT_TESTED","Unknown physical observation status");
    const auto ms=field(v,"duration_ms").unsigned_integer();
    require(ms<=600000,"Physical observation duration exceeds bound");s.duration_ms=static_cast<unsigned>(ms);
    if(s.status=="PASSED"||s.status=="RAW"||s.status=="NEGATIVE")
        require(historical_application_admitted(s),"Physical application envelope differs from status");
    if(s.status=="NOT_TESTED"&&s.detail.starts_with("NRC_"))
        require(historical_application_admitted(s),"Negative response detail differs");
    if(s.status=="TIMEOUT"||(s.status=="NOT_TESTED"&&s.detail=="TIMEOUT"))
        require(!s.response,"Timed out historical exchange contains response bytes");
    // The report may contain derived JSON fields. Do not treat those
    // as verified measurements; this module certifies only the sequence.
    return s;
}
class Replay{
    PlanInspection& out_;
    std::size_t index_{};
    bool halted_{};
    bool native_final_identity_{};
public:
    explicit Replay(PlanInspection& out,bool native_final_identity):out_(out),native_final_identity_(native_final_identity){}
    const Step* take(Bytes q){
        if(halted_)return nullptr;
        if(index_==out_.steps.size()){halted_=true;return nullptr;}
        const auto& s=out_.steps[index_++];
        require(s.request==q,"Unexpected physical request or inventory order");
        if(terminal(s,out_.order))halted_=true;
        return &s;
    }
    void inventory(std::size_t slot,const Step* cached=nullptr,bool members=true){
        auto& inv=out_.inventories.at(slot);const auto mode=inv.mode;
        const auto request=[&](unsigned pid){
            Bytes q{static_cast<std::uint8_t>(mode),static_cast<std::uint8_t>(pid)};
            if(mode==2)q.push_back(0);
            return q;
        };
        const auto read_member=[&](unsigned pid){
            if((mode==2||mode==9)&&pid==2)return;
            take(request(pid));
        };
        for(unsigned base=0;base<=0xe0&&!halted_;base+=32){
            const auto* row=base==0&&cached?cached:take(request(base));
            if(!positive(row))break;
            const auto page=cd::j1979::support_page(row->request,*row->response);
            require(page.has_value(),"Invalid support bitmap");
            ++inv.pages;inv.state="PARTIAL";
            for(unsigned i=0;i<page->count;++i){
                const auto id=page->ids[i];inv.ids.push_back(id);
                if(out_.order==PlanOrder::android&&members)read_member(id);
            }
            if(!page->next){inv.state="COMPLETE";break;}
        }
        if(out_.order==PlanOrder::historical&&members)for(auto pid:inv.ids)read_member(pid);
    }
    void run(){
        const Step* initial=nullptr;
        if(out_.order==PlanOrder::android){
            initial=take({1,0});if(!positive(initial))halted_=true;
        }
        out_.initial_vin=observed(take({9,2}));
        if((out_.declared_vin&&out_.initial_vin!=out_.declared_vin)||
            (native_final_identity_&&!out_.initial_vin))halted_=true;
        for(auto mode:{3,7,10})take({static_cast<std::uint8_t>(mode)});
        inventory(0,initial);
        const auto* trigger=take({2,2,0});
        if(positive(trigger)){
            const auto decoded=cd::j1979::freeze_trigger(trigger->request,*trigger->response);
            require(decoded.has_value(),"Invalid freeze trigger");
            out_.freeze_trigger_verified=true;out_.freeze_present=decoded->present;
            if(out_.freeze_present)inventory(1);
            else out_.inventories[1].state="NOT_APPLICABLE";
        }
        inventory(2);inventory(3,nullptr,false);inventory(4);
        if(out_.order==PlanOrder::android||native_final_identity_){
            out_.final_vin=observed(take({9,2}));
            if((out_.declared_vin&&out_.final_vin!=out_.declared_vin)||
                (native_final_identity_&&(!out_.final_vin||out_.final_vin!=out_.initial_vin)))halted_=true;
        }
        require(index_==out_.steps.size(),"Read operations recorded after plan halted");
        out_.sequence_exhausted=!halted_;
        require(!out_.completed||out_.sequence_exhausted,"Incomplete physical plan claimed complete");
    }
};
// Historical reports use completion to describe traversal, not universal
// service success. Recheck their own metadata without imposing the newer
// native completion policy or pretending old values were identity verified.
void verify_historical_metadata(const Value& body,PlanInspection& p){
    if(p.order!=PlanOrder::historical)return;
    const auto checked=[&](std::string_view key,auto verify){
        if(const auto* value=get(body,key)){
            verify(*value);
            ++p.historical_metadata_fields_checked;
        }
    };
    checked("vin_match",[&](const Value& value){
        const auto expected=!p.declared_vin?"NOT_REQUESTED":!p.initial_vin?"UNVERIFIED":
            p.declared_vin==p.initial_vin?"MATCH":"MISMATCH";
        require(value.string()==expected,"Historical VIN comparison differs");
    });
    checked("cancelled",[&](const Value& value){
        const auto cancelled=value.boolean();
        require((!cancelled||!p.completed)&&(p.stop_reason!="CANCELLED"||cancelled),
            "Historical cancellation contradicts campaign outcome");
    });
    checked("advertised_control_tests",[&](const Value& value){
        const auto& ids=value.array();
        const auto& expected=p.inventories[3].ids;
        require(ids.size()==expected.size(),"Historical control test inventory differs");
        for(std::size_t i=0;i<ids.size();++i)
            require(ids[i].unsigned_integer()==expected[i],"Historical advertised control test differs");
    });
    checked("not_executed",[&](const Value& value){
        const auto& rows=value.array();
        constexpr std::array<std::string_view,3> expected{
            "MODE_04_CLEAR","MODE_05_LEGACY","MODE_08_CONTROL"};
        require(rows.size()==expected.size(),"Historical exclusion list differs");
        for(std::size_t i=0;i<rows.size();++i)
            require(rows[i].string()==expected[i],"Historical service exclusion differs");
    });
    checked("duration_ms",[&](const Value& value){
        const auto duration=value.unsigned_integer();
        require(duration<=3600000,"Historical campaign duration exceeds bound");
        std::uint64_t total=0;
        for(const auto& step:p.steps)total+=step.duration_ms;
        // Python rounded the whole run and each exchange independently.
        // Allow at most one millisecond of quantization per recorded row,
        // never a materially shorter outer campaign than its observations.
        require(total<=duration+p.steps.size()+1,
            "Historical campaign duration shorter than recorded exchanges");
    });
}
// Standalone Python SocketCAN exports have a known stop contract. Generic
// J2534/Android reports have different status vocabularies.
void verify_socketcan_stop(const Value& body,const PlanInspection& p){
    const auto& reason=p.stop_reason;
    const auto transport_error=text(body,"transport_error",128);
    const auto* last=p.steps.empty()?nullptr:&p.steps.back();
    for(const auto& step:p.steps){
        if(step.detail=="LATE_RESPONSE"){
            require(&step==last&&step.status=="NOT_TESTED"&&step.response&&
                reason=="BUDGET_EXHAUSTED","Late SocketCAN response is not a successful read");
        }else if(step.detail=="CANCELLED"){
            require(&step==last&&step.status=="NOT_TESTED"&&reason=="CANCELLED",
                "SocketCAN cancellation does not match the last observation");
        }
    }
    if(!transport_error.empty())
        require(!p.completed,"SocketCAN transport error cannot be a completed scan");
    if(p.completed)return;
    if(reason=="VIN_UNVERIFIED"||reason=="VIN_MISMATCH"){
        require(p.declared_vin&&p.steps.size()==1&&(!p.initial_vin?
            reason=="VIN_UNVERIFIED":reason=="VIN_MISMATCH"&&p.initial_vin!=p.declared_vin),
            "SocketCAN VIN stop differs from the observed identification");
    }else if(reason=="CANCELLED"){
        require((last&&last->detail=="CANCELLED")||transport_error=="KeyboardInterrupt",
            "SocketCAN cancellation lacks a terminal observation or transport interruption");
    }else if(reason=="TRANSPORT_ERROR"){
        require(last&&last->status=="FAILED"&&!last->response&&!last->detail.empty(),
            "SocketCAN transport failure lacks its failed exchange");
    }else if(reason=="BUDGET_EXHAUSTED"){
        require(!p.sequence_exhausted,"SocketCAN deadline does not match the stopped scan");
    }else{
        // An open/close error comes from the CLI wrapper rather than a
        // recorded exchange. It keeps any previous scan outcome and bytes.
        require(!transport_error.empty()&&reason==transport_error,
            "Unknown historical SocketCAN stop reason");
        require(!last||p.sequence_exhausted,"SocketCAN close error lacks a finished sequence");
    }
}
const char* tf(bool b){return b?"true":"false";}
}
std::string decode_historical_application(cd::j1979::Bytes q,cd::j1979::Bytes r){
    if(r.empty()||r.size()>4095||!cd_j1979_native_read_only(q.data(),q.size()))return "null";
    Step step{};
    step.request.assign(q.begin(),q.end());
    step.response=Bytes(r.begin(),r.end());
    const auto kind=shape(step.request,*step.response);
    if(kind==Shape::invalid)return "null";
    step.status=status(kind);
    return historical_application_json(step);
}
bool historical_application_admitted(const Step& s){
    if(!s.response||s.response->empty()||s.response->size()>4095||
        !cd_j1979_native_read_only(s.request.data(),s.request.size()))return false;
    const auto sh=shape(s.request,*s.response);
    if(sh==Shape::negative&&s.status=="NOT_TESTED")
        return s.detail=="NRC_"+hex(std::span(*s.response).subspan(2));
    return sh!=Shape::invalid&&s.status==status(sh);
}
PlanInspection inspect_plan(const Value& body,PlanOrder order,std::optional<std::string> vin,bool windows_network,bool complete_native_evidence){
    if(complete_native_evidence){
        require(windows_network&&order==PlanOrder::historical,"Current evidence requires Windows network scope");
        for(auto name:{"inventory","dtc_modes","measurements","monitor_and_info_reads"})
            require(!field(body,name).null(),"Missing current native basic evidence group");
        for(const auto& step:field(body,"steps").array())
            (void)field(step,"application_evidence");
    }
    no_claims(body);
    if(vin)require(cd_j1979_native_vin(vin->data(),vin->size()),"Invalid external VIN");
    if(order==PlanOrder::android)require(vin.has_value(),"Android campaign requires external VIN");
    else require(vin_field(body,"declared_vin")==vin,"Declared VIN differs from external scope");
    PlanInspection out{};out.order=order;out.declared_vin=std::move(vin);
    const std::array<unsigned,5> modes{1,2,6,8,9};
    for(std::size_t i=0;i<modes.size();++i)out.inventories[i].mode=modes[i];
    out.completed=field(body,"completed").boolean();out.stop_reason=text(body,"stop_reason");
    require(out.completed==out.stop_reason.empty(),"Physical completion contradicts stop reason");
    const auto& steps=field(body,"steps").array();
    require(steps.size()<=1400,"Physical step limit");
    std::size_t total=0;
    for(const auto& v:steps){
        auto s=read_step(v);
        // Current Windows exports validate known record layouts before
        // classifying them as RAW/PASSED. Replay must independently enforce
        // the same rule, even when a forged derived list is empty.
        if(complete_native_evidence&&s.response&&s.request.size()==2&&
            (s.status=="RAW"||s.status=="PASSED")){
            const auto mode=s.request[0],pid=s.request[1];
            if(mode==1&&s.status=="RAW"&&cd::j1979::multi_width(pid))
                require(cd::j1979::historical_multi_signal({s.request,*s.response,true,true}).has_value(),
                    "Invalid current native multi-signal record");
            if(mode==9&&s.status=="RAW"&&(pid==8||pid==11||pid==13||pid==15)){
                j1979_vehicle_info decoded{};
                require(j1979_vehicle_info_decode(pid,s.response->data(),s.response->size(),&decoded),
                    "Invalid current native extended InfoType");
            }
            if(mode==9&&s.status=="PASSED"&&(pid==2||pid==4||pid==6||pid==10))
                require(cd::j1979::basic_vehicle_info(pid,*s.response,
                    cd::j1979::IdentificationScope::historical).has_value(),
                    "Invalid current native identification record");
        }
        if(s.response){total+=s.response->size();require(total<=4*1024*1024,"Physical response byte limit");}
        out.steps.push_back(std::move(s));
    }
    // Native Windows scan-can retains the historical traversal order but
    // appends an independent final VIN read. Old Python reports do not.
    const auto* native_final=get(body,"native_final_identity_required");
    const bool native_final_identity=native_final&&native_final->boolean();
    if(native_final_identity){
        const auto transport=text(body,"transport");
        require(order==PlanOrder::historical&&
            ((windows_network&&out.declared_vin.has_value())||
             (!windows_network&&text(body,"schema")=="camarodiag-functional-j1979-can-v1"&&
              (transport=="WINDOWS_J2534_ISOTP"||transport=="SYNTHETIC"))),
            "Unexpected native final identity contract");
    }
    Replay(out,native_final_identity).run();
    if(native_final_identity){
        const bool recorded=std::count_if(out.steps.begin(),out.steps.end(),[](const Step& s){
            return s.request==Bytes{9,2};
        })==2;
        const bool checked=field(body,"final_vin_checked").boolean();
        require((!recorded||checked)&&(!checked||recorded||out.stop_reason=="CANCELLED"),
            "Native final VIN attempt differs from recorded sequence");
        require(!out.completed||(recorded&&checked&&out.final_vin&&out.final_vin==out.initial_vin),
            "Native completion requires consistent final VIN");
        const bool rechecked=out.completed&&out.declared_vin&&out.initial_vin==out.declared_vin&&
            checked&&out.final_vin==out.declared_vin;
        require(field(body,windows_network?"identity_rechecked":"vin_rechecked").boolean()==rechecked,
            "Native VIN recheck claim differs");
        if(out.stop_reason=="FINAL_VIN_MISMATCH")
            require(recorded&&out.final_vin&&out.final_vin!=out.initial_vin,"Final VIN mismatch lacks differing response");
        if(out.stop_reason=="FINAL_VIN_UNVERIFIED")
            require(recorded&&!out.final_vin,"Unverified final VIN contradicts observed response");
    }
    require(vin_field(body,"observed_vin")==out.initial_vin,"Reported VIN differs from raw response");
    if(const auto* final=get(body,"final_vin");final)require(vin_field(body,"final_vin")==out.final_vin,"Final reported VIN differs");
    verify_basic_summary(body,out);
    verify_derived_summary(body,out,complete_native_evidence);
    verify_historical_metadata(body,out);
    out.current_native_recorded_evidence_verified=complete_native_evidence;
    return out;
}
PlanInspection inspect_socketcan_export(const Value& body,std::optional<std::string> vin){
    require(field(body,"schema").string()=="camarodiag-functional-j1979-can-v1"&&
        field(body,"protocol").string()=="SAE-J1979"&&
        field(body,"transport").string()=="LINUX_SOCKETCAN_ISOTP",
        "Expected a standalone historical SocketCAN scan");
    require(field(body,"physical_channel_confirmed_by_operator").boolean(),
        "Missing historical physical channel selection");
    require(!field(body,"physical_vehicle_verified").boolean(),
        "Historical scan does not verify physical vehicle identity");
    const auto read_address=[&](std::string_view key){
        const auto& s=field(body,key).string();
        std::uint32_t id{};
        require(!s.empty()&&s.size()<=8,"Invalid historical CAN address");
        const auto [end,ec]=std::from_chars(s.data(),s.data()+s.size(),id,16);
        require(ec==std::errc{}&&end==s.data()+s.size(),"Invalid historical CAN address");
        return id;
    };
    const auto tx=read_address("tx_can_id"),rx=read_address("rx_can_id");
    require(cd_j1979_native_physical_pair(tx,rx,tx>0x7ffu),"Invalid historical CAN address pair");
    require(!text(body,"interface",15).empty(),"Missing historical SocketCAN interface");
    auto inspected=inspect_plan(body,PlanOrder::historical,std::move(vin));
    verify_socketcan_stop(body,inspected);
    return inspected;
}
std::string plan_report(const PlanInspection& r,std::string_view digest){
    std::ostringstream out;
    const auto nullable=[](const std::optional<std::string>& s){return s?json::quote(*s):std::string("null");};
    out<<"{\"schema\":\"camarodiag-j1979-historical-can-plan-inspection-linux-v1\","
        "\"verification_scope\":\"READ_SEQUENCE_AND_APPLICATION_ENVELOPE_ONLY\","
        "\"consistent\":true,\"order\":"<<json::quote(r.order==PlanOrder::android?"ANDROID":"HISTORICAL")
        <<",\"declared_vin\":"<<nullable(r.declared_vin)<<",\"observed_vin\":"<<nullable(r.initial_vin)
        <<",\"final_vin\":"<<nullable(r.final_vin)<<",\"completed\":"<<tf(r.completed)
        <<",\"sequence_exhausted\":"<<tf(r.sequence_exhausted)<<",\"stop_reason\":"
        <<(r.stop_reason.empty()?"null":json::quote(r.stop_reason))
        <<",\"freeze_trigger_verified\":"<<tf(r.freeze_trigger_verified)<<",\"freeze_present\":"<<tf(r.freeze_present)
        <<",\"inventory\":[";
    for(std::size_t i=0;i<r.inventories.size();++i){
        if(i)out<<',';
        const auto& inv=r.inventories[i];
        out<<"{\"mode\":"<<inv.mode<<",\"state\":"<<json::quote(inv.state)<<",\"verified_pages\":"<<inv.pages<<",\"advertised_ids\":[";
        for(std::size_t j=0;j<inv.ids.size();++j){if(j)out<<',';out<<inv.ids[j];}out<<"]}";
    }
    out<<"],\"basic_summary\":"<<basic_summary_json(r)<<",\"derived_summary\":"<<r.derived_summary
        <<",\"current_native_recorded_evidence_verified\":"<<tf(r.current_native_recorded_evidence_verified)
        <<",\"derived_groups_checked\":"<<r.derived_groups_checked
        <<",\"historical_metadata_fields_checked\":"<<r.historical_metadata_fields_checked<<",\"steps\":[";
    for(std::size_t i=0;i<r.steps.size();++i){
        if(i)out<<',';
        const auto& s=r.steps[i];
        out<<"{\"request_hex\":"<<json::quote(hex(s.request))<<",\"response_hex\":"
            <<(s.response?json::quote(hex(*s.response)):"null")<<",\"status\":"<<json::quote(s.status)
            <<",\"detail\":"<<(s.detail.empty()?"null":json::quote(s.detail))<<",\"duration_ms\":"<<s.duration_ms;
        if(r.order==PlanOrder::historical)out<<",\"application_evidence\":"<<historical_application_json(s);
        out<<'}';
    }
    out<<"],\"source_sha256\":"<<(digest.empty()?"null":json::quote(digest))
        <<",\"derived_projections_verified\":false,\"physical_vehicle_verified\":false,"
          "\"authenticated\":false,\"permits_programming\":false}\n";
    return out.str();
}
}
