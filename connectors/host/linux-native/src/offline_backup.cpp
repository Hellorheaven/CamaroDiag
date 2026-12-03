#include "offline_backup.hpp"
#include "native_evidence_io.hpp"
#include <algorithm>
#include <stdexcept>
#include <utility>
namespace cd::offline_backup {
namespace {
using V=json::Value;
using Object=V::Object;
using cd::evidenceio::Snapshot;
using cd::evidenceio::DigestSnapshot;
void require(bool ok,const char* why){if(!ok)throw std::invalid_argument(why);}
bool nonblank(std::string_view s){return s.find_first_not_of(" \t\r\n\v\f")!=std::string_view::npos;}
bool digest_valid(std::string_view s){
    return s.size()==64&&std::all_of(s.begin(),s.end(),[](char c){return(c>='0'&&c<='9')||(c>='a'&&c<='f');});
}
std::string hash(std::span<const std::uint8_t> bytes){
    char digest[65]{};
    if(!cd::evidenceio::sha256(bytes,digest))throw std::runtime_error("Backup SHA-256 failed");
    return digest;
}
V str(std::string_view s){return V{std::string(s)};}
V number(std::uint64_t n){return V{json::Integer{std::to_string(n)}};}
V boolean(bool b){return V{b};}
struct Paths{
    std::filesystem::path binary,metadata;
    explicit Paths(const std::filesystem::path& prefix):binary(prefix),metadata(prefix){
        require(!prefix.empty()&&!prefix.filename().empty(),"Backup prefix required");
        binary.replace_extension(".bin");metadata.replace_extension(".json");
    }
};
void absent(const std::filesystem::path& path){
    std::error_code ec;
    const auto status=std::filesystem::symlink_status(path,ec);
    if(status.type()!=std::filesystem::file_type::not_found||
       (ec&&ec!=std::errc::no_such_file_or_directory))
        throw std::runtime_error("Original backup files must not be overwritten");
}
Snapshot metadata_snapshot(const Paths& p){
    Snapshot out{};
    require(cd::evidenceio::read_snapshot(p.metadata.c_str(),max_manifest_bytes,out),
        "Manifest missing, unsafe or exceeds 64 KiB");
    return out;
}
DigestSnapshot image_snapshot(const Paths& p,const Manifest& manifest){
    DigestSnapshot out{};
    require(cd::evidenceio::digest_snapshot(p.binary.c_str(),manifest.region_length,out)&&
        out.length==manifest.region_length,"Image size disagrees with manifest");
    require(manifest.image_sha256==out.digest,"Backup integrity failure");
    return out;
}
}
void Manifest::validate()const{
    require(schema==1&&region_length>0,"Invalid schema or image length");
    require(nonblank(target)&&nonblank(source),"Missing backup metadata");
    require(digest_valid(image_sha256),"Invalid SHA-256 digest format");
    require(declared_capacity>0&&region_offset<=declared_capacity&&
        region_length<=declared_capacity-region_offset,"Invalid memory coverage");
    require(!secondary_read_matched||*secondary_read_matched,"Unsupported secondary read claim");
    require(complete_coverage==(region_offset==0&&region_length==declared_capacity),"Contradictory complete-coverage flag");
    require(!physical_origin_verified&&!restoration_verified,"Offline bundle cannot certify physical origin or restoration");
}
Manifest backup_manifest(std::string target,std::uint64_t capacity,std::uint64_t offset,
    std::span<const std::uint8_t> image,std::optional<std::span<const std::uint8_t>> secondary,std::string source){
    // A shorter verification span must never be accessed past its bound.
    // Compare sizes first; equal-length comparisons remain byte-exact.
    if(secondary)require(image.size()==secondary->size()&&
        std::equal(image.begin(),image.end(),secondary->begin(),secondary->end()),
        "Secondary read disagrees");
    Manifest m;
    m.target=std::move(target);m.declared_capacity=capacity;m.region_offset=offset;m.region_length=image.size();
    m.image_sha256=hash(image);m.secondary_read_matched=secondary?std::optional<bool>{true}:std::nullopt;
    m.complete_coverage=offset==0&&image.size()==capacity;m.source=std::move(source);
    m.validate();return m;
}
json::Value manifest_json(const Manifest& m){
    m.validate();
    return V{Object{{"schema",number(m.schema)},{"target",str(m.target)},{"declared_capacity",number(m.declared_capacity)},
        {"region_offset",number(m.region_offset)},{"region_length",number(m.region_length)},{"image_sha256",str(m.image_sha256)},
        {"secondary_read_matched",m.secondary_read_matched?boolean(*m.secondary_read_matched):V{}},
        {"complete_coverage",boolean(m.complete_coverage)},{"source",str(m.source)},
        {"physical_origin_verified",boolean(false)},{"restoration_verified",boolean(false)}}};
}
Manifest parse_manifest(const json::Value& v){
    // Historical dataclass accepts omitted fields only for the two default
    // false provenance flags. Reject unknown or duplicate JSON keys.
    json::fields(v,{"schema","target","declared_capacity","region_offset","region_length","image_sha256",
        "secondary_read_matched","complete_coverage","source"},{"physical_origin_verified","restoration_verified"});
    Manifest m;
    m.schema=v.at("schema").unsigned_integer();m.target=v.at("target").string();
    m.declared_capacity=v.at("declared_capacity").unsigned_integer();m.region_offset=v.at("region_offset").unsigned_integer();
    m.region_length=v.at("region_length").unsigned_integer();m.image_sha256=v.at("image_sha256").string();
    const auto& secondary=v.at("secondary_read_matched");
    if(!secondary.null())m.secondary_read_matched=secondary.boolean();
    m.complete_coverage=v.at("complete_coverage").boolean();m.source=v.at("source").string();
    if(const auto* p=v.find("physical_origin_verified"))m.physical_origin_verified=p->boolean();
    if(const auto* p=v.find("restoration_verified"))m.restoration_verified=p->boolean();
    m.validate();return m;
}
Manifest verify_bundle(const std::filesystem::path& prefix){
    const Paths p(prefix);
    const auto first=metadata_snapshot(p);
    const auto m=parse_manifest(json::parse({reinterpret_cast<const char*>(first.bytes.get()),first.length},max_manifest_bytes));
    const auto image=image_snapshot(p,m);
    require(first.device!=image.device||first.inode!=image.inode,"Distinct backup components required");
    const auto image_again=image_snapshot(p,m);
    const auto second=metadata_snapshot(p);
    require(cd::evidenceio::same_snapshot(first,second)&&cd::evidenceio::same_digest_snapshot(image,image_again),
        "Backup components changed during verification");
    return m;
}
void write_bundle(const std::filesystem::path& prefix,std::span<const std::uint8_t> image,const Manifest& manifest){
    manifest.validate();
    const auto expected=backup_manifest(manifest.target,manifest.declared_capacity,manifest.region_offset,image,
        manifest.secondary_read_matched?std::optional{image}:std::nullopt,manifest.source);
    require(expected==manifest,"Untrusted or inconsistent backup metadata");
    const auto payload=json::serialize(manifest_json(manifest),max_manifest_bytes-1)+"\n";
    require(payload.size()<=max_manifest_bytes,"Manifest exceeds 64 KiB");
    const Paths p(prefix);
    absent(p.binary);absent(p.metadata);
    if(!p.binary.parent_path().empty())std::filesystem::create_directories(p.binary.parent_path());
    cd::evidenceio::ReservedOutput binary(p.binary.c_str());
    if(!binary.persist(image)||!binary.preserved(image))throw std::runtime_error("Backup image persistence failed");
    // Reserve the manifest only after the image is durably persisted.
    cd::evidenceio::ReservedOutput metadata(p.metadata.c_str());
    const std::span<const std::uint8_t> json_bytes{reinterpret_cast<const std::uint8_t*>(payload.data()),payload.size()};
    if(!metadata.persist(json_bytes)||verify_bundle(prefix)!=manifest||!binary.preserved(image)||!metadata.preserved(json_bytes))
        throw std::runtime_error("Backup manifest readback differs");
    const bool meta_closed=metadata.finish();
    const bool bin_closed=binary.finish();
    if(!meta_closed||!bin_closed)throw std::runtime_error("Backup descriptor retirement failed");
}
}
