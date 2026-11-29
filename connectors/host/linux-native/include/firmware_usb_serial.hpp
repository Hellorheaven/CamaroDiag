#pragma once
#include "esp32s3_rom_probe.hpp"
#include <cerrno>
#include <fcntl.h>
#include <filesystem>
#include <fstream>
#include <functional>
#include <poll.h>
#include <sys/ioctl.h>
#include <sys/stat.h>
#include <termios.h>
#include <unistd.h>
#include <utility>

namespace cd::firmware_usb {
// Only the native Espressif USB serial/JTAG profile is recognized here.
// USB descriptors are routing evidence, not authenticated board identity.
inline bool native_esp_usb(const std::filesystem::path& tty){
    const auto name=tty.filename().string();
    if(tty.parent_path()!="/dev"||!name.starts_with("ttyACM")||name.size()<7||name.size()>10||
        !std::all_of(name.begin()+6,name.end(),[](char c){return c>='0'&&c<='9';}))return false;
    std::error_code ec;
    auto p=std::filesystem::canonical(std::filesystem::path("/sys/class/tty")/name/"device",ec);
    if(ec)return false;
    for(unsigned depth=0;depth<8&&p!=p.root_path();++depth,p=p.parent_path()){
        std::ifstream vid(p/"idVendor"),pid(p/"idProduct");
        std::string v,d;
        if(vid>>v&&pid>>d)return v=="303a"&&d=="1001";
    }
    return false;
}
class Serial final:public esp32_rom_probe::UsbRomLink {
    using Clock=std::chrono::steady_clock;
    std::string path_;
    std::function<bool()> retained_;
    int fd_{-1};
    struct stat identity_{};
    termios original_{};
    bool configured_{};
    std::array<std::uint8_t,2048> buffer_{};
    std::size_t cursor_{},limit_{};
    static void require(bool b,const char* why){if(!b)throw std::runtime_error(why);}
    void check(){
        struct stat live{};
        require(fd_>=0&&retained_&&retained_()&&lstat(path_.c_str(),&live)==0&&S_ISCHR(live.st_mode)&&
            live.st_dev==identity_.st_dev&&live.st_ino==identity_.st_ino&&live.st_rdev==identity_.st_rdev,
            "ESP32 USB selection lost");
    }
    void ready(short events,Clock::time_point deadline){
        for(;;){
            check();
            auto left=std::chrono::duration_cast<std::chrono::milliseconds>(deadline-Clock::now()).count();
            require(left>0,"ESP32 USB deadline");
            pollfd p{fd_,events,0};
            const int n=poll(&p,1,static_cast<int>(std::min<std::int64_t>(left,100)));
            if(n<0&&errno==EINTR)continue;
            require(n>=0&&!(p.revents&(POLLERR|POLLHUP|POLLNVAL)),"ESP32 USB disconnected");
            if(n>0&&(p.revents&events))return;
        }
    }
public:
    Serial(std::string path,std::function<bool()> retained):path_(std::move(path)),retained_(std::move(retained)){
        require(retained_&&retained_()&&native_esp_usb(path_),"Explicit native Espressif USB required");
        fd_=open(path_.c_str(),O_RDWR|O_NOCTTY|O_NONBLOCK|O_NOFOLLOW|O_CLOEXEC);
        require(fd_>=0,"ESP32 USB open failed");
        try{
            require(fstat(fd_,&identity_)==0&&S_ISCHR(identity_.st_mode)&&isatty(fd_)&&
                ioctl(fd_,TIOCEXCL)==0&&tcgetattr(fd_,&original_)==0,"ESP32 USB exclusive claim failed");
            check();
            auto t=original_;
            cfmakeraw(&t);t.c_cflag|=CLOCAL|CREAD;t.c_cflag&=~HUPCL;
#ifdef CRTSCTS
            t.c_cflag&=~CRTSCTS;
#endif
            t.c_cc[VMIN]=0;t.c_cc[VTIME]=0;
            require(cfsetispeed(&t,B115200)==0&&cfsetospeed(&t,B115200)==0&&
                tcsetattr(fd_,TCSANOW,&t)==0,"ESP32 USB configuration failed");
            configured_=true;
            check();
        }catch(...){close();throw;}
    }
    Serial(const Serial&)=delete;Serial& operator=(const Serial&)=delete;
    ~Serial()override{close();}
    void write(std::span<const std::uint8_t> b,unsigned timeout_ms)override{
        require(!b.empty()&&b.size()<=4096&&timeout_ms>0&&timeout_ms<=120000,"ESP32 USB request bounds");
        const auto deadline=Clock::now()+std::chrono::milliseconds(timeout_ms);
        while(!b.empty()){
            ready(POLLOUT,deadline);const auto n=::write(fd_,b.data(),b.size());
            if(n<0&&(errno==EINTR||errno==EAGAIN))continue;
            require(n>0,"ESP32 USB uncertain write");b=b.subspan(static_cast<std::size_t>(n));
        }
        check();
    }
    int read_byte(unsigned timeout_ms)override{
        require(timeout_ms>0&&timeout_ms<=120000,"ESP32 USB read bounds");
        check();
        const auto deadline=Clock::now()+std::chrono::milliseconds(timeout_ms);
        while(cursor_==limit_){
            ready(POLLIN,deadline);const auto n=::read(fd_,buffer_.data(),buffer_.size());
            if(n<0&&(errno==EINTR||errno==EAGAIN))continue;
            require(n>0,"ESP32 USB disconnected");cursor_=0;limit_=static_cast<std::size_t>(n);
        }
        return buffer_[cursor_++];
    }
    std::vector<std::uint8_t> exchange(std::span<const std::uint8_t> b,unsigned timeout_ms){
        const auto end=Clock::now()+std::chrono::milliseconds(timeout_ms);write(b,timeout_ms);
        std::vector<std::uint8_t> response(28);
        for(auto& byte:response){
            const auto left=std::chrono::duration_cast<std::chrono::milliseconds>(end-Clock::now()).count();
            require(left>0,"CDU ACK deadline");byte=static_cast<std::uint8_t>(read_byte(static_cast<unsigned>(left)));
        }
        return response;
    }
    void close()noexcept override{
        if(fd_<0)return;
        if(configured_)(void)tcsetattr(fd_,TCSANOW,&original_);
        (void)::close(fd_);fd_=-1;buffer_.fill(0);cursor_=limit_=0;
    }
};
inline esp32_rom_probe::SecurityInfo probe(const std::string& path,const std::function<bool()>& owner){
    Serial serial(path,owner);return esp32_rom_probe::probe(serial);
}
}
