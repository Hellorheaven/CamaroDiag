#include "doip_wire.hpp"
#include <algorithm>
#include <set>
namespace cd::doip {
namespace {
using V=json::Value;
using Object=V::Object;
using Array=V::Array;
void require(bool b,const char* why){if(!b)throw Error(why);}
V str(std::string_view s){return V{std::string(s)};}
V num(std::uint64_t n){return V{json::Integer{std::to_string(n)}};}
unsigned be(View v){unsigned n=0;for(auto b:v)n=(n<<8)|b;return n;}
bool equal(View a,View b){return std::equal(a.begin(),a.end(),b.begin(),b.end());}
Bytes dtc_request(unsigned sub,unsigned dtc,unsigned record){
    require(dtc<=0xffffff&&record<=255,"Invalid DTC or record selector");
    return {0x19,static_cast<std::uint8_t>(sub),static_cast<std::uint8_t>(dtc>>16),
        static_cast<std::uint8_t>(dtc>>8),static_cast<std::uint8_t>(dtc),static_cast<std::uint8_t>(record)};
}
V did_row(unsigned did,View data){
    return V{Object{{"did",str(hex_number(did,4))},{"length",num(data.size())},{"data",str(hex(data))}}};
}
V dids(View reply,std::size_t& offset,unsigned count,const Catalog& catalog){
    Array rows;
    for(unsigned i=0;i<count;++i){
        require(reply.size()-offset>=2,"Truncated record DID");
        const auto key=static_cast<std::uint16_t>(be(reply.subspan(offset,2)));offset+=2;
        const auto found=catalog.find(key);
        require(found!=catalog.end()&&reply.size()-offset>=found->second,"Unknown DID length or truncated record data");
        rows.push_back(did_row(key,reply.subspan(offset,found->second)));offset+=found->second;
    }
    return V{std::move(rows)};
}
}
void validate_record_catalog(const Catalog& c,bool extended){
    require(!c.empty()&&c.size()<=(extended?239u:255u),"Invalid record length catalog");
    for(const auto& [key,len]:c)
        require((!extended||(key>=1&&key<=239))&&len>=1&&len<=(extended?4090u:4096u),"Invalid documented record length");
}
View positive(View request,View reply){
    require(!request.empty()&&!reply.empty()&&reply.size()<=max_payload&&reply[0]==((request[0]+0x40)&255),"UDS response service mismatch");
    unsigned echo=0;
    switch(request[0]){
    case 0x22:case 0x24:case 0x2e:case 0x2f:echo=2;break;
    case 0x36:echo=1;break;
    default:break;
    }
    if(echo)require(request.size()>=echo+1&&reply.size()>=echo+1&&
        equal(request.subspan(1,echo),reply.subspan(1,echo)),"UDS response echo mismatch");
    if(request[0]==0x22)require(reply.size()>=4,"Missing DID data");
    if(request[0]==0x23)require(reply.size()>=2,"Missing memory data");
    if(request[0]==0x19){
        require(request.size()>=2&&reply.size()>=2&&reply[1]==(request[1]&0x7f),"UDS DTC subfunction mismatch");
        const auto sub=request[1]&0x7f;
        const auto n=reply.size(),r=request.size();
        if(sub==3||sub==0x14)require(r==2&&(n-2)%4==0,"Malformed DTC index or fault counter");
        else require(n>=3&&((sub!=0x0a&&sub!=0x15)||(r==2&&(n-3)%4==0)),"Malformed DTC report");
        if(sub==5){
            require(r==3&&n>=3&&(request[2]==255||reply[2]==request[2]),"Stored DTC response mismatch");
            require(!(n>3&&n<8)&&(request[2]!=255||((n==3)==(reply[2]==255))),"Truncated or invalid stored DTC");
            if(n>=8)require(n-8>=static_cast<unsigned>(reply[7])*2&&
                (request[2]==255||reply[7]!=0||n==8),"Inconsistent stored DID count");
        }
        if(sub==0x16||sub==0x1a){
            const auto offset=sub==0x16?2u:3u;
            require(r==3&&n>offset&&reply[offset]==request[2]&&(sub!=0x1a||(n-4)%4==0),"Extended record mismatch");
        }
        if(sub==0x17)require(r==4&&n>=4&&reply[2]==request[3]&&(n-4)%4==0,"User-defined DTC memory mismatch");
        if(sub==0x18||sub==0x19){
            require(r==7&&n>=7&&reply[2]==request[6]&&equal(reply.subspan(3,3),request.subspan(2,3)),"User-defined DTC identity mismatch");
            const auto selected=request[5];
            if(n>=8&&selected!=255&&(sub!=0x19||selected!=254))require(reply[7]==selected,"User-defined DTC record mismatch");
        }
        if(sub==9)require(r==5&&(n==3||(n==9&&equal(reply.subspan(5,3),request.subspan(2,3)))),"DTC severity identity mismatch");
        if(sub==0x0f||sub==0x13)require(r==3&&(n-3)%4==0,"Malformed legacy DTC list");
        if(sub==0x11||sub==0x12)require(r==3&&n==6,"Malformed legacy DTC count");
        if(sub==4||sub==6||sub==0x10){
            require(r==6&&n>=6&&equal(reply.subspan(2,3),request.subspan(2,3)),"UDS DTC identity mismatch");
            const auto selected=request[5];
            if(n>=7&&selected!=255&&(sub==4||selected!=254))require(reply[6]==selected,"UDS DTC record mismatch");
        }
        if(sub==0x42||sub==0x55||sub==0x56){
            require(r>=3&&n>=3&&reply[2]==request[2],"WWH functional group mismatch");
            if(sub==0x56)require(r==4&&n>=6&&reply[5]==request[3],"WWH readiness group mismatch");
        }
    }
    switch(request[0]){
    case 0x10:case 0x11:case 0x27:case 0x28:case 0x3e:case 0x85:case 0x31:
        require(request.size()>=2&&reply.size()>=2&&reply[1]==(request[1]&0x7f),"UDS subfunction mismatch");
        if(request[0]==0x31)require(request.size()>=4&&reply.size()>=4&&equal(request.subspan(2,2),reply.subspan(2,2)),"UDS routine identifier mismatch");
        break;
    default:break;
    }
    return reply;
}
V decode_did_layout(View reply,const Layout& layout){
    validate_did_layout(layout);
    std::size_t size=1;
    for(const auto& [did,len]:layout){(void)did;size+=2+len;}
    require(reply.size()==size&&reply[0]==0x62,"Multi-DID response length or service mismatch");
    Array rows;std::size_t offset=1;
    for(const auto& [did,len]:layout){
        require(be(reply.subspan(offset,2))==did,"Multi-DID response order or identifier mismatch");
        offset+=2;rows.push_back(did_row(did,reply.subspan(offset,len)));offset+=len;
    }
    return V{std::move(rows)};
}
void require_sample_identity(const V& rows,std::string_view expected,bool obd){
    require(valid_vin(expected),"Invalid expected sample VIN");
    const auto vin_hex=hex({reinterpret_cast<const std::uint8_t*>(expected.data()),expected.size()});
    for(const auto& row:rows.array()){
        const auto& did=row.at("did").string();const auto& data=row.at("data").string();
        if(did==(obd?"F802":"F190"))require(data==vin_hex,"Sample VIN differs from selected ECU");
        if(obd&&did=="F810")require(data=="01","Sample protocol differs from verified OBDonUDS");
    }
}
V decode_all_stored_records(View reply,const Catalog& catalog){
    validate_record_catalog(catalog);
    require(reply.size()>=3&&reply.size()<=max_payload&&reply[0]==0x59&&reply[1]==5,"Invalid stored record response");
    Array rows;
    if(reply.size()==3&&reply[2]==255)return V{std::move(rows)};
    std::set<unsigned> seen;std::size_t offset=2;
    while(offset<reply.size()){
        const auto start=offset;
        require(reply.size()-offset>=6,"Truncated stored record header");
        const auto record=reply[offset],status=reply[offset+4],count=reply[offset+5];
        const auto dtc=hex(reply.subspan(offset+1,3));
        require(record!=255&&seen.insert(record).second,"Invalid or duplicate stored record number");
        offset+=6;auto decoded=dids(reply,offset,count,catalog);
        rows.push_back(V{Object{{"record",num(record)},{"dtc",str(dtc)},{"status",num(status)},{"did_count",num(count)},
            {"dids",std::move(decoded)},{"raw_record",str(hex(reply.subspan(start,offset-start)))}}});
    }
    return V{std::move(rows)};
}
V decode_stored_records(unsigned record,View reply,const Catalog& catalog){
    require(record<=255,"Invalid stored record selector");
    validate_record_catalog(catalog);
    const Bytes request{0x19,5,static_cast<std::uint8_t>(record)};
    positive(request,reply);
    if(reply.size()==3)return V{Array{}};
    auto rows=decode_all_stored_records(reply,catalog);
    require(record==255||(rows.array().size()==1&&rows.array().front().at("record").unsigned_integer()==record),"Unexpected stored record");
    return rows;
}
Bytes extended_records_request(unsigned dtc,unsigned record,const Catalog& catalog){
    require((record>=1&&record<=239)||record==254||record==255,"Invalid extended data selector");
    validate_record_catalog(catalog,true);
    require(record>239||catalog.contains(static_cast<std::uint16_t>(record)),"Selected record length is undocumented");
    return dtc_request(6,dtc,record);
}
V decode_extended_records(unsigned dtc,unsigned record,View reply,const Catalog& catalog){
    const auto request=extended_records_request(dtc,record,catalog);positive(request,reply);
    Array rows;std::set<unsigned> seen;std::size_t offset=6;
    while(offset<reply.size()){
        const auto key=reply[offset++];
        const auto size=catalog.find(key);
        require(size!=catalog.end()&&seen.insert(key).second&&(record!=254||(key>=0x90&&key<=0x9f))&&
            (record>239||record==key)&&reply.size()-offset>=size->second,"Unexpected, unknown, duplicate or truncated extended record");
        rows.push_back(V{Object{{"record",num(key)},{"length",num(size->second)},
            {"data",str(hex(reply.subspan(offset,size->second)))}}});
        offset+=size->second;
    }
    return V{Object{{"dtc",str(hex_number(dtc,6))},{"status",num(reply[5])},{"requested_record",num(record)},
        {"records",V{std::move(rows)}},{"raw_response",str(hex(reply))}}};
}
V decode_snapshot_records(unsigned dtc,unsigned record,View reply,const Catalog& catalog){
    validate_record_catalog(catalog);const auto request=dtc_request(4,dtc,record);positive(request,reply);
    Array rows;std::set<unsigned> seen;std::size_t offset=6;
    while(offset<reply.size()){
        const auto start=offset;
        require(reply.size()-offset>=2,"Truncated snapshot header");
        const auto key=reply[offset],count=reply[offset+1];offset+=2;
        require(key!=255&&seen.insert(key).second&&(record==255||record==key),"Invalid, duplicate or unexpected snapshot record");
        auto decoded=dids(reply,offset,count,catalog);
        rows.push_back(V{Object{{"record",num(key)},{"did_count",num(count)},{"dids",std::move(decoded)},
            {"raw_record",str(hex(reply.subspan(start,offset-start)))}}});
    }
    return V{Object{{"dtc",str(hex_number(dtc,6))},{"status",num(reply[5])},{"requested_record",num(record)},
        {"records",V{std::move(rows)}},{"raw_response",str(hex(reply))}}};
}
}
