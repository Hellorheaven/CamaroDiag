#pragma once
#include "j1979_historical_freeze.hpp"
#include "j1979_can_network.hpp"
namespace cd::network::history {
std::optional<unsigned> historical_elm_can_probe(const json::Value&);
std::vector<std::uint8_t> historical_elm_can_payload(std::string_view,Pair);
bool historical_elm_no_data(std::string_view);
struct CanFreezeInspection {
    HistoricalFreeze result;
    Pair pair{};
    std::string transport,transport_problem;
    bool execution_completed{},all_frames_stable{},adapter_transcript_replayed{},independent_vin{};
};
// Export the original functional host schema after independently replaying
// a sealed CF/1 capture. The host metadata is not part of binary evidence.
json::Value historical_socket_freeze(std::span<const std::uint8_t>,Pair,std::string_view vin,const FreezeHostMetadata&);
// Recover only a fully replayable observation sequence lacking its terminal.
// A nonempty transport problem is mandatory; the outer execution stays false.
// Incomplete/torn observation sequences are not converted into functional reports.
json::Value historical_socket_freeze_prefix(std::span<const std::uint8_t>,Pair,std::string_view vin,const FreezeHostMetadata&);
json::Value historical_socket_freeze_report(const HistoricalFreeze&,Pair,const FreezeHostMetadata&);
CanFreezeInspection inspect_historical_can_freeze(const json::Value&,std::optional<std::string> expected={});
std::string historical_can_freeze_report(const CanFreezeInspection&,std::string_view digest={});
}
