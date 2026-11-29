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
DataCapture discover_and_read_data(Exchange exchange,
    std::function<bool()> current,
    std::function<std::uint64_t()> clock,
    unsigned budget_ms,std::uint8_t info_type) {
    require(exchange&&current&&clock&&budget_ms>=100&&budget_ms<=30000&&
        (info_type==2||info_type==4||info_type==6||info_type==8||
         info_type==10||info_type==11||info_type==13||info_type==15),
        "Selected read-only Mode 09 data type, callbacks and budget required");
    const auto start=clock();
    require(start!=0,"Physical ECU clock unavailable");
    // The support-page scan and the subsequent data read share one hard
    // deadline. Restarting the monotonic budget during nested discovery
    // could otherwise allow a physical transmission after the caller's
    // already consumed time window.
    bool firstClock=true;
    auto previous=start;
    auto anchoredClock=[&]() -> std::uint64_t {
        if(firstClock){
            firstClock=false;
            return start;
        }
        const auto now=clock();
        if(now<previous)throw std::runtime_error("Mode 09 discovery clock regressed");
        previous=now;return now;
    };
    DataCapture result{};
    result.availability=discover_physical(exchange,current,anchoredClock,budget_ms);
    require(current(),"Mode 09 ECU context was cancelled after discovery");
    if(std::find(result.availability.supported.begin(),
        result.availability.supported.end(),info_type)==
        result.availability.supported.end())
        throw std::invalid_argument("Selected Mode 09 data type not advertised by ECU");

    const auto before=clock();
    if(before<previous||before<start||before-start>=budget_ms)
        throw std::runtime_error("Mode 09 data budget exhausted after discovery");
    const std::array<std::uint8_t,2> request{9,info_type};
    std::vector<std::uint8_t> response;
    const auto remaining=budget_ms-static_cast<unsigned>(before-start);
    const auto limit=std::min(2500u,remaining);
    const auto rc=exchange(request,response,limit);
    require(current(),"Mode 09 ECU context revoked during data read");
    const auto after=clock();
    if(after<before||after-start>=budget_ms||after-before>=limit)
        throw std::runtime_error("Late or regressed Mode 09 data response");
    if(rc!=0)throw std::runtime_error(
        rc==1?"Mode 09 data ECU timeout":"Mode 09 data transport error");
    // Reject an oversized transport allocation before converting it into
    // hexadecimal. Otherwise a malicious or malfunctioning link can double
    // a huge reply in memory before the decoder applies its 1030-byte cap.
    if(response.size()<3||response.size()>1030)
        throw std::runtime_error("Mode 09 ECU application response exceeds bound");
    constexpr char alphabet[]="0123456789ABCDEF";
    auto hex=[&](std::span<const std::uint8_t> bytes){
        std::string out;out.reserve(bytes.size()*2);
        for(auto b:bytes){out+=alphabet[b>>4];out+=alphabet[b&15];}
        return out;
    };
    if(!decode_data(hex(request),hex(response),result.data))
        throw std::runtime_error("Mode 09 reply is not correlated to the selected InfoType");
    return result;
}
static std::string physical_data_report(const DataCapture& capture,
    const std::string& availability){
    require(std::find(capture.availability.supported.begin(),
        capture.availability.supported.end(),capture.data.info_type)!=
            capture.availability.supported.end(),
        "Requested Mode 09 InfoType is not in physical ECU availability");
    // Re-decode both independent pieces before binding them into one
    // physical-capture report. Neither alone establishes ECU identity.
    const auto support=cd::json::parse(availability,64u*1024u);
    const auto value=cd::json::parse(data_report(capture.data),64u*1024u);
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
std::string elm_data_report(const DataCapture& capture,
    std::uint32_t tx,std::uint32_t rx,unsigned profile){
    return physical_data_report(capture,elm_report(capture.availability,tx,rx,profile));
}
}
