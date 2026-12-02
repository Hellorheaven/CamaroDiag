#include "cl1_transport.h"
#include "cl1_usb.h"
#include "native_evidence_io.hpp"
#include <algorithm>
#include <array>
#include <vector>
#include <thread>
#include <sys/socket.h>
#include <sys/time.h>
#include <unistd.h>
#include <stdlib.h>
#include <assert.h>
#include <openssl/crypto.h>
#include <openssl/evp.h>
#include <openssl/hmac.h>
#include <stdio.h>
#include <string.h>

/* Synthetic CU/3 proof transcript only; no physical channel or ECU. */
static cl1_plan scope(void) {
    cl1_plan p{};
    p.tx=0x7e0;p.rx=0x7e8;
    memcpy(p.vin,"1G1FA1RXXR0123456",18);
    p.pids[0]=0x0c;p.pid_count=1;p.cycles=2;
    p.interval_ms=500;p.budget_ms=60000;
    return p;
}
static void sign(const uint8_t hello[CL1_CU3_HELLO_SIZE],
                 const uint8_t challenge[CL1_CU3_CHALLENGE_SIZE],
                 const uint8_t key[32],uint8_t domain,uint8_t tag[32]) {
    uint8_t transcript[1+CL1_CU3_PROFILE_SIZE+64]={0};
    unsigned tag_length=0;
    transcript[0]=domain;
    memcpy(transcript+1,hello+4,CL1_CU3_PROFILE_SIZE+32);
    memcpy(transcript+1+CL1_CU3_PROFILE_SIZE+32,challenge+4,32);
    assert(HMAC(EVP_sha256(),key,32,transcript,sizeof(transcript),
                tag,&tag_length)!=NULL);
    assert(tag_length==32);
    OPENSSL_cleanse(transcript,sizeof(transcript));
}
namespace {
using Bytes=std::vector<uint8_t>;
void push_record(Bytes& out,unsigned kind,unsigned seq,std::span<const uint8_t> body){
    const auto at=out.size();
    out.insert(out.end(),{'C','L',1,uint8_t(kind),uint8_t(seq),uint8_t(seq>>8),
        uint8_t(body.size()),uint8_t(body.size()>>8)});
    out.insert(out.end(),body.begin(),body.end());
    const auto crc=cf1_crc32(out.data()+at,out.size()-at);
    for(unsigned i=0;i<4;++i)out.push_back(uint8_t(crc>>(8*i)));
}
void le16(uint8_t* p,unsigned n){p[0]=uint8_t(n);p[1]=uint8_t(n>>8);}
void le32(uint8_t* p,uint32_t n){for(unsigned i=0;i<4;++i)p[i]=uint8_t(n>>(8*i));}
Bytes stream_fixture(const cl1_plan& plan){
    Bytes bytes;
    std::array<uint8_t,CL1_PLAN_SIZE> encoded{};
    assert(cl1_encode_plan(&plan,encoded.data(),nullptr,0));
    push_record(bytes,1,0,encoded);
    std::array<uint8_t,20> identity{0x49,2,1};
    memcpy(identity.data()+3,plan.vin,17);
    const std::array<uint8_t,6> bitmap{0x41,0,0,0x10,0,0};
    const std::array<uint8_t,4> sample{0x41,0x0c,0x1a,0xf8};
    unsigned seq=1;
    auto add=[&](unsigned phase,unsigned state,unsigned cycle,unsigned pid,unsigned at,
                 uint8_t mode,uint8_t id,std::span<const uint8_t> response){
        Bytes row(CL1_EVENT_SIZE+response.size());
        row[0]=uint8_t(phase);row[1]=uint8_t(state);row[2]=1;
        le16(row.data()+4,cycle);row[6]=uint8_t(pid);
        le32(row.data()+8,at);le32(row.data()+12,at+1);
        le16(row.data()+16,1000);le16(row.data()+18,unsigned(response.size()));
        le32(row.data()+20,1);row[24]=mode;row[25]=id;
        std::copy(response.begin(),response.end(),row.begin()+CL1_EVENT_SIZE);
        push_record(bytes,2,seq++,row);
    };
    add(1,1,0,0,0,9,2,identity);
    add(2,1,0,0,2,1,0,bitmap);
    add(4,2,1,0x0c,100,1,0x0c,sample);
    add(5,1,0,0,102,9,2,identity);
    std::array<uint8_t,CL1_TERMINAL_SIZE> terminal{};
    terminal[1]=15;le16(terminal.data()+2,1);le32(terminal.data()+4,4);
    le32(terminal.data()+8,1);le32(terminal.data()+12,1);
    le32(terminal.data()+24,103);le32(terminal.data()+28,50);
    terminal[33]=0x10;le16(terminal.data()+64,1);
    push_record(bytes,3,seq,terminal);
    return bytes;
}
void read_exact(int fd,std::span<uint8_t> dest){
    while(!dest.empty()){
        const auto n=read(fd,dest.data(),dest.size());assert(n>0);
        dest=dest.subspan(static_cast<std::size_t>(n));
    }
}
void fragmented_write(int fd,std::span<const uint8_t> bytes,unsigned fragment){
    while(!bytes.empty()){
        const auto n=send(fd,bytes.data(),std::min<std::size_t>(bytes.size(),fragment),MSG_NOSIGNAL);
        assert(n>0);bytes=bytes.subspan(static_cast<std::size_t>(n));
    }
}
enum class StreamCase{valid,bad_proof,wrong_scope,bad_crc,trailing,truncated};
void stream_case(StreamCase variant,unsigned fragment){
    auto plan=scope();plan.cycles=1;plan.interval_ms=100;
    std::array<uint8_t,32> key{};
    for(unsigned i=0;i<key.size();++i)key[i]=uint8_t(i+71);
    auto expected=stream_fixture(plan);
    if(variant==StreamCase::bad_proof)expected.clear();
    if(variant==StreamCase::wrong_scope){
        auto different=plan;different.budget_ms+=1000;
        expected=stream_fixture(different);expected.resize(CL1_PLAN_SIZE+12);
    }
    if(variant==StreamCase::bad_crc){expected.resize(CL1_PLAN_SIZE+12);expected.back()^=1;}
    if(variant==StreamCase::trailing)expected.push_back(0x5a);
    if(variant==StreamCase::truncated)expected.resize(CL1_PLAN_SIZE+19);
    int pair[2]{-1,-1};
    assert(socketpair(AF_UNIX,SOCK_STREAM|SOCK_CLOEXEC,0,pair)==0);
    const timeval timeout{4,0};
    for(int fd:pair)assert(setsockopt(fd,SOL_SOCKET,SO_RCVTIMEO,&timeout,sizeof(timeout))==0);
    char path[]="/tmp/camarodiag-cu3-XXXXXX";
    const int file=mkstemp(path);assert(file>=0);
    std::thread peer([&]{
        std::array<uint8_t,CL1_CU3_HELLO_SIZE> hello{};
        read_exact(pair[1],hello);
        assert(!memcmp(hello.data(),"CU\x03\x01",4));
        std::array<uint8_t,CL1_CU3_PROFILE_SIZE> auth{};
        assert(cl1_encode_auth(&plan,auth.data(),nullptr,0));
        assert(!memcmp(hello.data()+4,auth.data(),auth.size()));
        std::array<uint8_t,CL1_CU3_CHALLENGE_SIZE> challenge{};
        memcpy(challenge.data(),"CU\x03\x02",4);
        for(unsigned i=0;i<32;++i)challenge[4+i]=uint8_t(255-i);
        sign(hello.data(),challenge.data(),key.data(),'L',challenge.data()+36);
        if(variant==StreamCase::bad_proof)challenge.back()^=1;
        fragmented_write(pair[1],challenge,fragment);
        if(variant!=StreamCase::bad_proof){
            std::array<uint8_t,CL1_CU3_PROOF_SIZE> proof{},wanted{};
            read_exact(pair[1],proof);
            memcpy(wanted.data(),"CU\x03\x03",4);
            sign(hello.data(),challenge.data(),key.data(),'l',wanted.data()+4);
            assert(proof==wanted);
            fragmented_write(pair[1],expected,fragment);
            if(variant==StreamCase::truncated){close(pair[1]);return;}
        }
        // No subsequent proof, ECU request or fallback may follow.
        uint8_t extra{};assert(read(pair[1],&extra,1)==0);
        close(pair[1]);
    });
    cf1_usb_capture_result result{};result.capture_file_created=true;char failure[256]{};
    const int status=cd::cu3::record_stream(pair[0],file,plan,key.data(),result,failure,sizeof(failure));
    assert(close(pair[0])==0);peer.join();assert(close(file)==0);
    const bool success=variant==StreamCase::valid;
    const bool authenticated=variant!=StreamCase::bad_proof;
    assert((status==0)==success);
    assert(result.authenticated==authenticated&&result.client_proof_sent==authenticated);
    assert(result.terminal_received==(success||variant==StreamCase::trailing));
    assert(!result.operator_cancelled&&result.raw_bytes_received==expected.size());
    cd::evidenceio::Snapshot snapshot{};
    assert(cd::evidenceio::read_snapshot(path,CL1_MAX_CAPTURE,snapshot,true));
    assert(snapshot.length==expected.size()&&strcmp(snapshot.digest,result.capture_sha256)==0);
    assert(expected.empty()||memcmp(snapshot.bytes.get(),expected.data(),expected.size())==0);
    cl1_result replay{};
    if(success){
        assert(cl1_inspect_complete(snapshot.bytes.get(),snapshot.length,plan.vin,&replay,failure,sizeof(failure))==0);
        assert(replay.completed&&replay.samples==1&&replay.capture_integrity_verified);
    }else assert(failure[0]);
    assert(unlink(path)==0);
}
}
int main(void) {
    cl1_plan p=scope();char err[160]={0};
    assert(cl1_valid_plan(&p));
    uint8_t plan[CL1_PLAN_SIZE]={0};
    uint8_t auth[CL1_CU3_PROFILE_SIZE]={0};
    uint8_t nonce[32]={0},key[32]={0};
    for (size_t i=0;i<32;++i) {
        nonce[i]=(uint8_t)(i+1);
        key[i]=(uint8_t)(i+71);
    }
    assert(cl1_encode_plan(&p,plan,err,sizeof(err)));
    assert(cl1_encode_auth(&p,auth,err,sizeof(err)));
    assert(!memcmp(auth,plan,9));
    assert(!memcmp(auth+13,plan+9,CL1_PLAN_SIZE-9));
    assert(auth[30]==1 && auth[31]==0x0c);
    assert(auth[63]==2 && auth[65]==(uint8_t)500);
    uint8_t hello[CL1_CU3_HELLO_SIZE]={0},challenge[CL1_CU3_CHALLENGE_SIZE]={0};
    uint8_t proof[CL1_CU3_PROOF_SIZE]={0};
    assert(cl1_cu3_hello(&p,nonce,hello,err,sizeof(err)));
    assert(!memcmp(hello,"CU\x03\x01",4));
    assert(!memcmp(hello+4,auth,sizeof(auth)));
    assert(!memcmp(hello+4+sizeof(auth),nonce,32));
    memcpy(challenge,"CU\x03\x02",4);
    for (size_t i=0;i<32;++i) challenge[4+i]=(uint8_t)(255-i);
    sign(hello,challenge,key,'L',challenge+36);
    assert(cl1_cu3_proof(hello,challenge,key,proof,err,sizeof(err)));
    assert(!memcmp(proof,"CU\x03\x03",4));
    uint8_t expected[32]={0};
    sign(hello,challenge,key,'l',expected);
    assert(CRYPTO_memcmp(expected,proof+4,32)==0);

    uint8_t tampered[CL1_CU3_CHALLENGE_SIZE];
    memcpy(tampered,challenge,sizeof(tampered));tampered[67]^=1;
    memset(proof,0xa5,sizeof(proof));
    assert(!cl1_cu3_proof(hello,tampered,key,proof,err,sizeof(err)));
    for (size_t i=0;i<sizeof(proof);++i) assert(proof[i]==0xa5);

    uint8_t forged[CL1_CU3_HELLO_SIZE];
    memcpy(forged,hello,sizeof(forged));
    forged[4+13]='Q'; /* invalid VIN even with a recomputed HMAC */
    memcpy(tampered,challenge,sizeof(tampered));
    sign(forged,tampered,key,'L',tampered+36);
    assert(!cl1_cu3_proof(forged,tampered,key,proof,err,sizeof(err)));
    memcpy(forged,hello,sizeof(forged));
    forged[4+31+1]=0x55; /* nonzero padding after only one PID */
    sign(forged,tampered,key,'L',tampered+36);
    assert(!cl1_cu3_proof(forged,tampered,key,proof,err,sizeof(err)));


    // The historical proof binds protocol, domain and ordered PID selection.
    memcpy(tampered,challenge,sizeof(tampered));tampered[2]=2;
    assert(!cl1_cu3_proof(hello,tampered,key,proof,err,sizeof(err)));
    memcpy(tampered,challenge,sizeof(tampered));
    sign(hello,tampered,key,'S',tampered+36);
    assert(!cl1_cu3_proof(hello,tampered,key,proof,err,sizeof(err)));
    auto ordered=scope();ordered.pid_count=2;ordered.pids[0]=5;ordered.pids[1]=12;
    uint8_t first[CL1_CU3_HELLO_SIZE]{},second[CL1_CU3_HELLO_SIZE]{};
    assert(cl1_cu3_hello(&ordered,nonce,first,err,sizeof(err)));
    std::swap(ordered.pids[0],ordered.pids[1]);
    assert(cl1_cu3_hello(&ordered,nonce,second,err,sizeof(err)));
    memcpy(tampered,challenge,sizeof(tampered));
    sign(first,tampered,key,'L',tampered+36);
    assert(cl1_cu3_proof(first,tampered,key,proof,err,sizeof(err)));
    assert(!cl1_cu3_proof(second,tampered,key,proof,err,sizeof(err)));
    for(unsigned i=0;i<8;++i){
        auto invalid=ordered;
        switch(i){
            case 0:invalid.pids[1]=invalid.pids[0];break;
            case 1:invalid.pids[1]=32;break;
            case 2:invalid.interval_ms=99;break;
            case 3:invalid.cycles=0;break;
            case 4:invalid.vin[0]='Q';break;
            case 5:invalid.rx=0x7e9;break;
            case 6:invalid.budget_ms=999;break;
            case 7:invalid.pid_count=0;break;
        }
        assert(!cl1_valid_plan(&invalid));
        assert(!cl1_cu3_hello(&invalid,nonce,forged,err,sizeof(err)));
    }
    auto extended=ordered;extended.extended=true;extended.tx=0x18daeff1;extended.rx=0x18daf1ef;
    assert(cl1_valid_plan(&extended));
    extended.tx=0x18daf0f1;extended.rx=0x18daf1f0;
    assert(!cl1_valid_plan(&extended));

    memset(nonce,0,sizeof(nonce));
    assert(!cl1_cu3_hello(&p,nonce,hello,err,sizeof(err)));
    p.pids[0]=0;
    assert(!cl1_cu3_hello(&p,key,hello,err,sizeof(err)));
    p=scope();p.rx=0x7e9;
    assert(!cl1_cu3_hello(&p,key,hello,err,sizeof(err)));
    OPENSSL_cleanse(key,sizeof(key));
    OPENSSL_cleanse(expected,sizeof(expected));
    for(unsigned fragment:{1u,7u,64u,256u})stream_case(StreamCase::valid,fragment);
    for(auto variant:{StreamCase::bad_proof,StreamCase::wrong_scope,StreamCase::bad_crc,
                      StreamCase::trailing,StreamCase::truncated})stream_case(variant,7);
    puts("CU/3 native C++ mutual proof, scope, stream and original evidence: synthetic checks passed");
    return 0;
}
