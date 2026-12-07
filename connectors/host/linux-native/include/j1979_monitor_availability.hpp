#pragma once
#include <cstdint>
#include <optional>
#include <span>
#include <string>
#include <vector>

namespace cd::j1979 {
// Historical Annex D identity; nullopt for unknown or newer definitions.
std::optional<std::string> test_key(unsigned mid,unsigned tid,unsigned uasid);
const char* test_namespace(unsigned tid)noexcept;
// GM rev4 documentation candidate; footnote 0 means no numbered note.
struct GmMonitorCandidate{std::string key;unsigned footnote;};
std::optional<GmMonitorCandidate> gm_monitor_candidate(unsigned mid,unsigned tid,unsigned uasid);
// Documentary guidance; no automatic correction or applicability claim.
struct GmMonitorNote{std::string scope,effect;};
std::optional<GmMonitorNote> gm_monitor_note(unsigned number);
// Pair-only warning: no UASID definition or applicability claim.
struct GmPairWarning{unsigned footnote;std::string issue;};
std::optional<GmPairWarning> gm_pair_warning(unsigned mid,unsigned tid);
std::optional<std::string> monitor_key(unsigned mid);
inline constexpr auto monitor_2011_definition="SAE-J1979DA:2011-ANNEX-D";
std::optional<std::string> monitor_key_2011(unsigned mid);
std::optional<std::string> test_key_2011(unsigned mid,unsigned tid,unsigned uasid);
// Documentary C2 match, independent of raw data and numeric relation.
const char* test_identity_2011(unsigned mid,unsigned tid,unsigned uasid);
/** Read-only classic CAN Mode 06 MID inventory for one independently selected ECU.
 * Missing advertising bytes never certify that another ECU lacks a monitor.
 */
struct MonitorAvailability {
    std::uint8_t base_mid{};
    std::vector<std::uint8_t> monitor_ids;
    bool next_page_advertised{};
};
std::optional<MonitorAvailability> decode_mode06_availability(
    std::span<const std::uint8_t> request,std::span<const std::uint8_t> response);
}
