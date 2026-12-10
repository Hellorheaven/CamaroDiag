#include <cmath>
#include "j1979_can.h"
#include "j1979_multi.hpp"
#include "j1979_status.hpp"
#include "j1979_mode08_definition.hpp"
#include <utility>
#include <assert.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <initializer_list>
#include <vector>
#include <algorithm>
#include <array>

static const char *vin = "1G1FA1RXXR0123456";
typedef struct {
    uint64_t now,clock_override;
    unsigned clock_samples,override_at,last_timeout;
    bool current;
    unsigned count,current_checks_after_first;
    uint8_t emitted[24][3];
    size_t emitted_size[24];
    bool force_bad_vin, force_malformed_vin, force_final_vin_mismatch, force_partial_mode06;
    bool force_nrc, force_dtc, force_monitor, force_info, force_measurement, force_late, force_transport, refuse_mutation;
    bool boundary_reply, late_timeout, exact_timeout, truncate_info, fuel_status, truncate_status;
    bool coolant_pair, bad_coolant_mask;
    bool odometer_pages, advertise_odometer, truncate_odometer;
    bool truncate_vin,truncate_dtc,pending_nrc,wrong_rpm_pid,cancel_after_vin;
    bool info_count_available,mode08_control_available,conflicting_monitor,mode08_continuation;
} stub;
static uint64_t clock_fake(void *ctx) {
    auto* s=static_cast<stub *>(ctx);
    if(++s->clock_samples==s->override_at)s->now=s->clock_override;
    return s->now;
}
static bool current_fake(void *ctx) {
    auto* s=static_cast<stub *>(ctx);
    if(!s->current)return false;
    // The first VIN response can be accepted by read_one's post-exchange
    // current() check, then the operator cancels before the next request.
    if(s->cancel_after_vin&&s->count>=1)
        return ++s->current_checks_after_first==1;
    return true;
}
static int exchange_fake(void *ctx, const uint8_t *req, size_t n,
                        uint8_t *reply, size_t *length, unsigned timeout) {
    auto *s = static_cast<stub *>(ctx);
    assert(timeout > 0 && timeout <= 2500);
    s->last_timeout=timeout;
    assert(j1979_can_allowed_read(req,n));
    if (s->count < 24) {
        memcpy(s->emitted[s->count], req, n);
        s->emitted_size[s->count] = n;
    }
    ++s->count;
    if (s->force_transport && s->count == 2) return -1;
    if ((s->late_timeout || s->exact_timeout) && s->count == 2) {
        s->now += timeout + (s->late_timeout ? 1u : 0u);
        return 1;
    }
    if (s->boundary_reply && s->count == 1) s->now += timeout;
    if (s->force_partial_mode06 && n == 2 && req[0] == 6 && req[1] == 0)
        return 1;
    if (s->force_late) s->now += timeout + 1;
    const uint8_t *bytes = NULL;
    size_t size = 0;
    static uint8_t v[20];
    if (req[0] == 9 && req[1] == 2) {
        v[0]=0x49;v[1]=2;v[2]=1;
        memcpy(v+3,s->force_malformed_vin?"1G1FA1RXXR012345Q":
            s->force_bad_vin?"1FA6P8TH0L5100000":
            s->force_final_vin_mismatch && s->count > 1 ?
            "2G1FA1RXXR0123456" : vin,17);
        bytes=v;size=s->truncate_vin?3u:20u;
    } else if (n == 1 && (req[0] == 3 || req[0] == 7 || req[0] == 10)) {
        if (s->pending_nrc && req[0] == 7) {
            static const uint8_t pending[3]={0x7f,7,0x78};
            bytes=pending;size=sizeof(pending);
        } else if (s->truncate_dtc && req[0] == 3) {
            static const uint8_t missing[4]={0x43,1,0,0};
            bytes=missing;size=sizeof(missing);
        } else if (s->force_nrc && req[0] == 7) {
            static const uint8_t negative[3] = {0x7f,7,0x11};
            bytes=negative;size=sizeof(negative);
        } else if (s->force_dtc && req[0] == 3) {
            static const uint8_t one_dtc[4]={0x43,1,0x03,0x01};
            bytes=one_dtc;size=sizeof(one_dtc);
        } else {
            static uint8_t dtc[2];
            dtc[0]=(uint8_t)(req[0]+0x40); dtc[1]=0;
            bytes=dtc;size=2;
        }
    } else if (n == 2 && (req[0] == 1 || req[0] == 6 ||
                          req[0] == 8 || req[0] == 9) && req[1] == 0) {
        static uint8_t bitmap[6];
        memset(bitmap, 0, sizeof(bitmap));
        bitmap[0]=(uint8_t)(req[0]+0x40);bitmap[1]=0;
        bitmap[2]=req[0] == 1 ? 0x80 :
            (s->force_monitor && req[0] == 6 ? 0x00 : 0);
        if (s->force_monitor && req[0]==6) bitmap[5]=1;
        if (s->force_measurement && req[0]==1) bitmap[3]=0x10;
        if (s->fuel_status && req[0]==1) bitmap[2]|=0x20;
        if (s->coolant_pair && req[0]==1) bitmap[5]=1;
        if (s->odometer_pages && req[0]==1) bitmap[5]=1;
        if (s->info_count_available && req[0]==9) bitmap[2]=0x80;
        if (s->mode08_control_available && req[0]==8) bitmap[2]=0x80;
        if (s->mode08_continuation && req[0]==8){bitmap[2]=0x50;bitmap[5]=1;}
        if (s->force_info && req[0]==9) {
            bitmap[2]=0x01; /* InfoType 08 */
            bitmap[3]=0x08; /* InfoType 0D */
        }
        bytes=bitmap;size=6;
    } else if(n==2&&req[0]==8&&req[1]==0x20&&s->mode08_continuation){
        static const uint8_t page[]={0x48,0x20,0x80,0,0,0};
        bytes=page;size=sizeof(page);
    } else if(n==2&&req[0]==1&&s->odometer_pages&&req[1]%0x20==0&&req[1]<=0xa0){
        static uint8_t page[6]={0x41,0,0,0,0,0};
        page[1]=req[1];
        page[2]=req[1]==0xa0&&s->advertise_odometer?4:0;
        page[5]=req[1]!=0xa0;
        bytes=page;size=sizeof(page);
    } else if(n==2&&req[0]==1&&req[1]==0xa6&&s->odometer_pages){
        assert(s->advertise_odometer);
        static const uint8_t reading[]={0x41,0xa6,0,0x12,0xd6,0x87};
        bytes=reading;size=sizeof(reading)-(s->truncate_odometer?1u:0u);
    } else if(n==2&&req[0]==1&&s->coolant_pair&&(req[1]==0x20||req[1]==0x40||req[1]==0x60)){
        static uint8_t page[6]={0x41,0,0,0,0,0};
        page[1]=req[1];page[2]=req[1]==0x60?2:0;page[5]=req[1]!=0x60;
        bytes=page;size=sizeof(page);
    } else if(n==2&&req[0]==1&&req[1]==0x67&&s->coolant_pair){
        static const uint8_t good[]={0x41,0x67,3,0x5a,0x28},bad[]={0x41,0x67,4,0x5a,0x28};
        bytes=s->bad_coolant_mask?bad:good;size=sizeof(good);
    } else if (n==2 && req[0]==1 && req[1]==3 && s->fuel_status) {
        static const uint8_t fuel[4]={0x41,3,2,8};
        bytes=fuel;size=sizeof(fuel)-(s->truncate_status?1u:0u);
    } else if (n == 2 && req[0] == 6 && req[1] == 0x20 &&
               s->force_monitor) {
        static const uint8_t next_page[6]={0x46,0x20,0x80,0,0,0};
        bytes=next_page;size=sizeof(next_page);
    } else if (n == 2 && req[0] == 6 && req[1] == 0x21 &&
               s->force_monitor) {
        static const uint8_t test_record[10]={
            0x46,0x21,0x01,0x07,0x03,0xE8,0x00,0x00,0x07,0xD0
        };
        static const uint8_t contradictory[]={0x46,0x21,0x01,0x07,0x03,0xE8,0,0,0x07,0xD0,
            0x21,0x01,0x07,0x03,0xE9,0,0,0x07,0xD0};
        bytes=s->conflicting_monitor?contradictory:test_record;
        size=s->conflicting_monitor?sizeof(contradictory):sizeof(test_record);
    } else if (s->info_count_available && n==2 && req[0]==9 && req[1]==1) {
        static const uint8_t count_record[3]={0x49,1,1};
        bytes=count_record;size=sizeof(count_record);
    } else if (s->force_info && n==2 && req[0]==9 && req[1]==8) {
        static uint8_t counters[35]={0x49,8,16};
        memset(counters+3,0,32);
        counters[4]=10; /* general denominator */
        counters[6]=20; /* ignition cycles */
        counters[8]=3; counters[10]=6; /* catalyst bank 1 ratio=0.5 */
        bytes=counters;size=sizeof(counters)-(s->truncate_info?1u:0u);
    } else if (s->force_info && n==2 && req[0]==9 && req[1]==13) {
        static const uint8_t info[20]={
            0x49,13,1,0,0,'E','C','U','-','C','A','M','A','R',
            'O','-','E','N','G','1'
        };
        bytes=info;size=sizeof(info);
    } else if (n==2 && req[0]==1 && req[1]==0x0c &&
               s->force_measurement) {
        static const uint8_t rpm[4]={0x41,0x0c,0x1a,0xf8};
        static const uint8_t different_pid[3]={0x41,0x0d,0x00};
        bytes=s->wrong_rpm_pid?different_pid:rpm;
        size=s->wrong_rpm_pid?sizeof(different_pid):sizeof(rpm);
    } else if (n == 2 && req[0] == 1 && req[1] == 1) {
        static const uint8_t status[6]={0x41,1,0,0,0,0};
        bytes=status;size=6;
    } else if (n == 3 && req[0] == 2 && req[1] == 2) {
        static const uint8_t frame[5]={0x42,2,0,0,0};
        bytes=frame;size=5;
    }
    assert(bytes && size <= *length);
    memcpy(reply,bytes,size);*length=size;return 0;
}
static j1979_can_plan plan(stub *s) {
    j1979_can_plan p{};
    p.exchange=exchange_fake;p.clock=clock_fake;p.current=current_fake;
    p.context=s;p.tx=0x7e0;p.rx=0x7e8;p.budget_ms=30000;p.expected_vin=vin;
    return p;
}
static void scan_clock_boundaries(){
    // Before TX, after the first response, between exchanges and after
    // the final VIN: no clock reset or expiry can renew the scan.
    for(const unsigned sample:{3u,5u,6u,46u})for(bool regressed:{false,true}){
        stub s{};s.current=true;s.now=100;s.override_at=sample;
        s.clock_override=regressed?99:200;
        auto p=plan(&s);p.budget_ms=100;
        j1979_can_result r{};
        assert(j1979_can_scan(&p,&r)==0);
        const unsigned expected=sample==3?0u:sample==46?11u:1u;
        assert(s.count==expected&&r.step_count==expected);
        assert(!r.completed&&!strcmp(r.stop_reason,"BUDGET_EXHAUSTED"));
        if(sample==5)assert(!r.vin_valid&&r.steps[0].response_size==20);
        if(sample==6||sample==46)assert(r.vin_valid);
        if(sample==46)assert(r.final_vin_valid);
        auto* output=tmpfile();assert(output);
        assert(j1979_can_write_json(output,&p,&r,"vcan0"));
        fclose(output);j1979_can_result_free(&r);
    }
    // Time consumed after the first budget sample is not renewed.
    stub s{};s.current=true;s.now=100;s.override_at=3;s.clock_override=170;
    auto p=plan(&s);p.budget_ms=100;
    j1979_can_result r{};
    assert(j1979_can_scan(&p,&r)==0&&r.completed&&s.count==11);
    assert(s.last_timeout==30&&r.duration_ms==70);
    j1979_can_result_free(&r);
}
int main(void) {
    scan_clock_boundaries();
    {
        using cd::j1979::mode08::audit_scr_history;
        const std::array<uint8_t,15> before{0x41,0x88,0x81,0x21,0x43,0,10,0x27,0x0e,0,20,0,30,0,40};
        const std::array<uint8_t,15> rotated{0x41,0x88,0,0x30,0x32,0,0,0,0,0,12,0,20,0,30};
        const auto audit=[&](const auto& after,int distance=2,bool scope=true){
            return audit_scr_history(before,after,scope,distance);
        };
        const auto change=[&](std::size_t index,uint8_t value){
            auto copy=rotated;copy[index]=value;return copy;
        };
        assert(audit(rotated)=="CONSISTENT_SINGLE_ROTATION");
        const auto review=cd::j1979::mode08::review_scr_history_hex("4188812143000A270E0014001E0028","418800303200000000000C0014001E",2);
        assert(review&&review->outcome=="CONSISTENT_SINGLE_ROTATION"&&review->declared_distance_km==2);
        assert(review->conditional_only()&&!review->context_verified()&&!review->reinitialization_verified());
        assert(review->inducement_transition=="OBSERVED_ACTIVE_TO_INACTIVE");
        using cd::j1979::mode08::review_scr_history_hex;
        constexpr auto a="4188812143000A270E0014001E0028";
        constexpr auto b="418800303200000000000C0014001E";
        constexpr auto inactive_a="4188002143000A270E0014001E0028";
        constexpr auto active_b="418880303200000000000C0014001E";
        assert(review_scr_history_hex(a,active_b,2)->inducement_transition=="OBSERVED_STILL_ACTIVE");
        assert(review_scr_history_hex(inactive_a,active_b,2)->inducement_transition=="OBSERVED_INACTIVE_TO_ACTIVE");
        assert(review_scr_history_hex(inactive_a,b,2)->inducement_transition=="OBSERVED_STILL_INACTIVE");
        assert(review_scr_history_hex("4288812143000A270E0014001E0028",b,2)->inducement_transition=="UNVERIFIED");
        assert(review_scr_history_hex(a,b,3)->inducement_transition=="OBSERVED_ACTIVE_TO_INACTIVE");
        assert(!cd::j1979::mode08::review_scr_history_hex("G188812143000A270E0014001E0028","418800303200000000000C0014001E",2));
        assert(!cd::j1979::mode08::review_scr_history_hex("4188812143000a270e0014001e0028","418800303200000000000C0014001E",2));
        assert(!cd::j1979::mode08::review_scr_history_hex("4188812143000A270E0014001E0028","418800303200000000000C0014001E",-1));
        assert(audit(rotated,3)=="DISTANCE_COUNTER_MISMATCH");
        assert(audit(change(10,13))=="ACTIVE_COUNTER_MISMATCH");
        assert(audit(change(10,9))=="ACTIVE_COUNTER_MISMATCH");
        assert(audit(change(3,0x20))=="CURRENT_HISTORY_BITS_LOST");
        assert(audit(change(4,0x42))=="OLDER_HISTORY_CHANGED");
        assert(audit(change(12,21))=="OLDER_HISTORY_CHANGED");
        assert(audit(rotated,30002)=="ROTATION_UNVERIFIED");
        std::array<uint8_t,15> twice{0x41,0x88,0,0x50,0x23,0,0,0,0,0,70,0,12,0,20};
        std::array<uint8_t,15> thrice{0x41,0x88,0,0x60,0x35,0,0,0,0,0,80,0,70,0,12};
        assert(audit(twice,10002)=="CONSISTENT_RETAINED_HISTORY");
        assert(audit(thrice,20002)=="CONSISTENT_RETAINED_HISTORY");
        twice[4]=0x22;
        assert(audit(twice,10002)=="CURRENT_HISTORY_BITS_LOST");
        twice[4]=0x23;twice[14]=21;
        assert(audit(twice,10002)=="OLDER_HISTORY_CHANGED");
        thrice[14]=13;
        assert(audit(thrice,20002)=="ACTIVE_COUNTER_MISMATCH");
        assert(audit(rotated,2,false)=="CONTEXT_UNVERIFIED");
        auto next=change(6,1);next[8]=1;
        assert(audit(next,3)=="CONSISTENT_SINGLE_ROTATION");
        auto stationary=before;stationary[3]=0x23;
        assert(audit(stationary,0)=="STATIONARY_HISTORY_CHANGE_UNVERIFIED");
        stationary[14]=39;
        assert(audit(stationary,0)=="OLDER_HISTORY_CHANGED");
        stationary[14]=before[14];stationary[3]=0x43;
        assert(audit(stationary,0)=="OLDER_HISTORY_CHANGED");
        assert(audit(before,0)=="CONSISTENT_WITHIN_BLOCK");
    }
    {
        const uint8_t q[]{1,0xa9};
        assert(cd::j1979::status_width(0xa9)==4);
        for(unsigned a=0;a<256;++a)for(unsigned b=0;b<256;++b){
            const uint8_t p[]{0x41,0xa9,static_cast<uint8_t>(a),static_cast<uint8_t>(b),0xff,0xa5};
            const auto abs=cd::j1979::status_record({q,p,true});
            assert(abs&&((a&1)?abs->states.size()==1&&abs->states[0].state==((b&1)?"YES":"NO"):abs->states.empty()));
        }
        const uint8_t p[]{0x41,0xa9,1,1,0,0,0};
        for(unsigned n:{2u,3u,4u,5u,7u})assert(!cd::j1979::status_record({q,std::span<const uint8_t>(p,n),true}));
    }
    for(unsigned tid=0;tid<256;++tid){
        assert(bool(cd::j1979::mode08::documentary_key(tid))==(tid>=1&&tid<=3));
        assert(bool(cd::j1979::mode08::key(tid))==(tid==1||tid==2));
    }
    {
        using namespace cd::j1979::mode08;
        for(unsigned tid:{2u,3u}){
            assert(status(tid,std::nullopt)==TidStatus::UNKNOWN);
            assert(status(tid,false)==TidStatus::UNSUPPORTED);
            assert(status(tid,true)==TidStatus::PROVISIONAL_UNVERIFIED);
            for(unsigned nrc:{0x11u,0x12u,0x13u,0x31u,0x22u,0x33u,0x78u}){
                const uint8_t bytes[]={0x7f,8,static_cast<uint8_t>(nrc)};
                const std::string raw="7E8 03 7F 08 "+hex_byte(bytes[2]);
                const auto ev=observe_tid(tid,true,raw,bytes,true);
                const auto expected=nrc==0x11||nrc==0x12?TidStatus::UNSUPPORTED:
                    nrc==0x13||nrc==0x31?TidStatus::SPEC_INCOMPLETE:TidStatus::PROVISIONAL_UNVERIFIED;
                assert(ev.status==expected&&ev.nrc==nrc&&ev.raw_response==raw);
                assert(!ev.execution_authorized()&&!ev.retry_allowed());
                assert(!observe_tid(tid,true,raw,bytes).nrc);
            }
        }
    }
    assert(cd::j1979::mode08::documentary_key(3)=="inducement-system-reinitialization");
    for(bool legacy:{false,true})assert(!cd::j1979::mode08::request_payload(3,legacy));
    const uint8_t tid03[]={8,3};
    assert(!j1979_can_allowed_read(tid03,sizeof tid03));
    // All negative response codes, both documented TIDs and transports.
    // This is a pure offline codec test, not a control command.
    for(unsigned tid:{1u,2u})for(bool legacy:{false,true}){
        const auto request=cd::j1979::mode08::request_payload(tid,legacy);
        assert(request);
        for(unsigned nrc=0;nrc<256;++nrc){
            const uint8_t bytes[]={0x7f,8,static_cast<uint8_t>(nrc)};
            const auto result=cd::j1979::mode08::classify_exchange(*request,legacy,bytes);
            assert(result.outcome==((nrc==0||nrc==0x78)?"UNCERTAIN":"REFUSED"));
            assert(result.reason==(nrc==0?"INVALID_OR_INCOMPLETE_RESPONSE":
                nrc==0x78?"NRC_78_PENDING":"NRC_"+cd::j1979::mode08::hex_byte(static_cast<uint8_t>(nrc))));
        }
        const uint8_t malformed[]={0x7f,8,0x78,0},unrelated[]={0x7f,9,0x78};
        assert(cd::j1979::mode08::classify_exchange(*request,legacy,malformed).reason=="INVALID_OR_INCOMPLETE_RESPONSE");
        assert(cd::j1979::mode08::classify_exchange(*request,legacy,unrelated).reason=="INVALID_OR_INCOMPLETE_RESPONSE");
        assert(!j1979_can_allowed_read(request->data(),request->size()));
    }
    assert(j1979_can_valid_vin(vin));
    char unterminatedVin[18];
    memcpy(unterminatedVin, vin, 17);
    unterminatedVin[17]='X';
    assert(!j1979_can_valid_vin(unterminatedVin));
    assert(!j1979_can_valid_vin("1G1FA1RXXR0123456X"));
    assert(j1979_can_physical_pair(0x7e0,0x7e8));
    assert(j1979_can_physical_pair(0x18da10f1,0x18daf110));
    assert(!j1979_can_physical_pair(0x7df,0x7e8));
    assert(!j1979_can_physical_pair(0x18dafff1,0x18daf1ff));
    const uint8_t bad1[]={4},bad2[]={8,1},bad3[]={2,2,1};
    const uint8_t good[]={2,2,0};
    assert(!j1979_can_allowed_read(bad1,1));
    assert(!j1979_can_allowed_read(bad2,2));
    assert(!j1979_can_allowed_read(bad3,3));
    assert(j1979_can_allowed_read(good,3));

    // The application classifier never opens a transport or upgrades a
    // malformed Mode 06/41/50 record to a successful raw observation.
    j1979_can_step check{};
    // New acquisition rejects space-only CALID, ECU name and extended
    // identification without changing the historical structural classifier.
    for(const unsigned type:{4u,10u,13u,15u}){
        const uint8_t request[]{9,static_cast<uint8_t>(type)};
        std::vector<uint8_t> response(type==4?19:type==10?23:20,' ');
        response[0]=0x49;response[1]=request[1];response[2]=1;
        if(type==10){response[3]='A';response[7]='-';}
        assert(j1979_can_classify_read(request,2,response.data(),response.size(),&check));
        assert(!j1979_can_classify_live_read(request,2,response.data(),response.size(),&check));
        assert(!strcmp(check.detail,"INVALID_MODE09_EMPTY_IDENTITY"));
        response[type==10?8:3]='X';
        assert(j1979_can_classify_live_read(request,2,response.data(),response.size(),&check));
        assert(!strcmp(check.status,"RAW"));
    }
    {
        struct Fixture{uint8_t pid;std::vector<uint8_t> response;std::vector<double> expected;unsigned mask;};
        const Fixture fixtures[]={
            {0xCE,{0x41,0xCE,0x0F,0x80,0x00,0x7F,0xFF,0x00,0x00,0xFF,0xFF},{-8.192,65.534,0,-0.002},0x0F},
            {0xCF,{0x41,0xCF,0x0F,0x00,0x00,0x01,0x90,0xFF,0xFF,0x03,0xE8},{-40,0,6513.5,60},0x0F},
            {0xD0,{0x41,0xD0,0x07,0xFF,0xFF,0x00,0x64,0x00,0x01},{65535,10,0.1},0x07},
            {0xD1,{0x41,0xD1,0x00,0x64,0xFF,0xFF},{5,3276.75},0x00},
            {0xD2,{0x41,0xD2,0x03,0xFF,0x00},{100,0},0x03},
            {0xD4,{0x41,0xD4,0xFF,0xF0,0xBD,0xC0},{-3.6},0x00},
            {0xD9,{0x41,0xD9,0xFF,0xFF,0xFF,0xFF},{4294967.295},0x00},
            {0xDA,{0x41,0xDA,0xFF,0xF0,0xBD,0xC0},{-3600},0x00}
        };
        for(const auto& fixture:fixtures){
            const uint8_t q[]{1,fixture.pid};
            auto p=fixture.response;
            const auto all=cd::j1979::multi_signal({q,p,true});
            assert(all&&all->signals.size()==fixture.expected.size());
            for(unsigned i=0;i<all->signals.size();++i)
                assert(all->signals[i].number&&std::abs(*all->signals[i].number-fixture.expected[i])<1e-8);
            assert(j1979_can_classify_read(q,2,p.data(),p.size(),&check));
            assert(!j1979_can_classify_read(q,2,p.data(),p.size()-1,&check));
            p.push_back(0);
            assert(!j1979_can_classify_read(q,2,p.data(),p.size(),&check));
            p.pop_back();
            if(!fixture.mask)continue;
            for(unsigned mask=0;mask<256;++mask){
                p[2]=static_cast<uint8_t>(mask);
                const auto decoded=cd::j1979::multi_signal({q,p,true});
                if(mask&~fixture.mask){assert(!decoded);continue;}
                assert(decoded);
                unsigned j=0;
                for(unsigned i=0;i<all->signals.size();++i)if(mask&(1u<<i)){
                    assert(j<decoded->signals.size()&&decoded->signals[j].raw==all->signals[i].raw&&
                        decoded->signals[j++].number==all->signals[i].number);
                }
                assert(j==decoded->signals.size());
            }
        }
    }
    {
        struct Fixture{uint8_t pid;std::vector<uint8_t> response;std::vector<double> expected;unsigned mask;};
        const Fixture fixtures[]={
            {0xD3,{0x41,0xD3,0xFF,0xFF,0xFF,0xFF},{429496729.5},0x00},
            {0xD5,{0x41,0xD5,0x0F,0x00,0x64,0x07,0xD0,0x00,0x64,0x00,0x00,0x27,0x10},{5.0,1.0,7.2,3.6},0x0F},
            {0xD6,{0x41,0xD6,0xFF,0xFF},{65535.0},0x00},
            {0xD7,{0x41,0xD7,0x07,0xC8,0xFE,0x27,0x10},{100.0,3.0},0x07},
            {0xDC,{0x41,0xDC,0x1F,0x00,0x00,0x00,0x01,0x00,0x00,0x00,0x02,0x00,0x00,0x00,0x03,0x00,0x00,0x00,0x04,0x00,0x00,0x00,0x05,0x00,0x00,0x00,0x06,0x00,0x00,0x00,0x07,0x00,0x00,0x00,0x08,0x00,0x00,0x00,0x09,0xFF,0xFF,0xFF,0xFF},{1.0,2.0,3.0,4.0,5.0,6.0,7.0,8.0,9.0,4294967295.0},0x1F}
        };
        for(const auto& fixture:fixtures){
            const uint8_t q[]{1,fixture.pid};
            auto p=fixture.response;
            const auto all=cd::j1979::multi_signal({q,p,true});
            assert(all&&all->signals.size()==fixture.expected.size());
            for(unsigned i=0;i<all->signals.size();++i)
                assert(all->signals[i].number&&std::abs(*all->signals[i].number-fixture.expected[i])<1e-8);
            assert(j1979_can_classify_read(q,2,p.data(),p.size(),&check));
            assert(!j1979_can_classify_read(q,2,p.data(),p.size()-1,&check));
            p.push_back(0);
            assert(!j1979_can_classify_read(q,2,p.data(),p.size(),&check));
            p.pop_back();
            if(!fixture.mask)continue;
            for(unsigned mask=0;mask<256;++mask){
                p[2]=static_cast<uint8_t>(mask);
                const auto decoded=cd::j1979::multi_signal({q,p,true});
                if(mask&~fixture.mask){assert(!decoded);continue;}
                assert(decoded);
                unsigned j=0;
                for(unsigned i=0;i<all->signals.size();++i){
                    unsigned bit=fixture.pid==0xd7?2*i:fixture.pid==0xdc?i/2:i;
                    if(!(mask&(1u<<bit)))continue;
                    assert(j<decoded->signals.size()&&decoded->signals[j].raw==all->signals[i].raw&&
                        decoded->signals[j++].number==all->signals[i].number);
                }
                assert(j==decoded->signals.size());
            }
        }
        for(unsigned raw=0;raw<256;++raw){
            const uint8_t q[]{1,0xd7},p[]{0x41,0xd7,2,0,static_cast<uint8_t>(raw),0,0};
            const auto state=cd::j1979::status_record({q,p,true});
            assert(state&&state->states.size()==1&&state->states[0].raw==raw&&
                state->states[0].state==(raw==0?"OFF":raw==254?"ERROR_NOT_DOSING":raw==255?"UNAVAILABLE":"MANUFACTURER_SPECIFIC"));
            const uint8_t cq[]{1,0xd8},cp[]{0x41,0xd8,static_cast<uint8_t>(raw)};
            const auto capacity=cd::j1979::status_record({cq,cp,true});
            assert(capacity&&capacity->states.size()==1&&capacity->states[0].raw==raw&&
                capacity->states[0].state==(raw==0?"NOT_READY":raw==1?"READY":"UNKNOWN"));
        }
    }
    {
        const uint8_t q[]{1,0xc9};
        uint8_t p[]{0x41,0xc9,255,255,255,0,0,128,0,255,255,32,0,64,0,0,0,255,255};
        const double expected[]{100,0,32768.0*100/65535,100,1,2,0,65535.0/8192};
        for(unsigned mask=0;mask<256;++mask){
            p[2]=static_cast<uint8_t>(mask);
            const auto decoded=cd::j1979::multi_signal({q,p,true});
            assert(decoded&&j1979_can_classify_read(q,2,p,sizeof p,&check));
            unsigned j=0;
            for(unsigned i=0;i<8;++i)if(mask&(1u<<i)){
                assert(j<decoded->signals.size()&&decoded->signals[j].number&&
                    std::abs(*decoded->signals[j++].number-expected[i])<1e-10);
            }
            assert(j==decoded->signals.size());
        }
        assert(!j1979_can_classify_read(q,2,p,sizeof p-1,&check));
        const uint8_t pq[]{1,0xcb};uint8_t pp[]{0x41,0xcb,3,255,255,0,100};
        for(unsigned mask=0;mask<256;++mask){
            pp[2]=static_cast<uint8_t>(mask);
            const auto decoded=cd::j1979::multi_signal({pq,pp,true});
            if(mask>3){assert(!decoded);continue;}
            assert(decoded&&j1979_can_classify_read(pq,2,pp,sizeof pp,&check));
            unsigned j=0;
            if(mask&1){assert(decoded->signals.size()>j&&decoded->signals[j].number&&
                std::abs(*decoded->signals[j++].number-655.35)<1e-10);}
            if(mask&2){assert(decoded->signals.size()>j&&decoded->signals[j++].number==1);}
            assert(j==decoded->signals.size());
        }
    }
    // Eight independently advertised electric motors; sign extension is
    // essential for reverse rotation and regenerative torque.
    for(const uint8_t pid:{0xcc,0xcd}){
        const uint8_t request[]{1,pid};
        const unsigned words[]{0x8000,0xffff,0,1,0x7fff,0xfffe,100,0x8001};
        const double expected[]{-32768,-1,0,1,32767,-2,100,-32767};
        uint8_t response[20]={0x41,pid,0};
        for(unsigned i=0;i<8;++i){
            response[3+2*i]=static_cast<uint8_t>(words[i]>>8);
            response[4+2*i]=static_cast<uint8_t>(words[i]);
        }
        for(unsigned mask=0;mask<256;++mask){
            response[2]=static_cast<uint8_t>(mask);
            const auto decoded=cd::j1979::multi_signal({request,std::span<const uint8_t>(response,19),true});
            assert(decoded&&j1979_can_classify_read(request,2,response,19,&check));
            unsigned j=0;
            for(unsigned i=0;i<8;++i)if(mask&(1u<<i)){
                assert(j<decoded->signals.size());
                const auto& signal=decoded->signals[j++];
                assert(signal.number==expected[i]&&signal.raw==words[i]);
                assert(signal.name==std::string("electric-motor-")+char('a'+i)+(pid==0xcc?"-speed":"-torque"));
                assert(signal.unit==(pid==0xcc?"rpm":"N·m"));
            }
            assert(j==decoded->signals.size());
        }
        assert(!j1979_can_classify_read(request,2,response,18,&check));
        assert(!j1979_can_classify_read(request,2,response,20,&check));
    }
    // Later Mode 01 definitions use the same raw-shape admission as 2011 PIDs.
    for(const auto& item:std::initializer_list<std::pair<unsigned,unsigned>>{
            {0x9a,6},{0x9d,4},{0x9e,2},{0x9f,9},{0xa1,9},{0xa2,2},{0xa4,4},{0xa5,4},{0xa7,9},{0xa8,9}}){
        const uint8_t q[]{1,static_cast<uint8_t>(item.first)};
        std::vector<uint8_t> p(item.second+3,0);p[0]=0x41;p[1]=q[1];
        assert(j1979_can_classify_read(q,2,p.data(),item.second+2,&check));
        assert(!j1979_can_classify_read(q,2,p.data(),item.second+1,&check));
        assert(!j1979_can_classify_read(q,2,p.data(),item.second+3,&check));
        if(item.first==0xa4||item.first==0xa5){
            p[2]=4;
            assert(!j1979_can_classify_read(q,2,p.data(),item.second+2,&check));
        }
    }
    {
        const uint8_t q[]{1,0x9a},p[]{0x41,0x9a,15,5,100,0,255,246};
        const auto numeric=cd::j1979::multi_signal({q,p,true});
        const auto status=cd::j1979::status_record({q,p,true});
        assert(numeric&&numeric->signals.size()==2&&numeric->signals[0].number==400&&numeric->signals[1].number==-1);
        assert(status&&status->states.size()==2&&status->states[0].state=="CHARGE_DEPLETING"&&
            status->states[1].state=="CHARGE_INCREASING");
        for(unsigned pid:{0x83u,0xa1u,0xa7u,0xa8u})for(unsigned bit=0;bit<4;++bit){
            const uint8_t request[]{1,static_cast<uint8_t>(pid)};
            uint8_t response[]{0x41,request[1],static_cast<uint8_t>(1u<<bit),0,0,0,0,0,0,0,0};
            const auto zero=cd::j1979::multi_signal({request,response,true});
            assert(zero&&zero->signals.size()==1&&zero->signals[0].number==0);
            response[2]|=static_cast<uint8_t>(1u<<(bit+4));
            const auto unavailable=cd::j1979::multi_signal({request,response,true});
            const auto availability=cd::j1979::status_record({request,response,true});
            assert(unavailable&&unavailable->signals.empty());
            assert(availability&&availability->states.size()==1&&availability->states[0].state=="NO_RESULT");
        }
    }
    {
        const uint8_t request[]{1,0x83};
        for(unsigned mask=0;mask<256;++mask){
            const uint8_t response[]{0x41,0x83,static_cast<uint8_t>(mask),0,0,0,0,0,0,0,0};
            const auto signals=cd::j1979::multi_signal({request,response,true});
            const auto states=cd::j1979::status_record({request,response,true});
            assert(signals&&states);
            std::size_t supported=0,available=0;
            for(unsigned bit=0;bit<4;++bit){
                if(!(mask&(1u<<bit)))continue;
                assert(supported<states->states.size());
                const bool valid=!(mask&(1u<<(bit+4)));
                assert(states->states[supported++].state==(valid?"AVAILABLE":"NO_RESULT"));
                if(valid){
                    assert(available<signals->signals.size());
                    assert(signals->signals[available++].number==0);
                }
            }
            assert(supported==states->states.size()&&available==signals->signals.size());
        }
    }
    {
        const uint8_t def_q[]{1,0x9b},def_r[]{0x41,0x9b,0x3f,130,40,255};
        const auto def=cd::j1979::multi_signal({def_q,def_r,true});
        const auto def_status=cd::j1979::status_record({def_q,def_r,true});
        assert(def&&def->signals.size()==3&&def->signals[0].number==32.5&&
            def->signals[1].number==0&&def->signals[2].number==100);
        assert(def_status&&def_status->states.size()==1&&def_status->states[0].state=="PROPER_MIXTURE");
        const uint8_t unsupported[]{0x41,0x9b,0xf0,255,255,255};
        const auto absent=cd::j1979::multi_signal({def_q,unsupported,true});
        const auto absent_status=cd::j1979::status_record({def_q,unsupported,true});
        assert(absent&&absent->signals.empty()&&absent_status&&absent_status->states.empty());
        const uint8_t evap_q[]{1,0xa3},evap_r[]{0x41,0xa3,0x3f,0x80,0,0x7f,255,0,0,255,255};
        const auto evap=cd::j1979::multi_signal({evap_q,evap_r,true});
        const auto seal=cd::j1979::status_record({evap_q,evap_r,true});
        assert(evap&&evap->signals.size()==4&&evap->signals[0].number==-8.192&&evap->signals[1].number==65.534&&
            evap->signals[2].number==0&&evap->signals[3].number==-0.002);
        assert(seal&&seal->states.size()==1&&seal->states[0].state=="SEALED");
        const uint8_t reserved[]{0x41,0xa3,0x40,0,0,0,0,0,0,0,0};
        assert(!cd::j1979::multi_signal({evap_q,reserved,true})&&!cd::j1979::status_record({evap_q,reserved,true}));
        const uint8_t speed_q[]{1,0xaa};
        for(unsigned raw=0;raw<256;++raw){
            const uint8_t speed_r[]{0x41,0xaa,static_cast<uint8_t>(raw)};
            const auto speed=cd::j1979::multi_signal({speed_q,speed_r,true});
            assert(speed&&speed->signals.size()==1&&speed->signals[0].number==raw);
            assert(j1979_can_classify_read(speed_q,2,speed_r,3,&check));
        }
    }
    {
        const uint8_t alt_q[]{1,0xab};
        uint8_t alt_r[]{0x41,0xab,31,0,40,40,0,64,255,255,128};
        const double expected[]{1.25,0,8,65535,0};
        const auto all=cd::j1979::multi_signal({alt_q,alt_r,true});
        assert(all&&all->signals.size()==5);
        for(unsigned bit=0;bit<5;++bit){
            assert(all->signals[bit].number==expected[bit]);
            alt_r[2]=static_cast<uint8_t>(1u<<bit);
            const auto one=cd::j1979::multi_signal({alt_q,alt_r,true});
            assert(one&&one->signals.size()==1&&one->signals[0].number==expected[bit]);
        }
        alt_r[2]=0;
        const auto absent=cd::j1979::multi_signal({alt_q,alt_r,true});
        assert(absent&&absent->signals.empty());
        alt_r[2]=32;
        assert(!cd::j1979::multi_signal({alt_q,alt_r,true}));
        const uint8_t ac_q[]{1,0xac};
        for(unsigned mode=0;mode<256;++mode){
            uint8_t ac_r[]{0x41,0xac,3,static_cast<uint8_t>(mode),0,100};
            const auto status=cd::j1979::status_record({ac_q,ac_r,true});
            const auto values=cd::j1979::multi_signal({ac_q,ac_r,true});
            assert(status&&status->states.size()==1&&status->states[0].raw==mode&&
                status->states[0].state==(mode==0?"OFF":mode==254?"ERROR_NOT_DOSING":mode==255?"UNAVAILABLE":"MANUFACTURER_SPECIFIC"));
            assert(values&&values->signals.size()==1&&values->signals[0].number==0.03);
            ac_r[2]=1;
            const auto no_rate=cd::j1979::multi_signal({ac_q,ac_r,true});
            assert(no_rate&&no_rate->signals.empty());
            ac_r[2]=2;
            const auto no_mode=cd::j1979::status_record({ac_q,ac_r,true});
            assert(no_mode&&no_mode->states.empty());
        }
        const uint8_t reserved[]{0x41,0xac,4,0,0,0};
        assert(!cd::j1979::multi_signal({ac_q,reserved,true})&&!cd::j1979::status_record({ac_q,reserved,true}));
        const uint8_t af_q[]{1,0xaf},af_r[]{0x41,0xaf,255,255};
        const auto af=cd::j1979::multi_signal({af_q,af_r,true});
        assert(af&&af->signals.size()==1&&af->signals[0].number==3276.75);
        assert(j1979_can_classify_read(af_q,2,af_r,sizeof af_r,&check));
        assert(!j1979_can_classify_read(af_q,2,af_r,sizeof af_r-1,&check));
    }
    {
        const uint8_t q[]{1,0xb0};
        uint8_t r[]{0x41,0xb0,3,0,20,255,255};
        const auto both=cd::j1979::multi_signal({q,r,true});
        assert(both&&both->signals.size()==2&&both->signals[0].number==1&&both->signals[1].number==3276.75);
        r[2]=2;
        const auto one=cd::j1979::multi_signal({q,r,true});
        assert(one&&one->signals.size()==1&&one->signals[0].number==3276.75);
        r[2]=0;
        const auto none=cd::j1979::multi_signal({q,r,true});
        assert(none&&none->signals.empty());
        r[2]=4;
        assert(!cd::j1979::multi_signal({q,r,true}));
        const uint8_t soh_q[]{1,0xb2};
        for(unsigned raw=0;raw<256;++raw){
            const uint8_t soh_r[]{0x41,0xb2,static_cast<uint8_t>(raw)};
            const auto v=cd::j1979::multi_signal({soh_q,soh_r,true});
            assert(v&&v->signals.size()==1&&v->signals[0].number==raw*100.0/255);
        }
        for(uint8_t pid:{0xb4,0xb5,0xb6}){
            const uint8_t hv_q[]{1,pid};
            const unsigned width=pid==0xb4?10:19,step=pid==0xb4?1:2;
            std::vector<uint8_t> baseline(width+2);
            baseline[0]=0x41;baseline[1]=pid;
            if(pid==0xb4)baseline[3]=40;
            if(pid==0xb5)baseline[3]=125;
            for(unsigned bit=0;bit<8;++bit){
                auto row=baseline;row[2]=static_cast<uint8_t>(1u<<bit);
                const unsigned offset=3+step*(bit+1);
                row[offset]=pid==0xb4?65:pid==0xb5?125:0;
                if(step==2)row[offset+1]=20;
                const auto v=cd::j1979::multi_signal({hv_q,row,true});
                assert(v&&v->signals.size()==2&&v->signals[0].number==0&&v->signals[1].number==(pid==0xb4?25:1));
                assert(v->signals[1].name.find(std::string("-pack-")+"abcdefgh"[bit]+"-")!=std::string::npos);
                assert(j1979_can_classify_read(hv_q,2,row.data(),row.size(),&check));
            }
            const auto aggregate=cd::j1979::multi_signal({hv_q,baseline,true});
            assert(aggregate&&aggregate->signals.size()==1);
            baseline.pop_back();
            assert(!cd::j1979::multi_signal({hv_q,baseline,true}));
        }
    }
    {
        struct HvFixture {uint8_t pid;unsigned step;double scale;};
        const HvFixture fixtures[]={{0xB3,2,1.0/20},{0xBB,4,1.0/1},{0xBC,4,1.0/1},{0xBD,4,1.0/10},{0xBE,1,2.0/5},{0xBF,2,1.0/640},{0xC1,2,1.0/640},{0xC2,3,1.0/1000}};
        for(const auto& item:fixtures){
            const uint8_t q[]{1,item.pid};
            const unsigned width=1+9*item.step;
            const uint64_t maximum=(uint64_t{1}<<(8*item.step))-1;
            for(unsigned bit=0;bit<8;++bit){
                std::vector<uint8_t> row(width+2,255);row[0]=0x41;row[1]=item.pid;row[2]=static_cast<uint8_t>(1u<<bit);
                const auto v=cd::j1979::multi_signal({q,row,true});
                assert(v&&v->signals.size()==2&&v->signals[0].raw==maximum&&v->signals[1].raw==maximum);
                assert(v->signals[1].number&&std::abs(*v->signals[1].number-maximum*item.scale)<1e-6);
                assert(v->signals[1].name.find(std::string("-pack-")+"abcdefgh"[bit]+"-")!=std::string::npos);
                assert(j1979_can_classify_read(q,2,row.data(),row.size(),&check));
                row.pop_back();
                assert(!cd::j1979::multi_signal({q,row,true}));
            }
        }
        const uint8_t b7q[]{1,0xb7};
        uint8_t b7r[]{0x41,0xb7,63,30,50,40,60,45,1};
        const auto v=cd::j1979::multi_signal({b7q,b7r,true});
        const auto st=cd::j1979::status_record({b7q,b7r,true});
        const double expected[]{-10,10,0,20,5};
        assert(v&&v->signals.size()==5&&st&&st->states.size()==1&&st->states[0].state=="ACTIVE_COOLING");
        for(unsigned i=0;i<5;++i)assert(v->signals[i].number==expected[i]);
        b7r[2]=64;
        assert(!cd::j1979::multi_signal({b7q,b7r,true})&&!cd::j1979::status_record({b7q,b7r,true}));
        const uint8_t b8q[]{1,0xb8},b8r[]{0x41,0xb8,255,255};
        const uint8_t b9q[]{1,0xb9},b9r[]{0x41,0xb9,12,128,16,104};
        const auto b8=cd::j1979::multi_signal({b8q,b8r,true}),b9=cd::j1979::multi_signal({b9q,b9r,true});
        assert(b8&&b8->signals.size()==1&&b8->signals[0].number==65535);
        assert(b9&&b9->signals.size()==2&&b9->signals[0].number==3.2&&b9->signals[1].number==4.2);
    }
    {
        const uint8_t baq[]{1,0xba},bar[]{0x41,0xba,255,128,0,127,255};
        const auto limits=cd::j1979::multi_signal({baq,bar,true});
        assert(limits&&limits->signals.size()==3);
        assert(limits->signals[0].number==100&&limits->signals[1].number==-3276.8&&limits->signals[2].number==3276.7);
        assert(limits->signals[1].raw==32768&&limits->signals[2].raw==32767);
        for(unsigned raw:{0u,1u,32767u,32768u,65534u,65535u}){
            const auto hi=static_cast<uint8_t>(raw>>8),lo=static_cast<uint8_t>(raw&255);
            const uint8_t row[]{0x41,0xba,0,hi,lo,hi,lo};
            const double expected=(static_cast<int>(raw)-(raw>=32768?65536:0))/10.0;
            const auto v=cd::j1979::multi_signal({baq,row,true});
            assert(v&&v->signals.size()==3&&v->signals[0].number==0&&v->signals[1].number==expected&&v->signals[2].number==expected);
        }
        const uint8_t c5q[]{1,0xc5};
        uint8_t c5r[]{0x41,0xc5,3,0,100,255,255,0};
        const auto pressures=cd::j1979::multi_signal({c5q,{c5r,7},true});
        assert(pressures&&pressures->signals.size()==2&&pressures->signals[0].number&&pressures->signals[1].number);
        assert(std::abs(*pressures->signals[0].number-7.9)<1e-10&&std::abs(*pressures->signals[1].number-5177.265)<1e-10);
        for(unsigned mask=0;mask<256;++mask){
            c5r[2]=static_cast<uint8_t>(mask);
            const auto v=cd::j1979::multi_signal({c5q,{c5r,7},true});
            assert(j1979_can_classify_read(c5q,2,c5r,7,&check)==(mask<=3));
            if(mask>3)assert(!v);
            else{
                assert(v&&v->signals.size()==static_cast<unsigned>((mask&1)+(mask>>1)));
                if(mask==1||mask==2)assert(v->signals[0].name==pressures->signals[mask-1].name);
            }
        }
        c5r[2]=3;
        assert(!cd::j1979::multi_signal({c5q,{c5r,6},true})&&!cd::j1979::multi_signal({c5q,c5r,true}));
        assert(!cd::j1979::multi_signal({baq,{bar,6},true}));
    }
    {
        const uint8_t aq[]{1,0xae},bq[]{1,0xb1};
        uint8_t ar[]{0x41,0xae,3,128,0,127,255},br[]{0x41,0xb1,63,0x52,0,128,255,64};
        const auto pressures=cd::j1979::multi_signal({aq,ar,true});
        assert(pressures&&pressures->signals.size()==2&&pressures->signals[0].number==-8.192&&pressures->signals[1].number==65.534);
        const auto trims=cd::j1979::multi_signal({bq,br,true});
        const double expected[]{-100,0,99.21875,-50};
        assert(trims&&trims->signals.size()==4);
        for(unsigned i=0;i<4;++i)assert(trims->signals[i].number==expected[i]);
        for(unsigned mask=0;mask<256;++mask){
            ar[2]=br[2]=static_cast<uint8_t>(mask);
            const auto a=cd::j1979::multi_signal({aq,ar,true}),b=cd::j1979::multi_signal({bq,br,true});
            const auto states=cd::j1979::status_record({bq,br,true});
            if(mask>3)assert(!a);
            else assert(a&&a->signals.size()==((mask&1)+(mask>>1)));
            if(mask>63)assert(!b&&!states);
            else{
                unsigned n=0;for(unsigned bit=2;bit<6;++bit)n+=(mask>>bit)&1;
                assert(b&&b->signals.size()==n&&states&&states->states.size()==3*((mask&1)+((mask>>1)&1)));
            }
        }
        br[2]=3;
        const unsigned shifts[]{0,1,2,4,5,6};
        for(unsigned raw=0;raw<256;++raw){
            br[3]=static_cast<uint8_t>(raw);
            const auto states=cd::j1979::status_record({bq,br,true});
            assert(states&&states->states.size()==6);
            for(unsigned i=0;i<6;++i)assert(states->states[i].state==((raw&(1u<<shifts[i]))?"ACTIVE":"INACTIVE"));
        }
        assert(!cd::j1979::multi_signal({aq,{ar,6},true})&&!cd::j1979::multi_signal({bq,{br,7},true}));
    }
    {
        const uint8_t level_q[]{1,0xc3},count_q[]{1,0xc4},particulate_q[]{1,0xc6};
        uint8_t level_r[]{0x41,0xc3,3,0,255};
        const auto levels=cd::j1979::multi_signal({level_q,level_r,true});
        assert(levels&&levels->signals.size()==2&&levels->signals[0].number==0&&levels->signals[1].number==100);
        for(unsigned mask=0;mask<256;++mask){
            level_r[2]=static_cast<uint8_t>(mask);
            const auto v=cd::j1979::multi_signal({level_q,level_r,true});
            if(mask>3)assert(!v);
            else assert(v&&v->signals.size()==((mask&1)+(mask>>1)));
        }
        const uint8_t count_r[]{0x41,0xc4,128,0,0,0,255,255,255,255};
        const auto counts=cd::j1979::multi_signal({count_q,count_r,true});
        assert(counts&&counts->signals.size()==2&&counts->signals[0].raw==2147483648ULL&&counts->signals[1].raw==4294967295ULL);
        assert(counts->signals[0].number==2147483648.0&&counts->signals[1].number==4294967295.0);
        uint8_t particulate_r[]{0x41,0xc6,15,0x79,0,1,0,2,255,255};
        const auto hours=cd::j1979::multi_signal({particulate_q,particulate_r,true});
        assert(hours&&hours->signals.size()==3&&hours->signals[0].number==1&&hours->signals[1].number==2&&hours->signals[2].number==65535);
        for(unsigned mask=0;mask<256;++mask){
            particulate_r[2]=static_cast<uint8_t>(mask);
            const auto nums=cd::j1979::multi_signal({particulate_q,particulate_r,true});
            const auto states=cd::j1979::status_record({particulate_q,particulate_r,true});
            if(mask>15)assert(!nums&&!states);
            else {
                unsigned n=0;for(unsigned bit=1;bit<4;++bit)n+=(mask>>bit)&1;
                assert(nums&&nums->signals.size()==n&&states&&states->states.size()==3+(mask&1));
            }
        }
        particulate_r[2]=15;
        const char* codes[]{"INACTIVE","ENABLED","ACTIVE","UNSUPPORTED"};
        for(unsigned state=0;state<256;++state){
            particulate_r[3]=static_cast<uint8_t>(state);
            const auto nums=cd::j1979::multi_signal({particulate_q,particulate_r,true});
            const auto states=cd::j1979::status_record({particulate_q,particulate_r,true});
            assert(j1979_can_classify_read(particulate_q,2,particulate_r,sizeof particulate_r,&check)==(state<128));
            if(state>=128)assert(!nums&&!states);
            else{
                assert(nums&&nums->signals.size()==3&&states&&states->states.size()==4);
                assert(states->states[0].state==((state&1)?"ACTIVE":"INACTIVE"));
                for(unsigned i=1;i<=3;++i)assert(states->states[i].state==codes[(state>>(2*i-1))&3]);
            }
        }
        assert(!cd::j1979::multi_signal({level_q,{level_r,4},true}));
        assert(!cd::j1979::multi_signal({count_q,{count_r,9},true}));
        assert(!cd::j1979::multi_signal({particulate_q,{particulate_r,9},true}));
    }
    const uint8_t friction_request[]{1,0x8e};
    for(unsigned raw=0;raw<256;++raw){
        const uint8_t friction_reply[]{0x41,0x8e,static_cast<uint8_t>(raw)};
        assert(j1979_can_classify_read(friction_request,2,friction_reply,3,&check)==(raw>=125));
    }
    const uint8_t oversized_friction[]{0x41,0x8e,125,0};
    assert(!j1979_can_classify_read(friction_request,2,oversized_friction,4,&check));
    const uint8_t q6[]{6,1}, r6[]{0x46,1,1,7,0,1,0,0,0,2};
    assert(j1979_can_classify_read(q6,2,r6,sizeof(r6),&check));
    assert(!strcmp(check.status,"RAW"));
    assert(!j1979_can_classify_read(q6,2,r6,sizeof(r6)-1,&check));
    assert(!strcmp(check.status,"FAILED")&&!strcmp(check.detail,"INVALID_MODE06_RECORDS"));
    const uint8_t conflicting[]={0x46,1,1,7,0,1,0,0,0,2,1,1,7,0,2,0,0,0,2};
    const uint8_t identical[]={0x46,1,1,7,0,1,0,0,0,2,1,1,7,0,1,0,0,0,2};
    const uint8_t different_scale[]={0x46,1,1,7,0,1,0,0,0,2,1,1,0xff,0,2,0,0,0,2};
    assert(!j1979_can_classify_read(q6,2,conflicting,sizeof(conflicting),&check));
    assert(!strcmp(check.status,"FAILED")&&!strcmp(check.detail,"INVALID_MODE06_SELECTED_DATA"));
    assert(j1979_can_classify_read(q6,2,identical,sizeof(identical),&check));
    assert(j1979_can_classify_read(q6,2,different_scale,sizeof(different_scale),&check));
    const uint8_t q21[]{1,0x21},r21[]{0x41,0x21,0x01,0x02};
    assert(j1979_can_classify_read(q21,2,r21,sizeof(r21),&check));
    assert(!j1979_can_classify_read(q21,2,r21,3,&check));
    assert(!strcmp(check.detail,"INVALID_PID_WIDTH"));
    // Classification is the path used by live CAN scans and journals, not
    // just the standalone C++ measurement decoder. The four secondary O2
    // trims must retain exact widths and the selected freeze-frame echo.
    for (unsigned i=0;i<4;++i) {
        const uint8_t pid=static_cast<uint8_t>(0x55+i);
        const uint8_t q[2]={1,pid}, single[3]={0x41,pid,128};
        const uint8_t dual[4]={0x41,pid,128,144};
        assert(j1979_can_classify_read(q,2,single,sizeof(single),&check));
        assert(!strcmp(check.status,"RAW"));
        assert(j1979_can_classify_read(q,2,dual,sizeof(dual),&check));
        assert(!strcmp(check.status,"RAW"));
        const uint8_t bad[5]={0x41,pid,128,144,128};
        assert(!j1979_can_classify_read(q,2,bad,sizeof(bad),&check));
        assert(!strcmp(check.detail,"INVALID_PID_WIDTH"));
        const uint8_t fq[3]={2,pid,0}, fr[5]={0x42,pid,0,128,144};
        assert(j1979_can_classify_read(fq,3,fr,sizeof(fr),&check));
        const uint8_t wrong_frame[5]={0x42,pid,1,128,144};
        assert(!j1979_can_classify_read(fq,3,wrong_frame,sizeof(wrong_frame),&check));
    }
    // Known status and compound widths apply to frozen data, without
    // deriving live sensor state or scaling from the frozen response.
    for(const auto& item:std::array<std::array<unsigned,2>,8>{{{0x03,2},{0x18,2},{0x51,1},{0x65,2},{0x64,5},{0x66,5},{0x88,13},{0xa3,9}}}){
        const uint8_t q[]{2,static_cast<uint8_t>(item[0]),0};
        std::array<uint8_t,18> response{};
        response[0]=0x42;response[1]=q[1];
        for(unsigned n=1;n<=14;++n){
            assert(j1979_can_classify_read(q,3,response.data(),3+n,&check)==(n==item[1]));
        }
    }
    const uint8_t qfreeze[]{2,0x21,0},rfreeze[]{0x42,0x21,0,0x01,0x02};
    assert(j1979_can_classify_read(qfreeze,3,rfreeze,sizeof(rfreeze),&check));
    assert(!j1979_can_classify_read(qfreeze,3,rfreeze,4,&check));
    const uint8_t q50[]{1,0x50},r50[]{0x41,0x50,1,0,0,1};
    assert(!j1979_can_classify_read(q50,2,r50,sizeof(r50),&check));
    assert(!strcmp(check.detail,"INVALID_PID50_CONFIGURATION"));
    assert(!j1979_can_classify_read(q50,2,r50,3,&check));
    // All five inventory services share the same exact bitmap contract.
    for(uint8_t service:{uint8_t(1),uint8_t(2),uint8_t(6),uint8_t(8),uint8_t(9)}){
        const size_t count=service==2?3u:2u;
        for(unsigned base=0;base<=0xe0;base+=32){
            const uint8_t q[]{service,static_cast<uint8_t>(base),0};
            uint8_t reply[8]{static_cast<uint8_t>(service+0x40),q[1]};
            for(unsigned tail=0;tail<256;++tail){
                reply[count+3]=static_cast<uint8_t>(tail);
                const bool valid=base!=0xe0||(tail&1)==0;
                assert(j1979_can_classify_read(q,count,reply,count+4,&check)==valid);
                if(!valid)assert(!strcmp(check.detail,"INVALID_SUPPORT_BITMAP"));
                else assert(!strcmp(check.status,"RAW"));
            }
            assert(!j1979_can_classify_read(q,count,reply,count+3,&check));
            assert(!j1979_can_classify_read(q,count,reply,count+5,&check));
        }
    }
    const uint8_t q01[]{1,1};
    for(unsigned value=0;value<256;++value){
        const auto v=static_cast<uint8_t>(value);
        const uint8_t a[]{0x41,1,v,0,0,0},b[]{0x41,1,0,v,0,0};
        assert(j1979_can_classify_read(q01,2,a,sizeof(a),&check));
        assert(j1979_can_classify_read(q01,2,b,sizeof(b),&check)==((v&0x80)==0));
        for(uint8_t ignition:{uint8_t(0),uint8_t(8)}){
            const unsigned mask=ignition?0x14:0x10;
            const uint8_t c[]{0x41,1,0,ignition,v,0},d[]{0x41,1,0,ignition,0,v};
            const bool valid=(v&mask)==0;
            assert(j1979_can_classify_read(q01,2,c,sizeof(c),&check)==valid);
            assert(j1979_can_classify_read(q01,2,d,sizeof(d),&check)==valid);
            if(!valid)assert(!strcmp(check.detail,"INVALID_READINESS_RECORD"));
        }
    }
    const uint8_t q41[]{1,0x41},r41[]{0x41,0x41,1,0,0,0};
    assert(!j1979_can_classify_read(q41,2,r41,sizeof(r41),&check));
    assert(!strcmp(check.detail,"INVALID_DRIVE_CYCLE_RECORD"));
    // The physical CAN campaign must enforce the same Mode 09 data rules
    // before labelling any received application data as an observation.
    const uint8_t qcal[2]={9,4},qcvn[2]={9,6},qname[2]={9,10};
    uint8_t cal[19]={0x49,4,1};
    memcpy(cal+3,"CALID123",8);
    assert(j1979_can_classify_read(qcal,2,cal,sizeof(cal),&check));
    assert(!strcmp(check.status,"RAW"));
    cal[8]=0;
    assert(!j1979_can_classify_read(qcal,2,cal,sizeof(cal),&check));
    assert(!strcmp(check.detail,"INVALID_MODE09_DATA"));
    uint8_t number[7]={0x49,6,1,1,2,3,4};
    assert(j1979_can_classify_read(qcvn,2,number,sizeof(number),&check));
    number[2]=0;
    assert(!j1979_can_classify_read(qcvn,2,number,sizeof(number),&check));
    // The current Linux acquisition accepts the entire count byte;
    // historical admission retains its original 16/64 bounds.
    for(const unsigned type:{4u,6u}){
        const unsigned width=type==4?16u:4u,limit=type==4?16u:64u;
        const uint8_t req[]{9,static_cast<uint8_t>(type)};
        for(unsigned count=1;count<=255;++count){
            std::vector<uint8_t> payload(3+width*count,type==4?'A':0);
            payload[0]=0x49;payload[1]=req[1];payload[2]=static_cast<uint8_t>(count);
            assert(j1979_can_classify_live_read(req,2,payload.data(),payload.size(),&check));
            assert(!strcmp(check.status,"RAW"));
            assert(j1979_can_classify_read(req,2,payload.data(),payload.size(),&check)==(count<=limit));
            assert(!j1979_can_classify_live_read(req,2,payload.data(),payload.size()-1,&check));
            payload.push_back(0);
            assert(!j1979_can_classify_live_read(req,2,payload.data(),payload.size(),&check));
        }
    }
    std::vector<uint8_t> long_cal(4083,'A');
    long_cal[0]=0x49;long_cal[1]=4;long_cal[2]=255;
    std::fill(long_cal.end()-16,long_cal.end(),' ');
    assert(!j1979_can_classify_live_read(qcal,2,long_cal.data(),long_cal.size(),&check));
    assert(!strcmp(check.detail,"INVALID_MODE09_EMPTY_IDENTITY"));
    std::fill(long_cal.end()-16,long_cal.end(),'A');long_cal[4081]=0;
    assert(!j1979_can_classify_live_read(qcal,2,long_cal.data(),long_cal.size(),&check));
    long_cal[4081]='A';long_cal[4082]=0;
    assert(j1979_can_classify_live_read(qcal,2,long_cal.data(),long_cal.size(),&check));
    uint8_t label[23]={0x49,10,1};
    memcpy(label+3,"ECM1-",5);
    memcpy(label+8,"Powertrain",10);
    assert(j1979_can_classify_read(qname,2,label,sizeof(label),&check));
    label[7]='/';
    assert(!j1979_can_classify_read(qname,2,label,sizeof(label),&check));
    const uint8_t qvin[2]={9,2};
    uint8_t observed_vin[20]={0x49,2,1};
    memcpy(observed_vin+3,"1G1FA1RXXR0123456",17);
    assert(j1979_can_classify_read(qvin,2,observed_vin,sizeof(observed_vin),&check));
    observed_vin[19]='Q';
    assert(!j1979_can_classify_read(qvin,2,observed_vin,sizeof(observed_vin),&check));
    assert(!strcmp(check.detail,"INVALID_MODE09_DATA"));
    assert(!j1979_can_classify_read(bad1,1,r6,sizeof(r6),&check));
    assert(!strcmp(check.detail,"UNSAFE_SERVICE_REJECTED"));

    stub s{}; s.current=true;
    j1979_can_plan p=plan(&s);
    j1979_can_result refused{};
    j1979_can_plan missing=p;
    missing.current=NULL;
    assert(j1979_can_scan(&missing,&refused)!=0);
    assert(refused.steps==NULL);
    missing=p;missing.expected_vin="";
    assert(j1979_can_scan(&missing,&refused)!=0);
    assert(refused.steps==NULL);
    missing=p;missing.expected_vin="NOT-A-VIN";
    assert(j1979_can_scan(&missing,&refused)!=0);
    assert(refused.steps==NULL);
    j1979_can_result r{};
    assert(j1979_can_scan(&p,&r)==0);
    assert(r.completed && r.vin_valid && !strcmp(r.observed_vin,vin));
    assert(!strcmp(r.vin_match,"MATCH"));
    assert(r.step_count==11);
    assert(s.count==11);
    assert(r.final_vin_valid && r.final_vin_checked);
    assert(!strcmp(r.final_vin,vin) && !strcmp(r.final_vin_match,"MATCH"));
    assert(r.advertised_count[1]==1);
    assert(r.inventory_state[1]==1 && r.inventory_state[2]==0);
    assert(!r.freeze_present && r.freeze_trigger_verified);
    for (unsigned i=0;i<s.count;++i)
        assert(!(s.emitted[i][0]==4 || (s.emitted[i][0]==8 && s.emitted[i][1]!=0)));
    // Invalid external result metadata must be rejected before any output,
    // even if the step pointer only references one allocated record.
    const auto rejects_report=[&](const j1979_can_result& candidate){
        FILE* rejected=tmpfile();assert(rejected);
        assert(!j1979_can_write_json(rejected,&p,&candidate,"vcan0"));
        assert(ftell(rejected)==0);
        fclose(rejected);
    };
    auto invalid=r;
    invalid.step_count=J1979_CAN_MAX_STEPS+1u;
    rejects_report(invalid);
    invalid=r;
    memset(invalid.vin_match,'X',sizeof(invalid.vin_match));
    rejects_report(invalid);
    invalid=r;
    invalid.observed_vin[17]='X';
    rejects_report(invalid);
    invalid=r;
    memcpy(invalid.observed_vin,"2G1FA1RXXR0123456",18);
    rejects_report(invalid);
    invalid=r;
    memcpy(invalid.final_vin,"2G1FA1RXXR0123456",18);
    rejects_report(invalid);
    invalid=r;invalid.final_vin_checked=false;
    rejects_report(invalid);
    invalid=r;invalid.final_vin_valid=false;
    rejects_report(invalid);
    invalid=r;strcpy(invalid.stop_reason,"CONTEXT_CHANGED");
    rejects_report(invalid);
    invalid=r;invalid.cancelled=true;
    rejects_report(invalid);
    // Aggregate metadata must match independently replayed observations.
    invalid=r;invalid.advertised[1][0x0d]=1;++invalid.advertised_count[1];
    rejects_report(invalid);
    invalid=r;invalid.inventory_state[8]=2;
    rejects_report(invalid);
    invalid=r;invalid.advertised_count[1]=0;
    rejects_report(invalid);
    invalid=r;invalid.advertised[0][1]=1;
    rejects_report(invalid);
    invalid=r;invalid.freeze_present=true;
    rejects_report(invalid);
    invalid=r;invalid.freeze_trigger_verified=false;
    rejects_report(invalid);
    invalid=r;++invalid.failed_responses;
    rejects_report(invalid);
    invalid=r;++invalid.negative_responses;
    rejects_report(invalid);
    invalid=r;++invalid.timeout_responses;
    rejects_report(invalid);
    invalid=r;--invalid.step_count;
    rejects_report(invalid);
    // Even mutually consistent claimed VIN strings cannot replace the
    // observed 49 02 application bytes.
    auto false_identity_plan=p;
    false_identity_plan.expected_vin="2G1FA1RXXR0123456";
    invalid=r;
    memcpy(invalid.observed_vin,false_identity_plan.expected_vin,18);
    memcpy(invalid.final_vin,false_identity_plan.expected_vin,18);
    FILE* false_identity=tmpfile();assert(false_identity);
    assert(!j1979_can_write_json(false_identity,&false_identity_plan,&invalid,"vcan0"));
    assert(ftell(false_identity)==0);fclose(false_identity);
    // A complete bitmap alone cannot prove that every advertised data
    // member was actually requested. Keep the original result ownership.
    std::vector<j1979_can_step> copied(r.steps,r.steps+r.step_count);
    const auto member=std::find_if(copied.begin(),copied.end(),[](const auto& step){
        return step.request_size==2&&step.request[0]==1&&step.request[1]==1;
    });
    assert(member!=copied.end());
    const auto member_index=static_cast<size_t>(member-copied.begin());
    copied.erase(member);
    invalid=r;invalid.steps=copied.data();invalid.step_count=copied.size();
    rejects_report(invalid);
    copied.assign(r.steps,r.steps+r.step_count);
    const auto repeated_member=copied[member_index];
    copied.insert(copied.begin()+member_index,repeated_member);
    invalid.steps=copied.data();invalid.step_count=copied.size();
    rejects_report(invalid);
    copied.assign(r.steps,r.steps+r.step_count);
    uint8_t unadvertised_reply[]={0x41,0x0d,42};
    copied[member_index].request[1]=0x0d;
    copied[member_index].response=unadvertised_reply;
    copied[member_index].response_size=sizeof(unadvertised_reply);
    invalid.steps=copied.data();invalid.step_count=copied.size();
    rejects_report(invalid);
    copied.assign(r.steps,r.steps+r.step_count);
    std::swap(copied[member_index-1],copied[member_index]);
    invalid.steps=copied.data();invalid.step_count=copied.size();
    rejects_report(invalid);
    copied.assign(r.steps,r.steps+r.step_count);
    copied.erase(copied.begin()+1); // Mode 03 omitted.
    invalid.steps=copied.data();invalid.step_count=copied.size();
    rejects_report(invalid);
    auto wrong_plan=p;
    wrong_plan.expected_vin=nullptr;
    FILE* refused_output=tmpfile();assert(refused_output);
    assert(!j1979_can_write_json(refused_output,&wrong_plan,&r,"vcan0"));
    assert(ftell(refused_output)==0);fclose(refused_output);
    wrong_plan=p;wrong_plan.rx=0x7e9;
    refused_output=tmpfile();assert(refused_output);
    assert(!j1979_can_write_json(refused_output,&wrong_plan,&r,"vcan0"));
    assert(ftell(refused_output)==0);fclose(refused_output);
    auto bad_step=r.steps[0];
    invalid=r;invalid.steps=&bad_step;invalid.step_count=1;
    bad_step.request_size=sizeof(bad_step.request)+1;
    rejects_report(invalid);
    bad_step=r.steps[0];bad_step.response_size=J1979_CAN_MAX_PAYLOAD+1u;
    rejects_report(invalid);
    // Reject contradictory positive claims before emitting even a header.
    auto reject_claim=[&](std::initializer_list<uint8_t> request,
                          std::initializer_list<uint8_t> response,
                          const char* status,const char* detail=""){
        uint8_t bytes[32]{};
        bad_step={};
        bad_step.request_size=static_cast<uint8_t>(request.size());
        memcpy(bad_step.request,request.begin(),request.size());
        memcpy(bytes,response.begin(),response.size());
        bad_step.response=bytes;bad_step.response_size=response.size();
        snprintf(bad_step.status,sizeof(bad_step.status),"%s",status);
        snprintf(bad_step.detail,sizeof(bad_step.detail),"%s",detail);
        auto claim=r;claim.steps=&bad_step;claim.step_count=1;
        rejects_report(claim);
    };
    reject_claim({1,0x0c},{0x41,0x0c,0x12},"RAW");
    reject_claim({1,0x0c},{0x41,0x0d,0x12,0x34},"RAW");
    reject_claim({1,0x65},{0x41,0x65,0x10,0},"RAW");
    reject_claim({1,0xa1},{0x41,0xa1,1},"PASSED");
    reject_claim({6,0},{0x46,0,0x80},"PASSED");
    reject_claim({8,0xe0},{0x48,0xe0,0,0,0,1},"PASSED");
    reject_claim({9,2},{0x49,2,1,'X'},"PASSED");
    reject_claim({2,2,0},{0x42,2,1,0,0},"PASSED");
    reject_claim({3},{0x43,1,0,0},"PASSED");
    reject_claim({7},{0x7f,7,0x11},"NOT_TESTED","NRC_12");
    reject_claim({7},{0x7f,7,0x78},"NOT_TESTED","NRC_78");
    reject_claim({4},{0x44},"FAILED");
    reject_claim({1,5},{0x41,5,0},"UNKNOWN");
    bad_step=r.steps[0];bad_step.response=nullptr;bad_step.response_size=1;
    rejects_report(invalid);
    bad_step=r.steps[0];memset(bad_step.status,'X',sizeof(bad_step.status));
    rejects_report(invalid);
    bad_step=r.steps[0];memset(bad_step.detail,'X',sizeof(bad_step.detail));
    rejects_report(invalid);

    FILE *output=tmpfile();assert(output);
    assert(j1979_can_write_json(output,&p,&r,"vcan0"));
    rewind(output);char text[8192]={0};
    size_t read_size=fread(text,1,sizeof(text)-1,output);
    assert(read_size>0 && strstr(text,"\"vin_match\":\"MATCH\""));
    assert(strstr(text,"\"MODE_04_CLEAR\""));
    assert(strstr(text,"\"final_vin_match\":\"MATCH\""));
    assert(strstr(text,"\"final_vin_checked\":true"));
    assert(strstr(text,"\"readiness\":{\"mil_on\":false,\"confirmed_dtc_count\":0"));
    assert(strstr(text,"\"advertised_control_tests\":[]"));
    fclose(output);
    // Port the Python test_cli_preserves_observations_on_close_failure:
    // the physical channel may fail to close after all replies were read.
    // Keep every immutable wire observation and valid VIN evidence, but
    // withdraw successful campaign completion before serializing JSON.
    const size_t observed_count=r.step_count;
    const uint8_t observed_response_first=r.steps[0].response[0];
    j1979_can_note_transport_close_failure(&r);
    assert(!r.completed&&!strcmp(r.stop_reason,"TRANSPORT_CLOSE_ERROR"));
    assert(r.step_count==observed_count&&r.vin_valid&&r.final_vin_valid&&
           !strcmp(r.observed_vin,vin)&&!strcmp(r.final_vin,vin));
    assert(r.steps[0].response&&r.steps[0].response[0]==observed_response_first);
    output=tmpfile();assert(output);
    assert(j1979_can_write_json(output,&p,&r,"vcan0"));
    rewind(output);memset(text,0,sizeof(text));
    assert(fread(text,1,sizeof(text)-1,output)>0);
    assert(strstr(text,"\"completed\":false")&&
           strstr(text,"\"stop_reason\":\"TRANSPORT_CLOSE_ERROR\"")&&
           strstr(text,"\"observed_vin\":\"1G1FA1RXXR0123456\"")&&
           strstr(text,"\"final_vin\":\"1G1FA1RXXR0123456\"")&&
           strstr(text,"\"physical_vehicle_verified\":false"));
    assert(strstr(text,"\"request_hex\":\"0902\"")&&
           strstr(text,"\"request_hex\":\"03\""));
    fclose(output);
    j1979_can_result_free(&r);

    // Python legacy CAN "RAW InfoType" parity: Mode09 count values and
    // Mode08 advertised controls are observations, not actuation rights.
    s=stub{};s.current=true;
    s.info_count_available=true;s.mode08_control_available=true;
    p=plan(&s);assert(j1979_can_scan(&p,&r)==0);
    assert(r.completed&&r.advertised_count[8]==1&&r.advertised[8][1]);
    bool saw_count=false,saw_mode08_page=false;
    for(size_t i=0;i<r.step_count;++i){
        const auto& step=r.steps[i];
        if(step.request[0]==8){
            assert(step.request_size==2&&step.request[1]==0);
            saw_mode08_page=true;
        }
        if(step.request_size==2&&step.request[0]==9&&step.request[1]==1){
            assert(!strcmp(step.status,"RAW")&&step.response_size==3&&
                   step.response[0]==0x49&&step.response[1]==1&&step.response[2]==1);
            saw_count=true;
        }
        assert(step.request[0]!=4);
    }
    assert(saw_count&&saw_mode08_page);
    output=tmpfile();assert(output);
    assert(j1979_can_write_json(output,&p,&r,"vcan0"));
    rewind(output);memset(text,0,sizeof(text));
    assert(fread(text,1,sizeof(text)-1,output)>0);
    assert(strstr(text,"\"request_hex\":\"0901\"")&&
           strstr(text,"\"response_hex\":\"490101\""));
    assert(strstr(text,"\"completed\":true")&&
           strstr(text,"\"MODE_08_CONTROL\"")&&
           strstr(text,"\"advertised_control_tests\":[1]")&&
           strstr(text,"\"mode08_tid_events\"")&&strstr(text,"\"tid\":1,\"status\":\"SUPPORTED_VERIFIED\"")&&
           strstr(text,"\"tid\":2,\"status\":\"UNSUPPORTED\""));
    fclose(output);j1979_can_result_free(&r);

    // Generic events must retain the actual support page, never a
    // synthetic TID activation. The unknown future controls stay provisional.
    s=stub{};s.current=true;s.mode08_continuation=true;
    p=plan(&s);assert(j1979_can_scan(&p,&r)==0);
    assert(r.completed&&r.advertised[8][2]&&r.advertised[8][4]&&r.advertised[8][33]);
    for(size_t i=0;i<r.step_count;++i)if(r.steps[i].request[0]==8)
        assert(r.steps[i].request_size==2&&(r.steps[i].request[1]==0||r.steps[i].request[1]==0x20));
    output=tmpfile();assert(output);
    assert(j1979_can_write_json(output,&p,&r,"vcan0"));
    rewind(output);memset(text,0,sizeof(text));
    assert(fread(text,1,sizeof(text)-1,output)>0);
    assert(strstr(text,"\"tid\":4,\"status\":\"PROVISIONAL_UNVERIFIED\"")&&
           strstr(text,"\"tid\":33,\"status\":\"PROVISIONAL_UNVERIFIED\"")&&
           strstr(text,"\"raw_response\":\"482080000000\""));
    fclose(output);j1979_can_result_free(&r);

    // The pure read-only scanner may discover the first VIN on an already
    // pinned physical channel; the interactive CLI still requires --vin.
    s = stub{}; s.current=true;
    p=plan(&s);p.expected_vin=NULL;
    assert(j1979_can_scan(&p,&r)==0);
    assert(r.completed && r.vin_valid && r.final_vin_valid);
    assert(!strcmp(r.observed_vin,vin) && !strcmp(r.final_vin,vin));
    assert(!strcmp(r.vin_match,"NOT_REQUESTED"));
    assert(!strcmp(r.final_vin_match,"MATCH"));
    assert(s.count==11);
    output=tmpfile();assert(output);
    assert(j1979_can_write_json(output,&p,&r,"vcan0"));
    rewind(output);memset(text,0,sizeof(text));
    assert(fread(text,1,sizeof(text)-1,output)>0);
    assert(strstr(text,"\"declared_vin\":null"));
    assert(strstr(text,"\"vin_match\":\"NOT_REQUESTED\""));
    assert(strstr(text,"\"readiness\":null"));
    fclose(output);j1979_can_result_free(&r);

    // A valid but different VIN is observational evidence, not a mismatch
    // against a declaration the caller never made.
    s = stub{}; s.current=true; s.force_bad_vin=true;
    p=plan(&s);p.expected_vin=NULL;
    assert(j1979_can_scan(&p,&r)==0);
    assert(r.completed && !strcmp(r.observed_vin,"1FA6P8TH0L5100000"));
    assert(!strcmp(r.vin_match,"NOT_REQUESTED"));
    j1979_can_result_free(&r);

    // Malformed observed identity must stop all further ECU requests.
    s = stub{}; s.current=true; s.force_malformed_vin=true;
    p=plan(&s);p.expected_vin=NULL;
    assert(j1979_can_scan(&p,&r)==0);
    assert(!r.completed && !strcmp(r.stop_reason,"VIN_UNVERIFIED"));
    assert(s.count==1);j1979_can_result_free(&r);

    // Final identity continuity is mandatory even without a supplied VIN.
    s = stub{}; s.current=true; s.force_final_vin_mismatch=true;
    p=plan(&s);p.expected_vin=NULL;
    assert(j1979_can_scan(&p,&r)==0);
    assert(!r.completed && !strcmp(r.stop_reason,"VIN_CHANGED"));
    assert(!strcmp(r.final_vin_match,"MISMATCH"));
    assert(s.count==11);
    output=tmpfile();assert(output);
    assert(j1979_can_write_json(output,&p,&r,"vcan0"));
    rewind(output);memset(text,0,sizeof(text));
    assert(fread(text,1,sizeof(text)-1,output)>0);
    assert(strstr(text,"\"readiness\":null"));
    fclose(output);j1979_can_result_free(&r);

    s = stub{}; s.current=true; s.force_bad_vin=true;
    p=plan(&s);assert(j1979_can_scan(&p,&r)==0);
    assert(!r.completed && !strcmp(r.stop_reason,"VIN_MISMATCH"));
    assert(s.count==1);j1979_can_result_free(&r);
    s = stub{}; s.current=true; s.force_dtc=true;
    p=plan(&s);assert(j1979_can_scan(&p,&r)==0);
    assert(r.completed && r.step_count==11);
    output=tmpfile();assert(output);
    assert(j1979_can_write_json(output,&p,&r,"vcan0"));
    rewind(output);memset(text,0,sizeof(text));
    assert(fread(text,1,sizeof(text)-1,output)>0);
    assert(strstr(text,"\"dtc_codes\":[\"P0301\"]"));
    fclose(output);j1979_can_result_free(&r);
    s = stub{}; s.current=true; s.force_monitor=true;
    p=plan(&s);assert(j1979_can_scan(&p,&r)==0);
    assert(r.completed);
    output=tmpfile();assert(output);
    assert(j1979_can_write_json(output,&p,&r,"vcan0"));
    rewind(output);memset(text,0,sizeof(text));
    assert(fread(text,1,sizeof(text)-1,output)>0);
    assert(strstr(text,"\"monitor_records\":[{\"record_index\":0"));
    assert(strstr(text,"\"unit_scaling_id\":7"));
    assert(strstr(text,"\"numeric_relation\":\"WITHIN\""));
    assert(strstr(text,"\"monitor_verdict\":null"));
    fclose(output);j1979_can_result_free(&r);
    for(const bool malformed:{false,true}){
        s=stub{};s.current=true;s.fuel_status=true;s.truncate_status=malformed;
        p=plan(&s);assert(j1979_can_scan(&p,&r)==0&&r.completed==!malformed);
        bool found_status=false;
        for(size_t i=0;i<r.step_count;++i){
            const auto& step=r.steps[i];
            if(step.request_size!=2||step.request[0]!=1||step.request[1]!=3)continue;
            assert(!strcmp(step.status,malformed?"FAILED":"RAW"));
            found_status=true;
        }
        assert(found_status);
        output=tmpfile();assert(output);
        assert(j1979_can_write_json(output,&p,&r,"vcan0"));
        rewind(output);memset(text,0,sizeof(text));
        assert(fread(text,1,sizeof(text)-1,output)>0);
        if(malformed)assert(strstr(text,"\"status_records\":[]"));
        else{
            assert(strstr(text,"\"raw_encoded\":2,\"state\":\"CLOSED_FEEDBACK\""));
            assert(strstr(text,"\"raw_encoded\":8,\"state\":\"OPEN_FAULT\""));
        }
        fclose(output);j1979_can_result_free(&r);
    }
    for(const bool malformed:{false,true}){
        s=stub{};s.current=true;s.coolant_pair=true;s.bad_coolant_mask=malformed;
        p=plan(&s);assert(j1979_can_scan(&p,&r)==0&&r.completed==!malformed);
        unsigned readings=0;
        for(size_t i=0;i<r.step_count;++i){
            const auto& step=r.steps[i];
            if(step.request_size!=2||step.request[0]!=1||step.request[1]!=0x67)continue;
            ++readings;assert(!strcmp(step.status,malformed?"FAILED":"RAW"));
        }
        assert(readings==1);
        output=tmpfile();assert(output);assert(j1979_can_write_json(output,&p,&r,"vcan0"));
        rewind(output);memset(text,0,sizeof(text));
        assert(fread(text,1,sizeof(text)-1,output)>0);
        if(malformed)assert(strstr(text,"\"multi_signal_records\":[]"));
        else{
            const auto* fields=strstr(text,"\"multi_signal_records\":[{\"request_hex\":\"0167\"");
            assert(fields&&strstr(fields,"\"number\":50")&&strstr(fields,"\"number\":0"));
        }
        fclose(output);j1979_can_result_free(&r);
    }
    // Migration of the Python PID A6 recipe: respect the support pages
    // and exact width, and verify the reported kilometre projection.
    for(unsigned variant=0;variant<3;++variant){
        s=stub{};s.current=true;s.odometer_pages=true;
        s.advertise_odometer=variant!=0;s.truncate_odometer=variant==2;
        p=plan(&s);
        assert(j1979_can_scan(&p,&r)==0&&r.completed==(variant!=2));
        unsigned readings=0;
        for(size_t i=0;i<r.step_count;++i){
            const auto& step=r.steps[i];
            if(step.request_size!=2||step.request[0]!=1||step.request[1]!=0xa6)continue;
            ++readings;
            assert(!strcmp(step.status,variant==2?"FAILED":"RAW"));
            assert(step.response_size==(variant==2?5u:6u));
        }
        assert(readings==(s.advertise_odometer?1u:0u));
        output=tmpfile();assert(output);assert(j1979_can_write_json(output,&p,&r,"vcan0"));
        rewind(output);memset(text,0,sizeof(text));
        assert(fread(text,1,sizeof(text)-1,output)>0);
        const auto* decoded=strstr(text,"\"name\":\"odometer\"");
        if(variant==1)assert(decoded&&strstr(decoded,"123456.7")&&strstr(decoded,"\"unit\":\"km\""));
        else assert(!decoded);
        fclose(output);j1979_can_result_free(&r);
    }
    s = stub{}; s.current=true; s.force_info=true;
    p=plan(&s);assert(j1979_can_scan(&p,&r)==0);
    assert(r.completed && r.inventory_state[9]==1);
    output=tmpfile();assert(output);
    assert(j1979_can_write_json(output,&p,&r,"vcan0"));
    rewind(output);memset(text,0,sizeof(text));
    assert(fread(text,1,sizeof(text)-1,output)>0);
    assert(strstr(text,"\"vehicle_info\":{\"info_type\":8"));
    assert(strstr(text,"\"general_denominator\":10"));
    assert(strstr(text,"\"ignition_cycles\":20"));
    assert(strstr(text,"\"ratio\":0.5"));
    assert(strstr(text,"\"vehicle_info\":{\"info_type\":13"));
    assert(strstr(text,"ECU-CAMARO-ENG1"));
    fclose(output);j1979_can_result_free(&r);
    s = stub{}; s.current=true; s.force_info=true; s.truncate_info=true;
    p=plan(&s);assert(j1979_can_scan(&p,&r)==0);
    assert(!r.completed);
    bool found_bad_info=false;
    for(size_t i=0;i<r.step_count;++i){
        const auto& step=r.steps[i];
        if(step.request_size!=2||step.request[0]!=9||step.request[1]!=8)continue;
        assert(!strcmp(step.status,"FAILED")&&!strcmp(step.detail,"INVALID_MODE09_INFO"));
        assert(step.response_size==34);
        found_bad_info=true;
    }
    assert(found_bad_info);
    output=tmpfile();assert(output);
    assert(j1979_can_write_json(output,&p,&r,"vcan0"));
    rewind(output);memset(text,0,sizeof(text));
    assert(fread(text,1,sizeof(text)-1,output)>0);
    assert(!strstr(text,"\"vehicle_info\":{\"info_type\":8"));
    fclose(output);j1979_can_result_free(&r);
    // Mode 09 counters remain raw and exact, but their calculated ratio is
    // not attributed to an ECU when the reference VIN is unknown.
    s = stub{}; s.current=true; s.force_info=true;
    p=plan(&s);p.expected_vin=NULL;
    assert(j1979_can_scan(&p,&r)==0);
    assert(r.completed && r.inventory_state[9]==1);
    output=tmpfile();assert(output);
    assert(j1979_can_write_json(output,&p,&r,"vcan0"));
    rewind(output);memset(text,0,sizeof(text));
    assert(fread(text,1,sizeof(text)-1,output)>0);
    assert(strstr(text,"\"vehicle_info\":{\"info_type\":8"));
    assert(strstr(text,"\"general_denominator\":10"));
    assert(strstr(text,"\"ignition_cycles\":20"));
    assert(strstr(text,"\"ratio\":null"));
    assert(!strstr(text,"\"ratio\":0.5"));
    fclose(output);j1979_can_result_free(&r);

    // Discovery without a reference VIN is raw evidence. Even a complete
    // scan must not attribute an interpreted RPM value or an ECU context.
    s = stub{}; s.current=true; s.force_measurement=true;
    p=plan(&s);p.expected_vin=NULL;
    assert(j1979_can_scan(&p,&r)==0);
    assert(r.completed && !strcmp(r.vin_match,"NOT_REQUESTED"));
    output=tmpfile();assert(output);
    assert(j1979_can_write_json(output,&p,&r,"vcan0"));
    rewind(output);memset(text,0,sizeof(text));
    assert(fread(text,1,sizeof(text)-1,output)>0);
    assert(strstr(text,"\"request_hex\":\"010C\""));
    assert(strstr(text,"\"response_hex\":\"410C1AF8\""));
    const char *rpm_discovery=strstr(text,"\"name\":\"engine-rpm\"");
    assert(rpm_discovery && strstr(rpm_discovery,"\"number\":null"));
    assert(strstr(text,"\"identity_rechecked\":false"));
    fclose(output);j1979_can_result_free(&r);

    // Mode 06 monitor records preserve encoded values but no interpreted
    // physical scaling until the declared VIN has been checked twice.
    s = stub{}; s.current=true; s.force_monitor=true;
    p=plan(&s);p.expected_vin=NULL;
    assert(j1979_can_scan(&p,&r)==0);
    assert(r.completed);
    output=tmpfile();assert(output);
    assert(j1979_can_write_json(output,&p,&r,"vcan0"));
    rewind(output);memset(text,0,sizeof(text));
    assert(fread(text,1,sizeof(text)-1,output)>0);
    const char *monitor_discovery=strstr(text,"\"monitor_records\":[{\"record_index\":0");
    assert(monitor_discovery && strstr(monitor_discovery,"\"unit_scaling_id\":7"));
    assert(strstr(monitor_discovery,"\"scaled\":null"));
    assert(!strstr(monitor_discovery,"\"numeric_relation\":\"WITHIN\""));
    fclose(output);j1979_can_result_free(&r);

    s = stub{}; s.current=true; s.force_measurement=true;
    p=plan(&s);assert(j1979_can_scan(&p,&r)==0);
    assert(r.completed);
    output=tmpfile();assert(output);
    assert(j1979_can_write_json(output,&p,&r,"vcan0"));
    rewind(output);memset(text,0,sizeof(text));
    assert(fread(text,1,sizeof(text)-1,output)>0);
    assert(strstr(text,"\"measurement\":{\"mode\":1,\"pid\":12"));
    assert(strstr(text,"\"name\":\"engine-rpm\""));
    assert(strstr(text,"\"number\":1726"));
    fclose(output);j1979_can_result_free(&r);
    // An identity change on the final VIN must not leave any previously
    // observed physical measurement attributed to the old ECU identity.
    s = stub{}; s.current=true;
    s.force_final_vin_mismatch=true;s.force_measurement=true;
    p=plan(&s);assert(j1979_can_scan(&p,&r)==0);
    assert(!r.completed && !strcmp(r.stop_reason,"VIN_CHANGED"));
    assert(!strcmp(r.final_vin_match,"MISMATCH"));
    assert(s.count==12);
    output=tmpfile();assert(output);
    assert(j1979_can_write_json(output,&p,&r,"vcan0"));
    rewind(output);memset(text,0,sizeof(text));
    assert(fread(text,1,sizeof(text)-1,output)>0);
    assert(strstr(text,"\"response_hex\":\"410C1AF8\""));
    const char *late_mismatch_rpm=strstr(text,"\"name\":\"engine-rpm\"");
    assert(late_mismatch_rpm && strstr(late_mismatch_rpm,"\"number\":null"));
    assert(strstr(text,"\"identity_rechecked\":false"));
    fclose(output);j1979_can_result_free(&r);
    s=stub{};s.current=true;s.force_monitor=true;s.conflicting_monitor=true;
    p=plan(&s);assert(j1979_can_scan(&p,&r)==0);
    assert(!r.completed&&!strcmp(r.stop_reason,"INVALID_MODE06_SELECTED_DATA"));
    const auto& bad_monitor=r.steps[r.step_count-1];
    assert(bad_monitor.request[0]==6&&bad_monitor.request[1]==0x21&&
        bad_monitor.response_size==19&&!strcmp(bad_monitor.status,"FAILED")&&
        !strcmp(bad_monitor.detail,"INVALID_MODE06_SELECTED_DATA"));
    assert(s.emitted[s.count-1][0]==6&&s.emitted[s.count-1][1]==0x21);
    output=tmpfile();assert(output);
    assert(j1979_can_write_json(output,&p,&r,"vcan0"));
    fclose(output);j1979_can_result_free(&r);
    s = stub{}; s.current=true; s.force_partial_mode06=true;
    p=plan(&s);assert(j1979_can_scan(&p,&r)==0);
    assert(!r.completed && !strcmp(r.stop_reason,"INVENTORY_INCOMPLETE"));
    assert(r.timeout_responses==1);j1979_can_result_free(&r);
    s = stub{}; s.current=true; s.force_nrc=true;
    p=plan(&s);assert(j1979_can_scan(&p,&r)==0);
    assert(!r.completed && !strcmp(r.stop_reason,"OBSERVATION_INCOMPLETE"));
    assert(r.negative_responses==1);j1979_can_result_free(&r);
    // Remaining Python J1979 regression: do not turn malformed VIN/DTC,
    // pending-only NRCs or a PID-swapped RPM into verified observations.
    s=stub{};s.current=true;s.truncate_vin=true;
    p=plan(&s);assert(j1979_can_scan(&p,&r)==0);
    assert(!r.completed&&!r.vin_valid&&
           !strcmp(r.stop_reason,"VIN_UNVERIFIED")&&s.count==1);
    assert(r.step_count==1&&r.steps[0].response_size==3&&
           !strcmp(r.steps[0].status,"FAILED"));
    j1979_can_result_free(&r);

    s=stub{};s.current=true;s.truncate_dtc=true;
    p=plan(&s);assert(j1979_can_scan(&p,&r)==0);
    assert(!r.completed&&!strcmp(r.stop_reason,"OBSERVATION_INCOMPLETE"));
    assert(r.step_count==11&&r.steps[1].request[0]==3&&
           !strcmp(r.steps[1].status,"FAILED")&&
           !strcmp(r.steps[1].detail,"INVALID_DTC_RECORDS"));
    output=tmpfile();assert(output);
    assert(j1979_can_write_json(output,&p,&r,"vcan0"));
    rewind(output);memset(text,0,sizeof(text));
    assert(fread(text,1,sizeof(text)-1,output)>0);
    assert(strstr(text,"\"response_hex\":\"43010000\""));
    assert(!strstr(text,"\"dtc_codes\":[\"P0000\"]"));
    fclose(output);j1979_can_result_free(&r);

    s=stub{};s.current=true;s.pending_nrc=true;
    p=plan(&s);assert(j1979_can_scan(&p,&r)==0);
    assert(!r.completed&&!strcmp(r.stop_reason,"OBSERVATION_INCOMPLETE"));
    assert(r.steps[2].request[0]==7&&
           !strcmp(r.steps[2].status,"FAILED")&&
           !strcmp(r.steps[2].detail,"INVALID_NEGATIVE_RESPONSE"));
    assert(r.steps[2].response_size==3&&r.steps[2].response[2]==0x78);
    j1979_can_result_free(&r);

    s=stub{};s.current=true;s.force_measurement=true;s.wrong_rpm_pid=true;
    p=plan(&s);assert(j1979_can_scan(&p,&r)==0);
    assert(!r.completed&&!strcmp(r.stop_reason,"OBSERVATION_INCOMPLETE"));
    bool saw_wrong_pid=false;
    for(size_t i=0;i<r.step_count;++i){
        const auto& step=r.steps[i];
        if(step.request_size==2&&step.request[0]==1&&step.request[1]==0x0c){
            assert(!strcmp(step.status,"FAILED")&&
                   !strcmp(step.detail,"WRONG_ECU_SERVICE_OR_PID"));
            saw_wrong_pid=true;
        }
    }
    assert(saw_wrong_pid);
    j1979_can_result_free(&r);

    // Python interrupt-after-VIN parity: preserve the first valid reply and
    // stop before any Mode03, Mode01 inventory or other new ECU request.
    s=stub{};s.current=true;s.cancel_after_vin=true;
    p=plan(&s);assert(j1979_can_scan(&p,&r)==0);
    assert(!r.completed&&!strcmp(r.stop_reason,"CONTEXT_CHANGED")&&
           s.count==1&&r.step_count==1&&
           r.vin_valid&&!strcmp(r.observed_vin,vin));
    assert(!strcmp(r.steps[0].status,"PASSED")&&
           r.steps[0].response_size==20);
    output=tmpfile();assert(output);
    assert(j1979_can_write_json(output,&p,&r,"vcan0"));
    rewind(output);memset(text,0,sizeof(text));
    assert(fread(text,1,sizeof(text)-1,output)>0);
    assert(strstr(text,"\"observed_vin\":\"1G1FA1RXXR0123456\"")&&
           strstr(text,"\"stop_reason\":\"CONTEXT_CHANGED\"")&&
           strstr(text,"\"readiness\":null"));
    assert(!strstr(text,"\"request_hex\":\"03\""));
    fclose(output);j1979_can_result_free(&r);
    s = stub{}; s.current=true; s.force_transport=true;
    p=plan(&s);assert(j1979_can_scan(&p,&r)==0);
    assert(!r.completed && !strcmp(r.stop_reason,"TRANSPORT_ERROR"));
    assert(s.count==2);j1979_can_result_free(&r);
    s = stub{}; s.current=false;
    p=plan(&s);assert(j1979_can_scan(&p,&r)==0);
    assert(!r.completed && !strcmp(r.stop_reason,"CONTEXT_CHANGED"));
    assert(s.count==0);j1979_can_result_free(&r);
    s = stub{}; s.current=true; s.force_late=true;
    p=plan(&s);p.budget_ms=100;
    assert(j1979_can_scan(&p,&r)==0);
    assert(!r.completed && !strcmp(r.stop_reason,"BUDGET_EXHAUSTED"));
    assert(s.count==1);j1979_can_result_free(&r);
    s = stub{}; s.current=true; s.force_late=true;
    p=plan(&s);
    assert(j1979_can_scan(&p,&r)==0);
    assert(!r.completed && !strcmp(r.stop_reason,"TRANSPORT_ERROR"));
    assert(s.count==1 && !strcmp(r.steps[0].detail,"EXCHANGE_DEADLINE_EXCEEDED"));
    assert(!r.vin_valid && r.steps[0].response_size==20);
    j1979_can_result_free(&r);
    s = stub{};s.current=true;s.boundary_reply=true;
    p=plan(&s);assert(j1979_can_scan(&p,&r)==0);
    assert(!r.completed && !r.vin_valid && s.count==1);
    assert(!strcmp(r.stop_reason,"TRANSPORT_ERROR"));
    assert(!strcmp(r.steps[0].detail,"EXCHANGE_DEADLINE_EXCEEDED"));
    assert(r.steps[0].response_size==20);
    j1979_can_result_free(&r);

    s = stub{};s.current=true;s.late_timeout=true;
    p=plan(&s);assert(j1979_can_scan(&p,&r)==0);
    assert(!r.completed && s.count==2);
    assert(!strcmp(r.stop_reason,"TRANSPORT_ERROR"));
    assert(!strcmp(r.steps[1].detail,"EXCHANGE_DEADLINE_EXCEEDED"));
    assert(!r.steps[1].response && !r.steps[1].response_size);
    j1979_can_result_free(&r);

    s = stub{};s.current=true;s.exact_timeout=true;
    p=plan(&s);assert(j1979_can_scan(&p,&r)==0);
    assert(!r.completed && r.final_vin_valid && s.count==11);
    assert(!strcmp(r.stop_reason,"OBSERVATION_INCOMPLETE"));
    assert(!strcmp(r.steps[1].detail,"TIMEOUT"));
    assert(r.timeout_responses==1);
    j1979_can_result_free(&r);
    puts("Native C++20 J1979 physical CAN scan policy: synthetic checks passed");
    return 0;
}
