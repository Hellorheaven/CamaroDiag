#ifndef CAMARODIAG_NATIVE_J1979_VEHICLE_INFO_H
#define CAMARODIAG_NATIVE_J1979_VEHICLE_INFO_H
#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>
#ifdef __cplusplus
extern "C" {
#endif

/* Strict CAN Mode 09 InfoTypes 08/0B/0D/0F/10/11/12.
 * Does not infer vehicle or ECU provenance.
 */
enum {J1979_INFO_MAX_MONITORS=9};
typedef struct {
    const char *name;
    uint16_t numerator,denominator;
    bool ratio_valid;
    double ratio;
} j1979_info_monitor;
typedef struct {
    uint8_t info_type;
    bool counter_vector,printable_text;
    uint16_t general_denominator,ignition_cycles;
    unsigned counter_count,monitor_count;
    j1979_info_monitor monitors[J1979_INFO_MAX_MONITORS];
    char text[18];
} j1979_vehicle_info;

/* Entire complete CAN response, never legacy fragments across responders. */
bool j1979_vehicle_info_decode(uint8_t info_type,const uint8_t *response,
                               size_t response_size,j1979_vehicle_info *out);
#ifdef __cplusplus
}
#include <cstdint>
#include <optional>
#include <span>
#include <string>
#include <vector>
namespace cd::j1979 {
// Single structural contract shared by the low-level CAN admission API and
// typed decoder. Unknown InfoTypes are not included in this contract.
inline bool is_extended_vehicle_info(unsigned kind) noexcept {
    return kind==8||kind==0x0b||kind==0x0d||kind==0x0f||
        kind==0x10||kind==0x11||kind==0x12;
}
inline bool extended_vehicle_info_shape(unsigned kind,
        std::span<const std::uint8_t> r) noexcept {
    if(r.size()<3||r[0]!=0x49||r[1]!=kind)return false;
    const unsigned count=r[2];
    switch(kind){
    case 8:return (count==16||count==20)&&r.size()==3u+2u*count;
    case 0x0b:return (count==16||count==18)&&r.size()==3u+2u*count;
    case 0x10:return count==1&&r.size()==4;
    case 0x12:return count==1&&r.size()==5;
    case 0x11:
        if(count!=1||r.size()!=14||r[3]!='G'||r[4]!='T'||
           r[5]!='R'||r[6]!='_'||r[10]!='.')return false;
        for(unsigned i=7;i<14;++i)
            if(i!=10&&(r[i]<'0'||r[i]>'9'))return false;
        return true;
    case 0x0d:case 0x0f:{
        if(count!=1||r.size()!=20)return false;
        unsigned i=3;
        while(i<20&&r[i]==0)++i;
        if(i==20)return false;
        for(;i<20;++i)if(r[i]<32||r[i]>126)return false;
        return true;
    }
    default:return false;
    }
}
// Full count-byte decoding is used by historical replay and the explicitly
// bounded dedicated Mode 09 inspector/campaign. Generic live scans retain
// their existing conservative limits.
enum class IdentificationScope { live, historical };
std::optional<std::vector<std::string>> basic_vehicle_info(
    std::uint8_t kind,std::span<const std::uint8_t> response,
    IdentificationScope scope=IdentificationScope::live);
}
#endif
#endif
