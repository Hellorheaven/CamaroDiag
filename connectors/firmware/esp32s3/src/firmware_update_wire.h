#pragma once
#include "firmware_update_session.h"
#include <algorithm>
#include <array>
#include <cstddef>
#include <cstdint>
#include <cstring>

namespace cd::firmware_update::wire {
// Distinct from public CD discovery and authenticated CU/1 vehicle commands.
// This framing is not authentication. Only an independently authenticated,
// exclusive USB transport may call Endpoint; no physical operation is admitted
// merely because a caller supplies a syntactically valid frame.
constexpr std::size_t header_bytes=12, crc_bytes=4;
constexpr std::size_t manifest_bytes=88, max_signature=512;
constexpr std::size_t max_payload=8+block_bytes;
constexpr std::size_t max_frame=header_bytes+max_payload+crc_bytes;
enum class Op:std::uint8_t { begin=1, block=2, finalize=3, activate=4, cancel=5 };
constexpr std::uint8_t ack_bit=0x80;
inline std::uint16_t read16(const std::uint8_t* p){
    return std::uint16_t(p[0])|(std::uint16_t(p[1])<<8);
}
inline std::uint32_t read32(const std::uint8_t* p){
    return std::uint32_t(p[0])|(std::uint32_t(p[1])<<8)|(std::uint32_t(p[2])<<16)|(std::uint32_t(p[3])<<24);
}
inline void put16(std::uint8_t* p,std::uint16_t v){
    for(unsigned i=0;i<2;++i)p[i]=std::uint8_t(v>>(8*i));
}
inline void put32(std::uint8_t* p,std::uint32_t v){
    for(unsigned i=0;i<4;++i)p[i]=std::uint8_t(v>>(8*i));
}
inline std::uint32_t checksum(const std::uint8_t* p,std::size_t n){
    std::uint32_t v=0xffffffffu;
    for(std::size_t i=0;i<n;++i){
        v^=p[i];for(unsigned b=0;b<8;++b)v=(v>>1)^((v&1)?0xedb88320u:0u);
    }
    return v^0xffffffffu;
}
inline bool known(std::uint8_t op){return op>=1&&op<=5;}
struct Frame {
    std::uint8_t opcode{};
    std::uint32_t id{};
    const std::uint8_t* payload{};
    std::uint16_t length{};
};
inline std::size_t encode(std::uint8_t opcode,std::uint32_t id,const std::uint8_t* data,
    std::size_t n,std::uint8_t* out,std::size_t cap){
    if(!out||!id||!known(opcode&0x7f)||n>max_payload||cap<header_bytes+n+crc_bytes||(!data&&n))return 0;
    out[0]='C';out[1]='D';out[2]='U';out[3]=1;out[4]=opcode;out[5]=0;
    put32(out+6,id);put16(out+10,static_cast<std::uint16_t>(n));
    if(n)std::memcpy(out+header_bytes,data,n);
    put32(out+header_bytes+n,checksum(out,header_bytes+n));
    return header_bytes+n+crc_bytes;
}
inline bool decode(const std::uint8_t* data,std::size_t n,Frame& f){
    f={};
    if(!data||n<header_bytes+crc_bytes||n>max_frame||data[0]!='C'||data[1]!='D'||
       data[2]!='U'||data[3]!=1||data[5]||!known(data[4]&0x7f))return false;
    const auto len=read16(data+10);const auto id=read32(data+6);
    if(!id||len>max_payload||n!=header_bytes+len+crc_bytes||
       read32(data+n-crc_bytes)!=checksum(data,n-crc_bytes))return false;
    f={data[4],id,data+header_bytes,len};return true;
}
// Canonical signed payload: domain bytes "CDU1-MAN" followed by exactly these
// 88 little-endian manifest bytes. Signature bytes and frame CRC are excluded.
inline std::array<std::uint8_t,manifest_bytes> canonical(const Manifest& m){
    std::array<std::uint8_t,manifest_bytes> b{};
    std::copy(m.board.begin(),m.board.end(),b.begin());
    put32(b.data()+16,m.version);put32(b.data()+20,m.image_bytes);
    std::copy(m.digest.begin(),m.digest.end(),b.begin()+24);
    std::copy(m.nonce.begin(),m.nonce.end(),b.begin()+56);
    return b;
}
inline std::array<std::uint8_t,8+manifest_bytes> signing_bytes(const Manifest& m){
    std::array<std::uint8_t,8+manifest_bytes> b{};
    constexpr char domain[]="CDU1-MAN";std::memcpy(b.data(),domain,8);
    const auto c=canonical(m);std::copy(c.begin(),c.end(),b.begin()+8);return b;
}
inline Manifest manifest(const std::uint8_t* p){
    Manifest m{};std::copy_n(p,16,m.board.begin());
    m.version=read32(p+16);m.image_bytes=read32(p+20);
    std::copy_n(p+24,32,m.digest.begin());std::copy_n(p+56,32,m.nonce.begin());return m;
}
inline std::array<std::uint8_t,12> ack_payload(const Reply& r){
    std::array<std::uint8_t,12> b{};b[0]=static_cast<std::uint8_t>(r.result);
    b[1]=static_cast<std::uint8_t>(r.phase);put32(b.data()+4,r.next_sequence);
    put32(b.data()+8,r.accepted_bytes);return b;
}
inline bool parse_ack(const Frame& f,Op op,std::uint32_t id,Reply& r){
    if(f.opcode!=(static_cast<std::uint8_t>(op)|ack_bit)||f.id!=id||f.length!=12||
       !f.payload||f.payload[2]||f.payload[3]||
       f.payload[0]>static_cast<std::uint8_t>(Result::reboot_identity)||
       f.payload[1]>static_cast<std::uint8_t>(Phase::rejected))return false;
    r={static_cast<Result>(f.payload[0]),static_cast<Phase>(f.payload[1]),
        read32(f.payload+4),read32(f.payload+8)};
    return r.accepted_bytes<=max_image_bytes&&r.next_sequence<=(max_image_bytes/block_bytes);
}
class Receiver {
public:
    enum class State{pending,ready,fault};
private:
    std::array<std::uint8_t,max_frame> bytes_{};
    std::size_t used_{},expected_{};
    std::uint32_t start_{};
    State state_{State::pending};
    Frame frame_{};
    State fault(){state_=State::fault;frame_={};return state_;}
public:
    State poll(std::uint32_t now){
        if(state_==State::pending&&used_&&std::uint32_t(now-start_)>=2000)return fault();
        return state_;
    }
    State feed(std::uint8_t b,std::uint32_t now){
        if(poll(now)!=State::pending||used_>=bytes_.size())return fault();
        if(!used_)start_=now;
        bytes_[used_++]=b;
        if((used_==1&&b!='C')||(used_==2&&b!='D')||(used_==3&&b!='U')||
           (used_==4&&b!=1)||(used_==5&&!known(b&0x7f))||(used_==6&&b!=0))return fault();
        if(used_==header_bytes){
            const auto n=read16(bytes_.data()+10);
            if(n>max_payload||!read32(bytes_.data()+6))return fault();
            expected_=header_bytes+n+crc_bytes;
        }
        if(expected_&&used_==expected_){
            if(!decode(bytes_.data(),used_,frame_))return fault();
            state_=State::ready;
        }
        return state_;
    }
    const Frame* frame()const{return state_==State::ready?&frame_:nullptr;}
    bool consume(){
        if(state_!=State::ready)return false;
        used_=expected_=0;frame_={};state_=State::pending;return true;
    }
};
// Request IDs strictly increase. Only a byte-identical immediate retransmission
// is accepted without dispatching the physical operation a second time.
class Endpoint {
    Session& session_;
    std::uint32_t last_id_{};
    std::array<std::uint8_t,max_payload> previous_{};
    std::size_t previous_size_{};
    std::uint8_t previous_opcode_{};
    Reply previous_reply_{};
    bool closed_{};
    std::size_t fail(){closed_=true;session_.disconnect();return 0;}
public:
    explicit Endpoint(Session& s):session_(s){}
    bool closed()const{return closed_;}
    void close(){if(!closed_)(void)fail();}
    std::size_t dispatch(const Admission& admission,const Frame& f,std::uint8_t* out,std::size_t cap){
        if(closed_||!out||cap<header_bytes+12+crc_bytes||
           !known(f.opcode)||!f.id||f.length>max_payload||(f.length&&!f.payload)||
           admission.route!=Route::usb||!admission.exclusive||!admission.authenticated||
           !admission.isolated_from_vehicle)return fail();
        if(f.id==last_id_){
            if(f.opcode!=previous_opcode_||f.length!=previous_size_||
               (f.length&&std::memcmp(f.payload,previous_.data(),f.length)))return fail();
        }else{
            if(last_id_==0xffffffffu||f.id!=last_id_+1)return fail();
            switch(static_cast<Op>(f.opcode)){
            case Op::begin:{
                if(f.length<manifest_bytes+2+64)return fail();
                const auto n=read16(f.payload+manifest_bytes);
                if(n<64||n>max_signature||f.length!=manifest_bytes+2+n)return fail();
                previous_reply_=session_.begin(admission,manifest(f.payload),f.payload+manifest_bytes+2,n);
                break;}
            case Op::block:
                if(f.length<=8||f.length>8+block_bytes)return fail();
                previous_reply_=session_.block(admission,read32(f.payload),read32(f.payload+4),
                    f.payload+8,f.length-8);break;
            case Op::finalize:
                if(f.length)return fail();
                previous_reply_=session_.finalize(admission);break;
            case Op::activate:
                if(f.length)return fail();
                previous_reply_=session_.activate(admission);break;
            case Op::cancel:
                if(f.length)return fail();
                previous_reply_=session_.disconnect();break;
            }
            last_id_=f.id;previous_opcode_=f.opcode;previous_size_=f.length;
            if(f.length)std::memcpy(previous_.data(),f.payload,f.length);
        }
        const auto payload=ack_payload(previous_reply_);
        const auto n=encode(f.opcode|ack_bit,f.id,payload.data(),payload.size(),out,cap);
        if(!n)return fail();
        if(f.opcode==static_cast<std::uint8_t>(Op::cancel)||
           previous_reply_.phase==Phase::rejected||previous_reply_.phase==Phase::recovery_required)closed_=true;
        return n;
    }
    // Reboot confirmation MUST be local to the trusted host/reconnected board.
    // There is deliberately no wire opcode accepting a caller-supplied Identity.
};
}
