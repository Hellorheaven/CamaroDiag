#pragma once
#include <cstddef>
#include <filesystem>
#include <span>
#include <string>
#include <string_view>
#include <vector>
struct sqlite3;
namespace cd::programming_journal {
// Host-side transaction model only; no physical driver or authorization.
// The on-disk database is compatible with the historical Python SQLite
// format. Reopening an in-flight transaction makes recovery mandatory.
enum class State {prepared,erase_intent,program_intent,verify_intent,verified,restart_intent,
    postcheck,completed,aborted,recovery_required};
std::string_view state_name(State);
State parse_state(std::string_view);
struct Metadata {
    std::string target,profile,original_sha256,desired_sha256;
    void validate()const;
    bool operator==(const Metadata&)const=default;
};
inline constexpr std::size_t max_snapshot_bytes=1024*1024;
// Closed rollback-mode SQLite snapshot, inspected without opening the
// original path or changing any event. Not a recovery authorization.
struct Snapshot {
    Metadata metadata;
    std::vector<State> history;
    bool recovery_required{};
};
class Journal {
    sqlite3* db_{};
    explicit Journal(sqlite3*);
    static Journal open_existing(const std::filesystem::path&);
    void append(State);
    void validate()const;
public:
    ~Journal();
    Journal(const Journal&)=delete;
    Journal& operator=(const Journal&)=delete;
    Journal(Journal&&)noexcept;
    Journal& operator=(Journal&&)=delete;
    static Journal create(const std::filesystem::path&,const Metadata&);
    static Journal reopen(const std::filesystem::path&);
    static Snapshot inspect(std::span<const unsigned char>);
    Metadata metadata()const;
    std::vector<State> history()const;
    State state()const;
    void advance(State expected,State following);
    void fault();
};
}
