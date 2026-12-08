#pragma once
#include "j1979_legacy_freeze_plan.hpp"
#include "native_json.hpp"
namespace cd::network::history {
struct HistoricalFreeze {
    legacy::FreezePlan plan;
    json::Value replayed;
    bool completed{},all_frames_stable{};
};
// Only application-level consistency. Link evidence is validated separately.
HistoricalFreeze replay_historical_freeze(const json::Value&,std::optional<std::string> expected={},bool strict_legacy=false);
void validate_historical_timestamp(const json::Value&);
HistoricalFreeze rebuild_historical_freeze(const json::Value& plan,const json::Value::Array& observations,unsigned duration,bool strict_legacy=false);
std::string encode_historical_json(const json::Value&);
// Metadata supplied by the actual local operator session; binary captures
// do not carry a wall-clock timestamp or adapter label.
struct FreezeHostMetadata {
    std::string label,version,started_at_utc,finished_at_utc,transport_problem;
};
json::Value historical_freeze_plan(const legacy::FreezePlan&);
HistoricalFreeze historical_freeze_startup_failure(const legacy::FreezePlan&,bool cancelled);

}
