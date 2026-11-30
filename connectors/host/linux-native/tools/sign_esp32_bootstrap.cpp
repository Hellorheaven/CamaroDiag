// Offline publisher station only. Not linked into any distributed bridge.
#include "esp32_first_install_package.hpp"
#include "native_evidence_io.hpp"
#include <openssl/pem.h>
#include <charconv>
#include <cstdio>
#include <ctime>
#include <filesystem>
#include <iostream>
#include <sstream>
#include <sys/stat.h>
#include <fcntl.h>
#include <unistd.h>

namespace {
using namespace cd::esp32_first_install;
std::uint32_t number(std::string_view s){
    std::uint32_t n{};const auto r=std::from_chars(s.data(),s.data()+s.size(),n);
    require(r.ec==std::errc{}&&r.ptr==s.data()+s.size(),"Invalid numeric argument");return n;
}
template<std::size_t N>std::array<std::uint8_t,N> hex(std::string_view s){
    require(s.size()==2*N,"Invalid identity length");
    auto nibble=[](char c)->int{
        if(c>='0'&&c<='9')return c-'0';
        if(c>='a'&&c<='f')return c-'a'+10;
        return -1;
    };
    std::array<std::uint8_t,N> out{};
    for(std::size_t i=0;i<N;++i){
        const auto a=nibble(s[2*i]),b=nibble(s[2*i+1]);
        require(a>=0&&b>=0,"Invalid lowercase hex identity");
        out[i]=static_cast<std::uint8_t>((a<<4)|b);
    }
    require(cd::firmware_update::nonzero(out),"Zero identity denied");return out;
}
std::vector<std::uint8_t> snapshot(const std::filesystem::path& path,std::size_t maximum){
    cd::evidenceio::Snapshot s;
    require(cd::evidenceio::read_snapshot(path.c_str(),maximum,s)&&s.length>0,"Cannot snapshot firmware component");
    return {s.bytes.get(),s.bytes.get()+s.length};
}
using Key=std::unique_ptr<EVP_PKEY,decltype(&EVP_PKEY_free)>;
Key private_key(const char* path){
    const int fd=open(path,O_RDONLY|O_NOFOLLOW|O_CLOEXEC|O_NONBLOCK);
    require(fd>=0,"Publisher key unavailable");
    struct stat st{};
    if(fstat(fd,&st)!=0||!S_ISREG(st.st_mode)||st.st_uid!=geteuid()||(st.st_mode&0077)!=0||
       st.st_nlink!=1||st.st_size<1||st.st_size>65536){
        (void)close(fd);throw std::runtime_error("Publisher key must be a private local regular file");
    }
    FILE* raw=fdopen(fd,"rb");
    if(!raw){(void)close(fd);throw std::runtime_error("Publisher key cannot be opened");}
    struct FileCloser { void operator()(FILE* file) const noexcept { if(file)(void)fclose(file); } };
    std::unique_ptr<FILE,FileCloser> f(raw);
    // OpenSSL may ask for the encrypted PEM passphrase interactively. Never
    // accept a passphrase as a command-line argument or emit key material.
    Key key(PEM_read_PrivateKey(f.get(),nullptr,nullptr,nullptr),&EVP_PKEY_free);
    require(key&&EVP_PKEY_base_id(key.get())==EVP_PKEY_RSA&&EVP_PKEY_bits(key.get())>=2048&&
        EVP_PKEY_bits(key.get())<=4096,"Unsupported publisher RSA key");
    return key;
}
std::vector<std::uint8_t> package_bytes(const Permit& p,EVP_PKEY& key){
    const auto canonical=signing_bytes(p);
    std::unique_ptr<EVP_MD_CTX,decltype(&EVP_MD_CTX_free)> ctx(EVP_MD_CTX_new(),&EVP_MD_CTX_free);
    EVP_PKEY_CTX* k=nullptr;std::size_t n=0;
    require(ctx&&EVP_DigestSignInit(ctx.get(),&k,EVP_sha256(),nullptr,&key)==1&&k&&
        EVP_PKEY_CTX_set_rsa_padding(k,RSA_PKCS1_PADDING)==1&&
        EVP_DigestSign(ctx.get(),nullptr,&n,canonical.data(),canonical.size())==1&&n>=256&&n<=512,"Permit signing failed");
    std::vector<std::uint8_t> sig(n);
    require(EVP_DigestSign(ctx.get(),sig.data(),&n,canonical.data(),canonical.size())==1&&n==sig.size(),"Permit signing failed");
    std::unique_ptr<EVP_MD_CTX,decltype(&EVP_MD_CTX_free)> verify(EVP_MD_CTX_new(),&EVP_MD_CTX_free);
    require(verify&&EVP_DigestVerifyInit(verify.get(),&k,EVP_sha256(),nullptr,&key)==1&&k&&
        EVP_PKEY_CTX_set_rsa_padding(k,RSA_PKCS1_PADDING)==1&&
        EVP_DigestVerify(verify.get(),sig.data(),sig.size(),canonical.data(),canonical.size())==1,"Signature self-check failed");
    std::vector<std::uint8_t> out(canonical.begin(),canonical.end());
    out.push_back(static_cast<std::uint8_t>(n));out.push_back(static_cast<std::uint8_t>(n>>8));
    out.insert(out.end(),sig.begin(),sig.end());
    for(const auto& s:p.segments)out.insert(out.end(),s.data.begin(),s.data.end());
    // Verify the emitted wire representation without simulating ownership or
    // asserting that any physical board has been qualified.
    std::istringstream stream(std::string(reinterpret_cast<const char*>(out.data()),out.size()),std::ios::binary);
    (void)Package::read(stream);return out;
}
std::vector<std::uint8_t> update_package(const cd::firmware_update::Manifest& m,
    const std::vector<std::uint8_t>& image,EVP_PKEY& key){
    namespace fw=cd::firmware_update;
    const auto canonical=fw::wire::signing_bytes(m);
    std::unique_ptr<EVP_MD_CTX,decltype(&EVP_MD_CTX_free)> ctx(EVP_MD_CTX_new(),&EVP_MD_CTX_free);
    EVP_PKEY_CTX* k=nullptr;std::size_t n=0;
    require(ctx&&EVP_DigestSignInit(ctx.get(),&k,EVP_sha256(),nullptr,&key)==1&&k&&
        EVP_PKEY_CTX_set_rsa_padding(k,RSA_PKCS1_PADDING)==1&&
        EVP_DigestSign(ctx.get(),nullptr,&n,canonical.data(),canonical.size())==1&&n>=256&&n<=512,
        "Update signing failed");
    std::vector<std::uint8_t> sig(n);
    require(EVP_DigestSign(ctx.get(),sig.data(),&n,canonical.data(),canonical.size())==1&&n==sig.size(),
        "Update signing failed");
    std::unique_ptr<EVP_MD_CTX,decltype(&EVP_MD_CTX_free)> verify(EVP_MD_CTX_new(),&EVP_MD_CTX_free);
    require(verify&&EVP_DigestVerifyInit(verify.get(),&k,EVP_sha256(),nullptr,&key)==1&&k&&
        EVP_PKEY_CTX_set_rsa_padding(k,RSA_PKCS1_PADDING)==1&&
        EVP_DigestVerify(verify.get(),sig.data(),sig.size(),canonical.data(),canonical.size())==1,
        "Update signature self-check failed");
    std::vector<std::uint8_t> out(canonical.begin(),canonical.end());
    out.push_back(static_cast<std::uint8_t>(n));out.push_back(static_cast<std::uint8_t>(n>>8));
    out.insert(out.end(),sig.begin(),sig.end());out.insert(out.end(),image.begin(),image.end());
    std::istringstream stream(std::string(reinterpret_cast<const char*>(out.data()),out.size()),std::ios::binary);
    (void)fw::host::UpdatePackage::read(stream);return out;
}
int sign_update(char** argv){
    namespace fw=cd::firmware_update;
    fw::Manifest m{};m.board=hex<16>(argv[4]);m.nonce=hex<32>(argv[5]);m.version=number(argv[6]);
    require(m.version>0&&m.version<=0x7fffffffu,"Unsupported update version");
    const auto image=snapshot(argv[2],fw::max_image_bytes);
    require(image.size()>=24&&image[0]==0xe9&&image[12]==9&&image[13]==0,"Image is not an ESP32-S3 application");
    m.image_bytes=static_cast<std::uint32_t>(image.size());unsigned size{};
    require(EVP_Digest(image.data(),image.size(),m.digest.data(),&size,EVP_sha256(),nullptr)==1&&size==m.digest.size(),
        "Image digest failed");
    auto key=private_key(argv[3]);const auto bytes=update_package(m,image,*key);
    require(cd::evidenceio::create_new(argv[7],bytes),"Output unavailable; existing or partial output preserved");
    std::cout<<"Signed CDU update package created locally for one authenticated USB nonce.\n";
    return 0;
}
}
int main(int argc,char** argv){
    try{
        if(argc==8&&std::string_view(argv[1])=="--sign-update")return sign_update(argv);
        if(argc!=10||std::string_view(argv[1])!="--sign-first-install"){
            std::cerr<<"Publisher station only:\n"
                <<"  sign_esp32_bootstrap --sign-first-install COMPONENT_DIR PRIVATE_PEM BOARD_HEX NONCE_HEX REVISION FLASH_BYTES VERSION OUTPUT.cdfi\n"
                <<"  sign_esp32_bootstrap --sign-update APPLICATION_BIN PRIVATE_PEM BOARD_HEX NONCE_HEX VERSION OUTPUT.cdu\n"
                <<"Use an independently verified owner and qualified device challenge. The permit expires in 300 seconds.\n"
                <<"No authorization is inferred from GitHub, ROM descriptors or the act of signing. No USB or network access.\n";
            return 2;
        }
        Permit p{};
        p.board=hex<16>(argv[4]);p.nonce=hex<32>(argv[5]);
        p.revision=number(argv[6]);p.flash_bytes=number(argv[7]);p.version=number(argv[8]);
        require(p.flash_bytes==4194304||p.flash_bytes==8388608||p.flash_bytes==16777216,"Unsupported capacity");
        const std::filesystem::path dir(argv[2]);
        p.segments={{0,snapshot(dir/"bootloader.bin",0x8000)},
            {0x8000,snapshot(dir/"partitions.bin",0x1000)},
            {0xe000,snapshot(dir/"boot_app0.bin",0x2000)},
            {0x10000,snapshot(dir/"firmware.bin",p.flash_bytes-0x10000)}};
        // Do not start the short validity window until after any key prompt.
        auto key=private_key(argv[3]);
        const auto now=std::time(nullptr);require(now>0,"Trusted signing clock unavailable");
        p.issued=static_cast<std::uint64_t>(now);p.expires=p.issued+300;
        const auto bytes=package_bytes(p,*key);
        require(cd::evidenceio::create_new(argv[9],bytes),"Output unavailable; existing or partial output preserved");
        std::cout<<"Signed FIRST_INSTALL package created locally; expires at "<<p.expires
            <<" UTC epoch seconds. Host still requires live owner and qualified USB admission.\n";
        return 0;
    }catch(const std::exception& e){std::cerr<<e.what()<<'\n';return 2;}
}
