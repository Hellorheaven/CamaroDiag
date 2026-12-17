#pragma once
#include "native_json.hpp"
#include <algorithm>
#include <array>
#include <bit>
#include <cmath>
#include <cstdio>
#include <cstdint>
#include <fcntl.h>
#include <iomanip>
#include <locale>
#include <map>
#include <memory>
#include <optional>
#include <set>
#include <sstream>
#include <stdexcept>
#include <string>
#include <string_view>
#include <sys/stat.h>
#include <tuple>
#include <unistd.h>
#include <unordered_map>
#include <unordered_set>
#include <vector>

namespace cd::vat_numeric {
inline constexpr std::string_view command="--inspect-vat-numeric";
inline constexpr int max_file=512*1024*1024,max_records=2'000'000,max_targets=100'000;
inline void need(bool ok){if(!ok)throw std::invalid_argument("Invalid or unsupported VAT section");}
inline bool ecm_label(std::string_view s){
    constexpr std::array<std::string_view,6> labels{"Fuel Composition Sensor","Fuel Composition Learn",
        "Fuel Composition Reset","Fuel Alcohol Content","ECM Odometer","Calibration History Buffer"};
    return std::find(labels.begin(),labels.end(),s)!=labels.end();
}
inline bool hvac_label(std::string_view s){
    constexpr std::array<std::string_view,29> labels{"Blower Motor Switch","A/C Switch","Air Recirculation Mode Switch",
        "Air Recirculation Door Motor Direction","Recirculation Door","Mode Door Motor Command","Mode Door Position",
        "Left Temperature Door Motor Direction","Left Temperature Door Position","Rear Defog","A/C Indicator",
        "Air Recirculation LED","Front Defrost Indicator","Rear Defog Indicator","Rear Defogger Indicator",
        "Blower Speed Indicator 1-6","HVAC Actuators","HVAC Afterblow Configuration","A/C Compressor Clutch Status",
        "A/C Request Signal","Blower Motor Speed","Desired Left Temperature","Desired Left Temperature Motor Door Position",
        "Front Defrost Switch","Floor Mode Switch","Bi-level Switch","Instrument Panel Vents switch",
        "Rear Defogger Switch","Recirculation Door Motor Direction"};
    return std::find(labels.begin(),labels.end(),s)!=labels.end();
}
inline bool hvac_module(std::string_view s){
    return s=="HVAC Control Module"||s=="Heating, Ventilation and Air Conditioning Control Module"||
        s=="Heating Ventilation and Air Conditioning Control Module"||s=="Remote Heater and Air Conditioning Control Module";
}
inline bool key_text(std::string_view s){
    if(s.empty()||s.size()>64)return false;
    bool digit=false,separator=false;
    for(char c:s){
        if(c>='0'&&c<='9')digit=true;
        else if(c=='_'&&digit){digit=false;separator=true;}
        else return false;
    }
    return digit&&separator;
}
using Key=std::pair<int,int>;
struct Definition{int position;Key key;int numeric,a,b;std::optional<int> extension;};
struct Label{Key key;std::string module,label;};
using ModuleKey=std::tuple<Key,std::string,std::string>;
struct Array{int type,count;std::optional<int> member;};
struct Row{
    int definition_position;std::string module,label;bool linked_control_parent;
    std::array<double,7> numeric_fields;std::array<std::optional<int>,2> conversion_array_counts;
};
struct Report{
    int string_groups{},graph_objects{},graph_arrays{},matched_definitions{},unresolved_definitions{},typed_array_mismatches{};
    bool truncated{};
    std::vector<Row> rows;
};
class Reader{
    std::FILE* file_;
    int pos_{},size_;
public:
    Reader(std::FILE* file,int size):file_(file),size_(size){need(file&&size>=84&&size<=max_file);}
    int pos()const{return pos_;}
    int size()const{return size_;}
    void seek(int at){need(at>=0&&at<=size_&&fseeko(file_,at,SEEK_SET)==0);pos_=at;}
    std::uint64_t read(unsigned n,int limit){
        need(limit<=size_&&n<=8&&pos_<=limit&&static_cast<unsigned>(limit-pos_)>=n);
        std::array<unsigned char,8> b{};
        need(std::fread(b.data(),1,n,file_)==n);pos_+=static_cast<int>(n);
        std::uint64_t value=0;for(unsigned i=0;i<n;++i)value|=std::uint64_t(b[i])<<(8*i);
        return value;
    }
    int word(int limit){const auto n=read(4,limit);need(n<=0x7fffffffu);return static_cast<int>(n);}
    double number(int limit){const auto n=std::bit_cast<double>(read(8,limit));need(std::isfinite(n));return n;}
};

inline Report inspect(std::FILE* file,int size){
    Reader r(file,size);std::array<std::uint32_t,21> h{};
    for(auto& n:h)n=static_cast<std::uint32_t>(r.read(4,84));
    need(h[0]==0x4ff&&h[1]==0&&h[4]==2&&h[6]==15&&h[7]==96&&h[2]+20LL==size);
    for(auto i:{8,9,10,13,15})need(h[i]<=static_cast<unsigned>(max_file));
    const int begin=static_cast<int>(h[9]),end=static_cast<int>(h[10]),graph=static_cast<int>(h[13]),
        limit=static_cast<int>(h[15]),expected=static_cast<int>(h[8]);
    need(begin>=84&&begin<end&&end<=graph&&graph<limit&&limit<=size&&begin%2==0&&end%2==0&&
        (limit-graph)%4==0&&expected>=1&&expected<=max_records);
    const auto pointer=[&](double d){need(d>=graph&&d<limit&&d==std::trunc(d)&&
        (static_cast<int>(d)-graph)%4==0);return static_cast<int>(d);};
    r.seek(begin);
    std::unordered_map<int,std::string> strings;
    std::unordered_set<int> keys,english;
    constexpr std::array<int,15> languages{1,5,7,8,10,15,16,17,18,23,26,28,29,30,31};
    int groups=0;std::uint32_t seen=0;
    while(r.pos()<end){
        const int at=r.pos(),lang=r.word(end),flag=static_cast<int>(r.read(2,end));
        need(std::find(languages.begin(),languages.end(),lang)!=languages.end()&&flag<=1);
        if(lang==1){need(++groups<=expected);seen=0;english.insert(at);}
        need(groups>0&&(seen&(1u<<lang))==0);seen|=1u<<lang;
        std::string text;int count=0;bool ascii=true;
        while(true){
            auto c=r.read(2,end);if(!c)break;need(++count<=4096);
            if(lang==1){if(c>127)ascii=false;if(ascii)text+=static_cast<char>(c);}
        }
        if(lang==1&&ascii){
            if(key_text(text))keys.insert(at);
            if(text=="Engine Control Module"||hvac_module(text)||ecm_label(text)||hvac_label(text))
                strings.emplace(at,std::move(text));
        }
    }
    need(r.pos()==end&&groups==expected);
    const auto valid_index=[](double d){return d>=0&&d<=0x7fffffff&&d==std::trunc(d);};
    const auto exact=[&](double d,const auto& set){return valid_index(d)&&set.contains(static_cast<int>(d));};
    const auto label=[&](double d)->std::string_view{
        if(!valid_index(d))return {};
        const auto i=strings.find(static_cast<int>(d));return i==strings.end()?std::string_view{}:i->second;
    };
    r.seek(graph);
    std::vector<std::pair<int,int>> objects;
    std::map<int,Label> labels;
    std::vector<Definition> definitions;
    std::unordered_set<int> parent_arrays;
    // One bit per aligned graph position, not a boxed set of millions of references.
    std::vector<bool> array_refs(static_cast<std::size_t>(limit-graph)/4);
    const auto bit=[&](int p){return static_cast<std::size_t>(p-graph)/4;};
    std::vector<std::pair<int,int>> typed_refs;
    int fields=0,marker=0;
    std::array<int,24> tags{};std::array<double,24> values{};
    constexpr std::array<int,4> label_tags{3,5,5,5};
    constexpr std::array<int,8> definition_tags{5,6,6,3,6,5,5,5};
    while(true){
        const int at=r.pos();marker=r.word(limit);if(marker==6)break;
        need(marker>=16000&&marker<=50000000&&objects.size()<max_records);
        objects.emplace_back(at,marker);r.word(limit);const int n=r.word(limit);
        need(n<=24&&fields<=50'000'000-n);fields+=n;
        for(int i=0;i<n;++i){
            const int tag=tags[i]=r.word(limit);const double d=values[i]=r.number(limit);
            if(tag==6||(tag==5&&d!=0&&!exact(d,english)))array_refs[bit(pointer(d))]=true;
            else if(tag>6){need(tag>=16000&&tag<=50000000&&typed_refs.size()<max_targets);typed_refs.emplace_back(pointer(d),tag);}
        }
        if(marker==16924&&n==4&&std::equal(label_tags.begin(),label_tags.end(),tags.begin())&&exact(values[1],keys)){
            auto m=label(values[2]),l=label(values[3]);
            if((m=="Engine Control Module"&&ecm_label(l))||(hvac_module(m)&&hvac_label(l))){
                need(labels.size()<max_targets);
                labels.emplace(at,Label{{static_cast<int>(values[1]),static_cast<int>(values[3])},std::string(m),std::string(l)});
            }
        }
        if(marker==17297&&(n==8||(n==9&&tags[8]==6))&&
            std::equal(definition_tags.begin(),definition_tags.end(),tags.begin())&&exact(values[0],keys)&&
            (ecm_label(label(values[5]))||hvac_label(label(values[5])))){
            need(definitions.size()<max_targets);
            definitions.push_back({at,{static_cast<int>(values[0]),static_cast<int>(values[5])},
                pointer(values[1]),pointer(values[2]),pointer(values[4]),
                n==9?std::optional<int>{pointer(values[8])}:std::nullopt});
        }
        if(marker==16982)for(int i=0;i<n;++i)if(tags[i]==6)parent_arrays.insert(pointer(values[i]));
    }
    need(!objects.empty());
    const auto object_type=[&](int p){
        auto it=std::lower_bound(objects.begin(),objects.end(),std::pair<int,int>{p,0});
        need(it!=objects.end()&&it->first==p);return it->second;
    };
    for(auto [p,t]:typed_refs)need(object_type(p)==t);
    std::map<Key,std::set<std::pair<std::string,std::string>>> modules;
    for(const auto& item:labels){const auto& l=item.second;modules[l.key].emplace(l.module,l.label);}
    std::erase_if(definitions,[&](const Definition& d){return !modules.contains(d.key);});
    std::unordered_set<int> needed;
    for(const auto& d:definitions){needed.insert(d.numeric);needed.insert(d.a);needed.insert(d.b);if(d.extension)needed.insert(*d.extension);}
    std::unordered_map<int,Array> arrays;
    std::set<ModuleKey> controlled;
    Report out{};out.string_groups=groups;out.graph_objects=static_cast<int>(objects.size());
    out.matched_definitions=static_cast<int>(definitions.size());
    int array_values=0;
    while(true){
        const int at=r.pos()-4;need(marker==6&&++out.graph_arrays<=max_records);array_refs[bit(at)]=false;
        r.word(limit);const int type=r.word(limit),n=r.word(limit);
        need((type==1||type==3||type==4||type==5||(type>=16000&&type<=50000000))&&
            n<=max_targets&&array_values<=50'000'000-n);
        array_values+=n;std::optional<int> member;
        for(int i=0;i<n;++i){
            const double d=r.number(limit);
            if(type==5)need(d==0||exact(d,english));
            else if(type>=16000){
                const int p=pointer(d),actual=object_type(p);
                if(actual!=type)++out.typed_array_mismatches;
                else{
                    if(n==1)member=p;
                    if(type==16924&&parent_arrays.contains(at)){
                        auto it=labels.find(p);
                        if(it!=labels.end()){const auto& l=it->second;controlled.emplace(l.key,l.module,l.label);}
                    }
                }
            }
        }
        if(needed.contains(at))arrays.emplace(at,Array{type,n,member});
        if(r.pos()==limit)break;
        marker=r.word(limit);
    }
    need(std::none_of(array_refs.begin(),array_refs.end(),[](bool v){return v;}));
    const auto numeric=[&](int address)->std::optional<std::array<double,7>>{
        auto it=arrays.find(address);
        if(it==arrays.end()||it->second.type!=17283||it->second.count!=1||!it->second.member)return {};
        r.seek(*it->second.member);need(r.word(limit)==17283);r.word(limit);if(r.word(limit)!=8)return {};
        std::array<double,7> numbers{};
        for(auto& v:numbers){if(r.word(limit)!=3)return {};v=r.number(limit);}
        if(r.word(limit)!=5)return {};
        return numbers;
    };
    const auto conversion=[&](int address)->std::optional<int>{
        auto it=arrays.find(address);
        if(it==arrays.end()||it->second.type!=17276||it->second.count>1)return {};
        if(it->second.count==0)return 0;
        if(!it->second.member)return {};
        r.seek(*it->second.member);need(r.word(limit)==17276);r.word(limit);if(r.word(limit)!=8)return {};
        for(int tag:{2,5,4,4,5,5,6,6}){if(r.word(limit)!=tag)return {};r.number(limit);}
        return 1;
    };
    for(const auto& d:definitions){
        if(d.extension){auto i=arrays.find(*d.extension);need(i!=arrays.end()&&i->second.type==5&&i->second.count==0);}
        auto fields=numeric(d.numeric);if(!fields){++out.unresolved_definitions;continue;}
        const std::array<std::optional<int>,2> conversions{conversion(d.a),conversion(d.b)};
        for(const auto& [m,l]:modules.at(d.key)){
            if(out.rows.size()>=2048){out.truncated=true;break;}
            out.rows.push_back({d.position,m,l,controlled.contains(ModuleKey{d.key,m,l}),*fields,conversions});
        }
    }
    return out;
}

inline std::string encode(const Report& r){
    std::ostringstream s;s.imbue(std::locale::classic());s<<std::setprecision(17);
    const auto nullable=[](std::optional<int> n){return n?std::to_string(*n):std::string("null");};
    s<<"{\"schema\":\"camarodiag-vat-local-numeric-v1\",\"fullVatValidated\":false,"
        "\"vehicleApplicabilityVerified\":false,\"permitsTransmission\":false,\"stringGroups\":"<<r.string_groups
     <<",\"graphObjects\":"<<r.graph_objects<<",\"graphArrays\":"<<r.graph_arrays<<",\"matchedDefinitions\":"<<r.matched_definitions
     <<",\"unresolvedDefinitions\":"<<r.unresolved_definitions<<",\"typedArrayMismatches\":"<<r.typed_array_mismatches
     <<",\"truncated\":"<<(r.truncated?"true":"false")<<",\"rows\":[";
    bool first=true;
    for(const auto& row:r.rows){
        if(!first)s<<',';
        first=false;
        s<<"{\"definitionPosition\":"<<row.definition_position<<",\"module\":"<<json::quote(row.module)
         <<",\"label\":"<<json::quote(row.label)<<",\"linkedControlParent\":"<<(row.linked_control_parent?"true":"false")
         <<",\"numericFields\":[";
        for(std::size_t i=0;i<row.numeric_fields.size();++i){if(i)s<<',';s<<row.numeric_fields[i];}
        s<<"],\"conversionArrayCounts\":["<<nullable(row.conversion_array_counts[0])<<','
         <<nullable(row.conversion_array_counts[1])<<"]}";
    }
    s<<"]}";return s.str();
}
inline int cli(int argc,char** argv){
    if(argc!=3||std::string_view(argv[1])!=command||!argv[2][0]||argv[2][0]=='-'){
        std::fputs("Usage: --inspect-vat-numeric vatbin.bin\n",stderr);return 2;
    }
    try{
        const int fd=open(argv[2],O_RDONLY|O_NOFOLLOW|O_CLOEXEC|O_NONBLOCK);
        need(fd>=0);
        auto* raw=fdopen(fd,"rb");if(!raw){close(fd);need(false);}
        const auto close_file=[](std::FILE* f){if(f)std::fclose(f);};
        std::unique_ptr<std::FILE,decltype(close_file)> file(raw,close_file);
        struct stat before{},after{};
        need(fstat(fd,&before)==0&&S_ISREG(before.st_mode)&&before.st_size>=84&&before.st_size<=max_file);
        const auto result=inspect(raw,static_cast<int>(before.st_size));
        need(fstat(fd,&after)==0&&before.st_dev==after.st_dev&&before.st_ino==after.st_ino&&before.st_size==after.st_size&&
            before.st_mtim.tv_sec==after.st_mtim.tv_sec&&before.st_mtim.tv_nsec==after.st_mtim.tv_nsec&&
            before.st_ctim.tv_sec==after.st_ctim.tv_sec&&before.st_ctim.tv_nsec==after.st_ctim.tv_nsec);
        const auto report=encode(result);
        std::puts(report.c_str());return 0;
    }catch(...){std::fputs("VAT numeric inspection failed; no partial report published.\n",stderr);return 2;}
}
}
