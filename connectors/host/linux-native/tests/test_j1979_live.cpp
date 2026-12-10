#include "j1979_live.h"
#include "j1979_native_live_inspection.hpp"
#include <stdexcept>
#include <array>
#include <vector>
#include <string>
#include <cstdlib>
#include <assert.h>
#include <stdio.h>
#include <string.h>

/* Entirely synthetic: no socket, vehicle, adapter or transport is opened. */
static const char *vin="1G1FA1RXXR0123456";
typedef struct {
    uint64_t clock;
    unsigned requests, vin_requests;
    bool bad_final_vin, negative_sample, timeout_sample;
    bool suppress_advertisement, retire_context, malformed_sample, oversized_sample;
    unsigned clock_reads{}, stall_at_read{}, stall_ms{};
    unsigned override_at_read{};
    uint64_t override_clock{};
    std::vector<unsigned> request_counts_at_clock;
    uint8_t pressure_range{};
    bool scaling_fixture{};
    bool trim_fixture{},trim_layout_advertised{};
    unsigned trim_reads{},sample_duration{};
    bool boundary_sample{},stalled_wait{},continuation{},higher_page_timeout{};
    bool raw_high_pid{},invalid_terminal_page{};unsigned raw_variant{};
    uint8_t emitted[64][2];
} fake;
static uint64_t clock_fake(void *ctx) {
    auto* f=static_cast<fake*>(ctx);
    f->request_counts_at_clock.push_back(f->requests);
    if(++f->clock_reads==f->stall_at_read)f->clock+=f->stall_ms;
    if(f->clock_reads==f->override_at_read)f->clock=f->override_clock;
    return f->clock;
}
static bool current_fake(void *ctx) {
    auto *f = static_cast<fake *>(ctx);
    return !f->retire_context || f->requests<3;
}
static bool wait_fake(void *ctx,unsigned milliseconds) {
    auto *f = static_cast<fake *>(ctx);
    assert(milliseconds>0 && milliseconds<=100);
    if(!f->stalled_wait)f->clock+=milliseconds;
    return true;
}
static int exchange_fake(void *ctx,const uint8_t *request,size_t n,
                         uint8_t *reply,size_t *length,unsigned timeout) {
    auto *f = static_cast<fake *>(ctx);
    assert(n==2 && timeout>0 && timeout<=2500);
    assert(request[0]==1 || request[0]==9);
    assert(f->requests<sizeof(f->emitted)/sizeof(f->emitted[0]));
    memcpy(f->emitted[f->requests++],request,2);
    const bool sample=request[0]==1&&(request[1]==0x0c||request[1]==0x0d);
    f->clock+=(f->boundary_sample&&sample&&request[1]==0x0c)?timeout:
        sample&&f->sample_duration?f->sample_duration:9;
    if (request[0]==9 && request[1]==2) {
        ++f->vin_requests;
        assert(*length>=20);
        reply[0]=0x49;reply[1]=2;reply[2]=1;
        memcpy(reply+3,f->bad_final_vin && f->vin_requests>1 ?
                   "2G1FA1RXXR0123456":vin,17);
        *length=20;
        return 0;
    }
    if(f->raw_high_pid&&request[0]==1){
        const auto pid=request[1];
        if(pid%32==0){
            const uint8_t page[]{0x41,pid,0,0,static_cast<uint8_t>(pid==0xe0?0x80:0),
                static_cast<uint8_t>(pid==0xe0&&!f->invalid_terminal_page?0:1)};
            memcpy(reply,page,sizeof(page));*length=sizeof(page);return 0;
        }
        assert(pid==0xf1);
        const std::array<std::array<uint8_t,3>,5> response{{
            {0x41,0xf1,0},{0x41,0xf2,0},{0x41,0xf1,0},
            {0x7f,1,0x78},{0x7f,1,0x12}}};
        assert(f->raw_variant<response.size());
        const auto& data=response[f->raw_variant];
        memcpy(reply,data.data(),data.size());*length=f->raw_variant==2?2:data.size();return 0;
    }
    if(f->trim_fixture&&request[0]==1){
        const auto pid=request[1];
        if(pid==0){const uint8_t page[]{0x41,0,4,0,0,static_cast<uint8_t>(f->trim_layout_advertised?8:0)};
            memcpy(reply,page,sizeof(page));*length=sizeof(page);return 0;}
        if(pid==0x1d){assert(f->trim_layout_advertised);
            const uint8_t layout[]{0x41,0x1d,0x30};memcpy(reply,layout,sizeof(layout));*length=sizeof(layout);return 0;}
        assert(pid==6);
        const uint8_t sample[]{0x41,6,static_cast<uint8_t>(f->trim_reads==0?128:144),144};
        *length=f->trim_reads++==0?4:3;memcpy(reply,sample,*length);return 0;
    }
    if(f->scaling_fixture&&request[0]==1){
        const auto pid=request[1];
        if(pid==0||pid==0x20||pid==0x40||pid==0x4f||pid==0x50){
            const uint8_t support0[]{0x41,0,0,0x21,0,1};
            const uint8_t support20[]{0x41,0x20,0,0,0,1};
            const uint8_t support40[]{0x41,0x40,0,3,0,0};
            const uint8_t scale4f[]{0x41,0x4f,0,0,0,f->pressure_range};
            const uint8_t scale50[]{0x41,0x50,0,0,0,0};
            const auto* data=pid==0?support0:pid==0x20?support20:pid==0x40?support40:pid==0x4f?scale4f:scale50;
            assert(*length>=6);memcpy(reply,data,6);*length=6;return 0;
        }
        if(pid==0x0b){const uint8_t pressure[]{0x41,0x0b,51};
            assert(*length>=3);memcpy(reply,pressure,3);*length=3;return 0;}
        if(pid==0x10){const uint8_t airflow[]{0x41,0x10,0x03,0xe8};
            assert(*length>=4);memcpy(reply,airflow,4);*length=4;return 0;}
    }
    if (request[0]==1 && request[1]==0) {
        assert(*length>=6);
        const uint8_t bitmap[6]={0x41,0x00,0x00,0x18,0x00,0x00};
        memcpy(reply,bitmap,sizeof(bitmap));
        if (f->suppress_advertisement) reply[3]=0;
        if(f->continuation)reply[5]=1;
        *length=6;
        return 0;
    }
    if(f->continuation&&request[1]==0x20){
        if(f->higher_page_timeout)return 1;
        const uint8_t second[]{0x41,0x20,0,0,0,0};
        memcpy(reply,second,sizeof(second));*length=sizeof(second);return 0;
    }
    if (f->timeout_sample && request[1]==0x0d) return 1;
    if (f->negative_sample && request[1]==0x0d) {
        const uint8_t nrc[3]={0x7f,1,0x11};
        assert(*length>=sizeof(nrc));
        memcpy(reply,nrc,sizeof(nrc));*length=sizeof(nrc);
        return 0;
    }
    if (request[0]==1 && request[1]==0x0c) {
        if (f->oversized_sample) { *length=4096; return 0; }
        const uint8_t rpm[4]={0x41,0x0c,0x1a,0xf8};
        assert(*length>=sizeof(rpm));
        memcpy(reply,rpm,sizeof(rpm));*length=f->malformed_sample?3:sizeof(rpm);
        return 0;
    }
    if (request[0]==1 && request[1]==0x0d) {
        const uint8_t speed[3]={0x41,0x0d,0x2a};
        assert(*length>=sizeof(speed));
        memcpy(reply,speed,sizeof(speed));*length=sizeof(speed);
        return 0;
    }
    assert(!"Unexpected request or write service");
    return -1;
}
static j1979_live_plan plan(fake *f) {
    j1979_live_plan p{};
    p.channel.exchange=exchange_fake;
    p.channel.clock=clock_fake;
    p.channel.current=current_fake;
    p.channel.context=f;
    p.channel.tx=0x7e0;p.channel.rx=0x7e8;
    p.channel.expected_vin=vin;
    p.channel.budget_ms=90000;
    p.pids[0]=0x0c;p.pids[1]=0x0d;p.pid_count=2;
    p.cycles=2;p.interval_ms=500;p.wait=wait_fake;
    return p;
}
namespace {
std::string json_report(const j1979_live_plan& p,const j1979_live_result& r){
    char* buffer=nullptr;std::size_t size=0;
    auto* file=open_memstream(&buffer,&size);assert(file);
    assert(j1979_live_write_json(file,&p,&r,"vcan0"));
    assert(fclose(file)==0);
    std::string raw(buffer,size);std::free(buffer);return raw;
}
auto replay(const std::string& raw){
    return cd::network::history::inspect_native_live(cd::json::parse_report(raw),{0x7e0,0x7e8},vin);
}
std::string change(std::string s,std::string_view old,std::string_view replacement){
    auto p=s.find(old);assert(p!=std::string::npos);s.replace(p,old.size(),replacement);return s;
}
void rejects(const std::string& raw){
    bool rejected=false;
    try{(void)replay(raw);}catch(const std::exception&){rejected=true;}
    assert(rejected);
}
auto project(const j1979_live_plan& p,const j1979_live_result& r){
    return cd::network::history::project_native_live(cd::json::parse_report(json_report(p,r)),{0x7e0,0x7e8},vin);
}
void check_replay(const j1979_live_plan& p,const j1979_live_result& r){
    auto checked=replay(json_report(p,r));
    assert(checked.completed==r.completed&&checked.cycles==r.cycles_completed);
    assert(checked.raw_samples==r.raw_samples&&checked.missing_samples==r.missing_samples);
    assert(checked.initial_identity==r.initial_vin_valid&&checked.final_identity==r.final_vin_valid);
    assert(checked.stop_reason==r.stop_reason);
}
void check_clock_admission(){
    fake baseline{};baseline.clock=1000;
    auto p=plan(&baseline);p.cycles=1;p.channel.budget_ms=1000;
    j1979_live_result r{};
    assert(j1979_live_record(&p,&r)==0&&r.completed&&baseline.requests==5);
    check_replay(p,r);j1979_live_free(&r);
    const auto samples=baseline.request_counts_at_clock;
    // Every local sample after the anchor is a possible retirement point.
    // The full trace tells how many exchanges have already been dispatched
    // when that particular clock check occurs.
    for(unsigned i=1;i<samples.size();++i)for(bool regress:{false,true}){
        fake f{};f.clock=1000;f.override_at_read=i+1;
        f.override_clock=regress?999:2000;
        p=plan(&f);p.cycles=1;p.channel.budget_ms=1000;
        assert(j1979_live_record(&p,&r)==0&&!r.completed);
        assert(!strcmp(r.stop_reason,regress?"CLOCK_REGRESSION":"BUDGET_EXHAUSTED"));
        assert(f.requests==samples[i]&&r.step_count==f.requests);
        if(i+1==samples.size())assert(r.final_vin_valid&&r.raw_samples==2);
        for(unsigned j=0;j<r.step_count;++j){
            assert(r.steps[j].elapsed_ms>=r.steps[j].started_ms);
            if(j)assert(r.steps[j].started_ms>=r.steps[j-1].elapsed_ms);
        }
        check_replay(p,r);j1979_live_free(&r);
    }
}
}
int main(void) {
    check_clock_admission();
    // Selected inventory is an explicit acquisition policy, not a claim
    // that every optional PID page was inspected.
    for(bool selected:{false,true})for(bool timeout:{false,true}){
        fake fixture{};fixture.clock=1000;fixture.continuation=true;fixture.higher_page_timeout=timeout;
        auto scope=plan(&fixture);scope.selected_inventory_only=selected;
        j1979_live_result result{};assert(j1979_live_record(&scope,&result)==0);
        assert(result.completed==(selected||!timeout));
        assert(result.inventory_complete==(!selected&&!timeout));
        assert(fixture.emitted[2][1]==(selected?0x0c:0x20));
        check_replay(scope,result);
        if(selected){
            const auto report=json_report(scope,result);
            rejects(change(report,",\"selected_inventory_only\":true",""));
            rejects(change(report,"\"inventory_complete\":false","\"inventory_complete\":true"));
        }
        j1979_live_free(&result);
    }
    for(const bool advertised:{false,true}){
        fake fixture{};fixture.clock=1000;fixture.trim_fixture=true;fixture.trim_layout_advertised=advertised;
        auto scope=plan(&fixture);scope.pid_count=1;scope.pids[0]=6;
        j1979_live_result result{};assert(j1979_live_record(&scope,&result)==0&&result.completed);
        const std::array<uint8_t,6> expected{2,0,0x1d,6,6,2};
        assert(fixture.requests==(advertised?6u:5u));
        for(unsigned i=0;i<fixture.requests;++i)
            assert(fixture.emitted[i][1]==expected[i+(!advertised&&i>=2?1:0)]);
        check_replay(scope,result);
        const auto projected=project(scope,result);
        const auto& channels=projected.report.at("channel_summary").array();
        assert(channels.size()==2&&channels[0].at("mean").finite_number()==6.25);
        assert(channels[1].at("missing").unsigned_integer()==(advertised?1u:2u));
        assert(advertised?channels[1].at("mean").finite_number()==12.5:channels[1].at("mean").null());
        j1979_live_free(&result);
    }
    // A cycle taking longer than its interval cannot be followed by a
    // burst of catch-up observations. Progress follows each actual sample.
    {
        fake fixture{};fixture.clock=1000;fixture.sample_duration=300;
        auto scope=plan(&fixture);scope.interval_ms=100;scope.cycles=3;
        std::vector<std::pair<unsigned,std::uint64_t>> progress;
        const auto observe=[](void* data,const j1979_live_step* step){
            assert(step&&std::string_view(step->phase)=="SAMPLE");
            static_cast<decltype(progress)*>(data)->emplace_back(step->cycle,step->started_ms);
        };
        j1979_live_result result{};
        assert(j1979_live_record_observed(&scope,&result,observe,&progress)==0&&result.completed);
        assert(progress.size()==6&&fixture.requests==9);
        for(unsigned i=0;i<progress.size();++i){
            assert(progress[i].first==i/2+1);
            if(i>=2)assert(progress[i].second-progress[i-2].second>=600);
        }
        check_replay(scope,result);j1979_live_free(&result);
    }
    // A scaling dependency on page 40 must still be examined even
    // though its selected data PID has already appeared on page 00.
    {
        fake fixture{};fixture.clock=1000;fixture.scaling_fixture=true;fixture.pressure_range=50;
        auto scope=plan(&fixture);scope.selected_inventory_only=true;scope.pid_count=1;scope.pids[0]=0x0b;
        j1979_live_result result{};assert(j1979_live_record(&scope,&result)==0&&result.completed);
        assert(fixture.emitted[2][1]==0x20&&fixture.emitted[3][1]==0x40&&fixture.emitted[4][1]==0x4f);
        check_replay(scope,result);j1979_live_free(&result);
    }
    // Historical raw envelope contract: unknown PID bytes are retained,
    // a wrong echo, empty data or response pending is never a measurement.
    for(unsigned variant=0;variant<5;++variant){
        fake fixture{};fixture.clock=1000;fixture.raw_high_pid=true;fixture.raw_variant=variant;
        auto scope=plan(&fixture);scope.raw_recording_only=true;scope.selected_inventory_only=true;
        scope.pid_count=1;scope.pids[0]=0xf1;scope.cycles=1;
        j1979_live_result result{};assert(j1979_live_record(&scope,&result)==0);
        const auto& sample=result.steps[9];
        assert(sample.request[1]==0xf1);
        if(variant==0)assert(result.completed&&result.raw_samples==1&&!strcmp(sample.status,"RAW"));
        else if(variant==4)assert(!result.completed&&result.final_vin_valid&&!strcmp(sample.status,"NEGATIVE"));
        else assert(!result.completed&&!strcmp(sample.status,"FAILED")&&result.raw_samples==0);
        check_replay(scope,result);
        const auto archived=cd::json::parse_report(json_report(scope,result));
        assert(archived.at("steps").array()[9].at("measurement").null());
        j1979_live_free(&result);
    }
    // The final bitmap cannot advertise a PID beyond FF. Reject the
    // entire page before counting any advertised ID, including raw-only.
    for(bool selected:{false,true}){
        fake fixture{};fixture.clock=1000;fixture.raw_high_pid=true;
        fixture.invalid_terminal_page=true;
        auto scope=plan(&fixture);scope.raw_recording_only=true;
        scope.selected_inventory_only=selected;scope.pid_count=1;
        scope.pids[0]=0xf1;scope.cycles=1;
        j1979_live_result result{};assert(j1979_live_record(&scope,&result)==0);
        assert(!result.completed&&!result.inventory_complete&&!result.advertised[0xf1]);
        assert(result.raw_samples==0&&fixture.requests==9&&result.step_count==9);
        const auto& terminal=result.steps[8];
        assert(terminal.request[1]==0xe0&&terminal.response_size==6&&terminal.response[5]==1);
        assert(!strcmp(terminal.status,"FAILED")&&!strcmp(terminal.detail,"INVALID_SUPPORT_BITMAP"));
        assert(!strcmp(result.stop_reason,"INVALID_SUPPORT_BITMAP"));
        check_replay(scope,result);j1979_live_free(&result);
    }
    fake f{}; f.clock=1000;
    j1979_live_plan p=plan(&f);
    assert(j1979_live_plan_valid(&p));
    j1979_live_plan missing=p;
    missing.channel.current=NULL;
    assert(!j1979_live_plan_valid(&missing));
    missing=p;missing.channel.expected_vin=NULL;
    assert(!j1979_live_plan_valid(&missing));
    assert(p.channel.expected_vin && p.pid_count==2);
    j1979_live_result r{};
    assert(j1979_live_record(&p,&r)==0);
    assert(r.completed && r.initial_vin_valid && r.final_vin_valid);
    assert(r.inventory_complete && r.cycles_completed==2);
    assert(r.raw_samples==4 && r.missing_samples==0);
    assert(r.step_count==7 && f.requests==7 && f.vin_requests==2);
    assert(!strcmp(r.initial_vin,vin) && !strcmp(r.final_vin,vin));
    assert(r.advertised[0x0c] && r.advertised[0x0d]);
    // The raw-only shortcut must not bypass structural validation.
    const auto rejects_report=[&](j1979_live_plan candidate_plan,const j1979_live_result& candidate){
        for (bool raw_only:{false,true}) {
            candidate_plan.raw_recording_only=raw_only;
            FILE* rejected=tmpfile();assert(rejected);
            assert(!j1979_live_write_json(rejected,&candidate_plan,&candidate,"vcan0"));
            assert(ftell(rejected)==0);
            fclose(rejected);
        }
    };
    auto invalid_plan=p;
    invalid_plan.pid_count=J1979_LIVE_MAX_PIDS+1u;
    rejects_report(invalid_plan,r);
    invalid_plan=p;invalid_plan.channel.expected_vin=nullptr;
    rejects_report(invalid_plan,r);
    invalid_plan=p;invalid_plan.channel.rx=0x7e9;
    rejects_report(invalid_plan,r);
    invalid_plan=p;invalid_plan.cycles=0;
    rejects_report(invalid_plan,r);
    invalid_plan=p;invalid_plan.interval_ms=99;
    rejects_report(invalid_plan,r);
    invalid_plan=p;invalid_plan.channel.budget_ms=999;
    rejects_report(invalid_plan,r);
    invalid_plan=p;invalid_plan.pids[1]=invalid_plan.pids[0];
    rejects_report(invalid_plan,r);
    invalid_plan=p;invalid_plan.pids[0]=0x20;
    rejects_report(invalid_plan,r);
    invalid_plan=p;invalid_plan.channel.expected_vin="2G1FA1RXXR0123456";
    rejects_report(invalid_plan,r);
    auto invalid=r;
    invalid.step_count=J1979_LIVE_MAX_STEPS+1u;
    rejects_report(p,invalid);
    invalid=r;invalid.raw_bytes++;
    rejects_report(p,invalid);
    invalid=r;invalid.final_vin[17]='X';
    rejects_report(p,invalid);
    invalid=r;invalid.initial_vin_valid=false;
    rejects_report(p,invalid);
    invalid=r;memcpy(invalid.final_vin,"2G1FA1RXXR0123456",18);
    rejects_report(p,invalid);
    invalid=r;invalid.inventory_complete=false;
    rejects_report(p,invalid);
    invalid=r;invalid.cycles_completed++;
    rejects_report(p,invalid);
    invalid=r;invalid.raw_samples--;
    rejects_report(p,invalid);
    invalid=r;invalid.missing_samples++;
    rejects_report(p,invalid);
    invalid=r;strcpy(invalid.stop_reason,"CONTEXT_CHANGED");
    rejects_report(p,invalid);
    invalid=r;memset(invalid.stop_reason,'X',sizeof(invalid.stop_reason));
    rejects_report(p,invalid);
    auto bad_step=r.steps[0];
    invalid=r;invalid.steps=&bad_step;invalid.step_count=1;
    invalid.raw_bytes=bad_step.response_size;
    bad_step.response_size=J1979_CAN_MAX_PAYLOAD+1u;
    rejects_report(p,invalid);
    bad_step=r.steps[0];bad_step.response=nullptr;
    rejects_report(p,invalid);
    bad_step=r.steps[0];memset(bad_step.phase,'X',sizeof(bad_step.phase));
    rejects_report(p,invalid);
    bad_step=r.steps[0];memset(bad_step.status,'X',sizeof(bad_step.status));
    rejects_report(p,invalid);
    bad_step=r.steps[0];memset(bad_step.detail,'X',sizeof(bad_step.detail));
    rejects_report(p,invalid);

    FILE *stream=tmpfile();assert(stream);
    assert(j1979_live_write_json(stream,&p,&r,"vcan0"));
    rewind(stream);
    char json[12000]={0};
    size_t n=fread(json,1,sizeof(json)-1,stream);
    assert(n>0 && strstr(json,"\"schema\":\"camarodiag-j1979-live-linux-c-v1\""));
    assert(strstr(json,"\"selected_pids\":[12,13]"));
    assert(strstr(json,"\"completed_cycles\":2"));
    assert(strstr(json,"\"physical_vehicle_verified\":false"));
    assert(strstr(json,"\"response_hex\":\"410C1AF8\""));
    assert(strstr(json,"\"name\":\"engine-rpm\""));
    assert(strstr(json,"\"number\":1726"));
    assert(strstr(json,"\"name\":\"vehicle-speed\""));
    assert(strstr(json,"\"number\":42"));
    fclose(stream);
    check_replay(p,r);
    const auto original=json_report(p,r);
    const auto projection=project(p,r);
    assert(projection.complete&&projection.report.at("identity_rechecked").boolean());
    const auto& channels=projection.report.at("channel_summary").array();
    assert(channels.size()==2);
    assert(channels[0].at("pid").unsigned_integer()==12);
    assert(channels[0].at("mean").finite_number()==1726);
    assert(channels[0].at("count").unsigned_integer()==2);
    assert(channels[1].at("mean").finite_number()==42);
    assert(projection.report.at("samples").array().size()==4);
    assert(!projection.report.at("physical_vehicle_verified").boolean());
    const std::array digests{std::string(64,'a'),std::string(64,'b')};
    const auto bound=cd::network::history::bind_native_live_projection(projection,digests[0]);
    const auto raw_source=cd::json::parse_report(original);
    const auto check_projection=[&](const cd::json::Value& saved){
        return cd::network::history::verify_native_live_projection(raw_source,saved,{0x7e0,0x7e8},vin,digests[0],digests[1]);
    };
    const auto verified_projection=check_projection(bound.report);
    assert(verified_projection.at("verified").boolean()&&verified_projection.at("numeric_projection_complete").boolean());
    auto altered=bound.report.object();
    altered["source_sha256"]=cd::json::Value{digests[1]};
    assert(!check_projection(cd::json::Value{altered}).at("verified").boolean());
    altered=bound.report.object();
    auto changed=altered.at("channel_summary").array();
    auto fields=changed[0].object();fields["mean"]=cd::json::Value{cd::json::Integer{"0"}};
    changed[0]=cd::json::Value{fields};altered["channel_summary"]=cd::json::Value{changed};
    assert(!check_projection(cd::json::Value{altered}).at("verified").boolean());
    const std::array projections{projection,projection};
    const auto comparison=cd::network::history::compare_native_live(projections,digests);
    assert(comparison.at("shared_pids").array().size()==2);
    assert(comparison.at("channel_comparison").array().size()==2);
    assert(comparison.at("channel_comparison").array()[0].at("comparable").boolean());
    assert(comparison.at("channel_comparison").array()[0].at("mean_range").finite_number()==0);
    assert(!comparison.at("physical_vehicle_verified").boolean());
    bool duplicate_denied=false;
    try{const std::array duplicate{digests[0],digests[0]};
        (void)cd::network::history::compare_native_live(projections,duplicate);}
    catch(const std::invalid_argument&){duplicate_denied=true;}
    assert(duplicate_denied);
    const auto csv=cd::network::history::native_live_csv(projection);
    assert(csv.find("signal_name,raw_encoded,scale_source")!=std::string::npos);
    assert(csv.find("\"engine-rpm\"")!=std::string::npos);
    assert(csv.find("\"vehicle-speed\"")!=std::string::npos);
    rejects(change(original,"\"number\":1726","\"number\":1727"));
    rejects(change(original,"\"raw_samples\":4","\"raw_samples\":3"));
    rejects(change(original,"\"request_hex\":\"010C\"","\"request_hex\":\"010D\""));
    rejects(change(original,"\"selected_pids\":[12,13]","\"selected_pids\":[13,12]"));
    rejects(change(original,"\"phase\":\"FINAL_VIN\"","\"phase\":\"PERIODIC_VIN\""));
    rejects(change(original,"\"interval_ms\":500","\"interval_ms\":501"));
    rejects(change(original,"\"physical_vehicle_verified\":false","\"physical_vehicle_verified\":true"));
    j1979_live_free(&r);
    assert(!r.steps && !r.step_count);

    f = fake{}; f.clock=1000;
    p=plan(&f);p.interval_ms=35000;
    assert(j1979_live_record(&p,&r)==0);
    assert(r.completed && f.vin_requests==3 && r.step_count==8);
    assert(!strcmp(r.steps[4].phase,"PERIODIC_VIN"));
    check_replay(p,r);
    j1979_live_free(&r);

    f = fake{}; f.clock=1000; f.bad_final_vin=true;
    p=plan(&f);assert(j1979_live_record(&p,&r)==0);
    assert(!r.completed && !strcmp(r.stop_reason,"VIN_MISMATCH"));
    assert(!r.final_vin_valid);check_replay(p,r);
    const auto unidentified=project(p,r);
    assert(!unidentified.complete&&!unidentified.report.at("identity_rechecked").boolean());
    assert(unidentified.report.at("channel_summary").array().empty());
    for(const auto& sample:unidentified.report.at("samples").array()){
        assert(!sample.at("engineering_verified").boolean()&&sample.at("signals").array().empty());
    }
    const std::array missing_identity{projection,unidentified};
    const auto partial_comparison=cd::network::history::compare_native_live(missing_identity,digests);
    assert(!partial_comparison.at("all_identities_rechecked").boolean());
    assert(!partial_comparison.at("channel_comparison").array()[0].at("comparable").boolean());
    assert(partial_comparison.at("channel_comparison").array()[0].at("mean_range").null());
    j1979_live_free(&r);

    f = fake{}; f.clock=1000; f.negative_sample=true;
    p=plan(&f);assert(j1979_live_record(&p,&r)==0);
    assert(!r.completed && r.final_vin_valid && r.missing_samples==2);
    assert(!strcmp(r.stop_reason,"INCOMPLETE_SAMPLES"));
    check_replay(p,r);
    j1979_live_free(&r);

    f = fake{}; f.clock=1000; f.timeout_sample=true;
    p=plan(&f);assert(j1979_live_record(&p,&r)==0);
    assert(!r.completed && r.missing_samples==2);
    assert(!strcmp(r.stop_reason,"INCOMPLETE_SAMPLES"));
    check_replay(p,r);
    j1979_live_free(&r);

    f = fake{}; f.clock=1000; f.suppress_advertisement=true;
    p=plan(&f);assert(j1979_live_record(&p,&r)==0);
    assert(!r.completed && !strcmp(r.stop_reason,"PID_NOT_ADVERTISED"));
    assert(f.requests==2);check_replay(p,r);j1979_live_free(&r);

    f = fake{}; f.clock=1000; f.retire_context=true;
    p=plan(&f);assert(j1979_live_record(&p,&r)==0);
    assert(!r.completed && !strcmp(r.stop_reason,"CONTEXT_CHANGED"));
    assert(f.requests==3);check_replay(p,r);j1979_live_free(&r);

    f = fake{}; f.clock=1000; f.malformed_sample=true;
    p=plan(&f);assert(j1979_live_record(&p,&r)==0);
    assert(!r.completed && !strcmp(r.stop_reason,"INVALID_PID_WIDTH"));
    assert(r.raw_samples==0 && r.missing_samples==1 && f.requests==3);
    assert(!strcmp(r.steps[2].status,"FAILED"));
    check_replay(p,r);
    j1979_live_free(&r);

    f = fake{}; f.clock=1000; f.oversized_sample=true;
    p=plan(&f);assert(j1979_live_record(&p,&r)==0);
    assert(!r.completed && !strcmp(r.stop_reason,"UNBOUNDED_REPLY"));
    assert(r.raw_samples==0 && r.missing_samples==1 && f.requests==3);
    check_replay(p,r);
    j1979_live_free(&r);

    // Raw-only mode must preserve a future/unknown width without assigning
    // an RPM value, even if the selected numeric catalogue knows this PID.
    f=fake{};f.clock=1000;f.malformed_sample=true;
    p=plan(&f);p.raw_recording_only=true;
    assert(j1979_live_record(&p,&r)==0&&r.completed&&r.raw_samples==4);
    assert(r.steps[2].response_size==3&&!strcmp(r.steps[2].status,"RAW"));
    auto exactRaw=cd::json::parse_report(json_report(p,r));
    assert(exactRaw.at("steps").array()[2].at("measurement").null());
    check_replay(p,r);j1979_live_free(&r);

    f=fake{};f.clock=1000;f.boundary_sample=true;
    p=plan(&f);p.raw_recording_only=true;
    assert(j1979_live_record(&p,&r)==0&&!r.completed&&f.requests==3);
    assert(!strcmp(r.stop_reason,"TRANSPORT_ERROR")&&
        !strcmp(r.steps[2].detail,"EXCHANGE_DEADLINE_EXCEEDED"));
    check_replay(p,r);j1979_live_free(&r);

    f=fake{};f.clock=1000;f.stalled_wait=true;
    p=plan(&f);
    assert(j1979_live_record(&p,&r)==0&&!r.completed&&r.cycles_completed==1);
    assert(!strcmp(r.stop_reason,"CANCELLED")&&f.requests==4);
    check_replay(p,r);j1979_live_free(&r);

    // Identical selected PIDs with different ECU configuration bytes
    // cannot be combined into one comparable engineering series.
    const auto scaled_run=[&](uint8_t maximum){
        f=fake{};f.clock=1000;f.scaling_fixture=true;f.pressure_range=maximum;
        p=plan(&f);p.pids[0]=0x0b;p.pids[1]=0x10;
        assert(j1979_live_record(&p,&r)==0&&r.completed);
        auto result=project(p,r);assert(result.complete);
        j1979_live_free(&r);return result;
    };
    const auto scale_a=scaled_run(50),scale_b=scaled_run(100);
    const std::array different_scales{scale_a,scale_b};
    const auto scaled_comparison=cd::network::history::compare_native_live(different_scales,digests);
    const auto& compared=scaled_comparison.at("channel_comparison").array();
    assert(compared.size()==2);
    assert(compared[0].at("pid").unsigned_integer()==0x0b);
    assert(!compared[0].at("comparable").boolean()&&compared[0].at("mean_range").null());
    assert(compared[1].at("pid").unsigned_integer()==0x10&&compared[1].at("comparable").boolean());
    assert(compared[1].at("mean_range").finite_number()==0);
    f=fake{};f.clock=1000;f.scaling_fixture=true;f.pressure_range=50;
    p=plan(&f);p.pids[0]=0x0b;p.pids[1]=0x10;p.raw_recording_only=true;
    assert(j1979_live_record(&p,&r)==0&&r.completed);
    for(unsigned i=0;i<f.requests;++i)
        assert(f.emitted[i][0]!=1||(f.emitted[i][1]!=0x4f&&f.emitted[i][1]!=0x50));
    check_replay(p,r);
    const auto raw_report=json_report(p,r);
    const auto raw_root=cd::json::parse_report(raw_report);
    assert(raw_root.at("raw_recording_only").boolean()&&raw_root.at("operating_context").null());
    for(const auto& row:raw_root.at("steps").array())assert(row.at("measurement").null());
    bool refused_numeric=false;
    try{(void)project(p,r);}catch(const std::invalid_argument&){refused_numeric=true;}
    assert(refused_numeric);
    rejects(change(raw_report,"\"raw_recording_only\":true","\"raw_recording_only\":false"));
    rejects(change(raw_report,"\"measurement\":null","\"measurement\":{\"number\":123}"));
    j1979_live_free(&r);
    // Vary scheduler delay at each clock observation. Archive replay must
    // accept actual completed recordings despite unrecorded callback gaps.
    for(unsigned at=1;at<=45;++at){
        f=fake{};f.clock=1000;f.stall_at_read=at;f.stall_ms=25;
        p=plan(&f);assert(j1979_live_record(&p,&r)==0);
        if(r.completed)check_replay(p,r);
        j1979_live_free(&r);
    }

    p=plan(&f);p.pids[1]=p.pids[0];
    assert(!j1979_live_plan_valid(&p));
    p=plan(&f);p.pids[1]=0x20;
    assert(!j1979_live_plan_valid(&p));
    p=plan(&f);p.channel.expected_vin=NULL;
    assert(!j1979_live_plan_valid(&p));
    p=plan(&f);p.channel.tx=0x7df;
    assert(!j1979_live_plan_valid(&p));
    p=plan(&f);p.cycles=1001;
    assert(!j1979_live_plan_valid(&p));
    puts("Native C J1979 live RAW monitoring: synthetic policy checks passed");
    return 0;
}
