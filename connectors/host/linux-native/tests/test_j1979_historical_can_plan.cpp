#include "j1979_historical_can_plan.hpp"
#include <cassert>
#include <stdexcept>
using namespace cd::network::history;
namespace {
constexpr auto vin="1G1FF3D36C9104199";
std::string row(std::string_view q,std::string_view r,std::string_view status="PASSED"){
    return "{\"request_hex\":\""+std::string(q)+"\",\"response_hex\":\""+std::string(r)+
        "\",\"status\":\""+std::string(status)+"\",\"detail\":null,\"duration_ms\":5}";
}
std::string wrap(const std::vector<std::string>& steps,bool completed=true,std::string_view stop="null"){
    std::string out="{\"declared_vin\":\""+std::string(vin)+"\",\"observed_vin\":\""+vin+
        "\",\"completed\":"+(completed?"true":"false")+",\"stop_reason\":"+std::string(stop)+",\"steps\":[";
    for(std::size_t i=0;i<steps.size();++i){if(i)out+=',';out+=steps[i];}
    return out+"]}";
}
void rejects(const std::string& s,PlanOrder order=PlanOrder::historical){
    bool failed=false;
    try{(void)inspect_plan(cd::json::parse_report(s),order,std::string(vin));}
    catch(const std::exception&){failed=true;}
    assert(failed);
}
}
int main(){
    {
        std::vector<Step> rows{
            {{1,0},Bytes{0x41,0,0x80,0,0,1},"PASSED","",1},
            {{1,0x20},Bytes{0x41,0x20,0x80,0,0,0},"PASSED","",1},
            {{1,0x0c},Bytes{0x41,0x0c,0x1a,0xf8},"PASSED","",1},
            {{1,0x0c},Bytes{0x41,0x0c,0x0f,0xa0},"PASSED","",1},
            {{2,2,0},Bytes{0x42,2,0,0,0},"PASSED","",1},
            {{3},Bytes{0x43,1,3,1},"PASSED","",1},
            {{7},std::nullopt,"TIMEOUT","",1},
            {{6,0},Bytes{0x46,0,0x80,0,0,1},"PASSED","",1},
            {{8,0},Bytes{0x48,0,0x80,0,0,0},"PASSED","",1},
            {{9,0},Bytes{0x49,0,0x40,0,0,0},"PASSED","",1}
        };
        const auto summary=summarize_observations(rows);
        assert(summary.inventories[0].state=="COMPLETE"&&summary.inventories[0].pages==2);
        assert((summary.inventories[0].ids==std::vector<unsigned>{1,33}));
        assert(summary.inventories[1].state=="NOT_APPLICABLE"&&summary.freeze_trigger_verified&&!summary.freeze_present);
        assert(summary.inventories[2].state=="PARTIAL"&&summary.inventories[2].pages==1);
        assert(summary.inventories[3].state=="COMPLETE"&&summary.inventories[4].state=="COMPLETE");
        assert(summary.dtcs[0].codes&&summary.dtcs[0].codes->front()=="P0301");
        assert(summary.dtcs[1].status=="TIMEOUT"&&!summary.dtcs[1].codes&&!summary.dtcs[2].status);
        assert(summary.measurements.size()==2&&summary.measurements[0].number==1726&&summary.measurements[1].number==1000);
        assert(!summary.completed&&!summary.sequence_exhausted&&!summary.basic_summary_checked);
        rows.push_back({{1,0x20},Bytes{0x41,0x20,0x80,0,0},"PASSED","",1});
        const auto truncated=summarize_observations(rows);
        assert(truncated.inventories[0].state=="PARTIAL"&&truncated.inventories[0].ids==std::vector<unsigned>{1});
    }
    {
    const auto decode=[](Bytes q,Bytes r){
        return cd::json::parse_report(decode_historical_application(q,r));
    };
    const auto rpm=decode({1,0x0c},{0x41,0x0c,0x1a,0xf8});
    assert(rpm.at("measurement").at("number").finite_number()==1726);
    const auto trigger=decode({2,2,0},{0x42,2,0,3,1});
    assert(trigger.at("freeze_trigger").at("dtc").string()=="P0301");
    for(unsigned mode:{3u,7u,10u}){
        const auto dtc=decode({static_cast<std::uint8_t>(mode)},
            {static_cast<std::uint8_t>(mode+0x40),1,0x42,7});
        assert(dtc.at("dtc_codes").array().front().string()=="C0207");
    }
    assert(decode({6,0x21},{0x46,0x21,1,0x24,0,1,0,0,0,2})
        .at("monitor_records").array().front().at("value_encoded").unsigned_integer()==1);
    assert(decode({8,0},{0x48,0,0x80,0,0,1}).at("supported_page").at("has_next_page").boolean());
    assert(decode({9,6},{0x49,6,1,0x12,0x34,0x56,0x78})
        .at("vehicle_info").at("values").array().front().string()=="12345678");
    assert(decode({1,0xc1},{0x41,0xc1,1}).at("shape").string()=="RAW");
    assert(decode({1,5},{0x7f,1,0x11}).at("negative_response_code").unsigned_integer()==17);
    assert(decode({1,5},{0x7f,1,0x78}).null());
    assert(decode({4},{0x44}).null());
    assert(decode({8,1},{0x48,1,0}).null());
    assert(decode({2,2,7},{0x42,2,7,3,1}).null());
    assert(decode({1,0xe0},{0x41,0xe0,0,0,0,1}).null());
    }
    {
        // Same native observations, former Python arithmetic, never replay
        // failed/late samples or claim the historical traversal was executed.
        const std::vector<Step> rows{
            {{1,0x0c},Bytes{0x41,0x0c,0x1a,0xf8},"PASSED","",1},
            {{1,0x0c},Bytes{0x41,0x0c,0x0f,0xa0},"FAILED","EXCHANGE_DEADLINE_EXCEEDED",20},
            {{1,5},Bytes{0x7f,1,0x31},"NOT_TESTED","NRC_31",1},
            {{1,0x41},Bytes{0x41,0x41,0,7,1,0},"RAW","",1}
        };
        const auto bound=cd::json::parse_report(observed_scan_export(rows,true,false,"OBSERVATION_INCOMPLETE"));
        assert(!bound.at("historical_recipe_executed").boolean());
        assert(!bound.at("physical_vehicle_verified").boolean());
        assert(bound.at("steps").array()[0].at("application_evidence").at("measurement").at("number").finite_number()==1726);
        assert(bound.at("steps").array()[1].at("application_evidence").null());
        assert(bound.at("steps").array()[2].at("application_evidence").at("negative_response_code").unsigned_integer()==0x31);
        assert(bound.at("derived_summary").at("operating_context").at("drive_cycle").at("support_verified").boolean()==false);
        const auto raw=cd::json::parse_report(observed_scan_export(rows,false,false,"VIN_UNVERIFIED"));
        for(const auto& step:raw.at("steps").array())assert(step.at("application_evidence").null());
        assert(raw.at("basic_summary").at("measurements").array().empty());
        assert(raw.at("derived_summary").at("operating_context").at("drive_cycle").null());
    }
    {
        const Bytes vin_response{0x49,2,1,'1','G','1','F','F','3','D','3','6','C','9','1','0','4','1','9','9'};
        const std::vector<Step> rows{
            {{9,2},vin_response,"PASSED","",1},
            {{6,0},Bytes{0x46,0,0xC0,0,0,1},"PASSED","",2},
            {{6,0x20},Bytes{0x46,0x20,0x80,0,0,0},"PASSED","",2},
            {{6,1},Bytes{0x46,1,1,0x24,0,1,0,0,0,2},"PASSED","",3},
            {{6,2},std::nullopt,"TIMEOUT","TIMEOUT",4},
            {{9,0},Bytes{0x49,0,0x40,0,0,0},"PASSED","",2},
            {{9,2},vin_response,"PASSED","",5}
        };
        const auto report=cd::json::parse_report(observed_scan_export(rows,true,true,""));
        const auto& members=report.at("monitor_and_info_reads").array();
        assert(members.size()==4);
        assert(members[0].at("identifier").unsigned_integer()==1&&
            members[0].at("initial_status").string()=="PASSED"&&
            members[0].at("observations").array()[0].at("response_hex").string()=="46010124000100000002");
        assert(members[1].at("identifier").unsigned_integer()==2&&
            members[1].at("initial_status").string()=="TIMEOUT"&&
            members[1].at("observations").array()[0].at("response_hex").null());
        assert(members[2].at("identifier").unsigned_integer()==0x21&&
            members[2].at("initial_status").string()=="NOT_QUERIED"&&
            members[2].at("observations").array().empty());
        assert(members[3].at("mode").unsigned_integer()==9&&
            members[3].at("identifier").unsigned_integer()==2&&
            members[3].at("observations").array().size()==2&&
            members[3].at("observations").array()[1].at("duration_ms").unsigned_integer()==5);
        // Preserve the existing identity gate for derived inventory claims.
        const auto unverified=cd::json::parse_report(observed_scan_export(rows,false,false,"VIN_UNVERIFIED"));
        assert(unverified.at("monitor_and_info_reads").array().empty());
        assert(unverified.at("steps").array().size()==rows.size());
    }
    const auto v=row("0902","4902013147314646334433364339313034313939");
    const auto support=row("0100","410008000000");
    const auto temp=row("0105","410564");
    std::vector<std::string> steps{v,row("03","4300"),row("07","4700"),row("0A","4A00"),
        support,temp,row("020200","4202000000"),row("0600","460000000000"),
        row("0800","480080000000"),row("0900","490040000000")};
    auto r=inspect_plan(cd::json::parse_report(wrap(steps)),PlanOrder::historical,std::string(vin));
    assert(r.completed&&r.initial_vin==vin&&!r.final_vin&&r.freeze_trigger_verified&&!r.freeze_present);
    {
        const auto described=[](std::string record,std::size_t length){
            const auto offset=record.find("\"detail\":null");
            assert(offset!=std::string::npos);
            record.replace(offset,std::string_view("\"detail\":null").size(),
                "\"detail\":\""+std::string(length,'x')+"\"");
            return record;
        };
        std::string codes="4328",calids="490410",cvns="490620";
        for(unsigned i=0;i<40;++i)codes+="0101";
        for(unsigned i=0;i<16;++i)calids+="4142434445464748494A4B4C4D4E4F50";
        for(unsigned i=0;i<32;++i)cvns+="12345678";
        auto large=steps;
        large[1]=described(row("03",codes),320);
        large.back()=row("0900","490054000000");
        large.push_back(described(row("0904",calids),320));
        large.push_back(described(row("0906",cvns),340));
        const auto result=inspect_plan(cd::json::parse_report(wrap(large)),PlanOrder::historical,std::string(vin));
        assert(result.completed&&result.dtcs[0].codes->size()==40);
        auto forged=large;
        forged[1]=described(row("03",codes),577);rejects(wrap(forged));
        forged=large;
        forged[10]=described(row("0904",calids),529);rejects(wrap(forged));
        forged=large;
        forged[11]=described(row("0906",cvns),545);rejects(wrap(forged));
        forged=large;
        forged[1]=described(row("03",codes,"FAILED"),257);rejects(wrap(forged));
        forged=large;
        forged[10]=described(row("0904","4904104142"),320);rejects(wrap(forged));
    }
    {
        // Windows keeps historical traversal but now requires a final VIN.
        // Old historical archives must not silently acquire this contract.
        const auto native=[&](const std::vector<std::string>& rows,bool completed,
            std::string_view stop,std::string_view final_vin,bool checked,bool rechecked){
            auto report=wrap(rows,completed,stop);
            report.pop_back();
            report+=",\"schema\":\"camarodiag-functional-j1979-can-v1\","
                "\"transport\":\"WINDOWS_J2534_ISOTP\",\"native_final_identity_required\":true,"
                "\"final_vin\":"+std::string(final_vin)+",\"final_vin_checked\":"+(checked?"true":"false")+
                ",\"vin_rechecked\":"+(rechecked?"true":"false")+"}";
            return report;
        };
        auto both=steps;both.push_back(v);
        const auto final_match=native(both,true,"null","\"1G1FF3D36C9104199\"",true,true);
        const auto checked=inspect_plan(cd::json::parse_report(final_match),PlanOrder::historical,std::string(vin));
        assert(checked.completed&&checked.final_vin==vin&&checked.sequence_exhausted);
        auto member_report=final_match;
        member_report.pop_back();
        member_report+=",\"monitor_and_info_reads\":[{\"mode\":9,\"identifier\":2,"
            "\"initial_status\":\"PASSED\",\"observations\":["+v+","+v+"]}]}";
        assert(inspect_plan(cd::json::parse_report(member_report),PlanOrder::historical,std::string(vin)).completed);
        for(const auto& [original,replacement]:{
            std::pair{R"("initial_status":"PASSED")",R"("initial_status":"NOT_QUERIED")"},
            std::pair{R"("identifier":2)",R"("identifier":4)"},
            std::pair{R"("observations":[)",R"("observations":[{"request_hex":"0902","response_hex":null,"status":"PASSED","duration_ms":5},)"}}){
            auto forged=member_report;
            const auto offset=forged.find(original);
            assert(offset!=std::string::npos);
            forged.replace(offset,std::string_view(original).size(),replacement);
            rejects(forged);
        }
        auto forged_response=member_report;
        const auto final_nested=forged_response.rfind("4902013147314646334433364339313034313939");
        assert(final_nested!=std::string::npos);
        forged_response.replace(final_nested,40,"4902013247314646334433364339313034313939");
        rejects(forged_response);

        rejects(native(steps,true,"null","null",false,false));
        rejects(native(both,true,"null","\"1G1FF3D36C9104199\"",false,true));
        rejects(native(both,true,"null","\"1G1FF3D36C9104199\"",true,false));
        rejects(native(both,true,"null","\"2G1FF3D36C9104199\"",true,true));
        rejects(wrap(both)); // no extra read permitted in old Python recipe
        auto changed=steps;changed.push_back(row("0902","4902013247314646334433364339313034313939"));
        const auto mismatch=native(changed,false,"\"FINAL_VIN_MISMATCH\"","\"2G1FF3D36C9104199\"",true,false);
        const auto mismatch_checked=inspect_plan(cd::json::parse_report(mismatch),PlanOrder::historical,std::string(vin));
        assert(!mismatch_checked.completed&&mismatch_checked.final_vin=="2G1FF3D36C9104199");
        rejects(native(changed,true,"null","\"2G1FF3D36C9104199\"",true,true));
        auto absent=steps;absent.push_back(R"({"request_hex":"0902","response_hex":null,"status":"NOT_TESTED","detail":"TIMEOUT","duration_ms":50})");
        const auto unavailable=native(absent,false,"\"FINAL_VIN_UNVERIFIED\"","null",true,false);
        const auto unavailable_checked=inspect_plan(cd::json::parse_report(unavailable),PlanOrder::historical,std::string(vin));
        assert(!unavailable_checked.completed&&!unavailable_checked.final_vin);
        const auto cancelled=native(steps,false,"\"CANCELLED\"","null",true,false);
        assert(!inspect_plan(cd::json::parse_report(cancelled),PlanOrder::historical,std::string(vin)).completed);
    }

    assert(r.inventories[0].ids==std::vector<unsigned>{5}&&r.inventories[1].state=="NOT_APPLICABLE");
    assert(r.inventories[3].ids==std::vector<unsigned>{1});
    assert(r.basic_summary_checked&&r.measurements.size()==1&&r.measurements[0].number==60);
    assert(r.dtcs[0].codes&&r.dtcs[0].codes->empty());
    // Former Python application_evidence is now reconstructed from the
    // inspected wire bytes, including absent and empty values.
    const auto projected=cd::json::parse_report(plan_report(r));
    const auto& projection=projected.at("steps").array();
    assert(projection.size()==steps.size());
    const auto& initial=projection[0].at("application_evidence");
    assert(initial.at("shape").string()=="PASSED");
    assert(initial.at("observed_vin").string()==vin);
    assert(initial.at("vehicle_info").at("values").array().front().string()==vin);
    assert(initial.at("measurement").null());
    for(unsigned i=1;i<=3;++i)
        assert(projection[i].at("application_evidence").at("dtc_codes").array().empty());
    const auto& page=projection[4].at("application_evidence").at("supported_page");
    assert(page.at("mode").unsigned_integer()==1&&page.at("base").unsigned_integer()==0);
    assert(page.at("supported_ids").array().front().unsigned_integer()==5);
    assert(!page.at("has_next_page").boolean());
    const auto& measurement=projection[5].at("application_evidence").at("measurement");
    assert(measurement.at("name").string()=="coolant-temperature");
    assert(measurement.at("number").finite_number()==60);
    const auto& freeze=projection[6].at("application_evidence").at("freeze_trigger");
    assert(!freeze.at("present").boolean()&&freeze.at("dtc").null());
    auto roundtrip=steps;
    for(std::size_t i=0;i<roundtrip.size();++i){
        roundtrip[i].pop_back();
        roundtrip[i]+=",\"application_evidence\":"+historical_application_json(r.steps[i])+"}";
    }
    assert(inspect_plan(cd::json::parse_report(wrap(roundtrip)),PlanOrder::historical,std::string(vin))
        .application_evidence_checked==steps.size());
    const auto evidence=[](Step s){return cd::json::parse_report(historical_application_json(s));};
    const auto nrc=evidence({{3},Bytes{0x7f,3,0x11},"NOT_TESTED","NRC_11",1});
    assert(nrc.at("shape").string()=="NEGATIVE"&&nrc.at("negative_response_code").unsigned_integer()==17);
    assert(evidence({{3},Bytes{0x7f,3,0x78},"NOT_TESTED","NRC_78",1}).null());
    assert(evidence({{3},Bytes{0x7f,3,0x11},"NOT_TESTED","NRC_12",1}).null());
    assert(evidence({{4},Bytes{0x44},"PASSED","",1}).null());
    assert(evidence({{1,5},Bytes{0x41,6,100},"PASSED","",1}).null());
    assert(evidence({{1,5},Bytes{0x41,5},"PASSED","",1}).null());
    assert(evidence({{1,5},Bytes{0x41,5,100},"RAW","",1}).null());
    assert(evidence({{6,1},Bytes{0x46,2,2,7,0xff,0xff,0,1,0x12,0x34},"PASSED","",1}).null());
    assert(evidence({{9,2},Bytes{0x49,2,1,0},"PASSED","",1}).null());
    assert(evidence({{1,5},Bytes{0x41,5,100},"NOT_TESTED","LATE_RESPONSE",1}).null());
    assert(evidence({{1,5},std::nullopt,"TIMEOUT","",1}).null());
    assert(evidence({{1,3},Bytes{0x41,3,2,4},"RAW","",1}).at("shape").string()=="RAW");
    const auto readiness=evidence({{1,1},Bytes{0x41,1,0x82,0x11,1,1},"PASSED","",1});
    assert(readiness.at("readiness").at("mil_on").boolean());
    assert(readiness.at("readiness").at("confirmed_dtc_count").unsigned_integer()==2);
    assert(!readiness.at("readiness").at("supported_monitors").at("misfire").boolean());
    assert(!readiness.at("readiness").at("supported_monitors").at("catalyst").boolean());
    const auto monitor=evidence({{6,1},Bytes{0x46,1,2,7,0xff,0xff,0,1,0x12,0x34},"PASSED","",1});
    const auto& record=monitor.at("monitor_records").array().front();
    assert(record.at("test_id").unsigned_integer()==2&&record.at("value_encoded").unsigned_integer()==65535);
    assert(record.at("minimum_encoded").unsigned_integer()==1&&record.at("maximum_encoded").unsigned_integer()==0x1234);
    const auto stored=evidence({{3},Bytes{0x43,2,1,0x23,0xc1,0x11},"PASSED","",1});
    assert(stored.at("dtc_codes").array()[0].string()=="P0123");
    assert(stored.at("dtc_codes").array()[1].string()=="U0111");
    const auto trigger_present=evidence({{2,2,0},Bytes{0x42,2,0,1,0x23},"PASSED","",1});
    assert(trigger_present.at("freeze_trigger").at("present").boolean());
    assert(trigger_present.at("freeze_trigger").at("dtc").string()=="P0123");

    const std::string envelope=R"({"schema":"camarodiag-functional-j1979-can-v1","protocol":"SAE-J1979","transport":"LINUX_SOCKETCAN_ISOTP","interface":"can0","tx_can_id":"7E0","rx_can_id":"7E8","physical_channel_confirmed_by_operator":true,"physical_vehicle_verified":false,)";
    const auto flat=envelope+wrap(steps).substr(1);
    const auto archived=inspect_socketcan_export(cd::json::parse_report(flat),std::string(vin));
    assert(archived.completed&&archived.initial_vin==vin&&!archived.final_vin);
    auto extended=flat;
    extended.replace(extended.find("7E0"),3,"18DA10F1");
    extended.replace(extended.find("7E8"),3,"18DAF110");
    assert(inspect_socketcan_export(cd::json::parse_report(extended),std::string(vin)).completed);
    const auto reject_export=[&](const std::string& report,std::optional<std::string> expected){
        bool failed=false;
        try{(void)inspect_socketcan_export(cd::json::parse_report(report),std::move(expected));}
        catch(const std::invalid_argument&){failed=true;}
        assert(failed);
    };
    reject_export(flat,{});
    reject_export(wrap(steps),std::string(vin));
    for(const auto& [original,change]:{
        std::pair{"7E8","7E9"},std::pair{"7E0","7E0X"},std::pair{"7E0","7DF"},
        std::pair{"can0",""},std::pair{"LINUX_SOCKETCAN_ISOTP","UNRELATED"},
        std::pair{R"("physical_vehicle_verified":false)",R"("physical_vehicle_verified":true)"},
        std::pair{R"("physical_channel_confirmed_by_operator":true)",R"("physical_channel_confirmed_by_operator":false)"}}){
        auto wrong=flat;wrong.replace(wrong.find(original),std::string_view(original).size(),change);
        reject_export(wrong,std::string(vin));
    }
    // A late VIN stays in raw evidence without becoming an observation;
    // Python may retain a finished sequence when closing the channel fails.
    const auto interrupted=[&](std::string_view body){
        return envelope+std::string(body.substr(1));
    };
    const auto late=interrupted(R"({"completed":false,"stop_reason":"BUDGET_EXHAUSTED","observed_vin":null,"steps":[{"request_hex":"0902","response_hex":"4902013147314646334433364339313034313939","status":"NOT_TESTED","detail":"LATE_RESPONSE","duration_ms":100,"application_evidence":null}]})");
    auto timeout_scan=inspect_socketcan_export(cd::json::parse_report(late),{});
    assert(!timeout_scan.completed&&!timeout_scan.initial_vin&&timeout_scan.steps.front().response);
    auto late_claim=late;const auto late_status=late_claim.find("NOT_TESTED");
    late_claim.replace(late_status,std::string_view("NOT_TESTED").size(),"PASSED");
    const auto observed_null=late_claim.find(R"("observed_vin":null)");
    late_claim.replace(observed_null,std::string_view(R"("observed_vin":null)").size(),
        R"("observed_vin":"1G1FF3D36C9104199")");
    const auto evidence_pos=late_claim.find(R"(,"application_evidence":null)");
    late_claim.erase(evidence_pos,std::string_view(R"(,"application_evidence":null)").size());
    reject_export(late_claim,{});
    const auto cancel=interrupted(R"({"completed":false,"stop_reason":"CANCELLED","cancelled":true,"observed_vin":null,"steps":[{"request_hex":"0902","response_hex":null,"status":"NOT_TESTED","detail":"CANCELLED","duration_ms":5}]})");
    assert(!inspect_socketcan_export(cd::json::parse_report(cancel),{}).completed);
    const auto no_exchange=interrupted(R"({"completed":false,"stop_reason":"PermissionError","transport_error":"PermissionError","observed_vin":null,"steps":[]})");
    assert(inspect_socketcan_export(cd::json::parse_report(no_exchange),{}).steps.empty());
    auto forged=interrupted(R"({"completed":false,"stop_reason":"VIN_MISMATCH","observed_vin":null,"steps":[]})");
    reject_export(forged,{});
    forged=interrupted(R"({"completed":false,"stop_reason":"TRANSPORT_ERROR","observed_vin":null,"steps":[]})");
    reject_export(forged,{});
    auto closed=interrupted(wrap(steps,false,R"("OSError")"));
    closed.pop_back();closed+=R"(,"transport_error":"OSError"})";
    const auto close_error=inspect_socketcan_export(cd::json::parse_report(closed),std::string(vin));
    assert(!close_error.completed&&close_error.sequence_exhausted&&close_error.initial_vin==vin);
    const auto metadata=[&](std::string_view fields){
        auto result=wrap(steps);result.pop_back();result+=fields;return result+"}";
    };
    const auto verified_metadata=inspect_plan(cd::json::parse_report(metadata(
        R"(,"vin_match":"MATCH","cancelled":false,"advertised_control_tests":[1],"not_executed":["MODE_04_CLEAR","MODE_05_LEGACY","MODE_08_CONTROL"],"duration_ms":50)")),
        PlanOrder::historical,std::string(vin));
    assert(verified_metadata.historical_metadata_fields_checked==5);
    assert(cd::json::parse_report(plan_report(verified_metadata)).at("historical_metadata_fields_checked").unsigned_integer()==5);
    for(const auto* bad:{
        R"(,"vin_match":"MISMATCH")",R"(,"cancelled":true)",
        R"(,"advertised_control_tests":[2])",R"(,"advertised_control_tests":[1,1])",
        R"(,"not_executed":["MODE_04_CLEAR","MODE_08_CONTROL"])",
        R"(,"duration_ms":1)",R"(,"duration_ms":3600001)",R"(,"duration_ms":-1)",
        R"(,"vin_match":"MATCH","vinMatch":"MATCH")"})
        rejects(metadata(bad));
    auto fake_timeout=steps;
    fake_timeout[1]=row("03","4300","TIMEOUT");
    rejects(wrap(fake_timeout));
    auto scalar_row=temp;
    scalar_row.pop_back();
    scalar_row+=",\"measurement\":{\"mode\":1,\"pid\":5,\"name\":\"coolant-temperature\",\"unit\":\"degC\",\"number\":60.0}}";
    auto with_summary=steps;with_summary[5]=scalar_row;
    assert(inspect_plan(cd::json::parse_report(wrap(with_summary)),PlanOrder::historical,std::string(vin)).basic_summary_checked);
    const auto position=scalar_row.find("60.0");assert(position!=std::string::npos);
    scalar_row.replace(position,4,"61.0");with_summary[5]=scalar_row;
    rejects(wrap(with_summary));
    auto aggregate=wrap(steps);aggregate.pop_back();
    aggregate+=",\"measurements\":[{\"mode\":1,\"pid\":5,\"name\":\"coolant-temperature\",\"unit\":\"degC\",\"number\":6e1}]}";
    assert(inspect_plan(cd::json::parse_report(aggregate),PlanOrder::historical,std::string(vin)).measurements.size()==1);
    aggregate=wrap(steps);aggregate.pop_back();aggregate+=",\"measurements\":[]}";
    rejects(aggregate);
    auto evidence_steps=steps;
    evidence_steps[4].pop_back();
    evidence_steps[4]+=",\"application_evidence\":{\"shape\":\"PASSED\",\"supported_page\":{\"mode\":1,\"base\":0,\"supported_ids\":[5],\"has_next_page\":false}}}";
    auto evidence_plan=inspect_plan(cd::json::parse_report(wrap(evidence_steps)),PlanOrder::historical,std::string(vin));
    assert(evidence_plan.application_evidence_checked==1);
    auto bad_page=evidence_steps[4];
    auto pid_pos=bad_page.find("\"supported_ids\":[5]");assert(pid_pos!=std::string::npos);
    bad_page.replace(pid_pos,std::string("\"supported_ids\":[5]").size(),"\"supported_ids\":[6]");
    evidence_steps[4]=bad_page;rejects(wrap(evidence_steps));
    evidence_steps=steps;evidence_steps[6].pop_back();
    evidence_steps[6]+=",\"application_evidence\":{\"shape\":\"PASSED\",\"freeze_trigger\":{\"present\":false,\"dtc\":null}}}";
    assert(inspect_plan(cd::json::parse_report(wrap(evidence_steps)),PlanOrder::historical,std::string(vin)).application_evidence_checked==1);
    auto& trigger=evidence_steps[6];auto pos=trigger.find("\"present\":false");assert(pos!=std::string::npos);
    trigger.replace(pos,std::string("\"present\":false").size(),"\"present\":true");
    rejects(wrap(evidence_steps));
    evidence_steps=steps;evidence_steps[0].pop_back();
    evidence_steps[0]+=",\"applicationEvidence\":{\"shape\":\"PASSED\",\"vehicleInfo\":{\"infoType\":2,\"values\":[\"1G1FF3D36C9104199\"]},\"observedVin\":\"1G1FF3D36C9104199\"}}";
    assert(inspect_plan(cd::json::parse_report(wrap(evidence_steps)),PlanOrder::historical,std::string(vin)).application_evidence_checked==1);
    evidence_steps=steps;evidence_steps[0].pop_back();evidence_steps[0]+=",\"application_evidence\":null}";
    rejects(wrap(evidence_steps));
    auto derived=steps;
    derived[4]=row("0100","410028000000");
    derived.insert(derived.begin()+5,row("0103","41030204","RAW"));
    derived[8]=row("0600","460080000000");
    derived.insert(derived.begin()+9,row("0601","4601010703E8000007D0"));
    // Descriptions of multi-record monitor results are bounded by raw record count.
    auto long_description=derived;
    auto& monitor_step=long_description[9];
    const auto detail_offset=monitor_step.find("\"detail\":null");
    assert(detail_offset!=std::string::npos);
    monitor_step.replace(detail_offset,std::string_view("\"detail\":null").size(),
        "\"detail\":\""+std::string(400,'x')+"\"");
    assert(inspect_plan(cd::json::parse_report(wrap(long_description)),PlanOrder::historical,std::string(vin)).completed);
    const auto overlong=monitor_step.find(std::string(400,'x'));
    monitor_step.replace(overlong,400,std::string(769,'x'));
    rejects(wrap(long_description));
    auto report=wrap(derived);
    const auto native=inspect_plan(cd::json::parse_report(report),PlanOrder::historical,std::string(vin));
    const auto groups=cd::json::parse_report(native.derived_summary);
    assert(groups.at("scaled_monitor_records").array().size()==1);
    assert(groups.at("status_records").array().size()==1);
    const auto& states=groups.at("status_records").array().front().at("states").array();
    assert(states.size()==2&&states[0].at("state").string()=="CLOSED_FEEDBACK");
    assert(states[0].at("raw_encoded").unsigned_integer()==2&&!states[0].find("number"));
    auto malformed_status=derived;
    malformed_status[5]=row("0103","410302","RAW");
    rejects(wrap(malformed_status));
    malformed_status[5]=row("0103","410302","FAILED");
    const auto failed_status=inspect_plan(cd::json::parse_report(wrap(malformed_status)),
        PlanOrder::historical,std::string(vin));
    assert(cd::json::parse_report(failed_status.derived_summary).at("status_records").array().empty());
    report.pop_back();
    report+=R"(,"scaled_monitor_records":[{"request_hex":"0601","record_index":0,"monitor_id":1,"test_id":1,"unit_scaling_id":7,"value_encoded":1000,"minimum_encoded":0,"maximum_encoded":2000,"scaled":{"definition":"ISO15031-5:2006-ANNEX-E-SUBSET","unit":"rpm","value":250.0,"minimum":0,"maximum":500,"numeric_relation":"WITHIN","monitor_verdict":null}}]})";
    assert(inspect_plan(cd::json::parse_report(report),PlanOrder::historical,std::string(vin)).derived_groups_checked==1);
    // Extended Windows report must match every added field, not just legacy arithmetic.
    auto extended_monitor_report=report;
    const auto field=extended_monitor_report.find("\"scaled\":{\"definition\":\"ISO15031-5:2006-ANNEX-E-SUBSET\"");
    assert(field!=std::string::npos);
    extended_monitor_report.insert(field,R"("monitor_key":"o2-b1-s1","monitor_definition":"ISO15031-5:2006-ANNEX-D","test_key":"rich-lean-threshold","test_namespace":"STANDARD_2006","gm_reference_candidate":null,"gm_reference_scaled":null,"additional_scaled_2011":null,)");
    const auto modern_monitor=inspect_plan(cd::json::parse_report(extended_monitor_report),PlanOrder::historical,std::string(vin));
    assert(modern_monitor.derived_groups_checked==1);
    assert(cd::json::parse_report(modern_monitor.derived_summary).at("scaled_monitor_records").array().front().at("monitor_key").string()=="o2-b1-s1");
    auto forged_monitor=extended_monitor_report;
    const auto key_position=forged_monitor.find("rich-lean-threshold");assert(key_position!=std::string::npos);
    forged_monitor.replace(key_position,std::string_view("rich-lean-threshold").size(),"invented-monitor");rejects(forged_monitor);
    forged_monitor=extended_monitor_report;
    const auto gm_position=forged_monitor.find("\"gm_reference_candidate\":null");assert(gm_position!=std::string::npos);
    forged_monitor.replace(gm_position,std::string_view("\"gm_reference_candidate\":null").size(),"\"gm_reference_candidate\":{}");rejects(forged_monitor);
    // GM rev4 candidate with no footnote and with a numbered footnote.
    auto gm_steps=derived;
    gm_steps[9]=row("0601","46018220000200010003018890000200010003");
    auto gm_report=wrap(gm_steps);gm_report.pop_back();
    gm_report+=R"(,"scaled_monitor_records":[{"request_hex":"0601","record_index":0,"monitor_id":1,"test_id":130,"unit_scaling_id":32,"value_encoded":2,"minimum_encoded":1,"maximum_encoded":3,"monitor_key":"o2-b1-s1","monitor_definition":"ISO15031-5:2006-ANNEX-D","test_key":null,"test_namespace":"MANUFACTURER_DEFINED_2006","gm_reference_candidate":{"key":"lambda-transition-ratio","reference":"GM-GMLAN-MODE06-REV4","footnote":null,"applicability_verified":false},"gm_reference_scaled":null,"additional_scaled_2011":null,"scaled":{"definition":"ISO15031-5:2006-ANNEX-E-SUBSET","unit":"ratio","value":0.0078125,"minimum":0.00390625,"maximum":0.01171875,"numeric_relation":"WITHIN","monitor_verdict":null}},{"request_hex":"0601","record_index":1,"monitor_id":1,"test_id":136,"unit_scaling_id":144,"value_encoded":2,"minimum_encoded":1,"maximum_encoded":3,"monitor_key":"o2-b1-s1","monitor_definition":"ISO15031-5:2006-ANNEX-D","test_key":null,"test_namespace":"MANUFACTURER_DEFINED_2006","gm_reference_candidate":{"key":"lambda-transition-asymmetry","reference":"GM-GMLAN-MODE06-REV4","footnote":3,"applicability_verified":false},"gm_reference_scaled":null,"additional_scaled_2011":null,"scaled":{"definition":"ISO15031-5:2006-ANNEX-E-SUBSET","unit":"ms","value":2,"minimum":1,"maximum":3,"numeric_relation":"WITHIN","monitor_verdict":null}}]})";
    assert(inspect_plan(cd::json::parse_report(gm_report),PlanOrder::historical,std::string(vin)).derived_groups_checked==1);
    auto wrong_footnote=gm_report;
    const auto absent_note=wrong_footnote.find("\"footnote\":null");
    assert(absent_note!=std::string::npos);
    wrong_footnote.replace(absent_note,std::string_view("\"footnote\":null").size(),"\"footnote\":0");
    rejects(wrong_footnote);
    wrong_footnote=gm_report;
    const auto numbered_note=wrong_footnote.find("\"footnote\":3");assert(numbered_note!=std::string::npos);
    wrong_footnote.replace(numbered_note,std::string_view("\"footnote\":3").size(),"\"footnote\":4");
    rejects(wrong_footnote);
    const auto raw_position=report.find("\"value_encoded\":1000");assert(raw_position!=std::string::npos);
    report.replace(raw_position,std::string("\"value_encoded\":1000").size(),"\"value_encoded\":1001");
    rejects(report);
    // PID65 in a newer native status projection; the older archive may
    // omit this catalogue entry, but a claimed value must match the bytes.
    auto aux_status_steps=steps;
    aux_status_steps[4]=row("0100","410008000001");
    aux_status_steps.insert(aux_status_steps.begin()+5,{
        row("0120","412000000001"),row("0140","414000000001"),
        row("0160","416008000000")});
    aux_status_steps.insert(aux_status_steps.begin()+9,row("0165","41650202","RAW"));
    auto aux_status_body=wrap(aux_status_steps);aux_status_body.pop_back();
    const auto legacy_aux=inspect_plan(cd::json::parse_report(aux_status_body+",\"status_records\":[]}"),
        PlanOrder::historical,std::string(vin));
    assert(legacy_aux.derived_groups_checked==1);
    auto current_aux=aux_status_body+R"(,"status_records":[{"request_hex":"0165","states":[{"pid":101,"name":"automatic-transmission-gear-state","raw_encoded":1,"state":"IN_GEAR"}]}]})";
    const auto verified_aux=inspect_plan(cd::json::parse_report(current_aux),PlanOrder::historical,std::string(vin));
    assert(verified_aux.derived_groups_checked==1);
    assert(cd::json::parse_report(verified_aux.derived_summary).at("status_records").array().size()==1);
    current_aux.replace(current_aux.find("IN_GEAR"),7,"PARK_OR_NEUTRAL");rejects(current_aux);
    {
        auto long_multi=steps;
        long_multi[4]=row("0100","410008000001");
        long_multi.insert(long_multi.begin()+5,{
            row("0120","412000000001"),row("0140","414000000001"),
            row("0160","416000000001"),row("0180","418000000010")});
        std::string payload="419CFF";
        for(unsigned i=0;i<8;++i)payload+="0101";
        const auto described=[&](std::string response,std::size_t length,std::string_view status="RAW"){
            auto record=row("019C",response,status);
            const auto offset=record.find("\"detail\":null");
            assert(offset!=std::string::npos);
            record.replace(offset,std::string_view("\"detail\":null").size(),
                "\"detail\":\""+std::string(length,'x')+"\"");
            return record;
        };
        long_multi.insert(long_multi.begin()+10,described(payload,600));
        const auto parsed=inspect_plan(cd::json::parse_report(wrap(long_multi)),PlanOrder::historical,std::string(vin));
        const auto evidence=cd::json::parse_report(parsed.derived_summary);
        assert(parsed.completed&&evidence.at("multi_signal_records").array().front().at("signals").array().size()==8);
        long_multi[10]=described(payload,1281);rejects(wrap(long_multi));
        long_multi[10]=described(payload.substr(0,payload.size()-2),257);rejects(wrap(long_multi));
        long_multi[10]=described(payload,257,"FAILED");rejects(wrap(long_multi));
    }
    auto multis=steps;
    // PID 14 (narrowband) with unavailable trim, PID 24 with historical
    // arithmetic, and extended PID 84 with an exact old-catalogue exclusion.
    multis[4]=row("0100","410008001001");
    multis.insert(multis.begin()+5,row("0120","412010000001"));
    multis.insert(multis.begin()+6,row("0140","414000000001"));
    multis.insert(multis.begin()+7,row("0160","416000000001"));
    multis.insert(multis.begin()+8,row("0180","418010000000"));
    multis.insert(multis.begin()+10,row("0114","411464FF","RAW"));
    multis.insert(multis.begin()+11,row("0124","412480002000","RAW"));
    multis.insert(multis.begin()+12,row("0184","418464","RAW"));
    auto multi_body=wrap(multis);
    const auto mplan=inspect_plan(cd::json::parse_report(multi_body),PlanOrder::historical,std::string(vin));
    assert(cd::json::parse_report(mplan.derived_summary).at("multi_signal_records").array().size()==3);
    const std::string saved=R"([{"request_hex":"0114","signals":[{"pid":20,"name":"o2-sensor-1-voltage","unit":"V","raw_encoded":100,"number":0.5}]},{"request_hex":"0124","signals":[{"pid":36,"name":"wideband-o2-sensor-1-equivalence-ratio","unit":"ratio","raw_encoded":32768,"number":1},{"pid":36,"name":"wideband-o2-sensor-1-voltage","unit":"V","raw_encoded":8192,"number":1}]}])";
    multi_body.pop_back();multi_body+=",\"multi_signal_records\":"+saved+"}";
    const auto old=inspect_plan(cd::json::parse_report(multi_body),PlanOrder::historical,std::string(vin));
    assert(cd::json::parse_report(old.derived_summary).at("multi_signal_report_catalog").string()=="HISTORICAL_49");
    auto wrong_multi=multi_body;const auto number_pos=wrong_multi.find("\"number\":0.5");
    assert(number_pos!=std::string::npos);wrong_multi.replace(number_pos,12,"\"number\":0.6");rejects(wrong_multi);
    auto contextual=steps;
    contextual[4]=row("0100","410004200008");
    contextual[5]=row("0106","41068080","RAW");
    contextual.insert(contextual.begin()+6,row("010B","410B64"));
    contextual.insert(contextual.begin()+7,row("011D","411D30"));
    auto context_body=wrap(contextual);
    context_body.pop_back();
    context_body+=R"(,"contextual_measurements":{"configuration":[{"pid":79,"state":"DEFAULT_UNSUPPORTED","data_hex":null},{"pid":80,"state":"DEFAULT_UNSUPPORTED","data_hex":null}],"records":[{"request_hex":"010B","configuration_pid":79,"signals":[{"name":"intake-manifold-absolute-pressure","unit":"kPa","raw_encoded":100,"number":100,"scale_source":"DEFAULT"}]}]},"operating_context":{"drive_cycle":null,"fuel_trims":[{"request_hex":"0106","frame":null,"layout_1d":48,"upper_bank_verified":true,"signals":[{"bank":1,"name":"short-term-fuel-trim-bank-1","raw_encoded":128,"unit":"%","number":0,"attribution":"DEFINED"},{"bank":3,"name":"short-term-fuel-trim-bank-3","raw_encoded":128,"unit":"%","number":0,"attribution":"DEFINED"}]}]}})";
    const auto ctx=inspect_plan(cd::json::parse_report(context_body),PlanOrder::historical,std::string(vin));
    assert(ctx.derived_groups_checked==2);
    const auto scale_pos=context_body.find("\"number\":100");assert(scale_pos!=std::string::npos);
    context_body.replace(scale_pos,12,"\"number\":101");rejects(context_body);
    // Historic scans retain RAW for usable Mode 01 context records, but a
    // malformed current-cycle or scaling reply was not a positive read.
    auto drive_context=steps;
    drive_context[4]=row("0100","410080000001");
    drive_context[5]=row("0120","412000000001");
    drive_context.insert(drive_context.begin()+6,{row("0140","414080030000"),
        row("0101","410180070100"),row("0141","414100110101","RAW"),
        row("014F","414F00000064","RAW"),row("0150","415020000000","RAW")});
    const auto drive=inspect_plan(cd::json::parse_report(wrap(drive_context)),PlanOrder::historical,std::string(vin));
    const auto operating=cd::json::parse_report(drive.derived_summary).at("operating_context");
    assert(operating.at("drive_cycle").at("support_verified").boolean());
    assert(operating.at("drive_cycle").at("baseline_raw_hex").string()=="80070100");
    assert(operating.at("drive_cycle").at("monitors").array().front().at("enabled").boolean());
    for(const auto bad:{"4141001101","414101110101","414100800000","414100001000","414100080400"}){
        auto corrupt=drive_context;
        corrupt[8]=row("0141",bad,"RAW");rejects(wrap(corrupt));
    }
    for(const auto bad:{"415020","415020000001","41502000000000"}){
        auto corrupt=drive_context;
        corrupt[10]=row("0150",bad,"RAW");rejects(wrap(corrupt));
    }
    auto corrupt=drive_context;
    corrupt[9]=row("014F","414F000000","RAW");rejects(wrap(corrupt));
    drive_context[8]=row("0141","4141001101","FAILED");
    const auto failed=inspect_plan(cd::json::parse_report(wrap(drive_context)),PlanOrder::historical,std::string(vin));
    assert(cd::json::parse_report(failed.derived_summary).at("operating_context").at("drive_cycle").null());
    auto changed=steps;changed[5]=row("0106","410680");rejects(wrap(changed));
    changed=steps;changed[5]=row("0105","4105");rejects(wrap(changed));
    changed=steps;changed[5]=row("04","44");rejects(wrap(changed));
    changed=steps;changed.push_back(v);rejects(wrap(changed));
    changed=steps;changed.pop_back();rejects(wrap(changed));
    auto partial=inspect_plan(cd::json::parse_report(wrap(changed,false,"\"BUDGET_EXHAUSTED\"")),PlanOrder::historical,std::string(vin));
    assert(!partial.completed&&!partial.sequence_exhausted);
    auto android=steps;android.erase(android.begin()+4);android.insert(android.begin(),support);android.push_back(v);
    auto a=inspect_plan(cd::json::parse_report(wrap(android)),PlanOrder::android,std::string(vin));
    assert(a.completed&&a.final_vin==vin);
    rejects(wrap(steps),PlanOrder::android);
    auto json=cd::json::parse_report(plan_report(a,"digest"));
    assert(!json.at("derived_projections_verified").boolean()&&!json.at("physical_vehicle_verified").boolean());
}
