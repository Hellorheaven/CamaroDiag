#pragma once
#include "j1979_mode08_definition.hpp"
#include <cmath>
#include <stdexcept>
#include <utility>

namespace cd::j1979::mode08 {
// Offline fixture only. No transport dispatch or OEM authorization.
class DpfRegenerationSimulation {
public:
    struct Scope {
        std::string vin,responder;
        bool legacy{};
        bool operator==(const Scope&)const=default;
        bool valid()const {
            if(vin.size()!=17||vin.find_first_not_of("ABCDEFGHJKLMNPRSTUVWXYZ0123456789")!=std::string::npos)return false;
            if(responder.find_first_not_of("0123456789ABCDEF")!=std::string::npos)return false;
            if(legacy)return responder.size()==2&&responder!="00"&&responder!="F1"&&responder!="FF";
            if(responder.size()==3)return responder.starts_with("7E")&&
                std::string_view("89ABCDEF").find(responder[2])!=std::string_view::npos;
            if(responder.size()!=8||!responder.starts_with("18DAF1"))return false;
            const auto tail=std::string_view(responder).substr(6);
            return tail!="F1"&&tail!="FE"&&tail!="FF";
        }
    };
    struct Preflight {
        Scope scope;
        DpfAssessment baseline;
        std::int64_t captured_at_ms{},valid_until_ms{};
        bool profile_conditions_met{},stop_procedure_known{},consent{},baseline_persisted{},intent_persisted{};
    };
    enum class Phase { NotTested,AwaitingReply,ResponsePending,Refused,Uncertain,Acknowledged,
        RegenerationObserved,ReturnToInactiveObserved,AcknowledgedReadbackUncertain };
    explicit DpfRegenerationSimulation(Scope scope,std::int64_t deadline,std::int64_t readback_deadline):
        scope_(std::move(scope)),deadline_(deadline),readback_deadline_(readback_deadline){
        if(!scope_.valid()||deadline_<=0||readback_deadline_<=deadline_)throw std::invalid_argument("Invalid simulated DPF scope or separate deadlines");
    }
    Phase phase()const{return phase_;}
    bool attempted()const{return attempted_;}
    std::string_view reason()const{return reason_;}
    constexpr bool retry_allowed()const{return false;}
    constexpr bool physical_execution_authorized()const{return false;}
    constexpr bool completion_verified()const{return false;}

    std::optional<std::vector<std::uint8_t>> begin(const Preflight& p,std::int64_t now){
        if(attempted_)return {};
        const auto& b=p.baseline;
        if(p.scope!=scope_||now<0||p.captured_at_ms<0||now<p.captured_at_ms||now>=p.valid_until_ms||
            now>=deadline_||b.support!="ADVERTISED"||b.regeneration!="NOT_IN_PROGRESS"||!valid_evidence(b)||
            !p.profile_conditions_met||!p.stop_procedure_known||!p.consent||!p.baseline_persisted||!p.intent_persisted){
            reason_="PREFLIGHT_NOT_ESTABLISHED";return {};
        }
        request_=*request_payload(2,scope_.legacy);baseline_=b;last_time_=last_evidence_time_=now;attempted_=true;
        phase_=Phase::AwaitingReply;reason_.clear();return request_;
    }
    void observe_reply(const Scope& scope,std::span<const std::uint8_t> original,
        std::span<const std::uint8_t> response,std::int64_t now){
        if(phase_!=Phase::AwaitingReply&&phase_!=Phase::ResponsePending)return;
        if(scope!=scope_||now<last_time_||now>=deadline_||
            !std::equal(original.begin(),original.end(),request_.begin(),request_.end())){
            interrupt("RESPONSE_CONTEXT_UNVERIFIED");return;
        }
        last_time_=last_evidence_time_=now;
        const auto reply=classify_exchange(original,scope_.legacy,response);
        reason_=reply.reason;
        phase_=reply.outcome=="ACKNOWLEDGED"?Phase::Acknowledged:
            reply.outcome=="REFUSED"?Phase::Refused:
            reply.reason=="NRC_78_PENDING"?Phase::ResponsePending:Phase::Uncertain;
    }
    void observe_readback(const Scope& scope,const DpfAssessment& observation,std::int64_t now){
        if(phase_!=Phase::Acknowledged&&phase_!=Phase::RegenerationObserved)return;
        if(scope!=scope_||now<last_time_||now<=last_evidence_time_||now>=readback_deadline_||!valid_evidence(observation)){
            interrupt("READBACK_CONTEXT_UNVERIFIED");return;
        }
        const auto change=compare_dpf_state(active_?*active_:*baseline_,observation);
        last_time_=last_evidence_time_=now;
        if(change=="OBSERVED_INACTIVE_TO_ACTIVE"){active_=observation;phase_=Phase::RegenerationObserved;}
        else if(change=="OBSERVED_ACTIVE_TO_INACTIVE")phase_=Phase::ReturnToInactiveObserved;
        else if(change!="NO_OBSERVED_STATE_CHANGE")interrupt("READBACK_EVIDENCE_INCOMPLETE");
    }
    void advance_time(std::int64_t now){
        const bool waiting=phase_==Phase::AwaitingReply||phase_==Phase::ResponsePending;
        const bool reading=phase_==Phase::Acknowledged||phase_==Phase::RegenerationObserved;
        if(!waiting&&!reading)return;
        if(now<last_time_)interrupt("CLOCK_REGRESSION");
        else if(waiting&&now>=deadline_)interrupt("RESPONSE_DEADLINE_EXPIRED");
        else if(reading&&now>=readback_deadline_)interrupt("READBACK_DEADLINE_EXPIRED");
        else last_time_=now;
    }
    void interrupt(std::string_view detail){
        if(phase_==Phase::AwaitingReply||phase_==Phase::ResponsePending)phase_=Phase::Uncertain;
        else if(phase_==Phase::Acknowledged||phase_==Phase::RegenerationObserved)phase_=Phase::AcknowledgedReadbackUncertain;
        else return;
        reason_=detail;
    }
private:
    static bool valid_evidence(const DpfAssessment& b){
        return b.fuel_type&&*b.fuel_type>=0x01&&*b.fuel_type<=0x17&&b.speed_kmh&&*b.speed_kmh<=255&&
            b.rpm&&std::isfinite(*b.rpm)&&*b.rpm>=0&&*b.rpm<=16383.75;
    }
    Scope scope_;
    std::int64_t deadline_,readback_deadline_,last_time_=-1,last_evidence_time_=-1;
    Phase phase_=Phase::NotTested;
    bool attempted_=false;
    std::string reason_;
    std::vector<std::uint8_t> request_;
    std::optional<DpfAssessment> baseline_,active_;
};
}
