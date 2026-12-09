#include "connector_discovery.hpp"
#include "../../../firmware/esp32s3/src/binary_frame.h"
#include <algorithm>
#include <limits>
#include <stdexcept>
#include <utility>

namespace cd::usbdiscovery {
namespace {
constexpr std::array<std::string_view,3> commands{"PING","CAPS","STATUS"};
constexpr std::array<std::string_view,3> expected{
    "PONG CamaroDiagConnectors 0.1.0",
    "CAPS hs_can=disabled sw_can=disabled eeprom_read=disabled eeprom_write=disabled ecu_flash=disabled j2534=disabled",
    "STATUS mode=prototype write=disabled"};
constexpr std::array<std::string_view,6> names{"hs_can","sw_can","eeprom_read","eeprom_write","ecu_flash","j2534"};
unsigned index(Op op){
    const auto n=static_cast<unsigned>(op);
    if(n<1||n>3)throw std::invalid_argument("Unsupported discovery operation");
    return n-1;
}
void require(bool ok,const char* why){if(!ok)throw std::invalid_argument(why);}
void printable(std::string_view text){
    require(std::all_of(text.begin(),text.end(),[](unsigned char c){return c>=32&&c<=126;}),
        "Nonprintable discovery response");
}
std::string_view token(std::string_view& text){
    const auto pos=text.find(' ');
    const auto value=text.substr(0,pos);
    text=pos==std::string_view::npos?std::string_view{}:text.substr(pos+1);
    require(!value.empty(),"Empty discovery token");
    return value;
}
}
Bytes encode(const Frame& frame){
    const auto op=index(frame.op)+1;
    require(frame.payload.size()<=4096,"Oversize discovery payload");
    const auto len=frame.payload.size();
    Bytes out{ 'C','D',1,static_cast<std::uint8_t>(op),
        static_cast<std::uint8_t>(frame.sequence),static_cast<std::uint8_t>(frame.sequence>>8),
        static_cast<std::uint8_t>(len),static_cast<std::uint8_t>(len>>8)};
    out.insert(out.end(),frame.payload.begin(),frame.payload.end());
    const auto crc=cd::crc32(out.data(),out.size());
    for(unsigned i=0;i<4;++i)out.push_back(static_cast<std::uint8_t>(crc>>(8*i)));
    return out;
}
Frame decode(std::span<const std::uint8_t> bytes){
    cd::FrameView frame{};
    require(cd::decode(bytes.data(),bytes.size(),frame)==cd::FrameError::None,"Invalid discovery frame");
    return {static_cast<Op>(frame.opcode),frame.sequence,Bytes(frame.payload,frame.payload+frame.length)};
}
Capabilities parse_caps(std::string_view text){
    printable(text);
    require(!text.empty()&&text.back()!=' '&&token(text)=="CAPS","Invalid capability response");
    std::array<bool,6> seen{},values{};
    while(!text.empty()){
        const auto field=token(text);
        const auto eq=field.find('=');
        require(eq!=std::string_view::npos,"Invalid capability field");
        const auto name=field.substr(0,eq),value=field.substr(eq+1);
        const auto it=std::find(names.begin(),names.end(),name);
        require(it!=names.end()&&(value=="enabled"||value=="disabled"),"Unknown capability field or value");
        const auto i=static_cast<std::size_t>(it-names.begin());
        require(!seen[i],"Duplicate capability field");
        seen[i]=true;values[i]=value=="enabled";
    }
    require(std::all_of(seen.begin(),seen.end(),[](bool v){return v;}),"Missing capability field");
    return {values[0],values[1],values[2],values[3],values[4],values[5]};
}
void parse_status(std::string_view text){
    printable(text);
    require(!text.empty()&&text.back()!=' '&&token(text)=="STATUS","Invalid status response");
    bool mode=false,write=false;
    while(!text.empty()){
        const auto field=token(text);
        if(field=="mode=prototype"&&!mode)mode=true;
        else if(field=="write=disabled"&&!write)write=true;
        else throw std::invalid_argument("Unexpected device mode or write state");
    }
    require(mode&&write,"Missing prototype mode or write state");
}
std::string parse_ascii_reply(Op op,std::span<const std::uint8_t> raw){
    const auto i=index(op);
    require(!raw.empty()&&raw.size()<=256&&raw.back()=='\n',"Malformed discovery line");
    raw=raw.first(raw.size()-1);
    if(!raw.empty()&&raw.back()=='\r')raw=raw.first(raw.size()-1);
    const std::string text(raw.begin(),raw.end());
    printable(text);
    require(text==expected[i],"Unexpected prototype identity, capability or status");
    return text;
}
Session::Session(Transport io,bool binary):io_(std::move(io)),binary_(binary){
    require(bool(io_.read)&&bool(io_.write)&&bool(io_.clock),"Incomplete discovery transport");
}
std::uint64_t Session::deadline(unsigned budget)const{
    const auto now=io_.clock();
    require(now<=std::numeric_limits<std::uint64_t>::max()-budget,"Discovery clock overflow");
    return now+budget;
}
void Session::current(std::uint64_t limit)const{
    if(io_.clock()>=limit)throw std::runtime_error("Discovery response deadline exceeded");
}
void Session::send(std::span<const std::uint8_t> wire,std::uint64_t limit){
    current(limit);
    if(io_.write(wire,limit)!=wire.size())throw std::runtime_error("Short discovery write; no retry");
    current(limit);
}
void Session::exact(std::span<std::uint8_t> raw,std::uint64_t limit){
    while(!raw.empty()){
        current(limit);
        const auto before=io_.clock();
        const auto count=io_.read(raw,limit);
        current(limit);
        if(count>raw.size())throw std::runtime_error("Overlong discovery reply");
        if(count==0){
            if(!io_.bounded_read_timeouts||io_.clock()<=before)
                throw std::runtime_error("Incomplete discovery reply");
            continue;
        }
        raw=raw.subspan(count);
    }
}
std::string Session::execute(Op op){
    if(closed_)throw std::runtime_error("Discovery session retired");
    try{
        const auto i=index(op);
        if(binary_&&next_!=i)throw std::invalid_argument("Unexpected binary discovery operation order");
        const auto limit=deadline(binary_?3000:2000);
        std::string reply;
        if(binary_){
            const auto request=encode({op,static_cast<std::uint16_t>(next_),{}});
            send(request,limit);
            std::array<std::uint8_t,8> header{};
            exact(header,limit);
            require(header[0]=='C'&&header[1]=='D'&&header[2]==1&&header[3]==i+1&&
                cd::le16(header.data()+4)==next_,"Unexpected binary discovery header");
            const auto len=cd::le16(header.data()+6);
            require(len>=1&&len<=244,"Invalid binary discovery length");
            Bytes wire(12u+len);
            std::copy(header.begin(),header.end(),wire.begin());
            exact(std::span<std::uint8_t>(wire).subspan(8),limit);
            const auto frame=decode(wire);
            reply.assign(frame.payload.begin(),frame.payload.end());
            printable(reply);
            require(reply==expected[i],"Unexpected binary discovery response");
            ++next_;
            if(next_==3)closed_=true;
        }else{
            std::string request(commands[i]);request+='\n';
            send({reinterpret_cast<const std::uint8_t*>(request.data()),request.size()},limit);
            Bytes wire;
            for(unsigned n=0;n<256;++n){
                std::uint8_t c{};exact({&c,1},limit);wire.push_back(c);
                if(c=='\n')break;
            }
            reply=parse_ascii_reply(op,wire);
        }
        current(limit);
        return reply;
    }catch(...){closed_=true;throw;}
}
std::array<std::string,3> Session::verify(){
    if(binary_&&next_!=0){closed_=true;throw std::runtime_error("Fresh binary discovery session required");}
    auto ping=execute(Op::ping);
    auto caps=execute(Op::caps);
    auto status=execute(Op::status);
    if(parse_caps(caps).any())throw std::runtime_error("Unexpected enabled capability");
    parse_status(status);
    closed_=true;
    return {std::move(ping),std::move(caps),std::move(status)};
}
}
