#pragma once
#include <cstddef>
#include <cstdint>
#include "j1979_freeze_scope.h"
#include "j1979_live_scope.h"

namespace cd {
// Passive application record classifier, after the caller has verified link
// framing and selected the responder. Does not send frames, enable a driver,
// aggregate anonymous records, authorize a write or certify hardware support.
class J1979ReadEvidence {
 public:
  enum class Variant { ClassicCan, Legacy };
  enum class Result { Invalid, Negative, Pending, Positive, Raw };

  static bool readRequest(Variant variant,const uint8_t* req,size_t n) {
    if(!req||!n)return false;
    const uint8_t mode=req[0];
    if(n==1)return mode==3||mode==7||mode==10;
    if(n==2)return mode==1||mode==6||mode==9||
      (variant==Variant::ClassicCan&&mode==8&&req[1]%32==0);
    if(n==3){
      if(mode==2)return req[2]==0;
      return variant==Variant::Legacy&&mode==5&&req[2]!=0&&
        (req[2]&(req[2]-1u))==0;
    }
    if(variant!=Variant::Legacy||n!=7||mode!=8||req[1]%32!=0)return false;
    for(size_t i=2;i<n;++i)if(req[i])return false;
    return true;
  }

  // Widths shared with the host PID definitions. Unknown widths are
  // reported as correlated raw records, not validated decoded measurements.
  static size_t pidWidth(uint8_t pid){
    switch(pid){
      case 0x01:case 0xa6:return 4;
      case 0x0c:case 0x10:case 0x1f:case 0x21:case 0x22:case 0x23:
      case 0x31:case 0x32:case 0x3c:case 0x3d:case 0x3e:case 0x3f:
      case 0x42:case 0x43:case 0x44:case 0x4d:case 0x4e:case 0x53:
      case 0x54:case 0x59:case 0x5d:case 0x5e:case 0x63:return 2;
      case 0x04:case 0x05:case 0x06:case 0x07:case 0x08:case 0x09:
      case 0x0a:case 0x0b:case 0x0d:case 0x0e:case 0x0f:case 0x11:
      case 0x13:case 0x1d:case 0x2c:case 0x2d:case 0x2e:case 0x2f:
      case 0x30:case 0x33:case 0x45:case 0x46:case 0x47:case 0x48:
      case 0x49:case 0x4a:case 0x4b:case 0x4c:case 0x52:case 0x5a:
      case 0x5b:case 0x5c:case 0x61:case 0x62:return 1;
      default:return 0;
    }
  }

  // These are separately decoded engineering views on the host. Preserve
  // CJ/1 RAW status (not a claim of sensor validity), but reject incorrect
  // lengths/reserved presence bits on new firmware acquisitions.
  struct MultiLayout { size_t width; uint8_t mask; uint8_t rangeOffset; };
  static MultiLayout multiLayout(uint8_t pid){
    if(pid>=0x14&&pid<=0x1b)return {2,0,0};
    if((pid>=0x24&&pid<=0x2b)||(pid>=0x34&&pid<=0x3b))return {4,0,0};
    switch(pid){
      case 0x64:return {5,0,0};
      case 0x66:case 0x73:case 0x74:case 0x87:return {5,3,0};
      case 0x67:return {3,3,0};
      case 0x68:case 0x69:return {7,0x3f,0};
      case 0x6a:case 0x6c:case 0x72:case 0x77:return {5,15,0};
      case 0x6b:return {5,0xff,4};
      case 0x6d:return {11,0x3f,0};
      case 0x6e:case 0x78:case 0x79:case 0x7c:case 0x98:case 0x99:return {9,15,0};
      // Later J1979 revisions use the high nibble for NOx no-result flags.
      // The record is still RAW; historically valid low masks remain valid.
      case 0x83:return {9,255,0};
      case 0x6f:return {3,15,2};
      case 0x70:return {10,0x3f,0};
      case 0x71:return {6,0x3f,0};
      case 0x75:case 0x76:case 0x8f:return {7,15,0};
      case 0x7a:case 0x7b:return {7,7,0};
      case 0x7f:return {13,7,0};
      case 0x81:case 0x82:case 0x89:case 0x8a:return {41,31,0};
      case 0x84:case 0x8d:case 0x8e:return {1,0,0};
      case 0x85:return {10,15,0};
      case 0x8b:return {7,127,0};
      case 0x8c:case 0x9c:return {17,255,0};
      case 0x93:return {3,1,0};
      case 0x94:return {12,63,0};
      default:return {0,0,0};
    }
  }

