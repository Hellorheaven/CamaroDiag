#include "j1979_catalogue_projection.hpp"
#include "cl1.h"
#include "cf1.h"
#include "j1979_cf1_history.hpp"
#include "j1979_legacy_live_wire.hpp"
#include "j1979_legacy_journal.hpp"
#include "j1979_live_evidence.hpp"
#include "j1979_live_history.hpp"
#include "j1979_socket_campaign.hpp"
#include "j1979_native_report_detail.hpp"
#include <openssl/evp.h>
#include <array>
#include <algorithm>
#include <cstring>
#include <stdexcept>
namespace cd::catalogue {
namespace {
void require(bool b,const char* why){if(!b)throw std::invalid_argument(why);}
unsigned u16(Bytes b,unsigned at){return unsigned(b[at])|(unsigned(b[at+1])<<8);}
std::uint32_t u32(Bytes b,unsigned at){
    return std::uint32_t(b[at])|(std::uint32_t(b[at+1])<<8)|
        (std::uint32_t(b[at+2])<<16)|(std::uint32_t(b[at+3])<<24);
}
Projection begin(Mode mode,std::string_view vin,const Catalogue& c,std::string_view source,std::string_view sha){
    require(c.mode==mode&&valid_digest(source)&&valid_digest(sha),"Catalogue/source mode or digest mismatch");
    const std::string identity(vin);
    require(identity.size()==17&&cf1_valid_vin(identity.c_str()),"Independent VIN required");
    Projection p{};p.mode=mode;p.vin=identity;p.source_sha256=source;p.catalogue_sha256=sha;
    return p;
}
void add(Projection& p,ProjectionRow row,const Catalogue& catalogue,bool stable,std::size_t& signals){
    const bool freeze=p.mode==Mode::freeze;
    const auto max_rows=freeze?25000u:100000u;
    require(p.rows.size()<max_rows,"Projection row bound");
    const auto* def=catalogue.find(row.pid,p.transport,row.frame);
    const bool accepted=row.source_status=="RAW"||(freeze&&row.source_status=="PASSED");
    if(!p.identity_rechecked&&(!p.historical_v1||freeze))row.status="IDENTITY_NOT_RECHECKED";
    else if(freeze&&!stable)row.status="TRIGGER_NOT_STABLE";
    else if(!accepted)row.status="NO_CORRELATED_RAW_PAYLOAD";
    else if(!def)row.status="NO_DOCUMENTED_DEFINITION";
    else{
        const unsigned offset=freeze?3:2;
        require(row.response.size()>offset&&row.response[0]==(freeze?0x42:0x41)&&row.response[1]==row.pid&&
            (!freeze||row.response[2]==*row.frame),"Projection reply differs from admitted request");
        if(row.response.size()!=offset+def->width)row.status="DOCUMENTED_WIDTH_MISMATCH";
        else{
            require(def->signals.size()<=max_rows-signals,"Projection signal bound");
            signals+=def->signals.size();row.reference=def->reference;row.status="PROJECTED";
            for(const auto& signal:def->signals)row.signals.push_back(project_signal(signal,Bytes(row.response).subspan(offset)));
        }
    }
    p.rows.push_back(std::move(row));
}
}
Projection project_cl1(Bytes bytes,std::string_view vin,const Catalogue& c,std::string_view source,std::string_view sha,bool historical_v1){
    auto p=begin(Mode::live,vin,c,source,sha);p.historical_v1=historical_v1;
    if(historical_v1)require(cd::socketcampaign::sha256(bytes)==source,"CL/1 archive digest differs");
    cl1_result e{};char failure[256]{};
    if(cl1_inspect_complete(bytes.data(),bytes.size(),p.vin.c_str(),&e,failure,sizeof(failure))!=0)
        throw std::invalid_argument(failure);
    require(e.capture_integrity_verified&&e.terminal_present,"Original complete CL/1 evidence required");
    p.tx=e.plan.tx;p.rx=e.plan.rx;p.extended=e.plan.extended;p.completed=e.completed;
    p.identity_rechecked=e.initial_vin&&e.final_vin;
    std::size_t signals=0;
    for(std::size_t pos=0;pos<bytes.size();){
        const auto header=bytes.subspan(pos,8);
        const auto size=u16(header,6);
        const auto body=bytes.subspan(pos+8,size);
        if(header[3]==2&&body[0]==4&&(!historical_v1||body[2]!=0)){
            ProjectionRow row{};row.pid=body[6];row.cycle=u16(body,4);row.elapsed_ms=u32(body,12);
            const auto accepted=body[2]!=0;const auto state=body[1];
            row.source_status=!accepted?"FAILED":state==2?"RAW":state==3?"NEGATIVE":state==4?"TIMEOUT":"FAILED";
            row.response.assign(body.begin()+CL1_EVENT_SIZE,body.end());
            add(p,std::move(row),c,true,signals);
        }
        pos+=size+12;
    }
    if(historical_v1)require(p.rows.size()==e.samples,"CL/1 archived sample count differs");
    return p;
}
Projection project_cf1(Bytes bytes,std::string_view vin,const Catalogue& c,std::string_view source,std::string_view sha,bool historical_v1){
    auto p=begin(Mode::freeze,vin,c,source,sha);p.historical_v1=historical_v1;
    if(historical_v1){
        // Reuse the already migrated CF/1 binary and application replayer,
        // which preserves the exact v1 classification and trigger DTCs.
        require(cd::socketcampaign::sha256(bytes)==source,"CF/1 archive digest differs");
        const auto decoded=cd::cfhistory::decode(bytes);
        require(decoded.at("capture_integrity_verified").boolean(),"Original complete CF/1 archive required");
        const auto& profile=decoded.at("profile");const auto& result=decoded.at("result");
        require(profile.at("plan").at("expected_vin").string()==vin&&
            result.at("plan").at("expected_vin").string()==vin,"CF/1 archive VIN differs");
        namespace detail=cd::network::history::detail;
        p.tx=detail::address(profile.at("request_can_id"));p.rx=detail::address(profile.at("response_can_id"));
        p.extended=profile.at("extended").boolean();p.completed=result.at("completed").boolean();
        p.identity_rechecked=result.at("identity_rechecked").boolean();
        const auto& frames=result.at("frames").array();const auto& steps=result.at("steps").array();
        std::size_t signals=0;std::set<unsigned> consumed;
        for(const auto& number:result.at("plan").at("frames").array()){
            FrameCoverage coverage{};coverage.frame=static_cast<unsigned>(number.unsigned_integer());
            for(const auto& d:c.definitions)if(d.frame==coverage.frame)coverage.documented.insert(d.pid);
            const auto frame=std::find_if(frames.begin(),frames.end(),[&](const auto& v){
                return v.at("frame").unsigned_integer()==coverage.frame;
            });
            if(frame!=frames.end()){
                coverage.state=frame->at("status").string();
                coverage.inventory_complete=frame->at("inventory_complete").boolean();
                coverage.trigger_stable=frame->at("trigger_stable").boolean();
                const auto& trigger=frame->at("trigger_dtc");const auto& final=frame->at("final_trigger_dtc");
                if(!trigger.null())coverage.trigger_dtc=trigger.string();
                if(!final.null())coverage.final_trigger_dtc=final.string();
                const bool stable=coverage.trigger_stable&&coverage.trigger_dtc&&coverage.trigger_dtc==coverage.final_trigger_dtc;
                for(const auto& v:frame->at("advertised_pids").array()){
                    const auto pid=static_cast<unsigned>(v.unsigned_integer());
                    if(pid!=2&&pid%32)coverage.advertised.insert(pid);
                }
                for(const auto& index:frame->at("measurement_steps").array()){
                    const auto i=static_cast<unsigned>(index.unsigned_integer());
                    require(i<steps.size()&&consumed.insert(i).second,"Invalid archive measurement index");
                    const auto& step=steps[i];const auto request=detail::bytes(step.at("request_hex"),3);
                    require(request.size()==3&&request[0]==2&&request[2]==coverage.frame&&
                        coverage.advertised.contains(request[1]),"CF/1 archive measurement scope differs");
                    ProjectionRow row{};row.pid=request[1];row.frame=coverage.frame;row.step_index=i;
                    row.source_status=step.at("status").string();
                    if(!step.at("response_hex").null())row.response=detail::bytes(step.at("response_hex"),4095);
                    coverage.requested.insert(row.pid);
                    if(row.source_status=="RAW"||row.source_status=="PASSED")coverage.responded.insert(row.pid);
                    add(p,std::move(row),c,stable,signals);
                    if(p.rows.back().status=="PROJECTED")coverage.projected.insert(p.rows.back().pid);
                }
            }
            p.coverage.push_back(std::move(coverage));
        }
        return p;
    }
    struct Evidence{
        cf1_evidence e{};
        ~Evidence(){cf1_evidence_free(&e);}
    } holder;
    auto& e=holder.e;char failure[256]{};
    if(cf1_inspect_complete(bytes.data(),bytes.size(),p.vin.c_str(),&e,failure,sizeof(failure))!=0)
        throw std::invalid_argument(failure);
    require(e.capture_integrity_verified&&e.terminal_present,"Original complete CF/1 evidence required");
    p.tx=e.plan.tx;p.rx=e.plan.rx;p.extended=e.plan.extended;p.completed=e.execution_completed;
    p.identity_rechecked=e.execution_completed&&e.initial_vin_observed&&e.final_vin_observed&&
        p.vin==e.initial_vin&&p.vin==e.final_vin;
    for(unsigned i=0;i<e.plan.frame_count;++i){
        FrameCoverage coverage{};coverage.frame=e.plan.frames[i];
        if(i<e.visited_frames){
            const auto& f=e.progress[i];
            require(f.number==coverage.frame,"CF/1 frame progress mismatch");
            coverage.state=f.provisional_status;coverage.trigger_stable=f.trigger_stable;coverage.inventory_complete=f.inventory_complete;
        }
        for(const auto& d:c.definitions)if(d.frame==coverage.frame)coverage.documented.insert(d.pid);
        p.coverage.push_back(std::move(coverage));
    }
    std::size_t signals=0;
    for(std::size_t i=0;i<e.observation_count;++i){
        const auto& row=e.observations[i];
        if(row.request_length!=3||row.request[0]!=2)continue;
        const unsigned pid=row.request[1],frame=row.request[2];
        auto it=std::find_if(p.coverage.begin(),p.coverage.end(),[&](const auto& f){return f.frame==frame;});
        require(it!=p.coverage.end(),"CF/1 observation outside frame scope");
        if(pid%32==0){
            if(row.outcome==1&&row.response_length==7&&row.response[0]==0x42&&row.response[1]==pid&&row.response[2]==frame){
                for(unsigned bit=0;bit<31;++bit)if(row.response[3+bit/8]&(0x80u>>(bit%8))&&pid+bit+1!=2)
                    it->advertised.insert(pid+bit+1);
            }
            continue;
        }
        if(pid==2)continue;
        require(it->advertised.contains(pid),"CF/1 measurement was not advertised");
        ProjectionRow r{};r.pid=pid;r.frame=frame;r.step_index=static_cast<unsigned>(i);
        r.source_status=cf1_measurement_correlated(&row)?"RAW":row.outcome==2?"TIMEOUT":"FAILED";
        if(row.response_length)r.response.assign(row.response,row.response+row.response_length);
        it->requested.insert(pid);
        if(r.source_status=="RAW")it->responded.insert(pid);
        add(p,std::move(r),c,it->trigger_stable,signals);
        if(p.rows.back().status=="PROJECTED")it->projected.insert(pid);
    }
    return p;
}
Projection project_llr1(Bytes bytes,std::string_view vin,unsigned protocol,unsigned source,const Catalogue& c,
                        std::string_view source_sha,std::string_view catalogue_sha){
    auto p=begin(Mode::live,vin,c,source_sha,catalogue_sha);
    require(protocol>=1&&protocol<=5,"Explicit legacy protocol required");
    const auto e=cd::legacy::inspect_live_capture(bytes,static_cast<cd::legacy::Protocol>(protocol),source,vin);
    require(e.plan.raw_only,"Original raw-only legacy live capture required");
    p.transport=Transport::legacy;p.legacy_protocol=protocol;p.legacy_source=source;
    p.completed=e.completed;p.identity_rechecked=e.identity_rechecked;
    std::size_t signals=0;
    for(const auto& sample:e.samples){
        ProjectionRow r{};r.pid=sample.pid;r.cycle=sample.cycle;r.elapsed_ms=sample.elapsed_ms;
        r.source_status=sample.status;r.response=sample.response;
        add(p,std::move(r),c,true,signals);
    }
    return p;
}

Projection project_lj1(Bytes bytes,std::string_view vin,unsigned protocol,unsigned source,const Catalogue& c,
                       std::string_view journal_sha,std::string_view catalogue_sha){
    require(protocol>=1&&protocol<=5,"Explicit legacy protocol required");
    const auto e=cd::legacy::inspect_journal(bytes,static_cast<cd::legacy::Protocol>(protocol),source,vin);
    require(e.kind==cd::legacy::JournalKind::live&&e.terminal&&!e.torn_bytes&&!e.capture.empty(),
        "Sealed original live LJ/1 journal required");
    const auto digest=[](Bytes raw){
        std::array<unsigned char,32> hash{};unsigned size{};
        require(EVP_Digest(raw.data(),raw.size(),hash.data(),&size,EVP_sha256(),nullptr)==1&&size==hash.size(),
            "Catalogue journal SHA-256 unavailable");
        constexpr char digits[]="0123456789abcdef";
        std::string hex;hex.reserve(64);
        for(auto n:hash){hex+=digits[n>>4];hex+=digits[n&15];}
        return hex;
    };
    require(digest(bytes)==journal_sha,"Original journal digest differs");
    const auto capture_sha=digest(e.capture);
    auto p=project_llr1(e.capture,vin,protocol,source,c,capture_sha,catalogue_sha);
    p.source_sha256=std::string(journal_sha);
    p.reconstructed_capture_sha256=capture_sha;
    return p;
}

Projection project_can_recording(Bytes bytes,std::string_view vin,std::uint32_t tx,std::uint32_t rx,
    unsigned elm_profile,const Catalogue& c,std::string_view recording_sha,std::string_view catalogue_sha,
    bool application_report_only){
    namespace history=cd::network::history;
    auto p=begin(Mode::live,vin,c,recording_sha,catalogue_sha);
    require(!application_report_only||!elm_profile,"A report cannot establish an ELM transport replay");
    const auto kind=application_report_only?history::LiveEvidenceKind::report:
        elm_profile?history::LiveEvidenceKind::elm_campaign:history::LiveEvidenceKind::socket_journal;
    const auto evidence=history::project_live_evidence(kind,bytes,{tx,rx},vin,elm_profile);
    require(evidence.source_sha256==recording_sha&&valid_digest(evidence.raw_report_sha256),
        "CAN recording digest or replayed report mismatch");
    const auto& root=evidence.projection.report;
    p.tx=tx;p.rx=rx;p.extended=tx>0x7ffu;
    p.completed=root.at("source_completed").boolean();
    p.identity_rechecked=root.at("identity_rechecked").boolean();
    p.application_report_only=application_report_only;
    if(application_report_only)require(evidence.raw_report_sha256==recording_sha,"Report digest mismatch");
    p.transport_recording_kind=application_report_only?"NATIVE_REPORT":elm_profile?"ECP/1":"SCJ/1";
    p.raw_report_sha256=evidence.raw_report_sha256;p.elm_profile=elm_profile;
    std::size_t signals=0;
    for(const auto& row:root.at("samples").array()){
        ProjectionRow r{};
        const auto pid=row.at("pid").unsigned_integer(),cycle=row.at("cycle").unsigned_integer(),
            elapsed=row.at("elapsed_ms").unsigned_integer();
        require(pid>0&&pid<256&&pid%32&&cycle>0&&cycle<=1000&&elapsed<=3600000,
            "Invalid replayed catalogue observation scope");
        r.pid=static_cast<unsigned>(pid);r.cycle=static_cast<unsigned>(cycle);r.elapsed_ms=static_cast<unsigned>(elapsed);
        r.source_status=row.at("status").string();
        if(!row.at("response_hex").null())
            r.response=history::detail::bytes(row.at("response_hex"),4095);
        add(p,std::move(r),c,true,signals);
    }
    return p;
}
Projection project_historical_report(Bytes bytes,std::string_view vin,std::uint32_t tx,std::uint32_t rx,
    unsigned protocol,unsigned source,const Catalogue& c,std::string_view source_sha,std::string_view catalogue_sha,
    bool historical_v1){
    namespace history=cd::network::history;
    auto p=begin(Mode::live,vin,c,source_sha,catalogue_sha);
    constexpr auto bound=64u*1024u*1024u;
    require(!bytes.empty()&&bytes.size()<=bound&&cd::socketcampaign::sha256(bytes)==source_sha,
        "Historical original report digest or byte limit differs");
    const auto document=json::parse_report({reinterpret_cast<const char*>(bytes.data()),bytes.size()},bound);
    const auto verified=history::inspect_historical_live(document,p.vin);
    // Historical Windows UI exports can record cancellation after the
    // acquisition result was sealed. Preserve the outer negative state.
    const auto is_live=[](const json::Value& v){
        const auto* schema=v.find("schema");
        return schema&&std::holds_alternative<std::string>(schema->data)&&
            (schema->string()=="camarodiag-j1979-live-v1"||schema->string()=="camarodiag-j1979-legacy-live-v1");
    };
    const json::Value* envelope=&document;
    if(!is_live(document)){
        envelope=nullptr;
        for(auto name:{"j1979Live","j1979_live","liveReport","live"}){
            const auto* candidate=document.find(name);
            if(candidate&&std::holds_alternative<json::Value::Object>(candidate->data)&&is_live(*candidate)){
                require(!envelope,"Ambiguous historical catalogue envelope");envelope=candidate;
            }
        }
        require(envelope,"Missing historical catalogue envelope");
    }
    bool host_completed=true;
    if(envelope->find("result")){
        if(const auto* completed=envelope->find("completed"))host_completed=completed->boolean();
    }
    require(verified.raw_only,"Historical catalogue requires an original raw-only report");
    p.historical_v1=historical_v1;
    p.legacy_link_checksum_verified=verified.protocol.has_value()&&!verified.legacy_driver;
    if(historical_v1){
        require(!tx&&!rx&&!protocol&&!source,"Archived v1 scope is declared by original report");
        if(verified.protocol){protocol=static_cast<unsigned>(*verified.protocol);source=verified.source;}
        else{tx=verified.pair.tx;rx=verified.pair.rx;}
    }
    if(protocol){
        require(!tx&&!rx&&protocol>=1&&protocol<=5&&cd::legacy::valid_source(source)&&
            verified.protocol&&static_cast<unsigned>(*verified.protocol)==protocol&&verified.source==source,
            "Historical legacy report differs from independent protocol/source");
        p.transport=Transport::legacy;p.legacy_protocol=protocol;p.legacy_source=source;
    }else{
        require(!source&&!verified.protocol&&verified.pair.tx==tx&&verified.pair.rx==rx,
            "Historical CAN report differs from independent CAN pair");
        p.tx=tx;p.rx=rx;p.extended=tx>0x7ffu;
    }
    p.application_report_only=true;p.historical_transcript_replayed=verified.protocol.has_value()||verified.adapter_replayed;
    p.transport_recording_kind=protocol?"HISTORICAL_LEGACY_REPORT":"HISTORICAL_CAN_REPORT";
    p.raw_report_sha256=std::string(source_sha);
    p.completed=verified.completed&&host_completed;p.identity_rechecked=verified.final_identity;
    std::size_t signals=0;
    for(const auto& sample:verified.proof.at("samples").array()){
        ProjectionRow row{};
        const auto pid=sample.at("pid").unsigned_integer(),cycle=sample.at("cycle").unsigned_integer(),
            elapsed=sample.at("elapsed_ms").unsigned_integer();
        require(pid>0&&pid<256&&pid%32&&cycle>0&&cycle<=1000&&elapsed<=3600000,
            "Historical catalogue observation scope differs");
        row.pid=static_cast<unsigned>(pid);row.cycle=static_cast<unsigned>(cycle);row.elapsed_ms=static_cast<unsigned>(elapsed);
        row.source_status=sample.at("status").string();
        const auto& payload=sample.at("response_hex");
        if(!payload.null())row.response=history::detail::bytes(payload,4095);
        add(p,std::move(row),c,true,signals);
    }
    return p;
}
}
