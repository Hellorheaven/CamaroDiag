#include "offline_backup.hpp"
#include "native_evidence_io.hpp"
#include <cassert>
#include <cstdlib>
#include <fstream>
#include <limits>
#include <stdexcept>
#include <vector>
using namespace cd::offline_backup;
namespace {
using Bytes=std::vector<std::uint8_t>;
using V=cd::json::Value;
template<class F> void rejects(F operation){
    bool denied=false;try{operation();}catch(const std::exception&){denied=true;}assert(denied);
}
struct Temp{
    std::filesystem::path root;
    Temp(){char name[]="/tmp/cd-backup-XXXXXX";const char* p=mkdtemp(name);assert(p);root=p;}
    ~Temp(){std::error_code e;std::filesystem::remove_all(root,e);}
};
std::filesystem::path component(std::filesystem::path path,const char* extension){return path.replace_extension(extension);}
void raw(const std::filesystem::path& path,std::string_view content){
    std::ofstream out(path,std::ios::binary|std::ios::trunc);out.write(content.data(),static_cast<std::streamsize>(content.size()));out.close();assert(out);
}
void contracts(){
    Bytes image{1,2,3,4};
    const auto full=backup_manifest("ECU",4,0,image,std::span<const std::uint8_t>(image));
    assert(full.complete_coverage&&full.secondary_read_matched==true&&!full.physical_origin_verified&&!full.restoration_verified);
    assert(parse_manifest(manifest_json(full))==full);
    assert(full.image_sha256=="9f64a747e1b97f131fabb6b447296c9b6f0201e79fb3c5356e6c77e89b6a806a");
    const auto partial=backup_manifest("ECU",8,4,image);
    assert(!partial.complete_coverage&&!partial.secondary_read_matched);
    rejects([&]{(void)backup_manifest("ECU",8,5,image);});
    rejects([&]{(void)backup_manifest("ECU",8,std::numeric_limits<std::uint64_t>::max(),image);});
    rejects([&]{(void)backup_manifest("ECU",0,0,image);});
    rejects([&]{(void)backup_manifest(" ",4,0,image);});
    rejects([&]{(void)backup_manifest("ECU",4,0,{});});
    rejects([&]{(void)backup_manifest("ECU",4,0,image,std::span<const std::uint8_t>(image).first(3));});
    auto longer=image;longer.push_back(5);
    rejects([&]{(void)backup_manifest("ECU",4,0,image,std::span<const std::uint8_t>(longer));});
    auto bad=image;bad[3]^=1;
    rejects([&]{(void)backup_manifest("ECU",4,0,image,std::span<const std::uint8_t>(bad));});
}
void durable_bundle(){
    Temp tmp;Bytes image(3*1024*1024+1,0x42);image.back()=0x13;
    const auto prefix=tmp.root/"nested"/"backup";
    const auto m=backup_manifest("synthetic ECU",image.size(),0,image);
    write_bundle(prefix,image,m);assert(verify_bundle(prefix)==m);
    const auto bin=component(prefix,".bin"),meta=component(prefix,".json");
    cd::evidenceio::DigestSnapshot first{},second{};
    assert(cd::evidenceio::digest_snapshot(bin.c_str(),image.size(),first));
    assert(cd::evidenceio::digest_snapshot(bin.c_str(),image.size(),second));
    assert(cd::evidenceio::same_digest_snapshot(first,second)&&first.length==image.size()&&m.image_sha256==first.digest);
    assert(!cd::evidenceio::digest_snapshot(bin.c_str(),image.size()-1,second));
    rejects([&]{write_bundle(prefix,image,m);});
    assert(verify_bundle(prefix)==m);
    std::filesystem::resize_file(bin,image.size()-1);
    rejects([&]{(void)verify_bundle(prefix);});
    assert(std::filesystem::exists(meta));
}
void forged_and_malformed(){
    Temp tmp;Bytes image{1,2,3,4};
    const auto prefix=tmp.root/"image",bin=component(prefix,".bin"),meta=component(prefix,".json");
    const auto m=backup_manifest("ECU",4,0,image);
    auto wrong=m;wrong.restoration_verified=true;
    rejects([&]{write_bundle(prefix,image,wrong);});
    assert(!std::filesystem::exists(bin)&&!std::filesystem::exists(meta));
    wrong=m;wrong.complete_coverage=false;rejects([&]{write_bundle(prefix,image,wrong);});
    wrong=m;wrong.image_sha256=std::string(64,'a');rejects([&]{write_bundle(prefix,image,wrong);});
    wrong=m;wrong.secondary_read_matched=false;rejects([&]{write_bundle(prefix,image,wrong);});
    wrong=m;wrong.source=std::string(65536,'x');rejects([&]{write_bundle(tmp.root/"absent"/"image",image,wrong);});
    assert(!std::filesystem::exists(tmp.root/"absent"));
    write_bundle(prefix,image,m);
    const auto valid=manifest_json(m);
    for(const auto field:{"schema","declared_capacity","region_length","region_offset","complete_coverage","image_sha256","secondary_read_matched"}){
        auto bad=valid.object();bad[field]=V{std::string("invalid")};
        raw(meta,cd::json::serialize(V{bad}));rejects([&]{(void)verify_bundle(prefix);});
    }
    auto bad=valid.object();bad["physical_origin_verified"]=V{true};
    raw(meta,cd::json::serialize(V{bad}));rejects([&]{(void)verify_bundle(prefix);});
    bad=valid.object();bad["region_length"]=V{cd::json::Integer{"5"}};bad["declared_capacity"]=V{cd::json::Integer{"5"}};
    raw(meta,cd::json::serialize(V{bad}));rejects([&]{(void)verify_bundle(prefix);});
    raw(meta,"[]");rejects([&]{(void)verify_bundle(prefix);});
    auto duplicate=cd::json::serialize(valid);duplicate.pop_back();duplicate+=",\"schema\":1}";
    raw(meta,duplicate);rejects([&]{(void)verify_bundle(prefix);});
    raw(meta,std::string(65537,' '));rejects([&]{(void)verify_bundle(prefix);});
    raw(meta,cd::json::serialize(valid));assert(verify_bundle(prefix)==m);
    raw(bin,"ABCD");rejects([&]{(void)verify_bundle(prefix);});
}
void symlinks(){
    Temp tmp;Bytes image{1,2,3,4};const auto m=backup_manifest("ECU",4,0,image);
    for(const auto suffix:{".bin",".json"}){
        const auto prefix=tmp.root/(suffix[1]=='b'?"bin":"json");
        const auto path=component(prefix,suffix);
        std::filesystem::create_symlink(tmp.root/"missing",path);
        rejects([&]{write_bundle(prefix,image,m);});
        assert(std::filesystem::is_symlink(path));
        assert(!std::filesystem::exists(component(prefix,suffix[1]=='b'?".json":".bin")));
    }
    const auto prefix=tmp.root/"real";write_bundle(prefix,image,m);
    for(const auto suffix:{".bin",".json"}){
        const auto path=component(prefix,suffix);
        const auto saved=path.string()+".saved";
        std::filesystem::rename(path,saved);std::filesystem::create_symlink(saved,path);
        rejects([&]{(void)verify_bundle(prefix);});
        std::filesystem::remove(path);std::filesystem::rename(saved,path);
    }
    assert(verify_bundle(prefix)==m);
}
}
int main(){contracts();durable_bundle();forged_and_malformed();symlinks();}
