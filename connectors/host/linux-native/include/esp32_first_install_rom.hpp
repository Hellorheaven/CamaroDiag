#pragma once
#include "esp32_first_install_policy.hpp"
#include "esp32s3_rom_probe.hpp"
#include <string>
namespace cd::esp32_first_install {
namespace rom=cd::esp32_rom_probe;
using firmware_update::Identity;
class QualifiedRomLink:public rom::UsbRomLink {
public:
    // These are provided only by a qualified physical USB adapter, not by
    // VID/PID strings or an unverified COM port. No reset until all checks pass.
    virtual Device inspection()=0;
    virtual bool current()=0;
    virtual Identity reboot_and_verify(unsigned timeout_ms)=0;
};
namespace detail {
constexpr std::uint32_t block_size=1024;
inline std::vector<std::uint8_t> words(std::initializer_list<std::uint32_t> list){
    std::vector<std::uint8_t> b(list.size()*4);
    std::size_t i=0;for(auto n:list){w::put32(b.data()+i,n);i+=4;}return b;
}
inline std::vector<std::uint8_t> encode(std::uint8_t op,std::span<const std::uint8_t> data,std::uint32_t checksum=0){
    require(data.size()<=16+block_size,"Oversized ROM command");
    require(op==8||op==0x14||op==0x0d||op==0x0b||op==0x13||op==9||op==10||op==2||op==3||op==4,"Unsupported first-install command");
    std::vector<std::uint8_t> raw(8+data.size());
    raw[1]=op;w::put16(raw.data()+2,static_cast<std::uint16_t>(data.size()));w::put32(raw.data()+4,checksum);
    std::copy(data.begin(),data.end(),raw.begin()+8);
    std::vector<std::uint8_t> out{0xc0};
    for(auto b:raw){
        if(b==0xc0){out.push_back(0xdb);out.push_back(0xdc);}
        else if(b==0xdb){out.push_back(0xdb);out.push_back(0xdd);}
        else out.push_back(b);
    }
    out.push_back(0xc0);return out;
}
class Protocol {
    rom::UsbRomLink& link_;
    const std::function<void()>& check_;
    rom::Decoder decoder_;
    std::uint32_t response_value_{};
    using Clock=std::chrono::steady_clock;
    std::vector<std::uint8_t> receive(Clock::time_point deadline){
        for(;;){
            check_();
            const auto remaining=std::chrono::duration_cast<std::chrono::milliseconds>(deadline-Clock::now()).count();
            require(remaining>0,"ROM command timeout");
            auto raw=decoder_.feed(link_.read_byte(static_cast<unsigned>(remaining)));
            if(raw)return *raw;
        }
    }
public:
    Protocol(rom::UsbRomLink& l,const std::function<void()>& c):link_(l),check_(c){}
    std::vector<std::uint8_t> command(std::uint8_t op,std::span<const std::uint8_t> data,
        std::size_t expected,unsigned timeout_ms,std::uint32_t checksum=0,bool skip_sync=false){
        check_();const auto frame=encode(op,data,checksum);link_.write(frame,1000);
        const auto deadline=Clock::now()+std::chrono::milliseconds(timeout_ms);
        for(unsigned count=0;count<(skip_sync?8u:1u);++count){
            auto raw=receive(deadline);
            if(skip_sync&&raw.size()>1&&raw[1]==8){(void)rom::response(raw,8,0);continue;}
            const auto payload=rom::response(raw,op,expected);
            response_value_=rom::read32(raw.data()+4);
            check_();return {payload.begin(),payload.end()};
        }
        throw std::runtime_error("ROM command response missing");
    }
    rom::SecurityInfo identify(){
        std::vector<std::uint8_t> sync(36,0x55);sync[0]=7;sync[1]=7;sync[2]=0x12;sync[3]=0x20;
        (void)command(8,sync,0,3000);
        const auto data=command(0x14,{},20,3000,0,true);
        rom::SecurityInfo i{};i.flags=rom::read32(data.data());i.flash_crypt_count=data[4];
        std::copy_n(data.data()+5,7,i.key_purposes.begin());i.chip_id=rom::read32(data.data()+12);i.eco_version=rom::read32(data.data()+16);
        require(i.chip_id==9,"Unexpected ROM chip");return i;
    }
    // ESP32-S3 SPI1 controller: JEDEC RDID (0x9f), read-only flash command.
    // Register values follow Espressif esptool v4.8.1 ESP32S3ROM profile.
    std::uint32_t flash_capacity(){
        (void)command(0x0d,words({0,0}),0,3000);
        constexpr std::uint32_t base=0x60002000,usr=base+0x18,usr2=base+0x20,
            miso=base+0x28,w0=base+0x58,trigger=1u<<18;
        const auto read=[&](std::uint32_t address){
            (void)command(10,words({address}),0,3000);return response_value_;
        };
        const auto write=[&](std::uint32_t address,std::uint32_t value){
            (void)command(9,words({address,value,0xffffffffu,0}),0,3000);
        };
        const auto old_usr=read(usr),old_usr2=read(usr2),old_miso=read(miso),old_w0=read(w0);
        write(miso,23);write(usr,(1u<<31)|(1u<<28));write(usr2,(7u<<28)|0x9f);
        write(w0,0);write(base,trigger);
        bool done=false;
        for(unsigned i=0;i<10;++i)if(!(read(base)&trigger)){done=true;break;}
        require(done,"SPI flash identification timeout");
        const auto id=read(w0)&0xffffffu;
        write(usr,old_usr);write(usr2,old_usr2);write(miso,old_miso);write(w0,old_w0);
        const auto manufacturer=id&255u,kind=(id>>8)&255u,capacity=(id>>16)&255u;
        require(manufacturer!=0&&manufacturer!=255&&kind!=0&&kind!=255&&
            capacity>=22&&capacity<=24,"Unsupported or missing JEDEC flash capacity");
        return 1u<<capacity;
    }
    void attach(std::uint32_t capacity){
        (void)command(0x0d,words({0,0}),0,3000);
        (void)command(0x0b,words({0,capacity,65536,4096,256,0xffff}),0,3000);
    }
    std::string md5(std::uint32_t address,std::uint32_t size){
        const auto b=command(0x13,words({address,size,0,0}),32,120000);
        std::string result;result.reserve(32);
        for(auto c:b){
            require((c>='0'&&c<='9')||(c>='a'&&c<='f')||(c>='A'&&c<='F'),"Invalid ROM readback hash");
            result.push_back(static_cast<char>(c>='A'&&c<='F'?c+32:c));
        }
        return result;
    }
    void segment(const Segment& s,const std::function<void(std::uint32_t)>& progress){
        const auto size=static_cast<std::uint32_t>(s.data.size());
        const auto count=(size+block_size-1)/block_size;
        (void)command(2,words({count*block_size,count,block_size,s.address,0}),0,120000);
        for(std::uint32_t seq=0;seq<count;++seq){
            const auto off=seq*block_size,n=std::min(block_size,size-off);
            auto p=words({block_size,seq,0,0});p.resize(16+block_size,0xff);
            std::copy_n(s.data.data()+off,n,p.begin()+16);
            std::uint32_t checksum=0xef;for(std::size_t j=16;j<p.size();++j)checksum^=p[j];
            (void)command(3,p,0,10000,checksum);
            if(progress)progress(n);
        }
    }
    void finish(){(void)command(4,words({1}),0,3000);}
};
inline std::string md5_digest(std::span<const std::uint8_t> bytes){
    std::array<std::uint8_t,16> b{};unsigned n{};
    require(EVP_Digest(bytes.data(),bytes.size(),b.data(),&n,EVP_md5(),nullptr)==1&&n==16,"ROM readback MD5 unavailable");
    constexpr char hex[]="0123456789abcdef";
    std::string result;for(auto v:b){result.push_back(hex[v>>4]);result.push_back(hex[v&15]);}return result;
}
inline std::string blank_digest(std::uint32_t size){
    std::unique_ptr<EVP_MD_CTX,decltype(&EVP_MD_CTX_free)> ctx(EVP_MD_CTX_new(),&EVP_MD_CTX_free);
    require(ctx&&EVP_DigestInit_ex(ctx.get(),EVP_md5(),nullptr)==1,"ROM readback MD5 unavailable");
    std::array<std::uint8_t,4096> blank{};blank.fill(0xff);
    for(std::uint32_t left=size;left;){
        const auto n=std::min<std::uint32_t>(left,blank.size());
        require(EVP_DigestUpdate(ctx.get(),blank.data(),n)==1,"Blank digest failed");left-=n;
    }
    std::array<std::uint8_t,16> b{};unsigned n{};
    require(EVP_DigestFinal_ex(ctx.get(),b.data(),&n)==1&&n==16,"Blank digest failed");
    constexpr char hex[]="0123456789abcdef";std::string result;
    for(auto v:b){result.push_back(hex[v>>4]);result.push_back(hex[v&15]);}return result;
}
inline std::string expected_flash_md5(std::uint32_t size,const std::vector<Segment>& segments){
    std::unique_ptr<EVP_MD_CTX,decltype(&EVP_MD_CTX_free)> ctx(EVP_MD_CTX_new(),&EVP_MD_CTX_free);
    require(ctx&&EVP_DigestInit_ex(ctx.get(),EVP_md5(),nullptr)==1,"ROM readback MD5 unavailable");
    std::array<std::uint8_t,4096> blank{};blank.fill(0xff);
    std::vector<const Segment*> ordered;ordered.reserve(segments.size());
    for(const auto& s:segments)ordered.push_back(&s);
    std::sort(ordered.begin(),ordered.end(),[](const auto* a,const auto* b){return a->address<b->address;});
    std::uint32_t at=0;
    const auto gap=[&](std::uint32_t end){
        require(end>=at&&end<=size,"Invalid flash verification region");
        while(at<end){
            const auto n=std::min<std::uint32_t>(end-at,blank.size());
            require(EVP_DigestUpdate(ctx.get(),blank.data(),n)==1,"Expected gap digest failed");at+=n;
        }
    };
    for(const auto* s:ordered){
        gap(s->address);
        require(!s->data.empty()&&s->data.size()<=size-at,"Invalid flash verification segment");
        require(EVP_DigestUpdate(ctx.get(),s->data.data(),s->data.size())==1,"Expected segment digest failed");
        at+=static_cast<std::uint32_t>(s->data.size());
    }
    gap(size);
    std::array<std::uint8_t,16> b{};unsigned n{};
    require(EVP_DigestFinal_ex(ctx.get(),b.data(),&n)==1&&n==16,"Expected flash digest failed");
    constexpr char hex[]="0123456789abcdef";std::string result;
    for(auto v:b){result.push_back(hex[v>>4]);result.push_back(hex[v&15]);}return result;
}
}
// Keyless first-install transaction. The caller supplies an independently
// measured flash capacity and the SHA-256 values from the official GitHub
// release, not a credential or a signed permit. No reboot is performed here.
struct IntegrityImage {
    Segment segment;
    Digest expected_sha256;
};
inline void install_integrity(rom::UsbRomLink& link,std::uint32_t measured_capacity,
    const std::vector<IntegrityImage>& images,const std::function<bool()>& current,
    const std::function<bool()>& confirm,const std::function<void(std::uint32_t,std::uint32_t)>& progress={}){
    struct Guard{rom::UsbRomLink& link;~Guard(){link.close();}} guard{link};
    require(current&&confirm&&current(),"Owner or exclusive USB admission missing");
    require(images.size()==4,"Four firmware components required");
    std::vector<Segment> segments;segments.reserve(4);
    for(const auto& image:images){
        require(image.segment.data.size()<=max_flash,"Image too large");
        auto& segment=segments.emplace_back(image.segment);
        Digest actual{};unsigned n{};
        require(EVP_Digest(segment.data.data(),segment.data.size(),actual.data(),&n,EVP_sha256(),nullptr)==1&&
            n==actual.size()&&firmware_update::equal(actual,image.expected_sha256),"Downloaded firmware SHA-256 mismatch");
    }
    image_layout(measured_capacity,segments);
    const std::function<void()> check=[&]{require(current(),"Owner or exclusive USB admission lost");};
    detail::Protocol protocol(link,check);
    const auto info=protocol.identify();
    require(info.flags==0&&info.flash_crypt_count==0,"Unsupported ROM security profile");
    require(protocol.flash_capacity()==measured_capacity,"Detected flash capacity does not match the selected image profile");
    protocol.attach(measured_capacity);
    require(protocol.md5(0,measured_capacity)==detail::blank_digest(measured_capacity),"Flash is not blank");
    require(confirm(),"First install cancelled");
    check();
    std::uint32_t total=0,done=0;
    for(const auto& segment:segments)total+=static_cast<std::uint32_t>(segment.data.size());
    for(auto index:{1,2,3,0}){
        check();const auto& segment=segments[index];
        protocol.segment(segment,[&](std::uint32_t count){done+=count;if(progress)progress(done,total);});
        require(protocol.md5(segment.address,static_cast<std::uint32_t>(segment.data.size()))==
            detail::md5_digest(segment.data),"ROM flash readback mismatch; do not boot");
    }
    require(protocol.md5(0,measured_capacity)==detail::expected_flash_md5(measured_capacity,segments),
        "Unexpected bytes in flash; recovery required");
    protocol.finish();check();
    // Successful readback permits a manual reboot, not an assertion that a
    // diagnostic interface is already operational.
}

// A complete first-install transaction for an already qualified USB link.
// No public raw write, arbitrary offsets, stub loading, or eFuse commands.
// A timeout after write means recovery required, not automatic retry or boot.
inline Identity install(QualifiedRomLink& link,const Permit& permit,std::span<const std::uint8_t> sig,
    EVP_PKEY& key,const std::function<std::uint64_t()>& now,const std::function<bool()>& owner,
    const std::function<bool(const Nonce&)>& consume_nonce,const std::function<bool()>& confirm,
    const std::function<void(std::uint32_t,std::uint32_t)>& progress={}){
    struct Guard{QualifiedRomLink& link;~Guard(){link.close();}} guard{link};
    require(now&&owner&&confirm&&consume_nonce,"First-install prerequisites missing");
    const auto d=link.inspection();
    auto verified=Verified::verify(permit,sig,key,d,now(),owner);
    const auto expires=permit.expires,issued=permit.issued;
    const std::function<void()> check=[&]{
        const auto t=now();
        require(t>=issued&&t<expires&&owner()&&link.current(),"Owner or USB admission lost");
    };
    detail::Protocol protocol(link,check);
    const auto info=protocol.identify();
    require(info.eco_version==d.revision&&info.flash_crypt_count==0&&info.flags==0,
        "ROM security state is not a supported blank profile");
    protocol.attach(d.flash_bytes);
    require(protocol.md5(0,d.flash_bytes)==detail::blank_digest(d.flash_bytes),"ESP32-S3 flash is not blank");
    require(confirm(),"First-install cancelled");
    auto segments=verified->consume(now(),owner,[&]{return link.inspection();},consume_nonce);
    Digest app_digest{};unsigned n{};
    require(EVP_Digest(segments[3].data.data(),segments[3].data.size(),app_digest.data(),&n,EVP_sha256(),nullptr)==1&&n==32,"App digest failed");
    std::uint32_t total=0,done=0;
    for(const auto& s:segments)total+=static_cast<std::uint32_t>(s.data.size());
    // Bootstrap last, so earlier failures do not leave a bootable partial application.
    for(auto index:{1,2,3,0}){
        check();const auto& s=segments[index];
        protocol.segment(s,[&](std::uint32_t bytes){done+=bytes;if(progress)progress(done,total);});
        require(protocol.md5(s.address,static_cast<std::uint32_t>(s.data.size()))==detail::md5_digest(s.data),"ROM flash readback mismatch");
    }
    require(protocol.md5(0,d.flash_bytes)==detail::expected_flash_md5(d.flash_bytes,segments),
        "Unexpected bytes outside signed firmware regions; recovery required");
    protocol.finish();check();
    const auto fresh=link.reboot_and_verify(60000);
    require(firmware_update::equal(fresh.board,d.board)&&fresh.version==permit.version&&
        firmware_update::equal(fresh.running_digest,app_digest),"First-install post-reboot identity mismatch");
    return fresh;
}
}
