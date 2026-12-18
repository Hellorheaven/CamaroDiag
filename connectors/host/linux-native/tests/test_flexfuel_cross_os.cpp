#include "flexfuel_cross_os.hpp"
#include "e39_diagnostic_dispatch.hpp"
#include <cassert>
#include <vector>

static void diagnosticAddressPairsRemainUnmapped() {
    using namespace cd::e39_diagnostic_dispatch;
    std::vector<unsigned char> data(image_size);
    const auto put=[&](std::size_t p,std::uint32_t w){
        for(unsigned i=0;i<4;++i)data[p+i]=static_cast<unsigned char>(w>>(24-8*i));
    };
    constexpr std::uint32_t p=0x80000;
    put(p,0x3c600005u); // lis r3,5
    put(p+4,0x88638328u); // lbz r3,-31960(r3) -> numeric 0x48328
    auto r=address_ref(data,p);
    assert(r&&r->address==0x48328u&&r->kind==RefKind::load);
    assert(r->region==RefRegion::calibration_offset_candidate);
    put(p,0x3c604000u); // lis r3,0x4000
    put(p+4,0x986310c4u); // stb r3,0x10c4(r3)
    r=address_ref(data,p);
    assert(r&&r->address==0x400010c4u&&r->kind==RefKind::store);
    assert(r->region==RefRegion::known_runtime_record&&!candidate_ref(data,p));
    put(p,0x3c600004u);
    put(p+4,0x60648328u); // ori r4,r3,0x8328
    r=address_ref(data,p);
    assert(r&&r->address==0x48328u&&r->kind==RefKind::address);
    put(p+4,0x60a38328u); // ori r3,r5,0x8328: source differs
    assert(!address_ref(data,p));
    assert(!address_ref(Image(data).first(16),p));

    std::vector<Access> hits;
    const auto scan=[&]{
        hits.clear();
        trace_calibration(data,p,[&](Access x){hits.push_back(x);});
    };
    put(p,0x3c600005u);
    put(p+4,0x38838328u); // addi r4,r3,... constructs the address
    put(p+8,0x38a00010u); // independent li r5,16
    put(p+12,0x84e40004u); // lwzu r7,4(r4) starts after the flags
    put(p+16,0x88e40000u); // updated base
    scan();
    assert(hits.size()==1&&hits[0].kind==RefKind::address&&hits[0].width==0);
    put(p+12,0x88e40001u);
    put(p+16,0x98e40000u);
    put(p+20,0x4e800020u);
    scan();
    assert(hits.size()==3&&hits[1].address==0x48329&&hits[1].width==1);
    assert(hits[2].instruction==p+16&&hits[2].kind==RefKind::store);
    const auto graph=walk(data,p);
    assert(graph.candidate_refs==1&&graph.traced_addresses==1);
    assert(graph.traced_loads==1&&graph.traced_stores==1);
    for(auto barrier:{0x48000004u,0x38800000u,0x80840000u,0xffffffffu}){
        put(p+8,barrier);
        scan();
        // lwz r4,0(r4) overlaps both flags once, then kills the base.
        assert(hits.size()==(barrier==0x80840000u?2u:1u));
    }
    put(p+4,0x60000000u);
    put(p+8,0x8083831au); // word starting before the 2-byte field
    put(p+12,0x4e800020u);
    scan();
    assert(hits.size()==1&&hits[0].width==4&&touches(hits[0],Field{0x4831c,2}));
    put(p+8,0xa083831au); // halfword ends just before it
    scan();
    assert(hits.empty());
}

