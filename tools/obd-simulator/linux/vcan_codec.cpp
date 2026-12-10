#include "vcan_codec.hpp"
#include <algorithm>
#include <iomanip>
#include <sstream>

namespace cd::sim::vcan {
namespace {
int digit(char c){
    if(c>='0'&&c<='9')return c-'0';
    if(c>='A'&&c<='F')return c-'A'+10;
    if(c>='a'&&c<='f')return c-'a'+10;
    return -1;
}
bool number(const std::string& str,unsigned& out){
    out=0;
    for(char c:str){const int n=digit(c);if(n<0)return false;out=(out<<4)|unsigned(n);}
    return !str.empty();
}
}
std::optional<std::string> encode(const can_frame& frame){
    const bool extended=frame.can_id&CAN_EFF_FLAG;
    const auto id=frame.can_id&CAN_EFF_MASK;
    if(frame.can_id&(CAN_RTR_FLAG|CAN_ERR_FLAG)||(!extended&&id>CAN_SFF_MASK)||
       frame.len<1||frame.len>8||frame.len8_dlc>8)return std::nullopt;
    std::ostringstream s;
    s<<(extended?'T':'t')<<std::hex<<std::uppercase<<std::setfill('0')<<std::setw(extended?8:3)<<id
      <<unsigned(frame.len);
    for(unsigned i=0;i<frame.len;++i)s<<std::setw(2)<<unsigned(frame.data[i]);
    return s.str();
}
std::optional<can_frame> decode(const std::string& line){
    if(line.empty()||(line[0]!='t'&&line[0]!='T'))return std::nullopt;
    const bool extended=line[0]=='T';
    const std::size_t width=extended?8:3;
    if(line.size()<width+2)return std::nullopt;
    unsigned id=0;
    if(!number(line.substr(1,width),id)||id>(extended?CAN_EFF_MASK:CAN_SFF_MASK))return std::nullopt;
    const int len=digit(line[width+1]);
    if(len<1||len>8||line.size()!=width+2+std::size_t(len)*2)return std::nullopt;
    can_frame frame{};frame.can_id=id|(extended?CAN_EFF_FLAG:0);frame.len=static_cast<__u8>(len);
    for(int i=0;i<len;++i){
        unsigned byte=0;
        if(!number(line.substr(width+2+i*2,2),byte))return std::nullopt;
        frame.data[i]=static_cast<__u8>(byte);
    }
    return frame;
}
std::optional<Reply> parseReply(const std::string& wire,bool extended){
    if(wire=="\a")return Reply{};
    if(wire.size()>16384||wire.rfind(extended?"Z\r":"z\r",0)!=0)return std::nullopt;
    Reply reply;reply.accepted=true;
    std::size_t start=2;
    while(start<wire.size()){
        const auto end=wire.find('\r',start);
        if(end==std::string::npos||reply.frames.size()>=64)return std::nullopt;
        const auto frame=decode(wire.substr(start,end-start));
        if(!frame||bool(frame->can_id&CAN_EFF_FLAG)!=extended)return std::nullopt;
        const auto id=frame->can_id&CAN_EFF_MASK;
        if(extended?(id!=0x18DAF110&&id!=0x18DAF111):(id!=0x7E8&&id!=0x7E9))return std::nullopt;
        reply.frames.push_back(*frame);start=end+1;
    }
    return reply;
}
}
