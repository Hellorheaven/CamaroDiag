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
        const std::vector<Segment> segments={{0,load(dir/"bootloader.bin",0x8000)},
            {0x8000,load(dir/"partitions.bin",0x1000)},
            {0xe000,load(dir/"boot_app0.bin",0x2000)},
            {0x10000,load(dir/"firmware.bin",capacity-0x10000)}};
        image_layout(capacity,segments);
        const auto size_code=segments[0].data[3]>>4;
        if(size_code<2||size_code>4||(1u<<(20+size_code))!=capacity)
            throw std::runtime_error("Bootloader flash size does not match build profile");
        std::cout<<"Complete ESP32-S3 bootstrap layout validated; physical qualification pending.\n";
        return 0;
    }catch(const std::exception& e){std::cerr<<e.what()<<'\n';return 2;}
}
