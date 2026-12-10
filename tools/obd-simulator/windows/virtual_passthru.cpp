#include "cdpt_rpc.hpp"
#include "virtual_passthru.hpp"
#include <algorithm>
#include <chrono>
#include <cstring>
#include <iomanip>
#include <map>
#include <mutex>
#include <sstream>
#include <thread>

namespace {
using namespace cd::virtual_pt;
using Clock=std::chrono::steady_clock;
std::mutex gate;
Rpc rpc;
U32 device=0,channel=0,serial=0,baud=0,activeProtocol=0;
bool extended=false;
std::map<U32,U32> filters;
// 04.04 callers may allocate only 80 bytes for PassThruGetLastError.
thread_local char lastError[80]{};

Status error(Status code,const char* why){
    std::strncpy(lastError,why,sizeof(lastError)-1);
    lastError[sizeof(lastError)-1]=0;
    return code;
}
void resetChannel(){channel=0;baud=0;activeProtocol=0;extended=false;filters.clear();}
bool legacy(){return activeProtocol==J1850Vpw||activeProtocol==J1850Pwm;}
void resetDevice(){rpc.close();device=0;resetChannel();}
U32 nextId(){if(++serial==0)++serial;return serial;}
template<class F> Status guarded(F fn) noexcept {
    try {
        std::lock_guard<std::mutex> lock(gate);
        lastError[0]=0;
        try{return fn();}
        catch(...){resetDevice();return error(Failed,"Virtual PassThru internal failure; session closed");}
    }catch(...){return error(Failed,"Virtual PassThru synchronization failure");}
}
Status validDevice(U32 id){
    if(!rpc.connected())return error(NotConnected,"Virtual bench not connected");
    return id==device&&device!=0?Ok:error(InvalidDevice,"Invalid virtual device ID");
}
Status validChannel(U32 id){
    if(!rpc.connected())return error(NotConnected,"Virtual bench not connected");
    return id==channel&&channel!=0?Ok:error(InvalidChannel,"Invalid virtual channel ID");
}
U32 engine(){return extended?0x18DAF110:0x7E8;}
U32 tcm(){return extended?0x18DAF111:0x7E9;}
U32 engineTx(){return extended?0x18DA10F1:0x7E0;}
U32 tcmTx(){return extended?0x18DA11F1:0x7E1;}
U32 functional(){return extended?0x18DB33F1:0x7DF;}
U32 idOf(const Msg& m){return (U32(m.Data[0])<<24)|(U32(m.Data[1])<<16)|(U32(m.Data[2])<<8)|m.Data[3];}
std::string idHex(U32 n){
    std::ostringstream s;s<<std::hex<<std::uppercase<<std::setw(8)<<std::setfill('0')<<n;return s.str();
}
std::string pduHex(const Msg& m,U32 first=4){
    std::ostringstream s;s<<std::hex<<std::uppercase<<std::setfill('0');
    for(U32 i=first;i<m.DataSize;++i)s<<std::setw(2)<<unsigned(m.Data[i]);
    return s.str();
}
std::string sourceHex(U32 source){return idHex(source).substr(6);}
U32 headerOf(const Msg& m){return (U32(m.Data[0])<<16)|(U32(m.Data[1])<<8)|m.Data[2];}
U32 legacyResponseHeader(){return activeProtocol==J1850Pwm?0x416B00:0x486B00;}
U32 legacyRequestHeader(){return activeProtocol==J1850Pwm?0x616AF1:0x686AF1;}
Status symbolic(const std::string& r){
    if(r=="OK")return Ok;
    if(r=="ERR_NOT_SUPPORTED")return error(NotSupported,r.c_str());
    if(r=="ERR_BUFFER_EMPTY")return error(BufferEmpty,r.c_str());
    if(r=="ERR_BUFFER_FULL")return error(BufferFull,r.c_str());
    if(r=="ERR_NO_FLOW_CONTROL")return error(NoFlowControl,r.c_str());
    if(r=="ERR_INVALID_FILTER")return error(InvalidFilter,r.c_str());
    if(r=="ERR_INVALID_ADDRESS"||r=="ERR_INVALID_COMMAND")return error(InvalidMsg,r.c_str());
    if(r=="ERR_INVALID_CONFIGURATION")return error(InvalidIoctlValue,r.c_str());
    if(r=="ERR_DEVICE_NOT_OPEN")return error(InvalidDevice,r.c_str());
    if(r=="ERR_CHANNEL_NOT_OPEN")return error(InvalidChannel,r.c_str());
    if(r=="ERR_CHANNEL_IN_USE")return error(ChannelInUse,r.c_str());
    if(r=="ERR_DEVICE_IN_USE")return error(DeviceInUse,r.c_str());
    return error(Failed,r.c_str());
}
Status rpcCall(const std::string& cmd,U32 timeout,std::string& reply){
    std::string reason;
    if(rpc.exchange(cmd,timeout,reply,reason))return Ok;
    const auto status=reason.find("deadline")!=std::string::npos?Timeout:NotConnected;
    resetDevice();
    return error(status,reason.c_str());
}
Status command(const std::string& cmd,U32 timeout=3000){
    std::string reply;
    auto s=rpcCall(cmd,timeout,reply);
    return s==Ok?symbolic(reply):s;
}
bool flagsOk(U32 flags){
    return legacy()?flags==0:(flags&~(Can29|FramePad))==0&&bool(flags&Can29)==extended;
}
int nibble(char c){return c>='0'&&c<='9'?c-'0':c>='A'&&c<='F'?c-'A'+10:-1;}
bool decode(const std::string& text,Msg& m){
    std::string data;
    if(legacy()){
        if(text.rfind("OK LEGACY ",0)!=0||text.size()<19||text.size()>31||text[16]!=' ')return false;
        data=text.substr(10,6)+text.substr(17);
    }else{
        if(text.rfind("OK ",0)!=0||text.size()<14||text[11]!=' ')return false;
        data=text.substr(3,8)+text.substr(12);
    }
    if(data.size()%2||data.size()/2>sizeof(m.Data))return false;
    m=Msg{};
    for(std::size_t i=0;i<data.size();i+=2){
        const int hi=nibble(data[i]),lo=nibble(data[i+1]);
        if(hi<0||lo<0)return false;
        m.Data[i/2]=static_cast<std::uint8_t>(hi*16+lo);
    }
    if(legacy()){
        const auto header=headerOf(m);
        if(header!=(legacyResponseHeader()|0x10)&&header!=(legacyResponseHeader()|0x11))return false;
    }else{
        const auto id=idOf(m);
        if(id!=engine()&&id!=tcm())return false;
    }
    m.ProtocolId=activeProtocol;m.RxStatus=!legacy()&&extended?Can29:0;
    m.DataSize=static_cast<U32>(data.size()/2);m.ExtraDataIndex=m.DataSize;
    // Timestamp is local receive time modulo 2^32 microseconds, not a bus clock.
    m.Timestamp=static_cast<U32>(std::chrono::duration_cast<std::chrono::microseconds>(
        Clock::now().time_since_epoch()).count());
    return true;
}
Status configure(U32 ioctl,void* input,void* output){
    if(!input)return error(NullParameter,"Missing configuration list");
    if(output)return error(InvalidIoctlValue,"Configuration result belongs in input list");
    auto& list=*static_cast<ConfigList*>(input);
    if(!list.ConfigPtr)return error(NullParameter,"Missing configuration array");
    if(!list.NumOfParams||list.NumOfParams>32)return error(ExceededLimit,"Configuration list must contain 1–32 parameters");
    // Validate the entire list before altering caller memory. No real bitrate
    // change, loopback echo or ISO-TP timing is simulated by these settings.
    for(U32 i=0;i<list.NumOfParams;++i){
        const auto& item=list.ConfigPtr[i];
        if(item.Parameter!=1&&item.Parameter!=3&&!(activeProtocol==J1850Pwm&&item.Parameter==4))return error(NotSupported,"Configuration parameter is not modeled");
        const auto expected=item.Parameter==1?baud:item.Parameter==4?0xF1u:0u;
        if(ioctl==2&&item.Value!=expected)return error(InvalidIoctlValue,"Only current virtual bitrate and disabled loopback");
    }
    if(ioctl==1){
        for(U32 i=0;i<list.NumOfParams;++i){
            auto& item=list.ConfigPtr[i];
            item.Value=item.Parameter==1?baud:item.Parameter==4?0xF1u:0u;
        }
    }
    return Ok;
}
U32 remaining(Clock::time_point deadline){
    const auto left=std::chrono::duration_cast<std::chrono::milliseconds>(deadline-Clock::now()).count();
    return left>0?static_cast<U32>(left):0;
}
}
extern "C" Status CDPT_CALL PassThruOpen(const void* name,U32* out){
    return guarded([&]()->Status{
        if(!out)return error(NullParameter,"Missing device output");
        *out=0;
        if(name)return error(NotSupported,"Named physical devices are not supported");
        if(device&&rpc.connected())return error(DeviceInUse,"Virtual device already open");
        resetDevice();std::string reason;
        if(!rpc.open(reason))return error(NotConnected,reason.c_str());
        auto s=command("OPEN");
        if(s!=Ok){resetDevice();return s;}
        *out=device=nextId();return Ok;
    });
}
extern "C" Status CDPT_CALL PassThruClose(U32 id){
    return guarded([&]()->Status{
        auto s=validDevice(id);if(s!=Ok)return s;
        s=command("CLOSE");resetDevice();return s;
    });
}
extern "C" Status CDPT_CALL PassThruConnect(U32 id,U32 protocol,U32 flags,U32 rate,U32* out){
    return guarded([&]()->Status{
        if(!out)return error(NullParameter,"Missing channel output");
        *out=0;
        auto s=validDevice(id);if(s!=Ok)return s;
        if(channel)return error(ChannelInUse,"One virtual channel only");
        if(protocol==Iso15765){
            if(flags&~Can29)return error(InvalidFlags,"Unsupported connect flags");
            if(rate!=250000&&rate!=500000)return error(InvalidBaud,"Only 250/500 kbit/s");
            s=command("CONNECT 6 "+std::string(flags&Can29?"29 ":"11 ")+std::to_string(rate));
        }else if(protocol==J1850Vpw||protocol==J1850Pwm){
            if(flags)return error(InvalidFlags,"Legacy flags not modeled");
            if(rate!=(protocol==J1850Vpw?10400u:41600u))return error(InvalidBaud,"Nominal J1850 bitrate only");
            std::string caps;
            s=rpcCall("CAPS",3000,caps);
            if(s!=Ok)return s;
            if(caps!="OK ISO15765 LEGACY_LOGICAL NO_PHYSICAL_INIT")
                return error(NotSupported,"Bench lacks legacy CDPT capability");
            // ELM 1 = PWM, ELM 2 = VPW; J2534 IDs are reversed.
            s=command("CONNECT_LEGACY "+std::string(protocol==J1850Vpw?"2":"1"));
        }else return error(InvalidProtocol,"ISO15765 and limited J1850 only");
        if(s!=Ok)return s;
        activeProtocol=protocol;extended=bool(flags&Can29);baud=rate;*out=channel=nextId();return Ok;
    });
}
extern "C" Status CDPT_CALL PassThruDisconnect(U32 id){
    return guarded([&]()->Status{
        auto s=validChannel(id);if(s!=Ok)return s;
        s=command("DISCONNECT");if(s==Ok)resetChannel();return s;
    });
}
extern "C" Status CDPT_CALL PassThruStartMsgFilter(U32 id,U32 type,const Msg* mask,const Msg* pattern,const Msg* flow,U32* out){
    return guarded([&]()->Status{
        if(!out||!mask||!pattern)return error(NullParameter,"Missing filter argument");
        *out=0;
        auto s=validChannel(id);if(s!=Ok)return s;
        if(legacy()){
            if(type!=1||flow)return error(NotSupported,"Only legacy PASS_FILTER without flow-control message");
            for(auto m:{mask,pattern}){
                if(m->ProtocolId!=activeProtocol)return error(MsgProtocol,"Filter protocol mismatch");
                if(m->DataSize!=3||m->TxFlags)return error(InvalidMsg,"Legacy filter requires three header bytes");
            }
            const auto maskHeader=headerOf(*mask),patternHeader=headerOf(*pattern);
            const auto source=patternHeader&0xffu;
            if(source!=0x10&&source!=0x11)return error(InvalidFilter,"Unknown synthetic legacy source");
            if(maskHeader!=0x0000ffu&&(maskHeader!=0xffffffu||patternHeader!=(legacyResponseHeader()|source)))
                return error(NotSupported,"Exact source or full synthetic legacy header only");
            for(const auto& item:filters)if(item.second==source)return error(NotUnique,"Filter already installed");
            s=command("FILTER "+sourceHex(source));
            if(s!=Ok)return s;
            *out=nextId();filters[*out]=source;return Ok;
        }
        if(!flow)return error(NullParameter,"Missing flow-control filter message");
        if(type!=3)return error(NotSupported,"Only exact FLOW_CONTROL_FILTER");
        for(auto m:{mask,pattern,flow}){
            if(m->ProtocolId!=Iso15765)return error(MsgProtocol,"Filter protocol mismatch");
            if(m->DataSize!=4||!flagsOk(m->TxFlags))return error(InvalidMsg,"Filter must contain a four-byte CAN ID");
        }
        const auto maskId=idOf(*mask),source=idOf(*pattern),tx=idOf(*flow);
        if(maskId!=0xffffffffu&&maskId!=(extended?0x1fffffffu:0x7ffu))
            return error(NotSupported,"Exact source masks only");
        if(!((source==engine()&&tx==engineTx())||(source==tcm()&&tx==tcmTx())))
            return error(InvalidMsg,"Invalid virtual response/flow-control pair");
        for(const auto& item:filters)if(item.second==source)return error(NotUnique,"Filter already installed");
        s=command("FILTER "+idHex(source));
        if(s!=Ok)return s;
        *out=nextId();filters[*out]=source;return Ok;
    });
}
extern "C" Status CDPT_CALL PassThruStopMsgFilter(U32 id,U32 filter){
    return guarded([&]()->Status{
        auto s=validChannel(id);if(s!=Ok)return s;
        auto it=filters.find(filter);if(it==filters.end())return error(InvalidFilter,"Invalid virtual filter");
        s=command("UNFILTER "+(legacy()?sourceHex(it->second):idHex(it->second)));
        if(s==Ok)filters.erase(filter);return s;
    });
}
extern "C" Status CDPT_CALL PassThruWriteMsgs(U32 id,const Msg* messages,U32* count,U32 timeout){
    return guarded([&]()->Status{
        if(!count)return error(NullParameter,"Missing message count");
        const auto requested=*count;*count=0;
        if(!messages)return error(NullParameter,"Missing messages");
        auto s=validChannel(id);if(s!=Ok)return s;
        if(!requested||requested>32)return error(ExceededLimit,"Batch size must be 1–32");
        if(timeout>30000)return error(InvalidTime,"Timeout exceeds laboratory limit");
        const auto deadline=Clock::now()+std::chrono::milliseconds(timeout?timeout:100);
        for(U32 i=0;i<requested;++i){
            const auto& m=messages[i];
            if(m.ProtocolId!=activeProtocol)return error(MsgProtocol,"Message protocol mismatch");
            if(!flagsOk(m.TxFlags))return error(InvalidFlags,"Unsupported transmit flags");
            std::string request;
            if(legacy()){
                if(m.DataSize<4||m.DataSize>10)return error(InvalidMsg,"Expected legacy header and 1–7 PDU bytes");
                const auto header=headerOf(m);
                if(header!=legacyRequestHeader())return error(InvalidMsg,"Only synthetic functional OBD header");
                if(filters.empty())return error(InvalidFilter,"No virtual legacy source filter");
                request="WRITE_LEGACY "+idHex(header).substr(2)+" "+pduHex(m,3);
            }else{
                if(m.DataSize<5||m.DataSize>36)return error(InvalidMsg,"Expected CAN ID and 1–32 PDU bytes");
                const auto target=idOf(m);
                if(target!=functional()&&target!=engineTx()&&target!=tcmTx())return error(InvalidMsg,"Unknown virtual destination");
                if(filters.empty())return error(NoFlowControl,"No virtual flow-control filter");
                request="WRITE "+idHex(target)+" "+pduHex(m);
            }
            const auto left=remaining(deadline);
            if(!left)return error(Timeout,"Write batch deadline");
            // Only the isolated CDPT endpoint receives the request. Its
            // allowlist rejects active/unknown services; no hardware fallback.
            s=command(request,left);
            if(s!=Ok)return s;
            ++*count;
        }
        return Ok;
    });
}
extern "C" Status CDPT_CALL PassThruReadMsgs(U32 id,Msg* messages,U32* count,U32 timeout){
    return guarded([&]()->Status{
        if(!count)return error(NullParameter,"Missing message count");
        const auto requested=*count;*count=0;
        if(!messages)return error(NullParameter,"Missing receive buffer");
        auto s=validChannel(id);if(s!=Ok)return s;
        if(!requested||requested>32)return error(ExceededLimit,"Batch size must be 1–32");
        if(timeout>30000)return error(InvalidTime,"Timeout exceeds laboratory limit");
        const auto deadline=Clock::now()+std::chrono::milliseconds(timeout?timeout:100);
        while(*count<requested){
            const auto left=remaining(deadline);
            if(!left)return error(Timeout,"Read batch deadline");
            std::string reply;
            s=rpcCall("READ",left,reply);if(s!=Ok)return s;
            if(reply=="ERR_BUFFER_EMPTY"){
                if(!timeout)return *count?Ok:error(BufferEmpty,"Virtual receive queue empty");
                if(*count)return error(Timeout,"Partial receive batch");
                // Only poll the receive queue; never resend an ECU request.
                std::this_thread::sleep_for(std::chrono::milliseconds(std::min(10u,left)));
                continue;
            }
            if(!decode(reply,messages[*count])){
                resetDevice();return error(Failed,"Malformed virtual receive record");
            }
            ++*count;
        }
        return Ok;
    });
}
extern "C" Status CDPT_CALL PassThruIoctl(U32 id,U32 ioctl,void* input,void* output){
    return guarded([&]()->Status{
        if(ioctl==3){
            auto s=validDevice(id);if(s!=Ok)return s;
            if(input||!output)return error(NullParameter,"READ_VBATT requires output only");
            *static_cast<U32*>(output)=13800;return Ok;
        }
        auto s=validChannel(id);if(s!=Ok)return s;
        if(ioctl==1||ioctl==2)return configure(ioctl,input,output);
        if(ioctl==7||ioctl==8||ioctl==9||ioctl==10){
            if(input||output)return error(InvalidIoctlValue,"Clear operation takes no arguments");
            // No pending transmit queue or periodic jobs exist in this
            // synchronous virtual adapter. Do not invent physical effects.
            if(ioctl==7||ioctl==9)return Ok;
            if(ioctl==8)return command("CLEAR");
            s=command("CLEAR_FILTERS");
            if(s==Ok)filters.clear();
            return s;
        }
        if(ioctl==4||ioctl==5||ioctl==6||ioctl==11||ioctl==12||ioctl==13||ioctl==14||
            (ioctl>=0x8000&&ioctl<=0xffff))return error(NotSupported,"Virtual IOCTL not modeled");
        return error(InvalidIoctl,"Unknown virtual IOCTL");
    });
}
extern "C" Status CDPT_CALL PassThruReadVersion(U32 id,char* firmware,char* dll,char* api){
    return guarded([&]()->Status{
        if(!firmware||!dll||!api)return error(NullParameter,"Missing version output");
        auto s=validDevice(id);if(s!=Ok)return s;
        std::strcpy(firmware,"SYNTHETIC CDPT/1");
        std::strcpy(dll,"CamaroDiag Virtual 0.1");
        std::strcpy(api,"04.04");return Ok;
    });
}
extern "C" Status CDPT_CALL PassThruGetLastError(char* out){
    if(!out)return NullParameter;
    std::strcpy(out,lastError);return Ok;
}
extern "C" Status CDPT_CALL PassThruStartPeriodicMsg(U32,const Msg*,U32* out,U32){
    if(out)*out=0;return error(NotSupported,"Periodic transmission disabled");
}
extern "C" Status CDPT_CALL PassThruStopPeriodicMsg(U32,U32){
    return error(NotSupported,"Periodic transmission disabled");
}
extern "C" Status CDPT_CALL PassThruSetProgrammingVoltage(U32,U32,U32){
    return error(NotSupported,"Programming voltage disabled");
}
