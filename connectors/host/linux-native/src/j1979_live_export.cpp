#include "j1979_live_export.hpp"
#include "j1979_live_history.hpp"
#include "j1979_native_live_inspection.hpp"
#include "j1979_socket_campaign.hpp"
#include "j1979_elm_can_campaign.hpp"
#include <algorithm>
#include <cerrno>
#include <fcntl.h>
#include <filesystem>
#include <stdexcept>
#include <sys/stat.h>
#include <unistd.h>

namespace cd::liveexport {
namespace {
constexpr std::size_t limit=64u*1024u*1024u;
void require(bool ok,const char* reason){if(!ok)throw std::runtime_error(reason);}
bool same(const struct stat& a,const struct stat& b){
    return a.st_dev==b.st_dev&&a.st_ino==b.st_ino;
}
struct stat private_file(int fd,const char* path){
    struct stat a{},b{};
    require(fd>=0&&path&&*path&&fstat(fd,&a)==0&&lstat(path,&b)==0&&same(a,b)&&
        S_ISREG(a.st_mode)&&S_ISREG(b.st_mode)&&a.st_uid==geteuid()&&a.st_nlink==1&&
        !(a.st_mode&0077)&&a.st_size>=0&&static_cast<std::uint64_t>(a.st_size)<=limit,
        "Live evidence path is not the reserved private regular file");
    return a;
}
void sync_parent(const char* name){
    auto path=std::filesystem::path(name).parent_path();
    if(path.empty())path=".";
    const int fd=open(path.c_str(),O_RDONLY|O_DIRECTORY|O_CLOEXEC);
    require(fd>=0,"Live export parent directory unavailable");
    const bool synced=fsync(fd)==0;
    const bool closed=close(fd)==0;
    require(synced&&closed,"Live export parent directory synchronization failed");
}
void read_exact(int fd,std::string_view expected){
    char block[16384];
    std::size_t offset=0;
    while(offset<expected.size()){
        const auto size=std::min(sizeof(block),expected.size()-offset);
        const auto n=pread(fd,block,size,static_cast<off_t>(offset));
        if(n<0&&errno==EINTR)continue;
        require(n>0&&std::string_view(block,static_cast<std::size_t>(n))==
            expected.substr(offset,static_cast<std::size_t>(n)),"Live evidence differs from the recorded bytes");
        offset+=static_cast<std::size_t>(n);
    }
}
std::string read_source(int fd,const char* path){
    const auto before=private_file(fd,path);
    require(before.st_size>0,"Empty sealed live evidence");
    std::string raw(static_cast<std::size_t>(before.st_size),'\0');
    std::size_t offset=0;
    while(offset<raw.size()){
        const auto n=pread(fd,raw.data()+offset,raw.size()-offset,static_cast<off_t>(offset));
        if(n<0&&errno==EINTR)continue;
        require(n>0,"Incomplete sealed live evidence read");
        offset+=static_cast<std::size_t>(n);
    }
    const auto after=private_file(fd,path);
    require(same(before,after)&&before.st_size==after.st_size&&
        before.st_mtim.tv_sec==after.st_mtim.tv_sec&&before.st_mtim.tv_nsec==after.st_mtim.tv_nsec&&
        before.st_ctim.tv_sec==after.st_ctim.tv_sec&&before.st_ctim.tv_nsec==after.st_ctim.tv_nsec,
        "Sealed live evidence changed during read");
    return raw;
}
void check_source(int fd,const char* path,std::string_view expected){
    require(!expected.empty()&&expected.size()<=limit,"Invalid bounded source report");
    const auto before=private_file(fd,path);
    require(static_cast<std::uint64_t>(before.st_size)==expected.size(),"Live source report size changed");
    read_exact(fd,expected);
    const auto after=private_file(fd,path);
    require(same(before,after)&&before.st_size==after.st_size&&
        before.st_mtim.tv_sec==after.st_mtim.tv_sec&&before.st_mtim.tv_nsec==after.st_mtim.tv_nsec&&
        before.st_ctim.tv_sec==after.st_ctim.tv_sec&&before.st_ctim.tv_nsec==after.st_ctim.tv_nsec,
        "Live source report changed during readback");
}
std::pair<std::string,std::size_t> raw_csv(const cd::json::Value& root){
    require(root.at("raw_recording_only").boolean(),"Raw-only recording required");
    std::string out="cycle,pid_hex,started_elapsed_ms,elapsed_ms,duration_ms,status,value,unit,request_hex,response_hex,detail\r\n";
    std::size_t count=0;
    const auto cell=[](std::string_view s){
        if(s.find_first_of(",\"\r\n")==std::string_view::npos)return std::string(s);
        std::string result="\"";
        for(char c:s){if(c=='"')result+='"';result+=c;}
        result+='"';return result;
    };
    for(const auto& row:root.at("steps").array()){
        if(row.at("phase").string()!="SAMPLE")continue;
        const auto request=row.at("request_hex").string();
        require(request.size()==4&&request.substr(0,2)=="01","Invalid raw sample request");
        const auto value=[&](const char* key){
            const auto& v=row.at(key);return v.null()?std::string{}:cell(v.string());
        };
        out+=std::to_string(row.at("cycle").unsigned_integer())+","+request.substr(2)+","+
            std::to_string(row.at("started_elapsed_ms").unsigned_integer())+","+
            std::to_string(row.at("elapsed_ms").unsigned_integer())+","+
            std::to_string(row.at("duration_ms").unsigned_integer())+","+value("status")+
            ",,,"+cell(request)+","+value("response_hex")+","+value("detail")+"\r\n";
        require(out.size()<=limit,"Raw live CSV size limit");
        ++count;
    }
    return {std::move(out),count};
}
}
RawReplay replay_raw(std::span<const std::uint8_t> bytes,cd::network::history::LiveEvidenceKind kind,
    cd::network::Pair pair,std::string_view vin,unsigned elm_profile){
    using namespace cd::network::history;
    require(!bytes.empty()&&bytes.size()<=limit,"Invalid bounded raw evidence");
    require(kind==LiveEvidenceKind::socket_journal||kind==LiveEvidenceKind::elm_campaign,"Raw transport journal required");
    const auto digest=cd::socketcampaign::sha256(bytes);
    std::string report;
    if(kind==LiveEvidenceKind::socket_journal){
        const auto j=cd::socketcampaign::decode(bytes,false);
        require(!elm_profile&&j.terminal&&!j.torn&&
            j.plan.operation==cd::socketcampaign::Operation::live&&j.plan.raw_recording_only&&
            j.plan.tx==pair.tx&&j.plan.rx==pair.rx&&j.plan.vin==vin,"Raw SCJ scope differs");
        const auto r=cd::socketcampaign::replay(j);
        require(!r.prefix&&!r.pending_exchange,"Raw SCJ replay incomplete");report=r.report;
    }else{
        const auto c=cd::elmcan::decode_campaign(bytes);
        require(elm_profile>=6&&elm_profile<=9&&c.plan.target.profile==elm_profile&&
            c.plan.operation==cd::elmcan::TraceOperation::live&&c.plan.raw_recording_only&&
            c.plan.target.tx==pair.tx&&c.plan.target.rx==pair.rx&&c.plan.vin==vin,"Raw ECP scope differs");
        report=cd::elmcan::replay_campaign(c).native_report;
    }
    const auto root=cd::json::parse_report(report,limit);
    const auto verified=inspect_native_live(root,pair,vin);
    auto [table,count]=raw_csv(root);
    const auto report_digest=cd::socketcampaign::sha256(report);
    return {std::move(report),std::move(table),digest,report_digest,count,verified.completed};
}
void validate_reservation(int fd,const char* path){
    require(private_file(fd,path).st_size==0,"Reserved evidence file is not empty");
    sync_parent(path);
    require(private_file(fd,path).st_size==0,"Reserved evidence changed after directory sync");
}
Destination::Destination(const char* path){
    if(!path)return;
    path_=path;
    require(!path_.empty(),"Empty live export destination");
    fd_=open(path_.c_str(),O_RDWR|O_CREAT|O_EXCL|O_NOFOLLOW|O_CLOEXEC,0600);
    require(fd_>=0,"Live export destination already exists or cannot be reserved");
    try{validate_reservation(fd_,path_.c_str());}catch(...){close(fd_);fd_=-1;throw;}
}
Destination::~Destination(){if(fd_>=0)close(fd_);}
void Destination::verify()const{
    if(requested())(void)private_file(fd_,path_.c_str());
}
void Destination::check_empty()const{
    if(!requested())return;
    const auto st=private_file(fd_,path_.c_str());
    require(st.st_size==0,"Reserved live export destination is no longer empty");
}
void Destination::check_preserved(std::string_view expected)const{
    require(requested(),"Evidence destination was not reserved");
    check_source(fd_,path_.c_str(),expected);
}
void Destination::persist(std::string_view bytes){
    if(!requested())return;
    require(!bytes.empty()&&bytes.size()<=limit,"Invalid bounded live export");
    check_empty();
    std::size_t offset=0;
    while(offset<bytes.size()){
        const auto n=pwrite(fd_,bytes.data()+offset,bytes.size()-offset,static_cast<off_t>(offset));
        if(n<0&&errno==EINTR)continue;
        require(n>0,"Live export write failed");
        offset+=static_cast<std::size_t>(n);
    }
    require(fsync(fd_)==0,"Live export synchronization failed");
    verify();
    check_source(fd_,path_.c_str(),bytes);
}
Result publish(int source_fd,const char* source_path,std::string_view expected_report,
    cd::network::Pair pair,std::string_view vin,Destination& projection,Destination& csv){
    require(projection.requested()||csv.requested(),"No live export requested");
    projection.check_empty();csv.check_empty();
    require(fsync(source_fd)==0,"Raw live report synchronization failed");
    check_source(source_fd,source_path,expected_report);
    const auto digest=cd::socketcampaign::sha256(expected_report);
    const auto raw=cd::json::parse_report(expected_report,limit);
    const auto rebuilt=cd::network::history::bind_native_live_projection(
        cd::network::history::project_native_live(raw,pair,vin),digest);
    // Generate all requested representations before persisting either.
    const auto json=projection.requested()?cd::json::serialize(rebuilt.report)+"\n":std::string{};
    const auto table=csv.requested()?cd::network::history::native_live_csv(rebuilt):std::string{};
    check_source(source_fd,source_path,expected_report);
    projection.check_empty();csv.check_empty();
    projection.persist(json);csv.persist(table);
    check_source(source_fd,source_path,expected_report);
    return {rebuilt.complete,digest,rebuilt.report.at("samples").array().size()};
}
Result publish_recorded(int capture_fd,const char* capture_path,
    cd::network::history::LiveEvidenceKind kind,std::string_view expected_capture_digest,
    int report_fd,const char* report_path,std::string_view expected_report,
    cd::network::Pair pair,std::string_view vin,unsigned elm_profile,Destination& projection,Destination& csv,bool raw_only){
    using namespace cd::network::history;
    require(kind==LiveEvidenceKind::socket_journal||kind==LiveEvidenceKind::elm_campaign,
        "Sealed transport recording required");
    require(projection.requested()||csv.requested(),"No live export requested");
    require(!same(private_file(capture_fd,capture_path),private_file(report_fd,report_path)),
        "Journal and report must be independent files");
    projection.check_empty();csv.check_empty();
    const auto captured=read_source(capture_fd,capture_path);
    if(raw_only){
        require(!projection.requested()&&csv.requested(),"Raw-only export cannot produce engineering projections");
        const std::span<const std::uint8_t> bytes{
            reinterpret_cast<const std::uint8_t*>(captured.data()),captured.size()};
        const auto replay=replay_raw(bytes,kind,pair,vin,elm_profile);
        require(expected_capture_digest.empty()||expected_capture_digest==replay.source_sha256,"Sealed campaign digest differs");
        require(replay.report==expected_report,"Raw transport replay does not match the report");
        check_source(capture_fd,capture_path,captured);check_source(report_fd,report_path,expected_report);
        csv.check_empty();csv.persist(replay.csv);
        check_source(capture_fd,capture_path,captured);check_source(report_fd,report_path,expected_report);
        return {replay.completed,replay.source_sha256,replay.samples};
    }
    const auto evidence=project_live_evidence(kind,
        {reinterpret_cast<const std::uint8_t*>(captured.data()),captured.size()},pair,vin,elm_profile);
    require(expected_capture_digest.empty()||expected_capture_digest==evidence.source_sha256,
        "Sealed campaign digest differs from initial readback");
    require(evidence.raw_report_sha256==cd::socketcampaign::sha256(expected_report),
        "Transport replay does not match the report");
    check_source(report_fd,report_path,expected_report);
    const auto json=projection.requested()?cd::json::serialize(evidence.projection.report)+"\n":std::string{};
    const auto table=csv.requested()?native_live_csv(evidence.projection):std::string{};
    check_source(capture_fd,capture_path,captured);check_source(report_fd,report_path,expected_report);
    projection.check_empty();csv.check_empty();
    projection.persist(json);csv.persist(table);
    check_source(capture_fd,capture_path,captured);check_source(report_fd,report_path,expected_report);
    return {evidence.projection.complete,evidence.source_sha256,evidence.projection.report.at("samples").array().size()};
}
Result publish_historical_socket(int capture_fd,const char* capture_path,
    int report_fd,const char* report_path,std::string_view expected_report,
    cd::network::Pair pair,std::string_view vin,Destination& historical,Destination* historical_csv){
    require(historical.requested(),"Historical report destination required");
    require(!same(private_file(capture_fd,capture_path),private_file(report_fd,report_path)),
        "Journal and native report must be independent files");
    historical.check_empty();
    if(historical_csv)historical_csv->check_empty();
    const auto captured=read_source(capture_fd,capture_path);
    const auto reconstructed=cd::network::history::historical_socket_live(
        {reinterpret_cast<const std::uint8_t*>(captured.data()),captured.size()},pair,vin);
    require(reconstructed.at("source_report_sha256").string()==cd::socketcampaign::sha256(expected_report),
        "Historical replay does not match the durable native report");
    const auto text=cd::json::serialize(reconstructed,limit-1)+"\n";
    const auto table=historical_csv&&historical_csv->requested()?cd::network::history::historical_live_csv(reconstructed,std::string(vin)):std::string{};
    check_source(capture_fd,capture_path,captured);check_source(report_fd,report_path,expected_report);
    historical.check_empty();if(historical_csv)historical_csv->check_empty();
    historical.persist(text);
    if(historical_csv)historical_csv->persist(table);
    check_source(capture_fd,capture_path,captured);check_source(report_fd,report_path,expected_report);
    return {reconstructed.at("completed").boolean(),reconstructed.at("source_capture_sha256").string(),
        reconstructed.at("observations").array().size()};
}

}
