#include "connector_checkpoint.hpp"
#include "native_evidence_io.hpp"
#include "../../../firmware/esp32s3/src/journal_record.h"
#include <algorithm>
#include <array>
#include <cassert>
#include <cstdlib>
#include <filesystem>
#include <stdexcept>
using namespace cd::checkpoint;
using namespace cd::journal;
namespace {
using V=cd::json::Value;
template<class F> void rejects(F operation){
    bool denied=false;try{operation();}catch(const std::invalid_argument&){denied=true;}assert(denied);
}
struct Temp{
    std::filesystem::path root;
    Temp(){char name[]="/tmp/cd-checkpoint-XXXXXX";const char* p=mkdtemp(name);assert(p);root=p;}
    ~Temp(){std::error_code e;std::filesystem::remove_all(root,e);}
    std::string path(std::string_view name)const{return (root/std::string(name)).string();}
};
Record record(Stage stage,unsigned seq,std::uint8_t tx=0x11){
    Record r{};r.stage=stage;r.sequence=seq;
    std::fill_n(r.transaction,16,tx);std::fill_n(r.manifestDigest,32,0x22);
    return r;
}
void save(const std::string& path,Record r){
    std::array<std::uint8_t,64> bytes{};
    assert(encode(r,bytes.data(),bytes.size()));
    assert(cd::evidenceio::create_new(path.c_str(),bytes));
}
void save_report(const std::string& path,const V& v){
    const auto text=cd::json::serialize(v);
    assert(cd::evidenceio::create_new(path.c_str(),{reinterpret_cast<const std::uint8_t*>(text.data()),text.size()}));
}
void flags(const V& v){
    for(auto k:{"authenticated","physical_vehicle_verified","permits_programming","permits_automatic_recovery"})
        assert(!v.at(k).boolean());
}
void stages_and_history(){
    Temp tmp;
    Identity scope{std::string(32,'1'),std::string(64,'2')};
    std::vector<std::string> ordered;
    for(unsigned i=0;i<8;++i){
        auto path=tmp.path(std::to_string(i)+".bin");
        save(path,record(static_cast<Stage>(i+1),i));ordered.push_back(path);
        const auto report=inspect_file(path,scope);
        flags(report);flags(report.at("inspection"));
        assert(report.at("inspection").at("record").at("sequence").unsigned_integer()==i);
        assert(report.at("snapshot_sha256").string().size()==64);
    }
    const auto complete=inspect_history(ordered,scope);
    flags(complete);assert(complete.at("consistent").boolean()&&complete.at("complete_history").boolean());
    assert(complete.at("disposition").string()=="SAFE_BUT_BLOCKED");
    const auto prepared=inspect_file(ordered[0],scope);
    const auto prep_report=tmp.path("prepared.json");
    save_report(prep_report,prepared);
    const auto verified_prepared=verify_report(ordered[0],prep_report);
    assert(verified_prepared.at("report_matches").boolean());
    assert(verified_prepared.at("inspection").at("status").string()=="SAFE_BUT_BLOCKED");
    flags(verified_prepared);
    const auto suffix=inspect_history(std::span<const std::string>(ordered).subspan(1,2));
    assert(suffix.at("consistent").boolean()&&!suffix.at("complete_history").boolean());
    assert(!suffix.at("starts_at_prepared").boolean());
    std::vector<std::string> reverse{ordered[2],ordered[1]},duplicate{ordered[1],ordered[1]};
    assert(!inspect_history(reverse).at("consistent").boolean());
    assert(!inspect_history(duplicate).at("consistent").boolean());
    auto abort=tmp.path("abort");save(abort,record(Stage::Aborted,1));
    auto fault=tmp.path("fault");save(fault,record(Stage::RecoveryRequired,2));
    assert(inspect_history(std::vector<std::string>{ordered[0],abort}).at("complete_history").boolean());
    const auto recovery=inspect_history(std::vector<std::string>{ordered[0],ordered[1],fault});
    flags(recovery);assert(recovery.at("complete_history").boolean());
    assert(recovery.at("disposition").string()=="RECOVERY_REQUIRED");
    assert(!inspect_history(std::vector<std::string>{ordered[0],fault}).at("consistent").boolean());
    assert(!inspect_history(std::vector<std::string>{ordered[0],abort,fault}).at("consistent").boolean());
    auto other=tmp.path("other");save(other,record(Stage::VerifyIntent,3,0x33));
    assert(!inspect_history(std::vector<std::string>{ordered[1],ordered[2],other}).at("consistent").boolean());
    assert(inspect_file(other,scope).at("inspection").at("status").string()=="IDENTITY_MISMATCH");
    rejects([&]{(void)inspect_history({});});
}
void imported_reports(){
    Temp tmp;const auto path=tmp.path("erase.bin");save(path,record(Stage::EraseIntent,1));
    Identity scope{std::string(32,'1'),std::string(64,'2')};
    const auto fresh=inspect_file(path,scope);
    const auto text=[](std::string s){return V{std::move(s)};};
    auto digest=fresh.at("snapshot_sha256").string();
    for(char& c:digest)if(c>='a'&&c<='f')c=static_cast<char>(c-'a'+'A');
    V::Object row{{"stage",text("EraseIntent")},{"sequence",V{cd::json::Integer{"1"}}},
        {"transactionHex",text(*scope.transaction)},{"manifestSha256",text(*scope.manifest)}};
    V::Object inspection{{"status",text("RecoveryRequired")},{"record",V{row}},
        {"authenticated",V{false}},{"permitsProgramming",V{false}},{"permitsAutomaticRecovery",V{false}}};
    V::Object report{{"schema",fresh.at("schema")},{"snapshotSha256",text(digest)},
        {"expectedTransaction",text(*scope.transaction)},{"expectedManifest",text(*scope.manifest)},{"inspection",V{inspection}}};
    const auto good=tmp.path("good.json");save_report(good,V{report});
    const auto verified=verify_report(path,good);flags(verified);assert(verified.at("report_matches").boolean());
    assert(verified.at("inspection").at("status").string()=="RECOVERY_REQUIRED");
    const auto historical=tmp.path("historic-offline.json");
    save_report(historical,fresh);
    assert(verify_report(path,historical).at("report_matches").boolean());
    row["sequence"]=V{cd::json::Integer{"2"}};inspection["record"]=V{row};report["inspection"]=V{inspection};
    const auto bad=tmp.path("sequence.json");save_report(bad,V{report});rejects([&]{(void)verify_report(path,bad);});
    row["sequence"]=V{cd::json::Integer{"1"}};inspection["record"]=V{row};
    inspection["permitsProgramming"]=V{true};report["inspection"]=V{inspection};
    const auto forged=tmp.path("forged.json");save_report(forged,V{report});rejects([&]{(void)verify_report(path,forged);});
    inspection["permits_programming"]=V{false};report["inspection"]=V{inspection};
    const auto alias=tmp.path("alias.json");save_report(alias,V{report});rejects([&]{(void)verify_report(path,alias);});
}
void corrupt(){
    Temp tmp;
    const auto path=tmp.path("corrupt");std::array<std::uint8_t,64> bytes{};
    assert(cd::evidenceio::create_new(path.c_str(),bytes));
    const auto r=inspect_file(path);flags(r);
    assert(r.at("inspection").at("status").string()=="UNAVAILABLE_OR_CORRUPT");
    assert(r.at("inspection").at("record").null()&&!r.at("snapshot_sha256").null());
    const auto too_long=tmp.path("oversize");std::array<std::uint8_t,65> extra{};
    assert(cd::evidenceio::create_new(too_long.c_str(),extra));
    assert(inspect_file(too_long).at("snapshot_sha256").null());
    assert(inspect_file(tmp.path("missing")).at("snapshot_sha256").null());
    std::array<std::uint8_t,64> valid_bytes{};
    assert(encode(record(Stage::Prepared,0),valid_bytes.data(),valid_bytes.size()));
    valid_bytes.back()^=1;
    const auto bad_crc=tmp.path("bad-crc");
    assert(cd::evidenceio::create_new(bad_crc.c_str(),valid_bytes));
    assert(inspect_file(bad_crc).at("inspection").at("record").null());
    const auto truncated=tmp.path("truncated");
    assert(cd::evidenceio::create_new(truncated.c_str(),
        std::span<const std::uint8_t>(valid_bytes).first(63)));
    assert(inspect_file(truncated).at("snapshot_sha256").null());
    assert(!encode(record(Stage::Completed,2),valid_bytes.data(),valid_bytes.size()));
    assert(!encode(record(Stage::Prepared,0,0),valid_bytes.data(),valid_bytes.size()));
    assert(!encode(record(Stage::RecoveryRequired,1),valid_bytes.data(),valid_bytes.size()));
}
}
int main(){stages_and_history();imported_reports();corrupt();}
