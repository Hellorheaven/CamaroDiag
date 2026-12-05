#include "firmware_update_esp32_trust.h"
#include <mbedtls/md.h>
#include <mbedtls/rsa.h>
#include <nvs.h>
#include <mutex>

namespace cd::firmware_update {
namespace {
bool sha256(const std::uint8_t* bytes,std::size_t size,Digest& out){
    const auto* info=mbedtls_md_info_from_type(MBEDTLS_MD_SHA256);
    return info&&bytes&&size&&mbedtls_md(info,bytes,size,out.data())==0;
}
// The firmware permits a single exclusive USB writer. Serialize ledger
// access as a second line of defense against concurrent sessions.
std::mutex ledger_lock;
struct NvsHandle{
    nvs_handle_t handle{};
    bool opened{};
    ~NvsHandle(){if(opened)nvs_close(handle);}
};
}
Esp32PublisherSignature::Esp32PublisherSignature(const std::uint8_t* der,std::size_t size,const Digest& pinned){
    mbedtls_pk_init(&key_);
    Digest actual{};
    if(!der||!size||size>2048||!nonzero(pinned)||!sha256(der,size,actual)||!equal(actual,pinned))return;
    if(mbedtls_pk_parse_public_key(&key_,der,size)!=0||mbedtls_pk_get_type(&key_)!=MBEDTLS_PK_RSA)return;
    const auto bits=mbedtls_pk_get_bitlen(&key_);
    if(bits<2048||bits>4096)return;
    mbedtls_rsa_set_padding(mbedtls_pk_rsa(key_),MBEDTLS_RSA_PKCS_V15,MBEDTLS_MD_SHA256);
    ready_=true;
}
Esp32PublisherSignature::~Esp32PublisherSignature(){mbedtls_pk_free(&key_);}
bool Esp32PublisherSignature::verify(const std::uint8_t* message,std::size_t message_size,
    const std::uint8_t* signature,std::size_t signature_size){
    if(!ready_||!message||message_size!=96||!signature||signature_size!=mbedtls_pk_get_len(&key_))return false;
    Digest digest{};
    return sha256(message,message_size,digest)&&mbedtls_pk_verify(&key_,MBEDTLS_MD_SHA256,
        digest.data(),digest.size(),signature,signature_size)==0;
}
bool Esp32NonceLedger::consume_once(const Nonce& nonce){
    if(!nonzero(nonce))return false;
    std::lock_guard<std::mutex> lock(ledger_lock);
    NvsHandle h;
    // NVS initialization/provisioning is owned by the device lifecycle. Do
    // not erase or reinitialize NVS if security metadata cannot be read.
    if(nvs_open("cdu_nonce",NVS_READWRITE,&h.handle)!=ESP_OK)return false;
    h.opened=true;
    Nonce previous{};std::size_t size=previous.size();
    const auto status=nvs_get_blob(h.handle,"used",previous.data(),&size);
    if(status==ESP_OK){
        if(size!=previous.size()||!nonzero(previous)||equal(previous,nonce))return false;
    }else if(status!=ESP_ERR_NVS_NOT_FOUND)return false;
    if(nvs_set_blob(h.handle,"used",nonce.data(),nonce.size())!=ESP_OK||
       nvs_commit(h.handle)!=ESP_OK)return false;
    // Read back the persisted value before admitting flash. The session
    // challenge must also be independently fresh and bound to this peer.
    Nonce actual{};size=actual.size();
    return nvs_get_blob(h.handle,"used",actual.data(),&size)==ESP_OK&&size==actual.size()&&equal(actual,nonce);
}
}
