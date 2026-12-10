#pragma once
#include "esp32_first_install_rom.hpp"
#include "firmware_update_cli.hpp"
#include "linux_debug_catalog.hpp"
#include <filesystem>
#include <iostream>

namespace cd::firmware_usb::first_install_cli {
namespace first=cd::esp32_first_install;
namespace fi=cd::firmware_integrity;
inline constexpr std::string_view command="--first-install-connector-firmware";
inline std::vector<first::IntegrityImage> load(const std::filesystem::path& directory){
    const std::array<const char*,4> names{"bootloader.bin","partitions.bin","boot_app0.bin","firmware.bin"};
    const std::array<std::uint32_t,4> offsets{0,0x8000,0xe000,0x10000};
    const std::array<std::size_t,4> limits{0x8000,0x1000,0x2000,fi::max_image_bytes};
    std::vector<first::IntegrityImage> images;
    for(std::size_t i=0;i<names.size();++i){
        cd::evidenceio::Snapshot binary,sidecar;
        const auto path=directory/names[i],hash=directory/(std::string(names[i])+".sha256");
        fi::host::require(cd::evidenceio::read_snapshot(path.c_str(),limits[i],binary)&&binary.length&&
            cd::evidenceio::read_snapshot(hash.c_str(),4096,sidecar),"Missing firmware component or checksum");
        auto digest=update_cli::checksum({reinterpret_cast<const char*>(sidecar.bytes.get()),sidecar.length},names[i]);
        images.push_back({{offsets[i],{binary.bytes.get(),binary.bytes.get()+binary.length}},digest});
    }
    return images;
}
inline std::uint32_t image_capacity(const std::vector<first::IntegrityImage>& images){
    fi::host::require(images.size()==4&&images[0].segment.data.size()>=24,"Missing bootloader header");
    const auto code=images[0].segment.data[3]>>4;
    fi::host::require(code>=2&&code<=4,"Unsupported CamaroDiag Connector flash image size");
    return 1u<<(20+code);
}
inline bool valid_args(int argc,char** argv){
    if(argc!=5||std::string_view(argv[1])!=command||std::string_view(argv[4])!="--isolated")return false;
    const std::string_view path(argv[2]),prefix="/dev/ttyACM";
    return path.starts_with(prefix)&&path.size()>prefix.size()&&path.size()<=prefix.size()+4&&
        std::all_of(path.begin()+static_cast<std::ptrdiff_t>(prefix.size()),path.end(),[](char c){return c>='0'&&c<='9';})&&
        argv[3][0]!='\0';
}
inline int run(int argc,char** argv){
    if(!valid_args(argc,argv)){
        std::cerr<<"Use --first-install-connector-firmware /dev/ttyACM0 COMPONENT_DIRECTORY --isolated\n"
            <<"Directory: bootloader.bin, partitions.bin, boot_app0.bin, firmware.bin and each .sha256 file.\n";
        return 2;
    }
    try{
        auto images=load(argv[3]);const auto capacity=image_capacity(images);
        auto owner=cd::debug::firmware_owner_interactively();
        fi::host::require(native_esp_usb(argv[2]),"Native Espressif USB required");
        const auto current=[&]{return owner.current();};
        const auto confirm=[&]{
            std::cout<<"Blank CamaroDiag Connector, disconnected from vehicle, USB-C only. Type INSTALL to continue: "<<std::flush;
            std::string answer;return static_cast<bool>(std::getline(std::cin,answer))&&answer=="INSTALL"&&owner.check();
        };
        Serial link(argv[2],current);
        first::install_integrity(link,capacity,images,current,confirm,
            [](std::uint32_t done,std::uint32_t total){std::cout<<"\r"<<done<<" / "<<total<<std::flush;});
        std::cout<<"\nFlash MD5 verified. Restart manually and check operation.\n";
        return 0;
    }catch(const std::exception& e){std::cerr<<"\n"<<e.what()<<"\n";return 2;}
}
}
