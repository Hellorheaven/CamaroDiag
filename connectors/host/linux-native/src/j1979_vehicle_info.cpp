// SAE J1979 Mode 09: C++20 bounded decoded ECU records.
#include "j1979_vehicle_info.h"
#include <algorithm>
#include <array>
#include <cstddef>
#include <cstdint>
#include <span>
#include <utility>
#include <charconv>

static constexpr std::array<const char *,13> spark={
    "catalyst-bank-1","catalyst-bank-2","oxygen-sensor-bank-1",
    "oxygen-sensor-bank-2","egr-vvt","secondary-air","evap",
    "secondary-oxygen-bank-1","secondary-oxygen-bank-2",
    "afr-imbalance-bank-1","afr-imbalance-bank-2",
    "particulate-filter-bank-1","particulate-filter-bank-2"
};
static constexpr std::array<const char *,8> diesel={
    "nmhc-catalyst","nox-scr","nox-adsorber","particulate-filter",
    "exhaust-gas-sensor","egr-vvt","boost-pressure","fuel-system"
};
static uint16_t be16(const uint8_t *p) {
    return (uint16_t)(((uint16_t)p[0]<<8)|p[1]);
}
bool j1979_vehicle_info_decode(uint8_t kind,const uint8_t *reply,
                               size_t n,j1979_vehicle_info *out) {
    if (!out) return false;
    *out = {};
    if (!reply || n<3 || reply[0]!=0x49 || reply[1]!=kind)
        return false;
    const std::span<const uint8_t> response{reply,n};
    if(!cd::j1979::extended_vehicle_info_shape(kind,response))return false;
    const size_t count=response[2];
    if (kind==8 || kind==11) {
        const std::span<const uint8_t> raw=response.subspan(3);
        out->info_type=kind;out->counter_vector=true;
        out->counter_count=(unsigned)count;
        out->general_denominator=be16(raw.data());
        out->ignition_cycles=be16(raw.data()+2);
        out->monitor_count=(unsigned)((count-2)/2);
        const char *const *names=kind==8?spark.data():diesel.data();
        for (unsigned i=0;i<out->monitor_count;++i) {
            j1979_info_monitor *m=&out->monitors[i];
            m->name=names[i];
            m->numerator=be16(raw.data()+4+4*i);
            m->denominator=be16(raw.data()+6+4*i);
            m->ratio_valid=m->denominator!=0;
            if (m->ratio_valid) m->ratio=(double)m->numerator/m->denominator;
        }
        return true;
    }
    if(kind==0x14){
        const unsigned distance=be16(reply+3);
        const std::string value=distance==65535?"MAX_OR_RESET":std::to_string(distance)+" km";
        std::copy(value.begin(),value.end(),out->text);
        out->info_type=kind;out->printable_text=true;return true;
    }
    if(kind==0x10||kind==0x12){
        const unsigned value=kind==0x10?reply[3]:be16(reply+3);
        const auto conversion=std::to_chars(out->text,out->text+sizeof(out->text)-1,value);
        if(conversion.ec!=std::errc{})return false;
        *conversion.ptr=0;out->info_type=kind;out->printable_text=true;
        return true;
    }
    if(kind==0x11){
        const auto raw=response.subspan(3);
        std::copy(raw.begin(),raw.end(),out->text);
        out->info_type=kind;out->printable_text=true;return true;
    }
    if (kind==13 || kind==15) {
        const std::span<const uint8_t> raw=response.subspan(3);
        size_t leading=0;
        while (leading<17 && raw[leading]==0) ++leading;
        const size_t len=17-leading;
        std::copy_n(raw.begin()+static_cast<std::ptrdiff_t>(leading),
                    len,out->text);
        out->text[len]=0;
        out->info_type=kind;out->printable_text=true;
        return true;
    }
    return false;
}

namespace cd::j1979 {
namespace {
std::optional<std::string> padded_ascii(std::span<const std::uint8_t> field){
    while(!field.empty()&&field.back()==0)field=field.first(field.size()-1);
    if(field.empty()||std::any_of(field.begin(),field.end(),
        [](auto c){return c<32||c>126;}))return {};
    return std::string(field.begin(),field.end());
}
std::string cvn_hex(std::span<const std::uint8_t> field){
    constexpr char digits[]="0123456789ABCDEF";
    std::string value;
    value.reserve(field.size()*2);
    for(auto b:field){value+=digits[b>>4];value+=digits[b&15];}
    return value;
}
bool vin_character(std::uint8_t c){
    return (c>='0'&&c<='9')||(c>='A'&&c<='Z'&&c!='I'&&c!='O'&&c!='Q');
}
}
std::optional<std::vector<std::string>> basic_vehicle_info(
    std::uint8_t kind,std::span<const std::uint8_t> response,IdentificationScope scope){
    if(response.size()<3||response.size()>4095||response[0]!=0x49||response[1]!=kind)return {};
    const unsigned count=response[2];
    if(!count)return {};
    if(scope==IdentificationScope::selected&&!identity_fields_nonblank(kind,response))return {};
    const auto raw=response.subspan(3);
    std::vector<std::string> result;
    switch(kind){
    case 2:
        if(count!=1||raw.size()!=17||!std::all_of(raw.begin(),raw.end(),vin_character))return {};
        result.emplace_back(raw.begin(),raw.end());
        break;
    case 4:
        if(raw.size()!=16u*count||(scope==IdentificationScope::live&&count>16))return {};
        result.reserve(count);
        for(unsigned i=0;i<count;++i){
            auto value=padded_ascii(raw.subspan(i*16u,16));
            if(!value)return {};
            result.push_back(std::move(*value));
        }
        break;
    case 6:
        if(raw.size()!=4u*count||(scope==IdentificationScope::live&&count>64))return {};
        result.reserve(count);
        for(unsigned i=0;i<count;++i)result.push_back(cvn_hex(raw.subspan(i*4u,4)));
        break;
    case 10:{
        if(count!=1||raw.size()!=20||raw[4]!='-')return {};
        const auto acronym=padded_ascii(raw.first(4));
        const auto description=padded_ascii(raw.subspan(5));
        if(!acronym||!description)return {};
        result.push_back(*acronym+"-"+*description);
        break;
    }
    default:return {};
    }
    return result;
}
}
