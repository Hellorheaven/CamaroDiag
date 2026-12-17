#pragma once
#include <cstddef>
#include <span>
#include <optional>
#include <cstdint>
#include <string_view>

namespace cd::j1979::socketcan {
// Distinct CLI outcome: automatic configuration inspection failed before
// any diagnostic transmission. Cancellation and other errors use their
// existing exit codes and must not disable the automatic choice.
inline constexpr int automatic_bitrate_unavailable_exit = 3;
// Independently check the kernel's actual configured CAN bitrate, not the
// operator-supplied --baud declaration. Virtual or unconfigured interfaces
// have no CAN bittiming and must not produce ISO 15765-4 physical evidence.
// Host controller evidence only. A 33333 bit/s setting does not establish
// the presence, wiring, electrical mode or wake-up capability of a J2411
// transceiver. No CAN traffic is emitted by these observations.
struct LinkEvidence {
    enum class Kind { physical_can, virtual_can, other_can };
    Kind kind{Kind::other_can};
    unsigned interface_index{};
    bool up{};
    std::optional<unsigned> bitrate;
    std::optional<std::uint32_t> controller_mode;
    std::optional<std::uint32_t> controller_state;
    bool active_transmission_ready(unsigned expected_baud) const noexcept;
    bool passive_capture_ready(unsigned expected_baud) const noexcept;
};
std::optional<LinkEvidence> inspect_link_message(std::span<const std::byte> message,
    unsigned interface_index) noexcept;
std::optional<LinkEvidence> inspect_link(std::string_view interface) noexcept;
// A configured active classical CAN controller, not proof of vehicle
// identity, transceiver type or exclusive ownership.
bool matches_active_bitrate(std::string_view interface,unsigned expected_baud) noexcept;
int inspect_link_cli(int argc,char** argv);
int passive_capture_cli(int argc,char** argv);

bool matches_link_message(std::span<const std::byte> message,
    unsigned interface_index, unsigned expected_baud) noexcept;
bool matches_configured_bitrate(std::string_view interface,
    unsigned expected_baud) noexcept;
}
