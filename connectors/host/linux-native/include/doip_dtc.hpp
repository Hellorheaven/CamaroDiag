#pragma once
#include "doip_wire.hpp"
namespace cd::doip {
// One typed SID 19 read. No arbitrary request or write is exposed.
struct DtcRead {
    unsigned sub{};
    std::optional<unsigned> mask,severity,dtc,record,memory,size,group;
    std::optional<Catalog> catalog;
    bool obd{};
    Bytes request()const;
    json::Value decode(View reply)const;
};
struct DtcAction {std::string_view name;unsigned sub;bool obd;};
std::optional<DtcAction> dtc_action(std::string_view);
}
