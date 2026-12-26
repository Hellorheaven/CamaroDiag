#include "knowledge_native.hpp"
#include <cassert>
#include <array>
#include <string>
#include <stdexcept>
#include <openssl/crypto.h>
#include <filesystem>
#include <fstream>
#include <cstdlib>
#include "native_json.hpp"
int main(){
    const std::string id(32,'a');
    constexpr auto wrap="ICEiIyQlJicoKSorLC0uLzAxMjM0NTY3ODk6Ozw9Pj8=";
    const std::string envelope="QEFCQ0RFRkdISUpLwlW/glRzwwxaO1ojiUdffQOfj5DhVbHJdueOG3z30R2UUK388oDUi61Tbp3Z2TqR";
    auto key=cd::knowledge::open_build_key(id,id,wrap,envelope);
    assert(key.size()==32);
    for(std::size_t i=0;i<key.size();++i)assert(key[i]==i);
    OPENSSL_cleanse(key.data(),key.size());
    auto rejects=[](auto operation){bool rejected=false;try{operation();}catch(const std::exception&){rejected=true;}assert(rejected);};
    rejects([&]{(void)cd::knowledge::open_build_key(std::string(32,'b'),id,wrap,envelope);});
    auto bad=envelope;bad.back()='A';
    rejects([&]{(void)cd::knowledge::open_build_key(id,id,wrap,bad);});
    rejects([&]{(void)cd::knowledge::verify_manifest("{}",std::string(88,'A'));});
    // Public signed release metadata only: no content, ciphertext or secret.
    const std::string manifest=R"FIXTURE({
  "schema": "camarodiag-knowledge-encrypted-manifest-v1",
  "sequence": 9,
  "release_tag": "v0.9.0",
  "published_at": "2026-12-11T15:57:14.095Z",
  "signing_key_id": "seed-01",
  "content_key_id": "586ba1f72e1a1f1e89196181bbc3eda3",
  "corpus_schema": "camarodiag-knowledge-seed-v1",
  "corpus_revision": 9,
  "compression": "zstd",
  "cipher": "aes-256-gcm",
  "nonce": "WXWVT39oeqHyGV93",
  "plaintext_size_bytes": 373241,
  "compressed_size_bytes": 32475,
  "artifact": {
    "name": "knowledge.enc",
    "size_bytes": 32491,
    "sha256": "0a95a03a2d7bcc138dc6a6affc90121fbb7673f1b1a75ea7814b6d1fc3dbba11"
  }
}
)FIXTURE";
    const std::string signature="/0HZMnow1uJDCXNxNjhNDaKYgoqNJSXnYnJtUrN7rPTb5yrwIwl3yZuSf5WHsaPvsu85DxYRpaqEbSM8LuXvDg==";
    const auto head=cd::knowledge::verify_manifest(manifest,signature);
    assert(head.sequence==9&&head.revision==9&&head.artifact_size==32491);
    auto modified=manifest;modified[1]=' ';rejects([&]{(void)cd::knowledge::verify_manifest(modified,signature);});
    const std::array<unsigned char,6> a{0,1,2,3,4,5};
    const std::array<unsigned char,7> b{0,9,8,3,7,5,6};
    const auto r=cd::knowledge::compare(a,b);
    assert(r.changed==3&&r.changed_ranges==2&&r.compared==6&&r.reference_only==0&&r.candidate_only==1&&!r.equal());
    assert(cd::knowledge::compare(a,a).equal());
    assert(!cd::knowledge::compare(b,a).equal());
    assert(cd::knowledge::comparison_json(r).find("\"executionAuthorized\":false")!=std::string::npos);
    // Shared synthetic AES-GCM/Zstandard fixture, also used by Windows.
    const std::string cipher_hex="6fb7f9e6e5b58f198d43d29aa679df0016097903631f00c75175a478a2c342924efe09f828a2dee3d0202362eb4b53ec2fe327bcf5126638d5767889eccc4ca4e728b47f5beb6ac85b481897678cde32288ad3089315267c8c454a3607f4a4f76766";
    std::vector<unsigned char> cipher,fixture_key(32),nonce(12);
    for(std::size_t i=0;i<cipher_hex.size();i+=2)
        cipher.push_back(static_cast<unsigned char>(std::stoul(cipher_hex.substr(i,2),nullptr,16)));
    for(std::size_t i=0;i<fixture_key.size();++i)fixture_key[i]=static_cast<unsigned char>(i);
    for(std::size_t i=0;i<nonce.size();++i)nonce[i]=static_cast<unsigned char>(i);
    cd::knowledge::Head fixture;
    fixture.sequence=1;fixture.revision=1;fixture.artifact_size=98;fixture.compressed_size=82;fixture.plain_size=80;
    fixture.artifact_hash="67cd021021e0bf520b8674ae5ff77d560f4c9ccea4c0067957f860ab2ff300c8";
    fixture.aad="[\"synthetic-fixture\"]";fixture.nonce=nonce;
    const auto decoded=cd::knowledge::open_corpus(fixture,cipher,fixture_key);
    assert(std::string(decoded.begin(),decoded.end())=="{\"schema\":\"camarodiag-knowledge-seed-v1\",\"revision\":1,\"entries\":[],\"sources\":[]}");
    auto wrong_size=fixture;wrong_size.plain_size=79;
    rejects([&]{(void)cd::knowledge::open_corpus(wrong_size,cipher,fixture_key);});
    cipher[0]^=1;
    rejects([&]{(void)cd::knowledge::open_corpus(fixture,cipher,fixture_key);});
    OPENSSL_cleanse(fixture_key.data(),fixture_key.size());

    cd::knowledge::check_progress(head,head);
    auto stale=head;--stale.sequence;
    rejects([&]{cd::knowledge::check_progress(stale,head);});
    auto conflicting=head;conflicting.manifest_hash=std::string(64,'b');
    rejects([&]{cd::knowledge::check_progress(conflicting,head);});
    const std::string documentary=R"FIXTURE({"schema":"camarodiag-knowledge-seed-v1","revision":9,"sources":[{"id":"manual","url":"https://example.org/manual","locator":"Section 1"}],
        "entries":[{"id":"legacy","topic":"Ignition","text":"Documented reference","dtcs":["P0300"],"source_ids":["manual"],"execution_authorized":false},
        {"id":"modern","topic":"Fuel","scope":{"make":"Chevrolet","model":"Camaro"},"summary":{"fr":"Référence","en":"Reference"},"limitations":{"fr":"Vérifier le moteur","en":"Check engine"},"keywords":["P0300"],"references":[{"source_id":"manual","locator":"Section 2"}],"execution_authorized":false,"vehicle_verified":false,"evidence_status":"documented_reference"},
        {"id":"other","topic":"Other","text":"No match","dtcs":["P0301"],"source_ids":["manual"],"execution_authorized":false}]})FIXTURE";
    const auto doc_bytes=std::span<const unsigned char>(reinterpret_cast<const unsigned char*>(documentary.data()),documentary.size());
    const auto result=cd::json::parse(cd::knowledge::query_documentary(head,doc_bytes,"p0300",false));
    const auto& hits=result.at("hits").array();
    assert(hits.size()==2&&hits[1].at("summary").string()=="Reference");
    assert(hits[0].at("sourceIds").array()[0].string()=="manual"&&!result.at("applicabilityVerified").boolean());
    assert(hits[0].at("sources").array()[0].at("url").string()=="https://example.org/manual");
    assert(hits[1].at("sources").array()[0].at("locator").string()=="Section 2"&&hits[1].at("scope").string().find("Camaro")!=std::string::npos&&hits[1].at("limitations").string()=="Check engine");
    assert(cd::json::parse(cd::knowledge::query_documentary(head,doc_bytes,"P0302")).at("hits").array().empty());
    rejects([&]{(void)cd::knowledge::query_documentary(head,doc_bytes,"P030");});
    // A ciphertext above the general JSON string limit remains readable by the
    // dedicated cache reader, without loosening the diagnostic report parser.
    std::string temp=(std::filesystem::temp_directory_path()/"cd-knowledge-XXXXXX").string();
    assert(::mkdtemp(temp.data())!=nullptr);
    struct Cleanup{std::string path;~Cleanup(){std::error_code ec;std::filesystem::remove_all(path,ec);}} cleanup{temp};
    const std::string cache=(std::filesystem::path(temp)/"knowledge-cache-v1.json").string();
    const std::string record="{\"schema\":\"camarodiag-desktop-cache-v1\",\"manifest\":\"AQ==\",\"signature\":\"Ag==\",\"artifact\":\""+std::string(1400000,'A')+"\"}";
    {std::ofstream out(cache,std::ios::binary);out<<record;assert(out.good());}
    assert(cd::knowledge::read_cache(temp).artifact.size()==1050000);
    rejects([&]{(void)cd::json::parse(record,record.size());});
    rejects([&]{(void)cd::knowledge::install_cache({"x","y",{1}},temp);});
    {std::ifstream in(cache,std::ios::binary);std::string current((std::istreambuf_iterator<char>(in)),{});assert(current==record);}

    const std::string scoped=R"FIXTURE({"schema":"camarodiag-knowledge-seed-v1","revision":9,"sources":[{"id":"manual","url":"https://example.org/manual"}],"entries":[{"id":"unknown","topic":"Fuel","text":"Synthetic documentation","dtcs":["P0300"],"source_ids":["manual"],"execution_authorized":false,"make":"Chevrolet","model":"Camaro","year":2012,"engine":"all"},{"id":"different","topic":"Fuel","text":"Synthetic documentation","dtcs":["P0300"],"source_ids":["manual"],"execution_authorized":false,"make":"Chevrolet","model":"Camaro","year":2013,"engine":"LFX"},{"id":"other-model","topic":"Fuel","text":"Synthetic documentation","dtcs":["P0300"],"source_ids":["manual"],"execution_authorized":false,"make":"Chevrolet","model":"Malibu","year":2012,"engine":"LFX"},{"id":"direct","topic":"Fuel","text":"Synthetic documentation","dtcs":["P0300"],"source_ids":["manual"],"execution_authorized":false,"make":"Chevrolet","model":"Camaro","year":2012,"engine":"LFX"},{"id":"restricted","topic":"Fuel","text":"Synthetic documentation","dtcs":["P0300"],"source_ids":["manual"],"execution_authorized":false,"make":"Chevrolet","model":"Camaro","year":2012,"engine":"LFX","equipment":"option"},{"id":"multi","topic":"Fuel","text":"Synthetic documentation","dtcs":["P0300","P0301"],"source_ids":["manual"],"execution_authorized":false,"make":"Chevrolet","model":"Camaro","year":2012,"engine":"LFX","minimum_matching_dtcs":2},{"id":"year-conflict","topic":"Fuel","text":"Synthetic documentation","dtcs":["P0300"],"source_ids":["manual"],"execution_authorized":false,"make":"Chevrolet","model":"Camaro","year":2012,"engine":"LFX","year_from":2013,"year_to":2014},{"id":"related","topic":"Fuel","text":"Synthetic documentation","dtcs":["P0301"],"source_ids":["manual"],"execution_authorized":false,"make":"Chevrolet","model":"Camaro","year":2012,"engine":"LFX","related_dtc":["P0300"]},{"id":"alternative","topic":"Fuel","text":"Synthetic documentation","dtcs":["P0300"],"source_ids":["manual"],"execution_authorized":false,"make":"Chevrolet","model":"Other","year":2012,"engine":"LFX","applications":[{}],"diagnostic_v2":{"schema":"camarodiag-diagnostic-record-v2","record_id":"alternative","applicability":{"variants":[{"make":"Chevrolet","model":"Other","model_year":{"from":2012,"to":2012},"powertrain":{"engine_codes":["LFX"]},"scope_status":"documented_scope"},{"make":"Chevrolet","model":"Camaro","model_year":{"from":2012,"to":2012},"powertrain":{"engine_codes":["LFX"]},"scope_status":"documented_scope"}],"requires_individual_verification":false},"diagnostic":{"condition":{"minimum_matching":1,"codes":["P0300"]}}}}]})FIXTURE";
    const auto scoped_bytes=std::span<const unsigned char>(reinterpret_cast<const unsigned char*>(scoped.data()),scoped.size());
    const cd::knowledge::VehicleScope vehicle{"Chevrolet","Camaro",2012,"LFX"};
    const auto ranked=cd::json::parse(cd::knowledge::query_documentary(head,scoped_bytes,"P0300",true,&vehicle));
    const auto& scoped_hits=ranked.at("hits").array();
    const std::array<std::string_view,6> expected{"direct","unknown","restricted","multi","related","alternative"};
    assert(scoped_hits.size()==expected.size());
    for(std::size_t n=0;n<expected.size();++n){
        assert(scoped_hits[n].at("id").string()==expected[n]);
        assert(scoped_hits[n].at("scopeStatus").string()==(n?"scope_unconfirmed":"documented_scope"));
    }
    assert(cd::json::parse(cd::knowledge::query_documentary(head,scoped_bytes,"P0300")).at("hits").array().size()==9);
    auto missing=vehicle;missing.engine.clear();
    const auto unknown_result=cd::json::parse(cd::knowledge::query_documentary(head,scoped_bytes,"P0300",true,&missing));
    for(const auto& hit:unknown_result.at("hits").array())assert(hit.at("scopeStatus").string()=="scope_unconfirmed");
    auto invalid=vehicle;invalid.model="1G1FA1E33C9100000";
    rejects([&]{(void)cd::knowledge::query_documentary(head,scoped_bytes,"P0300",true,&invalid);});

    const std::string fuel_docs=R"FIXTURE({"schema":"camarodiag-knowledge-seed-v1","revision":9,"sources":[{"id":"manual","url":"https://example.org/manual"}],"entries":[{"id":"fuel","topic":"flexfuel","make":"Chevrolet","model":"Camaro","year":2012,"engine":"LFX","text":"Synthetic fuel documentation","source_ids":["manual"],"execution_authorized":false},{"id":"ethanol","topic":"pid:01:52","make":"Chevrolet","model":"Camaro","year":2012,"engine":"LFX","text":"Synthetic fuel documentation","source_ids":["manual"],"execution_authorized":false},{"id":"trims","topic":"pid:01:06","make":"Chevrolet","model":"Camaro","year":2012,"engine":"LFX","text":"Synthetic fuel documentation","source_ids":["manual"],"execution_authorized":false},{"id":"not-fuel","topic":"pid:01:0d","make":"Chevrolet","model":"Camaro","year":2012,"engine":"LFX","text":"Synthetic fuel documentation","source_ids":["manual"],"execution_authorized":false},{"id":"other-engine","topic":"flexfuel","make":"Chevrolet","model":"Camaro","year":2012,"engine":"LS3","text":"Synthetic fuel documentation","source_ids":["manual"],"execution_authorized":false},{"id":"other-engine-list","topic":"flexfuel","make":"Chevrolet","model":"Camaro","year":2012,"engine":"LFX","text":"Synthetic fuel documentation","source_ids":["manual"],"execution_authorized":false,"engine_rpo_any":["LS3"]},{"id":"conditional","topic":"flexfuel","make":"Chevrolet","model":"Camaro","year":2012,"engine":"LFX","text":"Synthetic fuel documentation","source_ids":["manual"],"execution_authorized":false,"dtcs":["P0171"]}]})FIXTURE";
    const auto fuel_bytes=std::span<const unsigned char>(reinterpret_cast<const unsigned char*>(fuel_docs.data()),fuel_docs.size());
    const auto fuel_result=cd::json::parse(cd::knowledge::query_documentary(head,fuel_bytes,"flexfuel",true,&vehicle));
    const auto& fuel_hits=fuel_result.at("hits").array();
    assert(fuel_hits.size()==3&&fuel_hits[0].at("id").string()=="fuel"&&fuel_hits[1].at("id").string()=="ethanol"&&fuel_hits[2].at("id").string()=="trims");
    for(const auto& hit:fuel_hits)assert(hit.at("scopeStatus").string()=="documented_scope");
    assert(fuel_result.at("queryKind").string()=="fuel_documentation");
    const auto ethanol_result=cd::json::parse(cd::knowledge::query_documentary(head,fuel_bytes,"pid:01:52",true,&vehicle));
    assert(ethanol_result.at("hits").array().size()==1&&ethanol_result.at("hits").array()[0].at("id").string()=="ethanol");
    const auto conditional_result=cd::json::parse(cd::knowledge::query_documentary(head,fuel_bytes,"P0171",true,&vehicle));
    assert(conditional_result.at("hits").array().size()==1&&conditional_result.at("hits").array()[0].at("id").string()=="conditional");

}
