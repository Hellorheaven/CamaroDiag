#pragma once
#include "recovery_journal.hpp"
#include <filesystem>
#include <optional>

namespace cd::recovery {
struct Options {
    std::string platform;
    std::optional<AndroidIdentity> android;
    std::optional<std::string> expected_vin,expected_snapshot;
    std::optional<std::uint32_t> expected_osid;
    std::optional<std::filesystem::path> original_bin;
};
// A successful result binds only local bytes, not hardware or authorization.
json::Value inspect_bundle(const std::filesystem::path& journal,Options);
void validate_output(const std::filesystem::path& output,
    std::span<const std::filesystem::path> journals,
    std::span<const std::filesystem::path> additional={});
}
