#include "linux_release_catalog.hpp"
#include <curl/curl.h>
#include <cstdio>
#include <openssl/evp.h>
#include <array>
#include "native_evidence_io.hpp"
#include <memory>
#include <stdexcept>
namespace cd::updates {
namespace {
constexpr std::size_t maximum=8*1024*1024;
struct Buffer { std::string data; std::size_t limit=maximum; };
std::size_t append(char* ptr,std::size_t size,std::size_t count,void* context) noexcept{
    auto& buffer=static_cast<Buffer*>(context)->data;
    const auto limit=static_cast<Buffer*>(context)->limit;
    if(size==0||count>limit/size||size*count>limit-buffer.size())return 0;
    try{buffer.append(ptr,size*count);return size*count;}catch(...){return 0;}
}
struct CurlGlobal{
    CurlGlobal(){if(curl_global_init(CURL_GLOBAL_DEFAULT)!=CURLE_OK)throw std::runtime_error("HTTPS initialization failed");}
    ~CurlGlobal(){curl_global_cleanup();}
};
std::string fetch_bytes(const std::string& url,std::size_t limit,bool redirects){
    CurlGlobal global;
    std::unique_ptr<CURL,decltype(&curl_easy_cleanup)> curl(curl_easy_init(),&curl_easy_cleanup);
    if(!curl)throw std::runtime_error("HTTPS initialization failed");
    Buffer buffer;
    buffer.limit=limit;
    const auto set=[&](auto option,auto value){if(curl_easy_setopt(curl.get(),option,value)!=CURLE_OK)throw std::runtime_error("HTTPS configuration failed");};
    set(CURLOPT_URL,url.c_str());
    set(CURLOPT_USERAGENT,"CamaroDiag-Linux-Updater");
    set(CURLOPT_PROTOCOLS_STR,"https");
    set(CURLOPT_FOLLOWLOCATION,redirects?1L:0L);
    set(CURLOPT_REDIR_PROTOCOLS_STR,"https");
    set(CURLOPT_MAXREDIRS,3L);
    set(CURLOPT_SSL_VERIFYPEER,1L);
    set(CURLOPT_SSL_VERIFYHOST,2L);
    set(CURLOPT_CONNECTTIMEOUT,10L);
    set(CURLOPT_TIMEOUT,redirects?300L:30L);
    set(CURLOPT_NOSIGNAL,1L);
    set(CURLOPT_WRITEFUNCTION,&append);
    set(CURLOPT_WRITEDATA,&buffer);
    if(curl_easy_perform(curl.get())!=CURLE_OK)throw std::runtime_error("Release catalogue request failed");
    long status=0;
    if(curl_easy_getinfo(curl.get(),CURLINFO_RESPONSE_CODE,&status)!=CURLE_OK||status!=200)
        throw std::runtime_error("Release catalogue HTTP error");
    return std::move(buffer.data);
}
json::Value fetch(){
    return json::parse_report(fetch_bytes("https://api.github.com/repos/Hellorheaven/CamaroDiag/releases?per_page=100",maximum,false),maximum);
}
}
VerifiedConnectorImage download_connector_image(){
    constexpr std::size_t limit=1024*1024;
    const auto catalogue=json::parse_report(fetch_bytes(
        "https://api.github.com/repos/Hellorheaven/CamaroDiag/releases?per_page=20",limit,false),limit);
    const auto candidate=select_connector_image(catalogue);
    if(!candidate)throw std::runtime_error("Official connector binary unavailable");
    auto bytes=fetch_bytes(candidate->url,static_cast<std::size_t>(candidate->size),true);
    const auto raw=std::span<const unsigned char>(reinterpret_cast<const unsigned char*>(bytes.data()),bytes.size());
    char digest[65]{};
    if(bytes.size()!=candidate->size||!evidenceio::sha256(raw,digest)||candidate->sha256!=digest)
        throw std::runtime_error("Firmware length or SHA-256 mismatch");
    return {std::move(bytes),candidate->sha256};
}
int check_cli(int argc,char** argv){
    try{
        const bool download=std::string_view(argv[1])=="--download-update";
        if(argc!=(download?7:5)||std::string_view(argv[2])!="release")throw std::invalid_argument("Usage: --check-updates release INSTALLED_VERSION cli|desktop; --download-update release INSTALLED_VERSION cli|desktop EXPECTED_VERSION NEW.deb");
        const auto current=parse_version(argv[3]);
        const auto product=std::string_view(argv[4]);
        if(product!="cli"&&product!="desktop")throw std::invalid_argument("Invalid Linux package product");
        const auto arch=native_architecture();
        const auto candidate=select_release(fetch(),current,product=="desktop"?Product::desktop:Product::cli,arch);
        if(!candidate){if(download)throw std::runtime_error("No compatible release");std::puts("{\"status\":\"no_compatible_release\"}");return 0;}
        const auto& c=*candidate;
        if(download){
            if(parse_version(argv[5])!=c.version)throw std::runtime_error("Release selection changed; confirm the new version");
            const auto bytes=fetch_bytes(c.url,static_cast<std::size_t>(c.size),true);
            const auto raw=std::span<const unsigned char>(reinterpret_cast<const unsigned char*>(bytes.data()),bytes.size());
            char digest[65]{};
            if(bytes.size()!=c.size||!bytes.starts_with("!<arch>\n")||
               !evidenceio::sha256(raw,digest)||c.sha256!=digest)throw std::runtime_error("Package length, format or SHA-256 mismatch");
            if(!evidenceio::create_new(argv[6],raw))throw std::runtime_error("Cannot persist verified package without overwrite");
            std::puts("{\"status\":\"download_verified\",\"installed\":false}");
            return 0;
        }
        const auto result=std::string("{\"status\":\"available\",\"version\":")+json::quote(version_string(c.version))+
            ",\"architecture\":"+json::quote(arch)+",\"name\":"+json::quote(c.name)+",\"url\":"+json::quote(c.url)+
            ",\"sha256\":"+json::quote(c.sha256)+",\"size\":"+std::to_string(c.size)+"}";
        std::puts(result.c_str());return 0;
    }catch(const std::exception& e){std::fprintf(stderr,"CamaroDiag updates: %s\n",e.what());return 2;}
}
}
