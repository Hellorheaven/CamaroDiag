#include "elm_session.hpp"
#include <stdexcept>
#include <string>
using cd::sim::ElmSession;
using cd::sim::Vehicle;
static void check(bool ok){if(!ok)throw std::runtime_error("simulator regression");}
int main(){
    ElmSession session;Vehicle v;
    check(session.exchange("ATZ",v)=="ATZ\rELM327 v1.5\r>");
    check(session.exchange("ATE0",v)=="ATE0\rOK\r>");
    check(session.exchange("ATS0",v)=="OK\r>");
    check(session.exchange("010C",v)=="410C0C80\r>");
    check(session.exchange("01 0C 1",v)=="410C0C80\r>");
    check(session.exchange("0105F",v)=="410582\r>");
    for(auto c:{"010C0","09021","08021","08031","3101E0031"})check(session.exchange(c,v)=="?\r>");
    v.rpm=1200;check(session.exchange("010C",v)=="410C12C0\r>");
    check(session.exchange("0105",v)=="410582\r>");
    check(session.exchange("0800",v)=="480000000000\r>");
    v.research_diesel=true;
    check(session.exchange("0800",v)=="4800E0000000\r>");
    check(session.exchange("08001",v)=="4800E0000000\r>");
    for(auto c:{"0802","0803","08030000000000","04","3101E003","2701","340000","3600"})
        check(session.exchange(c,v)=="NO DATA\r>");
    check(session.exchange("ATH1",v)=="OK\r>");
    check(session.exchange("010C",v)=="7E804410C12C0\r>");
    check(session.exchange("ATSH7E1",v)=="OK\r>");
    check(session.exchange("010C",v)=="NO DATA\r>");
    check(session.exchange("ATSH7E0",v)=="OK\r>");
    check(session.exchange("0902",v).find("7E81014490201")!=std::string::npos);
    check(session.exchange("ATSP7",v)=="OK\r>");
    check(session.exchange("ATDPN",v)=="7\r>");
    check(session.exchange("010C",v)=="18DAF11004410C12C0\r>");
    check(session.exchange("ATCRA18DAF111",v)=="OK\r>");
    check(session.exchange("010C",v)=="NO DATA\r>");
    check(session.exchange("ATCRA",v)=="OK\r>");
    check(session.exchange("ATSHDA10F1",v)=="OK\r>");
    check(session.exchange("0902",v).find("18DAF1101014490201")!=std::string::npos);
    check(session.exchange("ATSP8",v)=="OK\r>");
    check(session.exchange("ATDPN",v)=="8\r>");
    check(session.exchange("010C",v)=="7E804410C12C0\r>");
    check(session.exchange("ATTPA9",v)=="OK\r>");
    check(session.exchange("ATDPN",v)=="A9\r>");
    check(session.exchange("0803",v)=="NO DATA\r>");
    for(int protocol=1;protocol<=5;++protocol){
        check(session.exchange("ATSP"+std::to_string(protocol),v)=="OK\r>");
        check(session.exchange("ATH0",v)=="OK\r>");
        check(session.exchange("010C",v)=="410C12C0\r>");
        check(session.exchange("0901",v)=="490105\r>");
        check(session.exchange("0902",v).find("49020100000031\r490202") == 0);
        check(session.exchange("08000000000000",v)=="480000E0000000\r>");
        check(session.exchange("04",v)=="NO DATA\r>");
        check(session.exchange("0803",v)=="NO DATA\r>");
        v.engine_dtc=true;
        check(session.exchange("03",v)=="43030000000000\r>");
        check(session.exchange("ATH1",v)=="OK\r>");
        const auto expected=protocol==1?"416B10410C12C0":protocol<=3?"486B10410C12C0":"84F110410C12C0";
        check(session.exchange("010C",v).rfind(expected,0)==0);
    }
    check(session.exchange("ATSP6",v)=="OK\r>");
    v.speed_kmh=60;v.transmission=true;
    check(session.exchange("010D",v)=="7E803410D3C\r7E903410D3C\r>");
    check(session.exchange("010D1",v)=="7E803410D3C\r>");
    check(session.exchange("03",v)=="7E80443010300\r7E9024300\r>");
    check(session.exchange("ATSP7",v)=="OK\r>");
    check(session.exchange("010D",v)=="18DAF11003410D3C\r18DAF11103410D3C\r>");
    check(session.exchange("ATCRA18DAF111",v)=="OK\r>");
    check(session.exchange("010D",v)=="18DAF11103410D3C\r>");
    check(session.exchange("0803",v)=="NO DATA\r>");
    v.research_diesel=false;v.transmission=false;v.engine_dtc=true;
    check(session.exchange("ATSP3",v)=="OK\r>");
    check(session.exchange("ATH0",v)=="OK\r>");
    check(session.exchange("050001",v)=="45000188000000\r>");
    check(session.exchange("050501",v)=="450501283264\r>");
    check(session.exchange("0601",v)=="46010100010002\r>");
    check(session.exchange("020C00",v)=="420C000C80\r>");
    check(session.exchange("ATSP6",v)=="OK\r>");
    check(session.exchange("050001",v)=="NO DATA\r>");
    check(session.exchange("0601",v)=="00A\r0: 460101240064\r1: 000000C8\r>");
    check(session.exchange("020200",v)=="4202000300\r>");
    v.engine_dtc=false;
    check(session.exchange("020C00",v)=="NO DATA\r>");
    check(session.exchange("ATCAF0",v)=="?\r>");
    check(session.exchange(std::string(513,'A'),v)=="?\r>");
    check(session.exchange("ATZ",v).find("ELM327")!=std::string::npos);
    check(session.exchange("ATDPN",v)=="ATDPN\rA6\r>");
    for(unsigned protocol=1;protocol<=9;++protocol){
        ElmSession fixed(protocol);
        fixed.exchange("ATE0",v);
        check(fixed.exchange("ATDPN",v)=="A"+std::to_string(protocol)+"\r>");
        for(unsigned n=1;n<=9;++n){
            const auto response=fixed.exchange("ATSP"+std::to_string(n),v);
            check(response==(n==protocol?"OK\r>":"?\r>"));
        }
        check(fixed.exchange("ATSP0",v)=="OK\r>");
        check(fixed.exchange("ATDPN",v)=="A"+std::to_string(protocol)+"\r>");
        fixed.exchange("ATZ",v);fixed.exchange("ATE0",v);
        check(fixed.exchange("ATDPN",v)=="A"+std::to_string(protocol)+"\r>");
    }
    bool invalid=false;
    try{ElmSession unsupported(10);}catch(const std::invalid_argument&){invalid=true;}
    check(invalid);


    ElmSession names;
    Vehicle two;two.transmission=true;
    names.exchange("ATE0",two);names.exchange("ATS0",two);names.exchange("ATH1",two);
    for(unsigned protocol=6;protocol<=9;++protocol){
        names.exchange("ATSP"+std::to_string(protocol),two);
        const std::string engine=protocol%2?"18DAF110":"7E8",tcm=protocol%2?"18DAF111":"7E9";
        check(names.exchange("0900",two)==engine+"06490052400000\r"+tcm+"06490000400000\r>");
        const auto e=engine+"1017490A0145434D\r"+engine+"21312D53494D554C\r"+
            engine+"2241544544204543\r"+engine+"234D0000";
        const auto t=tcm+"1017490A0154434D\r"+tcm+"21312D53494D554C\r"+
            tcm+"2241544544205443\r"+tcm+"234D0000";
        check(names.exchange("090A",two)==e+"\r"+t+"\r>");
        names.exchange("ATCRA"+tcm,two);
        check(names.exchange("090A",two)==t+"\r>");
        check(names.exchange("090A1",two)=="?\r>");
    }
    names.exchange("ATSP3",two);names.exchange("ATH0",two);
    check(names.exchange("0900",two)=="490001FC000000\r>");
    check(names.exchange("090A",two)=="NO DATA\r>");

}
