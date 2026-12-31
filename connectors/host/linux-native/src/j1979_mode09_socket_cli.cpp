#include "j1979_mode09_physical.hpp"
#include "j1979_pid_availability.hpp"
#include "j1979_mode06_physical.hpp"
#include "j1979_mode06_review.hpp"
#include "j1979_mode09_review.hpp"
#include "j1979_mode09_data_review.hpp"
#include "j1979_elm_can.hpp"
#include "j1979_elm_monitor_evidence.hpp"
#include <memory>
#include <stdexcept>
#include "j1979_can.h"
#include "j1979_isotp.h"
#include "j1979_socketcan_bitrate.hpp"
#include "native_evidence_io.hpp"
#include <algorithm>
#include <array>
#include <charconv>
#include <chrono>
#include <csignal>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <iostream>
#include <span>
#include <string>
#include <string_view>
#include <vector>
#include <unistd.h>
namespace cd::j1979::mode09 {
namespace {
volatile std::sig_atomic_t cancelled=0;
void interrupt(int){cancelled=1;}
struct SignalScope{
    struct sigaction previous_int{},previous_term{};
    SignalScope(){
        struct sigaction action{};
        action.sa_handler=interrupt;
        sigemptyset(&action.sa_mask);
        if(sigaction(SIGINT,&action,&previous_int)!=0)
            throw std::runtime_error("Cannot install SIGINT handler");
        if(sigaction(SIGTERM,&action,&previous_term)!=0){
            (void)sigaction(SIGINT,&previous_int,nullptr);
            throw std::runtime_error("Cannot install SIGTERM handler");
        }
    }
    ~SignalScope(){
        (void)sigaction(SIGTERM,&previous_term,nullptr);
        (void)sigaction(SIGINT,&previous_int,nullptr);
    }
};
struct Link{
    j1979_isotp_link value{};
    Link(){value.socket_fd=-1;}
    ~Link(){j1979_isotp_close(&value);}
};
struct Options{
    std::string interface,port,output,trace;
    std::uint32_t tx{},rx{};
    unsigned baud{},budget{},profile{},serial_baud{},pidMode{},freezeFrame{};
    std::uint8_t infoType{},mid{};
    bool approved{},readData{},readMonitor{},inventoryMonitor{},campaignMonitor{},campaignData{},elm{};
};
bool number(std::string_view text,std::uint32_t& out,int base){
    if(text.empty()||text.size()>12||text.front()=='-'||text.front()=='+')return false;
    if(base==16&&text.size()>2&&text.substr(0,2)=="0x")text.remove_prefix(2);
    if(text.empty())return false;
    std::uint32_t parsed{};
    const auto [end,error]=std::from_chars(text.data(),text.data()+text.size(),parsed,base);
    if(error!=std::errc{}||end!=text.data()+text.size())return false;
    out=parsed;return true;
}
bool parse(int argc,char** argv,Options& o){
    if(argc<3||!argv||!argv[1])return false;
    const std::string_view command(argv[1]);
    if(command!="--j1979-mode08-discover"&&command!="--j1979-mode08-elm-discover"&&
       command!="--j1979-pids" && command!="--j1979-elm-pids" &&
       command!="--j1979-mode09-socketcan" &&
       command!="--j1979-mode09-read" &&
       command!="--j1979-mode09-campaign" && command!="--j1979-mode09-elm-campaign" &&
       command!="--j1979-mode06-read" &&
       command!="--j1979-mode06-discover" &&
       command!="--j1979-mode06-campaign" &&
       command!="--j1979-mode06-elm-campaign" &&
       command!="--j1979-mode06-elm-discover" &&
       command!="--j1979-mode06-elm-read" &&
       command!="--j1979-mode09-elm-discover" &&
       command!="--j1979-mode09-elm-read")return false;
    const bool pid=command=="--j1979-pids"||command=="--j1979-elm-pids";
    const bool controls=command=="--j1979-mode08-discover"||command=="--j1979-mode08-elm-discover";
    if(controls)o.pidMode=8;
    o.elm=command=="--j1979-mode09-elm-campaign"||command=="--j1979-mode08-elm-discover"||command=="--j1979-elm-pids"||command=="--j1979-mode06-elm-campaign"||command=="--j1979-mode06-elm-read"||command=="--j1979-mode06-elm-discover"||
        command=="--j1979-mode09-elm-discover"||command=="--j1979-mode09-elm-read";
    o.campaignData=command=="--j1979-mode09-campaign"||command=="--j1979-mode09-elm-campaign";
    o.readData=command=="--j1979-mode09-read"||command=="--j1979-mode09-elm-read";
    o.readMonitor=command=="--j1979-mode06-read"||command=="--j1979-mode06-elm-read";
    o.inventoryMonitor=command=="--j1979-mode06-discover"||command=="--j1979-mode06-elm-discover";
    o.campaignMonitor=command=="--j1979-mode06-campaign"||command=="--j1979-mode06-elm-campaign";
    bool has_if=false,has_tx=false,has_rx=false,has_baud=false,
         has_budget=false,has_output=false,has_info=false,has_mid=false,
         has_port=false,has_profile=false,has_serial_baud=false,has_mode=false,has_frame=false;
    for(int i=2;i<argc;++i){
        const std::string_view option(argv[i]?argv[i]:"");
        if(option=="--confirm-physical-channel"){
            if(o.approved)return false;
            o.approved=true;continue;
        }
        if(i+1>=argc||!argv[i+1]||!*argv[i+1])return false;
        const std::string_view value(argv[++i]);
        std::uint32_t v{};
        if(option=="--interface"&&!has_if){o.interface=value;has_if=true;}
        else if(option=="--port"&&!has_port){o.port=value;has_port=true;}
        else if(option=="--profile"&&!has_profile&&number(value,v,10)){o.profile=v;has_profile=true;}
        else if(option=="--serial-baud"&&!has_serial_baud&&number(value,v,10)){o.serial_baud=v;has_serial_baud=true;}
        else if(option=="--output-json"&&!has_output){o.output=value;has_output=true;}
        else if(option=="--trace-output"&&o.trace.empty()){o.trace=value;}
        else if(option=="--tx"&&!has_tx&&number(value,v,16)){o.tx=v;has_tx=true;}
        else if(option=="--rx"&&!has_rx&&number(value,v,16)){o.rx=v;has_rx=true;}
        else if(option=="--baud"&&!has_baud&&(value=="auto"||number(value,v,10))){
            if(value!="auto"&&v!=250000&&v!=500000)return false;
            o.baud=v;has_baud=true;
        }
        else if(option=="--timeout-ms"&&!has_budget&&number(value,v,10)){
            o.budget=v;has_budget=true;
        }else if(option=="--j1979-mode"&&pid&&!has_mode&&number(value,v,10)&&(v==1||v==2)){
            o.pidMode=v;has_mode=true;
        }else if(option=="--freeze-frame"&&pid&&!has_frame&&number(value,v,10)&&v<=255){
            o.freezeFrame=v;has_frame=true;
        }else if(option=="--info-type"&&!has_info&&value.size()==2&&
                 number(value,v,16)&&cd::j1979::mode09::implemented_read_type(v)){
            o.infoType=static_cast<std::uint8_t>(v);has_info=true;
        }else if(option=="--mid"&&!has_mid&&o.readMonitor&&value.size()==2&&
                 number(value,v,16)&&v>=1&&v<=255&&v%32!=0){
            o.mid=static_cast<std::uint8_t>(v);has_mid=true;
        }else return false;
    }
    const bool transport=o.elm?
        (!has_if&&!has_baud&&has_port&&has_profile&&has_serial_baud&&
         o.port.starts_with("/dev/")&&o.port.size()<=4096&&
         o.serial_baud>=1200&&o.serial_baud<=1000000&&
         cd::elmcan::Scope{o.profile,o.tx,o.rx}.valid()):
        (has_if&&!has_port&&!has_profile&&!has_serial_baud&&
         j1979_isotp_valid_interface(o.interface.c_str())&&
         (o.baud==0||o.baud==250000||o.baud==500000));
    return o.approved&&has_tx&&has_rx&&has_budget&&transport&&
        has_output&&(pid==has_mode)&&(has_frame==(o.pidMode==2))&&(o.elm==!o.trace.empty())&&(o.readData==has_info)&&(o.readMonitor==has_mid)&&
        j1979_can_physical_pair(o.tx,o.rx)&&
        o.budget>=100&&o.budget<=30000&&!o.output.empty();
}
std::uint64_t now_ms(){
    const auto elapsed=std::chrono::steady_clock::now().time_since_epoch();
    return static_cast<std::uint64_t>(
        std::chrono::duration_cast<std::chrono::milliseconds>(elapsed).count());
}
std::span<const unsigned char> bytes(std::string_view text){
    return {reinterpret_cast<const unsigned char*>(text.data()),text.size()};
}
void validate_report(const Options& o,std::string_view report){
    bool valid=false;
    if(o.pidMode){
        (void)cd::j1979::pid::review(report);valid=true;
    }else if(o.readMonitor){
        cd::j1979::mode06::Review proof{};
        valid=cd::j1979::mode06::replay_physical_report(report,proof);
    }else if(o.campaignMonitor){
        std::string proof;
        valid=cd::j1979::mode06::replay_campaign_report(report,proof);
    }else if(o.inventoryMonitor){
        std::string proof;
        valid=cd::j1979::mode06::replay_inventory_report(report,proof);
    }else if(o.campaignData){
        std::string proof;valid=replay_data_campaign(report,proof);
    }else if(o.readData){
        DataReview proof{};
        valid=replay_physical_data(report,proof);
    }else{
        Review proof{};
        valid=replay_can_report(report,proof);
    }
    if(!valid)throw std::runtime_error("Independent application evidence replay failed");
}
int read_elm(const Options& o,cd::evidenceio::ReservedOutput& output,
    cd::evidenceio::ReservedOutput& trace){
    auto current=[&](){return !cancelled&&output.empty()&&trace.empty();};
    auto link=cd::legacy::serial_link(o.port,o.serial_baud,current);
    if(!link)throw std::runtime_error("Cannot open selected ELM serial interface");
    cd::elmcan::Session session(*link,{o.profile,o.tx,o.rx},current);
    // Setup has its own bounded AT-command deadlines. The diagnostic
    // timeout starts only after the exact fixed CAN protocol is confirmed.
    session.configure();
    auto exchange=[&](std::span<const std::uint8_t> req,
                      std::vector<std::uint8_t>& response,unsigned timeout){
        std::array<std::uint8_t,4095> buffer{};
        auto n=buffer.size();
        const auto status=o.pidMode?session.exchange_pid_bitmap(o.pidMode,o.freezeFrame,req,buffer,n,timeout):
            session.exchange(req,buffer,n,timeout);
        if(status==0&&n>0&&n<=buffer.size())response.assign(buffer.begin(),buffer.begin()+n);
        else if(status==0)return -1;
        return status;
    };
    auto active=[&]{return session.current();};
    std::string report;
    std::size_t observed_info_types=0,refused_info_types=0,unimplemented_info_types=0;
    if(o.pidMode){
        const auto inventory=cd::j1979::pid::discover(exchange,active,now_ms,o.budget,o.pidMode,o.freezeFrame);
        report=cd::j1979::pid::encode(inventory,{o.tx,o.rx,o.profile<=7?500000u:250000u,
            "ELM327_PHYSICAL_CAN_LINK","ELM327:profile="+std::to_string(o.profile)});
    }else if(o.readMonitor){
        const auto capture=cd::j1979::mode06::discover_and_read(exchange,active,now_ms,o.budget,o.mid);
        report=cd::j1979::mode06::elm_report(capture,o.tx,o.rx,o.profile);
    }else if(o.campaignMonitor){
        const auto capture=cd::j1979::mode06::discover_and_read_all(exchange,active,now_ms,o.budget);
        report=cd::j1979::mode06::elm_campaign_report(capture,o.tx,o.rx,o.profile);
    }else if(o.inventoryMonitor){
        const auto capture=cd::j1979::mode06::discover_physical(exchange,active,now_ms,o.budget);
        report=cd::j1979::mode06::elm_inventory_report(capture,o.tx,o.rx,o.profile);
    }else if(o.campaignData){
        const auto capture=discover_and_read_all_data(exchange,active,now_ms,o.budget);
        report=elm_data_campaign_report(capture,o.tx,o.rx,o.profile);
        observed_info_types=std::count_if(capture.observations.begin(),capture.observations.end(),
            [](const auto& row){return !row.values.empty();});
        refused_info_types=capture.observations.size()-observed_info_types;
        unimplemented_info_types=std::count_if(capture.availability.supported.begin(),capture.availability.supported.end(),
            [](auto type){return type%32!=0&&!implemented_read_type(type);});
    }else if(o.readData){
        const auto capture=discover_and_read_data(exchange,active,now_ms,o.budget,o.infoType);
        report=elm_data_report(capture,o.tx,o.rx,o.profile);
    }else{
        const auto capture=discover_physical(exchange,active,now_ms,o.budget);
        report=elm_report(capture,o.tx,o.rx,o.profile);
    }
    if(!active())throw std::runtime_error("ELM context revoked before report");
    if(!link->finish())throw std::runtime_error("ELM local serial retirement could not be verified");
    if(cancelled)return 2;
    validate_report(o,report);
    const auto transcript=cd::elmcan::monitor::capture(session.scope(),session.evidence(),report);
    if(cancelled||!output.empty()||!trace.empty())return 2;
    if(!trace.persist(bytes(transcript)))
        throw std::runtime_error("ELM transcript reservation or readback failed");
    if(cancelled||!trace.preserved(bytes(transcript)))return 2;
    if(!output.persist(bytes(report))||!trace.preserved(bytes(transcript))||
       !output.preserved(bytes(report))||!trace.finish()||!output.finish()||cancelled)
        throw std::runtime_error("ELM evidence publication could not be verified");
    if(o.campaignData)std::cout<<"Implemented Mode 09 InfoTypes observed: "<<observed_info_types
        <<"; refused: "<<refused_info_types
        <<"; advertised without implemented decoder: "<<unimplemented_info_types<<".\n";
    std::cout<<"Read-only ELM CAN report and raw transcript saved. No vehicle identity or physical qualification.\n";
    return 0;
}
}
int socket_discovery_cli(int argc,char** argv) noexcept{
    try{
        Options o{};
        if(!parse(argc,argv,o)){
            std::cerr<<"Mode 08 read-only support: --j1979-mode08-discover OR --j1979-mode08-elm-discover (no mode/frame flags).\n"
                "PID support: --j1979-pids (SocketCAN) OR --j1979-elm-pids (serial ELM) "
                "--j1979-mode 1|2 [--freeze-frame 0..255 (required for Mode 2)] with the corresponding transport options below.\n"
                "Usage: --j1979-mode09-socketcan OR --j1979-mode09-read OR --j1979-mode09-campaign OR --j1979-mode06-read OR --j1979-mode06-discover OR --j1979-mode06-campaign "
                 "--interface can0 --tx 7E0 --rx 7E8 [--baud auto|250000|500000] "
                "--timeout-ms 10000 --output-json NEW.json "
                "[--info-type 02|04|06|08|0A|0B|0D|0F|10|11|12 | --mid 21] --confirm-physical-channel\n"
                "ELM: --j1979-mode06-elm-read OR --j1979-mode06-elm-discover OR --j1979-mode06-elm-campaign OR --j1979-mode09-elm-discover OR --j1979-mode09-elm-read OR --j1979-mode09-elm-campaign "
                "--port /dev/ttyUSB0 --serial-baud 38400 --profile 6 --tx 7E0 --rx 7E8 "
                "--timeout-ms 10000 --output-json NEW.json --trace-output TRACE.json [--mid 21 | --info-type 02] --confirm-physical-channel\n";return 2;
        }
        if(!isatty(STDIN_FILENO)){
            std::cerr<<"A local, interactive operator is required for physical ECU access\n";return 2;
        }
        std::cerr<<(o.pidMode==8?"Read-only Mode 08 control inventory":o.pidMode?"Read-only Mode 01/02 PID inventory":(o.readMonitor||o.inventoryMonitor||o.campaignMonitor)?"Read-only Mode 06":"Read-only Mode 09")
                 <<" on selected ECU and "<<(o.elm?"fixed ELM CAN adapter":"SocketCAN interface")<<". "
                   "Confirm vehicle stationary and interface correct; Type yes: ";
        char consent[16]{};
        if(!fgets(consent,sizeof(consent),stdin)||std::strcmp(consent,"yes\n"))return 2;
        cancelled=0;SignalScope guard{};
        cd::evidenceio::ReservedOutput output(o.output.c_str());
        if(o.elm){
            cd::evidenceio::ReservedOutput trace(o.trace.c_str());
            return read_elm(o,output,trace);
        }
        // Auto reads the configured physical link; it never changes the
        // kernel bit timing or probes by transmitting at a guessed speed.
        if(o.baud==0){
            const bool at250=cd::j1979::socketcan::matches_configured_bitrate(o.interface,250000);
            const bool at500=cd::j1979::socketcan::matches_configured_bitrate(o.interface,500000);
            if(cancelled)return 2;
            if(at250==at500){
                std::cerr<<"Auto bitrate unavailable: select a verified physical interface and manual baud; no request sent\n";
                return cd::j1979::socketcan::automatic_bitrate_unavailable_exit;
            }
            o.baud=at250?250000:500000;
            std::cerr<<"Auto: SocketCAN configured bitrate "<<o.baud<<" bit/s; "
                <<"identifier format "<<((o.tx>0x7FF||o.rx>0x7FF)?29:11)
                <<" bits (selected ECU addresses). Vehicle response not yet verified.\n";
        }
        // The caller-declared --baud is not evidence of SocketCAN bit timing.
        // Fail closed for a different, absent, virtual, or DOWN interface,
        // before sending a single diagnostic request.
        if(!cd::j1979::socketcan::matches_configured_bitrate(
            o.interface,o.baud)){
            std::cerr<<"SocketCAN interface speed differs from --baud or cannot be verified\n";
            return 2;
        }
        Link link{};
        if(!j1979_isotp_open(&link.value,o.interface.c_str(),o.tx,o.rx,&cancelled)){
            std::cerr<<"Cannot open selected physical ISO-TP pair\n";return 2;
        }
        auto exchange=[&](std::span<const std::uint8_t> request,
                std::vector<std::uint8_t>& reply,unsigned timeout)->int{
            std::array<std::uint8_t,J1979_CAN_MAX_PAYLOAD+1> buffer{};
            std::size_t size=buffer.size();
            // Revalidate immediately before each Mode 09 TX; the operator's
            // earlier preflight is not a permanent interface-speed guarantee.
            if(cancelled||!output.empty()||!cd::j1979::socketcan::matches_configured_bitrate(
                o.interface,o.baud))return -1;
            const int status=o.pidMode?j1979_isotp_exchange_pid_bitmap(&link.value,request.data(),request.size(),
                buffer.data(),&size,timeout,o.pidMode,o.freezeFrame):j1979_isotp_exchange(&link.value,request.data(),request.size(),
                buffer.data(),&size,timeout);
            // A response cannot establish evidence if the selected interface
            // changed while the blocking receive was in progress.
            if(cancelled||!output.empty()||!j1979_isotp_current(&link.value)||
               !cd::j1979::socketcan::matches_configured_bitrate(o.interface,o.baud))return -1;
            if(status==0){
                if(!size||size>buffer.size())return -1;
                reply.assign(buffer.begin(),buffer.begin()+size);
            }
            return status;
        };
        const auto publish=[&](std::string_view report){
            // All seven SocketCAN read-only paths share the same final
            // checks. Do not publish a success after uncertain local close.
            if(cancelled||!output.empty()||!j1979_isotp_current(&link.value)||
               !cd::j1979::socketcan::matches_configured_bitrate(o.interface,o.baud))return false;
            if(!j1979_isotp_close_checked(&link.value))return false;
            if(cancelled)return false;
            validate_report(o,report);
            return !cancelled&&output.persist(bytes(report))&&output.preserved(bytes(report))&&
                output.finish()&&!cancelled;
        };
        if(o.pidMode){
            const auto inventory=cd::j1979::pid::discover(exchange,
                [&]{return !cancelled&&output.empty()&&j1979_isotp_current(&link.value);},
                now_ms,o.budget,o.pidMode,o.freezeFrame);
            if(!j1979_isotp_current(&link.value)||!cd::j1979::socketcan::matches_configured_bitrate(o.interface,o.baud))return 2;
            const auto report=cd::j1979::pid::encode(inventory,{o.tx,o.rx,o.baud,"SOCKETCAN_PHYSICAL_LINK","SocketCAN:"+o.interface});
            if(!publish(report))return 2;
            std::cout<<"Read-only inventory saved. No actuator execution, measurement or ECU authentication.\n";
            return 0;
        }
        if(o.readMonitor){
            const auto captured=cd::j1979::mode06::discover_and_read(exchange,
                [&]{return !cancelled&&output.empty()&&j1979_isotp_current(&link.value);},
                now_ms,o.budget,o.mid);
            if(!j1979_isotp_current(&link.value) ||
               !cd::j1979::socketcan::matches_configured_bitrate(
                   o.interface,o.baud))return 2;
            const auto report=cd::j1979::mode06::socket_report(
                captured,o.tx,o.rx,o.baud,o.interface);
            if(!publish(report)){
                std::cerr<<"Mode 06 physical monitor report requires a new JSON file\n";
                return 2;
            }
            std::cout<<"Read-only Mode 06 MID "<<static_cast<unsigned>(o.mid)
                <<" observed on one selected ECU. No monitor verdict or vehicle verification.\n";
            return 0;
        }
        if(o.campaignMonitor){
            const auto campaign=cd::j1979::mode06::discover_and_read_all(exchange,
                [&]{return !cancelled&&output.empty()&&j1979_isotp_current(&link.value);},now_ms,o.budget);
            if(!j1979_isotp_current(&link.value)||
               !cd::j1979::socketcan::matches_configured_bitrate(o.interface,o.baud))return 2;
            const auto report=cd::j1979::mode06::socket_campaign_report(campaign,o.tx,o.rx,o.baud,o.interface);
            if(!publish(report))return 2;
            std::cout<<"Mode 06 advertised test MIDs read: "<<campaign.observations.size()
                <<". No monitor verdict or physical qualification.\n";
            return 0;
        }
        if(o.inventoryMonitor){
            const auto capture=cd::j1979::mode06::discover_physical(exchange,
                [&]{return !cancelled&&output.empty()&&j1979_isotp_current(&link.value);},now_ms,o.budget);
            if(!j1979_isotp_current(&link.value)||!cd::j1979::socketcan::matches_configured_bitrate(o.interface,o.baud))return 2;
            const auto report=cd::j1979::mode06::socket_inventory_report(capture,o.tx,o.rx,o.baud,o.interface);
            if(!publish(report))return 2;
            std::cout<<"Mode 06 inventory saved; no monitor verdict.\n";return 0;
        }
        if(o.campaignData){
            const auto data=discover_and_read_all_data(exchange,
                [&]{return !cancelled&&output.empty()&&j1979_isotp_current(&link.value);},now_ms,o.budget);
            if(!j1979_isotp_current(&link.value)||!cd::j1979::socketcan::matches_configured_bitrate(o.interface,o.baud))return 2;
            const auto report=socket_data_campaign_report(data,o.tx,o.rx,o.baud,o.interface);
            if(!publish(report))return 2;
            const auto observed=std::count_if(data.observations.begin(),data.observations.end(),
                [](const auto& row){return !row.values.empty();});
            const auto unknown=std::count_if(data.availability.supported.begin(),data.availability.supported.end(),
                [](auto type){return type%32!=0&&!implemented_read_type(type);});
            std::cout<<"Implemented Mode 09 InfoTypes observed: "<<observed
                <<"; refused: "<<data.observations.size()-observed
                <<"; advertised without implemented decoder: "<<unknown<<".\n";
            return 0;
        }
        if(o.readData){
            const auto data=discover_and_read_data(exchange,
                [&]{return !cancelled&&output.empty()&&j1979_isotp_current(&link.value);},
                now_ms,o.budget,o.infoType);
            if(!j1979_isotp_current(&link.value) ||
               !cd::j1979::socketcan::matches_configured_bitrate(
                   o.interface,o.baud))return 2;
            const auto report=socket_data_report(data,o.tx,o.rx,o.baud,o.interface);
            if(!publish(report)){
                std::cerr<<"Physical Mode 09 data needs a new verified JSON file\n";return 2;
            }
            std::cout<<"Mode 09 InfoType "<<static_cast<unsigned>(o.infoType)
                <<" observed on one selected ECU. Vehicle identity and physical "
                  "qualification are NOT established.\n";
            return 0;
        }
        const auto pages=discover_physical(exchange,
            [&]{return !cancelled&&output.empty()&&j1979_isotp_current(&link.value);},now_ms,o.budget);
        if(!j1979_isotp_current(&link.value) ||
           !cd::j1979::socketcan::matches_configured_bitrate(
               o.interface,o.baud))return 2;
        const auto report=socket_report(pages,o.tx,o.rx,o.baud,o.interface);
        if(!publish(report)){
            std::cerr<<"Mode 09 evidence must be saved to a new verified file\n";return 2;
        }
        std::cout<<"Mode 09 pages: "<<pages.pages.size()
            <<". Real vehicle, ECU identity and write permissions NOT verified.\n";
        return 0;
    }catch(const std::exception& e){
        std::cerr<<"J1979 Mode 06/09 SocketCAN: "<<e.what()<<"\n";return 2;
    }catch(...){std::cerr<<"J1979 Mode 06/09 SocketCAN failed\n";return 2;}
}
}
