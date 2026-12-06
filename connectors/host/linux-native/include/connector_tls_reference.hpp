#pragma once
#include <openssl/ssl.h>
#include <cstddef>
#include <cstdint>
#include <filesystem>
#include <span>
#include <string>
#include <string_view>

namespace cd::tls_reference {
// Isolated host-side TLS simulation. Not ESP32 provisioning, USB
// authentication, an ECU transport, or an authorization to program.
enum class Role {client,server};
class Context {
    SSL_CTX* context_{};
    Role role_;
    explicit Context(SSL_CTX*,Role);
    friend class Session;
public:
    ~Context();
    Context(Context&&)noexcept;
    Context(const Context&)=delete;
    Context& operator=(const Context&)=delete;
    static Context create(Role,const std::filesystem::path& ca,
        const std::filesystem::path& certificate,const std::filesystem::path& private_key);
};
class Session {
    SSL* tls_{};
    int socket_{-1};
    unsigned timeout_ms_{};
    explicit Session(int socket,unsigned timeout_ms);
    static Session establish(Context&,int socket,unsigned timeout_ms,
        std::string_view expected_name,std::span<const std::string> pins);
public:
    ~Session();
    Session(Session&&)noexcept;
    Session(const Session&)=delete;
    Session& operator=(const Session&)=delete;
    // Once handed to these methods, the descriptor is consumed on every
    // outcome, including invalid options, a failed handshake and pin mismatch.
    static Session connect(Context&,int socket,unsigned timeout_ms,std::string_view expected_name,
        const std::string& device_sha256);
    static Session accept(Context&,int socket,unsigned timeout_ms,std::span<const std::string> host_sha256);
    std::size_t read(std::span<std::uint8_t>);
    void write(std::span<const std::uint8_t>);
};
}
