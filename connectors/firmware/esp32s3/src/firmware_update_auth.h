#pragma once
#include "firmware_update_wire.h"

namespace cd::firmware_update::auth {
// Connector firmware only. Credentials MUST be provisioned independently
// of the vehicle CU protocol, the publisher signing key and Firebase.
// A USB descriptor, owner claim, or CRC is not cryptographic peer identity.
using Key=std::array<std::uint8_t,32>;
using Tag=std::array<std::uint8_t,32>;
class Crypto{
public:
    virtual ~Crypto()=default;
    virtual bool mac(const Key&,const std::uint8_t*,std::size_t,Tag&)=0;
    virtual bool random(Nonce&)=0;
};
constexpr std::size_t hello_bytes=36;
constexpr std::size_t identity_bytes=57;
constexpr std::size_t challenge_bytes=4+identity_bytes+32+32;
constexpr std::size_t proof_bytes=36;
using Hello=std::array<std::uint8_t,hello_bytes>;
using Challenge=std::array<std::uint8_t,challenge_bytes>;
using Proof=std::array<std::uint8_t,proof_bytes>;
using Transcript=std::array<std::uint8_t,32+identity_bytes+32>;
enum class Direction:std::uint8_t{host=1,device=2};
inline bool prefix(const std::uint8_t* p,std::uint8_t kind){return p[0]=='C'&&p[1]=='D'&&p[2]=='A'&&p[3]==kind;}
inline void prefix(std::uint8_t* p,std::uint8_t kind){p[0]='C';p[1]='D';p[2]='A';p[3]=kind;}
inline void clear(Key& key){
    volatile std::uint8_t* p=key.data();for(std::size_t i=0;i<key.size();++i)p[i]=0;
}
inline bool valid(const Identity& id){
    return nonzero(id.board)&&id.version>0&&nonzero(id.running_digest)&&
        id.inactive_capacity>0&&id.inactive_capacity<=max_image_bytes&&id.recovery_available;
}
inline std::array<std::uint8_t,identity_bytes> identity_bytes_of(const Identity& id){
    std::array<std::uint8_t,identity_bytes> b{};
    std::copy(id.board.begin(),id.board.end(),b.begin());
    wire::put32(b.data()+16,id.version);
    std::copy(id.running_digest.begin(),id.running_digest.end(),b.begin()+20);
    wire::put32(b.data()+52,id.inactive_capacity);
    b[56]=id.recovery_available?1:0;return b;
}
inline bool read_identity(const std::uint8_t* b,Identity& id){
    id={};std::copy_n(b,16,id.board.begin());id.version=wire::read32(b+16);
    std::copy_n(b+20,32,id.running_digest.begin());id.inactive_capacity=wire::read32(b+52);
    id.recovery_available=b[56]==1;return b[56]==1&&valid(id);
}
inline Transcript transcript(const Nonce& host,const Identity& id,const Nonce& device){
    Transcript t{};const auto b=identity_bytes_of(id);
    std::copy(host.begin(),host.end(),t.begin());std::copy(b.begin(),b.end(),t.begin()+32);
    std::copy(device.begin(),device.end(),t.begin()+32+identity_bytes);return t;
}
inline bool tagged(Crypto& crypto,const Key& key,char domain,const Transcript& t,Tag& tag){
    std::array<std::uint8_t,8+32+identity_bytes+32> b{};
    std::memcpy(b.data(),"CDA1MAC",7);b[7]=static_cast<std::uint8_t>(domain);
    std::copy(t.begin(),t.end(),b.begin()+8);
    return nonzero(key)&&crypto.mac(key,b.data(),b.size(),tag)&&nonzero(tag);
}
inline bool verify_tag(Crypto& crypto,const Key& key,char domain,const Transcript& t,const std::uint8_t* actual){
    Tag expected{},provided{};
    std::copy_n(actual,32,provided.begin());
    const bool ok=tagged(crypto,key,domain,t,expected)&&equal(expected,provided);
    clear(expected);clear(provided);return ok;
}
class DeviceHandshake{
    Crypto& crypto_;
    Key credential_,session_{};
    Identity identity_;
    Transcript transcript_{};
    Nonce device_nonce_{};
    enum class State{initial,challenge,ready,failed} state_{State::initial};
    bool fail(){state_=State::failed;clear(session_);clear(credential_);return false;}
public:
    DeviceHandshake(Crypto& c,const Key& credential,const Identity& id):crypto_(c),credential_(credential),identity_(id){}
    DeviceHandshake(const DeviceHandshake&)=delete;
    DeviceHandshake& operator=(const DeviceHandshake&)=delete;
    ~DeviceHandshake(){clear(credential_);clear(session_);}
    // The channel owns its independent key after export. Erase the handshake
    // credentials on completion or terminal failure, including while idle.
    void retire(){(void)fail();}
    bool challenge(const Hello& hello,Challenge& out){
        out.fill(0);
        if(state_!=State::initial||!prefix(hello.data(),1)||!valid(identity_)||!nonzero(credential_))return fail();
        Nonce host{};std::copy_n(hello.data()+4,32,host.begin());
        if(!nonzero(host)||!crypto_.random(device_nonce_)||!nonzero(device_nonce_)||equal(host,device_nonce_))return fail();
        transcript_=transcript(host,identity_,device_nonce_);
        Tag tag{};
        if(!tagged(crypto_,credential_,'D',transcript_,tag))return fail();
        prefix(out.data(),2);
        const auto b=identity_bytes_of(identity_);
        std::copy(b.begin(),b.end(),out.begin()+4);
        std::copy(device_nonce_.begin(),device_nonce_.end(),out.begin()+4+identity_bytes);
        std::copy(tag.begin(),tag.end(),out.end()-32);clear(tag);
        state_=State::challenge;return true;
    }
    bool accept(const Proof& proof,Proof& ready){
        ready.fill(0);
        if(state_!=State::challenge||!prefix(proof.data(),3)||
           !verify_tag(crypto_,credential_,'H',transcript_,proof.data()+4))return fail();
        Tag tag{};
        if(!tagged(crypto_,credential_,'K',transcript_,session_)||
           !tagged(crypto_,session_,'R',transcript_,tag))return fail();
        prefix(ready.data(),4);std::copy(tag.begin(),tag.end(),ready.begin()+4);clear(tag);clear(credential_);
        state_=State::ready;return true;
    }
    bool export_session(Key& key,Nonce& nonce)const{
        if(state_!=State::ready)return false;
        key=session_;nonce=device_nonce_;return true;
    }
};
class HostHandshake{
    Crypto& crypto_;
    Key credential_,session_{};
    Board expected_;
    Nonce host_nonce_{},device_nonce_{};
    Identity id_{};
    Transcript transcript_{};
    enum class State{initial,hello,proof,ready,failed} state_{State::initial};
    bool fail(){state_=State::failed;clear(session_);clear(credential_);return false;}
public:
    HostHandshake(Crypto& c,const Key& key,const Board& board):crypto_(c),credential_(key),expected_(board){}
    HostHandshake(const HostHandshake&)=delete;
    HostHandshake& operator=(const HostHandshake&)=delete;
    ~HostHandshake(){clear(credential_);clear(session_);}
    bool hello(Hello& out){
        out.fill(0);
        if(state_!=State::initial||!nonzero(expected_)||!nonzero(credential_)||
           !crypto_.random(host_nonce_)||!nonzero(host_nonce_))return fail();
        prefix(out.data(),1);std::copy(host_nonce_.begin(),host_nonce_.end(),out.begin()+4);
        state_=State::hello;return true;
    }
    bool proof(const Challenge& input,Proof& out){
        out.fill(0);
        if(state_!=State::hello||!prefix(input.data(),2)||!read_identity(input.data()+4,id_)||
           !equal(id_.board,expected_))return fail();
        std::copy_n(input.data()+4+identity_bytes,32,device_nonce_.begin());
        if(!nonzero(device_nonce_)||equal(host_nonce_,device_nonce_))return fail();
        transcript_=transcript(host_nonce_,id_,device_nonce_);
        if(!verify_tag(crypto_,credential_,'D',transcript_,input.data()+input.size()-32))return fail();
        Tag tag{};
        if(!tagged(crypto_,credential_,'H',transcript_,tag)||
           !tagged(crypto_,credential_,'K',transcript_,session_))return fail();
        prefix(out.data(),3);std::copy(tag.begin(),tag.end(),out.begin()+4);clear(tag);clear(credential_);
        state_=State::proof;return true;
    }
    bool accept(const Proof& ready){
        if(state_!=State::proof||!prefix(ready.data(),4)||
           !verify_tag(crypto_,session_,'R',transcript_,ready.data()+4))return fail();
        state_=State::ready;return true;
    }
    bool export_session(Key& key,Identity& id,Nonce& nonce)const{
        if(state_!=State::ready)return false;
        key=session_;id=id_;nonce=device_nonce_;return true;
    }
};
// MAC envelope: magic CDA5, direction and reserved byte, strictly increasing
// little-endian u32 sequence, then u16 length, raw CDU frame, and HMAC tag.
// Length is authenticated. Sequence starts at 1 independently per direction.
// A failed MAC/sequence poisons the channel; never scan for a new frame.
constexpr std::size_t mac_header=12;
constexpr std::size_t max_packet=mac_header+wire::max_frame+32;
class Channel{
    Crypto& crypto_;
    Key key_;
    Direction outgoing_,incoming_;
    std::uint32_t sent_{},received_{};
    bool failed_{};
    bool fail(){failed_=true;clear(key_);return false;}
public:
    Channel(Crypto& c,const Key& key,Direction outgoing):crypto_(c),key_(key),outgoing_(outgoing),
        incoming_(outgoing==Direction::host?Direction::device:Direction::host),failed_(!nonzero(key)){}
    Channel(const Channel&)=delete;
    Channel& operator=(const Channel&)=delete;
    ~Channel(){clear(key_);}
    bool healthy()const{return !failed_;}
    std::size_t seal(const std::uint8_t* frame,std::size_t n,std::uint8_t* out,std::size_t cap){
        wire::Frame parsed{};
        if(failed_||!out||!wire::decode(frame,n,parsed)||cap<mac_header+n+32||sent_==0xffffffffu){(void)fail();return 0;}
        const bool ack=(parsed.opcode&wire::ack_bit)!=0;
        if(ack!=(outgoing_==Direction::device)){(void)fail();return 0;}
        prefix(out,5);out[4]=static_cast<std::uint8_t>(outgoing_);out[5]=0;
        wire::put32(out+6,sent_+1);wire::put16(out+10,static_cast<std::uint16_t>(n));
        std::memcpy(out+mac_header,frame,n);
        Tag tag{};
        if(!crypto_.mac(key_,out,mac_header+n,tag)||!nonzero(tag)){(void)fail();return 0;}
        std::copy(tag.begin(),tag.end(),out+mac_header+n);clear(tag);++sent_;
        return mac_header+n+32;
    }
    bool open(const std::uint8_t* packet,std::size_t n,wire::Frame& parsed){
        parsed={};
        if(failed_||!packet||n<mac_header+wire::header_bytes+wire::crc_bytes+32||n>max_packet||
           !prefix(packet,5)||packet[4]!=static_cast<std::uint8_t>(incoming_)||packet[5]||
           received_==0xffffffffu||wire::read32(packet+6)!=received_+1)return fail();
        const auto length=wire::read16(packet+10);
        if(length>wire::max_frame||n!=mac_header+length+32)return fail();
        Tag expected{},actual{};
        std::copy_n(packet+mac_header+length,32,actual.begin());
        const bool ok=crypto_.mac(key_,packet,mac_header+length,expected)&&nonzero(expected)&&equal(expected,actual);
        clear(expected);clear(actual);
        if(!ok||!wire::decode(packet+mac_header,length,parsed)){parsed={};return fail();}
        if(((parsed.opcode&wire::ack_bit)!=0)!=(incoming_==Direction::device)){parsed={};return fail();}
        ++received_;return true;
    }
};
}
