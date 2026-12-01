#include "doip_dtc.hpp"
#include <algorithm>
#include <set>
namespace cd::doip {
namespace {
using V=json::Value;using Object=V::Object;using Array=V::Array;
void require(bool b,const char* why){if(!b)throw Error(why);}
V str(std::string_view s){return V{std::string(s)};}
V num(unsigned n){return V{json::Integer{std::to_string(n)}};}
unsigned be(View v){unsigned n=0;for(auto b:v)n=(n<<8)|b;return n;}
void byte(Bytes& b,unsigned n){require(n<=255,"Byte selector exceeds range");b.push_back(static_cast<std::uint8_t>(n));}
void code(Bytes& b,unsigned n){require(n<=0xffffff,"Invalid DTC");byte(b,n>>16);byte(b,(n>>8)&255);byte(b,n&255);}
void merge(Object& into,const V& v){for(const auto& [key,value]:v.object())into.insert_or_assign(key,value);}
void lengths(const Catalog& c,bool ext){
    require(!c.empty()&&c.size()<=(ext?239u:255u),"Invalid catalog size");
    for(const auto& [key,len]:c)require(len>=1&&len<=(ext?4090u:4096u)&&(!ext||(key>=1&&key<=239)),"Invalid documented length");
}
Array list(View reply,std::size_t start,unsigned available,std::optional<unsigned> mask={},bool flags=false){
    require(reply.size()>=start&&(reply.size()-start)%4==0,"Invalid DTC list length");
    Array out;std::set<unsigned> seen;
    for(auto i=start;i<reply.size();i+=4){
        const auto dtc=be(reply.subspan(i,3));const auto status=reply[i+3];
        require(seen.insert(dtc).second&&!(status&~available)&&(!mask||(status&available&*mask)),"Uncorrelated or duplicate DTC status");
        Object row{{"dtc",str(hex_number(dtc,6))},{"status",num(status)}};
        if(flags)row.emplace("status_flags",dtc_status_flags(status,available));
        out.push_back(V{std::move(row)});
    }
    return out;
}
}
std::optional<DtcAction> dtc_action(std::string_view name){
    constexpr DtcAction actions[]{
        {"count",1,false},{"dtcs",2,false},{"snapshot-index",3,false},{"snapshot",4,false},
        {"snapshot-decoded",4,false},{"stored-record",5,false},{"stored-records",5,false},
        {"extended",6,false},{"extended-decoded",6,false},{"severity-count",7,false},{"severity-dtcs",8,false},
        {"severity-info",9,false},{"supported-dtcs",10,false},{"first-failed-dtc",11,false},
        {"first-confirmed-dtc",12,false},{"recent-failed-dtc",13,false},{"recent-confirmed-dtc",14,false},
        {"mirror-dtcs",15,false},{"mirror-extended",16,false},{"mirror-count",17,false},
        {"legacy-emissions-count",18,false},{"legacy-emissions-dtcs",19,false},{"fault-counters",20,false},
        {"permanent-dtcs",21,false},{"extended-record-data",22,false},{"memory-dtcs",23,false},
        {"memory-snapshot",24,false},{"memory-snapshot-decoded",24,false},{"memory-extended",25,false},
        {"memory-extended-decoded",25,false},{"extended-record-support",26,false},
        {"obd-count",1,true},{"obd-dtcs",2,true},{"obd-snapshot",4,true},{"obd-snapshot-decoded",4,true},
        {"obd-extended",6,true},{"obd-extended-decoded",6,true},{"obd-wwh-dtcs",0x42,true},
        {"obd-wwh-permanent",0x55,true},{"obd-wwh-readiness",0x56,true}};
    for(auto action:actions)if(action.name==name)return action;
    return {};
}
Bytes DtcRead::request()const{
    const bool filtered=sub==1||sub==2||sub==7||sub==8||sub==15||sub==17||sub==18||sub==19||sub==23||sub==0x42;
    const bool sever=sub==7||sub==8||sub==0x42;
    const bool detail=sub==4||sub==6||sub==16||sub==24||sub==25;
    const bool rec=detail||sub==5||sub==22||sub==26;
    require(sub>=1&&(sub<=26||sub==0x42||sub==0x55||sub==0x56),"Unknown read DTC subfunction");
    require(!obd||sub==1||sub==2||sub==4||sub==6||sub==0x42||sub==0x55||sub==0x56,"Unsupported OBD DTC scope");
    require((sub!=0x42&&sub!=0x55&&sub!=0x56)||obd,"WWH requires OBDonUDS");
    require((!mask||filtered)&&(!severity||sever)&&dtc.has_value()==(detail||sub==9)&&record.has_value()==rec&&
        memory.has_value()==(sub>=23&&sub<=25)&&size.has_value()==(sub==22)&&group.has_value()==(sub==0x56),
        "Unexpected or missing DTC selector");
    require(sub!=23||mask.has_value(),"Explicit memory filter required");
    if(catalog){
        require(sub==4||sub==5||sub==6||sub==24||sub==25,"Unexpected length catalog");
        lengths(*catalog,sub==6||sub==25);
        if(sub==6||sub==25)(void)extended_records_request(*dtc,*record,*catalog);
    }
    if(record){
        require(*record<=255,"Invalid record");
        if(detail&&!(catalog&&sub==4))require(*record!=0,"Record must be nonzero");
        if(sub==16||sub==25)require(*record<0xf0||*record>=0xfe,"Reserved extended record");
        if(sub==22||sub==26)require(*record>=1&&*record<=239,"Specific extended record required");
        if(sub==5&&*record==255)require(catalog.has_value(),"All stored records require catalog");
    }
    if(size)require(*size>=1&&*size<=4090,"Invalid extended record size");
    Bytes out{0x19};byte(out,sub);
    if(sub==0x42||sub==0x55||sub==0x56){
        byte(out,0x33);if(sub==0x42){byte(out,severity.value_or(255));byte(out,mask.value_or(255));}
        if(group)byte(out,*group);
    }else{
        if(sever)byte(out,severity.value_or(255));
        if(filtered)byte(out,mask.value_or(255));
        if(dtc)code(out,*dtc);
        if(record)byte(out,*record);
        if(memory)byte(out,*memory);
    }
    return out;
}
V DtcRead::decode(View r)const{
    const auto req=request();positive(req,r);
    const auto m=mask.value_or(255),s=severity.value_or(255);
    Object out;
    switch(sub){
    case 1:case 17:case 18:
        require(r.size()==6,"Invalid DTC count response");
        if(sub==1)merge(out,dtc_filter(m,r[2]));
        else{out["requested_mask"]=num(m);out["availability_mask"]=num(r[2]);}
        out["format"]=num(r[3]);out["count"]=num(be(r.subspan(4)));break;
    case 2:case 15:case 19:case 23:{
        const auto start=sub==23?4u:3u;
        require(r.size()>=start,"Truncated DTC list");
        if(sub==2)merge(out,dtc_filter(m,r[start-1]));
        else{out["requested_mask"]=num(m);out["availability_mask"]=num(r[start-1]);}
        out["records"]=V{list(r,start,r[start-1],m,sub==2)};break;
    }
    case 3:case 10:case 21:{
        const auto start=sub==3?2u:3u;
        require(r.size()>=start&&(r.size()-start)%4==0,"Malformed DTC inventory");
        out["kind"]=str(sub==3?"snapshot-index":sub==10?"supported-dtcs":"permanent-dtcs");
        if(sub==3){
            Array rows;std::set<unsigned> seen;
            for(std::size_t i=start;i<r.size();i+=4){
                require(seen.insert(be(r.subspan(i,4))).second,"Duplicate snapshot reference");
                rows.push_back(V{Object{{"dtc",str(hex(r.subspan(i,3)))},{"record",num(r[i+3])}}});
            }
            out["records"]=V{std::move(rows)};
        }else{out["availability_mask"]=num(r[2]);out["records"]=V{list(r,start,r[2])};}
        break;
    }
    case 4:case 6:case 16:case 24:case 25:{
        const bool user=sub==24||sub==25,extended=sub==6||sub==25;
        const auto offset=user?3u:2u;
        if(catalog){
            Bytes normalized;
            View input=r;
            if(user){normalized={0x59,static_cast<std::uint8_t>(extended?6:4)};normalized.insert(normalized.end(),r.begin()+3,r.end());input=normalized;}
            merge(out,extended?decode_extended_records(*dtc,*record,input,*catalog):decode_snapshot_records(*dtc,*record,input,*catalog));
            if(user)out["raw_response"]=str(hex(r));
        }else{
            out["dtc"]=str(hex(r.subspan(offset,3)));out["status"]=num(r[offset+3]);
            out["raw_records"]=str(hex(r.subspan(offset+4)));
            if(user||sub==16)out["requested_record"]=num(*record);
        }
        break;
    }
    case 5:
        out["subfunction"]=num(sub);out["record"]=num(*record);out["raw_response"]=str(hex(r));
        if(catalog)out["records"]=decode_stored_records(*record,r,*catalog);
        else{
            out["present"]=V{r.size()>3};out["did_count"]=r.size()>3?num(r[7]):V{};
            if(r.size()>3){out["dtc"]=str(hex(r.subspan(3,3)));out["status"]=num(r[6]);out["raw_stored_data"]=str(hex(r.subspan(7)));}
        }
        break;
    case 7:case 8:case 9:{
        const auto a=r[2];out["subfunction"]=num(sub);out["availability_mask"]=num(a);
        if(sub==7){
            require(r.size()==6,"Invalid severity count");const auto count=be(r.subspan(4));
            require(!count||(s&&(m&a)),"Severity count contradicts masks");
            out["format_identifier"]=num(r[3]);out["count"]=num(count);
        }else{
            require((r.size()-3)%6==0&&(sub!=9||r.size()==3||r.size()==9),"Invalid severity record length");
            Array rows;std::set<unsigned> seen;
            for(std::size_t i=3;i<r.size();i+=6){
                const auto n=be(r.subspan(i+2,3));const auto status=r[i+5];
                require(seen.insert(n).second&&!(status&~a)&&(sub!=9||n==*dtc)&&
                    (sub!=8||((r[i]&s)&&(status&m&a))),"Uncorrelated severity record");
                rows.push_back(V{Object{{"dtc",str(hex_number(n,6))},{"severity",num(r[i])},{"functional_unit",num(r[i+1])},{"status",num(status)}}});
            }
            out["records"]=V{std::move(rows)};
        }break;
    }
    case 11:case 12:case 13:case 14:
        require(r.size()==3||r.size()==7,"Malformed historical DTC");
        out["subfunction"]=num(sub);out["availability_mask"]=num(r[2]);out["record"]=V{};
        if(r.size()==7){require(!(r[6]&~r[2]),"Unavailable historical DTC status");
            out["record"]=V{Object{{"dtc",str(hex(r.subspan(3,3)))},{"status",num(r[6])}}};}
        break;
    case 20:{
        Array rows;std::set<unsigned> seen;
        for(std::size_t i=2;i<r.size();i+=4){
            const auto n=be(r.subspan(i,3));require(seen.insert(n).second,"Duplicate fault counter DTC");
            const int counter=r[i+3]<128?r[i+3]:static_cast<int>(r[i+3])-256;
            rows.push_back(V{Object{{"dtc",str(hex_number(n,6))},{"counter",V{json::Integer{std::to_string(counter)}}}}});
        }
        out["fault_counters"]=V{std::move(rows)};break;
    }
    case 22:case 26:{
        const auto start=sub==22?3u:4u,width=4+size.value_or(0);
        require(r.size()>=start&&(r.size()-start)%width==0,"Extended record length mismatch");
        Array rows;std::set<unsigned> seen;
        for(std::size_t i=start;i<r.size();i+=width){
            const auto n=be(r.subspan(i,3));const auto status=r[i+3];
            require(seen.insert(n).second&&(sub==22||!(status&~r[2])),"Duplicate or unavailable extended record status");
            Object row{{"dtc",str(hex_number(n,6))},{"status",num(status)}};
            if(size)row["data"]=str(hex(r.subspan(i+4,*size)));
            rows.push_back(V{std::move(row)});
        }
        out["subfunction"]=num(sub);out["record"]=num(*record);out["records"]=V{std::move(rows)};
        if(size)out["record_size"]=num(*size);else out["availability_mask"]=num(r[2]);
        break;
    }
    case 0x42:case 0x55:case 0x56:{
        const auto start=sub==0x55?5u:6u,width=sub==0x42?5u:4u;
        require(r.size()>=start&&(r.size()-start)%width==0,"Malformed WWH emissions response");
        out["subfunction"]=num(sub);out["functional_group"]=num(r[2]);out["status_availability_mask"]=num(r[3]);
        out["severity_availability_mask"]=sub==0x42?num(r[4]):V{};
        out["dtc_format_identifier"]=num(r[sub==0x42?5:4]);
        if(sub==0x42){
            merge(out,dtc_filter(m,r[3]));out["requested_severity_mask"]=num(s);out["effective_severity_mask"]=num(s&r[4]);
            out["severity_filter_available"]=V{bool(s&r[4])};
        }
        if(group)out["readiness_group"]=num(*group);
        Array rows;
        for(std::size_t i=start;i<r.size();i+=width){
            const auto j=i+(sub==0x42?1u:0u);
            rows.push_back(V{Object{{"dtc",str(hex(r.subspan(j,3)))},{"status",num(r[j+3])},
                {"severity",sub==0x42?num(r[i]):V{}},{"status_flags",dtc_status_flags(r[j+3],r[3])}}});
        }
        out["records"]=V{std::move(rows)};break;
    }
    default:throw Error("Unsupported DTC decoder");
    }
    if(sub>=15&&sub<=19){out["subfunction"]=num(sub);out["legacy"]=V{true};out["scope"]=str(sub<=17?"mirror":"emissions");}
    if(memory){out["subfunction"]=num(sub);out["memory"]=num(*memory);}
    return V{std::move(out)};
}
}
