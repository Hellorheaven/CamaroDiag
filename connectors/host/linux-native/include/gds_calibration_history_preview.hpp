#pragma once
#include <array>
#include "native_evidence_io.hpp"
#include <algorithm>
#include <cstdint>
#include <cstdio>
#include <optional>
#include <string>
#include <string_view>

namespace cd::gds_history {
// Candidate offline data layout only. No adapter access or live command.
inline constexpr std::string_view command = "--inspect-gds-calibration-history";
struct Slot {
    std::uint32_t calibration{}, cvn{};
    std::string raw;
    unsigned tail{};
    std::optional<unsigned> counter;
    bool operator==(const Slot&) const = default;
};
struct Preview {
    std::string layout, order, header, payload_sha256;
    std::optional<unsigned> events;
    std::array<Slot,10> slots{};
};
struct Comparison {
    bool header_changed{};
    std::array<bool,10> calibration_changed{},cvn_changed{},tail_changed{};
    bool identical_raw_layout{};
    bool same_slot_records_regardless_of_order{};
    bool reordered_records_only{};
    unsigned shared_cal_reference_count{};
    unsigned shared_cal_raw_cvn_mismatch_count{};
    std::string first_payload_sha256,second_payload_sha256;
};
inline std::optional<Preview> decode(std::string_view input, std::string_view layout,
                                    std::string_view order);
inline bool is_canonical(const Preview& p) {
    if(p.header.size()!=4)return false;
    std::string packed=p.header;
    for(const auto& slot:p.slots){
        if(slot.raw.size()!=18)return false;
        packed+=slot.raw;
    }
    const auto checked=decode(packed,p.layout,p.order);
    return checked && p.header==checked->header &&
        p.payload_sha256==checked->payload_sha256 &&
        p.events==checked->events && p.slots==checked->slots;
}
// Same explicitly selected layout and byte order; pure offline comparison.
// Position 0 is slot 1. No chronology, ECU permission or automatic framing.
inline std::optional<Comparison> compare(const Preview&a,const Preview&b){
    if(a.layout!=b.layout||a.order!=b.order||!is_canonical(a)||!is_canonical(b))return std::nullopt;
    Comparison c{};c.header_changed=a.header!=b.header;
    c.first_payload_sha256=a.payload_sha256;
    c.second_payload_sha256=b.payload_sha256;
    c.identical_raw_layout=!c.header_changed;
    for(std::size_t i=0;i<10;++i){
        c.calibration_changed[i]=a.slots[i].calibration!=b.slots[i].calibration;
        c.cvn_changed[i]=a.slots[i].cvn!=b.slots[i].cvn;
        c.tail_changed[i]=a.slots[i].tail!=b.slots[i].tail;
        if(c.calibration_changed[i]||c.cvn_changed[i]||c.tail_changed[i])c.identical_raw_layout=false;
    }
    std::array<std::string,10> rowsA{}, rowsB{};
    for(std::size_t i=0;i<10;++i){
        rowsA[i]=a.slots[i].raw;
        rowsB[i]=b.slots[i].raw;
    }
    std::sort(rowsA.begin(), rowsA.end());
    std::sort(rowsB.begin(), rowsB.end());
    c.same_slot_records_regardless_of_order=rowsA==rowsB;
    c.reordered_records_only=!c.header_changed&&c.same_slot_records_regardless_of_order&&
        !c.identical_raw_layout;
    // Exact 32-bit raw CAL equality across slots, preserving CVN duplicates.
    // These are candidate histories, not proof of installed ECU software.
    for(std::size_t i=0;i<a.slots.size();++i) {
        const auto cal=a.slots[i].calibration;
        if(cal==0u || cal==0xffffffffu) continue;
        bool visited=false;
        for(std::size_t j=0;j<i;++j) if(a.slots[j].calibration==cal) visited=true;
        if(visited)continue;
        std::array<std::uint32_t,10> cvnA{},cvnB{};
        std::size_t countA=0,countB=0;
        for(const auto& slot:a.slots) if(slot.calibration==cal) cvnA[countA++]=slot.cvn;
        for(const auto& slot:b.slots) if(slot.calibration==cal) cvnB[countB++]=slot.cvn;
        if(countB==0)continue;
        ++c.shared_cal_reference_count;
        std::sort(cvnA.begin(),cvnA.begin()+countA);
        std::sort(cvnB.begin(),cvnB.begin()+countB);
        if(countA!=countB || !std::equal(cvnA.begin(),cvnA.begin()+countA,cvnB.begin()))
            ++c.shared_cal_raw_cvn_mismatch_count;
    }
    return c;
}
inline std::string comparison_json(const Comparison&c){
    const auto list=[](const std::array<bool,10>&flags){
        std::string value="[";
        bool first=true;
        for(std::size_t i=0;i<flags.size();++i) if(flags[i]){
            if(!first)value+=',';
            first=false;
            value+=std::to_string(i+1);
        }
        return value+"]";
    };
    return "{\"schema\":\"camarodiag-gds-calibration-history-comparison-v1\",\"header_changed\":"+
        std::string(c.header_changed?"true":"false")+
        ",\"changed_calibration_slots\":"+list(c.calibration_changed)+
        ",\"changed_cvn_slots\":"+list(c.cvn_changed)+
        ",\"changed_trailing_slots\":"+list(c.tail_changed)+
        ",\"identical_raw_layout\":"+(c.identical_raw_layout?"true":"false")+
        ",\"same_slot_records_regardless_of_order\":"+(c.same_slot_records_regardless_of_order?"true":"false")+
        ",\"reordered_records_only\":"+(c.reordered_records_only?"true":"false")+
        ",\"shared_cal_reference_count\":"+std::to_string(c.shared_cal_reference_count)+
        ",\"shared_cal_raw_cvn_mismatch_count\":"+std::to_string(c.shared_cal_raw_cvn_mismatch_count)+
        ",\"first_payload_sha256\":\""+c.first_payload_sha256+"\""+
        ",\"second_payload_sha256\":\""+c.second_payload_sha256+"\""+
        ",\"layout_verified\":false,\"vehicle_verified\":false,\"permits_programming\":false}";
}
inline std::string hex32(std::uint32_t value) {
    constexpr char alphabet[] = "0123456789ABCDEF";
    std::string result(8,'0');
    for (int i=7;i>=0;--i) { result[static_cast<std::size_t>(i)]=alphabet[value&15u]; value>>=4; }
    return result;
}
inline std::optional<Preview> decode(std::string_view input, std::string_view layout,
                                    std::string_view order) {
    if(input.size()>1024 || (layout!="per-slot" && layout!="global") ||
        (order!="be" && order!="le")) return std::nullopt;
    std::array<std::uint8_t,92> bytes{};
    std::string compact;
    compact.reserve(184);
    for(char c:input) {
        if(c==' '||c=='\t'||c=='\r'||c=='\n') continue;
        unsigned nibble;
        if(c>='0'&&c<='9') nibble=static_cast<unsigned>(c-'0');
        else if(c>='a'&&c<='f') nibble=static_cast<unsigned>(c-'a'+10);
        else if(c>='A'&&c<='F') nibble=static_cast<unsigned>(c-'A'+10);
        else return std::nullopt;
        const auto i=compact.size();
        if(i>=184) return std::nullopt;
        bytes[i/2]=static_cast<std::uint8_t>(bytes[i/2] | (nibble << (i%2==0?4:0)));
        compact+="0123456789ABCDEF"[nibble];
    }
    if(compact.size()!=184) return std::nullopt;
    auto u32=[&](std::size_t offset){
        std::uint32_t value=0;
        for(std::size_t i=0;i<4;++i)
            value=(value<<8)|bytes[offset+(order=="be"?i:3-i)];
        return value;
    };
    Preview p;
    p.layout=layout;p.order=order;p.header=compact.substr(0,4);
    char digest[65]{};
    if(!cd::evidenceio::sha256(std::span<const unsigned char>(bytes.data(),bytes.size()),digest))
        return std::nullopt;
    p.payload_sha256=digest;
    if(layout=="global") p.events=bytes[0];
    for(std::size_t i=0;i<p.slots.size();++i) {
        const auto offset=2+9*i;
        auto& s=p.slots[i];
        s.calibration=u32(offset);s.cvn=u32(offset+4);
        s.raw=compact.substr(2*offset,18);s.tail=bytes[offset+8];
        if(layout=="per-slot") s.counter=s.tail;
    }
    return p;
}
inline std::string json(const Preview& p) {
    if(!is_canonical(p))return "{}";
    // All strings are fixed tokens or normalized hexadecimal from decode().
    auto nullable=[](std::optional<unsigned> value){return value?std::to_string(*value):std::string("null");};
    std::string out="{\"schema\":\"camarodiag-gds-calibration-history-preview-v1\",\"layout\":\""+
        p.layout+"\",\"byte_order\":\""+p.order+"\",\"header_hex\":\""+p.header+
        "\",\"payload_sha256\":\""+p.payload_sha256+"\""+
        ",\"event_count\":"+nullable(p.events)+",\"slots\":[";
    for(std::size_t i=0;i<p.slots.size();++i) {
        const auto& s=p.slots[i];
        if(i) out+=',';
        out+="{\"index\":"+std::to_string(i+1)+",\"calibration_number\":"+std::to_string(s.calibration)+
            ",\"cvn\":"+std::to_string(s.cvn)+",\"cvn_hex\":\""+hex32(s.cvn)+
            "\",\"raw_bytes_hex\":\""+s.raw+"\",\"trailing_byte\":"+std::to_string(s.tail)+
            ",\"counter\":"+nullable(s.counter)+"}";
    }
    // Group repeated non-placeholder CAL values; preserve all raw CVN bits.
    out+="],\"repeated_references\":[";
    bool first_group=true;
    for(std::size_t i=0;i<p.slots.size();++i) {
        const auto cal=p.slots[i].calibration;
        if(cal==0u || cal==0xffffffffu) continue;
        bool seen=false;
        for(std::size_t j=0;j<i;++j) if(p.slots[j].calibration==cal) seen=true;
        if(seen) continue;
        std::array<std::size_t,10> indices{};
        std::array<std::uint32_t,10> cvns{};
        std::size_t count=0,distinct=0;
        for(std::size_t j=i;j<p.slots.size();++j) {
            if(p.slots[j].calibration!=cal) continue;
            indices[count++]=j+1;
            const auto cvn=p.slots[j].cvn;
            bool exists=false;
            for(std::size_t k=0;k<distinct;++k) if(cvns[k]==cvn) exists=true;
            if(!exists) cvns[distinct++]=cvn;
        }
        if(count<2) continue;
        if(!first_group) out+=',';
        first_group=false;
        out+="{\"calibration_number\":"+std::to_string(cal)+",\"slot_indices\":[";
        for(std::size_t j=0;j<count;++j) {
            if(j) out+=',';
            out+=std::to_string(indices[j]);
        }
        out+="],\"distinct_cvns\":[";
        for(std::size_t j=0;j<distinct;++j) {
            if(j) out+=',';
            out+=std::to_string(cvns[j]);
        }
        out+="],\"cvns_hex\":[";
        for(std::size_t j=0;j<distinct;++j) {
            if(j) out+=',';
            out+="\""+hex32(cvns[j])+"\"";
        }
        out+="],\"has_different_raw_cvns\":";
        out+=(distinct>1?"true}":"false}");
    }
    return out+"],\"layout_verified\":false,\"vehicle_verified\":false,\"permits_programming\":false}";
}
inline int cli(int argc,char** argv) {
    const auto p=((argc==5||argc==6) && std::string_view(argv[1])==command)
        ?decode(argv[4],argv[2],argv[3]):std::nullopt;
    if(!p) {
        std::fputs("Usage: --inspect-gds-calibration-history per-slot|global be|le DATA_HEX [SECOND_DATA_HEX] (92 data bytes per buffer)\n",stderr);
        return 2;
    }
    if(argc==6){
        const auto second=decode(argv[5],argv[2],argv[3]);
        const auto comparison=second?compare(*p,*second):std::nullopt;
        if(!comparison){std::fputs("Invalid second calibration-history buffer.\n",stderr);return 2;}
        std::puts(comparison_json(*comparison).c_str());
    }else std::puts(json(*p).c_str());
    return 0;
}
} // namespace cd::gds_history
