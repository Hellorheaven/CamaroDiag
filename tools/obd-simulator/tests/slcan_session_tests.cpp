#include "slcan_session.hpp"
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
        const std::string bell(1,'\a');
        for(unsigned protocol=6;protocol<=9;++protocol){
            SlcanSession s(protocol);
            const bool ext=protocol%2==1;
            const std::string speed=protocol<=7?"S6":"S5",other=speed=="S6"?"S5":"S6";
            const std::string request=ext?"T18DB33F1":"t7DF",ecm=ext?"T18DAF110":"t7E8",tcm=ext?"T18DAF111":"t7E9";
            const std::string ack=ext?"Z\r":"z\r";
            auto cmd=[&](const std::string& c){return s.exchange(c,v);};
            require(cmd("V")=="V0000\r","virtual version");
            require(cmd("O")==bell&&cmd("F")==bell&&cmd("C")==bell&&cmd(other)==bell,"invalid open/rate");
            require(cmd(speed)=="\r"&&cmd("O")=="\r"&&cmd("F")=="F00\r","open");
            require(cmd(speed)==bell,"change while open");
            require(cmd(request+"302010C")==ack+ecm+"504410C1770\r","single RPM");
            require(cmd(request+"802010D0000000000")==ack+ecm+"403410D3C\r"+tcm+"403410D3C\r","two responders");
            require(cmd(ext?"t7DF302010C":"T18DB33F1302010C")==bell,"wrong address format");
            require(cmd(request+"3020802")==bell&&cmd(request+"3020803")==bell&&cmd(request+"20104")==bell,"active refused");
            require(cmd(request+"302010")==bell,"truncated frame");
            require(cmd("C")=="\r"&&cmd(request+"302010C")==bell,"closed");
        }
        SlcanSession s;
        auto cmd=[&](const std::string& c){return s.exchange(c,v);};
        require(cmd("S6")=="\r"&&cmd("O")=="\r","open AUTO");
        const auto first=cmd("t7DF3020902");
        require(first.rfind("z\rt7E881014490201",0)==0,"VIN first frame");
        require(cmd("t7DF302010C")==bell,"pending response prevents overlap");
        require(cmd("t7E13030000")==bell,"wrong flow control address");
        require(cmd("t7E03030100")==bell,"unsupported block size");
        const auto rest=cmd("t7E03030000");
        require(rest.rfind("z\rt7E8821",0)==0&&rest.find("\rt7E8822")!=std::string::npos,"VIN consecutive frames");
        std::string joined=first.substr(11,12);
        std::size_t start=2;
        while(start<rest.size()){
            const auto end=rest.find('\r',start);
            require(end!=std::string::npos&&end-start>=7,"complete consecutive frame");
            joined+=rest.substr(start+7,end-start-7);start=end+1;
        }
        require(joined.size()==40&&joined.rfind("490201",0)==0,"reassembled VIN PDU");
        require(cmd("t7E03030000")==bell,"no stale flow control");
        require(cmd("t7DF3020902").rfind("z\rt7E881014",0)==0,"new VIN");
        require(cmd("C")=="\r"&&cmd("O")=="\r"&&cmd("t7E03030000")==bell,"close resets pending");
        v.fault=Fault::NoData;require(cmd("t7DF302010C")=="z\r","no data");
        v.fault=Fault::BusError;require(cmd("t7DF302010C")==bell,"bus error");
        v.fault=Fault::None;require(cmd("t7df302010c")=="z\rt7E8504410C1770\r","hex case");
        return 0;
    }catch(const std::exception& e){std::cerr<<e.what()<<'\n';return 1;}
}
