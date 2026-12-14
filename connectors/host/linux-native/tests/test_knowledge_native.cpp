#include "knowledge_native.hpp"
#include <cassert>
#include <array>
#include <string>
#include <stdexcept>
#include <openssl/crypto.h>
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

}
