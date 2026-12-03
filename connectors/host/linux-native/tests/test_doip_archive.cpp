#include "doip_archive.hpp"
#include "native_evidence_io.hpp"
#include <zlib.h>
#include <algorithm>
#include <array>
#include <cassert>
#include <cstdlib>
#include <fcntl.h>
#include <fstream>
#include <iterator>
#include <stdexcept>
#include <sys/wait.h>
#include <unistd.h>
using namespace cd::doip_archive;
namespace {
using Bytes=std::vector<std::uint8_t>;
using V=cd::json::Value;
template<class F> void rejects(F operation){
    bool denied=false;try{operation();}catch(const std::exception&){denied=true;}assert(denied);
}
struct Temp{
    std::filesystem::path root;
    Temp(){char name[]="/tmp/cd-doip-zip-XXXXXX";const char* p=mkdtemp(name);assert(p);root=p;}
    ~Temp(){std::error_code e;std::filesystem::remove_all(root,e);}
};
V str(std::string s){return V{std::move(s)};}
V number(unsigned n){return V{cd::json::Integer{std::to_string(n)}};}
Bytes bytes(std::string_view text){return {text.begin(),text.end()};}
void raw(const std::filesystem::path& path,std::span<const std::uint8_t> data){
    std::ofstream out(path,std::ios::binary|std::ios::trunc);
    out.write(reinterpret_cast<const char*>(data.data()),static_cast<std::streamsize>(data.size()));out.close();assert(out);
}
void save_json(const std::filesystem::path& path,const V& v){raw(path,bytes(cd::json::serialize(v)));}
void put16(Bytes& b,std::uint16_t v){b.push_back(static_cast<std::uint8_t>(v));b.push_back(static_cast<std::uint8_t>(v>>8));}
void put32(Bytes& b,std::uint32_t v){put16(b,static_cast<std::uint16_t>(v));put16(b,static_cast<std::uint16_t>(v>>16));}
void append(Bytes& b,std::span<const std::uint8_t> data){b.insert(b.end(),data.begin(),data.end());}
std::string hash(std::span<const std::uint8_t> data){
    char digest[65]{};assert(cd::evidenceio::sha256(data,digest));
    std::string result(digest);for(char& c:result)if(c>='a'&&c<='f')c=static_cast<char>(c-'a'+'A');return result;
}
V profile(unsigned length=4){
    return V{V::Object{{"vin",str("1G1FA1RXXR0123456")},{"gateway",str("1234")},{"tester",str("0e80")},
        {"ecu",str("1234")},{"identityDid",str("1235")},{"identityHex",str("a1b2")},{"startAddress",str("100")},
        {"lengthBytes",number(length)},{"blockSize",number(length>256?256:2)},{"region",str("CALIBRATION")}}};
}
V manifest(const Scope& scope,std::span<const std::uint8_t> data,std::string time="2026-11-24T12:00:00.1234567+00:00"){
    return V{V::Object{{"format",str("CamaroDiag-DoIP-memory-v1")},{"transport",str("DoIP")},
        {"coverage",str("SCOPED_REGION_ONLY")},{"origin",str("REPORTED_HARDWARE_READ")},
        {"capturedAtUtc",str(std::move(time))},{"scope",scope_json(scope)},{"sha256",str(hash(data))}}};
}
Bytes deflate_raw(const Bytes& data){
    z_stream z{};assert(deflateInit2(&z,Z_DEFAULT_COMPRESSION,Z_DEFLATED,-MAX_WBITS,8,Z_DEFAULT_STRATEGY)==Z_OK);
    Bytes out(deflateBound(&z,data.size()));
    z.next_in=const_cast<Bytef*>(data.data());z.avail_in=static_cast<uInt>(data.size());
    z.next_out=out.data();z.avail_out=static_cast<uInt>(out.size());
    assert(deflate(&z,Z_FINISH)==Z_STREAM_END);out.resize(z.total_out);assert(deflateEnd(&z)==Z_OK);return out;
}
// Fixture-only encoder with explicit layout and descriptor variation; no
// capture, file extraction or product archive writing functionality.
struct Entry{std::string name;Bytes data;};
struct Zip{Bytes wire;std::size_t directory{},first_descriptor{};};
Zip make_zip(std::array<Entry,3> entries,bool compressed=false,bool descriptor=false,bool signature=true){
    Zip result;Bytes central;auto& out=result.wire;
    const auto flags=static_cast<std::uint16_t>(descriptor?8:0),method=static_cast<std::uint16_t>(compressed?8:0);
    for(const auto& entry:entries){
        const auto offset=static_cast<std::uint32_t>(out.size());
        const auto crc=static_cast<std::uint32_t>(crc32(0,entry.data.data(),static_cast<uInt>(entry.data.size())));
        const auto encoded=compressed?deflate_raw(entry.data):entry.data;
        const auto n=static_cast<std::uint32_t>(entry.data.size()),cn=static_cast<std::uint32_t>(encoded.size());
        const auto names=static_cast<std::uint16_t>(entry.name.size());
        put32(out,0x04034b50);put16(out,20);put16(out,flags);put16(out,method);put16(out,0);put16(out,0);
        put32(out,descriptor?0:crc);put32(out,descriptor?0:cn);put32(out,descriptor?0:n);
        put16(out,names);put16(out,0);append(out,bytes(entry.name));append(out,encoded);
        if(descriptor){
            if(!result.first_descriptor)result.first_descriptor=out.size();
            if(signature)put32(out,0x08074b50);
            put32(out,crc);put32(out,cn);put32(out,n);
        }
        put32(central,0x02014b50);put16(central,20);put16(central,20);put16(central,flags);put16(central,method);
        put16(central,0);put16(central,0);put32(central,crc);put32(central,cn);put32(central,n);
        put16(central,names);put16(central,0);put16(central,0);put16(central,0);put16(central,0);
        put32(central,0);put32(central,offset);append(central,bytes(entry.name));
    }
    result.directory=out.size();append(out,central);
    put32(out,0x06054b50);put16(out,0);put16(out,0);put16(out,3);put16(out,3);
    put32(out,static_cast<std::uint32_t>(central.size()));put32(out,static_cast<std::uint32_t>(result.directory));put16(out,0);
    return result;
}
std::array<Entry,3> entries(const V& m,const Bytes& first,const Bytes& second){
    return {{{"manifest.json",bytes(cd::json::serialize(m))},{"original.bin",first},{"verification.bin",second}}};
}
void scopes(){
    const auto p=profile();const auto scope=parse_profile(p);
    assert(scope.identity_hex=="A1B2"&&scope.tester==0xe80&&scope.start==256);
    assert(parse_manifest_scope(scope_json(scope))==scope);
    for(const auto& [key,value]:std::array<std::pair<std::string,V>,11>{{
        {"vin",str("INVALID")},{"gateway",str("123")},{"tester",str("1234")},{"identityDid",str("F190")},
        {"identityHex",str("0000")},{"identityHex",str("FFFf")},{"identityHex",str("ABC")},{"lengthBytes",V{true}},
        {"lengthBytes",number(0)},{"blockSize",number(257)},{"region",str("unknown")}
    }}){
        auto bad=p.object();bad[key]=value;rejects([&]{(void)parse_profile(V{bad});});
    }
    auto overflow=p.object();overflow["startAddress"]=str("FFFFFFFF");
    rejects([&]{(void)parse_profile(V{overflow});});
    for(const auto time:{"2026-11-24T12:00:00Z","2026-11-24T12:00:00.123456789Z","2024-02-29T23:59:59-05:30"})
        validate_timestamp(time);
    for(const auto time:{"2026-11-24","2026-11-24 12:00:00+00:00","2026-11-24T12:00:00",
        "2026-11-24T12:00:00+0000","2026-02-29T12:00:00Z","2026-01-01T24:00:00Z","2026-01-01T12:00:00+24:00",
        "2026-01-01T12:00:00.1234567890Z"})
        rejects([&]{validate_timestamp(time);});
}
void archives(){
    Temp tmp;const auto p=tmp.root/"profile.json",a=tmp.root/"backup.zip";
    const auto config=profile();save_json(p,config);const auto scope=load_scope(p);
    const auto data=bytes("ABCD");const auto m=manifest(scope,data);
    const auto valid=make_zip(entries(m,data,data));
    raw(a,valid.wire);
    auto result=verify_archive(a,p);
    assert(result.at("archive_integrity_verified").boolean()&&!result.at("physical_read_verified").boolean()&&!result.at("write_authorized").boolean());
    assert(result.at("sha256").string()==hash(data));
    const auto invalid=[&](const Bytes& wire){raw(a,wire);rejects([&]{(void)verify_archive(a,p);});};
    invalid(make_zip(entries(m,data,bytes("ABCE"))).wire);
    auto cut=valid.wire;cut.resize(valid.directory);invalid(cut);
    cut=valid.wire;cut.pop_back();invalid(cut);
    cut=valid.wire;cut.push_back('x');invalid(cut);
    for(const unsigned offset:{16u,24u,34u,42u}){
        auto broken=valid.wire;broken[valid.directory+offset]^=1;invalid(broken);
    }
    for(const unsigned offset:{8u,14u,18u,22u,30u}){
        auto broken=valid.wire;broken[offset]^=1;invalid(broken);
    }
    for(bool signature:{false,true}){
        const auto zipped=make_zip(entries(m,data,data),true,true,signature);
        raw(a,zipped.wire);assert(verify_archive(a,p).at("archive_integrity_verified").boolean());
        auto broken=zipped.wire;broken[zipped.first_descriptor+(signature?4:0)]^=1;invalid(broken);
    }
    auto duplicate=entries(m,data,data);duplicate[2].name="original.bin";invalid(make_zip(duplicate).wire);
    auto changed=m.object();changed["capturedAtUtc"]=str("2026-11-24T12:00:00");
    invalid(make_zip(entries(V{changed},data,data)).wire);
    changed=m.object();changed["sha256"]=str(std::string(64,'F'));invalid(make_zip(entries(V{changed},data,data)).wire);
    raw(a,valid.wire);
    auto other=config.object();other["ecu"]=str("1236");save_json(p,V{other});
    rejects([&]{(void)verify_archive(a,p);});
}
void publication(){
    Temp tmp;const auto p=tmp.root/"profile.json",a=tmp.root/"backup.zip";
    const auto config=profile();save_json(p,config);const auto scope=load_scope(p);
    const auto data=bytes("ABCD");
    const auto result=save_capture(a,p,scope,data,data);
    assert(result.at("action").string()=="capture-doip"&&result.at("independent_reads_equal").boolean());
    assert(!result.at("physical_read_verified").boolean()&&!result.at("write_authorized").boolean());
    assert(verify_archive(a,p).at("sha256").string()==hash(data));
    cd::evidenceio::Snapshot before{},after{};
    assert(cd::evidenceio::read_snapshot(a.c_str(),1024*1024,before));
    rejects([&]{save_capture(a,p,scope,data,data);});
    assert(cd::evidenceio::read_snapshot(a.c_str(),1024*1024,after)&&cd::evidenceio::same_snapshot(before,after));
    const auto invalid=tmp.root/"invalid.zip";
    rejects([&]{save_capture(invalid,p,scope,data,bytes("ABCE"));});
    rejects([&]{save_capture(invalid,p,scope,bytes("ABC"),bytes("ABC"));});
    rejects([&]{save_capture(invalid,p,scope,data,data,[]{return false;});});
    assert(!std::filesystem::exists(invalid));
    const auto linked=tmp.root/"linked.zip";
    std::filesystem::create_symlink(a,linked);
    rejects([&]{save_capture(linked,p,scope,data,data);});
    auto changed=config.object();changed["ecu"]=str("1236");save_json(p,V{changed});
    rejects([&]{save_capture(invalid,p,scope,data,data);});
    assert(!std::filesystem::exists(invalid));
    for(const auto& entry:std::filesystem::directory_iterator(tmp.root))
        assert(!entry.path().filename().string().starts_with(".doip-"));
}
void chunked_and_reverse(){
    Temp tmp;const auto p=tmp.root/"profile.json",a=tmp.root/"backup.zip";
    Bytes image(256*513+1);for(std::size_t i=0;i<image.size();++i)image[i]=static_cast<std::uint8_t>(i%256);
    image.back()='Z';save_json(p,profile(static_cast<unsigned>(image.size())));
    const auto m=manifest(load_scope(p),image,"2026-11-24T12:00:00.123456789Z");
    auto files=entries(m,image,image);std::rotate(files.begin(),files.begin()+2,files.end());
    for(const bool compressed:{false,true}){
        raw(a,make_zip(files,compressed).wire);assert(verify_archive(a,p).at("sha256").string()==hash(image));
    }
    files.front().data.back()='Y';raw(a,make_zip(files,true).wire);
    rejects([&]{(void)verify_archive(a,p);});
}
std::string load(const std::filesystem::path& file){
    std::ifstream in(file,std::ios::binary);assert(in);
    return {std::istreambuf_iterator<char>(in),std::istreambuf_iterator<char>()};
}
void cli_publication(const char* binary){
    namespace fs=std::filesystem;
    Temp t;
    const auto profile_path=t.root/"profile.json",archive=t.root/"input.zip",output=t.root/"proof.json";
    const auto bad=t.root/"bad.zip",rejected=t.root/"must-not-exist.json",console=t.root/"stdout";
    const auto image=bytes("ABCD");save_json(profile_path,profile());
    const auto m=manifest(load_scope(profile_path),image);
    raw(archive,make_zip(entries(m,image,image),true,true).wire);
    raw(bad,make_zip(entries(m,image,bytes("ABCE")),true,true).wire);
    const auto initial_archive=load(archive),initial_profile=load(profile_path);
    const auto invoke=[&](const fs::path& input,const fs::path* dest){
        const auto child=fork();assert(child>=0);
        if(child==0){
            const auto fd=open(console.c_str(),O_WRONLY|O_CREAT|O_TRUNC,0600);
            const auto sink=open("/dev/null",O_WRONLY);
            if(fd<0||sink<0||dup2(fd,STDOUT_FILENO)<0||dup2(sink,STDERR_FILENO)<0)_exit(126);
            close(fd);close(sink);
            if(dest)execl(binary,binary,"verify-doip","--archive",input.c_str(),"--profile",profile_path.c_str(),
                "--output",dest->c_str(),static_cast<char*>(nullptr));
            else execl(binary,binary,"verify-doip","--archive",input.c_str(),"--profile",profile_path.c_str(),
                static_cast<char*>(nullptr));
            _exit(127);
        }
        int status=0;assert(waitpid(child,&status,0)==child&&WIFEXITED(status));
        return WEXITSTATUS(status);
    };
    assert(invoke(archive,nullptr)==0);
    const auto historical=load(console);
    assert(invoke(archive,&output)==0&&load(output)==historical&&load(console)==historical);
    const auto proof=cd::json::parse(historical);
    assert(proof.at("archive_integrity_verified").boolean()&&!proof.at("physical_read_verified").boolean());
    assert(!proof.at("write_authorized").boolean());
    assert(invoke(archive,&output)==2&&load(output)==historical);
    assert(invoke(archive,&archive)==2&&invoke(archive,&profile_path)==2);
    const auto link=t.root/"output-link.json";fs::create_symlink(output,link);
    assert(invoke(archive,&link)==2&&fs::is_symlink(link)&&load(output)==historical);
    assert(invoke(bad,&rejected)==2&&!fs::exists(rejected)&&load(console).empty());
    assert(invoke(t.root/"missing.zip",&rejected)==2&&!fs::exists(rejected));
    assert(load(archive)==initial_archive&&load(profile_path)==initial_profile);
}
}
int main(int argc,char** argv){
    assert(argc<=2);
    scopes();archives();publication();chunked_and_reverse();
    if(argc==2)cli_publication(argv[1]);
}
