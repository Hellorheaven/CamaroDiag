#pragma once
#include "j1979_elm.hpp"
#include <set>
namespace cd::legacy {
struct ScanStep {
    Data request;
    std::string raw,status,detail;
    std::vector<Frame> observations;
    std::vector<Data> selected;
    std::uint64_t duration_ms{};
};
struct Inventory {
    unsigned mode{},sensor{},pages{};
    std::set<unsigned> advertised;
    bool complete{};
};
enum class ScanOutcome : std::uint8_t {received=1,transport=2,cancelled=3,budget=4};
struct ScanExchange {
    std::string command,raw;
    ScanOutcome outcome{ScanOutcome::received};
    unsigned started_ms{},ended_ms{};
    bool attempted{};
    bool operator==(const ScanExchange&) const=default;
};
constexpr std::size_t scan_max_exchanges=4098,scan_max_raw=8*1024*1024;
struct Scan {
    Protocol protocol{};
    unsigned source{};
    std::string expected_vin,initial_vin,final_vin,initial_probe,final_probe,error,anonymous_vin_candidate;
    unsigned budget_ms{};
    std::vector<ScanExchange> trace;
    std::vector<ScanStep> steps;
    std::vector<Inventory> inventories;
    std::set<unsigned> other_sources;
    bool completed{},identity_rechecked{},budget_expired{};
};
// Headered read-only scan for one explicitly selected ECU response address.
// expected_vin may be empty (Python legacy source-only compatibility): a
// stable observed VIN is then recorded without asserting a declared VIN match.
// LSR/1 capture/replay still requires an explicit 17-character expected VIN.
Scan scan_selected(Elm&,unsigned source,std::string_view expected_vin,unsigned budget_ms,Clock,Current,const std::function<void(const ScanExchange&)>& sink={});
// Headerless read-only scan. A VIN candidate is never bound to a responder.
Scan scan_anonymous(Elm&,unsigned budget_ms,Clock,Current);
Scan replay_scan(Protocol,unsigned source,std::string_view expected_vin,unsigned budget_ms,std::span<const ScanExchange>);
PrefixProgress replay_scan_prefix(Protocol,unsigned source,std::string_view expected_vin,unsigned budget_ms,std::span<const ScanExchange>);
// Read-only derived status for one selected ECU; anonymous results are unknown.
struct ControlAvailability {
    std::string_view dpf="UNVERIFIED",inducement="UNVERIFIED";
};
ControlAvailability control_availability(const Scan&);
std::string scan_report(const Scan&);
}
