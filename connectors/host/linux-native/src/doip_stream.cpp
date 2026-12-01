#include "doip_session.hpp"
#include "doip_socket_detail.hpp"
#include "native_tls_signal.hpp"
#include <algorithm>
#include <cerrno>
#include <fcntl.h>
#include <openssl/err.h>
#include <openssl/ssl.h>
#include <openssl/x509v3.h>
#include <poll.h>
#include <sys/socket.h>
#include <unistd.h>
#include <utility>
namespace cd::doip {
namespace {
using Clock=std::chrono::steady_clock;
using Context=std::shared_ptr<SSL_CTX>;
void require(bool ok,const char* why){if(!ok)throw Error(why);}
[[noreturn]] void tls_error(const char* message){
    const auto code=ERR_peek_last_error();
    char detail[256]{};
    if(code)ERR_error_string_n(code,detail,sizeof(detail));
    throw TlsError(std::string(message)+(code?std::string(": ")+detail:std::string{}));
}
int no_password(char*,int,int,void*){return 0;}
Context context(const StreamOptions& options){
    options.validate();
    if(!options.tls)return {};
    ERR_clear_error();
    Context ctx(SSL_CTX_new(TLS_client_method()),SSL_CTX_free);
    if(!ctx||SSL_CTX_set_min_proto_version(ctx.get(),TLS1_2_VERSION)!=1)tls_error("Cannot configure DoIP TLS");
    SSL_CTX_set_verify(ctx.get(),SSL_VERIFY_PEER,nullptr);
    SSL_CTX_set_default_passwd_cb(ctx.get(),no_password);
    SSL_CTX_set_options(ctx.get(),SSL_OP_NO_COMPRESSION);
    SSL_CTX_set_session_cache_mode(ctx.get(),SSL_SESS_CACHE_OFF);
    if(options.ca_file.empty()){
        if(SSL_CTX_set_default_verify_paths(ctx.get())!=1)tls_error("Cannot load default TLS trust");
    }else if(SSL_CTX_load_verify_locations(ctx.get(),options.ca_file.c_str(),nullptr)!=1)
        tls_error("Cannot load DoIP CA file");
    if(!options.client_cert.empty()){
        const auto& key=options.client_key.empty()?options.client_cert:options.client_key;
        if(SSL_CTX_use_certificate_chain_file(ctx.get(),options.client_cert.c_str())!=1||
            SSL_CTX_use_PrivateKey_file(ctx.get(),key.c_str(),SSL_FILETYPE_PEM)!=1||
            SSL_CTX_check_private_key(ctx.get())!=1)tls_error("Cannot load DoIP client certificate/key");
    }
    return ctx;
}
class SocketStream final:public Stream {
    int fd_{-1};
    std::unique_ptr<SSL,decltype(&SSL_free)> ssl_{nullptr,SSL_free};
    Current current_;
    void check(Deadline end)const{
        require(fd_>=0,"DoIP stream retired");
        require(!current_||current_(),"CANCELLED");
        if(Clock::now()>=end)throw DeadlineError("DoIP stream deadline expired");
    }
    void ready(short events,Deadline end){
        for(;;){
            check(end);
            const auto left=std::chrono::ceil<std::chrono::milliseconds>(end-Clock::now()).count();
            if(left<=0)throw DeadlineError("DoIP stream deadline expired");
            pollfd p{fd_,events,0};
            const auto n=poll(&p,1,static_cast<int>(std::min<std::int64_t>(left,100)));
            if(n<0&&errno==EINTR)continue;
            require(n>=0&&!(p.revents&POLLNVAL),"DoIP stream poll failed");
            if(n>0&&(p.revents&(events|POLLERR|POLLHUP))){check(end);return;}
        }
    }
    void tls_ready(int error,Deadline end){
        if(error!=SSL_ERROR_WANT_READ&&error!=SSL_ERROR_WANT_WRITE)tls_error("DoIP TLS I/O failed");
        ready(error==SSL_ERROR_WANT_READ?POLLIN:POLLOUT,end);
    }
    void cleanup()noexcept{ssl_.reset();if(fd_>=0)(void)close(std::exchange(fd_,-1));}
public:
    SocketStream(const Route& route,std::uint16_t port,const Context& ctx):current_(route.current){
        route.validate();
        require(port!=0&&route.tls==static_cast<bool>(ctx),"DoIP stream security mode mismatch");
        const auto addr=detail::address(route.gateway.host,port,true);
        const auto local_end=Clock::now()+std::chrono::milliseconds(route.timeout_ms);
        const auto end=std::min(local_end,route.activation_deadline.value_or(local_end));
        if(Clock::now()>=end)throw DeadlineError("DoIP connection deadline expired");
        fd_=socket(addr.family(),SOCK_STREAM|SOCK_NONBLOCK|SOCK_CLOEXEC,0);
        require(fd_>=0,"Cannot open DoIP stream socket");
        try{
            check(end);
            if(connect(fd_,addr.data(),addr.length)!=0){
                require(errno==EINPROGRESS||errno==EINTR,"DoIP stream connect failed");
                ready(POLLOUT,end);
                int status=0;socklen_t size=sizeof(status);
                require(getsockopt(fd_,SOL_SOCKET,SO_ERROR,&status,&size)==0&&status==0,"DoIP stream connect refused");
            }
            if(ctx){
                ERR_clear_error();ssl_.reset(SSL_new(ctx.get()));
                if(!ssl_||SSL_set_fd(ssl_.get(),fd_)!=1)tls_error("Cannot attach DoIP TLS");
                auto name=addr.name();name.resize(name.find('%')==std::string::npos?name.size():name.find('%'));
                // Numeric IP SAN verification is mandatory. The interface
                // scope is routing metadata, not part of the certificate SAN.
                if(X509_VERIFY_PARAM_set1_ip_asc(SSL_get0_param(ssl_.get()),name.c_str())!=1)
                    tls_error("Invalid DoIP TLS peer IP identity");
                SSL_set_connect_state(ssl_.get());
                cd::tls_io::PipeGuard signals;
                for(;;){
                    check(end);ERR_clear_error();
                    const auto n=SSL_do_handshake(ssl_.get());
                    if(n==1)break;
                    tls_ready(SSL_get_error(ssl_.get(),n),end);
                }
                std::unique_ptr<X509,decltype(&X509_free)> peer(SSL_get1_peer_certificate(ssl_.get()),X509_free);
                if(!peer||SSL_get_verify_result(ssl_.get())!=X509_V_OK||SSL_version(ssl_.get())<TLS1_2_VERSION)
                    throw TlsError("DoIP TLS endpoint not verified");
            }
            check(end);
        }catch(...){cleanup();throw;}
    }
    ~SocketStream()override{cleanup();}
    void write(View data,Deadline end)override{
        cd::tls_io::PipeGuard signals;
        while(!data.empty()){
            check(end);
            if(ssl_){
                ERR_clear_error();std::size_t n=0;
                const auto result=SSL_write_ex(ssl_.get(),data.data(),data.size(),&n);
                if(result==1){
                    require(n>0&&n<=data.size(),"Incomplete DoIP TLS write");data=data.subspan(n);
                }else tls_ready(SSL_get_error(ssl_.get(),result),end);
            }else{
                ready(POLLOUT,end);
                const auto n=send(fd_,data.data(),data.size(),MSG_NOSIGNAL);
                if(n<0&&(errno==EAGAIN||errno==EINTR))continue;
                require(n>0,"DoIP TCP write failed");data=data.subspan(static_cast<std::size_t>(n));
            }
        }
        check(end);
    }
    std::size_t read(std::span<std::uint8_t> data,Deadline end)override{
        require(!data.empty(),"Empty DoIP stream read");
        cd::tls_io::PipeGuard signals;
        for(;;){
            check(end);
            if(ssl_){
                ERR_clear_error();std::size_t n=0;
                const auto result=SSL_read_ex(ssl_.get(),data.data(),data.size(),&n);
                if(result==1){check(end);require(n>0&&n<=data.size(),"Invalid TLS read count");return n;}
                const auto error=SSL_get_error(ssl_.get(),result);
                if(error==SSL_ERROR_ZERO_RETURN)return 0;
                tls_ready(error,end);
            }else{
                ready(POLLIN,end);
                const auto n=recv(fd_,data.data(),data.size(),0);
                if(n<0&&(errno==EAGAIN||errno==EINTR))continue;
                require(n>=0,"DoIP TCP read failed");check(end);return static_cast<std::size_t>(n);
            }
        }
    }
    bool pending(Deadline)override{
        require(fd_>=0&&(!current_||current_()),"DoIP stream retired or cancelled");
        if(ssl_&&SSL_pending(ssl_.get())>0)return true;
        pollfd p{fd_,POLLIN,0};int n;
        do{n=poll(&p,1,0);}while(n<0&&errno==EINTR&&(!current_||current_()));
        require(n>=0&&!(p.revents&POLLNVAL),"DoIP stream readiness failed");
        if(n==0||!(p.revents&(POLLIN|POLLERR|POLLHUP)))return false;
        if(!ssl_)return true;
        // TLS 1.3 tickets/control messages can make the TCP socket readable
        // without application bytes. Peek, never consume a diagnostic byte.
        cd::tls_io::PipeGuard signals;
        unsigned char byte{};std::size_t count=0;ERR_clear_error();
        const auto result=SSL_peek_ex(ssl_.get(),&byte,1,&count);
        if(result==1)return count!=0;
        const auto error=SSL_get_error(ssl_.get(),result);
        if(error==SSL_ERROR_WANT_READ)return false;
        if(error==SSL_ERROR_ZERO_RETURN)return true;
        tls_error("DoIP TLS pending read failed");
    }
    void finish()override{
        ssl_.reset();
        if(fd_>=0){
            const auto fd=std::exchange(fd_,-1);
            require(close(fd)==0,"DoIP routed socket close failed");
        }
    }
};
}
void StreamOptions::validate()const{
    require(tls||(ca_file.empty()&&client_cert.empty()&&client_key.empty()),"Certificate files require TLS");
    require(client_key.empty()||!client_cert.empty(),"Client key requires certificate");
    for(const auto* path:{&ca_file,&client_cert,&client_key})
        require(path->find('\0')==std::string::npos,"Invalid TLS credential path");
}
StreamFactory prepare_stream(const StreamOptions& options){
    const auto ctx=context(options);
    return [ctx](const Route& route,std::uint16_t port){
        return std::make_unique<SocketStream>(route,port,ctx);
    };
}
}
