#include "j1979_mode09_data_review.hpp"
#include "j1979_mode09_data.hpp"
#include "j1979_mode09_review.hpp"
#include "native_evidence_io.hpp"
#include "native_json.hpp"
#include <algorithm>
#include <cctype>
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
    require(requested==2||requested==4||requested==6||requested==8||
        requested==10||requested==11||requested==13||requested==15,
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
        (data.info_type==2||data.info_type==4||data.info_type==6||
         data.info_type==8||data.info_type==10||data.info_type==11||
         data.info_type==13||data.info_type==15)&&
        !data.values.empty()&&data.values.size()<=64&&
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
