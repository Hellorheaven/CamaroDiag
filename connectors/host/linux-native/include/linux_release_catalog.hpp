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
int check_cli(int,char**);
}
