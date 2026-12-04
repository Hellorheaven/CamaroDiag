#ifndef CAMARODIAG_J1979_CONTEXT_HPP
#define CAMARODIAG_J1979_CONTEXT_HPP
#include <array>
#include <cstdint>
#include <cstdio>
#include <optional>
#include <span>
#include <string>
#include <string_view>
#include <vector>

namespace cd::j1979 {
using Bytes = std::span<const std::uint8_t>;

/* Non-owning views into a single selected ECU's immutable observations.
 * The caller must not combine sessions, controllers or anonymous responders. */
struct Observation {
    Bytes request;
    Bytes response;
    bool accepted{};
    bool admission{true};
};

enum class RangeState { unverified, default_unsupported, ecu_configuration };
struct Range {
    RangeState state{RangeState::unverified};
    std::array<std::uint8_t, 4> data{};
};
enum class LayoutState { unverified, not_advertised, verified };
struct Layout {
    LayoutState state{LayoutState::unverified};
    std::optional<std::uint8_t> value;
};

struct ScalingContext {
    Range pid4f;
    Range pid50;
};
struct Signal {
    std::string name;
    std::string unit;
    unsigned raw{};
    std::optional<double> number;
    std::string_view scale_source;
};
struct ScalingRecord {
    unsigned configuration_pid{};
    std::vector<Signal> signals;
};
struct TrimSignal {
    unsigned bank{};
    unsigned raw{};
    std::string name;
    std::optional<double> number;
};
struct TrimRecord {
    std::optional<unsigned> frame;
    std::optional<bool> upper_bank_verified;
    std::vector<TrimSignal> signals;
};
struct Monitor {
    std::string_view name;
    std::optional<bool> supported;
    std::optional<bool> enabled;
    std::optional<bool> complete;
    bool enabled_bit{};
    bool incomplete_bit{};
    bool consistent{};
};
struct DriveCycle {
    std::array<std::uint8_t, 4> raw{};
    bool support_verified{};
    bool compression_ignition{};
    bool consistent{};
    std::vector<Monitor> monitors;
};
struct Context {
    ScalingContext scaling;
    Layout layout;
    std::optional<std::array<std::uint8_t, 4>> baseline;
    std::optional<DriveCycle> cycle;
};

std::optional<unsigned> dependency(unsigned pid);
bool trim_pid(unsigned pid);
// A partial inventory is sufficient for a selected recording only after
// every requested PID is advertised and its configuration page is known.
// The predicate must describe this ECU alone, never the union of responders.
template<class Advertised>
bool selected_inventory_ready(Bytes pids,bool raw_only,unsigned last_base,Advertised advertised){
    if(pids.empty()||last_base>224||last_base%32)return false;
    for(unsigned pid:pids){
        if(!advertised(pid))return false;
        if(!raw_only){
            if(const auto dep=dependency(pid))
                if(last_base<(*dep/32u)*32u)return false;
        }
    }
    return true;
}
std::optional<Bytes> payload(const Observation& observation);
Context derive_context(std::span<const Observation> observations);
std::optional<ScalingRecord> scale(const Observation& observation, const ScalingContext& context);
std::optional<TrimRecord> trims(const Observation& observation, const Layout& layout);
// Mode 01 PID 01 baseline readiness, independent of PID 41 drive-cycle state.
// Only advertised monitors are emitted; a reserved encoding is invalid.
struct ReadinessMonitor {
    std::string_view name;
    bool complete{};
};
struct Readiness {
    std::array<std::uint8_t,4> raw{};
    bool mil_on{};
    unsigned confirmed_dtc_count{};
    bool compression_ignition{};
    std::vector<ReadinessMonitor> monitors;
};
std::optional<Readiness> readiness(Bytes data);
// Archive-only compatibility: retain reserved bits in raw historical evidence;
// reserved positions are never exposed as monitors. Do not use for live scans.
std::optional<Readiness> historical_readiness(Bytes data);
std::optional<DriveCycle> drive_cycle(Bytes data, std::optional<Bytes> baseline);

/* Native equivalent of Python legacy_project: the input carries the source
 * observed by the ELM headered legacy parser, not a guessed ECU address.
 * Exactly one application record is required per selected read. All spans
 * reference the caller-owned journal and must outlive the projection call. */
struct LegacySourceObservation {
    Bytes request;
    Bytes response;
    unsigned selected_response_source{};
    unsigned record_count{};
    bool accepted{};
    bool admission{true};
};
struct LegacyProjection {
    Context context;
    std::vector<TrimRecord> fuel_trims;
    // Non-owning byte views; the original legacy journal must outlive usage.
    std::vector<Observation> selected_observations;
};
LegacyProjection project_legacy_source(std::span<const LegacySourceObservation> records,
                                       unsigned selected_source);

// Python scaling_context._collect retains attempted pages/configs even if
// their response is missing, ambiguous or from the wrong source. Separate
// this historical contract from the existing live operating-context gate.
struct LegacyScalingProjection {
    ScalingContext context;
    struct Record {std::vector<std::uint8_t> request;ScalingRecord value;};
    std::vector<Record> records;
};
LegacyScalingProjection project_legacy_scaling(std::span<const LegacySourceObservation>,unsigned source);

/* Write a JSON object (without leading separator). It supplements raw data,
 * never replaces it and never asserts physical ECU provenance. */
bool write_json_number(std::FILE* stream, double value);
bool write_context_json(std::FILE* stream, std::span<const Observation> observations, bool identity_rechecked);
// In-memory adapter of the same serializer for Linux CLI, GUI, and exports.
std::string context_json(std::span<const Observation> observations, bool identity_rechecked);
}
#endif
