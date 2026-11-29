#include "esp32_first_install_policy.hpp"
#include <charconv>
#include <filesystem>
#include <fstream>
#include <iostream>

namespace {
using namespace cd::esp32_first_install;
std::vector<std::uint8_t> load(const std::filesystem::path& p,std::size_t limit){
    if(!std::filesystem::is_regular_file(p))throw std::runtime_error("Missing component: "+p.string());
    const auto n=std::filesystem::file_size(p);
    if(!n||n>limit)throw std::runtime_error("Component exceeds layout: "+p.string());
    std::ifstream in(p,std::ios::binary);
    std::vector<std::uint8_t> data(static_cast<std::size_t>(n));
    if(!in.read(reinterpret_cast<char*>(data.data()),static_cast<std::streamsize>(n))||in.peek()!=EOF)
        throw std::runtime_error("Component read failed: "+p.string());
    return data;
}
}
int main(int argc,char** argv){
    try{
        if(argc!=3)throw std::invalid_argument("validate_esp32_bootstrap DIRECTORY FLASH_BYTES");
        std::uint32_t capacity{};
        const std::string_view text(argv[2]);
        const auto result=std::from_chars(text.data(),text.data()+text.size(),capacity);
        if(result.ec!=std::errc{}||result.ptr!=text.data()+text.size()||capacity!=8388608)
            throw std::invalid_argument("Only the 8 MiB DevKitC-1 bench profile is qualified for packaging");
        const std::filesystem::path dir(argv[1]);
        Permit p{};
        // Placeholders only for shared structural validation. No signing,
        // authorization, device identity, or flash command is emitted.
        p.board[0]=1;p.nonce[0]=1;p.revision=0;p.version=1;p.flash_bytes=capacity;p.issued=1;p.expires=2;
        p.segments={{0,load(dir/"bootloader.bin",0x8000)},
            {0x8000,load(dir/"partitions.bin",0x1000)},
            {0xe000,load(dir/"boot_app0.bin",0x2000)},
            {0x10000,load(dir/"firmware.bin",capacity-0x10000)}};
        layout(p);
        std::cout<<"Complete ESP32-S3 bootstrap layout validated; unsigned, not authorized for installation.\n";
        return 0;
    }catch(const std::exception& e){std::cerr<<e.what()<<'\n';return 2;}
}
