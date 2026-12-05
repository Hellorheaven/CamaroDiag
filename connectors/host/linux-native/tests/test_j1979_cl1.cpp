#include "cl1.h"
#include "j1979_native_live_inspection.hpp"
#include <stdexcept>
#include <array>
#include <vector>
#include "cf1.h"
#include <assert.h>
#include <stdint.h>
#include <stdio.h>
#include <string.h>

/* Synthetic CL/1 recorder. No live port or physical vehicle is accessed. */
static const char *vin="1G1FA1RXXR0123456";
typedef struct {uint8_t bytes[4096];size_t used;} fixture;
static void le16(uint8_t *p,unsigned n) {
    p[0]=(uint8_t)n;p[1]=(uint8_t)(n>>8);
}
static void le32(uint8_t *p,uint32_t n) {
    for (unsigned i=0;i<4;++i) p[i]=(uint8_t)(n>>(i*8));
}
static void record(fixture *f,unsigned kind,unsigned sequence,
                   const uint8_t *body,size_t size) {
    assert(f->used+size+12<=sizeof(f->bytes) && size<=65535);
    uint8_t *h=f->bytes+f->used;
    h[0]='C';h[1]='L';h[2]=1;h[3]=(uint8_t)kind;
    le16(h+4,sequence);le16(h+6,(unsigned)size);
    memcpy(h+8,body,size);
    le32(h+8+size,cf1_crc32(h,8+size));
    f->used+=12+size;
}
static void observation(fixture *f,unsigned *sequence,unsigned phase,
                        unsigned state,unsigned cycle,unsigned pid,
                        uint32_t start,uint32_t end,
                        const uint8_t request[2],
                        const uint8_t *response,size_t size) {
    uint8_t data[CL1_EVENT_SIZE+20]={0};
    assert(size<=20);
    data[0]=(uint8_t)phase;data[1]=(uint8_t)state;data[2]=1;
    le16(data+4,cycle);data[6]=(uint8_t)pid;
    le32(data+8,start);le32(data+12,end);
    le16(data+16,1000);le16(data+18,(unsigned)size);
    le32(data+20,end-start);
    memcpy(data+24,request,2);
    memcpy(data+CL1_EVENT_SIZE,response,size);
    record(f,2,(*sequence)++,data,CL1_EVENT_SIZE+size);
}
enum class Case { success, timeout, wrong_final, early_inventory, unknown_width };
static fixture complete(Case variant=Case::success) {
    fixture f{};
    uint8_t plan[CL1_PLAN_SIZE]={0};
    le32(plan,0x7e0);le32(plan+4,0x7e8);
    memcpy(plan+9,vin,17);
    plan[26]=1;plan[27]=0x0c;
    le16(plan+59,1);le16(plan+61,100);
    le32(plan+63,60000);
    unsigned seq=0;
    record(&f,1,seq++,plan,sizeof(plan));
    uint8_t vin_reply[20]={0x49,2,1};
    memcpy(vin_reply+3,vin,17);
    const uint8_t read_vin[2]={9,2};
    observation(&f,&seq,1,1,0,0,0,1,read_vin,vin_reply,sizeof(vin_reply));
    const uint8_t support_req[2]={1,0};
    const uint8_t bitmap[6]={0x41,0,0,0x10,0,
        static_cast<uint8_t>(variant==Case::early_inventory?1:0)};
    observation(&f,&seq,2,1,0,0,2,3,support_req,bitmap,sizeof(bitmap));
    const uint8_t sample_req[2]={1,0x0c};
    const uint8_t sample[4]={0x41,0x0c,0x1a,0xf8};
    const bool timeout=variant==Case::timeout;
    const auto sample_size=timeout?0u:variant==Case::unknown_width?3u:static_cast<unsigned>(sizeof(sample));
    observation(&f,&seq,4,timeout?4:2,1,0x0c,100,101,sample_req,sample,sample_size);
    if(variant==Case::wrong_final)vin_reply[19]='7';
    observation(&f,&seq,5,1,0,0,102,103,read_vin,vin_reply,sizeof(vin_reply));
    uint8_t terminal[CL1_TERMINAL_SIZE]={0};
    terminal[0]=timeout?8:variant==Case::wrong_final?6:0;
    terminal[1]=variant==Case::wrong_final?5:timeout?7:variant==Case::early_inventory?11:15;
    le16(terminal+2,1); /* completed cycles */
    le32(terminal+4,4); /* observations */
    le32(terminal+8,1); /* samples */
    le32(terminal+12,timeout?0:1);/* RAW */
    le32(terminal+20,timeout?1:0);
    le32(terminal+24,103); /* final observation elapsed ms */
    le32(terminal+28,46+sample_size);
    terminal[33]=0x10; /* advertised PID 0C */
    le16(terminal+64,timeout?0:1);
    record(&f,3,seq++,terminal,sizeof(terminal));
    assert(seq==6);
    return f;
}
// Exact two-PID chronology used by the Android and Windows synthetic
// CU/3 tests. Independently generated CL/1 frames, not captured hardware.
static fixture portable_fixture(unsigned offset=0){
    fixture f{};
    uint8_t plan[CL1_PLAN_SIZE]{};
    le32(plan,0x7e0);le32(plan+4,0x7e8);memcpy(plan+9,vin,17);
    plan[26]=2;plan[27]=5;plan[28]=12;
    le16(plan+59,2);le16(plan+61,100);le32(plan+63,1000);
    unsigned seq=0;record(&f,1,seq++,plan,sizeof(plan));
    uint8_t identity[20]{0x49,2,1};memcpy(identity+3,vin,17);
    const uint8_t vq[]{9,2},iq[]{1,0},tq[]{1,5},rq[]{1,12};
    const uint8_t bitmap[]{0x41,0,8,0x10,0,0};
    const uint8_t t1[]{0x41,5,static_cast<uint8_t>(0x50+offset)},t2[]{0x41,5,static_cast<uint8_t>(0x51+offset)};
    const uint8_t r1[]{0x41,12,0x12,0x34},r2[]{0x41,12,0x12,0x35};
    // Use 100 ms timeout exactly as both other hosts; the test helper
    // usually uses 1000 ms and therefore must not be used for this plan.
    auto add=[&](unsigned phase,unsigned state,unsigned cycle,unsigned pid,unsigned at,
        const uint8_t* request,const uint8_t* response,std::size_t length){
        std::array<uint8_t,CL1_EVENT_SIZE+20> data{};
        data[0]=static_cast<uint8_t>(phase);data[1]=static_cast<uint8_t>(state);data[2]=1;
        le16(data.data()+4,cycle);data[6]=static_cast<uint8_t>(pid);
        le32(data.data()+8,at);le32(data.data()+12,at+5);le16(data.data()+16,100);
        le16(data.data()+18,static_cast<unsigned>(length));le32(data.data()+20,5);
        memcpy(data.data()+24,request,2);memcpy(data.data()+26,response,length);
        record(&f,2,seq++,data.data(),CL1_EVENT_SIZE+length);
    };
    add(1,1,0,0,0,vq,identity,20);add(2,1,0,0,5,iq,bitmap,6);
    add(4,2,1,5,10,tq,t1,3);add(4,2,1,12,15,rq,r1,4);
    add(4,2,2,5,110,tq,t2,3);add(4,2,2,12,115,rq,r2,4);
    add(5,1,0,0,120,vq,identity,20);
    uint8_t terminal[CL1_TERMINAL_SIZE]{};
    terminal[1]=15;le16(terminal+2,2);le32(terminal+4,7);
    le32(terminal+8,4);le32(terminal+12,4);le32(terminal+24,125);
    le32(terminal+28,60);terminal[32]=32;terminal[33]=16;
    le16(terminal+64,2);le16(terminal+66,2);
    record(&f,3,seq++,terminal,sizeof(terminal));assert(seq==9);
    return f;
}