static void diagnosticStoreWitnessesAreStaticAndBounded() {
    using namespace cd::e39_diagnostic_dispatch;
    std::vector<unsigned char> data(image_size);
    const auto put=[&](std::uint32_t p,std::uint32_t w){
        for(unsigned i=0;i<4;++i)data[p+i]=static_cast<unsigned char>(w>>(24-8*i));
    };
    constexpr std::uint32_t root=0x80000, site=record_store_sites[0];
    // bl site; a conditional bclr has an unresolved target plus fallthrough.
    put(root,0x48000001u|((site-root)&0x03fffffcu));
    put(root+4,0x4c820020u);
    put(root+8,0x4e800020u);
    put(site,0x4e800020u);
    const auto r=walk(data,root);
    assert(!r.truncated&&r.visited==4&&r.indirect==1);
    assert(r.unresolved_sites.size()==1&&r.unresolved_sites[0]==root+4);
    const auto& w=r.store_witnesses[0];
    assert(w.reachable&&!w.prefix_omitted&&w.edges.size()==1);
    assert(w.edges[0].from==root&&w.edges[0].to==site&&w.edges[0].kind==EdgeKind::call);
    assert(!r.store_witnesses[1].reachable&&!r.store_witnesses[2].reachable);
    assert(walk(Image(data).first(16),root).visited==0);
    std::vector<Entry> entries;
    assert(!parse(data,0,1,0,entries));
    // A long linear path keeps only the suffix of its witness.
    for(std::uint32_t p=site-4*300;p<site;p+=4)put(p,0x60000000u);
    const auto longer=walk(data,site-4*300);
    assert(longer.store_witnesses[0].reachable);
    assert(longer.store_witnesses[0].prefix_omitted);
    assert(longer.store_witnesses[0].edges.size()==witness_limit);
}

static void staticReadRowsAndSharedBranches() {
    using namespace cd::e39_diagnostic_dispatch;
    std::vector<unsigned char> data(image_size);
    const auto put=[&](std::size_t p,std::uint32_t w){
        for(unsigned j=0;j<4;++j)data[p+j]=static_cast<unsigned char>(w>>(24-8*j));
    };
    constexpr std::uint32_t root=0x80000;
    for(std::size_t i=0;i<read_count;++i){
        data[read_ids+2*i]=static_cast<unsigned char>(i>>8);
        data[read_ids+2*i+1]=static_cast<unsigned char>(i);
        put(read_functions+4*i,root);
        data[read_widths+i]=1;
    }
    std::vector<Entry> rows;
    assert(parse_static_reads(data,rows)&&rows.size()==964);
    assert(rows.front().id==0&&rows.back().id==963&&rows.back().width==1);
    data[read_widths+1]=0;
    assert(!parse_static_reads(data,rows)&&rows.empty());
    data[read_widths+1]=1;
    data[read_ids+3]=0;
    assert(!parse_static_reads(data,rows));
    data[read_ids+3]=1;
    put(read_functions,root+1);
    assert(!parse_static_reads(data,rows));
    assert(!parse_static_reads(Image(data).first(16),rows));
    put(root,0x4e800421u);   // bctrl
    put(root+4,0x4c820020u); // conditional bclr
    put(root+8,0x4e800020u);
    Coverage c;
    walk(data,root,&c);
    walk(data,root+4,&c);
    assert(c.instructions==3&&c.roots_with_indirect==2);
    assert(c.ctr_calls==1&&c.conditional_lr==1&&c.other_indirect==0);
    assert(c.visited(root+8)&&!c.visited(root+12)&&!c.visited(0));
}

