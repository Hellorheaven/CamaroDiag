#pragma once
#include <cstdint>
#include <optional>
#include <span>
#include <string>
#include <string_view>
#include <algorithm>
#include <initializer_list>
#include <vector>
#include "j1979_multi.hpp"
#include "j1979_status.hpp"

namespace cd::j1979::mode08 {
// J1979-DA OCT2011 Annex F table F1. Documentary definitions only.
inline constexpr std::string_view reference="SAE-J1979DA-2011-F1";
enum class TidStatus { UNKNOWN, UNSUPPORTED, SUPPORTED_VERIFIED, PROVISIONAL_UNVERIFIED, SPEC_INCOMPLETE };
inline TidStatus status(unsigned tid,std::optional<bool> advertised){
    if(!tid||tid>255||tid%32==0||!advertised)return TidStatus::UNKNOWN;
    if(!*advertised)return TidStatus::UNSUPPORTED;
    return tid==1?TidStatus::SUPPORTED_VERIFIED:TidStatus::PROVISIONAL_UNVERIFIED;
}
inline std::string_view status_name(TidStatus value){
    switch(value){
        case TidStatus::UNSUPPORTED:return "UNSUPPORTED";
        case TidStatus::SUPPORTED_VERIFIED:return "SUPPORTED_VERIFIED";
        case TidStatus::PROVISIONAL_UNVERIFIED:return "PROVISIONAL_UNVERIFIED";
        case TidStatus::SPEC_INCOMPLETE:return "SPEC_INCOMPLETE";
        default:return "UNKNOWN";
    }
}
// One admitted bitmap page, with distinct CAN and historical layouts.
inline std::optional<bool> bitmap_support(unsigned tid,unsigned basis,bool legacy,
    std::span<const std::uint8_t> payload){
    const std::size_t offset=legacy?3u:2u;
    if(basis>0xe0||basis%32!=0||tid<=basis||tid>basis+31||
        payload.size()!=offset+4||payload[0]!=0x48||payload[1]!=basis||
        (legacy&&payload[2]!=0)||(basis==0xe0&&(payload.back()&1)))return std::nullopt;
    const unsigned bit=tid-basis-1;
    return (payload[offset+bit/8]&(0x80u>>(bit%8)))!=0;
}
struct TidEvent{
    unsigned tid{};TidStatus status=TidStatus::UNKNOWN;std::optional<unsigned> nrc;
    std::string_view reason;std::string raw_response;
    constexpr bool retry_allowed()const{return false;}
    constexpr bool execution_authorized()const{return false;}
};
// Request and source correlation are external prerequisites. No I/O.
inline TidEvent observe_tid(unsigned tid,std::optional<bool> advertised,std::string_view raw,
    std::span<const std::uint8_t> pdu,bool correlated=false){
    TidEvent e{tid,status(tid,advertised),std::nullopt,"UNVERIFIED_RESPONSE",std::string(raw)};
    if(!correlated||!tid||tid>255||tid%32==0||pdu.size()!=3||pdu[0]!=0x7f||pdu[1]!=8||!pdu[2])return e;
    e.nrc=pdu[2];
    switch(*e.nrc){
        case 0x11:e.status=TidStatus::UNSUPPORTED;e.reason="SERVICE_NOT_SUPPORTED";break;
        case 0x12:e.status=TidStatus::UNSUPPORTED;e.reason="SUBFUNCTION_NOT_SUPPORTED";break;
        case 0x13:e.status=TidStatus::SPEC_INCOMPLETE;e.reason="INVALID_LENGTH_OR_FORMAT";break;
        case 0x31:e.status=TidStatus::SPEC_INCOMPLETE;e.reason="REQUEST_OUT_OF_RANGE";break;
        case 0x22:e.reason="CONDITIONS_NOT_CORRECT";break;
        case 0x33:e.reason="SECURITY_ACCESS_DENIED";break;
        case 0x78:e.reason="RESPONSE_PENDING";break;
        default:e.reason="ECU_REFUSAL";
    }
    return e;
}
inline std::optional<std::string_view> key(unsigned tid){
    switch(tid){
        case 1:return "evap-leak-test-preparation";
        case 2:return "diesel-particulate-filter-regeneration-request";
        default:return std::nullopt;
    }
}
// Documentary inventory recognition does not add a control wire contract.
inline std::optional<std::string_view> documentary_key(unsigned tid){
    if(tid==3)return "inducement-system-reinitialization";
    return key(tid);
}
// F1 application PDU only; not a transport authorization.
inline std::optional<std::vector<std::uint8_t>> request_payload(unsigned tid,bool legacy){
    if(!key(tid))return std::nullopt;
    std::vector<std::uint8_t> result(legacy?7u:2u,0);
    result[0]=8;result[1]=static_cast<std::uint8_t>(tid);
    return result;
}
struct Reply{std::string outcome;std::string reason;};

// One already correlated ECU/capture. These are not transport permissions.
struct DpfObservation{
    std::span<const std::uint8_t> request,response;
    bool accepted{};
};
struct DpfMeasurement{
    unsigned pid{};
    MultiSignal signal;
};
struct DpfAssessment{
    std::string_view support="UNVERIFIED";
    std::optional<unsigned> fuel_type;
    std::string_view regeneration="UNVERIFIED",regeneration_type="UNVERIFIED";
    std::optional<unsigned> speed_kmh;
    std::optional<double> rpm;
    std::vector<DpfMeasurement> measurements;
    constexpr bool activation_authorized()const{return false;}
    std::string_view reason()const{
        if(support=="NOT_ADVERTISED")return "TID_02_NOT_ADVERTISED";
        if(support!="ADVERTISED")return "TID_02_UNVERIFIED";
        if(regeneration=="IN_PROGRESS")return "REGENERATION_ALREADY_IN_PROGRESS";
        if(!fuel_type||regeneration=="UNVERIFIED"||!speed_kmh||!rpm)return "OPERATING_EVIDENCE_INCOMPLETE";
        return "OEM_CONDITIONS_REQUIRED";
    }
};
// Compare caller-correlated observations; the order is supplied, not verified.
inline std::string_view compare_dpf_state(const DpfAssessment& first,const DpfAssessment& second){
    if(first.support!="ADVERTISED"||second.support!="ADVERTISED"||!first.fuel_type||!second.fuel_type)
        return "INSUFFICIENT_EVIDENCE";
    if(first.fuel_type!=second.fuel_type)return "FUEL_TYPE_CHANGED";
    const auto known=[](std::string_view state){return state=="IN_PROGRESS"||state=="NOT_IN_PROGRESS";};
    if(!known(first.regeneration)||!known(second.regeneration))return "INSUFFICIENT_EVIDENCE";
    if(first.regeneration==second.regeneration)return "NO_OBSERVED_STATE_CHANGE";
    return second.regeneration=="IN_PROGRESS"?"OBSERVED_INACTIVE_TO_ACTIVE":"OBSERVED_ACTIVE_TO_INACTIVE";
}
inline DpfAssessment assess_dpf(std::span<const DpfObservation> observations,bool legacy=false){
    using Bytes=std::span<const std::uint8_t>;
    const auto read=[&](std::initializer_list<std::uint8_t> request,
                         std::initializer_list<std::uint8_t> prefix,std::size_t length)->Bytes{
        const DpfObservation* selected=nullptr;
        for(const auto& row:observations){
            if(!std::equal(row.request.begin(),row.request.end(),request.begin(),request.end()))continue;
            if(selected)return {};
            selected=&row;
        }
        if(!selected||!selected->accepted||selected->response.size()!=length||
            !std::equal(prefix.begin(),prefix.end(),selected->response.begin()))return {};
        return selected->response;
    };
    DpfAssessment result{};
    const auto bitmap=legacy?read({8,0,0,0,0,0,0},{0x48,0,0},7):read({8,0},{0x48,0},6);
    if(const auto supported=bitmap_support(2,0,legacy,bitmap))
        result.support=*supported?"ADVERTISED":"NOT_ADVERTISED";
    const auto fuel=read({1,0x51},{0x41,0x51},3);
    if(!fuel.empty())result.fuel_type=fuel[2];
    const auto aftertreatment=read({1,0x8b},{0x41,0x8b},9);
    // SAE J1979DA_201110 B118; no support bit, no interpreted field.
    if(!aftertreatment.empty()&&!(aftertreatment[2]&0x80)&&!(aftertreatment[3]&0xf0)){
        if(aftertreatment[2]&1)result.regeneration=(aftertreatment[3]&1)?"IN_PROGRESS":"NOT_IN_PROGRESS";
        if(aftertreatment[2]&2)result.regeneration_type=(aftertreatment[3]&2)?"ACTIVE":"PASSIVE";
    }
    const auto speed=read({1,0x0d},{0x41,0x0d},3);
    if(!speed.empty())result.speed_kmh=speed[2];
    const auto rpm=read({1,0x0c},{0x41,0x0c},4);
    if(!rpm.empty())result.rpm=(rpm[2]*256u+rpm[3])/4.0;
    // Reuse the standard decoder, retaining EGT sensor numbering rather
    // than guessing an inlet/outlet mapping or a safe regeneration limit.
    for(const std::uint8_t pid:{0x78,0x79,0x7a,0x7b,0x7c,0x86,0x8b,0x98,0x99,0xc6}){
        const auto width=multi_width(pid);
        if(!width)continue;
        const auto raw=read({1,pid},{0x41,pid},*width+2u);
        if(raw.empty())continue;
        const std::uint8_t request[]={1,pid};
        if(const auto decoded=multi_signal({request,raw,true}))
            for(const auto& signal:decoded->signals)result.measurements.push_back({pid,signal});
    }
    return result;
}
// J1979-DA OCT2011 B115. Audit the same history block or retained history rotations only when
// chronology, ECU identity and traveled whole kilometers are independently
// established. This is a read-only consistency check, not TID 03 admission.
inline std::string_view audit_scr_history(std::span<const std::uint8_t> before,
    std::span<const std::uint8_t> after,bool same_scope_and_chronology_verified,
    std::optional<int> distance_km){
    if(!same_scope_and_chronology_verified||!distance_km||*distance_km<0)
        return "CONTEXT_UNVERIFIED";
    using Bytes=std::span<const std::uint8_t>;
    const auto word=[](Bytes p,std::size_t i){return (int(p[i])<<8)|p[i+1];};
    const auto valid=[&](Bytes p){
        constexpr std::uint8_t q[]{1,0x88};
        return p.size()==15&&status_record({q,p,true}).has_value()&&
            word(p,7)<10000&&word(p,5)<=word(p,7)&&word(p,9)<=10000&&
            word(p,11)<=10000&&word(p,13)<=10000;
    };
    if(!valid(before)||!valid(after))return "INVALID_HISTORY_RECORD";
    const auto expected=std::int64_t(word(before,7))+*distance_km;
    if(expected>=40000)return "ROTATION_UNVERIFIED";
    if(expected>=20000){
        const int rotations=static_cast<int>(expected/10000);
        if(word(after,7)!=expected%10000)return "DISTANCE_COUNTER_MISMATCH";
        const auto completed=word(after,7+2*rotations)-word(before,5);
        if(completed<0||completed>10000-word(before,7))return "ACTIVE_COUNTER_MISMATCH";
        const auto cause=[](Bytes p,int block){return (p[3+block/2]>>(4*(block%2)))&0x0f;};
        if((cause(before,0)&~cause(after,rotations))!=0)return "CURRENT_HISTORY_BITS_LOST";
        for(int block=1;block<=3-rotations;++block)
            if(cause(before,block)!=cause(after,block+rotations)||
                word(before,7+2*block)!=word(after,7+2*(block+rotations)))
                return "OLDER_HISTORY_CHANGED";
        return "CONSISTENT_RETAINED_HISTORY";
    }
    if(expected>=10000){
        if(word(after,7)!=expected-10000)return "DISTANCE_COUNTER_MISMATCH";
        const auto completed=word(after,9)-word(before,5);
        if(completed<0||completed>10000-word(before,7))return "ACTIVE_COUNTER_MISMATCH";
        if(((before[3]&0x0f)&~(after[3]>>4))!=0)return "CURRENT_HISTORY_BITS_LOST";
        if((before[3]>>4)!=(after[4]&0x0f)||(before[4]&0x0f)!=(after[4]>>4)||
            word(before,9)!=word(after,11)||word(before,11)!=word(after,13))
            return "OLDER_HISTORY_CHANGED";
        return "CONSISTENT_SINGLE_ROTATION";
    }
    if(word(after,7)!=expected)return "DISTANCE_COUNTER_MISMATCH";
    const auto increment=word(after,5)-word(before,5);
    if(increment<0||increment>*distance_km)return "ACTIVE_COUNTER_MISMATCH";
    if((before[3]&0x0f&~after[3])!=0)return "CURRENT_HISTORY_BITS_LOST";
    // A definite historical contradiction must not be masked by an inconclusive change.
    if((before[3]&0xf0)!=(after[3]&0xf0)||before[4]!=after[4]||
        !std::equal(before.begin()+9,before.end(),after.begin()+9))
        return "OLDER_HISTORY_CHANGED";
    if(*distance_km==0&&(before[3]&0x0f)!=(after[3]&0x0f))
        return "STATIONARY_HISTORY_CHANGE_UNVERIFIED";
    return "CONSISTENT_WITHIN_BLOCK";
}
// Conditional offline review: no authenticated identity, chronology or distance.
struct ScrHistoryReview {
    std::string_view outcome;
    int declared_distance_km;
    std::string_view inducement_transition;
    constexpr bool conditional_only()const{return true;}
    constexpr bool context_verified()const{return false;}
    constexpr bool reinitialization_verified()const{return false;}
};
inline std::optional<ScrHistoryReview> review_scr_history_hex(std::string_view before,
    std::string_view after,int distance_km){
    if(distance_km<0)return std::nullopt;
    const auto parse=[](std::string_view text)->std::optional<std::vector<std::uint8_t>>{
        if(text.size()!=30)return std::nullopt;
        const auto digit=[](char c)->int{
            if(c>='0'&&c<='9')return c-'0';
            if(c>='A'&&c<='F')return c-'A'+10;
            return -1;
        };
        std::vector<std::uint8_t> result;
        result.reserve(15);
        for(std::size_t i=0;i<text.size();i+=2){
            const int a=digit(text[i]),b=digit(text[i+1]);
            if(a<0||b<0)return std::nullopt;
            result.push_back(static_cast<std::uint8_t>((a<<4)|b));
        }
        return result;
    };
    const auto a=parse(before),b=parse(after);
    if(!a||!b)return std::nullopt;
    const auto outcome=audit_scr_history(*a,*b,true,distance_km);
    const bool active_before=((*a)[2]&0x80)!=0,active_after=((*b)[2]&0x80)!=0;
    const auto transition=outcome=="INVALID_HISTORY_RECORD"?"UNVERIFIED":
        active_before?(active_after?"OBSERVED_STILL_ACTIVE":"OBSERVED_ACTIVE_TO_INACTIVE"):
            (active_after?"OBSERVED_INACTIVE_TO_ACTIVE":"OBSERVED_STILL_INACTIVE");
    return ScrHistoryReview{outcome,distance_km,transition};
}
struct InducementAssessment{
    std::string_view support="UNVERIFIED";
    std::vector<StatusRecord> states;
    std::vector<DpfMeasurement> measurements;
    std::optional<std::string> scr_history_pdu_hex;
    constexpr bool activation_authorized()const{return false;}
    std::string_view reason()const{
        if(support=="ADVERTISED")return "WIRE_CONTRACT_AND_OEM_CONDITIONS_REQUIRED";
        return support=="NOT_ADVERTISED"?"TID_03_NOT_ADVERTISED":"TID_03_UNVERIFIED";
    }
};
inline InducementAssessment assess_inducement(std::span<const DpfObservation> observations,bool legacy=false){
    using Bytes=std::span<const std::uint8_t>;
    const auto read=[&](unsigned mode,unsigned pid,unsigned width)->Bytes{
        const DpfObservation* selected=nullptr;
        for(const auto& row:observations){
            if(row.request.size()!=2||row.request[0]!=mode||row.request[1]!=pid)continue;
            if(selected)return {};
            selected=&row;
        }
        if(!selected||!selected->accepted||selected->response.size()!=width+2||
            selected->response[0]!=mode+0x40||selected->response[1]!=pid)return {};
        return selected->response;
    };
    InducementAssessment result{};
    Bytes bitmap;
    if(legacy){
        constexpr std::uint8_t request[]{8,0,0,0,0,0,0};
        const DpfObservation* selected=nullptr;
        bool duplicate=false;
        for(const auto& row:observations){
            if(!std::equal(row.request.begin(),row.request.end(),request,request+sizeof(request)))continue;
            if(selected){duplicate=true;break;}
            selected=&row;
        }
        if(!duplicate&&selected&&selected->accepted&&selected->response.size()==7&&
            selected->response[0]==0x48&&selected->response[1]==0&&selected->response[2]==0)
            bitmap=selected->response;
    }else bitmap=read(8,0,4);
    if(const auto supported=bitmap_support(3,0,legacy,bitmap))
        result.support=*supported?"ADVERTISED":"NOT_ADVERTISED";
    const auto scr=read(1,0x88,13);
    const bool valid_scr=!scr.empty()&&audit_scr_history(scr,scr,true,0)=="CONSISTENT_WITHIN_BLOCK";
    for(const std::uint8_t pid:{0x85,0x88,0x94,0xc6,0xc8}){
        if(pid==0x88&&!valid_scr)continue;
        const std::uint8_t request[]={1,pid};
        if(const auto width=status_width(pid)){
            const auto raw=read(1,pid,*width);
            if(!raw.empty())if(auto decoded=status_record({request,raw,true}))
                result.states.push_back(std::move(*decoded));
        }
        if(const auto width=multi_width(pid)){
            const auto raw=read(1,pid,*width);
            if(!raw.empty())if(const auto decoded=multi_signal({request,raw,true}))
                for(const auto& signal:decoded->signals)result.measurements.push_back({pid,signal});
        }
    }
    if(valid_scr){
        constexpr char digits[]="0123456789ABCDEF";
        std::string hex;
        for(const auto b:scr){hex+=digits[b>>4];hex+=digits[b&15];}
        result.scr_history_pdu_hex=std::move(hex);
    }
    return result;
}
inline std::string hex_byte(std::uint8_t b){
    constexpr char digits[]="0123456789ABCDEF";
    return {digits[b>>4],digits[b&15]};
}
// Accept only a correlated single-ECU payload. No TX, no retry, no completion claim.
inline Reply classify(unsigned tid,bool legacy,std::span<const std::uint8_t> payload){
    const Reply uncertain{"UNCERTAIN","INVALID_OR_INCOMPLETE_RESPONSE"};
    if(!key(tid))return uncertain;
    if(payload.size()==3&&payload[0]==0x7F&&payload[1]==8&&payload[2]!=0){
        // The outcome remains compatible with historic captures; no automatic retry.
        if(payload[2]==0x78)return {"UNCERTAIN","NRC_78_PENDING"};
        return {"REFUSED","NRC_"+hex_byte(payload[2])};
    }
    if(payload.size()!=(legacy?7u:2u)||payload[0]!=0x48||payload[1]!=tid)return uncertain;
    if(!legacy)return {"ACKNOWLEDGED",{}};
    for(unsigned i=3;i<7;++i)if(payload[i]!=0)return uncertain;
    return payload[2]==0?Reply{"ACKNOWLEDGED",{}}:Reply{"REFUSED","LEGACY_DATA_A_"+hex_byte(payload[2])};
}
inline Reply classify_exchange(std::span<const std::uint8_t> request,bool legacy,
                               std::span<const std::uint8_t> response){
    if(request.size()<2)return {"UNCERTAIN","INVALID_OR_INCOMPLETE_REQUEST"};
    const auto expected=request_payload(request[1],legacy);
    if(!expected||!std::equal(request.begin(),request.end(),expected->begin(),expected->end()))
        return {"UNCERTAIN","INVALID_OR_INCOMPLETE_REQUEST"};
    return classify(request[1],legacy,response);
}
// Preserve existing per-source NRC labels and distinguish manufacturer Data A.
inline std::string legacy_ack(std::span<const std::uint8_t> payload){
    const auto reply=classify(1,true,payload);
    if(reply.outcome!="REFUSED")return reply.outcome;
    return "REFUSED_"+(reply.reason.starts_with("NRC_")?reply.reason.substr(4):reply.reason);
}
// Earlier reports conservatively called an exact Data A refusal uncertain.
// Accept that historical underclaim, never a fabricated ACK or refusal byte.
inline bool compatible_legacy_ack(std::string_view recorded,std::string_view expected){
    return recorded==expected||(recorded=="UNCERTAIN"&&expected.starts_with("REFUSED_LEGACY_DATA_A_"));
}
}