static size_t record_offset(const fixture& f,unsigned index){
    size_t at=0;
    for(unsigned i=0;i<index;++i){
        assert(at+8<=f.used);
        at+=12u+f.bytes[at+6]+256u*f.bytes[at+7];
    }
    assert(at+8<=f.used);return at;
}
static size_t body_size(const fixture& f,size_t at){
    return f.bytes[at+6]+256u*f.bytes[at+7];
}
static void copy_record(fixture& dst,const fixture& src,unsigned index,unsigned seq){
    const auto at=record_offset(src,index);
    record(&dst,src.bytes[at+3],seq,src.bytes+at+8,body_size(src,at));
}
static void legacy_replay_regression(){
    const auto original=portable_fixture();
    cl1_result r{};char err[256]{};
    auto reject_complete=[&](const fixture& x,size_t len){
        assert(cl1_inspect_complete(x.bytes,len,vin,&r,err,sizeof(err))!=0);
        assert(!r.capture_integrity_verified);
    };
    auto reject_prefix=[&](const fixture& x,size_t len){
        assert(cl1_inspect_prefix(x.bytes,len,vin,&r,err,sizeof(err))!=0);
        assert(!r.prefix_integrity_verified);
    };
    struct Edit { unsigned index,offset,value; };
    for(const auto edit:std::array<Edit,7>{{{3,25,6},{4,6,5},{5,8,20},
                                            {8,12,5},{1,3,1},{2,28,0},{7,27,0}}}){
        auto x=original;const auto at=record_offset(x,edit.index);
        const auto n=body_size(x,at);assert(edit.offset<n);
        x.bytes[at+8+edit.offset]=uint8_t(edit.value);
        le32(x.bytes+at+8+n,cf1_crc32(x.bytes+at,8+n));
        reject_complete(x,x.used);
    }
    for(size_t n:{size_t(0),size_t(8),size_t(100),original.used-1})
        reject_complete(original,n);
    auto x=original;x.bytes[x.used++]=0;reject_complete(x,x.used);
    x=original;x.bytes[12]^=1;reject_complete(x,x.used);
    fixture omitted{};
    for(unsigned i=0;i<7;++i)copy_record(omitted,original,i,i);
    copy_record(omitted,original,8,7);reject_complete(omitted,omitted.used);
    const auto prefix=record_offset(original,8);
    reject_prefix(original,0);reject_prefix(original,2);
    reject_prefix(original,original.used);
    x=original;x.bytes[x.used++]=0;reject_prefix(x,x.used);
    x=original;x.bytes[prefix-1]^=1;reject_prefix(x,prefix);
    fixture reordered{};
    for(unsigned i=0;i<8;++i)
        copy_record(reordered,original,i==3?4:i==4?3:i,i);
    reject_prefix(reordered,reordered.used);
    for(const auto tail:{std::string_view("X"),std::string_view("CL\x02",3),
                         std::string_view("CL\x01\x01",4),std::string_view("CL\x01\x03\x00",5)}){
        x=original;memcpy(x.bytes+prefix,tail.data(),tail.size());
        reject_prefix(x,prefix+tail.size());
    }
    assert(cl1_inspect_prefix(original.bytes,prefix,"2G1FA1RXXR0123456",&r,err,sizeof(err))!=0);
    // A plausible but premature capacity receipt cannot stop a campaign.
    fixture early{};
    for(unsigned i=0;i<5;++i)copy_record(early,original,i,i);
    uint8_t terminal[CL1_TERMINAL_SIZE]{};
    terminal[0]=11;terminal[1]=5;le16(terminal+2,1);
    le32(terminal+4,4);le32(terminal+8,2);le32(terminal+12,2);
    le32(terminal+24,135);le32(terminal+28,33);
    terminal[32]=32;terminal[33]=16;
    le16(terminal+64,1);le16(terminal+66,1);
    record(&early,3,5,terminal,sizeof(terminal));
    reject_complete(early,early.used);
}
static void capacity_regression(){
    // Exercise the real 16 MiB response limit, not a smaller test-only engine.
    constexpr unsigned limit=16u*1024u*1024u;
    std::vector<uint8_t> bytes;bytes.reserve(CL1_MAX_CAPTURE);
    unsigned seq=0;
    auto push=[&](unsigned kind,const uint8_t* body,size_t n){
        const auto at=bytes.size();bytes.resize(at+n+12);
        auto* h=bytes.data()+at;h[0]='C';h[1]='L';h[2]=1;h[3]=uint8_t(kind);
        le16(h+4,seq++);le16(h+6,unsigned(n));memcpy(h+8,body,n);
        le32(h+8+n,cf1_crc32(h,8+n));
    };
    uint8_t plan[CL1_PLAN_SIZE]{};
    le32(plan,0x7e0);le32(plan+4,0x7e8);memcpy(plan+9,vin,17);
    plan[26]=31;for(unsigned i=0;i<31;++i)plan[27+i]=uint8_t(i+1);
    le16(plan+59,200);le16(plan+61,100);le32(plan+63,600000);
    push(1,plan,sizeof(plan));
    std::array<uint8_t,CL1_EVENT_SIZE+4095> event{};
    unsigned at=0,raw=0;
    auto add=[&](unsigned phase,unsigned state,unsigned cycle,unsigned pid,
                 unsigned mode,unsigned id,const uint8_t* response,unsigned n){
        event[0]=uint8_t(phase);event[1]=uint8_t(state);event[2]=1;
        le16(event.data()+4,cycle);event[6]=uint8_t(pid);
        le32(event.data()+8,at);le32(event.data()+12,at+5);
        le16(event.data()+16,100);le16(event.data()+18,n);le32(event.data()+20,5);
        event[24]=uint8_t(mode);event[25]=uint8_t(id);
        memcpy(event.data()+CL1_EVENT_SIZE,response,n);
        push(2,event.data(),CL1_EVENT_SIZE+n);at+=5;raw+=n;
    };
    uint8_t identity[20]{0x49,2,1};memcpy(identity+3,vin,17);
    const uint8_t inventory[]{0x41,0,0xff,0xff,0xff,0xfe};
    add(1,1,0,0,9,2,identity,sizeof(identity));
    add(2,1,0,0,1,0,inventory,sizeof(inventory));
    std::array<uint8_t,4095> sample{};sample[0]=0x41;
    std::array<unsigned,31> per_pid{};unsigned samples=0;
    while(raw+sample.size()<=limit){
        const unsigned index=samples%31;
        sample[1]=uint8_t(index+1);
        add(4,2,samples/31+1,index+1,1,index+1,sample.data(),sample.size());
        ++per_pid[index];++samples;
    }
    assert(samples%31!=0&&at<29000&&raw+sample.size()>limit);
    uint8_t terminal[CL1_TERMINAL_SIZE]{};
    terminal[0]=11;terminal[1]=5;le16(terminal+2,samples/31);
    le32(terminal+4,samples+2);le32(terminal+8,samples);le32(terminal+12,samples);
    le32(terminal+24,at);le32(terminal+28,raw);
    terminal[32]=0xfe;terminal[33]=terminal[34]=terminal[35]=0xff;
    for(unsigned i=0;i<31;++i)le16(terminal+64+2*i,per_pid[i]);
    push(3,terminal,sizeof(terminal));
    cl1_result r{};char err[256]{};
    assert(cl1_inspect_complete(bytes.data(),bytes.size(),vin,&r,err,sizeof(err))==0);
    assert(r.capture_integrity_verified&&r.terminal_present&&!r.completed&&r.stop==11);
    assert(r.raw_bytes==raw&&r.raw_samples==samples&&r.completed_cycles==samples/31);
    for(unsigned i=0;i<31;++i)assert(r.raw_per_pid[i]==per_pid[i]);
}

