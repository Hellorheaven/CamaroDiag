#include "j1979_mode06_physical.hpp"
#include "native_json.hpp"
#include <cassert>
#include <cstdint>
#include <stdexcept>
#include <string>
#include <vector>

using cd::j1979::mode06::Capture;
using cd::j1979::mode06::discover_and_read;
using cd::j1979::mode06::socket_report;

int main() {
    std::uint64_t now=10000;
    bool current=true;
    unsigned requests=0;
    const std::vector<std::vector<std::uint8_t>> replies{
        {0x46,0,0x80,0,0,1},{0x46,0x20,0x80,0,0,0},
        {0x46,0x21,0x80,0x24,0,100,0,0,0,200}
    };
    auto exchange=[&](std::span<const std::uint8_t> request,
        std::vector<std::uint8_t>& response,unsigned timeout)->int{
        assert(timeout<=2500&&timeout>0);
        assert(requests<replies.size());
        assert(request.size()==2&&request[0]==6);
        assert(request[1]==(requests==0?0:requests==1?0x20:0x21));
        response=replies[requests++];
        now+=2;
        return 0;
    };
    auto capture=discover_and_read(exchange,[&]{return current;},
        [&]{return now;},10000,0x21);
    assert(requests==3&&capture.pages.size()==2&&capture.tests.size()==1);
    assert(capture.tests[0].encoded_value==100&&capture.tests[0].scaled);
    const auto report=socket_report(capture,0x7e0,0x7e8,500000,"can0");
    const auto parsed=cd::json::parse_report(report);
    assert(parsed.at("schema").string()=="camarodiag-j1979-mode06-read-can-v1");
    assert(parsed.at("selected_mid").unsigned_integer()==33);
    assert(parsed.at("records").array().size()==1);
    assert(parsed.at("availability").array().size()==2);
    assert(parsed.at("records").array()[0].at("scaled").at("unit").string()=="count");
    assert(parsed.at("monitor_verdict").null());
    assert(!parsed.at("physical_vehicle_verified").boolean());

    const auto elm=cd::json::parse_report(cd::j1979::mode06::elm_report(capture,0x7e0,0x7e8,6));
    assert(elm.at("source").string()=="ELM327_PHYSICAL_CAN_LINK");
    assert(elm.at("requested_baud").unsigned_integer()==500000);
    assert(elm.at("adapter").string()=="ELM327:profile=6");
    assert(cd::json::parse_report(cd::j1979::mode06::elm_report(capture,0x18da10f1,0x18daf110,9))
        .at("requested_baud").unsigned_integer()==250000);
    for(const auto profile:{0u,5u,7u,9u,10u}){
        bool invalid=false;
        try{(void)cd::j1979::mode06::elm_report(capture,0x7e0,0x7e8,profile);}
        catch(const std::invalid_argument&){invalid=true;}
        assert(invalid);
    }
    requests=0;now=10000;
    const auto inventory=cd::j1979::mode06::discover_physical(exchange,[&]{return current;},
        [&]{return now;},10000);
    assert(requests==2&&inventory.pages.size()==2&&inventory.tests.empty()&&inventory.selected_mid==0);
    const auto inv=cd::json::parse(cd::j1979::mode06::socket_inventory_report(inventory,0x7e0,0x7e8,500000,"can0"));
    assert(inv.at("page_count").unsigned_integer()==2&&inv.at("monitor_verdict").null());
    assert(inv.at("supported_mids").array().size()==inventory.supported.size());
    bool invalidInventory=false;
    try{(void)cd::j1979::mode06::socket_inventory_report(capture,0x7e0,0x7e8,500000,"can0");}
    catch(const std::invalid_argument&){invalidInventory=true;}
    assert(invalidInventory);
    auto changed=capture;
    changed.tests[0].encoded_value=101;
    bool rejected=false;
    try{socket_report(changed,0x7e0,0x7e8,500000,"can0");}
    catch(const std::invalid_argument&){rejected=true;}
    assert(rejected);
    changed=capture;changed.pages[1].response_hex="462000000000";
    rejected=false;
    try{socket_report(changed,0x7e0,0x7e8,500000,"can0");}
    catch(const std::invalid_argument&){rejected=true;}
    assert(rejected);
    rejected=false;
    try{socket_report(capture,0x7df,0x7e8,500000,"can0");}
    catch(const std::invalid_argument&){rejected=true;}
    assert(rejected);

    requests=0;now=10000;
    auto missing=[&](std::span<const std::uint8_t> request,
        std::vector<std::uint8_t>& response,unsigned)->int{
        assert(request[1]==0&&requests==0);requests++;
        response={0x46,0,0x80,0,0,0};return 0;
    };
    rejected=false;
    try{discover_and_read(missing,[&]{return current;},[&]{return now;},10000,0x21);}
    catch(const std::invalid_argument&){rejected=true;}
    assert(rejected&&requests==1);

    requests=0;now=10000;
    auto cancel=[&](std::span<const std::uint8_t>,
        std::vector<std::uint8_t>& response,unsigned)->int{
        requests++;response={0x46,0,0x80,0,0,1};current=false;return 0;
    };
    rejected=false;
    try{discover_and_read(cancel,[&]{return current;},[&]{return now;},10000,0x21);}
    catch(const std::runtime_error&){rejected=true;}
    assert(rejected&&requests==1);current=true;

    requests=0;now=10000;
    auto oversized=[&](std::span<const std::uint8_t>,
        std::vector<std::uint8_t>& response,unsigned)->int{
        requests++;response.assign(4096,0x46);return 0;
    };
    rejected=false;
    try{discover_and_read(oversized,[&]{return current;},[&]{return now;},10000,0x21);}
    catch(const std::invalid_argument&){rejected=true;}
    assert(rejected&&requests==1);

    requests=0;now=10000;
    auto late=[&](std::span<const std::uint8_t>,
        std::vector<std::uint8_t>& response,unsigned)->int{
        requests++;response={0x46,0,0x80,0,0,0};now+=10000;return 0;
    };
    rejected=false;
    try{discover_and_read(late,[&]{return current;},[&]{return now;},10000,0x21);}
    catch(const std::runtime_error&){rejected=true;}
    assert(rejected&&requests==1);
    requests=0;now=10000;current=true;rejected=false;
    auto lateExchange=[&](std::span<const std::uint8_t>,std::vector<std::uint8_t>& response,unsigned limit)->int{
        ++requests;response={0x46,0,0x80,0,0,0};now+=limit;return 0;
    };
    try{(void)cd::j1979::mode06::discover_physical(lateExchange,[&]{return current;},[&]{return now;},10000);}
    catch(const std::runtime_error&){rejected=true;}
    assert(rejected&&requests==1);

    // All advertised non-page MIDs share one support inventory and deadline.
    requests=0;now=10000;
    const std::vector<std::vector<std::uint8_t>> campaignReplies{
        {0x46,0,0x80,0,0,1},{0x46,0x20,0x80,0,0,0},
        {0x46,1,0x80,0x24,0,100,0,0,0,200},
        {0x46,0x21,0x81,0x24,0,101,0,0,0,200}
    };
    auto all=[&](std::span<const std::uint8_t> request,
        std::vector<std::uint8_t>& response,unsigned)->int{
        assert(requests<campaignReplies.size()&&request.size()==2&&request[0]==6);
        response=campaignReplies[requests++];
        assert(request[1]==response[1]);now+=1;return 0;
    };
    const auto campaign=cd::j1979::mode06::discover_and_read_all(all,[&]{return current;},[&]{return now;},10000);
    assert(requests==4&&campaign.observations.size()==2);
    assert(campaign.observations[0].mid==1&&campaign.observations[1].mid==0x21);
    const auto one=cd::j1979::mode06::select_observation(campaign,0x21);
    assert(one.tests.size()==1&&one.tests[0].encoded_value==101);
    for(unsigned variant=0;variant<5;++variant){
        auto forged=campaign;
        switch(variant){
            case 0:forged.inventory.pages.clear();break;
            case 1:forged.inventory.pages[0].response_hex="460000000000";break;
            case 2:forged.inventory.pages[0].next=false;break;
            case 3:forged.inventory.pages[1].base_mid=0x40;break;
            case 4:forged.inventory.supported.push_back(0x22);break;
        }
        bool invalid_inventory=false;
        try{(void)cd::j1979::mode06::select_observation(forged,0x21);}
        catch(const std::invalid_argument&){invalid_inventory=true;}
        assert(invalid_inventory);
    }

    const auto batch=cd::json::parse(cd::j1979::mode06::socket_campaign_report(campaign,0x7e0,0x7e8,500000,"can0"));
    assert(batch.at("monitor_count").unsigned_integer()==2&&batch.at("record_count").unsigned_integer()==2);
    auto invalid=campaign;invalid.observations.pop_back();rejected=false;
    try{(void)cd::j1979::mode06::socket_campaign_report(invalid,0x7e0,0x7e8,500000,"can0");}
    catch(const std::invalid_argument&){rejected=true;}
    assert(rejected);
    requests=0;now=10000;rejected=false;
    auto revoked=[&](std::span<const std::uint8_t> request,std::vector<std::uint8_t>& response,unsigned timeout){
        const auto rc=all(request,response,timeout);if(requests==3)current=false;return rc;
    };
    try{(void)cd::j1979::mode06::discover_and_read_all(revoked,[&]{return current;},[&]{return now;},10000);}
    catch(const std::runtime_error&){rejected=true;}
    assert(rejected&&requests==3);current=true;
    // The final successful-looking RX does not qualify if its route was
    // revoked before the exchange returned. Exercise all three public paths.
    for(unsigned operation=0;operation<3;++operation){
        requests=0;now=10000;current=true;rejected=false;
        const unsigned last=operation==0?2:operation==1?3:4;
        auto final_revoked=[&](std::span<const std::uint8_t> request,
            std::vector<std::uint8_t>& response,unsigned timeout){
            const auto rc=operation==2?all(request,response,timeout):exchange(request,response,timeout);
            if(requests==last)current=false;
            return rc;
        };
        try{
            if(operation==0)(void)cd::j1979::mode06::discover_physical(final_revoked,[&]{return current;},[&]{return now;},10000);
            else if(operation==1)(void)discover_and_read(final_revoked,[&]{return current;},[&]{return now;},10000,0x21);
            else (void)cd::j1979::mode06::discover_and_read_all(final_revoked,[&]{return current;},[&]{return now;},10000);
        }catch(const std::runtime_error&){rejected=true;}
        assert(rejected&&requests==last);
    }
    // Final response arrived within the exchange limit, but result
    // assembly consumed the last part of the full campaign budget.
    // The final sample must also reject a regressing clock.
    for(unsigned operation=0;operation<3;++operation)for(bool regressed:{false,true}){
        requests=0;now=10000;current=true;rejected=false;
        unsigned reads=0;
        const unsigned last=operation==0?2:operation==1?3:4;
        auto final_clock=[&]()->std::uint64_t{
            if(++reads==2*last+2)return regressed?9999u:20000u;
            return now;
        };
        try{
            if(operation==0)(void)cd::j1979::mode06::discover_physical(exchange,[&]{return current;},final_clock,10000);
            else if(operation==1)(void)discover_and_read(exchange,[&]{return current;},final_clock,10000,0x21);
            else (void)cd::j1979::mode06::discover_and_read_all(all,[&]{return current;},final_clock,10000);
        }catch(const std::runtime_error&){rejected=true;}
        assert(rejected&&requests==last&&reads==2*last+2);
    }
    return 0;
}
