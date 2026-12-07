#include "j1979_can_network.hpp"
#include "j1979_can.h"
#include "j1979_isotp.h"
#include <algorithm>
#include <cstdio>
#include <cstdlib>
#include <memory>
#include <set>
#include <stdexcept>
namespace cd::network {
Scan scan_selected(const Discovery& discovery,std::span<const std::uint32_t> ids,std::string_view vin,
                   unsigned budget,std::function<std::uint64_t()> clock,std::function<bool()> current,
                   PhysicalScan physical,std::optional<std::uint64_t> campaign_start){
    const std::string expected(vin);
    if((!expected.empty()&&(expected.size()!=17||!j1979_can_valid_vin(expected.c_str())))||
        budget<1||budget>600000||
        !clock||!current||!physical||ids.empty()||ids.size()>max_targets)
        throw std::invalid_argument("Valid declared VIN or raw discovery, selected CAN responders and bounded budget required");
    Scan result{};result.discovery=checked_discovery(discovery);result.vin=expected;result.selected.assign(ids.begin(),ids.end());
    result.budget_ms=budget;result.budget_includes_discovery=campaign_start.has_value();
    std::set<std::uint32_t> unique;
    for(auto id:ids){
        if(!unique.insert(id).second)throw std::invalid_argument("Duplicate selected responder");
        const auto pair=response_pair(id,discovery.extended);
        if(!pair)throw std::invalid_argument("Selected responder outside classic CAN family");
        EcuReport row{};row.pair=*pair;result.ecus.push_back(std::move(row));
    }
    // The final valid clock reading belongs to the report. An unavailable
    // or regressing clock stops the campaign without losing completed ECU
    // observations or claiming that a time budget was actually verified.
    std::uint64_t start=campaign_start.value_or(0),previous=start;
    bool clock_started=campaign_start.has_value();
    const auto sample_time=[&]() noexcept {
        try{
            const auto n=clock();
            if(!clock_started){start=previous=n;clock_started=true;return true;}
            if(n<previous||n-start>3600000||
                (campaign_start&&n-start<result.discovery.duration_ms))return false;
            previous=n;result.duration_ms=static_cast<unsigned>(n-start);
            return true;
        }catch(...){return false;}
    };
    // An unavailable context is not admission. Handle exceptions separately
    // from a physical callback failure: an already returned, validated
    // ECU report remains evidence even when the final context check fails.
    const auto sample_context=[&]() noexcept {
        try{return current();}catch(...){return false;}
    };
    if(!valid_targets(result.discovery,ids)){
        result.stop="SELECTED_RESPONDER_UNVERIFIED";
        if(campaign_start)(void)sample_time();
    }else if(!sample_time())result.stop="CLOCK_INVALID";
    for(auto& row:result.ecus){
        if(!result.stop.empty()){row.error=result.stop;continue;}
        if(!sample_time()){result.stop=row.error="CLOCK_INVALID";continue;}
        try{
            const bool admitted=sample_context();
            // The context callback may itself take time. Charge that
            // latency to the selected network budget before opening an ECU.
            if(!sample_time()){result.stop=row.error="CLOCK_INVALID";continue;}
            if(!admitted){result.stop=row.error="CANCELLED";continue;}
            if(result.duration_ms>=budget){result.stop=row.error="BUDGET_EXHAUSTED";continue;}
            const auto pair=row.pair;
            auto scanned=physical(pair,budget-result.duration_ms);
            if(scanned.pair!=pair ||
                (scanned.status!="PASSED"&&scanned.status!="NOT_TESTED"&&scanned.status!="FAILED") ||
                (scanned.status=="PASSED"&&(!scanned.error.empty()||scanned.json.empty())) ||
                (scanned.status!="PASSED"&&scanned.error.empty()))
                throw std::runtime_error("INVALID_PHYSICAL_OUTCOME");
            row=std::move(scanned);
            const bool still_admitted=sample_context();
            if(!sample_time()){row.status="NOT_TESTED";result.stop=row.error="CLOCK_INVALID";}
            else if(!still_admitted){row.status="NOT_TESTED";result.stop=row.error="CANCELLED";}
            else if(result.duration_ms>=budget){row.status="NOT_TESTED";result.stop=row.error="BUDGET_EXHAUSTED";}
            else if(row.status!="PASSED")result.stop=row.error;
        }catch(...){
            // Do not publish a malformed or foreign callback result.
            row.status="FAILED";row.json.clear();result.stop=row.error="PHYSICAL_SCAN_FAILED";
            (void)sample_time();
        }
    }
    result.completed=result.stop.empty()&&std::all_of(result.ecus.begin(),result.ecus.end(),[](const auto& r){return r.status=="PASSED";});
    return result;
}
EcuReport scan_socket(Pair pair,unsigned budget,const char* interface,const char* vin,const volatile sig_atomic_t* cancel){
    EcuReport row{};row.pair=pair;
    if(!j1979_can_physical_pair(pair.tx,pair.rx)||(vin&&!j1979_can_valid_vin(vin))||!budget||budget>600000)
        throw std::invalid_argument("Invalid physical scan scope");
    struct Link{
        j1979_isotp_link value{};
        Link(){value.socket_fd=-1;}
        ~Link(){j1979_isotp_close(&value);}
    } link;
    if(!j1979_isotp_open(&link.value,interface,pair.tx,pair.rx,cancel)){
        row.error="TRANSPORT_UNAVAILABLE";return row;
    }
    j1979_can_plan plan{j1979_isotp_exchange,nullptr,j1979_isotp_current,&link.value,pair.tx,pair.rx,budget,vin};
    struct Result{
        j1979_can_result value{};
        ~Result(){j1979_can_result_free(&value);}
    } result;
    const auto status=j1979_can_scan(&plan,&result.value);
    // Match standalone native scans: close before export, retain all
    // acquired observations, and never promote a failed close to success.
    const bool closed_link=j1979_isotp_close_checked(&link.value);
    auto& r=result.value;
    if(status!=0||!r.steps){row.error="CAMPAIGN_FAILED";return row;}
    if(!closed_link)j1979_can_note_transport_close_failure(&r);
    char* buffer=nullptr;std::size_t size=0;
    FILE* stream=open_memstream(&buffer,&size);
    if(!stream)throw std::runtime_error("REPORT_ALLOCATION_FAILED");
    const bool serialized=j1979_can_write_json(stream,&plan,&r,interface);
    const bool closed=fclose(stream)==0;
    std::unique_ptr<char,decltype(&std::free)> owned(buffer,&std::free);
    if(!serialized||!closed||!buffer||!size||size>32*1024*1024)throw std::runtime_error("REPORT_SERIALIZATION_FAILED");
    row.json.assign(buffer,size);
    // Completion without a declared VIN is only a raw scan result.
    // The scanner still requires a valid initial identity and stable
    // final identity for the same selected physical channel.
    if(r.completed&&r.vin_valid&&r.final_vin_valid&&
        std::string_view(r.observed_vin)==std::string_view(r.final_vin)&&
        (!vin||std::string_view(r.observed_vin)==vin))
        row.status="PASSED";
    else row.error=r.stop_reason[0]?r.stop_reason:"IDENTITY_OR_SCAN_UNVERIFIED";
    return row;
}
}
