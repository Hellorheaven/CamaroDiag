#include "esp32_first_install_package.hpp"
#include <sstream>
#include <filesystem>
#include <cstdlib>
#include "esp32_first_install_nonce_ledger.hpp"
#include "esp32s3_rom_probe.hpp"
#include <cassert>
using namespace cd::esp32_first_install;
namespace rom=cd::esp32_rom_probe;
template<class F>void reject(F f){bool denied=false;try{f();}catch(const std::runtime_error&){denied=true;}assert(denied);}
std::vector<std::uint8_t> image(){std::vector<std::uint8_t> b(32);b[0]=0xe9;b[12]=9;return b;}
void nonce_ledger_test(){
    char pattern[]="/tmp/cd-first-install-ledger-XXXXXX";
    const auto* created=mkdtemp(pattern);assert(created);
    const std::filesystem::path dir(created);
    NonceLedger ledger(dir.string());
    Nonce n{};n[0]=7;
    assert(!ledger.consume(Nonce{}));
    assert(ledger.consume(n));
    assert(!ledger.consume(n));
    assert(!NonceLedger(dir.string()).consume(n));
    n[0]=8;
    std::string name="08"+std::string(62,'0')+".used";
    std::filesystem::create_symlink("/dev/null",dir/name);
    assert(!ledger.consume(n));
    assert(chmod(dir.c_str(),0755)==0);
    n[0]=9;assert(!ledger.consume(n));
    assert(chmod(dir.c_str(),0700)==0);
    assert(ledger.consume(n));
    std::filesystem::remove_all(dir);
}
int main(){
    nonce_ledger_test();
    std::vector<std::uint8_t> raw(32);raw[0]=1;raw[1]=0x14;raw[2]=24;raw[20]=9;raw[24]=3;
    rom::Decoder decoder;std::optional<std::vector<std::uint8_t>> decoded;
    for(auto b:rom::slip(raw))if(auto v=decoder.feed(b))decoded=std::move(v);
    assert(decoded&&rom::security_info(*decoded).eco_version==3);
    std::vector<std::uint8_t> escaped{0xc0,0xdb,1};rom::Decoder d2;decoded.reset();
    for(auto b:rom::slip(escaped))if(auto v=d2.feed(b))decoded=std::move(v);
    assert(decoded&&*decoded==escaped);
    reject([]{(void)rom::request(2);});
    raw[20]=5;reject([&]{(void)rom::security_info(raw);});raw[20]=9;
    raw[28]=1;reject([&]{(void)rom::security_info(raw);});
    Permit p{};p.board[0]=8;p.nonce[0]=2;p.revision=3;p.flash_bytes=8388608;p.version=1;p.issued=100;p.expires=300;
    std::vector<std::uint8_t> table(32);table[0]=0xaa;table[1]=0x50;table[3]=0x10;
    w::put32(table.data()+4,0x10000);w::put32(table.data()+8,0x140000);
    p.segments={{0,image()},{0x8000,table},{0xe000,std::vector<std::uint8_t>(32)},{0x10000,image()}};
    const auto entry=[](std::uint8_t type,std::uint8_t subtype,std::uint32_t address,std::uint32_t size){
        std::vector<std::uint8_t> b(32);b[0]=0xaa;b[1]=0x50;b[2]=type;b[3]=subtype;
        w::put32(b.data()+4,address);w::put32(b.data()+8,size);return b;
    };
    const auto join=[](std::vector<std::uint8_t> a,const std::vector<std::uint8_t>& b){
        a.insert(a.end(),b.begin(),b.end());return a;
    };
    const auto with_table=[&](std::vector<std::uint8_t> b){auto copy=p;copy.segments[1].data=std::move(b);return copy;};
    auto valid=join(join(entry(1,2,0x9000,0x5000),entry(1,0,0xe000,0x2000)),table);
    std::vector<std::uint8_t> checksum(32,0xff);checksum[0]=checksum[1]=0xeb;
    unsigned checksum_length{};
    assert(EVP_Digest(valid.data(),valid.size(),checksum.data()+16,&checksum_length,EVP_md5(),nullptr)==1&&checksum_length==16);
    assert(signing_bytes(with_table(join(join(valid,checksum),std::vector<std::uint8_t>(32,0xff)))).size()==252);
    reject([&]{(void)signing_bytes(with_table(join(table,entry(1,2,0x20000,0x1000))));});
    reject([&]{(void)signing_bytes(with_table(join(table,entry(1,2,0xe000,0x2000))));});
    reject([&]{(void)signing_bytes(with_table(join(table,entry(1,2,0x9001,0x1000))));});
    reject([&]{(void)signing_bytes(with_table(join(table,entry(0,0x11,0x151000,0x1000))));});
    reject([&]{(void)signing_bytes(with_table(join(table,std::vector<std::uint8_t>(32))));});
    reject([&]{(void)signing_bytes(with_table(join(table,{1})));});
    auto invalid_checksum=checksum;invalid_checksum.back()^=1;
    reject([&]{(void)signing_bytes(with_table(join(valid,invalid_checksum)));});
    reject([&]{(void)signing_bytes(with_table(join(join(valid,checksum),std::vector<std::uint8_t>(32))));});
    Device d{p.board,p.nonce,3,8388608,true,true};
    std::unique_ptr<EVP_PKEY_CTX,decltype(&EVP_PKEY_CTX_free)> gen(EVP_PKEY_CTX_new_id(EVP_PKEY_RSA,nullptr),&EVP_PKEY_CTX_free);
    EVP_PKEY* ptr=nullptr;
    assert(gen&&EVP_PKEY_keygen_init(gen.get())==1&&EVP_PKEY_CTX_set_rsa_keygen_bits(gen.get(),2048)==1&&EVP_PKEY_keygen(gen.get(),&ptr)==1);
    std::unique_ptr<EVP_PKEY,decltype(&EVP_PKEY_free)> key(ptr,&EVP_PKEY_free);
    const auto canonical=signing_bytes(p);assert(canonical.size()==252&&canonical[56]==9&&canonical[88]==4);
    std::unique_ptr<EVP_MD_CTX,decltype(&EVP_MD_CTX_free)> ctx(EVP_MD_CTX_new(),&EVP_MD_CTX_free);
    std::size_t n=0;
    assert(ctx&&EVP_DigestSignInit(ctx.get(),nullptr,EVP_sha256(),nullptr,key.get())==1&&
        EVP_DigestSign(ctx.get(),nullptr,&n,canonical.data(),canonical.size())==1);
    std::vector<std::uint8_t> sig(n);assert(EVP_DigestSign(ctx.get(),sig.data(),&n,canonical.data(),canonical.size())==1);sig.resize(n);
    const auto yes=[](){return true;};const auto no=[](){return false;};
    auto verify=[&](){return Verified::verify(p,sig,*key,d,150,yes);};
    std::string package(reinterpret_cast<const char*>(canonical.data()),canonical.size());
    const std::array<std::uint8_t,2> sig_size{static_cast<std::uint8_t>(sig.size()),static_cast<std::uint8_t>(sig.size()>>8)};
    package.append(reinterpret_cast<const char*>(sig_size.data()),sig_size.size());
    package.append(reinterpret_cast<const char*>(sig.data()),sig.size());
    for(const auto& s:p.segments)package.append(reinterpret_cast<const char*>(s.data.data()),s.data.size());
    const auto parse=[](const std::string& bytes){std::istringstream stream(bytes,std::ios::binary);return Package::read(stream);};
    assert(parse(package).verify(*key,d,150,yes)->consume(150,yes,[&]{return d;},[](const Nonce&){return true;})[3].data==p.segments[3].data);
    const int pin_length=i2d_PUBKEY(key.get(),nullptr);assert(pin_length>0);
    std::vector<std::uint8_t> pin_der(static_cast<std::size_t>(pin_length));auto* pin_cursor=pin_der.data();
    assert(i2d_PUBKEY(key.get(),&pin_cursor)==pin_length);
    Digest publisher_pin{};unsigned pin_size{};
    assert(EVP_Digest(pin_der.data(),pin_der.size(),publisher_pin.data(),&pin_size,EVP_sha256(),nullptr)==1&&pin_size==32);
    assert(parse(package).verify_pinned(*key,publisher_pin,d,150,yes)->consume(150,yes,[&]{return d;},[](const Nonce&){return true;}).size()==4);
    reject([&]{(void)parse(package).verify_pinned(*key,Digest{},d,150,yes);});
    struct PreflightLink:QualifiedRomLink{
        Device d;bool retained,closed{};
        PreflightLink(Device device,bool live):d(device),retained(live){}
        Device inspection()override{return d;}
        bool current()override{return retained;}
        void write(std::span<const std::uint8_t>,unsigned)override{assert(false);}
        int read_byte(unsigned)override{assert(false);return -1;}
        Identity reboot_and_verify(unsigned)override{assert(false);return {};}
        void close()noexcept override{closed=true;}
    };
    PreflightLink wrong_pin(d,true);
    reject([&]{(void)parse(package).install(wrong_pin,*key,Digest{},[]{return 150;},yes,[](const Nonce&){assert(false);return false;},[]{assert(false);return false;});});
    assert(wrong_pin.closed);
    PreflightLink disconnected(d,false);
    reject([&]{(void)parse(package).install(disconnected,*key,publisher_pin,[]{return 150;},yes,[](const Nonce&){return false;},no);});
    assert(disconnected.closed);
    for(auto size:{std::size_t(0),std::size_t(251),package.size()-1})
        reject([&]{(void)parse(package.substr(0,size));});
    reject([&]{(void)parse(package+"x");});
    auto damaged=package;damaged.back()^=1;reject([&]{(void)parse(damaged);});
    damaged=package;damaged[99]=127;reject([&]{(void)parse(damaged);});
    damaged=package;damaged[254]^=1;reject([&]{(void)parse(damaged).verify(*key,d,150,yes);});
    reject([&]{(void)parse(package).verify(*key,d,150,no);});
    reject([&]{(void)Verified::verify(p,sig,*key,d,150,no);});
    reject([&]{(void)Verified::verify(p,sig,*key,d,300,yes);});
    d.blank_verified=false;reject([&]{(void)verify();});d.blank_verified=true;
    d.qualified_usb=false;reject([&]{(void)verify();});d.qualified_usb=true;
    d.revision=4;reject([&]{(void)verify();});d.revision=3;
    p.version=2;reject([&]{(void)verify();});p.version=1;
    auto saved=p.segments.back();p.segments.pop_back();reject([&]{(void)verify();});p.segments.push_back(saved);
    auto device=[&]{return d;};auto consume=[](const Nonce&){return true;};
    reject([&]{(void)verify()->consume(150,no,device,consume);});
    reject([&]{(void)verify()->consume(150,yes,device,[](const Nonce&){return false;});});
    auto v=verify();p.segments[3].data[1]=42;
    assert(v->consume(150,yes,device,consume)[3].data[1]==0);
    reject([&]{(void)v->consume(150,yes,device,consume);});reject([&]{(void)verify();});
}
