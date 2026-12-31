#pragma once
#include "esp32s3_native_can_board.h"
#include "esp32s3_efuse_hmac.h"
#include <esp_system.h>

namespace cd {
// Board-specific evidence provider. It must bind snapshots to the real USB
// attach generation, host credential generation, local operator approval,
// power stability, allowlist and an independently qualified board profile.
// No USB packet may set any of these facts.
class Esp32S3LocalCanEvidence {
 public:
  using Snapshot=J1979LocalUsbOwner::Snapshot;
  virtual ~Esp32S3LocalCanEvidence()=default;
  virtual Snapshot snapshot(const J1979UsbCampaign::Profile& profile)=0;
  virtual bool qualified(const J1979UsbCampaign::Profile& profile)=0;
};

// Production trust composition: hardware eFuse HMAC + ESP-IDF RNG, with
// board/host/operator evidence supplied by an explicit platform implementation.
// It deliberately cannot invent qualification, USB identity or consent.
class Esp32S3EfuseCanTrustServices final:public Esp32S3CanTrustServices {
 public:
  explicit Esp32S3EfuseCanTrustServices(Esp32S3LocalCanEvidence& evidence)
    :evidence_(evidence){}

  Snapshot snapshot(const J1979UsbCampaign::Profile& profile)override{
    return evidence_.snapshot(profile);
  }
  bool qualified(const J1979UsbCampaign::Profile& profile)override{
    return evidence_.qualified(profile);
  }
  bool hmac(uint64_t generation,const uint8_t* data,size_t size,
            uint8_t* tag)override{
    return hmac_.calculate(generation,data,size,tag);
  }
  bool randomNonce(uint8_t* data,size_t size)override{
    if(!data||size!=J1979UsbAuthSession::NonceSize)return false;
    esp_fill_random(data,size);
    uint8_t aggregate=0;
    for(size_t i=0;i<size;++i)aggregate|=data[i];
    return aggregate!=0;
  }
  bool cryptographicKeyAvailable()const{return hmac_.available();}

 private:
  Esp32S3LocalCanEvidence& evidence_;
  Esp32S3EfuseHmac hmac_;
};
}
