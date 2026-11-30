// Offline provisioning station only; never link into a distributed bridge.
#include <openssl/evp.h>
#include <openssl/pem.h>
#include <openssl/rand.h>
#include <openssl/crypto.h>
#include <array>
#include <algorithm>
#include <cerrno>
#include <filesystem>
#include <fcntl.h>
#include <iostream>
#include <memory>
#include <span>
#include <stdexcept>
#include <string>
#include <string_view>
#include <sys/stat.h>
#include <unistd.h>
#include <vector>

namespace {
void require(bool condition,const char* why){if(!condition)throw std::runtime_error(why);}
struct Fd{
    int n;
    explicit Fd(int fd):n(fd){require(fd>=0,"Private provisioning path unavailable");}
    ~Fd(){(void)close(n);}
    Fd(const Fd&)=delete;
};
void private_directory(int fd){
    struct stat st{};
    require(fstat(fd,&st)==0&&S_ISDIR(st.st_mode)&&st.st_uid==geteuid()&&(st.st_mode&0077)==0,
        "Provisioning directory must be owned by the current user and private (0700)");
}
std::filesystem::path canonical_path(const std::filesystem::path& path){
    const auto absolute=std::filesystem::absolute(path).lexically_normal();
    require(std::filesystem::canonical(absolute)==absolute,"Symlink provisioning path denied");
    return absolute;
}
class Directory{
    Fd dir_;
    static int open_existing(const std::filesystem::path& p){
        return open(canonical_path(p).c_str(),O_RDONLY|O_DIRECTORY|O_NOFOLLOW|O_CLOEXEC);
    }
    static int create(const std::filesystem::path& path){
        const auto absolute=std::filesystem::absolute(path).lexically_normal();
        const auto name=absolute.filename().string();
        require(!name.empty()&&name!="."&&name!="..","Invalid output directory");
        Fd parent(open_existing(absolute.parent_path()));private_directory(parent.n);
        require(mkdirat(parent.n,name.c_str(),0700)==0,"Output directory already exists or cannot be created");
        Fd created(openat(parent.n,name.c_str(),O_RDONLY|O_DIRECTORY|O_NOFOLLOW|O_CLOEXEC));
        private_directory(created.n);
        require(fsync(parent.n)==0,"Cannot persist new provisioning directory");
        return dup(created.n);
    }
public:
    Directory(const std::filesystem::path& p,bool fresh):dir_(fresh?create(p):open_existing(p)){private_directory(dir_.n);}
    void write(std::string_view name,std::span<const unsigned char> bytes){
        require(!bytes.empty(),"Empty provisioning output");
        const std::string filename(name);
        Fd f(openat(dir_.n,filename.c_str(),O_WRONLY|O_CREAT|O_EXCL|O_NOFOLLOW|O_CLOEXEC,0600));
        for(std::size_t i=0;i<bytes.size();){
            const auto n=::write(f.n,bytes.data()+i,bytes.size()-i);
            if(n<0&&errno==EINTR)continue;
            require(n>0,"Provisioning write failed; partial output preserved");
            i+=static_cast<std::size_t>(n);
        }
        require(fsync(f.n)==0&&fsync(dir_.n)==0,"Provisioning durability check failed");
    }
    std::vector<unsigned char> read(const char* name,std::size_t min,std::size_t max){
        Fd f(openat(dir_.n,name,O_RDONLY|O_NOFOLLOW|O_NONBLOCK|O_CLOEXEC));
        struct stat st{};
        require(fstat(f.n,&st)==0&&S_ISREG(st.st_mode)&&st.st_uid==geteuid()&&
            (st.st_mode&0077)==0&&st.st_nlink==1&&st.st_size>=0&&
            static_cast<std::size_t>(st.st_size)>=min&&static_cast<std::size_t>(st.st_size)<=max,
            "Invalid private provisioning input");
        std::vector<unsigned char> data(static_cast<std::size_t>(st.st_size));
        for(std::size_t i=0;i<data.size();){
            const auto n=::read(f.n,data.data()+i,data.size()-i);
            if(n<0&&errno==EINTR)continue;
            require(n>0,"Incomplete provisioning input");
            i+=static_cast<std::size_t>(n);
        }
        unsigned char extra{};
        require(::read(f.n,&extra,1)==0,"Provisioning input changed");
        return data;
    }
};
using Key=std::unique_ptr<EVP_PKEY,decltype(&EVP_PKEY_free)>;
using Bio=std::unique_ptr<BIO,decltype(&BIO_free)>;
using Digest=std::array<unsigned char,32>;
template<std::size_t N>struct Secret{
    std::array<unsigned char,N> bytes{};
    ~Secret(){OPENSSL_cleanse(bytes.data(),bytes.size());}
};
template<std::size_t N>void random_nonzero(std::array<unsigned char,N>& bytes){
    require(RAND_priv_bytes(bytes.data(),static_cast<int>(N))==1&&
        std::any_of(bytes.begin(),bytes.end(),[](auto b){return b!=0;}),"Secure randomness unavailable");
}
Digest digest(std::span<const unsigned char> input){
    Digest result{};unsigned n{};
    require(EVP_Digest(input.data(),input.size(),result.data(),&n,EVP_sha256(),nullptr)==1&&n==result.size(),
        "SHA-256 failed");
    return result;
}
std::string hex(std::span<const unsigned char> data){
    constexpr char chars[]="0123456789abcdef";std::string result;
    for(auto b:data){result+=chars[b>>4];result+=chars[b&15];}
    return result;
}
Key generate_publisher(){
    std::unique_ptr<EVP_PKEY_CTX,decltype(&EVP_PKEY_CTX_free)> ctx(EVP_PKEY_CTX_new_id(EVP_PKEY_RSA,nullptr),&EVP_PKEY_CTX_free);
    EVP_PKEY* raw=nullptr;
    require(ctx&&EVP_PKEY_keygen_init(ctx.get())==1&&EVP_PKEY_CTX_set_rsa_keygen_bits(ctx.get(),3072)==1&&
        EVP_PKEY_keygen(ctx.get(),&raw)==1,"Publisher key generation failed");
    return Key(raw,&EVP_PKEY_free);
}
std::vector<unsigned char> public_der(EVP_PKEY& key){
    const int n=i2d_PUBKEY(&key,nullptr);
    require(n>0&&n<=2048,"Invalid publisher public key size");
    std::vector<unsigned char> der(static_cast<std::size_t>(n));auto* p=der.data();
    require(i2d_PUBKEY(&key,&p)==n,"Publisher encoding failed");return der;
}
void initialize_publisher(const std::filesystem::path& path,std::span<const unsigned char> password){
    require(password.size()>=16&&password.size()<=255,"Use a passphrase of at least 16 characters");
    auto key=generate_publisher();const auto der=public_der(*key);const auto pin=digest(der);
    Bio encrypted(BIO_new(BIO_s_mem()),&BIO_free);
    require(encrypted&&PEM_write_bio_PKCS8PrivateKey(encrypted.get(),key.get(),EVP_aes_256_cbc(),
        reinterpret_cast<const char*>(password.data()),static_cast<int>(password.size()),nullptr,nullptr)==1,
        "Encrypted publisher export failed");
    char* pem=nullptr;const long size=BIO_get_mem_data(encrypted.get(),&pem);
    require(pem&&size>0&&size<=65536,"Encrypted publisher export unavailable");
    Bio verify(BIO_new_mem_buf(pem,static_cast<int>(size)),&BIO_free);
    auto callback=[](char* dest,int cap,int,void* arg)->int{
        auto pass=*static_cast<std::span<const unsigned char>*>(arg);
        if(cap<0||pass.size()>static_cast<std::size_t>(cap))return 0;
        std::copy(pass.begin(),pass.end(),dest);return static_cast<int>(pass.size());
    };
    Key restored(PEM_read_bio_PrivateKey(verify.get(),nullptr,callback,&password),&EVP_PKEY_free);
    require(restored&&public_der(*restored)==der,"Encrypted publisher self-check failed");
    Directory output(path,true);
    output.write("publisher.pem",{reinterpret_cast<const unsigned char*>(pem),static_cast<std::size_t>(size)});
    output.write("publisher.der",der);output.write("publisher.sha256",pin);
    std::cout<<"Publisher generated. Public SHA-256: "<<hex(pin)<<"\n";
}
std::string initialize_board(const std::filesystem::path& publisher,const std::filesystem::path& path){
    Directory source(publisher,false);
    const auto der=source.read("publisher.der",1,2048),pin=source.read("publisher.sha256",32,32);
    const auto actual=digest(der);
    require(CRYPTO_memcmp(pin.data(),actual.data(),actual.size())==0,"Independent publisher pin mismatch");
    const unsigned char* p=der.data();
    Key key(d2i_PUBKEY(nullptr,&p,static_cast<long>(der.size())),&EVP_PKEY_free);
    require(key&&p==der.data()+der.size()&&EVP_PKEY_base_id(key.get())==EVP_PKEY_RSA&&
        EVP_PKEY_bits(key.get())>=2048&&EVP_PKEY_bits(key.get())<=4096,"Invalid publisher public key");
    std::array<unsigned char,16> board{};random_nonzero(board);
    Secret<32> credential;random_nonzero(credential.bytes);
    const auto id=hex(board);
    Directory output(path,true);
    output.write("board.bin",board);output.write(id+".key",credential.bytes);
    output.write("publisher.der",der);output.write("publisher.sha256",actual);
    // CSV points only to local files; the CSV itself contains no key bytes.
    // No NVS image is generated or written to a device by this tool.
    const std::string csv="key,type,encoding,value\ncdu_provision,namespace,,\n"
        "board,file,binary,board.bin\ncredential,file,binary,"+id+".key\n"
        "publisher_pin,file,binary,publisher.sha256\npublisher_der,file,binary,publisher.der\n";
    output.write("provision-nvs.csv",{reinterpret_cast<const unsigned char*>(csv.data()),csv.size()});
    std::cout<<"Board identity allocated: "<<id<<"\n";
    std::cout<<"Not a qualified board or flash authorization. Bind the identity independently before use.\n";
    return id;
}
}
#ifndef CD_PROVISION_KEYS_TEST
int main(int argc,char** argv){
    try{
        if(argc==3&&std::string_view(argv[1])=="--init-publisher"){
            require(isatty(STDIN_FILENO)!=0,"Interactive private signing station required");
            Secret<256> password;
            require(EVP_read_pw_string(reinterpret_cast<char*>(password.bytes.data()),
                static_cast<int>(password.bytes.size()),"Publisher passphrase (at least 16 characters): ",1)==0,
                "Passphrase cancelled");
            const auto end=std::find(password.bytes.begin(),password.bytes.end(),0);
            initialize_publisher(argv[2],{password.bytes.data(),static_cast<std::size_t>(end-password.bytes.begin())});
            return 0;
        }
        if(argc==4&&std::string_view(argv[1])=="--init-board"){
            (void)initialize_board(argv[2],argv[3]);return 0;
        }
        std::cerr<<"Offline provisioning station:\n"
            <<"  provision_esp32_keys --init-publisher NEW_PRIVATE_DIRECTORY\n"
            <<"  provision_esp32_keys --init-board PUBLISHER_DIRECTORY NEW_PRIVATE_DIRECTORY\n"
            <<"Parent directories must be private (0700). Never upload private outputs to GitHub or Firebase.\n";
        return 2;
    }catch(const std::exception& e){std::cerr<<e.what()<<'\n';return 2;}
}
#endif
