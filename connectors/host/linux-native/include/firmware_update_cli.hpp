#pragma once
#include "firmware_usb_authenticated.hpp"
#include "firmware_package_cli.hpp"
#include "linux_debug_catalog.hpp"
#include <pwd.h>
#include <sstream>
#include <thread>
#include <iostream>

namespace cd::firmware_usb {
namespace update_cli {
using Clock=std::chrono::steady_clock;
inline constexpr std::string_view command="--update-connector-firmware";
struct PrivateFd {
    int n;
    explicit PrivateFd(int fd):n(fd){require(n>=0,"Private firmware trust unavailable");}
    ~PrivateFd(){(void)::close(n);}
    PrivateFd(const PrivateFd&)=delete;
};
inline bool board_id(std::string_view value){
    return value.size()==32&&std::all_of(value.begin(),value.end(),[](char c){
        return (c>='0'&&c<='9')||(c>='a'&&c<='f');
    })&&value.find_first_not_of('0')!=std::string_view::npos;
}
inline fw::Board parse_board(std::string_view value){
    require(board_id(value),"Invalid provisioned board ID");
    fw::Board result{};
    auto nibble=[](char c){return c<='9'?c-'0':c-'a'+10;};
    for(std::size_t i=0;i<result.size();++i)result[i]=static_cast<std::uint8_t>(16*nibble(value[i*2])+nibble(value[i*2+1]));
    return result;
}
inline std::filesystem::path trust_directory(std::string_view uid){
    fw::Digest account{};unsigned n{};
    require(!uid.empty()&&EVP_Digest(uid.data(),uid.size(),account.data(),&n,EVP_sha256(),nullptr)==1&&n==account.size(),
        "Verified owner identity required");
    const auto* user=getpwuid(geteuid());
    require(user&&user->pw_dir&&*user->pw_dir,"Local owner home unavailable");
    return std::filesystem::path(user->pw_dir)/".local/share/CamaroDiag/firmware-trust"/
        cd::firmware_package_cli::hex(account);
}
class TrustStore{
    PrivateFd dir_;
    static int open_dir(const std::filesystem::path& root){
        require(std::filesystem::canonical(root)==root.lexically_normal(),"Firmware trust symlink denied");
        return open(root.c_str(),O_RDONLY|O_DIRECTORY|O_NOFOLLOW|O_CLOEXEC);
    }
    std::vector<std::uint8_t> read(const std::string& name,std::size_t min,std::size_t max)const{
        PrivateFd fd(openat(dir_.n,name.c_str(),O_RDONLY|O_NOFOLLOW|O_CLOEXEC|O_NONBLOCK));
        struct stat st{};
        require(fstat(fd.n,&st)==0&&S_ISREG(st.st_mode)&&st.st_uid==geteuid()&&
            (st.st_mode&0077)==0&&st.st_nlink==1&&st.st_size>=0&&
            static_cast<std::size_t>(st.st_size)>=min&&static_cast<std::size_t>(st.st_size)<=max,
            "Invalid private firmware trust file");
        std::vector<std::uint8_t> data(static_cast<std::size_t>(st.st_size));
        for(std::size_t i=0;i<data.size();){
            const auto n=::read(fd.n,data.data()+i,data.size()-i);
            if(n<0&&errno==EINTR)continue;
            require(n>0,"Incomplete private trust file");i+=static_cast<std::size_t>(n);
        }
        std::uint8_t extra{};
        require(::read(fd.n,&extra,1)==0,"Firmware trust file changed");return data;
    }
public:
    explicit TrustStore(const std::filesystem::path& root):dir_(open_dir(root)){
        struct stat st{};
        require(fstat(dir_.n,&st)==0&&S_ISDIR(st.st_mode)&&st.st_uid==geteuid()&&(st.st_mode&0077)==0,
            "Firmware trust directory must be private and owned by the local user");
    }
    using PublicKey=std::unique_ptr<EVP_PKEY,decltype(&EVP_PKEY_free)>;
    struct Trust{
        fw::Board board{};
        fw::Digest pin{};
        auth::Key credential{};
        PublicKey publisher{nullptr,&EVP_PKEY_free};
        ~Trust(){auth::clear(credential);}
        Trust()=default;
        Trust(const Trust&)=delete;
        Trust& operator=(const Trust&)=delete;
    };
    void load(std::string_view board,Trust& result)const{
        result.board=parse_board(board);
        const auto der=read("publisher.der",1,2048),pin=read("publisher.sha256",32,32);
        unsigned n{};
        require(EVP_Digest(der.data(),der.size(),result.pin.data(),&n,EVP_sha256(),nullptr)==1&&
            n==result.pin.size()&&CRYPTO_memcmp(pin.data(),result.pin.data(),result.pin.size())==0,
            "Independent publisher pin mismatch");
        const unsigned char* p=der.data();
        result.publisher.reset(d2i_PUBKEY(nullptr,&p,static_cast<long>(der.size())));
        require(result.publisher&&p==der.data()+der.size()&&EVP_PKEY_base_id(result.publisher.get())==EVP_PKEY_RSA&&
            EVP_PKEY_bits(result.publisher.get())>=2048&&EVP_PKEY_bits(result.publisher.get())<=4096,
            "Invalid publisher key");
        auto credential=read(std::string(board)+".key",32,32);
        std::copy(credential.begin(),credential.end(),result.credential.begin());
        OPENSSL_cleanse(credential.data(),credential.size());
        require(fw::nonzero(result.credential),"Board credential unavailable");
    }
};
inline std::string line(std::string_view prompt,Clock::time_point deadline){
    std::cout<<prompt<<std::flush;
    std::string result;
    while(Clock::now()<deadline){
        const auto ms=std::chrono::duration_cast<std::chrono::milliseconds>(deadline-Clock::now()).count();
        pollfd p{STDIN_FILENO,POLLIN,0};
        const auto n=poll(&p,1,static_cast<int>(std::min<std::int64_t>(ms,200)));
        if(n<0&&errno==EINTR)continue;
        require(n>=0&&!(p.revents&(POLLERR|POLLHUP|POLLNVAL)),"Operator input unavailable");
        if(n==0)continue;
        char c{};
        require(::read(STDIN_FILENO,&c,1)==1,"Operator input closed");
        if(c=='\n')return result;
        require(c!='\0'&&result.size()<4096,"Invalid operator input");
        result+=c;
    }
    throw std::runtime_error("Operator confirmation deadline");
}
inline bool valid_args(int argc,char** argv){
    if(argc!=5||std::string_view(argv[1])!=command||std::string_view(argv[4])!="--isolated"||
        !board_id(argv[3]))return false;
    const std::string_view path(argv[2]),prefix="/dev/ttyACM";
    return path.starts_with(prefix)&&path.size()>prefix.size()&&path.size()<=prefix.size()+4&&
        std::all_of(path.begin()+static_cast<std::ptrdiff_t>(prefix.size()),path.end(),[](char c){return c>='0'&&c<='9';});
}
inline int run(int argc,char** argv){
    if(!valid_args(argc,argv)||!isatty(STDIN_FILENO)){
        std::cerr<<"Use --update-connector-firmware /dev/ttyACM0 BOARD_HEX --isolated from an interactive terminal.\n";
        return 2;
    }
    try{
        auto session=cd::debug::firmware_owner_interactively();
        const auto current=[&]{return session.current();};
        TrustStore store(trust_directory(session.uid));
        TrustStore::Trust trust;store.load(argv[3],trust);
        const std::string path=argv[2];
        require(native_esp_usb(path),"Select the exact native Espressif USB device");
        require(line("Disconnect all vehicle wiring and power. Type ISOLATED: ",session.deadline)=="ISOLATED"&&
            session.check(),"Owner or isolation confirmation refused");
        const auto reconnect=[&](unsigned timeout){
            const auto deadline=std::min(session.deadline,Clock::now()+std::chrono::milliseconds(timeout));
            std::cout<<"Physically disconnect and reconnect the isolated connector now.\n"<<std::flush;
            while(Clock::now()<deadline&&native_esp_usb(path))std::this_thread::sleep_for(std::chrono::milliseconds(100));
            require(Clock::now()<deadline,"USB disconnect not observed");
            const auto selected=line("Reconnected native USB path: ",deadline);
            require(native_esp_usb(selected)&&current(),"Native USB reconnection unavailable");
            return selected;
        };
        UpdateOperation update(path,trust.credential,trust.board,*trust.publisher,trust.pin,current,reconnect);
        const auto challenge=update.challenge();
        std::cout<<"board="<<cd::firmware_package_cli::hex(challenge.board)
            <<"\nnonce="<<cd::firmware_package_cli::hex(challenge.nonce)
            <<"\nversion="<<challenge.version<<"\ncapacity="<<challenge.capacity<<'\n';
        const auto package=line("Signed package for this live challenge (.cdu): ",session.deadline);
        cd::evidenceio::Snapshot snapshot;
        require(cd::evidenceio::read_snapshot(package.c_str(),fw::max_image_bytes+1024,snapshot)&&snapshot.length>=8,
            "Signed update package unavailable");
        std::istringstream input(std::string(reinterpret_cast<const char*>(snapshot.bytes.get()),snapshot.length),std::ios::binary);
        auto confirm=[&](std::string_view question,std::string_view word){
            return session.check()&&line(question,session.deadline)==word&&session.check();
        };
        const auto identity=update.install(input,
            [&]{return confirm("Confirm signed firmware transfer (type TRANSFER): ","TRANSFER");},
            [&]{return confirm("Confirm staged firmware activation (type ACTIVATE): ","ACTIVATE");},
            [](std::uint32_t done,std::uint32_t size){std::cout<<"\rTransferred "<<done<<" / "<<size<<std::flush;});
        std::cout<<"\nAuthenticated firmware version "<<identity.version<<" after restart.\n";return 0;
    }catch(const std::exception&){
        std::cerr<<"\nFirmware operation refused, failed or cancelled. Inspect the connector before retrying with a fresh signed challenge.\n";return 2;
    }
}
}
}
