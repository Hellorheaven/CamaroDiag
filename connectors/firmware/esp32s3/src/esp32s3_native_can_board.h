#pragma once
#include "j1979_local_usb_owner.h"
#include "j1979_twai_read_link.h"
#include "esp32s3_twai_hardware.h"
#include <esp_timer.h>

namespace cd {
// Platform trust boundary for facts that cannot be inferred from USB bytes:
// physical board qualification, local operator approval, stable supply,
// allowlist, host/credential/approval generations, secure key custody and RNG.
// Production firmware must provide this from a reviewed hardware-backed
// implementation; there is deliberately no default or development key.
class Esp32S3CanTrustServices {
 public:
  using Snapshot=J1979LocalUsbOwner::Snapshot;
  virtual ~Esp32S3CanTrustServices()=default;
  virtual Snapshot snapshot(const J1979UsbCampaign::Profile& profile)=0;
  virtual bool qualified(const J1979UsbCampaign::Profile& profile)=0;
  virtual bool hmac(uint64_t credentialGeneration,const uint8_t* data,
                    size_t size,uint8_t* tag)=0;
  virtual bool randomNonce(uint8_t* data,size_t size)=0;
};

// Concrete composition of the native TWAI lifecycle and read link with the
// local USB owner's Board contract. TrustServices remains an explicit
// platform dependency rather than a fabricated USB identity or software key.
class Esp32S3NativeCanBoard final:public J1979LocalUsbOwner::Board {
 public:
  using Pins=Esp32S3TwaiHardware::Pins;

  Esp32S3NativeCanBoard(Esp32S3CanTrustServices& trust,const Pins& pins,
      const J1979UsbCampaign::Profile& approved)
    :trust_(trust),approved_(approved),
     hardware_(pins,&qualifiedThunk,&admissionThunk,this),
     link_(&readAdmissionThunk,this){}

  Esp32S3NativeCanBoard(const Esp32S3NativeCanBoard&)=delete;
  Esp32S3NativeCanBoard& operator=(const Esp32S3NativeCanBoard&)=delete;

  bool safeInitialize(){
    if(!profileMatches(approved_)||approved_.extended||approved_.freeze||approved_.live)
      return false;
    return hardware_.safeInitialize();
  }

  // Bind once, immediately after constructing J1979LocalUsbOwner. Until then
  // both the TWAI TX gate and the read-link admission remain closed.
  bool bindOwner(J1979LocalUsbOwner& owner){
    if(owner_||hardware_.running()||hardware_.recoveryRequired())return false;
    owner_=&owner;
    return true;
  }

  Snapshot snapshot(const J1979UsbCampaign::Profile& profile)override{
    Snapshot s{};
    if(!profileMatches(profile))return s;
    s=trust_.snapshot(profile);
    if(hardware_.recoveryRequired())s.recovery=true;
    return s;
  }
  uint32_t monotonicMs()override{
    return static_cast<uint32_t>(esp_timer_get_time()/1000);
  }
  bool hmac(uint64_t generation,const uint8_t* data,size_t size,uint8_t* tag)override{
    const Snapshot s=trust_.snapshot(approved_);
    return generation&&generation==s.credential&&data&&tag&&size&&
      trust_.hmac(generation,data,size,tag)&&
      generation==trust_.snapshot(approved_).credential;
  }
  bool randomNonce(uint8_t* data,size_t size)override{
    return data&&size==J1979UsbAuthSession::NonceSize&&
      trust_.randomNonce(data,size)&&trust_.snapshot(approved_).entropyReady;
  }
  bool start(const J1979UsbCampaign::Profile& profile,uint64_t leaseGeneration)override{
    return owner_&&leaseGeneration&&profileMatches(profile)&&owner_->canAdmitted()&&
      hardware_.start(profile)&&owner_->canAdmitted()&&hardware_.running();
  }
  bool stopAndVerify()override{
    return hardware_.stopAndVerify();
  }
  void latchRecovery()override{
    hardware_.latchRecovery();
  }

  J1979CanReadLink& readLink(){return link_;}
  bool recoveryRequired()const{return hardware_.recoveryRequired();}
  bool txInhibited()const{return hardware_.txInhibited();}

 private:
  bool profileMatches(const J1979UsbCampaign::Profile& p)const{
    return p.tx==approved_.tx&&p.rx==approved_.rx&&p.extended==approved_.extended&&
      p.budgetMs==approved_.budgetMs&&p.freeze==approved_.freeze&&p.live==approved_.live&&
      !(p.freeze&&p.live);
  }
  static bool qualifiedThunk(void* context){
    auto* self=static_cast<Esp32S3NativeCanBoard*>(context);
    return self&&self->trust_.qualified(self->approved_)&&
      !self->hardware_.recoveryRequired();
  }
  static bool admissionThunk(void* context){
    auto* self=static_cast<Esp32S3NativeCanBoard*>(context);
    return self&&self->owner_&&self->owner_->canAdmitted();
  }
  static bool readAdmissionThunk(void* context){
    auto* self=static_cast<Esp32S3NativeCanBoard*>(context);
    return self&&self->owner_&&self->owner_->canAdmitted()&&self->hardware_.running();
  }

  Esp32S3CanTrustServices& trust_;
  const J1979UsbCampaign::Profile approved_;
  Esp32S3TwaiHardware hardware_;
  TwaiJ1979ReadLink link_;
  J1979LocalUsbOwner* owner_=nullptr;
};
}
