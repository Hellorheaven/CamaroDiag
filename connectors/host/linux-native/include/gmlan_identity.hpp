#pragma once
#include <array>
#include <cstdint>
#include <functional>
#include <span>
#include <string>
#include <string_view>
#include <vector>

namespace cd::gmlan {
using Bytes=std::span<const std::uint8_t>;
using Data=std::vector<std::uint8_t>;
inline bool allowed_identity(Bytes q) noexcept {
    return q.size()==2&&q[0]==0x1a&&(q[1]==0x90||q[1]==0xc1||q[1]==0xc9);
}
enum class State { positive, unsupported, denied, malformed, empty_slot };
struct Field {
    State state{State::malformed};
    std::string vin;
    std::uint32_t osid{};
    std::uint8_t nrc{};
};
Field decode(std::uint8_t did,Bytes response);
struct Identity {
    std::string vin;
    std::uint32_t osid{};
    std::uint8_t did{};
    bool operator==(const Identity&) const = default;
};
struct Observation {
    std::array<std::uint8_t,2> request{};
    Data response;
    int transport_result{};
};
struct Result {
    bool completed{};
    std::string stop_reason;
    Identity first,second;
    std::vector<Observation> steps;
};
using Exchange=std::function<int(Bytes,Data&)>;
using Current=std::function<bool()>;
Result read_stable(std::string_view expected_vin,const Exchange&,const Current&);
int cli(int argc,char** argv);
}
