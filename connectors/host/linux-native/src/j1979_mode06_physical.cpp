#include "j1979_mode06_physical.hpp"
#include "j1979_monitor_availability.hpp"
#include "j1979_policy.h"
#include "native_json.hpp"
#include <algorithm>
#include <array>
#include <cstdint>
#include <iomanip>
#include <locale>
#include <sstream>
#include <stdexcept>
#include <string>
#include <utility>

namespace cd::j1979::mode06 {
namespace {
void require(bool ok,const char* reason) {
    if(!ok)throw std::invalid_argument(reason);
}
std::string hex(std::span<const std::uint8_t> bytes) {
    static constexpr char alphabet[]="0123456789ABCDEF";
    std::string result;
    result.reserve(bytes.size()*2);
    for(auto b:bytes){result+=alphabet[b>>4];result+=alphabet[b&15];}
    return result;
}
int nibble(char ch) noexcept {
    if(ch>='0'&&ch<='9')return ch-'0';
    if(ch>='A'&&ch<='F')return ch-'A'+10;
    return -1;
}
std::vector<std::uint8_t> unhex(std::string_view text) {
    require(!text.empty() && text.size()%2==0 && text.size()<=8190,
        "Mode 06 exact application hex length");
    std::vector<std::uint8_t> result;
    result.reserve(text.size()/2);
    for(std::size_t i=0;i<text.size();i+=2) {
        const auto a=nibble(text[i]),b=nibble(text[i+1]);
        require(a>=0&&b>=0,"Mode 06 source must use canonical uppercase hex");
        result.push_back(static_cast<std::uint8_t>(a*16+b));
    }
    return result;
}
std::vector<j1979_monitor_record> parse_tests(std::span<const std::uint8_t> tx,
    std::span<const std::uint8_t> rx) {
    require(tx.size()==2&&rx.size()<=4095,"Mode 06 selected test size");
    const auto count=j1979_monitor_count(tx.data(),rx.data(),rx.size());
    require(count>=1&&count<=455,"Mode 06 test count or MID response invalid");
    std::vector<j1979_monitor_record> result;
    result.reserve(count);
    for(std::size_t i=0;i<count;++i) {
        j1979_monitor_record value{};
        require(j1979_monitor_decode(tx.data(),rx.data(),rx.size(),i,&value),
            "Mode 06 native test record malformed");
        result.push_back(value);
    }
    return result;
}
cd::json::Value integer(std::uint64_t n) {
    return cd::json::Value{cd::json::Integer{std::to_string(n)}};
}
cd::json::Value text(std::string_view s) {
    return cd::json::Value{std::string(s)};
}
cd::json::Value decimal(double n) {
    std::ostringstream stream;
    stream.imbue(std::locale::classic());
    stream<<std::setprecision(17)<<n;
    auto value=stream.str();
    if(value.find_first_of(".eE")==std::string::npos)value+=".0";
    return cd::json::Value{cd::json::Decimal{value}};
}
bool interface_name(std::string_view name) {
    if(name.empty()||name.size()>15)return false;
    for(char c:name)
        if(!(c>='a'&&c<='z') && !(c>='A'&&c<='Z') &&
           !(c>='0'&&c<='9') && c!='_'&&c!='-'&&c!='.')return false;
    return true;
}
}
bool decode_page(std::span<const std::uint8_t> request,
    std::span<const std::uint8_t> response,Page& output) {
    output={};
    const auto decoded=cd::j1979::decode_mode06_availability(request,response);
    if(!decoded)return false;
    output.base_mid=decoded->base_mid;
    output.request_hex=hex(request);
    output.response_hex=hex(response);
    output.mids=decoded->monitor_ids;
    output.next=decoded->next_page_advertised;
    return true;
}
static Capture acquire(Exchange exchange,std::function<bool()> current,
    std::function<std::uint64_t()> clock,unsigned budget,std::uint8_t mid,bool selected) {
    require(exchange&&current&&clock&&budget>=100&&budget<=30000&&(!selected||(mid!=0&&mid%32!=0)),
        "Physical Mode 06 ECU and selected test MID required");
    const auto start=clock();
    require(start!=0,"Mode 06 physical monotonic clock unavailable");
    auto previous=start;
    auto one=[&](const std::array<std::uint8_t,2>& request){
        require(current(),"Physical Mode 06 ECU context no longer current");
        const auto before=clock();
        if(before<previous||before<start||before-start>=budget)
            throw std::runtime_error("Physical Mode 06 deadline/clock exceeded before TX");
        const auto remaining=budget-static_cast<unsigned>(before-start);
        std::vector<std::uint8_t> response;
        const auto rc=exchange(request,response,std::min(2500u,remaining));
        require(current(),"Mode 06 ECU context revoked during RX");
        const auto after=clock();
        if(after<before||after<start||after-start>=budget)
            throw std::runtime_error("Physical Mode 06 late response/clock regression");
        previous=after;
        if(rc!=0)throw std::runtime_error(
            rc==1?"Physical Mode 06 ECU timed out":"Physical Mode 06 CAN transport error");
        require(!response.empty()&&response.size()<=4095,
            "Physical Mode 06 ECU response size limit");
        return response;
    };
    Capture result{};
    bool completed=false;
    for(unsigned index=0;index<8;++index){
        const std::array<std::uint8_t,2> request{6,
            static_cast<std::uint8_t>(index*32)};
        const auto response=one(request);
        Page page{};
        require(decode_page(request,response,page),
            "Mode 06 bitmap from another MID or ECU");
        result.supported.insert(result.supported.end(),page.mids.begin(),page.mids.end());
        result.pages.push_back(std::move(page));
        if(!result.pages.back().next){completed=true;break;}
    }
    require(completed,"Mode 06 physical monitor support pages incomplete");
    if(!selected)return result;
    require(std::find(result.supported.begin(),result.supported.end(),mid)!=
        result.supported.end(),"Mode 06 monitor not advertised by selected ECU");
    const std::array<std::uint8_t,2> request{6,mid};
    const auto response=one(request);
    result.tests=parse_tests(request,response);
    result.selected_mid=mid;
    result.request_hex=hex(request);
    result.response_hex=hex(response);
    return result;
}
Capture discover_and_read(Exchange exchange,std::function<bool()> current,
    std::function<std::uint64_t()> clock,unsigned budget,std::uint8_t mid){
    return acquire(std::move(exchange),std::move(current),std::move(clock),budget,mid,true);
}
Capture discover_physical(Exchange exchange,std::function<bool()> current,
    std::function<std::uint64_t()> clock,unsigned budget){
    return acquire(std::move(exchange),std::move(current),std::move(clock),budget,0,false);
}
static std::string physical_report(const Capture& capture,std::uint32_t tx,
    std::uint32_t rx,unsigned baud,std::string_view source,std::string_view adapter) {
    require(cd_j1979_native_physical_pair(tx,rx,tx>0x7ff) &&
        (baud==250000||baud==500000) &&
        capture.pages.size()>=1&&capture.pages.size()<=8 &&
        capture.selected_mid!=0&&capture.selected_mid%32!=0,
        "Mode 06 physical CAN parameters invalid");
    cd::json::Value::Array availability;
    std::vector<std::uint8_t> supported;
    for(std::size_t i=0;i<capture.pages.size();++i) {
        const auto& page=capture.pages[i];
        Page replay{};
        const auto req=unhex(page.request_hex),reply=unhex(page.response_hex);
        require(decode_page(req,reply,replay)&&page.base_mid==i*32&&
            replay.base_mid==page.base_mid&&replay.mids==page.mids&&
            replay.next==page.next &&
            (i+1<capture.pages.size()?page.next:!page.next),
            "Mode 06 support pages do not agree with original raw ECU bytes");
        supported.insert(supported.end(),replay.mids.begin(),replay.mids.end());
        availability.emplace_back(cd::json::Value{cd::json::Value::Object{
            {"base_mid",integer(replay.base_mid)},
            {"request_hex",text(replay.request_hex)},
            {"response_hex",text(replay.response_hex)}
        }});
    }
    require(supported==capture.supported,
        "Physical Mode 06 support inventory diverges from captured pages");
    require(std::find(supported.begin(),supported.end(),capture.selected_mid)!=
        supported.end(),"Physical Mode 06 selected MID never advertised");
    const auto request=unhex(capture.request_hex),response=unhex(capture.response_hex);
    require(request.size()==2&&request[0]==6&&request[1]==capture.selected_mid,
        "Physical Mode 06 selected MID request does not match source");
    const auto decoded=parse_tests(request,response);
    require(decoded.size()==capture.tests.size(),
        "Mode 06 decoded test count differs from actual RX");
    cd::json::Value::Array records;
    for(std::size_t i=0;i<decoded.size();++i){
        const auto& row=decoded[i],stored=capture.tests[i];
        require(row.monitor_id==stored.monitor_id&&row.test_id==stored.test_id&&
            row.scaling_id==stored.scaling_id&&row.encoded_value==stored.encoded_value&&
            row.encoded_minimum==stored.encoded_minimum&&
            row.encoded_maximum==stored.encoded_maximum&&row.scaled==stored.scaled,
            "Physical Mode 06 claimed test differs from raw response");
        cd::json::Value scaled{};
        if(row.scaled) {
            require(row.unit && stored.unit && std::string_view(row.unit)==stored.unit &&
                row.value==stored.value&&row.minimum==stored.minimum&&
                row.maximum==stored.maximum&&row.relation==stored.relation,
                "Physical Mode 06 monitor engineering values were altered");
            scaled=cd::json::Value{cd::json::Value::Object{
                {"definition",text("ISO15031-5:2006-ANNEX-E-SUBSET")},
                {"unit",text(row.unit)},{"value",decimal(row.value)},
                {"minimum",decimal(row.minimum)},{"maximum",decimal(row.maximum)},
                {"numeric_relation",text(j1979_monitor_relation_name(row.relation))},
                {"monitor_verdict",cd::json::Value{}}
            }};
        }
        records.emplace_back(cd::json::Value{cd::json::Value::Object{
            {"record_index",integer(i)},{"monitor_id",integer(row.monitor_id)},
            {"test_id",integer(row.test_id)},{"unit_scaling_id",integer(row.scaling_id)},
            {"value_encoded",integer(row.encoded_value)},
            {"minimum_encoded",integer(row.encoded_minimum)},
            {"maximum_encoded",integer(row.encoded_maximum)},
            {"scaled",std::move(scaled)}
        }});
    }
    cd::json::Value::Array mids;
    for(auto value:supported)mids.emplace_back(integer(value));
    const cd::json::Value root{cd::json::Value::Object{
        {"schema",text("camarodiag-j1979-mode06-read-can-v1")},
        {"protocol",text("SAE-J1979")},
        {"transport",text("ISO-15765-4-CLASSIC-CAN")},
        {"source",text(source)},
        {"adapter",text(adapter)},
        {"requested_baud",integer(baud)},
        {"ecu_tx_can_id",integer(tx)},{"ecu_rx_can_id",integer(rx)},
        {"result",text("OBSERVED_MONITOR_TESTS")},
        {"selected_mid",integer(capture.selected_mid)},
        {"request_hex",text(capture.request_hex)},
        {"response_hex",text(capture.response_hex)},
        {"supported_mids",cd::json::Value{std::move(mids)}},
        {"availability",cd::json::Value{std::move(availability)}},
        {"records",cd::json::Value{std::move(records)}},
        {"vin_observed",cd::json::Value{}},
        {"physical_vehicle_verified",cd::json::Value{false}},
        {"ecu_identity_verified",cd::json::Value{false}},
        {"monitor_verdict",cd::json::Value{}},
        {"permits_programming",cd::json::Value{false}},
        {"writes_executed",cd::json::Value{false}}
    }};
    return cd::json::serialize(root,64*1024)+"\n";
}
std::string socket_report(const Capture& capture,std::uint32_t tx,
    std::uint32_t rx,unsigned baud,std::string_view interface){
    require(interface_name(interface),"Invalid SocketCAN interface");
    return physical_report(capture,tx,rx,baud,"SOCKETCAN_PHYSICAL_LINK",
        std::string("SocketCAN:")+std::string(interface));
}
std::string elm_report(const Capture& capture,std::uint32_t tx,std::uint32_t rx,unsigned profile){
    require(profile>=6&&profile<=9&&((profile==7||profile==9)==(tx>0x7ff)),
        "ELM profile/addressing mismatch");
    return physical_report(capture,tx,rx,profile<=7?500000u:250000u,
        "ELM327_PHYSICAL_CAN_LINK","ELM327:profile="+std::to_string(profile));
}
static std::string inventory_report(const Capture& capture,std::uint32_t tx,std::uint32_t rx,
    unsigned baud,std::string_view source,std::string_view adapter){
    require(cd_j1979_native_physical_pair(tx,rx,tx>0x7ff)&&(baud==250000||baud==500000)&&
        !capture.pages.empty()&&capture.pages.size()<=8&&capture.selected_mid==0&&
        capture.tests.empty()&&capture.request_hex.empty()&&capture.response_hex.empty(),
        "Mode 06 inventory must contain only support pages");
    using V=cd::json::Value;
    V::Array pages,mids;
    std::vector<std::uint8_t> supported;
    for(std::size_t i=0;i<capture.pages.size();++i){
        const auto& p=capture.pages[i];
        Page checked{};
        require(decode_page(unhex(p.request_hex),unhex(p.response_hex),checked)&&
            p.base_mid==i*32&&checked.base_mid==p.base_mid&&checked.mids==p.mids&&
            checked.next==p.next&&(i+1<capture.pages.size()?p.next:!p.next),
            "Mode 06 inventory page mismatch or missing continuation");
        supported.insert(supported.end(),checked.mids.begin(),checked.mids.end());
        pages.emplace_back(V{V::Object{{"base_mid",integer(p.base_mid)},
            {"request_hex",text(p.request_hex)},{"response_hex",text(p.response_hex)}}});
    }
    require(supported==capture.supported,"Mode 06 MID inventory differs from raw pages");
    for(auto mid:supported)mids.emplace_back(integer(mid));
    return cd::json::serialize(V{V::Object{
        {"schema",text("camarodiag-j1979-mode06-availability-can-v1")},
        {"protocol",text("SAE-J1979")},{"transport",text("ISO-15765-4-CLASSIC-CAN")},
        {"source",text(source)},{"adapter",text(adapter)},{"requested_baud",integer(baud)},
        {"ecu_tx_can_id",integer(tx)},{"ecu_rx_can_id",integer(rx)},
        {"result",text("OBSERVED_SUPPORT_PAGES")},{"page_count",integer(pages.size())},
        {"availability",V{std::move(pages)}},{"supported_mids",V{std::move(mids)}},
        {"vin_observed",V{}},{"monitor_verdict",V{}},
        {"physical_vehicle_verified",V{false}},{"ecu_identity_verified",V{false}},
        {"permits_programming",V{false}},{"writes_executed",V{false}}
    }},64u*1024u)+"\n";
}
std::string socket_inventory_report(const Capture& c,std::uint32_t tx,std::uint32_t rx,
    unsigned baud,std::string_view interface){
    require(interface_name(interface),"Invalid SocketCAN interface");
    return inventory_report(c,tx,rx,baud,"SOCKETCAN_PHYSICAL_LINK","SocketCAN:"+std::string(interface));
}
std::string elm_inventory_report(const Capture& c,std::uint32_t tx,std::uint32_t rx,unsigned profile){
    require(profile>=6&&profile<=9&&((profile==7||profile==9)==(tx>0x7ff)),
        "ELM profile/addressing mismatch");
    return inventory_report(c,tx,rx,profile<=7?500000u:250000u,
        "ELM327_PHYSICAL_CAN_LINK","ELM327:profile="+std::to_string(profile));
}
}
