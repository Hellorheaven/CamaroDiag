#include "j1979_elm_monitor_evidence.hpp"
#include "j1979_pid_availability.hpp"
#include "j1979_elm_can_trace.hpp"
#include "j1979_mode06_review.hpp"
#include "j1979_mode06_physical.hpp"
#include "j1979_mode09_review.hpp"
#include "j1979_mode09_data_review.hpp"
#include "native_evidence_io.hpp"
#include "native_json.hpp"
#include <algorithm>
#include <iostream>
#include <stdexcept>
#include <utility>
namespace cd::elmcan::monitor {
namespace {
using V=cd::json::Value;
using A=V::Array;
using O=V::Object;
constexpr std::size_t max_report=cd::j1979::mode06::max_campaign_report;
void need(bool ok,const char* reason){if(!ok)throw std::invalid_argument(reason);}
V str(std::string_view s){return V{std::string(s)};}
V num(std::uint64_t n){return V{cd::json::Integer{std::to_string(n)}};}
std::string hash(std::string_view s){
    char out[65]{};
    need(cd::evidenceio::sha256({reinterpret_cast<const unsigned char*>(s.data()),s.size()},out),
        "Cannot hash monitor evidence");
    return out;
}
Data unhex(std::string_view s,std::size_t max){
    need(s.size()%2==0&&s.size()/2<=max,"Invalid bounded monitor hex");
    Data bytes;
    bytes.reserve(s.size()/2);
    auto digit=[](char x)->unsigned{
        if(x>='0'&&x<='9')return static_cast<unsigned>(x-'0');
        if(x>='A'&&x<='F')return static_cast<unsigned>(x-'A'+10);
        throw std::invalid_argument("Noncanonical monitor hex");
    };
    for(std::size_t i=0;i<s.size();i+=2)
        bytes.push_back(static_cast<std::uint8_t>(digit(s[i])*16+digit(s[i+1])));
    return bytes;
}
unsigned bounded(const V& v,unsigned max){
    const auto n=v.unsigned_integer();
    need(n<=max,"Monitor transcript integer overflow");
    return static_cast<unsigned>(n);
}
struct Pair{Data request,response;};
std::vector<Pair> expected(const Scope& scope,std::string_view report){
    need(scope.valid()&&!report.empty()&&report.size()<=max_report,"Invalid monitor report size or scope");
    const auto root=cd::json::parse_report(report,max_report);
    need(root.at("source").string()=="ELM327_PHYSICAL_CAN_LINK"&&
        root.at("adapter").string()=="ELM327:profile="+std::to_string(scope.profile)&&
        root.at("ecu_tx_can_id").unsigned_integer()==scope.tx&&
        root.at("ecu_rx_can_id").unsigned_integer()==scope.rx&&
        root.at("requested_baud").unsigned_integer()==(scope.profile<=7?500000u:250000u),
        "ELM report and transcript scopes differ");
    const auto& schema=root.at("schema").string();
    const A* pages=nullptr;
    bool selected=false,campaign=false;
    if(schema=="camarodiag-j1979-pid-availability-can-v1"||schema=="camarodiag-j1979-mode08-availability-can-v1"){
        (void)cd::j1979::pid::review(report);
        pages=&root.at("exchanges").array();
    }else if(schema=="camarodiag-j1979-mode06-read-can-v1"){
        cd::j1979::mode06::Review r{};
        need(cd::j1979::mode06::replay_physical_report(report,r),"Invalid Mode 06 application report");
        pages=&root.at("availability").array();selected=true;
    }else if(schema=="camarodiag-j1979-mode06-campaign-can-v1"){
        std::string proof;
        need(cd::j1979::mode06::replay_campaign_report(report,proof),"Invalid Mode 06 campaign report");
        pages=&root.at("availability").array();campaign=true;
    }else if(schema=="camarodiag-j1979-mode06-availability-can-v1"){
        std::string proof;
        need(cd::j1979::mode06::replay_inventory_report(report,proof),"Invalid Mode 06 inventory report");
        pages=&root.at("availability").array();
    }else if(schema=="camarodiag-j1979-mode09-availability-can-v1"){
        cd::j1979::mode09::Review r{};
        need(cd::j1979::mode09::replay_can_report(report,r),"Invalid Mode 09 inventory report");
        pages=&root.at("exchanges").array();
    }else if(schema=="camarodiag-j1979-mode09-campaign-can-v1"||
             schema=="camarodiag-j1979-mode09-campaign-can-v2"||
             schema=="camarodiag-j1979-mode09-campaign-can-v3"||
             schema=="camarodiag-j1979-mode09-campaign-can-v4"){
        std::string proof;
        need(cd::j1979::mode09::replay_data_campaign(report,proof),"Invalid Mode 09 campaign report");
        pages=&root.at("exchanges").array();campaign=true;
    }else if(schema=="camarodiag-j1979-mode09-read-can-v1"){
        cd::j1979::mode09::DataReview r{};
        need(cd::j1979::mode09::replay_physical_data(report,r),"Invalid Mode 09 data report");
        pages=&root.at("availability").at("exchanges").array();selected=true;
    }else throw std::invalid_argument("Unknown monitor application schema");
    need(!pages->empty()&&pages->size()<=8,"Invalid monitor page count");
    std::vector<Pair> pairs;
    auto append=[&](const V& p){
        pairs.push_back({unhex(p.at("request_hex").string(),3),unhex(p.at("response_hex").string(),4095)});
    };
    for(const auto& page:*pages)append(page);
    if(selected)append(root);
    if(campaign)for(const auto& observation:root.at("observations").array())append(observation);
    return pairs;
}
Replay correlate(const Scope& scope,std::span<const Observation> rows,std::string_view report){
    const auto pairs=expected(scope,report);
    const bool allow_refusal=std::any_of(pairs.begin(),pairs.end(),[](const auto& pair){
        return pair.request.size()==2&&pair.request[0]==9&&pair.response.size()==3&&pair.response[0]==0x7f;
    });
    const auto result=replay_monitor_rows(scope,rows,allow_refusal);
    need(result.diagnostic_rows==pairs.size(),"Missing or extra diagnostic exchange");
    for(std::size_t i=0;i<pairs.size();++i){
        const auto& row=rows[result.setup_rows+i];
        need(row.request==pairs[i].request&&row.response==pairs[i].response,
            "Application report does not match transcript order and bytes");
    }
    return result;
}
std::string view(const cd::evidenceio::Snapshot& s){
    return {reinterpret_cast<const char*>(s.bytes.get()),s.length};
}
}
std::string capture(const Scope& scope,std::span<const Observation> rows,std::string_view report){
    (void)correlate(scope,rows,report);
    A encoded;
    for(const auto& row:rows){
        encoded.emplace_back(V{O{{"command",str(row.command)},{"raw",str(row.raw)},
            {"request_hex",str(legacy::hex(row.request))},{"response_hex",str(legacy::hex(row.response))},
            {"duration_ms",num(row.duration_ms)},{"timeout_ms",num(row.timeout_ms)}}});
    }
    return cd::json::serialize(V{O{
        {"schema",str("camarodiag-j1979-elm-monitor-transcript-v1")},
        {"profile",num(scope.profile)},{"tx",num(scope.tx)},{"rx",num(scope.rx)},
        {"report_sha256",str(hash(report))},{"rows",V{std::move(encoded)}}
    }},max_transcript)+"\n";
}
std::string verify(std::string_view report,std::string_view transcript){
    need(!transcript.empty()&&transcript.size()<=max_transcript&&
        !report.empty()&&report.size()<=max_report,"Invalid report or transcript size");
    const auto root=cd::json::parse(transcript,max_transcript);
    cd::json::fields(root,{"schema","profile","tx","rx","report_sha256","rows"});
    need(root.at("schema").string()=="camarodiag-j1979-elm-monitor-transcript-v1"&&
        root.at("report_sha256").string()==hash(report),"Transcript schema or report hash mismatch");
    const Scope scope{bounded(root.at("profile"),9),bounded(root.at("tx"),0x1fffffff),
        bounded(root.at("rx"),0x1fffffff)};
    const auto& encoded=root.at("rows").array();
    need(encoded.size()>=16&&encoded.size()<=15+8+cd::j1979::mode06::max_campaign_mids,"Invalid transcript row count");
    std::vector<Observation> rows;
    for(const auto& row:encoded){
        cd::json::fields(row,{"command","raw","request_hex","response_hex","duration_ms","timeout_ms"});
        Observation obs{};
        obs.command=row.at("command").string();obs.raw=row.at("raw").string();
        obs.request=unhex(row.at("request_hex").string(),3);
        obs.response=unhex(row.at("response_hex").string(),4095);
        obs.duration_ms=bounded(row.at("duration_ms"),4000);
        obs.timeout_ms=bounded(row.at("timeout_ms"),4000);
        obs.status=0;
        rows.push_back(std::move(obs));
    }
    const auto result=correlate(scope,rows,report);
    return cd::json::serialize(V{O{
        {"schema",str("camarodiag-j1979-elm-monitor-review-v1")},
        {"result",str("CONSISTENT_OFFLINE")},
        {"report_sha256",str(hash(report))},{"transcript_sha256",str(hash(transcript))},
        {"profile",num(scope.profile)},{"tx",num(scope.tx)},{"rx",num(scope.rx)},
        {"setup_rows",num(result.setup_rows)},{"diagnostic_rows",num(result.diagnostic_rows)},
        {"authenticity_verified",V{false}},{"physical_vehicle_verified",V{false}},
        {"ecu_identity_verified",V{false}},{"permits_programming",V{false}}
    }},max_report)+"\n";
}
int verify_cli(int argc,char** argv) noexcept{
    try{
        if(argc!=5||!argv||!argv[2]||!argv[3]||!argv[4])return 2;
        cd::evidenceio::Snapshot report{},trace{},report_again{},trace_again{};
        need(cd::evidenceio::read_snapshot(argv[2],max_report,report)&&
            cd::evidenceio::read_snapshot(argv[3],max_transcript,trace)&&
            cd::evidenceio::separate(report,trace),"Distinct stable monitor inputs required");
        const auto proof=verify(view(report),view(trace));
        need(cd::evidenceio::read_snapshot(argv[2],max_report,report_again)&&
            cd::evidenceio::read_snapshot(argv[3],max_transcript,trace_again)&&
            cd::evidenceio::same_snapshot(report,report_again)&&
            cd::evidenceio::same_snapshot(trace,trace_again),"Monitor evidence changed during review");
        need(cd::evidenceio::create_new(argv[4],
            {reinterpret_cast<const unsigned char*>(proof.data()),proof.size()}),"New proof output required");
        return 0;
    }catch(const std::exception& e){std::cerr<<"ELM monitor review: "<<e.what()<<"\n";return 2;}
    catch(...){return 2;}
}
}
