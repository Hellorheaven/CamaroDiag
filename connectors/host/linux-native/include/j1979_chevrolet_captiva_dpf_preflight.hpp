#pragma once
#include "j1979_gm_dpf_service_preflight.hpp"

namespace cd::j1979::mode08 {
// Separate documentary profile; no dispatch or standard PID mapping.
struct ChevroletCaptivaDpfPreflight {
    using State=GmDpfServicePreflight::State;
    static constexpr std::string_view profile="CHEVROLET-CAPTIVA-2009-DIESEL-SERVICE-REGENERATION";
    static constexpr std::string_view source="https://gm.saturn.team/Chevrolet/Captiva/2009/99/10/7709/161997";
    struct Evidence {
        bool applicability_confirmed=false;
        std::optional<bool> diagnostic_system_checked,coolant_level_correct,dtc_check_clear,mechanical_condition_clear,dpf_no_soot_leak,workshop_safety;
        std::optional<double> soot_mass_grams;
    };
    struct Assessment {
        std::map<std::string_view,State> checks;
        // Reference checks are not a complete OEM admission contract.
        constexpr bool all_checks_satisfied()const{return false;}
        bool diagnostic_checks_satisfied()const {
            if(checks.size()!=8)return false;
            for(const auto& [key,value]:checks)if(value!=State::SATISFIED)return false;
            return true;
        }
        constexpr bool mode08_binding_verified()const{return false;}
        constexpr bool activation_authorized()const{return false;}
    };
    static Assessment assess(const Evidence& e){
        const auto flag=[](std::optional<bool> b){return !b?State::UNVERIFIED:*b?State::SATISFIED:State::NOT_SATISFIED;};
        if(!e.applicability_confirmed)return {{{"profile_applicability",State::UNVERIFIED}}};
        const auto m=e.soot_mass_grams;
        return {{
            {"profile_applicability",State::SATISFIED},
            {"diagnostic_system_checked",flag(e.diagnostic_system_checked)},
            {"coolant_level_correct",flag(e.coolant_level_correct)},
            {"dtc_check_clear",flag(e.dtc_check_clear)},
            {"mechanical_condition_clear",flag(e.mechanical_condition_clear)},
            {"dpf_no_soot_leak",flag(e.dpf_no_soot_leak)},
            {"workshop_safety",flag(e.workshop_safety)},
            {"soot_mass_grams",m&&std::isfinite(*m)&&*m>=0?flag(*m<5):State::UNVERIFIED}
        }};
    }
};
}
