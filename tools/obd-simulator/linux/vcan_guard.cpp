#include "vcan_guard.hpp"
#include <net/if.h>
#include <net/if_arp.h>
#include <linux/rtnetlink.h>
#include <sys/socket.h>
#include <unistd.h>
#include <array>
#include <cstring>
#include <algorithm>

namespace cd::sim::vcan {
namespace {
struct Fd{int fd=-1;~Fd(){if(fd>=0)::close(fd);}};
bool exactString(const rtattr* attr,const char* value){
    const auto len=std::strlen(value)+1;
    return RTA_PAYLOAD(attr)==len&&std::memcmp(RTA_DATA(attr),value,len)==0;
}
bool isVcan(unsigned index,const std::string& name){
    Fd fd{socket(AF_NETLINK,SOCK_RAW|SOCK_CLOEXEC,NETLINK_ROUTE)};
    if(fd.fd<0)return false;
    timeval timeout{1,0};
    if(setsockopt(fd.fd,SOL_SOCKET,SO_RCVTIMEO,&timeout,sizeof(timeout))<0)return false;
    sockaddr_nl local{};local.nl_family=AF_NETLINK;
    if(bind(fd.fd,reinterpret_cast<sockaddr*>(&local),sizeof(local))<0)return false;
    struct Request{nlmsghdr h; ifinfomsg info;} req{};
    req.h.nlmsg_len=NLMSG_LENGTH(sizeof(ifinfomsg));
    req.h.nlmsg_type=RTM_GETLINK;req.h.nlmsg_flags=NLM_F_REQUEST;req.h.nlmsg_seq=1;
    req.info.ifi_family=AF_UNSPEC;req.info.ifi_index=static_cast<int>(index);
    sockaddr_nl kernel{};kernel.nl_family=AF_NETLINK;
    if(sendto(fd.fd,&req,req.h.nlmsg_len,0,reinterpret_cast<sockaddr*>(&kernel),sizeof(kernel))!=req.h.nlmsg_len)return false;
    alignas(nlmsghdr) std::array<char,16384> data{};
    sockaddr_nl source{};
    iovec iov{data.data(),data.size()};
    msghdr msg{};msg.msg_name=&source;msg.msg_namelen=sizeof(source);msg.msg_iov=&iov;msg.msg_iovlen=1;
    const auto n=recvmsg(fd.fd,&msg,0);
    if(n<=0||(msg.msg_flags&MSG_TRUNC)||source.nl_pid!=0)return false;
    int left=static_cast<int>(n);
    for(auto* h=reinterpret_cast<nlmsghdr*>(data.data());NLMSG_OK(h,left);h=NLMSG_NEXT(h,left)){
        if(h->nlmsg_seq!=1||h->nlmsg_type!=RTM_NEWLINK||h->nlmsg_len<NLMSG_LENGTH(sizeof(ifinfomsg)))continue;
        const auto* info=static_cast<const ifinfomsg*>(NLMSG_DATA(h));
        if(info->ifi_index!=static_cast<int>(index)||info->ifi_type!=ARPHRD_CAN||!(info->ifi_flags&IFF_UP))return false;
        int remaining=IFLA_PAYLOAD(h);
        bool kind=false,match=false;
        for(auto* a=IFLA_RTA(info);RTA_OK(a,remaining);a=RTA_NEXT(a,remaining)){
            const auto type=a->rta_type&NLA_TYPE_MASK;
            if(type==IFLA_IFNAME)match=exactString(a,name.c_str());
            if(type==IFLA_MASTER||type==IFLA_LINK)return false;
            if(type==IFLA_LINKINFO){
                int inner=RTA_PAYLOAD(a);
                for(auto* i=static_cast<const rtattr*>(RTA_DATA(a));RTA_OK(i,inner);i=RTA_NEXT(i,inner))
                    if((i->rta_type&NLA_TYPE_MASK)==IFLA_INFO_KIND)kind=exactString(i,"vcan");
                if(inner!=0)return false;
            }
        }
        return remaining==0&&kind&&match;
    }
    return false;
}
}
bool validName(const std::string& name){
    return name.size()>4&&name.size()<IFNAMSIZ&&name.rfind("vcan",0)==0&&
        std::all_of(name.begin()+4,name.end(),[](char c){return c>='0'&&c<='9';});
}
unsigned isolatedInterface(const std::string& name){
    if(!validName(name))return 0;
    auto* all=if_nameindex();
    if(!all)return 0;
    unsigned index=0,loopbacks=0,count=0;
    for(auto* p=all;p->if_index&&p->if_name;++p){
        ++count;
        if(std::strcmp(p->if_name,"lo")==0)++loopbacks;
        else if(name==p->if_name)index=p->if_index;
    }
    if_freenameindex(all);
    if(count!=2||loopbacks!=1||!index||!isVcan(index,name))return 0;
    return index;
}
}
