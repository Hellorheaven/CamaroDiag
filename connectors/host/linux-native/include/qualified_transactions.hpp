#pragma once
#include <algorithm>
#include <array>
#include <cstdint>
#include <functional>
#include <optional>
#include <span>
#include <stdexcept>
#include <string>
#include <string_view>
#include <vector>
#include <openssl/crypto.h>

namespace cd::qualified {
using Data=std::vector<std::uint8_t>;
using Bytes=std::span<const std::uint8_t>;
struct Identity {
    std::string vin,family,hardware;
    std::uint32_t os{};
    std::string calibration,cvn;
    bool operator==(const Identity&)const=default;
    bool complete()const {
        return vin.size()==17&&std::all_of(vin.begin(),vin.end(),[](char c){
            return (c>='0'&&c<='9')||(c>='A'&&c<='H')||(c>='J'&&c<='N')||c=='P'||(c>='R'&&c<='Z');
        })&&os&&os!=0xffffffffu&&!family.empty()&&!hardware.empty()&&!calibration.empty()&&!cvn.empty();
    }
    bool same_endpoint(const Identity& i)const{
        return vin==i.vin&&family==i.family&&hardware==i.hardware&&os==i.os&&calibration==i.calibration;
    }
};
enum class Dialect{gmlan3b,uds2e};
using DidReader=std::function<Data(std::uint16_t)>;
class PhysicalRoute{
    std::uint32_t tx_,rx_;unsigned protocol_;std::vector<std::uint16_t> dids_;
    std::function<std::optional<Identity>(const DidReader&)> identity_;
    std::function<bool(const DidReader&)> admission_,effect_;
public:
    PhysicalRoute(std::uint32_t tx,std::uint32_t rx,unsigned protocol,std::vector<std::uint16_t> dids,
        std::function<std::optional<Identity>(const DidReader&)> identity,
        std::function<bool(const DidReader&)> admission,std::function<bool(const DidReader&)> effect={})
        :tx_(tx),rx_(rx),protocol_(protocol),dids_(std::move(dids)),identity_(std::move(identity)),
         admission_(std::move(admission)),effect_(std::move(effect)){
        const auto maximum=protocol_==34||protocol_==36?0x1fffffffu:0x7ffu;
        // Linux scope is standard two-wire CAN only. Do not equate configured
        // bitrate with a verified single-wire transceiver.
        if((protocol_!=33&&protocol_!=34&&protocol_!=35&&protocol_!=36)||
            !tx_||!rx_||tx_>maximum||rx_>maximum||tx_==rx_||tx_==0x7df||
            (extended()&&(tx_<=0x7ff||rx_<=0x7ff))||
            (tx_&0x1fff0000u)==0x18db0000u||dids_.empty()||dids_.size()>64||!identity_||!admission_)
            throw std::invalid_argument("Incomplete OEM physical route");
    }
    std::uint32_t tx()const{return tx_;}
    std::uint32_t rx()const{return rx_;}
    unsigned protocol()const{return protocol_;}
    unsigned bitrate()const{return protocol_==33||protocol_==34?500000u:250000u;}
    bool extended()const{return protocol_==34||protocol_==36;}
    bool allows_read(std::uint16_t did)const{return std::find(dids_.begin(),dids_.end(),did)!=dids_.end();}
    std::optional<Identity> decode_identity(const DidReader& read)const{return identity_(read);}
    bool read_admission(const DidReader& read)const{return admission_(read);}
    bool has_effect()const{return bool(effect_);}
    bool read_effect(const DidReader& read)const{return effect_&&effect_(read);}
};
class Parameter {
    int editor_;Identity expected_;std::uint16_t read_did_,write_did_;Dialect service_;
    int width_;std::vector<Data> values_;std::string source_;bool default_session_verified_;
    std::optional<PhysicalRoute> route_;
public:
    Parameter(int editor,Identity expected,std::uint16_t read_did,std::uint16_t write_did,
        Dialect service,int width,std::vector<Data> allowed,std::string source,bool default_session_verified=false,
        std::optional<PhysicalRoute> route={})
        :editor_(editor),expected_(std::move(expected)),read_did_(read_did),write_did_(write_did),
         service_(service),width_(width),values_(std::move(allowed)),source_(std::move(source)),
         default_session_verified_(default_session_verified),route_(std::move(route)){
        constexpr std::array editors{201,20220,330,3145,3146,3147,3148};
        if(std::find(editors.begin(),editors.end(),editor_)==editors.end()||
            !expected_.complete()||(expected_.family!="E39"&&expected_.family!="E39A")||
            (service_!=Dialect::gmlan3b&&service_!=Dialect::uds2e)||(service_==Dialect::gmlan3b&&write_did_>255)||
            width_<1||width_>64||values_.empty()||values_.size()>256||source_.empty()||
            std::any_of(values_.begin(),values_.end(),[&](const Data& v){return v.size()!=static_cast<std::size_t>(width_);}))
            throw std::invalid_argument("Incomplete OEM parameter contract");
        if(route_&&(route_->tx()!=0x7e0||route_->rx()!=0x7e8||route_->protocol()!=33))
            throw std::invalid_argument("Incorrect targeted ECM route");
    }
    int editor()const{return editor_;}
    std::uint16_t read_did()const{return read_did_;}
    std::uint16_t write_did()const{return write_did_;}
    Dialect dialect()const{return service_;}
    const std::optional<PhysicalRoute>& route()const{return route_;}
    bool default_session_verified()const{return default_session_verified_;}
    int width()const{return width_;}
    const Identity& expected()const{return expected_;}
    const std::string& source()const{return source_;}
    bool allows(Bytes v)const{
        return v.size()==static_cast<std::size_t>(width_)&&std::any_of(values_.begin(),values_.end(),
            [&](const Data& x){return std::equal(x.begin(),x.end(),v.begin());});
    }
    Data read_request()const{return {0x22,static_cast<std::uint8_t>(read_did_>>8),static_cast<std::uint8_t>(read_did_)};}
    Data write_request(Bytes target)const{
        if(!allows(target))throw std::invalid_argument("Value outside qualified contract");
        Data result;
        result.reserve(3 + target.size());
        if(service_==Dialect::gmlan3b){
            result.push_back(0x3b);
        }else{
            result.push_back(0x2e);
            result.push_back(static_cast<std::uint8_t>(write_did_>>8));
        }
        result.push_back(static_cast<std::uint8_t>(write_did_));
        for(auto byte:target) result.push_back(byte);
        return result;
    }
    Data ack()const{
        auto r=service_==Dialect::gmlan3b?Data{0x7b,static_cast<std::uint8_t>(write_did_)}:
            Data{0x6e,static_cast<std::uint8_t>(write_did_>>8),static_cast<std::uint8_t>(write_did_)};
        return r;
    }
};
// Exact positive ACK length and echoed identifier; never expect write data
// bytes to be echoed. Negative responses are correlated to the service.
inline bool matches_reply(Bytes q,Bytes r)noexcept{
    if(q.empty()||r.empty())return false;
    if(r[0]==0x7f)return r.size()==3&&r[1]==q[0]&&r[2]!=0;
    switch(q[0]){
        case 0x22:return q.size()==3&&r.size()>=4&&r.size()<=67&&r[0]==0x62&&r[1]==q[1]&&r[2]==q[2];
        case 0x3b:return q.size()>=3&&q.size()<=66&&r.size()==2&&r[0]==0x7b&&r[1]==q[1];
        case 0x2e:return q.size()>=4&&q.size()<=67&&r.size()==3&&r[0]==0x6e&&r[1]==q[1]&&r[2]==q[2];
        case 0xae:return q.size()>=2&&q.size()<=7&&r.size()==2&&r[0]==0xee&&r[1]==q[1];
        case 0x20:return q.size()==1&&r.size()==1&&r[0]==0x60;
        default:return false;
    }
}
struct WriteResult {
    std::string_view outcome{"REFUSED"};bool attempted{},acknowledged{},backup{};
    bool parameter_readback_verified()const{return outcome=="REQUESTED_VALUE_OBSERVED";}
    bool flexfuel_activation_verified()const{return false;}
};
class ParameterSession {
public:
    virtual ~ParameterSession()=default;
    virtual WriteResult exclusive(const std::function<WriteResult()>&)=0;
    virtual bool same_connection()const=0;
    virtual bool owner_stationary_consented()const=0;
    virtual std::optional<Identity> read_identity()=0;
    virtual Data exchange(Bytes,unsigned timeout_ms)=0;
    virtual bool persist_original(const Parameter&,Bytes)=0;
};
// No user-supplied profile loader. These catalogues are deliberately empty
// until exact OEM profiles are reviewed. Only internal fixture construction.
inline std::span<const Parameter> qualified_parameters(){return {};}
struct Secret {
    Data bytes;
    ~Secret(){if(!bytes.empty())OPENSSL_cleanse(bytes.data(),bytes.size());}
};
inline WriteResult execute(const Parameter& d,Bytes reviewed,Bytes requested,ParameterSession& session){
    if(reviewed.size()!=static_cast<std::size_t>(d.width())||!d.allows(requested)||!session.owner_stationary_consented())return {};
    Secret original{Data(reviewed.begin(),reviewed.end())},target{Data(requested.begin(),requested.end())};
    return session.exclusive([&]()->WriteResult{
        const auto current=[&]{return session.same_connection()&&session.owner_stationary_consented();};
        const auto identity_matches=[&]{try{return current()&&session.read_identity()==d.expected()&&current();}catch(...){return false;}};
        const auto read=[&]()->std::optional<Data>{
            if(!current())return {};
            try{
                const auto q=d.read_request();Secret r{session.exchange(q,2500)};
                if(!current()||r.bytes.size()!=static_cast<std::size_t>(d.width()+3)||
                    r.bytes[0]!=0x62||r.bytes[1]!=q[1]||r.bytes[2]!=q[2])return {};
                return Data(r.bytes.begin()+3,r.bytes.end());
            }catch(...){return {};}
        };
        if(!identity_matches())return {};
        auto observed=read();if(!observed)return {current()?"READ_FAILED":"REFUSED"};
        Secret actual{std::move(*observed)};
        if(actual.bytes!=original.bytes)return {"ORIGINAL_CHANGED"};
        if(actual.bytes==target.bytes)return {"NO_CHANGE"};
        bool saved=false;
        try{Secret backup{actual.bytes};saved=session.persist_original(d,backup.bytes);}catch(...){}
        if(!saved)return {"BACKUP_FAILED"};
        if(!identity_matches())return {"REFUSED",false,false,true};
        auto checked=read();if(!checked)return {current()?"READ_FAILED":"REFUSED",false,false,true};
        Secret check{std::move(*checked)};
        if(!current())return {"REFUSED",false,false,true};
        if(check.bytes!=actual.bytes)return {"ORIGINAL_CHANGED",false,false,true};
        if(!current())return {"REFUSED",false,false,true};
        bool ack=false;Secret request{d.write_request(target.bytes)};
        try{ack=session.exchange(request.bytes,2500)==d.ack();}catch(...){}
        if(!current())return {"READBACK_UNCONFIRMED",true,ack,true};
        std::optional<Data> final;
        try{auto i=session.read_identity();if(i&&d.expected().same_endpoint(*i)&&current())final=read();}catch(...){}
        Secret result{final?std::move(*final):Data{}};
        if(!ack)return {"WRITE_UNCONFIRMED",true,false,true};
        if(!final||!current())return {"READBACK_UNCONFIRMED",true,true,true};
        return {result.bytes==target.bytes?"REQUESTED_VALUE_OBSERVED":"READBACK_MISMATCH",true,true,true};
    });
}
inline WriteResult execute_qualified(int editor,const Identity& expected,Bytes reviewed,Bytes requested,ParameterSession& session){
    const Parameter* selected=nullptr;
    for(const auto& p:qualified_parameters()){
        if(p.editor()!=editor||p.expected()!=expected||!p.default_session_verified())continue;
        if(selected)return {};
        selected=&p;
    }
    return selected?execute(*selected,reviewed,requested,session):WriteResult{};
}
class Actuator {
    std::string name_;Identity expected_;std::uint8_t cpid_;Data data_;unsigned hold_;std::string source_;
    std::optional<PhysicalRoute> route_;
public:
    Actuator(std::string name,Identity expected,std::uint8_t cpid,Data data,unsigned hold,std::string source,
        std::optional<PhysicalRoute> route={})
        :name_(std::move(name)),expected_(std::move(expected)),cpid_(cpid),data_(std::move(data)),hold_(hold),source_(std::move(source)),route_(std::move(route)){
        if(!name_.starts_with("HVAC_")||!expected_.complete()||!cpid_||cpid_==255||
            data_.empty()||data_.size()>5||hold_<1||hold_>750||source_.empty())
            throw std::invalid_argument("Incomplete OEM actuator contract");
        if(route_&&!route_->has_effect())throw std::invalid_argument("Independent effect decoder required");
    }
    const std::string& name()const{return name_;}
    const std::optional<PhysicalRoute>& route()const{return route_;}
    const Identity& expected()const{return expected_;}
    std::uint8_t cpid()const{return cpid_;}
    unsigned hold_ms()const{return hold_;}
    Data request()const{Data r{0xae,cpid_};r.insert(r.end(),data_.begin(),data_.end());return r;}
};
struct ControlResult{std::string_view outcome{"REFUSED"};bool acknowledged{},effect{},restored{};};
class ActuatorSession{
public:
    virtual ~ActuatorSession()=default;
    virtual ControlResult exclusive(const std::function<ControlResult()>&)=0;
    virtual bool same_connection()const=0;
    virtual bool fresh_admission(const Actuator&)=0;
    virtual Data exchange(Bytes,unsigned timeout_ms)=0;
    virtual bool observe_effect(const Actuator&,unsigned budget_ms)=0;
};
inline std::span<const Actuator> qualified_actuators(){return {};}
inline ControlResult execute(const Actuator& action,ActuatorSession& session){
    return session.exclusive([&]()->ControlResult{
        if(!session.same_connection()||!session.fresh_admission(action)||!session.same_connection())return {};
        bool ack=false,rejected=false,effect=false,cancel=false,normal=false;
        try{
            const auto q=action.request();
            const auto response=session.exchange(q,2500);
            ack=response==Data{0xee,action.cpid()};
            rejected=response.size()==3&&response[0]==0x7f&&response[1]==0xae&&response[2]!=0&&response[2]!=0x78;
            if(ack&&session.same_connection())effect=session.observe_effect(action,action.hold_ms())&&session.same_connection();
        }catch(...){}
        if(session.same_connection()){
            try{const Data q{0xae,0};cancel=session.exchange(q,2500)==Data{0xee,0};}catch(...){}
            if(session.same_connection()){
                try{const Data q{0x20};normal=session.exchange(q,2500)==Data{0x60};}catch(...){}
            }
        }
        const bool restored=cancel&&normal&&session.same_connection();
        return {!restored?"CLEANUP_FAILED":!ack?(rejected?"ECU_REJECTED":"ACTUATION_UNCONFIRMED"):effect?"OBSERVED_ACTUATION":"ECU_ACK_ONLY",ack,effect,restored};
    });
}
inline ControlResult execute_qualified(std::string_view name,const Identity& expected,ActuatorSession& session){
    const Actuator* selected=nullptr;
    for(const auto& action:qualified_actuators()){
        if(action.name()!=name||action.expected()!=expected)continue;
        if(selected)return {};
        selected=&action;
    }
    return selected?execute(*selected,session):ControlResult{};
}
}
