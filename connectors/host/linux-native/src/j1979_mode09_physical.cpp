#include "j1979_mode09_physical.hpp"
#include <algorithm>
#include <array>
#include <sstream>
#include <stdexcept>
namespace cd::j1979::mode09 {
namespace {
void require(bool ok,const char* msg){if(!ok)throw std::invalid_argument(msg);}
bool pair(std::uint32_t tx,std::uint32_t rx) noexcept {
    if(tx<=0x7ff)return tx>=0x7e0&&tx<=0x7e7&&rx==tx+8;
    if(tx>0x1fffffff||rx>0x1fffffff||(tx&0x1fff00ff)!=0x18da00f1)return false;
    const auto ecu=(tx>>8)&255u;return ecu<0xf0&&rx==(0x18daf100u|ecu);
}
bool ifname(std::string_view s){
    if(s.empty()||s.size()>15)return false;
    for(char c:s)if(!(c>='a'&&c<='z')&&!(c>='A'&&c<='Z')&&
        !(c>='0'&&c<='9')&&c!='_'&&c!='-'&&c!='.')return false;
    return true;
}
std::string hex(std::span<const std::uint8_t> bytes){
    constexpr char alphabet[]="0123456789ABCDEF";
    std::string result;
    for(auto b:bytes){result+=alphabet[b>>4];result+=alphabet[b&15];}
    return result;
}
}
bool physical_pair(std::uint32_t tx,std::uint32_t rx) noexcept {
    return pair(tx,rx);
}
Capture discover_physical(Exchange exchange,std::function<bool()> current,
    std::function<std::uint64_t()> clock,unsigned budget){
    require(exchange&&current&&clock&&budget>=100&&budget<=30000,
        "Explicit physical ECU exchange and bounded time budget required");
    const auto start=clock();auto previous=start;
    require(start!=0,"Physical ECU clock unavailable");
    Capture result{};
    for(unsigned index=0;index<8;++index){
        if(!current())throw std::runtime_error("CANCELLED");
        const auto before=clock();
        if(before<previous||before<start||before-start>=budget)
            throw std::runtime_error("BUDGET_OR_CLOCK_EXPIRED");
        previous=before;
        const auto remaining=budget-static_cast<unsigned>(before-start);
        const std::array<std::uint8_t,2> request{9,static_cast<std::uint8_t>(index*32)};
        std::vector<std::uint8_t> response;
        const auto rc=exchange(request,response,std::min(2500u,remaining));
        if(!current())throw std::runtime_error("CANCELLED");
        const auto after=clock();
        if(after<before||after-start>=budget)
            throw std::runtime_error("LATE_RESPONSE_OR_CLOCK_ERROR");
        previous=after;
        if(rc!=0)throw std::runtime_error(rc==1?"NO_ECU_REPLY":"CAN_TRANSPORT_ERROR");
        if(response.size()!=6)throw std::runtime_error("INVALID_MODE09_RESPONSE_LENGTH");
        Page page{};
        if(!decode(hex(request),hex(response),page))
            throw std::runtime_error("UNRELATED_OR_MALFORMED_MODE09_PAGE");
        result.supported.insert(result.supported.end(),page.types.begin(),page.types.end());
        result.pages.push_back(std::move(page));
        if(!result.pages.back().next)return result;
    }
    return result;
}
static std::string physical_report(const Capture& capture,std::uint32_t tx,
    std::uint32_t rx,unsigned baud,std::string_view source,std::string_view adapter){
    require(physical_pair(tx,rx)&&
        (baud==250000||baud==500000)&&!capture.pages.empty()&&
        capture.pages.size()<=8&&capture.supported.size()<=256,
        "Invalid selected physical ECU scope or incomplete Mode 09 evidence");
    std::vector<std::uint8_t> observed;
    for(std::size_t i=0;i<capture.pages.size();++i){
        const auto& page=capture.pages[i];
        Page checked{};
        require(page.base==i*32&&decode(page.request_hex,page.response_hex,checked)&&
            checked.request_hex==page.request_hex&&
            checked.response_hex==page.response_hex&&
            checked.next==page.next&&checked.types==page.types&&
            (i+1<capture.pages.size()?checked.next:(!checked.next||i==7)),
            "Mode 09 evidence does not match original application frames");
        observed.insert(observed.end(),checked.types.begin(),checked.types.end());
    }
    require(observed==capture.supported,"Mode 09 inventory differs from raw TX/RX");
    std::ostringstream output;
    output<<"{\"schema\":\"camarodiag-j1979-mode09-availability-can-v1\","
          <<"\"protocol\":\"SAE-J1979\","
          <<"\"transport\":\"ISO-15765-4-CLASSIC-CAN\","
          <<"\"adapter\":\""<<adapter<<"\","
          <<"\"requested_baud\":"<<baud<<","
          <<"\"ecu_tx_can_id\":"<<tx<<",\"ecu_rx_can_id\":"<<rx<<","
          <<"\"source\":\""<<source<<"\","
          <<"\"result\":\"OBSERVED_SUPPORT_PAGES\","
          <<"\"page_count\":"<<capture.pages.size()<<","
          <<"\"supported_info_types\":[";
    for(std::size_t i=0;i<observed.size();++i){
        if(i)output<<',';
        output<<static_cast<unsigned>(observed[i]);
    }
    output<<"],\"exchanges\":[";
    for(std::size_t i=0;i<capture.pages.size();++i){
        if(i)output<<',';
        const auto& p=capture.pages[i];
        output<<"{\"page_base\":"<<static_cast<unsigned>(p.base)
              <<",\"request_hex\":\""<<p.request_hex
              <<"\",\"response_hex\":\""<<p.response_hex<<"\"}";
    }
    output<<"],\"vin_observed\":null,"
          <<"\"physical_vehicle_verified\":false,"
          <<"\"ecu_identity_verified\":false,"
          <<"\"permits_programming\":false,\"writes_executed\":false}\n";
    const auto result=output.str();
    require(result.size()<=64*1024,"Mode 09 report size limit");
    return result;
}
std::string socket_report(const Capture& capture,std::uint32_t tx,std::uint32_t rx,
    unsigned baud,std::string_view interface){
    require(ifname(interface),"Invalid SocketCAN interface");
    return physical_report(capture,tx,rx,baud,"SOCKETCAN_PHYSICAL_LINK",
        std::string("SocketCAN:")+std::string(interface));
}
std::string elm_report(const Capture& capture,std::uint32_t tx,std::uint32_t rx,unsigned profile){
    require(profile>=6&&profile<=9&&((profile==7||profile==9)==(tx>0x7ff)),
        "ELM profile/addressing mismatch");
    return physical_report(capture,tx,rx,profile<=7?500000u:250000u,
        "ELM327_PHYSICAL_CAN_LINK","ELM327:profile="+std::to_string(profile));
}
}
