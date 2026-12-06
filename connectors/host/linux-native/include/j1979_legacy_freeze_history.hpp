#pragma once
#include "j1979_historical_freeze.hpp"
namespace cd::legacy::history {
struct HistoricalFreezeInspection {
    Protocol protocol{};
    unsigned source{};
    bool driver{},protocol_verified{},execution_completed{},all_frames_stable{},link_checksum_verified{};
    std::string transport;
    cd::network::history::HistoricalFreeze result;
};
// Functional legacy report reconstruction from a complete LFR/1 recipe.
// The caller supplies real session metadata, not reconstructed timestamps.
json::Value historical_legacy_freeze(Bytes,Protocol,unsigned source,std::string_view vin,
    unsigned baud,const cd::network::history::FreezeHostMetadata&);
json::Value historical_legacy_freeze_startup_failure(const FreezePlan&,Protocol,unsigned source,
    unsigned baud,const cd::network::history::FreezeHostMetadata&,bool cancelled);
HistoricalFreezeInspection inspect_historical_freeze(const json::Value&,std::optional<std::string> expected={});
std::string historical_freeze_report(const HistoricalFreezeInspection&,std::string_view digest={});
}
