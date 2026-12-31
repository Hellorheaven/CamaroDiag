#pragma once
#include <cstddef>
#include <cstdint>
#include <span>
#include <string>
#include <string_view>
#include <vector>
namespace cd::knowledge {
struct Comparison {
    std::uint64_t reference_size{},candidate_size{},compared{},changed{},changed_ranges{},reference_only{},candidate_only{};
    bool equal()const noexcept{return reference_size==candidate_size&&changed==0;}
};
Comparison compare(std::span<const unsigned char> reference,std::span<const unsigned char> candidate);
Comparison compare_files(std::string_view reference,std::string_view candidate);
std::string comparison_json(const Comparison&);
bool key_configured() noexcept;
std::vector<unsigned char> open_build_key(std::string_view expected,std::string_view id,
    std::string_view wrap,std::string_view envelope);
std::vector<unsigned char> open_build_key(std::string_view expected);
struct Head {
    std::uint64_t sequence{},revision{},artifact_size{},compressed_size{},plain_size{};
    std::string key_id,manifest_hash,artifact_hash,aad;
    std::vector<unsigned char> nonce;
};
// Verify exact signed manifest using the existing Knowledge public key.
Head verify_manifest(std::string_view manifest,std::string_view signature);
Head read_public_head();
// Authenticates ciphertext only. The result is compressed; decompression and
// corpus validation must succeed before it can be exposed as Knowledge.
std::vector<unsigned char> open_compressed(const Head&,std::span<const unsigned char> artifact,
    std::span<const unsigned char> key);
std::vector<unsigned char> open_corpus(const Head&,std::span<const unsigned char> artifact,
    std::span<const unsigned char> key);
struct CorpusInfo { std::uint64_t sequence{},revision{},entries{},sources{}; };
struct Package {
    std::string manifest,signature;
    std::vector<unsigned char> artifact;
    Head head()const;
};
CorpusInfo inspect_public_corpus();
CorpusInfo summarize(const Head&,std::span<const unsigned char> plain);
Package download_public_package();
std::string cache_directory();
Package read_cache(std::string_view directory);
CorpusInfo install_cache(const Package&,std::string_view directory);
CorpusInfo cache_status();
CorpusInfo sync_cache();
void check_progress(const Head& candidate,const Head& previous);
struct VehicleScope {std::string make,model;int year{};std::string engine;};
enum class ScopeRank {documented,unconfirmed,conflict};
std::string_view scope_label(ScopeRank);
void validate_vehicle(const VehicleScope&);
std::string query_documentary(const Head&,std::span<const unsigned char> plain,std::string_view code,bool french=true,const VehicleScope* vehicle=nullptr);
std::string query_cache(std::string_view code,bool french=true,const VehicleScope* vehicle=nullptr);
int cli(int argc,char** argv);
}
