#pragma once
#include "native_json.hpp"
#include <cstdint>
#include <optional>
#include <span>
namespace cd::cfhistory {
struct Inspection {
    json::Value proof;
    bool verified{},completed{};
};
json::Value decode(std::span<const std::uint8_t>);
// Historical Python prefix contract: only CRC-complete observations enter
// replay; any missing observation is an internal stop, never evidence.
json::Value decode_prefix(std::span<const std::uint8_t>,std::string_view independent_vin,
    std::string_view capture_digest={});
json::Value verify_prefix(std::span<const std::uint8_t>,const json::Value&,std::string_view independent_vin,
    std::string_view capture_digest,std::string_view report_digest);
Inspection verify(std::span<const std::uint8_t>,const json::Value&,std::string_view capture_digest,
    std::string_view report_digest,std::optional<std::string> independent_vin={});
}
