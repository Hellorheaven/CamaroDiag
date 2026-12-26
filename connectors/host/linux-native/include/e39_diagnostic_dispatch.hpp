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
inline constexpr std::uint32_t services=0x246f0c, local_reads=0x242928, writes=0x242c7c;
inline constexpr std::size_t service_count=27, local_count=71, write_count=28, budget=100000;
static_assert(local_reads+local_count*12==writes);
using Image=std::span<const unsigned char>;
struct Entry { unsigned id; std::uint32_t handler; unsigned width; };
enum class RefKind { address, load, store };
enum class RefRegion { calibration_offset_candidate, known_runtime_record };
struct Ref { std::uint32_t instruction, address; RefKind kind; RefRegion region; };
inline constexpr std::size_t reference_detail_limit=128, witness_limit=256;
// Data stores only. The routine prologues at C6458/C64DC/C657C store
// the stack pointer. The halfword store immediately before each of
// these three sites updates the checksum rather than the payload.
inline constexpr std::array<std::uint32_t,3> record_store_sites{{
    0xc64b8u,0xc6558u,0xc6618u
}};
enum class EdgeKind { root, fallthrough, branch, call, possible_return, verified_switch };
struct Edge { std::uint32_t from, to; EdgeKind kind; };
struct Witness {
    std::uint32_t site{};
    bool reachable{}, prefix_omitted{};
    std::vector<Edge> edges;
};
inline constexpr std::string_view edge_kind(EdgeKind kind) {
    switch(kind) {
        case EdgeKind::fallthrough: return "fallthrough";
        case EdgeKind::branch: return "branch";
        case EdgeKind::call: return "direct-call";
        case EdgeKind::possible_return: return "possible-return";
        case EdgeKind::verified_switch: return "verified-switch";
        default: return "root";
    }
}
struct Walk {
    std::size_t visited{}, indirect{}, resolved_indirect{}, outside{}, candidate_refs{},
                runtime_record_refs{}, detail_omitted{};
    std::size_t traced_loads{}, traced_stores{}, traced_addresses{};
    bool truncated{};
    std::vector<Ref> references;
    std::array<Witness,record_store_sites.size()> store_witnesses;
    std::vector<std::uint32_t> unresolved_sites;
    std::size_t unresolved_details_omitted{};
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
    if(b.size()!=image_size||(stride!=8&&stride!=12)||base>b.size()||count>(b.size()-base)/stride) return false;
    out.clear();
    for(std::size_t n=0;n<count;++n){
        const auto p=base+n*stride;
        const unsigned id=b[p];
        const auto handler=be32(b,p+4);
        const unsigned width=stride==12?(unsigned(b[p+8])<<8)|b[p+9]:0;
        // The 1A history buffer is a 92-byte exception, not a larger
        // generic allowance for 3B payloads.
        const bool history=base==local_reads&&id==0x29&&width==92;
        if(!code(handler)||(!out.empty()&&id<=out.back().id)||
           b[p+1]||b[p+2]||b[p+3]||
           (stride==12&&(width==0||(width>64&&!history)||b[p+10]||b[p+11]))) return false;
        out.push_back({id,handler,width});
    }
    return true;
}
// OS 12648907 service 22 static lookup only. Dynamic FE00..FE3F and
// FF00..FF3F take separate paths before the binary search. Its inclusive
// final index 0x3c3 gives 964 rows in three parallel arrays.
inline constexpr std::size_t read_ids=0x242e38, read_functions=0x2435c0,
                             read_widths=0x2444d0, read_count=0x3c4;
