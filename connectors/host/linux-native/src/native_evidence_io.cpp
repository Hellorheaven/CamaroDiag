#include "native_evidence_io.hpp"
#include <algorithm>
#include <array>
#include <cerrno>
#include <cstring>
#include <filesystem>
#include <fcntl.h>
#include <limits>
#include <openssl/evp.h>
#include <sys/stat.h>
#include <unistd.h>
#include <utility>

namespace cd::evidenceio {
namespace {
class Descriptor {
    int fd_{-1};
public:
    explicit Descriptor(int fd) noexcept:fd_(fd){}
    ~Descriptor(){if(fd_>=0)(void)close(fd_);}
    Descriptor(const Descriptor&)=delete;
    Descriptor& operator=(const Descriptor&)=delete;
    int get()const noexcept{return fd_;}
    bool valid()const noexcept{return fd_>=0;}
    bool finish()noexcept{
        if(fd_<0)return false;
        const int fd=fd_;fd_=-1;return close(fd)==0;
    }
};
bool time_equal(const timespec& a,const timespec& b)noexcept{
    return a.tv_sec==b.tv_sec&&a.tv_nsec==b.tv_nsec;
}
bool identity(const struct stat& a,const struct stat& b)noexcept{
    return a.st_dev==b.st_dev&&a.st_ino==b.st_ino&&S_ISREG(a.st_mode)&&S_ISREG(b.st_mode);
}
bool unchanged(const struct stat& a,const struct stat& b)noexcept{
    return identity(a,b)&&a.st_size==b.st_size&&a.st_mode==b.st_mode&&
        a.st_uid==b.st_uid&&a.st_gid==b.st_gid&&a.st_nlink==b.st_nlink&&
        time_equal(a.st_mtim,b.st_mtim)&&time_equal(a.st_ctim,b.st_ctim);
}
bool read_exact(int fd,std::span<unsigned char> bytes)noexcept{
    while(!bytes.empty()){
        const auto n=read(fd,bytes.data(),std::min(bytes.size(),std::size_t(1u<<20)));
        if(n<0&&errno==EINTR)continue;
        if(n<=0)return false;
        bytes=bytes.subspan(static_cast<std::size_t>(n));
    }
    unsigned char extra{};
    ssize_t n;
    do{n=read(fd,&extra,1);}while(n<0&&errno==EINTR);
    return n==0;
}
bool write_exact(int fd,std::span<const unsigned char> bytes)noexcept{
    while(!bytes.empty()){
        const auto n=write(fd,bytes.data(),std::min(bytes.size(),std::size_t(1u<<20)));
        if(n<0&&errno==EINTR)continue;
        if(n<=0)return false;
        bytes=bytes.subspan(static_cast<std::size_t>(n));
    }
    return true;
}
bool private_destination(int fd,int dir,const char* name,const char* path,struct stat& found)noexcept{
    struct stat named{},resolved{};
    return fstat(fd,&found)==0&&fstatat(dir,name,&named,AT_SYMLINK_NOFOLLOW)==0&&
        lstat(path,&resolved)==0&&identity(found,named)&&identity(found,resolved)&&
        found.st_uid==geteuid()&&found.st_nlink==1&&!(found.st_mode&077);
}
bool verify_bytes(int fd,std::span<const unsigned char> expected)noexcept{
    std::array<unsigned char,16384> buffer{};
    std::size_t offset=0;
    while(offset<expected.size()){
        const auto n=pread(fd,buffer.data(),std::min(buffer.size(),expected.size()-offset),static_cast<off_t>(offset));
        if(n<0&&errno==EINTR)continue;
        if(n<=0||std::memcmp(buffer.data(),expected.data()+offset,static_cast<std::size_t>(n)))return false;
        offset+=static_cast<std::size_t>(n);
    }
    return true;
}
}
bool sha256(std::span<const unsigned char> bytes,char (&digest)[65])noexcept{
    std::fill_n(digest,65,0);
    std::array<unsigned char,EVP_MAX_MD_SIZE> result{};
    unsigned produced=0;
    if(EVP_Digest(bytes.data(),bytes.size(),result.data(),&produced,EVP_sha256(),nullptr)!=1||produced!=32)return false;
    constexpr char alphabet[]="0123456789abcdef";
    for(std::size_t i=0;i<32;++i){
        digest[i*2]=alphabet[result[i]>>4];digest[i*2+1]=alphabet[result[i]&15];
    }
    return true;
}
bool read_snapshot(const char* path,std::size_t maximum,Snapshot& out)noexcept{
    out=Snapshot{};
    if(!path||!*path||!maximum)return false;
    try{
        Descriptor fd(open(path,O_RDONLY|O_NOFOLLOW|O_CLOEXEC|O_NONBLOCK));
        struct stat initial{},after{},named{};
        if(!fd.valid()||fstat(fd.get(),&initial)||!S_ISREG(initial.st_mode)||initial.st_size<=0||
            static_cast<std::uint64_t>(initial.st_size)>maximum)return false;
        Snapshot candidate{};
        candidate.length=static_cast<std::size_t>(initial.st_size);
        candidate.bytes=std::make_unique<unsigned char[]>(candidate.length);
        const std::span<unsigned char> bytes{candidate.bytes.get(),candidate.length};
        if(!read_exact(fd.get(),bytes)||!sha256(bytes,candidate.digest)||
            fstat(fd.get(),&after)||lstat(path,&named)||!unchanged(initial,after)||
            !unchanged(after,named)||!fd.finish())return false;
        candidate.device=after.st_dev;candidate.inode=after.st_ino;
        candidate.modified=after.st_mtim;candidate.changed=after.st_ctim;
        out=std::move(candidate);return true;
    }catch(...){return false;}
}
bool same_snapshot(const Snapshot& a,const Snapshot& b)noexcept{
    return a.bytes&&b.bytes&&a.length==b.length&&a.device==b.device&&a.inode==b.inode&&
        time_equal(a.modified,b.modified)&&time_equal(a.changed,b.changed)&&
        std::memcmp(a.digest,b.digest,sizeof(a.digest))==0&&
        std::memcmp(a.bytes.get(),b.bytes.get(),a.length)==0;
}
bool separate(const Snapshot& a,const Snapshot& b)noexcept{
    return a.bytes&&b.bytes&&(a.device!=b.device||a.inode!=b.inode);
}
bool create_new(const char* path,std::span<const unsigned char> bytes)noexcept{
    if(!path||!*path||bytes.empty()||bytes.size()>static_cast<std::uint64_t>(std::numeric_limits<off_t>::max()))return false;
    try{
        const std::filesystem::path requested(path);
        const auto name=requested.filename().string();
        if(name.empty()||name=="."||name=="..")return false;
        const auto parent=requested.parent_path().empty()?std::filesystem::path("."):requested.parent_path();
        Descriptor dir(open(parent.c_str(),O_RDONLY|O_DIRECTORY|O_CLOEXEC));
        if(!dir.valid())return false;
        Descriptor fd(openat(dir.get(),name.c_str(),O_RDWR|O_CREAT|O_EXCL|O_NOFOLLOW|O_CLOEXEC,0600));
        if(!fd.valid())return false;
        struct stat reserved{},written{},after{};
        if(!private_destination(fd.get(),dir.get(),name.c_str(),path,reserved)||reserved.st_size!=0||
            fsync(fd.get())||fsync(dir.get())||!write_exact(fd.get(),bytes)||fsync(fd.get())||
            !private_destination(fd.get(),dir.get(),name.c_str(),path,written)||
            !identity(reserved,written)||written.st_size<0||static_cast<std::uint64_t>(written.st_size)!=bytes.size()||
            !verify_bytes(fd.get(),bytes)||!private_destination(fd.get(),dir.get(),name.c_str(),path,after)||
            !unchanged(written,after)||fsync(dir.get())||!fd.finish())return false;
        return dir.finish();
    }catch(...){return false;}
}
}
