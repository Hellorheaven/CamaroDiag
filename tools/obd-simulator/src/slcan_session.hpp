#pragma once
#include "elm_session.hpp"
#include <chrono>
#include <map>
#include <string>
#include <vector>

namespace cd::sim {
// LAWICEL ASCII laboratory subset. No USB, serial device or physical CAN.
class SlcanSession {
public:
    explicit SlcanSession(unsigned fixed_protocol=0);
    std::string exchange(const std::string& raw,const Vehicle& vehicle);
private:
    struct Frame{bool extended;std::string id;std::vector<std::uint8_t> bytes;};
    using Clock=std::chrono::steady_clock;
    struct Pending{std::string source;std::vector<std::uint8_t> bytes;Clock::time_point expires;};
    const unsigned fixed_;
    unsigned rate_=0;
    bool opened_=false;
    std::map<std::string,Pending> pending_;
    unsigned protocol(bool extended)const;
    std::string transfer(const Frame& frame,const Vehicle& vehicle);
    static bool parse(const std::string& raw,Frame& frame);
};
}
