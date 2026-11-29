#include "j1979_socketcan_bitrate.hpp"
#include <array>
#include <cerrno>
#include <cstddef>
#include <cstdint>
#include <cstring>
#include <linux/can/netlink.h>
#include <linux/if_arp.h>
#include <linux/if_link.h>
#include <linux/netlink.h>
#include <linux/rtnetlink.h>
#include <net/if.h>
#include <poll.h>
#include <span>
#include <string>
#include <string_view>
#include <sys/socket.h>
#include <unistd.h>

namespace cd::j1979::socketcan {
namespace {
constexpr std::uint32_t sequence=0xC1979009u;
constexpr unsigned max_timeout_ms=500u;
class Fd {
    int value_;
public:
    explicit Fd(int value) noexcept:value_(value){}
    ~Fd() noexcept{if(value_>=0)::close(value_);}
    Fd(const Fd&)=delete;Fd& operator=(const Fd&)=delete;
    int get() const noexcept{return value_;}
};
template<typename F>
bool each_attribute(std::span<const std::byte> bytes,F visit) noexcept {
    std::size_t at=0;
    while(at<bytes.size()){
        if(bytes.size()-at<sizeof(rtattr))return false;
        rtattr attribute{};
        std::memcpy(&attribute,bytes.data()+at,sizeof(attribute));
        if(attribute.rta_len<sizeof(rtattr) ||
            attribute.rta_len>bytes.size()-at)return false;
        const auto value=bytes.subspan(at+sizeof(rtattr),
            attribute.rta_len-sizeof(rtattr));
        if(!visit(attribute.rta_type&NLA_TYPE_MASK,value))return false;
        const auto aligned=static_cast<std::size_t>(RTA_ALIGN(attribute.rta_len));
        if(aligned>bytes.size()-at)return false;
        at+=aligned;
    }
    return true;
}
bool link_kind_can(std::span<const std::byte> value) noexcept {
    return value.size()==4 &&
        value[0]==std::byte{'c'} && value[1]==std::byte{'a'} &&
        value[2]==std::byte{'n'} && value[3]==std::byte{0};
}
bool parse_link_info(std::span<const std::byte> bytes,
    unsigned expected_baud) noexcept {
    bool kind=false,kind_seen=false,bitrate_seen=false;
    unsigned bitrate=0;
    const auto valid=each_attribute(bytes,[&](unsigned type,
        std::span<const std::byte> value) noexcept {
        if(type==IFLA_INFO_KIND){
            if(kind_seen)return false;
            kind_seen=true;kind=link_kind_can(value);
        }else if(type==IFLA_INFO_DATA){
            if(bitrate_seen)return false;
            const auto nested=each_attribute(value,[&](unsigned data_type,
                std::span<const std::byte> data) noexcept {
                if(data_type!=IFLA_CAN_BITTIMING)return true;
                if(bitrate_seen||data.size()<sizeof(can_bittiming))return false;
                can_bittiming timing{};
                std::memcpy(&timing,data.data(),sizeof(timing));
                bitrate=timing.bitrate;bitrate_seen=true;
                return true;
            });
            if(!nested)return false;
        }
        return true;
    });
    return valid&&kind_seen&&kind&&bitrate_seen&&bitrate==expected_baud;
}
bool parse_one(std::span<const std::byte> packet,unsigned index,
    unsigned expected_baud) noexcept {
    if(packet.size()<NLMSG_LENGTH(sizeof(ifinfomsg)))return false;
    ifinfomsg link{};
    std::memcpy(&link,packet.data()+NLMSG_HDRLEN,sizeof(link));
    if(link.ifi_index!=static_cast<int>(index) ||
        link.ifi_type!=ARPHRD_CAN || !(link.ifi_flags&IFF_UP))
        return false;
    const auto offset=static_cast<std::size_t>(
        NLMSG_ALIGN(NLMSG_LENGTH(sizeof(ifinfomsg))));
    if(offset>packet.size())return false;
    bool seen=false,match=false;
    if(!each_attribute(packet.subspan(offset),[&](unsigned type,
        std::span<const std::byte> data) noexcept {
        if(type!=IFLA_LINKINFO)return true;
        if(seen)return false;
        seen=true;
        match=parse_link_info(data,expected_baud);
        return match;
    }))return false;
    return seen&&match;
}
bool interface_name(std::string_view name) noexcept {
    if(name.empty()||name.size()>=IF_NAMESIZE)return false;
    for(char c:name){
        if((c>='a'&&c<='z')||(c>='A'&&c<='Z')||
            (c>='0'&&c<='9')||c=='_'||c=='-'||c=='.')continue;
        return false;
    }
    return true;
}
}
bool matches_link_message(std::span<const std::byte> message,
    unsigned interface_index,unsigned expected_baud) noexcept {
    if(!interface_index || (expected_baud!=250000 && expected_baud!=500000) ||
        message.size()<sizeof(nlmsghdr) || message.size()>8192)return false;
    std::size_t pos=0;
    bool found=false;
    while(pos<message.size()){
        if(message.size()-pos<sizeof(nlmsghdr))return false;
        nlmsghdr header{};
        std::memcpy(&header,message.data()+pos,sizeof(header));
        if(header.nlmsg_len<sizeof(nlmsghdr) ||
            header.nlmsg_len>message.size()-pos)return false;
        if(header.nlmsg_seq!=sequence || header.nlmsg_type==NLMSG_ERROR)
            return false;
        if(header.nlmsg_type==RTM_NEWLINK){
            if(found)return false;
            found=parse_one(message.subspan(pos,header.nlmsg_len),
                interface_index,expected_baud);
            if(!found)return false;
        }else if(header.nlmsg_type!=NLMSG_DONE)return false;
        const auto stride=static_cast<std::size_t>(
            NLMSG_ALIGN(header.nlmsg_len));
        if(stride>message.size()-pos){
            if(pos+header.nlmsg_len!=message.size())return false;
            pos=message.size();
        }else pos+=stride;
    }
    return found;
}
bool matches_configured_bitrate(std::string_view interface,
    unsigned expected_baud) noexcept {
    if(!interface_name(interface) ||
        (expected_baud!=250000 && expected_baud!=500000))return false;
    // No allocation in a noexcept preflight. A failed local environment
    // inspection must reject the diagnostic exchange, never terminate it.
    char owned_name[IF_NAMESIZE]{};
    std::memcpy(owned_name,interface.data(),interface.size());
    const auto index=if_nametoindex(owned_name);
    if(!index)return false;
    Fd socket{::socket(AF_NETLINK,SOCK_RAW|SOCK_CLOEXEC,NETLINK_ROUTE)};
    if(socket.get()<0)return false;
    sockaddr_nl local{};
    local.nl_family=AF_NETLINK;
    if(::bind(socket.get(),reinterpret_cast<const sockaddr*>(&local),
        sizeof(local))!=0)return false;
    struct Request {
        nlmsghdr header{};
        ifinfomsg link{};
    } request;
    request.header.nlmsg_len=NLMSG_LENGTH(sizeof(ifinfomsg));
    request.header.nlmsg_type=RTM_GETLINK;
    request.header.nlmsg_flags=NLM_F_REQUEST;
    request.header.nlmsg_seq=sequence;
    request.link.ifi_family=AF_UNSPEC;
    request.link.ifi_index=static_cast<int>(index);
    sockaddr_nl kernel{};
    kernel.nl_family=AF_NETLINK;
    if(::sendto(socket.get(),&request,request.header.nlmsg_len,0,
        reinterpret_cast<const sockaddr*>(&kernel),sizeof(kernel))!=
        static_cast<ssize_t>(request.header.nlmsg_len))return false;
    pollfd readable{};
    readable.fd=socket.get();
    readable.events=POLLIN;
    // Even repeated EINTR must fail closed; never loop indefinitely while
    // the operator is cancelling a physical diagnostic transaction.
    const int polled=::poll(&readable,1,static_cast<int>(max_timeout_ms));
    if(polled!=1 || !(readable.revents&POLLIN) ||
        (readable.revents&(POLLERR|POLLHUP|POLLNVAL)))return false;
    alignas(nlmsghdr) std::array<std::byte,8192> buffer{};
    sockaddr_nl sender{};
    socklen_t sender_size=sizeof(sender);
    const auto n=::recvfrom(socket.get(),buffer.data(),buffer.size(),
        MSG_DONTWAIT|MSG_TRUNC,reinterpret_cast<sockaddr*>(&sender),&sender_size);
    // Only the kernel (port ID zero) may attest the interface bit timing.
    // A userspace-injected netlink datagram must never qualify ECU evidence.
    if(n<=0||static_cast<std::size_t>(n)>buffer.size()||
        sender_size<sizeof(sockaddr_nl)||sender.nl_family!=AF_NETLINK||
        sender.nl_pid!=0)return false;
    if(if_nametoindex(owned_name)!=index)return false;
    return matches_link_message({buffer.data(),
        static_cast<std::size_t>(n)},index,expected_baud);
}
}
