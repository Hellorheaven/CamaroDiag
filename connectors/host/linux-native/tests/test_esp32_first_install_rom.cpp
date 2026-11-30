#include "esp32_first_install_rom.hpp"
#include "firmware_first_install_serial.hpp"
#include <cassert>
#include <deque>
#include <map>
using namespace cd::esp32_first_install;
namespace r=cd::esp32_rom_probe;
struct Link:QualifiedRomLink{
    Device d;
    std::vector<std::uint8_t> flash;
    std::deque<std::uint8_t> rx;
    std::vector<std::uint32_t> offsets;
    std::uint32_t address{},count{},sequence{},block{};
    bool closed{},rebooted{},corrupt{},current_flag=true,nonblank{},bad_reboot{},unexpected_gap{};
    unsigned writes{};
    std::map<std::uint32_t,std::uint32_t> registers;
    bool wrong_capacity{};
    Identity fresh{};
    explicit Link(const Permit& p):d{p.board,p.nonce,p.revision,p.flash_bytes,true,true},
        flash(p.flash_bytes,0xff){
        fresh.board=p.board;fresh.version=p.version;unsigned n{};
        assert(EVP_Digest(p.segments[3].data.data(),p.segments[3].data.size(),fresh.running_digest.data(),&n,EVP_sha256(),nullptr)==1&&n==32);
    }
    Device inspection()override{return d;}
    bool current()override{return current_flag;}
    Identity reboot_and_verify(unsigned timeout)override{
        assert(timeout==60000);rebooted=true;auto f=fresh;if(bad_reboot)f.version=0;return f;
    }
    void close()noexcept override{closed=true;}
    int read_byte(unsigned)override{
        if(rx.empty())return -1;
        const auto b=rx.front();rx.pop_front();return b;
    }
    void write(std::span<const std::uint8_t> frame,unsigned timeout)override{
        assert(timeout==1000&&frame.front()==0xc0&&frame.back()==0xc0);
        std::vector<std::uint8_t> raw;
        for(std::size_t i=1;i+1<frame.size();++i){
            auto b=frame[i];
            if(b==0xdb){++i;assert(i+1<frame.size());b=frame[i];assert(b==0xdc||b==0xdd);b=b==0xdc?0xc0:0xdb;}
            raw.push_back(b);
        }
        assert(raw.size()>=8&&raw[0]==0&&w::read16(raw.data()+2)==raw.size()-8);
        const auto op=raw[1];const auto* p=raw.data()+8;const auto size=raw.size()-8;
        std::vector<std::uint8_t> response;
        std::uint32_t value=0;
        switch(op){
            case 8: assert(size==36&&p[0]==7&&p[3]==0x20);break;
            case 0x14: response.resize(20);w::put32(response.data()+12,9);w::put32(response.data()+16,d.revision);break;
            case 9:{
                assert(size==16);const auto reg=w::read32(p),data=w::read32(p+4);
                assert(reg==0x60002000||reg==0x60002018||reg==0x60002020||reg==0x60002028||reg==0x60002058);
                registers[reg]=data;
                if(reg==0x60002000){assert(data==(1u<<18));registers[reg]=0;
                    registers[0x60002058]=wrong_capacity?0x1740ef:0x1640ef;}
                break;}
            case 10: assert(size==4);value=registers[w::read32(p)];break;
            case 0x0d: assert(size==8&&w::read32(p)==0&&w::read32(p+4)==0);break;
            case 0x0b: assert(size==24&&w::read32(p+4)==d.flash_bytes);break;
            case 2:
                assert(size==20&&w::read32(p+16)==0);
                count=w::read32(p+4);block=w::read32(p+8);address=w::read32(p+12);sequence=0;
                assert(block==1024&&count>0&&w::read32(p)==block*count&&address+block*count<=flash.size());
                offsets.push_back(address);++writes;
                std::fill_n(flash.begin()+address,block*count,0xff);break;
            case 3:{
                assert(size==16+block&&sequence<count&&w::read32(p)==block&&w::read32(p+4)==sequence);
                std::uint32_t checksum=0xef;for(std::size_t i=16;i<size;++i)checksum^=p[i];
                assert(w::read32(raw.data()+4)==checksum);
                std::copy_n(p+16,block,flash.begin()+address+block*sequence);++sequence;++writes;break;}
            case 0x13:{
                assert(size==16);auto start=w::read32(p),n=w::read32(p+4);assert(std::uint64_t(start)+n<=flash.size());
                if(unexpected_gap&&start==0&&n==d.flash_bytes&&offsets.size()==4)
                    flash[0x9000]=0x42; // unrelated NVS region was unexpectedly modified
                auto hash=detail::md5_digest({flash.data()+start,n});
                if((nonblank&&offsets.empty())||(corrupt&&!offsets.empty()))hash[0]=hash[0]=='0'?'1':'0';
                response.assign(hash.begin(),hash.end());break;}
            case 4: assert(size==4&&w::read32(p)==1&&offsets.size()==4);break;
            default: assert(false);
        }
        std::vector<std::uint8_t> reply(12+response.size());
        reply[0]=1;reply[1]=op;w::put16(reply.data()+2,static_cast<std::uint16_t>(response.size()+4));
        w::put32(reply.data()+4,value);
        std::copy(response.begin(),response.end(),reply.begin()+8);
        const auto encoded=r::slip(reply);rx.insert(rx.end(),encoded.begin(),encoded.end());
    }
};
template<class F>void reject(F f){bool denied=false;try{f();}catch(const std::runtime_error&){denied=true;}assert(denied);}
std::vector<std::uint8_t> img(std::size_t n){std::vector<std::uint8_t> b(n,0x3c);b[0]=0xe9;b[12]=9;b[13]=0;return b;}
namespace fw=cd::firmware_update;
namespace auth=fw::auth;
struct PeerState{bool closed{},bad_mac{},replay{};};
class AuthPeer final:public r::UsbRomLink{
    cd::firmware_usb::OpenSslCrypto crypto_;
    auth::DeviceHandshake handshake_;
    std::unique_ptr<auth::Channel> channel_;
    std::shared_ptr<PeerState> state_;
    std::deque<std::uint8_t> rx_;
    std::vector<std::uint8_t> prior_;
    unsigned stage_{};
    void enqueue(std::span<const std::uint8_t> bytes){rx_.insert(rx_.end(),bytes.begin(),bytes.end());}
public:
    AuthPeer(const auth::Key& key,const fw::Identity& identity,std::shared_ptr<PeerState> state):
        handshake_(crypto_,key,identity),state_(std::move(state)){}
    void write(std::span<const std::uint8_t> bytes,unsigned timeout)override{
        assert(!state_->closed&&timeout>0);
        if(stage_==0){
            auth::Hello hello{};auth::Challenge challenge{};assert(bytes.size()==hello.size());
            std::copy(bytes.begin(),bytes.end(),hello.begin());
            assert(handshake_.challenge(hello,challenge));enqueue(challenge);++stage_;return;
        }
        if(stage_==1){
            auth::Proof proof{},ready{};assert(bytes.size()==proof.size());std::copy(bytes.begin(),bytes.end(),proof.begin());
            assert(handshake_.accept(proof,ready));auth::Key key{};fw::Nonce nonce{};
            assert(handshake_.export_session(key,nonce));
            channel_=std::make_unique<auth::Channel>(crypto_,key,auth::Direction::device);auth::clear(key);
            enqueue(ready);++stage_;return;
        }
        fw::wire::Frame frame{};
        assert(channel_&&channel_->open(bytes.data(),bytes.size(),frame));
        if(state_->replay){assert(!prior_.empty());enqueue(prior_);return;}
        std::array<std::uint8_t,fw::wire::max_frame> ack{};
        std::array<std::uint8_t,12> body{};
        const auto n=fw::wire::encode(frame.opcode|fw::wire::ack_bit,frame.id,body.data(),body.size(),ack.data(),ack.size());
        std::array<std::uint8_t,auth::max_packet> packet{};
        const auto length=channel_->seal(ack.data(),n,packet.data(),packet.size());assert(length);
        prior_.assign(packet.begin(),packet.begin()+static_cast<std::ptrdiff_t>(length));
        if(state_->bad_mac)prior_.back()^=1;
        enqueue(prior_);
    }
    int read_byte(unsigned)override{
        if(rx_.empty())return -1;
        const auto byte=rx_.front();rx_.pop_front();return byte;
    }
    void close()noexcept override{state_->closed=true;}
};
void auth_host_test(){
    auth::Key key{};key.fill(42);
    fw::Identity id{};id.board[0]=3;id.version=1;id.running_digest[0]=8;id.inactive_capacity=4096;id.recovery_available=true;
    bool current=true;
    auto open=[&](std::shared_ptr<PeerState> state,const fw::Board& board){
        return std::make_unique<cd::firmware_usb::AuthenticatedSession>(
            std::make_unique<AuthPeer>(key,id,std::move(state)),key,board,[&]{return current;});
    };
    auto frame=[](std::uint32_t id){
        std::array<std::uint8_t,16> bytes{};
        assert(fw::wire::encode(3,id,nullptr,0,bytes.data(),bytes.size())==bytes.size());return bytes;
    };
    for(const unsigned timeout:{0u,120001u}){
        auto invalid=std::make_shared<PeerState>();
        reject([&]{(void)std::make_unique<cd::firmware_usb::AuthenticatedSession>(
            std::make_unique<AuthPeer>(key,id,invalid),key,id.board,[&]{return current;},timeout);});
        assert(invalid->closed);
    }
    auto state=std::make_shared<PeerState>();auto link=open(state,id.board);
    assert(link->admission().identity.version==1);
    auto response=link->exchange(frame(1),1000);fw::wire::Frame parsed{};fw::Reply reply{};
    assert(fw::wire::decode(response.data(),response.size(),parsed)&&fw::wire::parse_ack(parsed,fw::wire::Op::finalize,1,reply));
    state->replay=true;reject([&]{(void)link->exchange(frame(2),1000);});assert(state->closed);
    auto bad=std::make_shared<PeerState>();auto tamper=open(bad,id.board);bad->bad_mac=true;
    reject([&]{(void)tamper->exchange(frame(1),1000);});assert(bad->closed);
    auto wrong=std::make_shared<PeerState>();auto board=id.board;board[0]=4;
    reject([&]{(void)open(wrong,board);});assert(wrong->closed);
    auto revoked=std::make_shared<PeerState>();auto stale=open(revoked,id.board);current=false;
    reject([&]{(void)stale->exchange(frame(1),1000);});assert(revoked->closed);
}
void qualified_serial_rejections(){
    using cd::firmware_usb::QualifiedFirstInstallSerial;
    auth::Key key{};key.fill(42);
    Device d{};d.board[0]=1;d.nonce[0]=2;d.revision=3;d.flash_bytes=4194304;
    d.blank_verified=true;d.qualified_usb=true;
    const auto reconnect=[](unsigned){return std::string("/dev/ttyACM0");};
    unsigned inspections=0;
    const auto observe=[&]{++inspections;return d;};
    reject([&]{QualifiedFirstInstallSerial link("/dev/ttyACM0",key,observe,[]{return false;},reconnect);});
    assert(inspections==0);
    reject([&]{QualifiedFirstInstallSerial link("/dev/ttyACM0",auth::Key{},observe,[]{return true;},reconnect);});
    assert(inspections==0);
    d.blank_verified=false;
    reject([&]{QualifiedFirstInstallSerial link("/dev/ttyACM0",key,observe,[]{return true;},reconnect);});
    assert(inspections==1);
    d.blank_verified=true;
    reject([&]{QualifiedFirstInstallSerial link("/dev/ttyACM0",key,[&]{
        auto changed=d;if(++inspections>2)changed.nonce[0]^=1;return changed;
    },[]{return true;},reconnect);});
    assert(inspections==3);
    // Even with an independently admitted fixture, a non-native path is refused.
    reject([&]{QualifiedFirstInstallSerial link("/dev/ttyUSB0",key,observe,[]{return true;},reconnect);});
}
int main(){
    qualified_serial_rejections();
    auth_host_test();
    Permit p{};p.board[0]=8;p.nonce[0]=2;p.revision=3;p.flash_bytes=4194304;p.version=1;p.issued=100;p.expires=300;
    std::vector<std::uint8_t> table(32);table[0]=0xaa;table[1]=0x50;table[3]=0x10;
    w::put32(table.data()+4,0x10000);w::put32(table.data()+8,0x140000);
    p.segments={{0,img(128)},{0x8000,table},{0xe000,std::vector<std::uint8_t>(32)},{0x10000,img(1025)}};
    std::vector<IntegrityImage> images;
    for(const auto& segment:p.segments){
        Digest digest{};unsigned length{};
        assert(EVP_Digest(segment.data.data(),segment.data.size(),digest.data(),&length,EVP_sha256(),nullptr)==1&&length==32);
        images.push_back({segment,digest});
    }
    const auto keyless=[&](Link& link,const std::vector<IntegrityImage>& set,bool owner=true,bool confirm=true){
        install_integrity(link,p.flash_bytes,set,[&]{return owner&&link.current_flag;},[&]{return confirm;});
    };
    Link plain(p);keyless(plain,images);
    assert(plain.closed&&!plain.rebooted&&plain.offsets.size()==4);
    auto tampered=images;tampered[0].segment.data.back()^=1;
    Link bad_file(p);reject([&]{keyless(bad_file,tampered);});assert(bad_file.closed&&!bad_file.writes);
    Link wrong_chip_capacity(p);wrong_chip_capacity.wrong_capacity=true;
    reject([&]{keyless(wrong_chip_capacity,images);});assert(!wrong_chip_capacity.writes);
    Link no_right(p);reject([&]{keyless(no_right,images,false);});assert(no_right.closed&&!no_right.writes);
    Link stopped(p);reject([&]{keyless(stopped,images,true,false);});assert(stopped.closed&&!stopped.writes);
    Link bad_read(p);bad_read.corrupt=true;reject([&]{keyless(bad_read,images);});
    assert(bad_read.closed&&!bad_read.rebooted&&bad_read.offsets.size()==1);
    Link bad_gap(p);bad_gap.unexpected_gap=true;reject([&]{keyless(bad_gap,images);});
    assert(bad_gap.closed&&!bad_gap.rebooted&&bad_gap.offsets.size()==4);
    std::unique_ptr<EVP_PKEY_CTX,decltype(&EVP_PKEY_CTX_free)> gen(EVP_PKEY_CTX_new_id(EVP_PKEY_RSA,nullptr),&EVP_PKEY_CTX_free);
    EVP_PKEY* ptr=nullptr;
    assert(gen&&EVP_PKEY_keygen_init(gen.get())==1&&EVP_PKEY_CTX_set_rsa_keygen_bits(gen.get(),2048)==1&&EVP_PKEY_keygen(gen.get(),&ptr)==1);
    std::unique_ptr<EVP_PKEY,decltype(&EVP_PKEY_free)> key(ptr,&EVP_PKEY_free);
    const auto canonical=signing_bytes(p);
    std::unique_ptr<EVP_MD_CTX,decltype(&EVP_MD_CTX_free)> ctx(EVP_MD_CTX_new(),&EVP_MD_CTX_free);
    std::size_t n{};
    assert(ctx&&EVP_DigestSignInit(ctx.get(),nullptr,EVP_sha256(),nullptr,key.get())==1&&
        EVP_DigestSign(ctx.get(),nullptr,&n,canonical.data(),canonical.size())==1);
    std::vector<std::uint8_t> sig(n);
    assert(EVP_DigestSign(ctx.get(),sig.data(),&n,canonical.data(),canonical.size())==1);sig.resize(n);
    bool allowed=true,confirmed=true,ledger=true;unsigned consumed=0;
    const auto run=[&](Link& link){
        return install(link,p,sig,*key,[]{return std::uint64_t(150);},[&]{return allowed;},
            [&](const Nonce&){++consumed;return ledger;},[&]{return confirmed;});
    };
    Link success(p);assert(run(success).version==1&&success.closed&&success.rebooted&&consumed==1);
    assert((success.offsets==std::vector<std::uint32_t>{0x8000,0xe000,0x10000,0}));
    for(const auto& s:p.segments)assert(std::equal(s.data.begin(),s.data.end(),success.flash.begin()+s.address));
    Link no_owner(p);allowed=false;reject([&]{(void)run(no_owner);});assert(no_owner.closed&&!no_owner.writes&&!no_owner.rebooted);allowed=true;
    Link nonblank(p);nonblank.nonblank=true;reject([&]{(void)run(nonblank);});assert(!nonblank.writes&&!nonblank.rebooted);
    Link cancel(p);confirmed=false;reject([&]{(void)run(cancel);});assert(!cancel.writes);confirmed=true;
    Link replay(p);ledger=false;reject([&]{(void)run(replay);});assert(!replay.writes);ledger=true;
    Link corrupt(p);corrupt.corrupt=true;reject([&]{(void)run(corrupt);});
    assert(corrupt.closed&&!corrupt.rebooted&&corrupt.offsets.size()==1);
    Link gap(p);gap.unexpected_gap=true;reject([&]{(void)run(gap);});
    assert(gap.closed&&!gap.rebooted&&gap.offsets.size()==4);
    Link bad_boot(p);bad_boot.bad_reboot=true;reject([&]{(void)run(bad_boot);});assert(bad_boot.rebooted&&bad_boot.closed);
}
