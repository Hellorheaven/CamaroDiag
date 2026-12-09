#pragma once
#include "j1979_gm_dpf_service_preflight.hpp"
#include "j1979_chevrolet_captiva_dpf_preflight.hpp"
#include "native_json.hpp"

namespace cd::j1979::mode08 {
inline std::string evaluate_gm_worksheet(std::string_view input,std::string_view input_sha256){
    using G=GmDpfServicePreflight;
    using V=cd::json::Value;
    constexpr std::size_t maximum=65536;
    const auto root=cd::json::parse_report(input,maximum);
    cd::json::fields(root,{"schema","profile","preflight"},{"completion"});
    if(root.at("schema").string()!="camarodiag-gm-dpf-worksheet-v1")
        throw std::invalid_argument("Unsupported GM worksheet");
    const auto get=[](const V& v,std::string_view key)->const V*{
        const auto* p=v.find(key);return p&&!p->null()?p:nullptr;
    };
    const auto flag=[&](const V& v,std::string_view key)->std::optional<bool>{
        const auto* p=get(v,key);return p?std::optional<bool>(p->boolean()):std::nullopt;
    };
    const auto number=[&](const V& v,std::string_view key)->std::optional<double>{
        const auto* p=get(v,key);return p?std::optional<double>(p->finite_number()):std::nullopt;
    };
    const auto text=[](const V& v,std::string_view key){
        auto s=v.at(key).string();
        if(s.empty()||!cd::json::valid_text(s,256))throw std::invalid_argument("Invalid worksheet text");
        return s;
    };
    const auto boolean=[](bool b){return b?"true":"false";};
    const auto checks=[](const auto& map){
        const auto& p=root.at("preflight");
    using C=ChevroletCaptivaDpfPreflight;
    const auto profile=root.at("profile").string();
    if(profile==C::profile){
        if(get(root,"completion"))throw std::invalid_argument("Captiva completion worksheet not supported");
        cd::json::fields(p,{},{ "applicability_confirmed","diagnostic_system_checked","coolant_level_correct","dtc_check_clear","mechanical_condition_clear","dpf_no_soot_leak","workshop_safety","soot_mass_grams"});
        C::Evidence evidence{};
        evidence.applicability_confirmed=flag(p,"applicability_confirmed").value_or(false);
        evidence.diagnostic_system_checked=flag(p,"diagnostic_system_checked");
        evidence.coolant_level_correct=flag(p,"coolant_level_correct");
        evidence.dtc_check_clear=flag(p,"dtc_check_clear");
        evidence.mechanical_condition_clear=flag(p,"mechanical_condition_clear");
        evidence.dpf_no_soot_leak=flag(p,"dpf_no_soot_leak");
        evidence.workshop_safety=flag(p,"workshop_safety");
        evidence.soot_mass_grams=number(p,"soot_mass_grams");
        const auto result=C::assess(evidence);
        return "{\"schema\":\"camarodiag-gm-dpf-worksheet-assessment-v1\",\"profile\":"+cd::json::quote(C::profile)+
            ",\"source\":"+cd::json::quote(C::source)+",\"input_sha256\":"+cd::json::quote(input_sha256)+
            ",\"verification_scope\":\"DECLARED_DOCUMENTARY_EVIDENCE_ONLY\",\"activation_authorized\":false,"
            "\"mode08_binding_verified\":false,\"physical_completion_verified\":false,\"preflight\":{\"all_checks_satisfied\":"+
            boolean(result.all_checks_satisfied())+",\"diagnostic_checks_satisfied\":"+boolean(result.diagnostic_checks_satisfied())+",\"checks\":"+checks(result.checks)+"},\"completion\":null}";
    }
    if(profile!=G::profile)throw std::invalid_argument("Unsupported GM worksheet profile");
    cd::json::fields(p,{},{"applicability_confirmed","active_dtcs","battery_volts","rpm","egt1_c","egt2_c","ect1_c",
        "pedals_released","parked_with_brake","fuel_percent","service_procedure_indicated",
        "workshop_safety_verified","fluid_levels_verified"});
    G::Evidence e{};
    e.applicability_confirmed=flag(p,"applicability_confirmed").value_or(false);
    if(const auto* codes=get(p,"active_dtcs")){
        if(codes->array().size()>256)throw std::invalid_argument("Too many DTCs");
        e.active_dtcs.emplace();
        for(const auto& item:codes->array()){
            const auto& s=item.string();
            if(s.size()!=5||std::string_view("PCBU").find(s[0])==std::string_view::npos||
                s[1]<'0'||s[1]>'3'||s.find_first_not_of("0123456789ABCDEF",2)!=std::string::npos||
                !e.active_dtcs->insert(s).second)throw std::invalid_argument("Invalid or duplicate DTC");
        }
    }
    e.battery_volts=number(p,"battery_volts");e.rpm=number(p,"rpm");
    e.egt1_c=number(p,"egt1_c");e.egt2_c=number(p,"egt2_c");e.ect1_c=number(p,"ect1_c");
    e.pedals_released=flag(p,"pedals_released");e.parked_with_brake=flag(p,"parked_with_brake");
    e.fuel_percent=number(p,"fuel_percent");e.service_procedure_indicated=flag(p,"service_procedure_indicated");
    e.workshop_safety_verified=flag(p,"workshop_safety_verified");e.fluid_levels_verified=flag(p,"fluid_levels_verified");
    const auto pre=G::assess(e);
    const auto sample=[&](const V* row)->std::optional<G::CompletionSample>{
        if(!row)return {};
        cd::json::fields(*row,{"vin","ecu_identity","calibration_id","captured_at_ms"},{"completed_regenerations"});
        const auto* count=get(*row,"completed_regenerations");
        return G::CompletionSample{text(*row,"vin"),text(*row,"ecu_identity"),text(*row,"calibration_id"),
            row->at("captured_at_ms").signed_integer(),count?std::optional<std::int64_t>(count->signed_integer()):std::nullopt};
    };
    std::optional<G::CompletionAssessment> post;
    if(const auto* c=get(root,"completion")){
        cd::json::fields(*c,{},{"before","after","procedure_completed","p2002_verification_passed","post_service_fluid_levels_verified","regeneration_completed_at_ms","p2002_check_started_at_ms","ignition_off_at_ms","ignition_on_at_ms"});
        const auto timestamp=[&](std::string_view key)->std::optional<std::int64_t>{
            const auto* v=get(*c,key);return v?std::optional<std::int64_t>(v->signed_integer()):std::nullopt;
        };
        const G::CompletionEvidence evidence{sample(get(*c,"before")),sample(get(*c,"after")),
            flag(*c,"procedure_completed"),flag(*c,"p2002_verification_passed"),flag(*c,"post_service_fluid_levels_verified"),timestamp("regeneration_completed_at_ms"),timestamp("p2002_check_started_at_ms"),timestamp("ignition_off_at_ms"),timestamp("ignition_on_at_ms")};
        if(e.applicability_confirmed)post=G::assess_completion(evidence);
    }
    std::string out="{";
        for(const auto& [key,value]:map){
            if(out.size()>1)out+=",";
            out+=cd::json::quote(key)+":"+cd::json::quote(value==G::State::SATISFIED?"SATISFIED":
                value==G::State::NOT_SATISFIED?"NOT_SATISFIED":"UNVERIFIED");
        }
        return out+"}";
    };
    std::string out="{\"schema\":\"camarodiag-gm-dpf-worksheet-assessment-v1\",\"profile\":"+cd::json::quote(G::profile)+
        ",\"source\":"+cd::json::quote(G::source)+",\"input_sha256\":"+cd::json::quote(input_sha256)+
        ",\"verification_scope\":\"DECLARED_DOCUMENTARY_EVIDENCE_ONLY\",\"activation_authorized\":false,"
        "\"mode08_binding_verified\":false,\"physical_completion_verified\":false,\"preflight\":{\"all_checks_satisfied\":"+
        boolean(pre.all_checks_satisfied())+",\"checks\":"+checks(pre.checks)+"},\"completion\":";
    if(post)out+="{\"counter_state\":"+cd::json::quote(post->counter_state)+",\"documentary_checks_satisfied\":"+
        boolean(post->documentary_checks_satisfied())+",\"checks\":"+checks(post->checks)+"}";
    else out+="null";
    return out+"}";
}
}
