#pragma once
#include <winsock2.h>
#include <string>
#include <cstdint>

namespace cd::virtual_pt {
// Explicit private IPv4 endpoint, exact synthetic greeting, no discovery,
// vendor DLL, fallback, reconnect or retransmission.
class Rpc {
public:
    Rpc()=default;
    // Explicit PassThruClose is required before unloading the DLL. Do not
    // call WinSock cleanup from a global destructor under the loader lock.
    ~Rpc()=default;
    Rpc(const Rpc&)=delete;
    Rpc& operator=(const Rpc&)=delete;
    bool open(std::string& error);
    bool exchange(const std::string& command,std::uint32_t timeoutMs,std::string& reply,std::string& error);
    void close() noexcept;
    bool connected()const noexcept{return socket_!=INVALID_SOCKET;}
private:
    SOCKET socket_=INVALID_SOCKET;
    bool started_=false;
};
}
