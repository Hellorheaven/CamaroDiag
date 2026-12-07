// SAE J1979 Mode 06: C++20 bounded numeric projection.
#include "j1979_monitor_scaling.h"
#include "j1979_monitor_availability.hpp"
#include <array>
#include <algorithm>
#include <optional>
#include <cstdint>
#include <span>
#include <string>

/* Exact curated engineering multipliers formerly in
 * connectors/host/python/camarodiagconnectors/j1979_monitor_scaling.py.
 * Keep the original byte encoding as authoritative evidence.
 */
struct definition {
    uint8_t id;
    const char *unit;
    double factor;
    bool signed_value;
    double offset;
};
static constexpr definition definitions[]={
    {0x01, "1", 1, false, 0},
    {0x02, "1", 0.1, false, 0},
    {0x03, "1", 0.01, false, 0},
    {0x04, "1", 0.001, false, 0},
    {0x05, "1", 0.0000305, false, 0},
    {0x06, "1", 0.000305, false, 0},
    {0x07, "rpm", 0.25, false, 0},
    {0x08, "km/h", 0.01, false, 0},
    {0x09, "km/h", 1, false, 0},
    {0x0a, "mV", 0.122, false, 0},
    {0x0b, "V", 0.001, false, 0},
    {0x0c, "V", 0.01, false, 0},
    {0x0d, "mA", 0.00390625, false, 0},
    {0x0e, "A", 0.001, false, 0},
    {0x0f, "A", 0.01, false, 0},
    {0x10, "ms", 1, false, 0},
    {0x11, "ms", 100, false, 0},
    {0x12, "s", 1, false, 0},
    {0x13, "mOhm", 1, false, 0},
    {0x14, "ohm", 1, false, 0},
    {0x15, "kOhm", 1, false, 0},
    {0x16, "degC", 0.1, false, -40},
    {0x17, "kPa", 0.01, false, 0},
    {0x18, "kPa", 0.0117, false, 0},
    {0x19, "kPa", 0.079, false, 0},
    {0x1a, "kPa", 1, false, 0},
    {0x1b, "kPa", 10, false, 0},
    {0x1c, "deg", 0.01, false, 0},
    {0x1d, "deg", 0.5, false, 0},
    {0x1e, "ratio", 0.0000305, false, 0},
    {0x1f, "ratio", 0.05, false, 0},
    {0x20, "ratio", 0.00390625, false, 0},
    {0x21, "mHz", 1, false, 0},
    {0x22, "Hz", 1, false, 0},
    {0x23, "kHz", 1, false, 0},
    {0x24, "count", 1, false, 0},
    {0x25, "km", 1, false, 0},
    {0x26, "mV/ms", 0.1, false, 0},
    {0x27, "g/s", 0.01, false, 0},
    {0x28, "g/s", 1, false, 0},
    {0x29, "Pa/s", 0.25, false, 0},
    {0x2a, "kg/h", 0.001, false, 0},
    {0x2b, "count", 1, false, 0},
    {0x2c, "g/cyl", 0.01, false, 0},
    {0x2d, "mg/stroke", 0.01, false, 0},
    {0x2e, "bool", 1, false, 0},
    {0x2f, "%", 0.01, false, 0},
    {0x30, "%", 0.001526, false, 0},
    {0x31, "L", 0.001, false, 0},
    {0x32, "in", 0.0000305, false, 0},
    {0x33, "ratio", 0.00024414, false, 0},
    {0x34, "min", 1, false, 0},
    {0x35, "ms", 10, false, 0},
    {0x36, "g", 0.01, false, 0},
    {0x37, "g", 0.1, false, 0},
    {0x38, "g", 1, false, 0},
    {0x39, "%", 0.01, false, -327.68},
    {0x81, "1", 1, true, 0},
    {0x82, "1", 0.1, true, 0},
    {0x83, "1", 0.01, true, 0},
    {0x84, "1", 0.001, true, 0},
    {0x85, "1", 0.0000305, true, 0},
    {0x86, "1", 0.000305, true, 0},
    {0x8a, "mV", 0.122, true, 0},
    {0x8b, "V", 0.001, true, 0},
    {0x8c, "V", 0.01, true, 0},
    {0x8d, "mA", 0.00390625, true, 0},
    {0x8e, "A", 0.001, true, 0},
    {0x90, "ms", 1, true, 0},
    {0x96, "degC", 0.1, true, 0},
    {0x9c, "deg", 0.01, true, 0},
    {0x9d, "deg", 0.5, true, 0},
    {0xa8, "g/s", 1, true, 0},
    {0xa9, "Pa/s", 0.25, true, 0},
    {0xaf, "%", 0.01, true, 0},
    {0xb0, "%", 0.003052, true, 0},
    {0xb1, "mV/s", 2, true, 0},
    {0xfd, "kPa", 0.001, true, 0},
    {0xfe, "Pa", 0.25, true, 0},
};
// SAE J1979-DA OCT2011 Annex E additions; separate from historical replay.
static constexpr definition additions_2011[]={
    {0x3a, "g", 0.001, false, 0},
    {0x3b, "g", 0.0001, false, 0},
    {0x3c, "us", 0.1, false, 0},
    {0x3d, "mA", 0.01, false, 0},
    {0x3e, "mm2", 0.00006103516, false, 0},
    {0x3f, "L", 0.01, false, 0},
    {0x40, "ppm", 1, false, 0},
    {0x41, "uA", 0.01, false, 0},
    {0x87, "ppm", 1, true, 0},
    {0x99, "kPa", 0.1, true, 0},
    {0xad, "mg/stroke", 0.01, true, 0},
    {0xae, "mg/stroke", 0.1, true, 0},
    {0xfc, "kPa", 0.01, true, 0},
};
static const definition *lookup(uint8_t id) {
    for (const definition &entry : definitions)
        if (entry.id == id) return &entry;
    return NULL;
}
static double convert(const definition *d,uint16_t encoded) {
    int raw=d->signed_value && encoded>=32768 ?
        (int)encoded-65536:(int)encoded;
    return (double)raw*d->factor+d->offset;
}
static bool project_scale(const definition *d,uint8_t id,uint16_t raw,uint16_t low,
                          uint16_t high,j1979_monitor_record *out) {
    if (!out) return false;
    *out = {};
    if (!d || (id==0x2e && (raw>1 || low>1 || high>1))) return false;
    out->value=convert(d,raw);
    out->minimum=convert(d,low);
    out->maximum=convert(d,high);
    out->unit=d->unit;
    out->scaled=true;
    out->relation=out->minimum>out->maximum ? J1979_MONITOR_INVERTED :
        out->value<out->minimum ? J1979_MONITOR_BELOW :
        out->value>out->maximum ? J1979_MONITOR_ABOVE : J1979_MONITOR_WITHIN;
    return true;
}
bool j1979_monitor_scale(uint8_t id,uint16_t raw,uint16_t low,
                         uint16_t high,j1979_monitor_record *out) {
    return project_scale(lookup(id),id,raw,low,high,out);
}
bool j1979_monitor_scale_additional_2011(uint8_t id,uint16_t raw,uint16_t low,
                                        uint16_t high,j1979_monitor_record *out) {
    for(const auto& d:additions_2011)
        if(d.id==id)return project_scale(&d,id,raw,low,high,out);
    return project_scale(nullptr,id,raw,low,high,out);
}
bool j1979_monitor_scale_gm_reference(uint8_t mid,uint8_t tid,uint8_t id,
        uint16_t raw,uint16_t low,uint16_t high,j1979_monitor_record *out) {
    static constexpr definition timing{0x8f,"us",1,true,0};
    static constexpr definition pressure{0xfb,"kPa",10,true,0};
    static constexpr definition heater_resistance{0x84,"ohm",0.001,true,0};
    static constexpr definition nox_offset{0x82,"ppm",0.1,true,0};
    static constexpr definition nox_ewma_fine{0xaf,"%",0.003052,true,0};
    static constexpr definition nox_percent{0xaf,"%",1,true,0};
    static constexpr definition nox_signed{0xaf,"1",1,true,0};
    const definition *d=nullptr;
    if(cd::j1979::gm_monitor_candidate(mid,tid,id)){
        if(id==0x8f)d=&timing;
        if(id==0xfb)d=&pressure;
        if(id==0x82&&mid>=1&&mid<=4&&(tid==0xf4||tid==0xf5||tid==0xf7))d=&nox_offset;
        if(id==0xaf){
            if(mid==1&&tid==0xd5)d=&nox_ewma_fine;
            else if((mid>=2&&mid<=4&&tid==0xd5)||(mid==2&&tid==0xe1))d=&nox_percent;
            else if((mid==2||mid==3)&&tid==0xe0)d=&nox_signed;
        }
        if(id==0x84&&tid==0xd3&&(mid==0x41||mid==0x42||mid==0x43||mid==0x45||mid==0x46||mid==0x47))d=&heater_resistance;
    }
    return project_scale(d,id,raw,low,high,out);
}
const char *j1979_monitor_relation_name(j1979_monitor_relation relation) {
    switch (relation) {
        case J1979_MONITOR_INVERTED:return "INVERTED_LIMITS";
        case J1979_MONITOR_BELOW:return "BELOW";
        case J1979_MONITOR_WITHIN:return "WITHIN";
        case J1979_MONITOR_ABOVE:return "ABOVE";
        default:return "UNVERIFIED";
    }
}
namespace cd::j1979 {
// Historical ISO 15031-5:2006 Annex D identities, no inferred OEM names.
std::optional<std::string> monitor_key(unsigned mid){
    const auto indexed=[](std::string prefix,unsigned n){
        return prefix+std::to_string(n);
    };
    const auto sensor=[](std::string prefix,unsigned n){
        return prefix+std::to_string(n/4+1)+"-s"+std::to_string(n%4+1);
    };
    if(mid>=1&&mid<=0x10)return sensor("o2-b",mid-1);
    if(mid>=0x21&&mid<=0x24)return indexed("catalyst-b",mid-0x20);
    if(mid>=0x31&&mid<=0x34)return indexed("egr-b",mid-0x30);
    switch(mid){
        case 0x39:return "evap-cap-off";
        case 0x3a:return "evap-leak-090in";
        case 0x3b:return "evap-leak-040in";
        case 0x3c:return "evap-leak-020in";
        case 0x3d:return "evap-purge-flow";
        case 0xa1:return "misfire-general";
        default:break;
    }
    if(mid>=0x41&&mid<=0x50)return sensor("o2-heater-b",mid-0x41);
    if(mid>=0x61&&mid<=0x64)return indexed("heated-catalyst-b",mid-0x60);
    if(mid>=0x71&&mid<=0x74)return indexed("secondary-air-",mid-0x70);
    if(mid>=0x81&&mid<=0x84)return indexed("fuel-system-b",mid-0x80);
    if(mid>=0xa2&&mid<=0xad)return indexed("misfire-cylinder-",mid-0xa1);
    return std::nullopt;
}
// SAE J1979-DA OCT2011 Table D1 and C2. Separate presentation vocabulary
// preserves old serialized identities and does not infer a supported ECU.
std::optional<std::string> monitor_key_2011(unsigned mid){
    const auto sensor=[](std::string prefix,unsigned n){
        return prefix+std::to_string(n/4+1)+"-s"+std::to_string(n%4+1);
    };
    if(mid>=1&&mid<=0x10)return sensor("exhaust-gas-b",mid-1);
    if(mid>=0x41&&mid<=0x50)return sensor("exhaust-gas-heater-b",mid-0x41);
    switch(mid){
        case 0x39:return "evap-cap-off-150in";
        case 0x35:return "vvt-b1";
        case 0x36:return "vvt-b2";
        case 0x37:return "vvt-b3";
        case 0x38:return "vvt-b4";
        case 0x85:return "boost-pressure-control-b1";
        case 0x86:return "boost-pressure-control-b2";
        case 0x90:return "nox-adsorber-b1";
        case 0x91:return "nox-adsorber-b2";
        case 0x98:return "nox-scr-catalyst-b1";
        case 0x99:return "nox-scr-catalyst-b2";
        case 0xAE:return "misfire-cylinder-13";
        case 0xAF:return "misfire-cylinder-14";
        case 0xB0:return "misfire-cylinder-15";
        case 0xB1:return "misfire-cylinder-16";
        case 0xB2:return "pm-filter-b1";
        case 0xB3:return "pm-filter-b2";
        default:return monitor_key(mid);
    }
}
std::optional<std::string> test_key_2011(unsigned mid,unsigned tid,unsigned uasid){
    if(mid>=1&&mid<=0x10){
        unsigned expected=0;
        switch(tid){
            case 1:case 2:case 3:case 4:case 7:case 8:expected=0x0a;break;
            case 5:case 6:case 9:case 10:expected=0x10;break;
            default:return std::nullopt;
        }
        if(uasid!=expected)return std::nullopt;
    }
    return test_key(mid,tid,uasid);
}
// Historical ISO 15031-5:2006 tables 161–162, not OEM definitions.
std::optional<std::string> test_key(unsigned mid,unsigned tid,unsigned uasid){
    if(mid>=1&&mid<=0x10){
        switch(tid){
            case 1:return "rich-lean-threshold";
            case 2:return "lean-rich-threshold";
            case 3:return "switch-voltage-low";
            case 4:return "switch-voltage-high";
            case 5:return "rich-lean-time";
            case 6:return "lean-rich-time";
            case 7:return "cycle-voltage-min";
            case 8:return "cycle-voltage-max";
            case 9:return "transition-interval";
            case 10:return "sensor-period";
            default:break;
        }
    }
    if(mid>=0xa2&&mid<=0xad&&uasid==0x24){
        if(tid==0x0b)return "misfire-ewma";
        if(tid==0x0c)return "misfire-cycle-count";
    }
    return std::nullopt;
}
const char* test_identity_2011(unsigned mid,unsigned tid,unsigned uasid){
    if(mid==0||mid>255||mid%32==0||tid>255||uasid>255)return "INVALID";
    if(tid>=1&&tid<=12)return test_key_2011(mid,tid,uasid)?"STANDARD_MATCHED":"STANDARD_UNMATCHED";
    if(tid>=0x80&&tid<=0xfe)return "MANUFACTURER_DEFINED";
    return "RESERVED";
}
const char* test_namespace(unsigned tid)noexcept{
    if(tid>=1&&tid<=12)return "STANDARD_2006";
    if(tid>=0x80&&tid<=0xfe)return "MANUFACTURER_DEFINED_2006";
    return tid<=255?"RESERVED_2006":"INVALID";
}
// GM GMLAN rev4 footnotes (physical pages 34–40). Do not apply these
// corrections or decide vehicle applicability in the numerical decoder.
std::optional<GmPairWarning> gm_pair_warning(unsigned mid,unsigned tid){
    if(mid==0x39&&tid==0x3b)return GmPairWarning{2,"UASID_NOT_PUBLISHED"};
    if(mid==0x3d&&tid==0x6c)return GmPairWarning{5,"NOTE_TID_MISMATCH"};
    return std::nullopt;
}
std::optional<GmMonitorNote> gm_monitor_note(unsigned number){
    switch(number){
        case 1:return GmMonitorNote{"2004_CADILLAC_XLR_SRX_4.6_VIN_A","ALTERNATIVE_TID"};
        case 2:return GmMonitorNote{"2004_CADILLAC_XLR_SRX_4.6_VIN_A","TEST_UNSUPPORTED_VALUES_INVALID"};
        case 3:return GmMonitorNote{"2005_EQUINOX_3.4_F_MALIBU_GRAND_AM_3.5_8","LIMITS_AND_VALUE_DIVIDE_1000"};
        case 4:return GmMonitorNote{"2005_EQUINOX_3.4_F_MALIBU_GRAND_AM_3.5_8","VALUE_MULTIPLY_10"};
        case 5:return GmMonitorNote{"2007_BUICK_LUCERNE_3.8_VIN_2","TABLE_C6_NOTE_TEXT_6C_MISMATCH_REVIEW_DTC_P0446"};
        case 6:return GmMonitorNote{"2006_LUCERNE_4.6_Y_DTS_4.6_Y_OR_9","LIMITS_AND_VALUE_MULTIPLY_4_CLAMP_KPA"};
        case 7:return GmMonitorNote{"2007_SOLSTICE_SKY_2.0_VIN_X","CYLINDER_MAPPING_A3_3_A4_4_A5_2"};
        case 8:return GmMonitorNote{"2010_LISTED_GM_2.0_OR_3.6_VIN_X","EQUALITY_MAY_BE_FAILURE"};
        case 9:return GmMonitorNote{"2010_LISTED_GM_3.6_VIN_X","EQUALITY_MAY_BE_FAILURE"};
        case 10:return GmMonitorNote{"2011_CRUZE_1.8_VIN_H","VALUES_MAY_BE_UNAVAILABLE"};
        case 11:return GmMonitorNote{"2011_CRUZE_1.8_VIN_H","TEST_UNSUPPORTED_VALUES_INVALID"};
        case 12:return GmMonitorNote{"EXACT_3A_C0_31_RESPONSE","EQUALITY_MAY_BE_FAILURE"};
        case 13:return GmMonitorNote{"HYBRID_ELECTRIC_THROUGH_2013","VARIANT_SCOPE"};
        case 14:return GmMonitorNote{"THROUGH_2016_EXCEPT_2016_COLORADO_CANYON_LKH_LWN","VARIANT_SCOPE"};
        case 15:return GmMonitorNote{"2016_COLORADO_CANYON_LKH_LWN","VARIANT_SCOPE"};
        case 16:return GmMonitorNote{"2017_AND_LATER","VARIANT_SCOPE"};
        case 17:return GmMonitorNote{"2018_AND_LATER","VARIANT_SCOPE"};
        case 18:return GmMonitorNote{"2019_AND_LATER","VARIANT_SCOPE"};
        case 19:return GmMonitorNote{"2020_AND_LATER","VARIANT_SCOPE"};
        case 20:return GmMonitorNote{"2021_AND_LATER","VARIANT_SCOPE"};
        case 21:return GmMonitorNote{"2022_AND_LATER","VARIANT_SCOPE"};
        default:return std::nullopt;
    }
}
// GM GMLAN rev4: exact candidate triples only; no applicability claim.
std::optional<GmMonitorCandidate> gm_monitor_candidate(unsigned mid,unsigned tid,unsigned uasid){
    if(mid>255||tid>255||uasid>255)return std::nullopt;
    switch((mid<<16)|(tid<<8)|uasid){
        // Exact standard tests explicitly listed in the GM reference; no SAE override.
        case 0x01010A:return GmMonitorCandidate{"lambda-rich-to-lean-threshold",0};
        case 0x01020A:return GmMonitorCandidate{"lambda-lean-to-rich-threshold",0};
        case 0x01030A:return GmMonitorCandidate{"lambda-switch-low-voltage",0};
        case 0x01040A:return GmMonitorCandidate{"lambda-switch-high-voltage",0};
        case 0x010510:return GmMonitorCandidate{"lambda-rich-to-lean-switch-time",0};
        case 0x010610:return GmMonitorCandidate{"lambda-lean-to-rich-switch-time",0};
        case 0x01070A:return GmMonitorCandidate{"lambda-cycle-min-voltage",0};
        case 0x01080A:return GmMonitorCandidate{"lambda-cycle-max-voltage",0};
        case 0x010A10:return GmMonitorCandidate{"lambda-sensor-period",0};
        case 0x05010A:return GmMonitorCandidate{"lambda-rich-to-lean-threshold",0};
        case 0x05020A:return GmMonitorCandidate{"lambda-lean-to-rich-threshold",0};
        case 0x05030A:return GmMonitorCandidate{"lambda-switch-low-voltage",0};
        case 0x05040A:return GmMonitorCandidate{"lambda-switch-high-voltage",0};
        case 0x050510:return GmMonitorCandidate{"lambda-rich-to-lean-switch-time",0};
        case 0x050610:return GmMonitorCandidate{"lambda-lean-to-rich-switch-time",0};
        case 0x05070A:return GmMonitorCandidate{"lambda-cycle-min-voltage",0};
        case 0x05080A:return GmMonitorCandidate{"lambda-cycle-max-voltage",0};
        case 0x050A10:return GmMonitorCandidate{"lambda-sensor-period",0};
        case 0x020510:return GmMonitorCandidate{"post-catalyst-rich-to-lean-gradient-time",0};
        case 0x02070A:return GmMonitorCandidate{"lambda-cycle-min-voltage",0};
        case 0x02080A:return GmMonitorCandidate{"lambda-cycle-max-voltage",0};
        case 0x060510:return GmMonitorCandidate{"post-catalyst-rich-to-lean-gradient-time",0};
        case 0x06070A:return GmMonitorCandidate{"lambda-cycle-min-voltage",0};
        case 0x06080A:return GmMonitorCandidate{"lambda-cycle-max-voltage",0};
        case 0x018220:return GmMonitorCandidate{"lambda-transition-ratio",0};
        case 0x018305:return GmMonitorCandidate{"lambda-dynamic-response",0};
        case 0x01830A:return GmMonitorCandidate{"lambda-half-period-low-threshold",0};
        case 0x01840A:return GmMonitorCandidate{"lambda-half-period-high-threshold",0};
        case 0x018485:return GmMonitorCandidate{"lambda-secondary-trim",0};
        case 0x018510:return GmMonitorCandidate{"lambda-half-period-rich-to-lean",0};
        case 0x018610:return GmMonitorCandidate{"lambda-half-period-lean-to-rich",0};
        case 0x018710:return GmMonitorCandidate{"lambda-half-period-sum",0};
        case 0x018890:return GmMonitorCandidate{"lambda-transition-asymmetry",3};
        case 0x018906:return GmMonitorCandidate{"wideband-slow-response",0};
        case 0x018EB1:return GmMonitorCandidate{"lambda-average-slope",0};
        case 0x011006:return GmMonitorCandidate{"wideband-slow-response",1};
        case 0x018016:return GmMonitorCandidate{"pm-temperature-plausibility",0};
        case 0x01802B:return GmMonitorCandidate{"lambda-rich-to-lean-switch-count",10};
        case 0x018124:return GmMonitorCandidate{"pm-temperature-performance-count",16};
        case 0x01812B:return GmMonitorCandidate{"lambda-lean-to-rich-switch-count",10};
        case 0x018241:return GmMonitorCandidate{"pm-shunt-current",16};
        case 0x018341:return GmMonitorCandidate{"pm-regeneration-electrode-current",16};
        case 0x018404:return GmMonitorCandidate{"pm-regeneration-electrode-difference",16};
        case 0x01850C:return GmMonitorCandidate{"pm-protection-tube-voltage",16};
        case 0x018724:return GmMonitorCandidate{"pm-sensitivity-count",16};
        case 0x018941:return GmMonitorCandidate{"pm-circuit-low-current",21};
        case 0x018FB1:return GmMonitorCandidate{"lambda-positive-slope",0};
        case 0x0190B1:return GmMonitorCandidate{"lambda-negative-slope",0};
        case 0x019190:return GmMonitorCandidate{"lambda-delayed-rich-to-lean",11};
        case 0x019290:return GmMonitorCandidate{"lambda-delayed-lean-to-rich",11};
        case 0x019310:return GmMonitorCandidate{"lambda-dynamic-period",16};
        case 0x019490:return GmMonitorCandidate{"lambda-dynamic-symmetry",16};
        case 0x019583:return GmMonitorCandidate{"pm-protection-tube-signed-performance",21};
        case 0x019641:return GmMonitorCandidate{"pm-processor-current",21};
        case 0x01981E:return GmMonitorCandidate{"lambda-stuck-lean-ratio",0};
        case 0x01990A:return GmMonitorCandidate{"lambda-stuck-lean-voltage",0};
        case 0x019A10:return GmMonitorCandidate{"lambda-stuck-lean-time",0};
        case 0x019B10:return GmMonitorCandidate{"lambda-stuck-rich-time",0};
        case 0x01D024:return GmMonitorCandidate{"lambda-overrun-plausibility-count",0};
        case 0x01D124:return GmMonitorCandidate{"lambda-dynamic-signal-count",0};
        case 0x01D210:return GmMonitorCandidate{"nox-high-to-low-time",0};
        case 0x01D211:return GmMonitorCandidate{"nox-dynamic-response-time",0};
        case 0x01D386:return GmMonitorCandidate{"nox-high-signal",0};
        case 0x01D424:return GmMonitorCandidate{"nox-signal-debounce-count",0};
        case 0x01D486:return GmMonitorCandidate{"nox-low-signal",0};
        case 0x01D5AF:return GmMonitorCandidate{"nox-signal-ewma",0};
        case 0x01D5B0:return GmMonitorCandidate{"nox-signal-ewma",0};
        case 0x01E010:return GmMonitorCandidate{"lambda-increasing-low-time",0};
        case 0x01E090:return GmMonitorCandidate{"lambda-increasing-signed-time",16};
        case 0x01E110:return GmMonitorCandidate{"lambda-increasing-high-time",0};
        case 0x01E210:return GmMonitorCandidate{"lambda-decreasing-low-time",0};
        case 0x01E290:return GmMonitorCandidate{"lambda-decreasing-signed-time",16};
        case 0x01E310:return GmMonitorCandidate{"lambda-decreasing-high-time",14};
        case 0x01E320:return GmMonitorCandidate{"lambda-decreasing-high-ratio",15};
        case 0x01E430:return GmMonitorCandidate{"oxygen-part-load-high",0};
        case 0x01E530:return GmMonitorCandidate{"oxygen-part-load-low",0};
        case 0x01E610:return GmMonitorCandidate{"nox-low-to-high-delay",15};
        case 0x01E611:return GmMonitorCandidate{"nox-low-to-high-time",14};
        case 0x01E720:return GmMonitorCandidate{"nox-low-to-high-ratio",0};
        case 0x01E8B0:return GmMonitorCandidate{"oxygen-overrun-plausibility-percent",0};
        case 0x01E824:return GmMonitorCandidate{"oxygen-overrun-plausibility-count",17};
        case 0x01E9B0:return GmMonitorCandidate{"oxygen-load-plausibility-percent",0};
        case 0x01E924:return GmMonitorCandidate{"oxygen-load-plausibility-count",17};
        case 0x01EA24:return GmMonitorCandidate{"nox-heater-sense-count",0};
        case 0x01D624:return GmMonitorCandidate{"nox-high-to-low-count",16};
        case 0x01ED24:return GmMonitorCandidate{"oxygen-load-plausibility-count",17};
        case 0x01EDB0:return GmMonitorCandidate{"oxygen-overrun-plausibility-percent",16};
        case 0x01EE24:return GmMonitorCandidate{"oxygen-load-plausibility-count",17};
        case 0x01EEB0:return GmMonitorCandidate{"oxygen-load-plausibility-percent",16};
        case 0x01EF20:return GmMonitorCandidate{"nox-self-diagnostic-ratio",16};
        case 0x01F010:return GmMonitorCandidate{"lambda-increasing-low-time",16};
        case 0x01F090:return GmMonitorCandidate{"lambda-sensor2-increasing-signed-time",16};
        case 0x01F110:return GmMonitorCandidate{"lambda-increasing-high-time",16};
        case 0x01F210:return GmMonitorCandidate{"lambda-decreasing-low-time",16};
        case 0x01F290:return GmMonitorCandidate{"lambda-sensor2-decreasing-signed-time",16};
        case 0x01F320:return GmMonitorCandidate{"lambda-decreasing-high-ratio",16};
        case 0x01F482:return GmMonitorCandidate{"nox-sensor1-min-offset",16};
        case 0x01F582:return GmMonitorCandidate{"nox-sensor2-min-offset",16};
        case 0x01F604:return GmMonitorCandidate{"nox-sensor2-slow-response",16};
        case 0x01F782:return GmMonitorCandidate{"nox-sensor3-min-offset",16};
        case 0x01F820:return GmMonitorCandidate{"nox-sensor3-self-diagnostic-ratio",16};
        case 0x01F990:return GmMonitorCandidate{"lambda-sensor3-increasing-time",16};
        case 0x01FA90:return GmMonitorCandidate{"lambda-sensor3-decreasing-time",16};
        case 0x01FB24:return GmMonitorCandidate{"oxygen-sensor3-overrun-count",17};
        case 0x01FBB0:return GmMonitorCandidate{"oxygen-sensor3-overrun-percent",16};
        case 0x01FC24:return GmMonitorCandidate{"oxygen-sensor3-load-count",17};
        case 0x01FCB0:return GmMonitorCandidate{"oxygen-sensor3-load-percent",16};
        case 0x020520:return GmMonitorCandidate{"post-catalyst-fuel-cut-transition",0};
        case 0x028016:return GmMonitorCandidate{"pm-temperature-plausibility",16};
        case 0x028124:return GmMonitorCandidate{"pm-temperature-performance-count",16};
        case 0x02810A:return GmMonitorCandidate{"lambda-functional-max-voltage",8};
        case 0x028241:return GmMonitorCandidate{"pm-shunt-current",16};
        case 0x02820A:return GmMonitorCandidate{"lambda-functional-min-voltage",8};
        case 0x028341:return GmMonitorCandidate{"pm-regeneration-electrode-current",16};
        case 0x028404:return GmMonitorCandidate{"pm-regeneration-electrode-difference",16};
        case 0x02850C:return GmMonitorCandidate{"pm-protection-tube-voltage",16};
        case 0x028610:return GmMonitorCandidate{"post-catalyst-rich-to-lean-delay",0};
        case 0x028635:return GmMonitorCandidate{"post-catalyst-rich-to-lean-delay",0};
        case 0x028724:return GmMonitorCandidate{"pm-sensitivity-count",16};
        case 0x028941:return GmMonitorCandidate{"pm-circuit-low-current",21};
        case 0x028A24:return GmMonitorCandidate{"post-catalyst-open-test",0};
        case 0x028B0A:return GmMonitorCandidate{"post-catalyst-rich-test",0};
        case 0x028C0A:return GmMonitorCandidate{"post-catalyst-lean-test",0};
        case 0x02910A:return GmMonitorCandidate{"post-catalyst-initial-rich-to-lean-delay",0};
        case 0x02920A:return GmMonitorCandidate{"post-catalyst-initial-lean-to-rich-delay",0};
        case 0x029303:return GmMonitorCandidate{"post-catalyst-slow-rich-to-lean",0};
        case 0x029311:return GmMonitorCandidate{"post-catalyst-rich-to-lean-gradient-time",16};
        case 0x029403:return GmMonitorCandidate{"post-catalyst-slow-lean-to-rich",0};
        case 0x029583:return GmMonitorCandidate{"pm-protection-tube-signed-performance",21};
        case 0x029641:return GmMonitorCandidate{"pm-processor-current",21};
        case 0x02D024:return GmMonitorCandidate{"lambda-overrun-plausibility-count",16};
        case 0x02D030:return GmMonitorCandidate{"lambda-overrun-plausibility-percent",16};
        case 0x02D124:return GmMonitorCandidate{"lambda-dynamic-signal-count",16};
        case 0x02D210:return GmMonitorCandidate{"nox-high-to-low-time",16};
        case 0x02D424:return GmMonitorCandidate{"nox-signal-debounce-count",16};
        case 0x02D501:return GmMonitorCandidate{"nox-insufficient-peak",0};
        case 0x02D5AF:return GmMonitorCandidate{"nox-signal-ewma",0};
        case 0x02D5B0:return GmMonitorCandidate{"nox-signal-ewma",16};
        case 0x02D601:return GmMonitorCandidate{"nox-performance",14};
        case 0x02D730:return GmMonitorCandidate{"oxygen-part-load-high",0};
        case 0x02D830:return GmMonitorCandidate{"oxygen-part-load-low",0};
        case 0x02E010:return GmMonitorCandidate{"lambda-increasing-low-time",16};
        case 0x02E020:return GmMonitorCandidate{"nox-self-diagnostic-ratio",15};
        case 0x02E081:return GmMonitorCandidate{"nox-self-diagnostic-signed",14};
        case 0x02E090:return GmMonitorCandidate{"lambda-sensor1-increasing-signed-time",16};
        case 0x02E0AF:return GmMonitorCandidate{"nox-self-diagnostic-signed",16};
        case 0x02E110:return GmMonitorCandidate{"lambda-increasing-high-time",16};
        case 0x02E181:return GmMonitorCandidate{"nox-stuck-in-range",0};
        case 0x02E1AF:return GmMonitorCandidate{"nox-stuck-in-range",16};
        case 0x02E210:return GmMonitorCandidate{"lambda-decreasing-low-time",16};
        case 0x02E281:return GmMonitorCandidate{"nox-self-diagnostic-abort",0};
        case 0x02E290:return GmMonitorCandidate{"lambda-sensor1-decreasing-signed-time",16};
        case 0x02E320:return GmMonitorCandidate{"lambda-decreasing-high-ratio",16};
        case 0x02E610:return GmMonitorCandidate{"nox-low-to-high-delay",16};
        case 0x02E720:return GmMonitorCandidate{"nox-low-to-high-ratio",16};
        case 0x02E824:return GmMonitorCandidate{"oxygen-overrun-plausibility-count",17};
        case 0x02E8B0:return GmMonitorCandidate{"oxygen-overrun-plausibility-percent",0};
        case 0x02E924:return GmMonitorCandidate{"oxygen-load-plausibility-count",17};
        case 0x02E9B0:return GmMonitorCandidate{"oxygen-load-plausibility-percent",0};
        case 0x02EA24:return GmMonitorCandidate{"nox-heater-sense-count",0};
        case 0x02ED24:return GmMonitorCandidate{"oxygen-overrun-plausibility-count",17};
        case 0x02EDB0:return GmMonitorCandidate{"oxygen-overrun-plausibility-percent",16};
        case 0x02EE24:return GmMonitorCandidate{"oxygen-load-plausibility-count",17};
        case 0x02EEB0:return GmMonitorCandidate{"oxygen-load-plausibility-percent",16};
        case 0x02EF20:return GmMonitorCandidate{"nox-self-diagnostic-ratio",16};
        case 0x02F010:return GmMonitorCandidate{"lambda-increasing-low-time",0};
        case 0x02F090:return GmMonitorCandidate{"lambda-increasing-signed-time",16};
        case 0x02F110:return GmMonitorCandidate{"lambda-increasing-high-time",0};
        case 0x02F210:return GmMonitorCandidate{"lambda-decreasing-low-time",0};
        case 0x02F290:return GmMonitorCandidate{"lambda-decreasing-signed-time",16};
        case 0x02F320:return GmMonitorCandidate{"lambda-decreasing-high-ratio",0};
        case 0x02F482:return GmMonitorCandidate{"nox-sensor1-min-offset",16};
        case 0x02F582:return GmMonitorCandidate{"nox-sensor2-min-offset",16};
        case 0x02F604:return GmMonitorCandidate{"nox-sensor2-slow-response",16};
        case 0x02F782:return GmMonitorCandidate{"nox-sensor3-min-offset",16};
        case 0x02F820:return GmMonitorCandidate{"nox-sensor3-self-diagnostic-ratio",16};
        case 0x02F990:return GmMonitorCandidate{"lambda-sensor3-increasing-time",16};
        case 0x02FA90:return GmMonitorCandidate{"lambda-sensor3-decreasing-time",16};
        case 0x02FB24:return GmMonitorCandidate{"oxygen-sensor3-overrun-count",17};
        case 0x02FBB0:return GmMonitorCandidate{"oxygen-sensor3-overrun-percent",16};
        case 0x02FC24:return GmMonitorCandidate{"oxygen-sensor3-load-count",17};
        case 0x02FCB0:return GmMonitorCandidate{"oxygen-sensor3-load-percent",16};
        case 0x038016:return GmMonitorCandidate{"pm-temperature-plausibility",0};
        case 0x038124:return GmMonitorCandidate{"pm-temperature-performance-count",0};
        case 0x038241:return GmMonitorCandidate{"pm-shunt-current",0};
        case 0x038341:return GmMonitorCandidate{"pm-regeneration-electrode-current",0};
        case 0x038404:return GmMonitorCandidate{"pm-regeneration-electrode-difference",0};
        case 0x03850C:return GmMonitorCandidate{"pm-protection-tube-voltage",0};
        case 0x038724:return GmMonitorCandidate{"pm-sensitivity-count",0};
        case 0x038941:return GmMonitorCandidate{"pm-circuit-low-current",21};
        case 0x038A24:return GmMonitorCandidate{"post-catalyst-open-test",0};
        case 0x038B0A:return GmMonitorCandidate{"post-catalyst-rich-test",0};
        case 0x038C0A:return GmMonitorCandidate{"post-catalyst-lean-test",0};
        case 0x03910A:return GmMonitorCandidate{"post-catalyst-initial-rich-to-lean-delay",0};
        case 0x03920A:return GmMonitorCandidate{"post-catalyst-initial-lean-to-rich-delay",0};
        case 0x039303:return GmMonitorCandidate{"post-catalyst-slow-rich-to-lean",0};
        case 0x039403:return GmMonitorCandidate{"post-catalyst-slow-lean-to-rich",0};
        case 0x039583:return GmMonitorCandidate{"pm-protection-tube-signed-performance",21};
        case 0x039641:return GmMonitorCandidate{"pm-processor-current",21};
        case 0x03D024:return GmMonitorCandidate{"lambda-overrun-plausibility-count",16};
        case 0x03D124:return GmMonitorCandidate{"lambda-dynamic-signal-count",16};
        case 0x03D210:return GmMonitorCandidate{"nox-high-to-low-time",16};
        case 0x03D424:return GmMonitorCandidate{"nox-signal-debounce-count",16};
        case 0x03D5AF:return GmMonitorCandidate{"nox-signal-ewma",16};
        case 0x03D5B0:return GmMonitorCandidate{"nox-signal-ewma",16};
        case 0x03D601:return GmMonitorCandidate{"nox-performance",16};
        case 0x03D624:return GmMonitorCandidate{"nox-high-to-low-count",16};
        case 0x03E090:return GmMonitorCandidate{"lambda-sensor1-increasing-signed-time",16};
        case 0x03E010:return GmMonitorCandidate{"lambda-increasing-low-time",16};
        case 0x03E0AF:return GmMonitorCandidate{"nox-self-diagnostic-signed",16};
        case 0x03E110:return GmMonitorCandidate{"lambda-increasing-high-time",16};
        case 0x03E210:return GmMonitorCandidate{"lambda-decreasing-low-time",16};
        case 0x03E281:return GmMonitorCandidate{"nox-self-diagnostic-abort",16};
        case 0x03E290:return GmMonitorCandidate{"lambda-sensor1-decreasing-signed-time",16};
        case 0x03E320:return GmMonitorCandidate{"lambda-decreasing-high-ratio",16};
        case 0x03E610:return GmMonitorCandidate{"nox-low-to-high-delay",16};
        case 0x03E720:return GmMonitorCandidate{"nox-low-to-high-ratio",16};
        case 0x03E824:return GmMonitorCandidate{"oxygen-overrun-plausibility-count",17};
        case 0x03E8B0:return GmMonitorCandidate{"oxygen-overrun-plausibility-percent",16};
        case 0x03E924:return GmMonitorCandidate{"oxygen-load-plausibility-count",17};
        case 0x03E9B0:return GmMonitorCandidate{"oxygen-load-plausibility-percent",16};
        case 0x03ED24:return GmMonitorCandidate{"oxygen-overrun-plausibility-count",17};
        case 0x03EDB0:return GmMonitorCandidate{"oxygen-overrun-plausibility-percent",16};
        case 0x03EE24:return GmMonitorCandidate{"oxygen-load-plausibility-count",17};
        case 0x03EEB0:return GmMonitorCandidate{"oxygen-load-plausibility-percent",16};
        case 0x03EF20:return GmMonitorCandidate{"nox-self-diagnostic-ratio",16};
        case 0x03F010:return GmMonitorCandidate{"lambda-increasing-low-time",16};
        case 0x03F090:return GmMonitorCandidate{"lambda-sensor2-increasing-signed-time",16};
        case 0x03F110:return GmMonitorCandidate{"lambda-increasing-high-time",16};
        case 0x03F210:return GmMonitorCandidate{"lambda-decreasing-low-time",16};
        case 0x03F290:return GmMonitorCandidate{"lambda-sensor2-decreasing-signed-time",16};
        case 0x03F320:return GmMonitorCandidate{"lambda-decreasing-high-ratio",16};
        case 0x03F482:return GmMonitorCandidate{"nox-sensor1-min-offset",16};
        case 0x03F582:return GmMonitorCandidate{"nox-sensor2-min-offset",16};
        case 0x03F604:return GmMonitorCandidate{"nox-sensor2-slow-response",16};
        case 0x03F782:return GmMonitorCandidate{"nox-sensor3-min-offset",16};
        case 0x03F820:return GmMonitorCandidate{"nox-sensor3-self-diagnostic-ratio",16};
        case 0x03F92F:return GmMonitorCandidate{"pm-sensitivity-percent",16};
        case 0x03F990:return GmMonitorCandidate{"lambda-sensor3-increasing-time",16};
        case 0x03FA90:return GmMonitorCandidate{"lambda-sensor3-decreasing-time",16};
        case 0x03FB24:return GmMonitorCandidate{"oxygen-sensor3-overrun-count",17};
        case 0x03FBB0:return GmMonitorCandidate{"oxygen-sensor3-overrun-percent",16};
        case 0x03FC24:return GmMonitorCandidate{"oxygen-sensor3-load-count",17};
        case 0x03FCB0:return GmMonitorCandidate{"oxygen-sensor3-load-percent",16};
        case 0x03FD41:return GmMonitorCandidate{"pm-shunt-current",16};
        case 0x03FE2F:return GmMonitorCandidate{"pm-protection-tube-integrated-voltage-percent",16};
        case 0x048016:return GmMonitorCandidate{"pm-temperature-plausibility",16};
        case 0x048124:return GmMonitorCandidate{"pm-temperature-performance-count",16};
        case 0x048241:return GmMonitorCandidate{"pm-shunt-current",16};
        case 0x048341:return GmMonitorCandidate{"pm-regeneration-electrode-current",16};
        case 0x048404:return GmMonitorCandidate{"pm-regeneration-electrode-difference",16};
        case 0x04850C:return GmMonitorCandidate{"pm-protection-tube-voltage",16};
        case 0x048941:return GmMonitorCandidate{"pm-circuit-low-current",21};
        case 0x048724:return GmMonitorCandidate{"pm-sensitivity-count",16};
        case 0x049583:return GmMonitorCandidate{"pm-protection-tube-signed-performance",21};
        case 0x049641:return GmMonitorCandidate{"pm-processor-current",21};
        case 0x04D024:return GmMonitorCandidate{"lambda-overrun-plausibility-count",16};
        case 0x04D124:return GmMonitorCandidate{"lambda-dynamic-signal-count",16};
        case 0x04D210:return GmMonitorCandidate{"nox-high-to-low-time",16};
        case 0x04D424:return GmMonitorCandidate{"nox-signal-debounce-count",16};
        case 0x04D5AF:return GmMonitorCandidate{"nox-signal-ewma",16};
        case 0x04D5B0:return GmMonitorCandidate{"nox-signal-ewma",16};
        case 0x04D624:return GmMonitorCandidate{"nox-high-to-low-count",16};
        case 0x04E010:return GmMonitorCandidate{"lambda-increasing-low-time",16};
        case 0x04E090:return GmMonitorCandidate{"lambda-sensor1-increasing-signed-time",16};
        case 0x04E110:return GmMonitorCandidate{"lambda-increasing-high-time",16};
        case 0x04E210:return GmMonitorCandidate{"lambda-decreasing-low-time",16};
        case 0x04E290:return GmMonitorCandidate{"lambda-sensor1-decreasing-signed-time",16};
        case 0x04E320:return GmMonitorCandidate{"lambda-decreasing-high-ratio",16};
        case 0x04E610:return GmMonitorCandidate{"nox-low-to-high-delay",16};
        case 0x04E720:return GmMonitorCandidate{"nox-low-to-high-ratio",16};
        case 0x04E824:return GmMonitorCandidate{"oxygen-overrun-plausibility-count",17};
        case 0x04E8B0:return GmMonitorCandidate{"oxygen-overrun-plausibility-percent",16};
        case 0x04E924:return GmMonitorCandidate{"oxygen-load-plausibility-count",17};
        case 0x04E9B0:return GmMonitorCandidate{"oxygen-load-plausibility-percent",16};
        case 0x04ED24:return GmMonitorCandidate{"oxygen-overrun-plausibility-count",17};
        case 0x04EDB0:return GmMonitorCandidate{"oxygen-overrun-plausibility-percent",16};
        case 0x04EE24:return GmMonitorCandidate{"oxygen-load-plausibility-count",17};
        case 0x04EEB0:return GmMonitorCandidate{"oxygen-load-plausibility-percent",16};
        case 0x04EF20:return GmMonitorCandidate{"nox-self-diagnostic-ratio",16};
        case 0x04F010:return GmMonitorCandidate{"lambda-increasing-low-time",16};
        case 0x04F090:return GmMonitorCandidate{"lambda-sensor2-increasing-signed-time",16};
        case 0x04F110:return GmMonitorCandidate{"lambda-increasing-high-time",16};
        case 0x04F210:return GmMonitorCandidate{"lambda-decreasing-low-time",16};
        case 0x04F290:return GmMonitorCandidate{"lambda-sensor2-decreasing-signed-time",16};
        case 0x04F320:return GmMonitorCandidate{"lambda-decreasing-high-ratio",16};
        case 0x04F482:return GmMonitorCandidate{"nox-sensor1-min-offset",16};
        case 0x04F582:return GmMonitorCandidate{"nox-sensor2-min-offset",16};
        case 0x04F604:return GmMonitorCandidate{"nox-sensor2-slow-response",16};
        case 0x04F782:return GmMonitorCandidate{"nox-sensor3-min-offset",16};
        case 0x04F820:return GmMonitorCandidate{"nox-sensor3-self-diagnostic-ratio",16};
        case 0x04F990:return GmMonitorCandidate{"lambda-sensor3-increasing-time",16};
        case 0x04FA90:return GmMonitorCandidate{"lambda-sensor3-decreasing-time",16};
        case 0x04FB24:return GmMonitorCandidate{"oxygen-sensor4-overrun-count",17};
        case 0x04FBB0:return GmMonitorCandidate{"oxygen-sensor3-overrun-percent",16};
        case 0x04FC24:return GmMonitorCandidate{"oxygen-sensor4-load-count",17};
        case 0x04FCB0:return GmMonitorCandidate{"oxygen-sensor3-load-percent",16};
        case 0x078A24:return GmMonitorCandidate{"post-catalyst-open-test",0};
        case 0x078B0A:return GmMonitorCandidate{"post-catalyst-rich-test",0};
        case 0x078C0A:return GmMonitorCandidate{"post-catalyst-lean-test",0};
        case 0x07910A:return GmMonitorCandidate{"post-catalyst-initial-rich-to-lean-delay",0};
        case 0x07920A:return GmMonitorCandidate{"post-catalyst-initial-lean-to-rich-delay",0};
        case 0x079303:return GmMonitorCandidate{"post-catalyst-slow-rich-to-lean",0};
        case 0x079403:return GmMonitorCandidate{"post-catalyst-slow-lean-to-rich",0};
        case 0x21A206:return GmMonitorCandidate{"oxidation-catalyst-passive-efficiency",0};
        case 0x21A239:return GmMonitorCandidate{"oxidation-catalyst-passive-efficiency",16};
        case 0x21A384:return GmMonitorCandidate{"main-catalyst-efficiency",16};
        case 0x21A484:return GmMonitorCandidate{"pre-catalyst-efficiency",16};
        case 0x21A511:return GmMonitorCandidate{"doc2-dpf-regeneration-efficiency",16};
        case 0x21A684:return GmMonitorCandidate{"nox-no2-feed-gas-monitor",18};
        case 0x21A783:return GmMonitorCandidate{"catalyst-system-low-efficiency",20};
        case 0x31A02F:return GmMonitorCandidate{"egr-slow-increasing-flow",15};
        case 0x31A082:return GmMonitorCandidate{"egr-slow-increasing-flow",14};
        case 0x31A12F:return GmMonitorCandidate{"egr-slow-decreasing-flow",15};
        case 0x31A182:return GmMonitorCandidate{"egr-slow-decreasing-flow",14};
        case 0x31A205:return GmMonitorCandidate{"egr-cooler-efficiency",16};
        case 0x31A206:return GmMonitorCandidate{"egr-cooler-efficiency",0};
        case 0x31A382:return GmMonitorCandidate{"egr-excessive-flow",0};
        case 0x31A482:return GmMonitorCandidate{"egr-insufficient-flow",0};
        case 0x31A52F:return GmMonitorCandidate{"egr-b-slow-increasing-flow",16};
        case 0x31A62F:return GmMonitorCandidate{"egr-b-slow-decreasing-flow",16};
        case 0x31A705:return GmMonitorCandidate{"egr-low-pressure-cooler-efficiency",0};
        case 0x31A8FD:return GmMonitorCandidate{"egrf-deceleration-service-test",0};
        case 0x31A9FD:return GmMonitorCandidate{"egrf-quick-test",6};
        case 0x31AA24:return GmMonitorCandidate{"oxygen-positive-rationality-count",0};
        case 0x31AB24:return GmMonitorCandidate{"oxygen-negative-rationality-count",0};
        case 0x31AC24:return GmMonitorCandidate{"throttle-airflow-positive-deviation",0};
        case 0x31AD24:return GmMonitorCandidate{"throttle-airflow-negative-deviation",0};
        case 0x31AE24:return GmMonitorCandidate{"airflow-positive-egr-excessive-variant-unresolved",0};
        case 0x31AF24:return GmMonitorCandidate{"airflow-negative-egr-insufficient-variant-unresolved",0};
        case 0x31B024:return GmMonitorCandidate{"egr-low-pressure-insufficient-flow",17};
        case 0x31B182:return GmMonitorCandidate{"egr-high-pressure-model-insufficient-flow",19};
        case 0x31B282:return GmMonitorCandidate{"egr-low-pressure-model-insufficient-flow",19};
        case 0x31B382:return GmMonitorCandidate{"egr-high-pressure-model-excessive-flow",19};
        case 0x31B482:return GmMonitorCandidate{"egr-low-pressure-model-excessive-flow",19};
        case 0x35B2AF:return GmMonitorCandidate{"vvlr-oil-valve1-stuck-high",16};
        case 0x35B3AF:return GmMonitorCandidate{"vvlr-oil-valve1-stuck-low",16};
        case 0x35B4AF:return GmMonitorCandidate{"vvlr-oil-valve2-stuck-high",16};
        case 0x35B5AF:return GmMonitorCandidate{"vvlr-oil-valve2-stuck-low",16};
        case 0x35C024:return GmMonitorCandidate{"sliding-cam-a-actuator-a-profile-performance",16};
        case 0x35C124:return GmMonitorCandidate{"sliding-cam-a-actuator-b-profile-performance",16};
        case 0x35C224:return GmMonitorCandidate{"sliding-cam-a-actuator-c-profile-performance",16};
        case 0x35C324:return GmMonitorCandidate{"sliding-cam-a-actuator-d-profile-performance",16};
        case 0x35C424:return GmMonitorCandidate{"sliding-cam-a-actuator-e-profile-performance",16};
        case 0x35C524:return GmMonitorCandidate{"sliding-cam-a-actuator-f-profile-performance",16};
        case 0x35C624:return GmMonitorCandidate{"sliding-cam-a-actuator-g-profile-performance",16};
        case 0x35C724:return GmMonitorCandidate{"sliding-cam-a-actuator-h-profile-performance",16};
        case 0x35CA24:return GmMonitorCandidate{"sliding-cam-a-position-sensor-a-performance",16};
        case 0x35CB24:return GmMonitorCandidate{"sliding-cam-a-position-sensor-b-performance",16};
        case 0x35CC24:return GmMonitorCandidate{"sliding-cam-a-position-sensor-c-performance",16};
        case 0x35CD24:return GmMonitorCandidate{"sliding-cam-a-position-sensor-d-performance",16};
        case 0x35CE24:return GmMonitorCandidate{"sliding-cam-a-position-sensor-e-performance",16};
        case 0x35CF24:return GmMonitorCandidate{"sliding-cam-a-position-sensor-f-performance",16};
        case 0x35D024:return GmMonitorCandidate{"sliding-cam-a-sleeve-sensor-a-performance",16};
        case 0x35D124:return GmMonitorCandidate{"sliding-cam-a-sleeve-sensor-b-performance",16};
        case 0x35D224:return GmMonitorCandidate{"sliding-cam-a-actuator-a-pin-stuck",16};
        case 0x35D324:return GmMonitorCandidate{"sliding-cam-a-actuator-b-pin-stuck",16};
        case 0x35D424:return GmMonitorCandidate{"sliding-cam-a-actuator-c-pin-stuck",16};
        case 0x35D524:return GmMonitorCandidate{"sliding-cam-a-actuator-d-pin-stuck",16};
        case 0x35D624:return GmMonitorCandidate{"sliding-cam-a-actuator-e-pin-stuck",16};
        case 0x35D724:return GmMonitorCandidate{"sliding-cam-a-actuator-f-pin-stuck",16};
        case 0x35D824:return GmMonitorCandidate{"sliding-cam-a-actuator-g-pin-stuck",16};
        case 0x35D924:return GmMonitorCandidate{"sliding-cam-a-actuator-h-pin-stuck",16};
        case 0x35DA24:return GmMonitorCandidate{"sliding-cam-a-sleeve-sensor-a-unintended-shift",16};
        case 0x35DB24:return GmMonitorCandidate{"sliding-cam-a-sleeve-sensor-b-unintended-shift",16};
        case 0x36C024:return GmMonitorCandidate{"sliding-cam-b-actuator-a-profile-performance",16};
        case 0x36C124:return GmMonitorCandidate{"sliding-cam-b-actuator-b-profile-performance",16};
        case 0x36C224:return GmMonitorCandidate{"sliding-cam-b-actuator-c-profile-performance",16};
        case 0x36C324:return GmMonitorCandidate{"sliding-cam-b-actuator-d-profile-performance",16};
        case 0x36C424:return GmMonitorCandidate{"sliding-cam-b-sleeve-sensor-a-performance",16};
        case 0x36C524:return GmMonitorCandidate{"sliding-cam-b-sleeve-sensor-b-performance",16};
        case 0x36C624:return GmMonitorCandidate{"sliding-cam-b-actuator-a-pin-stuck",16};
        case 0x36C724:return GmMonitorCandidate{"sliding-cam-b-actuator-b-pin-stuck",16};
        case 0x36C824:return GmMonitorCandidate{"sliding-cam-b-actuator-c-pin-stuck",16};
        case 0x36C924:return GmMonitorCandidate{"sliding-cam-b-actuator-d-pin-stuck",16};
        case 0x36CA24:return GmMonitorCandidate{"sliding-cam-b-sleeve-sensor-a-unintended-shift",16};
        case 0x36CB24:return GmMonitorCandidate{"sliding-cam-b-sleeve-sensor-b-unintended-shift",16};
        case 0x3AEC0A:return GmMonitorCandidate{"evap-large-leak-erev-test1",0};
        case 0x3AED0A:return GmMonitorCandidate{"evap-large-leak-erev-test2",0};
        case 0x3AEEFD:return GmMonitorCandidate{"evap-large-leak-erev-test3",0};
        case 0x3CC332:return GmMonitorCandidate{"evap-small-leak-diameter",0};
        case 0x3CC3B0:return GmMonitorCandidate{"evap-small-leak-slope",0};
        case 0x3CC805:return GmMonitorCandidate{"evap-natural-vacuum-small-leak",0};
        case 0x3CC820:return GmMonitorCandidate{"evap-natural-vacuum-small-leak",0};
        case 0x3CC8FD:return GmMonitorCandidate{"evap-natural-vacuum-small-leak",0};
        case 0x3CC920:return GmMonitorCandidate{"evap-natural-vacuum-rezero",0};
        case 0x3CC9FE:return GmMonitorCandidate{"evap-canister-vent-valve-stuck-closed",0};
        case 0x3CCA24:return GmMonitorCandidate{"evap-fuel-level-plausibility",0};
        case 0x3CCB24:return GmMonitorCandidate{"evap-natural-vacuum-plausibility",0};
        case 0x3CCBFE:return GmMonitorCandidate{"evap-canister-purge-valve-stuck-open",0};
        case 0x3CE00A:return GmMonitorCandidate{"evap-small-leak-test1-variant-unresolved",0};
        case 0x3CE10A:return GmMonitorCandidate{"evap-small-leak-test2-variant-unresolved",0};
        case 0x3CE2FD:return GmMonitorCandidate{"evap-small-leak-pressure-variant-unresolved",0};
        case 0x3CE3FD:return GmMonitorCandidate{"evap-dcv-ldp-leak-pressure-variant-unresolved",0};
        case 0x3CE42E:return GmMonitorCandidate{"evap-vent-stuck-open-boolean-variant-unresolved",0};
        case 0x3CE5FE:return GmMonitorCandidate{"evap-vent-valve-stuck-open-pressure",0};
        case 0x3CE62E:return GmMonitorCandidate{"evap-vent-valve-stuck-closed-boolean",0};
        case 0x3CE7FE:return GmMonitorCandidate{"evap-vent-valve-stuck-closed-pressure",0};
        case 0x3CE8FD:return GmMonitorCandidate{"evap-vent-valve-stuck-closed-kpa",0};
        case 0x3CE9FD:return GmMonitorCandidate{"evap-pump-tank-restriction-pressure",16};
        case 0x41EA24:return GmMonitorCandidate{"nox-heater-sense-sensor1",0};
        case 0x41EC24:return GmMonitorCandidate{"nox-heater-sense-sensor1",16};
        case 0x41ED24:return GmMonitorCandidate{"nox-heater-sense-sensor3",21};
        case 0x42EA24:return GmMonitorCandidate{"nox-heater-sense-sensor2",0};
        case 0x42EC24:return GmMonitorCandidate{"nox-heater-sense-sensor2",16};
        case 0x42ED24:return GmMonitorCandidate{"nox-heater-sense-sensor3",21};
        case 0x43D011:return GmMonitorCandidate{"heater-activation-duration",0};
        case 0x43D10F:return GmMonitorCandidate{"heater-current-feedback",0};
        case 0x43D224:return GmMonitorCandidate{"heater-feedback-sample-count",0};
        case 0x43D384:return GmMonitorCandidate{"heater-resistance-deviation",0};
        case 0x43EA24:return GmMonitorCandidate{"nox-heater-sense-sensor3",16};
        case 0x43EC24:return GmMonitorCandidate{"nox-heater-sense-sensor3",16};
        case 0x43ED24:return GmMonitorCandidate{"nox-heater-sense-sensor3",21};
        case 0x44EA24:return GmMonitorCandidate{"nox-heater-sense-sensor4",16};
        case 0x44EC24:return GmMonitorCandidate{"nox-heater-sense-sensor4",16};
        case 0x051006:return GmMonitorCandidate{"wideband-slow-response",1};
        case 0x05802B:return GmMonitorCandidate{"lambda-rich-to-lean-switch-count",0};
        case 0x05812B:return GmMonitorCandidate{"lambda-lean-to-rich-switch-count",0};
        case 0x058220:return GmMonitorCandidate{"lambda-transition-ratio",0};
        case 0x05830A:return GmMonitorCandidate{"lambda-half-period-low-threshold",0};
        case 0x05840A:return GmMonitorCandidate{"lambda-half-period-high-threshold",0};
        case 0x058510:return GmMonitorCandidate{"lambda-half-period-rich-to-lean",0};
        case 0x058610:return GmMonitorCandidate{"lambda-half-period-lean-to-rich",0};
        case 0x058710:return GmMonitorCandidate{"lambda-half-period-sum",0};
        case 0x058890:return GmMonitorCandidate{"lambda-transition-asymmetry",0};
        case 0x058906:return GmMonitorCandidate{"wideband-slow-response",0};
        case 0x058EB1:return GmMonitorCandidate{"lambda-average-slope",0};
        case 0x058FB1:return GmMonitorCandidate{"lambda-positive-slope",0};
        case 0x0590B1:return GmMonitorCandidate{"lambda-negative-slope",0};
        case 0x059190:return GmMonitorCandidate{"lambda-delayed-rich-to-lean",0};
        case 0x059290:return GmMonitorCandidate{"lambda-delayed-lean-to-rich",0};
        case 0x059310:return GmMonitorCandidate{"lambda-dynamic-period",16};
        case 0x059490:return GmMonitorCandidate{"lambda-dynamic-symmetry",16};
        case 0x05981E:return GmMonitorCandidate{"lambda-stuck-lean-ratio",0};
        case 0x05990A:return GmMonitorCandidate{"lambda-stuck-lean-voltage",0};
        case 0x059A10:return GmMonitorCandidate{"lambda-stuck-lean-time",0};
        case 0x059B10:return GmMonitorCandidate{"lambda-stuck-rich-time",0};
        case 0x060520:return GmMonitorCandidate{"post-catalyst-fuel-cut-transition",0};
        case 0x06810A:return GmMonitorCandidate{"post-catalyst-below-target-voltage",9};
        case 0x06820A:return GmMonitorCandidate{"post-catalyst-above-target-voltage",0};
        case 0x068610:return GmMonitorCandidate{"post-catalyst-rich-to-lean-delay",0};
        case 0x068A24:return GmMonitorCandidate{"post-catalyst-open-test",0};
        case 0x068B0A:return GmMonitorCandidate{"post-catalyst-rich-test",0};
        case 0x068C0A:return GmMonitorCandidate{"post-catalyst-lean-test",0};
        case 0x06910A:return GmMonitorCandidate{"post-catalyst-initial-rich-to-lean-delay",0};
        case 0x06920A:return GmMonitorCandidate{"post-catalyst-initial-lean-to-rich-delay",0};
        case 0x069303:return GmMonitorCandidate{"post-catalyst-slow-rich-to-lean",0};
        case 0x069403:return GmMonitorCandidate{"post-catalyst-slow-lean-to-rich",0};
        case 0x218405:return GmMonitorCandidate{"catalyst-normalized-ewma",8};
        case 0x21A001:return GmMonitorCandidate{"catalyst-fuel-cut-exit",0};
        case 0x21A005:return GmMonitorCandidate{"catalyst-normalized-diagnostic",0};
        case 0x21A086:return GmMonitorCandidate{"catalyst-signed-osc-ratio",0};
        case 0x21A090:return GmMonitorCandidate{"catalyst-osc-time-compensation",0};
        case 0x21A101:return GmMonitorCandidate{"catalyst-fuel-cut-exit",0};
        case 0x228405:return GmMonitorCandidate{"catalyst-normalized-ewma",9};
        case 0x22A001:return GmMonitorCandidate{"catalyst-fuel-cut-exit",0};
        case 0x22A005:return GmMonitorCandidate{"catalyst-normalized-diagnostic",0};
        case 0x22A086:return GmMonitorCandidate{"catalyst-signed-osc-ratio",0};
        case 0x22A090:return GmMonitorCandidate{"catalyst-osc-time-compensation",0};
        case 0x22A101:return GmMonitorCandidate{"catalyst-fuel-cut-exit",16};
        case 0x359A9C:return GmMonitorCandidate{"vvt-exhaust-response",8};
        case 0x359B9C:return GmMonitorCandidate{"vvt-exhaust-angle-error",8};
        case 0x359D9C:return GmMonitorCandidate{"vvt-intake-response",8};
        case 0x359E9C:return GmMonitorCandidate{"vvt-intake-angle-error",8};
        case 0x35B024:return GmMonitorCandidate{"vvt-intake-phaser-plausibility",0};
        case 0x35B124:return GmMonitorCandidate{"vvt-exhaust-phaser-plausibility",0};
        case 0x369A9C:return GmMonitorCandidate{"vvt-exhaust-response",9};
        case 0x369B9C:return GmMonitorCandidate{"vvt-exhaust-angle-error",9};
        case 0x369D9C:return GmMonitorCandidate{"vvt-intake-response",9};
        case 0x369E9C:return GmMonitorCandidate{"vvt-intake-angle-error",9};
        case 0x36B024:return GmMonitorCandidate{"vvt-intake-phaser-plausibility",0};
        case 0x36B124:return GmMonitorCandidate{"vvt-exhaust-phaser-plausibility",0};
        case 0x398081:return GmMonitorCandidate{"evap-tank-gross-leak",0};
        case 0x39B0FE:return GmMonitorCandidate{"evap-gross-leak-pressure",0};
        case 0x39B132:return GmMonitorCandidate{"evap-gross-leak-diameter",0};
        case 0x3AC031:return GmMonitorCandidate{"evap-weak-vacuum-volume",12};
        case 0x3AC03F:return GmMonitorCandidate{"evap-weak-vacuum-volume",0};
        case 0x3AC0FD:return GmMonitorCandidate{"evap-weak-vacuum-pressure",0};
        case 0x3AC111:return GmMonitorCandidate{"evap-weak-vacuum-followup",0};
        case 0x3BC232:return GmMonitorCandidate{"evap-small-leak-diameter",0};
        case 0x3BC2B0:return GmMonitorCandidate{"evap-small-leak-slope",0};
        case 0x3C8005:return GmMonitorCandidate{"evap-natural-vacuum-ewma",0};
        case 0x3CEA2E:return GmMonitorCandidate{"evap-pump-tank-restriction",17};
        case 0x3D8881:return GmMonitorCandidate{"purge-valve-leak",0};
        case 0x3D8C81:return GmMonitorCandidate{"canister-vent-restriction",0};
        case 0x3DC411:return GmMonitorCandidate{"evap-purge-natural-vacuum-duration",0};
        case 0x3DC5FE:return GmMonitorCandidate{"purge-vacuum-pressure",0};
        case 0x3DC611:return GmMonitorCandidate{"vent-restriction-duration",5};
        case 0x3DC7FD:return GmMonitorCandidate{"vent-restriction-pressure",0};
        case 0x3DC731:return GmMonitorCandidate{"vent-restriction-volume",0};
        case 0x3DEAFE:return GmMonitorCandidate{"erev-vent-pressure",0};
        case 0x3DEBFD:return GmMonitorCandidate{"erev-purge-flow-pressure",0};
        case 0x3DEC24:return GmMonitorCandidate{"erev-vent-performance-count",0};
        case 0x3DED24:return GmMonitorCandidate{"purge-pump-off-speed",16};
        case 0x3DEE24:return GmMonitorCandidate{"purge-pump-on-speed",16};
        case 0x3DEFFD:return GmMonitorCandidate{"purge-pump-system-pressure",16};
        case 0x3DF0FD:return GmMonitorCandidate{"purge-pump-assembly-pressure",16};
        case 0x3DF120:return GmMonitorCandidate{"purge-pump-pressure-ratio",16};
        case 0x41D011:return GmMonitorCandidate{"heater-activation-duration",0};
        case 0x41D10F:return GmMonitorCandidate{"heater-current-feedback",0};
        case 0x41D224:return GmMonitorCandidate{"heater-feedback-sample-count",0};
        case 0x41D384:return GmMonitorCandidate{"heater-resistance-deviation",0};
        case 0x42D011:return GmMonitorCandidate{"heater-activation-duration",0};
        case 0x42D10F:return GmMonitorCandidate{"heater-current-feedback",0};
        case 0x42D224:return GmMonitorCandidate{"heater-feedback-sample-count",0};
        case 0x42D384:return GmMonitorCandidate{"heater-resistance-deviation",0};
        case 0x45D011:return GmMonitorCandidate{"heater-activation-duration",0};
        case 0x45D10F:return GmMonitorCandidate{"heater-current-feedback",0};
        case 0x45D224:return GmMonitorCandidate{"heater-feedback-sample-count",0};
        case 0x45D384:return GmMonitorCandidate{"heater-resistance-deviation",0};
        case 0x46D011:return GmMonitorCandidate{"heater-activation-duration",0};
        case 0x46D10F:return GmMonitorCandidate{"heater-current-feedback",0};
        case 0x46D224:return GmMonitorCandidate{"heater-feedback-sample-count",0};
        case 0x46D384:return GmMonitorCandidate{"heater-resistance-deviation",0};
        case 0x47D011:return GmMonitorCandidate{"heater-activation-duration",0};
        case 0x47D10F:return GmMonitorCandidate{"heater-current-feedback",0};
        case 0x47D224:return GmMonitorCandidate{"heater-feedback-sample-count",0};
        case 0x47D384:return GmMonitorCandidate{"heater-resistance-deviation",0};
        case 0x418114:return GmMonitorCandidate{"sensor-impedance",9};
        case 0x428114:return GmMonitorCandidate{"sensor-impedance",8};
        case 0x458114:return GmMonitorCandidate{"sensor-impedance",9};
        case 0x468114:return GmMonitorCandidate{"sensor-impedance",9};
        case 0x41D311:return GmMonitorCandidate{"heater-readiness-duration",0};
        case 0x41D496:return GmMonitorCandidate{"sensor-tip-temperature",0};
        case 0x45D311:return GmMonitorCandidate{"heater-readiness-duration",0};
        case 0x45D496:return GmMonitorCandidate{"sensor-tip-temperature",0};
        case 0x42D514:return GmMonitorCandidate{"heater-resistance-range",0};
        case 0x46D514:return GmMonitorCandidate{"heater-resistance-range",0};
        case 0x418516:return GmMonitorCandidate{"heater-temperature",0};
        case 0x418610:return GmMonitorCandidate{"pm-heater-duration",16};
        case 0x428610:return GmMonitorCandidate{"pm-heater-duration",16};
        case 0x438610:return GmMonitorCandidate{"pm-heater-duration",0};
        case 0x448610:return GmMonitorCandidate{"pm-heater-duration",16};
        case 0x41D424:return GmMonitorCandidate{"uego-heater-temperature-count",0};
        case 0x42D496:return GmMonitorCandidate{"uego-heater-temperature",16};
        case 0x44D313:return GmMonitorCandidate{"heater-resistance",16};
        case 0x41D924:return GmMonitorCandidate{"uego-heater-temperature-count",16};
        case 0x42D924:return GmMonitorCandidate{"uego-heater-temperature-count",16};
        case 0x43D924:return GmMonitorCandidate{"uego-heater-temperature-count",16};
        case 0x44D924:return GmMonitorCandidate{"uego-heater-temperature-count",16};
        case 0x41FA11:return GmMonitorCandidate{"pm-heater-regeneration-duration",16};
        case 0x42FA11:return GmMonitorCandidate{"pm-heater-regeneration-duration",16};
        case 0x43FA11:return GmMonitorCandidate{"pm-heater-regeneration-duration",16};
        case 0x44FA11:return GmMonitorCandidate{"pm-heater-regeneration-duration",16};
        case 0x43E011:return GmMonitorCandidate{"pm-heater-regeneration-duration",0};
        case 0x43E02F:return GmMonitorCandidate{"pm-regeneration-percentage",16};
        case 0x71E024:return GmMonitorCandidate{"secondary-air-test-count",0};
        case 0x71E1FD:return GmMonitorCandidate{"secondary-air-on-pressure-error",0};
        case 0x71E2FD:return GmMonitorCandidate{"secondary-air-closed-valve-pressure-error",0};
        case 0x71E3FD:return GmMonitorCandidate{"secondary-air-off-pressure-error",0};
        case 0x71E502:return GmMonitorCandidate{"secondary-air-pressure-variation",0};
        case 0x72E024:return GmMonitorCandidate{"secondary-air-test-count",0};
        case 0x72E1FD:return GmMonitorCandidate{"secondary-air-on-pressure-error",0};
        case 0x72E2FD:return GmMonitorCandidate{"secondary-air-closed-valve-pressure-error",0};
        case 0x72E3FD:return GmMonitorCandidate{"secondary-air-off-pressure-error",0};
        case 0x72E502:return GmMonitorCandidate{"secondary-air-pressure-variation",0};
        case 0x72E4FD:return GmMonitorCandidate{"secondary-air-interbank-pressure-difference",0};
        case 0x72E605:return GmMonitorCandidate{"secondary-air-interbank-variation-ratio",16};
        case 0x81909C:return GmMonitorCandidate{"cylinder1-injection-retard",21};
        case 0x81919C:return GmMonitorCandidate{"cylinder1-injection-advance",21};
        case 0x81929C:return GmMonitorCandidate{"cylinder2-injection-retard",21};
        case 0x81939C:return GmMonitorCandidate{"cylinder2-injection-advance",21};
        case 0x81949C:return GmMonitorCandidate{"cylinder3-injection-retard",21};
        case 0x81959C:return GmMonitorCandidate{"cylinder3-injection-advance",21};
        case 0x81969C:return GmMonitorCandidate{"cylinder4-injection-retard",21};
        case 0x81979C:return GmMonitorCandidate{"cylinder4-injection-advance",21};
        case 0x81989C:return GmMonitorCandidate{"cylinder5-injection-retard",21};
        case 0x81999C:return GmMonitorCandidate{"cylinder5-injection-advance",21};
        case 0x819A9C:return GmMonitorCandidate{"cylinder6-injection-retard",21};
        case 0x819B9C:return GmMonitorCandidate{"cylinder6-injection-advance",21};
        case 0x819C9C:return GmMonitorCandidate{"cylinder7-injection-retard",21};
        case 0x819D9C:return GmMonitorCandidate{"cylinder7-injection-advance",21};
        case 0x819E9C:return GmMonitorCandidate{"cylinder8-injection-retard",21};
        case 0x819F9C:return GmMonitorCandidate{"cylinder8-injection-advance",21};
        case 0x81A13C:return GmMonitorCandidate{"cylinder1-injection-advance-time",14};
        case 0x81A18F:return GmMonitorCandidate{"cylinder1-injection-advance-time",15};
        case 0x81D13C:return GmMonitorCandidate{"cylinder1-injection-retard-time",14};
        case 0x81D18F:return GmMonitorCandidate{"cylinder1-injection-retard-time",15};
        case 0x81C024:return GmMonitorCandidate{"cylinder1-injection-timing-count",20};
        case 0x81A23C:return GmMonitorCandidate{"cylinder2-injection-advance-time",14};
        case 0x81A28F:return GmMonitorCandidate{"cylinder2-injection-advance-time",15};
        case 0x81D23C:return GmMonitorCandidate{"cylinder2-injection-retard-time",14};
        case 0x81D28F:return GmMonitorCandidate{"cylinder2-injection-retard-time",15};
        case 0x81C124:return GmMonitorCandidate{"cylinder2-injection-timing-count",20};
        case 0x81A33C:return GmMonitorCandidate{"cylinder3-injection-advance-time",14};
        case 0x81A38F:return GmMonitorCandidate{"cylinder3-injection-advance-time",15};
        case 0x81D33C:return GmMonitorCandidate{"cylinder3-injection-retard-time",14};
        case 0x81D38F:return GmMonitorCandidate{"cylinder3-injection-retard-time",15};
        case 0x81C224:return GmMonitorCandidate{"cylinder3-injection-timing-count",20};
        case 0x81A43C:return GmMonitorCandidate{"cylinder4-injection-advance-time",14};
        case 0x81A48F:return GmMonitorCandidate{"cylinder4-injection-advance-time",15};
        case 0x81D43C:return GmMonitorCandidate{"cylinder4-injection-retard-time",14};
        case 0x81D48F:return GmMonitorCandidate{"cylinder4-injection-retard-time",15};
        case 0x81C324:return GmMonitorCandidate{"cylinder4-injection-timing-count",20};
        case 0x81A53C:return GmMonitorCandidate{"cylinder5-injection-advance-time",14};
        case 0x81A58F:return GmMonitorCandidate{"cylinder5-injection-advance-time",15};
        case 0x81D53C:return GmMonitorCandidate{"cylinder5-injection-retard-time",14};
        case 0x81D58F:return GmMonitorCandidate{"cylinder5-injection-retard-time",15};
        case 0x81C424:return GmMonitorCandidate{"cylinder5-injection-timing-count",20};
        case 0x81A63C:return GmMonitorCandidate{"cylinder6-injection-advance-time",14};
        case 0x81A68F:return GmMonitorCandidate{"cylinder6-injection-advance-time",15};
        case 0x81D63C:return GmMonitorCandidate{"cylinder6-injection-retard-time",14};
        case 0x81D68F:return GmMonitorCandidate{"cylinder6-injection-retard-time",15};
        case 0x81C524:return GmMonitorCandidate{"cylinder6-injection-timing-count",20};
        case 0x81A73C:return GmMonitorCandidate{"cylinder7-injection-advance-time",14};
        case 0x81A78F:return GmMonitorCandidate{"cylinder7-injection-advance-time",15};
        case 0x81D73C:return GmMonitorCandidate{"cylinder7-injection-retard-time",14};
        case 0x81D78F:return GmMonitorCandidate{"cylinder7-injection-retard-time",15};
        case 0x81C624:return GmMonitorCandidate{"cylinder7-injection-timing-count",20};
        case 0x81A83C:return GmMonitorCandidate{"cylinder8-injection-advance-time",14};
        case 0x81A88F:return GmMonitorCandidate{"cylinder8-injection-advance-time",15};
        case 0x81D83C:return GmMonitorCandidate{"cylinder8-injection-retard-time",14};
        case 0x81D88F:return GmMonitorCandidate{"cylinder8-injection-retard-time",15};
        case 0x81C724:return GmMonitorCandidate{"cylinder8-injection-timing-count",20};
        case 0x81B184:return GmMonitorCandidate{"fuel-imbalance-normal-ewma",16};
        case 0x81B284:return GmMonitorCandidate{"fuel-imbalance-optional-ewma",16};
        case 0x82B184:return GmMonitorCandidate{"fuel-imbalance-normal-ewma",16};
        case 0x82B284:return GmMonitorCandidate{"fuel-imbalance-optional-ewma",16};
        case 0x81E024:return GmMonitorCandidate{"fuel-ratio-max-deviation",15};
        case 0x81E083:return GmMonitorCandidate{"fuel-ratio-max-deviation",14};
        case 0x81E124:return GmMonitorCandidate{"fuel-ratio-min-deviation",15};
        case 0x81E183:return GmMonitorCandidate{"fuel-ratio-min-deviation",14};
        case 0x81F0FB:return GmMonitorCandidate{"rail-pressure-positive-deviation",16};
        case 0x81F1FB:return GmMonitorCandidate{"rail-pressure-negative-deviation",16};
        case 0x81F224:return GmMonitorCandidate{"fuel-regulator-1-pressure-low",16};
        case 0x81F324:return GmMonitorCandidate{"fuel-regulator-1-pressure-high",16};
        case 0x81F424:return GmMonitorCandidate{"fuel-regulator-2-pressure-low",16};
        case 0x81F524:return GmMonitorCandidate{"fuel-regulator-2-pressure-high",16};
        case 0x85B030:return GmMonitorCandidate{"turbo-vane-increasing-response",0};
        case 0x85B130:return GmMonitorCandidate{"turbo-vane-decreasing-response",0};
        case 0x85B205:return GmMonitorCandidate{"charge-cooler-efficiency",15};
        case 0x85B206:return GmMonitorCandidate{"charge-cooler-efficiency",14};
        case 0x85B324:return GmMonitorCandidate{"underboost-count",16};
        case 0x85B3FC:return GmMonitorCandidate{"underboost-pressure",0};
        case 0x85B424:return GmMonitorCandidate{"overboost-count",16};
        case 0x85B4FC:return GmMonitorCandidate{"overboost-pressure",0};
        case 0x85B5AF:return GmMonitorCandidate{"turbo-vane-low-position",0};
        case 0x85B6AF:return GmMonitorCandidate{"turbo-vane-high-position",0};
        case 0x85B717:return GmMonitorCandidate{"boost-increasing-response",0};
        case 0x85B817:return GmMonitorCandidate{"boost-decreasing-response",0};
        case 0x85B924:return GmMonitorCandidate{"excessive-boost-count",16};
        case 0x85BAFC:return GmMonitorCandidate{"engine-underboost",0};
        case 0x85BBFC:return GmMonitorCandidate{"engine-overboost",0};
        case 0x908039:return GmMonitorCandidate{"nox-trap-efficiency",16};
        case 0x989184:return GmMonitorCandidate{"def-quality",0};
        case 0x989203:return GmMonitorCandidate{"reductant-flow-low",0};
        case 0x989303:return GmMonitorCandidate{"reductant-flow-high",0};
        case 0x989417:return GmMonitorCandidate{"reductant-delivery-pressure",0};
        case 0x98942F:return GmMonitorCandidate{"reductant-delivery-percentage",16};
        case 0x9894FC:return GmMonitorCandidate{"reductant-delivery-signed-pressure",16};
        case 0x989584:return GmMonitorCandidate{"scr-catalyst-2",17};
        case 0x989624:return GmMonitorCandidate{"reductant-authority-count",18};
        case 0x989806:return GmMonitorCandidate{"reductant-compensation-1",21};
        case 0x989906:return GmMonitorCandidate{"reductant-compensation-2",21};
        case 0x989A84:return GmMonitorCandidate{"nox-catalyst-regeneration-efficiency",0};
        case 0xA5A524:return GmMonitorCandidate{"cylinder4-misfire-ewma-oem",0};
        case 0xA6A524:return GmMonitorCandidate{"cylinder5-misfire-ewma-oem",0};
        case 0xA7A524:return GmMonitorCandidate{"cylinder6-misfire-ewma-oem",0};
        case 0xA8A524:return GmMonitorCandidate{"cylinder7-misfire-ewma-oem",0};
        case 0xA9A524:return GmMonitorCandidate{"cylinder8-misfire-ewma-oem",0};
        case 0xAA0B24:return GmMonitorCandidate{"cylinder9-misfire-ewma-calculated",16};
        case 0xAA0C24:return GmMonitorCandidate{"cylinder9-misfire-cycle-count-calculated",16};
        case 0xAB0B24:return GmMonitorCandidate{"cylinder10-misfire-ewma-calculated",16};
        case 0xAB0C24:return GmMonitorCandidate{"cylinder10-misfire-cycle-count-calculated",16};
        case 0xAC0B24:return GmMonitorCandidate{"cylinder11-misfire-ewma-calculated",16};
        case 0xAC0C24:return GmMonitorCandidate{"cylinder11-misfire-cycle-count-calculated",16};
        case 0xAD0B24:return GmMonitorCandidate{"cylinder12-misfire-ewma-calculated",16};
        case 0xAD0C24:return GmMonitorCandidate{"cylinder12-misfire-cycle-count-calculated",16};
        case 0x989084:return GmMonitorCandidate{"scr-nox-efficiency-variant-unresolved",0};
        case 0x989784:return GmMonitorCandidate{"scr-nox-bank1-variant-unresolved",19};
        case 0xA20B24:return GmMonitorCandidate{"cylinder1-misfire-ewma-variant-unresolved",0};
        case 0xA20C24:return GmMonitorCandidate{"cylinder1-misfire-cycle-count-variant-unresolved",0};
        case 0xA30B24:return GmMonitorCandidate{"cylinder2-misfire-ewma-variant-unresolved",0};
        case 0xA30C24:return GmMonitorCandidate{"cylinder2-misfire-cycle-count-variant-unresolved",0};
        case 0xA40B24:return GmMonitorCandidate{"cylinder3-misfire-ewma-variant-unresolved",0};
        case 0xA40C24:return GmMonitorCandidate{"cylinder3-misfire-cycle-count-variant-unresolved",0};
        case 0xA50B24:return GmMonitorCandidate{"cylinder4-misfire-ewma-variant-unresolved",0};
        case 0xA50C24:return GmMonitorCandidate{"cylinder4-misfire-cycle-count-variant-unresolved",0};
        case 0xA60B24:return GmMonitorCandidate{"cylinder5-misfire-ewma-variant-unresolved",0};
        case 0xA60C24:return GmMonitorCandidate{"cylinder5-misfire-cycle-count-variant-unresolved",0};
        case 0xA70B24:return GmMonitorCandidate{"cylinder6-misfire-ewma-variant-unresolved",0};
        case 0xA70C24:return GmMonitorCandidate{"cylinder6-misfire-cycle-count-variant-unresolved",0};
        case 0xA80B24:return GmMonitorCandidate{"cylinder7-misfire-ewma-variant-unresolved",0};
        case 0xA80C24:return GmMonitorCandidate{"cylinder7-misfire-cycle-count-variant-unresolved",0};
        case 0xA90B24:return GmMonitorCandidate{"cylinder8-misfire-ewma-variant-unresolved",0};
        case 0xA90C24:return GmMonitorCandidate{"cylinder8-misfire-cycle-count-variant-unresolved",0};
        case 0xB2E024:return GmMonitorCandidate{"dpf-post-injection-temperature-low-count",0};
        case 0xB2E124:return GmMonitorCandidate{"dpf-post-injection-temperature-high-count",0};
        case 0xB2E224:return GmMonitorCandidate{"dpf-hci-injection-temperature-low-count",0};
        case 0xB2E324:return GmMonitorCandidate{"dpf-hci-injection-temperature-high-count",0};
        case 0xB2E424:return GmMonitorCandidate{"dpf-after-injection-temperature-low-count",0};
        case 0xB2E524:return GmMonitorCandidate{"dpf-after-injection-temperature-high-count",0};
        case 0xB2F004:return GmMonitorCandidate{"dpf-efficiency-normalized",16};
        case 0xB2F017:return GmMonitorCandidate{"dpf-efficiency-pressure",0};
        case 0xB2F120:return GmMonitorCandidate{"dpf-regeneration-frequency-ratio",15};
        case 0xB2F136:return GmMonitorCandidate{"dpf-regeneration-frequency-mass",14};
        case 0xB2F296:return GmMonitorCandidate{"dpf-injector-regeneration-temperature-low",0};
        case 0xB2F396:return GmMonitorCandidate{"dpf-injector-regeneration-temperature-high",0};
        case 0xB2F496:return GmMonitorCandidate{"dpf-stage1-regeneration-temperature-low",0};
        case 0xB2F596:return GmMonitorCandidate{"dpf-stage1-regeneration-temperature-high",0};
        case 0xB2F606:return GmMonitorCandidate{"dpf-efficiency-monitor-ratio",16};
        case 0xB2F683:return GmMonitorCandidate{"dpf-efficiency-monitor-signed",0};
        case 0xB2F724:return GmMonitorCandidate{"dpf-nonfunctional-count",0};
        case 0xB2F817:return GmMonitorCandidate{"dpf-differential-pressure-high",16};
        case 0xB2F981:return GmMonitorCandidate{"dpf-bank1-substrate-missing",21};
        case 0xB2FA83:return GmMonitorCandidate{"dpf-bank1-substrate-degraded",21};
        case 0xB3F981:return GmMonitorCandidate{"dpf-bank2-substrate-missing",21};
        case 0xB3FA83:return GmMonitorCandidate{"dpf-bank2-substrate-degraded",21};
        default:return std::nullopt;
    }
}
std::optional<MonitorAvailability> decode_mode06_availability(
    std::span<const std::uint8_t> request,std::span<const std::uint8_t> response){
    if(request.size()!=2||request[0]!=0x06||request[1]%0x20!=0||
       request[1]>0xe0||response.size()!=6||response[0]!=0x46||
       response[1]!=request[1])return std::nullopt;
    MonitorAvailability result{};
    result.base_mid=request[1];
    result.monitor_ids.reserve(32);
    for(unsigned bit=0;bit<32;++bit){
        if(!(response[2+bit/8]&(0x80u>>(bit%8))))continue;
        const unsigned mid=static_cast<unsigned>(request[1])+bit+1;
        if(mid>255)return std::nullopt;
        result.monitor_ids.push_back(static_cast<std::uint8_t>(mid));
    }
    result.next_page_advertised=request[1]<0xe0&&
        std::find(result.monitor_ids.begin(),result.monitor_ids.end(),
            static_cast<std::uint8_t>(request[1]+0x20))!=result.monitor_ids.end();
    return result;
}
}
static uint16_t be16(const uint8_t *p) {
    return (uint16_t)(((uint16_t)p[0]<<8)|p[1]);
}
size_t j1979_monitor_count(const uint8_t request[2],
                           const uint8_t *response,size_t length) {
    // Match the historic classic ISO-TP projection; larger payloads are
    // outside this contract and must not produce a partial monitor report.
    constexpr size_t maximum_response_bytes=4095;
    if (!request || !response || request[0]!=6 || request[1]%32u==0 ||
        length<10 || length>maximum_response_bytes || (length-1u)%9u!=0 ||
        response[0]!=0x46) return 0;
    for (size_t i=1;i<length;i+=9)
        if (response[i]!=request[1]) return 0;
    return (length-1u)/9u;
}
size_t j1979_monitor_selected_count(const uint8_t request[2],
                           const uint8_t *response,size_t length) {
    const auto count=j1979_monitor_count(request,response,length);
    // At most 454 records; compare encoded fields, never floating point.
    for(size_t i=0;i<count;++i){
        const auto* a=response+1+9*i;
        for(size_t j=0;j<i;++j){
            const auto* b=response+1+9*j;
            if(a[1]==b[1]&&a[2]==b[2]&&!std::equal(a+3,a+9,b+3))return 0;
        }
    }
    return count;
}
bool j1979_monitor_decode(const uint8_t request[2],const uint8_t *response,
                          size_t length,size_t index,j1979_monitor_record *out) {
    if (!out) return false;
    *out = {};
    const size_t count=j1979_monitor_count(request,response,length);
    if (!count || index>=count) return false;
    const std::span<const uint8_t> bytes{response,length};
    const std::span<const uint8_t> entry=bytes.subspan(1u+9u*index,9u);
    const uint8_t *p=entry.data();
    out->monitor_id=p[0];
    out->test_id=p[1];
    out->scaling_id=p[2];
    out->encoded_value=be16(p+3);
    out->encoded_minimum=be16(p+5);
    out->encoded_maximum=be16(p+7);
    /* Unknown or reserved scaling stays visible as raw numbers, never
     * upgraded to a measurement or a diagnostic PASS/FAIL verdict.
     */
    j1979_monitor_record projection{};
    if (j1979_monitor_scale(out->scaling_id,out->encoded_value,
                           out->encoded_minimum,out->encoded_maximum,&projection)) {
        out->scaled=projection.scaled;
        out->unit=projection.unit;
        out->value=projection.value;
        out->minimum=projection.minimum;
        out->maximum=projection.maximum;
        out->relation=projection.relation;
    }
    return true;
}
