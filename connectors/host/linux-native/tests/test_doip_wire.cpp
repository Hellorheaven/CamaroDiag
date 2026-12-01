#include "doip_discovery.hpp"
#include <algorithm>
#include <arpa/inet.h>
#include <cassert>
#include <chrono>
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
    const auto bad=encode(2,0,Bytes{5});
    bool malformed=false;try{require_no_header_nack(decode(bad));}catch(const Refusal&){assert(false);}
    catch(const Error&){malformed=true;}assert(malformed);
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
    Server():fd_(socket(AF_INET,SOCK_DGRAM|SOCK_CLOEXEC,0)){
        assert(fd_>=0);sockaddr_in local{};local.sin_family=AF_INET;
        local.sin_addr.s_addr=htonl(INADDR_LOOPBACK);
        assert(bind(fd_,reinterpret_cast<const sockaddr*>(&local),sizeof(local))==0);
        socklen_t len=sizeof(local);assert(getsockname(fd_,reinterpret_cast<sockaddr*>(&local),&len)==0);
        port_=ntohs(local.sin_port);assert(port_);
    }
    ~Server(){close(fd_);}
    std::uint16_t port()const{return port_;}
    void respond(View expected,View reply){
        pollfd p{fd_,POLLIN,0};assert(poll(&p,1,1500)==1&&(p.revents&POLLIN));
        sockaddr_in peer{};socklen_t n=sizeof(peer);std::array<std::uint8_t,65536> buffer{};
        const auto got=recvfrom(fd_,buffer.data(),buffer.size(),0,reinterpret_cast<sockaddr*>(&peer),&n);
        assert(got>=0&&static_cast<std::size_t>(got)==expected.size());
        assert(std::equal(expected.begin(),expected.end(),buffer.begin()));
        assert(sendto(fd_,reply.data(),reply.size(),0,reinterpret_cast<const sockaddr*>(&peer),n)==static_cast<ssize_t>(reply.size()));
    }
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
}
int main(){framing();identification();layouts();records();loopback();}
