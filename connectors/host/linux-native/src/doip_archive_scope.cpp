#include "doip_archive.hpp"
#include "native_evidence_io.hpp"
#include <algorithm>
#include <array>
#include <chrono>
#include <stdexcept>
namespace cd::doip_archive {
namespace {
using V=json::Value;
using Object=V::Object;
void require(bool ok,const char* why){if(!ok)throw std::invalid_argument(why);}
bool hex_digit(char c){return(c>='0'&&c<='9')||(c>='A'&&c<='F')||(c>='a'&&c<='f');}
bool vin_char(char c){return(c>='0'&&c<='9')||(c>='A'&&c<='Z'&&c!='I'&&c!='O'&&c!='Q');}
std::string upper(std::string value){
    for(char& c:value)if(c>='a'&&c<='f')c=static_cast<char>(c-'a'+'A');
    return value;
}
std::uint32_t from_hex(const V& v,unsigned low,unsigned high){
    const auto& text=v.string();
    require(text.size()>=low&&text.size()<=high&&std::all_of(text.begin(),text.end(),hex_digit),"Invalid hexadecimal DoIP profile field");
    std::uint32_t result=0;
    for(char c:upper(text))result=(result<<4)|static_cast<unsigned>(c<='9'?c-'0':c-'A'+10);
    return result;
}
std::uint32_t bounded(const V& v,std::uint32_t maximum){
    const auto n=v.unsigned_integer();
    require(n<=maximum,"DoIP scope number exceeds allowed range");
    return static_cast<std::uint32_t>(n);
}
V str(std::string_view s){return V{std::string(s)};}
V number(std::uint32_t n){return V{json::Integer{std::to_string(n)}};}
unsigned digits(std::string_view text,std::size_t offset,unsigned count){
    require(offset<=text.size()&&count<=text.size()-offset,"Invalid capture timestamp");
    unsigned n=0;
    for(const char c:text.substr(offset,count)){
        require(c>='0'&&c<='9',"Invalid capture timestamp");
        n=n*10+static_cast<unsigned>(c-'0');
    }
    return n;
}
}
void Scope::validate()const{
    require(vin.size()==17&&std::all_of(vin.begin(),vin.end(),vin_char),"Invalid VIN");
    require(identity_hex.size()>=2&&identity_hex.size()<=512&&identity_hex.size()%2==0&&
        std::all_of(identity_hex.begin(),identity_hex.end(),[](char c){return(c>='0'&&c<='9')||(c>='A'&&c<='F');}),
        "Invalid ECU identity");
    require(identity_hex.find_first_not_of('0')!=std::string::npos&&identity_hex.find_first_not_of('F')!=std::string::npos,
        "Placeholder ECU identity");
    constexpr std::array<std::string_view,5> regions{"CALIBRATION","PROGRAM_FLASH","DATA_FLASH","EXTERNAL_EEPROM","OTHER"};
    require(length>=1&&length<=max_region_bytes&&block_size>=1&&block_size<=256&&
        std::uint64_t(start)+length<=(std::uint64_t{1}<<32)&&tester!=gateway&&tester!=ecu&&identity_did!=0xf190&&
        std::find(regions.begin(),regions.end(),region)!=regions.end(),"Invalid DoIP ECU memory scope");
}
Scope parse_profile(const V& v){
    json::fields(v,{"vin","gateway","tester","ecu","identityDid","identityHex","startAddress","lengthBytes","blockSize","region"});
    Scope s;
    s.vin=v.at("vin").string();
    s.gateway=static_cast<std::uint16_t>(from_hex(v.at("gateway"),4,4));
    s.tester=static_cast<std::uint16_t>(from_hex(v.at("tester"),4,4));
    s.ecu=static_cast<std::uint16_t>(from_hex(v.at("ecu"),4,4));
    s.identity_did=static_cast<std::uint16_t>(from_hex(v.at("identityDid"),4,4));
    s.identity_hex=upper(v.at("identityHex").string());
    s.start=from_hex(v.at("startAddress"),1,8);
    s.length=bounded(v.at("lengthBytes"),max_region_bytes);
    s.block_size=bounded(v.at("blockSize"),256);
    s.region=v.at("region").string();
    s.validate();return s;
}
Scope load_scope(const std::filesystem::path& path){
    cd::evidenceio::Snapshot a{},b{};
    require(cd::evidenceio::read_snapshot(path.c_str(),max_profile_bytes,a)&&
        cd::evidenceio::read_snapshot(path.c_str(),max_profile_bytes,b)&&cd::evidenceio::same_snapshot(a,b),
        "Invalid or unstable DoIP profile");
    return parse_profile(json::parse({reinterpret_cast<const char*>(a.bytes.get()),a.length},max_profile_bytes));
}
Scope parse_manifest_scope(const V& v){
    json::fields(v,{"Vin","Gateway","Tester","Ecu","IdentityDid","IdentityHex","Start","Length","BlockSize","Region"});
    Scope s;
    s.vin=v.at("Vin").string();s.identity_hex=v.at("IdentityHex").string();s.region=v.at("Region").string();
    s.gateway=static_cast<std::uint16_t>(bounded(v.at("Gateway"),65535));
    s.tester=static_cast<std::uint16_t>(bounded(v.at("Tester"),65535));
    s.ecu=static_cast<std::uint16_t>(bounded(v.at("Ecu"),65535));
    s.identity_did=static_cast<std::uint16_t>(bounded(v.at("IdentityDid"),65535));
    s.start=bounded(v.at("Start"),UINT32_MAX);
    s.length=bounded(v.at("Length"),max_region_bytes);s.block_size=bounded(v.at("BlockSize"),256);
    s.validate();return s;
}
json::Value scope_json(const Scope& s){
    s.validate();
    return V{Object{{"Vin",str(s.vin)},{"Gateway",number(s.gateway)},{"Tester",number(s.tester)},
        {"Ecu",number(s.ecu)},{"IdentityDid",number(s.identity_did)},{"IdentityHex",str(s.identity_hex)},
        {"Start",number(s.start)},{"Length",number(s.length)},{"BlockSize",number(s.block_size)},{"Region",str(s.region)}}};
}
void validate_timestamp(std::string_view t){
    require(t.size()>=20&&t.size()<=35&&t[4]=='-'&&t[7]=='-'&&t[10]=='T'&&t[13]==':'&&t[16]==':',
        "Invalid capture timestamp");
    const auto y=digits(t,0,4),m=digits(t,5,2),d=digits(t,8,2);
    const std::chrono::year_month_day date{std::chrono::year(static_cast<int>(y)),
        std::chrono::month(m),std::chrono::day(d)};
    require(y>=1&&date.ok()&&digits(t,11,2)<=23&&digits(t,14,2)<=59&&digits(t,17,2)<=59,
        "Invalid capture timestamp");
    std::size_t pos=19;
    if(t[pos]=='.'){
        const auto start=++pos;
        while(pos<t.size()&&t[pos]>='0'&&t[pos]<='9')++pos;
        require(pos-start>=1&&pos-start<=9,"Invalid capture timestamp precision");
    }
    require(pos<t.size(),"Capture timestamp needs explicit timezone");
    if(t[pos]=='Z')require(pos+1==t.size(),"Invalid capture timezone");
    else require((t[pos]=='+'||t[pos]=='-')&&pos+6==t.size()&&t[pos+3]==':'&&
        digits(t,pos+1,2)<=23&&digits(t,pos+4,2)<=59,"Invalid capture timezone");
}
}
