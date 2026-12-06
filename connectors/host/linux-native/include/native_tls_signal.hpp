#pragma once
#include <cerrno>
#include <pthread.h>
#include <signal.h>
#include <stdexcept>
namespace cd::tls_io {
// SSL's socket BIO can produce SIGPIPE on a peer disconnect. Contain that
// signal to the calling thread during native TLS I/O without changing the
// process-wide signal disposition or consuming an already pending signal.
class PipeGuard{
    sigset_t set_{},old_{};
    bool was_pending_{};
public:
    PipeGuard(){
        sigemptyset(&set_);sigaddset(&set_,SIGPIPE);
        if(pthread_sigmask(SIG_BLOCK,&set_,&old_)!=0)throw std::runtime_error("Cannot bound TLS socket signals");
        sigset_t pending{};
        if(sigpending(&pending)!=0){(void)pthread_sigmask(SIG_SETMASK,&old_,nullptr);throw std::runtime_error("Cannot inspect TLS socket signals");}
        was_pending_=sigismember(&pending,SIGPIPE)==1;
    }
    ~PipeGuard(){
        if(!was_pending_){
            timespec zero{};
            while(sigtimedwait(&set_,nullptr,&zero)<0&&errno==EINTR){}
        }
        (void)pthread_sigmask(SIG_SETMASK,&old_,nullptr);
    }
    PipeGuard(const PipeGuard&)=delete;
    PipeGuard& operator=(const PipeGuard&)=delete;
};
}
