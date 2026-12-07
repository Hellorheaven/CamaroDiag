#pragma once
#include <array>
#include <signal.h>
#include <cstdint>
#include <functional>
#include <optional>
#include <span>
#include <string>
#include <string_view>
#include <vector>
namespace cd::network {
constexpr unsigned max_frames=512,max_targets=32;
struct Frame{
    std::uint32_t id{};
    bool extended{},rtr{},error{};
    std::vector<std::uint8_t> data;
    bool operator==(const Frame&)const=default;
};
struct Pair{
    std::uint32_t tx{},rx{};
    bool operator==(const Pair&)const=default;
};
enum class State:std::uint8_t {positive,negative,pending,invalid,conflicting};
struct Classification{
    Pair pair;
    State state{State::invalid};
    std::array<std::uint8_t,4> bitmap{};
    std::uint8_t nrc{};
    bool operator==(const Classification&)const=default;
};
struct Responder{
    Classification classification;
    std::vector<Frame> frames;
    bool operator==(const Responder&)const=default;
};
struct Discovery{
    bool extended{},sent{},completed{};
    unsigned duration_ms{},ignored{};
    std::string stop;
    std::vector<Frame> frames;
    std::vector<Responder> responders;
    std::vector<std::uint32_t> eligible;
    bool operator==(const Discovery&)const=default;
};
Frame functional_request(bool extended);
std::optional<Pair> response_pair(std::uint32_t,bool extended);
std::optional<Classification> classify(const Frame&,bool extended);
Discovery replay_discovery(bool extended,bool sent,std::span<const Frame>,std::string_view stop,unsigned duration);
// Reconstruct from raw frames; reject any inconsistent caller metadata.
Discovery checked_discovery(const Discovery&);
bool valid_targets(const Discovery&,std::span<const std::uint32_t>);
Discovery discover_socket(const char* interface,bool extended,unsigned window_ms,std::function<bool()> current);
// Declared acquisition context, separate from raw CAN evidence. Empty
// UTC labels mean the wall clock was unavailable. Never infer a physical
// identity or a monotonic duration from these descriptive fields.
struct CaptureMetadata {
    std::string interface,started_at_utc,finished_at_utc;
    unsigned window_ms{},budget_ms{};
    bool operator==(const CaptureMetadata&)const=default;
};
bool valid_capture_metadata(const CaptureMetadata&);
std::string capture_metadata_json(const CaptureMetadata&);
std::string report(const Discovery&,const CaptureMetadata* metadata=nullptr);
struct EcuReport{
    Pair pair;
    std::string status{"NOT_TESTED"},error,json;
};
// One first-row outcome contract shared by acquisition, serialization and
// independent inspection. Later unattempted rows inherit the terminal reason
// separately. Embedded report content is validated by the native replay.
inline bool valid_ecu_outcome(std::string_view status,std::string_view error,bool has_report)noexcept{
    if(status=="PASSED")return error.empty()&&has_report;
    if(status=="FAILED")return error=="PHYSICAL_SCAN_FAILED"&&!has_report;
    if(status!="NOT_TESTED"||error.empty()||error=="PHYSICAL_SCAN_FAILED")return false;
    if(has_report)return true;
    return error=="CANCELLED"||error=="BUDGET_EXHAUSTED"||error=="CLOCK_INVALID"||
        error=="TRANSPORT_UNAVAILABLE"||error=="CAMPAIGN_FAILED";
}
struct Scan{
    Discovery discovery;
    std::string vin,stop;
    std::vector<std::uint32_t> selected;
    std::vector<EcuReport> ecus;
    unsigned duration_ms{};
    bool completed{};
    // Absent for historical reports whose declared budget was not retained.
    std::optional<unsigned> budget_ms;
    bool budget_includes_discovery{};
};
using PhysicalScan=std::function<EcuReport(Pair,unsigned)>;
// An empty VIN selects raw, read-only VIN discovery on each selected ECU.
// It does not authorize identity-verified engineering projections.
// An optional start on the same monotonic clock includes earlier
// functional discovery and durable preparation in the campaign budget.
// With no start, the budget covers only this selected physical phase.
Scan scan_selected(const Discovery&,std::span<const std::uint32_t>,std::string_view vin,unsigned budget_ms,
    std::function<std::uint64_t()> clock,std::function<bool()> current,PhysicalScan,
    std::optional<std::uint64_t> campaign_start=std::nullopt);
EcuReport scan_socket(Pair,unsigned,const char* interface,const char* vin,const volatile sig_atomic_t* cancel);
std::string report(const Scan&,const CaptureMetadata* metadata=nullptr);
// Human-readable summaries of the same classified evidence used in JSON.
// No transport access or reclassification is performed here.
std::string summary(const Discovery&);
std::string summary(const Scan&);
}
