#include "vci_session.hpp"
#include <algorithm>
#include <regex>
#include <sstream>
#include <stdexcept>

namespace cd::sim {
VciSession::VciSession(unsigned fixed_protocol):fixed_(fixed_protocol){
    if(fixed_&&(fixed_<6||fixed_>9))throw std::invalid_argument("CDVCI/1 classic CAN only");
}
std::string VciSession::exchange(const std::string& raw,const Vehicle& v){
    if(raw.empty()||raw.size()>512||std::any_of(raw.begin(),raw.end(),[](unsigned char c){return c<32||c>126;})||
       v.rpm<0||v.rpm>8000||v.coolant_c< -40||v.coolant_c>215||v.speed_kmh<0||v.speed_kmh>255)
        return "ERR_INVALID_COMMAND\r>";
    return process(raw,v)+"\r>";
}
std::string VciSession::process(const std::string& raw,const Vehicle& v){
    if(raw=="HELLO"){identified_=true;return "OK CDVCI/1 SYNTHETIC CAN";}
    if(!identified_)return "ERR_HELLO_REQUIRED";
    if(raw=="CAPS")return "OK CLASSIC_CAN ISO_TP_READ FRAME_BATCH NO_HARDWARE";
    if(raw=="STATUS")return "OK "+std::string(channel_?"OPEN":"CLOSED")+" SEQUENCE="+std::to_string(sequence_);
    if(raw=="CLOSE"){
        if(!channel_)return "ERR_CHANNEL_NOT_OPEN";
        channel_.reset();return "OK";
    }
    static const std::regex open("OPEN (11|29) (250000|500000)");
    static const std::regex frame("FRAME ([tT][0-9A-Fa-f]{5,25})");
    static const std::regex output("[tT][0-9A-F]{5,25}");
    std::smatch match;
    if(std::regex_match(raw,match,open)){
        if(channel_)return "ERR_CHANNEL_IN_USE";
        const bool ext=match[1]=="29",fast=match[2]=="500000";
        const unsigned protocol=fast?(ext?7:6):(ext?9:8);
        if(fixed_&&protocol!=fixed_)return "ERR_INVALID_CONFIGURATION";
        auto candidate=std::make_unique<SlcanSession>(protocol);
        if(candidate->exchange(fast?"S6":"S5",v)!="\r"||candidate->exchange("O",v)!="\r")
            return "ERR_FAILED";
        extended_=ext;channel_=std::move(candidate);return "OK";
    }
    if(!std::regex_match(raw,match,frame))return "ERR_INVALID_COMMAND";
    if(!channel_)return "ERR_CHANNEL_NOT_OPEN";
    const auto request=match[1].str();
    if((request[0]=='T')!=extended_)return "ERR_INVALID_CONFIGURATION";
    const auto reply=channel_->exchange(request,v);
    ++sequence_;
    if(reply=="\a")return "ERR_FRAME_REFUSED";
    const std::string ack=extended_?"Z\r":"z\r";
    auto fail=[&](){channel_.reset();return std::string("ERR_FAILED");};
    if(reply.rfind(ack,0)!=0||reply.back()!='\r')return fail();
    std::istringstream input(reply.substr(ack.size()));
    std::vector<std::string> frames;
    for(std::string line;std::getline(input,line,'\r');){
        if(!std::regex_match(line,output)||frames.size()>=64)return fail();
        frames.push_back(line);
    }
    std::string result="OK FRAME "+std::to_string(sequence_)+" "+std::to_string(frames.size());
    for(const auto& record:frames)result+=" "+record;
    return result;
}
}
