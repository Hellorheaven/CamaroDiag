#pragma once
#include "../../../firmware/esp32s3/src/firmware_update_session.h"
#include <cerrno>
#include <fcntl.h>
#include <string>
#include <utility>
#include <sys/stat.h>
#include <unistd.h>

namespace cd::esp32_first_install {
class NonceLedger {
    std::string directory_;
    struct Fd{
        int fd{-1};
        explicit Fd(int f):fd(f){}
        ~Fd(){if(fd>=0)(void)::close(fd);}
        Fd(const Fd&)=delete;
    };
public:
    explicit NonceLedger(std::string directory):directory_(std::move(directory)){}
    // Requires a private, pre-existing directory owned by the running user.
    // Exclusive create is atomic across cooperating processes. No erase,
    // truncate, expiry sweep, or implicit retry of a failed reservation.
    bool consume(const firmware_update::Nonce& nonce)const{
        if(!firmware_update::nonzero(nonce))return false;
        const auto snapshot=nonce;
        Fd dir(::open(directory_.c_str(),O_RDONLY|O_DIRECTORY|O_NOFOLLOW|O_CLOEXEC));
        struct stat info{};
        if(dir.fd<0||fstat(dir.fd,&info)!=0||!S_ISDIR(info.st_mode)||
           info.st_uid!=geteuid()||(info.st_mode&0077)!=0)return false;
        constexpr char hex[]="0123456789abcdef";
        std::string name;name.reserve(69);
        for(auto b:snapshot){name.push_back(hex[b>>4]);name.push_back(hex[b&15]);}
        name+=".used";
        Fd file(openat(dir.fd,name.c_str(),O_RDWR|O_CREAT|O_EXCL|O_NOFOLLOW|O_CLOEXEC,0600));
        if(file.fd<0)return false;
        std::size_t offset=0;
        while(offset<snapshot.size()){
            auto n=::write(file.fd,snapshot.data()+offset,snapshot.size()-offset);
            if(n<0&&errno==EINTR)continue;
            if(n<=0)return false;
            offset+=static_cast<std::size_t>(n);
        }
        if(fsync(file.fd)!=0||fstat(file.fd,&info)!=0||!S_ISREG(info.st_mode)||
           info.st_nlink!=1||info.st_size!=static_cast<off_t>(snapshot.size()))return false;
        firmware_update::Nonce readback{};offset=0;
        while(offset<readback.size()){
            auto n=pread(file.fd,readback.data()+offset,readback.size()-offset,static_cast<off_t>(offset));
            if(n<0&&errno==EINTR)continue;
            if(n<=0)return false;
            offset+=static_cast<std::size_t>(n);
        }
        if(!firmware_update::equal(snapshot,readback)||fsync(dir.fd)!=0)return false;
        struct stat entry{};
        if(fstatat(dir.fd,name.c_str(),&entry,AT_SYMLINK_NOFOLLOW)!=0||
           entry.st_dev!=info.st_dev||entry.st_ino!=info.st_ino||entry.st_nlink!=1)return false;
        const int fd=file.fd;file.fd=-1;
        return ::close(fd)==0;
    }
};
}
