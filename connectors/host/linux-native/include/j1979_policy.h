#ifndef CAMARODIAG_SAE_J1979_POLICY_H
#define CAMARODIAG_SAE_J1979_POLICY_H
#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>
#ifdef __cplusplus
extern "C" {
#endif

/* Hardware-independent C++20 SAE J1979 admission and response envelope.
 * This component never probes or operates a vehicle, drives a pin, installs
 * a CAN driver, retries a request, or authorizes programming.
 */
typedef enum {
    CD_J1979_NATIVE_INVALID=0,
    CD_J1979_NATIVE_RAW=1,
    CD_J1979_NATIVE_NEGATIVE=2,
    CD_J1979_NATIVE_PENDING=3,
    CD_J1979_NATIVE_VIN=4,
    CD_J1979_NATIVE_DTC=5,
    CD_J1979_NATIVE_BITMAP=6
} cd_j1979_native_shape;

bool cd_j1979_native_physical_pair(uint32_t tx,uint32_t rx,bool extended);
bool cd_j1979_native_vin(const char *vin,size_t length);
bool cd_j1979_native_read_only(const uint8_t *request,size_t length);
cd_j1979_native_shape cd_j1979_native_classify(const uint8_t *request,
    size_t request_length,const uint8_t *response,size_t response_length);
bool cd_j1979_native_dtc_code(const uint8_t code[2],char out[6]);
#ifdef __cplusplus
}
#include <array>
#include <cstdint>
#include <optional>
#include <span>
namespace cd::j1979 {
struct SupportPage {
    unsigned mode{},base{},frame{},count{};
    std::array<unsigned,31> ids{};
    bool next{};
};
// A continuation bit is not a data PID. Dedicated inventory callers may
// explicitly retain the next page identifier in their legacy output format.
inline std::optional<SupportPage> support_page(
    std::span<const std::uint8_t> q,std::span<const std::uint8_t> r) noexcept {
    if(q.size()!=2&&q.size()!=3)return {};
    const unsigned mode=q[0],base=q[1];
    if((mode!=1&&mode!=2&&mode!=6&&mode!=8&&mode!=9)||
       q.size()!=(mode==2?3u:2u)||base%32||r.size()!=q.size()+4||
       r[0]!=mode+0x40||r[1]!=base||(mode==2&&r[2]!=q[2])||
       (base==0xe0&&(r.back()&1)))return {};
    SupportPage page{};page.mode=mode;page.base=base;
    page.frame=mode==2?q[2]:0;
    for(unsigned i=0;i<31;++i)
        if(r[q.size()+i/8]&(0x80u>>(i%8)))page.ids[page.count++]=base+i+1;
    page.next=(r.back()&1)!=0;
    return page;
}
struct FreezeTrigger {
    bool present{};
    std::array<char,6> code{};
};
inline std::optional<FreezeTrigger> freeze_trigger(
    std::span<const std::uint8_t> q,std::span<const std::uint8_t> r) noexcept {
    if(q.size()!=3||q[0]!=2||q[1]!=2||r.size()!=5||
       r[0]!=0x42||r[1]!=2||r[2]!=q[2])return {};
    FreezeTrigger out{};
    out.present=r[3]||r[4];
    if(out.present&&!cd_j1979_native_dtc_code(r.data()+3,out.code.data()))return {};
    return out;
}
inline bool valid_can_dtcs(unsigned mode,std::span<const std::uint8_t> r) noexcept {
    if((mode!=3&&mode!=7&&mode!=10)||r.size()<2||r[0]!=mode+0x40||
       r.size()!=2u+2u*r[1])return false;
    for(std::size_t i=2;i<r.size();i+=2)if(!r[i]&&!r[i+1])return false;
    return true;
}
}
#endif
#endif
