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
        check(names.exchange("0900",two)==engine+"064900554BC000\r"+tcm+"06490000400000\r>");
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
    check(names.exchange("0900",two)=="490001FFDE0000\r>");
    check(names.exchange("090A",two)=="490A0145434D31\r490A022D53494D\r490A03554C4154\r490A0445442045\r490A05434D0000\r>");


    for(bool diesel:{false,true}){
        ElmSession counters;Vehicle fixture;fixture.research_diesel=diesel;
        counters.exchange("ATE0",fixture);counters.exchange("ATS0",fixture);
        const std::string type=diesel?"0B":"08";
        for(unsigned protocol=1;protocol<=9;++protocol){
            check(counters.exchange("ATSP"+std::to_string(protocol),fixture)=="OK\r>");
            auto result=counters.exchange("09"+type,fixture);
            if(protocol<=5){
                check(counters.exchange("0900",fixture)==(diesel?"490001FEFE0000\r>":"490001FFDE0000\r>"));
                check(counters.exchange("0907",fixture)==(diesel?"490709\r>":"490708\r>"));
                std::string expected="49"+type+"019C400078\r49"+type+"02000C0006\r49"+type+"0300010000";
                for(int i=4;i<=(diesel?9:8);++i)expected+="\r49"+type+"0"+std::to_string(i)+"00000000";
                check(result==expected+"\r>");
            }else{
                check(counters.exchange("0900",fixture)==(diesel?"4900546BC000\r>":"4900554BC000\r>"));
                check(result==(diesel?
                    "027\r0: 490B129C4000\r1: 78000C00060001\r2: 00000000000000\r3: 00000000000000\r4: 00000000000000\r5: 0000000000\r>":
                    "023\r0: 4908109C4000\r1: 78000C00060001\r2: 00000000000000\r3: 00000000000000\r4: 00000000000000\r5: 00\r>"));
            }
            check(counters.exchange(diesel?"0908":"090B",fixture)=="NO DATA\r>");
        }
    }


    ElmSession filtering;
    Vehicle pairs;pairs.transmission=true;pairs.speed_kmh=60;
    filtering.exchange("ATE0",pairs);filtering.exchange("ATS0",pairs);filtering.exchange("ATH1",pairs);
    for(unsigned protocol=6;protocol<=9;++protocol){
        const bool extended=protocol%2!=0;
        const std::string engine=extended?"18DAF110":"7E8",tcm=extended?"18DAF111":"7E9";
        const std::string wildcard=extended?"18DAF11X":"7EX";
        const auto all=engine+"03410D3C\r"+tcm+"03410D3C\r>";
        filtering.exchange("ATSP"+std::to_string(protocol),pairs);
        check(filtering.exchange("ATCS",pairs)=="T:00 R:00\r>");
        check(filtering.exchange("ATCRA"+wildcard,pairs)=="OK\r>");
        check(filtering.exchange("010D",pairs)==all);
        check(filtering.exchange("ATCRA"+tcm,pairs)=="OK\r>");
        check(filtering.exchange("010D",pairs)==tcm+"03410D3C\r>");
        check(filtering.exchange(extended?"ATCRA28DAF11X":"ATCRA8EX",pairs)=="?\r>");
        check(filtering.exchange("010D",pairs)==tcm+"03410D3C\r>");
        check(filtering.exchange("ATAR",pairs)=="OK\r>");
        check(filtering.exchange("010D",pairs)==all);
        filtering.exchange(extended?"ATSH18DA10F1":"ATSH7E0",pairs);
        check(filtering.exchange("ATCRA"+wildcard,pairs)=="OK\r>");
        check(filtering.exchange("010D",pairs)==engine+"03410D3C\r>");
    }
    filtering.exchange("ATSP3",pairs);
    check(filtering.exchange("ATCS",pairs)=="?\r>");
    check(filtering.exchange("ATCRA7EX",pairs)=="?\r>");
    check(filtering.exchange("ATAR",pairs)=="OK\r>");


    for(unsigned protocol=1;protocol<=9;++protocol){
        ElmSession faults;Vehicle vehicle;vehicle.rpm=1500;vehicle.transmission=true;
        faults.exchange("ATE0",vehicle);faults.exchange("ATS0",vehicle);
        check(faults.exchange("ATSP"+std::to_string(protocol),vehicle)=="OK\r>");
        for(auto fault:{cd::sim::Fault::NoData,cd::sim::Fault::BusError,cd::sim::Fault::UnableToConnect,cd::sim::Fault::Stopped}){
            vehicle.fault=fault;
            std::string expected=fault==cd::sim::Fault::NoData?"NO DATA":fault==cd::sim::Fault::BusError?"BUS ERROR":
                fault==cd::sim::Fault::UnableToConnect?"UNABLE TO CONNECT":"STOPPED";
            expected+="\r>";
            check(faults.exchange("010C",vehicle)==expected);
            check(faults.exchange("",vehicle)==expected);
            check(faults.exchange("0802",vehicle)==expected);
            check(faults.exchange("ATDPN",vehicle)==std::to_string(protocol)+"\r>");
            check(faults.exchange("INVALID",vehicle)=="?\r>");
            vehicle.fault=cd::sim::Fault::None;
            check(faults.exchange("010C",vehicle)=="410C1770\r>");
            check(faults.exchange("0802",vehicle)=="NO DATA\r>");
        }
    }


    {
        ElmSession elm;Vehicle v;
        elm.exchange("ATE0",v);
        for(auto c:{"STI","STDI","STMFR","STP33","STPR","STPBRR"})check(elm.exchange(c,v)=="?\r>");
        ElmSession stn(0,true);
        stn.exchange("ATE0",v);stn.exchange("ATS0",v);
        check(stn.exchange("STI",v)=="STN SIMULATION ONLY\r>");
        check(stn.exchange("STDI",v)=="CamaroDiag virtual STN interface\r>");
        check(stn.exchange("STMFR",v)=="CamaroDiag\r>");
        check(stn.exchange("STPBRR",v)=="?\r>");
        const std::string presets[]={"11","12","22","24","25","33","34","35","36"};
        const std::string rates[]={"41600","10400","10400","10400","10400","500000","500000","250000","250000"};
        for(unsigned i=0;i<9;++i){
            check(stn.exchange("STP"+presets[i],v)=="OK\r>");
            check(stn.exchange("STPR",v)==presets[i]+"\r>");
            check(stn.exchange("STPBRR",v)==rates[i]+"\r>");
            check(stn.exchange("ATDPN",v)==std::to_string(i+1)+"\r>");
            check(stn.exchange("010C",v)=="410C0C80\r>");
            for(auto c:{"STP31","STP32","STP51","STP63","STPBR125000","STSN","STSDI TEST","STPX","STSLX"}){
                check(stn.exchange(c,v)=="?\r>");
                check(stn.exchange("STPR",v)==presets[i]+"\r>");
            }
            check(stn.exchange("0803",v)=="NO DATA\r>");
        }
        ElmSession fixed(7,true);
        fixed.exchange("ATE0",v);
        check(fixed.exchange("STP33",v)=="?\r>");
        check(fixed.exchange("STP34",v)=="OK\r>");
        check(fixed.exchange("STPR",v)=="34\r>");
        fixed.exchange("ATZ",v);fixed.exchange("ATE0",v);
        check(fixed.exchange("STP35",v)=="?\r>");
        check(fixed.exchange("ATDPN",v)=="A7\r>");
    }


    {
        ElmSession info;Vehicle v;
        info.exchange("ATE0",v);info.exchange("ATS0",v);
        for(unsigned protocol=1;protocol<=9;++protocol){
            check(info.exchange("ATSP"+std::to_string(protocol),v)=="OK\r>");
            if(protocol<=5){
                check(info.exchange("090C",v)=="490C05\r>");
                check(info.exchange("090D",v)=="490D0100000000\r490D0200000000\r490D0353494D2D\r490D044543552D\r490D0530303031\r>");
                check(info.exchange("090E",v)=="490E05\r>");
                check(info.exchange("090F",v)=="490F0100000000\r490F0200000000\r490F0353494D2D\r490F045245472D\r490F0530303031\r>");
                for(auto command:{"0910","0911","0912"})check(info.exchange(command,v)=="NO DATA\r>");
            }else{
                check(info.exchange("090D",v)=="014\r0: 490D01000000\r1: 000053494D2D45\r2: 43552D30303031\r>");
                check(info.exchange("090F",v)=="014\r0: 490F01000000\r1: 000053494D2D52\r2: 45472D30303031\r>");
                check(info.exchange("0910",v)=="49100102\r>");
                check(info.exchange("0911",v)=="00E\r0: 491101475452\r1: 5F3030312E3030\r2: 32\r>");
                check(info.exchange("0912",v)=="4912010956\r>");
                check(info.exchange("090C",v)=="NO DATA\r>");
                check(info.exchange("090E",v)=="NO DATA\r>");
            }
        }
    }

}
