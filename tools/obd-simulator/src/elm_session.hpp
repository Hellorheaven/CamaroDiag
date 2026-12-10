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
};
class ElmSession {
public:
    // Complete ASCII command without CR/LF. No hardware transport exists.
    std::string exchange(const std::string& raw,const Vehicle& vehicle);
private:
    bool echo_=true,spaces_=true,headers_=false,linefeeds_=false,automatic_=true;
    std::string header_="7DF",filter_,last_;
    void defaults();
    std::string process(const std::string& command,const Vehicle& vehicle);
    std::string format(const std::vector<std::uint8_t>& pdu) const;
};
}
