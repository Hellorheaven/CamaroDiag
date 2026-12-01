#include "doip_discovery.hpp"
#include "native_interrupt.hpp"
#include <charconv>
#include <chrono>
#include <cstdio>
#include <ctime>
#include <fcntl.h>
#include <set>
#include <unistd.h>
#include <cerrno>

namespace cd::doip {
namespace {
using V=json::Value;
using Object=V::Object;
using Array=V::Array;
void require(bool ok,const char* why){if(!ok)throw Error(why);}
V str(std::string_view s){return V{std::string(s)};}
V num(std::uint64_t n){return V{json::Integer{std::to_string(n)}};}
unsigned integer(std::string_view s,unsigned base=10){
    unsigned value{};const auto [end,ec]=std::from_chars(s.data(),s.data()+s.size(),value,static_cast<int>(base));
    require(!s.empty()&&ec==std::errc{}&&end==s.data()+s.size(),"Invalid numeric option");return value;
}
unsigned milliseconds(std::string_view s){
    // Fixed decimal seconds, millisecond precision, no locale or NaN.
    const auto dot=s.find('.');
    const auto whole=integer(s.substr(0,dot));
    require(whole<=30,"Invalid timeout seconds");
    unsigned fraction=0;
    if(dot!=s.npos){
        const auto rest=s.substr(dot+1);
        require(rest.size()>=1&&rest.size()<=3,"Timeout supports millisecond precision");
        fraction=integer(rest);for(std::size_t n=rest.size();n<3;++n)fraction*=10;
    }
    const auto ms=whole*1000+fraction;
    require(ms>=100&&ms<=30000,"Timeout must be 0.1..30 seconds");return ms;
}
struct Options {
    Discovery discovery;
    std::string action,trace_file;
    bool trace{},french{},help{};
};
Options parse(std::span<const std::string_view> args){
    Options o;std::set<std::string_view> seen;bool mode=false,has_host=false;
    using Mode=Discovery::Mode;
    auto select=[&](Mode m){require(!mode,"Choose one discovery mode");o.discovery.mode=m;mode=true;};
    for(std::size_t i=0;i<args.size();++i){
        auto token=args[i];
        if(token=="discover"||token=="status"||token=="power"){
            require(o.action.empty(),"Choose one DoIP action");o.action=token;continue;
        }
        const auto eq=token.find('=');
        auto key=token.substr(0,eq);
        require(seen.insert(key).second,"Duplicate DoIP option");
        auto value=[&](){
            if(eq!=token.npos){require(eq+1<token.size(),"Missing option value");return token.substr(eq+1);}
            require(i+1<args.size()&&!args[i+1].starts_with("--"),"Missing option value");
            return args[++i];
        };
        auto flag=[&](){require(eq==token.npos,"Unexpected flag value");};
        if(key=="--fr"){flag();o.french=true;}
        else if(key=="--help"||key=="-h"){flag();o.help=true;}
        else if(key=="--trace"){flag();o.trace=true;}
        else if(key=="--trace-file")o.trace_file=value();
        else if(key=="--host"){has_host=true;o.discovery.host=endpoint(value());}
        else if(key=="--vin"){
            const auto v=value();require(valid_vin(v),"Invalid VIN");o.discovery.vin=std::string(v);
        }else if(key=="--eid"){
            const auto v=value();require(v.size()==12,"EID must contain 12 hex digits");
            Eid eid{};for(std::size_t n=0;n<6;++n)eid[n]=static_cast<std::uint8_t>(integer(v.substr(n*2,2),16));
            o.discovery.eid=eid;
        }else if(key=="--timeout")o.discovery.timeout_ms=milliseconds(value());
        else if(key=="--broadcast-ip"){
            select(Mode::broadcast);o.discovery.host=value();
        }else if(key=="--listen"){flag();select(Mode::listen_ipv4);}
        else if(key=="--multicast-ipv6-ifindex"||key=="--listen-ipv6-ifindex"){
            select(key=="--multicast-ipv6-ifindex"?Mode::multicast_ipv6:Mode::listen_ipv6);
            o.discovery.interface_index=integer(value());
            require(o.discovery.interface_index>0&&o.discovery.interface_index<=0x7fffffffu,"Positive IPv6 interface index required");
        }else if(key=="--listen-host")o.discovery.listen_host=value();
        else throw Error("Unsupported option or action in native DoIP discovery");
    }
    if(o.help)return o;
    require(!o.action.empty(),"Select discover, status or power");
    require(!o.discovery.vin||!o.discovery.eid,"Choose VIN or EID, not both");
    require(!mode||!has_host,"Choose unicast, broadcast or passive discovery");
    require(o.action=="discover"||(!mode&&!o.discovery.eid&&o.discovery.listen_host=="0.0.0.0"),
        "Discovery options require discover");
    require(o.discovery.listen_host=="0.0.0.0"||o.discovery.mode==Mode::broadcast||o.discovery.mode==Mode::listen_ipv4,
        "Listen host requires IPv4 discovery");
    if(!has_host&&!mode){
        require(o.discovery.vin.has_value(),"Explicit host or expected VIN required");
        o.discovery.mode=Mode::unique_vin;
    }
    return o;
}
std::string utc(){
    const auto now=std::chrono::system_clock::now();
    const auto seconds=std::chrono::system_clock::to_time_t(now);
    std::tm time{};
    require(gmtime_r(&seconds,&time)!=nullptr,"Cannot generate trace timestamp");
    char text[32]{};
    require(std::strftime(text,sizeof(text),"%Y-%m-%dT%H:%M:%SZ",&time)>0,"Cannot format trace timestamp");
    return text;
}
class TraceFile {
    int fd_{-1};
public:
    explicit TraceFile(const std::string& path){
        if(!path.empty()){
            fd_=open(path.c_str(),O_WRONLY|O_CREAT|O_EXCL|O_NOFOLLOW|O_CLOEXEC,0600);
            require(fd_>=0,"Cannot exclusively create DoIP trace");
        }
    }
    ~TraceFile(){if(fd_>=0)(void)close(fd_);}
    TraceFile(const TraceFile&)=delete;
    TraceFile& operator=(const TraceFile&)=delete;
    void append(std::string_view text){
        if(fd_<0)return;
        while(!text.empty()){
            const auto n=write(fd_,text.data(),text.size());
            if(n<0&&errno==EINTR)continue;
            require(n>0,"Cannot write DoIP trace");
            text.remove_prefix(static_cast<std::size_t>(n));
        }
    }
    void finish(){
        if(fd_<0)return;
        const auto fd=fd_;fd_=-1;
        const bool synced=fsync(fd)==0;const bool closed=close(fd)==0;
        require(synced&&closed,"Cannot close DoIP trace");
    }
};
void output(FILE* file,std::string_view value){
    require(fwrite(value.data(),1,value.size(),file)==value.size()&&fputc('\n',file)!=EOF&&fflush(file)==0,
        "Cannot publish DoIP output");
}
void help(bool french){
    output(stdout,french?
        "DoIP natif — découverte UDP, statut et état alimentation (aucune commande UDS).\n"
        "  camarodiag-native doip --host IP [--vin VIN] discover|status|power\n"
        "  camarodiag-native doip --broadcast-ip IP [--vin VIN|--eid HEX] discover\n"
        "  camarodiag-native doip --listen [--listen-host IP] discover\n"
        "  camarodiag-native doip --multicast-ipv6-ifindex INDEX discover\n"
        "  camarodiag-native doip --listen-ipv6-ifindex INDEX discover\n"
        "  --timeout SECONDES (0,1 à 30 ; point décimal) --trace --trace-file NOUVEAU.jsonl"
        :"Native DoIP — UDP discovery, status and power (no UDS commands).\n"
        "  camarodiag-native doip --host IP [--vin VIN] discover|status|power\n"
        "  camarodiag-native doip --broadcast-ip IP [--vin VIN|--eid HEX] discover\n"
        "  camarodiag-native doip --listen [--listen-host IP] discover\n"
        "  camarodiag-native doip --multicast-ipv6-ifindex INDEX discover\n"
        "  camarodiag-native doip --listen-ipv6-ifindex INDEX discover\n"
        "  --timeout SECONDS (0.1..30) --trace --trace-file NEW.jsonl");
}
}
int discovery_cli(int argc,char** argv){
    try{
        std::vector<std::string_view> args;
        for(int i=2;i<argc;++i)args.emplace_back(argv[i]);
        auto options=parse(args);
        if(options.help){help(options.french);return 0;}
        cd::interrupts::InterruptGuard signals;
        options.discovery.current=cd::interrupts::current;
        TraceFile file(options.trace_file);
        if(options.trace||!options.trace_file.empty()){
            options.discovery.trace=[&](std::string_view direction,std::string_view transport,std::string_view host,View raw){
                const auto line=json::serialize(V{Object{{"direction",str(direction)},{"transport",str(transport)},
                    {"host",str(host)},{"utc",str(utc())},{"pdu",str(hex(raw))}}});
                file.append(line+"\n");
                if(options.trace)output(stderr,line);
            };
        }
        auto gateways=discover(options.discovery);
        Object result{{"ecu_authenticated",V{false}},{"physical_qualification",V{false}}};
        using Mode=Discovery::Mode;
        if(options.discovery.mode==Mode::unicast||options.discovery.mode==Mode::unique_vin){
            require(gateways.size()==1,"Expected one gateway");
            result.emplace("gateway",gateway_json(gateways.front()));
            if(options.action!="discover"){
                const auto control=status(gateways.front(),options.action=="power",options.discovery);
                result.insert(control.object().begin(),control.object().end());
            }
        }else{
            Array list;for(const auto& gateway:gateways)list.push_back(gateway_json(gateway));
            result.emplace("gateways",V{std::move(list)});
        }
        file.finish();
        require(cd::interrupts::current(),"CANCELLED");
        output(stdout,json::serialize(V{std::move(result)}));return 0;
    }catch(const Refusal& e){
        try{output(stderr,json::serialize(V{Object{{"diagnostic_error",V{Object{
            {"reason",str(e.layer)},{"failure_code",num(e.code)},{"complete",V{false}}}}}}}));}catch(...){}
        fprintf(stderr,"DoIP: %s\n",e.what());return 2;
    }catch(const std::exception& e){fprintf(stderr,"DoIP: %s\n",e.what());return 2;}
}
}