  // Status-only PIDs retain their original raw/positive host classification.
  static size_t statusWidth(uint8_t pid){
    switch(pid){
      case 3:case 0x92:return 2;
      case 0x12:case 0x13:case 0x1c:case 0x1d:case 0x1e:
      case 0x51:case 0x7d:case 0x7e:return 1;
      case 0x90:return 3;
      case 0x91:return 5;
      case 0x70:return 10;
      case 0x71:return 6;
      case 0x8b:case 0x8f:return 7;
      case 0x94:return 12;
      default:return 0;
    }
  }

  static bool validStatus(uint8_t pid,const uint8_t* data,size_t size){
    const auto width=statusWidth(pid);
    if(!data||!width||width!=size)return false;
    switch(pid){
      case 0x1e:return !(data[0]&0xfeu);
      case 0x7d:case 0x7e:case 0x91:return !(data[0]&0xf0u);
      case 0x70:return !(data[0]&0xc0u)&&!(data[9]&0xf0u);
      case 0x71:return !(data[0]&0xc0u)&&!(data[5]&0xf0u);
      case 0x8b:return !(data[0]&0x80u)&&!(data[1]&0xf0u);
      case 0x8f:return !(data[0]&0xf0u)&&!(data[1]&0xfcu)&&!(data[4]&0xfcu);
      case 0x90:return !(data[0]&0x80u);
      case 0x94:return !(data[0]&0xc0u)&&!(data[1]&0x80u);
      default:return true;
    }
  }

  static bool validMulti(MultiLayout layout,const uint8_t* data,size_t size){
    if(!data||!layout.width||size!=layout.width)return false;
    if(layout.mask&&(data[0]&uint8_t(~layout.mask)))return false;
    if(layout.rangeOffset){
      const unsigned mask=(1u<<layout.rangeOffset)-1u;
      if(data[0]&(data[0]>>layout.rangeOffset)&mask)return false;
    }
    return true;
  }

  // Basic Mode 09 identity data: CALID/CVN records and ECU name.
  // Use the same bounded record layout as the native host decoder.
  static bool paddedAscii(const uint8_t* data,size_t size){
    if(!data||!size)return false;
    while(size&&data[size-1]==0)--size;
    if(!size)return false;
    for(size_t i=0;i<size;++i)if(data[i]<0x20||data[i]>0x7e)return false;
    return true;
  }

  static bool validBasicInfo(uint8_t type,const uint8_t* reply,size_t len){
    if(!reply||len<3)return false;
    const size_t count=reply[2];
    switch(type){
      case 4:
        if(count<1||count>16||len!=3+16*count)return false;
        for(size_t i=0;i<count;++i)if(!paddedAscii(reply+3+i*16,16))return false;
        return true;
      case 6:
        return count>=1&&count<=64&&len==3+4*count;
      case 10:
        return count==1&&len==23&&reply[7]=='-'&&
          paddedAscii(reply+3,4)&&paddedAscii(reply+8,15);
      default:return false;
    }
  }

  static bool validExtendedInfo(uint8_t type,const uint8_t* reply,size_t len){
    if(len<3)return false;
    const size_t count=reply[2];
    if(type==8||type==11){
      if(type==8&&count!=16&&count!=20&&count!=28)return false;
      if(type==11&&count!=16&&count!=18)return false;
      return len==3+count*2;
    }
    if(type==13||type==15){
      if(count!=1||len!=20)return false;
      size_t start=3;
      while(start<len&&reply[start]==0)++start;
      if(start==len)return false;
      for(size_t i=start;i<len;++i)if(reply[i]<32||reply[i]>126)return false;
      return true;
    }
    return false;
  }

