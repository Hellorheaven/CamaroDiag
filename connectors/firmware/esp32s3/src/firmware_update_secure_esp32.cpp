#include "firmware_update_secure_esp32.h"
namespace cd::firmware_update {
Esp32SecureUpdate::Esp32SecureUpdate(PhysicalUpdateUsb& usb,const auth::Key& credential,
    const std::uint8_t* der,std::size_t size,const Digest& pin,const Identity& installed,std::uint32_t now):
    publisher_(der,size,pin),medium_(installed,usb),
    session_(usb,crypto_,credential,publisher_,ledger_,medium_,now){
    if(!publisher_.ready())session_.disconnect();
}
SecureUsbUpdateSession::State Esp32SecureUpdate::poll(std::uint32_t now){return session_.poll(now);}
void Esp32SecureUpdate::disconnect(){session_.disconnect();}
}
