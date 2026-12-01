#include "connector_tls_reference.hpp"
#include <openssl/pem.h>
#include <openssl/x509.h>
#include <array>
#include <cassert>
#include <cerrno>
#include <chrono>
#include <cstdio>
#include <fcntl.h>
#include <future>
#include <memory>
#include <stdexcept>
#include <sys/socket.h>
#include <unistd.h>
#include <vector>
using namespace cd::tls_reference;
namespace {
std::filesystem::path root;
std::filesystem::path crt(std::string_view name){return root/(std::string(name)+".crt");}
std::filesystem::path key(std::string_view name){return root/(std::string(name)+".key");}
Context server(){return Context::create(Role::server,crt("host-ca"),crt("connector"),key("connector"));}
Context client(std::string_view who="host"){return Context::create(Role::client,crt("device-ca"),crt(who),key(who));}
std::string pin(std::string_view who){
    using File=std::unique_ptr<FILE,decltype(&fclose)>;
    File input(fopen(crt(who).c_str(),"rb"),fclose);assert(input);
    using Cert=std::unique_ptr<X509,decltype(&X509_free)>;
    Cert certificate(PEM_read_X509(input.get(),nullptr,nullptr,nullptr),X509_free);assert(certificate);
    unsigned char hash[EVP_MAX_MD_SIZE]{};unsigned size=0;
    assert(X509_digest(certificate.get(),EVP_sha256(),hash,&size)==1&&size==32);
    constexpr char alphabet[]="0123456789abcdef";
    std::string hex;
    for(unsigned i=0;i<size;++i){hex+=alphabet[hash[i]>>4];hex+=alphabet[hash[i]&15];}
    return hex;
}
std::array<int,2> pair(){
    std::array<int,2> fd{};assert(socketpair(AF_UNIX,SOCK_STREAM|SOCK_CLOEXEC,0,fd.data())==0);return fd;
}
template<class F> void rejects(F operation){
    bool denied=false;try{operation();}catch(const std::exception&){denied=true;}assert(denied);
}
void exchange(std::string_view who,std::string_view identity,std::vector<std::string> registry,
    std::string device_pin,bool expected){
    auto s=server(),c=client(who);
    const auto fd=pair();
    auto peer=std::async(std::launch::async,[&]{
        try{
            auto session=Session::accept(s,fd[0],2500,registry);
            std::array<std::uint8_t,1> value{};
            if(session.read(value)!=1||value[0]!='P')return false;
            value[0]='Q';session.write(value);return true;
        }catch(const std::exception&){return false;}
    });
    bool success=false;
    try{
        auto session=Session::connect(c,fd[1],2500,identity,device_pin);
        std::array<std::uint8_t,1> value{'P'};session.write(value);
        success=session.read(value)==1&&value[0]=='Q';
    }catch(const std::exception&){}
    assert(peer.wait_for(std::chrono::seconds(4))==std::future_status::ready);
    assert(peer.get()==expected&&success==expected);
}
void validation(){
    auto c=client(),s=server();
    for(unsigned timeout:{0u,5001u,10000u}){
        auto fd=pair();
        rejects([&]{(void)Session::connect(c,fd[0],timeout,"connector",pin("connector"));});
        assert(fcntl(fd[0],F_GETFD)==-1&&errno==EBADF);close(fd[1]);
    }
    for(const auto& pins:std::vector<std::vector<std::string>>{{},{"wrong"},{std::string(64,'G')}}){
        auto fd=pair();
        rejects([&]{(void)Session::accept(s,fd[0],1000,pins);});
        assert(fcntl(fd[0],F_GETFD)==-1&&errno==EBADF);close(fd[1]);
    }
    auto fd=pair();
    rejects([&]{(void)Session::connect(c,fd[0],1000," ",pin("connector"));});
    assert(fcntl(fd[0],F_GETFD)==-1&&errno==EBADF);close(fd[1]);
    fd=pair();
    rejects([&]{(void)Session::connect(s,fd[0],1000,"connector",pin("connector"));});
    assert(fcntl(fd[0],F_GETFD)==-1&&errno==EBADF);close(fd[1]);
    fd=pair();
    close(fd[1]);
    rejects([&]{(void)Session::connect(c,fd[0],1000,"connector",pin("connector"));});
    assert(fcntl(fd[0],F_GETFD)==-1&&errno==EBADF);
    fd=pair();
    const auto start=std::chrono::steady_clock::now();
    rejects([&]{(void)Session::connect(c,fd[0],100,"connector",pin("connector"));});
    assert(std::chrono::steady_clock::now()-start<std::chrono::seconds(2));
    assert(fcntl(fd[0],F_GETFD)==-1&&errno==EBADF);close(fd[1]);
}
}
int main(int argc,char** argv){
    assert(argc==2);root=argv[1];
    const auto host=pin("host"),second=pin("second-host"),device=pin("connector");
    exchange("host","connector",{host},device,true);
    exchange("host","wrong",{host},device,false);
    exchange("foreign","connector",{host},device,false);
    exchange("second-host","connector",{host},device,false);
    exchange("second-host","connector",{second},device,true);
    exchange("host","connector",{host,second},device,true);
    exchange("host","connector",{second},device,false);
    exchange("host","connector",{host},std::string(64,'0'),false);
    validation();
}
