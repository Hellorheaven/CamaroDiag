#include "linux_debug_catalog.hpp"
#include "linux_release_catalog.hpp"
#include <charconv>
#include <cstdio>
#include <ctime>
#include <fstream>
#include <stdexcept>
namespace cd::debug {
namespace {
std::string distribution(){
    std::ifstream f("/etc/os-release");std::string line,id,version;unsigned n=0;
    while(n++<128&&std::getline(f,line)){if(line.size()>1024)throw std::runtime_error("OS metadata invalid");auto eq=line.find('=');if(eq==std::string::npos)continue;auto val=line.substr(eq+1);if(val.size()>1&&val.front()=='"'&&val.back()=='"')val=val.substr(1,val.size()-2);if(line.starts_with("ID="))id=val;else if(line.starts_with("VERSION_ID="))version=val;}
    if((id=="debian"||id=="raspbian")&&version=="13")return "debian13";
    if(id=="ubuntu"&&version=="24.04")return "ubuntu24";
    throw std::runtime_error("No validated Debug package target for this distribution");
}
std::uint64_t number(std::string_view s){std::uint64_t v{};const auto r=std::from_chars(s.data(),s.data()+s.size(),v);if(r.ec!=std::errc{}||r.ptr!=s.data()+s.size()||!v)throw std::invalid_argument("Invalid artifact identity");return v;}
std::string now(){auto t=std::time(nullptr);std::tm utc{};if(!gmtime_r(&t,&utc))throw std::runtime_error("UTC clock unavailable");char text[32]{};if(!std::strftime(text,sizeof(text),"%Y-%m-%dT%H:%M:%SZ",&utc))throw std::runtime_error("UTC clock unavailable");return text;}
}
int cli(int argc,char** argv){
    try{
        const bool open=std::string_view(argv[1])=="--open-debug-update";
        if(argc!=(open?5:3))throw std::invalid_argument("Use --check-debug-updates cli|desktop or --open-debug-update cli|desktop RUN_ID ARTIFACT_ID");
        const auto product=std::string_view(argv[2]);if(product!="cli"&&product!="desktop")throw std::invalid_argument("Invalid Linux product");
        const auto arch=updates::native_architecture();const auto distro=distribution();
        const auto run=open?number(argv[3]):0,id=open?number(argv[4]):0;
        verify_owner_interactively();
        const std::string api="https://api.github.com/repos/Hellorheaven/CamaroDiag";
        const auto pulls=json::parse_report(https_get(api+"/pulls?state=open&per_page=100"));
        const auto p=select_pull(pulls);
        if(pulls.array().size()>=100)throw std::runtime_error("Active pull request catalogue incomplete");
        std::optional<Artifact> best;
        bool complete=!p;
        if(p)for(unsigned page=1;page<=10;++page){
            const auto doc=json::parse_report(https_get(api+"/actions/artifacts?per_page=100&page="+std::to_string(page)));
            const auto& rows=doc.at("artifacts");const auto candidate=select_artifact(rows,*p,product,arch,distro,now());
            if(candidate&&(!best||candidate->created>best->created||(candidate->created==best->created&&candidate->id>best->id)))best=candidate;
            if(rows.array().size()<100){complete=true;break;}
        }
        if(!best&&!complete)throw std::runtime_error("Debug catalogue scan incomplete; availability unknown");
        if(!best){if(open)throw std::runtime_error("Debug artifact unavailable");std::puts("{\"status\":\"empty\"}");return 0;}
        const auto& a=*best;
        if(open){if(a.id!=id||a.run!=run)throw std::runtime_error("Debug artifact changed; refresh before download");open_browser(a.url());std::puts("{\"status\":\"opened\"}");return 0;}
        const auto result="{\"status\":\"available\",\"run\":"+std::to_string(a.run)+",\"id\":"+std::to_string(a.id)+",\"commit\":"+json::quote(a.sha)+",\"name\":"+json::quote(a.name)+",\"expires\":"+json::quote(a.expires)+"}";
        std::puts(result.c_str());return 0;
    }catch(const std::exception& e){std::fprintf(stderr,"CamaroDiag Debug: %s\n",e.what());return 2;}
}
}
