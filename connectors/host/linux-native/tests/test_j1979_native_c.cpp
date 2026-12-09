#include "j1979_policy.h"
#include <assert.h>
#include <stdio.h>
#include <string.h>

namespace {
void support_catalogue(){
    using cd::j1979::support_page;
    using cd::j1979::freeze_trigger;
    using cd::j1979::valid_can_dtcs;
    for(unsigned mode:{1u,2u,6u,8u,9u}){
        for(unsigned base=0;base<=0xe0;base+=32){
            const std::array<std::uint8_t,3> q{
                static_cast<std::uint8_t>(mode),static_cast<std::uint8_t>(base),0x07};
            const unsigned prefix=mode==2?3u:2u;
            const auto req=std::span(q).first(prefix);
            for(unsigned bit=0;bit<32;++bit){
                std::array<std::uint8_t,7> r{};
                r[0]=static_cast<std::uint8_t>(mode+0x40);
                r[1]=q[1];
                if(mode==2)r[2]=q[2];
                r[prefix+bit/8]=static_cast<std::uint8_t>(0x80u>>(bit%8));
                const auto res=std::span(r).first(prefix+4);
                const auto page=support_page(req,res);
                if(bit==31&&base==0xe0){assert(!page);continue;}
                assert(page&&page->mode==mode&&page->base==base);
                assert(page->frame==(mode==2?7u:0u));
                assert(page->next==(bit==31));
                assert(page->count==(bit==31?0u:1u));
                if(bit!=31)assert(page->ids[0]==base+bit+1);
                assert(!support_page(req,res.first(res.size()-1)));
                r[1]^=1;assert(!support_page(req,res));r[1]^=1;
                if(mode==2){r[2]^=1;assert(!support_page(req,res));}
            }
        }
    }
    for(unsigned frame:{0u,1u,255u}){
        const std::array<std::uint8_t,3> q{2,2,static_cast<std::uint8_t>(frame)};
        std::array<std::uint8_t,5> r{0x42,2,q[2],0,0};
        assert(freeze_trigger(q,r)&&!freeze_trigger(q,r)->present);
        r[3]=3;r[4]=1;
        assert(freeze_trigger(q,r)&&freeze_trigger(q,r)->present);
        assert(strcmp(freeze_trigger(q,r)->code.data(),"P0301")==0);
        r[2]^=1;assert(!freeze_trigger(q,r));
        r[2]^=1;assert(!freeze_trigger(q,std::span(r).first(4)));
    }
    for(unsigned mode:{3u,7u,10u}){
        std::array<std::uint8_t,6> r{static_cast<std::uint8_t>(mode+0x40),2,3,1,0x42,7};
        assert(valid_can_dtcs(mode,r));
        assert(!valid_can_dtcs(mode,std::span(r).first(5)));
        r[4]=r[5]=0;assert(!valid_can_dtcs(mode,r));
        const std::array<std::uint8_t,2> empty{static_cast<std::uint8_t>(mode+0x40),0};
        assert(valid_can_dtcs(mode,empty));
        assert(!valid_can_dtcs(4,empty));
    }
}
}
int main(void) {
    support_catalogue();
    assert(cd_j1979_native_physical_pair(0x7e0,0x7e8,false));
    assert(cd_j1979_native_physical_pair(0x7e7,0x7ef,false));
    assert(cd_j1979_native_physical_pair(0x18da10f1,0x18daf110,true));
    assert(!cd_j1979_native_physical_pair(0x7df,0x7e8,false));
    assert(!cd_j1979_native_physical_pair(0x7e0,0x7e9,false));
    assert(!cd_j1979_native_physical_pair(0x18dafff1,0x18daf1ff,true));
    assert(!cd_j1979_native_physical_pair(0x18daf0f1,0x18daf1f0,true));
    assert(!cd_j1979_native_physical_pair(0x7e0,0x7e8,true));
    assert(cd_j1979_native_vin("1G1FA1RXXR0123456",17));
    assert(!cd_j1979_native_vin("1G1FA1RXXR0123456",16));
    assert(!cd_j1979_native_vin("1G1FA1RXXR012345I",17));
    assert(!cd_j1979_native_vin("1G1FA1RXXR012345O",17));
    assert(!cd_j1979_native_vin("1G1FA1RXXR012345Q",17));
    const uint8_t vin_req[2]={9,2},live_req[2]={1,0x0c};
    const uint8_t bitmap_req[2]={1,0},freeze_req[3]={2,2,0};
    const uint8_t dtc_req[1]={3},clear_req[1]={4};
    const uint8_t actuator_req[2]={8,1},read_control_bitmap[2]={8,0};
    assert(cd_j1979_native_read_only(vin_req,2));
    assert(cd_j1979_native_read_only(freeze_req,3));
    assert(cd_j1979_native_read_only(read_control_bitmap,2));
    assert(!cd_j1979_native_read_only(clear_req,1));
    assert(!cd_j1979_native_read_only(actuator_req,2));
    uint8_t vin[20]={0x49,2,1};
    memcpy(vin+3,"1G1FA1RXXR0123456",17);
    assert(cd_j1979_native_classify(vin_req,2,vin,sizeof(vin)) ==
           CD_J1979_NATIVE_VIN);
    vin[3]='Q';
    assert(cd_j1979_native_classify(vin_req,2,vin,sizeof(vin)) ==
           CD_J1979_NATIVE_INVALID);
    // Same strict Mode 09 data rules as Kotlin and C# offline decoders.
    // Padded labels cannot contain embedded NULs and CVN counts are exact.
    const uint8_t calid_req[2]={9,4},cvn_req[2]={9,6},name_req[2]={9,10};
    uint8_t calid[19]={0x49,4,1};
    memcpy(calid+3,"CALID123",8);
    assert(cd_j1979_native_classify(calid_req,2,calid,sizeof(calid)) ==
           CD_J1979_NATIVE_RAW);
    calid[6]=0;
    assert(cd_j1979_native_classify(calid_req,2,calid,sizeof(calid)) ==
           CD_J1979_NATIVE_INVALID);
    calid[6]='I';
    calid[2]=0;
    assert(cd_j1979_native_classify(calid_req,2,calid,sizeof(calid)) ==
           CD_J1979_NATIVE_INVALID);
    const uint8_t cvn[7]={0x49,6,1,0x01,0x23,0x45,0x67};
    assert(cd_j1979_native_classify(cvn_req,2,cvn,sizeof(cvn)) ==
           CD_J1979_NATIVE_RAW);
    assert(cd_j1979_native_classify(cvn_req,2,cvn,sizeof(cvn)-1) ==
           CD_J1979_NATIVE_INVALID);
    uint8_t name[23]={0x49,10,1};
    memcpy(name+3,"ECM1-",5);
    memcpy(name+8,"Powertrain",10);
    assert(cd_j1979_native_classify(name_req,2,name,sizeof(name)) ==
           CD_J1979_NATIVE_RAW);
    name[7]='/';
    assert(cd_j1979_native_classify(name_req,2,name,sizeof(name)) ==
           CD_J1979_NATIVE_INVALID);
    name[7]='-';
    name[10]=0;
    assert(cd_j1979_native_classify(name_req,2,name,sizeof(name)) ==
           CD_J1979_NATIVE_INVALID);
    // Every extended Mode 09 admission must match the typed decoder contract.
    for(unsigned type:{8u,11u,13u,15u,16u,17u,18u}){
        uint8_t q[]={9,static_cast<uint8_t>(type)};
        uint8_t r[44]={0x49,static_cast<uint8_t>(type)};
        unsigned n=0;
        if(type==8||type==11){r[2]=16;n=35;}
        else if(type==13||type==15){r[2]=1;r[19]='X';n=20;}
        else if(type==16){r[2]=1;n=4;}
        else if(type==18){r[2]=1;n=5;}
        else{r[2]=1;memcpy(r+3,"GTR_123.456",11);n=14;}
        assert(cd_j1979_native_classify(q,2,r,n)==CD_J1979_NATIVE_RAW);
        assert(cd_j1979_native_classify(q,2,r,n-1)==CD_J1979_NATIVE_INVALID);
        assert(cd_j1979_native_classify(q,2,r,n+1)==CD_J1979_NATIVE_INVALID);
        r[2]=0;
        assert(cd_j1979_native_classify(q,2,r,n)==CD_J1979_NATIVE_INVALID);
    }
    const uint8_t gtr_q[]={9,0x11};
    uint8_t gtr[]={0x49,0x11,1,'G','T','R','_','1','2','3','.','4','5','6'};
    for(unsigned i=7;i<14;++i){
        if(i==10)continue;
        const auto saved=gtr[i];gtr[i]='X';
        assert(cd_j1979_native_classify(gtr_q,2,gtr,sizeof(gtr))==CD_J1979_NATIVE_INVALID);
        gtr[i]=saved;
    }
    const uint8_t unknown_q[]={9,0x13},unknown_r[]={0x49,0x13,0xff};
    assert(cd_j1979_native_classify(unknown_q,2,unknown_r,sizeof(unknown_r))==CD_J1979_NATIVE_RAW);
    const uint8_t rpm[4]={0x41,0x0c,0x12,0x34};
    const uint8_t wrong_pid[4]={0x41,0x0d,0x12,0x34};
    assert(cd_j1979_native_classify(live_req,2,rpm,sizeof(rpm)) ==
           CD_J1979_NATIVE_RAW);
    assert(cd_j1979_native_classify(live_req,2,wrong_pid,sizeof(wrong_pid)) ==
           CD_J1979_NATIVE_INVALID);
    const uint8_t nrc[3]={0x7f,1,0x11},pending[3]={0x7f,1,0x78};
    assert(cd_j1979_native_classify(live_req,2,nrc,sizeof(nrc)) ==
           CD_J1979_NATIVE_NEGATIVE);
    assert(cd_j1979_native_classify(live_req,2,pending,sizeof(pending)) ==
           CD_J1979_NATIVE_PENDING);
    const uint8_t bitmap[6]={0x41,0,0,0x10,0,0};
    assert(cd_j1979_native_classify(bitmap_req,2,bitmap,sizeof(bitmap)) ==
           CD_J1979_NATIVE_BITMAP);
    const uint8_t freeze[5]={0x42,2,0,0x01,0x01};
    assert(cd_j1979_native_classify(freeze_req,3,freeze,sizeof(freeze)) ==
           CD_J1979_NATIVE_RAW);
    const uint8_t dtc[4]={0x43,1,0x03,0x01},no_dtc[2]={0x43,0};
    assert(cd_j1979_native_classify(dtc_req,1,dtc,sizeof(dtc)) ==
           CD_J1979_NATIVE_DTC);
    assert(cd_j1979_native_classify(dtc_req,1,no_dtc,sizeof(no_dtc)) ==
           CD_J1979_NATIVE_DTC);
    uint8_t dtc_code[2]={0x03,0x01};char code[6]{};
    assert(cd_j1979_native_dtc_code(dtc_code,code));
    assert(!strcmp(code,"P0301"));
    dtc_code[0]=0x42;dtc_code[1]=0x07;
    assert(cd_j1979_native_dtc_code(dtc_code,code));
    assert(!strcmp(code,"C0207"));
    const uint8_t bad_dtc[4]={0x43,1,0,0};
    assert(cd_j1979_native_classify(dtc_req,1,bad_dtc,sizeof(bad_dtc)) ==
           CD_J1979_NATIVE_INVALID);
    const uint8_t bad_count[4]={0x43,0,0x03,0x01};
    assert(cd_j1979_native_classify(dtc_req,1,bad_count,sizeof(bad_count)) ==
           CD_J1979_NATIVE_INVALID);
    puts("Native C++ SAE J1979 physical, read-only and DTC shapes accepted");
    return 0;
}
