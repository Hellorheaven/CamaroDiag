#include "doip_session.hpp"
#include <algorithm>
#include <thread>
#include <ctime>
#include <utility>
namespace cd::doip {
namespace {
using Clock=std::chrono::steady_clock;
using V=json::Value;
using Object=V::Object;
void require(bool ok,const char* why){if(!ok)throw Error(why);}
V str(std::string_view s){return V{std::string(s)};}
V num(std::uint64_t n){return V{json::Integer{std::to_string(n)}};}
void logical(Bytes& out,std::uint16_t n){out.push_back(static_cast<std::uint8_t>(n>>8));out.push_back(static_cast<std::uint8_t>(n));}
bool same(View a,View b){return std::equal(a.begin(),a.end(),b.begin(),b.end());}
std::unique_lock<std::mutex> claim(std::mutex& mutex){
    std::unique_lock guard(mutex,std::try_to_lock);
    require(guard.owns_lock(),"Concurrent diagnostic request");return guard;
}
}
NegativeResponse::NegativeResponse(std::uint8_t sid,std::uint8_t nrc):
    Error("UDS NRC "+hex_number(sid,2)+"/"+hex_number(nrc,2)),service(sid),code(nrc){}
void Route::validate()const{
    (void)endpoint(gateway.host);
    require(gateway.version>=2&&gateway.version<=4&&gateway.vin&&valid_vin(*gateway.vin)&&
        tester!=ecu&&tester!=gateway.logical_address,"Invalid routed diagnostic target");
    require(timeout_ms>=100&&timeout_ms<=30000&&p2_ms>=1&&p2_ms<=p2_star_ms&&p2_star_ms<=timeout_ms,
        "Expected 1 ms <= P2 <= P2* <= overall timeout");
    require(!current||current(),"CANCELLED");
}
void Session::check(Deadline end)const{
    require(stream_!=nullptr,"Session closed; reconnect explicitly");
    require(!route_.current||route_.current(),"CANCELLED");
    if(Clock::now()>=end)throw DeadlineError("DoIP deadline expired");
}
void Session::close_failure()noexcept{
    if(!stream_)return;
    auto stream=std::move(stream_);
    try{stream->finish();}catch(...){}
}
Session::~Session(){close_failure();}
void Session::finish(){
    const auto guard=claim(lock_);
    if(stream_){auto stream=std::move(stream_);stream->finish();}
}
void Session::send(unsigned kind,View body,Deadline end){
    check(end);const auto raw=encode(route_.gateway.version,kind,body);stream_->write(raw,end);
    if(route_.trace)route_.trace("TX",route_.tls?"TLS":"TCP",route_.gateway.host,raw);
    check(end);
}
Bytes Session::receive(Deadline end){
    auto exact=[&](std::span<std::uint8_t> target){
        while(!target.empty()){
            check(end);const auto n=stream_->read(target,end);
            require(n>0&&n<=target.size(),"Incomplete or oversized DoIP stream read");
            target=target.subspan(n);
        }
        check(end);
    };
    Bytes raw(8);exact(raw);
    const auto h=header(raw);
    raw.resize(8+h.length);exact(std::span<std::uint8_t>(raw).subspan(8));
    if(route_.trace)route_.trace("RX",route_.tls?"TLS":"TCP",route_.gateway.host,raw);
    check(end);
    require(h.version==route_.gateway.version,"DoIP protocol version changed");
    require_no_header_nack(decode(raw));return raw;
}
bool Session::alive(const Packet& p,Deadline end){
    if(p.header.kind!=7)return false;
    require(p.body.empty(),"Invalid AliveCheck request");
    Bytes response;logical(response,route_.tester);send(8,response,end);return true;
}
void Session::drain(Deadline end){
    // Handle already queued AliveChecks. A race with a late PDU after the
    // final nonblocking check cannot be eliminated by this protocol.
    for(;;){
        check(end);
        if(!stream_->pending(Clock::now()))return;
        try{
            const auto raw=receive(end);
            require(alive(decode(raw),end),"Unexpected diagnostic data before next request");
        }catch(const Refusal&){throw Error("Unsolicited header NACK before request");}
    }
}
Session::Session(Route route,std::unique_ptr<Stream> stream):route_(std::move(route)),stream_(std::move(stream)){
    try{
        route_.validate();require(stream_!=nullptr,"Connected DoIP stream required");
        const auto local_end=Clock::now()+std::chrono::milliseconds(route_.timeout_ms);
        const auto end=std::min(local_end,route_.activation_deadline.value_or(local_end));
        Bytes activation;logical(activation,route_.tester);
        activation.push_back(route_.activation_type);activation.insert(activation.end(),4,0);
        if(route_.oem)activation.insert(activation.end(),route_.oem->begin(),route_.oem->end());
        send(5,activation,end);
        Bytes expected;logical(expected,route_.tester);logical(expected,route_.gateway.logical_address);
        for(;;){
            const auto raw=receive(end);const auto p=decode(raw);
            if(alive(p,end))continue;
            require(p.header.kind==6&&(p.body.size()==9||p.body.size()==13)&&same(p.body.first(4),expected),
                "Routing activation identity mismatch");
            if(p.body[4]==0x10)break;
            if(p.body[4]!=0x11)throw Refusal("routing_denied",p.body[4]);
        }
    }catch(...){close_failure();throw;}
}
Bytes Session::exchange_owned(View request){
    require(!request.empty()&&request.size()<=4091&&(request[0]==0x22||request[0]==0x24||request[0]==0x19),
        "Request outside native read-only diagnostic scope");
    const auto end=Clock::now()+std::chrono::milliseconds(route_.timeout_ms);
    Bytes expected;logical(expected,route_.ecu);logical(expected,route_.tester);
    Bytes outgoing;logical(outgoing,route_.tester);logical(outgoing,route_.ecu);
    outgoing.insert(outgoing.end(),request.begin(),request.end());
    drain(end);send(0x8001,outgoing,end);
    auto response_end=std::min(end,Clock::now()+std::chrono::milliseconds(route_.p2_ms));
    for(;;){
        const auto raw=receive(response_end);const auto p=decode(raw);
        if(alive(p,response_end))continue;
        const auto kind=p.header.kind;const auto body=p.body;
        require((kind==0x8001||kind==0x8002||kind==0x8003)&&body.size()>=5&&same(body.first(4),expected),
            "Uncorrelated diagnostic PDU");
        if(kind==0x8002||kind==0x8003){
            const auto echo=body.subspan(5);
            require(echo.size()<=request.size()&&same(echo,request.first(echo.size())),"Uncorrelated diagnostic acknowledgement");
            if(kind==0x8003){require(body[4]!=0,"Invalid diagnostic NACK");throw Refusal("diagnostic_nack",body[4]);}
            require(body[4]==0,"Invalid positive diagnostic acknowledgement");continue;
        }
        const auto reply=body.subspan(4);
        if(reply[0]==0x7f){
            require(reply.size()==3&&reply[1]==request[0],"Uncorrelated UDS negative response");
            if(reply[2]==0x78){
                response_end=std::min(end,Clock::now()+std::chrono::milliseconds(route_.p2_star_ms));continue;
            }
            throw NegativeResponse(reply[1],reply[2]);
        }
        positive(request,reply);check(response_end);return {reply.begin(),reply.end()};
    }
}
Bytes Session::did_owned(std::uint16_t did,unsigned sid){
    require(sid==0x22||sid==0x24,"Read-only DID service required");
    Bytes request{static_cast<std::uint8_t>(sid)};logical(request,did);
    const auto reply=exchange_owned(request);require(reply.size()>=4,"Missing DID data");
    return {reply.begin()+3,reply.end()};
}
std::string Session::vin_owned(std::string_view expected,std::uint16_t did){
    require(valid_vin(expected)&&route_.gateway.vin&&*route_.gateway.vin==expected&&
        (did==0xf190||did==0xf802),"Expected VIN differs from observed gateway");
    const auto data=did_owned(did);const std::string found(data.begin(),data.end());
    require(found==expected,"ECU VIN mismatch");return found;
}
unsigned Session::obd_owned(std::string_view expected){
    (void)vin_owned(expected,0xf802);const auto protocol=did_owned(0xf810);
    require(protocol.size()==1,"Invalid F810 protocol identification");return protocol[0];
}
std::string Session::verify_vin(std::string_view expected){
    const auto guard=claim(lock_);
    try{return vin_owned(expected,0xf190);}catch(...){close_failure();throw;}
}
Bytes Session::read_verified_did(std::string_view expected,std::uint16_t did,bool scaling){
    const auto guard=claim(lock_);
    try{
        const auto vin=vin_owned(expected,0xf190);
        if(!scaling&&did==0xf190)return {vin.begin(),vin.end()};
        auto data=did_owned(did,scaling?0x24:0x22);(void)vin_owned(expected,0xf190);return data;
    }catch(...){close_failure();throw;}
}
V Session::identify_obd(std::string_view expected){
    const auto guard=claim(lock_);
    try{
        const auto protocol=obd_owned(expected);
        require(obd_owned(expected)==protocol,"OBD protocol identification changed");
        return V{Object{{"vin",str(expected)},{"protocol_value",num(protocol)},{"obd_on_uds",V{protocol==1}}}};
    }catch(...){close_failure();throw;}
}
V Session::read_obd_did(std::string_view expected,std::uint16_t did){
    require(did>=0xf400&&did<=0xf8ff,"Expected legislated OBDonUDS DID");
    const auto guard=claim(lock_);
    try{
        const auto protocol=obd_owned(expected);require(protocol==1,"Selected ECU did not identify as OBDonUDS");
        const auto data=did==0xf802?Bytes(expected.begin(),expected.end()):did==0xf810?Bytes{1}:did_owned(did);
        require(obd_owned(expected)==protocol,"OBDonUDS identification changed during DID read");
        return V{Object{{"vin",str(expected)},{"protocol_value",num(protocol)},{"obd_on_uds",V{true}},
            {"did",num(did)},{"data",str(hex(data))}}};
    }catch(...){close_failure();throw;}
}
V Session::read_dids(std::string_view expected,const Layout& layout,bool obd){
    validate_did_layout(layout);
    if(obd)for(const auto& [did,len]:layout){(void)len;require(did>=0xf400&&did<=0xf8ff,"Expected legislated OBDonUDS DID");}
    const auto guard=claim(lock_);
    try{
        auto verify=[&](){
            if(obd)require(obd_owned(expected)==1,"Selected ECU did not identify as OBDonUDS");
            else (void)vin_owned(expected,0xf190);
        };
        verify();Bytes request{0x22};
        for(const auto& [did,len]:layout){(void)len;logical(request,did);}
        const auto response=exchange_owned(request);auto rows=decode_did_layout(response,layout);
        require_sample_identity(rows,expected,obd);verify();
        return V{Object{{"vin",str(expected)},{"service_protocol",str(obd?"OBDonUDS":"UDS")},{"dids",std::move(rows)}}};
    }catch(...){close_failure();throw;}
}

void Session::identity_owned(std::string_view expected,bool obd){
    if(obd)require(obd_owned(expected)==1,"Selected ECU did not identify as OBDonUDS");
    else (void)vin_owned(expected,0xf190);
}
V Session::read_dtc(std::string_view expected,const DtcRead& selection){
    const auto request=selection.request();
    const auto guard=claim(lock_);
    try{
        identity_owned(expected,selection.obd);
        const auto reply=exchange_owned(request);
        auto result=selection.decode(reply).object();
        identity_owned(expected,selection.obd);
        result.emplace("vin",str(expected));
        result.emplace("service_protocol",str(selection.obd?"OBDonUDS":"UDS"));
        return V{std::move(result)};
    }catch(...){close_failure();throw;}
}
void Session::idle_owned(unsigned milliseconds){
    const auto end=Clock::now()+std::chrono::milliseconds(milliseconds);
    for(;;){
        require(stream_&&(!route_.current||route_.current()),"CANCELLED or closed session");
        if(Clock::now()>=end)return;
        if(!stream_->pending(Clock::now())){
            std::this_thread::sleep_until(std::min(end,Clock::now()+std::chrono::milliseconds(20)));
            continue;
        }
        const auto frame_end=Clock::now()+std::chrono::milliseconds(route_.timeout_ms);
        try{
            const auto raw=receive(frame_end);
            require(alive(decode(raw),frame_end),"Unexpected diagnostic data while idle");
        }catch(const Refusal&){throw Error("Unsolicited header NACK while idle");}
    }
}
V Session::monitor(std::string_view expected,std::optional<std::uint16_t> did,const Layout& layout,
    unsigned samples,unsigned interval_ms,bool obd,Sample on_sample){
    require(samples>=1&&samples<=3600&&interval_ms>=250&&interval_ms<=60000,"Invalid monitoring count or interval");
    require(did.has_value()==layout.empty(),"Select one DID or multi-DID layout");
    if(!did)validate_did_layout(layout,true);
    if(obd){
        if(did)require(*did>=0xf400&&*did<=0xf8ff,"Expected legislated OBDonUDS DID");
        else for(const auto& [key,len]:layout){(void)len;require(key>=0xf400&&key<=0xf8ff,"Expected legislated OBDonUDS DID");}
    }
    const auto guard=claim(lock_);
    try{
        identity_owned(expected,obd);
        const auto started=Clock::now();
        V::Array rows;
        Bytes request{0x22};
        if(!did)for(const auto& [key,len]:layout){(void)len;logical(request,key);}
        for(unsigned index=1;index<=samples;++index){
            Object row{{"index",num(index)}};
            if(did){
                const auto data=did_owned(*did);
                require(data.size()>=1&&data.size()<=4096,"Missing or oversized DID sample");
                const auto text=hex(data);
                require_sample_identity(V{V::Array{V{Object{{"did",str(hex_number(*did,4))},{"data",str(text)}}}}},expected,obd);
                row["data"]=str(text);
            }else{
                const auto reply=exchange_owned(request);
                auto values=decode_did_layout(reply,layout);
                require_sample_identity(values,expected,obd);row["dids"]=std::move(values);
            }
            const auto stamp=std::chrono::system_clock::to_time_t(std::chrono::system_clock::now());
            std::tm time{};char text[32]{};
            require(gmtime_r(&stamp,&time)&&std::strftime(text,sizeof(text),"%Y-%m-%dT%H:%M:%SZ",&time),"Cannot format sample timestamp");
            row["utc"]=str(text);
            row["elapsed_ms"]=num(static_cast<std::uint64_t>(std::chrono::duration_cast<std::chrono::milliseconds>(Clock::now()-started).count()));
            identity_owned(expected,obd);
            require(!route_.current||route_.current(),"CANCELLED");
            rows.push_back(V{std::move(row)});
            if(on_sample)on_sample(rows.back());
            if(index<samples)idle_owned(interval_ms);
        }
        Object result{{"vin",str(expected)},{"service_protocol",str(obd?"OBDonUDS":"UDS")},{"samples",V{std::move(rows)}}};
        if(did)result.emplace("did",num(*did));
        return V{std::move(result)};
    }catch(...){close_failure();throw;}
}
}
