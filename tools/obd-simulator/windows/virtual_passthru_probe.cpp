// Standalone native-ABI smoke probe for the synthetic CDPT/1 endpoint.
// No registry discovery, physical provider, retries or vehicle operations.
#include <windows.h>
#include "virtual_passthru.hpp"
#include <filesystem>
#include <iomanip>
#include <iostream>
#include <stdexcept>
#include <string>
#include <initializer_list>

using namespace cd::virtual_pt;
namespace {
void require(bool ok,const char* why){if(!ok)throw std::runtime_error(why);}
class Library{
    HMODULE handle_=nullptr;
public:
    explicit Library(const std::filesystem::path& path){
        require(path.is_absolute()&&_wcsicmp(path.filename().c_str(),L"CamaroDiagVirtualPassThru.dll")==0,
            "Expected absolute path to CamaroDiagVirtualPassThru.dll");
        handle_=LoadLibraryExW(path.c_str(),nullptr,LOAD_LIBRARY_SEARCH_DLL_LOAD_DIR|LOAD_LIBRARY_SEARCH_SYSTEM32);
        require(handle_!=nullptr,"Cannot load matching-architecture virtual DLL");
    }
    ~Library(){FreeLibrary(handle_);}
    Library(const Library&)=delete;
    Library& operator=(const Library&)=delete;
    template<class T>T get(const char* name){
        auto address=GetProcAddress(handle_,name);require(address!=nullptr,name);
        return reinterpret_cast<T>(address);
    }
};
class Session{
public:
    explicit Session(Library& library):
        open(library.get<decltype(&PassThruOpen)>("PassThruOpen")),
        close(library.get<decltype(&PassThruClose)>("PassThruClose")),
        connect(library.get<decltype(&PassThruConnect)>("PassThruConnect")),
        disconnect(library.get<decltype(&PassThruDisconnect)>("PassThruDisconnect")),
        startFilter(library.get<decltype(&PassThruStartMsgFilter)>("PassThruStartMsgFilter")),
        stopFilter(library.get<decltype(&PassThruStopMsgFilter)>("PassThruStopMsgFilter")),
        write(library.get<decltype(&PassThruWriteMsgs)>("PassThruWriteMsgs")),
        read(library.get<decltype(&PassThruReadMsgs)>("PassThruReadMsgs")),
        ioctl(library.get<decltype(&PassThruIoctl)>("PassThruIoctl")),
        version(library.get<decltype(&PassThruReadVersion)>("PassThruReadVersion")),
        lastError(library.get<decltype(&PassThruGetLastError)>("PassThruGetLastError")){}
    ~Session(){
        if(filter&&channel)stopFilter(channel,filter);
        if(channel)disconnect(channel);
        if(device)close(device);
    }
    decltype(&PassThruOpen) open;
    decltype(&PassThruClose) close;
    decltype(&PassThruConnect) connect;
    decltype(&PassThruDisconnect) disconnect;
    decltype(&PassThruStartMsgFilter) startFilter;
    decltype(&PassThruStopMsgFilter) stopFilter;
    decltype(&PassThruWriteMsgs) write;
    decltype(&PassThruReadMsgs) read;
    decltype(&PassThruIoctl) ioctl;
    decltype(&PassThruReadVersion) version;
    decltype(&PassThruGetLastError) lastError;
    U32 device=0,channel=0,filter=0;
    void check(Status status,const char* operation){
        if(status==Ok)return;
        char detail[80]{};
        lastError(detail);detail[79]=0;
        throw std::runtime_error(std::string(operation)+" status="+std::to_string(status)+" "+detail);
    }
    void finish(){
        if(filter){const auto f=filter;filter=0;check(stopFilter(channel,f),"StopMsgFilter");}
        if(channel){const auto c=channel;channel=0;check(disconnect(c),"Disconnect");}
        if(device){const auto d=device;device=0;check(close(d),"Close");}
    }
};
Msg message(U32 id,U32 flags,std::initializer_list<std::uint8_t> pdu={}){
    Msg m{};m.ProtocolId=Iso15765;m.TxFlags=flags;
    for(int i=0;i<4;++i)m.Data[i]=static_cast<std::uint8_t>(id>>(24-8*i));
    m.DataSize=4;
    for(auto byte:pdu)m.Data[m.DataSize++]=byte;
    return m;
}
U32 idOf(const Msg& m){return (U32(m.Data[0])<<24)|(U32(m.Data[1])<<16)|(U32(m.Data[2])<<8)|m.Data[3];}
void request(Session& s,U32 tx,U32 rx,U32 flags,std::uint8_t mode,std::uint8_t pid,U32 expectedSize){
    s.check(s.ioctl(s.channel,8,nullptr,nullptr),"Clear RX");
    auto msg=message(tx,flags,{mode,pid});
    U32 count=1;s.check(s.write(s.channel,&msg,&count,3000),"WriteMsgs");
    require(count==1,"Write count mismatch");
    Msg reply{};count=1;s.check(s.read(s.channel,&reply,&count,3000),"ReadMsgs");
    require(count==1&&reply.ProtocolId==Iso15765&&reply.RxStatus==flags&&
        reply.DataSize==expectedSize&&reply.ExtraDataIndex==reply.DataSize&&idOf(reply)==rx&&
        reply.Data[4]==mode+0x40&&reply.Data[5]==pid,"Unexpected synthetic response");
    std::cout<<"RX "<<std::hex<<std::uppercase<<std::setfill('0')<<std::setw(8)<<rx<<" ";
    for(U32 i=4;i<reply.DataSize;++i)std::cout<<std::setw(2)<<unsigned(reply.Data[i]);
    std::cout<<std::dec<<'\n';
}
void help(){
    std::cout<<"CamaroDiag virtual PassThru smoke probe (SYNTHETIC ONLY)\n"
             <<"Usage: CamaroDiagVirtualPassThruProbe.exe <absolute DLL path> <11|29> <250000|500000>\n"
             <<"Requires CAMARODIAG_VIRTUAL_PT=1 and explicit private CAMARODIAG_VIRTUAL_HOST.\n"
             <<"Checks the native ABI against an already activated CDPT/1 bench; never uses a physical driver.\n";
}
}
int wmain(int argc,wchar_t** argv){
    if(argc==2&&std::wstring(argv[1])==L"--help"){help();return 0;}
    if(argc!=4){help();return 2;}
    try{
        const std::wstring bits=argv[2],rateText=argv[3];
        require(bits==L"11"||bits==L"29","Expected 11 or 29 bit CAN");
        require(rateText==L"250000"||rateText==L"500000","Expected 250000 or 500000");
        const U32 flags=bits==L"29"?Can29:0,rate=rateText==L"250000"?250000:500000;
        const U32 tx=flags?0x18DA10F1:0x7E0,rx=flags?0x18DAF110:0x7E8;
        Library dll{std::filesystem::path(argv[1])};
        Session s(dll);
        s.check(s.open(nullptr,&s.device),"Open");require(s.device!=0,"Invalid virtual device");
        char firmware[80]{},version[80]{},api[80]{};
        s.check(s.version(s.device,firmware,version,api),"ReadVersion");
        firmware[79]=version[79]=api[79]=0;
        require(std::string(firmware)=="SYNTHETIC CDPT/1"&&std::string(api)=="04.04","Not our virtual ABI");
        std::cout<<"SYNTHETIC ONLY | "<<firmware<<" | "<<version<<" | API "<<api<<'\n';
        s.check(s.connect(s.device,Iso15765,flags,rate,&s.channel),"Connect");
        require(s.channel!=0,"Invalid virtual channel");
        Config config[]={{1,0},{3,0}};
        ConfigList list{2,config};
        s.check(s.ioctl(s.channel,1,&list,nullptr),"GetConfig");
        require(config[0].Value==rate&&config[1].Value==0,"Unexpected virtual config");
        auto mask=message(0xffffffffu,flags),pattern=message(rx,flags),flow=message(tx,flags);
        s.check(s.startFilter(s.channel,3,&mask,&pattern,&flow,&s.filter),"StartMsgFilter");
        require(s.filter!=0,"Invalid virtual filter");
        request(s,tx,rx,flags,0x01,0x0C,8);
        request(s,tx,rx,flags,0x09,0x02,24);
        s.finish();
        std::cout<<"PASS: native virtual session only; no physical qualification.\n";
        return 0;
    }catch(const std::exception& e){std::cerr<<"FAIL (virtual only): "<<e.what()<<'\n';return 1;}
}