  // Scope-specific admission and correlation. Extra manufacturer frames
  // are not interpreted with the frame-zero measurement catalogue.
  static Result classifyFreeze(const J1979FreezeScope& scope,
      const uint8_t* req,size_t n,const uint8_t* reply,size_t len){
    if(!scope.allows(req,n)||!reply||!len||len>4095)return Result::Invalid;
    // Frame zero uses the same documented widths as the selected CAN
    // campaign. Other frame numbers remain explicitly raw-only.
    if(n==2||req[2]==0)return classifySelectedCan(req,n,reply,len);
    if(reply[0]==0x7f){
      if(len!=3||reply[1]!=2||!reply[2])return Result::Invalid;
      return reply[2]==0x78?Result::Pending:Result::Negative;
    }
    if(len<=3||reply[0]!=0x42||reply[1]!=req[1]||reply[2]!=req[2])
      return Result::Invalid;
    if(req[1]%32==0)return len==7&&
      !(req[1]==0xe0&&(reply[6]&1u))?Result::Positive:Result::Invalid;
    if(req[1]==2)return len==5?Result::Positive:Result::Invalid;
    return Result::Raw;
  }

  // Explicit raw-only recording: preserve the exact application payload,
  // even when a documented numeric width is unknown or differs. Admission
  // VIN and bitmap requests retain the strict existing structural checks.
  static Result classifyLive(const J1979LiveScope& scope,const uint8_t* req,
      size_t n,const uint8_t* reply,size_t len){
    if(!scope.allows(req,n)||!reply||!len||len>4095)return Result::Invalid;
    if(req[0]==9||req[1]%32==0)
      return classify(Variant::ClassicCan,req,n,reply,len);
    if(reply[0]==0x7f){
      if(len!=3||reply[1]!=1||!reply[2])return Result::Invalid;
      return reply[2]==0x78?Result::Pending:Result::Negative;
    }
    return len>=3&&reply[0]==0x41&&reply[1]==req[1]?Result::Raw:Result::Invalid;
  }

  // Width/support admission for newly implemented Mode 01 records. Kept
  // separate from historical CJ/1 classification: earlier RAW captures
  // remain replayable and host decoders independently validate measurements.
  static MultiLayout selectedExtendedLayout(uint8_t pid){
    switch(pid){
      case 0x95:return {9,0xf,0}; // SCR ammonia storage
      case 0x96:return {6,0x7,0}; // Hydrocarbon doser
      case 0x97:return {5,0x3,0}; // NOx mass rates
      case 0x9a:return {6,0xf,0};
      case 0x9b:return {4,0xff,0};
      case 0x9d:return {4,0x0,0};
      case 0x9e:return {2,0x0,0};
      case 0x9f:return {9,0xff,0};
      case 0xa1:return {9,0xff,0};
      case 0xa2:return {2,0x0,0};
      case 0xa3:return {9,0x3f,0};
      case 0xa4:return {4,0x3,0};
      case 0xa5:return {4,0x3,0};
      case 0xa7:return {9,0xff,0};
      case 0xa8:return {9,0xff,0};
      case 0xa9:return {4,0,0}; // A9 switch state; keep undocumented bits raw
      case 0xaa:return {1,0x0,0};
      case 0xab:return {9,0x1f,0};
      case 0xac:return {4,0x3,0};
      case 0xaf:return {2,0x0,0};
      case 0xb0:return {5,0x3,0};
      case 0xb2:return {1,0x0,0};
      case 0xb4:return {10,0xff,0};
      case 0xb5:return {19,0xff,0};
      case 0xb6:return {19,0xff,0};
      case 0xb3:return {19,0xff,0};
      case 0xb7:return {7,0x3f,0};
      case 0xb8:return {2,0x0,0};
      case 0xb9:return {4,0x0,0};
      case 0xbb:return {37,0xff,0};
      case 0xbc:return {37,0xff,0};
      case 0xbd:return {37,0xff,0};
      case 0xbe:return {10,0xff,0};
      case 0xbf:return {19,0xff,0};
      case 0xc1:return {19,0xff,0};
      case 0xc2:return {28,0xff,0};
      case 0xba:return {5,0,0};
      case 0xc5:return {5,3,0};
      case 0xae:return {5,3,0};
      case 0xb1:return {6,0x3f,0};
      case 0xc3:return {3,3,0};
      case 0xc4:return {8,0,0};
      case 0xc6:return {8,15,0};
      case 0xc7:return {2,0,0}; // Distance since reflash or replacement
      case 0xc8:return {1,0,0}; // Warning lamp states; retain all raw bits
      case 0xc9:return {17,0xff,0};
      case 0xcb:return {5,0x03,0};
      case 0xcc:case 0xcd:return {17,0xff,0}; // Eight signed 16-bit electric motor channels
      case 0xce:return {9,0x0f,0};
      case 0xcf:return {9,0x0f,0};
      case 0xd0:return {7,0x07,0};
      case 0xd1:return {4,0x00,0};
      case 0xd2:return {3,0x03,0};
      case 0xd4:return {4,0x00,0};
      case 0xd9:return {4,0x00,0};
      case 0xda:return {4,0x00,0};
      case 0xd3:return {4,0x00,0};
      case 0xd5:return {11,0x0f,0};
      case 0xd6:return {2,0x00,0};
      case 0xd7:return {5,0x07,0};
      case 0xdc:return {41,0x1f,0};
      case 0xd8:return {1,0,0};
      default:return {0,0,0};
    }
  }

