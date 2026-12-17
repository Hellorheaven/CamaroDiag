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

/* GMW3110 failure-record inventory/read. Record IDs are opaque four-byte
 * values, and no payload is interpreted without a documented layout. */
using RecordId=std::array<std::uint8_t,4>;
struct FailureIndex {
    std::uint8_t status{};
    std::vector<RecordId> ids;
};
inline bool allowed_failure_query(Bytes q) noexcept {
    return (q.size()==2&&q[0]==0x12&&q[1]==1)||
           (q.size()==6&&q[0]==0x12&&q[1]==2);
}
bool decode_failure_index(Bytes,FailureIndex&);
bool matches_failure_record(const RecordId&,Bytes) noexcept;
struct FailureObservation {
    Data request,response;
    int transport_result{};
};
struct FailureResult {
    bool completed{};
    std::string stop_reason,first_vin,final_vin;
    FailureIndex index;
    bool index_observed{};
    std::vector<FailureObservation> steps;
};
FailureResult read_failure_records(std::string_view expected_vin,const Exchange&,const Current&);

/* Two documentary read candidates only. Their semantics and write IDs are unknown. */
inline bool allowed_flexfuel_candidate(Bytes q) noexcept {
    return q.size()==3&&q[0]==0x22&&
        ((q[1]==0x20&&q[2]==0xa3)||(q[1]==0x4d&&q[2]==0x04));
}
struct FlexFuelObservation {
    Data request,response;
    std::string status;
    int transport_result{};
};
struct FlexFuelResult {
    bool completed{};
    std::string stop_reason;
    Result before,after;
    std::vector<FlexFuelObservation> observations;
};
FlexFuelResult read_flexfuel_candidates(std::string_view expected_vin,const Exchange&,const Current&);
int cli(int argc,char** argv);
}
