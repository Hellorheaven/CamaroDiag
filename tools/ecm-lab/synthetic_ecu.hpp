#pragma once
#include <algorithm>
#include <cstdint>
#include <initializer_list>
#include <optional>
#include <span>
#include <string_view>
#include <vector>

namespace cd::lab {
using Pdu=std::vector<std::uint8_t>;
using Bytes=std::span<const std::uint8_t>;
// Synthetic bench IDs ONLY. Never import into the production profile catalog.
enum class Fault { normal, reject, wrong_ack, lost_ack, no_effect };
class Ecu {
    Fault fault_;
    std::uint8_t parameter_=0;
    bool actuator_=false;
    bool admitted_=true;
    static Pdu text(Pdu prefix,std::string_view value) {
        prefix.insert(prefix.end(),value.begin(),value.end());
        return prefix;
    }
    static bool is(Bytes q,std::initializer_list<std::uint8_t> expected) {
        return std::equal(q.begin(),q.end(),expected.begin(),expected.end());
    }
    std::optional<Pdu> mutation(Pdu ack,std::uint8_t service) const {
        if(fault_==Fault::reject)return Pdu{0x7f,service,0x31};
        if(fault_==Fault::lost_ack)return std::nullopt;
        if(fault_==Fault::wrong_ack){ack.back()^=1;return ack;}
        return ack;
    }
public:
    explicit Ecu(Fault fault=Fault::normal, bool admitted=true):fault_(fault),admitted_(admitted){}
    // RAM-only state. Recreate Ecu to reset, no firmware or persistent writes.
    std::optional<Pdu> exchange(Bytes q) {
        if(q.empty()||q.size()>128)return std::nullopt;
        if(is(q,{0x01,0x00}))return Pdu{0x41,0x00,0x08,0x18,0,0};
        if(is(q,{0x01,0x05}))return Pdu{0x41,0x05,130};
        if(is(q,{0x01,0x0c}))return Pdu{0x41,0x0c,0x0c,0x80};
        if(is(q,{0x01,0x0d}))return Pdu{0x41,0x0d,0};
        if(is(q,{0x09,0x00}))return Pdu{0x49,0x00,0x54,0,0,0};
        if(is(q,{0x09,0x02}))return text({0x49,0x02,1},"1G1ZZZZZ0C0000001");
        if(is(q,{0x09,0x04}))return text({0x49,0x04,1},"CDSIM00000000001");
        if(is(q,{0x09,0x06}))return Pdu{0x49,0x06,1,0,0,0,0};
        if(is(q,{0x03}))return Pdu{0x43,0,0};
        // Fixture contract: 1234 parameter, 1235 observed actuator effect.
        // 1236 is synthetic admission state; none are verified GM DIDs.
        if(is(q,{0x22,0x12,0x34}))return Pdu{0x62,0x12,0x34,parameter_};
        if(is(q,{0x22,0x12,0x35}))return Pdu{0x62,0x12,0x35,static_cast<std::uint8_t>(actuator_)};
        if(is(q,{0x22,0x12,0x36}))return Pdu{0x62,0x12,0x36,static_cast<std::uint8_t>(admitted_)};
        if(q[0]==0x3b||q[0]==0x2e) {
            const bool legacy=q[0]==0x3b;
            const auto length=legacy?3u:4u;
            if(q.size()!=length)return Pdu{0x7f,q[0],0x13};
            if((legacy?q[1]!=0xa1:(q[1]!=0x12||q[2]!=0x34))||q.back()>1)
                return Pdu{0x7f,q[0],0x31};
            if(!admitted_)return Pdu{0x7f,q[0],0x22};
            if(fault_!=Fault::reject&&fault_!=Fault::no_effect)parameter_=q.back();
            return mutation(legacy?Pdu{0x7b,0xa1}:Pdu{0x6e,0x12,0x34},q[0]);
        }
        if(is(q,{0xae,0x63,1})) {
            if(!admitted_)return Pdu{0x7f,0xae,0x22};
            if(fault_!=Fault::reject&&fault_!=Fault::no_effect)actuator_=true;
            return mutation({0xee,0x63},0xae);
        }
        // Cleanup is separately observable even after an uncertain ACK.
        if(is(q,{0xae,0})){actuator_=false;return Pdu{0xee,0};}
        if(is(q,{0x20})){actuator_=false;return Pdu{0x60};}
        // No arbitrary services, seed/key, programming, DTC clearing or flash.
        return Pdu{0x7f,q[0],0x11};
    }
};
}
