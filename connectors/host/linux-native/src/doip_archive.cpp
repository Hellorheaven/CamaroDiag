#include "doip_archive.hpp"
#include "native_evidence_io.hpp"
#include <openssl/evp.h>
#include <zlib.h>
#include <algorithm>
#include <array>
#include <cstring>
#include <memory>
#include <stdexcept>
namespace cd::doip_archive {
namespace {
using Bytes=std::span<const std::uint8_t>;
using V=json::Value;
using Object=V::Object;
constexpr std::size_t max_zip=2u*max_region_bytes+1024u*1024u;
void require(bool ok,const char* why){if(!ok)throw std::invalid_argument(why);}
Bytes slice(Bytes bytes,std::size_t start,std::size_t length){
    require(start<=bytes.size()&&length<=bytes.size()-start,"Truncated DoIP ZIP layout");
    return bytes.subspan(start,length);
}
std::uint16_t le16(Bytes b,std::size_t at){
    const auto p=slice(b,at,2);return std::uint16_t(p[0])|(std::uint16_t(p[1])<<8);
}
std::uint32_t le32(Bytes b,std::size_t at){
    const auto p=slice(b,at,4);
    return std::uint32_t(p[0])|(std::uint32_t(p[1])<<8)|(std::uint32_t(p[2])<<16)|(std::uint32_t(p[3])<<24);
}
std::string text(Bytes b){return {b.begin(),b.end()};}
V str(std::string_view s){return V{std::string(s)};}
V flag(bool b){return V{b};}
struct Footer{std::size_t start,end;};
Footer footer(Bytes b){
    require(b.size()>=22&&b.size()<=max_zip,"Invalid DoIP ZIP length");
    const auto lower=b.size()>65557?b.size()-65557:0;
    for(std::size_t p=b.size()-22;;--p){
        if(le32(b,p)==0x06054b50&&p+22+le16(b,p+20)==b.size()){
            const auto start=le32(b,p+16),size=le32(b,p+12);
            require(!le16(b,p+4)&&!le16(b,p+6)&&le16(b,p+8)==3&&le16(b,p+10)==3&&
                start<=p&&size==p-start,"Invalid DoIP ZIP central directory");
            return {start,p};
        }
        if(p==lower)break;
    }
    throw std::invalid_argument("Incomplete DoIP ZIP footer");
}
struct Entry{
    std::string name;
    std::uint16_t flags{},method{};
    std::uint32_t crc{},compressed{},size{},local{};
    Bytes data;
};
void extra_fields(Bytes bytes){
    // This bounded format uses classic ZIP only. Declared extra fields may
    // be present but cannot carry ZIP64 size/offset overrides.
    while(!bytes.empty()){
        require(bytes.size()>=4,"Invalid DoIP ZIP extra field");
        const auto id=le16(bytes,0),length=le16(bytes,2);
        require(id!=1&&length<=bytes.size()-4,"Unsupported DoIP ZIP extra field");
        bytes=bytes.subspan(4+length);
    }
}
std::array<Entry,3> directory(Bytes b,const Scope& scope,const Footer& f){
    std::array<Entry,3> entries{};
    std::size_t position=f.start;
    for(auto& e:entries){
        const auto h=slice(b,position,46);
        require(le32(h,0)==0x02014b50,"Invalid DoIP ZIP directory signature");
        e.flags=le16(h,8);e.method=le16(h,10);e.crc=le32(h,16);e.compressed=le32(h,20);
        e.size=le32(h,24);e.local=le32(h,42);
        const auto names=le16(h,28),extra=le16(h,30),comment=le16(h,32);
        require(position<=f.end&&46u+names+extra+comment<=f.end-position,
            "DoIP ZIP directory entry exceeds central boundary");
        e.name=text(slice(b,position+46,names));
        extra_fields(slice(b,position+46+names,extra));
        position+=46u+names+extra+comment;
        const bool manifest=e.name=="manifest.json";
        require(manifest||e.name=="original.bin"||e.name=="verification.bin","Unexpected DoIP ZIP entry");
        const auto limit=manifest?max_profile_bytes:scope.length;
        require(e.size>=1&&e.size<=limit&&(manifest||e.size==limit)&&e.compressed&&
            e.compressed<=max_zip&&e.local<f.start&&le16(h,34)==0&&
            !(e.flags&~0x080eu)&&(e.method==0||e.method==8),"Invalid DoIP archive entry metadata");
        if(e.method==0)require(e.compressed==e.size&&!(e.flags&6),"Invalid stored DoIP ZIP size or flags");
    }
    require(position==f.end,"Unexpected DoIP ZIP directory data");
    for(std::size_t i=0;i<entries.size();++i)for(std::size_t j=0;j<i;++j)
        require(entries[i].name!=entries[j].name&&entries[i].local!=entries[j].local,"Duplicate DoIP ZIP entry");
    std::sort(entries.begin(),entries.end(),[](const auto& a,const auto& c){return a.local<c.local;});
    require(entries.front().local==0,"Unexpected DoIP ZIP prefix");
    return entries;
}
void local_layout(Bytes b,std::array<Entry,3>& entries,std::size_t central){
    for(std::size_t i=0;i<entries.size();++i){
        auto& e=entries[i];
        const std::size_t next=i+1<entries.size()?entries[i+1].local:central;
        const auto h=slice(b,e.local,30);
        const auto names=le16(h,26),extra=le16(h,28);
        require(le32(h,0)==0x04034b50&&le16(h,6)==e.flags&&le16(h,8)==e.method&&
            names==e.name.size()&&text(slice(b,std::size_t(e.local)+30,names))==e.name,
            "Invalid DoIP ZIP local entry");
        extra_fields(slice(b,std::size_t(e.local)+30+names,extra));
        const auto data_start=std::size_t(e.local)+30+names+extra;
        require(data_start<=next&&e.compressed<=next-data_start,"Overlapping DoIP ZIP entries");
        e.data=slice(b,data_start,e.compressed);
        const auto end=data_start+e.compressed;
        const auto match=[&](Bytes fields,std::size_t at){
            return le32(fields,at)==e.crc&&le32(fields,at+4)==e.compressed&&le32(fields,at+8)==e.size;
        };
        if(e.flags&8){
            require(match(h,14)||(!le32(h,14)&&!le32(h,18)&&!le32(h,22)),
                "Unexpected local DoIP ZIP descriptor metadata");
            const auto gap=next-end;
            require(gap==12||(gap==16&&le32(b,end)==0x08074b50),"Incomplete DoIP ZIP data descriptor");
            require(match(b,end+(gap==16?4:0)),"DoIP ZIP descriptor differs from directory");
        }else require(end==next&&match(h,14),"DoIP ZIP local metadata differs from directory");
    }
}
const Entry& named(const std::array<Entry,3>& entries,std::string_view name){
    for(const auto& e:entries)if(e.name==name)return e;
    throw std::invalid_argument("Missing DoIP ZIP entry");
}
class Reader{
    const Entry& entry_;
    z_stream stream_{};
    std::size_t read_{};
    uLong crc_{crc32(0,Z_NULL,0)};
    bool initialized_{},ended_{};
public:
    explicit Reader(const Entry& e):entry_(e){
        if(e.method==8){
            require(inflateInit2(&stream_,-MAX_WBITS)==Z_OK,"Cannot initialize bounded DoIP inflate");
            initialized_=true;
            stream_.next_in=const_cast<Bytef*>(e.data.data());
            stream_.avail_in=static_cast<uInt>(e.data.size());
        }
    }
    ~Reader(){if(initialized_)inflateEnd(&stream_);}
    Reader(const Reader&)=delete;
    Reader& operator=(const Reader&)=delete;
    void read_exact(std::span<std::uint8_t> out){
        require(out.size()<=entry_.size-read_,"Oversized DoIP region");
        if(out.empty())return;
        if(!initialized_)std::copy_n(entry_.data.begin()+static_cast<std::ptrdiff_t>(read_),out.size(),out.begin());
        else{
            require(!ended_,"Truncated DoIP deflate stream");
            stream_.next_out=out.data();stream_.avail_out=static_cast<uInt>(out.size());
            while(stream_.avail_out){
                const auto before_in=stream_.avail_in,before_out=stream_.avail_out;
                const int result=inflate(&stream_,Z_NO_FLUSH);
                if(result==Z_STREAM_END){ended_=true;break;}
                require(result==Z_OK&&(before_in!=stream_.avail_in||before_out!=stream_.avail_out),"Invalid DoIP deflate stream");
            }
            require(stream_.avail_out==0,"Truncated DoIP ZIP entry");
        }
        crc_=crc32(crc_,out.data(),static_cast<uInt>(out.size()));
        read_+=out.size();
    }
    void finish(){
        require(read_==entry_.size,"Incomplete DoIP ZIP entry");
        if(initialized_&&!ended_){
            std::uint8_t extra{};
            stream_.next_out=&extra;stream_.avail_out=1;
            for(;;){
                const auto before=stream_.avail_in;
                const int result=inflate(&stream_,Z_NO_FLUSH);
                require(stream_.avail_out==1,"Oversized DoIP inflated entry");
                if(result==Z_STREAM_END){ended_=true;break;}
                require(result==Z_OK&&stream_.avail_in<before,"Incomplete DoIP deflate stream");
            }
        }
        require((!initialized_||(ended_&&stream_.avail_in==0))&&crc_==entry_.crc,
            "DoIP ZIP CRC or compressed length mismatch");
    }
};
std::string compare_images(const Entry& original,const Entry& verification,std::size_t length){
    Reader a(original),b(verification);
    using Digest=std::unique_ptr<EVP_MD_CTX,decltype(&EVP_MD_CTX_free)>;
    Digest digest(EVP_MD_CTX_new(),EVP_MD_CTX_free);
    require(digest&&EVP_DigestInit_ex(digest.get(),EVP_sha256(),nullptr)==1,"Cannot initialize DoIP SHA-256");
    std::array<std::uint8_t,65536> left{},right{};
    while(length){
        const auto count=std::min(length,left.size());
        a.read_exact(std::span<std::uint8_t>(left).first(count));
        b.read_exact(std::span<std::uint8_t>(right).first(count));
        require(std::equal(left.begin(),left.begin()+static_cast<std::ptrdiff_t>(count),right.begin()),"Independent reads differ");
        require(EVP_DigestUpdate(digest.get(),left.data(),count)==1,"DoIP SHA-256 update failed");
        length-=count;
    }
    a.finish();b.finish();
    std::array<std::uint8_t,EVP_MAX_MD_SIZE> raw{};unsigned size=0;
    require(EVP_DigestFinal_ex(digest.get(),raw.data(),&size)==1&&size==32,"DoIP SHA-256 finalization failed");
    constexpr char alphabet[]="0123456789ABCDEF";
    std::string hex;hex.reserve(64);
    for(unsigned i=0;i<size;++i){hex+=alphabet[raw[i]>>4];hex+=alphabet[raw[i]&15];}
    return hex;
}
bool time_same(const timespec& a,const timespec& b){return a.tv_sec==b.tv_sec&&a.tv_nsec==b.tv_nsec;}
}
json::Value verify_archive(const std::filesystem::path& path,const std::filesystem::path& profile){
    cd::evidenceio::Snapshot raw{},scope_raw{},scope_again{};
    require(cd::evidenceio::read_snapshot(profile.c_str(),max_profile_bytes,scope_raw),"Invalid DoIP profile length");
    const auto scope=parse_profile(json::parse({reinterpret_cast<const char*>(scope_raw.bytes.get()),scope_raw.length},max_profile_bytes));
    require(cd::evidenceio::read_snapshot(path.c_str(),max_zip,raw)&&cd::evidenceio::separate(raw,scope_raw),"Invalid DoIP ZIP input");
    const Bytes bytes{raw.bytes.get(),raw.length};
    const auto f=footer(bytes);
    auto entries=directory(bytes,scope,f);
    local_layout(bytes,entries,f.start);
    const auto& meta=named(entries,"manifest.json");
    std::vector<std::uint8_t> metadata(meta.size);
    {
        Reader reader(meta);reader.read_exact(metadata);reader.finish();
    }
    const auto manifest=json::parse({reinterpret_cast<const char*>(metadata.data()),metadata.size()},max_profile_bytes);
    json::fields(manifest,{"format","transport","coverage","origin","capturedAtUtc","scope","sha256"});
    require(manifest.at("format").string()=="CamaroDiag-DoIP-memory-v1"&&manifest.at("transport").string()=="DoIP"&&
        manifest.at("coverage").string()=="SCOPED_REGION_ONLY"&&manifest.at("origin").string()=="REPORTED_HARDWARE_READ",
        "Invalid DoIP manifest");
    require(parse_manifest_scope(manifest.at("scope"))==scope,"Archive does not match selected ECU profile");
    const auto& timestamp=manifest.at("capturedAtUtc").string();validate_timestamp(timestamp);
    const auto digest=compare_images(named(entries,"original.bin"),named(entries,"verification.bin"),scope.length);
    require(manifest.at("sha256").string()==digest,"Independent reads or SHA-256 mismatch");
    cd::evidenceio::DigestSnapshot again{};
    require(cd::evidenceio::digest_snapshot(path.c_str(),max_zip,again)&&again.length==raw.length&&
        again.device==raw.device&&again.inode==raw.inode&&time_same(again.modified,raw.modified)&&
        time_same(again.changed,raw.changed)&&std::strcmp(again.digest,raw.digest)==0&&
        cd::evidenceio::read_snapshot(profile.c_str(),max_profile_bytes,scope_again)&&
        cd::evidenceio::same_snapshot(scope_raw,scope_again),"DoIP archive or profile changed during verification");
    return V{Object{{"action",str("verify-doip")},{"scope",scope_json(scope)},{"sha256",str(digest)},
        {"captured_at",str(timestamp)},{"archive_integrity_verified",flag(true)},
        {"physical_read_verified",flag(false)},{"write_authorized",flag(false)}}};
}
}
