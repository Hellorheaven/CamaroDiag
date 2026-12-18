#pragma once
#include <cstdio>
#include <optional>
#include <string>
#include <string_view>

namespace cd::gmlan_envelope {
inline constexpr std::string_view command="--inspect-gmlan-envelope";
struct Preview {std::string direction,kind,raw;std::optional<std::string> history_body;};
// No address inference, request/response matching, transport or mutation.
inline std::optional<Preview> decode(std::string_view direction,std::string_view input) {
    if((direction!="tx"&&direction!="rx")||input.size()>16384)return std::nullopt;
    std::string raw;raw.reserve(8190);
    for(char c:input){
        if(c==' '||c=='\t'||c=='\r'||c=='\n')continue;
        if(c>='a'&&c<='f')c=static_cast<char>(c-'a'+'A');
        if(raw.size()==8190||!((c>='0'&&c<='9')||(c>='A'&&c<='F')))return std::nullopt;
        raw+=c;
    }
    if(raw.size()<2||raw.size()%2)return std::nullopt;
    const auto sid=raw.substr(0,2);
    std::string kind="UNCLASSIFIED";
    if(direction=="tx"){
        if(sid=="1A"&&raw.size()==4)kind="READ_1A_REQUEST";
        else if(sid=="22"&&raw.size()==6)kind="PARAMETER_22_REQUEST";
        else if(sid=="3B"&&raw.size()>=6&&raw.size()<=132)kind="PARAMETER_3B_REQUEST";
        else if(sid=="2E"&&raw.size()>=8&&raw.size()<=134)kind="PARAMETER_2E_REQUEST";
        else if(raw=="20")kind="NORMAL_20_REQUEST";
        else if(raw=="1201")kind="FAILURE_INDEX_REQUEST";
        else if(raw.size()==12&&raw.starts_with("1202"))kind="FAILURE_RECORD_REQUEST";
        else if(sid=="A9"&&raw.size()>=4)kind="DTC_REQUEST";
        else if(sid=="AE"&&raw.size()>=4)kind="CONTROL_AE_REQUEST";
        else if(sid=="2C"&&raw.size()>=4)kind="DYNAMIC_2C_REQUEST";
    }else{
        if(raw.size()==188&&raw.starts_with("5A29"))kind="HISTORY_BUFFER_CANDIDATE";
        else if(sid=="5A"&&raw.size()>=4)kind="READ_5A_REPLY";
        else if(sid=="62"&&raw.size()>=8&&raw.size()<=134)kind="PARAMETER_62_REPLY";
        else if(sid=="7B"&&raw.size()==4)kind="PARAMETER_7B_ACK";
        else if(sid=="6E"&&raw.size()==6)kind="PARAMETER_6E_ACK";
        else if(raw=="60")kind="NORMAL_60_ACK";
        else if(raw.size()>=6&&raw.size()<=262&&raw.starts_with("5201")&&
            (raw.substr(4,2)=="00"||raw.substr(4,2)=="01")&&(raw.size()-6)%8==0)
            kind="FAILURE_INDEX_REPLY_CANDIDATE";
        else if(raw.size()>=12&&raw.starts_with("5202"))kind="FAILURE_RECORD_REPLY_CANDIDATE";
        else if(sid=="E9")kind="DTC_REPLY_CANDIDATE";
        else if(sid=="EE")kind="CONTROL_EE_REPLY_CANDIDATE";
        else if(sid=="6C"&&raw.size()>=4)kind="DYNAMIC_6C_REPLY_CANDIDATE";
        else if(sid=="7F"&&raw.size()==6&&raw.substr(4,2)!="00"&&
            (raw.substr(2,2)=="1A"||raw.substr(2,2)=="A9"||raw.substr(2,2)=="AE"||
             raw.substr(2,2)=="2C"||raw.substr(2,2)=="12"||raw.substr(2,2)=="22"||
             raw.substr(2,2)=="3B"||raw.substr(2,2)=="2E"||raw.substr(2,2)=="20"))
            kind="NEGATIVE_REPLY";
    }
    Preview result{std::string(direction),kind,raw,std::nullopt};
    if(kind=="HISTORY_BUFFER_CANDIDATE")result.history_body=raw.substr(4);
    return result;
}
inline std::string json(const Preview&p){
    return "{\"schema\":\"camarodiag-gmlan-envelope-preview-v1\",\"direction\":\""+p.direction+
        "\",\"kind\":\""+p.kind+"\",\"raw_hex\":\""+p.raw+"\",\"candidate_history_body_hex\":"+
        (p.history_body?"\""+*p.history_body+"\"":"null")+
        ",\"paired\":false,\"layout_verified\":false,\"vehicle_verified\":false,\"permits_transmission\":false}";
}
struct ShapeComparison{std::string status,request_kind,response_kind;};
inline std::optional<ShapeComparison> compare(std::string_view tx,std::string_view rx){
    const auto request=decode("tx",tx),response=decode("rx",rx);
    if(!request||!response)return std::nullopt;
    const auto& q=request->raw;const auto& r=response->raw;
    const auto sid=q.substr(0,2);
    const bool supported=request->kind=="PARAMETER_22_REQUEST"||request->kind=="PARAMETER_3B_REQUEST"||
        request->kind=="PARAMETER_2E_REQUEST"||request->kind=="NORMAL_20_REQUEST"||
        (sid=="AE"&&(q=="AE00"||(q.size()>=6&&q.size()<=14&&q.substr(2,2)!="00")));
    std::string status="UNSUPPORTED";
    if(supported){
        status="MISMATCH";
        if(r.size()==6&&r.starts_with("7F"+sid)&&r.substr(4,2)!="00")
            status=r.substr(4,2)=="78"?"PENDING":"NEGATIVE";
        else if((sid=="22"&&r.size()>=8&&r.size()<=134&&r.starts_with("62"+q.substr(2,4)))||
            (sid=="3B"&&r=="7B"+q.substr(2,2))||(sid=="2E"&&r=="6E"+q.substr(2,4))||
            (sid=="AE"&&r=="EE"+q.substr(2,2))||(sid=="20"&&r=="60"))status="POSITIVE_SHAPE";
    }
    return ShapeComparison{status,request->kind,response->kind};
}
inline std::string comparison_json(const ShapeComparison& p){
    return "{\"schema\":\"camarodiag-gmlan-shape-comparison-v1\",\"status\":\""+p.status+
        "\",\"request_kind\":\""+p.request_kind+"\",\"response_kind\":\""+p.response_kind+
        "\",\"paired\":false,\"vehicle_verified\":false,\"permits_transmission\":false}";
}
inline int cli(int argc,char**argv){
    const auto p=(argc==4&&std::string_view(argv[1])==command)?decode(argv[2],argv[3]):std::nullopt;
    if(!p){std::fputs("Usage: --inspect-gmlan-envelope tx|rx DATA_HEX (assembled application payload only)\n",stderr);return 2;}
    std::puts(json(*p).c_str());return 0;
}
} // namespace cd::gmlan_envelope
