#include "j1979_mode09_physical.hpp"
#include "native_json.hpp"
#include <algorithm>
#include <array>
#include <cstdint>
#include <stdexcept>
#include <string>
#include <utility>
#include <vector>

namespace cd::j1979::mode09 {
namespace {
void require(bool condition,const char* reason){
    if(!condition)throw std::invalid_argument(reason);
}
cd::json::Value integer(std::uint64_t value){
    return cd::json::Value{cd::json::Integer{std::to_string(value)}};
}
cd::json::Value text(std::string_view value){
    return cd::json::Value{std::string(value)};
}
}
namespace {
std::string hex(std::span<const std::uint8_t> bytes){
    constexpr char alphabet[]="0123456789ABCDEF";
    std::string out;out.reserve(bytes.size()*2);
    for(auto b:bytes){out+=alphabet[b>>4];out+=alphabet[b&15];}
    return out;
}
DataCampaign acquire(Exchange exchange,std::function<bool()> current,
    std::function<std::uint64_t()> clock,unsigned budget,std::uint8_t selected){
    require(exchange&&current&&clock&&budget>=100&&budget<=30000&&
        (!selected||implemented_read_type(selected)),"Mode 09 data campaign scope");
    const auto start=clock();
    require(start!=0,"Physical ECU clock unavailable");
    auto previous=start;
    bool first=true;
    auto anchored=[&]()->std::uint64_t{
        if(first){first=false;return start;}
        const auto now=clock();
        if(now<previous)throw std::runtime_error("Mode 09 campaign clock regressed");
        previous=now;return now;
    };
    DataCampaign result{};
    result.availability=discover_physical(exchange,current,anchored,budget);
    std::vector<std::uint8_t> targets;
    if(selected){
        require(std::find(result.availability.supported.begin(),result.availability.supported.end(),selected)
            !=result.availability.supported.end(),"Selected InfoType not advertised");
        targets.push_back(selected);
    }else for(auto type:result.availability.supported)
        if(implemented_read_type(type))targets.push_back(type);
    for(auto type:targets){
        if(!current())throw std::runtime_error("Mode 09 context revoked");
        const auto before=anchored();
        if(before-start>=budget)throw std::runtime_error("Mode 09 campaign budget exhausted");
        const auto limit=std::min(2500u,budget-static_cast<unsigned>(before-start));
        const std::array<std::uint8_t,2> request{9,type};
        std::vector<std::uint8_t> response;
        const auto rc=exchange(request,response,limit);
        if(!current())throw std::runtime_error("Mode 09 context revoked during data read");
        const auto after=anchored();
        if(after-start>=budget||after-before>=limit)
            throw std::runtime_error("Late Mode 09 data response");
        if(rc!=0)throw std::runtime_error(rc==1?"Mode 09 ECU timeout":"Mode 09 transport error");
        if(response.size()<3||response.size()>4095)
            throw std::runtime_error("Mode 09 application response exceeds bound");
        DataRecord record{};
        const auto tx=hex(request),rx=hex(response);
        const bool refused=!selected&&decode_refusal(tx,rx,record);
        if((!refused&&!decode_live_data(tx,rx,record))||record.info_type!=type)
            throw std::runtime_error("Mode 09 response differs from selected InfoType");
        result.observations.push_back(std::move(record));
    }
    // Decoding and building the final result also consume the campaign budget.
    if(anchored()-start>=budget)
        throw std::runtime_error("Mode 09 campaign expired before publication");
    if(!current())throw std::runtime_error("Mode 09 context revoked before publication");
    return result;
}
}
DataCapture discover_and_read_data(Exchange exchange,std::function<bool()> current,
    std::function<std::uint64_t()> clock,unsigned budget,std::uint8_t type){
    require(implemented_read_type(type),"Unsupported selected Mode 09 InfoType");
    auto campaign=acquire(std::move(exchange),std::move(current),std::move(clock),budget,type);
    return {std::move(campaign.availability),std::move(campaign.observations.front())};
}
DataCampaign discover_and_read_all_data(Exchange exchange,std::function<bool()> current,
    std::function<std::uint64_t()> clock,unsigned budget){
    return acquire(std::move(exchange),std::move(current),std::move(clock),budget,0);
}
static std::string physical_data_report(const DataCapture& capture,
    const std::string& availability){
    require(std::find(capture.availability.supported.begin(),
        capture.availability.supported.end(),capture.data.info_type)!=
            capture.availability.supported.end(),
        "Requested Mode 09 InfoType is not in physical ECU availability");
    // Re-decode both independent pieces before binding them into one
    // physical-capture report. Neither alone establishes ECU identity.
    DataRecord selected{};
    require(decode_live_data(capture.data.request_hex,capture.data.response_hex,selected)&&
        selected.info_type==capture.data.info_type&&selected.request_hex==capture.data.request_hex&&
        selected.response_hex==capture.data.response_hex&&selected.values==capture.data.values,
        "Mode 09 selected report differs from admitted physical data");
    const auto support=cd::json::parse(availability,64u*1024u);
    const auto value=cd::json::parse(data_report(selected),64u*1024u);
    const cd::json::Value root{cd::json::Value::Object{
        {"schema",text("camarodiag-j1979-mode09-read-can-v1")},
        {"protocol",text("SAE-J1979")},
        {"transport",text("ISO-15765-4-CLASSIC-CAN")},
        {"source",support.at("source")},
        {"adapter",support.at("adapter")},
        {"requested_baud",support.at("requested_baud")},
        {"ecu_tx_can_id",support.at("ecu_tx_can_id")},
        {"ecu_rx_can_id",support.at("ecu_rx_can_id")},
        {"result",text("OBSERVED_INFO_TYPE")},
        {"info_type",integer(capture.data.info_type)},
        {"request_hex",value.at("request_hex")},
        {"response_hex",value.at("response_hex")},
        {"values",value.at("values")},
        {"availability",support},
        {"vin_observed",cd::json::Value{}},
        {"physical_vehicle_verified",cd::json::Value{false}},
        {"ecu_identity_verified",cd::json::Value{false}},
        {"permits_programming",cd::json::Value{false}},
        {"writes_executed",cd::json::Value{false}}
    }};
    return cd::json::serialize(root,64u*1024u)+"\n";
}
std::string socket_data_report(const DataCapture& capture,
    std::uint32_t tx,std::uint32_t rx,unsigned baud,std::string_view interface){
    return physical_data_report(capture,socket_report(capture.availability,tx,rx,baud,interface));
}
namespace {
std::string encode_campaign(const DataCampaign& campaign,std::string availability){
    using V=cd::json::Value;
    auto root=cd::json::parse(availability,64u*1024u).object();
    V::Array rows,unimplemented;
    std::size_t index=0,refused_count=0;
    for(auto type:campaign.availability.supported){
        if(type%32==0)continue;
        if(!implemented_read_type(type)){unimplemented.push_back(integer(type));continue;}
        require(index<campaign.observations.size()&&campaign.observations[index].info_type==type,
            "Missing or reordered implemented Mode 09 InfoType");
        const auto& row=campaign.observations[index++];
        DataRecord decoded{};
        const bool refused=decode_refusal(row.request_hex,row.response_hex,decoded);
        require((refused||decode_live_data(row.request_hex,row.response_hex,decoded))&&
            decoded.info_type==type&&decoded.request_hex==row.request_hex&&
            decoded.response_hex==row.response_hex&&decoded.values==row.values,
            "Mode 09 campaign response differs from raw bytes");
        if(refused)++refused_count;
        V::Array values;
        for(const auto& item:decoded.values)values.push_back(text(item));
        rows.emplace_back(V{V::Object{{"info_type",integer(type)},{"request_hex",text(decoded.request_hex)},
            {"response_hex",text(decoded.response_hex)},{"values",V{std::move(values)}}}});
    }
    require(index==campaign.observations.size(),"Extra Mode 09 InfoType");
    const bool v2=std::any_of(campaign.availability.supported.begin(),campaign.availability.supported.end(),
        [](auto type){return implemented_campaign_type(type)&&!implemented_data_type(type);});
    const bool v4=std::find(campaign.availability.supported.begin(),campaign.availability.supported.end(),0x14)!=campaign.availability.supported.end();
    root["schema"]=text(v4?"camarodiag-j1979-mode09-campaign-can-v4":refused_count?"camarodiag-j1979-mode09-campaign-can-v3":
        v2?"camarodiag-j1979-mode09-campaign-can-v2":"camarodiag-j1979-mode09-campaign-can-v1");
    root["result"]=text(refused_count?"PARTIAL_INFO_TYPES":"OBSERVED_IMPLEMENTED_INFO_TYPES");
    root["observed_count"]=integer(rows.size()-refused_count);
    root["observations"]=V{std::move(rows)};
    root["unimplemented_info_types"]=V{std::move(unimplemented)};
    return cd::json::serialize(V{std::move(root)},64u*1024u-1)+"\n";
}
}
std::string socket_data_campaign_report(const DataCampaign& campaign,std::uint32_t tx,std::uint32_t rx,unsigned baud,std::string_view interface){
    return encode_campaign(campaign,socket_report(campaign.availability,tx,rx,baud,interface));
}
std::string elm_data_campaign_report(const DataCampaign& campaign,std::uint32_t tx,std::uint32_t rx,unsigned profile){
    return encode_campaign(campaign,elm_report(campaign.availability,tx,rx,profile));
}
std::string elm_data_report(const DataCapture& capture,
    std::uint32_t tx,std::uint32_t rx,unsigned profile){
    return physical_data_report(capture,elm_report(capture.availability,tx,rx,profile));
}
}
