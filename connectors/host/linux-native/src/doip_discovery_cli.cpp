#include "doip_session.hpp"
#include <filesystem>
#include "native_interrupt.hpp"
#include <charconv>
#include <chrono>
#include <cstdio>
#include <ctime>
#include <fcntl.h>
#include <set>
#include <poll.h>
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
unsigned milliseconds(std::string_view s,unsigned minimum=100,unsigned maximum=30000){
    // Fixed decimal seconds, millisecond precision, no locale or NaN.
    const auto dot=s.find('.');
    const auto whole=integer(s.substr(0,dot));
    require(whole<=maximum/1000,"Invalid seconds");
    unsigned fraction=0;
    if(dot!=s.npos){
        const auto rest=s.substr(dot+1);
        require(rest.size()>=1&&rest.size()<=3,"Timeout supports millisecond precision");
        fraction=integer(rest);for(std::size_t n=rest.size();n<3;++n)fraction*=10;
    }
    const auto ms=whole*1000+fraction;
    require(ms>=minimum&&ms<=maximum,"Seconds outside allowed interval");return ms;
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
    DtcRead dtc_read;
    std::optional<Catalog> did_lengths,record_lengths;
    std::optional<unsigned> samples,interval_ms;
    std::optional<std::vector<std::uint16_t>> targets;
    std::optional<doip_archive::Scope> backup_scope;
    std::filesystem::path profile,backup_output;
    std::optional<std::vector<Bytes>> commands;
};
Options parse(std::span<const std::string_view> args){
    Options o;std::set<std::string_view> seen;bool mode=false,has_host=false;
    using Mode=Discovery::Mode;
    auto select=[&](Mode m){require(!mode,"Choose one discovery mode");o.discovery.mode=m;mode=true;};
    for(std::size_t i=0;i<args.size();++i){
        auto token=args[i];
        if(token=="discover"||token=="status"||token=="power"||token=="vin"||token=="did"||token=="scaling-did"||
            token=="dids"||token=="obd-identify"||token=="obd-did"||token=="obd-dids"||
            token=="monitor"||token=="obd-monitor"||token=="monitor-dids"||token=="obd-monitor-dids"||
            token=="ecu-inventory"||token=="obd-ecu-inventory"||token=="backup"||token=="sequence"||dtc_action(token)){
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
        else if(key=="--commands")o.commands=parse_commands(value());
        else if(key=="--profile")o.profile=value();
        else if(key=="--output")o.backup_output=value();
        else if(key=="--ecus")o.targets=parse_ecu_inventory(value());
        else if(key=="--samples")o.samples=integer(value());
        else if(key=="--interval")o.interval_ms=milliseconds(value(),250,60000);
        else if(key=="--did-lengths")o.did_lengths=parse_stored_did_lengths(value());
        else if(key=="--record-lengths")o.record_lengths=parse_extended_record_lengths(value());
        else if(key=="--size")o.dtc_read.size=integer(value());
        else if(key=="--dtc"||key=="--mask"||key=="--severity-mask"||key=="--record"||key=="--memory"||key=="--group"){
            const auto v=value();require(v.size()==(key=="--dtc"?6u:2u),"Invalid hexadecimal selector width");
            const auto n=integer(v,16);
            if(key=="--dtc")o.dtc_read.dtc=n;else if(key=="--mask")o.dtc_read.mask=n;
            else if(key=="--severity-mask")o.dtc_read.severity=n;else if(key=="--record")o.dtc_read.record=n;
            else if(key=="--memory")o.dtc_read.memory=n;else o.dtc_read.group=n;
        }else throw Error("Unsupported option or action in native DoIP");
    }
    if(o.help)return o;
    require(!o.action.empty(),"Select a native DoIP action");
    const bool network=o.action=="discover"||o.action=="status"||o.action=="power";
    const bool sequence=o.action=="sequence";
    require(sequence==o.commands.has_value(),"Sequence requires explicit --commands");
    if(sequence)require(isatty(STDIN_FILENO)==1,"Interactive terminal required for confirmation");
    const bool backup=o.action=="backup";
    require(backup==!o.profile.empty()&&backup==!o.backup_output.empty(),"Backup requires profile and new output");
    if(backup){
        namespace fs=std::filesystem;
        const auto scope=doip_archive::load_scope(o.profile);
        require((scope.length+scope.block_size-1)/scope.block_size<=8192,"Profile exceeds block count");
        require((!o.discovery.vin||*o.discovery.vin==scope.vin)&&(!o.tester||*o.tester==scope.tester)&&
            (!o.ecu||*o.ecu==scope.ecu),"Target differs from approved DoIP profile");
        o.discovery.vin=scope.vin;o.tester=scope.tester;o.ecu=scope.ecu;
        const auto parent=o.backup_output.parent_path().empty()?fs::path("."):o.backup_output.parent_path();
        require(fs::is_directory(parent)&&fs::symlink_status(o.backup_output).type()==fs::file_type::not_found,
            "Choose a new backup in an existing directory");
        o.backup_scope=scope;
    }
    const bool inventory=o.action=="ecu-inventory"||o.action=="obd-ecu-inventory";
    require(inventory==o.targets.has_value(),"Inventory requires --ecus only");
    const bool monitor=o.action=="monitor"||o.action=="obd-monitor"||o.action=="monitor-dids"||o.action=="obd-monitor-dids";
    const bool single=o.action=="did"||o.action=="scaling-did"||o.action=="obd-did"||o.action=="monitor"||o.action=="obd-monitor";
    const bool multi=o.action=="dids"||o.action=="obd-dids"||o.action=="monitor-dids"||o.action=="obd-monitor-dids";
    require(monitor||(!o.samples&&!o.interval_ms),"Sample options require monitoring");
    if(monitor){
        require(o.samples.value_or(10)>=1&&o.samples.value_or(10)<=3600,"Invalid sample count");
        if(o.layout)validate_did_layout(*o.layout,true);
    }
    if(const auto action=dtc_action(o.action)){
        auto& d=o.dtc_read;d.sub=action->sub;d.obd=action->obd;
        const bool decoded=o.action.ends_with("-decoded");
        const bool stored_all=o.action=="stored-records";
        const bool stored_one=o.action=="stored-record";
        const bool extended=decoded&&(d.sub==6||d.sub==25);
        require(o.record_lengths.has_value()==extended,"Extended decoded action requires record lengths");
        require((decoded&&!extended)||stored_all?o.did_lengths.has_value():stored_one||!o.did_lengths,
            "DID lengths required only for documented record decoding");
        if(o.record_lengths)d.catalog=o.record_lengths;
        if(o.did_lengths)d.catalog=o.did_lengths;
        if(stored_all){require(!d.record,"Stored-records does not accept individual record");d.record=255;}
        if(stored_one)require(d.record&&*d.record<255,"Expected individual stored record");
        if(d.sub==23||d.sub==7||d.sub==8||d.sub==15||d.sub==17||d.sub==18||d.sub==19)
            require(d.mask.has_value(),"Explicit mask required");
        if(d.sub==7||d.sub==8)require(d.severity.has_value(),"Explicit severity mask required");
        (void)d.request();
    }else{
        const auto& d=o.dtc_read;
        require(!d.mask&&!d.severity&&!d.dtc&&!d.record&&!d.memory&&!d.size&&!d.group&&!o.did_lengths&&!o.record_lengths,
            "DTC options require a DTC read action");
    }
    require(single==o.did.has_value()&&multi==o.layout.has_value(),"DID or layout required only for its matching action");
    if(network){
        require(!o.tester&&!o.ecu&&!o.p2&&!o.p2_star&&!o.routing&&!o.oem&&o.stream.tls&&
            o.stream.ca_file.empty()&&o.stream.client_cert.empty()&&o.stream.client_key.empty(),
            "Routing and session options require a diagnostic action");
    }else{
        require(o.discovery.vin&&o.tester,"Expected VIN and tester address required");
        if(inventory){
            require(!o.ecu,"Inventory uses --ecus instead of --ecu");
            for(auto target:*o.targets)require(target!=*o.tester,"Inventory tester must differ from targets");
        }else require(o.ecu&&*o.tester!=*o.ecu,"Distinct tester/ECU addresses required");
        const auto p2=o.p2.value_or(o.discovery.timeout_ms),star=o.p2_star.value_or(o.discovery.timeout_ms);
        require(p2>=1&&p2<=star&&star<=o.discovery.timeout_ms,"Expected 1 ms <= P2 <= P2* <= timeout");
        o.stream.validate();
        if(o.action=="obd-did"||o.action=="obd-monitor")require(*o.did>=0xf400&&*o.did<=0xf8ff,"Legislated OBDonUDS DID required");
        if(o.action=="obd-dids"||o.action=="obd-monitor-dids")for(const auto& [did,len]:*o.layout){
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
        const auto profile_path=o.profile.string(),backup_path=o.backup_output.string();
        for(const auto* input:std::array<const std::string*,5>{&o.stream.ca_file,&o.stream.client_cert,&o.stream.client_key,&profile_path,&backup_path})
            require(input->empty()||trace!=fs::weakly_canonical(fs::absolute(*input)),"Trace aliases profile, backup or TLS credential");
    }
    return o;
}
std::string utc(){
    // Preserve the Python JSONL timestamp contract and subsecond ordering.
    // Flooring before conversion avoids rounding to the following second.
    const auto now=std::chrono::system_clock::now();
    const auto whole=std::chrono::floor<std::chrono::seconds>(now);
    const auto seconds=std::chrono::system_clock::to_time_t(whole);
    const auto micros=std::chrono::duration_cast<std::chrono::microseconds>(now-whole).count();
    std::tm time{};
    require(gmtime_r(&seconds,&time)!=nullptr,"Cannot generate trace timestamp");
    char text[32]{};
    require(std::strftime(text,sizeof(text),"%Y-%m-%dT%H:%M:%S",&time)>0,"Cannot format trace timestamp");
    char suffix[24]{};
    const auto n=std::snprintf(suffix,sizeof(suffix),".%06ld+00:00",static_cast<long>(micros));
    require(n==13,"Cannot format trace timestamp fraction");
    return std::string(text)+suffix;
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
    ~TraceFile(){
        // Preserve the already recorded prefix on timeout, cancellation or
        // another failure. Do not throw from unwinding or mask the original
        // network/diagnostic error. Successful paths use checked finish().
        if(fd_>=0){
            while(fsync(fd_)<0&&errno==EINTR){}
            (void)close(fd_);
        }
    }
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
std::string terminal_answer(){
    // Read one bounded line from the interactive terminal. Never consume a
    // redirected pipe or approve on EOF, interruption, or a truncated token.
    require(isatty(STDIN_FILENO)==1,"Interactive terminal required");
    std::string answer;
    for(;;){
        require(cd::interrupts::current(),"CANCELLED");
        pollfd p{STDIN_FILENO,POLLIN,0};const auto n=poll(&p,1,100);
        if(n<0&&errno==EINTR)continue;
        require(n>=0&&!(p.revents&(POLLERR|POLLNVAL|POLLHUP)),"Confirmation terminal unavailable");
        if(!n)continue;
        char ch{};const auto got=read(STDIN_FILENO,&ch,1);
        if(got<0&&errno==EINTR)continue;
        require(got==1,"Confirmation input ended");
        if(ch=='\n')return answer;
        require(answer.size()<128&&ch!='\0',"Invalid confirmation input");
        answer+=ch;
    }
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
        "  ... monitor|obd-monitor --did F40D --samples 10 --interval 1\n"
        "  ... monitor-dids|obd-monitor-dids --layout F40D:1,F40C:2\n"
        "  ... dtcs|count|obd-dtcs|obd-count [--mask FF]\n"
        "  ... snapshot-decoded --dtc 123456 --record 01 --did-lengths F40D:1\n"
        "  ... severity-dtcs --mask FF --severity-mask FF\n"
        "  ... memory-dtcs --memory 01 --mask FF ; fault-counters ; supported-dtcs\n"
        "  ... ecu-inventory|obd-ecu-inventory --ecus 1234,1235 (no --ecu)\n"
        "  ... backup --profile scope.json --output new-backup.zip\n"
        "  ... sequence --commands HEX[;HEX...] (interactive confirmation)\n"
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
        "  ... monitor|obd-monitor --did F40D --samples 10 --interval 1\n"
        "  ... monitor-dids|obd-monitor-dids --layout F40D:1,F40C:2\n"
        "  ... dtcs|count|obd-dtcs|obd-count [--mask FF]\n"
        "  ... snapshot-decoded --dtc 123456 --record 01 --did-lengths F40D:1\n"
        "  ... severity-dtcs --mask FF --severity-mask FF\n"
        "  ... memory-dtcs --memory 01 --mask FF ; fault-counters ; supported-dtcs\n"
        "  ... ecu-inventory|obd-ecu-inventory --ecus 1234,1235 (no --ecu)\n"
        "  ... backup --profile scope.json --output new-backup.zip\n"
        "  ... sequence --commands HEX[;HEX...] (interactive confirmation)\n"
        "  TLS by default; explicit --tcp; --ca-file, --client-cert, --client-key\n"
        "  --timeout SECONDS (0.1..30) --trace --trace-file NEW.jsonl");
}
}
int discovery_cli(int argc,char** argv){
    Object progress,sequence_progress;
    auto failed_sequence=[&](){if(!sequence_progress.empty())try{
        sequence_progress["sequence_complete"]=V{false};sequence_progress["complete"]=V{false};
        output(stderr,json::serialize(V{Object{{"sequence_summary",V{sequence_progress}}}}));
    }catch(...){} };
    auto failed_monitor=[&](){if(!progress.empty())try{
        progress["capture_complete"]=V{false};output(stderr,json::serialize(V{Object{{"monitor_summary",V{progress}}}}));
    }catch(...){} };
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
        InventoryTrace inventory_trace;
        if(options.trace||!options.trace_file.empty()){
            auto emit=[&](std::optional<std::uint16_t> target,std::string_view direction,std::string_view transport,std::string_view host,View raw){
                Object event{{"direction",str(direction)},{"transport",str(transport)},
                    {"host",str(host)},{"utc",str(utc())},{"pdu",str(hex(raw))}};
                if(target)event.emplace("inventory_target",str(hex_number(*target,4)));
                const auto line=json::serialize(V{std::move(event)});
                file.append(line+"\n");
                if(options.trace)output(stderr,line);
            };
            options.discovery.trace=[emit](auto direction,auto transport,auto host,View raw){emit({},direction,transport,host,raw);};
            inventory_trace=[emit](auto target,auto direction,auto transport,auto host,View raw){emit(target,direction,transport,host,raw);};
        }
        std::optional<Session::Capture> capture;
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
                if(options.backup_scope)require(gateways.front().logical_address==options.backup_scope->gateway,"Observed gateway differs from profile");
                Route route;route.gateway=gateways.front();route.tester=*options.tester;route.ecu=options.ecu.value_or(options.targets?options.targets->front():0);
                route.timeout_ms=query.timeout_ms;route.p2_ms=options.p2.value_or(route.timeout_ms);
                route.p2_star_ms=options.p2_star.value_or(route.timeout_ms);
                route.activation_type=static_cast<std::uint8_t>(options.routing.value_or(0));route.oem=options.oem;
                route.tls=options.stream.tls;route.current=query.current;route.trace=query.trace;
                route.validate();
                route.activation_deadline=std::chrono::steady_clock::now()+std::chrono::milliseconds(route.timeout_ms);
                const auto& expected=*query.vin;
                V report;
                if(options.targets){
                    const bool obd=options.action=="obd-ecu-inventory";
                    report=inventory_ecus(route,*options.targets,query,factory,obd,inventory_trace,
                        [&](const Array& rows,std::size_t total){
                            Object partial{{"vin",str(expected)},{"tester",num(route.tester)},
                                {"gateway_logical_address",num(route.gateway.logical_address)},{"gateway_host",str(route.gateway.host)},
                                {"transport",str(route.tls?"TLS":"TCP")},{"service_protocol",str(obd?"OBDonUDS":"UDS")},
                                {"requested_targets",num(total)},{"targets_completed",num(rows.size())},
                                {"targets",V{rows}},{"complete",V{false}}};
                            output(stderr,json::serialize(V{Object{{"inventory_progress",V{std::move(partial)}}}}));
                        });
                }else{
                std::optional<ApprovedSequence> approved;
                if(options.commands){
                    approved=confirm_sequence(route,*options.commands,terminal_answer,
                        [](std::string_view line){output(stderr,line);},options.french);
                    if(!approved){
                        file.finish();require(cd::interrupts::current(),"CANCELLED");
                        result["cancelled"]=V{true};result["commands_sent"]=num(0);
                        output(stdout,json::serialize(V{std::move(result)}));return 0;
                    }
                    const auto again=discover(query);
                    require(again.size()==1&&again.front().same_identity(route.gateway),"Gateway changed after confirmation");
                    sequence_progress=Object{{"vin",str(expected)},{"ecu",num(route.ecu)},{"tester",num(route.tester)},
                        {"gateway_logical_address",num(route.gateway.logical_address)},{"gateway_host",str(route.gateway.host)},
                        {"transport",str(route.tls?"TLS":"TCP")},{"service_protocol",str("UDS")},
                        {"requested_commands",num(options.commands->size())},{"commands_completed",num(0)}};
                    // Waiting for a person is not part of the routing deadline.
                    route.activation_deadline=std::chrono::steady_clock::now()+std::chrono::milliseconds(route.timeout_ms);
                }
                Session session(route,factory(route,route.tls?3496:13400));
                if(approved){
                    const auto replies=session.execute_sequence(std::move(*approved),[&](unsigned index,View reply){
                        require(index==sequence_progress.at("commands_completed").unsigned_integer()+1&&index<=options.commands->size(),"Unexpected sequence reply index");
                        auto event=sequence_progress;
                        event["commands_completed"]=num(index);event["index"]=num(index);event["response"]=str(hex(reply));
                        event["partial"]=V{true};event["complete"]=V{false};
                        output(stderr,json::serialize(V{Object{{"sequence_progress",V{std::move(event)}}}}));
                        sequence_progress["commands_completed"]=num(index);
                    });
                    Array responses;for(const auto& reply:replies)responses.push_back(str(hex(reply)));
                    report=V{Object{{"vin",str(expected)},{"responses",V{std::move(responses)}},{"commands_completed",num(replies.size())}}};
                }else if(options.backup_scope){
                    capture=session.capture_region(*options.backup_scope,[&](unsigned pass,std::size_t done,std::size_t total){
                        output(stderr,std::string(options.french?"Passe ":"Pass ")+std::to_string(pass)+"/2: "+
                            std::to_string(done)+"/"+std::to_string(total));
                    });
                    report=V{Object{{"vin",str(expected)}}};
                }else if(options.action=="vin")report=V{Object{{"vin",str(session.verify_vin(expected))}}};
                else if(options.action=="obd-identify")report=session.identify_obd(expected);
                else if(options.action=="obd-did")report=session.read_obd_did(expected,*options.did);
                else if(options.dtc_read.sub)report=session.read_dtc(expected,options.dtc_read);
                else if(options.action=="monitor"||options.action=="obd-monitor"||options.action=="monitor-dids"||options.action=="obd-monitor-dids"){
                    const bool obd=options.action.starts_with("obd-");
                    const auto requested=options.samples.value_or(10);
                    progress=Object{{"vin",str(expected)},{"ecu",num(route.ecu)},{"tester",num(route.tester)},
                        {"gateway_logical_address",num(route.gateway.logical_address)},{"gateway_host",str(route.gateway.host)},
                        {"transport",str(route.tls?"TLS":"TCP")},{"service_protocol",str(obd?"OBDonUDS":"UDS")},
                        {"requested_samples",num(requested)},{"verified_samples",num(0)}};
                    report=session.monitor(expected,options.did,options.layout.value_or(Layout{}),requested,
                        options.interval_ms.value_or(1000),obd,[&](const V& row){
                            const auto index=row.at("index").unsigned_integer();
                            require(index==progress.at("verified_samples").unsigned_integer()+1&&index<=requested,"Unexpected sample index");
                            auto evidence=row.object();
                            for(const auto& [key,value]:progress)if(key!="requested_samples"&&key!="verified_samples")evidence.emplace(key,value);
                            output(stderr,json::serialize(V{Object{{"partial_sample",V{std::move(evidence)}}}}));
                            progress["verified_samples"]=num(index);
                        });
                }
                else if(options.layout)report=session.read_dids(expected,*options.layout,options.action=="obd-dids");
                else{
                    const bool scaling=options.action=="scaling-did";
                    const auto data=session.read_verified_did(expected,*options.did,scaling);
                    report=V{Object{{"vin",str(expected)},{"did",num(*options.did)},
                        {scaling?"scaling_data":"data",str(hex(data))}}};
                }
                session.finish();
                if(options.backup_scope){
                    // The archive cannot be published before clean transport
                    // retirement and the final gateway identity check.
                    const auto final_gateway=discover(query);
                    require(final_gateway.size()==1&&final_gateway.front().same_identity(route.gateway),"Gateway changed after capture");
                }
                if(options.commands){
                    const auto final_gateway=discover(query);
                    require(final_gateway.size()==1&&final_gateway.front().same_identity(route.gateway),"Gateway changed after sequence");
                }
                result.emplace("ecu",num(route.ecu));result.emplace("tester",num(route.tester));result.emplace("tls",V{route.tls});
                }
                result.insert(report.object().begin(),report.object().end());
            }
        }else{
            Array list;for(const auto& gateway:gateways)list.push_back(gateway_json(gateway));
            result.emplace("gateways",V{std::move(list)});
        }
        file.finish();
        require(cd::interrupts::current(),"CANCELLED");
        if(capture){
            const auto saved=doip_archive::save_capture(options.backup_output,options.profile,*options.backup_scope,
                capture->first,capture->second,cd::interrupts::current);
            result.insert(saved.object().begin(),saved.object().end());
        }
        if(!sequence_progress.empty()){
            require(sequence_progress.at("commands_completed").unsigned_integer()==sequence_progress.at("requested_commands").unsigned_integer(),"Incomplete sequence");
            result["sequence_complete"]=V{true};
        }
        if(!progress.empty()){
            require(progress.at("verified_samples").unsigned_integer()==progress.at("requested_samples").unsigned_integer(),"Incomplete monitoring");
            result.insert(progress.begin(),progress.end());result["capture_complete"]=V{true};
        }
        output(stdout,json::serialize(V{std::move(result)}));return 0;
    }catch(const NegativeResponse& e){
        failed_monitor();failed_sequence();
        try{output(stderr,json::serialize(V{Object{{"diagnostic_error",V{Object{
            {"reason",str("uds_negative_response")},{"failure_code",num(e.code)},{"nrc",num(e.code)},
            {"requested_service",num(e.service)},{"complete",V{false}}}}}}}));}catch(...){}
        fprintf(stderr,"DoIP: %s\n",e.what());return 2;
    }catch(const Refusal& e){
        failed_monitor();failed_sequence();
        try{output(stderr,json::serialize(V{Object{{"diagnostic_error",V{Object{
            {"reason",str(e.layer)},{"failure_code",num(e.code)},{"complete",V{false}}}}}}}));}catch(...){}
        fprintf(stderr,"DoIP: %s\n",e.what());return 2;
    }catch(const std::exception& e){failed_monitor();failed_sequence();fprintf(stderr,"DoIP: %s\n",e.what());return 2;}
}
}
