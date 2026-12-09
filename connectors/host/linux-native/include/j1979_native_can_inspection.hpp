#pragma once
#include "j1979_can_network.hpp"
#include "native_json.hpp"
#include "j1979_mode08_definition.hpp"
#include <optional>

namespace cd::network::history {
// Strict replay of the native C++ scan format, which deliberately differs
// from the historic Python/Android/J2534 campaign in ordering and status.
// A report is not proof of connector authenticity or physical vehicle access.
struct NativeInspection {
    Pair pair{};
    std::string vin,transport,stop_reason;
    bool completed{};
    unsigned steps{};
    std::string canonical;
    // Derived separately; legacy proof schema and canonical scan unchanged.
    cd::j1979::mode08::DpfAssessment dpf{};
    std::string source_schema{"camarodiag-functional-j1979-can-linux-c-v1"};
    std::optional<unsigned> declared_protocol{};
    cd::j1979::mode08::InducementAssessment inducement{};
};
NativeInspection inspect_native_plan(const json::Value&,Pair,std::string_view expected_vin);
// Explicit replay of standalone SocketCAN VIN discovery. No declared VIN
// or authenticated physical identity is inferred, even on a complete scan.
// The result's vin is empty and canonical retains declared_vin:null.
NativeInspection inspect_native_discovery(const json::Value&,Pair);
std::string native_plan_report(const NativeInspection&);
// Read-only engineering view of an independently replayed report.
std::string native_dpf_report(const NativeInspection&);
// DPF-only cross-host replay; never substitutes for strict native plan verification.
NativeInspection inspect_dpf_archive(const json::Value&,Pair,std::string_view expected_vin);
// Two independently replayed reports; ordered by caller, not timestamp evidence.
std::string native_dpf_comparison(const NativeInspection&,const NativeInspection&);
}
