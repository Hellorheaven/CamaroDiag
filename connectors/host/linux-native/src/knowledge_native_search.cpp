#include "knowledge_native.hpp"
#include "native_json.hpp"
#include <openssl/crypto.h>
#include <algorithm>
#include <set>
#include <map>
#include <curl/curl.h>
#include <memory>
#include <stdexcept>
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
std::string normalize_code(std::string_view raw){
    const auto first=raw.find_first_not_of(" \t\r\n");
    require(first!=std::string_view::npos);
    raw=raw.substr(first,raw.find_last_not_of(" \t\r\n")-first+1);
    std::string code=upper(std::string(raw));
    require(code.size()==5&&std::string_view("PBCU").find(code[0])!=std::string_view::npos&&code[1]>='0'&&code[1]<='3'&&
        std::all_of(code.begin()+2,code.end(),[](char c){return (c>='0'&&c<='9')||(c>='A'&&c<='F');}));
    return code;
}
}
std::string query_documentary(const Head& head,std::span<const unsigned char> plain,std::string_view raw_code,bool french){
    const auto code=normalize_code(raw_code);(void)summarize(head,plain);
    const auto root=json::parse_report({reinterpret_cast<const char*>(plain.data()),plain.size()},32u*1024u*1024u);
    std::map<std::string,const json::Value*> sources;
    std::set<std::string> ids;
    for(const auto& row:root.at("sources").array())require(sources.emplace(text(row,"id",160),&row).second);
    std::string hits="[";std::size_t count=0;bool truncated=false;
    for(const auto& row:root.at("entries").array()){
        const auto id=text(row,"id",160);require(ids.insert(id).second);
        require(!row.at("execution_authorized").boolean());
        if(const auto* verified=row.find("vehicle_verified"))require(!verified->boolean());
        const bool legacy=row.find("text")||row.find("source_ids");
        auto match=strings(row,legacy?"dtcs":"keywords");
        if(legacy){const auto related=strings(row,"related_dtc");match.insert(match.end(),related.begin(),related.end());}
        if(std::none_of(match.begin(),match.end(),[&](const auto& s){return upper(s)==code;}))continue;
        if(const auto* evidence=row.find("evidence_status");evidence&&evidence->string()!="documented_reference")continue;
        std::vector<std::pair<std::string,std::string>> refs;
        if(legacy){for(const auto& source_id:strings(row,"source_ids"))refs.emplace_back(source_id,"");}
        else for(const auto& ref:row.at("references").array())refs.emplace_back(text(ref,"source_id",160),optional_text(ref,"locator",512));
        require(!refs.empty()&&refs.size()<=32&&std::all_of(refs.begin(),refs.end(),[&](const auto& r){return sources.contains(r.first);}));
        const auto summary=legacy?text(row,"text",16384):text(row.at("summary"),french?"fr":"en",16384);
        const auto limitations=legacy?std::string(french?"Référence documentaire non vérifiée sur véhicule.":"Documentary reference, not vehicle-verified."):
            text(row.at("limitations"),french?"fr":"en",16384);
        if(count>=30){truncated=true;continue;}
        if(count++)hits+=",";
        hits+="{\"id\":"+json::quote(id)+",\"topic\":"+json::quote(text(row,"topic",640))+",\"summary\":"+json::quote(summary)+",\"sourceIds\":[";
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
        hits+="],\"scope\":"+json::quote(scope_text(row,legacy))+",\"limitations\":"+json::quote(limitations)+"}";
    }
    hits+="]";
    return "{\"schema\":\"camarodiag-native-documentary-lookup-v1\",\"sequence\":"+std::to_string(head.sequence)+
        ",\"revision\":"+std::to_string(head.revision)+",\"code\":"+json::quote(code)+",\"hits\":"+hits+
        ",\"truncated\":"+(truncated?"true":"false")+",\"applicabilityVerified\":false,\"diagnosisConfirmed\":false,\"executionAuthorized\":false}";
}
std::string query_cache(std::string_view code,bool french){
    const auto package=read_cache(cache_directory());const auto head=package.head();
    struct Wipe{std::vector<unsigned char>& b;~Wipe(){if(!b.empty())OPENSSL_cleanse(b.data(),b.size());}};
    auto key=open_build_key(head.key_id);Wipe wipe_key{key};
    auto plain=open_corpus(head,package.artifact,key);Wipe wipe_plain{plain};
    return query_documentary(head,plain,code,french);
}
}
