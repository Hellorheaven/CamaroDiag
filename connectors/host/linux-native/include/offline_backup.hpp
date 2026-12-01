#pragma once
#include "native_json.hpp"
#include <cstdint>
#include <filesystem>
#include <optional>
#include <span>
#include <string>

namespace cd::offline_backup {
constexpr std::size_t max_manifest_bytes=64u*1024u;
struct Manifest {
    std::uint64_t schema{1};
    std::string target;
    std::uint64_t declared_capacity{},region_offset{},region_length{};
    std::string image_sha256;
    std::optional<bool> secondary_read_matched;
    bool complete_coverage{};
    std::string source{"offline-file"};
    bool physical_origin_verified{},restoration_verified{};
    bool operator==(const Manifest&)const=default;
    void validate()const;
};
Manifest backup_manifest(std::string target,std::uint64_t capacity,std::uint64_t offset,
    std::span<const std::uint8_t> image,std::optional<std::span<const std::uint8_t>> secondary={},
    std::string source="offline-file");
json::Value manifest_json(const Manifest&);
Manifest parse_manifest(const json::Value&);
Manifest verify_bundle(const std::filesystem::path& prefix);
// Durable exclusive publication. A failed operation retains any original
// evidence already created; a partial .bin is not a verified bundle.
void write_bundle(const std::filesystem::path& prefix,std::span<const std::uint8_t>,const Manifest&);
}
