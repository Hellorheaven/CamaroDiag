#pragma once
#include <linux/can.h>
#include <optional>
#include <string>
#include <vector>

namespace cd::sim::vcan {
// Convert only classic data frames, never RTR, error or FD frames.
std::optional<std::string> encode(const can_frame& frame);
std::optional<can_frame> decode(const std::string& line);
// Parse one complete synthetic CANUSB response atomically. BEL means
// rejected request, not an ECU reply. Invalid records fail closed.
struct Reply {
    bool accepted=false;
    std::vector<can_frame> frames;
};
std::optional<Reply> parseReply(const std::string& wire,bool extended);
}