static void localReadHistoryAndAlias() {
    using namespace cd::e39_diagnostic_dispatch;
    std::vector<unsigned char> data(image_size);
    const auto put=[&](std::size_t p,std::uint32_t w){
        for(unsigned j=0;j<4;++j)data[p+j]=static_cast<unsigned char>(w>>(24-8*j));
    };
    constexpr std::uint32_t a=0x80000,b=0x81000;
    put(local_reads,0x29000000u);put(local_reads+4,a);put(local_reads+8,92u<<16);
    std::vector<Entry> rows;
    assert(parse(data,local_reads,1,12,rows)&&rows.front().width==92);
    put(writes,0x29000000u);put(writes+4,a);put(writes+8,92u<<16);
    assert(!parse(data,writes,1,12,rows));
    put(local_reads,0x28000000u);
    assert(!parse(data,local_reads,1,12,rows));
    for(auto p:{a,b}){
        for(unsigned n=0;n<60;n+=4)put(p+n,0x60000000u);
        put(p+20,0x3c800000u);
        put(p+24,0xa06fc34eu);
        put(p+28,0x6084ffffu);
        put(p+32,0x48000001u|((0x25280cu-(p+32))&0x03fffffcu));
        put(p+36,0x987f0000u);
        put(p+56,0x4e800020u);
    }
    assert(same_runtime_read(data,Entry{0x3b,a,1},Entry{0x52,b,1}));
    assert(!same_runtime_read(data,Entry{0x3b,a,2},Entry{0x52,b,1}));
    put(b+32,0x48000001u);
    assert(!same_runtime_read(data,Entry{0x3b,a,1},Entry{0x52,b,1}));
    assert(!pid52_advertised(data));
    data[0x3116a]=0x20;
    assert(!pid52_advertised(data));
    data[0x3116a]=0x40;
    assert(pid52_advertised(data));
    assert(!pid52_advertised(Image(data).first(16)));
}

static void ramChecksumGroupsDoNotAuthorizeWrites() {
    using namespace cd::e39_diagnostic_dispatch;
    std::vector<unsigned char> data(image_size);
    const auto put=[&](std::size_t p,std::uint32_t w){
        for(unsigned j=0;j<4;++j)data[p+j]=static_cast<unsigned char>(w>>(24-8*j));
    };
    put(ram_group_table,0x00050000u);
    constexpr std::array<std::uint32_t,10> addresses{
        0x40000000u,0x400005feu,0x40000600u,0x40000b7eu,0x40000b80u,
        0x4000147eu,0x40002000u,0x400021feu,0x40002200u,0x40006ffeu};
    for(std::size_t i=0;i<addresses.size();++i)put(ram_group_table+4+4*i,addresses[i]);
    const auto groups=parse_ram_groups(data);
    assert(groups&&(*groups)[1].stored_bytes()+(*groups)[2].stored_bytes()==3712);
    assert(ram_group_for(*groups,0x400009d0u,4)==1);
    assert(ram_group_for(*groups,0x40000638u,16)==1);
    assert(ram_group_for(*groups,0x40000b7du,1)==1);
    assert(!ram_group_for(*groups,0x40000b7du,2));
    assert(!ram_group_for(*groups,0x40000b7eu,2));
    assert(!ram_group_for(*groups,0x400009d0u,0));
    assert(!ram_group_for(*groups,0x4000d34eu,2));
    const auto absent=local_persistence(data,Entry{0x3b,0x12b68c,1});
    assert(absent&&!absent->writer_in_group&&!absent->group_restore&&!absent->group_save);
    assert(!local_persistence(data,Entry{0x3b,0x12b68c,2}));
    put(0x80000,0x48000005u);
    assert(direct_transfer(data,0x80000,0x80004,true));
    assert(!direct_transfer(data,0x80000,0x80004,false));
    put(0x80004,0x4bfffffdu);
    assert(direct_transfer(data,0x80004,0x80000,true));
    put(ram_group_table+12,0x400005fcu);
    assert(!parse_ram_groups(data)); // overlapping checksum/payload
    assert(!parse_ram_groups(Image(data).first(16)));
}

static void memory23FiltersAreNotEcuPermission() {
    using namespace cd::e39_diagnostic_dispatch;
    MemoryReadEvidence e{{AddressRange{0x40000308u,0x40000388u},
        AddressRange{0x400009a8u,0x400009c0u},AddressRange{0,0x3fffu},
        AddressRange{0x1c000u,0x1ffffu}},AddressRange{0x40000000u,0x4001ffffu},true};
    for(const auto f:calibration_fields)assert(e.passes_static_filters(f.start,f.size));
    assert(!e.passes_static_filters(0x48328u,0));
    assert(!e.passes_static_filters(0x48328u,17));
    assert(!e.passes_static_filters(0x3fffu,2));
    assert(!e.passes_static_filters(0x1bfffu,2));
    assert(!e.passes_static_filters(0xffffffffu,2));
    assert(!e.passes_static_filters(0x40000000u,1));
    e.envelope=false;
    assert(!e.passes_static_filters(0x48328u,1));
    std::vector<unsigned char> data(image_size);
    assert(!memory_read_evidence(data,Entry{0x23,0x2411d8,0}));
}

