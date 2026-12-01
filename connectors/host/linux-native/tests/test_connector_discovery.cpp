#include "connector_discovery.hpp"
#include "native_json.hpp"
#include <cstdlib>
#include <fstream>
#include <initializer_list>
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

Command command(std::initializer_list<std::string_view> args){
    return parse_command(std::span<const std::string_view>(args.begin(),args.size()));
}
void command_cases(){
    assert(command({"--help"}).help&&command({"-h"}).help);
    assert(command({"--list-ports"}).list);
    const auto binary=command({"--port","/dev/ttyACM0","verify","--binary"});
    assert(binary.binary&&binary.port=="/dev/ttyACM0"&&binary.action=="verify");
    for(const auto op:{"ping","caps","status","verify"}){
        const auto plain=command({op,"--port","/dev/ttyUSB10"});
        assert(!plain.binary&&plain.action==op&&plain.port=="/dev/ttyUSB10");
    }
    rejects([]{command({});});
    rejects([]{command({"--port"});});
    rejects([]{command({"--port","/dev/ttyACM0"});});
    rejects([]{command({"--port","/dev/ttyACM0","ping","--binary"});});
    rejects([]{command({"--port","/dev/ttyACM0","verify","--binary","--binary"});});
    rejects([]{command({"--port","/dev/ttyACM0","ping","status"});});
    rejects([]{command({"--port","/dev/ttyACM0","--port","/dev/ttyACM1","ping"});});
    rejects([]{command({"--port","/dev/ttyACM0","verify","--help"});});
    rejects([]{command({"--list-ports","--binary"});});
    rejects([]{command({"--list-ports","--list-ports"});});
    rejects([]{command({"--list-ports","ping"});});
    rejects([]{command({"--list-ports","--port","/dev/ttyACM0"});});
    for(const auto invalid:{"COM5","/dev/ttyACM","/dev/ttyACM1000","/dev/ttyACM0/../ttyUSB0",
        "/dev/ttyS0","/dev/rfcomm0","/dev/pts/0","/dev/serial/by-id/connector","/tmp/ttyUSB0","/dev/null"}){
        rejects([&]{command({"--port",invalid,"verify"});});
    }
}
struct Temp {
    std::filesystem::path root;
    Temp(){
        char pattern[]="/tmp/cd-usb-description-XXXXXX";
        const auto* path=mkdtemp(pattern);assert(path);root=path;
    }
    ~Temp(){std::error_code ec;std::filesystem::remove_all(root,ec);}
};
void attribute(const std::filesystem::path& path,std::string_view text){
    std::ofstream file(path,std::ios::binary|std::ios::trunc);assert(file);
    file.write(text.data(),static_cast<std::streamsize>(text.size()));file.close();assert(file);
}
void inventory_cases(){
    namespace fs=std::filesystem;
    Temp temp;
    const auto sys=temp.root/"class"/"tty";
    const auto device=temp.root/"devices"/"usb1"/"1-1";
    const auto interface=device/"1-1:1.0";
    fs::create_directories(sys/"ttyACM0");fs::create_directories(interface);
    fs::create_directory_symlink(interface,sys/"ttyACM0"/"device");
    auto info=describe_port("/dev/ttyACM0",sys);
    assert(info.description=="ttyACM0"&&!info.vid&&!info.pid);
    attribute(device/"idVendor","303a\n");attribute(device/"idProduct","1001\n");
    attribute(device/"product","CamaroDiag \"Communicator\" \xC3\xA9\n");
    info=describe_port("/dev/ttyACM0",sys);
    assert(info.vid=="303A"&&info.pid=="1001");
    assert(info.description=="CamaroDiag \"Communicator\" \xC3\xA9");
    const auto json=cd::json::parse(port_json(info));
    assert(json.at("port").string()=="/dev/ttyACM0"&&json.at("description").string()==info.description);
    assert(!json.at("authenticated").boolean()&&!json.at("ecu_access").boolean());
    attribute(device/"product","injected\nline");
    assert(describe_port("/dev/ttyACM0",sys).description=="ttyACM0");
    attribute(device/"product",std::string(600,'x'));
    assert(describe_port("/dev/ttyACM0",sys).description=="ttyACM0");
    attribute(device/"product",std::string("\xff",1));
    assert(describe_port("/dev/ttyACM0",sys).description=="ttyACM0");
    attribute(device/"idProduct","xyz1\n");
    info=describe_port("/dev/ttyACM0",sys);
    assert(!info.vid&&!info.pid);
    const auto absent=describe_port("/dev/ttyUSB1",sys);
    assert(absent.port=="/dev/ttyUSB1"&&absent.description=="ttyUSB1"&&!absent.vid&&!absent.pid);
    rejects([&]{describe_port("/dev/null",sys);});
}
}
int main(){wire_cases();parser_cases();sessions();command_cases();inventory_cases();}
