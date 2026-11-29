#pragma once
#include <cstddef>
#include <cstdint>
#include <string>
#include <string_view>
#include <vector>
namespace cd::j1979::mode09 {
struct Review {
    std::size_t pages{};
    std::vector<std::uint8_t> supported;
    std::string source_sha256;
};
bool replay_can_report(std::string_view source, Review& review) noexcept;
std::string review_report(const Review& result);
int verify_can_report_cli(int argc, char** argv) noexcept;
}
