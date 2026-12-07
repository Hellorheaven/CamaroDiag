#include "j1979_can_network.hpp"
#include "j1979_can.h"
#include <algorithm>
#include <chrono>
#include <iomanip>
#include <stdexcept>
#include <locale>
#include <sstream>
#include <set>
namespace cd::network {
namespace {
const char* tf(bool b){return b?"true":"false";}
std::string hex(std::uint32_t n){std::ostringstream o;o.imbue(std::locale::classic());o<<std::uppercase<<std::hex<<n;return o.str();}
const char* status(State s){
    return s==State::positive?"PASSED":s==State::negative||s==State::pending?"NOT_TESTED":"FAILED";
}
std::string detail(const Classification& c){
    switch(c.state){
    case State::positive:return {};
    case State::negative:return std::string("NRC_")+(c.nrc<16?"0":"")+hex(c.nrc);
    case State::pending:return "PENDING_WITHOUT_FINAL_RESPONSE";
    case State::invalid:return "INVALID_PID00_FRAME";
    case State::conflicting:return "CONFLICTING_RESPONSES";
    }
    return "UNKNOWN";
}
void bytes(std::ostream& o,std::span<const std::uint8_t> b){
    constexpr char digits[]="0123456789ABCDEF";
    o<<'"';for(auto x:b)o<<digits[x>>4]<<digits[x&15];o<<'"';
}
void frame(std::ostream& o,const Frame& f){
    o<<"{\"can_id\":\""<<hex(f.id)<<"\",\"extended\":"<<tf(f.extended)<<",\"rtr\":"<<tf(f.rtr)
      <<",\"error\":"<<tf(f.error)<<",\"data_hex\":";
    bytes(o,f.data);o<<'}';
}
template<class R,class F>void array(std::ostream& o,const R& rows,F emit){
    o<<'[';bool first=true;
    for(const auto& x:rows){if(!first)o<<',';first=false;emit(x);}
    o<<']';
}
}
namespace {
bool valid_utc(std::string_view stamp){
    if(stamp.empty())return true;
    if(stamp.size()!=20||stamp[4]!='-'||stamp[7]!='-'||stamp[10]!='T'||
        stamp[13]!=':'||stamp[16]!=':'||stamp[19]!='Z')return false;
    for(std::size_t i=0;i<stamp.size();++i){
        if(i==4||i==7||i==10||i==13||i==16||i==19)continue;
        if(stamp[i]<'0'||stamp[i]>'9')return false;
    }
    const auto number=[&](std::size_t offset,unsigned count){
        unsigned n=0;while(count--)n=n*10+unsigned(stamp[offset++]-'0');return n;
    };
    const std::chrono::year_month_day day{std::chrono::year{static_cast<int>(number(0,4))},
        std::chrono::month{number(5,2)},std::chrono::day{number(8,2)}};
    return number(0,4)!=0&&day.ok()&&number(11,2)<=23&&number(14,2)<=59&&number(17,2)<=60;
}
}
bool valid_capture_metadata(const CaptureMetadata& m){
    if(m.interface.empty()||m.interface.size()>15||m.window_ms<1||m.window_ms>30000||
        m.budget_ms<m.window_ms||m.budget_ms>600000)return false;
    if(!std::all_of(m.interface.begin(),m.interface.end(),[](unsigned char c){
        return (c>='a'&&c<='z')||(c>='A'&&c<='Z')||(c>='0'&&c<='9')||c=='_'||c=='-'||c=='.';
    }))return false;
    // A wall-clock correction can make finish earlier than start. These
    // are recorded labels only; the monotonic duration is independent.
    return valid_utc(m.started_at_utc)&&valid_utc(m.finished_at_utc);
}
std::string capture_metadata_json(const CaptureMetadata& m){
    if(!valid_capture_metadata(m))throw std::invalid_argument("Invalid network acquisition metadata");
    std::ostringstream o;o.imbue(std::locale::classic());
    // The validator admits only JSON-safe ASCII characters in these strings.
    o<<"{\"transport\":\"LINUX_SOCKETCAN_CLASSIC\",\"interface\":\""<<m.interface
     <<"\",\"window_ms\":"<<m.window_ms<<",\"budget_ms\":"<<m.budget_ms;
    const auto stamp=[&](const char* key,const std::string& value){
        o<<",\""<<key<<"\":";
        if(value.empty())o<<"null";else o<<'"'<<value<<'"';
    };
    stamp("started_at_utc",m.started_at_utc);stamp("finished_at_utc",m.finished_at_utc);
    o<<",\"physical_context_verified\":false}";return o.str();
}
namespace {
std::string discovery_json(const Discovery& d,const CaptureMetadata* metadata,bool historical=false){
    // Historical inspection accepts other platforms' framing and stop labels.
    // Keep the shared projection JSON-safe even for those representations.
    if(d.stop.size()>80||!std::all_of(d.stop.begin(),d.stop.end(),[](unsigned char c){
        return (c>='a'&&c<='z')||(c>='A'&&c<='Z')||(c>='0'&&c<='9')||c=='_';
    }))throw std::invalid_argument("Invalid discovery stop label");
    std::ostringstream o;o.imbue(std::locale::classic());
    o<<"{\"schema\":\""<<(historical?"camarodiag-j1979-historical-can-discovery-projection-v1":
        "camarodiag-j1979-can-discovery-linux-v1")<<"\",\"protocol\":\"SAE-J1979\","
      "\"scope\":\"FUNCTIONAL_PID00_DISCOVERY\",\"addressing\":\""<<(d.extended?"29BIT":"11BIT")
      <<"\",\"request\":";
    frame(o,functional_request(d.extended));
    if(historical)o<<",\"request_is_canonical_projection\":true";
    o<<",\"request_sent\":"<<tf(d.sent)<<",\"completed\":"<<tf(d.completed)
      <<",\"duration_ms\":"<<d.duration_ms<<",\"ignored_frame_count\":"<<d.ignored
      <<",\"stop_reason\":";
    if(d.stop.empty())o<<"null";else o<<'"'<<d.stop<<'"';
    o<<",\"cancelled\":"<<tf(d.stop=="CANCELLED")
      <<",\"physical_vehicle_verified\":false,\"whole_vehicle_coverage_verified\":false,"
        "\"permits_programming\":false,\"not_executed\":[\"MODE_04_CLEAR\",\"MODE_08_CONTROL\"],"
        "\"responders\":";
    array(o,d.responders,[&](const Responder& r){
        const auto& c=r.classification;
        o<<"{\"tx_can_id\":\""<<hex(c.pair.tx)<<"\",\"rx_can_id\":\""<<hex(c.pair.rx)
          <<"\",\"status\":\""<<status(c.state)<<"\",\"detail\":";
        const auto description=detail(c);
        if(description.empty())o<<"null";else o<<'"'<<description<<'"';
        o<<",\"supported_pids\":";
        if(c.state==State::positive){
            std::vector<unsigned> ids;
            for(unsigned bit=0;bit<31;++bit)if(c.bitmap[bit/8]&(0x80u>>(bit%8)))ids.push_back(bit+1);
            array(o,ids,[&](auto id){o<<id;});
        }else o<<"null";
        o<<",\"next_page\":";
        if(c.state==State::positive)o<<tf((c.bitmap[3]&1)!=0);else o<<"null";
        o<<",\"negative_response_code\":";
        if(c.state==State::negative)o<<unsigned(c.nrc);else o<<"null";
        o<<",\"frames\":";array(o,r.frames,[&](const Frame& f){frame(o,f);});o<<'}';
    });
    o<<",\"eligible_response_ids\":";array(o,d.eligible,[&](auto id){o<<'"'<<hex(id)<<'"';});
    o<<",\"raw_frames\":";array(o,d.frames,[&](const Frame& f){frame(o,f);});
    if(metadata)o<<",\"acquisition\":"<<capture_metadata_json(*metadata);
    o<<"}\n";return o.str();
}
}
std::string report(const Discovery& d,const CaptureMetadata* metadata){
    // Native acquisition classifications must match the retained raw frames.
    (void)checked_discovery(d);
    return discovery_json(d,metadata);
}
namespace history_detail {
// Used only by the already-inspected cross-platform historical projection.
// An Android ELM response may omit CAN padding; it is not native SocketCAN.
std::string discovery_projection(const Discovery& d){return discovery_json(d,nullptr,true);}
}
namespace {
void validate_scan_envelope(const Scan& s){
    (void)checked_discovery(s.discovery);
    const auto require=[](bool ok){
        if(!ok)throw std::invalid_argument("Inconsistent selected CAN network report");
    };
    require(s.vin.empty()||(s.vin.size()==17&&j1979_can_valid_vin(s.vin.c_str())));
    require(!s.selected.empty()&&s.selected.size()<=max_targets&&s.ecus.size()==s.selected.size());
    require(s.duration_ms<=3600000);
    require(!s.budget_includes_discovery||s.budget_ms.has_value());
    if(s.budget_ms){
        require(*s.budget_ms>0&&*s.budget_ms<=600000);
        if(s.completed)require(s.duration_ms<*s.budget_ms);
        if(s.budget_includes_discovery&&s.stop!="CLOCK_INVALID"&&
            s.stop!="SELECTED_RESPONDER_UNVERIFIED")
            require(s.duration_ms>=s.discovery.duration_ms);
    }
    std::set<std::uint32_t> seen;
    std::string terminal=valid_targets(s.discovery,s.selected)?"":"SELECTED_RESPONDER_UNVERIFIED";
    for(std::size_t i=0;i<s.selected.size();++i){
        const auto id=s.selected[i];
        const auto pair=response_pair(id,s.discovery.extended);
        const auto& row=s.ecus[i];
        require(pair.has_value()&&seen.insert(id).second&&row.pair==*pair);
        require(row.status=="PASSED"||row.status=="FAILED"||row.status=="NOT_TESTED");
        if(!terminal.empty()){
            require(row.status=="NOT_TESTED"&&row.json.empty()&&row.error==terminal);
        }else if(row.status=="PASSED"){
            require(row.error.empty()&&!row.json.empty());
        }else{
            require(!row.error.empty());
            terminal=row.error;
        }
    }
    require(s.stop==terminal&&s.completed==terminal.empty());
}
}
std::string report(const Scan& s,const CaptureMetadata* metadata){
    validate_scan_envelope(s);
    std::ostringstream o;o.imbue(std::locale::classic());
    auto quoted=[&](std::string_view value){
        o<<'"';for(unsigned char c:value){
            if(c=='"'||c=='\\')o<<'\\'<<char(c);
            else if(c>=32&&c<=126)o<<char(c);
            else o<<"?";
        }o<<'"';
    };
    o<<"{\"schema\":\"camarodiag-j1979-can-network-linux-v1\",\"protocol\":\"SAE-J1979\","
       "\"scope\":\"EXPLICIT_PHYSICAL_RESPONDER_SET\",\"declared_vin\":";
    if(s.vin.empty())o<<"null";else quoted(s.vin);
    o<<",\"completed\":"<<tf(s.completed)<<",\"duration_ms\":"<<s.duration_ms;
    if(s.budget_ms)o<<",\"budget_ms\":"<<*s.budget_ms
        <<",\"budget_scope\":\""<<(s.budget_includes_discovery?"TOTAL_DISCOVERY_AND_PHYSICAL":"PHYSICAL_ONLY")<<'"';
    o<<",\"stop_reason\":";
    if(s.stop.empty())o<<"null";else quoted(s.stop);
    o<<",\"physical_vehicle_verified\":false,\"whole_vehicle_coverage_verified\":false,"
        "\"permits_programming\":false,\"selected_response_ids\":";
    array(o,s.selected,[&](auto id){quoted(hex(id));});
    o<<",\"discovery\":"<<report(s.discovery)<<",\"ecu_reports\":";
    array(o,s.ecus,[&](const EcuReport& row){
        o<<"{\"tx_can_id\":";quoted(hex(row.pair.tx));o<<",\"rx_can_id\":";quoted(hex(row.pair.rx));
        o<<",\"status\":";quoted(row.status);o<<",\"error\":";
        if(row.error.empty())o<<"null";else quoted(row.error);
        o<<",\"report\":";if(row.json.empty())o<<"null";else o<<row.json;
        o<<'}';
    });
    if(metadata){
        if(!s.budget_ms||*s.budget_ms!=metadata->budget_ms||!s.budget_includes_discovery)
            throw std::invalid_argument("Network metadata budget differs from campaign");
        o<<",\"acquisition\":"<<capture_metadata_json(*metadata);
    }
    o<<"}\n";return o.str();
}
std::string summary(const Discovery& d){
    std::ostringstream o;o.imbue(std::locale::classic());
    for(const auto& row:d.responders){
        const auto& c=row.classification;
        o<<hex(c.pair.rx)<<" ["<<status(c.state)<<"] "<<detail(c)<<'\n';
    }
    return o.str();
}
std::string summary(const Scan& s){
    std::ostringstream o;o.imbue(std::locale::classic());
    o<<summary(s.discovery);
    for(const auto& row:s.ecus)o<<hex(row.pair.rx)<<" ["<<row.status<<"] "<<row.error<<'\n';
    return o.str();
}
}
