#include "recovery_bundle.hpp"
#include "native_evidence_io.hpp"
#include <set>
#include <stdexcept>

namespace cd::recovery {
namespace {
namespace fs=std::filesystem;
using V=json::Value;
using Object=V::Object;
using Snapshot=evidenceio::Snapshot;
constexpr std::size_t max_report=8u*1024u*1024u;
void require(bool ok,const char* why){if(!ok)throw std::invalid_argument(why);}
V str(std::string_view s){return V{std::string(s)};}
V num(std::uint64_t n){return V{json::Integer{std::to_string(n)}};}
V flag(bool b){return V{b};}
V field(const V& v,std::string_view key){const auto* p=v.find(key);return p?*p:V{};}
void equal(const V& actual,const V& expected,std::string_view label){
    if(json::serialize(actual)!=json::serialize(expected))
        throw std::invalid_argument("Recovery report differs: "+std::string(label));
}
void hash_equal(const V& actual,const V& expected,std::string_view label){
    equal(str(normalize_digest(actual.string())),str(normalize_digest(expected.string())),label);
}
void flags(const V& report){
    for(auto key:{"physicalVehicleVerified","restoreAuthorized","physicalEcuConnected","authenticated","physicalRestoreQualified"})
        if(const auto* v=report.find(key))equal(*v,flag(false),key);
    equal(report.at("physicalVehicleVerified"),flag(false),"physicalVehicleVerified");
    equal(report.at("restoreAuthorized"),flag(false),"restoreAuthorized");
}
void sectors(const V& declared,const V& fresh,bool android){
    const auto& rows=declared.array();const auto& source=fresh.array();
    require(rows.size()==source.size(),"Recovery sector count differs");
    std::map<SectorKey,const V*> available;
    for(const auto& row:source)
        require(available.emplace(SectorKey{row.at("region").string(),row.at("address").unsigned_integer()},&row).second,
            "Duplicate source sector");
    for(const auto& row:rows){
        const auto address=row.at("address").unsigned_integer();
        const auto region=android?row.at("region").string():std::string("E39_MAIN_FLASH");
        const auto i=available.find({region,address});
        require(i!=available.end(),"Unexpected or repeated recovery sector");
        equal(row.at("length"),i->second->at("length"),"sector length");
        hash_equal(row.at(android?"sha256":"originalSha256"),i->second->at("original_sha256"),"sector original bytes");
        hash_equal(row.at("envelopeSha256"),i->second->at("envelope_sha256"),"sector envelope");
        available.erase(i);
    }
    require(available.empty(),"Missing recovery sectors");
}
void verified(const V& result){
    if(!result.at("verified").boolean())
        throw std::invalid_argument("Independent recovery inspection failed: "+result.at("problem").string());
}
V android_report(const V& report,const fs::path& journal,const std::optional<fs::path>& original,
    const std::optional<std::string>& vin,const Current& current){
    require(!original,"Android recovery has no generic original BIN mapping");
    equal(report.at("verified"),flag(true),"verified");
    equal(report.at("snapshotAlgorithm"),str("SHA256_JOURNAL_AND_ENVELOPES_V1"),"snapshot algorithm");
    equal(report.at("sourceRevalidatedBeforePublication"),flag(true),"source revalidated before publication");
    const auto& identity=report.at("identity");
    Options options;options.platform="android";options.current=current;
    options.android=AndroidIdentity{identity.at("family").string(),identity.at("controller").string(),
        identity.at("firmware").string(),identity.at("vin").string()};
    options.android->validate();options.expected_vin=vin;
    options.expected_snapshot=normalize_digest(report.at("snapshotSha256").string());
    const auto fresh=inspect_bundle(journal,options);verified(fresh);
    hash_equal(report.at("journalSha256"),fresh.at("journal_sha256"),"journal");
    equal(report.at("expectedSectors"),fresh.at("expected_sectors"),"expected sectors");
    equal(report.at("verifiedBytes"),fresh.at("verified_bytes"),"verified bytes");
    const auto& audit=report.at("journalAudit");const auto& actual=fresh.at("journal_audit");
    for(const auto& [exported,source]:std::initializer_list<std::pair<const char*,const char*>>{
        {"valid","sequence_valid"},{"records","records"},{"lastStage","last_stage"},{"baselineSectors","baseline_sectors"},
        {"verifiedSectors","verified_sectors"},{"finalReadbackSectors","final_readback_sectors"},
        {"completionRecorded","completion_recorded"},{"recoveryDisposition","recovery_disposition"}})
        equal(field(audit,exported),actual.at(source),exported);
    equal(field(report,"uncertainAddress"),actual.at("uncertain_address"),"uncertain address");
    equal(field(report,"uncertainRegion"),actual.at("uncertain_region"),"uncertain region");
    equal(report.at("journalDisposition"),actual.at("recovery_disposition"),"journal disposition");
    sectors(report.at("sectors"),fresh.at("sectors"),true);
    return fresh;
}
std::string_view windows_state(std::string_view s){
    if(s=="RECOVERY_REQUIRED")return "RecoveryRequired";
    if(s=="COMPLETED")return "Completed";
    if(s=="INTERRUPTED")return "Interrupted";
    throw std::invalid_argument("Unknown Windows recovery disposition");
}
V windows_report(const V& report,const fs::path& journal,const std::optional<fs::path>& original,
    const std::optional<std::string>& vin,const Current& current){
    const auto& target=report.at("target");const auto& backup=report.at("backup");const auto& audit=report.at("journal");
    equal(target.at("verified"),flag(true),"target verified");equal(backup.at("verified"),flag(true),"backup verified");
    const auto declared_vin=target.at("vin").string();const auto osid=target.at("osId").unsigned_integer();
    require(osid>0&&osid<=UINT32_MAX,"Invalid declared OSID");
    if(vin)require(*vin==declared_vin,"Expected VIN differs");
    const auto image=field(report,"originalBin");
    if(!image.null()){
        equal(image.at("verified"),flag(true),"original BIN verified");
        require(original.has_value(),"Original BIN required to reproduce comparison");
    }else require(!original&&field(report,"originalBinName").null(),"Original BIN was not assessed in the imported report");
    Options options;options.platform="windows";options.current=current;options.expected_vin=declared_vin;
    options.expected_osid=static_cast<std::uint32_t>(osid);options.original_bin=original;
    options.expected_snapshot=normalize_digest(backup.at("snapshotSha256").string());
    const auto fresh=inspect_bundle(journal,options);verified(fresh);
    const auto& actual=fresh.at("identity");const auto& state=fresh.at("journal_audit");
    equal(target.at("family"),actual.at("family"),"ECU family");
    hash_equal(target.at("metadataSnapshotSha256"),actual.at("metadata_sha256"),"target metadata");
    hash_equal(target.at("originalImageSha256"),actual.at("original_image_sha256"),"original image");
    hash_equal(audit.at("sha256"),fresh.at("journal_sha256"),"journal");
    equal(backup.at("expectedSectors"),fresh.at("expected_sectors"),"expected sectors");
    equal(backup.at("verifiedBytes"),fresh.at("verified_bytes"),"verified bytes");
    equal(audit.at("state"),str(windows_state(state.at("recovery_disposition").string())),"journal state");
    equal(audit.at("sequenceValid"),state.at("sequence_valid"),"journal sequence");
    equal(field(audit,"possiblyIncompleteAddress"),state.at("uncertain_address"),"uncertain address");
    equal(audit.at("lastPhase"),state.at("last_stage"),"last phase");
    for(const auto& [exported,source]:std::initializer_list<std::pair<const char*,const char*>>{
        {"preparedSectors","baseline_sectors"},{"writtenSectors","verified_sectors"},{"finalReadbackSectors","final_readback_sectors"}})
        equal(audit.at(exported),state.at("sequence_valid").boolean()?state.at(source):num(0),exported);
    sectors(backup.at("sectors"),fresh.at("sectors"),false);
    if(!image.null()){
        const auto& compared=fresh.at("original_bin");
        equal(compared.at("verified"),flag(true),"independent BIN comparison");
        equal(image.at("verifiedSectors"),compared.at("verified_sectors"),"BIN sectors");
        equal(image.at("verifiedBytes"),compared.at("verified_bytes"),"BIN bytes");
        hash_equal(image.at("snapshotSha256"),fresh.at("snapshot_sha256"),"BIN snapshot");
        hash_equal(image.at("metadataSnapshotSha256"),actual.at("metadata_sha256"),"BIN metadata");
        hash_equal(image.at("originalImageSha256"),compared.at("sha256"),"BIN SHA-256");
        equal(field(image,"failedSectorAddress"),V{},"failed BIN sector");
    }
    return fresh;
}
Snapshot read(const fs::path& path,const Current& current){
    require_current(current);
    Snapshot out;const auto ok=evidenceio::read_snapshot(path.c_str(),max_report,out,false,current);
    require_current(current);require(ok,"Cannot read bounded recovery assessment");
    return out;
}
}
json::Value verify_recovery_report(const fs::path& path,const fs::path& journal,
    std::optional<fs::path> original_bin,std::optional<std::string> expected_vin,Current current){
    const auto raw=read(path,current);
    const auto declared=json::parse({reinterpret_cast<const char*>(raw.bytes.get()),raw.length},max_report);
    flags(declared);
    const auto schema=declared.at("schema").string();
    V fresh;
    if(schema=="camarodiag-ecu-recovery-inspection-v1")fresh=android_report(declared,journal,original_bin,expected_vin,current);
    else if(schema=="camarodiag-offline-e39-recovery-assessment-v1")fresh=windows_report(declared,journal,original_bin,expected_vin,current);
    else throw std::invalid_argument("Unsupported recovery assessment schema");
    require(evidenceio::same_snapshot(raw,read(path,current)),"Recovery report changed during inspection");
    require_current(current);
    auto result=fresh.object();
    result["schema"]=str("camarodiag-offline-recovery-report-verification-v1");
    result["source_schema"]=str(schema);result["report_sha256"]=str(raw.digest);result["report_matches"]=flag(true);
    result["expected_vin_independently_supplied"]=flag(expected_vin.has_value());
    result["physical_vehicle_verified"]=flag(false);result["restore_authorized"]=flag(false);result["authenticated"]=flag(false);
    return V{std::move(result)};
}
}
