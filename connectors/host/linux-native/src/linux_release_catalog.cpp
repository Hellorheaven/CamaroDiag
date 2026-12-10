#include "linux_release_catalog.hpp"
#include <algorithm>
#include <charconv>
#include <stdexcept>
namespace cd::updates {
namespace {
constexpr std::string_view base="https://github.com/Hellorheaven/CamaroDiag/releases/download/";
bool valid_arch(std::string_view a){return a=="amd64"||a=="arm64"||a=="armhf";}
bool hex_sha(std::string_view s){
    return s.size()==64&&std::all_of(s.begin(),s.end(),[](char c){return (c>='0'&&c<='9')||(c>='a'&&c<='f');});
}
}
Version parse_version(std::string_view input){
    Version v{};
    for(std::size_t i=0;i<v.size();++i){
        const auto dot=input.find('.');
        const auto part=input.substr(0,dot);
        if(part.empty()||(part.size()>1&&part.front()=='0'))throw std::invalid_argument("Invalid release version");
        const auto r=std::from_chars(part.data(),part.data()+part.size(),v[i]);
        if(r.ec!=std::errc{}||r.ptr!=part.data()+part.size()||((i<2)!=(dot!=std::string_view::npos)))
            throw std::invalid_argument("Invalid release version");
        if(i<2)input.remove_prefix(dot+1);
    }
    return v;
}
std::string version_string(const Version& v){return std::to_string(v[0])+"."+std::to_string(v[1])+"."+std::to_string(v[2]);}
std::string_view native_architecture(){
#if defined(__x86_64__)
    return "amd64";
#elif defined(__aarch64__)
    return "arm64";
#elif defined(__arm__) && defined(__ARM_PCS_VFP)
    return "armhf";
#else
    throw std::runtime_error("Unsupported Debian architecture");
#endif
}
std::optional<Candidate> select_release(const json::Value& catalogue,Version current,Product product,std::string_view arch){
    if(!valid_arch(arch))throw std::invalid_argument("Unsupported Debian architecture");
    const auto& releases=catalogue.array();
    if(releases.size()>100)throw std::invalid_argument("Release catalogue exceeds page limit");
    std::optional<Candidate> best;
    for(const auto& release:releases){
        if(release.at("draft").boolean()||release.at("prerelease").boolean())continue;
        const auto& tag=release.at("tag_name").string();
        if(tag.empty()||tag.front()!='v')continue;
        Version version{};
        try{version=parse_version(std::string_view(tag).substr(1));}
        catch(const std::invalid_argument&){continue;}
        if(version<=current||(best&&version<=best->version))continue;
        const auto suffix=version_string(version)+"_"+std::string(arch)+".deb";
        const auto fullName="camarodiag-native-j1979-desktop_"+suffix;
        const auto legacyCliName="camarodiag-native-j1979_"+suffix;
        std::optional<Candidate> match;
        // The unified desktop package contains the CLI too. Prefer it for both
        // products; accept historical CLI-only releases for CLI callers only.
        for(const auto& name:{fullName,legacyCliName}){
        if(name==legacyCliName&&product!=Product::cli)continue;
        for(const auto& asset:release.at("assets").array()){
            if(asset.at("name").string()!=name)continue;
            if(match)throw std::invalid_argument("Duplicate compatible package");
            const auto url=std::string(base)+tag+"/"+name;
            if(asset.at("browser_download_url").string()!=url)throw std::invalid_argument("Invalid official Debian package URL");
            const auto size=asset.at("size").unsigned_integer();
            if(size==0||size>512ull*1024*1024)throw std::invalid_argument("Invalid Debian package size");
            const auto* digest=asset.find("digest");
            if(!digest||digest->null())continue;
            const auto& value=digest->string();
            if(!value.starts_with("sha256:")||!hex_sha(std::string_view(value).substr(7)))
                throw std::invalid_argument("Invalid Debian package digest");
            match=Candidate{version,tag,name,url,value.substr(7),size};
        }
        if(match){best=std::move(match);break;}
        }
    }
    return best;
}

std::optional<Candidate> select_connector_image(const json::Value& catalogue){
    const auto& releases=catalogue.array();
    if(releases.size()>20)throw std::invalid_argument("Connector catalogue exceeds page limit");
    constexpr std::string_view prefix="connector-prototype-v0.1.0-";
    const auto lower_hex=[](std::string_view s){
        return std::all_of(s.begin(),s.end(),[](char ch){return (ch>='0'&&ch<='9')||(ch>='a'&&ch<='f');});
    };
    for(const auto& release:releases){
        if(release.at("draft").boolean())continue;
        const bool prerelease=release.at("prerelease").boolean();
        const auto& tag=release.at("tag_name").string();
        const auto& commit=release.at("target_commitish").string();
        if(commit.size()!=40||!lower_hex(commit))continue;
        const bool historical=prerelease&&tag.starts_with(prefix)&&tag.size()==prefix.size()+10&&tag.substr(prefix.size())==commit.substr(0,10);
        Version version{0,1,0};
        if(!historical){
            if(prerelease||tag.empty()||tag.front()!='v')continue;
            try{version=parse_version(std::string_view(tag).substr(1));}
            catch(const std::invalid_argument&){continue;}
            if(version[0]<2)continue;
        }
        for(const auto name:{connector_binary_name,legacy_connector_binary_name}){
        if(!historical&&name!=connector_binary_name)continue;
        for(const auto& asset:release.at("assets").array()){
            if(asset.at("name").string()!=name)continue;
            const auto url=std::string(base)+tag+"/"+std::string(name);
            if(asset.at("browser_download_url").string()!=url)continue;
            const auto size=asset.at("size").unsigned_integer();
            const auto* digest=asset.find("digest");
            if(size<24||size>16ull*1024*1024||!digest||digest->null())continue;
            const auto& value=digest->string();
            if(!value.starts_with("sha256:")||!hex_sha(std::string_view(value).substr(7)))continue;
            return Candidate{version,tag,std::string(name),url,value.substr(7),size};
        }
        }
    }
    return {};
}
}
