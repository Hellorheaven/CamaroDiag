#pragma once
#include <string>
#include <vector>
#include <cstdint>
#include <functional>
namespace cd::sim {
enum class Fault { None, NoData, BusError, UnableToConnect, Stopped };
const char* fault_name(Fault fault);
struct Vehicle {
    bool research_diesel=false;
    int rpm=800;
    int coolant_c=90;
    int speed_kmh=0;
    bool engine_dtc=false,transmission=false;
    Fault fault=Fault::None;
};
class ElmSession {
public:
    // 0 = automatic selection, 1–9 = fixed synthetic ELM protocol.
    using CanRecord=std::function<void(const std::string&,const std::vector<std::uint8_t>&)>;
    using LegacyRecord=std::function<void(const std::vector<std::uint8_t>&)>;
    explicit ElmSession(unsigned fixed_protocol=0,bool stn=false,CanRecord record={},LegacyRecord legacy_record={});
    // Complete ASCII command without CR/LF. No hardware transport exists.
    std::string exchange(const std::string& raw,const Vehicle& vehicle);
private:
    bool echo_=true,spaces_=true,headers_=false,linefeeds_=false,automatic_=true;
    const unsigned fixed_protocol_;
    const bool stn_;
    const CanRecord can_record_;
    const LegacyRecord legacy_record_;
    std::string stn_command(const std::string& command);
    unsigned initial_protocol()const{return fixed_protocol_?fixed_protocol_:6;}
    bool accepts(unsigned n)const{return n>=1&&n<=9&&(!fixed_protocol_||n==fixed_protocol_);}
    unsigned protocol_=6,priority_=0x18;
    bool legacy()const{return protocol_>=1&&protocol_<=5;}
    bool extended()const{return protocol_==7||protocol_==9;}
    void select_protocol(unsigned number,bool automatic);
    std::string header_="7DF",filter_,last_;
    void defaults();
    std::string process(const std::string& command,const Vehicle& vehicle);
    std::string diagnostic(const std::string& command,const Vehicle& vehicle,unsigned max_replies=0) const;
    std::string engine_read(const std::string& command,const Vehicle& vehicle) const;
    std::string transmission_read(const std::string& command,const Vehicle& vehicle) const;
    std::string format(const std::vector<std::uint8_t>& pdu,bool tcm=false) const;
};
}
