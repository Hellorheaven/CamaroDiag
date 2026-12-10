#include "vcan_codec.hpp"
#include "vcan_guard.hpp"
#include "slcan_session.hpp"
#include <linux/can/raw.h>
#include <sys/socket.h>
#include <sys/stat.h>
#include <fcntl.h>
#include <poll.h>
#include <unistd.h>
#include <signal.h>
#include <cerrno>
#include <charconv>
#include <chrono>
#include <cstring>
#include <iostream>
#include <stdexcept>
#include <string>
#include <vector>

namespace {
using namespace cd::sim;
using namespace cd::sim::vcan;
volatile sig_atomic_t stopping=0;
void stopSignal(int){stopping=1;}
struct Fd{int fd=-1;~Fd(){if(fd>=0)::close(fd);}};
void require(bool ok,const char* why){if(!ok)throw std::runtime_error(why);}
class Capture{
    Fd file_;
    unsigned records_=0;
    std::size_t bytes_=0;
    const std::chrono::steady_clock::time_point start_=std::chrono::steady_clock::now();
public:
    explicit Capture(const std::string& path){
        file_.fd=open(path.c_str(),O_WRONLY|O_CREAT|O_EXCL|O_CLOEXEC|O_NOFOLLOW,0600);
        require(file_.fd>=0,"Capture must be a new local file");
        record("META","SYNTHETIC_VCAN_ONLY");
    }
    void record(const std::string& event,const std::string& data){
        require(records_<20000,"Capture event limit reached; restart with a new file");
        const auto us=std::chrono::duration_cast<std::chrono::microseconds>(std::chrono::steady_clock::now()-start_).count();
        const auto line=std::to_string(++records_)+"\t"+std::to_string(us)+"\t"+event+"\t"+data+"\n";
        require(bytes_+line.size()<=4*1024*1024,"Capture byte limit reached");
        std::size_t offset=0;
        while(offset<line.size()){
            const auto n=write(file_.fd,line.data()+offset,line.size()-offset);
            if(n<0&&errno==EINTR&&!stopping)continue;
            require(n>0,"Capture write failed; stopping");
            offset+=static_cast<std::size_t>(n);
        }
        bytes_+=line.size();
    }
};
void help(){
    std::cout<<"CamaroDiagVcanSimulator --isolated --interface vcan0 --capture new.tsv [--rate 250000|500000] [--bits 11|29] [--diesel] [--tcm] [--rpm N] [--coolant N] [--speed N] [--dtc] [--fault none|no-data|bus-error] [--duration SECONDS]\n"
        <<"Synthetic, read-only OBD fixture in a dedicated Linux network namespace containing only lo and vcanN.\n"
        <<"No TCP, physical CAN, gateway, USB, interface creation or privilege elevation. Run without root.\n";
}
struct Options{
    std::string name,log;
    unsigned rate=500000,bits=11;
    bool isolated=false;
    Vehicle fixture;
    unsigned duration=0;
};
int boundedNumber(const std::string& value,int min,int max){
    int result=0;
    const auto parsed=std::from_chars(value.data(),value.data()+value.size(),result);
    require(parsed.ec==std::errc{}&&parsed.ptr==value.data()+value.size()&&result>=min&&result<=max,"Numeric option outside bounds");
    return result;
}
Options parse(int argc,char** argv){
    Options o;
    std::vector<std::string> seen;
    for(int i=1;i<argc;++i){
        std::string arg=argv[i];
        for(const auto& old:seen)require(old!=arg,"Duplicate option");
        seen.push_back(arg);
        auto value=[&](){require(i+1<argc,"Missing option value");return std::string(argv[++i]);};
        if(arg=="--isolated")o.isolated=true;
        else if(arg=="--interface")o.name=value();
        else if(arg=="--capture")o.log=value();
        else if(arg=="--rate"){
            const auto v=value();require(v=="250000"||v=="500000","Invalid rate");o.rate=v=="250000"?250000:500000;
        }else if(arg=="--bits"){
            const auto v=value();require(v=="11"||v=="29","Invalid ID width");o.bits=v=="11"?11:29;
        }else if(arg=="--diesel")o.fixture.research_diesel=true;
        else if(arg=="--tcm")o.fixture.transmission=true;
        else if(arg=="--dtc")o.fixture.engine_dtc=true;
        else if(arg=="--rpm")o.fixture.rpm=boundedNumber(value(),0,8000);
        else if(arg=="--coolant")o.fixture.coolant_c=boundedNumber(value(),-40,215);
        else if(arg=="--speed")o.fixture.speed_kmh=boundedNumber(value(),0,255);
        else if(arg=="--duration")o.duration=static_cast<unsigned>(boundedNumber(value(),1,3600));
        else if(arg=="--fault"){
            const auto v=value();require(v=="none"||v=="no-data"||v=="bus-error","Invalid virtual fault");
            o.fixture.fault=v=="none"?Fault::None:v=="no-data"?Fault::NoData:Fault::BusError;
        }
        else throw std::runtime_error("Unknown option");
    }
    require(o.isolated&&validName(o.name)&&!o.log.empty(),"Explicit isolation, vcanN and new capture required");
    return o;
}
int run(const Options& o){
    require(geteuid()!=0,"Run the simulator as a non-root user");
    const auto index=isolatedInterface(o.name);
    require(index!=0,"Expected only lo and an UP vcanN in a dedicated namespace");
    Fd socketFd{socket(PF_CAN,SOCK_RAW|SOCK_CLOEXEC|SOCK_NONBLOCK,CAN_RAW)};
    require(socketFd.fd>=0,"Cannot open CAN_RAW socket");
    const int zero=0,one=1;
    require(setsockopt(socketFd.fd,SOL_CAN_RAW,CAN_RAW_RECV_OWN_MSGS,&zero,sizeof(zero))==0,"Cannot disable own RX");
    require(setsockopt(socketFd.fd,SOL_CAN_RAW,CAN_RAW_LOOPBACK,&one,sizeof(one))==0,"Cannot enable local loopback");
    const bool extended=o.bits==29;
    const canid_t flag=extended?CAN_EFF_FLAG:0;
    const canid_t mask=CAN_EFF_FLAG|CAN_RTR_FLAG|CAN_ERR_FLAG|(extended?CAN_EFF_MASK:CAN_SFF_MASK);
    const can_filter filters[]={
        {flag|(extended?0x18DB33F1u:0x7DFu),mask},
        {flag|(extended?0x18DA10F1u:0x7E0u),mask},
        {flag|(extended?0x18DA11F1u:0x7E1u),mask}};
    require(setsockopt(socketFd.fd,SOL_CAN_RAW,CAN_RAW_FILTER,filters,sizeof(filters))==0,"Cannot set virtual request filters");
    sockaddr_can address{};address.can_family=AF_CAN;address.can_ifindex=static_cast<int>(index);
    require(bind(socketFd.fd,reinterpret_cast<sockaddr*>(&address),sizeof(address))==0,"Cannot bind selected vCAN");
    auto verify=[&](){require(isolatedInterface(o.name)==index,"Virtual namespace topology changed; stopping");};
    verify();
    Capture capture(o.log);
    capture.record("PROFILE",o.name+" "+std::to_string(o.bits)+" "+std::to_string(o.rate)+(o.fixture.research_diesel?" DIESEL":" GASOLINE")+(o.fixture.transmission?" TCM":" ECM"));
    const unsigned protocol=o.rate==500000?(extended?7:6):(extended?9:8);
    SlcanSession session(protocol);
    const auto& fixture=o.fixture;
    capture.record("FIXTURE","RPM="+std::to_string(fixture.rpm)+";COOLANT="+std::to_string(fixture.coolant_c)+
        ";SPEED="+std::to_string(fixture.speed_kmh)+";DTC="+(fixture.engine_dtc?"1":"0")+";FAULT="+fault_name(fixture.fault));
    const auto start=std::chrono::steady_clock::now();
    require(session.exchange(o.rate==500000?"S6":"S5",fixture)=="\r"&&session.exchange("O",fixture)=="\r","Virtual channel setup failed");
    std::cout<<"SYNTHETIC VCAN ONLY: "<<o.name<<std::endl;
    while(!stopping&&(!o.duration||std::chrono::steady_clock::now()-start<std::chrono::seconds(o.duration))){
        pollfd p{socketFd.fd,POLLIN,0};
        const auto result=poll(&p,1,250);
        if(result<0&&errno==EINTR)continue;
        require(result>=0,"Socket poll failed");
        if(stopping)break;
        verify();
        if(!result)continue;
        require(!(p.revents&(POLLERR|POLLHUP|POLLNVAL)),"vCAN socket closed");
        if(!(p.revents&POLLIN))continue;
        can_frame frame{};sockaddr_can source{};socklen_t size=sizeof(source);
        const auto n=recvfrom(socketFd.fd,&frame,sizeof(frame),MSG_TRUNC,reinterpret_cast<sockaddr*>(&source),&size);
        if(n<0&&(errno==EINTR||errno==EAGAIN||errno==EWOULDBLOCK))continue;
        require(n>=0,"vCAN receive failed");
        if(n!=CAN_MTU||size!=sizeof(source)||source.can_family!=AF_CAN||source.can_ifindex!=static_cast<int>(index)){
            capture.record("RX_REJECTED","INVALID_FRAME_OR_SOURCE");continue;
        }
        const auto request=encode(frame);
        if(!request){capture.record("RX_REJECTED","INVALID_CLASSIC_FRAME");continue;}
        capture.record("RX_CAN",*request);
        const auto reply=parseReply(session.exchange(*request,fixture),extended);
        require(bool(reply),"Invalid synthetic engine output");
        if(!reply->accepted){capture.record("REFUSED","BEL");continue;}
        if(reply->frames.empty()){capture.record("NO_ECU_REPLY","");continue;}
        for(const auto& response:reply->frames){
            if(stopping)break;
            verify();
            const auto line=encode(response);require(bool(line),"Invalid virtual response");
            capture.record("TX_INTENT",*line);
            require(send(socketFd.fd,&response,sizeof(response),0)==CAN_MTU,"vCAN send failed; no retry");
            capture.record("TX_LOCAL",*line);
        }
    }
    capture.record("STOP","");return 0;
}
}
int main(int argc,char** argv){
    if(argc==2&&std::string(argv[1])=="--help"){help();return 0;}
    struct sigaction action{};action.sa_handler=stopSignal;sigemptyset(&action.sa_mask);
    sigaction(SIGINT,&action,nullptr);sigaction(SIGTERM,&action,nullptr);
    try{return run(parse(argc,argv));}
    catch(const std::exception& e){std::cerr<<"Virtual CAN refused/stopped: "<<e.what()<<'\n';return 1;}
}
