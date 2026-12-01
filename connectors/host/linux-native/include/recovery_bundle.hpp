#pragma once
#include "recovery_journal.hpp"
#include <filesystem>
#include <functional>
#include <stdexcept>
#include <optional>

namespace cd::recovery {
using Current=std::function<bool()>;
inline void require_current(const Current& current){
    if(current&&!current())throw std::runtime_error("CANCELLED");
}
struct Options {
    std::string platform;
    std::optional<AndroidIdentity> android;
    std::optional<std::string> expected_vin,expected_snapshot;
    std::optional<std::uint32_t> expected_osid;
    std::optional<std::filesystem::path> original_bin;
    Current current;
};
// A successful result binds only local bytes, not hardware or authorization.
json::Value inspect_bundle(const std::filesystem::path& journal,Options);
// Optional detail output is populated only on a verified history.
struct HistoryDetail {json::Value bundle;std::size_t journal_bytes{};};
json::Value inspect_history(std::span<const std::filesystem::path>,Options,std::vector<HistoryDetail>* details=nullptr);
json::Value verify_history_report(const std::filesystem::path&,std::span<const std::filesystem::path>,Options);
json::Value verify_recovery_report(const std::filesystem::path&,const std::filesystem::path&,
    std::optional<std::filesystem::path> original_bin={},std::optional<std::string> expected_vin={},Current current={});
void validate_output(const std::filesystem::path& output,
    std::span<const std::filesystem::path> journals,
    std::span<const std::filesystem::path> additional={});
}
