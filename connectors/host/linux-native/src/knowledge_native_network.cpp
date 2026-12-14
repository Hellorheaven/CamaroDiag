#include "knowledge_native.hpp"
#include "native_json.hpp"
#include <curl/curl.h>
#include <openssl/crypto.h>
#include <algorithm>
#include <memory>
#include <stdexcept>
namespace cd::knowledge {
namespace {
struct Buffer { std::string bytes; std::size_t limit; };
std::size_t append(char* p,std::size_t size,std::size_t count,void* context) noexcept{
    auto& buffer=*static_cast<Buffer*>(context);
    if(!size||count>buffer.limit/size||size*count>buffer.limit-buffer.bytes.size())return 0;
    try{buffer.bytes.append(p,size*count);return size*count;}catch(...){return 0;}
}
std::string get(const std::string& url,std::size_t limit){
    struct Global {
        Global(){if(curl_global_init(CURL_GLOBAL_DEFAULT)!=CURLE_OK)throw std::runtime_error("HTTPS initialization failed");}
        ~Global(){curl_global_cleanup();}
    } global;
    std::unique_ptr<CURL,decltype(&curl_easy_cleanup)> curl(curl_easy_init(),curl_easy_cleanup);
    if(!curl)throw std::runtime_error("HTTPS initialization failed");
    Buffer buffer{{},limit};
    const auto set=[&](auto option,auto value){if(curl_easy_setopt(curl.get(),option,value)!=CURLE_OK)throw std::runtime_error("HTTPS configuration failed");};
    set(CURLOPT_URL,url.c_str());set(CURLOPT_PROTOCOLS_STR,"https");
    set(CURLOPT_USERAGENT,"CamaroDiag-Knowledge");set(CURLOPT_FOLLOWLOCATION,0L);
    set(CURLOPT_CONNECTTIMEOUT,10L);set(CURLOPT_TIMEOUT,20L);set(CURLOPT_NOSIGNAL,1L);
    set(CURLOPT_SSL_VERIFYPEER,1L);set(CURLOPT_SSL_VERIFYHOST,2L);
    set(CURLOPT_WRITEFUNCTION,&append);set(CURLOPT_WRITEDATA,&buffer);
    if(curl_easy_perform(curl.get())!=CURLE_OK)throw std::runtime_error("Knowledge GitHub request failed");
    long status=0;
    if(curl_easy_getinfo(curl.get(),CURLINFO_RESPONSE_CODE,&status)!=CURLE_OK||status!=200||buffer.bytes.empty())
        throw std::runtime_error("Knowledge GitHub response unavailable");
    return std::move(buffer.bytes);
}
bool commit_id(std::string_view s){return s.size()==40&&std::all_of(s.begin(),s.end(),[](char c){return (c>='0'&&c<='9')||(c>='a'&&c<='f');});}
std::pair<Head,std::string> get_head(){
    const auto ref=json::parse(get("https://api.github.com/repos/Hellorheaven/CamaroDiag-Knowledge/git/ref/heads/main",65536),65536);
    const auto& object=ref.at("object");const auto& commit=object.at("sha").string();
    if(object.at("type").string()!="commit"||!commit_id(commit))throw std::invalid_argument("Invalid Knowledge Git commit");
    const auto root="https://raw.githubusercontent.com/Hellorheaven/CamaroDiag-Knowledge/"+commit+"/";
    const auto manifest=get(root+"manifest.json",65536),signature=get(root+"manifest.sig",256);
    return {verify_manifest(manifest,signature),root};
}
}
Head read_public_head(){return get_head().first;}
CorpusInfo inspect_public_corpus(){
    const auto [head,root]=get_head();
    auto key=open_build_key(head.key_id);
    struct Wipe{std::vector<unsigned char>& b;~Wipe(){if(!b.empty())OPENSSL_cleanse(b.data(),b.size());}} wipe_key{key};
    const auto artifact=get(root+"knowledge.enc",static_cast<std::size_t>(head.artifact_size));
    auto plain=open_corpus(head,{reinterpret_cast<const unsigned char*>(artifact.data()),artifact.size()},key);Wipe wipe_plain{plain};
    const auto corpus=json::parse_report({reinterpret_cast<const char*>(plain.data()),plain.size()},32u*1024u*1024u);
    const auto& entries=corpus.at("entries").array();const auto& sources=corpus.at("sources").array();
    if(entries.empty()||entries.size()>10000||sources.empty()||sources.size()>5000)throw std::invalid_argument("Invalid corpus counts");
    return {head.sequence,head.revision,entries.size(),sources.size()};
}
}
