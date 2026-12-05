#include "recovery_bundle.hpp"
#include "native_evidence_io.hpp"
#include "doip_archive.hpp"
#include <algorithm>
#include <set>
#include <stdexcept>
#include <sys/stat.h>

namespace cd::recovery {
namespace {
using V=json::Value;
using Object=V::Object;
using Array=V::Array;
using Snapshot=evidenceio::Snapshot;
using DigestSnapshot=evidenceio::DigestSnapshot;
namespace fs=std::filesystem;
constexpr std::uint64_t max_total=512u*1024u*1024u;
void require(bool ok,const char* why){if(!ok)throw std::invalid_argument(why);}
V str(std::string_view s){return V{std::string(s)};}
V num(std::uint64_t n){return V{json::Integer{std::to_string(n)}};}
V flag(bool b){return V{b};}
std::string upper_digest(std::string_view input){
    auto s=normalize_digest(input);
    for(auto& c:s)if(c>='a'&&c<='f')c=static_cast<char>(c-'a'+'A');
    return s;
}
Snapshot read(const fs::path& path,std::size_t limit,const Current& current){
    require_current(current);
    Snapshot result;
    if(!evidenceio::read_snapshot(path.c_str(),limit,result,false,current)){
        require_current(current);
        throw std::invalid_argument("Expected regular nonempty bounded file: "+path.filename().string());
    }
    require_current(current);
    return result;
}
std::string_view text(const Snapshot& snapshot){
    return {reinterpret_cast<const char*>(snapshot.bytes.get()),snapshot.length};
}
std::span<const std::uint8_t> bytes(const Snapshot& snapshot){return {snapshot.bytes.get(),snapshot.length};}
DigestSnapshot stamp(const Snapshot& s){
    DigestSnapshot d{};
    d.length=s.length;d.device=s.device;d.inode=s.inode;d.modified=s.modified;d.changed=s.changed;
    std::copy_n(s.digest,65,d.digest);return d;
}
void unchanged(const fs::path& path,const DigestSnapshot& expected,std::uint64_t maximum,const Current& current){
    require_current(current);
    DigestSnapshot now{};
    const auto read_ok=evidenceio::digest_snapshot(path.c_str(),maximum,now,current);
    require_current(current);
    require(read_ok&&evidenceio::same_digest_snapshot(expected,now),"Recovery source changed after inspection");
}
struct Directory {
    dev_t device{};ino_t inode{};mode_t mode{};
    timespec modified{},changed{};
    std::vector<std::string> names;
};
bool equal_time(timespec a,timespec b){return a.tv_sec==b.tv_sec&&a.tv_nsec==b.tv_nsec;}
bool same_directory(const Directory& a,const Directory& b){
    return a.device==b.device&&a.inode==b.inode&&a.mode==b.mode&&
        equal_time(a.modified,b.modified)&&equal_time(a.changed,b.changed)&&a.names==b.names;
}
Directory directory_stamp(const fs::path& path){
    struct stat s{};
    require(lstat(path.c_str(),&s)==0&&S_ISDIR(s.st_mode),"Missing or linked original-sector directory");
    return {s.st_dev,s.st_ino,s.st_mode,s.st_mtim,s.st_ctim,{}};
}
Directory inventory(const fs::path& path,std::size_t count,const Current& current){
    require_current(current);
    auto first=directory_stamp(path);
    for(const auto& entry:fs::directory_iterator(path)){
        require_current(current);
        require(first.names.size()<count&&first.names.size()<max_sectors&&
            entry.symlink_status().type()==fs::file_type::regular,"Unexpected or linked original-sector entry");
        const auto name=entry.path().filename().string();
        require(json::valid_text(name,4096),"Invalid original-sector filename");
        first.names.push_back(name);
    }
    std::sort(first.names.begin(),first.names.end());
    require(first.names.size()==count&&std::adjacent_find(first.names.begin(),first.names.end())==first.names.end(),
        "Sector inventory incomplete");
    require_current(current);
    auto after=directory_stamp(path);after.names=first.names;
    require(same_directory(first,after),"Sector inventory changed");
    return first;
}
V android_identity(const AndroidIdentity& i){
    return V{Object{{"family",str(i.family)},{"controller",str(i.controller)},{"firmware",str(i.firmware)},{"vin",str(i.vin)}}};
}
V windows_identity(const Snapshot& metadata,const Options& options){
    const auto v=json::parse(text(metadata),16384);
    json::fields(v,{"Schema","Utc","Family","ExpectedVin","ExpectedOsId","ProfileSha256","DriverSha256",
        "RegistryView","OriginalSha256","TargetSha256","KernelSha256"});
    require(v.at("Schema").unsigned_integer()==1,"Invalid Windows E39 metadata schema");
    const auto& family=v.at("Family").string();const auto& registry=v.at("RegistryView").string();
    const auto& vin=v.at("ExpectedVin").string();const auto osid=v.at("ExpectedOsId").unsigned_integer();
    require((family=="E39"||family=="E39A")&&(registry=="Registry32"||registry=="Registry64")&&
        valid_vin(vin)&&osid>0&&osid<=UINT32_MAX,"Invalid declared E39 identity");
    require((!options.expected_vin||*options.expected_vin==vin)&&(!options.expected_osid||*options.expected_osid==osid),
        "Declared Windows target does not match expected identity");
    // Shared strict ISO timestamp parser; no inferred timezone.
    doip_archive::validate_timestamp(v.at("Utc").string());
    for(const auto key:{"ProfileSha256","DriverSha256","OriginalSha256","TargetSha256","KernelSha256"})
        (void)normalize_digest(v.at(key).string());
    return V{Object{{"family",str(family)},{"vin",str(vin)},{"osid",num(osid)},
        {"original_image_sha256",str(normalize_digest(v.at("OriginalSha256").string()))},
        {"metadata_sha256",str(metadata.digest)},{"declared_identity_matches",
            options.expected_vin||options.expected_osid?flag(true):V{}}}};
}
}
json::Value inspect_bundle(const fs::path& journal,Options options){
    const bool android=options.platform=="android";
    require(android||options.platform=="windows","Select explicit recovery journal platform");
    require(android?(options.android.has_value()&&!options.original_bin&&!options.expected_osid):!options.android,
        "Invalid recovery target options");
    if(options.expected_vin)require(valid_vin(*options.expected_vin),"Invalid expected VIN");
    if(options.expected_osid)require(*options.expected_osid!=0,"Invalid expected OSID");
    if(options.expected_snapshot)options.expected_snapshot=upper_digest(*options.expected_snapshot);
    Object report{{"schema",str("camarodiag-offline-recovery-bundle-v1")},{"platform",str(android?"ANDROID":"WINDOWS")},
        {"journal_name",str(journal.filename().string())},{"identity",V{}},{"journal_sha256",V{}},{"snapshot_sha256",V{}},
        {"snapshot_algorithm",str("SHA256_JOURNAL_AND_ENVELOPES_V1")},{"journal_audit",V{}},{"expected_sectors",V{}},
        {"sectors",V{Array{}}},{"verified_bytes",num(0)},{"verified",flag(false)},
        {"expected_snapshot_sha256",options.expected_snapshot?str(*options.expected_snapshot):V{}},{"snapshot_matches",V{}},
        {"original_bin",V{}},{"problem",V{}},{"physical_vehicle_verified",flag(false)},
        {"physical_restore_qualified",flag(false)},{"restore_authorized",flag(false)},{"authenticated",flag(false)}};
    bool cancelled=false;
    const Current current=[&](){
        if(cancelled)return false;
        try{cancelled=options.current&&!options.current();}
        catch(...){cancelled=true;}
        return !cancelled;
    };
    try{
        const auto raw=read(journal,max_journal,current);
        report["journal_sha256"]=str(raw.digest);
        Journal inspected;
        const fs::path metadata_path=journal.string()+".meta.json",directory=journal.string()+".blocks";
        std::optional<Snapshot> metadata,image;
        std::set<std::pair<dev_t,ino_t>> seen;
        auto unique=[&](const Snapshot& s){
            require(seen.emplace(s.device,s.inode).second,"Aliased original-sector evidence");
        };
        unique(raw);
        if(android){
            options.android->validate();
            require(!options.expected_vin||*options.expected_vin==options.android->vin,"Android expected VIN differs");
            inspected=android_journal(text(raw),*options.android);
            report["journal_audit"]=inspected.audit;
            report["identity"]=android_identity(*options.android);
        }else{
            inspected=windows_journal(text(raw));
            report["journal_audit"]=inspected.audit;
            metadata.emplace(read(metadata_path,16384,current));unique(*metadata);
            report["identity"]=windows_identity(*metadata,options);
            if(options.original_bin){
                image.emplace(read(*options.original_bin,e39_image_bytes,current));unique(*image);
                report["original_bin"]=V{Object{{"name",str(options.original_bin->filename().string())},
                    {"sha256",str(image->digest)},{"verified",flag(false)},{"verified_sectors",num(0)},{"verified_bytes",num(0)}}};
                require(image->length==e39_image_bytes&&report["identity"].at("original_image_sha256").string()==image->digest,
                    "Original BIN length or digest differs from target manifest");
            }
        }
        const auto count=inspected.originals.size();
        report["expected_sectors"]=num(count);
        require(count>0&&count<=max_sectors,"No original-sector evidence");
        const auto names=inventory(directory,count,current);
        const auto limit=android?max_android_block+65536:max_windows_block+1024;
        std::map<std::string,DigestSnapshot> stamps;
        std::map<std::string,std::string> envelopes;
        std::map<SectorKey,std::uint64_t> ranges;
        std::uint64_t total=0,verified_bytes=0;
        auto& sectors=std::get<Array>(report["sectors"].data);
        for(const auto& name:names.names){
            const auto data=read(directory/name,limit,current);unique(data);
            require(data.length<=max_total-total,"Recovery bundle exceeds inspection bound");
            total+=data.length;
            const auto envelope=android?android_envelope(name,bytes(data),*options.android,inspected.originals):
                windows_envelope(name,bytes(data),inspected.originals);
            const auto length=envelope.payload.size();
            require(ranges.emplace(envelope.key,length).second,"Duplicate sector baseline");
            if(image){
                const auto offset=static_cast<std::size_t>(envelope.key.address);
                require(offset<=image->length&&length<=image->length-offset&&
                    std::equal(envelope.payload.begin(),envelope.payload.end(),image->bytes.get()+offset),
                    "Original BIN differs from sector");
            }
            sectors.push_back(V{Object{{"region",str(envelope.key.region)},{"address",num(envelope.key.address)},
                {"length",num(length)},{"original_sha256",str(envelope.original_sha256)},
                {"envelope_sha256",str(data.digest)},{"name",str(name)}}});
            verified_bytes+=length;report["verified_bytes"]=num(verified_bytes);
            if(image){
                auto& original=std::get<Object>(report["original_bin"].data);
                original["verified_sectors"]=num(sectors.size());original["verified_bytes"]=num(verified_bytes);
            }
            stamps.emplace(name,stamp(data));envelopes.emplace(name,data.digest);
        }
        require(ranges.size()==count,"Not every original-sector baseline was matched");
        std::string region;std::uint64_t end=0;
        for(const auto& [key,length]:ranges){
            require_current(current);
            if(key.region!=region){region=key.region;end=0;}
            require(key.address>=end,"Overlapping original-sector ranges");end=key.address+length;
        }
        std::sort(sectors.begin(),sectors.end(),[](const V& a,const V& b){
            const auto& left=a.at("region").string();const auto& right=b.at("region").string();
            return left==right?a.at("address").unsigned_integer()<b.at("address").unsigned_integer():left<right;
        });
        for(const auto& [name,s]:stamps)unchanged(directory/name,s,limit,current);
        require(same_directory(names,inventory(directory,count,current)),"Sector inventory changed after inspection");
        unchanged(journal,stamp(raw),max_journal,current);
        if(metadata)unchanged(metadata_path,stamp(*metadata),16384,current);
        if(image)unchanged(*options.original_bin,stamp(*image),e39_image_bytes,current);
        const auto digest=snapshot_digest(raw.digest,envelopes);
        report["snapshot_sha256"]=str(digest);
        if(options.expected_snapshot){
            const bool match=digest==*options.expected_snapshot;
            report["snapshot_matches"]=flag(match);require(match,"Snapshot fingerprint differs from expected report");
        }
        require_current(current);
        report["verified"]=flag(true);
        if(image)std::get<Object>(report["original_bin"].data)["verified"]=flag(true);
    }catch(const std::exception& e){report["problem"]=str(cancelled?"CANCELLED":e.what());}
    return V{std::move(report)};
}
void validate_output(const fs::path& output,std::span<const fs::path> journals,std::span<const fs::path> additional){
    const auto normalized=[](const fs::path& path){return fs::weakly_canonical(fs::absolute(path));};
    const auto destination=normalized(output);
    for(const auto& journal:journals){
        require(destination!=normalized(journal)&&
            destination!=normalized(journal.string()+".meta.json"),"Output aliases recovery input");
        const auto blocks=normalized(journal.string()+".blocks");
        for(auto parent=destination;;parent=parent.parent_path()){
            require(parent!=blocks,"Output must remain outside original-sector directory");
            if(parent==parent.parent_path())break;
        }
    }
    for(const auto& input:additional)
        require(destination!=normalized(input),"Output aliases original evidence");
}
}
