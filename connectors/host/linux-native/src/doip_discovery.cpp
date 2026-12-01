#include "doip_discovery.hpp"
#include <algorithm>
#include <arpa/inet.h>
#include <cerrno>
#include <charconv>
#include <chrono>
#include <cstring>
#include <net/if.h>
#include <poll.h>
#include <sys/socket.h>
#include <unistd.h>

namespace cd::doip {
namespace {
using Clock=std::chrono::steady_clock;
using Deadline=Clock::time_point;
void require(bool ok,const char* why){if(!ok)throw Error(why);}
struct Address {
    sockaddr_storage storage{};
    socklen_t length{};
    int family()const{return storage.ss_family;}
    const sockaddr* data()const{return reinterpret_cast<const sockaddr*>(&storage);}
    sockaddr* data(){return reinterpret_cast<sockaddr*>(&storage);}
    std::uint16_t port()const{
        return family()==AF_INET?ntohs(reinterpret_cast<const sockaddr_in*>(&storage)->sin_port):
            ntohs(reinterpret_cast<const sockaddr_in6*>(&storage)->sin6_port);
    }
    unsigned scope()const{return family()==AF_INET6?reinterpret_cast<const sockaddr_in6*>(&storage)->sin6_scope_id:0;}
    bool link_local()const{return family()==AF_INET6&&IN6_IS_ADDR_LINKLOCAL(&reinterpret_cast<const sockaddr_in6*>(&storage)->sin6_addr);}
    std::string name()const{
        char result[INET6_ADDRSTRLEN]{};
        const auto* ip=family()==AF_INET?static_cast<const void*>(&reinterpret_cast<const sockaddr_in*>(&storage)->sin_addr):
            static_cast<const void*>(&reinterpret_cast<const sockaddr_in6*>(&storage)->sin6_addr);
        require(inet_ntop(family(),ip,result,sizeof(result))!=nullptr,"Cannot format numeric DoIP endpoint");
        std::string s(result);
        if(scope())s+="%"+std::to_string(scope());
        return s;
    }
};
unsigned scope_index(std::string_view s){
    require(!s.empty()&&s.size()<IF_NAMESIZE,"Invalid IPv6 interface scope");
    unsigned n{};
    const auto [end,ec]=std::from_chars(s.data(),s.data()+s.size(),n);
    if(ec!=std::errc{}||end!=s.data()+s.size())n=if_nametoindex(std::string(s).c_str());
    require(n>0&&n<=0x7fffffffu,"Explicit positive IPv6 interface scope required");
    return n;
}
Address address(std::string_view s,std::uint16_t port,bool unicast){
    require(!s.empty()&&s.size()<=128&&s.find('\0')==s.npos,"Numeric IP required");
    Address result;
    if(s.find(':')==s.npos){
        sockaddr_in a{};a.sin_family=AF_INET;a.sin_port=htons(port);
        require(inet_pton(AF_INET,std::string(s).c_str(),&a.sin_addr)==1,"Numeric IPv4 required");
        const auto ip=ntohl(a.sin_addr.s_addr);
        if(unicast)require(ip!=0&&ip!=UINT32_MAX&&!IN_MULTICAST(ip),"Explicit unicast IP required");
        std::memcpy(&result.storage,&a,sizeof(a));result.length=sizeof(a);
    }else{
        sockaddr_in6 a{};a.sin6_family=AF_INET6;a.sin6_port=htons(port);
        const auto i=s.find('%');
        if(i!=s.npos){a.sin6_scope_id=scope_index(s.substr(i+1));s=s.substr(0,i);}
        require(inet_pton(AF_INET6,std::string(s).c_str(),&a.sin6_addr)==1,"Numeric IPv6 required");
        if(unicast)require(!IN6_IS_ADDR_UNSPECIFIED(&a.sin6_addr)&&!IN6_IS_ADDR_MULTICAST(&a.sin6_addr),"Explicit unicast IP required");
        require(!IN6_IS_ADDR_LINKLOCAL(&a.sin6_addr)||a.sin6_scope_id!=0,"Link-local IPv6 requires interface scope");
        std::memcpy(&result.storage,&a,sizeof(a));result.length=sizeof(a);
    }
    return result;
}
void active(const Discovery& d){if(d.current&&!d.current())throw Error("CANCELLED");}
void validate(const Discovery& d){
    require(d.timeout_ms>=100&&d.timeout_ms<=30000&&d.port!=0&&d.max_results>=1&&d.max_results<=32,"Invalid discovery timeout, port or result bound");
    (void)discovery_request(d.vin,d.eid);
    active(d);
}
class Socket {
    int fd_{-1};
public:
    explicit Socket(int family):fd_(socket(family,SOCK_DGRAM|SOCK_NONBLOCK|SOCK_CLOEXEC,0)){
        require(fd_>=0,"Cannot open DoIP UDP socket");
    }
    ~Socket(){if(fd_>=0)(void)close(fd_);}
    Socket(const Socket&)=delete;
    Socket& operator=(const Socket&)=delete;
    int get()const{return fd_;}
    void finish(){const auto fd=fd_;fd_=-1;require(close(fd)==0,"DoIP UDP close failed");}
    template<class T> void option(int level,int name,const T& value){
        require(setsockopt(fd_,level,name,&value,sizeof(value))==0,"DoIP UDP socket option failed");
    }
    void bind(const Address& a){require(::bind(fd_,a.data(),a.length)==0,"DoIP UDP bind failed");}
    void connect(const Address& a){require(::connect(fd_,a.data(),a.length)==0,"DoIP UDP connect failed");}
};
bool ready(const Socket& s,short events,Deadline end,const Discovery& d){
    for(;;){
        active(d);
        const auto left=std::chrono::duration_cast<std::chrono::milliseconds>(end-Clock::now()).count();
        if(left<=0)return false;
        pollfd p{s.get(),events,0};
        const auto n=poll(&p,1,static_cast<int>(std::min<std::int64_t>(left,100)));
        if(n<0&&errno==EINTR)continue;
        require(n>=0&&!(p.revents&(POLLERR|POLLHUP|POLLNVAL)),"DoIP UDP transport error");
        if(n>0&&(p.revents&events)){active(d);return Clock::now()<end;}
    }
}
void emit(const Discovery& d,std::string_view direction,std::string_view host,View raw){
    if(d.trace)d.trace(direction,"UDP",host,raw);
}
void send(const Socket& s,const Address* a,View raw,std::string_view host,Deadline end,const Discovery& d){
    for(;;){
        require(ready(s,POLLOUT,end,d),"DoIP UDP send deadline");
        const auto n=a?sendto(s.get(),raw.data(),raw.size(),0,a->data(),a->length):
            ::send(s.get(),raw.data(),raw.size(),0);
        if(n<0&&(errno==EINTR||errno==EAGAIN))continue;
        require(n>=0&&static_cast<std::size_t>(n)==raw.size(),"DoIP UDP datagram write failed");
        emit(d,"TX",host,raw);
        active(d);require(Clock::now()<end,"DoIP UDP send deadline");return;
    }
}
struct Datagram {Address peer;Bytes raw;};
std::optional<Datagram> receive(const Socket& s,Deadline end,const Discovery& d){
    std::array<std::uint8_t,65536> buffer{};
    while(ready(s,POLLIN,end,d)){
        Datagram found;
        found.peer.length=sizeof(found.peer.storage);
        const auto n=recvfrom(s.get(),buffer.data(),buffer.size(),MSG_TRUNC,found.peer.data(),&found.peer.length);
        if(n<0&&(errno==EINTR||errno==EAGAIN))continue;
        require(n>=0&&static_cast<std::size_t>(n)<=buffer.size(),"Truncated or failed UDP datagram");
        active(d);if(Clock::now()>=end)return {};
        require((found.peer.family()==AF_INET&&found.peer.length==sizeof(sockaddr_in))||
            (found.peer.family()==AF_INET6&&found.peer.length==sizeof(sockaddr_in6)),"Unexpected UDP peer address");
        found.raw.assign(buffer.begin(),buffer.begin()+n);
        return found;
    }
    return {};
}
Bytes udp(const Address& a,View raw,const Discovery& d){
    Socket s(a.family());s.connect(a);
    const auto end=Clock::now()+std::chrono::milliseconds(d.timeout_ms);
    const auto host=a.name();
    send(s,nullptr,raw,host,end,d);
    auto found=receive(s,end,d);
    require(found.has_value(),"DoIP UDP receive deadline");
    require(found->peer.port()==a.port()&&found->peer.name()==host,"Unexpected UDP source");
    emit(d,"RX",host,found->raw);
    active(d);require(Clock::now()<end,"DoIP UDP receive deadline");
    s.finish();return std::move(found->raw);
}
Gateway one(const Discovery& d){
    const auto a=address(d.host,d.port,true);
    const auto raw=udp(a,discovery_request(d.vin,d.eid),d);
    auto found=parse_identity(a.name(),raw,d.vin);
    require(!d.eid||found.eid==hex(*d.eid),"Announced EID differs from selected gateway");
    return found;
}
std::vector<Gateway> collect(const Discovery& d){
    using Mode=Discovery::Mode;
    const bool v6=d.mode==Mode::multicast_ipv6||d.mode==Mode::listen_ipv6;
    const bool passive=d.mode==Mode::listen_ipv4||d.mode==Mode::listen_ipv6;
    require(v6?d.interface_index>0&&d.interface_index<=0x7fffffffu:d.interface_index==0,"Invalid discovery interface scope");
    Socket s(v6?AF_INET6:AF_INET);
    Address dest{};
    if(v6){
        require(d.host.empty()&&d.listen_host=="0.0.0.0","IPv6 discovery requires an explicit interface only");
        s.option(IPPROTO_IPV6,IPV6_V6ONLY,1);
        s.bind(address("::",passive?d.port:0,false));
        dest=address("ff02::1%"+std::to_string(d.interface_index),d.port,false);
        if(passive){
            ipv6_mreq m{};m.ipv6mr_multiaddr=reinterpret_cast<const sockaddr_in6*>(&dest.storage)->sin6_addr;
            m.ipv6mr_interface=d.interface_index;s.option(IPPROTO_IPV6,IPV6_JOIN_GROUP,m);
        }else{
            s.option(IPPROTO_IPV6,IPV6_MULTICAST_IF,d.interface_index);
            s.option(IPPROTO_IPV6,IPV6_MULTICAST_HOPS,1);
        }
    }else{
        const auto bind=address(d.listen_host,passive?d.port:0,false);
        require(bind.family()==AF_INET,"IPv4 bind address required");
        const auto ip=ntohl(reinterpret_cast<const sockaddr_in*>(&bind.storage)->sin_addr.s_addr);
        require(ip!=UINT32_MAX&&!IN_MULTICAST(ip),"Invalid IPv4 bind address");
        if(passive)require(d.host.empty(),"Passive discovery cannot select a destination");
        else{
            dest=address(d.host,d.port,false);
            require(dest.family()==AF_INET,"IPv4 discovery destination required");
            const auto target=ntohl(reinterpret_cast<const sockaddr_in*>(&dest.storage)->sin_addr.s_addr);
            require(target!=0&&!IN_MULTICAST(target),"Invalid IPv4 discovery destination");
            s.option(SOL_SOCKET,SO_BROADCAST,1);
        }
        s.bind(bind);
    }
    const auto end=Clock::now()+std::chrono::milliseconds(d.timeout_ms);
    if(!passive)send(s,&dest,discovery_request(d.vin,d.eid),dest.name(),end,d);
    std::vector<Gateway> result;
    while(result.size()<d.max_results){
        auto datagram=receive(s,end,d);
        if(!datagram)break;
        const auto& peer=datagram->peer;
        if(peer.port()!=d.port||(v6&&(!peer.link_local()||peer.scope()!=d.interface_index)))continue;
        const auto name=peer.name();
        // Trace sink failure is not a malformed packet and cannot be ignored.
        emit(d,"RX",name,datagram->raw);
        try{
            auto gateway=parse_identity(name,datagram->raw,d.vin);
            if(d.eid&&gateway.eid!=hex(*d.eid))continue;
            const auto existing=std::find_if(result.begin(),result.end(),[&](const auto& g){return g.same_identity(gateway);});
            if(existing==result.end())result.push_back(std::move(gateway));else *existing=std::move(gateway);
        }catch(const Error&){continue;}
    }
    active(d);s.finish();return result;
}
}
std::string endpoint(std::string_view host){return address(host,13400,true).name();}
std::vector<Gateway> discover(const Discovery& d){
    validate(d);
    using Mode=Discovery::Mode;
    switch(d.mode){
    case Mode::unicast:return {one(d)};
    case Mode::unique_vin:{
        require(d.vin.has_value()&&!d.eid&&d.host.empty()&&d.interface_index==0,"Unique VIN discovery requires expected VIN");
        auto query=d;query.mode=Mode::broadcast;query.host="255.255.255.255";query.max_results=2;
        auto found=collect(query);
        require(found.size()==1,found.empty()?"No matching DoIP gateway observed":"Multiple gateways announce selected VIN");
        query.mode=Mode::unicast;query.host=found.front().host;
        auto verified=one(query);
        require(verified.same_identity(found.front()),"Gateway changed after discovery");return {std::move(verified)};
    }
    case Mode::broadcast:case Mode::listen_ipv4:case Mode::multicast_ipv6:case Mode::listen_ipv6:return collect(d);
    }
    throw Error("Unknown DoIP discovery mode");
}
json::Value status(const Gateway& gateway,bool power,const Discovery& d){
    auto query=d;query.mode=Discovery::Mode::unicast;query.host=gateway.host;query.vin=gateway.vin;query.eid.reset();
    validate(query);
    const auto current=one(query);
    require(current.same_identity(gateway),"Gateway identity changed before control query");
    const auto raw=udp(address(gateway.host,d.port,true),encode(gateway.version,power?0x4003:0x4001),d);
    return parse_status(raw,gateway.version,power);
}
}
