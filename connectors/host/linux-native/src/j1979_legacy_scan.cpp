#include "j1979_legacy_scan.hpp"
#include "j1979_legacy_identity.hpp"
#include "j1979_legacy_info.hpp"
#include "j1979_legacy_shape.hpp"
#include "j1979_policy.h"
#include "j1979_projection.hpp"
#include <algorithm>
#include <map>
#include <sstream>
#include <utility>

namespace cd::legacy {
namespace {
using Validator=std::function<bool(const Data&)>;
constexpr unsigned max_steps=4096;
constexpr std::size_t max_raw=8*1024*1024;
class Campaign {
    using Observe=std::function<ScanExchange(std::string_view)>;
    Observe observe_;
    unsigned budget_;
    unsigned last_{};
    std::size_t raw_size_{};
    Scan result_;
    bool anonymous()const{return result_.source==0;}
    ScanExchange exchange(std::string_view command){
        if(result_.trace.size()>=scan_max_exchanges)throw TransportError("OBSERVATION_LIMIT");
        auto row=observe_(command);
        const auto kind=static_cast<unsigned>(row.outcome);
        if(row.command!=command||kind<1||kind>4||row.started_ms<last_||
            row.ended_ms<row.started_ms||row.ended_ms>3600000||row.raw.size()>32768||
            row.raw.size()>max_raw-raw_size_||
            (row.outcome==ScanOutcome::received&&(!row.attempted||row.ended_ms>=budget_||
             row.ended_ms-row.started_ms>(command=="ATDPN"?2000u:4000u)))||
            (row.outcome==ScanOutcome::transport&&!row.attempted)||
            // Late evidence may be archived but cannot become a positive reply.
            (!row.raw.empty()&&row.outcome!=ScanOutcome::received&&
             !(row.outcome==ScanOutcome::budget&&row.attempted&&
               row.started_ms<budget_&&row.ended_ms>=budget_)))
            throw std::logic_error("Invalid scan transcript");
        last_=row.ended_ms;raw_size_+=row.raw.size();result_.trace.push_back(row);
        switch(row.outcome){
        case ScanOutcome::received:return row;
        case ScanOutcome::cancelled:throw Cancelled();
        case ScanOutcome::budget:result_.budget_expired=true;throw TransportError("BUDGET_EXHAUSTED");
        case ScanOutcome::transport:throw TransportError("TRANSPORT_ERROR");
        }
        throw std::logic_error("Invalid scan outcome");
    }
    std::vector<Data> read(Data request,Validator valid,bool single){
        if(result_.steps.size()>=max_steps)throw TransportError("OBSERVATION_LIMIT");
        ScanStep step{};step.request=std::move(request);
        step.status="NOT_TESTED";
        try{
            const auto row=exchange(hex(step.request));
            step.raw=row.raw;step.duration_ms=row.ended_ms-row.started_ms;
            std::vector<Data> selected;
            if(anonymous()){
                selected=anonymous_records(hex(step.request),step.raw);
            }else{
                step.observations=frames(result_.protocol,hex(step.request),step.raw);
                for(const auto& f:step.observations){
                    if(f.source==result_.source)selected.push_back(f.payload);
                    else result_.other_sources.insert(f.source);
                }
            }
            if(selected.empty())step.detail=anonymous()?"No legacy response":"NO_SELECTED_RESPONSE";
            else if(!anonymous()&&selected.size()==1&&selected[0].size()==3&&selected[0][0]==0x7f&&
                    selected[0][1]==step.request[0]&&selected[0][2]!=0&&selected[0][2]!=0x78){
                step.detail="NRC_"+hex(Bytes(selected[0]).subspan(2));
            }else if((!anonymous()&&single&&selected.size()!=1)||
                    !std::all_of(selected.begin(),selected.end(),valid)){
                if(!anonymous()||std::any_of(selected.begin(),selected.end(),valid))step.status="FAILED";
                step.detail=anonymous()?"MIXED_OR_UNMATCHED_RECORDS":"AMBIGUOUS_OR_INVALID_SELECTED_RESPONSE";
            }else{
                step.selected=std::move(selected);step.status="PASSED";
            }
        }catch(const std::invalid_argument&){
            if(!anonymous())step.status="FAILED";
            step.detail=anonymous()?"Malformed or unavailable legacy response":"MALFORMED_LEGACY_FRAME";
        }catch(const TransportError&){
            const bool late=!result_.trace.empty()&&
                result_.trace.back().command==hex(step.request)&&
                result_.trace.back().outcome==ScanOutcome::budget&&
                !result_.trace.back().raw.empty();
            // Python reported an unverified late response separately from
            // a transport failure. Keep the same distinction and evidence.
            step.status=late?"NOT_TESTED":"FAILED";
            step.detail=late?"LATE_RESPONSE":"TRANSPORT_CANCELLED_OR_LIMIT";
            if(!result_.trace.empty()){
                step.duration_ms=result_.trace.back().ended_ms-result_.trace.back().started_ms;
                if(late)step.raw=result_.trace.back().raw;
            }
            result_.steps.push_back(std::move(step));throw;
        }catch(const Cancelled&){
            step.status="NOT_TESTED";step.detail="CANCELLED";
            if(!result_.trace.empty())step.duration_ms=result_.trace.back().ended_ms-result_.trace.back().started_ms;
            result_.steps.push_back(std::move(step));throw;
        }
        auto selected=step.selected;result_.steps.push_back(std::move(step));
        return selected;
    }
    Data page_request(unsigned mode,unsigned page,unsigned sensor){
        Data q{static_cast<std::uint8_t>(mode),static_cast<std::uint8_t>(page)};
        if(mode==2||mode==5)q.push_back(static_cast<std::uint8_t>(sensor));
        if(mode==8)q.resize(7,0);
        return q;
    }
    std::vector<Data> page(unsigned mode,unsigned base,unsigned sensor){
        return read(page_request(mode,base,sensor),[=](const Data& row){
            const unsigned offset=mode==1?2:3;
            if(row.size()!=offset+4||row[0]!=mode+0x40||row[1]!=base)return false;
            if(mode==2||mode==5||mode==8){if(row[2]!=sensor)return false;}
            if(mode==6&&row[2]!=0xff)return false;
            if(mode==9&&row[2]!=1)return false;
            return base!=224||!(row.back()&1);
        },true);
    }
    Inventory inventory(unsigned mode,unsigned sensor,const std::vector<Data>* first=nullptr){
        Inventory i{};i.mode=mode;i.sensor=sensor;
        for(unsigned base=0;base<=224;base+=32){
            auto rows=base==0&&first?*first:page(mode,base,sensor);
            if(rows.empty())break;
            // Anonymous Mode 08 pages cannot be correlated to an ECU.
            // Retain a first-page union for observation only; never merge
            // multiple unidentified sources into a continuation chain.
            if(mode==8&&anonymous()&&base!=0&&rows.size()!=1){
                mark_last("AMBIGUOUS_ANONYMOUS_CONTROL_CONTINUATION");break;
            }
            ++i.pages;
            const unsigned offset=mode==1?2:3;
            for(const auto& r:rows)
                for(unsigned bit=0;bit<31;++bit)
                    if(r[offset+bit/8]&(0x80u>>(bit%8)))i.advertised.insert(base+bit+1);
            if(std::none_of(rows.begin(),rows.end(),[](const Data& r){return r.back()&1;})){i.complete=true;break;}
            if(mode==8&&anonymous()&&rows.size()!=1)break;
        }
        result_.inventories.push_back(i);return i;
    }
    void mark_last(std::string detail){
        auto& step=result_.steps.back();step.status="FAILED";step.detail=std::move(detail);step.selected.clear();
    }
    std::string read_vin(){
        const auto count=read({9,1},[](const Data& r){return r.size()==3&&r[0]==0x49&&r[1]==1&&r[2]==5;},true);
        if(count.empty())return {};
        const auto rows=read({9,2},[](const Data& r){return r.size()==7&&r[0]==0x49&&r[1]==2&&r[2]>=1&&r[2]<=5;},false);
        const auto vin=normalized_vin(rows);
        if(!vin){mark_last("VIN_SEGMENTS_OR_FORMAT_INVALID");return {};}
        return *vin;
    }
    void read_identification(const Inventory& info){
        std::map<unsigned,unsigned> counts;
        for(auto pid:info.advertised){
            if(!anonymous()&&(pid==1||pid==2))continue;
            if(count_kind(pid)){
                auto rows=read({9,static_cast<std::uint8_t>(pid)},[this,pid](const Data& r){
                    return r.size()==3&&r[0]==0x49&&r[1]==pid&&r[2]>0&&(anonymous()||r[2]<=128);
                },true);
                if(rows.size()==1)counts[pid]=rows[0][2];
            }else{
                auto rows=read({9,static_cast<std::uint8_t>(pid)},[=](const Data& r){
                    return r.size()==7&&r[0]==0x49&&r[1]==pid&&r[2]>0;
                },false);
                if(rows.empty())continue;
                const auto count=counts.find(anonymous()?(pid==11?7:pid-1):matching_count_kind(pid));
                if(anonymous()){
                    const bool ordered=count!=counts.end()&&rows.size()==count->second&&
                        std::all_of(rows.begin(),rows.end(),[&,index=1u](const Data& r) mutable {
                            return r[2]==index++;
                        });
                    auto& step=result_.steps.back();
                    if(!ordered){step.status="NOT_TESTED";step.detail="INCOMPLETE_OR_AMBIGUOUS_SEQUENCE";}
                    else if(pid==2){
                        if(const auto vin=normalized_vin(rows))result_.anonymous_vin_candidate=*vin;
                        else{step.status="FAILED";step.detail="INVALID_VIN_RECORD";}
                    }
                    continue;
                }
                if(count==counts.end()){
                    mark_last("IDENTIFICATION_COUNT_UNVERIFIED");continue;
                }
                const auto decoded=decode_identification(pid,count->second,rows);
                if(!decoded)mark_last("IDENTIFICATION_SEGMENTS_OR_FORMAT_INVALID");
                else if(!decoded->interpreted){
                    result_.steps.back().status="RAW";result_.steps.back().detail="UNINTERPRETED_INFOTYPE";
                }
            }
        }
    }
    std::vector<Data> read_pid(unsigned mode,unsigned pid){
        Data q{static_cast<std::uint8_t>(mode),static_cast<std::uint8_t>(pid)};
        if(mode==2)q.push_back(0);
        auto rows=read(q,[&](const Data& r){
            const auto shape=current_pid_shape(q,r);
            return shape==ApplicationShape::positive||shape==ApplicationShape::raw;
        },true);
        if(!anonymous()&&rows.size()==1&&current_pid_shape(q,rows.front())==ApplicationShape::raw){
            result_.steps.back().status="RAW";result_.steps.back().detail="UNINTERPRETED_PID";
        }
        return rows;
    }
public:
    Campaign(Protocol protocol,unsigned source,std::string_view vin,unsigned budget,Observe observe)
        :observe_(std::move(observe)),budget_(budget){
        result_.protocol=protocol;result_.source=source;result_.expected_vin=vin;result_.budget_ms=budget;
    }
    Scan run(){
        try{
            const auto first=page(1,0,0);
            if(first.empty())throw TransportError(anonymous()?"NO_POSITIVE_PID00":"NO_SELECTED_PID00");
            result_.initial_probe=exchange("ATDPN").raw;
            if(fixed_protocol(result_.initial_probe)!=result_.protocol)throw TransportError("PROTOCOL_MISMATCH");
            if(!anonymous()){
                const auto info=inventory(9,0);
                const bool has_vin=info.advertised.contains(1)&&info.advertised.contains(2);
                if(!has_vin&&!result_.expected_vin.empty())
                    throw TransportError("VIN_NOT_ADVERTISED");
                if(has_vin)result_.initial_vin=read_vin();
                if(!result_.expected_vin.empty()&&result_.initial_vin!=result_.expected_vin)
                    throw TransportError("VIN_UNVERIFIED_OR_MISMATCH");
                read_identification(info);
            }
            const auto mode1=inventory(1,0,&first);
            for(unsigned mode:{3u,7u,10u})
                read({static_cast<std::uint8_t>(mode)},[=](const Data& r){return r.size()==7&&r[0]==mode+0x40;},false);
            std::set<unsigned> sensors;
            for(auto pid:mode1.advertised){
                auto rows=read_pid(1,pid);
                if(pid==0x13||pid==0x1d)
                    for(const auto& r:rows)
                        for(unsigned bit=0;bit<8;++bit)if(r[2]&(1u<<bit))sensors.insert(1u<<bit);
            }
            auto trigger=read({2,2,0},[](const Data& r){return r.size()==5&&r[0]==0x42&&r[1]==2&&r[2]==0;},true);
            if(std::any_of(trigger.begin(),trigger.end(),[](const Data& r){return r[3]||r[4];})){
                const auto freeze=inventory(2,0);
                for(auto pid:freeze.advertised)if(pid!=2)read_pid(2,pid);
            }
            for(auto sensor:sensors){
                const auto monitor=inventory(5,sensor);
                for(auto tid:monitor.advertised)
                    read({5,static_cast<std::uint8_t>(tid),static_cast<std::uint8_t>(sensor)},[=](const Data& r){
                        return r.size()==(tid>=1&&tid<=4?4u:6u)&&r[0]==0x45&&r[1]==tid&&r[2]==sensor;
                    },false);
            }
            const auto monitor=inventory(6,0);
            for(auto tid:monitor.advertised)
                read({6,static_cast<std::uint8_t>(tid)},[=](const Data& r){return r.size()==7&&r[0]==0x46&&r[1]==tid;},false);
            // Mode 08 availability only, never send a control request.
            (void)inventory(8,0);
            if(anonymous()){
                read_identification(inventory(9,0));
                result_.completed=true;
                return std::move(result_);
            }
            result_.final_probe=exchange("ATDPN").raw;
            if(fixed_protocol(result_.final_probe)!=result_.protocol)throw TransportError("FINAL_PROTOCOL_MISMATCH");
            // Historical selected-source Python supported no declared VIN:
            // keep source-scoped read-only observation available while never
            // inventing an ECU identity or an LSR/1 VIN-bound capture.
            if(!result_.initial_vin.empty()||!result_.expected_vin.empty()){
                result_.final_vin=read_vin();
                if(result_.final_vin!=result_.initial_vin||
                   (!result_.expected_vin.empty()&&result_.final_vin!=result_.expected_vin))
                    throw TransportError("FINAL_VIN_UNVERIFIED_OR_CHANGED");
                result_.identity_rechecked=true;
            }
            result_.completed=mode1.complete&&std::none_of(result_.steps.begin(),result_.steps.end(),[](const ScanStep& step){return step.status=="FAILED";});
            if(!result_.completed)result_.error=mode1.complete?"OBSERVATION_FAILED":"MODE01_INVENTORY_PARTIAL";
        }catch(const Cancelled&){result_.error="CANCELLED";}
        catch(const TransportError& e){result_.error=e.what();}
        return std::move(result_);
    }
};
}
static Scan scan_live(Elm& elm,unsigned source,std::string_view vin,unsigned budget,Clock clock,Current current,
    const std::function<void(const ScanExchange&)>& sink){
    if(!elm.ready()||!clock||!current||!budget||budget>600000)
        throw std::invalid_argument("Bounded configured legacy session required");
    const auto start=clock();std::uint64_t previous=start;std::size_t retained=0;
    auto elapsed=[&](){
        const auto now=clock();
        if(now<previous||now-start>3600000)throw std::logic_error("Invalid monotonic clock");
        previous=now;return static_cast<unsigned>(now-start);
    };
    auto observe=[&](std::string_view command){
        ScanExchange row{};row.command=command;
        try{row.started_ms=row.ended_ms=elapsed();}
        catch(const std::logic_error&){
            row.started_ms=row.ended_ms=static_cast<unsigned>(previous-start);
            elm.invalidate();row.outcome=ScanOutcome::cancelled;return row;
        }
        if(!current()){elm.invalidate();row.outcome=ScanOutcome::cancelled;return row;}
        if(max_raw-retained<32768){row.outcome=ScanOutcome::cancelled;return row;}
        if(row.started_ms>=budget){row.outcome=ScanOutcome::budget;return row;}
        const auto timeout=std::min(budget-row.started_ms,command=="ATDPN"?2000u:4000u);
        row.attempted=true;
        try{
            row.raw=command=="ATDPN"?elm.probe(timeout):elm.exchange(unhex(command),timeout);
        }catch(const Cancelled&){row.outcome=ScanOutcome::cancelled;}
        catch(const LateResponse& late){
            row.outcome=ScanOutcome::transport;
            if(late.raw.size()<=32768&&late.raw.size()<=max_raw-retained)row.raw=late.raw;
        }catch(const TransportError&){row.outcome=ScanOutcome::transport;}
        try{
            row.ended_ms=elapsed();
            if(!current())row.outcome=ScanOutcome::cancelled;
            else if(row.ended_ms>=budget&&(row.outcome==ScanOutcome::received||
                (row.outcome==ScanOutcome::transport&&!row.raw.empty())))
                row.outcome=ScanOutcome::budget;
            else if(row.outcome==ScanOutcome::received&&row.ended_ms-row.started_ms>=timeout)
                row.outcome=ScanOutcome::transport;
        }catch(const std::logic_error&){
            row.ended_ms=static_cast<unsigned>(previous-start);
            row.outcome=ScanOutcome::cancelled;
        }
        if(row.outcome!=ScanOutcome::received)elm.invalidate();
        // Keep bytes that actually arrived after the campaign deadline in
        // the immutable trace. They are never decoded as observations.
        if(row.outcome!=ScanOutcome::received&&
           !(row.outcome==ScanOutcome::budget&&row.attempted&&
             row.started_ms<budget&&row.ended_ms>=budget))row.raw.clear();
        retained+=row.raw.size();return row;
    };
    return Campaign(elm.protocol(),source,vin,budget,[&](std::string_view command){
        auto row=observe(command);if(sink)sink(row);return row;
    }).run();
}
Scan scan_selected(Elm& elm,unsigned source,std::string_view vin,unsigned budget,Clock clock,Current current,const std::function<void(const ScanExchange&)>& sink){
    if(!elm.headered()||!valid_source(source)||(!vin.empty()&&!valid_vin(vin)))
        throw std::invalid_argument("Explicit selected source, optional valid VIN and headered legacy session required");
    return scan_live(elm,source,vin,budget,std::move(clock),std::move(current),sink);
}
Scan scan_anonymous(Elm& elm,unsigned budget,Clock clock,Current current){
    if(elm.headered())throw std::invalid_argument("Anonymous scan requires headerless legacy session");
    return scan_live(elm,0,{},budget,std::move(clock),std::move(current),{});
}
PrefixProgress replay_scan_prefix(Protocol protocol,unsigned source,std::string_view vin,unsigned budget,std::span<const ScanExchange> trace){
    if(!valid_protocol(protocol)||!valid_source(source)||!valid_vin(vin)||!budget||budget>600000||
       trace.size()>scan_max_exchanges)throw std::invalid_argument("Invalid independent scan prefix scope");
    struct EndOfEvidence {};
    PrefixProgress progress{};
    try{
        (void)Campaign(protocol,source,vin,budget,[&](std::string_view command){
            if(progress.consumed==trace.size()){
                progress.next_command=std::string(command);throw EndOfEvidence{};
            }
            if(trace[progress.consumed].command!=command)throw std::logic_error("Reordered scan prefix exchange");
            return trace[progress.consumed++];
        }).run();
        progress.recipe_ended=true;
    }catch(const EndOfEvidence&){}
    if(progress.consumed!=trace.size())throw std::invalid_argument("Extra scan prefix after recipe end");
    return progress;
}
Scan replay_scan(Protocol protocol,unsigned source,std::string_view vin,unsigned budget,std::span<const ScanExchange> trace){
    if(!valid_protocol(protocol)||!valid_source(source)||!valid_vin(vin)||!budget||budget>600000||
       trace.empty()||trace.size()>scan_max_exchanges)throw std::invalid_argument("Invalid independent scan scope");
    std::size_t offset=0;
    auto result=Campaign(protocol,source,vin,budget,[&](std::string_view command){
        if(offset>=trace.size()||trace[offset].command!=command)throw std::logic_error("Missing or reordered scan exchange");
        return trace[offset++];
    }).run();
    if(offset!=trace.size())throw std::invalid_argument("Extra scan exchanges");
    return result;
}
}
