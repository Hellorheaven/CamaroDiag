// Portable Mode 09 replay: written for the final SAE J1979 gate.
#include "j1979_mode09_review.hpp"
#include <cassert>
#include <cstdint>
#include <cstdlib>
#include <filesystem>
#include <fstream>
#include <iterator>
#include <string>
#include <string_view>
#include <vector>
namespace {
std::string fixture(){
    return R"({
"schema":"camarodiag-j1979-mode09-availability-can-v1",
"protocol":"SAE-J1979","transport":"ISO-15765-4-CLASSIC-CAN",
"adapter":"SIMULATED_J2534","requested_baud":500000,
"ecu_tx_can_id":2016,"ecu_rx_can_id":2024,
"source":"J2534_PHYSICAL_CAN_LINK","result":"OBSERVED_SUPPORT_PAGES",
"page_count":2,"supported_info_types":[1,32,33],
"exchanges":[{"page_base":0,"request_hex":"0900","response_hex":"490080000001"},
{"page_base":32,"request_hex":"0920","response_hex":"492080000000"}],
"vin_observed":null,"physical_vehicle_verified":false,
"ecu_identity_verified":false,"permits_programming":false,
"writes_executed":false})";
}
void reject(std::string value){
    cd::j1979::mode09::Review r;
    assert(!cd::j1979::mode09::replay_can_report(value,r));
    assert(r.pages==0&&r.supported.empty()&&r.source_sha256.empty());
}
std::string replace(std::string text,std::string_view a,std::string_view b){
    auto pos=text.find(a);assert(pos!=std::string::npos);
    text.replace(pos,a.size(),b);return text;
}
}
int main(){
    using namespace cd::j1979::mode09;
    const auto input=fixture();
    Review r;
    assert(replay_can_report(input,r));
    assert(r.pages==2&&(r.supported==std::vector<std::uint8_t>{1,32,33}));
    Review unicode;
    std::string label;
    for(unsigned i=0;i<256;++i)label+="\xC3\xA9";
    assert(replay_can_report(replace(input,"SIMULATED_J2534",label),unicode));
    reject(replace(input,"SIMULATED_J2534",label+"A"));
    std::string emoji;
    for(unsigned i=0;i<128;++i)emoji+="\xF0\x9F\x98\x80";
    assert(replay_can_report(replace(input,"SIMULATED_J2534",emoji),unicode));
    reject(replace(input,"SIMULATED_J2534",emoji+"A"));
    reject(replace(input,"SIMULATED_J2534"," \\u0085\\u3000"));
    reject(replace(input,"\"page_base\":0","\"page_base\":-0"));
    reject(replace(input,"\"page_count\":2","\"page_count\":2.0"));
    reject(replace(input,"\"requested_baud\":500000","\"requested_baud\":5e5"));
    const auto result=review_report(r);
    assert(result.find("\"result\":\"CONSISTENT_OFFLINE\"")!=std::string::npos);
    assert(result.find("\"authenticity_verified\":false")!=std::string::npos);
    const auto elm=replace(input,"J2534_PHYSICAL_CAN_LINK","ELM327_PHYSICAL_CAN_LINK");
    Review elmProof;
    assert(replay_can_report(elm,elmProof));
    assert(elmProof.pages==2&&elmProof.supported==r.supported);
    const auto wrongSocket=replace(input,"J2534_PHYSICAL_CAN_LINK","SOCKETCAN_PHYSICAL_LINK");
    reject(wrongSocket);
    const auto socket=replace(wrongSocket,"SIMULATED_J2534","SocketCAN:can0");
    const auto fixedElm=replace(elm,"SIMULATED_J2534","ELM327:profile=6");
    assert(replay_can_report(fixedElm,elmProof));
    reject(replace(fixedElm,"profile=6","profile=7"));
    reject(replace(fixedElm,"profile=6","profile=8"));
    reject(replace(fixedElm,"profile=6","profile=06"));
    Review socketProof;
    assert(replay_can_report(socket,socketProof));
    assert(socketProof.pages==2&&socketProof.supported==r.supported);
    const auto withLetters=replace(replace(input,
        "\"response_hex\":\"490080000001\"",
        "\"response_hex\":\"4900A0000001\""),
        "\"supported_info_types\":[1,32,33]",
        "\"supported_info_types\":[1,3,32,33]");
    Review canonical;
    assert(replay_can_report(withLetters,canonical));
    assert(canonical.supported.size()==4);
    reject(replace(withLetters,"\"response_hex\":\"4900A0000001\"",
        "\"response_hex\":\"4900a0000001\""));
    reject(replace(input,"\"page_count\":2","\"page_count\":3"));
    reject(replace(input,"\"response_hex\":\"492080000000\"",
        "\"response_hex\":\"492000000000\""));
    reject(replace(input,"\"request_hex\":\"0920\"","\"request_hex\":\"0900\""));
    reject(replace(input,"\"supported_info_types\":[1,32,33]",
        "\"supported_info_types\":[1,32,34]"));
    reject(replace(input,"\"physical_vehicle_verified\":false",
        "\"physical_vehicle_verified\":true"));
    reject(replace(input,"\"ecu_identity_verified\":false",
        "\"ecu_identity_verified\":true"));
    reject(replace(input,"\"permits_programming\":false",
        "\"permits_programming\":true"));
    reject(replace(input,"\"writes_executed\":false","\"writes_executed\":true"));
    reject(replace(input,"\"requested_baud\":500000","\"requested_baud\":1"));
    reject(replace(input,"\"ecu_rx_can_id\":2024","\"ecu_rx_can_id\":2016"));
    reject(replace(input,"\"ecu_rx_can_id\":2024","\"ecu_rx_can_id\":2025"));
    reject(replace(input,"\"ecu_tx_can_id\":2016","\"ecu_tx_can_id\":2015"));
    const auto extended=replace(replace(input,"\"ecu_tx_can_id\":2016",
        "\"ecu_tx_can_id\":416944369"),"\"ecu_rx_can_id\":2024",
        "\"ecu_rx_can_id\":417001744");
    Review extendedProof;
    assert(replay_can_report(extended,extendedProof));
    assert(extendedProof.supported==r.supported);
    reject(replace(extended,"\"ecu_rx_can_id\":417001744",
        "\"ecu_rx_can_id\":417001745"));
    reject(replace(input,"\"request_hex\":\"0920\"",
        "\"request_hex\":\"0920\",\"request_hex\":\"0920\""));
    reject(replace(input,"\"page_base\":32","\"page_base\":64"));
    reject(replace(input,"\"response_hex\":\"490080000001\"",
        "\"response_hex\":\"7F0912000000\""));
    reject(replace(input,"\"schema\":\"camarodiag-j1979-mode09-availability-can-v1\"",
        "\"schema\":\"camarodiag-j1979-mode09-availability-offline-v1\""));
    char dir[]="/tmp/camarodiag-mode09-replay-XXXXXX";
    assert(mkdtemp(dir)!=nullptr);
    const auto source=(std::filesystem::path(dir)/"input.json").string();
    const auto dest=(std::filesystem::path(dir)/"review.json").string();
    {std::ofstream file(source,std::ios::binary);file<<input;assert(file.good());}
    std::vector<char> p1(source.begin(),source.end());p1.push_back(0);
    std::vector<char> p2(dest.begin(),dest.end());p2.push_back(0);
    char app[]="camarodiag-native",command[]="--verify-j1979-mode09-report";
    char* argv[]={app,command,p1.data(),p2.data()};
    assert(verify_can_report_cli(4,argv)==0);
    std::ifstream read(dest,std::ios::binary);
    const std::string saved((std::istreambuf_iterator<char>(read)),
                             std::istreambuf_iterator<char>());
    assert(saved==result);
    assert(verify_can_report_cli(4,argv)==2);
    assert(verify_can_report_cli(3,argv)==2);
    assert(std::filesystem::remove(dest));
    assert(std::filesystem::remove(source));
    assert(std::filesystem::remove(dir));
    return 0;
}