static void bootProgrammingWitnessesRemainStaticAndExact() {
    using namespace cd::e39_diagnostic_dispatch;
    std::vector<unsigned char> data(image_size);
    assert(!boot_witnesses_match(data));
    for(auto w:boot_witnesses)
        for(unsigned i=0;i<4;++i)data[w.offset+i]=
            static_cast<unsigned char>(w.instruction>>(24-8*i));
    assert(boot_witnesses_match(data)); // structural witness only, no fingerprint
    assert(!boot_witnesses_match(Image(data).first(boot_region_end)));
    for(auto w:boot_witnesses) {
        data[w.offset+3]^=1;
        assert(!boot_witnesses_match(data));
        data[w.offset+3]^=1;
    }
    const BootProgrammingEvidence evidence;
    assert(evidence.runtime_callback_dependency&&evidence.separate_forwarding_path);
    assert(!evidence.exact_capture_verified&&!evidence.targeted_calibration_write_verified&&
        !evidence.permits_programming);
}

int main() {
    bootProgrammingWitnessesRemainStaticAndExact();
    memory23FiltersAreNotEcuPermission();
    ramChecksumGroupsDoNotAuthorizeWrites();
    localReadHistoryAndAlias();
    staticReadRowsAndSharedBranches();
    diagnosticAddressPairsRemainUnmapped();
    diagnosticStoreWitnessesAreStaticAndBounded();
    using namespace cd::flexfuel_cross_os;
    std::vector<unsigned char> a(size), b(size);
    const auto put=[](auto& data,int offset,std::string_view text){
        std::copy(text.begin(),text.end(),data.begin()+offset);
    };
    put(a,0x20010,"12639121");put(a,0x24010,"12649183");put(a,0x27810,"12645286");
    put(a,0x28010,"12655337");put(a,0x38010,"12650588");put(a,0xCB010,"12648907");
    put(b,0x28010,"12655334");put(b,0x38010,"12656648");put(b,0xCB010,"12655008");
    for(int i=1;i<=64;++i){
        a[0x48310-i]=static_cast<unsigned char>(i+1);
        a[0x48310+26+i-1]=static_cast<unsigned char>(i+101);
    }
    std::copy_n(a.begin()+0x48310-64,154,b.begin()+0x49000-64);
    const auto r=compare(Bytes(b).subspan(missing_prefix),a);
    assert(r&&!r->reference_first&&r->os==12655008);
    const auto& engine=r->windows[0];
    assert(engine.fields.size()==6&&engine.offset==0x49000-missing_prefix&&engine.equal==26);
    assert((engine.counts==std::array<int,3>{1,1,1}));
    int total=0;for(const auto& f:engine.fields)total+=f.equal_bytes;
    assert(total==14&&!r->windows[1].offset);
    assert(json(*r).find("\"matchedFieldCount\":6")!=std::string::npos);
    assert(json(*r).find("\"executionAuthorized\":false")!=std::string::npos);
    b[0x49000]=1;
    const auto changed=compare(a,b);
    assert(changed&&changed->windows[0].equal==25);
    std::copy_n(a.begin()+0x48310-64,154,b.begin()+0x4A000-64);
    const auto ambiguous=compare(a,b);
    assert((ambiguous&&ambiguous->windows[0].counts==std::array<int,3>{2,2,2}));
    assert(ambiguous->windows[0].fields.empty());
    put(b,0x28010,"12655333");
    assert(!compare(a,b));
    assert(!compare(a,a));
    assert(!compare(Bytes(a).first(100),b));
    return 0;
}
