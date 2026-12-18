#pragma once
#include "native_json.hpp"
#include <algorithm>
#include <array>
#include <bit>
#include <cmath>
#include <compare>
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
#include <zlib.h>
#include <openssl/evp.h>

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
struct Label{Key key;int module_position;std::string module,label;};
using ModuleKey=std::tuple<Key,int,std::string,std::string>;
struct Array{int type,count;std::optional<int> member;};
struct ScalarField{int index,tag;double value;};
struct ObjectCandidate{int position;std::vector<ScalarField> scalar_fields;};
inline bool directory_label(std::string_view s){return s=="2012 Chevrolet Camaro (Global)"||s=="2012 Chevrolet Camaro (China)"||s=="3.6L (LFX)"||s=="6.2L (L99)"||s=="6.2L (LS3)"||s=="6.2L (LSA)"||s=="Automatic"||s=="Manual"||s=="Engine Identifier"||s=="Transmission Type";}
struct VehicleChoice{int vehicle_row_position,root_group_position,carrier_row_position,question_group_position;std::string question;int choice_row_position;std::string choice;};
struct DirectoryRow{int row_position;std::string label;std::optional<int> child_group_position;std::vector<int> index_positions;};
inline constexpr std::string_view lfx_rule="BCD(Model Year,2012,=)&&BCD(Engine Identifier,3.6L (LFX),=)",zeta_rule="BCD(Vehicle Menu,Global Zeta - GMX521,=)&&BCD(Module Data Node,Engine Control Module$E39 - 6cyl,=)",t43_choice="Transmission Control Module$TCM - T43-6L",fpcm_choice="Fuel Pump Control Module$FPCM";
struct NavigationReference{int root_position,state_position,target_position;auto operator<=>(const NavigationReference&)const=default;};
inline int family_kind(std::string_view text){
    for(const auto& [prefix,kind]:{std::pair{std::string_view{"Engine Control Module$E39"},1},std::pair{std::string_view{"Engine Control Module$E39A"},2}}){
        if(!text.starts_with(prefix))continue;
        if(text.size()==prefix.size())return kind;
        const unsigned char c=text[prefix.size()];
        if(!((c>='a'&&c<='z')||(c>='A'&&c<='Z')||(c>='0'&&c<='9')||c=='_'))return kind;
    }
    return 0;
}
struct FamilySource{NavigationReference reference;int module_node_position,choice_array_position,choice_object_position,family_string_position;std::string family;};
struct SelectionSource{std::string kind;int object_position,condition_string_position;std::vector<int> array_positions;std::vector<NavigationReference> navigation_references;};
struct MenuEdge{int target,array,row;std::optional<int> parent_type;auto operator<=>(const MenuEdge&)const=default;};
struct MenuPath{NavigationReference reference;int array_position,label_row_position;std::optional<int> parent_type;};
struct Row{
    int definition_position,key_string_position,label_string_position,module_string_position,numeric_array_position,numeric_object_position;
    std::array<int,2> conversion_array_positions;
    std::string definition_key,module,label;std::vector<int> module_label_object_positions;bool linked_control_parent;
    std::array<double,7> numeric_fields;std::array<std::optional<int>,2> conversion_array_counts;
    std::array<std::optional<ObjectCandidate>,2> conversion_objects;
    std::vector<ObjectCandidate> control_parents;
    std::vector<NavigationReference> module_navigation_references;
    std::vector<MenuPath> menu_navigation_paths;
    std::vector<NavigationReference> definition_navigation_references;
    std::vector<int> shared_family_source_indices,shared_selection_source_indices;
};
struct Report{
    std::string source_vat_sha256;
    int source_vat_bytes{};
    int string_groups{},graph_objects{},graph_arrays{},matched_definitions{},unresolved_definitions{},typed_array_mismatches{};
    bool navigation_indexed{},truncated{};
    std::vector<DirectoryRow> directory_rows;
    std::vector<VehicleChoice> vehicle_choices;
    std::vector<SelectionSource> selection_sources;
    std::vector<FamilySource> family_sources;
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

inline std::string vat_sha256(std::FILE* file,int size){
    need(fseeko(file,0,SEEK_SET)==0);
    std::unique_ptr<EVP_MD_CTX,decltype(&EVP_MD_CTX_free)> ctx(EVP_MD_CTX_new(),EVP_MD_CTX_free);
    need(ctx&&EVP_DigestInit_ex(ctx.get(),EVP_sha256(),nullptr)==1);
    std::array<unsigned char,65536> buffer{};
    int remaining=size;
    while(remaining>0){
        const auto n=static_cast<std::size_t>(std::min<int>(remaining,static_cast<int>(buffer.size())));
        need(std::fread(buffer.data(),1,n,file)==n&&EVP_DigestUpdate(ctx.get(),buffer.data(),n)==1);
        remaining-=static_cast<int>(n);
    }
    std::array<unsigned char,EVP_MAX_MD_SIZE> digest{};unsigned int length=0;
    need(EVP_DigestFinal_ex(ctx.get(),digest.data(),&length)==1&&length==32);
    constexpr std::string_view hex="0123456789abcdef";std::string result;result.reserve(64);
    for(unsigned int i=0;i<length;++i){result+=hex[digest[i]>>4];result+=hex[digest[i]&15];}
    need(fseeko(file,0,SEEK_SET)==0);return result;
}
inline Report inspect(std::FILE* file,int size){
    Reader r(file,size);const auto source_hash=vat_sha256(file,size);std::array<std::uint32_t,21> h{};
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
    std::unordered_map<int,std::string> strings,directory_strings;
    std::unordered_set<int> keys,english,ecu_root_labels;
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
            if(directory_label(text))directory_strings.emplace(at,text);
            if(std::string_view(text).substr(0,text.find('/'))=="Navigation ECU ID")ecu_root_labels.insert(at);
            if(text=="Engine Control Module"||hvac_module(text)||ecm_label(text)||hvac_label(text)||text==lfx_rule||text==zeta_rule||text==t43_choice||text==fpcm_choice||text=="Module Data Node"||family_kind(text)!=0)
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
    // Observed directory framing and exact index edges, not selection evaluation.
    std::map<int,std::set<NavigationReference>> navigation;
    std::unordered_set<int> pending_navigation,ecu_roots;
    const bool navigation_indexed=h[11]!=0;
    std::map<int,DirectoryRow> selected_directory_rows;
    bool directory_truncated=false;int directory_entries=0;
    std::vector<VehicleChoice> vehicle_choices;
    if(navigation_indexed){
        need(h[11]<=128&&h[12]<=static_cast<unsigned>(graph));
        const int roots=static_cast<int>(h[11]),root_start=static_cast<int>(h[12]);
        need(end+44<=root_start&&root_start<graph&&root_start+roots*56<=graph);
        r.seek(end);std::array<std::uint32_t,11> directory{};for(auto& v:directory)v=static_cast<std::uint32_t>(r.read(4,root_start));
        for(int i:{5,9,10})need(directory[i]<=static_cast<unsigned>(root_start));
        const int record_start=end+44,property=static_cast<int>(directory[9]),child=static_cast<int>(directory[10]),index=static_cast<int>(directory[5]);
        need(record_start<property&&property<child&&child<index&&index<=root_start&&
            (property-record_start)%44==0&&(child-property)%8==0&&(index-child)%16==0&&(root_start-index)%12==0);
        const int n=(root_start-index)/12;need(n>=1&&n<=500'000);
        const int row_count=(property-record_start)/44;need(row_count>=1&&row_count<=500'000);
        std::vector<int> row_children(static_cast<std::size_t>(row_count));
        r.seek(record_start);
        for(int i=0;i<row_count;++i){
            const int pos=r.pos();r.read(4,property);
            const auto name=r.read(4,property);r.seek(r.pos()+32);
            const auto group=r.read(4,property);
            need(name==0||(name<=0x7fffffffu&&english.contains(static_cast<int>(name))));
            need(group==0||(group>=static_cast<unsigned>(child)&&group<static_cast<unsigned>(index)&&(group-child)%16==0));
            row_children[i]=static_cast<int>(group);
            if(name>0x7fffffffu)continue;
            const auto found=directory_strings.find(static_cast<int>(name));
            if(found==directory_strings.end())continue;
            if(selected_directory_rows.size()>=4096){directory_truncated=true;continue;}
            selected_directory_rows.emplace(pos,DirectoryRow{pos,found->second,group?std::optional<int>{static_cast<int>(group)}:std::nullopt,{}});
        }
        struct Group{std::string_view question;int first,count;};
        const int group_count=(index-child)/16;need(group_count>=1&&group_count<=500'000);
        std::vector<Group> groups_by_position;groups_by_position.reserve(group_count);
        r.seek(child);
        for(int i=0;i<group_count;++i){
            const auto name=r.read(4,index),prompt=r.read(4,index);
            const int count=r.word(index),first=r.word(index);
            need((name==0||(name<=0x7fffffffu&&english.contains(static_cast<int>(name))))&&
                (prompt==0||(prompt<=0x7fffffffu&&english.contains(static_cast<int>(prompt)))));
            need(count>=1&&count<=row_count&&first>=record_start&&first<property&&
                (first-record_start)%44==0&&static_cast<long long>(first)+count*44LL<=property);
            const auto it=directory_strings.find(static_cast<int>(name));
            groups_by_position.push_back({it==directory_strings.end()?std::string_view{}:std::string_view(it->second),first,count});
        }
        int visits=0;
        for(const auto& [vehicle_pos,vehicle]:selected_directory_rows){
            if((vehicle.label!="2012 Chevrolet Camaro (Global)"&&vehicle.label!="2012 Chevrolet Camaro (China)")||!vehicle.child_group_position)continue;
            const int root_group=*vehicle.child_group_position;
            const auto& root=groups_by_position[(root_group-child)/16];
            int emitted=0;
            for(int i=0;i<root.count;++i){
                if(++visits>1'000'000){directory_truncated=true;break;}
                const int carrier=root.first+i*44,question_group=row_children[(carrier-record_start)/44];
                if(!question_group)continue;
                const auto& q=groups_by_position[(question_group-child)/16];
                if(q.question!="Engine Identifier"&&q.question!="Transmission Type")continue;
                for(int j=0;j<q.count;++j){
                    if(++visits>1'000'000){directory_truncated=true;break;}
                    const int choice=q.first+j*44;const auto found=selected_directory_rows.find(choice);
                    if(found==selected_directory_rows.end())continue;
                    const auto& l=found->second.label;
                    const bool valid=q.question=="Engine Identifier"?(l=="3.6L (LFX)"||l=="6.2L (L99)"||l=="6.2L (LS3)"||l=="6.2L (LSA)"):(l=="Automatic"||l=="Manual");
                    if(!valid)continue;
                    if(emitted>=128||vehicle_choices.size()>=4096){directory_truncated=true;break;}
                    vehicle_choices.push_back({vehicle_pos,root_group,carrier,question_group,std::string(q.question),choice,l});++emitted;
                }
                if(visits>1'000'000||emitted>=128||vehicle_choices.size()>=4096){directory_truncated=true;break;}
            }
            if(visits>1'000'000||vehicle_choices.size()>=4096){directory_truncated=true;break;}
        }
        r.seek(index);
        std::vector<std::tuple<int,std::uint32_t,int>> entries;
        for(int i=0;i<n;++i){
            const int root=r.word(root_start);const auto state=static_cast<std::uint32_t>(r.read(4,root_start));
            const int target=r.word(root_start);
            if(root==0&&state==0){
                need(target>=record_start&&target<property&&(target-record_start)%44==0);
                const auto found=selected_directory_rows.find(target);
                if(found!=selected_directory_rows.end()){
                    auto& positions=found->second.index_positions;
                    if(positions.size()>=128||directory_entries>=4096)directory_truncated=true;
                    else{positions.push_back(r.pos()-12);++directory_entries;}
                }
                continue;
            }
            need(root>=root_start&&root<root_start+roots*56&&(root-root_start)%56==0&&
                target>=graph&&target<limit&&(target-graph)%4==0);
            entries.emplace_back(root,state,target);pending_navigation.insert(target);
        }
        int next=root_start+roots*56,total=0;
        std::vector<int> counts;
        for(int i=0;i<roots;++i){
            r.read(4,graph);const int root_label=r.word(graph);need(english.contains(root_label));
            if(ecu_root_labels.contains(root_label))ecu_roots.insert(root_start+i*56);
            r.seek(r.pos()+16);
            const int count=r.word(graph),pointer=r.word(graph);r.seek(r.pos()+24);
            need(count>=1&&count<=100'000&&total<=500'000-count&&pointer==next&&next+count*28<=graph);
            counts.push_back(count);total+=count;next+=count*28;
        }
        std::map<std::pair<int,std::uint32_t>,int> states;
        for(int i=0;i<roots;++i)for(int j=0;j<counts[i];++j){
            const int pos=r.pos();const auto id=static_cast<std::uint32_t>(r.read(4,graph));r.seek(r.pos()+24);
            need(states.emplace(std::pair{root_start+i*56,id},pos).second);
        }
        need(r.pos()==next);
        for(const auto& [root,id,target]:entries){
            const auto state=states.find({root,id});need(state!=states.end());
            navigation[target].insert({root,state->second,target});
        }
    }
    r.seek(graph);
    std::vector<std::pair<int,int>> objects;
    std::map<int,Label> labels;
    std::vector<Definition> definitions;
    std::unordered_map<int,std::vector<int>> parent_arrays;
    std::map<int,std::set<std::pair<int,int>>> indexed_menu_parents;
    int menu_parent_edges=0;
    int parent_edges=0;
    // One bit per aligned graph position, not a boxed set of millions of references.
    std::vector<bool> array_refs(static_cast<std::size_t>(limit-graph)/4);
    const auto bit=[&](int p){return static_cast<std::size_t>(p-graph)/4;};
    std::vector<bool> empty_extensions(array_refs.size());
    std::vector<std::pair<int,int>> typed_refs;
    int fields=0,marker=0;
    std::array<int,24> tags{};std::array<double,24> values{};
    constexpr std::array<int,4> label_tags{3,5,5,5};
    constexpr std::array<int,8> definition_tags{5,6,6,3,6,5,5,5};
    std::map<int,std::pair<int,int>> family_choices;
    std::map<int,int> module_nodes;
    std::map<int,std::vector<int>> choice_arrays,indexed_node_arrays;
    int family_members=0;bool family_truncated=false;
    std::map<int,std::vector<std::pair<std::string,int>>> selection_owners;
    std::vector<SelectionSource> selection_sources;int retained_owners=0;bool selection_truncated=false;
    const auto retain_selection=[&](std::string kind,int pos,int condition,std::vector<int> arrays){
        if(selection_sources.size()>=4096){selection_truncated=true;return;}
        selection_sources.push_back({std::move(kind),pos,condition,std::move(arrays),{}});
    };
    while(true){
        const int at=r.pos();marker=r.word(limit);if(marker==6)break;
        need(marker>=16000&&marker<=50000000&&objects.size()<max_records);
        objects.emplace_back(at,marker);pending_navigation.erase(at);r.word(limit);const int n=r.word(limit);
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
                labels.emplace(at,Label{{static_cast<int>(values[1]),static_cast<int>(values[3])},static_cast<int>(values[2]),std::string(m),std::string(l)});
            }
        }
        // Check the observed 2026 shape before narrowing to selected labels.
        if(marker==17297&&n==9&&std::equal(definition_tags.begin(),definition_tags.end(),tags.begin())){
            need(tags[8]==6);empty_extensions[bit(pointer(values[8]))]=true;
        }
        if(marker==17297&&(n==8||(n==9&&tags[8]==6))&&
            std::equal(definition_tags.begin(),definition_tags.end(),tags.begin())&&exact(values[0],keys)&&
            (ecm_label(label(values[5]))||hvac_label(label(values[5])))){
            need(definitions.size()<max_targets);
            definitions.push_back({at,{static_cast<int>(values[0]),static_cast<int>(values[5])},
                pointer(values[1]),pointer(values[2]),pointer(values[4]),
                n==9?std::optional<int>{pointer(values[8])}:std::nullopt});
        }
        if(navigation_indexed&&n==3&&tags[0]==3&&tags[1]==5&&tags[2]==6){
            const int kind=family_kind(label(values[1]));
            if(marker==17157&&kind){need(family_choices.size()<100'000);family_choices.emplace(at,std::pair{kind,static_cast<int>(values[1])});}
            if(marker==17160&&label(values[1])=="Module Data Node"){need(module_nodes.size()<100'000);module_nodes.emplace(at,pointer(values[2]));}
        }
        if(marker==17157&&n==3&&tags[0]==3&&tags[1]==5&&tags[2]==6&&(label(values[1])==t43_choice||label(values[1])==fpcm_choice)){
            if(retained_owners>=4096)selection_truncated=true;
            else{selection_owners[pointer(values[2])].emplace_back(label(values[1])==t43_choice?"LFX_T43":"LFX_FPCM",at);++retained_owners;}
        }
        if(marker==17423&&n==4&&tags[0]==3&&tags[1]==5&&tags[2]==6&&tags[3]==6&&label(values[1])==zeta_rule)
            retain_selection("ZETA_E39",at,static_cast<int>(values[1]),{pointer(values[2]),pointer(values[3])});
        if((marker==17355||marker==16982||marker==17319||marker==10601131)&&navigation.contains(at))
            for(int i=0;i<n;++i)if(tags[i]==6){
                if(indexed_menu_parents[pointer(values[i])].emplace(at,marker).second)need(++menu_parent_edges<=500'000);
            }
        if(marker==16982)for(int i=0;i<n;++i)if(tags[i]==6){
            need(++parent_edges<=500'000);
            parent_arrays[pointer(values[i])].push_back(at);
        }
    }
    need(!objects.empty());
    const auto object_type=[&](int p){
        auto it=std::lower_bound(objects.begin(),objects.end(),std::pair<int,int>{p,0});
        need(it!=objects.end()&&it->first==p);return it->second;
    };
    for(auto [p,t]:typed_refs)need(object_type(p)==t);
    std::map<Key,std::map<std::tuple<int,std::string,std::string>,std::vector<int>>> modules;
    for(const auto& item:labels){const auto& l=item.second;modules[l.key][{l.module_position,l.module,l.label}].push_back(item.first);}
    std::erase_if(definitions,[&](const Definition& d){return !modules.contains(d.key);});
    std::unordered_set<int> needed;
    for(const auto& d:definitions){needed.insert(d.numeric);needed.insert(d.a);needed.insert(d.b);if(d.extension)needed.insert(*d.extension);}
    std::unordered_map<int,Array> arrays;
    std::map<ModuleKey,std::set<int>> controlled;
    int control_links=0;
    std::map<ModuleKey,std::set<MenuEdge>> menu_edges;
    int retained_menu_edges=0;
    Report out{};out.navigation_indexed=navigation_indexed;out.truncated=directory_truncated;out.vehicle_choices=std::move(vehicle_choices);
    for(auto& [pos,row]:selected_directory_rows){(void)pos;out.directory_rows.push_back(std::move(row));}out.source_vat_sha256=source_hash;out.source_vat_bytes=size;out.string_groups=groups;out.graph_objects=static_cast<int>(objects.size());
    out.matched_definitions=static_cast<int>(definitions.size());
    int array_values=0;
    while(true){
        const int at=r.pos()-4;need(marker==6&&++out.graph_arrays<=max_records);array_refs[bit(at)]=false;pending_navigation.erase(at);
        r.word(limit);const int type=r.word(limit),n=r.word(limit);
        need((type==1||type==3||type==4||type==5||(type>=16000&&type<=50000000))&&
            n<=max_targets&&array_values<=50'000'000-n);
        if(empty_extensions[bit(at)]){need(type==5&&n==0);empty_extensions[bit(at)]=false;}
        array_values+=n;std::optional<int> member;
        std::set<int> rule_positions;
        const auto node_refs=navigation.find(at);
        const bool ecu_indexed_array=type==17160&&node_refs!=navigation.end()&&std::any_of(node_refs->second.begin(),node_refs->second.end(),[&](const auto& ref){return ecu_roots.contains(ref.root_position);});
        const auto retain_family_member=[&](auto& map,int member_position){
            if(family_members>=1'000'000){family_truncated=true;return;}
            map[at].push_back(member_position);++family_members;
        };
        for(int i=0;i<n;++i){
            const double d=r.number(limit);
            if(type==5){
                need(d==0||exact(d,english));
                if(selection_owners.contains(at)&&label(d)==lfx_rule){
                    if(rule_positions.size()<128)rule_positions.insert(static_cast<int>(d));
                    else if(!rule_positions.contains(static_cast<int>(d)))selection_truncated=true;
                }
            }
            else if(type>=16000){
                const int p=pointer(d),actual=object_type(p);
                if(actual!=type)++out.typed_array_mismatches;
                else{
                    if(n==1)member=p;
                    if(type==17157&&family_choices.contains(p))retain_family_member(choice_arrays,p);
                    if(ecu_indexed_array&&module_nodes.contains(p))retain_family_member(indexed_node_arrays,p);
                    if(type==16924&&(navigation.contains(at)||indexed_menu_parents.contains(at))){
                        const auto found=labels.find(p);
                        if(found!=labels.end()&&modules.contains(found->second.key)){
                            const auto& l=found->second;
                            const ModuleKey key{l.key,l.module_position,l.module,l.label};
                            if(retained_menu_edges>=100'000)out.truncated=true;
                            else{
                                auto& edges=menu_edges[key];
                                const auto retain=[&](MenuEdge edge){
                                    if(edges.contains(edge))return;
                                    if(edges.size()>=128||retained_menu_edges>=100'000){out.truncated=true;return;}
                                    edges.insert(edge);++retained_menu_edges;
                                };
                                if(navigation.contains(at))retain({at,at,p,{}});
                                const auto owners=indexed_menu_parents.find(at);
                                if(owners!=indexed_menu_parents.end())for(const auto& [owner,parent_type]:owners->second){
                                    if(edges.size()>=128||retained_menu_edges>=100'000){out.truncated=true;break;}
                                    retain({owner,at,p,parent_type});
                                }
                            }
                        }
                    }
                    if(type==16924&&parent_arrays.contains(at)){
                        auto it=labels.find(p);
                        if(it!=labels.end()){
                            const auto& l=it->second;
                            auto& positions=controlled[ModuleKey{l.key,l.module_position,l.module,l.label}];
                            for(int p:parent_arrays.at(at))if(positions.insert(p).second)need(++control_links<=500'000);
                        }
                    }
                }
            }
        }
        const auto owners=selection_owners.find(at);
        if(!rule_positions.empty()&&owners!=selection_owners.end())
            for(const auto& [kind,pos]:owners->second)for(int rule:rule_positions){
                if(selection_sources.size()>=4096){selection_truncated=true;break;}
                retain_selection(kind,pos,rule,{at});
            }
        if(needed.contains(at))arrays.emplace(at,Array{type,n,member});
        if(r.pos()==limit)break;
        marker=r.word(limit);
    }
    need(pending_navigation.empty()&&std::none_of(array_refs.begin(),array_refs.end(),[](bool v){return v;})&&
        std::none_of(empty_extensions.begin(),empty_extensions.end(),[](bool v){return v;}));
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
    const auto scalars_at=[&](int position,int expected_type){
        r.seek(position);need(r.word(limit)==expected_type);r.word(limit);const int n=r.word(limit);need(n<=24);
        ObjectCandidate result{position,{}};
        for(int i=0;i<n;++i){const int tag=r.word(limit);const double v=r.number(limit);
            if(tag<=4)result.scalar_fields.push_back({i,tag,v});}
        return result;
    };
    const auto conversion_object=[&](int address,std::optional<int> count)->std::optional<ObjectCandidate>{
        const auto i=arrays.find(address);
        if(count!=1||i==arrays.end()||!i->second.member)return {};
        return scalars_at(*i->second.member,17276);
    };
    // Re-read only emitted keys from their validated English string offsets.
    const auto definition_key_at=[&](int position){
        need(keys.contains(position));r.seek(position);
        need(r.word(end)==1&&r.read(2,end)<=1);
        std::string value;
        while(true){auto c=r.read(2,end);if(!c)break;need(c<=127&&value.size()<64);value+=static_cast<char>(c);}
        need(key_text(value));return value;
    };
    int emitted_parents=0,emitted_module_objects=0,emitted_navigation=0,emitted_menu_paths=0,emitted_definition_refs=0;
    for(const auto& d:definitions){
        if(d.extension){auto i=arrays.find(*d.extension);need(i!=arrays.end()&&i->second.type==5&&i->second.count==0);}
        auto fields=numeric(d.numeric);if(!fields){++out.unresolved_definitions;continue;}
        const std::array<std::optional<int>,2> conversions{conversion(d.a),conversion(d.b)};
        for(const auto& [identity,module_objects]:modules.at(d.key)){
            const auto& [module_position,m,l]=identity;
            if(out.rows.size()>=2048){out.truncated=true;break;}
            const auto object_count=std::min(module_objects.size(),static_cast<std::size_t>(std::min(128,4096-emitted_module_objects)));
            if(object_count<module_objects.size())out.truncated=true;
            std::vector<int> label_positions(module_objects.begin(),module_objects.begin()+static_cast<std::ptrdiff_t>(object_count));
            emitted_module_objects+=static_cast<int>(object_count);
            const auto parents=controlled.find(ModuleKey{d.key,module_position,m,l});
            const bool linked=parents!=controlled.end()&&!parents->second.empty();
            Row row{d.position,d.key.first,d.key.second,module_position,d.numeric,*arrays.at(d.numeric).member,
                {d.a,d.b},definition_key_at(d.key.first),m,l,std::move(label_positions),linked,*fields,conversions,
                {conversion_object(d.a,conversions[0]),conversion_object(d.b,conversions[1])},{},{},{},{},{},{}};
            for(int target:row.module_label_object_positions){
                const auto refs=navigation.find(target);if(refs==navigation.end())continue;
                for(const auto& ref:refs->second){
                    if(row.module_navigation_references.size()>=128||emitted_navigation>=4096){out.truncated=true;break;}
                    row.module_navigation_references.push_back(ref);++emitted_navigation;
                }
            }
            const auto menu=menu_edges.find(ModuleKey{d.key,module_position,m,l});
            if(menu!=menu_edges.end())for(const auto& edge:menu->second){
                for(const auto& ref:navigation.at(edge.target)){
                    if(row.menu_navigation_paths.size()>=128||emitted_menu_paths>=4096){out.truncated=true;break;}
                    row.menu_navigation_paths.push_back({ref,edge.array,edge.row,edge.parent_type});++emitted_menu_paths;
                }
            }
            if(linked)for(int p:parents->second){
                if(row.control_parents.size()>=256||emitted_parents>=4096){out.truncated=true;break;}
                row.control_parents.push_back(scalars_at(p,16982));++emitted_parents;
            }
            std::vector<int> definition_targets{d.position,d.numeric,row.numeric_object_position,d.a,d.b};
            std::set<int> seen_definition_targets;
            for(int target:definition_targets){
                if(!seen_definition_targets.insert(target).second)continue;
                const auto refs=navigation.find(target);if(refs==navigation.end())continue;
                for(const auto& ref:refs->second){
                    if(row.definition_navigation_references.size()>=128||emitted_definition_refs>=4096){out.truncated=true;break;}
                    row.definition_navigation_references.push_back(ref);++emitted_definition_refs;
                }
            }
            out.rows.push_back(std::move(row));
        }
    }
    int family_visits=0;
    for(auto& [target,nodes]:indexed_node_arrays){
        std::sort(nodes.begin(),nodes.end());nodes.erase(std::unique(nodes.begin(),nodes.end()),nodes.end());
        for(int node:nodes){
            auto choices=choice_arrays.find(module_nodes.at(node));if(choices==choice_arrays.end())continue;
            auto& members=choices->second;std::sort(members.begin(),members.end());members.erase(std::unique(members.begin(),members.end()),members.end());
            for(int choice:members){
                if(++family_visits>1'000'000){family_truncated=true;break;}
                const auto [kind,label_pos]=family_choices.at(choice);
                for(const auto& ref:navigation.at(target)){
                    if(!ecu_roots.contains(ref.root_position))continue;
                    if(out.family_sources.size()>=4096){family_truncated=true;break;}
                    out.family_sources.push_back({ref,node,module_nodes.at(node),choice,label_pos,kind==1?"E39":"E39A"});
                }
                if(out.family_sources.size()>=4096)break;
            }
            if(family_visits>1'000'000||out.family_sources.size()>=4096)break;
        }
        if(family_visits>1'000'000||out.family_sources.size()>=4096){family_truncated=true;break;}
    }
    int selection_refs=0;
    for(auto& source:selection_sources){
        std::vector<int> targets{source.object_position};
        for(int p:source.array_positions)if(std::find(targets.begin(),targets.end(),p)==targets.end())targets.push_back(p);
        for(int target:targets){
            const auto matches=navigation.find(target);if(matches==navigation.end())continue;
            for(const auto& ref:matches->second){
                if(source.navigation_references.size()>=128||selection_refs>=4096){selection_truncated=true;break;}
                source.navigation_references.push_back(ref);++selection_refs;
            }
        }
    }
    out.selection_sources=std::move(selection_sources);out.truncated=out.truncated||selection_truncated||family_truncated;
    // Co-occurrence in the identical root/state only; shared definitions are not module evidence.
    using StateKey=std::pair<int,int>;
    std::map<StateKey,std::vector<int>> family_by_state,selection_by_state;
    for(std::size_t i=0;i<out.family_sources.size();++i){
        const auto& ref=out.family_sources[i].reference;
        family_by_state[{ref.root_position,ref.state_position}].push_back(static_cast<int>(i));
    }
    for(std::size_t i=0;i<out.selection_sources.size();++i)
        for(const auto& ref:out.selection_sources[i].navigation_references)
            selection_by_state[{ref.root_position,ref.state_position}].push_back(static_cast<int>(i));
    int emitted_family_joins=0,emitted_selection_joins=0;
    for(auto& row:out.rows){
        std::set<StateKey> states_for_row;
        for(const auto& ref:row.module_navigation_references)states_for_row.emplace(ref.root_position,ref.state_position);
        for(const auto& path:row.menu_navigation_paths)states_for_row.emplace(path.reference.root_position,path.reference.state_position);
        std::set<int> family_indices,selection_indices;
        const auto join=[&](const auto& map,const StateKey& state,auto& retained,int& emitted){
            const auto found=map.find(state);if(found==map.end())return;
            for(int index:found->second){
                if(retained.contains(index))continue;
                if(retained.size()>=128||emitted>=4096){out.truncated=true;break;}
                retained.insert(index);++emitted;
            }
        };
        for(const auto& state:states_for_row){
            join(family_by_state,state,family_indices,emitted_family_joins);
            join(selection_by_state,state,selection_indices,emitted_selection_joins);
        }
        row.shared_family_source_indices.assign(family_indices.begin(),family_indices.end());
        row.shared_selection_source_indices.assign(selection_indices.begin(),selection_indices.end());
    }
    return out;
}

inline std::string encode(const Report& r){
    std::ostringstream s;s.imbue(std::locale::classic());s<<std::setprecision(17);
    const auto nullable=[](std::optional<int> n){return n?std::to_string(*n):std::string("null");};
    s<<"{\"schema\":\"camarodiag-vat-local-numeric-v1\",\"fullVatValidated\":false,"
        "\"vehicleApplicabilityVerified\":false,\"permitsTransmission\":false,\"sourceVatSha256\":"<<json::quote(r.source_vat_sha256)
     <<",\"sourceVatBytes\":"<<r.source_vat_bytes<<",\"stringGroups\":"<<r.string_groups
     <<",\"graphObjects\":"<<r.graph_objects<<",\"graphArrays\":"<<r.graph_arrays<<",\"matchedDefinitions\":"<<r.matched_definitions
     <<",\"unresolvedDefinitions\":"<<r.unresolved_definitions<<",\"typedArrayMismatches\":"<<r.typed_array_mismatches
     <<",\"navigationIndexed\":"<<(r.navigation_indexed?"true":"false")
     <<",\"truncated\":"<<(r.truncated?"true":"false")<<",\"directoryRows\":[";
    for(std::size_t i=0;i<r.directory_rows.size();++i){
        if(i)s<<',';
        const auto& row=r.directory_rows[i];
        s<<"{\"rowPosition\":"<<row.row_position<<",\"label\":"<<json::quote(row.label)
         <<",\"childGroupPosition\":"<<nullable(row.child_group_position)<<",\"indexPositions\":[";
        for(std::size_t j=0;j<row.index_positions.size();++j){if(j)s<<',';s<<row.index_positions[j];}
        s<<"]}";
    }
    s<<"],\"vehicleChoices\":[";
    for(std::size_t i=0;i<r.vehicle_choices.size();++i){
        if(i)s<<',';
        const auto& c=r.vehicle_choices[i];
        s<<"{\"vehicleRowPosition\":"<<c.vehicle_row_position<<",\"rootGroupPosition\":"<<c.root_group_position
         <<",\"carrierRowPosition\":"<<c.carrier_row_position<<",\"questionGroupPosition\":"<<c.question_group_position
         <<",\"question\":"<<json::quote(c.question)<<",\"choiceRowPosition\":"<<c.choice_row_position
         <<",\"choice\":"<<json::quote(c.choice)<<'}';
    }
    s<<"],\"selectionSources\":[";
    for(std::size_t i=0;i<r.selection_sources.size();++i){
        if(i)s<<',';
        const auto& source=r.selection_sources[i];
        s<<"{\"kind\":"<<json::quote(source.kind)<<",\"objectPosition\":"<<source.object_position
         <<",\"conditionStringPosition\":"<<source.condition_string_position<<",\"arrayPositions\":[";
        for(std::size_t j=0;j<source.array_positions.size();++j){if(j)s<<',';s<<source.array_positions[j];}
        s<<"],\"navigationReferences\":[";
        for(std::size_t j=0;j<source.navigation_references.size();++j){
            if(j)s<<',';
            const auto& ref=source.navigation_references[j];
            s<<"{\"rootPosition\":"<<ref.root_position<<",\"statePosition\":"<<ref.state_position<<",\"targetPosition\":"<<ref.target_position<<'}';
        }
        s<<"]}";
    }
    s<<"],\"familySources\":[";
    for(std::size_t i=0;i<r.family_sources.size();++i){
        if(i)s<<',';
        const auto& source=r.family_sources[i];const auto& ref=source.reference;
        s<<"{\"reference\":{\"rootPosition\":"<<ref.root_position<<",\"statePosition\":"<<ref.state_position<<",\"targetPosition\":"<<ref.target_position
         <<"},\"moduleNodePosition\":"<<source.module_node_position<<",\"choiceArrayPosition\":"<<source.choice_array_position
         <<",\"choiceObjectPosition\":"<<source.choice_object_position<<",\"familyStringPosition\":"<<source.family_string_position
         <<",\"family\":"<<json::quote(source.family)<<'}';
    }
    s<<"],\"rows\":[";
    const auto object=[&](const ObjectCandidate& o){
        s<<"{\"position\":"<<o.position<<",\"scalarFields\":[";
        bool first_field=true;
        for(const auto& f:o.scalar_fields){
            if(!first_field)s<<',';
            first_field=false;
            s<<"{\"index\":"<<f.index<<",\"tag\":"<<f.tag<<",\"value\":"<<f.value<<'}';
        }
        s<<"]}";
    };
    bool first=true;
    for(const auto& row:r.rows){
        if(!first)s<<',';
        first=false;
        s<<"{\"definitionPosition\":"<<row.definition_position
         <<",\"keyStringPosition\":"<<row.key_string_position<<",\"labelStringPosition\":"<<row.label_string_position
         <<",\"numericArrayPosition\":"<<row.numeric_array_position<<",\"numericObjectPosition\":"<<row.numeric_object_position
         <<",\"conversionArrayPositions\":["<<row.conversion_array_positions[0]<<','<<row.conversion_array_positions[1]<<']'
         <<",\"definitionKey\":"<<json::quote(row.definition_key)
         <<",\"moduleStringPosition\":"<<row.module_string_position
         <<",\"module\":"<<json::quote(row.module)
         <<",\"label\":"<<json::quote(row.label)<<",\"moduleLabelObjectPositions\":[";
        for(std::size_t i=0;i<row.module_label_object_positions.size();++i){if(i)s<<',';s<<row.module_label_object_positions[i];}
        s<<"],\"linkedControlParent\":"<<(row.linked_control_parent?"true":"false")
         <<",\"numericFields\":[";
        for(std::size_t i=0;i<row.numeric_fields.size();++i){if(i)s<<',';s<<row.numeric_fields[i];}
        s<<"],\"conversionArrayCounts\":["<<nullable(row.conversion_array_counts[0])<<','
         <<nullable(row.conversion_array_counts[1])<<"],\"conversionObjects\":[";
        for(std::size_t i=0;i<row.conversion_objects.size();++i){
            if(i)s<<',';
            if(row.conversion_objects[i])object(*row.conversion_objects[i]);else s<<"null";
        }
        s<<"],\"controlParents\":[";
        for(std::size_t i=0;i<row.control_parents.size();++i){if(i)s<<',';object(row.control_parents[i]);}
        s<<"],\"moduleNavigationReferences\":[";
        for(std::size_t i=0;i<row.module_navigation_references.size();++i){
            if(i)s<<',';
            const auto& ref=row.module_navigation_references[i];
            s<<"{\"rootPosition\":"<<ref.root_position<<",\"statePosition\":"<<ref.state_position<<",\"targetPosition\":"<<ref.target_position<<'}';
        }
        s<<"],\"menuNavigationPaths\":[";
        for(std::size_t i=0;i<row.menu_navigation_paths.size();++i){
            if(i)s<<',';
            const auto& path=row.menu_navigation_paths[i];
            const auto& ref=path.reference;
            s<<"{\"reference\":{\"rootPosition\":"<<ref.root_position<<",\"statePosition\":"<<ref.state_position<<",\"targetPosition\":"<<ref.target_position
             <<"},\"arrayPosition\":"<<path.array_position<<",\"labelRowPosition\":"<<path.label_row_position
             <<",\"parentType\":"<<nullable(path.parent_type)<<'}';
        }
        s<<"],\"definitionNavigationReferences\":[";
        for(std::size_t i=0;i<row.definition_navigation_references.size();++i){
            if(i)s<<',';
            const auto& ref=row.definition_navigation_references[i];
            s<<"{\"rootPosition\":"<<ref.root_position<<",\"statePosition\":"<<ref.state_position<<",\"targetPosition\":"<<ref.target_position<<'}';
        }
        s<<"],\"sharedFamilySourceIndices\":[";
        for(std::size_t i=0;i<row.shared_family_source_indices.size();++i){if(i)s<<',';s<<row.shared_family_source_indices[i];}
        s<<"],\"sharedSelectionSourceIndices\":[";
        for(std::size_t i=0;i<row.shared_selection_source_indices.size();++i){if(i)s<<',';s<<row.shared_selection_source_indices[i];}
        s<<"]}";
    }
    s<<"]}";return s.str();
}
// Classic single-disk ZIP, exact member name; only the selected member is
// inflated, with its declared size and CRC checked. No path extraction.
inline Report inspect_input(std::FILE* source,int size){
    Reader r(source,size);
    r.seek(0);
    if(r.read(4,size)!=0x04034b50){r.seek(0);return inspect(source,size);}
    struct Entry{std::uint32_t crc{},compressed{},length{},local{};unsigned flags{},method{};};
    std::optional<Entry> member;
    const int lower=std::max(0,size-65557);
    std::vector<unsigned char> footer(static_cast<std::size_t>(size-lower));
    r.seek(lower);need(std::fread(footer.data(),1,footer.size(),source)==footer.size());
    const auto le=[&](std::size_t p,unsigned n){
        need(p<=footer.size()&&n<=footer.size()-p);std::uint32_t v=0;
        for(unsigned i=0;i<n;++i)v|=std::uint32_t(footer[p+i])<<(8*i);
        return v;
    };
    std::optional<std::size_t> eocd;
    for(std::size_t p=footer.size()-22;;--p){
        if(le(p,4)==0x06054b50&&p+22+le(p+20,2)==footer.size()){eocd=p;break;}
        if(p==0)break;
    }
    need(eocd.has_value());const auto e=*eocd;
    const unsigned entries=le(e+10,2);
    need(le(e+4,2)==0&&le(e+6,2)==0&&le(e+8,2)==entries&&entries>=1&&entries<=16);
    const auto central=le(e+16,4),central_length=le(e+12,4);
    need(std::uint64_t(central)+central_length==static_cast<std::uint64_t>(lower)+e);
    const int central_end=lower+static_cast<int>(e);
    need(central<=static_cast<unsigned>(central_end));
    r.seek(static_cast<int>(central));
    const auto u16=[&](int limit){return static_cast<unsigned>(r.read(2,limit));};
    const auto u32=[&](int limit){return static_cast<std::uint32_t>(r.read(4,limit));};
    const auto skip=[&](unsigned n,int limit){need(n<=static_cast<unsigned>(limit-r.pos()));r.seek(r.pos()+static_cast<int>(n));};
    const auto string=[&](unsigned n,int limit){need(n<=4096);std::string value;
        for(unsigned i=0;i<n;++i)value+=static_cast<char>(r.read(1,limit));
        return value;};
    for(unsigned i=0;i<entries;++i){
        need(u32(central_end)==0x02014b50);skip(4,central_end);
        Entry a{};a.flags=u16(central_end);a.method=u16(central_end);skip(4,central_end);
        a.crc=u32(central_end);a.compressed=u32(central_end);a.length=u32(central_end);
        const auto n=u16(central_end),extra=u16(central_end),comment=u16(central_end),disk=u16(central_end);
        need(disk==0);skip(6,central_end);a.local=u32(central_end);
        const auto name=string(n,central_end);skip(extra+comment,central_end);
        if(name=="BinaryFile/vatbin.bin"){
            need(!member&&a.length>=84&&a.length<=static_cast<unsigned>(max_file)&&a.compressed>0&&
                a.compressed<=central&&a.local<central&&(a.method==0||a.method==8)&&(a.flags&~0x080eu)==0);
            member=a;
        }
    }
    need(r.pos()==central_end&&member.has_value());const auto a=*member;
    r.seek(static_cast<int>(a.local));const int boundary=static_cast<int>(central);
    need(u32(boundary)==0x04034b50);skip(2,boundary);
    need(u16(boundary)==a.flags&&u16(boundary)==a.method);skip(4,boundary);
    const auto local_crc=u32(boundary),local_compressed=u32(boundary),local_length=u32(boundary);
    if(!(a.flags&8))need(local_crc==a.crc&&local_compressed==a.compressed&&local_length==a.length);
    const auto name_length=u16(boundary),extra_length=u16(boundary);
    need(string(name_length,boundary)=="BinaryFile/vatbin.bin");skip(extra_length,boundary);
    need(a.compressed<=static_cast<unsigned>(boundary-r.pos()));
    const auto close_file=[](std::FILE* f){if(f)std::fclose(f);};
    std::unique_ptr<std::FILE,decltype(close_file)> backing(std::tmpfile(),close_file);
    need(bool(backing));
    std::array<unsigned char,65536> input{},output{};
    std::uint32_t remaining=a.compressed;std::uint64_t length=0;
    uLong crc=crc32(0L,Z_NULL,0);
    const auto emit=[&](const unsigned char* data,unsigned n){
        need(n<=a.length-length&&std::fwrite(data,1,n,backing.get())==n);
        crc=crc32(crc,data,n);length+=n;
    };
    if(a.method==0){
        need(a.compressed==a.length);
        while(remaining){
            const auto n=std::min<std::uint32_t>(remaining,input.size());
            need(std::fread(input.data(),1,n,source)==n);remaining-=n;emit(input.data(),n);
        }
    }else{
        z_stream z{};need(inflateInit2(&z,-MAX_WBITS)==Z_OK);
        struct End{z_stream* z;~End(){inflateEnd(z);}} guard{&z};
        for(;;){
            if(!z.avail_in&&remaining){
                const auto n=std::min<std::uint32_t>(remaining,input.size());
                need(std::fread(input.data(),1,n,source)==n);remaining-=n;
                z.next_in=input.data();z.avail_in=n;
            }
            const auto before=z.avail_in;
            z.next_out=output.data();z.avail_out=output.size();
            const int rc=inflate(&z,Z_NO_FLUSH);
            const auto produced=static_cast<unsigned>(output.size()-z.avail_out);
            emit(output.data(),produced);
            if(rc==Z_STREAM_END){need(!remaining&&!z.avail_in);break;}
            need(rc==Z_OK&&(produced||z.avail_in<before));
        }
    }
    need(length==a.length&&crc==a.crc&&std::fflush(backing.get())==0&&fseeko(backing.get(),0,SEEK_SET)==0);
    return inspect(backing.get(),static_cast<int>(length));
}
inline int cli(int argc,char** argv){
    if(argc!=3||std::string_view(argv[1])!=command||!argv[2][0]||argv[2][0]=='-'){
        std::fputs("Usage: --inspect-vat-numeric vatbin.bin | deliverable.zip\n",stderr);return 2;
    }
    try{
        const int fd=open(argv[2],O_RDONLY|O_NOFOLLOW|O_CLOEXEC|O_NONBLOCK);
        need(fd>=0);
        auto* raw=fdopen(fd,"rb");if(!raw){close(fd);need(false);}
        const auto close_file=[](std::FILE* f){if(f)std::fclose(f);};
        std::unique_ptr<std::FILE,decltype(close_file)> file(raw,close_file);
        struct stat before{},after{};
        need(fstat(fd,&before)==0&&S_ISREG(before.st_mode)&&before.st_size>=84&&before.st_size<=max_file);
        const auto result=inspect_input(raw,static_cast<int>(before.st_size));
        need(fstat(fd,&after)==0&&before.st_dev==after.st_dev&&before.st_ino==after.st_ino&&before.st_size==after.st_size&&
            before.st_mtim.tv_sec==after.st_mtim.tv_sec&&before.st_mtim.tv_nsec==after.st_mtim.tv_nsec&&
            before.st_ctim.tv_sec==after.st_ctim.tv_sec&&before.st_ctim.tv_nsec==after.st_ctim.tv_nsec);
        const auto report=encode(result);
        std::puts(report.c_str());return 0;
    }catch(...){std::fputs("VAT numeric inspection failed; no partial report published.\n",stderr);return 2;}
}
}
