#include "linux_debug_catalog.hpp"
#include <algorithm>
#include <stdexcept>
namespace cd::debug {
namespace {
constexpr std::string_view repo="Hellorheaven/CamaroDiag";
bool hex(std::string_view s){return s.size()==40&&std::all_of(s.begin(),s.end(),[](char c){return (c>='0'&&c<='9')||(c>='a'&&c<='f');});}
bool timestamp(std::string_view s){
    if(s.size()!=20||s[4]!='-'||s[7]!='-'||s[10]!='T'||s[13]!=':'||s[16]!=':'||s[19]!='Z')return false;
    for(std::size_t i=0;i<s.size();++i)if(i!=4&&i!=7&&i!=10&&i!=13&&i!=16&&i!=19&&(s[i]<'0'||s[i]>'9'))return false;
    return true;
}
}
std::string Artifact::url()const{return "https://github.com/"+std::string(repo)+"/actions/runs/"+std::to_string(run)+"/artifacts/"+std::to_string(id);}
std::optional<Pull> select_pull(const json::Value& doc){
    std::optional<Pull> out;
    for(const auto& v:doc.array()){
        const auto& head=v.at("head");const auto& source=head.at("repo");
        if(source.null()||source.at("full_name").string()!=repo||v.at("base").at("ref").string()!="main")continue;
        const auto n=v.at("number").unsigned_integer();const auto& branch=head.at("ref").string();
        if(!n||branch.empty()||branch.size()>250)continue;
        if(out)throw std::invalid_argument("Multiple active CamaroDiag PRs");
        out=Pull{n,branch};
    }
    return out;
}
std::optional<Artifact> select_artifact(const json::Value& doc,const Pull& p,std::string_view product,
    std::string_view arch,std::string_view distro,std::string_view now){
    if((product!="cli"&&product!="desktop")||(arch!="amd64"&&arch!="arm64"&&arch!="armhf")||
       (distro!="debian13"&&distro!="ubuntu24")||!timestamp(now))throw std::invalid_argument("Invalid Debug target");
    const auto prefix="CamaroDiag-Linux-"+std::string(product)+"-debug-"+std::string(arch)+"-"+std::string(distro)+"-pr-"+std::to_string(p.number)+"-";
    std::optional<Artifact> best;
    for(const auto& item:doc.array()){
        const auto& name=item.at("name").string();
        if(!name.starts_with(prefix))continue;
        const auto sha=std::string_view(name).substr(prefix.size());
        if(!hex(sha)||item.at("expired").boolean())continue;
        const auto* run=item.find("workflow_run");
        if(!run||run->null()||run->at("head_branch").string()!=p.branch||run->at("head_sha").string()!=sha)continue;
        const auto id=item.at("id").unsigned_integer(), rid=run->at("id").unsigned_integer(), size=item.at("size_in_bytes").unsigned_integer();
        const auto& created=item.at("created_at").string();const auto& expires=item.at("expires_at").string();
        if(!id||!rid||!size||!timestamp(created)||!timestamp(expires)||created>now||expires<=now||expires<=created)continue;
        if(!best||created>best->created||(created==best->created&&id>best->id))
            best=Artifact{id,rid,size,name,std::string(sha),created,expires};
    }
    return best;
}
bool owner_claims(const json::Value& v,std::string_view project,std::uint64_t now){
    try{
        const auto issued=v.at("iat").unsigned_integer(),auth=v.at("auth_time").unsigned_integer(),expires=v.at("exp").unsigned_integer();
        const auto& uid=v.at("sub").string();
        const auto granted=[&](const char* key){
            try{return v.at(key).boolean();}catch(const std::exception&){return false;}
        };
        return !project.empty()&&v.at("aud").string()==project&&v.at("iss").string()=="https://securetoken.google.com/"+std::string(project)&&
            !uid.empty()&&uid.size()<=128&&v.at("email_verified").boolean()&&(granted("admin_accounts")||granted("owner_functional_tests"))&&
            v.at("firebase").at("sign_in_provider").string()=="google.com"&&issued>0&&issued<=now&&auth>0&&auth<=issued&&
            now-auth<=300&&expires>now&&expires-issued<=3600;
    }catch(const std::exception&){return false;}
}
}
