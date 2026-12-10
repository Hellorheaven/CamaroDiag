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
    check(session.exchange("ATSP5",v)=="?\r>");
    check(session.exchange("ATCAF0",v)=="?\r>");
    check(session.exchange(std::string(513,'A'),v)=="?\r>");
    check(session.exchange("ATZ",v).find("ELM327")!=std::string::npos);
    check(session.exchange("ATDPN",v)=="ATDPN\rA6\r>");
}
