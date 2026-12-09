#include "j1979_mode09_review.hpp"
#include "j1979_mode09_availability.hpp"
#include "j1979_mode09_physical.hpp"
#include "native_evidence_io.hpp"
#include "native_json.hpp"
#include <algorithm>
#include <cctype>
#include <cstdint>
#include <iostream>
#include <span>
#include <sstream>
#include <locale>
#include <stdexcept>
#include <string>
#include <string_view>
#include <utility>
namespace cd::j1979::mode09 {
namespace {
using cd::json::Value;
void require(bool ok,const char* error){if(!ok)throw std::invalid_argument(error);}
bool uppercase_hex(std::string_view s)noexcept{
    for(char c:s)if(!(c>='0'&&c<='9')&&!(c>='A'&&c<='F'))return false;
    return true;
}
std::string encode_byte(unsigned value){
    constexpr char hex[]="0123456789ABCDEF";
    std::string result;
    result+=hex[(value>>4)&15];result+=hex[value&15];
    return result;
}
void validate(const Value& input,Review& out){
    cd::json::fields(input,{"schema","protocol","transport","adapter",
        "requested_baud","ecu_tx_can_id","ecu_rx_can_id","source","result",
        "page_count","supported_info_types","exchanges","vin_observed",
        "physical_vehicle_verified","ecu_identity_verified",
        "permits_programming","writes_executed"});
    require(input.at("schema").string()=="camarodiag-j1979-mode09-availability-can-v1",
        "Wrong Mode 09 evidence schema");
    require(input.at("protocol").string()=="SAE-J1979"&&
        input.at("transport").string()=="ISO-15765-4-CLASSIC-CAN",
        "Wrong protocol or transport");
    require((input.at("source").string()=="J2534_PHYSICAL_CAN_LINK"||
        input.at("source").string()=="SOCKETCAN_PHYSICAL_LINK"||
        input.at("source").string()=="ELM327_PHYSICAL_CAN_LINK")&&
        input.at("result").string()=="OBSERVED_SUPPORT_PAGES",
        "Wrong acquisition source or unsuccessful result");
    require(input.at("vin_observed").null()&&
        !input.at("physical_vehicle_verified").boolean()&&
        !input.at("ecu_identity_verified").boolean()&&
        !input.at("permits_programming").boolean()&&
        !input.at("writes_executed").boolean(),
        "Unsupported physical or write qualification");
    const auto& adapter=input.at("adapter").string();
    require(cd::json::valid_adapter_label(adapter),"Unbounded adapter name");
    const auto baud=input.at("requested_baud").unsigned_integer();
    require(baud==250000||baud==500000,"Unsupported CAN bitrate");
    const auto tx=input.at("ecu_tx_can_id").unsigned_integer();
    const auto rx=input.at("ecu_rx_can_id").unsigned_integer();
    require(tx<=0x1fffffff&&rx<=0x1fffffff&&
        physical_pair(static_cast<std::uint32_t>(tx),
                      static_cast<std::uint32_t>(rx)),
        "Evidence contains an unrelated or functional CAN address pair");
    const auto& source=input.at("source").string();
    if(source=="SOCKETCAN_PHYSICAL_LINK"){
        require(adapter.starts_with("SocketCAN:")&&adapter.size()>10&&adapter.size()<=25,
            "Invalid SocketCAN interface attribution");
        for(char ch:std::string_view(adapter).substr(10))
            require((ch>='a'&&ch<='z')||(ch>='A'&&ch<='Z')||
                (ch>='0'&&ch<='9')||ch=='_'||ch=='-'||ch=='.',"Invalid SocketCAN interface");
    }
    if(source=="ELM327_PHYSICAL_CAN_LINK"&&adapter.starts_with("ELM327:profile=")){
        require(adapter.size()==16&&adapter.back()>='6'&&adapter.back()<='9',"Invalid ELM profile");
        const auto p=adapter.back();
        require(baud==(p=='6'||p=='7'?500000u:250000u)&&(tx>0x7ff)==(p=='7'||p=='9'),
            "ELM profile does not match CAN scope");
    }
    const auto count=input.at("page_count").unsigned_integer();
    require(count>=1&&count<=8,"Invalid Mode 09 page count");
    const auto& exchanges=input.at("exchanges").array();
    const auto& listed=input.at("supported_info_types").array();
    require(exchanges.size()==count&&listed.size()<=256,"Unbounded evidence pages");
    std::vector<std::uint8_t> rebuilt;
    rebuilt.reserve(256);
    for(std::size_t i=0;i<count;++i){
        const auto& exchange=exchanges[i];
        cd::json::fields(exchange,{"page_base","request_hex","response_hex"});
        const unsigned base=static_cast<unsigned>(i*0x20);
        require(exchange.at("page_base").unsigned_integer()==base,
            "Out of order Mode 09 page");
        const auto& request=exchange.at("request_hex").string();
        const auto& reply=exchange.at("response_hex").string();
        require(request.size()==4&&reply.size()==12&&
            uppercase_hex(request)&&uppercase_hex(reply)&&
            request=="09"+encode_byte(base),"Wrong Mode 09 request");
        Page page;
        require(decode(request,reply,page),"Malformed Mode 09 response");
        require(i+1<count?page.next:!page.next,
            "Missing or unexpected continuation page");
        rebuilt.insert(rebuilt.end(),page.types.begin(),page.types.end());
    }
    require(listed.size()==rebuilt.size(),"InfoType count differs from raw replies");
    for(std::size_t i=0;i<rebuilt.size();++i)
        require(listed[i].unsigned_integer()==rebuilt[i],
            "InfoTypes differ from exact responses");
    out.pages=count;out.supported=std::move(rebuilt);
}
}
bool replay_can_report(std::string_view source,Review& review)noexcept{
    review={};
    if(source.empty()||source.size()>64u*1024u)return false;
    try{
        auto parsed=cd::json::parse(source,64u*1024u);
        Review candidate{};
        validate(parsed,candidate);
        char digest[65]{};
        const auto* bytes=reinterpret_cast<const unsigned char*>(source.data());
        if(!cd::evidenceio::sha256({bytes,source.size()},digest))return false;
        candidate.source_sha256=digest;
        std::transform(candidate.source_sha256.begin(),
            candidate.source_sha256.end(),candidate.source_sha256.begin(),
            [](unsigned char c){return static_cast<char>(std::toupper(c));});
        review=std::move(candidate);
        return true;
    }catch(...){return false;}
}
std::string review_report(const Review& r){
    require(r.pages>=1&&r.pages<=8&&r.supported.size()<=256&&
        r.source_sha256.size()==64&&uppercase_hex(r.source_sha256),
        "Invalid replay result");
    std::ostringstream o;
    o.imbue(std::locale::classic());
    o<<"{\"schema\":\"camarodiag-j1979-mode09-evidence-review-v1\","
     <<"\"protocol\":\"SAE-J1979\","
     <<"\"source_schema\":\"camarodiag-j1979-mode09-availability-can-v1\","
     <<"\"source_sha256\":\""<<r.source_sha256<<"\","
     <<"\"result\":\"CONSISTENT_OFFLINE\","
     <<"\"page_count\":"<<r.pages<<","
     <<"\"info_type_count\":"<<r.supported.size()<<","
     <<"\"supported_info_types\":[";
    for(std::size_t i=0;i<r.supported.size();++i){
        if(i)o<<',';
        o<<static_cast<unsigned>(r.supported[i]);
    }
    o<<"],\"physical_vehicle_verified\":false,"
     <<"\"ecu_identity_verified\":false,"
     <<"\"permits_programming\":false,"
     <<"\"authenticity_verified\":false}\n";
    return o.str();
}
int verify_can_report_cli(int argc,char** argv)noexcept{
    if(argc!=4||!argv||!argv[1]||!argv[2]||!argv[3]||
        std::string_view(argv[1])!="--verify-j1979-mode09-report"||
        !*argv[2]||!*argv[3]){
        std::cerr<<"Usage: --verify-j1979-mode09-report INPUT.json NEW_REVIEW.json\n";
        return 2;
    }
    cd::evidenceio::Snapshot evidence{},again{};
    if(!cd::evidenceio::read_snapshot(argv[2],64u*1024u,evidence)){
        std::cerr<<"Mode 09 source must be a bounded stable regular file\n";
        return 2;
    }
    try{
        Review result{};
        std::string_view source(reinterpret_cast<const char*>(evidence.bytes.get()),
                                evidence.length);
        if(!replay_can_report(source,result)){
            std::cerr<<"Mode 09 report does not match its ECU response evidence\n";
            return 2;
        }
        auto output=review_report(result);
        if(!cd::evidenceio::read_snapshot(argv[2],64u*1024u,again)||
           !cd::evidenceio::same_snapshot(evidence,again)){
            std::cerr<<"Mode 09 source changed during review\n";return 2;
        }
        const auto* bytes=reinterpret_cast<const unsigned char*>(output.data());
        if(!cd::evidenceio::create_new(argv[3],{bytes,output.size()})){
            std::cerr<<"Mode 09 review must be saved to a new file\n";
            return 2;
        }
        return 0;
    }catch(...){
        std::cerr<<"Mode 09 offline report review failed\n";
        return 2;
    }
}
}
