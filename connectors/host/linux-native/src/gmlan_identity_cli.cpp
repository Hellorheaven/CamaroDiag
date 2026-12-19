#include "gmlan_identity.hpp"
#include "j1979_isotp.h"
#include "j1979_socketcan_bitrate.hpp"
#include "j1979_can.h"
#include "native_json.hpp"
#include <charconv>
#include <csignal>
#include <cstdio>
#include <fcntl.h>
#include <iostream>
#include <locale>
#include <memory>
#include <sstream>
#include <unistd.h>
namespace cd::gmlan {
namespace {
volatile sig_atomic_t cancelled=0;
void cancel(int){cancelled=1;}
struct Link {
    j1979_isotp_link value{};
    Link(){value.socket_fd=-1;}
    ~Link(){j1979_isotp_close(&value);}
};
struct Signals {
    decltype(std::signal(SIGINT,cancel)) old_int,old_term;
    Signals():old_int(std::signal(SIGINT,cancel)),old_term(std::signal(SIGTERM,cancel)){}
    ~Signals(){
        if(old_int!=SIG_ERR)std::signal(SIGINT,old_int);
        if(old_term!=SIG_ERR)std::signal(SIGTERM,old_term);
    }
    bool valid()const{return old_int!=SIG_ERR&&old_term!=SIG_ERR;}
};
int fail(const char* message){std::cerr<<message<<'\n';return 2;}
bool address(const char* s,unsigned& value){
    if(!s)return false;
    std::string_view text(s);
    if(text.starts_with("0x")||text.starts_with("0X"))text.remove_prefix(2);
    if(text.empty()||text.size()>8)return false;
    const auto [end,ec]=std::from_chars(text.data(),text.data()+text.size(),value,16);
    return ec==std::errc{}&&end==text.data()+text.size()&&value<=0x1fffffffu;
}
std::string hex(Bytes data){
    constexpr char digits[]="0123456789ABCDEF";std::string out;
    for(auto b:data){out+=digits[b>>4];out+=digits[b&15];}
    return out;
}
void identity(std::ostream& out,const Identity& i){
    out<<"{\"vin\":"<<(i.vin.empty()?"null":json::quote(i.vin))<<",\"osid\":";
    if(i.osid)out<<i.osid;else out<<"null";
    out<<",\"did\":";if(i.did)out<<unsigned(i.did);else out<<"null";
    out<<'}';
}
std::string report(const Result& r,const char* vin,const char* iface,unsigned tx,unsigned rx){
    std::ostringstream out;out.imbue(std::locale::classic());
    out<<"{\"schema\":\"camarodiag-gmlan-identity-linux-v1\",\"read_only\":true,"
        "\"physical_vehicle_verified\":false,\"flash_hardware_qualified\":false,"
        "\"permits_programming\":false,\"expected_vin\":"<<json::quote(vin)
       <<",\"interface\":"<<json::quote(iface)<<",\"tx_can_id\":"<<tx<<",\"rx_can_id\":"<<rx
       <<",\"completed\":"<<(r.completed?"true":"false")<<",\"stop_reason\":"
       <<(r.stop_reason.empty()?"null":json::quote(r.stop_reason))<<",\"first\":";
    identity(out,r.first);out<<",\"second\":";identity(out,r.second);out<<",\"steps\":[";
    for(std::size_t i=0;i<r.steps.size();++i){
        const auto& s=r.steps[i];if(i)out<<',';
        out<<"{\"request_hex\":"<<json::quote(hex(s.request))<<",\"response_hex\":"
           <<(s.response.empty()?"null":json::quote(hex(s.response)))<<",\"transport_result\":"
           <<s.transport_result<<'}';
    }
    out<<"]}\n";return out.str();
}
std::string failure_report(const FailureResult& r,const char* vin,const char* iface,unsigned tx,unsigned rx){
    std::ostringstream out;out.imbue(std::locale::classic());
    out<<"{\"schema\":\"camarodiag-gmlan-failure-records-linux-v1\",\"read_only\":true,"
        "\"physical_vehicle_verified\":false,\"flash_hardware_qualified\":false,"
        "\"permits_programming\":false,\"expected_vin\":"<<json::quote(vin)
       <<",\"interface\":"<<json::quote(iface)<<",\"tx_can_id\":"<<tx<<",\"rx_can_id\":"<<rx
       <<",\"completed\":"<<(r.completed?"true":"false")<<",\"stop_reason\":"
       <<(r.stop_reason.empty()?"null":json::quote(r.stop_reason))
       <<",\"first_vin\":"<<(r.first_vin.empty()?"null":json::quote(r.first_vin))
       <<",\"final_vin\":"<<(r.final_vin.empty()?"null":json::quote(r.final_vin))
       <<",\"index_observed\":"<<(r.index_observed?"true":"false")<<",\"index_status\":";
    if(r.index_observed)out<<unsigned(r.index.status);else out<<"null";
    out<<",\"record_ids\":[";
    for(std::size_t i=0;i<r.index.ids.size();++i){
        if(i)out<<',';
        out<<json::quote(hex(r.index.ids[i]));
    }
    out<<"],\"steps\":[";
    for(std::size_t i=0;i<r.steps.size();++i){
        const auto& s=r.steps[i];if(i)out<<',';
        out<<"{\"request_hex\":"<<json::quote(hex(s.request))<<",\"response_hex\":"
           <<(s.response.empty()?"null":json::quote(hex(s.response)))<<",\"transport_result\":"
           <<s.transport_result<<'}';
    }
    out<<"]}\n";return out.str();
}
std::string flexfuel_report(const FlexFuelResult& r,const char* iface,unsigned tx,unsigned rx){
    std::ostringstream out;out.imbue(std::locale::classic());
    out<<"{\"schema\":\"camarodiag-flexfuel-vat-physical-read-v1\",\"read_only\":true,"
        "\"parameter_semantics_verified\":false,\"permits_writing\":false,"
        "\"interface\":"<<json::quote(iface)<<",\"tx_can_id\":"<<tx<<",\"rx_can_id\":"<<rx
       <<",\"completed\":"<<(r.completed?"true":"false")<<",\"stop_reason\":"
       <<(r.stop_reason.empty()?"null":json::quote(r.stop_reason))<<",\"before\":";
    identity(out,r.before.first);out<<",\"after\":";identity(out,r.after.first);
    out<<",\"observations\":[";
    for(std::size_t i=0;i<r.observations.size();++i){
        const auto& row=r.observations[i];if(i)out<<',';
        out<<"{\"request_hex\":"<<json::quote(hex(row.request))<<",\"status\":"<<json::quote(row.status)
           <<",\"response_hex\":"<<(row.response.empty()?"null":json::quote(hex(row.response)))
           <<",\"reference_table_evidence\":"<<json::quote(
                row.request==Data{0x22,0x20,0xa3}?"STATIC_12648907_ONE_BYTE":
                row.request==Data{0x22,0x4d,0x04}?"NOT_LISTED_IN_STATIC_12648907_TABLE":"UNKNOWN")
           <<",\"transport_result\":"<<row.transport_result<<'}';
    }
    out<<"],\"memory_transport_available\":"<<(r.memory_transport_available?"true":"false")
       <<",\"memory_observations\":[";
    for(std::size_t i=0;i<r.memory_observations.size();++i){
        const auto& row=r.memory_observations[i];if(i)out<<',';
        out<<"{\"field\":{\"editor_number\":"<<row.field.editor_number
           <<",\"address\":"<<row.field.address<<",\"width\":"<<unsigned(row.field.width)
           <<"},\"status\":"<<json::quote(row.status)<<",\"unsigned_raw\":";
        if(row.status=="POSITIVE")out<<row.unsigned_raw;else out<<"null";
        out<<",\"negative_code\":";
        if(row.negative_code)out<<unsigned(row.negative_code);else out<<"null";
        out<<",\"transport_result\":"<<row.transport_result<<'}';
    }
    out<<"],\"boot_part_transport_available\":"<<(r.boot_part_transport_available?"true":"false");
    const auto boot_row=[&](const std::optional<BootPartObservation>& row){
        if(!row){out<<"null";return;}
        out<<"{\"status\":"<<json::quote(row->status)<<",\"part_number\":";
        if(row->part_number)out<<*row->part_number;else out<<"null";
        out<<",\"negative_code\":";
        if(row->negative_code)out<<unsigned(row->negative_code);else out<<"null";
        out<<",\"transport_result\":"<<row->transport_result<<'}';
    };
    out<<",\"boot_part_before\":";boot_row(r.boot_part_before);
    out<<",\"boot_part_after\":";boot_row(r.boot_part_after);
    out<<",\"boot_part_changed\":"<<(r.boot_part_changed()?"true":"false");
    out<<",\"boot_part_stable\":"<<(r.boot_part_stable()?"true":"false")<<",\"boot_part_matches_reference\":";
    if(r.boot_part_stable())out<<(r.boot_part_before->part_number==reference_boot_part?"true":"false");
    else out<<"null";
    out<<"}\n";return out.str();
}
}
int cli(int argc,char** argv){
    if(argc==3&&std::string_view(argv[2])=="--help"){
        std::cout<<"probe-gmlan-identity --interface IFACE --tx HEX --rx HEX --vin VIN --output NEW.json --confirm-physical-channel [--failure-records | --flexfuel-candidates]\n";
        return 0;
    }
    const char *iface=nullptr,*vin=nullptr,*output=nullptr,*txarg=nullptr,*rxarg=nullptr;
    bool confirmed=false,failure_records=false,flexfuel_candidates=false;
    for(int i=2;i<argc;){
        const std::string_view flag=argv[i++];
        if(flag=="--flexfuel-candidates"){
            if(flexfuel_candidates)return fail("Duplicate FlexFuel candidate option");
            flexfuel_candidates=true;continue;
        }
        if(flag=="--failure-records"){
            if(failure_records)return fail("Duplicate GMLAN failure-record option");
            failure_records=true;continue;
        }
        if(flag=="--confirm-physical-channel"){
            if(confirmed)return fail("Duplicate GMLAN confirmation");
            confirmed=true;continue;
        }
        if(i>=argc)return fail("Missing GMLAN option");
        const char* value=argv[i++];
        if(!*value||std::string_view(value).starts_with("--"))return fail("Invalid GMLAN option");
        const char** slot=nullptr;
        if(flag=="--interface")slot=&iface;
        else if(flag=="--vin")slot=&vin;
        else if(flag=="--output")slot=&output;
        else if(flag=="--tx")slot=&txarg;
        else if(flag=="--rx")slot=&rxarg;
        if(!slot||*slot)return fail("Unknown or duplicate GMLAN option");
        *slot=value;
    }
    unsigned tx=0,rx=0;
    if(!confirmed||!output||!vin||!j1979_can_valid_vin(vin)||!j1979_isotp_valid_interface(iface)||
       !address(txarg,tx)||!address(rxarg,rx)||!j1979_can_physical_pair(tx,rx))
        return fail("Invalid explicit GMLAN physical scope");
    if(flexfuel_candidates&&(failure_records||tx!=0x7e0||rx!=0x7e8))
        return fail("FlexFuel candidate mode requires the selected 7E0/7E8 ECM pair and no other read mode");
    if(flexfuel_candidates&&!j1979::socketcan::matches_configured_bitrate(iface,500000u))
        return fail("FlexFuel candidate mode requires verified configured 500 kbit/s physical CAN");
    if(!isatty(STDIN_FILENO))return fail("interactive local physical operator approval required");
    std::cerr<<"Stationary vehicle, documented GM ECU and selected channel? Type yes: ";
    std::string answer;if(!std::getline(std::cin,answer)||answer!="yes")return fail("Authorization not granted");
    try{
        const int fd=open(output,O_WRONLY|O_CREAT|O_EXCL|O_NOFOLLOW|O_CLOEXEC,0600);
        if(fd<0)return fail("GMLAN output already exists or is not safe");
        auto* file=fdopen(fd,"w");
        if(!file){close(fd);return fail("Cannot open GMLAN evidence stream");}
        const auto close_file=[](std::FILE* f){if(f)std::fclose(f);};
        std::unique_ptr<std::FILE,decltype(close_file)> stream(file,close_file);
        cancelled=0;Signals signals;Link link;
        const bool opened=signals.valid()&&(!flexfuel_candidates||j1979::socketcan::matches_configured_bitrate(iface,500000u))&&
            j1979_isotp_open(&link.value,iface,tx,rx,&cancelled);
        const auto acquire=[&](Bytes q,Data& data){
            std::array<std::uint8_t,4096> response{};
            std::size_t size=response.size();
            int rc=-1;
            if(flexfuel_candidates&&!j1979::socketcan::matches_configured_bitrate(iface,500000u))return rc;
            if(allowed_identity(q))
                rc=j1979_isotp_exchange_gmlan_identity(&link.value,q.data(),q.size(),response.data(),&size,2500);
            else if(failure_records&&allowed_failure_query(q))
                rc=j1979_isotp_exchange_gmlan_failure(&link.value,q.data(),q.size(),response.data(),&size,2500);
            else if(flexfuel_candidates&&(allowed_flexfuel_candidate(q)||allowed_e39_calibration_read(q)||allowed_e39_boot_part_read(q)))
                rc=j1979_isotp_exchange_flexfuel_candidate(&link.value,q.data(),q.size(),response.data(),&size,2500);
            if(!rc)data.assign(response.begin(),response.begin()+static_cast<std::ptrdiff_t>(size));
            return rc;
        };
        const auto current=[&]{return j1979_isotp_current(&link.value)&&
            (!flexfuel_candidates||j1979::socketcan::matches_configured_bitrate(iface,500000u));};
        const auto close_checked=[&](auto& r){
            if(opened&&!j1979_isotp_close_checked(&link.value)){
                r.completed=false;if(r.stop_reason.empty())r.stop_reason="TRANSPORT_CLOSE_ERROR";
            }
        };
        std::string encoded;bool completed=false;
        if(flexfuel_candidates){
            FlexFuelResult r{};r.stop_reason="TRANSPORT_UNAVAILABLE";
            if(opened)r=read_flexfuel_candidates(vin,acquire,current,true,true);
            close_checked(r);encoded=flexfuel_report(r,iface,tx,rx);completed=r.completed;
        }else if(failure_records){
            FailureResult r{};r.stop_reason="TRANSPORT_UNAVAILABLE";
            if(opened)r=read_failure_records(vin,acquire,current);
            close_checked(r);encoded=failure_report(r,vin,iface,tx,rx);completed=r.completed;
        }else{
            Result r{};r.stop_reason="TRANSPORT_UNAVAILABLE";
            if(opened)r=read_stable(vin,acquire,current);
            close_checked(r);encoded=report(r,vin,iface,tx,rx);completed=r.completed;
        }
        if(std::fwrite(encoded.data(),1,encoded.size(),file)!=encoded.size()||
           std::fflush(file)!=0||fsync(fd)!=0)return fail("Cannot persist GMLAN result");
        if(std::fclose(stream.release())!=0)return fail("Cannot close GMLAN result");
        std::cout<<encoded;return completed?0:2;
    }catch(const std::exception& e){return fail(e.what());}
}
}
