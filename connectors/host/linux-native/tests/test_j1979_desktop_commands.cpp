#include "j1979_live_options.hpp"
#include "j1979_desktop_commands.hpp"
#include "gds_calibration_history_preview.hpp"
#include <algorithm>
#include <cassert>
#include <cstdlib>
#include <filesystem>
#include <fstream>
#include <set>
#include <stdexcept>
#include <unistd.h>
using namespace cd::desktop;
namespace {
const Operation& find(std::string_view id){
    const auto& all=operations();
    const auto p=std::find_if(all.begin(),all.end(),[&](const auto& o){return o.id==id;});
    assert(p!=all.end());return *p;
}
template<class F>void rejects(F f){bool denied=false;try{f();}catch(const std::invalid_argument&){denied=true;}assert(denied);}
}
int main(){
    // Same synthetic history used by the Android and Windows preview fixtures.
    {
        std::string hex="0000"
            "010203040000ACC000"
            "010203040001ACC000"
            "010203040000ACC001"
            "050607080000000000"
            "05060708FFFFFFFF00";
        hex+=std::string(54,'0');
        hex+="FFFFFFFFFFFFFFFF00FFFFFFFFFFFFFFFF00";
        const auto p=cd::gds_history::decode(hex,"per-slot","be");
        assert(p);
        const auto json=cd::gds_history::json(*p);
        assert(json.find("\"repeated_references\":[{\"calibration_number\":16909060,\"slot_indices\":[1,2,3],\"distinct_cvns\":[44224,109760],\"cvns_hex\":[\"0000ACC0\",\"0001ACC0\"],\"has_different_raw_cvns\":true},{\"calibration_number\":84281096,\"slot_indices\":[4,5],\"distinct_cvns\":[0,4294967295],\"cvns_hex\":[\"00000000\",\"FFFFFFFF\"],\"has_different_raw_cvns\":true}]")!=std::string::npos);
        const auto equal=cd::gds_history::decode("0000" + std::string("010203040000ACC000010203040000ACC000") + std::string(144,'0'),"global","be");
        assert(equal);
        const auto equal_json=cd::gds_history::json(*equal);
        assert(equal_json.find("\"slot_indices\":[1,2],\"distinct_cvns\":[44224],\"cvns_hex\":[\"0000ACC0\"],\"has_different_raw_cvns\":false")!=std::string::npos);
    }
    for(const auto* name:{"can-live","elm-live","legacy-live"}){
        const auto& fields=find(name).fields;
        const auto quiet=std::find_if(fields.begin(),fields.end(),[](const auto& field){return field.key=="quiet";});
        assert(quiet!=fields.end()&&quiet->flag=="--quiet"&&!quiet->required);
    }

    unsigned milliseconds=99;
    assert(cd::liveoptions::seconds_ms("1.125",milliseconds)&&milliseconds==1125);
    assert(cd::liveoptions::seconds_ms("0.1000",milliseconds)&&milliseconds==100);
    assert(cd::liveoptions::seconds_ms("600",milliseconds)&&milliseconds==600000);
    for(auto invalid:{"0","600.001","1.0001","NaN","-1","1e2","1,5","1.","999999999999",""})
        assert(!cd::liveoptions::seconds_ms(invalid,milliseconds));

    char name[]="/tmp/camarodiag-desktop-XXXXXX";
    assert(mkdtemp(name));
    const std::string directory=name;
    Values values{{"interface","can0"},{"tx","7E0"},{"rx","7E8"},{"vin","1G1FA1RXXR0123456"},
        {"pids","0C 0D"},{"cycles","30"},{"interval","1000"},{"journal",directory+"/session.scj"},{"output",directory+"/report.json"}};
    auto ready=prepare(find("can-live"),values);
    assert(ready.physical&&ready.args.front()=="--j1979-live"&&ready.args.back()=="--confirm-physical-channel");
    assert(std::count(ready.args.begin(),ready.args.end(),"--pid")==2);
    assert(preview(ready).find("'--j1979-live'")!=std::string::npos);
    auto bad=values;bad["tx"]="7DF";rejects([&]{(void)prepare(find("can-live"),bad);});
    bad=values;bad["pids"]="0C 0C";rejects([&]{(void)prepare(find("can-live"),bad);});
    bad=values;bad["pids"]="00";rejects([&]{(void)prepare(find("can-live"),bad);});
    bad=values;bad["vin"]="invalid";rejects([&]{(void)prepare(find("can-live"),bad);});
    bad=values;bad["output"]=bad["journal"];rejects([&]{(void)prepare(find("can-live"),bad);});
    bad=values;bad["write"]="04";rejects([&]{(void)prepare(find("can-live"),bad);});
    bad=values;bad["journal"]="";rejects([&]{(void)prepare(find("can-live"),bad);});
    bad=values;bad["output"]=directory;rejects([&]{(void)prepare(find("can-live"),bad);});
    auto numeric=values;
    numeric["numeric-output"]=directory+"/numeric.json";numeric["csv-output"]=directory+"/samples.csv";
    ready=prepare(find("can-live"),numeric);
    assert(std::count(ready.args.begin(),ready.args.end(),"--projection-output")==1);
    assert(std::count(ready.args.begin(),ready.args.end(),"--csv")==1);
    numeric["csv-output"]=numeric["journal"];rejects([&]{(void)prepare(find("can-live"),numeric);});
    auto manipulated=find("can-live");manipulated.command="--j1979-maintenance-can";
    assert(prepare(manipulated,values).args.front()=="--j1979-live");
    Values scan{{"interface","can0"},{"tx","7E0"},{"rx","7E8"},{"vin",values["vin"]},
        {"journal",directory+"/scan.scj"},{"output",directory+"/scan.json"}};
    auto scan_ready=prepare(find("can-scan"),scan);
    assert(scan_ready.physical&&scan_ready.args.front()=="--j1979-can");
    assert(std::count(scan_ready.args.begin(),scan_ready.args.end(),"--vin")==1);
    assert(std::count(scan_ready.args.begin(),scan_ready.args.end(),"--journal")==1);
    // The native counterpart of the former Python scan CLI is reachable
    // directly from the Linux desktop, without a second physical campaign.
    Values physical_scan{{"interface","can0"},{"tx","7E0"},{"rx","7E8"},
        {"vin",values["vin"]},{"budget","180000"},{"output",directory+"/physical.json"},
        {"historical-output",directory+"/historical-projections.json"}};
    const auto physical_ready=prepare(find("can-physical-scan"),physical_scan);
    assert(physical_ready.physical&&consent_for(find("can-physical-scan"))==Consent::read);
    assert((physical_ready.args==std::vector<std::string>{"scan-can","--interface","can0",
        "--tx","7E0","--rx","7E8","--vin",values["vin"],"--budget-ms","180000",
        "--output",physical_scan["output"],"--historical-output",physical_scan["historical-output"],
        "--confirm-physical-channel"}));
    auto physical_bad=physical_scan;
    physical_bad["historical-output"]=physical_bad["output"];
    rejects([&]{(void)prepare(find("can-physical-scan"),physical_bad);});
    physical_bad=physical_scan;physical_bad["discover-vin"]="true";
    rejects([&]{(void)prepare(find("can-physical-scan"),physical_bad);});
    physical_bad.erase("vin");
    assert(prepare(find("can-physical-scan"),physical_bad).physical);
    physical_bad["discover-vin"]="false";
    rejects([&]{(void)prepare(find("can-physical-scan"),physical_bad);});
    physical_bad=physical_scan;physical_bad["tx"]="7DF";
    rejects([&]{(void)prepare(find("can-physical-scan"),physical_bad);});
    physical_bad=physical_scan;physical_bad.erase("historical-output");
    assert(prepare(find("can-physical-scan"),physical_bad).physical);
    const auto link_info=prepare(find("inspect-can-link"),Values{{"interface","can0"}});
    assert(!link_info.physical&&consent_for(find("inspect-can-link"))==Consent::none);
    assert((link_info.args==std::vector<std::string>{"--inspect-socketcan-link","--interface","can0"}));
    Values passive{{"interface","can0"},{"baud","33333"},{"duration","10000"},{"output",directory+"/swcan.csv"}};
    const auto passive_invocation=prepare(find("capture-can-passive"),passive);
    assert(!passive_invocation.physical&&consent_for(find("capture-can-passive"))==Consent::none);
    assert((passive_invocation.args==std::vector<std::string>{"--capture-socketcan-passive","--interface","can0",
        "--baud","33333","--duration-ms","10000","--output",directory+"/swcan.csv"}));
    auto bad_passive=passive;bad_passive["baud"]="33334";
    rejects([&]{(void)prepare(find("capture-can-passive"),bad_passive);});
    bad_passive=passive;bad_passive["duration"]="60001";
    rejects([&]{(void)prepare(find("capture-can-passive"),bad_passive);});
    bad_passive=passive;bad_passive["tx"]="7E0";
    rejects([&]{(void)prepare(find("capture-can-passive"),bad_passive);});
    Values gm{{"interface","can0"},{"tx","7E0"},{"rx","7E8"},{"vin",values["vin"]},
        {"output",directory+"/gm-identity.json"}};
    const auto gm_command=prepare(find("gm-identity"),gm);
    assert(gm_command.physical&&consent_for(find("gm-identity"))==Consent::read);
    assert((gm_command.args==std::vector<std::string>{"probe-gmlan-identity","--interface","can0",
        "--tx","7E0","--rx","7E8","--vin",values["vin"],"--output",directory+"/gm-identity.json",
        "--confirm-physical-channel"}));
    Values flex{{"interface","can0"},{"vin",values["vin"]},{"output",directory+"/flexfuel-vat.json"}};
    const auto candidate=prepare(find("gm-flexfuel-vat"),flex);
    assert(candidate.physical&&consent_for(find("gm-flexfuel-vat"))==Consent::read);
    assert((candidate.args==std::vector<std::string>{"probe-gmlan-identity","--interface","can0",
        "--vin",values["vin"],"--output",directory+"/flexfuel-vat.json","--tx","7E0","--rx","7E8",
        "--flexfuel-candidates","--confirm-physical-channel"}));
    auto wrong_flex=flex;wrong_flex["tx"]="7DF";
    rejects([&]{(void)prepare(find("gm-flexfuel-vat"),wrong_flex);});
    wrong_flex=flex;wrong_flex.erase("vin");
    rejects([&]{(void)prepare(find("gm-flexfuel-vat"),wrong_flex);});
    auto wrong_gm=gm;wrong_gm["tx"]="7DF";
    rejects([&]{(void)prepare(find("gm-identity"),wrong_gm);});
    wrong_gm=gm;wrong_gm.erase("vin");
    rejects([&]{(void)prepare(find("gm-identity"),wrong_gm);});
    auto discovering=scan;
    discovering["discover-vin"]="true";
    rejects([&]{(void)prepare(find("can-scan"),discovering);});
    discovering.erase("vin");
    const auto journaled_discovery=prepare(find("can-scan"),discovering);
    assert(std::count(journaled_discovery.args.begin(),journaled_discovery.args.end(),"--journal")==1);
    assert(std::count(journaled_discovery.args.begin(),journaled_discovery.args.end(),"--discover-vin")==1);
    discovering.erase("journal");
    auto discovery_ready=prepare(find("can-scan"),discovering);
    assert(discovery_ready.physical&&discovery_ready.args.back()=="--confirm-physical-channel");
    assert(std::count(discovery_ready.args.begin(),discovery_ready.args.end(),"--discover-vin")==1);
    assert(std::find(discovery_ready.args.begin(),discovery_ready.args.end(),"--vin")==discovery_ready.args.end());
    assert(std::find(discovery_ready.args.begin(),discovery_ready.args.end(),"--journal")==discovery_ready.args.end());
    discovering["discover-vin"]="false";
    rejects([&]{(void)prepare(find("can-scan"),discovering);});
    auto no_journal=scan;no_journal.erase("journal");
    rejects([&]{(void)prepare(find("can-scan"),no_journal);});

    Values network{{"interface","can0"},{"targets","7E8 7E9"},{"vin",values["vin"]},
        {"directory",directory+"/journals"},{"output",directory+"/network.json"}};
    ready=prepare(find("can-network"),network);
    assert(ready.args.back()=="--confirm-functional-scope"&&std::count(ready.args.begin(),ready.args.end(),"--rx")==2);
    network["targets"]="7E8 18DAF110";rejects([&]{(void)prepare(find("can-network"),network);});
    network["targets"]="18DAF110 18DAF1EF";network["extended"]="true";
    ready=prepare(find("can-network"),network);
    assert(std::count(ready.args.begin(),ready.args.end(),"--rx")==2);
    for(auto forbidden:{"18DAF1F0","18DAF1FE","18DAF1FF","7E8"}){
        network["targets"]=forbidden;
        rejects([&]{(void)prepare(find("can-network"),network);});
    }
    network["targets"]="7E8";network["extended"]="false";
    network["budget"]="1000";
    rejects([&]{(void)prepare(find("can-network"),network);});
    network["window"]="1000";
    ready=prepare(find("can-network"),network);
    assert(std::count(ready.args.begin(),ready.args.end(),"--budget-ms")==1);
    assert(std::count(ready.args.begin(),ready.args.end(),"--window-ms")==1);
    network["window"]="1001";
    rejects([&]{(void)prepare(find("can-network"),network);});
    network["budget"]="180000";network["window"]="1500";
    auto network_discovery=network;network_discovery["discover-vin"]="true";
    rejects([&]{(void)prepare(find("can-network"),network_discovery);});
    network_discovery.erase("vin");
    const auto journaled_network=prepare(find("can-network"),network_discovery);
    assert(std::count(journaled_network.args.begin(),journaled_network.args.end(),"--journal-directory")==1);
    assert(std::count(journaled_network.args.begin(),journaled_network.args.end(),"--discover-vin")==1);
    network_discovery.erase("directory");
    const auto raw_network=prepare(find("can-network"),network_discovery);
    assert(raw_network.physical&&raw_network.args.back()=="--confirm-functional-scope");
    assert(std::count(raw_network.args.begin(),raw_network.args.end(),"--discover-vin")==1);
    assert(std::find(raw_network.args.begin(),raw_network.args.end(),"--vin")==raw_network.args.end());
    assert(std::find(raw_network.args.begin(),raw_network.args.end(),"--journal-directory")==raw_network.args.end());
    network_discovery["discover-vin"]="false";
    rejects([&]{(void)prepare(find("can-network"),network_discovery);});
    auto no_directory=network;no_directory.erase("directory");
    rejects([&]{(void)prepare(find("can-network"),no_directory);});
    Values offline{{"journal",directory+"/absent.scj"},{"tx","7E0"},{"rx","7E8"},{"vin",values["vin"]},{"output",directory+"/proof.json"}};
    rejects([&]{(void)prepare(find("inspect-scj"),offline);});
    Values freeze{{"interface","can0"},{"tx","7E0"},{"rx","7E8"},{"vin",values["vin"]},
        {"frames","0"},{"pids","C"},{"capture",directory+"/freeze.cf"},{"output",directory+"/freeze.json"}};
    ready=prepare(find("can-freeze"),freeze);
    assert(std::find(ready.args.begin(),ready.args.end(),"00")!=ready.args.end());
    assert(std::find(ready.args.begin(),ready.args.end(),"0C")!=ready.args.end());
    freeze["pids"]="02";rejects([&]{(void)prepare(find("can-freeze"),freeze);});
    freeze["pids"]="0C";freeze["tx"]="18DA10F1";freeze["rx"]="18DAF110";
    rejects([&]{(void)prepare(find("can-freeze"),freeze);});
    freeze["extended"]="true";assert(prepare(find("can-freeze"),freeze).physical);
    // Every command ID and CLI command is unique; every invocation has a destination.
    std::set<std::string> operation_ids;
    for(const auto& op:operations()){
        assert(operation_ids.insert(op.id).second);
        assert(!op.command.empty()); // Multiple UI operations may share a CLI command.
        std::set<std::string> fields;
        for(const auto& field:op.fields){
            assert(fields.insert(field.key).second);
            if(field.key=="output")assert(field.kind==FieldKind::output_file);
        }
        // Some read-only inspection commands return their result on stdout.
        if(!op.physical)assert(op.confirmation.empty());
    }
    const auto capture=directory+"/native.cl";
    const auto report=directory+"/native.json";
    const auto second=directory+"/second.json";
    for(const auto& path:{capture,report,second}){std::ofstream file(path);file<<"fixture";}
    const auto proof=directory+"/verified.json";
    Values history_export{{"capture",capture},{"vehicle","Camaro"},{"ecu","ECM"},{"connector","USB"},{"output",proof}};
    assert((prepare(find("export-cj1-history"),history_export).args==std::vector<std::string>{
        "export-j1979-capture","--input",capture,"--vehicle","Camaro","--ecu","ECM","--connector","USB","--output",proof}));
    history_export["vin"]=values["vin"];
    assert(!prepare(find("export-cj1-history"),history_export).physical);
    history_export["output"]=capture;
    rejects([&]{(void)prepare(find("export-cj1-history"),history_export);});
    Values verify{{"capture",capture},{"report",report},{"output",proof},{"vin",values["vin"]}};
    ready=prepare(find("verify-native-live"),verify);
    assert(!ready.physical&&ready.confirmation.empty());
    assert((ready.args==std::vector<std::string>{"--verify-j1979-live-native",capture,report,proof,values["vin"]}));
    // Offline historical/native inspections use explicit independent scopes and exact CLI argument order.
    Values can_plan{{"tx","7E0"},{"rx","7E8"},{"vin",values["vin"]},{"report",report},{"output",proof}};
    for(const auto& [id,command]:std::vector<std::pair<std::string,std::string>>{
        {"inspect-can-plan","--inspect-j1979-native-can-plan"},
        {"inspect-dpf-report","--inspect-j1979-dpf-report"},
        {"inspect-can-live-report","--inspect-j1979-native-live"}}){
        const auto inv=prepare(find(id),can_plan);
        assert(!inv.physical&&inv.confirmation.empty());
        assert((inv.args==std::vector<std::string>{command,"7E0","7E8",values["vin"],report,proof}));
        auto invalid=can_plan;invalid["rx"]="7E9";rejects([&]{(void)prepare(find(id),invalid);});
        invalid=can_plan;invalid.erase("vin");rejects([&]{(void)prepare(find(id),invalid);});
        invalid=can_plan;invalid["output"]=report;rejects([&]{(void)prepare(find(id),invalid);});
    }
    auto dpf_comparison=can_plan;dpf_comparison["second-report"]=second;
    const auto dpf_inv=prepare(find("compare-dpf-reports"),dpf_comparison);
    assert(!dpf_inv.physical&&dpf_inv.confirmation.empty());
    assert((dpf_inv.args==std::vector<std::string>{"--compare-j1979-dpf-reports",
        "7E0","7E8",values["vin"],report,second,proof}));
    auto bad_dpf=dpf_comparison;bad_dpf["second-report"]=report;
    rejects([&]{(void)prepare(find("compare-dpf-reports"),bad_dpf);});
    bad_dpf=dpf_comparison;bad_dpf.erase("second-report");
    rejects([&]{(void)prepare(find("compare-dpf-reports"),bad_dpf);});
    bad_dpf=dpf_comparison;bad_dpf["output"]=second;
    rejects([&]{(void)prepare(find("compare-dpf-reports"),bad_dpf);});
    Values raw_can_discovery{{"tx","7E0"},{"rx","7E8"},{"report",report},{"output",proof}};
    const auto raw_inspection=prepare(find("inspect-can-vin-discovery"),raw_can_discovery);
    assert(!raw_inspection.physical&&raw_inspection.confirmation.empty());
    assert((raw_inspection.args==std::vector<std::string>{
        "--inspect-j1979-native-can-discovery","7E0","7E8",report,proof}));
    auto invalid_discovery=raw_can_discovery;invalid_discovery["rx"]="7E9";
    rejects([&]{(void)prepare(find("inspect-can-vin-discovery"),invalid_discovery);});
    invalid_discovery=raw_can_discovery;invalid_discovery["vin"]=values["vin"];
    rejects([&]{(void)prepare(find("inspect-can-vin-discovery"),invalid_discovery);});
    invalid_discovery=raw_can_discovery;invalid_discovery["output"]=report;
    rejects([&]{(void)prepare(find("inspect-can-vin-discovery"),invalid_discovery);});
    for(const std::string id:{"inspect-scj","recover-scj","verify-scj","verify-network"}){
        Values scope{{"output",proof},{"discover-vin","true"}};
        if(id=="verify-network"){
            scope["report"]=report;scope["directory"]=directory;scope["interface"]="can0";
        }else{
            scope["journal"]=report;scope["tx"]="7E0";scope["rx"]="7E8";
            if(id=="verify-scj")scope["report"]=directory+"/distinct-report.json";
        }
        // Verify-scj needs distinct existing inputs; use a separate fixture.
        if(id=="verify-scj"){
            std::ofstream distinct(scope["report"]);distinct<<"{}";distinct.close();
        }
        const auto prepared=prepare(find(id),scope);
        assert(!prepared.physical&&std::count(prepared.args.begin(),prepared.args.end(),"--discover-vin")==1);
        assert(std::find(prepared.args.begin(),prepared.args.end(),"--vin")==prepared.args.end());
        scope["vin"]=values["vin"];
        rejects([&]{(void)prepare(find(id),scope);});
        scope["discover-vin"]="false";
        const auto declared=prepare(find(id),scope);
        assert(std::count(declared.args.begin(),declared.args.end(),"--vin")==1);
        scope.erase("vin");
        rejects([&]{(void)prepare(find(id),scope);});
        if(id=="verify-scj")std::filesystem::remove(scope["report"]);
    }
    Values network_report{{"report",report},{"output",proof}};
    auto inspect_network=prepare(find("verify-network-report"),network_report);
    assert(!inspect_network.physical);
    assert((inspect_network.args==std::vector<std::string>{"verify-network","--report",report,"--output",proof}));
    network_report["vin"]=values["vin"];
    assert((prepare(find("verify-network-report"),network_report).args==std::vector<std::string>{
        "verify-network","--report",report,"--vin",values["vin"],"--output",proof}));
    Values historical_network{{"vin",values["vin"]},{"report",report},{"output",proof}};
    assert((prepare(find("inspect-historical-network"),historical_network).args==
        std::vector<std::string>{"--inspect-j1979-historical-can-network",values["vin"],report,proof}));
    auto historical_plan=historical_network;
    historical_plan["order"]="historical";
    assert((prepare(find("inspect-historical-can-plan"),historical_plan).args==
        std::vector<std::string>{"--inspect-j1979-historical-can-plan","historical",values["vin"],report,proof}));
    historical_plan["order"]="android";
    assert(prepare(find("inspect-historical-can-plan"),historical_plan).args[1]=="android");
    auto socketcan=historical_plan;
    socketcan["order"]="socketcan";
    const auto socketcan_bound=prepare(find("inspect-historical-can-plan"),socketcan);
    assert(!socketcan_bound.physical&&socketcan_bound.confirmation.empty());
    assert((socketcan_bound.args==std::vector<std::string>{
        "--inspect-j1979-historical-can-plan","socketcan",values["vin"],report,proof}));
    socketcan.erase("vin");
    assert((prepare(find("inspect-historical-can-plan"),socketcan).args==std::vector<std::string>{
        "--inspect-j1979-historical-can-plan","socketcan","-",report,proof}));
    for(const auto* order:{"historical","android"}){
        auto missing_vin=socketcan;missing_vin["order"]=order;
        rejects([&]{(void)prepare(find("inspect-historical-can-plan"),missing_vin);});
    }
    auto explicit_sentinel=socketcan;explicit_sentinel["vin"]="-";
    rejects([&]{(void)prepare(find("inspect-historical-can-plan"),explicit_sentinel);});
    auto socketcan_alias=socketcan;socketcan_alias["output"]=report;
    rejects([&]{(void)prepare(find("inspect-historical-can-plan"),socketcan_alias);});
    historical_plan["order"]="automatic";
    rejects([&]{(void)prepare(find("inspect-historical-can-plan"),historical_plan);});
    historical_plan.erase("order");
    rejects([&]{(void)prepare(find("inspect-historical-can-plan"),historical_plan);});
    Values discovery{{"report",report},{"output",proof}};
    assert((prepare(find("inspect-can-discovery-report"),discovery).args==
        std::vector<std::string>{"--inspect-j1979-can-discovery-report",report,proof}));
    assert((prepare(find("inspect-historical-legacy-discovery"),discovery).args==
        std::vector<std::string>{"--inspect-j1979-historical-legacy-discovery",report,proof}));
    Values bound{{"protocol","2"},{"source","10"},{"vin",values["vin"]},
        {"discovery",report},{"capture",capture},{"output",proof}};
    const auto binding=prepare(find("bind-historical-legacy-discovery"),bound);
    assert(!binding.physical&&binding.confirmation.empty());
    assert((binding.args==std::vector<std::string>{
        "--bind-j1979-historical-legacy-discovery","2","10",values["vin"],report,capture,proof}));
    auto wrong_binding=bound;wrong_binding["source"]="F1";
    rejects([&]{(void)prepare(find("bind-historical-legacy-discovery"),wrong_binding);});
    wrong_binding=bound;wrong_binding["capture"]=report;
    rejects([&]{(void)prepare(find("bind-historical-legacy-discovery"),wrong_binding);});
    wrong_binding=bound;wrong_binding["protocol"]="6";
    rejects([&]{(void)prepare(find("bind-historical-legacy-discovery"),wrong_binding);});
    assert((prepare(find("verify-native-freeze-capture"),verify).args==
        std::vector<std::string>{"--verify-j1979-freeze-native",capture,report,proof,values["vin"]}));
    Values history{{"vin",values["vin"]},{"report",report},{"output",proof}};
    auto history_inv=prepare(find("inspect-can-maintenance-history"),history);
    assert(!history_inv.physical&&history_inv.confirmation.empty());
    assert((history_inv.args==std::vector<std::string>{
        "--inspect-j1979-historical-can-maintenance",values["vin"],report,"-",proof}));
    history["baseline"]=second;
    assert((prepare(find("inspect-can-maintenance-history"),history).args==std::vector<std::string>{
        "--inspect-j1979-historical-can-maintenance",values["vin"],report,second,proof}));
    history["baseline"]="-";rejects([&]{(void)prepare(find("inspect-can-maintenance-history"),history);});
    history.erase("baseline");
    assert((prepare(find("inspect-legacy-maintenance-evidence"),history).args==std::vector<std::string>{
        "--inspect-j1979-legacy-maintenance",values["vin"],report,"-","-",proof}));
    history["baseline"]=second;history["intent"]=capture;
    assert((prepare(find("inspect-legacy-maintenance-evidence"),history).args==std::vector<std::string>{
        "--inspect-j1979-legacy-maintenance",values["vin"],report,second,capture,proof}));
    const auto compatible_legacy=prepare(find("verify-legacy-mutation"),history);
    assert(!compatible_legacy.physical&&
        (compatible_legacy.args==std::vector<std::string>{"verify-legacy-mutation","--report",report,
            "--baseline",second,"--intent",capture,"--vin",values["vin"],"--output",proof}));
    auto old_legacy=history;old_legacy.erase("intent");
    assert((prepare(find("verify-legacy-mutation"),old_legacy).args==std::vector<std::string>{
        "verify-legacy-mutation","--report",report,"--baseline",second,"--vin",values["vin"],"--output",proof}));
    auto duplicated=history;duplicated["intent"]=second;
    rejects([&]{(void)prepare(find("verify-legacy-mutation"),duplicated);});
    history["intent"]=second;rejects([&]{(void)prepare(find("inspect-legacy-maintenance-evidence"),history);});
    history["intent"]=capture;history.erase("baseline");
    assert(prepare(find("inspect-legacy-maintenance-evidence"),history).args[3]=="-");
    Values raw_discovery{{"protocol","2"},{"raw-response",report},{"raw-probe",second},{"output",proof}};
    auto raw_inv=prepare(find("replay-legacy-discovery-raw"),raw_discovery);
    assert((raw_inv.args==std::vector<std::string>{"--inspect-j1979-legacy-discovery","2",report,second,proof}));
    raw_discovery["raw-probe"]=report;
    rejects([&]{(void)prepare(find("replay-legacy-discovery-raw"),raw_discovery);});
    Values compat{{"capture",capture},{"vin",values["vin"]},{"output",proof}};
    assert((prepare(find("csv-cl1-raw"),compat).args==std::vector<std::string>{
        "--export-j1979-live-native-raw-csv",capture,values["vin"],proof}));
    assert((prepare(find("project-cl1-compat"),compat).args==std::vector<std::string>{
        "--project-j1979-live-native",capture,values["vin"],proof}));
    assert((prepare(find("csv-cl1-compat"),compat).args==std::vector<std::string>{
        "--export-j1979-live-native-values-csv",capture,values["vin"],proof}));
    compat["csv"]=report;
    assert((prepare(find("verify-cl1-csv-compat"),compat).args==std::vector<std::string>{
        "--verify-j1979-live-native-values-csv",capture,values["vin"],report,proof}));
    assert((prepare(find("verify-cl1-raw"),compat).args==std::vector<std::string>{
        "--verify-j1979-live-native-raw-csv",capture,values["vin"],report,proof}));
    compat["csv"]=capture;
    rejects([&]{(void)prepare(find("verify-cl1-raw"),compat);});
    compat.erase("csv");
    compat["projection"]=report;
    assert((prepare(find("verify-cl1-compat"),compat).args==std::vector<std::string>{
        "--verify-j1979-live-native-projection",capture,values["vin"],report,proof}));
    compat["projection"]=capture;rejects([&]{(void)prepare(find("verify-cl1-compat"),compat);});
    const auto normative=directory+"/reference.pdf",catalogue=directory+"/catalogue.json";
    for(const auto& path:{normative,catalogue}){std::ofstream file(path);file<<"synthetic fixture";}
    const std::string pin(64,'a');
    Values cat{{"catalogue-kind","live"},{"catalogue",catalogue},{"reference",normative},{"pin",pin},{"output",proof}};
    assert((prepare(find("inspect-catalogue"),cat).args==std::vector<std::string>{
        "--inspect-j1979-catalogue","live",catalogue,normative,pin,proof}));
    cat["catalogue-kind"]="cl1";cat["capture"]=capture;cat["vin"]=values["vin"];
    assert((prepare(find("project-catalogue"),cat).args==std::vector<std::string>{
        "--project-j1979-catalogue","cl1",catalogue,normative,pin,capture,values["vin"],proof}));
    cat["projection"]=report;
    assert((prepare(find("verify-catalogue"),cat).args==std::vector<std::string>{
        "--verify-j1979-catalogue","cl1",catalogue,normative,pin,capture,values["vin"],report,proof}));
    assert(prepare(find("verify-catalogue-csv"),cat).args.front()=="--verify-j1979-catalogue-csv");
    auto csv_cat=cat;csv_cat.erase("projection");
    assert(prepare(find("csv-catalogue"),csv_cat).args.front()=="--export-j1979-catalogue-csv");
    cat["catalogue-kind"]="llr1";
    rejects([&]{(void)prepare(find("verify-catalogue"),cat);});
    cat["protocol"]="2";cat["source"]="10";
    const auto legacy_catalogue=prepare(find("verify-catalogue"),cat);
    assert(legacy_catalogue.args[legacy_catalogue.args.size()-2]=="2"&&legacy_catalogue.args.back()=="10"&&!legacy_catalogue.physical);
    cat["catalogue-kind"]="lj1";
    assert(prepare(find("verify-catalogue"),cat).args[1]=="lj1");
    cat["catalogue-kind"]="cf1";rejects([&]{(void)prepare(find("verify-catalogue"),cat);});
    cat.erase("protocol");cat.erase("source");cat["pin"]=std::string(64,'G');
    rejects([&]{(void)prepare(find("verify-catalogue"),cat);});
    cat["pin"]=pin;cat["catalogue-kind"]="scj1";
    rejects([&]{(void)prepare(find("verify-catalogue"),cat);});
    cat["tx"]="7E0";cat["rx"]="7E8";
    auto can_cat=prepare(find("verify-catalogue"),cat);
    assert(can_cat.args[can_cat.args.size()-2]=="7E0"&&can_cat.args.back()=="7E8");
    cat["catalogue-kind"]="report";
    assert((prepare(find("verify-catalogue"),cat).args==std::vector<std::string>{
        "--verify-j1979-catalogue","report",catalogue,normative,pin,capture,values["vin"],report,proof,"7E0","7E8"}));
    cat["catalogue-kind"]="historical-can";
    assert(prepare(find("verify-catalogue"),cat).args[1]=="historical-can");
    cat["profile"]="6";rejects([&]{(void)prepare(find("verify-catalogue"),cat);});
    cat.erase("profile");cat["catalogue-kind"]="historical-legacy";
    rejects([&]{(void)prepare(find("verify-catalogue"),cat);});
    cat.erase("tx");cat.erase("rx");cat["protocol"]="2";cat["source"]="10";
    const auto historical=prepare(find("verify-catalogue"),cat);
    assert(historical.args[1]=="historical-legacy"&&historical.args.back()=="10"&&!historical.physical);
    cat.erase("protocol");cat.erase("source");cat["tx"]="7E0";cat["rx"]="7E8";
    cat["catalogue-kind"]="ecp1";
    rejects([&]{(void)prepare(find("verify-catalogue"),cat);});
    cat["profile"]="6";
    assert(prepare(find("verify-catalogue"),cat).args.back()=="6");
    cat["profile"]="7";rejects([&]{(void)prepare(find("verify-catalogue"),cat);});
    cat["profile"]="6";cat["reference"]=catalogue;
    rejects([&]{(void)prepare(find("verify-catalogue"),cat);});
    Values live_evidence{{"scj",capture},{"tx","7E0"},{"rx","7E8"},{"vin",values["vin"]},{"output",proof}};
    assert(prepare(find("project-live-evidence"),live_evidence).args.front()=="project-live-evidence");
    assert(prepare(find("csv-live-evidence"),live_evidence).args.front()=="export-live-evidence-csv");
    live_evidence["profile"]="6";
    rejects([&]{(void)prepare(find("project-live-evidence"),live_evidence);});
    live_evidence.erase("scj");live_evidence["ecp"]=capture;
    assert(prepare(find("project-live-evidence"),live_evidence).args.front()=="project-live-evidence");
    auto live_csv=live_evidence;live_csv["csv"]=report;
    assert(prepare(find("verify-live-evidence-csv"),live_csv).args.front()=="verify-live-evidence-csv");
    live_csv["csv"]=capture;rejects([&]{(void)prepare(find("verify-live-evidence-csv"),live_csv);});
    live_evidence["projection"]=report;
    assert(prepare(find("verify-live-evidence"),live_evidence).args.front()=="verify-live-evidence");
    live_evidence["cl1"]=second;rejects([&]{(void)prepare(find("verify-live-evidence"),live_evidence);});
    Values legacy_lj{{"journal",capture},{"protocol","2"},{"source","10"},{"vin",values["vin"]},{"output",proof}};
    assert((prepare(find("project-legacy-live-journal"),legacy_lj).args==std::vector<std::string>{
        "--project-j1979-legacy-live-journal","2","10",values["vin"],capture,proof}));
    assert(prepare(find("csv-legacy-live-journal"),legacy_lj).args.front()=="--export-j1979-legacy-live-journal-csv");
    rejects([&]{(void)prepare(find("verify-legacy-live-journal"),legacy_lj);});
    assert(prepare(find("csv-legacy-raw-journal"),legacy_lj).args.front()=="--export-j1979-legacy-live-journal-raw-csv");
    auto journal_capture=legacy_lj;journal_capture["capture"]=report;
    const auto jc=prepare(find("verify-legacy-journal-capture"),journal_capture);
    assert(!jc.physical&&jc.confirmation.empty());
    assert((jc.args==std::vector<std::string>{"--verify-j1979-legacy-journal-capture","2","10",values["vin"],capture,report,proof}));
    journal_capture["report"]=second;
    const auto triple=prepare(find("verify-legacy-journal-report"),journal_capture);
    assert(!triple.physical&&triple.confirmation.empty());
    assert((triple.args==std::vector<std::string>{"--verify-j1979-legacy-journal-report","2","10",values["vin"],capture,report,second,proof}));
    journal_capture["report"]=report;
    rejects([&]{(void)prepare(find("verify-legacy-journal-report"),journal_capture);});
    journal_capture.erase("report");
    journal_capture["capture"]=capture;
    rejects([&]{(void)prepare(find("verify-legacy-journal-capture"),journal_capture);});
    auto raw_lj=legacy_lj;raw_lj["csv"]=report;
    const auto lj_csv=prepare(find("verify-csv-legacy-live-journal"),raw_lj);
    assert(!lj_csv.physical&&lj_csv.confirmation.empty());
    assert((lj_csv.args==std::vector<std::string>{"--verify-j1979-legacy-live-journal-csv","2","10",values["vin"],capture,report,proof}));
    auto aliased_lj=raw_lj;aliased_lj["csv"]=capture;
    rejects([&]{(void)prepare(find("verify-csv-legacy-live-journal"),aliased_lj);});
    assert(prepare(find("verify-csv-legacy-raw-journal"),raw_lj).args.front()=="--verify-j1979-legacy-live-journal-raw-csv");
    raw_lj["csv"]=capture;
    rejects([&]{(void)prepare(find("verify-csv-legacy-raw-journal"),raw_lj);});
    legacy_lj["report"]=report;
    assert(prepare(find("verify-legacy-live-journal"),legacy_lj).args.front()=="--verify-j1979-legacy-live-journal");
    Values usb_live{{"port","/dev/ttyACM0"},{"key",report},{"tx","7E0"},{"rx","7E8"},{"vin",values["vin"]},
        {"pids","0C"},{"capture",directory+"/new.cl"},{"output",directory+"/usb.json"},
        {"numeric-output",directory+"/usb-numeric.json"},{"csv-output",directory+"/usb.csv"}};
    assert(prepare(find("usb-live"),usb_live).physical);
    usb_live["csv-output"]=usb_live["key"];
    rejects([&]{(void)prepare(find("usb-live"),usb_live);});
    Values usb_numeric{{"capture",capture},{"tx","7E0"},{"rx","7E8"},{"vin",values["vin"]},{"output",proof}};
    auto usb_inv=prepare(find("project-cl1"),usb_numeric);
    assert(!usb_inv.physical&&usb_inv.args.front()=="project-cl1-live");
    assert(prepare(find("csv-cl1"),usb_numeric).args.front()=="export-cl1-live-csv");
    rejects([&]{(void)prepare(find("verify-cl1-projection"),usb_numeric);});
    usb_numeric["projection"]=report;
    assert(prepare(find("verify-cl1-projection"),usb_numeric).args.front()=="verify-cl1-live-projection");
    usb_numeric.erase("projection");
    rejects([&]{(void)prepare(find("verify-cl1-scalar-csv"),usb_numeric);});
    auto scalar_csv=usb_numeric;scalar_csv["csv"]=report;
    assert(prepare(find("verify-cl1-scalar-csv"),scalar_csv).args.front()=="verify-cl1-scalar-csv");
    scalar_csv["csv"]=capture;rejects([&]{(void)prepare(find("verify-cl1-scalar-csv"),scalar_csv);});
    assert(prepare(find("project-cl1-scalar"),usb_numeric).args.front()=="project-cl1-scalar");
    assert(prepare(find("csv-cl1-scalar"),usb_numeric).args.front()=="export-cl1-scalar-csv");
    rejects([&]{(void)prepare(find("verify-cl1-scalar"),usb_numeric);});
    usb_numeric["projection"]=report;
    assert(prepare(find("verify-cl1-scalar"),usb_numeric).args.front()=="verify-cl1-scalar");
    usb_numeric["rx"]="7E9";rejects([&]{(void)prepare(find("verify-cl1-projection"),usb_numeric);});
    auto invalid=verify;invalid["output"]=report;
    rejects([&]{(void)prepare(find("verify-native-live"),invalid);});
    invalid=verify;invalid["capture"]=directory+"/missing.cl";
    rejects([&]{(void)prepare(find("verify-native-live"),invalid);});
    invalid=verify;invalid["vin"]="--confirm-physical-channel";
    rejects([&]{(void)prepare(find("verify-native-live"),invalid);});
    invalid=verify;invalid["confirm"]="true";
    rejects([&]{(void)prepare(find("verify-native-live"),invalid);});
    Values socket_monitor{{"interface","can0"},{"tx","7E0"},{"rx","7E8"},{"baud","500000"},
        {"timeout","10000"},{"mid","21"},{"output",proof}};
    const auto physical_monitor=prepare(find("can-mode06-read"),socket_monitor);
    auto automatic_monitor=socket_monitor;automatic_monitor["baud"]="auto";
    const auto automatic_args=prepare(find("can-mode06-read"),automatic_monitor).args;
    const auto auto_flag=std::find(automatic_args.begin(),automatic_args.end(),"--baud");
    assert(auto_flag!=automatic_args.end()&&auto_flag+1!=automatic_args.end()&&*(auto_flag+1)=="auto");
    automatic_monitor.erase("baud");
    const auto default_args=prepare(find("can-mode06-read"),automatic_monitor).args;
    assert(std::find(default_args.begin(),default_args.end(),"--baud")==default_args.end());
    assert(physical_monitor.physical&&physical_monitor.confirmation=="--confirm-physical-channel");
    assert((physical_monitor.args==std::vector<std::string>{
        "--j1979-mode06-read","--interface","can0","--tx","7E0","--rx","7E8","--baud","500000",
        "--timeout-ms","10000","--mid","21","--output-json",proof,"--confirm-physical-channel"}));
    for(const auto* mid:{"00","20","E0","100","1","GG","--mid"}){
        auto bad=socket_monitor;bad["mid"]=mid;
        rejects([&]{(void)prepare(find("can-mode06-read"),bad);});
    }
    for(const auto* baud:{"300000","38400","500001","0"}){
        auto bad=socket_monitor;bad["baud"]=baud;
        rejects([&]{(void)prepare(find("can-mode06-read"),bad);});
    }
    for(const auto* timeout:{"99","30001","-1"}){
        auto bad=socket_monitor;bad["timeout"]=timeout;
        rejects([&]{(void)prepare(find("can-mode06-read"),bad);});
    }
    auto bad_monitor=socket_monitor;bad_monitor["rx"]="7E9";
    rejects([&]{(void)prepare(find("can-mode06-read"),bad_monitor);});
    bad_monitor=socket_monitor;bad_monitor["output"]=report;
    rejects([&]{(void)prepare(find("can-mode06-read"),bad_monitor);});
    auto socket_info=socket_monitor;socket_info.erase("mid");
    assert(prepare(find("can-mode08-inventory"),socket_info).args.front()=="--j1979-mode08-discover");
    auto badControl=socket_info;badControl["mode"]="8";
    rejects([&]{(void)prepare(find("can-mode08-inventory"),badControl);});
    auto pid=socket_info;pid["mode"]="1";
    assert(prepare(find("can-pid-inventory"),pid).args.front()=="--j1979-pids");
    pid["freeze-frame"]="0";
    rejects([&]{(void)prepare(find("can-pid-inventory"),pid);});
    pid["mode"]="2";pid["freeze-frame"]="255";
    assert(prepare(find("can-pid-inventory"),pid).physical);
    pid["freeze-frame"]="256";rejects([&]{(void)prepare(find("can-pid-inventory"),pid);});
    pid.erase("freeze-frame");rejects([&]{(void)prepare(find("can-pid-inventory"),pid);});
    pid["freeze-frame"]="7";pid["baud"]="300000";
    rejects([&]{(void)prepare(find("can-pid-inventory"),pid);});
    assert(prepare(find("can-mode09-discover"),socket_info).physical);
    assert(prepare(find("can-mode06-discover"),socket_info).physical);
    assert(prepare(find("can-mode06-campaign"),socket_info).args.front()=="--j1979-mode06-campaign");
    socket_info["info-type"]="02";
    for(const auto* type:{"02","04","06","08","0A","0B","0D","0F"}){
        socket_info["info-type"]=type;
        const auto inv=prepare(find("can-mode09-read"),socket_info);
        assert(inv.physical&&inv.args.front()=="--j1979-mode09-read");
        assert(inv.args.back()=="--confirm-physical-channel");
    }
    for(const auto* type:{"00","01","20","FF","100","A","GG"}){
        socket_info["info-type"]=type;
        rejects([&]{(void)prepare(find("can-mode09-read"),socket_info);});
    }
    socket_info["info-type"]="02";
    rejects([&]{(void)prepare(find("can-mode09-discover"),socket_info);});
    Values elm_monitor{{"port","/dev/ttyUSB0"},{"baud","38400"},{"profile","6"},{"tx","7E0"},
        {"rx","7E8"},{"timeout","10000"},{"mid","21"},{"output",proof},{"trace",proof+".trace"}};
    const auto elm_read=prepare(find("elm-mode06-read"),elm_monitor);
    assert((elm_read.args==std::vector<std::string>{"--j1979-mode06-elm-read","--port","/dev/ttyUSB0",
        "--serial-baud","38400","--profile","6","--tx","7E0","--rx","7E8","--timeout-ms","10000",
        "--mid","21","--output-json",proof,"--trace-output",proof+".trace","--confirm-physical-channel"}));
    auto elm_bad=elm_monitor;elm_bad["profile"]="7";
    rejects([&]{(void)prepare(find("elm-mode06-read"),elm_bad);});
    elm_bad=elm_monitor;elm_bad["port"]="/tmp/tty";
    rejects([&]{(void)prepare(find("elm-mode06-read"),elm_bad);});
    elm_bad=elm_monitor;elm_bad["trace"]=proof;
    rejects([&]{(void)prepare(find("elm-mode06-read"),elm_bad);});
    elm_monitor.erase("mid");
    assert(prepare(find("elm-mode09-discover"),elm_monitor).physical);
    assert(prepare(find("elm-mode06-discover"),elm_monitor).physical);
    assert(prepare(find("elm-mode06-campaign"),elm_monitor).args.front()=="--j1979-mode06-elm-campaign");
    elm_monitor["info-type"]="06";
    assert(prepare(find("elm-mode09-read"),elm_monitor).physical);
    Values socket_review{{"report",report},{"output",proof}};
    for(const auto* id:{"verify-mode08-inventory","verify-pid-inventory","verify-mode06-campaign","verify-mode06-inventory","verify-mode06-physical","verify-mode09-physical","verify-mode09-data"}){
        const auto inv=prepare(find(id),socket_review);
        assert(!inv.physical&&inv.confirmation.empty()&&inv.args.size()==3);
        assert(inv.args[1]==report&&inv.args[2]==proof);
        auto bad=socket_review;bad["output"]=report;
        rejects([&]{(void)prepare(find(id),bad);});
    }
    Values mode06_tests{{"request","0621"},{"response","462180240064000000C82181240065000000C8"},{"output",proof}};
    const auto tests_cli=prepare(find("mode06-tests"),mode06_tests);
    assert((tests_cli.args==std::vector<std::string>{
        "--inspect-j1979-mode06-tests","0621","462180240064000000C82181240065000000C8",proof}));
    assert(!tests_cli.physical&&tests_cli.confirmation.empty());
    Values mode06{{"request","0600"},{"response","460080000001"},{"output",proof}};
    const auto evidence=prepare(find("application-evidence"),Values{
        {"request","010C"},{"response","410C1AF8"},{"output",proof}});
    assert(!evidence.physical&&evidence.confirmation.empty());
    assert((evidence.args==std::vector<std::string>{"--inspect-j1979-application","010C","410C1AF8",proof}));
    const auto availability=prepare(find("mode06-availability"),mode06);
    assert((availability.args==std::vector<std::string>{"--inspect-j1979-mode06-availability",
        "0600","460080000001",proof}));
    assert(!availability.physical&&availability.confirmation.empty());
    mode06["request"]="--confirm-physical-channel";
    rejects([&]{(void)prepare(find("mode06-availability"),mode06);});
    auto portable_input=verify;portable_input.erase("report");
    auto portable_prefix=prepare(find("inspect-portable-cl1-prefix"),portable_input);
    assert((portable_prefix.args==std::vector<std::string>{"--inspect-j1979-live-portable-prefix",
        capture,values["vin"],proof}));
    auto portable_verify=prepare(find("verify-portable-cl1-prefix"),verify);
    assert((portable_verify.args==std::vector<std::string>{"--verify-j1979-live-portable-prefix",
        capture,values["vin"],report,proof}));
    assert(!portable_verify.physical&&portable_verify.confirmation.empty());
    assert((prepare(find("inspect-portable-cl1"),portable_input).args==std::vector<std::string>{
        "--inspect-j1979-live-portable",capture,values["vin"],proof}));
    assert((prepare(find("verify-portable-cl1"),verify).args==std::vector<std::string>{
        "--verify-j1979-live-portable",capture,values["vin"],report,proof}));
    auto same_prefix=verify;same_prefix["report"]=capture;
    rejects([&]{(void)prepare(find("verify-portable-cl1-prefix"),same_prefix);});
    Values cl1_compare{{"first-recording",capture},{"second-recording",report},{"tx","7E0"},{"rx","7E8"},{"vin",values["vin"]},{"output",proof}};
    const auto cl1_comparison=prepare(find("compare-cl1-scalar"),cl1_compare);
    assert(!cl1_comparison.physical&&cl1_comparison.confirmation.empty());
    assert(std::count(cl1_comparison.args.begin(),cl1_comparison.args.end(),"--capture")==2);
    cl1_compare["comparison"]=second;
    assert(prepare(find("verify-cl1-comparison"),cl1_compare).args.front()=="--verify-j1979-cl1-scalar-comparison");
    cl1_compare["comparison"]=report;
    rejects([&]{(void)prepare(find("verify-cl1-comparison"),cl1_compare);});
    Values compare_legacy{{"first-recording",capture},{"second-recording",report},{"protocol","2"},{"source","10"},{"vin",values["vin"]},{"output",proof}};
    const auto legacy_comparison=prepare(find("compare-legacy-live"),compare_legacy);
    assert(!legacy_comparison.physical&&legacy_comparison.confirmation.empty());
    assert(std::count(legacy_comparison.args.begin(),legacy_comparison.args.end(),"--recording")==2);
    compare_legacy["comparison"]=second;
    const auto verification=prepare(find("verify-legacy-live-comparison"),compare_legacy);
    assert(!verification.physical&&verification.confirmation.empty());
    assert(std::count(verification.args.begin(),verification.args.end(),"--recording")==2);
    compare_legacy["comparison"]=report;
    rejects([&]{(void)prepare(find("verify-legacy-live-comparison"),compare_legacy);});
    compare_legacy.erase("comparison");
    compare_legacy["second-recording"]=capture;
    rejects([&]{(void)prepare(find("compare-legacy-live"),compare_legacy);});
    Values compare{{"report",report},{"second-report",second},{"tx","7E0"},{"rx","7E8"},{"vin",values["vin"]},{"output",proof}};
    ready=prepare(find("compare-native-live"),compare);
    assert(std::count(ready.args.begin(),ready.args.end(),"--report")==2);
    assert(ready.args.front()=="compare-native-live"&&!ready.physical);
    compare["second-report"]=report;
    rejects([&]{(void)prepare(find("compare-native-live"),compare);});
    compare.erase("second-report");
    rejects([&]{(void)prepare(find("compare-native-live"),compare);});
    compare["cl1"]=capture;
    ready=prepare(find("compare-native-live"),compare);
    assert(std::count(ready.args.begin(),ready.args.end(),"--cl1")==1);
    assert(std::count(ready.args.begin(),ready.args.end(),"--report")==1);
    compare["second-cl1"]=capture;
    rejects([&]{(void)prepare(find("compare-native-live"),compare);});
    compare.erase("second-cl1");compare.erase("report");compare["second-cl1"]=second;
    ready=prepare(find("compare-native-live"),compare);
    assert(std::count(ready.args.begin(),ready.args.end(),"--cl1")==2);
    compare.erase("second-cl1");compare["scj"]=second;
    ready=prepare(find("compare-native-live"),compare);
    assert(std::count(ready.args.begin(),ready.args.end(),"--scj")==1);
    compare.erase("scj");compare["ecp"]=second;
    rejects([&]{(void)prepare(find("compare-native-live"),compare);});
    compare["profile"]="6";ready=prepare(find("compare-native-live"),compare);
    assert(std::count(ready.args.begin(),ready.args.end(),"--ecp")==1);
    Values legacy{{"protocol","2"},{"source","10"},{"vin",values["vin"]},{"capture",capture},{"report",report},{"output",proof}};
    auto legacy_raw=legacy;legacy_raw.erase("report");
    assert(prepare(find("csv-legacy-raw"),legacy_raw).args.front()=="export-legacy-live-raw-csv");
    legacy_raw["csv"]=report;
    assert(prepare(find("verify-csv-legacy-raw"),legacy_raw).args.front()=="verify-legacy-live-raw-csv");
    const auto long_csv=prepare(find("verify-csv-legacy"),legacy_raw);
    assert(!long_csv.physical&&long_csv.confirmation.empty());
    assert(long_csv.args.front()=="verify-legacy-live-csv");
    assert(std::count(long_csv.args.begin(),long_csv.args.end(),"--csv")==1);
    legacy_raw["csv"]=capture;
    rejects([&]{(void)prepare(find("verify-csv-legacy-raw"),legacy_raw);});
    rejects([&]{(void)prepare(find("verify-csv-legacy"),legacy_raw);});
    ready=prepare(find("verify-legacy-live-capture"),legacy);
    assert((ready.args==std::vector<std::string>{"--verify-j1979-legacy-live","2","10",values["vin"],capture,report,proof}));
    legacy["source"]="F1";rejects([&]{(void)prepare(find("verify-legacy-live-capture"),legacy);});
    Values mutation{{"report",report},{"vin",values["vin"]},{"output",proof}};
    ready=prepare(find("verify-can-mutation"),mutation);
    assert(!ready.physical&&std::count(ready.args.begin(),ready.args.end(),"--baseline")==0);
    mutation["baseline"]=second;ready=prepare(find("verify-can-mutation"),mutation);
    assert(std::count(ready.args.begin(),ready.args.end(),"--baseline")==1);
    Values elm_proof{{"profile","6"},{"tx","7E0"},{"rx","7E8"},{"vin",values["vin"]},
        {"journal",capture},{"trace",report},{"output",proof}};
    auto recovered=prepare(find("verify-elm-recovered-trace"),elm_proof);
    assert(!recovered.physical&&recovered.confirmation.empty());
    assert((recovered.args==std::vector<std::string>{"--verify-j1979-elm-recovered-trace",
        "6","7E0","7E8",values["vin"],capture,report,proof}));
    elm_proof["trace"]=capture;
    rejects([&]{(void)prepare(find("verify-elm-recovered-trace"),elm_proof);});
    elm_proof["trace"]=report;elm_proof["profile"]="7";
    rejects([&]{(void)prepare(find("verify-elm-recovered-trace"),elm_proof);});
    elm_proof["profile"]="6";elm_proof["output"]=report;
    rejects([&]{(void)prepare(find("verify-elm-recovered-trace"),elm_proof);});
    Values elm{{"port","/dev/ttyUSB0"},{"profile","6"},{"tx","7E0"},{"rx","7E8"},{"vin",values["vin"]},
        {"adapter-capture",directory+"/adapter.ecr"},{"adapter",directory+"/adapter.ejr"},{"campaign",directory+"/campaign.ecp"},{"output",proof},{"baud","38400"}};
    ready=prepare(find("elm-scan"),elm);
    assert(std::count(ready.args.begin(),ready.args.end(),"--adapter-capture")==1);
    assert(std::count(ready.args.begin(),ready.args.end(),"--baud")==1);
    auto elm_live=elm;elm_live["pids"]="0C 0D";elm_live["numeric-output"]=directory+"/numeric.json";
    rejects([&]{(void)prepare(find("elm-live"),elm_live);});
    elm_live["native-output"]=directory+"/raw.json";elm_live["csv-output"]=directory+"/samples.csv";
    assert(prepare(find("elm-live"),elm_live).physical);
    auto without=elm_live;without.erase("campaign");rejects([&]{(void)prepare(find("elm-live"),without);});
    without=elm_live;without.erase("adapter");rejects([&]{(void)prepare(find("elm-live"),without);});
    elm["profile"]="7";rejects([&]{(void)prepare(find("elm-scan"),elm);});
    elm["tx"]="18DA10F1";elm["rx"]="18DAF110";assert(prepare(find("elm-scan"),elm).physical);
    elm["adapter-capture"]=elm["adapter"];rejects([&]{(void)prepare(find("elm-scan"),elm);});
    Values legacy_read{{"port","/dev/ttyUSB0"},{"protocol","2"},{"source","10"},{"vin",values["vin"]},
        {"capture",directory+"/legacy.lsr"},{"output",directory+"/legacy.json"}};
    assert(prepare(find("legacy-scan"),legacy_read).physical);
    auto source_without_vin=legacy_read;
    source_without_vin.erase("vin");source_without_vin.erase("capture");
    rejects([&]{(void)prepare(find("legacy-scan"),source_without_vin);});
    source_without_vin["without-vin"]="true";
    const auto selected_unbound=prepare(find("legacy-scan"),source_without_vin);
    assert(selected_unbound.physical&&consent_for(find("legacy-scan"))==Consent::read);
    assert((selected_unbound.args==std::vector<std::string>{
        "--j1979-legacy","--port","/dev/ttyUSB0","--protocol","2","--source","10",
        "--output",source_without_vin.at("output"),selected_unbound.confirmation}));
    auto mixed_vin_scan=source_without_vin;mixed_vin_scan["vin"]=values["vin"];
    rejects([&]{(void)prepare(find("legacy-scan"),mixed_vin_scan);});
    auto mixed_capture_scan=source_without_vin;mixed_capture_scan["capture"]=legacy_read["capture"];
    rejects([&]{(void)prepare(find("legacy-scan"),mixed_capture_scan);});
    auto missing_source_scan=source_without_vin;missing_source_scan.erase("source");
    rejects([&]{(void)prepare(find("legacy-scan"),missing_source_scan);});
    auto anonymous_scan=missing_source_scan;
    anonymous_scan.erase("without-vin");anonymous_scan["anonymous"]="true";
    const auto headerless=prepare(find("legacy-scan"),anonymous_scan);
    assert((headerless.args==std::vector<std::string>{
        "--j1979-legacy","--port","/dev/ttyUSB0","--protocol","2",
        "--output",anonymous_scan.at("output"),headerless.confirmation}));
    assert(headerless.physical&&headerless.confirmation==selected_unbound.confirmation);
    for(const auto* field:{"source","vin","capture","without-vin"}){
        auto incompatible=anonymous_scan;
        incompatible[field]=legacy_read.contains(field)?legacy_read.at(field):"true";
        rejects([&]{(void)prepare(find("legacy-scan"),incompatible);});
    }
    auto no_capture_scan=legacy_read;no_capture_scan.erase("capture");
    rejects([&]{(void)prepare(find("legacy-scan"),no_capture_scan);});
    auto legacy_live=legacy_read;
    legacy_live["pids"]="0C";legacy_live["csv-output"]=directory+"/legacy.csv";
    ready=prepare(find("legacy-live"),legacy_live);
    assert(std::count(ready.args.begin(),ready.args.end(),"--csv")==1);
    legacy_live["csv-output"]=legacy_live["capture"]+".lj";
    rejects([&]{(void)prepare(find("legacy-live"),legacy_live);});
    legacy_live["csv-output"]=legacy_live["output"];
    rejects([&]{(void)prepare(find("legacy-live"),legacy_live);});
    auto legacy_collision=legacy_read;legacy_collision["output"]=legacy_read["capture"]+".lj";
    rejects([&]{(void)prepare(find("legacy-scan"),legacy_collision);});
    // Parent symlinks must not hide duplicate destinations or evidence aliases.
    const auto alias=directory+"/alias";
    assert(symlink(directory.c_str(),alias.c_str())==0);
    auto aliased=values;aliased["journal"]=directory+"/same.scj";aliased["output"]=alias+"/same.scj";
    rejects([&]{(void)prepare(find("can-live"),aliased);});
    auto alias_legacy=legacy_read;
    alias_legacy["output"]=alias+"/legacy.lsr.lj";
    rejects([&]{(void)prepare(find("legacy-scan"),alias_legacy);});
    auto same_input=verify;same_input["report"]=alias+"/native.cl";
    rejects([&]{(void)prepare(find("verify-native-live"),same_input);});
    const auto hardlink=directory+"/same-capture";
    assert(link(capture.c_str(),hardlink.c_str())==0);
    same_input["report"]=hardlink;
    rejects([&]{(void)prepare(find("verify-native-live"),same_input);});
    assert(unlink(hardlink.c_str())==0);
    // Symlink followed by '..' is resolved by the filesystem, not lexically.
    const auto nested=directory+"/nested",child=nested+"/child",child_link=directory+"/child-link";
    assert(std::filesystem::create_directory(nested));
    assert(std::filesystem::create_directory(child));
    assert(symlink(child.c_str(),child_link.c_str())==0);
    auto nested_alias=values;nested_alias["journal"]=nested+"/same.scj";
    nested_alias["output"]=child_link+"/../same.scj";
    rejects([&]{(void)prepare(find("can-live"),nested_alias);});
    nested_alias["output"]=child_link+"/../different.json";
    const auto distinct=prepare(find("can-live"),nested_alias);
    assert(std::find(distinct.args.begin(),distinct.args.end(),nested+"/different.json")!=distinct.args.end());
    assert(unlink(child_link.c_str())==0);
    assert(std::filesystem::remove(child));
    assert(std::filesystem::remove(nested));
    // Final-component links remain forbidden even when they resolve to files.
    const auto final_link=directory+"/capture-link";
    assert(symlink(capture.c_str(),final_link.c_str())==0);
    auto link_input=verify;link_input["capture"]=final_link;
    rejects([&]{(void)prepare(find("verify-native-live"),link_input);});
    assert(unlink(final_link.c_str())==0);
    assert(unlink(alias.c_str())==0);
    Values offline_raw{{"scj",capture},{"tx","7E0"},{"rx","7E8"},{"vin",values["vin"]},{"output",proof}};
    assert((prepare(find("csv-raw-live"),offline_raw).args==std::vector<std::string>{
        "export-raw-live-csv","--scj",capture,"--tx","7E0","--rx","7E8","--vin",values["vin"],"--output",proof}));
    offline_raw["csv"]=report;
    assert(!prepare(find("verify-raw-live"),offline_raw).physical);
    offline_raw["ecp"]=second;
    rejects([&]{(void)prepare(find("verify-raw-live"),offline_raw);});
    offline_raw.erase("scj");
    rejects([&]{(void)prepare(find("verify-raw-live"),offline_raw);});
    offline_raw["profile"]="6";
    assert(!prepare(find("verify-raw-live"),offline_raw).physical);
    auto raw_live=values;
    raw_live["raw"]="true";
    auto raw_invocation=prepare(find("can-live"),raw_live);
    assert(std::count(raw_invocation.args.begin(),raw_invocation.args.end(),"--raw-only")==1);
    raw_live["numeric-output"]=directory+"/raw-numeric.json";
    rejects([&]{(void)prepare(find("can-live"),raw_live);});
    // Every maintenance path uses its own consent, explicit scope and new proof destinations.
    const auto private_dir=directory+"/maintenance";
    assert(std::filesystem::create_directory(private_dir));
    std::filesystem::permissions(private_dir,std::filesystem::perms::owner_all,std::filesystem::perm_options::replace);
    Values maintenance{{"interface","can0"},{"operation","clear"},{"tx","7E0"},{"rx","7E8"},
        {"vin",values["vin"]},{"budget","60000"},{"directory",private_dir},{"journal-name","session.cm"},{"output",proof}};
    auto maintenance_inv=prepare(find("can-maintenance"),maintenance);
    assert(maintenance_inv.physical&&consent_for(find("can-maintenance"))==Consent::maintenance);
    assert(maintenance_inv.args.back()=="--acknowledge-maintenance-warning");
    assert(std::count(maintenance_inv.args.begin(),maintenance_inv.args.end(),"--confirm-physical-channel")==1);
    auto denied_maintenance=maintenance;denied_maintenance["tx"]="7E1";denied_maintenance["rx"]="7E9";
    rejects([&]{(void)prepare(find("can-maintenance"),denied_maintenance);});
    denied_maintenance=maintenance;denied_maintenance["operation"]="arbitrary";
    rejects([&]{(void)prepare(find("can-maintenance"),denied_maintenance);});
    denied_maintenance=maintenance;denied_maintenance.erase("budget");
    rejects([&]{(void)prepare(find("can-maintenance"),denied_maintenance);});
    denied_maintenance=maintenance;denied_maintenance["budget"]="60001";
    rejects([&]{(void)prepare(find("can-maintenance"),denied_maintenance);});
    denied_maintenance=maintenance;denied_maintenance["journal-name"]="../escape";
    rejects([&]{(void)prepare(find("can-maintenance"),denied_maintenance);});
    denied_maintenance=maintenance;denied_maintenance["output"]=private_dir+"/session.cm";
    rejects([&]{(void)prepare(find("can-maintenance"),denied_maintenance);});
    denied_maintenance["output"]=private_dir+"/RECOVERY_REQUIRED";
    rejects([&]{(void)prepare(find("can-maintenance"),denied_maintenance);});
    {std::ofstream marker(private_dir+"/RECOVERY_REQUIRED");marker<<"review required";}
    rejects([&]{(void)prepare(find("can-maintenance"),maintenance);});
    assert(std::filesystem::remove(private_dir+"/RECOVERY_REQUIRED"));
    std::filesystem::permissions(private_dir,std::filesystem::perms::group_read,std::filesystem::perm_options::add);
    rejects([&]{(void)prepare(find("can-maintenance"),maintenance);});
    std::filesystem::permissions(private_dir,std::filesystem::perms::owner_all,std::filesystem::perm_options::replace);
    auto elm_maintenance=maintenance;elm_maintenance.erase("interface");
    elm_maintenance["port"]="/dev/ttyUSB0";elm_maintenance["profile"]="6";
    elm_maintenance["adapter"]=directory+"/operation.ejr";
    assert(prepare(find("elm-maintenance"),elm_maintenance).args.back()=="--acknowledge-maintenance-warning");
    elm_maintenance["adapter"]=private_dir+"/session.cm";
    rejects([&]{(void)prepare(find("elm-maintenance"),elm_maintenance);});
    // CU/1 is not an orphan CLI: the existing Linux GUI's USB scan must
    // invoke the same native transport with the explicit read consent.
    Values usb_scan{{"port","/dev/ttyACM0"},{"key",report},{"tx","7E0"},{"rx","7E8"},
        {"vin",values["vin"]},{"budget","60000"},{"capture",directory+"/native.cj"},{"output",proof}};
    const auto& usb_scan_op=find("usb-scan");
    auto usb_read=prepare(usb_scan_op,usb_scan);
    assert(usb_read.physical&&usb_read.command=="--j1979-usb"&&consent_for(usb_scan_op)==Consent::read);
    assert((usb_read.args==std::vector<std::string>{"--j1979-usb","--port","/dev/ttyACM0","--key-file",report,
        "--tx","7E0","--rx","7E8","--vin",values["vin"],"--budget-ms","60000","--capture",directory+"/native.cj",
        "--output",proof,"--confirm-physical-channel"}));
    assert(!mutating(consent_for(usb_scan_op)));
    auto rejected_scan=usb_scan;rejected_scan["capture"]=report;
    rejects([&]{(void)prepare(usb_scan_op,rejected_scan);});
    rejected_scan=usb_scan;rejected_scan["tx"]="7DF";
    rejects([&]{(void)prepare(usb_scan_op,rejected_scan);});
    rejected_scan=usb_scan;rejected_scan.erase("vin");
    rejects([&]{(void)prepare(usb_scan_op,rejected_scan);});
    usb_scan["tx"]="18DA10F1";usb_scan["rx"]="18DAF110";
    rejects([&]{(void)prepare(usb_scan_op,usb_scan);});
    usb_scan["extended"]="true";
    usb_read=prepare(usb_scan_op,usb_scan);
    assert(std::count(usb_read.args.begin(),usb_read.args.end(),"--extended")==1);
    Values usb_maint{{"port","/dev/ttyACM0"},{"key",report},{"operation","evap"},{"tx","7E0"},{"rx","7E8"},
        {"vin",values["vin"]},{"budget","60000"},{"journal",directory+"/operation.cm"},{"output",proof}};
    assert(prepare(find("usb-maintenance"),usb_maint).args.back()=="--acknowledge-maintenance-warning");
    auto collision=usb_maint;collision["journal"]=proof+".pending.json";
    rejects([&]{(void)prepare(find("usb-maintenance"),collision);});
    {std::ofstream marker(proof+".pending.json");marker<<"interrupted";}
    rejects([&]{(void)prepare(find("usb-maintenance"),usb_maint);});
    assert(std::filesystem::remove(proof+".pending.json"));
    auto archive=prepare(find("usb-archive"),usb_maint);
    assert(consent_for(find("usb-archive"))==Consent::archive&&archive.args.back()=="--confirm-physical-channel");
    assert(std::find(archive.args.begin(),archive.args.end(),"--acknowledge-maintenance-warning")==archive.args.end());
    usb_maint["tx"]="7E1";usb_maint["rx"]="7E9";
    rejects([&]{(void)prepare(find("usb-archive"),usb_maint);});
    Values legacy_maint{{"port","/dev/ttyUSB0"},{"protocol","2"},{"operation","clear"},{"engine-source","10"},
        {"sources","10 18"},{"vin",values["vin"]},{"budget","60000"},{"baseline",directory+"/baseline.json"},
        {"intent",directory+"/intent.json"},{"output",proof}};
    auto lm=prepare(find("legacy-maintenance"),legacy_maint);
    assert(consent_for(find("legacy-maintenance"))==Consent::vehicle_wide);
    assert(std::count(lm.args.begin(),lm.args.end(),"--source")==2);
    assert(lm.args[lm.args.size()-2]=="--confirm-functional-scope"&&lm.args.back()=="--acknowledge-maintenance-warning");
    legacy_maint["sources"]="18";rejects([&]{(void)prepare(find("legacy-maintenance"),legacy_maint);});
    legacy_maint["sources"]="10 F1";rejects([&]{(void)prepare(find("legacy-maintenance"),legacy_maint);});
    legacy_maint["sources"]="10 10";rejects([&]{(void)prepare(find("legacy-maintenance"),legacy_maint);});
    legacy_maint["sources"]="10";legacy_maint["intent"]=legacy_maint["baseline"];
    rejects([&]{(void)prepare(find("legacy-maintenance"),legacy_maint);});
    assert(std::filesystem::remove(private_dir));
    const auto sidecar=legacy_read["capture"]+".lj";
    {std::ofstream file(sidecar);file<<"existing";}
    rejects([&]{(void)prepare(find("legacy-scan"),legacy_read);});
    assert(std::filesystem::remove(sidecar));
    assert(symlink((directory+"/missing").c_str(),sidecar.c_str())==0);
    rejects([&]{(void)prepare(find("legacy-scan"),legacy_read);});
    assert(unlink(sidecar.c_str())==0);
    for(const auto& path:{capture,report,second,normative,catalogue})assert(std::filesystem::remove(path));
    assert(rmdir(name)==0);
}
