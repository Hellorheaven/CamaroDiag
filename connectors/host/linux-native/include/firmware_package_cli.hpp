#pragma once
#include "esp32_first_install_package.hpp"
#include "native_evidence_io.hpp"
#include <fstream>
#include <iostream>
#include <sstream>
namespace cd::firmware_package_cli {
inline constexpr std::string_view command="--inspect-connector-package";
template<class Array>std::string hex(const Array& bytes){
    constexpr char digits[]="0123456789abcdef";std::string out;
    for(const auto b:bytes){out.push_back(digits[b>>4]);out.push_back(digits[b&15]);}
    return out;
}
inline std::string inspect(std::istream& input){
    std::array<char,8> magic{};
    if(!input.read(magic.data(),magic.size())||!input.seekg(0))throw std::runtime_error("Invalid package input");
    std::ostringstream out;
    if(std::string_view(magic.data(),magic.size())=="CDFI1MAN"){
        const auto d=esp32_first_install::Package::read(input).details();
        out<<"{\"kind\":\"first_install\",\"board\":\""<<hex(d.board)<<"\",\"version\":"<<d.version
            <<",\"revision\":"<<d.revision<<",\"flash_bytes\":"<<d.flash_bytes<<",\"issued\":"<<d.issued
            <<",\"expires\":"<<d.expires<<",\"component_bytes\":[";
        for(std::size_t i=0;i<d.component_bytes.size();++i){if(i)out<<',';out<<d.component_bytes[i];}
        out<<']';
    }else if(std::string_view(magic.data(),magic.size())=="CDU1-MAN"){
        const auto d=firmware_update::host::UpdatePackage::read(input).details();
        out<<"{\"kind\":\"update\",\"board\":\""<<hex(d.board)<<"\",\"version\":"<<d.version
            <<",\"image_bytes\":"<<d.image_bytes<<",\"image_sha256\":\""<<hex(d.digest)<<'"';
    }else throw std::runtime_error("Unsupported firmware package");
    out<<",\"signature_verified\":false,\"usb_authenticated\":false,\"write_authorized\":false}";
    return out.str();
}
inline int run(int argc,char** argv){
    if(argc!=3||std::string_view(argv[1])!=command||std::string_view(argv[2]).empty()||std::string_view(argv[2]).starts_with("--")){
        std::cerr<<"Use --inspect-connector-package FILE.cdu|FILE.cdfi\n";return 2;
    }
    try{
        // Read a bounded regular-file snapshot; refuse special files and symlinks.
        cd::evidenceio::Snapshot snapshot;
        if(!cd::evidenceio::read_snapshot(argv[2],16*1024*1024+1024,snapshot)||snapshot.length<8)
            throw std::runtime_error("Invalid package");
        std::istringstream input(std::string(reinterpret_cast<const char*>(snapshot.bytes.get()),snapshot.length),std::ios::binary);
        std::cout<<inspect(input)<<'\n';return 0;
    }catch(const std::exception&){
        std::cerr<<"Invalid or unreadable connector firmware package.\n";return 2;
    }
}
}
