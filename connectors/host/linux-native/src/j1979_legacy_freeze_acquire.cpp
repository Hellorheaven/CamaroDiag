#include "j1979_legacy_freeze.hpp"
#include <algorithm>
#include <limits>
namespace cd::legacy {
FreezeResult acquire_freeze(Elm& elm,unsigned source,const FreezePlan& plan,Clock clock,Current current,const std::function<void(const FreezeExchange&)>& sink){
    if(!elm.ready()||!elm.headered()||!plan.valid()||!valid_source(source)||!clock||!current)
        throw std::invalid_argument("Explicit configured legacy freeze scope required");
    const auto started=clock();
    std::uint64_t previous=started;
    std::size_t retained=0;
    const auto elapsed=[&](){
        const auto now=clock();
        if(now<previous||now<started||now-started>3600000)
            throw TransportError("Freeze monotonic clock invalid");
        previous=now;return now-started;
    };
    auto observe=[&](std::string_view command){
        FreezeExchange x{};x.command=command;
        if(!current()){elm.invalidate();x.outcome=FreezeOutcome::cancelled;return x;}
        std::uint64_t begin=0;
        try{
            begin=elapsed();
        }catch(const TransportError&){elm.invalidate();x.outcome=FreezeOutcome::cancelled;return x;}
        if(begin>=plan.budget_ms){x.outcome=FreezeOutcome::budget;return x;}
        // Do not send a request if its maximum response cannot be retained.
        if(freeze_max_raw-retained<32768){x.outcome=FreezeOutcome::cancelled;return x;}
        const auto left=plan.budget_ms-begin;
        const unsigned timeout=static_cast<unsigned>(std::min<std::uint64_t>(left,command=="ATDPN"?2000:4000));
        x.attempted=true;
        try{
            if(command=="ATDPN")x.raw=elm.probe(timeout);
            else x.raw=elm.exchange_freeze(plan,unhex(command),timeout);
            retained+=x.raw.size();
            const auto end=elapsed();
            x.duration_ms=static_cast<unsigned>(std::min<std::uint64_t>(3600000,end-begin));
            if(!current()){
                x.raw.clear();x.outcome=FreezeOutcome::cancelled;
            }else if(end>=plan.budget_ms||end-begin>=timeout)x.outcome=FreezeOutcome::late;
            else x.outcome=FreezeOutcome::received;
        }catch(const LateResponse& late){
            // The serial adapter has already retired the link. Retain the
            // complete transcript, but never treat it as a timely reading.
            try{
                x.duration_ms=static_cast<unsigned>(std::min<std::uint64_t>(3600000,elapsed()-begin));
                if(!current())x.outcome=FreezeOutcome::cancelled;
                else if(late.raw.size()>32768||late.raw.size()>freeze_max_raw-retained)
                    x.outcome=FreezeOutcome::transport;
                else{
                    x.raw=late.raw;retained+=x.raw.size();
                    x.outcome=FreezeOutcome::late;
                }
            }catch(const TransportError&){x.raw.clear();x.outcome=FreezeOutcome::cancelled;}
        }catch(const Cancelled&){
            x.raw.clear();x.outcome=FreezeOutcome::cancelled;
        }catch(const std::exception&){
            x.raw.clear();x.outcome=FreezeOutcome::transport;
        }
        if(x.outcome!=FreezeOutcome::received&&x.outcome!=FreezeOutcome::late){
            try{x.duration_ms=static_cast<unsigned>(std::min<std::uint64_t>(3600000,elapsed()-begin));}
            catch(const TransportError&){x.outcome=FreezeOutcome::cancelled;}
        }
        // A prompt can be timely for Link but late for the enclosing
        // campaign (or the context/clock can change after Link returns).
        // Match Elm::command's failure semantics: do not reuse that session.
        if(x.attempted&&x.outcome!=FreezeOutcome::received)elm.invalidate();
        return x;
    };
    return freeze_recipe(elm.protocol(),source,plan,[&](std::string_view command){
        auto row=observe(command);if(sink)sink(row);return row;
    });
}
}