  // New selected CAN acquisition applies the host's additional documented
  // Mode 01 layouts and rejects contradictory monitor records.
  // Keep the generic historical classifier unchanged for raw replay.
  static Result classifySelectedCan(const uint8_t* req,size_t n,
      const uint8_t* reply,size_t len){
    if(len>4095)return Result::Invalid;
    // A selected CAN read accepts the complete unsigned count byte for
    // CALID/CVN, as on the hosts. The legacy archive classifier retains
    // its original 16/64 bounds; do not reinterpret historical evidence.
    if(req&&n==2&&req[0]==9&&(req[1]==4||req[1]==6)&&
        reply&&len>=3&&reply[0]==0x49&&reply[1]==req[1]){
      const size_t count=reply[2];
      const size_t width=req[1]==4?16u:4u;
      if(!count||len!=3+count*width)return Result::Invalid;
      if(req[1]==4){
        for(size_t i=0;i<count;++i){
          const uint8_t* field=reply+3+i*width;
          if(!paddedAscii(field,width))return Result::Invalid;
          bool nonblank=false;
          for(size_t j=0;j<width;++j)
            if(field[j]!=0&&field[j]!=0x20){nonblank=true;break;}
          if(!nonblank)return Result::Invalid;
        }
      }
      return Result::Positive;
    }
    const auto shape=classify(Variant::ClassicCan,req,n,reply,len);
    // New selected CAN records only. Do not change archived CJ/1 classification.
    const auto hasText=[](const uint8_t* p,size_t width){
      for(size_t i=0;i<width;++i)if(p[i]!=0&&p[i]!=0x20)return true;
      return false;
    };
    if(shape==Result::Positive&&n==2&&req[0]==9){
      if(req[1]==10&&(!hasText(reply+3,4)||!hasText(reply+8,15)))return Result::Invalid;
    }
    if(shape==Result::Raw&&n==2&&req[0]==9){
      if((req[1]==0x0d||req[1]==0x0f)&&!hasText(reply+3,len-3))return Result::Invalid;
      if(req[1]==0x10)return len==4&&reply[2]==1?Result::Raw:Result::Invalid;
      if(req[1]==0x12||req[1]==0x14)return len==5&&reply[2]==1?Result::Raw:Result::Invalid;
      if(req[1]==0x11){
        if(len!=14||reply[2]!=1||reply[3]!='G'||reply[4]!='T'||
           reply[5]!='R'||reply[6]!='_'||reply[10]!='.')return Result::Invalid;
        for(size_t i=7;i<14;++i){
          if(i==10)continue;
          if(reply[i]<'0'||reply[i]>'9')return Result::Invalid;
        }
      }
    }
    // PID 01 is the baseline for current-cycle readiness. Its first
    // byte (MIL + DTC count) is fully defined, unlike PID 41 byte A.
    if(shape==Result::Positive&&n==2&&req[0]==1&&req[1]==1){
      const uint8_t reserved=(reply[3]&8u)?0x14u:0x10u;
      if((reply[3]&0x80u)||((reply[4]|reply[5])&reserved))return Result::Invalid;
    }
    // Frozen records have the same documented data width, but the
    // current-cycle semantic masks and live scaling context do not
    // establish the meaning of an archived measurement.
    if(shape==Result::Raw&&n==3&&req[0]==2){
      const uint8_t pid=req[1];
      size_t width=multiLayout(pid).width;
      if(!width)width=statusWidth(pid);
      if(!width)width=selectedExtendedLayout(pid).width;
      if(!width){
        switch(pid){
          case 0x41:case 0x4f:case 0x50:width=4;break;
          case 0x5f:width=1;break;
          case 0x65:width=2;break;
          case 0x86:width=5;break;
          case 0x88:width=13;break;
          default:break;
        }
      }
      if(width&&len!=3+width)return Result::Invalid;
    }
    if(shape==Result::Raw&&n==2&&req[0]==1){
      const auto extended=selectedExtendedLayout(req[1]);
      if(extended.width&&!validMulti(extended,reply+2,len-2))return Result::Invalid;
      if(req[1]==0x8e&&reply[2]<125)return Result::Invalid;
      // These definitions are already implemented on all three hosts.
      // Keep RAW status so that CJ/1 historical classification stays stable.
      switch(req[1]){
        case 0xc6: // particulate monitoring states, separate from counters
          if(len!=10||(reply[3]&0x80u))return Result::Invalid;
          break;
        case 0x5f: // declared heavy-duty emissions requirement
          if(len!=3)return Result::Invalid;
          break;
        case 0x65: // independent support and state bits for auxiliary inputs
          if(len!=4||(reply[2]&0xf0u)||(reply[3]&0xf0u))
            return Result::Invalid;
          break;
        case 0x86: // independently available PM mass sensors
          if(len!=7||(reply[2]&0xfcu))return Result::Invalid;
          break;
        case 0x88: { // SCR current state and rolling history
          if(len!=15||(reply[2]&0x70u)||
             (!(reply[2]&0x80u)&&(reply[2]&0x0fu)))return Result::Invalid;
          const auto word=[reply](size_t i)->unsigned{
            return (unsigned(reply[i])<<8)|unsigned(reply[i+1]);
          };
          // Match the host TID 03 evidence admission. The current block
          // has not yet rolled over; archived blocks may equal 10000 km.
          if(word(7)>=10000u||word(5)>word(7)||
             word(9)>10000u||word(11)>10000u||word(13)>10000u)
            return Result::Invalid;
          break;
        }
        default:break;
      }
    }
    if(shape!=Result::Positive||n!=2||req[0]!=6||req[1]%32==0)
      return shape;
    // The structural classifier has already checked record boundaries.
    // At most 454 records; compare encoded values and limits, not scales.
    for(size_t i=1;i<len;i+=9){
      for(size_t j=1;j<i;j+=9){
        if(reply[i+1]!=reply[j+1]||reply[i+2]!=reply[j+2])continue;
        for(size_t k=3;k<9;++k)
          if(reply[i+k]!=reply[j+k])return Result::Invalid;
      }
    }
    return shape;
  }

