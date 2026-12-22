// Real loopback TCP and dynamic loading of the laboratory DLL.
// Independent of Qt, physical devices, Windows registry and vendor drivers.
#include <winsock2.h>
#include <ws2tcpip.h>
#include <windows.h>
#include "virtual_passthru.hpp"
#include "cdpt_session.hpp"
#include <algorithm>
#include <initializer_list>
#include <utility>
#include <atomic>
#include <chrono>
#include <cstring>
#include <iostream>
#include <stdexcept>
#include <string>
#include <thread>
#include <vector>

using namespace cd::virtual_pt;
namespace {
void require(bool ok,const char* why){if(!ok)throw std::runtime_error(why);}
struct SocketOwner{
    SOCKET value=INVALID_SOCKET;
    ~SocketOwner(){if(value!=INVALID_SOCKET)closesocket(value);}
};
struct WinSock{
    WinSock(){WSADATA data{};require(WSAStartup(MAKEWORD(2,2),&data)==0,"test WinSock startup");}
    ~WinSock(){WSACleanup();}
};
class Bench{
    WinSock network;
    SocketOwner listener;
    std::atomic<bool> stop{false};
    std::thread worker;
    std::string mode;
    std::vector<std::string> transcript_;
    unsigned short port_=0;
public:
    explicit Bench(std::string kind="normal"):mode(std::move(kind)){
        listener.value=socket(AF_INET,SOCK_STREAM,IPPROTO_TCP);
        require(listener.value!=INVALID_SOCKET,"test socket");
        sockaddr_in addr{};addr.sin_family=AF_INET;addr.sin_addr.s_addr=htonl(INADDR_LOOPBACK);
        require(bind(listener.value,reinterpret_cast<sockaddr*>(&addr),sizeof(addr))==0,"test bind");
        require(listen(listener.value,1)==0,"test listen");
        int length=sizeof(addr);
        require(getsockname(listener.value,reinterpret_cast<sockaddr*>(&addr),&length)==0,"test port");
        port_=ntohs(addr.sin_port);
        worker=std::thread([this]{serve();});
    }
    ~Bench(){finish();}
    void finish(){stop=true;if(worker.joinable())worker.join();}
    unsigned short port()const{return port_;}
    const std::vector<std::string>& transcript(){finish();return transcript_;}
private:
    static bool readable(SOCKET s){
        fd_set f;FD_ZERO(&f);FD_SET(s,&f);
        timeval wait{0,50000};
        return select(0,&f,nullptr,nullptr,&wait)>0;
    }
    void serve(){
        try{
            while(!stop&&!readable(listener.value)){}
            if(stop)return;
            SocketOwner client;client.value=accept(listener.value,nullptr,nullptr);
            if(client.value==INVALID_SOCKET)return;
            DWORD timeout=1000;
            setsockopt(client.value,SOL_SOCKET,SO_SNDTIMEO,reinterpret_cast<const char*>(&timeout),sizeof(timeout));
            cd::sim::CdptSession session;
            cd::sim::Vehicle fixture;fixture.transmission=true;fixture.speed_kmh=60;
            std::string command;
            while(!stop){
                if(!readable(client.value))continue;
                char b;const int n=recv(client.value,&b,1,0);if(n<=0)return;
                if(b!='\r'){command+=b;if(command.size()>512)return;continue;}
                transcript_.push_back(command);
                if(mode=="silent"&&command.rfind("WRITE ",0)==0){
                    command.clear();continue;
                }
                std::string reply=mode=="wrong"&&command=="HELLO"?"ELM327 v1.5\r>":session.exchange(command,fixture);
                command.clear();
                // Deliver in small chunks to exercise fragmented TCP reads.
                for(std::size_t offset=0;offset<reply.size();){
                    const auto amount=static_cast<int>(std::min<std::size_t>(3,reply.size()-offset));
                    const int sent=send(client.value,reply.data()+offset,amount,0);
                    if(sent<=0)return;
                    offset+=static_cast<std::size_t>(sent);
                }
            }
        }catch(...){/* Test assertions observe missing responses. */}
    }
};
class Library{
    HMODULE handle;
public:
    explicit Library(const char* path):handle(LoadLibraryA(path)){require(handle!=nullptr,"LoadLibrary virtual DLL");}
    ~Library(){FreeLibrary(handle);}
    template<class T>T get(const char* name){
        auto address=GetProcAddress(handle,name);require(address!=nullptr,name);
        return reinterpret_cast<T>(address);
    }
};
void endpoint(Bench& bench){
    SetEnvironmentVariableA("CAMARODIAG_VIRTUAL_PT","1");
    SetEnvironmentVariableA("CAMARODIAG_VIRTUAL_HOST","127.0.0.1");
    const auto port=std::to_string(bench.port());
    SetEnvironmentVariableA("CAMARODIAG_VIRTUAL_PORT",port.c_str());
}
Msg message(U32 id,U32 flags=0,std::initializer_list<std::uint8_t> data={}){
    Msg m{};m.ProtocolId=Iso15765;m.TxFlags=flags;
    m.Data[0]=static_cast<std::uint8_t>(id>>24);m.Data[1]=static_cast<std::uint8_t>(id>>16);
    m.Data[2]=static_cast<std::uint8_t>(id>>8);m.Data[3]=static_cast<std::uint8_t>(id);
    m.DataSize=4;
    for(auto byte:data)m.Data[m.DataSize++]=byte;
    return m;
}
}
int main(int argc,char** argv){
    try{
        require(argc==2,"absolute DLL path required");
        Library dll(argv[1]);
#define LOAD(name) const auto name##Fn=dll.get<decltype(&name)>(#name)
        LOAD(PassThruOpen);LOAD(PassThruClose);LOAD(PassThruConnect);LOAD(PassThruDisconnect);
        LOAD(PassThruReadMsgs);LOAD(PassThruWriteMsgs);LOAD(PassThruStartMsgFilter);LOAD(PassThruStopMsgFilter);
        LOAD(PassThruIoctl);LOAD(PassThruReadVersion);LOAD(PassThruGetLastError);
        LOAD(PassThruStartPeriodicMsg);LOAD(PassThruStopPeriodicMsg);LOAD(PassThruSetProgrammingVoltage);
#undef LOAD
        U32 device=0,channel=0,filter=0,count=0;
        SetEnvironmentVariableA("CAMARODIAG_VIRTUAL_PT",nullptr);
        require(PassThruOpenFn(nullptr,&device)==NotConnected&&device==0,"explicit opt-in");
        SetEnvironmentVariableA("CAMARODIAG_VIRTUAL_PT","1");
        SetEnvironmentVariableA("CAMARODIAG_VIRTUAL_HOST","8.8.8.8");
        require(PassThruOpenFn(nullptr,&device)==NotConnected&&device==0,"public endpoint refused");
        {
            Bench wrong("wrong");endpoint(wrong);
            require(PassThruOpenFn(nullptr,&device)==NotConnected&&device==0,"wrong identity refused");
            require(wrong.transcript()==std::vector<std::string>{"HELLO"},"no fallback");
        }
        for(const auto flags:{0u,Can29}){
            Bench bench;endpoint(bench);
            require(PassThruOpenFn(nullptr,&device)==Ok&&device!=0,"virtual open");
            const auto priorDevice=device;
            char fw[80]{},version[80]{},api[80]{};
            require(PassThruReadVersionFn(device,fw,version,api)==Ok&&std::string(api)=="04.04"&&
                std::string(fw).find("SYNTHETIC")!=std::string::npos,"virtual version");
            require(PassThruConnectFn(device,5,flags,500000,&channel)==InvalidProtocol,"CAN raw refused");
            require(PassThruConnectFn(device,6,flags,125000,&channel)==InvalidBaud,"unsupported baud");
            require(PassThruConnectFn(device,6,flags,500000,&channel)==Ok&&channel!=0,"connect");
            const auto priorChannel=channel;
            Config config[]={{1,0},{3,99}};
            ConfigList configList{2,config};
            require(PassThruIoctlFn(channel,1,&configList,nullptr)==Ok&&config[0].Value==500000&&config[1].Value==0,"get config");
            require(PassThruIoctlFn(channel,2,&configList,nullptr)==Ok,"idempotent set config");
            config[0].Value=250000;
            require(PassThruIoctlFn(channel,2,&configList,nullptr)==InvalidIoctlValue,"live bitrate change refused");
            config[0].Value=123;config[1].Parameter=0x1E;
            require(PassThruIoctlFn(channel,1,&configList,nullptr)==NotSupported&&config[0].Value==123,"atomic unsupported GET");
            config[1].Parameter=3;
            require(PassThruIoctlFn(channel,1,&configList,nullptr)==Ok&&config[0].Value==500000,"bitrate unchanged");
            config[1].Value=1;
            require(PassThruIoctlFn(channel,2,&configList,nullptr)==InvalidIoctlValue,"loopback echo refused");
            require(PassThruIoctlFn(channel,0xffff+1,nullptr,nullptr)==InvalidIoctl,"unknown IOCTL");
            require(PassThruIoctlFn(channel,7,nullptr,nullptr)==Ok&&PassThruIoctlFn(channel,9,nullptr,nullptr)==Ok,"empty TX and periodic queues");
            const auto tx=flags?0x18DA10F1u:0x7E0u,rx=flags?0x18DAF110u:0x7E8u;
            auto mask=message(0xffffffffu,flags),pattern=message(rx,flags),flow=message(tx,flags);
            auto request=message(tx,flags|FramePad,{0x01,0x0C});
            count=1;require(PassThruWriteMsgsFn(channel,&request,&count,1000)==NoFlowControl&&count==0,"filter required");
            require(PassThruStartMsgFilterFn(channel,3,&mask,&pattern,&flow,&filter)==Ok&&filter!=0,"flow filter");
            count=1;require(PassThruWriteMsgsFn(channel,&request,&count,2000)==Ok&&count==1,"read request");
            Msg response{};
            count=1;require(PassThruReadMsgsFn(channel,&response,&count,2000)==Ok&&count==1,"receive");
            require(response.ProtocolId==6&&response.RxStatus==flags&&response.DataSize==8&&response.ExtraDataIndex==8,"message metadata");
            require(response.Data[4]==0x41&&response.Data[5]==0x0C&&response.Data[6]==0x0C&&response.Data[7]==0x80,"RPM response");
            request=message(tx,flags,{0x09,0x02});
            count=1;require(PassThruWriteMsgsFn(channel,&request,&count,2000)==Ok,"VIN request");
            count=1;require(PassThruReadMsgsFn(channel,&response,&count,2000)==Ok&&response.DataSize==24,"complete VIN PDU");
            require(response.Data[4]==0x49&&response.Data[5]==2&&response.Data[6]==1,"VIN payload");
            // Synthetic volatile RAM scratch DID through the real virtual PassThru ABI.
            request=message(flags?0x18DB33F1u:0x7DFu,flags,{0x2E,0xF1,0xA0,0x5A,0xA5});
            count=1;require(PassThruWriteMsgsFn(channel,&request,&count,2000)==InvalidMsg&&count==0,
                "functional/broadcast scratch write refused");
            request=message(tx,flags,{0x22,0xF1,0xA0});
            count=1;require(PassThruWriteMsgsFn(channel,&request,&count,2000)==Ok&&count==1,"read original scratch value");
            count=1;require(PassThruReadMsgsFn(channel,&response,&count,2000)==Ok&&response.DataSize==9&&
                response.Data[4]==0x62&&response.Data[5]==0xF1&&response.Data[6]==0xA0&&
                response.Data[7]==0x00&&response.Data[8]==0x00,"original scratch value");
            request=message(tx,flags,{0x2E,0xF1,0xA0,0x5A,0xA5});
            count=1;require(PassThruWriteMsgsFn(channel,&request,&count,2000)==Ok&&count==1,"volatile RAM write");
            count=1;require(PassThruReadMsgsFn(channel,&response,&count,2000)==Ok&&response.DataSize==7&&
                response.Data[4]==0x6E&&response.Data[5]==0xF1&&response.Data[6]==0xA0,
                "positive scratch write acknowledgement");
            request=message(tx,flags,{0x22,0xF1,0xA0});
            count=1;require(PassThruWriteMsgsFn(channel,&request,&count,2000)==Ok,"independent readback request");
            count=1;require(PassThruReadMsgsFn(channel,&response,&count,2000)==Ok&&
                response.Data[7]==0x5A&&response.Data[8]==0xA5,"independent written value readback");
            request=message(tx,flags,{0x2E,0xF1,0xA0,0x00,0x00});
            count=1;require(PassThruWriteMsgsFn(channel,&request,&count,2000)==Ok,"restore original RAM value");
            count=1;require(PassThruReadMsgsFn(channel,&response,&count,2000)==Ok&&
                response.Data[4]==0x6E,"restore acknowledgement");
            request=message(tx,flags,{0x22,0xF1,0xA0});
            count=1;require(PassThruWriteMsgsFn(channel,&request,&count,2000)==Ok,"restore verification request");
            count=1;require(PassThruReadMsgsFn(channel,&response,&count,2000)==Ok&&
                response.Data[7]==0x00&&response.Data[8]==0x00,"restored value independently verified");
            // Queue saturation must reject a scratch write before changing RAM.
            for(int n=0;n<32;++n){
                request=message(tx,flags,{0x01,0x0D});
                count=1;require(PassThruWriteMsgsFn(channel,&request,&count,2000)==Ok&&count==1,
                    "fill virtual response queue");
            }
            request=message(tx,flags,{0x2E,0xF1,0xA0,0xBE,0xEF});
            count=1;require(PassThruWriteMsgsFn(channel,&request,&count,2000)==BufferFull&&count==0,
                "full queue refuses scratch write before mutation");
            require(PassThruIoctlFn(channel,8,nullptr,nullptr)==Ok,"clear saturated response queue");
            request=message(tx,flags,{0x22,0xF1,0xA0});
            count=1;require(PassThruWriteMsgsFn(channel,&request,&count,2000)==Ok,"read scratch after overflow");
            count=1;require(PassThruReadMsgsFn(channel,&response,&count,2000)==Ok&&response.DataSize==9&&
                response.Data[4]==0x62&&response.Data[5]==0xF1&&response.Data[6]==0xA0&&
                response.Data[7]==0x00&&response.Data[8]==0x00,
                "overflowed write left volatile RAM unchanged");
            request=message(tx,flags,{0x08,0x02});
            count=1;require(PassThruWriteMsgsFn(channel,&request,&count,2000)==NotSupported&&count==0,"active request refused");
            char errorText[256]{};
            require(PassThruGetLastErrorFn(errorText)==Ok&&std::string(errorText)=="ERR_NOT_SUPPORTED","symbolic error");
            count=1;require(PassThruReadMsgsFn(channel,&response,&count,0)==BufferEmpty&&count==0,"empty receive");
            require(PassThruSetProgrammingVoltageFn(device,6,12000)==NotSupported,"voltage refused");
            U32 periodic=123;
            require(PassThruStartPeriodicMsgFn(channel,&request,&periodic,100)==NotSupported&&periodic==0,"periodic refused");
            require(PassThruIoctlFn(channel,8,nullptr,nullptr)==Ok,"clear queue");
            require(PassThruStopMsgFilterFn(channel,filter)==Ok,"stop filter");
            require(PassThruStartMsgFilterFn(channel,3,&mask,&pattern,&flow,&filter)==Ok,"reinstall filter");
            request=message(tx,flags,{0x01,0x0C});
            count=1;require(PassThruWriteMsgsFn(channel,&request,&count,2000)==Ok,"queue before clearing filters");
            require(PassThruIoctlFn(channel,10,nullptr,nullptr)==Ok,"clear filters");
            require(PassThruStopMsgFilterFn(channel,filter)==InvalidFilter,"cleared filter invalidated");
            count=1;require(PassThruWriteMsgsFn(channel,&request,&count,2000)==NoFlowControl&&count==0,"write after clearing filters refused");
            count=1;require(PassThruReadMsgsFn(channel,&response,&count,2000)==Ok&&response.Data[5]==0x0C,"queued PDU survives filter clear");
            require(PassThruDisconnectFn(channel)==Ok,"disconnect");
            require(PassThruConnectFn(device,6,flags,250000,&channel)==Ok&&channel!=priorChannel,"new channel identity");
            count=1;require(PassThruReadMsgsFn(priorChannel,&response,&count,0)==InvalidChannel,"stale channel");
            require(PassThruCloseFn(device)==Ok,"close");
            const auto& log=bench.transcript();
            require(std::count(log.begin(),log.end(),"WRITE "+std::string(flags?"18DA10F1":"000007E0")+" 0802")==1,"no active retry");
            require(!log.empty()&&log.back()=="CLOSE","explicit close");
            device=priorDevice;
        }
        {
            Bench silent("silent");endpoint(silent);
            require(PassThruOpenFn(nullptr,&device)==Ok,"silent open");
            require(PassThruConnectFn(device,6,0,500000,&channel)==Ok,"silent connect");
            auto mask=message(0xffffffffu),pattern=message(0x7E8),flow=message(0x7E0);
            require(PassThruStartMsgFilterFn(channel,3,&mask,&pattern,&flow,&filter)==Ok,"silent filter");
            auto req=message(0x7E0,0,{0x01,0x0C});
            count=1;require(PassThruWriteMsgsFn(channel,&req,&count,300)==Timeout&&count==0,"silent deadline");
            count=1;require(PassThruWriteMsgsFn(channel,&req,&count,300)==NotConnected&&count==0,"no implicit reconnect");
            const auto& log=silent.transcript();
            require(std::count(log.begin(),log.end(),"WRITE 000007E0 010C")==1,"no replay on timeout");
        }
        return 0;
    }catch(const std::exception& e){std::cerr<<e.what()<<'\n';return 1;}
}
