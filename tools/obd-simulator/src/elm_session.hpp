#pragma once
#include <string>
#include <vector>
#include <cstdint>
namespace cd::sim {
struct Vehicle {
    bool research_diesel=false;
    int rpm=800;
    int coolant_c=90;
    int speed_kmh=0;
    bool engine_dtc=false,transmission=false;
};
class ElmSession {
public:
    // Complete ASCII command without CR/LF. No hardware transport exists.
    std::string exchange(const std::string& raw,const Vehicle& vehicle);
private:
    bool echo_=true,spaces_=true,headers_=false,linefeeds_=false,automatic_=true;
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
