#include "elm_session.hpp"
#include <algorithm>
#include <cctype>
#include <iomanip>
#include <map>
#include <sstream>
namespace cd::sim {
namespace {
using Bytes=std::vector<std::uint8_t>;
std::string hex(unsigned n,unsigned width=2){
    std::ostringstream s;s<<std::uppercase<<std::hex<<std::setw(width)<<std::setfill('0')<<n;return s.str();
}
std::string render(const Bytes& p,bool spaces){
    std::string out;
    for(auto b:p){if(spaces&&!out.empty())out+=' ';out+=hex(b);}
    return out;
}
bool ishex(const std::string& s){
    return !s.empty()&&std::all_of(s.begin(),s.end(),[](char c){return (c>='0'&&c<='9')||(c>='A'&&c<='F');});
}
Bytes bitmap(unsigned mode,unsigned base,const std::vector<unsigned>& ids){
    Bytes b{static_cast<std::uint8_t>(mode+0x40),static_cast<std::uint8_t>(base),0,0,0,0};
    for(auto id:ids)if(id>base&&id<=base+32){
        const auto i=id-base-1;b[2+i/8]|=static_cast<std::uint8_t>(0x80>>(i%8));
    }
    return b;
}
std::uint8_t u8(int n){return static_cast<std::uint8_t>(std::clamp(n,0,255));}
}
void ElmSession::defaults(){
    echo_=true;spaces_=true;headers_=false;linefeeds_=false;automatic_=true;
    select_protocol(6,true);last_.clear();
}
void ElmSession::select_protocol(unsigned number,bool automatic){
    protocol_=number;automatic_=automatic;priority_=0x18;
    header_=extended()?"18DB33F1":"7DF";filter_.clear();
}
std::string ElmSession::exchange(const std::string& raw,const Vehicle& vehicle){
    if(raw.size()>512)return "?\r>";
    std::string command;
    for(unsigned char c:raw){
        if(c==' '||c=='\t')continue;
        if(c<32||c>126)return "?\r>";
        command+=static_cast<char>(std::toupper(c));
    }
    if(command.empty()){
        if(last_.empty())return "\r>";
        command=last_;
    }
    const auto previous_echo=echo_;
    std::string reply=process(command,vehicle);
    // Reset clears repeat history; never allow a reset to repeat prior data.
    if(command!="ATZ"&&command!="ATWS"&&command!="ATD"&&command!="ATPC")last_=command;
    const std::string sep=linefeeds_?"\r\n":"\r";
    std::string out;
    if(previous_echo)out+=command+sep;
    for(char c:reply){if(c=='\r')out+=sep;else out+=c;}
    return out+sep+">";
}
std::string ElmSession::format(const Bytes& pdu)const{
    if(pdu.empty())return "NO DATA";
    const std::string responder=extended()?"18DAF110":"7E8";
    if(!headers_&&pdu.size()<=7)return render(pdu,spaces_);
    if(headers_&&pdu.size()<=7){
        Bytes frame{static_cast<std::uint8_t>(pdu.size())};
        frame.insert(frame.end(),pdu.begin(),pdu.end());
        return responder+(spaces_?" ":"")+render(frame,spaces_);
    }
    std::string out;
    std::size_t offset=0;unsigned seq=0;
    if(!headers_)out=hex(static_cast<unsigned>(pdu.size()),3)+"\r";
    while(offset<pdu.size()){
        const auto count=std::min<std::size_t>(seq==0?6:7,pdu.size()-offset);
        Bytes frame;
        if(headers_){
            if(seq==0)frame={static_cast<std::uint8_t>(0x10|(pdu.size()>>8)),static_cast<std::uint8_t>(pdu.size())};
            else frame={static_cast<std::uint8_t>(0x20|(seq&15))};
            if(seq)out+='\r';
            out+=responder;if(spaces_)out+=' ';
        }else{
            if(seq)out+='\r';
            out+=hex(seq&15,1)+": ";
        }
        frame.insert(frame.end(),pdu.begin()+offset,pdu.begin()+offset+count);
        out+=render(frame,spaces_);
        offset+=count;++seq;
    }
    return out;
}
std::string ElmSession::process(const std::string& c,const Vehicle& v){
    if(c=="ATZ"||c=="ATWS"||c=="ATD"){defaults();return c=="ATD"?"OK":"ELM327 v1.5";}
    if(c=="ATI")return "ELM327 v1.5";
    if(c=="AT@1")return "CamaroDiag SIMULATOR";
    if(c=="AT@2")return "SIMULATION ONLY";
    if(c=="ATRV")return "13.8V";
    if(c=="ATDP")return std::string(automatic_?"AUTO, ":"")+"ISO 15765-4 (CAN "+(extended()?"29":"11")+"/"+(protocol_<=7?"500":"250")+")";
    if(c=="ATDPN")return std::string(automatic_?"A":"")+std::to_string(protocol_);
    if(c=="ATSP0"||c=="ATTP0"){select_protocol(6,true);return "OK";}
    if((c.rfind("ATSP",0)==0||c.rfind("ATTP",0)==0)&&
        (c.size()==5||(c.size()==6&&c[4]=='A'))&&c.back()>='6'&&c.back()<='9'){
        select_protocol(static_cast<unsigned>(c.back()-'0'),c.size()==6);return "OK";
    }
    if(c=="ATPC"){last_.clear();return "OK";}
    if(c=="ATIGN")return "ON";
    if(c=="ATCS")return "T:00 R:00";
    if(c=="ATCRA"){filter_.clear();return "OK";}
    if(!extended()&&c.size()==7&&c.rfind("ATSH",0)==0&&ishex(c.substr(4))&&c[4]<='7'){
        header_=c.substr(4);return "OK";
    }
    if(extended()&&c.size()==6&&c.rfind("ATCP",0)==0&&ishex(c.substr(4))&&c[4]<='1'){
        priority_=static_cast<unsigned>(std::stoul(c.substr(4),nullptr,16));
        header_=hex(priority_)+header_.substr(header_.size()-6);return "OK";
    }
    if(extended()&&c.size()==10&&c.rfind("ATSH",0)==0&&ishex(c.substr(4))){
        header_=hex(priority_)+c.substr(4);return "OK";
    }
    if(extended()&&c.size()==12&&c.rfind("ATSH",0)==0&&ishex(c.substr(4))&&c[4]<='1'){
        header_=c.substr(4);priority_=static_cast<unsigned>(std::stoul(header_.substr(0,2),nullptr,16));return "OK";
    }
    if(c.rfind("ATCRA",0)==0&&ishex(c.substr(5))&&
        ((!extended()&&c.size()==8&&c[5]<='7')||(extended()&&c.size()==13&&c[5]<='1'))){
        filter_=c.substr(5);return "OK";
    }
    if(c.size()==4&&(c.back()=='0'||c.back()=='1')){
        const bool on=c.back()=='1';
        if(c.rfind("ATE",0)==0){echo_=on;return "OK";}
        if(c.rfind("ATL",0)==0){linefeeds_=on;return "OK";}
        if(c.rfind("ATS",0)==0){spaces_=on;return "OK";}
        if(c.rfind("ATH",0)==0){headers_=on;return "OK";}
    }
    // Only cosmetic/automatic timing options are acknowledged. Raw CAN
    // mode and nonstandard routing are intentionally not emulated.
    if(c=="ATAL"||c=="ATNL"||c=="ATCAF1"||c=="ATCFC1"||
        c=="ATAT0"||c=="ATAT1"||c=="ATAT2"||
        (c.size()==6&&c.rfind("ATST",0)==0&&ishex(c.substr(4))))return "OK";
    if(c.rfind("AT",0)==0||c.rfind("ST",0)==0)return "?";
    if(ishex(c)&&c.size()%2!=0){
        const auto read=c.substr(0,c.size()-1);
        static const std::vector<std::string> single_frame_reads{"0100","0120","0140","0101","0104",
            "0105","010B","010C","010D","010F","0110","0111","011C","0142","0151",
            "03","07","0A","0600","0800","0900","0906"};
        if(c.back()!='0'&&std::find(single_frame_reads.begin(),single_frame_reads.end(),read)!=single_frame_reads.end())
            return process(read,v);
        return "?";
    }
    if(!ishex(c)||c.size()%2!=0||c.size()<2)return "?";
    const std::string functional=extended()?"18DB33F1":"7DF";
    const std::string physical=extended()?"18DA10F1":"7E0";
    const std::string responder=extended()?"18DAF110":"7E8";
    if((header_!=functional&&header_!=physical)||(!filter_.empty()&&filter_!=responder))return "NO DATA";
    // No dispatch, forwarding, real ECU identity, programming, or reset.
    // Mode 08 inventory in research mode is an intentionally synthetic
    // advertisement used to observe third-party commands. All actions
    // return NO DATA, including undocumented TIDs and OEM routines.
    if(c=="0800")return format(bitmap(8,0,v.research_diesel?std::vector<unsigned>{1,2,3}:std::vector<unsigned>{}));
    if(c.rfind("08",0)==0||c=="04")return "NO DATA";
    if(c=="03")return format({0x43,0});
    if(c=="07")return format({0x47,0});
    if(c=="0A")return format({0x4A,0});
    if(c=="0600")return format(bitmap(6,0,{}));
    if(c=="0900")return format(bitmap(9,0,{2,4,6}));
    if(c=="0902"){
        Bytes b{0x49,2,1};
        const std::string vin="1G1ZZZZZ0C0000001";
        b.insert(b.end(),vin.begin(),vin.end());return format(b);
    }
    if(c=="0904"){
        Bytes b{0x49,4,1};const std::string id="CDSIM00000000001";
        b.insert(b.end(),id.begin(),id.end());return format(b);
    }
    if(c=="0906")return format({0x49,6,1,0,0,0,0});
    if(c.size()!=4||c.rfind("01",0)!=0)return "NO DATA";
    const auto pid=static_cast<unsigned>(std::stoul(c.substr(2),nullptr,16));
    const std::vector<unsigned> supported{1,4,5,11,12,13,15,16,17,28,32};
    if(pid==0)return format(bitmap(1,0,supported));
    if(pid==32)return format(bitmap(1,32,{64}));
    if(pid==64)return format(bitmap(1,64,{66,81}));
    Bytes b{0x41,static_cast<std::uint8_t>(pid)};
    const auto rpm=static_cast<unsigned>(std::clamp(v.rpm,0,16383))*4u;
    switch(pid){
        case 1:b.insert(b.end(),{0,0,0,0});break;
        case 4:b.push_back(50);break;
        case 5:b.push_back(u8(std::clamp(v.coolant_c,-40,215)+40));break;
        case 11:b.push_back(35);break;
        case 12:b.insert(b.end(),{static_cast<std::uint8_t>(rpm>>8),static_cast<std::uint8_t>(rpm)});break;
        case 13:b.push_back(u8(v.speed_kmh));break;
        case 15:b.push_back(65);break;
        case 16:b.insert(b.end(),{1,244});break;
        case 17:b.push_back(25);break;
        case 28:b.push_back(6);break;
        case 66:b.insert(b.end(),{0x35,0xE8});break;
        case 81:b.push_back(v.research_diesel?4:1);break;
        default:return "NO DATA";
    }
    return format(b);
}
}
