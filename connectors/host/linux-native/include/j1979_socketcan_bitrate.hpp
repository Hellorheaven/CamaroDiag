#pragma once
#include <cstddef>
#include <span>
#include <string_view>

namespace cd::j1979::socketcan {
// Distinct CLI outcome: automatic configuration inspection failed before
// any diagnostic transmission. Cancellation and other errors use their
// existing exit codes and must not disable the automatic choice.
inline constexpr int automatic_bitrate_unavailable_exit = 3;
// Independently check the kernel's actual configured CAN bitrate, not the
// operator-supplied --baud declaration. Virtual or unconfigured interfaces
// have no CAN bittiming and must not produce ISO 15765-4 physical evidence.
bool matches_link_message(std::span<const std::byte> message,
    unsigned interface_index, unsigned expected_baud) noexcept;
bool matches_configured_bitrate(std::string_view interface,
    unsigned expected_baud) noexcept;
}
