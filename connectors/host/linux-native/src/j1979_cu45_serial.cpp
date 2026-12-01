#include "j1979_cu45_session.hpp"
#include "native_cdc_serial.hpp"
#include <algorithm>
#include <cerrno>
#include <fcntl.h>
#include <filesystem>
#include <openssl/rand.h>
#include <poll.h>
#include <sys/ioctl.h>
#include <sys/stat.h>
#include <termios.h>
#include <time.h>
#include <unistd.h>
#include <utility>

namespace cd::cu45 {
namespace {
std::uint64_t now(){return cd::cdc::now<TransportError>();}
class Serial final:public Link{
    cd::cdc::Serial<TransportError> serial_;
public:
    Serial(const char* port,Current current):serial_(port,std::move(current)){}
    void write(cm1::Bytes bytes,std::uint64_t end)override{serial_.write(bytes,end);}
    std::size_t read(std::span<std::uint8_t> bytes,std::uint64_t end)override{return serial_.read(bytes,end);}
    void quiet(std::uint64_t end)override{serial_.quiet(end);}
    void finish()override{serial_.finish();}
};
class Journal {
    int fd_{-1},dir_{-1};
    std::string name_;
    std::size_t written_{};
    bool failed_{};
    void close_all()noexcept{
        if(fd_>=0){close(fd_);fd_=-1;}
        if(dir_>=0){close(dir_);dir_=-1;}
    }
public:
    explicit Journal(const char* path){
        if(!path||!*path)throw TransportError("JOURNAL_PATH_REQUIRED");
        const std::filesystem::path p(path);
        name_=p.filename().string();
        if(name_.empty()||name_=="."||name_=="..")throw TransportError("JOURNAL_FILENAME_REQUIRED");
        const auto parent=p.parent_path().empty()?std::filesystem::path("."):p.parent_path();
        dir_=open(parent.c_str(),O_RDONLY|O_DIRECTORY|O_CLOEXEC);
        if(dir_<0)throw TransportError("JOURNAL_DIRECTORY_UNAVAILABLE");
        try{
            fd_=openat(dir_,name_.c_str(),O_RDWR|O_CREAT|O_EXCL|O_NOFOLLOW|O_CLOEXEC,0600);
            if(fd_<0)throw TransportError("JOURNAL_DESTINATION_UNAVAILABLE");
            if(!ready()||fsync(fd_)||fsync(dir_))throw TransportError("JOURNAL_RESERVATION_NOT_DURABLE");
        }catch(...){close_all();throw;}
    }
    Journal(const Journal&)=delete;
    Journal& operator=(const Journal&)=delete;
    ~Journal(){close_all();}
    bool ready()const noexcept{
        struct stat opened{},named{};
        return !failed_&&fd_>=0&&dir_>=0&&fstat(fd_,&opened)==0&&
            fstatat(dir_,name_.c_str(),&named,AT_SYMLINK_NOFOLLOW)==0&&
            S_ISREG(opened.st_mode)&&S_ISREG(named.st_mode)&&opened.st_dev==named.st_dev&&
            opened.st_ino==named.st_ino&&opened.st_uid==geteuid()&&opened.st_nlink==1&&
            !(opened.st_mode&077)&&opened.st_size>=0&&static_cast<std::uint64_t>(opened.st_size)==written_;
    }
    void append(cm1::Bytes bytes){
        if(!ready()||bytes.size()>cm1::max_journal-written_){failed_=true;throw TransportError("JOURNAL_CHANGED_OR_LIMIT");}
        while(!bytes.empty()){
            const auto n=write(fd_,bytes.data(),bytes.size());
            if(n<0&&errno==EINTR)continue;
            if(n<=0){failed_=true;throw TransportError("JOURNAL_WRITE_FAILED");}
            written_+=static_cast<std::size_t>(n);
            bytes=bytes.subspan(static_cast<std::size_t>(n));
        }
        if(fsync(fd_)||!ready()){failed_=true;throw TransportError("JOURNAL_PERSISTENCE_FAILED");}
    }
    void finish(){
        const bool synced=ready()&&fsync(fd_)==0&&fsync(dir_)==0;
        const bool closed=close(fd_)==0;
        fd_=-1;
        if(!synced||!closed)throw TransportError("JOURNAL_PERSISTENCE_FAILED");
    }
};
}
Result capture_serial(Mode mode,const cm1::Scope& scope,std::span<const std::uint8_t,32> key,
    const char* port,const char* path,bool authorized,Current current){
    Result result{};result.mode=mode;result.scope=scope;
    try{
        if(!authorized||!valid_scope(scope)||!current||!current()||
            (mode!=Mode::archive&&mode!=Mode::maintenance))
            throw TransportError("EXPLICIT_AUTHORIZED_SCOPE_REQUIRED");
        Nonce nonce{};
        if(RAND_bytes(nonce.data(),static_cast<int>(nonce.size()))!=1)
            throw TransportError("SECURE_NONCE_UNAVAILABLE");
        Journal journal(path);result.file_created=true;
        try{
            const Current retained=[&]{return current()&&journal.ready();};
            Serial link(port,retained);
            Session session(link,now,retained);
            result=session.run(mode,scope,key,nonce,[&](cm1::Bytes bytes){journal.append(bytes);},authorized);
            result.file_created=true;
        }catch(const std::exception& e){result.error=e.what();}
        try{journal.finish();}
        catch(const std::exception& e){if(result.error.empty())result.error=e.what();}
    }catch(const std::exception& e){result.error=e.what();}
    if(current&&!current()){result.cancelled=true;if(result.error.empty())result.error="CONTEXT_REVOKED";}
    if(!result.error.empty())result.inspection.reset();
    return result;
}
}
