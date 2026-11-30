#pragma once
#include "firmware_update_auth.h"
#include <esp_random.h>
#include <mbedtls/md.h>

namespace cd::firmware_update::auth {
class EspCrypto final:public Crypto{
public:
    bool mac(const Key& key,const std::uint8_t* p,std::size_t n,Tag& out)override{
        const auto* md=mbedtls_md_info_from_type(MBEDTLS_MD_SHA256);
        return md&&p&&n&&mbedtls_md_hmac(md,key.data(),key.size(),p,n,out.data())==0;
    }
    bool random(Nonce& out)override{
        esp_fill_random(out.data(),out.size());return nonzero(out);
    }
};
}
