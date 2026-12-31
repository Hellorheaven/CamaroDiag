#include "knowledge_native.hpp"
#include "native_json.hpp"
#include <openssl/crypto.h>
#include <algorithm>
#include <set>
#include <map>
#include <curl/curl.h>
#include <memory>
#include <stdexcept>
#include <regex>
namespace cd::knowledge {
namespace {
void require(bool ok){if(!ok)throw std::invalid_argument("Invalid documentary lookup");}
std::string text(const json::Value& row,std::string_view name,std::size_t limit){
    const auto& s=row.at(name).string();require(!s.empty()&&s.size()<=limit);return s;
}
std::string optional_text(const json::Value& row,std::string_view name,std::size_t limit){
    const auto* value=row.find(name);if(!value||value->null())return {};
    return text(row,name,limit);
}
bool valid_https(std::string_view url){
    if(!url.starts_with("https://"))return false;
    std::unique_ptr<CURLU,decltype(&curl_url_cleanup)> u(curl_url(),curl_url_cleanup);
    if(!u||curl_url_set(u.get(),CURLUPART_URL,std::string(url).c_str(),CURLU_DISALLOW_USER)!=CURLUE_OK)return false;
    char* host=nullptr;const auto status=curl_url_get(u.get(),CURLUPART_HOST,&host,0);
    std::unique_ptr<char,decltype(&curl_free)> holder(host,curl_free);
    return status==CURLUE_OK&&host&&*host;
}
std::string scope_text(const json::Value& row,bool legacy){
    const auto& scope=legacy?row:row.at("scope");
    constexpr std::string_view fields[]{"make","model","year","year_from","year_to","year_min","year_max","engine","engine_rpo_any","market",
        "generation","module","transmission","equipment","rpo","body_scope","build_until","applications","applicable_makes","applicability",
        "protocol_status","symptom_bytes","unverified_scope"};
    std::string out;
    auto append=[&](std::string_view field,std::string value){if(!value.empty()){if(!out.empty())out+=" · ";out+=field;out+=": ";out+=value;}};
    for(const auto field:fields)if(const auto* value=scope.find(field);value&&!value->null()){
        const auto* str=std::get_if<std::string>(&value->data);
        auto label=str?*str:json::serialize(*value,16384);require(label.size()<=16384);append(field,std::move(label));
    }
    if(const auto* structured=row.find("diagnostic_v2"))if(const auto* applicability=structured->find("applicability"))
        append("diagnostic_v2",json::serialize(*applicability,65536));
    return out;
}
std::vector<std::string> strings(const json::Value& row,std::string_view name){
    const auto* value=row.find(name);if(!value)return {};
    const auto& list=value->array();require(list.size()<=128);
    std::vector<std::string> out;
    for(const auto& item:list){const auto& s=item.string();require(!s.empty()&&s.size()<=512);out.push_back(s);}
    return out;
}
std::string upper(std::string s){
    for(auto& c:s)if(c>='a'&&c<='z')c=static_cast<char>(c-'a'+'A');
    return s;
}
bool has(const json::Value& row,std::string_view key){
    const auto* v=row.find(key);if(!v||v->null())return false;
    if(const auto* a=std::get_if<json::Value::Array>(&v->data))return !a->empty();
    if(const auto* str=std::get_if<std::string>(&v->data))return str->find_first_not_of(" \t\r\n")!=std::string::npos;
    return true;
}
std::string get_text(const json::Value& row,std::string_view key){return has(row,key)?row.at(key).string():"";}
std::string normalize(std::string s){
    const auto start=s.find_first_not_of(" \t\r\n");
    if(start==std::string::npos)return {};
    return upper(s.substr(start,s.find_last_not_of(" \t\r\n")-start+1));
}
bool generic(const std::string& s){
    const auto n=normalize(s);return n.empty()||n=="ALL"||n=="ALL ENGINES"||n=="ALL DOCUMENTED"||n=="UNKNOWN"||n=="INCONNU";
}
ScopeRank worst(ScopeRank a,ScopeRank b){return std::max(a,b);}
ScopeRank field(const std::string& documented,const std::string& observed,bool mandatory=false){
    if(generic(documented))return mandatory?ScopeRank::unconfirmed:ScopeRank::documented;
    if(normalize(observed).empty())return ScopeRank::unconfirmed;
    return normalize(documented)==normalize(observed)?ScopeRank::documented:ScopeRank::conflict;
}
ScopeRank years(const json::Value& row,std::string_view lo,std::string_view hi,int year){
    if(!has(row,lo)||!has(row,hi))return ScopeRank::unconfirmed;
    const auto a=row.at(lo).signed_integer(),b=row.at(hi).signed_integer();
    require(a>=1886&&b<=2100&&a<=b);
    return year>=a&&year<=b?ScopeRank::documented:ScopeRank::conflict;
}
ScopeRank engine(const json::Value& row,const std::string& observed,bool exact_fuel){
    if(has(row,"engine_rpo_any")){
        const auto values=strings(row,"engine_rpo_any");
        if(normalize(observed).empty()||std::none_of(values.begin(),values.end(),[](const auto& x){return !generic(x);}))return ScopeRank::unconfirmed;
        return std::any_of(values.begin(),values.end(),[&](const auto& x){return !generic(x)&&normalize(x)==normalize(observed);})?ScopeRank::documented:exact_fuel?ScopeRank::conflict:ScopeRank::unconfirmed;
    }
    const auto e=get_text(row,"engine");
    return generic(e)?ScopeRank::unconfirmed:field(e,observed);
}
ScopeRank variant_rank(const json::Value& row,const VehicleScope& vehicle,bool exact_fuel){
    auto rank=worst(field(get_text(row,"make"),vehicle.make,true),field(get_text(row,"model"),vehicle.model,true));
    rank=worst(rank,years(row.at("model_year"),"from","to",vehicle.year));
    const auto& p=row.at("powertrain");
    if(has(p,"engine_codes")){
        const auto codes=strings(p,"engine_codes");
        if(normalize(vehicle.engine).empty()||std::none_of(codes.begin(),codes.end(),[](const auto& x){return !generic(x);}))
            rank=worst(rank,ScopeRank::unconfirmed);
        else if(std::none_of(codes.begin(),codes.end(),[&](const auto& x){return !generic(x)&&normalize(x)==normalize(vehicle.engine);}))
            rank=worst(rank,exact_fuel?ScopeRank::conflict:ScopeRank::unconfirmed);
    }else{
        const auto descriptor=get_text(p,"engine_descriptor");
        rank=worst(rank,generic(descriptor)?ScopeRank::unconfirmed:field(descriptor,vehicle.engine));
    }
    if(get_text(row,"scope_status")!="documented_scope")rank=worst(rank,ScopeRank::unconfirmed);
    const std::set<std::string_view> known{"make","model","model_year","powertrain","scope_status"};
    const std::set<std::string_view> known_power{"engine_codes","engine_descriptor","engine_code_namespace"};
    for(const auto& [key,value]:row.object()){(void)value;if(!known.contains(key)&&has(row,key))rank=worst(rank,ScopeRank::unconfirmed);}
    for(const auto& [key,value]:p.object()){(void)value;if(!known_power.contains(key)&&has(p,key))rank=worst(rank,ScopeRank::unconfirmed);}
    return rank;
}
ScopeRank evaluate(const json::Value& row,bool legacy,const VehicleScope* vehicle,const std::string& code){
    if(!vehicle)return ScopeRank::unconfirmed;
    const auto& v=*vehicle;const auto& scope=legacy?row:row.at("scope");
    auto rank=worst(field(get_text(scope,"make"),v.make,true),field(get_text(scope,"model"),v.model,true));
    if(has(scope,"year_min")||has(scope,"year_max"))rank=worst(rank,years(scope,"year_min","year_max",v.year));
    if(has(scope,"year"))rank=worst(rank,years(scope,"year","year",v.year));
    if(has(scope,"year_from")||has(scope,"year_to")||(!has(scope,"year_min")&&!has(scope,"year")))rank=worst(rank,years(scope,"year_from","year_to",v.year));
    rank=worst(rank,engine(scope,v.engine,code.empty()));
    if(legacy){
        constexpr std::string_view unresolved[]{"market","module","transmission","generation","equipment","body_scope","build_until","applicability",
            "protocol_status","symptom_bytes","rpo","applications","applicable_makes"};
        for(auto key:unresolved)if(has(scope,key))rank=worst(rank,ScopeRank::unconfirmed);
    }else{
        const std::set<std::string_view> known{"make","model","year","year_from","year_to","year_min","year_max","engine","engine_rpo_any"};
        for(const auto& [key,value]:scope.object()){(void)value;if(!known.contains(key)&&has(scope,key))rank=worst(rank,ScopeRank::unconfirmed);}
    }
    if(has(row,"diagnostic_v2")){
        const auto& std_record=row.at("diagnostic_v2");
        require(get_text(std_record,"schema")=="camarodiag-diagnostic-record-v2"&&get_text(std_record,"record_id")==get_text(row,"id"));
        const auto& app=std_record.at("applicability");const auto& variants=app.at("variants").array();
        require(!variants.empty()&&variants.size()<=128);
        auto alternative=ScopeRank::conflict;
        for(const auto& variant:variants)alternative=std::min(alternative,variant_rank(variant,v,code.empty()));
        rank=has(row,"applications")?worst(alternative,ScopeRank::unconfirmed):worst(rank,alternative);
        const auto* flag=app.find("requires_individual_verification");
        if(!flag||flag->null()||flag->boolean()||has(app,"additional_makes"))rank=worst(rank,ScopeRank::unconfirmed);
        const auto& diag=std_record.at("diagnostic");
        if(has(diag,"protocol_status")||has(diag,"symptom_bytes")||has(diag,"module_descriptor"))rank=worst(rank,ScopeRank::unconfirmed);
        const auto& condition=diag.at("condition");
        const auto required=condition.at("minimum_matching").unsigned_integer();
        const auto codes=strings(condition,"codes");
        if(required>1||(required==1&&std::none_of(codes.begin(),codes.end(),[&](const auto& x){return normalize(x)==code;})))
            rank=worst(rank,ScopeRank::unconfirmed);
    }else if(has(row,"applications")||has(row,"applicable_makes"))rank=ScopeRank::unconfirmed;
    if(has(row,"minimum_matching_dtcs")&&row.at("minimum_matching_dtcs").unsigned_integer()>1)rank=worst(rank,ScopeRank::unconfirmed);
    if(legacy&&!code.empty()){const auto dtcs=strings(row,"dtcs");if(std::none_of(dtcs.begin(),dtcs.end(),[&](const auto& x){return normalize(x)==code;}))rank=worst(rank,ScopeRank::unconfirmed);}
    return rank;
}
bool fuel_topic(std::string_view raw){
    const std::set<std::string_view> topics{"FLEXFUEL","PID:01:03","PID:01:04","PID:01:05","PID:01:06","PID:01:07","PID:01:08","PID:01:09","PID:01:0C","PID:01:51","PID:01:52"};
    return topics.contains(raw);
}
std::string normalize_code(std::string_view raw){
    const auto first=raw.find_first_not_of(" \t\r\n");
    require(first!=std::string_view::npos);
    raw=raw.substr(first,raw.find_last_not_of(" \t\r\n")-first+1);
    std::string code=upper(std::string(raw));
    if(fuel_topic(code))return code;
    require(code.size()==5&&std::string_view("PBCU").find(code[0])!=std::string_view::npos&&code[1]>='0'&&code[1]<='3'&&
        std::all_of(code.begin()+2,code.end(),[](char c){return (c>='0'&&c<='9')||(c>='A'&&c<='F');}));
    return code;
}
}
std::string_view scope_label(ScopeRank rank){switch(rank){case ScopeRank::documented:return "documented_scope";case ScopeRank::unconfirmed:return "scope_unconfirmed";default:return "conflict";}}
void validate_vehicle(const VehicleScope& vehicle){
    require(vehicle.year>=1886&&vehicle.year<=2100&&!normalize(vehicle.make).empty()&&!normalize(vehicle.model).empty());
    for(const auto* value:{&vehicle.make,&vehicle.model,&vehicle.engine}){
        require(value->size()<=96&&value->find('@')==std::string::npos&&std::none_of(value->begin(),value->end(),[](unsigned char c){return c<32||c==127;}));
        require(!std::regex_search(*value,std::regex("\\b[A-HJ-NPR-Z0-9]{17}\\b",std::regex::icase)));
    }
}
std::string query_documentary(const Head& head,std::span<const unsigned char> plain,std::string_view raw_code,bool french,const VehicleScope* vehicle){
    if(vehicle)validate_vehicle(*vehicle);
    const auto code=normalize_code(raw_code);const bool fuel=fuel_topic(code);(void)summarize(head,plain);
    const auto root=json::parse_report({reinterpret_cast<const char*>(plain.data()),plain.size()},32u*1024u*1024u);
    std::map<std::string,const json::Value*> sources;
    std::set<std::string> ids;
    for(const auto& row:root.at("sources").array())require(sources.emplace(text(row,"id",160),&row).second);
    std::vector<std::pair<ScopeRank,std::string>> ranked;
    for(const auto& row:root.at("entries").array()){
        const auto id=text(row,"id",160);require(ids.insert(id).second);
        require(!row.at("execution_authorized").boolean());
        if(const auto* verified=row.find("vehicle_verified"))require(!verified->boolean());
        const bool legacy=row.find("text")||row.find("source_ids");
        auto match=strings(row,legacy?"dtcs":"keywords");
        if(legacy){const auto related=strings(row,"related_dtc");match.insert(match.end(),related.begin(),related.end());}
        if(fuel){
            const auto topic=upper(text(row,"topic",160));
            if(code=="FLEXFUEL"?!fuel_topic(topic):topic!=code)continue;
            if(legacy&&!strings(row,"dtcs").empty())continue;
            if(const auto* std_record=row.find("diagnostic_v2");std_record&&!std_record->null())if(const auto* diag=std_record->find("diagnostic")){
                if(has(*diag,"primary_dtc"))continue;
                if(const auto* condition=diag->find("condition");condition&&!strings(*condition,"codes").empty())continue;
            }
        }else if(std::none_of(match.begin(),match.end(),[&](const auto& s){return upper(s)==code;}))continue;
        if(const auto* evidence=row.find("evidence_status");evidence&&evidence->string()!="documented_reference")continue;
        const auto rank=evaluate(row,legacy,vehicle,fuel?std::string{}:code);if(rank==ScopeRank::conflict)continue;
        std::vector<std::pair<std::string,std::string>> refs;
        if(legacy){for(const auto& source_id:strings(row,"source_ids"))refs.emplace_back(source_id,"");}
        else for(const auto& ref:row.at("references").array())refs.emplace_back(text(ref,"source_id",160),optional_text(ref,"locator",512));
        require(!refs.empty()&&refs.size()<=32&&std::all_of(refs.begin(),refs.end(),[&](const auto& r){return sources.contains(r.first);}));
        const auto summary=legacy?text(row,"text",16384):text(row.at("summary"),french?"fr":"en",16384);
        const auto limitations=legacy?std::string(french?"Référence documentaire non vérifiée sur véhicule.":"Documentary reference, not vehicle-verified."):
            text(row.at("limitations"),french?"fr":"en",16384);
        std::string hits="{\"id\":"+json::quote(id)+",\"topic\":"+json::quote(text(row,"topic",640))+",\"summary\":"+json::quote(summary)+",\"sourceIds\":[";
        std::set<std::string> seen;
        for(const auto& ref:refs)if(seen.insert(ref.first).second){if(seen.size()>1)hits+=",";hits+=json::quote(ref.first);}
        hits+="],\"sources\":[";
        std::set<std::pair<std::string,std::string>> seen_refs;
        for(const auto& ref:refs){
            const auto& source=*sources.at(ref.first);
            const auto url=text(source,"url",2048);require(valid_https(url));
            const auto locator=ref.second.empty()?optional_text(source,"locator",512):ref.second;
            if(!seen_refs.emplace(ref.first,locator).second)continue;
            if(seen_refs.size()>1)hits+=",";
            hits+="{\"id\":"+json::quote(ref.first)+",\"url\":"+json::quote(url)+",\"locator\":"+json::quote(locator)+"}";
        }
        hits+="],\"scope\":"+json::quote(scope_text(row,legacy))+",\"limitations\":"+json::quote(limitations)+",\"scopeStatus\":"+json::quote(scope_label(rank))+"}";
        ranked.emplace_back(rank,std::move(hits));
    }
    std::stable_sort(ranked.begin(),ranked.end(),[](const auto& a,const auto& b){return a.first<b.first;});
    const bool truncated=ranked.size()>30;std::string hits="[";
    for(std::size_t i=0;i<std::min<std::size_t>(30,ranked.size());++i){if(i)hits+=",";hits+=ranked[i].second;}
    hits+="]";
    return "{\"schema\":\"camarodiag-native-documentary-lookup-v1\",\"sequence\":"+std::to_string(head.sequence)+
        ",\"revision\":"+std::to_string(head.revision)+",\"code\":"+json::quote(code)+",\"queryKind\":"+json::quote(fuel?"fuel_documentation":"dtc")+",\"hits\":"+hits+
        ",\"truncated\":"+(truncated?"true":"false")+",\"applicabilityVerified\":false,\"diagnosisConfirmed\":false,\"executionAuthorized\":false}";
}
std::string query_cache(std::string_view code,bool french,const VehicleScope* vehicle){
    const auto package=read_cache(cache_directory());const auto head=package.head();
    struct Wipe{std::vector<unsigned char>& b;~Wipe(){if(!b.empty())OPENSSL_cleanse(b.data(),b.size());}};
    auto key=open_build_key(head.key_id);Wipe wipe_key{key};
    auto plain=open_corpus(head,package.artifact,key);Wipe wipe_plain{plain};
    return query_documentary(head,plain,code,french,vehicle);
}
}
