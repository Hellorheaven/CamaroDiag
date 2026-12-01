#include "connector_discovery.hpp"
#include <algorithm>
#include <cassert>
#include <limits>
#include <stdexcept>
#include <utility>
using namespace cd::usbdiscovery;
namespace {
constexpr std::array<std::string_view,3> responses{
    "PONG CamaroDiagConnectors 0.1.0",
    "CAPS hs_can=disabled sw_can=disabled eeprom_read=disabled eeprom_write=disabled ecu_flash=disabled j2534=disabled",
    "STATUS mode=prototype write=disabled"};
Bytes bytes(std::string_view s){return {s.begin(),s.end()};}
template<class F> void rejects(F&& operation){
    bool rejected=false;try{operation();}catch(const std::exception&){rejected=true;}assert(rejected);
}
struct Fixture{
    Bytes input;
    std::vector<Bytes> writes;
    std::size_t offset{},chunk{7};
    std::uint64_t time{1},read_cost{1};
    bool short_write{},overlong{},gap{};
    Transport transport(bool bounded=false){
        return {[this](std::span<const std::uint8_t> v,std::uint64_t){
            writes.emplace_back(v.begin(),v.end());++time;return v.size()-(short_write?1:0);
        },[this](std::span<std::uint8_t> v,std::uint64_t){
            time+=read_cost;
            if(overlong)return v.size()+1;
            if(gap){gap=false;return std::size_t{0};}
            const auto n=std::min({v.size(),input.size()-offset,chunk});
            std::copy_n(input.begin()+static_cast<std::ptrdiff_t>(offset),n,v.begin());
            offset+=n;return n;
        },[this]{return time;},bounded};
    }
    void append(Bytes v){input.insert(input.end(),v.begin(),v.end());}
};
void wire_cases(){
    for(unsigned op=1;op<=3;++op){
        for(const unsigned length:{0u,1u,244u,4096u}){
            const Frame f{static_cast<Op>(op),0xffff,Bytes(length,0xab)};
            const auto raw=encode(f);const auto decoded=decode(raw);
            assert(decoded.op==f.op&&decoded.sequence==f.sequence&&decoded.payload==f.payload);
            for(std::size_t i=0;i<raw.size()&&i<12;++i){
                auto changed=raw;changed[i]^=1;rejects([&]{(void)decode(changed);});
            }
            auto truncated=raw;truncated.pop_back();rejects([&]{(void)decode(truncated);});
            auto extended=raw;extended.push_back(0);rejects([&]{(void)decode(extended);});
        }
    }
    rejects([]{(void)encode({static_cast<Op>(4),0,{}});});
    rejects([]{(void)encode({Op::ping,0,Bytes(4097)});});
    const auto request=encode({Op::ping,0,{}});
    assert(request.size()==12&&request[0]=='C'&&request[1]=='D'&&request[2]==1&&request[3]==1);
}
void parser_cases(){
    assert(!parse_caps(responses[1]).any());
    const auto enabled=parse_caps("CAPS hs_can=enabled sw_can=disabled eeprom_read=disabled eeprom_write=disabled ecu_flash=disabled j2534=disabled");
    assert(enabled.hs_can&&enabled.any());
    for(const auto bad:{"CAPS"," CAPS","CAPS hs_can=disabled","CAPS hs_can=disabled hs_can=disabled",
            "CAPS hs_can=maybe","CAPS  hs_can=disabled","CAPS hs_can=disabled ","CAPS\ths_can=disabled"})
        rejects([&]{(void)parse_caps(bad);});
    parse_status(responses[2]);parse_status("STATUS write=disabled mode=prototype");
    for(const auto bad:{"STATUS mode=prototype write=enabled","STATUS mode=prototype",
        "STATUS mode=prototype write=disabled write=disabled","STATUS mode=other write=disabled",
        "STATUS mode=prototype write=disabled "})
        rejects([&]{parse_status(bad);});
    for(unsigned i=0;i<3;++i){
        for(const auto suffix:{"\n","\r\n"}){
            auto raw=bytes(std::string(responses[i])+suffix);
            assert(parse_ascii_reply(static_cast<Op>(i+1),raw)==responses[i]);
        }
        auto partial=bytes(responses[i]);rejects([&]{(void)parse_ascii_reply(static_cast<Op>(i+1),partial);});
        auto injected=bytes(std::string(responses[i])+"\nFAKE\n");
        rejects([&]{(void)parse_ascii_reply(static_cast<Op>(i+1),injected);});
    }
}
Fixture good(bool binary){
    Fixture f;
    for(unsigned i=0;i<3;++i){
        if(binary)f.append(encode({static_cast<Op>(i+1),static_cast<std::uint16_t>(i),bytes(responses[i])}));
        else f.append(bytes(std::string(responses[i])+"\r\n"));
    }
    return f;
}
void sessions(){
    for(bool binary:{false,true}){
        auto f=good(binary);f.gap=true;
        Session s(f.transport(true),binary);
        const auto verified=s.verify();
        assert(s.closed()&&f.writes.size()==3&&f.offset==f.input.size());
        for(unsigned i=0;i<3;++i)assert(verified[i]==responses[i]);
        rejects([&]{(void)s.execute(Op::ping);});assert(f.writes.size()==3);
        auto shorted=good(binary);shorted.short_write=true;Session a(shorted.transport(),binary);
        rejects([&]{(void)a.verify();});assert(a.closed()&&shorted.writes.size()==1&&shorted.offset==0);
        auto late=good(binary);late.read_cost=4000;Session b(late.transport(),binary);
        rejects([&]{(void)b.verify();});assert(b.closed()&&late.writes.size()==1);
        auto over=good(binary);over.overlong=true;Session d(over.transport(),binary);
        rejects([&]{(void)d.verify();});assert(d.closed()&&over.writes.size()==1);
        auto bad=good(binary);bad.input[0]^=1;Session e(bad.transport(),binary);
        rejects([&]{(void)e.verify();});assert(e.closed()&&bad.writes.size()==1);
        auto empty=good(binary);empty.input.clear();Session g(empty.transport(),binary);
        rejects([&]{(void)g.verify();});assert(g.closed()&&empty.writes.size()==1);
    }
    auto f=good(true);Session s(f.transport(),true);
    rejects([&]{(void)s.execute(Op::caps);});assert(s.closed()&&f.writes.empty());
    for(const auto opcode:{Op::caps,Op::ping}){
        Fixture wrong;wrong.append(encode({opcode,1,bytes(responses[0])}));
        Session d(wrong.transport(),true);rejects([&]{(void)d.verify();});
        assert(d.closed()&&wrong.writes.size()==1);
    }
    Fixture fake;fake.append(encode({Op::ping,0,bytes("PONG OTHER")}));
    Session e(fake.transport(),true);rejects([&]{(void)e.verify();});assert(e.closed());
}
}
int main(){wire_cases();parser_cases();sessions();}
