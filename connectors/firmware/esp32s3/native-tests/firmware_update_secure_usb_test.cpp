#include "../src/firmware_update_secure_usb.h"
#include <cassert>
#include <deque>
#include <functional>
#include <vector>
#include <openssl/hmac.h>
using namespace cd::firmware_update;
namespace a=cd::firmware_update::auth;
namespace w=cd::firmware_update::wire;
struct Crypto:a::Crypto{
    std::uint8_t marker=1;
    bool mac(const a::Key& k,const std::uint8_t* p,std::size_t n,a::Tag& out)override{
        unsigned len{};return HMAC(EVP_sha256(),k.data(),static_cast<int>(k.size()),p,n,out.data(),&len)&&len==32;
    }
    bool random(Nonce& n)override{n.fill(marker++);return true;}
};
struct Sig:PublisherSignature{
    bool verify(const std::uint8_t*,std::size_t,const std::uint8_t*,std::size_t n)override{return n==256;}
};
struct Ledger:NonceLedger{
    bool used{};std::function<void()> after_commit;
    bool consume_once(const Nonce&)override{if(used)return false;used=true;if(after_commit)after_commit();return true;}
};
struct Mem:Medium{
    Identity id{};unsigned opens{},writes{},aborts{},activations{};
    Mem(){id.board[0]=8;id.version=1;id.running_digest[0]=9;id.inactive_capacity=2048;id.recovery_available=true;}
    Identity identity()override{return id;}
    bool begin(std::uint32_t)override{++opens;return true;}
    bool append(std::uint32_t,const std::uint8_t*,std::size_t)override{++writes;return true;}
    bool verify(std::uint32_t,const Digest&)override{return true;}
    bool activate(const Manifest&)override{++activations;return true;}
    void abort()override{++aborts;}
};
struct Link:PhysicalUpdateUsb{
    bool allowed=true,closed=false,fail_write=false;std::deque<std::uint8_t> pending;std::vector<std::uint8_t> response;
    bool exclusive_isolated_usb()const override{return allowed&&!closed;}
    Read read(std::uint8_t& b)override{if(pending.empty())return Read::empty;b=pending.front();pending.pop_front();return Read::byte;}
    bool write_all(const std::uint8_t* p,std::size_t n)override{if(fail_write)return false;response.assign(p,p+n);return true;}
    void close()override{closed=true;}
    template<class T>void push(const T& bytes){pending.insert(pending.end(),bytes.begin(),bytes.end());}
};
void drain(SecureUsbUpdateSession& s,Link& link,std::uint32_t now){
    for(unsigned i=0;i<40&&!link.pending.empty()&&!link.closed;++i)s.poll(now);
}
void transfer_scenario(bool lose_interlock_at_commit,bool lose_activation_ack){
    Crypto crypto;a::Key key{};key.fill(7);Mem mem;Sig sig;Ledger ledger;Link link;
    SecureUsbUpdateSession s(link,crypto,key,sig,ledger,mem,0);
    a::HostHandshake host(crypto,key,mem.id.board);a::Hello hello{};a::Challenge challenge{};a::Proof proof{},ready{};
    assert(host.hello(hello));link.push(hello);drain(s,link,10);
    assert(s.state()==SecureUsbUpdateSession::State::proof&&link.response.size()==challenge.size()&&!mem.opens);
    std::copy(link.response.begin(),link.response.end(),challenge.begin());
    assert(host.proof(challenge,proof));link.push(proof);drain(s,link,20);
    assert(s.state()==SecureUsbUpdateSession::State::transfer&&link.response.size()==ready.size()&&!mem.opens);
    std::copy(link.response.begin(),link.response.end(),ready.begin());assert(host.accept(ready));
    a::Key sk{};Nonce nonce{};Identity id{};assert(host.export_session(sk,id,nonce));
    a::Channel c(crypto,sk,a::Direction::host);
    Manifest m{};m.board=id.board;m.version=2;m.image_bytes=1;m.digest[0]=3;m.nonce=nonce;
    const auto canon=w::canonical(m);std::vector<std::uint8_t> begin(canon.begin(),canon.end());begin.resize(90+256);w::put16(begin.data()+88,256);
    auto send=[&](w::Op op,std::uint32_t seq,const std::vector<std::uint8_t>& p,std::uint32_t now){
        std::array<std::uint8_t,w::max_frame> raw{};std::array<std::uint8_t,a::max_packet> packet{};
        auto n=w::encode(static_cast<std::uint8_t>(op),seq,p.data(),p.size(),raw.data(),raw.size());assert(n);
        auto len=c.seal(raw.data(),n,packet.data(),packet.size());assert(len);
        link.pending.insert(link.pending.end(),packet.begin(),packet.begin()+len);drain(s,link,now);
        w::Frame frame{};Reply r{};
        assert(c.open(link.response.data(),link.response.size(),frame)&&w::parse_ack(frame,op,seq,r));
        return r;
    };
    if(lose_interlock_at_commit){
        ledger.after_commit=[&]{link.allowed=false;};
        std::array<std::uint8_t,w::max_frame> raw{};std::array<std::uint8_t,a::max_packet> packet{};
        const auto n=w::encode(static_cast<std::uint8_t>(w::Op::begin),1,begin.data(),begin.size(),raw.data(),raw.size());
        const auto len=c.seal(raw.data(),n,packet.data(),packet.size());assert(len);
        link.pending.insert(link.pending.end(),packet.begin(),packet.begin()+len);drain(s,link,30);
        assert(ledger.used&&mem.opens==0&&mem.writes==0&&mem.activations==0&&link.closed);
        assert(s.state()==SecureUsbUpdateSession::State::closed);return;
    }
    assert(send(w::Op::begin,1,begin,30).phase==Phase::receiving&&ledger.used&&mem.opens==1);
    std::vector<std::uint8_t> block(9);block.back()=9;
    assert(send(w::Op::block,2,block,40).accepted_bytes==1&&mem.writes==1);
    assert(send(w::Op::finalize,3,{},50).phase==Phase::staged);
    if(lose_activation_ack){
        link.fail_write=true;
        std::array<std::uint8_t,w::max_frame> raw{};std::array<std::uint8_t,a::max_packet> packet{};
        const auto n=w::encode(static_cast<std::uint8_t>(w::Op::activate),4,nullptr,0,raw.data(),raw.size());
        const auto len=c.seal(raw.data(),n,packet.data(),packet.size());assert(len);
        link.pending.insert(link.pending.end(),packet.begin(),packet.begin()+len);drain(s,link,60);
        assert(mem.activations==1&&link.closed&&s.state()==SecureUsbUpdateSession::State::activation_unconfirmed);
        s.disconnect();assert(s.poll(1000)==SecureUsbUpdateSession::State::activation_unconfirmed);
        assert(mem.activations==1);return;
    }
    assert(send(w::Op::activate,4,{},60).phase==Phase::awaiting_reboot&&mem.activations==1);
    assert(s.state()==SecureUsbUpdateSession::State::activation_acknowledged);
    // A terminal session cannot consume additional commands or re-activate.
    assert(!link.closed);
    const auto response=link.response;
    link.push(hello);
    assert(s.poll(61)==SecureUsbUpdateSession::State::activation_acknowledged);
    assert(link.pending.size()==hello.size()&&link.response==response&&mem.activations==1);
    assert(s.poll(60059)==SecureUsbUpdateSession::State::activation_acknowledged&&!link.closed);
    assert(s.poll(60060)==SecureUsbUpdateSession::State::activation_acknowledged&&link.closed);
    s.disconnect();
    assert(mem.activations==1&&mem.aborts==0);
}
int main(){
    transfer_scenario(false,false);
    transfer_scenario(true,false);
    transfer_scenario(false,true);
    Crypto crypto;a::Key key{};key.fill(7);Sig sig;
    a::Hello hello{};a::Challenge challenge{};a::Proof proof{};
    {
        Mem m2;Ledger l2;Link link2;SecureUsbUpdateSession rejected(link2,crypto,key,sig,l2,m2,0);
        link2.allowed=false;assert(rejected.poll(1)==SecureUsbUpdateSession::State::closed&&m2.opens==0);
    }
    {
        Mem m2;Ledger l2;Link link2;SecureUsbUpdateSession rejected(link2,crypto,key,sig,l2,m2,0);
        a::HostHandshake h2(crypto,key,m2.id.board);assert(h2.hello(hello));link2.push(hello);drain(rejected,link2,10);
        assert(link2.response.size()==challenge.size());std::copy(link2.response.begin(),link2.response.end(),challenge.begin());
        assert(h2.proof(challenge,proof));proof.back()^=1;link2.push(proof);drain(rejected,link2,20);
        assert(rejected.state()==SecureUsbUpdateSession::State::closed&&m2.opens==0&&!l2.used);
    }
}
