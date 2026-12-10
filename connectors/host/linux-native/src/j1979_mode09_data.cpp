#include "j1979_mode09_data.hpp"
#include "j1979_mode09_physical.hpp"
#include "j1979_vehicle_info.h"
#include "native_evidence_io.hpp"
#include <algorithm>
#include <cstdint>
#include <iostream>
#include <optional>
#include <span>
#include <sstream>
#include <stdexcept>
#include <string>
#include <string_view>
#include <utility>
#include <vector>

namespace cd::j1979::mode09 {
namespace {
constexpr std::size_t max_reply = 4095;
int nibble(char c) noexcept {
    if(c>='0'&&c<='9')return c-'0';
    if(c>='A'&&c<='F')return c-'A'+10;
    if(c>='a'&&c<='f')return c-'a'+10;
    return -1;
}
bool octets(std::string_view hex,std::vector<std::uint8_t>& bytes) {
    if(hex.empty()||hex.size()%2||hex.size()>2*max_reply)return false;
    std::vector<std::uint8_t> decoded;
    decoded.reserve(hex.size()/2);
    for(std::size_t i=0;i<hex.size();i+=2){
        const auto high=nibble(hex[i]),low=nibble(hex[i+1]);
        if(high<0||low<0)return false;
        decoded.push_back(static_cast<std::uint8_t>(high*16+low));
    }
    bytes=std::move(decoded);
    return true;
}
std::string as_hex(std::span<const std::uint8_t> bytes) {
    constexpr char alphabet[]="0123456789ABCDEF";
    std::string text;
    text.reserve(bytes.size()*2);
    for(auto b:bytes){text+=alphabet[b>>4];text+=alphabet[b&15];}
    return text;
}
std::string json_string(std::string_view value){
    std::string result="\"";
    for(char c:value){
        if(c=='\"'||c=='\\')result+='\\';
        result+=c;
    }
    result+='\"';
    return result;
}
}
static bool decode_data_impl(std::string_view request,std::string_view reply,DataRecord& out,bool selected){
    out={};
    std::vector<std::uint8_t> tx,rx;
    if(request.size()!=4||reply.size()<6||!octets(request,tx)||
        !octets(reply,rx)||tx.size()!=2||rx.size()<3||tx[0]!=9||
        rx[0]!=0x49||rx[1]!=tx[1])return false;
    DataRecord candidate{};
    candidate.info_type=tx[1];
    if(selected&&(!implemented_read_type(candidate.info_type)||
        !identity_fields_nonblank(candidate.info_type,rx)))return false;
    candidate.request_hex=as_hex(tx);
    candidate.response_hex=as_hex(rx);
    switch(tx[1]){
        case 2:case 4:case 6:case 10:{
            auto decoded=basic_vehicle_info(tx[1],rx,selected?
                IdentificationScope::selected:IdentificationScope::historical);
            if(!decoded)return false;
            candidate.values=std::move(*decoded);
            break;
        }
        case 8:
        case 11:
        case 13:
        case 15:
        case 0x10:case 0x11:case 0x12:case 0x14: {
            j1979_vehicle_info decoded{};
            if(!j1979_vehicle_info_decode(tx[1],rx.data(),rx.size(),&decoded))
                return false;
            if(decoded.counter_vector){
                candidate.values.push_back("general_denominator="+
                    std::to_string(decoded.general_denominator));
                candidate.values.push_back("ignition_cycles="+
                    std::to_string(decoded.ignition_cycles));
                for(unsigned i=0;i<decoded.monitor_count;++i){
                    const auto& monitor=decoded.monitors[i];
                    candidate.values.emplace_back(std::string(monitor.name)+"="+
                        std::to_string(monitor.numerator)+"/"+
                        std::to_string(monitor.denominator));
                }
            }else if(decoded.printable_text){
                candidate.values.emplace_back(decoded.text);
            }else return false;
            break;
        }
        case 0x13: case 0x15: case 0x16: case 0x18: case 0x19: {
            // Known semantic identity; do not assume count, field widths or scales.
            const char* kind=nullptr;
            switch(rx[1]){
            case 0x13:kind="certification_test_group_or_engine_family";break;
            case 0x15:kind="motorcycle_type_approval_category";break;
            case 0x16:kind="ignition_counters_engine_run_idle_time";break;
            case 0x18:kind="positive_kinetic_energy_engine_output_energy";break;
            case 0x19:kind="propulsion_system_active_time";break;
            default:return false;
            }
            candidate.values={"layout_status=UNKNOWN",std::string("semantic_type=")+kind,
                "raw_body_hex="+as_hex(std::span<const std::uint8_t>(rx).subspan(2))};
            break;
        }
        case 0x17:{
            // Observed CAN envelope only; do not infer units or semantic offsets.
            if(rx.size()!=19||rx[2]!=1)return false;
            candidate.values.push_back("layout_status=UNVERIFIED");
            for(unsigned i=0;i<4;++i)
                candidate.values.push_back("raw_word_"+std::to_string(i+1)+"="+
                    as_hex(std::span<const std::uint8_t>(rx).subspan(3+4*i,4)));
            break;
        }
        case 0x1A: case 0x1B: case 0x1C:{
            // Au Group Rev B table 4-13: candidate widths, no normative scaling.
            const unsigned words=rx[1]==0x1B?4:6;
            if(rx.size()!=3+4*words||rx[2]!=1)return false;
            candidate.values.push_back("layout_status=UNVERIFIED");
            for(unsigned i=0;i<words;++i)
                candidate.values.push_back("raw_word_"+std::to_string(i+1)+"="+
                    as_hex(std::span<const std::uint8_t>(rx).subspan(3+4*i,4)));
            break;
        }
        default:return false;
    }
    out=std::move(candidate);
    return true;
}
bool decode_data(std::string_view request,std::string_view reply,DataRecord& out){
    return decode_data_impl(request,reply,out,false);
}
bool decode_live_data(std::string_view request,std::string_view reply,DataRecord& out){
    return decode_data_impl(request,reply,out,true);
}
bool decode_refusal(std::string_view request,std::string_view reply,DataRecord& out){
    out={};
    std::vector<std::uint8_t> tx,rx;
    if(request.size()!=4||reply.size()!=6||!octets(request,tx)||!octets(reply,rx)||
        tx[0]!=9||!implemented_read_type(tx[1])||rx[0]!=0x7f||rx[1]!=9||
        rx[2]==0||rx[2]==0x78)return false;
    out={tx[1],as_hex(tx),as_hex(rx),{}};
    return true;
}
bool decode_type17_candidate(std::string_view request,std::string_view reply,std::vector<std::string>& out){
    out.clear();
    if(request!="0917")return false;
    return decode_obfcm_candidate(request,reply,out);
}
bool decode_obfcm_candidate(std::string_view request,std::string_view reply,std::vector<std::string>& out){
    out.clear();
    DataRecord record{};
    if(!decode_data(request,reply,record))return false;
    std::vector<std::uint8_t> bytes;
    if(!octets(record.response_hex,bytes))return false;
    std::vector<std::string_view> names;
    switch(record.info_type){
    case 0x17: names={"recent_distance_km", "lifetime_distance_km", "recent_fuel_l", "lifetime_fuel_l"};break;
    case 0x1A: names={"cd_engine_off_recent_distance_km", "cd_engine_off_lifetime_distance_km", "cd_engine_running_recent_distance_km", "cd_engine_running_lifetime_distance_km", "ci_recent_distance_km", "ci_lifetime_distance_km"};break;
    case 0x1B: names={"cd_recent_fuel_l", "cd_lifetime_fuel_l", "ci_recent_fuel_l", "ci_lifetime_fuel_l"};break;
    case 0x1C: names={"cd_engine_off_recent_grid_energy_kwh", "cd_engine_off_lifetime_grid_energy_kwh", "cd_engine_running_recent_grid_energy_kwh", "cd_engine_running_lifetime_grid_energy_kwh", "recent_grid_energy_into_battery_kwh", "lifetime_grid_energy_into_battery_kwh"};break;
    default:return false;
    }
    std::vector<std::string> values{"layout_status=UNVERIFIED"};
    for(std::size_t i=0;i<names.size();++i){
        std::uint32_t raw=0;
        for(unsigned j=0;j<4;++j)raw=(raw<<8)|bytes[3+4*i+j];
        std::string value="UNAVAILABLE";
        if(raw!=0xffffffffu){
            const unsigned scale=names[i].ends_with("_l")?100:10;
            const auto frac=raw%scale;
            value=std::to_string(raw/scale)+".";
            if(scale==100&&frac<10)value+='0';
            value+=std::to_string(frac);
        }
        values.push_back(std::string(names[i])+"="+value);
    }
    out=std::move(values);return true;
}
std::string data_report(const DataRecord& record){
    DataRecord expected{};
    if(!decode_data(record.request_hex,record.response_hex,expected)||
       expected.info_type!=record.info_type||expected.values!=record.values)
        throw std::invalid_argument("Mode 09 decoded data disagrees with exact raw frames");
    const bool obfcm=expected.info_type==0x17||expected.info_type==0x1a||
        expected.info_type==0x1b||expected.info_type==0x1c;
    std::ostringstream result;
    result<<"{\"schema\":\"camarodiag-j1979-mode09-data-offline-v"<<(obfcm?2:1)<<"\","
          <<"\"protocol\":\"SAE-J1979\","
          <<"\"source\":\"OFFLINE_RAW_APPLICATION_PAYLOADS\","
          <<"\"request_hex\":"<<json_string(expected.request_hex)<<","
          <<"\"response_hex\":"<<json_string(expected.response_hex)<<","
          <<"\"info_type\":"<<static_cast<unsigned>(expected.info_type)
          <<",\"values\":[";
    for(std::size_t i=0;i<expected.values.size();++i){
        if(i)result<<',';
        result<<json_string(expected.values[i]);
    }
    result<<']';
    if(obfcm){
        std::vector<std::string> candidate;
        if(!decode_obfcm_candidate(expected.request_hex,expected.response_hex,candidate))
            throw std::invalid_argument("Invalid candidate OBFCM projection");
        result<<",\"candidate_projection\":[";
        for(std::size_t i=0;i<candidate.size();++i){
            if(i)result<<',';
            result<<json_string(candidate[i]);
        }
        result<<']';
    }
    result<<",\"ecu_tx_can_id\":null,\"ecu_rx_can_id\":null,"
          <<"\"vin_observed\":null,"
          <<"\"physical_vehicle_verified\":false,"
          <<"\"ecu_identity_verified\":false,"
          <<"\"permits_programming\":false,"
          <<"\"writes_executed\":false}\n";
    const auto json=result.str();
    if(json.size()>64u*1024u)throw std::invalid_argument("Mode 09 report size bound");
    return json;
}
int inspect_data_cli(int argc,char** argv) noexcept{
    if(argc!=5||!argv||!argv[1]||
       std::string_view(argv[1])!="--inspect-j1979-mode09-data"||
       !argv[2]||!argv[3]||!argv[4]||!*argv[4]){
        std::cerr<<"Usage: --inspect-j1979-mode09-data REQUEST_HEX RESPONSE_HEX NEW.json\n";
        return 2;
    }
    try{
        DataRecord record;
        if(!decode_data(argv[2],argv[3],record)){
            std::cerr<<"Malformed or unrelated SAE J1979 Mode 09 data\n";
            return 2;
        }
        const auto report=data_report(record);
        const auto* bytes=reinterpret_cast<const unsigned char*>(report.data());
        if(!cd::evidenceio::create_new(argv[4],{bytes,report.size()})){
            std::cerr<<"Mode 09 evidence needs a new, private destination\n";
            return 2;
        }
        return 0;
    }catch(...){
        std::cerr<<"Mode 09 data inspection failed\n";
        return 2;
    }
}
}
