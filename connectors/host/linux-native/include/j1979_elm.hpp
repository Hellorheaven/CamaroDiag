#pragma once
#include "j1979_legacy.hpp"
#include "j1979_legacy_freeze_plan.hpp"
#include <functional>
#include <memory>
#include <stdexcept>
#include <utility>
namespace cd::legacy {
struct Cancelled : std::runtime_error { Cancelled():std::runtime_error("Legacy session cancelled"){} };
struct TransportError : std::runtime_error {using std::runtime_error::runtime_error;};
// A complete prompt received after its deadline is still a transport
// failure. Read-only evidence collectors may retain its raw transcript;
// other consumers continue to handle it as TransportError.
struct LateResponse : TransportError {
    std::string raw;
    explicit LateResponse(std::string response)
        :TransportError("ELM prompt arrived late"),raw(std::move(response)){}
};
using Current=std::function<bool()>;
using Clock=std::function<std::uint64_t()>;
class Link {
public:
    virtual ~Link()=default;
    // Explicit local descriptor retirement. A false result is not proof of closure.
    virtual bool finish(){return false;}
    virtual std::string command(std::string_view,unsigned timeout_ms)=0;
};
class MutationSession;
class Elm {
    friend class MutationSession;
    Link& link_;
    Protocol protocol_;
    bool headered_,ready_{},used_{},maintenance_used_{};
    Current current_;
    std::string command(std::string_view,unsigned timeout);
public:
    Elm(Link&,Protocol,bool headered,Current);
    Elm(const Elm&)=delete;
    Elm& operator=(const Elm&)=delete;
    void configure();
    std::string exchange(Bytes request,unsigned timeout);
    std::string exchange_freeze(const FreezePlan&,Bytes,unsigned timeout);
    std::string probe(unsigned timeout);
    bool headered()const{return headered_;}
    Protocol protocol()const{return protocol_;}
    bool ready()const{return ready_;}
    // Retire the logical session when an enclosing acquisition rejects an
    // in-flight exchange. The owning Link still controls descriptor closure.
    void invalidate() noexcept {ready_=false;}
};
std::unique_ptr<Link> serial_link(std::string_view port,unsigned baud,Current current);
std::uint64_t monotonic_ms();
}
