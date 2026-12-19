#pragma once
#include <cstdio>
#include <optional>
#include <string>
#include <string_view>
#include "gmlan_identity.hpp"

namespace cd::gmlan_envelope {
inline constexpr std::string_view command="--inspect-gmlan-envelope";
struct Preview {std::string direction,kind,raw;std::optional<std::string> history_body;};
// Input is canonical uppercase hex after decode's byte validation.
inline std::uint64_t boot_numeric_start(std::string_view raw) {
    std::uint64_t address=0;
    for(std::size_t i=4;i<12;++i){
        const auto c=raw[i];address=(address<<4)|unsigned(c<='9'?c-'0':c-'A'+10);
    }
    return address;
}
inline bool boot_transfer_shape(std::string_view raw) {
    return raw.size()>=14&&raw.size()<=8190&&raw.starts_with("36")&&
        boot_numeric_start(raw)+raw.size()/2-7<=0xffffffffu;
}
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
        else if(sid=="34"&&raw.size()==10)kind="BOOT_34_REFERENCE_REQUEST";
        else if(boot_transfer_shape(raw))kind="BOOT_36_REFERENCE_TRANSFER";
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
        else if(raw=="74")kind="BOOT_74_REFERENCE_REPLY";
        else if(raw=="76")kind="BOOT_76_REFERENCE_REPLY";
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
             raw.substr(2,2)=="3B"||raw.substr(2,2)=="2E"||raw.substr(2,2)=="20"||
             raw.substr(2,2)=="34"||raw.substr(2,2)=="36"))
            kind="NEGATIVE_REPLY";
    }
    Preview result{std::string(direction),kind,raw,std::nullopt};
    if(kind=="HISTORY_BUFFER_CANDIDATE")result.history_body=raw.substr(4);
    return result;
}
inline std::string json(const Preview&p){
    const bool redact=p.direction=="tx"&&p.raw.starts_with("36");
    return "{\"schema\":\"camarodiag-gmlan-envelope-preview-v1\",\"direction\":\""+p.direction+
        "\",\"kind\":\""+p.kind+"\",\"raw_hex\":\""+(redact?"":p.raw)+"\",\"candidate_history_body_hex\":" +
        (p.history_body?"\""+*p.history_body+"\"":"null")+
        ",\"paired\":false,\"layout_verified\":false,\"vehicle_verified\":false,\"permits_transmission\":false"+
        ",\"payload_redacted\":"+(redact?"true":"false")+",\"observed_payload_bytes\":"+
        (redact?std::to_string(p.raw.size()/2):"null")+"}";
}
struct BootObservation {
    std::string stage;
    std::optional<std::size_t> data_bytes;
    std::string numeric_destination;
    std::vector<int> overlapping,fully_covered;
};
inline BootObservation observe_boot(std::string_view raw) {
    if(raw.starts_with("34"))return {"DOWNLOAD_REQUEST",std::nullopt,"",{},{}};
    const std::uint64_t start=boot_numeric_start(raw);
    const std::size_t count=raw.size()/2-6;
    const std::uint64_t end=start+count;
    BootObservation b{"TRANSFER",count,start==0x40006000u?"BOOT_BUFFER_BASE":
        ((start>=0x28000u&&end<=0x38000u)||(start>=0x38000u&&end<=0x80000u))?
            "CALIBRATION_FILE_POSITION":"OTHER",{},{}};
    for(const auto& f:cd::gmlan::calibration_windows)if(start<std::uint64_t(f.address)+f.width&&end>f.address){
        b.overlapping.push_back(f.editor_number);
        if(start<=f.address&&end>=std::uint64_t(f.address)+f.width)b.fully_covered.push_back(f.editor_number);
    }
    return b;
}
struct ShapeComparison{std::string status,request_kind,response_kind;std::optional<BootObservation> boot;std::optional<std::uint32_t> boot_part;};
inline std::optional<ShapeComparison> compare(std::string_view tx,std::string_view rx){
    const auto request=decode("tx",tx),response=decode("rx",rx);
    if(!request||!response)return std::nullopt;
    const auto& q=request->raw;const auto& r=response->raw;
    const auto sid=q.substr(0,2);
    const bool boot=request->kind=="BOOT_34_REFERENCE_REQUEST"||request->kind=="BOOT_36_REFERENCE_TRANSFER";
    const bool c0=q=="1AC0";
    std::optional<std::uint32_t> part;
    if(c0&&r.size()==12&&r.starts_with("5AC0")){
        const auto n=boot_numeric_start(r);
        if(n>0&&n<0xffffffffu)part=static_cast<std::uint32_t>(n);
    }
    const bool supported=c0||boot||request->kind=="PARAMETER_22_REQUEST"||request->kind=="PARAMETER_3B_REQUEST"||
        request->kind=="PARAMETER_2E_REQUEST"||request->kind=="NORMAL_20_REQUEST"||
        (sid=="AE"&&(q=="AE00"||(q.size()>=6&&q.size()<=14&&q.substr(2,2)!="00")));
    std::string status="UNSUPPORTED";
    if(supported){
        status="MISMATCH";
        if(r.size()==6&&r.starts_with("7F"+sid)&&r.substr(4,2)!="00")
            status=r.substr(4,2)=="78"?"PENDING":"NEGATIVE";
        else if(part||(sid=="22"&&r.size()>=8&&r.size()<=134&&r.starts_with("62"+q.substr(2,4)))||
            (sid=="3B"&&r=="7B"+q.substr(2,2))||(sid=="2E"&&r=="6E"+q.substr(2,4))||
            (sid=="AE"&&r=="EE"+q.substr(2,2))||(sid=="20"&&r=="60")||
            (boot&&((sid=="34"&&r=="74")||(sid=="36"&&r=="76"))))status="POSITIVE_SHAPE";
    }
    return ShapeComparison{status,request->kind,response->kind,
        boot&&status=="POSITIVE_SHAPE"?std::optional<BootObservation>(observe_boot(q)):std::nullopt,part};
}
inline std::string number_array(const std::vector<int>& numbers){
    std::string out="[";
    for(auto number:numbers){if(out.size()>1)out+=",";out+=std::to_string(number);}
    return out+"]";
}
inline std::string boot_json(const BootObservation& b){
    return "{\"stage\":\""+b.stage+"\",\"data_bytes\":"+
        (b.data_bytes?std::to_string(*b.data_bytes):"null")+",\"numeric_destination\":"+
        (b.numeric_destination.empty()?"null":"\""+b.numeric_destination+"\"")+
        ",\"overlapping_editor_numbers\":"+number_array(b.overlapping)+
        ",\"fully_covered_editor_numbers\":"+number_array(b.fully_covered)+
        ",\"persistence_verified\":false,\"physical_destination_verified\":false,\"permits_writing\":false}";
}
inline std::string comparison_json(const ShapeComparison& p){
    return "{\"schema\":\"camarodiag-gmlan-shape-comparison-v1\",\"status\":\""+p.status+
        "\",\"request_kind\":\""+p.request_kind+"\",\"response_kind\":\""+p.response_kind+
        "\",\"paired\":false,\"vehicle_verified\":false,\"permits_transmission\":false,\"boot_observation\":"+
        (p.boot?boot_json(*p.boot):"null")+",\"boot_part\":"+(p.boot_part?
        "{\"part_number\":"+std::to_string(*p.boot_part)+",\"matches_reference\":"+
        (*p.boot_part==cd::gmlan::reference_boot_part?"true":"false")+",\"boot_state_verified\":false,\"permits_writing\":false}":"null")+"}";
}
inline int cli(int argc,char**argv){
    const auto p=(argc==4&&std::string_view(argv[1])==command)?decode(argv[2],argv[3]):std::nullopt;
    if(!p){std::fputs("Usage: --inspect-gmlan-envelope tx|rx DATA_HEX (assembled application payload only)\n",stderr);return 2;}
    std::puts(json(*p).c_str());return 0;
}
} // namespace cd::gmlan_envelope
