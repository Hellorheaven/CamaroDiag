#include "synthetic_ecu.hpp"
#include <array>
#include <iomanip>
#include <iostream>
#include <string>
#include <string_view>
#include <stdexcept>
#ifdef __linux__
#include <cerrno>
#include <cstring>
#include <linux/can.h>
#include <linux/can/isotp.h>
#include <linux/if_link.h>
#include <linux/netlink.h>
#include <linux/rtnetlink.h>
#include <net/if.h>
#include <poll.h>
#include <sys/socket.h>
#include <unistd.h>
#endif
using cd::lab::Pdu;
using cd::lab::Fault;
using cd::lab::Ecu;

static int nibble(char c) {
    if(c>='0'&&c<='9')return c-'0';
    if(c>='A'&&c<='F')return c-'A'+10;
    if(c>='a'&&c<='f')return c-'a'+10;
    return -1;
}
static std::optional<Pdu> parse(std::string_view s) {
    Pdu out; int high=-1;
    if(s.size()>512)return {};
    for(char c:s){
        if(c==' '||c=='\t'||c=='\r'){if(high>=0)return {};continue;}
        const int v=nibble(c); if(v<0)return {};
        if(high<0)high=v;
        else {out.push_back(static_cast<std::uint8_t>((high<<4)|v));high=-1;}
    }
    if(high>=0||out.empty()||out.size()>128)return {};
    return out;
}
static void print(const std::optional<Pdu>& reply) {
    if(!reply){std::cout<<"NO_RESPONSE\n";return;}
    for(auto byte:*reply)std::cout<<std::uppercase<<std::hex<<std::setfill('0')<<std::setw(2)<<unsigned(byte);
    std::cout<<'\n';
}
static Fault fault_from(std::string_view s) {
    if(s=="normal")return Fault::normal;
    if(s=="reject")return Fault::reject;
    if(s=="wrong-ack")return Fault::wrong_ack;
    if(s=="lost-ack")return Fault::lost_ack;
    if(s=="no-effect")return Fault::no_effect;
    throw std::invalid_argument("Unknown synthetic fault");
}
static int self_test() {
    for(auto fault:{Fault::normal,Fault::reject,Fault::wrong_ack,Fault::lost_ack,Fault::no_effect}){
        Ecu ecu(fault);
        const auto call=[&](Pdu q){return ecu.exchange(q);};
        const bool changed=fault!=Fault::reject&&fault!=Fault::no_effect;
        if(call({0x22,0x12,0x34})!=Pdu{0x62,0x12,0x34,0})return 1;
        const auto ack=call({0x3b,0xa1,1});
        const std::optional<Pdu> expected=fault==Fault::lost_ack?std::nullopt:
            std::optional<Pdu>{fault==Fault::reject?Pdu{0x7f,0x3b,0x31}:
                fault==Fault::wrong_ack?Pdu{0x7b,0xa0}:Pdu{0x7b,0xa1}};
        if(ack!=expected||call({0x22,0x12,0x34})!=Pdu{0x62,0x12,0x34,static_cast<std::uint8_t>(changed)})return 1;
        const auto uds=call({0x2e,0x12,0x34,0});
        if(fault==Fault::normal&&uds!=Pdu{0x6e,0x12,0x34})return 1;
        if(call({0x22,0x12,0x34})!=Pdu{0x62,0x12,0x34,0})return 1;
        (void)call({0xae,0x63,1});
        if(call({0x22,0x12,0x35})!=Pdu{0x62,0x12,0x35,static_cast<std::uint8_t>(changed)}||
            call({0xae,0})!=Pdu{0xee,0}||call({0x20})!=Pdu{0x60}||
            call({0x22,0x12,0x35})!=Pdu{0x62,0x12,0x35,0})return 1;
        if(call({0x2e,0xff,0xff,1})!=Pdu{0x7f,0x2e,0x31}||
            call({0x27,1})!=Pdu{0x7f,0x27,0x11})return 1;
    }
    if(parse("22 12 34")!=Pdu{0x22,0x12,0x34}||parse("2 2")||parse("GG")||parse("0"))return 1;
    std::cout<<"SYNTHETIC_ONLY: fixture assertions passed\n";
    return 0;
}
#ifdef __linux__
struct Fd {
    int value;
    explicit Fd(int v):value(v){}
    ~Fd(){if(value>=0)::close(value);}
    Fd(const Fd&)=delete; Fd& operator=(const Fd&)=delete;
};
// Query the kernel link kind, not a name prefix or user-supplied claim.
static bool is_vcan(unsigned index) {
    Fd fd(::socket(AF_NETLINK,SOCK_RAW|SOCK_CLOEXEC,NETLINK_ROUTE));
    if(fd.value<0)return false;
    struct Request{nlmsghdr header; ifinfomsg link;} request{};
    request.header.nlmsg_len=NLMSG_LENGTH(sizeof(ifinfomsg));
    request.header.nlmsg_type=RTM_GETLINK;request.header.nlmsg_flags=NLM_F_REQUEST;
    request.header.nlmsg_seq=1;request.link.ifi_family=AF_UNSPEC;
    request.link.ifi_index=static_cast<int>(index);
    sockaddr_nl kernel{};kernel.nl_family=AF_NETLINK;
    timeval timeout{1,0};
    if(::setsockopt(fd.value,SOL_SOCKET,SO_RCVTIMEO,&timeout,sizeof(timeout))<0||
       ::sendto(fd.value,&request,request.header.nlmsg_len,0,
          reinterpret_cast<sockaddr*>(&kernel),sizeof(kernel))<0)return false;
    alignas(nlmsghdr) std::array<char,16384> buffer{};
    sockaddr_nl sender{};socklen_t sender_size=sizeof(sender);
    const auto size=::recvfrom(fd.value,buffer.data(),buffer.size(),MSG_TRUNC,
        reinterpret_cast<sockaddr*>(&sender),&sender_size);
    if(size<=0||size>static_cast<ssize_t>(buffer.size())||sender.nl_pid!=0)return false;
    int remaining=static_cast<int>(size);
    for(auto* h=reinterpret_cast<nlmsghdr*>(buffer.data());NLMSG_OK(h,remaining);h=NLMSG_NEXT(h,remaining)){
        if(h->nlmsg_type!=RTM_NEWLINK||h->nlmsg_seq!=1||h->nlmsg_len<NLMSG_LENGTH(sizeof(ifinfomsg)))continue;
        auto* info=static_cast<ifinfomsg*>(NLMSG_DATA(h));
        if(info->ifi_index!=static_cast<int>(index))continue;
        int length=IFLA_PAYLOAD(h);
        for(auto* a=IFLA_RTA(info);RTA_OK(a,length);a=RTA_NEXT(a,length)){
            if((a->rta_type&NLA_TYPE_MASK)!=IFLA_LINKINFO)continue;
            int nested=RTA_PAYLOAD(a);
            for(auto* b=static_cast<rtattr*>(RTA_DATA(a));RTA_OK(b,nested);b=RTA_NEXT(b,nested)){
                if((b->rta_type&NLA_TYPE_MASK)==IFLA_INFO_KIND&&RTA_PAYLOAD(b)==5&&
                   std::memcmp(RTA_DATA(b),"vcan",5)==0)return true;
            }
        }
    }
    return false;
}
static int virtual_bus(Ecu& ecu) {
    constexpr char name[]="vcan-cd";
    const auto index=::if_nametoindex(name);
    if(!index||!is_vcan(index))throw std::runtime_error("Required virtual link vcan-cd not verified");
    Fd fd(::socket(PF_CAN,SOCK_DGRAM|SOCK_CLOEXEC|SOCK_NONBLOCK,CAN_ISOTP));
    if(fd.value<0)throw std::runtime_error("CAN_ISOTP unavailable");
    sockaddr_can addr{};addr.can_family=AF_CAN;addr.can_ifindex=static_cast<int>(index);
    addr.can_addr.tp.rx_id=0x7e0;addr.can_addr.tp.tx_id=0x7e8;
    if(::bind(fd.value,reinterpret_cast<sockaddr*>(&addr),sizeof(addr))<0)
        throw std::runtime_error("Virtual ISO-TP bind failed");
    std::cerr<<"SYNTHETIC_ONLY vcan-cd 7E0/7E8; idle timeout 60s, maximum 1000 requests\n";
    for(unsigned count=0;count<1000;++count){
        pollfd p{fd.value,POLLIN,0};
        const int ready=::poll(&p,1,60000);
        if(ready==0)return 0;
        if(ready<0||!(p.revents&POLLIN))return 2;
        std::array<std::uint8_t,128> bytes{};
        const auto size=::recv(fd.value,bytes.data(),bytes.size(),MSG_TRUNC);
        if(size<=0||size>static_cast<ssize_t>(bytes.size()))return 2;
        const auto response=ecu.exchange({bytes.data(),static_cast<std::size_t>(size)});
        if(!response)continue;
        // Reconfirm the interface identity before each response; no fallback.
        if(::if_nametoindex(name)!=index||!is_vcan(index))return 2;
        if(::send(fd.value,response->data(),response->size(),MSG_DONTWAIT)!=static_cast<ssize_t>(response->size()))return 2;
    }
    return 0;
}
#endif
int main(int argc,char** argv){
    try{
        if(argc==2&&std::string_view(argv[1])=="--self-test")return self_test();
        if(argc<2||argc>3)throw std::invalid_argument("Use --stdio|--vcan [normal|reject|wrong-ack|lost-ack|no-effect], or --self-test");
        Ecu ecu(argc==3?fault_from(argv[2]):Fault::normal);
        const std::string_view mode=argv[1];
#ifdef __linux__
        if(mode=="--vcan")return virtual_bus(ecu);
#endif
        if(mode!="--stdio")throw std::invalid_argument("Unsupported mode");
        std::cerr<<"SYNTHETIC_ONLY; one hex PDU per line, RAM state only\n";
        // Bound each input line before allocating; EOF ends the session.
        std::array<char,514> line{};
        while(std::cin.getline(line.data(),line.size())){
            const auto length=static_cast<std::size_t>(std::cin.gcount()-(std::cin.eof()?0:1));
            const auto q=parse(std::string_view(line.data(),length));
            if(!q){std::cout<<"INVALID\n";continue;}
            print(ecu.exchange(*q));
        }
        return std::cin.eof()&&!std::cin.bad()?0:2;
    }catch(const std::exception& e){std::cerr<<e.what()<<'\n';return 2;}
}
