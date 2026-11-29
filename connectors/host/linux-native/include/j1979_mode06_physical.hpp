#pragma once
#include "j1979_monitor_scaling.h"
#include <cstddef>
#include <cstdint>
#include <functional>
#include <span>
#include <string>
#include <string_view>
#include <vector>

namespace cd::j1979::mode06 {
// One physical ECU and a single explicitly chosen, advertised monitor MID.
// Application bytes only: never infer vehicle identity or monitor PASS/FAIL.
// A 4095-byte ECU response can expand to more than 64 KiB of decoded JSON.
inline constexpr std::size_t max_selected_report=256u*1024u;
struct Page {
    std::uint8_t base_mid{};
    std::string request_hex,response_hex;
    std::vector<std::uint8_t> mids;
    bool next{};
};
struct Capture {
    std::vector<Page> pages;
    std::vector<std::uint8_t> supported;
    std::uint8_t selected_mid{};
    std::string request_hex,response_hex;
    std::vector<j1979_monitor_record> tests;
};
using Exchange=std::function<int(std::span<const std::uint8_t>,
    std::vector<std::uint8_t>&,unsigned)>;
bool decode_page(std::span<const std::uint8_t>,std::span<const std::uint8_t>,Page&);
Capture discover_and_read(Exchange,std::function<bool()> current,
    std::function<std::uint64_t()> clock,unsigned budget_ms,std::uint8_t mid);
Capture discover_physical(Exchange,std::function<bool()> current,
    std::function<std::uint64_t()> clock,unsigned budget_ms);
std::string socket_inventory_report(const Capture&,std::uint32_t tx,std::uint32_t rx,unsigned baud,std::string_view interface);
std::string elm_inventory_report(const Capture&,std::uint32_t tx,std::uint32_t rx,unsigned profile);
std::string socket_report(const Capture&,std::uint32_t tx,std::uint32_t rx,
    unsigned baud,std::string_view interface);
std::string elm_report(const Capture&,std::uint32_t tx,std::uint32_t rx,unsigned profile);
}
