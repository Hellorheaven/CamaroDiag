#include "cdpt_rpc.hpp"
#include <ws2tcpip.h>
#include <windows.h>
#include <chrono>
#include <algorithm>
#include <cstdlib>

namespace cd::virtual_pt {
namespace {
using Clock=std::chrono::steady_clock;
bool ready(SOCKET s,bool write,Clock::time_point deadline){
    const auto left=std::chrono::duration_cast<std::chrono::microseconds>(deadline-Clock::now()).count();
    if(left<=0)return false;
    timeval tv{static_cast<long>(left/1000000),static_cast<long>(left%1000000)};
    fd_set f,errors;FD_ZERO(&f);FD_ZERO(&errors);FD_SET(s,&f);FD_SET(s,&errors);
    return select(0,write?nullptr:&f,write?&f:nullptr,&errors,&tv)>0&&FD_ISSET(s,&f)&&!FD_ISSET(s,&errors);
}
bool privateIp(IN_ADDR address){
    const auto ip=ntohl(address.S_un.S_addr);
    return (ip&0xff000000u)==0x7f000000u||(ip&0xff000000u)==0x0a000000u||
           (ip&0xfff00000u)==0xac100000u||(ip&0xffff0000u)==0xc0a80000u;
}
std::string env(const char* key){
    char value[128]{};
    const DWORD n=GetEnvironmentVariableA(key,value,static_cast<DWORD>(sizeof(value)));
    // A configured but oversized value must fail validation, not silently
    // become the default port or endpoint.
    if(n>=sizeof(value))return "INVALID_ENV_VALUE";
    return n>0?std::string(value,n):std::string();
}
}
void Rpc::close()noexcept{
    if(socket_!=INVALID_SOCKET){closesocket(socket_);socket_=INVALID_SOCKET;}
    if(started_){WSACleanup();started_=false;}
}
bool Rpc::open(std::string& error){
    close();
    if(env("CAMARODIAG_VIRTUAL_PT")!="1"){error="Explicit virtual bench opt-in required";return false;}
    const auto host=env("CAMARODIAG_VIRTUAL_HOST");
    const auto port=env("CAMARODIAG_VIRTUAL_PORT");
    sockaddr_in endpoint{};endpoint.sin_family=AF_INET;
    if(InetPtonA(AF_INET,host.c_str(),&endpoint.sin_addr)!=1||!privateIp(endpoint.sin_addr)){
        error="Explicit loopback or RFC1918 IPv4 required";return false;
    }
    unsigned number=35000;
    if(!port.empty()){
        if(port.size()>5||!std::all_of(port.begin(),port.end(),[](char c){return c>='0'&&c<='9';})){
            error="Invalid virtual port";return false;
        }
        number=static_cast<unsigned>(std::strtoul(port.c_str(),nullptr,10));
        if(number==0||number>65535){error="Invalid virtual port";return false;}
    }
    endpoint.sin_port=htons(static_cast<unsigned short>(number));
    WSADATA data{};
    if(WSAStartup(MAKEWORD(2,2),&data)!=0){error="WinSock startup failed";return false;}
    started_=true;
    socket_=socket(AF_INET,SOCK_STREAM,IPPROTO_TCP);
    u_long nonblocking=1;
    auto fail=[&](const char* reason){error=reason;close();return false;};
    if(socket_==INVALID_SOCKET||ioctlsocket(socket_,FIONBIO,&nonblocking)!=0)return fail("Socket setup failed");
    if(connect(socket_,reinterpret_cast<const sockaddr*>(&endpoint),sizeof(endpoint))!=0){
        if(WSAGetLastError()!=WSAEWOULDBLOCK||!ready(socket_,true,Clock::now()+std::chrono::seconds(3)))
            return fail("Virtual endpoint connect failed");
        int status=0,len=sizeof(status);
        if(getsockopt(socket_,SOL_SOCKET,SO_ERROR,reinterpret_cast<char*>(&status),&len)!=0||status!=0)
            return fail("Virtual endpoint connect failed");
    }
    std::string hello;
    if(!exchange("HELLO",3000,hello,error))return false;
    if(hello!="OK CDPT/1 SYNTHETIC ISO15765")return fail("Wrong virtual endpoint identity");
    return true;
}
bool Rpc::exchange(const std::string& command,std::uint32_t timeoutMs,std::string& reply,std::string& error){
    reply.clear();
    auto fail=[&](const char* reason){error=reason;close();return false;};
    if(!connected()){error="Virtual endpoint disconnected";return false;}
    if(command.empty()||command.size()>512||
       std::any_of(command.begin(),command.end(),[](unsigned char c){return c<32||c>126;}))
        return fail("Invalid RPC command");
    const auto deadline=Clock::now()+std::chrono::milliseconds(std::clamp(timeoutMs,1u,30000u));
    const auto wire=command+'\r';
    std::size_t offset=0;
    while(offset<wire.size()){
        if(!ready(socket_,true,deadline))return fail("Virtual RPC write deadline");
        const int n=send(socket_,wire.data()+offset,static_cast<int>(wire.size()-offset),0);
        if(n==SOCKET_ERROR&&WSAGetLastError()==WSAEWOULDBLOCK)continue;
        if(n<=0)return fail("Virtual RPC write failed");
        offset+=static_cast<std::size_t>(n);
    }
    while(reply.find('>')==std::string::npos){
        if(!ready(socket_,false,deadline))return fail("Virtual RPC reply deadline");
        char buffer[512];
        const int n=recv(socket_,buffer,sizeof(buffer),0);
        if(n==SOCKET_ERROR&&WSAGetLastError()==WSAEWOULDBLOCK)continue;
        if(n<=0)return fail("Virtual endpoint disconnected");
        reply.append(buffer,n);
        if(reply.size()>1024)return fail("Oversized virtual reply");
    }
    if(reply.size()<3||reply.back()!='>'||reply[reply.size()-2]!='\r'||
       std::any_of(reply.begin(),reply.end()-2,[](unsigned char c){return c<32||c>126||c=='>';}))
        return fail("Malformed virtual reply");
    reply.resize(reply.size()-2);
    return true;
}
}
