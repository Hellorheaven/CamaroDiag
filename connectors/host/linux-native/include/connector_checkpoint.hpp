#pragma once
#include "native_json.hpp"
#include <optional>
#include <span>
#include <string>

namespace cd::checkpoint {
struct Identity {
    std::optional<std::string> transaction,manifest;
    void normalize();
};
// Stable local checkpoint inspection; no connector, recovery or write access.
json::Value inspect_file(const std::string&,Identity={});
json::Value verify_report(const std::string& checkpoint,const std::string& report);
json::Value inspect_history(std::span<const std::string>,Identity={});
}
