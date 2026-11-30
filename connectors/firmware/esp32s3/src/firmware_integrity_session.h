#pragma once
#include "firmware_update_session.h"

namespace cd::firmware_integrity {
using namespace cd::firmware_update;
// No authentication or keys. This session is reachable ONLY from a dedicated
// native USB maintenance mode, with diagnostic traffic disabled. The source
// digest is an integrity value, not a signature or authorization credential.
class Medium {
public:
    virtual ~Medium()=default;
    virtual bool isolated_usb()const=0;
    virtual std::uint32_t capacity()const=0;
    virtual bool begin(std::uint32_t bytes)=0;
    virtual bool append(std::uint32_t offset,const std::uint8_t* data,std::size_t bytes)=0;
    virtual bool verify(std::uint32_t bytes,const Digest& expected)=0;
    virtual bool activate()=0;
    virtual void abort()=0;
};
class Session {
    Medium& medium_;
    Phase phase_{Phase::idle};
    Digest expected_{};
    std::uint32_t size_{},accepted_{},sequence_{};
    bool opened_{};
    Reply reply(Result r)const{return {r,phase_,sequence_,accepted_};}
    Reply fail(Result r){
        if(opened_){medium_.abort();opened_=false;}
        phase_=Phase::recovery_required;return reply(r);
    }
    Reply reject(Result r){phase_=Phase::rejected;return reply(r);}
public:
    explicit Session(Medium& medium):medium_(medium){}
    Session(const Session&)=delete;
    Session& operator=(const Session&)=delete;
    ~Session(){if(opened_)medium_.abort();}
    Phase phase()const{return phase_;}
    Reply begin(std::uint32_t size,const Digest& digest){
        if(phase_!=Phase::idle)return reply(Result::invalid_state);
        if(!medium_.isolated_usb())return reject(Result::wrong_route);
        if(!size||size>max_image_bytes||size>medium_.capacity()||!nonzero(digest))
            return reject(Result::length);
        expected_=digest;size_=size;
        if(!medium_.begin(size)){medium_.abort();return fail(Result::storage);}
        opened_=true;phase_=Phase::receiving;return reply(Result::ok);
    }
    Reply block(std::uint32_t seq,std::uint32_t offset,const std::uint8_t* data,std::size_t n){
        if(phase_!=Phase::receiving)return reply(Result::invalid_state);
        if(!medium_.isolated_usb())return fail(Result::wrong_route);
        if(seq!=sequence_||offset!=accepted_)return fail(Result::sequence);
        const auto left=size_-accepted_;
        if(!data||!n||n>block_bytes||n!=(left>block_bytes?block_bytes:left))return fail(Result::length);
        // No automatic retransmission after ambiguous writes.
        if(!medium_.append(offset,data,n))return fail(Result::storage);
        accepted_+=static_cast<std::uint32_t>(n);++sequence_;return reply(Result::ok);
    }
    Reply finalize(){
        if(phase_!=Phase::receiving)return reply(Result::invalid_state);
        if(!medium_.isolated_usb())return fail(Result::wrong_route);
        if(accepted_!=size_)return fail(Result::length);
        if(!medium_.verify(size_,expected_))return fail(Result::digest);
        phase_=Phase::staged;return reply(Result::ok);
    }
    Reply activate(){
        if(phase_!=Phase::staged)return reply(Result::invalid_state);
        if(!medium_.isolated_usb())return fail(Result::wrong_route);
        if(!medium_.activate())return fail(Result::storage);
        opened_=false;phase_=Phase::awaiting_reboot;return reply(Result::ok);
    }
    Reply disconnect(){
        if(opened_)return fail(Result::recovery);
        return reply(Result::ok);
    }
};
}
