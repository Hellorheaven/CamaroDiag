#include "j1979_context.hpp"
#include "j1979_status.hpp"
#include <algorithm>
#include <cassert>
#include <cmath>
#include <clocale>
#include <limits>
#include <cstdio>
#include <source_location>
#include <string>
#include <vector>

using namespace cd::j1979;
namespace {
using Owned=std::vector<std::uint8_t>;
Owned unhex(std::string_view hex) {
    assert(hex.size()%2==0);
    const auto digit=[](char c)->unsigned {
        if (c>='0'&&c<='9') return unsigned(c-'0');
        assert(c>='A'&&c<='F');
        return unsigned(c-'A'+10);
    };
    Owned out;
    for (size_t i=0;i<hex.size();i+=2)
        out.push_back(static_cast<std::uint8_t>(16*digit(hex[i])+digit(hex[i+1])));
    return out;
}
struct Row {
    Owned request;
    Owned response;
    bool good{true};
    bool admission{true};
    Observation view() const {return {request,response,good,admission};}
};
Row row(std::string_view req,std::string_view res,bool good=true,bool admission=true) {
    return {unhex(req),unhex(res),good,admission};
}
struct Campaign {
    std::vector<Row> rows;
    std::vector<Observation> views() const {
        std::vector<Observation> out;
        for (const auto& item:rows) out.push_back(item.view());
        return out;
    }
    Context context() const {const auto items=views(); return derive_context(items);}
};
Campaign configured() {
    return {{row("0100","410000210001"),row("0120","412010001001"),row("0140","414010030000"),
        row("014F","414F0410004D"),row("0150","415064000000")}};
}
void near(std::optional<double> got,double expected,
          std::source_location where=std::source_location::current()) {
    if (!got || std::abs(*got-expected)>=1e-9)
        std::fprintf(stderr,"%s:%u: expected %.12g, got %.12g (present: %s)\n",
                     where.file_name(),where.line(),expected,got.value_or(0),got?"yes":"no");
    assert(got && std::abs(*got-expected)<1e-9);
}
void custom_ranges() {
    auto c=configured().context();
    assert(c.scaling.pid4f.state==RangeState::ecu_configuration);
    assert(c.scaling.pid50.state==RangeState::ecu_configuration);
    struct Case {std::string_view req,res;unsigned index;double expected;};
    for (const auto& t:std::vector<Case>{
        {"010B","410BFF",0,770},{"0110","4110FFFF",0,1000},
        {"0144","4144FFFF",0,4},{"0124","4124FFFFFFFF",0,4},
        {"0124","4124FFFFFFFF",1,16},{"0134","4134FFFF8000",1,0},
        {"020B00","420B00FF",0,770}}) {
        const auto r=row(t.req,t.res);
        const auto decoded=scale(r.view(),c.scaling);
        assert(decoded && decoded->signals.size()>t.index);
        near(decoded->signals[t.index].number,t.expected);
    }
    auto a=configured();
    a.rows[3]=row("014F","414F0400404D");
    c=a.context();
    for (const auto& t:std::vector<Case>{
        {"0134","41347D000000",1,0},{"0134","41347D007FFF",1,63.998046875},
        {"0134","41347D008000",1,-64},{"0134","41347D009C40",1,-49.875},
        {"0134","41347D00FFFF",1,-0.001953125}}) {
        auto r=row(t.req,t.res);
        const auto decoded=scale(r.view(),c.scaling);
        assert(decoded && decoded->signals.size()==2);
        near(decoded->signals[1].number,t.expected);
        assert(decoded->signals[1].scale_source=="ECU_CONFIGURATION");
    }
}
void unverified_and_absent() {
    const auto sample=row("0110","41101234");
    auto c=configured();
    c.rows.pop_back();
    auto ctx=c.context();
    assert(ctx.scaling.pid50.state==RangeState::unverified);
    auto value=scale(sample.view(),ctx.scaling);
    assert(value&&!value->signals[0].number);
    c.rows.push_back(row("0150","415064010000"));
    assert(c.context().scaling.pid50.state==RangeState::unverified);
    for (const std::size_t count:{0u,1u,3u}) {
        auto incomplete=configured();
        incomplete.rows.resize(count);
        const auto unresolved=incomplete.context();
        assert(unresolved.scaling.pid50.state==RangeState::unverified);
        const auto decoded=scale(sample.view(),unresolved.scaling);
        assert(decoded&&!decoded->signals[0].number);
    }
    auto zero=configured();
    zero.rows[4]=row("0150","415000000000");
    const auto zero_ctx=zero.context();
    assert(zero_ctx.scaling.pid50.state==RangeState::ecu_configuration);
    assert(zero_ctx.scaling.pid50.data==decltype(zero_ctx.scaling.pid50.data){});
    const auto zero_value=scale(sample.view(),zero_ctx.scaling);
    assert(zero_value&&zero_value->signals[0].scale_source=="DEFAULT");
    near(zero_value->signals[0].number,46.6);
    assert(!dependency(0x05));
    zero.rows[3]=row("014F","414F00");
    assert(zero.context().scaling.pid4f.state==RangeState::unverified);
    c.rows={row("0100","410000210000")};
    ctx=c.context();
    assert(ctx.scaling.pid50.state==RangeState::default_unsupported);
    near(scale(sample.view(),ctx.scaling)->signals[0].number,46.6);
    c=configured();
    c.rows.push_back(c.rows[3]);
    assert(c.context().scaling.pid4f.state==RangeState::unverified);
    c=configured();
    c.rows.push_back(c.rows[0]);
    assert(c.context().scaling.pid4f.state==RangeState::unverified);
    c=configured();
    c.rows[3].good=false;
    assert(c.context().scaling.pid4f.state==RangeState::unverified);
    c=configured();
    c.rows.push_back(row("014F","414F0410004D",true,false));
    assert(c.context().scaling.pid4f.state==RangeState::ecu_configuration);
    for (const auto& invalid:std::vector<Row>{
        row("020B00","420B01FF"),row("010B","410CFF"),
        row("010B","410BFFFF"),row("020B01","420B01FF"),
        row("010B","410BFF",false)}) assert(!scale(invalid.view(),ctx.scaling));
}
void fuel_trim_context() {
    Campaign c{{row("0100","410004000008"),row("011D","411D30")}};
    const auto layout=c.context().layout;
    assert(layout.state==LayoutState::verified && layout.value==48);
    auto t=row("0106","41068090");
    const auto first=trims(t.view(),layout);
    assert(first&&first->upper_bank_verified==true&&first->signals.size()==2);
    near(first->signals[0].number,0);
    near(first->signals[1].number,12.5);
    auto second=row("0108","41088090");
    const auto other=trims(second.view(),layout);
    assert(other&&other->upper_bank_verified==false&&!other->signals[1].number);
    for (const unsigned pid:std::array<unsigned,8>{6,7,8,9,0x55,0x56,0x57,0x58}) {
        for (const unsigned mode:std::array<unsigned,2>{1,2}) {
            Row r{{static_cast<uint8_t>(mode),static_cast<uint8_t>(pid)},
                {static_cast<uint8_t>(mode+0x40),static_cast<uint8_t>(pid)},true,true};
            if (mode==2) {r.request.push_back(0);r.response.push_back(0);}
            r.response.push_back(0);r.response.push_back(255);
            const auto decoded=trims(r.view(),{LayoutState::verified,255});
            assert(decoded&&decoded->signals.size()==2);
            near(decoded->signals[0].number,-100);
            near(decoded->signals[1].number,99.21875);
            assert(decoded->frame.has_value()==(mode==2));
        }
    }
    c.rows.push_back(c.rows[1]);
    assert(c.context().layout.state==LayoutState::unverified);
    c.rows={row("0100","410004000000")};
    assert(c.context().layout.state==LayoutState::not_advertised);
    c.rows.push_back(row("011D","411D30"));
    assert(c.context().layout.state==LayoutState::unverified);
    auto bad=row("020600","4206018090");
    assert(!trims(bad.view(),layout));
}
const Monitor& find(const DriveCycle& cycle,std::string_view name) {
    for (const auto& m:cycle.monitors) if (m.name==name) return m;
    assert(false);
    return cycle.monitors.front();
}
void drive_cycle_context() {
    const auto baseline=unhex("80070100"), raw=unhex("00110101");
    auto cycle=drive_cycle(raw,Bytes(baseline));
    assert(cycle&&cycle->consistent&&cycle->support_verified);
    assert(find(*cycle,"misfire").enabled==true&&find(*cycle,"misfire").complete==false);
    assert(find(*cycle,"fuel-system").enabled==false&&find(*cycle,"fuel-system").complete==true);
    assert(find(*cycle,"heated-catalyst").supported==false&&!find(*cycle,"heated-catalyst").complete);
    cycle=drive_cycle(raw,{});
    assert(cycle&&!cycle->support_verified);
    for (const auto& m:cycle->monitors) assert(!m.supported&&!m.complete&&!m.enabled);
    const auto contradictory=unhex("00000200"),other=unhex("00000100");
    cycle=drive_cycle(contradictory,Bytes(other));
    assert(cycle&&!cycle->consistent);
    for (const auto invalid:{"01000000","00800000","00001000","00080400","00080014"})
        assert(!drive_cycle(unhex(invalid),{}));
    Campaign c{{row("0101","410100010100"),row("0101","410100"),
        row("0141","414100010100"),row("011D","411D30"),row("011D","411D3030")}};
    const auto ctx=c.context();
    assert(ctx.cycle&&!ctx.cycle->support_verified&&ctx.layout.state==LayoutState::unverified);
}
// Remaining Python drive-cycle boundary cases. Use the same native
// projection for Mode 01 and the explicitly correlated Mode 02 frame zero.
void operating_context_boundaries(){
    const auto sample=row("0106","41068090");
    for(const Layout layout:std::array<Layout,4>{
        Layout{},Layout{LayoutState::verified,0},Layout{LayoutState::verified,0x0f},
        Layout{LayoutState::not_advertised,{}}}){
        const auto result=trims(sample.view(),layout);
        assert(result&&result->upper_bank_verified==false&&result->signals[0].number==0);
        assert(!result->signals[1].number&&result->signals[1].raw==144);
    }
    for(const auto& bad:std::vector<Row>{
        row("","4180"),row("01","4180"),row("010600","410680"),
        row("0206","420680"),row("020601","42060180"),row("0106","41068090A0"),
        row("0106","41078090"),row("0106","41068090",false)})
        assert(!trims(bad.view(),{LayoutState::verified,0xff}));
    for(const auto encoded:{"00800100","00001100","00010110","00080400","00080004"}){
        const auto base=unhex(encoded);
        const Owned raw{0,static_cast<std::uint8_t>(base[1]&8),1,0};
        const auto cycle=drive_cycle(raw,Bytes(base));
        assert(cycle&&!cycle->support_verified);
        for(const auto& monitor:cycle->monitors)
            assert(!monitor.supported&&!monitor.enabled&&!monitor.complete);
    }
    Campaign c{{row("0100","410004000008")}};
    assert(c.context().layout.state==LayoutState::unverified);
    c.rows.push_back(row("011D","411D30",true,false));
    assert(c.context().layout.state==LayoutState::unverified);
    c.rows.push_back(row("011D","411D30"));
    assert(c.context().layout.state==LayoutState::verified);
    c.rows.push_back(row("011D","411D3030"));
    assert(c.context().layout.state==LayoutState::unverified);
    Campaign duplicate{{row("0101","410100010100"),row("0141","414100010100"),row("0141","414100010100")}};
    assert(!duplicate.context().cycle);
}
void legacy_selected_projection() {
    Campaign c{{row("0100","410004000008"),row("011D","411D30"),
        row("0101","410180070100"),row("0141","414100110101"),
        row("0106","41068090")}};
    std::vector<LegacySourceObservation> records;
    for (const auto& e:c.rows)
        records.push_back({e.request,e.response,0x10,1,e.good,e.admission});
    const auto first=project_legacy_source(records,0x10);
    assert(first.context.layout.state==LayoutState::verified);
    assert(first.context.cycle && first.context.cycle->support_verified);
    assert(first.fuel_trims.size()==1);
    assert(first.selected_observations.size()==5);
    near(first.fuel_trims[0].signals[1].number,12.5);
    const auto json=context_json(first.selected_observations,true);
    assert(json.find("\"support_verified\":true")!=std::string::npos);
    assert(json.find("\"number\":12.5")!=std::string::npos);
    const auto not_verified=context_json(first.selected_observations,false);
    assert(not_verified.find("\"identity_rechecked\":false")!=std::string::npos);
    assert(not_verified.find("\"number\":12.5")==std::string::npos);

    // Another physical source's layout must not authorize the selected ECU.
    records[1].selected_response_source=0x18;
    const auto isolated=project_legacy_source(records,0x10);
    assert(isolated.context.layout.state==LayoutState::unverified);
    assert(isolated.fuel_trims.size()==1);
    assert(!isolated.fuel_trims[0].signals[1].number);

    // Retain original response count, not the number of distinct byte strings.
    records[1].selected_response_source=0x10;
    records[1].record_count=2;
    assert(project_legacy_source(records,0x10).context.layout.state==LayoutState::unverified);
    records[1].record_count=1;
    records[1].accepted=false;
    assert(project_legacy_source(records,0x10).context.layout.state==LayoutState::unverified);

    // An unsolicited other ECU trim must not be joined to selected source.
    records[4].selected_response_source=0x18;
    assert(project_legacy_source(records,0x10).fuel_trims.empty());
    assert(project_legacy_source(records,0xf1).fuel_trims.empty());
    assert(project_legacy_source(records,0x00).fuel_trims.empty());
}
void legacy_scaling_projection() {
    auto c=configured();
    c.rows.push_back(row("010B","410BFF",true,false));
    c.rows.push_back(row("0110","4110FFFF",false,false));
    std::vector<LegacySourceObservation> observations;
    for (const auto& item:c.rows)
        observations.push_back({item.request,item.response,0x10,1,item.good,item.admission});
    auto project=[&]{return project_legacy_source(observations,0x10);};
    const auto verified=project();
    auto json=context_json(verified.selected_observations,true);
    assert(json.find("\"request_hex\":\"010B\"")!=std::string::npos);
    assert(json.find("\"request_hex\":\"0110\"")==std::string::npos);
    assert(json.find("\"raw_encoded\":255")!=std::string::npos);
    assert(json.find("\"number\":770")!=std::string::npos);

    observations[3].selected_response_source=0x11;
    const auto isolated=project();
    assert(isolated.context.scaling.pid4f.state==RangeState::unverified);
    json=context_json(isolated.selected_observations,true);
    assert(json.find("\"raw_encoded\":255,\"number\":null")!=std::string::npos);
    assert(project_legacy_source(observations,0).selected_observations.empty());
}
void python_legacy_scaling_collection(){
    auto c=configured();
    c.rows.push_back(row("0110","4110FFFF"));
    std::vector<LegacySourceObservation> rows;
    for(const auto& r:c.rows)
        rows.push_back({r.request,r.response,0x10,1,r.good,r.admission});
    auto result=project_legacy_scaling(rows,0x10);
    assert(result.context.pid50.state==RangeState::ecu_configuration);
    assert(result.records.size()==1);
    near(result.records[0].value.signals[0].number,1000);
    rows[4].record_count=2;
    result=project_legacy_scaling(rows,0x10);
    assert(result.context.pid50.state==RangeState::unverified);
    assert(!result.records[0].value.signals[0].number);
    rows[4].record_count=1;
    rows[4].selected_response_source=0x12;
    assert(!project_legacy_scaling(rows,0x10).records[0].value.signals[0].number);
    rows[4].selected_response_source=0x10;
    rows.push_back(rows[4]);
    assert(!project_legacy_scaling(rows,0x10).records[0].value.signals[0].number);
    assert(project_legacy_scaling(rows,0).records.empty());
    // Even an unadvertised config attempt invalidates a default assumption.
    const auto end=row("0100","410000000000");
    const auto config=row("0150","415064000000");
    const auto sample=row("0110","4110FFFF");
    const std::array<LegacySourceObservation,3> partial{{
        {end.request,end.response,0x10,1,true,true},
        {config.request,config.response,0x12,1,true,true},
        {sample.request,sample.response,0x10,1,true,true}}};
    assert(project_legacy_scaling(partial,0x10).context.pid50.state==RangeState::unverified);
}
void readiness_typed_projection() {
    const auto spark=unhex("FF576121");
    const auto result=readiness(spark);
    assert(result && result->mil_on && result->confirmed_dtc_count==127);
    assert(!result->compression_ignition);
    const auto find_readiness=[](const Readiness& value,std::string_view name)->std::optional<bool>{
        for(const auto& monitor:value.monitors)
            if(monitor.name==name)return monitor.complete;
        return {};
    };
    assert(find_readiness(*result,"misfire")==false);
    assert(find_readiness(*result,"fuel-system")==true);
    assert(find_readiness(*result,"components")==false);
    assert(find_readiness(*result,"catalyst")==false);
    assert(find_readiness(*result,"oxygen-sensor")==false);
    assert(find_readiness(*result,"oxygen-sensor-heater")==true);
    assert(!find_readiness(*result,"heated-catalyst"));
    // Byte A may contain the MIL and DTC count in a PID 01 baseline.
    const auto cycle=drive_cycle(unhex("00576121"),Bytes(spark));
    assert(cycle && cycle->support_verified);
    for(const auto& monitor:result->monitors)
        assert(find(*cycle,monitor.name).complete==monitor.complete);

    const auto diesel=unhex("0009EB82");
    const auto compression=readiness(diesel);
    assert(compression && compression->compression_ignition && !compression->mil_on);
    assert(find_readiness(*compression,"nmhc-catalyst")==true);
    assert(find_readiness(*compression,"nox-aftertreatment")==false);
    assert(find_readiness(*compression,"boost-pressure")==true);
    assert(find_readiness(*compression,"egr-vvt")==false);
    assert(!find_readiness(*compression,"oxygen-sensor"));
    const auto mismatched=drive_cycle(unhex("00010100"),Bytes(diesel));
    assert(mismatched && !mismatched->support_verified);
    const auto projected=row("0101","41010009EB82");
    const auto json=readiness_json(projected.view());
    assert(json.find("\"compression_ignition\":true")!=std::string::npos);
    assert(json.find("\"nox-aftertreatment\":false")!=std::string::npos);
    assert(json.find("\"egr-vvt\":false")!=std::string::npos);
    assert(json.find("\"oxygen-sensor\"")==std::string::npos);

    const auto empty=readiness(unhex("00000000"));
    assert(empty && empty->monitors.empty());
    for(const auto raw:{"","000000","0000000000","00800000","00001000",
                        "00000010","00080400","00080004","00081000","00080010"})
        assert(!readiness(unhex(raw)));
}
void readiness_reserved_bits() {
    // Native JSON readiness must reject the same reserved-bit payloads as
    // drive_cycle(); a malformed response cannot imply a passed monitor.
    const auto valid=row("0101","410100070100");
    assert(readiness_json(valid.view())!="null");
    for(const auto& bad:std::vector<Row>{
        row("0101","410100870100"), // reserved byte B high bit
        row("0101","410100071100"), // spark reserved bit 4 in C
        row("0101","410100070110"), // spark reserved bit 4 in D
        row("0101","410100080400"), // compression reserved bit 2 in C
        row("0101","410100080004"), // compression reserved bit 2 in D
        row("0101","410100070100",false), // failed exchange
        row("0101","410100070100",true,false) // no admission
    }) assert(readiness_json(bad.view())=="null");
}
void selected_readiness_admission() {
    const auto good=row("0101","410180070100");
    const auto second=row("0101","410100070100");
    const auto failed=row("0101","410180070100",false);
    const auto nonadmission=row("0101","410100070100",true,false);
    const auto unrelated=row("010D","410D20");
    const auto malformed=row("0101","410100");
    const std::vector<Observation> one{good.view(),unrelated.view(),nonadmission.view()};
    assert(selected_readiness_json(one,true)==readiness_json(good.view()));
    assert(selected_readiness_json(one,false)=="null");
    for(const auto& other:{good,second,failed,malformed}){
        const std::vector<Observation> duplicates{good.view(),other.view()};
        assert(selected_readiness_json(duplicates,true)=="null");
        const std::vector<Observation> reversed{other.view(),good.view()};
        assert(selected_readiness_json(reversed,true)=="null");
    }
    for(const auto& invalid:{failed,nonadmission,malformed,unrelated}){
        const std::array<Observation,1> observations{invalid.view()};
        assert(selected_readiness_json(observations,true)=="null");
    }
    assert(selected_readiness_json({},true)=="null");
    for(const auto encoded:{"00801010","00081414","00800000"}){
        const auto bytes=unhex(encoded);
        assert(!readiness(bytes));
        const auto historical=historical_readiness(bytes);
        assert(historical && historical->monitors.empty());
        assert(std::equal(bytes.begin(),bytes.end(),historical->raw.begin()));
    }
    assert(!historical_readiness(unhex("000000")));
    assert(!historical_readiness(unhex("0000000000")));
}
void numeric_report_encoding() {
    const char* current=std::setlocale(LC_NUMERIC,nullptr);
    const std::string previous=current?current:"C";
    for(const char* locale:{"C","fr_FR.UTF-8","de_DE.UTF-8"}) {
        if(!std::setlocale(LC_NUMERIC,locale))continue;
        std::FILE* f=std::tmpfile();
        assert(f);
        assert(write_json_number(f,1.25));
        assert(std::fputc(',',f)!=EOF);
        assert(write_json_number(f,-0.125));
        assert(std::fputc(',',f)!=EOF);
        assert(write_json_number(f,0));
        assert(!write_json_number(f,std::numeric_limits<double>::infinity()));
        assert(!write_json_number(f,-std::numeric_limits<double>::infinity()));
        assert(!write_json_number(f,std::numeric_limits<double>::quiet_NaN()));
        std::rewind(f);
        char buffer[128]{};
        assert(std::fread(buffer,1,sizeof(buffer)-1,f)==13);
        assert(std::string(buffer)=="1.25,-0.125,0");
        assert(std::fclose(f)==0);
    }
    assert(std::setlocale(LC_NUMERIC,previous.c_str()));
    assert(!write_json_number(nullptr,1.25));
}
void report() {
    auto c=configured();
    c.rows.push_back(row("010B","410BFF"));
    c.rows.push_back(row("0110","4110FFFF",false));
    const auto observations=c.views();
    for (const bool identity:{true,false}) {
        std::FILE* f=std::tmpfile();
        assert(f&&write_context_json(f,observations,identity));
        std::rewind(f);
        char data[8192]{};
        assert(std::fread(data,1,sizeof(data)-1,f)>0);
        const std::string json(data);
        assert(json.find("\"physical_vehicle_verified\":false")!=std::string::npos);
        assert(json.find("\"request_hex\":\"0110\"")==std::string::npos);
        assert(json.find("\"raw_encoded\":255")!=std::string::npos);
        assert(json.find(identity?"\"number\":770":"\"number\":null")!=std::string::npos);
        std::fclose(f);
    }
}
}
int main() {
    custom_ranges();
    unverified_and_absent();
    fuel_trim_context();
    drive_cycle_context();
    readiness_typed_projection();
    readiness_reserved_bits();
    selected_readiness_admission();
    operating_context_boundaries();
    legacy_selected_projection();
    legacy_scaling_projection();
    python_legacy_scaling_collection();
    numeric_report_encoding();
    report();
    std::puts("J1979 C++20 scoped configuration, fuel trims and monitor context: synthetic tests");
}
