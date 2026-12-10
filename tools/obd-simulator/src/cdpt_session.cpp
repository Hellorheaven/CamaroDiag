#include "cdpt_session.hpp"
#include <algorithm>
#include <stdexcept>
#include <sstream>
#include <iomanip>

namespace cd::sim {
CdptSession::CdptSession(unsigned fixed_protocol):fixed_(fixed_protocol){
    if(fixed_!=0&&(fixed_<6||fixed_>9))throw std::invalid_argument("CDPT/1 CAN-only profile");
}
void CdptSession::reset_channel(){protocol_=0;filters_.clear();queue_.clear();}
std::string CdptSession::exchange(const std::string& raw,const Vehicle& vehicle){
    if(raw.empty()||raw.size()>512||raw.front()==' '||raw.back()==' '||raw.find("  ")!=std::string::npos||
        std::any_of(raw.begin(),raw.end(),[](unsigned char c){return c<32||c>126;})||
        vehicle.rpm<0||vehicle.rpm>8000||vehicle.coolant_c< -40||vehicle.coolant_c>215||
        vehicle.speed_kmh<0||vehicle.speed_kmh>255)return "ERR_INVALID_COMMAND\r>";
    std::istringstream input(raw);std::vector<std::string> tokens;
    for(std::string token;input>>token;)tokens.push_back(token);
    return process(tokens,vehicle)+"\r>";
}
std::string CdptSession::process(const std::vector<std::string>& t,const Vehicle& v){
    const auto& c=t.front();
    if(c=="HELLO"&&t.size()==1)return "OK CDPT/1 SYNTHETIC ISO15765";
    if(c=="OPEN"&&t.size()==1){
        if(opened_)return "ERR_DEVICE_IN_USE";
        opened_=true;return "OK";
    }
    if(!opened_)return "ERR_DEVICE_NOT_OPEN";
    if(c=="CLOSE"&&t.size()==1){reset_channel();opened_=false;return "OK";}
    if(c=="CONNECT"&&t.size()==4){
        if(protocol_)return "ERR_CHANNEL_IN_USE";
        if(t[1]!="6")return "ERR_NOT_SUPPORTED";
        unsigned n=0;
        if(t[2]=="11"&&t[3]=="500000")n=6;
        if(t[2]=="29"&&t[3]=="500000")n=7;
        if(t[2]=="11"&&t[3]=="250000")n=8;
        if(t[2]=="29"&&t[3]=="250000")n=9;
        if(!n||(fixed_&&n!=fixed_))return "ERR_INVALID_CONFIGURATION";
        protocol_=n;return "OK";
    }
    if(!protocol_)return "ERR_CHANNEL_NOT_OPEN";
    if(c=="DISCONNECT"&&t.size()==1){reset_channel();return "OK";}
    if(c=="CLEAR"&&t.size()==1){queue_.clear();return "OK";}
    if(c=="CLEAR_FILTERS"&&t.size()==1){filters_.clear();return "OK";}
    if(c=="FILTER"&&t.size()==2){
        if(t[1]!=ecm()&&t[1]!=tcm())return "ERR_INVALID_FILTER";
        filters_.insert(t[1]);return "OK";
    }
    if(c=="UNFILTER"&&t.size()==2)return filters_.erase(t[1])?"OK":"ERR_INVALID_FILTER";
    if(c=="READ"&&t.size()==1){
        if(queue_.empty())return "ERR_BUFFER_EMPTY";
        auto response="OK "+queue_.front();queue_.pop_front();return response;
    }
    if(c=="WRITE"&&t.size()==3)return write(t[1],t[2],v);
    return "ERR_INVALID_COMMAND";
}
std::string CdptSession::write(const std::string& id,const std::string& pdu,const Vehicle& v){
    const std::string functional=extended()?"18DB33F1":"000007DF";
    const std::string engine=extended()?"18DA10F1":"000007E0";
    const std::string transmission=extended()?"18DA11F1":"000007E1";
    if(id!=functional&&id!=engine&&id!=transmission)return "ERR_INVALID_ADDRESS";
    static const std::set<std::string> read_only{
        "0100","0120","0140","0101","0104","0105","010B",
        "010C","010D","010F","0110","0111","0113","011C","0142","0151",
        "020000","020200","020500","020C00","020D00","03","07","0A",
        "0600","0601","0800","0900","0902","0904","0906","0908","090A","090B",
        "090D","090F","0910","0911","0912"};
    if(!read_only.count(pdu))return "ERR_NOT_SUPPORTED";
    auto addressed=[&](const std::string& src){
        return id==functional||(id==engine&&src==ecm())||(id==transmission&&src==tcm());
    };
    if(std::none_of(filters_.begin(),filters_.end(),addressed))return "ERR_NO_FLOW_CONTROL";
    if(v.fault==Fault::NoData)return "OK";
    if(v.fault!=Fault::None)return "ERR_FAILED";
    std::vector<std::string> replies;
    ElmSession fixture(protocol_,false,[&](const std::string& source,const std::vector<std::uint8_t>& bytes){
        const auto src=std::string(8-source.size(),'0')+source;
        if(!addressed(src)||!filters_.count(src))return;
        std::ostringstream hex;hex<<src<<' '<<std::uppercase<<std::hex<<std::setfill('0');
        for(auto b:bytes)hex<<std::setw(2)<<static_cast<unsigned>(b);
        replies.push_back(hex.str());
    });
    fixture.exchange("ATSH"+(extended()?id:id.substr(5)),v);
    fixture.exchange(pdu,v);
    if(queue_.size()+replies.size()>32)return "ERR_BUFFER_FULL";
    for(const auto& reply:replies)queue_.push_back(reply);
    return "OK";
}
}
