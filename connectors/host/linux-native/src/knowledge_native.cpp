#include "knowledge_native.hpp"
#include "native_json.hpp"
#include <openssl/crypto.h>
#include <openssl/evp.h>
#include <openssl/pem.h>
#include <zstd.h>
#include <algorithm>
#include <array>
#include <cstdio>
#include <fstream>
#include <memory>
#include <stdexcept>
#include <charconv>
#if __has_include("knowledge_build_key.generated.hpp")
#include "knowledge_build_key.generated.hpp"
#else
namespace cd::knowledge::build_key {
inline constexpr std::string_view id="", wrap="", envelope="";
}
#endif
namespace cd::knowledge {
namespace {
constexpr std::size_t max_file=64u*1024u*1024u,max_cipher=16u*1024u*1024u,max_plain=32u*1024u*1024u;
constexpr std::string_view public_key="MCowBQYDK2VwAyEA0aSwn2Hi2ukB2kWvivAzP/aBSLsROzbcwtYZEzuTOwY=";
using Bytes=std::vector<unsigned char>;
[[noreturn]] void invalid(){throw std::invalid_argument("Invalid Knowledge data or build key");}
void require(bool ok){if(!ok)invalid();}
bool hex(std::string_view s,std::size_t n){return s.size()==n&&std::all_of(s.begin(),s.end(),[](char c){return (c>='0'&&c<='9')||(c>='a'&&c<='f');});}
bool token(std::string_view s){return !s.empty()&&std::all_of(s.begin(),s.end(),[](char c){
    return (c>='a'&&c<='z')||(c>='A'&&c<='Z')||(c>='0'&&c<='9')||std::string_view("_.:+/=-").find(c)!=std::string_view::npos;
});}
std::span<const unsigned char> bytes(std::string_view s){return {reinterpret_cast<const unsigned char*>(s.data()),s.size()};}
struct Wipe { Bytes& data; ~Wipe(){if(!data.empty())OPENSSL_cleanse(data.data(),data.size());} };
Bytes b64(std::string_view s,std::size_t n){
    require(s.size()==4*((n+2)/3));
    Bytes out(s.size()/4*3);Wipe wipe{out};
    auto count=EVP_DecodeBlock(out.data(),reinterpret_cast<const unsigned char*>(s.data()),static_cast<int>(s.size()));
    require(count>=0&&static_cast<std::size_t>(count)==out.size());
    std::string check(s.size()+1,'\0');
    require(EVP_EncodeBlock(reinterpret_cast<unsigned char*>(check.data()),out.data(),static_cast<int>(n))==static_cast<int>(s.size()));
    require(std::string_view(check.data(),s.size())==s);
    return Bytes(out.begin(),out.begin()+static_cast<std::ptrdiff_t>(n));
}
std::string sha(std::span<const unsigned char> data){
    std::array<unsigned char,32> digest{};unsigned int len=0;
    require(EVP_Digest(data.data(),data.size(),digest.data(),&len,EVP_sha256(),nullptr)==1&&len==digest.size());
    constexpr char alphabet[]="0123456789abcdef";std::string out;out.reserve(64);
    for(const auto b:digest){out+=alphabet[b>>4];out+=alphabet[b&15];}return out;
}
Bytes decrypt(std::span<const unsigned char> key,std::span<const unsigned char> nonce,
    std::span<const unsigned char> cipher,std::span<const unsigned char> tag,std::string_view aad){
    require(key.size()==32&&nonce.size()==12&&tag.size()==16&&cipher.size()<=max_cipher&&aad.size()<=65536);
    std::unique_ptr<EVP_CIPHER_CTX,decltype(&EVP_CIPHER_CTX_free)> ctx(EVP_CIPHER_CTX_new(),EVP_CIPHER_CTX_free);
    require(bool(ctx));int n=0,tail=0;
    Bytes out(cipher.size()+16);Wipe wipe{out};
    require(EVP_DecryptInit_ex(ctx.get(),EVP_aes_256_gcm(),nullptr,key.data(),nonce.data())==1);
    require(EVP_DecryptUpdate(ctx.get(),nullptr,&n,bytes(aad).data(),static_cast<int>(aad.size()))==1);
    require(EVP_DecryptUpdate(ctx.get(),out.data(),&n,cipher.data(),static_cast<int>(cipher.size()))==1);
    require(EVP_CIPHER_CTX_ctrl(ctx.get(),EVP_CTRL_GCM_SET_TAG,16,const_cast<unsigned char*>(tag.data()))==1);
    require(EVP_DecryptFinal_ex(ctx.get(),out.data()+n,&tail)==1);
    require(n>=0&&tail>=0&&static_cast<std::size_t>(n+tail)==cipher.size());
    return Bytes(out.begin(),out.begin()+n+tail);
}
Bytes read_file(std::string_view path,std::size_t limit){
    std::ifstream input(std::string(path),std::ios::binary|std::ios::ate);
    if(!input)throw std::runtime_error("Cannot open local file");
    auto size=input.tellg();require(size>0&&static_cast<std::uint64_t>(size)<=limit);
    Bytes buffer(static_cast<std::size_t>(size));Wipe wipe{buffer};
    input.seekg(0);
    require(bool(input.read(reinterpret_cast<char*>(buffer.data()),size)));
    require(input.peek()==std::char_traits<char>::eof()&&!input.bad());
    return Bytes(buffer);
}
std::uint64_t integer(const json::Value& v,std::string_view field,std::uint64_t max){
    const auto n=v.at(field).unsigned_integer();require(n>0&&n<=max);return n;
}
}
Comparison compare(std::span<const unsigned char> a,std::span<const unsigned char> b){
    Comparison r;r.reference_size=a.size();r.candidate_size=b.size();r.compared=std::min(a.size(),b.size());
    r.reference_only=a.size()-r.compared;r.candidate_only=b.size()-r.compared;
    bool previous=false;
    for(std::size_t i=0;i<r.compared;++i){const bool changed=a[i]!=b[i];if(changed){++r.changed;if(!previous)++r.changed_ranges;}previous=changed;}
    return r;
}
Comparison compare_files(std::string_view a,std::string_view b){
    auto first=read_file(a,max_file);Wipe wipe_first{first};auto second=read_file(b,max_file);Wipe wipe_second{second};
    return compare(first,second);
}
std::string comparison_json(const Comparison& r){
    return "{\"schema\":\"camarodiag-native-knowledge-comparison-v1\",\"referenceSize\":"+std::to_string(r.reference_size)+
        ",\"candidateSize\":"+std::to_string(r.candidate_size)+",\"compared\":"+std::to_string(r.compared)+
        ",\"changed\":"+std::to_string(r.changed)+",\"changedRanges\":"+std::to_string(r.changed_ranges)+
        ",\"referenceOnly\":"+std::to_string(r.reference_only)+",\"candidateOnly\":"+std::to_string(r.candidate_only)+
        ",\"equal\":"+(r.equal()?"true":"false")+",\"tableDefinitionsVerified\":false,\"executionAuthorized\":false}";
}
bool key_configured() noexcept{return build_key::id.size()==32;}
Bytes open_build_key(std::string_view expected,std::string_view id,std::string_view wrap,std::string_view envelope){
    require(hex(expected,32)&&expected==id);auto w=b64(wrap,32);Wipe wipe_wrap{w};
    auto s=b64(envelope,60);Wipe wipe_sealed{s};auto span=std::span<const unsigned char>(s);
    return decrypt(w,span.first(12),span.subspan(12,32),span.last(16),id);
}
Bytes open_build_key(std::string_view expected){return open_build_key(expected,build_key::id,build_key::wrap,build_key::envelope);}
Head verify_manifest(std::string_view manifest,std::string_view signature){
    require(!manifest.empty()&&manifest.size()<=65536);
    while(!signature.empty()&&(signature.back()=='\n'||signature.back()=='\r'))signature.remove_suffix(1);
    const auto sig=b64(signature,64),der=b64(public_key,44);const unsigned char* ptr=der.data();
    std::unique_ptr<EVP_PKEY,decltype(&EVP_PKEY_free)> pub(d2i_PUBKEY(nullptr,&ptr,static_cast<long>(der.size())),EVP_PKEY_free);
    std::unique_ptr<EVP_MD_CTX,decltype(&EVP_MD_CTX_free)> ctx(EVP_MD_CTX_new(),EVP_MD_CTX_free);
    require(bool(pub)&&bool(ctx)&&EVP_PKEY_id(pub.get())==EVP_PKEY_ED25519);
    require(EVP_DigestVerifyInit(ctx.get(),nullptr,nullptr,nullptr,pub.get())==1);
    require(EVP_DigestVerify(ctx.get(),sig.data(),sig.size(),bytes(manifest).data(),manifest.size())==1);
    auto m=json::parse(manifest,65536);const auto& artifact=m.at("artifact");
    require(m.at("schema").string()=="camarodiag-knowledge-encrypted-manifest-v1"&&m.at("corpus_schema").string()=="camarodiag-knowledge-seed-v1"&&
        m.at("signing_key_id").string()=="seed-01"&&m.at("compression").string()=="zstd"&&m.at("cipher").string()=="aes-256-gcm");
    Head h;h.sequence=integer(m,"sequence",9007199254740991ull);h.revision=integer(m,"corpus_revision",2147483647);
    h.compressed_size=integer(m,"compressed_size_bytes",max_cipher-16);h.plain_size=integer(m,"plaintext_size_bytes",max_plain);
    h.artifact_size=integer(artifact,"size_bytes",max_cipher);h.key_id=m.at("content_key_id").string();
    h.artifact_hash=artifact.at("sha256").string();h.manifest_hash=sha(bytes(manifest));
    require(artifact.at("name").string()=="knowledge.enc"&&h.artifact_size==h.compressed_size+16&&hex(h.key_id,32)&&hex(h.artifact_hash,64));
    h.nonce=b64(m.at("nonce").string(),12);
    constexpr std::array<std::string_view,13> fields{"schema","sequence","release_tag","published_at","signing_key_id","content_key_id","corpus_schema","corpus_revision","compression","cipher","nonce","plaintext_size_bytes","compressed_size_bytes"};
    h.aad="[";
    for(const auto f:fields){
        if(h.aad.size()>1)h.aad+=",";
        if(f=="sequence"||f=="corpus_revision"||f=="plaintext_size_bytes"||f=="compressed_size_bytes")
            h.aad+=std::to_string(m.at(f).unsigned_integer());
        else {const auto& value=m.at(f).string();require(token(value));h.aad+=json::quote(value);}
    }
    h.aad+="]";return h;
}
Bytes open_compressed(const Head& h,std::span<const unsigned char> artifact,std::span<const unsigned char> key){
    require(h.compressed_size>0&&h.compressed_size<=max_cipher-16&&h.artifact_size==h.compressed_size+16&&artifact.size()==h.artifact_size&&sha(artifact)==h.artifact_hash);
    return decrypt(key,h.nonce,artifact.first(h.compressed_size),artifact.last(16),h.aad);
}
Bytes open_corpus(const Head& h,std::span<const unsigned char> artifact,std::span<const unsigned char> key){
    require(h.plain_size>0&&h.plain_size<=max_plain);
    auto compressed=open_compressed(h,artifact,key);Wipe wipe_compressed{compressed};
    const auto frame_size=ZSTD_findFrameCompressedSize(compressed.data(),compressed.size());
    require(!ZSTD_isError(frame_size)&&frame_size==compressed.size());
    Bytes plain(static_cast<std::size_t>(h.plain_size));Wipe wipe_plain{plain};
    const auto size=ZSTD_decompress(plain.data(),plain.size(),compressed.data(),compressed.size());
    require(!ZSTD_isError(size)&&size==plain.size());
    const auto corpus=json::parse_report(std::string_view(reinterpret_cast<const char*>(plain.data()),plain.size()),max_plain);
    require(corpus.at("schema").string()=="camarodiag-knowledge-seed-v1"&&corpus.at("revision").unsigned_integer()==h.revision);
    return Bytes(plain);
}
int cli(int argc,char** argv){
    try{
        const std::string_view command=argv[1];
        if(command=="--knowledge-compare"&&argc==4&&std::string_view(argv[2]).size()>0&&std::string_view(argv[3]).size()>0&&argv[2][0]!='-'&&argv[3][0]!='-'){
            const auto report=comparison_json(compare_files(argv[2],argv[3]));std::puts(report.c_str());return 0;
        }
        if(command=="--knowledge-key-status"&&argc==2){if(key_configured()){auto key=open_build_key(build_key::id);Wipe wipe_key{key};}std::puts(key_configured()?"{\"configured\":true}":"{\"configured\":false}");return 0;}
        if(command=="--knowledge-head"&&argc==2){
            const auto h=read_public_head();
            std::printf("{\"schema\":\"camarodiag-knowledge-head-v1\",\"sequence\":%llu,\"revision\":%llu,\"signatureVerified\":true,\"corpusInstalled\":false}\n",
                static_cast<unsigned long long>(h.sequence),static_cast<unsigned long long>(h.revision));
            return 0;
        }
        if(command=="--knowledge-inspect"&&argc==2){
            const auto info=inspect_public_corpus();
            std::printf("{\"schema\":\"camarodiag-knowledge-inspection-v1\",\"sequence\":%llu,\"revision\":%llu,\"entries\":%llu,\"sources\":%llu,\"corpusDecoded\":true,\"corpusInstalled\":false}\n",
                static_cast<unsigned long long>(info.sequence),static_cast<unsigned long long>(info.revision),
                static_cast<unsigned long long>(info.entries),static_cast<unsigned long long>(info.sources));return 0;
        }
        if((command=="--knowledge-sync"||command=="--knowledge-status")&&argc==2){
            const auto info=command=="--knowledge-sync"?sync_cache():cache_status();
            std::printf("{\"schema\":\"camarodiag-knowledge-inspection-v1\",\"sequence\":%llu,\"revision\":%llu,\"entries\":%llu,\"sources\":%llu,\"corpusDecoded\":true,\"corpusInstalled\":true}\n",
                static_cast<unsigned long long>(info.sequence),static_cast<unsigned long long>(info.revision),
                static_cast<unsigned long long>(info.entries),static_cast<unsigned long long>(info.sources));return 0;
        }
        if(command=="--knowledge-query"&&argc>=3){
            const bool french=std::string_view(argv[argc-1])!="--en";
            const int end=argc-(french?0:1);
            VehicleScope vehicle;
            const VehicleScope* context=nullptr;
            if(end==8&&std::string_view(argv[3])=="--vehicle"){
                const std::string_view year=argv[6];
                const auto parsed=std::from_chars(year.data(),year.data()+year.size(),vehicle.year);
                require(parsed.ec==std::errc{}&&parsed.ptr==year.data()+year.size());
                vehicle.make=argv[4];vehicle.model=argv[5];vehicle.engine=std::string_view(argv[7])=="-"?"":argv[7];context=&vehicle;
            }else require(end==3);
            const auto result=query_cache(argv[2],french,context);std::puts(result.c_str());return 0;
        }
        throw std::invalid_argument("Usage: --knowledge-compare REFERENCE CANDIDATE | --knowledge-key-status | --knowledge-head | --knowledge-inspect | --knowledge-sync | --knowledge-status | --knowledge-query DTC [--vehicle MAKE MODEL YEAR ENGINE] [--en]");
    }catch(const std::exception&){std::fputs("Knowledge operation failed. Check local files or build configuration.\n",stderr);return 2;}
}
}
