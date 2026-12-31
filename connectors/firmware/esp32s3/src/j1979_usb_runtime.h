#pragma once
#include "j1979_spi_port.h"
#include "j1979_usb_service.h"

namespace cd {
// Dedicated USB byte channel. No flush/discard, auto-open, DTR toggling or
// protocol fallback. The owner supplies actual connection-generation and
// logical close callbacks; a serial available() count is not host identity.
template<class UsbStream> class EspJ1979UsbChannel final:public J1979UsbService::Channel {
 public:
  using Present=bool(*)(void* context);
  using Close=void(*)(void* context);
  EspJ1979UsbChannel(UsbStream& stream,Present present,Close close,void* context)
    :stream_(stream),present_(present),close_(close),context_(context){}
  EspJ1979UsbChannel(const EspJ1979UsbChannel&)=delete;
  EspJ1979UsbChannel& operator=(const EspJ1979UsbChannel&)=delete;
  bool present()override{return !closed_&&present_&&close_&&present_(context_);}
  uint32_t monotonicMs()override{return millis();}
  bool readExact(uint8_t* data,size_t size,uint32_t timeout)override{
    if(!data||size>4096||!timeout||!present())return false;
    const uint32_t start=monotonicMs();
    size_t offset=0;
    while(offset<size){
      if(!within(start,timeout))return false;
      if(stream_.available()<=0){delay(1);continue;}
      const int byte=stream_.read();
      if(byte<0)return false;
      data[offset++]=uint8_t(byte);
    }
    return within(start,timeout);
  }
  bool writeExact(const uint8_t* data,size_t size,uint32_t timeout)override{
    if(!data||size>4096||!timeout||!present())return false;
    const uint32_t start=monotonicMs();
    size_t offset=0;
    while(offset<size){
      if(!within(start,timeout))return false;
      const int available=stream_.availableForWrite();
      if(available<=0){delay(1);continue;}
      size_t count=size-offset;
      if(count>64)count=64;
      if(count>size_t(available))count=size_t(available);
      // Never retry a short/uncertain write. The concrete USB stream type
      // must expose availableForWrite(); Arduino's abstract Stream does not.
      if(stream_.write(data+offset,count)!=count)return false;
      offset+=count;
    }
    return within(start,timeout);
  }
  bool checkNoBufferedInput()override{
    return present()&&stream_.available()==0&&present();
  }
  void close()override{
    if(!closed_){closed_=true;if(close_)close_(context_);}
  }
 private:
  bool within(uint32_t start,uint32_t timeout){
    return present()&&uint32_t(monotonicMs()-start)<timeout;
  }
  UsbStream& stream_;Present present_;Close close_;void* context_;bool closed_=false;
};

// Native single-MCU composition for the DIY MVP. The ESP32-S3 TWAI
// controller is the physical CAN controller; there is no STM32/SPI bridge.
inline J1979UsbCampaign::Report serveJ1979NativeUsb(
    J1979UsbService::Channel& channel,J1979UsbAuthSession::Security& security,
    HostSessionArbiter& arbiter,J1979UsbCampaign::Owner& owner,
    J1979CanReadLink& twai,const J1979UsbCampaign::Profile& profile,
    J1979CanReadExchange::Result& scratch){
  if(profile.freeze||profile.live)return J1979UsbCampaign::Report{};
  return J1979UsbService::serveNative(channel,security,arbiter,owner,twai,scratch);
}

// Legacy interprocessor composition retained for archived bench experiments;
// it is not selected by the active ESP32-S3/TWAI MVP firmware.
inline J1979UsbCampaign::Report serveJ1979RemoteUsb(
    J1979UsbService::Channel& channel,J1979UsbAuthSession::Security& security,
    HostSessionArbiter& arbiter,J1979UsbCampaign::Owner& owner,
    readlink::SpiMasterPort& spi,const J1979UsbCampaign::Profile& profile,
    J1979CanReadExchange::Result& scratch){
  if(profile.freeze||profile.live)return J1979UsbCampaign::Report{};
  readlink::SpiTransport transport(spi);
  readlink::Client client(transport,profile.tx,profile.rx,profile.extended);
  return J1979UsbService::serve(channel,security,arbiter,owner,client,scratch);
}

inline J1979UsbCampaign::Report serveJ1979RemoteFreezeUsb(
    J1979UsbService::Channel& channel,J1979UsbAuthSession::Security& security,
    HostSessionArbiter& arbiter,J1979UsbCampaign::Owner& owner,
    readlink::SpiMasterPort& spi,const J1979UsbCampaign::Profile& profile,
    J1979CanReadExchange::Result& scratch){
  if(!profile.freeze||profile.live||!profile.freezeScope.valid())return J1979UsbCampaign::Report{};
  readlink::SpiTransport transport(spi);
  readlink::Client client(transport,profile.tx,profile.rx,profile.extended,&profile.freezeScope);
  return J1979UsbService::serveFreeze(channel,security,arbiter,owner,client,scratch);
}
inline J1979UsbCampaign::Report serveJ1979RemoteLiveUsb(
    J1979UsbService::Channel& channel,J1979UsbAuthSession::Security& security,
    HostSessionArbiter& arbiter,J1979UsbCampaign::Owner& owner,
    readlink::SpiMasterPort& spi,const J1979UsbCampaign::Profile& profile,
    J1979CanReadExchange::Result& scratch){
  if(profile.freeze||!profile.live||!profile.liveScope.valid()||
     profile.budgetMs!=profile.liveScope.budgetMs)return J1979UsbCampaign::Report{};
  class Wait final:public J1979LiveCampaign::Waiter {
   public:
    explicit Wait(J1979UsbService::Channel& channel):channel_(channel){}
    bool waitMs(uint32_t duration)override{
      if(!duration||duration>20||!channel_.present())return false;
      delay(duration);return channel_.present();
    }
   private:
    J1979UsbService::Channel& channel_;
  } waiter(channel);
  readlink::SpiTransport transport(spi);
  readlink::Client client(transport,profile.tx,profile.rx,profile.extended,nullptr,&profile.liveScope);
  return J1979UsbService::serveLive(channel,security,arbiter,owner,client,scratch,waiter);
}
}
