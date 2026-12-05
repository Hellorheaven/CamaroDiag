#pragma once
#include "firmware_usb_serial.hpp"
#include "linux_debug_catalog.hpp"
#include <cstdio>

namespace cd::firmware_usb {
inline bool valid_rom_cli(int argc,char** argv){
    if(argc!=4||std::string_view(argv[1])!="--probe-connector-rom"||std::string_view(argv[3])!="--isolated")return false;
    const std::string_view path(argv[2]),prefix="/dev/ttyACM";
    if(!path.starts_with(prefix)||path.size()<=prefix.size()||path.size()>prefix.size()+4)return false;
    return std::all_of(path.begin()+static_cast<std::ptrdiff_t>(prefix.size()),path.end(),[](char c){return c>='0'&&c<='9';});
}
inline int rom_cli(int argc,char** argv){
    if(!valid_rom_cli(argc,argv)){
        std::fputs("Use --probe-connector-rom /dev/ttyACM0 --isolated; no mixed options.\n",stderr);return 2;
    }
    try{
        // Read-only inspection: fresh existing Firebase owner sign-in. The
        // transport remains restricted to the exact native USB character device.
        cd::debug::verify_owner_interactively();
        const auto expiry=std::chrono::steady_clock::now()+std::chrono::seconds(15);
        const auto current=[&]{return std::chrono::steady_clock::now()<expiry;};
        const auto info=probe(argv[2],current);
        if(!current())throw std::runtime_error("Owner inspection expired");
        std::printf("{\"status\":\"rom_detected\",\"chip_id\":%u,\"eco_version\":%u,\"security_flags\":%u,"
            "\"flash_crypt_count\":%u,\"blank_verified\":false,\"authenticated\":false,\"first_install_authorized\":false}\n",
            static_cast<unsigned>(info.chip_id),static_cast<unsigned>(info.eco_version),
            static_cast<unsigned>(info.flags),static_cast<unsigned>(info.flash_crypt_count));
        return 0;
    }catch(const std::exception&){
        std::fputs("Owner sign-in or native ROM inspection failed.\n",stderr);return 2;
    }
}
}
