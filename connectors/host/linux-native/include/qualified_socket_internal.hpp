#pragma once
#include "j1979_isotp.h"
#include "qualified_transactions.hpp"

namespace cd::qualified::detail {
// Internal, privately owned socket. Only the exact compiled profile can
// open it; the ordinary J1979 C API remains read-only. No raw send function.
class QualifiedSocket final {
    j1979_isotp_link link_{};
    const Parameter* parameter_{};
    const Actuator* actuator_{};
    Data write_;
    bool opened_{},ever_opened_{},write_attempted_{},activate_attempted_{},activation_may_have_transmitted_{},cancel_attempted_{},normal_attempted_{};
public:
    QualifiedSocket();
    ~QualifiedSocket();
    QualifiedSocket(const QualifiedSocket&)=delete;
    QualifiedSocket& operator=(const QualifiedSocket&)=delete;
    bool open(const char* interface,const Parameter&,Bytes requested);
    bool open(const char* interface,const Actuator&);
    bool current()const noexcept;
    bool close()noexcept;
    Data exchange(Bytes,unsigned timeout_ms,const std::function<bool()>& before_send);
};
}
