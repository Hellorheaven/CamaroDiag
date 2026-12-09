#include "j1979_multi.hpp"
#include "j1979_status.hpp"
#include "j1979_projection.hpp"
#include <algorithm>
#include <cassert>
#include <cmath>
#include <set>
#include <sstream>
#include <string>
#include <vector>

using namespace cd::j1979;
namespace {
using Data=std::vector<std::uint8_t>;
Data unhex(std::string_view s){
    assert(s.size()%2==0);
    auto digit=[](char c)->unsigned{
        if(c>='0'&&c<='9')return unsigned(c-'0');
        assert(c>='A'&&c<='F');return unsigned(c-'A'+10);
    };
    Data result;
    for(std::size_t i=0;i<s.size();i+=2)result.push_back(std::uint8_t(digit(s[i])*16+digit(s[i+1])));
    return result;
}
struct Row {
    Data request,response;
    bool accepted{true};
    Observation view() const{return {request,response,accepted,true};}
};
Row sample(unsigned pid,Data payload){
    Row row{{1,std::uint8_t(pid)},{0x41,std::uint8_t(pid)},true};
    row.response.insert(row.response.end(),payload.begin(),payload.end());
    return row;
}
Row sample(unsigned pid,std::string_view payload){return sample(pid,unhex(payload));}
void near(std::optional<double> v,double expected){assert(v&&std::abs(*v-expected)<1e-9);}
void numbers(unsigned pid,std::string_view payload,std::initializer_list<double> expected){
    const auto row=sample(pid,payload);
    const auto decoded=multi_signal(row.view());
    assert(decoded&&decoded->signals.size()==expected.size());
    std::size_t i=0;
    for(auto value:expected)near(decoded->signals[i++].number,value);
}
void multi_catalogue(){
    struct Definition {unsigned pid,width,valid_mask,support_mask,fields;};
    constexpr Definition definitions[]{
    {0x14,2,0x00,0x00,2},
    {0x15,2,0x00,0x00,2},
    {0x16,2,0x00,0x00,2},
    {0x17,2,0x00,0x00,2},
    {0x18,2,0x00,0x00,2},
    {0x19,2,0x00,0x00,2},
    {0x1A,2,0x00,0x00,2},
    {0x1B,2,0x00,0x00,2},
    {0x24,4,0x00,0x00,2},
    {0x25,4,0x00,0x00,2},
    {0x26,4,0x00,0x00,2},
    {0x27,4,0x00,0x00,2},
    {0x28,4,0x00,0x00,2},
    {0x29,4,0x00,0x00,2},
    {0x2A,4,0x00,0x00,2},
    {0x2B,4,0x00,0x00,2},
    {0x34,4,0x00,0x00,2},
    {0x35,4,0x00,0x00,2},
    {0x36,4,0x00,0x00,2},
    {0x37,4,0x00,0x00,2},
    {0x38,4,0x00,0x00,2},
    {0x39,4,0x00,0x00,2},
    {0x3A,4,0x00,0x00,2},
    {0x3B,4,0x00,0x00,2},
    {0x64,5,0x00,0x00,5},
    {0x66,5,0x03,0x03,2},
    {0x67,3,0x03,0x03,2},
    {0x68,7,0x3F,0x3F,6},
    {0x69,7,0x3F,0x3F,6},
    {0x6A,5,0x0F,0x0F,4},
    {0x6C,5,0x0F,0x0F,4},
    {0x6D,11,0x3F,0x3F,6},
    {0x6E,9,0x0F,0x0F,4},
    {0x70,10,0x3F,0x3F,4},
    {0x71,6,0x3F,0x3F,4},
    {0x72,5,0x0F,0x0F,4},
    {0x73,5,0x03,0x03,2},
    {0x74,5,0x03,0x03,2},
    {0x75,7,0x0F,0x0F,4},
    {0x76,7,0x0F,0x0F,4},
    {0x77,5,0x0F,0x0F,4},
    {0x78,9,0x0F,0x0F,4},
    {0x79,9,0x0F,0x0F,4},
    {0x7A,7,0x07,0x07,3},
    {0x7B,7,0x07,0x07,3},
    {0x7C,9,0x0F,0x0F,4},
    {0x7F,13,0x07,0x07,3},
    {0x98,9,0x0F,0x0F,4},
    {0x99,9,0x0F,0x0F,4},
    {0x6B,5,0x0f,0xFF,4},
    {0x6F,3,0x03,0x0F,2},
    {0x81,41,0x1F,0x1F,10},
    {0x82,41,0x1F,0x1F,10},
    {0x83,9,0x0F,0xFF,4},
    {0x84,1,0x00,0x00,1},
    {0x85,10,0x0F,0x0F,4},
    {0x86,5,0x03,0x03,2},
    {0x87,5,0x03,0x03,2},
    {0x88,13,0x00,0x00,5},
    {0x89,41,0x1F,0x1F,10},
    {0x8A,41,0x1F,0x1F,10},
    {0x8B,7,0x7F,0x7F,3},
    {0x8C,17,0xFF,0xFF,8},
    {0x8D,1,0x00,0x00,1},
    {0x8E,1,125,0x00,1},
    {0x8F,7,0x0F,0x0F,2},
    {0x90,3,0x00,0x00,1},
    {0x91,5,0x00,0x00,2},
    {0x93,3,0x01,0x01,1},
    {0x94,12,0x3F,0x3F,5},
    {0x9C,17,0xFF,0xFF,8}
    };
    static_assert(sizeof(definitions)/sizeof(definitions[0])==71);
    unsigned total=0;
    for(const auto& d:definitions){
        total+=d.fields;
        assert(multi_width(d.pid)==d.width);
        Data raw(d.width);raw[0]=std::uint8_t(d.valid_mask);
        auto row=sample(d.pid,raw);
        const auto decoded=multi_signal(row.view());
        assert(decoded&&decoded->signals.size()==d.fields);
        std::set<std::string_view> names;
        for(const auto& f:decoded->signals)assert(names.insert(f.name).second);
        raw.pop_back();assert(!multi_signal(sample(d.pid,raw).view()));
        raw.resize(d.width+1);assert(!multi_signal(sample(d.pid,raw).view()));
        if(d.support_mask){
            raw.assign(d.width,0);
            const auto empty=multi_signal(sample(d.pid,raw).view());assert(empty&&empty->signals.empty());
            const auto forbidden=(~d.support_mask)&255;
            if(forbidden){raw[0]=std::uint8_t(forbidden);assert(!multi_signal(sample(d.pid,raw).view()));}
        }
    }
    // NOx high nibble reports unavailable results, not reserved bits.
    for(unsigned mask=0;mask<256;++mask){
        Data raw(9,0);raw[0]=std::uint8_t(mask);
        const auto row=sample(0x83,raw);
        const auto decoded=multi_signal(row.view());
        assert(decoded);
        unsigned expected=0;
        for(unsigned bit=0;bit<4;++bit)
            if((mask&(1u<<bit))&&!(mask&(1u<<(bit+4))))++expected;
        assert(decoded->signals.size()==expected);
    }
    // Friction torque starts at encoded 125 (0 percent).
    for(unsigned value=0;value<256;++value){
        const auto row=sample(0x8e,Data{std::uint8_t(value)});
        const auto decoded=multi_signal(row.view());
        if(value<125)assert(!decoded);
        else {assert(decoded&&decoded->signals.size()==1);near(decoded->signals[0].number,double(value)-125);}
    }
    assert(total==240);
    assert(!multi_width(0xff));
}
void measurements(){
    numbers(0x66,"010400FFFF",{32});
    const auto maf=multi_signal(sample(0x66,"010400FFFF").view());
    assert(maf&&maf->signals.size()==1&&maf->signals[0].name=="maf-a"&&maf->signals[0].unit=="g/s");
    numbers(0x93,"00FFFF",{});
    numbers(0x93,"01FFFF",{65535});
    numbers(0x94,"3F73FFFF0000FFFE0001FFFF",{0,65534,1});
    assert(!multi_signal(sample(0x94,"3F80FFFF0000FFFE0001FFFF").view()));
    numbers(0x90,"0CFFFF",{65535});
    numbers(0x91,"030001FFFF",{1,65535});
    numbers(0x8f,"0A008000007FFF",{-327.68,327.67});
    numbers(0x8f,"0200FFFF000000",{-0.01});
    assert(!multi_signal(sample(0x90,"800001").view()));
    assert(!multi_signal(sample(0x91,"100001FFFF").view()));
    assert(!multi_signal(sample(0x8f,"0204FFFF000000").view()));
    numbers(0x88,"8112840001000200030004FFFF",{1,2,3,4,65535});
    assert(!multi_signal(sample(0x88,"0112840001000200030004FFFF").view()));
    assert(!multi_signal(sample(0x88,"9012840001000200030004FFFF").view()));
    numbers(0x86,"030050FFFF",{1,819.1875});
    numbers(0x86,"010050FFFF",{1});
    numbers(0x86,"020050FFFF",{819.1875});
    numbers(0x86,"00FFFFFFFF",{});
    const auto pm=multi_signal(sample(0x86,"020050FFFF").view());
    assert(pm&&pm->signals[0].name=="pm-mass-concentration-bank-2-sensor-1"&&pm->signals[0].unit=="mg/m3");
    numbers(0x67,"035A28",{50,0});
    numbers(0x67,"00FFFF",{});
    assert(!multi_signal(sample(0x67,"045A28").view()));
    numbers(0x14,"C8FF",{1});
    numbers(0x14,"0080",{0,0});
    const auto wb=sample(0x34,"80007F00");
    const auto unknown=multi_signal(wb.view());
    assert(unknown&&unknown->signals.size()==2&&!unknown->signals[0].number&&!unknown->signals[1].number);
    const ScalingContext defaults{{RangeState::default_unsupported,{}},{RangeState::default_unsupported,{}}};
    const auto verified=multi_signal(wb.view(),&defaults);
    assert(verified&&verified->signals.size()==2);
    near(verified->signals[0].number,1);near(verified->signals[1].number,-1);
    const auto old=historical_multi_signal(wb.view());
    assert(old&&old->signals.size()==2&&old->signals[0].unit=="ratio"&&old->signals[1].unit=="mA");
    near(old->signals[0].number,1);near(old->signals[1].number,-1);
    numbers(0x7a,"07FF9C006400C8",{-1,1,2});
    numbers(0x7f,"01FFFFFFFF0000000000000000",{4294967295.0});
    const auto duration=multi_signal(sample(0x7f,"01FFFFFFFF0000000000000000").view());
    assert(duration&&duration->signals[0].raw==4294967295u);
    numbers(0x6b,"2164640000",{60,360});
    assert(!multi_signal(sample(0x6b,"1164640000").view()));
    numbers(0x6f,"090A14",{10,160});
    assert(!multi_signal(sample(0x6f,"050A14").view()));
    numbers(0x85,"0F00C80190FFFFFFFFFF",{1,2,100,4294967295.0});
    const auto reagent=multi_signal(sample(0x85,"0F00C80190FFFFFFFFFF").view());
    assert(reagent&&reagent->signals.size()==4&&reagent->signals[0].unit=="L/h"&&
        reagent->signals[1].unit=="L/h"&&reagent->signals[2].unit=="%"&&reagent->signals[3].unit=="s");
    assert(!multi_signal(sample(0x85,"1000C80190FFFFFFFFFF").view()));
    for(const auto pid:{0x81u,0x82u,0x89u,0x8au}){
        Data raw{0x11,0xff,0xff,0xff,0xff,0x80,0,0,0};
        raw.resize(33);const Data tail{0,0,0,1,0,0,0,2};raw.insert(raw.end(),tail.begin(),tail.end());
        const auto decoded=multi_signal(sample(pid,raw).view());assert(decoded&&decoded->signals.size()==4);
        const unsigned first=pid==0x81?1:pid==0x82?6:pid==0x89?11:16;
        for(unsigned i=0;i<4;++i)
            assert(decoded->signals[i].name=="aecd-"+std::to_string(first+(i/2)*4)+"-timer-"+std::to_string(i%2+1));
        near(decoded->signals[0].number,4294967295.0);near(decoded->signals[1].number,2147483648.0);
        near(decoded->signals[2].number,1);near(decoded->signals[3].number,2);
        raw[0]=0x20;assert(!multi_signal(sample(pid,raw).view()));
        raw[0]=0x11;raw.pop_back();assert(!multi_signal(sample(pid,raw).view()));
    }
    for(const auto pid:{0x8cu,0x9cu}){
        Data raw{0x11,0x27,0x10};raw.resize(9);raw.push_back(0x20);raw.push_back(0);raw.resize(17);
        auto decoded=multi_signal(sample(pid,raw).view());assert(decoded&&decoded->signals.size()==2);
        const std::string sensor=pid==0x8c?"1":"3";
        assert(decoded->signals[0].name=="oxygen-concentration-bank-1-sensor-"+sensor);
        assert(decoded->signals[1].name=="oxygen-lambda-bank-1-sensor-"+sensor);
        near(decoded->signals[0].number,15.26);near(decoded->signals[1].number,.999424);
    }
}
void states(unsigned pid,std::string_view payload,std::initializer_list<std::string_view> expected){
    const auto decoded=status_record(sample(pid,payload).view());
    assert(decoded&&decoded->states.size()==expected.size());
    std::size_t i=0;for(auto value:expected)assert(decoded->states[i++].state==value);
}
void statuses(){
    struct Definition{unsigned pid,width;std::vector<std::pair<unsigned,unsigned>> reserved;};
    const Definition definitions[]={
        {0x03,2,{}},{0x12,1,{}},{0x13,1,{}},{0x1c,1,{}},{0x1d,1,{}},{0x1e,1,{{0,0xfe}}},
        {0x51,1,{}},{0x5f,1,{}},{0x70,10,{{0,0xc0},{9,0xf0}}},{0x71,6,{{0,0xc0},{5,0xf0}}},
        {0x7d,1,{{0,0xf0}}},{0x7e,1,{{0,0xf0}}},{0x88,13,{{0,0x70}}},{0x8b,7,{{0,0x80},{1,0xf0}}},
        {0x8f,7,{{0,0xf0},{1,0xfc},{4,0xfc}}},{0x90,3,{{0,0x80}}},
        {0x91,5,{{0,0xf0}}},{0x92,2,{}},{0x94,12,{{0,0xc0},{1,0x80}}}
    };
    for(const auto& d:definitions){
        assert(status_width(d.pid)==d.width);
        assert(status_record(sample(d.pid,Data(d.width)).view()));
        assert(!status_record(sample(d.pid,Data(d.width-1)).view()));
        assert(!status_record(sample(d.pid,Data(d.width+1)).view()));
        for(const auto& [offset,mask]:d.reserved){
            Data raw(d.width);raw[offset]=std::uint8_t(mask);assert(!status_record(sample(d.pid,raw).view()));
        }
    }
    states(3,"0203",{"CLOSED_FEEDBACK","UNKNOWN"});
    states(0x51,"16",{"HYBRID_REGENERATION"});
    states(0x51,"FF",{"UNKNOWN"});
    for(unsigned raw=0;raw<=255;++raw){
        const auto record=status_record(sample(0x5f,Data{static_cast<std::uint8_t>(raw)}).view());
        const auto expected=raw==14?"EURO_IV_B1":raw==15?"EURO_V_B2":raw==16?"EURO_EEV_C":"UNKNOWN";
        assert(record&&record->states.size()==1&&record->states[0].name=="declared-emission-requirement"&&
            record->states[0].raw==raw&&record->states[0].state==expected);
    }
    const auto two=status_record(sample(0x13,"10").view());
    const auto four=status_record(sample(0x1d,"10").view());
    assert(two&&four&&two->states[4].name=="oxygen-bank-2-sensor-1"&&four->states[4].name=="oxygen-bank-3-sensor-1");
    assert(two->states[4].state=="PRESENT"&&four->states[4].state=="PRESENT");
    struct Mixed {unsigned pid,width,offset;};
    for(const auto& mixed:{Mixed{0x70,10,9},Mixed{0x71,6,5},Mixed{0x8b,7,1}}){
        for(unsigned status_byte=0;status_byte<=255;++status_byte){
            Data raw(mixed.width);
            raw[0]=mixed.pid==0x8b?0x7f:0x3f;
            raw[mixed.offset]=static_cast<std::uint8_t>(status_byte);
            const auto row=sample(mixed.pid,raw);
            const auto numeric=multi_signal(row.view());
            const auto categorical=status_record(row.view());
            assert(numeric.has_value()==(status_byte<16));
            assert(categorical.has_value()==numeric.has_value());
            if(numeric)assert(numeric->signals.size()==(mixed.pid==0x8b?3u:4u));
        }
    }
    states(0x70,"0400000000000000000E",{"CLOSED_LOOP"});
    states(0x71,"04000000000E",{"CLOSED_LOOP"});
    states(0x70,"00000000000000000000",{});
    states(0x71,"000000000000",{});
    const auto scr=status_record(sample(0x88,"8112840001000200030004FFFF").view());
    assert(scr&&scr->states.size()==21&&scr->states[0].state=="ACTIVE");
    assert(scr->states[1].state=="ACTIVE"&&scr->states[6].state=="ACTIVE"&&
        scr->states[9].state=="ACTIVE"&&scr->states[15].state=="ACTIVE"&&scr->states[20].state=="ACTIVE");
    assert(!status_record(sample(0x88,"0112840001000200030004FFFF").view()));
    states(0x8b,"07070000000000",{"ACTIVE","ACTIVE","ACTIVE"});
    states(0x8b,"000F0000000000",{});
    const auto pm=status_record(sample(0x8f,"01030000030000").view());
    assert(pm&&pm->states.size()==2&&pm->states[0].name=="pm-sensor-bank-1-measuring"&&
        pm->states[1].name=="pm-sensor-bank-1-regenerating");
    states(0x92,"8180",{"NOT_CLOSED_LOOP","CLOSED_LOOP"});
    states(0x94,"017300000000000000000000",{"ACTIVE","ENABLED","ACTIVE","UNSUPPORTED"});
    states(0x94,"0072FFFFFFFFFFFFFFFFFFFF",{"ENABLED","ACTIVE","UNSUPPORTED"});
}
void readiness_parity(){
    // Python's historical Mode01 PID01 decoded readiness vocabulary.
    const auto spark=readiness_json(sample(0x01,"8101A101").view());
    assert(spark.find("\"mil_on\":true")!=std::string::npos);
    assert(spark.find("\"confirmed_dtc_count\":1")!=std::string::npos);
    assert(spark.find("\"compression_ignition\":false")!=std::string::npos);
    assert(spark.find("\"misfire\":true")!=std::string::npos);
    assert(spark.find("\"catalyst\":false")!=std::string::npos);
    assert(spark.find("\"oxygen-sensor\":true")!=std::string::npos);
    const auto diesel=readiness_json(sample(0x01,"00190101").view());
    assert(diesel.find("\"compression_ignition\":true")!=std::string::npos);
    assert(diesel.find("\"nmhc-catalyst\":false")!=std::string::npos);
    assert(diesel.find("\"misfire\":false")!=std::string::npos);
    assert(diesel.find("\"catalyst\"")==std::string::npos);
    assert(readiness_json(sample(0x01,"00").view())=="null");
    auto unrelated=sample(0x01,"00000000");
    unrelated.response[1]=0x02;
    assert(readiness_json(unrelated.view())=="null");
    unrelated.response[1]=0x01;
    unrelated.accepted=false;
    assert(readiness_json(unrelated.view())=="null");
    unrelated.accepted=true;
    assert(readiness_json({unrelated.request,unrelated.response,true,false})=="null");
    unrelated.request[0]=2;unrelated.request.push_back(0);
    assert(readiness_json(unrelated.view())=="null");
}
void drive_cycle_shapes(){
    for(unsigned value=0;value<256;++value){
        const auto v=static_cast<std::uint8_t>(value);
        assert(known_shape(sample(0x41,Data{v,0,0,0}).view())==(value==0));
        assert(known_shape(sample(0x41,Data{0,v,0,0}).view())==((value&0x80)==0));
        for(unsigned b:{0u,8u}){
            const unsigned reserved=b?0x14:0x10;
            const auto flags=static_cast<std::uint8_t>(b);
            assert(known_shape(sample(0x41,Data{0,flags,v,0}).view())==((value&reserved)==0));
            assert(known_shape(sample(0x41,Data{0,flags,0,v}).view())==((value&reserved)==0));
        }
    }
    assert(!known_shape(sample(0x41,"000000").view()));
    assert(!known_shape(sample(0x41,"0000000000").view()));
}
void configuration_shapes(){
    // Python j1979_scaling_context.config_data parity: PID 50 octets B-D
    // are reserved, while all four bytes of PID 4F are configuration data.
    assert(known_shape(sample(0x4f,"24010203").view()));
    assert(known_shape(sample(0x50,"24000000").view()));
    assert(known_shape(sample(0x50,"00000000").view()));
    for(const auto& invalid:{"24010000","24000100","24000001","240000","2400000000"})
        assert(!known_shape(sample(0x50,invalid).view()));
    assert(!known_shape(sample(0x4f,"240102").view()));
}
void correlation(){
    auto a=sample(0x67,"035A28"),b=sample(0x51,"04");
    a.accepted=false;b.accepted=false;
    assert(!multi_signal(a.view())&&!status_record(b.view()));
    a.accepted=true;b.accepted=true;a.response[1]=0x68;b.response[1]=0x52;
    assert(!multi_signal(a.view())&&!status_record(b.view()));
    a.response[1]=0x67;b.response[1]=0x51;
    a.request[0]=2;a.request.push_back(0);b.request[0]=2;b.request.push_back(0);
    assert(!multi_signal(a.view())&&!status_record(b.view()));
    const auto first=sample(0x67,"035A28"),second=sample(0x51,"04");
    const std::array rows{first.view(),second.view()};
    std::ostringstream out;write_multi_json(out,rows);write_status_json(out,rows);
    assert(out.str().find("\"number\":50")!=std::string::npos);
    assert(out.str().find("\"state\":\"DIESEL\"")!=std::string::npos);
}
}
int main(){
    numbers(0x95,"0F27104E207530FFFF",{1,2,3,6.5535});
    numbers(0x96,"0704B0FF0064",{1,100,10});
    numbers(0x97,"032710FFFF",{1,6.5535});
    for(const auto& [pid,raw]:std::array<std::pair<unsigned,std::string_view>,3>{{
        {0x95,"0F27104E207530FFFF"},{0x96,"0704B0FF0064"},{0x97,"032710FFFF"}}}){
        auto data=unhex(raw);
        const auto all=multi_signal(sample(pid,data).view());
        assert(all);
        const auto max_mask=data[0];
        for(unsigned mask=0;mask<256;++mask){
            data[0]=static_cast<std::uint8_t>(mask);
            const auto row=sample(pid,data);
            const auto decoded=multi_signal(row.view());
            if(mask>max_mask){assert(!decoded&&!known_shape(row.view()));continue;}
            assert(decoded&&known_shape(row.view()));
            unsigned index=0;
            for(unsigned bit=0;bit<all->signals.size();++bit)if(mask&(1u<<bit)){
                assert(decoded->signals.at(index).name==all->signals[bit].name);
                assert(decoded->signals.at(index++).number==all->signals[bit].number);
            }
            assert(index==decoded->signals.size());
        }
        data[0]=max_mask;data.push_back(0);
        assert(!known_shape(sample(pid,data).view()));
        data.pop_back();data.pop_back();assert(!known_shape(sample(pid,data).view()));
    }
    assert(multi_width(0xc7)==2&&status_width(0xc8)==1);
    numbers(0xc7,"0000",{0});numbers(0xc7,"8000",{32768});numbers(0xc7,"FFFF",{65535});
    constexpr std::array<std::string_view,4> warning{"OFF","ON","BLINK","NOT_USED"};
    for(unsigned raw=0;raw<256;++raw){
        const auto row=sample(0xc8,Data{static_cast<std::uint8_t>(raw)});
        const auto result=status_record(row.view());
        assert(result&&result->states.size()==3&&known_shape(row.view()));
        for(unsigned i=0;i<3;++i){
            const auto code=(raw>>(4-2*i))&3;
            assert(result->states[i].raw==code&&result->states[i].state==warning[code]);
        }
    }
    for(auto raw:{"00","000000"})assert(!known_shape(sample(0xc7,raw).view()));
    assert(!known_shape(sample(0xc8,"0000").view()));
    assert(status_width(0x65)==2);
    constexpr std::array<std::string_view,4> names{"aux-power-take-off",
        "automatic-transmission-gear-state","manual-transmission-gear-state","glow-plug-lamp"};
    constexpr std::array<std::string_view,4> off{"INACTIVE","PARK_OR_NEUTRAL","NEUTRAL","OFF"};
    constexpr std::array<std::string_view,4> on{"ACTIVE","IN_GEAR","IN_GEAR","ON"};
    for(unsigned mask=0;mask<16;++mask)for(unsigned bits=0;bits<16;++bits){
        const auto row=sample(0x65,Data{static_cast<std::uint8_t>(mask),static_cast<std::uint8_t>(bits)});
        const auto decoded=status_record(row.view());assert(decoded&&known_shape(row.view()));
        unsigned index=0;
        for(unsigned bit=0;bit<4;++bit)if(mask&(1u<<bit)){
            const auto& field=decoded->states.at(index++);
            assert(field.name==names[bit]&&field.raw==((bits>>bit)&1));
            assert(field.state==(field.raw?on[bit]:off[bit]));
        }
        assert(index==decoded->states.size());
    }
    for(auto raw:{"10FF","0110","01","010000"}){
        const auto row=sample(0x65,raw);
        assert(!status_record(row.view())&&!known_shape(row.view()));
    }
multi_catalogue();measurements();statuses();readiness_parity();configuration_shapes();drive_cycle_shapes();correlation();}
