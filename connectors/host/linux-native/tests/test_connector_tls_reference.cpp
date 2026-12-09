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
#include <signal.h>
#include <sys/time.h>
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
    struct FileCloser {
        void operator()(FILE* stream) const noexcept {
            if(stream)(void)fclose(stream);
        }
    };
    using File=std::unique_ptr<FILE,FileCloser>;
    File input(fopen(crt(who).c_str(),"rb"));assert(input);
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
// Independent raw TLS client for malformed peer configurations. A TLS 1.3
// client can believe its handshake succeeded before the server has checked
// its certificate; only admission by the native server counts as success.
void bad_peer(bool certificate,int version,std::string_view offered){
    auto s=server();
    const auto fd=pair();
    auto peer=std::async(std::launch::async,[&]{
        try{
            const std::array<std::string,1> registry{pin("host")};
            auto session=Session::accept(s,fd[0],2500,registry);
            return true;
        }catch(const std::exception&){return false;}
    });
    using RawContext=std::unique_ptr<SSL_CTX,decltype(&SSL_CTX_free)>;
    RawContext context(SSL_CTX_new(TLS_client_method()),SSL_CTX_free);
    assert(context);
    assert(SSL_CTX_set_min_proto_version(context.get(),version)==1&&SSL_CTX_set_max_proto_version(context.get(),version)==1);
    SSL_CTX_set_verify(context.get(),SSL_VERIFY_PEER,nullptr);
    assert(SSL_CTX_load_verify_locations(context.get(),crt("device-ca").c_str(),nullptr)==1);
    if(certificate){
        assert(SSL_CTX_use_certificate_chain_file(context.get(),crt("host").c_str())==1);
        assert(SSL_CTX_use_PrivateKey_file(context.get(),key("host").c_str(),SSL_FILETYPE_PEM)==1);
    }
    if(!offered.empty()){
        std::vector<unsigned char> wire{static_cast<unsigned char>(offered.size())};
        wire.insert(wire.end(),offered.begin(),offered.end());
        assert(SSL_CTX_set_alpn_protos(context.get(),wire.data(),static_cast<unsigned>(wire.size()))==0);
    }
    timeval timeout{3,0};
    assert(setsockopt(fd[1],SOL_SOCKET,SO_RCVTIMEO,&timeout,sizeof(timeout))==0);
    assert(setsockopt(fd[1],SOL_SOCKET,SO_SNDTIMEO,&timeout,sizeof(timeout))==0);
    using RawSession=std::unique_ptr<SSL,decltype(&SSL_free)>;
    {
        RawSession tls(SSL_new(context.get()),SSL_free);
        assert(tls&&SSL_set_fd(tls.get(),fd[1])==1&&SSL_set1_host(tls.get(),"connector")==1);
        (void)SSL_connect(tls.get());
    }
    close(fd[1]);
    assert(peer.wait_for(std::chrono::seconds(4))==std::future_status::ready);
    assert(!peer.get());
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
    // Raw negative-test peers are outside the native guarded socket API.
    signal(SIGPIPE,SIG_IGN);
    const auto host=pin("host"),second=pin("second-host"),device=pin("connector");
    exchange("host","connector",{host},device,true);
    exchange("host","wrong",{host},device,false);
    exchange("foreign","connector",{host},device,false);
    exchange("second-host","connector",{host},device,false);
    exchange("second-host","connector",{second},device,true);
    exchange("host","connector",{host,second},device,true);
    exchange("host","connector",{second},device,false);
    exchange("host","connector",{host},std::string(64,'0'),false);
    bad_peer(false,TLS1_3_VERSION,"camarodiag-discovery/1");
    bad_peer(true,TLS1_3_VERSION,"other/1");
    bad_peer(true,TLS1_3_VERSION,"");
    bad_peer(true,TLS1_2_VERSION,"camarodiag-discovery/1");
    validation();
}
