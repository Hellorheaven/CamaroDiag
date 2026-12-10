#include "j1979_cj1.hpp"
#include "j1979_cj1_history.hpp"
#include "j1979_native_report_detail.hpp"
#include <algorithm>
#include <cassert>
#include <cstdint>
#include <initializer_list>
#include <fstream>
#include <string_view>
#include <string>
#include <tuple>
#include <vector>

namespace {
using Data=std::vector<std::uint8_t>;
void put16(Data& d,unsigned n){
    d.push_back(static_cast<std::uint8_t>(n));
    d.push_back(static_cast<std::uint8_t>(n>>8));
}
void put32(Data& d,std::uint32_t n){
    for(unsigned i=0;i<4;++i)d.push_back(static_cast<std::uint8_t>(n>>(8*i)));
}
std::uint32_t crc(const Data& d){
    std::uint32_t c=0xffffffffu;
    for(auto v:d){
        c^=v;
        for(unsigned i=0;i<8;++i)c=(c>>1)^((c&1)?0xedb88320u:0u);
    }
    return c^0xffffffffu;
}
void record(Data& capture,unsigned kind,unsigned seq,const Data& body){
    Data d{'C','J',1,static_cast<std::uint8_t>(kind)};
    put16(d,seq);put16(d,static_cast<unsigned>(body.size()));
    d.insert(d.end(),body.begin(),body.end());
    put32(d,crc(d));
    capture.insert(capture.end(),d.begin(),d.end());
}
void obs(Data& capture,unsigned seq,unsigned state,const Data& q,const Data& r){
    Data d{static_cast<std::uint8_t>(state),static_cast<std::uint8_t>(q.size())};
    put32(d,10);put16(d,static_cast<unsigned>(r.size()));
    d.insert(d.end(),q.begin(),q.end());d.insert(d.end(),r.begin(),r.end());
    record(capture,2,seq,d);
}
void terminal(Data& d,unsigned seq,unsigned end,unsigned flags,unsigned steps,unsigned passed,
              unsigned raw=0,unsigned negative=0,unsigned timeout=0){
    Data b{static_cast<std::uint8_t>(end),static_cast<std::uint8_t>(flags)};
    for(auto n:{steps,passed,raw,negative,timeout})put32(b,n);
    record(d,3,seq,b);
}
const std::string vin="1G1FC3DD0C9000001";
Data start(){
    const auto p=cd::cj1::encode_profile({0x7e0,0x7e8,10000,false});
    Data d;record(d,1,0,Data(p.begin(),p.end()));return d;
}
Data complete(unsigned flags=231,bool swap=false,bool wrong_width=false){
    auto d=start();
    Data identity{0x49,2,1};identity.insert(identity.end(),vin.begin(),vin.end());
    obs(d,1,1,{1,0},{0x41,0,0,0,0,0});
    if(swap){
        obs(d,2,1,{3},{0x43,0});obs(d,3,1,{9,2},identity);
    }else{
        obs(d,2,1,{9,2},identity);obs(d,3,1,{3},{0x43,0});
    }
    obs(d,4,1,{7},{0x47,0});
    obs(d,5,1,{10},{0x4a,0});
    obs(d,6,1,{2,2,0},{0x42,2,0,0,0});
    if(wrong_width)obs(d,7,1,{6,0},{0x46,0,0});
    else obs(d,7,1,{6,0},{0x46,0,0,0,0,0});
    obs(d,8,1,{8,0},{0x48,0,0,0,0,0});
    obs(d,9,1,{9,0},{0x49,0,0,0,0,0});
    terminal(d,10,1,flags,9,9);
    return d;
}
Data status_campaign(unsigned variant=0){
    auto d=start();
    Data identity{0x49,2,1};identity.insert(identity.end(),vin.begin(),vin.end());
    obs(d,1,1,{1,0},{0x41,0,0x20,0,0,4});
    obs(d,2,1,{9,2},identity);
    obs(d,3,1,{3},{0x43,0});obs(d,4,1,{7},{0x47,0});obs(d,5,1,{10},{0x4a,0});
    if(variant==1)obs(d,6,2,{1,3},{0x41,3,2});
    else obs(d,6,variant==3?1:2,{1,3},{0x41,3,2,8});
    obs(d,7,2,{1,0x1e},{0x41,0x1e,static_cast<uint8_t>(variant==2?2:1)});
    obs(d,8,1,{2,2,0},{0x42,2,0,0,0});
    obs(d,9,1,{6,0},{0x46,0,0,0,0,0});
    obs(d,10,1,{8,0},{0x48,0,0,0,0,0});
    obs(d,11,1,{9,0},{0x49,0,0,0,0,0});
    terminal(d,12,1,231,11,9,2);
    return d;
}
cd::json::Value historic_report(const cd::cj1::Evidence& e,bool live=false){
    using cd::json::Value;
    auto root=cd::json::parse_report(cd::cj1::report(e,vin,std::string(64,'a'))).object();
    const auto profile=root.at("profile").object();
    for(const auto& [k,v]:profile)root[k]=v;
    root.erase("profile");
    root["schema"]=Value{std::string(live?"camarodiag-functional-j1979-native-usb-v1":"camarodiag-functional-j1979-embedded-evidence-v1")};
    root["source"]=Value{std::string(live?"LIVE_USB_CU1":"OFFLINE_CAPTURE")};
    root["device_credential_authenticated"]=Value{live};
    root["frame_integrity_verified"]=Value{live};
    root["records"]=Value{cd::json::Integer{std::to_string(e.steps.size()+2)}};
    root["cancelled"]=Value{false};
    // The complete fixture has no scalar or monitor rows; older exports omit
    // optional projection families and only carry the core replayed claims.
    for(auto key:{"multi_signal_records","status_records","extended_vehicle_info"})root.erase(key);
    return Value{std::move(root)};
}
// Preserve the reference decoder's behavioral cases on the shipped
// historical-export path. The synthetic records use the CJ/1 wire
// format, not a second production decoder.
using Rows=std::vector<std::pair<Data,Data>>;
Data sample(const Data& bitmap,const Rows& current={},const Rows& freeze={},
            const Rows& monitor={},const Rows& mode09={},unsigned flags=231,
            unsigned dtc_variant=0,unsigned odo_state=1){
    auto capture=start();
    Data identity{0x49,2,1};identity.insert(identity.end(),vin.begin(),vin.end());
    unsigned seq=1,raw=0,negative=0,timeout=0,passed=0;
    const auto add=[&](const Data& q,const Data& r,unsigned state=1){
        obs(capture,seq++,state,q,r);
        if(state==1)++passed;
        if(state==2)++raw;
        if(state==3)++negative;
        if(state==4)++timeout;
    };
    add({1,0},bitmap);add({9,2},identity);
    if(dtc_variant){
        add({3},{0x43,4,0x01,0x23,0x45,0x67,0x89,0xab,0xcd,0xef});
        add({7},{0x7f,7,0x11},3);
    }else{add({3},{0x43,0});add({7},{0x47,0});}
    add({10},{0x4a,0});
    for(const auto& [q,r]:current)add(q,r,q==Data{1,0xa6}?odo_state:1);
    if(freeze.empty())add({2,2,0},{0x42,2,0,0,0});
    else for(const auto& [q,r]:freeze)add(q,r);
    if(monitor.empty())add({6,0},{0x46,0,0,0,0,0});
    else for(const auto& [q,r]:monitor)add(q,r);
    add({8,0},{0x48,0,static_cast<std::uint8_t>(freeze.empty()?0:0x80),0,0,0});
    if(mode09.empty())add({9,0},{0x49,0,0,0,0,0});
    else for(const auto& [q,r]:mode09)add(q,r);
    terminal(capture,seq,1,flags,seq-1,passed,raw,negative,timeout);
    return capture;
}
cd::json::Value exported(const Data& data){
    return cd::cj1::export_historical(data,std::string(64,'a'),vin,"Fixture","ECM","Offline","2026-12-03T08:47:08Z").report;
}
void migrated_report_cases(){
    const auto report=exported(sample({0x41,0,0x08,0x10,0,0},
        {{{1,5},{0x41,5,90}},{{1,12},{0x41,12,0x1a,0xf8}}},
        {{{2,2,0},{0x42,2,0,1,0x23}},{{2,0,0},{0x42,0,0,0,0,0,0}}},
        {{{6,0},{0x46,0,0x80,0,0,0}},
         {{6,1},{0x46,1,1,2,0x12,0x34,0,0,0xff,0xff,1,3,2,0x80,0,0,1,0xff,0xfe}}},
        {{{9,0},{0x49,0,0x14,0,0,0}},{{9,4},{0x49,4,1,'C','A','L','1',0,0,0,0,0,0,0,0,0,0,0,0}},
         {{9,6},{0x49,6,2,1,2,3,4,0xff,0xff,0xff,0xff}}},
        255,1));
    assert(report.at("capture_integrity_verified").boolean());
    assert(!report.at("physical_vehicle_verified").boolean());
    const auto& steps=report.at("steps").array();
    assert(steps[1].at("vehicle_info").at("values").array()[0].string()==vin);
    const auto& codes=steps[2].at("dtc_codes").array();
    assert(codes.size()==4&&codes[0].string()=="P0123"&&codes[1].string()=="C0567"&&
        codes[2].string()=="B09AB"&&codes[3].string()=="U0DEF");
    assert(steps[3].at("dtc_codes").null()&&steps[3].at("negative_response_code").unsigned_integer()==17);
    assert(steps[4].at("dtc_codes").array().empty());
    assert(steps[5].at("measurement").at("number").finite_number()==50);
    assert(steps[6].at("measurement").at("number").finite_number()==1726);
    assert(steps[7].at("freeze_trigger").at("dtc").string()=="P0123");
    assert(steps[8].at("supported_page").at("supported_ids").array().empty());
    assert(steps[9].at("monitor_records").null());
    const auto& monitors=steps[10].at("monitor_records").array();
    assert(monitors.size()==2&&monitors[0].at("value_encoded").unsigned_integer()==0x1234);
    assert(monitors[1].at("value_encoded").unsigned_integer()==0x8000);
    assert(monitors[1].at("maximum_encoded").unsigned_integer()==65534&&!monitors[0].find("passed"));
    assert(steps[11].at("supported_page").at("supported_ids").array()[0].unsigned_integer()==1);
    assert(steps[13].at("vehicle_info").at("values").array()[0].string()=="CAL1");
    assert(steps[14].at("vehicle_info").at("values").array()[0].string()=="01020304");
    assert(steps[14].at("vehicle_info").at("values").array()[1].string()=="FFFFFFFF");
    unsigned attempted=0;
    for(const auto& service:report.at("service_observations").array())attempted+=service.at("attempted").unsigned_integer();
    assert(attempted==steps.size());
    assert(report.at("service_observations").array()[4].at("negative").unsigned_integer()==1);
    assert(report.at("extended_vehicle_info").array().empty());
    Data long_cal(4083,'A');long_cal[0]=0x49;long_cal[1]=4;long_cal[2]=255;
    Data long_cvn(1023,0);long_cvn[0]=0x49;long_cvn[1]=6;long_cvn[2]=255;
    const auto full_capture=[&](const Data& cal){
        return sample({0x41,0,0,0,0,0},{},{},{},
            {{{9,0},{0x49,0,0x14,0,0,0}},{{9,4},cal},{{9,6},long_cvn}},231,0);
    };
    assert(cd::cj1::inspect(full_capture(long_cal)).integrity_verified);
    auto malformed_cal=long_cal;malformed_cal.pop_back();
    assert(!cd::cj1::inspect(full_capture(malformed_cal)).integrity_verified);
    malformed_cal=long_cal;std::fill(malformed_cal.end()-16,malformed_cal.end(),' ');
    assert(!cd::cj1::inspect(full_capture(malformed_cal)).integrity_verified);
    malformed_cal=long_cal;malformed_cal[4081]=0;
    assert(!cd::cj1::inspect(full_capture(malformed_cal)).integrity_verified);

    for(const auto& payload:{Data{0x41,1,0x82,0x11,0x21,0x05},Data{0x41,1,0,8,0x40,0x40}}){
        const auto ready=exported(sample({0x41,0,0x80,0,0,0},{{{1,1},payload}}));
        assert(ready.at("capture_integrity_verified").boolean());
        const auto& row=ready.at("steps").array()[5].at("readiness");
        const auto& monitors=row.at("supported_monitors");
        const bool diesel=payload[3]==8;
        assert(row.at("compression_ignition").boolean()==diesel&&row.at("mil_on").boolean()==!diesel);
        if(diesel)assert(!monitors.at("particulate-filter").boolean());
        else{
            assert(!monitors.at("misfire").boolean()&&!monitors.at("catalyst").boolean());
            assert(monitors.at("oxygen-sensor").boolean());
        }
    }
    Rows page;
    for(const std::uint8_t pid:{0x20,0x40,0x60,0x80})
        page.push_back({{1,pid},{0x41,pid,0,0,0,1}});
    page.push_back({{1,0xa0},{0x41,0xa0,4,0,0,0}});
    page.push_back({{1,0xa6},{0x41,0xa6,0,0x12,0xd6,0x87}});
    for(unsigned state:{1u,2u}){
        const auto odo=exported(sample({0x41,0,0,0,0,1},page,{}, {}, {},231,0,state));
        assert(odo.at("capture_integrity_verified").boolean());
        const auto& measurement=odo.at("steps").array()[10].at("measurement");
        if(state==1)assert(measurement.at("number").finite_number()==123456.7&&measurement.at("unit").string()=="km");
        else assert(measurement.null());
    }

    auto partial=start();
    obs(partial,1,1,{1,0},{0x41,0,0x40,0,0,0});
    Data identity{0x49,2,1};identity.insert(identity.end(),vin.begin(),vin.end());
    obs(partial,2,1,{9,2},identity);obs(partial,3,1,{3},{0x43,0});obs(partial,4,4,{7},{});
    obs(partial,5,1,{10},{0x4a,0});obs(partial,6,2,{1,2},{0x41,2,1});
    auto refused=partial;terminal(refused,7,1,3,6,4,1,0,1);
    assert(!cd::cj1::inspect(refused).integrity_verified);
    terminal(partial,7,3,3,6,4,1,0,1);
    const auto prefix=exported(partial);
    assert(prefix.at("capture_integrity_verified").boolean()&&prefix.at("summary").at("end").string()=="BUDGET");
    assert(prefix.at("steps").array()[5].at("status").string()=="RAW");
    assert(prefix.at("steps").array()[3].at("response_hex").null());

    auto valid=complete();
    // Damage a record after the initial bitmap: retain the exact prefix,
    // not the bad or truncated VIN bytes as identity evidence.
    const auto short_end=start().size()+8+8+2+6+4+8+8+2+20+4;
    valid.resize(short_end-1);
    const auto truncated=exported(valid);
    assert(!truncated.at("capture_integrity_verified").boolean());
    assert(truncated.at("steps").array().size()==1&&truncated.at("observed_vin").null());
    valid=complete();valid.resize(short_end);
    valid.back()^=1;
    const auto crc_failed=exported(valid);
    assert(!crc_failed.at("capture_integrity_verified").boolean());
    assert(crc_failed.at("steps").array().size()==1&&crc_failed.at("observed_vin").null());

    auto link_fault=start();
    obs(link_fault,1,1,{1,0},{0x41,0,0,0,0,0});
    obs(link_fault,2,1,{9,2},identity);
    obs(link_fault,3,5,{3},{});
    auto false_complete=link_fault;terminal(false_complete,4,1,1,3,2);
    assert(!cd::cj1::inspect(false_complete).integrity_verified);
    terminal(link_fault,4,4,1,3,2);
    const auto link=exported(link_fault);
    assert(link.at("capture_integrity_verified").boolean()&&link.at("summary").at("end").string()=="LINK_FAULT");
    auto initial_denied=start();obs(initial_denied,1,3,{1,0},{0x7f,1,0x11});
    terminal(initial_denied,2,2,0,1,0,0,1);
    const auto denied=exported(initial_denied);
    assert(denied.at("capture_integrity_verified").boolean()&&denied.at("summary").at("end").string()=="INITIAL_UNVERIFIED");
    assert(denied.at("observed_vin").null()&&denied.at("vin_match").string()=="UNVERIFIED");

    // The latest native classifier refuses a malformed CALID instead of
    // retaining it as a PASSED but uninterpreted Python observation.
    auto bad=start();obs(bad,1,1,{1,0},{0x41,0,0,0,0,0});
    Data invalid{0x49,4,1,'C',0,'A','L','1'};invalid.resize(19);
    obs(bad,2,1,{9,4},invalid);
    auto negative=exported(bad);
    assert(!negative.at("capture_integrity_verified").boolean());
    assert(negative.at("steps").array().size()==1&&negative.at("error").string().find("shape")!=std::string::npos);
    for(const auto& [request,response,state]:std::initializer_list<std::tuple<Data,Data,unsigned>>{
        {{1,0xa1},{0x41,0xa1,1},1},{{1,0x0c},{0x41,0x0c,0},1},{{1,5},{0x41,5,0x40},2},
        {{3},{0x43,1,0,0},1},{{1,0xa1},{0x41,0xa1},2}}){
        auto malformed=start();obs(malformed,1,1,{1,0},{0x41,0,0,0,0,0});
        obs(malformed,2,state,request,response);
        assert(cd::cj1::inspect(malformed).steps.size()==1);
    }
}
void historical_export_checks(){
    using cd::json::Value;
    const auto raw=complete();
    const std::string a(64,'a'),b(64,'b'),stamp="2026-11-28T12:00:00Z";
    for(const auto& target:{std::optional<std::string>{vin},std::optional<std::string>{}}){
        const auto exported=cd::cj1::export_historical(raw,a,target,"Camaro","ECM","USB",stamp);
        assert(exported.complete&&exported.report.at("declared_vehicle").string()=="Camaro");
        assert(exported.report.at("inspected_at_utc").string()==stamp);
        assert(!exported.report.at("hardware_provenance_verified").boolean());
        const auto checked=cd::cj1::verify_historical(raw,exported.report,a,b,target);
        assert(checked.consistent&&checked.verified);
    }
    const auto wrong=cd::cj1::export_historical(raw,a,std::string("1G1FA1RXXR0123456"),"Camaro","ECM","USB",stamp);
    assert(!wrong.complete&&wrong.report.at("vin_match").string()=="MISMATCH");
    auto truncated=raw;truncated.pop_back();
    const auto prefix=cd::cj1::export_historical(truncated,a,vin,"Camaro","ECM","USB",stamp);
    assert(!prefix.complete&&prefix.report.at("steps").array().size()==9);
    assert(prefix.report.at("summary").null()&&prefix.report.at("vin_match").string()=="UNVERIFIED");
    bool denied=false;
    try{(void)cd::cj1::export_historical(raw,a,vin,"   ","ECM","USB",stamp);}catch(const std::invalid_argument&){denied=true;}
    assert(denied);
}
void native_report_checks(){
    using cd::json::Value;
    const auto raw=complete();const auto evidence=cd::cj1::inspect(raw);
    const std::string a(64,'a'),b(64,'b');
    for(bool live:{false,true}){
        const auto saved=cd::json::parse_report(cd::cj1::report(evidence,vin,a,live,live,live));
        const auto checked=cd::cj1::verify_historical(raw,saved,a,b,vin);
        assert(checked.consistent&&checked.verified);
        assert(checked.proof.at("host_platform").string()=="LINUX");
        assert(!checked.proof.at("device_credential_independently_verified").boolean());
        const auto reject=[&](std::string key,Value value){
            auto fields=saved.object();fields[std::move(key)]=std::move(value);
            auto result=cd::cj1::verify_historical(raw,Value{fields},a,b,vin);
            assert(!result.consistent&&!result.verified);
        };
        reject("capture_sha256",Value{b});
        reject("profile",Value{});
        reject("cancelled",Value{});
        reject("client_proof_sent",Value{!live});
        reject("inventory",Value{});
        reject("dtc_modes",Value{});
        reject("physical_vehicle_verified",Value{true});
        reject("retained_bytes",Value{cd::json::Integer{"1"}});
        reject("raw_capture_digest_available",Value{false});
    }
    auto legacy=historic_report(evidence).object();
    legacy.erase("capture_sha256");
    assert(cd::cj1::verify_historical(raw,Value{legacy},a,b,vin).verified);
    legacy["capture_sha256"]=Value{b};
    assert(!cd::cj1::verify_historical(raw,Value{legacy},a,b,vin).consistent);
}
void historical_tampering_checks(){
    using cd::json::Value;
    using Object=Value::Object;
    using Array=Value::Array;
    const auto raw=complete();
    const auto evidence=cd::cj1::inspect(raw);
    const std::string capture_digest(64,'a'),report_digest(64,'b');
    const auto verify=[&](const Data& bytes,const Value& saved,std::optional<std::string> target=std::nullopt){
        return cd::cj1::verify_historical(bytes,saved,capture_digest,report_digest,target);
    };
    const auto rejected=[&](const Value& saved){
        const auto result=verify(raw,saved);
        assert(!result.consistent&&!result.verified&&!result.proof.at("differences").array().empty());
    };
    for(bool live:{false,true}){
        auto saved=historic_report(evidence,live);
        auto root=saved.object();
        if(live){
            auto& summary=std::get<Object>(root.at("summary").data);
            summary.erase("counts"); // Older native Windows exports.
        }
        const auto checked=verify(raw,Value{root},vin);
        assert(checked.verified&&checked.consistent);
        assert(checked.proof.at("capture_sha256").string()==capture_digest);
        assert(checked.proof.at("report_sha256").string()==report_digest);
        assert(!checked.proof.at("write_authorized").boolean());
        for(const auto& [key,value]:Object{
            {"request_can_id",Value{std::string("7E1")}},
            {"extended",Value{cd::json::Integer{"0"}}},
            {"evidence_authenticated",Value{true}},
            {"vin_match",Value{std::string("MISMATCH")}},
            {"extended_vehicle_info",cd::json::parse_report(R"([{"info_type":13,"values":["FORGED"]}])")}
        }){
            auto forged=root;forged[key]=value;rejected(Value{forged});
        }
        for(const auto& [key,value]:Object{
            {"status",Value{std::string("RAW")}},
            {"duration_ms",Value{cd::json::Integer{"22"}}},
            {"sequence",Value{true}},
            {"dtc_codes",cd::json::parse_report(R"(["P0123"])")}
        }){
            auto forged=root;
            auto& step=std::get<Object>(std::get<Array>(forged.at("steps").data).front().data);
            step[key]=value;rejected(Value{forged});
        }
        auto forged=root;
        auto& step=std::get<Object>(std::get<Array>(forged.at("steps").data).front().data);
        std::get<Object>(step.at("supported_page").data)["supported_ids"]=cd::json::parse_report("[5]");
        rejected(Value{forged});
        forged=root;
        auto& rows=std::get<Array>(forged.at("steps").data);
        std::swap(rows.front(),rows.back());rejected(Value{forged});
        forged=root;
        std::get<Object>(forged.at("summary").data)["pid_inventory_complete"]=Value{false};
        rejected(Value{forged});
        forged=root;
        std::get<Object>(std::get<Array>(forged.at("service_observations").data).front().data)["passed"]=
            Value{cd::json::Integer{"999"}};
        rejected(Value{forged});
        if(live){
            auto android=root;
            android["app_version"]=Value{std::string("1.0")};
            android["declared_vin"]=Value{};
            android["vin_match"]=Value{std::string("NOT_REQUESTED")};
            auto result=verify(raw,Value{android},vin);
            assert(result.verified&&result.proof.at("host_platform").string()=="ANDROID");
            assert(result.proof.at("vin_match").string()=="MATCH");
            android["records"]=Value{cd::json::Integer{"10"}};
            rejected(Value{android});
            auto refused=root;
            refused["device_credential_authenticated"]=Value{false};
            rejected(Value{refused});
            auto cancelled=root;
            cancelled["capture_integrity_verified"]=Value{false};
            cancelled["cancelled"]=Value{true};
            cancelled["error"]=Value{std::string("Cancelled")};
            cancelled["vin_match"]=Value{std::string("UNVERIFIED")};
            result=verify(raw,Value{cancelled});
            assert(result.consistent&&!result.verified&&result.proof.at("capture_integrity_verified").boolean());
        }
    }
    auto truncated=raw;truncated.resize(truncated.size()-5);
    const auto honest=cd::cj1::export_historical(truncated,capture_digest,vin,"Camaro","ECM","USB","2026-11-30T14:00:00Z");
    const auto prefix=verify(truncated,honest.report,vin);
    assert(prefix.consistent&&!prefix.verified&&!prefix.proof.at("capture_integrity_verified").boolean());
    assert(prefix.proof.at("verified_prefix_steps").unsigned_integer()==9);
    assert(!verify(truncated,historic_report(evidence),vin).consistent);
}

void live_transport_claims(){
    using cd::json::Value;
    const auto raw=complete();
    const std::string capture_digest(64,'a'),report_digest(64,'b');
    const auto boolean=[](bool b){return Value{b};};
    const auto text=[](std::string value){return Value{std::move(value)};};
    const auto number=[](std::size_t n){return Value{cd::json::Integer{std::to_string(n)}};};
    const auto check=[&](const std::vector<std::uint8_t>& bytes,const Value::Object& fields){
        return cd::cj1::verify_historical(bytes,Value{fields},capture_digest,report_digest,vin);
    };
    auto fields=cd::cj1::export_historical(raw,capture_digest,vin,"Camaro","ECM","USB","2026-12-01T07:15:00Z").report.object();
    fields["source"]=text("LIVE_USB_CU1");
    fields["device_credential_authenticated"]=boolean(true);
    fields["client_proof_sent"]=boolean(true);
    fields["capture_file_created"]=boolean(true);
    fields["raw_capture_digest_available"]=boolean(true);
    fields["transport_capture_digest_matches"]=boolean(true);
    fields["retained_bytes"]=number(raw.size());
    fields["cancelled"]=boolean(false);
    const auto positive=check(raw,fields);
    assert(positive.consistent&&positive.verified);
    assert(!positive.proof.at("device_credential_independently_verified").boolean());
    auto altered=fields;
    altered["transport_capture_digest_matches"]=boolean(false);
    assert(!check(raw,altered).consistent);
    altered=fields;altered["retained_bytes"]=number(raw.size()-1);
    assert(!check(raw,altered).consistent);
    altered=fields;altered["raw_capture_digest_available"]=boolean(false);
    assert(!check(raw,altered).consistent);
    altered=fields;altered["client_proof_sent"]=boolean(false);
    assert(!check(raw,altered).consistent);
    altered=fields;altered["capture_integrity_verified"]=boolean(false);
    altered["error"]=text("CU/1 local serial retirement failed");
    altered["vin_match"]=text("UNVERIFIED");
    const auto failed=check(raw,altered);
    assert(failed.consistent&&!failed.verified);
    assert(failed.proof.at("capture_integrity_verified").boolean());
    assert(!failed.proof.at("host_capture_integrity_claim").boolean());
    auto empty=cd::cj1::export_historical({},capture_digest,vin,"Camaro","ECM","USB","2026-12-01T07:15:00Z").report.object();
    empty["source"]=text("LIVE_USB_CU1");empty["device_credential_authenticated"]=boolean(false);
    empty["client_proof_sent"]=boolean(false);empty["capture_file_created"]=boolean(true);
    empty["raw_capture_digest_available"]=boolean(true);empty["transport_capture_digest_matches"]=boolean(true);
    empty["retained_bytes"]=number(0);empty["cancelled"]=boolean(false);
    const auto failed_empty=check({},empty);
    assert(failed_empty.consistent&&!failed_empty.verified);
    assert(!failed_empty.proof.at("capture_integrity_verified").boolean());
}

void historical_checks(){
    using cd::json::Value;
    auto raw=complete();const auto e=cd::cj1::inspect(raw);
    const std::string a(64,'a'),b(64,'b');
    for(bool live:{false,true}){
        auto saved=historic_report(e,live);
        auto checked=cd::cj1::verify_historical(raw,saved,a,b,vin);
        assert(checked.consistent&&checked.verified);
        assert(checked.proof.at("vin_match").string()=="MATCH");
        assert(!checked.proof.at("device_credential_independently_verified").boolean());
        auto fields=saved.object();
        fields["observed_vin"]=Value{std::string("1G1FA1RXXR0123456")};
        checked=cd::cj1::verify_historical(raw,Value{fields},a,b,vin);
        assert(!checked.consistent&&!checked.verified);
        fields=saved.object();fields["cancelled"]=Value{true};
        checked=cd::cj1::verify_historical(raw,Value{fields},a,b,vin);
        assert(!checked.verified);
        fields=saved.object();fields["physical_vehicle_verified"]=Value{true};
        assert(!cd::cj1::verify_historical(raw,Value{fields},a,b,vin).consistent);
        fields=saved.object();
        auto rows=fields.at("steps").array();auto row=rows[1].object();row["duration_ms"]=Value{cd::json::Integer{"999"}};
        rows[1]=Value{row};fields["steps"]=Value{rows};
        checked=cd::cj1::verify_historical(raw,Value{fields},a,b,vin);
        assert(!checked.consistent);
        bool found=false;
        for(const auto& reason:checked.proof.at("differences").array())if(reason.string()=="steps[1].duration_ms")found=true;
        assert(found);
        fields=saved.object();fields["scaled_monitor_records"]=cd::json::parse_report("[{}]");
        assert(!cd::cj1::verify_historical(raw,Value{fields},a,b,vin).consistent);
    }
    auto saved=historic_report(e);
    auto different=cd::cj1::verify_historical(raw,saved,a,b,std::string("1G1FA1RXXR0123456"));
    assert(!different.verified&&different.proof.at("vin_match").string()=="MISMATCH");
    raw.pop_back();
    assert(!cd::cj1::verify_historical(raw,saved,a,b,vin).verified);
}

}
int main(int argc,char** argv){
    // Share the existing synthetic capture with the CLI integration test
    // instead of copying a second binary fixture into the repository.
    if(argc==3&&std::string_view(argv[1])=="--write-cli-fixture"){
        const auto bytes=complete();
        std::ofstream out(argv[2],std::ios::binary|std::ios::trunc);
        out.write(reinterpret_cast<const char*>(bytes.data()),static_cast<std::streamsize>(bytes.size()));
        out.close();
        return out?0:2;
    }
    assert(argc==1);
    migrated_report_cases();historical_checks();historical_export_checks();native_report_checks();historical_tampering_checks();live_transport_claims();
    assert(cd::cj1::inspect(status_campaign()).integrity_verified);
    for(unsigned variant=1;variant<=3;++variant)
        assert(!cd::cj1::inspect(status_campaign(variant)).integrity_verified);
    assert(cd::cj1::valid_profile({0x7e0,0x7e8,10000,false}));
    assert(!cd::cj1::valid_profile({0x7df,0x7e8,10000,false}));
    assert(!cd::cj1::valid_profile({0x7e0,0x7e8,0,false}));
    auto d=complete();auto e=cd::cj1::inspect(d);
    assert(e.integrity_verified&&e.profile_verified&&e.end==1&&e.flags==231);
    assert(e.vin==vin&&e.steps.size()==9&&e.counts[1]==9);
    const auto report=cd::cj1::report(e,vin,std::string(64,'a'));
    assert(report.find("\"vin_match\":\"MATCH\"")!=std::string::npos);
    assert(report.find("\"physical_vehicle_verified\":false")!=std::string::npos);
    assert(report.find("\"permits_programming\":false")!=std::string::npos);
    assert(report.find("\"device_credential_authenticated\":false")!=std::string::npos);
    assert(!cd::cj1::inspect(complete(255)).integrity_verified);
    assert(!cd::cj1::inspect(complete(231,true)).integrity_verified);
    assert(!cd::cj1::inspect(complete(231,false,true)).integrity_verified);
    d.push_back(0);assert(!cd::cj1::inspect(d).integrity_verified);
    d=complete();d.pop_back();e=cd::cj1::inspect(d);
    assert(!e.integrity_verified&&e.steps.size()==9&&!e.error.empty());
    d=complete();d[12]^=1;assert(!cd::cj1::inspect(d).profile_verified);
    d=start();obs(d,1,1,{4},{0x44});
    assert(!cd::cj1::inspect(d).integrity_verified);
    d=start();obs(d,1,1,{8,1},{0x48,1,0});
    assert(!cd::cj1::inspect(d).integrity_verified);
    d=start();obs(d,1,4,{1,0},{});terminal(d,2,2,0,1,0,0,0,1);
    e=cd::cj1::inspect(d);assert(e.integrity_verified&&e.end==2&&e.counts[4]==1);
    d=start();obs(d,1,3,{1,0},{0x7f,1,0x78});
    assert(!cd::cj1::inspect(d).integrity_verified);
    d=start();obs(d,1,1,{1,0},{0x41,0,0,0,0,0});
    terminal(d,2,3,1,1,1);
    e=cd::cj1::inspect(d);assert(e.integrity_verified&&e.end==3&&e.flags==1);
}
