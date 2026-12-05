// Native C++20 regression fixture; executed only by the final gate.
#include "j1979_measurement.h"
#include <assert.h>
#include <stdio.h>
#include <cstring>
#include <array>
#include <span>
#include <algorithm>
#include <cmath>
#include <tuple>
#include <cstdint>
static void measurement(const uint8_t *req,size_t qlen,
                        const uint8_t *res,size_t n,
                        const char *name,double expected) {
    j1979_measurement m{};
    assert(j1979_measurement_decode(req,qlen,res,n,&m));
    assert(m.interpreted && !m.context_required);
    assert(!strcmp(m.name,name) && m.number==expected);
}
namespace {
struct ScalarCase {
    uint8_t pid, width;
    const char* name;
    const char* unit;
    double low, high;
    bool contextual{};
};
constexpr ScalarCase catalogue[]{
    {0x04,1,"calculated-engine-load","%",0,100},
    {0x05,1,"coolant-temperature","degC",-40,215},
    {0x06,1,"short-term-fuel-trim-bank-1","%",-100,99.21875},
    {0x07,1,"long-term-fuel-trim-bank-1","%",-100,99.21875},
    {0x08,1,"short-term-fuel-trim-bank-2","%",-100,99.21875},
    {0x09,1,"long-term-fuel-trim-bank-2","%",-100,99.21875},
    {0x0a,1,"fuel-pressure-gauge","kPa",0,765},
    {0x0b,1,"intake-manifold-absolute-pressure","kPa",0,255,true},
    {0x0c,2,"engine-rpm","rpm",0,16383.75},
    {0x0d,1,"vehicle-speed","km/h",0,255},
    {0x0e,1,"timing-advance","degBTDC",-64,63.5},
    {0x0f,1,"intake-air-temperature","degC",-40,215},
    {0x10,2,"mass-air-flow","g/s",0,655.35,true},
    {0x11,1,"throttle-position","%",0,100},
    {0x1f,2,"engine-runtime","s",0,65535},
    {0x21,2,"distance-with-mil-on","km",0,65535},
    {0x22,2,"fuel-rail-pressure-relative-vacuum","kPa",0,5177.265},
    {0x23,2,"fuel-rail-pressure-direct-injection","kPa",0,655350},
    {0x2c,1,"commanded-egr","%",0,100},
    {0x2d,1,"egr-error","%",-100,99.21875},
    {0x2e,1,"commanded-evaporative-purge","%",0,100},
    {0x2f,1,"fuel-tank-level","%",0,100},
    {0x30,1,"warm-ups-since-dtc-clear","count",0,255},
    {0x31,2,"distance-since-dtc-clear","km",0,65535},
    {0x32,2,"evap-vapor-pressure","Pa",0,-0.25},
    {0x33,1,"barometric-pressure","kPa",0,255},
    {0x3c,2,"catalyst-temperature-bank-1-sensor-1","degC",-40,6513.5},
    {0x3d,2,"catalyst-temperature-bank-2-sensor-1","degC",-40,6513.5},
    {0x3e,2,"catalyst-temperature-bank-1-sensor-2","degC",-40,6513.5},
    {0x3f,2,"catalyst-temperature-bank-2-sensor-2","degC",-40,6513.5},
    {0x42,2,"control-module-voltage","V",0,65.535},
    {0x43,2,"absolute-engine-load","%",0,25700},
    {0x44,2,"commanded-equivalence-ratio","ratio",0,65535.0/32768,true},
    {0x45,1,"relative-throttle-position","%",0,100},
    {0x46,1,"ambient-air-temperature","degC",-40,215},
    {0x47,1,"absolute-throttle-position-b","%",0,100},
    {0x48,1,"absolute-throttle-position-c","%",0,100},
    {0x49,1,"accelerator-pedal-position-d","%",0,100},
    {0x4a,1,"accelerator-pedal-position-e","%",0,100},
    {0x4b,1,"accelerator-pedal-position-f","%",0,100},
    {0x4c,1,"commanded-throttle-actuator","%",0,100},
    {0x4d,2,"time-run-with-mil-on","min",0,65535},
    {0x4e,2,"time-since-dtc-clear","min",0,65535},
    {0x52,1,"ethanol-content","%",0,100},
    {0x53,2,"absolute-evap-vapor-pressure","kPa",0,327.675},
    {0x54,2,"evap-vapor-pressure-offset","Pa",-32767,32768},
    {0x55,1,"short-term-secondary-o2-fuel-trim-bank-1","%",-100,99.21875},
    {0x56,1,"long-term-secondary-o2-fuel-trim-bank-1","%",-100,99.21875},
    {0x57,1,"short-term-secondary-o2-fuel-trim-bank-2","%",-100,99.21875},
    {0x58,1,"long-term-secondary-o2-fuel-trim-bank-2","%",-100,99.21875},
    {0x59,2,"fuel-rail-pressure-absolute","kPa",0,655350},
    {0x5a,1,"relative-accelerator-pedal-position","%",0,100},
    {0x5b,1,"hybrid-battery-pack-remaining-life","%",0,100},
    {0x5c,1,"engine-oil-temperature","degC",-40,215},
    {0x5d,2,"fuel-injection-timing","deg",-210,301.9921875},
    {0x5e,2,"engine-fuel-rate","L/h",0,3276.75},
    {0x61,1,"driver-demand-engine-torque","%",-125,130},
    {0x62,1,"actual-engine-torque","%",-125,130},
    {0x63,2,"engine-reference-torque","Nm",0,65535},
    {0xa6,4,"odometer","km",0,429496729.5}
};
void catalogue_boundaries(){
    for(const auto& c:catalogue){
        assert(j1979_measurement_width(c.pid)==c.width);
        const bool trim=(c.pid>=6&&c.pid<=9)||(c.pid>=0x55&&c.pid<=0x58);
        for(const uint8_t mode:{uint8_t{1},uint8_t{2}}){
            const size_t prefix=mode==1?2:3;
            const uint8_t q[]{mode,c.pid,7};
            const auto n=prefix+c.width;
            for(const uint8_t fill:{uint8_t{0},uint8_t{255}}){
                std::array<uint8_t,8> r{};
                r.fill(fill);
                r[0]=static_cast<uint8_t>(mode+0x40);
                r[1]=c.pid;
                if(mode==2)r[2]=q[2];
                j1979_measurement m{};
                assert(j1979_measurement_decode(q,prefix,r.data(),n,&m));
                assert(m.pid==c.pid&&m.mode==mode&&m.frame==(mode==2?7:0));
                assert(std::strcmp(m.name,c.name)==0&&std::strcmp(m.unit,c.unit)==0);
                const bool needs_context=c.contextual||(mode==2&&trim);
                assert(m.context_required==needs_context&&m.interpreted!=needs_context);
                if(!needs_context){
                    const double expected=fill?c.high:c.low;
                    assert(std::abs(m.number-expected)<=1e-8*std::max(1.0,std::abs(expected)));
                }
                assert(!m.upper_trim_unverified);
                assert(!j1979_measurement_decode(q,prefix,r.data(),n-1,&m));
                if(!trim)assert(!j1979_measurement_decode(q,prefix,r.data(),n+1,&m));
                r[1]^=1;
                assert(!j1979_measurement_decode(q,prefix,r.data(),n,&m));
                r[1]^=1;
                if(mode==2){
                    r[2]^=1;
                    assert(!j1979_measurement_decode(q,prefix,r.data(),n,&m));
                }
            }
        }
    }
    const uint8_t q[]{1,0x32};
    for(const auto& [a,b,expected]:std::array<std::tuple<uint8_t,uint8_t,double>,4>{{
        {0x7f,0xff,8191.75},{0x80,0,-8192},{0xff,0xff,-0.25},{0,1,0.25}
    }}){
        const uint8_t r[]{0x41,0x32,a,b};
        measurement(q,2,r,4,"evap-vapor-pressure",expected);
    }
}
}
int main(void) {
    catalogue_boundaries();
    const uint8_t rpm_req[2]={1,0x0c},rpm[4]={0x41,0x0c,0x1a,0xf8};
    measurement(rpm_req,2,rpm,4,"engine-rpm",1726);
    const uint8_t speed_req[2]={1,0x0d},speed[3]={0x41,0x0d,42};
    measurement(speed_req,2,speed,3,"vehicle-speed",42);
    const uint8_t coolant_req[2]={1,5},coolant[3]={0x41,5,90};
    measurement(coolant_req,2,coolant,3,"coolant-temperature",50);
    const uint8_t freeze_req[3]={2,0x0c,0},freeze_rpm[5]={0x42,0x0c,0,0x1a,0xf8};
    measurement(freeze_req,3,freeze_rpm,5,"engine-rpm",1726);
    const uint8_t oil_req[2]={1,0x5c},oil[3]={0x41,0x5c,100};
    measurement(oil_req,2,oil,3,"engine-oil-temperature",60);
    const uint8_t pressure_req[2]={1,0x32},pressure[4]={0x41,0x32,0xff,0xfc};
    measurement(pressure_req,2,pressure,4,"evap-vapor-pressure",-1);
    const uint8_t odo_req[2]={1,0xa6},odo[6]={0x41,0xa6,0,1,0x86,0xa0};
    measurement(odo_req,2,odo,6,"odometer",10000);

    j1979_measurement m{};
    const uint8_t map_req[2]={1,0x0b},map[3]={0x41,0x0b,100};
    assert(j1979_measurement_decode(map_req,2,map,3,&m));
    assert(m.context_required && !m.interpreted);
    const uint8_t maf_req[2]={1,0x10},maf[4]={0x41,0x10,0x01,0x02};
    assert(j1979_measurement_decode(maf_req,2,maf,4,&m));
    assert(m.context_required && !m.interpreted);

    const uint8_t trim_req[2]={1,6},trim[4]={0x41,6,128,200};
    assert(j1979_measurement_decode(trim_req,2,trim,4,&m));
    assert(m.interpreted && m.upper_trim_unverified && m.number==0);
    // Port the four SAE J1979 secondary O2 trims already handled by the
    // historical Python projection. A second raw bank byte stays unverified
    // until the selected ECU's PID 1D layout is evaluated by j1979_context.
    constexpr const char* names[]{
        "short-term-secondary-o2-fuel-trim-bank-1",
        "long-term-secondary-o2-fuel-trim-bank-1",
        "short-term-secondary-o2-fuel-trim-bank-2",
        "long-term-secondary-o2-fuel-trim-bank-2"
    };
    for (unsigned n=0;n<4;++n) {
        const uint8_t pid=static_cast<uint8_t>(0x55+n);
        const uint8_t request[2]={1,pid};
        const uint8_t single[3]={0x41,pid,128};
        const uint8_t double_bank[4]={0x41,pid,128,144};
        assert(j1979_measurement_width(pid)==1);
        measurement(request,2,single,3,names[n],0);
        assert(j1979_measurement_decode(request,2,double_bank,4,&m));
        assert(m.interpreted && m.upper_trim_unverified && m.number==0);
        const uint8_t frozen_request[3]={2,pid,0};
        const uint8_t frozen_response[5]={0x42,pid,0,128,144};
        assert(j1979_measurement_decode(frozen_request,3,frozen_response,5,&m));
        assert(m.context_required && !m.interpreted && m.upper_trim_unverified);
        const uint8_t incorrect_response[3]={0x41,pid,128};
        assert(!j1979_measurement_decode(frozen_request,3,incorrect_response,3,&m));
    }

    const uint8_t freeze7_req[3]={2,0x0c,7},freeze7_rpm[5]={0x42,0x0c,7,0x1a,0xf8};
    measurement(freeze7_req,3,freeze7_rpm,5,"engine-rpm",1726);
    assert(j1979_measurement_decode(freeze7_req,3,freeze7_rpm,5,&m)&&m.frame==7);
    assert(!j1979_measurement_decode(freeze_req,3,freeze7_rpm,5,&m));
    const uint8_t frozen_trim_req[3]={2,6,7},frozen_trim[5]={0x42,6,7,128,200};
    assert(j1979_measurement_decode(frozen_trim_req,3,frozen_trim,5,&m));
    assert(m.context_required&&!m.interpreted);
    const uint8_t wrong_pid[4]={0x41,0x0d,0x1a,0xf8};
    assert(!j1979_measurement_decode(rpm_req,2,wrong_pid,4,&m));
    assert(!j1979_measurement_decode(rpm_req,2,rpm,3,&m));
    assert(!j1979_measurement_decode(freeze_req,3,freeze_rpm,4,&m));
    const uint8_t unknown_req[2]={1,0xc1},unknown[3]={0x41,0xc1,42};
    assert(!j1979_measurement_decode(unknown_req,2,unknown,3,&m));
    puts("Native C Mode01/02 numeric/unknown/config-sensitive projection: synthetic tests written");
    return 0;
}
