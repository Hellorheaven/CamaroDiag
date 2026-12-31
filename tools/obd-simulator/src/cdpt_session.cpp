#include "cdpt_session.hpp"
#include <algorithm>
#include <stdexcept>
#include <sstream>
#include <iomanip>

namespace cd::sim {
CdptSession::CdptSession(unsigned fixed_protocol):fixed_(fixed_protocol){
    if(fixed_>9)throw std::invalid_argument("Unsupported CDPT/1 profile");
}
void CdptSession::reset_channel(){protocol_=0;filters_.clear();queue_.clear();first_write_bench_value_="0000";}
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
    if(c=="CAPS"&&t.size()==1)return "OK ISO15765 LEGACY_LOGICAL NO_PHYSICAL_INIT";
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
    if(c=="CONNECT_LEGACY"&&t.size()==2){
        if(protocol_)return "ERR_CHANNEL_IN_USE";
        if(t[1].size()!=1||t[1][0]<'1'||t[1][0]>'5')return "ERR_INVALID_CONFIGURATION";
        const unsigned n=t[1][0]-'0';
        if(fixed_&&fixed_!=n)return "ERR_INVALID_CONFIGURATION";
        protocol_=n;return "OK";
    }
    if(!protocol_)return "ERR_CHANNEL_NOT_OPEN";
    if(c=="DISCONNECT"&&t.size()==1){reset_channel();return "OK";}
    if(c=="CLEAR"&&t.size()==1){queue_.clear();return "OK";}
    if(c=="CLEAR_FILTERS"&&t.size()==1){filters_.clear();return "OK";}
    if(c=="FILTER"&&t.size()==2){
        if(legacy()?(t[1]!="10"&&t[1]!="11"):(t[1]!=ecm()&&t[1]!=tcm()))return "ERR_INVALID_FILTER";
        filters_.insert(t[1]);return "OK";
    }
    if(c=="UNFILTER"&&t.size()==2)return filters_.erase(t[1])?"OK":"ERR_INVALID_FILTER";
    if(c=="READ"&&t.size()==1){
        if(queue_.empty())return "ERR_BUFFER_EMPTY";
        auto response="OK "+queue_.front();queue_.pop_front();return response;
    }
    if(c=="WRITE"&&t.size()==3)return legacy()?"ERR_NOT_SUPPORTED":write(t[1],t[2],v);
    if(c=="WRITE_LEGACY"&&t.size()==3)return legacy()?writeLegacy(t[1],t[2],v):"ERR_NOT_SUPPORTED";
    return "ERR_INVALID_COMMAND";
}
std::string CdptSession::write(const std::string& id,const std::string& pdu,const Vehicle& v){
    const std::string functional=extended()?"18DB33F1":"000007DF";
    const std::string engine=extended()?"18DA10F1":"000007E0";
    const std::string transmission=extended()?"18DA11F1":"000007E1";
    if(id!=functional&&id!=engine&&id!=transmission)return "ERR_INVALID_ADDRESS";
    // Private synthetic laboratory scratch DID: volatile RAM only.
    const bool benchRead=pdu=="22F1A0";
    const bool benchWrite=pdu.size()==10&&pdu.rfind("2EF1A0",0)==0&&
        std::all_of(pdu.begin()+6,pdu.end(),[](char c){return (c>='0'&&c<='9')||(c>='A'&&c<='F');});
    if(benchRead||benchWrite){
        if(id!=engine)return "ERR_INVALID_ADDRESS";
        if(!filters_.count(ecm()))return "ERR_NO_FLOW_CONTROL";
        if(v.fault==Fault::NoData)return "OK";
        if(v.fault!=Fault::None)return "ERR_FAILED";
        if(queue_.size()>=32)return "ERR_BUFFER_FULL";
        if(benchRead)queue_.push_back(ecm()+" 62F1A0"+first_write_bench_value_);
        else {
            queue_.push_back(ecm()+" 6EF1A0");
            first_write_bench_value_=pdu.substr(6);
        }
        return "OK";
    }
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
std::string CdptSession::writeLegacy(const std::string& header,const std::string& pdu,const Vehicle& v){
    const bool valid=protocol_==1?header=="616AF1":protocol_<=3?header=="686AF1":
        pdu.size()>=2&&pdu.size()<=14&&header=="C"+std::to_string(pdu.size()/2)+"33F1";
    if(!valid)return "ERR_INVALID_ADDRESS";
    static const std::set<std::string> reads{
        "0100","0120","0140","0101","0104","0105","010B",
        "010C","010D","010F","0110","0111","0113","011C","0142","0151",
        "020000","020200","020500","020C00","020D00","03","07",
        "050001","050101","050501","0600","0601","08000000000000",
        "0900","0901","0902","0903","0904","0905","0906","0907","0908",
        "0909","090A","090B","090C","090D","090E","090F"};
    if(!reads.count(pdu))return "ERR_NOT_SUPPORTED";
    if(filters_.empty())return "ERR_INVALID_FILTER";
    if(v.fault==Fault::NoData)return "OK";
    if(v.fault!=Fault::None)return "ERR_FAILED";
    std::vector<std::string> replies;
    ElmSession fixture(protocol_,false,{},[&](const std::vector<std::uint8_t>& bytes){
        if(bytes.size()<4||bytes.size()>10)return;
        if(!filters_.count(bytes[2]==0x10?"10":bytes[2]==0x11?"11":""))return;
        std::ostringstream hex;hex<<"LEGACY "<<std::uppercase<<std::hex<<std::setfill('0');
        for(std::size_t i=0;i<bytes.size();++i){
            if(i==3)hex<<' ';
            hex<<std::setw(2)<<unsigned(bytes[i]);
        }
        replies.push_back(hex.str());
    });
    fixture.exchange("ATSH"+header,v);
    fixture.exchange(pdu,v);
    if(queue_.size()+replies.size()>32)return "ERR_BUFFER_FULL";
    for(const auto& reply:replies)queue_.push_back(reply);
    return "OK";
}

}
