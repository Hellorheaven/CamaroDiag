// Native C++20 Mode 09 regression fixture.
#include "j1979_vehicle_info.h"
#include <assert.h>
#include <stdio.h>
#include <cstring>
#include <array>
#include <span>
#include <string>
#include <vector>
#include <tuple>
#include <algorithm>

namespace {
using cd::j1979::basic_vehicle_info;
using cd::j1979::IdentificationScope;
std::vector<std::uint8_t> response(unsigned kind,unsigned count,std::string_view raw){
    std::vector<std::uint8_t> data{0x49,static_cast<std::uint8_t>(kind),static_cast<std::uint8_t>(count)};
    data.insert(data.end(),raw.begin(),raw.end());
    return data;
}
void basic_identification(){
    const auto vin=response(2,1,"1G1FA1RXXR0123456");
    assert(basic_vehicle_info(2,vin)->front()=="1G1FA1RXXR0123456");
    assert(!basic_vehicle_info(4,vin));
    auto invalid=vin;invalid.back()='Q';
    assert(!basic_vehicle_info(2,invalid));
    invalid=vin;invalid[2]=2;
    assert(!basic_vehicle_info(2,invalid));
    const std::string a=std::string("CAL-A")+std::string(11,'\0');
    const std::string b=std::string("CAL-B")+std::string(11,'\0');
    const auto cal=response(4,2,a+b);
    assert((basic_vehicle_info(4,cal)==std::vector<std::string>{"CAL-A","CAL-B"}));
    invalid=cal;invalid[20]=0;
    assert(!basic_vehicle_info(4,invalid));
    invalid=cal;invalid.pop_back();
    assert(!basic_vehicle_info(4,invalid));
    std::string many;
    for(unsigned i=0;i<17;++i)many+=a;
    const auto archived=response(4,17,many);
    assert(!basic_vehicle_info(4,archived));
    assert(basic_vehicle_info(4,archived,IdentificationScope::historical)->size()==17);
    assert(basic_vehicle_info(4,archived,IdentificationScope::selected)->size()==17);
    auto maximum=response(4,255,std::string(4080,'A'));
    assert(basic_vehicle_info(4,maximum,IdentificationScope::selected)->size()==255);
    std::fill(maximum.end()-16,maximum.end(),' ');
    assert(basic_vehicle_info(4,maximum,IdentificationScope::historical)->size()==255);
    assert(!basic_vehicle_info(4,maximum,IdentificationScope::selected));
    maximum[maximum.size()-16]='X';
    assert(basic_vehicle_info(4,maximum,IdentificationScope::selected)->size()==255);
    const auto cvn=response(6,2,std::string("\x00\x01\xFE\xFF\x12\x34\x56\x78",8));
    assert((basic_vehicle_info(6,cvn)==std::vector<std::string>{"0001FEFF","12345678"}));
    const auto archived_cvn=response(6,65,std::string(260,'\0'));
    assert(!basic_vehicle_info(6,archived_cvn));
    assert(basic_vehicle_info(6,archived_cvn,IdentificationScope::historical)->size()==65);
    assert(basic_vehicle_info(6,archived_cvn,IdentificationScope::selected)->size()==65);
    assert(basic_vehicle_info(6,response(6,255,std::string(1020,'\0')),
        IdentificationScope::selected)->size()==255);
    const auto name=response(10,1,std::string("ECM1-Powertrain")+std::string(5,'\0'));
    assert(basic_vehicle_info(10,name)->front()=="ECM1-Powertrain");
    const auto empty_description=response(10,1,"ECM1-"+std::string(15,' '));
    const auto empty_acronym=response(10,1,"    -"+std::string(15,'A'));
    for(const auto& blank:{empty_description,empty_acronym}){
        assert(basic_vehicle_info(10,blank,IdentificationScope::historical));
        assert(!basic_vehicle_info(10,blank,IdentificationScope::selected));
    }
    assert(basic_vehicle_info(10,name,IdentificationScope::selected)->front()=="ECM1-Powertrain");
    for(unsigned type:{13u,15u}){
        const auto blank=response(type,1,std::string(17,' '));
        assert(cd::j1979::extended_vehicle_info_shape(type,blank));
        assert(!cd::j1979::identity_fields_nonblank(type,blank));
        assert(cd::j1979::identity_fields_nonblank(type,response(type,1,"X"+std::string(16,' '))));
        assert(!cd::j1979::identity_fields_nonblank(type,std::span(blank).first(19)));
    }
    invalid=name;invalid[7]='/';
    assert(!basic_vehicle_info(10,invalid));
    assert(!basic_vehicle_info(6,response(6,0,"")));
    assert(!basic_vehicle_info(0,response(0,1,"ABCD")));
}
}
int main(void) {
    basic_identification();
    for(const auto &[kind,body,value]:std::array<std::tuple<unsigned,std::string,std::string>,4>{
        std::tuple{0x10u,std::string(1,'\x02'),std::string("2")},
        std::tuple{0x11u,std::string("GTR_001.002"),std::string("GTR_001.002")},
        std::tuple{0x12u,std::string("\x09\x56",2),std::string("2390")},
        std::tuple{0x12u,std::string("\xff\xff",2),std::string("65535")}}){
        auto pdu=response(kind,1,body);j1979_vehicle_info decoded{};
        assert(j1979_vehicle_info_decode(kind,pdu.data(),pdu.size(),&decoded));
        assert(decoded.printable_text&&value==decoded.text);
        assert(!j1979_vehicle_info_decode(kind,pdu.data(),pdu.size()-1,&decoded));
        pdu.push_back(0);
        assert(!j1979_vehicle_info_decode(kind,pdu.data(),pdu.size(),&decoded));
        pdu.pop_back();pdu[2]=2;
        assert(!j1979_vehicle_info_decode(kind,pdu.data(),pdu.size(),&decoded));
    }
    /* Explicit 16-counter spark IPT vector, correlated to physical CAN.
     * Numeric ratios do not imply regulatory monitor completion.
     */
    uint8_t spark[35]={0x49,8,16};
    spark[4]=10;spark[6]=20;
    spark[8]=3;spark[10]=6; /* first ratio = 1/2 */
    spark[12]=2;spark[14]=0; /* missing denominator */
    j1979_vehicle_info info{};
    assert(j1979_vehicle_info_decode(8,spark,sizeof(spark),&info));
    assert(info.counter_vector && info.counter_count==16);
    assert(info.general_denominator==10 && info.ignition_cycles==20);
    assert(info.monitor_count==7);
    assert(!strcmp(info.monitors[0].name,"catalyst-bank-1"));
    assert(info.monitors[0].ratio_valid && info.monitors[0].ratio==0.5);
    assert(!info.monitors[1].ratio_valid);
    spark[3]=0xff;spark[4]=0xff;spark[5]=0x9c;spark[6]=0x40;
    spark[8]=12;
    assert(j1979_vehicle_info_decode(8,spark,sizeof(spark),&info));
    assert(info.general_denominator==65535&&info.ignition_cycles==40000);
    assert(info.monitors[0].ratio_valid&&info.monitors[0].ratio==2.0);
    assert(!info.monitors[1].ratio_valid);

    uint8_t extended_spark[43]={0x49,8,20};
    assert(j1979_vehicle_info_decode(8,extended_spark,
                                     sizeof(extended_spark),&info));
    assert(info.monitor_count==9);
    assert(!strcmp(info.monitors[8].name,"secondary-oxygen-bank-2"));

    uint8_t modern_spark[59]={0x49,8,28};
    const uint8_t additions[]={0,21,0,22,0,23,0,24,0,25,0,26,255,255,0,0};
    memcpy(modern_spark+43,additions,sizeof additions);
    assert(j1979_vehicle_info_decode(8,modern_spark,sizeof modern_spark,&info));
    assert(info.counter_count==28&&info.monitor_count==13);
    assert(!strcmp(info.monitors[9].name,"afr-imbalance-bank-1")&&info.monitors[9].numerator==21);
    assert(!strcmp(info.monitors[10].name,"afr-imbalance-bank-2")&&info.monitors[10].denominator==24);
    assert(!strcmp(info.monitors[11].name,"particulate-filter-bank-1")&&info.monitors[11].numerator==25);
    assert(!strcmp(info.monitors[12].name,"particulate-filter-bank-2")&&info.monitors[12].numerator==65535&&!info.monitors[12].ratio_valid);
    assert(!j1979_vehicle_info_decode(8,modern_spark,sizeof modern_spark-1,&info));
    modern_spark[2]=27;
    assert(!j1979_vehicle_info_decode(8,modern_spark,sizeof modern_spark,&info));

    uint8_t diesel[39]={0x49,11,18};
    assert(j1979_vehicle_info_decode(11,diesel,sizeof(diesel),&info));
    assert(info.monitor_count==8);
    assert(!strcmp(info.monitors[7].name,"fuel-system"));
    assert(!strcmp(info.monitors[0].name,"nmhc-catalyst"));
    std::array<uint8_t,43> invalid{0x49,8,18};
    assert(!j1979_vehicle_info_decode(8,invalid.data(),39,&info));
    invalid[1]=11;invalid[2]=20;
    assert(!j1979_vehicle_info_decode(11,invalid.data(),43,&info));
    invalid[2]=15;
    assert(!j1979_vehicle_info_decode(11,invalid.data(),33,&info));
    invalid[1]=8;invalid[2]=2;
    assert(!j1979_vehicle_info_decode(8,invalid.data(),7,&info));

    uint8_t text[20]={0x49,13,1};
    memcpy(text+5,"ECU-CAMARO-ENG1",15);
    assert(j1979_vehicle_info_decode(13,text,sizeof(text),&info));
    assert(info.printable_text && !strcmp(info.text,"ECU-CAMARO-ENG1"));
    text[10]=0;
    assert(!j1979_vehicle_info_decode(13,text,sizeof(text),&info));
    text[10]='A';text[2]=2;
    assert(!j1979_vehicle_info_decode(13,text,sizeof(text),&info));
    text[2]=1;text[1]=15;
    assert(j1979_vehicle_info_decode(15,text,sizeof(text),&info));

    assert(!j1979_vehicle_info_decode(8,spark,sizeof(spark)-2,&info));
    assert(!j1979_vehicle_info_decode(9,spark,sizeof(spark),&info));
    assert(!j1979_vehicle_info_decode(13,text,sizeof(text)-1,&info));
    assert(!j1979_vehicle_info_decode(13,NULL,sizeof(text),&info));
    std::array<uint8_t,21> serial{0x49,13,1};
    memcpy(serial.data()+14,"SER123",6);
    assert(j1979_vehicle_info_decode(13,serial.data(),20,&info)&&!strcmp(info.text,"SER123"));
    assert(!j1979_vehicle_info_decode(13,serial.data(),21,&info));
    serial[19]=0;
    assert(!j1979_vehicle_info_decode(13,serial.data(),20,&info));
    puts("Mode09 native IPT counters and fixed-width identification: synthetic tests written");
    return 0;
}
