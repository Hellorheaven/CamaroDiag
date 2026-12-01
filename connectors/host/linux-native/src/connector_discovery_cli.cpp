#include "connector_discovery.hpp"
#include "native_cdc_serial.hpp"
#include "native_json.hpp"
#include <algorithm>
#include <array>
#include <csignal>
#include <cstdio>
#include <fstream>
#include <stdexcept>
#include <sys/stat.h>

namespace cd::usbdiscovery {
namespace {
namespace fs=std::filesystem;
using V=json::Value;
using Object=V::Object;
void require(bool ok,const char* why){if(!ok)throw std::invalid_argument(why);}
V str(std::string_view s){return V{std::string(s)};}
std::optional<std::string> attribute(const fs::path& path,std::size_t maximum){
    // Only sysfs metadata is read here; never open /dev during enumeration.
    std::ifstream in(path,std::ios::binary);
    if(!in)return {};
    std::string value;
    char byte{};
    while(in.get(byte)){
        if(value.size()==maximum)return {};
        value+=byte;
    }
    if(!in.eof())return {};
    while(!value.empty()&&(value.back()=='\n'||value.back()=='\r'))value.pop_back();
    if(value.empty())return {};
    // Invalid UTF-8 or untrusted controls are not passed to JSON or a terminal.
    if(!json::valid_text(value,maximum))return {};
    return value;
}
std::optional<std::string> usb_id(std::optional<std::string> value){
    if(!value||value->size()!=4)return {};
    for(auto& c:*value){
        if(c>='a'&&c<='f')c=static_cast<char>(c-'a'+'A');
        if(!((c>='0'&&c<='9')||(c>='A'&&c<='F')))return {};
    }
    return value;
}
volatile std::sig_atomic_t interrupted=0;
void interrupt(int){interrupted=1;}
class InterruptGuard {
    struct sigaction old_int_{},old_term_{};
    bool int_set_{},term_set_{};
public:
    InterruptGuard(){
        interrupted=0;
        struct sigaction action{};
        action.sa_handler=interrupt;
        sigemptyset(&action.sa_mask);
        int_set_=sigaction(SIGINT,&action,&old_int_)==0;
        if(!int_set_)throw std::runtime_error("Cannot install discovery interrupt handler");
        term_set_=sigaction(SIGTERM,&action,&old_term_)==0;
        if(!term_set_){
            (void)sigaction(SIGINT,&old_int_,nullptr);int_set_=false;
            throw std::runtime_error("Cannot install discovery termination handler");
        }
    }
    InterruptGuard(const InterruptGuard&)=delete;
    InterruptGuard& operator=(const InterruptGuard&)=delete;
    ~InterruptGuard(){
        if(term_set_)(void)sigaction(SIGTERM,&old_term_,nullptr);
        if(int_set_)(void)sigaction(SIGINT,&old_int_,nullptr);
    }
};
void line(std::string_view value){
    if(fwrite(value.data(),1,value.size(),stdout)!=value.size()||fputc('\n',stdout)==EOF||fflush(stdout)!=0)
        throw std::runtime_error("Discovery stdout failed");
}
void help(){
    line("CamaroDiag Communicator - public USB prototype discovery\n"
         "  camarodiag-native discover-connector --list-ports\n"
         "  camarodiag-native discover-connector --port /dev/ttyACM0 ping|caps|status|verify\n"
         "  camarodiag-native discover-connector --port /dev/ttyUSB0 verify --binary\n"
         "  Historical --list-ports and --port forms also accepted.\n"
         "  Enumeration never opens serial devices. Explicit discovery sends only PING/CAPS/STATUS.\n"
         "  Binary verification needs a fresh prototype session. No account, key or ECU access.");
}
}
Command parse_command(std::span<const std::string_view> args){
    Command result;
    if(args.size()==1&&(args.front()=="--help"||args.front()=="-h")){result.help=true;return result;}
    for(std::size_t i=0;i<args.size();++i){
        const auto token=args[i];
        if(token=="--list-ports"){
            require(!result.list,"Duplicate --list-ports");result.list=true;
        }else if(token=="--binary"){
            require(!result.binary,"Duplicate --binary");result.binary=true;
        }else if(token=="--port"){
            require(result.port.empty()&&i+1<args.size()&&cd::cdc::tty_name(args[i+1]),
                "Explicit /dev/ttyACM or /dev/ttyUSB port required");
            result.port=args[++i];
        }else if(token=="ping"||token=="caps"||token=="status"||token=="verify"){
            require(result.action.empty(),"Only one discovery operation is allowed");result.action=token;
        }else throw std::invalid_argument("Unknown discovery argument");
    }
    if(result.list)require(result.port.empty()&&result.action.empty()&&!result.binary,
        "--list-ports cannot be combined with a command, port or --binary");
    else require(!result.port.empty()&&!result.action.empty()&&(!result.binary||result.action=="verify"),
        "Explicit port and discovery command required; binary mode is verify-only");
    return result;
}
PortInfo describe_port(std::string_view port,const fs::path& sys_tty){
    require(cd::cdc::tty_name(port),"Invalid USB serial port");
    PortInfo result{std::string(port),fs::path(port).filename().string(),{},{}};
    std::error_code ec;
    auto device=fs::canonical(sys_tty/fs::path(port).filename()/"device",ec);
    if(ec)return result;
    // USB interfaces often sit several parents below the USB device.
    for(unsigned depth=0;depth<8&&!device.empty()&&device!=device.root_path();++depth,device=device.parent_path()){
        const auto vid=usb_id(attribute(device/"idVendor",16));
        const auto pid=usb_id(attribute(device/"idProduct",16));
        if(!vid||!pid)continue;
        result.vid=vid;result.pid=pid;
        if(auto product=attribute(device/"product",512))result.description=*product;
        break;
    }
    return result;
}
std::vector<PortInfo> list_ports(){
    const fs::path sys="/sys/class/tty";
    std::vector<PortInfo> out;
    // directory_iterator can report permission errors: do not claim a
    // complete empty inventory if enumeration itself is unavailable.
    for(const auto& entry:fs::directory_iterator(sys)){
        const auto path="/dev/"+entry.path().filename().string();
        if(!cd::cdc::tty_name(path))continue;
        struct stat info{};
        if(lstat(path.c_str(),&info)!=0||!S_ISCHR(info.st_mode))continue;
        require(out.size()<2000,"USB serial inventory exceeds supported bound");
        out.push_back(describe_port(path,sys));
    }
    std::sort(out.begin(),out.end(),[](const PortInfo& a,const PortInfo& b){return a.port<b.port;});
    return out;
}
std::string port_json(const PortInfo& port){
    return json::serialize(V{Object{{"port",str(port.port)},{"description",str(port.description)},
        {"vid",port.vid?str(*port.vid):V{}},{"pid",port.pid?str(*port.pid):V{}},
        {"authenticated",V{false}},{"ecu_access",V{false}}}});
}
int cli(int argc,char** argv){
    try{
        std::vector<std::string_view> args;
        const int start=argc>1&&std::string_view(argv[1])=="discover-connector"?2:1;
        for(int i=start;i<argc;++i)args.emplace_back(argv[i]);
        const auto command=parse_command(args);
        if(command.help){help();return 0;}
        if(command.list){
            for(const auto& port:list_ports())line(port_json(port));
            return 0;
        }
        InterruptGuard signals;
        using Error=std::runtime_error;
        cd::cdc::Serial<Error> serial(command.port.c_str(),[]{return !interrupted;});
        Transport io{
            [&](std::span<const std::uint8_t> data,std::uint64_t end){serial.write(data,end);return data.size();},
            [&](std::span<std::uint8_t> data,std::uint64_t end){return serial.read(data,end);},
            []{return cd::cdc::now<Error>();},true};
        Session session(std::move(io),command.binary);
        std::vector<std::string> output;
        if(command.action=="verify"){
            const auto responses=session.verify();
            if(command.binary){
                output.assign(responses.begin(),responses.end());
                output.emplace_back("Binary prototype verified (not cryptographically authenticated)");
            }else output.emplace_back("Verified prototype mode: all capabilities disabled");
        }else{
            const auto op=command.action=="ping"?Op::ping:command.action=="caps"?Op::caps:Op::status;
            output.push_back(session.execute(op));
        }
        // Success is reported only after local descriptor retirement.
        serial.finish();
        require(!interrupted,"Discovery interrupted");
        for(const auto& value:output)line(value);
        return 0;
    }catch(const std::exception& e){fprintf(stderr,"CONNECTOR DISCOVERY ERROR: %s\n",e.what());return 2;}
}
}
