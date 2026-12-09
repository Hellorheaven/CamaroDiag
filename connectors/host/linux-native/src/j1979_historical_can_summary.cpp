#include "j1979_historical_can_plan.hpp"
#include "j1979_measurement.h"
#include "j1979_policy.h"
#include "j1979_vehicle_info.h"
#include <algorithm>
#include <cmath>
#include <iomanip>
#include <locale>
#include <map>
#include <sstream>
#include <stdexcept>

namespace cd::network::history {
namespace {
using json::Value;
void require(bool b,const char* why){if(!b)throw std::invalid_argument(why);}
const Value* get(const Value& v,std::string_view k){
    std::string camel;bool up=false;
    for(char c:k){
        if(c=='_'){up=true;continue;}
        if(up&&c>='a'&&c<='z')c=static_cast<char>(c-'a'+'A');
        up=false;camel+=c;
    }
    const auto* a=v.find(k);const auto* b=camel==k?nullptr:v.find(camel);
    require(!a||!b,"Ambiguous summary field");return a?a:b;
}
const Value& field(const Value& v,std::string_view k){
    const auto* p=get(v,k);require(p,"Missing summary field");return *p;
}
bool success(const Step& s){return s.status=="PASSED"&&s.response.has_value();}
std::optional<Scalar> scalar(const Step& s){
    if(!success(s)||s.request.size()<2||(s.request[0]!=1&&s.request[0]!=2))return {};
    const auto& q=s.request;const auto& r=*s.response;
    j1979_measurement m{};
    if(!j1979_measurement_decode(q.data(),q.size(),r.data(),r.size(),&m))return {};
    double number=m.number;
    if(!m.interpreted){
        // These are only the exact historical arithmetic projections, used
        // to audit an old report. They are not current scale qualifications.
        const auto offset=q.size();
        const auto a=static_cast<double>(r[offset]);
        if(q[1]==0x0b)number=a;
        else if(q[1]==0x10)number=(a*256+r[offset+1])/100;
        else if(q[1]==0x44)number=(a*256+r[offset+1])/32768;
        else if(q[0]==2&&q[1]>=6&&q[1]<=9)number=a*100/128-100;
        else return {};
    }
    require(std::isfinite(number)&&m.name&&m.unit,"Invalid historical scalar");
    return Scalar{m.mode,m.pid,m.name,m.unit,number};
}
std::optional<std::vector<std::string>> dtc(const Step& s){
    if(!success(s)||s.request.size()!=1)return {};
    if(s.request[0]!=3&&s.request[0]!=7&&s.request[0]!=10)return {};
    const auto& r=*s.response;
    require(r.size()>=2&&r.size()==2u+2u*r[1],"Invalid historical DTC list");
    std::vector<std::string> out;
    for(std::size_t i=2;i<r.size();i+=2){
        char code[6]{};
        require(cd_j1979_native_dtc_code(r.data()+i,code),"Invalid historical DTC code");
        out.emplace_back(code);
    }
    return out;
}
void compare_scalar(const Value& v,const std::optional<Scalar>& m){
    if(!m){require(v.null(),"Unexpected historical scalar");return;}
    require(!v.null()&&field(v,"mode").unsigned_integer()==m->mode&&field(v,"pid").unsigned_integer()==m->pid&&
        field(v,"name").string()==m->name&&field(v,"unit").string()==m->unit,"Historical scalar metadata differs");
    const double n=field(v,"number").finite_number();
    require(std::abs(n-m->number)<=std::max(1e-9,1e-9*std::abs(m->number)),"Historical scalar number differs");
}
void compare_codes(const Value& v,const std::optional<std::vector<std::string>>& expected){
    if(!expected){require(v.null(),"Unexpected historical DTC list");return;}
    const auto& a=v.array();require(a.size()==expected->size(),"Historical DTC count differs");
    for(std::size_t i=0;i<a.size();++i)require(a[i].string()==expected->at(i),"Historical DTC differs");
}
void compare_status(const Value& v,const std::optional<std::string>& expected){
    require(expected?!v.null()&&v.string()==*expected:v.null(),"Historical DTC status differs");
}
void compare_inventory(const Value& v,const Inventory& inv){
    require(field(v,"mode").unsigned_integer()==inv.mode&&field(v,"state").string()==inv.state&&
        field(v,"verified_pages").unsigned_integer()==inv.pages,"Historical inventory metadata differs");
    const auto& a=field(v,"advertised_ids").array();require(a.size()==inv.ids.size(),"Historical advertised count differs");
    for(std::size_t i=0;i<a.size();++i)require(a[i].unsigned_integer()==inv.ids[i],"Historical advertised PID differs");
}
void compare_uint(const Value& v,std::string_view k,unsigned expected){
    require(field(v,k).unsigned_integer()==expected,"Historical application integer differs");
}
void compare_bool(const Value& v,std::string_view k,bool expected){
    require(field(v,k).boolean()==expected,"Historical application flag differs");
}
const Value& nullable_field(const Value& v,std::string_view key){
    static const Value nil{};
    const auto* p=get(v,key);return p?*p:nil;
}
void compare_page(const Value& v,const Step& s){
    const bool expected=success(s)&&s.request.size()>=2&&s.request[1]%32==0;
    if(!expected){require(v.null(),"Unexpected support page evidence");return;}
    require(!v.null(),"Missing support page evidence");
    const auto& q=s.request;const auto& r=*s.response;
    const auto page=cd::j1979::support_page(q,r);
    require(page.has_value(),"Invalid support page width or correlation");
    compare_uint(v,"mode",page->mode);compare_uint(v,"base",page->base);
    compare_bool(v,"has_next_page",page->next);
    const auto& a=field(v,"supported_ids").array();
    require(a.size()==page->count,"Support page identifier count differs");
    for(std::size_t i=0;i<a.size();++i)
        require(a[i].unsigned_integer()==page->ids[i],"Support page identifier differs");
}
void compare_trigger(const Value& v,const Step& s){
    const bool expected=success(s)&&s.request==Bytes{2,2,0};
    if(!expected){require(v.null(),"Unexpected freeze trigger evidence");return;}
    require(!v.null()&&s.response->size()==5,"Missing freeze trigger evidence");
    const auto trigger=cd::j1979::freeze_trigger(s.request,*s.response);
    require(trigger.has_value(),"Invalid freeze trigger evidence");
    compare_bool(v,"present",trigger->present);
    const auto& code=nullable_field(v,"dtc");
    if(!trigger->present)require(code.null(),"Unexpected freeze trigger code");
    else require(code.string()==trigger->code.data(),"Freeze trigger DTC differs");
}
void compare_readiness(const Value& v,const Step& s){
    if(!success(s)||s.request!=Bytes{1,1}){require(v.null(),"Unexpected readiness evidence");return;}
    require(!v.null()&&s.response->size()==6,"Missing readiness evidence");
    const auto decoded=cd::j1979::historical_readiness(std::span(*s.response).subspan(2));
    require(decoded.has_value(),"Invalid archived readiness");
    compare_bool(v,"mil_on",decoded->mil_on);
    compare_uint(v,"confirmed_dtc_count",decoded->confirmed_dtc_count);
    compare_bool(v,"compression_ignition",decoded->compression_ignition);
    compare_uint(v,"byte_b",decoded->raw[1]);compare_uint(v,"byte_c",decoded->raw[2]);compare_uint(v,"byte_d",decoded->raw[3]);
    const auto& monitors=field(v,"supported_monitors").object();
    require(monitors.size()==decoded->monitors.size(),"Readiness monitor count differs");
    for(const auto& monitor:decoded->monitors){
        const auto i=monitors.find(monitor.name);
        require(i!=monitors.end()&&i->second.boolean()==monitor.complete,"Readiness monitor differs");
    }
}
void compare_monitors(const Value& v,const Step& s){
    const bool expected=success(s)&&s.request.size()==2&&s.request[0]==6&&s.request[1]%32!=0;
    if(!expected){require(v.null(),"Unexpected Mode06 record evidence");return;}
    const auto& r=*s.response;
    require(!v.null()&&r.size()>=10&&(r.size()-1)%9==0,"Missing Mode06 record evidence");
    const auto& a=v.array();
    require(a.size()==(r.size()-1)/9,"Mode06 record count differs");
    const auto word=[&](std::size_t i){return unsigned(r[i])*256+r[i+1];};
    for(std::size_t j=0;j<a.size();++j){
        const auto i=1+j*9;
        compare_uint(a[j],"monitor_id",r[i]);compare_uint(a[j],"test_id",r[i+1]);
        compare_uint(a[j],"unit_scaling_id",r[i+2]);compare_uint(a[j],"value_encoded",word(i+3));
        compare_uint(a[j],"minimum_encoded",word(i+5));compare_uint(a[j],"maximum_encoded",word(i+7));
    }
}
std::optional<std::vector<std::string>> identification(const Step& s){
    if(!success(s)||s.request.size()!=2||s.request[0]!=9)return {};
    return cd::j1979::basic_vehicle_info(s.request[1],*s.response,
        cd::j1979::IdentificationScope::historical);
}
void compare_identity(const Value& v,const Step& s){
    const auto wanted=identification(s);
    if(!wanted){require(v.null(),"Unexpected identification evidence");return;}
    require(!v.null(),"Missing identification evidence");
    compare_uint(v,"info_type",s.request[1]);
    const auto& a=field(v,"values").array();
    require(a.size()==wanted->size(),"Identification value count differs");
    for(std::size_t i=0;i<a.size();++i)require(a[i].string()==wanted->at(i),"Identification value differs");
}
void compare_application(const Value& v,const Step& s,const std::optional<Scalar>& m,
                         const std::optional<std::vector<std::string>>& codes){
    const bool negative=s.status=="NEGATIVE"||(s.status=="NOT_TESTED"&&s.detail.starts_with("NRC_"));
    const bool expected=success(s)||s.status=="RAW"||negative;
    if(!expected){require(v.null(),"Unexpected application evidence on failed observation");return;}
    require(!v.null(),"Missing application evidence");
    require(field(v,"shape").string()==(negative?"NEGATIVE":s.status),"Application shape differs");
    // Unknown non-null fields cannot be smuggled into a historical proof.
    for(const auto& [k,value]:v.object()){
        if(value.null())continue;
        bool known=false;
        for(auto name:{"shape","measurement","dtc_codes","negative_response_code","monitor_records",
            "vehicle_info","readiness","supported_page","freeze_trigger","observed_vin"})
            if(get(v,name)==&value)known=true;
        require(known,"Unknown application evidence property");
    }
    compare_scalar(nullable_field(v,"measurement"),m);
    compare_codes(nullable_field(v,"dtc_codes"),codes);
    const auto& nrc=nullable_field(v,"negative_response_code");
    if(negative)require(s.response&&s.response->size()==3&&nrc.unsigned_integer()==s.response->at(2),"Application NRC differs");
    else require(nrc.null(),"Unexpected application NRC");
    compare_monitors(nullable_field(v,"monitor_records"),s);
    compare_identity(nullable_field(v,"vehicle_info"),s);
    compare_readiness(nullable_field(v,"readiness"),s);
    compare_page(nullable_field(v,"supported_page"),s);
    compare_trigger(nullable_field(v,"freeze_trigger"),s);
    const auto& vin=nullable_field(v,"observed_vin");
    if(success(s)&&s.request==Bytes{9,2})
        require(s.response->size()==20&&vin.string()==std::string(s.response->begin()+3,s.response->end()),"Application VIN differs");
    else require(vin.null(),"Unexpected application VIN");
}
void scalar_json(std::ostream& o,const Scalar& s){
    o<<"{\"mode\":"<<s.mode<<",\"pid\":"<<s.pid<<",\"name\":"<<json::quote(s.name)
        <<",\"unit\":"<<json::quote(s.unit)<<",\"number\":"<<s.number<<'}';
}
void codes_json(std::ostream& o,const std::optional<std::vector<std::string>>& codes){
    if(!codes){o<<"null";return;}
    o<<'[';for(std::size_t i=0;i<codes->size();++i){if(i)o<<',';o<<json::quote(codes->at(i));}o<<']';
}
}
std::string historical_application_json(const Step& s){
    // This is the historical projection, not the live measurement API.
    // Use the same helpers as the historical claim verifier.
    if(!historical_application_admitted(s))return "null";
    const auto& q=s.request;
    const auto& r=*s.response;
    const bool negative=s.status=="NEGATIVE"||(s.status=="NOT_TESTED"&&s.detail.starts_with("NRC_"));
    if(negative){
        if(r.size()!=3||r[0]!=0x7f||r[1]!=q[0]||!r[2]||r[2]==0x78)return "null";
        return "{\"shape\":\"NEGATIVE\",\"negative_response_code\":"+std::to_string(r[2])+"}";
    }
    if(s.status!="PASSED"&&s.status!="RAW")return "null";
    if(s.status=="RAW")return "{\"shape\":\"RAW\"}";
    std::ostringstream o;
    o.imbue(std::locale::classic());o<<std::setprecision(15);
    o<<"{\"shape\":\"PASSED\",\"measurement\":";
    const auto m=scalar(s);
    if(m)scalar_json(o,*m);else o<<"null";
    o<<",\"dtc_codes\":";codes_json(o,dtc(s));
    o<<",\"negative_response_code\":null,\"monitor_records\":";
    if(q.size()==2&&q[0]==6&&q[1]%32){
        require(r.size()>=10&&(r.size()-1)%9==0,"Invalid historical monitor record");
        const auto word=[&](std::size_t i){return unsigned(r[i])*256+r[i+1];};
        o<<'[';
        for(std::size_t i=1;i<r.size();i+=9){
            if(i!=1)o<<',';
            require(r[i]==q[1],"Historical monitor identifier differs");
            o<<"{\"monitor_id\":"<<unsigned(r[i])<<",\"test_id\":"<<unsigned(r[i+1])
             <<",\"unit_scaling_id\":"<<unsigned(r[i+2])<<",\"value_encoded\":"<<word(i+3)
             <<",\"minimum_encoded\":"<<word(i+5)<<",\"maximum_encoded\":"<<word(i+7)<<'}';
        }
        o<<']';
    }else o<<"null";
    o<<",\"vehicle_info\":";
    const auto id=identification(s);
    if(id){
        o<<"{\"info_type\":"<<unsigned(q[1])<<",\"values\":[";
        for(std::size_t i=0;i<id->size();++i){if(i)o<<',';o<<json::quote(id->at(i));}
        o<<"]}";
    }else o<<"null";
    o<<",\"readiness\":";
    if(q==Bytes{1,1}){
        require(r.size()==6,"Invalid historical readiness width");
        const auto decoded=cd::j1979::historical_readiness(std::span(r).subspan(2));
        require(decoded.has_value(),"Invalid archived readiness");
        o<<"{\"mil_on\":"<<(decoded->mil_on?"true":"false")<<",\"confirmed_dtc_count\":"<<decoded->confirmed_dtc_count
         <<",\"compression_ignition\":"<<(decoded->compression_ignition?"true":"false")
         <<",\"byte_b\":"<<unsigned(decoded->raw[1])<<",\"byte_c\":"<<unsigned(decoded->raw[2])
         <<",\"byte_d\":"<<unsigned(decoded->raw[3])<<",\"supported_monitors\":{";
        bool first=true;
        for(const auto& monitor:decoded->monitors){
            if(!first)o<<',';
            first=false;
            o<<json::quote(monitor.name)<<':'<<(monitor.complete?"true":"false");
        }
        o<<"}}";
    }else o<<"null";
    o<<",\"supported_page\":";
    if(q.size()>=2&&q[1]%32==0){
        const auto page=cd::j1979::support_page(q,r);
        require(page.has_value(),"Invalid historical support page");
        o<<"{\"mode\":"<<page->mode<<",\"base\":"<<page->base<<",\"supported_ids\":[";
        for(unsigned i=0;i<page->count;++i){
            if(i)o<<',';
            o<<page->ids[i];
        }
        o<<"],\"has_next_page\":"<<(page->next?"true":"false")<<'}';
    }else o<<"null";
    o<<",\"freeze_trigger\":";
    if(q==Bytes{2,2,0}){
        const auto trigger=cd::j1979::freeze_trigger(q,r);
        require(trigger.has_value(),"Invalid historical freeze trigger");
        o<<"{\"present\":"<<(trigger->present?"true":"false")<<",\"dtc\":";
        if(trigger->present)o<<json::quote(trigger->code.data());else o<<"null";
        o<<'}';
    }else o<<"null";
    o<<",\"observed_vin\":";
    if(q==Bytes{9,2}){
        require(r.size()==20,"Invalid historical VIN width");
        o<<json::quote(std::string(r.begin()+3,r.end()));
    }else o<<"null";
    o<<'}';
    // Check the emitted structure with the existing independent verifier.
    auto projection=o.str();
    compare_application(json::parse_report(projection),s,m,dtc(s));
    return projection;
}
PlanInspection summarize_observations(std::span<const Step> steps){
    require(steps.size()<=4096,"Too many observations");
    PlanInspection result{};
    const auto last=[&](const Bytes& q)->const Step*{
        for(auto it=steps.rbegin();it!=steps.rend();++it)
            if(it->request==q)return &*it;
        return nullptr;
    };
    const auto positive=[&](const Bytes& q)->const Step*{
        const auto* s=last(q);
        return s&&s->status=="PASSED"&&historical_application_admitted(*s)?s:nullptr;
    };
    if(const auto* s=positive({2,2,0})){
        const auto trigger=cd::j1979::freeze_trigger(s->request,*s->response);
        if(trigger){result.freeze_trigger_verified=true;result.freeze_present=trigger->present;}
    }
    constexpr std::array<unsigned,5> modes{1,2,6,8,9};
    for(std::size_t i=0;i<modes.size();++i){
        auto& inv=result.inventories[i];inv.mode=modes[i];
        if(inv.mode==2&&result.freeze_trigger_verified&&!result.freeze_present){
            inv.state="NOT_APPLICABLE";continue;
        }
        for(unsigned base=0;base<=224;base+=32){
            Bytes q{static_cast<std::uint8_t>(inv.mode),static_cast<std::uint8_t>(base)};
            if(inv.mode==2)q.push_back(0);
            const auto* s=positive(q);
            if(!s)break;
            const auto page=cd::j1979::support_page(q,*s->response);
            if(!page)break;
            ++inv.pages;
            inv.ids.insert(inv.ids.end(),page->ids.begin(),page->ids.begin()+page->count);
            inv.state=page->next?"PARTIAL":"COMPLETE";
            if(!page->next)break;
        }
    }
    constexpr std::array<unsigned,3> dtc_modes{3,7,10};
    for(std::size_t i=0;i<dtc_modes.size();++i){
        auto& row=result.dtcs[i];row.mode=dtc_modes[i];
        const auto* s=last({static_cast<std::uint8_t>(row.mode)});
        if(!s)continue;
        row.status=s->status;
        if(s->status=="PASSED"&&historical_application_admitted(*s))row.codes=dtc(*s);
    }
    for(const auto& s:steps)
        if(s.status=="PASSED"&&historical_application_admitted(s))
            if(auto m=scalar(s))result.measurements.push_back(std::move(*m));
    return result;
}
std::string observed_scan_export(std::span<const Step> rows,bool identity_rechecked,
    bool completed,std::string_view stop_reason){
    require(rows.size()<=1100,"Too many native scan steps");
    require(completed==stop_reason.empty(),"Native terminal state differs");
    using V=json::Value;
    std::vector<Step> projected;
    V::Array observations;
    std::size_t byte_count=0;
    const auto encode=[](const Bytes& bytes){
        constexpr char digits[]="0123456789ABCDEF";
        std::string out;out.reserve(bytes.size()*2);
        for(auto b:bytes){out+=digits[b>>4];out+=digits[b&15];}
        return out;
    };
    for(const auto& native:rows){
        require(!native.request.empty()&&native.request.size()<=3&&
            cd_j1979_native_read_only(native.request.data(),native.request.size()),
            "Unexpected native scan service");
        if(native.response){
            require(native.response->size()<=4095,"Native scan payload limit");
            byte_count+=native.response->size();
            require(byte_count<=4*1024*1024,"Native scan byte budget");
        }
        V application;
        auto step=native;
        if(identity_rechecked&&step.response&&
            (step.status=="PASSED"||step.status=="RAW"||step.status=="NEGATIVE"||
             (step.status=="NOT_TESTED"&&step.detail.starts_with("NRC_")))){
            // The former Python catalogue can classify a modern PASSED
            // observation as RAW (or vice versa). Decode only admitted
            // responses; do not reclassify failed or late native replies.
            application=json::parse_report(decode_historical_application(step.request,*step.response));
            if(!application.null()){
                step.status=application.at("shape").string();
                if(!historical_application_admitted(step))application=V{};
            }
        }
        if(identity_rechecked){
            if(application.null()&&(step.status=="PASSED"||step.status=="RAW"))step.status="FAILED";
            projected.push_back(step);
        }
        observations.push_back(V{V::Object{
            {"request_hex",V{encode(native.request)}},
            {"response_hex",native.response?V{encode(*native.response)}:V{}},
            {"status",V{native.status}},
            {"detail",native.detail.empty()?V{}:V{native.detail}},
            {"duration_ms",V{json::Integer{std::to_string(native.duration_ms)}}},
            {"application_evidence",std::move(application)}}});
    }
    auto summary=summarize_observations(projected);
    summary.steps=std::move(projected);
    verify_derived_summary(V{V::Object{}},summary);
    V::Array inventory,member_reads;
    for(const auto& inv:summary.inventories){
        // Keep support and read evidence separate. A missing observation
        // does not imply an unsupported MID or InfoType.
        if(inv.mode==6||inv.mode==9)for(auto id:inv.ids){
            if(id%32==0)continue;
            V::Array member_observations;
            std::string initial_status="NOT_QUERIED";
            const Bytes request{static_cast<std::uint8_t>(inv.mode),static_cast<std::uint8_t>(id)};
            for(const auto& native:rows){
                if(native.request!=request)continue;
                if(member_observations.empty())initial_status=native.status;
                member_observations.push_back(V{V::Object{
                    {"request_hex",V{encode(native.request)}},
                    {"response_hex",native.response?V{encode(*native.response)}:V{}},
                    {"status",V{native.status}},
                    {"detail",native.detail.empty()?V{}:V{native.detail}},
                    {"duration_ms",V{json::Integer{std::to_string(native.duration_ms)}}}}});
            }
            member_reads.push_back(V{V::Object{
                {"mode",V{json::Integer{std::to_string(inv.mode)}}},
                {"identifier",V{json::Integer{std::to_string(id)}}},
                {"initial_status",V{initial_status}},
                {"observations",V{std::move(member_observations)}}}});
        }
        V::Array ids;
        for(auto id:inv.ids)ids.push_back(V{json::Integer{std::to_string(id)}});
        inventory.push_back(V{V::Object{
            {"mode",V{json::Integer{std::to_string(inv.mode)}}},
            {"state",V{inv.state}},
            {"verified_pages",V{json::Integer{std::to_string(inv.pages)}}},
            {"advertised_ids",V{std::move(ids)}}}});
    }
    return json::serialize(V{V::Object{
        {"schema",V{std::string("camarodiag-j1979-native-historical-projections-v1")}},
        {"protocol",V{std::string("SAE-J1979")}},
        {"completed",V{completed}},
        {"stop_reason",stop_reason.empty()?V{}:V{std::string(stop_reason)}},
        {"native_identity_rechecked",V{identity_rechecked}},
        {"historical_recipe_executed",V{false}},
        {"historical_arithmetic_only",V{true}},
        {"physical_vehicle_verified",V{false}},
        {"permits_programming",V{false}},
        {"steps",V{std::move(observations)}},
        {"inventory",V{std::move(inventory)}},
        {"monitor_and_info_reads",V{std::move(member_reads)}},
        {"basic_summary",json::parse_report(basic_summary_json(summary))},
        {"derived_summary",json::parse_report(summary.derived_summary)}}})+"\n";
}
void verify_basic_summary(const Value& body,PlanInspection& plan){
    const auto& source=field(body,"steps").array();
    require(source.size()==plan.steps.size(),"Physical step count differs");
    const std::array<unsigned,3> modes{3,7,10};
    for(std::size_t i=0;i<modes.size();++i)plan.dtcs[i].mode=modes[i];
    for(std::size_t i=0;i<plan.steps.size();++i){
        const auto& s=plan.steps[i];
        const auto m=scalar(s);const auto codes=dtc(s);
        if(m)plan.measurements.push_back(*m);
        if(s.request.size()==1){
            const auto j=std::find(modes.begin(),modes.end(),s.request.front());
            if(j!=modes.end()){
                auto& row=plan.dtcs[static_cast<std::size_t>(j-modes.begin())];
                row.status=s.status;row.codes=codes;
            }
        }
        if(const auto* p=get(source[i],"measurement"))compare_scalar(*p,m);
        if(const auto* p=get(source[i],"dtc_codes"))compare_codes(*p,codes);
        if(const auto* evidence=get(source[i],"application_evidence")){
            compare_application(*evidence,s,m,codes);
            if(!evidence->null())++plan.application_evidence_checked;
        }
    }
    // Python and J2534 export these summaries; Android older schemas do
    // not necessarily export all of them. Missing is not a positive claim.
    if(const auto* p=get(body,"inventory");p&&!p->null()){
        const auto& a=p->array();require(a.size()==plan.inventories.size(),"Historical inventory count differs");
        for(std::size_t i=0;i<a.size();++i)compare_inventory(a[i],plan.inventories[i]);
    }
    if(const auto* p=get(body,"dtc_modes");p&&!p->null()){
        const auto& a=p->array();require(a.size()==plan.dtcs.size(),"Historical DTC mode count differs");
        for(std::size_t i=0;i<a.size();++i){
            const auto& d=plan.dtcs[i];
            require(field(a[i],"mode").unsigned_integer()==d.mode,"Historical DTC mode differs");
            compare_codes(field(a[i],"codes"),d.codes);compare_status(field(a[i],"status"),d.status);
        }
    }
    if(const auto* p=get(body,"measurements");p&&!p->null()){
        const auto& a=p->array();require(a.size()==plan.measurements.size(),"Historical measurement count differs");
        for(std::size_t i=0;i<a.size();++i)compare_scalar(a[i],plan.measurements[i]);
    }
    // New Windows member projection is redundant evidence, not an
    // independent observation. Verify it against the replayed inventory
    // and original chronological steps whenever the field is present.
    if(const auto* p=get(body,"monitor_and_info_reads");p&&!p->null()){
        const auto& members=p->array();
        std::size_t next=0;
        for(const auto& inv:plan.inventories){
            if(inv.mode!=6&&inv.mode!=9)continue;
            for(auto id:inv.ids){
                if(id%32==0)continue;
                require(next<members.size(),"Missing advertised member evidence");
                const auto& member=members[next++];
                require(field(member,"mode").unsigned_integer()==inv.mode&&
                    field(member,"identifier").unsigned_integer()==id,"Advertised member differs");
                const Bytes q{static_cast<std::uint8_t>(inv.mode),static_cast<std::uint8_t>(id)};
                const auto& observed=field(member,"observations").array();
                std::size_t occurrence=0;
                std::string initial_status="NOT_QUERIED";
                for(std::size_t i=0;i<plan.steps.size();++i){
                    const auto& step=plan.steps[i];
                    if(step.request!=q)continue;
                    require(occurrence<observed.size(),"Missing member observation");
                    if(occurrence==0&&!(step.status=="NOT_TESTED"&&
                        step.detail=="BUDGET_EXHAUSTED"&&!step.response))initial_status=step.status;
                    const auto& saved=observed[occurrence++];
                    const auto& original=source[i];
                    require(field(saved,"request_hex").string()==field(original,"request_hex").string()&&
                        field(saved,"status").string()==step.status&&
                        field(saved,"duration_ms").unsigned_integer()==step.duration_ms,
                        "Member observation metadata differs");
                    const auto& response=field(saved,"response_hex");
                    const auto& expected=field(original,"response_hex");
                    require(expected.null()?response.null():!response.null()&&response.string()==expected.string(),
                        "Member observation response differs");
                    // PASSED/RAW description is presentation-only in the
                    // Windows portable schema; failure details must agree.
                    if(step.status!="PASSED"&&step.status!="RAW"){
                        const auto& detail=nullable_field(saved,"detail");
                        require(step.detail.empty()?detail.null():!detail.null()&&detail.string()==step.detail,
                            "Member observation failure detail differs");
                    }
                }
                require(occurrence==observed.size()&&field(member,"initial_status").string()==initial_status,
                    "Member read status or observation count differs");
            }
        }
        require(next==members.size(),"Unadvertised member evidence");
    }
    plan.basic_summary_checked=true;
}
std::string basic_summary_json(const PlanInspection& p){
    std::ostringstream o;o.imbue(std::locale::classic());o<<std::setprecision(15);
    o<<"{\"catalogue\":\"HISTORICAL_SCALAR_ARITHMETIC_ONLY\",\"saved_basic_summary_checked\":"
        <<(p.basic_summary_checked?"true":"false")<<",\"application_evidence_records_checked\":"<<p.application_evidence_checked<<",\"measurements\":[";
    for(std::size_t i=0;i<p.measurements.size();++i){if(i)o<<',';scalar_json(o,p.measurements[i]);}
    o<<"],\"dtc_modes\":[";
    for(std::size_t i=0;i<p.dtcs.size();++i){
        if(i)o<<',';
        const auto& d=p.dtcs[i];
        o<<"{\"mode\":"<<d.mode<<",\"status\":"<<(d.status?json::quote(*d.status):"null")<<",\"codes\":";
        codes_json(o,d.codes);o<<'}';
    }
    o<<"],\"current_scaling_verified\":false}";return o.str();
}
}
