#pragma once
#include "firmware_update_secure_usb.h"
#include "firmware_update_esp32_auth.h"
#include "firmware_update_esp32_trust.h"
#include "firmware_update_esp32.h"

namespace cd::firmware_update {
// Composition root for a qualified ESP32-S3 application update. Provisioned
// keys, measured running identity and physical USB isolation are supplied by
// the board lifecycle; never inferred from serial descriptors or discovery.
class Esp32SecureUpdate{
    auth::EspCrypto crypto_;
    Esp32PublisherSignature publisher_;
    Esp32NonceLedger ledger_;
    Esp32OtaMedium medium_;
    SecureUsbUpdateSession session_;
public:
    Esp32SecureUpdate(PhysicalUpdateUsb& usb,const auth::Key& credential,
        const std::uint8_t* publisher_der,std::size_t der_size,const Digest& publisher_pin,
        const Identity& installed,std::uint32_t now);
    SecureUsbUpdateSession::State poll(std::uint32_t now);
    void disconnect();
};
}
