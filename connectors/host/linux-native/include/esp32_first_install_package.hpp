#pragma once
#include "esp32_first_install_rom.hpp"
#include <istream>

namespace cd::esp32_first_install {
inline std::uint64_t read64(const std::uint8_t* p){
    std::uint64_t result{};
    for(unsigned i=0;i<8;++i)result|=std::uint64_t(p[i])<<(8*i);
    return result;
}
inline std::vector<std::uint8_t> exact(std::istream& in,std::size_t n){
    require(n<=max_flash,"Package component bounds");
    std::vector<std::uint8_t> b(n);
    if(n)require(bool(in.read(reinterpret_cast<char*>(b.data()),static_cast<std::streamsize>(n))),"Truncated first-install package");
    return b;
}
class Package {
    Permit permit_;
    std::vector<std::uint8_t> signature_;
    Package(Permit p,std::vector<std::uint8_t> sig):permit_(std::move(p)),signature_(std::move(sig)){}
public:
    static Package read(std::istream& in){
        const auto c=exact(in,252);
        require(std::memcmp(c.data(),"CDFI1MAN",8)==0&&w::read32(c.data()+56)==9&&w::read32(c.data()+88)==4,"Unsupported first-install package");
        const auto cap=w::read32(c.data()+64);
        require(cap==4194304||cap==8388608||cap==16777216,"Unsupported flash capacity");
        const std::array<std::uint32_t,4> offsets{0,0x8000,0xe000,0x10000},limits{0x8000,0x1000,0x2000,cap-0x10000};
        std::array<std::uint32_t,4> sizes{};
        for(std::size_t i=0;i<4;++i){
            sizes[i]=w::read32(c.data()+96+40*i);
            require(w::read32(c.data()+92+40*i)==offsets[i]&&sizes[i]>0&&sizes[i]<=limits[i],"Invalid package component region");
        }
        const auto len=exact(in,2);const auto n=w::read16(len.data());
        require(n>=256&&n<=512,"Invalid signature size");
        auto sig=exact(in,n);
        Permit p{};
        std::copy_n(c.data()+8,16,p.board.begin());std::copy_n(c.data()+24,32,p.nonce.begin());
        p.revision=w::read32(c.data()+60);p.flash_bytes=cap;p.version=w::read32(c.data()+68);
        p.issued=read64(c.data()+72);p.expires=read64(c.data()+80);
        for(std::size_t i=0;i<4;++i){
            auto b=exact(in,sizes[i]);Digest digest{};unsigned size{};
            require(EVP_Digest(b.data(),b.size(),digest.data(),&size,EVP_sha256(),nullptr)==1&&size==32&&
                CRYPTO_memcmp(digest.data(),c.data()+100+40*i,32)==0,"Package component digest mismatch");
            p.segments.push_back({offsets[i],std::move(b)});
        }
        require(in.peek()==std::char_traits<char>::eof()&&in.eof()&&!in.bad(),"Trailing or unreadable package bytes");
        const auto canonical=signing_bytes(p);
        require(CRYPTO_memcmp(canonical.data(),c.data(),canonical.size())==0,"Noncanonical package");
        return Package(std::move(p),std::move(sig));
    }
    struct Details{Board board;std::uint32_t version,revision,flash_bytes;std::uint64_t issued,expires;
        std::array<std::size_t,4> component_bytes;};
    Details details()const{
        Details d{permit_.board,permit_.version,permit_.revision,permit_.flash_bytes,permit_.issued,permit_.expires,{}};
        for(std::size_t i=0;i<4;++i)d.component_bytes[i]=permit_.segments[i].data.size();
        return d;
    }
    std::unique_ptr<Verified> verify(EVP_PKEY& key,const Device& d,std::uint64_t now,const std::function<bool()>& owner)const{
        return Verified::verify(permit_,signature_,key,d,now,owner);
    }
    std::unique_ptr<Verified> verify_pinned(EVP_PKEY& key,const Digest& publisher_pin,const Device& d,
        std::uint64_t now,const std::function<bool()>& owner)const{
        const int length=i2d_PUBKEY(&key,nullptr);
        require(length>0&&length<=8192,"Publisher public key encoding unavailable");
        std::vector<std::uint8_t> encoded(static_cast<std::size_t>(length));auto* cursor=encoded.data();
        require(i2d_PUBKEY(&key,&cursor)==length,"Publisher public key encoding failed");
        Digest digest{};unsigned n{};
        require(EVP_Digest(encoded.data(),encoded.size(),digest.data(),&n,EVP_sha256(),nullptr)==1&&
            n==digest.size()&&firmware_update::equal(publisher_pin,digest),"Untrusted first-install publisher");
        return verify(key,d,now,owner);
    }
    // Trust pin is independent of the signed package and qualified ROM transport.
    Identity install(QualifiedRomLink& link,EVP_PKEY& key,const Digest& publisher_pin,
        const std::function<std::uint64_t()>& now,const std::function<bool()>& owner,
        const std::function<bool(const Nonce&)>& consume,
        const std::function<bool()>& confirm,const std::function<void(std::uint32_t,std::uint32_t)>& progress={})const{
        try{
            require(owner&&owner()&&link.current(),"Owner or qualified USB admission lost");
            require(bool(now),"Trusted clock unavailable");
            (void)verify_pinned(key,publisher_pin,link.inspection(),now(),owner);
            require(owner()&&link.current(),"Owner or qualified USB admission lost");
        }catch(...){link.close();throw;}
        return cd::esp32_first_install::install(link,permit_,signature_,key,now,owner,consume,confirm,progress);
    }
};
}
