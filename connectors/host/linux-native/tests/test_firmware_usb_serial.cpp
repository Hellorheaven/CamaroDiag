#include "firmware_rom_cli.hpp"
#include <cassert>
int main(){
    char prog[]="camarodiag-native",cmd[]="--probe-connector-rom",port[]="/dev/ttyACM0",isolated[]="--isolated",bad[]="/dev/ttyUSB0",help[]="--help";
    char* valid[]{prog,cmd,port,isolated};
    char* invalid[]{prog,cmd,bad,isolated};
    char* mixed[]{prog,cmd,port,help};
    assert(cd::firmware_usb::valid_rom_cli(4,valid));
    assert(!cd::firmware_usb::valid_rom_cli(3,valid));
    assert(!cd::firmware_usb::valid_rom_cli(4,invalid));
    assert(!cd::firmware_usb::valid_rom_cli(4,mixed));
    using cd::firmware_usb::native_esp_usb;
    assert(!native_esp_usb("/dev/ttyS0"));
    assert(!native_esp_usb("/dev/ttyUSB0"));
    assert(!native_esp_usb("/dev/ttyACM"));
    assert(!native_esp_usb("/tmp/ttyACM0"));
    assert(!native_esp_usb("/dev/ttyACM../../x"));
    bool refused=false;
    try{cd::firmware_usb::Serial s("/dev/ttyACM0",[]{return false;});}
    catch(const std::runtime_error&){refused=true;}
    assert(refused);
}
