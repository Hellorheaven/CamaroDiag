#pragma once
#include <array>
#include <filesystem>
#include <optional>
#include <cstdint>
#include <functional>
#include <span>
#include <string>
#include <string_view>
#include <vector>

namespace cd::usbdiscovery {
using Bytes=std::vector<std::uint8_t>;
enum class Op:std::uint8_t {ping=1,caps=2,status=3};
struct Frame {Op op;std::uint16_t sequence;Bytes payload;};
Bytes encode(const Frame&);
Frame decode(std::span<const std::uint8_t>);
struct Capabilities {
    bool hs_can{},sw_can{},eeprom_read{},eeprom_write{},ecu_flash{},j2534{};
    bool any()const noexcept{return hs_can||sw_can||eeprom_read||eeprom_write||ecu_flash||j2534;}
};
Capabilities parse_caps(std::string_view);
void parse_status(std::string_view);
std::string parse_ascii_reply(Op,std::span<const std::uint8_t>);
// Transport callbacks return actual counts. A zero-byte read can denote a
// serial timeout, never a successful reply. No ECU operations are admitted.
struct Transport {
    std::function<std::size_t(std::span<const std::uint8_t>,std::uint64_t)> write;
    std::function<std::size_t(std::span<std::uint8_t>,std::uint64_t)> read;
    std::function<std::uint64_t()> clock;
    bool bounded_read_timeouts{};
};
// Historical command admission and local enumeration, without probing.
struct Command {
    bool help{},list{},binary{};
    std::string port;
    std::string action;
};
Command parse_command(std::span<const std::string_view>);
struct PortInfo {
    std::string port,description;
    std::optional<std::string> vid,pid;
};
PortInfo describe_port(std::string_view,const std::filesystem::path& sys_tty);
std::vector<PortInfo> list_ports();
std::string port_json(const PortInfo&);
int cli(int,char**);
class Session {
    Transport io_;
    bool binary_,closed_{};
    unsigned next_{};
    std::uint64_t deadline(unsigned)const;
    void current(std::uint64_t)const;
    void send(std::span<const std::uint8_t>,std::uint64_t);
    void exact(std::span<std::uint8_t>,std::uint64_t);
public:
    Session(Transport,bool binary);
    Session(const Session&)=delete;
    Session& operator=(const Session&)=delete;
    bool closed()const noexcept{return closed_;}
    std::string execute(Op);
    std::array<std::string,3> verify();
};
}
