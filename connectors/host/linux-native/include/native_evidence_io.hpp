#pragma once
#include <cstddef>
#include <cstdint>
#include <functional>
#include <memory>
#include <span>
#include <string>
#include <sys/types.h>
#include <time.h>
namespace cd::evidenceio {
// Wall clock label for observed evidence; never use as a transport deadline.
std::string utc_timestamp();
// Move-only snapshot of a bounded regular input. Timestamps are part of
// the observed identity, not a claim of authenticity.
struct Snapshot {
    std::unique_ptr<unsigned char[]> bytes;
    std::size_t length{};
    dev_t device{};
    ino_t inode{};
    timespec modified{},changed{};
    char digest[65]{};
};
bool sha256(std::span<const unsigned char>,char (&digest)[65]) noexcept;
// Digest-only snapshot for large immutable backup images. Do not allocate an
// image-sized buffer merely to verify a manifest. Same regular-file identity
// and no-follow policy as read_snapshot.
struct DigestSnapshot {
    std::uint64_t length{};
    dev_t device{};
    ino_t inode{};
    timespec modified{},changed{};
    char digest[65]{};
};
using Current=std::function<bool()>;
// Optional cooperative cancellation; no partial snapshot is published.
bool digest_snapshot(const char*,std::uint64_t maximum,DigestSnapshot&) noexcept;
bool digest_snapshot(const char*,std::uint64_t maximum,DigestSnapshot&,const Current&) noexcept;
bool same_digest_snapshot(const DigestSnapshot&,const DigestSnapshot&) noexcept;

// Empty snapshots are allowed only for explicitly selected failed-acquisition evidence.
bool read_snapshot(const char* path,std::size_t maximum,Snapshot&,bool allow_empty=false) noexcept;
bool read_snapshot(const char* path,std::size_t maximum,Snapshot&,bool allow_empty,const Current&) noexcept;
bool same_snapshot(const Snapshot&,const Snapshot&) noexcept;
bool separate(const Snapshot&,const Snapshot&) noexcept;
// Reserve a new private file before opening a diagnostic transport.
// The descriptor and parent directory remain open until publication.
// A failure may leave an empty or partial file; no automatic deletion,
// truncation, path replacement or second write is permitted.
class ReservedOutput {
    int file_{-1},directory_{-1};
    std::string path_,name_;
    bool attempted_{false};
public:
    explicit ReservedOutput(const char* path);
    ~ReservedOutput();
    ReservedOutput(const ReservedOutput&)=delete;
    ReservedOutput& operator=(const ReservedOutput&)=delete;
    bool empty()const noexcept;
    bool persist(std::span<const unsigned char>) noexcept;
    bool preserved(std::span<const unsigned char>)const noexcept;
    // Explicit close reports delayed descriptor errors; never retry close.
    bool finish() noexcept;
};
// Exclusive private destination, file and parent fsync, exact readback.
// Preserve a partial output on failure rather than unlinking a name which
// may no longer refer to the original descriptor. Never overwrite.
bool create_new(const char* path,std::span<const unsigned char>) noexcept;
}
