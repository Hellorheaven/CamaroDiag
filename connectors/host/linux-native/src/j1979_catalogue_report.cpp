#include "j1979_catalogue_projection.hpp"
#include "native_json.hpp"
#include <algorithm>
#include <array>
#include <locale>
#include <sstream>
#include <stdexcept>
#include <tuple>
namespace cd::catalogue {
namespace {
const char* tf(bool b){return b?"true":"false";}
using json::quote;
template<class R,class F>void array(std::ostream& o,const R& rows,F emit){
    o<<'[';bool first=true;
    for(const auto& x:rows){if(!first)o<<',';first=false;emit(x);}
    o<<']';
}
template<class R>void numbers(std::ostream& o,const R& rows){array(o,rows,[&](unsigned v){o<<v;});}
void optional_text(std::ostream& o,const std::optional<std::string>& s){if(s)o<<quote(*s);else o<<"null";}
void raw(std::ostream& o,Bytes bytes){
    if(bytes.empty()){o<<"null";return;}
    constexpr char digits[]="0123456789ABCDEF";
    o<<'"';for(auto b:bytes)o<<digits[b>>4]<<digits[b&15];o<<'"';
}
void signal(std::ostream& o,const SignalResult& s){
    o<<"{\"name\":"<<quote(s.name)<<",\"unit\":"<<quote(s.unit)<<",\"reference\":"<<quote(s.reference)
      <<",\"status\":"<<quote(s.status)<<",\"raw\":";
    optional_text(o,s.raw);o<<",\"enumeration\":";optional_text(o,s.enumeration);
    o<<",\"value\":";
    if(s.value)o<<"{\"numerator\":"<<quote(s.value->numerator)<<",\"denominator\":"<<quote(s.value->denominator)<<'}';
    else o<<"null";
    o<<'}';
}
std::set<unsigned> difference(const std::set<unsigned>& a,const std::set<unsigned>& b){
    std::set<unsigned> out;
    std::set_difference(a.begin(),a.end(),b.begin(),b.end(),std::inserter(out,out.end()));return out;
}
std::set<unsigned> intersection(const std::set<unsigned>& a,const std::set<unsigned>& b){
    std::set<unsigned> out;
    std::set_intersection(a.begin(),a.end(),b.begin(),b.end(),std::inserter(out,out.end()));return out;
}
std::string bounded(std::ostringstream& o){
    if(!o||o.tellp()>static_cast<std::streamoff>(max_projection))throw std::invalid_argument("Projection output byte limit");
    return o.str();
}
}
std::string inventory(const Catalogue& c,std::string_view sha){
    if(!valid_digest(sha)||!valid_digest(c.reference_sha256))throw std::invalid_argument("Invalid catalogue digest");
    std::ostringstream o;o.imbue(std::locale::classic());
    o<<"{\"schema\":"<<quote(c.mode==Mode::live?"camarodiag-j1979-catalogue-inspection-v1":
         "camarodiag-j1979-freeze-catalogue-inspection-v1")
      <<",\"edition\":"<<quote(c.edition)<<",\"reference_name\":"<<quote(c.reference_name)
      <<",\"reference_sha256\":"<<quote(c.reference_sha256)<<",\"catalogue_sha256\":"<<quote(sha)
      <<",\"reference_authenticity_verified\":false,\"normative_compliance_verified\":false,"
        "\"permits_programming\":false,\"definitions\":";
    std::vector<const Definition*> sorted;
    for(const auto& d:c.definitions)sorted.push_back(&d);
    std::sort(sorted.begin(),sorted.end(),[](const auto* a,const auto* b){
        return std::tie(a->frame,a->pid,a->protocols)<std::tie(b->frame,b->pid,b->protocols);
    });
    array(o,sorted,[&](const Definition* d){
        o<<'{';if(d->frame)o<<"\"frame\":"<<*d->frame<<',';
        o<<"\"pid\":"<<d->pid<<",\"payload_bytes\":"<<d->width<<",\"protocols\":";
        array(o,d->protocols,[&](Transport t){o<<quote(t==Transport::can?"CAN":"LEGACY");});
        o<<",\"reference\":"<<quote(d->reference)<<",\"signals\":";
        array(o,d->signals,[&](const Signal& s){o<<quote(s.name);});o<<'}';
    });
    o<<"}\n";return bounded(o);
}
namespace {
bool historical_report(const Projection& p){
    return p.transport_recording_kind=="HISTORICAL_CAN_REPORT"||
        p.transport_recording_kind=="HISTORICAL_LEGACY_REPORT";
}
void validate_report_scope(const Projection& p){
    const bool legacy_report=p.transport_recording_kind=="HISTORICAL_LEGACY_REPORT";
    const bool app_kind=historical_report(p)||p.transport_recording_kind=="NATIVE_REPORT";
    if(p.application_report_only!=app_kind||
        (p.historical_transcript_replayed&&!historical_report(p))||
        (p.application_report_only&&(p.mode!=Mode::live||p.elm_profile||
            p.transport!=(legacy_report?Transport::legacy:Transport::can)||
            p.raw_report_sha256!=p.source_sha256||!p.reconstructed_capture_sha256.empty()))||
        (legacy_report&&(p.legacy_protocol<1||p.legacy_protocol>5||!p.historical_transcript_replayed)))
        throw std::invalid_argument("Invalid application-only report provenance");
}
}
static std::string render_report(const Catalogue& c,const Projection& p){
    validate_report_scope(p);
    if(c.mode!=p.mode||!valid_digest(p.catalogue_sha256)||!valid_digest(p.source_sha256)||
        (!p.reconstructed_capture_sha256.empty()&&(!valid_digest(p.reconstructed_capture_sha256)||
            p.transport!=Transport::legacy||p.mode!=Mode::live)))
        throw std::invalid_argument("Projection provenance mismatch");
    std::ostringstream o;o.imbue(std::locale::classic());
    o<<"{\"schema\":"<<quote(p.mode==Mode::freeze?"camarodiag-j1979-native-freeze-catalogue-projection-linux-v1":
          p.application_report_only?"camarodiag-j1979-application-catalogue-projection-linux-v1":
          "camarodiag-j1979-native-catalogue-projection-linux-v1")
      <<",\"reference_edition\":"<<quote(c.edition)<<",\"reference_sha256\":"<<quote(c.reference_sha256)
      <<",\"catalogue_sha256\":"<<quote(p.catalogue_sha256)
      <<(p.application_report_only?",\"source_report_sha256\":":",\"source_capture_sha256\":")
      <<quote(p.reconstructed_capture_sha256.empty()?p.source_sha256:p.reconstructed_capture_sha256)
      <<",\"declared_vin\":"<<quote(p.vin)<<",\"expected_vin_independently_supplied\":true,"
        "\"source_replay_verified\":"<<tf(!p.application_report_only)
      <<",\"native_capture_replayed\":"<<tf(!p.application_report_only)
      <<",\"transport_frames_replayed\":"<<tf(p.transport==Transport::legacy&&!p.application_report_only)
      <<",\"source_completed\":"<<tf(p.completed)<<",\"final_identity_verified\":"<<tf(p.identity_rechecked)
      <<",\"reference_authenticity_verified\":false,\"normative_compliance_verified\":false,"
        "\"physical_vehicle_verified\":false,\"authenticated\":false,\"permits_programming\":false,"
        "\"diagnostic_verdict\":null,\"channel\":";
    if(p.transport==Transport::can)
        o<<"{\"kind\":\"can\",\"tx\":"<<p.tx<<",\"rx\":"<<p.rx<<",\"extended\":"<<tf(p.extended)<<'}';
    else o<<"{\"kind\":\"legacy\",\"protocol\":"<<p.legacy_protocol<<",\"source\":"<<p.legacy_source<<'}';
    if(!p.reconstructed_capture_sha256.empty())
        o<<",\"source_journal_sha256\":"<<quote(p.source_sha256)
         <<",\"reconstructed_capture_sha256\":"<<quote(p.reconstructed_capture_sha256)
         <<",\"journal_terminal_verified\":true";
    if(p.application_report_only)o<<",\"source_application_replay_verified\":true";
    if(historical_report(p))o<<",\"historical_transport_transcript_replayed\":"<<tf(p.historical_transcript_replayed);
    if(!p.transport_recording_kind.empty()){
        if(!valid_digest(p.raw_report_sha256)||p.mode!=Mode::live||(!p.application_report_only&&p.transport!=Transport::can)||
            (p.transport_recording_kind!="SCJ/1"&&p.transport_recording_kind!="ECP/1"&&!p.application_report_only)||
            (p.transport_recording_kind=="ECP/1"?(p.elm_profile<6||p.elm_profile>9):p.elm_profile!=0))
            throw std::invalid_argument("Invalid CAN recording provenance");
        o<<",\"source_recording_kind\":"<<quote(p.transport_recording_kind)
         <<",\"raw_report_sha256\":"<<quote(p.raw_report_sha256)
         <<",\"transport_recipe_replayed\":"<<tf(!p.application_report_only)<<",\"elm_profile\":";
        if(p.elm_profile)o<<p.elm_profile;else o<<"null";
    }
    std::map<std::string,unsigned> counts;
    for(const auto& row:p.rows)++counts[row.status];
    o<<",\"counts\":{";
    bool first=true;
    for(const auto& [status,n]:counts){if(!first)o<<',';first=false;o<<quote(status)<<':'<<n;}
    o<<"},\"rows\":";
    array(o,p.rows,[&](const ProjectionRow& row){
        o<<"{\"pid\":"<<row.pid;
        if(row.frame)o<<",\"frame\":"<<*row.frame<<",\"step_index\":"<<row.step_index;
        else o<<",\"cycle\":"<<row.cycle<<",\"elapsed_ms\":"<<row.elapsed_ms;
        o<<",\"source_status\":"<<quote(row.source_status)<<",\"response_hex\":";raw(o,row.response);
        o<<",\"projection_status\":"<<quote(row.status)<<",\"signals\":";
        array(o,row.signals,[&](const SignalResult& s){signal(o,s);});
        if(!row.reference.empty())o<<",\"reference\":"<<quote(row.reference);
        o<<'}';
        if(o.tellp()>static_cast<std::streamoff>(max_projection))throw std::invalid_argument("Projection output byte limit");
    });
    if(p.mode==Mode::freeze){
        std::set<unsigned> unrequested;
        for(const auto& d:c.definitions)if(d.frame&&std::none_of(p.coverage.begin(),p.coverage.end(),
            [&](const auto& f){return f.frame==*d.frame;}))unrequested.insert(*d.frame);
        o<<",\"catalogue_coverage\":{\"scope\":\"EXPLICIT_FREEZE_FRAMES_ONLY\","
            "\"normative_compliance_verified\":false,\"hardware_provenance_verified\":false,"
            "\"unrequested_catalogue_frames\":";
        numbers(o,unrequested);o<<",\"frames\":";
        array(o,p.coverage,[&](const FrameCoverage& f){
            o<<"{\"frame\":"<<f.frame<<",\"source_status\":"<<quote(f.state)
              <<",\"inventory_complete\":"<<tf(f.inventory_complete)<<",\"trigger_stable\":"<<tf(f.trigger_stable)
              <<",\"documented_pids\":";numbers(o,f.documented);
            o<<",\"advertised_measurement_pids\":";numbers(o,f.advertised);
            o<<",\"requested_measurement_pids\":";numbers(o,f.requested);
            o<<",\"responded_measurement_pids\":";numbers(o,f.responded);
            o<<",\"projected_measurement_pids\":";numbers(o,f.projected);
            o<<",\"advertised_without_documentation\":";numbers(o,difference(f.advertised,f.documented));
            o<<",\"documented_without_advertisement\":";
            if(f.inventory_complete)numbers(o,difference(f.documented,f.advertised));else o<<"null";
            o<<",\"advertised_not_requested\":";numbers(o,difference(f.advertised,f.requested));
            o<<",\"documented_responses_not_projected\":";numbers(o,difference(intersection(f.responded,f.documented),f.projected));
            o<<'}';
        });
        o<<'}';
    }
    o<<"}\n";return bounded(o);
}

std::string report(const Catalogue& c,const Projection& p){
    if(p.historical_v1)throw std::invalid_argument("Archived v1 projection requires historical formatter");
    return render_report(c,p);
}
std::string historical_projection_report(const Catalogue& c,const Projection& p,bool local){
    if(!p.historical_v1||p.mode!=Mode::live||!historical_report(p)||!p.application_report_only||
        (local&&p.rows.empty()))
        throw std::invalid_argument("Original archived application projection required");
    // All row, signal and exact rational formatting is shared with native
    // output. Only historical envelope fields differ.
    auto root=json::parse(render_report(c,p),max_projection).object();
    const auto text=[](std::string_view s){return json::Value{std::string(s)};};
    root["schema"]=text(local?"camarodiag-j1979-catalogue-local-projection-v1":
        "camarodiag-j1979-catalogue-projection-v1");
    root["source_replay_verified"]=json::Value{!local};
    for(auto key:{"native_capture_replayed","transport_frames_replayed","source_recording_kind",
        "raw_report_sha256","transport_recipe_replayed","elm_profile","historical_transport_transcript_replayed"})
        root.erase(key);
    if(!local){
        root.erase("source_application_replay_verified");root.erase("final_identity_verified");
    }
    auto channel=root.at("channel").object();
    channel.erase("extended");
    if(!local&&p.transport==Transport::legacy)
        channel["link_checksum_verified"]=json::Value{p.legacy_link_checksum_verified};
    root["channel"]=json::Value{std::move(channel)};
    return json::serialize(json::Value{std::move(root)},max_projection-1)+"\n";
}

std::string historical_binary_projection_report(const Catalogue& c,const Projection& p){
    if(!p.historical_v1||p.application_report_only||p.transport!=Transport::can||
        !p.transport_recording_kind.empty()||!p.reconstructed_capture_sha256.empty())
        throw std::invalid_argument("Original archived CL/1 or CF/1 projection required");
    auto root=json::parse(render_report(c,p),max_projection).object();
    const auto text=[](std::string_view s){return json::Value{std::string(s)};};
    if(p.mode==Mode::live){
        root["schema"]=text("camarodiag-j1979-native-catalogue-projection-v1");
        auto channel=root.at("channel").object();
        channel.erase("extended");root["channel"]=json::Value{std::move(channel)};
    }else{
        root["schema"]=text("camarodiag-j1979-native-freeze-catalogue-projection-v1");
        json::Value::Array frames,unvisited;
        for(const auto& f:p.coverage){
            const auto number=json::Value{json::Integer{std::to_string(f.frame)}};
            if(f.state=="UNVISITED"){unvisited.push_back(number);continue;}
            frames.emplace_back(json::Value::Object{
                {"frame",number},{"source_status",text(f.state)},
                {"trigger_dtc",f.trigger_dtc?text(*f.trigger_dtc):json::Value{}},
                {"final_trigger_dtc",f.final_trigger_dtc?text(*f.final_trigger_dtc):json::Value{}},
                {"trigger_stable",json::Value{f.trigger_stable&&f.trigger_dtc&&f.trigger_dtc==f.final_trigger_dtc}},
                {"inventory_complete",json::Value{f.inventory_complete}}
            });
        }
        root["frames"]=json::Value{std::move(frames)};
        root["unvisited_frames"]=json::Value{std::move(unvisited)};
    }
    return json::serialize(json::Value{std::move(root)},max_projection-1)+"\n";
}

namespace {
// Some spreadsheet importers trim Unicode spaces before classifying a cell.
bool formula_label(std::string_view value){
    if(value.empty())return false;
    if(value.front()=='\t'||value.front()=='\r'||value.front()=='\n')return true;
    constexpr std::array<std::string_view,18> unicode_spaces{
        "\xc2\xa0","\xe1\x9a\x80","\xe2\x80\x80","\xe2\x80\x81","\xe2\x80\x82",
        "\xe2\x80\x83","\xe2\x80\x84","\xe2\x80\x85","\xe2\x80\x86","\xe2\x80\x87",
        "\xe2\x80\x88","\xe2\x80\x89","\xe2\x80\x8a","\xe2\x80\xa8","\xe2\x80\xa9",
        "\xe2\x80\xaf","\xe2\x81\x9f","\xe3\x80\x80"};
    while(!value.empty()){
        const auto c=static_cast<unsigned char>(value.front());
        if(c<=0x20||c==0x7f){value.remove_prefix(1);continue;}
        const auto space=std::find_if(unicode_spaces.begin(),unicode_spaces.end(),
            [&](auto prefix){return value.starts_with(prefix);});
        if(space==unicode_spaces.end())break;
        value.remove_prefix(space->size());
    }
    return !value.empty()&&std::string_view("=+-@").find(value.front())!=std::string_view::npos;
}
bool exact_integer(std::string_view value,bool signed_value){
    if(value.empty()||value.size()>256)return false;
    if(signed_value&&value.front()=='-')value.remove_prefix(1);
    if(value.empty()||(value.size()>1&&value.front()=='0'))return false;
    return std::all_of(value.begin(),value.end(),[](char c){return c>='0'&&c<='9';});
}
void csv_text(std::ostream& out,std::string_view value,bool safe_label=false){
    out<<'"';
    if(safe_label&&formula_label(value))out<<'\'';
    for(char c:value){if(c=='"')out<<'"';out<<c;}
    out<<'"';
}
std::string bytes_hex(Bytes b){
    constexpr char digits[]="0123456789ABCDEF";
    std::string s;s.reserve(b.size()*2);
    for(auto x:b){s+=digits[x>>4];s+=digits[x&15];}
    return s;
}
}
std::string projection_csv(const Catalogue& c,const Projection& p){
    validate_report_scope(p);
    if(p.historical_v1)throw std::invalid_argument("Archived v1 projection is not native CSV evidence");
    if(c.mode!=p.mode||!valid_digest(p.catalogue_sha256)||!valid_digest(p.source_sha256)||
        !valid_digest(c.reference_sha256)||p.vin.size()!=17||
        !std::all_of(p.vin.begin(),p.vin.end(),[](char c){
            return std::string_view("ABCDEFGHJKLMNPRSTUVWXYZ0123456789").find(c)!=std::string_view::npos;
        })||(!p.reconstructed_capture_sha256.empty()&&(!valid_digest(p.reconstructed_capture_sha256)||
            p.transport!=Transport::legacy||p.mode!=Mode::live)))
        throw std::invalid_argument("Projection provenance mismatch");
    if(p.rows.size()>100000)throw std::invalid_argument("Catalogue CSV row limit");
    std::ostringstream o;o.imbue(std::locale::classic());
    o<<"pid_hex,frame,step_index,cycle,elapsed_ms,source_status,response_hex,projection_status,"
        "definition_reference,signal_name,unit,signal_reference,signal_status,raw,enumeration,numerator,denominator,"
        "vin,transport,tx,rx,legacy_protocol,legacy_source,"
        <<(p.application_report_only?"source_report_sha256":"source_capture_sha256")
        <<",catalogue_sha256,reference_sha256,source_completed,final_identity_verified,normative_compliance_verified,physical_vehicle_verified";
    if(!p.reconstructed_capture_sha256.empty())o<<",source_journal_sha256,reconstructed_capture_sha256,journal_terminal_verified";
    if(!p.transport_recording_kind.empty()){
        if(!valid_digest(p.raw_report_sha256)||p.mode!=Mode::live||(!p.application_report_only&&p.transport!=Transport::can)||
            (p.transport_recording_kind!="SCJ/1"&&p.transport_recording_kind!="ECP/1"&&!p.application_report_only)||
            (p.transport_recording_kind=="ECP/1"?(p.elm_profile<6||p.elm_profile>9):p.elm_profile!=0))
            throw std::invalid_argument("Invalid CAN recording provenance");
        o<<",source_recording_kind,raw_report_sha256,transport_recipe_replayed,elm_profile";
        if(historical_report(p))o<<",historical_transport_transcript_replayed";
    }
    o<<"\r\n";
    for(const auto& row:p.rows){
        if((!p.identity_rechecked&&!row.signals.empty())||row.signals.size()>128)
            throw std::invalid_argument("Invalid catalogue signal count or identity");
        if(!row.pid||row.pid>255||row.pid%32==0||
            (p.mode==Mode::freeze?(!row.frame||*row.frame>255):row.frame.has_value()))
            throw std::invalid_argument("Invalid catalogue row scope");
        const auto emit=[&](const SignalResult* signal){
            bool first=true;
            auto next=[&](){if(!first)o<<',';first=false;};
            auto field=[&](std::string_view v){next();csv_text(o,v);};
            auto exact=[&](std::string_view v,bool signed_value){
                if(!exact_integer(v,signed_value))throw std::invalid_argument("Invalid exact catalogue integer");
                field(v);
            };
            auto label=[&](std::string_view v){next();csv_text(o,v,true);};
            auto integer=[&](unsigned v){next();o<<v;};
            auto blank=[&](){next();};
            const std::array<std::uint8_t,1> pid{static_cast<std::uint8_t>(row.pid)};
            field(bytes_hex(pid));
            if(row.frame){integer(*row.frame);integer(row.step_index);blank();blank();}
            else{blank();blank();integer(row.cycle);integer(row.elapsed_ms);}
            label(row.source_status);if(row.response.empty())blank();else field(bytes_hex(row.response));
            label(row.status);if(row.reference.empty())blank();else label(row.reference);
            if(signal){
                label(signal->name);label(signal->unit);label(signal->reference);label(signal->status);
                if(signal->raw)exact(*signal->raw,false);else blank();
                if(signal->enumeration)label(*signal->enumeration);else blank();
                if(signal->value){
                    if(signal->value->denominator=="0")throw std::invalid_argument("Zero catalogue denominator");
                    exact(signal->value->numerator,true);exact(signal->value->denominator,false);
                }
                else{blank();blank();}
            }else for(unsigned i=0;i<8;++i)blank();
            field(p.vin);field(p.transport==Transport::can?"CAN":"LEGACY");
            if(p.transport==Transport::can){integer(p.tx);integer(p.rx);blank();blank();}
            else{blank();blank();integer(p.legacy_protocol);integer(p.legacy_source);}
            field(p.reconstructed_capture_sha256.empty()?p.source_sha256:p.reconstructed_capture_sha256);
            field(p.catalogue_sha256);field(c.reference_sha256);
            field(tf(p.completed));field(tf(p.identity_rechecked));field("false");field("false");
            if(!p.reconstructed_capture_sha256.empty()){
                field(p.source_sha256);field(p.reconstructed_capture_sha256);field("true");
            }
            if(!p.transport_recording_kind.empty()){
                field(p.transport_recording_kind);field(p.raw_report_sha256);field(tf(!p.application_report_only));
                if(p.elm_profile)integer(p.elm_profile);else blank();
                if(historical_report(p))field(tf(p.historical_transcript_replayed));
            }
            o<<"\r\n";
            if(!o||o.tellp()>static_cast<std::streamoff>(max_catalogue_csv))
                throw std::invalid_argument("Catalogue CSV byte limit");
        };
        if(row.signals.empty())emit(nullptr);
        else for(const auto& signal:row.signals)emit(&signal);
    }
    return bounded(o);
}

}
