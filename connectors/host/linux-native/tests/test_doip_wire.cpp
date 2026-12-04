#include "doip_session.hpp"
#include "doip_socket_detail.hpp"
#include <algorithm>
#include <arpa/inet.h>
#include <cassert>
#include <chrono>
#include <charconv>
#include <condition_variable>
#include <cstdlib>
#include <filesystem>
#include <fstream>
#include <fcntl.h>
#include <iterator>
#include <sstream>
#include <sys/wait.h>
#include <sys/stat.h>
#include <mutex>
#include <exception>
#include <poll.h>
#include <sys/socket.h>
#include <thread>
#include <unistd.h>
#include <utility>
using namespace cd::doip;
namespace {
constexpr std::string_view vin="1G1FA1RXXR0123456";
template<class F> void rejects(F operation){
    bool denied=false;try{operation();}catch(const std::exception&){denied=true;}assert(denied);
}
Bytes identity(unsigned version=2,bool sync=true){
    Bytes body(vin.begin(),vin.end());
    body.insert(body.end(),{0x12,0x34,1,2,3,4,5,6,7,8,9,10,11,12,0});
    if(sync)body.push_back(1);
    return encode(version,4,body);
}
void framing(){
    for(const auto version:{2u,3u,4u}){
        const Bytes bytes{0,1,2,255};
        const auto raw=encode(version,0x8001,bytes);
        const auto p=decode(raw);
        assert(p.header.version==version&&p.header.kind==0x8001&&p.header.length==4);
        assert(Bytes(p.body.begin(),p.body.end())==bytes);
        for(std::size_t n=0;n<raw.size();++n)rejects([&]{decode(View(raw).first(n));});
        auto bad=raw;bad[1]^=1;rejects([&]{decode(bad);});
        bad=raw;bad.push_back(0);rejects([&]{decode(bad);});
        bad=raw;bad[4]=1;rejects([&]{decode(bad);});
    }
    rejects([]{encode(1,1);});rejects([]{encode(2,65536);});
    rejects([]{encode(2,1,Bytes(max_payload+1));});
    const auto request=discovery_request();
    assert(request==Bytes({255,0,0,1,0,0,0,0}));
    rejects([&]{decode(request);});
    auto select=discovery_request(std::string(vin));
    assert(select[3]==3&&select[7]==17);
    assert(discovery_request({},Eid{1,2,3,4,5,6})[3]==2);
    rejects([]{discovery_request("invalid");});
    rejects([]{discovery_request(std::string(vin),Eid{});});
    for(unsigned code=0;code<5;++code){
        const auto raw=encode(2,0,Bytes{static_cast<std::uint8_t>(code)});
        bool classified=false;
        try{require_no_header_nack(decode(raw));}catch(const Refusal& e){classified=e.layer=="header_nack"&&e.code==code;}
        assert(classified);
    }
    bool identity_refused=false;
    try{(void)parse_identity("127.0.0.1",encode(2,0,Bytes{2}),std::string(vin));}
    catch(const Refusal& e){identity_refused=e.layer=="header_nack"&&e.code==2;}
    assert(identity_refused);
    const auto bad=encode(2,0,Bytes{5});
    bool malformed=false;try{require_no_header_nack(decode(bad));}catch(const Refusal&){assert(false);}
    catch(const Error&){malformed=true;}assert(malformed);
    // Python DoIP framing regression: a header NACK is an exact one-byte
    // code only. Empty, overlong or reserved-code PDUs are malformed, not
    // a correlated transport refusal with an invented failure code.
    for(const Bytes& body:{Bytes{},Bytes{5},Bytes{0,1}}){
        const auto raw=encode(2,0,body);
        bool invalid=false;
        try{require_no_header_nack(decode(raw));}catch(const Refusal&){assert(false);}
        catch(const Error&){invalid=true;}
        assert(invalid);
    }
    require_no_header_nack(decode(encode(2,0x8001,Bytes{0x12,0x34})));
}
void identification(){
    const auto first=parse_identity("127.0.0.1",identity(),std::string(vin));
    assert(first.vin==vin&&first.logical_address==0x1234&&first.eid=="010203040506"&&first.gid=="0708090A0B0C");
    assert(first.sync_status==1);
    assert(first.same_identity(parse_identity("127.0.0.1",identity(2,false))));
    assert(!first.same_identity(parse_identity("127.0.0.2",identity())));
    assert(!first.same_identity(parse_identity("127.0.0.1",identity(3))));
    rejects([]{parse_identity("127.0.0.1",identity(),"1G1FA1RXXR0123457");});
    auto raw=identity();raw[8]='I';rejects([&]{parse_identity("127.0.0.1",raw);});
    std::fill_n(raw.begin()+8,17,0);
    assert(!parse_identity("127.0.0.1",raw).vin);
    rejects([&]{parse_identity("127.0.0.1",raw,std::string(vin));});
    assert(gateway_json(first).at("version").unsigned_integer()==2);
    assert(endpoint("127.0.0.1")=="127.0.0.1"&&endpoint("::1")=="::1");
    assert(endpoint("fe80::1%1")=="fe80::1%1");
    for(auto invalid:{"localhost","0.0.0.0","255.255.255.255","224.0.0.1","::","ff02::1%1","fe80::1","fe80::1%0","127.1"})
        rejects([&]{endpoint(invalid);});
    const auto status=encode(2,0x4002,Bytes{0,2,1,0,0,0x10,0});
    assert(parse_status(status,2,false).at("max_data_size").unsigned_integer()==4096);
    assert(parse_status(encode(2,0x4002,Bytes{1,1,0}),2,false).at("max_data_size").null());
    assert(parse_status(encode(2,0x4004,Bytes{2}),2,true).at("power_mode").unsigned_integer()==2);
    rejects([&]{parse_status(status,3,false);});
    // A generic DoIP header refusal with an unexpected gateway version
    // cannot be attributed to this version-pinned entity-status request.
    // This is a framing/identity error, not a correlated header NACK.
    bool wrong_version=false;
    try{(void)parse_status(encode(3,0,Bytes{2}),2,false);}
    catch(const Refusal&){assert(false);}
    catch(const Error&){wrong_version=true;}
    assert(wrong_version);
    bool correlated=false;
    try{(void)parse_status(encode(2,0,Bytes{2}),2,false);}
    catch(const Refusal& e){correlated=e.layer=="header_nack"&&e.code==2;}
    assert(correlated);
    rejects([]{parse_status(encode(2,0x4002,Bytes{0,1,2}),2,false);});
    rejects([]{parse_status(encode(2,0x4004,Bytes{3}),2,true);});
}
void layouts(){
    const auto layout=parse_did_layout("F190:17,F40D:1");
    Bytes raw{0x62,0xf1,0x90};raw.insert(raw.end(),vin.begin(),vin.end());raw.insert(raw.end(),{0xf4,0x0d,42});
    const auto rows=decode_did_layout(raw,layout);
    assert(rows.array().size()==2&&rows.array()[1].at("data").string()=="2A");
    require_sample_identity(rows,vin,false);
    rejects([&]{require_sample_identity(rows,"1G1FA1RXXR0123457",false);});
    auto bad=raw;bad[1]=0xf4;rejects([&]{decode_did_layout(bad,layout);});
    bad=raw;bad.pop_back();rejects([&]{decode_did_layout(bad,layout);});
    for(auto s:{"F190:17","F190:17,F190:17","F190:0,F40D:1","F190:4097,F40D:1","F190: 17,F40D:1","F190:17,F40D:1,"})
        rejects([&]{parse_did_layout(s);});
    rejects([]{validate_did_layout(parse_did_layout("F190:4096,F40D:1"),true);});
    assert(parse_ecu_inventory("1234,abcd")==std::vector<std::uint16_t>({0x1234,0xabcd}));
    rejects([]{parse_ecu_inventory("1234,1234");});
    rejects([]{parse_ecu_inventory("1234-1236");});
    assert(parse_commands("22 F1 90;19 02 FF")==std::vector<Bytes>({Bytes{0x22,0xf1,0x90},Bytes{0x19,2,255}}));
    rejects([]{parse_commands("22;");});rejects([]{parse_commands("2");});
    rejects([]{parse_commands(std::string(8184,'0'));});
    assert(dtc_status_flags(0xff,9).array().size()==2);
    assert(dtc_filter(0xf0,0x0f).at("effective_mask").unsigned_integer()==0);
}
void records(){
    const auto catalog=parse_stored_did_lengths("F40D:1,F40C:2");
    const Bytes stored{0x59,5,1,0x12,0x34,0x56,9,1,0xf4,0x0d,42,
        2,0xab,0xcd,0xef,1,1,0xf4,0x0c,0x12,0x34};
    const auto rows=decode_all_stored_records(stored,catalog);
    assert(rows.array().size()==2&&rows.array()[0].at("dtc").string()=="123456");
    assert(rows.array()[1].at("dids").array()[0].at("data").string()=="1234");
    assert(decode_stored_records(255,stored,catalog).array().size()==2);
    assert(decode_stored_records(255,Bytes{0x59,5,255},catalog).array().empty());
    rejects([&]{decode_stored_records(1,stored,catalog);});
    auto bad=stored;bad[11]=1;rejects([&]{decode_all_stored_records(bad,catalog);});
    bad=stored;bad.pop_back();rejects([&]{decode_all_stored_records(bad,catalog);});
    rejects([&]{decode_all_stored_records(stored,Catalog{{0xf40c,2}});});
    const Bytes snapshot{0x59,4,0x12,0x34,0x56,9,1,1,0xf4,0x0d,42,2,1,0xf4,0x0c,0x12,0x34};
    assert(decode_snapshot_records(0x123456,255,snapshot,catalog).at("records").array().size()==2);
    rejects([&]{decode_snapshot_records(0x123456,1,snapshot,catalog);});
    rejects([&]{decode_snapshot_records(0x123457,255,snapshot,catalog);});
    const auto ext=parse_extended_record_lengths("01:2,90:1");
    const Bytes data{0x59,6,0x12,0x34,0x56,9,1,0xaa,0xbb,0x90,0xcc};
    assert(decode_extended_records(0x123456,255,data,ext).at("records").array().size()==2);
    rejects([&]{decode_extended_records(0x123456,254,data,ext);});
    rejects([&]{extended_records_request(0x123456,2,ext);});
    rejects([]{parse_extended_record_lengths("F0:1");});
    rejects([]{parse_extended_record_lengths("01:1,01:2");});
    assert(positive(Bytes{0x22,0xf1,0x90},Bytes{0x62,0xf1,0x90,0}).size()==4);
    rejects([]{positive(Bytes{0x22,0xf1,0x90},Bytes{0x62,0xf1,0x91,0});});
    rejects([]{positive(Bytes{0x31,1,0x12,0x34},Bytes{0x71,1,0x12,0x35});});
    rejects([]{positive(Bytes{0x19,0x56,0x33,1},Bytes{0x59,0x56,0x33,0,0,2});});
    rejects([]{positive(Bytes{0x19,0x17,0xff,1},Bytes{0x59,0x17,2,0});});
    rejects([]{positive(Bytes{0x19,3},Bytes{0x59,3,0});});
}
// Isolated loopback fixture: a bounded UDP peer, never a vehicle or external network.
class Server {
    int fd_;
    std::uint16_t port_{};
public:
    explicit Server(std::uint16_t requested_port=0):fd_(socket(AF_INET,SOCK_DGRAM|SOCK_CLOEXEC,0)){
        assert(fd_>=0);sockaddr_in local{};local.sin_family=AF_INET;
        local.sin_addr.s_addr=htonl(INADDR_LOOPBACK);local.sin_port=htons(requested_port);
        assert(bind(fd_,reinterpret_cast<const sockaddr*>(&local),sizeof(local))==0);
        socklen_t len=sizeof(local);assert(getsockname(fd_,reinterpret_cast<sockaddr*>(&local),&len)==0);
        port_=ntohs(local.sin_port);assert(port_);
    }
    ~Server(){close(fd_);}
    std::uint16_t port()const{return port_;}
    bool pending(int timeout_ms=50)const{
        pollfd p{fd_,POLLIN,0};const auto ready=poll(&p,1,timeout_ms);assert(ready>=0);
        return ready>0&&(p.revents&POLLIN);
    }
    void receive_many(View expected,const std::vector<Bytes>& replies){
        pollfd p{fd_,POLLIN,0};assert(poll(&p,1,1500)==1&&(p.revents&POLLIN));
        sockaddr_in peer{};socklen_t n=sizeof(peer);std::array<std::uint8_t,65536> buffer{};
        const auto got=recvfrom(fd_,buffer.data(),buffer.size(),0,reinterpret_cast<sockaddr*>(&peer),&n);
        assert(got>=0&&static_cast<std::size_t>(got)==expected.size());
        assert(std::equal(expected.begin(),expected.end(),buffer.begin()));
        for(const auto& reply:replies)assert(sendto(fd_,reply.data(),reply.size(),0,reinterpret_cast<const sockaddr*>(&peer),n)==static_cast<ssize_t>(reply.size()));
    }
    void receive(View expected,std::optional<View> reply){
        std::vector<Bytes> replies;if(reply)replies.emplace_back(reply->begin(),reply->end());receive_many(expected,replies);
    }
    void respond(View expected,View reply){receive(expected,reply);}
};
void loopback(){
    Server server;
    const auto query=discovery_request(std::string(vin));
    const auto response=identity();
    std::jthread peer([&]{
        server.respond(query,response);server.respond(query,response);
        server.respond(encode(2,0x4001),encode(2,0x4002,Bytes{0,2,1}));
    });
    Discovery d;d.host="127.0.0.1";d.vin=std::string(vin);d.port=server.port();d.timeout_ms=1000;
    std::vector<std::string> events;
    d.trace=[&](auto direction,auto transport,auto host,View raw){
        assert(transport=="UDP"&&host=="127.0.0.1"&&!raw.empty());events.emplace_back(direction);
    };
    const auto found=discover(d);
    assert(found.size()==1&&found.front().logical_address==0x1234);
    const auto result=status(found.front(),false,d);
    assert(result.at("current_sockets").unsigned_integer()==1);
    assert(events==std::vector<std::string>({"TX","RX","TX","RX","TX","RX"}));
    peer.join();
    // A changed identity must stop before the status datagram is emitted.
    {
        Server changing;
        auto changed=d;changed.port=changing.port();
        auto revised=response;revised[27]^=1; // first EID byte
        std::jthread remote([&]{changing.respond(query,response);changing.respond(query,revised);});
        const auto initial=discover(changed);
        rejects([&]{status(initial.front(),false,changed);});
        remote.join();
    }
    // A trace failure must be propagated, not silently lose a received PDU.
    {
        Server traced;auto failing=d;failing.port=traced.port();
        failing.trace=[](auto direction,auto,auto,View){if(direction=="RX")throw Error("Trace failed");};
        std::jthread remote([&]{traced.respond(query,response);});
        rejects([&]{discover(failing);});remote.join();
    }
    // Reject cancellation before network activity.
    d.current=[]{return false;};rejects([&]{discover(d);});
    d.current={};d.timeout_ms=99;rejects([&]{discover(d);});
    d.timeout_ms=100;
    rejects([&]{discover(d);}); // Socket exists but no response.
}

void discovery_scope(){
    // Exercise the same peer admission function called by recvfrom() in
    // the real native discovery collector; no IPv6 interface is changed.
    using cd::doip::detail::address;
    using cd::doip::detail::discovery_peer;
    assert(discovery_peer(address("fe80::2%3",13400,true),13400,true,3));
    assert(!discovery_peer(address("fe80::2%4",13400,true),13400,true,3));
    assert(!discovery_peer(address("2001:db8::2%3",13400,true),13400,true,3));
    assert(!discovery_peer(address("fe80::2%3",9999,true),13400,true,3));
    assert(!discovery_peer(address("127.0.0.1",13400,true),13400,true,3));
    assert(discovery_peer(address("127.0.0.1",13400,true),13400,false,0));
    assert(!discovery_peer(address("127.0.0.1",9999,true),13400,false,0));
    const auto good=identity();
    auto foreign=good;foreign[27]^=1;
    const Eid eid{1,2,3,4,5,6};
    const auto query=discovery_request({},eid);
    assert(query==encode(255,2,eid));
    for(bool unicast:{false,true}){
        Server server;
        Discovery d;d.host="127.0.0.1";d.listen_host="127.0.0.1";d.port=server.port();d.timeout_ms=200;d.eid=eid;
        d.mode=unicast?Discovery::Mode::unicast:Discovery::Mode::broadcast;
        std::jthread peer([&]{
            if(unicast)server.respond(query,good);
            else server.receive_many(query,{foreign,good,good});
        });
        const auto found=discover(d);
        assert(found.size()==1&&found.front().eid=="010203040506");
        peer.join();
    }
    {
        Server server;
        Discovery d;d.host="127.0.0.1";d.port=server.port();d.timeout_ms=200;d.eid=eid;
        std::jthread peer([&]{server.respond(query,foreign);});
        rejects([&]{discover(d);});peer.join();
    }
    {
        // Real passive IPv4 socket; no outgoing frame or trace event.
        std::uint16_t port{};{Server available;port=available.port();}
        Discovery d;d.mode=Discovery::Mode::listen_ipv4;d.listen_host="127.0.0.1";d.port=port;d.timeout_ms=100;
        unsigned sent=0;d.trace=[&](auto direction,auto,auto,View){if(direction=="TX")++sent;};
        assert(discover(d).empty()&&sent==0);
    }
    for(bool valid:{false,true}){
        Server server;Discovery d;d.host="127.0.0.1";d.port=server.port();d.vin=std::string(vin);d.timeout_ms=200;
        const auto select=discovery_request(std::string(vin));
        std::jthread peer([&]{
            server.respond(select,good);server.respond(select,good);
            server.respond(encode(2,0x4001),encode(2,0x4002,Bytes{static_cast<std::uint8_t>(valid?1:2),4,1}));
        });
        const auto gateway=discover(d).front();
        if(valid)assert(status(gateway,false,d).at("current_sockets").unsigned_integer()==1);
        else rejects([&]{status(gateway,false,d);});
        peer.join();
        assert(!server.pending());
    }
    for(unsigned outcome:{0u,1u,2u}){
        Server server;Discovery selected;selected.mode=Discovery::Mode::unique_vin;
        selected.vin=std::string(vin);selected.port=server.port();selected.timeout_ms=200;
        selected.listen_host="127.0.0.1";
        const auto request=discovery_request(std::string(vin));
        std::jthread peer([&]{
            if(outcome==1)server.receive_many(request,{good,good,foreign});
            else{
                server.receive_many(request,{good,good});
                server.respond(request,outcome==2?foreign:good);
            }
        });
        if(outcome==0){
            const auto found=cd::doip::detail::discover_unique_vin(selected,"127.0.0.1");
            assert(found.size()==1&&found.front().vin==vin);
        }else rejects([&]{cd::doip::detail::discover_unique_vin(selected,"127.0.0.1");});
        peer.join();assert(!server.pending());
    }
    Discovery d;d.mode=Discovery::Mode::listen_ipv6;d.timeout_ms=100;
    rejects([&]{discover(d);}); // Missing interface rejected before socket I/O.
}

struct StreamFixture {
    Bytes queue;
    std::vector<Bytes> sent;
    bool closed{},bad_ack{},bad_route{},wrong_vin{},pending_nrc{},negative{},stale{},changed_protocol{};
    unsigned vin_reads{},protocol_reads{},dtc_reads{};
    std::uint8_t protocol_value{1};
    Bytes dtc_reply{0x59,2,0xff,0x12,0x34,0x56,9};
    std::uint16_t ecu{0x1235};
    unsigned memory_reads{},identity_reads{};
    std::vector<unsigned> memory_addresses;
    bool corrupt_second{},short_memory{},changed_identity_after_first{};
    bool close_error{},wrong_ack_echo{},wrong_ack_address{},negative_ack{},wrong_version{};
    unsigned close_calls{};
    std::optional<std::uint8_t> nrc;
    std::function<void()> before_diagnostic;
    std::optional<Bytes> vin_override;
    std::optional<Bytes> scaling_override,multi_override;
    std::vector<Bytes> multi_responses;
    unsigned multi_reads{};
    std::vector<Deadline> read_deadlines;
    std::optional<Deadline> diagnostic_sent_deadline;
    bool fail_read{};
    bool late_read{};
    unsigned pending_replies{1},idle_polls{};
    std::uint8_t activation_type{};
    std::optional<std::array<std::uint8_t,4>> activation_oem;

};
class FakeStream final:public Stream {
    StreamFixture& fixture_;
    void append(Bytes raw){fixture_.queue.insert(fixture_.queue.end(),raw.begin(),raw.end());}
    void diag(View payload){
        Bytes body{static_cast<std::uint8_t>(fixture_.ecu>>8),static_cast<std::uint8_t>(fixture_.ecu),0x0e,0x00};
        body.insert(body.end(),payload.begin(),payload.end());
        append(encode(fixture_.wrong_version?3:2,0x8001,body));
    }
public:
    explicit FakeStream(StreamFixture& f):fixture_(f){}
    void write(View raw,Deadline deadline)override{
        assert(!fixture_.closed);fixture_.sent.emplace_back(raw.begin(),raw.end());
        const auto packet=decode(raw);
        if(packet.header.kind==5){
            assert(packet.body.size()==(fixture_.activation_oem?11u:7u)&&packet.body[0]==0x0e&&packet.body[1]==0);
            assert(packet.body[2]==fixture_.activation_type&&std::all_of(packet.body.begin()+3,packet.body.begin()+7,[](auto b){return b==0;}));
            if(fixture_.activation_oem)assert(std::equal(fixture_.activation_oem->begin(),fixture_.activation_oem->end(),packet.body.begin()+7));
            append(encode(2,7));
            append(encode(2,6,Bytes{0x0e,0,0x12,0x34,static_cast<std::uint8_t>(fixture_.bad_route?0x02:0x10),0,0,0,0}));
            return;
        }
        if(packet.header.kind==8){assert(packet.body.size()==2&&packet.body[0]==0x0e&&packet.body[1]==0);return;}
        assert(packet.header.kind==0x8001&&packet.body.size()>=6);
        fixture_.diagnostic_sent_deadline=deadline;
        const auto request=packet.body.subspan(4);
        assert(request[0]==0x22||request[0]==0x24||request[0]==0x19||request[0]==0x23);
        Bytes ack{static_cast<std::uint8_t>(fixture_.ecu>>8),static_cast<std::uint8_t>(fixture_.ecu),0x0e,0,static_cast<std::uint8_t>(fixture_.bad_ack?1:0)};
        ack.insert(ack.end(),request.begin(),request.end());
        if(fixture_.wrong_ack_echo)ack.back()^=1;
        if(fixture_.wrong_ack_address)ack[0]^=1;
        if(fixture_.negative_ack)ack[4]=3;
        append(encode(2,fixture_.negative_ack?0x8003:0x8002,ack));
        if(fixture_.before_diagnostic)fixture_.before_diagnostic();
        if(fixture_.nrc){diag(Bytes{0x7f,request[0],*fixture_.nrc});return;}
        if(fixture_.negative){diag(Bytes{0x7f,request[0],0x31});return;}
        if(fixture_.pending_nrc)for(unsigned i=0;i<fixture_.pending_replies;++i)diag(Bytes{0x7f,request[0],0x78});
        if(request[0]==0x19){++fixture_.dtc_reads;diag(fixture_.dtc_reply);return;}
        if(request[0]==0x23){
            assert(request.size()==7||request.size()==8);
            assert(request[1]==(request.size()==8?0x24:0x14));
            ++fixture_.memory_reads;
            unsigned address=0;for(unsigned i=2;i<6;++i)address=(address<<8)|request[i];
            unsigned count=0;for(std::size_t i=6;i<request.size();++i)count=(count<<8)|request[i];
            fixture_.memory_addresses.push_back(address);
            assert(count>=1&&count<=256);
            Bytes response{0x63};
            for(unsigned i=0;i<count;++i)response.push_back(static_cast<std::uint8_t>(address+i));
            if(fixture_.short_memory)response.pop_back();
            if(fixture_.corrupt_second&&fixture_.memory_reads==3)response.back()^=1;
            diag(response);return;
        }
        if(request[0]==0x24&&fixture_.scaling_override){diag(*fixture_.scaling_override);return;}
        if(request.size()>3){
            if(fixture_.multi_override){diag(*fixture_.multi_override);return;}
            if(!fixture_.multi_responses.empty()){
                assert(fixture_.multi_reads<fixture_.multi_responses.size());
                diag(fixture_.multi_responses[fixture_.multi_reads++]);return;
            }
        }
        const auto did=static_cast<unsigned>(request[1])*256+request[2];
        Bytes response{static_cast<std::uint8_t>(request[0]+0x40),request[1],request[2]};
        if(did==0xf190||did==0xf802){
            ++fixture_.vin_reads;
            if(fixture_.vin_override)response.insert(response.end(),fixture_.vin_override->begin(),fixture_.vin_override->end());
            else response.insert(response.end(),vin.begin(),vin.end());
            if(fixture_.wrong_vin&&fixture_.vin_reads>=2)response.back()='7';
        }else if(did==0xf810){
            ++fixture_.protocol_reads;
            response.push_back(fixture_.changed_protocol&&fixture_.protocol_reads>1?2:fixture_.protocol_value);
        }else if(did==0xf187){
            ++fixture_.identity_reads;
            response.push_back(fixture_.changed_identity_after_first&&fixture_.identity_reads>1?43:42);
        }else response.push_back(42);
        if(request.size()==5){response.push_back(request[3]);response.push_back(request[4]);response.push_back(17);}
        diag(response);
    }
    std::size_t read(std::span<std::uint8_t> target,Deadline deadline)override{
        fixture_.read_deadlines.push_back(deadline);
        if(fixture_.fail_read)throw DeadlineError("fixture deadline");
        if(fixture_.late_read){fixture_.late_read=false;std::this_thread::sleep_until(deadline+std::chrono::milliseconds(2));}
        const auto count=std::min({target.size(),fixture_.queue.size(),std::size_t{3}});
        std::copy_n(fixture_.queue.begin(),count,target.begin());
        fixture_.queue.erase(fixture_.queue.begin(),fixture_.queue.begin()+static_cast<std::ptrdiff_t>(count));return count;
    }
    bool pending(Deadline)override{if(fixture_.queue.empty())++fixture_.idle_polls;return !fixture_.queue.empty()||fixture_.stale;}
    void finish()override{
        ++fixture_.close_calls;fixture_.closed=true;
        if(fixture_.close_error)throw Error("fixture close failed");
    }
};
Route route(){
    Route result;result.gateway=parse_identity("127.0.0.1",identity(),std::string(vin));
    result.tester=0x0e00;result.ecu=0x1235;result.tls=false;return result;
}
void dtc_codecs(){
    // Port the Python DoIP DTC-mask and observed-flag tests without
    // implying that an ECU implements a filter absent from its report.
    DtcRead observed;observed.sub=2;observed.mask=0x05;
    assert(observed.request()==Bytes({0x19,2,0x05}));
    const auto flags=observed.decode(Bytes{0x59,2,0x0f,0x12,0x34,0x56,0x0d});
    assert(flags.at("effective_mask").unsigned_integer()==5&&
           flags.at("filter_available").boolean());
    const auto& flagged=flags.at("records").array();
    assert(flagged.size()==1&&flagged[0].at("dtc").string()=="123456"&&
           flagged[0].at("status").unsigned_integer()==13);
    const auto& status=flagged[0].at("status_flags").array();
    assert(status.size()==3&&status[0].string()=="test_failed"&&
           status[1].string()=="pending_dtc"&&
           status[2].string()=="confirmed_dtc");
    DtcRead not_supported;not_supported.sub=2;not_supported.mask=0x80;
    const auto unavailable=not_supported.decode(Bytes{0x59,2,1});
    assert(!unavailable.at("filter_available").boolean()&&
           unavailable.at("effective_mask").unsigned_integer()==0&&
           unavailable.at("records").array().empty());
    DtcRead zero_count;zero_count.sub=1;zero_count.mask=0x80;
    const auto no_count=zero_count.decode(Bytes{0x59,1,1,4,0,0});
    assert(!no_count.at("filter_available").boolean()&&
           no_count.at("count").unsigned_integer()==0);
    rejects([&]{(void)not_supported.decode(Bytes{0x59,2,1,0x12,0x34,0x56,0x81});});
    DtcRead d;d.sub=2;d.mask=9;
    assert(d.request()==Bytes({0x19,2,9}));
    const auto report=d.decode(Bytes{0x59,2,0xff,0x12,0x34,0x56,9});
    assert(report.at("effective_mask").unsigned_integer()==9);
    assert(report.at("records").array().front().at("status_flags").array().size()==2);
    rejects([&]{d.decode(Bytes{0x59,2,1,0x12,0x34,0x56,9});});
    rejects([&]{d.decode(Bytes{0x59,2,255,0x12,0x34,0x56,9,0x12,0x34,0x56,9});});
    rejects([&]{d.decode(Bytes{0x59,2,255,0x12});});
    DtcRead count;count.sub=1;assert(count.decode(Bytes{0x59,1,255,1,0,2}).at("count").unsigned_integer()==2);
    DtcRead severity;severity.sub=8;severity.mask=1;severity.severity=0x40;
    assert(severity.request()==Bytes({0x19,8,0x40,1}));
    assert(severity.decode(Bytes{0x59,8,0xff,0x40,3,0x12,0x34,0x56,1}).at("records").array().size()==1);
    rejects([&]{severity.decode(Bytes{0x59,8,0xff,0x20,3,0x12,0x34,0x56,1});});
    DtcRead historical;historical.sub=11;assert(historical.decode(Bytes{0x59,11,255}).at("record").null());
    assert(historical.decode(Bytes{0x59,11,255,1,2,3,1}).at("record").at("dtc").string()=="010203");
    DtcRead fdc;fdc.sub=20;
    assert(fdc.decode(Bytes{0x59,20,1,2,3,0xff}).at("fault_counters").array()[0].at("counter").signed_integer()==-1);
    DtcRead index;index.sub=3;
    assert(index.decode(Bytes{0x59,3,1,2,3,1,1,2,3,2}).at("records").array().size()==2);
    rejects([&]{index.decode(Bytes{0x59,3,1,2,3,1,1,2,3,1});});
    DtcRead stored;stored.sub=5;stored.record=1;
    assert(!stored.decode(Bytes{0x59,5,1}).at("present").boolean());
    stored.catalog=parse_stored_did_lengths("F40D:1");
    assert(stored.decode(Bytes{0x59,5,1,1,2,3,1,1,0xf4,0x0d,42}).at("records").array().size()==1);
    DtcRead memory;memory.sub=24;memory.memory=1;memory.dtc=0x123456;memory.record=2;
    memory.catalog=parse_stored_did_lengths("F40D:1");
    assert(memory.request()==Bytes({0x19,24,0x12,0x34,0x56,2,1}));
    const Bytes reply{0x59,24,1,0x12,0x34,0x56,9,2,1,0xf4,0x0d,42};
    assert(memory.decode(reply).at("records").array().front().at("dids").array()[0].at("data").string()=="2A");
    auto wrong=reply;wrong[2]=2;rejects([&]{memory.decode(wrong);});
    DtcRead ext;ext.sub=22;ext.record=1;ext.size=2;
    assert(ext.decode(Bytes{0x59,22,1,1,2,3,1,0xaa,0xbb}).at("records").array()[0].at("data").string()=="AABB");
    rejects([&]{ext.decode(Bytes{0x59,22,1,1,2,3,1,0xaa});});
    DtcRead wwh;wwh.sub=0x56;wwh.obd=true;wwh.group=1;
    assert(wwh.request()==Bytes({0x19,0x56,0x33,1}));
    assert(wwh.decode(Bytes{0x59,0x56,0x33,255,1,1,1,2,3,1}).at("readiness_group").unsigned_integer()==1);
    rejects([&]{wwh.decode(Bytes{0x59,0x56,0x33,255,1,2});});
    rejects([]{DtcRead bad;bad.sub=0x42;(void)bad.request();});
    rejects([]{DtcRead bad;bad.sub=0x27;(void)bad.request();});
    rejects([]{DtcRead bad;bad.sub=23;bad.memory=1;(void)bad.request();});
    rejects([]{DtcRead bad;bad.sub=6;bad.record=0;bad.dtc=1;(void)bad.request();});
    // Preserve all original Python inventory cases, including inactive
    // supported/permanent codes and repeated snapshot DTCs with distinct records.
    for(unsigned sub:{10u,21u}){
        DtcRead inventory;inventory.sub=sub;
        const auto sid=static_cast<std::uint8_t>(sub);
        assert(inventory.request()==Bytes({0x19,sid}));
        const auto empty=inventory.decode(Bytes{0x59,sid,8});
        assert(empty.at("records").array().empty());
        const auto rows=inventory.decode(Bytes{0x59,sid,8,1,2,3,0,1,2,4,8});
        assert(rows.at("kind").string()==(sub==10?"supported-dtcs":"permanent-dtcs"));
        assert(rows.at("records").array().size()==2&&rows.at("records").array()[0].at("status").unsigned_integer()==0);
        for(const auto& bad:std::vector<Bytes>{{0x59,sid},{0x59,sid,8,1},{0x59,sid,8,1,2,3,1},
                {0x59,sid,8,1,2,3,0,1,2,3,8}})
            rejects([&]{inventory.decode(bad);});
    }
    rejects([&]{index.decode(Bytes{0x59,3,1});});
    assert(index.decode(Bytes{0x59,3,1,2,3,1,1,2,3,2}).at("records").array()[1].at("record").unsigned_integer()==2);
    DtcRead severity_count;severity_count.sub=7;severity_count.severity=0x80;severity_count.mask=8;
    assert(severity_count.request()==Bytes({0x19,7,0x80,8}));
    const auto counted=severity_count.decode(Bytes{0x59,7,8,1,0,2});
    assert(counted.at("count").unsigned_integer()==2&&counted.at("format_identifier").unsigned_integer()==1);
    rejects([&]{severity_count.decode(Bytes{0x59,7,8,1});});
    severity.severity=0x80;severity.mask=8;
    const auto severity_rows=severity.decode(Bytes{0x59,8,8,0x80,0x12,0x12,0x34,0x56,8});
    assert(severity_rows.at("records").array()[0].at("functional_unit").unsigned_integer()==0x12);
    rejects([&]{severity.decode(Bytes{0x59,8,8,0x80,0x12,0x12,0x34,0x56,1});});
    DtcRead detail;detail.sub=9;detail.dtc=0x123456;
    assert(detail.request()==Bytes({0x19,9,0x12,0x34,0x56}));
    assert(detail.decode(Bytes{0x59,9,8}).at("records").array().empty());
    assert(detail.decode(Bytes{0x59,9,8,0x40,0x12,0x12,0x34,0x56,0}).at("records").array()[0].at("functional_unit").unsigned_integer()==0x12);
    rejects([&]{detail.decode(Bytes{0x59,9,8,0x80,0x12,0x12,0x34,0x57,8});});
    for(unsigned sub:{15u,17u,18u,19u}){
        DtcRead legacy;legacy.sub=sub;legacy.mask=8;
        const auto sid=static_cast<std::uint8_t>(sub);
        const bool counter=sub==17||sub==18;
        assert(legacy.request()==Bytes({0x19,sid,8}));
        const auto row=legacy.decode(counter?Bytes{0x59,sid,8,1,0,2}:Bytes{0x59,sid,8,1,2,3,8});
        assert(row.at("legacy").boolean()&&row.at("scope").string()==(sub<=17?"mirror":"emissions"));
        if(counter){
            assert(row.at("count").unsigned_integer()==2);
            rejects([&]{legacy.decode(Bytes{0x59,sid,8,1,0});});
            rejects([&]{legacy.decode(Bytes{0x59,sid,8,1,0,2,0});});
        }else{
            assert(row.at("records").array()[0].at("dtc").string()=="010203");
            rejects([&]{legacy.decode(Bytes{0x59,sid,8,1,2,3,1});});
            rejects([&]{legacy.decode(Bytes{0x59,sid,8,1,2,3,8,1,2,3,8});});
        }
    }
    DtcRead mirror;mirror.sub=16;mirror.dtc=0x010203;mirror.record=1;
    assert(mirror.request()==Bytes({0x19,16,1,2,3,1}));
    assert(mirror.decode(Bytes{0x59,16,1,2,3,8,1,0xaa,0xbb}).at("raw_records").string()=="01AABB");
    rejects([&]{mirror.decode(Bytes{0x59,16,1,2,4,8,1});});
    rejects([&]{mirror.decode(Bytes{0x59,16,1,2,3,8,2});});
    mirror.record=0xf0;rejects([&]{mirror.request();});
    assert(fdc.request()==Bytes({0x19,20}));
    assert(fdc.decode(Bytes{0x59,20}).at("fault_counters").array().empty());
    const auto counters=fdc.decode(Bytes{0x59,20,1,2,3,0x7f,1,2,4,0x80,1,2,5,0xff});
    assert(counters.at("fault_counters").array()[0].at("counter").signed_integer()==127);
    assert(counters.at("fault_counters").array()[1].at("counter").signed_integer()==-128);
    assert(counters.at("fault_counters").array()[2].at("counter").signed_integer()==-1);
    for(const auto& bad:std::vector<Bytes>{{0x59,20,1},{0x59,20,1,2,3,1,1,2,3,2},{0x59,3}})
        rejects([&]{fdc.decode(bad);});
    for(unsigned sub=11;sub<=14;++sub){
        historical.sub=sub;const auto sid=static_cast<std::uint8_t>(sub);
        assert(historical.request()==Bytes({0x19,sid}));
        assert(historical.decode(Bytes{0x59,sid,8}).at("record").null());
        const auto row=historical.decode(Bytes{0x59,sid,8,1,2,3,0}).at("record");
        assert(row.at("dtc").string()=="010203"&&row.at("status").unsigned_integer()==0);
        for(const auto& bad:std::vector<Bytes>{{0x59,sid,8,1},{0x59,sid,8,1,2,3,1},
                {0x59,sid,8,1,2,3,0,4,5,6,0}})
            rejects([&]{historical.decode(bad);});
    }
    assert(dtc_action("obd-wwh-permanent")->obd);
    assert(!dtc_action("clear"));
}
void inventory(){
    const auto request=discovery_request(std::string(vin));
    const auto response=identity();
    const std::array<std::uint16_t,2> targets{0x1235,0x1236};
    auto base=route();
    {
        Server server;Discovery discovery;discovery.host=base.gateway.host;discovery.vin=std::string(vin);
        discovery.port=server.port();discovery.timeout_ms=1000;
        std::jthread peer([&]{for(unsigned i=0;i<5;++i)server.respond(request,response);});
        StreamFixture denied,good;denied.ecu=targets[0];denied.bad_route=true;good.ecu=targets[1];
        unsigned count=0,progress=0;
        const StreamFactory factory=[&](const Route& target,std::uint16_t port)->std::unique_ptr<Stream>{
            assert(port==13400&&target.ecu==targets[count]&&target.activation_deadline);
            return std::make_unique<FakeStream>(count++==0?denied:good);
        };
        std::vector<std::uint16_t> traced;
        auto result=inventory_ecus(base,targets,discovery,factory,false,
            [&](auto target,auto,auto,auto,View){traced.push_back(target);},
            [&](const auto& rows,std::size_t total){
                assert(total==2&&rows.size()==++progress);
                assert(denied.closed);
                if(progress==2)assert(good.closed);
            });
        assert(result.at("complete").boolean()&&result.at("verified_count").unsigned_integer()==1);
        assert(result.at("targets").array()[0].at("reason").string()=="routing_denied");
        assert(result.at("targets").array()[1].at("ecu").string()=="1236");
        assert(count==2&&progress==2&&!traced.empty());
        peer.join();
    }
    {
        // TLS failure must be fatal, not an ordinary unverified row followed
        // by another target or an insecure TCP attempt.
        Server server;Discovery d;d.host=base.gateway.host;d.vin=std::string(vin);d.port=server.port();d.timeout_ms=1000;
        std::jthread peer([&]{server.respond(request,response);});
        auto secure=base;secure.tls=true;
        unsigned calls=0;
        const StreamFactory bad=[&](const Route& r,std::uint16_t port)->std::unique_ptr<Stream>{
            assert(r.tls&&port==3496);++calls;throw TlsError("fixture certificate rejected");
        };
        bool tls_failure=false;
        try{inventory_ecus(secure,targets,d,bad,false);}catch(const TlsError&){tls_failure=true;}
        assert(tls_failure&&calls==1);
        peer.join();
    }
    {
        Server server;Discovery d;d.host=base.gateway.host;d.vin=std::string(vin);d.port=server.port();d.timeout_ms=1000;
        auto changed=response;changed[27]^=1;
        std::jthread peer([&]{server.respond(request,response);server.respond(request,changed);});
        StreamFixture f;
        const StreamFactory factory=[&](const Route&,std::uint16_t){return std::make_unique<FakeStream>(f);};
        unsigned progress=0;
        rejects([&]{inventory_ecus(base,targets,d,factory,false,{},[&](const auto&,auto){++progress;});});
        assert(f.closed&&progress==0);peer.join();
    }
    {
        Discovery d;d.host=base.gateway.host;d.vin=std::string(vin);
        unsigned calls=0;
        const StreamFactory factory=[&](const Route&,std::uint16_t)->std::unique_ptr<Stream>{++calls;throw Error("unexpected");};
        const std::array<std::uint16_t,2> duplicate{0x1235,0x1235};
        rejects([&]{inventory_ecus(base,duplicate,d,factory,false);});
        const std::array<std::uint16_t,1> tester{base.tester};
        rejects([&]{inventory_ecus(base,tester,d,factory,false);});
        assert(calls==0);
    }
}
void capture_region(){
    cd::doip_archive::Scope scope{std::string(vin),0x1234,0x0e00,0x1235,0xf187,"2A",0x100,257,256,"CALIBRATION"};
    {
        StreamFixture f;Session session(route(),std::make_unique<FakeStream>(f));
        unsigned calls=0;
        const auto captured=session.capture_region(scope,[&](unsigned pass,std::size_t done,std::size_t total){
            assert(pass==++calls&&done==257&&total==257);
        });
        assert(captured.first==captured.second&&captured.first.size()==257);
        assert(captured.first[0]==0&&captured.first[255]==255&&captured.first[256]==0);
        assert(f.memory_reads==4&&calls==2&&f.identity_reads==5);
        assert(f.memory_addresses==std::vector<unsigned>({0x100,0x200,0x100,0x200}));
        session.finish();
    }
    {
        // Python test_doip_capture: progress mutation must not change the
        // authorized range after the session froze its profile by value.
        auto mutable_scope=scope;
        StreamFixture f;Session session(route(),std::make_unique<FakeStream>(f));
        unsigned callbacks=0;
        const auto evidence=session.capture_region(mutable_scope,
            [&](unsigned,std::size_t,std::size_t){++callbacks;mutable_scope.start=0x200;});
        assert(callbacks==2&&mutable_scope.start==0x200&&
               evidence.first==evidence.second&&f.identity_reads==5);
        assert(f.memory_addresses==std::vector<unsigned>({0x100,0x200,0x100,0x200}));
        session.finish();
    }
    {
        // The second identity check occurs before progress for the first
        // pass; a changed ECU identity aborts with no published region.
        StreamFixture f;f.changed_identity_after_first=true;
        Session session(route(),std::make_unique<FakeStream>(f));
        unsigned callbacks=0;
        rejects([&]{(void)session.capture_region(scope,
            [&](unsigned,std::size_t,std::size_t){++callbacks;});});
        assert(session.closed()&&callbacks==0&&f.identity_reads==2&&f.memory_reads==2);
    }
    {
        StreamFixture f;f.corrupt_second=true;Session session(route(),std::make_unique<FakeStream>(f));
        rejects([&]{session.capture_region(scope);});assert(f.memory_reads==4&&session.closed());
    }
    {
        StreamFixture f;f.short_memory=true;Session session(route(),std::make_unique<FakeStream>(f));
        rejects([&]{session.capture_region(scope);});assert(f.memory_reads==1&&session.closed());
    }
    {
        StreamFixture f;Session session(route(),std::make_unique<FakeStream>(f));
        auto wrong=scope;wrong.ecu=0x1236;
        rejects([&]{session.capture_region(wrong);});assert(f.memory_reads==0);
        wrong=scope;wrong.length=8193;wrong.block_size=1;
        rejects([&]{session.capture_region(wrong);});assert(f.memory_reads==0);
        wrong=scope;wrong.identity_hex="AA";
        rejects([&]{session.capture_region(wrong);});assert(f.memory_reads==0&&session.closed());
    }
    {
        StreamFixture f;bool active=true;auto r=route();r.current=[&]{return active;};
        Session session(r,std::make_unique<FakeStream>(f));
        rejects([&]{session.capture_region(scope,[&](unsigned,std::size_t,std::size_t){active=false;});});
        assert(f.memory_reads==2&&session.closed());
    }
}
void sequence_confirmation(){
    auto r=route();
    const auto commands=parse_commands("22 F4 0D;22 F4 0C");
    auto approve=[&](const Route& target,bool french,std::vector<std::string> answers,std::vector<std::string>& shown){
        std::size_t next=0;
        return confirm_sequence(target,commands,[&](){
            assert(next<answers.size());return answers[next++];
        },[&](std::string_view line){shown.emplace_back(line);},french);
    };
    {
        std::vector<std::string> shown;
        auto refused=approve(r,false,{"NO"},shown);
        assert(!refused&&shown.size()==4);
        assert(shown[0].find("1235")!=std::string::npos&&shown[1]=="1: 22F40D"&&shown[2]=="2: 22F40C");
        shown.clear();
        assert(!approve(r,false,{"OK","OUI"},shown)&&shown.size()==5);
        shown.clear();
        assert(approve(r,true,{" ok "," oui "},shown).has_value());
    }
    {
        std::vector<std::string> shown;
        auto approved=approve(r,false,{"OK","YES"},shown);assert(approved);
        StreamFixture f;Session session(r,std::make_unique<FakeStream>(f));
        unsigned replies=0;
        const auto result=session.execute_sequence(std::move(*approved),[&](unsigned index,View data){
            assert(index==++replies&&data.size()==4&&data[0]==0x62);
        });
        assert(result.size()==2&&replies==2&&f.vin_reads==1);
        assert(result[0]==Bytes({0x62,0xf4,0x0d,42})&&result[1]==Bytes({0x62,0xf4,0x0c,42}));
        session.finish();
    }
    {
        std::vector<std::string> shown;
        auto different=r;different.ecu=0x1236;
        auto approved=approve(different,false,{"OK","YES"},shown);assert(approved);
        StreamFixture f;Session session(r,std::make_unique<FakeStream>(f));
        const auto count=f.sent.size();
        rejects([&]{session.execute_sequence(std::move(*approved));});
        assert(f.sent.size()==count&&f.vin_reads==0);
    }
    {
        std::vector<std::string> shown;
        auto approved=approve(r,false,{"OK","YES"},shown);assert(approved);
        StreamFixture f;Session session(r,std::make_unique<FakeStream>(f));
        unsigned count=0;
        rejects([&]{session.execute_sequence(std::move(*approved),[&](unsigned,View){++count;throw Error("sink failure");});});
        assert(count==1&&session.closed());
        // Activation + AliveCheck + VIN verification + first approved request.
        assert(f.sent.size()==4);
    }
    {
        bool active=true;auto cancelled=r;cancelled.current=[&]{return active;};
        unsigned prompts=0;
        rejects([&]{confirm_sequence(cancelled,commands,[&](){active=false;return std::string("OK");},
            [&](std::string_view){++prompts;},false);});
        assert(prompts==4);
    }
}
// Historical Python fixture bytes, expressed as data for the single native
// decoder. This is test data only; it is not a second protocol implementation.
Bytes fixture_hex(std::string_view text){
    assert(text.size()%2==0);Bytes out;
    for(std::size_t i=0;i<text.size();i+=2){
        unsigned value{};const auto first=text.data()+i;
        const auto [end,ec]=std::from_chars(first,first+2,value,16);
        assert(ec==std::errc{}&&end==first+2);out.push_back(static_cast<std::uint8_t>(value));
    }
    return out;
}
void dtc_record_parity(){
    const std::pair<std::string_view,std::string_view> good[]{
        {"1903","5903"},{"190A","590A08"},{"190412345601","5904123456080100"},
        {"1906123456FE","5906123456089001"},{"19563307","595633FF0407"},{"241234","64123400"}};
    for(const auto& [request,response]:good){
        const auto q=fixture_hex(request),r=fixture_hex(response);
        const auto checked=positive(q,r);assert(Bytes(checked.begin(),checked.end())==r);
    }
    const std::pair<std::string_view,std::string_view> bad[]{
        {"1903","590301"},{"190A","590A"},{"190A","590A0801"},{"190412345601","5904123456080200"},
        {"190612345690","5906123457089001"},{"195533","595534FF04"},{"19563307","595633FF0408"},{"241234","64123500"}};
    for(const auto& [request,response]:bad)rejects([&]{positive(fixture_hex(request),fixture_hex(response));});
    DtcRead stored;stored.sub=5;stored.record=1;
    for(auto reply:{"590501","5905010102030801F190AA"}){
        const auto row=stored.decode(fixture_hex(reply));
        assert(row.at("raw_response").string()==reply&&row.at("present").boolean()==(std::string_view(reply).size()>6));
    }
    for(auto reply:{"590502","590501010203","5905010102030802F190","5905010102030800AA"})
        rejects([&]{stored.decode(fixture_hex(reply));});
    stored.catalog=parse_stored_did_lengths("F40C:2,F40D:1");
    for(auto reply:{"590501","5905010102030801F40D78"}){
        const auto row=stored.decode(fixture_hex(reply));
        assert(row.at("record").unsigned_integer()==1&&row.at("raw_response").string()==reply);
        assert(row.at("records").array().size()==(std::string_view(reply).size()>6?1u:0u));
    }
    for(auto reply:{"590502","5905010102030801F40D","5905010102030801F40D78020405060801F40D79"})
        rejects([&]{stored.decode(fixture_hex(reply));});
    stored.record=255;
    const auto all=stored.decode(fixture_hex("5905010102030802F40C1234F40D56020405060001F40D78"));
    assert(all.at("records").array()[0].at("dids").array()[0].at("data").string()=="1234");
    assert(all.at("records").array()[1].at("record").unsigned_integer()==2);
    assert(all.at("records").array()[1].at("dids").array()[0].at("data").string()=="78");
    assert(stored.decode(fixture_hex("5905FF")).at("records").array().empty());
    for(auto reply:{"590501","5905010102030801F40C12","5905010102030801FFFFAA",
                    "5905010102030800010405060000","590501010203080000"})
        rejects([&]{stored.decode(fixture_hex(reply));});
    for(auto catalog:{"F40D:0","F40D:1,F40D:2","F40D:4097","F40G:1"})
        rejects([&]{parse_stored_did_lengths(catalog);});
    for(bool extended:{false,true}){
        DtcRead r;r.sub=extended?6:4;r.dtc=0x010203;r.record=255;
        r.catalog=extended?parse_extended_record_lengths("01:2,90:1,91:2"):parse_stored_did_lengths("F40C:2,F40D:1");
        const auto reply=extended?"59060102030801123490AA91BBCC":"5904010203080102F40C1234F40D560201F40D78";
        const auto row=r.decode(fixture_hex(reply));
        assert(row.at("raw_response").string()==reply);
        assert(row.at("records").array().size()==(extended?3u:2u));
        if(extended){
            assert(row.at("records").array()[2].at("data").string()=="BBCC");
            for(auto bad:{"59060102030890AA90BB","5906010203080112","59060102030802AA","59060102040890AA"})
                rejects([&]{r.decode(fixture_hex(bad));});
            r.record=254;rejects([&]{r.decode(fixture_hex("590601020308011234"));});
            r.record=1;rejects([&]{r.decode(fixture_hex("59060102030801123490AA"));});
        }else{
            assert(row.at("records").array()[1].at("dids").array()[0].at("data").string()=="78");
            for(auto bad:{"59040102030801","5904010203080101F40C12","5904010203080101FFFFAA",
                          "59040102030801000100","5904010204080100"})
                rejects([&]{r.decode(fixture_hex(bad));});
            r.record=0;assert(r.decode(fixture_hex("590401020308")).at("records").array().empty());
        }
        // User memory uses the same decoder with an independently
        // checked memory selector and the original unnormalized reply.
        r.sub=extended?25:24;r.memory=2;r.record=255;
        const auto raw=extended?"5919020102030801123490AA":"591802010203080101F40D78";
        const auto decoded=r.decode(fixture_hex(raw));
        assert(decoded.at("memory").unsigned_integer()==2&&decoded.at("raw_response").string()==raw);
        auto incorrect=fixture_hex(raw);incorrect[2]=3;
        rejects([&]{r.decode(incorrect);});
        incorrect=fixture_hex(raw);incorrect.pop_back();rejects([&]{r.decode(incorrect);});
    }
    DtcRead ext;ext.sub=26;ext.record=1;
    assert(ext.decode(fixture_hex("591A0801")).at("records").array().empty());
    assert(ext.decode(fixture_hex("591A08010102030001020408")).at("records").array().size()==2);
    for(auto bad:{"591A0802","591A080101020301","591A08010102030801020300"})rejects([&]{ext.decode(fixture_hex(bad));});
    ext.sub=22;ext.size=2;
    assert(ext.decode(fixture_hex("591601")).at("records").array().empty());
    assert(ext.decode(fixture_hex("59160101020308AABB01020400CCDD")).at("records").array()[1].at("data").string()=="CCDD");
    for(auto bad:{"59160101020308AA","591602","59160101020308AABB01020308CCDD"})rejects([&]{ext.decode(fixture_hex(bad));});
    ext.record=255;rejects([&]{ext.request();});
    DtcRead mem;mem.sub=23;mem.memory=2;mem.mask=8;
    assert(mem.request()==fixture_hex("19170802"));
    assert(mem.decode(fixture_hex("59170208")).at("records").array().empty());
    assert(mem.decode(fixture_hex("5917020801020308")).at("memory").unsigned_integer()==2);
    for(auto bad:{"59170308","5917020801020301","591702080102030801020308","5917020801"})rejects([&]{mem.decode(fixture_hex(bad));});
    mem.mask.reset();mem.dtc=0x010203;mem.record=1;mem.sub=24;
    assert(mem.request()==fixture_hex("19180102030102"));
    assert(mem.decode(fixture_hex("591802010203080102F190")).at("memory").unsigned_integer()==2);
    rejects([&]{mem.decode(fixture_hex("5918020102040801"));});
    mem.sub=25;
    assert(mem.request()==fixture_hex("19190102030102"));
    assert(mem.decode(fixture_hex("5919020102030801AABB")).at("raw_records").string()=="01AABB");
    rejects([&]{mem.decode(fixture_hex("5919020102030802"));});
    mem.record=0xf0;rejects([&]{mem.request();});
}

void verified_dtc_scope(){
    // Every variant shares the exact same production identity/ownership
    // guard. Check the four primary subfunctions on UDS and OBDonUDS.
    for(bool obd:{false,true})for(unsigned sub:{1u,2u,4u,6u,10u,21u}){
        if(obd&&sub>6)continue;
        for(unsigned fault:{0u,1u,2u}){
            StreamFixture f;
            DtcRead read;read.sub=sub;read.obd=obd;
            if(sub<=2)read.mask=8;
            if(sub==4||sub==6){read.dtc=0x123456;read.record=1;}
            const auto sid=static_cast<std::uint8_t>(sub);
            if(sub==1)f.dtc_reply={0x59,sid,8,1,0,2};
            else if(sub==4||sub==6)f.dtc_reply={0x59,sid,0x12,0x34,0x56,8,1,0xaa};
            else f.dtc_reply={0x59,sid,8,0x12,0x34,0x56,8};
            if(obd){
                f.protocol_value=fault==1?2:1;
                f.changed_protocol=fault==2;
            }else{
                f.wrong_vin=fault==2;
                if(fault==1)f.vin_reads=1;
                if(fault==1)f.wrong_vin=true;
            }
            Session session(route(),std::make_unique<FakeStream>(f));
            if(fault==0){
                const auto receipt=session.read_dtc(vin,read);
                assert(receipt.at("service_protocol").string()==(obd?"OBDonUDS":"UDS"));
                assert(receipt.at("vin").string()==vin&&f.dtc_reads==1&&!session.closed());
                session.finish();
            }else{
                rejects([&]{session.read_dtc(vin,read);});
                assert(f.dtc_reads==(fault==1?0u:1u)&&session.closed());
            }
            if(obd)assert(f.protocol_reads==(fault==1?1u:2u));
            assert(f.closed);
        }
    }
    // Decode rejection after the actual request retires the session, and
    // cannot cause a second request or a VIN-labelled result.
    StreamFixture malformed;malformed.dtc_reply={0x59,2,1,0x12,0x34,0x56,0x81};
    Session session(route(),std::make_unique<FakeStream>(malformed));
    DtcRead request;request.sub=2;request.mask=255;
    rejects([&]{session.read_dtc(vin,request);});
    assert(session.closed()&&malformed.dtc_reads==1&&malformed.vin_reads==1);
    const auto sent=malformed.sent.size();
    rejects([&]{session.read_dtc(vin,request);});assert(malformed.sent.size()==sent);
}

void final_read_parity(){
    const auto layout=parse_did_layout("F40C:2,F40D:1");
    for(bool valid:{false,true}){
        StreamFixture f;f.multi_override=fixture_hex(valid?"62F40C1234F40D56":"62F40C1234F40D5600");
        Session s(route(),std::make_unique<FakeStream>(f));
        if(valid){
            const auto report=s.read_dids(vin,layout,true);
            assert(report.at("dids").array()[0].at("data").string()=="1234"&&f.protocol_reads==2);
            s.finish();
        }else{rejects([&]{s.read_dids(vin,layout,true);});assert(s.closed());}
    }
    for(auto raw:{"62F40D56F40C1234","62F40C1234F40D"}){
        StreamFixture f;f.multi_override=fixture_hex(raw);Session s(route(),std::make_unique<FakeStream>(f));
        rejects([&]{s.read_dids(vin,layout,true);});assert(s.closed());
    }
    for(unsigned failure:{0u,1u,2u,3u}){
        StreamFixture f;f.protocol_value=failure==1?2:1;
        Session s(route(),std::make_unique<FakeStream>(f));unsigned samples=0;
        f.changed_protocol=failure==2;
        if(failure==0){
            const auto report=s.monitor(vin,0xf40c,{},2,250,true,[&](const auto&){++samples;});
            assert(report.at("service_protocol").string()=="OBDonUDS"&&samples==2&&f.protocol_reads==3);
            s.finish();
        }else{
            rejects([&]{s.monitor(vin,0xf40c,{},2,250,true,[&](const auto&){
                ++samples;if(failure==3)f.changed_protocol=true;
            });});
            assert(s.closed()&&samples==(failure==3?1u:0u));
        }
    }
    // Final identity validation applies equally to decoded snapshots,
    // extended records and stored records, not just raw DTC reads.
    for(unsigned sub:{4u,5u,6u}){
        for(bool obd:{false,true}){
            if(sub==5&&obd)continue;
            for(bool drift:{false,true}){
                StreamFixture f;DtcRead d;d.sub=sub;d.obd=obd;d.record=255;
                if(sub!=5)d.dtc=0x010203;
                d.catalog=sub==6?parse_extended_record_lengths("01:2,90:1"):parse_stored_did_lengths("F40D:1");
                f.dtc_reply=fixture_hex(sub==4?"5904010203080101F40D78":sub==5?"5905010102030801F40D78":"59060102030801123490AA");
                f.wrong_vin=drift&&!obd;f.changed_protocol=drift&&obd;
                Session s(route(),std::make_unique<FakeStream>(f));
                if(drift){rejects([&]{s.read_dtc(vin,d);});assert(s.closed());}
                else{
                    const auto report=s.read_dtc(vin,d);
                    assert(!report.at("records").array().empty()&&report.at("vin").string()==vin);
                    s.finish();
                }
                assert(f.dtc_reads==1&&f.vin_reads==2);
            }
        }
    }
    {
        // A cancellation from the last RX observer must prevent publishing
        // or replaying the accepted response.
        StreamFixture f;auto r=route();bool active=true;
        r.current=[&]{return active;};
        r.trace=[&](auto direction,auto,auto,View raw){
            if(direction=="RX"&&decode(raw).header.kind==0x8001)active=false;
        };
        Session s(r,std::make_unique<FakeStream>(f));
        rejects([&]{s.verify_vin(vin);});
        const auto count=f.sent.size();
        assert(s.closed()&&f.close_calls==1);
        rejects([&]{s.verify_vin(vin);});assert(f.sent.size()==count);
    }
}
void did_and_wwh_parity(){
    {
        StreamFixture f;Session s(route(),std::make_unique<FakeStream>(f));
        assert(s.read_verified_did(vin,0xf190)==Bytes(vin.begin(),vin.end())&&f.vin_reads==1);
        assert(s.read_verified_did(vin,0xf187)==Bytes({42})&&f.vin_reads==3&&f.identity_reads==1);
        f.scaling_override=fixture_hex("64F40C0102");
        assert(s.read_verified_did(vin,0xf40c,true)==Bytes({1,2})&&f.vin_reads==5);
        s.finish();
    }
    for(auto raw:{"64F40D0102","64F40C","62F40C0102"}){
        StreamFixture f;f.scaling_override=fixture_hex(raw);
        Session s(route(),std::make_unique<FakeStream>(f));
        rejects([&]{s.read_verified_did(vin,0xf40c,true);});
        assert(s.closed()&&f.vin_reads==1);
    }
    for(unsigned protocol:{1u,2u}){
        StreamFixture f;f.protocol_value=static_cast<std::uint8_t>(protocol);
        Session s(route(),std::make_unique<FakeStream>(f));
        const auto identified=s.identify_obd(vin);
        assert(identified.at("protocol_value").unsigned_integer()==protocol);
        assert(identified.at("obd_on_uds").boolean()==(protocol==1));
        f.sent.clear();
        if(protocol==1)assert(s.read_obd_did(vin,0xf40c).at("data").string()=="2A");
        else rejects([&]{s.read_obd_did(vin,0xf40c);});
        std::vector<Bytes> requests;
        for(const auto& wire:f.sent){const auto p=decode(wire);if(p.header.kind==0x8001)requests.emplace_back(p.body.begin()+4,p.body.end());}
        assert(requests==(protocol==1?std::vector<Bytes>{{0x22,0xf8,2},{0x22,0xf8,0x10},{0x22,0xf4,0x0c},{0x22,0xf8,2},{0x22,0xf8,0x10}}:
            std::vector<Bytes>{{0x22,0xf8,2},{0x22,0xf8,0x10}}));
        assert(s.closed()==(protocol!=1));s.finish();
    }
    {
        StreamFixture f;f.changed_protocol=true;Session s(route(),std::make_unique<FakeStream>(f));
        rejects([&]{s.read_obd_did(vin,0xf40c);});assert(s.closed()&&f.protocol_reads==2);
    }
    {
        StreamFixture f;f.multi_override=fixture_hex("62F81002F40D56");
        Session s(route(),std::make_unique<FakeStream>(f));
        unsigned samples=0;
        rejects([&]{s.monitor(vin,{},parse_did_layout("F810:1,F40D:1"),1,250,true,[&](const auto&){++samples;});});
        assert(samples==0&&s.closed());
    }
    {
        StreamFixture f;f.multi_responses={fixture_hex("62F40C1234F40D56"),fixture_hex("62F40C5678F40D90")};
        Session s(route(),std::make_unique<FakeStream>(f));
        auto result=s.monitor(vin,{},parse_did_layout("F40C:2,F40D:1"),2,250,true,[&](const auto& row){
            const_cast<cd::json::Value&>(row)=cd::json::Value{};
        });
        assert(result.at("samples").array()[0].at("dids").array()[0].at("data").string()=="1234");
        assert(result.at("samples").array()[1].at("dids").array()[0].at("data").string()=="5678");
        assert(f.multi_reads==2&&f.vin_reads==3&&f.protocol_reads==3&&!s.closed());s.finish();
    }
    for(unsigned sub:{0x42u,0x55u,0x56u}){
        DtcRead r;r.sub=sub;r.obd=true;
        if(sub==0x42)r.mask=8;
        if(sub==0x56)r.group=0x12;
        const auto request=fixture_hex(sub==0x42?"194233FF08":sub==0x55?"195533":"19563312");
        assert(r.request()==request);
        StreamFixture f;f.dtc_reply=fixture_hex(sub==0x42?"594233FFFC04A012345608":sub==0x55?"595533FF0412345608":"595633FF041212345608");
        Session s(route(),std::make_unique<FakeStream>(f));
        const auto report=s.read_dtc(vin,r);const auto& row=report.at("records").array()[0];
        assert(row.at("dtc").string()=="123456"&&row.at("status").unsigned_integer()==8&&row.at("status_flags").array()[0].string()=="confirmed_dtc");
        assert(f.protocol_reads==2&&f.dtc_reads==1);
        if(sub==0x42){
            assert(report.at("effective_mask").unsigned_integer()==8&&report.at("effective_severity_mask").unsigned_integer()==0xfc);
            assert(row.at("severity").unsigned_integer()==0xa0);
        }else assert(row.at("severity").null()&&!report.find("effective_mask"));
        s.finish();
    }
    DtcRead wwh;wwh.sub=0x42;wwh.obd=true;wwh.mask=8;wwh.severity=0x80;
    const auto empty=wwh.decode(fixture_hex("594233010104"));
    assert(!empty.at("filter_available").boolean()&&!empty.at("severity_filter_available").boolean()&&empty.at("records").array().empty());
    wwh.sub=0x55;wwh.mask.reset();wwh.severity.reset();
    const auto preserved=wwh.decode(fixture_hex("595533010412345608")).at("records").array()[0];
    assert(preserved.at("status").unsigned_integer()==8&&preserved.at("status_flags").array().empty());
    wwh.sub=0x56;wwh.group=0x12;
    for(auto raw:{"595633FF041312345608","595633FF0412123456","595634FF0412"})
        rejects([&]{wwh.decode(fixture_hex(raw));});
    StreamFixture denied;denied.protocol_value=2;Session s(route(),std::make_unique<FakeStream>(denied));
    rejects([&]{s.read_dtc(vin,wwh);});assert(denied.dtc_reads==0&&s.closed());
}

void dtc_and_monitor(){
    {
        StreamFixture f;Session session(route(),std::make_unique<FakeStream>(f));
        DtcRead d;d.sub=2;
        assert(session.read_dtc(vin,d).at("records").array().size()==1);
        assert(f.dtc_reads==1&&f.vin_reads==2);
        unsigned observed=0;
        const auto result=session.monitor(vin,0xf40d,{},2,250,false,[&](const auto& row){
            assert(row.at("index").unsigned_integer()==++observed);
            assert(row.at("data").string()=="2A");
        });
        assert(observed==2&&result.at("samples").array().size()==2);
        const auto multi=session.monitor(vin,{},parse_did_layout("F40D:1,F40C:1"),1,250,true);
        assert(multi.at("samples").array().front().at("dids").array().size()==2);
        session.finish();
    }
    {
        StreamFixture f;f.wrong_vin=true;Session session(route(),std::make_unique<FakeStream>(f));
        DtcRead d;d.sub=2;rejects([&]{session.read_dtc(vin,d);});
        assert(f.dtc_reads==1&&session.closed());
    }
    {
        StreamFixture f;bool active=true;auto r=route();r.current=[&]{return active;};
        Session session(r,std::make_unique<FakeStream>(f));
        unsigned observed=0;
        rejects([&]{session.monitor(vin,0xf40d,{},2,250,false,[&](const auto&){++observed;active=false;});});
        assert(observed==1&&session.closed());
    }
    {
        StreamFixture f;Session session(route(),std::make_unique<FakeStream>(f));
        unsigned observed=0;
        rejects([&]{session.monitor(vin,0xf40d,{},2,250,false,[&](const auto&){++observed;throw Error("sink failed");});});
        assert(observed==1&&session.closed());
    }
}
void routed(){
    StreamFixture f;f.pending_nrc=true;
    {
        Session session(route(),std::make_unique<FakeStream>(f));
        assert(session.read_verified_did(vin,0xf40d)==Bytes({42}));
        assert(f.vin_reads==2);
        assert(session.read_verified_did(vin,0xf190)==Bytes(vin.begin(),vin.end()));
        assert(session.identify_obd(vin).at("obd_on_uds").boolean());
        assert(session.read_obd_did(vin,0xf40d).at("data").string()=="2A");
        auto layout=parse_did_layout("F40D:1,F40C:1");
        assert(session.read_dids(vin,layout).at("dids").array()[1].at("data").string()=="11");
        session.finish();assert(session.closed());
        rejects([&]{session.verify_vin(vin);});
    }
    assert(f.closed);
    {
        StreamFixture denied;denied.bad_route=true;bool exact=false;
        try{Session session(route(),std::make_unique<FakeStream>(denied));}
        catch(const Refusal& e){exact=e.layer=="routing_denied"&&e.code==2;}
        assert(exact&&denied.closed);
    }
    {
        StreamFixture wrong;wrong.wrong_vin=true;
        Session session(route(),std::make_unique<FakeStream>(wrong));
        rejects([&]{session.read_verified_did(vin,0xf40d);});
        assert(session.closed()&&wrong.closed);
    }
    {
        StreamFixture bad;bad.bad_ack=true;
        Session session(route(),std::make_unique<FakeStream>(bad));
        rejects([&]{session.verify_vin(vin);});assert(session.closed()&&bad.closed);
    }
    {
        StreamFixture nrc;nrc.negative=true;
        Session session(route(),std::make_unique<FakeStream>(nrc));
        bool exact=false;
        try{session.verify_vin(vin);}catch(const NegativeResponse& e){exact=e.service==0x22&&e.code==0x31;}
        assert(exact&&session.closed());
    }
    {
        StreamFixture changed;changed.changed_protocol=true;
        Session session(route(),std::make_unique<FakeStream>(changed));
        rejects([&]{session.identify_obd(vin);});assert(session.closed());
    }
    {
        StreamFixture stale;
        Session session(route(),std::make_unique<FakeStream>(stale));
        stale.queue=encode(2,0,Bytes{1});
        const auto count=stale.sent.size();
        rejects([&]{session.verify_vin(vin);});assert(session.closed()&&stale.sent.size()==count);
    }
    {
        StreamFixture cancelled;bool retained=true;auto scope=route();scope.current=[&]{return retained;};
        Session session(scope,std::make_unique<FakeStream>(cancelled));
        retained=false;const auto count=cancelled.sent.size();
        rejects([&]{session.verify_vin(vin);});assert(session.closed()&&cancelled.sent.size()==count);
    }
}

void final_deadline_and_idle_parity(){
    // The test transport can deliver bytes after the caller's deadline.
    // The session must reject them even if the transport doesn't throw.
    {
        auto r=route();r.timeout_ms=300;r.p2_ms=40;r.p2_star_ms=150;
        StreamFixture f;Session s(r,std::make_unique<FakeStream>(f));
        f.late_read=true;
        bool expired=false;try{s.verify_vin(vin);}catch(const DeadlineError&){expired=true;}
        assert(expired&&s.closed()&&f.close_calls==1);
    }
    {
        auto r=route();r.timeout_ms=500;r.p2_ms=100;r.p2_star_ms=500;
        StreamFixture f;f.pending_nrc=true;f.pending_replies=3;
        Session s(r,std::make_unique<FakeStream>(f));f.read_deadlines.clear();
        assert(s.verify_vin(vin)==vin&&f.diagnostic_sent_deadline);
        assert(f.read_deadlines.front()<*f.diagnostic_sent_deadline);
        assert(f.read_deadlines.back()==*f.diagnostic_sent_deadline);
        assert(std::all_of(f.read_deadlines.begin(),f.read_deadlines.end(),
            [&](auto d){return d<=*f.diagnostic_sent_deadline;}));
        s.finish();
    }
    {
        StreamFixture f;Session s(route(),std::make_unique<FakeStream>(f));
        const auto report=s.monitor(vin,0xf40d,{},2,250,false);
        assert(report.at("samples").array().size()==2&&f.idle_polls>3&&!s.closed());
        // No idle read occurs without a pending PDU. The exact diagnostic
        // request count is VIN, sample, VIN, sample, VIN, plus routing/alive.
        unsigned requests=0;
        for(const auto& raw:f.sent)if(decode(raw).header.kind==0x8001)++requests;
        assert(requests==5&&f.vin_reads==3&&f.queue.empty());
        s.finish();
    }
}
void final_transport_parity(){
    const auto request=discovery_request(std::string(vin)),reply=identity();
    {
        auto r=route();Server server;Discovery d;d.host=r.gateway.host;d.vin=std::string(vin);d.port=server.port();d.timeout_ms=1000;
        const std::array<std::uint16_t,4> targets{0x1235,0x1236,0x1237,0x1238};
        std::jthread peer([&]{for(unsigned i=0;i<9;++i)server.respond(request,reply);});
        unsigned calls=0;
        StreamFactory factory=[&](const Route&,std::uint16_t)->std::unique_ptr<Stream>{
            switch(calls++){
            case 0:throw Refusal("header_nack",2);
            case 1:throw Refusal("routing_denied",6);
            case 2:throw Refusal("diagnostic_nack",6);
            default:throw NegativeResponse(0x22,0x31);
            }
        };
        const auto report=inventory_ecus(r,targets,d,factory,false);
        const auto& rows=report.at("targets").array();
        assert(rows.size()==4&&calls==4&&report.at("verified_count").unsigned_integer()==0);
        const std::array<std::string_view,4> reasons{"header_nack","routing_denied","diagnostic_nack","uds_negative_response"};
        const std::array<unsigned,4> codes{2,6,6,0x31};
        for(unsigned i=0;i<4;++i){
            assert(rows[i].at("reason").string()==reasons[i]&&rows[i].at("failure_code").unsigned_integer()==codes[i]);
            assert(bool(rows[i].find("nrc"))==(i==3));
        }
        assert(rows[3].at("requested_service").unsigned_integer()==0x22);
        peer.join();
    }
    {
        StreamFixture f;f.pending_nrc=true;
        auto r=route();std::vector<std::pair<std::string,unsigned>> trace;
        r.trace=[&](auto direction,auto,auto,View raw){trace.emplace_back(direction,decode(raw).header.kind);};
        Session s(r,std::make_unique<FakeStream>(f));
        DtcRead count;count.sub=1;f.dtc_reply=fixture_hex("5901FF041234");
        assert(s.read_dtc(vin,count).at("count").unsigned_integer()==0x1234);
        assert(std::find(trace.begin(),trace.end(),std::pair<std::string,unsigned>{"TX",8})!=trace.end());
        assert(std::find(trace.begin(),trace.end(),std::pair<std::string,unsigned>{"RX",0x8002})!=trace.end());
        assert(f.dtc_reads==1&&f.vin_reads==2);
        s.finish();
    }
}
void session_timing_and_sequence_parity(){
    auto approve=[](const Route& r){
        unsigned answers=0;
        auto value=confirm_sequence(r,parse_commands("22 F4 0D;22 F4 0C"),
            [&]{return std::string(++answers==1?"OK":"YES");},[](std::string_view){},false);
        assert(value&&answers==2);return std::move(*value);
    };
    // Record the actual deadline passed to the stream, not elapsed wall
    // time measured by sleeps. ACK never extends P2, only NRC 78 does.
    for(bool pending:{false,true}){
        auto r=route();r.timeout_ms=2000;r.p2_ms=550;r.p2_star_ms=1000;
        StreamFixture f;f.pending_nrc=pending;
        Session session(r,std::make_unique<FakeStream>(f));
        f.read_deadlines.clear();
        assert(session.verify_vin(vin)==vin&&f.diagnostic_sent_deadline);
        const auto first=f.read_deadlines.front();
        assert(first<*f.diagnostic_sent_deadline);
        for(auto deadline:f.read_deadlines)assert(deadline<=*f.diagnostic_sent_deadline);
        if(pending)assert(f.read_deadlines.back()>first);
        else assert(std::all_of(f.read_deadlines.begin(),f.read_deadlines.end(),[&](auto d){return d==first;}));
        f.fail_read=true;
        bool expired=false;try{session.verify_vin(vin);}catch(const DeadlineError&){expired=true;}
        assert(expired&&session.closed()&&f.close_calls==1);
    }
    {
        auto r=route();r.activation_type=0xe0;r.oem=std::array<std::uint8_t,4>{1,2,3,4};
        StreamFixture f;f.activation_type=r.activation_type;f.activation_oem=r.oem;
        Session session(r,std::make_unique<FakeStream>(f));
        assert(decode(f.sent.front()).header.kind==5);
        assert(hex(decode(f.sent.front()).body)=="0E00E00000000001020304");
        session.finish();
    }
    for(unsigned fault=0;fault<3;++fault){
        auto r=route();if(fault==0)r.p2_ms=0;if(fault==1)r.p2_ms=r.p2_star_ms+1;if(fault==2)r.p2_star_ms=r.timeout_ms+1;
        rejects([&]{r.validate();});
    }
    for(const auto& observed:std::vector<Bytes>{Bytes{'S','H','O','R','T'},Bytes(17,0xff),
            Bytes{'1','G','1','F','A','1','R','X','X','R','0','1','2','3','4','5','7'}}){
        auto r=route();StreamFixture f;f.vin_override=observed;
        Session session(r,std::make_unique<FakeStream>(f));
        unsigned callbacks=0;
        rejects([&]{session.execute_sequence(approve(r),[&](unsigned,View){++callbacks;});});
        assert(callbacks==0&&session.closed()&&f.vin_reads==1&&f.sent.size()==3);
    }
    {
        auto r=route();StreamFixture f;Session session(r,std::make_unique<FakeStream>(f));
        std::mutex mutex;std::condition_variable cv;bool entered=false,release=false;
        unsigned requests=0,callbacks=0;std::exception_ptr failure;
        f.before_diagnostic=[&]{
            if(++requests!=2)return;
            std::unique_lock lock(mutex);entered=true;cv.notify_all();
            cv.wait(lock,[&]{return release;});
        };
        auto accepted=approve(r);
        std::jthread worker([&]{
            try{
                const auto replies=session.execute_sequence(std::move(accepted),[&](unsigned index,View){
                    assert(index==++callbacks);
                    rejects([&]{session.verify_vin(vin);});
                    rejects([&]{session.execute_sequence(approve(r));});
                    rejects([&]{session.finish();});
                    assert(!session.closed());
                });
                assert(replies.size()==2);
            }catch(...){failure=std::current_exception();}
        });
        {
            std::unique_lock lock(mutex);
            assert(cv.wait_for(lock,std::chrono::seconds(2),[&]{return entered;}));
        }
        rejects([&]{session.verify_vin(vin);});
        rejects([&]{session.execute_sequence(approve(r));});
        rejects([&]{session.finish();});assert(!session.closed());
        {std::lock_guard lock(mutex);release=true;}
        cv.notify_all();worker.join();
        assert(!failure&&callbacks==2&&requests==3&&!session.closed());
        session.finish();assert(f.close_calls==1);
    }
    {
        auto r=route();StreamFixture f;Session session(r,std::make_unique<FakeStream>(f));
        unsigned callbacks=0;
        rejects([&]{session.execute_sequence(approve(r),[&](unsigned,View){++callbacks;f.negative=true;});});
        assert(callbacks==1&&session.closed()&&f.close_calls==1);
        const auto sent=f.sent.size();
        rejects([&]{session.execute_sequence(approve(r));});assert(f.sent.size()==sent);
    }
    {
        // Unsolicited valid-version NACK must never be reported as a
        // correlated refusal for a request that has not yet been sent.
        StreamFixture f;Session session(route(),std::make_unique<FakeStream>(f));
        f.queue=encode(2,0,Bytes{2});const auto sent=f.sent.size();
        bool denied=false;try{session.verify_vin(vin);}catch(const Refusal&){assert(false);}
        catch(const Error&){denied=true;}
        assert(denied&&session.closed()&&f.sent.size()==sent);
    }
}

void session_retirement_and_isolation(){
    // Port the Python stale-PDU, wire-refusal and close-failure regressions.
    for(unsigned kind=0;kind<6;++kind){
        StreamFixture f;
        Session session(route(),std::make_unique<FakeStream>(f));
        if(kind==0)f.wrong_ack_echo=true;
        if(kind==1)f.wrong_ack_address=true;
        if(kind==2)f.negative_ack=true;
        if(kind==3)f.wrong_version=true;
        if(kind==4)f.nrc=0;
        if(kind==5)f.nrc=0x31;
        bool rejected=false;
        try{(void)session.verify_vin(vin);}
        catch(const NegativeResponse& e){
            assert(kind==5&&e.service==0x22&&e.code==0x31);
            rejected=true;
        }catch(const Refusal& e){
            assert(kind==2&&e.layer=="diagnostic_nack"&&e.code==3);
            rejected=true;
        }catch(const Error&){assert(kind!=2&&kind!=5);rejected=true;}
        assert(rejected&&session.closed()&&f.closed&&f.close_calls==1);
        const auto sent=f.sent.size();
        rejects([&]{session.verify_vin(vin);});
        session.finish();
        assert(f.sent.size()==sent&&f.close_calls==1);
    }
    {
        StreamFixture f;
        Session session(route(),std::make_unique<FakeStream>(f));
        f.close_error=true;
        rejects([&]{session.finish();});
        assert(session.closed()&&f.close_calls==1);
        session.finish();
        rejects([&]{session.verify_vin(vin);});
        assert(f.close_calls==1);
    }
    {
        StreamFixture f;
        Session session(route(),std::make_unique<FakeStream>(f));
        f.queue=encode(2,7);
        const auto count=f.sent.size();
        assert(session.verify_vin(vin)==vin);
        assert(f.sent.size()==count+2);
        assert(decode(f.sent[count]).header.kind==8);
        assert(decode(f.sent[count+1]).header.kind==0x8001);
        session.finish();
    }
    for(const auto& unsolicited:{encode(2,0x8001,Bytes{0x12,0x35,0x0e,0,0x62,0xf1,0x90}),
                               encode(2,0x8002,Bytes{0x12,0x35,0x0e,0,0}),
                               encode(3,0,Bytes{1})}){
        StreamFixture f;
        Session session(route(),std::make_unique<FakeStream>(f));
        f.queue=unsolicited;
        const auto count=f.sent.size();
        rejects([&]{session.verify_vin(vin);});
        assert(f.sent.size()==count&&session.closed()&&f.close_calls==1);
    }
    {
        // Other callers cannot close, transmit or steal the stream while
        // the owner waits for a diagnostic response. The atomic accessor
        // remains usable during the exclusive operation.
        StreamFixture f;
        Session session(route(),std::make_unique<FakeStream>(f));
        std::mutex m;
        std::condition_variable cv;
        bool entered=false,release=false;
        f.before_diagnostic=[&]{
            std::unique_lock lock(m);
            entered=true;cv.notify_all();
            cv.wait(lock,[&]{return release;});
        };
        std::exception_ptr failure;
        std::jthread owner([&]{
            try{assert(session.verify_vin(vin)==vin);}
            catch(...){failure=std::current_exception();}
        });
        {
            std::unique_lock lock(m);
            cv.wait(lock,[&]{return entered;});
        }
        assert(!session.closed());
        rejects([&]{session.finish();});
        rejects([&]{session.verify_vin(vin);});
        assert(!session.closed());
        {
            std::lock_guard lock(m);release=true;
        }
        cv.notify_all();owner.join();
        assert(!failure&&!session.closed());
        session.finish();assert(session.closed()&&f.close_calls==1);
    }
    {
        // Detached callback snapshots cannot replace an accepted sample.
        StreamFixture f;
        Session session(route(),std::make_unique<FakeStream>(f));
        const auto report=session.monitor(vin,0xf40d,{},1,250,false,[&](const cd::json::Value& row){
            auto& snapshot=const_cast<cd::json::Value&>(row);
            snapshot=cd::json::Value{};
            rejects([&]{session.finish();});
        });
        assert(report.at("samples").array().front().at("data").string()=="2A");
        assert(!session.closed());
        session.finish();
    }
    {
        // Cancellation in the last callback may not publish a completed
        // monitor result even if there is no further interval or read.
        StreamFixture f;bool active=true;
        auto r=route();r.current=[&]{return active;};
        Session session(r,std::make_unique<FakeStream>(f));
        unsigned callbacks=0;
        rejects([&]{session.monitor(vin,0xf40d,{},1,250,false,[&](const auto&){++callbacks;active=false;});});
        assert(callbacks==1&&session.closed()&&f.close_calls==1);
    }
}
void inventory_callback_isolation(){
    auto base=route();
    const auto request=discovery_request(std::string(vin));
    const auto response=identity();
    std::array<std::uint16_t,2> targets{0x1235,0x1236};
    Server server;
    Discovery d;d.host=base.gateway.host;d.vin=std::string(vin);d.port=server.port();d.timeout_ms=1000;
    std::jthread peer([&]{for(unsigned i=0;i<5;++i)server.respond(request,response);});
    StreamFixture first,second;second.ecu=0x1236;
    unsigned factory_calls=0,progress=0;
    const StreamFactory factory=[&](const Route& selected,std::uint16_t port)->std::unique_ptr<Stream>{
        assert(port==13400&&selected.tester==0x0e00);
        assert(selected.ecu==(factory_calls==0?0x1235:0x1236));
        return std::make_unique<FakeStream>(factory_calls++==0?first:second);
    };
    const auto result=inventory_ecus(base,targets,d,factory,false,{},
        [&](const cd::json::Value::Array& snapshot,std::size_t total){
            assert(total==2&&snapshot.size()==++progress);
            // Simulate an observer that edits external UI scope and its
            // detached progress value. Neither may change the report.
            targets[1]=0x9999;base.tester=0x9998;d.host="invalid";
            const_cast<cd::json::Value::Array&>(snapshot).clear();
        });
    assert(factory_calls==2&&progress==2&&first.closed&&second.closed);
    assert(result.at("verified_count").unsigned_integer()==2);
    assert(result.at("targets").array().size()==2);
    assert(result.at("targets").array()[1].at("ecu").string()=="1236");
    peer.join();
}

void inventory_fatal_scope(){
    const std::array<std::uint16_t,2> targets{0x1235,0x1236};
    const auto request=discovery_request(std::string(vin)),reply=identity();
    for(bool tls_failure:{false,true}){
        auto r=route();r.tls=tls_failure;
        Server server;Discovery d;d.host=r.gateway.host;d.vin=std::string(vin);d.port=server.port();d.timeout_ms=1000;
        auto changed=reply;changed[27]^=1;
        std::jthread peer([&]{server.respond(request,reply);if(!tls_failure)server.respond(request,changed);});
        StreamFixture f;unsigned calls=0,progress=0;
        StreamFactory factory=[&](const Route&,std::uint16_t)->std::unique_ptr<Stream>{
            ++calls;
            if(tls_failure)throw TlsError("fixture certificate verification failure");
            return std::make_unique<FakeStream>(f);
        };
        bool rejected=false;
        try{(void)inventory_ecus(r,targets,d,factory,true,{},[&](const auto&,auto){++progress;});}
        catch(const TlsError&){assert(tls_failure);rejected=true;}
        catch(const Error&){assert(!tls_failure);rejected=true;}
        peer.join();
        assert(rejected&&calls==1&&progress==0&&!server.pending());
        if(!tls_failure)assert(f.closed);
    }
    {
        StreamFixture f;f.vin_override=Bytes{0xff};
        Session s(route(),std::make_unique<FakeStream>(f));
        rejects([&]{s.verify_vin(vin);});assert(s.closed()&&f.close_calls==1);
    }
}

void inventory_historical_parity(){
    const auto base=route();
    const auto request=discovery_request(std::string(vin));
    const auto response=identity();
    const std::array<std::uint16_t,2> pair{0x1235,0x1236};
    const auto discovery_for=[&](const Server& server){
        Discovery d;d.host=base.gateway.host;d.vin=std::string(vin);
        d.port=server.port();d.timeout_ms=1000;return d;
    };
    {
        // Closing an otherwise successful connection must not duplicate the
        // row or promote it as verified (historical Python inventory contract).
        Server server;auto d=discovery_for(server);
        std::jthread peer([&]{for(unsigned i=0;i<5;++i)server.respond(request,response);});
        StreamFixture first,second;first.close_error=true;second.ecu=pair[1];
        unsigned calls=0;
        const StreamFactory factory=[&](const Route&,std::uint16_t){
            return std::make_unique<FakeStream>(calls++==0?first:second);
        };
        const auto result=inventory_ecus(base,pair,d,factory,false);
        const auto& rows=result.at("targets").array();
        assert(calls==2&&rows.size()==2&&first.close_calls==1&&second.close_calls==1);
        assert(rows[0].at("ecu").string()=="1235"&&rows[0].at("status").string()=="unverified");
        assert(rows[1].at("ecu").string()=="1236"&&rows[1].at("status").string()=="vin_verified");
        assert(result.at("verified_count").unsigned_integer()==1);
        peer.join();
    }
    {
        // A stable but different F810 value is not evidence of OBDonUDS.
        // A negative UDS reply is not a routing refusal.
        const std::array<std::uint16_t,3> targets{0x1235,0x1236,0x1237};
        Server server;auto d=discovery_for(server);
        std::jthread peer([&]{for(unsigned i=0;i<7;++i)server.respond(request,response);});
        StreamFixture first,second,third;
        second.ecu=targets[1];second.protocol_value=2;
        third.ecu=targets[2];third.nrc=0x31;
        unsigned calls=0;
        const StreamFactory factory=[&](const Route& r,std::uint16_t){
            assert(r.ecu==targets[calls]);
            auto* f=calls==0?&first:calls==1?&second:&third;
            ++calls;return std::make_unique<FakeStream>(*f);
        };
        const auto result=inventory_ecus(base,targets,d,factory,true);
        const auto& rows=result.at("targets").array();
        assert(calls==3&&rows.size()==3);
        assert(result.at("identification").string()=="F802/F810");
        assert(result.at("verified_count").unsigned_integer()==2);
        assert(result.at("obd_on_uds_count").unsigned_integer()==1);
        assert(rows[0].at("obd_on_uds").boolean());
        assert(rows[1].at("protocol_value").unsigned_integer()==2&&!rows[1].at("obd_on_uds").boolean());
        assert(rows[2].at("status").string()=="unverified");
        assert(rows[2].at("reason").string()=="uds_negative_response");
        assert(rows[2].at("nrc").unsigned_integer()==0x31);
        assert(rows[2].at("requested_service").unsigned_integer()==0x22);
        assert(!rows[2].object().contains("obd_on_uds")&&!rows[2].object().contains("protocol_value"));
        for(const auto* f:{&first,&second,&third}){
            for(const auto& raw:f->sent){
                const auto p=decode(raw);
                if(p.header.kind==0x8001)
                    assert(p.body.size()==7&&p.body[4]==0x22&&
                        ((p.body[5]==0xf8&&p.body[6]==2)||(p.body[5]==0xf8&&p.body[6]==0x10)));
            }
            assert(f->closed);
        }
        peer.join();
    }
    {
        // Trace failure during actual TCP traffic is fatal and must never
        // be transformed into an ordinary unverified row and next ECU.
        Server server;auto d=discovery_for(server);
        std::jthread peer([&]{server.respond(request,response);});
        StreamFixture f;unsigned calls=0,progress=0;
        const StreamFactory factory=[&](const Route&,std::uint16_t){
            ++calls;return std::make_unique<FakeStream>(f);
        };
        bool failed=false;
        try{
            (void)inventory_ecus(base,pair,d,factory,false,
                [&](auto target,auto,auto transport,auto,View){
                    assert(target==pair[0]);
                    if(transport=="TCP")throw std::runtime_error("trace output unavailable");
                },[&](const auto&,auto){++progress;});
        }catch(const InventoryTraceError&){failed=true;}
        assert(failed&&calls==1&&progress==0&&f.closed);
        peer.join();
    }
    {
        // An output callback failure after revalidation is fatal as well.
        Server server;auto d=discovery_for(server);
        std::jthread peer([&]{server.respond(request,response);server.respond(request,response);});
        StreamFixture f;unsigned calls=0,progress=0;
        const StreamFactory factory=[&](const Route&,std::uint16_t){
            ++calls;return std::make_unique<FakeStream>(f);
        };
        bool failed=false;
        try{
            (void)inventory_ecus(base,pair,d,factory,false,{},
                [&](const auto& rows,auto total){
                    assert(rows.size()==1&&total==2&&f.closed);
                    ++progress;throw std::runtime_error("progress output unavailable");
                });
        }catch(const std::runtime_error& e){failed=std::string_view(e.what())=="progress output unavailable";}
        assert(failed&&calls==1&&progress==1);
        peer.join();
    }
}

class TcpServer {
    int fd_;
    std::uint16_t port_{};
    static void exact(int fd,std::span<std::uint8_t> data){
        while(!data.empty()){
            pollfd p{fd,POLLIN,0};assert(poll(&p,1,1500)==1&&(p.revents&POLLIN));
            const auto n=recv(fd,data.data(),data.size(),0);
            assert(n>0&&static_cast<std::size_t>(n)<=data.size());data=data.subspan(static_cast<std::size_t>(n));
        }
    }
    static void send_bytes(int fd,View data){
        // Fragment the header deliberately to exercise exact stream framing.
        while(!data.empty()){
            const auto n=send(fd,data.data(),std::min(data.size(),std::size_t{3}),MSG_NOSIGNAL);
            assert(n>0);data=data.subspan(static_cast<std::size_t>(n));
        }
    }
    static Bytes next(int fd){
        Bytes raw(8);exact(fd,raw);const auto h=header(raw);
        assert(h.length<=4096);raw.resize(8+h.length);exact(fd,std::span<std::uint8_t>(raw).subspan(8));return raw;
    }
public:
    explicit TcpServer(std::uint16_t requested_port=0):fd_(socket(AF_INET,SOCK_STREAM|SOCK_CLOEXEC,0)){
        assert(fd_>=0);sockaddr_in local{};local.sin_family=AF_INET;
        local.sin_addr.s_addr=htonl(INADDR_LOOPBACK);local.sin_port=htons(requested_port);
        assert(bind(fd_,reinterpret_cast<const sockaddr*>(&local),sizeof(local))==0);
        socklen_t len=sizeof(local);assert(getsockname(fd_,reinterpret_cast<sockaddr*>(&local),&len)==0);
        port_=ntohs(local.sin_port);assert(port_&&listen(fd_,1)==0);
    }
    ~TcpServer(){close(fd_);}
    std::uint16_t port()const{return port_;}
    bool pending()const{pollfd p{fd_,POLLIN,0};return poll(&p,1,50)>0&&(p.revents&POLLIN);}
    using Exchange=std::pair<Bytes,Bytes>;
    void serve(const std::vector<Exchange>& exchanges,bool nack=false){
        pollfd p{fd_,POLLIN,0};assert(poll(&p,1,1500)==1&&(p.revents&POLLIN));
        const int client=accept4(fd_,nullptr,nullptr,SOCK_CLOEXEC);assert(client>=0);
        auto raw=next(client);auto packet=decode(raw);
        assert(packet.header.kind==5&&packet.body.size()==7);
        send_bytes(client,encode(2,6,Bytes{0x0e,0,0x12,0x34,0x10,0,0,0,0}));
        for(std::size_t index=0;index<exchanges.size();++index){
            const auto& [request,response]=exchanges[index];
            raw=next(client);packet=decode(raw);
            assert(packet.header.kind==0x8001&&packet.body.size()==request.size()+4);
            assert(packet.body[0]==0x0e&&packet.body[1]==0&&packet.body[2]==0x12&&packet.body[3]==0x35);
            assert(Bytes(packet.body.begin()+4,packet.body.end())==request);
            const bool refused=nack&&index+1==exchanges.size();
            send_bytes(client,encode(2,refused?0x8003:0x8002,
                Bytes{0x12,0x35,0x0e,0,static_cast<std::uint8_t>(refused?6:0)}));
            if(!refused){
                Bytes reply{0x12,0x35,0x0e,0};
                reply.insert(reply.end(),response.begin(),response.end());
                send_bytes(client,encode(2,0x8001,reply));
            }
        }
        // No extra request or retry may arrive after the scripted response.
        pollfd done{client,POLLIN,0};assert(poll(&done,1,1500)==1);
        unsigned char byte{};assert(recv(client,&byte,1,0)==0);
        assert(close(client)==0);
    }
    void serve(){
        Bytes reply{0x62,0xf1,0x90};reply.insert(reply.end(),vin.begin(),vin.end());
        serve({{Bytes{0x22,0xf1,0x90},reply}});
    }
};
void native_stream(){
    StreamOptions tcp;tcp.tls=false;
    const auto factory=prepare_stream(tcp);
    TcpServer server;
    std::jthread remote([&]{server.serve();});
    auto target=route();
    {
        Session session(target,factory(target,server.port()));
        assert(session.verify_vin(vin)==vin);
        session.finish();assert(session.closed());
    }
    remote.join();
    rejects([&]{auto wrong=target;wrong.tls=true;(void)factory(wrong,server.port());});
    rejects([&]{(void)factory(target,0);});
    rejects([&]{auto expired=target;expired.activation_deadline=std::chrono::steady_clock::now()-std::chrono::milliseconds(1);
        (void)factory(expired,server.port());});
    auto invalid=tcp;invalid.ca_file="/nonexistent-camarodiag-ca.pem";
    rejects([&]{(void)prepare_stream(invalid);});
    StreamOptions tls;tls.client_key="/nonexistent-camarodiag-key.pem";
    rejects([&]{(void)prepare_stream(tls);});
    tls.client_key.clear();tls.ca_file="/nonexistent-camarodiag-ca.pem";
    rejects([&]{(void)prepare_stream(tls);});
}
// Exercise the installed C++ console, not a mocked Python dispatcher.
void cli_trace_contract(const char* binary){
    namespace fs=std::filesystem;
    using V=cd::json::Value;
    struct Temp {
        fs::path root;
        Temp(){char name[]="/tmp/cd-doip-trace-XXXXXX";const auto* p=mkdtemp(name);assert(p);root=p;}
        ~Temp(){std::error_code ec;fs::remove_all(root,ec);}
    } temp;
    const auto load=[](const fs::path& p){
        std::ifstream in(p,std::ios::binary);assert(in);
        return std::string(std::istreambuf_iterator<char>(in),std::istreambuf_iterator<char>());
    };
    const auto lines=[](const fs::path& p){
        std::ifstream in(p);assert(in);std::vector<V> result;
        for(std::string row;std::getline(in,row);){
            const auto entry=cd::json::parse(row);
            const auto& timestamp=entry.at("utc").string();
            assert(timestamp.size()==32&&timestamp[19]=='.'&&timestamp.ends_with("+00:00"));
            assert(std::all_of(timestamp.begin()+20,timestamp.begin()+26,[](char ch){return ch>='0'&&ch<='9';}));
            assert(entry.at("host").string()=="127.0.0.1");
            result.push_back(entry);
        }
        assert(in.eof());return result;
    };
    const auto stdout_path=temp.root/"stdout",stderr_path=temp.root/"stderr";
    const auto invoke=[&](const fs::path& trace,const std::vector<std::string>& extra,std::string_view confirmation={},bool unicast=true){
        std::vector<std::string> args{binary,"doip","--timeout","1","--trace-file",trace.string()};
        if(unicast){args.emplace_back("--host");args.emplace_back("127.0.0.1");}
        args.insert(args.end(),extra.begin(),extra.end());
        std::vector<char*> argv;for(auto& arg:args)argv.push_back(arg.data());argv.push_back(nullptr);
        int master=-1,slave=-1;
        if(!confirmation.empty()){
            master=posix_openpt(O_RDWR|O_NOCTTY|O_CLOEXEC);assert(master>=0);
            assert(grantpt(master)==0&&unlockpt(master)==0);
            const auto* name=ptsname(master);assert(name);
            slave=open(name,O_RDWR|O_NOCTTY|O_CLOEXEC);assert(slave>=0);
            assert(write(master,confirmation.data(),confirmation.size())==static_cast<ssize_t>(confirmation.size()));
        }
        const auto child=fork();assert(child>=0);
        if(child==0){
            const auto out=open(stdout_path.c_str(),O_WRONLY|O_CREAT|O_TRUNC,0600);
            const auto err=open(stderr_path.c_str(),O_WRONLY|O_CREAT|O_TRUNC,0600);
            if(out<0||err<0||dup2(out,STDOUT_FILENO)<0||dup2(err,STDERR_FILENO)<0)_exit(126);
            if(slave>=0){if(dup2(slave,STDIN_FILENO)<0)_exit(126);close(slave);close(master);}
            close(out);close(err);execv(binary,argv.data());_exit(127);
        }
        if(slave>=0)close(slave);
        int status=0;assert(waitpid(child,&status,0)==child&&WIFEXITED(status));
        if(master>=0)close(master);
        return WEXITSTATUS(status);
    };
    // Real passive scoped IPv6 discovery, isolated on the loopback interface.
    // No interface configuration, multicast transmission or vehicle traffic.
    {
        const auto index=if_nametoindex("lo");assert(index>0);
        const auto ipv6_trace=temp.root/"ipv6-listen.jsonl";
        assert(invoke(ipv6_trace,{"--listen-ipv6-ifindex",std::to_string(index),"discover"},{},false)==0);
        const auto report=cd::json::parse(load(stdout_path));
        assert(!report.at("ecu_authenticated").boolean()&&!report.at("physical_qualification").boolean());
        assert(report.at("gateways").array().empty()&&load(ipv6_trace).empty());
        assert(load(stderr_path).empty());
    }
    // The product CLI uses the assigned DoIP port; the peer is loopback
    // only, and all file paths are private fixture destinations.
    Server udp(13400);
    const auto trace=temp.root/"trace.jsonl";
    const auto query=discovery_request(),reply=identity();
    {
        std::jthread remote([&]{udp.respond(query,reply);});
        assert(invoke(trace,{"discover"})==0);remote.join();
    }
    const auto original=load(trace);
    const auto rows=lines(trace);
    assert(rows.size()==2&&rows[0].at("direction").string()=="TX"&&rows[1].at("direction").string()=="RX");
    assert(rows[0].at("transport").string()=="UDP"&&rows[1].at("transport").string()=="UDP");
    assert(rows[0].at("pdu").string()==hex(query)&&rows[1].at("pdu").string()==hex(reply));
    assert(!rows[0].object().contains("inventory_target")&&!rows[1].object().contains("inventory_target"));
    assert(cd::json::parse(load(stdout_path)).at("gateway").at("host").string()=="127.0.0.1");
    assert(load(stderr_path).empty());
    struct stat mode{};assert(stat(trace.c_str(),&mode)==0&&(mode.st_mode&0777)==0600);
    assert(invoke(trace,{"discover"})==2&&!udp.pending()&&load(trace)==original);
    const auto link=temp.root/"link.jsonl";fs::create_symlink(trace,link);
    assert(invoke(link,{"discover"})==2&&!udp.pending()&&fs::is_symlink(link)&&load(trace)==original);
    const auto partial=temp.root/"partial.jsonl";
    {
        std::jthread remote([&]{udp.receive(query,std::nullopt);});
        assert(invoke(partial,{"discover"})==2);remote.join();
    }
    const auto prefix=lines(partial);
    assert(prefix.size()==1&&prefix[0].at("direction").string()=="TX"&&prefix[0].at("pdu").string()==hex(query));
    assert(load(stdout_path).empty()&&!udp.pending());
    const auto saved=temp.root/"partial.saved";fs::rename(partial,saved);
    assert(load(saved).size()>0&&!fs::exists(partial));
    // A complete physical-scope inventory on a synthetic TCP peer must
    // attribute only target traffic, even without the stderr trace flag.
    const auto inventory_path=temp.root/"inventory.jsonl";
    {
        TcpServer tcp(13400);
        const auto selected=discovery_request(std::string(vin));
        std::jthread datagrams([&]{for(unsigned i=0;i<5;++i)udp.respond(selected,reply);});
        std::jthread stream([&]{tcp.serve();});
        assert(invoke(inventory_path,{"--vin",std::string(vin),"--tester","0E00","--tcp",
            "ecu-inventory","--ecus","1235"})==0);
        datagrams.join();stream.join();
    }
    const auto inventory_rows=lines(inventory_path);
    unsigned attributed_tcp=0,attributed_udp=0,global_udp=0;
    for(const auto& row:inventory_rows){
        const auto transport=row.at("transport").string();
        if(row.object().contains("inventory_target")){
            assert(row.at("inventory_target").string()=="1235");
            if(transport=="TCP")++attributed_tcp;
            else {assert(transport=="UDP");++attributed_udp;}
        }else{assert(transport=="UDP");++global_udp;}
    }
    assert(attributed_tcp>=4&&attributed_udp==4&&global_udp==6);
    assert(cd::json::parse(load(stdout_path)).at("verified_count").unsigned_integer()==1);
    assert(load(stderr_path).find("\"inventory_progress\"")!=std::string::npos);
    assert(load(stderr_path).find("\"direction\"")==std::string::npos);
    // Validate the actual console's argument rejection before creating a
    // trace or transmitting any discovery packet. No TLS credentials exist.
    const std::vector<std::string> scope{"--vin",std::string(vin),"--tester","0E00","--ecu","1235"};
    const auto args=[&](std::initializer_list<std::string> suffix){
        auto result=scope;result.insert(result.end(),suffix);return result;
    };
    const std::vector<std::vector<std::string>> invalid{
        {"--host=127.0.0.2","discover"},{"--hos","127.0.0.1","discover"},
        args({"--tcp","--p2-ms","0","vin"}),args({"--tcp","--p2-ms","900","--p2-star-ms","800","vin"}),
        args({"--tcp","--p2-star-ms","1001","vin"}),args({"--tcp","--routing-oem-data","0102","vin"}),
        {"--routing-activation-type","E0","discover"},args({"--tcp","--routing-activation-type","100","vin"}),

        {"--listen-ipv6-ifindex","3","discover"},{"--multicast-ipv6-ifindex","3","discover"},
        {"--tcp","discover"},{"--tester","0E00","status"},
        args({"did","--di","F190"}),args({"did","--did","F190","--did=F187"}),
        args({"--ca-file",(temp.root/"missing.pem").string(),"vin"}),
        args({"--tcp","stored-records"}),args({"--tcp","dtcs","--mask","100"}),
        args({"--tcp","count","--mask","-1"}),args({"--tcp","dtcs","--mask","true"}),
        {"--vin",std::string(vin),"--tester","0E00","--tcp","ecu-inventory","--ecus","1235,1235"},
        {"--vin",std::string(vin),"--tester","0E00","--tcp","ecu-inventory","--ecus","1235-1236"}
    };
    const auto rejected_trace=temp.root/"rejected.jsonl";
    for(const auto& flags:invalid){
        assert(invoke(rejected_trace,flags)==2&&load(stdout_path).empty());
        assert(!fs::exists(rejected_trace)&&!udp.pending());
    }
    // Gateway drift between UDP discovery and routing must never open TCP.
    for(const auto& action:std::vector<std::vector<std::string>>{{"vin"},{"did","--did","F190"},{"permanent-dtcs"}}){
        TcpServer tcp(13400); // No server accept: a TCP attempt would fail this test.
        auto changed_gateway=reply;changed_gateway[27]^=1;
        const auto selected=discovery_request(std::string(vin));
        std::jthread datagrams([&]{udp.respond(selected,reply);udp.respond(selected,changed_gateway);});
        auto flags=scope;flags.emplace_back("--tcp");flags.insert(flags.end(),action.begin(),action.end());
        static unsigned drift_index=0;
        assert(invoke(temp.root/("route-drift-"+std::to_string(++drift_index)+".jsonl"),flags)==2);
        datagrams.join();assert(!udp.pending()&&!tcp.pending()&&load(stdout_path).empty());
    }
    // Exact wire requests for the former mocked CLI contracts.
    Bytes vin_reply{0x62,0xf1,0x90};vin_reply.insert(vin_reply.end(),vin.begin(),vin.end());
    const TcpServer::Exchange check{{0x22,0xf1,0x90},vin_reply};
    const auto run=[&](std::string name,const std::vector<std::string>& flags,
                       const std::vector<TcpServer::Exchange>& exchanges,int expected,bool nack=false){
        TcpServer tcp(13400);
        const auto selected=discovery_request(std::string(vin));
        std::jthread datagrams([&]{for(unsigned i=0;i<2;++i)udp.respond(selected,reply);});
        std::jthread stream([&]{tcp.serve(exchanges,nack);});
        assert(invoke(temp.root/(name+".jsonl"),flags)==expected);
        datagrams.join();stream.join();
        assert(!udp.pending());
    };
    run("permanent",args({"--tcp","permanent-dtcs"}),
        {check,{{0x19,0x15},{0x59,0x15,0x08}},check},0);
    const auto permanent=cd::json::parse(load(stdout_path));
    assert(permanent.at("kind").string()=="permanent-dtcs"&&permanent.at("service_protocol").string()=="UDS");
    assert(permanent.at("records").array().empty()&&permanent.at("availability_mask").unsigned_integer()==8);
    run("stored",args({"--tcp","stored-records","--did-lengths","F40D:1"}),
        {check,{{0x19,5,0xff},{0x59,5,1,1,2,3,8,1,0xf4,0x0d,42}},check},0);
    assert(cd::json::parse(load(stdout_path)).at("records").array().size()==1);
    for(bool nack:{false,true}){
        run(nack?"refusal":"nrc",args({"--tcp","did","--did","F190"}),
            {{{0x22,0xf1,0x90},{0x7f,0x22,0x31}}},2,nack);
        assert(load(stdout_path).empty());
        const auto err=load(stderr_path);
        const auto failure=cd::json::parse(err.substr(0,err.find('\n'))).at("diagnostic_error");
        assert(!failure.at("complete").boolean());
        assert(failure.at("reason").string()==(nack?"diagnostic_nack":"uds_negative_response"));
        assert(failure.at("failure_code").unsigned_integer()==(nack?6u:0x31u));
    }
    const TcpServer::Exchange sample{{0x22,0xf4,0x0d},{0x62,0xf4,0x0d,42}};
    auto changed=check;changed.second.back()='7';
    for(bool drift:{false,true}){
        run(drift?"monitor-drift":"monitor",args({"--tcp","monitor","--did","F40D","--samples","2","--interval","0.25"}),
            {check,sample,check,sample,drift?changed:check},drift?2:0);
        std::istringstream events(load(stderr_path));std::string line;unsigned count=0,summaries=0;
        while(std::getline(events,line)){
            if(!line.starts_with("{"))continue;
            const auto event=cd::json::parse(line);
            if(const auto* row=event.find("partial_sample")){
                assert(row->at("index").unsigned_integer()==++count&&row->at("vin").string()==vin);
                assert(row->at("ecu").unsigned_integer()==0x1235&&row->at("tester").unsigned_integer()==0x0e00);
                assert(row->at("gateway_logical_address").unsigned_integer()==0x1234&&row->at("transport").string()=="TCP");
                assert(row->at("data").string()=="2A");
            }
            if(const auto* row=event.find("monitor_summary")){
                ++summaries;assert(!row->at("capture_complete").boolean()&&row->at("verified_samples").unsigned_integer()==1);
            }
        }
        assert(count==(drift?1u:2u)&&summaries==(drift?1u:0u));
        if(drift)assert(load(stdout_path).empty());
        else{
            const auto result=cd::json::parse(load(stdout_path));
            assert(result.at("capture_complete").boolean()&&result.at("verified_samples").unsigned_integer()==2);
        }
    }
    Bytes obd_vin{0x62,0xf8,2};obd_vin.insert(obd_vin.end(),vin.begin(),vin.end());
    const TcpServer::Exchange obd_check{{0x22,0xf8,2},obd_vin},obd_protocol{{0x22,0xf8,0x10},{0x62,0xf8,0x10,1}};
    const TcpServer::Exchange multi_sample{{0x22,0xf4,0x0d,0xf4,0x0e},{0x62,0xf4,0x0d,42,0xf4,0x0e,17}};
    auto changed_protocol=obd_protocol;changed_protocol.second.back()=2;
    for(bool drift:{false,true}){
        run(drift?"obd-monitor-drift":"obd-monitor",args({"--tcp","obd-monitor-dids","--layout","F40D:1,F40E:1","--samples","2","--interval","0.25"}),
            {obd_check,obd_protocol,multi_sample,obd_check,obd_protocol,multi_sample,obd_check,
             drift?changed_protocol:obd_protocol},drift?2:0);
        std::istringstream events(load(stderr_path));std::string line;unsigned count=0,summaries=0;
        while(std::getline(events,line)){
            if(!line.starts_with("{"))continue;
            const auto event=cd::json::parse(line);
            if(const auto* row=event.find("partial_sample")){
                assert(row->at("index").unsigned_integer()==++count&&row->at("vin").string()==vin);
                assert(row->at("service_protocol").string()=="OBDonUDS");
                assert(row->at("dids").array().size()==2&&row->at("dids").array()[0].at("data").string()=="2A");
                assert(row->at("dids").array()[1].at("data").string()=="11");
            }
            if(const auto* row=event.find("monitor_summary")){
                ++summaries;assert(!row->at("capture_complete").boolean()&&row->at("verified_samples").unsigned_integer()==1);
            }
        }
        assert(count==(drift?1u:2u)&&summaries==(drift?1u:0u));
        if(drift)assert(load(stdout_path).empty());
        else assert(cd::json::parse(load(stdout_path)).at("capture_complete").boolean());
    }
    // A trace path cannot reserve the backup itself or an input profile.
    const auto profile=temp.root/"profile.json",archive=temp.root/"backup.zip";
    const auto profile_text=R"({"vin":"1G1FA1RXXR0123456","gateway":"1234","tester":"0e80","ecu":"1235","identityDid":"1235","identityHex":"a1b2","startAddress":"100","lengthBytes":4,"blockSize":2,"region":"CALIBRATION"})";
    {std::ofstream out(profile);out<<profile_text;assert(out);}
    assert(invoke(archive,{"backup","--profile",profile.string(),"--output",archive.string()})==2);
    assert(!fs::exists(archive)&&!udp.pending());
    assert(load(stderr_path).find("Trace aliases profile, backup or TLS credential")!=std::string::npos);
    assert(invoke(profile,{"backup","--profile",profile.string(),"--output",archive.string()})==2);
    assert(load(profile)==profile_text&&!fs::exists(archive)&&!udp.pending());
    // Exercise the real console dispatcher with a stream whose retirement
    // fails. Only the transport is injected; parsing, discovery, publication,
    // error summaries and archive verification are the production code.
    const auto invoke_injected=[&](const std::vector<std::string>& extra,
        const cd::doip::detail::PrepareStream& prepare,std::string_view confirmation={}){
        std::vector<std::string> arguments{"camarodiag-native","doip","--host","127.0.0.1","--timeout","1"};
        arguments.insert(arguments.end(),extra.begin(),extra.end());
        std::vector<char*> argv;for(auto& arg:arguments)argv.push_back(arg.data());argv.push_back(nullptr);
        assert(fflush(stdout)==0&&fflush(stderr)==0);
        const auto saved_out=dup(STDOUT_FILENO),saved_err=dup(STDERR_FILENO),saved_in=dup(STDIN_FILENO);
        const auto out=open(stdout_path.c_str(),O_WRONLY|O_CREAT|O_TRUNC,0600),
            err=open(stderr_path.c_str(),O_WRONLY|O_CREAT|O_TRUNC,0600);
        assert(saved_out>=0&&saved_err>=0&&saved_in>=0&&out>=0&&err>=0);
        assert(dup2(out,STDOUT_FILENO)>=0&&dup2(err,STDERR_FILENO)>=0);close(out);close(err);
        int master=-1,slave=-1;
        if(!confirmation.empty()){
            master=posix_openpt(O_RDWR|O_NOCTTY|O_CLOEXEC);assert(master>=0);
            assert(grantpt(master)==0&&unlockpt(master)==0);
            slave=open(ptsname(master),O_RDWR|O_NOCTTY|O_CLOEXEC);assert(slave>=0);
            assert(dup2(slave,STDIN_FILENO)>=0);
            assert(write(master,confirmation.data(),confirmation.size())==static_cast<ssize_t>(confirmation.size()));
        }
        const int status=cd::doip::detail::run_discovery_cli(static_cast<int>(arguments.size()),argv.data(),prepare);
        assert(fflush(stdout)==0&&fflush(stderr)==0);
        assert(dup2(saved_out,STDOUT_FILENO)>=0&&dup2(saved_err,STDERR_FILENO)>=0&&dup2(saved_in,STDIN_FILENO)>=0);
        close(saved_out);close(saved_err);close(saved_in);if(slave>=0)close(slave);if(master>=0)close(master);
        return status;
    };
    const auto error_events=[&](std::string_view name){
        std::istringstream input(load(stderr_path));std::vector<V> events;
        for(std::string line;std::getline(input,line);){
            if(!line.starts_with("{"))continue;
            const auto row=cd::json::parse(line);
            if(const auto* value=row.find(name))events.push_back(*value);
        }
        return events;
    };
    for(bool obd:{false,true}){
        StreamFixture f;f.close_error=true;
        const auto selected=discovery_request(std::string(vin));
        std::jthread peer([&]{udp.respond(selected,reply);udp.respond(selected,reply);});
        const auto prepare=[&](const StreamOptions& options)->StreamFactory{
            assert(!options.tls);
            return [&](const Route& target,std::uint16_t port){
                assert(!target.tls&&port==13400);return std::make_unique<FakeStream>(f);
            };
        };
        auto flags=obd?args({"--tcp","obd-monitor-dids","--layout","F40D:1,F40E:1","--samples","2","--interval","0.25"}):
            args({"--tcp","monitor","--did","F40D","--samples","2","--interval","0.25"});
        assert(invoke_injected(flags,prepare)==2);
        peer.join();assert(f.closed&&f.close_calls==1&&!udp.pending()&&load(stdout_path).empty());
        const auto samples=error_events("partial_sample"),summaries=error_events("monitor_summary");
        assert(samples.size()==2&&summaries.size()==1);
        assert(!summaries[0].at("capture_complete").boolean()&&summaries[0].at("verified_samples").unsigned_integer()==2);
        assert(samples[0].at("vin").string()==vin&&samples[0].at("transport").string()=="TCP");
    }
    {
        StreamFixture f;f.close_error=true;const auto selected=discovery_request(std::string(vin));
        std::jthread peer([&]{for(unsigned i=0;i<3;++i)udp.respond(selected,reply);});
        const auto prepare=[&](const StreamOptions&)->StreamFactory{
            return [&](const Route&,std::uint16_t){return std::make_unique<FakeStream>(f);};
        };
        assert(invoke_injected(args({"--tcp","sequence","--commands","22F40D;22F40C"}),prepare,"OK\nYES\n")==2);
        peer.join();assert(f.closed&&f.close_calls==1&&!udp.pending()&&load(stdout_path).empty());
        const auto progress=error_events("sequence_progress"),summary=error_events("sequence_summary");
        assert(progress.size()==2&&summary.size()==1&&!summary[0].at("sequence_complete").boolean());
        assert(summary[0].at("commands_completed").unsigned_integer()==2);
    }
    {
        StreamFixture first,second;second.ecu=0x1236;second.nrc=0x31;
        const auto selected=discovery_request(std::string(vin));
        std::jthread peer([&]{for(unsigned i=0;i<7;++i)udp.respond(selected,reply);});
        unsigned calls=0;
        const auto prepare=[&](const StreamOptions& options)->StreamFactory{
            assert(options.tls); // no --tcp: secure default is retained
            return [&](const Route& target,std::uint16_t port){
                assert(target.tls&&port==3496&&target.ecu==(calls==0?0x1235:0x1236));
                return std::make_unique<FakeStream>(calls++==0?first:second);
            };
        };
        assert(invoke_injected({"--vin",std::string(vin),"--tester","0E00","obd-ecu-inventory","--ecus","1235,1236"},prepare)==0);
        peer.join();assert(calls==2&&first.closed&&second.closed&&!udp.pending());
        const auto report=cd::json::parse(load(stdout_path));
        assert(report.at("identification").string()=="F802/F810"&&report.at("verified_count").unsigned_integer()==1);
        assert(report.at("obd_on_uds_count").unsigned_integer()==1&&report.at("complete").boolean());
        const auto progress=error_events("inventory_progress");
        assert(progress.size()==2);
        for(unsigned i=0;i<2;++i){
            assert(!progress[i].at("complete").boolean()&&progress[i].at("targets_completed").unsigned_integer()==i+1);
            assert(progress[i].at("requested_targets").unsigned_integer()==2&&progress[i].at("transport").string()=="TLS");
        }
        assert(progress[1].at("targets").array()[1].at("nrc").unsigned_integer()==0x31);
    }
    {
        StreamFixture f;f.dtc_reply=fixture_hex("59170208");
        const auto selected=discovery_request(std::string(vin));
        std::jthread peer([&]{udp.respond(selected,reply);udp.respond(selected,reply);});
        const auto prepare=[&](const StreamOptions& options)->StreamFactory{
            assert(options.tls);return [&](const Route& target,std::uint16_t port){
                assert(target.tls&&port==3496);return std::make_unique<FakeStream>(f);
            };
        };
        assert(invoke_injected(args({"memory-dtcs","--memory","02","--mask","08"}),prepare)==0);
        peer.join();assert(f.closed&&f.dtc_reads==1);
        assert(cd::json::parse(load(stdout_path)).at("memory").unsigned_integer()==2);
        bool sent=false;for(const auto& raw:f.sent){
            const auto p=decode(raw);if(p.header.kind==0x8001&&p.body[4]==0x19){
                assert(hex(p.body.subspan(4))=="19170802");sent=true;
            }
        }
        assert(sent&&!udp.pending());
    }
    {
        // UDS inventory with one verified target and one negative reply.
        StreamFixture first,second;second.ecu=0x1236;second.nrc=0x31;
        const auto selected=discovery_request(std::string(vin));
        std::jthread peer([&]{for(unsigned i=0;i<7;++i)udp.respond(selected,reply);});
        unsigned calls=0;
        const auto prepare=[&](const StreamOptions& options)->StreamFactory{
            assert(options.tls);
            return [&](const Route& target,std::uint16_t port){
                assert(target.tls&&port==3496&&target.ecu==(calls==0?0x1235:0x1236));
                return std::make_unique<FakeStream>(calls++==0?first:second);
            };
        };
        assert(invoke_injected({"--vin",std::string(vin),"--tester","0E00","ecu-inventory","--ecus","1235,1236"},prepare)==0);
        peer.join();assert(calls==2&&first.closed&&second.closed&&!udp.pending());
        const auto report=cd::json::parse(load(stdout_path));
        assert(report.at("identification").string()=="F190"&&report.at("verified_count").unsigned_integer()==1);
        assert(report.at("targets").array()[0].at("status").string()=="vin_verified");
        assert(report.at("targets").array()[1].at("status").string()=="unverified");
        assert(report.at("targets").array()[1].at("nrc").unsigned_integer()==0x31);
    }
    {
        StreamFixture f;f.dtc_reply=fixture_hex("59160101020308AABB01020400CCDD");
        const auto selected=discovery_request(std::string(vin));
        std::jthread peer([&]{udp.respond(selected,reply);udp.respond(selected,reply);});
        const auto prepare=[&](const StreamOptions& options)->StreamFactory{
            assert(options.tls);return [&](const Route& target,std::uint16_t port){
                assert(target.tls&&port==3496);return std::make_unique<FakeStream>(f);
            };
        };
        assert(invoke_injected(args({"extended-record-data","--record","01","--size","2"}),prepare)==0);
        peer.join();assert(f.closed&&f.dtc_reads==1);
        const auto report=cd::json::parse(load(stdout_path));
        assert(report.at("records").array()[1].at("data").string()=="CCDD");
        bool sent=false;for(const auto& raw:f.sent){
            const auto p=decode(raw);if(p.header.kind==0x8001&&p.body[4]==0x19){
                assert(hex(p.body.subspan(4))=="191601");sent=true;
            }
        }
        assert(sent&&!udp.pending());
    }
    // The real console requires two confirmations on a terminal, not
    // piped input. Exercise read-only command sequences on loopback only.
    const auto sequence_args=args({"--tcp","sequence","--commands","22F40D;22F40C"});
    const TcpServer::Exchange second_did{{0x22,0xf4,0x0c},{0x62,0xf4,0x0c,17}};
    for(unsigned outcome:{0u,1u,2u,3u,4u}){
        TcpServer tcp(13400);
        const auto selected=discovery_request(std::string(vin));
        auto changed_gateway=reply;changed_gateway[27]^=1;
        std::jthread datagrams([&]{
            udp.respond(selected,reply);udp.respond(selected,reply);
            if(outcome==4)return; // user refused before opening a stream
            udp.respond(selected,outcome==3?changed_gateway:reply);
            if(outcome==0||outcome==2)udp.respond(selected,outcome==2?changed_gateway:reply);
        });
        std::optional<std::jthread> stream;
        if(outcome<3)stream.emplace([&]{
            tcp.serve({check,sample,outcome==1?TcpServer::Exchange{second_did.first,Bytes{0x7f,0x22,0x31}}:second_did});
        });
        assert(invoke(temp.root/("sequence-"+std::to_string(outcome)+".jsonl"),sequence_args,
            outcome==4?"OK\nNO\n":"OK\nYES\n")==((outcome==0||outcome==4)?0:2));
        datagrams.join();if(stream)stream->join();
        assert(!tcp.pending()&&!udp.pending());
        std::istringstream events(load(stderr_path));std::string line;unsigned count=0,summaries=0;
        while(std::getline(events,line)){
            if(!line.starts_with("{"))continue;
            const auto event=cd::json::parse(line);
            if(const auto* row=event.find("sequence_progress")){
                assert(row->at("index").unsigned_integer()==++count&&row->at("commands_completed").unsigned_integer()==count);
                assert(row->at("partial").boolean()&&!row->at("complete").boolean());
                assert(row->at("vin").string()==vin&&row->at("tester").unsigned_integer()==0x0e00);
                assert(row->at("ecu").unsigned_integer()==0x1235&&row->at("requested_commands").unsigned_integer()==2);
            }
            if(const auto* row=event.find("sequence_summary")){
                ++summaries;
                assert(!row->at("sequence_complete").boolean()&&!row->at("complete").boolean());
                assert(row->at("commands_completed").unsigned_integer()==(outcome==1?1u:2u));
            }
        }
        assert(count==(outcome==1?1u:outcome<3?2u:0u));
        assert(summaries==((outcome==1||outcome==2)?1u:0u));
        if(outcome==0){
            const auto report=cd::json::parse(load(stdout_path));
            assert(report.at("sequence_complete").boolean()&&report.at("commands_completed").unsigned_integer()==2);
            assert(report.at("responses").array()[1].string()=="62F40C11");
        }else if(outcome==4){
            const auto report=cd::json::parse(load(stdout_path));
            assert(report.at("cancelled").boolean()&&report.at("commands_sent").unsigned_integer()==0);
        }else assert(load(stdout_path).empty());
    }
    // Publish only after two equal captures, clean retirement and final
    // gateway verification. All memory bytes here are synthetic fixtures.
    const auto capture_profile=temp.root/"capture-profile.json";
    {std::ofstream out(capture_profile);out<<R"({"vin":"1G1FA1RXXR0123456","gateway":"1234","tester":"0e00","ecu":"1235","identityDid":"F187","identityHex":"2A","startAddress":"100","lengthBytes":4,"blockSize":2,"region":"CALIBRATION"})";assert(out);}
    {
        StreamFixture f;f.close_error=true;const auto selected=discovery_request(std::string(vin));
        const auto destination=temp.root/"close-failed.zip";
        std::jthread peer([&]{udp.respond(selected,reply);udp.respond(selected,reply);});
        const auto prepare=[&](const StreamOptions&)->StreamFactory{
            return [&](const Route&,std::uint16_t){return std::make_unique<FakeStream>(f);};
        };
        assert(invoke_injected({"--tcp","backup","--profile",capture_profile.string(),"--output",destination.string()},prepare)==2);
        peer.join();assert(f.memory_reads==4&&f.closed&&f.close_calls==1);
        assert(!fs::exists(destination)&&!udp.pending()&&load(stdout_path).empty());
    }
    const TcpServer::Exchange identity_check{{0x22,0xf1,0x87},{0x62,0xf1,0x87,42}},
        first_block{{0x23,0x14,0,0,1,0,2},{0x63,0x41,0x42}},
        second_block{{0x23,0x14,0,0,1,2,2},{0x63,0x43,0x44}};
    const std::vector<TcpServer::Exchange> capture_script{
        check,identity_check,first_block,second_block,check,identity_check,
        check,identity_check,first_block,second_block,check,identity_check,check,identity_check};
    for(bool drift:{false,true}){
        const auto dest=temp.root/(drift?"drift.zip":"complete.zip");
        TcpServer tcp(13400);
        auto changed_gateway=reply;changed_gateway[33]^=1;
        const auto selected=discovery_request(std::string(vin));
        std::jthread datagrams([&]{
            udp.respond(selected,reply);udp.respond(selected,reply);
            udp.respond(selected,drift?changed_gateway:reply);
        });
        std::jthread stream([&]{tcp.serve(capture_script);});
        assert(invoke(temp.root/(drift?"backup-drift.jsonl":"backup-complete.jsonl"),
            {"--tcp","backup","--profile",capture_profile.string(),"--output",dest.string()})==(drift?2:0));
        datagrams.join();stream.join();
        assert(!udp.pending()&&!tcp.pending()&&fs::exists(dest)==!drift);
        if(drift)assert(load(stdout_path).empty());
        else{
            const auto verified=cd::doip_archive::verify_archive(dest,capture_profile);
            assert(verified.at("archive_integrity_verified").boolean()&&!verified.at("physical_read_verified").boolean());
            assert(cd::json::parse(load(stdout_path)).at("archive_integrity_verified").boolean());
        }
    }

}
}
int main(int argc,char** argv){assert(argc<=2);framing();identification();layouts();records();loopback();discovery_scope();routed();native_stream();dtc_codecs();dtc_record_parity();verified_dtc_scope();did_and_wwh_parity();final_read_parity();dtc_and_monitor();inventory();capture_region();sequence_confirmation();final_transport_parity();final_deadline_and_idle_parity();session_timing_and_sequence_parity();session_retirement_and_isolation();inventory_callback_isolation();inventory_fatal_scope();inventory_historical_parity();if(argc==2)cli_trace_contract(argv[1]);}
