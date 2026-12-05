#pragma once
#include "firmware_integrity_session.h"
#include "firmware_update_wire.h"

namespace cd::firmware_integrity {
// Distinct keyless maintenance protocol, CDI/1. No signatures, nonce, keys,
// user identity or auth claims are transmitted. CRC is for framing errors.
namespace wire {
namespace base=cd::firmware_update::wire;
using Frame=base::Frame;
using Op=base::Op;
constexpr auto header_bytes=base::header_bytes,crc_bytes=base::crc_bytes;
constexpr auto max_frame=base::max_frame,max_payload=base::max_payload;
inline std::size_t encode(std::uint8_t opcode,std::uint32_t id,const std::uint8_t* data,
    std::size_t n,std::uint8_t* out,std::size_t cap){
    const auto size=base::encode(opcode,id,data,n,out,cap);
    if(size){
        out[2]='I';
        base::put32(out+size-crc_bytes,base::checksum(out,size-crc_bytes));
    }
    return size;
}
inline bool decode(const std::uint8_t* data,std::size_t n,Frame& f){
    f={};
    if(!data||n<header_bytes+crc_bytes||n>max_frame||data[0]!='C'||data[1]!='D'||
        data[2]!='I'||data[3]!=1||data[5]!=0||!base::known(data[4]&0x7f))return false;
    const auto len=base::read16(data+10);const auto id=base::read32(data+6);
    if(!id||len>max_payload||n!=header_bytes+len+crc_bytes||
        base::read32(data+n-crc_bytes)!=base::checksum(data,n-crc_bytes))return false;
    f={data[4],id,data+header_bytes,len};return true;
}
class Endpoint {
    Session& session_;
    std::uint32_t next_{1};
    bool closed_{};
    std::size_t fail(){close();return 0;}
public:
    explicit Endpoint(Session& session):session_(session){}
    ~Endpoint(){close();}
    bool closed()const{return closed_;}
    void close(){if(!closed_){closed_=true;session_.disconnect();}}
    std::size_t dispatch(const Frame& f,std::uint8_t* out,std::size_t cap){
        if(closed_||!out||cap<header_bytes+12+crc_bytes||!base::known(f.opcode)||
            f.id!=next_||!next_||f.length>max_payload||(f.length&&!f.payload))return fail();
        Reply reply{};
        switch(static_cast<Op>(f.opcode)){
        case Op::begin:{
            if(f.length!=36)return fail();
            Digest digest{};std::copy_n(f.payload+4,digest.size(),digest.begin());
            reply=session_.begin(base::read32(f.payload),digest);break;}
        case Op::block:
            if(f.length<=8||f.length>8+block_bytes)return fail();
            reply=session_.block(base::read32(f.payload),base::read32(f.payload+4),f.payload+8,f.length-8);break;
        case Op::finalize:
            if(f.length)return fail();
            reply=session_.finalize();break;
        case Op::activate:
            if(f.length)return fail();
            reply=session_.activate();break;
        case Op::cancel:
            if(f.length)return fail();
            reply=session_.disconnect();break;
        }
        ++next_;
        const auto payload=base::ack_payload(reply);
        const auto n=encode(f.opcode|base::ack_bit,f.id,payload.data(),payload.size(),out,cap);
        if(!n)return fail();
        if(reply.result!=Result::ok||f.opcode==static_cast<std::uint8_t>(Op::cancel)||
            reply.phase==Phase::awaiting_reboot)close();
        return n;
    }
};
}
}
