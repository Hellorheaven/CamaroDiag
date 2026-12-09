#include "j1979_network_history.hpp"
#include <algorithm>
#include <cassert>
#include <fstream>
#include <stdexcept>
using namespace cd::network;
namespace {
constexpr auto vin="1G1FF3D36C9104199";
std::string replace(std::string s,std::string_view a,std::string_view b){
    const auto pos=s.find(a);assert(pos!=std::string::npos);s.replace(pos,a.size(),b);return s;
}
std::string step(std::string_view q,std::string_view r){
    return "{\"request_hex\":\""+std::string(q)+"\",\"response_hex\":\""+std::string(r)+
        "\",\"status\":\"PASSED\",\"duration_ms\":5,\"detail\":null}";
}
std::string physical(){
    const std::vector<std::pair<std::string_view,std::string_view>> rows{
        {"0902","4902013147314646334433364339313034313939"},{"03","4300"},{"07","4700"},{"0A","4A00"},
        {"0100","410008000000"},{"0105","410564"},{"020200","4202000000"},{"0600","460000000000"},
        {"0800","480000000000"},{"0900","490040000000"}};
    std::string s="{\"completed\":true,\"declared_vin\":\""+std::string(vin)+"\",\"observed_vin\":\""+vin+
        "\",\"stop_reason\":null,\"steps\":[";
    for(std::size_t i=0;i<rows.size();++i){if(i)s+=',';s+=step(rows[i].first,rows[i].second);}
    return s+"],\"measurements\":[{\"mode\":1,\"pid\":5,\"name\":\"coolant-temperature\",\"number\":60,\"unit\":\"degC\"}]}";
}
std::string discovery(){
    Frame a{0x7e8,false,false,false,{6,0x41,0,8,0,0,0,0}};
    Frame b=a;b.id=0x7e9;
    return report(replay_discovery(false,true,std::array{a,b},"",20));
}
std::string root(){
    auto p=physical();
    return "{\"schema\":\"camarodiag-functional-j1979-can-network-v1\",\"addressing\":\"11BIT\","
        "\"completed\":true,\"stop_reason\":null,\"declared_vin\":\""+std::string(vin)+
        "\",\"selected_response_ids\":[\"7E8\",\"7E9\"],\"discovery\":"+discovery()+
        ",\"ecu_reports\":[{\"tx_can_id\":\"7E0\",\"rx_can_id\":\"7E8\",\"status\":\"PASSED\",\"report\":"+p+
        "},{\"tx_can_id\":\"7E1\",\"rx_can_id\":\"7E9\",\"status\":\"PASSED\",\"report\":"+p+"}]}";
}
void rejects(const std::string& s){
    bool failed=false;
    try{(void)history::inspect_network(cd::json::parse_report(s),std::string(vin));}catch(const std::exception&){failed=true;}
    assert(failed);
}
}
int main(int argc,char** argv){
    auto data=root();
    // The historical proof command uses this same fixture in its filesystem
    // tests. Keep one fixture definition for application replay and CLI.
    if(argc==3&&std::string_view(argv[1])=="--write-cli-fixture"){
        std::ofstream out(argv[2],std::ios::binary|std::ios::trunc);
        out<<data<<'\n';out.close();return out?0:2;
    }
    if(argc==3&&std::string_view(argv[1])=="--verify-windows-fixtures"){
        const std::string base=argv[2];
        constexpr auto synthetic_vin="1G1FA1RXXR0123456";
        for(const auto variant:{"complete","mismatch","unavailable","cancelled","raw"}){
            std::ifstream in(base+"/"+variant+".json",std::ios::binary);
            if(!in)throw std::runtime_error(std::string("Missing Windows fixture: ")+variant);
            const std::string source((std::istreambuf_iterator<char>(in)),{});
            const std::string_view kind=variant;
            const auto parsed=cd::json::parse_report(source);
            const auto expected_vin=kind=="raw"?std::nullopt:std::optional<std::string>{synthetic_vin};
            const auto checked=history::inspect_network(parsed,expected_vin);
            if(kind=="complete"){
                const auto mutate_report=[&](auto mutation,std::string_view expected_error={}){
                    auto modified=parsed;
                    auto& root=std::get<cd::json::Value::Object>(modified.data);
                    auto& network=std::get<cd::json::Value::Object>(root.at("network").data);
                    auto& ecus=std::get<cd::json::Value::Array>(network.at("ecuReports").data);
                    auto& first=std::get<cd::json::Value::Object>(ecus.front().data);
                    auto& report=std::get<cd::json::Value::Object>(first.at("report").data);
                    mutation(report);
                    bool rejected=false;
                    try{(void)history::inspect_network(modified,expected_vin);}
                    catch(const std::exception& error){rejected=expected_error.empty()||std::string_view(error.what())==expected_error;}
                    assert(rejected);
                };
                for(const auto name:{"inventory","dtcModes","measurements","monitorAndInfoReads",
                    "scaledMonitorRecords","extendedVehicleInfo","statusRecords",
                    "contextualMeasurements","operatingContext","multiSignalRecords"}){
                    mutate_report([&](auto& report){assert(report.erase(name)==1);});
                    mutate_report([&](auto& report){report.at(name)=cd::json::Value{};});
                }
                mutate_report([](auto& report){
                    auto& steps=std::get<cd::json::Value::Array>(report.at("steps").data);
                    auto& first=std::get<cd::json::Value::Object>(steps.front().data);
                    assert(first.erase("applicationEvidence")==1);
                });
                mutate_report([](auto& report){
                    auto& records=std::get<cd::json::Value::Array>(report.at("scaledMonitorRecords").data);
                    auto& first=std::get<cd::json::Value::Object>(records.front().data);
                    assert(first.erase("monitor_key")==1);
                });
                const auto malformed_payload=[&](std::string_view request,std::string response,
                    std::string_view expected_error){
                    mutate_report([&](auto& report){
                        auto& steps=std::get<cd::json::Value::Array>(report.at("steps").data);
                        auto it=std::find_if(steps.begin(),steps.end(),[&](const auto& step){
                            return step.at("requestHex").string()==request;
                        });
                        assert(it!=steps.end());
                        auto& step=std::get<cd::json::Value::Object>(it->data);
                        step["responseHex"]=cd::json::Value{response};
                        step["detail"]=cd::json::Value{};
                    },expected_error);
                };
                malformed_payload("019C","419CFF01","Invalid current native multi-signal record");
                malformed_payload("0908","4908010001","Invalid current native extended InfoType");
                malformed_payload("090D","490D0141","Invalid current native extended InfoType");
                // CALID is correctly counted but begins with an embedded NUL.
                std::string malformed_calid="4904010042434445464748494A4B4C4D4E4F50";
                malformed_payload("0904",malformed_calid,"Invalid current native identification record");
            }
            assert(checked.admission.platform=="J2534"&&checked.rows.size()==2);
            assert(checked.completed==(kind=="complete"||kind=="raw"));
            if(kind=="complete"||kind=="raw"){
                for(const auto& ecu:checked.rows){
                    assert(ecu.status=="PASSED"&&ecu.plan);
                    assert(ecu.plan->initial_vin==synthetic_vin);
                    assert(kind=="raw"?!ecu.plan->final_vin.has_value():ecu.plan->final_vin==synthetic_vin);
                }
                for(const auto& ecu:checked.rows){
                    const auto& p=*ecu.plan;
                    assert(p.current_native_recorded_evidence_verified);
                    assert(cd::json::parse_report(history::plan_report(p)).at("current_native_recorded_evidence_verified").boolean());
                    assert(p.inventories[2].ids==std::vector<unsigned>{1});
                    assert((p.inventories[4].ids==std::vector<unsigned>{2,4,6,8,10,11,13,15}));
                    assert(p.dtcs[0].codes&&p.dtcs[0].codes->size()==40);
                    const auto member=[&](unsigned type){
                        return std::find_if(p.steps.begin(),p.steps.end(),[&](const auto& step){
                            return step.request==history::Bytes{9,static_cast<std::uint8_t>(type)};
                        });
                    };
                    assert(member(4)!=p.steps.end()&&member(4)->detail.size()>256);
                    assert(member(6)!=p.steps.end()&&member(6)->detail.size()>256);
                    assert(p.measurements.size()==1&&p.measurements.front().number==60);
                    const auto derived=cd::json::parse_report(p.derived_summary);
                    const auto& signals=derived.at("multi_signal_records").array();
                    assert(signals.size()==1&&signals.front().at("request_hex").string()=="019C");
                    const auto& oxygen=signals.front().at("signals").array();
                    assert(oxygen.size()==8);
                    assert(oxygen.front().at("name").string()=="oxygen-concentration-bank-1-sensor-3");
                    assert(oxygen.back().at("name").string()=="oxygen-lambda-bank-2-sensor-4");
                    assert(oxygen.front().at("raw_encoded").unsigned_integer()==257);
                    const auto signal_step=std::find_if(p.steps.begin(),p.steps.end(),[](const auto& step){
                        return step.request==history::Bytes{1,0x9c};
                    });
                    assert(signal_step!=p.steps.end()&&signal_step->detail.size()>256);
                    const auto& status=derived.at("status_records").array();
                    assert(status.size()==1&&status.front().at("request_hex").string()=="0165");
                    const auto& gear=status.front().at("states").array();
                    assert(gear.size()==1&&gear.front().at("state").string()=="IN_GEAR");
                    const auto& identities=derived.at("extended_vehicle_info").array();
                    assert(identities.size()==4);
                    assert(identities[0].at("info_type").unsigned_integer()==8);
                    assert(identities[0].at("counter_count").unsigned_integer()==16);
                    assert(identities[0].at("monitors").array().size()==7);
                    assert(identities[0].at("general_denominator").unsigned_integer()==0);
                    assert(identities[0].at("monitors").array().front().at("denominator").unsigned_integer()==0);
                    assert(identities[0].at("monitors").array().front().at("ratio").null());
                    assert(!identities[0].at("monitors").array()[1].at("ratio").null());
                    assert(identities[1].at("info_type").unsigned_integer()==11);
                    assert(identities[1].at("monitors").array().size()==8);
                    assert(identities[2].at("values").array().front().string()=="SYNTHETIC-TRACK01");
                    assert(identities[3].at("values").array().front().string()=="SYNTHETIC-TRACK02");
                    const auto& monitors=derived.at("scaled_monitor_records").array();
                    assert(monitors.size()==3);
                    assert(monitors[0].at("monitor_key").string()=="o2-b1-s1");
                    assert(monitors[1].at("gm_reference_candidate").at("key").string()=="lambda-transition-ratio");
                    assert(!monitors[1].at("gm_reference_candidate").at("applicability_verified").boolean());
                    assert(monitors[1].at("gm_reference_candidate").at("footnote").null());
                    assert(monitors[2].at("additional_scaled_2011").at("unit").string()=="g");
                    assert(monitors[2].at("scaled").null());
                    assert(p.application_evidence_checked==p.steps.size());
                }
                assert(checked.rows[0].plan->dtcs[0].codes->at(0)=="P0123");
                assert(checked.rows[1].plan->dtcs[0].codes->at(0)=="P0456");
            }else{
                const auto expected=kind=="mismatch"?"FINAL_VIN_MISMATCH":
                    kind=="unavailable"?"FINAL_VIN_UNVERIFIED":"CANCELLED";
                assert(checked.stop==expected&&checked.rows[1].status=="NOT_TESTED"&&
                    checked.rows[1].error==expected&&!checked.rows[1].plan);
                assert(kind=="cancelled"?!checked.rows[0].plan.has_value():checked.rows[0].plan.has_value());
            }
        }
        return 0;
    }
    assert(argc==1);
    auto r=history::inspect_network(cd::json::parse_report(data),std::string(vin));
    auto lower=history::inspect_network(cd::json::parse_report(replace(data,"\"addressing\":\"11BIT\"","\"addressing\":\"11bit\"")),std::string(vin));
    assert(lower.completed);
    auto wrapped=history::inspect_network(cd::json::parse_report("{\"network\":"+data+"}"),std::string(vin));
    assert(wrapped.completed&&wrapped.rows.size()==2);
    rejects("{\"physical_vehicle_verified\":true,\"network\":"+data+"}");
    auto only=history::inspect_network(cd::json::parse_report(discovery()),{});
    assert(only.discovery_only&&only.completed&&only.rows.empty());
    const auto native=discovery();
    const auto reject_native=[](const std::string& candidate){
        bool rejected=false;
        try{(void)history::inspect_discovery(cd::json::parse_report(candidate));}
        catch(const std::exception&){rejected=true;}
        assert(rejected);
    };
    reject_native(replace(native,"\"cancelled\":false","\"cancelled\":true"));
    reject_native(replace(native,"\"scope\":\"FUNCTIONAL_PID00_DISCOVERY\"","\"scope\":\"OTHER\""));
    reject_native(replace(native,"\"protocol\":\"SAE-J1979\"","\"protocol\":\"OTHER\""));
    reject_native(replace(native,"\"not_executed\":[\"MODE_04_CLEAR\",\"MODE_08_CONTROL\"]","\"not_executed\":[]"));
    reject_native(replace(native,"\"request\":{","\"ignored_request\":{"));
    reject_native(replace(native,"\"eligible_response_ids\":[\"7E8\",\"7E9\"]","\"eligible_response_ids\":null"));
    reject_native(replace(native,"\"duration_ms\":20","\"elapsed_ms\":20"));
    reject_native(replace(native,"\"ignored_frame_count\":0","\"ignored_frames\":0"));
    reject_native(replace(native,"\"can_id\":\"7DF\"","\"can_id\":\"7E0\""));
    reject_native(replace(native,"\"cancelled\":false","\"cancelled\":false,\"unexpected_claim\":true"));
    // The native replay still supports completed, cancelled and
    // no-responder observations without acquiring physical evidence.
    const auto empty=report(replay_discovery(false,true,{},"",20));
    auto empty_checked=history::inspect_discovery(cd::json::parse_report(empty));
    assert(!empty_checked.discovery.completed&&empty_checked.discovery.stop=="NO_VERIFIED_RESPONDER");
    const auto cancelled=report(replay_discovery(false,false,{},"CANCELLED",0));
    auto cancelled_checked=history::inspect_discovery(cd::json::parse_report(cancelled));
    assert(!cancelled_checked.discovery.completed&&cancelled_checked.discovery.stop=="CANCELLED");
    rejects(replace(data,"\"cancelled\":false","\"cancelled\":true"));
    rejects(replace(data,"\"report\":{\"completed\":true","\"report\":{\"tx_can_id\":\"7E1\",\"completed\":true"));
    assert(r.completed&&r.rows.size()==2&&r.rows[1].plan->measurements[0].number==60);
    rejects(replace(data,"\"supported_pids\":[5]","\"supported_pids\":[6]"));
    rejects(replace(data,"\"observed_vin\":\"1G1FF3D36C9104199\"","\"observed_vin\":\"1G1FF3D36C9104198\""));
    rejects(replace(data,"\"number\":60","\"number\":0"));
    rejects(replace(data,",\"steps\":[",",\"missing_steps\":["));
    auto removed=cd::json::parse_report(data);
    auto& outer=std::get<cd::json::Value::Object>(removed.data);
    auto& rows=std::get<cd::json::Value::Array>(outer.at("ecu_reports").data);
    auto& ecu=std::get<cd::json::Value::Object>(rows.front().data);
    auto& physical_body=std::get<cd::json::Value::Object>(ecu.at("report").data);
    std::get<cd::json::Value::Array>(physical_body.at("steps").data).pop_back();
    rejects(cd::json::serialize(removed));
    rejects(replace(data,"\"selected_response_ids\":[\"7E8\",\"7E9\"]","\"selected_response_ids\":[\"7E9\",\"7E8\"]"));
    rejects(replace(data,"\"selected_response_ids\":[\"7E8\",\"7E9\"]","\"selected_response_ids\":[\"7E8\",\"7E8\"]"));
    rejects(replace(data,"\"selected_response_ids\":[\"7E8\",\"7E9\"]","\"selected_response_ids\":[\"7E8\",\"7EA\"]"));
    rejects(replace(data,"\"request_hex\":\"0105\"","\"request_hex\":\"04\""));
    rejects(replace(data,"\"declared_vin\":\"1G1FF3D36C9104199\"","\"declared_vin\":\"1G1FF3D36C9104198\""));
    auto partial="{\"schema\":\"camarodiag-functional-j1979-can-network-v1\",\"addressing\":\"11BIT\","
        "\"completed\":false,\"stop_reason\":\"SELECTED_RESPONDER_UNVERIFIED\",\"declared_vin\":\""+std::string(vin)+
        "\",\"selected_response_ids\":[\"7EA\"],\"discovery\":"+discovery()+
        ",\"ecu_reports\":[{\"tx_can_id\":\"7E2\",\"rx_can_id\":\"7EA\",\"status\":\"NOT_TESTED\",\"report\":null,\"error\":\"SELECTED_RESPONDER_UNVERIFIED\"}]}";
    auto q=history::inspect_network(cd::json::parse_report(partial),std::string(vin));
    assert(!q.completed&&!q.rows[0].plan);
    assert(q.rows[0].status=="NOT_TESTED"&&q.rows[0].error=="SELECTED_RESPONDER_UNVERIFIED");
    const auto partial_proof=cd::json::parse_report(history::report(q));
    assert(partial_proof.at("ecu_reports").array()[0].at("plan").null());
    rejects(replace(partial,"\"report\":null","\"report\":"+physical()));
    auto windows="{\"schema\":\"camarodiag-functional-j1979-can-network-v1\",\"profile\":33,\"baud\":500000,"
        "\"completed\":true,\"discovery\":"+discovery()+",\"network\":"+data+"}";
    auto w=history::inspect_network(cd::json::parse_report(windows),std::string(vin));
    assert(w.completed&&w.admission.platform=="J2534");
    // The Windows network now preserves the per-ECU final identity
    // contract; legacy reports without the marker still replay above.
    auto modern=cd::json::parse_report(windows);
    auto& network=std::get<cd::json::Value::Object>(
        std::get<cd::json::Value::Object>(modern.data).at("network").data);
    auto& ecus=std::get<cd::json::Value::Array>(network.at("ecu_reports").data);
    for(auto& ecu:ecus){
        auto& body=std::get<cd::json::Value::Object>(
            std::get<cd::json::Value::Object>(ecu.data).at("report").data);
        auto& observations=std::get<cd::json::Value::Array>(body.at("steps").data);
        observations.push_back(observations.front());
        body["nativeFinalIdentityRequired"]=cd::json::Value{true};
        body["finalVinChecked"]=cd::json::Value{true};
        body["finalVin"]=cd::json::Value{std::string(vin)};
        body["identityRechecked"]=cd::json::Value{true};
    }
    const auto modern_checked=history::inspect_network(modern,std::string(vin));
    assert(modern_checked.completed&&modern_checked.rows.size()==2);
    for(const auto& ecu:modern_checked.rows){
        assert(ecu.plan->final_vin==vin);
        assert(!ecu.plan->current_native_recorded_evidence_verified);
    }
    network["nativeNetworkContract"]=cd::json::Value{std::string("PER_ECU_FINAL_VIN_V1")};
    network["durationMs"]=cd::json::Value{cd::json::Integer{"100"}};
    assert(history::inspect_network(modern,std::string(vin)).completed);
    auto modern_json=cd::json::serialize(modern);
    rejects(replace(modern_json,"\"nativeFinalIdentityRequired\":true","\"nativeFinalIdentityRequired\":false"));
    auto interrupted=modern;
    auto& interrupted_root=std::get<cd::json::Value::Object>(interrupted.data);
    auto& interrupted_network=std::get<cd::json::Value::Object>(interrupted_root.at("network").data);
    auto& interrupted_ecus=std::get<cd::json::Value::Array>(interrupted_network.at("ecu_reports").data);
    interrupted_root["completed"]=cd::json::Value{false};
    interrupted_network["completed"]=cd::json::Value{false};
    interrupted_network["stop_reason"]=cd::json::Value{std::string("CANCELLED")};
    for(auto& ecu:interrupted_ecus){
        auto& object=std::get<cd::json::Value::Object>(ecu.data);
        object["status"]=cd::json::Value{std::string("NOT_TESTED")};
        object["error"]=cd::json::Value{std::string("CANCELLED")};
        object["report"]=cd::json::Value{};
    }
    const auto stopped=history::inspect_network(interrupted,std::string(vin));
    assert(!stopped.completed&&stopped.rows.size()==2&&stopped.stop=="CANCELLED");
    auto stopped_json=cd::json::serialize(interrupted);
    rejects(replace(stopped_json,"\"stop_reason\":\"CANCELLED\"","\"stop_reason\":\"BUDGET_EXHAUSTED\""));
    auto changed_tail=interrupted;
    auto& tail=std::get<cd::json::Value::Array>(std::get<cd::json::Value::Object>(
        std::get<cd::json::Value::Object>(changed_tail.data).at("network").data).at("ecu_reports").data);
    std::get<cd::json::Value::Object>(tail.back().data)["error"]=cd::json::Value{std::string("BUDGET_EXHAUSTED")};
    rejects(cd::json::serialize(changed_tail));
    interrupted_ecus.pop_back();
    rejects(cd::json::serialize(interrupted));
    rejects(replace(modern_json,"\"identityRechecked\":true","\"identityRechecked\":false"));
    rejects(replace(modern_json,"\"finalVinChecked\":true","\"finalVinChecked\":false"));
    rejects(replace(modern_json,"\"finalVin\":\"1G1FF3D36C9104199\"","\"finalVin\":\"2G1FF3D36C9104199\""));
    // Without an independently identified Windows network scope the
    // nested marker cannot authorize a different replay sequence.
    rejects(cd::json::serialize(cd::json::Value{network}));

    rejects(replace(windows,"\"ignored_frame_count\":0","\"ignored_frame_count\":1"));
    auto proof=cd::json::parse_report(history::report(r,"sha"));
    assert(!proof.at("derived_projections_verified").boolean()&&!proof.at("current_authorization_verified").boolean());
}
