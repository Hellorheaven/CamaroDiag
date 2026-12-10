#include "../j1979_read_evidence.h"
#include "../isotp_observer.h"
#include <cassert>
#include <cstring>
#include <initializer_list>
using E=cd::J1979ReadEvidence;
using V=E::Variant;
using R=E::Result;
int main(){
  const uint8_t dtc[]={3},canZero[]={0x43,0},legacyZero[]={0x43,0,0,0,0,0,0};
  assert(E::classify(V::ClassicCan,dtc,1,canZero,2)==R::Positive);
  assert(E::classify(V::Legacy,dtc,1,canZero,2)==R::Invalid);
  assert(E::classify(V::Legacy,dtc,1,legacyZero,7)==R::Positive);
  assert(E::classify(V::ClassicCan,dtc,1,legacyZero,7)==R::Invalid);
  const uint8_t truncated[]={0x43,1,0x12};
  assert(E::classify(V::ClassicCan,dtc,1,truncated,3)==R::Invalid);
  const uint8_t zeroDeclared[]={0x43,1,0,0};
  assert(E::classify(V::ClassicCan,dtc,1,zeroDeclared,4)==R::Invalid);
  const uint8_t pending[]={0x7f,3,0x78},negative[]={0x7f,3,0x11};
  assert(E::classify(V::ClassicCan,dtc,1,pending,3)==R::Pending);
  assert(E::classify(V::Legacy,dtc,1,negative,3)==R::Negative);
  const uint8_t clear[]={4},clearAck[]={0x44},evap[]={8,1};
  assert(!E::readRequest(V::ClassicCan,clear,1)&&!E::readRequest(V::ClassicCan,evap,2));
  assert(E::classify(V::ClassicCan,clear,1,clearAck,1)==R::Invalid);
  const uint8_t oxygen[]={5,0,1},oxygenPage[]={0x45,0,1,0x80,0,0,0};
  assert(!E::readRequest(V::ClassicCan,oxygen,3));
  assert(E::classify(V::Legacy,oxygen,3,oxygenPage,7)==R::Positive);
  const uint8_t sensorMask[]={5,0,3};
  assert(!E::readRequest(V::Legacy,sensorMask,3));
  const uint8_t inventory[]={8,0,0,0,0,0,0},controlPage[]={0x48,0,0,0x80,0,0,0};
  assert(E::classify(V::Legacy,inventory,7,controlPage,7)==R::Positive);
  const uint8_t invalidInventory[]={8,0,0,0,0,0,1};
  assert(!E::readRequest(V::Legacy,invalidInventory,7));
  const uint8_t mid[]={6,1},canMonitor[]={0x46,1,1,0x24,0,1,0,0,0,2},
    legacyMonitor[]={0x46,1,0x81,0,1,0,2};
  assert(E::classify(V::ClassicCan,mid,2,canMonitor,10)==R::Positive);
  assert(E::classify(V::Legacy,mid,2,legacyMonitor,7)==R::Positive);
  assert(E::classify(V::Legacy,mid,2,canMonitor,10)==R::Invalid);
  const uint8_t modernIptReq[]={9,8};
  uint8_t modernIpt[59]={0x49,8,28};
  assert(E::classifySelectedCan(modernIptReq,2,modernIpt,sizeof modernIpt)==R::Raw);
  assert(E::classifySelectedCan(modernIptReq,2,modernIpt,sizeof modernIpt-1)==R::Invalid);
  modernIpt[2]=27;
  assert(E::classifySelectedCan(modernIptReq,2,modernIpt,sizeof modernIpt)==R::Invalid);
  const uint8_t protocolReq[]={9,0x10},protocolInfo[]={0x49,0x10,1,2};
  const uint8_t infoCycleReq[]={9,0x12},cycleInfo[]={0x49,0x12,1,9,0x56};
  const uint8_t evapReq[]={9,0x14},evapDist[]={0x49,0x14,1,0,123},
    evapReset[]={0x49,0x14,1,255,255},evapBadCount[]={0x49,0x14,2,0,123};
  assert(E::classifySelectedCan(evapReq,2,evapDist,sizeof evapDist)==R::Raw);
  assert(E::classifySelectedCan(evapReq,2,evapReset,sizeof evapReset)==R::Raw);
  assert(E::classifySelectedCan(evapReq,2,evapBadCount,sizeof evapBadCount)==R::Invalid);
  assert(E::classifySelectedCan(evapReq,2,evapDist,sizeof evapDist-1)==R::Invalid);
  const uint8_t gtrReq[]={9,0x11},gtrInfo[]={0x49,0x11,1,'G','T','R','_','0','0','1','.','0','0','2'};
  assert(E::classifySelectedCan(protocolReq,2,protocolInfo,sizeof protocolInfo)==R::Raw);
  assert(E::classifySelectedCan(infoCycleReq,2,cycleInfo,sizeof cycleInfo)==R::Raw);
  assert(E::classifySelectedCan(gtrReq,2,gtrInfo,sizeof gtrInfo)==R::Raw);
  assert(E::classifySelectedCan(protocolReq,2,protocolInfo,sizeof protocolInfo-1)==R::Invalid);
  assert(E::classifySelectedCan(infoCycleReq,2,cycleInfo,sizeof cycleInfo-1)==R::Invalid);
  assert(E::classifySelectedCan(gtrReq,2,gtrInfo,sizeof gtrInfo-1)==R::Invalid);
  const uint8_t info[]={9,0},legacyInfo[]={0x49,0,1,0xc0,0,0,0};
  assert(E::classify(V::Legacy,info,2,legacyInfo,7)==R::Positive);
  assert(E::classify(V::ClassicCan,info,2,legacyInfo,7)==R::Invalid);
  const uint8_t iptCount[]={9,7},iptCountReply[]={0x49,7,9};
  const uint8_t dieselIpt[]={9,11},dieselFragment[]={0x49,11,1,0,1,0,2};
  const uint8_t serialCount[]={9,12},serialCountReply[]={0x49,12,5};
  const uint8_t serial[]={9,13},serialFragment[]={0x49,13,1,0,0,0,0};
  assert(E::classify(V::Legacy,iptCount,2,iptCountReply,3)==R::Positive);
  assert(E::classify(V::Legacy,dieselIpt,2,dieselFragment,7)==R::Positive);
  assert(E::classify(V::Legacy,dieselIpt,2,dieselFragment,3)==R::Invalid);
  assert(E::classify(V::Legacy,serialCount,2,serialCountReply,3)==R::Positive);
  assert(E::classify(V::Legacy,serial,2,serialFragment,7)==R::Positive);
  const uint8_t coolant[]={1,5},goodCoolant[]={0x41,5,90},badCoolant[]={0x41,5,90,0};
  assert(E::classify(V::ClassicCan,coolant,2,goodCoolant,3)==R::Positive);
  assert(E::classify(V::ClassicCan,coolant,2,badCoolant,4)==R::Invalid);
  const uint8_t odometer[]={1,0xa6},odoReply[]={0x41,0xa6,0x00,0x12,0xd6,0x87};
  assert(E::classify(V::ClassicCan,odometer,2,odoReply,sizeof(odoReply))==R::Positive);
  assert(E::classify(V::ClassicCan,odometer,2,odoReply,sizeof(odoReply)-1)==R::Invalid);
  const uint8_t unknown[]={1,0xa1},raw[]={0x41,0xa1,1,2},echoOnly[]={0x41,0xa1};
  assert(E::classify(V::ClassicCan,unknown,2,raw,4)==R::Raw);
  assert(E::classify(V::ClassicCan,unknown,2,echoOnly,2)==R::Invalid);
  const uint8_t finalPage[]={1,0xe0},badNext[]={0x41,0xe0,0,0,0,1};
  assert(E::classify(V::ClassicCan,finalPage,2,badNext,6)==R::Invalid);
  // Known multi-signal replies must be structurally sound even when the
  // firmware deliberately leaves interpretation to the host.
  const uint8_t aecdReq[]={1,0x81};
  uint8_t aecd[43]={0x41,0x81,0x1f};
  std::memset(aecd+3,0xff,40);
  assert(E::classify(V::ClassicCan,aecdReq,2,aecd,sizeof(aecd))==R::Raw);
  assert(E::classify(V::ClassicCan,aecdReq,2,aecd,sizeof(aecd)-1)==R::Invalid);
  assert(E::classify(V::Legacy,aecdReq,2,aecd,sizeof(aecd))==R::Invalid);
  aecd[2]=0x20;
  assert(E::classify(V::ClassicCan,aecdReq,2,aecd,sizeof(aecd))==R::Invalid);
  const uint8_t egrReq[]={1,0x6b};
  uint8_t egr[]={0x41,0x6b,0x21,100,100,0,0};
  assert(E::classify(V::ClassicCan,egrReq,2,egr,sizeof(egr))==R::Raw);
  assert(E::classify(V::Legacy,egrReq,2,egr,sizeof(egr))==R::Raw);
  egr[2]=0x11;
  assert(E::classify(V::ClassicCan,egrReq,2,egr,sizeof(egr))==R::Invalid);
  const uint8_t scrReq[]={1,0x85};
  uint8_t scr[12]={0x41,0x85,0x0f};
  assert(E::classify(V::ClassicCan,scrReq,2,scr,sizeof(scr))==R::Raw);
  scr[2]=0x10;
  assert(E::classify(V::ClassicCan,scrReq,2,scr,sizeof(scr))==R::Invalid);
  // The new selected acquisition guard follows the existing host layouts
  // for 5F, 86 and 88 without retroactively changing historical CJ/1 replay.
  const uint8_t emissionReq[]={1,0x5f};
  uint8_t emission[]={0x41,0x5f,0x0e,0};
  for(unsigned code=0;code<=255;++code){
    emission[2]=static_cast<uint8_t>(code);
    assert(E::classifySelectedCan(emissionReq,2,emission,3)==R::Raw);
  }
  assert(E::classifySelectedCan(emissionReq,2,emission,4)==R::Invalid);
  assert(E::classify(V::ClassicCan,emissionReq,2,emission,4)==R::Raw);
  const uint8_t auxReq[]={1,0x65};
  uint8_t aux[]={0x41,0x65,0,0,0};
  for(unsigned support=0;support<=255;++support){
    aux[2]=static_cast<uint8_t>(support);
    for(unsigned state=0;state<=255;++state){
      aux[3]=static_cast<uint8_t>(state);
      const bool valid=support<=15&&state<=15;
      assert(E::classifySelectedCan(auxReq,2,aux,4)==
        (valid?R::Raw:R::Invalid));
    }
  }
  aux[2]=0x0f;aux[3]=0x0f;
  assert(E::classifySelectedCan(auxReq,2,aux,3)==R::Invalid);
  assert(E::classifySelectedCan(auxReq,2,aux,5)==R::Invalid);
  assert(E::classify(V::ClassicCan,auxReq,2,aux,3)==R::Raw);
  const uint8_t pmReq[]={1,0x86};
  uint8_t pm[]={0x41,0x86,0,0xff,0xff,0xff,0xff,0};
  for(unsigned mask=0;mask<=255;++mask){
    pm[2]=static_cast<uint8_t>(mask);
    assert(E::classifySelectedCan(pmReq,2,pm,7)==
      (mask<=3?R::Raw:R::Invalid));
  }
  pm[2]=3;
  assert(E::classifySelectedCan(pmReq,2,pm,6)==R::Invalid);
  assert(E::classifySelectedCan(pmReq,2,pm,8)==R::Invalid);
  assert(E::classify(V::ClassicCan,pmReq,2,pm,6)==R::Raw);
  const uint8_t scrHistoryReq[]={1,0x88};
  uint8_t scrHistory[16]={0x41,0x88};
  scrHistory[3]=0xff; scrHistory[4]=0xff; // All historical reason bits are allowed.
  for(unsigned state=0;state<=255;++state){
    scrHistory[2]=static_cast<uint8_t>(state);
    const bool valid=state==0||(state>=0x80&&state<=0x8f);
    assert(E::classifySelectedCan(scrHistoryReq,2,scrHistory,15)==
      (valid?R::Raw:R::Invalid));
  }
  scrHistory[2]=0x8f;
  const auto setWord=[&](size_t offset,unsigned value){
    scrHistory[offset]=static_cast<uint8_t>(value>>8);
    scrHistory[offset+1]=static_cast<uint8_t>(value);
  };
  setWord(5,9999);setWord(7,9999);
  for(size_t offset:{9u,11u,13u})setWord(offset,10000);
  assert(E::classifySelectedCan(scrHistoryReq,2,scrHistory,15)==R::Raw);
  setWord(5,10000);
  assert(E::classifySelectedCan(scrHistoryReq,2,scrHistory,15)==R::Invalid);
  setWord(5,9999);setWord(7,10000);
  assert(E::classifySelectedCan(scrHistoryReq,2,scrHistory,15)==R::Invalid);
  setWord(7,9999);
  for(size_t offset:{9u,11u,13u}){
    setWord(offset,10001);
    assert(E::classifySelectedCan(scrHistoryReq,2,scrHistory,15)==R::Invalid);
    // Historical replay keeps the complete raw exchange without qualification.
    assert(E::classify(V::ClassicCan,scrHistoryReq,2,scrHistory,15)==R::Raw);
    setWord(offset,10000);
  }
  std::memset(scrHistory+5,0xff,10);
  assert(E::classifySelectedCan(scrHistoryReq,2,scrHistory,15)==R::Invalid);
  assert(E::classify(V::ClassicCan,scrHistoryReq,2,scrHistory,15)==R::Raw);
  std::memset(scrHistory+5,0,10);
  assert(E::classifySelectedCan(scrHistoryReq,2,scrHistory,15)==R::Raw);
  assert(E::classifySelectedCan(scrHistoryReq,2,scrHistory,14)==R::Invalid);
  assert(E::classifySelectedCan(scrHistoryReq,2,scrHistory,16)==R::Invalid);
  scrHistory[2]=0x01;
  assert(E::classify(V::ClassicCan,scrHistoryReq,2,scrHistory,15)==R::Raw);
  for(const auto* req:{emissionReq,auxReq,pmReq,scrHistoryReq}){
    const uint8_t nrc[]={0x7f,1,0x11};
    const uint8_t pendingReply[]={0x7f,1,0x78};
    assert(E::classifySelectedCan(req,2,nrc,sizeof(nrc))==R::Negative);
    assert(E::classifySelectedCan(req,2,pendingReply,sizeof(pendingReply))==R::Pending);
  }
  // Exact Mode 01 widths and presence masks for new acquisitions.
  // The status remains RAW; no firmware-side engineering values are invented.
  struct ExtendedFixture { uint8_t pid; size_t width; uint8_t mask; };
  const ExtendedFixture extendedFixtures[]={
    {0x95,9,0xf},
    {0x96,6,0x7},
    {0x97,5,0x3},
    {0x9a,6,0xf},
    {0x9b,4,0xff},
    {0x9d,4,0x0},
    {0x9e,2,0x0},
    {0x9f,9,0xff},
    {0xa1,9,0xff},
    {0xa2,2,0x0},
    {0xa3,9,0x3f},
    {0xa4,4,0x3},
    {0xa5,4,0x3},
    {0xa7,9,0xff},
    {0xa8,9,0xff},
    {0xaa,1,0x0},
    {0xab,9,0x1f},
    {0xac,4,0x3},
    {0xaf,2,0x0},
    {0xb0,5,0x3},
    {0xb2,1,0x0},
    {0xb4,10,0xff},
    {0xb5,19,0xff},
    {0xb6,19,0xff},
    {0xb3,19,0xff},
    {0xb7,7,0x3f},
    {0xb8,2,0x0},
    {0xb9,4,0x0},
    {0xbb,37,0xff},
    {0xbc,37,0xff},
    {0xbd,37,0xff},
    {0xbe,10,0xff},
    {0xbf,19,0xff},
    {0xc1,19,0xff},
    {0xc2,28,0xff},
    {0xba,5,0},
    {0xc5,5,3},
    {0xae,5,3},
    {0xb1,6,0x3f},
    {0xc3,3,3},
    {0xc4,8,0},
    {0xc6,8,15},
    {0xc7,2,0},
    {0xc8,1,0},
    {0xc9,17,0xff},
    {0xcb,5,0x03},
    {0xcc,17,0xff},
    {0xd3,4,0x00},
    {0xd5,11,0x0f},
    {0xd6,2,0x00},
    {0xd7,5,0x07},
    {0xdc,41,0x1f},
    {0xd8,1,0},
    {0xce,9,0x0f},
    {0xcf,9,0x0f},
    {0xd0,7,0x07},
    {0xd1,4,0x00},
    {0xd2,3,0x03},
    {0xd4,4,0x00},
    {0xd9,4,0x00},
    {0xda,4,0x00},
    {0xcd,17,0xff},
    {0xa9,4,0},
  };
  for(const auto& item:extendedFixtures){
    const uint8_t req[]={1,item.pid};
    uint8_t response[48]={0x41,item.pid};
    for(unsigned mask=0;mask<256;++mask){
      response[2]=static_cast<uint8_t>(mask);
      const bool valid=!item.mask||!(mask&static_cast<unsigned>(uint8_t(~item.mask)));
      assert(E::classifySelectedCan(req,2,response,item.width+2)==(valid?R::Raw:R::Invalid));
    }
    response[2]=0;
    assert(E::classifySelectedCan(req,2,response,item.width+1)==R::Invalid);
    assert(E::classifySelectedCan(req,2,response,item.width+3)==R::Invalid);
    // Historical records remain raw even if an old capture used a different width.
    assert(E::classify(V::ClassicCan,req,2,response,item.width+3)==R::Raw);
    const uint8_t nrc[]={0x7f,1,0x12},pending[]={0x7f,1,0x78};
    assert(E::classifySelectedCan(req,2,nrc,sizeof nrc)==R::Negative);
    assert(E::classifySelectedCan(req,2,pending,sizeof pending)==R::Pending);
  }
  const uint8_t particulateReq[]={1,0xc6};
  uint8_t particulateReply[]={0x41,0xc6,15,0,0,0,0,0,0,0};
  for(unsigned state=0;state<256;++state){
    particulateReply[3]=static_cast<uint8_t>(state);
    assert(E::classifySelectedCan(particulateReq,2,particulateReply,sizeof particulateReply)==(state<128?R::Raw:R::Invalid));
    assert(E::classify(V::ClassicCan,particulateReq,2,particulateReply,sizeof particulateReply)==R::Raw);
  }
  const uint8_t noxReq[]={1,0x83};
  uint8_t noxReply[12]={0x41,0x83};
  for(unsigned mask=0;mask<256;++mask){
    noxReply[2]=static_cast<uint8_t>(mask);
    assert(E::classifySelectedCan(noxReq,2,noxReply,11)==R::Raw);
    assert(E::classify(V::ClassicCan,noxReq,2,noxReply,11)==R::Raw);
  }
  assert(E::classifySelectedCan(noxReq,2,noxReply,10)==R::Invalid);
  assert(E::classifySelectedCan(noxReq,2,noxReply,12)==R::Invalid);
  const uint8_t frictionReq[]={1,0x8e};
  uint8_t frictionReply[]={0x41,0x8e,0};
  for(unsigned raw=0;raw<256;++raw){
    frictionReply[2]=static_cast<uint8_t>(raw);
    assert(E::classifySelectedCan(frictionReq,2,frictionReply,3)==(raw>=125?R::Raw:R::Invalid));
    assert(E::classify(V::ClassicCan,frictionReq,2,frictionReply,3)==R::Raw);
  }
  const uint8_t calReq[]={9,4},cvnReq[]={9,6},nameReq[]={9,10};
  uint8_t blankCal[19]={0x49,4,1};
  std::memset(blankCal+3,' ',16);
  assert(E::classify(V::ClassicCan,calReq,2,blankCal,sizeof(blankCal))==R::Positive);
  assert(E::classifySelectedCan(calReq,2,blankCal,sizeof(blankCal))==R::Invalid);
  blankCal[8]='A';
  assert(E::classifySelectedCan(calReq,2,blankCal,sizeof(blankCal))==R::Positive);
  uint8_t blankName[23]={0x49,10,1};
  std::memcpy(blankName+3,"A-B1-",5);
  std::memset(blankName+8,' ',15);
  assert(E::classify(V::ClassicCan,nameReq,2,blankName,sizeof(blankName))==R::Positive);
  assert(E::classifySelectedCan(nameReq,2,blankName,sizeof(blankName))==R::Invalid);
  blankName[8]='X';
  assert(E::classifySelectedCan(nameReq,2,blankName,sizeof(blankName))==R::Positive);
  uint8_t calReply[35]={0x49,4,2};
  std::memcpy(calReply+3,"CAL_A",5);
  std::memcpy(calReply+19,"CAL_B",5);
  assert(E::classify(V::ClassicCan,calReq,2,calReply,sizeof(calReply))==R::Positive);
  assert(E::classify(V::ClassicCan,calReq,2,calReply,sizeof(calReply)-1)==R::Invalid);
  calReply[4]=0;
  assert(E::classify(V::ClassicCan,calReq,2,calReply,sizeof(calReply))==R::Invalid);
  calReply[4]='A';std::memset(calReply+19,0,16);
  assert(E::classify(V::ClassicCan,calReq,2,calReply,sizeof(calReply))==R::Invalid);
  uint8_t excessiveCal[3+17*16]={0x49,4,17};
  std::memset(excessiveCal+3,'A',17*16);
  assert(E::classify(V::ClassicCan,calReq,2,excessiveCal,sizeof(excessiveCal))==R::Invalid);
  const uint8_t cvn[]={0x49,6,1,0x12,0x34,0x56,0x78};
  assert(E::classify(V::ClassicCan,cvnReq,2,cvn,sizeof(cvn))==R::Positive);
  assert(E::classify(V::ClassicCan,cvnReq,2,cvn,sizeof(cvn)-1)==R::Invalid);
  uint8_t excessiveCvn[3+65*4]={0x49,6,65};
  assert(E::classify(V::ClassicCan,cvnReq,2,excessiveCvn,sizeof(excessiveCvn))==R::Invalid);
  // Selected CAN must accept every nonzero count byte and keep historical
  // admission unchanged, including the previous 16/64 bounds.
  static uint8_t fullCal[4096]={0x49,4,255};
  static uint8_t fullCvn[1023]={0x49,6,255};
  std::memset(fullCal+3,'A',255*16);
  for(unsigned count=1;count<=255;++count){
    fullCal[2]=static_cast<uint8_t>(count);
    fullCvn[2]=static_cast<uint8_t>(count);
    const size_t calLen=3+16*count,cvnLen=3+4*count;
    assert(E::classifySelectedCan(calReq,2,fullCal,calLen)==R::Positive);
    assert(E::classifySelectedCan(cvnReq,2,fullCvn,cvnLen)==R::Positive);
    assert(E::classifySelectedCan(calReq,2,fullCal,calLen-1)==R::Invalid);
    assert(E::classifySelectedCan(cvnReq,2,fullCvn,cvnLen-1)==R::Invalid);
    assert(E::classify(V::ClassicCan,calReq,2,fullCal,calLen)==(count<=16?R::Positive:R::Invalid));
    assert(E::classify(V::ClassicCan,cvnReq,2,fullCvn,cvnLen)==(count<=64?R::Positive:R::Invalid));
  }
  assert(E::classifySelectedCan(calReq,2,fullCal,4084)==R::Invalid);
  assert(E::classifySelectedCan(calReq,2,fullCal,sizeof fullCal)==R::Invalid);
  assert(E::classifySelectedCan(cvnReq,2,fullCal,4083)==R::Invalid);
  std::memset(fullCal+3+254*16,' ',16);
  assert(E::classifySelectedCan(calReq,2,fullCal,4083)==R::Invalid);
  std::memset(fullCal+3+254*16,'A',16);
  fullCal[4081]=0;
  assert(E::classifySelectedCan(calReq,2,fullCal,4083)==R::Invalid);
  fullCal[4081]='A';fullCal[4082]=0;
  assert(E::classifySelectedCan(calReq,2,fullCal,4083)==R::Positive);
  fullCal[2]=0;fullCvn[2]=0;
  assert(E::classifySelectedCan(calReq,2,fullCal,3)==R::Invalid);
  assert(E::classifySelectedCan(cvnReq,2,fullCvn,3)==R::Invalid);
  const uint8_t infoPending[]={0x7f,9,0x78},infoRefused[]={0x7f,9,0x31};
  assert(E::classifySelectedCan(calReq,2,infoPending,3)==R::Pending);
  assert(E::classifySelectedCan(cvnReq,2,infoRefused,3)==R::Negative);
  uint8_t name[23]={0x49,10,1,'E','C','M',0,'-','E','N','G','I','N','E'};
  assert(E::classify(V::ClassicCan,nameReq,2,name,sizeof(name))==R::Positive);
  name[7]=':';
  assert(E::classify(V::ClassicCan,nameReq,2,name,sizeof(name))==R::Invalid);
  name[7]='-';name[2]=2;
  assert(E::classify(V::ClassicCan,nameReq,2,name,sizeof(name))==R::Invalid);
  name[2]=1;name[9]=0;
  assert(E::classify(V::ClassicCan,nameReq,2,name,sizeof(name))==R::Invalid);
  const uint8_t sparkIpt[]={9,8};
  uint8_t sparkReply[35]={0x49,8,16};
  assert(E::classify(V::ClassicCan,sparkIpt,2,sparkReply,sizeof(sparkReply))==R::Raw);
  assert(E::classify(V::ClassicCan,sparkIpt,2,sparkReply,sizeof(sparkReply)-1)==R::Invalid);
  sparkReply[2]=2;
  assert(E::classify(V::ClassicCan,sparkIpt,2,sparkReply,sizeof(sparkReply))==R::Invalid);
  const uint8_t boostReq[]={1,0x70};
  uint8_t boost[12]={0x41,0x70,4};
  boost[11]=2;
  assert(E::classify(V::ClassicCan,boostReq,2,boost,sizeof(boost))==R::Raw);
  boost[11]=0xf2;
  assert(E::classify(V::ClassicCan,boostReq,2,boost,sizeof(boost))==R::Invalid);
  const uint8_t fuelReq[]={1,3},fuelStatus[]={0x41,3,2,8};
  assert(E::classify(V::ClassicCan,fuelReq,2,fuelStatus,sizeof(fuelStatus))==R::Raw);
  assert(E::classify(V::Legacy,fuelReq,2,fuelStatus,sizeof(fuelStatus))==R::Raw);
  assert(E::classify(V::Legacy,fuelReq,2,fuelStatus,sizeof(fuelStatus)-1)==R::Invalid);
  const uint8_t ptoReq[]={1,0x1e},ptoBad[]={0x41,0x1e,2};
  assert(E::classify(V::ClassicCan,ptoReq,2,ptoBad,sizeof(ptoBad))==R::Invalid);
  const uint8_t maxReq[]={1,0x4f},maxReply[]={0x41,0x4f,4,16,0,77};
  const uint8_t mafReq[]={1,0x50},mafReply[]={0x41,0x50,100,0,0,0};
  const uint8_t mafReserved[]={0x41,0x50,100,0,1,0};
  for(auto variant:{V::ClassicCan,V::Legacy}){
    assert(E::classify(variant,maxReq,2,maxReply,sizeof(maxReply))==R::Raw);
    assert(E::classify(variant,mafReq,2,mafReply,sizeof(mafReply))==R::Raw);
    assert(E::classify(variant,maxReq,2,maxReply,sizeof(maxReply)-1)==R::Invalid);
    assert(E::classify(variant,mafReq,2,mafReserved,sizeof(mafReserved))==R::Invalid);
  }
  const uint8_t trimReq[]={1,6},trimOne[]={0x41,6,128},trimTwo[]={0x41,6,128,144},
    trimTooLong[]={0x41,6,128,144,160},secondaryReq[]={1,0x55},secondary[]={0x41,0x55,128,144};
  assert(E::classify(V::ClassicCan,trimReq,2,trimOne,sizeof(trimOne))==R::Positive);
  assert(E::classify(V::ClassicCan,trimReq,2,trimTwo,sizeof(trimTwo))==R::Raw);
  assert(E::classify(V::Legacy,trimReq,2,trimTwo,sizeof(trimTwo))==R::Raw);
  assert(E::classify(V::ClassicCan,trimReq,2,trimTooLong,sizeof(trimTooLong))==R::Invalid);
  assert(E::classify(V::ClassicCan,secondaryReq,2,secondary,sizeof(secondary))==R::Raw);
  const uint8_t freezeTrimReq[]={2,6,0},freezeTrim[]={0x42,6,0,128,144};
  assert(E::classify(V::ClassicCan,freezeTrimReq,3,freezeTrim,sizeof(freezeTrim))==R::Raw);
  // Current selected CAN acquisition validates frozen widths, without
  // rewriting the historical classifier or applying current-cycle masks.
  struct FrozenWidth{uint8_t pid;size_t width;};
  for(const auto item: {FrozenWidth{3,2},FrozenWidth{0x18,2},FrozenWidth{0x26,4},
      FrozenWidth{0x41,4},FrozenWidth{0x4f,4},FrozenWidth{0x50,4},FrozenWidth{0x51,1},
      FrozenWidth{0x5f,1},FrozenWidth{0x65,2},FrozenWidth{0x66,5},FrozenWidth{0x86,5},
      FrozenWidth{0x88,13},FrozenWidth{0x95,9},FrozenWidth{0x96,6},
      FrozenWidth{0x97,5},FrozenWidth{0xa3,9},FrozenWidth{0xc6,8},
      FrozenWidth{0xc7,2},FrozenWidth{0xc8,1},FrozenWidth{0xc9,17},
      FrozenWidth{0xcb,5},FrozenWidth{0xcc,17},FrozenWidth{0xcd,17},
      FrozenWidth{0xce,9},FrozenWidth{0xcf,9},FrozenWidth{0xd0,7},
      FrozenWidth{0xd1,4},FrozenWidth{0xd2,3},FrozenWidth{0xd3,4},
      FrozenWidth{0xd4,4},FrozenWidth{0xd5,11},FrozenWidth{0xd6,2},
      FrozenWidth{0xd7,5},FrozenWidth{0xd8,1},FrozenWidth{0xd9,4},
      FrozenWidth{0xda,4},FrozenWidth{0xdc,41}}){
    const uint8_t q[]={2,item.pid,0};
    uint8_t response[48]={0x42,item.pid,0};
    // Nonzero reserved positions are retained as frozen raw evidence;
    // this is a width check, not a decoded current operating state.
    response[3]=0xff;
    for(size_t width=1;width<=42;++width){
      assert(E::classify(V::ClassicCan,q,3,response,3+width)==R::Raw);
      assert(E::classifySelectedCan(q,3,response,3+width)==
        (width==item.width?R::Raw:R::Invalid));
    }
    const uint8_t nrc[]={0x7f,2,0x11};
    assert(E::classifySelectedCan(q,3,nrc,sizeof(nrc))==R::Negative);
  }
  const uint8_t readinessReq[]={1,1};
  auto readiness=[&](uint8_t a,uint8_t b,uint8_t c,uint8_t d,bool valid){
    const uint8_t row[]={0x41,1,a,b,c,d};
    assert(E::classify(V::ClassicCan,readinessReq,2,row,sizeof(row))==R::Positive);
    assert(E::classifySelectedCan(readinessReq,2,row,sizeof(row))==(valid?R::Positive:R::Invalid));
  };
  for(unsigned value=0;value<256;++value){
    const auto v=static_cast<uint8_t>(value);
    readiness(v,0,0,0,true);
    readiness(0,v,0,0,(v&0x80u)==0);
    for(uint8_t b:{uint8_t(0),uint8_t(8)}){
      const uint8_t reserved=b?0x14u:0x10u;
      readiness(0,b,v,0,(v&reserved)==0);
      readiness(0,b,0,v,(v&reserved)==0);
    }
  }
  const uint8_t readinessNrc[]={0x7f,1,0x11},readinessPending[]={0x7f,1,0x78};
  assert(E::classifySelectedCan(readinessReq,2,readinessNrc,sizeof(readinessNrc))==R::Negative);
  assert(E::classifySelectedCan(readinessReq,2,readinessPending,sizeof(readinessPending))==R::Pending);
  const uint8_t readinessShort[]={0x41,1,0,0,0};
  assert(E::classifySelectedCan(readinessReq,2,readinessShort,sizeof(readinessShort))==R::Invalid);
  const uint8_t cycleReq[]={1,0x41},cycleReply[]={0x41,0x41,0,17,1,1},
    cycleReserved[]={0x41,0x41,0,128,0,0};
  assert(E::classify(V::ClassicCan,cycleReq,2,cycleReply,sizeof(cycleReply))==R::Raw);
  assert(E::classify(V::ClassicCan,cycleReq,2,cycleReserved,sizeof(cycleReserved))==R::Invalid);
  assert(E::classify(V::ClassicCan,cycleReq,2,cycleReply,sizeof(cycleReply)-1)==R::Invalid);
  // Feed only captured synthetic frames through the passive observer.
  const uint8_t vinReq[]={9,2};
  uint8_t vin[20]={0x49,2,1};
  std::memcpy(vin+3,"1G1FA1RXXR0123456",17);
  uint8_t ff[8]={0x10,20},cf1[8]={0x21},cf2[8]={0x22};
  std::memcpy(ff+2,vin,6);
  std::memcpy(cf1+1,vin+6,7);
  std::memcpy(cf2+1,vin+13,7);
  cd::IsoTpObserver observer(0x7e8,false);
  using T=cd::IsoTpObserver::Result;
  assert(observer.feed(0x7e8,false,ff,8,0)==T::Pending);
  assert(observer.feed(0x7e9,false,cf1,8,1)==T::Ignored);
  assert(observer.feed(0x7e8,false,cf1,8,2)==T::Pending);
  assert(observer.feed(0x7e8,false,cf2,8,3)==T::Complete);
  assert(E::classify(V::ClassicCan,vinReq,2,observer.message(),observer.size())==R::Positive);
  vin[3]='I';
  assert(E::classify(V::ClassicCan,vinReq,2,vin,20)==R::Invalid);
}
