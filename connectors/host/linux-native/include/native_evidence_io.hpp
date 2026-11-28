#pragma once
#include <cstddef>
#include <cstdint>
#include <memory>
#include <span>
#include <sys/types.h>
#include <time.h>
namespace cd::evidenceio {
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
bool read_snapshot(const char* path,std::size_t maximum,Snapshot&) noexcept;
bool same_snapshot(const Snapshot&,const Snapshot&) noexcept;
bool separate(const Snapshot&,const Snapshot&) noexcept;
// Exclusive private destination, file and parent fsync, exact readback.
// Preserve a partial output on failure rather than unlinking a name which
// may no longer refer to the original descriptor. Never overwrite.
bool create_new(const char* path,std::span<const unsigned char>) noexcept;
}
