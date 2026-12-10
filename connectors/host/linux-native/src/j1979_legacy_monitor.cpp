#include "j1979_legacy_monitor.hpp"
#include <array>
#include <iomanip>
#include <utility>
namespace cd::legacy {
namespace {
struct Definition{std::string_view name,unit;double factor;};
constexpr std::array<Definition,10> definitions{{
    {"rich-lean-threshold","V",.005},{"lean-rich-threshold","V",.005},
    {"switch-low-voltage","V",.005},{"switch-high-voltage","V",.005},
    {"rich-lean-switch-time","s",.004},{"lean-rich-switch-time","s",.004},
    {"cycle-minimum-voltage","V",.005},{"cycle-maximum-voltage","V",.005},
    {"transition-interval","s",.04},{"sensor-period","s",.04}
}};
// Manufacturer meaning remains unknown, even when Annex C fixes units.
std::optional<Definition> definition(unsigned tid){
    if(tid>=1&&tid<=definitions.size())return definitions[tid-1];
    if(tid>=0x21&&tid<=0x2f)return Definition{"manufacturer-test","s",.004};
    if(tid>=0x30&&tid<=0x3f)return Definition{"manufacturer-test","s",.04};
    if(tid>=0x41&&tid<=0x4f)return Definition{"manufacturer-test","V",.005};
    if(tid>=0x50&&tid<=0x5f)return Definition{"manufacturer-test","V",.05};
    if(tid>=0x61&&tid<=0x6f)return Definition{"manufacturer-test","Hz",.1};
    if(tid>=0x70&&tid<=0x7f)return Definition{"manufacturer-test","counts",1.0};
    return {};
}
unsigned be16(Bytes b,size_t p){return (unsigned(b[p])<<8)|b[p+1];}
void optional(std::ostream& out,const std::optional<unsigned>& value){
    if(value)out<<*value;else out<<"null";
}
}
std::optional<MonitorValue> decode_monitor(Bytes q,Bytes r){
    if(q.size()<2||q[1]%32==0)return {};
    MonitorValue m{};m.mode=q[0];m.test_id=q[1];
    if(m.mode==5){
        if(q.size()!=3||!q[2]||(q[2]&(q[2]-1))||r.size()!=(m.test_id<=4?4u:6u)||
            r[0]!=0x45||r[1]!=q[1]||r[2]!=q[2])return {};
        m.sensor_mask=q[2];m.value=r[3];
        m.encoded.assign(r.begin()+3,r.end());
        if(m.test_id>4){m.minimum=r[4];m.maximum=r[5];}
        if(const auto defined=definition(m.test_id)){
            const auto& d=*defined;
            const std::string_view relation=!m.minimum?"NOT_APPLICABLE":*m.minimum>*m.maximum?"INVERTED_LIMITS":
                m.value<*m.minimum?"BELOW":m.value>*m.maximum?"ABOVE":"WITHIN";
            m.scaled=MonitorValue::Scale{d.name,d.unit,d.factor,relation};
        }
    }else if(m.mode==6){
        if(q.size()!=2||r.size()!=7||r[0]!=0x46||r[1]!=q[1])return {};
        m.component=r[2];m.value=be16(r,3);m.limit=be16(r,5);
        m.limit_type=(m.component&128)?"MINIMUM":"MAXIMUM";
        m.encoded_relation=m.value<*m.limit?"BELOW":m.value>*m.limit?"ABOVE":"EQUAL";
        m.encoded.assign(r.begin()+2,r.end());
    }else return {};
    return m;
}
std::optional<std::vector<MonitorValue>> decode_monitor_batch(
    Bytes request,std::span<const Data> responses){
    if(request.size()<2||request[1]%32==0||responses.size()>128)return {};
    if(request[0]==5){
        if(request.size()!=3||!request[2]||(request[2]&(request[2]-1)))return {};
    }else if(request[0]==6){
        if(request.size()!=2)return {};
    }else return {};
    std::vector<MonitorValue> decoded;
    decoded.reserve(responses.size());
    for(const auto& response:responses){
        auto value=decode_monitor(request,response);
        if(!value)return {};
        decoded.push_back(std::move(*value));
    }
    return decoded;
}
namespace {
void write_monitor_fields(std::ostream& out,const MonitorValue& m){
    out<<"{\"mode\":"<<m.mode<<",\"test_id\":"<<m.test_id
        <<",\"sensor_mask\":";
    if(m.mode==5)out<<m.sensor_mask;else out<<"null";
    out<<",\"encoded_data_hex\":\""<<hex(m.encoded)<<"\",\"value_encoded\":"<<m.value;
    if(m.mode==5){
        out<<",\"minimum_encoded\":";optional(out,m.minimum);
        out<<",\"maximum_encoded\":";optional(out,m.maximum);
    }else{
        out<<",\"component_and_limit_encoded\":"<<m.component<<",\"component_id\":"<<(m.component&127)
            <<",\"limit_encoded\":";optional(out,m.limit);
        out<<",\"limit_type\":\""<<m.limit_type<<"\",\"encoded_relation\":\""<<m.encoded_relation<<"\"";
    }
    out<<",\"scaled\":";
    if(m.scaled){
        const auto& s=*m.scaled;
        out<<"{\"definition\":\"ISO15031-5:2006-ANNEX-C\",\"name\":\""<<s.name
            <<"\",\"unit\":\""<<s.unit<<"\",\"value\":"<<m.value*s.factor<<",\"minimum\":";
        if(m.minimum)out<<*m.minimum*s.factor;else out<<"null";
        out<<",\"maximum\":";
        if(m.maximum)out<<*m.maximum*s.factor;else out<<"null";
        out<<",\"numeric_relation\":\""<<s.relation<<"\"}";
    }else out<<"null";
}
}
void write_monitor(std::ostream& out,const MonitorValue& m){
    write_monitor_fields(out,m);
    out<<",\"scale_verified\":"<<(m.scaled?"true":"false")<<",\"monitor_verdict\":null,\"diagnostic_verdict\":null}";
}
void write_monitor_projection(std::ostream& out,const MonitorValue& m,Bytes request,std::size_t index){
    write_monitor_fields(out,m);
    out<<",\"monitor_verdict\":null,\"request_hex\":\""<<hex(request)<<"\",\"record_index\":"<<index<<'}';
}
}
