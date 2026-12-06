#pragma once
#include <cstddef>
#include <cstdint>
#include <functional>
#include <optional>
#include <span>
#include <string>
#include <string_view>
#include <vector>

namespace cd::j1979::pid {
struct Page {
    std::uint8_t base{};
    std::string request,response;
    std::vector<std::uint8_t> pids;
    bool next{};
    bool operator==(const Page&)const=default;
};
struct Inventory {
    std::uint8_t mode{},frame{};
    std::vector<Page> pages;
    std::vector<std::uint8_t> supported;
};
struct Scope {
    std::uint32_t tx{},rx{};
    unsigned baud{};
    std::string source,adapter;
};
using Exchange=std::function<int(std::span<const std::uint8_t>,std::vector<std::uint8_t>&,unsigned)>;
inline constexpr std::size_t max_report=64u*1024u;
// Narrow host-only admission; never enables arbitrary Mode 02 requests.
inline bool allows_bitmap(std::span<const std::uint8_t> q,unsigned mode,unsigned frame) noexcept{
    return (mode==1||mode==2||mode==8)&&frame<=255&&(mode==2||frame==0)&&
        q.size()==(mode==2?3u:2u)&&q[0]==mode&&q[1]<=0xe0&&q[1]%32==0&&
        (mode!=2||q[2]==frame);
}
std::vector<std::uint8_t> request(unsigned mode,unsigned base,unsigned frame);
Page decode(std::span<const std::uint8_t> request,std::span<const std::uint8_t> response);
Inventory discover(Exchange,std::function<bool()> current,std::function<std::uint64_t()> clock,
    unsigned budget,unsigned mode,unsigned frame);
std::string encode(const Inventory&,const Scope&);
std::string review(std::string_view);
int verify_cli(int,char**) noexcept;
}
