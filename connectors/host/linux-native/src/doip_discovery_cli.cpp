#include "doip_session.hpp"
#include <filesystem>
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
    StreamOptions stream;
    std::optional<std::uint16_t> tester,ecu,did;
    std::optional<unsigned> p2,p2_star,routing;
    std::optional<std::array<std::uint8_t,4>> oem;
    std::optional<Layout> layout;
};
Options parse(std::span<const std::string_view> args){
    Options o;std::set<std::string_view> seen;bool mode=false,has_host=false;
    using Mode=Discovery::Mode;
    auto select=[&](Mode m){require(!mode,"Choose one discovery mode");o.discovery.mode=m;mode=true;};
    for(std::size_t i=0;i<args.size();++i){
        auto token=args[i];
        if(token=="discover"||token=="status"||token=="power"||token=="vin"||token=="did"||token=="scaling-did"||
            token=="dids"||token=="obd-identify"||token=="obd-did"||token=="obd-dids"){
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
        else if(key=="--tcp"){flag();o.stream.tls=false;}
        else if(key=="--ca-file")o.stream.ca_file=value();
        else if(key=="--client-cert")o.stream.client_cert=value();
        else if(key=="--client-key")o.stream.client_key=value();
        else if(key=="--tester"||key=="--ecu"||key=="--did"){
            const auto v=value();require(v.size()==4,"Expected four hexadecimal digits");
            const auto n=static_cast<std::uint16_t>(integer(v,16));
            if(key=="--tester")o.tester=n;else if(key=="--ecu")o.ecu=n;else o.did=n;
        }else if(key=="--p2-ms")o.p2=integer(value());
        else if(key=="--p2-star-ms")o.p2_star=integer(value());
        else if(key=="--routing-activation-type"){
            const auto v=value();require(v.size()==2,"Expected two hexadecimal routing digits");o.routing=integer(v,16);
        }else if(key=="--routing-oem-data"){
            const auto v=value();require(v.size()==8,"Expected eight hexadecimal OEM digits");
            std::array<std::uint8_t,4> data{};
            for(std::size_t n=0;n<data.size();++n)data[n]=static_cast<std::uint8_t>(integer(v.substr(n*2,2),16));
            o.oem=data;
        }else if(key=="--layout")o.layout=parse_did_layout(value());
        else throw Error("Unsupported option or action in native DoIP");
    }
    if(o.help)return o;
    require(!o.action.empty(),"Select a native DoIP action");
    const bool network=o.action=="discover"||o.action=="status"||o.action=="power";
    const bool single=o.action=="did"||o.action=="scaling-did"||o.action=="obd-did";
    const bool multi=o.action=="dids"||o.action=="obd-dids";
    require(single==o.did.has_value()&&multi==o.layout.has_value(),"DID or layout required only for its matching action");
    if(network){
        require(!o.tester&&!o.ecu&&!o.p2&&!o.p2_star&&!o.routing&&!o.oem&&o.stream.tls&&
            o.stream.ca_file.empty()&&o.stream.client_cert.empty()&&o.stream.client_key.empty(),
            "Routing and session options require a diagnostic action");
    }else{
        require(o.discovery.vin&&o.tester&&o.ecu&&*o.tester!=*o.ecu,"Expected VIN and distinct tester/ECU addresses required");
        const auto p2=o.p2.value_or(o.discovery.timeout_ms),star=o.p2_star.value_or(o.discovery.timeout_ms);
        require(p2>=1&&p2<=star&&star<=o.discovery.timeout_ms,"Expected 1 ms <= P2 <= P2* <= timeout");
        o.stream.validate();
        if(o.action=="obd-did")require(*o.did>=0xf400&&*o.did<=0xf8ff,"Legislated OBDonUDS DID required");
        if(o.action=="obd-dids")for(const auto& [did,len]:*o.layout){
            (void)len;require(did>=0xf400&&did<=0xf8ff,"Legislated OBDonUDS DID required");
        }
    }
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
    if(!o.trace_file.empty()){
        namespace fs=std::filesystem;
        const auto trace=fs::weakly_canonical(fs::absolute(o.trace_file));
        for(const auto* input:{&o.stream.ca_file,&o.stream.client_cert,&o.stream.client_key})
            require(input->empty()||trace!=fs::weakly_canonical(fs::absolute(*input)),"Trace aliases TLS credential");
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
        "DoIP natif — découverte UDP, statut et état alimentation ; lectures DID routées.\n"
        "  camarodiag-native doip --host IP [--vin VIN] discover|status|power\n"
        "  camarodiag-native doip --broadcast-ip IP [--vin VIN|--eid HEX] discover\n"
        "  camarodiag-native doip --listen [--listen-host IP] discover\n"
        "  camarodiag-native doip --multicast-ipv6-ifindex INDEX discover\n"
        "  camarodiag-native doip --listen-ipv6-ifindex INDEX discover\n"
        "  camarodiag-native doip --host IP --vin VIN --tester 0E00 --ecu 1234 vin|obd-identify\n"
        "  ... did|scaling-did|obd-did --did F190 ; dids|obd-dids --layout F40D:1,F40C:2\n"
        "  TLS par défaut ; --tcp explicite ; --ca-file, --client-cert, --client-key\n"
        "  --timeout SECONDES (0,1 à 30 ; point décimal) --trace --trace-file NOUVEAU.jsonl"
        :"Native DoIP — UDP discovery, status and power; routed DID reads.\n"
        "  camarodiag-native doip --host IP [--vin VIN] discover|status|power\n"
        "  camarodiag-native doip --broadcast-ip IP [--vin VIN|--eid HEX] discover\n"
        "  camarodiag-native doip --listen [--listen-host IP] discover\n"
        "  camarodiag-native doip --multicast-ipv6-ifindex INDEX discover\n"
        "  camarodiag-native doip --listen-ipv6-ifindex INDEX discover\n"
        "  camarodiag-native doip --host IP --vin VIN --tester 0E00 --ecu 1234 vin|obd-identify\n"
        "  ... did|scaling-did|obd-did --did F190 ; dids|obd-dids --layout F40D:1,F40C:2\n"
        "  TLS by default; explicit --tcp; --ca-file, --client-cert, --client-key\n"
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
        const bool network=options.action=="discover"||options.action=="status"||options.action=="power";
        const auto factory=network?StreamFactory{}:prepare_stream(options.stream);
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
            if(options.action=="status"||options.action=="power"){
                const auto control=status(gateways.front(),options.action=="power",options.discovery);
                result.insert(control.object().begin(),control.object().end());
            }else if(!network){
                auto query=options.discovery;query.mode=Mode::unicast;query.host=gateways.front().host;
                query.eid.reset();
                const auto checked=discover(query);
                require(checked.size()==1&&checked.front().same_identity(gateways.front()),"Gateway identity changed");
                Route route;route.gateway=gateways.front();route.tester=*options.tester;route.ecu=*options.ecu;
                route.timeout_ms=query.timeout_ms;route.p2_ms=options.p2.value_or(route.timeout_ms);
                route.p2_star_ms=options.p2_star.value_or(route.timeout_ms);
                route.activation_type=static_cast<std::uint8_t>(options.routing.value_or(0));route.oem=options.oem;
                route.tls=options.stream.tls;route.current=query.current;route.trace=query.trace;
                route.validate();
                route.activation_deadline=std::chrono::steady_clock::now()+std::chrono::milliseconds(route.timeout_ms);
                Session session(route,factory(route,route.tls?3496:13400));
                const auto& expected=*query.vin;
                V report;
                if(options.action=="vin")report=V{Object{{"vin",str(session.verify_vin(expected))}}};
                else if(options.action=="obd-identify")report=session.identify_obd(expected);
                else if(options.action=="obd-did")report=session.read_obd_did(expected,*options.did);
                else if(options.layout)report=session.read_dids(expected,*options.layout,options.action=="obd-dids");
                else{
                    const bool scaling=options.action=="scaling-did";
                    const auto data=session.read_verified_did(expected,*options.did,scaling);
                    report=V{Object{{"vin",str(expected)},{"did",num(*options.did)},
                        {scaling?"scaling_data":"data",str(hex(data))}}};
                }
                session.finish();
                result.emplace("ecu",num(route.ecu));result.emplace("tester",num(route.tester));result.emplace("tls",V{route.tls});
                result.insert(report.object().begin(),report.object().end());
            }
        }else{
            Array list;for(const auto& gateway:gateways)list.push_back(gateway_json(gateway));
            result.emplace("gateways",V{std::move(list)});
        }
        file.finish();
        require(cd::interrupts::current(),"CANCELLED");
        output(stdout,json::serialize(V{std::move(result)}));return 0;
    }catch(const NegativeResponse& e){
        try{output(stderr,json::serialize(V{Object{{"diagnostic_error",V{Object{
            {"reason",str("uds_negative_response")},{"failure_code",num(e.code)},{"nrc",num(e.code)},
            {"requested_service",num(e.service)},{"complete",V{false}}}}}}}));}catch(...){}
        fprintf(stderr,"DoIP: %s\n",e.what());return 2;
    }catch(const Refusal& e){
        try{output(stderr,json::serialize(V{Object{{"diagnostic_error",V{Object{
            {"reason",str(e.layer)},{"failure_code",num(e.code)},{"complete",V{false}}}}}}}));}catch(...){}
        fprintf(stderr,"DoIP: %s\n",e.what());return 2;
    }catch(const std::exception& e){fprintf(stderr,"DoIP: %s\n",e.what());return 2;}
}
}
