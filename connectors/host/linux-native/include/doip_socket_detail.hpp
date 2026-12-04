#pragma once
#include "doip_wire.hpp"
#include <arpa/inet.h>
#include <charconv>
#include <cstring>
#include <net/if.h>
#include <sys/socket.h>
namespace cd::doip::detail {
inline void require_address(bool ok,const char* why){if(!ok)throw Error(why);}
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
        require_address(inet_ntop(family(),ip,result,sizeof(result))!=nullptr,"Cannot format numeric DoIP endpoint");
        std::string s(result);
        if(scope())s+="%"+std::to_string(scope());
        return s;
    }
};
// Shared admission rule for passive and active announcements. Scope IDs
// come from recvfrom(), not from an untrusted string in a received PDU.
inline bool discovery_peer(const Address& peer,std::uint16_t port,bool ipv6,unsigned interface_index){
    if(peer.port()!=port)return false;
    if(ipv6)return peer.family()==AF_INET6&&peer.link_local()&&peer.scope()==interface_index;
    return peer.family()==AF_INET;
}
inline unsigned scope_index(std::string_view s){
    require_address(!s.empty()&&s.size()<IF_NAMESIZE,"Invalid IPv6 interface scope");
    unsigned n{};
    const auto [end,ec]=std::from_chars(s.data(),s.data()+s.size(),n);
    if(ec!=std::errc{}||end!=s.data()+s.size())n=if_nametoindex(std::string(s).c_str());
    require_address(n>0&&n<=0x7fffffffu,"Explicit positive IPv6 interface scope required");
    return n;
}
inline Address address(std::string_view s,std::uint16_t port,bool unicast){
    require_address(!s.empty()&&s.size()<=128&&s.find('\0')==s.npos,"Numeric IP required");
    Address result;
    if(s.find(':')==s.npos){
        sockaddr_in a{};a.sin_family=AF_INET;a.sin_port=htons(port);
        require_address(inet_pton(AF_INET,std::string(s).c_str(),&a.sin_addr)==1,"Numeric IPv4 required");
        const auto ip=ntohl(a.sin_addr.s_addr);
        if(unicast)require_address(ip!=0&&ip!=UINT32_MAX&&!IN_MULTICAST(ip),"Explicit unicast IP required");
        std::memcpy(&result.storage,&a,sizeof(a));result.length=sizeof(a);
    }else{
        sockaddr_in6 a{};a.sin6_family=AF_INET6;a.sin6_port=htons(port);
        const auto i=s.find('%');
        if(i!=s.npos){a.sin6_scope_id=scope_index(s.substr(i+1));s=s.substr(0,i);}
        require_address(inet_pton(AF_INET6,std::string(s).c_str(),&a.sin6_addr)==1,"Numeric IPv6 required");
        if(unicast)require_address(!IN6_IS_ADDR_UNSPECIFIED(&a.sin6_addr)&&!IN6_IS_ADDR_MULTICAST(&a.sin6_addr),"Explicit unicast IP required");
        require_address(!IN6_IS_ADDR_LINKLOCAL(&a.sin6_addr)||a.sin6_scope_id!=0,"Link-local IPv6 requires interface scope");
        std::memcpy(&result.storage,&a,sizeof(a));result.length=sizeof(a);
    }
    return result;
}
}
