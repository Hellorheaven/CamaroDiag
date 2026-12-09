#pragma once
#include <cmath>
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
            {"egt_sensor_1",number(e.egt1_c,[](double x){return x<400;})},
            {"egt_sensor_2",number(e.egt2_c,[](double x){return x<400;})},
            {"coolant_sensor_1",number(e.ect1_c,[](double x){return x>=70&&x<=115;})},
            {"pedals_released",flag(e.pedals_released)},
            {"park_and_parking_brake",flag(e.parked_with_brake)},
            {"fuel_level",number(e.fuel_percent,[](double x){return x>15&&x<=100;})},
            {"service_procedure_indicated",flag(e.service_procedure_indicated)},
            {"workshop_safety",flag(e.workshop_safety_verified)},
            {"fluid_levels",flag(e.fluid_levels_verified)}
        }};
    }
};
}
