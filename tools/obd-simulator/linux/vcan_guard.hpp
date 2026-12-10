#pragma once
#include <string>

namespace cd::sim::vcan {
// Accept only a dedicated network namespace containing loopback and the
// requested interface, with RTNL IFLA_INFO_KIND exactly "vcan". No
// wildcard binds, physical interfaces, vxcan or renamed physical CAN.
bool validName(const std::string& name);
unsigned isolatedInterface(const std::string& name);
}
