#include "j1979_legacy_scan_history.hpp"
#include <algorithm>
#include <cassert>
#include <fstream>
#include <sstream>
#include <stdexcept>
using namespace cd::legacy;
using namespace cd::legacy::history;
namespace {
constexpr std::string_view vin="1G1FA1RXXR0123456";
struct Reply {unsigned source;Data payload;};
Data wire(Protocol p,const Reply& r,bool driver){
    assert(r.payload.size()<=7);
    const bool kwp=p==Protocol::kwp_slow||p==Protocol::kwp_fast;
    Data out(3+r.payload.size()+(!driver?1u:0u));
    out[0]=static_cast<std::uint8_t>(kwp?(0x80u|r.payload.size()):(p==Protocol::pwm?0x41:0x48));
    out[1]=kwp?0xf1:0x6b;
    out[2]=static_cast<std::uint8_t>(r.source);
    std::copy(r.payload.begin(),r.payload.end(),out.begin()+3);
    if(!driver)out.back()=checksum(p,Bytes(out).first(out.size()-1));
    return out;
}
std::string address(unsigned n){return hex(Data{static_cast<std::uint8_t>(n)});}
std::string row(Protocol p,std::string_view command,std::vector<Reply> replies,bool driver,std::string_view status="PASSED"){
    std::ostringstream o;const auto q=unhex(command);
    o<<"{\"request_hex\":"<<cd::json::quote(command)<<",\"duration_ms\":1,\"status\":"<<cd::json::quote(status);
    if(driver){
        assert(q.size()<=7);
        const bool kwp=p==Protocol::kwp_slow||p==Protocol::kwp_fast;
        Data tx(3+q.size());
        tx[0]=static_cast<std::uint8_t>(kwp?(0xc0u|q.size()):(p==Protocol::pwm?0x61:0x68));
        tx[1]=kwp?0x33:0x6a;
        tx[2]=0xf1;
        std::copy(q.begin(),q.end(),tx.begin()+3);
        o<<",\"tx_hex\":"<<cd::json::quote(hex(tx))<<",\"responses\":[";
        bool first=true;
        for(const auto& r:replies){
            if(r.source!=0x10)continue;
            if(!first)o<<',';
            first=false;
            o<<"{\"source\":\"10\",\"raw_hex\":"<<cd::json::quote(hex(wire(p,r,true)))
                <<",\"payload_hex\":"<<cd::json::quote(hex(r.payload))<<",\"timestamp\":1}";
        }
        o<<']';
    }else{
        std::string raw;bool first=true;
        o<<",\"frames\":[";
        for(const auto& r:replies){
            if(!first){o<<',';raw+='\r';}
            first=false;
            const auto frame=hex(wire(p,r,false));raw+=frame;
            o<<"{\"source\":"<<cd::json::quote(address(r.source))<<",\"raw_hex\":"<<cd::json::quote(frame)
                <<",\"payload_hex\":"<<cd::json::quote(hex(r.payload))<<'}';
        }
        o<<"],\"raw_response\":"<<cd::json::quote(raw.empty()?"NO DATA":raw)<<",\"records_hex\":[";
        first=true;
        for(const auto& r:replies)if(r.source==0x10&&(status=="PASSED"||status=="RAW")){
            if(!first)o<<',';
            first=false;
            o<<cd::json::quote(hex(r.payload));
        }
        o<<']';
    }
    o<<'}';return o.str();
}
std::string fixture(Protocol p,bool driver=false,bool mismatch=false){
    std::ostringstream o;
    const auto selected=mismatch?"1FA6P8TH0L5100000":vin;
    o<<"{\"schema\":\"camarodiag-functional-j1979-legacy-v1\",";
    if(driver){
        constexpr std::array<std::string_view,5> variants{"Pwm","Vpw","Iso9141","KwpSlow","KwpFast"};
        o<<"\"variant\":"<<cd::json::quote(variants[static_cast<unsigned>(p)-1])<<",\"baud\":"<<(p==Protocol::pwm?41600:10400)
            <<",\"selected_response_source\":\"10\",\"initialization_evidence\":"
            <<(p==Protocol::kwp_fast?"\"83F110C1E98F\"":"\"0808\"")<<",\"result\":{";
    }else{
        o<<"\"expected_protocol\":"<<static_cast<unsigned>(p)<<",\"observed_protocol\":"<<static_cast<unsigned>(p)
            <<",\"raw_protocol_response\":"<<cd::json::quote("ATDPN\r"+std::to_string(static_cast<unsigned>(p))+"\r>")
            <<",\"other_response_sources\":[\"11\"],";
    }
    o<<"\"transport_observed\":true,\"selected_response_source\":\"10\",\"declared_vin\":"<<cd::json::quote(selected)
        <<",\"observed_vin\":"<<cd::json::quote(vin)<<",\"completed\":"<<(mismatch?"false":"true")
        <<",\"stop_reason\":"<<(mismatch?"\"VIN_MISMATCH\"":"null")<<",\"duration_ms\":100,\"steps\":[";
    bool first=true;
    auto emit=[&](std::string_view q,std::vector<Reply> replies,std::string_view status="PASSED"){
        if(!first)o<<',';
        first=false;o<<row(p,q,std::move(replies),driver,status);
    };
    emit("0100",{{0x10,unhex("410088100000")},{0x11,unhex("410000080000")}});
    emit("0900",{{0x10,unhex("490001C0000000")}});
    emit("0901",{{0x10,unhex("490105")}});
    Data data{0,0,0};data.insert(data.end(),vin.begin(),vin.end());
    std::vector<Reply> vin_rows;
    for(unsigned i=0;i<5;++i){
        Data part{0x49,2,static_cast<std::uint8_t>(i+1)};
        part.insert(part.end(),data.begin()+4*i,data.begin()+4*i+4);
        vin_rows.push_back({0x10,std::move(part)});
    }
    vin_rows.push_back({0x11,unhex("49020100000041")});emit("0902",vin_rows);
    if(!mismatch){
        emit("03",{{0x10,unhex("43012300000000")},{0x11,unhex("43045600000000")}});
        emit("07",{{0x10,unhex("47000000000000")}});
        emit("0A",{{0x10,unhex("7F0A11")}},"NOT_TESTED");
        emit("0101",{{0x10,unhex("410100000000")}});
        emit("0105",{{0x10,unhex("41055A")}});
        emit("010C",{{0x10,unhex("410C0FA0")}});
        emit("020200",{{0x10,unhex("4202000000")}});
        emit("0600",{{0x10,unhex("4600FF80000000")}});
        emit("0601",{{0x10,unhex("46018100010002")}});
        emit("08000000000000",{{0x10,unhex("48000080000000")}});
    }
    o<<']';
    if(!mismatch)o<<R"(,"measurements":[{"mode":1,"pid":5,"name":"coolant-temperature","number":50.0,"unit":"degC","source":"10"},{"mode":1,"pid":12,"name":"engine-rpm","number":1000.0,"unit":"rpm","source":"10"}],"dtc_modes":[{"mode":3,"codes":["P0123"]},{"mode":7,"codes":[]},{"mode":10,"codes":null}],"inventory":[{"mode":1,"sensor_mask":null,"state":"COMPLETE","verified_pages":1,"advertised_ids":[1,5,12]},{"mode":2,"sensor_mask":null,"state":"NOT_APPLICABLE","verified_pages":0,"advertised_ids":[]},{"mode":6,"sensor_mask":null,"state":"COMPLETE","verified_pages":1,"advertised_ids":[1]},{"mode":8,"sensor_mask":null,"state":"COMPLETE","verified_pages":1,"advertised_ids":[1]},{"mode":9,"sensor_mask":null,"state":"COMPLETE","verified_pages":1,"advertised_ids":[1,2]}],"freeze_triggers":[{"present":false,"dtc":null}],"advertised_control_tests":[1],"readiness":{"mil_on":false,"confirmed_dtc_count":0,"compression_ignition":false,"byte_b":0,"byte_c":0,"byte_d":0,"supported_monitors":{}},"legacy_monitor_results":[{"mode":6,"test_id":1,"sensor_mask":null,"encoded_data_hex":"8100010002","component_and_limit_encoded":129,"component_id":1,"limit_type":"MINIMUM","value_encoded":1,"limit_encoded":2,"encoded_relation":"BELOW","scaled":null,"monitor_verdict":null,"request_hex":"0601","record_index":0}])";
    o<<'}';if(driver)o<<'}';return o.str();
}
// Generate original legacy discovery evidence using the same frame
// builder as the historical scan. Conflicting and negative responders
// remain in the transcript but never authorize another selected source.
std::string discovery_fixture(Protocol p,bool changed=false,bool missing=false){
    using V=cd::json::Value;
    const unsigned selected=missing?0x13:0x10;
    std::vector<Reply> replies{
        {selected,unhex(changed?"410080000000":"410088100000")},
        {0x11,unhex("410040000000")},{0x11,unhex("410020000000")},
        {0x12,unhex("7F0111")}};
    const auto step=cd::json::parse(row(p,"0100",replies,false));
    const auto& frames=step.at("frames").array();
    const auto number=[](unsigned n){return V{cd::json::Integer{std::to_string(n)}};};
    const auto text=[](std::string v){return V{std::move(v)};};
    const auto responder=[&](unsigned source,std::string status,V detail,V pids,V next,V::Array evidence){
        return V{V::Object{{"source",text(address(source))},{"status",text(status)},
            {"detail",detail},{"supported_pids",pids},{"has_next_page",next},{"frames",V{std::move(evidence)}}}};
    };
    V::Array groups{
        responder(0x11,"FAILED",text("AMBIGUOUS_OR_INVALID_PID00"),V{},V{},{frames[1],frames[2]}),
        responder(0x12,"NOT_TESTED",text("NRC_11"),V{},V{},{frames[3]})};
    auto positive=responder(selected,"PASSED",V{},V{changed?V::Array{number(1)}:V::Array{number(1),number(5),number(12)}},V{false},{frames[0]});
    groups.insert(missing?groups.end():groups.begin(),std::move(positive));
    return cd::json::serialize(V{V::Object{
        {"schema",text("camarodiag-functional-j1979-legacy-discovery-v1")},
        {"expected_protocol",number(static_cast<unsigned>(p))},{"observed_protocol",number(static_cast<unsigned>(p))},
        {"completed",V{true}},{"stop_reason",V{}},{"steps",V{V::Array{step}}},{"responders",V{groups}}
    }});
}
std::string change(std::string s,std::string_view from,std::string_view to){
    const auto pos=s.find(from);assert(pos!=std::string::npos);s.replace(pos,from.size(),to);return s;
}
void rejects(const std::string& text,std::optional<std::string> expected=std::nullopt){
    bool failed=false;
    try{(void)inspect_historical_scan(cd::json::parse_report(text),expected);}
    catch(const std::exception&){failed=true;}
    assert(failed);
}
}
int main(int argc,char** argv){
    if(argc==4&&std::string_view(argv[1])=="--write-cli-fixtures"){
        std::ofstream discovery(argv[2],std::ios::binary|std::ios::trunc);
        std::ofstream scan(argv[3],std::ios::binary|std::ios::trunc);
        discovery<<discovery_fixture(Protocol::vpw)<<'\n';
        scan<<fixture(Protocol::vpw)<<'\n';
        discovery.close();scan.close();return discovery&&scan?0:2;
    }
    assert(argc==1);
    for(unsigned n=1;n<=5;++n)for(bool driver:{false,true}){
        const auto p=static_cast<Protocol>(n);
        const auto raw=fixture(p,driver);
        const auto inspected=inspect_historical_scan(cd::json::parse_report(raw),std::string(vin));
        assert(inspected.completed&&inspected.observed_vin==vin&&inspected.driver==driver);
        assert(inspected.dtcs.at(3)==std::set<std::string>{"P0123"});
        assert(inspected.dtcs.at(7).empty()&&!inspected.dtcs.contains(10));
        assert(inspected.checked_summary_fields.size()==7);
        DiscoveryInspection discovery{};discovery.protocol=p;discovery.completed=true;discovery.eligible={0x10};
        Responder responder{};responder.source=0x10;responder.status="PASSED";
        responder.bitmap=std::array<std::uint8_t,4>{0x88,0x10,0,0};discovery.responders={responder};
        const auto raw_discovery=history::inspect(cd::json::parse(discovery_fixture(p)));
        assert(raw_discovery.completed&&raw_discovery.eligible==std::vector<unsigned>{0x10});
        assert(raw_discovery.responders.size()==3&&raw_discovery.checksum_verified);
        assert(raw_discovery.responders[1].status=="FAILED"&&raw_discovery.responders[2].status=="NOT_TESTED");
        assert(compare_historical_discovery_scan(raw_discovery,inspected).at("bitmap_unchanged").boolean());
        const auto changed=history::inspect(cd::json::parse(discovery_fixture(p,true)));
        assert(!compare_historical_discovery_scan(changed,inspected).at("bitmap_unchanged").boolean());
        const auto absent=history::inspect(cd::json::parse(discovery_fixture(p,false,true)));
        bool absent_denied=false;
        try{(void)compare_historical_discovery_scan(absent,inspected);}catch(const std::invalid_argument&){absent_denied=true;}
        assert(absent_denied);
        const auto binding=compare_historical_discovery_scan(discovery,inspected,"discovery-digest","scan-digest");
        assert(binding.at("bitmap_unchanged").boolean()&&binding.at("scan_completed").boolean());
        assert(!binding.at("current_authorization_verified").boolean());
        assert(binding.at("scan_sha256").string()=="scan-digest");
        discovery.responders[0].bitmap=std::array<std::uint8_t,4>{0x80,0,0,0};
        assert(!compare_historical_discovery_scan(discovery,inspected).at("bitmap_unchanged").boolean());
        discovery.eligible.clear();bool denied=false;
        try{(void)compare_historical_discovery_scan(discovery,inspected);}catch(const std::invalid_argument&){denied=true;}
        assert(denied);
        if(!driver)assert(inspected.other_sources==std::set<unsigned>{0x11});
        const auto proof=cd::json::parse_report(historical_scan_report(inspected));
        assert(proof.at("link_checksum_verified").boolean()!=driver&&!proof.at("physical_vehicle_verified").boolean());
        const auto archived=cd::json::parse_report(archived_scan_report(inspected,std::string(64,'a')));
        assert(archived.at("schema").string()=="camarodiag-j1979-legacy-inspection-v1");
        assert(archived.at("verified").boolean()&&archived.at("vin_match").string()=="MATCH");
        assert(archived.at("link_checksum_verified").boolean()!=driver);
        assert(!archived.at("physically_addressed").boolean()&&!archived.find("derived"));
        assert(archived.at("source_sha256").string()==std::string(64,'a'));
        assert(archived.at("other_response_sources").array().size()==(driver?0:1));
        assert(archived.at("inventory").array()[1].at("mode").unsigned_integer()==9);
        assert(archived.at("steps").array()[0].at("response_hex").string()=="410088100000");
        assert(archived.at("dtc_modes").array()[2].at("codes").null());
        assert(archived.at("steps").array()[3].at("response_hex").null());
        auto claims=cd::json::parse_report(raw).object();
        auto body=driver?claims.at("result").object():claims;
        body["contextual_measurements"]=archived.at("contextual_measurements");
        body["operating_context"]=archived.at("operating_context");
        if(driver)claims["result"]=cd::json::Value{body};else claims=body;
        const auto context_checked=inspect_historical_scan(cd::json::Value{claims});
        assert(context_checked.checked_summary_fields.size()==9);
        body["contextual_measurements"]=cd::json::Value{cd::json::Value::Object{}};
        if(driver)claims["result"]=cd::json::Value{body};else claims=body;
        rejects(cd::json::serialize(cd::json::Value{claims}));
        const auto& derived=proof.at("derived");
        assert(derived.at("identification").array().at(0).at("values").array().at(0).string()==vin);
        assert(derived.at("dtc_modes").array().at(0).at("codes").array().at(0).string()=="P0123");
        assert(derived.at("monitor_records").array().at(0).at("value_encoded").unsigned_integer()==1);
        assert(derived.at("measurements").array().size()==2);
        assert(derived.at("mode08_availability").at("2").string()=="NOT_ADVERTISED");
        assert(derived.at("mode08_availability").at("3").string()=="NOT_ADVERTISED");
        assert(derived.at("dpf_assessment").at("rpm").finite_number()==1000.0);
        assert(!derived.at("dpf_assessment").at("activation_authorized").boolean());
        assert(!derived.at("inducement_assessment").at("activation_authorized").boolean());
        auto control_claims=cd::json::parse_report(raw).object();
        auto control_body=driver?control_claims.at("result").object():control_claims;
        for(auto key:{"mode08_availability","dpf_assessment","inducement_assessment"})
            control_body[key]=derived.at(key);
        auto pack=[&](){
            auto root=control_claims;
            if(driver)root["result"]=cd::json::Value{control_body};else root=control_body;
            return cd::json::Value{std::move(root)};
        };
        const auto verified=inspect_historical_scan(pack());
        assert(verified.checked_summary_fields.size()==10);
        auto wrong=control_body.at("mode08_availability").object();
        wrong["2"]=cd::json::Value{std::string("ADVERTISED")};
        control_body["mode08_availability"]=cd::json::Value{wrong};
        rejects(cd::json::serialize(pack()));
        control_body["mode08_availability"]=derived.at("mode08_availability");
        auto forged=control_body.at("dpf_assessment").object();
        forged["activation_authorized"]=cd::json::Value{true};
        control_body["dpf_assessment"]=cd::json::Value{forged};
        rejects(cd::json::serialize(pack()));
        control_body["dpf_assessment"]=derived.at("dpf_assessment");
        control_body["inducement_assessment"]=cd::json::Value{};
        rejects(cd::json::serialize(pack()));

        rejects(change(raw,"\"number\":50.0","\"number\":51.0"));
        rejects(change(raw,"\"number\":1000.0","\"number\":999.0"));
        rejects(change(raw,"\"codes\":[\"P0123\"]","\"codes\":[\"P0456\"]"));
        rejects(change(raw,"\"advertised_ids\":[1,5,12]","\"advertised_ids\":[1,5,13]"));
        rejects(change(raw,"\"value_encoded\":1","\"value_encoded\":2"));
        rejects(change(raw,"\"mil_on\":false","\"mil_on\":true"));
        rejects(change(raw,"\"request_hex\":\"0105\"","\"request_hex\":\"04\""));
        rejects(change(raw,"\"request_hex\":\"0105\"","\"request_hex\":\"010D\""));
        rejects(change(raw,"\"selected_response_source\":\"10\"","\"selected_response_source\":\"11\""));
        rejects(change(raw,"\"completed\":true","\"completed\":false"));
        if(driver){
            const auto alternate=change(raw,"\"advertised_ids\":[1,5,12]","\"advertised_ids\":\"AQUM\"");
            assert(inspect_historical_scan(cd::json::parse_report(alternate)).completed);
            rejects(change(raw,"\"payload_hex\":\"41055A\"","\"payload_hex\":\"41055B\""));
        }else{
            const auto f=hex(wire(p,{0x10,unhex("41055A")},false));
            auto corrupt=f;corrupt.back()=corrupt.back()=='0'?'1':'0';
            rejects(change(raw,f,corrupt));
            rejects(change(raw,"\"records_hex\":[\"41055A\"]","\"records_hex\":[\"41055B\"]"));
        }
    }
    const auto mismatch=fixture(Protocol::vpw,false,true);
    const auto partial=inspect_historical_scan(cd::json::parse_report(mismatch));
    assert(!partial.completed&&partial.stop=="VIN_MISMATCH"&&partial.steps.size()==4);
    const auto negative=cd::json::parse_report(archived_scan_report(partial,std::string(64,'b')));
    assert(negative.at("vin_match").string()=="MISMATCH"&&!negative.at("completed").boolean());
    assert(negative.at("measurements").array().empty());
    assert(!negative.at("physical_vehicle_verified").boolean());
    auto android=cd::json::parse_report(fixture(Protocol::vpw)).object();
    android["schema"]=cd::json::Value{std::string("camarodiag-functional-j1979-legacy-source-v1")};
    android["rawProtocolResponse"]=cd::json::Value{std::string("atdpn\r2\r>")};android.erase("raw_protocol_response");
    auto steps=android.at("steps").array();
    for(auto& step:steps){
        auto fields=step.object();fields["acceptedRecords"]=fields.at("records_hex");fields.erase("records_hex");
        step=cd::json::Value{std::move(fields)};
    }
    android["steps"]=cd::json::Value{std::move(steps)};
    cd::json::Value::Object wrapper{
        {"schema",android.at("schema")},{"selectedVin",cd::json::Value{std::string(vin)}},
        {"legacyRead",cd::json::Value{android}}};
    assert(inspect_historical_scan(cd::json::Value{wrapper}).completed);
    wrapper["legacy_read"]=wrapper.at("legacyRead");
    rejects(cd::json::serialize(cd::json::Value{wrapper}));
    wrapper.erase("legacy_read");wrapper["selectedVin"]=cd::json::Value{std::string("1FA6P8TH0L5100000")};
    rejects(cd::json::serialize(cd::json::Value{wrapper}));
    android["rawProtocolResponse"]=cd::json::Value{std::string("3>")};
    rejects(cd::json::serialize(cd::json::Value{android}));
    rejects(change(fixture(Protocol::vpw),"\"selected_response_source\":\"10\"","\"selected_response_source\":null"));
    rejects(change(fixture(Protocol::vpw),"\"completed\":true","\"completed\":true,\"physical_vehicle_verified\":true"));
    rejects(change(fixture(Protocol::vpw),"\"request_hex\":\"010C\"","\"request_hex\":\"010c\""));
    rejects(change(fixture(Protocol::vpw),"\"stop_reason\":null","\"stop_reason\":\"\""));
    rejects(mismatch,std::string(vin));
    rejects(change(mismatch,"\"stop_reason\":\"VIN_MISMATCH\"","\"stop_reason\":null"));
}
