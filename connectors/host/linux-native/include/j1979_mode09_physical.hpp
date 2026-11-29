#pragma once
#include "j1979_mode09_availability.hpp"
#include <cstdint>
#include <functional>
#include <span>
#include <string>
#include <string_view>
#include <vector>
namespace cd::j1979::mode09 {
// Strict SAE J1979 ISO 15765-4 physical CAN address correlation.
bool physical_pair(std::uint32_t tx,std::uint32_t rx) noexcept;
struct Capture{std::vector<Page> pages;std::vector<std::uint8_t> supported;};
using Exchange=std::function<int(std::span<const std::uint8_t>,
    std::vector<std::uint8_t>&,unsigned)>;
Capture discover_physical(Exchange,std::function<bool()>,
    std::function<std::uint64_t()>,unsigned budget_ms);
std::string socket_report(const Capture&,std::uint32_t tx,std::uint32_t rx,
    unsigned declared_baud,std::string_view interface);
int socket_discovery_cli(int argc,char** argv) noexcept;
}
