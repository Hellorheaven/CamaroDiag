#pragma once
#include "j1979_catalogue.hpp"
namespace cd::catalogue {
struct ProjectionRow{
    unsigned pid{},cycle{},elapsed_ms{},step_index{};
    std::optional<unsigned> frame;
    std::string source_status,status,reference;
    std::vector<std::uint8_t> response;
    std::vector<SignalResult> signals;
};
struct FrameCoverage{
    unsigned frame{};
    std::string state{"UNVISITED"};
    std::optional<std::string> trigger_dtc,final_trigger_dtc;
    bool inventory_complete{},trigger_stable{};
    std::set<unsigned> documented,advertised,requested,responded,projected;
};
struct Projection{
    Mode mode{Mode::live};
    Transport transport{Transport::can};
    std::string vin,source_sha256,catalogue_sha256;
    std::string reconstructed_capture_sha256,transport_recording_kind,raw_report_sha256;
    unsigned elm_profile{};
    std::uint32_t tx{},rx{};
    unsigned legacy_protocol{},legacy_source{};
    bool extended{},completed{},identity_rechecked{},application_report_only{},historical_transcript_replayed{};
    bool historical_v1{},legacy_link_checksum_verified{};
    std::vector<ProjectionRow> rows;
    std::vector<FrameCoverage> coverage;
};
Projection project_cl1(Bytes,std::string_view vin,const Catalogue&,std::string_view source_sha,std::string_view catalogue_sha,bool historical_v1=false);
Projection project_cf1(Bytes,std::string_view vin,const Catalogue&,std::string_view source_sha,std::string_view catalogue_sha,bool historical_v1=false);
Projection project_llr1(Bytes,std::string_view vin,unsigned protocol,unsigned source,const Catalogue&,std::string_view source_sha,std::string_view catalogue_sha);
Projection project_lj1(Bytes,std::string_view vin,unsigned protocol,unsigned source,const Catalogue&,std::string_view journal_sha,std::string_view catalogue_sha);
// Transport recipe is independently replayed, and the catalogue is
// applied to original raw response bytes, never to stored engineering values.
Projection project_can_recording(Bytes,std::string_view vin,std::uint32_t tx,std::uint32_t rx,
    unsigned elm_profile,const Catalogue&,std::string_view recording_sha,std::string_view catalogue_sha,
    bool application_report_only=false);
// Historical raw-only Python/Android/Windows exports: independent VIN and
// either CAN pair or legacy protocol/source. No capture replay is asserted.
Projection project_historical_report(Bytes,std::string_view vin,std::uint32_t tx,std::uint32_t rx,
    unsigned legacy_protocol,unsigned legacy_source,const Catalogue&,std::string_view report_sha,std::string_view catalogue_sha,
    bool historical_v1=false);
// Reproduce the archived v1 application projection format without claiming
// independently observed transport scope or upgrading partial evidence.
std::string historical_projection_report(const Catalogue&,const Projection&,bool local=false);
// Historical binary projections retain their original JSON schema and frame metadata.
std::string historical_binary_projection_report(const Catalogue&,const Projection&);
std::string report(const Catalogue&,const Projection&);
// Exact rational values, no conversion to floating point. One row per
// signal, or one empty signal row for an uninterpreted source observation.
constexpr std::size_t max_catalogue_csv=32u*1024u*1024u;
std::string projection_csv(const Catalogue&,const Projection&);
}
