#pragma once
#include "../../../firmware/esp32s3/src/firmware_integrity_wire.h"
#include "firmware_usb_serial.hpp"
#include <openssl/evp.h>
#include <functional>
#include <vector>
namespace cd::firmware_integrity::host {
inline void require(bool ok,const char* why){if(!ok)throw std::runtime_error(why);}
inline Digest parse_sha256(std::string_view text){
    require(text.size()==64,"Expected 64 hexadecimal SHA-256 characters");
    Digest result{};
    auto nibble=[](char c)->int{
        if(c>='0'&&c<='9')return c-'0';
        if(c>='a'&&c<='f')return c-'a'+10;
        if(c>='A'&&c<='F')return c-'A'+10;
        throw std::runtime_error("Invalid SHA-256");
    };
    for(std::size_t i=0;i<result.size();++i)result[i]=static_cast<std::uint8_t>(16*nibble(text[i*2])+nibble(text[i*2+1]));
    return result;
}
inline void update(esp32_rom_probe::UsbRomLink& link,std::span<const std::uint8_t> image,const Digest& expected,
    const std::function<bool()>& confirm,const std::function<void(std::uint32_t,std::uint32_t)>& progress={}){
    struct Guard{esp32_rom_probe::UsbRomLink& link;~Guard(){link.close();}} guard{link};
    require(image.size()>=24&&image.size()<=max_image_bytes&&image[0]==0xe9&&image[12]==9&&image[13]==0,
        "Not a supported ESP32-S3 application image");
    const std::vector<std::uint8_t> snapshot(image.begin(),image.end());
    Digest actual{};unsigned n{};
    require(EVP_Digest(snapshot.data(),snapshot.size(),actual.data(),&n,EVP_sha256(),nullptr)==1&&n==actual.size()&&
        equal(actual,expected),"Downloaded firmware SHA-256 mismatch");
    require(confirm&&confirm(),"Firmware update cancelled");
    std::uint32_t id=0,seq=0,offset=0;
    const auto size=static_cast<std::uint32_t>(snapshot.size());
    auto request=[&](wire::Op op,std::span<const std::uint8_t> payload,Phase phase,std::uint32_t blocks,std::uint32_t bytes,unsigned timeout){
        std::array<std::uint8_t,wire::max_frame> frame{};
        const auto length=wire::encode(static_cast<std::uint8_t>(op),++id,payload.data(),payload.size(),frame.data(),frame.size());
        require(length>0,"Invalid firmware request");
        const auto deadline=std::chrono::steady_clock::now()+std::chrono::milliseconds(timeout);
        link.write({frame.data(),length},1000);
        std::array<std::uint8_t,28> ack{};
        for(auto& b:ack){
            const auto remaining=std::chrono::duration_cast<std::chrono::milliseconds>(deadline-std::chrono::steady_clock::now()).count();
            require(remaining>0,"Firmware response timeout");
            const auto v=link.read_byte(static_cast<unsigned>(remaining));
            require(v>=0&&v<=255,"USB disconnected");
            b=static_cast<std::uint8_t>(v);
        }
        wire::Frame parsed{};Reply reply{};
        require(wire::decode(ack.data(),ack.size(),parsed)&&wire::base::parse_ack(parsed,op,id,reply)&&
            reply.result==Result::ok&&reply.phase==phase&&reply.next_sequence==blocks&&reply.accepted_bytes==bytes,
            "Firmware update rejected or readback mismatch; do not reboot");
    };
    std::array<std::uint8_t,36> begin{};
    wire::base::put32(begin.data(),size);std::copy(actual.begin(),actual.end(),begin.begin()+4);
    request(wire::Op::begin,begin,Phase::receiving,0,0,120000);
    while(offset<size){
        const auto count=std::min<std::uint32_t>(size-offset,block_bytes);
        std::array<std::uint8_t,8+block_bytes> block{};
        wire::base::put32(block.data(),seq);wire::base::put32(block.data()+4,offset);
        std::copy_n(snapshot.data()+offset,count,block.data()+8);
        request(wire::Op::block,{block.data(),8+count},Phase::receiving,seq+1,offset+count,10000);
        ++seq;offset+=count;if(progress)progress(offset,size);
    }
    request(wire::Op::finalize,{},Phase::staged,seq,size,120000);
    request(wire::Op::activate,{},Phase::awaiting_reboot,seq,size,10000);
    // The verified partition is selected; reboot and functional check are separate.
}
}
