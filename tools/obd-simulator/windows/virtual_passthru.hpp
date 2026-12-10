#pragma once
#include <cstdint>
#include <cstddef>
namespace cd::virtual_pt {
using U32=std::uint32_t;
using Status=std::uint32_t;
inline constexpr U32 J1850Vpw=1,J1850Pwm=2,Iso15765=6,Can29=0x100,FramePad=0x40;
enum : Status { Ok=0,NotSupported=1,InvalidChannel=2,InvalidProtocol=3,
    NullParameter=4,InvalidIoctlValue=5,InvalidFlags=6,Failed=7,NotConnected=8,
    Timeout=9,InvalidMsg=0x0A,InvalidTime=0x0B,InvalidMsgId=0x0D,
    DeviceInUse=0x0E,InvalidIoctl=0x0F,BufferEmpty=0x10,BufferFull=0x11,
    ExceededLimit=0x0C,InvalidDevice=0x1A,ChannelInUse=0x14,
    MsgProtocol=0x15,InvalidFilter=0x16,NoFlowControl=0x17,NotUnique=0x18,
    InvalidBaud=0x19 };
#pragma pack(push,4)
struct Msg{
    U32 ProtocolId,RxStatus,TxFlags,Timestamp,DataSize,ExtraDataIndex;
    std::uint8_t Data[4128];
};
#pragma pack(pop)
static_assert(sizeof(Msg)==4152&&offsetof(Msg,Data)==24);
// SCONFIG_LIST has native pointer alignment (unlike the packed message).
struct Config { U32 Parameter,Value; };
struct ConfigList { U32 NumOfParams; Config* ConfigPtr; };
static_assert(sizeof(Config)==8);
static_assert(offsetof(ConfigList,ConfigPtr)==sizeof(void*));
}
#if defined(_WIN32)
#define CDPT_CALL __stdcall
#else
#define CDPT_CALL
#endif
extern "C" {
using cd::virtual_pt::U32;
using cd::virtual_pt::Status;
using cd::virtual_pt::Msg;
Status CDPT_CALL PassThruOpen(const void*,U32*);
Status CDPT_CALL PassThruClose(U32);
Status CDPT_CALL PassThruConnect(U32,U32,U32,U32,U32*);
Status CDPT_CALL PassThruDisconnect(U32);
Status CDPT_CALL PassThruReadMsgs(U32,Msg*,U32*,U32);
Status CDPT_CALL PassThruWriteMsgs(U32,const Msg*,U32*,U32);
Status CDPT_CALL PassThruStartMsgFilter(U32,U32,const Msg*,const Msg*,const Msg*,U32*);
Status CDPT_CALL PassThruStopMsgFilter(U32,U32);
Status CDPT_CALL PassThruIoctl(U32,U32,void*,void*);
Status CDPT_CALL PassThruReadVersion(U32,char*,char*,char*);
Status CDPT_CALL PassThruGetLastError(char*);
Status CDPT_CALL PassThruStartPeriodicMsg(U32,const Msg*,U32*,U32);
Status CDPT_CALL PassThruStopPeriodicMsg(U32,U32);
Status CDPT_CALL PassThruSetProgrammingVoltage(U32,U32,U32);
}
