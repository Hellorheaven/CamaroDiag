#include "j1979_pid_availability.hpp"
#include "j1979_monitor_deadline.hpp"
#include "j1979_policy.h"
#include "native_json.hpp"
#include "native_evidence_io.hpp"
#include <algorithm>
#include <cctype>
#include <iostream>
#include <stdexcept>
#include <utility>
namespace cd::j1979::pid {
namespace {
using V=cd::json::Value;
using A=V::Array;
using O=V::Object;
using Data=std::vector<std::uint8_t>;
constexpr std::string_view pid_schema="camarodiag-j1979-pid-availability-can-v1";
constexpr std::string_view mode08_schema="camarodiag-j1979-mode08-availability-can-v1";
constexpr std::string_view schema(unsigned mode){return mode==8?mode08_schema:pid_schema;}
constexpr const char* list_key(unsigned mode){return mode==8?"supported_tests":"supported_pids";}
constexpr std::string_view review_schema(unsigned mode){return mode==8?"camarodiag-j1979-mode08-availability-review-v1":"camarodiag-j1979-pid-evidence-review-v1";}
void require(bool ok,const char* reason){if(!ok)throw std::invalid_argument(reason);}
V text(std::string_view s){return V{std::string(s)};}
V number(unsigned n){return V{cd::json::Integer{std::to_string(n)}};}
std::string hex(std::span<const std::uint8_t> bytes){
    constexpr char alphabet[]="0123456789ABCDEF";
    std::string out;
    for(auto b:bytes){out+=alphabet[b>>4];out+=alphabet[b&15];}
    return out;
}
Data unhex(std::string_view value,std::size_t width){
    require(value.size()==2*width,"PID application hex width");
    auto digit=[](char ch)->unsigned{
        if(ch>='0'&&ch<='9')return static_cast<unsigned>(ch-'0');
        if(ch>='A'&&ch<='F')return static_cast<unsigned>(ch-'A'+10);
        throw std::invalid_argument("PID hex must be canonical uppercase");
    };
    Data out;
    for(std::size_t i=0;i<value.size();i+=2)
        out.push_back(static_cast<std::uint8_t>(digit(value[i])*16+digit(value[i+1])));
    return out;
}
unsigned bounded(const V& value,unsigned max){
    const auto n=value.unsigned_integer();
    require(n<=max,"PID evidence numeric overflow");
    return static_cast<unsigned>(n);
}
void validate_scope(const Scope& s){
    require(cd_j1979_native_physical_pair(s.tx,s.rx,s.tx>0x7ff)&&
        (s.baud==250000||s.baud==500000),"PID evidence requires a physical CAN pair");
    require(cd::json::valid_adapter_label(s.adapter)&&
        std::any_of(s.adapter.begin(),s.adapter.end(),[](unsigned char c){return !std::isspace(c);}),
        "PID adapter attribution required");
    require(s.source=="SOCKETCAN_PHYSICAL_LINK"||s.source=="J2534_PHYSICAL_CAN_LINK"||
        s.source=="ELM327_PHYSICAL_CAN_LINK","Unknown PID evidence provenance");
    if(s.source=="SOCKETCAN_PHYSICAL_LINK"){
        require(s.adapter.starts_with("SocketCAN:")&&s.adapter.size()>10&&s.adapter.size()<=25,
            "SocketCAN interface required");
        for(char c:std::string_view(s.adapter).substr(10))
            require((c>='A'&&c<='Z')||(c>='a'&&c<='z')||(c>='0'&&c<='9')||
                c=='_'||c=='-'||c=='.',"Invalid SocketCAN interface name");
    }
    if(s.source=="ELM327_PHYSICAL_CAN_LINK"&&s.adapter.starts_with("ELM327:profile=")){
        require(s.adapter.size()==16&&s.adapter.back()>='6'&&s.adapter.back()<='9',"Invalid ELM profile");
        const char p=s.adapter.back();
        require(s.baud==(p<='7'?500000u:250000u)&&(s.tx>0x7ff)==(p=='7'||p=='9'),
            "ELM profile contradicts physical CAN scope");
    }
}
A list(const Data& pids,unsigned mode){
    A result;
    for(auto p:pids)if(mode!=8||p%32!=0)result.emplace_back(number(p));
    return result;
}
V selector(unsigned mode,unsigned frame){return mode==2?number(frame):V{};}
}
Data request(unsigned mode,unsigned base,unsigned frame){
    require((mode==1||mode==2||mode==8)&&base<=0xe0&&base%32==0&&frame<=255&&
        (mode==2||frame==0),"PID support mode/page/frame invalid");
    Data out{static_cast<std::uint8_t>(mode),static_cast<std::uint8_t>(base)};
    if(mode==2)out.push_back(static_cast<std::uint8_t>(frame));
    return out;
}
Page decode(std::span<const std::uint8_t> tx,std::span<const std::uint8_t> rx){
    require(tx.size()==2||tx.size()==3,"Invalid PID request width");
    const auto mode=tx[0],base=tx[1];
    const auto expected=request(mode,base,tx.size()==3?tx[2]:0);
    require(std::equal(tx.begin(),tx.end(),expected.begin(),expected.end())&&
        rx.size()==tx.size()+4&&rx[0]==mode+0x40&&
        std::equal(tx.begin()+1,tx.end(),rx.begin()+1),"Unrelated PID support response");
    Page page{base,hex(tx),hex(rx),{},false};
    const auto decoded=cd::j1979::support_page(tx,rx);
    require(decoded.has_value(),"Invalid PID support bitmap");
    for(unsigned i=0;i<decoded->count;++i)
        page.pids.push_back(static_cast<std::uint8_t>(decoded->ids[i]));
    page.next=decoded->next;
    if(page.next)page.pids.push_back(static_cast<std::uint8_t>(base+32));
    return page;
}
Inventory discover(Exchange exchange,std::function<bool()> current,
    std::function<std::uint64_t()> clock,unsigned budget,unsigned mode,unsigned frame){
    (void)request(mode,0,frame);
    require(static_cast<bool>(exchange),"PID exchange required");
    MonitorDeadline deadline(current,clock,budget);
    Inventory inventory{static_cast<std::uint8_t>(mode),static_cast<std::uint8_t>(frame),{},{}};
    for(unsigned base=0;base<=0xe0;base+=32){
        auto tx=request(mode,base,frame);
        Data rx;
        const auto limit=deadline.begin();
        const auto status=exchange(tx,rx,limit);
        deadline.finish();
        if(status!=0)throw std::runtime_error("PID support exchange failed");
        auto page=decode(tx,rx);
        inventory.supported.insert(inventory.supported.end(),page.pids.begin(),page.pids.end());
        const bool more=page.next;
        inventory.pages.push_back(std::move(page));
        if(!more){
            deadline.check_complete();
            return inventory;
        }
    }
    throw std::invalid_argument("Incomplete PID support inventory");
}
std::string encode(const Inventory& inventory,const Scope& s){
    validate_scope(s);
    (void)request(inventory.mode,0,inventory.frame);
    require(!inventory.pages.empty()&&inventory.pages.size()<=8,"PID inventory incomplete");
    Data supported;
    A pages;
    for(std::size_t i=0;i<inventory.pages.size();++i){
        const auto& original=inventory.pages[i];
        const auto tx=request(inventory.mode,static_cast<unsigned>(i*32),inventory.frame);
        const auto rx=unhex(original.response,tx.size()+4);
        const auto page=decode(tx,rx);
        require(page==original&&(page.next==(i+1<inventory.pages.size())),
            "PID page differs from original exchange or continuation");
        supported.insert(supported.end(),page.pids.begin(),page.pids.end());
        pages.emplace_back(V{O{{"page_base",number(page.base)},
            {"request_hex",text(page.request)},{"response_hex",text(page.response)}}});
    }
    require(supported==inventory.supported,"PID inventory differs from ECU bitmap");
    return cd::json::serialize(V{O{
        {"schema",text(schema(inventory.mode))},{"protocol",text("SAE-J1979")},
        {"transport",text("ISO-15765-4-CLASSIC-CAN")},{"adapter",text(s.adapter)},
        {"requested_baud",number(s.baud)},{"ecu_tx_can_id",number(s.tx)},{"ecu_rx_can_id",number(s.rx)},
        {"source",text(s.source)},{"result",text("OBSERVED_SUPPORT_PAGES")},
        {"mode",number(inventory.mode)},{"freeze_frame",selector(inventory.mode,inventory.frame)},
        {"page_count",number(static_cast<unsigned>(pages.size()))},{list_key(inventory.mode),V{list(supported,inventory.mode)}},
        {"exchanges",V{std::move(pages)}},{"vin_observed",V{}},{"physical_vehicle_verified",V{false}},
        {"ecu_identity_verified",V{false}},{"permits_programming",V{false}},{"writes_executed",V{false}}
    }},max_report)+"\n";
}
std::string review(std::string_view input){
    const auto root=cd::json::parse(input,max_report);
    const auto mode=bounded(root.at("mode"),8);
    const auto& frame=root.at("freeze_frame");
    require(mode==2||frame.null(),"Mode 01 has no freeze frame");
    const auto f=mode==2?bounded(frame,255):0u;
    (void)request(mode,0,f);
    const Scope s{bounded(root.at("ecu_tx_can_id"),0x1fffffff),bounded(root.at("ecu_rx_can_id"),0x1fffffff),
        bounded(root.at("requested_baud"),500000),root.at("source").string(),root.at("adapter").string()};
    const auto& rows=root.at("exchanges").array();
    require(!rows.empty()&&rows.size()<=8,"Invalid PID page count");
    Inventory rebuilt{static_cast<std::uint8_t>(mode),static_cast<std::uint8_t>(f),{},{}};
    for(const auto& row:rows){
        const auto width=mode==2?3u:2u;
        auto page=decode(unhex(row.at("request_hex").string(),width),
            unhex(row.at("response_hex").string(),width+4));
        rebuilt.supported.insert(rebuilt.supported.end(),page.pids.begin(),page.pids.end());
        rebuilt.pages.push_back(std::move(page));
    }
    const auto canonical=cd::json::parse(encode(rebuilt,s),max_report);
    require(cd::json::serialize(root,max_report)==cd::json::serialize(canonical,max_report),
        "PID source fields differ from independent raw replay");
    char digest[65]{};
    require(cd::evidenceio::sha256({reinterpret_cast<const unsigned char*>(input.data()),input.size()},digest),
        "Cannot hash PID source");
    std::string hash(digest);
    std::transform(hash.begin(),hash.end(),hash.begin(),[](unsigned char ch){return static_cast<char>(std::toupper(ch));});
    return cd::json::serialize(V{O{
        {"schema",text(review_schema(mode))},{"protocol",text("SAE-J1979")},
        {"source_schema",text(schema(mode))},{"source_sha256",text(hash)},{"result",text("CONSISTENT_OFFLINE")},
        {"mode",number(mode)},{"freeze_frame",selector(mode,f)},
        {"page_count",number(static_cast<unsigned>(rows.size()))},{list_key(mode),V{list(rebuilt.supported,mode)}},
        {"physical_vehicle_verified",V{false}},{"ecu_identity_verified",V{false}},
        {"permits_programming",V{false}},{"authenticity_verified",V{false}}
    }},max_report)+"\n";
}
int verify_cli(int argc,char** argv) noexcept{
    try{
        require(argc==4&&argv&&argv[1]&&argv[2]&&argv[3]&&
            (std::string_view(argv[1])=="--verify-j1979-pids-report"||std::string_view(argv[1])=="--verify-j1979-mode08-inventory"),"Expected inventory source and new proof path");
        cd::evidenceio::Snapshot input{},again{};
        require(cd::evidenceio::read_snapshot(argv[2],max_report,input),"PID source must be bounded regular file");
        const auto proof=review({reinterpret_cast<const char*>(input.bytes.get()),input.length});
        const auto reviewed=cd::json::parse(proof,max_report);
        require((reviewed.at("mode").unsigned_integer()==8)==(std::string_view(argv[1])=="--verify-j1979-mode08-inventory"),
            "Inventory command does not match source kind");
        require(cd::evidenceio::read_snapshot(argv[2],max_report,again)&&
            cd::evidenceio::same_snapshot(input,again),"PID source changed during review");
        require(cd::evidenceio::create_new(argv[3],{reinterpret_cast<const unsigned char*>(proof.data()),proof.size()}),
            "PID review requires a new destination");
        return 0;
    }catch(const std::exception& e){std::cerr<<"PID review: "<<e.what()<<'\n';return 2;}
    catch(...){return 2;}
}
}
