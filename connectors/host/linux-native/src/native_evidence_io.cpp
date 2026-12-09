#include "native_evidence_io.hpp"
#include <algorithm>
#include <array>
#include <cerrno>
#include <cstring>
#include <cstdio>
#include <filesystem>
#include <fcntl.h>
#include <limits>
#include <stdexcept>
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
bool active(const Current& current)noexcept{
    try{return !current||current();}catch(...){return false;}
}
bool read_exact(int fd,std::span<unsigned char> bytes,const Current& current)noexcept{
    while(!bytes.empty()){
        if(!active(current))return false;
        const auto n=read(fd,bytes.data(),std::min(bytes.size(),std::size_t(1u<<20)));
        if(n<0&&errno==EINTR)continue;
        if(n<=0)return false;
        bytes=bytes.subspan(static_cast<std::size_t>(n));
    }
    unsigned char extra{};
    ssize_t n;
    do{if(!active(current))return false;n=read(fd,&extra,1);}while(n<0&&errno==EINTR);
    return n==0&&active(current);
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
std::string utc_timestamp(){
    timespec now{};
    if(clock_gettime(CLOCK_REALTIME,&now)!=0)throw std::runtime_error("Cannot read evidence wall clock");
    tm utc{};
    if(!gmtime_r(&now.tv_sec,&utc))throw std::runtime_error("Cannot format evidence wall clock");
    char text[32]{},fraction[24]{};
    if(!strftime(text,sizeof(text),"%Y-%m-%dT%H:%M:%S",&utc)||
        snprintf(fraction,sizeof(fraction),".%06ld+00:00",now.tv_nsec/1000)!=13)
        throw std::runtime_error("Cannot format evidence timestamp");
    return std::string(text)+fraction;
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
bool digest_snapshot(const char* path,std::uint64_t maximum,DigestSnapshot& out)noexcept{
    return digest_snapshot(path,maximum,out,Current{});
}
bool digest_snapshot(const char* path,std::uint64_t maximum,DigestSnapshot& out,const Current& current)noexcept{
    out=DigestSnapshot{};
    if(!path||!*path||!maximum||!active(current))return false;
    try{
        Descriptor fd(open(path,O_RDONLY|O_NOFOLLOW|O_CLOEXEC|O_NONBLOCK));
        struct stat initial{},after{},named{};
        if(!fd.valid()||fstat(fd.get(),&initial)||!S_ISREG(initial.st_mode)||initial.st_size<=0||
            static_cast<std::uint64_t>(initial.st_size)>maximum)return false;
        using Context=std::unique_ptr<EVP_MD_CTX,decltype(&EVP_MD_CTX_free)>;
        Context ctx(EVP_MD_CTX_new(),EVP_MD_CTX_free);
        if(!ctx||EVP_DigestInit_ex(ctx.get(),EVP_sha256(),nullptr)!=1)return false;
        std::array<unsigned char,65536> buffer{};
        std::uint64_t remaining=static_cast<std::uint64_t>(initial.st_size);
        while(remaining){
            if(!active(current))return false;
            const auto count=read(fd.get(),buffer.data(),static_cast<std::size_t>(std::min<std::uint64_t>(remaining,buffer.size())));
            if(count<0&&errno==EINTR)continue;
            if(count<=0||EVP_DigestUpdate(ctx.get(),buffer.data(),static_cast<std::size_t>(count))!=1)return false;
            remaining-=static_cast<std::uint64_t>(count);
        }
        unsigned char extra{};ssize_t trailing;
        do{if(!active(current))return false;trailing=read(fd.get(),&extra,1);}while(trailing<0&&errno==EINTR);
        std::array<unsigned char,EVP_MAX_MD_SIZE> result{};unsigned produced=0;
        if(trailing!=0||EVP_DigestFinal_ex(ctx.get(),result.data(),&produced)!=1||produced!=32||
            fstat(fd.get(),&after)||lstat(path,&named)||!unchanged(initial,after)||!unchanged(after,named)||
            !fd.finish())return false;
        DigestSnapshot candidate{};
        candidate.length=static_cast<std::uint64_t>(after.st_size);
        candidate.device=after.st_dev;candidate.inode=after.st_ino;
        candidate.modified=after.st_mtim;candidate.changed=after.st_ctim;
        constexpr char alphabet[]="0123456789abcdef";
        for(std::size_t i=0;i<32;++i){
            candidate.digest[2*i]=alphabet[result[i]>>4];candidate.digest[2*i+1]=alphabet[result[i]&15];
        }
        if(!active(current))return false;
        out=candidate;return true;
    }catch(...){return false;}
}
bool same_digest_snapshot(const DigestSnapshot& a,const DigestSnapshot& b)noexcept{
    return a.length&&a.length==b.length&&a.device==b.device&&a.inode==b.inode&&
        time_equal(a.modified,b.modified)&&time_equal(a.changed,b.changed)&&
        std::memcmp(a.digest,b.digest,sizeof(a.digest))==0;
}
bool read_snapshot(const char* path,std::size_t maximum,Snapshot& out,bool allow_empty)noexcept{
    return read_snapshot(path,maximum,out,allow_empty,Current{});
}
bool read_snapshot(const char* path,std::size_t maximum,Snapshot& out,bool allow_empty,const Current& current)noexcept{
    out=Snapshot{};
    if(!path||!*path||!maximum||!active(current))return false;
    try{
        Descriptor fd(open(path,O_RDONLY|O_NOFOLLOW|O_CLOEXEC|O_NONBLOCK));
        struct stat initial{},after{},named{};
        if(!fd.valid()||fstat(fd.get(),&initial)||!S_ISREG(initial.st_mode)||initial.st_size<0||(!allow_empty&&initial.st_size==0)||
            static_cast<std::uint64_t>(initial.st_size)>maximum)return false;
        Snapshot candidate{};
        candidate.length=static_cast<std::size_t>(initial.st_size);
        candidate.bytes=std::make_unique<unsigned char[]>(candidate.length?candidate.length:1);
        const std::span<unsigned char> bytes{candidate.bytes.get(),candidate.length};
        if(!read_exact(fd.get(),bytes,current)||!sha256(bytes,candidate.digest)||!active(current)||
            fstat(fd.get(),&after)||lstat(path,&named)||!unchanged(initial,after)||
            !unchanged(after,named)||!fd.finish())return false;
        candidate.device=after.st_dev;candidate.inode=after.st_ino;
        candidate.modified=after.st_mtim;candidate.changed=after.st_ctim;
        if(!active(current))return false;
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
ReservedOutput::ReservedOutput(const char* path){
    if(!path||!*path)throw std::invalid_argument("Empty evidence destination");
    path_=path;
    const std::filesystem::path requested(path_);
    name_=requested.filename().string();
    if(name_.empty()||name_=="."||name_=="..")throw std::invalid_argument("Invalid evidence file name");
    const auto parent=requested.parent_path().empty()?std::filesystem::path("."):requested.parent_path();
    directory_=open(parent.c_str(),O_RDONLY|O_DIRECTORY|O_CLOEXEC);
    if(directory_<0)throw std::runtime_error("Cannot open evidence parent directory");
    file_=openat(directory_,name_.c_str(),O_RDWR|O_CREAT|O_EXCL|O_NOFOLLOW|O_CLOEXEC,0600);
    if(file_<0||!empty()||fsync(file_)||fsync(directory_)){
        if(file_>=0)(void)close(file_);
        (void)close(directory_);file_=directory_=-1;
        throw std::runtime_error("Cannot reserve new private evidence destination");
    }
}
ReservedOutput::~ReservedOutput(){
    if(file_>=0)(void)close(file_);
    if(directory_>=0)(void)close(directory_);
}
bool ReservedOutput::empty()const noexcept{
    struct stat state{};
    return !attempted_&&file_>=0&&directory_>=0&&
        private_destination(file_,directory_,name_.c_str(),path_.c_str(),state)&&state.st_size==0;
}
bool ReservedOutput::preserved(std::span<const unsigned char> bytes)const noexcept{
    if(bytes.empty()||bytes.size()>static_cast<std::uint64_t>(std::numeric_limits<off_t>::max()))return false;
    struct stat before{},after{};
    return attempted_&&file_>=0&&directory_>=0&&
        private_destination(file_,directory_,name_.c_str(),path_.c_str(),before)&&
        before.st_size>=0&&static_cast<std::uint64_t>(before.st_size)==bytes.size()&&
        verify_bytes(file_,bytes)&&private_destination(file_,directory_,name_.c_str(),path_.c_str(),after)&&
        unchanged(before,after);
}
bool ReservedOutput::persist(std::span<const unsigned char> bytes)noexcept{
    if(!empty()||bytes.empty()||bytes.size()>static_cast<std::uint64_t>(std::numeric_limits<off_t>::max()))return false;
    attempted_=true;
    return write_exact(file_,bytes)&&fsync(file_)==0&&preserved(bytes)&&fsync(directory_)==0;
}
bool ReservedOutput::finish()noexcept{
    if(file_<0||directory_<0)return false;
    const int file=std::exchange(file_,-1);
    const int directory=std::exchange(directory_,-1);
    const bool fileClosed=close(file)==0;
    const bool directoryClosed=close(directory)==0;
    return attempted_&&fileClosed&&directoryClosed;
}
bool create_new(const char* path,std::span<const unsigned char> bytes)noexcept{
    if(!path||!*path||bytes.empty()||bytes.size()>static_cast<std::uint64_t>(std::numeric_limits<off_t>::max()))return false;
    try{
        ReservedOutput destination(path);
        return destination.persist(bytes)&&destination.finish();
    }catch(...){return false;}
}
}
