#include "doip_wire.hpp"
#include <algorithm>
#include <charconv>
#include <set>
#include <utility>
namespace cd::doip {
namespace {
using V=json::Value;
using Object=V::Object;
using Array=V::Array;
void require(bool b,const char* why){if(!b)throw Error(why);}
V str(std::string_view s){return V{std::string(s)};}
V num(std::uint64_t n){return V{json::Integer{std::to_string(n)}};}
unsigned be(View v){unsigned n=0;for(auto b:v)n=(n<<8)|b;return n;}
bool version_valid(unsigned v){return v==2||v==3||v==4;}
bool digit(char c){return (c>='0'&&c<='9')||(c>='a'&&c<='f')||(c>='A'&&c<='F');}
unsigned number(std::string_view s,unsigned base){
    unsigned n{};const auto [end,ec]=std::from_chars(s.data(),s.data()+s.size(),n,static_cast<int>(base));
    require(!s.empty()&&ec==std::errc{}&&end==s.data()+s.size(),"Invalid numeric field");return n;
}
std::vector<std::string_view> split(std::string_view s,char delimiter,std::size_t maximum){
    std::vector<std::string_view> result;
    for(;;){
        require(result.size()<maximum,"Too many fields");
        const auto i=s.find(delimiter);result.push_back(s.substr(0,i));
        if(i==s.npos)break;
        s.remove_prefix(i+1);
    }
    return result;
}
Layout lengths(std::string_view text,unsigned digits,std::size_t maximum,unsigned max_key,unsigned max_length){
    Layout out;std::set<unsigned> seen;
    for(auto field:split(text,',',maximum)){
        const auto parts=split(field,':',2);
        require(parts.size()==2&&parts[0].size()==digits&&parts[1].size()>=1&&parts[1].size()<=4&&
            std::all_of(parts[0].begin(),parts[0].end(),digit)&&
            std::all_of(parts[1].begin(),parts[1].end(),[](char x){return x>='0'&&x<='9';}),"Expected hexadecimal identifier and decimal length");
        const auto key=number(parts[0],16),len=number(parts[1],10);
        require(key<=max_key&&(digits!=2||key>0)&&len>0&&len<=max_length&&seen.insert(key).second,
            "Duplicate identifier or invalid length");
        out.emplace_back(static_cast<std::uint16_t>(key),static_cast<std::uint16_t>(len));
    }
    return out;
}
}
Refusal::Refusal(std::string value,std::uint8_t refusal_code):
    Error("DoIP "+value+" 0x"+hex_number(refusal_code,2)),layer(std::move(value)),code(refusal_code){
    require(layer=="header_nack"||layer=="routing_denied"||layer=="diagnostic_nack","Invalid DoIP refusal layer");
}
bool valid_vin(std::string_view s){
    return s.size()==17&&std::all_of(s.begin(),s.end(),[](char c){
        return (c>='0'&&c<='9')||(c>='A'&&c<='Z'&&c!='I'&&c!='O'&&c!='Q');});
}
std::string hex(View data){
    constexpr char digits[]="0123456789ABCDEF";
    require(data.size()<=max_payload+8,"Hex data exceeds DoIP frame bound");
    std::string result;result.reserve(data.size()*2);
    for(auto b:data){result+=digits[b>>4];result+=digits[b&15];}return result;
}
std::string hex_number(std::uint32_t n,unsigned count){
    require(count>0&&count<=8,"Invalid hexadecimal width");
    constexpr char digits[]="0123456789ABCDEF";
    std::string out(count,'0');
    for(unsigned i=count;i>0;--i){out[i-1]=digits[n&15];n>>=4;}
    require(n==0,"Hexadecimal number exceeds width");return out;
}
Bytes encode(unsigned version,unsigned kind,View body){
    require((version_valid(version)||version==255)&&kind<=65535&&body.size()<=max_payload,"Invalid DoIP header");
    const auto len=static_cast<std::uint32_t>(body.size());
    Bytes out;out.reserve(8+len);
    out.push_back(static_cast<std::uint8_t>(version));out.push_back(static_cast<std::uint8_t>(version^255));
    out.push_back(static_cast<std::uint8_t>(kind>>8));out.push_back(static_cast<std::uint8_t>(kind));
    for(unsigned i=4;i>0;--i)out.push_back(static_cast<std::uint8_t>(len>>(8*(i-1))));
    out.insert(out.end(),body.begin(),body.end());return out;
}
Header header(View raw){
    require(raw.size()==8,"Incomplete DoIP header");
    const auto length=be(raw.subspan(4));
    require(version_valid(raw[0])&&(raw[0]^raw[1])==255&&length<=max_payload,"Invalid DoIP header");
    return {raw[0],static_cast<std::uint16_t>(be(raw.subspan(2,2))),length};
}
Packet decode(View raw){
    require(raw.size()>=8,"Incomplete DoIP header");
    const auto h=header(raw.first(8));
    require(raw.size()==8u+h.length,"Invalid DoIP length");return {h,raw.subspan(8)};
}
void require_no_header_nack(const Packet& p){
    if(p.header.kind!=0)return;
    require(p.body.size()==1&&p.body[0]<5,"Malformed generic DoIP header NACK");
    throw Refusal("header_nack",p.body[0]);
}
Bytes discovery_request(const std::optional<std::string>& vin,const std::optional<Eid>& eid){
    require(!vin||!eid,"Choose VIN or EID, not both");
    if(vin){
        require(valid_vin(*vin),"Invalid expected VIN");
        return encode(255,3,{reinterpret_cast<const std::uint8_t*>(vin->data()),vin->size()});
    }
    if(eid)return encode(255,2,*eid);
    return encode(255,1);
}
Gateway parse_identity(std::string_view host,View raw,const std::optional<std::string>& expected){
    const auto p=decode(raw);require_no_header_nack(p);
    const auto b=p.body;
    require(p.header.kind==4&&(b.size()==32||b.size()==33),"Invalid vehicle identification response");
    const auto raw_vin=b.first(17);
    const auto blank=[&](unsigned byte){return std::all_of(raw_vin.begin(),raw_vin.end(),[&](unsigned v){return v==byte;});};
    std::optional<std::string> vin;
    if(!blank(0)&&!blank(255)){
        vin=std::string(reinterpret_cast<const char*>(raw_vin.data()),raw_vin.size());
        require(valid_vin(*vin),"Invalid announced VIN");
    }
    require(!expected||expected==vin,"Announced VIN differs from selected vehicle");
    return {std::string(host),std::move(vin),static_cast<std::uint16_t>(be(b.subspan(17,2))),p.header.version,
        hex(b.subspan(19,6)),hex(b.subspan(25,6)),b[31],b.size()==33?std::optional<std::uint8_t>(b[32]):std::nullopt};
}
bool Gateway::same_identity(const Gateway& b)const{
    return host==b.host&&vin==b.vin&&logical_address==b.logical_address&&version==b.version&&eid==b.eid&&gid==b.gid;
}
V gateway_json(const Gateway& g){
    return V{Object{{"host",str(g.host)},{"vin",g.vin?str(*g.vin):V{}},{"logical_address",num(g.logical_address)},
        {"version",num(g.version)},{"eid",str(g.eid)},{"gid",str(g.gid)},{"further_action",num(g.further_action)},
        {"sync_status",g.sync_status?num(*g.sync_status):V{}}}};
}
V parse_status(View raw,unsigned version,bool power){
    const auto p=decode(raw);
    require(p.header.version==version,"Gateway version changed");require_no_header_nack(p);
    const auto b=p.body;
    if(power){
        require(p.header.kind==0x4004&&b.size()==1&&b[0]<=2,"Invalid diagnostic power mode");
        return V{Object{{"power_mode",num(b[0])}}};
    }
    require(p.header.kind==0x4002&&(b.size()==3||b.size()==7)&&b[0]<=1&&b[2]<=b[1],"Invalid entity status");
    return V{Object{{"node_type",num(b[0])},{"max_sockets",num(b[1])},{"current_sockets",num(b[2])},
        {"max_data_size",b.size()==7?num(be(b.subspan(3))):V{}}}};
}
void validate_did_layout(const Layout& layout,bool monitor){
    require(layout.size()>=2&&layout.size()<=32,"Expected 2..32 DIDs");
    std::set<unsigned> seen;std::size_t size=1;
    for(const auto& [did,len]:layout){
        require(len>=1&&len<=4096&&seen.insert(did).second,"Invalid or duplicate DID length");size+=2+len;
    }
    require(size<=(monitor?4096u:65536u),"DID response exceeds limit");
}
Layout parse_did_layout(std::string_view text){
    auto out=lengths(text,4,32,65535,4096);validate_did_layout(out);return out;
}
Catalog parse_stored_did_lengths(std::string_view text){
    const auto rows=lengths(text,4,255,65535,4096);return {rows.begin(),rows.end()};
}
Catalog parse_extended_record_lengths(std::string_view text){
    const auto rows=lengths(text,2,239,239,4090);return {rows.begin(),rows.end()};
}
std::vector<std::uint16_t> parse_ecu_inventory(std::string_view text){
    std::vector<std::uint16_t> out;std::set<unsigned> seen;
    for(auto s:split(text,',',16)){
        require(s.size()==4&&std::all_of(s.begin(),s.end(),digit),"Supply explicit four-digit logical ECU addresses");
        const auto n=number(s,16);require(seen.insert(n).second,"Duplicate ECU address");out.push_back(static_cast<std::uint16_t>(n));
    }
    return out;
}
std::vector<Bytes> parse_commands(std::string_view text){
    // Historical sequence parser only. No command is transmitted here.
    require(text.size()<=65536,"Oversize command sequence text");
    std::vector<Bytes> out;std::size_t total=0;
    for(auto s:split(text,';',16)){
        std::string compact;
        for(char c:s){
            if(c==' '||c=='\t'||c=='\n'||c=='\r'||c=='\v'||c=='\f')continue;
            require(digit(c),"Invalid hexadecimal command");compact+=c;
        }
        require(!compact.empty()&&compact.size()%2==0&&compact.size()/2<=4091-total,"Invalid command sequence size");
        Bytes row;row.reserve(compact.size()/2);
        for(std::size_t i=0;i<compact.size();i+=2)row.push_back(static_cast<std::uint8_t>(number(std::string_view(compact).substr(i,2),16)));
        total+=row.size();out.push_back(std::move(row));
    }
    return out;
}
V dtc_status_flags(unsigned status,unsigned availability){
    require(status<=255&&availability<=255,"Invalid DTC status mask");
    constexpr std::array<std::string_view,8> names{"test_failed","test_failed_this_operation_cycle","pending_dtc","confirmed_dtc",
        "test_not_completed_since_last_clear","test_failed_since_last_clear","test_not_completed_this_operation_cycle","warning_indicator_requested"};
    Array rows;for(unsigned i=0;i<names.size();++i)if((status&availability)&(1u<<i))rows.push_back(str(names[i]));
    return V{std::move(rows)};
}
V dtc_filter(unsigned mask,unsigned availability){
    require(mask<=255&&availability<=255,"Invalid DTC filter mask");
    const auto effective=mask&availability;
    return V{Object{{"requested_mask",num(mask)},{"availability_mask",num(availability)},
        {"effective_mask",num(effective)},{"filter_available",V{effective!=0}}}};
}
}
