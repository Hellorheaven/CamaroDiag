#pragma once
#include "doip_wire.hpp"
#include <functional>
namespace cd::doip {
using Current=std::function<bool()>;
using Trace=std::function<void(std::string_view direction,std::string_view transport,std::string_view host,View)>;
struct Discovery {
    enum class Mode {unicast,broadcast,listen_ipv4,multicast_ipv6,listen_ipv6,unique_vin};
    Mode mode{Mode::unicast};
    std::string host;
    std::string listen_host{"0.0.0.0"};
    unsigned interface_index{};
    unsigned timeout_ms{3000};
    std::uint16_t port{13400};
    std::size_t max_results{32};
    std::optional<std::string> vin;
    std::optional<Eid> eid;
    Current current;
    Trace trace;
};
std::string endpoint(std::string_view);
std::vector<Gateway> discover(const Discovery&);
namespace detail {
// Shared unique-VIN selection; the production entry point always passes
// the standard broadcast destination. Tests use an isolated loopback peer.
std::vector<Gateway> discover_unique_vin(const Discovery&,std::string_view destination);
}
json::Value status(const Gateway&,bool power,const Discovery&);
int discovery_cli(int,char**);
}
