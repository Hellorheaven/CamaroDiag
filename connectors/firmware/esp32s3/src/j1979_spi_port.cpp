#include "j1979_spi_port.h"

namespace cd {
bool EspJ1979SpiPort::transfer(const uint8_t* tx,uint8_t* rx,uint32_t remainingMs){
  if(!tx||!rx||!admitted()||!remainingMs)return false;
  const uint32_t start=monotonicMs();
  // SPIClass is synchronous. Exclusive ownership is essential: its
  // internal mutex is not a deadline-aware admission mechanism.
  spi_.beginTransaction(SPISettings(hz_,MSBFIRST,SPI_MODE0));
  if(!admitted()||uint32_t(monotonicMs()-start)>=remainingMs){
    spi_.endTransaction();return false;
  }
  digitalWrite(cs_,LOW);
  // Keep one CS assertion for the complete CI/2 slot, but split the
  // synchronous transfer into short pieces so a revoked lease or expired
  // budget is observed between pieces instead of only after all 32 bytes.
  // A partial slot is terminal; the caller will latch the normal fault path.
  for(size_t offset=0;offset<readlink::Size;){
    if(!admitted()||uint32_t(monotonicMs()-start)>=remainingMs){
      digitalWrite(cs_,HIGH);
      spi_.endTransaction();
      return false;
    }
    const size_t count=(readlink::Size-offset)<4?(readlink::Size-offset):4;
    spi_.transferBytes(tx+offset,rx+offset,count);
    offset+=count;
  }
  const bool complete=admitted()&&uint32_t(monotonicMs()-start)<remainingMs;
  digitalWrite(cs_,HIGH);
  spi_.endTransaction();
  return complete;
}
void EspJ1979SpiPort::fault(){
  if(failed_)return;
  failed_=true;
  // No second SPI transfer, reset or implicit recovery. The board owner
  // must quiesce both processors through its independent interlock.
  if(fault_)fault_();
}
}
