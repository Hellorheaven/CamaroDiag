#pragma once
#include <cstdint>
#include <string>
#include <string_view>
#include <vector>

namespace cd::j1979::mode09 {
struct DataRecord {
    std::uint8_t info_type{};
    std::string request_hex, response_hex;
    std::vector<std::string> values;
};
// Decode one complete reassembled ISO-TP Mode 09 application response.
// No CAN address or physical provenance is inferred from a raw record.
bool decode_data(std::string_view request, std::string_view reply, DataRecord& out);
// New physical acquisitions reject blank identity fields; offline replay
// retains its original decoding contract and full count-byte support.
bool decode_live_data(std::string_view request,std::string_view reply,DataRecord& out);
// Campaign-only terminal refusal: no decoded values, exact service and request scope.
bool decode_refusal(std::string_view request,std::string_view reply,DataRecord& out);
// Candidate only; does not qualify a live read or alter historical raw values.
bool decode_type17_candidate(std::string_view request,std::string_view reply,std::vector<std::string>& out);
bool decode_obfcm_candidate(std::string_view request,std::string_view reply,std::vector<std::string>& out);
std::string data_report(const DataRecord& record);
int inspect_data_cli(int argc, char** argv) noexcept;
}
