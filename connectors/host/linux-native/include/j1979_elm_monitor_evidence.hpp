#pragma once
#include "j1979_elm_can.hpp"
#include <string>
#include <string_view>
namespace cd::elmcan::monitor {
inline constexpr std::size_t max_transcript=16u*1024u*1024u;
std::string capture(const Scope&,std::span<const Observation>,std::string_view report);
std::string verify(std::string_view report,std::string_view transcript);
int verify_cli(int argc,char** argv) noexcept;
}
