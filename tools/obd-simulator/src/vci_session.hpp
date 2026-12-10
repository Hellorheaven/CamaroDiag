#pragma once
#include "slcan_session.hpp"
#include <memory>
#include <cstdint>

namespace cd::sim {
// CDVCI/1 is an original synthetic CAN-frame RPC, not an OEM wire protocol.
class VciSession{
public:
    explicit VciSession(unsigned fixed_protocol=0);
    std::string exchange(const std::string& raw,const Vehicle& vehicle);
private:
    const unsigned fixed_;
    bool identified_=false,extended_=false;
    std::uint64_t sequence_=0;
    std::unique_ptr<SlcanSession> channel_;
    std::string process(const std::string& raw,const Vehicle& vehicle);
};
}