int main(int argc,char** argv) {
    if(argc==4&&std::string_view(argv[1])=="--write-live-cli-fixture"){
        const std::string_view kind(argv[2]);
        auto f=kind=="incomplete"?complete(Case::timeout):portable_fixture();
        if(kind=="prefix")f.used-=CL1_TERMINAL_SIZE+12;
        else if(kind=="bad-crc")f.bytes[f.used-1]^=1;
        else if(kind!="complete"&&kind!="incomplete")return 2;
        FILE* file=fopen(argv[3],"wbx");
        if(!file)return 2;
        const bool ok=fwrite(f.bytes,1,f.used,file)==f.used;
        return fclose(file)==0&&ok?0:2;
    }
    if(argc==4&&std::string_view(argv[1])=="--write-catalogue-cli-fixture"){
        const std::string_view variant(argv[2]);
        Case kind=Case::success;
        if(variant=="timeout")kind=Case::timeout;
        else if(variant=="wrong-final")kind=Case::wrong_final;
        else if(variant=="early-inventory")kind=Case::early_inventory;
        else if(variant=="unknown-width")kind=Case::unknown_width;
        else if(variant!="success")return 2;
        const auto f=complete(kind);
        FILE* file=fopen(argv[3],"wbx");
        if(!file)return 2;
        const bool ok=fwrite(f.bytes,1,f.used,file)==f.used;
        const bool closed=fclose(file)==0;
        return ok&&closed?0:2;
    }
    if(argc!=1)return 2;
    legacy_replay_regression();capacity_regression();
    fixture f=complete();
    cl1_result result{};char error[256]={0};
    assert(cl1_inspect_complete(f.bytes,f.used,vin,&result,error,sizeof(error))==0);
    assert(result.completed && result.terminal_present &&
           result.capture_integrity_verified);
    assert(result.records==6 && result.steps==4 && result.samples==1);
    assert(result.raw_samples==1 && result.raw_bytes==50);
    assert(result.initial_vin && result.final_vin && result.inventory_complete);
    assert(result.raw_per_pid[0]==1);

    using namespace cd::network::history;
    const auto raw_csv=export_cl1_raw_csv({f.bytes,f.used},vin);
    const std::string csv_header="cycle,pid_hex,elapsed_ms,status,response_hex,request_can_id,response_can_id,vin,source_completed\r\n";
    assert(raw_csv.samples==1&&raw_csv.source_completed);
    assert(raw_csv.content==csv_header+"1,0C,101,RAW,410C1AF8,7E0,7E8,"+vin+",true\r\n");
    for(const auto variant:{Case::timeout,Case::wrong_final,Case::early_inventory,Case::unknown_width}){
        const auto other=complete(variant);
        const auto exported=export_cl1_raw_csv({other.bytes,other.used},vin);
        assert(exported.samples==1);
        const bool completed=variant==Case::early_inventory||variant==Case::unknown_width;
        assert(exported.source_completed==completed);
        const std::string observation=variant==Case::timeout?"TIMEOUT,":variant==Case::unknown_width?"RAW,410C1A":"RAW,410C1AF8";
        assert(exported.content==csv_header+"1,0C,101,"+observation+",7E0,7E8,"+vin+
            (completed?",true\r\n":",false\r\n"));
    }
    auto reject_csv=[&](const fixture& input,std::size_t length,const char* expected){
        bool rejected=false;try{(void)export_cl1_raw_csv({input.bytes,length},expected);}
        catch(const std::invalid_argument&){rejected=true;}assert(rejected);
    };
    reject_csv(f,f.used,"2G1FA1RXXR0123456");
    reject_csv(f,f.used-1,vin);
    auto corrupt_csv=f;corrupt_csv.bytes[corrupt_csv.used-1]^=1;
    reject_csv(corrupt_csv,corrupt_csv.used,vin);
    const auto projected=project_cl1_live({f.bytes,f.used},{0x7e0,0x7e8},vin);
    assert(projected.complete&&projected.report.at("source_transport").string()=="OFFLINE_CL1");
    assert(projected.report.at("identity_rechecked").boolean());
    assert(!projected.report.at("physical_vehicle_verified").boolean());
    const auto& samples=projected.report.at("samples").array();
    assert(samples.size()==1&&samples[0].at("pid").unsigned_integer()==12);
    assert(samples[0].at("response_hex").string()=="410C1AF8");
    assert(samples[0].at("signals").array()[0].at("number").finite_number()==1726);
    assert(projected.report.at("channel_summary").array()[0].at("mean").finite_number()==1726);
    assert(native_live_csv(projected).find("engine-rpm")!=std::string::npos);
    // Compare two independently replayed recordings, never user-edited
    // engineering data. Different evidence digests are required.
    const auto cross=portable_fixture();
    const auto prefix_length=cross.used-(CL1_TERMINAL_SIZE+12);
    const std::string capture_digest(64,'a'),report_digest(64,'b');
    const auto prefix=portable_cl1_prefix({cross.bytes,prefix_length},vin,capture_digest);
    assert(prefix.at("schema").string()=="camarodiag-j1979-native-live-prefix-v1");
    assert(prefix.at("prefix_integrity_verified").boolean()&&!prefix.at("capture_integrity_verified").boolean());
    assert(!prefix.at("terminal_present").boolean()&&!prefix.at("execution_completed").boolean());
    assert(prefix.at("complete_records").unsigned_integer()==8&&prefix.at("observations").array().size()==7);
    assert(prefix.at("samples").array().size()==4&&prefix.at("raw_samples_in_prefix").unsigned_integer()==4);
    const auto& first_observation=prefix.at("observations").array().front();
    assert(first_observation.at("cycle").null()&&first_observation.at("pid").null());
    assert(first_observation.at("request_hex").string()=="0902"&&first_observation.at("accepted").boolean());
    assert(prefix.at("samples").array().front().at("response_hex").string()=="410550");
    const auto receipt=verify_portable_cl1_prefix({cross.bytes,prefix_length},vin,capture_digest,
        cd::json::parse(cd::json::serialize(prefix)),report_digest);
    assert(receipt.at("consistent").boolean()&&!receipt.at("execution_completed").boolean());
    for(const auto extra:{0u,5u,CL1_TERMINAL_SIZE+11u}){
        const auto p=portable_cl1_prefix({cross.bytes,prefix_length+extra},vin,capture_digest);
        assert(p.at("discarded_tail_bytes").unsigned_integer()==extra);
        assert(p.at("interruption").string()==(extra==0?"MISSING_TERMINAL":extra<8?"TRUNCATED_HEADER":"TRUNCATED_RECORD"));
    }
    auto bad_prefix=prefix.object();bad_prefix["execution_completed"]=cd::json::Value{true};
    bool prefix_refused=false;
    try{(void)verify_portable_cl1_prefix({cross.bytes,prefix_length},vin,capture_digest,
        cd::json::Value{bad_prefix},report_digest);}catch(const std::invalid_argument&){prefix_refused=true;}
    assert(prefix_refused);
    using V=cd::json::Value;
    const auto reject_prefix_field=[&](const char* key,V value){
        auto bad=prefix.object();bad[key]=std::move(value);
        bool refused=false;
        try{(void)verify_portable_cl1_prefix({cross.bytes,prefix_length},vin,capture_digest,V{std::move(bad)},report_digest);}
        catch(const std::invalid_argument&){refused=true;}
        assert(refused);
    };
    reject_prefix_field("last_complete_offset",V{cd::json::Integer{"1"}});
    reject_prefix_field("discarded_tail_bytes",V{cd::json::Integer{"9"}});
    reject_prefix_field("raw_samples_in_prefix",V{cd::json::Integer{"999"}});
    reject_prefix_field("capture_sha256",V{std::string(64,'f')});
    reject_prefix_field("observations",V{V::Array{}});
    prefix_refused=false;
    try{(void)portable_cl1_prefix({cross.bytes,cross.used},vin,capture_digest);}
    catch(const std::invalid_argument&){prefix_refused=true;}assert(prefix_refused);
    const auto warmer=portable_fixture(2);
    using Bytes=std::span<const std::uint8_t>;
    std::array<Bytes,2> originals{Bytes(cross.bytes,cross.used),Bytes(warmer.bytes,warmer.used)};
    const auto compared=compare_cl1_scalar(originals,{0x7e0,0x7e8},vin,false);
    assert(compared.at("all_numeric_complete").boolean()&&compared.at("all_identities_rechecked").boolean());
    assert(compared.at("channel_comparison").array().at(0).at("mean_range").finite_number()==2);
    assert(!compared.at("time_aligned").boolean()&&!compared.at("physical_vehicle_verified").boolean());
    const auto saved=cd::json::serialize(compared);
    const auto saved_bytes=Bytes(reinterpret_cast<const std::uint8_t*>(saved.data()),saved.size());
    assert(verify_cl1_scalar_comparison(originals,{0x7e0,0x7e8},vin,false,saved_bytes).at("consistent").boolean());
    auto rejects_comparison=[&](auto action){bool rejected=false;try{action();}catch(const std::invalid_argument&){rejected=true;}assert(rejected);};
    auto reversed=originals;std::swap(reversed[0],reversed[1]);
    rejects_comparison([&]{(void)verify_cl1_scalar_comparison(reversed,{0x7e0,0x7e8},vin,false,saved_bytes);});
    rejects_comparison([&]{(void)compare_cl1_scalar(originals,{0x7e0,0x7e8},vin,true);});
    auto duplicate=originals;duplicate[1]=duplicate[0];
    rejects_comparison([&]{(void)compare_cl1_scalar(duplicate,{0x7e0,0x7e8},vin,false);});
    auto wrong=originals;wrong[1]=wrong[1].first(wrong[1].size()-1);
    rejects_comparison([&]{(void)compare_cl1_scalar(wrong,{0x7e0,0x7e8},vin,false);});
    const auto complete_portable=portable_cl1_complete({cross.bytes,cross.used},vin,capture_digest);
    const auto& summary=complete_portable.at("summary");
    assert(summary.at("completed").boolean()&&summary.at("raw").unsigned_integer()==4);
    assert(complete_portable.at("result").at("observations").array().size()==7);
    const auto complete_proof=verify_portable_cl1_complete({cross.bytes,cross.used},vin,capture_digest,
        cd::json::parse(cd::json::serialize(complete_portable)),report_digest);
    assert(complete_proof.at("verified").boolean()&&complete_proof.at("execution_completed").boolean());
    const auto failed_original=portable_cl1_complete({cross.bytes,prefix_length},vin,capture_digest,true);
    assert(!failed_original.at("capture_integrity_verified").boolean()&&failed_original.at("summary").null());
    assert(failed_original.at("result").null()&&failed_original.at("observations_received").unsigned_integer()==7);
    const auto failed_receipt=verify_portable_cl1_complete({cross.bytes,prefix_length},vin,capture_digest,failed_original,report_digest,true);
    assert(failed_receipt.at("consistent").boolean()&&!failed_receipt.at("verified").boolean());
    assert(!failed_receipt.at("original_terminal_completed").boolean());
    rejects_comparison([&]{(void)portable_cl1_complete({cross.bytes,prefix_length},vin,capture_digest);});
    auto forged_failed=failed_original.object();forged_failed["capture_integrity_verified"]=V{true};
    rejects_comparison([&]{(void)verify_portable_cl1_complete({cross.bytes,prefix_length},vin,capture_digest,V{forged_failed},report_digest,true);});
    forged_failed=failed_original.object();forged_failed["error"]=V{std::string("fabricated failure")};
    rejects_comparison([&]{(void)verify_portable_cl1_complete({cross.bytes,prefix_length},vin,capture_digest,V{forged_failed},report_digest,true);});
    auto live=complete_portable.object();live["source"]=cd::json::Value{std::string("LIVE_USB_CU3")};
    live["device_credential_authenticated"]=cd::json::Value{true};
    live["client_proof_sent"]=cd::json::Value{true};live["cancelled"]=cd::json::Value{false};
    live["observed_vin"]=cd::json::Value{std::string(vin)};
    live["started_at_utc"]=cd::json::Value{std::string("2026-11-28T10:00:00.100Z")};
    live["finished_at_utc"]=cd::json::Value{std::string("2026-11-28T10:00:00.2000000+00:00")};
    const auto live_proof=verify_portable_cl1_complete({cross.bytes,cross.used},vin,capture_digest,cd::json::Value{live},report_digest);
    assert(live_proof.at("declared_live_credential_authenticated").boolean()&&!live_proof.at("credential_independently_verified").boolean());
    auto failed=live;
    failed["capture_integrity_verified"]=cd::json::Value{false};
    failed["summary"]=cd::json::Value{};
    failed["result"]=cd::json::Value{};
    failed["error"]=cd::json::Value{std::string("CU/3 cancellation after retained receipt")};
    failed["client_proof_sent"]=cd::json::Value{false};
    failed["cancelled"]=cd::json::Value{true};
    failed["observed_vin"]=cd::json::Value{};
    const auto failed_proof=verify_portable_cl1_complete({cross.bytes,cross.used},vin,capture_digest,
        cd::json::Value{failed},report_digest);
    assert(failed_proof.at("consistent").boolean()&&!failed_proof.at("verified").boolean());
    assert(!failed_proof.at("execution_completed").boolean());
    assert(failed_proof.at("original_terminal_completed").boolean());
    assert(failed_proof.at("host_failure_declared").boolean());
    assert(failed_proof.at("host_cancellation_declared").boolean());
    assert(failed_proof.at("replayed").at("summary").at("completed").boolean());
    auto require_failed_rejected=[&](const auto& input){
        bool rejected=false;
        try{(void)verify_portable_cl1_complete({cross.bytes,cross.used},vin,capture_digest,
            cd::json::Value{input},report_digest);}
        catch(const std::invalid_argument&){rejected=true;}
        assert(rejected);
    };
    failed["cancelled"]=cd::json::Value{false};
    const auto host_error_only=verify_portable_cl1_complete({cross.bytes,cross.used},vin,
        capture_digest,cd::json::Value{failed},report_digest);
    assert(host_error_only.at("host_failure_declared").boolean()&&
        !host_error_only.at("host_cancellation_declared").boolean()&&
        !host_error_only.at("execution_completed").boolean());
    failed["error"]=cd::json::Value{};
    require_failed_rejected(failed); // No verified receipt and no stated failure.
    failed["error"]=cd::json::Value{std::string(8193,'X')};
    require_failed_rejected(failed); // Do not retain unbounded failure descriptions.
    failed["error"]=cd::json::Value{std::string("CU/3 cancellation after retained receipt")};
    failed["cancelled"]=cd::json::Value{true};
    failed["error"]=cd::json::Value{std::string("CU/3 cancellation after retained receipt")};
    failed["summary"]=complete_portable.at("summary");
    require_failed_rejected(failed); // Host cannot claim a replay summary it marked invalid.
    failed["summary"]=cd::json::Value{};
    failed["result"]=complete_portable.at("result");
    require_failed_rejected(failed);
    failed["result"]=cd::json::Value{};
    failed["capture_integrity_verified"]=cd::json::Value{true};
    require_failed_rejected(failed); // Client proof not sent.
    failed["capture_integrity_verified"]=cd::json::Value{false};
    failed["source"]=cd::json::Value{std::string("OFFLINE_CL1")};
    require_failed_rejected(failed); // Offline never discards a valid terminal.
    live["finished_at_utc"]=cd::json::Value{std::string("2026-11-28T10:00:00.010Z")};
    bool complete_refused=false;
    try{(void)verify_portable_cl1_complete({cross.bytes,cross.used},vin,capture_digest,cd::json::Value{live},report_digest);}
    catch(const std::invalid_argument&){complete_refused=true;}assert(complete_refused);
    auto partial_terminal=complete(Case::timeout);
    const auto partial_portable=portable_cl1_complete({partial_terminal.bytes,partial_terminal.used},vin,capture_digest);
    assert(partial_portable.at("capture_integrity_verified").boolean()&&!partial_portable.at("summary").at("completed").boolean());
    assert(partial_portable.at("summary").at("stop_reason").string()=="SELECTED_RAW_PID_NO_RESPONSE");
    const auto partial_proof=verify_portable_cl1_complete({partial_terminal.bytes,partial_terminal.used},
        vin,capture_digest,partial_portable,report_digest);
    assert(partial_proof.at("verified").boolean());
    assert(!partial_proof.at("execution_completed").boolean()&&
        !partial_proof.at("original_terminal_completed").boolean()&&
        !partial_proof.at("host_failure_declared").boolean());
    assert(partial_proof.at("replayed").at("summary").at("stop_reason").string() ==
        "SELECTED_RAW_PID_NO_RESPONSE");
    const auto cross_csv=export_cl1_raw_csv({cross.bytes,cross.used},vin);
    assert(cross_csv.source_completed&&cross_csv.samples==4);
    const std::string tail=std::string(",7E0,7E8,")+vin+",true\r\n";
    assert(cross_csv.content==csv_header+"1,05,15,RAW,410550"+tail+
        "1,0C,20,RAW,410C1234"+tail+"2,05,115,RAW,410551"+tail+"2,0C,120,RAW,410C1235"+tail);
    const auto cross_result=project_cl1_scalar({cross.bytes,cross.used},{0x7e0,0x7e8},vin,std::string(64,'a'));
    assert(cross_result.complete);
    const auto& cross_channels=cross_result.report.at("channels").array();
    assert(cross_channels.size()==2&&cross_channels[0].at("mean").finite_number()==40.5);
    assert(cross_channels[1].at("mean").finite_number()==1165.125);
    assert(cross_channels[0].at("count").unsigned_integer()==2&&cross_channels[1].at("missing").unsigned_integer()==0);
    assert(cross_result.report.at("samples").array().size()==4);
    const auto scalar=project_cl1_scalar({f.bytes,f.used},{0x7e0,0x7e8},vin,std::string(64,'a'));
    assert(scalar.complete&&scalar.report.at("schema").string()=="camarodiag-j1979-cl1-scalar-projection-v1");
    assert(scalar.report.at("samples").array()[0].at("number").finite_number()==1726);
    assert(scalar.report.at("channels").array()[0].at("missing").unsigned_integer()==0);
    assert(verify_cl1_scalar(scalar,cd::json::parse_report(cd::json::serialize(scalar.report))));
    auto changed=scalar.report.object();changed["capture_sha256"]=cd::json::Value{std::string(64,'b')};
    assert(!verify_cl1_scalar(scalar,cd::json::Value{changed}));
    auto portable=scalar.report.object();
    auto samples_portable=portable.at("samples").array();
    auto sample_portable=samples_portable[0].object();
    sample_portable["number"]=cd::json::Value{cd::json::Integer{"1726"}};
    samples_portable[0]=cd::json::Value{sample_portable};
    portable["samples"]=cd::json::Value{samples_portable};
    assert(verify_cl1_scalar(scalar,cd::json::Value{portable}));
    sample_portable["number"]=cd::json::Value{cd::json::Integer{"1727"}};
    samples_portable[0]=cd::json::Value{sample_portable};
    portable["samples"]=cd::json::Value{samples_portable};
    assert(!verify_cl1_scalar(scalar,cd::json::Value{portable}));
    const auto csv=cl1_scalar_csv(scalar);
    assert(csv.find("DOCUMENTED_SCALAR")!=std::string::npos);
    assert(verify_cl1_scalar_csv(scalar,csv));
    auto portable_csv=csv;
    const auto value=portable_csv.find(",1.7260000000000000e+03,");
    assert(value!=std::string::npos);
    portable_csv.replace(value,std::string_view(",1.7260000000000000e+03,").size(),",1726.0,");
    assert(verify_cl1_scalar_csv(scalar,portable_csv));
    auto changed_csv=portable_csv;
    changed_csv.replace(changed_csv.find(",1726.0,"),8,",1727.0,");
    assert(!verify_cl1_scalar_csv(scalar,changed_csv));
    changed_csv=portable_csv;
    changed_csv.replace(changed_csv.find(",1726.0,"),8,",NaN,");
    assert(!verify_cl1_scalar_csv(scalar,changed_csv));
    assert(!verify_cl1_scalar_csv(scalar,portable_csv+"\r\n"));
    assert(!verify_cl1_scalar_csv(scalar,portable_csv.substr(0,portable_csv.size()-1)));
    auto zero_projection=scalar;
    sample_portable["number"]=cd::json::Value{cd::json::Integer{"0"}};
    samples_portable[0]=cd::json::Value{sample_portable};
    portable["samples"]=cd::json::Value{samples_portable};
    zero_projection.report=cd::json::Value{portable};
    const auto zero_csv=cl1_scalar_csv(zero_projection);
    const auto zero_at=zero_csv.find(",0,");assert(zero_at!=std::string::npos);
    auto zero_alternate=zero_csv;zero_alternate.replace(zero_at,3,",-0.0e+10,");
    assert(verify_cl1_scalar_csv(zero_projection,zero_alternate));
    for(const auto* invalid:{"1e-999","-1e-999","0.001e-999"}){
        auto bad=zero_csv;bad.replace(zero_at,3,std::string(",")+invalid+",");
        assert(!verify_cl1_scalar_csv(zero_projection,bad));
    }
    const std::array runs{projected,projected};
    const std::array hashes{std::string(64,'a'),std::string(64,'b')};
    const auto comparison=compare_native_live(runs,hashes);
    assert(comparison.at("all_recordings_complete").boolean());
    const auto& channel=comparison.at("channel_comparison").array()[0];
    assert(channel.at("comparable").boolean()&&channel.at("mean_range").finite_number()==0);
    bool refused=false;
    try{(void)project_cl1_live({f.bytes,f.used},{0x7e1,0x7e9},vin);}
    catch(const std::invalid_argument&){refused=true;}assert(refused);
    refused=false;
    try{(void)project_cl1_live({f.bytes,f.used-1},{0x7e0,0x7e8},vin);}
    catch(const std::invalid_argument&){refused=true;}assert(refused);

    for(auto variant:{Case::timeout,Case::wrong_final,Case::early_inventory,Case::unknown_width}){
        const auto input=complete(variant);
        cl1_result replay{};
        assert(cl1_inspect_complete(input.bytes,input.used,vin,&replay,error,sizeof(error))==0);
        const auto numeric=project_cl1_live({input.bytes,input.used},{0x7e0,0x7e8},vin);
        assert(numeric.complete==(variant==Case::early_inventory));
        assert(numeric.report.at("identity_rechecked").boolean()==(variant!=Case::wrong_final));
        const auto& row=numeric.report.at("samples").array()[0];
        if(variant!=Case::early_inventory){
            assert(row.at("signals").array().empty());
            assert(!row.at("engineering_verified").boolean());
        }else{
            assert(!replay.inventory_complete&&replay.completed);
            assert(row.at("engineering_verified").boolean());
        }
        if(variant==Case::timeout){
            assert(row.at("status").string()=="TIMEOUT"&&row.at("response_hex").null());
        }
        if(variant==Case::unknown_width){
            assert(row.at("response_hex").string()=="410C1A");
            assert(replay.completed&&!numeric.complete);
        }
    }
    /* Full receipt never qualifies as interrupted prefix. */
    assert(cl1_inspect_prefix(f.bytes,f.used,vin,&result,error,sizeof(error))!=0);

    /* All complete records before a truncated header remain a valid prefix. */
    size_t terminal_size=CL1_TERMINAL_SIZE+12;
    size_t prefix_size=f.used-terminal_size;
    assert(cl1_inspect_prefix(f.bytes,prefix_size,vin,&result,error,sizeof(error))==0);
    assert(result.prefix_integrity_verified && !result.completed);
    assert(!result.terminal_present && result.records==5);
    assert(result.discarded_tail_bytes==0);
    assert(cl1_inspect_complete(f.bytes,prefix_size,vin,&result,error,sizeof(error))!=0);
    f.bytes[prefix_size]='C';f.bytes[prefix_size+1]='L';
    assert(cl1_inspect_prefix(f.bytes,prefix_size+2,vin,&result,error,sizeof(error))==0);
    assert(result.discarded_tail_bytes==2 &&
           !strcmp(result.interruption,"TRUNCATED_HEADER"));

    f=complete();f.bytes[f.used-1]^=1; /* corrupted terminal CRC */
    assert(cl1_inspect_complete(f.bytes,f.used,vin,&result,error,sizeof(error))!=0);
    f=complete();
    assert(cl1_inspect_complete(f.bytes,f.used,
        "2G1FA1RXXR0123456",&result,error,sizeof(error))!=0);
    f=complete();f.bytes[4]=1; /* invalid initial sequence */
    assert(cl1_inspect_complete(f.bytes,f.used,vin,&result,error,sizeof(error))!=0);
    f=complete();f.bytes[8+27]=0; /* selected PID no longer valid */
    assert(cl1_inspect_complete(f.bytes,f.used,vin,&result,error,sizeof(error))!=0);
    puts("Native CL/1 complete and partial Mode 01 replay policy: synthetic checks passed");
    return 0;
}
