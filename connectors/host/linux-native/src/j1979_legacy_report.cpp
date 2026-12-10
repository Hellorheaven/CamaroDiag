#include "j1979_legacy_scan.hpp"
#include "j1979_legacy_monitor.hpp"
#include "j1979_legacy_info.hpp"
#include "j1979_mode08_definition.hpp"
#include <map>
#include <algorithm>
#include <utility>
#include "j1979_policy.h"
#include "j1979_measurement.h"
#include "j1979_multi.hpp"
#include "j1979_status.hpp"
#include "j1979_context.hpp"
#include <cstdlib>
#include <memory>
#include <stdexcept>
#include <iomanip>
#include <locale>
#include <sstream>

namespace cd::legacy {
namespace {
void quote(std::ostream& o,std::string_view s){
    constexpr char digits[]="0123456789abcdef";
    o<<'"';
    for(unsigned char c:s){
        if(c=='"'||c=='\\')o<<'\\'<<char(c);
        else if(c<32||c>126)o<<"\\u00"<<digits[c>>4]<<digits[c&15];
        else o<<char(c);
    }
    o<<'"';
}
void nullable(std::ostream& o,std::string_view s){if(s.empty())o<<"null";else quote(o,s);}
void truth(std::ostream& o,bool b){o<<(b?"true":"false");}
std::string source_hex(unsigned n){const std::array<std::uint8_t,1> bytes{static_cast<std::uint8_t>(n)};return hex(bytes);}
void frame_json(std::ostream& o,const Frame& f){
    o<<"{\"source\":";quote(o,source_hex(f.source));o<<",\"raw_hex\":";quote(o,hex(f.raw));
    o<<",\"payload_hex\":";quote(o,hex(f.payload));o<<'}';
}
template<class T,class F> void array(std::ostream& o,const T& rows,F f){
    o<<'[';bool first=true;
    for(const auto& row:rows){if(!first)o<<',';first=false;f(row);}
    o<<']';
}
void measurement_record(std::ostream& o,Bytes request,Bytes r,std::optional<unsigned> index={},unsigned source=0){
    j1979_measurement m{};
    if(!j1979_measurement_decode(request.data(),request.size(),r.data(),r.size(),&m)){
        o<<"null";return;
    }
    o<<"{\"name\":";quote(o,m.name?m.name:"");o<<",\"unit\":";quote(o,m.unit?m.unit:"");
    o<<",\"mode\":"<<unsigned(m.mode)<<",\"pid\":"<<unsigned(m.pid)<<",\"number\":";
    if(m.interpreted&&!m.context_required)o<<m.number;else o<<"null";
    o<<",\"context_required\":";truth(o,m.context_required);
    o<<",\"upper_trim_unverified\":";truth(o,m.upper_trim_unverified);
    if(index){
        o<<",\"response_index\":"<<*index<<",\"responder_attribution\":";
        quote(o,source?"SELECTED_RESPONSE_HEADER":"ANONYMOUS");
        o<<",\"source\":";
        if(source)quote(o,source_hex(source));else o<<"null";
    }
    o<<'}';
}
void measurement(std::ostream& o,const ScanStep& step,bool verified){
    if(step.selected.size()!=1||!verified||step.status!="PASSED"){o<<"null";return;}
    measurement_record(o,step.request,step.selected.front());
}
std::vector<std::string> record_dtc_codes(Bytes row){
    std::vector<std::string> codes;
    if(row.size()!=7)return codes;
    for(unsigned pos=1;pos<7;pos+=2){
        char code[6]{};
        if((row[pos]||row[pos+1])&&cd_j1979_native_dtc_code(row.data()+pos,code))
            codes.emplace_back(code);
    }
    return codes;
}
void dtcs(std::ostream& o,const ScanStep& step,bool identity_verified){
    const auto mode=step.request[0];
    if((mode!=3&&mode!=7&&mode!=10)||!identity_verified||step.status!="PASSED"||step.selected.empty()){o<<"null";return;}
    std::set<std::string> codes;
    for(const auto& row:step.selected)
        for(const auto& code:record_dtc_codes(row))codes.insert(code);
    array(o,codes,[&](const auto& code){quote(o,code);});
}
void monitors(std::ostream& o,const ScanStep& step,bool identity_verified){
    if(step.status!="PASSED"||!identity_verified||step.selected.empty()){
        o<<"null";return;
    }
    const auto decoded=decode_monitor_batch(step.request,step.selected);
    if(!decoded){o<<"null";return;}
    array(o,*decoded,[&](const auto& m){write_monitor(o,m);});
}
void anonymous_rows(std::ostream& o,const ScanStep& step){
    unsigned index=0;
    array(o,step.selected,[&](const Data& row){
        const auto mode=step.request.front();
        o<<"{\"response_index\":"<<index++<<",\"source\":null,\"record_hex\":";quote(o,hex(row));
        o<<",\"measurement\":";
        if(step.status=="PASSED"&&(mode==1||mode==2)&&
            !((mode==2)&&step.request[1]==2))measurement_record(o,step.request,row);
        else o<<"null";
        o<<",\"dtc_codes\":";
        if(step.status=="PASSED"&&(mode==3||mode==7||mode==10)&&row.size()==7){
            const auto codes=record_dtc_codes(row);
            array(o,codes,[&](const auto& code){quote(o,code);});
        }else o<<"null";
        o<<",\"freeze_trigger\":";
        if(step.status=="PASSED"&&step.request==Data{2,2,0}&&row.size()==5){
            const bool present=row[3]||row[4];
            o<<"{\"present\":";truth(o,present);o<<",\"dtc\":";
            char code[6]{};
            if(present&&cd_j1979_native_dtc_code(row.data()+3,code))quote(o,code);
            else o<<"null";
            o<<'}';
        }else o<<"null";
        o<<",\"monitor_record\":";
        if(step.status=="PASSED"&&(mode==5||mode==6)){
            if(auto value=decode_monitor(step.request,row)){
                // Anonymous records carry their encoded fields, not a
                // scaling or verdict assigned to an unverified responder.
                value->scaled.reset();
                write_monitor(o,*value);
            }else o<<"null";
        }else o<<"null";
        if(step.status=="PASSED"&&mode==1){
            // A single correlated record can be decoded, but must never
            // inherit range or bank context from another anonymous record.
            const std::array<cd::j1979::Observation,1> one{{{step.request,row,true,true}}};
            o<<",\"multi_signal_records\":";cd::j1979::write_multi_json(o,one,nullptr);
            o<<",\"status_records\":";cd::j1979::write_status_json(o,one);
        }
        o<<'}';
    });
}
void dtc_summary(std::ostream& o,const Scan& scan){
    const bool anonymous=scan.source==0;
    o<<",\"dtc_modes\":[";
    bool first=true;
    for(const unsigned mode:{3u,7u,10u}){
        if(!first)o<<',';
        first=false;
        const auto it=std::find_if(scan.steps.begin(),scan.steps.end(),[=](const ScanStep& step){
            return step.request==Data{static_cast<std::uint8_t>(mode)};
        });
        o<<"{\"mode\":"<<mode<<",\"codes\":";
        if(anonymous||it==scan.steps.end())o<<"null";
        else dtcs(o,*it,scan.identity_rechecked);
        o<<",\"anonymous_records\":";
        if(!anonymous||it==scan.steps.end()||it->status!="PASSED"||it->selected.empty())o<<"null";
        else array(o,it->selected,[&](const Data& row){
            const auto codes=record_dtc_codes(row);
            array(o,codes,[&](const std::string& code){quote(o,code);});
        });
        o<<",\"responder_attribution\":";
        quote(o,anonymous?"ANONYMOUS":"SELECTED_RESPONSE_HEADER");
        o<<",\"source\":";
        if(anonymous)o<<"null";else quote(o,source_hex(scan.source));
        o<<'}';
    }
    o<<']';
}
void freeze_summary(std::ostream& o,const Scan& scan){
    const bool anonymous=scan.source==0;
    o<<",\"freeze_triggers\":";
    if(!anonymous&&!scan.identity_rechecked){o<<"null";return;}
    const auto found=std::find_if(scan.steps.begin(),scan.steps.end(),[](const ScanStep& step){
        return step.request==Data{2,2,0}&&step.status=="PASSED"&&!step.selected.empty();
    });
    if(found==scan.steps.end()){o<<"null";return;}
    unsigned index=0;
    array(o,found->selected,[&](const Data& row){
        const bool present=row.size()==5&&(row[3]||row[4]);
        char code[6]{};
        const bool decoded=present&&cd_j1979_native_dtc_code(row.data()+3,code);
        o<<"{\"response_index\":"<<index++<<",\"present\":";
        truth(o,present);o<<",\"dtc\":";
        if(decoded)quote(o,code);else o<<"null";
        o<<",\"responder_attribution\":";
        quote(o,anonymous?"ANONYMOUS":"SELECTED_RESPONSE_HEADER");
        o<<",\"source\":";
        if(anonymous)o<<"null";else quote(o,source_hex(scan.source));
        o<<'}';
    });
}
void measurement_summary(std::ostream& o,const Scan& scan){
    // Reuse the validated native measurement decoder for the historical
    // top-level result array. Anonymous records remain independent vectors;
    // failed final VIN rechecks cannot produce selected ECU measurements.
    o<<",\"measurements\":[";
    bool first=true;
    if(scan.source==0||scan.identity_rechecked)for(const auto& step:scan.steps){
        if((step.status!="PASSED"&&step.status!="RAW")||step.request.size()<2||
            (step.request[0]!=1&&step.request[0]!=2))continue;
        for(unsigned index=0;index<step.selected.size();++index){
            const auto& response=step.selected[index];
            j1979_measurement decoded{};
            if(!j1979_measurement_decode(step.request.data(),step.request.size(),
                response.data(),response.size(),&decoded))continue;
            if(!first)o<<',';
            first=false;
            measurement_record(o,step.request,response,index,scan.source);
        }
    }
    o<<']';
}
void monitor_summary(std::ostream& o,const Scan& scan){
    const bool anonymous=scan.source==0;
    o<<",\"monitor_records\":[";
    bool first=true;
    if(anonymous||scan.identity_rechecked)for(const auto& step:scan.steps){
        if(step.request.size()<2||step.request[1]%32==0||
            (step.request[0]!=5&&step.request[0]!=6)||step.status!="PASSED")continue;
        const auto decoded=decode_monitor_batch(step.request,step.selected);
        if(!decoded)continue;
        unsigned index=0;
        for(const auto& value:*decoded){
            const auto* m=&value;
            if(!first)o<<',';
            first=false;
            o<<"{\"mode\":"<<m->mode<<",\"test_id\":"<<m->test_id
              <<",\"sensor_mask\":";
            if(m->mode==5)o<<m->sensor_mask;else o<<"null";
            o<<",\"encoded_data_hex\":";quote(o,hex(m->encoded));
            if(m->mode==6)
                o<<",\"component_and_limit_encoded\":"<<m->component
                 <<",\"value_encoded\":"<<m->value<<",\"limit_encoded\":"<<*m->limit;
            o<<",\"response_index\":"<<index++;
            o<<",\"responder_attribution\":";
            quote(o,anonymous?"ANONYMOUS":"SELECTED_RESPONSE_HEADER");
            o<<",\"source\":";
            if(anonymous)o<<"null";else quote(o,source_hex(scan.source));
            o<<'}';
        }
    }
    o<<']';
}
}
namespace {
const ScanStep* verified_selected_step(const Scan& scan,const Data& request,bool inventory=false){
    // Availability is tied to a selected responder and an observed protocol,
    // never to an anonymous aggregate or a cached inventory union.
    if(!scan.source||!scan.identity_rechecked||fixed_protocol(scan.initial_probe)!=scan.protocol)return {};
    const ScanStep* selected=nullptr;
    for(const auto& step:scan.steps){
        if(step.request!=request)continue;
        if(selected)return {};
        selected=&step;
    }
    if(!selected||(selected->status!="PASSED"&&(inventory||selected->status!="RAW"))||
        selected->selected.size()!=1)return {};
    const auto& pdu=selected->selected.front();
    // Independently confirm that the selected bytes belong to one retained
    // response from the chosen header. An additional ECU remains separate.
    try{
        const auto decoded=frames(scan.protocol,hex(selected->request),selected->raw);
        unsigned count=0;
        for(const auto& frame:decoded){
            if(frame.source!=scan.source)continue;
            ++count;
            if(frame.payload!=pdu)return {};
        }
        if(count!=1)return {};
        // A retained projection must also agree with the wire transcript.
        count=0;
        for(const auto& frame:selected->observations){
            if(frame.source!=scan.source)continue;
            ++count;
            if(frame.payload!=pdu)return {};
        }
        if(count!=1)return {};
    }catch(const std::invalid_argument&){return {};}
    return selected;
}
std::vector<cd::j1979::mode08::DpfObservation> selected_control_evidence(const Scan& scan){
    std::vector<cd::j1979::mode08::DpfObservation> result;
    const auto* control=verified_selected_step(scan,Data{8,0,0,0,0,0,0},true);
    if(control)result.push_back({control->request,control->selected.front(),true});
    std::set<unsigned> ids;
    for(unsigned base=0;base<=0xe0;base+=32){
        const auto* page=verified_selected_step(scan,Data{1,static_cast<std::uint8_t>(base)},true);
        if(!page)break;
        const auto& p=page->selected.front();
        if(p.size()!=6||p[0]!=0x41||p[1]!=base||(base==0xe0&&(p[5]&1)))break;
        for(unsigned bit=0;bit<31;++bit)
            if(p[2+bit/8]&(0x80u>>(bit%8)))ids.insert(base+bit+1);
        if(!(p[5]&1))break;
    }
    for(unsigned pid:ids){
        const bool relevant=pid==0x51||pid==0x0c||pid==0x0d||(pid>=0x78&&pid<=0x7c)||
            pid==0x85||pid==0x86||pid==0x88||pid==0x8b||pid==0x94||pid==0x98||
            pid==0x99||pid==0xc6||pid==0xc8;
        if(!relevant)continue;
        const auto* row=verified_selected_step(scan,Data{1,static_cast<std::uint8_t>(pid)});
        if(row&&row->selected.front().size()<=7)
            result.push_back({row->request,row->selected.front(),true});
    }
    return result;
}
}
ControlAvailability control_availability(const Scan& scan){
    const auto* selected=verified_selected_step(scan,Data{8,0,0,0,0,0,0},true);
    if(!selected)return {};
    const auto& pdu=selected->selected.front();
    using cd::j1979::mode08::bitmap_support;
    const auto label=[](std::optional<bool> support)->std::string_view {
        if(!support)return "UNVERIFIED";
        return *support?"ADVERTISED":"NOT_ADVERTISED";
    };
    return {label(bitmap_support(2,0,true,pdu)),label(bitmap_support(3,0,true,pdu))};
}
std::string scan_report(const Scan& s){
    const bool anonymous=s.source==0;
    std::ostringstream o;o.imbue(std::locale::classic());o<<std::setprecision(12);
    o<<"{\"schema\":\"camarodiag-j1979-legacy-"<<(anonymous?"anonymous":"selected")<<"-linux-v1\",\"protocol\":"<<static_cast<unsigned>(s.protocol)
     <<",\"protocol_name\":";quote(o,name(s.protocol));
    o<<",\"selected_response_source\":";
    if(anonymous)o<<"null";else quote(o,source_hex(s.source));
    o<<",\"expected_vin\":";
    if(anonymous){
        o<<"null,\"anonymous_vin_candidate\":";
        nullable(o,s.anonymous_vin_candidate);
    }else nullable(o,s.expected_vin);
    // Project the historical Python scan's top-level identity/scope fields
    // without changing the existing native report schema or ELM engine.
    o<<",\"responder_attribution\":";
    quote(o,anonymous?"ANONYMOUS":"SELECTED_RESPONSE_HEADER");
    o<<",\"scope\":";
    quote(o,anonymous?"FUNCTIONAL_ANONYMOUS":"FUNCTIONAL_SELECTED_RESPONSE");
    o<<",\"declared_vin\":";
    if(anonymous)o<<"null";else nullable(o,s.expected_vin);
    o<<",\"observed_vin\":";
    if(anonymous)o<<"null";else nullable(o,s.initial_vin);
    o<<",\"vin_match\":";
    if(anonymous||s.expected_vin.empty())quote(o,"NOT_REQUESTED");
    else if(s.initial_vin.empty())quote(o,"UNVERIFIED");
    else if(s.initial_vin!=s.expected_vin||
            (!s.final_vin.empty()&&s.final_vin!=s.expected_vin))quote(o,"MISMATCH");
    else quote(o,"MATCH");
    o<<",\"expected_protocol\":"<<static_cast<unsigned>(s.protocol)
      <<",\"observed_protocol\":";
    if(fixed_protocol(s.initial_probe)==s.protocol)o<<static_cast<unsigned>(s.protocol);
    else o<<"null";
    o<<",\"budget_ms\":"<<s.budget_ms;
    o<<",\"observed_initial_vin\":";nullable(o,s.initial_vin);
    o<<",\"observed_final_vin\":";nullable(o,s.final_vin);
    o<<",\"initial_protocol_probe\":";quote(o,s.initial_probe);
    o<<",\"final_protocol_probe\":";quote(o,s.final_probe);
    o<<",\"identity_rechecked\":";truth(o,s.identity_rechecked);
    o<<",\"completed\":";truth(o,s.completed);
    o<<",\"budget_expired\":";truth(o,s.budget_expired);
    o<<",\"error\":";nullable(o,s.error);
    o<<",\"stop_reason\":";
    // Historical Python distinguishes "selected VIN missing/unverified"
    // from "different VIN". Preserve the existing native internal error
    // vocabulary and original evidence to avoid changing capture/replay ABI.
    if(s.error=="VIN_UNVERIFIED_OR_MISMATCH")
        quote(o,s.initial_vin.empty()?"VIN_UNVERIFIED":"VIN_MISMATCH");
    else nullable(o,s.error);
    o<<",\"cancelled\":";truth(o,s.error=="CANCELLED");
    o<<",\"duration_ms\":"<<(s.trace.empty()?0u:s.trace.back().ended_ms);
    o<<",\"whole_vehicle_coverage_verified\":false,\"physical_vehicle_verified\":false,\"permits_programming\":false";
    o<<",\"other_response_sources\":";array(o,s.other_sources,[&](unsigned n){quote(o,source_hex(n));});
    o<<",\"inventory\":";
    array(o,s.inventories,[&](const Inventory& i){
        o<<"{\"mode\":"<<i.mode<<",\"sensor_mask\":";if(i.mode==5)o<<i.sensor;else o<<"null";
        o<<",\"verified_pages\":"<<i.pages<<",\"complete\":";truth(o,i.complete);
        o<<",\"state\":";quote(o,i.complete?"COMPLETE":i.pages?"PARTIAL":"UNAVAILABLE");
        o<<",\"advertised_ids\":";array(o,i.advertised,[&](unsigned n){o<<n;});o<<'}';
    });
    // Mode 08 is read-only availability. Expose advertised control IDs but
    // never treat this inventory as permission to issue any Mode 08 control.
    o<<",\"advertised_control_tests\":[";
    bool first_control=true;
    for(const auto& i:s.inventories)if(i.mode==8){
        for(const unsigned pid:i.advertised){
            if(!first_control)o<<',';
            first_control=false;o<<pid;
        }
    }
    o<<']';
    // Optional current native view; no action is authorized by the bitmap.
    if(!anonymous){
        const auto controls=control_availability(s);
        o<<",\"mode08_availability\":{\"2\":";quote(o,controls.dpf);
        o<<",\"3\":";quote(o,controls.inducement);o<<'}';
        const auto evidence=selected_control_evidence(s);
        const auto dpf=cd::j1979::mode08::assess_dpf(evidence,true);
        const auto inducement=cd::j1979::mode08::assess_inducement(evidence,true);
        auto number=[&](const auto& value){if(value)o<<*value;else o<<"null";};
        auto measurements=[&](const auto& rows){
            array(o,rows,[&](const auto& row){
                o<<"{\"pid\":"<<row.pid<<",\"name\":";quote(o,row.signal.name);
                o<<",\"unit\":";quote(o,row.signal.unit);
                o<<",\"raw_encoded\":"<<row.signal.raw<<",\"number\":";number(row.signal.number);o<<'}';
            });
        };
        o<<",\"dpf_assessment\":{\"support\":";quote(o,dpf.support);
        o<<",\"fuel_type\":";number(dpf.fuel_type);
        o<<",\"regeneration\":";quote(o,dpf.regeneration);
        o<<",\"regeneration_type\":";quote(o,dpf.regeneration_type);
        o<<",\"speed_kmh\":";number(dpf.speed_kmh);
        o<<",\"rpm\":";number(dpf.rpm);
        o<<",\"activation_authorized\":false,\"reason\":";quote(o,dpf.reason());
        o<<",\"measurements\":";measurements(dpf.measurements);o<<'}';
        o<<",\"inducement_assessment\":{\"support\":";quote(o,inducement.support);
        o<<",\"activation_authorized\":false,\"reason\":";quote(o,inducement.reason());
        o<<",\"states\":[";
        bool first=true;
        for(const auto& record:inducement.states)for(const auto& state:record.states){
            if(!first)o<<',';
            first=false;
            o<<"{\"pid\":"<<record.pid<<",\"name\":";quote(o,state.name);
            o<<",\"raw_encoded\":"<<state.raw<<",\"state\":";quote(o,state.state);o<<'}';
        }
        o<<"],\"measurements\":";measurements(inducement.measurements);o<<'}';
    }
    // Read-only Modes 03/07/0A remain distinct; anonymous records cannot be
    // merged into a selected ECU's DTC list.
    dtc_summary(o,s);
    freeze_summary(o,s);
    monitor_summary(o,s);
    // Compatibility view of the former Python legacy_monitor_results.
    // A selected responder must still be valid after the final VIN recheck.
    o<<",\"legacy_monitor_results\":[";
    bool first_projection=true;
    if(!anonymous&&s.identity_rechecked)for(const auto& step:s.steps){
        if(step.status!="PASSED")continue;
        const auto decoded=decode_monitor_batch(step.request,step.selected);
        if(!decoded)continue;
        for(std::size_t i=0;i<decoded->size();++i){
            if(!first_projection)o<<',';
            first_projection=false;
            write_monitor_projection(o,(*decoded)[i],step.request,i);
        }
    }
    o<<']';
    measurement_summary(o,s);
    o<<",\"exchange_trace\":";
    array(o,s.trace,[&](const ScanExchange& e){
        o<<"{\"command\":";quote(o,e.command);
        o<<",\"raw_response\":";quote(o,e.raw);
        o<<",\"outcome\":"<<static_cast<unsigned>(e.outcome);
        o<<",\"started_ms\":"<<e.started_ms<<",\"ended_ms\":"<<e.ended_ms;
        o<<",\"attempted\":";truth(o,e.attempted);o<<'}';
    });
    o<<",\"steps\":";
    array(o,s.steps,[&](const ScanStep& step){
        o<<"{\"request_hex\":";quote(o,hex(step.request));
        o<<",\"raw_response\":";quote(o,step.raw);
        o<<",\"status\":";quote(o,step.status);o<<",\"detail\":";nullable(o,step.detail);
        o<<",\"duration_ms\":"<<step.duration_ms<<",\"frames\":";
        array(o,step.observations,[&](const Frame& f){frame_json(o,f);});
        if(anonymous){
            o<<",\"anonymous_records\":";anonymous_rows(o,step);o<<'}';return;
        }
        o<<",\"selected_records\":";array(o,step.selected,[&](const Data& data){quote(o,hex(data));});
        o<<",\"measurement\":";measurement(o,step,s.identity_rechecked);
        o<<",\"dtc_codes\":";dtcs(o,step,s.identity_rechecked);
        o<<",\"monitor_records\":";monitors(o,step,s.identity_rechecked);
        o<<'}';
    });
    std::vector<Identification> identities;
    if(s.identity_rechecked){
        std::map<unsigned,unsigned> counts;
        for(const auto& step:s.steps){
            if(step.request.size()!=2||step.request[0]!=9||step.status!="PASSED"||step.selected.empty())continue;
            const unsigned kind=step.request[1];
            if(count_kind(kind)){
                if(step.selected.size()==1&&step.selected[0].size()==3)counts[kind]=step.selected[0][2];
                continue;
            }
            const auto count=counts.find(matching_count_kind(kind));
            if(count==counts.end()||std::any_of(identities.begin(),identities.end(),[&](const auto& v){return v.kind==kind;}))continue;
            if(auto item=decode_identification(kind,count->second,step.selected);item&&item->interpreted)
                identities.push_back(std::move(*item));
        }
    }
    o<<",\"identification\":";
    array(o,identities,[&](const Identification& i){
        o<<"{\"info_type\":"<<i.kind<<",\"source\":";quote(o,source_hex(s.source));
        o<<",\"values\":";array(o,i.values,[&](const auto& value){quote(o,value);});
        o<<",\"raw_data_hex\":";quote(o,hex(i.encoded));
        o<<",\"counters\":";
        if(i.counters){
            const auto& c=*i.counters;
            o<<"{\"general_denominator\":"<<c.general_denominator<<",\"ignition_cycles\":"<<c.ignition_cycles
                <<",\"counter_count\":"<<c.counter_count<<",\"monitors\":[";
            for(unsigned n=0;n<c.monitor_count;++n){
                if(n)o<<',';
                const auto& monitor=c.monitors[n];
                o<<"{\"monitor\":";quote(o,monitor.name);
                o<<",\"numerator\":"<<monitor.numerator<<",\"denominator\":"<<monitor.denominator<<",\"ratio\":";
                if(monitor.ratio_valid)o<<monitor.ratio;else o<<"null";
                o<<'}';
            }
            o<<"],\"regulatory_verdict\":null}";
        }else o<<"null";
        o<<'}';
    });
    std::vector<cd::j1979::Observation> rows;
    if(s.identity_rechecked){
        for(const auto& step:s.steps){
            const bool unique=step.selected.size()==1;
            const cd::j1979::Bytes response=unique?cd::j1979::Bytes(step.selected.front()):cd::j1979::Bytes{};
            rows.push_back({step.request,response,unique&&step.status=="PASSED",true});
        }
    }
    const auto context=cd::j1979::derive_context(rows);
    o<<",\"multi_signal_records\":";cd::j1979::write_multi_json(o,rows,&context.scaling);
    o<<",\"status_records\":";cd::j1979::write_status_json(o,rows);
    // The historical Python readiness field belongs to a single selected
    // ECU's PID 01. Never infer readiness from anonymous or identity-drifted
    // observations. Reuse the same decoder as historical native replay.
    o<<",\"readiness\":";
    o<<cd::j1979::selected_readiness_json(rows,!anonymous&&s.identity_rechecked);
    // Context derives only from current Mode 01 records. Frozen data must not
    // inherit range configuration or sensor layout observed at a different time.
    std::vector<cd::j1979::Observation> current_rows;
    for(const auto& row:rows)
        if(row.request.size()==2&&row.request[0]==1)current_rows.push_back(row);
    o<<",\"operating_context\":";o<<cd::j1979::context_json(current_rows,s.identity_rechecked);
    o<<",\"not_executed\":[\"MODE_04_CLEAR\",\"MODE_08_CONTROL\"]}\n";
    return o.str();
}
}
