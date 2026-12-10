#include "slcan_session.hpp"
#include "cdpt_session.hpp"
#include <algorithm>
#include <iomanip>
#include <sstream>
#include <stdexcept>

namespace cd::sim {
namespace {
using Bytes=std::vector<std::uint8_t>;
const std::string bell(1,'\a');
std::string ack(bool extended){return extended?"Z\r":"z\r";}
int digit(char c){
    if(c>='0'&&c<='9')return c-'0';
    if(c>='A'&&c<='F')return c-'A'+10;
    if(c>='a'&&c<='f')return c-'a'+10;
    return -1;
}
bool hexOnly(const std::string& s){return !s.empty()&&std::all_of(s.begin(),s.end(),[](char c){return digit(c)>=0;});}
Bytes unhex(const std::string& s){
    Bytes out;
    if(s.size()%2||!hexOnly(s))return out;
    for(std::size_t i=0;i<s.size();i+=2)out.push_back(static_cast<std::uint8_t>(digit(s[i])*16+digit(s[i+1])));
    return out;
}
std::string hex(const Bytes& data){
    std::ostringstream s;s<<std::hex<<std::uppercase<<std::setfill('0');
    for(auto byte:data)s<<std::setw(2)<<unsigned(byte);
    return s.str();
}
std::string render(const std::string& source,const Bytes& data,bool extended){
    return std::string(extended?"T":"t")+(extended?source:source.substr(5))+std::to_string(data.size())+hex(data)+"\r";
}
std::string flowKey(const std::string& source){
    if(source=="000007E8")return "000007E0";
    if(source=="000007E9")return "000007E1";
    if(source=="18DAF110")return "18DA10F1";
    if(source=="18DAF111")return "18DA11F1";
    throw std::logic_error("unexpected synthetic source");
}
}
SlcanSession::SlcanSession(unsigned fixed_protocol):fixed_(fixed_protocol){
    if(fixed_&&(fixed_<6||fixed_>9))throw std::invalid_argument("SLCAN classic CAN only");
}
unsigned SlcanSession::protocol(bool extended)const{
    return rate_==250000?(extended?9:8):rate_==500000?(extended?7:6):0;
}
bool SlcanSession::parse(const std::string& raw,Frame& f){
    if(raw.empty()||(raw[0]!='t'&&raw[0]!='T'))return false;
    f.extended=raw[0]=='T';
    const std::size_t width=f.extended?8:3;
    if(raw.size()<width+2)return false;
    auto id=raw.substr(1,width);
    if(!hexOnly(id)||std::stoul(id,nullptr,16)>(f.extended?0x1fffffffu:0x7ffu))return false;
    const auto dlc=digit(raw[width+1]);
    if(dlc<1||dlc>8||raw.size()!=width+2+static_cast<std::size_t>(dlc)*2)return false;
    f.bytes=unhex(raw.substr(width+2));
    if(f.bytes.size()!=static_cast<std::size_t>(dlc))return false;
    for(auto& c:id)if(c>='a'&&c<='f')c=static_cast<char>(c-'a'+'A');
    f.id=std::string(8-id.size(),'0')+id;
    return true;
}
std::string SlcanSession::transfer(const Frame& f,const Vehicle& v){
    const auto selected=protocol(f.extended);
    if(!selected||(fixed_&&fixed_!=selected))return bell;
    const auto now=Clock::now();
    for(auto it=pending_.begin();it!=pending_.end();){
        if(now>=it->second.expires)it=pending_.erase(it);else ++it;
    }
    if(f.bytes.front()==0x30){
        if(f.bytes.size()<3||f.bytes[1]!=0||f.bytes[2]!=0)return bell;
        auto found=pending_.find(f.id);
        if(found==pending_.end())return bell;
        const auto record=found->second;pending_.erase(found);
        if(v.fault!=Fault::None)return bell;
        std::string result=ack(f.extended);unsigned sequence=1;
        for(std::size_t off=0;off<record.bytes.size();off+=7){
            const auto end=std::min(off+7,record.bytes.size());
            Bytes frame{static_cast<std::uint8_t>(0x20|(sequence++&15))};
            frame.insert(frame.end(),record.bytes.begin()+off,record.bytes.begin()+end);
            result+=render(record.source,frame,f.extended);
        }
        return result;
    }
    if(!pending_.empty())return bell;
    const auto length=f.bytes.front();
    if(length<1||length>7||length>=f.bytes.size())return bell;
    const auto pdu=hex(Bytes(f.bytes.begin()+1,f.bytes.begin()+1+length));
    CdptSession cdpt(selected);
    auto cmd=[&](const std::string& c){
        auto result=cdpt.exchange(c,v);
        return result.substr(0,result.size()-2);
    };
    const std::string ecm=f.extended?"18DAF110":"000007E8",tcm=f.extended?"18DAF111":"000007E9";
    for(const auto& command:std::vector<std::string>{"OPEN","CONNECT 6 "+std::string(f.extended?"29 ":"11 ")+std::to_string(rate_),
            "FILTER "+ecm,"FILTER "+tcm})
        if(cmd(command)!="OK")return bell;
    if(cmd("WRITE "+f.id+" "+pdu)!="OK")return bell;
    std::string result=ack(f.extended);
    for(unsigned i=0;i<2;++i){
        const auto reply=cmd("READ");
        if(reply=="ERR_BUFFER_EMPTY")return result;
        if(reply.rfind("OK ",0)!=0||reply.size()<14||reply[11]!=' ')return bell;
        const auto source=reply.substr(3,8);
        if(source!=ecm&&source!=tcm)return bell;
        const auto bytes=unhex(reply.substr(12));
        if(bytes.empty()||bytes.size()>4095)return bell;
        if(bytes.size()<=7){
            Bytes frame{static_cast<std::uint8_t>(bytes.size())};
            frame.insert(frame.end(),bytes.begin(),bytes.end());result+=render(source,frame,f.extended);
        }else{
            Bytes frame{static_cast<std::uint8_t>(0x10|(bytes.size()>>8)),static_cast<std::uint8_t>(bytes.size()&255)};
            frame.insert(frame.end(),bytes.begin(),bytes.begin()+6);result+=render(source,frame,f.extended);
            pending_[flowKey(source)]={source,Bytes(bytes.begin()+6,bytes.end()),now+std::chrono::seconds(5)};
        }
    }
    return result;
}
std::string SlcanSession::exchange(const std::string& raw,const Vehicle& v){
    if(raw.empty()||raw.size()>26||std::any_of(raw.begin(),raw.end(),[](unsigned char c){return c<32||c>126;})||
       v.rpm<0||v.rpm>8000||v.coolant_c< -40||v.coolant_c>215||v.speed_kmh<0||v.speed_kmh>255)return bell;
    if(raw=="V")return "V0000\r";
    if(raw=="F")return opened_?"F00\r":bell;
    if(raw=="C"){if(!opened_)return bell;opened_=false;pending_.clear();return "\r";}
    if(raw=="S5"||raw=="S6"){
        if(opened_)return bell;
        const unsigned candidate=raw=="S5"?250000:500000;
        if(fixed_&&((fixed_<=7)!=(candidate==500000)))return bell;
        rate_=candidate;return "\r";
    }
    if(raw=="O"){
        if(opened_||!rate_)return bell;
        opened_=true;return "\r";
    }
    if(!opened_)return bell;
    Frame f{};
    return parse(raw,f)?transfer(f,v):bell;
}
}
