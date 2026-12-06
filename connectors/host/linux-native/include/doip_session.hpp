#pragma once
#include "doip_discovery.hpp"
#include "doip_dtc.hpp"
#include "doip_archive.hpp"
#include <atomic>
#include <chrono>
#include <memory>
#include <mutex>
namespace cd::doip {
using Deadline=std::chrono::steady_clock::time_point;
struct TlsError:Error {using Error::Error;};
struct DeadlineError:Error {using Error::Error;};
struct InventoryTraceError:std::runtime_error {using std::runtime_error::runtime_error;};
struct NegativeResponse:Error {
    std::uint8_t service,code;
    NegativeResponse(std::uint8_t service,std::uint8_t code);
};
// Stream transport is already connected. It is not a routing or UDS engine.
// Reads return actual byte counts; 0 means EOF. Polling must not consume data.
class Stream {
public:
    virtual ~Stream()=default;
    virtual void write(View,Deadline)=0;
    virtual std::size_t read(std::span<std::uint8_t>,Deadline)=0;
    virtual bool pending(Deadline)=0;
    virtual void finish()=0;
};
struct StreamOptions {
    bool tls{true};
    std::string ca_file,client_cert,client_key;
    void validate()const;
};
struct Route {
    Gateway gateway;
    std::uint16_t tester{},ecu{};
    unsigned timeout_ms{3000},p2_ms{3000},p2_star_ms{3000};
    // Optional absolute bound shared by connect, TLS handshake and activation.
    std::optional<Deadline> activation_deadline;
    std::uint8_t activation_type{};
    std::optional<std::array<std::uint8_t,4>> oem;
    bool tls{true};
    Current current;
    Trace trace;
    void validate()const;
};
// Validate trust files before opening the explicitly selected numeric route.
// A caller can prepare the factory before sending discovery datagrams.
using StreamFactory=std::function<std::unique_ptr<Stream>(const Route&,std::uint16_t port)>;
StreamFactory prepare_stream(const StreamOptions&);
namespace detail {
// Internal test seam: production passes prepare_stream, not user-provided
// code. Allows failures during retirement to be tested at the real CLI boundary.
using PrepareStream=std::function<StreamFactory(const StreamOptions&)>;
int run_discovery_cli(int,char**,const PrepareStream&);
}
using InventoryTrace=std::function<void(std::uint16_t,std::string_view,std::string_view,std::string_view,View)>;
using InventoryProgress=std::function<void(const json::Value::Array&,std::size_t)>;
json::Value inventory_ecus(const Route&,std::span<const std::uint16_t>,const Discovery&,const StreamFactory&,bool obd,
    InventoryTrace={},InventoryProgress={});
// The interactive sequence path is separate from typed read operations.
class ApprovedSequence {
    Gateway gateway_;
    std::uint16_t tester_,ecu_;
    bool tls_;
    std::vector<Bytes> commands_;
    ApprovedSequence(const Route&,std::vector<Bytes>);
    friend std::optional<ApprovedSequence> confirm_sequence(const Route&,std::vector<Bytes>,
        const std::function<std::string()>&,const std::function<void(std::string_view)>&,bool);
    friend class Session;
public:
    ApprovedSequence(const ApprovedSequence&)=delete;
    ApprovedSequence& operator=(const ApprovedSequence&)=delete;
    ApprovedSequence(ApprovedSequence&&)=default;
    ApprovedSequence& operator=(ApprovedSequence&&)=default;
};
// The caller supplies the interactive terminal adapter. The frozen sequence,
// route and transport are shown before two explicit confirmations.
std::optional<ApprovedSequence> confirm_sequence(const Route&,std::vector<Bytes>,
    const std::function<std::string()>& read,const std::function<void(std::string_view)>& display,bool french=false);
// Ordinary reads remain limited to their typed request constructors.
class Session {
    Route route_;
    std::unique_ptr<Stream> stream_;
    std::mutex lock_;
    // Observable state must not read stream_ while another thread retires it.
    std::atomic<bool> closed_{false};
    void check(Deadline)const;
    void close_failure()noexcept;
    void send(unsigned,View,Deadline);
    Bytes receive(Deadline);
    bool alive(const Packet&,Deadline);
    void drain(Deadline);
    void idle_owned(unsigned milliseconds);
    void identity_owned(std::string_view,bool obd);
    Bytes exchange_owned(View,std::optional<Deadline> = {},bool approved_sequence=false);
    std::string vin_owned(std::string_view,std::uint16_t,std::optional<Deadline> = {});
    Bytes did_owned(std::uint16_t,unsigned sid=0x22,std::optional<Deadline> = {});
    unsigned obd_owned(std::string_view);
public:
    Session(Route,std::unique_ptr<Stream>);
    ~Session();
    Session(const Session&)=delete;
    Session& operator=(const Session&)=delete;
    void finish();
    bool closed()const noexcept{return closed_.load(std::memory_order_acquire);}
    std::string verify_vin(std::string_view expected);
    Bytes read_verified_did(std::string_view expected,std::uint16_t did,bool scaling=false);
    json::Value identify_obd(std::string_view expected);
    json::Value read_obd_did(std::string_view expected,std::uint16_t did);
    json::Value read_dids(std::string_view expected,const Layout&,bool obd=false);
    json::Value read_dtc(std::string_view expected,const DtcRead&);
    using ReplyProgress=std::function<void(unsigned,View)>;
    std::vector<Bytes> execute_sequence(ApprovedSequence,ReplyProgress={});
    using CaptureProgress=std::function<void(unsigned,std::size_t,std::size_t)>;
    struct Capture {Bytes first,second;};
    Capture capture_region(doip_archive::Scope,CaptureProgress={});
    using Sample=std::function<void(const json::Value&)>;
    json::Value monitor(std::string_view expected,std::optional<std::uint16_t> did,const Layout&,unsigned samples,unsigned interval_ms,bool obd,Sample on_sample={});
};
}
