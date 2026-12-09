#include "connector_firmware_update.hpp"
#include <cassert>
#include <sstream>
using namespace cd::firmware_update;
namespace h=cd::firmware_update::host;
namespace w=cd::firmware_update::wire;
struct Gate:Verifier{
    bool used=false;
    bool verify(const Manifest&,const std::uint8_t*,std::size_t)override{return true;}
    bool consume_nonce(const Nonce&)override{if(used)return false;used=true;return true;}
};
struct Mem:Medium{
    Identity id{};std::vector<std::uint8_t> data;unsigned activated{};
    Mem(){id.board[0]=8;id.version=1;id.running_digest[0]=9;id.inactive_capacity=2048;id.recovery_available=true;}
    Identity identity()override{return id;}
    bool begin(std::uint32_t n)override{data.reserve(n);return true;}
    bool append(std::uint32_t off,const std::uint8_t* p,std::size_t n)override{
        if(off!=data.size())return false;
        data.insert(data.end(),p,p+n);return true;
    }
    bool verify(std::uint32_t n,const Digest& d)override{
        Digest actual{};unsigned size{};
        return data.size()==n&&EVP_Digest(data.data(),data.size(),actual.data(),&size,EVP_sha256(),nullptr)==1&&
            size==actual.size()&&equal(actual,d);
    }
    bool activate(const Manifest&)override{++activated;return true;}
    void abort()override{}
};
struct Link:h::AuthenticatedUsb{
    Gate gate;Mem mem;Session session{gate,mem};w::Endpoint endpoint{session};
    Manifest m;bool bad_ack{},bad_reboot{},wrong_nonce{},closed{};unsigned commands{};
    explicit Link(Manifest p):m(p){}
    h::HostAdmission admission()override{
        auto nonce=m.nonce;if(wrong_nonce)nonce[0]^=1;
        return {mem.id,nonce};
    }
    std::vector<std::uint8_t> exchange(std::span<const std::uint8_t> bytes,unsigned timeout)override{
        assert(timeout==10000);++commands;
        w::Frame f{};assert(w::decode(bytes.data(),bytes.size(),f));
        std::array<std::uint8_t,w::max_frame> out{};
        const auto n=endpoint.dispatch({Route::usb,true,true,true},f,out.data(),out.size());
        assert(n);if(bad_ack)out[n-1]^=1;
        return {out.begin(),out.begin()+n};
    }
    Identity reboot_and_read_authenticated_identity(unsigned timeout)override{
        assert(timeout==60000&&mem.activated==1);
        auto id=mem.id;if(!bad_reboot){id.version=m.version;id.running_digest=m.digest;}return id;
    }
    void close()noexcept override{closed=true;endpoint.close();}
};
int main(){
    std::unique_ptr<EVP_PKEY_CTX,decltype(&EVP_PKEY_CTX_free)> gen(EVP_PKEY_CTX_new_id(EVP_PKEY_RSA,nullptr),&EVP_PKEY_CTX_free);
    EVP_PKEY* raw=nullptr;
    assert(gen&&EVP_PKEY_keygen_init(gen.get())==1&&EVP_PKEY_CTX_set_rsa_keygen_bits(gen.get(),2048)==1&&EVP_PKEY_keygen(gen.get(),&raw)==1);
    std::unique_ptr<EVP_PKEY,decltype(&EVP_PKEY_free)> key(raw,&EVP_PKEY_free);
    std::vector<std::uint8_t> image(1025);for(unsigned i=0;i<image.size();++i)image[i]=static_cast<std::uint8_t>(i);
    Manifest m{};m.board[0]=8;m.version=2;m.image_bytes=static_cast<std::uint32_t>(image.size());m.nonce[0]=2;
    unsigned length{};assert(EVP_Digest(image.data(),image.size(),m.digest.data(),&length,EVP_sha256(),nullptr)==1&&length==32);
    const auto canonical=w::signing_bytes(m);
    assert(canonical.size()==96&&canonical[8]==8&&canonical[24]==2&&canonical[28]==1&&canonical[29]==4);
    std::unique_ptr<EVP_MD_CTX,decltype(&EVP_MD_CTX_free)> ctx(EVP_MD_CTX_new(),&EVP_MD_CTX_free);
    std::size_t size{};
    assert(ctx&&EVP_DigestSignInit(ctx.get(),nullptr,EVP_sha256(),nullptr,key.get())==1&&
        EVP_DigestSign(ctx.get(),nullptr,&size,canonical.data(),canonical.size())==1);
    std::vector<std::uint8_t> sig(size);
    assert(EVP_DigestSign(ctx.get(),sig.data(),&size,canonical.data(),canonical.size())==1);
    sig.resize(size);
    std::string package(reinterpret_cast<const char*>(canonical.data()),canonical.size());
    package.push_back(static_cast<char>(sig.size()&255));package.push_back(static_cast<char>(sig.size()>>8));
    package.append(reinterpret_cast<const char*>(sig.data()),sig.size());
    package.append(reinterpret_cast<const char*>(image.data()),image.size());
    const auto parse=[](const std::string& data){std::istringstream in(data,std::ios::binary);return h::UpdatePackage::read(in);};
    const auto denied=[](auto fn){bool failed=false;try{fn();}catch(const std::runtime_error&){failed=true;}assert(failed);};
    Link package_link(m);const auto admission=package_link.admission();
    const int der_length=i2d_PUBKEY(key.get(),nullptr);assert(der_length>0);
    std::vector<std::uint8_t> der(static_cast<std::size_t>(der_length));auto* der_cursor=der.data();
    assert(i2d_PUBKEY(key.get(),&der_cursor)==der_length);
    Digest publisher_pin{};unsigned pin_size{};
    assert(EVP_Digest(der.data(),der.size(),publisher_pin.data(),&pin_size,EVP_sha256(),nullptr)==1&&pin_size==32);
    Link tx_link(m);
    h::UpdateTransaction tx(tx_link,[]{return true;});
    assert(equal(tx.challenge().nonce,m.nonce)&&tx_link.commands==0);
    assert(tx.install(parse(package),*key,publisher_pin,[]{return true;},[]{return true;}).version==2);
    assert(tx.status()==h::UpdateTransaction::State::complete&&tx_link.closed);
    Link wrong_pin(m);h::UpdateTransaction pin_tx(wrong_pin,[]{return true;});
    denied([&]{(void)pin_tx.install(parse(package),*key,Digest{},[]{assert(false);return false;},[]{return true;});});
    assert(wrong_pin.closed&&wrong_pin.commands==0);
    Link declined(m);
    h::UpdateTransaction decline_tx(declined,[]{return true;});
    denied([&]{(void)decline_tx.install(parse(package),*key,publisher_pin,[]{return false;},[]{assert(false);return false;});});
    assert(decline_tx.status()==h::UpdateTransaction::State::closed&&declined.closed&&declined.commands==0);
    Link revoked(m);bool allowed_now=true;
    h::UpdateTransaction revoke_tx(revoked,[&]{return allowed_now;});
    denied([&]{(void)revoke_tx.install(parse(package),*key,publisher_pin,[&]{allowed_now=false;return true;},[]{return true;});});
    assert(revoked.closed&&revoked.commands==0);
    Link during(m);allowed_now=true;
    h::UpdateTransaction during_tx(during,[&]{return allowed_now;});
    denied([&]{(void)during_tx.install(parse(package),*key,publisher_pin,[]{return true;},[]{return true;},
        [&](std::uint32_t,std::uint32_t){allowed_now=false;});});
    assert(during.closed&&during.commands==2&&during.mem.activated==0);
    Link aborted(m);h::UpdateTransaction abort_tx(aborted,[]{return true;});
    denied([&]{(void)abort_tx.install(parse(package),*key,publisher_pin,[]{return true;},[]{return true;},
        [&](std::uint32_t,std::uint32_t){abort_tx.cancel();});});
    assert(aborted.commands==2&&aborted.closed&&aborted.mem.activated==0&&abort_tx.status()==h::UpdateTransaction::State::closed);
    Link pre_cancelled(m);h::UpdateTransaction pre_tx(pre_cancelled,[]{return true;});
    pre_tx.cancel();
    denied([&]{(void)pre_tx.install(parse(package),*key,publisher_pin,[]{assert(false);return false;},[]{return true;});});
    assert(pre_cancelled.closed&&pre_cancelled.commands==0);
    const auto details=parse(package).details();
    assert(details.version==2&&details.image_bytes==image.size()&&equal(details.digest,m.digest));
    parse(package).verify(*key,admission);
    assert(parse(package).install(package_link,*key,[]{return true;}).version==2&&package_link.commands==5);
    for(auto n:{std::size_t(0),std::size_t(95),std::size_t(96),std::size_t(97),package.size()-1})
        denied([&]{(void)parse(package.substr(0,n));});
    denied([&]{(void)parse(package+"x");});
    auto damaged=package;damaged.back()^=1;denied([&]{(void)parse(damaged);});
    damaged=package;damaged[98]^=1;denied([&]{parse(damaged).verify(*key,admission);});
    auto wrong=admission;wrong.nonce[0]^=1;denied([&]{parse(package).verify(*key,wrong);});
    wrong=admission;wrong.identity.version=2;denied([&]{parse(package).verify(*key,wrong);});
    wrong=admission;wrong.identity.inactive_capacity=1024;denied([&]{parse(package).verify(*key,wrong);});
    auto run=[&](Link& link,bool allowed){return h::update(link,*key,image,m,sig,[&]{return allowed;});};
    Link good(m);assert(run(good,true).version==2&&good.closed&&good.commands==5&&good.mem.activated==1);
    auto reject=[&](Link& link,bool allowed){bool denied=false;try{(void)run(link,allowed);}catch(const std::runtime_error&){denied=true;}assert(denied&&link.closed);};
    Link cancel(m);reject(cancel,false);assert(cancel.mem.activated==0&&cancel.commands==5);
    Link bad(m);bad.bad_ack=true;reject(bad,true);assert(bad.mem.activated==0&&bad.commands==1);
    Link reboot(m);reboot.bad_reboot=true;reject(reboot,true);assert(reboot.mem.activated==1);
    Link nonce(m);nonce.wrong_nonce=true;reject(nonce,true);assert(nonce.commands==0);
    sig[0]^=1;Link invalid(m);reject(invalid,true);assert(invalid.commands==0);
}
