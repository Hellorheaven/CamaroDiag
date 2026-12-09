#include "recovery_bundle.hpp"
#include "native_evidence_io.hpp"
#include "doip_archive.hpp"
#include <algorithm>
#include <set>
#include <stdexcept>

namespace cd::recovery {
namespace {
namespace fs=std::filesystem;
using V=json::Value;
using Object=V::Object;
using Array=V::Array;
using Snapshot=evidenceio::Snapshot;
constexpr std::string_view offline_history_schema="camarodiag-offline-recovery-history-v1";
// The historical Python writer emitted this spelling; reports on disk may
// still use it even though the historical verifier expected the canonical ID.
constexpr std::string_view python_history_schema="camaradiag-offline-recovery-history-v1";
void require(bool ok,const char* why){if(!ok)throw std::invalid_argument(why);}
V str(std::string_view s){return V{std::string(s)};}
V num(std::uint64_t n){return V{json::Integer{std::to_string(n)}};}
V flag(bool b){return V{b};}
V field(const V& v,std::string_view key){
    if(v.null())return {};
    const auto* p=v.find(key);return p?*p:V{};
}
Snapshot read(const fs::path& path,std::size_t maximum,const Current& current){
    require_current(current);
    Snapshot out;
    const auto ok=evidenceio::read_snapshot(path.c_str(),maximum,out,false,current);
    require_current(current);
    require(ok,"Cannot read bounded recovery evidence");
    return out;
}
std::string_view text(const Snapshot& s){return {reinterpret_cast<const char*>(s.bytes.get()),s.length};}
void compare(const V& a,const V& b,const char* why){
    require(json::serialize(a)==json::serialize(b),why);
}
V signature(const V& bundle){
    Array a;
    for(const auto& row:bundle.at("sectors").array()){
        a.push_back(V{Array{row.at("region"),row.at("address"),row.at("length"),
            row.at("original_sha256"),row.at("envelope_sha256")}});
    }
    return V{std::move(a)};
}
void same_target(const V& a,const V& b){
    compare(a.at("identity"),b.at("identity"),"Recovery snapshot target or metadata differs");
    compare(signature(a),signature(b),"Recovery original sectors or envelopes differ");
}
V summary(const V& bundle,std::size_t ordinal){
    Object o{{"ordinal",num(ordinal)}};
    for(auto key:{"journal_name","journal_sha256","snapshot_sha256","verified","problem","identity","expected_sectors","verified_bytes"})
        o.emplace(key,bundle.at(key));
    const auto& audit=bundle.at("journal_audit");
    for(auto key:{"records","last_stage","sequence_valid","completion_recorded","recovery_disposition","uncertain_address",
        "uncertain_region","final_readback_sectors"})o.emplace(key,field(audit,key));
    o.emplace("written_sectors",field(audit,"verified_sectors"));return V{std::move(o)};
}
std::string_view state(const V& v){
    const auto& s=v.string();
    if(s=="RECOVERY_REQUIRED")return "RecoveryRequired";
    if(s=="COMPLETED")return "Completed";
    if(s=="INTERRUPTED")return "Interrupted";
    throw std::invalid_argument("Unknown Windows recovery disposition");
}
bool silicon_geometry(const Array& rows){
    if(rows.empty())return false;
    const std::map<std::uint64_t,std::uint64_t> low{{0,0x4000},{0x4000,0xc000},{0x10000,0xc000},
        {0x1c000,0x4000},{0x20000,0x10000},{0x30000,0x10000}};
    std::set<std::uint64_t> seen;
    for(const auto& row:rows){
        const auto address=row.at("address").unsigned_integer(),length=row.at("length").unsigned_integer();
        if(!seen.insert(address).second)return false;
        if(address<0x40000){
            const auto i=low.find(address);
            if(i==low.end()||i->second!=length)return false;
        }else if(address>=e39_image_bytes||(address-0x40000)%0x20000||length!=0x20000)return false;
    }
    return true;
}
V native_snapshot(const HistoryDetail& detail,std::size_t ordinal){
    const auto& b=detail.bundle;const auto& audit=b.at("journal_audit");const auto& id=b.at("identity");
    const bool valid=audit.at("sequence_valid").boolean();
    auto count=[&](const char* key){return valid?audit.at(key):num(0);};
    Array sectors;
    for(const auto& row:b.at("sectors").array())
        sectors.push_back(V{Object{{"address",row.at("address")},{"length",row.at("length")},
            {"originalSha256",row.at("original_sha256")},{"envelopeSha256",row.at("envelope_sha256")}}});
    const auto geometry=silicon_geometry(sectors);
    return V{Object{{"ordinal",num(ordinal)},{"journalName",b.at("journal_name")},{"journalBytes",num(detail.journal_bytes)},
        {"records",audit.at("records")},{"journal",V{Object{{"state",str(state(audit.at("recovery_disposition")))},
            {"sequenceValid",flag(valid)},{"preparedSectors",count("baseline_sectors")},{"writtenSectors",count("verified_sectors")},
            {"finalReadbackSectors",count("final_readback_sectors")},{"possiblyIncompleteAddress",audit.at("uncertain_address")},
            {"lastPhase",audit.at("last_stage")},{"sha256",b.at("journal_sha256")}}}},
        {"target",V{Object{{"verified",flag(true)},{"family",id.at("family")},{"vin",id.at("vin")},{"osId",id.at("osid")},
            {"problem",str("")},{"originalImageSha256",id.at("original_image_sha256")},
            {"metadataSnapshotSha256",id.at("metadata_sha256")}}}},
        {"backup",V{Object{{"verified",flag(true)},{"expectedSectors",b.at("expected_sectors")},{"verifiedBytes",b.at("verified_bytes")},
            {"snapshotSha256",b.at("snapshot_sha256")},{"problem",str("")},{"sectors",V{std::move(sectors)}},
            {"siliconGeometryMatches",flag(geometry)}}}}}};
}
V native_projection(const V& history,const std::vector<HistoryDetail>& details){
    require(history.at("verified").boolean()&&history.at("platform").string()=="WINDOWS"&&
        history.at("snapshots").array().size()==details.size(),"Native projection requires verified Windows history");
    Array snapshots,transitions;
    for(std::size_t i=0;i<details.size();++i)snapshots.push_back(native_snapshot(details[i],i+1));
    for(const auto& row:history.at("transitions").array())
        transitions.push_back(V{Object{{"fromOrdinal",row.at("from_ordinal")},{"toOrdinal",row.at("to_ordinal")},
            {"addedBytes",row.at("added_bytes")},{"addedRecords",row.at("added_records")},
            {"originalEnvelopesUnchanged",flag(true)},{"previousState",str(state(row.at("previous_disposition")))},
            {"recordedState",str(state(row.at("recorded_disposition")))}}});
    return V{Object{{"schema",str("camarodiag-windows-recovery-history-v1")},{"verified",flag(true)},
        {"orderedPrefixVerified",flag(true)},{"snapshots",V{std::move(snapshots)}},{"transitions",V{std::move(transitions)}},
        {"latestRecordedState",str(state(history.at("latest_recorded_disposition")))},
        {"latestRecordedUncertainAddress",history.at("latest_recorded_uncertain_address")},
        {"problemCode",V{}},{"failedOrdinal",V{}},{"authenticated",flag(false)},{"physicalVehicleVerified",flag(false)},
        {"currentEcuStateVerified",flag(false)},{"physicalRestoreQualified",flag(false)},{"restoreAuthorized",flag(false)}}};
}
void normalize_native_hashes(V& v){
    if(auto* object=std::get_if<Object>(&v.data)){
        for(auto& [key,value]:*object){
            if(key=="sha256"||key=="snapshotSha256"||key=="originalSha256"||key=="envelopeSha256"||
                key=="originalImageSha256"||key=="metadataSnapshotSha256")
                value=str(normalize_digest(value.string()));
            else normalize_native_hashes(value);
        }
    }else if(auto* array=std::get_if<Array>(&v.data))for(auto& x:*array)normalize_native_hashes(x);
}
template<typename T> T& report_value(V& value){
    auto* typed=std::get_if<T>(&value.data);
    require(typed!=nullptr,"Invalid recovery history field type");
    return *typed;
}
V& report_field(Object& object,const char* key){
    auto item=object.find(key);
    require(item!=object.end(),"Missing recovery history field");
    return item->second;
}
V portable_native(V v,bool imported){
    auto& o=report_value<Object>(v);
    if(imported){
        const auto& stamp=v.at("inspectedAtUtc").string();doip_archive::validate_timestamp(stamp);
        o.erase("inspectedAtUtc");
    }
    auto& rows=report_value<Array>(report_field(o,"snapshots"));
    require(rows.size()>=2&&rows.size()<=8,"Invalid native history snapshots");
    for(auto& row:rows){
        auto& snapshot=report_value<Object>(row);
        const auto& name=row.at("journalName").string();
        require(!name.empty()&&name.size()<=4096,"Missing native journal name");snapshot.erase("journalName");
        auto& backup=report_value<Object>(report_field(snapshot,"backup"));
        auto& sectors=report_value<Array>(report_field(backup,"sectors"));
        require(!sectors.empty()&&sectors.size()<=max_sectors,"Invalid native sector inventory");
        for(const auto& sector:sectors)(void)sector.at("address").unsigned_integer();
        std::sort(sectors.begin(),sectors.end(),[](const V& a,const V& b){
            return a.at("address").unsigned_integer()<b.at("address").unsigned_integer();
        });
    }
    normalize_native_hashes(v);return v;
}
void portable_identity(V& value){
    auto& o=report_value<Object>(value);
    if(auto i=o.find("declared_identity_matches");i!=o.end()){
        require(i->second.null()||i->second.boolean(),"Invalid declared identity comparison");o.erase(i);
    }
}
V portable_history(V v){
    auto& o=report_value<Object>(v);portable_identity(report_field(o,"identity"));
    // The caller already validated the exact supported schema identifier. No
    // other report field is normalized to a newly computed value.
    o.at("schema")=str(offline_history_schema);
    auto& rows=report_value<Array>(report_field(o,"snapshots"));
    for(auto& row:rows){
        auto& r=report_value<Object>(row);
        require(!row.at("journal_name").string().empty(),"Missing snapshot journal name");r.erase("journal_name");
        portable_identity(report_field(r,"identity"));
    }
    return v;
}
}
json::Value inspect_history(std::span<const fs::path> paths,Options options,std::vector<HistoryDetail>* details){
    require(paths.size()>=2&&paths.size()<=8,"Select two to eight recovery snapshots");
    require(!options.original_bin&&!options.expected_snapshot,"History requires independent original bundles");
    const bool android=options.platform=="android";
    require(android||options.platform=="windows","Select explicit recovery platform");
    if(android){
        require(options.android.has_value()&&!options.expected_osid,"Android requires its declared identity");
        options.android->validate();
        require(!options.expected_vin||*options.expected_vin==options.android->vin,"Android expected VIN differs");
    }else require(!options.android,"Windows identity comes from metadata");
    std::set<fs::path> names;
    for(const auto& p:paths)require(names.insert(fs::weakly_canonical(fs::absolute(p))).second,
        "Recovery snapshots must use distinct paths");
    Object result{{"schema",str(offline_history_schema)},{"platform",str(android?"ANDROID":"WINDOWS")},
        {"verified",flag(false)},{"ordered_prefix_verified",flag(false)},{"identity",V{}},{"snapshots",V{Array{}}},
        {"transitions",V{Array{}}},{"latest_recorded_disposition",V{}},{"latest_recorded_uncertain_address",V{}},
        {"latest_recorded_uncertain_region",V{}},{"problem",V{}},{"authenticated",flag(false)},
        {"physical_vehicle_verified",flag(false)},{"physical_restore_qualified",flag(false)},{"restore_authorized",flag(false)},
        {"current_ecu_state_verified",flag(false)}};
    std::vector<HistoryDetail> reports;
    std::vector<Snapshot> originals;
    std::set<std::pair<dev_t,ino_t>> seen;
    std::size_t consumed=0;
    bool cancelled=false;
    const auto previous_current=options.current;
    options.current=[&](){
        if(cancelled)return false;
        try{cancelled=previous_current&&!previous_current();}catch(...){cancelled=true;}
        return !cancelled;
    };
    try{
        auto& snapshots=std::get<Array>(result["snapshots"].data);
        auto& transitions=std::get<Array>(result["transitions"].data);
        for(std::size_t i=0;i<paths.size();++i){
            auto raw=read(paths[i],max_journal,options.current);
            require(raw.length<=64u*1024u*1024u-consumed,"Recovery history exceeds journal byte bound");
            consumed+=raw.length;
            require(seen.emplace(raw.device,raw.inode).second,"Aliased recovery journal input");
            auto bundle=inspect_bundle(paths[i],options);snapshots.push_back(summary(bundle,i+1));
            if(!bundle.at("verified").boolean())
                throw std::invalid_argument("Snapshot "+std::to_string(i+1)+" rejected: "+bundle.at("problem").string());
            require(bundle.at("journal_sha256").string()==raw.digest&&
                evidenceio::same_snapshot(raw,read(paths[i],max_journal,options.current)),"Snapshot changed during inspection");
            if(i){
                same_target(reports.front().bundle,bundle);
                const auto& previous=originals.back();
                require(raw.length>previous.length&&text(raw).starts_with(text(previous)),
                    "Snapshot is a duplicate, rollback or fork, not a strict journal extension");
                const auto& before=reports.back().bundle.at("journal_audit");
                const auto& after=bundle.at("journal_audit");
                const auto old_count=before.at("records").unsigned_integer(),new_count=after.at("records").unsigned_integer();
                require(new_count>old_count&&!before.at("completion_recorded").boolean()&&before.at("sequence_valid").boolean(),
                    "History extends a terminal journal or adds no complete records");
                transitions.push_back(V{Object{{"from_ordinal",num(i)},{"to_ordinal",num(i+1)},{"strict_prefix",flag(true)},
                    {"added_records",num(new_count-old_count)},{"added_bytes",num(raw.length-previous.length)},
                    {"previous_disposition",before.at("recovery_disposition")},{"recorded_disposition",after.at("recovery_disposition")},
                    {"original_envelopes_unchanged",flag(true)}}});
            }
            reports.push_back({std::move(bundle),raw.length});originals.push_back(std::move(raw));
        }
        // Each earlier bundle must still match its own fingerprint and target
        // before any positive history is published.
        for(std::size_t i=0;i<paths.size();++i){
            auto expected=options;expected.expected_snapshot=reports[i].bundle.at("snapshot_sha256").string();
            const auto again=inspect_bundle(paths[i],expected);
            require(again.at("verified").boolean(),"Snapshot changed before history publication");
            same_target(reports[i].bundle,again);
            require(evidenceio::same_snapshot(originals[i],read(paths[i],max_journal,options.current)),"Journal changed before history publication");
        }
        require_current(options.current);
        const auto& latest=reports.back().bundle.at("journal_audit");
        result["identity"]=reports.front().bundle.at("identity");
        result["latest_recorded_disposition"]=latest.at("recovery_disposition");
        result["latest_recorded_uncertain_address"]=latest.at("uncertain_address");
        result["latest_recorded_uncertain_region"]=field(latest,"uncertain_region");
        if(details)*details=std::move(reports);
        result["verified"]=flag(true);result["ordered_prefix_verified"]=flag(true);
    }catch(const std::exception& e){result["problem"]=str(cancelled?"CANCELLED":e.what());}
    return V{std::move(result)};
}
json::Value verify_history_report(const fs::path& path,std::span<const fs::path> journals,Options options){
    for(const auto& journal:journals)require(fs::weakly_canonical(fs::absolute(path))!=fs::weakly_canonical(fs::absolute(journal)),
        "History report cannot also be a journal");
    const auto raw=read(path,16u*1024u*1024u,options.current);
    const auto declared=json::parse(text(raw),16u*1024u*1024u);
    const auto& schema=declared.at("schema").string();
    const bool native=schema=="camarodiag-windows-recovery-history-v1";
    require(native||schema==offline_history_schema||schema==python_history_schema,
        "Unsupported recovery history report schema");
    require(declared.at("verified").boolean(),"Only positive history reports can be reproduced");
    if(native)require(options.platform=="windows"&&declared.at("orderedPrefixVerified").boolean(),"Windows history requires Windows originals");
    else require(declared.at("ordered_prefix_verified").boolean()&&
        declared.at("platform").string()==(options.platform=="android"?"ANDROID":"WINDOWS"),"History platform or verification differs");
    std::vector<HistoryDetail> details;
    auto fresh=inspect_history(journals,options,native?&details:nullptr);
    require(fresh.at("verified").boolean()&&fresh.at("ordered_prefix_verified").boolean(),"Independent history replay failed");
    if(native)compare(portable_native(declared,true),portable_native(native_projection(fresh,details),false),
        "Native Windows history report differs from independently replayed originals");
    else compare(portable_history(declared),portable_history(fresh),"History report differs from independent replay");
    require(evidenceio::same_snapshot(raw,read(path,16u*1024u*1024u,options.current)),"History report changed during replay");
    require_current(options.current);
    auto result=fresh.object();
    result["schema"]=str("camarodiag-offline-recovery-history-report-verification-v1");
    result["source_schema"]=str(schema);result["report_matches"]=flag(true);result["report_sha256"]=str(raw.digest);
    result["expected_vin_independently_supplied"]=flag(options.expected_vin.has_value());
    result["expected_osid_independently_supplied"]=flag(options.expected_osid.has_value());
    return V{std::move(result)};
}
}
