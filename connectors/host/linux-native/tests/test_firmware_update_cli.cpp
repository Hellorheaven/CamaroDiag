#include "firmware_update_cli.hpp"
#include <cassert>
#include <string>

int main(){
    namespace cli=cd::firmware_usb::update_cli;
    assert(!cli::board_id("00000000000000000000000000000000"));
    assert(!cli::board_id("../publisher"));
    assert(!cli::board_id("ABCDEF0123456789abcdef0123456789"));
    const std::string board="0102030405060708090a0b0c0d0e0f10";
    assert(cli::board_id(board));
    const auto bytes=cli::parse_board(board);
    for(std::size_t i=0;i<bytes.size();++i)assert(bytes[i]==i+1);
    std::string binary="camarodiag-native",command="--update-connector-firmware",path="/dev/ttyACM0",id=board,isolated="--isolated";
    char* args[]{binary.data(),command.data(),path.data(),id.data(),isolated.data()};
    assert(cli::valid_args(5,args));
    assert(!cli::valid_args(4,args));
    path="/dev/ttyUSB0";args[2]=path.data();
    assert(!cli::valid_args(5,args));
    path="/dev/ttyACM0";args[2]=path.data();
    isolated="--wifi";args[4]=isolated.data();
    assert(!cli::valid_args(5,args));
    assert(!cli::trust_directory("first-owner").empty());
    assert(cli::trust_directory("first-owner")!=cli::trust_directory("second-owner"));
}
