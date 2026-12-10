// Cross-host Mode 09 physical evidence replay synthetic fixtures.
#include "j1979_mode09_data_review.hpp"
#include "j1979_mode09_data.hpp"
#include <cassert>
#include <cstdlib>
#include <filesystem>
#include <fstream>
#include <iterator>
#include <stdexcept>
#include <string>
#include <string_view>
#include <vector>
namespace {
std::string mutate(std::string input,std::string_view from,std::string_view to){
    const auto pos=input.find(from);
    assert(pos!=std::string::npos);
    input.replace(pos,from.size(),to);
    return input;
}
void reject(std::string_view evidence){
    cd::j1979::mode09::DataReview out;
    assert(!cd::j1979::mode09::replay_physical_data(evidence,out));
    assert(out.values.empty()&&out.source_sha256.empty());
}
}
int main(){
    using namespace cd::j1979::mode09;
    Capture available{};
    Page page{};
    assert(decode("0900","490004000000",page));
    available.pages.push_back(page);
    available.supported.push_back(6);
    DataRecord data{};
    assert(decode_data("0906","49060101234567",data));
    const auto evidence=socket_data_report({available,data},
        0x7e0,0x7e8,500000,"can0");
    DataReview review{};
    assert(replay_physical_data(evidence,review));
    assert(review.info_type==6&&review.availability_pages==1&&
        review.values.size()==1&&review.values[0]=="01234567"&&
        review.source_sha256.size()==64);
    const auto proof=physical_data_review_report(review);
    assert(proof.find("\"result\":\"CONSISTENT_OFFLINE\"")!=
        std::string::npos);
    assert(proof.find("\"authenticity_verified\":false")!=
        std::string::npos);
    Page largePage{};
    assert(decode("0900","490010000000",largePage));
    Capture largeInventory{{largePage},{4}};
    DataRecord largeData{};
    std::string largeRaw="4904FF";
    for(unsigned i=0;i<255*16;++i)largeRaw+="41";
    assert(decode_data("0904",largeRaw,largeData));
    const auto largeEvidence=socket_data_report(
        {largeInventory,largeData},0x7e0,0x7e8,500000,"can0");
    DataReview largeReview{};
    assert(replay_physical_data(largeEvidence,largeReview)&&largeReview.values.size()==255);
    assert(!physical_data_review_report(largeReview).empty());
    reject(mutate(largeEvidence,std::string(16,'A'),std::string(16,'B')));
    // Replay the complete physical IPT record, not a made-up monitor verdict.
    Page sparkPage{};
    assert(decode("0900","490001000000",sparkPage));
    Capture sparkCapture{};
    sparkCapture.pages.push_back(sparkPage);
    sparkCapture.supported.push_back(8);
    DataRecord sparkData{};
    const auto sparkRaw=std::string("490810")+std::string(64,'0');
    assert(decode_data("0908",sparkRaw,sparkData));
    const auto sparkEvidence=socket_data_report(
        {sparkCapture,sparkData},0x7e0,0x7e8,500000,"can0");
    DataReview sparkReview{};
    assert(replay_physical_data(sparkEvidence,sparkReview));
    assert(sparkReview.info_type==8&&sparkReview.values.size()==9&&
        sparkReview.values.front()=="general_denominator=0");
    reject(mutate(sparkEvidence,"general_denominator=0",
        "general_denominator=1"));
    reject(mutate(sparkEvidence,"\"info_type\":8",
        "\"info_type\":9"));
    reject(mutate(evidence,"\"request_hex\":\"0906\"",
        "\"request_hex\":\"0904\""));
    reject(mutate(evidence,"\"response_hex\":\"49060101234567\"",
        "\"response_hex\":\"49060101234568\""));
    reject(mutate(evidence,"\"values\":[\"01234567\"]",
        "\"values\":[\"DEADBEEF\"]"));
    reject(mutate(evidence,"\"supported_info_types\":[6]",
        "\"supported_info_types\":[1]"));
    reject(mutate(evidence,"\"physical_vehicle_verified\":false",
        "\"physical_vehicle_verified\":true"));
    reject(mutate(evidence,"\"source\":\"SOCKETCAN_PHYSICAL_LINK\"",
        "\"source\":\"UNKNOWN\""));
    reject(mutate(evidence,"\"request_hex\":\"0906\"",
        "\"request_hex\":\"0906\",\"request_hex\":\"0906\""));
    reject(mutate(evidence,"\"ecu_rx_can_id\":2024",
        "\"ecu_rx_can_id\":2025"));
    Page campaignPage{};assert(decode("0900","4900C4000000",campaignPage));
    Capture campaignInventory{{campaignPage},{1,2,6}};
    DataRecord vin{};
    assert(decode_data("0902","4902013147314641315258585230313233343536",vin));
    DataCampaign campaign{campaignInventory,{vin,data}};
    const auto campaignJson=socket_data_campaign_report(campaign,0x7e0,0x7e8,500000,"can0");
    std::string campaignProof;
    assert(replay_data_campaign(campaignJson,campaignProof));
    assert(campaignProof.find("\"observed_info_types\":[2,6]")!=std::string::npos);
    assert(campaignProof.find("\"unimplemented_info_types\":[1]")!=std::string::npos);
    // Identical support bytes can be interpreted under either historical
    // v1 coverage or v2 coverage, but not with the wrong observation partition.
    Page extraPage{};assert(decode("0900","49000001C000",extraPage));
    Capture extraInventory{{extraPage},{0x10,0x11,0x12}};
    DataRecord protocol{},gtr{},cycles{};
    assert(decode_data("0910","49100102",protocol));
    assert(decode_data("0911","4911014754525F3030312E303032",gtr));
    assert(decode_data("0912","4912010956",cycles));
    const auto extended=socket_data_campaign_report({extraInventory,{protocol,gtr,cycles}},0x7e0,0x7e8,500000,"can0");
    assert(extended.find("campaign-can-v2")!=std::string::npos);
    assert(replay_data_campaign(extended,campaignProof));
    assert(campaignProof.find("\"observed_info_types\":[16,17,18]")!=std::string::npos);
    assert(replay_physical_data(extract_data_campaign(extended,0x12),review)&&review.info_type==0x12);
    assert(!replay_data_campaign(mutate(extended,"campaign-can-v2","campaign-can-v1"),campaignProof));
    // V4 adds 14 only; an archived v1 with the same bitmap still lists it as unknown.
    Page evapPage{};assert(decode("0900","4900C4001000",evapPage));
    Capture evapInventory{{evapPage},{1,2,6,20}};
    DataRecord evap{};
    assert(decode_live_data("0914","491401007B",evap));
    const auto current=socket_data_campaign_report({evapInventory,{vin,data,evap}},0x7e0,0x7e8,500000,"can0");
    assert(current.find("campaign-can-v4")!=std::string::npos);
    assert(replay_data_campaign(current,campaignProof));
    assert(campaignProof.find("\"observed_info_types\":[2,6,20]")!=std::string::npos);
    assert(replay_physical_data(extract_data_campaign(current,20),review)&&review.info_type==20);
    assert(!replay_data_campaign(mutate(current,"campaign-can-v4","campaign-can-v1"),campaignProof));
    const auto old=mutate(mutate(campaignJson,"4900C4000000","4900C4001000"),
        "\"supported_info_types\":[1,2,6]","\"supported_info_types\":[1,2,6,20]");
    const auto archived=mutate(old,"\"unimplemented_info_types\":[1]","\"unimplemented_info_types\":[1,20]");
    assert(replay_data_campaign(archived,campaignProof));
    assert(campaignProof.find("\"unimplemented_info_types\":[1,20]")!=std::string::npos);
    DataRecord evapRefusal{};
    assert(decode_refusal("0914","7F0922",evapRefusal));
    const auto currentPartial=socket_data_campaign_report({evapInventory,{vin,data,evapRefusal}},0x7e0,0x7e8,500000,"can0");
    assert(currentPartial.find("campaign-can-v4")!=std::string::npos);
    assert(replay_data_campaign(currentPartial,campaignProof));
    assert(campaignProof.find("\"refused_info_types\":[20]")!=std::string::npos);
    assert(!replay_data_campaign(mutate(currentPartial,"PARTIAL_INFO_TYPES","OBSERVED_IMPLEMENTED_INFO_TYPES"),campaignProof));
    // A v3 campaign records each attempted type, but only positive data is extractable.
    for(const std::string nrc:{"7F0911","7F0922","7F0933"}){
        DataRecord refusal{};
        assert(decode_refusal("0906",nrc,refusal)&&refusal.values.empty());
        const auto partial=socket_data_campaign_report({campaignInventory,{vin,refusal}},0x7e0,0x7e8,500000,"can0");
        assert(partial.find("campaign-can-v3")!=std::string::npos);
        assert(replay_data_campaign(partial,campaignProof));
        assert(campaignProof.find("\"observed_info_types\":[2]")!=std::string::npos);
        assert(campaignProof.find("\"refused_info_types\":[6]")!=std::string::npos);
        assert(replay_physical_data(extract_data_campaign(partial,2),review));
        bool rejected=false;
        try{(void)extract_data_campaign(partial,6);}catch(const std::invalid_argument&){rejected=true;}
        assert(rejected);
        assert(!replay_data_campaign(mutate(partial,"campaign-can-v3","campaign-can-v1"),campaignProof));
        assert(!replay_data_campaign(mutate(partial,nrc,"7F0978"),campaignProof));
        assert(!replay_data_campaign(mutate(partial,nrc,"7F0822"),campaignProof));
        assert(!replay_data_campaign(mutate(partial,"\"observed_count\":1","\"observed_count\":2"),campaignProof));
    }
    const auto selected=extract_data_campaign(campaignJson,6);
    assert(replay_physical_data(selected,review)&&review.info_type==6);
    const auto altered=mutate(campaignJson,"\"observed_count\":2","\"observed_count\":1");
    assert(!replay_data_campaign(altered,campaignProof)&&campaignProof.empty());
    assert(!replay_data_campaign(mutate(campaignJson,"\"unimplemented_info_types\":[1]","\"unimplemented_info_types\":[]"),campaignProof));
    bool rejected=false;
    try{(void)extract_data_campaign(mutate(campaignJson,"1G1FA1RXXR0123456","2G1FA1RXXR0123456"),6);}
    catch(const std::invalid_argument&){rejected=true;}
    assert(rejected);
    char folder[]="/tmp/camarodiag-mode09-physical-review-XXXXXX";
    assert(mkdtemp(folder)!=nullptr);
    const auto source=(std::filesystem::path(folder)/"physical.json").string();
    const auto dest=(std::filesystem::path(folder)/"review.json").string();
    {std::ofstream file(source,std::ios::binary);file<<evidence;assert(file.good());}
    std::vector<char> a(source.begin(),source.end());a.push_back(0);
    std::vector<char> b(dest.begin(),dest.end());b.push_back(0);
    char app[]="camarodiag-native",command[]="--verify-j1979-mode09-data-report";
    char* args[]{app,command,a.data(),b.data()};
    assert(verify_physical_data_cli(4,args)==0);
    std::ifstream file(dest,std::ios::binary);
    const std::string written((std::istreambuf_iterator<char>(file)),
                               std::istreambuf_iterator<char>());
    assert(written==proof);
    assert(verify_physical_data_cli(4,args)==2);
    assert(verify_physical_data_cli(3,args)==2);
    assert(std::filesystem::remove(dest));
    assert(std::filesystem::remove(source));
    assert(std::filesystem::remove(folder));
    return 0;
}
