#pragma once
#include <cstddef>
#include <cstdint>
#include <cstring>
#include <esp_err.h>
#include <esp_hmac.h>

namespace cd {
// Hardware-backed HMAC adapter for the ESP32-S3 eFuse HMAC peripheral.
// The key is provisioned out-of-band into an HMAC_UP eFuse block; this code
// never contains, reads or provisions key bytes. The host must hold the
// matching per-device credential in its protected credential store.
//
// Define CD_HMAC_EFUSE_KEY_ID to one of HMAC_KEY0..HMAC_KEY5 in the
// reviewed production board profile. No default key slot is selected.
class Esp32S3EfuseHmac {
 public:
#if defined(CD_HMAC_EFUSE_KEY_ID)
  static constexpr hmac_key_id_t KeyId=static_cast<hmac_key_id_t>(CD_HMAC_EFUSE_KEY_ID);
#endif
  static constexpr size_t TagSize=32;
  static constexpr size_t MaxInput=256;

  bool available()const {
#if defined(CD_HMAC_EFUSE_KEY_ID)
    static const uint8_t probe=0x43;
    uint8_t tag[TagSize]{};
    return esp_hmac_calculate(KeyId,&probe,sizeof(probe),tag)==ESP_OK;
#else
    return false;
#endif
  }

  bool calculate(uint64_t credentialGeneration,const uint8_t* data,
                 size_t size,uint8_t* tag)const {
#if defined(CD_HMAC_EFUSE_KEY_ID)
    if(!credentialGeneration||!data||!size||!tag||size>MaxInput)return false;
    // Domain-separate this protocol and bind the tag to the credential
    // generation. The generation is not accepted from the USB payload.
    uint8_t message[16+MaxInput]{};
    static constexpr uint8_t domain[16]={
      'C','a','m','a','r','o','D','i','a','g','-','C','U','1',0,1
    };
    std::memcpy(message,domain,sizeof(domain));
    for(unsigned i=0;i<8;++i)
      message[8+i]^=uint8_t(credentialGeneration>>(8*i));
    std::memcpy(message+sizeof(domain),data,size);
    const bool ok=esp_hmac_calculate(KeyId,message,sizeof(domain)+size,tag)==ESP_OK;
    std::memset(message,0,sizeof(message));
    return ok;
#else
    (void)credentialGeneration;(void)data;(void)size;(void)tag;
    return false;
#endif
  }
};
}
