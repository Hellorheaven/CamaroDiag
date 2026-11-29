#pragma once
#include <cstdint>
#include <string>
#include <string_view>
#include <vector>

namespace cd::j1979::mode09 {
struct Page {
    std::uint8_t base{};
    std::vector<std::uint8_t> types;
    bool next{};
    std::string request_hex;
    std::string response_hex;
};
// Exact application payloads, not CAN PCI or an untrusted vehicle profile.
// A false result leaves out empty. No transport or adapter is accessed.
bool decode(std::string_view request, std::string_view reply, Page& out) noexcept;
std::string report(const Page& page);
int inspect_offline(int argc, char** argv) noexcept;
}
