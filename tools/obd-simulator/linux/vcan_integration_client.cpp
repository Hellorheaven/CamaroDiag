// Optional real-kernel integration recipe. Requires an already isolated
// namespace, an UP vcanN and a running synthetic responder, all non-root.
#include "vcan_codec.hpp"
#include "vcan_guard.hpp"
#include <linux/can/raw.h>
#include <sys/socket.h>
#include <poll.h>
#include <unistd.h>
#include <chrono>
#include <iostream>
#include <stdexcept>
#include <string>
#include <vector>

namespace {
using namespace cd::sim::vcan;
using Clock=std::chrono::steady_clock;
void require(bool ok,const char* why){if(!ok)throw std::runtime_error(why);}
struct Fd{int fd=-1;~Fd(){if(fd>=0)::close(fd);}};
class Client{
    const std::string name_;
    const unsigned index_;
    const bool extended_;
    Fd fd_;
public:
    Client(const std::string& name,bool extended):name_(name),index_(isolatedInterface(name)),extended_(extended){
        require(geteuid()!=0&&index_!=0,"Expected non-root isolated vCAN namespace");
        fd_.fd=socket(PF_CAN,SOCK_RAW|SOCK_CLOEXEC|SOCK_NONBLOCK,CAN_RAW);
        require(fd_.fd>=0,"Open CAN_RAW");
        const canid_t source=extended?CAN_EFF_FLAG|0x18DAF110u:0x7E8u;
        const can_filter filter{source,CAN_EFF_FLAG|CAN_ERR_FLAG|CAN_RTR_FLAG|(extended?CAN_EFF_MASK:CAN_SFF_MASK)};
        require(setsockopt(fd_.fd,SOL_CAN_RAW,CAN_RAW_FILTER,&filter,sizeof(filter))==0,"Set ECM response filter");
        sockaddr_can address{};address.can_family=AF_CAN;address.can_ifindex=static_cast<int>(index_);
        require(bind(fd_.fd,reinterpret_cast<sockaddr*>(&address),sizeof(address))==0,"Bind virtual interface");
        verify();
    }
    void verify(){require(isolatedInterface(name_)==index_,"vCAN isolation lost");}
    void sendFrame(const std::string& raw){
        verify();
        const auto frame=decode(raw);
        require(bool(frame),"Invalid test frame");
        require(send(fd_.fd,&*frame,sizeof(*frame),0)==CAN_MTU,"Send once failed");
    }
    can_frame receive(Clock::time_point deadline){
        verify();
        const auto left=std::chrono::duration_cast<std::chrono::milliseconds>(deadline-Clock::now()).count();
        require(left>0,"Receive deadline");
        pollfd p{fd_.fd,POLLIN,0};
        require(poll(&p,1,static_cast<int>(left))==1&&p.revents==POLLIN,"Expected a synthetic reply");
        can_frame frame{};sockaddr_can source{};socklen_t n=sizeof(source);
        require(recvfrom(fd_.fd,&frame,sizeof(frame),MSG_TRUNC,reinterpret_cast<sockaddr*>(&source),&n)==CAN_MTU&&
            n==sizeof(source)&&source.can_ifindex==static_cast<int>(index_)&&source.can_family==AF_CAN,"Invalid reply source");
        require(encode(frame).has_value()&&frame.can_id==(extended_?CAN_EFF_FLAG|0x18DAF110u:0x7E8u),"Unexpected ECM ID");
        return frame;
    }
    void expectSilence(){
        verify();pollfd p{fd_.fd,POLLIN,0};
        require(poll(&p,1,200)==0,"Unexpected extra response");
    }
};
}
int main(int argc,char** argv){
    if(argc!=4||std::string(argv[1])!="--isolated"||(std::string(argv[3])!="11"&&std::string(argv[3])!="29")){
        std::cerr<<"Usage: simulator_vcan_integration --isolated vcan0 11|29\n";return 2;
    }
    try{
        const bool extended=std::string(argv[3])=="29";
        Client client(argv[2],extended);
        client.sendFrame(extended?"T18DB33F1302010C":"t7DF302010C");
        auto deadline=Clock::now()+std::chrono::seconds(2);
        auto frame=client.receive(deadline);
        require(frame.len==5&&frame.data[0]==4&&frame.data[1]==0x41&&frame.data[2]==0x0C,"RPM fixture");
        client.expectSilence();
        client.sendFrame(extended?"T18DB33F13020902":"t7DF3020902");
        deadline=Clock::now()+std::chrono::seconds(2);
        frame=client.receive(deadline);
        require(frame.len==8&&frame.data[0]==0x10&&frame.data[1]==20,"VIN first frame");
        std::vector<std::uint8_t> pdu(frame.data+2,frame.data+8);
        client.expectSilence();
        client.sendFrame(extended?"T18DA10F13300000":"t7E03030000");
        deadline=Clock::now()+std::chrono::seconds(2);
        for(unsigned seq=1;seq<=2;++seq){
            frame=client.receive(deadline);
            require(frame.len==8&&frame.data[0]==(0x20|seq),"Consecutive frame sequence");
            pdu.insert(pdu.end(),frame.data+1,frame.data+8);
        }
        require(pdu.size()==20&&pdu[0]==0x49&&pdu[1]==2&&pdu[2]==1,"Reassembled synthetic VIN PDU");
        client.expectSilence();
        std::cout<<"PASS: isolated real-kernel vCAN fixture only; no physical qualification.\n";
        return 0;
    }catch(const std::exception& e){std::cerr<<"FAIL (virtual only): "<<e.what()<<'\n';return 1;}
}
