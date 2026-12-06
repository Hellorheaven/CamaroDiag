#include "j1979_mode06_physical.hpp"
#include "j1979_mode06_review.hpp"
#include "j1979_monitor_scaling.h"
#include "native_json.hpp"
#include <cassert>
#include <cstdint>
#include <string>
#include <iterator>
#include <vector>

using cd::j1979::mode06::Capture;
using cd::j1979::mode06::Page;
using cd::j1979::mode06::Review;
using cd::j1979::mode06::replay_physical_report;
using cd::j1979::mode06::socket_report;

int main(){
    const std::uint8_t support0[]={6,0},support0rx[]={0x46,0,0x80,0,0,1};
    const std::uint8_t support20[]={6,0x20},support20rx[]={0x46,0x20,0x80,0,0,0};
    Page p0{},p20{};
    assert(cd::j1979::mode06::decode_page(support0,support0rx,p0));
    assert(cd::j1979::mode06::decode_page(support20,support20rx,p20));
    const std::uint8_t selected[]={6,0x21};
    const std::uint8_t raw[]={0x46,0x21,0x80,0x24,0,100,0,0,0,200};
    j1979_monitor_record monitor{};
    assert(j1979_monitor_decode(selected,raw,sizeof(raw),0,&monitor));
    Capture report{};
    report.pages={p0,p20};
    report.supported={1,0x20,0x21};
    report.selected_mid=0x21;
    report.request_hex="0621";
    report.response_hex="462180240064000000C8";
    report.tests={monitor};
    const auto source=socket_report(report,0x7e0,0x7e8,500000,"can0");
    Review result{};
    assert(replay_physical_report(source,result));
    assert(result.selected_mid==33&&result.record_count==1);
    assert(result.availability_pages==2&&result.source_sha256.size()==64);
    const auto proof=cd::json::parse(
        cd::j1979::mode06::review_report(result));
    assert(proof.at("source_sha256").string()==result.source_sha256);
    assert(proof.at("monitor_verdict").null());
    assert(!proof.at("physical_vehicle_verified").boolean());
    // An Android ELM327 capture uses the identical physical application
    // transcript and schema, with its own explicit source attribution.
    auto elm=source;
    const auto sourceTag=elm.find("SOCKETCAN_PHYSICAL_LINK");
    assert(sourceTag!=std::string::npos);
    elm.replace(sourceTag,std::string("SOCKETCAN_PHYSICAL_LINK").size(),
        "ELM327_PHYSICAL_CAN_LINK");
    const auto adapter=elm.find("SocketCAN:can0");
    assert(adapter!=std::string::npos);
    elm.replace(adapter,std::string("SocketCAN:can0").size(),"ANDROID_ELM327");
    Review elmReview{};
    assert(replay_physical_report(elm,elmReview));
    const auto androidLabel=elm.find("ANDROID_ELM327");
    assert(androidLabel!=std::string::npos);
    auto profile=elm;profile.replace(androidLabel,std::string("ANDROID_ELM327").size(),"ELM327:profile=6");
    assert(replay_physical_report(profile,elmReview));
    profile[profile.find("ELM327:profile=6")+15]='9';
    assert(!replay_physical_report(profile,elmReview));
    assert(replay_physical_report(elm,elmReview));
    assert(elmReview.selected_mid==33&&elmReview.record_count==1);
    assert(elmReview.ecu_tx_can_id==0x7e0&&elmReview.ecu_rx_can_id==0x7e8);
    auto tamper=[&](std::string from,std::string to) {
        auto changed=source;
        const auto pos=changed.find(from);
        assert(pos!=std::string::npos);
        changed.replace(pos,from.size(),to);
        Review invalid{};
        assert(!replay_physical_report(changed,invalid));
        assert(invalid.source_sha256.empty());
    };
    tamper("\"selected_mid\":33","\"selected_mid\":34");
    tamper("\"response_hex\":\"462180240064000000C8\"",
        "\"response_hex\":\"462180240065000000C8\"");
    tamper("\"response_hex\":\"462080000000\"",
        "\"response_hex\":\"462000000000\"");
    tamper("\"ecu_rx_can_id\":2024","\"ecu_rx_can_id\":2025");
    tamper("\"physical_vehicle_verified\":false",
        "\"physical_vehicle_verified\":true");
    tamper("\"monitor_verdict\":null",
        "\"monitor_verdict\":\"PASSED\"");
    tamper("\"source\":\"SOCKETCAN_PHYSICAL_LINK\"",
        "\"source\":\"UNKNOWN\"");
    tamper("\"adapter\":\"SocketCAN:can0\"",
        "\"adapter\":\"unscoped\"");
    tamper("\"value_encoded\":100","\"value_encoded\":101");
    tamper("\"base_mid\":0",
        "\"base_mid\":0,\"duplicate\":false");
    tamper("\"schema\":\"camarodiag-j1979-mode06-read-can-v1\"",
        "\"schema\":\"unknown\"");
    tamper("\"selected_mid\":33",
        "\"selected_mid\":33,\"selected_mid\":33");
    // Full-size diagnostic records must survive JSON expansion and independent replay.
    Capture large=report;
    std::vector<std::uint8_t> payload{0x46};
    large.tests.clear();
    large.response_hex="46";
    for(unsigned i=0;i<454;++i){
        const std::uint8_t row[]{0x21,static_cast<std::uint8_t>(i%256),0x24,0,100,0,0,0,200};
        payload.insert(payload.end(),std::begin(row),std::end(row));
        static constexpr char digits[]="0123456789ABCDEF";
        for(auto byte:row){large.response_hex+=digits[byte>>4];large.response_hex+=digits[byte&15];}
    }
    for(unsigned i=0;i<454;++i){
        j1979_monitor_record decoded{};
        assert(j1979_monitor_decode(selected,payload.data(),payload.size(),i,&decoded));
        large.tests.push_back(decoded);
    }
    const auto expanded=socket_report(large,0x7e0,0x7e8,500000,"can0");
    assert(expanded.size()>64u*1024u&&expanded.size()<cd::j1979::mode06::max_selected_report);
    assert(replay_physical_report(expanded,result)&&result.record_count==454);
    assert(!replay_physical_report(std::string(cd::j1979::mode06::max_selected_report+1,'x'),result));
    namespace m6=cd::j1979::mode06;
    m6::Campaign campaign{};
    campaign.inventory.pages=report.pages;campaign.inventory.supported=report.supported;
    campaign.observations={{1,"0601","460180240064000000C8",1},{33,"0621",report.response_hex,1}};
    const auto batch=m6::socket_campaign_report(campaign,0x7e0,0x7e8,500000,"can0");
    std::string batchProof;
    assert(m6::replay_campaign_report(batch,batchProof));
    assert(cd::json::parse(batchProof).at("monitor_count").unsigned_integer()==2);
    assert(m6::extract_campaign_mid(batch,33)==source);
    bool failed=false;
    try{(void)m6::extract_campaign_mid(batch,2);}catch(const std::exception&){failed=true;}
    assert(failed);
    auto corrupt=[&](std::string_view from,std::string_view to){
        auto changed=batch;const auto pos=changed.find(from);assert(pos!=std::string::npos);
        changed.replace(pos,from.size(),to);
        assert(!m6::replay_campaign_report(changed,batchProof)&&batchProof.empty());
    };
    corrupt("\"monitor_count\":2","\"monitor_count\":1");
    corrupt("\"record_count\":2","\"record_count\":3");
    corrupt("\"request_hex\":\"0601\"","\"request_hex\":\"0602\"");
    corrupt("\"mid\":33","\"mid\":1");
    corrupt("\"monitor_verdict\":null","\"monitor_verdict\":\"PASSED\"");
    return 0;
}
