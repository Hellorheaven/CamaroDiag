#pragma once
#include "native_evidence_io.hpp"
#include <algorithm>
#include <array>
#include <cstdint>
#include <iostream>
#include <optional>
#include <span>
#include <string_view>
#include <vector>

namespace cd::e39_diagnostic_dispatch {
inline constexpr std::string_view command="--inspect-e39-diagnostic-dispatch";
inline constexpr std::size_t image_size=0x300000, os_start=0x80000;
inline constexpr std::string_view os_sha="95922425e2ccea5f4ea5e0fc5abb6950d661952fc4564df60a12d4bcbbc4e543";
inline constexpr std::uint32_t services=0x246f0c, writes=0x242c7c;
inline constexpr std::size_t service_count=27, write_count=28, budget=100000;
using Image=std::span<const unsigned char>;
struct Entry { unsigned id; std::uint32_t handler; unsigned width; };
enum class RefKind { address, load, store };
enum class RefRegion { calibration_offset_candidate, known_runtime_record };
struct Ref { std::uint32_t instruction, address; RefKind kind; RefRegion region; };
inline constexpr std::size_t reference_detail_limit=128;
struct Walk {
    std::size_t visited{}, indirect{}, resolved_indirect{}, outside{}, candidate_refs{},
                runtime_record_refs{}, detail_omitted{};
    bool truncated{};
    std::vector<Ref> references;
};
inline std::uint32_t be32(Image b,std::size_t p) {
    return (std::uint32_t(b[p])<<24)|(std::uint32_t(b[p+1])<<16)|
           (std::uint32_t(b[p+2])<<8)|b[p+3];
}
inline bool code(std::uint32_t p) { return p>=os_start&&p<=image_size-4&&p%4==0; }
inline std::int32_t signed_bits(std::uint32_t n,unsigned bits) {
    const auto mask=(std::uint32_t{1}<<bits)-1;
    n&=mask;
    return (n&(std::uint32_t{1}<<(bits-1)))?
        static_cast<std::int32_t>(n)-static_cast<std::int32_t>(mask+1):
        static_cast<std::int32_t>(n);
}
inline bool parse(Image b,std::size_t base,std::size_t count,std::size_t stride,
                  std::vector<Entry>& out) {
    if(b.size()!=image_size||base>b.size()||count>(b.size()-base)/stride) return false;
    out.clear();
    for(std::size_t n=0;n<count;++n){
        const auto p=base+n*stride;
        const unsigned id=b[p];
        const auto handler=be32(b,p+4);
        const unsigned width=stride==12?(unsigned(b[p+8])<<8)|b[p+9]:0;
        if(!code(handler)||(!out.empty()&&id<=out.back().id)||
           b[p+1]||b[p+2]||b[p+3]||
           (stride==12&&(width==0||width>64||b[p+10]||b[p+11]))) return false;
        out.push_back({id,handler,width});
    }
    return true;
}
// A numerical match does not establish a file-to-memory mapping. Recognize
// adjacent immediate-address pairs only; this is not data-flow emulation.
inline std::optional<Ref> address_ref(Image b,std::uint32_t p) {
    if(b.size()!=image_size||!code(p)||!code(p+4)) return std::nullopt;
    const auto w=be32(b,p),v=be32(b,p+4);
    const auto reg=(w>>21)&31,op=v>>26;
    if((w>>26)!=15||((w>>16)&31)!=0||reg==0) return std::nullopt;
    const std::uint32_t high=(w&0xffffu)<<16;
    std::uint32_t address{};
    RefKind kind=RefKind::address;
    if(op==24) { // ori rA,rS,UIMM: unlike D-form, rS is the source.
        if(((v>>21)&31)!=reg) return std::nullopt;
        address=high|(v&0xffffu);
    } else {
        if(((v>>16)&31)!=reg||!(op==14||(op>=32&&op<=47))) return std::nullopt;
        address=high+static_cast<std::uint32_t>(signed_bits(v,16));
        if(op>=32) kind=((op>=36&&op<=39)||(op>=44&&op<=45)||op==47)
            ?RefKind::store:RefKind::load;
    }
    constexpr std::array<std::pair<std::uint32_t,unsigned>,7> fields{{
        {0x48328,1},{0x48329,1},{0x29b3e,1},{0x4831e,2},{0x4831c,2},{0x48310,4},{0x48314,4}
    }};
    if(std::any_of(fields.begin(),fields.end(),[address](auto f){
        return address>=f.first&&address<f.first+f.second;
    })) return Ref{p,address,kind,RefRegion::calibration_offset_candidate};
    // Independently documented 0x7C runtime records and additive checksum.
    // These addresses are not calibration-file offsets or evidence of persistence.
    if((address>=0x400010c4u&&address<=0x4000116bu)||
       (address>=0x4000147eu&&address<=0x4000147fu))
        return Ref{p,address,kind,RefRegion::known_runtime_record};
    return std::nullopt;
}
inline bool candidate_ref(Image b,std::uint32_t p) {
    const auto ref=address_ref(b,p);
    return ref&&ref->region==RefRegion::calibration_offset_candidate;
}
inline constexpr std::string_view ref_kind(RefKind kind) {
    switch(kind){
        case RefKind::load: return "load";
        case RefKind::store: return "store";
        default: return "address-construction";
    }
}
// OS 12648907: bounded switch in 3B DID 0x7C. Independently
// disassembled from the original 3 MiB image. The unsigned index is
// checked against 6 before the table is loaded. Match the complete
// dispatch sequence and every target; never guess a computed branch.
// These cases select a field encoding, not seven FlexFuel parameters.
inline bool resolve_7c_switch(Image b,std::uint32_t p,std::vector<std::uint32_t>& todo){
    if(p!=0x1f0ff0||b.size()!=image_size) return false;
    constexpr std::array<std::uint32_t,7> insns{{
        0x280b0006,0x556b103a,0x3d8b001f,0x418100a0,
        0x816c0ff4,0x7d6903a6,0x4e800420
    }};
    constexpr std::array<std::uint32_t,7> targets{{
        0x1f1010,0x1f1014,0x1f101c,0x1f1044,0x1f106c,0x1f1074,0x1f107c
    }};
    if(be32(b,0x1f0fd0)!=0x897d0003) return false;
    for(std::size_t i=0;i<insns.size();++i)
        if(be32(b,0x1f0fd8+i*4)!=insns[i]) return false;
    for(std::size_t i=0;i<targets.size();++i)
        if(be32(b,0x1f0ff4+i*4)!=targets[i]||!code(targets[i])) return false;
    todo.insert(todo.end(),targets.begin(),targets.end());
    return true;
}
// Bounded control-flow approximation, not an instruction emulator.
// Indirect CTR/LR branches, computed addresses, aliases and stores through
// pointers require separate proof. No instruction or ECU operation is executed.
inline Walk walk(Image b,std::uint32_t root) {
    Walk out;
    std::vector<unsigned char> seen((image_size-os_start)/4);
    std::vector<std::uint32_t> todo{root};
    while(!todo.empty()&&out.visited<budget){
        const auto p=todo.back();todo.pop_back();
        if(!code(p)){++out.outside;continue;}
        auto& mark=seen[(p-os_start)/4];
        if(mark)continue;
        mark=1;++out.visited;
        if(const auto ref=address_ref(b,p)){
            if(ref->region==RefRegion::calibration_offset_candidate)++out.candidate_refs;
            else ++out.runtime_record_refs;
            if(out.references.size()<reference_detail_limit)out.references.push_back(*ref);
            else ++out.detail_omitted;
        }
        const auto w=be32(b,p),op=w>>26;
        if(op==18){
            const auto displacement=static_cast<std::uint32_t>(signed_bits(w&0x03fffffcu,26));
            todo.push_back((w&2u)?displacement:p+displacement);
            if(w&1u)todo.push_back(p+4);
        }else if(op==16){
            const auto displacement=static_cast<std::uint32_t>(signed_bits(w&0xfffcu,16));
            todo.push_back((w&2u)?displacement:p+displacement);
            if(((w>>21)&20u)!=20u||(w&1u))todo.push_back(p+4);
        }else if(op==19&&(((w>>1)&1023u)==16u||((w>>1)&1023u)==528u)){
            const auto xo=(w>>1)&1023u;
            // bclr without link is ordinarily a return; do not treat it as
            // resolved if conditional or linked. CTR targets are unresolved.
            if(xo==528u&&resolve_7c_switch(b,p,todo))++out.resolved_indirect;
            else if(xo==528u||(w&1u))++out.indirect;
            if(((w>>21)&20u)!=20u||(w&1u))todo.push_back(p+4);
        }else if(op==19&&(((w>>1)&1023u)==50u||((w>>1)&1023u)==18u||
                          ((w>>1)&1023u)==51u)){
            // Exception returns have no ordinary fallthrough.
        }else todo.push_back(p+4);
    }
    out.truncated=!todo.empty();
    return out;
}
inline int cli(int argc,char** argv){
    if(argc!=3||std::string_view(argv[1])!=command){
        std::cerr<<"Usage: camarodiag-native "<<command<<" ORIGINAL_BIN\n";return 10;
    }
    evidenceio::Snapshot source;
    if(!evidenceio::read_snapshot(argv[2],image_size,source)||source.length!=image_size){
        std::cerr<<"Expected an exact full 3 MiB BIN.\n";return 10;
    }
    const Image b(source.bytes.get(),source.length);
    char digest[65]{};
    if(!evidenceio::sha256(b.subspan(os_start),digest)||std::string_view(digest)!=os_sha){
        std::cerr<<"No verified dispatch layout for this OS image.\n";return 10;
    }
    std::vector<Entry> sid,did;
    if(!parse(b,services,service_count,8,sid)||!parse(b,writes,write_count,12,did)){
        std::cerr<<"Dispatch layout mismatch.\n";return 10;
    }
    const auto s3b=std::find_if(sid.begin(),sid.end(),[](auto e){return e.id==0x3b;});
    if(s3b==sid.end()||s3b->handler!=0x241814){
        std::cerr<<"Expected GMLAN handler not found.\n";return 10;
    }
    std::cout<<"OFFLINE E39 OS 12648907; SID entries="<<sid.size()
             <<"; 3B DID entries="<<did.size()<<"\n";
    for(auto e:sid)std::cout<<"SID 0x"<<std::hex<<e.id<<" handler file offset 0x"<<e.handler<<std::dec<<"\n";
    for(auto e:did){
        const auto r=walk(b,e.handler);
        std::cout<<"3B DID 0x"<<std::hex<<e.id<<" handler file offset 0x"<<e.handler<<std::dec
                 <<" width="<<e.width<<" direct instructions="<<r.visited
                 <<" candidate references="<<r.candidate_refs<<" indirect="<<r.indirect
                 <<" resolved indirect="<<r.resolved_indirect
                 <<" outside="<<r.outside<<" truncated="<<r.truncated
                 <<" runtime record references="<<r.runtime_record_refs
                 <<" reference details omitted="<<r.detail_omitted<<"\n";
        for(const auto& ref:r.references)
            std::cout<<"  reference instruction file offset 0x"<<std::hex<<ref.instruction
                     <<" numeric address 0x"<<ref.address<<std::dec
                     <<" kind="<<ref_kind(ref.kind)
                     <<" region="<<(ref.region==RefRegion::calibration_offset_candidate
                         ?"unmapped-calibration-offset-candidate":"known-runtime-record")
                     <<"\n";
    }
    std::cout<<"No live ECU access or programming permission; direct-flow absence is not proof of no indirect path.\n";
    return 0;
}
} // namespace cd::e39_diagnostic_dispatch
