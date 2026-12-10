#include "j1979_mode09_physical.hpp"
#include <cassert>
#include <cstdint>
#include <stdexcept>
#include <vector>
int main(){
    using namespace cd::j1979::mode09;
    std::uint64_t clock=100;
    bool active=true;
    unsigned sends=0;
    auto exchange=[&](std::span<const std::uint8_t> tx,
        std::vector<std::uint8_t>& rx,unsigned timeout)->int{
        assert(timeout>=1&&timeout<=2500);
        assert(tx.size()==2&&tx[0]==9&&tx[1]==sends*32);
        rx=(sends++==0)?
            std::vector<std::uint8_t>{0x49,0,0x80,0,0,1}:
            std::vector<std::uint8_t>{0x49,0x20,0x80,0,0,0};
        clock+=10;return 0;
    };
    auto found=discover_physical(exchange,[&]{return active;},[&]{return clock;},1000);
    assert(sends==2&&found.pages.size()==2);
    assert((found.supported==std::vector<std::uint8_t>{1,32,33}));
    const auto doc=socket_report(found,0x7e0,0x7e8,500000,"can0");
    assert(doc.find("\"source\":\"SOCKETCAN_PHYSICAL_LINK\"")!=std::string::npos);
    assert(doc.find("\"physical_vehicle_verified\":false")!=std::string::npos);
    assert(doc.find("\"page_count\":2")!=std::string::npos);
    const auto elm=elm_report(found,0x7e0,0x7e8,8);
    assert(elm.find("\"source\":\"ELM327_PHYSICAL_CAN_LINK\"")!=std::string::npos);
    assert(elm.find("\"requested_baud\":250000")!=std::string::npos);
    assert(elm.find("\"adapter\":\"ELM327:profile=8\"")!=std::string::npos);
    bool badProfile=false;
    try{(void)elm_report(found,0x7e0,0x7e8,7);}
    catch(const std::invalid_argument&){badProfile=true;}
    assert(badProfile);
    assert(physical_pair(0x7e0,0x7e8));
    assert(physical_pair(0x7e7,0x7ef));
    assert(physical_pair(0x18da10f1,0x18daf110));
    assert(physical_pair(0x18daeff1,0x18daf1ef));
    assert(!physical_pair(0x7df,0x7e8));
    assert(!physical_pair(0x7e0,0x7e9));
    assert(!physical_pair(0x18da10f1,0x18daf111));
    assert(!physical_pair(0x18daf0f1,0x18daf1f0));
    assert(!physical_pair(0x18da10f1,0x7e8));
    assert(!physical_pair(0x1fffffff,0x18daf110));
    Page canonical{};
    assert(decode("0900","4900A0000000",canonical));
    Capture uppercase{};
    uppercase.supported=canonical.types;
    uppercase.pages.push_back(canonical);
    assert(socket_report(uppercase,0x7e0,0x7e8,500000,"can0")
        .find("\"response_hex\":\"4900A0000000\"")!=std::string::npos);
    auto lowercase=uppercase;
    lowercase.pages.front().response_hex="4900a0000000";
    bool failed=false;
    try{(void)socket_report(lowercase,0x7e0,0x7e8,500000,"can0");}
    catch(const std::invalid_argument&){failed=true;}
    assert(failed);
    failed=false;
    auto tampered=found;tampered.supported[0]=99;
    try{(void)socket_report(tampered,0x7e0,0x7e8,500000,"can0");}
    catch(const std::invalid_argument&){failed=true;}
    assert(failed);
    clock=100;sends=0;active=false;failed=false;
    try{(void)discover_physical(exchange,[&]{return active;},[&]{return clock;},1000);}
    catch(const std::runtime_error&){failed=true;}
    assert(failed&&sends==0);
    clock=100;active=true;sends=0;failed=false;
    auto wrong=[&](std::span<const std::uint8_t>,std::vector<std::uint8_t>& rx,
        unsigned)->int{++sends;rx={0x49,0x20,0x80,0,0,0};return 0;};
    try{(void)discover_physical(wrong,[&]{return active;},[&]{return clock;},1000);}
    catch(const std::runtime_error&){failed=true;}
    assert(failed&&sends==1);
    clock=100;sends=0;failed=false;
    auto late=[&](std::span<const std::uint8_t>,std::vector<std::uint8_t>& rx,
        unsigned)->int{++sends;rx={0x49,0,0,0,0,0};clock=1500;return 0;};
    try{(void)discover_physical(late,[&]{return active;},[&]{return clock;},1000);}
    catch(const std::runtime_error&){failed=true;}
    assert(failed&&sends==1);
    // The exact deadline is expired, not an inclusive observation window.
    clock=100;sends=0;failed=false;
    auto boundary=[&](std::span<const std::uint8_t>,
        std::vector<std::uint8_t>& rx,unsigned)->int{
        ++sends;rx={0x49,0,0,0,0,0};clock=1100;return 0;
    };
    try{(void)discover_physical(boundary,[&]{return active;},
        [&]{return clock;},1000);}
    catch(const std::runtime_error&){failed=true;}
    assert(failed&&sends==1);
    clock=0;sends=0;failed=false;
    try{(void)discover_physical(exchange,[&]{return active;},[&]{return clock;},1000);}
    catch(const std::invalid_argument&){failed=true;}
    assert(failed&&sends==0);
    clock=100;sends=0;active=true;failed=false;
    auto lateExchange=[&](std::span<const std::uint8_t>,std::vector<std::uint8_t>& rx,unsigned limit)->int{
        ++sends;rx={0x49,0,0x80,0,0,0};clock+=limit;return 0;
    };
    try{(void)discover_physical(lateExchange,[&]{return active;},[&]{return clock;},10000);}
    catch(const std::runtime_error&){failed=true;}
    assert(failed&&sends==1);
    auto wrongPage=found;
    wrongPage.pages[0].request_hex="0920";wrongPage.pages[0].response_hex="492080000001";
    failed=false;
    try{(void)socket_report(wrongPage,0x7e0,0x7e8,500000,"can0");}
    catch(const std::invalid_argument&){failed=true;}
    assert(failed);
    // The bitmap arrived before the deadline. Reject expiration or
    // regression during final result construction without a further TX.
    for(bool regressed:{false,true}){
        clock=100;sends=0;active=true;failed=false;
        unsigned reads=0;
        auto final_clock=[&]()->std::uint64_t{
            if(++reads==4)return regressed?99u:1100u;
            return clock;
        };
        auto one=[&](std::span<const std::uint8_t> req,
            std::vector<std::uint8_t>& rx,unsigned)->int{
            assert(req[1]==0);++sends;rx={0x49,0,0x80,0,0,0};++clock;return 0;
        };
        try{(void)discover_physical(one,[&]{return active;},final_clock,1000);}
        catch(const std::runtime_error&){failed=true;}
        assert(failed&&sends==1&&reads==4);
    }
    return 0;
}
