#include "knowledge_native.hpp"
#include "native_json.hpp"
#include "native_evidence_io.hpp"
#include <openssl/evp.h>
#include <openssl/crypto.h>
#include <filesystem>
#include <cstdlib>
#include <stdexcept>
#include <cerrno>
#include <fcntl.h>
#include <sys/file.h>
#include <sys/stat.h>
#include <unistd.h>
namespace cd::knowledge {
namespace {
namespace fs=std::filesystem;
constexpr std::size_t max_record=24u*1024u*1024u;
struct Wipe{std::vector<unsigned char>& b;~Wipe(){if(!b.empty())OPENSSL_cleanse(b.data(),b.size());}};
struct Fd{int fd;~Fd(){if(fd>=0)::close(fd);}Fd(const Fd&)=delete;Fd& operator=(const Fd&)=delete;explicit Fd(int value):fd(value){}};
void require(bool ok){if(!ok)throw std::runtime_error("Invalid or unavailable Knowledge cache");}
std::string encode(std::span<const unsigned char> b){
    std::string result(4*((b.size()+2)/3)+1,'\0');
    const int size=EVP_EncodeBlock(reinterpret_cast<unsigned char*>(result.data()),b.data(),static_cast<int>(b.size()));
    require(size>=0);result.resize(static_cast<std::size_t>(size));return result;
}
std::span<const unsigned char> bytes(std::string_view s){return {reinterpret_cast<const unsigned char*>(s.data()),s.size()};}
std::vector<unsigned char> decode(std::string_view s,std::size_t maximum){
    require(!s.empty()&&s.size()%4==0&&s.size()<=4*((maximum+2)/3));
    std::vector<unsigned char> out(s.size()/4*3);
    const int n=EVP_DecodeBlock(out.data(),reinterpret_cast<const unsigned char*>(s.data()),static_cast<int>(s.size()));
    require(n>=0);
    const std::size_t padding=s.ends_with("==")?2:s.ends_with("=")?1:0;
    require(static_cast<std::size_t>(n)>padding);
    out.resize(static_cast<std::size_t>(n)-padding);
    require(out.size()<=maximum&&encode(out)==s);
    return out;
}
std::string decode_text(std::string_view s,std::size_t maximum){
    const auto b=decode(s,maximum);return {b.begin(),b.end()};
}
std::string file_name(std::string_view directory){return (fs::path(directory)/"knowledge-cache-v1.json").string();}
CorpusInfo inspect(const Package& package){
    const auto head=package.head();
    auto key=open_build_key(head.key_id);Wipe wipe_key{key};
    auto plain=open_corpus(head,package.artifact,key);Wipe wipe_plain{plain};
    return summarize(head,plain);
}
}
Head Package::head()const{return verify_manifest(manifest,signature);}
CorpusInfo summarize(const Head& head,std::span<const unsigned char> plain){
    const auto corpus=json::parse_report({reinterpret_cast<const char*>(plain.data()),plain.size()},32u*1024u*1024u);
    require(corpus.at("schema").string()=="camarodiag-knowledge-seed-v1"&&corpus.at("revision").unsigned_integer()==head.revision);
    const auto& entries=corpus.at("entries").array();const auto& sources=corpus.at("sources").array();
    require(!entries.empty()&&entries.size()<=10000&&!sources.empty()&&sources.size()<=5000);
    return {head.sequence,head.revision,entries.size(),sources.size()};
}
std::string cache_directory(){
    if(const char* xdg=std::getenv("XDG_DATA_HOME");xdg&&*xdg&&fs::path(xdg).is_absolute())
        return (fs::path(xdg)/"camarodiag"/"knowledge").string();
    const char* home=std::getenv("HOME");require(home&&*home&&fs::path(home).is_absolute());
    return (fs::path(home)/".local/share/camarodiag/knowledge").string();
}
Package read_cache(std::string_view directory){
    const auto file=file_name(directory);
    evidenceio::Snapshot snapshot;
    require(evidenceio::read_snapshot(file.c_str(),max_record,snapshot));
    const auto root=json::parse_knowledge_cache({reinterpret_cast<const char*>(snapshot.bytes.get()),snapshot.length});
    json::fields(root,{"schema","manifest","signature","artifact"});
    require(root.at("schema").string()=="camarodiag-desktop-cache-v1");
    return {decode_text(root.at("manifest").string(),65536),decode_text(root.at("signature").string(),256),decode(root.at("artifact").string(),16u*1024u*1024u)};
}
void check_progress(const Head& candidate,const Head& previous){
    require(candidate.sequence>=previous.sequence&&(candidate.sequence!=previous.sequence||candidate.manifest_hash==previous.manifest_hash));
}
CorpusInfo install_cache(const Package& package,std::string_view directory){
    const fs::path dir(directory);fs::create_directories(dir);
    require(fs::is_directory(dir)&&!fs::is_symlink(fs::symlink_status(dir)));
    Fd lock(::open((dir/"knowledge-cache-v1.lock").c_str(),O_CREAT|O_RDWR|O_CLOEXEC|O_NOFOLLOW,0600));
    require(lock.fd>=0&&::flock(lock.fd,LOCK_EX|LOCK_NB)==0);
    const auto head=package.head();const auto target=file_name(directory);
    std::error_code ec;
    const auto status=fs::symlink_status(target,ec);
    if(status.type()!=fs::file_type::not_found){require(!ec&&fs::is_regular_file(status));check_progress(head,read_cache(directory).head());}
    else require(!ec||ec==std::errc::no_such_file_or_directory);
    const auto info=inspect(package);
    const std::string record="{\"schema\":\"camarodiag-desktop-cache-v1\",\"manifest\":"+json::quote(encode(bytes(package.manifest)))+
        ",\"signature\":"+json::quote(encode(bytes(package.signature)))+",\"artifact\":"+json::quote(encode(package.artifact))+"}";
    require(record.size()<=max_record);
    std::string temp=(dir/".knowledge-XXXXXX").string();
    Fd output(::mkstemp(temp.data()));require(output.fd>=0);
    try{
        std::size_t at=0;
        while(at<record.size()){
            const auto count=::write(output.fd,record.data()+at,record.size()-at);
            if(count<0&&errno==EINTR)continue;
            require(count>0);at+=static_cast<std::size_t>(count);
        }
        require(::fsync(output.fd)==0);
        require(::rename(temp.c_str(),target.c_str())==0);
        Fd parent(::open(dir.c_str(),O_RDONLY|O_DIRECTORY|O_CLOEXEC));
        if(parent.fd>=0)(void)::fsync(parent.fd);
    }catch(...){(void)::unlink(temp.c_str());throw;}
    return info;
}
CorpusInfo cache_status(){return inspect(read_cache(cache_directory()));}
CorpusInfo sync_cache(){return install_cache(download_public_package(),cache_directory());}
}
