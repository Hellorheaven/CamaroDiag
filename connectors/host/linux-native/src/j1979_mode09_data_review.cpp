#include "j1979_mode09_data_review.hpp"
#include "j1979_mode09_data.hpp"
#include "j1979_mode09_review.hpp"
#include "native_evidence_io.hpp"
#include "native_json.hpp"
#include <algorithm>
#include <cctype>
#include <charconv>
#include <iostream>
#include <stdexcept>
#include <string>
#include <string_view>
#include <utility>

namespace cd::j1979::mode09 {
namespace {
using cd::json::Value;
void require(bool valid,const char* message){
    if(!valid)throw std::invalid_argument(message);
}
Value text(std::string_view s){return Value{std::string(s)};}
Value number(unsigned n){return Value{cd::json::Integer{std::to_string(n)}};}
bool uppercase_hex(std::string_view s)noexcept{
    return std::all_of(s.begin(),s.end(),[](char c){
        return (c>='0'&&c<='9')||(c>='A'&&c<='F');
    });
}
void validate(const Value& root,DataReview& output){
    cd::json::fields(root,{"schema","protocol","transport","source",
        "adapter","requested_baud","ecu_tx_can_id","ecu_rx_can_id","result",
        "info_type","request_hex","response_hex","values","availability",
        "vin_observed","physical_vehicle_verified","ecu_identity_verified",
        "permits_programming","writes_executed"});
    require(root.at("schema").string()=="camarodiag-j1979-mode09-read-can-v1"&&
        root.at("protocol").string()=="SAE-J1979"&&
        root.at("transport").string()=="ISO-15765-4-CLASSIC-CAN"&&
        root.at("result").string()=="OBSERVED_INFO_TYPE",
        "Wrong physical Mode 09 data schema");
    require(root.at("vin_observed").null()&&
        !root.at("physical_vehicle_verified").boolean()&&
        !root.at("ecu_identity_verified").boolean()&&
        !root.at("permits_programming").boolean()&&
        !root.at("writes_executed").boolean(),
        "Unsupported or forged vehicle qualification");

    const auto& support=root.at("availability");
    const auto support_json=cd::json::serialize(support,64u*1024u);
    Review support_replay{};
    require(replay_can_report(support_json,support_replay),
        "Physical Mode 09 availability evidence cannot be replayed");

    for(const auto key:{"protocol","transport","source","adapter",
        "requested_baud","ecu_tx_can_id","ecu_rx_can_id"}){
        const auto& a=root.at(key);
        const auto& b=support.at(key);
        require(cd::json::serialize(a,1024)==cd::json::serialize(b,1024),
            "Mode 09 data scope differs from selected ECU availability");
    }
    const auto requested=root.at("info_type").unsigned_integer();
    require(requested<=255&&implemented_read_type(static_cast<unsigned>(requested)),
        "Unsupported physical InfoType");
    const auto type=static_cast<std::uint8_t>(requested);
    require(std::find(support_replay.supported.begin(),support_replay.supported.end(),
        type)!=support_replay.supported.end(),
        "Selected ECU did not advertise the data InfoType");

    const auto& request=root.at("request_hex").string();
    const auto& response=root.at("response_hex").string();
    DataRecord record{};
    require(decode_data(request,response,record)&&record.info_type==type&&
        record.request_hex==request&&record.response_hex==response,
        "Data request or response differs from correlated raw application bytes");
    const auto& values=root.at("values").array();
    require(values.size()==record.values.size(),
        "Mode 09 decoded record count differs from raw bytes");
    for(std::size_t i=0;i<values.size();++i)
        require(values[i].string()==record.values[i],
            "Mode 09 decoded value does not match raw data");
    output.info_type=type;
    output.values=std::move(record.values);
    output.availability_pages=static_cast<unsigned>(support_replay.pages);
}
}
bool replay_physical_data(std::string_view input,DataReview& out) noexcept{
    out={};
    if(input.empty()||input.size()>64u*1024u)return false;
    try{
        const auto json=cd::json::parse(input,64u*1024u);
        DataReview record{};
        validate(json,record);
        char digest[65]{};
        const auto* bytes=reinterpret_cast<const unsigned char*>(input.data());
        if(!cd::evidenceio::sha256({bytes,input.size()},digest))return false;
        record.source_sha256=digest;
        std::transform(record.source_sha256.begin(),record.source_sha256.end(),
            record.source_sha256.begin(),[](unsigned char c){
                return static_cast<char>(std::toupper(c));
            });
        out=std::move(record);
        return true;
    }catch(...){return false;}
}
std::string physical_data_review_report(const DataReview& data){
    require(data.availability_pages>=1&&data.availability_pages<=8&&
        implemented_read_type(data.info_type)&&
        !data.values.empty()&&data.values.size()<=255&&
        data.source_sha256.size()==64&&uppercase_hex(data.source_sha256),
        "Invalid Mode 09 replay certificate");
    Value::Array rows;
    for(const auto& value:data.values)rows.push_back(text(value));
    const Value review{Value::Object{
        {"schema",text("camarodiag-j1979-mode09-data-review-v1")},
        {"protocol",text("SAE-J1979")},
        {"source_schema",text("camarodiag-j1979-mode09-read-can-v1")},
        {"source_sha256",text(data.source_sha256)},
        {"result",text("CONSISTENT_OFFLINE")},
        {"info_type",number(data.info_type)},
        {"values",Value{std::move(rows)}},
        {"availability_pages",number(data.availability_pages)},
        {"physical_vehicle_verified",Value{false}},
        {"ecu_identity_verified",Value{false}},
        {"authenticity_verified",Value{false}},
        {"permits_programming",Value{false}}
    }};
    return cd::json::serialize(review,64u*1024u)+"\n";
}
namespace {
struct CampaignReview {
    Value root,availability;
    std::vector<DataRecord> data;
    Value::Array refused;
};
CampaignReview parse_campaign(std::string_view input){
    require(input.size()>=2&&input.size()<=64u*1024u,"Mode 09 campaign size");
    CampaignReview result{};
    result.root=cd::json::parse(input,64u*1024u);
    const auto& root=result.root;
    const auto& schema=root.at("schema").string();
    const bool v2=schema=="camarodiag-j1979-mode09-campaign-can-v2";
    const bool v3=schema=="camarodiag-j1979-mode09-campaign-can-v3";
    const bool v4=schema=="camarodiag-j1979-mode09-campaign-can-v4";
    const auto& status=root.at("result").string();
    const bool partial=v3||(v4&&status=="PARTIAL_INFO_TYPES");
    require((v2||v3||v4||schema=="camarodiag-j1979-mode09-campaign-can-v1")&&
        status==(partial?"PARTIAL_INFO_TYPES":"OBSERVED_IMPLEMENTED_INFO_TYPES"),"Mode 09 campaign schema");
    auto support=root.object();
    for(auto key:{"observed_count","observations","unimplemented_info_types"})support.erase(key);
    support["schema"]=text("camarodiag-j1979-mode09-availability-can-v1");
    support["result"]=text("OBSERVED_SUPPORT_PAGES");
    result.availability=Value{std::move(support)};
    Review inventory{};
    require(replay_can_report(cd::json::serialize(result.availability,64u*1024u),inventory),
        "Invalid Mode 09 campaign availability");
    const auto& rows=root.at("observations").array();
    const auto& unimplemented=root.at("unimplemented_info_types").array();
    require(!v2||std::any_of(inventory.supported.begin(),inventory.supported.end(),
        [](auto type){return implemented_campaign_type(type)&&!implemented_data_type(type);}),"v2 campaign requires additional advertised types");
    require(!v4||std::find(inventory.supported.begin(),inventory.supported.end(),0x14)!=inventory.supported.end(),"v4 campaign requires EVAP distance support");
    require(rows.size()<=(v4?12u:(v2||v3)?11u:8u),"Mode 09 campaign count invalid");
    std::size_t index=0,unknown=0;
    for(auto type:inventory.supported){
        if(type%32==0)continue;
        if(!(v4?implemented_read_type(type):(v2||v3)?implemented_campaign_type(type):implemented_data_type(type))){
            require(unknown<unimplemented.size()&&unimplemented[unknown++].unsigned_integer()==type,
                "Missing or reordered unimplemented Mode 09 type");
            continue;
        }
        require(index<rows.size(),"Missing implemented Mode 09 type");
        const auto& row=rows[index++];
        cd::json::fields(row,{"info_type","request_hex","response_hex","values"});
        const auto& tx=row.at("request_hex").string();
        const auto& rx=row.at("response_hex").string();
        DataRecord record{};
        const bool refused=partial&&decode_refusal(tx,rx,record);
        require(row.at("info_type").unsigned_integer()==type&&
            (refused||((v3||v4)?decode_live_data(tx,rx,record):decode_data(tx,rx,record)))&&
            record.info_type==type&&record.request_hex==tx&&record.response_hex==rx,
            "Mode 09 campaign raw response or order invalid");
        const auto& values=row.at("values").array();
        require(values.size()==record.values.size(),"Mode 09 campaign values count");
        for(std::size_t i=0;i<values.size();++i)
            require(values[i].string()==record.values[i],"Mode 09 campaign value differs");
        if(refused)result.refused.push_back(number(type));
        else result.data.push_back(std::move(record));
    }
    require(index==rows.size()&&unknown==unimplemented.size(),"Extra Mode 09 campaign type");
    require(partial==!result.refused.empty()&&root.at("observed_count").unsigned_integer()==result.data.size(),
        "Mode 09 campaign observation count or refusal schema");
    return result;
}
std::string_view view(const cd::evidenceio::Snapshot& source){
    return {reinterpret_cast<const char*>(source.bytes.get()),source.length};
}
}
bool replay_data_campaign(std::string_view input,std::string& proof) noexcept{
    proof.clear();
    try{
        const auto review=parse_campaign(input);
        char digest[65]{};
        require(cd::evidenceio::sha256({reinterpret_cast<const unsigned char*>(input.data()),input.size()},digest),
            "Mode 09 campaign digest failed");
        Value::Array observed;
        for(const auto& row:review.data)observed.push_back(number(row.info_type));
        const auto& root=review.root;
        Value::Object result{
            {"schema",text("camarodiag-j1979-mode09-campaign-review-v1")},{"result",text("CONSISTENT_OFFLINE")},
            {"source_sha256",text(digest)},{"ecu_tx_can_id",root.at("ecu_tx_can_id")},{"ecu_rx_can_id",root.at("ecu_rx_can_id")},
            {"page_count",root.at("page_count")},{"observed_info_types",Value{std::move(observed)}},
            {"unimplemented_info_types",root.at("unimplemented_info_types")},{"physical_vehicle_verified",Value{false}},
            {"ecu_identity_verified",Value{false}},{"authenticity_verified",Value{false}},{"permits_programming",Value{false}}
        };
        if(!review.refused.empty())result.emplace("refused_info_types",Value{review.refused});
        proof=cd::json::serialize(Value{std::move(result)},64u*1024u-1)+"\n";
        return true;
    }catch(...){proof.clear();return false;}
}
std::string extract_data_campaign(std::string_view input,std::uint8_t type){
    const auto review=parse_campaign(input);
    const auto found=std::find_if(review.data.begin(),review.data.end(),[&](const auto& row){return row.info_type==type;});
    require(found!=review.data.end(),"Selected InfoType absent from complete campaign");
    const auto& support=review.availability;
    const auto value=cd::json::parse(data_report(*found));
    Value::Object root;
    for(auto key:{"protocol","transport","source","adapter","requested_baud","ecu_tx_can_id","ecu_rx_can_id",
        "vin_observed","physical_vehicle_verified","ecu_identity_verified","permits_programming","writes_executed"})
        root.emplace(key,support.at(key));
    root["schema"]=text("camarodiag-j1979-mode09-read-can-v1");root["result"]=text("OBSERVED_INFO_TYPE");
    root["info_type"]=number(type);root["availability"]=support;
    for(auto key:{"request_hex","response_hex","values"})root.emplace(key,value.at(key));
    const auto report=cd::json::serialize(Value{std::move(root)},64u*1024u-1)+"\n";
    DataReview proof{};
    require(replay_physical_data(report,proof),"Extracted Mode 09 report failed replay");
    return report;
}
int verify_data_campaign_cli(int argc,char** argv) noexcept{
    if(argc!=4||!argv||!argv[1]||!argv[2]||!argv[3]||
        std::string_view(argv[1])!="--verify-j1979-mode09-campaign")return 2;
    cd::evidenceio::Snapshot original{},again{};
    std::string proof;
    if(!cd::evidenceio::read_snapshot(argv[2],64u*1024u,original)||
        !replay_data_campaign(view(original),proof)||
        !cd::evidenceio::read_snapshot(argv[2],64u*1024u,again)||
        !cd::evidenceio::same_snapshot(original,again))return 2;
    return cd::evidenceio::create_new(argv[3],{reinterpret_cast<const unsigned char*>(proof.data()),proof.size()})?0:2;
}
int extract_data_campaign_cli(int argc,char** argv) noexcept{
    if(argc!=5||!argv||!argv[1]||!argv[2]||!argv[3]||!argv[4]||
        std::string_view(argv[1])!="--extract-j1979-mode09-campaign-type")return 2;
    try{
        std::string_view raw(argv[3]);unsigned type{};
        const auto [end,error]=std::from_chars(raw.data(),raw.data()+raw.size(),type,16);
        require(raw.size()==2&&end==raw.data()+raw.size()&&error==std::errc{}&&implemented_read_type(type),
            "Expected implemented Mode 09 InfoType");
        cd::evidenceio::Snapshot original{},again{};
        require(cd::evidenceio::read_snapshot(argv[2],64u*1024u,original),"Invalid source");
        const auto report=extract_data_campaign(view(original),static_cast<std::uint8_t>(type));
        require(cd::evidenceio::read_snapshot(argv[2],64u*1024u,again)&&
            cd::evidenceio::same_snapshot(original,again),"Campaign source changed");
        return cd::evidenceio::create_new(argv[4],{reinterpret_cast<const unsigned char*>(report.data()),report.size()})?0:2;
    }catch(...){return 2;}
}
int verify_physical_data_cli(int argc,char** argv) noexcept{
    if(argc!=4||!argv||!argv[1]||!argv[2]||!argv[3]||
        std::string_view(argv[1])!="--verify-j1979-mode09-data-report"||
        !*argv[2]||!*argv[3]){
        std::cerr<<"Usage: --verify-j1979-mode09-data-report INPUT.json NEW_REVIEW.json\n";
        return 2;
    }
    cd::evidenceio::Snapshot snapshot{},again{};
    if(!cd::evidenceio::read_snapshot(argv[2],64u*1024u,snapshot)){
        std::cerr<<"Mode 09 source must be a bounded regular file\n";return 2;
    }
    try{
        DataReview result{};
        const std::string_view raw(
            reinterpret_cast<const char*>(snapshot.bytes.get()),snapshot.length);
        if(!replay_physical_data(raw,result)){
            std::cerr<<"Invalid Mode 09 physical ECU evidence\n";return 2;
        }
        const auto report=physical_data_review_report(result);
        if(!cd::evidenceio::read_snapshot(argv[2],64u*1024u,again)||
           !cd::evidenceio::same_snapshot(snapshot,again)){
            std::cerr<<"Mode 09 source changed during review\n";return 2;
        }
        const auto* data=reinterpret_cast<const unsigned char*>(report.data());
        if(!cd::evidenceio::create_new(argv[3],{data,report.size()})){
            std::cerr<<"Review destination must be a new private file\n";return 2;
        }
        return 0;
    }catch(...){
        std::cerr<<"Mode 09 data replay failed\n";return 2;
    }
}
}
