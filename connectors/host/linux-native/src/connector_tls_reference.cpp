#include "connector_tls_reference.hpp"
#include <openssl/crypto.h>
#include <openssl/err.h>
#include <openssl/x509v3.h>
#include <algorithm>
#include <array>
#include <arpa/inet.h>
#include <cerrno>
#include <chrono>
#include <cstring>
#include <fcntl.h>
#include <memory>
#include <poll.h>
#include <pthread.h>
#include <signal.h>
#include <stdexcept>
#include <sys/socket.h>
#include <unistd.h>
#include <utility>
namespace cd::tls_reference {
namespace {
constexpr std::string_view protocol="camarodiag-discovery/1";
constexpr std::array<unsigned char,23> alpn{22,'c','a','m','a','r','o','d','i','a','g','-','d','i','s','c','o','v','e','r','y','/','1'};
static_assert(alpn.size()==protocol.size()+1);
using Clock=std::chrono::steady_clock;
void require(bool ok,const char* why){if(!ok)throw std::invalid_argument(why);}
[[noreturn]] void failure(const char* why){
    const auto code=ERR_peek_last_error();
    char detail[256]{};
    if(code)ERR_error_string_n(code,detail,sizeof(detail));
    throw std::runtime_error(std::string(why)+(code?std::string(": ")+detail:std::string{}));
}
int password(char*,int,int,void*){return 0;} // no interactive secret prompt
int choose_alpn(SSL*,const unsigned char** out,unsigned char* outlen,const unsigned char* input,unsigned int count,void*){
    while(count){
        const auto n=*input++;--count;
        if(!n||n>count)return SSL_TLSEXT_ERR_ALERT_FATAL;
        if(n==protocol.size()&&!std::memcmp(input,protocol.data(),n)){
            *out=input;*outlen=n;return SSL_TLSEXT_ERR_OK;
        }
        input+=n;count-=n;
    }
    return SSL_TLSEXT_ERR_ALERT_FATAL;
}
bool valid_pin(std::string_view pin){
    return pin.size()==64&&std::all_of(pin.begin(),pin.end(),[](char c){return(c>='0'&&c<='9')||(c>='a'&&c<='f');});
}
std::string fingerprint(X509* peer){
    std::array<unsigned char,EVP_MAX_MD_SIZE> digest{};unsigned len=0;
    if(!peer||X509_digest(peer,EVP_sha256(),digest.data(),&len)!=1||len!=32)failure("Peer certificate SHA-256 failed");
    constexpr char alphabet[]="0123456789abcdef";
    std::string out;out.reserve(64);
    for(unsigned i=0;i<len;++i){out+=alphabet[digest[i]>>4];out+=alphabet[digest[i]&15];}
    return out;
}
// SSL's socket BIO can produce SIGPIPE on a peer disconnect. Contain that
// signal to the calling thread during native TLS I/O without changing the
// process-wide signal disposition or consuming an already pending signal.
class PipeGuard{
    sigset_t set_{},old_{};
    bool was_pending_{};
public:
    PipeGuard(){
        sigemptyset(&set_);sigaddset(&set_,SIGPIPE);
        if(pthread_sigmask(SIG_BLOCK,&set_,&old_)!=0)throw std::runtime_error("Cannot bound TLS socket signals");
        sigset_t pending{};
        if(sigpending(&pending)!=0){(void)pthread_sigmask(SIG_SETMASK,&old_,nullptr);throw std::runtime_error("Cannot inspect TLS socket signals");}
        was_pending_=sigismember(&pending,SIGPIPE)==1;
    }
    ~PipeGuard(){
        if(!was_pending_){
            timespec zero{};
            while(sigtimedwait(&set_,nullptr,&zero)<0&&errno==EINTR){}
        }
        (void)pthread_sigmask(SIG_SETMASK,&old_,nullptr);
    }
    PipeGuard(const PipeGuard&)=delete;
    PipeGuard& operator=(const PipeGuard&)=delete;
};
void bounded_socket(int fd){
    int type=0;socklen_t size=sizeof(type);
    require(fd>=0&&getsockopt(fd,SOL_SOCKET,SO_TYPE,&type,&size)==0&&type==SOCK_STREAM,
        "Connected stream socket required");
    sockaddr_storage peer{};size=sizeof(peer);
    require(getpeername(fd,reinterpret_cast<sockaddr*>(&peer),&size)==0,"Connected stream socket required");
    const auto flags=fcntl(fd,F_GETFL);
    const auto descriptors=fcntl(fd,F_GETFD);
    if(flags<0||descriptors<0||fcntl(fd,F_SETFL,flags|O_NONBLOCK)<0||fcntl(fd,F_SETFD,descriptors|FD_CLOEXEC)<0)
        throw std::runtime_error("Cannot configure bounded TLS socket");
}
void current(Clock::time_point deadline){
    if(Clock::now()>=deadline)throw std::runtime_error("TLS I/O deadline exceeded");
}
void wait_ready(int fd,int error,Clock::time_point deadline){
    if(error!=SSL_ERROR_WANT_READ&&error!=SSL_ERROR_WANT_WRITE)failure("TLS I/O rejected");
    for(;;){
        current(deadline);
        const auto left=std::chrono::ceil<std::chrono::milliseconds>(deadline-Clock::now()).count();
        if(left<=0)throw std::runtime_error("TLS I/O deadline exceeded");
        pollfd p{fd,static_cast<short>(error==SSL_ERROR_WANT_READ?POLLIN:POLLOUT),0};
        const auto ready=poll(&p,1,static_cast<int>(left));
        if(ready<0&&errno==EINTR)continue;
        if(ready<0)throw std::runtime_error("TLS socket poll failed");
        if(!ready)continue;
        if(p.revents&POLLNVAL)throw std::runtime_error("TLS socket retired");
        // On HUP/ERR allow SSL to consume a buffered alert or close_notify.
        if(p.revents&(p.events|POLLERR|POLLHUP))return;
    }
}
}
Context::Context(SSL_CTX* ctx,Role role):context_(ctx),role_(role){}
Context::~Context(){if(context_)SSL_CTX_free(context_);}
Context::Context(Context&& other)noexcept:context_(std::exchange(other.context_,nullptr)),role_(other.role_){}
Context Context::create(Role role,const std::filesystem::path& ca,const std::filesystem::path& cert,const std::filesystem::path& key){
    require(role==Role::client||role==Role::server,"Invalid TLS role");
    require(!ca.empty()&&!cert.empty()&&!key.empty(),"Explicit TLS trust anchor and identity required");
    require(ca.native().find('\0')==std::string::npos&&cert.native().find('\0')==std::string::npos&&
        key.native().find('\0')==std::string::npos,"Invalid TLS credential path");
    ERR_clear_error();
    Context out(SSL_CTX_new(role==Role::client?TLS_client_method():TLS_server_method()),role);
    auto* ctx=out.context_;
    if(!ctx||SSL_CTX_set_min_proto_version(ctx,TLS1_3_VERSION)!=1||
        SSL_CTX_set_max_proto_version(ctx,TLS1_3_VERSION)!=1)failure("TLS 1.3 required");
    SSL_CTX_set_verify(ctx,SSL_VERIFY_PEER|(role==Role::server?SSL_VERIFY_FAIL_IF_NO_PEER_CERT:0),nullptr);
    SSL_CTX_set_default_passwd_cb(ctx,password);
    SSL_CTX_set_options(ctx,SSL_OP_NO_COMPRESSION|SSL_OP_NO_TICKET);
    SSL_CTX_set_session_cache_mode(ctx,SSL_SESS_CACHE_OFF);
    if(SSL_CTX_set_max_early_data(ctx,0)!=1)failure("Cannot disable early application data");
    if(SSL_CTX_load_verify_locations(ctx,ca.c_str(),nullptr)!=1||
        SSL_CTX_use_certificate_chain_file(ctx,cert.c_str())!=1||
        SSL_CTX_use_PrivateKey_file(ctx,key.c_str(),SSL_FILETYPE_PEM)!=1||
        SSL_CTX_check_private_key(ctx)!=1)failure("Explicit TLS trust or endpoint certificate rejected");
    if(role==Role::server){
        if(SSL_CTX_set_num_tickets(ctx,0)!=1)failure("Cannot disable TLS session tickets");
        SSL_CTX_set_alpn_select_cb(ctx,choose_alpn,nullptr);
    }else if(SSL_CTX_set_alpn_protos(ctx,alpn.data(),alpn.size())!=0)failure("Cannot configure discovery ALPN");
    return out;
}
Session::Session(int fd,unsigned timeout):socket_(fd),timeout_ms_(timeout){}
Session::~Session(){if(tls_)SSL_free(tls_);if(socket_>=0)(void)close(socket_);}
Session::Session(Session&& other)noexcept:tls_(std::exchange(other.tls_,nullptr)),
    socket_(std::exchange(other.socket_,-1)),timeout_ms_(other.timeout_ms_){}
Session Session::establish(Context& context,int fd,unsigned timeout,std::string_view expected,std::span<const std::string> pins){
    Session out(fd,timeout);
    require(timeout>0&&timeout<=5000,"Bounded TLS handshake socket timeout (<=5s) required");
    require(context.context_,"Missing TLS context");
    require(!pins.empty()&&std::all_of(pins.begin(),pins.end(),valid_pin),"Provisioned SHA-256 certificate fingerprints required");
    const bool server=context.role_==Role::server;
    if(!server)require(expected.find_first_not_of(" \t\r\n")!=std::string_view::npos&&
        expected.find('\0')==std::string_view::npos&&expected.size()<=253,"Provisioned connector identity required");
    bounded_socket(fd);
    ERR_clear_error();
    out.tls_=SSL_new(context.context_);
    if(!out.tls_||SSL_set_fd(out.tls_,fd)!=1)failure("TLS socket admission failed");
    if(!server){
        const std::string name(expected);
        std::array<unsigned char,16> address{};
        const bool ip=inet_pton(AF_INET,name.c_str(),address.data())==1||inet_pton(AF_INET6,name.c_str(),address.data())==1;
        if(ip){
            if(X509_VERIFY_PARAM_set1_ip_asc(SSL_get0_param(out.tls_),name.c_str())!=1)failure("Invalid TLS peer IP identity");
        }else{
            if(SSL_set1_host(out.tls_,name.c_str())!=1||SSL_set_tlsext_host_name(out.tls_,name.c_str())!=1)
                failure("Invalid TLS peer DNS identity");
        }
        SSL_set_hostflags(out.tls_,X509_CHECK_FLAG_NO_PARTIAL_WILDCARDS);
        SSL_set_connect_state(out.tls_);
    }else SSL_set_accept_state(out.tls_);
    const auto deadline=Clock::now()+std::chrono::milliseconds(timeout);
    PipeGuard signals;
    for(;;){
        current(deadline);ERR_clear_error();
        const int result=SSL_do_handshake(out.tls_);
        if(result==1)break;
        const int error=SSL_get_error(out.tls_,result);
        wait_ready(fd,error,deadline);
    }
    current(deadline);
    const unsigned char* selected=nullptr;unsigned selected_len=0;
    SSL_get0_alpn_selected(out.tls_,&selected,&selected_len);
    if(SSL_version(out.tls_)!=TLS1_3_VERSION||SSL_get_verify_result(out.tls_)!=X509_V_OK||
        selected_len!=protocol.size()||!selected||std::memcmp(selected,protocol.data(),selected_len)||
        SSL_session_reused(out.tls_))failure("Unexpected TLS discovery session");
    using Certificate=std::unique_ptr<X509,decltype(&X509_free)>;
    Certificate peer(SSL_get1_peer_certificate(out.tls_),X509_free);
    const auto digest=fingerprint(peer.get());
    unsigned matched=0;
    for(const auto& pin:pins)matched|=CRYPTO_memcmp(pin.data(),digest.data(),digest.size())==0?1u:0u;
    if(!matched)failure("Peer not in local certificate registry");
    current(deadline);
    return out;
}
Session Session::connect(Context& ctx,int fd,unsigned timeout,std::string_view name,const std::string& pin){
    if(ctx.role_!=Role::client){if(fd>=0)(void)close(fd);throw std::invalid_argument("TLS client context required");}
    return establish(ctx,fd,timeout,name,{&pin,1});
}
Session Session::accept(Context& ctx,int fd,unsigned timeout,std::span<const std::string> pins){
    if(ctx.role_!=Role::server){if(fd>=0)(void)close(fd);throw std::invalid_argument("TLS server context required");}
    return establish(ctx,fd,timeout,{},pins);
}
std::size_t Session::read(std::span<std::uint8_t> data){
    if(!tls_)throw std::logic_error("TLS discovery session closed");
    if(data.empty())return 0;
    const auto deadline=Clock::now()+std::chrono::milliseconds(timeout_ms_);
    PipeGuard signals;
    try{
        for(;;){
            current(deadline);ERR_clear_error();
            std::size_t n=0;const int result=SSL_read_ex(tls_,data.data(),data.size(),&n);
            if(result==1){current(deadline);return n;}
            const int error=SSL_get_error(tls_,result);
            if(error==SSL_ERROR_ZERO_RETURN)return 0;
            wait_ready(socket_,error,deadline);
        }
    }catch(...){SSL_free(std::exchange(tls_,nullptr));if(socket_>=0)(void)close(std::exchange(socket_,-1));throw;}
}
void Session::write(std::span<const std::uint8_t> data){
    if(!tls_)throw std::logic_error("TLS discovery session closed");
    const auto deadline=Clock::now()+std::chrono::milliseconds(timeout_ms_);
    PipeGuard signals;
    try{
        while(!data.empty()){
            current(deadline);ERR_clear_error();
            std::size_t n=0;const int result=SSL_write_ex(tls_,data.data(),data.size(),&n);
            if(result==1){
                current(deadline);
                if(!n||n>data.size())failure("Incomplete TLS write");
                data=data.subspan(n);continue;
            }
            const int error=SSL_get_error(tls_,result);
            wait_ready(socket_,error,deadline);
        }
    }catch(...){SSL_free(std::exchange(tls_,nullptr));if(socket_>=0)(void)close(std::exchange(socket_,-1));throw;}
}
}
