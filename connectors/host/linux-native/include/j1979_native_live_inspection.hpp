#pragma once
#include "j1979_can_network.hpp"
#include "native_json.hpp"
#include <span>
namespace cd::network::history {
struct LiveInspection {
    Pair pair{};
    std::string vin,transport,stop_reason,canonical;
    unsigned cycles{},raw_samples{},missing_samples{};
    bool completed{},initial_identity{},final_identity{};
};
LiveInspection inspect_native_live(const json::Value&,Pair,std::string_view expected_vin);
std::string native_live_report(const LiveInspection&);
struct NativeLiveProjection {
    json::Value report;
    bool complete{};
};
// Independently replay an immutable raw native report first; only then
// project engineering values scoped to its final identity and configuration.
NativeLiveProjection project_native_live(const json::Value&,Pair,std::string_view expected_vin);
std::string native_live_csv(const NativeLiveProjection&);
// Complete CL/1 terminal and independently selected CAN pair/VIN required.
// A negative terminal is allowed, but never represented as complete.
// CL/1 contains no separate context-admission reads; sample data is never
// promoted to a configuration merely because a matching PID was selected.
NativeLiveProjection project_cl1_live(std::span<const std::uint8_t> capture,
    Pair pair,std::string_view expected_vin);
// Portable full terminal CL/1 receipt; negative terminal is still valid evidence.
// Host authentication declarations in saved live reports are never replayed credentials.
json::Value portable_cl1_complete(std::span<const std::uint8_t>,std::string_view independent_vin,
    std::string_view capture_digest,bool retain_failure=false);
json::Value verify_portable_cl1_complete(std::span<const std::uint8_t>,std::string_view independent_vin,
    std::string_view capture_digest,const json::Value& saved,std::string_view report_digest,bool retain_failure=false);
// Portable interrupted CL/1 receipt: same observation schema as Kotlin and C#.
json::Value portable_cl1_prefix(std::span<const std::uint8_t>,std::string_view independent_vin,
    std::string_view capture_digest);
json::Value verify_portable_cl1_prefix(std::span<const std::uint8_t>,std::string_view independent_vin,
    std::string_view capture_digest,const json::Value& saved,std::string_view report_digest);
// Historical raw CSV contract: only accepted sample events, exact CRLF
// records and no derived values. A negative terminal is retained as such.
struct Cl1RawCsv {
    std::string content;
    std::size_t samples{};
    bool source_completed{};
};
Cl1RawCsv export_cl1_raw_csv(std::span<const std::uint8_t>,std::string_view independent_vin);
// Portable scalar subset shared by Android and Windows. The richer native
// projection is intentionally a different schema.
NativeLiveProjection project_cl1_scalar(std::span<const std::uint8_t>,Pair,std::string_view vin,std::string_view digest);
// Common scalar comparison contract for Android, Windows and Linux.
json::Value compare_cl1_scalar(std::span<const std::span<const std::uint8_t>> originals,Pair pair,
    std::string_view vin,bool extended);
json::Value verify_cl1_scalar_comparison(std::span<const std::span<const std::uint8_t>> originals,Pair pair,
    std::string_view vin,bool extended,std::span<const std::uint8_t> candidate);
std::string cl1_scalar_csv(const NativeLiveProjection&);
bool verify_cl1_scalar(const NativeLiveProjection&,const json::Value& saved);
// Portable CSV: exact row order, evidence fields and quoting, finite numeric tolerance only.
bool verify_cl1_scalar_csv(const NativeLiveProjection&,std::string_view saved);
NativeLiveProjection bind_native_live_projection(NativeLiveProjection,std::string_view source_digest);
json::Value verify_native_live_projection(const json::Value& source,const json::Value& saved,
    Pair,std::string_view vin,std::string_view source_digest,std::string_view projection_digest);
// Only independently replayed native physical recordings may enter this comparison.
// Scope and scaling are kept separate; absent values are not zero.
json::Value compare_native_live(std::span<const NativeLiveProjection>,std::span<const std::string> digests);
}
