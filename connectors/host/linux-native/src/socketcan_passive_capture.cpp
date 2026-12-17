#include "j1979_socketcan_bitrate.hpp"
#include "native_evidence_io.hpp"
#include <linux/can.h>
#include <linux/can/raw.h>
#include <net/if.h>
#include <sys/socket.h>
#include <poll.h>
#include <unistd.h>
#include <algorithm>
#include <array>
#include <cerrno>
#include <charconv>
#include <chrono>
#include <csignal>
#include <cstdio>
#include <cstring>
#include <exception>
#include <string>
#include <string_view>

namespace cd::j1979::socketcan {
namespace {
using Clock=std::chrono::steady_clock;
volatile sig_atomic_t cancelled=0;
void stop_capture(int){cancelled=1;}
struct Signals{
    struct sigaction old_int{},old_term{};
    bool got_int{},got_term{};
    Signals(){
        struct sigaction action{};action.sa_handler=stop_capture;sigemptyset(&action.sa_mask);
        got_int=sigaction(SIGINT,&action,&old_int)==0;
        if(got_int)got_term=sigaction(SIGTERM,&action,&old_term)==0;
    }
    ~Signals(){if(got_term)sigaction(SIGTERM,&old_term,nullptr);if(got_int)sigaction(SIGINT,&old_int,nullptr);}
    bool valid()const{return got_int&&got_term;}
};
struct Fd{
    int fd{-1};
    ~Fd(){if(fd>=0)::close(fd);}
};
int fail(const char* message){std::fprintf(stderr,"%s\n",message);return 2;}
bool decimal(const char* text,unsigned& value){
    const std::string_view s(text);
    const auto [end,error]=std::from_chars(s.data(),s.data()+s.size(),value);
    return !s.empty()&&error==std::errc{}&&end==s.data()+s.size();
}
bool timestamp_before(const timespec& a,const timespec& b){
    return a.tv_sec<b.tv_sec||(a.tv_sec==b.tv_sec&&a.tv_nsec<b.tv_nsec);
}
}
int passive_capture_cli(int argc,char** argv){
    const char *interface=nullptr,*output=nullptr,*speed=nullptr,*budget=nullptr;
    for(int i=2;i<argc;){
        const std::string_view flag(argv[i++]);
        if(i>=argc)return fail("Missing passive capture argument");
        const char* value=argv[i++];
        const std::string_view v(value);
        if(v.empty()||v.starts_with("--"))return fail("Invalid passive capture argument");
        const char** slot=nullptr;
        if(flag=="--interface")slot=&interface;
        else if(flag=="--baud")slot=&speed;
        else if(flag=="--duration-ms")slot=&budget;
        else if(flag=="--output")slot=&output;
        if(!slot||*slot)return fail("Unknown or duplicate passive capture option");
        *slot=value;
    }
    unsigned baud=0,duration=0;
    if(!interface||!output||!speed||!budget||!decimal(speed,baud)||!decimal(budget,duration)||
        (baud!=33333&&baud!=250000&&baud!=500000)||duration<100||duration>60000)
        return fail("Usage: --capture-socketcan-passive --interface IFACE --baud 33333|250000|500000 --duration-ms 100..60000 --output NEW.csv");
    const auto initial=inspect_link(interface);
    if(!initial||!initial->passive_capture_ready(baud))
        return fail("Configure the selected physical CAN controller in listen-only mode with the requested bitrate first");
    try{
        evidenceio::ReservedOutput target(output);
        cancelled=0;Signals signals;
        if(!signals.valid())return fail("Cannot install passive cancellation handlers");
        const auto current=[&]{
            const auto info=inspect_link(interface);
            return info&&info->interface_index==initial->interface_index&&info->passive_capture_ready(baud);
        };
        if(!current())return fail("Passive controller context changed before opening");
        Fd socket{::socket(PF_CAN,SOCK_RAW|SOCK_NONBLOCK|SOCK_CLOEXEC,CAN_RAW)};
        if(socket.fd<0)return fail("Cannot open CAN raw receive socket");
        const int yes=1,no=0;
        const can_err_mask_t error_mask=CAN_ERR_MASK;
        if(setsockopt(socket.fd,SOL_SOCKET,SO_TIMESTAMPNS,&yes,sizeof(yes))||
            setsockopt(socket.fd,SOL_SOCKET,SO_RXQ_OVFL,&yes,sizeof(yes))||
            setsockopt(socket.fd,SOL_CAN_RAW,CAN_RAW_RECV_OWN_MSGS,&no,sizeof(no))||
            setsockopt(socket.fd,SOL_CAN_RAW,CAN_RAW_ERR_FILTER,&error_mask,sizeof(error_mask)))
            return fail("Kernel passive capture options unavailable");
        sockaddr_can address{};address.can_family=AF_CAN;
        address.can_ifindex=static_cast<int>(initial->interface_index);
        if(::bind(socket.fd,reinterpret_cast<const sockaddr*>(&address),sizeof(address))||!current())
            return fail("Cannot bind the selected passive CAN interface");
        // No send(), write(), interface configuration, automatic wake-up,
        // protocol probing or ISO-TP flow-control transmission in this path.
        // Direction is UNKNOWN: a passive observer cannot identify the sender.
        std::string csv="timestamp,bus,can_id,direction,dlc,data\n";
        csv.reserve(1024*1024);
        constexpr unsigned maximum_frames=10000;
        unsigned frames=0,local_echoes=0,remote_frames=0,error_frames=0,dropped=0;
        const char* outcome="TIME_LIMIT";
        std::optional<timespec> first,last;
        const auto deadline=Clock::now()+std::chrono::milliseconds(duration);
        auto recheck=Clock::now();
        while(Clock::now()<deadline&&frames<maximum_frames&&!cancelled){
            if(Clock::now()>=recheck){
                if(!current()){outcome="CONTROLLER_CHANGED";break;}
                recheck=Clock::now()+std::chrono::milliseconds(250);
            }
            const auto remaining=std::chrono::duration_cast<std::chrono::milliseconds>(deadline-Clock::now()).count();
            if(remaining<=0)break;
            pollfd pfd{socket.fd,POLLIN,0};
            const int polled=poll(&pfd,1,static_cast<int>(std::min<long long>(remaining,100)));
            if(polled<0&&errno==EINTR)continue;
            if(polled<0||(pfd.revents&(POLLERR|POLLHUP|POLLNVAL))){outcome="SOCKET_ERROR";break;}
            if(!polled||!(pfd.revents&POLLIN))continue;
            can_frame frame{};sockaddr_can sender{};
            iovec iov{&frame,sizeof(frame)};
            alignas(cmsghdr) std::array<unsigned char,CMSG_SPACE(sizeof(timespec))+CMSG_SPACE(sizeof(std::uint32_t))> ancillary{};
            msghdr message{};
            message.msg_name=&sender;message.msg_namelen=sizeof(sender);
            message.msg_iov=&iov;message.msg_iovlen=1;
            message.msg_control=ancillary.data();message.msg_controllen=ancillary.size();
            const auto n=recvmsg(socket.fd,&message,MSG_DONTWAIT);
            if(n<0&&(errno==EAGAIN||errno==EWOULDBLOCK||errno==EINTR))continue;
            if(n!=CAN_MTU||(message.msg_flags&(MSG_TRUNC|MSG_CTRUNC))||
                message.msg_namelen<sizeof(sockaddr_can)||sender.can_family!=AF_CAN||
                sender.can_ifindex!=address.can_ifindex){outcome="INVALID_FRAME";break;}
            std::optional<timespec> stamp;
            for(auto* c=CMSG_FIRSTHDR(&message);c;c=CMSG_NXTHDR(&message,c)){
                if(c->cmsg_level!=SOL_SOCKET)continue;
                if(c->cmsg_type==SCM_TIMESTAMPNS&&c->cmsg_len==CMSG_LEN(sizeof(timespec))){
                    timespec value{};std::memcpy(&value,CMSG_DATA(c),sizeof(value));stamp=value;
                }else if(c->cmsg_type==SO_RXQ_OVFL&&c->cmsg_len==CMSG_LEN(sizeof(std::uint32_t))){
                    std::uint32_t count{};std::memcpy(&count,CMSG_DATA(c),sizeof(count));
                    dropped=std::max(dropped,static_cast<unsigned>(count));
                }
            }
            if(frame.can_id&CAN_ERR_FLAG){++error_frames;continue;}
            if(message.msg_flags&(MSG_DONTROUTE|MSG_CONFIRM)){++local_echoes;continue;}
            if(frame.can_id&CAN_RTR_FLAG){++remote_frames;continue;}
            if(frame.len>8||!stamp||stamp->tv_sec<0||stamp->tv_nsec<0||stamp->tv_nsec>=1000000000L||
                (last&&timestamp_before(*stamp,*last))){outcome="INVALID_TIMESTAMP_OR_DLC";break;}
            if(!first)first=stamp;
            last=stamp;
            const auto seconds=stamp->tv_sec-first->tv_sec;
            const auto nanos=stamp->tv_nsec-first->tv_nsec;
            if(seconds>3600){outcome="CLOCK_DISCONTINUITY";break;}
            const long long micros=(static_cast<long long>(seconds)*1000000000LL+nanos)/1000LL;
            if(micros<0){outcome="CLOCK_DISCONTINUITY";break;}
            const bool extended=(frame.can_id&CAN_EFF_FLAG)!=0;
            const auto id=frame.can_id&(extended?CAN_EFF_MASK:CAN_SFF_MASK);
            char row[128]{};
            const int length=std::snprintf(row,sizeof(row),"%lld.%06lld,%s,%0*X,UNKNOWN,%u,",
                micros/1000000LL,micros%1000000LL,interface,extended?8:3,
                static_cast<unsigned>(id),static_cast<unsigned>(frame.len));
            if(length<0||static_cast<std::size_t>(length)>=sizeof(row)){outcome="FORMAT_ERROR";break;}
            csv.append(row,static_cast<std::size_t>(length));
            constexpr char digits[]="0123456789ABCDEF";
            for(unsigned i=0;i<frame.len;++i){
                if(i)csv+=' ';
                csv+=digits[frame.data[i]>>4];csv+=digits[frame.data[i]&15];
            }
            csv+='\n';++frames;
        }
        if(cancelled)outcome="CANCELLED";
        else if(frames==maximum_frames)outcome="FRAME_LIMIT";
        if(!current())outcome="CONTROLLER_CHANGED";
        if(!frames&&std::string_view(outcome)=="TIME_LIMIT")outcome="NO_FRAMES";
        csv+="# outcome="+std::string(outcome)+"\n# bitrate="+std::to_string(baud)+
            "\n# frames="+std::to_string(frames)+"\n# observed_socket_drops="+std::to_string(dropped)+
            "\n# skipped_local_echoes="+std::to_string(local_echoes)+"\n# skipped_remote_frames="+std::to_string(remote_frames)+
            "\n# observed_error_frames="+std::to_string(error_frames)+
            "\n# direction_unknown=true\n# transceiver_verified=false\n# complete_bus_capture_claimed=false\n";
        const std::span<const unsigned char> bytes(reinterpret_cast<const unsigned char*>(csv.data()),csv.size());
        const bool persisted=target.persist(bytes)&&target.preserved(bytes);
        const bool closed=target.finish();
        if(!persisted||!closed)return fail("Passive capture output incomplete; preserve the reserved file");
        std::printf("Passive capture: %u frames; outcome=%s; observed socket drops=%u; local CSV saved\n",frames,outcome,dropped);
        return (std::string_view(outcome)=="TIME_LIMIT"||std::string_view(outcome)=="FRAME_LIMIT")&&frames&&
            !dropped&&!error_frames?0:2;
    }catch(const std::exception&){return fail("Cannot reserve or persist local passive capture");}
}
}
