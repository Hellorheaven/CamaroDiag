#include "j1979_mode09_physical.hpp"
#include <algorithm>
#include <cassert>
#include <cstdint>
#include <stdexcept>
#include <string>
#include <vector>
int main(){
    using namespace cd::j1979::mode09;
    unsigned sends=0;
    std::uint64_t tick=100;
    bool active=true;
    auto current=[&]{return active;};
    auto clock=[&]{return tick;};
    auto reply=[&](std::span<const std::uint8_t> req,
        std::vector<std::uint8_t>& response,unsigned timeout)->int{
        assert(timeout>0&&timeout<=2500&&req.size()==2&&req[0]==9);
        if(sends==0){
            assert(req[1]==0);response={0x49,0,4,0,0,0};
        }else{
            assert(req[1]==6);response={0x49,6,1,1,0x23,0x45,0x67};
        }
        ++sends;tick+=10;return 0;
    };
    auto found=discover_and_read_data(reply,current,clock,1000,6);
    assert(sends==2&&found.availability.pages.size()==1);
    assert(found.data.values.size()==1&&found.data.values[0]=="01234567");
    const auto doc=socket_data_report(found,0x7e0,0x7e8,500000,"can0");
    assert(doc.find("\"schema\":\"camarodiag-j1979-mode09-read-can-v1\"")!=
        std::string::npos);
    assert(doc.find("\"source\":\"SOCKETCAN_PHYSICAL_LINK\"")!=
        std::string::npos);
    assert(doc.find("\"availability\":{")!=std::string::npos);
    assert(doc.find("\"physical_vehicle_verified\":false")!=std::string::npos);
    const auto elm=elm_data_report(found,0x7e0,0x7e8,6);
    const std::string source="\"source\":\"ELM327_PHYSICAL_CAN_LINK\"";
    const auto first=elm.find(source);
    assert(first!=std::string::npos&&elm.find(source,first+source.size())!=std::string::npos);
    assert(elm.find("SocketCAN:")==std::string::npos);
    assert(elm.find("01234567")!=std::string::npos);
    bool failed=false;
    try{(void)socket_data_report(found,0x7e0,0x7e9,500000,"can0");}
    catch(const std::invalid_argument&){failed=true;}
    assert(failed);
    auto fake=found;fake.data.values[0]="FORGED";failed=false;
    try{(void)socket_data_report(fake,0x7e0,0x7e8,500000,"can0");}
    catch(const std::invalid_argument&){failed=true;}
    assert(failed);
    auto wrong=found;wrong.availability.supported.clear();failed=false;
    try{(void)socket_data_report(wrong,0x7e0,0x7e8,500000,"can0");}
    catch(const std::invalid_argument&){failed=true;}
    assert(failed);
    // Historical records remain decodable, but blank live identities fail.
    for(const auto type:{4u,10u,13u}){
        sends=0;tick=100;failed=false;
        auto blank=[&](std::span<const std::uint8_t> req,std::vector<std::uint8_t>& response,unsigned)->int{
            ++sends;tick+=10;
            if(req[1]==0){
                response={0x49,0,0,0,0,0};
                response[2+(type-1)/8]=static_cast<std::uint8_t>(0x80u>>((type-1)%8));
            }else{
                assert(req[1]==type);
                response={0x49,static_cast<std::uint8_t>(type),1};
                const std::string label=type==4?std::string(16,' '):
                    type==10?"A-B1-"+std::string(15,' '):std::string(17,' ');
                response.insert(response.end(),label.begin(),label.end());
            }
            return 0;
        };
        try{(void)discover_and_read_data(blank,current,clock,1000,static_cast<std::uint8_t>(type));}
        catch(const std::runtime_error&){failed=true;}
        assert(failed&&sends==2);
    }
    DataRecord blank_record{};
    assert(decode_data("0904","490401"+std::string("20202020202020202020202020202020"),blank_record));
    assert(!decode_live_data("0904","49040120202020202020202020202020202020",blank_record));
    assert(blank_record.values.empty());
    // New types are available individually; complete new campaigns use v2 when needed.
    for(const std::uint8_t type:{0x10,0x11,0x12,0x14}){
        sends=0;tick=100;
        auto read_new=[&](std::span<const std::uint8_t> req,std::vector<std::uint8_t>& response,unsigned)->int{
            if(sends++==0){
                assert(req[1]==0);response={0x49,0,0,0x01,0xd0,0};
            }else{
                assert(req[1]==type);response={0x49,type,1};
                if(type==0x10)response.push_back(2);
                else if(type==0x12)response.insert(response.end(),{9,0x56});
                else if(type==0x14)response.insert(response.end(),{0,123});
                else {const std::string text="GTR_001.002";response.insert(response.end(),text.begin(),text.end());}
            }
            tick+=10;return 0;
        };
        auto capture=discover_and_read_data(read_new,current,clock,1000,type);
        assert(sends==2&&capture.data.info_type==type&&implemented_read_type(type)&&!implemented_data_type(type));
        assert(!socket_data_report(capture,0x7e0,0x7e8,500000,"can0").empty());
        assert(!elm_data_report(capture,0x7e0,0x7e8,6).empty());
    }
    // A 35-byte spark IPT record is accepted only after its own
    // selected ECU has advertised InfoType 08, without a second ECU scan.
    sends=0;tick=100;active=true;
    auto ipt=[&](std::span<const std::uint8_t> req,
        std::vector<std::uint8_t>& response,unsigned timeout)->int{
        assert(req.size()==2&&req[0]==9&&timeout>0&&timeout<=2500);
        if(sends++==0){
            assert(req[1]==0);
            response={0x49,0,0x01,0,0,0};
        }else{
            assert(req[1]==8);
            response=std::vector<std::uint8_t>(35);
            response[0]=0x49;response[1]=8;response[2]=16;
            response[4]=10;response[6]=20;response[8]=3;response[10]=6;
        }
        tick+=10;return 0;
    };
    auto tracking=discover_and_read_data(ipt,current,clock,1000,8);
    assert(sends==2&&tracking.data.values.size()==9);
    assert(tracking.data.values[2]=="catalyst-bank-1=3/6");
    const auto tracking_json=socket_data_report(
        tracking,0x7e0,0x7e8,500000,"can0");
    assert(tracking_json.find("\"info_type\":8")!=std::string::npos);
    assert(tracking_json.find("general_denominator=10")!=std::string::npos);
    sends=0;tick=100;failed=false;
    auto unsupported=[&](std::span<const std::uint8_t> req,
        std::vector<std::uint8_t>& response,unsigned)->int{
        assert(req.size()==2&&req[1]==0&&sends==0);
        ++sends;tick+=10;response={0x49,0,0x80,0,0,0};return 0;
    };
    try{(void)discover_and_read_data(unsupported,current,clock,1000,6);}
    catch(const std::invalid_argument&){failed=true;}
    assert(failed&&sends==1);
    sends=0;tick=100;active=true;failed=false;
    auto revoked=[&](std::span<const std::uint8_t>,
        std::vector<std::uint8_t>& response,unsigned)->int{
        ++sends;response={0x49,0,4,0,0,0};active=false;return 0;
    };
    try{(void)discover_and_read_data(revoked,current,clock,1000,6);}
    catch(const std::runtime_error&){failed=true;}
    assert(failed&&sends==1);
    sends=0;tick=100;active=true;failed=false;
    auto late=[&](std::span<const std::uint8_t> req,
        std::vector<std::uint8_t>& response,unsigned)->int{
        ++sends;
        if(req[1]==0){tick+=10;response={0x49,0,4,0,0,0};}
        else{tick=1500;response={0x49,6,1,1,0x23,0x45,0x67};}
        return 0;
    };
    try{(void)discover_and_read_data(late,current,clock,1000,6);}
    catch(const std::runtime_error&){failed=true;}
    assert(failed&&sends==2);
    // A nested discovery must inherit the caller's first clock tick,
    // rather than extending the budget by starting a second deadline.
    sends=0;active=true;failed=false;
    unsigned clockReads=0;
    auto discontinuous=[&]() -> std::uint64_t {
        return ++clockReads==1 ? 100u : 200u;
    };
    auto forbidden=[&](std::span<const std::uint8_t>,
        std::vector<std::uint8_t>&,unsigned)->int{
        ++sends;return 0;
    };
    try{(void)discover_and_read_data(forbidden,current,discontinuous,100,6);}
    catch(const std::runtime_error&){failed=true;}
    assert(failed&&sends==0);
    // Even a syntactically correct data reply exactly at deadline is late.
    sends=0;tick=100;clockReads=0;failed=false;
    auto endTime=[&](std::span<const std::uint8_t> req,
        std::vector<std::uint8_t>& response,unsigned)->int{
        ++sends;
        if(req[1]==0){response={0x49,0,4,0,0,0};tick=110;}
        else {response={0x49,6,1,1,0x23,0x45,0x67};tick=1100;}
        return 0;
    };
    try{(void)discover_and_read_data(endTime,current,clock,1000,6);}
    catch(const std::runtime_error&){failed=true;}
    assert(failed&&sends==2);
    // Long but structurally valid replies fit the full classic ISO-TP PDU.
    sends=0;tick=100;active=true;
    auto fullCalid=[&](std::span<const std::uint8_t> req,
        std::vector<std::uint8_t>& response,unsigned)->int{
        ++sends;tick+=10;
        if(req[1]==0)response={0x49,0,0x10,0,0,0};
        else {
            assert(req[1]==4);
            response={0x49,4,255};
            response.insert(response.end(),255*16,'A');
        }
        return 0;
    };
    const auto full=discover_and_read_data(fullCalid,current,clock,1000,4);
    assert(sends==2&&full.data.values.size()==255);
    assert(!socket_data_report(full,0x7e0,0x7e8,500000,"can0").empty());
    // A caller can construct a DataCapture from offline data. The live
    // serializer must not turn a structurally valid blank into a success.
    auto offline=full;
    std::string blank_last=full.data.response_hex;
    blank_last.replace(blank_last.size()-32,32,"20202020202020202020202020202020");
    assert(decode_data("0904",blank_last,offline.data));
    for(bool use_elm:{false,true}){
        failed=false;
        try{
            if(use_elm)(void)elm_data_report(offline,0x7e0,0x7e8,6);
            else (void)socket_data_report(offline,0x7e0,0x7e8,500000,"can0");
        }catch(const std::invalid_argument&){failed=true;}
        assert(failed);
    }
    // The exchange contract is deliberately injectable. A broken provider
    // cannot force an unbounded hexadecimal conversion before validation.
    sends=0;tick=100;active=true;failed=false;
    auto unbounded=[&](std::span<const std::uint8_t> req,
        std::vector<std::uint8_t>& response,unsigned)->int{
        ++sends;tick+=10;
        if(req[1]==0)response={0x49,0,4,0,0,0};
        else response=std::vector<std::uint8_t>(4096,0x49);
        return 0;
    };
    try{(void)discover_and_read_data(unbounded,current,clock,1000,6);}
    catch(const std::runtime_error&){failed=true;}
    assert(failed&&sends==2);
    sends=0;tick=100;active=true;failed=false;
    auto exchangeDeadline=[&](std::span<const std::uint8_t> req,std::vector<std::uint8_t>& response,unsigned limit)->int{
        ++sends;
        if(req[1]==0){response={0x49,0,4,0,0,0};tick+=1;}
        else{response={0x49,6,1,1,0x23,0x45,0x67};tick+=limit;}
        return 0;
    };
    try{(void)discover_and_read_data(exchangeDeadline,current,clock,10000,6);}
    catch(const std::runtime_error&){failed=true;}
    assert(failed&&sends==2);
    sends=0;tick=100;active=true;
    auto campaignExchange=[&](std::span<const std::uint8_t> req,std::vector<std::uint8_t>& response,unsigned)->int{
        ++sends;tick+=10;
        if(req[1]==0)response={0x49,0,0xC4,0,0,0}; // 01 (not implemented), 02, 06
        else if(req[1]==2){
            const std::string vin="1G1FA1RXXR0123456";
            response={0x49,2,1};response.insert(response.end(),vin.begin(),vin.end());
        }else if(req[1]==6)response={0x49,6,1,1,0x23,0x45,0x67};
        else assert(false);
        return 0;
    };
    const auto campaign=discover_and_read_all_data(campaignExchange,current,clock,1000);
    assert(sends==3&&campaign.observations.size()==2&&campaign.observations[0].info_type==2&&campaign.observations[1].info_type==6);
    const auto campaignReport=socket_data_campaign_report(campaign,0x7e0,0x7e8,500000,"can0");
    assert(campaignReport.find("\"unimplemented_info_types\":[1]")!=std::string::npos);
    // Synthetic eight-page inventory with known gaps in several annex
    // editions. Only VIN/CVN are decoded; no undefined layout is requested.
    for(bool extended:{false,true}){
        static const std::uint8_t pages[][6]={
            {0x49,0x00,0x44,0,0x12,0x41},{0x49,0x20,0,0x80,0,1},
            {0x49,0x40,0x80,0,0,0x21},{0x49,0x60,0x80,0,4,1},
            {0x49,0x80,0,0,2,1},{0x49,0xa0,0,2,0,5},
            {0x49,0xc0,0,0,0,1},{0x49,0xe0,0,0,0,2}};
        sends=0;tick=100;
        auto high=[&](std::span<const std::uint8_t> req,std::vector<std::uint8_t>& response,unsigned timeout)->int{
            if(sends>=8&&req[1]==0x14){++sends;tick+=10;response={0x49,0x14,1,0,123};return 0;}
            if(sends>=8)return campaignExchange(req,response,timeout);
            assert(req.size()==2&&req[0]==9&&req[1]==sends*32);
            const auto& page=pages[sends++];tick+=10;
            response.assign(page,page+6);return 0;
        };
        const auto all=discover_and_read_all_data(high,current,clock,1000);
        assert(sends==11&&all.availability.pages.size()==8&&all.observations.size()==3);
        assert(all.observations[0].info_type==2&&all.observations[1].info_type==6&&all.observations[2].info_type==0x14);
        const auto tx=extended?0x18da10f1u:0x7e0u,rx=extended?0x18daf110u:0x7e8u;
        for(const auto& report:{socket_data_campaign_report(all,tx,rx,500000,"can0"),
                                elm_data_campaign_report(all,tx,rx,extended?7:6)}){
            assert(report.find("\"unimplemented_info_types\":[23,26,41,65,91,97,118,151,175,190,255]")!=std::string::npos);
            assert(report.find("\"observed_count\":3")!=std::string::npos);
            assert(report.find("camarodiag-j1979-mode09-campaign-can-v4")!=std::string::npos);
        }
    }
    for(const std::uint8_t nrc:{0x11,0x22,0x31,0x33}){
        sends=0;tick=100;
        auto refusedExchange=[&](std::span<const std::uint8_t> req,std::vector<std::uint8_t>& response,unsigned timeout)->int{
            if(req[1]!=6)return campaignExchange(req,response,timeout);
            ++sends;tick+=10;response={0x7f,9,nrc};return 0;
        };
        const auto refused=discover_and_read_all_data(refusedExchange,current,clock,1000);
        assert(sends==3&&refused.observations.size()==2&&refused.observations[0].info_type==2&&
            refused.observations[1].info_type==6&&refused.observations[1].values.empty());
        assert(socket_data_campaign_report(refused,0x7e0,0x7e8,500000,"can0").find("campaign-can-v3")!=std::string::npos);
    }
    for(bool all_refused:{false,true}){
        sends=0;tick=100;
        auto early_refusal=[&](std::span<const std::uint8_t> req,std::vector<std::uint8_t>& response,unsigned timeout)->int{
            if(req[1]==2||(all_refused&&req[1]==6)){
                ++sends;tick+=10;response={0x7f,9,0x22};return 0;
            }
            return campaignExchange(req,response,timeout);
        };
        const auto batch=discover_and_read_all_data(early_refusal,current,clock,1000);
        assert(sends==3&&batch.observations.size()==2&&batch.observations[0].values.empty());
        assert(batch.observations[1].values.empty()==all_refused);
        assert(socket_data_campaign_report(batch,0x7e0,0x7e8,500000,"can0").find("campaign-can-v3")!=std::string::npos);
    }
    auto partial=campaign;partial.observations.pop_back();failed=false;
    try{(void)socket_data_campaign_report(partial,0x7e0,0x7e8,500000,"can0");}
    catch(const std::invalid_argument&){failed=true;}
    assert(failed);
    // Even when all received bytes arrive on time, the final result must
    // not escape a revoked or expired campaign. Cover zero implemented
    // InfoTypes as well as a campaign containing a decoded CVN.
    for(bool withData:{false,true}){
        sends=0;clockReads=0;active=true;failed=false;
        auto finalDeadline=[&]() -> std::uint64_t {
            ++clockReads;
            // The inventory has its own final check, before the enclosing
            // campaign performs its final clock sample.
            return clockReads>=(withData?7u:5u)?200u:100u;
        };
        auto finalExchange=[&](std::span<const std::uint8_t> req,
            std::vector<std::uint8_t>& response,unsigned)->int{
            ++sends;
            if(req[1]==0)response={0x49,0,static_cast<std::uint8_t>(withData?4:0x80),0,0,0};
            else {assert(withData&&req[1]==6);response={0x49,6,1,1,2,3,4};}
            return 0;
        };
        try{(void)discover_and_read_all_data(finalExchange,current,finalDeadline,100);}
        catch(const std::runtime_error&){failed=true;}
        assert(failed&&sends==(withData?2u:1u)&&clockReads==(withData?7u:5u));
    }
    // A context loss on the last positive or terminal negative reply
    // invalidates publication, without dispatching another request.
    for(bool refused:{false,true})for(bool campaign_mode:{false,true}){
        sends=0;tick=100;active=true;failed=false;
        const unsigned last=campaign_mode?3:2;
        auto final_revoked=[&](std::span<const std::uint8_t> req,
            std::vector<std::uint8_t>& response,unsigned timeout)->int{
            const auto rc=campaign_mode?campaignExchange(req,response,timeout):reply(req,response,timeout);
            if(sends==last){
                if(refused)response={0x7f,9,0x22};
                active=false;
            }
            return rc;
        };
        try{
            if(campaign_mode)(void)discover_and_read_all_data(final_revoked,current,clock,1000);
            else (void)discover_and_read_data(final_revoked,current,clock,1000,6);
        }catch(const std::runtime_error&){failed=true;}
        assert(failed&&sends==last);
    }
    return 0;
}
