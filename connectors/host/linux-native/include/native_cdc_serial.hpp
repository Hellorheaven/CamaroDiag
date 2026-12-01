#pragma once
#include <algorithm>
#include <cerrno>
#include <cstdint>
#include <fcntl.h>
#include <functional>
#include <poll.h>
#include <span>
#include <string_view>
#include <sys/ioctl.h>
#include <termios.h>
#include <time.h>
#include <unistd.h>
#include <utility>

// Shared bounded local CDC byte transport. Protocol admission belongs to
// each caller; this class does not authenticate, flash or issue ECU commands.
namespace cd::cdc {
template<class Error> inline std::uint64_t now(){
    timespec t{};
    if(clock_gettime(CLOCK_MONOTONIC,&t)!=0)throw Error("MONOTONIC_CLOCK_UNAVAILABLE");
    return std::uint64_t(t.tv_sec)*1000+std::uint64_t(t.tv_nsec)/1000000;
}
inline bool tty_name(std::string_view path){
    for(const auto prefix:{std::string_view("/dev/ttyACM"),std::string_view("/dev/ttyUSB")}){
        if(!path.starts_with(prefix))continue;
        path.remove_prefix(prefix.size());
        return !path.empty()&&path.size()<=3&&std::all_of(path.begin(),path.end(),[](char c){return c>='0'&&c<='9';});
    }
    return false;
}
template<class Error> class Serial final{
    int fd_{-1};
    termios original_{};
    bool configured_{};
    std::function<bool()> current_;
    void check(std::uint64_t end){
        if(fd_<0)throw Error("CDC_SESSION_RETIRED");
        if(!current_())throw Error("CONTEXT_REVOKED");
        if(now<Error>()>=end)throw Error("SERIAL_DEADLINE");
    }
    void ready(short events,std::uint64_t end){
        while(true){
            check(end);
            const auto time=now<Error>();
            if(time>=end)throw Error("SERIAL_DEADLINE");
            pollfd p{fd_,events,0};
            const auto n=poll(&p,1,static_cast<int>(std::min<std::uint64_t>(end-time,100)));
            if(n<0&&errno==EINTR)continue;
            if(n<0||(n>0&&(p.revents&(POLLERR|POLLHUP|POLLNVAL))))throw Error("SERIAL_DISCONNECTED");
            if(n>0&&(p.revents&events)){check(end);return;}
        }
    }
    bool close_port()noexcept{
        if(fd_<0)return true;
        bool ok=!configured_||tcsetattr(fd_,TCSANOW,&original_)==0;
        if(close(fd_)!=0)ok=false;
        fd_=-1;return ok;
    }
public:
    Serial(const char* port,std::function<bool()> current):current_(std::move(current)){
        if(!port||!tty_name(port)||!current_||!current_())throw Error("EXPLICIT_CDC_PORT_REQUIRED");
        fd_=open(port,O_RDWR|O_NOCTTY|O_NONBLOCK|O_NOFOLLOW|O_CLOEXEC);
        if(fd_<0)throw Error("CDC_OPEN_FAILED");
        try{
            if(!isatty(fd_)||ioctl(fd_,TIOCEXCL)<0||tcgetattr(fd_,&original_)!=0)
                throw Error("CDC_EXCLUSIVE_CLAIM_FAILED");
            auto t=original_;
            t.c_iflag=IGNPAR;t.c_oflag=0;t.c_lflag=0;
            tcflag_t mask=CSIZE|PARENB|CSTOPB;
#ifdef CRTSCTS
            mask|=CRTSCTS;
#endif
            t.c_cflag=(t.c_cflag&~mask)|CS8|CREAD|CLOCAL;
            t.c_cc[VMIN]=0;t.c_cc[VTIME]=0;
            if(cfsetispeed(&t,B115200)||cfsetospeed(&t,B115200)||tcsetattr(fd_,TCSANOW,&t))
                throw Error("CDC_CONFIGURATION_FAILED");
            configured_=true;
            if(tcflush(fd_,TCIOFLUSH))throw Error("CDC_SYNCHRONIZATION_FAILED");
        }catch(...){close_port();throw;}
    }
    Serial(const Serial&)=delete;
    Serial& operator=(const Serial&)=delete;
    ~Serial(){close_port();}
    void write(std::span<const std::uint8_t> bytes,std::uint64_t end){
        while(!bytes.empty()){
            ready(POLLOUT,end);
            const auto n=::write(fd_,bytes.data(),bytes.size());
            if(n<0&&(errno==EINTR||errno==EAGAIN))continue;
            if(n<=0)throw Error("SERIAL_WRITE_UNCERTAIN");
            bytes=bytes.subspan(static_cast<std::size_t>(n));
        }
        check(end);
    }
    std::size_t read(std::span<std::uint8_t> bytes,std::uint64_t end){
        if(bytes.empty())throw Error("EMPTY_CDC_READ");
        for(;;){
            ready(POLLIN,end);
            const auto n=::read(fd_,bytes.data(),bytes.size());
            if(n<0&&(errno==EINTR||errno==EAGAIN))continue;
            if(n<0)throw Error("SERIAL_READ_FAILED");
            if(n>0)return static_cast<std::size_t>(n);
        }
    }
    void quiet(std::uint64_t end){
        check(end);
        const auto begin=now<Error>();
        if(begin>=end||end-begin<=50)throw Error("NO_TRAILING_CHECK_BUDGET");
        while(now<Error>()-begin<50){
            check(end);
            const auto elapsed=now<Error>()-begin;
            if(elapsed>=50)break;
            pollfd p{fd_,POLLIN,0};
            const int n=poll(&p,1,static_cast<int>(50-elapsed));
            if(n<0&&errno==EINTR)continue;
            if(n!=0)throw Error("UNEXPECTED_CDC_DATA_OR_DISCONNECT");
        }
        check(end);
    }
    void finish(){if(!close_port())throw Error("CDC_RESTORE_OR_CLOSE_FAILED");}
};
}
