#include "j1979_live_history.hpp"
#include "j1979_catalogue_projection.hpp"
#include "j1979_socket_campaign.hpp"
#include "j1979_can_freeze_history.hpp"
#include "j1979_historical_freeze.hpp"
#include "j1979_native_report_detail.hpp"
#include <array>
#include <algorithm>
#include <cassert>
#include <fstream>
#include <stdexcept>

namespace {
using cd::json::Value;
using cd::json::quote;
using cd::legacy::Data;
using cd::legacy::hex;
using cd::network::history::inspect_historical_live;
constexpr std::string_view vin="1G1FA1RXXR0123456";
std::string identity(){
    Data bytes{0x49,2,1};bytes.insert(bytes.end(),vin.begin(),vin.end());return hex(bytes);
}
std::string can_lines(const Data& p){
    const auto line=[](const Data& data){
        std::string out="7E8";for(auto b:data)out+=" "+hex(Data{b});return out;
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
std::string row(std::string_view phase,std::string_view q,std::string_view reply,unsigned start,
    unsigned cycle=0,unsigned pid=0,bool raw=false,bool adapter=false){
    const bool sample=phase=="SAMPLE";
    std::string out="{\"phase\":"+quote(phase)+",\"request_hex\":"+quote(q)+",\"response_hex\":"+quote(reply)+
        ",\"status\":"+quote(sample&&raw?"RAW":"PASSED")+",\"detail\":"+(sample&&raw?"\"RAW_UNINTERPRETED\"":"null")+
        ",\"started_elapsed_ms\":"+std::to_string(start)+",\"elapsed_ms\":"+std::to_string(start+1)+",\"duration_ms\":1";
    if(sample){
        out+=",\"cycle\":"+std::to_string(cycle)+",\"pid\":"+std::to_string(pid);
        if(!raw)out+=",\"measurement\":"+std::string(pid==5?
            R"({"pid":5,"name":"coolant-temperature","unit":"degC","number":60})":
            R"({"pid":12,"name":"engine-rpm","unit":"rpm","number":2000})");
    }
    if(adapter)out+=",\"raw_adapter_response\":"+quote(can_lines(cd::network::history::detail::bytes(Value{std::string(reply)},4095)));
    return out+"}";
}
std::string stats(unsigned pid,bool raw){
    const auto name=pid==5?"coolant-temperature":"engine-rpm",unit=pid==5?"degC":"rpm";
    const auto n=std::to_string(pid==5?60:2000);
    return "{\"pid\":"+std::to_string(pid)+",\"attempted\":2,\"status_counts\":{"+
        quote(raw?"RAW":"PASSED")+":2},\"name\":"+(raw?"null":quote(name))+
        ",\"unit\":"+(raw?"null":quote(unit))+",\"minimum\":"+(raw?"null":n)+
        ",\"maximum\":"+(raw?"null":n)+",\"mean\":"+(raw?"null":n)+
        ",\"last_verified_value\":"+(raw?"null":n)+",\"last_verified_elapsed_ms\":"+
        (raw?"null":std::to_string(pid==5?103:104))+"}";
}
std::string report(bool raw=false,bool adapter=false){
    return "{\"schema\":\"camarodiag-j1979-live-v1\",\"tx_can_id\":\"7E0\",\"rx_can_id\":\"7E8\","
        "\"declared_vin\":"+quote(vin)+",\"observed_vin\":"+quote(vin)+
        ",\"selected_pids\":[5,12],\"advertised_pids\":[5,12],\"inventory_complete\":true,"
        "\"requested_cycles\":2,\"completed_cycles\":2,\"interval_ms\":100,\"budget_ms\":1000,"
        "\"duration_ms\":105,\"completed\":true,\"stop_reason\":null,\"raw_only\":"+(raw?"true":"false")+
        (adapter?",\"expected_protocol\":6,\"observed_protocol\":6,\"raw_protocol_response\":\"6>\"":"")+
        ",\"admission\":["+row("INITIAL_VIN","0902",identity(),0,0,0,raw,adapter)+","+
        row("INVENTORY","0100","410008100000",1,0,0,raw,adapter)+","+
        row("FINAL_VIN","0902",identity(),104,0,0,raw,adapter)+"],\"observations\":["+
        row("SAMPLE","0105","410564",2,1,5,raw,adapter)+","+row("SAMPLE","010C","410C1F40",3,1,12,raw,adapter)+","+
        row("SAMPLE","0105","410564",102,2,5,raw,adapter)+","+row("SAMPLE","010C","410C1F40",103,2,12,raw,adapter)+
        "],\"summary\":["+stats(5,raw)+","+stats(12,raw)+"],\"multi_signal_summary\":[]}";
}
void replace(std::string& s,std::string_view from,std::string_view to){
    const auto p=s.find(from);assert(p!=std::string::npos);s.replace(p,from.size(),to);
}
std::string legacy_report(bool raw_only=true){
    using cd::legacy::Protocol;
    auto source=report(raw_only,false);
    replace(source,"camarodiag-j1979-live-v1","camarodiag-j1979-legacy-live-v1");
    replace(source,"\"tx_can_id\":\"7E0\",\"rx_can_id\":\"7E8\",",
        "\"expected_protocol\":2,\"selected_response_source\":\"10\",\"physically_addressed\":false,");
    source.pop_back();
    source+=",\"transport_exchanges\":[";
    bool first=true;
    auto wire=[](const Data& payload){
        Data bytes{0x48,0x6b,0x10};bytes.insert(bytes.end(),payload.begin(),payload.end());
        bytes.push_back(cd::legacy::checksum(Protocol::vpw,bytes));return hex(bytes)+"\r";
    };
    auto exchange=[&](unsigned index,std::string_view command,const std::vector<Data>& payloads){
        if(!first)source+=',';
        first=false;
        std::string raw;
        for(const auto& payload:payloads)raw+=wire(payload);
        if(command=="ATDPN")raw="2";
        source+="{\"logical_query\":"+std::to_string(index)+",\"request_hex\":"+quote(command)+
            ",\"status\":\"PASSED\",\"raw_response\":"+quote(raw)+",\"frames\":[";
        if(command!="ATDPN"){
            bool first_frame=true;
            for(const auto& frame:cd::legacy::frames(Protocol::vpw,command,raw)){
                if(!first_frame)source+=',';
                first_frame=false;
                source+="{\"source\":\"10\",\"raw_hex\":"+quote(hex(frame.raw))+
                    ",\"payload_hex\":"+quote(hex(frame.payload))+"}";
            }
        }
        source+="]}";
    };
    auto identify=[&](unsigned index){
        exchange(index,"0100",{{0x41,0,0x08,0x10,0,0}});
        exchange(index,"ATDPN",{});
        exchange(index,"0900",{{0x49,0,1,0xc0,0,0,0}});
        exchange(index,"0901",{{0x49,1,5}});
        Data encoded(3,0);encoded.insert(encoded.end(),vin.begin(),vin.end());
        std::vector<Data> fragments;
        for(unsigned i=0;i<5;++i){
            Data row{0x49,2,static_cast<std::uint8_t>(i+1)};
            row.insert(row.end(),encoded.begin()+i*4,encoded.begin()+i*4+4);
            fragments.push_back(std::move(row));
        }
        exchange(index,"0902",fragments);
    };
    identify(0);exchange(1,"0100",{{0x41,0,0x08,0x10,0,0}});
    exchange(2,"0105",{{0x41,5,100}});exchange(3,"010C",{{0x41,12,0x1f,0x40}});
    exchange(4,"0105",{{0x41,5,100}});exchange(5,"010C",{{0x41,12,0x1f,0x40}});
    identify(6);source+="]}";return source;
}
void historical_gap_regressions(){
    using namespace cd::network::history;
    using Object=Value::Object;
    const auto number=[](unsigned n){return Value{cd::json::Integer{std::to_string(n)}};};
    const auto word=[](std::string s){return Value{std::move(s)};};
    auto archive=cd::json::parse_report(report()).object();
    auto rows=archive.at("observations").array();
    auto row=rows[2].object();
    row["status"]=word("TIMEOUT");row["detail"]=word("TIMEOUT");
    row["response_hex"]=Value{};row["measurement"]=Value{};
    rows[2]=Value{row};
    row=rows[3].object();
    row["status"]=word("NEGATIVE");row["detail"]=word("NRC_11");
    row["response_hex"]=word("7F0111");row["measurement"]=Value{};
    rows[3]=Value{row};
    archive["observations"]=Value{rows};
    auto summaries=archive.at("summary").array();
    for(unsigned i=0;i<2;++i){
        auto stats=summaries[i].object();
        stats["status_counts"]=Value{Object{{"PASSED",number(1)},{i==0?"TIMEOUT":"NEGATIVE",number(1)}}};
        stats["last_verified_elapsed_ms"]=number(3+i);
        summaries[i]=Value{std::move(stats)};
    }
    archive["summary"]=Value{summaries};
    const Value archived{archive};
    const auto checked=inspect_historical_live(archived,std::string(vin));
    assert(checked.completed&&checked.final_identity);
    const auto& values=checked.proof.at("summary").array();
    assert(values[0].at("mean").finite_number()==60&&values[1].at("mean").finite_number()==2000);
    const auto csv=historical_live_csv(archived,std::string(vin));
    assert(csv.find("2,05,102,103,1,TIMEOUT,,,0105,,TIMEOUT\r\n")!=std::string::npos);
    assert(csv.find("2,0C,103,104,1,NEGATIVE,,,010C,7F0111,NRC_11\r\n")!=std::string::npos);
    const auto deny=[&](const Value& v){bool caught=false;try{(void)inspect_historical_live(v);}
        catch(const std::invalid_argument&){caught=true;}assert(caught);};
    {
        auto missed=rows[2].object();missed["measurement"]=rows[0].at("measurement");
        auto forged=rows;forged[2]=Value{missed};
        auto copy=archive;copy["observations"]=Value{forged};
        deny(Value{copy});
        missed["measurement"]=Value{};missed["response_hex"]=word("410564");
        forged[2]=Value{missed};copy["observations"]=Value{forged};
        deny(Value{copy});
    }
}
// Independent historical fixture for numeric multi-signal and trim archives.
// Each signal's summary includes its own sample count and missing count.
std::string signal(unsigned pid,std::string_view name,std::string_view unit,unsigned encoded,double value){
    return "{\"pid\":"+std::to_string(pid)+",\"name\":"+quote(name)+",\"unit\":"+quote(unit)+
        ",\"raw_encoded\":"+std::to_string(encoded)+",\"number\":"+std::to_string(value)+"}";
}
std::string channel(unsigned pid,std::string_view name,std::string_view unit,unsigned count,
    double minimum,double maximum,double mean,double last,unsigned elapsed){
    return "{\"pid\":"+std::to_string(pid)+",\"name\":"+quote(name)+",\"unit\":"+quote(unit)+
        ",\"count\":"+std::to_string(count)+",\"attempted\":2,\"missing\":"+std::to_string(2-count)+
        ",\"minimum\":"+std::to_string(minimum)+",\"maximum\":"+std::to_string(maximum)+
        ",\"mean\":"+std::to_string(mean)+",\"last_verified_value\":"+std::to_string(last)+
        ",\"last_verified_elapsed_ms\":"+std::to_string(elapsed)+"}";
}
std::string channel_report(bool trim,bool layout=true){
    const unsigned pid=trim?6:0x67;
    const auto command=trim?"0106":"0167";
    const auto first_name=trim?"short-term-fuel-trim-bank-1":"coolant-1";
    const auto second_name=trim?"short-term-fuel-trim-bank-3":"coolant-2";
    const auto unit=trim?"%":"degC";
    const unsigned start=trim?(layout?3:2):5;
    std::string admission=row("INITIAL_VIN","0902",identity(),0);
    if(trim){
        admission+=","+row("INVENTORY","0100",layout?"410004000008":"410004000000",1);
        if(layout)admission+=","+row("TRIM_LAYOUT","011D","411D30",2);
    }else{
        admission+=","+row("INVENTORY","0100","410000000001",1)+","+
            row("INVENTORY","0120","412000000001",2)+","+
            row("INVENTORY","0140","414000000001",3)+","+
            row("INVENTORY","0160","416002000000",4);
    }
    admission+=","+row("FINAL_VIN","0902",identity(),start+101);
    auto sample=[&](unsigned cycle,std::string_view reply,std::string_view signals,bool second){
        auto r=row("SAMPLE",command,reply,start+(cycle-1)*100,cycle,pid,true);
        replace(r,"\"RAW_UNINTERPRETED\"",trim&&!layout&&!second?"\"UPPER_BANK_UNVERIFIED\"":"null");
        if(trim&&second)replace(r,"\"status\":\"RAW\"","\"status\":\"PASSED\"");
        r.pop_back();return r+",\"multi_signals\":["+std::string(signals)+"]}";
    };
    auto first=signal(pid,first_name,unit,trim?128:90,trim?0:50);
    if(!trim||layout)first+=","+signal(pid,second_name,unit,trim?144:40,trim?12.5:0);
    const auto second=signal(pid,first_name,unit,trim?144:100,trim?12.5:60);
    auto summaries=channel(pid,first_name,unit,2,trim?0:50,trim?12.5:60,trim?6.25:55,trim?12.5:60,start+101);
    if(!trim||layout)summaries+=","+channel(pid,second_name,unit,1,trim?12.5:0,trim?12.5:0,trim?12.5:0,trim?12.5:0,start+1);
    const auto selection=std::to_string(pid);
    std::string out="{\"schema\":\"camarodiag-j1979-live-v1\",\"tx_can_id\":\"7E0\",\"rx_can_id\":\"7E8\","
        "\"declared_vin\":"+quote(vin)+",\"observed_vin\":"+quote(vin)+",\"selected_pids\":["+selection+
        "],\"advertised_pids\":["+selection+(trim&&layout?",29":"")+"],\"inventory_complete\":true,"
        "\"requested_cycles\":2,\"completed_cycles\":2,\"interval_ms\":100,\"budget_ms\":10000,"
        "\"duration_ms\":"+std::to_string(start+102)+",\"completed\":true,\"stop_reason\":null,\"raw_only\":false,";
    if(trim)out+="\"trim_layout\":{\"state\":"+quote(layout?"VERIFIED":"NOT_ADVERTISED_BY_SELECTED_ECU")+
        ",\"raw_encoded\":"+(layout?std::string("48"):std::string("null"))+"},";
    return out+"\"admission\":["+admission+"],\"observations\":["+
        sample(1,trim?"41068090":"4167035A28",first,false)+","+
        sample(2,trim?"410690":"4167016428",second,true)+"],\"summary\":[{\"pid\":"+selection+
        ",\"attempted\":2,\"status_counts\":"+(trim?std::string("{\"RAW\":1,\"PASSED\":1}"):std::string("{\"RAW\":2}"))+
        ",\"name\":null,\"unit\":null,\"minimum\":null,\"maximum\":null,\"mean\":null,\"last_verified_value\":null,"
        "\"last_verified_elapsed_ms\":null}],\"multi_signal_summary\":["+summaries+"]}";
}
void historical_catalogue_exact_projection(){
    namespace cat=cd::catalogue;
    const std::string pin(64,'a'),cat_sha(64,'b');
    const auto catalogue=cat::parse_catalogue(
        "{\"schema\":\"camarodiag-j1979-pid-catalogue-v1\",\"edition\":\"synthetic test\","
        "\"reference_name\":\"synthetic fixture\",\"reference_sha256\":"+quote(pin)+
        R"(,"definitions":[{"pid":241,"payload_bytes":3,"protocols":["CAN","LEGACY"],"reference":"fixture section 1","signals":[
        {"name":"signed sample","unit":"fixture unit","bits":{"offset":8,"width":16,"order":"LE_BYTES"},
        "signed":true,"scale":[1,3],"offset":[1,2],"reference":"fixture section 1.1",
        "presence":{"bits":{"offset":0,"width":8,"order":"MSB0"},"mask":128,"equals":128},
        "unavailable":[65535],"range":[[-100,1],[100,1]]},
        {"name":"state","unit":"state","bits":{"offset":6,"width":2,"order":"MSB0"},
        "signed":false,"scale":[1,1],"offset":[0,1],"reference":"fixture section 1.2",
        "enumeration":[{"raw":1,"label":"fixture state"}]}]}]})",
        cat::Mode::live,pin);
    auto raw=report(true,false);
    auto root=cd::json::parse_report(raw).object();
    const auto number=[](unsigned n){return Value{cd::json::Integer{std::to_string(n)}};};
    using Array=Value::Array;
    const Array pids{number(241),number(242)};
    root["selected_pids"]=Value{pids};root["advertised_pids"]=Value{pids};
    root["requested_cycles"]=number(4);root["completed_cycles"]=number(4);root["duration_ms"]=number(312);
    Array admission{cd::json::parse_report(row("INITIAL_VIN","0902",identity(),0))};
    for(unsigned base=0;base<=224;base+=32){
        const auto page=hex(Data{static_cast<std::uint8_t>(base)});
        admission.push_back(cd::json::parse_report(row("INVENTORY","01"+page,
            "41"+page+(base==224?"0000C000":"00000001"),1+base/32)));
    }
    admission.push_back(cd::json::parse_report(row("FINAL_VIN","0902",identity(),311)));
    root["admission"]=Value{std::move(admission)};
    constexpr std::array<std::string_view,4> replies{"41F181FEFF","41F1010000","41F180FFFF","41F18000"};
    Array samples,summary;
    for(unsigned i=0;i<4;++i){
        samples.push_back(cd::json::parse_report(row("SAMPLE","01F1",replies[i],9+100*i,i+1,241,true)));
        samples.push_back(cd::json::parse_report(row("SAMPLE","01F2","41F200",10+100*i,i+1,242,true)));
    }
    root["observations"]=Value{std::move(samples)};
    for(unsigned pid:{241u,242u}){
        auto r=cd::json::parse_report(stats(pid,true)).object();
        r["attempted"]=number(4);r["status_counts"]=Value{Value::Object{{"RAW",number(4)}}};
        summary.emplace_back(std::move(r));
    }
    root["summary"]=Value{std::move(summary)};
    raw=cd::json::serialize(Value{root});
    const auto data=cat::Bytes{reinterpret_cast<const std::uint8_t*>(raw.data()),raw.size()};
    const auto archived=cat::project_historical_report(data,vin,0,0,0,0,catalogue,
        cd::socketcampaign::sha256(raw),cat_sha,true);
    const auto result=cd::json::parse(cat::historical_projection_report(catalogue,archived,true));
    const auto& rows=result.at("rows").array();
    assert(rows.size()==8);
    assert(rows[0].at("signals").array()[0].at("value").at("numerator").string()=="-1");
    assert(rows[0].at("signals").array()[0].at("value").at("denominator").string()=="6");
    assert(rows[0].at("signals").array()[1].at("enumeration").string()=="fixture state");
    assert(rows[2].at("signals").array()[0].at("status").string()=="NOT_PRESENT");
    assert(rows[4].at("signals").array()[0].at("status").string()=="UNAVAILABLE");
    assert(rows[6].at("projection_status").string()=="DOCUMENTED_WIDTH_MISMATCH");
    assert(result.at("counts").at("PROJECTED").unsigned_integer()==3);
    assert(result.at("counts").at("NO_DOCUMENTED_DEFINITION").unsigned_integer()==4);
    assert(result.at("counts").at("DOCUMENTED_WIDTH_MISMATCH").unsigned_integer()==1);
}
void catalogue_projection(){
    namespace cat=cd::catalogue;
    const std::string pin(64,'a'),cat_sha(64,'b');
    const auto catalogue=cat::parse_catalogue(
        "{\"schema\":\"camarodiag-j1979-pid-catalogue-v1\",\"edition\":\"synthetic fixture\","
        "\"reference_name\":\"fixture\",\"reference_sha256\":\""+pin+"\",\"definitions\":["
        "{\"pid\":5,\"payload_bytes\":1,\"protocols\":[\"CAN\",\"LEGACY\"],\"reference\":\"fixture\","
        "\"signals\":[{\"name\":\"coolant\",\"unit\":\"degC\",\"reference\":\"fixture\","
        "\"bits\":{\"offset\":0,\"width\":8,\"order\":\"MSB0\"},\"signed\":false,\"scale\":[1,1],\"offset\":[-40,1]}]},"
        "{\"pid\":12,\"payload_bytes\":2,\"protocols\":[\"CAN\",\"LEGACY\"],\"reference\":\"fixture\","
        "\"signals\":[{\"name\":\"rpm\",\"unit\":\"rpm\",\"reference\":\"fixture\","
        "\"bits\":{\"offset\":0,\"width\":16,\"order\":\"MSB0\"},\"signed\":false,\"scale\":[1,4],\"offset\":[0,1]}]}]}",
        cat::Mode::live,pin);
    const auto run=[&](const std::string& source,unsigned tx,unsigned rx,unsigned protocol,unsigned source_id,
        std::string_view expected=vin){
        const auto data=cat::Bytes{reinterpret_cast<const std::uint8_t*>(source.data()),source.size()};
        return cat::project_historical_report(data,expected,tx,rx,protocol,source_id,catalogue,
            cd::socketcampaign::sha256(source),cat_sha);
    };
    for(bool adapter:{false,true}){
        const auto raw=report(true,adapter);
        const auto result=run(raw,0x7e0,0x7e8,0,0);
        assert(result.application_report_only&&result.historical_transcript_replayed==adapter);
        assert(result.completed&&result.identity_rechecked&&result.rows.size()==4);
        for(const auto& row:result.rows){
            assert(row.source_status=="RAW"&&row.status=="PROJECTED"&&row.signals.size()==1);
            assert(row.signals[0].value->numerator==(row.pid==5?"60":"2000"));
        }
        const auto projected=cd::json::parse_report(cat::report(catalogue,result));
        assert(projected.at("source_report_sha256").string()==cd::socketcampaign::sha256(raw));
        assert(projected.at("source_application_replay_verified").boolean());
        assert(!projected.at("native_capture_replayed").boolean()&&!projected.at("transport_recipe_replayed").boolean());
        assert(projected.at("historical_transport_transcript_replayed").boolean()==adapter);
        assert(cat::projection_csv(catalogue,result).find("historical_transport_transcript_replayed")!=std::string::npos);
    }
    const auto inner=report(true,false);
    const auto wrapped=[&](std::string_view completion){
        return "{\"schema\":\"camarodiag-j1979-live-v1\",\"tx_can_id\":\"7E0\",\"rx_can_id\":\"7E8\",\"completed\":"+
            std::string(completion)+",\"result\":"+inner+"}";
    };
    for(auto state:{"true","false"}){
        const auto cancelled=run(wrapped(state),0x7e0,0x7e8,0,0);
        assert(cancelled.completed==(std::string_view(state)=="true"));
        assert(cancelled.identity_rechecked&&cancelled.rows.size()==4);
        const auto exported=cd::json::parse_report(cat::report(catalogue,cancelled));
        assert(exported.at("source_completed").boolean()==cancelled.completed);
    }
    const auto nested="{\"liveReport\":"+wrapped("false")+"}";
    assert(!run(nested,0x7e0,0x7e8,0,0).completed);
    bool invalid_completion=false;
    try{(void)run(wrapped("\"false\""),0x7e0,0x7e8,0,0);}
    catch(const std::exception&){invalid_completion=true;}
    assert(invalid_completion);
    // Archived exports use the declared scope only; do not silently relabel
    // them as native evidence with an independently supplied CAN pair.
    const auto archive=[&](const std::string& raw){
        const auto data=cat::Bytes{reinterpret_cast<const std::uint8_t*>(raw.data()),raw.size()};
        return cat::project_historical_report(data,vin,0,0,0,0,catalogue,
            cd::socketcampaign::sha256(raw),cat_sha,true);
    };
    const auto archived=archive(inner);
    const auto old=cd::json::parse(cat::historical_projection_report(catalogue,archived));
    assert(old.at("schema").string()=="camarodiag-j1979-catalogue-projection-v1");
    assert(old.at("source_replay_verified").boolean()&&!old.find("final_identity_verified"));
    assert(!old.find("native_capture_replayed")&&!old.at("channel").find("extended"));
    assert(old.at("channel").at("tx").unsigned_integer()==0x7e0);
    assert(old.at("rows").array()[0].at("signals").array()[0].at("value").at("numerator").string()=="60");
    const auto local=cd::json::parse(cat::historical_projection_report(catalogue,archived,true));
    assert(local.at("schema").string()=="camarodiag-j1979-catalogue-local-projection-v1");
    assert(!local.at("source_replay_verified").boolean()&&local.at("source_application_replay_verified").boolean());
    assert(local.at("final_identity_verified").boolean());
    assert(!cd::json::parse(cat::historical_projection_report(catalogue,archive(wrapped("false")))).at("source_completed").boolean());
    bool native_rejected=false;
    try{(void)cat::report(catalogue,archived);}catch(const std::invalid_argument&){native_rejected=true;}
    assert(native_rejected);
    native_rejected=false;
    try{(void)cat::projection_csv(catalogue,archived);}catch(const std::invalid_argument&){native_rejected=true;}
    assert(native_rejected);
    const auto legacy_archive=archive(legacy_report());
    const auto old_legacy=cd::json::parse(cat::historical_projection_report(catalogue,legacy_archive));
    assert(old_legacy.at("channel").at("link_checksum_verified").boolean());
    assert(!cd::json::parse(cat::historical_projection_report(catalogue,legacy_archive,true)).at("channel").find("link_checksum_verified"));
    const auto legacy=legacy_report();
    const auto result=run(legacy,0,0,2,0x10);
    assert(result.transport==cat::Transport::legacy&&result.historical_transcript_replayed&&result.rows.size()==4);
    assert(result.rows[1].signals[0].value->numerator=="2000");
    const auto legacy_json=cd::json::parse_report(cat::report(catalogue,result));
    assert(legacy_json.at("channel").at("source").unsigned_integer()==0x10);
    assert(!legacy_json.at("transport_frames_replayed").boolean());
    assert(!legacy_json.at("physical_vehicle_verified").boolean());
    const auto deny=[](auto f){bool failed=false;try{f();}catch(const std::invalid_argument&){failed=true;}assert(failed);};
    deny([&]{run(report(false,false),0x7e0,0x7e8,0,0);});
    deny([&]{run(report(true,false),0x7e1,0x7e9,0,0);});
    deny([&]{run(report(true,false),0x7e0,0x7e8,0,0,"1G1FA1RXXR0123457");});
    deny([&]{run(legacy,0,0,2,0x11);});
    deny([&]{run(legacy,0x7e0,0x7e8,0,0);});
    auto damaged=legacy;replace(damaged,"\"payload_hex\":\"410564\"","\"payload_hex\":\"410565\"");
    deny([&]{run(damaged,0,0,2,0x10);});
}
void rejected(std::string s,std::string_view from,std::string_view to){
    replace(s,from,to);bool bad=false;
    try{(void)inspect_historical_live(cd::json::parse_report(s));}catch(const std::invalid_argument&){bad=true;}
    assert(bad);
}
}
int main(int argc,char** argv){
    if(argc==4&&std::string_view(argv[1])=="--write-cli-fixtures"){
        std::ofstream first(argv[2],std::ios::binary),second(argv[3],std::ios::binary);
        first<<report();second<<report()<<"\n";
        first.close();second.close();return first&&second?0:2;
    }
    if(argc==3&&std::string_view(argv[1])=="--write-catalogue-cli-fixture"){
        std::ofstream out(argv[2],std::ios::binary);
        out<<report(true,false);out.close();return out?0:2;
    }
    if(argc==4&&std::string_view(argv[1])=="--write-historical-csv-fixture"){
        const std::string_view kind(argv[2]);
        std::string capture;
        if(kind=="numeric")capture=report();
        else if(kind=="raw")capture=report(true,false);
        else if(kind=="legacy")capture=legacy_report(false);
        else if(kind=="multi")capture=channel_report(false);
        else return 2;
        std::ofstream out(argv[3],std::ios::binary);out<<capture;out.close();return out?0:2;
    }
    if(argc!=1)return 2;
    // Local failures contain an approved plan and a negative terminal
    // declaration, not fabricated measurements or verified capture claims.
    const auto rejects_startup=[](const Value& value){
        bool rejected=false;
        try{(void)inspect_historical_live(value);}catch(const std::invalid_argument&){rejected=true;}
        assert(rejected);
    };
    for(const bool legacy:{false,true})for(const bool raw:{false,true}){
        using namespace cd::network::history;
        HistoricalLive failure{};failure.vin=vin;failure.pair={0x7e0,0x7e8};failure.raw_only=raw;
        failure.cycles=2;failure.interval=100;failure.budget=1000;failure.pids={5,12};
        if(legacy){failure.protocol=cd::legacy::Protocol::vpw;failure.source=0x10;}
        for(const auto stop:{"TRANSPORT_UNAVAILABLE","CANCELLED","ADAPTER_CONFIGURATION_FAILED"}){
            failure.stop=stop;
            const auto report=historical_live_startup_failure(failure,legacy?"/dev/ttyUSB0":"can0");
            assert(!report.at("completed").boolean()&&report.at("stop_reason").string()==stop);
            assert(report.at("observations").array().empty()&&report.at("admission").array().empty());
            assert(!report.at("native_capture_replayed").boolean()&&report.at("source_capture_sha256").null());
            assert(report.at("source_report_sha256").null()&&report.at("summary").array().size()==2);
            assert(report.at("summary").array()[0].at("attempted").unsigned_integer()==0);
            assert(report.at("summary").array()[0].at("mean").null());
            assert(report.at("cancelled").boolean()==(std::string_view(stop)=="CANCELLED"));
            const auto proof=inspect_historical_live(report,std::string(vin));
            assert(!proof.completed&&!proof.final_identity);
            if(legacy)assert(!proof.channel.at("link_checksum_verified").boolean());
            const auto csv=historical_live_csv(report,std::string(vin));
            assert(std::count(csv.begin(),csv.end(),'\n')==1&&csv.ends_with("\r\n"));
            auto fields=report.object();
            fields["native_capture_replayed"]=Value{true};
            rejects_startup(Value{fields});
            fields=report.object();fields["source_capture_sha256"]=Value{std::string(64,'a')};
            rejects_startup(Value{fields});
        }
    }
    catalogue_projection();
    historical_catalogue_exact_projection();
    historical_gap_regressions();
    const auto trim=channel_report(true),trim_missing=channel_report(true,false),coolant=channel_report(false);
    const auto checked_trim=inspect_historical_live(cd::json::parse_report(trim));
    const auto checked_missing=inspect_historical_live(cd::json::parse_report(trim_missing));
    const auto checked_coolant=inspect_historical_live(cd::json::parse_report(coolant));
    assert(checked_trim.completed&&checked_missing.completed&&checked_coolant.completed);
    const auto& values=checked_coolant.proof.at("multi_signal_summary").array();
    assert(values.size()==2&&values[0].at("mean").finite_number()==55);
    assert(values[1].at("mean").finite_number()==0&&values[1].at("missing").unsigned_integer()==1);
    rejected(coolant,"\"raw_encoded\":90","\"raw_encoded\":0");
    rejected(coolant,"\"number\":50.000000","\"number\":999.000000");
    rejected(coolant,"\"mean\":55.000000","\"mean\":123.000000");
    rejected(coolant,"\"missing\":1","\"missing\":0");
    rejected(trim,"\"raw_encoded\":48","\"raw_encoded\":255");
    rejected(trim,"\"number\":12.500000","\"number\":0.000000");
    const std::array trim_recordings{checked_trim,checked_missing};
    const std::array trim_digests{std::string(64,'c'),std::string(64,'d')};
    const auto trim_comparison=cd::network::history::compare_historical_live(trim_recordings,trim_digests);
    const auto& trim_channels=trim_comparison.at("channel_comparison").array();
    assert(trim_channels.size()==2&&trim_channels[0].at("mean_range").finite_number()==0);
    assert(trim_channels[0].at("all_recordings_have_channel").boolean());
    assert(!trim_channels[1].at("all_recordings_have_channel").boolean());
    assert(trim_channels[1].at("recordings").array()[1].null()&&trim_channels[1].at("mean_range").null());

    // Archived exports keep the old conditional column count and CRLF.
    using cd::network::history::historical_live_csv;
    constexpr std::string_view header="cycle,pid_hex,started_elapsed_ms,elapsed_ms,duration_ms,status,value,unit,request_hex,response_hex,detail";
    const auto numeric_csv=historical_live_csv(cd::json::parse_report(report()),std::string(vin));
    assert(numeric_csv.starts_with(std::string(header)+"\r\n"));
    assert(numeric_csv.find("1,05,2,3,1,PASSED,60.0,degC,0105,410564,\r\n")!=std::string::npos);
    assert(numeric_csv.find("2,0C,103,104,1,PASSED,2000.0,rpm,010C,410C1F40,\r\n")!=std::string::npos);
    assert(std::count(numeric_csv.begin(),numeric_csv.end(),'\n')==5);
    const auto raw_csv=historical_live_csv(cd::json::parse_report(report(true,false)));
    assert(raw_csv.starts_with(std::string(header)+"\r\n"));
    assert(raw_csv.find("1,05,2,3,1,RAW,,,0105,410564,RAW_UNINTERPRETED\r\n")!=std::string::npos);
    assert(raw_csv.find("degC")==std::string::npos);
    const auto legacy_csv=historical_live_csv(cd::json::parse_report(legacy_report(false)));
    assert(legacy_csv==numeric_csv);
    const auto trim_csv=historical_live_csv(cd::json::parse_report(trim));
    const auto trim_missing_csv=historical_live_csv(cd::json::parse_report(trim_missing));
    assert(std::count(trim_csv.begin(),trim_csv.end(),'\n')==4);
    assert(trim_csv.find("12.5,%,0106,41068090,,short-term-fuel-trim-bank-3,144\r\n")!=std::string::npos);
    assert(trim_missing_csv.find("41068090,UPPER_BANK_UNVERIFIED,short-term-fuel-trim-bank-1,128\r\n")!=std::string::npos);
    assert(trim_missing_csv.find("short-term-fuel-trim-bank-3")==std::string::npos);
    const auto& trim_values=checked_trim.proof.at("multi_signal_summary").array();
    assert(trim_values.size()==2&&trim_values[0].at("mean").finite_number()==6.25);
    assert(trim_values[1].at("mean").finite_number()==12.5&&trim_values[1].at("missing").unsigned_integer()==1);
    const auto multi_csv=historical_live_csv(cd::json::parse_report(coolant));
    assert(multi_csv.starts_with(std::string(header)+",signal_name,raw_encoded\r\n"));
    assert(multi_csv.find("50.0,degC,0167,4167035A28,,coolant-1,90\r\n")!=std::string::npos);
    assert(multi_csv.find("0.0,degC,0167,4167035A28,,coolant-2,40\r\n")!=std::string::npos);
    assert(std::count(multi_csv.begin(),multi_csv.end(),'\n')==4);
    bool csv_denied=false;
    try{(void)historical_live_csv(cd::json::parse_report(report()),std::string("2G1FA1RXXR0123456"));}
    catch(const std::invalid_argument&){csv_denied=true;}
    assert(csv_denied);
    const auto source=report();
    auto r=inspect_historical_live(cd::json::parse_report(source),std::string(vin));
    assert(r.completed&&r.final_identity&&r.completed_cycles==2&&!r.adapter_replayed);
    assert(r.proof.at("summary").array()[0].at("mean").finite_number()==60);
    assert(r.proof.at("summary").array()[1].at("mean").finite_number()==2000);
    assert(!r.proof.at("physical_vehicle_verified").boolean());
    auto proof=cd::json::parse_report(cd::network::history::historical_live_report(r,"digest"));
    assert(proof.at("source_sha256").string()=="digest");
    rejected(source,"\"mean\":60","\"mean\":61");
    rejected(source,"\"last_verified_elapsed_ms\":103","\"last_verified_elapsed_ms\":104");
    rejected(source,"\"advertised_pids\":[5,12]","\"advertised_pids\":[5,13]");
    rejected(source,"\"request_hex\":\"0105\"","\"request_hex\":\"0106\"");
    rejected(source,"\"started_elapsed_ms\":102","\"started_elapsed_ms\":20");
    rejected(source,"\"completed_cycles\":2","\"completed_cycles\":1");
    auto enriched=source;
    replace(enriched,"\"inventory_complete\":true","\"inventory_complete\":true,\"inventory_pages\":[{\"mode\":1,\"base\":0,\"supported_ids\":[5,12],\"has_next_page\":false}],\"unverified_selected_pids\":[],\"vin_match\":\"MATCH\",\"cancelled\":false,\"not_executed\":[\"MODE_04_CLEAR\",\"MODE_08_CONTROL\"]");
    assert(inspect_historical_live(cd::json::parse_report(enriched)).completed);
    rejected(enriched,"\"supported_ids\":[5,12]","\"supported_ids\":[5,13]");
    rejected(enriched,"\"vin_match\":\"MATCH\"","\"vin_match\":\"MISMATCH\"");
    rejected(enriched,"\"cancelled\":false","\"cancelled\":true");
    rejected(enriched,"\"unverified_selected_pids\":[]","\"unverified_selected_pids\":[5]");
    rejected(enriched,"\"MODE_04_CLEAR\"","\"MODE_04_EXECUTED\"");
    auto windows=source;replace(windows,"\"selected_pids\":[5,12]","\"selected_pids\":\"BQw=\"");
    assert(inspect_historical_live(cd::json::parse_report(windows)).completed);
    rejected(windows,"\"BQw=\"","\"BQx=\"");
    // Historical envelopes may be direct or wrapped; aliases cannot coexist.
    assert(inspect_historical_live(cd::json::parse_report("{\"live\":"+source+"}")).completed);
    const auto rejects_value=[](const Value& v){
        bool failed=false;try{(void)inspect_historical_live(v);}catch(const std::exception&){failed=true;}assert(failed);
    };
    rejects_value(cd::json::parse_report("{\"live\":"+source+",\"liveReport\":"+source+"}"));
    rejected(source,"\"number\":60","\"number\":0");
    rejected(source,"\"rx_can_id\":\"7E8\"","\"rx_can_id\":\"7E9\"");
    // A channel cannot be moved to another observation or reordered even
    // when the overall aggregate would otherwise appear unchanged.
    auto altered_channels=cd::json::parse_report(coolant).object();
    auto channel_rows=altered_channels.at("observations").array();
    auto channel_first=channel_rows.front().object();
    auto reversed=channel_first.at("multi_signals").array();
    std::reverse(reversed.begin(),reversed.end());
    channel_first["multi_signals"]=Value{std::move(reversed)};
    channel_rows.front()=Value{channel_first};
    altered_channels["observations"]=Value{channel_rows};rejects_value(Value{altered_channels});
    altered_channels=cd::json::parse_report(coolant).object();
    channel_rows=altered_channels.at("observations").array();
    auto channel_second=channel_rows.back().object();
    auto extra=channel_second.at("multi_signals").array();
    extra.push_back(channel_rows.front().at("multi_signals").array().back());
    channel_second["multi_signals"]=Value{std::move(extra)};
    channel_rows.back()=Value{channel_second};altered_channels["observations"]=Value{channel_rows};
    rejects_value(Value{altered_channels});
    auto altered_trim=cd::json::parse_report(trim).object();
    auto trim_admission=altered_trim.at("admission").array();
    assert(trim_admission.size()==4);
    trim_admission.erase(trim_admission.begin()+2);
    altered_trim["admission"]=Value{std::move(trim_admission)};rejects_value(Value{altered_trim});
    rejected(trim,"\"missing\":1","\"missing\":0");

    rejected(source,"\"raw_only\":false","\"raw_only\":false,\"rawOnly\":false");
    rejected(source,"\"response_hex\":\"410564\"","\"response_hex\":\"410564\",\"responseHex\":\"410564\"");
    rejected(source,"\"completed\":true","\"completed\":true,\"physical_vehicle_verified\":true");
    auto removed=cd::json::parse_report(source).object();
    auto admission=removed.at("admission").array();admission.pop_back();
    removed["admission"]=Value{std::move(admission)};rejects_value(Value{removed});
    removed=cd::json::parse_report(source).object();
    auto observations=removed.at("observations").array();
    std::reverse(observations.begin(),observations.end());removed["observations"]=Value{std::move(observations)};
    rejects_value(Value{removed});
    for(bool raw_only:{false,true}){
        const auto legacy=legacy_report(raw_only);
        const auto checked=inspect_historical_live(cd::json::parse_report(legacy),std::string(vin));
        assert(checked.completed&&checked.raw_only==raw_only);
        auto root=cd::json::parse_report(legacy).object();
        auto exchanges=root.at("transport_exchanges").array();
        for(std::string_view command:{"0100","0900","0901","0902"}){
            for(std::string_view status:{"FAILED","NEGATIVE"}){
                auto changed=exchanges;
                auto it=std::find_if(changed.begin(),changed.end(),[&](const Value& v){return v.at("request_hex").string()==command;});
                assert(it!=changed.end());
                auto item=it->object();item["status"]=Value{std::string(status)};*it=Value{std::move(item)};
                auto altered=root;altered["transport_exchanges"]=Value{std::move(changed)};rejects_value(Value{altered});
            }
        }
        const auto probe=std::find_if(exchanges.begin(),exchanges.end(),[](const Value& v){return v.at("request_hex").string()=="ATDPN";});
        assert(probe!=exchanges.end());
        auto item=probe->object();item["raw_response"]=Value{std::string("atdpn\r2>")};
        *probe=Value{item};root["transport_exchanges"]=Value{exchanges};
        assert(inspect_historical_live(Value{root}).completed);
        for(std::string_view bad:{"3>","A2>","2\r3>"}){
            item["raw_response"]=Value{std::string(bad)};*probe=Value{item};
            root["transport_exchanges"]=Value{exchanges};rejects_value(Value{root});
        }
        root=cd::json::parse_report(legacy).object();exchanges=root.at("transport_exchanges").array();
        const auto sample=std::find_if(exchanges.begin(),exchanges.end(),[](const Value& v){return v.at("request_hex").string()=="0105";});
        assert(sample!=exchanges.end());item=sample->object();
        const auto original_item=item;
        for(auto raw_payload:{"410563","410564"}){
            Data wire{0x48,0x6b,static_cast<std::uint8_t>(std::string_view(raw_payload)=="410564"?0x11:0x10)};
            const auto payload=cd::legacy::unhex(raw_payload);wire.insert(wire.end(),payload.begin(),payload.end());
            wire.push_back(cd::legacy::checksum(cd::legacy::Protocol::vpw,wire));
            item["raw_response"]=Value{hex(wire)};*sample=Value{item};
            root["transport_exchanges"]=Value{exchanges};rejects_value(Value{root});
        }
        item=original_item;item["status"]=Value{std::string("NEGATIVE")};*sample=Value{item};
        root["transport_exchanges"]=Value{exchanges};rejects_value(Value{root});
        item=original_item;
        for(const Value& bad:{Value{},Value{std::string("NO DATA")},Value{std::string(32769,'A')}}){
            item["raw_response"]=bad;*sample=Value{item};
            root["transport_exchanges"]=Value{exchanges};rejects_value(Value{root});
        }
    }
    auto raw=report(true,true);
    auto replay=inspect_historical_live(cd::json::parse_report(raw));
    assert(replay.completed&&replay.raw_only&&replay.adapter_replayed);
    assert(replay.proof.at("summary").array()[0].at("mean").null());
    rejected(raw,"7E8 03 41 05 64","7E9 03 41 05 64");
    rejected(raw,"\"observed_protocol\":6","\"observed_protocol\":8");
    rejected(raw,"\"RAW_UNINTERPRETED\"","\"INTERPRETED\"");

    const std::array recordings{r,r};
    const std::array digests{std::string(64,'a'),std::string(64,'b')};
    const auto comparison=cd::network::history::compare_historical_live(recordings,digests);
    assert(comparison.at("shared_pids").array().size()==2);
    assert(comparison.at("comparison").array()[0].at("mean_range").finite_number()==0);
    assert(!comparison.at("time_aligned").boolean()&&comparison.at("diagnostic_verdict").null());
    bool denied=false;
    try{const std::array dup{digests[0],digests[0]};(void)cd::network::history::compare_historical_live(recordings,dup);}
    catch(const std::invalid_argument&){denied=true;}assert(denied);
    denied=false;
    try{const std::array different{r,replay};(void)cd::network::history::compare_historical_live(different,digests);}
    catch(const std::invalid_argument&){denied=true;}assert(denied);
    auto second=r;
    second.pids={5};
    auto summaries=second.proof.at("summary").array();summaries.resize(1);
    auto fields=second.proof.object();fields["summary"]=Value{std::move(summaries)};second.proof=Value{std::move(fields)};
    const std::array subset{r,second};
    const auto shared=cd::network::history::compare_historical_live(subset,digests);
    assert(shared.at("shared_pids").array().size()==1&&shared.at("shared_pids").array()[0].unsigned_integer()==5);
    // Comparison must keep a channel absent from one report as null, not zero.
    auto first=r,last=r;
    using Object=Value::Object;using Array=Value::Array;
    const auto signal=[](std::string_view name,double mean){
        return Value{Object{{"pid",Value{cd::json::Integer{"5"}}},{"name",Value{std::string(name)}},
            {"unit",Value{std::string("degC")}},{"mean",Value{cd::json::Decimal{std::to_string(mean)}}}}};
    };
    auto first_fields=first.proof.object(),last_fields=last.proof.object();
    first_fields["multi_signal_summary"]=Value{Array{signal("sensor-a",60),signal("sensor-b",65)}};
    last_fields["multi_signal_summary"]=Value{Array{signal("sensor-a",60)}};
    first.proof=Value{std::move(first_fields)};last.proof=Value{std::move(last_fields)};
    last.completed=false;
    const std::array partial_recordings{first,last};
    const auto channels=cd::network::history::compare_historical_live(partial_recordings,digests).at("channel_comparison").array();
    assert(channels.size()==2&&channels[0].at("mean_range").finite_number()==0);
    assert(channels[0].at("all_recordings_have_channel").boolean());
    assert(!channels[0].at("all_recordings_complete").boolean());
    assert(!channels[1].at("all_recordings_have_channel").boolean());
    assert(channels[1].at("recordings").array()[1].null()&&channels[1].at("mean_range").null());
    assert(channels[1].at("recordings_with_channel").unsigned_integer()==1);

}
