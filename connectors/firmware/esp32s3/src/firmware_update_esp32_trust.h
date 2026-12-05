#pragma once
#include "firmware_update_trust.h"
#include <mbedtls/pk.h>

namespace cd::firmware_update {
// Only the qualified device provisioning layer can construct this with its
// immutable expected SHA-256 fingerprint and publisher DER public key.
class Esp32PublisherSignature final:public PublisherSignature {
    mbedtls_pk_context key_;
    bool ready_{};
public:
    Esp32PublisherSignature(const std::uint8_t* der,std::size_t size,const Digest& pinned);
    ~Esp32PublisherSignature()override;
    Esp32PublisherSignature(const Esp32PublisherSignature&)=delete;
    Esp32PublisherSignature& operator=(const Esp32PublisherSignature&)=delete;
    bool ready()const{return ready_;}
    bool verify(const std::uint8_t* message,std::size_t message_size,
        const std::uint8_t* signature,std::size_t signature_size)override;
};
// Dedicated local security metadata only: no binaries, accounts, licenses,
// Firebase data or arbitrary flash addresses are stored here.
class Esp32NonceLedger final:public NonceLedger {
public:
    bool consume_once(const Nonce&)override;
};
}
