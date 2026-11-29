#pragma once
#include <algorithm>
#include <array>
#include <chrono>
#include <cstdint>
#include <optional>
#include <span>
#include <stdexcept>
#include <vector>
namespace cd::esp32_rom_probe {
constexpr std::size_t max_packet=128;
inline void require(bool ok,const char* why){if(!ok)throw std::runtime_error(why);}
inline std::uint32_t read32(const std::uint8_t* p){
    return std::uint32_t(p[0])|(std::uint32_t(p[1])<<8)|(std::uint32_t(p[2])<<16)|(std::uint32_t(p[3])<<24);
}
inline std::vector<std::uint8_t> slip(std::span<const std::uint8_t> raw){
    require(!raw.empty()&&raw.size()<=max_packet,"Invalid ROM packet size");
    std::vector<std::uint8_t> out{0xc0};
    for(auto b:raw){
        if(b==0xc0){out.push_back(0xdb);out.push_back(0xdc);}
        else if(b==0xdb){out.push_back(0xdb);out.push_back(0xdd);}
        else out.push_back(b);
    }
    out.push_back(0xc0);return out;
}
inline std::vector<std::uint8_t> request(std::uint8_t command){
    require(command==8||command==0x14,"ROM probe command denied");
    std::vector<std::uint8_t> raw(command==8?44:8);
    raw[1]=command;
    if(command==8){raw[2]=36;raw[8]=7;raw[9]=7;raw[10]=0x12;raw[11]=0x20;std::fill(raw.begin()+12,raw.end(),0x55);}
    return slip(raw);
}
class Decoder{
    bool started_{},escaped_{};
    std::size_t scanned_{};
    std::vector<std::uint8_t> raw_;
public:
    std::optional<std::vector<std::uint8_t>> feed(int value){
        require(value>=0&&value<=255&&++scanned_<=2*max_packet+64,"Invalid ROM SLIP");
        if(value==0xc0){
            require(!escaped_,"Incomplete ROM escape");
            if(!started_||raw_.empty()){started_=true;return std::nullopt;}
            auto r=raw_;raw_.clear();scanned_=0;return r;
        }
        if(!started_)return std::nullopt;
        if(escaped_){
            require(value==0xdc||value==0xdd,"Invalid ROM escape");
            raw_.push_back(value==0xdc?0xc0:0xdb);escaped_=false;
        }else if(value==0xdb)escaped_=true;
        else raw_.push_back(static_cast<std::uint8_t>(value));
        require(raw_.size()<=max_packet,"ROM packet too large");
        return std::nullopt;
    }
};
inline std::span<const std::uint8_t> response(std::span<const std::uint8_t> raw,std::uint8_t command,std::size_t size){
    require(size<=max_packet-12&&raw.size()==8+size+4&&raw[0]==1&&raw[1]==command&&
        (std::size_t(raw[2])|(std::size_t(raw[3])<<8))==size+4&&
        raw[raw.size()-4]==0&&raw[raw.size()-3]==0,"Invalid ROM response");
    return raw.subspan(8,size);
}
struct SecurityInfo{std::uint32_t flags{};std::uint8_t flash_crypt_count{};std::array<std::uint8_t,7> key_purposes{};std::uint32_t chip_id{},eco_version{};};
inline SecurityInfo security_info(std::span<const std::uint8_t> raw){
    const auto b=response(raw,0x14,20);SecurityInfo info{};
    info.flags=read32(b.data());info.flash_crypt_count=b[4];std::copy_n(b.data()+5,7,info.key_purposes.begin());
    info.chip_id=read32(b.data()+12);info.eco_version=read32(b.data()+16);
    require(info.chip_id==9,"Not ESP32-S3");return info;
}
class UsbRomLink {
public:
    virtual ~UsbRomLink()=default;
    virtual void write(std::span<const std::uint8_t>,unsigned timeout_ms)=0;
    virtual int read_byte(unsigned timeout_ms)=0;
    virtual void close()noexcept=0;
};
inline SecurityInfo probe(UsbRomLink& usb){
    struct Guard{UsbRomLink& usb;~Guard(){usb.close();}} guard{usb};
    using Clock=std::chrono::steady_clock;
    Decoder decoder;
    auto packet=[&](Clock::time_point deadline){
        for(;;){
            const auto left=std::chrono::duration_cast<std::chrono::milliseconds>(deadline-Clock::now()).count();
            require(left>0,"ROM response timeout");
            const int b=usb.read_byte(static_cast<unsigned>(std::min<decltype(left)>(left,1000)));
            require(b>=0,"ROM disconnected");
            if(auto raw=decoder.feed(b))return *raw;
        }
    };
    auto sync=request(8);usb.write(sync,1000);
    const auto first=packet(Clock::now()+std::chrono::seconds(3));(void)response(first,8,0);
    auto security=request(0x14);usb.write(security,1000);
    const auto deadline=Clock::now()+std::chrono::seconds(3);
    for(unsigned i=0;i<8;++i){
        auto raw=packet(deadline);
        if(raw.size()>1&&raw[1]==8)(void)response(raw,8,0);
        else return security_info(raw);
    }
    throw std::runtime_error("No ESP32-S3 security information");
}
}
