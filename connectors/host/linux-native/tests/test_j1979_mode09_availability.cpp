// Executed at SAE J1979's final validation gate only.
#include "j1979_mode09_availability.hpp"
#include <cassert>
#include <cstring>
#include <cstdlib>
#include <filesystem>
#include <fstream>
#include <iterator>
#include <string>
#include <stdexcept>
#include <unistd.h>
#include <vector>

int main() {
    using namespace cd::j1979::mode09;
    Page available{};
    assert(decode("0920","492080000001",available));
    assert(available.base==0x20&&available.next);
    assert((available.types==std::vector<std::uint8_t>{0x21,0x40}));
    assert(available.request_hex=="0920"&&available.response_hex=="492080000001");
    assert(decode("0900","490080100001",available));
    assert((available.types==std::vector<std::uint8_t>{1,12,32}));
    assert(available.next);
    assert(decode("09e0","49e080000000",available));
    assert(available.base==0xE0&&!available.next&&available.types.size()==1);
    assert(available.types[0]==0xE1);
    assert(!decode("09E0","49E000000001",available)); // overflow past FF
    assert(available.types.empty()); // rejection must not leak partial state
    assert(!decode("0920","490080000001",available)); // wrong echo
    assert(!decode("0921","492180000001",available)); // unaligned
    assert(!decode("092","492080000001",available)); // truncated request
    assert(!decode("0920","49208000000G",available)); // non-hex
    assert(!decode("0920","7F0912000000",available)); // NRC is not a bitmap
    assert(decode("0900","490000000000",available));
    assert(!available.next&&available.types.empty());
    assert(report(available).find("\"physical_vehicle_verified\":false")!=std::string::npos);
    for(unsigned fault=0;fault<6;++fault){
        Page altered=available;
        switch(fault){
        case 0:altered.base=32;break;
        case 1:altered.types.push_back(1);break;
        case 2:altered.next=true;break;
        case 3:altered.request_hex="0900\\\"";break;
        case 4:altered.response_hex="490000000001";break;
        case 5:altered.response_hex="49000000000a";break;
        }
        bool rejected=false;
        try{(void)report(altered);}catch(const std::invalid_argument&){rejected=true;}
        assert(rejected);
    }
    assert(decode("09e0","49e000000002",available));
    assert(available.types==std::vector<std::uint8_t>{255}&&!available.next);
    assert(report(available).find("\"info_types\":[255]")!=std::string::npos);

    char dir[]="/tmp/camarodiag-j1979-mode09-XXXXXX";
    assert(mkdtemp(dir)!=nullptr);
    const auto output=(std::filesystem::path(dir)/"availability.json").string();
    char program[]="camarodiag-native";
    char command[]="--inspect-j1979-mode09-availability";
    char request[]="0920";
    char response[]="492080000001";
    std::vector<char> destination(output.begin(),output.end());
    destination.push_back(0);
    char* args[]={program,command,request,response,destination.data()};
    assert(inspect_offline(5,args)==0);
    std::ifstream input(output,std::ios::binary);
    const std::string contents((std::istreambuf_iterator<char>(input)),
                               std::istreambuf_iterator<char>());
    assert(contents.find("\"base_info_type\":32")!=std::string::npos);
    assert(contents.find("\"info_types\":[33,64]")!=std::string::npos);
    assert(contents.find("\"ecu_identity_verified\":false")!=std::string::npos);
    assert(inspect_offline(5,args)==2); // never overwrite evidence
    response[2]='0';
    assert(inspect_offline(5,args)==2);
    assert(std::filesystem::remove(output));
    assert(std::filesystem::remove(dir));
    return 0;
}
