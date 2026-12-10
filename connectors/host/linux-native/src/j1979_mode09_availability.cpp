#include "j1979_mode09_availability.hpp"
#include "native_evidence_io.hpp"
#include <array>
#include <cstdint>
#include <iostream>
#include <span>
#include <sstream>
#include <stdexcept>
#include <string>
#include <string_view>
#include <utility>

namespace cd::j1979::mode09 {
namespace {
int nibble(char value) noexcept {
    if (value >= '0' && value <= '9') return value-'0';
    if (value >= 'A' && value <= 'F') return value-'A'+10;
    if (value >= 'a' && value <= 'f') return value-'a'+10;
    return -1;
}
bool octets(std::string_view text, std::span<std::uint8_t> result) noexcept {
    if (text.size()!=result.size()*2) return false;
    for (std::size_t i=0;i<result.size();++i) {
        const int high=nibble(text[2*i]),low=nibble(text[2*i+1]);
        if (high<0||low<0) return false;
        result[i]=static_cast<std::uint8_t>(high*16+low);
    }
    return true;
}
std::string uppercase_hex(std::span<const std::uint8_t> bytes) {
    constexpr char alphabet[]="0123456789ABCDEF";
    std::string text;
    text.reserve(bytes.size()*2);
    for (const auto byte:bytes) {
        text+=alphabet[byte>>4];
        text+=alphabet[byte&0x0F];
    }
    return text;
}
}
bool decode(std::string_view request, std::string_view reply, Page& out) {
    out={};
    std::array<std::uint8_t,2> tx{};
    std::array<std::uint8_t,6> rx{};
    if (!octets(request,tx)||!octets(reply,rx)||tx[0]!=0x09||
        tx[1]>0xE0||tx[1]%0x20!=0||rx[0]!=0x49||rx[1]!=tx[1])
        return false;
    Page candidate{};
    candidate.base=tx[1];
    for (unsigned bit=0;bit<32;++bit) {
        if (!(rx[2+bit/8]&(0x80u>>(bit%8))))continue;
        const unsigned info=static_cast<unsigned>(candidate.base)+bit+1u;
        if (info>0xFFu)return false;
        candidate.types.push_back(static_cast<std::uint8_t>(info));
    }
    candidate.next=candidate.base<0xE0 &&
        !candidate.types.empty() &&
        candidate.types.back()==static_cast<unsigned>(candidate.base)+0x20;
    candidate.request_hex=uppercase_hex(tx);
    candidate.response_hex=uppercase_hex(rx);
    out=std::move(candidate);
    return true;
}
std::string report(const Page& page) {
    // The exported Page is a public value type. Rebuild the claims even
    // when the caller did not obtain it from decode(), and emit only
    // canonical ASCII hex; arbitrary strings never reach the JSON writer.
    Page checked{};
    if(!decode(page.request_hex,page.response_hex,checked)||
       checked.base!=page.base||checked.next!=page.next||checked.types!=page.types||
       checked.request_hex!=page.request_hex||checked.response_hex!=page.response_hex)
        throw std::invalid_argument("Mode 09 offline availability differs from raw evidence");
    // Exact schema parity with Windows' offline inspector. No invented source,
    // vehicle, ECU, VIN, write access or physical validation.
    std::ostringstream result;
    result<<"{\"schema\":\"camarodiag-j1979-mode09-availability-offline-v1\","
          <<"\"protocol\":\"SAE-J1979\","
          <<"\"source\":\"OFFLINE_RAW_APPLICATION_PAYLOADS\","
          <<"\"request_hex\":\""<<page.request_hex<<"\","
          <<"\"response_hex\":\""<<page.response_hex<<"\","
          <<"\"base_info_type\":"<<static_cast<unsigned>(page.base)
          <<",\"info_types\":[";
    for (std::size_t i=0;i<page.types.size();++i) {
        if (i)result<<',';
        result<<static_cast<unsigned>(page.types[i]);
    }
    result<<"],\"next_page_advertised\":"<<(page.next?"true":"false")
          <<",\"ecu_tx_can_id\":null,\"ecu_rx_can_id\":null,"
          <<"\"vin_observed\":null,"
          <<"\"ecu_identity_verified\":false,"
          <<"\"physical_vehicle_verified\":false,"
          <<"\"permits_programming\":false,\"writes_executed\":false}\n";
    return result.str();
}
int inspect_offline(int argc, char** argv) noexcept {
    if(argc!=5||!argv||!argv[1]||std::string_view(argv[1])!=
        "--inspect-j1979-mode09-availability"||!argv[2]||!argv[3]||
        !argv[4]||!*argv[4]) {
        std::cerr<<"Expected exact Mode 09 request, response and new evidence JSON path\n";
        return 2;
    }
    try {
        Page page;
        if (!decode(argv[2],argv[3],page)) {
            std::cerr<<"Malformed or unrelated SAE J1979 Mode 09 availability response\n";
            return 2;
        }
        const auto text=report(page);
        const auto* data=reinterpret_cast<const unsigned char*>(text.data());
        if (!cd::evidenceio::create_new(argv[4],{data,text.size()})) {
            std::cerr<<"Mode 09 evidence must be written to a new verified file\n";
            return 2;
        }
        return 0;
    } catch(...) {
        std::cerr<<"Mode 09 offline inspection failed\n";
        return 2;
    }
}
}
