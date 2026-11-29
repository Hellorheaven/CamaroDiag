#pragma once
#include "j1979_mode09_physical.hpp"
#include <cstdint>
#include <string>
#include <string_view>
#include <vector>
namespace cd::j1979::mode09 {
struct DataReview {
    std::string source_sha256;
    std::uint8_t info_type{};
    std::vector<std::string> values;
    unsigned availability_pages{};
};
bool replay_physical_data(std::string_view input,DataReview& out) noexcept;
std::string physical_data_review_report(const DataReview&);
int verify_physical_data_cli(int argc,char** argv) noexcept;
}
