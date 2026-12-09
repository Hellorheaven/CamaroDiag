#include "j1979_legacy_monitor.hpp"
#include "j1979_legacy_scan_wire.hpp"
#include "j1979_legacy_shape.hpp"
#include "j1979_legacy_discovery_binding.hpp"
#include <algorithm>
#include <array>
#include <cassert>
#include <deque>
#include <iostream>
#include <utility>
using namespace cd::legacy;
namespace {
constexpr std::string_view vin="1G1YY22G965109876";
struct Fake:Link{
    std::deque<std::pair<std::string,std::string>> script;
    std::vector<std::string> sent;
    std::string command(std::string_view q,unsigned timeout)override{
        assert(timeout>=1&&timeout<=4000);
        sent.emplace_back(q);
        assert(!script.empty()&&script.front().first==q);
        auto r=std::move(script.front().second);script.pop_front();
        if(r=="THROW_CANCELLED")throw Cancelled();
        if(r=="THROW_TRANSPORT")throw TransportError("ELM prompt timeout");
        if(r.starts_with("THROW_LATE:"))throw LateResponse(r.substr(11));
        return r;
    }
    void add(std::string q,std::string r){script.emplace_back(std::move(q),std::move(r));}
    void config(bool headered=true,Protocol p=Protocol::vpw){
        add("ATZ","ELM327");
        for(const char* q:{"ATE0","ATL0","ATS1"})add(q,"OK");
        add(headered?"ATH1":"ATH0","OK");
        add("ATSP"+std::to_string(static_cast<unsigned>(p)),"OK");
        if(headered)add(p==Protocol::pwm?"ATSH616AF1":
            p==Protocol::kwp_slow||p==Protocol::kwp_fast?"ATSHC033F1":"ATSH686AF1","OK");
    }
};
std::string wire(Protocol protocol,Data p,unsigned source=0x10){
    Data raw;
    if(protocol==Protocol::kwp_slow||protocol==Protocol::kwp_fast)
        raw={static_cast<std::uint8_t>(0x80|p.size()),0xf1,static_cast<std::uint8_t>(source)};
    else raw={static_cast<std::uint8_t>(protocol==Protocol::pwm?0x41:0x48),0x6b,
        static_cast<std::uint8_t>(source)};
    raw.insert(raw.end(),p.begin(),p.end());raw.push_back(checksum(protocol,raw));
    return hex(raw)+"\r";
}
std::string wire(Data p,unsigned source=0x10){return wire(Protocol::vpw,std::move(p),source);}
std::string vin_rows(Protocol protocol,std::string_view value,unsigned source=0x10){
    Data v(3,0);v.insert(v.end(),value.begin(),value.end());assert(v.size()==20);
    std::string result;
    for(unsigned i=0;i<5;++i){
        Data p{0x49,2,static_cast<std::uint8_t>(i+1)};
        p.insert(p.end(),v.begin()+i*4,v.begin()+(i+1)*4);
        result+=wire(protocol,p,source);
    }
    return result;
}
std::string vin_rows(std::string_view value){return vin_rows(Protocol::vpw,value);}
void beginning(Fake& f,std::string_view initial=vin){
    f.config();
    f.add("0100",wire({0x41,0,0,0x10,0,0})+wire({0x41,0,0xff,0,0,0},0x20));
    f.add("ATDPN","2");
    f.add("0900",wire({0x49,0,1,0xc0,0,0,0}));
    f.add("0901",wire({0x49,1,5}));
    f.add("0902",vin_rows(initial));
}
void end(Fake& f,std::string_view final=vin){
    f.add("03",wire({0x43,0x01,0x33,0,0,0,0}));
    f.add("07","NO DATA");
    f.add("0A","NO DATA");
    f.add("010C",wire({0x41,0x0c,0x1f,0x40}));
    f.add("020200",wire({0x42,2,0,0,0}));
    f.add("0600","NO DATA");
    f.add("08000000000000","NO DATA");
    f.add("ATDPN","2");
    f.add("0901",wire({0x49,1,5}));
    f.add("0902",vin_rows(final));
}
Scan run(Fake& f){
    Elm elm(f,Protocol::vpw,true,[]{return true;});
    elm.configure();
    std::uint64_t tick=100;
    return scan_selected(elm,0x10,vin,180000,[&]{return tick++;},[]{return true;});
}
Scan anonymous(Fake& f,unsigned budget=180000,Protocol protocol=Protocol::vpw){
    Elm elm(f,protocol,false,[]{return true;});
    elm.configure();
    std::uint64_t tick=100;
    return scan_anonymous(elm,budget,[&]{return tick++;},[]{return true;});
}
void current_scan_deadlines(){
    for(unsigned n=1;n<=5;++n)for(bool headered:{false,true}){
        const auto protocol=static_cast<Protocol>(n);
        const auto response=headered?wire(protocol,{0x41,0,0,0,0,0}):"410000000000";
        for(unsigned delay:{4000u,4001u}){
            Fake f;f.config(headered,protocol);f.add("0100",response);
            Elm elm(f,protocol,headered,[]{return true;});elm.configure();
            const auto sent=f.sent.size();
            Clock clock=[&]()->std::uint64_t{return 100u+(f.sent.size()>sent?delay:0u);};
            const auto scan=headered?scan_selected(elm,0x10,vin,60000,clock,[]{return true;}):
                scan_anonymous(elm,60000,clock,[]{return true;});
            assert(!elm.ready()&&!scan.completed&&!scan.budget_expired);
            assert(scan.error=="TRANSPORT_ERROR"&&scan.trace.size()==1&&f.script.empty());
            assert(scan.trace.front().outcome==ScanOutcome::transport&&scan.trace.front().raw.empty());
            assert(scan.steps.front().selected.empty());
            if(headered)assert(replay_scan(protocol,0x10,vin,60000,scan.trace).error==scan.error);
        }
        // A late prompt returned as an exception is preservable by LSR/1
        // only if it actually crossed the overall campaign budget.
        for(unsigned delay:{2999u,3000u,3001u}){
            Fake f;f.config(headered,protocol);f.add("0100","THROW_LATE:"+response);
            Elm elm(f,protocol,headered,[]{return true;});elm.configure();
            const auto sent=f.sent.size();
            Clock clock=[&]()->std::uint64_t{return 100u+(f.sent.size()>sent?delay:0u);};
            const auto scan=headered?scan_selected(elm,0x10,vin,3000,clock,[]{return true;}):
                scan_anonymous(elm,3000,clock,[]{return true;});
            assert(!elm.ready()&&!scan.completed&&scan.trace.size()==1);
            const auto& row=scan.trace.front();
            assert(row.attempted&&scan.steps.front().selected.empty());
            if(delay>=3000){
                assert(scan.budget_expired&&scan.error=="BUDGET_EXHAUSTED");
                assert(row.outcome==ScanOutcome::budget&&row.raw==response);
            }else{
                assert(!scan.budget_expired&&scan.error=="TRANSPORT_ERROR");
                assert(row.outcome==ScanOutcome::transport&&row.raw.empty());
            }
            if(headered){
                const auto bytes=encode_scan_capture({protocol,0x10,3000,std::string(vin),scan.trace});
                assert(inspect_scan_capture(bytes,protocol,0x10,vin).error==scan.error);
            }
        }
        for(bool regress:{false,true}){
            Fake f;f.config(headered,protocol);f.add("0100",response);
            Elm elm(f,protocol,headered,[]{return true;});elm.configure();
            const auto sent=f.sent.size();
            Clock clock=[&]()->std::uint64_t{return regress&&f.sent.size()>sent?99u:100u;};
            Current current=[&]{return regress||f.sent.size()==sent;};
            const auto scan=headered?scan_selected(elm,0x10,vin,60000,clock,current):
                scan_anonymous(elm,60000,clock,current);
            assert(!elm.ready()&&!scan.completed&&scan.error=="CANCELLED");
            assert(scan.trace.size()==1&&scan.trace.front().attempted);
            assert(scan.trace.front().outcome==ScanOutcome::cancelled&&scan.trace.front().raw.empty());
            if(headered)assert(replay_scan(protocol,0x10,vin,60000,scan.trace).error==scan.error);
        }
    }
}
void current_readiness_admission(){
    const Data q{1,1};
    using S=ApplicationShape;
    auto verify=[&](Data row,bool valid){
        assert(pid_shape(q,row)==S::positive); // old structural archive contract
        assert(current_pid_shape(q,row)==(valid?S::positive:S::invalid));
    };
    for(unsigned value=0;value<256;++value){
        const auto v=static_cast<std::uint8_t>(value);
        verify({0x41,1,v,0,0,0},true);
        verify({0x41,1,0,v,0,0},(v&0x80)==0);
        for(std::uint8_t ignition:{std::uint8_t(0),std::uint8_t(8)}){
            const unsigned mask=ignition?0x14:0x10;
            verify({0x41,1,0,ignition,v,0},(v&mask)==0);
            verify({0x41,1,0,ignition,0,v},(v&mask)==0);
        }
    }
    assert(current_pid_shape(q,Data{0x7f,1,0x11})==S::negative);
    assert(current_pid_shape(q,Data{0x41,1,0,0,0})==S::invalid);
}
void current_frozen_width_admission(){
    using S=ApplicationShape;
    for(const auto& item:std::array<std::array<unsigned,2>,8>{{{3,2},{0x18,2},{0x26,4},{0x51,1},{0x65,2},{1,4},{0x41,4},{0x50,4}}}){
        const Data q{2,static_cast<uint8_t>(item[0]),0};
        for(unsigned n=1;n<=4;++n){
            // Allocate the complete response directly (GCC 15 bounds analysis).
            Data r(3+n,0);
            r[0]=0x42;
            r[1]=q[1];
            assert(pid_shape(q,r)==S::raw);
            assert(current_pid_shape(q,r)==(n==item[1]?S::raw:S::invalid));
        }
    }
    const Data unknown{2,0xff,0};
    assert(current_pid_shape(unknown,Data{0x42,0xff,0,1})==S::raw);
    assert(current_pid_shape(Data{2,0x51,0},Data{0x7f,2,0x11})==S::negative);
}
void selected_protocol_parity(){
    // Python legacy-source regression: only an explicitly selected response
    // address may supply VIN, DTC, PID, or any interpreted measurement.
    for(unsigned n=1;n<=5;++n)for(const bool declared:{true,false}){
        const auto protocol=static_cast<Protocol>(n);
        Fake f;f.config(true,protocol);
        f.add("0100",wire(protocol,{0x41,0,0x88,0x10,0,0})+
            wire(protocol,{0x41,0,0,0x08,0,0},0x11));
        f.add("ATDPN",std::to_string(n));
        f.add("0900",wire(protocol,{0x49,0,1,0xc0,0,0,0}));
        f.add("0901",wire(protocol,{0x49,1,5}));
        f.add("0902",vin_rows(protocol,vin)+
            wire(protocol,{0x49,2,1,0,0,0,'X'},0x11));
        f.add("03",wire(protocol,{0x43,0x01,0x23,0,0,0,0})+
            wire(protocol,{0x43,0x04,0x56,0,0,0,0},0x11));
        f.add("07",wire(protocol,{0x47,0,0,0,0,0,0}));
        f.add("0A",wire(protocol,{0x7f,0x0a,0x11}));
        f.add("0101",wire(protocol,{0x41,1,0,0,0,0}));
        f.add("0105",wire(protocol,{0x41,5,0x5a}));
        f.add("010C",wire(protocol,{0x41,0x0c,0x0f,0xa0}));
        f.add("020200",wire(protocol,{0x42,2,0,0,0}));
        f.add("0600",wire(protocol,{0x46,0,0xff,0x80,0,0,0}));
        f.add("0601",wire(protocol,{0x46,1,0x81,0,1,0,2}));
        f.add("08000000000000",wire(protocol,{0x48,0,0,0x80,0,0,0}));
        f.add("ATDPN",std::to_string(n));
        f.add("0901",wire(protocol,{0x49,1,5}));
        f.add("0902",vin_rows(protocol,vin));
        Elm elm(f,protocol,true,[]{return true;});elm.configure();
        std::uint64_t clock=100;
        const auto got=scan_selected(elm,0x10,declared?vin:std::string_view{},180000,
            [&]{return clock++;},[]{return true;});
        assert(got.completed&&got.identity_rechecked&&got.error.empty()&&f.script.empty());
        assert(got.initial_vin==vin&&got.final_vin==vin&&got.other_sources==std::set<unsigned>{0x11});
        assert(std::find(f.sent.begin(),f.sent.end(),"010D")==f.sent.end());
        assert(std::find(f.sent.begin(),f.sent.end(),"04")==f.sent.end());
        assert(std::find(f.sent.begin(),f.sent.end(),"08010000000000")==f.sent.end());
        assert(got.inventories.size()==4&&got.inventories[1].mode==1&&
               got.inventories[2].mode==6&&got.inventories[3].mode==8);
        assert(got.inventories[3].advertised==std::set<unsigned>{1});
        const auto report=cd::json::parse_report(scan_report(got));
        assert(report.at("whole_vehicle_coverage_verified").boolean()==false);
        assert(report.at("selected_response_source").string()=="10");
        assert(report.at("responder_attribution").string()=="SELECTED_RESPONSE_HEADER");
        assert(report.at("scope").string()=="FUNCTIONAL_SELECTED_RESPONSE");
        assert(report.at("expected_protocol").unsigned_integer()==n&&
               report.at("observed_protocol").unsigned_integer()==n);
        assert(report.at("stop_reason").null()&&!report.at("cancelled").boolean()&&
               report.at("duration_ms").unsigned_integer()>0);
        if(declared){
            assert(report.at("expected_vin").string()==vin&&
                   report.at("declared_vin").string()==vin&&report.at("vin_match").string()=="MATCH");
        }else{
            assert(report.at("expected_vin").null()&&report.at("declared_vin").null()&&
                   report.at("vin_match").string()=="NOT_REQUESTED");
        }
        assert(report.at("observed_vin").string()==vin);
        assert(report.at("readiness").at("mil_on").boolean()==false);
        assert(report.at("readiness").at("confirmed_dtc_count").unsigned_integer()==0);
        assert(report.at("readiness").at("supported_monitors").object().empty());
        assert(report.at("advertised_control_tests").array().size()==1&&
               report.at("advertised_control_tests").array()[0].unsigned_integer()==1);
        assert(report.at("mode08_availability").at("2").string()=="NOT_ADVERTISED");
        assert(report.at("mode08_availability").at("3").string()=="NOT_ADVERTISED");
        auto support=got;
        auto page=std::find_if(support.steps.begin(),support.steps.end(),[](const ScanStep& step){
            return step.request==Data{8,0,0,0,0,0,0};
        });
        assert(page!=support.steps.end()&&page->selected.size()==1);
        page->selected.front()[3]=0xe0;
        for(auto& frame:page->observations)if(frame.source==support.source)frame.payload[3]=0xe0;
        assert(control_availability(support).dpf=="UNVERIFIED");
        page->raw=wire(protocol,{0x48,0,0,0xe0,0,0,0});
        page->observations=frames(protocol,hex(page->request),page->raw);
        assert(control_availability(support).dpf=="ADVERTISED");
        assert(control_availability(support).inducement=="ADVERTISED");
        auto changed_vin=support;changed_vin.identity_rechecked=false;
        assert(control_availability(changed_vin).dpf=="UNVERIFIED");
        const auto unverified=cd::json::parse_report(scan_report(changed_vin));
        assert(unverified.at("mode08_availability").at("3").string()=="UNVERIFIED");
        assert(unverified.at("dpf_assessment").at("fuel_type").null()&&
            unverified.at("dpf_assessment").at("rpm").null());
        assert(unverified.at("inducement_assessment").at("states").array().empty());

        {
            auto assessed=support;
            auto set_row=[&](Data request,Data payload){
                auto row=std::find_if(assessed.steps.begin(),assessed.steps.end(),
                    [&](const ScanStep& item){return item.request==request;});
                if(row==assessed.steps.end()){
                    assessed.steps.emplace_back();row=std::prev(assessed.steps.end());
                }
                row->request=request;row->status="PASSED";
                row->raw=wire(protocol,payload);row->selected={payload};
                row->observations=frames(protocol,hex(request),row->raw);
            };
            set_row({1,0},{0x41,0,0x88,0x18,0,1});
            set_row({1,0x20},{0x41,0x20,0,0,0,1});
            set_row({1,0x40},{0x41,0x40,0,0,0x80,0});
            set_row({1,0x0d},{0x41,0x0d,0});
            set_row({1,0x51},{0x41,0x51,4});
            const auto view=cd::json::parse_report(scan_report(assessed));
            const auto& dpf=view.at("dpf_assessment");
            assert(dpf.at("support").string()=="ADVERTISED"&&
                dpf.at("fuel_type").unsigned_integer()==4&&dpf.at("speed_kmh").unsigned_integer()==0&&
                dpf.at("rpm").unsigned_integer()==1000&&dpf.at("regeneration").string()=="UNVERIFIED"&&
                !dpf.at("activation_authorized").boolean());
            assert(view.at("inducement_assessment").at("support").string()=="ADVERTISED");
            assessed.steps.erase(std::remove_if(assessed.steps.begin(),assessed.steps.end(),
                [](const ScanStep& item){return item.request==Data{1,0x20};}),assessed.steps.end());
            const auto missing=cd::json::parse_report(scan_report(assessed));
            assert(missing.at("dpf_assessment").at("fuel_type").null()&&
                missing.at("dpf_assessment").at("rpm").unsigned_integer()==1000);
        }
        auto duplicate=support;
        duplicate.steps.push_back(*page);
        assert(control_availability(duplicate).dpf=="UNVERIFIED");
        auto no_probe=support;no_probe.initial_probe.clear();
        assert(control_availability(no_probe).inducement=="UNVERIFIED");
        auto anonymous=support;anonymous.source=0;
        assert(control_availability(anonymous).dpf=="UNVERIFIED");
        page->selected.front()[3]=0x80;
        assert(control_availability(support).dpf=="UNVERIFIED");
        const auto& modes=report.at("dtc_modes").array();
        assert(modes.size()==3);
        assert(modes[0].at("mode").unsigned_integer()==3&&
               modes[0].at("codes").array().size()==1&&
               modes[0].at("codes").array().front().string()=="P0123");
        assert(modes[0].at("anonymous_records").null()&&
               modes[0].at("source").string()=="10");
        assert(modes[1].at("mode").unsigned_integer()==7&&
               modes[1].at("codes").array().empty());
        assert(modes[2].at("mode").unsigned_integer()==10&&
               modes[2].at("codes").null());
        const auto& selected_trigger=report.at("freeze_triggers").array();
        assert(selected_trigger.size()==1&&
               !selected_trigger[0].at("present").boolean()&&
               selected_trigger[0].at("dtc").null()&&
               selected_trigger[0].at("source").string()=="10");
        const auto& selected_monitors=report.at("monitor_records").array();
        assert(selected_monitors.size()==1&&
               selected_monitors[0].at("mode").unsigned_integer()==6&&
               selected_monitors[0].at("component_and_limit_encoded").unsigned_integer()==129&&
               selected_monitors[0].at("value_encoded").unsigned_integer()==1&&
               selected_monitors[0].at("limit_encoded").unsigned_integer()==2&&
               selected_monitors[0].at("source").string()=="10");
        const auto& historical_monitors=report.at("legacy_monitor_results").array();
        assert(historical_monitors.size()==1);
        const auto& hm=historical_monitors.front();
        assert(hm.at("request_hex").string()=="0601"&&hm.at("record_index").unsigned_integer()==0);
        assert(hm.at("component_id").unsigned_integer()==1&&hm.at("limit_type").string()=="MINIMUM");
        assert(hm.at("scaled").null()&&hm.at("monitor_verdict").null());
        assert(!hm.find("scale_verified")&&!hm.find("diagnostic_verdict"));
        const auto& measurements=report.at("measurements").array();
        bool has_coolant=false,has_rpm=false;
        for(const auto& m:measurements){
            assert(m.at("mode").unsigned_integer()==1&&
                   m.at("source").string()=="10"&&
                   m.at("responder_attribution").string()=="SELECTED_RESPONSE_HEADER");
            const auto pid=m.at("pid").unsigned_integer();
            if(pid==5){assert(m.at("number").unsigned_integer()==50);has_coolant=true;}
            if(pid==12){assert(m.at("number").unsigned_integer()==1000);has_rpm=true;}
        }
        assert(has_coolant&&has_rpm);
        bool found_dtc=false,found_rpm=false,found_negative=false;
        bool found_coolant=false,found_readiness=false,found_monitor=false;
        for(const auto& step:report.at("steps").array()){
            const auto request=step.at("request_hex").string();
            if(request=="03"){
                assert(step.at("dtc_codes").array().size()==1&&
                       step.at("dtc_codes").array()[0].string()=="P0123");
                assert(step.at("frames").array().size()==2&&
                       step.at("frames").array()[1].at("source").string()=="11");
                found_dtc=true;
            }else if(request=="010C"){
                assert(step.at("measurement").at("number").unsigned_integer()==1000);
                found_rpm=true;
            }else if(request=="0105"){
                assert(step.at("measurement").at("number").unsigned_integer()==50);
                found_coolant=true;
            }else if(request=="0101"){
                assert(step.at("status").string()=="PASSED"&&
                       step.at("selected_records").array().size()==1);
                found_readiness=true;
            }else if(request=="0601"){
                const auto& records=step.at("monitor_records").array();
                assert(records.size()==1&&records[0].at("component_id").unsigned_integer()==1);
                assert(records[0].at("encoded_data_hex").string()=="8100010002");
                found_monitor=true;
            }else if(request=="0A"){
                assert(step.at("status").string()=="NOT_TESTED"&&
                       step.at("detail").string()=="NRC_11");
                found_negative=true;
            }
        }
        assert(found_dtc&&found_rpm&&found_negative&&found_coolant&&
               found_readiness&&found_monitor);
    }
    // Historical Python selected-source mode also permits a responder
    // without a declared VIN or advertised Mode09 identity. Keep that
    // read-only path usable, but do not manufacture verified ECU identity.
    Fake no_identity;no_identity.config(true);
    no_identity.add("0100",wire({0x41,0,0,0,0,0}));
    no_identity.add("ATDPN","2");
    no_identity.add("0900",wire({0x49,0,1,0,0,0,0}));
    no_identity.add("03",wire({0x43,0,0,0,0,0,0}));
    no_identity.add("07",wire({0x47,0,0,0,0,0,0}));
    no_identity.add("0A","NO DATA");
    no_identity.add("020200",wire({0x42,2,0,0,0}));
    no_identity.add("0600",wire({0x46,0,0xff,0,0,0,0}));
    no_identity.add("08000000000000",wire({0x48,0,0,0,0,0,0}));
    no_identity.add("ATDPN","2");
    Elm unidentified(no_identity,Protocol::vpw,true,[]{return true;});
    unidentified.configure();
    std::uint64_t no_identity_clock=100;
    const auto unverified_scan=scan_selected(unidentified,0x10,{},180000,
        [&]{return no_identity_clock++;},[]{return true;});
    assert(unverified_scan.completed&&!unverified_scan.identity_rechecked&&
           unverified_scan.initial_vin.empty()&&unverified_scan.final_vin.empty()&&
           no_identity.script.empty());
    const auto unverifiable_report=cd::json::parse_report(scan_report(unverified_scan));
    assert(unverifiable_report.at("vin_match").string()=="NOT_REQUESTED"&&
           unverifiable_report.at("declared_vin").null()&&unverifiable_report.at("observed_vin").null());
    assert(unverifiable_report.at("readiness").null()&&
           unverifiable_report.at("measurements").array().empty()&&
           unverifiable_report.at("physical_vehicle_verified").boolean()==false);
    assert(std::find(no_identity.sent.begin(),no_identity.sent.end(),"0901")==no_identity.sent.end()&&
           std::find(no_identity.sent.begin(),no_identity.sent.end(),"0902")==no_identity.sent.end()&&
           std::find(no_identity.sent.begin(),no_identity.sent.end(),"04")==no_identity.sent.end());
    // Python selected-source boundary: duplicates or a bad checksum in
    // PID00 must stop before any protocol probe or measurement acquisition.
    for(unsigned n=1;n<=5;++n){
        const auto protocol=static_cast<Protocol>(n);
        Fake ambiguous;ambiguous.config(true,protocol);
        ambiguous.add("0100",wire(protocol,{0x41,0,0x80,0,0,0})+
            wire(protocol,{0x41,0,0x40,0,0,0})+
            wire(protocol,{0x41,0,0x80,0,0,0},0x11));
        Elm elm(ambiguous,protocol,true,[]{return true;});elm.configure();
        std::uint64_t tick=100;
        const auto refused=scan_selected(elm,0x10,vin,180000,[&]{return tick++;},[]{return true;});
        assert(!refused.completed&&refused.error=="NO_SELECTED_PID00"&&
               refused.steps.front().status=="FAILED"&&ambiguous.script.empty());
        assert(refused.trace.size()==1&&refused.trace.front().command=="0100");

        Fake bad_crc;bad_crc.config(true,protocol);
        auto corrupted=wire(protocol,{0x41,0,0x80,0,0,0});
        auto& digit=corrupted.at(corrupted.size()-3);
        digit=digit=='0'?'1':'0';
        bad_crc.add("0100",corrupted);
        Elm damaged(bad_crc,protocol,true,[]{return true;});damaged.configure();
        std::uint64_t later=100;
        const auto failed=scan_selected(damaged,0x10,vin,180000,[&]{return later++;},[]{return true;});
        assert(!failed.completed&&failed.error=="NO_SELECTED_PID00"&&
               failed.steps.front().status=="FAILED"&&bad_crc.script.empty());
        assert(failed.trace.size()==1&&failed.trace.front().command=="0100");
    }
    // Removing selected VIN fragments cannot be remedied with other ECUs'
    // responses, even if those responses carry a syntactically valid VIN.
    Fake missing;missing.config();
    missing.add("0100",wire({0x41,0,0,0x10,0,0}));
    missing.add("ATDPN","2");
    missing.add("0900",wire({0x49,0,1,0xc0,0,0,0}));
    missing.add("0901",wire({0x49,1,5}));
    auto truncated=vin_rows(Protocol::vpw,vin);
    const auto last=truncated.find_last_of('\r');
    assert(last!=std::string::npos);
    truncated.erase(last);
    truncated.erase(truncated.find_last_of('\r')+1);
    missing.add("0902",truncated+vin_rows(Protocol::vpw,vin,0x11));
    Elm restricted(missing,Protocol::vpw,true,[]{return true;});restricted.configure();
    std::uint64_t clock=100;
    const auto rejected=scan_selected(restricted,0x10,vin,180000,[&]{return clock++;},[]{return true;});
    assert(!rejected.completed&&!rejected.identity_rechecked&&missing.script.empty());
    assert(rejected.error=="VIN_UNVERIFIED_OR_MISMATCH"&&rejected.steps.back().status=="FAILED");
    // Keep the exact internal replay error, but the exported historical
    // stop_reason must distinguish no selected VIN from a different VIN.
    const auto unverifiable=cd::json::parse_report(scan_report(rejected));
    assert(unverifiable.at("stop_reason").string()=="VIN_UNVERIFIED");
    assert(unverifiable.at("error").string()=="VIN_UNVERIFIED_OR_MISMATCH");
    assert(unverifiable.at("vin_match").string()=="UNVERIFIED"&&
           unverifiable.at("observed_vin").null()&&
           unverifiable.at("measurements").array().empty());
    assert(unverifiable.at("dtc_modes").array()[0].at("codes").null());
    assert(std::find(missing.sent.begin(),missing.sent.end(),"03")==missing.sent.end());
}
void legacy_boundary_parity(){
    // Port the remaining Python test_j1979_legacy.py lexical scope and
    // ELM prompt parsing vectors into the existing read-only C++ parser.
    for(const Data& request:std::vector<Data>{{4},{8,1,0,0,0,0,0},{8,0},
            {5,0,3},{2,2,1},{0x22,0xf1,0x90}})
        assert(!read_allowed(request));
    for(const Data& request:std::vector<Data>{{1,0},{5,0,1},{6,0},{8,0,0,0,0,0,0}})
        assert(read_allowed(request));
    const Data padded{0x43,0,0,0,0,0,0};
    assert(anonymous_records("03","03\r43 00 00 00 00 00 00\r>")==
           std::vector<Data>{padded});
    assert(anonymous_records("03","SEARCHING...\r43000000000000\r>")==
           std::vector<Data>{padded});
    // A parser-level empty response is mapped to a NOT_TESTED scan step,
    // not a fabricated positive DTC or a CAN-headered ECU record.
    assert(anonymous_records("03","NO DATA").empty());
    for(const std::string_view raw:{"43000000000000\rCAN ERROR","7E8 43 00",
                               "4300000000000","4300000000000000"}){
        bool invalid=false;
        try{(void)anonymous_records("03",raw);}
        catch(const std::invalid_argument&){invalid=true;}
        assert(invalid);
    }
    // Port of Python test_j1979_legacy_boundaries: a cancellation stops
    // before another request, preserving the prior positive PID00 observation.
    Fake interrupted;interrupted.config(false);
    interrupted.add("0100","410000000000");
    interrupted.add("ATDPN","2");
    interrupted.add("03","THROW_CANCELLED");
    const auto cancelled=anonymous(interrupted);
    assert(!cancelled.completed&&cancelled.error=="CANCELLED"&&interrupted.script.empty());
    assert(cancelled.trace.size()==3&&cancelled.trace.back().outcome==ScanOutcome::cancelled);
    assert(cancelled.steps.size()==2&&cancelled.steps[0].status=="PASSED"&&
           cancelled.steps[1].status=="NOT_TESTED"&&cancelled.steps[1].detail=="CANCELLED");

    // Python legacy transport failure: archive the completed prefix,
    // stop immediately at a dropped ELM prompt and never synthesize data.
    Fake dropped;dropped.config(false);
    dropped.add("0100","410000000000");
    dropped.add("ATDPN","2");
    dropped.add("03","THROW_TRANSPORT");
    const auto interrupted_by_link=anonymous(dropped);
    assert(!interrupted_by_link.completed&&interrupted_by_link.error=="TRANSPORT_ERROR");
    assert(dropped.script.empty()&&dropped.sent.back()=="03");


    // Correlated but anonymous multiple coolant records must stay distinct.
    // Malformed RPM width must never be treated as an engineering value.
    Fake sensors;sensors.config(false);
    for(const auto& [cmd,raw]:std::vector<std::pair<std::string,std::string>>{
        {"0100","410008180000"},{"ATDPN","2"},{"03","NO DATA"},
        {"07","NO DATA"},{"0A","NO DATA"},{"0105","41055A\r410550"},
        {"010C","410C12"},{"010D","410D00"},{"020200","NO DATA"},
        {"0600","NO DATA"},{"08000000000000","NO DATA"},{"0900","NO DATA"}})
        sensors.add(cmd,raw);
    const auto observed=anonymous(sensors);
    assert(observed.completed&&sensors.script.empty());
    const auto report=cd::json::parse_report(scan_report(observed));
    assert(report.at("selected_response_source").null()&&report.at("observed_initial_vin").null());
    bool found_coolant=false,found_bad_rpm=false;
    for(const auto& step:report.at("steps").array()){
        const auto cmd=step.at("request_hex").string();
        if(cmd=="0105"){
            const auto& records=step.at("anonymous_records").array();
            assert(records.size()==2&&step.at("status").string()=="PASSED");
            assert(records[0].at("source").null()&&records[1].at("source").null());
            assert(records[0].at("measurement").at("number").unsigned_integer()==50);
            assert(records[1].at("measurement").at("number").unsigned_integer()==40);
            found_coolant=true;
        }else if(cmd=="010C"){
            assert(step.at("status").string()!="PASSED"&&
                   step.at("anonymous_records").array().empty());
            found_bad_rpm=true;
        }
    }
    assert(found_coolant&&found_bad_rpm);

    // Python anonymous VIN boundary: four fragments must never be mistaken
    // for the five required fragments even when an unrelated ECU answers.
    Fake incomplete;incomplete.config(false);
    for(const auto& [cmd,raw]:std::vector<std::pair<std::string,std::string>>{
        {"0100","410000000000"},{"ATDPN","2"},{"03","NO DATA"},
        {"07","NO DATA"},{"0A","NO DATA"},{"020200","NO DATA"},
        {"0600","NO DATA"},{"08000000000000","NO DATA"},
        {"0900","490001C0000000"},{"0901","490105"}})
        incomplete.add(cmd,raw);
    Data vin_bytes(3,0);
    vin_bytes.insert(vin_bytes.end(),vin.begin(),vin.end());
    std::string partial;
    for(unsigned index=0;index<4;++index){
        Data frame{0x49,2,static_cast<std::uint8_t>(index+1)};
        frame.insert(frame.end(),vin_bytes.begin()+4*index,vin_bytes.begin()+4*(index+1));
        partial+=hex(frame)+"\r";
    }
    incomplete.add("0902",partial);
    const auto identity=anonymous(incomplete);
    assert(identity.completed&&identity.anonymous_vin_candidate.empty()&&
           !identity.identity_rechecked&&incomplete.script.empty());
    assert(identity.steps.back().request==Data({9,2})&&
           identity.steps.back().status=="NOT_TESTED"&&
           identity.steps.back().detail=="INCOMPLETE_OR_AMBIGUOUS_SEQUENCE");
    assert(cd::json::parse_report(scan_report(identity)).at("anonymous_vin_candidate").null());
}
void anonymous_control_continuation(){
    for(unsigned n=1;n<=5;++n)for(unsigned kind=0;kind<4;++kind){
        const auto protocol=static_cast<Protocol>(n);
        Fake f;f.config(false,protocol);
        f.add("0100","410000000000");
        f.add("ATDPN",std::to_string(n));
        f.add("03","NO DATA");f.add("07","NO DATA");f.add("0A","NO DATA");
        f.add("020200","NO DATA");f.add("0600","NO DATA");
        f.add("08000000000000",kind==0?"48000080000001\r48000040000000":
            kind==3?"48000080000000\r48000040000000":"48000080000001");
        if(kind==1||kind==2)f.add("08200000000000",
            kind==1?"48200080000000\r48200040000000":"48200080000000");
        f.add("0900","NO DATA");
        const auto got=anonymous(f,180000,protocol);
        assert(got.completed&&f.script.empty());
        const auto i=std::find_if(got.inventories.begin(),got.inventories.end(),
            [](const Inventory& x){return x.mode==8;});
        assert(i!=got.inventories.end());
        assert(i->complete==(kind==2||kind==3));
        const auto expected=kind==0||kind==3?std::set<unsigned>{1,2}:
            kind==1?std::set<unsigned>{1}:std::set<unsigned>{1,33};
        assert(i->advertised==expected);
        if(kind==1){
            const auto page=std::find_if(got.steps.begin(),got.steps.end(),[](const ScanStep& step){
                return step.request==Data{8,0x20,0,0,0,0,0};
            });
            assert(page!=got.steps.end()&&page->status=="FAILED"&&page->selected.empty());
        }
    }
}
void anonymous_campaign(bool report_only=false,Protocol protocol=Protocol::vpw,bool control_available=false){
    Fake f;f.config(false,protocol);
    f.add("0100","41 00 00 10 00 00\r41 00 00 00 20 00\r");
    f.add("ATDPN",std::to_string(static_cast<unsigned>(protocol)));
    f.add("03","43013300000000\r43000000000000\r");
    f.add("07","47000000000000");
    f.add("0A","NO DATA");
    f.add("010C","410C1F40\r410C0FA0");
    f.add("0113","411301\r411302");
    f.add("020200","4202000000\r4202000133");
    f.add("020000","42000000000000");
    f.add("050001","45000108000000");
    f.add("050501","450501320064\r450501330064");
    f.add("050002","NO DATA");
    f.add("0600","4600FF80000000");
    f.add("0601","46018100010002");
    f.add("08000000000000",control_available?"48000080000000":"NO DATA");
    f.add("0900","490001C0000000");
    f.add("0901","490105");
    Data value(3,0);value.insert(value.end(),vin.begin(),vin.end());
    std::string vin_records;
    for(unsigned i=0;i<5;++i){
        Data row{0x49,2,static_cast<std::uint8_t>(i+1)};
        row.insert(row.end(),value.begin()+4*i,value.begin()+4*(i+1));vin_records+=hex(row)+"\r";
    }
    f.add("0902",vin_records);
    const auto got=anonymous(f,180000,protocol);
    if(report_only){std::cout<<scan_report(got);return;}
    assert(f.script.empty()&&got.completed&&got.source==0&&got.other_sources.empty());
    assert(got.anonymous_vin_candidate==vin&&!got.identity_rechecked&&got.initial_vin.empty()&&got.final_vin.empty());
    assert(got.inventories.front().advertised==std::set<unsigned>({0x0c,0x13}));
    assert(got.inventories.back().mode==9);
    assert(scan_report(got).find("camarodiag-j1979-legacy-anonymous-linux-v1")!=std::string::npos);
    const auto json=cd::json::parse_report(scan_report(got));
    assert(json.at("selected_response_source").null()&&json.at("observed_initial_vin").null());
    assert(json.at("scope").string()=="FUNCTIONAL_ANONYMOUS");
    assert(json.at("responder_attribution").string()=="ANONYMOUS"&&
           json.at("vin_match").string()=="NOT_REQUESTED"&&json.at("observed_vin").null());
    assert(json.at("expected_protocol").unsigned_integer()==static_cast<unsigned>(protocol)&&
           json.at("stop_reason").null()&&!json.at("cancelled").boolean());
    const auto& controls=json.at("advertised_control_tests").array();
    if(control_available){
        assert(controls.size()==1&&controls[0].unsigned_integer()==1);
    }else assert(controls.empty());
    assert(json.at("readiness").null());
    const auto& dtc_modes=json.at("dtc_modes").array();
    assert(dtc_modes.size()==3&&dtc_modes[0].at("codes").null());
    assert(dtc_modes[0].at("anonymous_records").array().size()==2);
    assert(dtc_modes[0].at("anonymous_records").array()[0].array().size()==1&&
           dtc_modes[0].at("anonymous_records").array()[0].array()[0].string()=="P0133");
    assert(dtc_modes[0].at("anonymous_records").array()[1].array().empty());
    assert(dtc_modes[1].at("anonymous_records").array().size()==1&&
           dtc_modes[1].at("anonymous_records").array()[0].array().empty());
    assert(dtc_modes[2].at("anonymous_records").null());
    const auto& anonymous_triggers=json.at("freeze_triggers").array();
    assert(anonymous_triggers.size()==2&&
           !anonymous_triggers[0].at("present").boolean()&&
           anonymous_triggers[1].at("present").boolean()&&
           anonymous_triggers[1].at("dtc").string()=="P0133"&&
           anonymous_triggers[1].at("source").null());
    const auto& anonymous_monitors=json.at("monitor_records").array();
    assert(anonymous_monitors.size()==3);
    assert(anonymous_monitors[0].at("mode").unsigned_integer()==5&&
           anonymous_monitors[0].at("encoded_data_hex").string()=="320064"&&
           anonymous_monitors[0].at("source").null());
    assert(anonymous_monitors[1].at("encoded_data_hex").string()=="330064"&&
           anonymous_monitors[1].at("response_index").unsigned_integer()==1);
    assert(anonymous_monitors[2].at("mode").unsigned_integer()==6&&
           anonymous_monitors[2].at("component_and_limit_encoded").unsigned_integer()==129&&
           anonymous_monitors[2].at("source").null());
    assert(json.at("legacy_monitor_results").array().empty());
    const auto& anonymous_measurements=json.at("measurements").array();
    assert(anonymous_measurements.size()==2);
    assert(anonymous_measurements[0].at("number").unsigned_integer()==2000&&
           anonymous_measurements[1].at("number").unsigned_integer()==1000);
    for(unsigned index=0;index<2;++index){
        assert(anonymous_measurements[index].at("source").null()&&
               anonymous_measurements[index].at("response_index").unsigned_integer()==index&&
               anonymous_measurements[index].at("pid").unsigned_integer()==12);
    }

    assert(json.at("observed_protocol").unsigned_integer()==static_cast<unsigned>(protocol)&&
           !json.at("physical_vehicle_verified").boolean());
    assert(std::find(f.sent.begin(),f.sent.end(),"04")==f.sent.end());
    assert(std::find(f.sent.begin(),f.sent.end(),"08010000000000")==f.sent.end());
    const auto& steps=json.at("steps").array();
    const auto& dtc=steps[1].at("anonymous_records").array();
    assert(dtc.size()==2&&dtc[0].at("dtc_codes").array().front().string()=="P0133");
    assert(dtc[1].at("dtc_codes").array().empty());
    assert(steps[2].at("anonymous_records").array().size()==1&&
           steps[2].at("anonymous_records").array()[0].at("dtc_codes").array().empty());
    assert(steps[3].at("status").string()=="NOT_TESTED"&&
           steps[3].at("anonymous_records").array().empty());
    const auto& rpm=steps[4].at("anonymous_records").array();
    assert(rpm.size()==2&&rpm[0].at("source").null()&&rpm[1].at("response_index").unsigned_integer()==1);
    assert(rpm[0].at("measurement").at("number").unsigned_integer()==2000);
    assert(rpm[1].at("measurement").at("number").unsigned_integer()==1000);
    const auto& freeze=steps[6].at("anonymous_records").array();
    assert(!freeze[0].at("freeze_trigger").at("present").boolean());
    assert(freeze[1].at("freeze_trigger").at("dtc").string()=="P0133");
    const auto by_request=[&](std::string_view request)->const cd::json::Value&{
        for(const auto& step:steps)if(step.at("request_hex").string()==request)return step.at("anonymous_records");
        throw std::logic_error("Missing anonymous test request");
    };
    const auto& m5=by_request("050501").array();
    assert(m5.size()==2);
    for(unsigned i=0;i<2;++i){
        const auto& record=m5[i].at("monitor_record");
        assert(record.at("value_encoded").unsigned_integer()==50+i);
        assert(record.at("scaled").null()&&record.at("monitor_verdict").null()&&m5[i].at("source").null());
    }
    const auto& m6=by_request("0601").array().front().at("monitor_record");
    assert(m6.at("component_and_limit_encoded").unsigned_integer()==0x81);
    assert(m6.at("limit_encoded").unsigned_integer()==2&&m6.at("limit_type").string()=="MINIMUM");
    assert(m6.at("scaled").null()&&m6.at("diagnostic_verdict").null());
    assert(by_request("0600").array().front().at("monitor_record").null());
    Fake mixed;mixed.config(false);mixed.add("0100","410000000000\r4101FF");
    const auto denied=anonymous(mixed);
    assert(!denied.completed&&denied.error=="NO_POSITIVE_PID00"&&mixed.script.empty());
    assert(denied.steps.front().status=="FAILED"&&denied.steps.front().selected.empty());
    Fake mismatch;mismatch.config(false);mismatch.add("0100","410000000000");mismatch.add("ATDPN","A2");
    const auto wrong=anonymous(mismatch);
    assert(!wrong.completed&&wrong.error=="PROTOCOL_MISMATCH"&&wrong.steps.size()==1);
    Fake late;late.config(false);late.add("0100","410000000000");
    const auto exhausted=anonymous(late,2);
    assert(!exhausted.completed&&exhausted.budget_expired&&exhausted.error=="BUDGET_EXHAUSTED"&&late.script.empty());
    assert(exhausted.trace.size()==1&&exhausted.trace[0].outcome==ScanOutcome::budget&&
           exhausted.trace[0].attempted&&exhausted.trace[0].raw=="410000000000");
    assert(exhausted.steps.size()==1&&exhausted.steps[0].status=="NOT_TESTED"&&
           exhausted.steps[0].detail=="LATE_RESPONSE"&&exhausted.steps[0].raw=="410000000000");
    const auto late_report=cd::json::parse_report(scan_report(exhausted));
    assert(late_report.at("exchange_trace").array()[0].at("raw_response").string()=="410000000000");
    assert(late_report.at("steps").array()[0].at("anonymous_records").array().empty());
}
}
int main(int argc,char** argv){
    anonymous_control_continuation();
    if(argc==2&&std::string_view(argv[1])=="--anonymous-fixture"){anonymous_campaign(true);return 0;}
    assert(argc==1);
    // Exercise the same anonymous Mode 01/02/03/05/06/07/09 recipe on all
    // five legacy physical transports; headerless bytes cannot imply ECU identity.
    for(unsigned id=1;id<=5;++id){
        anonymous_campaign(false,static_cast<Protocol>(id));
        // SAE J1979 Mode08 only inventories command capability; even a
        // positive page response never permits an actuator command.
        anonymous_campaign(false,static_cast<Protocol>(id),true);
    }
    legacy_boundary_parity();
    current_scan_deadlines();
    current_readiness_admission();
    current_frozen_width_admission();
    selected_protocol_parity();
    Fake ok;beginning(ok);end(ok);
    const auto s=run(ok);
    assert(s.completed&&s.identity_rechecked&&s.initial_vin==vin&&s.final_vin==vin);
    assert(s.other_sources==std::set<unsigned>{0x20}&&ok.script.empty());
    const auto report=scan_report(s);
    assert(report.find("\"physical_vehicle_verified\":false")!=std::string::npos);
    assert(report.find("P0133")!=std::string::npos);
    assert(report.find("\"identity_rechecked\":true")!=std::string::npos);
    assert(report.find("\"number\":2000")!=std::string::npos);
    assert(report.find("\"operating_context\":{\"identity_rechecked\":true")!=std::string::npos);
    assert(report.find("\"scaling_context\":")!=std::string::npos);
    // Native projection of the historical Python legacy-monitor fixtures.
    // Independent identical-source replies retain ordering, raw bytes and
    // distinct encoded values. One malformed row poisons the entire step.
    Scan monitor_scan=s;
    ScanStep monitor_step{};
    monitor_step.request={5,5,1};
    monitor_step.status="PASSED";
    monitor_step.selected={{0x45,5,1,50,0,100},{0x45,5,1,51,0,100}};
    monitor_scan.steps={monitor_step};
    const auto monitor_report=cd::json::parse_report(scan_report(monitor_scan));
    const auto& monitors=monitor_report.at("steps").array().front().at("monitor_records").array();
    assert(monitors.size()==2);
    assert(monitors[0].at("value_encoded").unsigned_integer()==50);
    assert(monitors[1].at("value_encoded").unsigned_integer()==51);
    assert(monitors[0].at("scaled").at("numeric_relation").string()=="WITHIN");
    assert(monitors[0].at("monitor_verdict").null());
    assert(monitors[0].at("encoded_data_hex").string()=="320064");
    // Exercise every identifier in the six standard manufacturer ranges.
    struct Range{unsigned first,last;const char* unit;double factor;};
    for(const auto& range:std::initializer_list<Range>{{0x21,0x2f,"s",.004},{0x30,0x3f,"s",.04},{0x41,0x4f,"V",.005},{0x50,0x5f,"V",.05},{0x61,0x6f,"Hz",.1},{0x70,0x7f,"counts",1.0}}){
        for(unsigned tid=range.first;tid<=range.last;++tid){
            const Data q{5,static_cast<std::uint8_t>(tid),1};
            const Data r{0x45,static_cast<std::uint8_t>(tid),1,255,0,255};
            const auto row=decode_monitor(q,r);
            assert(row&&row->scaled&&row->scaled->name=="manufacturer-test");
            assert(row->scaled->unit==range.unit&&row->scaled->factor==range.factor);
            assert(row->scaled->relation=="WITHIN"&&row->value==255);
        }
    }
    monitor_scan.steps[0].selected.push_back({0x45,5,1});
    const auto malformed_monitor=cd::json::parse_report(scan_report(monitor_scan));
    assert(malformed_monitor.at("steps").array().front().at("monitor_records").null());
    monitor_scan.steps[0].selected.pop_back();
    monitor_scan.steps[0].status="FAILED";
    assert(cd::json::parse_report(scan_report(monitor_scan)).at("steps").array().front()
        .at("monitor_records").null());
    monitor_scan.steps[0].status="PASSED";
    monitor_scan.identity_rechecked=false;
    assert(cd::json::parse_report(scan_report(monitor_scan)).at("steps").array().front()
        .at("monitor_records").null());
    // Mode 06 legacy encodings are raw limits, not CAN UASID scalings.
    monitor_scan.identity_rechecked=true;
    monitor_scan.steps[0].request={6,1};
    monitor_scan.steps[0].selected={{0x46,1,0x81,0,1,0,2}};
    const auto mode06=cd::json::parse_report(scan_report(monitor_scan)).at("steps")
        .array().front().at("monitor_records").array().front();
    assert(mode06.at("component_id").unsigned_integer()==1);
    assert(mode06.at("limit_type").string()=="MINIMUM");
    assert(mode06.at("encoded_relation").string()=="BELOW");
    assert(mode06.at("scaled").null()&&mode06.at("monitor_verdict").null());

    assert(report.find("\"trim_layout\":")!=std::string::npos);
    const auto capture=encode_scan_capture({s.protocol,s.source,s.budget_ms,s.expected_vin,s.trace});
    const auto parsed=decode_scan_capture(capture);
    assert(parsed.trace==s.trace&&parsed.vin==vin);
    assert(scan_report(inspect_scan_capture(capture,Protocol::vpw,0x10,vin))==report);
    auto rejects=[](auto f){bool failed=false;try{f();}catch(const std::exception&){failed=true;}assert(failed);};
    for(std::size_t count=0;count<=s.trace.size();++count){
        const auto progress=replay_scan_prefix(s.protocol,s.source,vin,s.budget_ms,std::span<const ScanExchange>(s.trace).first(count));
        assert(progress.consumed==count&&progress.recipe_ended==(count==s.trace.size()));
        if(count<s.trace.size())assert(progress.next_command&&*progress.next_command==s.trace[count].command);
        else assert(!progress.next_command);
    }
    auto wrong_order=s.trace;wrong_order.front().command="0900";
    rejects([&]{(void)replay_scan_prefix(s.protocol,s.source,vin,s.budget_ms,wrong_order);});
    // Bind a separately validated Android discovery to the native capture.
    const auto discovery_wire=wire({0x41,0,0,0x10,0,0});
    const auto raw_frame=discovery_wire.substr(0,discovery_wire.size()-1);
    const auto discovery=std::string("{\"legacySourceDiscovery\":{\"selected_protocol\":2,\"observed_protocol\":2,\"raw_protocol_response\":\"2\",\"raw_response\":\"")
        +raw_frame+"\",\"error\":null,\"sources\":[{\"source\":\"10\",\"status\":\"PASSED\",\"supported_pid_bitmap\":\"00100000\",\"raw_frames\":[\""
        +raw_frame+"\"]}],\"verified_sources\":[\"10\"]}}";
    const auto historical=history::inspect(cd::json::parse(discovery));
    const auto binding=history::bind_capture(historical,capture,Protocol::vpw,0x10,vin);
    assert(binding.scan_completed&&binding.identity_rechecked&&binding.observed_vin==vin);
    assert(binding.scan_bitmap&&*binding.scan_bitmap==binding.discovery_bitmap);
    const auto binding_json=cd::json::parse(history::binding_report(binding,"discovery","capture"));
    assert(binding_json.at("bitmap_unchanged").boolean()&&!binding_json.at("current_authorization_verified").boolean());
    auto older=historical;
    older.responders[0].bitmap=std::array<std::uint8_t,4>{0,0,0,0};
    const auto changed_binding=history::bind_capture(older,capture,Protocol::vpw,0x10,vin);
    assert(!cd::json::parse(history::binding_report(changed_binding,"d","c")).at("bitmap_unchanged").boolean());
    rejects([&]{history::bind_capture(historical,capture,Protocol::vpw,0x20,vin);});
    rejects([&]{history::bind_capture(historical,capture,Protocol::iso9141,0x10,vin);});
    rejects([&]{history::bind_capture(historical,capture,Protocol::vpw,0x10,"1G1YY22G965109877");});
    older.completed=false;
    rejects([&]{history::bind_capture(older,capture,Protocol::vpw,0x10,vin);});
    auto tampered=capture;tampered.back()^=1;
    rejects([&]{decode_scan_capture(tampered);});
    tampered=capture;tampered.pop_back();
    rejects([&]{decode_scan_capture(tampered);});
    rejects([&]{inspect_scan_capture(capture,Protocol::vpw,0x20,vin);});
    // A selected ECU's response delivered at the budget boundary is retained
    // in the native LSR/1 archive, but never counted as a valid PID00.
    Fake late_selected;late_selected.config();
    late_selected.add("0100",wire({0x41,0,0,0x10,0,0}));
    Elm late_elm(late_selected,Protocol::vpw,true,[]{return true;});
    late_elm.configure();
    std::uint64_t late_tick=100;
    const auto ended=scan_selected(late_elm,0x10,vin,2,[&]{return late_tick++;},[]{return true;});
    assert(!ended.completed&&ended.budget_expired&&ended.error=="BUDGET_EXHAUSTED");
    assert(ended.trace.size()==1&&ended.trace.front().outcome==ScanOutcome::budget&&
           !ended.trace.front().raw.empty()&&ended.steps.front().selected.empty());
    const auto late_capture=encode_scan_capture({ended.protocol,ended.source,ended.budget_ms,
        ended.expected_vin,ended.trace});
    const auto late_decoded=decode_scan_capture(late_capture);
    assert(late_decoded.trace==ended.trace);
    const auto late_replay=inspect_scan_capture(late_capture,Protocol::vpw,0x10,vin);
    assert(scan_report(late_replay)==scan_report(ended));
    assert(ended.steps.size()==1&&ended.steps[0].status=="NOT_TESTED"&&
           ended.steps[0].detail=="LATE_RESPONSE"&&
           ended.steps[0].raw==ended.trace.front().raw);
    auto forbidden_late=ended.trace;
    forbidden_late.front().ended_ms=1; // Raw would then claim to have arrived before expiry.
    rejects([&]{(void)encode_scan_capture({ended.protocol,ended.source,ended.budget_ms,ended.expected_vin,forbidden_late});});
    forbidden_late=ended.trace;forbidden_late.front().attempted=false;
    rejects([&]{(void)encode_scan_capture({ended.protocol,ended.source,ended.budget_ms,ended.expected_vin,forbidden_late});});
    forbidden_late=ended.trace;forbidden_late.front().outcome=ScanOutcome::transport;
    rejects([&]{(void)encode_scan_capture({ended.protocol,ended.source,ended.budget_ms,ended.expected_vin,forbidden_late});});
    forbidden_late=ended.trace;forbidden_late.front().outcome=ScanOutcome::received;
    rejects([&]{(void)encode_scan_capture({ended.protocol,ended.source,ended.budget_ms,ended.expected_vin,forbidden_late});});
    auto trace=s.trace;trace.erase(trace.begin()+1);
    rejects([&]{replay_scan(s.protocol,s.source,vin,s.budget_ms,trace);});
    trace=s.trace;trace.push_back(trace.back());
    rejects([&]{replay_scan(s.protocol,s.source,vin,s.budget_ms,trace);});
    trace=s.trace;trace.resize(1);trace[0].outcome=ScanOutcome::cancelled;trace[0].raw.clear();
    const auto cancelled=replay_scan(s.protocol,s.source,vin,s.budget_ms,trace);
    assert(!cancelled.completed&&cancelled.error=="CANCELLED");
    Fake wrong;beginning(wrong,"1G1YY22G965109877");
    const auto refused=run(wrong);
    assert(!refused.completed&&!refused.identity_rechecked&&wrong.script.empty());
    assert(refused.error=="VIN_UNVERIFIED_OR_MISMATCH");
    const auto mismatched=cd::json::parse_report(scan_report(refused));
    assert(mismatched.at("stop_reason").string()=="VIN_MISMATCH"&&
           mismatched.at("error").string()=="VIN_UNVERIFIED_OR_MISMATCH");
    assert(mismatched.at("vin_match").string()=="MISMATCH"&&
           mismatched.at("observed_vin").string()=="1G1YY22G965109877");
    assert(mismatched.at("measurements").array().empty()&&
           mismatched.at("dtc_modes").array()[0].at("codes").null());
    assert(std::find(wrong.sent.begin(),wrong.sent.end(),"03")==wrong.sent.end());
    // An unrequested VIN can still be observed. If it changes, the
    // selected read-only scan must stop and suppress source-bound values:
    // "NOT_REQUESTED" does not mean final identity stability is optional.
    Fake undeclared_changed;beginning(undeclared_changed);
    end(undeclared_changed,"1G1YY22G965109877");
    Elm undeclared_elm(undeclared_changed,Protocol::vpw,true,[]{return true;});
    undeclared_elm.configure();
    std::uint64_t time_without_vin=100;
    const auto undeclared=scan_selected(undeclared_elm,0x10,{},180000,
        [&]{return time_without_vin++;},[]{return true;});
    assert(!undeclared.completed&&!undeclared.identity_rechecked&&
           undeclared.error=="FINAL_VIN_UNVERIFIED_OR_CHANGED"&&
           undeclared.initial_vin==vin&&undeclared.final_vin=="1G1YY22G965109877"&&
           undeclared_changed.script.empty());
    const auto undeclared_json=cd::json::parse_report(scan_report(undeclared));
    assert(undeclared_json.at("vin_match").string()=="NOT_REQUESTED"&&
           undeclared_json.at("declared_vin").null()&&
           undeclared_json.at("stop_reason").string()=="FINAL_VIN_UNVERIFIED_OR_CHANGED");
    assert(undeclared_json.at("readiness").null()&&
           undeclared_json.at("measurements").array().empty()&&
           undeclared_json.at("monitor_records").array().empty());
    Fake changed;beginning(changed);end(changed,"1G1YY22G965109877");
    const auto invalid=run(changed);
    assert(!invalid.completed&&!invalid.identity_rechecked&&changed.script.empty());
    const auto failed_identity=cd::json::parse_report(scan_report(invalid));
    assert(failed_identity.at("vin_match").string()=="MISMATCH");
    assert(failed_identity.at("stop_reason").string()=="FINAL_VIN_UNVERIFIED_OR_CHANGED");
    assert(!failed_identity.at("cancelled").boolean());
    assert(failed_identity.at("readiness").null());
    assert(failed_identity.at("monitor_records").array().empty()&&
           failed_identity.at("freeze_triggers").null());
    assert(failed_identity.at("measurements").array().empty());
    assert(failed_identity.at("dtc_modes").array()[0].at("codes").null());

    assert(failed_identity.at("legacy_monitor_results").array().empty());
    assert(scan_report(invalid).find("\"number\":2000")==std::string::npos);
    assert(scan_report(invalid).find("\"operating_context\":{\"identity_rechecked\":false")!=std::string::npos);
    Fake duplicate;duplicate.config();
    const auto p=wire({0x41,0,0,0,0,0});
    duplicate.add("0100",p+p);
    const auto ambiguous=run(duplicate);
    assert(!ambiguous.completed&&ambiguous.error=="NO_SELECTED_PID00");
    assert(duplicate.script.empty());
    return 0;
}
