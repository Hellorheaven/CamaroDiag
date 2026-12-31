#include "vat_numeric_review.hpp"
#include <cassert>
namespace {
using Bytes=std::vector<unsigned char>;
void put(Bytes& b,std::uint64_t n,unsigned width=4){for(unsigned i=0;i<width;++i)b.push_back(static_cast<unsigned char>(n>>(i*8)));}
void at(Bytes& b,std::size_t p,std::uint32_t n){for(unsigned i=0;i<4;++i)b[p+i]=static_cast<unsigned char>(n>>(i*8));}
Bytes fixture(bool wrong_label=false,bool wrong_type=false,bool duplicate_module=false,bool with_navigation=false,bool bad_navigation=false,int extension=0,bool indirect_navigation=false,bool selection=false,int family=0,bool separate_family_state=false,bool definition_navigation=false){
    Bytes b(84);
    const auto text=[&](std::string_view s){
        const auto start=b.size();put(b,1);put(b,0,2);
        for(unsigned char c:s)put(b,c,2);
        put(b,0,2);return start;
    };
    const auto key=text("100_200"),module=text("HVAC Control Module"),
        label=text("Mode Door Position"),other=text("Mode Door Motor Command");
    const auto second_module=duplicate_module?text("HVAC Control Module"):module;
    const auto vehicle=with_navigation?text("2012 Chevrolet Camaro (Global)"):0;
    const auto engine_question=with_navigation?text("Engine Identifier"):0,lfx=with_navigation?text("3.6L (LFX)"):0,unrelated=with_navigation?text("6.2L (LS3)"):0;
    const auto rule=selection?text(cd::vat_numeric::lfx_rule):0,zeta=selection?text(cd::vat_numeric::zeta_rule):0,t43=selection?text(cd::vat_numeric::t43_choice):0;
    const auto ecu_root=family?text("Navigation ECU ID/fixture"):0,node_label=family?text("Module Data Node"):0;
    const auto e39=family?text(family==1?"Engine Control Module$E39 - 6cyl":"Engine Control Module$E390"):0,
        e39a=family?text(family==1?"Engine Control Module$E39A - 6cyl":"Engine Control Module$E39AX"):0;
    const auto end=b.size();std::size_t root_start=0;
    if(with_navigation){
        const auto record=end+44,property=record+176,child=property+8,index=child+32;
        root_start=index+(indirect_navigation?60:36)+(selection?12:0)+(family?12:0)+(definition_navigation?12:0);const auto target=root_start+56+(separate_family_state?56:28);
        for(int i=0;i<11;++i)put(b,i==0?0xffffffffu:i==5?index:i==9?property:i==10?child:0);
        const auto directory_record=[&](std::size_t name,std::size_t group){put(b,0);put(b,name);for(int i=0;i<8;++i)put(b,0);put(b,group);};
        directory_record(vehicle,child);directory_record(0,child+16);directory_record(lfx,0);directory_record(unrelated,0);
        put(b,0);put(b,0);
        put(b,0);put(b,0);put(b,1);put(b,record+44);
        put(b,engine_question);put(b,0);put(b,1);put(b,record+88);
        put(b,0);put(b,0);put(b,record);
        for(int i=0;i<2;++i){put(b,root_start);put(b,7);put(b,target+(bad_navigation?4:0));}
        if(indirect_navigation){
            put(b,root_start);put(b,7);put(b,target+276+(extension?12:0));
            put(b,root_start);put(b,7);put(b,target+356+(duplicate_module?60:0)+(extension?12:0));
        }
        if(selection){put(b,root_start);put(b,7);put(b,target+300+(duplicate_module?60:0)+(extension?12:0));}
        if(definition_navigation){put(b,root_start);put(b,7);put(b,target+60);}
        if(family){put(b,root_start);put(b,separate_family_state?8:7);put(b,target+300+(duplicate_module?60:0)+(extension?12:0)+(selection?108:0)+144+80+(extension==0?0:extension==3?24:16)+(selection?24:0)+32);}
        put(b,0);put(b,family?ecu_root:module);for(int i=0;i<4;++i)put(b,0);
        put(b,separate_family_state?2:1);put(b,root_start+56);for(int i=0;i<6;++i)put(b,0);
        put(b,7);for(int i=0;i<6;++i)put(b,0);
        if(separate_family_state){put(b,8);for(int i=0;i<6;++i)put(b,0);}
        assert(b.size()==target);
    }else while(b.size()%4)b.push_back(0);
    const auto graph=b.size(),arrays=graph+300+(duplicate_module?60:0)+(extension?12:0)+(selection?108:0)+(family?144:0);
    const auto obj=[&](int t,int id,int n){put(b,t);put(b,id);put(b,n);};
    const auto number=[&](double v){put(b,std::bit_cast<std::uint64_t>(v),8);};
    const auto field=[&](int tag,double v){put(b,tag);number(v);};
    const auto arr=[&](int t,int n){put(b,6);put(b,1);put(b,t);put(b,n);};
    obj(16924,1,4);field(3,1);field(5,key);field(5,module);field(5,label);
    obj(17297,2,extension?9:8);field(5,key);field(6,arrays);field(6,arrays+24);
    field(3,1);field(6,arrays+40);field(5,wrong_label?other:label);field(5,0);field(5,0);
    if(extension)field(extension==4?3:6,arrays+80);
    obj(17283,3,8);for(int v:{9,8355,1,0,2,3,4})field(3,v);field(5,0);
    obj(16982,4,1);field(6,arrays+56);
    if(duplicate_module){obj(16924,5,4);field(3,1);field(5,key);field(5,second_module);field(5,label);}
    const auto rule_array=arrays+80+(extension==0?0:extension==3?24:16);
    if(selection){obj(17157,6,3);field(3,0);field(5,t43);field(6,rule_array);obj(17423,7,4);field(3,0);field(5,zeta);field(6,rule_array);field(6,arrays+24);}
    const auto family_object=arrays-144,family_array=rule_array+(selection?24:0);
    if(family){obj(17157,8,3);field(3,0);field(5,e39);field(6,arrays+24);obj(17157,9,3);field(3,0);field(5,e39a);field(6,arrays+24);obj(17160,10,3);field(3,0);field(5,node_label);field(6,family_array);}
    assert(b.size()==arrays);
    arr(17283,1);number(wrong_type?graph:graph+168+(extension?12:0));
    arr(17276,0);arr(17276,0);arr(16924,1);number(graph);
    if(extension){arr(extension==2?3:5,extension==3?1:0);if(extension==3)number(0);}
    if(selection){assert(b.size()==rule_array);arr(5,1);number(rule);}
    if(family){assert(b.size()==family_array);arr(17157,2);number(family_object);number(family_object+48);arr(17160,1);number(family_object+96);}
    at(b,0,0x4ff);at(b,8,static_cast<std::uint32_t>(b.size()-20));at(b,16,2);
    at(b,24,15);at(b,28,96);at(b,32,(duplicate_module?5:4)+(with_navigation?4:0)+(selection?3:0)+(family?4:0));at(b,36,84);at(b,40,static_cast<std::uint32_t>(end));
    at(b,44,with_navigation?1:0);at(b,48,static_cast<std::uint32_t>(root_start));
    at(b,52,static_cast<std::uint32_t>(graph));at(b,60,static_cast<std::uint32_t>(b.size()));
    return b;
}
Bytes zip(const Bytes& data){
    constexpr std::string_view name="BinaryFile/vatbin.bin";
    const auto crc=crc32(crc32(0L,Z_NULL,0),data.data(),static_cast<unsigned>(data.size()));
    Bytes b;
    put(b,0x04034b50);put(b,20,2);put(b,0,2);put(b,0,2);put(b,0);put(b,crc);
    put(b,data.size());put(b,data.size());put(b,name.size(),2);put(b,0,2);
    b.insert(b.end(),name.begin(),name.end());b.insert(b.end(),data.begin(),data.end());
    const auto central=b.size();
    put(b,0x02014b50);put(b,20,2);put(b,20,2);put(b,0,2);put(b,0,2);put(b,0);put(b,crc);
    put(b,data.size());put(b,data.size());put(b,name.size(),2);put(b,0,2);put(b,0,2);
    put(b,0,2);put(b,0,2);put(b,0);put(b,0);
    b.insert(b.end(),name.begin(),name.end());
    const auto length=b.size()-central;
    put(b,0x06054b50);put(b,0,2);put(b,0,2);put(b,1,2);put(b,1,2);
    put(b,length);put(b,central);put(b,0,2);return b;
}
cd::vat_numeric::Report review(const Bytes& b){
    const auto close=[](std::FILE* f){if(f)std::fclose(f);};
    std::unique_ptr<std::FILE,decltype(close)> f(std::tmpfile(),close);
    assert(f&&std::fwrite(b.data(),1,b.size(),f.get())==b.size()&&std::fflush(f.get())==0);
    return cd::vat_numeric::inspect_input(f.get(),static_cast<int>(b.size()));
}
}
int main(){
    const auto original=fixture();
    const auto r=review(original);
    assert(r.source_vat_bytes==static_cast<int>(original.size())&&r.source_vat_sha256.size()==64);
    assert(r.rows.size()==1&&r.rows[0].key_string_position==84&&r.rows[0].definition_key=="100_200"&&
        r.rows[0].numeric_object_position==r.rows[0].definition_position+108&&
        r.rows[0].conversion_array_positions[0]==r.rows[0].numeric_array_position+24);
    assert(review(fixture(true,false)).source_vat_sha256!=r.source_vat_sha256);
    assert(r.rows.size()==1&&r.rows[0].linked_control_parent&&r.rows[0].numeric_fields[1]==8355&&r.rows[0].control_parents.size()==1);
    assert(r.rows[0].conversion_array_counts[0]==0&&r.rows[0].conversion_array_counts[1]==0);
    assert(cd::vat_numeric::encode(r).find("\"permitsTransmission\":false")!=std::string::npos);
    assert(review(fixture(true,false)).rows.empty());
    assert(review(fixture(false,false,false,false,false,1)).rows.size()==1);
    assert(review(fixture(true,false,false,false,false,1)).rows.empty());
    for(int variant:{2,3,4})for(bool unmatched:{false,true}){
        bool invalid=false;try{review(fixture(unmatched,false,false,false,false,variant));}
        catch(const std::invalid_argument&){invalid=true;}assert(invalid);
    }
    const auto mismatch=review(fixture(false,true));
    assert(mismatch.rows.empty()&&mismatch.unresolved_definitions==1&&mismatch.typed_array_mismatches==1);
    const auto shared=review(fixture(false,false,true));
    assert(shared.rows.size()==2&&shared.rows[0].module_label_object_positions.size()==1&&
        shared.rows[1].module_label_object_positions.size()==1&&
        shared.rows[1].module_label_object_positions[0]==shared.rows[0].module_label_object_positions[0]+300);
    assert(shared.rows.size()==2&&shared.rows[0].module==shared.rows[1].module&&
        shared.rows[0].module_string_position!=shared.rows[1].module_string_position&&
        shared.rows[0].linked_control_parent&&!shared.rows[1].linked_control_parent&&shared.rows[1].control_parents.empty());
    const auto nav=review(fixture(false,false,true,true));
    assert(nav.directory_rows.size()==3&&nav.directory_rows[0].label=="2012 Chevrolet Camaro (Global)"&&
        nav.directory_rows[0].index_positions.size()==1&&nav.directory_rows[0].child_group_position.has_value());
    assert(nav.vehicle_choices.size()==1&&nav.vehicle_choices[0].choice=="3.6L (LFX)"&&
        nav.vehicle_choices[0].vehicle_row_position==nav.directory_rows[0].row_position);
    assert(nav.navigation_indexed&&nav.rows.size()==2&&nav.rows[0].module_navigation_references.size()==1&&
        nav.rows[0].module_navigation_references[0].target_position==nav.rows[0].module_label_object_positions[0]&&
        nav.rows[1].module_navigation_references.empty());
    const auto indirect=review(fixture(false,false,true,true,false,0,true));
    assert(indirect.rows.size()==2&&indirect.rows[0].menu_navigation_paths.size()==2&&indirect.rows[1].menu_navigation_paths.empty());
    const auto& first=indirect.rows[0].menu_navigation_paths[0];
    const auto& second=indirect.rows[0].menu_navigation_paths[1];
    assert(first.parent_type==16982&&first.reference.target_position==indirect.rows[0].control_parents[0].position);
    assert(!second.parent_type&&second.reference.target_position==second.array_position&&first.array_position==second.array_position);
    assert(first.label_row_position==indirect.rows[0].module_label_object_positions[0]&&second.label_row_position==first.label_row_position);
    const auto selected=review(fixture(false,false,false,true,false,0,false,true));
    assert(selected.selection_sources.size()==2);
    const auto& zeta=selected.selection_sources[0];const auto& lfx=selected.selection_sources[1];
    assert(zeta.kind=="ZETA_E39"&&zeta.navigation_references.empty()&&lfx.kind=="LFX_T43"&&lfx.navigation_references.size()==1);
    assert(lfx.array_positions.size()==1&&lfx.navigation_references[0].target_position==lfx.object_position);
    const auto families=review(fixture(false,false,false,true,false,0,false,false,1)).family_sources;
    assert(families.size()==2&&families[0].family=="E39"&&families[1].family=="E39A"&&families[0].reference==families[1].reference&&families[0].choice_object_position!=families[1].choice_object_position);
    const auto joined=review(fixture(false,false,true,true,false,0,false,true,1,false,true));
    assert(joined.rows.size()==2&&(joined.rows[0].shared_family_source_indices==std::vector<int>{0,1})&&
        joined.rows[0].shared_selection_source_indices.size()==1&&joined.selection_sources[joined.rows[0].shared_selection_source_indices[0]].kind=="LFX_T43"&&
        joined.rows[1].shared_family_source_indices.empty()&&joined.rows[1].shared_selection_source_indices.empty()&&
        joined.rows[0].definition_navigation_references.size()==1&&joined.rows[1].definition_navigation_references.size()==1);
    const auto separate=review(fixture(false,false,false,true,false,0,false,false,1,true));
    assert(separate.family_sources.size()==2&&separate.rows[0].shared_family_source_indices.empty());
    assert(review(fixture(false,false,false,true,false,0,false,false,2)).family_sources.empty());
    bool invalid_nav=false;try{review(fixture(false,false,false,true,true));}catch(const std::invalid_argument&){invalid_nav=true;}
    assert(invalid_nav);
    auto archive=zip(original);const auto zipped=review(archive);
    assert(zipped.rows.size()==1&&zipped.rows[0].definition_key==r.rows[0].definition_key&&zipped.source_vat_sha256==r.source_vat_sha256&&zipped.source_vat_bytes==r.source_vat_bytes);
    archive[30+std::string_view("BinaryFile/vatbin.bin").size()+4]^=1;
    bool refused=false;try{review(archive);}catch(const std::invalid_argument&){refused=true;}
    assert(refused);
}
