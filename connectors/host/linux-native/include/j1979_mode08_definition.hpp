#pragma once
#include <cstdint>
#include <optional>
#include <span>
#include <string>
#include <string_view>

namespace cd::j1979::mode08 {
// J1979-DA OCT2011 Annex F table F1. Documentary definitions only.
inline constexpr std::string_view reference="SAE-J1979DA-2011-F1";
inline std::optional<std::string_view> key(unsigned tid){
    switch(tid){
        case 1:return "evap-leak-test-preparation";
        case 2:return "diesel-particulate-filter-regeneration-request";
        default:return std::nullopt;
    }
}
struct Reply{std::string outcome;std::string reason;};
inline std::string hex_byte(std::uint8_t b){
    constexpr char digits[]="0123456789ABCDEF";
    return {digits[b>>4],digits[b&15]};
}
// Accept only a correlated single-ECU payload. No TX, no retry, no completion claim.
inline Reply classify(unsigned tid,bool legacy,std::span<const std::uint8_t> payload){
    const Reply uncertain{"UNCERTAIN","INVALID_OR_INCOMPLETE_RESPONSE"};
    if(!key(tid))return uncertain;
    if(payload.size()==3&&payload[0]==0x7F&&payload[1]==8&&payload[2]!=0&&payload[2]!=0x78)
        return {"REFUSED","NRC_"+hex_byte(payload[2])};
    if(payload.size()!=(legacy?7u:2u)||payload[0]!=0x48||payload[1]!=tid)return uncertain;
    if(!legacy)return {"ACKNOWLEDGED",{}};
    for(unsigned i=3;i<7;++i)if(payload[i]!=0)return uncertain;
    return payload[2]==0?Reply{"ACKNOWLEDGED",{}}:Reply{"REFUSED","LEGACY_DATA_A_"+hex_byte(payload[2])};
}
}
