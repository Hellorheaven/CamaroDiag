#pragma once
#include "j1979_read_guard.h"
#include "esp32s3_twai_hardware.h"
#include <Preferences.h>
#include <cstring>

namespace cd {
// NVS-backed durable read-session guard. Missing or malformed records are
// reported as failures; this class never silently creates a CLEAN record.
class Esp32S3NvsReadGuardStore final:public J1979ReadGuard::Store {
 public:
  static constexpr const char* Namespace="cd_read_guard";
  static constexpr const char* Key="record";

  bool read(uint8_t* data,size_t size)override{
    if(!data||size!=J1979ReadGuard::Size)return false;
    Preferences prefs;
    if(!prefs.begin(Namespace,true))return false;
    const size_t stored=prefs.getBytesLength(Key);
    const size_t count=stored==size?prefs.getBytes(Key,data,size):0;
    prefs.end();
    return stored==size&&count==size;
  }

  bool writeVerified(const uint8_t* data,size_t size)override{
    if(!data||size!=J1979ReadGuard::Size)return false;
    Preferences prefs;
    if(!prefs.begin(Namespace,false))return false;
    const size_t written=prefs.putBytes(Key,data,size);
    uint8_t actual[J1979ReadGuard::Size]{};
    const size_t count=written==size?prefs.getBytes(Key,actual,size):0;
    prefs.end();
    return written==size&&count==size&&std::memcmp(data,actual,size)==0;
  }

  // One-time factory provisioning only. Existing records (including corrupt
  // ones) are never overwritten. The caller must first initialize and verify
  // the physical TX gate in its inhibited state with TWAI stopped.
  bool provisionClean(const Esp32S3TwaiHardware& hardware){
    if(hardware.running()||hardware.recoveryRequired()||!hardware.txInhibited())return false;
    Preferences prefs;
    if(!prefs.begin(Namespace,false))return false;
    const size_t existing=prefs.getBytesLength(Key);
    bool ok=false;
    if(existing==0){
      J1979ReadGuard::Record clean;
      uint8_t encoded[J1979ReadGuard::Size]{},actual[J1979ReadGuard::Size]{};
      ok=J1979ReadGuard::encode(clean,encoded,sizeof(encoded))&&
        prefs.putBytes(Key,encoded,sizeof(encoded))==sizeof(encoded)&&
        prefs.getBytes(Key,actual,sizeof(actual))==sizeof(actual)&&
        std::memcmp(encoded,actual,sizeof(encoded))==0;
    }
    prefs.end();
    return ok;
  }
};
}
