#pragma once
#include <cstddef>
#include <cstdint>

namespace cd::firmware_update {
// Physical maintenance transport only. No cryptographic identity, account,
// or diagnostic application is implied by this interface.
class PhysicalUpdateUsb{
public:
    enum class Read{empty,byte,disconnected,fault};
    virtual ~PhysicalUpdateUsb()=default;
    virtual bool exclusive_isolated_usb()const=0;
    virtual Read read(std::uint8_t&)=0;
    virtual bool write_all(const std::uint8_t*,std::size_t)=0;
    virtual void close()=0;
};
}