static_assert(read_ids+2*read_count==read_functions);
static_assert(read_functions+4*read_count==read_widths);
inline bool parse_static_reads(Image b,std::vector<Entry>& out) {
    out.clear();
    if(b.size()!=image_size)return false;
    std::vector<Entry> rows;
    rows.reserve(read_count);
    for(std::size_t i=0;i<read_count;++i){
        const unsigned id=(unsigned(b[read_ids+2*i])<<8)|b[read_ids+2*i+1];
        const auto handler=be32(b,read_functions+4*i);
        const unsigned width=b[read_widths+i];
        if(!code(handler)||(!rows.empty()&&id<=rows.back().id)||width==0||width>64||
           (id>=0xfe00&&id<=0xfe3f)||(id>=0xff00&&id<=0xff3f))return false;
        rows.push_back({id,handler,width});
    }
    out.swap(rows);
    return true;
}
// Follow only values derived from one lis. Later lis instructions are
// independent origins. Stop at unknown instructions and all control flow.
struct Field { std::uint32_t start, size; };
inline constexpr std::array<Field,7> calibration_fields{{
    {0x48328,1},{0x48329,1},{0x29b3e,1},{0x4831e,2},{0x4831c,2},{0x48310,4},{0x48314,4}
}};
struct Access {
    std::uint32_t origin, instruction, address, width;
    RefKind kind;
};
inline bool touches(const Access& x,Field f) {
    // An address construction is a point, never a transfer.
    return x.address<f.start+f.size &&
           std::uint64_t(x.address)+std::max(1u,x.width)>f.start;
}
template<class Emit>
inline void trace_calibration(Image b,std::uint32_t p,Emit emit) {
    if(b.size()!=image_size||!code(p))return;
    const auto w=be32(b,p);
    if((w>>26)!=15||((w>>16)&31)!=0||((w>>21)&31)==0)return;
    std::array<std::optional<std::uint32_t>,32> reg{};
    reg[(w>>21)&31]=(w&0xffffu)<<16;
    for(auto q=p+4;q<=p+48&&code(q);q+=4){
        const auto v=be32(b,q),op=v>>26,t=(v>>21)&31,a=(v>>16)&31;
        std::optional<std::uint32_t> value;
        std::uint32_t width=0;
        auto kind=RefKind::address;
        if(op==24){
            if(reg[t])value=*reg[t]|(v&0xffffu);
            reg[a]=value;
        }else if(op==14||(op>=32&&op<=45)){
            if(a&&reg[a])value=*reg[a]+static_cast<std::uint32_t>(signed_bits(v,16));
            if(op==14)reg[t]=value;
            else{
                const bool store=(op>=36&&op<=39)||op>=44;
                const bool update=(op&1u)!=0;
                if(update&&(!a||(!store&&a==t)))break;
                width=op>=40?2u:((op&2u)?1u:4u);
                kind=store?RefKind::store:RefKind::load;
                if(!store)reg[t].reset();
                if(update)reg[a]=value;
            }
        }else if(op==7||op==8||op==12||op==13||op==15)reg[t].reset();
        else if(op==20||op==21||op==23||(op>=25&&op<=29))reg[a].reset();
        else if(op!=10&&op!=11)break;
        if(!value)continue;
        const Access x{p,q,*value,width,kind};
        if(std::any_of(calibration_fields.begin(),calibration_fields.end(),
                       [&](Field f){return touches(x,f);}))emit(x);
    }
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
    if(std::any_of(calibration_fields.begin(),calibration_fields.end(),[address](Field f){
        return address>=f.start&&address<f.start+f.size;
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
struct Coverage {
    // One bit per kind per instruction, regardless of shared subroutines.
    std::vector<unsigned char> flags=std::vector<unsigned char>((image_size-os_start)/4);
    std::size_t instructions{}, ctr_calls{}, conditional_lr{}, other_indirect{},
                roots_with_indirect{}, truncated_roots{}, outside_roots{};
    void visit(std::uint32_t p) {
        auto& f=flags[(p-os_start)/4];
        if(!(f&1u))++instructions;
        f|=1u;
    }
    void unresolved(std::uint32_t p,std::uint32_t word) {
        auto& f=flags[(p-os_start)/4];
        if(f&2u)return;
        f|=2u;
        const auto xo=(word>>1)&1023u;
        if(xo==528&&(word&1u))++ctr_calls;
        else if(xo==16&&!(word&1u))++conditional_lr;
        else ++other_indirect;
    }
    bool visited(std::uint32_t p)const {
        return code(p)&&(flags[(p-os_start)/4]&1u);
    }
};
inline Walk walk(Image b,std::uint32_t root,Coverage* coverage=nullptr) {
    Walk out;
    for(std::size_t i=0;i<record_store_sites.size();++i)
        out.store_witnesses[i].site=record_store_sites[i];
    if(b.size()!=image_size||!code(root)) {++out.outside;return out;}
    // Store one predecessor per discovered instruction, not all paths.
    // A witness is a static path in this over-approximated graph, never
    // a claim that input/session predicates permit execution or persistence.
    const auto index=[](std::uint32_t p){return (p-os_start)/4;};
    std::vector<std::int32_t> predecessor((image_size-os_start)/4,-1);
    std::vector<EdgeKind> incoming(predecessor.size(),EdgeKind::root);
    std::vector<std::uint32_t> todo{root};
    predecessor[index(root)]=static_cast<std::int32_t>(root);
    std::size_t next=0;
    const auto enqueue=[&](std::uint32_t from,std::uint32_t to,EdgeKind kind){
        if(!code(to)){++out.outside;return;}
        auto& parent=predecessor[index(to)];
        if(parent!=-1)return;
        parent=static_cast<std::int32_t>(from);
        incoming[index(to)]=kind;
        todo.push_back(to);
    };
    const auto unresolved=[&](std::uint32_t p){
        ++out.indirect;
        if(coverage)coverage->unresolved(p,be32(b,p));
        if(out.unresolved_sites.size()<reference_detail_limit)out.unresolved_sites.push_back(p);
        else ++out.unresolved_details_omitted;
    };
    while(next<todo.size()&&out.visited<budget){
        const auto p=todo[next++];++out.visited;
        if(coverage)coverage->visit(p);
        for(auto& witness:out.store_witnesses)if(p==witness.site){
            witness.reachable=true;
            auto cursor=p;
            while(cursor!=root&&witness.edges.size()<witness_limit){
                const auto parent=static_cast<std::uint32_t>(predecessor[index(cursor)]);
                witness.edges.push_back({parent,cursor,incoming[index(cursor)]});
                cursor=parent;
            }
            witness.prefix_omitted=cursor!=root;
            std::reverse(witness.edges.begin(),witness.edges.end());
        }
        // Separate census including adjacent pairs. Do not add these to
        // candidate_refs. Only the lis origin must be in the visited set.
        trace_calibration(b,p,[&](const Access& x){
            if(x.kind==RefKind::load)++out.traced_loads;
            else if(x.kind==RefKind::store)++out.traced_stores;
            else ++out.traced_addresses;
        });
        if(const auto ref=address_ref(b,p)){
            if(ref->region==RefRegion::calibration_offset_candidate)++out.candidate_refs;
            else ++out.runtime_record_refs;
            if(out.references.size()<reference_detail_limit)out.references.push_back(*ref);
            else ++out.detail_omitted;
        }
        const auto w=be32(b,p),op=w>>26;
        const bool linked=(w&1u)!=0;
        const bool conditional=((w>>21)&20u)!=20u;
        if(op==18){
            const auto d=static_cast<std::uint32_t>(signed_bits(w&0x03fffffcu,26));
            enqueue(p,(w&2u)?d:p+d,linked?EdgeKind::call:EdgeKind::branch);
            if(linked)enqueue(p,p+4,EdgeKind::possible_return);
        }else if(op==16){
            const auto d=static_cast<std::uint32_t>(signed_bits(w&0xfffcu,16));
            enqueue(p,(w&2u)?d:p+d,linked?EdgeKind::call:EdgeKind::branch);
            if(conditional||linked)enqueue(p,p+4,linked?EdgeKind::possible_return:EdgeKind::fallthrough);
        }else if(op==19&&(((w>>1)&1023u)==16u||((w>>1)&1023u)==528u)){
            const auto xo=(w>>1)&1023u;
            std::vector<std::uint32_t> targets;
            if(xo==528u&&resolve_7c_switch(b,p,targets)){
                ++out.resolved_indirect;
                for(auto target:targets)enqueue(p,target,EdgeKind::verified_switch);
            }else if(xo==528u||linked||conditional)unresolved(p);
            // Unconditional, unlinked bclr is the conventional return.
            if(conditional||linked)enqueue(p,p+4,linked?EdgeKind::possible_return:EdgeKind::fallthrough);
        }else if(op==19&&(((w>>1)&1023u)==50u||((w>>1)&1023u)==18u||
                          ((w>>1)&1023u)==51u)){
            // Exception returns have no ordinary fallthrough.
        }else enqueue(p,p+4,EdgeKind::fallthrough);
    }
    out.truncated=next<todo.size();
    if(coverage){
        if(out.indirect)++coverage->roots_with_indirect;
        if(out.truncated)++coverage->truncated_roots;
        if(out.outside)++coverage->outside_roots;
    }
    return out;
}
// Aligned literal words in the OS region, independent of graph reachability.
// A numerical hit may be data or an instruction; never infer a pointer.
inline void report_literal_candidates(Image b) {
    constexpr std::array<std::uint32_t,8> targets{{
        0x48310,0x48314,0x4831c,0x4831e,0x48328,0x48329,0x29b3e,0x400010c4
    }};
    std::array<std::size_t,targets.size()> counts{};
    for(std::size_t p=os_start;p+4<=b.size();p+=4){
        const auto v=be32(b,p);
        for(std::size_t i=0;i<targets.size();++i)if(v==targets[i]){
            if(counts[i]<reference_detail_limit)
                std::cout<<"  literal candidate 0x"<<std::hex<<v
                         <<" at file offset 0x"<<p<<std::dec<<"\n";
            ++counts[i];
        }
    }
    for(std::size_t i=0;i<targets.size();++i)
        std::cout<<"Aligned OS literal 0x"<<std::hex<<targets[i]<<std::dec
                 <<" count="<<counts[i]<<"\n";
}
inline void report_calibration_accesses(Image b) {
    struct Counts { std::size_t exact{}, partial{}, stores{}, constructions{}; };
    std::array<Counts,calibration_fields.size()> counts{};
    std::size_t sites=0;
    for(std::uint32_t p=os_start;p<image_size;p+=4){
        trace_calibration(b,p,[&](const Access& x){
            if(++sites<=reference_detail_limit)
                std::cout<<"  OS candidate lis=0x"<<std::hex<<p<<" use=0x"<<x.instruction
                         <<" numeric=0x"<<x.address<<std::dec<<" bytes="<<x.width
                         <<" kind="<<ref_kind(x.kind)<<"\n";
            for(std::size_t i=0;i<counts.size();++i){
                const auto f=calibration_fields[i];
                if(!touches(x,f))continue;
                auto& c=counts[i];
                if(x.kind==RefKind::address)++c.constructions;
                else if(x.kind==RefKind::store)++c.stores;
                else if(x.address==f.start&&x.width==f.size)++c.exact;
                else ++c.partial;
            }
        });
    }
    std::cout<<"OS numeric candidates (12 instructions after lis, independent of DID paths)="<<sites<<"\n";
    for(std::size_t i=0;i<counts.size();++i){
        const auto& c=counts[i];
        std::cout<<"  field offset 0x"<<std::hex<<calibration_fields[i].start<<std::dec
                 <<" exact-width loads="<<c.exact<<" other overlapping loads="<<c.partial
                 <<" overlapping stores="<<c.stores<<" constructions="<<c.constructions<<"\n";
    }
}
inline void report_coverage(Image b,std::string_view label,const Coverage& coverage) {
    // Join on the actual load site, not a nearby address construction.
    // Membership in the union does not prove execution with that register value.
    std::size_t all=0,visited=0;
    for(std::uint32_t p=os_start;p<image_size;p+=4){
        trace_calibration(b,p,[&](const Access& x){
            if(x.kind!=RefKind::load)return;
            ++all;
            if(coverage.visited(x.instruction))++visited;
        });
    }
    std::cout<<label<<" distinct instructions="<<coverage.instructions
             <<" numeric load sites visited="<<visited<<"/"<<all
             <<" roots with unresolved branches="<<coverage.roots_with_indirect
             <<" distinct unresolved CTR calls="<<coverage.ctr_calls
             <<" conditional LR branches="<<coverage.conditional_lr
             <<" other unresolved="<<coverage.other_indirect
             <<" truncated roots="<<coverage.truncated_roots
             <<" roots leaving OS="<<coverage.outside_roots<<"\n";
}
// Distinct services can share the same source. Compare the entire two
// reader bodies through blr, allowing only relocation of their direct call.
inline bool same_runtime_read(Image b,const Entry& a,const Entry& other) {
    if(b.size()!=image_size||a.id!=0x3b||other.id!=0x52||
       a.width!=1||other.width!=1||a.handler==other.handler||
       !code(a.handler)||!code(other.handler)||a.handler>image_size-60||
       other.handler>image_size-60)return false;
    for(unsigned offset=0;offset<60;offset+=4){
        const auto x=be32(b,a.handler+offset),y=be32(b,other.handler+offset);
        if(offset==32){
            const auto target=[offset](std::uint32_t word,std::uint32_t start){
                return (word&0xfc000003u)==0x48000001u &&
                    start+offset+static_cast<std::uint32_t>(signed_bits(word&0x03fffffcu,26))==0x25280cu;
            };
            if(!target(x,a.handler)||!target(y,other.handler))return false;
        }else if(x!=y)return false;
    }
    return be32(b,a.handler+20)==0x3c800000u &&
           be32(b,a.handler+24)==0xa06fc34eu &&
           be32(b,a.handler+28)==0x6084ffffu &&
           be32(b,a.handler+36)==0x987f0000u &&
           be32(b,a.handler+56)==0x4e800020u;
}
// Fixed OS 12648907 RAM checksum groups, not flash calibration locations.
// The 16-bit checksum is excluded from the payload range.
struct RamChecksumGroup {
    std::uint32_t start{}, checksum{};
    bool contains(std::uint32_t address,std::uint32_t width) const {
        return width!=0&&start<=address&&address<checksum&&width<=checksum-address;
    }
    std::uint32_t stored_bytes() const { return checksum-start+2; }
};
inline constexpr std::uint32_t ram_group_table=0x225af4;
using RamGroups=std::array<RamChecksumGroup,5>;
inline std::optional<RamGroups> parse_ram_groups(Image b) {
    if(b.size()!=image_size||be32(b,ram_group_table)!=0x00050000u)return std::nullopt;
    RamGroups groups{};
    for(std::size_t i=0;i<groups.size();++i){
        auto& g=groups[i];
        g={be32(b,ram_group_table+4+8*i),be32(b,ram_group_table+8+8*i)};
        if(g.start<0x40000000u||g.checksum>=0x40040000u||
           g.start>=g.checksum||g.checksum-g.start>65535||
           (g.start&1u)||(g.checksum&1u)||
           (i!=0&&g.start<groups[i-1].checksum+2))return std::nullopt;
    }
    return groups;
}
inline std::optional<std::size_t> ram_group_for(const RamGroups& groups,
                                              std::uint32_t address,std::uint32_t width) {
    for(std::size_t i=0;i<groups.size();++i)
        if(groups[i].contains(address,width))return i;
    return std::nullopt;
}
inline bool direct_transfer(Image b,std::uint32_t from,std::uint32_t to,bool link) {
    if(b.size()!=image_size||!code(from)||!code(to))return false;
    const auto w=be32(b,from);
    return (w&0xfc000003u)==(link?0x48000001u:0x48000000u)&&
        from+static_cast<std::uint32_t>(signed_bits(w&0x03fffffcu,26))==to;
}
// Service 23 in this GM OS uses a four-byte address and two-byte
// length, NOT an ISO 14229 ALFI. Numeric program references can be
// tested against its exclusion logic without assuming physical mapping.
struct AddressRange {
    std::uint32_t first,last; // inclusive
    bool intersects(std::uint32_t address,unsigned length) const {
        return length!=0&&std::uint64_t(address)+length-1>=first&&address<=last;
    }
};
struct MemoryReadEvidence {
    std::array<AddressRange,4> excluded;
    AddressRange ram;
    bool envelope{};
    bool passes_static_filters(std::uint32_t address,unsigned length) const {
        return envelope&&length>=1&&length<=16&&
            std::uint64_t(address)+length-1<=0xffffffffu&&
            !ram.intersects(address,length)&&
            std::none_of(excluded.begin(),excluded.end(),
                [=](AddressRange r){return r.intersects(address,length);});
    }
};
inline std::optional<MemoryReadEvidence> memory_read_evidence(Image b,const Entry& entry) {
    if(b.size()!=image_size||entry.id!=0x23||entry.handler!=0x2411d8||
       be32(b,0x22b858)!=0x00020000u||be32(b,0x22b830)!=0x00010000u)return std::nullopt;
    MemoryReadEvidence e{{AddressRange{0x40000308u,0x40000388u},
        AddressRange{0x400009a8u,0x400009c0u},
        AddressRange{be32(b,0x22b85c),be32(b,0x22b860)},
        AddressRange{be32(b,0x22b864),be32(b,0x22b868)}},
        AddressRange{be32(b,0x22b834),be32(b,0x22b838)}};
    if(e.ram.first>e.ram.last||std::any_of(e.excluded.begin(),e.excluded.end(),
        [](AddressRange r){return r.first>r.last;}))return std::nullopt;
    e.envelope=be32(b,0x241224)==0x2c0a0007u&&be32(b,0x24123c)==0x280c000fu&&
        direct_transfer(b,0x241208,0x25279c,true)&&
        direct_transfer(b,0x241250,0x226d04,true)&&direct_transfer(b,0x2412a0,0x226c74,true)&&
        be32(b,0x241258)==0x40820030u&&be32(b,0x2412c4)==0x41820010u&&
        be32(b,0x2412e4)==0x7d7df8aeu&&be32(b,0x241310)==0x995c0002u&&
        be32(b,0x241314)==0x893b0003u&&be32(b,0x241330)==0x995c0006u&&
        be32(b,0x226d24)==0x39290388u&&be32(b,0x226d28)==0x398c0308u&&
        be32(b,0x226d68)==0x390809c0u&&be32(b,0x226d6c)==0x392909a8u&&
        be32(b,0x226da4)==0x38c6b858u&&be32(b,0x226e20)==0x38600000u&&
        be32(b,0x226e28)==0x38600001u&&be32(b,0x226c78)==0x38a5b830u;
    return e;
}
inline void report_memory_read(Image b,const Entry& service) {
    const auto e=memory_read_evidence(b,service);
    std::cout<<"GM 23/63 static envelope verified="<<(e&&e->envelope)<<"\n";
    if(!e)return;
    for(const auto f:calibration_fields)
        std::cout<<"  reference numeric location 0x"<<std::hex<<f.start<<std::dec
                 <<" width="<<f.size<<" outside RAM and address exclusions="
                 <<e->passes_static_filters(f.start,f.size)<<"\n";
    std::cout<<"No physical memory map, actual service response, or write established.\n";
}
// Static witness only: the group has a restore/save path. This does not
// prove that a given diagnostic command triggers that path, or that RAM
// is a calibration parameter. The CLI has already authenticated the OS.
struct LocalPersistence {
    RamGroups groups;
    bool writer_in_group{}, reader_outside_groups{}, group_restore{}, group_save{},
         save_task{}, service34_transition{};
};
inline std::optional<LocalPersistence> local_persistence(Image b,const Entry& writer) {
    const auto groups=parse_ram_groups(b);
    if(!groups||writer.id!=0x3b||writer.width!=1||writer.handler!=0x12b68c)return std::nullopt;
    LocalPersistence p{*groups};
    const auto& g=p.groups[1];
    const auto& next=p.groups[2];
    const bool layout=g.start==0x40000600u&&g.checksum==0x40000b7eu&&
        next.start==g.checksum+2&&next.checksum==0x4000147eu&&
        g.stored_bytes()+next.stored_bytes()==3712;
    const bool bases=be32(b,0xc5784)==0x3dc04000u&&be32(b,0xc5788)==0x61ce1000u&&
        be32(b,0xc578c)==0x3de04001u&&be32(b,0xc5790)==0x61ef1000u;
    p.writer_in_group=layout&&bases&&g.contains(0x400009d0u,4)&&
        g.contains(0x40000638u,16)&&be32(b,0x12b6e4)==0x80aa5b04u&&
        be32(b,0x12b6e8)==0x386ef9d0u&&direct_transfer(b,0x12b6ec,0x1d47f8,true)&&
        direct_transfer(b,0x1d4804,0xc657c,false)&&
        direct_transfer(b,0x12b6f8,0x126bcc,true)&&
        be32(b,0x126c50)==0x386ef63cu&&be32(b,0x126c60)==0x386ef638u&&
        be32(b,0x126c70)==0x386ef640u&&be32(b,0x126c80)==0x386ef644u&&
        direct_transfer(b,0x126c58,0x1d47f8,true)&&direct_transfer(b,0x126c68,0x1d47f8,true)&&
        direct_transfer(b,0x126c78,0x1d47f8,true)&&direct_transfer(b,0x126c88,0x1d47f8,true)&&
        be32(b,0xc6614)==0xb19c0000u&&be32(b,0xc6618)==0x93fd0000u;
    p.reader_outside_groups=bases&&!ram_group_for(p.groups,0x4000d34eu,2);
    p.group_restore=layout&&be32(b,0x226134)==0x807e000cu&&
        direct_transfer(b,0x226138,0xba3d4,true)&&
        be32(b,0xba464)==0x39600e80u&&
        be32(b,0xba470)==0x38bf0000u&&be32(b,0xba474)==0x38680000u&&
        be32(b,0xba478)==0x38870000u&&direct_transfer(b,0xba47c,0xb8114,true)&&
        direct_transfer(b,0xba48c,0xb8160,true)&&
        direct_transfer(b,0x226158,0x225e0c,true)&&direct_transfer(b,0x225e3c,0xc6418,true);
    p.group_save=layout&&direct_transfer(b,0x2271c4,0xc6418,true)&&
        direct_transfer(b,0x2271fc,0xc6418,true)&&direct_transfer(b,0x227224,0x226f88,true)&&
        be32(b,0x226fc0)==0x807e000cu&&direct_transfer(b,0x226fc8,0xbb754,true)&&
        be32(b,0xbb764)==0x3b030000u&&be32(b,0xbb8ec)==0x38b80000u&&
        be32(b,0xbb8f4)==0x38800e80u&&direct_transfer(b,0xbb8fc,0xb9e2c,true)&&
        direct_transfer(b,0xb9f38,0xb8c9c,true)&&
        be32(b,0xb908c)==0x813f0000u&&be32(b,0xb9094)==0x815f0004u&&
        be32(b,0xb90a4)==0x913e0000u&&be32(b,0xb90a8)==0x915e0004u;
    // The scheduler's index-zero descriptor has a one-hot mask and
    // calls the task body through its wrapper. This does not resolve
    // every dynamically selected task or the time at which it executes.
    p.save_task=p.group_save&&be32(b,0xc73d8)==0xc74a8u&&
        be32(b,0xc74a8)==0xc77c4u&&be32(b,0xc74ac)==0xc6be4u&&
        be32(b,0xc74b0)==0xc4fd8u&&be32(b,0xc77c8)==1u&&be32(b,0xc77d4)==0xc4fd8u&&
        be32(b,0xc6b48)==0x7cfc602eu&&be32(b,0xc6b70)==0x81080004u&&
        be32(b,0xc6b78)==0x4e800421u&&be32(b,0xc6c24)==0x818c0008u&&
        be32(b,0xc6c2c)==0x4e800421u&&direct_transfer(b,0xc4fe4,0x271458,true)&&
        be32(b,0x271464)==0x898f4421u&&be32(b,0x271470)==0x898e5d10u&&
        be32(b,0x27147c)==0x898f445au&&direct_transfer(b,0x2714c8,0x22bedc,true)&&
        direct_transfer(b,0x22bedc,0x2270c4,false);
    p.service34_transition=p.save_task&&be32(b,0x246fa0)==0x245460u&&
        be32(b,0x2454c4)==0x996f445au&&be32(b,0x2714a8)==0x896f445au&&
        direct_transfer(b,0x2714b4,0x22bee0,true)&&
        direct_transfer(b,0x2714e0,0xc5a3c,true)&&be32(b,0x2714e4)==0x48000000u;
    return p;
}
inline void report_local_persistence(Image b,const Entry& writer,bool alias_matches) {
    const auto p=local_persistence(b,writer);
    if(!p){std::cout<<"3B 3B persistence layout not established\n";return;}
    for(std::size_t i=0;i<p->groups.size();++i){
        const auto& g=p->groups[i];
        std::cout<<"RAM checksum group "<<i+1<<" start=0x"<<std::hex<<g.start
                 <<" checksum=0x"<<g.checksum<<std::dec<<" bytes="<<g.stored_bytes()<<"\n";
    }
    std::cout<<"3B 3B RAM group 2 witness="<<p->writer_in_group
             <<" alias read outside checksum groups="<<(alias_matches&&p->reader_outside_groups)
             <<" group 2+3 restore path="<<p->group_restore
             <<" group 2+3 nonvolatile save path="<<p->group_save
             <<" save task path="<<p->save_task
             <<" service34 transition flag path="<<p->service34_transition
             <<" 3B3B-triggered save=unproven; calibration write=unproven\n";
}
// The boot program is outside the OS digest. Match the independent lower
// program region as well as the application OS, then check control-flow
// witnesses. No imported binary data, utility payload or execution route.
inline constexpr std::size_t boot_region_end=0x1c000;
inline constexpr std::string_view boot_region_sha=
    "3d4e85145a4eb8c90c47c92fa9bb6894127233fabae0350987e0aebe7b9a50c6";
struct BootWitness { std::size_t offset; std::uint32_t instruction; };
inline constexpr std::array<BootWitness,66> boot_witnesses{{
    // Separate dispatcher, download and transfer handlers, single-byte ACK.
    {0x11b74,0x89630002},{0x11b78,0x2c0b0034},{0x11b80,0x418200a0},
    {0x11ba8,0x2c0b0036},{0x11bac,0x41820094},{0x11c38,0x4bfff841},
    {0x11490,0x38600034},{0x11494,0x4bfff7b5},{0x114b8,0x39200074},
    {0x11c6c,0x480004c1},{0x11c78,0x48001041},{0x11c7c,0x7c03f840},
    {0x11c80,0x41820014},{0x11cc8,0x4bfff845},{0x11ce8,0x39200076},
    {0x11528,0x38600036},{0x1152c,0x4bfff71d},{0x11580,0x39200076},
    // Transfer reception and computed branches; callbacks are not resolved.
    {0x10570,0x7d64f0ae},{0x10578,0x7d6cf9ae},{0x105d0,0x7c6903a6},
    {0x105d4,0x4e800421},{0x113c4,0x48001981},{0x12d24,0x818c8000},
    {0x12d28,0x7d8903a6},{0x12d2c,0x4e800421},{0x12d54,0x818c8004},
    {0x12d58,0x7d8903a6},{0x12d5c,0x4e800421},
    // Separate forwarding path; do not identify destination as main flash.
    {0x111f4,0x480011ed},{0x11224,0x480011bd},{0x124b4,0x996c0002},
    // Application OS is distinct: 34 schedules state transition, 36 rejects.
    {0x2454c4,0x996f445a},{0x2454d8,0x38800022},
    {0x2454dc,0x480017fc},{0x2714e0,0x4be5455d},
    // Local DID C0: boot header, boot reply, application callback table.
    {0x10005,0x00c0c0de},{0x11718,0x2c0300c0},{0x1171c,0x41820124},
    {0x11840,0x48000999},{0x11864,0x398000c0},{0x1186c,0x88830000},
    {0x11870,0x98850004},{0x11874,0x88830001},{0x11878,0x98850005},
    {0x1187c,0x88830002},{0x11880,0x98850006},{0x11884,0x88830003},
    {0x11888,0x98850007},{0x121d8,0x3c600001},{0x121dc,0x38630005},
    {0x121e0,0x4e800020},{0x22b1b4,0x4bebce61},{0x22b1bc,0x8d430001},
    {0x22b1c4,0x9d5f0001},{0x22b1cc,0x9d3f0001},{0x22b1d4,0x9d9f0001},
    {0x22b1dc,0x997f0001},{0xe8020,0x3d800002},{0xe8024,0x818cafa8},
    {0xe8028,0x7d8903a6},{0xe802c,0x4e800421},{0x1afa8,0x000121d8},
    {0x242b2c,0xc0000000},{0x242b30,0x0022b1a0},{0x242b34,0x00040000}
}};
inline bool boot_witnesses_match(Image b) {
    return b.size()==image_size&&std::all_of(boot_witnesses.begin(),boot_witnesses.end(),
        [b](BootWitness w){return be32(b,w.offset)==w.instruction;});
}
struct BootProgrammingEvidence {
    bool distinct_boot_dispatcher=true;
    std::uint32_t reference_boot_part=12632286;
    bool local_c0_boot_part_verified=true;
    bool download_and_transfer_handlers=true;
    bool runtime_callback_dependency=true;
    bool separate_forwarding_path=true;
    bool application_transfer_rejects=true;
    bool exact_capture_verified=false;
    bool targeted_calibration_write_verified=false;
    bool permits_programming=false;
};
inline std::optional<BootProgrammingEvidence> boot_programming_evidence(Image b) {
    if(!boot_witnesses_match(b))return std::nullopt;
    char boot[65]{},os[65]{};
    if(!evidenceio::sha256(b.first(boot_region_end),boot)||
       !evidenceio::sha256(b.subspan(os_start),os)||
       std::string_view(boot)!=boot_region_sha||std::string_view(os)!=os_sha)
        return std::nullopt;
    return BootProgrammingEvidence{};
}
inline void report_boot_programming(Image b) {
    const auto evidence=boot_programming_evidence(b);
    if(!evidence){
        std::cout<<"Separate boot programming profile not verified on this image.\n";return;
    }
    std::cout<<"Independent boot program fingerprint matched; part 12632286.\n"
             <<"Local DID 1A C0: four-byte big-endian boot part in both application and boot; not a boot-state indicator.\n"
             <<"Boot 34/36 handlers and one-byte 74/76 reply shapes present; runtime OS 36 rejects.\n"
             <<"Computed transfer callbacks and separate forwarding path present; target utility not resolved.\n"
             <<"No OEM programming capture, calibration destination or targeted write verified.\n";
}
inline bool pid52_advertised(Image b) {
    // Mode 01 support test for 0x41..0x60. Calibration can differ even
    // when the OS SHA matches. Read the bitmap from the supplied image.
    return b.size()==image_size&&(b[0x31168+2]&0x40u)!=0;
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
    std::vector<Entry> sid,did,reads,local;
    if(!parse(b,services,service_count,8,sid)||!parse(b,writes,write_count,12,did)||
       !parse(b,local_reads,local_count,12,local)){
        std::cerr<<"Dispatch layout mismatch.\n";return 10;
    }
    const auto s3b=std::find_if(sid.begin(),sid.end(),[](auto e){return e.id==0x3b;});
    if(s3b==sid.end()||s3b->handler!=0x241814){
        std::cerr<<"Expected GMLAN handler not found.\n";return 10;
    }
    const auto s22=std::find_if(sid.begin(),sid.end(),[](auto e){return e.id==0x22;});
    const auto s1a=std::find_if(sid.begin(),sid.end(),[](auto e){return e.id==0x1a;});
    if(s22==sid.end()||s22->handler!=0x240f24||
       s1a==sid.end()||s1a->handler!=0x240e2c||!parse_static_reads(b,reads)){
        std::cerr<<"Static 22 lookup layout mismatch.\n";return 10;
    }
    std::cout<<"OFFLINE E39 OS 12648907; SID entries="<<sid.size()
             <<"; 3B DID entries="<<did.size()<<"\n";
    report_literal_candidates(b);
    report_calibration_accesses(b);
    report_boot_programming(b);
    for(auto e:sid)std::cout<<"SID 0x"<<std::hex<<e.id<<" handler file offset 0x"<<e.handler<<std::dec<<"\n";
    Coverage read_coverage,write_coverage,local_coverage;
    std::size_t paired=0;
    for(const auto& entry:local){
        const auto peer=std::find_if(did.begin(),did.end(),[&](auto w){
            return entry.id==w.id&&entry.width==w.width;
        });
        if(peer!=did.end())++paired;
        const auto r=walk(b,entry.handler,&local_coverage);
        std::cout<<"1A local ID 0x"<<std::hex<<entry.id<<" handler file offset 0x"<<entry.handler
                 <<std::dec<<" bytes="<<entry.width<<" same ID and width in 3B="<<(peer!=did.end())
                 <<" numeric loads/stores="<<r.traced_loads<<"/"<<r.traced_stores<<"\n";
    }
    std::cout<<"1A/3B matching IDs and widths="<<paired<<"/"<<did.size()
             <<" (structural matches only, no verified write semantics)\n";
    report_coverage(b,"1A static",local_coverage);
    const auto alias=std::find_if(local.begin(),local.end(),[](auto e){return e.id==0x3b;});
    const auto pid=std::find_if(reads.begin(),reads.end(),[](auto e){return e.id==0x52;});
    if(alias!=local.end()&&pid!=reads.end())
        std::cout<<"1A 3B / 22 0052 equivalent runtime readers="<<same_runtime_read(b,*alias,*pid)
                 <<" mode 01 PID 52 advertised by file bitmap="<<pid52_advertised(b)<<"\n";
    const auto mem=std::find_if(sid.begin(),sid.end(),[](auto e){return e.id==0x23;});
    if(mem!=sid.end())report_memory_read(b,*mem);
    const auto local_writer=std::find_if(did.begin(),did.end(),[](auto e){return e.id==0x3b;});
    if(local_writer!=did.end())report_local_persistence(b,*local_writer,
        alias!=local.end()&&pid!=reads.end()&&same_runtime_read(b,*alias,*pid));
    std::cout<<"Static service 22 rows="<<reads.size()<<" (dynamic paths excluded)\n";
    for(unsigned id:{0x0052u,0x2025u,0x209bu,0x209cu,0x209du,0x209eu,0x209fu,
                     0x20a0u,0x20a1u,0x20a2u,0x20a3u,0x4d04u}){
        const auto row=std::find_if(reads.begin(),reads.end(),[id](auto e){return e.id==id;});
        std::cout<<"22 DID 0x"<<std::hex<<id<<std::dec;
        if(row==reads.end())std::cout<<" absent from static table\n";
        else std::cout<<" handler file offset 0x"<<std::hex<<row->handler<<std::dec
                      <<" response data bytes="<<row->width<<"\n";
    }
    for(const auto& entry:reads){
        const auto r=walk(b,entry.handler,&read_coverage);
        if(r.traced_loads||r.traced_stores)
            std::cout<<"  22 DID 0x"<<std::hex<<entry.id<<std::dec
                     <<" candidate load/store traces="<<r.traced_loads<<"/"<<r.traced_stores<<"\n";
    }
    report_coverage(b,"22 static",read_coverage);
    for(auto e:did){
        const auto r=walk(b,e.handler,&write_coverage);
        std::cout<<"3B DID 0x"<<std::hex<<e.id<<" handler file offset 0x"<<e.handler<<std::dec
                 <<" width="<<e.width<<" direct instructions="<<r.visited
                 <<" candidate references="<<r.candidate_refs<<" indirect="<<r.indirect
                 <<" resolved indirect="<<r.resolved_indirect
                 <<" outside="<<r.outside<<" truncated="<<r.truncated
                 <<" visited lis traces (loads/stores/addresses)="<<r.traced_loads
                 <<"/"<<r.traced_stores<<"/"<<r.traced_addresses
                 <<" runtime record references="<<r.runtime_record_refs
                 <<" reference details omitted="<<r.detail_omitted<<"\n";
        for(const auto& ref:r.references)
            std::cout<<"  reference instruction file offset 0x"<<std::hex<<ref.instruction
                     <<" numeric address 0x"<<ref.address<<std::dec
                     <<" kind="<<ref_kind(ref.kind)
                     <<" region="<<(ref.region==RefRegion::calibration_offset_candidate
                         ?"unmapped-calibration-offset-candidate":"known-runtime-record")
                     <<"\n";
        for(const auto& witness:r.store_witnesses){
            std::cout<<"  documented record store 0x"<<std::hex<<witness.site<<std::dec
                     <<" graph-reachable="<<witness.reachable
                     <<" witness-prefix-omitted="<<witness.prefix_omitted<<"\n";
            for(const auto& edge:witness.edges)
                std::cout<<"    0x"<<std::hex<<edge.from<<" -> 0x"<<edge.to<<std::dec
                         <<" "<<edge_kind(edge.kind)<<"\n";
        }
        for(auto p:r.unresolved_sites)
            std::cout<<"  unresolved computed branch file offset 0x"<<std::hex<<p<<std::dec<<"\n";
        if(r.unresolved_details_omitted)
            std::cout<<"  omitted computed-branch details="<<r.unresolved_details_omitted<<"\n";
    }
    report_coverage(b,"3B",write_coverage);
    std::cout<<"Graph witnesses are static candidates; no persistence or execution established.\n";
    std::cout<<"No live ECU access or programming permission; direct-flow absence is not proof of no indirect path.\n";
    return 0;
}
} // namespace cd::e39_diagnostic_dispatch
