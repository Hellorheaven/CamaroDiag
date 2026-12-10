#include "vci_session.hpp"
#include <iostream>
#include <stdexcept>
#include <string>

namespace {
void require(bool ok,const char* why){if(!ok)throw std::runtime_error(why);}
}
int main(){
    using namespace cd::sim;
    try{
        Vehicle v;v.rpm=1500;v.speed_kmh=60;v.transmission=true;
        for(unsigned n=6;n<=9;++n){
            VciSession s(n);
            auto cmd=[&](const std::string& c){return s.exchange(c,v);};
            const bool ext=n%2!=0;
            const auto open=std::string("OPEN ")+(ext?"29 ":"11 ")+(n<=7?"500000":"250000");
            const std::string dest=ext?"T18DB33F1":"t7DF",ecm=ext?"T18DAF110":"t7E8",tcm=ext?"T18DAF111":"t7E9";
            require(cmd(open)=="ERR_HELLO_REQUIRED\r>","handshake required");
            require(cmd("HELLO")=="OK CDVCI/1 SYNTHETIC CAN\r>","identity");
            require(cmd("CAPS")=="OK CLASSIC_CAN ISO_TP_READ FRAME_BATCH NO_HARDWARE\r>","capabilities");
            require(cmd("STATUS")=="OK CLOSED SEQUENCE=0\r>","initial state");
            require(cmd("FRAME "+dest+"302010D")=="ERR_CHANNEL_NOT_OPEN\r>","closed frame");
            require(cmd(std::string("OPEN ")+(ext?"11 ":"29 ")+(n<=7?"500000":"250000"))=="ERR_INVALID_CONFIGURATION\r>","fixed profile");
            require(cmd(open)=="OK\r>"&&cmd(open)=="ERR_CHANNEL_IN_USE\r>","open once");
            require(cmd("FRAME "+dest+"302010C")=="OK FRAME 1 1 "+ecm+"504410C1770\r>","single frame");
            require(cmd("FRAME "+dest+"302010D")=="OK FRAME 2 2 "+ecm+"403410D3C "+tcm+"403410D3C\r>","two responders");
            require(cmd("FRAME "+dest+"3020802")=="ERR_FRAME_REFUSED\r>","unsupported active");
            require(cmd("STATUS")=="OK OPEN SEQUENCE=3\r>","refusal counted");
            require(cmd("CLOSE")=="OK\r>"&&cmd("CLOSE")=="ERR_CHANNEL_NOT_OPEN\r>","close once");
            require(cmd("STATUS")=="OK CLOSED SEQUENCE=3\r>","sequence preserved");
        }
        VciSession s;
        auto cmd=[&](const std::string& c){return s.exchange(c,v);};
        require(cmd("HELLO")=="OK CDVCI/1 SYNTHETIC CAN\r>"&&cmd("OPEN 11 500000")=="OK\r>","open auto");
        require(cmd("FRAME t7DF3020902").rfind("OK FRAME 1 1 t7E881014490201",0)==0,"VIN first frame");
        require(cmd("FRAME t7DF302010C")=="ERR_FRAME_REFUSED\r>","no overlapping request");
        require(cmd("FRAME t7E13030000")=="ERR_FRAME_REFUSED\r>","wrong flow control");
        require(cmd("FRAME t7E03030000").rfind("OK FRAME 4 2 t7E8821",0)==0,"VIN continuation");
        v.fault=Fault::NoData;
        require(cmd("FRAME t7DF302010C")=="OK FRAME 5 0\r>","no data");
        v.fault=Fault::BusError;
        require(cmd("FRAME t7DF302010C")=="ERR_FRAME_REFUSED\r>","fault refusal");
        v.fault=Fault::None;
        require(cmd("FRAME t7DF302010C EXTRA")=="ERR_INVALID_COMMAND\r>","malformed request");
        require(cmd("FRAME t7DF3020803")=="ERR_FRAME_REFUSED\r>","active refused");
        return 0;
    }catch(const std::exception& e){std::cerr<<e.what()<<'\n';return 1;}
}
