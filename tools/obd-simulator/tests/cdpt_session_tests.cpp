#include "cdpt_session.hpp"
#include <iostream>
#include <stdexcept>
using namespace cd::sim;
void check(bool value){if(!value)throw std::runtime_error("CDPT/1 assertion failed");}
int main(){
    try{
        Vehicle v;v.transmission=true;v.speed_kmh=60;
        for(unsigned n=6;n<=9;++n){
            CdptSession s(n);
            auto cmd=[&](const std::string& c){return s.exchange(c,v);};
            const bool ext=n%2!=0;
            const std::string connect=std::string("CONNECT 6 ")+(ext?"29 ":"11 ")+(n<=7?"500000":"250000");
            const std::string functional=ext?"18DB33F1":"000007DF",ecm=ext?"18DAF110":"000007E8",tcm=ext?"18DAF111":"000007E9",physical=ext?"18DA11F1":"000007E1";
            check(cmd("HELLO")=="OK CDPT/1 SYNTHETIC ISO15765\r>");
            check(cmd(connect)=="ERR_DEVICE_NOT_OPEN\r>");
            check(cmd("OPEN")=="OK\r>");
            check(cmd("OPEN")=="ERR_DEVICE_IN_USE\r>");
            check(cmd("CONNECT 5 11 500000")=="ERR_NOT_SUPPORTED\r>");
            check(cmd("CONNECT 6 11 125000")=="ERR_INVALID_CONFIGURATION\r>");
            check(cmd(connect)=="OK\r>");
            check(cmd(connect)=="ERR_CHANNEL_IN_USE\r>");
            check(cmd("WRITE "+functional+" 010D")=="ERR_NO_FLOW_CONTROL\r>");
            check(cmd("FILTER 000007EA")=="ERR_INVALID_FILTER\r>");
            check(cmd("FILTER "+ecm)=="OK\r>");
            // Synthetic volatile RAM scratch DID: physical ECM only.
            const std::string engineTx=ext?"18DA10F1":"000007E0";
            check(cmd("WRITE "+functional+" 22F1A0")=="ERR_INVALID_ADDRESS\r>");
            check(cmd("WRITE "+physical+" 2EF1A05AA5")=="ERR_INVALID_ADDRESS\r>");
            check(cmd("WRITE "+engineTx+" 2EF1A05A")=="ERR_NOT_SUPPORTED\r>");
            check(cmd("WRITE "+engineTx+" 22F1A0")=="OK\r>");
            check(cmd("READ")=="OK "+ecm+" 62F1A00000\r>");
            check(cmd("WRITE "+engineTx+" 2EF1A05AA5")=="OK\r>");
            check(cmd("READ")=="OK "+ecm+" 6EF1A0\r>");
            check(cmd("WRITE "+engineTx+" 22F1A0")=="OK\r>");
            check(cmd("READ")=="OK "+ecm+" 62F1A05AA5\r>");
            check(cmd("WRITE "+engineTx+" 2EF1A00000")=="OK\r>");
            check(cmd("READ")=="OK "+ecm+" 6EF1A0\r>");
            check(cmd("WRITE "+engineTx+" 22F1A0")=="OK\r>");
            check(cmd("READ")=="OK "+ecm+" 62F1A00000\r>");
            v.fault=Fault::NoData;
            check(cmd("WRITE "+engineTx+" 2EF1A0BEEF")=="OK\r>");
            check(cmd("READ")=="ERR_BUFFER_EMPTY\r>");
            v.fault=Fault::BusError;
            check(cmd("WRITE "+engineTx+" 2EF1A0BEEF")=="ERR_FAILED\r>");
            v.fault=Fault::None;
            check(cmd("WRITE "+engineTx+" 22F1A0")=="OK\r>");
            check(cmd("READ")=="OK "+ecm+" 62F1A00000\r>");

            check(cmd("WRITE "+functional+" 010D")=="OK\r>");
            check(cmd("READ")=="OK "+ecm+" 410D3C\r>");
            check(cmd("READ")=="ERR_BUFFER_EMPTY\r>");
            check(cmd("FILTER "+tcm)=="OK\r>");
            check(cmd("WRITE "+functional+" 010D")=="OK\r>");
            check(cmd("READ")=="OK "+ecm+" 410D3C\r>");
            check(cmd("READ")=="OK "+tcm+" 410D3C\r>");
            check(cmd("WRITE "+physical+" 010D")=="OK\r>");
            check(cmd("READ")=="OK "+tcm+" 410D3C\r>");
            for(auto request:{"04","0801","0802","0803","2701","3101","340000","3600","ATZ","010C1"})
                check(cmd("WRITE "+functional+" "+request)=="ERR_NOT_SUPPORTED\r>");
            check(cmd("WRITE 000007EA 010C")=="ERR_INVALID_ADDRESS\r>");
            check(cmd("READ")=="ERR_BUFFER_EMPTY\r>");
            check(cmd("WRITE "+functional+" 0902")=="OK\r>");
            check(cmd("READ")=="OK "+ecm+" 4902013147315A5A5A5A5A304330303030303031\r>");
            check(cmd("READ")=="ERR_BUFFER_EMPTY\r>");
            check(cmd("WRITE "+functional+" 010D")=="OK\r>");
            check(cmd("DISCONNECT")=="OK\r>");
            check(cmd("READ")=="ERR_CHANNEL_NOT_OPEN\r>");
            check(cmd(connect)=="OK\r>");
            check(cmd("WRITE "+functional+" 010D")=="ERR_NO_FLOW_CONTROL\r>");
            check(cmd("READ")=="ERR_BUFFER_EMPTY\r>");
            check(cmd("CLOSE")=="OK\r>");
            check(cmd("READ")=="ERR_DEVICE_NOT_OPEN\r>");
        }
        for(unsigned n=1;n<=5;++n){
            CdptSession legacy(n);
            auto cmd=[&](const std::string& c){return legacy.exchange(c,v);};
            auto header=[&](const std::string& pdu){return n==1?"616AF1":n<=3?"686AF1":"C"+std::to_string(pdu.size()/2)+"33F1";};
            auto write=[&](const std::string& pdu){return cmd("WRITE_LEGACY "+header(pdu)+" "+pdu);};
            auto prefix=[&](const std::string& source,unsigned size){return (n==1?"416B":n<=3?"486B":"8"+std::to_string(size)+"F1")+source;};
            const auto connect="CONNECT_LEGACY "+std::to_string(n);
            check(cmd("CAPS")=="OK ISO15765 LEGACY_LOGICAL NO_PHYSICAL_INIT\r>");
            check(cmd(connect)=="ERR_DEVICE_NOT_OPEN\r>");
            check(cmd("OPEN")=="OK\r>");
            check(cmd("CONNECT_LEGACY 0")=="ERR_INVALID_CONFIGURATION\r>");
            check(cmd("CONNECT_LEGACY 0"+std::to_string(n))=="ERR_INVALID_CONFIGURATION\r>");
            check(cmd("CONNECT 6 11 500000")=="ERR_INVALID_CONFIGURATION\r>");
            check(cmd(connect)=="OK\r>");
            check(cmd(connect)=="ERR_CHANNEL_IN_USE\r>");
            check(write("010D")=="ERR_INVALID_FILTER\r>");
            check(cmd("FILTER 000007E8")=="ERR_INVALID_FILTER\r>");
            check(cmd("FILTER 10")=="OK\r>");
            check(write("010D")=="OK\r>");
            check(cmd("READ")=="OK LEGACY "+prefix("10",3)+" 410D3C\r>");
            check(cmd("READ")=="ERR_BUFFER_EMPTY\r>");
            check(cmd("FILTER 11")=="OK\r>");
            check(write("010D")=="OK\r>");
            check(cmd("READ")=="OK LEGACY "+prefix("10",3)+" 410D3C\r>");
            check(cmd("READ")=="OK LEGACY "+prefix("11",3)+" 410D3C\r>");
            check(cmd("READ")=="ERR_BUFFER_EMPTY\r>");
            check(cmd("WRITE 000007DF 010D")=="ERR_NOT_SUPPORTED\r>");
            check(cmd("WRITE_LEGACY 000000 010D")=="ERR_INVALID_ADDRESS\r>");
            for(auto request:{"04","0802","0803","2701","3101","08030000000000"})
                check(write(request)=="ERR_NOT_SUPPORTED\r>");
            check(write("0902")=="OK\r>");
            std::string body;
            for(unsigned seq=1;seq<=5;++seq){
                const auto record=cmd("READ");
                const auto start="OK LEGACY "+prefix("10",7)+" 49020"+std::to_string(seq);
                check(record.rfind(start,0)==0&&record.size()==start.size()+10);
                body+=record.substr(start.size(),8);
            }
            check(body=="0000003147315A5A5A5A5A304330303030303031");
            check(cmd("READ")=="ERR_BUFFER_EMPTY\r>");
            for(int i=0;i<14;++i)check(write("010D")=="OK\r>");
            check(write("0902")=="ERR_BUFFER_FULL\r>");
            for(int i=0;i<28;++i)check(cmd("READ").rfind("OK LEGACY ",0)==0);
            check(cmd("READ")=="ERR_BUFFER_EMPTY\r>");
            v.fault=Fault::NoData;check(write("010D")=="OK\r>");
            check(cmd("READ")=="ERR_BUFFER_EMPTY\r>");
            v.fault=Fault::BusError;check(write("010D")=="ERR_FAILED\r>");
            v.fault=Fault::None;
            check(write("010D")=="OK\r>");
            check(cmd("CLEAR_FILTERS")=="OK\r>");
            check(write("010D")=="ERR_INVALID_FILTER\r>");
            check(cmd("READ").rfind("OK LEGACY ",0)==0);
            check(cmd("READ").rfind("OK LEGACY ",0)==0);
            check(cmd("DISCONNECT")=="OK\r>");
            check(cmd("READ")=="ERR_CHANNEL_NOT_OPEN\r>");
            check(cmd(connect)=="OK\r>");
            check(write("010D")=="ERR_INVALID_FILTER\r>");
            check(cmd("CLOSE")=="OK\r>");
        }
        CdptSession s;
        auto cmd=[&](const std::string& c){return s.exchange(c,v);};
        for(auto c:{"OPEN","CONNECT 6 11 500000","FILTER 000007E8","FILTER 000007E9"})check(cmd(c)=="OK\r>");
        for(int i=0;i<15;++i)check(cmd("WRITE 000007DF 010D")=="OK\r>");
        check(cmd("WRITE 000007E0 010D")=="OK\r>");
        check(cmd("WRITE 000007DF 010D")=="ERR_BUFFER_FULL\r>");
        for(int i=0;i<31;++i)check(cmd("READ").rfind("OK ",0)==0);
        check(cmd("READ")=="ERR_BUFFER_EMPTY\r>");
        v.fault=Fault::NoData;
        check(cmd("WRITE 000007DF 010D")=="OK\r>");
        check(cmd("READ")=="ERR_BUFFER_EMPTY\r>");
        v.fault=Fault::BusError;
        check(cmd("WRITE 000007DF 010D")=="ERR_FAILED\r>");
        v.fault=Fault::None;
        check(cmd("WRITE 000007DF 010D")=="OK\r>");
        check(cmd("CLEAR")=="OK\r>");
        check(cmd("READ")=="ERR_BUFFER_EMPTY\r>");
        check(cmd("WRITE 000007DF 010D")=="OK\r>");
        check(cmd("CLEAR_FILTERS EXTRA")=="ERR_INVALID_COMMAND\r>");
        check(cmd("CLEAR_FILTERS")=="OK\r>");
        check(cmd("WRITE 000007DF 010D")=="ERR_NO_FLOW_CONTROL\r>");
        check(cmd("READ")=="OK 000007E8 410D3C\r>");
        check(cmd("READ")=="OK 000007E9 410D3C\r>");
        check(cmd("READ")=="ERR_BUFFER_EMPTY\r>");
        check(cmd("FILTER 000007E9")=="OK\r>");
        check(cmd("WRITE 000007DF 010D")=="OK\r>");
        check(cmd("READ")=="OK 000007E9 410D3C\r>");
        check(cmd("READ")=="ERR_BUFFER_EMPTY\r>");
        for(auto c:{""," OPEN","OPEN ","WRITE  000007DF 010D","WRITE\t000007DF 010D"})check(cmd(c)=="ERR_INVALID_COMMAND\r>");

        // A full acknowledgement queue must reject a write before RAM mutation.
        {
            CdptSession full;
            auto isolated=[&](const std::string& c){return full.exchange(c,v);};
            check(isolated("OPEN")=="OK\r>");
            check(isolated("CONNECT 6 11 500000")=="OK\r>");
            check(isolated("FILTER 000007E8")=="OK\r>");
            for(int n=0;n<32;++n)check(isolated("WRITE 000007E0 010D")=="OK\r>");
            check(isolated("WRITE 000007E0 2EF1A05AA5")=="ERR_BUFFER_FULL\r>");
            check(isolated("CLEAR")=="OK\r>");
            check(isolated("WRITE 000007E0 22F1A0")=="OK\r>");
            check(isolated("READ")=="OK 000007E8 62F1A00000\r>");
            check(isolated("CLOSE")=="OK\r>");
        }
        // Volatile scratch state is cleared on channel disconnect.
        {
            CdptSession reset;
            auto isolated=[&](const std::string& c){return reset.exchange(c,v);};
            check(isolated("OPEN")=="OK\r>");
            check(isolated("CONNECT 6 11 500000")=="OK\r>");
            check(isolated("FILTER 000007E8")=="OK\r>");
            check(isolated("WRITE 000007E0 2EF1A05AA5")=="OK\r>");
            check(isolated("READ")=="OK 000007E8 6EF1A0\r>");
            check(isolated("DISCONNECT")=="OK\r>");
            check(isolated("CONNECT 6 11 500000")=="OK\r>");
            check(isolated("FILTER 000007E8")=="OK\r>");
            check(isolated("WRITE 000007E0 22F1A0")=="OK\r>");
            check(isolated("READ")=="OK 000007E8 62F1A00000\r>");
            check(isolated("CLOSE")=="OK\r>");
        }
        return 0;
    }catch(const std::exception& e){std::cerr<<e.what()<<'\n';return 1;}
}
