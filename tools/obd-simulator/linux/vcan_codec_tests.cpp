#include "vcan_codec.hpp"
#include "vcan_guard.hpp"
#include "slcan_session.hpp"
#include <iostream>
#include <stdexcept>

using namespace cd::sim;
using namespace cd::sim::vcan;
namespace {
void require(bool ok,const char* why){if(!ok)throw std::runtime_error(why);}
}
int main(){
    try{
        for(auto name:{"vcan0","vcan42"})require(validName(name),"valid virtual name");
        for(auto name:{"","vcan","vcan-1","can0","vxcan0","vcan0/","vcan1234567890123456","lo"})
            require(!validName(name)&&isolatedInterface(name)==0,"invalid virtual name");
        require(isolatedInterface("vcan999999999")==0,"missing virtual interface");
        const auto req=decode("t7DF302010C");
        require(req&&req->can_id==0x7DF&&req->len==3&&req->data[2]==0x0C,"11-bit decode");
        require(encode(*req)=="t7DF302010C","11-bit encode");
        const auto ext=decode("T18DB33F1802010D0000000000");
        require(ext&&ext->can_id==(CAN_EFF_FLAG|0x18DB33F1)&&ext->len==8,"29-bit decode");
        require(encode(*ext)=="T18DB33F1802010D0000000000","29-bit encode");
        for(auto invalid:{"t800101","T20000000101","r7DF0","t7DF0","t7DF901","t7DF30201","t7DF102FF","t7DG101","t7DF1GG"})
            require(!decode(invalid),"invalid wire frame");
        auto invalid=*req;
        invalid.can_id|=CAN_RTR_FLAG;require(!encode(invalid),"RTR refused");
        invalid=*req;invalid.can_id|=CAN_ERR_FLAG;require(!encode(invalid),"error refused");
        invalid=*req;invalid.len=9;require(!encode(invalid),"invalid DLC refused");
        invalid=*req;invalid.can_id=0x800;require(!encode(invalid),"standard ID overflow");
        auto response=parseReply("z\rt7E8504410C0C80\r",false);
        require(response&&response->accepted&&response->frames.size()==1,"single response");
        require(response->frames[0].data[0]==4&&response->frames[0].data[1]==0x41,"PCI preserved");
        require(parseReply("z\r",false)->frames.empty(),"ack without ECU data");
        require(!parseReply("\a",false)->accepted,"BEL not a positive reply");
        for(auto wire:{"","Z\r","z\rt7E8504410C0C80","z\rt7E0504410C0C80\r","z\rt7E8504410C0C80\rINVALID\r"})
            require(!parseReply(wire,false),"malformed batch refused");
        for(unsigned n=6;n<=9;++n){
            const bool extended=n%2!=0;
            SlcanSession s(n);Vehicle v;
            require(s.exchange(n<=7?"S6":"S5",v)=="\r"&&s.exchange("O",v)=="\r","open fixture");
            auto first=parseReply(s.exchange(extended?"T18DB33F13020902":"t7DF3020902",v),extended);
            require(first&&first->accepted&&first->frames.size()==1&&first->frames[0].data[0]==0x10,"first frame");
            auto remaining=parseReply(s.exchange(extended?"T18DA10F13300000":"t7E03030000",v),extended);
            require(remaining&&remaining->accepted&&remaining->frames.size()==2,"consecutive frames");
            require(remaining->frames[0].data[0]==0x21&&remaining->frames[1].data[0]==0x22,"sequence");
            auto refused=parseReply(s.exchange(extended?"T18DB33F13020803":"t7DF3020803",v),extended);
            require(refused&&!refused->accepted&&refused->frames.empty(),"active refusal");
        }
        return 0;
    }catch(const std::exception& e){std::cerr<<e.what()<<'\n';return 1;}
}
