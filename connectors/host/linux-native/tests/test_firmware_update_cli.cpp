#include "firmware_update_cli.hpp"
#include <cassert>
int main(){
    namespace cli=cd::firmware_usb::update_cli;
    std::string binary="camarodiag-native",command="--update-connector-firmware",port="/dev/ttyACM0",image="firmware.bin",sidecar="firmware.bin.sha256",isolated="--isolated";
    char* args[]{binary.data(),command.data(),port.data(),image.data(),sidecar.data(),isolated.data()};
    assert(cli::valid_args(6,args));
    assert(!cli::valid_args(5,args));
    std::string official="--official";
    char* automatic[]{binary.data(),command.data(),port.data(),official.data(),isolated.data()};
    assert(cli::valid_args(5,automatic));
    assert(!cli::valid_args(4,automatic));
    std::string wrongPort="/dev/ttyUSB0";automatic[2]=wrongPort.data();
    assert(!cli::valid_args(5,automatic));
    port="/dev/ttyUSB0";args[2]=port.data();assert(!cli::valid_args(6,args));
    port="/dev/ttyACM0";args[2]=port.data();
    isolated="--wifi";args[5]=isolated.data();assert(!cli::valid_args(6,args));
    const std::string hex(64,'a');
    const auto hash=cli::checksum(hex+"  firmware.bin\n","firmware.bin");
    for(auto b:hash)assert(b==0xaa);
    for(const auto& bad:{hex+"  other.bin\n",hex+"  firmware.bin\nextra",std::string("invalid")}){
        bool rejected=false;
        try{(void)cli::checksum(bad,"firmware.bin");}catch(const std::exception&){rejected=true;}
        assert(rejected);
    }
}
