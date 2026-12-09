#pragma once
#include "j1979_context.hpp"
#include <optional>
#include <ostream>
#include <string>
#include <string_view>
#include <vector>
namespace cd::j1979 {
struct StatusField {
    std::string name;
    unsigned raw{};
    std::string_view state;
};
struct StatusRecord {
    unsigned pid{};
    std::vector<StatusField> states;
};
std::optional<unsigned> status_width(unsigned pid);
std::optional<StatusRecord> status_record(const Observation&);
void write_status_json(std::ostream&,std::span<const Observation>);
// Pure SAE J1979 Mode 01 PID 01 readiness projection shared by current
// selected scans and historical native replay. Returns JSON null on invalid
// or uncorrelated evidence; it never claims whole-vehicle readiness.
std::string readiness_json(const Observation&);
// Reject ambiguous baseline observations, including failed duplicate admissions.
std::string selected_readiness_json(std::span<const Observation>,bool identity_rechecked);
}
