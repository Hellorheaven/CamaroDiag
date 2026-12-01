#pragma once
#include "native_json.hpp"
#include <compare>
#include <cstdint>
#include <map>
#include <span>
#include <string>
#include <string_view>

namespace cd::recovery {
constexpr std::size_t max_journal=8u*1024u*1024u;
constexpr std::size_t max_sectors=4096;
constexpr std::size_t max_android_block=64u*1024u*1024u;
constexpr std::size_t max_windows_block=1024u*1024u;
constexpr std::size_t e39_image_bytes=0x300000;
struct AndroidIdentity {
    std::string family,controller,firmware,vin;
    void validate()const;
    bool operator==(const AndroidIdentity&)const=default;
};
struct SectorKey {
    std::string region;
    std::uint64_t address{};
    auto operator<=>(const SectorKey&)const=default;
};
using Baselines=std::map<SectorKey,std::string>;
struct Journal {
    json::Value audit;
    Baselines originals;
};
std::string normalize_digest(std::string_view);
std::string sha256(std::span<const std::uint8_t>);
std::string snapshot_digest(std::string_view,const std::map<std::string,std::string>&);
bool valid_vin(std::string_view);
Journal android_journal(std::string_view,const AndroidIdentity&);
Journal windows_journal(std::string_view);
// Read-only view into caller-owned envelope bytes. No ECU operations.
struct Envelope {
    SectorKey key;
    std::string original_sha256;
    std::span<const std::uint8_t> payload;
};
Envelope android_envelope(std::string_view,std::span<const std::uint8_t>,const AndroidIdentity&,const Baselines&);
Envelope windows_envelope(std::string_view,std::span<const std::uint8_t>,const Baselines&);
}
