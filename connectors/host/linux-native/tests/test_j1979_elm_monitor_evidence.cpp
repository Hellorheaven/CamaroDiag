#include "j1979_elm_monitor_evidence.hpp"
#include "j1979_pid_availability.hpp"
#include "j1979_mode09_physical.hpp"
#include "j1979_mode06_physical.hpp"
#include "j1979_mode06_review.hpp"
#include "native_json.hpp"
#include <cassert>
#include <stdexcept>
#include <utility>
using namespace cd::elmcan;
namespace {
template<class F>void rejects(F f){
    bool failed=false;try{f();}catch(const std::exception&){failed=true;}assert(failed);
}
std::vector<Observation> setup(){
    std::vector<Observation> rows;
    for(const auto* cmd:{"ATZ","ATE0","ATL0","ATH1","ATS1","ATD0","ATSP6","ATCAF0",
        "ATSH7E0","ATCRA7E8","ATFCSH7E0","ATFCSD300000","ATFCSM1","ATCFC1","ATDPN"}){
        Observation row{};row.command=cmd;row.raw=row.command=="ATZ"?"ELM327":
            row.command=="ATDPN"?"6":"OK";
        row.status=0;row.timeout_ms=2000;row.duration_ms=1;rows.push_back(std::move(row));
    }
    return rows;
}
Observation page(unsigned base,bool next){
    Observation row{};row.request={9,static_cast<uint8_t>(base)};
    row.response={0x49,static_cast<uint8_t>(base),0x80,0,0,static_cast<uint8_t>(next)};
    row.command=base==0?"020900":"020920";
    row.raw=base==0?"7E8 06 49 00 80 00 00 01":"7E8 06 49 20 80 00 00 00";
    row.status=0;row.timeout_ms=1000;row.duration_ms=2;return row;
}
}
int main(){
    using namespace cd::j1979::mode09;
    const Scope scope{6,0x7e0,0x7e8};
    Capture report_data{};
    Page first{},second{};
    assert(decode("0900","490080000001",first));
    assert(decode("0920","492080000000",second));
    report_data.pages={first,second};report_data.supported={1,32,33};
    const auto report=elm_report(report_data,scope.tx,scope.rx,scope.profile);
    auto rows=setup();rows.push_back(page(0,true));rows.push_back(page(32,false));
    const auto trace=monitor::capture(scope,rows,report);
    const auto result=cd::json::parse(monitor::verify(report,trace));
    assert(result.at("result").string()=="CONSISTENT_OFFLINE");
    assert(result.at("setup_rows").unsigned_integer()==15);
    assert(result.at("diagnostic_rows").unsigned_integer()==2);
    assert(!result.at("authenticity_verified").boolean());
    assert(!result.at("physical_vehicle_verified").boolean());
    rejects([&]{monitor::verify(report+" ",trace);});
    // Extended Mode 09 campaign v2 must bind every raw exchange, just like v1.
    DataCampaign extended{};
    Page extendedPage{};
    assert(decode("0900","490000010000",extendedPage));
    extended.availability.pages={extendedPage};
    extended.availability.supported={0x10};
    DataRecord record{};
    assert(decode_live_data("0910","49100102",record));
    extended.observations.push_back(record);
    const auto extendedReport=elm_data_campaign_report(extended,scope.tx,scope.rx,scope.profile);
    assert(cd::json::parse(extendedReport).at("schema").string()=="camarodiag-j1979-mode09-campaign-can-v2");
    auto extendedRows=setup();
    auto extendedSupport=page(0,false);
    extendedSupport.response={0x49,0,0,1,0,0};
    extendedSupport.raw="7E8 06 49 00 00 01 00 00";
    extendedRows.push_back(extendedSupport);
    Observation extendedRead{};
    extendedRead.request={9,0x10};extendedRead.response={0x49,0x10,1,2};
    extendedRead.command="020910";extendedRead.raw="7E8 04 49 10 01 02";
    extendedRead.status=0;extendedRead.timeout_ms=1000;extendedRead.duration_ms=2;
    extendedRows.push_back(extendedRead);
    const auto extendedTrace=monitor::capture(scope,extendedRows,extendedReport);
    assert(cd::json::parse(monitor::verify(extendedReport,extendedTrace)).at("diagnostic_rows").unsigned_integer()==2);
    auto wrongExtended=extendedRows;wrongExtended.back().raw="7E8 04 49 10 01 03";
    rejects([&]{monitor::capture(scope,wrongExtended,extendedReport);});
    DataRecord refused{};
    assert(decode_refusal("0910","7F0922",refused));
    extended.observations={refused};
    const auto refusedReport=elm_data_campaign_report(extended,scope.tx,scope.rx,scope.profile);
    assert(cd::json::parse(refusedReport).at("schema").string()=="camarodiag-j1979-mode09-campaign-can-v3");
    auto refusedRows=extendedRows;
    refusedRows.back().response={0x7f,9,0x22};
    refusedRows.back().raw="7E8 03 7F 09 22";
    const auto refusedTrace=monitor::capture(scope,refusedRows,refusedReport);
    assert(cd::json::parse(monitor::verify(refusedReport,refusedTrace)).at("diagnostic_rows").unsigned_integer()==2);
    rejects([&]{monitor::capture(scope,refusedRows,extendedReport);});
    rejects([&]{monitor::capture(scope,extendedRows,refusedReport);});
    refusedRows.back().raw="7E8 03 7F 09 31";
    rejects([&]{monitor::capture(scope,refusedRows,refusedReport);});
    namespace pid=cd::j1979::pid;
    auto freezeRows=setup();
    Observation freeze{};
    freeze.request={2,0,7};freeze.response={0x42,0,7,0x80,0,0,0};
    freeze.command="03020007";freeze.raw="7E8 07 42 00 07 80 00 00 00";
    freeze.status=0;freeze.timeout_ms=1000;freeze.duration_ms=2;
    freezeRows.push_back(freeze);
    pid::Inventory inv{2,7,{pid::decode(freeze.request,freeze.response)},{1}};
    const auto pidReport=pid::encode(inv,{scope.tx,scope.rx,500000,"ELM327_PHYSICAL_CAN_LINK","ELM327:profile=6"});
    const auto pidTrace=monitor::capture(scope,freezeRows,pidReport);
    assert(cd::json::parse(monitor::verify(pidReport,pidTrace)).at("diagnostic_rows").unsigned_integer()==1);
    auto wrongFrame=freezeRows;wrongFrame.back().raw="7E8 07 42 00 08 80 00 00 00";
    rejects([&]{monitor::capture(scope,wrongFrame,pidReport);});
    assert(pid::allows_bitmap(freeze.request,2,7));
    assert(!pid::allows_bitmap(freeze.request,2,8));
    assert(!pid::allows_bitmap(std::vector<uint8_t>{2,0x0c,7},2,7));
    auto controlRows=setup();
    Observation control=freeze;
    control.request={8,0};control.response={0x48,0,0x80,0,0,0};
    control.command="020800";control.raw="7E8 06 48 00 80 00 00 00";
    controlRows.push_back(control);
    pid::Inventory controls{8,0,{pid::decode(control.request,control.response)},{1}};
    const auto controlReport=pid::encode(controls,{scope.tx,scope.rx,500000,"ELM327_PHYSICAL_CAN_LINK","ELM327:profile=6"});
    const auto controlTrace=monitor::capture(scope,controlRows,controlReport);
    assert(cd::json::parse(monitor::verify(controlReport,controlTrace)).at("diagnostic_rows").unsigned_integer()==1);
    controlRows.back().request={8,1};rejects([&]{monitor::capture(scope,controlRows,controlReport);});
    auto bad=rows;bad[14].raw="A6";rejects([&]{monitor::capture(scope,bad,report);});
    bad=rows;bad.back().raw="7E9 06 49 20 80 00 00 00";rejects([&]{monitor::capture(scope,bad,report);});
    bad=rows;bad.pop_back();rejects([&]{monitor::capture(scope,bad,report);});
    bad=rows;bad.push_back(page(32,false));rejects([&]{monitor::capture(scope,bad,report);});
    bad=rows;std::swap(bad[15],bad[16]);rejects([&]{monitor::capture(scope,bad,report);});
    bad=rows;bad.back().duration_ms=1000;rejects([&]{monitor::capture(scope,bad,report);});
    bad=rows;bad.back().request={4};rejects([&]{monitor::capture(scope,bad,report);});
    bad=rows;bad.back().response[2]=0;rejects([&]{monitor::capture(scope,bad,report);});
    auto changed=trace;auto pos=changed.find("7E8 06 49 20");
    assert(pos!=std::string::npos);changed.replace(pos,3,"7E9");
    rejects([&]{monitor::verify(report,changed);});
    rejects([&]{monitor::capture(scope,rows,socket_report(report_data,scope.tx,scope.rx,500000,"can0"));});
    rejects([&]{monitor::capture(Scope{8,scope.tx,scope.rx},rows,report);});
    namespace m6=cd::j1979::mode06;
    auto monitorRows=setup();
    auto p=page(0,false);p.request={6,0};p.response={0x46,0,0x80,0,0,0};
    p.command="020600";p.raw="7E8 06 46 00 80 00 00 00";
    monitorRows.push_back(p);
    m6::Capture inventory{};m6::Page monitorPage{};
    assert(m6::decode_page(p.request,p.response,monitorPage));
    inventory.pages={monitorPage};inventory.supported=monitorPage.mids;
    const auto inventoryReport=m6::elm_inventory_report(inventory,scope.tx,scope.rx,scope.profile);
    std::string proof;
    assert(m6::replay_inventory_report(inventoryReport,proof));
    const auto monitorTrace=monitor::capture(scope,monitorRows,inventoryReport);
    assert(cd::json::parse(monitor::verify(inventoryReport,monitorTrace)).at("diagnostic_rows").unsigned_integer()==1);
    auto changedInventory=inventoryReport;
    const auto marker=changedInventory.find("\"supported_mids\":[1]");
    assert(marker!=std::string::npos);
    changedInventory.replace(marker,20,"\"supported_mids\":[2]");
    assert(!m6::replay_inventory_report(changedInventory,proof));
    assert(proof.empty());
    auto otherMonitor=monitorRows;otherMonitor.back().raw="7E9 06 46 00 80 00 00 00";
    rejects([&]{monitor::capture(scope,otherMonitor,inventoryReport);});
    m6::Campaign campaign{};campaign.inventory=inventory;
    campaign.observations={{1,"0601","460180240064000000C8",1}};
    const auto batch=m6::elm_campaign_report(campaign,scope.tx,scope.rx,scope.profile);
    Observation test{};test.request={6,1};test.response={0x46,1,0x80,0x24,0,100,0,0,0,200};
    test.command="020601";test.raw="7E8 10 0A 46 01 80 24 00 64\r7E8 21 00 00 00 C8 00 00 00";
    test.status=0;test.timeout_ms=1000;test.duration_ms=2;
    auto batchRows=monitorRows;batchRows.push_back(test);
    const auto batchTrace=monitor::capture(scope,batchRows,batch);
    assert(cd::json::parse(monitor::verify(batch,batchTrace)).at("diagnostic_rows").unsigned_integer()==2);
    rejects([&]{monitor::capture(scope,monitorRows,batch);});
    batchRows.back().request[1]=2;
    rejects([&]{monitor::capture(scope,batchRows,batch);});
}
