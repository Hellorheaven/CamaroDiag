#include "cf1_transport.h"
#include "cf1_usb.h"
#include "j1979_cu1.hpp"
#include "native_evidence_io.hpp"
#include <algorithm>
#include <array>
#include <vector>
#include <thread>
#include <sys/socket.h>
#include <sys/time.h>
#include <unistd.h>
#include <stdlib.h>
#include <cerrno>
#include <pthread.h>

#include <assert.h>
#include <openssl/crypto.h>
#include <openssl/evp.h>
#include <openssl/hmac.h>
#include <stdint.h>
#include <stdio.h>
#include <string.h>

/* Synthetic mutual proof transcript, never connected to a real ECU.
 * These assertions must run only in the final protocol gate.
 */
static cf1_plan known_plan(void) {
    cf1_plan plan{};
    plan.tx = 0x7e0; plan.rx = 0x7e8; plan.budget_ms = 60000;
    memcpy(plan.vin, "2G1FA1E30D7654321", 18);
    plan.frame_count = 1; plan.frames[0] = 0;
    plan.pid_count = 1; plan.pids[0] = 0x0c;
    return plan;
}
static void sign_transcript(const uint8_t hello[140],
                            const uint8_t challenge[68], const uint8_t key[32],
                            uint8_t domain, uint8_t output[32]) {
    uint8_t text[169];
    unsigned count = 0;
    text[0] = domain;
    memcpy(text + 1, hello + 4, 136);
    memcpy(text + 137, challenge + 4, 32);
    assert(HMAC(EVP_sha256(), key, 32, text, sizeof(text), output, &count) != NULL);
    assert(count == 32);
    OPENSSL_cleanse(text, sizeof(text));
}
namespace {
using Bytes=std::vector<uint8_t>;
void push_record(Bytes& out,uint8_t kind,uint16_t seq,std::span<const uint8_t> body){
    const auto at=out.size();
    out.insert(out.end(),{'C','F',1,kind,uint8_t(seq),uint8_t(seq>>8),
        uint8_t(body.size()),uint8_t(body.size()>>8)});
    out.insert(out.end(),body.begin(),body.end());
    const auto crc=cf1_crc32(out.data()+at,out.size()-at);
    for(unsigned i=0;i<4;++i)out.push_back(uint8_t(crc>>(8*i)));
}
Bytes fixture(const cf1_plan& plan){
    Bytes bytes;
    std::array<uint8_t,CF1_PLAN_SIZE> profile{};
    assert(cf1_encode_profile(&plan,profile.data(),nullptr,0));
    push_record(bytes,1,0,profile);
    // Initial VIN mismatch is a complete, read-only stopped recipe.
    Bytes row{1,1,2,0,12,0,0,0,20,0,9,2,0x49,2,1};
    row.insert(row.end(),plan.vin,plan.vin+17);
    row.back()=row.back()=='1'?'2':'1';
    push_record(bytes,2,1,row);
    std::array<uint8_t,20> terminal{};
    terminal[0]=5;terminal[4]=1;terminal[8]=12;
    push_record(bytes,3,2,terminal);
    return bytes;
}
void read_exact(int fd,std::span<uint8_t> dest){
    while(!dest.empty()){
        const auto n=read(fd,dest.data(),dest.size());
        assert(n>0);dest=dest.subspan(static_cast<std::size_t>(n));
    }
}
void fragmented_write(int fd,std::span<const uint8_t> bytes){
    while(!bytes.empty()){
        const auto count=std::min<std::size_t>(bytes.size(),7);
        const auto n=send(fd,bytes.data(),count,MSG_NOSIGNAL);
        assert(n>0);bytes=bytes.subspan(static_cast<std::size_t>(n));
    }
}
enum class Variant { valid,bad_proof,trailing,bad_crc,wrong_scope };
void stream_case(Variant variant){
    const auto plan=known_plan();
    std::array<uint8_t,32> key{};
    for(std::size_t i=0;i<key.size();++i)key[i]=uint8_t(i+20);
    auto expected=fixture(plan);
    if(variant==Variant::trailing)expected.push_back(0x5a);
    if(variant==Variant::bad_crc){
        expected.resize(CF1_PLAN_SIZE+12);expected.back()^=1;
    }
    if(variant==Variant::wrong_scope){
        auto different=plan;different.budget_ms+=1000;
        expected=fixture(different);expected.resize(CF1_PLAN_SIZE+12);
    }
    if(variant==Variant::bad_proof)expected.clear();
    int pair[2]{-1,-1};
    assert(socketpair(AF_UNIX,SOCK_STREAM|SOCK_CLOEXEC,0,pair)==0);
    const timeval timeout{3,0};
    for(int fd:pair)assert(setsockopt(fd,SOL_SOCKET,SO_RCVTIMEO,&timeout,sizeof(timeout))==0);
    char path[]="/tmp/camarodiag-cu2-XXXXXX";
    const int output=mkstemp(path);
    assert(output>=0);
    std::thread peer([&]{
        std::array<uint8_t,CF1_CU2_HELLO_SIZE> hello{};
        read_exact(pair[1],hello);
        assert(!memcmp(hello.data(),"CU\x02\x01",4));
        std::array<uint8_t,CF1_PLAN_SIZE> approved{};
        assert(cf1_encode_profile(&plan,approved.data(),nullptr,0));
        assert(!memcmp(hello.data()+4,approved.data(),approved.size()));
        std::array<uint8_t,CF1_CU2_CHALLENGE_SIZE> challenge{};
        memcpy(challenge.data(),"CU\x02\x02",4);
        for(std::size_t i=0;i<32;++i)challenge[4+i]=uint8_t(100+i);
        sign_transcript(hello.data(),challenge.data(),key.data(),'F',challenge.data()+36);
        if(variant==Variant::bad_proof)challenge.back()^=1;
        fragmented_write(pair[1],challenge);
        if(variant!=Variant::bad_proof){
            std::array<uint8_t,CF1_CU2_PROOF_SIZE> proof{},wanted{};
            read_exact(pair[1],proof);
            memcpy(wanted.data(),"CU\x02\x03",4);
            sign_transcript(hello.data(),challenge.data(),key.data(),'f',wanted.data()+4);
            assert(proof==wanted);
            fragmented_write(pair[1],expected);
        }
        // No subsequent request, proof retry or fallback is allowed.
        uint8_t extra{};
        assert(read(pair[1],&extra,1)==0);
        close(pair[1]);
    });
    cf1_usb_capture_result result{};
    result.capture_file_created=true;
    char error[256]{};
    const int status=cd::cu2::record_stream(pair[0],output,plan,key.data(),result,error,sizeof(error));
    assert(close(pair[0])==0);
    peer.join();
    assert(close(output)==0);
    const bool success=variant==Variant::valid;
    const bool authenticated=variant!=Variant::bad_proof;
    assert((status==0)==success);
    assert(result.authenticated==authenticated&&result.client_proof_sent==authenticated);
    assert(result.terminal_received==(success||variant==Variant::trailing));
    assert(result.raw_bytes_received==expected.size());
    assert(!result.operator_cancelled);
    cd::evidenceio::Snapshot snapshot{};
    assert(cd::evidenceio::read_snapshot(path,CF1_MAX_BYTES,snapshot,true));
    assert(snapshot.length==expected.size());
    assert(expected.empty()||memcmp(snapshot.bytes.get(),expected.data(),expected.size())==0);
    assert(!strcmp(result.capture_sha256,snapshot.digest));
    if(!success)assert(error[0]);
    assert(unlink(path)==0);
}

enum class Cu1Case { valid,valid_extended,bad_proof,wrong_scope,trailing,truncated,disconnect_with_tail,cancelled,unsolicited,bad_crc,auth_timeout,partial_challenge,bad_terminal,bad_recipe };
void cj_record(Bytes& out,unsigned kind,unsigned seq,const Bytes& body){
    const auto at=out.size();
    out.insert(out.end(),{'C','J',1,uint8_t(kind),uint8_t(seq),uint8_t(seq>>8),
        uint8_t(body.size()),uint8_t(body.size()>>8)});
    out.insert(out.end(),body.begin(),body.end());
    const auto crc=cf1_crc32(out.data()+at,out.size()-at);
    for(unsigned i=0;i<4;++i)out.push_back(uint8_t(crc>>(8*i)));
}
Bytes cj_initial_unverified(cd::cj1::Profile profile){
    const auto p=cd::cj1::encode_profile(profile);
    Bytes bytes;
    cj_record(bytes,1,0,Bytes(p.begin(),p.end()));
    cj_record(bytes,2,1,{4,2,100,0,0,0,0,0,1,0});
    Bytes terminal(22,0);terminal[0]=2;terminal[2]=1;terminal[18]=1;
    cj_record(bytes,3,2,terminal);
    return bytes;
}
void sign_cu1(const cd::cu1::Hello& hello,const cd::cu1::Challenge& challenge,
              const cd::cu1::Nonce& key,uint8_t domain,uint8_t* output){
    std::array<uint8_t,78> transcript{};transcript[0]=domain;
    std::copy(hello.begin()+4,hello.end(),transcript.begin()+1);
    std::copy_n(challenge.begin()+4,32,transcript.begin()+46);
    unsigned n=0;
    assert(HMAC(EVP_sha256(),key.data(),key.size(),transcript.data(),transcript.size(),output,&n)&&n==32);
}
void cu1_stream_case(Cu1Case variant){
    const cd::cj1::Profile profile=variant==Cu1Case::valid_extended?
        cd::cj1::Profile{0x18da10f1,0x18daf110,10000,true}:cd::cj1::Profile{0x7e0,0x7e8,10000,false};
    const bool success=variant==Cu1Case::valid||variant==Cu1Case::valid_extended;
    cd::cu1::Nonce key{},nonce{};nonce.fill('H');
    for(unsigned i=0;i<key.size();++i)key[i]=uint8_t(i);
    const auto complete=cj_initial_unverified(profile);
    auto expected=complete;
    if(variant==Cu1Case::wrong_scope){
        auto other=profile;other.tx=0x7e1;other.rx=0x7e9;
        expected=cj_initial_unverified(other);expected.resize(25);
    }
    if(variant==Cu1Case::bad_crc){expected.resize(25);expected.back()^=1;}
    if(variant==Cu1Case::trailing)expected.push_back('X');
    if(variant==Cu1Case::truncated)expected.pop_back();
    if(variant==Cu1Case::disconnect_with_tail)expected.resize(31);
    if(variant==Cu1Case::bad_terminal||variant==Cu1Case::bad_recipe){
        // Recompute CRCs so framing alone cannot reject these fixtures.
        expected.resize(25);
        cj_record(expected,2,1,{4,2,100,0,0,0,0,0,1,
            uint8_t(variant==Cu1Case::bad_recipe?0x0c:0)});
        Bytes terminal(22,0);terminal[0]=2;terminal[2]=1;terminal[18]=1;
        if(variant==Cu1Case::bad_terminal)terminal[2]=2;
        cj_record(expected,3,2,terminal);
    }
    if(variant==Cu1Case::cancelled)expected.resize(7);
    if(variant==Cu1Case::bad_proof||variant==Cu1Case::unsolicited||variant==Cu1Case::auth_timeout||
        variant==Cu1Case::partial_challenge)expected.clear();
    int pair[2]{-1,-1};
    assert(socketpair(AF_UNIX,SOCK_STREAM|SOCK_CLOEXEC,0,pair)==0);
    const timeval timeout{8,0};
    for(int fd:pair)assert(setsockopt(fd,SOL_SOCKET,SO_RCVTIMEO,&timeout,sizeof(timeout))==0);
    char path[]="/tmp/camarodiag-cu1-XXXXXX";
    const int output=mkstemp(path);assert(output>=0);
    const bool authenticated=variant!=Cu1Case::bad_proof&&variant!=Cu1Case::auth_timeout&&variant!=Cu1Case::partial_challenge;
    const bool sends_proof=authenticated&&variant!=Cu1Case::unsolicited;
    struct sigaction action{},previous{};
    action.sa_handler=[](int){cf1_usb_request_cancel();};sigemptyset(&action.sa_mask);
    assert(sigaction(SIGUSR1,&action,&previous)==0);
    const auto host=pthread_self();
    std::thread peer([&]{
        cd::cu1::Hello hello{},wanted{};
        read_exact(pair[1],hello);
        assert(cd::cu1::hello(profile,nonce,wanted)&&hello==wanted);
        if(variant==Cu1Case::auth_timeout){
            uint8_t extra{};assert(read(pair[1],&extra,1)==0);close(pair[1]);return;
        }
        cd::cu1::Challenge challenge{};
        memcpy(challenge.data(),"CU\x01\x02",4);
        std::fill_n(challenge.begin()+4,32,'D');
        sign_cu1(hello,challenge,key,'S',challenge.data()+36);
        if(variant==Cu1Case::partial_challenge){
            fragmented_write(pair[1],std::span(challenge).first(43));
            close(pair[1]);return;
        }
        if(variant==Cu1Case::bad_proof)challenge.back()^=1;
        if(variant==Cu1Case::unsolicited){
            Bytes packet(challenge.begin(),challenge.end());packet.push_back('X');
            fragmented_write(pair[1],packet);
        }else fragmented_write(pair[1],challenge);
        if(sends_proof){
            cd::cu1::Proof proof{},wanted_proof{};
            read_exact(pair[1],proof);
            memcpy(wanted_proof.data(),"CU\x01\x03",4);
            sign_cu1(hello,challenge,key,'C',wanted_proof.data()+4);
            assert(proof==wanted_proof);
            fragmented_write(pair[1],expected);
            if(variant==Cu1Case::disconnect_with_tail){close(pair[1]);return;}
            if(variant==Cu1Case::truncated||variant==Cu1Case::cancelled){
                // Cancellation after the seven original bytes are durably handed
                // to the file descriptor, not after an arbitrary sleep.
                for(unsigned attempt=0;attempt<500;++attempt){
                    if(lseek(output,0,SEEK_CUR)==static_cast<off_t>(expected.size()))break;
                    usleep(1000);
                }
                assert(lseek(output,0,SEEK_CUR)==static_cast<off_t>(expected.size()));
                if(variant==Cu1Case::truncated){close(pair[1]);return;}
                assert(pthread_kill(host,SIGUSR1)==0);
            }
        }
        uint8_t extra{};
        const auto n=read(pair[1],&extra,1);
        // Unsolicited bytes remain unread, so close can signal ECONNRESET.
        assert(n==0||(variant==Cu1Case::unsolicited&&n<0&&errno==ECONNRESET));
        close(pair[1]);
    });
    cf1_usb_capture_result result{};result.capture_file_created=true;char error[256]{};
    const int status=cd::cu1::record_stream(pair[0],output,profile,key,nonce,result,error,sizeof(error));
    assert(close(pair[0])==0);peer.join();assert(close(output)==0);
    assert(sigaction(SIGUSR1,&previous,nullptr)==0);
    assert((status==0)==success);
    assert(result.authenticated==authenticated);
    assert(result.client_proof_sent==sends_proof);
    assert(result.terminal_received==(success||variant==Cu1Case::trailing||
        variant==Cu1Case::bad_terminal||variant==Cu1Case::bad_recipe));
    assert(result.operator_cancelled==(variant==Cu1Case::cancelled));
    cd::evidenceio::Snapshot snapshot{};
    assert(cd::evidenceio::read_snapshot(path,cd::cj1::max_capture,snapshot,true));
    assert(snapshot.length==expected.size()&&result.raw_bytes_received==expected.size());
    assert(expected.empty()||memcmp(snapshot.bytes.get(),expected.data(),expected.size())==0);
    assert(!strcmp(snapshot.digest,result.capture_sha256));
    if(success){
        const auto parsed=cd::cj1::inspect({snapshot.bytes.get(),snapshot.length});
        assert(parsed.integrity_verified&&parsed.profile==profile&&parsed.end==2&&parsed.steps.size()==1);
    }else assert(error[0]);
    assert(unlink(path)==0);
}
}
int main(void) {
    cf1_plan plan = known_plan();
    assert(cf1_valid_plan(&plan));
    uint8_t nonce[32], key[32], challenge[68] = {0};
    for (size_t i = 0; i < 32; ++i) { nonce[i] = (uint8_t)(i + 1); key[i] = (uint8_t)(i + 20); }
    uint8_t hello[140] = {0}, proof[36] = {0};
    char error[200] = {0};
    assert(cf1_cu2_hello(&plan, nonce, hello, error, sizeof(error)));
    assert(!memcmp(hello, "CU\x02\x01", 4));
    assert(hello[17] == '2'); /* 4 + 13 */
    assert(hello[34] == 1 && hello[35] == 0);
    assert(hello[43] == 1 && hello[44] == 0x0c);
    assert(!memcmp(hello + 108, nonce, 32));
    memcpy(challenge, "CU\x02\x02", 4);
    for (size_t i = 0; i < 32; ++i) challenge[4+i] = (uint8_t)(255-i);
    sign_transcript(hello, challenge, key, 'F', challenge + 36);
    assert(cf1_cu2_proof(hello, challenge, key, proof, error, sizeof(error)));
    assert(!memcmp(proof, "CU\x02\x03", 4));
    uint8_t expected[32] = {0};
    sign_transcript(hello, challenge, key, 'f', expected);
    assert(CRYPTO_memcmp(expected, proof + 4, 32) == 0);
    uint8_t altered[68] = {0};
    memcpy(altered, challenge, 68); altered[67] ^= 1;
    memset(proof, 0xa5, sizeof(proof));
    assert(!cf1_cu2_proof(hello, altered, key, proof, error, sizeof(error)));
    for (size_t i = 0; i < sizeof(proof); ++i) assert(proof[i] == 0xa5);
    nonce[0] ^= 1;
    assert(!cf1_cu2_proof(hello, altered, key, proof, error, sizeof(error)));
    /* Valid HMAC is insufficient when the CU/2 approved scope has changed. */
    uint8_t forged_hello[140], forged_challenge[68];
    memcpy(forged_hello, hello, sizeof(forged_hello));
    memcpy(forged_challenge, challenge, sizeof(forged_challenge));
    forged_hello[17] = 'Q'; /* Forbidden VIN character in the approved plan. */
    sign_transcript(forged_hello, forged_challenge, key, 'F', forged_challenge + 36);
    assert(!cf1_cu2_proof(forged_hello, forged_challenge, key, proof,
                          error, sizeof(error)));
    memset(nonce, 0, sizeof(nonce));
    assert(!cf1_cu2_hello(&plan, nonce, hello, error, sizeof(error)));
    plan.pids[0] = 0; assert(!cf1_cu2_hello(&plan, key, hello, error, sizeof(error)));
    plan = known_plan(); plan.rx = 0x7e9;
    assert(!cf1_cu2_hello(&plan, key, hello, error, sizeof(error)));
    OPENSSL_cleanse(key, sizeof(key));
    OPENSSL_cleanse(expected, sizeof(expected));
    for(auto variant:{Variant::valid,Variant::bad_proof,Variant::trailing,Variant::bad_crc,Variant::wrong_scope})
        stream_case(variant);
    for(auto variant:{Cu1Case::valid,Cu1Case::valid_extended,Cu1Case::bad_proof,Cu1Case::wrong_scope,Cu1Case::trailing,Cu1Case::truncated,
        Cu1Case::disconnect_with_tail,Cu1Case::unsolicited,Cu1Case::bad_crc,Cu1Case::auth_timeout,
        Cu1Case::partial_challenge,Cu1Case::bad_terminal,Cu1Case::bad_recipe,Cu1Case::cancelled})cu1_stream_case(variant);
    puts("CU/1 and CU/2 native C++ authenticated stream assertions passed (synthetic only)");
    return 0;
}