  static Result classify(Variant variant,const uint8_t* req,size_t n,
                         const uint8_t* reply,size_t len) {
    if(!readRequest(variant,req,n)||!reply||!len||len>4095)return Result::Invalid;
    const uint8_t mode=req[0];
    if(reply[0]==0x7f){
      if(len!=3||reply[1]!=mode||reply[2]==0)return Result::Invalid;
      return reply[2]==0x78?Result::Pending:Result::Negative;
    }
    if(reply[0]!=mode+0x40u)return Result::Invalid;
    const bool legacy=variant==Variant::Legacy;
    if(mode==3||mode==7||mode==10){
      if(legacy)return len==7?Result::Positive:Result::Invalid;
      if(len<2||len!=2u+2u*reply[1])return Result::Invalid;
      for(size_t i=2;i<len;i+=2)if(!reply[i]&&!reply[i+1])return Result::Invalid;
      return Result::Positive;
    }
    if(len<2||reply[1]!=req[1])return Result::Invalid;
    const bool page=req[1]%32==0;
    if(mode==2||mode==5){
      if(len<3||reply[2]!=req[2])return Result::Invalid;
    }
    if(page){
      size_t offset=mode==2||mode==5||
        (legacy&&(mode==6||mode==8||mode==9))?3u:2u;
      if(len!=offset+4)return Result::Invalid;
      if(legacy&&mode==6&&reply[2]!=0xff)return Result::Invalid;
      if(legacy&&mode==8&&reply[2]!=0)return Result::Invalid;
      if(legacy&&mode==9&&reply[2]!=1)return Result::Invalid;
      if(req[1]==0xe0&&(reply[len-1]&1u))return Result::Invalid;
      return Result::Positive;
    }
    if(mode==1||mode==2){
      size_t offset=mode==2?3u:2u;
      if(mode==2&&req[1]==2)return len==5?Result::Positive:Result::Invalid;
      if(legacy&&len>7)return Result::Invalid;
      if((req[1]>=6&&req[1]<=9)||(req[1]>=0x55&&req[1]<=0x58)){
        if(len==offset+1)return req[1]<0x55?Result::Positive:Result::Raw;
        return len==offset+2?Result::Raw:Result::Invalid;
      }
      if(mode==1&&req[1]==0x41){
        if(len!=offset+4||reply[offset]!=0||(reply[offset+1]&0x80u))return Result::Invalid;
        const uint8_t reserved=(reply[offset+1]&8u)?0x14u:0x10u;
        return ((reply[offset+2]|reply[offset+3])&reserved)?Result::Invalid:Result::Raw;
      }
      if(mode==1){
        if(req[1]==0x4f||req[1]==0x50){
          if(len!=offset+4)return Result::Invalid;
          if(req[1]==0x50&&(reply[offset+1]||reply[offset+2]||reply[offset+3]))return Result::Invalid;
          return Result::Raw;
        }
        if(statusWidth(req[1])&&!validStatus(req[1],reply+offset,len-offset))return Result::Invalid;
        const auto layout=multiLayout(req[1]);
        if(layout.width)return validMulti(layout,reply+offset,len-offset)?Result::Raw:Result::Invalid;
      }
      const size_t width=pidWidth(req[1]);
      if(width)return len==offset+width?Result::Positive:Result::Invalid;
      return len>offset&&(!legacy||len<=7)?Result::Raw:Result::Invalid;
    }
    if(mode==5)return len==(req[1]>=1&&req[1]<=4?4u:6u)?Result::Positive:Result::Invalid;
    if(mode==6){
      if(legacy)return len==7?Result::Positive:Result::Invalid;
      if(len<10||(len-1)%9!=0)return Result::Invalid;
      for(size_t i=1;i<len;i+=9)if(reply[i]!=req[1])return Result::Invalid;
      return Result::Positive;
    }
    if(mode==9){
      if(legacy){
        const uint8_t type=req[1];
        const bool count=type==1||type==3||type==5||type==7||
          type==9||type==12||type==14;
        return len==(count?3u:7u)&&reply[2]>0?
          Result::Positive:Result::Invalid;
      }
      if(req[1]==2){
        if(len!=20||reply[2]!=1)return Result::Invalid;
        for(size_t i=3;i<len;++i){
          uint8_t c=reply[i];
          if(!((c>='0'&&c<='9')||(c>='A'&&c<='Z'))||c=='I'||c=='O'||c=='Q')return Result::Invalid;
        }
        return Result::Positive;
      }
      if(req[1]==8||req[1]==11||req[1]==13||req[1]==15)
        return validExtendedInfo(req[1],reply,len)?Result::Raw:Result::Invalid;
      if(req[1]==4||req[1]==6||req[1]==10)
        return validBasicInfo(req[1],reply,len)?Result::Positive:Result::Invalid;
      return len>2?Result::Raw:Result::Invalid;
    }
    return Result::Invalid;
  }
};
}
