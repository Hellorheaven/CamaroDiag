#pragma once
#include <array>
#include <cstdint>
#include <functional>
#include <optional>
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

/* Documentary VAT candidates; their semantics and write IDs are unknown. */
inline bool allowed_flexfuel_candidate(Bytes q) noexcept {
    return q.size()==3&&q[0]==0x22&&
        ((q[1]==0x20&&q[2]==0xa3)||(q[1]==0x4d&&q[2]==0x04));
}
/* OEM local boot software part, separate from normal identity/OS and
 * the legacy memory route. Accepted only in the explicit FlexFuel pass. */
inline constexpr std::uint32_t reference_boot_part=12632286u;
inline bool allowed_e39_boot_part_read(Bytes q) noexcept {
    return q.size()==2&&q[0]==0x1a&&q[1]==0xc0;
}
inline std::optional<std::uint32_t> decode_boot_part(Bytes r) noexcept {
    if(r.size()!=6||r[0]!=0x5a||r[1]!=0xc0)return std::nullopt;
    std::uint32_t value=0;
    for(unsigned i=2;i<6;++i)value=(value<<8)|r[i];
    if(value==0||value==0xffffffffu)return std::nullopt;
    return value;
}
struct BootPartObservation {
    std::string status;
    std::optional<std::uint32_t> part_number;
    std::uint8_t negative_code{};
    int transport_result{};
    bool operator==(const BootPartObservation&) const = default;
};
/* Legacy GM 23/63 reference windows only; not generic UDS ALFI. */
struct CalibrationWindow { int editor_number; std::uint32_t address; std::uint8_t width; };
inline constexpr std::array<CalibrationWindow,7> calibration_windows={{
    {201,0x48328,1},{20220,0x48329,1},{330,0x29B3E,1},
    {3145,0x4831E,2},{3146,0x4831C,2},{3147,0x48310,4},{3148,0x48314,4}
}};
inline std::array<std::uint8_t,7> calibration_request(const CalibrationWindow& w) noexcept {
    return {0x23,std::uint8_t(w.address>>24),std::uint8_t(w.address>>16),
        std::uint8_t(w.address>>8),std::uint8_t(w.address),0,w.width};
}
inline bool allowed_e39_calibration_read(Bytes q) noexcept {
    if(q.size()!=7)return false;
    for(const auto& w:calibration_windows){
        const auto candidate=calibration_request(w);
        bool match=true;
        for(std::size_t i=0;i<7;++i)if(q[i]!=candidate[i]){match=false;break;}
        if(match)return true;
    }
    return false;
}
inline bool matches_e39_memory_reply(Bytes q,Bytes r) noexcept {
    if(!allowed_e39_calibration_read(q)||r.size()!=5u+q[6]||r[0]!=0x63)return false;
    for(std::size_t i=1;i<5;++i)if(q[i]!=r[i])return false;
    return true;
}
struct CalibrationObservation {
    CalibrationWindow field{};
    std::string status;
    std::uint32_t unsigned_raw{};
    std::uint8_t negative_code{};
    int transport_result{};
};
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
    bool memory_transport_available{};
    std::vector<CalibrationObservation> memory_observations;
    bool boot_part_transport_available{};
    std::optional<BootPartObservation> boot_part_before,boot_part_after;
    bool boot_part_changed() const {
        const auto terminal=[](const auto& row){return row&&(row->status=="POSITIVE"||row->status=="NEGATIVE");};
        return terminal(boot_part_before)&&terminal(boot_part_after)&&boot_part_before!=boot_part_after;
    }
    bool boot_part_stable() const {
        return completed&&boot_part_before&&boot_part_after&&boot_part_before->status=="POSITIVE"&&
            boot_part_before==boot_part_after;
    }
};
FlexFuelResult read_flexfuel_candidates(std::string_view expected_vin,const Exchange&,const Current&,bool include_memory=false,bool include_boot_part=false);
int cli(int argc,char** argv);
}
