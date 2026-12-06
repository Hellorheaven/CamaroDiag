#pragma once
#include "j1979_legacy_journal.hpp"
#include "native_json.hpp"

namespace cd::legacy {
// Correlate a sealed LJ/1 with a separately retained LSR/LFR/LLR capture.
// A sealed recording is not necessarily a completed diagnostic execution.
json::Value verify_journal_capture(Bytes journal,Bytes candidate,Protocol,unsigned source,std::string_view vin);
// Bind the independently retained native report as a third evidence object.
json::Value verify_journal_report(Bytes journal,Bytes candidate,std::string_view report,Protocol,unsigned source,std::string_view vin);
// Each original is a complete LLR/1 capture or a sealed live LJ/1 journal.
// Reject duplicate recovered captures, even when stored in different formats.
json::Value compare_live_recordings(std::span<const Bytes> originals,Protocol,unsigned source,std::string_view vin);
json::Value verify_live_comparison(std::span<const Bytes> originals,Bytes candidate,Protocol,unsigned source,std::string_view vin);
struct LiveJournalProjection {
    json::Value report;
    std::string csv,raw_csv,journal_sha256,capture_sha256;
    bool completed{},raw_only{};
    std::size_t samples{};
};
// A sealed LJ/1 terminal is distinct from a successful diagnostic result.
LiveJournalProjection project_live_journal(Bytes,Protocol,unsigned source,std::string_view vin);
json::Value verify_live_journal(const LiveJournalProjection&,const json::Value&,std::string_view report_sha256);
// Verify the canonical long-form export from the sealed journal, including all evidence fields.
json::Value verify_live_journal_csv(const LiveJournalProjection&,std::string_view csv);
json::Value verify_raw_live_journal_csv(const LiveJournalProjection&,std::string_view csv,std::string_view csv_sha256);
}
