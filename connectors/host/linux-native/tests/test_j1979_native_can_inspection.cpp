#include "j1979_gm_dpf_service_preflight.hpp"
#include "j1979_gm_dpf_worksheet.hpp"
#include "j1979_native_can_inspection.hpp"
#include "j1979_dpf_regeneration_simulation.hpp"
#include "j1979_network_history.hpp"
#include "j1979_can.h"
#include <algorithm>
#include <cassert>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <stdexcept>

using namespace cd::network;
namespace {
constexpr char vin[]="1G1FA1RXXR0123456";
constexpr Pair pair{0x7e0,0x7e8};
struct Fake {
    unsigned count{};
    bool mismatch{},partial{},transport_fault{},inactive{},oversized{},bad_error_length{},alternate_vin{};
    unsigned dtc{};
    bool close_fault{},classic_info{},dpf{},dpf_active{},inducement{},particulate{};
    std::uint8_t fuel_type{4};
    unsigned mode06_case{}; // 1: repeated identical, 2: contradictory, 3: truncated
    bool additional_info{},blank_calid{},long_identity{};
    unsigned bad_info_type{};
};
bool current(void* p){return !static_cast<Fake*>(p)->inactive;}
std::uint64_t clock(void*){return 0;}
int exchange(void* p,const std::uint8_t* q,std::size_t n,std::uint8_t* r,std::size_t* size,unsigned){
    auto& f=*static_cast<Fake*>(p);++f.count;
    if(f.oversized&&f.count==2){*size=J1979_CAN_MAX_PAYLOAD+1;return 0;}
    if(f.bad_error_length&&f.count==2){*size=SIZE_MAX;return -1;}
    if(f.transport_fault&&f.count==2)return -1;
    std::vector<std::uint8_t> out;
    if(n==2&&q[0]==9&&q[1]==2){
        out={0x49,2,1};
        const std::string_view identity=f.alternate_vin||(f.mismatch&&f.count>1)?"2G1FA1RXXR0123456":vin;
        out.insert(out.end(),identity.begin(),identity.end());
    }else if(n==1){
        if(q[0]==3&&f.dtc){
            out={0x43,1,static_cast<std::uint8_t>(f.dtc>>8),static_cast<std::uint8_t>(f.dtc)};
        }else out={static_cast<std::uint8_t>(q[0]+0x40),0};
    }
    else if(q[0]==2)out={0x42,2,0,0,0};
    else if(f.dpf&&q[0]==1){
        switch(q[1]){
            case 0x00:out={0x41,0,0,0x18,0,1};break;
            case 0x20:out={0x41,0x20,0,0,0,1};break;
            case 0x40:out={0x41,0x40,0,0,0x80,1};break;
            case 0x60:out={0x41,0x60,0,0,0x00,0x51};break;
            case 0x80:out={0x41,0x80,static_cast<std::uint8_t>(f.particulate?4:0),0x20,static_cast<std::uint8_t>(f.inducement?0x10:0),static_cast<std::uint8_t>(f.particulate?1:0)};break;
            case 0x86:out={0x41,0x86,3,0,80,0,160};break;
            case 0xa0:out={0x41,0xa0,0,0,0,1};break;
            case 0xc0:out={0x41,0xc0,4,0,0,0};break;
            case 0xc6:out={0x41,0xc6,0x0e,0,0,5,0,6,0,7};break;
            case 0x94:out={0x41,0x94,1,1,0,0,0,0,0,0,0,0,0,0};break;
            case 0x0c:out={0x41,0x0c,0x0c,0x80};break;
            case 0x0d:out={0x41,0x0d,0};break;
            case 0x51:out={0x41,0x51,f.fuel_type};break;
            case 0x7a:out={0x41,0x7a,1,0xff,0x9c,0,0,0,0};break;
            case 0x7c:out={0x41,0x7c,1,1,0xf4,0,0,0,0,0,0};break;
            case 0x8b:out={0x41,0x8b,0x73,static_cast<std::uint8_t>(f.dpf_active?3:2),255,1,44,0,100};break;
            default:assert(false);
        }
    }else if(f.dpf&&q[0]==8&&q[1]==0)out={0x48,0,static_cast<std::uint8_t>(f.inducement?0x60:0x40),0,0,0};
    else if(q[1]==0){
        if(q[0]==6&&f.partial)return 1;
        out={static_cast<std::uint8_t>(q[0]+0x40),0,static_cast<std::uint8_t>(q[0]==1?8:q[0]==9&&f.classic_info?0x14:q[0]==6&&f.mode06_case?0x80:0),
            static_cast<std::uint8_t>(q[0]==9&&f.classic_info?0x40:0),0,0};
        if(q[0]==9&&f.additional_info){out[3]|=1;out[4]=0xc0;}
    }else if(q[0]==6&&q[1]==1&&f.mode06_case){
        out={0x46,1,1,7,0,1,0,0,0,2,1,1,7,0,
             static_cast<std::uint8_t>(f.mode06_case==2?2:1),0,0,0,2};
        if(f.mode06_case==3)out.pop_back();
    }else if(q[0]==9&&f.classic_info&&q[1]==4){
        out={0x49,4,1};const std::string_view id="CAL-A";
        out.insert(out.end(),id.begin(),id.end());out.resize(19,0);
        if(f.long_identity){
            out[2]=255;out.resize(4083,'A');
        }
        if(f.blank_calid)std::fill(out.end()-16,out.end(),' ');
    }else if(q[0]==9&&f.classic_info&&q[1]==6){
        out={0x49,6,1,0x12,0x34,0x56,0x78};
        if(f.long_identity){out[2]=255;out.resize(1023,0);}
    }
    else if(q[0]==9&&f.classic_info&&q[1]==10){
        out={0x49,10,1};const std::string_view name="ECM1-Powertrain";
        out.insert(out.end(),name.begin(),name.end());out.resize(23,0);
    }else if(q[0]==9&&f.additional_info&&(q[1]==0x10||q[1]==0x11||q[1]==0x12)){
        out={0x49,q[1],1};
        if(q[1]==0x10)out.push_back(2);
        else if(q[1]==0x12)out.insert(out.end(),{9,0x56});
        else {const std::string_view revision="GTR_001.002";out.insert(out.end(),revision.begin(),revision.end());}
        if(f.bad_info_type==q[1])out.pop_back();
    }else if(q[0]==1&&q[1]==5)out={0x41,5,100};
    else assert(false);
    assert(out.size()<=*size);std::copy(out.begin(),out.end(),r);*size=out.size();return 0;
}
std::string fixture(Fake f,const char* expected=vin,Pair channel=pair){
    j1979_can_plan plan{exchange,clock,current,&f,channel.tx,channel.rx,10000,expected};
    j1979_can_result result{};assert(j1979_can_scan(&plan,&result)==0);
    if(f.close_fault)j1979_can_note_transport_close_failure(&result);
    char* buffer=nullptr;std::size_t count=0;
    auto* file=open_memstream(&buffer,&count);assert(file);
    assert(j1979_can_write_json(file,&plan,&result,"vcan0"));
    assert(fclose(file)==0);
    std::string output(buffer,count);std::free(buffer);j1979_can_result_free(&result);
    return output;
}
std::string replace(std::string s,std::string_view old,std::string_view replacement){
    const auto p=s.find(old);assert(p!=std::string::npos);
    s.replace(p,old.size(),replacement);return s;
}
void rejects(const std::string& s,Pair scope=pair){
    bool failed=false;
    try{(void)history::inspect_native_plan(cd::json::parse_report(s),scope,vin);}
    catch(const std::exception&){failed=true;}
    assert(failed);
}
}
int main(){
    {
        using cd::j1979::mode08::evaluate_gm_worksheet;
        const std::string captiva=R"json({"schema":"camarodiag-gm-dpf-worksheet-v1","profile":"CHEVROLET-CAPTIVA-2009-DIESEL-SERVICE-REGENERATION","preflight":{"applicability_confirmed":true,"diagnostic_system_checked":true,"coolant_level_correct":true,"dtc_check_clear":true,"mechanical_condition_clear":true,"dpf_no_soot_leak":true,"workshop_safety":true,"soot_mass_grams":4.99}})json";
        for(const auto& [replacement,expected]:std::initializer_list<std::pair<std::string,bool>>{
                {"4.99",true},{"5",false},{"-1",false},{"null",false}}){
            auto input=captiva;input.replace(input.find("4.99"),4,replacement);
            const auto checked=cd::json::parse_report(evaluate_gm_worksheet(input,std::string(64,'a')));
            assert(checked.at("preflight").at("diagnostic_checks_satisfied").boolean()==expected);
            assert(!checked.at("preflight").at("all_checks_satisfied").boolean());
            assert(!checked.at("activation_authorized").boolean()&&!checked.at("mode08_binding_verified").boolean());
        }
        for(const std::string replacement:{"true","4.99,\"battery_volts\":12.5"}){
            auto input=captiva;input.replace(input.find("4.99"),4,replacement);
            bool rejected=false;try{(void)evaluate_gm_worksheet(input,std::string(64,'a'));}catch(const std::exception&){rejected=true;}
            assert(rejected);
        }
        auto unsupported=captiva;unsupported.insert(unsupported.size()-1,",\"completion\":{}");
        bool rejected=false;try{(void)evaluate_gm_worksheet(unsupported,std::string(64,'a'));}catch(const std::exception&){rejected=true;}
        assert(rejected);
        const std::string worksheet=R"json({"schema":"camarodiag-gm-dpf-worksheet-v1","profile":"GM-GH-2010-DIESEL-SERVICE-REGENERATION","preflight":{"applicability_confirmed":true,"active_dtcs":["P2463"],"battery_volts":12.5}})json";
        const auto evaluated=cd::json::parse_report(evaluate_gm_worksheet(worksheet,std::string(64,'a')));
        const auto& pre=evaluated.at("preflight");
        assert(!evaluated.at("activation_authorized").boolean()&&!pre.at("all_checks_satisfied").boolean());
        assert(pre.at("checks").at("battery_voltage").string()=="SATISFIED");
        assert(pre.at("checks").at("engine_speed").string()=="UNVERIFIED");
        const std::string timedWorksheet=R"json({"schema":"camarodiag-gm-dpf-worksheet-v1","profile":"GM-GH-2010-DIESEL-SERVICE-REGENERATION","preflight":{"applicability_confirmed":true},"completion":{"before":{"vin":"1G1FA1RXXR0123456","ecu_identity":"ECU-A","calibration_id":"CAL-A","captured_at_ms":100,"completed_regenerations":5},"after":{"vin":"1G1FA1RXXR0123456","ecu_identity":"ECU-A","calibration_id":"CAL-A","captured_at_ms":700000,"completed_regenerations":6},"procedure_completed":true,"p2002_verification_passed":true,"post_service_fluid_levels_verified":true,"regeneration_completed_at_ms":150,"p2002_check_started_at_ms":600150,"ignition_off_at_ms":200,"ignition_on_at_ms":90200}})json";
        for(const auto& [replacement,expected]:std::initializer_list<std::pair<std::string,std::string>>{
                {"600150","SATISFIED"},{"600151","NOT_SATISFIED"},{"null","UNVERIFIED"}}){
            auto input=timedWorksheet;input.replace(input.find("600150"),6,replacement);
            const auto checked=cd::json::parse_report(evaluate_gm_worksheet(input,std::string(64,'a')));
            const auto& post=checked.at("completion");
            assert(post.at("checks").at("p2002_timing").string()==expected);
            assert(post.at("documentary_checks_satisfied").boolean()==(expected=="SATISFIED"));
            assert(!checked.at("physical_completion_verified").boolean());
        }
        for(const std::string replacement:{"true","12.5,\"battery_volts\":12.5","12.5,\"execute\":true"}){
            auto invalid=worksheet;invalid.replace(invalid.find("12.5"),4,replacement);
            bool rejected=false;
            try{(void)evaluate_gm_worksheet(invalid,std::string(64,'a'));}
            catch(const std::exception&){rejected=true;}
            assert(rejected);
        }
    }
    {
        using cd::j1979::mode08::audit_scr_history;
        const std::vector<std::uint8_t> before{0x41,0x88,0x81,0x21,0x43,0,10,0,100,0,20,0,30,0,40};
        auto after=before;after[2]=0;after[6]=11;after[8]=102;
        assert(audit_scr_history(before,after,true,2)=="CONSISTENT_WITHIN_BLOCK");
        assert(audit_scr_history(before,after,false,2)=="CONTEXT_UNVERIFIED");
        assert(audit_scr_history(before,after,true,std::nullopt)=="CONTEXT_UNVERIFIED");
        assert(audit_scr_history(before,after,true,9900)=="DISTANCE_COUNTER_MISMATCH");
        assert(audit_scr_history(before,after,true,39900)=="ROTATION_UNVERIFIED");
        auto truncated=after;truncated.pop_back();
        assert(audit_scr_history(before,truncated,true,2)=="INVALID_HISTORY_RECORD");
        auto check=[&](unsigned index,std::uint8_t value,std::string_view expected){
            auto sample=after;sample[index]=value;
            assert(audit_scr_history(before,sample,true,2)==expected);
        };
        check(8,101,"DISTANCE_COUNTER_MISMATCH");
        check(6,9,"ACTIVE_COUNTER_MISMATCH");
        check(6,13,"ACTIVE_COUNTER_MISMATCH");
        check(3,0x20,"CURRENT_HISTORY_BITS_LOST");
        check(3,0x41,"OLDER_HISTORY_CHANGED");
        check(14,39,"OLDER_HISTORY_CHANGED");
    }
    {
        using G=cd::j1979::mode08::GmDpfServicePreflight;
        G::Evidence e{};
        e.applicability_confirmed=true;e.active_dtcs=std::set<std::string>{"P2463"};
        e.battery_volts=12.5;e.rpm=800;e.egt1_c=120;e.egt2_c=130;e.ect1_c=90;
        e.pedals_released=true;e.parked_with_brake=true;e.fuel_percent=50;
        e.service_procedure_indicated=true;e.workshop_safety_verified=true;e.fluid_levels_verified=true;

        G::CompletionSample before{"1G1FA1RXXR0123456","ECU-A","CAL-A",100,5};
        auto after=before;after.captured_at_ms=200000;after.completed_regenerations=6;
        G::CompletionEvidence completion{before,after,true,true,true,150,100000,200,90200};
        const auto completed=G::assess_completion(completion);
        assert(completed.documentary_checks_satisfied()&&!completed.physical_completion_verified()&&
               !completed.mode08_binding_verified());
        for(unsigned variant=0;variant<8;++variant){
            auto bad=completion;
            std::string_view expected;
            switch(variant){
                case 0:bad.after->completed_regenerations=5;expected="UNCHANGED";break;
                case 1:bad.after->completed_regenerations=4;expected="COUNTER_DECREASED";break;
                case 2:bad.after->completed_regenerations=7;expected="UNEXPECTED_INCREMENT";break;
                case 3:bad.after->completed_regenerations.reset();expected="UNVERIFIED";break;
                case 4:bad.after->calibration_id="CAL-B";expected="SCOPE_MISMATCH";break;
                case 5:bad.after->ecu_identity="ECU-B";expected="SCOPE_MISMATCH";break;
                case 6:bad.after->vin="2G1FA1RXXR0123456";expected="SCOPE_MISMATCH";break;
                case 7:bad.after->captured_at_ms=100;expected="ORDER_UNVERIFIED";break;
            }
            const auto checked=G::assess_completion(bad);
            assert(checked.counter_state==expected&&!checked.documentary_checks_satisfied());
        }
        auto timing=completion;timing.p2002_check_started_at_ms.reset();
        assert(!G::assess_completion(timing).documentary_checks_satisfied());
        timing=completion;timing.regeneration_completed_at_ms=100;
        assert(!G::assess_completion(timing).documentary_checks_satisfied());
        timing=completion;timing.p2002_check_started_at_ms=149;
        assert(!G::assess_completion(timing).documentary_checks_satisfied());
        timing=completion;timing.p2002_check_started_at_ms=200001;
        assert(!G::assess_completion(timing).documentary_checks_satisfied());
        for(const auto invalid:std::initializer_list<std::int64_t>{199,90199,100001}){
            timing=completion;timing.ignition_on_at_ms=invalid;
            assert(!G::assess_completion(timing).documentary_checks_satisfied());
        }
        timing=completion;timing.ignition_off_at_ms.reset();
        assert(!G::assess_completion(timing).documentary_checks_satisfied());
        timing=completion;timing.after->captured_at_ms=700000;timing.p2002_check_started_at_ms=600150;
        assert(G::assess_completion(timing).documentary_checks_satisfied());
        timing.p2002_check_started_at_ms=600151;
        assert(!G::assess_completion(timing).documentary_checks_satisfied());
        completion.p2002_verification_passed.reset();
        assert(!G::assess_completion(completion).documentary_checks_satisfied());
        const auto ready=G::assess(e);
        assert(ready.all_checks_satisfied()&&!ready.mode08_binding_verified()&&!ready.activation_authorized());
        for(double value:{-273.15,-1000.0}){
            for(bool first:{true,false}){
                auto bad=e;
                if(first)bad.egt1_c=value;else bad.egt2_c=value;
                const auto checked=G::assess(bad);
                assert(checked.checks.at(first?"egt_sensor_1":"egt_sensor_2")==G::State::UNVERIFIED);
                assert(!checked.all_checks_satisfied()&&!checked.activation_authorized());
            }
        }
        auto cold=e;cold.egt1_c=-20;cold.egt2_c=-20;
        assert(G::assess(cold).all_checks_satisfied());
        for(unsigned variant=0;variant<9;++variant){
            auto bad=e;
            switch(variant){
                case 0:bad.applicability_confirmed=false;break;
                case 1:bad.active_dtcs=std::set<std::string>{"P0300"};break;
                case 2:bad.active_dtcs.reset();break;
                case 3:bad.battery_volts=10;break;
                case 4:bad.rpm=1250.25;break;
                case 5:bad.egt1_c=400;break;
                case 6:bad.ect1_c=69;break;
                case 7:bad.parked_with_brake.reset();break;
                case 8:bad.fuel_percent=15;break;
            }
            const auto checked=G::assess(bad);
            assert(!checked.all_checks_satisfied()&&!checked.activation_authorized());
        }
    }
    {
        using namespace cd::j1979::mode08;
        using S=DpfRegenerationSimulation;
        using P=S::Phase;
        for(const auto& scope:{S::Scope{vin,"7E8",false},S::Scope{vin,"18DAF110",false},
                S::Scope{vin,"10",true}}){
            DpfAssessment baseline{};
            baseline.support="ADVERTISED";baseline.fuel_type=4;
            baseline.regeneration="NOT_IN_PROGRESS";baseline.speed_kmh=0;baseline.rpm=1000;
            S::Preflight pre{scope,baseline,100,250,true,true,true,true,true};
            S sim(scope,300,500);
            for(unsigned variant=0;variant<9;++variant){
                auto invalid=pre;
                switch(variant){
                    case 0:invalid.consent=false;break;
                    case 1:invalid.intent_persisted=false;break;
                    case 2:invalid.stop_procedure_known=false;break;
                    case 3:invalid.profile_conditions_met=false;break;
                    case 4:invalid.baseline.rpm=-1;break;
                    case 5:invalid.captured_at_ms=151;break;
                    case 6:invalid.valid_until_ms=150;break;
                    case 7:invalid.baseline.fuel_type=0x18;break;
                    case 8:invalid.baseline.fuel_type=0xff;break;
                }
                assert(!sim.begin(invalid,150)&&!sim.attempted());
            }
            const auto request=sim.begin(pre,150);
            assert(request&&sim.attempted()&&!sim.begin(pre,151));
            auto ack=*request;ack[0]=0x48;
            constexpr std::uint8_t pending[]{0x7f,8,0x78},refusal[]{0x7f,8,0x22};
            sim.observe_reply(scope,*request,pending,160);
            assert(sim.phase()==P::ResponsePending&&!sim.retry_allowed());
            sim.observe_reply(scope,*request,ack,170);
            assert(sim.phase()==P::Acknowledged&&!sim.completion_verified());
            auto active=baseline;active.regeneration="IN_PROGRESS";
            sim.observe_readback(scope,active,180);
            assert(sim.phase()==P::RegenerationObserved);
            sim.observe_readback(scope,baseline,190);
            assert(sim.phase()==P::ReturnToInactiveObserved&&!sim.completion_verified()&&
                !sim.physical_execution_authorized());
            for(bool is_pending:{false,true}){
                S silent(scope,300,500);const auto q=*silent.begin(pre,150);
                if(is_pending)silent.observe_reply(scope,q,pending,160);
                silent.advance_time(300);
                assert(silent.phase()==P::Uncertain&&silent.reason()=="RESPONSE_DEADLINE_EXPIRED"&&!silent.retry_allowed());
                silent.observe_reply(scope,q,ack,301);
                assert(silent.phase()==P::Uncertain);
            }
            S bounded(scope,300,500);const auto bq=*bounded.begin(pre,150);
            bounded.observe_reply(scope,bq,ack,160);
            bounded.advance_time(310);
            bounded.observe_readback(scope,active,310);
            assert(bounded.phase()==P::RegenerationObserved);
            bounded.advance_time(500);
            assert(bounded.phase()==P::AcknowledgedReadbackUncertain&&bounded.reason()=="READBACK_DEADLINE_EXPIRED");
            S late(scope,300,500);const auto lq=*late.begin(pre,150);
            late.observe_reply(scope,lq,ack,160);
            late.observe_readback(scope,baseline,500);
            assert(late.phase()==P::AcknowledgedReadbackUncertain);
            S clock(scope,300,500);clock.begin(pre,150);
            clock.advance_time(149);
            assert(clock.phase()==P::Uncertain&&clock.reason()=="CLOCK_REGRESSION");
            for(unsigned variant=0;variant<5;++variant){
                S failed(scope,300,500);auto q=*failed.begin(pre,150);
                if(variant==0)failed.observe_reply(scope,q,refusal,160);
                if(variant==1)failed.observe_reply(scope,q,ack,300);
                if(variant==2){auto other=scope;other.responder="11";failed.observe_reply(other,q,ack,160);}
                if(variant==3){q[1]=1;failed.observe_reply(scope,q,ack,160);}
                if(variant==4)failed.interrupt("LINK_LOST");
                assert(failed.phase()==(variant==0?P::Refused:P::Uncertain));
                assert(!failed.begin(pre,170)&&!failed.retry_allowed());
            }
        }
        for(const auto* source:{"7DF","7E0","7F0","18DAF1F1","18DAF1FE","18DAF1FF"})
            assert((!S::Scope{vin,source,false}.valid()));
    }
    {
        using cd::j1979::mode08::bitmap_support;
        constexpr std::uint8_t can[]{0x48,0,0xe0,0,0,0},legacy[]{0x48,0,0,0xe0,0,0,0};
        for(unsigned tid=1;tid<=31;++tid){
            assert(bitmap_support(tid,0,false,can)==std::optional<bool>(tid<=3));
            assert(bitmap_support(tid,0,true,legacy)==std::optional<bool>(tid<=3));
        }
        assert(!bitmap_support(1,0,false,legacy).has_value());
        assert(!bitmap_support(1,0,true,can).has_value());
        constexpr std::uint8_t invalid[]{0x48,0,1,0xe0,0,0,0};
        assert(!bitmap_support(2,0,true,invalid).has_value());
        constexpr std::uint8_t final_page[]{0x48,0xe0,0,0,0,2};
        assert(bitmap_support(255,0xe0,false,final_page)==true);
        assert(!bitmap_support(256,0xe0,false,final_page).has_value());
        assert(!bitmap_support(255,0xff,false,final_page).has_value());
        constexpr std::uint8_t wrap[]{0x48,0xe0,0x80,0,0,1};
        assert(!bitmap_support(225,0xe0,false,wrap).has_value());
    }
    const auto raw=fixture({});
    const auto ok=history::inspect_native_plan(cd::json::parse_report(raw),pair,vin);
    assert(ok.completed&&ok.steps==11&&ok.stop_reason.empty());
    {
        const auto first=raw.find(",\"mode08_tid_events\":[");
        const auto next=raw.find(",\"steps\":[",first);
        assert(first!=std::string::npos&&next!=std::string::npos);
        auto historic=raw;historic.erase(first,next-first);
        const auto replay=history::inspect_native_plan(cd::json::parse_report(historic),pair,vin);
        assert(replay.completed&&replay.steps==ok.steps);
        assert(cd::json::parse_report(replay.canonical).at("mode08_tid_events").array().size()==3);
        rejects(replace(raw,"\"tid\":2,\"status\":\"UNSUPPORTED\"",
            "\"tid\":2,\"status\":\"SUPPORTED_VERIFIED\""));
    }
    const auto no_dpf=cd::json::parse_report(history::native_dpf_report(ok));
    assert(no_dpf.at("support").string()=="NOT_ADVERTISED");
    assert(no_dpf.at("fuel_type_encoded").null()&&!no_dpf.at("activation_authorized").boolean());
    Fake inducement{};inducement.dpf=true;inducement.inducement=true;
    const auto i=history::inspect_native_plan(cd::json::parse_report(fixture(inducement)),pair,vin);
    assert(i.completed&&i.inducement.support=="ADVERTISED"&&!i.inducement.activation_authorized());
    const auto ir=cd::json::parse_report(history::native_plan_report(i));
    const auto& ie=ir.at("inducement_assessment");
    assert(!ie.at("activation_authorized").boolean()&&!ie.at("reinitialization_verified").boolean());
    assert(ie.at("states").array().front().at("name").string()=="nox-warning");
    assert(ie.at("states").array().front().at("state").string()=="ACTIVE");
    {
        const std::uint8_t q[]{8,0},p[]{0x48,0,0x20,0,0,0},lq[]{1,0xc8},lp[]{0x41,0xc8,0x24};
        using cd::j1979::mode08::DpfObservation;
        const std::uint8_t legacy_q[]{8,0,0,0,0,0,0},legacy_p[]{0x48,0,0,0x20,0,0,0};
        const std::uint8_t invalid_p[]{0x48,0,1,0x20,0,0,0}, absent_p[]{0x48,0,0,0,0,0,0};
        const DpfObservation legacy_rows[]={{legacy_q,legacy_p,true}};
        const DpfObservation duplicate_legacy[]={{legacy_q,legacy_p,true},{legacy_q,legacy_p,true}};
        const DpfObservation invalid_legacy[]={{legacy_q,invalid_p,true}};
        const DpfObservation absent_legacy[]={{legacy_q,absent_p,true}};
        const DpfObservation rejected_legacy[]={{legacy_q,legacy_p,false}};
        const auto legacy=cd::j1979::mode08::assess_inducement(legacy_rows,true);
        assert(legacy.support=="ADVERTISED"&&!legacy.activation_authorized());
        assert(cd::j1979::mode08::assess_inducement(legacy_rows).support=="UNVERIFIED");
        assert(cd::j1979::mode08::assess_inducement(duplicate_legacy,true).support=="UNVERIFIED");
        assert(cd::j1979::mode08::assess_inducement(invalid_legacy,true).support=="UNVERIFIED");
        assert(cd::j1979::mode08::assess_inducement(absent_legacy,true).support=="NOT_ADVERTISED");
        assert(cd::j1979::mode08::assess_inducement(rejected_legacy,true).support=="UNVERIFIED");
        const DpfObservation valid[]={{q,p,true},{lq,lp,true}};
        const auto evidence=cd::j1979::mode08::assess_inducement(valid);
        assert(evidence.support=="ADVERTISED"&&evidence.states.size()==1&&evidence.states[0].states.size()==3);
        const std::uint8_t sq[]{1,0x88},sp[15]{0x41,0x88,0x81},bad_scr[15]{0x41,0x88,1};
        const std::uint8_t rq[]{1,0x85},rp[]{0x41,0x85,4,0,0,0,0,255,0,0,0,0};
        const DpfObservation reagent_rows[]={{q,p,true},{rq,rp,true}};
        const auto reagent=cd::j1979::mode08::assess_inducement(reagent_rows);
        assert(reagent.measurements.size()==1&&reagent.measurements[0].pid==0x85);
        const DpfObservation duplicate_reagent[]={{q,p,true},{rq,rp,true},{rq,rp,true}};
        assert(cd::j1979::mode08::assess_inducement(duplicate_reagent).measurements.empty());
        const DpfObservation scr_rows[]={{q,p,true},{sq,sp,true}};
        const auto scr=cd::j1979::mode08::assess_inducement(scr_rows);
        assert(scr.support=="ADVERTISED"&&scr.states.size()==1&&scr.measurements.size()==5);
        assert(scr.scr_history_pdu_hex=="418881000000000000000000000000");
        const std::uint8_t bad_count[15]{0x41,0x88,0x81,0,0,0,1};
        const DpfObservation bad_count_rows[]={{q,p,true},{sq,bad_count,true}};
        const auto invalid_count=cd::j1979::mode08::assess_inducement(bad_count_rows);
        assert(!invalid_count.scr_history_pdu_hex&&invalid_count.states.empty()&&
            invalid_count.measurements.empty()&&invalid_count.support=="ADVERTISED");
        for(unsigned index:{7u,9u,11u,13u}){
            std::uint8_t excessive[15]{0x41,0x88,0x81};
            excessive[index]=0x27;excessive[index+1]=0x11;
            const DpfObservation excessive_rows[]={{q,p,true},{sq,excessive,true},{rq,rp,true}};
            const auto checked_history=cd::j1979::mode08::assess_inducement(excessive_rows);
            assert(!checked_history.scr_history_pdu_hex&&checked_history.states.empty()&&
                checked_history.measurements.size()==1&&checked_history.measurements[0].pid==0x85);
        }
        const DpfObservation rejected_scr_rows[]={{q,p,true},{sq,sp,false}};
        assert(!cd::j1979::mode08::assess_inducement(rejected_scr_rows).scr_history_pdu_hex);
        const DpfObservation duplicate_scr[]={{q,p,true},{sq,sp,true},{sq,sp,true}};
        assert(cd::j1979::mode08::assess_inducement(duplicate_scr).states.empty());
        assert(!cd::j1979::mode08::assess_inducement(duplicate_scr).scr_history_pdu_hex);
        assert(!ie.at("scr_history_chronology_verified").boolean());
        const DpfObservation invalid_scr[]={{q,p,true},{sq,bad_scr,true}};
        const auto invalid=cd::j1979::mode08::assess_inducement(invalid_scr);
        assert(invalid.states.empty()&&invalid.measurements.empty());
        const DpfObservation dup[]={{q,p,true},{q,p,true},{lq,lp,true},{lq,lp,true}};
        const auto rejected=cd::j1979::mode08::assess_inducement(dup);
        assert(rejected.support=="UNVERIFIED"&&rejected.states.empty());
    }
    Fake particles{};particles.dpf=true;particles.particulate=true;
    const auto particle_report=history::inspect_native_plan(cd::json::parse_report(fixture(particles)),pair,vin);
    assert(particle_report.completed&&!particle_report.dpf.activation_authorized());
    const auto particle_json=cd::json::parse_report(history::native_dpf_report(particle_report));
    const auto& particle_values=particle_json.at("measurements").array();
    assert(particle_values.size()==10);
    const auto has_particle=[&](std::string_view name,unsigned number){
        return std::any_of(particle_values.begin(),particle_values.end(),[&](const auto& value){
            return value.at("name").string()==name&&value.at("number").unsigned_integer()==number;
        });
    };
    assert(has_particle("pm-mass-concentration-bank-2-sensor-1",2));
    assert(has_particle("dpf-removal-blocked-engine-hours",5));
    assert(has_particle("particulate-control-monitoring-fault-engine-hours",7));
    Fake diesel{};diesel.dpf=true;
    const auto diesel_raw=fixture(diesel);
    const auto diesel_result=history::inspect_native_plan(cd::json::parse_report(diesel_raw),pair,vin);
    assert(diesel_result.completed);
    const auto dpf=cd::json::parse_report(history::native_dpf_report(diesel_result));
    assert(dpf.at("schema").string()=="camarodiag-j1979-dpf-assessment-v1");
    assert(dpf.at("support").string()=="ADVERTISED"&&dpf.at("regeneration").string()=="NOT_IN_PROGRESS");
    assert(dpf.at("regeneration_type").string()=="ACTIVE"&&dpf.at("fuel_type_encoded").unsigned_integer()==4);
    assert(dpf.at("speed_kmh").unsigned_integer()==0&&dpf.at("rpm").unsigned_integer()==800);
    assert(dpf.at("reason").string()=="OEM_CONDITIONS_REQUIRED"&&!dpf.at("activation_authorized").boolean());
    const auto& measurements=dpf.at("measurements").array();
    assert(measurements.size()==5&&measurements[0].at("pid").unsigned_integer()==0x7a);
    assert(measurements[0].at("name").string()=="dpf-bank-1-delta");
    assert(measurements[0].at("raw_encoded").unsigned_integer()==0xff9c);
    assert(measurements[2].at("name").string()=="dpf-regeneration-trigger"&&
        measurements[2].at("number").unsigned_integer()==100);
    assert(!dpf.at("physical_vehicle_verified").boolean()&&!dpf.at("regeneration_completion_verified").boolean());
    rejects(replace(diesel_raw,"\"response_hex\":\"480040000000\"","\"response_hex\":\"480080000000\""));
    diesel.partial=true;
    const auto diesel_partial=history::inspect_native_plan(cd::json::parse_report(fixture(diesel)),pair,vin);
    assert(!diesel_partial.completed&&!diesel_partial.dpf.activation_authorized());
    Fake running{};running.dpf=true;running.dpf_active=true;
    const auto running_raw=fixture(running);
    const auto running_result=history::inspect_native_plan(cd::json::parse_report(running_raw),pair,vin);
    const auto compare=[](const auto& a,const auto& b){
        return cd::json::parse_report(history::native_dpf_comparison(a,b));
    };
    const auto start=compare(diesel_result,running_result);
    assert(start.at("schema").string()=="camarodiag-j1979-dpf-comparison-v1");
    assert(start.at("state_change").string()=="OBSERVED_INACTIVE_TO_ACTIVE");
    assert(!start.at("chronology_verified").boolean()&&!start.at("command_causality_verified").boolean());
    assert(!start.at("activation_authorized").boolean()&&!start.at("regeneration_completion_verified").boolean());
    assert(start.at("first").at("regeneration").string()=="NOT_IN_PROGRESS");
    assert(start.at("second").at("regeneration").string()=="IN_PROGRESS");
    assert(compare(running_result,diesel_result).at("state_change").string()=="OBSERVED_ACTIVE_TO_INACTIVE");
    assert(compare(diesel_partial,running_result).at("state_change").string()=="INSUFFICIENT_EVIDENCE");
    assert(compare(ok,running_result).at("state_change").string()=="INSUFFICIENT_EVIDENCE");
    Fake changed_fuel=running;changed_fuel.fuel_type=1;
    const auto fuel_result=history::inspect_native_plan(cd::json::parse_report(fixture(changed_fuel)),pair,vin);
    assert(compare(diesel_result,fuel_result).at("state_change").string()=="FUEL_TYPE_CHANGED");
    Fake unchanged=running;unchanged.dtc=0x0301;
    const auto unchanged_result=history::inspect_native_plan(cd::json::parse_report(fixture(unchanged)),pair,vin);
    assert(compare(running_result,unchanged_result).at("state_change").string()=="NO_OBSERVED_STATE_CHANGE");
    const auto rejects_compare=[&](const auto& a,const auto& b){
        bool failed=false;
        try{(void)history::native_dpf_comparison(a,b);}
        catch(const std::invalid_argument&){failed=true;}
        assert(failed);
    };
    rejects_compare(diesel_result,diesel_result);
    auto wrong_context=running_result;wrong_context.vin.clear();
    rejects_compare(diesel_result,wrong_context);
    wrong_context=running_result;wrong_context.vin="2G1FA1RXXR0123456";
    rejects_compare(diesel_result,wrong_context);
    wrong_context=running_result;wrong_context.pair={0x7e1,0x7e9};
    rejects_compare(diesel_result,wrong_context);
    // Convert the fake physical campaign's raw transcript into the existing
    // Windows desktop archive shape. Its derived presentation is irrelevant.
    const auto windows_archive=[](const std::string& input,unsigned profile=33){
        const auto native=cd::json::parse_report(input);
        std::string rows="[";
        bool first=true;
        for(const auto& row:native.at("steps").array()){
            if(!first)rows+=',';
            first=false;
            rows+="{\"requestHex\":"+cd::json::serialize(row.at("request_hex"))+
                ",\"responseHex\":"+cd::json::serialize(row.at("response_hex"))+
                ",\"status\":"+cd::json::serialize(row.at("status"))+
                ",\"durationMs\":"+cd::json::serialize(row.at("duration_ms"))+"}";
        }
        rows+="]";
        return "{\"schema\":\"camarodiag-functional-j1979-can-v1\",\"protocol\":\"SAE-J1979\","
            "\"requestCanId\":\"7E0\",\"responseCanId\":\"7E8\",\"protocolNumber\":"+std::to_string(profile)+
            ",\"result\":{\"completed\":true,\"cancelled\":false,\"stopReason\":null,"
            "\"nativeFinalIdentityRequired\":true,\"finalVinChecked\":true,\"physicalVehicleVerified\":false,"
            "\"declaredVin\":"+cd::json::quote(vin)+",\"observedVin\":"+cd::json::quote(vin)+
            ",\"finalVin\":"+cd::json::quote(vin)+",\"durationMs\":"+cd::json::serialize(native.at("duration_ms"))+
            ",\"steps\":"+rows+"}}";
    };
    const auto windows_active_json=windows_archive(running_raw);
    const auto inspect_cross=[](const std::string& archive){
        return history::inspect_dpf_archive(cd::json::parse_report(archive),pair,vin);
    };
    const auto windows_inducement=inspect_cross(windows_archive(fixture(inducement)));
    assert(windows_inducement.inducement.support=="ADVERTISED");
    assert(!windows_inducement.inducement.activation_authorized());
    assert(windows_inducement.inducement.states.size()==1);
    assert(windows_inducement.inducement.states.front().pid==0x94);
    assert(windows_inducement.inducement.states.front().states.front().name=="nox-warning");
    assert(windows_inducement.inducement.states.front().states.front().state=="ACTIVE");
    const auto windows_active=inspect_cross(windows_active_json);
    const auto windows_inactive=inspect_cross(windows_archive(diesel_raw));
    assert(windows_active.completed&&windows_active.declared_protocol==33);
    assert(windows_active.source_schema=="camarodiag-functional-j1979-can-v1");
    assert(compare(diesel_result,windows_active).at("state_change").string()=="OBSERVED_INACTIVE_TO_ACTIVE");
    assert(compare(windows_active,diesel_result).at("state_change").string()=="OBSERVED_ACTIVE_TO_INACTIVE");
    assert(!compare(diesel_result,windows_active).at("both_can_rates_declared").boolean());
    assert(!compare(diesel_result,windows_active).at("can_rate_verified").boolean());
    assert(compare(windows_inactive,windows_active).at("both_can_rates_declared").boolean());
    assert(compare(diesel_result,windows_active).at("second").at("source_schema").string()==windows_active.source_schema);
    rejects_compare(running_result,windows_active); // same bytes, other wrapper
    rejects_compare(windows_inactive,inspect_cross(windows_archive(running_raw,35)));
    const auto rejects_archive=[&](const std::string& archive){
        bool failed=false;try{(void)inspect_cross(archive);}catch(const std::exception&){failed=true;}
        assert(failed);
    };
    rejects_archive(replace(windows_active_json,R"("requestHex":"0800")",R"("requestHex":"0802")"));
    rejects_archive(replace(windows_active_json,R"("finalVinChecked":true)",R"("finalVinChecked":false)"));
    rejects_archive(replace(windows_active_json,R"("protocolNumber":33)",R"("protocolNumber":34)"));
    rejects_archive(replace(windows_active_json,R"("responseCanId":"7E8")",R"("responseCanId":"7E9")"));
    rejects_archive(replace(windows_active_json,R"("completed":true)",R"("completed":false)"));
    rejects_archive(replace(windows_active_json,R"("status":"PASSED")",R"("status":"NOT_TESTED")"));
    rejects_archive(replace(windows_active_json,R"("responseHex":"480040000000")",R"("responseHex":"7F0811")"));
    // The original strict native inspector still refuses foreign archives.
    rejects(windows_active_json);
    const auto android_archive=[](bool active){
        std::string vin_pdu="490201";
        for(const unsigned char c:std::string_view(vin))vin_pdu+=cd::j1979::mode08::hex_byte(c);
        const std::string state=active?"418B03030000000000":"418B03020000000000";
        const std::string status=active?"3":"2";
        return std::string(R"({"schema":"camarodiag-obd-scan-v1","simulated":false,"nativeUsbEvidence":null,
            "negotiatedElmProtocol":null,"pidInventoryComplete":true,"pidAttributionIncomplete":false,
            "firstUnresolvedPid":null,"physicalCanResponder":"7E8","adapterInfo":{"IDENTIFICATION":"J2534"},
            "vin":)")+cd::json::quote(vin)+R"(,"supportedPids":[81,139],"supportedPidsByResponder":{"7E8":[81,139]},
            "mode09IdentityEvidence":{"02":{"recordsByResponder":{"7E8":[)"+cd::json::quote(vin)+R"(]},
            "unresolvedResponders":[],"headerlessValues":[],"headerlessResponse":null,
            "physicalAttributionIncomplete":false,"physicalResponse":)"+cd::json::quote(vin_pdu)+R"(}},
            "mode08":{"complete":true,"actuationPerformed":false,"physicalResponder":"7E8",
            "supportedTests":[2],"supportedTestsByResponder":{"7E8":[2]},"pages":[
            {"base":0,"command":"0800","rawResponse":"480040000000","positiveRecords":[[72,0,64,0,0,0]],
            "recordsByResponder":{"7E8":[72,0,64,0,0,0]}}]},
            "mode01Reads":[{"pid":81,"rawResponse":"415104","observations":[{"responder":"7E8","raw":[4],
            "eligibleForDecode":true,"wireRecordCount":1,"decodedValueCount":1}]},
            {"pid":139,"rawResponse":)"+cd::json::quote(state)+R"(,"observations":[{"responder":"7E8","raw":[3,)"+status+R"(,0,0,0,0,0],
            "eligibleForDecode":true,"wireRecordCount":1,"decodedValueCount":1}]}],
            "rawLog":["> 0100 -> 410000000001","> 0120 -> 412000000001","> 0140 -> 414000008001",
            "> 0160 -> 416000000001","> 0180 -> 418000200000","> 0151 -> 415104",)"+
            cd::json::quote("> 018B -> "+state)+","+cd::json::quote("> 0902 -> "+vin_pdu)+R"(,"> 0800 -> 480040000000"]})";
    };
    const auto android_running_json=android_archive(true);
    const auto android_running=inspect_cross(android_running_json);
    const auto android_idle=inspect_cross(android_archive(false));
    assert(android_running.source_schema=="camarodiag-obd-scan-v1"&&!android_running.declared_protocol);
    const auto android_mixed=compare(diesel_result,android_running);
    assert(android_mixed.at("state_change").string()=="OBSERVED_INACTIVE_TO_ACTIVE");
    assert(compare(android_running,windows_inactive).at("state_change").string()=="OBSERVED_ACTIVE_TO_INACTIVE");
    assert(compare(android_idle,android_running).at("state_change").string()=="OBSERVED_INACTIVE_TO_ACTIVE");
    assert(!android_mixed.at("second").at("request_address_recorded").boolean());
    assert(android_mixed.at("second").at("source_completed").null());
    assert(!android_mixed.at("second").at("independent_plan_replay").boolean());
    assert(!android_mixed.at("distinct_physical_captures_verified").boolean());
    rejects_compare(android_running,android_running);
    rejects_archive(replace(android_running_json,R"("simulated":false)",R"("simulated":true)"));
    rejects_archive(replace(android_running_json,R"("physicalCanResponder":"7E8")",R"("physicalCanResponder":null)"));
    rejects_archive(replace(android_running_json,R"("pidInventoryComplete":true)",R"("pidInventoryComplete":false)"));
    rejects_archive(replace(android_running_json,"> 0140 ->","> 0141 ->"));
    rejects_archive(replace(android_running_json,"> 0800 ->","> 0802 ->"));
    for(const auto* extra:{"> 010C -> 410C0000","> 018B -> 418B03020000000000","> 010D -> 410D00"}){
        rejects_archive(replace(android_running_json,R"("rawLog":[)",
            std::string(R"("rawLog":[)")+cd::json::quote(extra)+","));
    }
    const auto with_attempts=replace(replace(android_running_json,
        R"("rawResponse":"480040000000")",R"("rawResponse":"480040000000","rawAttempts":["480040000000"])"),
        R"("rawResponse":"415104")",R"("rawResponse":"415104","rawAttempts":["415104"])");
    assert(inspect_cross(with_attempts).dpf.support=="ADVERTISED");
    rejects_archive(replace(android_running_json,R"("rawResponse":"480040000000")",
        R"("rawResponse":"480040000000","rawAttempts":["7F0811","480040000000"])"));
    rejects_archive(replace(android_running_json,R"("rawResponse":"415104")",
        R"("rawResponse":"415104","rawAttempts":["415105"])"));
    rejects_archive(replace(android_running_json,R"("rawResponse":"415104")",
        R"("rawResponse":"415104","rawAttempts":null)"));
    rejects_archive(replace(android_running_json,R"("wireRecordCount":1)",R"("wireRecordCount":2)"));
    rejects_archive(replace(android_running_json,R"("eligibleForDecode":true)",R"("eligibleForDecode":false)"));
    rejects_archive(replace(android_running_json,"49020131","49020132"));
    rejects(android_running_json);
    Fake classic{};classic.classic_info=true;
    const auto classic_report=fixture(classic);
    const auto classic_verified=history::inspect_native_plan(cd::json::parse_report(classic_report),pair,vin);
    assert(classic_verified.completed&&classic_verified.steps==14);
    auto classic_json=cd::json::parse_report(classic_verified.canonical);
    auto old=classic_json;
    auto& rows=std::get<cd::json::Value::Array>(
        std::get<cd::json::Value::Object>(old.data).at("steps").data);
    unsigned identities=0;
    for(auto& row:rows){
        const auto& req=row.at("request_hex").string();
        if(req!="0902"&&req!="0904"&&req!="0906"&&req!="090A")continue;
        const auto& info=row.at("vehicle_info");
        assert(info.at("values").array().size()==1);
        const auto wanted=req=="0902"?vin:req=="0904"?"CAL-A":req=="0906"?"12345678":"ECM1-Powertrain";
        assert(info.at("values").array().front().string()==wanted);
        assert(!info.at("physical_ecu_verified").boolean());
        ++identities;
        std::get<cd::json::Value::Object>(row.data).at("vehicle_info")=cd::json::Value{};
    }
    assert(identities==5);
    const auto old_verified=history::inspect_native_plan(old,pair,vin);
    assert(old_verified.canonical==classic_verified.canonical);
    rejects(replace(classic_report,"CAL-A","CAL-Z"));
    rejects(replace(classic_report,"12345678","12345679"));
    // The strict native replay already rejects duplicate member requests.
    // Exercise both equal and contradictory repetitions without altering
    // the two deliberate VIN observations at the campaign boundaries.
    for(bool conflicting:{false,true}){
        auto repeated=cd::json::parse_report(classic_report);
        auto& exchanges=std::get<cd::json::Value::Array>(
            std::get<cd::json::Value::Object>(repeated.data).at("steps").data);
        auto cal=std::find_if(exchanges.begin(),exchanges.end(),[](const auto& row){
            return row.at("request_hex").string()=="0904";
        });
        assert(cal!=exchanges.end());
        auto copy=*cal;
        if(conflicting){
            auto& field=std::get<cd::json::Value::Object>(copy.data).at("response_hex");
            auto response=field.string();
            response[7]='2';
            field=cd::json::Value{response};
        }
        exchanges.insert(cal+1,std::move(copy));
        rejects(cd::json::serialize(repeated));
    }

    for(unsigned bad:{0u,0x10u,0x11u,0x12u}){
        Fake extra{};extra.classic_info=true;extra.additional_info=true;extra.bad_info_type=bad;
        const auto verified=history::inspect_native_plan(cd::json::parse_report(fixture(extra)),pair,vin);
        assert(verified.completed==(bad==0));
        const auto report=cd::json::parse_report(verified.canonical);
        unsigned seen=0;
        for(const auto& row:report.at("steps").array()){
            const auto& q=row.at("request_hex").string();
            const unsigned type=q=="0910"?0x10:q=="0911"?0x11:q=="0912"?0x12:0;
            if(!type)continue;
            ++seen;
            if(type==bad){
                assert(row.at("status").string()=="FAILED"&&row.at("vehicle_info").null());
            }else{
                const auto& info=row.at("vehicle_info");
                assert(info.at("info_type").unsigned_integer()==type);
                assert(info.at("values").array().front().string()==
                    (type==0x10?"2":type==0x11?"GTR_001.002":"2390"));
            }
        }
        assert(seen==3);
    }
    // Full native scan and independent archive replay must preserve all
    // 255 CALID/CVN entries, not just the raw hexadecimal response.
    Fake long_info{};long_info.classic_info=true;long_info.long_identity=true;
    const auto long_report=fixture(long_info);
    const auto long_verified=history::inspect_native_plan(cd::json::parse_report(long_report),pair,vin);
    assert(long_verified.completed&&long_verified.steps==classic_verified.steps);
    const auto long_json=cd::json::parse_report(long_verified.canonical);
    unsigned long_records=0;
    for(const auto& row:long_json.at("steps").array()){
        const auto& q=row.at("request_hex").string();
        if(q!="0904"&&q!="0906")continue;
        ++long_records;
        const auto& values=row.at("vehicle_info").at("values").array();
        assert(values.size()==255);
        assert(values.front().string()==(q=="0904"?"CAL-A":"12345678"));
        assert(values.back().string()==(q=="0904"?std::string(16,'A'):"00000000"));
    }
    assert(long_records==2);
    long_info.blank_calid=true;
    const auto long_blank=history::inspect_native_plan(cd::json::parse_report(fixture(long_info)),pair,vin);
    assert(!long_blank.completed&&long_blank.stop_reason=="OBSERVATION_INCOMPLETE");
    const auto long_blank_json=cd::json::parse_report(long_blank.canonical);
    for(const auto& row:long_blank_json.at("steps").array()){
        if(row.at("request_hex").string()=="0904"){
            assert(row.at("status").string()=="FAILED"&&
                row.at("detail").string()=="INVALID_MODE09_EMPTY_IDENTITY"&&
                row.at("vehicle_info").null());
        }
    }
    Fake blank{};blank.classic_info=true;blank.blank_calid=true;
    const auto blank_report=fixture(blank);
    const auto blank_verified=history::inspect_native_plan(cd::json::parse_report(blank_report),pair,vin);
    assert(!blank_verified.completed&&blank_verified.stop_reason=="OBSERVATION_INCOMPLETE");
    const auto blank_json=cd::json::parse_report(blank_verified.canonical);
    const auto& blank_rows=blank_json.at("steps").array();
    const auto blank_row=std::find_if(blank_rows.begin(),blank_rows.end(),[](const auto& row){
        return row.at("request_hex").string()=="0904";
    });
    assert(blank_row!=blank_rows.end()&&blank_row->at("status").string()=="FAILED"&&
        blank_row->at("detail").string()=="INVALID_MODE09_EMPTY_IDENTITY"&&blank_row->at("vehicle_info").null());
    for(unsigned variant=1;variant<=3;++variant){
        Fake monitor{};monitor.mode06_case=variant;
        const auto evidence=fixture(monitor);
        const auto verified=history::inspect_native_plan(cd::json::parse_report(evidence),pair,vin);
        const auto data=cd::json::parse_report(verified.canonical);
        const auto& observations=data.at("steps").array();
        const auto row=std::find_if(observations.begin(),observations.end(),[](const auto& step){
            return step.at("request_hex").string()=="0601";
        });
        assert(row!=observations.end()&&!row->at("response_hex").null());
        if(variant==1){
            assert(verified.completed&&row->at("status").string()=="RAW");
        }else if(variant==2){
            assert(!verified.completed&&verified.stop_reason=="INVALID_MODE06_SELECTED_DATA");
            assert(row->at("detail").string()=="INVALID_MODE06_SELECTED_DATA");
            assert(row+1==observations.end());
            rejects(replace(evidence,R"("stop_reason":"INVALID_MODE06_SELECTED_DATA")",
                R"("stop_reason":"OBSERVATION_INCOMPLETE")"));
            // Appending a valid but never executed exchange is not evidence.
            auto fabricated=cd::json::parse_report(evidence);
            auto& inserted=std::get<cd::json::Value::Array>(
                std::get<cd::json::Value::Object>(fabricated.data).at("steps").data);
            const auto full=cd::json::parse_report(raw);
            const auto& complete_rows=full.at("steps").array();
            const auto next=std::find_if(complete_rows.begin(),complete_rows.end(),[](const auto& step){
                return step.at("request_hex").string()=="0800";
            });
            assert(next!=complete_rows.end());inserted.push_back(*next);
            bool refused=false;
            try{(void)history::inspect_native_plan(fabricated,pair,vin);}
            catch(const std::exception&){refused=true;}
            assert(refused);
        }else{
            assert(!verified.completed&&verified.stop_reason=="OBSERVATION_INCOMPLETE");
            assert(row->at("detail").string()=="INVALID_MODE06_RECORDS"&&row+1!=observations.end());
        }
    }
    Fake closing{};closing.close_fault=true;
    const auto close_report=fixture(closing);
    const auto closed=history::inspect_native_plan(cd::json::parse_report(close_report),pair,vin);
    assert(!closed.completed&&closed.steps==ok.steps&&closed.stop_reason=="TRANSPORT_CLOSE_ERROR");
    const auto closed_data=cd::json::parse_report(closed.canonical);
    assert(closed_data.at("observed_vin").string()==vin&&closed_data.at("final_vin_match").string()=="MATCH");
    assert(closed_data.at("steps").array().size()==ok.steps);
    assert(!cd::json::parse_report(history::native_plan_report(closed)).at("transport_provenance_verified").boolean());
    closing.transport_fault=true;
    const auto earlier=history::inspect_native_plan(cd::json::parse_report(fixture(closing)),pair,vin);
    assert(!earlier.completed&&earlier.steps==2&&earlier.stop_reason=="TRANSPORT_ERROR");
    rejects(replace(earlier.canonical,R"("stop_reason":"TRANSPORT_ERROR")",R"("stop_reason":"TRANSPORT_CLOSE_ERROR")"));
    rejects(replace(close_report,"LINUX_SOCKETCAN_ISOTP","ELM_SERIAL_CLASSIC_ISOTP"));
    const auto proof=cd::json::parse_report(history::native_plan_report(ok));
    assert(!proof.at("physical_vehicle_verified").boolean()&&!proof.at("transport_provenance_verified").boolean());
    rejects(replace(raw,"\"number\":60","\"number\":61"));
    rejects(replace(raw,"\"request_hex\":\"0105\"","\"request_hex\":\"04\""));
    rejects(replace(raw,"\"final_vin_checked\":true","\"final_vin_checked\":false"));
    rejects(replace(raw,"\"advertised_ids\":[5]","\"advertised_ids\":[6]"));
    rejects(replace(raw,"\"physical_vehicle_verified\":false","\"physical_vehicle_verified\":true"));
    rejects(replace(raw,"\"duration_ms\":0","\"duration_ms\":-1"));
    rejects(raw,{0x7e1,0x7e9});
    // Raw discovery has its own explicit entry point; strict replay and
    // network verification must not silently treat it as a declared VIN.
    const auto discovery=fixture({},nullptr);
    rejects(discovery);
    const auto inspect_discovery=[](const std::string& input){
        return history::inspect_native_discovery(cd::json::parse_report(input),pair);
    };
    const auto reject_discovery=[&](const std::string& input){
        bool refused=false;
        try{(void)inspect_discovery(input);}catch(const std::exception&){refused=true;}
        assert(refused);
    };
    const auto discovered=inspect_discovery(discovery);
    assert(discovered.completed&&discovered.vin.empty()&&discovered.steps==11);
    const auto discovered_report=cd::json::parse_report(discovered.canonical);
    assert(discovered_report.at("declared_vin").null());
    assert(discovered_report.at("observed_vin").string()==vin);
    assert(discovered_report.at("vin_match").string()=="NOT_REQUESTED");
    assert(discovered_report.at("final_vin_match").string()=="MATCH");
    reject_discovery(raw);
    reject_discovery(replace(discovery,"\"vin_match\":\"NOT_REQUESTED\"","\"vin_match\":\"MATCH\""));
    reject_discovery(replace(discovery,"\"transport\":\"LINUX_SOCKETCAN_ISOTP\"","\"transport\":\"ELM_SERIAL_CLASSIC_ISOTP\""));
    reject_discovery(replace(discovery,"\"final_vin_checked\":true","\"final_vin_checked\":false"));
    Fake discovery_changed{};discovery_changed.mismatch=true;
    const auto changed=inspect_discovery(fixture(discovery_changed,nullptr));
    assert(!changed.completed&&changed.stop_reason=="VIN_CHANGED");
    Fake discovery_inactive{};discovery_inactive.inactive=true;
    const auto unavailable=inspect_discovery(fixture(discovery_inactive,nullptr));
    assert(!unavailable.completed&&unavailable.steps==0&&unavailable.stop_reason=="CONTEXT_CHANGED");
    Frame frame{pair.rx,false,false,false,{6,0x41,0,8,0,0,0,0}};
    Scan network{};
    network.discovery=replay_discovery(false,true,std::array{frame},"",0);
    network.vin=vin;network.completed=true;network.selected={pair.rx};
    network.ecus={{pair,"PASSED","",raw}};
    auto network_json=report(network);
    auto inspected=history::inspect_network(cd::json::parse_report(network_json),std::string(vin));
    assert(inspected.completed&&inspected.rows[0].native_plan&&inspected.rows[0].native_plan->steps==11);
    // The independent verifier accepts a raw network only through its null
    // VIN declaration, with separately replayed raw reports for every ECU.
    const Pair second_pair{0x7e1,0x7e9};
    auto second_frame=frame;second_frame.id=second_pair.rx;
    // Port the former Python multi-ECU DTC-isolation regression using the
    // real native scanner and independent raw replay, not invented JSON.
    Fake firstDtc{},secondDtc{};
    firstDtc.dtc=0x0123;secondDtc.dtc=0x0456;
    auto third_frame=frame;third_frame.id=0x7ea;
    auto two=network;
    two.discovery=replay_discovery(false,true,std::array{frame,second_frame,third_frame},"",0);
    two.selected={pair.rx,second_pair.rx};
    two.ecus={{pair,"PASSED","",fixture(firstDtc)},{second_pair,"PASSED","",fixture(secondDtc,vin,second_pair)}};
    const auto two_json=report(two);
    const auto isolated=history::inspect_network(cd::json::parse_report(two_json),std::string(vin));
    assert(isolated.completed&&isolated.rows.size()==2&&isolated.selected==two.selected);
    assert(isolated.admission.discovery.eligible.size()==3);
    const auto code=[](const history::NativeInspection& plan){
        const auto report=cd::json::parse_report(plan.canonical);
        for(const auto& step:report.at("steps").array())
            if(step.at("request_hex").string()=="03")
                return step.at("dtc_codes").array().at(0).string();
        throw std::runtime_error("Mode 03 result missing");
    };
    assert(code(*isolated.rows[0].native_plan)=="P0123");
    assert(code(*isolated.rows[1].native_plan)=="P0456");
    auto wrong=two;
    wrong.ecus[1].json=wrong.ecus[0].json;
    bool mixed_denied=false;
    try{(void)history::inspect_network(cd::json::parse_report(report(wrong)),std::string(vin));}
    catch(const std::exception&){mixed_denied=true;}
    assert(mixed_denied);
    Fake alternate{};alternate.alternate_vin=true;
    const auto second_discovery=fixture(alternate,nullptr,second_pair);
    auto raw_network=network;
    raw_network.discovery=replay_discovery(false,true,std::array{frame,second_frame},"",0);
    raw_network.vin.clear();
    raw_network.selected={pair.rx,second_pair.rx};
    raw_network.ecus={{pair,"PASSED","",discovery},{second_pair,"PASSED","",second_discovery}};
    const auto raw_network_json=report(raw_network);
    const auto checked_raw=history::inspect_network(cd::json::parse_report(raw_network_json),{});
    assert(checked_raw.completed&&!checked_raw.vin&&checked_raw.rows.size()==2);
    for(const auto& row:checked_raw.rows)assert(row.native_plan&&row.native_plan->vin.empty());
    const auto raw_proof=cd::json::parse_report(history::report(checked_raw));
    assert(raw_proof.at("verification_scope").string()=="RAW_VIN_DISCOVERY_SELECTED_ECUS");
    assert(raw_proof.at("declared_vin").null()&&!raw_proof.at("physical_vehicle_verified").boolean());
    assert(cd::json::parse_report(checked_raw.rows[1].native_plan->canonical).at("observed_vin").string()=="2G1FA1RXXR0123456");
    const auto rejects_network=[](const std::string& candidate,std::optional<std::string> expected={}){
        bool refused=false;
        try{(void)history::inspect_network(cd::json::parse_report(candidate),expected);}
        catch(const std::exception&){refused=true;}
        assert(refused);
    };
    // A plain network report (without SCJ journals) must also respect
    // nested durations and use one interface for all selected ECU scans.
    auto timed=raw_network;
    timed.ecus[0].json=replace(discovery,"\"duration_ms\":0","\"duration_ms\":60");
    timed.ecus[1].json=replace(second_discovery,"\"duration_ms\":0","\"duration_ms\":50");
    timed.duration_ms=110;
    assert(history::inspect_network(cd::json::parse_report(report(timed)),{}).completed);
    timed.duration_ms=109;rejects_network(report(timed));
    timed.duration_ms=110;
    auto different_interface=timed;
    different_interface.ecus[1].json=replace(timed.ecus[1].json,"\"interface\":\"vcan0\"","\"interface\":\"vcan1\"");
    rejects_network(report(different_interface));
    // Include discovery elapsed only when the outer budget says so.
    timed.discovery=replay_discovery(false,true,std::array{frame,second_frame},"",100);
    timed.budget_ms=1000;timed.budget_includes_discovery=true;timed.duration_ms=210;
    assert(history::inspect_network(cd::json::parse_report(report(timed)),{}).completed);
    timed.duration_ms=209;rejects_network(report(timed));
    timed.completed=false;timed.stop="CLOCK_INVALID";timed.duration_ms=100;
    timed.ecus[1].status="NOT_TESTED";timed.ecus[1].error=timed.stop;
    const auto clock_lost=history::inspect_network(cd::json::parse_report(report(timed)),{});
    assert(!clock_lost.completed&&clock_lost.rows[1].native_plan->completed);
    // New budget metadata is optional for historical native reports, but
    // every present field must agree with the selected campaign chronology.
    assert(!checked_raw.budget_ms&&checked_raw.duration_ms==0);
    auto budgeted=raw_network;
    budgeted.discovery=replay_discovery(false,true,std::array{frame,second_frame},"",100);
    budgeted.duration_ms=200;
    budgeted.budget_ms=1000;
    budgeted.budget_includes_discovery=true;
    const auto budgeted_report=report(budgeted);
    const auto checked_budget=history::inspect_network(cd::json::parse_report(budgeted_report),{});
    assert(checked_budget.completed&&checked_budget.budget_ms==1000&&
        checked_budget.duration_ms==200&&checked_budget.budget_includes_discovery);
    const auto budget_proof=cd::json::parse_report(history::report(checked_budget));
    assert(budget_proof.at("declared_budget_ms").unsigned_integer()==1000);
    assert(budget_proof.at("network_duration_ms").unsigned_integer()==200);
    const CaptureMetadata context{"vcan0","2026-11-30T14:00:00Z","2026-11-30T14:00:01Z",100,1000};
    const auto contextual=report(budgeted,&context);
    auto verified_context=history::inspect_network(cd::json::parse_report(contextual),{});
    assert(verified_context.completed&&verified_context.admission.acquisition==context);
    rejects_network(replace(contextual,"\"acquisition\":"+capture_metadata_json(context),
        "\"acquisition\":"+capture_metadata_json(CaptureMetadata{"other0",context.started_at_utc,context.finished_at_utc,100,1000})));
    auto wrong_budget=context;wrong_budget.budget_ms=999;
    rejects_network(replace(contextual,"\"acquisition\":"+capture_metadata_json(context),
        "\"acquisition\":"+capture_metadata_json(wrong_budget)));
    rejects_network(replace(contextual,"\"physical_context_verified\":false","\"physical_context_verified\":true"));
    rejects_network(replace(budgeted_report,"\"budget_ms\":1000","\"budget_ms\":200"));
    rejects_network(replace(budgeted_report,"\"budget_ms\":1000","\"budget_ms\":0"));
    rejects_network(replace(budgeted_report,"\"budget_ms\":1000","\"budget_ms\":600001"));
    rejects_network(replace(budgeted_report,"\"budget_scope\":\"TOTAL_DISCOVERY_AND_PHYSICAL\"","\"budget_scope\":\"UNKNOWN\""));
    rejects_network(replace(budgeted_report,"\"budget_scope\":","\"missing_scope\":"));
    rejects_network(replace(budgeted_report,"\"duration_ms\":200","\"duration_ms\":99"));
    rejects_network(replace(budgeted_report,"\"duration_ms\":200","\"duration_ms\":3600001"));
    budgeted.budget_includes_discovery=false;budgeted.duration_ms=99;
    assert(history::inspect_network(cd::json::parse_report(report(budgeted)),{}).completed);
    rejects_network(raw_network_json,std::string(vin));
    rejects_network(replace(raw_network_json,"\"declared_vin\":null","\"missing_vin\":null"));
    auto mixed=raw_network;mixed.ecus[0].json=raw;
    rejects_network(report(mixed));
    mixed=raw_network;mixed.vin=vin;
    rejects_network(report(mixed),std::string(vin));
    auto invalid_network=replace(network_json,"\"number\":60","\"number\":61");
    bool rejected=false;
    try{(void)history::inspect_network(cd::json::parse_report(invalid_network),std::string(vin));}
    catch(const std::exception&){rejected=true;}
    assert(rejected);
    network.completed=false;network.stop="CANCELLED";
    network.ecus[0].status="NOT_TESTED";network.ecus[0].error="CANCELLED";
    inspected=history::inspect_network(cd::json::parse_report(report(network)),std::string(vin));
    assert(!inspected.completed&&inspected.rows[0].native_plan->completed);
    // The outer native result cannot fabricate a callback failure while
    // retaining a physical campaign, or label an unattempted row FAILED.
    auto invalid_status=cd::json::parse_report(report(network));
    auto& invalid_rows=std::get<cd::json::Value::Array>(
        std::get<cd::json::Value::Object>(invalid_status.data).at("ecu_reports").data);
    auto& invalid_row=std::get<cd::json::Value::Object>(invalid_rows[0].data);
    invalid_row["status"]=cd::json::Value{std::string("FAILED")};
    rejects_network(cd::json::serialize(invalid_status),std::string(vin));
    auto unattempted=network;
    unattempted.ecus[0].json.clear();
    for(const std::string reason:{"CANCELLED","BUDGET_EXHAUSTED","CLOCK_INVALID",
                                  "TRANSPORT_UNAVAILABLE","CAMPAIGN_FAILED","PHYSICAL_SCAN_FAILED"}){
        unattempted.stop=reason;unattempted.ecus[0].error=reason;
        unattempted.ecus[0].status=reason=="PHYSICAL_SCAN_FAILED"?"FAILED":"NOT_TESTED";
        const auto valid_outcome=history::inspect_network(cd::json::parse_report(report(unattempted)),std::string(vin));
        assert(!valid_outcome.completed&&!valid_outcome.rows[0].native_plan);
        const auto valid_json=report(unattempted);
        const auto invalid=reason=="PHYSICAL_SCAN_FAILED"?"NOT_TESTED":"FAILED";
        auto altered=cd::json::parse_report(valid_json);
        auto& rows=std::get<cd::json::Value::Array>(
            std::get<cd::json::Value::Object>(altered.data).at("ecu_reports").data);
        std::get<cd::json::Value::Object>(rows[0].data)["status"]=cd::json::Value{std::string(invalid)};
        rejects_network(cd::json::serialize(altered),std::string(vin));
        unattempted.ecus[0].status=invalid;
        bool refused=false;
        try{(void)report(unattempted);}catch(const std::invalid_argument&){refused=true;}
        assert(refused);
    }
    auto close_network=network;
    close_network.stop="TRANSPORT_CLOSE_ERROR";
    close_network.ecus[0]={pair,"NOT_TESTED",close_network.stop,close_report};
    const auto retained_close=history::inspect_network(cd::json::parse_report(report(close_network)),std::string(vin));
    assert(!retained_close.completed&&retained_close.rows[0].native_plan->steps==ok.steps);
    auto close_wrong=close_network;
    close_wrong.ecus[0].status="FAILED";
    bool refused_close=false;
    try{(void)report(close_wrong);}catch(const std::invalid_argument&){refused_close=true;}
    assert(refused_close);
    Fake f{};f.partial=true;
    const auto partial=history::inspect_native_plan(cd::json::parse_report(fixture(f)),pair,vin);
    assert(!partial.completed&&partial.stop_reason=="INVENTORY_INCOMPLETE");
    f={};f.mismatch=true;
    const auto mismatch=history::inspect_native_plan(cd::json::parse_report(fixture(f)),pair,vin);
    assert(!mismatch.completed&&mismatch.stop_reason=="VIN_CHANGED");
    f={};f.transport_fault=true;
    const auto fault=history::inspect_native_plan(cd::json::parse_report(fixture(f)),pair,vin);
    assert(!fault.completed&&fault.stop_reason=="TRANSPORT_ERROR"&&fault.steps==2);
    f={};f.oversized=true;
    const auto too_large=fixture(f);
    const auto rejected_length=history::inspect_native_plan(cd::json::parse_report(too_large),pair,vin);
    assert(!rejected_length.completed&&rejected_length.stop_reason=="TRANSPORT_ERROR"&&rejected_length.steps==2);
    assert(too_large.find("UNBOUNDED_TRANSPORT_REPLY")!=std::string::npos);
    f={};f.bad_error_length=true;
    const auto error_length=fixture(f);
    assert(error_length.find("UNBOUNDED_TRANSPORT_REPLY")==std::string::npos);
    assert(history::inspect_native_plan(cd::json::parse_report(error_length),pair,vin).stop_reason=="TRANSPORT_ERROR");
    f={};f.inactive=true;
    const auto inactive=history::inspect_native_plan(cd::json::parse_report(fixture(f)),pair,vin);
    assert(!inactive.completed&&inactive.stop_reason=="CONTEXT_CHANGED"&&inactive.steps==0);
    auto cancelled=replace(fixture(f),"\"cancelled\":false","\"cancelled\":true");
    auto interrupted=history::inspect_native_plan(cd::json::parse_report(cancelled),pair,vin);
    assert(!interrupted.completed&&interrupted.stop_reason=="CONTEXT_CHANGED");
    rejects(replace(raw,"\"cancelled\":false","\"cancelled\":true"));
}
