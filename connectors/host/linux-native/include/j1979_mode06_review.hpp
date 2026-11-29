#pragma once
#include <cstdint>
#include <cstddef>
#include <string>
#include <string_view>
namespace cd::j1979::mode06 {
struct Review {
    std::string source_sha256;
    std::uint8_t selected_mid{};
    unsigned availability_pages{},record_count{};
    std::uint32_t ecu_tx_can_id{},ecu_rx_can_id{};
};
// Independently replay either physical J2534 or SocketCAN Mode 06 JSON.
// Never assert monitor completion, source authenticity or hardware qualification.
bool replay_physical_report(std::string_view,Review&) noexcept;
std::string review_report(const Review&);
int verify_physical_cli(int argc,char** argv) noexcept;
bool replay_inventory_report(std::string_view input,std::string& proof) noexcept;
int verify_inventory_cli(int argc,char** argv) noexcept;
bool replay_campaign_report(std::string_view input,std::string& proof) noexcept;
// Reconstruct a selected-monitor report from an independently replayed campaign.
// Throws on incomplete/altered campaign or a MID absent from its inventory.
std::string extract_campaign_mid(std::string_view input,std::uint8_t mid);
int verify_campaign_cli(int argc,char** argv) noexcept;
int extract_campaign_cli(int argc,char** argv) noexcept;
}
