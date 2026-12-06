#include "doip_archive.hpp"
#include "native_evidence_io.hpp"
#include <algorithm>
#include <array>
#include <chrono>
#include <cstdlib>
#include <ctime>
#include <fcntl.h>
#include <stdexcept>
#include <sys/stat.h>
#include <unistd.h>
#include <zlib.h>

namespace cd::doip_archive {
namespace {
namespace fs=std::filesystem;
using V=json::Value;using Object=V::Object;using Bytes=std::vector<std::uint8_t>;
using View=std::span<const std::uint8_t>;
void require(bool ok,const char* why){if(!ok)throw std::runtime_error(why);}
V str(std::string_view s){return V{std::string(s)};}
View bytes(std::string_view text){return {reinterpret_cast<const std::uint8_t*>(text.data()),text.size()};}
void active(const std::function<bool()>& current){require(!current||current(),"CANCELLED");}
std::string utc(){
    const auto now=std::chrono::system_clock::to_time_t(std::chrono::system_clock::now());
    std::tm t{};char text[32]{};
    require(gmtime_r(&now,&t)&&std::strftime(text,sizeof(text),"%Y-%m-%dT%H:%M:%SZ",&t),"Cannot format capture time");
    return text;
}
void put16(Bytes& out,std::uint16_t n){
    out.push_back(static_cast<std::uint8_t>(n));out.push_back(static_cast<std::uint8_t>(n>>8));
}
void put32(Bytes& out,std::uint32_t n){put16(out,static_cast<std::uint16_t>(n));put16(out,static_cast<std::uint16_t>(n>>16));}
void append(Bytes& out,View data){out.insert(out.end(),data.begin(),data.end());}
struct Entry {std::string_view name;View data;};
// Classic uncompressed ZIP, same historical manifest and three entry names.
// No ZIP64 or extraction path. The existing independent reader accepts both
// stored and deflated archives, and rechecks every CRC and image byte.
Bytes zip(const std::array<Entry,3>& entries,const std::function<bool()>& current){
    Bytes out,central;
    for(const auto& e:entries){
        active(current);
        require(!e.data.empty()&&e.data.size()<=max_region_bytes,"Invalid capture entry size");
        const auto offset=static_cast<std::uint32_t>(out.size());
        const auto n=static_cast<std::uint32_t>(e.data.size());
        const auto crc=static_cast<std::uint32_t>(crc32(0,e.data.data(),static_cast<uInt>(n)));
        const auto names=static_cast<std::uint16_t>(e.name.size());
        put32(out,0x04034b50);put16(out,20);put16(out,0);put16(out,0);
        put16(out,0);put16(out,33); // DOS 1980-01-01, actual UTC in manifest
        put32(out,crc);put32(out,n);put32(out,n);put16(out,names);put16(out,0);
        append(out,bytes(e.name));append(out,e.data);
        put32(central,0x02014b50);put16(central,20);put16(central,20);
        put16(central,0);put16(central,0);put16(central,0);put16(central,33);
        put32(central,crc);put32(central,n);put32(central,n);put16(central,names);
        put16(central,0);put16(central,0);put16(central,0);put16(central,0);
        put32(central,0);put32(central,offset);append(central,bytes(e.name));
    }
    const auto offset=static_cast<std::uint32_t>(out.size());append(out,central);
    put32(out,0x06054b50);put16(out,0);put16(out,0);put16(out,3);put16(out,3);
    put32(out,static_cast<std::uint32_t>(central.size()));put32(out,offset);put16(out,0);
    active(current);return out;
}
struct Descriptor {
    int fd{-1};
    explicit Descriptor(int n):fd(n){}
    ~Descriptor(){if(fd>=0)(void)close(fd);}
    Descriptor(const Descriptor&)=delete;
    Descriptor& operator=(const Descriptor&)=delete;
};
bool same_inode(const struct stat& a,const struct stat& b){
    return a.st_dev==b.st_dev&&a.st_ino==b.st_ino;
}
class Stage {
    fs::path directory_;
    Descriptor parent_;
    Descriptor dir_;
    struct stat identity_{};
    bool valid_{};
    static fs::path create(const fs::path& parent){
        auto pattern=(parent/".doip-XXXXXX").string();
        require(mkdtemp(pattern.data())!=nullptr,"Cannot create private DoIP staging directory");
        return pattern;
    }
    bool named()const{
        struct stat s{};
        return valid_&&fstatat(parent_.fd,directory_.filename().c_str(),&s,AT_SYMLINK_NOFOLLOW)==0&&
            S_ISDIR(s.st_mode)&&same_inode(identity_,s);
    }
public:
    explicit Stage(const fs::path& parent):directory_(create(parent)),
        parent_(open(parent.c_str(),O_RDONLY|O_DIRECTORY|O_CLOEXEC|O_NOFOLLOW)),
        dir_(open(directory_.c_str(),O_RDONLY|O_DIRECTORY|O_CLOEXEC|O_NOFOLLOW)){
        valid_=parent_.fd>=0&&dir_.fd>=0&&fstat(dir_.fd,&identity_)==0&&S_ISDIR(identity_.st_mode)&&
            identity_.st_uid==geteuid()&&!(identity_.st_mode&077);
        require(named(),"Cannot retain private DoIP staging directory");
    }
    ~Stage(){
        if(valid_&&dir_.fd>=0)(void)unlinkat(dir_.fd,"capture.zip",0);
        if(named())(void)unlinkat(parent_.fd,directory_.filename().c_str(),AT_REMOVEDIR);
    }
    Stage(const Stage&)=delete;Stage& operator=(const Stage&)=delete;
    fs::path path()const{return directory_/"capture.zip";}
    void publish(const fs::path& name,const evidenceio::Snapshot& expected){
        struct stat actual{},published{},parent_open{},parent_named{};
        require(fstat(parent_.fd,&parent_open)==0&&stat(directory_.parent_path().c_str(),&parent_named)==0&&
            same_inode(parent_open,parent_named)&&named()&&fstatat(dir_.fd,"capture.zip",&actual,AT_SYMLINK_NOFOLLOW)==0&&
            S_ISREG(actual.st_mode)&&actual.st_nlink==1&&actual.st_dev==expected.device&&actual.st_ino==expected.inode&&
            actual.st_size>=0&&static_cast<std::size_t>(actual.st_size)==expected.length&&
            actual.st_mtim.tv_sec==expected.modified.tv_sec&&actual.st_mtim.tv_nsec==expected.modified.tv_nsec&&
            actual.st_ctim.tv_sec==expected.changed.tv_sec&&actual.st_ctim.tv_nsec==expected.changed.tv_nsec,
            "Staged archive changed before publication");
        require(linkat(dir_.fd,"capture.zip",parent_.fd,name.c_str(),0)==0,"Cannot exclusively publish DoIP archive");
        // After the link succeeds, never delete the public name on failure.
        require(fstatat(parent_.fd,name.c_str(),&published,AT_SYMLINK_NOFOLLOW)==0&&
            same_inode(actual,published)&&fsync(parent_.fd)==0,"DoIP archive linked but durability not confirmed");
    }
};
}
V save_capture(const fs::path& destination,const fs::path& profile,const Scope& scope,
    View first,View second,const std::function<bool()>& current){
    scope.validate();active(current);
    require(first.size()==scope.length&&second.size()==first.size()&&std::equal(first.begin(),first.end(),second.begin()),
        "Independent capture reads differ");
    require(load_scope(profile)==scope,"DoIP profile changed before publication");
    const auto name=destination.filename();
    require(!name.empty()&&name!="."&&name!=".."&&destination.native().find('\0')==std::string::npos,"Invalid archive filename");
    const auto parent=fs::canonical(destination.parent_path().empty()?fs::path("."):destination.parent_path());
    const auto final_path=parent/name;
    require(fs::symlink_status(final_path).type()==fs::file_type::not_found,"Never overwrite a backup");
    char raw_digest[65]{};
    require(evidenceio::sha256(first,raw_digest),"Cannot hash captured region");
    std::string digest(raw_digest);for(auto& x:digest)if(x>='a'&&x<='f')x=static_cast<char>(x-'a'+'A');
    const auto metadata=json::serialize(V{Object{{"format",str("CamaroDiag-DoIP-memory-v1")},{"transport",str("DoIP")},
        {"coverage",str("SCOPED_REGION_ONLY")},{"origin",str("REPORTED_HARDWARE_READ")},{"capturedAtUtc",str(utc())},
        {"scope",scope_json(scope)},{"sha256",str(digest)}}},max_profile_bytes);
    const auto wire=zip({Entry{"manifest.json",bytes(metadata)},Entry{"original.bin",first},Entry{"verification.bin",second}},current);
    Stage stage(parent);const auto staged=stage.path();
    require(evidenceio::create_new(staged.c_str(),wire),"Cannot persist private DoIP staged archive");
    evidenceio::Snapshot before{},after{};
    require(evidenceio::read_snapshot(staged.c_str(),wire.size(),before,false,current),"Cannot reopen staged DoIP archive");
    auto report=verify_archive(staged,profile).object();
    require(parse_manifest_scope(report.at("scope"))==scope&&report.at("sha256").string()==digest,
        "Staged archive does not match capture");
    require(evidenceio::read_snapshot(staged.c_str(),wire.size(),after,false,current)&&evidenceio::same_snapshot(before,after)&&
        load_scope(profile)==scope,"Staged archive or approved profile changed");
    active(current);stage.publish(name,after);
    report["action"]=str("capture-doip");report["archive"]=str(destination.string());
    report["independent_reads_equal"]=V{true};
    return V{std::move(report)};
}
}
