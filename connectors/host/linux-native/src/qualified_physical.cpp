#include "qualified_physical.hpp"
#include "qualified_socket_internal.hpp"
#include "j1979_socketcan_bitrate.hpp"
#include "gmlan_identity.hpp"
#include "native_evidence_io.hpp"
#include "native_json.hpp"
#include <chrono>
#include <filesystem>
#include <memory>
#include <thread>

namespace cd::qualified {
namespace {
using Clock=std::chrono::steady_clock;
std::string hex(Bytes bytes){
    constexpr char digits[]="0123456789ABCDEF";
    std::string result;result.reserve(bytes.size()*2);
    for(auto byte:bytes){result+=digits[byte>>4];result+=digits[byte&15];}
    return result;
}
class PhysicalSession final:public ParameterSession,public ActuatorSession{
    std::string interface_;
    const Parameter* parameter_{};
    const Actuator* actuator_{};
    const PhysicalRoute& route_;
    std::function<bool()> consent_;
    detail::QualifiedSocket socket_;
    Secret target_;
    std::string backup_path_;
    std::unique_ptr<evidenceio::ReservedOutput> backup_;
    Secret backup_record_{};
    bool entered_{},ever_entered_{},closed_{},attempted_write_{},attempted_activation_{};
    std::optional<Clock::time_point> effect_deadline_;
    bool physical_bitrate()const{
        return j1979::socketcan::matches_configured_bitrate(interface_,route_.bitrate());
    }
    void require_current()const{
        if(!same_connection()||!consent_())throw std::runtime_error("Physical operation context changed");
    }
    Data read_did(std::uint16_t did){
        require_current();
        if(!route_.allows_read(did))throw std::invalid_argument("DID outside OEM observation scope");
        unsigned timeout=2500;
        if(effect_deadline_){
            auto remaining=std::chrono::duration_cast<std::chrono::milliseconds>(*effect_deadline_-Clock::now()).count();
            if(remaining<=0)throw std::runtime_error("Actuator observation budget exhausted");
            timeout=static_cast<unsigned>(std::min<std::int64_t>(remaining,750));
        }
        const Data request{0x22,static_cast<std::uint8_t>(did>>8),static_cast<std::uint8_t>(did)};
        Secret reply{socket_.exchange(request,timeout,[&]{return owner_stationary_consented()&&
            (!effect_deadline_||Clock::now()<*effect_deadline_);})};
        require_current();
        if(reply.bytes.size()<4||reply.bytes[0]!=0x62||!matches_reply(request,reply.bytes))
            throw std::runtime_error("No positive DID observation");
        return Data(reply.bytes.begin()+3,reply.bytes.end());
    }
    DidReader reader(){return [this](std::uint16_t did){return read_did(did);};}
    template<class Result> Result exclusive_impl(const std::function<Result()>& run){
        if(ever_entered_||closed_||!consent_()||!physical_bitrate())return {};
        ever_entered_=true;
        if(parameter_){
            // Reserve a new owner-only output BEFORE opening the channel.
            // On failure or cancellation, an empty/partial file may remain.
            try{backup_=std::make_unique<evidenceio::ReservedOutput>(backup_path_.c_str());}
            catch(...){return {};}
            if(!socket_.open(interface_.c_str(),*parameter_,target_.bytes))return {};
        }else if(!socket_.open(interface_.c_str(),*actuator_))return {};
        entered_=true;
        struct Reset{bool& entered;~Reset(){entered=false;}} reset{entered_};
        return run();
    }
public:
    PhysicalSession(const char* interface,const Parameter& p,Bytes target,
        std::function<bool()> consent,const char* backup_path)
        :interface_(interface),parameter_(&p),route_(*p.route()),consent_(std::move(consent)),
         target_{Data(target.begin(),target.end())},backup_path_(backup_path){}
    PhysicalSession(const char* interface,const Actuator& a,std::function<bool()> consent)
        :interface_(interface),actuator_(&a),route_(*a.route()),consent_(std::move(consent)),target_{}{}
    WriteResult exclusive(const std::function<WriteResult()>& run)override{return exclusive_impl(run);}
    ControlResult exclusive(const std::function<ControlResult()>& run)override{return exclusive_impl(run);}
    bool same_connection()const override{return entered_&&!closed_&&socket_.current()&&physical_bitrate();}
    bool owner_stationary_consented()const override{return !closed_&&consent_()&&(!entered_||same_connection());}
    std::optional<Identity> read_identity()override{
        require_current();
        auto decoded=route_.decode_identity(reader());
        require_current();
        if(!decoded||!decoded->complete())return {};
        if(parameter_){
            const auto stable=gmlan::read_stable(decoded->vin,
                [&](gmlan::Bytes request,gmlan::Data& reply){
                    try{require_current();reply=socket_.exchange(request,1500,[&]{return owner_stationary_consented();});require_current();return 0;}
                    catch(...){return -1;}
                },[&]{return owner_stationary_consented();});
            if(!stable.completed||stable.second.vin!=decoded->vin||stable.second.osid!=decoded->os)return {};
        }
        return decoded;
    }
    bool fresh_admission(const Actuator& a)override{
        return &a==actuator_&&same_connection()&&consent_()&&read_identity()==a.expected()&&
            route_.read_admission(reader())&&same_connection()&&consent_();
    }
    bool observe_effect(const Actuator& a,unsigned budget)override{
        if(&a!=actuator_||!attempted_activation_||!budget||budget>750)return false;
        effect_deadline_=Clock::now()+std::chrono::milliseconds(budget);
        struct Reset{std::optional<Clock::time_point>& deadline;~Reset(){deadline.reset();}} reset{effect_deadline_};
        while(same_connection()&&consent_()&&Clock::now()<*effect_deadline_){
            if(route_.read_effect(reader()))return same_connection()&&consent_()&&Clock::now()<*effect_deadline_;
            std::this_thread::sleep_for(std::chrono::milliseconds(20));
        }
        return false;
    }
    Data exchange(Bytes request,unsigned timeout)override{
        if(!same_connection())throw std::runtime_error("Original physical channel lost");
        if(parameter_){
            require_current();
            const auto read=parameter_->read_request();
            if(std::equal(request.begin(),request.end(),read.begin(),read.end())){
                auto response=socket_.exchange(request,timeout,[&]{return owner_stationary_consented();});require_current();return response;
            }
            Secret expected{parameter_->write_request(target_.bytes)};
            if(attempted_write_||!std::equal(request.begin(),request.end(),expected.bytes.begin(),expected.bytes.end())||
                !backup_||!backup_->preserved(backup_record_.bytes))
                throw std::runtime_error("No current qualified write or recoverable original");
            if(!route_.read_admission(reader()))throw std::runtime_error("Physical admission not current");
            require_current();
            attempted_write_=true;
        }else{
            const auto activate=actuator_->request();
            if(std::equal(request.begin(),request.end(),activate.begin(),activate.end())){
                if(attempted_activation_)throw std::runtime_error("Activation already attempted");
                require_current();
                if(!route_.read_admission(reader()))throw std::runtime_error("Physical admission not current");
                require_current();attempted_activation_=true;
            }else if(!attempted_activation_)throw std::runtime_error("No original actuation to restore");
        }
        // QualifiedSocket independently limits complete request bytes and
        // one-shot slots; cleanup is permitted only on the original channel.
        const bool cleanup=actuator_&&((request.size()==2&&request[0]==0xae&&request[1]==0)||
            (request.size()==1&&request[0]==0x20));
        return socket_.exchange(request,timeout,[&]{return same_connection()&&(cleanup||consent_())&&
            (!parameter_||(backup_&&backup_->preserved(backup_record_.bytes)));});
    }
    bool persist_original(const Parameter& d,Bytes original)override{
        require_current();
        if(&d!=parameter_||attempted_write_||!backup_||!backup_->empty()||
            original.size()!=static_cast<std::size_t>(d.width()))return false;
        char hash[65]{};
        if(!evidenceio::sha256(original,hash))return false;
        const auto& id=d.expected();
        const auto q=[](std::string_view s){return json::quote(s);};
        auto record=std::string("{\"schema\":\"camarodiag-flexfuel-parameter-original-v1\",")+
            "\"state\":\"ORIGINAL_SAVED_WRITE_STATUS_UNKNOWN\",\"editorNumber\":"+std::to_string(d.editor())+
            ",\"vin\":"+q(id.vin)+",\"controllerFamily\":"+q(id.family)+",\"hardwarePartNumber\":"+q(id.hardware)+
            ",\"operatingSystemId\":"+std::to_string(id.os)+",\"calibrationId\":"+q(id.calibration)+
            ",\"calibrationVerificationNumber\":"+q(id.cvn)+",\"readDid\":"+std::to_string(d.read_did())+
            ",\"writeDid\":"+std::to_string(d.write_did())+",\"writeService\":"+q(d.dialect()==Dialect::gmlan3b?"Gmlan3B":"Uds2E")+
            ",\"evidenceReference\":"+q(d.source())+",\"originalHex\":"+q(hex(original))+
            ",\"originalSha256\":"+q(hash)+"}";
        backup_record_.bytes.assign(record.begin(),record.end());
        OPENSSL_cleanse(record.data(),record.size());
        return backup_->persist(backup_record_.bytes)&&backup_->preserved(backup_record_.bytes);
    }
    bool close_confirmed(){
        if(closed_)return false;
        closed_=true;const bool channel=socket_.close();
        const bool saved=!backup_||backup_record_.bytes.empty()||backup_->finish();
        return channel&&saved;
    }
};
}
WriteResult run_physical_parameter(const char* interface,int editor,const Identity& expected,
    Bytes reviewed,Bytes requested,const std::function<bool()>& consent,const char* new_private_backup){
    const Parameter* selected=nullptr;
    for(const auto& p:qualified_parameters()){
        if(p.editor()!=editor||p.expected()!=expected||!p.default_session_verified()||!p.route())continue;
        if(selected)return {};
        selected=&p;
    }
    if(!selected||!interface||!new_private_backup||!consent||!consent()||
        !std::filesystem::path(new_private_backup).is_absolute()||
        reviewed.size()!=static_cast<std::size_t>(selected->width())||!selected->allows(requested))return {};
    PhysicalSession session(interface,*selected,requested,consent,new_private_backup);
    auto result=execute_qualified(editor,expected,reviewed,requested,session);
    if(!session.close_confirmed())result.outcome="CLEANUP_FAILED";
    return result;
}
ControlResult run_physical_actuator(const char* interface,std::string_view name,const Identity& expected,
    const std::function<bool()>& consent){
    const Actuator* selected=nullptr;
    for(const auto& a:qualified_actuators()){
        if(a.name()!=name||a.expected()!=expected||!a.route())continue;
        if(selected)return {};
        selected=&a;
    }
    if(!selected||!interface||!consent||!consent())return {};
    PhysicalSession session(interface,*selected,consent);
    auto result=execute_qualified(name,expected,session);
    if(!session.close_confirmed()){result.outcome="CLEANUP_FAILED";result.restored=false;}
    return result;
}
}
