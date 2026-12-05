#pragma once
#include "native_json.hpp"
#include <array>
#include <cstdint>
#include <map>
#include <optional>
#include <span>
#include <stdexcept>
#include <string>
#include <string_view>
#include <vector>

namespace cd::doip {
using Bytes=std::vector<std::uint8_t>;
using View=std::span<const std::uint8_t>;
constexpr std::size_t max_payload=1024u*1024u;
struct Error:std::invalid_argument{using std::invalid_argument::invalid_argument;};
struct Refusal:Error {
    std::string layer;
    std::uint8_t code;
    Refusal(std::string layer,std::uint8_t code);
};
struct Header {
    std::uint8_t version;
    std::uint16_t kind;
    std::uint32_t length;
};
struct Packet {
    Header header;
    View body; // Borrows the caller's original bytes.
};
bool valid_vin(std::string_view);
std::string hex(View);
std::string hex_number(std::uint32_t,unsigned digits);
Bytes encode(unsigned version,unsigned kind,View body={});
Header header(View);
Packet decode(View);
void require_no_header_nack(const Packet&);
struct Gateway {
    std::string host;
    std::optional<std::string> vin;
    std::uint16_t logical_address{};
    std::uint8_t version{};
    std::string eid,gid;
    std::uint8_t further_action{};
    std::optional<std::uint8_t> sync_status;
    bool same_identity(const Gateway&)const;
};
using Eid=std::array<std::uint8_t,6>;
Bytes discovery_request(const std::optional<std::string>& vin={},const std::optional<Eid>& eid={});
Gateway parse_identity(std::string_view host,View raw,const std::optional<std::string>& expected_vin={});
json::Value gateway_json(const Gateway&);
json::Value parse_status(View raw,unsigned version,bool power);
using Layout=std::vector<std::pair<std::uint16_t,std::uint16_t>>;
using Catalog=std::map<std::uint16_t,std::uint16_t>;
Layout parse_did_layout(std::string_view);
void validate_did_layout(const Layout&,bool monitor=false);
Catalog parse_stored_did_lengths(std::string_view);
Catalog parse_extended_record_lengths(std::string_view);
void validate_record_catalog(const Catalog&,bool extended=false);
std::vector<std::uint16_t> parse_ecu_inventory(std::string_view);
std::vector<Bytes> parse_commands(std::string_view);
View positive(View request,View reply);
json::Value decode_did_layout(View,const Layout&);
void require_sample_identity(const json::Value&,std::string_view expected,bool obd);
json::Value decode_stored_records(unsigned record,View,const Catalog&);
json::Value decode_all_stored_records(View,const Catalog&);
Bytes extended_records_request(unsigned dtc,unsigned record,const Catalog&);
json::Value decode_extended_records(unsigned dtc,unsigned record,View,const Catalog&);
json::Value decode_snapshot_records(unsigned dtc,unsigned record,View,const Catalog&);
json::Value dtc_status_flags(unsigned status,unsigned availability);
json::Value dtc_filter(unsigned mask,unsigned availability);
}
