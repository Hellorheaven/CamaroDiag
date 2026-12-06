#pragma once
#include "native_json.hpp"
#include <optional>
#include <functional>
#include <chrono>
#include <string>
#include <string_view>
namespace cd::debug {
struct Pull { std::uint64_t number; std::string branch; };
struct Artifact { std::uint64_t id,run,size; std::string name,sha,created,expires; std::string url()const; };
std::optional<Pull> select_pull(const json::Value&);
std::optional<Artifact> select_artifact(const json::Value&,const Pull&,std::string_view product,
    std::string_view arch,std::string_view distribution,std::string_view now);
bool owner_claims(const json::Value&,std::string_view project,std::uint64_t now);
std::string https_get(const std::string&);
void verify_owner_interactively();
struct FirmwareOwnerSession {
    std::string uid;
    std::chrono::steady_clock::time_point deadline;
    std::function<bool()> check;
    bool current()const{return std::chrono::steady_clock::now()<deadline;}
};
FirmwareOwnerSession firmware_owner_interactively();
void open_browser(const std::string&);
int cli(int,char**);
}
