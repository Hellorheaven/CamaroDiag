#pragma once
#include "firmware_update_session.h"
#include <esp_ota_ops.h>
#include <esp_partition.h>

namespace cd::firmware_update {
// Slot metadata is written only after full signature/digest verification,
 // and read back against the actual running partition on the next boot.
bool load_running_slot_identity(const Board& board,Identity& out);
bool persist_verified_slot_identity(const esp_partition_t* target,const Manifest& manifest);
// This adapter stages only an inactive application slot. No raw flash,
// bootloader, partition-table, NVS or eFuse programming is exposed.
// A trusted board identity source and authenticated recovery configuration
// must be provisioned independently before a Session may use this medium.
class PhysicalUpdateUsb;
class Esp32OtaMedium final:public Medium {
    PhysicalUpdateUsb& usb_;
    Identity installed_;
    const esp_partition_t* target_{};
    esp_ota_handle_t handle_{};
    std::uint32_t expected_{},written_{};
    bool opened_{},verified_{},activated_{};
    Digest verified_digest_{};
    bool eligible()const;
public:
    Esp32OtaMedium(const Identity& qualified_identity,PhysicalUpdateUsb& usb):usb_(usb),installed_(qualified_identity){}
    ~Esp32OtaMedium()override{abort();}
    Esp32OtaMedium(const Esp32OtaMedium&)=delete;
    Esp32OtaMedium& operator=(const Esp32OtaMedium&)=delete;
    Identity identity()override;
    bool begin(std::uint32_t size)override;
    bool append(std::uint32_t offset,const std::uint8_t*,std::size_t)override;
    bool verify(std::uint32_t size,const Digest&)override;
    bool activate(const Manifest&)override;
    void abort()override;
};
}
