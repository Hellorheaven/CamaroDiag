#include "j1979_legacy_info.hpp"
#include "j1979_legacy_monitor.hpp"
#include "j1979_legacy_shape.hpp"
#include <algorithm>
#include <utility>
#include <cassert>
#include <cmath>
#include <sstream>
namespace {
using namespace cd::legacy;
std::vector<Data> fragments(unsigned kind,Data data){
    assert(data.size()%4==0);
    std::vector<Data> rows;
    for(size_t i=0;i<data.size();i+=4){
        Data row{0x49,static_cast<uint8_t>(kind),static_cast<uint8_t>(i/4+1)};
        row.insert(row.end(),data.begin()+i,data.begin()+i+4);rows.push_back(std::move(row));
    }
    return rows;
}
std::optional<Identification> info(unsigned kind,const Data& data){
    const auto rows=fragments(kind,data);
    return decode_identification(kind,static_cast<unsigned>(rows.size()),rows);
}
void monitor(){
    for(unsigned tid=1;tid<=255;++tid){
        if(tid%32==0)continue;
        for(unsigned mask:{1u,2u,4u,8u,16u,32u,64u,128u}){
            const Data q{5,static_cast<uint8_t>(tid),static_cast<uint8_t>(mask)};
            Data r{0x45,q[1],q[2],50};
            if(tid>4){r.push_back(10);r.push_back(100);}
            const auto m=decode_monitor(q,r);
            assert(m&&m->mode==5&&m->sensor_mask==mask&&m->value==50);
            // ISO 15031-5:2006 Annex C, table C.1: verify all defined
            // ranges independently, including gaps and reserved identifiers.
            double factor=0;
            std::string_view unit;
            if(tid<=4||(tid>=7&&tid<=8)){factor=.005;unit="V";}
            else if(tid>=5&&tid<=6){factor=.004;unit="s";}
            else if(tid<=10){factor=.04;unit="s";}
            else if(tid>=0x21&&tid<=0x2f){factor=.004;unit="s";}
            else if(tid>=0x30&&tid<=0x3f){factor=.04;unit="s";}
            else if(tid>=0x41&&tid<=0x4f){factor=.005;unit="V";}
            else if(tid>=0x50&&tid<=0x5f){factor=.05;unit="V";}
            else if(tid>=0x61&&tid<=0x6f){factor=.1;unit="Hz";}
            else if(tid>=0x70&&tid<=0x7f){factor=1.;unit="counts";}
            assert(bool(m->scaled)==(factor>0));
            if(m->scaled){
                const auto& s=*m->scaled;
                assert(s.unit==unit);
                if(tid>10)assert(s.name=="manufacturer-test");
                assert(std::abs(s.factor-factor)<1e-12);
                assert(s.relation==(tid<=4?"NOT_APPLICABLE":"WITHIN"));
                assert(m->value==50);
                if(tid<=4){assert(!m->minimum&&!m->maximum);}
                else{
                    assert(m->minimum==10&&m->maximum==100);
                    assert(std::abs(m->value*s.factor-50*factor)<1e-12);
                    assert(std::abs(*m->minimum*s.factor-10*factor)<1e-12);
                    assert(std::abs(*m->maximum*s.factor-100*factor)<1e-12);
                }
            }
            auto bad=r;bad[2]^=1;assert(!decode_monitor(q,bad));
            bad=r;bad.pop_back();assert(!decode_monitor(q,bad));
        }
    }
    const Data q{5,5,1};
    for(const auto& [limits,relation]:std::vector<std::pair<Data,std::string>>{
        {{5,10},"ABOVE"},{{100,110},"BELOW"},{{100,1},"INVERTED_LIMITS"},{{50,50},"WITHIN"}}){
        Data r{0x45,5,1,50};r.insert(r.end(),limits.begin(),limits.end());
        auto decoded=decode_monitor(q,r);assert(decoded&&decoded->scaled->relation==relation);
        std::ostringstream out;write_monitor(out,*decoded);
        assert(out.str().find("\"monitor_verdict\":null")!=std::string::npos);
    }
    for(unsigned component:{1u,127u,129u,255u}){
        const Data r{0x46,3,static_cast<uint8_t>(component),0xff,0xff,0,1};
        const auto decoded=decode_monitor(Data{6,3},r);
        assert(decoded&&decoded->value==65535&&decoded->limit==1&&!decoded->scaled);
        assert(decoded->encoded_relation=="ABOVE"&&decoded->limit_type==(component&128?"MINIMUM":"MAXIMUM"));
        std::ostringstream out;write_monitor(out,*decoded);
        assert(out.str().find("\"scaled\":null")!=std::string::npos);
    }
    // Historical Python Mode 05/06 malformed boundary vectors.
    for(const auto& [request,response]:std::vector<std::pair<Data,Data>>{
        {{5,1,1},{0x45,1,1,42,0,1}},
        {{5,5,1},{0x45,5,1,42}},
        {{5,1,3},{0x45,1,3,42}},
        {{5,1,1},{0x45,2,1,42}},
        {{5,0,1},{0x45,0,1,128,0,0}},
        {{6,1},{0x45,1,1,42}},
        {{6,1},{0x46,1,1,0,1,0,0,0,2}}
    })assert(!decode_monitor(request,response));
    assert(!decode_monitor(Data{5,1,3},Data{0x45,1,3,0}));
    assert(!decode_monitor(Data{6,0},Data{0x46,0,0,0,0,0,0}));
}
void monitor_batch(){
    const Data q{5,5,1};
    const Data first{0x45,5,1,20,10,30};
    const Data second{0x45,5,1,40,10,30};
    std::vector<Data> rows{first,second};
    auto decoded=decode_monitor_batch(q,rows);
    assert(decoded&&decoded->size()==2);
    assert((*decoded)[0].value==20&&(*decoded)[1].value==40);
    assert((*decoded)[0].scaled->relation=="WITHIN");
    assert((*decoded)[1].scaled->relation=="ABOVE");
    for(std::size_t i=0;i<rows.size();++i){
        auto invalid=rows;
        invalid[i][2]=2;
        assert(!decode_monitor_batch(q,invalid));
        invalid=rows;
        invalid[i].pop_back();
        assert(!decode_monitor_batch(q,invalid));
        invalid=rows;
        invalid[i].push_back(0);
        assert(!decode_monitor_batch(q,invalid));
    }
    rows.assign(128,first);
    assert(decode_monitor_batch(q,rows)->size()==128);
    rows.push_back(first);
    assert(!decode_monitor_batch(q,rows));
    rows.clear();
    assert(decode_monitor_batch(q,rows)->empty());
    for(const Data& bad:std::vector<Data>{{},{5},{5,0,1},{5,5,3},{5,5},{6,0},{6,5,1},{1,5}})
        assert(!decode_monitor_batch(bad,rows));
    const Data mode6{6,3};
    rows={{0x46,3,0x81,0,1,0,2},{0x46,3,1,0,2,0,1}};
    decoded=decode_monitor_batch(mode6,rows);
    assert(decoded&&decoded->size()==2);
    assert((*decoded)[0].limit_type=="MINIMUM"&&(*decoded)[1].limit_type=="MAXIMUM");
    assert(!(*decoded)[0].scaled&&!(*decoded)[1].scaled);
    rows[1][1]=4;
    assert(!decode_monitor_batch(mode6,rows));
}
void shape(){
    using S=ApplicationShape;
    assert(pid_shape(Data{1,12},Data{0x41,12,0x1f,0x40})==S::positive);
    assert(pid_shape(Data{1,12},Data{0x41,12,0x1f})==S::invalid);
    assert(pid_shape(Data{1,12},Data{0x41,13,0x1f,0x40})==S::invalid);
    assert(pid_shape(Data{1,12},Data{0x7f,1,0x12})==S::negative);
    assert(pid_shape(Data{1,12},Data{0x7f,1,0x78})==S::invalid);
    assert(pid_shape(Data{1,0},Data{0x41,0,0,0,0,0})==S::positive);
    assert(pid_shape(Data{1,224},Data{0x41,224,0,0,0,1})==S::invalid);
    assert(pid_shape(Data{1,6},Data{0x41,6,128,129})==S::positive);
    assert(pid_shape(Data{1,6},Data{0x41,6,1,2,3})==S::invalid);
    assert(pid_shape(Data{2,12,7},Data{0x42,12,7,0x1f,0x40})==S::positive);
    assert(pid_shape(Data{2,12,7},Data{0x42,12,0,0x1f,0x40})==S::invalid);
    assert(pid_shape(Data{2,12,7},Data{0x42,12,7,0x1f})==S::invalid);
    assert(pid_shape(Data{2,2,7},Data{0x42,2,7,0,0})==S::positive);
    // Legacy selected-source application projection also handles the four
    // secondary O2 trims as bounded data rather than unknown vendor bytes.
    for(unsigned i=0;i<4;++i){
        const auto pid=static_cast<std::uint8_t>(0x55+i);
        assert(pid_shape(Data{1,pid},Data{0x41,pid,128})==S::positive);
        assert(pid_shape(Data{1,pid},Data{0x41,pid,128,144})==S::positive);
        assert(pid_shape(Data{1,pid},Data{0x41,pid,128,144,7})==S::invalid);
        assert(pid_shape(Data{2,pid,0},Data{0x42,pid,0,128,144})==S::raw);
        assert(pid_shape(Data{2,pid,0},Data{0x42,pid,1,128,144})==S::invalid);
    }
    // Both classic CAN and ELM legacy PID admissions must reject an
    // inconsistent configuration rather than publishing unverified scaling.
    assert(pid_shape(Data{1,0x4f},Data{0x41,0x4f,0x24,1,2,3})==S::positive);
    assert(pid_shape(Data{1,0x50},Data{0x41,0x50,0x24,0,0,0})==S::positive);
    for(unsigned bad=1;bad<=3;++bad){
        Data malformed{0x41,0x50,0x24,0,0,0};
        malformed[2+bad]=1;
        assert(pid_shape(Data{1,0x50},malformed)==S::invalid);
    }
    assert(pid_shape(Data{1,0x50},Data{0x41,0x50,0x24,0,0})==S::invalid);
    assert(pid_shape(Data{1,0xef},Data{0x41,0xef,1})==S::raw);
    assert(pid_shape(Data{2,0xef,7},Data{0x42,0xef,7,1})==S::raw);
    assert(pid_shape(Data{4},Data{0x44})==S::invalid);
}
void identity(){
    constexpr std::string_view vin="1G1FA1RXXR0123456";
    Data data(3,0);data.insert(data.end(),vin.begin(),vin.end());
    auto v=info(2,data);assert(v&&v->values==std::vector<std::string>{std::string(vin)});
    data[0]=1;assert(!info(2,data));
    Data calid(32,0);
    const std::string a="CAL-A",b="CAL-B";
    std::copy(a.begin(),a.end(),calid.begin());std::copy(b.begin(),b.end(),calid.begin()+16);
    auto cal=info(4,calid);assert(cal&&cal->values==std::vector<std::string>({a,b}));
    calid[3]=0;assert(!info(4,calid));
    const auto cvn=info(6,{1,2,3,4,0xff,0,0,0});
    assert(cvn&&cvn->values==std::vector<std::string>({"01020304","FF000000"}));
    Data name(20,0);name[0]='E';name[1]='C';name[2]='M';name[4]='-';name[5]='A';
    auto ecu=info(10,name);assert(ecu&&ecu->values==std::vector<std::string>{"ECM-A"});
    name[4]=':';assert(!info(10,name));
    for(unsigned kind:{8u,11u}){
        for(unsigned len:{32u,kind==8?40u:36u}){
            Data raw(len,0);raw[1]=10;raw[3]=20;raw[5]=3;raw[7]=6;raw[9]=2;
            const auto ipt=info(kind,raw);
            assert(ipt&&ipt->counters&&ipt->counters->general_denominator==10&&ipt->counters->ignition_cycles==20);
            assert(ipt->counters->monitors[0].ratio_valid&&ipt->counters->monitors[0].ratio==0.5);
            assert(!ipt->counters->monitors[1].ratio_valid&&ipt->counters->counter_count==len/2);
        }
    }
    Data id(20,0);id[18]='X';id[19]='9';
    for(unsigned kind:{13u,15u}){
        const auto value=info(kind,id);assert(value&&value->values==std::vector<std::string>{"X9"});
        auto bad=id;bad[0]=1;assert(!info(kind,bad));
        auto rows=fragments(kind,id);rows[1][2]=1;assert(!decode_identification(kind,5,rows));
        rows=fragments(kind,id);rows.pop_back();assert(!decode_identification(kind,5,rows));
    }
    Data serial(20,0);
    std::copy_n("SER123",6,serial.begin()+14);
    const auto legacy_serial=info(13,serial);
    assert(legacy_serial&&legacy_serial->values==std::vector<std::string>{"SER123"});
    serial.back()=0;assert(!info(13,serial));
    Data counters(36,0);
    auto seq=fragments(11,counters);
    assert(decode_identification(11,9,seq));
    std::reverse(seq.begin(),seq.end());assert(!decode_identification(11,9,seq));
    seq=fragments(11,counters);seq[1]=seq[0];assert(!decode_identification(11,9,seq));
    seq=fragments(11,counters);seq[4][1]=8;assert(!decode_identification(11,9,seq));
    const auto unknown=info(16,{1,2,3,4});
    assert(unknown&&!unknown->interpreted&&unknown->values.empty());
}
}
int main(){monitor();monitor_batch();identity();shape();}
