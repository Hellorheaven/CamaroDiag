#include "j1979_socketcan_bitrate.hpp"
#include <array>
#include <cerrno>
#include <cstddef>
#include <cstdint>
#include <cstring>
#include <cstdio>
#include <linux/can/netlink.h>
#include <linux/if_link.h>
#include <linux/netlink.h>
#include <linux/rtnetlink.h>
#include <net/if.h>
#include <net/if_arp.h>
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
std::optional<LinkEvidence::Kind> link_kind(std::span<const std::byte> value) noexcept {
    if(value.empty()||value.back()!=std::byte{0})return {};
    const std::string_view kind(reinterpret_cast<const char*>(value.data()),value.size()-1);
    if(kind.find('\0')!=std::string_view::npos)return {};
    if(kind=="can")return LinkEvidence::Kind::physical_can;
    if(kind=="vcan"||kind=="vxcan")return LinkEvidence::Kind::virtual_can;
    return LinkEvidence::Kind::other_can;
}
bool parse_link_info(std::span<const std::byte> bytes,LinkEvidence& out) noexcept {
    bool kind_seen=false,data_seen=false;
    const auto valid=each_attribute(bytes,[&](unsigned type,std::span<const std::byte> value) noexcept {
        if(type==IFLA_INFO_KIND){
            if(kind_seen)return false;
            kind_seen=true;
            const auto k=link_kind(value);
            if(!k)return false;
            out.kind=*k;
        }else if(type==IFLA_INFO_DATA){
            if(data_seen)return false;
            data_seen=true;
            // Keep the CAN-specific TLVs opaque until the link kind is known.
        }
        return true;
    });
    if(!valid||!kind_seen)return false;
    if(out.kind!=LinkEvidence::Kind::physical_can)return true;
    return each_attribute(bytes,[&](unsigned type,std::span<const std::byte> value) noexcept {
        if(type!=IFLA_INFO_DATA)return true;
        return each_attribute(value,[&](unsigned data_type,std::span<const std::byte> data) noexcept {
            if(data_type==IFLA_CAN_BITTIMING){
                if(out.bitrate||data.size()!=sizeof(can_bittiming))return false;
                can_bittiming timing{};
                std::memcpy(&timing,data.data(),sizeof(timing));
                out.bitrate=timing.bitrate;
            }else if(data_type==IFLA_CAN_CTRLMODE){
                if(out.controller_mode||data.size()!=sizeof(can_ctrlmode))return false;
                can_ctrlmode mode{};
                std::memcpy(&mode,data.data(),sizeof(mode));
                out.controller_mode=mode.flags;
            }else if(data_type==IFLA_CAN_STATE){
                if(out.controller_state||data.size()!=sizeof(std::uint32_t))return false;
                std::uint32_t state{};
                std::memcpy(&state,data.data(),sizeof(state));
                out.controller_state=state;
            }
            return true;
        });
    });
}
std::optional<LinkEvidence> parse_one(std::span<const std::byte> packet,unsigned index) noexcept {
    if(packet.size()<NLMSG_LENGTH(sizeof(ifinfomsg)))return {};
    ifinfomsg link{};
    std::memcpy(&link,packet.data()+NLMSG_HDRLEN,sizeof(link));
    if(link.ifi_index!=static_cast<int>(index)||link.ifi_type!=ARPHRD_CAN)return {};
    const auto offset=static_cast<std::size_t>(NLMSG_ALIGN(NLMSG_LENGTH(sizeof(ifinfomsg))));
    if(offset>packet.size())return {};
    LinkEvidence evidence{};
    evidence.interface_index=index;
    evidence.up=(link.ifi_flags&IFF_UP)!=0;
    bool seen=false;
    if(!each_attribute(packet.subspan(offset),[&](unsigned type,std::span<const std::byte> data) noexcept {
        if(type!=IFLA_LINKINFO)return true;
        if(seen)return false;
        seen=true;
        return parse_link_info(data,evidence);
    })||!seen)return {};
    return evidence;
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
bool LinkEvidence::active_transmission_ready(unsigned expected_baud) const noexcept {
    if(kind!=Kind::physical_can||!up||!expected_baud||bitrate!=expected_baud||
        !controller_mode||controller_state!=CAN_STATE_ERROR_ACTIVE)return false;
    std::uint32_t forbidden=CAN_CTRLMODE_LOOPBACK|CAN_CTRLMODE_LISTENONLY;
#ifdef CAN_CTRLMODE_PRESUME_ACK
    forbidden|=CAN_CTRLMODE_PRESUME_ACK;
#endif
    return (*controller_mode&forbidden)==0;
}
bool LinkEvidence::passive_capture_ready(unsigned expected_baud) const noexcept {
    if(kind!=Kind::physical_can||!up||!expected_baud||bitrate!=expected_baud||
        !controller_mode||controller_state!=CAN_STATE_ERROR_ACTIVE)return false;
    return (*controller_mode&CAN_CTRLMODE_LISTENONLY)!=0&&(*controller_mode&CAN_CTRLMODE_LOOPBACK)==0;
}
std::optional<LinkEvidence> inspect_link_message(std::span<const std::byte> message,
    unsigned interface_index) noexcept {
    if(!interface_index||message.size()<sizeof(nlmsghdr)||message.size()>8192)return {};
    std::size_t pos=0;
    std::optional<LinkEvidence> found;
    while(pos<message.size()){
        if(message.size()-pos<sizeof(nlmsghdr))return {};
        nlmsghdr header{};
        std::memcpy(&header,message.data()+pos,sizeof(header));
        if(header.nlmsg_len<sizeof(nlmsghdr)||header.nlmsg_len>message.size()-pos||
            header.nlmsg_seq!=sequence||header.nlmsg_type==NLMSG_ERROR)return {};
        if(header.nlmsg_type==RTM_NEWLINK){
            if(found)return {};
            found=parse_one(message.subspan(pos,header.nlmsg_len),interface_index);
            if(!found)return {};
        }else if(header.nlmsg_type!=NLMSG_DONE)return {};
        const auto stride=static_cast<std::size_t>(NLMSG_ALIGN(header.nlmsg_len));
        if(stride>message.size()-pos){
            if(pos+header.nlmsg_len!=message.size())return {};
            pos=message.size();
        }else pos+=stride;
    }
    return found;
}
bool matches_link_message(std::span<const std::byte> message,unsigned interface_index,unsigned expected_baud) noexcept {
    // Preserve the established standard OBD-II CAN admission contract.
    if(expected_baud!=250000&&expected_baud!=500000)return false;
    const auto evidence=inspect_link_message(message,interface_index);
    return evidence&&evidence->kind==LinkEvidence::Kind::physical_can&&evidence->up&&evidence->bitrate==expected_baud;
}
std::optional<LinkEvidence> inspect_link(std::string_view interface) noexcept {
    if(!interface_name(interface))return {};
    // No allocation in a noexcept preflight. A failed local environment
    // inspection must reject the diagnostic exchange, never terminate it.
    char owned_name[IF_NAMESIZE]{};
    std::memcpy(owned_name,interface.data(),interface.size());
    const auto index=if_nametoindex(owned_name);
    if(!index)return {};
    Fd socket{::socket(AF_NETLINK,SOCK_RAW|SOCK_CLOEXEC,NETLINK_ROUTE)};
    if(socket.get()<0)return {};
    sockaddr_nl local{};
    local.nl_family=AF_NETLINK;
    if(::bind(socket.get(),reinterpret_cast<const sockaddr*>(&local),
        sizeof(local))!=0)return {};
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
        static_cast<ssize_t>(request.header.nlmsg_len))return {};
    pollfd readable{};
    readable.fd=socket.get();
    readable.events=POLLIN;
    // Even repeated EINTR must fail closed; never loop indefinitely while
    // the operator is cancelling a physical diagnostic transaction.
    const int polled=::poll(&readable,1,static_cast<int>(max_timeout_ms));
    if(polled!=1 || !(readable.revents&POLLIN) ||
        (readable.revents&(POLLERR|POLLHUP|POLLNVAL)))return {};
    alignas(nlmsghdr) std::array<std::byte,8192> buffer{};
    sockaddr_nl sender{};
    socklen_t sender_size=sizeof(sender);
    const auto n=::recvfrom(socket.get(),buffer.data(),buffer.size(),
        MSG_DONTWAIT|MSG_TRUNC,reinterpret_cast<sockaddr*>(&sender),&sender_size);
    // Only the kernel (port ID zero) may attest the interface bit timing.
    // A userspace-injected netlink datagram must never qualify ECU evidence.
    if(n<=0||static_cast<std::size_t>(n)>buffer.size()||
        sender_size<sizeof(sockaddr_nl)||sender.nl_family!=AF_NETLINK||
        sender.nl_pid!=0)return {};
    if(if_nametoindex(owned_name)!=index)return {};
    return inspect_link_message({buffer.data(),static_cast<std::size_t>(n)},index);
}
bool matches_configured_bitrate(std::string_view interface,unsigned expected_baud) noexcept {
    if(expected_baud!=250000&&expected_baud!=500000)return false;
    const auto evidence=inspect_link(interface);
    return evidence&&evidence->kind==LinkEvidence::Kind::physical_can&&evidence->up&&evidence->bitrate==expected_baud;
}
bool matches_active_bitrate(std::string_view interface,unsigned expected_baud) noexcept {
    if(expected_baud!=250000&&expected_baud!=500000&&expected_baud!=33333)return false;
    const auto evidence=inspect_link(interface);
    return evidence&&evidence->active_transmission_ready(expected_baud);
}
int inspect_link_cli(int argc,char** argv){
    if(argc!=4||std::string_view(argv[2])!="--interface"||!interface_name(argv[3])){
        std::fputs("Usage: --inspect-socketcan-link --interface IFACE\n",stderr);return 2;
    }
    const auto info=inspect_link(argv[3]);
    if(!info){std::fputs("SocketCAN controller evidence unavailable\n",stderr);return 2;}
    const char* kind=info->kind==LinkEvidence::Kind::physical_can?"can":
        info->kind==LinkEvidence::Kind::virtual_can?"virtual":"other";
    const auto number=[](std::optional<unsigned> value){return value?std::to_string(*value):std::string("null");};
    std::printf("{\"schema\":\"camarodiag-socketcan-link-v1\",\"interface\":\"%s\","
        "\"interface_index\":%u,\"kind\":\"%s\",\"up\":%s,\"bitrate\":%s,"
        "\"controller_mode\":%s,\"controller_state\":%s,"
        "\"active_controller\":%s,\"listen_only_controller\":%s,\"swcan_nominal_bitrate_observed\":%s,"
        "\"transceiver_verified\":false,\"vehicle_verified\":false,\"permits_transmission\":false}\n",
        argv[3],info->interface_index,kind,info->up?"true":"false",
        number(info->bitrate).c_str(),number(info->controller_mode).c_str(),
        number(info->controller_state).c_str(),
        info->bitrate&&info->active_transmission_ready(*info->bitrate)?"true":"false",
        info->bitrate&&info->passive_capture_ready(*info->bitrate)?"true":"false",
        info->kind==LinkEvidence::Kind::physical_can&&info->bitrate==33333?"true":"false");
    return 0;
}
}
