#include "j1979_pid_availability.hpp"
#include "j1979_mode08_definition.hpp"
#include "native_json.hpp"
#include <cassert>
#include <stdexcept>
#include <string>
#include <vector>
using namespace cd::j1979::pid;
int main(){
    namespace control=cd::j1979::mode08;
    for(unsigned tid=0;tid<=255;++tid)
        assert(control::key(tid).has_value()==(tid==1||tid==2));
    for(unsigned tid=0;tid<=256;++tid)for(bool legacy:{false,true}){
        const auto request=control::request_payload(tid,legacy);
        if(tid!=1&&tid!=2){assert(!request);continue;}
        const std::vector<std::uint8_t> expected=legacy?
            std::vector<std::uint8_t>{8,static_cast<std::uint8_t>(tid),0,0,0,0,0}:
            std::vector<std::uint8_t>{8,static_cast<std::uint8_t>(tid)};
        assert(request&&*request==expected);
        auto response=expected;response[0]=0x48;
        assert(control::classify_exchange(expected,legacy,response).outcome=="ACKNOWLEDGED");
        assert(control::classify_exchange(expected,!legacy,response).reason=="INVALID_OR_INCOMPLETE_REQUEST");
        auto extra=expected;extra.push_back(0);
        assert(control::classify_exchange(extra,legacy,response).reason=="INVALID_OR_INCOMPLETE_REQUEST");
        auto wrong=expected;wrong[0]=9;
        assert(control::classify_exchange(wrong,legacy,response).reason=="INVALID_OR_INCOMPLETE_REQUEST");
        if(legacy){
            auto filler=expected;filler[6]=1;
            assert(control::classify_exchange(filler,true,response).reason=="INVALID_OR_INCOMPLETE_REQUEST");
        }
    }
    for(std::uint8_t tid:{1,2}){
        auto reply=[&](bool legacy,std::vector<std::uint8_t> bytes){return control::classify(tid,legacy,bytes);};
        assert(reply(false,{0x48,tid}).outcome=="ACKNOWLEDGED");
        assert(reply(true,{0x48,tid,0,0,0,0,0}).outcome=="ACKNOWLEDGED");
        assert(reply(false,{0x7F,8,0x22}).reason=="NRC_22");
        assert(reply(true,{0x48,tid,0x9A,0,0,0,0}).reason=="LEGACY_DATA_A_9A");
        for(bool legacy:{false,true}){
            assert(reply(legacy,{0x7F,8,0x78}).outcome=="UNCERTAIN");
            assert(reply(legacy,{0x7F,9,0x22}).outcome=="UNCERTAIN");
            assert(reply(legacy,{}).outcome=="UNCERTAIN");
        }
        assert(reply(false,{0x48,static_cast<std::uint8_t>(3-tid)}).outcome=="UNCERTAIN");
        assert(reply(false,{0x48,tid,0}).outcome=="UNCERTAIN");
        assert(reply(true,{0x48,tid,0,0,1,0,0}).outcome=="UNCERTAIN");
        assert(reply(true,{0x48,tid}).outcome=="UNCERTAIN");
        assert(!allows_bitmap(std::vector<std::uint8_t>{8,tid},8,0));
    }
    assert(control::classify(3,false,std::vector<std::uint8_t>{0x48,3}).outcome=="UNCERTAIN");
    const std::vector<std::uint8_t> q08{8,0},q51{1,0x51},q8b{1,0x8b},q0d{1,0x0d},q0c{1,0x0c};
    const std::vector<std::uint8_t> r08{0x48,0,0x40,0,0,0},r51{0x41,0x51,4},r8b{0x41,0x8b,3,2,0,0,0,0,0},
        r0d{0x41,0x0d,0},r0c{0x41,0x0c,0x0c,0x80};
    const std::vector<control::DpfObservation> baseline{{q08,r08,true},{q51,r51,true},{q8b,r8b,true},{q0d,r0d,true},{q0c,r0c,true}};
    const auto assessment=control::assess_dpf(baseline);
    assert(assessment.support=="ADVERTISED"&&assessment.fuel_type==4&&assessment.regeneration=="NOT_IN_PROGRESS"&&
        assessment.regeneration_type=="ACTIVE"&&assessment.speed_kmh==0&&assessment.rpm==800&&
        assessment.reason()=="OEM_CONDITIONS_REQUIRED"&&!assessment.activation_authorized());
    const std::vector<std::uint8_t> q7a{1,0x7a},q7c{1,0x7c},q98{1,0x98};
    const std::vector<std::uint8_t> r7a{0x41,0x7a,1,0xff,0x9c,0,0,0,0},
        r7c{0x41,0x7c,1,1,0xf4,0,0,0,0,0,0},r98{0x41,0x98,1,1,0xf4,0,0,0,0,0,0},
        stats{0x41,0x8b,0x70,0,255,1,44,0,100};
    const std::vector<control::DpfObservation> thermal{{q7a,r7a,true},{q7c,r7c,true},{q98,r98,true},{q8b,stats,true}};
    const auto thermal_report=control::assess_dpf(thermal);
    assert(thermal_report.measurements.size()==6&&!thermal_report.activation_authorized());
    const auto& signals=thermal_report.measurements;
    assert(signals[0].pid==0x7a&&signals[0].signal.name=="dpf-bank-1-delta"&&signals[0].signal.number==-1);
    assert(signals[1].pid==0x7c&&signals[1].signal.number==10);
    assert(signals[2].signal.name=="dpf-regeneration-trigger"&&signals[2].signal.number==100);
    assert(signals[3].signal.number==300&&signals[4].signal.number==100);
    assert(signals[5].signal.name=="egt-bank-1-sensor-5"&&signals[5].signal.number==10);
    assert(thermal_report.regeneration=="UNVERIFIED");
    const std::vector<control::DpfObservation> duplicate_pressure{{q7a,r7a,true},{q7a,r7a,true}};
    assert(control::assess_dpf(duplicate_pressure).measurements.empty());
    const std::vector<control::DpfObservation> failed_pressure{{q7a,r7a,false}};
    assert(control::assess_dpf(failed_pressure).measurements.empty());
    auto altered=baseline;altered.push_back(baseline[0]);
    assert(control::assess_dpf(altered).reason()=="TID_02_UNVERIFIED");
    altered=baseline;altered.push_back(baseline[2]);
    assert(control::assess_dpf(altered).reason()=="OPERATING_EVIDENCE_INCOMPLETE");
    altered=baseline;altered.back().accepted=false;
    assert(control::assess_dpf(altered).reason()=="OPERATING_EVIDENCE_INCOMPLETE");
    auto data=r8b;
    for(unsigned a=0;a<256;++a)for(unsigned b=0;b<256;++b){
        data[2]=static_cast<std::uint8_t>(a);data[3]=static_cast<std::uint8_t>(b);
        altered=baseline;altered[2].response=data;
        const auto r=control::assess_dpf(altered);
        const bool valid=!(a&0x80)&&!(b&0xf0);
        assert(r.regeneration==(!valid||!(a&1)?"UNVERIFIED":b&1?"IN_PROGRESS":"NOT_IN_PROGRESS"));
        assert(r.regeneration_type==(!valid||!(a&2)?"UNVERIFIED":b&2?"ACTIVE":"PASSIVE"));
        assert(!r.activation_authorized());
    }
    data=r8b;data[3]=1;altered=baseline;altered[2].response=data;
    assert(control::assess_dpf(altered).reason()=="REGENERATION_ALREADY_IN_PROGRESS");
    auto other=r08;other[2]=0x80;altered=baseline;altered[0].response=other;
    assert(control::assess_dpf(altered).reason()=="TID_02_NOT_ADVERTISED");
    const std::vector<std::uint8_t> qlegacy{8,0,0,0,0,0,0};
    std::vector<std::uint8_t> rlegacy{0x48,0,0,0x40,0,0,0};
    const std::vector<control::DpfObservation> legacy{{qlegacy,rlegacy,true}};
    assert(control::assess_dpf(legacy,true).support=="ADVERTISED"&&control::assess_dpf(legacy).support=="UNVERIFIED");
    rlegacy[2]=1;
    assert(control::assess_dpf(legacy,true).support=="UNVERIFIED");
    unsigned calls=0;
    std::uint64_t clock=100;
    bool current=true;
    const Scope scope{0x7e0,0x7e8,500000,"SOCKETCAN_PHYSICAL_LINK","SocketCAN:can0"};
    auto exchange=[&](std::span<const std::uint8_t> tx,std::vector<std::uint8_t>& rx,unsigned limit){
        assert(tx.size()==3&&tx[0]==2&&tx[2]==7&&limit>0);
        assert(tx[1]==calls*32);
        rx={0x42,tx[1],7,0x80,0,0,static_cast<std::uint8_t>(calls==0)};
        ++calls;++clock;return 0;
    };
    const auto inv=discover(exchange,[&]{return current;},[&]{return clock;},1000,2,7);
    assert(calls==2&&inv.supported==std::vector<std::uint8_t>({1,32,33}));
    const auto raw=encode(inv,scope);
    const auto proof=cd::json::parse(review(raw));
    assert(proof.at("mode").unsigned_integer()==2&&proof.at("freeze_frame").unsigned_integer()==7);
    assert(proof.at("source_sha256").string().size()==64&&proof.at("supported_pids").array().size()==3);
    assert(!proof.at("authenticity_verified").boolean());
    auto reject=[](auto operation){bool failed=false;try{operation();}catch(const std::exception&){failed=true;}assert(failed);};
    auto tamper=[&](std::string from,std::string to){
        auto s=raw;const auto pos=s.find(from);assert(pos!=std::string::npos);s.replace(pos,from.size(),to);
        reject([&]{(void)review(s);});
    };
    tamper("\"freeze_frame\":7","\"freeze_frame\":8");
    tamper("42200780000000","42200880000000");
    tamper("\"supported_pids\":[1,32,33]","\"supported_pids\":[1,32,34]");
    tamper("\"physical_vehicle_verified\":false","\"physical_vehicle_verified\":true");
    tamper("\"ecu_rx_can_id\":2024","\"ecu_rx_can_id\":2025");
    tamper("\"page_count\":2","\"page_count\":1");
    tamper("\"page_count\":2","\"page_count\":2,\"page_count\":2");
    tamper("42000780000001","42000780000000");
    auto wrong=scope;wrong.adapter="SocketCAN:bad/name";reject([&]{(void)encode(inv,wrong);});
    wrong=scope;wrong.source="ELM327_PHYSICAL_CAN_LINK";wrong.adapter="ELM327:profile=7";
    reject([&]{(void)encode(inv,wrong);});
    const auto q0=request(8,0,0),q20=request(8,32,0);
    const auto p0=decode(q0,std::vector<std::uint8_t>{0x48,0,0x80,0,0,1});
    const auto p20=decode(q20,std::vector<std::uint8_t>{0x48,32,0x40,0,0,0});
    const Inventory controls{8,0,{p0,p20},{1,32,34}};
    const auto controlRaw=encode(controls,scope);
    const auto controlProof=cd::json::parse(review(controlRaw));
    assert(controlProof.at("schema").string()=="camarodiag-j1979-mode08-availability-review-v1");
    assert(controlProof.at("supported_tests").array().size()==2);
    assert(controlProof.at("supported_tests").array()[1].unsigned_integer()==34);
    assert(!controlProof.at("permits_programming").boolean());
    assert(allows_bitmap(q0,8,0));
    assert(!allows_bitmap(std::vector<std::uint8_t>{8,1},8,0));
    assert(!allows_bitmap(std::vector<std::uint8_t>{8,0,0},8,0));
    reject([&]{(void)request(8,1,0);});
    const auto tx=request(1,0xe0,0);
    reject([&]{(void)decode(tx,std::vector<std::uint8_t>{0x41,0xe0,0,0,0,1});});
    reject([&]{(void)request(1,0,1);});
    reject([&]{(void)request(2,0,256);});
    calls=0;current=true;
    reject([&]{(void)discover([&](auto,std::vector<std::uint8_t>& rx,unsigned){rx={0x41,0,0,0,0,0};current=false;return 0;},
        [&]{return current;},[&]{return clock;},1000,1,0);});
    current=true;
    reject([&]{(void)discover([&](auto,std::vector<std::uint8_t>& rx,unsigned limit){rx={0x41,0,0,0,0,0};clock+=limit;return 0;},
        [&]{return current;},[&]{return clock;},1000,1,0);});
    for(unsigned mode:{1u,2u,8u})for(bool regressed:{false,true}){
        calls=0;clock=100;current=true;
        unsigned reads=0;
        auto final_clock=[&]()->std::uint64_t{
            if(++reads==4)return regressed?99u:1100u;
            return clock;
        };
        auto one=[&](std::span<const std::uint8_t> req,
            std::vector<std::uint8_t>& rx,unsigned)->int{
            assert(req[0]==mode&&req[1]==0);++calls;++clock;
            rx={static_cast<std::uint8_t>(mode+0x40),0};
            if(mode==2)rx.push_back(7);
            rx.insert(rx.end(),{0x80,0,0,0});
            return 0;
        };
        reject([&]{(void)discover(one,[&]{return current;},final_clock,1000,mode,mode==2?7:0);});
        assert(calls==1&&reads==4);
    }
    return 0;
}
