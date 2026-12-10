#pragma once
#include <algorithm>
#include <cstdint>
#include <functional>
#include <stdexcept>

namespace cd::j1979 {
// Single monotonic deadline for all support pages and the selected data
// request. The transport callback is untrusted: even a successful return
// cannot extend either the exchange deadline or the full operation budget.
class MonitorDeadline {
    const std::function<bool()>& current_;
    const std::function<std::uint64_t()>& clock_;
    unsigned budget_;
    std::uint64_t start_,previous_,before_{};
    unsigned limit_{};
    bool waiting_{};
    std::uint64_t checked_now(){
        if(!current_())throw std::runtime_error("Physical ECU context revoked");
        const auto now=clock_();
        if(now<previous_||now-start_>=budget_)
            throw std::runtime_error("Physical ECU deadline or monotonic clock regression");
        previous_=now;
        return now;
    }
public:
    MonitorDeadline(const std::function<bool()>& current,
        const std::function<std::uint64_t()>& clock,unsigned budget):
        current_(current),clock_(clock),budget_(budget),start_(clock?clock():0),previous_(start_){
        if(!current_||!clock_||!start_||budget_<100||budget_>30000)
            throw std::invalid_argument("Physical ECU clock and bounded budget required");
    }
    MonitorDeadline(const MonitorDeadline&)=delete;
    MonitorDeadline& operator=(const MonitorDeadline&)=delete;
    unsigned begin(){
        if(waiting_)throw std::logic_error("Overlapping physical ECU exchange");
        before_=checked_now();
        limit_=std::min(2500u,budget_-static_cast<unsigned>(before_-start_));
        waiting_=true;
        return limit_;
    }
    void finish(){
        if(!waiting_)throw std::logic_error("No physical ECU exchange pending");
        const auto after=checked_now();
        waiting_=false;
        if(after-before_>=limit_)
            throw std::runtime_error("Physical ECU exchange deadline exceeded");
    }
    // Decoding and assembling the result are also part of the operation.
    // No additional exchange is permitted by this final check.
    void check_complete(){
        if(waiting_)throw std::logic_error("Physical ECU exchange still pending");
        (void)checked_now();
    }
    std::uint64_t anchor()const noexcept{return start_;}
};
}
