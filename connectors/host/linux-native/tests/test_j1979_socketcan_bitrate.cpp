// Kernel rtnetlink fixtures. No physical CAN or intermediate test execution.
#include "j1979_socketcan_bitrate.hpp"
#include <linux/can/netlink.h>
#include <linux/if_link.h>
#include <linux/netlink.h>
#include <linux/rtnetlink.h>
#include <net/if.h>
#include <net/if_arp.h>
#include <cassert>
#include <cstddef>
#include <cstdint>
#include <cstring>
#include <span>
#include <vector>
namespace {
using Bytes=std::vector<std::byte>;
Bytes encode(const void* data,std::size_t n){
    const auto* first=static_cast<const std::byte*>(data);
    return {first,first+n};
}
template<typename T> Bytes copy(const T& source){
    return encode(&source,sizeof(source));
}
Bytes attribute(unsigned id,const Bytes& payload){
    const auto extent=static_cast<std::size_t>(RTA_ALIGN(
        RTA_LENGTH(payload.size())));
    Bytes result(extent);
    rtattr meta{};
    meta.rta_type=static_cast<std::uint16_t>(id);
    meta.rta_len=static_cast<std::uint16_t>(RTA_LENGTH(payload.size()));
    std::memcpy(result.data(),&meta,sizeof(meta));
    std::memcpy(result.data()+sizeof(meta),payload.data(),payload.size());
    return result;
}
void append(Bytes& target,const Bytes& value){
    target.insert(target.end(),value.begin(),value.end());
}
Bytes fixture(unsigned index,unsigned baud,unsigned type=ARPHRD_CAN,
    bool up=true,bool include_baud=true,bool kind_can=true,
    bool include_state=false,unsigned mode_flags=0,unsigned state=CAN_STATE_ERROR_ACTIVE) {
    can_bittiming timing{};
    timing.bitrate=baud;
    Bytes data;
    if(include_baud)data=attribute(IFLA_CAN_BITTIMING,copy(timing));
    if(include_state){
        can_ctrlmode mode{};mode.flags=mode_flags;
        append(data,attribute(IFLA_CAN_CTRLMODE,copy(mode)));
        append(data,attribute(IFLA_CAN_STATE,copy(static_cast<std::uint32_t>(state))));
    }
    const char can_kind[]={'c','a','n',0};
    const char virtual_kind[]={'v','c','a','n',0};
    const Bytes kind=kind_can?encode(can_kind,sizeof(can_kind)):
        encode(virtual_kind,sizeof(virtual_kind));
    Bytes information=attribute(IFLA_INFO_KIND,kind);
    append(information,attribute(IFLA_INFO_DATA,data));
    const Bytes info=attribute(IFLA_LINKINFO,information);
    nlmsghdr header{};
    header.nlmsg_type=RTM_NEWLINK;
    header.nlmsg_seq=0xC1979009u;
    ifinfomsg link{};
    link.ifi_index=static_cast<int>(index);
    link.ifi_type=static_cast<unsigned short>(type);
    link.ifi_flags=up?IFF_UP:0;
    Bytes result(static_cast<std::size_t>(
        NLMSG_ALIGN(NLMSG_LENGTH(sizeof(ifinfomsg)))));
    header.nlmsg_len=static_cast<std::uint32_t>(result.size()+info.size());
    std::memcpy(result.data(),&header,sizeof(header));
    std::memcpy(result.data()+NLMSG_HDRLEN,&link,sizeof(link));
    append(result,info);
    return result;
}
bool accepts(const Bytes& bytes,unsigned index=4,unsigned baud=500000){
    return cd::j1979::socketcan::matches_link_message(
        {bytes.data(),bytes.size()},index,baud);
}
}
int main(){
    const auto valid=fixture(4,500000);
    assert(accepts(valid));
    assert(!accepts(valid,4,250000));
    assert(!accepts(valid,5,500000));
    assert(!accepts(fixture(4,250000)));
    assert(accepts(fixture(4,250000),4,250000));
    assert(!accepts(fixture(4,500000,ARPHRD_CAN,false)));
    assert(!accepts(fixture(4,500000,ARPHRD_ETHER)));
    assert(!accepts(fixture(4,500000,ARPHRD_CAN,true,false)));
    assert(!accepts(fixture(4,500000,ARPHRD_CAN,true,true,false)));
    assert(!accepts(valid,0,500000));
    assert(!accepts(valid,4,0));
    // A syntactically valid CAN message with a contradictory repeated
    // bitrate entry is never accepted as authoritative.
    auto duplicate_speed=valid;
    auto mismatch=fixture(4,250000);
    append(duplicate_speed,mismatch);
    assert(!accepts(duplicate_speed));
    // Cut a nested CAN timing attribute or corrupt its announced size.
    for(std::size_t n=0;n<valid.size();++n){
        Bytes prefix(valid.begin(),valid.begin()+n);
        assert(!accepts(prefix));
    }
    assert(!accepts(valid,4,125000));
    auto wrong_sequence=valid;
    nlmsghdr h{};
    std::memcpy(&h,wrong_sequence.data(),sizeof(h));
    h.nlmsg_seq=3;
    std::memcpy(wrong_sequence.data(),&h,sizeof(h));
    assert(!accepts(wrong_sequence));
    auto wrong_length=valid;
    std::memcpy(&h,wrong_length.data(),sizeof(h));
    h.nlmsg_len=static_cast<std::uint32_t>(wrong_length.size()+1);
    std::memcpy(wrong_length.data(),&h,sizeof(h));
    assert(!accepts(wrong_length));
    auto error=valid;
    std::memcpy(&h,error.data(),sizeof(h));
    h.nlmsg_type=NLMSG_ERROR;
    std::memcpy(error.data(),&h,sizeof(h));
    assert(!accepts(error));
    auto truncated=valid;
    truncated.pop_back();
    assert(!accepts(truncated));
    auto duplicate=valid;
    append(duplicate,valid);
    assert(!accepts(duplicate));
    using cd::j1979::socketcan::inspect_link_message;
    const auto sw=inspect_link_message(fixture(4,33333,ARPHRD_CAN,true,true,true,true),4);
    assert(sw&&sw->bitrate==33333&&sw->active_transmission_ready(33333));
    assert(!sw->passive_capture_ready(33333));
    const auto passive=inspect_link_message(fixture(4,33333,ARPHRD_CAN,true,true,true,true,CAN_CTRLMODE_LISTENONLY),4);
    assert(passive&&passive->passive_capture_ready(33333)&&!passive->passive_capture_ready(500000));
    const auto passive_loop=inspect_link_message(fixture(4,33333,ARPHRD_CAN,true,true,true,true,
        CAN_CTRLMODE_LISTENONLY|CAN_CTRLMODE_LOOPBACK),4);
    assert(passive_loop&&!passive_loop->passive_capture_ready(33333));
    const auto passive_off=inspect_link_message(fixture(4,33333,ARPHRD_CAN,true,true,true,true,
        CAN_CTRLMODE_LISTENONLY,CAN_STATE_BUS_OFF),4);
    assert(passive_off&&!passive_off->passive_capture_ready(33333));

    assert(!accepts(fixture(4,33333),4,33333)); // standard J1979 API remains 250/500 only
    const auto unknown=inspect_link_message(valid,4);
    assert(unknown&&unknown->bitrate==500000&&!unknown->active_transmission_ready(500000));
    for(unsigned flags:{static_cast<unsigned>(CAN_CTRLMODE_LOOPBACK),static_cast<unsigned>(CAN_CTRLMODE_LISTENONLY)}){
        const auto info=inspect_link_message(fixture(4,33333,ARPHRD_CAN,true,true,true,true,flags),4);
        assert(info&&!info->active_transmission_ready(33333));
    }
    const auto off=inspect_link_message(fixture(4,500000,ARPHRD_CAN,true,true,true,true,0,CAN_STATE_BUS_OFF),4);
    assert(off&&!off->active_transmission_ready(500000));
    const auto down=inspect_link_message(fixture(4,33333,ARPHRD_CAN,false,true,true,true),4);
    assert(down&&!down->up&&!down->active_transmission_ready(33333));
    const auto simulated=inspect_link_message(fixture(4,33333,ARPHRD_CAN,true,true,false,true),4);
    assert(simulated&&simulated->kind==cd::j1979::socketcan::LinkEvidence::Kind::virtual_can&&
        !simulated->bitrate&&!simulated->active_transmission_ready(33333));
    const auto empty=Bytes{};
    assert(!accepts(empty));
    return 0;
}
