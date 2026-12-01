#pragma once
#include "native_json.hpp"
#include <cstdint>
#include <filesystem>
#include <functional>
#include <span>
#include <string>

namespace cd::doip_archive {
constexpr std::uint32_t max_region_bytes=16u*1024u*1024u;
constexpr std::size_t max_profile_bytes=16384;
struct Scope {
    std::string vin;
    std::uint16_t gateway{},tester{},ecu{},identity_did{};
    std::string identity_hex;
    std::uint32_t start{},length{},block_size{};
    std::string region;
    bool operator==(const Scope&)const=default;
    void validate()const;
};
Scope parse_profile(const json::Value&);
Scope load_scope(const std::filesystem::path&);
Scope parse_manifest_scope(const json::Value&);
json::Value scope_json(const Scope&);
void validate_timestamp(std::string_view);
// Offline only: matching archives never certify physical reads or authorize
// writes. No ZIP extraction or network transport is exposed by this API.
json::Value verify_archive(const std::filesystem::path& archive,const std::filesystem::path& profile);
// Stage, independently verify and exclusively publish an equal double read.
// No restore or ECU authorization is implied by an archive.
json::Value save_capture(const std::filesystem::path& destination,const std::filesystem::path& profile,
    const Scope&,std::span<const std::uint8_t> first,std::span<const std::uint8_t> second,
    const std::function<bool()>& current={});
}
