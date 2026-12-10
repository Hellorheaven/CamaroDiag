#pragma once
#include "j1979_mode09_availability.hpp"
#include "j1979_mode09_data.hpp"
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
std::string elm_report(const Capture&,std::uint32_t tx,std::uint32_t rx,unsigned profile);
// Same ECU, same transport and a single cumulative clock budget.
inline constexpr bool implemented_data_type(unsigned type) noexcept {
    return type==2||type==4||type==6||type==8||type==10||type==11||type==13||type==15;
}
// Single-record readers can support additional types without changing v1 campaign membership.
inline constexpr bool implemented_campaign_type(unsigned type) noexcept {
    return implemented_data_type(type)||type==0x10||type==0x11||type==0x12;
}
inline constexpr bool implemented_read_type(unsigned type) noexcept {
    return implemented_campaign_type(type)||type==0x14;
}
struct DataCampaign {
    Capture availability;
    std::vector<DataRecord> observations;
};
DataCampaign discover_and_read_all_data(Exchange,std::function<bool()>,
    std::function<std::uint64_t()>,unsigned budget_ms);
std::string socket_data_campaign_report(const DataCampaign&,std::uint32_t,std::uint32_t,unsigned,std::string_view);
std::string elm_data_campaign_report(const DataCampaign&,std::uint32_t,std::uint32_t,unsigned);
struct DataCapture {
    Capture availability;
    DataRecord data;
};
DataCapture discover_and_read_data(Exchange,
    std::function<bool()> current,
    std::function<std::uint64_t()> clock,
    unsigned budget_ms, std::uint8_t info_type);
std::string socket_data_report(const DataCapture&,
    std::uint32_t tx, std::uint32_t rx,
    unsigned declared_baud, std::string_view interface);
std::string elm_data_report(const DataCapture&,std::uint32_t tx,std::uint32_t rx,unsigned profile);
int socket_discovery_cli(int argc,char** argv) noexcept;
}
