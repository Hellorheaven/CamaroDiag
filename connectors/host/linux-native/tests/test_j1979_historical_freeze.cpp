#include "j1979_can_freeze_history.hpp"
#include "j1979_legacy_freeze_history.hpp"
#include <algorithm>
#include <cassert>
#include <fstream>
#include <sstream>
#include <stdexcept>
namespace {
using namespace cd::legacy;
using cd::json::quote;
constexpr std::string_view vin="1G1FA1RXXR0123456";
const std::string vin_reply=[](){
    Data p{0x49,2,1};p.insert(p.end(),vin.begin(),vin.end());return hex(p);
}();
std::string observation(std::string_view q,std::string_view r,std::string_view evidence,std::string_view status="PASSED",std::string_view detail="null"){
    return "{\"request_hex\":"+quote(q)+",\"response_hex\":"+quote(r)+
        ",\"transport_outcome\":\"RECEIVED\",\"duration_ms\":1,\"transmission_attempted\":true,\"status\":"+
        quote(status)+",\"detail\":"+std::string(detail)+",\"evidence\":"+std::string(evidence)+"}";
}
std::string result(){
    const std::string identity="{\"vin\":"+quote(vin)+"}";
    const auto i=observation("0902",vin_reply,identity);
    const std::string page=R"({"base":0,"bitmap_hex":"48000000","advertised_pids":[2,5],"has_next_page":false})";
    const auto p=observation("020000","42000048000000","{\"frame\":0,\"pid\":0,\"data_hex\":\"48000000\",\"page\":"+page+"}");
    const auto trigger=observation("020200","4202000123",R"({"frame":0,"pid":2,"data_hex":"0123","trigger_present":true,"trigger_dtc":"P0123"})");
    const auto sample=observation("020500","42050064",R"({"frame":0,"pid":5,"data_hex":"64","measurement":{"mode":2,"pid":5,"frame":0,"name":"coolant-temperature","unit":"degC","number":60.0}})");
    return "{\"plan\":{\"expected_vin\":"+quote(vin)+",\"frames\":[0],\"selected_pids\":[5],\"budget_ms\":10000},"
        "\"initial_vin\":"+quote(vin)+",\"final_vin\":"+quote(vin)+
        ",\"completed\":true,\"stop_reason\":null,\"identity_rechecked\":true,\"frames\":[{\"frame\":0,\"required_frame\":true,"
        "\"status\":\"COMPLETE\",\"trigger_dtc\":\"P0123\",\"final_trigger_dtc\":\"P0123\",\"trigger_stable\":true,"
        "\"inventory_complete\":true,\"verified_pages\":["+page+"],\"advertised_pids\":[2,5],\"read_pids\":[5],"
        "\"unadvertised_selected_pids\":[],\"not_read_selected_pids\":[],\"measurement_steps\":[3],\"detail\":null}],"
        "\"steps\":["+i+","+p+","+trigger+","+sample+","+trigger+","+i+"],\"unvisited_frames\":[],\"all_frames_stable\":true,"
        "\"physical_vehicle_verified\":false,\"authenticated\":false,\"whole_vehicle_coverage_verified\":false,"
        "\"permits_programming\":false,\"duration_ms\":6}";
}
std::string can_lines(const Data& p,std::string_view header="7E8"){
    const auto line=[header](const Data& data){
        std::string out(header);for(auto b:data)out+=" "+hex(Data{b});return out;
    };
    if(p.size()<=7){Data sf{static_cast<std::uint8_t>(p.size())};sf.insert(sf.end(),p.begin(),p.end());return line(sf);}
    Data ff{static_cast<std::uint8_t>(0x10|(p.size()>>8)),static_cast<std::uint8_t>(p.size())};
    ff.insert(ff.end(),p.begin(),p.begin()+6);
    std::string out=line(ff);unsigned seq=1;
    for(std::size_t offset=6;offset<p.size();offset+=7){
        Data cf{static_cast<std::uint8_t>(0x20|(seq++&15))};
        cf.insert(cf.end(),p.begin()+static_cast<std::ptrdiff_t>(offset),
            p.begin()+static_cast<std::ptrdiff_t>(std::min(offset+7,p.size())));
        out+="\r"+line(cf);
    }
    return out+">";
}
std::string common(std::string_view schema,std::string_view transport){
    return "{\"schema\":"+quote(schema)+",\"protocol\":\"SAE-J1979\",\"transport\":"+quote(transport)+
        ",\"version\":\"test\",\"started_at_utc\":\"2026-11-28T01:00:00Z\",\"finished_at_utc\":\"2026-11-28T01:00:01+00:00\","
        "\"transport_problem\":null,\"execution_completed\":true,";
}
const std::vector<std::string> commands{"0902","020000","020200","020500","020200","0902"};
const std::vector<Data> responses=[](){
    Data id{0x49,2,1};id.insert(id.end(),vin.begin(),vin.end());
    return std::vector<Data>{id,unhex("42000048000000"),unhex("4202000123"),unhex("42050064"),unhex("4202000123"),id};
}();
std::string can_report(std::string_view transport,bool extended=false,bool split_header=false){
    std::ostringstream o;
    o<<common("camarodiag-functional-j1979-freeze-v1",transport)
        <<"\"tx_can_id\":"<<quote(extended?"18DA10F1":"7E0")
        <<",\"rx_can_id\":"<<quote(extended?"18DAF110":"7E8")<<",\"physical_channel_confirmed_by_operator\":true,";
    if(transport=="LINUX_SOCKETCAN_ISOTP")o<<"\"interface\":\"vcan0\",";
    else if(transport=="WINDOWS_J2534_ISOTP")o<<"\"adapter\":\"driver\",\"profile\":"<<(extended?34:33)<<',';
    else{
        const auto profile=extended?7:6;
        o<<"\"adapter\":\"ELM\",\"profile\":"<<profile<<",\"observed_protocol\":"<<profile
            <<",\"raw_protocol_response\":"<<quote(std::to_string(profile)+">")<<",\"adapter_exchanges\":[";
        for(std::size_t i=0;i<commands.size();++i){
            if(i)o<<',';
            o<<"{\"step\":"<<i<<",\"request_hex\":"<<quote(commands[i])<<",\"raw_response\":"<<quote(can_lines(responses[i],extended?(split_header?"18 DA F1 10":"18DAF110"):"7E8"))<<'}';
        }
        o<<"],";
    }
    o<<"\"result\":"<<result()<<'}';return o.str();
}
std::string legacy_report(bool driver,unsigned variant=2,bool android=false,bool extra_sources=false){
    const auto protocol=static_cast<Protocol>(variant);
    assert(valid_protocol(protocol)&&(!driver||!android)&&(!driver||!extra_sources));
    const bool kwp=variant>=4;
    std::ostringstream o;
    o<<common("camarodiag-functional-j1979-legacy-freeze-v1",driver?"WINDOWS_J2534_LEGACY":android?"ANDROID_ELM_LEGACY_HEADERED":"ELM_SERIAL_LEGACY_HEADERED")
        <<"\"scope\":\"FUNCTIONAL_SELECTED_RESPONSE_FREEZE\",\"physically_addressed\":false,"
          "\"functional_scope_confirmed_by_operator\":true,\"expected_protocol\":"<<variant<<",\"selected_response_source\":\"10\","
          "\"response_hex_representation\":\"NORMALIZED_APPLICATION_PAYLOAD\",\"response_attribution\":"
        <<quote(driver?"J2534_DRIVER_MANAGED_SELECTED_HEADER":"CHECKSUM_VERIFIED_LEGACY_HEADER")<<',';
    if(driver){
        constexpr unsigned profiles[]{2,1,3,4,4};
        o<<"\"adapter\":\"J2534\",\"j2534_protocol_id\":"<<profiles[variant-1]
            <<",\"baud\":"<<(variant==1?41600:10400)<<",\"initialization_evidence\":"
            <<(variant==5?"\"83F110C10808\"":variant>=3?"\"0808\"":"null")
            <<",\"physical_vehicle_verified\":false,\"whole_vehicle_coverage_verified\":false,";
    }else{
        if(android)o<<"\"adapter\":\"ELM\",";
        else o<<"\"port\":\"/dev/ttyUSB0\",\"baud\":38400,\"dedicated_adapter_confirmed_by_operator\":true,";
        o<<"\"observed_protocol\":"<<variant<<",\"other_response_sources\":"
            <<(extra_sources?"[\"18\",\"19\"]":"[]")<<',';
    }
    o<<"\"transport_exchanges\":[";
    bool first=true;
    auto emit=[&](unsigned index,std::string_view q,std::string_view status,const std::vector<Data>& rows){
        if(!first)o<<',';
        first=false;
        o<<"{\"logical_query\":"<<index<<",\"request_hex\":"<<quote(q)<<",\"status\":"<<quote(status)
            <<",\"detail\":null,\"frames\":[";
        std::string transcript;bool first_frame=true;
        auto emit_frame=[&](const Data& payload,unsigned id){
            Data wire{static_cast<std::uint8_t>(kwp?(0x80|payload.size()):variant==1?0x41:0x48),
                static_cast<std::uint8_t>(kwp?0xf1:0x6b),static_cast<std::uint8_t>(id)};
            wire.insert(wire.end(),payload.begin(),payload.end());
            if(!driver)wire.push_back(checksum(protocol,wire));
            if(!first_frame){o<<',';transcript+='\r';}
            first_frame=false;transcript+=hex(wire);
            o<<"{\"source\":"<<quote(hex(Data{static_cast<std::uint8_t>(id)}))
                <<",\"raw_hex\":"<<quote(hex(wire))<<",\"payload_hex\":"<<quote(hex(payload));
            if(driver)o<<",\"timestamp\":1,\"in_frame_response_hex\":null";
            o<<'}';
        };
        for(const auto& payload:rows)emit_frame(payload,0x10);
        if(extra_sources&&!rows.empty()){
            emit_frame(rows.front(),0x19);
            emit_frame(rows.front(),0x18);
        }
        o<<']';
        if(driver){
            const auto request=unhex(q);
            Data tx{static_cast<std::uint8_t>(kwp?(0xc0|request.size()):variant==1?0x61:0x68),
                static_cast<std::uint8_t>(kwp?0x33:0x6a),0xf1};
            tx.insert(tx.end(),request.begin(),request.end());
            o<<",\"tx_hex\":"<<quote(hex(tx));
        }else{
            o<<",\"raw_response\":"<<quote(q=="ATDPN"?"ATDPN\r"+std::to_string(variant)+">":transcript)<<",\"selected_records_hex\":[";
            for(std::size_t j=0;j<rows.size();++j){if(j)o<<',';o<<quote(hex(rows[j]));}
            o<<']';if(q=="ATDPN"&&!android)o<<",\"observed_protocol\":"<<variant;
        }
        o<<'}';
    };
    for(unsigned i=0;i<commands.size();++i){
        if(commands[i]!="0902"){emit(i,commands[i],"CORRELATED",{responses[i]});continue;}
        emit(i,"0100","PASSED",{unhex("410080000000")});
        if(!driver)emit(i,"ATDPN","PASSED",{});
        emit(i,"0900","PASSED",{unhex("490001C0000000")});
        emit(i,"0901","PASSED",{unhex("490105")});
        Data v{0,0,0};v.insert(v.end(),vin.begin(),vin.end());
        std::vector<Data> rows;
        for(unsigned j=0;j<5;++j){
            Data p{0x49,2,static_cast<std::uint8_t>(j+1)};
            p.insert(p.end(),v.begin()+4*j,v.begin()+4*j+4);rows.push_back(std::move(p));
        }
        emit(i,"0902","PASSED",rows);
    }
    o<<"],\"result\":"<<result()<<'}';return o.str();
}
std::string replace(std::string s,std::string_view a,std::string_view b){
    const auto pos=s.find(a);
    if(pos==std::string::npos)throw std::logic_error("Missing fixture fragment: "+std::string(a));
    s.replace(pos,a.size(),b);return s;
}
template<class Inspector>void rejects(const std::string& raw,Inspector inspect){
    bool failed=false;
    try{inspect(cd::json::parse_report(raw));}catch(const std::exception&){failed=true;}
    assert(failed);
}
void current_standard_width_checks(){
    using namespace cd::network::history;
    using V=cd::json::Value;
    const auto text=[](std::string_view s){return V{std::string(s)};};
    const auto number=[](unsigned n){return V{cd::json::Integer{std::to_string(n)}};};
    const auto make=[](const char* q,std::string_view r){
        return V{V::Object{{"request_hex",V{std::string(q)}},
            {"response_hex",V{std::string(r)}},{"transport_outcome",V{std::string("RECEIVED")}},
            {"duration_ms",V{cd::json::Integer{"1"}}},{"transmission_attempted",V{true}}}};
    };
    const cd::legacy::FreezePlan scope{std::string(vin),{0},{3},10000};
    const auto plan=historical_freeze_plan(scope);
    for(const auto raw:{"420300FF","420300FFFFFF"}){
        // The archived recipe retained a nonempty raw record for PID 03
        // without applying the current documented two-byte width.
        V::Array observations{make("0902",vin_reply),make("020000","42000060000000"),
            make("020200","4202000123"),make("020300",raw),
            make("020200","4202000123"),make("0902",vin_reply)};
        const auto previous=rebuild_historical_freeze(plan,observations,6);
        assert(previous.completed&&previous.all_frames_stable);
        assert(replay_historical_freeze(previous.replayed,std::string(vin)).completed);
        auto current=previous.replayed.object();
        auto rows=current.at("steps").array();rows.resize(4);
        auto failed=rows.back().object();
        failed["status"]=text("FAILED");failed["detail"]=text("INVALID_PID_DATA_WIDTH");
        failed["evidence"]=V{};rows.back()=V{failed};
        current["steps"]=V{rows};current["duration_ms"]=number(4);
        current["final_vin"]=V{};current["completed"]=V{false};
        current["identity_rechecked"]=V{false};current["all_frames_stable"]=V{false};
        current["stop_reason"]=text("INVALID_APPLICATION_RESPONSE");
        auto frame=current.at("frames").array().front().object();
        frame["status"]=text("PARTIAL");frame["detail"]=text("INVALID_APPLICATION_RESPONSE");
        frame["final_trigger_dtc"]=V{};frame["trigger_stable"]=V{false};
        current["frames"]=V{V::Array{V{frame}}};
        const auto checked=replay_historical_freeze(V{current},std::string(vin));
        assert(!checked.completed&&!checked.all_frames_stable);
        assert(checked.replayed.at("steps").array().back().at("response_hex").string()==raw);
        // A correctly sized response cannot masquerade as a width failure.
        failed["response_hex"]=text("420300FFFF");rows.back()=V{failed};
        current["steps"]=V{rows};
        bool rejected=false;
        try{(void)replay_historical_freeze(V{current},std::string(vin));}
        catch(const std::invalid_argument&){rejected=true;}
        assert(rejected);
    }
}
void migrated_python_recipes(){
    using namespace cd::network::history;
    using V=cd::json::Value;
    using Array=V::Array;
    const auto check=[&](cd::legacy::FreezePlan plan,
        std::initializer_list<std::pair<const char*,const char*>> exchanges){
        Array rows;
        for(const auto& [command,response]:exchanges){
            V row{V::Object{{"request_hex",V{std::string(command)}},
                {"response_hex",response?V{std::string(response)}:V{}},
                {"transport_outcome",V{std::string(response?"RECEIVED":"TIMEOUT")}},
                {"duration_ms",V{cd::json::Integer{"1"}}},{"transmission_attempted",V{true}}}};
            rows.push_back(row);
        }
        return rebuild_historical_freeze(historical_freeze_plan(plan),rows,rows.size());
    };
    const auto complete=check({std::string(vin),{0,1},{},60000},{
        {"0902",vin_reply.c_str()},{"020000","42000040180001"},{"020200","4202000301"},
        {"022000","42200080000000"},{"020C00","420C001F40"},{"020D00","420D0050"},
        {"022100","4221000002"},{"020200","4202000301"},{"020001","42000140080000"},
        {"020201","4202010102"},{"020D01","420D01FF00"},{"020201","4202010102"},{"0902",vin_reply.c_str()}
    });
    assert(complete.all_frames_stable&&complete.completed);
    const auto& complete_steps=complete.replayed.at("steps").array();
    assert(complete_steps[10].at("status").string()=="RAW");
    assert(complete_steps[10].at("evidence").at("data_hex").string()=="FF00");
    assert(!complete_steps[10].at("evidence").find("measurement"));
    assert(!complete.replayed.at("permits_programming").boolean());
    const auto only=check({std::string(vin),{1},{12,13,42},60000},{
        {"0902",vin_reply.c_str()},{"020001","42000140080000"},{"020201","4202010102"},
        {"020D01","420D0150"},{"020201","4202010102"},{"0902",vin_reply.c_str()}
    });
    const auto& absent=only.replayed.at("frames").array()[0].at("unadvertised_selected_pids").array();
    assert(only.all_frames_stable&&absent.size()==2);
    assert(absent[0].unsigned_integer()==12&&absent[1].unsigned_integer()==42);
    const auto wrong=check({std::string(vin),{1},{13},60000},{
        {"0902",vin_reply.c_str()},{"020001","42000140080000"},{"020201","4202010102"},
        {"020D01","420D0050"},{"020201","4202010102"},{"0902",vin_reply.c_str()}
    });
    assert(!wrong.all_frames_stable&&wrong.completed);
    const auto& bad_echo=wrong.replayed.at("steps").array()[3];
    assert(bad_echo.at("detail").string()=="WRONG_SERVICE_PID_OR_FRAME"&&bad_echo.at("evidence").null());
    const auto timeout=check({std::string(vin),{0,1},{13},60000},{
        {"0902",vin_reply.c_str()},{"020000",nullptr},{"020001","42000140080000"},
        {"020201","4202010102"},{"020D01","420D0150"},{"020201","4202010102"},{"0902",vin_reply.c_str()}
    });
    const auto& frames=timeout.replayed.at("frames").array();
    assert(!timeout.all_frames_stable&&frames[0].at("status").string()=="UNAVAILABLE"&&
        frames[1].at("status").string()=="COMPLETE");
    for(const auto& [outcome,attempted]:{std::pair{"BUDGET",false},std::pair{"CANCELLED",true},
            std::pair{"CONTEXT_CHANGED",false},std::pair{"CONTEXT_CHANGED",true}}){
        const auto scope=historical_freeze_plan({std::string(vin),{0},{12},60000});
        const V row{V::Object{{"request_hex",V{std::string("0902")}},{"response_hex",V{}},
            {"transport_outcome",V{std::string(outcome)}},{"duration_ms",V{cd::json::Integer{"1"}}},
            {"transmission_attempted",V{attempted}}}};
        const auto stopped=rebuild_historical_freeze(scope,{row},1);
        assert(!stopped.completed&&stopped.replayed.at("initial_vin").null());
        assert(stopped.replayed.at("steps").array()[0].at("transmission_attempted").boolean()==attempted);
        assert(!stopped.replayed.at("identity_rechecked").boolean());
    }
}
}
int main(int argc,char** argv){
    if(argc==3&&std::string_view(argv[1])=="--write-cli-fixture"){
        std::ofstream out(argv[2],std::ios::binary);
        out<<legacy_report(false);out.close();return out?0:2;
    }
    if(argc==3&&std::string_view(argv[1])=="--write-can-cli-fixture"){
        std::ofstream out(argv[2],std::ios::binary);
        out<<can_report("ANDROID_ELM_ISOTP",true,true);out.close();return out?0:2;
    }
    if(argc!=1)return 2;
    migrated_python_recipes();
    current_standard_width_checks();
    namespace net=cd::network::history;
    namespace old=cd::legacy::history;
    const auto inspect_can=[](const cd::json::Value& v){return net::inspect_historical_can_freeze(v,std::string(vin));};
    for(auto transport:{"LINUX_SOCKETCAN_ISOTP","WINDOWS_J2534_ISOTP","ANDROID_ELM_ISOTP"}){
        const auto raw=can_report(transport);
        auto r=inspect_can(cd::json::parse_report(raw));
        assert(r.execution_completed&&r.all_frames_stable);
        assert(!cd::json::parse_report(net::historical_can_freeze_report(r)).at("physical_vehicle_verified").boolean());
        rejects(replace(raw,"\"number\":60.0","\"number\":61.0"),inspect_can);
        rejects(replace(raw,"\"trigger_stable\":true","\"trigger_stable\":false"),inspect_can);
        rejects(replace(raw,"\"read_pids\":[5]","\"read_pids\":[6]"),inspect_can);
        rejects(replace(raw,"\"rx_can_id\":\"7E8\"","\"rx_can_id\":\"7E9\""),inspect_can);
        rejects(replace(raw,"2026-11-28T01:00:00Z","2026-02-30T01:00:00Z"),inspect_can);
        if(std::string_view(transport)=="ANDROID_ELM_ISOTP"){
            rejects(replace(raw,"7E8 10 14","7E9 10 14"),inspect_can);
            rejects(replace(raw,"\"observed_protocol\":6","\"observed_protocol\":8"),inspect_can);
        }
    }

    for(auto transport:{"LINUX_SOCKETCAN_ISOTP","WINDOWS_J2534_ISOTP","ANDROID_ELM_ISOTP"}){
        const auto raw=can_report(transport,true);
        const auto checked=inspect_can(cd::json::parse_report(raw));
        assert(checked.all_frames_stable&&checked.pair.tx==0x18DA10F1&&checked.pair.rx==0x18DAF110);
        const auto proof=cd::json::parse_report(net::historical_can_freeze_report(checked,std::string(64,'a')));
        assert(!proof.at("timing_independently_verified").boolean()&&!proof.at("permits_programming").boolean());
        assert(proof.at("expected_vin_independently_supplied").boolean());
        rejects(replace(raw,"18DA10F1","18da10f1"),inspect_can);
        rejects(replace(raw,"\"transport_problem\":null","\"transport_problem\":\"\""),inspect_can);
        rejects(replace(raw,"\"number\":60.0","\"number\":true"),inspect_can);
        assert(inspect_can(cd::json::parse_report(replace(raw,"\"number\":60.0","\"number\":60"))).all_frames_stable);
        rejects(replace(raw,"\"permits_programming\":false","\"permits_programming\":true"),inspect_can);
        rejects(replace(raw,"\"duration_ms\":6","\"duration_ms\":-1"),inspect_can);
        const auto partial=replace(replace(raw,"\"transport_problem\":null","\"transport_problem\":\"TRANSPORT_ERROR\""),
            "\"execution_completed\":true","\"execution_completed\":false");
        const auto interrupted=inspect_can(cd::json::parse_report(partial));
        assert(!interrupted.execution_completed&&interrupted.result.completed);
        if(std::string_view(transport)=="WINDOWS_J2534_ISOTP")
            rejects(replace(raw,"\"profile\":34","\"profile\":33"),inspect_can);
        if(std::string_view(transport)=="ANDROID_ELM_ISOTP"){
            assert(inspect_can(cd::json::parse_report(can_report(transport,true,true))).all_frames_stable);
            for(auto probe:{"A7>","7\\r8>","OK>",""}){
                rejects(replace(raw,"\"raw_protocol_response\":\"7>\"",
                    "\"raw_protocol_response\":"+quote(probe)),inspect_can);
            }
            const auto v=can_lines(responses.front(),"18DAF110");
            for(const std::string damaged:{"18DAF110 10 14 49 02 01 31 47 31>",
                "18DAF110 01 42\r18DAF110 01 42>",
                "18DAF110 10 14 49 02 01 31 47 31\r18DAF110 22 46 41 31 45 33 30 44>"}){
                rejects(replace(raw,quote(v),quote(damaged)),inspect_can);
            }
            rejects(replace(raw,"\"step\":1","\"step\":0"),inspect_can);
            rejects(replace(raw,quote(can_lines(responses[1],"18DAF110")),
                quote(can_lines(unhex("42000000000000"),"18DAF110"))),inspect_can);
        }
    }
    const auto inspect_legacy=[](const cd::json::Value& v){return old::inspect_historical_freeze(v,std::string(vin));};
    for(unsigned variant=1;variant<=5;++variant)for(unsigned host=0;host<3;++host){
        const bool driver=host==1,android=host==2;
        const auto raw=legacy_report(driver,variant,android);
        auto r=inspect_legacy(cd::json::parse_report(raw));
        assert(r.execution_completed&&r.all_frames_stable&&r.driver==driver);
        const auto proof=cd::json::parse_report(old::historical_freeze_report(r,std::string(64,'a')));
        assert(!proof.at("physically_addressed").boolean()&&!proof.at("physical_vehicle_verified").boolean());
        assert(!proof.at("permits_programming").boolean()&&!proof.at("driver_checksums_independently_verified").boolean());
        assert(proof.at("legacy_checksums_independently_verified").boolean()==!driver);
        rejects(replace(raw,"\"number\":60.0","\"number\":61.0"),inspect_legacy);
        rejects(replace(raw,"\"payload_hex\":\"42050064\"","\"payload_hex\":\"42050065\""),inspect_legacy);
        rejects(replace(raw,"\"logical_query\":3","\"logical_query\":2"),inspect_legacy);
        rejects(replace(raw,"\"selected_response_source\":\"10\"","\"selected_response_source\":\"11\""),inspect_legacy);
        rejects(replace(raw,"\"physically_addressed\":false","\"physically_addressed\":true"),inspect_legacy);
        rejects(replace(raw,"\"all_frames_stable\":true","\"all_frames_stable\":false"),inspect_legacy);
        if(!driver){
            const auto probe=quote("ATDPN\r"+std::to_string(variant)+">");
            const auto wrong=quote("ATDPN\r"+std::to_string(variant==5?1:variant+1)+">");
            rejects(replace(raw,probe,wrong),inspect_legacy);
            assert(inspect_legacy(cd::json::parse_report(replace(raw,probe,quote("atdpn\r"+std::to_string(variant)+">")))).all_frames_stable);
        }else{
            const std::string request=variant>=4?"C233F10100":variant==1?"616AF10100":"686AF10100";
            auto changed=request;changed[0]=changed[0]=='0'?'1':'0';
            rejects(replace(raw,"\"tx_hex\":"+quote(request),"\"tx_hex\":"+quote(changed)),inspect_legacy);
        }
        const auto interrupted=replace(replace(raw,"\"transport_problem\":null","\"transport_problem\":\"CANCELLED\""),
            "\"execution_completed\":true","\"execution_completed\":false");
        const auto partial=inspect_legacy(cd::json::parse_report(interrupted));
        assert(!partial.execution_completed&&!partial.all_frames_stable);
    }
    const auto multi=legacy_report(false,2,false,true);
    assert(inspect_legacy(cd::json::parse_report(multi)).all_frames_stable);
    rejects(replace(multi,"[\"18\",\"19\"]","[\"19\",\"18\"]"),inspect_legacy);
    rejects(replace(multi,"[\"18\",\"19\"]","[\"18\"]"),inspect_legacy);
    rejects(replace(multi,"[\"18\",\"19\"]","[\"18\",\"18\"]"),inspect_legacy);
}
