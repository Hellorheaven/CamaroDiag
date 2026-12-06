#pragma once
#include "firmware_integrity_host.hpp"
#include "native_evidence_io.hpp"
#include "linux_release_catalog.hpp"
#include <iostream>
#include <filesystem>

namespace cd::firmware_usb::update_cli {
namespace fi=cd::firmware_integrity;
inline constexpr std::string_view command="--update-connector-firmware";
inline bool valid_args(int argc,char** argv){
    if((argc!=6&&argc!=5)||std::string_view(argv[1])!=command||std::string_view(argv[argc-1])!="--isolated")return false;
    const bool official=argc==5&&std::string_view(argv[3])=="--official";
    if(argc==5&&!official)return false;
    const std::string_view path(argv[2]),prefix="/dev/ttyACM";
    return path.starts_with(prefix)&&path.size()>prefix.size()&&path.size()<=prefix.size()+4&&
        std::all_of(path.begin()+static_cast<std::ptrdiff_t>(prefix.size()),path.end(),[](char c){return c>='0'&&c<='9';})&&
        (official||(std::filesystem::path(argv[3]).extension()==".bin"&&std::filesystem::path(argv[4]).extension()==".sha256"));
}
// Accept a single sha256sum record for this exact image filename, not an
// arbitrary manifest, shell expression, or a digest of some other artifact.
inline fi::Digest checksum(std::string_view record,std::string_view filename){
    if(record.ends_with('\n'))record.remove_suffix(1);
    if(record.ends_with('\r'))record.remove_suffix(1);
    fi::host::require(record.size()==66+filename.size()&&record[64]==' '&&
        (record[65]==' '||record[65]=='*')&&record.substr(66)==filename&&
        record.find('\n')==std::string_view::npos&&record.find('\r')==std::string_view::npos,
        "Invalid firmware SHA-256 sidecar");
    return fi::host::parse_sha256(record.substr(0,64));
}
inline int run(int argc,char** argv){
    if(!valid_args(argc,argv)){
        std::cerr<<"Use --update-connector-firmware /dev/ttyACM0 --official --isolated (or explicit firmware.bin firmware.bin.sha256 --isolated)\n"
            <<"Download both files from the official GitHub release. Native USB only; no key or account required for updates.\n";
        return 2;
    }
    try{
        cd::evidenceio::Snapshot image,sidecar;
        cd::updates::VerifiedConnectorImage downloaded;
        fi::Digest expected{};
        std::span<const std::uint8_t> bytes;
        fi::host::require(native_esp_usb(argv[2]),"Native Espressif USB required");
        if(argc==5){
            std::cout<<"Downloading official firmware and checking SHA-256...\n"<<std::flush;
            downloaded=cd::updates::download_connector_image();
            expected=fi::host::parse_sha256(downloaded.sha256);
            bytes={reinterpret_cast<const std::uint8_t*>(downloaded.bytes.data()),downloaded.bytes.size()};
        }else{
            fi::host::require(cd::evidenceio::read_snapshot(argv[3],fi::max_image_bytes,image)&&
                cd::evidenceio::read_snapshot(argv[4],4096,sidecar),"Firmware or checksum unavailable");
            expected=checksum({reinterpret_cast<const char*>(sidecar.bytes.get()),sidecar.length},
                std::filesystem::path(argv[3]).filename().string());
            bytes={image.bytes.get(),image.length};
        }
        fi::host::require(native_esp_usb(argv[2]),"Native Espressif USB required");
        const auto confirm=[]{
            std::cout<<"Disconnect the connector from the vehicle; keep USB-C connected. Type UPDATE to continue: "<<std::flush;
            std::string answer;return static_cast<bool>(std::getline(std::cin,answer))&&answer=="UPDATE";
        };
        Serial link(argv[2],[]{return true;});
        fi::host::update(link,bytes,expected,confirm,
            [](std::uint32_t done,std::uint32_t total){std::cout<<"\r"<<done<<" / "<<total<<std::flush;});
        std::cout<<"\nFlash SHA-256 verified; new partition selected. Restart manually and check operation.\n";
        return 0;
    }catch(const std::exception& e){
        std::cerr<<"\n"<<e.what()<<"\n";return 2;
    }
}
}
