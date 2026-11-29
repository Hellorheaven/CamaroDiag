#include "linux_release_catalog.hpp"
#include <curl/curl.h>
#include <cstdio>
#include <memory>
#include <stdexcept>
namespace cd::updates {
namespace {
constexpr std::size_t maximum=8*1024*1024;
struct Buffer { std::string data; };
std::size_t append(char* ptr,std::size_t size,std::size_t count,void* context) noexcept{
    auto& buffer=static_cast<Buffer*>(context)->data;
    if(size==0||count>maximum/size||size*count>maximum-buffer.size())return 0;
    try{buffer.append(ptr,size*count);return size*count;}catch(...){return 0;}
}
struct CurlGlobal{
    CurlGlobal(){if(curl_global_init(CURL_GLOBAL_DEFAULT)!=CURLE_OK)throw std::runtime_error("HTTPS initialization failed");}
    ~CurlGlobal(){curl_global_cleanup();}
};
json::Value fetch(){
    CurlGlobal global;
    std::unique_ptr<CURL,decltype(&curl_easy_cleanup)> curl(curl_easy_init(),&curl_easy_cleanup);
    if(!curl)throw std::runtime_error("HTTPS initialization failed");
    Buffer buffer;
    const auto set=[&](auto option,auto value){if(curl_easy_setopt(curl.get(),option,value)!=CURLE_OK)throw std::runtime_error("HTTPS configuration failed");};
    set(CURLOPT_URL,"https://api.github.com/repos/Hellorheaven/CamaroDiag/releases?per_page=100");
    set(CURLOPT_USERAGENT,"CamaroDiag-Linux-Updater");
    set(CURLOPT_PROTOCOLS_STR,"https");
    set(CURLOPT_FOLLOWLOCATION,0L);
    set(CURLOPT_SSL_VERIFYPEER,1L);
    set(CURLOPT_SSL_VERIFYHOST,2L);
    set(CURLOPT_CONNECTTIMEOUT,10L);
    set(CURLOPT_TIMEOUT,30L);
    set(CURLOPT_NOSIGNAL,1L);
    set(CURLOPT_WRITEFUNCTION,&append);
    set(CURLOPT_WRITEDATA,&buffer);
    if(curl_easy_perform(curl.get())!=CURLE_OK)throw std::runtime_error("Release catalogue request failed");
    long status=0;
    if(curl_easy_getinfo(curl.get(),CURLINFO_RESPONSE_CODE,&status)!=CURLE_OK||status!=200)
        throw std::runtime_error("Release catalogue HTTP error");
    return json::parse_report(buffer.data,maximum);
}
}
int check_cli(int argc,char** argv){
    try{
        if(argc!=5||std::string_view(argv[2])!="release")throw std::invalid_argument("Usage: --check-updates release INSTALLED_VERSION cli|desktop (Debug requires a protected owner service)");
        const auto current=parse_version(argv[3]);
        const auto product=std::string_view(argv[4]);
        if(product!="cli"&&product!="desktop")throw std::invalid_argument("Invalid Linux package product");
        const auto arch=native_architecture();
        const auto candidate=select_release(fetch(),current,product=="desktop"?Product::desktop:Product::cli,arch);
        if(!candidate){std::puts("{\"status\":\"no_compatible_release\"}");return 0;}
        const auto& c=*candidate;
        const auto result=std::string("{\"status\":\"available\",\"version\":")+json::quote(version_string(c.version))+
            ",\"architecture\":"+json::quote(arch)+",\"name\":"+json::quote(c.name)+",\"url\":"+json::quote(c.url)+
            ",\"sha256\":"+json::quote(c.sha256)+",\"size\":"+std::to_string(c.size)+"}";
        std::puts(result.c_str());return 0;
    }catch(const std::exception& e){std::fprintf(stderr,"CamaroDiag updates: %s\n",e.what());return 2;}
}
}
