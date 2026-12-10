#include "elm_session.hpp"
#include <algorithm>
#include <cctype>
#include <iomanip>
#include <map>
#include <sstream>
#include <stdexcept>
#include <utility>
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
bool matches_filter(const std::string& pattern,const std::string& id){
    if(pattern.empty())return true;
    if(pattern.size()!=id.size())return false;
    for(std::size_t i=0;i<id.size();++i)if(pattern[i]!='X'&&pattern[i]!=id[i])return false;
    return true;
}
bool is_filter(const std::string& s){
    return !s.empty()&&std::all_of(s.begin(),s.end(),[](char c){
        return (c>='0'&&c<='9')||(c>='A'&&c<='F')||c=='X';
    });
}
Bytes bitmap(unsigned mode,unsigned base,const std::vector<unsigned>& ids){
    Bytes b{static_cast<std::uint8_t>(mode+0x40),static_cast<std::uint8_t>(base),0,0,0,0};
    for(auto id:ids)if(id>base&&id<=base+32){
        const auto i=id-base-1;b[2+i/8]|=static_cast<std::uint8_t>(0x80>>(i%8));
    }
    return b;
}
Bytes performance_bytes(bool diesel){
    std::vector<unsigned> words{40000,120,12,6,1,0};
    words.resize(diesel?18:16,0);
    Bytes b;
    for(auto word:words){b.push_back(static_cast<std::uint8_t>(word>>8));b.push_back(static_cast<std::uint8_t>(word&255));}
    return b;
}
Bytes performance_record(bool diesel){
    auto body=performance_bytes(diesel);
    Bytes b{0x49,static_cast<std::uint8_t>(diesel?11:8),static_cast<std::uint8_t>(body.size()/2)};
    b.insert(b.end(),body.begin(),body.end());return b;
}
Bytes identifier_bytes(bool regulation){
    const std::string text=regulation?"SIM-REG-0001":"SIM-ECU-0001";
    Bytes b(17-text.size(),0);
    b.insert(b.end(),text.begin(),text.end());return b;
}
Bytes name_record(bool tcm){
    Bytes b{0x49,10,1};
    const std::string acronym=tcm?"TCM1":"ECM1";
    std::string description=tcm?"SIMULATED TCM":"SIMULATED ECM";
    description.resize(15,'\0');
    b.insert(b.end(),acronym.begin(),acronym.end());b.push_back('-');
    b.insert(b.end(),description.begin(),description.end());return b;
}
std::uint8_t u8(int n){return static_cast<std::uint8_t>(std::clamp(n,0,255));}
}
const char* fault_name(Fault fault){
    switch(fault){
        case Fault::None:return "NONE";
        case Fault::NoData:return "NO_DATA";
        case Fault::BusError:return "BUS_ERROR";
        case Fault::UnableToConnect:return "UNABLE_TO_CONNECT";
        case Fault::Stopped:return "STOPPED";
    }
    return "UNKNOWN";
}
ElmSession::ElmSession(unsigned fixed_protocol,bool stn,CanRecord record,LegacyRecord legacy_record):fixed_protocol_(fixed_protocol),stn_(stn),can_record_(std::move(record)),legacy_record_(std::move(legacy_record)){
    if(fixed_protocol_>9)throw std::invalid_argument("unsupported synthetic ELM protocol");
    defaults();
}
void ElmSession::defaults(){
    echo_=true;spaces_=true;headers_=false;linefeeds_=false;automatic_=true;
    select_protocol(initial_protocol(),true);last_.clear();
}
void ElmSession::select_protocol(unsigned number,bool automatic){
    protocol_=number;automatic_=automatic;priority_=0x18;
    header_=number==1?"616AF1":number==2||number==3?"686AF1":number==4||number==5?"C233F1":extended()?"18DB33F1":"7DF";filter_.clear();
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
std::string ElmSession::format(const Bytes& pdu,bool tcm)const{
    if(pdu.empty())return "NO DATA";
    if(legacy()){
        if(pdu.size()>7)return "NO DATA";
        Bytes frame{static_cast<std::uint8_t>(protocol_==1?0x41:protocol_<=3?0x48:0x80|pdu.size()),
            static_cast<std::uint8_t>(protocol_<=3?0x6B:0xF1),static_cast<std::uint8_t>(tcm?0x11:0x10)};
        frame.insert(frame.end(),pdu.begin(),pdu.end());
        if(legacy_record_)legacy_record_(frame);
        if(!headers_)return render(pdu,spaces_);
        unsigned check=0;
        if(protocol_>=3){for(auto b:frame)check=(check+b)&255;}
        else{check=255;for(auto b:frame){check^=b;for(int i=0;i<8;i++)check=((check<<1)^((check&128)?0x1D:0))&255;}check^=255;}
        frame.push_back(static_cast<std::uint8_t>(check));return render(frame,spaces_);
    }
    const std::string responder=extended()?(tcm?"18DAF111":"18DAF110"):(tcm?"7E9":"7E8");
    if(can_record_)can_record_(responder,pdu);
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
std::string ElmSession::stn_command(const std::string& c){
    if(!stn_)return "?";
    static const std::string presets[]={"11","12","22","24","25","33","34","35","36"};
    static const char* rates[]={"41600","10400","10400","10400","10400","500000","500000","250000","250000"};
    if(c=="STI")return "STN SIMULATION ONLY";
    if(c=="STDI")return "CamaroDiag virtual STN interface";
    if(c=="STMFR")return "CamaroDiag";
    if(c=="STPR")return automatic_?"?":presets[protocol_-1];
    if(c=="STPBRR")return automatic_?"?":rates[protocol_-1];
    if(c.size()==5&&c.rfind("STP",0)==0){
        for(unsigned n=1;n<=9;++n){
            if(c.substr(3)!=presets[n-1])continue;
            if(!accepts(n))return "?";
            select_protocol(n,false);return "OK";
        }
    }
    return "?";
}
std::string ElmSession::process(const std::string& c,const Vehicle& v){
    if(c.rfind("ST",0)==0)return stn_command(c);
    if(c=="ATZ"||c=="ATWS"||c=="ATD"){defaults();return c=="ATD"?"OK":"ELM327 v1.5";}
    if(c=="ATI")return "ELM327 v1.5";
    if(c=="AT@1")return "CamaroDiag SIMULATOR";
    if(c=="AT@2")return "SIMULATION ONLY";
    if(c=="ATRV")return "13.8V";
    if(c=="ATDP"){
        static const char* names[]={"","SAE J1850 PWM","SAE J1850 VPW","ISO 9141-2","ISO 14230-4 (KWP 5BAUD)","ISO 14230-4 (KWP FAST)"};
        return std::string(automatic_?"AUTO, ":"")+(legacy()?std::string(names[protocol_]):
            std::string("ISO 15765-4 (CAN ")+(extended()?"29":"11")+"/"+(protocol_<=7?"500":"250")+")");
    }
    if(c=="ATDPN")return std::string(automatic_?"A":"")+std::to_string(protocol_);
    if(c=="ATSP0"||c=="ATTP0"){select_protocol(initial_protocol(),true);return "OK";}
    if((c.rfind("ATSP",0)==0||c.rfind("ATTP",0)==0)&&
        (c.size()==5||(c.size()==6&&c[4]=='A'))&&c.back()>='1'&&c.back()<='9'){
        const auto n=static_cast<unsigned>(c.back()-'0');
        if(!accepts(n))return "?";
        select_protocol(n,c.size()==6);return "OK";
    }
    if(c=="ATPC"){last_.clear();return "OK";}
    if(c=="ATIGN")return "ON";
    if(c=="ATCS")return legacy()?"?":"T:00 R:00";
    if(c=="ATAR"){filter_.clear();return "OK";}
    if(c=="ATCRA"){if(legacy())return "?";filter_.clear();return "OK";}
    if(c=="ATSI")return protocol_==3||protocol_==4?"OK":"?";
    if(c=="ATFI")return protocol_==5?"OK":"?";
    if(legacy()&&c.size()==10&&c.rfind("ATSH",0)==0&&ishex(c.substr(4))){header_=c.substr(4);return "OK";}
    if(!legacy()&&!extended()&&c.size()==7&&c.rfind("ATSH",0)==0&&ishex(c.substr(4))&&c[4]<='7'){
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
    if(c.rfind("ATCRA",0)==0&&is_filter(c.substr(5))&&
        ((!legacy()&&!extended()&&c.size()==8&&(c[5]<='7'||c[5]=='X'))||
         (extended()&&c.size()==13&&(c[5]<='1'||c[5]=='X')))){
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
            "0105","010B","010C","010D","010F","0110","0111","0113","011C","0142","0151",
            "03","07","0A","0600","0800","0900","0906"};
        if(c.back()!='0'&&(!legacy()||read!="0906")&&std::find(single_frame_reads.begin(),single_frame_reads.end(),read)!=single_frame_reads.end())
            return diagnostic(read,v,static_cast<unsigned>(std::stoul(c.substr(c.size()-1),nullptr,16)));
        return "?";
    }
    if(!ishex(c)||c.size()%2!=0||c.size()<2)return "?";
    return diagnostic(c,v);
}
std::string ElmSession::diagnostic(const std::string& c,const Vehicle& v,unsigned max_replies)const{
    switch(v.fault){
        case Fault::None:break;
        case Fault::NoData:return "NO DATA";
        case Fault::BusError:return "BUS ERROR";
        case Fault::UnableToConnect:return "UNABLE TO CONNECT";
        case Fault::Stopped:return "STOPPED";
        default:return "?";
    }
    const std::string functional=extended()?"18DB33F1":"7DF";
    const std::string physical=extended()?"18DA10F1":"7E0";
    const std::string responder=extended()?"18DAF110":"7E8";
    const std::string tcm_request=extended()?"18DA11F1":"7E1";
    const std::string tcm_response=extended()?"18DAF111":"7E9";
    bool admitted=legacy()?(protocol_==1?header_=="616AF1":protocol_<=3?header_=="686AF1":
        header_.size()==6&&header_[0]=='C'&&header_[1]>='0'&&header_[1]<='7'&&header_.substr(2)=="33F1"):
        (header_==functional||header_==physical)&&matches_filter(filter_,responder);
    std::vector<std::string> rows;
    if(admitted){auto s=engine_read(c,v);if(s!="NO DATA")rows.push_back(s);}
    if(v.transmission&&(legacy()?admitted:(header_==functional||header_==tcm_request)&&matches_filter(filter_,tcm_response))){
        auto s=transmission_read(c,v);if(s!="NO DATA")rows.push_back(s);
    }
    std::string out;
    for(std::size_t i=0;i<rows.size()&&(!max_replies||i<max_replies);++i){if(!out.empty())out+='\r';out+=rows[i];}
    return out.empty()?"NO DATA":out;
}
std::string ElmSession::transmission_read(const std::string& c,const Vehicle& v)const{
    if(c=="0100")return format(bitmap(1,0,{1,13}),true);
    if(c=="0101")return format({0x41,1,0,0,0,0},true);
    if(c=="010D")return format({0x41,13,u8(v.speed_kmh)},true);
    if(!legacy()&&c=="0900")return format(bitmap(9,0,{10}),true);
    if(!legacy()&&c=="090A")return format(name_record(true),true);
    if(c=="03"||c=="07"||(!legacy()&&c=="0A")){
        Bytes b{static_cast<std::uint8_t>(c=="03"?0x43:c=="07"?0x47:0x4A),0};
        if(legacy())b.resize(7,0);
        return format(b,true);
    }
    return "NO DATA";
}
std::string ElmSession::engine_read(const std::string& c,const Vehicle& v)const{
    if(legacy()){
        auto numbered=[&](unsigned type,const Bytes& data){
            std::string out;
            for(std::size_t i=0;i<data.size();i+=4){
                Bytes b{0x49,static_cast<std::uint8_t>(type),static_cast<std::uint8_t>(i/4+1)};
                b.insert(b.end(),data.begin()+i,data.begin()+std::min(data.size(),i+4));
                if(!out.empty())out+='\r';out+=format(b);
            }
            return out;
        };
        if(c=="03")return format({0x43,static_cast<std::uint8_t>(v.engine_dtc?3:0),0,0,0,0,0});
        if(c=="07")return format({0x47,0,0,0,0,0,0});
        if(c=="0A"||c=="0800")return "NO DATA";
        if(c=="0600")return format({0x46,0,0x80,0,0,0,0});
        if(c=="0601")return format({0x46,1,1,0,1,0,2});
        if(c=="050001"&&!v.research_diesel)return format({0x45,0,1,0x88,0,0,0});
        if(c=="050101"&&!v.research_diesel)return format({0x45,1,1,0x5A});
        if(c=="050501"&&!v.research_diesel)return format({0x45,5,1,40,50,100});
        if(c=="0900")return format({0x49,0,1,static_cast<std::uint8_t>(v.research_diesel?0xFE:0xFF),
            static_cast<std::uint8_t>(v.research_diesel?0xFE:0xDE),0,0});
        if(c=="0907")return format({0x49,7,static_cast<std::uint8_t>(v.research_diesel?9:8)});
        if(c=="0908"||c=="090B"){
            if((c=="090B")!=v.research_diesel)return "NO DATA";
            return numbered(v.research_diesel?11:8,performance_bytes(v.research_diesel));
        }
        if(c=="090C"||c=="090E")return format({0x49,static_cast<std::uint8_t>(c=="090C"?12:14),5});
        if(c=="090D"||c=="090F"){
            Bytes body{0,0,0};const auto id=identifier_bytes(c=="090F");
            body.insert(body.end(),id.begin(),id.end());return numbered(c=="090F"?15:13,body);
        }
        if(c=="0909")return format({0x49,9,5});
        if(c=="090A"){const auto pdu=name_record(false);return numbered(10,Bytes(pdu.begin()+3,pdu.end()));}
        if(c=="0901")return format({0x49,1,5});
        if(c=="0903")return format({0x49,3,4});
        if(c=="0905")return format({0x49,5,1});
        if(c=="0902"){Bytes b{0,0,0};const std::string vin="1G1ZZZZZ0C0000001";b.insert(b.end(),vin.begin(),vin.end());return numbered(2,b);}
        if(c=="0904"){const std::string id="CDSIM00000000001";return numbered(4,Bytes(id.begin(),id.end()));}
        if(c=="0906")return numbered(6,{0,0,0,0});
        if(c=="08000000000000")return format({0x48,0,0,static_cast<std::uint8_t>(v.research_diesel?0xE0:0),0,0,0});
    }
    // Fixed synthetic freeze frame. Never copies the current live values.
    if(c=="020200")return format({0x42,2,0,static_cast<std::uint8_t>(v.engine_dtc?3:0),0});
    if(v.engine_dtc){
        if(c=="020000")return format({0x42,0,0,0x48,0x18,0,0});
        if(c=="020500")return format({0x42,5,0,130});
        if(c=="020C00")return format({0x42,12,0,12,128});
        if(c=="020D00")return format({0x42,13,0,0});
    }
    // No dispatch, forwarding, real ECU identity, programming, or reset.
    // Mode 08 inventory in research mode is an intentionally synthetic
    // advertisement used to observe third-party commands. All actions
    // return NO DATA, including undocumented TIDs and OEM routines.
    if(c=="0800")return format(bitmap(8,0,v.research_diesel?std::vector<unsigned>{1,2,3}:std::vector<unsigned>{}));
    if(c.rfind("08",0)==0||c=="04")return "NO DATA";
    if(c=="03")return v.engine_dtc?format({0x43,1,3,0}):format({0x43,0});
    if(c=="07")return format({0x47,0});
    if(c=="0A")return format({0x4A,0});
    if(c=="0600")return format(bitmap(6,0,v.research_diesel?std::vector<unsigned>{}:std::vector<unsigned>{1}));
    if(c=="0601"&&!v.research_diesel)return format({0x46,1,1,0x24,0,100,0,0,0,200});
    if(c=="0900")return format(bitmap(9,0,{2,4,6,10,13,15,16,17,18,v.research_diesel?11u:8u}));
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
    if(!legacy()&&c=="090A")return format(name_record(false));
    if(!legacy()&&(c=="090D"||c=="090F")){
        Bytes b{0x49,static_cast<std::uint8_t>(c=="090F"?15:13),1};
        const auto id=identifier_bytes(c=="090F");b.insert(b.end(),id.begin(),id.end());return format(b);
    }
    if(!legacy()&&c=="0910")return format({0x49,0x10,1,2});
    if(!legacy()&&c=="0911"){
        Bytes b{0x49,0x11,1};const std::string text="GTR_001.002";
        b.insert(b.end(),text.begin(),text.end());return format(b);
    }
    if(!legacy()&&c=="0912")return format({0x49,0x12,1,0x09,0x56});
    if(!legacy()&&(c=="0908"||c=="090B"))return (c=="090B")==v.research_diesel?format(performance_record(v.research_diesel)):"NO DATA";
    if(c.size()!=4||c.rfind("01",0)!=0)return "NO DATA";
    const auto pid=static_cast<unsigned>(std::stoul(c.substr(2),nullptr,16));
    std::vector<unsigned> supported{1,4,5,11,12,13,15,16,17,28,32};
    if(!v.research_diesel)supported.push_back(19);
    if(pid==0)return format(bitmap(1,0,supported));
    if(pid==32)return format(bitmap(1,32,{64}));
    if(pid==64)return format(bitmap(1,64,{66,81}));
    Bytes b{0x41,static_cast<std::uint8_t>(pid)};
    const auto rpm=static_cast<unsigned>(std::clamp(v.rpm,0,16383))*4u;
    switch(pid){
        case 1:b.insert(b.end(),{static_cast<std::uint8_t>(v.engine_dtc?0x81:0),static_cast<std::uint8_t>(v.research_diesel?8:0),0,0});break;
        case 4:b.push_back(50);break;
        case 5:b.push_back(u8(std::clamp(v.coolant_c,-40,215)+40));break;
        case 11:b.push_back(35);break;
        case 12:b.insert(b.end(),{static_cast<std::uint8_t>(rpm>>8),static_cast<std::uint8_t>(rpm)});break;
        case 13:b.push_back(u8(v.speed_kmh));break;
        case 15:b.push_back(65);break;
        case 16:b.insert(b.end(),{1,244});break;
        case 17:b.push_back(25);break;
        case 19:if(v.research_diesel)return "NO DATA";b.push_back(1);break;
        case 28:b.push_back(6);break;
        case 66:b.insert(b.end(),{0x35,0xE8});break;
        case 81:b.push_back(v.research_diesel?4:1);break;
        default:return "NO DATA";
    }
    return format(b);
}
}
