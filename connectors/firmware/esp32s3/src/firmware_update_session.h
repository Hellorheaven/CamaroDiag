#pragma once
#include <array>
#include <cstddef>
#include <cstdint>
#include <cstring>

namespace cd::firmware_update {
constexpr std::size_t block_bytes=1024;
constexpr std::uint32_t max_image_bytes=16u*1024u*1024u;
using Digest=std::array<std::uint8_t,32>;
using Nonce=std::array<std::uint8_t,32>;
using Board=std::array<std::uint8_t,16>;
enum class Route:std::uint8_t { unknown, usb, bluetooth, wifi, vehicle };
enum class Phase:std::uint8_t { idle, receiving, staged, awaiting_reboot, complete, recovery_required, rejected };
enum class Result:std::uint8_t {
    ok, duplicate, invalid_state, wrong_route, authentication, manifest, target,
    rollback, recovery, storage, sequence, length, digest, reboot_identity
};
struct Manifest {
    Board board{};
    std::uint32_t version{};
    std::uint32_t image_bytes{};
    Digest digest{};
    Nonce nonce{};
};
struct Identity {
    Board board{};
    std::uint32_t version{};
    Digest running_digest{};
    std::uint32_t inactive_capacity{};
    bool recovery_available{};
};
struct Admission {
    Route route{Route::unknown};
    bool exclusive{};
    bool authenticated{};
    bool isolated_from_vehicle{};
};
struct Reply {
    Result result{Result::invalid_state};
    Phase phase{Phase::idle};
    std::uint32_t next_sequence{};
    std::uint32_t accepted_bytes{};
};
template<std::size_t N> inline bool nonzero(const std::array<std::uint8_t,N>& a) {
    std::uint8_t value=0;for(auto b:a)value|=b;return value!=0;
}
template<std::size_t N> inline bool equal(const std::array<std::uint8_t,N>& a,const std::array<std::uint8_t,N>& b) {
    std::uint8_t value=0;for(std::size_t i=0;i<N;++i)value|=a[i]^b[i];return value==0;
}
// Implementations MUST verify exact canonical signed manifest bytes against a pinned
// publisher key, bind the session nonce to a verified exclusive USB peer, and
// durably consume it before opening a physical write. No default allow method.
class Verifier {
public:
    virtual ~Verifier()=default;
    virtual bool verify(const Manifest&,const std::uint8_t* signature,std::size_t size)=0;
    virtual bool consume_nonce(const Nonce&)=0;
};
// Target-specific implementation: begin() must stage an INACTIVE partition only;
// append() must not acknowledge until exact bytes are accepted. verify() must
// independently read back image integrity, not merely trust the received hash.
// activate() must preserve an authenticated fallback and must not reboot.
class Medium {
public:
    virtual ~Medium()=default;
    virtual Identity identity()=0;
    virtual bool begin(std::uint32_t size)=0;
    virtual bool append(std::uint32_t offset,const std::uint8_t*,std::size_t)=0;
    virtual bool verify(std::uint32_t size,const Digest&)=0;
    virtual bool activate(const Manifest&)=0;
    virtual void abort()=0;
};
class Session {
    Verifier& verifier_;
    Medium& medium_;
    Phase phase_{Phase::idle};
    Manifest manifest_{};
    std::array<std::uint8_t,block_bytes> last_{};
    std::size_t last_size_{};
    std::uint32_t accepted_{},sequence_{};
    bool opened_{};
    Reply reply(Result r)const{return {r,phase_,sequence_,accepted_};}
    Reply reject(Result r){phase_=Phase::rejected;return reply(r);}
    Reply fail(Result r){
        if(opened_){medium_.abort();opened_=false;}
        phase_=Phase::recovery_required;return reply(r);
    }
    bool authorized(const Admission& a)const{return a.route==Route::usb&&a.exclusive&&a.authenticated&&a.isolated_from_vehicle;}
public:
    Session(Verifier& v,Medium& m):verifier_(v),medium_(m){}
    Session(const Session&)=delete;
    Session& operator=(const Session&)=delete;
    ~Session(){if(opened_)medium_.abort();}
    Phase phase()const{return phase_;}
    Reply begin(const Admission& a,const Manifest& m,const std::uint8_t* sig,std::size_t sig_size){
        if(phase_!=Phase::idle)return reply(Result::invalid_state);
        if(a.route!=Route::usb)return reject(Result::wrong_route);
        if(!authorized(a))return reject(Result::authentication);
        if(!sig||sig_size<64||sig_size>512||!nonzero(m.board)||!m.version||!m.image_bytes||
           m.image_bytes>max_image_bytes||!nonzero(m.digest)||!nonzero(m.nonce))return reject(Result::manifest);
        if(!verifier_.verify(m,sig,sig_size))return reject(Result::authentication);
        const auto id=medium_.identity();
        if(!equal(id.board,m.board)||m.image_bytes>id.inactive_capacity)return reject(Result::target);
        if(m.version<=id.version)return reject(Result::rollback);
        if(!id.recovery_available)return reject(Result::recovery);
        if(!verifier_.consume_nonce(m.nonce))return reject(Result::authentication);
        manifest_=m;
        if(!medium_.begin(m.image_bytes)){medium_.abort();phase_=Phase::recovery_required;return reply(Result::storage);}
        opened_=true;phase_=Phase::receiving;return reply(Result::ok);
    }
    Reply block(const Admission& a,std::uint32_t seq,std::uint32_t offset,const std::uint8_t* bytes,std::size_t n){
        if(phase_!=Phase::receiving)return reply(Result::invalid_state);
        if(!authorized(a))return fail(Result::authentication);
        if(!bytes||!n||n>block_bytes)return fail(Result::length);
        // ACK lost: only byte-identical immediate previous block is idempotent.
        if(sequence_&&seq==sequence_-1){
            if(n!=last_size_||offset!=accepted_-last_size_||std::memcmp(bytes,last_.data(),n)!=0)
                return fail(Result::sequence);
            return reply(Result::duplicate);
        }
        if(seq!=sequence_||offset!=accepted_)return fail(Result::sequence);
        if(n>manifest_.image_bytes-accepted_||
           n!=(manifest_.image_bytes-accepted_>block_bytes?block_bytes:manifest_.image_bytes-accepted_))
            return fail(Result::length);
        if(!medium_.append(offset,bytes,n))return fail(Result::storage);
        std::memcpy(last_.data(),bytes,n);last_size_=n;
        accepted_+=static_cast<std::uint32_t>(n);++sequence_;
        return reply(Result::ok);
    }
    Reply finalize(const Admission& a){
        if(phase_!=Phase::receiving)return reply(Result::invalid_state);
        if(!authorized(a))return fail(Result::authentication);
        if(accepted_!=manifest_.image_bytes)return fail(Result::length);
        if(!medium_.verify(manifest_.image_bytes,manifest_.digest))return fail(Result::digest);
        phase_=Phase::staged;return reply(Result::ok);
    }
    Reply activate(const Admission& a){
        if(phase_!=Phase::staged)return reply(Result::invalid_state);
        if(!authorized(a))return fail(Result::authentication);
        if(!medium_.activate(manifest_))return fail(Result::storage);
        opened_=false;phase_=Phase::awaiting_reboot;return reply(Result::ok);
    }
    // Host must supply a fresh authenticated USB identity from the rebooted board.
    // A pre-reboot identity, a missing board, or a fallback image cannot pass.
    Reply confirm_reboot(const Admission& a,const Identity& fresh){
        if(phase_!=Phase::awaiting_reboot)return reply(Result::invalid_state);
        if(!authorized(a)||!equal(fresh.board,manifest_.board)||fresh.version!=manifest_.version||
           !equal(fresh.running_digest,manifest_.digest)){
            phase_=Phase::recovery_required;return reply(Result::reboot_identity);
        }
        phase_=Phase::complete;return reply(Result::ok);
    }
    Reply disconnect(){
        if(phase_==Phase::receiving||phase_==Phase::staged)return fail(Result::recovery);
        // After activation the host must reconnect and verify or explicitly recover.
        return reply(phase_==Phase::awaiting_reboot?Result::reboot_identity:Result::ok);
    }
};
}
