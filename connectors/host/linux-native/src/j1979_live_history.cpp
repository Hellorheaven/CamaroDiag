#include "j1979_live_history.hpp"
#include "j1979_socket_campaign.hpp"
#include "j1979_legacy_journal.hpp"
#include "j1979_legacy_identity.hpp"
#include "j1979_native_live_inspection.hpp"
#include "j1979_historical_freeze.hpp"
#include "j1979_native_report_detail.hpp"
#include "j1979_policy.h"
#include "j1979_measurement.h"
#include "j1979_multi.hpp"
#include "j1979_status.hpp"
#include "j1979_context.hpp"
#include <algorithm>
#include <charconv>
#include <cmath>
#include <array>
#include <iomanip>
#include <locale>
#include <map>
#include <set>
#include <sstream>
#include <tuple>

namespace cd::network::history {
namespace {
using namespace detail;
using Object=Value::Object;
using Array=Value::Array;
constexpr unsigned max_rows=10000,max_admission=256,max_time=0x7fffffff;
Value obj(Object x){return Value{std::move(x)};}
Value arr(Array x){return Value{std::move(x)};}
Value str(std::string_view s){return Value{std::string(s)};}
Value num(std::uint64_t n){return Value{json::Integer{std::to_string(n)}};}
Value flag(bool b){return Value{b};}
Value real(double n){
    require(std::isfinite(n),"Nonfinite live value");
    std::ostringstream o;o.imbue(std::locale::classic());o<<std::scientific<<std::setprecision(16)<<n;
    return Value{json::Decimal{o.str()}};
}
template<class T> Value numbers(const T& values){
    Array out;for(auto n:values)out.push_back(num(n));return arr(std::move(out));
}
const Value* property(const Value& v,std::string_view k){
    std::string camel;bool upper=false;
    for(char c:k){
        if(c=='_'){upper=true;continue;}
        if(upper&&c>='a'&&c<='z')c=static_cast<char>(c-'a'+'A');
        upper=false;camel+=c;
    }
    const auto* a=v.find(k);const auto* b=camel==k?nullptr:v.find(camel);
    require(!a||!b,"Ambiguous historical live property");return a?a:b;
}
const Value& optional(const Value& v,std::string_view k){
    static const Value nil{};const auto* p=property(v,k);return p?*p:nil;
}
const Value& field(const Value& v,std::string_view k){
    const auto* p=property(v,k);require(p,"Missing historical live property");return *p;
}
bool boolean(const Value& v,std::string_view k,bool fallback=false){
    const auto* p=property(v,k);return p?p->boolean():fallback;
}
unsigned bounded(const Value& v,unsigned low,unsigned high){
    const auto n=v.unsigned_integer();require(n>=low&&n<=high,"Historical live integer out of range");
    return static_cast<unsigned>(n);
}
const Array& array(const Value& v,std::size_t bound){
    const auto& a=v.array();require(a.size()<=bound,"Historical live array exceeds bound");return a;
}
std::string text(const Value& v,std::size_t bound){
    if(v.null())return {};
    const auto& s=v.string();require(!s.empty()&&s.size()<=bound,"Historical live text limit");return s;
}
bool schema(const Value& v){
    const auto* p=v.find("schema");if(!p)return false;
    return p->string()=="camarodiag-j1979-live-v1"||p->string()=="camarodiag-j1979-legacy-live-v1";
}
const Value& unwrap(const Value& v){
    if(schema(v))return v;
    const Value* found=nullptr;
    for(auto k:{"j1979Live","j1979_live","liveReport","live"}){
        const auto* p=v.find(k);
        if(p&&!p->null()&&schema(*p)){require(!found,"Ambiguous historical live wrapper");found=p;}
    }
    require(found,"Missing historical live report schema");return *found;
}
void reject_historical_claims(const Value& v){
    for(auto k:{"physical_vehicle_verified","whole_vehicle_coverage_verified","authenticated","permits_programming"})
        require(!boolean(v,k),"Unsupported historical live provenance assertion");
}
std::vector<unsigned> pids(const Value& v){
    std::vector<unsigned> out;
    if(const auto* s=std::get_if<std::string>(&v.data)){
        constexpr std::string_view alphabet="ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
        require(s->size()<=44&&s->size()%4==0,"Invalid historical driver PID vector");
        for(std::size_t i=0;i<s->size();i+=4){
            unsigned word=0,padding=0;
            for(unsigned j=0;j<4;++j){
                word<<=6;
                if((*s)[i+j]=='='){require(i+4==s->size()&&j>=2,"Invalid driver PID padding");++padding;}
                else{const auto n=alphabet.find((*s)[i+j]);require(n!=std::string_view::npos&&!padding,"Invalid driver PID base64");word|=static_cast<unsigned>(n);}
            }
            require(!padding||!(word&((1u<<(padding*8))-1)),"Noncanonical driver PID padding");
            for(unsigned j=0;j<3-padding;++j)out.push_back((word>>(16-8*j))&255);
        }
    }else for(const auto& n:array(v,32))out.push_back(bounded(n,1,255));
    require(!out.empty()&&out.size()<=32,"Historical live PID selection limit");
    std::set<unsigned> seen;
    for(auto p:out)require(p&&p%32!=0&&seen.insert(p).second,"Duplicate or nondata live PID");
    return out;
}
HistoricalLiveRow row(const Value& v,bool sample){
    HistoricalLiveRow r{};
    r.original=&v;r.sample=sample;
    r.phase=field(v,"phase").string();
    r.status=field(v,"status").string();
    require(r.status=="PASSED"||r.status=="RAW"||r.status=="NEGATIVE"||r.status=="TIMEOUT"||
        r.status=="FAILED"||r.status=="NOT_TESTED","Invalid historical live observation status");
    r.detail=text(optional(v,"detail"),1024);
    r.start=bounded(field(v,"started_elapsed_ms"),0,max_time);
    r.end=bounded(field(v,"elapsed_ms"),r.start,max_time);
    r.duration=bounded(field(v,"duration_ms"),0,max_time);
    require(std::abs(static_cast<std::int64_t>(r.end-r.start)-r.duration)<=2,"Inconsistent live exchange duration");
    r.request=bytes(field(v,"request_hex"),2);
    require(r.request.size()==2&&(r.request[0]==1||r.request==Bytes{9,2}),"Historical live contains non-read request");
    const auto& response=optional(v,"response_hex");
    if(!response.null()){
        r.response=bytes(response,4095);require(!r.response.empty(),"Empty historical live response");
    }
    // An observation that timed out has no application payload. A late
    // payload can be kept on a NOT_TESTED row, never as a successful value
    // or as a purported timeout with a correlated response.
    require(r.status!="TIMEOUT"||r.response.empty(),"Historical timeout claims a response payload");
    if(sample){
        r.cycle=bounded(field(v,"cycle"),1,1000);
        r.pid=bounded(field(v,"pid"),1,255);
    }
    return r;
}
unsigned priority(std::string_view phase){
    if(phase=="FINAL_VIN")return 2;
    if(phase=="SAMPLE")return 1;
    return 0;
}
bool accepted(const HistoricalLiveRow& r){return r.status=="PASSED"||r.status=="RAW";}
cd::j1979::Observation observation(const HistoricalLiveRow& r){
    return {r.request,r.response,accepted(r),!r.sample};
}
std::string application(const HistoricalLiveRow& r,bool raw_only,bool legacy){
    const auto& q=r.request;const auto& b=r.response;
    if(b.size()==3&&b[0]==0x7f&&b[1]==q[0]&&b[2]&&b[2]!=0x78)return "NEGATIVE";
    if(b.size()<3||b[0]!=q[0]+0x40||b[1]!=q[1])return {};
    if(raw_only&&r.sample)return b.size()<=(legacy?7u:4095u)?"RAW":"";
    if(q[0]==9)return b.size()==20&&b[2]==1&&cd_j1979_native_vin(
        reinterpret_cast<const char*>(b.data()+3),17)?"PASSED":"";
    if(legacy&&b.size()>7)return {};
    const unsigned pid=q[1];const auto size=b.size()-2;
    if(pid%32==0)return size==4&&!(pid==224&&(b.back()&1))?"PASSED":"";
    if(cd::j1979::trim_pid(pid)){
        if(size!=1&&size!=2)return {};
        return pid<0x55&&size==1?"PASSED":"RAW";
    }
    // Archive v1 classification is deliberately separate from the expanded
    // current scalar catalogue. A known modern decoder does not change the
    // recorded RAW status of a historically untyped response.
    constexpr auto one=std::to_array<unsigned>({4,5,6,7,8,9,10,11,13,14,15,17,19,29,
        44,45,46,47,48,51,69,70,71,72,73,74,75,76,82,90,91,92,97,98});
    constexpr auto two=std::to_array<unsigned>({12,16,31,33,34,35,49,50,60,61,62,63,66,67,
        68,77,78,83,84,89,93,94,99});
    const auto width=pid==1||pid==0xa6?4u:std::binary_search(one.begin(),one.end(),pid)?1u:
        std::binary_search(two.begin(),two.end(),pid)?2u:0u;
    return width?(size==width?"PASSED":""):"RAW";
}
struct Signal {unsigned pid;std::string name,unit;std::uint64_t encoded;double number;};
std::optional<Signal> scalar(const HistoricalLiveRow& r,const cd::j1979::ScalingContext* ctx){
    j1979_measurement m{};
    if(!j1979_measurement_decode(r.request.data(),r.request.size(),r.response.data(),r.response.size(),&m))return {};
    const unsigned pid=r.request[1];double n=m.number;
    if(cd::j1979::dependency(pid)&&ctx){
        const auto s=cd::j1979::scale(observation(r),*ctx);
        if(!s||s->signals.size()!=1||!s->signals[0].number)return {};
        n=*s->signals[0].number;
    }else if(!m.interpreted){
        const auto a=r.response[2];
        if(pid==0x0b)n=a;
        else if(pid==0x10)n=(unsigned(a)*256+r.response[3])/100.0;
        else if(pid==0x44)n=(unsigned(a)*256+r.response[3])/32768.0;
        else if(pid>=6&&pid<=9)n=(int(a)-128)*100.0/128;
        else return {};
    }
    return Signal{pid,m.name,m.unit,0,n};
}
std::optional<std::vector<Signal>> multi(const HistoricalLiveRow& r,const cd::j1979::ScalingContext* ctx,
    const cd::j1979::Layout* layout){
    std::vector<Signal> out;
    if(layout&&cd::j1979::trim_pid(r.pid)){
        const auto t=cd::j1979::trims(observation(r),*layout);
        if(!t)return {};
        for(const auto& s:t->signals)if(s.number)out.push_back({r.pid,s.name,"%",s.raw,*s.number});
        return out;
    }
    const auto decoded=ctx?cd::j1979::multi_signal(observation(r),ctx):
        cd::j1979::historical_multi_signal(observation(r));
    if(!decoded)return {};
    if(cd::j1979::status_width(r.pid)&&!cd::j1979::status_record(observation(r)))return {};
    for(const auto& s:decoded->signals){
        if(!s.number)return {};
        out.push_back({r.pid,std::string(s.name),std::string(s.unit),s.raw,*s.number});
    }
    return out;
}
Value signal_json(const Signal& s){
    return obj({{"pid",num(s.pid)},{"name",str(s.name)},{"unit",str(s.unit)},
        {"raw_encoded",num(s.encoded)},{"number",real(s.number)}});
}
void exact(const Value& a,const Value& b,std::string_view k={}){
    require(compare(a,b,k),"Historical live declared field differs from replay");
}
void fields_equal(const Value& saved,const Value& rebuilt){
    for(const auto& [k,v]:rebuilt.object())exact(optional(saved,k),v,k);
}
bool absent_signals(const Value& v){return v.null()||v.array().empty();}
struct Statistics {
    std::string name,unit;
    unsigned count{},last_ms{};
    double minimum{},maximum{},last{};
    long double sum{};
    void add(const Signal& s,unsigned elapsed){
        require(std::isfinite(s.number)&&(!count||(name==s.name&&unit==s.unit)),"Historical live signal changes definition");
        name=s.name;unit=s.unit;
        minimum=count?std::min(minimum,s.number):s.number;maximum=count?std::max(maximum,s.number):s.number;
        ++count;sum+=s.number;last=s.number;last_ms=elapsed;
    }
    Object fields()const{
        return {{"name",count?str(name):Value{}},{"unit",count?str(unit):Value{}},
            {"minimum",count?real(minimum):Value{}},{"maximum",count?real(maximum):Value{}},
            {"mean",count?real(static_cast<double>(sum/count)):Value{}},{"last_verified_value",count?real(last):Value{}},
            {"last_verified_elapsed_ms",count?num(last_ms):Value{}}};
    }
};
struct PidStats{
    std::map<std::string,unsigned> counts;
    Statistics stat;
    unsigned attempts{};
    Value json(unsigned pid)const{
        auto fields=stat.fields();Object c;
        for(const auto& [k,n]:counts)c.emplace(k,num(n));
        fields.emplace("pid",num(pid));fields.emplace("attempted",num(attempts));
        fields.emplace("status_counts",obj(std::move(c)));return obj(std::move(fields));
    }
};
Value scale_json(const cd::j1979::ScalingContext& ctx){
    Array out;
    for(const auto& [pid,r]:std::array<std::pair<unsigned,cd::j1979::Range>,2>{{{0x4f,ctx.pid4f},{0x50,ctx.pid50}}}){
        const auto state=r.state==cd::j1979::RangeState::ecu_configuration?"ECU_CONFIGURATION":
            r.state==cd::j1979::RangeState::default_unsupported?"DEFAULT_UNSUPPORTED":"UNVERIFIED";
        out.push_back(obj({{"pid",num(pid)},{"state",str(state)},
            {"data_hex",r.state==cd::j1979::RangeState::ecu_configuration?str(legacy::hex(r.data)):Value{}}}));
    }
    return arr(std::move(out));
}
Value layout_json(const cd::j1979::Layout& l){
    const auto state=l.state==cd::j1979::LayoutState::verified?"VERIFIED":
        l.state==cd::j1979::LayoutState::not_advertised?"NOT_ADVERTISED_BY_SELECTED_ECU":"UNVERIFIED";
    return obj({{"state",str(state)},{"raw_encoded",l.value?num(*l.value):Value{}}});
}
class Replay {
    HistoricalLive& out_;
    const Value& body_;
    std::vector<HistoricalLiveRow>& rows_;
    std::map<unsigned,PidStats> stats_;
    std::map<std::pair<unsigned,std::string>,Statistics> channels_;
    std::set<unsigned> advertised_,required_configs_;
    std::vector<cd::j1979::Observation> context_rows_;
    std::vector<unsigned> configs_;
    Array clean_,pages_;
    bool scaling_{},layout_{},layout_attempted_{},inventory_complete_{},terminal_{},final_{},inventory_closed_{};
    unsigned sample_index_{},next_page_{},last_end_{},identity_count_{};
    std::optional<unsigned> last_start_,last_identity_;
    std::string identity_,initial_;
    cd::j1979::Context context()const{return cd::j1979::derive_context(context_rows_);}
    bool scaling_verified()const{
        const auto c=context();
        for(auto pid:required_configs_)if((pid==0x4f?c.scaling.pid4f:c.scaling.pid50).state==cd::j1979::RangeState::unverified)
            return false;
        return true;
    }
    bool selected_supported()const{
        return std::all_of(out_.pids.begin(),out_.pids.end(),[&](auto p){return advertised_.contains(p);});
    }
    void sample(const HistoricalLiveRow& r){
        require(r.phase=="SAMPLE"&&identity_==out_.vin&&selected_supported()&&!final_,
            "Historical sample before identity or PID admission");
        const unsigned cycle=sample_index_/out_.pids.size()+1,pid=out_.pids[sample_index_%out_.pids.size()];
        require(cycle<=out_.cycles&&r.cycle==cycle&&r.pid==pid&&r.request==Bytes{1,static_cast<std::uint8_t>(pid)},
            "Historical sample order differs");
        if(sample_index_%out_.pids.size()==0){
            require(!last_start_||r.start+2>=*last_start_+out_.interval,"Historical cycle starts too early");
            require(last_identity_&&r.start>=*last_identity_&&r.start-*last_identity_<=30002,"Historical periodic VIN missing");
            last_start_=r.start;
        }
        if(layout_)require(!advertised_.contains(0x1d)||layout_attempted_,"Sample before trim admission");
        if(scaling_)require(scaling_verified(),"Sample before scaling admission");
        auto& st=stats_.at(pid);++st.attempts;++st.counts[r.status];
        const auto& saved=*r.original;
        const auto& measured=optional(saved,"measurement");
        const auto& signals=optional(saved,"multi_signals");
        std::optional<Signal> m;std::optional<std::vector<Signal>> channels;
        const auto c=context();
        if(out_.raw_only){
            require(measured.null()&&absent_signals(signals)&&r.status!="PASSED","Raw-only sample has interpreted value");
            if(r.status=="RAW")require(r.detail=="RAW_UNINTERPRETED","Missing historical raw interpretation marker");
        }else if(accepted(r)&&(cd::j1979::multi_width(pid)||(layout_&&cd::j1979::trim_pid(pid)))){
            channels=multi(r,scaling_?&c.scaling:nullptr,layout_?&c.layout:nullptr);
            require(channels&&measured.null()&&!signals.null(),"Invalid historical multichannel sample");
            require(array(signals,10).size()==channels->size(),"Historical signal count differs");
            for(std::size_t i=0;i<channels->size();++i){
                const auto& signal=channels->at(i);
                fields_equal(signals.array()[i],signal_json(signal));
                channels_[{pid,signal.name}].add(signal,r.end);
            }
        }else if(r.status=="PASSED"){
            m=scalar(r,scaling_?&c.scaling:nullptr);
            require(m&&!measured.null()&&absent_signals(signals),"Invalid historical scalar sample");
            fields_equal(measured,obj({{"name",str(m->name)},{"unit",str(m->unit)},{"number",real(m->number)}}));
            st.stat.add(*m,r.end);
        }else require(r.status!="RAW"&&measured.null()&&absent_signals(signals),"Missing sample claims engineering value");
        Array projected;
        if(channels)for(const auto& s:*channels)projected.push_back(signal_json(s));
        Object item{{"cycle",num(cycle)},{"pid",num(pid)},{"elapsed_ms",num(r.end)},{"status",str(r.status)},
            {"number",m?real(m->number):Value{}},{"unit",m?str(m->unit):Value{}},
            {"multi_signals",channels?arr(std::move(projected)):Value{}}};
        if(out_.raw_only)item.emplace("response_hex",r.response.empty()?Value{}:str(legacy::hex(r.response)));
        clean_.push_back(obj(std::move(item)));++sample_index_;
    }
    void admission(const HistoricalLiveRow& r,std::size_t index){
        const auto& saved=*r.original;
        require(optional(saved,"measurement").null()&&absent_signals(optional(saved,"multi_signals")),
            "Historical live admission claims measurement");
        require(r.status!="RAW"||(r.phase=="SCALING"&&scaling_),"Unexpected raw admission");
        const auto& q=r.request;
        if(r.phase=="INITIAL_VIN"||r.phase=="PERIODIC_VIN"||r.phase=="FINAL_VIN"){
            require(q==Bytes{9,2},"Unexpected historical VIN request");
            if(r.phase=="INITIAL_VIN")require(index==0&&!identity_count_,"Duplicate or late initial VIN");
            else{
                require(identity_==out_.vin&&selected_supported()&&sample_index_%out_.pids.size()==0&&!final_,
                    "Historical identity recheck outside cycle boundary");
                if(r.phase=="FINAL_VIN"){require(sample_index_==out_.cycles*out_.pids.size(),"Early final VIN");final_=true;}
            }
            identity_=r.status=="PASSED"?std::string(r.response.begin()+3,r.response.end()):"";
            if(r.phase=="INITIAL_VIN")initial_=identity_;
            ++identity_count_;
            if(identity_!=out_.vin)terminal_=true;else last_identity_=r.end;
        }else if(r.phase=="INVENTORY"){
            require(identity_==out_.vin&&!sample_index_&&!final_&&!inventory_complete_&&next_page_<=224&&!inventory_closed_&&
                q==Bytes{1,static_cast<std::uint8_t>(next_page_)}&&configs_.empty()&&!layout_attempted_,
                "Historical inventory page outside admitted sequence");
            context_rows_.push_back(observation(r));
            if(r.status=="PASSED"){
                const auto data=std::span(r.response).subspan(2);
                std::vector<unsigned> ids;
                for(unsigned i=0;i<31;++i)if(data[i/8]&(0x80u>>(i%8))){ids.push_back(next_page_+i+1);advertised_.insert(next_page_+i+1);}
                inventory_complete_=!(data.back()&1);
                pages_.push_back(obj({{"mode",num(1)},{"base",num(next_page_)},{"supported_ids",numbers(ids)},{"has_next_page",flag(!inventory_complete_)}}));
                next_page_+=32;
            }else{inventory_closed_=true;if(!selected_supported())terminal_=true;}
        }else if(r.phase=="SCALING"){
            // The native acquisition reads trim layout before scaling;
            // both are independent prerequisites. Preserve actual order
            // while requiring each configuration once and before samples.
            require(scaling_&&identity_==out_.vin&&!sample_index_&&!final_&&selected_supported()&&
                q[0]==1&&required_configs_.contains(q[1])&&advertised_.contains(q[1])&&
                (configs_.empty()||configs_.back()<q[1]),"Unexpected historical scaling request");
            if(accepted(r))require(r.response.size()==6&&(q[1]!=0x50||!(r.response[3]||r.response[4]||r.response[5])),
                "Malformed historical ECU scaling configuration");
            configs_.push_back(q[1]);context_rows_.push_back(observation(r));
        }else if(r.phase=="TRIM_LAYOUT"){
            require(layout_&&!layout_attempted_&&identity_==out_.vin&&!sample_index_&&!final_&&selected_supported()&&
                advertised_.contains(0x1d)&&q==Bytes{1,0x1d},"Unexpected historical trim layout request");
            layout_attempted_=true;context_rows_.push_back(observation(r));
        }else throw std::invalid_argument("Unexpected historical live admission phase");
    }
public:
    Replay(HistoricalLive& out,const Value& body,std::vector<HistoricalLiveRow>& rows):out_(out),body_(body),rows_(rows){
        scaling_=!optional(body,"scaling_configuration").null();layout_=!optional(body,"trim_layout").null();
        bool trims=false,secondary=false;
        for(auto pid:out_.pids){
            stats_.emplace(pid,PidStats{});
            if(!out_.raw_only){
                if(const auto d=cd::j1979::dependency(pid))required_configs_.insert(*d);
                trims=trims||cd::j1979::trim_pid(pid);secondary=secondary||(pid>=0x55&&pid<=0x58);
            }
        }
        require(!scaling_||!required_configs_.empty(),"Unexpected historical scaling configuration");
        require((!layout_||trims)&&(!secondary||layout_),"Missing or unexpected historical trim layout");
        context_rows_.reserve(rows.size());
    }
    Value run(bool rebuild_summary=false){
        std::size_t bytes=0;
        for(std::size_t i=0;i<rows_.size();++i){
            const auto& r=rows_[i];
            require(!terminal_&&r.start>=last_end_,"Historical live observation after terminal condition or overlap");
            last_end_=r.end;bytes+=r.response.size();
            require(bytes<=16u*1024u*1024u,"Historical live payload bound");
            if(accepted(r)||r.status=="NEGATIVE")
                require(application(r,out_.raw_only,out_.protocol.has_value())==r.status&&r.end<=out_.budget+1,
                    "Historical live response status or budget differs");
            if(r.sample)sample(r);else admission(r,i);
            if(r.status=="FAILED"||r.status=="NOT_TESTED")terminal_=true;
        }
        const auto c=context();
        Value scaling=scaling_?scale_json(c.scaling):Value{},layout=layout_?layout_json(c.layout):Value{};
        if(scaling_){
            const auto& saved=array(field(body_,"scaling_configuration"),2);require(saved.size()==2,"Missing historical scaling rows");
            for(std::size_t i=0;i<2;++i)fields_equal(saved[i],scaling.array()[i]);
        }
        if(layout_)fields_equal(field(body_,"trim_layout"),layout);
        exact(optional(body_,"observed_vin"),initial_.empty()?Value{}:str(initial_));
        exact(field(body_,"advertised_pids"),numbers(advertised_));
        if(const auto* page_claim=property(body_,"inventory_pages")){
            const auto& saved=array(*page_claim,8);
            require(saved.size()==pages_.size(),"Historical inventory page count differs");
            for(std::size_t i=0;i<saved.size();++i){
                const auto& actual=saved[i];const auto& expected=pages_[i];
                for(auto key:{"base","supported_ids","has_next_page"})exact(field(actual,key),expected.at(key),key);
                if(const auto* m=property(actual,"mode"))exact(*m,num(1),"mode");
            }
        }
        if(const auto* unverified=property(body_,"unverified_selected_pids")){
            std::vector<unsigned> missing;
            for(auto p:out_.pids)if(!advertised_.contains(p))missing.push_back(p);
            exact(*unverified,numbers(missing));
        }
        if(const auto* match=property(body_,"vin_match"))
            exact(*match,str(initial_.empty()?"UNVERIFIED":initial_==out_.vin?"MATCH":"MISMATCH"));
        if(const auto* cancelled=property(body_,"cancelled"))exact(*cancelled,flag(out_.stop=="CANCELLED"));
        if(const auto* omitted=property(body_,"not_executed"))
            exact(*omitted,arr({str("MODE_04_CLEAR"),str("MODE_08_CONTROL")}));
        require(field(body_,"inventory_complete").boolean()==inventory_complete_,"Historical inventory completion differs");
        require(out_.duration+2>=last_end_,"Historical recording ends before observation");
        const auto possible=sample_index_/out_.pids.size();
        require(out_.completed_cycles==possible||(!out_.completed&&terminal_&&sample_index_%out_.pids.size()==0&&
            possible>0&&out_.completed_cycles==possible-1),"Historical completed cycle count differs");
        Array summary,channel_summary;
        const Array empty;
        const auto& saved=rebuild_summary?empty:array(field(body_,"summary"),32);
        require(rebuild_summary||saved.size()==out_.pids.size(),"Missing historical PID summaries");
        bool has_measurement=false,all_raw=true;
        for(std::size_t i=0;i<out_.pids.size();++i){
            auto pid=out_.pids[i];auto& st=stats_.at(pid);
            auto r=st.json(pid);if(!rebuild_summary)fields_equal(saved[i],r);summary.push_back(std::move(r));
            has_measurement=has_measurement||st.stat.count;
            all_raw=all_raw&&st.counts.contains("RAW")&&st.counts.at("RAW")>0;
        }
        for(const auto& [k,st]:channels_){
            auto fields=st.fields();const auto attempts=stats_.at(k.first).attempts;
            fields.emplace("pid",num(k.first));fields.emplace("count",num(st.count));fields.emplace("attempted",num(attempts));
            fields.emplace("missing",num(attempts-st.count));channel_summary.push_back(obj(std::move(fields)));
        }
        const auto& claimed=optional(body_,"multi_signal_summary");
        if(!rebuild_summary&&(!claimed.null()||layout_||!channels_.empty())){
            const auto& rows=array(claimed,320);require(rows.size()==channel_summary.size(),"Historical channel summary count differs");
            for(std::size_t i=0;i<rows.size();++i)fields_equal(rows[i],channel_summary[i]);
        }
        out_.final_identity=final_&&identity_==out_.vin;
        if(out_.completed)require(out_.final_identity&&!terminal_&&out_.completed_cycles==out_.cycles&&
            (out_.raw_only?all_raw:has_measurement||!channels_.empty())&&out_.stop.empty(),"Historical completion not established");
        else require(!out_.stop.empty(),"Incomplete historical live report lacks stop reason");
        return obj({{"schema",str("camarodiag-j1979-live-inspection-v1")},{"verified",flag(true)},
            {"completed",flag(out_.completed)},{"declared_vin",str(out_.vin)},
            {"initial_vin",initial_.empty()?Value{}:str(initial_)},{"final_identity_verified",flag(out_.final_identity)},
            {"channel",out_.channel},{"requested_cycles",num(out_.cycles)},{"completed_cycles",num(out_.completed_cycles)},
            {"raw_only",flag(out_.raw_only)},{"selected_pids",numbers(out_.pids)},{"advertised_pids",numbers(advertised_)},
            {"inventory_complete",flag(inventory_complete_)},{"inventory_pages",arr(std::move(pages_))},{"summary",arr(std::move(summary))},
            {"multi_signal_summary",arr(std::move(channel_summary))},{"samples",arr(std::move(clean_))},
            {"trim_layout",layout},{"scaling_configuration",scaling},
            {"scaling_context_verified",flag(required_configs_.empty()||(scaling_&&scaling_verified()))},
            {"physical_vehicle_verified",flag(false)},{"authenticated",flag(false)},{"whole_vehicle_coverage_verified",flag(false)},
            {"stop_reason",out_.stop.empty()?Value{}:str(out_.stop)}});
    }
};
}
HistoricalLive inspect_historical_live(const json::Value& source,std::optional<std::string> expected){
    reject_historical_claims(source);
    const auto& root=unwrap(source);reject_historical_claims(root);
    const auto* inner=property(root,"result");const auto& body=inner?*inner:root;reject_historical_claims(body);
    if(const auto* kind=property(root,"source_kind");kind&&kind->string()=="LOCAL_STARTUP_FAILURE"){
        require(!boolean(root,"native_capture_replayed")&&optional(root,"source_capture_sha256").null()&&
            optional(root,"source_report_sha256").null()&&!field(body,"completed").boolean()&&
            field(body,"admission").array().empty()&&field(body,"observations").array().empty()&&
            field(body,"completed_cycles").unsigned_integer()==0&&field(body,"duration_ms").unsigned_integer()==0,
            "Local startup failure cannot claim acquisition evidence");
    }

    HistoricalLive out{};
    out.vin=field(body,"declared_vin").string();
    require(cd_j1979_native_vin(out.vin.data(),out.vin.size())&&(!expected||*expected==out.vin),"Historical live VIN differs from target");
    out.raw_only=boolean(body,"raw_only");
    out.pids=pids(field(body,"selected_pids"));
    out.cycles=bounded(field(body,"requested_cycles"),1,1000);
    require(out.pids.size()*out.cycles<=max_rows,"Historical live sample limit");
    out.completed_cycles=bounded(field(body,"completed_cycles"),0,out.cycles);
    out.interval=bounded(field(body,"interval_ms"),100,60000);
    out.budget=bounded(field(body,"budget_ms"),1,600000);
    out.duration=bounded(field(body,"duration_ms"),0,max_time);
    out.completed=field(body,"completed").boolean();
    out.stop=text(optional(body,"stop_reason"),1024);
    const bool legacy_format=root.at("schema").string()=="camarodiag-j1979-legacy-live-v1";
    if(legacy_format){
        require(!boolean(root,"physically_addressed"),"Legacy live falsely claims physical addressing");
        const auto& profile=optional(root,"expected_protocol");
        out.protocol=static_cast<legacy::Protocol>(bounded(profile.null()?field(root,"profile"):profile,1,5));
        out.source=address(field(root,"selected_response_source"));
        require(legacy::valid_source(out.source),"Invalid legacy selected source");
        out.legacy_driver=!optional(root,"legacy_variant").null();
        const auto& exchanges=field(root,"transport_exchanges").array();
        const bool observed_frame=std::any_of(exchanges.begin(),exchanges.end(),[](const auto& e){
            const auto* frames=property(e,"frames");return frames&&!frames->array().empty();
        });
        out.channel=obj({{"kind",str("legacy")},{"protocol",num(static_cast<unsigned>(*out.protocol))},
            {"source",num(out.source)},{"link_checksum_verified",flag(!out.legacy_driver&&observed_frame)}});
    }else{
        out.pair={address(field(root,"tx_can_id")),address(field(root,"rx_can_id"))};
        require(cd_j1979_native_physical_pair(out.pair.tx,out.pair.rx,out.pair.tx>0x7ff),"Invalid historical live CAN pair");
        out.channel=obj({{"kind",str("can")},{"tx",num(out.pair.tx)},{"rx",num(out.pair.rx)}});
    }
    if(!out.raw_only)for(auto p:out.pids){
        const auto width=cd::j1979::multi_width(p);
        require(cd::j1979::trim_pid(p)||width||j1979_measurement_width(static_cast<std::uint8_t>(p)),
            "Unknown numeric historical live PID");
        if(legacy_format)require(!width||*width<=5,"Historical numeric PID exceeds legacy width");
    }
    std::vector<HistoricalLiveRow> rows;
    const auto append=[&](const Array& source_rows,bool sample){
        unsigned previous=0;
        for(const auto& v:source_rows){
            auto r=row(v,sample);require(r.start>=previous,"Historical live group reordered");
            previous=r.end;rows.push_back(std::move(r));
        }
    };
    append(array(field(body,"admission"),max_admission),false);append(array(field(body,"observations"),max_rows),true);
    std::stable_sort(rows.begin(),rows.end(),[](const auto& a,const auto& b){
        return std::tuple(a.start,priority(a.phase),a.end)<std::tuple(b.start,priority(b.phase),b.end);
    });
    out.proof=Replay(out,body,rows).run();
    verify_live_transport(root,out,rows);
    auto fields=out.proof.object();fields.emplace("adapter_transcript_replayed",flag(out.adapter_replayed));
    out.proof=obj(std::move(fields));return out;
}
namespace {
// Single application formatter for independently replayed CAN and legacy captures.
Value rebuild_historical_live(HistoricalLive h,std::vector<HistoricalLiveRow> normalized,Object envelope,
    std::string_view capture_digest,std::string_view report_digest,bool expected_final){
    bool layout=false,scaling=false;
    for(auto pid:h.pids)if(!h.raw_only){
        layout=layout||cd::j1979::trim_pid(pid);
        scaling=scaling||cd::j1979::dependency(pid).has_value();
    }
    std::vector<cd::j1979::Observation> contexts;contexts.reserve(normalized.size());
    std::set<unsigned> advertised;
    bool inventory_complete=false;
    Array admission,samples,pages;
    for(auto& r:normalized){
        const bool sample=r.sample;
        if(r.phase=="CONTEXT"){
            if(r.request[1]==0x1d)r.phase="TRIM_LAYOUT";
            else if(r.request[1]==0x4f||r.request[1]==0x50)r.phase="SCALING";
            else throw std::invalid_argument("Native context has no historical live equivalent");
        }
        // Only positive native statuses can become a positive historical
        // classification; negative and missing responses keep their state.
        if(accepted(r)){
            r.status=application(r,h.raw_only,h.protocol.has_value());
            require(!r.status.empty(),"Native response has no historical application classification");
        }
        if(sample&&h.raw_only&&r.status=="RAW")r.detail="RAW_UNINTERPRETED";
        if(r.phase=="INVENTORY"&&r.status=="PASSED"){
            std::vector<unsigned> ids;
            for(unsigned bit=0;bit<31;++bit)if(r.response[2+bit/8]&(0x80u>>(bit%8))){
                const auto p=r.request[1]+bit+1;ids.push_back(p);advertised.insert(p);
            }
            inventory_complete=!(r.response.back()&1);
            pages.push_back(obj({{"mode",num(1)},{"base",num(r.request[1])},
                {"supported_ids",numbers(ids)},{"has_next_page",flag(!inventory_complete)}}));
        }
        if(r.phase=="INVENTORY"||r.phase=="TRIM_LAYOUT"||r.phase=="SCALING")
            contexts.push_back(observation(r));
    }
    const auto ctx=cd::j1979::derive_context(contexts);
    for(const auto& r:normalized){
        Object fields{{"phase",str(r.phase)},{"cycle",r.sample?num(r.cycle):Value{}},
            {"pid",r.sample?num(r.pid):Value{}},{"request_hex",str(legacy::hex(r.request))},
            {"response_hex",r.response.empty()?Value{}:str(legacy::hex(r.response))},
            {"started_elapsed_ms",num(r.start)},{"elapsed_ms",num(r.end)},{"duration_ms",num(r.duration)},
            {"status",str(r.status)},{"detail",r.detail.empty()?Value{}:str(r.detail)},
            {"measurement",Value{}},{"multi_signals",Value{}},{"application_evidence",Value{}}};
        if(accepted(r)||r.status=="NEGATIVE"){
            Object evidence{{"shape",str(r.status)}};
            if(r.status=="NEGATIVE")evidence.emplace("negative_response_code",num(r.response[2]));
            else if(r.request==Bytes{9,2})evidence.emplace("observed_vin",str(std::string(r.response.begin()+3,r.response.end())));
            else if(r.phase=="INVENTORY"){
                const auto it=std::find_if(pages.begin(),pages.end(),[&](const auto& p){return p.at("base").unsigned_integer()==r.request[1];});
                require(it!=pages.end(),"Historical inventory page missing");evidence.emplace("supported_page",*it);
            }else if(r.sample&&!h.raw_only){
                if(cd::j1979::multi_width(r.pid)||(layout&&cd::j1979::trim_pid(r.pid))){
                    const auto decoded=multi(r,scaling?&ctx.scaling:nullptr,layout?&ctx.layout:nullptr);
                    require(decoded.has_value(),"Native multichannel value has no historical equivalent");
                    Array values;for(const auto& signal:*decoded)values.push_back(signal_json(signal));
                    fields["multi_signals"]=arr(std::move(values));
                    if(cd::j1979::trim_pid(r.pid)&&decoded->size()<r.response.size()-2)
                        fields["detail"]=str("UPPER_BANK_UNVERIFIED");
                }else if(r.status=="PASSED"){
                    const auto decoded=scalar(r,scaling?&ctx.scaling:nullptr);
                    require(decoded.has_value(),"Native scalar has no historical equivalent");
                    fields["measurement"]=obj({{"mode",num(1)},{"pid",num(r.pid)},{"name",str(decoded->name)},
                        {"unit",str(decoded->unit)},{"number",real(decoded->number)}});
                    if(const auto original=scalar(r,nullptr))evidence.emplace("measurement",
                        obj({{"mode",num(1)},{"pid",num(r.pid)},{"name",str(original->name)},
                            {"unit",str(original->unit)},{"number",real(original->number)}}));
                }else throw std::invalid_argument("Native numeric PID has no historical interpretation");
            }
            fields["application_evidence"]=obj(std::move(evidence));
        }
        (r.sample?samples:admission).push_back(obj(std::move(fields)));
    }
    // A sealed native raw recording may complete with zero interpreted
    // channels (for example a valid sensor presence mask of zero). The
    // historical numeric contract must remain incomplete, while retaining
    // every original observation and the final identity check.
    if(h.completed&&!h.raw_only&&std::none_of(samples.begin(),samples.end(),[](const auto& sample){
        const auto& signals=sample.at("multi_signals");
        return !sample.at("measurement").null()||(!signals.null()&&!signals.array().empty());
    })){
        h.completed=false;h.stop="NO_VERIFIED_MEASUREMENT";
    }
    // A native mismatch keeps the actual raw VIN but omits its untrusted
    // identity from the summary. Recover the observed value from that row.
    Value observed;
    if(observed.null()&&!admission.empty()){
        const auto& first=admission.front();
        if(first.at("phase").string()=="INITIAL_VIN"&&first.at("status").string()=="PASSED"){
            const auto response=bytes(first.at("response_hex"),20);
            observed=str(std::string(response.begin()+3,response.end()));
        }
    }
    std::vector<unsigned> unverified;
    for(auto p:h.pids)if(!advertised.contains(p))unverified.push_back(p);
    Object body{{"protocol",str("SAE-J1979")},
        {"declared_vin",str(h.vin)},{"observed_vin",observed},
        {"vin_match",str(observed.null()?"UNVERIFIED":observed.string()==h.vin?"MATCH":"MISMATCH")},
        {"raw_only",flag(h.raw_only)},{"selected_pids",numbers(h.pids)},{"advertised_pids",numbers(advertised)},
        {"inventory_pages",arr(std::move(pages))},{"inventory_complete",flag(inventory_complete)},
        {"unverified_selected_pids",numbers(unverified)},{"requested_cycles",num(h.cycles)},
        {"completed_cycles",num(h.completed_cycles)},{"interval_ms",num(h.interval)},{"budget_ms",num(h.budget)},
        {"duration_ms",num(h.duration)},{"admission",arr(std::move(admission))},{"observations",arr(std::move(samples))},
        {"trim_layout",layout?layout_json(ctx.layout):Value{}},{"scaling_configuration",scaling?scale_json(ctx.scaling):Value{}},
        {"completed",flag(h.completed)},{"stop_reason",h.stop.empty()?Value{}:str(h.stop)},
        {"cancelled",flag(h.stop=="CANCELLED")},{"physical_vehicle_verified",flag(false)},
        {"whole_vehicle_coverage_verified",flag(false)},{"authenticated",flag(false)},{"permits_programming",flag(false)},
        {"not_executed",arr({str("MODE_04_CLEAR"),str("MODE_08_CONTROL")})},
        {"native_capture_replayed",flag(!capture_digest.empty())},{"source_capture_sha256",capture_digest.empty()?Value{}:str(capture_digest)},
        {"source_report_sha256",report_digest.empty()?Value{}:str(report_digest)}};
    // Reuse exactly the inspector's accounting and validation. Only the two
    // summaries are generated instead of compared on the first pass.
    for(auto& [key,value]:envelope)require(body.emplace(key,std::move(value)).second,"Historical envelope collides with application field");
    auto document=obj(std::move(body));
    std::vector<HistoricalLiveRow> rows;
    for(const auto& v:document.at("admission").array())rows.push_back(row(v,false));
    for(const auto& v:document.at("observations").array())rows.push_back(row(v,true));
    std::stable_sort(rows.begin(),rows.end(),[](const auto& a,const auto& b){
        return std::tuple(a.start,priority(a.phase),a.end)<std::tuple(b.start,priority(b.phase),b.end);
    });
    const auto rebuilt=Replay(h,document,rows).run(true);
    body=document.object();body.emplace("summary",rebuilt.at("summary"));
    body.emplace("multi_signal_summary",rebuilt.at("multi_signal_summary"));
    document=obj(std::move(body));
    const auto final=inspect_historical_live(document,h.vin);
    require(final.completed==h.completed&&final.final_identity==expected_final,
        "Historical export differs from reconstructed terminal or native identity");
    return document;
}
}
json::Value historical_socket_live(std::span<const std::uint8_t> capture,Pair pair,std::string_view vin){
    constexpr std::size_t limit=64u*1024u*1024u;
    require(!capture.empty()&&capture.size()<=limit,"Bounded original SCJ/1 capture required");
    const auto journal=cd::socketcampaign::decode(capture,false);
    require(journal.terminal&&!journal.torn&&journal.plan.operation==cd::socketcampaign::Operation::live&&
        journal.plan.tx==pair.tx&&journal.plan.rx==pair.rx&&journal.plan.vin==vin,
        "Original live SCJ/1 scope differs");
    const auto replay=cd::socketcampaign::replay(journal);
    require(!replay.prefix&&!replay.pending_exchange&&!replay.report.empty(),"Sealed live SCJ/1 replay required");
    const auto native=json::parse_report(replay.report,limit);
    const auto verified=inspect_native_live(native,pair,vin);
    require(verified.completed==replay.completed,"Native campaign completion differs from journal");
    HistoricalLive h{};h.vin=vin;h.pair=pair;h.raw_only=journal.plan.raw_recording_only;
    h.cycles=journal.plan.cycles;h.completed_cycles=verified.cycles;
    h.interval=journal.plan.interval_ms;h.budget=journal.plan.budget_ms;
    h.duration=bounded(native.at("duration_ms"),0,max_time);
    h.completed=verified.completed;h.stop=verified.stop_reason;
    for(auto p:journal.plan.pids)h.pids.push_back(p);
    h.channel=obj({{"kind",str("can")},{"tx",num(pair.tx)},{"rx",num(pair.rx)}});
    const auto& steps=native.at("steps").array();
    // Historical numeric archives cannot express the native rule that all
    // values remain unattributed until the final VIN succeeds. Preserve
    // the original journal instead of fabricating a compatible result.
    require(h.raw_only||verified.final_identity||std::none_of(steps.begin(),steps.end(),[](const auto& step){
        return step.at("phase").string()=="SAMPLE"&&step.at("status").string()=="RAW";
    }),"Final VIN unverified: use native report, not historical numeric export");
    std::vector<HistoricalLiveRow> normalized;normalized.reserve(steps.size());
    for(const auto& step:steps){
        const bool sample=step.at("phase").string()=="SAMPLE";
        auto r=row(step,false);r.sample=sample;
        if(sample){r.pid=r.request[1];r.cycle=bounded(step.at("cycle"),1,1000);}
        normalized.push_back(std::move(r));
    }
    return rebuild_historical_live(h,std::move(normalized),
        {{"schema",str("camarodiag-j1979-live-v1")},{"scope",str("PHYSICAL_SELECTED_ECU_LIVE")},
         {"transport",str("LINUX_SOCKETCAN_ISOTP")},{"interface",native.at("interface")},
         {"tx_can_id",native.at("tx_can_id")},{"rx_can_id",native.at("rx_can_id")}},
        cd::socketcampaign::sha256(capture),cd::socketcampaign::sha256(replay.report),verified.final_identity);
}
json::Value historical_legacy_live(std::span<const std::uint8_t> original,legacy::Protocol protocol,
    unsigned source,std::string_view vin){
    require(!original.empty()&&original.size()<=legacy::journal_max_bytes,"Bounded original legacy live evidence required");
    legacy::Data extracted;
    auto capture=original;
    bool journal=false;
    if(original.size()>=3&&original[0]=='L'&&original[1]=='J'){
        const auto evidence=legacy::inspect_journal(original,protocol,source,vin);
        require(evidence.kind==legacy::JournalKind::live&&evidence.terminal&&!evidence.torn_bytes,
            "Sealed original legacy live journal required");
        extracted=evidence.capture;capture=extracted;journal=true;
    }
    const auto native=legacy::inspect_live_capture(capture,protocol,source,vin);
    require(native.plan.raw_only||native.identity_rechecked||
        std::none_of(native.samples.begin(),native.samples.end(),[](const auto& s){return s.status=="PASSED";}),
        "Final VIN unverified: retain original legacy report instead of attributed historical values");
    HistoricalLive h{};h.vin=vin;h.protocol=protocol;h.source=source;
    h.raw_only=native.plan.raw_only;h.cycles=native.plan.cycles;h.completed_cycles=native.completed_cycles;
    h.interval=native.plan.interval_ms;h.budget=native.plan.budget_ms;h.duration=native.duration_ms;
    h.completed=native.completed;h.stop=native.error;
    for(auto p:native.plan.pids)h.pids.push_back(p);
    h.channel=obj({{"kind",str("legacy")},{"protocol",num(static_cast<unsigned>(protocol))},
        {"source",num(source)},{"link_checksum_verified",flag(true)}});
    std::vector<HistoricalLiveRow> normalized;
    normalized.reserve(native.trace.size());
    Array transport;
    std::optional<unsigned> observed_protocol;
    std::size_t sample_index=0;
    const auto phase=[](legacy::LivePhase p)->std::string{
        switch(p){
        case legacy::LivePhase::initial:return "INITIAL_VIN";
        case legacy::LivePhase::periodic:return "PERIODIC_VIN";
        case legacy::LivePhase::final:return "FINAL_VIN";
        case legacy::LivePhase::inventory:return "INVENTORY";
        case legacy::LivePhase::context:return "CONTEXT";
        case legacy::LivePhase::sample:return "SAMPLE";
        }
        throw std::invalid_argument("Unknown original legacy phase");
    };
    const auto absent_status=[](legacy::FreezeOutcome outcome)->std::string{
        switch(outcome){
        case legacy::FreezeOutcome::received:case legacy::FreezeOutcome::timeout:return "TIMEOUT";
        case legacy::FreezeOutcome::transport:return "FAILED";
        case legacy::FreezeOutcome::budget:case legacy::FreezeOutcome::cancelled:case legacy::FreezeOutcome::late:return "NOT_TESTED";
        }
        throw std::invalid_argument("Unknown original legacy outcome");
    };
    const auto negative=[](const Bytes& payload,unsigned mode){
        return payload.size()==3&&payload[0]==0x7f&&payload[1]==mode&&payload[2]&&payload[2]!=0x78;
    };
    // A logical VIN row corresponds to several actual headered exchanges.
    // WAIT is a scheduler event, not an ECU query: it remains in LLR/LJ.
    for(std::size_t i=0;i<native.trace.size();){
        const auto& first=native.trace[i];
        if(first.exchange.command=="WAIT"){++i;continue;}
        const bool identity=first.phase==legacy::LivePhase::initial||
            first.phase==legacy::LivePhase::periodic||first.phase==legacy::LivePhase::final;
        std::size_t end=i+1;
        if(identity)while(end<native.trace.size()&&native.trace[end].phase==first.phase&&
            native.trace[end].cycle==first.cycle)++end;
        HistoricalLiveRow row{};
        row.phase=phase(first.phase);row.start=first.started_ms;row.end=native.trace[end-1].ended_ms;
        row.duration=row.end-row.start;row.sample=first.phase==legacy::LivePhase::sample;
        row.cycle=first.cycle;row.request=identity?Bytes{9,2}:legacy::unhex(first.exchange.command);
        require(row.request.size()==2,"Invalid original legacy live application request");
        row.pid=row.sample?row.request[1]:0;
        row.status="TIMEOUT";
        bool positive_chain=true;
        for(std::size_t j=i;j<end;++j){
            const auto& x=native.trace[j].exchange;
            const auto outcome=x.outcome;
            const bool probe=x.command=="ATDPN";
            std::string status=absent_status(outcome);
            Array frames,selected_hex;
            std::vector<Bytes> selected;
            Value probe_value;
            if(probe){
                if(outcome==legacy::FreezeOutcome::received){
                    const auto actual=legacy::fixed_protocol(x.raw);
                    if(actual){
                        observed_protocol=static_cast<unsigned>(*actual);probe_value=num(*observed_protocol);
                    }
                    status=actual==protocol?"PASSED":"FAILED";
                }
            }else if(!x.raw.empty()||outcome==legacy::FreezeOutcome::received){
                try{
                    for(const auto& frame:legacy::frames(protocol,x.command,x.raw)){
                        const std::array<std::uint8_t,1> addr{static_cast<std::uint8_t>(frame.source)};
                        frames.push_back(obj({{"source",str(legacy::hex(addr))},{"raw_hex",str(legacy::hex(frame.raw))},
                            {"payload_hex",str(legacy::hex(frame.payload))}}));
                        if(frame.source==source){selected.push_back(frame.payload);selected_hex.push_back(str(legacy::hex(frame.payload)));}
                    }
                    if(outcome==legacy::FreezeOutcome::received&&!selected.empty()){
                        const auto command=legacy::unhex(x.command);
                        status=selected.size()==1&&negative(selected.front(),command[0])?"NEGATIVE":"CORRELATED";
                    }
                }catch(const std::invalid_argument&){
                    frames.clear();selected.clear();selected_hex.clear();status="FAILED";
                }
            }
            if(identity){
                const auto offset=j-i;
                bool accepted_step=false;
                if(outcome==legacy::FreezeOutcome::received){
                    if(offset==0)accepted_step=selected.size()==1&&selected[0].size()==6&&selected[0][0]==0x41&&selected[0][1]==0;
                    else if(offset==1)accepted_step=probe&&status=="PASSED";
                    else if(offset==2)accepted_step=selected.size()==1&&legacy::vin_support_page(selected[0]);
                    else if(offset==3)accepted_step=selected.size()==1&&legacy::vin_fragment_count(selected[0]);
                    else if(offset==4){
                        if(const auto decoded=legacy::normalized_vin(selected);decoded&&positive_chain){
                            row.response={0x49,2,1};row.response.insert(row.response.end(),decoded->begin(),decoded->end());
                            row.status="PASSED";accepted_step=true;
                        }
                    }
                    if(accepted_step)status="PASSED";
                    else if(status=="NEGATIVE"&&positive_chain&&offset>=2){
                        row.response=selected.front();row.status="NEGATIVE";
                    }else if(status=="CORRELATED")status="FAILED";
                }
                positive_chain=positive_chain&&accepted_step;
                if(row.status!="PASSED"&&row.status!="NEGATIVE"&&!positive_chain){
                    row.status=status=="TIMEOUT"?"TIMEOUT":status=="NOT_TESTED"?"NOT_TESTED":"FAILED";
                    row.detail=native.error.empty()?"VIN_UNVERIFIED":native.error;
                }
            }else if(row.sample){
                require(sample_index<native.samples.size(),"Missing replayed legacy sample");
                const auto& sample=native.samples[sample_index++];
                require(sample.cycle==row.cycle&&sample.pid==row.pid&&sample.elapsed_ms==row.end,
                    "Legacy sample differs from original exchange");
                row.status=sample.status;row.detail=sample.detail;row.response=sample.response;
                if(row.status=="PASSED"||row.status=="RAW")status="CORRELATED";
            }else if(outcome==legacy::FreezeOutcome::received&&selected.size()==1){
                row.response=selected.front();
                row.status=application(row,h.raw_only,true);
                if(row.status.empty()){row.status="FAILED";row.detail="INVALID_APPLICATION_RESPONSE";status="FAILED";}
            }else{
                row.status=status=="CORRELATED"?"FAILED":status;
                if(row.status!="PASSED")row.detail=native.error.empty()?"NO_SELECTED_RESPONSE":native.error;
            }
            Object item{{"logical_query",num(normalized.size())},{"request_hex",str(x.command)},
                {"raw_response",x.raw.empty()&&outcome!=legacy::FreezeOutcome::received?Value{}:str(x.raw)},
                {"frames",arr(std::move(frames))},{"selected_records_hex",arr(std::move(selected_hex))},
                {"status",str(status)},{"detail",status=="FAILED"&&!native.error.empty()?str(native.error):Value{}},
                {"started_elapsed_ms",num(native.trace[j].started_ms)},{"elapsed_ms",num(native.trace[j].ended_ms)},
                {"transmission_attempted",flag(x.attempted)}};
            if(probe)item.emplace("observed_protocol",probe_value);
            transport.push_back(obj(std::move(item)));
        }
        normalized.push_back(std::move(row));i=end;
    }
    require(sample_index==native.samples.size(),"Legacy historical export omitted samples");
    const std::array<std::uint8_t,1> source_bytes{static_cast<std::uint8_t>(source)};
    Array others;for(auto id:native.other_sources){
        const std::array<std::uint8_t,1> addr{static_cast<std::uint8_t>(id)};others.push_back(str(legacy::hex(addr)));
    }
    std::string operating_context;
    const auto report=legacy::live_report(native,&operating_context);
    return rebuild_historical_live(h,std::move(normalized),
        {{"schema",str("camarodiag-j1979-legacy-live-v1")},{"scope",str("FUNCTIONAL_SELECTED_RESPONSE_LIVE")},
         {"transport",str("ELM_SERIAL_LEGACY_HEADERED")},{"physically_addressed",flag(false)},
         {"expected_protocol",num(static_cast<unsigned>(protocol))},{"observed_protocol",observed_protocol?num(*observed_protocol):Value{}},
         {"protocol_name",str(legacy::name(protocol))},{"selected_response_source",str(legacy::hex(source_bytes))},
         {"other_response_sources",arr(std::move(others))},{"response_attribution",str("CHECKSUM_VERIFIED_LEGACY_HEADER")},
         {"response_hex_representation",str("NORMALIZED_APPLICATION_PAYLOAD")},{"transport_exchanges",arr(std::move(transport))},
         {"source_kind",str(journal?"LJ/1":"LLR/1")},{"original_capture_sha256",str(cd::socketcampaign::sha256(capture))},
         {"operating_context",json::parse_report(operating_context,legacy::journal_max_bytes)}},
        cd::socketcampaign::sha256(original),cd::socketcampaign::sha256(report),native.identity_rechecked);
}
json::Value historical_live_startup_failure(const HistoricalLive& approved,std::string_view label){
    require(!approved.completed&&!approved.completed_cycles&&!approved.duration&&
        (approved.stop=="TRANSPORT_UNAVAILABLE"||approved.stop=="CANCELLED"||approved.stop=="ADAPTER_CONFIGURATION_FAILED"),
        "Only a pre-acquisition startup failure can omit the original capture");
    require(!label.empty()&&label.size()<=4096&&label.find('\0')==std::string_view::npos,"Invalid local transport label");
    auto h=approved;
    Object envelope{{"source_kind",str("LOCAL_STARTUP_FAILURE")}};
    if(h.protocol){
        const std::array<std::uint8_t,1> addr{static_cast<std::uint8_t>(h.source)};
        require(legacy::valid_protocol(*h.protocol)&&legacy::valid_source(h.source),"Invalid selected legacy startup scope");
        h.channel=obj({{"kind",str("legacy")},{"protocol",num(static_cast<unsigned>(*h.protocol))},
            {"source",num(h.source)},{"link_checksum_verified",flag(false)}});
        envelope.emplace("schema",str("camarodiag-j1979-legacy-live-v1"));
        envelope.emplace("scope",str("FUNCTIONAL_SELECTED_RESPONSE_LIVE"));
        envelope.emplace("transport",str("ELM_SERIAL_LEGACY_HEADERED"));
        envelope.emplace("port",str(label));
        envelope.emplace("physically_addressed",flag(false));
        envelope.emplace("expected_protocol",num(static_cast<unsigned>(*h.protocol)));
        envelope.emplace("observed_protocol",Value{});
        envelope.emplace("protocol_name",str(legacy::name(*h.protocol)));
        envelope.emplace("selected_response_source",str(legacy::hex(addr)));
        envelope.emplace("other_response_sources",arr({}));
        envelope.emplace("transport_exchanges",arr({}));
    }else{
        const auto address_text=[](unsigned value){
            char buffer[8];const auto converted=std::to_chars(buffer,buffer+sizeof(buffer),value,16);
            require(converted.ec==std::errc{},"CAN startup address format failed");
            std::string hex(buffer,converted.ptr);
            for(char& c:hex)if(c>='a'&&c<='f')c=static_cast<char>(c-'a'+'A');
            return hex;
        };
        h.channel=obj({{"kind",str("can")},{"tx",num(h.pair.tx)},{"rx",num(h.pair.rx)}});
        envelope.emplace("schema",str("camarodiag-j1979-live-v1"));
        envelope.emplace("scope",str("PHYSICAL_SELECTED_ECU_LIVE"));
        envelope.emplace("transport",str("LINUX_SOCKETCAN_ISOTP"));
        envelope.emplace("interface",str(label));
        envelope.emplace("tx_can_id",str(address_text(h.pair.tx)));
        envelope.emplace("rx_can_id",str(address_text(h.pair.rx)));
    }
    return rebuild_historical_live(std::move(h),{},std::move(envelope),{},{},false);
}
std::string historical_live_report(const HistoricalLive& s,std::string_view digest){
    auto fields=s.proof.object();
    fields.emplace("source_sha256",digest.empty()?Value{}:str(digest));
    return encode_historical_json(obj(std::move(fields)))+"\n";
}
std::string historical_live_csv(const json::Value& source,std::optional<std::string> expected){
    const auto checked=inspect_historical_live(source,std::move(expected));
    const auto& root=unwrap(source);
    const auto* nested=property(root,"result");
    const auto& body=nested?*nested:root;
    const auto& original=array(field(body,"observations"),max_rows);
    const auto& samples=checked.proof.at("samples").array();
    require(original.size()==samples.size(),"Historical CSV sample count differs");
    const bool multichannel=!checked.raw_only&&std::any_of(checked.pids.begin(),checked.pids.end(),[](auto p){
        return cd::j1979::trim_pid(p)||cd::j1979::multi_width(p).has_value();
    });
    std::string csv="cycle,pid_hex,started_elapsed_ms,elapsed_ms,duration_ms,status,value,unit,request_hex,response_hex,detail";
    if(multichannel)csv+=",signal_name,raw_encoded";
    csv+="\r\n";
    const auto cell=[](std::string_view value){
        if(value.find_first_of(",\"\r\n")==std::string_view::npos)return std::string(value);
        std::string quoted="\"";
        for(char c:value){if(c=='"')quoted+='"';quoted+=c;}
        quoted+='"';return quoted;
    };
    const auto scalar=[&](const Value& v){
        if(v.null())return std::string{};
        if(const auto* n=std::get_if<json::Integer>(&v.data))return n->text;
        if(std::holds_alternative<json::Decimal>(v.data)){
            const auto number=v.finite_number();char buffer[128]{};
            const auto converted=std::to_chars(buffer,buffer+sizeof(buffer),number,std::chars_format::general);
            require(converted.ec==std::errc{},"Cannot format historical CSV number");
            std::string out(buffer,converted.ptr);
            if(out.find_first_of(".eE")==std::string::npos)out+=".0";
            return out;
        }
        return cell(v.string());
    };
    constexpr std::size_t limit=64u*1024u*1024u;
    for(std::size_t i=0;i<original.size();++i){
        const auto raw=row(original[i],true);
        const auto& sample=samples[i];
        require(sample.at("cycle").unsigned_integer()==raw.cycle&&
            sample.at("pid").unsigned_integer()==raw.pid&&sample.at("elapsed_ms").unsigned_integer()==raw.end,
            "Historical CSV chronology differs from replay");
        const auto prefix=std::to_string(raw.cycle)+","+legacy::hex(std::span<const std::uint8_t>(raw.request).subspan(1))+","+
            std::to_string(raw.start)+","+std::to_string(raw.end)+","+std::to_string(raw.duration)+","+cell(raw.status);
        const auto suffix=","+legacy::hex(raw.request)+","+legacy::hex(raw.response)+","+cell(raw.detail);
        const auto emit=[&](const Value& number,const Value& unit,const Value& name,const Value& encoded){
            csv+=prefix+","+scalar(number)+","+scalar(unit)+suffix;
            if(multichannel)csv+=","+scalar(name)+","+scalar(encoded);
            csv+="\r\n";require(csv.size()<=limit,"Historical CSV size limit");
        };
        const auto& signals=sample.at("multi_signals");
        if(!signals.null()&&!signals.array().empty()){
            for(const auto& signal:signals.array())emit(signal.at("number"),signal.at("unit"),signal.at("name"),signal.at("raw_encoded"));
        }else{
            // The archive inspector already checked every numeric field.
            // Recover only the historical scalar name from the source.
            const auto& measurement=optional(original[i],"measurement");
            const auto& name=measurement.null()?measurement:optional(measurement,"name");
            emit(sample.at("number"),sample.at("unit"),name,Value{});
        }
    }
    return csv;
}

}
