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
    bool refused=false;try{parse_version("2.00.48");}catch(const std::invalid_argument&){refused=true;}assert(refused);
    auto fake=asset("camarodiag-native-j1979-desktop_2.0.47_arm64.deb","v2.0.46");
    refused=false;try{select_release(cd::json::parse("["+release("v2.0.47",fake)+"]"),parse_version("2.0.46"),Product::desktop,"arm64");}catch(const std::invalid_argument&){refused=true;}assert(refused);
}
