#pragma once
#include "native_json.hpp"
#include "cf1.h"
#include <cstdint>
#include <optional>
#include <span>
namespace cd::cfhistory {
struct Inspection {
    json::Value proof;
    bool verified{},completed{};
};
json::Value decode(std::span<const std::uint8_t>);
struct LiveMetadata {
    bool transport_completed{},device_credential_authenticated{},client_proof_sent{},cancelled{};
    std::uint64_t elapsed_ms{};
    std::string capture_digest,capture_name,error;
};
// Rebuild the old live report from original bytes and independent approved
// scope. Host claims are not evidence authentication; a transport failure
// never becomes a successful acquisition, even with a valid terminal.
json::Value live_report(std::span<const std::uint8_t>,const cf1_plan&,const LiveMetadata&);

// Historical Python prefix contract: only CRC-complete observations enter
// replay; any missing observation is an internal stop, never evidence.
json::Value decode_prefix(std::span<const std::uint8_t>,std::string_view independent_vin,
    std::string_view capture_digest={});
json::Value verify_prefix(std::span<const std::uint8_t>,const json::Value&,std::string_view independent_vin,
    std::string_view capture_digest,std::string_view report_digest);
Inspection verify(std::span<const std::uint8_t>,const json::Value&,std::string_view capture_digest,
    std::string_view report_digest,std::optional<std::string> independent_vin={});
}
