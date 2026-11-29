#include "firmware_usb_serial.hpp"
#include <cassert>
int main(){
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
