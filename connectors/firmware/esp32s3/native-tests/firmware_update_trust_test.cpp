#include "../src/firmware_update_trust.h"
#include <cassert>
#include <vector>
using namespace cd::firmware_update;
struct Sig:PublisherSignature{
    unsigned calls{};
    bool valid=true;
    std::vector<std::uint8_t> seen;
    bool verify(const std::uint8_t* p,std::size_t n,const std::uint8_t*,std::size_t)override{
        ++calls;seen.assign(p,p+n);return valid;
    }
};
struct Ledger:NonceLedger{
    unsigned calls{};
    bool healthy=true,used=false;
    bool consume_once(const Nonce&)override{
        ++calls;if(!healthy||used)return false;used=true;return true;
    }
};
int main(){
    Manifest m{};m.board[0]=8;m.version=2;m.image_bytes=1025;m.digest[0]=1;m.nonce[0]=2;
    std::array<std::uint8_t,256> signature{};signature[0]=1;
    {
        Sig s;Ledger l;BoundManifestVerifier v(s,l,m.nonce);
        assert(!v.consume_nonce(m.nonce)&&l.calls==0);
        assert(v.verify(m,signature.data(),signature.size())&&s.calls==1);
        const auto canonical=wire::signing_bytes(m);
        assert(std::equal(s.seen.begin(),s.seen.end(),canonical.begin(),canonical.end()));
        assert(v.consume_nonce(m.nonce)&&l.calls==1);
        assert(!v.consume_nonce(m.nonce)&&!v.verify(m,signature.data(),signature.size())&&s.calls==1);
        BoundManifestVerifier replay(s,l,m.nonce);
        assert(replay.verify(m,signature.data(),signature.size())&&!replay.consume_nonce(m.nonce));
    }
    {
        Sig s;Ledger l;BoundManifestVerifier v(s,l,m.nonce);auto wrong=m;wrong.nonce[0]^=1;
        assert(!v.verify(wrong,signature.data(),signature.size())&&s.calls==0);
        assert(!v.verify(m,signature.data(),64)&&s.calls==0);
        s.valid=false;assert(!v.verify(m,signature.data(),signature.size())&&!v.consume_nonce(m.nonce)&&l.calls==0);
        s.valid=true;assert(v.verify(m,signature.data(),signature.size()));
        l.healthy=false;assert(!v.consume_nonce(m.nonce)&&l.calls==1);
        l.healthy=true;assert(!v.consume_nonce(m.nonce)&&!v.verify(m,signature.data(),signature.size()));
    }
    {
        Sig s;Ledger l;BoundManifestVerifier v(s,l,Nonce{});
        assert(!v.verify(m,signature.data(),signature.size())&&!v.consume_nonce(m.nonce));
    }
}
