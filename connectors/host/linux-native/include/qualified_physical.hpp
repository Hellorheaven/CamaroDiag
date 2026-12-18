#pragma once
#include "qualified_transactions.hpp"

namespace cd::qualified {
// Local host entry points; only unique compiled profiles with an exact route
// are eligible. No raw CLI/network opcode, external profile file or
// automatic scan. No physical profile is currently qualified.
WriteResult run_physical_parameter(const char* interface,int editor,const Identity& expected,
    Bytes reviewed,Bytes requested,const std::function<bool()>& owner_consent_current,
    const char* new_private_backup);
ControlResult run_physical_actuator(const char* interface,std::string_view name,const Identity& expected,
    const std::function<bool()>& owner_consent_current);
}
