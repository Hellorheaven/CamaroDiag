#pragma once
#include <array>
#include <optional>
#include <string>
#include <string_view>
#include "native_json.hpp"
namespace cd::updates {
using Version=std::array<unsigned,3>;
enum class Product { cli, desktop };
struct Candidate {
    Version version;
    std::string tag, name, url, sha256;
    std::uint64_t size;
};
Version parse_version(std::string_view);
std::string version_string(const Version&);
std::string_view native_architecture();
std::optional<Candidate> select_release(const json::Value&,Version,Product,std::string_view architecture);
inline constexpr std::string_view connector_binary_name="CamaroDiag-Connecteur-firmware.bin";
inline constexpr std::string_view legacy_connector_binary_name="CamaroDiagConnectors-esp32s3-binary-discovery-0.1.0-firmware.bin";
std::optional<Candidate> select_connector_image(const json::Value&);
struct VerifiedConnectorImage { std::string bytes,sha256; };
VerifiedConnectorImage download_connector_image();
int check_cli(int,char**);
}
