#pragma once
#include "connector_firmware_update.hpp"
#include <atomic>
namespace cd::esp32_first_install {
using firmware_update::Board;using firmware_update::Nonce;using firmware_update::Digest;
namespace w=firmware_update::wire;
using firmware_update::host::require;
constexpr std::uint32_t chip_id=9,max_flash=16*1024*1024;
struct Device{Board board;Nonce nonce;std::uint32_t revision,flash_bytes;bool blank_verified,qualified_usb;};
struct Segment{std::uint32_t address;std::vector<std::uint8_t> data;};
struct Permit{Board board;Nonce nonce;std::uint32_t revision,flash_bytes,version;std::uint64_t issued,expires;std::vector<Segment> segments;};
inline bool matches(const Permit& p,const Device& d){
    return d.qualified_usb&&d.blank_verified&&firmware_update::equal(p.board,d.board)&&
        firmware_update::equal(p.nonce,d.nonce)&&p.revision==d.revision&&p.flash_bytes==d.flash_bytes;
}
inline void image_layout(std::uint32_t flash_bytes,const std::vector<Segment>& segments){
    require((flash_bytes==4194304||flash_bytes==8388608||flash_bytes==max_flash)&&segments.size()==4,"Invalid first-install image profile");
    const std::array<std::uint32_t,4> offsets{0,0x8000,0xe000,0x10000},limits{0x8000,0x1000,0x2000,flash_bytes-0x10000};
    for(std::size_t i=0;i<4;++i)require(segments[i].address==offsets[i]&&!segments[i].data.empty()&&
        segments[i].data.size()<=limits[i],"Unexpected image region");
    for(auto i:{0,3}){
        const auto& b=segments[i].data;
        require(b.size()>=24&&b[0]==0xe9&&b[12]==chip_id&&b[13]==0,"Wrong image chip");
    }
    const auto& t=segments[1].data;
    require(t.size()>=32&&t[0]==0xaa&&t[1]==0x50,"Invalid partition table");
    std::uint32_t app_size=0;
    std::vector<std::pair<std::uint64_t,std::uint64_t>> regions;
    require(t.size()%32==0,"Truncated partition entry");
    for(std::size_t i=0;i+32<=t.size();i+=32){
        const auto magic=w::read16(t.data()+i);
        if(magic==0xffff){
            require(std::all_of(t.begin()+static_cast<std::ptrdiff_t>(i),t.end(),[](auto b){return b==0xff;}),"Invalid partition padding");
            break;
        }
        if(magic==0xebeb){
            std::array<std::uint8_t,16> md5{};unsigned length{};
            require(std::all_of(t.begin()+static_cast<std::ptrdiff_t>(i+2),t.begin()+static_cast<std::ptrdiff_t>(i+16),[](auto b){return b==0xff;})&&
                EVP_Digest(t.data(),i,md5.data(),&length,EVP_md5(),nullptr)==1&&length==16&&
                CRYPTO_memcmp(md5.data(),t.data()+i+16,16)==0&&
                std::all_of(t.begin()+static_cast<std::ptrdiff_t>(i+32),t.end(),[](auto b){return b==0xff;}),
                "Invalid partition table checksum or padding");
            break;
        }
        require(magic==0x50aa,"Unknown partition entry");
        const auto a=w::read32(t.data()+i+4),n=w::read32(t.data()+i+8);
        const auto end=std::uint64_t(a)+n;
        const auto type=t[i+2],subtype=t[i+3];
        require(a>=0x9000&&n>0&&end<=flash_bytes&&a%4096==0&&n%4096==0&&
            (type!=0||a%65536==0),"Partition outside flash or unaligned");
        require(std::none_of(regions.begin(),regions.end(),[&](const auto& region){return a<region.second&&region.first<end;}),
            "Overlapping partition regions");
        regions.emplace_back(a,end);
        if(a<0x10000&&end>0xe000)
            require(type==1&&subtype==0&&a==0xe000&&end==0x10000,"Bootstrap OTA data would overlap another partition");
        if(type==0&&(subtype==0||subtype==0x10)&&a==0x10000){
            require(!app_size,"Duplicate initial app partition");app_size=n;
        }
    }
    require(app_size&&((segments[3].data.size()+4095)/4096)*4096<=app_size,"Application exceeds partition");
}
inline void layout(const Permit& p){
    require(firmware_update::nonzero(p.board)&&firmware_update::nonzero(p.nonce)&&
        p.version>0&&p.issued>0&&p.expires>p.issued&&p.expires-p.issued<=300,"Invalid first-install permit");
    image_layout(p.flash_bytes,p.segments);
}
inline void put64(std::uint8_t* p,std::uint64_t n){for(unsigned i=0;i<8;++i)p[i]=static_cast<std::uint8_t>(n>>(8*i));}
inline std::array<std::uint8_t,252> signing_bytes(const Permit& p){
    layout(p);
    std::array<std::uint8_t,252> b{};
    std::memcpy(b.data(),"CDFI1MAN",8);std::copy(p.board.begin(),p.board.end(),b.begin()+8);
    std::copy(p.nonce.begin(),p.nonce.end(),b.begin()+24);
    w::put32(b.data()+56,chip_id);w::put32(b.data()+60,p.revision);w::put32(b.data()+64,p.flash_bytes);w::put32(b.data()+68,p.version);
    put64(b.data()+72,p.issued);put64(b.data()+80,p.expires);w::put32(b.data()+88,4);
    for(std::size_t i=0;i<4;++i){
        const auto& s=p.segments[i];auto* out=b.data()+92+40*i;
        w::put32(out,s.address);w::put32(out+4,static_cast<std::uint32_t>(s.data.size()));
        unsigned n{};require(EVP_Digest(s.data.data(),s.data.size(),out+8,&n,EVP_sha256(),nullptr)==1&&n==32,"SHA256 unavailable");
    }
    return b;
}
class Verified {
    Permit permit_;
    std::atomic<bool> used_{false};
    explicit Verified(Permit p):permit_(std::move(p)){}
public:
    Verified(const Verified&)=delete;Verified& operator=(const Verified&)=delete;
    static std::unique_ptr<Verified> verify(const Permit& p,std::span<const std::uint8_t> sig,EVP_PKEY& key,
        const Device& d,std::uint64_t now,const std::function<bool()>& owner){
        const auto bits=EVP_PKEY_bits(&key);
        require(owner&&owner()&&matches(p,d)&&now>=p.issued&&now<p.expires&&
            EVP_PKEY_base_id(&key)==EVP_PKEY_RSA&&bits>=2048&&bits<=4096&&
            sig.size()==static_cast<std::size_t>((bits+7)/8),"First-install admission denied");
        layout(p);Permit copy=p;const auto canonical=signing_bytes(copy);
        std::unique_ptr<EVP_MD_CTX,decltype(&EVP_MD_CTX_free)> ctx(EVP_MD_CTX_new(),&EVP_MD_CTX_free);
        EVP_PKEY_CTX* k=nullptr;
        require(ctx&&EVP_DigestVerifyInit(ctx.get(),&k,EVP_sha256(),nullptr,&key)==1&&k&&
            EVP_PKEY_CTX_set_rsa_padding(k,RSA_PKCS1_PADDING)==1&&
            EVP_DigestVerify(ctx.get(),sig.data(),sig.size(),canonical.data(),canonical.size())==1,"Invalid publisher signature");
        return std::unique_ptr<Verified>(new Verified(std::move(copy)));
    }
    std::vector<Segment> consume(std::uint64_t now,const std::function<bool()>& owner,
        const std::function<Device()>& device,const std::function<bool(const Nonce&)>& consume_nonce){
        require(!used_.exchange(true),"Permit already used");
        require(owner&&owner()&&device&&now>=permit_.issued&&now<permit_.expires&&matches(permit_,device()),"First-install admission no longer valid");
        require(consume_nonce&&consume_nonce(permit_.nonce),"Nonce unavailable or reused");
        return permit_.segments;
    }
};
}
