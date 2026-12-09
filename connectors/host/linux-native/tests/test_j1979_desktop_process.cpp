#include "j1979_desktop_process.hpp"
#include <algorithm>
#include <cassert>
#include <cstdio>
#include <chrono>
#include <filesystem>
#include <fstream>
#include <iterator>
#include <stdexcept>
#include <thread>
#include <unistd.h>
using namespace cd::desktop;
namespace {
void legacy_startup_roundtrip(const std::string& binary){
    namespace fs=std::filesystem;
    char temp[]="/tmp/cd-desktop-legacy-XXXXXX";
    assert(mkdtemp(temp));
    const auto directory=fs::path(temp);
    const std::string port="/dev/cd-desktop-legacy-no-adapter";
    std::error_code ec;
    const auto port_status=fs::symlink_status(port,ec);
    assert(port_status.type()==fs::file_type::not_found&&ec==std::errc::no_such_file_or_directory);
    const auto& list=operations();
    const auto op=std::find_if(list.begin(),list.end(),[](const auto& x){return x.id=="legacy-scan";});
    assert(op!=list.end());
    for(const bool anonymous:{false,true}){
        const auto report=directory/(anonymous?"anonymous.json":"selected.json");
        Values args{{"port",port},{"protocol","2"},{"output",report.string()}};
        if(anonymous)args["anonymous"]="true";
        else{args["source"]="10";args["without-vin"]="true";}
        const auto inv=prepare(*op,args);
        Process process;process.start(binary,inv);
        assert(!process.approve());
        for(unsigned i=0;i<400&&!process.awaiting_consent()&&process.running();++i){
            (void)process.drain();
            std::this_thread::sleep_for(std::chrono::milliseconds(5));
        }
        assert(process.awaiting_consent()&&!fs::exists(report)&&process.approve());
        int code=-1;
        for(unsigned i=0;i<400&&process.running();++i){
            (void)process.drain();(void)process.poll(code);
            std::this_thread::sleep_for(std::chrono::milliseconds(5));
        }
        assert(!process.running()&&code==2);
        std::ifstream in(report);
        const std::string result{std::istreambuf_iterator<char>(in),{}};
        for(const auto* text:{R"("completed":false)",R"("physical_vehicle_verified":false)",
            R"("declared_vin":null)"})
            assert(result.find(text)!=std::string::npos);
        assert(result.find(anonymous?"camarodiag-j1979-legacy-anonymous":
            "camarodiag-j1979-legacy-selected-linux-v1")!=std::string::npos);
        assert(fs::remove(report));
    }
    assert(fs::remove(directory));
}
}
int main(int argc,char** argv){
    if(argc==3&&std::string_view(argv[1])=="--legacy-startup"){
        legacy_startup_roundtrip(std::filesystem::absolute(argv[2]).string());return 0;
    }
    // The self-executable is the synthetic CLI. It never opens a vehicle.
    if(argc>1){
        if(std::string_view(argv[1])=="--j1979-can"){
            assert(isatty(STDIN_FILENO));
            fputs("Confirm synthetic channel. Type yes: ",stderr);fflush(stderr);
            char answer[20]{};
            return fgets(answer,sizeof(answer),stdin)&&std::string_view(answer)=="yes\n"?0:2;
        }
        const std::string_view command(argv[1]);
        if(command=="--j1979-maintenance-can"||command=="--j1979-maintenance-usb"||
           command=="--j1979-elm-can-maintenance"||command=="--j1979-maintenance-archive"||
           command=="--j1979-legacy-maintenance"){
            assert(isatty(STDIN_FILENO));
            // Deliberately send a different consent prompt first.
            fputs("Synthetic unrelated prompt: Type yes: ",stderr);fflush(stderr);
            std::this_thread::sleep_for(std::chrono::milliseconds(250));
            const char* expected=command=="--j1979-maintenance-archive"?"READ ARCHIVE":
                command=="--j1979-legacy-maintenance"?"AUTHORIZE VEHICLE WIDE":"AUTHORIZE MAINTENANCE";
            fprintf(stderr,"\nType %s: ",expected);fflush(stderr);
            char answer[64]{};
            return fgets(answer,sizeof(answer),stdin)&&std::string(answer)==std::string(expected)+"\n"?0:2;
        }
        if(std::string_view(argv[1])=="verify-live"){puts("offline complete");return 0;}
        return 2;
    }
    const auto self=std::filesystem::canonical("/proc/self/exe").string();
    Process p;
    Invocation cmd{"--j1979-can",{"--j1979-can"},true,"--confirm-physical-channel"};
    p.start(self,cmd);
    assert(!p.approve());
    std::string output;
    for(unsigned i=0;i<200&&!p.awaiting_consent();++i){output+=p.drain();std::this_thread::sleep_for(std::chrono::milliseconds(5));}
    assert(p.awaiting_consent()&&output.find("Type yes")!=std::string::npos);
    assert(p.approve()&&!p.approve());
    int code=-1;
    for(unsigned i=0;i<200&&p.running();++i){(void)p.drain();(void)p.poll(code);std::this_thread::sleep_for(std::chrono::milliseconds(5));}
    assert(!p.running()&&code==0);
    (void)p.drain();
    Process offline;offline.start(self,{"verify-live",{"verify-live"},false,{}});
    output.clear();code=-1;
    for(unsigned i=0;i<200&&offline.running();++i){output+=offline.drain();(void)offline.poll(code);std::this_thread::sleep_for(std::chrono::milliseconds(5));}
    output+=offline.drain();
    assert(code==0&&output.find("offline complete")!=std::string::npos&&!offline.approve());
    // The same GUI process controller can perform successive independent
    // operations without inheriting the previous terminal or consent state.
    assert(offline.descriptor()==-1);
    offline.start(self,{"verify-live",{"verify-live"},false,{}});
    code=-1;
    for(unsigned i=0;i<200&&offline.running();++i){(void)offline.poll(code);std::this_thread::sleep_for(std::chrono::milliseconds(5));}
    assert(code==0&&!offline.running());
    // Even without an explicit final drain a new session is independent.
    offline.start(self,{"verify-live",{"verify-live"},false,{}});
    code=-1;
    for(unsigned i=0;i<200&&offline.running();++i){(void)offline.drain();(void)offline.poll(code);std::this_thread::sleep_for(std::chrono::milliseconds(5));}
    (void)offline.drain();
    assert(code==0&&offline.descriptor()==-1&&!offline.approve());
    Process denied;denied.start(self,cmd);denied.cancel();code=-1;
    const auto cancelDeadline=std::chrono::steady_clock::now()+std::chrono::seconds(10);
    while(denied.running()&&std::chrono::steady_clock::now()<cancelDeadline){
        (void)denied.drain();(void)denied.poll(code);std::this_thread::sleep_for(std::chrono::milliseconds(5));
    }
    assert(denied.cancelled()&&!denied.running()&&code!=0&&!denied.approve());
    for(const auto* command:{"--j1979-maintenance-can","--j1979-maintenance-usb","--j1979-elm-can-maintenance",
                             "--j1979-maintenance-archive","--j1979-legacy-maintenance"}){
        const std::string_view name(command);
        const auto flag=name=="--j1979-legacy-maintenance"?"--confirm-functional-scope":"--confirm-physical-channel";
        Process maintenance;
        maintenance.start(self,{command,{command},true,flag});
        output.clear();
        for(unsigned i=0;i<200&&output.find("unrelated prompt")==std::string::npos;++i){
            output+=maintenance.drain();std::this_thread::sleep_for(std::chrono::milliseconds(1));
        }
        assert(output.find("unrelated prompt")!=std::string::npos&&!maintenance.awaiting_consent()&&!maintenance.approve());
        for(unsigned i=0;i<300&&!maintenance.awaiting_consent();++i){
            output+=maintenance.drain();std::this_thread::sleep_for(std::chrono::milliseconds(5));
        }
        assert(maintenance.awaiting_consent()&&maintenance.approve()&&!maintenance.approve());
        code=-1;
        for(unsigned i=0;i<200&&maintenance.running();++i){
            (void)maintenance.drain();(void)maintenance.poll(code);std::this_thread::sleep_for(std::chrono::milliseconds(5));
        }
        assert(code==0&&!maintenance.running());
    }
    bool failed=false;
    try{Process invalid;invalid.start(self,{"--j1979-maintenance-can",{"--j1979-maintenance-can"},true,{}});}
    catch(const std::runtime_error&){failed=true;}assert(failed);
}
