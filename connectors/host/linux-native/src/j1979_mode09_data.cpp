#include "j1979_mode09_data.hpp"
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
constexpr std::size_t max_reply = 1030;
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
std::optional<std::string> padded_ascii(std::span<const std::uint8_t> field){
    while(!field.empty()&&field.back()==0)field=field.first(field.size()-1);
    if(field.empty()||std::any_of(field.begin(),field.end(),
        [](auto c){return c<0x20||c>0x7e;}))return {};
    return std::string(field.begin(),field.end());
}
bool vin_char(std::uint8_t c) noexcept {
    return (c>='0'&&c<='9') ||
        (c>='A'&&c<='Z'&&c!='I'&&c!='O'&&c!='Q');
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
bool decode_data(std::string_view request,std::string_view reply,DataRecord& out){
    out={};
    std::vector<std::uint8_t> tx,rx;
    if(request.size()!=4||reply.size()<6||!octets(request,tx)||
        !octets(reply,rx)||tx.size()!=2||rx.size()<3||tx[0]!=9||
        rx[0]!=0x49||rx[1]!=tx[1])return false;
    DataRecord candidate{};
    candidate.info_type=tx[1];
    candidate.request_hex=as_hex(tx);
    candidate.response_hex=as_hex(rx);
    const auto count=rx[2];
    switch(tx[1]){
        case 2: {
            if(rx.size()!=20||count!=1||!std::all_of(rx.begin()+3,
                    rx.end(),vin_char))return false;
            candidate.values.emplace_back(rx.begin()+3,rx.end());
            break;
        }
        case 4: {
            if(count<1||count>16||rx.size()!=3u+16u*count)return false;
            for(std::size_t i=0;i<count;++i){
                const auto value=padded_ascii({rx.data()+3+i*16,16});
                if(!value)return false;
                candidate.values.push_back(*value);
            }
            break;
        }
        case 6: {
            if(count<1||count>64||rx.size()!=3u+4u*count)return false;
            for(std::size_t i=0;i<count;++i)
                candidate.values.push_back(as_hex({rx.data()+3+i*4,4}));
            break;
        }
        case 10: {
            if(count!=1||rx.size()!=23||rx[7]!='-')return false;
            const auto acronym=padded_ascii({rx.data()+3,4});
            const auto description=padded_ascii({rx.data()+8,15});
            if(!acronym||!description)return false;
            candidate.values.push_back(*acronym+"-"+*description);
            break;
        }
        case 8:
        case 11:
        case 13:
        case 15: {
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
        default:return false;
    }
    out=std::move(candidate);
    return true;
}
std::string data_report(const DataRecord& record){
    DataRecord expected{};
    if(!decode_data(record.request_hex,record.response_hex,expected)||
       expected.info_type!=record.info_type||expected.values!=record.values)
        throw std::invalid_argument("Mode 09 decoded data disagrees with exact raw frames");
    std::ostringstream result;
    result<<"{\"schema\":\"camarodiag-j1979-mode09-data-offline-v1\","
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
    result<<"],\"ecu_tx_can_id\":null,\"ecu_rx_can_id\":null,"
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
