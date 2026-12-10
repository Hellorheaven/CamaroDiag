#pragma once
#include <cmath>
#include <cstdint>
#include <map>
#include <optional>
#include <set>
#include <string>
#include <string_view>

namespace cd::j1979::mode08 {
// Read-only GM 2010 G/H diesel service checklist, Electrical Manual
// A-43/A-44. OEM sensor mapping and applicability must be verified
// separately. No equivalence to SAE TID 02, no physical command.
struct GmDpfServicePreflight {
    static constexpr std::string_view profile="GM-GH-2010-DIESEL-SERVICE-REGENERATION";
    static constexpr std::string_view source="https://www.gmupfitter.com/wp-content/uploads/2021/05/2010_GH_Van_Elec_1_7_D1_100813.pdf#page=53";
    enum class State { SATISFIED,NOT_SATISFIED,UNVERIFIED };
    struct Evidence {
        bool applicability_confirmed=false;
        std::optional<std::set<std::string>> active_dtcs;
        std::optional<double> battery_volts,rpm,egt1_c,egt2_c,ect1_c;
        std::optional<bool> pedals_released,parked_with_brake;
        std::optional<double> fuel_percent;
        std::optional<bool> service_procedure_indicated,workshop_safety_verified,fluid_levels_verified;
    };
    struct Assessment {
        std::map<std::string_view,State> checks;
        bool all_checks_satisfied()const {
            if(checks.size()!=13)return false;
            for(const auto& [key,value]:checks)if(value!=State::SATISFIED)return false;
            return true;
        }
        constexpr bool mode08_binding_verified()const{return false;}
        constexpr bool activation_authorized()const{return false;}
    };
    static Assessment assess(const Evidence& e){
        using S=State;
        const auto flag=[](std::optional<bool> value){
            return !value?S::UNVERIFIED:*value?S::SATISFIED:S::NOT_SATISFIED;
        };
        const auto number=[&](std::optional<double> value,auto valid){
            return !value||!std::isfinite(*value)?S::UNVERIFIED:flag(valid(*value));
        };
        // Physically impossible EGT evidence is unverified, not below-limit evidence.
        const auto exhaust_temperature=[&](std::optional<double> value){
            return value&&*value<=-273.15?S::UNVERIFIED:number(value,[](double x){return x<400;});
        };
        if(!e.applicability_confirmed)return {{{"profile_applicability",S::UNVERIFIED}}};
        std::optional<bool> dtcs;
        if(e.active_dtcs){
            dtcs=!e.active_dtcs->empty();
            for(const auto& code:*e.active_dtcs)if(code!="P2463"&&code!="P244B")dtcs=false;
        }
        return {{
            {"profile_applicability",S::SATISFIED},
            {"active_dtcs",flag(dtcs)},
            {"battery_voltage",number(e.battery_volts,[](double x){return x>10;})},
            {"engine_speed",number(e.rpm,[](double x){return x>=600&&x<=1250;})},
            {"egt_sensor_1",exhaust_temperature(e.egt1_c)},
            {"egt_sensor_2",exhaust_temperature(e.egt2_c)},
            {"coolant_sensor_1",number(e.ect1_c,[](double x){return x>=70&&x<=115;})},
            {"pedals_released",flag(e.pedals_released)},
            {"park_and_parking_brake",flag(e.parked_with_brake)},
            {"fuel_level",number(e.fuel_percent,[](double x){return x>15&&x<=100;})},
            {"service_procedure_indicated",flag(e.service_procedure_indicated)},
            {"workshop_safety",flag(e.workshop_safety_verified)},
            {"fluid_levels",flag(e.fluid_levels_verified)}
        }};
    }
    struct CompletionSample {
        std::string vin,ecu_identity,calibration_id;
        std::int64_t captured_at_ms=0;
        std::optional<std::int64_t> completed_regenerations;
        bool valid()const {
            constexpr std::string_view alphabet="ABCDEFGHJKLMNPRSTUVWXYZ0123456789";
            return vin.size()==17&&vin.find_first_not_of(alphabet)==std::string::npos&&
                ecu_identity.find_first_not_of(" \t\r\n\f\v")!=std::string::npos&&
                calibration_id.find_first_not_of(" \t\r\n\f\v")!=std::string::npos&&
                captured_at_ms>=0&&completed_regenerations&&*completed_regenerations>=0;
        }
    };
    struct CompletionEvidence {
        std::optional<CompletionSample> before,after;
        std::optional<bool> procedure_completed,p2002_verification_passed,post_service_fluid_levels_verified;
        std::optional<std::int64_t> regeneration_completed_at_ms,p2002_check_started_at_ms;
        std::optional<std::int64_t> ignition_off_at_ms,ignition_on_at_ms;
    };
    struct CompletionAssessment {
        std::string_view counter_state;
        std::map<std::string_view,State> checks;
        bool documentary_checks_satisfied()const {
            if(counter_state!="INCREASED_BY_ONE"||checks.size()!=5)return false;
            for(const auto& [key,value]:checks)if(value!=State::SATISFIED)return false;
            return true;
        }
        constexpr bool physical_completion_verified()const{return false;}
        constexpr bool mode08_binding_verified()const{return false;}
    };
    static CompletionAssessment assess_completion(const CompletionEvidence& e){
        using S=State;
        const auto flag=[](std::optional<bool> value){
            return !value?S::UNVERIFIED:*value?S::SATISFIED:S::NOT_SATISFIED;
        };
        std::string_view counter="UNVERIFIED";
        if(e.before&&e.after&&e.before->valid()&&e.after->valid()){
            const auto& a=*e.before;const auto& b=*e.after;
            if(a.vin!=b.vin||a.ecu_identity!=b.ecu_identity||a.calibration_id!=b.calibration_id)
                counter="SCOPE_MISMATCH";
            else if(b.captured_at_ms<=a.captured_at_ms)counter="ORDER_UNVERIFIED";
            else if(*b.completed_regenerations<*a.completed_regenerations)counter="COUNTER_DECREASED";
            else if(*b.completed_regenerations==*a.completed_regenerations)counter="UNCHANGED";
            else if(*b.completed_regenerations-*a.completed_regenerations==1)counter="INCREASED_BY_ONE";
            else counter="UNEXPECTED_INCREMENT";
        }
        // GM A-44 step 23: start the P2002 verification within ten minutes.
        auto timing=S::UNVERIFIED;
        const auto finished=e.regeneration_completed_at_ms,started=e.p2002_check_started_at_ms;
        if(counter=="INCREASED_BY_ONE"&&finished&&started&&*finished>=0&&*started>=0){
            timing=(*finished<=e.before->captured_at_ms||*started<*finished||
                *started>e.after->captured_at_ms||*started-*finished>600000)?S::NOT_SATISFIED:S::SATISFIED;
        }
        auto ignition=S::UNVERIFIED;
        const auto off=e.ignition_off_at_ms,on=e.ignition_on_at_ms;
        if(finished&&started&&off&&on&&*finished>=0&&*started>=0&&*off>=0&&*on>=0){
            ignition=(*off<*finished||*on<*off||*on>*started||*on-*off<90000)?S::NOT_SATISFIED:S::SATISFIED;
        }
        return {counter,{
            {"ignition_off_cycle",ignition},
            {"p2002_timing",timing},
            {"procedure_completed",flag(e.procedure_completed)},
            {"p2002_verification",flag(e.p2002_verification_passed)},
            {"post_service_fluid_levels",flag(e.post_service_fluid_levels_verified)}
        }};
    }

};
}
