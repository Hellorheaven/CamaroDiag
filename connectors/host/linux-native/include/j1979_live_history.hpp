#pragma once
#include "j1979_can_network.hpp"
#include "j1979_legacy.hpp"
#include "native_json.hpp"
namespace cd::network::history {
struct HistoricalLiveRow {
    std::string phase,status,detail;
    std::vector<std::uint8_t> request,response;
    unsigned start{},end{},duration{},cycle{},pid{};
    bool sample{};
    const json::Value* original{}; // borrowed only during inspection
};
struct HistoricalLive {
    std::string vin,stop;
    Pair pair{};
    std::optional<legacy::Protocol> protocol;
    unsigned source{},cycles{},completed_cycles{},interval{},budget{},duration{};
    bool legacy_driver{},raw_only{},completed{},final_identity{},adapter_replayed{};
    std::vector<unsigned> pids;
    json::Value channel,proof;
};
// Verifies chronology, admission and all reported statistics, then calls the
// independent physical transcript verifier for source-specific formats.
HistoricalLive inspect_historical_live(const json::Value&,std::optional<std::string> expected={});
void verify_live_transport(const json::Value& root,HistoricalLive&,std::span<const HistoricalLiveRow> rows);
json::Value compare_historical_live(std::span<const HistoricalLive>,std::span<const std::string> digests);
std::string historical_live_report(const HistoricalLive&,std::string_view digest={});
// Original long-form CSV for archived host JSON; replays the input before
// using reconstructed engineering values or emitting a retained raw sample.
std::string historical_live_csv(const json::Value&,std::optional<std::string> expected={});
// Reconstruct the historical application report from an independently
// replayed native SocketCAN journal. Never promote unconfirmed engineering
// values, an unsealed prefix, or a negative terminal to completed evidence.
json::Value historical_socket_live(std::span<const std::uint8_t> capture,Pair,std::string_view expected_vin);
// Original LLR/1 capture (or sealed LJ/1 journal), with independently
// selected legacy protocol, source and VIN. WAIT records remain in source.
json::Value historical_legacy_live(std::span<const std::uint8_t> capture,legacy::Protocol,unsigned source,std::string_view expected_vin);
// A local startup failure before the first application request has no
// sealed capture or measured value. Retain the approved plan, not a proof.
json::Value historical_live_startup_failure(const HistoricalLive& approved,std::string_view transport_label);
}
