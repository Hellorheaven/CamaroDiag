#include "j1979_native_live_inspection.hpp"
#include "j1979_native_report_detail.hpp"
#include "j1979_measurement.h"
#include "cl1.h"
#include <openssl/evp.h>
#include <set>
#include <algorithm>
#include <array>
#include <charconv>
#include <cmath>
#include <iomanip>
#include <locale>
#include <map>
#include <sstream>

namespace cd::network::history {
namespace {
using namespace detail;
using Object=Value::Object;
using Array=Value::Array;
Value obj(Object v){return Value{std::move(v)};}
Value arr(Array v){return Value{std::move(v)};}
Value str(std::string_view v){return Value{std::string(v)};}
Value integer(std::uint64_t n){return Value{json::Integer{std::to_string(n)}};}
Value flag(bool n){return Value{n};}
Value real(double n){
    require(std::isfinite(n),"Nonfinite CL/1 scalar");
    std::ostringstream s;s.imbue(std::locale::classic());
    s<<std::scientific<<std::setprecision(16)<<n;
    return Value{json::Decimal{s.str()}};
}
bool contextual(unsigned pid){
    return pid==0x0b||pid==0x10||pid==0x44||pid==0x4f||pid==0x50||
        (pid>=6&&pid<=9)||(pid>=0x24&&pid<=0x2b)||(pid>=0x34&&pid<=0x3b)||
        (pid>=0x55&&pid<=0x58);
}
std::string hex(unsigned n,unsigned width=1){
    constexpr char digits[]="0123456789ABCDEF";
    std::string out;
    do{out.insert(out.begin(),digits[n&15]);n>>=4;}while(n||out.size()<width);
    return out;
}
struct Channel{
    unsigned requested{},attempted{},count{};
    std::string name,unit;
    double minimum{},maximum{},mean{},last{};
    unsigned last_ms{};
    std::map<std::string,unsigned> outcomes;
    void add(std::string_view outcome,const j1979_measurement* measured,unsigned elapsed){
        require(attempted<requested,"Scalar sample count exceeds selected plan");
        ++attempted;++outcomes[std::string(outcome)];
        if(!measured)return;
        const auto n=measured->number;
        require(std::isfinite(n)&&measured->name&&measured->unit,"Invalid scalar result");
        require(!count||(name==measured->name&&unit==measured->unit),"Scalar definition changed");
        name=measured->name;unit=measured->unit;
        if(!count)minimum=maximum=mean=n;
        else{minimum=std::min(minimum,n);maximum=std::max(maximum,n);mean+=(n-mean)/(count+1);}
        ++count;last=n;last_ms=elapsed;
    }
    Value report(unsigned pid)const{
        Object states;
        for(const auto& [k,v]:outcomes)states.emplace(k,integer(v));
        return obj({{"pid",integer(pid)},{"name",count?str(name):Value{}},{"unit",count?str(unit):Value{}},
            {"requested",integer(requested)},{"attempted",integer(attempted)},{"count",integer(count)},
            {"missing",integer(requested-count)},{"minimum",count?real(minimum):Value{}},
            {"maximum",count?real(maximum):Value{}},{"mean",count?real(mean):Value{}},
            {"last_verified_value",count?real(last):Value{}},
            {"last_verified_elapsed_ms",count?integer(last_ms):Value{}},{"outcomes",obj(std::move(states))}});
    }
};
bool valid_digest(std::string_view s){
    return s.size()==64&&std::all_of(s.begin(),s.end(),[](char c){return (c>='0'&&c<='9')||(c>='a'&&c<='f');});
}
std::string cell(const Value& v,bool quote=false){
    if(v.null())return {};
    if(const auto* n=std::get_if<json::Integer>(&v.data))return n->text;
    if(const auto* n=std::get_if<json::Decimal>(&v.data))return n->text;
    const auto& s=v.string();
    if(!quote)return s;
    std::string out="\"";
    for(char c:s){if(c=='"')out+='"';out+=c;}
    return out+"\"";
}
}
NativeLiveProjection project_cl1_scalar(std::span<const std::uint8_t> capture,Pair pair,
    std::string_view vin,std::string_view digest){
    require(valid_digest(digest),"Independent capture digest required");
    const auto native=project_cl1_live(capture,pair,vin);
    const auto& root=native.report;
    const bool identity=root.at("identity_rechecked").boolean();
    const bool completed=root.at("source_completed").boolean();
    const auto requested=static_cast<unsigned>(root.at("requested_cycles").unsigned_integer());
    std::map<unsigned,Channel> channels;
    std::vector<unsigned> order;
    for(const auto& s:root.at("summary").array()){
        const auto pid=static_cast<unsigned>(s.at("pid").unsigned_integer());
        require(channels.try_emplace(pid).second,"Duplicate scalar PID");
        channels.at(pid).requested=requested;order.push_back(pid);
    }
    require(!order.empty(),"Missing scalar PID selection");
    Array rows,summary;
    for(const auto& s:root.at("samples").array()){
        const auto& status=s.at("status").string();
        // A rejected event is retained in the richer raw projection, but is
        // not a completed application observation in the portable schema.
        if(status=="FAILED")continue;
        require(status=="RAW"||status=="NEGATIVE"||status=="TIMEOUT","Unexpected scalar source status");
        const auto pid=static_cast<unsigned>(s.at("pid").unsigned_integer());
        const auto elapsed=static_cast<unsigned>(s.at("elapsed_ms").unsigned_integer());
        const auto cycle=s.at("cycle").unsigned_integer();
        require(pid==order[rows.size()%order.size()]&&cycle==rows.size()/order.size()+1,
            "Scalar samples differ from selected order");
        const auto& response=s.at("response_hex");
        j1979_measurement measurement{};
        bool decoded=false;
        if(identity&&status=="RAW"&&!contextual(pid)){
            const auto q=bytes(s.at("request_hex"),2);
            const auto r=bytes(response,4095);
            decoded=j1979_measurement_decode(q.data(),q.size(),r.data(),r.size(),&measurement)&&
                measurement.interpreted&&!measurement.context_required;
        }
        const std::string meaning=status!="RAW"?status:!identity?"IDENTITY_UNVERIFIED":
            contextual(pid)?"CONTEXT_REQUIRED":!decoded?"RAW_UNINTERPRETED":"DOCUMENTED_SCALAR";
        channels.at(pid).add(meaning,decoded?&measurement:nullptr,elapsed);
        rows.push_back(obj({{"cycle",integer(cycle)},{"pid",integer(pid)},{"elapsed_ms",integer(elapsed)},
            {"source_status",str(status)},{"response_hex",response},{"interpretation",str(meaning)},
            {"name",decoded?str(measurement.name):Value{}},{"unit",decoded?str(measurement.unit):Value{}},
            {"number",decoded?real(measurement.number):Value{}}}));
    }
    bool complete=identity&&completed;
    for(auto pid:order){
        const auto& c=channels.at(pid);
        complete=complete&&c.count==requested;
        summary.push_back(c.report(pid));
    }
    return {obj({{"schema",str("camarodiag-j1979-cl1-scalar-projection-v1")},
        {"vin",str(vin)},{"tx",integer(pair.tx)},{"rx",integer(pair.rx)},
        {"identity_rechecked",flag(identity)},{"source_completed",flag(completed)},
        {"numeric_projection_complete",flag(complete)},{"physical_vehicle_verified",flag(false)},
        {"authenticated",flag(false)},{"permits_programming",flag(false)},
        {"capture_sha256",str(digest)},{"expected_vin_independently_supplied",flag(true)},
        {"samples",arr(std::move(rows))},{"channels",arr(std::move(summary))}}),complete};
}
namespace {
using Original=std::span<const std::uint8_t>;
std::string capture_hash(Original bytes){
    std::array<unsigned char,32> digest{};unsigned length=0;
    require(EVP_Digest(bytes.data(),bytes.size(),digest.data(),&length,EVP_sha256(),nullptr)==1&&length==digest.size(),
        "CL/1 SHA-256 unavailable");
    constexpr char alphabet[]="0123456789abcdef";
    std::string text;
    for(auto byte:digest){text+=alphabet[byte>>4];text+=alphabet[byte&15];}
    return text;
}
bool comparison_pair(Pair pair,bool extended){
    return extended?pair.rx>=0x18daf100u&&pair.rx<=0x18daf1efu&&
        pair.tx==(0x18da00f1u|((pair.rx&255u)<<8)):
        pair.rx>=0x7e8u&&pair.rx<=0x7efu&&pair.tx==pair.rx-8;
}
struct ScalarRecording {
    std::string hash;
    bool identity{},source_complete{},numeric_complete{};
    std::vector<unsigned> order;
    std::map<unsigned,Value> channels;
};
Value selected_pids(const std::vector<unsigned>& pids){
    Array result;
    for(auto pid:pids)result.push_back(integer(pid));
    return arr(std::move(result));
}
ScalarRecording recording(Original bytes,Pair pair,std::string_view vin,bool extended){
    require(!bytes.empty()&&bytes.size()<=CL1_MAX_CAPTURE,"Bounded original CL/1 required");
    const auto hash=capture_hash(bytes);
    const auto projected=project_cl1_scalar(bytes,pair,vin,hash);
    // The scope header has been fully validated by the original replay.
    require(bytes.size()>16&&bytes[16]==static_cast<std::uint8_t>(extended),"CL/1 extended addressing differs");
    const auto& report=projected.report;
    ScalarRecording result{};
    result.hash=hash;result.identity=report.at("identity_rechecked").boolean();
    result.source_complete=report.at("source_completed").boolean();
    result.numeric_complete=projected.complete;
    for(const auto& channel:report.at("channels").array()){
        const auto pid=static_cast<unsigned>(channel.at("pid").unsigned_integer());
        require(pid>0&&pid<=255&&pid%32!=0,"Invalid scalar comparison PID");
        require(result.channels.emplace(pid,channel).second,"Repeated scalar channel");
        result.order.push_back(pid);
    }
    require(!result.order.empty()&&result.order.size()<=32,"Invalid CL/1 comparison selection");
    return result;
}
}
json::Value compare_cl1_scalar(std::span<const std::span<const std::uint8_t>> originals,Pair pair,
    std::string_view vin,bool extended){
    require(originals.size()>=2&&originals.size()<=16&&comparison_pair(pair,extended),
        "Two to sixteen original CL/1 files and independent physical CAN pair required");
    constexpr std::size_t total_limit=64u*1024u*1024u;
    std::size_t total=0;
    std::vector<ScalarRecording> runs;
    std::set<std::string> hashes;
    std::set<unsigned> all_pids;
    Array evidence;
    bool all_identity=true,all_source=true,all_numeric=true;
    for(const auto bytes:originals){
        require(bytes.size()<=total_limit-total,"CL/1 comparison total byte limit");
        total+=bytes.size();
        auto run=recording(bytes,pair,vin,extended);
        require(hashes.insert(run.hash).second,"Duplicate original CL/1 capture");
        all_pids.insert(run.order.begin(),run.order.end());
        all_identity=all_identity&&run.identity;all_source=all_source&&run.source_complete;
        all_numeric=all_numeric&&run.numeric_complete;
        evidence.push_back(obj({{"capture_sha256",str(run.hash)},{"original_capture_replayed",flag(true)},
            {"identity_rechecked",flag(run.identity)},{"source_completed",flag(run.source_complete)},
            {"numeric_projection_complete",flag(run.numeric_complete)},{"selected_pids",selected_pids(run.order)}}));
        runs.push_back(std::move(run));
    }
    Array shared,comparison;
    for(auto pid:all_pids){
        if(std::all_of(runs.begin(),runs.end(),[&](const auto& run){return run.channels.contains(pid);}))
            shared.push_back(integer(pid));
        Array channels;
        std::set<std::pair<std::string,std::string>> definitions;
        std::vector<double> means;
        for(const auto& run:runs){
            const auto found=run.channels.find(pid);
            if(found==run.channels.end()){channels.emplace_back();continue;}
            auto row=found->second.object();
            if(row.at("count").unsigned_integer()>0){
                definitions.emplace(row.at("name").string(),row.at("unit").string());
                means.push_back(row.at("mean").finite_number());
            }
            row.erase("pid");row.erase("name");row.erase("unit");
            channels.push_back(obj(std::move(row)));
        }
        const bool comparable=all_identity&&means.size()==runs.size()&&definitions.size()==1;
        Value range;
        if(comparable){
            const auto [low,high]=std::minmax_element(means.begin(),means.end());
            range=real(*high-*low);
        }
        comparison.push_back(obj({{"pid",integer(pid)},
            {"name",definitions.size()==1?str(definitions.begin()->first):Value{}},
            {"unit",definitions.size()==1?str(definitions.begin()->second):Value{}},
            {"recordings",arr(std::move(channels))},{"recordings_with_numeric_values",integer(means.size())},
            {"comparable",flag(comparable)},{"mean_range",std::move(range)}}));
    }
    return obj({{"schema",str("camarodiag-j1979-cl1-scalar-comparison-v1")},{"vin",str(vin)},
        {"tx",integer(pair.tx)},{"rx",integer(pair.rx)},{"extended",flag(extended)},
        {"recordings",arr(std::move(evidence))},{"shared_pids",arr(std::move(shared))},
        {"channel_comparison",arr(std::move(comparison))},{"all_identities_rechecked",flag(all_identity)},
        {"all_recordings_complete",flag(all_source)},{"all_numeric_complete",flag(all_numeric)},
        {"scope_independently_supplied",flag(true)},{"time_aligned",flag(false)},{"diagnostic_verdict",Value{}},
        {"physical_vehicle_verified",flag(false)},{"authenticated",flag(false)},{"permits_programming",flag(false)}});
}
json::Value verify_cl1_scalar_comparison(std::span<const std::span<const std::uint8_t>> originals,Pair pair,
    std::string_view vin,bool extended,std::span<const std::uint8_t> candidate){
    require(!candidate.empty()&&candidate.size()<=32u*1024u*1024u,"Bounded comparison report required");
    const auto expected=compare_cl1_scalar(originals,pair,vin,extended);
    const auto supplied=json::parse_report({reinterpret_cast<const char*>(candidate.data()),candidate.size()},32u*1024u*1024u);
    no_claims(supplied);
    const auto hash=capture_hash(candidate);
    Array hashes;
    for(const auto& source:expected.at("recordings").array()){
        require(hash!=source.at("capture_sha256").string(),"Comparison report aliases original capture");
        hashes.push_back(source.at("capture_sha256"));
    }
    require(compare(supplied,expected),"Comparison report differs from original CL/1 replay");
    return obj({{"schema",str("camarodiag-j1979-cl1-scalar-comparison-verification-v1")},{"consistent",flag(true)},
        {"capture_sha256",arr(std::move(hashes))},{"comparison_sha256",str(hash)},
        {"all_numeric_complete",expected.at("all_numeric_complete")},
        {"all_identities_rechecked",expected.at("all_identities_rechecked")},
        {"physical_vehicle_verified",flag(false)},{"authenticated",flag(false)},{"permits_programming",flag(false)}});
}
std::string cl1_scalar_csv(const NativeLiveProjection& p){
    const auto& root=p.report;
    require(root.at("schema").string()=="camarodiag-j1979-cl1-scalar-projection-v1","Invalid scalar schema");
    std::string out="cycle,pid_hex,elapsed_ms,source_status,interpretation,name,number,unit,response_hex,vin,tx_can_id,rx_can_id,capture_sha256\r\n";
    for(const auto& row:root.at("samples").array()){
        out+=cell(row.at("cycle"))+","+hex(static_cast<unsigned>(row.at("pid").unsigned_integer()),2)+","+
            cell(row.at("elapsed_ms"))+","+cell(row.at("source_status"))+","+cell(row.at("interpretation"))+","+
            cell(row.at("name"),true)+","+cell(row.at("number"))+","+cell(row.at("unit"),true)+","+
            cell(row.at("response_hex"))+","+root.at("vin").string()+","+
            hex(static_cast<unsigned>(root.at("tx").unsigned_integer()))+","+
            hex(static_cast<unsigned>(root.at("rx").unsigned_integer()))+","+root.at("capture_sha256").string()+"\r\n";
        require(out.size()<=40u*1024u*1024u,"Scalar CSV byte limit");
    }
    return out;
}
namespace {
using CsvFields=std::array<std::string_view,13>;
// Preserve the serialized cells verbatim. Quotes may only enclose a cell;
// the only escape is a doubled quote. No multiline, whitespace folding,
// BOM, trailing fields, or alternate record delimiter is accepted.
bool csv_fields(std::string_view line,CsvFields& out){
    std::size_t pos=0;
    for(std::size_t field=0;field<out.size();++field){
        const auto begin=pos;
        if(pos<line.size()&&line[pos]=='"'){
            ++pos;bool closed=false;
            while(pos<line.size()){
                const auto ch=line[pos++];
                if(ch=='\r'||ch=='\n'||ch=='\0')return false;
                if(ch=='"'){
                    if(pos<line.size()&&line[pos]=='"'){++pos;continue;}
                    closed=true;break;
                }
            }
            if(!closed)return false;
        }else while(pos<line.size()&&line[pos]!=','){
            const auto ch=line[pos++];
            if(ch=='"'||ch=='\r'||ch=='\n'||ch=='\0')return false;
        }
        out[field]=line.substr(begin,pos-begin);
        if(field+1==out.size())return pos==line.size();
        if(pos>=line.size()||line[pos++]!=',')return false;
    }
    return false;
}
bool numeric_cell(std::string_view actual,std::string_view expected){
    if(expected.empty())return actual.empty();
    if(actual.empty()||actual.size()>128)return false;
    double a{},e{};
    const auto [ap,ac]=std::from_chars(actual.data(),actual.data()+actual.size(),a,std::chars_format::general);
    const auto [ep,ec]=std::from_chars(expected.data(),expected.data()+expected.size(),e,std::chars_format::general);
    return ac==std::errc{}&&ec==std::errc{}&&ap==actual.data()+actual.size()&&ep==expected.data()+expected.size()&&
        std::isfinite(a)&&std::isfinite(e)&&std::abs(a-e)<=std::max(1e-9,1e-9*std::abs(e));
}
}
bool verify_cl1_scalar_csv(const NativeLiveProjection& expected,std::string_view saved){
    require(!saved.empty()&&saved.size()<=40u*1024u*1024u,"Invalid bounded portable CSV");
    const auto canonical=cl1_scalar_csv(expected);
    std::string_view reference(canonical);
    const auto next=[](std::string_view& input,std::string_view& row){
        const auto end=input.find("\r\n");
        if(end==std::string_view::npos)return false;
        row=input.substr(0,end);input.remove_prefix(end+2);return true;
    };
    std::string_view a,b;
    if(!next(saved,a)||!next(reference,b)||a!=b)return false;
    while(!reference.empty()){
        if(!next(saved,a)||!next(reference,b))return false;
        CsvFields actual{},wanted{};
        if(!csv_fields(a,actual)||!csv_fields(b,wanted))return false;
        for(std::size_t i=0;i<actual.size();++i)
            if(i==6?!numeric_cell(actual[i],wanted[i]):actual[i]!=wanted[i])return false;
    }
    return saved.empty();
}
bool verify_cl1_scalar(const NativeLiveProjection& expected,const json::Value& saved){
    // Exact schema, field set, counts, flags, bytes and scope. Only finite
    // engineering numbers admit the existing cross-host numeric tolerance.
    no_claims(saved);
    return compare(saved,expected.report);
}
}
