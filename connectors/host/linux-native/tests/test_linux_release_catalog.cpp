#include "linux_release_catalog.hpp"
#include <cassert>
#include <stdexcept>
using namespace cd::updates;
int main(){
    const std::string digest(64,'a');
    const auto asset=[&](std::string name,std::string tag){return "{\"name\":\""+name+"\",\"browser_download_url\":\"https://github.com/Hellorheaven/CamaroDiag/releases/download/"+tag+"/"+name+"\",\"size\":2000,\"digest\":\"sha256:"+digest+"\"}";};
    const auto release=[](std::string tag,std::string assets,bool pre=false){return "{\"draft\":false,\"prerelease\":"+std::string(pre?"true":"false")+",\"tag_name\":\""+tag+"\",\"assets\":["+assets+"]}";};
    const auto v47=release("v2.0.47",asset("camarodiag-native-j1979-desktop_2.0.47_arm64.deb","v2.0.47")+","+asset("camarodiag-native-j1979_2.0.47_amd64.deb","v2.0.47"));
    const auto v48=release("v2.0.48",asset("CamaroDiag-release.apk","v2.0.48"));
    const auto v49=release("v2.0.49",asset("camarodiag-native-j1979-desktop_2.0.49_arm64.deb","v2.0.49"),true);
    auto doc=cd::json::parse("["+v48+","+v49+","+v47+"]");
    auto candidate=select_release(doc,parse_version("2.0.46"),Product::desktop,"arm64");
    assert(candidate&&candidate->version==parse_version("2.0.47")&&candidate->sha256==digest);
    assert(!select_release(doc,parse_version("2.0.47"),Product::desktop,"arm64"));
    assert(!select_release(doc,parse_version("2.0.46"),Product::desktop,"amd64"));
    assert(!select_release(doc,parse_version("2.0.46"),Product::cli,"armhf"));
    assert(select_release(doc,parse_version("2.0.46"),Product::cli,"amd64"));
    const auto full=release("v2.1.0",asset("camarodiag-native-j1979-desktop_2.1.0_arm64.deb","v2.1.0"));
    const auto fullCatalogue=cd::json::parse("["+full+"]");
    const auto unifiedCli=select_release(fullCatalogue,parse_version("2.0.46"),Product::cli,"arm64");
    const auto unifiedDesktop=select_release(fullCatalogue,parse_version("2.0.46"),Product::desktop,"arm64");
    assert(unifiedCli&&unifiedDesktop&&unifiedCli->name==unifiedDesktop->name);
    assert(!select_release(fullCatalogue,parse_version("2.0.46"),Product::cli,"amd64"));
    bool refused=false;try{parse_version("2.00.48");}catch(const std::invalid_argument&){refused=true;}assert(refused);
    auto fake=asset("camarodiag-native-j1979-desktop_2.0.47_arm64.deb","v2.0.46");
    refused=false;try{select_release(cd::json::parse("["+release("v2.0.47",fake)+"]"),parse_version("2.0.46"),Product::desktop,"arm64");}catch(const std::invalid_argument&){refused=true;}assert(refused);
    const std::string commit(40,'a'),tag="connector-prototype-v0.1.0-"+commit.substr(0,10);
    const auto firmware=[&](std::string name,std::string actual_tag,std::string sha,bool pre=true){
        auto result=release(actual_tag,asset(name,actual_tag),pre);
        result.insert(1,"\"target_commitish\":\""+sha+"\",");
        return cd::json::parse("["+result+"]");
    };
    const auto selected=select_connector_image(firmware(std::string(connector_binary_name),tag,commit));
    assert(selected&&selected->sha256==digest&&selected->size==2000);
    const auto unified=select_connector_image(firmware(std::string(connector_binary_name),"v2.1.0",commit,false));
    assert(unified&&unified->version==parse_version("2.1.0")&&unified->sha256==digest);
    assert(!select_connector_image(firmware(std::string(legacy_connector_binary_name),"v2.1.0",commit,false)));
    assert(!select_connector_image(firmware(std::string(connector_binary_name),"v2.1.0",commit,true)));
    const auto legacy=select_connector_image(firmware(std::string(legacy_connector_binary_name),tag,commit));
    assert(legacy&&legacy->sha256==digest&&legacy->size==2000);
    auto both=release(tag,asset(std::string(legacy_connector_binary_name),tag)+","+asset(std::string(connector_binary_name),tag),true);
    both.insert(1,"\"target_commitish\":\""+commit+"\",");
    const auto preferred=select_connector_image(cd::json::parse("["+both+"]"));
    assert(preferred&&preferred->url.ends_with(std::string(connector_binary_name)));
    assert(!select_connector_image(firmware("CamaroDiagConnectors-esp32s3-0.1.0-firmware.bin",tag,commit)));
    assert(!select_connector_image(firmware(std::string(connector_binary_name),tag,std::string(40,'b'))));
    assert(!select_connector_image(firmware(std::string(connector_binary_name),tag,commit,false)));

}
