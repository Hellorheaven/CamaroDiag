#pragma once
#include <csignal>
#include <stdexcept>

// One command at a time: process-local cooperative cancellation. The signal
// handler sets only a sig_atomic_t; the owning operation retires resources.
namespace cd::interrupts {
inline volatile std::sig_atomic_t interrupted=0;
inline void interrupt(int){interrupted=1;}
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
        if(!int_set_)throw std::runtime_error("Cannot install interrupt handler");
        term_set_=sigaction(SIGTERM,&action,&old_term_)==0;
        if(!term_set_){
            (void)sigaction(SIGINT,&old_int_,nullptr);int_set_=false;
            throw std::runtime_error("Cannot install termination handler");
        }
    }
    InterruptGuard(const InterruptGuard&)=delete;
    InterruptGuard& operator=(const InterruptGuard&)=delete;
    ~InterruptGuard(){
        if(term_set_)(void)sigaction(SIGTERM,&old_term_,nullptr);
        if(int_set_)(void)sigaction(SIGINT,&old_int_,nullptr);
    }
};

inline bool current()noexcept{return interrupted==0;}
}
