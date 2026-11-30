#include "linux_debug_catalog.hpp"
#include <curl/curl.h>
#include <openssl/evp.h>
#include <openssl/pem.h>
#include <openssl/rand.h>
#include <arpa/inet.h>
#include <poll.h>
#include <spawn.h>
#include <sys/socket.h>
#include <sys/wait.h>
#include <unistd.h>
#include <fcntl.h>
#include <array>
#include <chrono>
#include <cstdlib>
#include <ctime>
#include <memory>
#include <stdexcept>
#include <vector>
extern char** environ;
namespace cd::debug {
namespace {
struct Fd{int n;explicit Fd(int value):n(value){if(n<0)throw std::runtime_error("Local OAuth socket unavailable");}~Fd(){close(n);}Fd(const Fd&)=delete;};
struct Curl{CURL* p;Curl():p(curl_easy_init()){if(!p)throw std::runtime_error("HTTPS unavailable");}~Curl(){curl_easy_cleanup(p);}};
struct Global{Global(){if(curl_global_init(CURL_GLOBAL_DEFAULT)!=CURLE_OK)throw std::runtime_error("HTTPS unavailable");}~Global(){curl_global_cleanup();}};
std::size_t append(char* p,std::size_t s,std::size_t n,void* ctx)noexcept{
    auto& out=*static_cast<std::string*>(ctx);constexpr std::size_t cap=8*1024*1024;
    if(!s||n>cap/s||s*n>cap-out.size())return 0;
    try{out.append(p,s*n);return s*n;}catch(...){return 0;}
}
std::string request(const std::string& url,const std::string* post=nullptr,const char* type=nullptr,const std::string* bearer=nullptr){
    Global global;Curl c;std::string out;
    auto set=[&](auto k,auto v){if(curl_easy_setopt(c.p,k,v)!=CURLE_OK)throw std::runtime_error("HTTPS configuration failed");};
    set(CURLOPT_URL,url.c_str());set(CURLOPT_PROTOCOLS_STR,"https");set(CURLOPT_FOLLOWLOCATION,0L);
    set(CURLOPT_SSL_VERIFYPEER,1L);set(CURLOPT_SSL_VERIFYHOST,2L);set(CURLOPT_CONNECTTIMEOUT,10L);set(CURLOPT_TIMEOUT,30L);
    set(CURLOPT_NOSIGNAL,1L);set(CURLOPT_USERAGENT,"CamaroDiag-Linux-Debug");
    set(CURLOPT_WRITEFUNCTION,&append);set(CURLOPT_WRITEDATA,&out);
    std::unique_ptr<curl_slist,decltype(&curl_slist_free_all)> headers(nullptr,&curl_slist_free_all);
    if(post){
        headers.reset(curl_slist_append(nullptr,type));if(!headers)throw std::runtime_error("HTTPS headers unavailable");
        if(bearer){
            const auto value="Authorization: Bearer "+*bearer;
            if(!curl_slist_append(headers.get(),value.c_str()))throw std::runtime_error("HTTPS authorization headers unavailable");
        }
        set(CURLOPT_HTTPHEADER,headers.get());set(CURLOPT_POSTFIELDS,post->c_str());set(CURLOPT_POSTFIELDSIZE_LARGE,static_cast<curl_off_t>(post->size()));
    }
    if(curl_easy_perform(c.p)!=CURLE_OK)throw std::runtime_error("HTTPS request failed");
    long code=0;if(curl_easy_getinfo(c.p,CURLINFO_RESPONSE_CODE,&code)!=CURLE_OK||code!=200)throw std::runtime_error("HTTPS authorization or catalogue request rejected");
    return out;
}
std::string escape(std::string_view s){
    constexpr char hex[]="0123456789ABCDEF";std::string out;
    for(unsigned char c:s){if((c>='A'&&c<='Z')||(c>='a'&&c<='z')||(c>='0'&&c<='9')||c=='-'||c=='_'||c=='.'||c=='~')out+=static_cast<char>(c);
        else{out+='%';out+=hex[c>>4];out+=hex[c&15];}}
    return out;
}
std::string unescape(std::string_view s){
    std::string out;auto h=[](char c)->int{if(c>='0'&&c<='9')return c-'0';if(c>='a'&&c<='f')return c-'a'+10;if(c>='A'&&c<='F')return c-'A'+10;return -1;};
    for(std::size_t i=0;i<s.size();++i){if(s[i]=='%'){if(i+2>=s.size()||h(s[i+1])<0||h(s[i+2])<0)throw std::runtime_error("Invalid OAuth callback");out+=static_cast<char>(16*h(s[i+1])+h(s[i+2]));i+=2;}else out+=s[i]=='+'?' ':s[i];}
    return out;
}
std::string b64(const unsigned char* p,std::size_t n){
    std::string out(4*((n+2)/3)+1,'\0');const auto len=EVP_EncodeBlock(reinterpret_cast<unsigned char*>(out.data()),p,static_cast<int>(n));
    if(len<0)throw std::runtime_error("OAuth encoding failed");
    out.resize(static_cast<std::size_t>(len));for(char& c:out){if(c=='+')c='-';if(c=='/')c='_';}while(out.ends_with('='))out.pop_back();return out;
}
std::vector<unsigned char> decode(std::string_view s){
    if(s.empty()||s.size()>65536||s.size()%4==1)throw std::runtime_error("Invalid identity token");
    std::string in(s);for(char& c:in){if(c=='-')c='+';else if(c=='_')c='/';else if(!((c>='A'&&c<='Z')||(c>='a'&&c<='z')||(c>='0'&&c<='9')))throw std::runtime_error("Invalid identity token");}
    const auto pad=(4-in.size()%4)%4;in.append(pad,'=');std::vector<unsigned char> out(in.size()/4*3);
    const auto n=EVP_DecodeBlock(out.data(),reinterpret_cast<const unsigned char*>(in.data()),static_cast<int>(in.size()));
    if(n<0||static_cast<std::size_t>(n)<pad)throw std::runtime_error("Invalid identity token");
    out.resize(static_cast<std::size_t>(n)-pad);return out;
}
std::string random_token(){std::array<unsigned char,32> bytes{};if(RAND_bytes(bytes.data(),bytes.size())!=1)throw std::runtime_error("OAuth randomness unavailable");return b64(bytes.data(),bytes.size());}
std::string config(const char* name){const auto* p=std::getenv(name);if(!p||!*p)throw std::runtime_error("Existing Google Desktop/Firebase configuration required");return p;}
json::Value verify(std::string_view token,std::string_view project){
    const auto a=token.find('.'),b=token.find('.',a==std::string_view::npos?a:a+1);
    if(a==std::string_view::npos||b==std::string_view::npos||token.find('.',b+1)!=std::string_view::npos)throw std::runtime_error("Invalid Firebase token");
    const auto h=decode(token.substr(0,a)),p=decode(token.substr(a+1,b-a-1)),sig=decode(token.substr(b+1));
    const auto header=json::parse({reinterpret_cast<const char*>(h.data()),h.size()});
    const auto claims=json::parse({reinterpret_cast<const char*>(p.data()),p.size()});
    if(header.at("alg").string()!="RS256"||!owner_claims(claims,project,static_cast<std::uint64_t>(std::time(nullptr))))throw std::runtime_error("Existing Firebase owner role required");
    const auto certs=json::parse(request("https://www.googleapis.com/robot/v1/metadata/x509/securetoken@system.gserviceaccount.com"));
    const auto& pem=certs.at(header.at("kid").string()).string();
    std::unique_ptr<BIO,decltype(&BIO_free)> bio(BIO_new_mem_buf(pem.data(),static_cast<int>(pem.size())),&BIO_free);
    if(!bio)throw std::runtime_error("Identity certificate unavailable");
    std::unique_ptr<X509,decltype(&X509_free)> cert(PEM_read_bio_X509(bio.get(),nullptr,nullptr,nullptr),&X509_free);
    if(!cert||X509_cmp_current_time(X509_get0_notBefore(cert.get()))>=0||X509_cmp_current_time(X509_get0_notAfter(cert.get()))<=0)throw std::runtime_error("Invalid identity certificate");
    std::unique_ptr<EVP_PKEY,decltype(&EVP_PKEY_free)> key(X509_get_pubkey(cert.get()),&EVP_PKEY_free);
    std::unique_ptr<EVP_MD_CTX,decltype(&EVP_MD_CTX_free)> ctx(EVP_MD_CTX_new(),&EVP_MD_CTX_free);
    if(!key||!ctx||EVP_PKEY_base_id(key.get())!=EVP_PKEY_RSA||EVP_DigestVerifyInit(ctx.get(),nullptr,EVP_sha256(),nullptr,key.get())!=1||
       EVP_DigestVerify(ctx.get(),sig.data(),sig.size(),reinterpret_cast<const unsigned char*>(token.data()),b)!=1)throw std::runtime_error("Firebase signature rejected");
    return claims;
}
std::string callback(int listener,const std::string& state){
    pollfd p{listener,POLLIN,0};if(poll(&p,1,180000)!=1)throw std::runtime_error("Google sign-in cancelled or timed out");
    Fd peer(accept4(listener,nullptr,nullptr,SOCK_CLOEXEC));timeval timeout{5,0};if(setsockopt(peer.n,SOL_SOCKET,SO_RCVTIMEO,&timeout,sizeof(timeout))!=0)throw std::runtime_error("OAuth timeout setup failed");
    std::string req;std::array<char,1024> buf{};
    while(req.find("\r\n\r\n")==std::string::npos&&req.size()<8192){const auto n=recv(peer.n,buf.data(),buf.size(),0);if(n<=0)throw std::runtime_error("Incomplete OAuth callback");req.append(buf.data(),static_cast<std::size_t>(n));}
    if(req.size()>8192||!req.starts_with("GET /?"))throw std::runtime_error("Invalid OAuth callback");
    const auto end=req.find(' ',6);if(end==std::string::npos)throw std::runtime_error("Invalid OAuth callback");
    std::string_view query(req.data()+6,end-6);std::map<std::string,std::string> args;
    while(!query.empty()){auto amp=query.find('&');auto field=query.substr(0,amp);auto eq=field.find('=');if(eq==std::string_view::npos||!args.emplace(unescape(field.substr(0,eq)),unescape(field.substr(eq+1))).second)throw std::runtime_error("Invalid OAuth callback");if(amp==std::string_view::npos)break;query.remove_prefix(amp+1);}
    if(args["state"]!=state||args["code"].empty()||args["code"].size()>4096)throw std::runtime_error("OAuth state or code rejected");
    constexpr std::string_view reply="HTTP/1.1 200 OK\r\nContent-Type: text/plain\r\nCache-Control: no-store\r\nConnection: close\r\nContent-Length: 44\r\n\r\nSign-in received. Return to the application.";
    (void)send(peer.n,reply.data(),reply.size(),MSG_NOSIGNAL);return args["code"];
}
}
std::string https_get(const std::string& url){return request(url);}
void open_browser(const std::string& url){
    posix_spawn_file_actions_t actions;if(posix_spawn_file_actions_init(&actions)!=0)throw std::runtime_error("Browser unavailable");
    const int a=posix_spawn_file_actions_addopen(&actions,STDOUT_FILENO,"/dev/null",O_WRONLY,0);
    const int b=posix_spawn_file_actions_addopen(&actions,STDERR_FILENO,"/dev/null",O_WRONLY,0);
    pid_t pid{};std::array<char*,3> argv{const_cast<char*>("xdg-open"),const_cast<char*>(url.c_str()),nullptr};
    const auto result=(a||b)?-1:posix_spawnp(&pid,"xdg-open",&actions,nullptr,argv.data(),environ);
    posix_spawn_file_actions_destroy(&actions);if(result!=0)throw std::runtime_error("Unable to open system browser");
    (void)waitpid(pid,nullptr,WNOHANG);
}
static FirmwareOwnerSession sign_in_owner(){
    const auto client=config("CAMARODIAG_GOOGLE_DESKTOP_CLIENT_ID"),key=config("CAMARODIAG_FIREBASE_WEB_API_KEY"),project=config("CAMARODIAG_FIREBASE_PROJECT_ID");
    const auto verifier=random_token(),state=random_token();std::array<unsigned char,32> hash{};unsigned n=0;
    if(EVP_Digest(verifier.data(),verifier.size(),hash.data(),&n,EVP_sha256(),nullptr)!=1||n!=hash.size())throw std::runtime_error("OAuth PKCE unavailable");
    Fd listener(socket(AF_INET,SOCK_STREAM|SOCK_CLOEXEC,0));sockaddr_in addr{};addr.sin_family=AF_INET;addr.sin_addr.s_addr=htonl(INADDR_LOOPBACK);
    if(bind(listener.n,reinterpret_cast<sockaddr*>(&addr),sizeof(addr))!=0||listen(listener.n,1)!=0)throw std::runtime_error("OAuth loopback unavailable");
    socklen_t len=sizeof(addr);if(getsockname(listener.n,reinterpret_cast<sockaddr*>(&addr),&len)!=0)throw std::runtime_error("OAuth loopback unavailable");
    const auto redirect="http://127.0.0.1:"+std::to_string(ntohs(addr.sin_port))+"/";
    open_browser("https://accounts.google.com/o/oauth2/v2/auth?response_type=code&client_id="+escape(client)+"&redirect_uri="+escape(redirect)+"&scope=openid%20email&code_challenge="+escape(b64(hash.data(),hash.size()))+"&code_challenge_method=S256&state="+escape(state)+"&prompt=select_account");
    const auto code=callback(listener.n,state);
    auto form="client_id="+escape(client)+"&code="+escape(code)+"&redirect_uri="+escape(redirect)+"&grant_type=authorization_code&code_verifier="+escape(verifier);
    if(const auto* secret=std::getenv("CAMARODIAG_GOOGLE_DESKTOP_CLIENT_SECRET");secret&&*secret)form+="&client_secret="+escape(secret);
    const auto google=json::parse(request("https://oauth2.googleapis.com/token",&form,"Content-Type: application/x-www-form-urlencoded"));
    const auto post="{\"requestUri\":"+json::quote(redirect)+",\"postBody\":"+json::quote("id_token="+escape(google.at("id_token").string())+"&providerId=google.com")+",\"returnSecureToken\":true,\"returnIdpCredential\":false}";
    const auto firebase=json::parse(request("https://identitytoolkit.googleapis.com/v1/accounts:signInWithIdp?key="+escape(key),&post,"Content-Type: application/json"));
    const auto token=firebase.at("idToken").string();
    const auto claims=verify(token,project);
    const auto now=static_cast<std::uint64_t>(std::time(nullptr));
    const auto deadline=std::min(claims.at("exp").unsigned_integer(),claims.at("auth_time").unsigned_integer()+300);
    if(deadline<=now)throw std::runtime_error("Owner session expired");
    const auto expiry=std::chrono::steady_clock::now()+std::chrono::seconds(deadline-now);
    const auto check=[token,project,expiry]{
        if(std::chrono::steady_clock::now()>=expiry)return false;
        try{
            const std::string post="{\"data\":{}}";
            const auto url="https://europe-west1-"+project+".cloudfunctions.net/checkConnectorFirstInstallOwner";
            const auto result=json::parse(request(url,&post,"Content-Type: application/json",&token));
            return std::chrono::steady_clock::now()<expiry&&result.at("result").at("ownerEligibilityVerified").boolean();
        }catch(const std::exception&){return false;}
    };
    return {claims.at("sub").string(),expiry,check};
}
void verify_owner_interactively(){(void)sign_in_owner();}
FirmwareOwnerSession firmware_owner_interactively(){
    auto session=sign_in_owner();
    if(!session.check())throw std::runtime_error("Live firmware owner eligibility denied");
    return session;
}
}
