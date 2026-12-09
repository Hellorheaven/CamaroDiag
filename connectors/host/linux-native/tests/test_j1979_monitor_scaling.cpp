// Native C++20 regression fixture for CAN Mode 06.
#include "j1979_monitor_scaling.h"
#include "j1979_monitor_availability.hpp"
#include <assert.h>
#include <stdio.h>
#include <cstring>
#include <array>
#include <algorithm>
#include <cmath>
#include <span>
#include <vector>
/* Synthetic engineering projection: no conclusion about monitor completion. */
int main(void) {
    for(unsigned mid=1;mid<=255;++mid){
        if(mid%32==0)continue;
        for(unsigned tid=0;tid<=255;++tid)for(unsigned uasid:{0x0au,0x10u,0x24u,0xffu}){
            const bool match=(mid<=16&&
                ((((tid>=1&&tid<=4)||tid==7||tid==8)&&uasid==0x0a)||
                    ((tid==5||tid==6||tid==9||tid==10)&&uasid==0x10)))||
                (mid>=0xa2&&mid<=0xad&&(tid==11||tid==12)&&uasid==0x24);
            const char* expected=tid>=1&&tid<=12?(match?"STANDARD_MATCHED":"STANDARD_UNMATCHED"):
                tid>=0x80&&tid<=0xfe?"MANUFACTURER_DEFINED":"RESERVED";
            assert(!strcmp(cd::j1979::test_identity_2011(mid,tid,uasid),expected));
        }
    }
    for(unsigned mid:{0u,32u,256u})
        assert(!strcmp(cd::j1979::test_identity_2011(mid,1,0x0a),"INVALID"));
    assert(!strcmp(cd::j1979::test_identity_2011(1,256,0x0a),"INVALID"));
    assert(!strcmp(cd::j1979::test_identity_2011(1,1,256),"INVALID"));
    unsigned additional=0;
    for(unsigned id=0;id<256;++id){
        j1979_monitor_record extra{},historic{};
        if(j1979_monitor_scale_additional_2011(static_cast<uint8_t>(id),1,0,2,&extra)){
            ++additional;
            assert(!j1979_monitor_scale(static_cast<uint8_t>(id),1,0,2,&historic));
        }
    }
    assert(additional==13);
    j1979_monitor_record extra{};
    assert(j1979_monitor_scale_additional_2011(0x3c,60000,0,65535,&extra));
    assert(!strcmp(extra.unit,"us")&&std::abs(extra.value-6000)<0.000001);
    assert(j1979_monitor_scale_additional_2011(0xfc,65535,32768,32767,&extra));
    assert(!strcmp(extra.unit,"kPa")&&std::abs(extra.value+0.01)<0.000001&&
        std::abs(extra.minimum+327.68)<0.000001&&extra.relation==J1979_MONITOR_WITHIN);
    assert(!j1979_monitor_scale_additional_2011(0xff,1,0,2,&extra));
    assert(!extra.scaled);
    using cd::j1979::gm_monitor_candidate;
    unsigned note_index=0;
    for(const auto& item:std::array{
        cd::j1979::GmMonitorNote{"2004_CADILLAC_XLR_SRX_4.6_VIN_A","ALTERNATIVE_TID"},
        cd::j1979::GmMonitorNote{"2004_CADILLAC_XLR_SRX_4.6_VIN_A","TEST_UNSUPPORTED_VALUES_INVALID"},
        cd::j1979::GmMonitorNote{"2005_EQUINOX_3.4_F_MALIBU_GRAND_AM_3.5_8","LIMITS_AND_VALUE_DIVIDE_1000"},
        cd::j1979::GmMonitorNote{"2005_EQUINOX_3.4_F_MALIBU_GRAND_AM_3.5_8","VALUE_MULTIPLY_10"},
        cd::j1979::GmMonitorNote{"2007_BUICK_LUCERNE_3.8_VIN_2","TABLE_C6_NOTE_TEXT_6C_MISMATCH_REVIEW_DTC_P0446"},
        cd::j1979::GmMonitorNote{"2006_LUCERNE_4.6_Y_DTS_4.6_Y_OR_9","LIMITS_AND_VALUE_MULTIPLY_4_CLAMP_KPA"},
        cd::j1979::GmMonitorNote{"2007_SOLSTICE_SKY_2.0_VIN_X","CYLINDER_MAPPING_A3_3_A4_4_A5_2"},
        cd::j1979::GmMonitorNote{"2010_LISTED_GM_2.0_OR_3.6_VIN_X","EQUALITY_MAY_BE_FAILURE"},
        cd::j1979::GmMonitorNote{"2010_LISTED_GM_3.6_VIN_X","EQUALITY_MAY_BE_FAILURE"},
        cd::j1979::GmMonitorNote{"2011_CRUZE_1.8_VIN_H","VALUES_MAY_BE_UNAVAILABLE"},
        cd::j1979::GmMonitorNote{"2011_CRUZE_1.8_VIN_H","TEST_UNSUPPORTED_VALUES_INVALID"},
        cd::j1979::GmMonitorNote{"EXACT_3A_C0_31_RESPONSE","EQUALITY_MAY_BE_FAILURE"},
        cd::j1979::GmMonitorNote{"HYBRID_ELECTRIC_THROUGH_2013","VARIANT_SCOPE"},
        cd::j1979::GmMonitorNote{"THROUGH_2016_EXCEPT_2016_COLORADO_CANYON_LKH_LWN","VARIANT_SCOPE"},
        cd::j1979::GmMonitorNote{"2016_COLORADO_CANYON_LKH_LWN","VARIANT_SCOPE"},
        cd::j1979::GmMonitorNote{"2017_AND_LATER","VARIANT_SCOPE"},
        cd::j1979::GmMonitorNote{"2018_AND_LATER","VARIANT_SCOPE"},
        cd::j1979::GmMonitorNote{"2019_AND_LATER","VARIANT_SCOPE"},
        cd::j1979::GmMonitorNote{"2020_AND_LATER","VARIANT_SCOPE"},
        cd::j1979::GmMonitorNote{"2021_AND_LATER","VARIANT_SCOPE"},
        cd::j1979::GmMonitorNote{"2022_AND_LATER","VARIANT_SCOPE"},
    }){
        const auto note=cd::j1979::gm_monitor_note(++note_index);
        assert(note&&note->scope==item.scope&&note->effect==item.effect);
    }
    for(unsigned n:{0u,22u,255u})assert(!cd::j1979::gm_monitor_note(n));
    for(unsigned mid:{0x39u,0x3du}){
        const unsigned tid=mid==0x39?0x3b:0x6c;
        const auto warning=cd::j1979::gm_pair_warning(mid,tid);
        assert(warning&&warning->footnote==(mid==0x39?2u:5u));
        assert(warning->issue==(mid==0x39?"UASID_NOT_PUBLISHED":"NOTE_TID_MISMATCH"));
        for(unsigned id=0;id<256;++id)
            assert(!gm_monitor_candidate(mid,tid,id));
    }
    assert(!cd::j1979::gm_pair_warning(0x39,0x3a));
    assert(!cd::j1979::gm_pair_warning(0x3d,0xc6));
    assert(!cd::j1979::gm_pair_warning(0x139,0x3b));
    const auto exact_vent=gm_monitor_candidate(0x3d,0xc6,0x11);
    assert(exact_vent&&exact_vent->footnote==5);
    const auto equality=gm_monitor_candidate(0x3a,0xc0,0x31);
    assert(equality&&equality->footnote==12);
    j1979_monitor_record equality_value{};
    assert(j1979_monitor_scale(0x31,100,0,100,&equality_value)&&equality_value.relation==J1979_MONITOR_WITHIN);
    struct StandardLambdaReference {unsigned id;std::string_view key;};
    for(const auto& item:std::array{
        StandardLambdaReference{0x01010A,"lambda-rich-to-lean-threshold"},
        StandardLambdaReference{0x01020A,"lambda-lean-to-rich-threshold"},
        StandardLambdaReference{0x01030A,"lambda-switch-low-voltage"},
        StandardLambdaReference{0x01040A,"lambda-switch-high-voltage"},
        StandardLambdaReference{0x010510,"lambda-rich-to-lean-switch-time"},
        StandardLambdaReference{0x010610,"lambda-lean-to-rich-switch-time"},
        StandardLambdaReference{0x01070A,"lambda-cycle-min-voltage"},
        StandardLambdaReference{0x01080A,"lambda-cycle-max-voltage"},
        StandardLambdaReference{0x010A10,"lambda-sensor-period"},
        StandardLambdaReference{0x05010A,"lambda-rich-to-lean-threshold"},
        StandardLambdaReference{0x05020A,"lambda-lean-to-rich-threshold"},
        StandardLambdaReference{0x05030A,"lambda-switch-low-voltage"},
        StandardLambdaReference{0x05040A,"lambda-switch-high-voltage"},
        StandardLambdaReference{0x050510,"lambda-rich-to-lean-switch-time"},
        StandardLambdaReference{0x050610,"lambda-lean-to-rich-switch-time"},
        StandardLambdaReference{0x05070A,"lambda-cycle-min-voltage"},
        StandardLambdaReference{0x05080A,"lambda-cycle-max-voltage"},
        StandardLambdaReference{0x050A10,"lambda-sensor-period"},
        StandardLambdaReference{0x020510,"post-catalyst-rich-to-lean-gradient-time"},
        StandardLambdaReference{0x02070A,"lambda-cycle-min-voltage"},
        StandardLambdaReference{0x02080A,"lambda-cycle-max-voltage"},
        StandardLambdaReference{0x060510,"post-catalyst-rich-to-lean-gradient-time"},
        StandardLambdaReference{0x06070A,"lambda-cycle-min-voltage"},
        StandardLambdaReference{0x06080A,"lambda-cycle-max-voltage"},
    }){
        const auto mid=item.id>>16,tid=(item.id>>8)&255,uasid=item.id&255;
        const auto candidate=gm_monitor_candidate(mid,tid,uasid);
        assert(candidate&&candidate->key==item.key&&!candidate->footnote);
        assert(!gm_monitor_candidate(mid,tid,0xff));
        assert(cd::j1979::test_key(mid,tid,uasid));
    }
    assert(!gm_monitor_candidate(3,1,0x0a)&&!gm_monitor_candidate(2,6,0x10));
    assert(cd::j1979::test_key(2,5,0x10)=="rich-lean-time");
    const auto vvt=gm_monitor_candidate(0x35,0x9e,0x9c);
    assert(vvt&&vvt->key=="vvt-intake-angle-error"&&vvt->footnote==8);
    const auto bank2=gm_monitor_candidate(0x36,0x9e,0x9c);
    assert(bank2&&bank2->footnote==9);
    const auto later=gm_monitor_candidate(0x22,0xa1,1);
    assert(later&&later->footnote==16);
    const auto lambda=gm_monitor_candidate(1,0x83,5);
    const auto threshold=gm_monitor_candidate(1,0x83,0x0a);
    assert(lambda&&lambda->key=="lambda-dynamic-response");
    assert(threshold&&threshold->key=="lambda-half-period-low-threshold");
    const auto evap=gm_monitor_candidate(0x3a,0xc0,0x3f);
    assert(evap&&evap->key=="evap-weak-vacuum-volume");
    assert(!gm_monitor_candidate(0x35,0x9e,0x24));
    assert(!gm_monitor_candidate(0x37,0x9e,0x9c));
    assert(!gm_monitor_candidate(0x135,0x9e,0x9c));
    assert(!gm_monitor_candidate(0x31,0xae,0x23));
    assert(!cd::j1979::test_key(0x35,0x9e,0x9c));
    const auto vent_pressure=gm_monitor_candidate(0x3d,0xc7,0xfd);
    const auto vent_volume=gm_monitor_candidate(0x3d,0xc7,0x31);
    assert(vent_pressure&&vent_pressure->key=="vent-restriction-pressure");
    assert(vent_volume&&vent_volume->key=="vent-restriction-volume");
    const auto vent_note=gm_monitor_candidate(0x3d,0xc6,0x11);
    assert(vent_note&&vent_note->footnote==5);
    const auto pump_note=gm_monitor_candidate(0x3d,0xf1,0x20);
    assert(pump_note&&pump_note->footnote==16);
    const auto resistance=gm_monitor_candidate(0x45,0xd3,0x84);
    const auto readiness=gm_monitor_candidate(0x45,0xd3,0x11);
    assert(resistance&&resistance->key=="heater-resistance-deviation");
    assert(readiness&&readiness->key=="heater-readiness-duration");
    const auto impedance=gm_monitor_candidate(0x42,0x81,0x14);
    assert(impedance&&impedance->footnote==8);
    const auto air=gm_monitor_candidate(0x72,0xe4,0xfd);
    assert(air&&air->key=="secondary-air-interbank-pressure-difference");
    const auto injection=gm_monitor_candidate(0x81,0x90,0x9c);
    assert(injection&&injection->footnote==21);
    assert(!gm_monitor_candidate(0x71,0xe4,0xfd));
    assert(!gm_monitor_candidate(0x48,0xd3,0x84));
    assert(!gm_monitor_candidate(0x3d,0xc7,0x32));
    for(unsigned cyl=1;cyl<=8;++cyl){
        const auto retard=gm_monitor_candidate(0x81,0x90+(cyl-1)*2,0x9c);
        const auto advance=gm_monitor_candidate(0x81,0x91+(cyl-1)*2,0x9c);
        assert(retard&&retard->key=="cylinder"+std::to_string(cyl)+"-injection-retard");
        assert(advance&&advance->key=="cylinder"+std::to_string(cyl)+"-injection-advance");
        const auto time=gm_monitor_candidate(0x81,0xa0+cyl,0x3c);
        const auto signed_time=gm_monitor_candidate(0x81,0xd0+cyl,0x8f);
        const auto count=gm_monitor_candidate(0x81,0xbf+cyl,0x24);
        assert(time&&time->footnote==14);
        assert(signed_time&&signed_time->footnote==15);
        assert(count&&count->footnote==20);
    }
    const auto rail=gm_monitor_candidate(0x81,0xf1,0xfb);
    assert(rail&&rail->key=="rail-pressure-negative-deviation");
    const auto boost_count=gm_monitor_candidate(0x85,0xb3,0x24);
    const auto boost_pressure=gm_monitor_candidate(0x85,0xb3,0xfc);
    assert(boost_count&&boost_count->key=="underboost-count");
    assert(boost_pressure&&boost_pressure->key=="underboost-pressure");
    const auto scr=gm_monitor_candidate(0x98,0x95,0x84);
    assert(scr&&scr->footnote==17);
    assert(!gm_monitor_candidate(0x81,0xa9,0x3c));
    assert(!gm_monitor_candidate(0x85,0xb3,0xfb));
    assert(!gm_monitor_candidate(0x98,0x90,0x83));
    assert(!gm_monitor_candidate(0x98,0x97,0x83));
    assert(!gm_monitor_candidate(0xa2,0x0b,0x23));
    struct AdditionalSensorExpected {unsigned id;std::string_view key;unsigned note;};
    const AdditionalSensorExpected additional_sensor_expected[]{
        {0x038016,"pm-temperature-plausibility",0},
        {0x038124,"pm-temperature-performance-count",0},
        {0x038241,"pm-shunt-current",0},
        {0x038341,"pm-regeneration-electrode-current",0},
        {0x038404,"pm-regeneration-electrode-difference",0},
        {0x03850C,"pm-protection-tube-voltage",0},
        {0x038724,"pm-sensitivity-count",0},
        {0x038941,"pm-circuit-low-current",21},
        {0x038A24,"post-catalyst-open-test",0},
        {0x038B0A,"post-catalyst-rich-test",0},
        {0x038C0A,"post-catalyst-lean-test",0},
        {0x03910A,"post-catalyst-initial-rich-to-lean-delay",0},
        {0x03920A,"post-catalyst-initial-lean-to-rich-delay",0},
        {0x039303,"post-catalyst-slow-rich-to-lean",0},
        {0x039403,"post-catalyst-slow-lean-to-rich",0},
        {0x039583,"pm-protection-tube-signed-performance",21},
        {0x039641,"pm-processor-current",21},
        {0x03D024,"lambda-overrun-plausibility-count",16},
        {0x03D124,"lambda-dynamic-signal-count",16},
        {0x03D210,"nox-high-to-low-time",16},
        {0x03D424,"nox-signal-debounce-count",16},
        {0x03D5AF,"nox-signal-ewma",16},
        {0x03D5B0,"nox-signal-ewma",16},
        {0x03D601,"nox-performance",16},
        {0x03D624,"nox-high-to-low-count",16},
        {0x03E090,"lambda-sensor1-increasing-signed-time",16},
        {0x03E010,"lambda-increasing-low-time",16},
        {0x03E0AF,"nox-self-diagnostic-signed",16},
        {0x03E110,"lambda-increasing-high-time",16},
        {0x03E210,"lambda-decreasing-low-time",16},
        {0x03E281,"nox-self-diagnostic-abort",16},
        {0x03E290,"lambda-sensor1-decreasing-signed-time",16},
        {0x03E320,"lambda-decreasing-high-ratio",16},
        {0x03E610,"nox-low-to-high-delay",16},
        {0x03E720,"nox-low-to-high-ratio",16},
        {0x03E824,"oxygen-overrun-plausibility-count",17},
        {0x03E8B0,"oxygen-overrun-plausibility-percent",16},
        {0x03E924,"oxygen-load-plausibility-count",17},
        {0x03E9B0,"oxygen-load-plausibility-percent",16},
        {0x03ED24,"oxygen-overrun-plausibility-count",17},
        {0x03EDB0,"oxygen-overrun-plausibility-percent",16},
        {0x03EE24,"oxygen-load-plausibility-count",17},
        {0x03EEB0,"oxygen-load-plausibility-percent",16},
        {0x03EF20,"nox-self-diagnostic-ratio",16},
        {0x03F010,"lambda-increasing-low-time",16},
        {0x03F090,"lambda-sensor2-increasing-signed-time",16},
        {0x03F110,"lambda-increasing-high-time",16},
        {0x03F210,"lambda-decreasing-low-time",16},
        {0x03F290,"lambda-sensor2-decreasing-signed-time",16},
        {0x03F320,"lambda-decreasing-high-ratio",16},
        {0x03F482,"nox-sensor1-min-offset",16},
        {0x03F582,"nox-sensor2-min-offset",16},
        {0x03F604,"nox-sensor2-slow-response",16},
        {0x03F782,"nox-sensor3-min-offset",16},
        {0x03F820,"nox-sensor3-self-diagnostic-ratio",16},
        {0x03F92F,"pm-sensitivity-percent",16},
        {0x03F990,"lambda-sensor3-increasing-time",16},
        {0x03FA90,"lambda-sensor3-decreasing-time",16},
        {0x03FB24,"oxygen-sensor3-overrun-count",17},
        {0x03FBB0,"oxygen-sensor3-overrun-percent",16},
        {0x03FC24,"oxygen-sensor3-load-count",17},
        {0x03FCB0,"oxygen-sensor3-load-percent",16},
        {0x03FD41,"pm-shunt-current",16},
        {0x03FE2F,"pm-protection-tube-integrated-voltage-percent",16},
        {0x048016,"pm-temperature-plausibility",16},
        {0x048124,"pm-temperature-performance-count",16},
        {0x048241,"pm-shunt-current",16},
        {0x048341,"pm-regeneration-electrode-current",16},
        {0x048404,"pm-regeneration-electrode-difference",16},
        {0x04850C,"pm-protection-tube-voltage",16},
        {0x048941,"pm-circuit-low-current",21},
        {0x048724,"pm-sensitivity-count",16},
        {0x049583,"pm-protection-tube-signed-performance",21},
        {0x049641,"pm-processor-current",21},
        {0x04D024,"lambda-overrun-plausibility-count",16},
        {0x04D124,"lambda-dynamic-signal-count",16},
        {0x04D210,"nox-high-to-low-time",16},
        {0x04D424,"nox-signal-debounce-count",16},
        {0x04D5AF,"nox-signal-ewma",16},
        {0x04D5B0,"nox-signal-ewma",16},
        {0x04D624,"nox-high-to-low-count",16},
        {0x04E010,"lambda-increasing-low-time",16},
        {0x04E090,"lambda-sensor1-increasing-signed-time",16},
        {0x04E110,"lambda-increasing-high-time",16},
        {0x04E210,"lambda-decreasing-low-time",16},
        {0x04E290,"lambda-sensor1-decreasing-signed-time",16},
        {0x04E320,"lambda-decreasing-high-ratio",16},
        {0x04E610,"nox-low-to-high-delay",16},
        {0x04E720,"nox-low-to-high-ratio",16},
        {0x04E824,"oxygen-overrun-plausibility-count",17},
        {0x04E8B0,"oxygen-overrun-plausibility-percent",16},
        {0x04E924,"oxygen-load-plausibility-count",17},
        {0x04E9B0,"oxygen-load-plausibility-percent",16},
        {0x04ED24,"oxygen-overrun-plausibility-count",17},
        {0x04EDB0,"oxygen-overrun-plausibility-percent",16},
        {0x04EE24,"oxygen-load-plausibility-count",17},
        {0x04EEB0,"oxygen-load-plausibility-percent",16},
        {0x04EF20,"nox-self-diagnostic-ratio",16},
        {0x04F010,"lambda-increasing-low-time",16},
        {0x04F090,"lambda-sensor2-increasing-signed-time",16},
        {0x04F110,"lambda-increasing-high-time",16},
        {0x04F210,"lambda-decreasing-low-time",16},
        {0x04F290,"lambda-sensor2-decreasing-signed-time",16},
        {0x04F320,"lambda-decreasing-high-ratio",16},
        {0x04F482,"nox-sensor1-min-offset",16},
        {0x04F582,"nox-sensor2-min-offset",16},
        {0x04F604,"nox-sensor2-slow-response",16},
        {0x04F782,"nox-sensor3-min-offset",16},
        {0x04F820,"nox-sensor3-self-diagnostic-ratio",16},
        {0x04F990,"lambda-sensor3-increasing-time",16},
        {0x04FA90,"lambda-sensor3-decreasing-time",16},
        {0x04FB24,"oxygen-sensor4-overrun-count",17},
        {0x04FBB0,"oxygen-sensor3-overrun-percent",16},
        {0x04FC24,"oxygen-sensor4-load-count",17},
        {0x04FCB0,"oxygen-sensor3-load-percent",16},
        {0x078A24,"post-catalyst-open-test",0},
        {0x078B0A,"post-catalyst-rich-test",0},
        {0x078C0A,"post-catalyst-lean-test",0},
        {0x07910A,"post-catalyst-initial-rich-to-lean-delay",0},
        {0x07920A,"post-catalyst-initial-lean-to-rich-delay",0},
        {0x079303,"post-catalyst-slow-rich-to-lean",0},
        {0x079403,"post-catalyst-slow-lean-to-rich",0},
        {0x21A206,"oxidation-catalyst-passive-efficiency",0},
        {0x21A239,"oxidation-catalyst-passive-efficiency",16},
        {0x21A384,"main-catalyst-efficiency",16},
        {0x21A484,"pre-catalyst-efficiency",16},
        {0x21A511,"doc2-dpf-regeneration-efficiency",16},
        {0x21A684,"nox-no2-feed-gas-monitor",18},
        {0x21A783,"catalyst-system-low-efficiency",20},
        {0x31A02F,"egr-slow-increasing-flow",15},
        {0x31A082,"egr-slow-increasing-flow",14},
        {0x31A12F,"egr-slow-decreasing-flow",15},
        {0x31A182,"egr-slow-decreasing-flow",14},
        {0x31A205,"egr-cooler-efficiency",16},
        {0x31A206,"egr-cooler-efficiency",0},
        {0x31A382,"egr-excessive-flow",0},
        {0x31A482,"egr-insufficient-flow",0},
        {0x31A52F,"egr-b-slow-increasing-flow",16},
        {0x31A62F,"egr-b-slow-decreasing-flow",16},
        {0x31A705,"egr-low-pressure-cooler-efficiency",0},
        {0x31A8FD,"egrf-deceleration-service-test",0},
        {0x31A9FD,"egrf-quick-test",6},
        {0x31AA24,"oxygen-positive-rationality-count",0},
        {0x31AB24,"oxygen-negative-rationality-count",0},
        {0x31AC24,"throttle-airflow-positive-deviation",0},
        {0x31AD24,"throttle-airflow-negative-deviation",0},
        {0x31B024,"egr-low-pressure-insufficient-flow",17},
        {0x31B182,"egr-high-pressure-model-insufficient-flow",19},
        {0x31B282,"egr-low-pressure-model-insufficient-flow",19},
        {0x31B382,"egr-high-pressure-model-excessive-flow",19},
        {0x31B482,"egr-low-pressure-model-excessive-flow",19},
        {0x35B2AF,"vvlr-oil-valve1-stuck-high",16},
        {0x35B3AF,"vvlr-oil-valve1-stuck-low",16},
        {0x35B4AF,"vvlr-oil-valve2-stuck-high",16},
        {0x35B5AF,"vvlr-oil-valve2-stuck-low",16},
        {0x35C024,"sliding-cam-a-actuator-a-profile-performance",16},
        {0x35C124,"sliding-cam-a-actuator-b-profile-performance",16},
        {0x35C224,"sliding-cam-a-actuator-c-profile-performance",16},
        {0x35C324,"sliding-cam-a-actuator-d-profile-performance",16},
        {0x35C424,"sliding-cam-a-actuator-e-profile-performance",16},
        {0x35C524,"sliding-cam-a-actuator-f-profile-performance",16},
        {0x35C624,"sliding-cam-a-actuator-g-profile-performance",16},
        {0x35C724,"sliding-cam-a-actuator-h-profile-performance",16},
        {0x35CA24,"sliding-cam-a-position-sensor-a-performance",16},
        {0x35CB24,"sliding-cam-a-position-sensor-b-performance",16},
        {0x35CC24,"sliding-cam-a-position-sensor-c-performance",16},
        {0x35CD24,"sliding-cam-a-position-sensor-d-performance",16},
        {0x35CE24,"sliding-cam-a-position-sensor-e-performance",16},
        {0x35CF24,"sliding-cam-a-position-sensor-f-performance",16},
        {0x35D024,"sliding-cam-a-sleeve-sensor-a-performance",16},
        {0x35D124,"sliding-cam-a-sleeve-sensor-b-performance",16},
        {0x35D224,"sliding-cam-a-actuator-a-pin-stuck",16},
        {0x35D324,"sliding-cam-a-actuator-b-pin-stuck",16},
        {0x35D424,"sliding-cam-a-actuator-c-pin-stuck",16},
        {0x35D524,"sliding-cam-a-actuator-d-pin-stuck",16},
        {0x35D624,"sliding-cam-a-actuator-e-pin-stuck",16},
        {0x35D724,"sliding-cam-a-actuator-f-pin-stuck",16},
        {0x35D824,"sliding-cam-a-actuator-g-pin-stuck",16},
        {0x35D924,"sliding-cam-a-actuator-h-pin-stuck",16},
        {0x35DA24,"sliding-cam-a-sleeve-sensor-a-unintended-shift",16},
        {0x35DB24,"sliding-cam-a-sleeve-sensor-b-unintended-shift",16},
        {0x36C024,"sliding-cam-b-actuator-a-profile-performance",16},
        {0x36C124,"sliding-cam-b-actuator-b-profile-performance",16},
        {0x36C224,"sliding-cam-b-actuator-c-profile-performance",16},
        {0x36C324,"sliding-cam-b-actuator-d-profile-performance",16},
        {0x36C424,"sliding-cam-b-sleeve-sensor-a-performance",16},
        {0x36C524,"sliding-cam-b-sleeve-sensor-b-performance",16},
        {0x36C624,"sliding-cam-b-actuator-a-pin-stuck",16},
        {0x36C724,"sliding-cam-b-actuator-b-pin-stuck",16},
        {0x36C824,"sliding-cam-b-actuator-c-pin-stuck",16},
        {0x36C924,"sliding-cam-b-actuator-d-pin-stuck",16},
        {0x36CA24,"sliding-cam-b-sleeve-sensor-a-unintended-shift",16},
        {0x36CB24,"sliding-cam-b-sleeve-sensor-b-unintended-shift",16},
        {0x3AEC0A,"evap-large-leak-erev-test1",0},
        {0x3AED0A,"evap-large-leak-erev-test2",0},
        {0x3AEEFD,"evap-large-leak-erev-test3",0},
        {0x3CC332,"evap-small-leak-diameter",0},
        {0x3CC3B0,"evap-small-leak-slope",0},
        {0x3CC805,"evap-natural-vacuum-small-leak",0},
        {0x3CC820,"evap-natural-vacuum-small-leak",0},
        {0x3CC8FD,"evap-natural-vacuum-small-leak",0},
        {0x3CC920,"evap-natural-vacuum-rezero",0},
        {0x3CC9FE,"evap-canister-vent-valve-stuck-closed",0},
        {0x3CCA24,"evap-fuel-level-plausibility",0},
        {0x3CCB24,"evap-natural-vacuum-plausibility",0},
        {0x3CCBFE,"evap-canister-purge-valve-stuck-open",0},
        {0x3CE5FE,"evap-vent-valve-stuck-open-pressure",0},
        {0x3CE62E,"evap-vent-valve-stuck-closed-boolean",0},
        {0x3CE7FE,"evap-vent-valve-stuck-closed-pressure",0},
        {0x3CE8FD,"evap-vent-valve-stuck-closed-kpa",0},
        {0x3CE9FD,"evap-pump-tank-restriction-pressure",16},
        {0x41EA24,"nox-heater-sense-sensor1",0},
        {0x41EC24,"nox-heater-sense-sensor1",16},
        {0x41ED24,"nox-heater-sense-sensor3",21},
        {0x42EA24,"nox-heater-sense-sensor2",0},
        {0x42EC24,"nox-heater-sense-sensor2",16},
        {0x42ED24,"nox-heater-sense-sensor3",21},
        {0x43D011,"heater-activation-duration",0},
        {0x43D10F,"heater-current-feedback",0},
        {0x43D224,"heater-feedback-sample-count",0},
        {0x43D384,"heater-resistance-deviation",0},
        {0x43EA24,"nox-heater-sense-sensor3",16},
        {0x43EC24,"nox-heater-sense-sensor3",16},
        {0x43ED24,"nox-heater-sense-sensor3",21},
        {0x44EA24,"nox-heater-sense-sensor4",16},
        {0x44EC24,"nox-heater-sense-sensor4",16},
    };
    for(const auto& item:additional_sensor_expected){
        const auto candidate=gm_monitor_candidate(item.id>>16,(item.id>>8)&255,item.id&255);
        assert(candidate&&candidate->key==item.key&&candidate->footnote==item.note);
    }
    assert(!gm_monitor_candidate(0x04,0xf9,0x2f));
    assert(!gm_monitor_candidate(0x03,0xfc,0x81));
    assert(!gm_monitor_candidate(0x04,0xe2,0x81));
    assert(!gm_monitor_candidate(0x31,0xaf,0x23));
    assert(!gm_monitor_candidate(0x07,0x8b,0x24));
    assert(!gm_monitor_candidate(0x22,0xa7,0x83));
    assert(!gm_monitor_candidate(0x36,0xcc,0x24));
    assert(!gm_monitor_candidate(0x35,0xb2,0xb0));
    assert(!gm_monitor_candidate(0x3c,0xe9,0x2e));
    assert(!gm_monitor_candidate(0x44,0xed,0x24));
    assert(!gm_monitor_candidate(0x45,0xea,0x24));
    assert(!gm_monitor_candidate(0x43,0xd3,0x13));
    assert(!gm_monitor_candidate(0xaa,0x0b,0x23));
    assert(!gm_monitor_candidate(0xae,0x0c,0x24));
    assert(!gm_monitor_candidate(0xaa,0xa5,0x24));
    struct DownstreamExpected {unsigned id;std::string_view key;unsigned note;};
    const DownstreamExpected downstream_expected[]{
        {0x01F990,"lambda-sensor3-increasing-time",16},
        {0x01FA90,"lambda-sensor3-decreasing-time",16},
        {0x01FB24,"oxygen-sensor3-overrun-count",17},
        {0x01FBB0,"oxygen-sensor3-overrun-percent",16},
        {0x01FC24,"oxygen-sensor3-load-count",17},
        {0x01FCB0,"oxygen-sensor3-load-percent",16},
        {0x020520,"post-catalyst-fuel-cut-transition",0},
        {0x028016,"pm-temperature-plausibility",16},
        {0x028124,"pm-temperature-performance-count",16},
        {0x02810A,"lambda-functional-max-voltage",8},
        {0x028241,"pm-shunt-current",16},
        {0x02820A,"lambda-functional-min-voltage",8},
        {0x028341,"pm-regeneration-electrode-current",16},
        {0x028404,"pm-regeneration-electrode-difference",16},
        {0x02850C,"pm-protection-tube-voltage",16},
        {0x028610,"post-catalyst-rich-to-lean-delay",0},
        {0x028635,"post-catalyst-rich-to-lean-delay",0},
        {0x028724,"pm-sensitivity-count",16},
        {0x028941,"pm-circuit-low-current",21},
        {0x028A24,"post-catalyst-open-test",0},
        {0x028B0A,"post-catalyst-rich-test",0},
        {0x028C0A,"post-catalyst-lean-test",0},
        {0x02910A,"post-catalyst-initial-rich-to-lean-delay",0},
        {0x02920A,"post-catalyst-initial-lean-to-rich-delay",0},
        {0x029303,"post-catalyst-slow-rich-to-lean",0},
        {0x029311,"post-catalyst-rich-to-lean-gradient-time",16},
        {0x029403,"post-catalyst-slow-lean-to-rich",0},
        {0x029583,"pm-protection-tube-signed-performance",21},
        {0x029641,"pm-processor-current",21},
        {0x02D024,"lambda-overrun-plausibility-count",16},
        {0x02D030,"lambda-overrun-plausibility-percent",16},
        {0x02D124,"lambda-dynamic-signal-count",16},
        {0x02D210,"nox-high-to-low-time",16},
        {0x02D424,"nox-signal-debounce-count",16},
        {0x02D501,"nox-insufficient-peak",0},
        {0x02D5AF,"nox-signal-ewma",0},
        {0x02D5B0,"nox-signal-ewma",16},
        {0x02D601,"nox-performance",14},
        {0x02D730,"oxygen-part-load-high",0},
        {0x02D830,"oxygen-part-load-low",0},
        {0x02E010,"lambda-increasing-low-time",16},
        {0x02E020,"nox-self-diagnostic-ratio",15},
        {0x02E081,"nox-self-diagnostic-signed",14},
        {0x02E090,"lambda-sensor1-increasing-signed-time",16},
        {0x02E0AF,"nox-self-diagnostic-signed",16},
        {0x02E110,"lambda-increasing-high-time",16},
        {0x02E181,"nox-stuck-in-range",0},
        {0x02E1AF,"nox-stuck-in-range",16},
        {0x02E210,"lambda-decreasing-low-time",16},
        {0x02E281,"nox-self-diagnostic-abort",0},
        {0x02E290,"lambda-sensor1-decreasing-signed-time",16},
        {0x02E320,"lambda-decreasing-high-ratio",16},
        {0x02E610,"nox-low-to-high-delay",16},
        {0x02E720,"nox-low-to-high-ratio",16},
        {0x02E824,"oxygen-overrun-plausibility-count",17},
        {0x02E8B0,"oxygen-overrun-plausibility-percent",0},
        {0x02E924,"oxygen-load-plausibility-count",17},
        {0x02E9B0,"oxygen-load-plausibility-percent",0},
        {0x02EA24,"nox-heater-sense-count",0},
        {0x02ED24,"oxygen-overrun-plausibility-count",17},
        {0x02EDB0,"oxygen-overrun-plausibility-percent",16},
        {0x02EE24,"oxygen-load-plausibility-count",17},
        {0x02EEB0,"oxygen-load-plausibility-percent",16},
        {0x02EF20,"nox-self-diagnostic-ratio",16},
        {0x02F010,"lambda-increasing-low-time",0},
        {0x02F090,"lambda-increasing-signed-time",16},
        {0x02F110,"lambda-increasing-high-time",0},
        {0x02F210,"lambda-decreasing-low-time",0},
        {0x02F290,"lambda-decreasing-signed-time",16},
        {0x02F320,"lambda-decreasing-high-ratio",0},
        {0x02F482,"nox-sensor1-min-offset",16},
        {0x02F582,"nox-sensor2-min-offset",16},
        {0x02F604,"nox-sensor2-slow-response",16},
        {0x02F782,"nox-sensor3-min-offset",16},
        {0x02F820,"nox-sensor3-self-diagnostic-ratio",16},
        {0x02F990,"lambda-sensor3-increasing-time",16},
        {0x02FA90,"lambda-sensor3-decreasing-time",16},
        {0x02FB24,"oxygen-sensor3-overrun-count",17},
        {0x02FBB0,"oxygen-sensor3-overrun-percent",16},
        {0x02FC24,"oxygen-sensor3-load-count",17},
        {0x02FCB0,"oxygen-sensor3-load-percent",16},
    };
    for(const auto& item:downstream_expected){
        const auto candidate=gm_monitor_candidate(item.id>>16,(item.id>>8)&255,item.id&255);
        assert(candidate&&candidate->key==item.key&&candidate->footnote==item.note);
    }
    assert(!gm_monitor_candidate(0x02,0x86,0x24));
    assert(!gm_monitor_candidate(0x02,0xe0,0x24));
    assert(!gm_monitor_candidate(0x01,0xfc,0x81));
    struct BankOneExpected {unsigned id;std::string_view key;unsigned note;};
    const BankOneExpected bank_one_expected[]{
        {0x011006,"wideband-slow-response",1},
        {0x018016,"pm-temperature-plausibility",0},
        {0x01802B,"lambda-rich-to-lean-switch-count",10},
        {0x018124,"pm-temperature-performance-count",16},
        {0x01812B,"lambda-lean-to-rich-switch-count",10},
        {0x018241,"pm-shunt-current",16},
        {0x018341,"pm-regeneration-electrode-current",16},
        {0x018404,"pm-regeneration-electrode-difference",16},
        {0x01850C,"pm-protection-tube-voltage",16},
        {0x018724,"pm-sensitivity-count",16},
        {0x018941,"pm-circuit-low-current",21},
        {0x018FB1,"lambda-positive-slope",0},
        {0x0190B1,"lambda-negative-slope",0},
        {0x019190,"lambda-delayed-rich-to-lean",11},
        {0x019290,"lambda-delayed-lean-to-rich",11},
        {0x019310,"lambda-dynamic-period",16},
        {0x019490,"lambda-dynamic-symmetry",16},
        {0x019583,"pm-protection-tube-signed-performance",21},
        {0x019641,"pm-processor-current",21},
        {0x01981E,"lambda-stuck-lean-ratio",0},
        {0x01990A,"lambda-stuck-lean-voltage",0},
        {0x019A10,"lambda-stuck-lean-time",0},
        {0x019B10,"lambda-stuck-rich-time",0},
        {0x01D024,"lambda-overrun-plausibility-count",0},
        {0x01D124,"lambda-dynamic-signal-count",0},
        {0x01D210,"nox-high-to-low-time",0},
        {0x01D211,"nox-dynamic-response-time",0},
        {0x01D386,"nox-high-signal",0},
        {0x01D424,"nox-signal-debounce-count",0},
        {0x01D486,"nox-low-signal",0},
        {0x01D5AF,"nox-signal-ewma",0},
        {0x01D5B0,"nox-signal-ewma",0},
        {0x01E010,"lambda-increasing-low-time",0},
        {0x01E090,"lambda-increasing-signed-time",16},
        {0x01E110,"lambda-increasing-high-time",0},
        {0x01E210,"lambda-decreasing-low-time",0},
        {0x01E290,"lambda-decreasing-signed-time",16},
        {0x01E310,"lambda-decreasing-high-time",14},
        {0x01E320,"lambda-decreasing-high-ratio",15},
        {0x01E430,"oxygen-part-load-high",0},
        {0x01E530,"oxygen-part-load-low",0},
        {0x01E610,"nox-low-to-high-delay",15},
        {0x01E611,"nox-low-to-high-time",14},
        {0x01E720,"nox-low-to-high-ratio",0},
        {0x01E8B0,"oxygen-overrun-plausibility-percent",0},
        {0x01E824,"oxygen-overrun-plausibility-count",17},
        {0x01E9B0,"oxygen-load-plausibility-percent",0},
        {0x01E924,"oxygen-load-plausibility-count",17},
        {0x01EA24,"nox-heater-sense-count",0},
        {0x01D624,"nox-high-to-low-count",16},
        {0x01ED24,"oxygen-load-plausibility-count",17},
        {0x01EDB0,"oxygen-overrun-plausibility-percent",16},
        {0x01EE24,"oxygen-load-plausibility-count",17},
        {0x01EEB0,"oxygen-load-plausibility-percent",16},
        {0x01EF20,"nox-self-diagnostic-ratio",16},
        {0x01F010,"lambda-increasing-low-time",16},
        {0x01F090,"lambda-sensor2-increasing-signed-time",16},
        {0x01F110,"lambda-increasing-high-time",16},
        {0x01F210,"lambda-decreasing-low-time",16},
        {0x01F290,"lambda-sensor2-decreasing-signed-time",16},
        {0x01F320,"lambda-decreasing-high-ratio",16},
        {0x01F482,"nox-sensor1-min-offset",16},
        {0x01F582,"nox-sensor2-min-offset",16},
        {0x01F604,"nox-sensor2-slow-response",16},
        {0x01F782,"nox-sensor3-min-offset",16},
        {0x01F820,"nox-sensor3-self-diagnostic-ratio",16},
    };
    for(const auto& item:bank_one_expected){
        const auto candidate=gm_monitor_candidate(item.id>>16,(item.id>>8)&255,item.id&255);
        assert(candidate&&candidate->key==item.key&&candidate->footnote==item.note);
    }
    assert(!gm_monitor_candidate(0x01,0x82,0x24));
    assert(!gm_monitor_candidate(0x01,0xf4,0x83));
    assert(!gm_monitor_candidate(0x01,0xe3,0x90));
    struct LambdaExpected {unsigned id;std::string_view key;unsigned note;};
    const LambdaExpected lambda_expected[]{
        {0x051006,"wideband-slow-response",1},
        {0x05802B,"lambda-rich-to-lean-switch-count",0},
        {0x05812B,"lambda-lean-to-rich-switch-count",0},
        {0x058220,"lambda-transition-ratio",0},
        {0x05830A,"lambda-half-period-low-threshold",0},
        {0x05840A,"lambda-half-period-high-threshold",0},
        {0x058510,"lambda-half-period-rich-to-lean",0},
        {0x058610,"lambda-half-period-lean-to-rich",0},
        {0x058710,"lambda-half-period-sum",0},
        {0x058890,"lambda-transition-asymmetry",0},
        {0x058906,"wideband-slow-response",0},
        {0x058EB1,"lambda-average-slope",0},
        {0x058FB1,"lambda-positive-slope",0},
        {0x0590B1,"lambda-negative-slope",0},
        {0x059190,"lambda-delayed-rich-to-lean",0},
        {0x059290,"lambda-delayed-lean-to-rich",0},
        {0x059310,"lambda-dynamic-period",16},
        {0x059490,"lambda-dynamic-symmetry",16},
        {0x05981E,"lambda-stuck-lean-ratio",0},
        {0x05990A,"lambda-stuck-lean-voltage",0},
        {0x059A10,"lambda-stuck-lean-time",0},
        {0x059B10,"lambda-stuck-rich-time",0},
        {0x060520,"post-catalyst-fuel-cut-transition",0},
        {0x06810A,"post-catalyst-below-target-voltage",9},
        {0x06820A,"post-catalyst-above-target-voltage",0},
        {0x068610,"post-catalyst-rich-to-lean-delay",0},
        {0x068A24,"post-catalyst-open-test",0},
        {0x068B0A,"post-catalyst-rich-test",0},
        {0x068C0A,"post-catalyst-lean-test",0},
        {0x06910A,"post-catalyst-initial-rich-to-lean-delay",0},
        {0x06920A,"post-catalyst-initial-lean-to-rich-delay",0},
        {0x069303,"post-catalyst-slow-rich-to-lean",0},
        {0x069403,"post-catalyst-slow-lean-to-rich",0},
    };
    for(const auto& item:lambda_expected){
        const auto candidate=gm_monitor_candidate(item.id>>16,(item.id>>8)&255,item.id&255);
        assert(candidate&&candidate->key==item.key&&candidate->footnote==item.note);
    }
    assert(!gm_monitor_candidate(0x05,0x93,0x90));
    assert(!gm_monitor_candidate(0x06,0x81,0x24));
    assert(!gm_monitor_candidate(0x07,0x81,0x0a));
    assert(!gm_monitor_candidate(0x06,0x93,0x10));
    struct GmExpected {unsigned id;std::string_view key;unsigned note;};
    const GmExpected gm_expected[]{
        {0x31AE24,"airflow-positive-egr-excessive-variant-unresolved",0},
        {0x31AF24,"airflow-negative-egr-insufficient-variant-unresolved",0},
        {0x3CE00A,"evap-small-leak-test1-variant-unresolved",0},
        {0x3CE10A,"evap-small-leak-test2-variant-unresolved",0},
        {0x3CE2FD,"evap-small-leak-pressure-variant-unresolved",0},
        {0x3CE3FD,"evap-dcv-ldp-leak-pressure-variant-unresolved",0},
        {0x3CE42E,"evap-vent-stuck-open-boolean-variant-unresolved",0},
        {0xA5A524,"cylinder4-misfire-ewma-oem",0},
        {0xA6A524,"cylinder5-misfire-ewma-oem",0},
        {0xA7A524,"cylinder6-misfire-ewma-oem",0},
        {0xA8A524,"cylinder7-misfire-ewma-oem",0},
        {0xA9A524,"cylinder8-misfire-ewma-oem",0},
        {0xAA0B24,"cylinder9-misfire-ewma-calculated",16},
        {0xAA0C24,"cylinder9-misfire-cycle-count-calculated",16},
        {0xAB0B24,"cylinder10-misfire-ewma-calculated",16},
        {0xAB0C24,"cylinder10-misfire-cycle-count-calculated",16},
        {0xAC0B24,"cylinder11-misfire-ewma-calculated",16},
        {0xAC0C24,"cylinder11-misfire-cycle-count-calculated",16},
        {0xAD0B24,"cylinder12-misfire-ewma-calculated",16},
        {0xAD0C24,"cylinder12-misfire-cycle-count-calculated",16},
        {0x989084,"scr-nox-efficiency-variant-unresolved",0},
        {0x989784,"scr-nox-bank1-variant-unresolved",19},
        {0xA20B24,"cylinder1-misfire-ewma-variant-unresolved",0},
        {0xA20C24,"cylinder1-misfire-cycle-count-variant-unresolved",0},
        {0xA30B24,"cylinder2-misfire-ewma-variant-unresolved",0},
        {0xA30C24,"cylinder2-misfire-cycle-count-variant-unresolved",0},
        {0xA40B24,"cylinder3-misfire-ewma-variant-unresolved",0},
        {0xA40C24,"cylinder3-misfire-cycle-count-variant-unresolved",0},
        {0xA50B24,"cylinder4-misfire-ewma-variant-unresolved",0},
        {0xA50C24,"cylinder4-misfire-cycle-count-variant-unresolved",0},
        {0xA60B24,"cylinder5-misfire-ewma-variant-unresolved",0},
        {0xA60C24,"cylinder5-misfire-cycle-count-variant-unresolved",0},
        {0xA70B24,"cylinder6-misfire-ewma-variant-unresolved",0},
        {0xA70C24,"cylinder6-misfire-cycle-count-variant-unresolved",0},
        {0xA80B24,"cylinder7-misfire-ewma-variant-unresolved",0},
        {0xA80C24,"cylinder7-misfire-cycle-count-variant-unresolved",0},
        {0xA90B24,"cylinder8-misfire-ewma-variant-unresolved",0},
        {0xA90C24,"cylinder8-misfire-cycle-count-variant-unresolved",0},
        {0xB2E024,"dpf-post-injection-temperature-low-count",0},
        {0xB2E124,"dpf-post-injection-temperature-high-count",0},
        {0xB2E224,"dpf-hci-injection-temperature-low-count",0},
        {0xB2E324,"dpf-hci-injection-temperature-high-count",0},
        {0xB2E424,"dpf-after-injection-temperature-low-count",0},
        {0xB2E524,"dpf-after-injection-temperature-high-count",0},
        {0xB2F004,"dpf-efficiency-normalized",16},
        {0xB2F017,"dpf-efficiency-pressure",0},
        {0xB2F120,"dpf-regeneration-frequency-ratio",15},
        {0xB2F136,"dpf-regeneration-frequency-mass",14},
        {0xB2F296,"dpf-injector-regeneration-temperature-low",0},
        {0xB2F396,"dpf-injector-regeneration-temperature-high",0},
        {0xB2F496,"dpf-stage1-regeneration-temperature-low",0},
        {0xB2F596,"dpf-stage1-regeneration-temperature-high",0},
        {0xB2F606,"dpf-efficiency-monitor-ratio",16},
        {0xB2F683,"dpf-efficiency-monitor-signed",0},
        {0xB2F724,"dpf-nonfunctional-count",0},
        {0xB2F817,"dpf-differential-pressure-high",16},
        {0xB2F981,"dpf-bank1-substrate-missing",21},
        {0xB2FA83,"dpf-bank1-substrate-degraded",21},
        {0xB3F981,"dpf-bank2-substrate-missing",21},
        {0xB3FA83,"dpf-bank2-substrate-degraded",21},
    };
    for(const auto& item:gm_expected){
        const auto candidate=gm_monitor_candidate(item.id>>16,(item.id>>8)&255,item.id&255);
        assert(candidate&&candidate->key==item.key&&candidate->footnote==item.note);
    }
    assert(!gm_monitor_candidate(0xa4,0xa5,0x24));
    assert(!gm_monitor_candidate(0xaa,0xa5,0x24));
    assert(!gm_monitor_candidate(0xb3,0xf8,0x17));
    assert(!gm_monitor_candidate(0xb2,0xf9,0x83));
    assert(j1979_monitor_scale_gm_reference(0x81,0xa1,0x8f,65535,32768,32767,&extra));
    assert(!strcmp(extra.unit,"us")&&extra.value==-1&&extra.minimum==-32768);
    assert(j1979_monitor_scale_gm_reference(0x81,0xf1,0xfb,65535,32768,32767,&extra));
    assert(!strcmp(extra.unit,"kPa")&&extra.value==-10&&extra.minimum==-327680);
    assert(!j1979_monitor_scale_gm_reference(0x82,0xa1,0x8f,65535,32768,32767,&extra));
    assert(!j1979_monitor_scale_gm_reference(0x81,0xf2,0xfb,65535,32768,32767,&extra));
    assert(!extra.scaled);
    for(uint8_t mid:std::array<uint8_t,6>{0x41,0x42,0x43,0x45,0x46,0x47}){
        assert(j1979_monitor_scale_gm_reference(mid,0xd3,0x84,65535,32768,32767,&extra));
        assert(!strcmp(extra.unit,"ohm")&&std::abs(extra.value+0.001)<1e-12&&
            std::abs(extra.minimum+32.768)<1e-12&&std::abs(extra.maximum-32.767)<1e-12);
        j1979_monitor_record historic{};
        assert(j1979_monitor_scale(0x84,65535,32768,32767,&historic));
        assert(!strcmp(historic.unit,"1"));
    }
    assert(!j1979_monitor_scale_gm_reference(0x44,0xd3,0x84,0,0,1,&extra));
    assert(!j1979_monitor_scale_gm_reference(0x81,0xb1,0x84,0,0,1,&extra));
    assert(!j1979_monitor_scale_gm_reference(0x44,0xd3,0x13,0,0,1,&extra));
    for(uint8_t mid:std::array<uint8_t,4>{1,2,3,4})
    for(uint8_t tid:std::array<uint8_t,3>{0xf4,0xf5,0xf7}){
        assert(j1979_monitor_scale_gm_reference(mid,tid,0x82,65535,32768,32767,&extra));
        assert(!strcmp(extra.unit,"ppm")&&std::abs(extra.value+0.1)<1e-12&&
            std::abs(extra.minimum+3276.8)<1e-9&&std::abs(extra.maximum-3276.7)<1e-9);
        j1979_monitor_record historical{};
        assert(j1979_monitor_scale(0x82,65535,32768,32767,&historical));
        assert(!strcmp(historical.unit,"1"));
    }
    struct NoxProjection {uint8_t mid,tid;double factor;const char* unit;};
    const NoxProjection nox_projections[]={{1,0xd5,0.003052,"%"},{2,0xd5,1,"%"},
        {3,0xd5,1,"%"},{4,0xd5,1,"%"},{2,0xe1,1,"%"},{2,0xe0,1,"1"},{3,0xe0,1,"1"}};
    for(const auto& item:nox_projections){
        assert(j1979_monitor_scale_gm_reference(item.mid,item.tid,0xaf,65535,32768,32767,&extra));
        assert(!strcmp(extra.unit,item.unit)&&std::abs(extra.value+item.factor)<1e-12&&
            std::abs(extra.minimum+32768*item.factor)<1e-9&&std::abs(extra.maximum-32767*item.factor)<1e-9);
        j1979_monitor_record historical{};
        assert(j1979_monitor_scale(0xaf,65535,32768,32767,&historical));
        assert(std::abs(historical.value+0.01)<1e-12);
    }
    assert(!j1979_monitor_scale_gm_reference(0x35,0xb2,0xaf,0,0,1,&extra));
    assert(!j1979_monitor_scale_gm_reference(0x31,0xa0,0x82,0,0,1,&extra));
    assert(!j1979_monitor_scale_gm_reference(4,0xe0,0xaf,0,0,1,&extra));
    assert(!j1979_monitor_scale_gm_reference(5,0xf4,0x82,0,0,1,&extra));
    unsigned known_tids=0;
    for(unsigned tid=0;tid<256;++tid)if(cd::j1979::test_key(1,tid,0x0b))++known_tids;
    assert(known_tids==10);
    assert(cd::j1979::test_key(0xa2,0x0b,0x24)=="misfire-ewma");
    assert(cd::j1979::test_key(0xad,0x0c,0x24)=="misfire-cycle-count");
    assert(!cd::j1979::test_key(0x21,1,0x0b));
    assert(!cd::j1979::test_key(0xa1,0x0b,0x24));
    assert(!cd::j1979::test_key(0xa2,0x0c,0xff));
    assert(!cd::j1979::test_key(1,0x80,0x0b));
    assert(!strcmp(cd::j1979::test_namespace(0x0c),"STANDARD_2006"));
    assert(!strcmp(cd::j1979::test_namespace(0xfe),"MANUFACTURER_DEFINED_2006"));
    assert(!strcmp(cd::j1979::test_namespace(0xff),"RESERVED_2006"));
    unsigned known_mids=0;
    for(unsigned mid=0;mid<256;++mid)if(cd::j1979::monitor_key(mid))++known_mids;
    assert(known_mids==70);
    unsigned mids_2011=0;
    for(unsigned mid=0;mid<256;++mid)if(cd::j1979::monitor_key_2011(mid))++mids_2011;
    assert(mids_2011==86);
    struct Mid2011 {unsigned id;std::string_view key;};
    for(const auto& item:std::array{
        Mid2011{0x35,"vvt-b1"},
        Mid2011{0x36,"vvt-b2"},
        Mid2011{0x37,"vvt-b3"},
        Mid2011{0x38,"vvt-b4"},
        Mid2011{0x85,"boost-pressure-control-b1"},
        Mid2011{0x86,"boost-pressure-control-b2"},
        Mid2011{0x90,"nox-adsorber-b1"},
        Mid2011{0x91,"nox-adsorber-b2"},
        Mid2011{0x98,"nox-scr-catalyst-b1"},
        Mid2011{0x99,"nox-scr-catalyst-b2"},
        Mid2011{0xAE,"misfire-cylinder-13"},
        Mid2011{0xAF,"misfire-cylinder-14"},
        Mid2011{0xB0,"misfire-cylinder-15"},
        Mid2011{0xB1,"misfire-cylinder-16"},
        Mid2011{0xB2,"pm-filter-b1"},
        Mid2011{0xB3,"pm-filter-b2"},
    }){
        assert(!cd::j1979::monitor_key(item.id));
        assert(cd::j1979::monitor_key_2011(item.id)==item.key);
    }
    assert(cd::j1979::monitor_key_2011(0x10)=="exhaust-gas-b4-s4");
    assert(cd::j1979::monitor_key_2011(0x50)=="exhaust-gas-heater-b4-s4");
    assert(!cd::j1979::monitor_key_2011(0xe1)&&!cd::j1979::monitor_key_2011(256));
    for(unsigned mid=0xae;mid<=0xb1;++mid){
        assert(!cd::j1979::test_key_2011(mid,0x0b,0x24));
        assert(!cd::j1979::test_key_2011(mid,0x0c,0x24));
    }
    assert(cd::j1979::test_key_2011(1,1,0x0a)=="rich-lean-threshold");
    assert(cd::j1979::test_key_2011(1,5,0x10)=="rich-lean-time");
    assert(!cd::j1979::test_key_2011(1,1,0x10)&&!cd::j1979::test_key_2011(1,5,0x0a));
    assert(cd::j1979::monitor_key(0x10)=="o2-b4-s4");
    assert(cd::j1979::monitor_key(0x50)=="o2-heater-b4-s4");
    assert(cd::j1979::monitor_key(0x3c)=="evap-leak-020in");
    assert(cd::j1979::monitor_key(0xad)=="misfire-cylinder-12");
    for(unsigned mid:{0u,0x20u,0xaeu,0xe1u,0xffu,256u})
        assert(!cd::j1979::monitor_key(mid));
    // MID availability is not a nine-byte Mode 06 monitor test.
    const std::array<std::uint8_t,2> page0{6,0};
    const std::array<std::uint8_t,6> advertised{0x46,0,0x80,0,0,1};
    const auto first=cd::j1979::decode_mode06_availability(page0,advertised);
    assert(first&&first->base_mid==0&&first->next_page_advertised);
    assert((first->monitor_ids==std::vector<std::uint8_t>{1,0x20}));
    const std::array<std::uint8_t,2> lastpage{6,0xe0};
    const std::array<std::uint8_t,6> terminal{0x46,0xe0,0x80,0,0,0};
    const auto last=cd::j1979::decode_mode06_availability(lastpage,terminal);
    assert(last&&last->monitor_ids.size()==1&&last->monitor_ids.front()==0xe1&&!last->next_page_advertised);
    const std::array<std::uint8_t,6> overflowing{0x46,0xe0,0,0,0,1};
    const std::array<std::uint8_t,6> wrong_echo{0x46,0x20,0x80,0,0,1};
    assert(!cd::j1979::decode_mode06_availability(lastpage,overflowing));
    assert(!cd::j1979::decode_mode06_availability(page0,wrong_echo));
    assert(!cd::j1979::decode_mode06_availability(page0,
        std::span<const std::uint8_t>(advertised.data(),5)));
    for(unsigned page=0;page<=0xE0;page+=0x20){
        const std::array<std::uint8_t,2> request_page{6,static_cast<std::uint8_t>(page)};
        const std::array<std::uint8_t,6> reply{
            0x46,static_cast<std::uint8_t>(page),0x80,0,0,0};
        const auto result=cd::j1979::decode_mode06_availability(request_page,reply);
        assert(result&&result->base_mid==page&&result->monitor_ids.size()==1&&
            result->monitor_ids.front()==page+1&&!result->next_page_advertised);
        const std::array<std::uint8_t,6> empty_page{
            0x46,static_cast<std::uint8_t>(page),0,0,0,0};
        const auto empty=cd::j1979::decode_mode06_availability(request_page,empty_page);
        assert(empty&&empty->monitor_ids.empty()&&!empty->next_page_advertised);
    }
    const std::array<std::uint8_t,6> empty_advertised{0x46,0,0,0,0,1};
    const auto only_next=cd::j1979::decode_mode06_availability(page0,empty_advertised);
    assert(only_next&&only_next->monitor_ids.size()==1&&only_next->monitor_ids.front()==32&&
        only_next->next_page_advertised);
    const std::array<std::uint8_t,2> invalid_page{6,0xFF};
    assert(!cd::j1979::decode_mode06_availability(invalid_page,advertised));
    const std::array<std::uint8_t,2> invalid_service{1,0};
    assert(!cd::j1979::decode_mode06_availability(invalid_service,advertised));
    const std::array<std::uint8_t,2> test_mid{6,0x21};
    assert(!cd::j1979::decode_mode06_availability(test_mid,advertised));
    const uint8_t request[2]={6,0x21};
    const uint8_t payload[10]={0x46,0x21,0x01,0x07,0x03,0xe8,0,0,0x07,0xd0};
    j1979_monitor_record record{};
    assert(j1979_monitor_count(request,payload,sizeof(payload))==1);
    assert(j1979_monitor_decode(request,payload,sizeof(payload),0,&record));
    assert(record.monitor_id==0x21 && record.test_id==1 &&
           record.scaling_id==7 && record.encoded_value==1000);
    assert(record.scaled && !strcmp(record.unit,"rpm"));
    assert(record.value==250 && record.minimum==0 && record.maximum==500);
    assert(record.relation==J1979_MONITOR_WITHIN);
    assert(!strcmp(j1979_monitor_relation_name(record.relation),"WITHIN"));

    /* Signed scaling mirrors the former Python 0x96 engineering definition. */
    assert(j1979_monitor_scale(0x96,0xff9c,0xff38,0x0032,&record));
    assert(record.scaled && !strcmp(record.unit,"degC") &&
           record.value==-10 && record.minimum==-20 && record.maximum==5);
    assert(record.relation==J1979_MONITOR_WITHIN);

    assert(j1979_monitor_scale(0x01,12,0,10,&record));
    assert(record.relation==J1979_MONITOR_ABOVE);
    assert(j1979_monitor_scale(0x01,1,2,9,&record));
    assert(record.relation==J1979_MONITOR_BELOW);
    assert(j1979_monitor_scale(0x01,5,10,0,&record));
    assert(record.relation==J1979_MONITOR_INVERTED);

    assert(!j1979_monitor_scale(0x2e,2,0,1,&record));
    assert(!record.scaled);
    assert(j1979_monitor_scale(0x2e,1,0,1,&record));
    assert(!strcmp(record.unit,"bool"));
    assert(!j1979_monitor_scale(0xf0,1,0,2,&record));
    unsigned defined=0;
    for(unsigned id=0;id<256;++id){
        j1979_monitor_record defined_record{};
        constexpr std::array extra{0x81u,0x82u,0x83u,0x84u,0x85u,0x86u,0x8au,
            0x8bu,0x8cu,0x8du,0x8eu,0x90u,0x96u,0x9cu,0x9du,0xa8u,0xa9u,
            0xafu,0xb0u,0xb1u,0xfdu,0xfeu};
        const bool expected=(id>=1&&id<=0x39)||
            std::find(extra.begin(),extra.end(),id)!=extra.end();
        const bool scaled=j1979_monitor_scale(static_cast<std::uint8_t>(id),0,0,1,&defined_record);
        assert(scaled==expected);
        if(scaled){
            ++defined;
            assert(defined_record.scaled&&defined_record.unit);
        }else assert(!defined_record.scaled&&defined_record.unit==nullptr);
    }
    assert(defined==79); // Exact curated Annex E subset, same as Android and Windows.
    assert(j1979_monitor_scale(0x16,400,0,1000,&record));
    assert(record.value==0&&record.minimum==-40&&record.maximum==60);
    assert(j1979_monitor_scale(0x39,32768,0,65535,&record));
    const auto near=[](double a,double b){return std::abs(a-b)<1e-9;};
    assert(record.value==0&&near(record.minimum,-327.68)&&near(record.maximum,327.67));
    assert(j1979_monitor_scale(0x90,65535,32768,0,&record));
    assert(record.value==-1&&record.minimum==-32768&&record.maximum==0&&!strcmp(record.unit,"ms"));
    assert(j1979_monitor_scale(0xfd,65535,32768,32767,&record));
    assert(near(record.value,-.001)&&near(record.minimum,-32.768)&&near(record.maximum,32.767));
    assert(j1979_monitor_scale(0x2c,100,0,200,&record));
    assert(record.value==1&&record.minimum==0&&record.maximum==2&&!strcmp(record.unit,"g/cyl"));
    assert(!j1979_monitor_scale(0x99,0,0,1,&record));
    assert(!record.scaled);

    uint8_t unknown[10]={0x46,0x21,0x02,0xf0,0,1,0,0,0,2};
    assert(j1979_monitor_decode(request,unknown,sizeof(unknown),0,&record));
    assert(!record.scaled && record.encoded_value==1 &&
           record.encoded_minimum==0 && record.encoded_maximum==2);
    assert(record.monitor_id==0x21 && record.test_id==2 &&
           record.scaling_id==0xf0 && record.unit==nullptr);
    const uint8_t combined[]={0x46,
        0x21,0x01,0x07,0x03,0xe8,0,0,0x07,0xd0,
        0x21,0x03,0x2e,0,2,0,0,0,1,
        0x21,0x04,0x96,0xff,0x9c,0xff,0x38,0,0x32};
    assert(j1979_monitor_count(request,combined,sizeof(combined))==3);
    assert(j1979_monitor_decode(request,combined,sizeof(combined),1,&record));
    assert(record.monitor_id==0x21 && record.test_id==3 &&
           record.scaling_id==0x2e && record.encoded_value==2 &&
           record.encoded_minimum==0 && record.encoded_maximum==1 &&
           !record.scaled && record.unit==nullptr);
    assert(j1979_monitor_decode(request,combined,sizeof(combined),2,&record));
    assert(record.monitor_id==0x21 && record.test_id==4 &&
           record.scaling_id==0x96 && record.encoded_value==0xff9c &&
           record.encoded_minimum==0xff38 && record.encoded_maximum==0x0032 &&
           record.scaled && record.value==-10 && record.minimum==-20 &&
           record.maximum==5);
    unknown[1]=0x22;
    assert(!j1979_monitor_decode(request,unknown,sizeof(unknown),0,&record));
    assert(j1979_monitor_count(request,unknown,sizeof(unknown))==0);
    assert(!j1979_monitor_decode(request,payload,sizeof(payload)-1,0,&record));
    assert(!j1979_monitor_decode(request,payload,sizeof(payload),1,&record));
    const uint8_t repeated[]={0x46,0x21,0x80,0x24,0,1,0,0,0,2,
        0x21,0x80,0xff,0,2,0,1,0,3};
    assert(j1979_monitor_count(request,repeated,sizeof(repeated))==2);
    assert(j1979_monitor_decode(request,repeated,sizeof(repeated),0,&record)&&
        record.test_id==0x80&&record.scaled&&record.value==1);
    assert(j1979_monitor_decode(request,repeated,sizeof(repeated),1,&record)&&
        record.test_id==0x80&&!record.scaled&&record.encoded_value==2);
    const uint8_t same[]={0x46,0x21,0x80,0x24,0,1,0,0,0,2,
        0x21,0x80,0x24,0,1,0,0,0,2};
    const uint8_t conflict[]={0x46,0x21,0x80,0x24,0,1,0,0,0,2,
        0x21,0x80,0x24,0,2,0,0,0,2};
    assert(j1979_monitor_selected_count(request,same,sizeof(same))==2);
    assert(j1979_monitor_selected_count(request,repeated,sizeof(repeated))==2);
    assert(j1979_monitor_count(request,conflict,sizeof(conflict))==2);
    assert(j1979_monitor_selected_count(request,conflict,sizeof(conflict))==0);
    const uint8_t inventory[2]={6,0};
    assert(!j1979_monitor_count(inventory,repeated,sizeof(repeated)));
    std::vector<uint8_t> max_payload(1+9*454,0);
    max_payload[0]=0x46;
    for(size_t pos=1;pos<max_payload.size();pos+=9)max_payload[pos]=request[1];
    assert(j1979_monitor_count(request,max_payload.data(),max_payload.size())==454);
    max_payload.resize(max_payload.size()+9);
    max_payload[max_payload.size()-9]=request[1];
    assert(!j1979_monitor_count(request,max_payload.data(),max_payload.size()));
    uint8_t wrong_service[2]={1,0x21};
    assert(!j1979_monitor_decode(wrong_service,payload,sizeof(payload),0,&record));
    puts("C++20 native SAE J1979 CAN Mode06 scaling/unknown record checks written");
    return 0;
}
