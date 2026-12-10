#include "j1979_legacy_freeze_history.hpp"
#include "j1979_legacy_freeze_wire.hpp"
#include "j1979_legacy_scan_history.hpp"
#include "j1979_legacy_identity.hpp"
#include "j1979_native_report_detail.hpp"
#include <algorithm>
#include <array>
#include <chrono>
#include <set>
#include <sstream>
namespace cd::legacy::history {
namespace {
using json::Value;
using cd::network::history::detail::require;
using cd::network::history::detail::bytes;
unsigned bounded(const Value& v,unsigned low,unsigned high){
    const auto n=v.unsigned_integer();
    require(n>=low&&n<=high,"Legacy freeze integer out of range");return static_cast<unsigned>(n);
}
Data raw_bytes(const Value& v,unsigned max){
    auto b=bytes(v,max);require(hex(b)==v.string(),"Noncanonical legacy freeze hex");return b;
}
unsigned source(const Value& v){
    const auto b=raw_bytes(v,1);require(b.size()==1&&valid_source(b[0]),"Invalid selected freeze source");return b[0];
}
std::string address(unsigned n){return hex(Data{static_cast<std::uint8_t>(n)});}
struct Exchange {
    std::string command,status;
    std::vector<Data> selected;
    bool late_correlated{};
};
bool negative(const std::vector<Data>& r,unsigned mode){
    return r.size()==1&&r[0].size()==3&&r[0][0]==0x7f&&r[0][1]==mode&&r[0][2]&&r[0][2]!=0x78;
}
std::optional<Data> identity(const std::vector<Exchange>& rows,bool driver){
    std::vector<std::string_view> order{"0100"};
    if(!driver)order.push_back("ATDPN");
    order.insert(order.end(),{"0900","0901","0902"});
    require(rows.size()<=order.size(),"Excessive legacy VIN exchanges");
    for(std::size_t i=0;i<rows.size();++i)require(rows[i].command==order[i],"Legacy VIN query order differs");
    if(rows.empty())return {};
    const auto& initial=rows.front();
    if(initial.status!="PASSED"||initial.selected.size()!=1||initial.selected[0].size()!=6||
        initial.selected[0][0]!=0x41||initial.selected[0][1]!=0){
        require(rows.size()==1,"Legacy VIN continued after failed PID00");return {};
    }
    std::size_t index=1;
    if(!driver){
        if(index==rows.size())return {};
        if(rows[index].status!="PASSED"){require(rows.size()==2,"Legacy VIN continued after failed probe");return {};}
        ++index;
    }
    for(;index<rows.size();++index){
        const auto& row=rows[index];const auto& p=row.selected;
        if(row.status=="NEGATIVE"&&negative(p,9)){
            require(index+1==rows.size(),"Legacy VIN continued after negative");return p.front();
        }
        if(row.status!="PASSED"){require(index+1==rows.size(),"Legacy VIN continued after failure");return {};}
        if(row.command=="0900")require(p.size()==1&&vin_support_page(p.front()),"VIN inventory differs");
        else if(row.command=="0901")require(p.size()==1&&vin_fragment_count(p.front()),"VIN count differs");
        else{
            const auto v=normalized_vin(p);require(v.has_value(),"Legacy VIN fragments differ");
            Data result{0x49,2,1};result.insert(result.end(),v->begin(),v->end());return result;
        }
    }
    return {};
}
Exchange parse_exchange(const Value& v,const HistoricalFreezeInspection& report,
    std::set<unsigned>& others,std::size_t& total,bool& probe_verified,bool& checksum_verified){
    Exchange out{};
    out.command=v.at("request_hex").string();
    out.status=v.at("status").string();
    require(out.status=="NOT_TESTED"||out.status=="TIMEOUT"||out.status=="FAILED"||
        out.status=="CORRELATED"||out.status=="PASSED"||out.status=="NEGATIVE","Invalid legacy freeze trace status");
    const auto& detail=v.at("detail");
    if(!detail.null())require(detail.string().size()<=1024,"Legacy freeze detail too long");
    out.late_correlated=!detail.null()&&detail.string()=="LATE_CORRELATED_RESPONSE";
    require(!out.late_correlated||(!report.driver&&out.status=="CORRELATED"&&out.command!="ATDPN"),
        "Invalid correlated late freeze declaration");
    const auto& frames_json=v.at("frames").array();
    require(frames_json.size()<=128,"Legacy freeze frame limit");
    const bool probe=out.command=="ATDPN";
    if(probe)require(!report.driver,"Unexpected J2534 adapter command");
    Data q;
    if(!probe){
        q=raw_bytes(v.at("request_hex"),3);
        require(q.size()>=2&&report.result.plan.allows(q),"Legacy freeze request outside selected plan");
    }
    if(report.driver){
        json::fields(v,{"logical_query","request_hex","frames","status","detail","tx_hex"});
        const auto& tx=v.at("tx_hex");
        if(tx.null()){
            require(frames_json.empty()&&(out.status=="NOT_TESTED"||out.status=="TIMEOUT"||out.status=="FAILED"),
                "Driver freeze frame without recorded request");
        }else{
            require(raw_bytes(tx,8)==driver_request_frame(report.protocol,q),"Driver freeze transmitted bytes differ");
            for(const auto& f:frames_json){
                const auto decoded=inspect_driver_frame(f,report.protocol,report.source);
                total+=decoded.raw.size()*2;out.selected.push_back(decoded.payload);
            }
        }
        return out;
    }
    const bool linux_serial=report.transport=="ELM_SERIAL_LEGACY_HEADERED";
    json::fields(v,{"logical_query","request_hex","frames","status","detail","raw_response","selected_records_hex"},
        linux_serial&&probe?std::initializer_list<std::string_view>{"observed_protocol"}:std::initializer_list<std::string_view>{});
    const auto& selected=v.at("selected_records_hex").array();
    require(selected.size()<=128,"Legacy freeze selected record limit");
    const auto& raw=v.at("raw_response");
    if(!raw.null()){require(raw.string().size()<=32768,"Legacy freeze transcript size");total+=raw.string().size();}
    if(probe){
        if(linux_serial)require(v.find("observed_protocol")!=nullptr,"Missing serial protocol probe declaration");
        require(frames_json.empty()&&selected.empty(),"Protocol probe includes application evidence");
        std::string probe_text=raw.null()?std::string{}:raw.string();
        for(char& c:probe_text)if(c>='a'&&c<='z')c=static_cast<char>(c-'a'+'A');
        const auto actual=raw.null()?std::nullopt:fixed_protocol(probe_text);
        if(!detail.null()&&detail.string()=="LATE_PROTOCOL")
            require(out.status=="FAILED"||out.status=="TIMEOUT"||out.status=="NOT_TESTED",
                "Late legacy protocol probe accepted");
        if(out.status=="PASSED"){
            require(actual==report.protocol,"Legacy freeze fixed protocol not verified");probe_verified=true;
        }
        if(const auto* p=v.find("observed_protocol"))
            require(out.status=="PASSED"?bounded(*p,1,5)==static_cast<unsigned>(report.protocol):p->null(),
                "Saved protocol probe differs");
        return out;
    }
    if(raw.null()){
        require(frames_json.empty()&&selected.empty()&&(out.status=="NOT_TESTED"||out.status=="TIMEOUT"||out.status=="FAILED"),
            "Unsubstantiated legacy freeze response");return out;
    }
    // The historical link checked the deadline before decoding the raw
    // transcript. Even malformed or partial late bytes must remain evidence
    // of a timeout, never a checksum-verified response from the chosen ECU.
    if(!detail.null()&&detail.string()=="LATE_RESPONSE"){
        require((out.status=="TIMEOUT"||out.status=="NOT_TESTED")&&frames_json.empty()&&selected.empty(),
            "Late legacy freeze payload accepted");return out;
    }
    std::vector<Frame> parsed;
    try{parsed=freeze_frames(report.protocol,report.result.plan,q,raw.string());}
    catch(const std::invalid_argument&){
        require((out.status=="FAILED"||out.status=="NOT_TESTED")&&frames_json.empty()&&selected.empty(),
            "Malformed freeze transcript accepted");return out;
    }
    require(parsed.size()==frames_json.size(),"Freeze frame count differs from original transcript");
    for(std::size_t i=0;i<parsed.size();++i){
        const auto& f=parsed[i];const auto& v=frames_json[i];
        json::fields(v,{"source","raw_hex","payload_hex"});
        require(source(v.at("source"))==f.source&&raw_bytes(v.at("raw_hex"),11)==f.raw&&
            raw_bytes(v.at("payload_hex"),7)==f.payload,"Legacy freeze frame differs from transcript");
        if(f.source==report.source){out.selected.push_back(f.payload);checksum_verified=true;}else others.insert(f.source);
    }
    require(!out.late_correlated||(parsed.size()==1&&out.selected.size()==1),
        "Correlated late freeze must contain exactly one selected frame");
    require(out.selected.size()==selected.size(),"Legacy freeze selected record count differs");
    for(std::size_t i=0;i<selected.size();++i)require(raw_bytes(selected[i],7)==out.selected[i],"Legacy freeze selected payload differs");
    return out;
}
}
HistoricalFreezeInspection inspect_historical_freeze(const Value& root,std::optional<std::string> expected){
    const auto& schema=root.at("schema").string();
    const bool strict=schema=="camarodiag-functional-j1979-legacy-freeze-v2";
    require((strict||schema=="camarodiag-functional-j1979-legacy-freeze-v1")&&
        root.at("protocol").string()=="SAE-J1979","Invalid legacy freeze schema");
    HistoricalFreezeInspection out{};
    out.transport=root.at("transport").string();
    const bool linux_serial=out.transport=="ELM_SERIAL_LEGACY_HEADERED",android=out.transport=="ANDROID_ELM_LEGACY_HEADERED";
    out.driver=out.transport=="WINDOWS_J2534_LEGACY";
    require(linux_serial||android||out.driver,"Unsupported historical legacy freeze transport");
    require(!strict||linux_serial,"Strict freeze revision requires Linux native legacy evidence");
    std::set<std::string_view> keys{"schema","protocol","transport","version","scope","physically_addressed",
        "functional_scope_confirmed_by_operator","expected_protocol","selected_response_source","response_attribution",
        "response_hex_representation","started_at_utc","finished_at_utc","transport_problem","execution_completed",
        "transport_exchanges","result"};
    if(linux_serial)keys.insert({"port","baud","dedicated_adapter_confirmed_by_operator","observed_protocol","other_response_sources"});
    else if(android)keys.insert({"adapter","observed_protocol","other_response_sources"});
    else keys.insert({"adapter","j2534_protocol_id","baud","initialization_evidence","physical_vehicle_verified","whole_vehicle_coverage_verified"});
    require(root.object().size()==keys.size(),"Unexpected legacy freeze report fields");
    for(auto k:keys)require(root.find(k)!=nullptr,"Missing legacy freeze report field");
    const auto& label=root.at(linux_serial?"port":"adapter").string();
    const auto& version=root.at("version").string();
    require(!label.empty()&&label.size()<=1024&&!version.empty()&&version.size()<=128,"Invalid transport metadata");
    require(root.at("scope").string()=="FUNCTIONAL_SELECTED_RESPONSE_FREEZE"&&!root.at("physically_addressed").boolean()&&
        root.at("functional_scope_confirmed_by_operator").boolean()&&
        root.at("response_hex_representation").string()=="NORMALIZED_APPLICATION_PAYLOAD","Legacy freeze functional scope differs");
    require(root.at("response_attribution").string()==(out.driver?"J2534_DRIVER_MANAGED_SELECTED_HEADER":"CHECKSUM_VERIFIED_LEGACY_HEADER"),
        "Legacy freeze response attribution differs");
    cd::network::history::validate_historical_timestamp(root.at("started_at_utc"));cd::network::history::validate_historical_timestamp(root.at("finished_at_utc"));
    const auto& problem=root.at("transport_problem");
    require(problem.null()||problem.string()=="TRANSPORT_ERROR"||problem.string()=="CANCELLED","Unknown legacy freeze transport problem");
    out.protocol=static_cast<Protocol>(bounded(root.at("expected_protocol"),1,5));
    out.source=source(root.at("selected_response_source"));
    if(linux_serial){
        require(root.at("dedicated_adapter_confirmed_by_operator").boolean(),"Dedicated adapter not confirmed");
        constexpr std::array<unsigned,6> baud{9600,19200,38400,57600,115200,230400};
        require(std::find(baud.begin(),baud.end(),bounded(root.at("baud"),9600,230400))!=baud.end(),"Invalid legacy serial baud");
    }
    if(out.driver){
        require(!root.at("physical_vehicle_verified").boolean()&&!root.at("whole_vehicle_coverage_verified").boolean(),
            "Unsupported physical freeze claim");
        constexpr std::array<unsigned,5> profiles{2,1,3,4,4};
        require(bounded(root.at("j2534_protocol_id"),1,4)==profiles[static_cast<unsigned>(out.protocol)-1]&&
            bounded(root.at("baud"),10400,41600)==(out.protocol==Protocol::pwm?41600u:10400u),"Driver freeze profile differs");
        const auto& init=root.at("initialization_evidence");
        if(!init.null()){
            const auto b=raw_bytes(init,11);
            if(out.protocol==Protocol::iso9141||out.protocol==Protocol::kwp_slow)require(b.size()==2,"Missing slow init keywords");
            else if(out.protocol==Protocol::kwp_fast)require(b.size()==6&&b[0]==0x83&&b[1]==0xf1&&b[2]==out.source&&b[3]==0xc1,
                "Invalid fast init evidence");
            else throw std::invalid_argument("Unexpected driver initialization");
        }else if(static_cast<unsigned>(out.protocol)>=3)require(!problem.null(),"Missing required driver initialization");
    }
    out.result=cd::network::history::replay_historical_freeze(root.at("result"),expected,strict);
    const auto& steps=out.result.replayed.at("steps").array();
    const auto& trace=root.at("transport_exchanges").array();
    require(trace.size()<=8*(8+2+247)+12,"Legacy freeze exchange count");
    std::vector<std::vector<Exchange>> groups(steps.size());
    std::set<unsigned> others;std::size_t total=0;unsigned previous=0;bool probe=false;
    for(const auto& row:trace){
        const auto index=bounded(row.at("logical_query"),0,static_cast<unsigned>(steps.size()-1));
        require(index>=previous,"Unordered legacy freeze exchange");previous=index;
        require(groups[index].size()<5,"Too many exchanges for one logical freeze query");
        groups[index].push_back(parse_exchange(row,out,others,total,probe,out.link_checksum_verified));
        require(total<=32u*1024u*1024u,"Legacy freeze trace byte limit");
    }
    for(std::size_t i=0;i<steps.size();++i){
        const auto& step=steps[i];const auto& rows=groups[i];
        if(!step.at("transmission_attempted").boolean()){require(rows.empty(),"Trace for unattempted freeze request");continue;}
        const auto& command=step.at("request_hex").string();
        const auto& outcome=step.at("transport_outcome").string();
        require(!rows.empty()||outcome=="CANCELLED"||outcome=="CONTEXT_CHANGED"||outcome=="TRANSPORT_ERROR"||outcome=="TIMEOUT",
            "Missing legacy freeze transport evidence");
        const auto correlated_late=std::count_if(rows.begin(),rows.end(),[](const auto& r){return r.late_correlated;});
        require(!correlated_late||(rows.size()==1&&command!="0902"&&outcome=="LATE_RESPONSE"),
            "Correlated late response cannot become accepted freeze evidence");
        std::optional<Data> payload;
        if(command=="0902")payload=identity(rows,out.driver);
        else if(!rows.empty()){
            require(rows.size()==1&&rows.front().command==command,"Legacy freeze measurement command differs");
            if(rows.front().selected.size()==1&&rows.front().status=="CORRELATED")payload=rows.front().selected.front();
        }
        if(outcome=="RECEIVED"||outcome=="LATE_RESPONSE")
            require(payload&&hex(*payload)==step.at("response_hex").string(),"Normalized freeze payload differs from selected source");
        else if(outcome=="TIMEOUT")require(!payload,"Timeout contradicts correlated legacy reply");
    }
    if(out.driver)out.protocol_verified=!trace.empty()&&(static_cast<unsigned>(out.protocol)<3||!root.at("initialization_evidence").null());
    else{
        const auto& observed=root.at("observed_protocol");
        if(!observed.null())require(bounded(observed,1,5)==static_cast<unsigned>(out.protocol)&&probe,"Missing matching freeze probe");
        out.protocol_verified=!observed.null();
        const auto& claimed=root.at("other_response_sources").array();
        require(claimed.size()==others.size(),"Other legacy freeze source count differs");
        auto it=others.begin();
        for(const auto& v:claimed){
            require(source(v)==*it,"Other legacy freeze source order or identity differs");
            ++it;
        }
    }
    const bool loop_complete=out.result.completed&&problem.null()&&out.protocol_verified;
    out.execution_completed=loop_complete&&out.result.all_frames_stable;
    // Old v1/v2 archives recorded loop completion, rather than successful
    // acquisition. Preserve their replayability without certifying unstable
    // frames in a new proof. A failed transport cannot qualify either way.
    const bool claimed=root.at("execution_completed").boolean();
    require(claimed==out.execution_completed||(loop_complete&&!out.result.all_frames_stable&&claimed),
        "Legacy freeze completion differs");
    out.all_frames_stable=out.execution_completed;
    return out;
}
namespace {
using Object=Value::Object;
using Array=Value::Array;
Value str(std::string_view s){return Value{std::string(s)};}
Value num(unsigned n){return Value{json::Integer{std::to_string(n)}};}
Value flag(bool b){return Value{b};}
Value nullable(std::string_view s){return s.empty()?Value{}:str(s);}
Value envelope(const cd::network::history::HistoricalFreeze& result,Protocol protocol,unsigned selected,
    unsigned baud,const cd::network::history::FreezeHostMetadata& host,Array trace,
    const std::set<unsigned>& others,bool probe){
    Array sources;for(auto n:others)sources.push_back(str(address(n)));
    const auto doc=Value{Object{
        {"schema",str(result.plan.strict_frozen_widths?"camarodiag-functional-j1979-legacy-freeze-v2":
            "camarodiag-functional-j1979-legacy-freeze-v1")},{"protocol",str("SAE-J1979")},
        {"transport",str("ELM_SERIAL_LEGACY_HEADERED")},{"version",str(host.version)},
        {"port",str(host.label)},{"baud",num(baud)},
        {"scope",str("FUNCTIONAL_SELECTED_RESPONSE_FREEZE")},{"physically_addressed",flag(false)},
        {"functional_scope_confirmed_by_operator",flag(true)},{"dedicated_adapter_confirmed_by_operator",flag(true)},
        {"expected_protocol",num(static_cast<unsigned>(protocol))},
        {"observed_protocol",probe?num(static_cast<unsigned>(protocol)):Value{}},
        {"selected_response_source",str(address(selected))},{"other_response_sources",Value{std::move(sources)}},
        {"response_attribution",str("CHECKSUM_VERIFIED_LEGACY_HEADER")},
        {"response_hex_representation",str("NORMALIZED_APPLICATION_PAYLOAD")},
        {"started_at_utc",str(host.started_at_utc)},{"finished_at_utc",str(host.finished_at_utc)},
        {"transport_problem",nullable(host.transport_problem)},
        {"execution_completed",flag(result.completed&&result.all_frames_stable&&host.transport_problem.empty()&&probe)},
        {"transport_exchanges",Value{std::move(trace)}},{"result",result.replayed}
    }};
    (void)inspect_historical_freeze(doc,result.plan.vin);
    return doc;
}
}
json::Value historical_legacy_freeze_startup_failure(const FreezePlan& p,Protocol protocol,unsigned selected,
    unsigned baud,const cd::network::history::FreezeHostMetadata& host,bool cancelled){
    require(host.transport_problem==(cancelled?"CANCELLED":"TRANSPORT_ERROR"),"Missing local startup failure metadata");
    const auto result=cd::network::history::historical_freeze_startup_failure(p,cancelled);
    return envelope(result,protocol,selected,baud,host,{}, {},false);
}
json::Value historical_legacy_freeze(Bytes original,Protocol protocol,unsigned selected,std::string_view vin,
    unsigned baud,const cd::network::history::FreezeHostMetadata& host){
    const auto replay=inspect_freeze_capture(original,protocol,selected,vin);
    Array observations,trace;
    std::set<unsigned> others;
    bool probe=false;
    unsigned consumed=0,duration=0;
    for(unsigned index=0;index<replay.steps.size();++index){
        const auto& step=replay.steps[index];
        require(step.first_exchange==consumed&&step.exchange_count&&
            step.exchange_count<=replay.trace.size()-consumed,"Freeze logical exchange range differs");
        const auto end=consumed+step.exchange_count;
        const bool vin_query=step.request==Data{9,2};
        std::vector<Exchange> group;
        bool attempted=false;
        unsigned elapsed=0;
        bool fault=false;
        Array group_trace;
        for(;consumed<end;++consumed){
            const auto& x=replay.trace[consumed];
            attempted=attempted||x.attempted;elapsed+=x.duration_ms;
            // A late legacy transport can contain only part of a VIN or
            // another fragment. It is not necessarily a logical response.
            // Retain the native LFR rather than relabel the partial bytes.
            // A complete single measurement can be represented as a late
            // application response; a late VIN fragment or adapter probe
            // cannot be promoted to a complete logical payload.
            const bool late=x.outcome==FreezeOutcome::late;
            const bool late_identity=late&&vin_query;
            Exchange parsed{x.command,"NOT_TESTED",{}};
            Array frames_json,selected_json;
            std::string detail;
            const bool is_probe=x.command=="ATDPN";
            if(late_identity){
                // Match the historical logical VIN timeout: preserve the
                // transcript without treating fragments as a completed VIN.
                parsed.status="TIMEOUT";detail=is_probe?"LATE_PROTOCOL":"LATE_RESPONSE";
            }else if(x.outcome==FreezeOutcome::received||late){
                if(is_probe){
                    if(fixed_protocol(x.raw)==protocol){parsed.status="PASSED";probe=true;}
                    else{parsed.status="FAILED";detail="PROTOCOL_MISMATCH";fault=true;}
                }else{
                    const auto q=unhex(x.command);
                    try{
                        for(const auto& frame:freeze_frames(protocol,replay.plan,q,x.raw)){
                            frames_json.push_back(Value{Object{{"source",str(address(frame.source))},
                                {"raw_hex",str(hex(frame.raw))},{"payload_hex",str(hex(frame.payload))}}});
                            if(frame.source==selected){
                                parsed.selected.push_back(frame.payload);selected_json.push_back(str(hex(frame.payload)));
                            }else{
                                // LFR does not attribute late traffic to its
                                // verified source inventory. Do not silently
                                // change that inventory during projection.
                                require(!late,"Late mixed-source freeze requires native evidence format");
                                others.insert(frame.source);
                            }
                        }
                    }catch(const std::invalid_argument&){
                        parsed.status="FAILED";detail="MALFORMED_LEGACY_RESPONSE";fault=true;
                    }
                    if(!fault){
                        const auto& rows=parsed.selected;
                        if(rows.empty()){parsed.status="TIMEOUT";detail="NO_SELECTED_RESPONSE";}
                        else if(!vin_query){
                            if(rows.size()==1)parsed.status="CORRELATED";
                            else{parsed.status="FAILED";detail="AMBIGUOUS_SELECTED_SOURCE";fault=true;}
                        }else if(x.command=="0100"){
                            parsed.status=rows.size()==1&&rows[0].size()==6&&rows[0][0]==0x41&&rows[0][1]==0?"PASSED":"FAILED";
                        }else if(negative(rows,9))parsed.status="NEGATIVE";
                        else if(x.command=="0900")parsed.status=rows.size()==1&&vin_support_page(rows[0])?"PASSED":"FAILED";
                        else if(x.command=="0901")parsed.status=rows.size()==1&&vin_fragment_count(rows[0])?"PASSED":"FAILED";
                        else if(x.command=="0902")parsed.status=normalized_vin(rows)?"PASSED":"FAILED";
                        if(parsed.status=="FAILED"){fault=true;if(detail.empty())detail="INVALID_LEGACY_IDENTITY_OR_SOURCE";}
                    }
                }
            }else if(x.outcome==FreezeOutcome::timeout){parsed.status="TIMEOUT";detail="TIMEOUT";}
            else if(x.outcome==FreezeOutcome::transport){parsed.status="FAILED";detail="TRANSPORT_ERROR";fault=true;}
            else if(x.outcome==FreezeOutcome::budget)detail="BUDGET";
            else detail="CONTEXT_CHANGED";
            if(late&&!late_identity){
                require(!fault&&parsed.status=="CORRELATED"&&parsed.selected.size()==1,
                    "Uncorrelated late freeze requires native evidence format");
                detail="LATE_CORRELATED_RESPONSE";
            }
            Object fields{{"logical_query",num(index)},{"request_hex",str(x.command)},
                {"raw_response",(x.outcome==FreezeOutcome::received||late)?str(x.raw):Value{}},
                {"frames",Value{std::move(frames_json)}},{"selected_records_hex",Value{std::move(selected_json)}},
                {"status",str(parsed.status)},{"detail",nullable(detail)}};
            if(is_probe)fields.emplace("observed_protocol",parsed.status=="PASSED"?num(static_cast<unsigned>(protocol)):Value{});
            group_trace.push_back(Value{std::move(fields)});group.push_back(std::move(parsed));
        }
        // Unattempted logical requests have no transport trace in the old
        // schema. A partially attempted VIN, however, retains its subqueries.
        if(attempted)for(auto& x:group_trace)trace.push_back(std::move(x));
        std::optional<Data> payload;
        if(vin_query)payload=identity(group,false);
        else if(group.size()==1&&group.front().status=="CORRELATED"&&group.front().selected.size()==1)
            payload=group.front().selected.front();
        std::string outcome;
        if(step.outcome==FreezeOutcome::budget){
            require(!attempted||vin_query,"Budget exhausted after legacy measurement attempt");
            // The historical link raises a timeout if its budget runs out
            // inside an already attempted VIN query.
            outcome=attempted?"TIMEOUT":"BUDGET";
        }else if(step.outcome==FreezeOutcome::late){
            require(attempted&&(vin_query?!payload:payload.has_value()),
                "Late freeze lacks a representable logical response");
            outcome=vin_query?"TIMEOUT":"LATE_RESPONSE";
        }else if(step.outcome==FreezeOutcome::cancelled)outcome="CONTEXT_CHANGED";
        else if(fault||step.outcome==FreezeOutcome::transport)outcome="TRANSPORT_ERROR";
        else if(payload)outcome="RECEIVED";
        else outcome="TIMEOUT";
        if(outcome=="RECEIVED")require(step.response.empty()||*payload==step.response,"Freeze normalized payload differs from LFR replay");
        else if(outcome!="LATE_RESPONSE")payload.reset();
        duration+=elapsed;
        observations.push_back(Value{Object{{"request_hex",str(hex(step.request))},
            {"response_hex",payload?str(hex(*payload)):Value{}},{"transport_outcome",str(outcome)},
            {"duration_ms",num(elapsed)},{"transmission_attempted",flag(attempted)}}});
    }
    require(consumed==replay.trace.size()&&others==replay.other_sources,"Freeze transport coverage differs from LFR replay");
    const auto result=cd::network::history::rebuild_historical_freeze(
        cd::network::history::historical_freeze_plan(replay.plan),observations,duration,replay.plan.strict_frozen_widths);
    require(result.completed==replay.completed&&result.all_frames_stable==replay.all_frames_stable&&
        result.replayed.at("frames").array().size()==replay.frames.size(),
        "Legacy freeze result not representable in historical application schema");
    return envelope(result,protocol,selected,baud,host,std::move(trace),others,probe);
}
std::string historical_freeze_report(const HistoricalFreezeInspection& s,std::string_view digest){
    std::ostringstream o;
    o<<"{\"schema\":\"camarodiag-j1979-legacy-freeze-inspection-v1\",\"consistent\":true,"
        "\"source_transport\":"<<json::quote(s.transport)<<",\"execution_completed\":"<<(s.execution_completed?"true":"false")
        <<",\"all_frames_stable\":"<<(s.all_frames_stable?"true":"false")<<",\"selected_response_source\":"<<json::quote(address(s.source))
        <<",\"physically_addressed\":false,\"legacy_checksums_independently_verified\":"<<(s.link_checksum_verified?"true":"false")
        <<",\"driver_checksums_independently_verified\":false,\"physical_vehicle_verified\":false,\"authenticated\":false,"
        "\"whole_vehicle_coverage_verified\":false,\"permits_programming\":false,\"source_sha256\":"
        <<(digest.empty()?"null":json::quote(digest))<<",\"replayed\":"<<cd::network::history::encode_historical_json(s.result.replayed)<<"}\n";
    return o.str();
}
}
