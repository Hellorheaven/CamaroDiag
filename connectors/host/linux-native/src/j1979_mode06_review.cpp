#include "j1979_mode06_review.hpp"
#include "j1979_mode06_physical.hpp"
#include "j1979_monitor_scaling.h"
#include "j1979_policy.h"
#include "native_evidence_io.hpp"
#include "native_json.hpp"
#include <algorithm>
#include <array>
#include <cctype>
#include <charconv>
#include <cstdint>
#include <iostream>
#include <span>
#include <stdexcept>
#include <string>
#include <string_view>
#include <vector>
#include <utility>

namespace cd::j1979::mode06 {
namespace {
using cd::json::Value;
void require(bool yes,const char* why) {
    if(!yes)throw std::invalid_argument(why);
}
bool upper_hex(std::string_view value) {
    return !value.empty()&&value.size()%2==0&&
        std::all_of(value.begin(),value.end(),[](char c) {
            return (c>='0'&&c<='9')||(c>='A'&&c<='F');
        });
}
std::vector<std::uint8_t> unhex(std::string_view input,std::size_t maximum) {
    require(input.size()<=maximum*2&&upper_hex(input),"Uncanonical Mode 06 application bytes");
    std::vector<std::uint8_t> decoded;
    decoded.reserve(input.size()/2);
    for(std::size_t i=0;i<input.size();i+=2) {
        auto nibble=[](char ch)->unsigned {
            return ch>='0'&&ch<='9'?static_cast<unsigned>(ch-'0'):
                static_cast<unsigned>(ch-'A'+10);
        };
        decoded.push_back(static_cast<std::uint8_t>(nibble(input[i])*16+nibble(input[i+1])));
    }
    return decoded;
}
Value text(std::string_view s){return Value{std::string(s)};}
Value number(std::uint64_t n){return Value{cd::json::Integer{std::to_string(n)}};}
bool ifname(std::string_view s) {
    if(s.empty()||s.size()>15)return false;
    for(char ch:s)if(!(ch>='a'&&ch<='z')&&!(ch>='A'&&ch<='Z')&&
        !(ch>='0'&&ch<='9')&&ch!='-'&&ch!='_'&&ch!='.')return false;
    return true;
}
void validate(const Value& root,Review& proof) {
    cd::json::fields(root,{"schema","protocol","transport","source","adapter",
        "requested_baud","ecu_tx_can_id","ecu_rx_can_id","result",
        "selected_mid","request_hex","response_hex","supported_mids",
        "availability","records","vin_observed","physical_vehicle_verified",
        "ecu_identity_verified","monitor_verdict","permits_programming",
        "writes_executed"});
    require(root.at("schema").string()=="camarodiag-j1979-mode06-read-can-v1"&&
        root.at("protocol").string()=="SAE-J1979"&&
        root.at("transport").string()=="ISO-15765-4-CLASSIC-CAN"&&
        root.at("result").string()=="OBSERVED_MONITOR_TESTS",
        "Unexpected physical Mode 06 acquisition schema");
    const auto& source=root.at("source").string();
    require(source=="J2534_PHYSICAL_CAN_LINK"||
        source=="SOCKETCAN_PHYSICAL_LINK"||
        source=="ELM327_PHYSICAL_CAN_LINK",
        "Unrecognized SAE J1979 Mode 06 acquisition source");
    const auto& adapter=root.at("adapter").string();
    require(cd::json::valid_adapter_label(adapter),
        "Mode 06 adapter identity absent or unbounded");
    if(source=="SOCKETCAN_PHYSICAL_LINK")
        require(adapter.starts_with("SocketCAN:")&&ifname(
            std::string_view(adapter).substr(10)),
            "SocketCAN source must identify one exact interface");
    require(root.at("vin_observed").null()&&
        !root.at("physical_vehicle_verified").boolean()&&
        !root.at("ecu_identity_verified").boolean()&&
        root.at("monitor_verdict").null()&&
        !root.at("permits_programming").boolean()&&
        !root.at("writes_executed").boolean(),
        "Unverified ECU identity, monitor verdict or mutation asserted");
    const auto baud=root.at("requested_baud").unsigned_integer();
    require(baud==250000||baud==500000,"Unsupported Mode 06 classic CAN bitrate");
    const auto tx=root.at("ecu_tx_can_id").unsigned_integer();
    const auto rx=root.at("ecu_rx_can_id").unsigned_integer();
    require(tx<=0x1fffffffu&&rx<=0x1fffffffu&&
        cd_j1979_native_physical_pair(static_cast<std::uint32_t>(tx),
            static_cast<std::uint32_t>(rx),tx>0x7ffu),
        "Mode 06 report uses an unrelated or functional CAN address");

    if(source=="ELM327_PHYSICAL_CAN_LINK"&&adapter.starts_with("ELM327:profile=")){
        require(adapter.size()==16&&adapter.back()>='6'&&adapter.back()<='9',"Invalid ELM profile");
        const char profile=adapter.back();
        require(baud==(profile=='6'||profile=='7'?500000u:250000u)&&
            (tx>0x7ffu)==(profile=='7'||profile=='9'),"ELM profile contradicts bitrate or addressing");
    }
    const auto& pages=root.at("availability").array();
    require(pages.size()>=1&&pages.size()<=8,
        "Mode 06 selected ECU support pages incomplete");
    std::vector<std::uint8_t> inventory;
    for(std::size_t i=0;i<pages.size();++i) {
        const auto& sourcePage=pages[i];
        cd::json::fields(sourcePage,{"base_mid","request_hex","response_hex"});
        require(sourcePage.at("base_mid").unsigned_integer()==i*32,
            "Mode 06 support pages are out of order");
        const auto& txHex=sourcePage.at("request_hex").string();
        const auto& rxHex=sourcePage.at("response_hex").string();
        const auto txBytes=unhex(txHex,2),rxBytes=unhex(rxHex,6);
        Page decoded{};
        require(decode_page(txBytes,rxBytes,decoded)&&
            txBytes.size()==2&&txBytes[1]==i*32&&
            decoded.request_hex==txHex&&decoded.response_hex==rxHex&&
            (i+1<pages.size()?decoded.next:!decoded.next),
            "Mode 06 availability does not match exact ECU bytes");
        inventory.insert(inventory.end(),decoded.mids.begin(),decoded.mids.end());
    }
    const auto& declared=root.at("supported_mids").array();
    require(declared.size()==inventory.size()&&declared.size()<=255,
        "Mode 06 selected ECU inventory length differs from raw pages");
    for(std::size_t i=0;i<inventory.size();++i)
        require(declared[i].unsigned_integer()==inventory[i],
            "Mode 06 declared MID was not advertised by ECU");

    const auto selected=root.at("selected_mid").unsigned_integer();
    require(selected>=1&&selected<=255&&selected%32!=0 &&
        std::find(inventory.begin(),inventory.end(),static_cast<std::uint8_t>(selected))!=
            inventory.end(),"Mode 06 data requested an unadvertised MID");
    const auto& request=root.at("request_hex").string();
    const auto& response=root.at("response_hex").string();
    const auto requestBytes=unhex(request,2),responseBytes=unhex(response,4095);
    require(requestBytes.size()==2&&requestBytes[0]==6&&requestBytes[1]==selected &&
        responseBytes.size()<=4095,
        "Mode 06 test request does not match selected MID");
    const auto count=j1979_monitor_selected_count(
        requestBytes.data(),responseBytes.data(),responseBytes.size());
    require(count>=1&&count<=454,"Malformed physical Mode 06 test records");
    const auto& rows=root.at("records").array();
    require(rows.size()==count,"Mode 06 record count not correlated to raw ECU bytes");
    for(std::size_t i=0;i<count;++i) {
        j1979_monitor_record decoded{};
        require(j1979_monitor_decode(requestBytes.data(),responseBytes.data(),
            responseBytes.size(),i,&decoded),"Mode 06 raw test replay failed");
        const auto& row=rows[i];
        cd::json::fields(row,{"record_index","monitor_id","test_id",
            "unit_scaling_id","value_encoded","minimum_encoded",
            "maximum_encoded","scaled"});
        require(row.at("record_index").unsigned_integer()==i &&
            row.at("monitor_id").unsigned_integer()==decoded.monitor_id &&
            row.at("test_id").unsigned_integer()==decoded.test_id &&
            row.at("unit_scaling_id").unsigned_integer()==decoded.scaling_id &&
            row.at("value_encoded").unsigned_integer()==decoded.encoded_value &&
            row.at("minimum_encoded").unsigned_integer()==decoded.encoded_minimum &&
            row.at("maximum_encoded").unsigned_integer()==decoded.encoded_maximum,
            "Mode 06 decoded test fields disagree with original bytes");
        const auto& scaled=row.at("scaled");
        if(!decoded.scaled) {
            require(scaled.null(),"Unknown monitor UASID invented a scaling rule");
            continue;
        }
        cd::json::fields(scaled,{"definition","unit","value","minimum",
            "maximum","numeric_relation","monitor_verdict"});
        require(scaled.at("definition").string()=="ISO15031-5:2006-ANNEX-E-SUBSET"&&
            scaled.at("unit").string()==decoded.unit&&
            scaled.at("value").finite_number()==decoded.value&&
            scaled.at("minimum").finite_number()==decoded.minimum&&
            scaled.at("maximum").finite_number()==decoded.maximum&&
            scaled.at("numeric_relation").string()==
                j1979_monitor_relation_name(decoded.relation)&&
            scaled.at("monitor_verdict").null(),
            "Mode 06 scaled monitor fields disagree with exact RX");
    }
    proof.selected_mid=static_cast<std::uint8_t>(selected);
    proof.availability_pages=static_cast<unsigned>(pages.size());
    proof.record_count=static_cast<unsigned>(count);
    proof.ecu_tx_can_id=static_cast<std::uint32_t>(tx);
    proof.ecu_rx_can_id=static_cast<std::uint32_t>(rx);
}
}
bool replay_physical_report(std::string_view input,Review& out) noexcept {
    out={};
    if(input.size()<2||input.size()>max_selected_report)return false;
    try {
        const auto root=cd::json::parse_report(input,max_selected_report);
        Review proof{};
        validate(root,proof);
        char digest[65]{};
        const auto* bytes=reinterpret_cast<const unsigned char*>(input.data());
        if(!cd::evidenceio::sha256({bytes,input.size()},digest))return false;
        proof.source_sha256=digest;
        std::transform(proof.source_sha256.begin(),proof.source_sha256.end(),
            proof.source_sha256.begin(),[](unsigned char c){
                return static_cast<char>(std::toupper(c));
            });
        out=std::move(proof);
        return true;
    }catch(...){return false;}
}
std::string review_report(const Review& proof) {
    require(proof.source_sha256.size()==64&&proof.availability_pages>=1&&
        proof.availability_pages<=8&&proof.record_count>=1&&proof.record_count<=454,
        "Mode 06 review certificate incomplete");
    const Value report{Value::Object{
        {"schema",text("camarodiag-j1979-mode06-review-v1")},
        {"protocol",text("SAE-J1979")},
        {"source_schema",text("camarodiag-j1979-mode06-read-can-v1")},
        {"source_sha256",text(proof.source_sha256)},
        {"result",text("CONSISTENT_OFFLINE")},
        {"selected_mid",number(proof.selected_mid)},
        {"availability_pages",number(proof.availability_pages)},
        {"record_count",number(proof.record_count)},
        {"ecu_tx_can_id",number(proof.ecu_tx_can_id)},
        {"ecu_rx_can_id",number(proof.ecu_rx_can_id)},
        {"physical_vehicle_verified",Value{false}},
        {"ecu_identity_verified",Value{false}},
        {"authenticity_verified",Value{false}},
        {"monitor_verdict",Value{}},
        {"permits_programming",Value{false}}
    }};
    return cd::json::serialize(report,64u*1024u)+"\n";
}
int verify_physical_cli(int argc,char** argv) noexcept {
    if(argc!=4||!argv||!argv[1]||!argv[2]||!argv[3]||
        std::string_view(argv[1])!="--verify-j1979-mode06-report"||
        !*argv[2]||!*argv[3]){
        std::cerr<<"Usage: --verify-j1979-mode06-report SOURCE.json NEW_REVIEW.json\n";
        return 2;
    }
    cd::evidenceio::Snapshot snapshot{},again{};
    if(!cd::evidenceio::read_snapshot(argv[2],max_selected_report,snapshot)) {
        std::cerr<<"Mode 06 source must be a bounded regular file\n";return 2;
    }
    try {
        Review result{};
        const std::string_view source(
            reinterpret_cast<const char*>(snapshot.bytes.get()),snapshot.length);
        if(!replay_physical_report(source,result)) {
            std::cerr<<"Invalid physical Mode 06 ECU evidence\n";return 2;
        }
        const auto report=review_report(result);
        if(!cd::evidenceio::read_snapshot(argv[2],max_selected_report,again)||
           !cd::evidenceio::same_snapshot(snapshot,again)){
            std::cerr<<"Mode 06 source changed during review\n";return 2;
        }
        const auto* bytes=reinterpret_cast<const unsigned char*>(report.data());
        if(!cd::evidenceio::create_new(argv[3],{bytes,report.size()})){
            std::cerr<<"Mode 06 proof destination must be a new file\n";return 2;
        }
        return 0;
    }catch(...){std::cerr<<"Mode 06 evidence review failed\n";return 2;}
}
bool replay_inventory_report(std::string_view input,std::string& proof) noexcept {
    proof.clear();
    try{
        require(!input.empty()&&input.size()<=64u*1024u,"Invalid Mode 06 inventory size");
        const auto root=cd::json::parse(input,64u*1024u);
        const auto tx=root.at("ecu_tx_can_id").unsigned_integer();
        const auto rx=root.at("ecu_rx_can_id").unsigned_integer();
        const auto baud=root.at("requested_baud").unsigned_integer();
        require(tx<=0x1fffffff&&rx<=0x1fffffff&&(baud==250000||baud==500000),
            "Invalid Mode 06 inventory scope");
        Capture capture{};
        const auto& pages=root.at("availability").array();
        require(!pages.empty()&&pages.size()<=8,"Invalid Mode 06 inventory page count");
        auto bytes=[](std::string_view s,std::size_t n){
            require(s.size()==n*2,"Invalid inventory hex width");
            std::vector<std::uint8_t> data;
            auto digit=[](char c)->unsigned{
                if(c>='0'&&c<='9')return static_cast<unsigned>(c-'0');
                if(c>='A'&&c<='F')return static_cast<unsigned>(c-'A'+10);
                throw std::invalid_argument("Noncanonical inventory hex");
            };
            for(std::size_t i=0;i<s.size();i+=2)
                data.push_back(static_cast<std::uint8_t>(digit(s[i])*16+digit(s[i+1])));
            return data;
        };
        for(const auto& entry:pages){
            Page p{};
            require(decode_page(bytes(entry.at("request_hex").string(),2),
                bytes(entry.at("response_hex").string(),6),p),"Invalid Mode 06 support page");
            capture.supported.insert(capture.supported.end(),p.mids.begin(),p.mids.end());
            capture.pages.push_back(std::move(p));
        }
        const auto& source=root.at("source").string();
        const auto& adapter=root.at("adapter").string();
        require(cd::json::valid_adapter_label(adapter),"Invalid inventory adapter");
        std::string expected;
        if(source=="SOCKETCAN_PHYSICAL_LINK"){
            require(adapter.starts_with("SocketCAN:"),"Missing SocketCAN interface");
            expected=socket_inventory_report(capture,static_cast<std::uint32_t>(tx),
                static_cast<std::uint32_t>(rx),static_cast<unsigned>(baud),std::string_view(adapter).substr(10));
        }else if(source=="ELM327_PHYSICAL_CAN_LINK"&&adapter.starts_with("ELM327:profile=")){
            require(adapter.size()==16&&adapter.back()>='6'&&adapter.back()<='9',"Invalid ELM inventory profile");
            expected=elm_inventory_report(capture,static_cast<std::uint32_t>(tx),
                static_cast<std::uint32_t>(rx),static_cast<unsigned>(adapter.back()-'0'));
        }else{
            require(source=="J2534_PHYSICAL_CAN_LINK"||source=="ELM327_PHYSICAL_CAN_LINK",
                "Unknown physical inventory source");
            auto canonical=cd::json::parse(socket_inventory_report(capture,static_cast<std::uint32_t>(tx),
                static_cast<std::uint32_t>(rx),static_cast<unsigned>(baud),"can0"));
            auto fields=canonical.object();
            fields["source"]=text(source);
            fields["adapter"]=text(adapter);
            expected=cd::json::serialize(Value{std::move(fields)});
        }
        require(cd::json::serialize(root)==cd::json::serialize(cd::json::parse(expected)),
            "Mode 06 inventory fields differ from exact replay");
        char digest[65]{};
        require(cd::evidenceio::sha256({reinterpret_cast<const unsigned char*>(input.data()),input.size()},digest),
            "Cannot hash inventory evidence");
        proof=cd::json::serialize(Value{Value::Object{
            {"schema",text("camarodiag-j1979-mode06-availability-review-v1")},
            {"result",text("CONSISTENT_OFFLINE")},{"source_sha256",text(digest)},
            {"supported_mids",root.at("supported_mids")},{"page_count",root.at("page_count")},
            {"ecu_tx_can_id",root.at("ecu_tx_can_id")},{"ecu_rx_can_id",root.at("ecu_rx_can_id")},
            {"authenticity_verified",Value{false}},{"physical_vehicle_verified",Value{false}},
            {"ecu_identity_verified",Value{false}},{"monitor_verdict",Value{}},
            {"permits_programming",Value{false}}
        }},64u*1024u)+"\n";
        return true;
    }catch(...){proof.clear();return false;}
}
int verify_inventory_cli(int argc,char** argv) noexcept{
    if(argc!=4||!argv||!argv[2]||!argv[3])return 2;
    cd::evidenceio::Snapshot input{},again{};
    if(!cd::evidenceio::read_snapshot(argv[2],64u*1024u,input))return 2;
    std::string proof;
    if(!replay_inventory_report({reinterpret_cast<const char*>(input.bytes.get()),input.length},proof)||
       !cd::evidenceio::read_snapshot(argv[2],64u*1024u,again)||
       !cd::evidenceio::same_snapshot(input,again))return 2;
    return cd::evidenceio::create_new(argv[3],
        {reinterpret_cast<const unsigned char*>(proof.data()),proof.size()})?0:2;
}
namespace {
struct ReviewedCampaign {
    Value root;
    Capture inventory;
    Campaign campaign;
    std::uint64_t records{};
};
ReviewedCampaign parse_campaign(std::string_view input){
    require(input.size()>=2&&input.size()<=max_campaign_report,"Mode 06 campaign size");
    ReviewedCampaign result{};
    result.root=cd::json::parse(input,max_campaign_report);
    const auto& root=result.root;
    require(root.at("schema").string()=="camarodiag-j1979-mode06-campaign-can-v1"&&
        root.at("result").string()=="OBSERVED_ALL_ADVERTISED_MONITORS",
        "Unexpected Mode 06 campaign schema or result");
    // Reuse the independent inventory verifier rather than trusting a second
    // interpretation of the bitmap, ECU pair, source or safety flags.
    auto inventory=root.object();
    for(const auto* key:{"monitor_count","record_count","observations"})inventory.erase(key);
    inventory["schema"]=text("camarodiag-j1979-mode06-availability-can-v1");
    inventory["result"]=text("OBSERVED_SUPPORT_PAGES");
    std::string inventory_proof;
    require(replay_inventory_report(cd::json::serialize(Value{std::move(inventory)},64u*1024u),
        inventory_proof),"Mode 06 campaign inventory replay failed");
    for(const auto& entry:root.at("availability").array()){
        Page page{};
        require(decode_page(unhex(entry.at("request_hex").string(),2),
            unhex(entry.at("response_hex").string(),6),page),"Mode 06 campaign page invalid");
        result.inventory.supported.insert(result.inventory.supported.end(),page.mids.begin(),page.mids.end());
        result.inventory.pages.push_back(std::move(page));
    }
    result.campaign.inventory=result.inventory;
    std::vector<std::uint8_t> mids;
    for(auto mid:result.inventory.supported)if(mid%32)mids.push_back(mid);
    const auto& rows=root.at("observations").array();
    require(mids.size()<=max_campaign_mids&&rows.size()==mids.size()&&
        root.at("monitor_count").unsigned_integer()==rows.size(),
        "Mode 06 campaign does not cover exactly the advertised test MIDs");
    for(std::size_t i=0;i<rows.size();++i){
        const auto& row=rows[i];
        cd::json::fields(row,{"mid","request_hex","response_hex","record_count"});
        const auto& tx=row.at("request_hex").string();
        const auto& rx=row.at("response_hex").string();
        const auto request=unhex(tx,2),response=unhex(rx,4095);
        require(row.at("mid").unsigned_integer()==mids[i]&&request.size()==2&&
            request[0]==6&&request[1]==mids[i],"Mode 06 campaign MID or order mismatch");
        const auto count=j1979_monitor_selected_count(request.data(),response.data(),response.size());
        require(count>=1&&count<=454&&row.at("record_count").unsigned_integer()==count,
            "Mode 06 campaign record count disagrees with raw ECU reply");
        for(std::size_t j=0;j<count;++j){
            j1979_monitor_record record{};
            require(j1979_monitor_decode(request.data(),response.data(),response.size(),j,&record),
                "Mode 06 campaign record is malformed");
        }
        result.records+=count;
        result.campaign.observations.push_back({mids[i],tx,rx,static_cast<unsigned>(count)});
    }
    require(root.at("record_count").unsigned_integer()==result.records,
        "Mode 06 aggregate record count mismatch");
    return result;
}
std::string_view snapshot_view(const cd::evidenceio::Snapshot& source){
    return {reinterpret_cast<const char*>(source.bytes.get()),source.length};
}
}
bool replay_campaign_report(std::string_view input,std::string& proof) noexcept{
    proof.clear();
    try{
        const auto replay=parse_campaign(input);
        char digest[65]{};
        require(cd::evidenceio::sha256({reinterpret_cast<const unsigned char*>(input.data()),input.size()},digest),
            "Cannot hash Mode 06 campaign");
        const auto& root=replay.root;
        proof=cd::json::serialize(Value{Value::Object{
            {"schema",text("camarodiag-j1979-mode06-campaign-review-v1")},
            {"result",text("CONSISTENT_OFFLINE")},{"source_sha256",text(digest)},
            {"ecu_tx_can_id",root.at("ecu_tx_can_id")},{"ecu_rx_can_id",root.at("ecu_rx_can_id")},
            {"monitor_count",root.at("monitor_count")},{"record_count",root.at("record_count")},
            {"supported_mids",root.at("supported_mids")},{"page_count",root.at("page_count")},
            {"authenticity_verified",Value{false}},{"physical_vehicle_verified",Value{false}},
            {"ecu_identity_verified",Value{false}},{"monitor_verdict",Value{}},
            {"permits_programming",Value{false}}
        }},64u*1024u)+"\n";
        return true;
    }catch(...){proof.clear();return false;}
}
std::string extract_campaign_mid(std::string_view input,std::uint8_t mid){
    const auto replay=parse_campaign(input);
    const auto capture=select_observation(replay.campaign,mid);
    const auto& root=replay.root;
    const auto tx=static_cast<std::uint32_t>(root.at("ecu_tx_can_id").unsigned_integer());
    const auto rx=static_cast<std::uint32_t>(root.at("ecu_rx_can_id").unsigned_integer());
    const auto baud=static_cast<unsigned>(root.at("requested_baud").unsigned_integer());
    const auto& source=root.at("source").string();
    const auto& adapter=root.at("adapter").string();
    std::string selected;
    if(source=="SOCKETCAN_PHYSICAL_LINK")
        selected=socket_report(capture,tx,rx,baud,std::string_view(adapter).substr(10));
    else if(source=="ELM327_PHYSICAL_CAN_LINK"&&adapter.starts_with("ELM327:profile="))
        selected=elm_report(capture,tx,rx,static_cast<unsigned>(adapter.back()-'0'));
    else{
        auto fields=cd::json::parse_report(socket_report(capture,tx,rx,baud,"can0")).object();
        fields["source"]=text(source);fields["adapter"]=text(adapter);
        selected=cd::json::serialize(Value{std::move(fields)},max_selected_report-1)+"\n";
    }
    Review proof{};
    require(replay_physical_report(selected,proof),"Extracted monitor report failed replay");
    return selected;
}
int verify_campaign_cli(int argc,char** argv) noexcept{
    if(argc!=4||!argv||!argv[1]||!argv[2]||!argv[3]||
       std::string_view(argv[1])!="--verify-j1979-mode06-campaign")return 2;
    cd::evidenceio::Snapshot input{},again{};
    std::string proof;
    if(!cd::evidenceio::read_snapshot(argv[2],max_campaign_report,input)||
       !replay_campaign_report(snapshot_view(input),proof)||
       !cd::evidenceio::read_snapshot(argv[2],max_campaign_report,again)||
       !cd::evidenceio::same_snapshot(input,again))return 2;
    return cd::evidenceio::create_new(argv[3],
        {reinterpret_cast<const unsigned char*>(proof.data()),proof.size()})?0:2;
}
int extract_campaign_cli(int argc,char** argv) noexcept{
    if(argc!=5||!argv||!argv[1]||!argv[2]||!argv[3]||!argv[4]||
       std::string_view(argv[1])!="--extract-j1979-mode06-campaign-mid")return 2;
    try{
        const std::string_view value(argv[3]);
        unsigned mid{};
        const auto [end,error]=std::from_chars(value.data(),value.data()+value.size(),mid,16);
        require(value.size()==2&&error==std::errc{}&&end==value.data()+value.size()&&
            mid>=1&&mid<=255&&mid%32!=0,"Expected exact non-page MID");
        cd::evidenceio::Snapshot input{},again{};
        require(cd::evidenceio::read_snapshot(argv[2],max_campaign_report,input),"Invalid campaign source");
        const auto selected=extract_campaign_mid(snapshot_view(input),static_cast<std::uint8_t>(mid));
        require(cd::evidenceio::read_snapshot(argv[2],max_campaign_report,again)&&
            cd::evidenceio::same_snapshot(input,again),"Campaign source changed");
        return cd::evidenceio::create_new(argv[4],
            {reinterpret_cast<const unsigned char*>(selected.data()),selected.size()})?0:2;
    }catch(...){return 2;}
}

}
