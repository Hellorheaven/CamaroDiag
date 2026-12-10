#define _POSIX_C_SOURCE 200809L
#include "j1979_can_cli.h"
#include "native_evidence_io.hpp"
#include "j1979_can.h"
#include "j1979_isotp.h"
#include "j1979_live.h"
#include "j1979_socket_campaign.hpp"
#include "j1979_live_export.hpp"
#include "j1979_live_history.hpp"
#include "j1979_live_options.hpp"
#include "j1979_live_progress.hpp"
#include "j1979_measurement.h"
#include "j1979_multi.hpp"
#include "j1979_historical_can_plan.hpp"
#include <time.h>
#include <memory>
#include <exception>
#include <stdexcept>

#include <errno.h>
#include <fcntl.h>
#include <signal.h>
#include <stdbool.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#include <unistd.h>
#include <algorithm>
#include <array>
#include <string_view>

static volatile sig_atomic_t cancel_requested;
static void cancel_handler(int signal_number) {
    (void)signal_number;
    cancel_requested = 1;
}
typedef struct {
    const char *interface_name, *output, *vin, *journal, *projection, *csv, *historical;
    uint32_t tx, rx;
    unsigned budget_ms, cycles, interval_ms, pid_count;
    uint8_t pids[J1979_LIVE_MAX_PIDS];
    bool live, compatibility, scan_command, confirmed, tx_set, rx_set, cycles_set, interval_set, quiet, raw_only, discover_vin, selected_inventory;
} options;
static bool parse_hex(const char *s, uint32_t *out) {
    if (!s || !*s || *s == '-' || *s == '+') return false;
    if (s[0]=='0' && (s[1]=='x' || s[1]=='X')) s += 2;
    if (!*s) return false;
    for (const char *p = s; *p; ++p)
        if (!((*p>='0'&&*p<='9') || (*p>='A'&&*p<='F') ||
              (*p>='a'&&*p<='f'))) return false;
    errno=0;char *tail=NULL;
    unsigned long n=strtoul(s,&tail,16);
    if (errno || *tail || n>UINT32_MAX) return false;
    *out=(uint32_t)n;return true;
}
static bool parse_milliseconds(const char *s, unsigned *out) {
    if (!s || !*s) return false;
    for (const char *p=s;*p;++p) if (*p<'0'||*p>'9') return false;
    errno=0;char *tail=NULL;
    unsigned long n=strtoul(s,&tail,10);
    if (errno||*tail||n<1||n>600000) return false;
    *out=(unsigned)n;return true;
}
static bool parse(int argc, char **argv, options *o) {
    *o={};o->budget_ms=180000;
    o->compatibility=!strcmp(argv[1],"record-live");
    o->scan_command=!strcmp(argv[1],"scan-can");
    o->live=o->compatibility||!strcmp(argv[1],"--j1979-live");
    o->selected_inventory=o->compatibility;
    bool selected_flag=false;
    o->cycles=30;o->interval_ms=1000;
    bool has_budget=false;
    for (int i=2;i<argc;++i) {
        const char *flag=argv[i];
        if (!strcmp(flag,"--selected-inventory-only")&&o->live) {
            if(selected_flag)return false;
            selected_flag=true;o->selected_inventory=true;continue;
        }
        if (!strcmp(flag,"--raw-only")&&o->live) {
            if(o->raw_only)return false;
            o->raw_only=true;continue;
        }
        if (!strcmp(flag,"--quiet")&&o->live) {
            if(o->quiet)return false;
            o->quiet=true;continue;
        }
        if (!strcmp(flag,"--confirm-physical-channel")) {
            if (o->confirmed) return false;
            o->confirmed=true;
            continue;
        }
        /* Read-only scans may discover identities, with or without a
         * journal. Live sampling still requires a declared reference VIN. */
        if (!strcmp(flag,"--discover-vin") && !o->live) {
            if (o->discover_vin || o->vin) return false;
            o->discover_vin=true;
            continue;
        }
        if (i+1>=argc) return false;
        const char *value=argv[++i];
        if (!value || !*value) return false;
        if (!strcmp(flag,"--interface")) {
            if (o->interface_name) return false;
            o->interface_name=value;
        } else if (!strcmp(flag,"--tx")) {
            if (o->tx_set||(o->compatibility&&!cd::liveoptions::hex_digits(value,1,8))||!parse_hex(value,&o->tx)) return false;
            o->tx_set=true;
        } else if (!strcmp(flag,"--rx")) {
            if (o->rx_set||(o->compatibility&&!cd::liveoptions::hex_digits(value,1,8))||!parse_hex(value,&o->rx)) return false;
            o->rx_set=true;
        } else if (!strcmp(flag,"--output")) {
            if (o->output) return false;
            o->output=value;
        } else if (!strcmp(flag,"--journal")) {
            if (o->journal||o->scan_command) return false;
            o->journal=value;
        } else if (!strcmp(flag,"--projection-output") && o->live) {
            if(o->projection)return false;
            o->projection=value;
        } else if (!strcmp(flag,"--historical-output") && (o->live||o->scan_command)) {
            if(o->historical)return false;
            o->historical=value;
        } else if (!strcmp(flag,"--csv") && o->live) {
            if(o->csv)return false;
            o->csv=value;
        } else if (!strcmp(flag,"--vin")) {
            if (o->vin||o->discover_vin||!j1979_can_valid_vin(value)) return false;
            o->vin=value;
        } else if (!strcmp(flag,"--budget-ms")||!strcmp(flag,"--budget")) {
            if (has_budget||(!strcmp(flag,"--budget")?
                !cd::liveoptions::seconds_ms(value,o->budget_ms):!parse_milliseconds(value,&o->budget_ms))) return false;
            has_budget=true;
        } else if (!strcmp(flag,"--pid") && o->live) {
            uint32_t pid=0;
            if (o->pid_count==J1979_LIVE_MAX_PIDS ||
                (o->compatibility&&!cd::liveoptions::hex_digits(value,2,2)) ||
                !parse_hex(value,&pid) || !pid || pid>255 || pid%32u==0) return false;
            for (unsigned j=0;j<o->pid_count;++j)
                if (o->pids[j]==pid) return false;
            o->pids[o->pid_count++]=(uint8_t)pid;
        } else if (!strcmp(flag,"--cycles") && o->live) {
            if (o->cycles_set || !parse_milliseconds(value,&o->cycles) ||
                o->cycles>1000) return false;
            o->cycles_set=true;
        } else if ((!strcmp(flag,"--interval-ms")||!strcmp(flag,"--interval")) && o->live) {
            if (o->interval_set || (!strcmp(flag,"--interval")?
                !cd::liveoptions::seconds_ms(value,o->interval_ms):!parse_milliseconds(value,&o->interval_ms)) ||
                o->interval_ms<100 || o->interval_ms>60000) return false;
            o->interval_set=true;
        } else return false;
    }
    // The application scan command preserves the old optional reference VIN
    // vocabulary while using native discovery and its raw-only projection.
    if(o->scan_command&&!o->vin&&!o->journal)o->discover_vin=true;
    // Numeric exports require a durable independently replayed campaign.
    if((o->projection||o->csv||(o->historical&&!o->scan_command))&&!o->journal&&!o->compatibility)return false;
    if(o->compatibility&&!o->raw_only)for(unsigned i=0;i<o->pid_count;++i){
        const auto pid=o->pids[i];
        if(!j1979_measurement_width(pid)&&!cd::j1979::multi_width(pid)&&!cd::j1979::trim_pid(pid))return false;
    }
    if(o->live&&o->budget_ms<1000)return false;
    if(o->raw_only&&o->projection)return false;
    const std::array<const char*,5> outputs{o->output,o->journal,o->projection,o->csv,o->historical};
    for(std::size_t i=0;i<outputs.size();++i)for(std::size_t j=i+1;j<outputs.size();++j)
        if(outputs[i]&&outputs[j]&&!strcmp(outputs[i],outputs[j]))return false;
    return (!o->journal || o->budget_ms>=1000) && o->confirmed && o->tx_set && o->rx_set && o->output &&
        (o->vin || (o->discover_vin && !o->live)) &&
        (!o->live || (o->pid_count &&
        o->pid_count * o->cycles <= J1979_LIVE_MAX_SAMPLES)) &&
        j1979_isotp_valid_interface(o->interface_name) &&
        j1979_can_physical_pair(o->tx,o->rx);
}
namespace {
struct JournalFd {
    int value{-1};
    ~JournalFd(){if(value>=0)close(value);}
};
std::uint64_t journal_clock(void*){
    timespec ts{};
    if(clock_gettime(CLOCK_MONOTONIC,&ts))return 0;
    return std::uint64_t(ts.tv_sec)*1000+std::uint64_t(ts.tv_nsec)/1000000;
}
bool journal_wait(void* context,unsigned ms){
    if(!j1979_isotp_current(context)||!ms||ms>100)return false;
    timespec remaining{static_cast<time_t>(ms/1000),static_cast<long>(ms%1000)*1000000};
    while(nanosleep(&remaining,&remaining)){
        if(errno!=EINTR||!j1979_isotp_current(context))return false;
    }
    return j1979_isotp_current(context);
}
// The former Python CLI's report metadata belongs to the acquisition,
// not to the date on which a historical export is reviewed.
bool historical_alias(const char* invoked){
    const std::string_view path(invoked?invoked:"");
    const auto slash=path.find_last_of('/');
    return path.substr(slash==path.npos?0:slash+1)=="camarodiagconnectors-j1979";
}
std::string scan_projection(const j1979_can_plan& plan,const j1979_can_result& result){
    using cd::network::history::Step;
    using cd::network::history::Bytes;
    std::vector<Step> steps;
    steps.reserve(result.step_count);
    for(std::size_t i=0;i<result.step_count;++i){
        const auto& row=result.steps[i];
        Step step{};
        step.request.assign(row.request,row.request+row.request_size);
        if(row.response_size)step.response=Bytes(row.response,row.response+row.response_size);
        step.status=row.status;step.detail=row.detail;step.duration_ms=row.duration_ms;
        steps.push_back(std::move(step));
    }
    const bool identity=plan.expected_vin&&result.vin_valid&&result.final_vin_valid&&
        result.final_vin_checked&&!strcmp(plan.expected_vin,result.observed_vin)&&
        !strcmp(result.observed_vin,result.final_vin);
    return cd::network::history::observed_scan_export(
        steps,identity,result.completed,result.stop_reason);
}
bool write_compat_scan(FILE* destination,const j1979_can_plan& plan,const j1979_can_result& result,
    const char* interface_name,const std::string& start,bool& projection_complete){
    // Use the existing validated serializer and shared historical projection,
    // not an independent scan or parallel protocol implementation.
    char* buffer=nullptr;std::size_t size=0;
    FILE* memory=open_memstream(&buffer,&size);
    if(!memory)return false;
    const bool encoded=j1979_can_write_json(memory,&plan,&result,interface_name);
    const bool closed=fclose(memory)==0;
    const std::unique_ptr<char,decltype(&free)> owned(buffer,&free);
    if(!encoded||!closed||!buffer)return false;
    using V=cd::json::Value;
    constexpr std::size_t max=64u*1024u*1024u;
    projection_complete=false;
    try{
    auto report=cd::json::parse_report({buffer,size},max).object();
    const auto historical=cd::json::parse_report(scan_projection(plan,result),max);
    // Keep the modern report schema and sequence explicit: the former
    // Python traversal differed. Old consumers get the familiar metadata
    // and derived fields without false certification of that traversal.
    report["physical_channel_confirmed_by_operator"]=V{true};
    report["started_at_utc"]=V{start};
    report["finished_at_utc"]=V{cd::evidenceio::utc_timestamp()};
    report["native_migration"]=V{true};
    report["historical_recipe_executed"]=V{false};
    report["historical_arithmetic_only"]=V{true};
    report["native_identity_rechecked"]=historical.at("native_identity_rechecked");
    const auto& derived=historical.at("derived_summary");
    for(const auto name:{"scaled_monitor_records","extended_vehicle_info","status_records",
            "multi_signal_records","contextual_measurements"})
        report[name]=derived.at(name);
    report["historical_operating_context"]=derived.at("operating_context");
    const auto& basic=historical.at("basic_summary");
    report["measurements"]=basic.at("measurements");
    report["dtc_modes"]=basic.at("dtc_modes");
    report["historical_inventory"]=historical.at("inventory");
    report["monitor_and_info_reads"]=historical.at("monitor_and_info_reads");
    auto steps=report.at("steps").array();
    const auto& evidence=historical.at("steps").array();
    if(steps.size()!=evidence.size())throw std::runtime_error("Native and historical observation counts differ");
    for(std::size_t i=0;i<steps.size();++i){
        auto row=steps[i].object();
        row["application_evidence"]=evidence[i].at("application_evidence");
        steps[i]=V{std::move(row)};
    }
    report["steps"]=V{std::move(steps)};
    const auto output=cd::json::serialize(V{std::move(report)},max)+"\n";
    projection_complete=true;
    return fwrite(output.data(),1,output.size(),destination)==output.size();
    }catch(const std::exception& e){
        // The original raw native report remains valuable after an export
        // error. Do not report a successful compatibility conversion.
        fprintf(stderr,"Native J1979 historical export incomplete: %s\n",e.what());
        return fwrite(buffer,1,size,destination)==size;
    }
}
cd::socketcampaign::Plan journal_plan(const options& o){
    cd::socketcampaign::Plan p{};
    p.operation=o.live?cd::socketcampaign::Operation::live:cd::socketcampaign::Operation::scan;
    p.tx=o.tx;p.rx=o.rx;p.vin=o.vin?o.vin:"";p.interface=o.interface_name;p.budget_ms=o.budget_ms;
    if(o.live){p.cycles=o.cycles;p.interval_ms=o.interval_ms;p.pids.assign(o.pids,o.pids+o.pid_count);p.raw_recording_only=o.raw_only;p.selected_inventory_only=o.selected_inventory;}
    return p;
}
}
int j1979_can_cli(int argc, char **argv) {
    if(argc==3&&!strcmp(argv[1],"scan-can")&&(!strcmp(argv[2],"--help")||!strcmp(argv[2],"-h"))){
        puts("scan-can --interface IFACE --tx HEX --rx HEX --output NEW.json --confirm-physical-channel\n"
             "  [--vin VIN | --discover-vin] [--budget SECONDS | --budget-ms MS]\n"
             "  [--historical-output NEW.json] (former Python projections from the same native observations)\n"
             "  Read-only SocketCAN; interactive consent required. Without VIN, output is raw discovery.\n"
             "  Writes the native CAN report and prints a JSON summary. Exits 0 on completion, 2 otherwise.");
        return 0;
    }
    const bool compat_scan=historical_alias(argv[0]);
    options o{};
    if (!parse(argc,argv,&o)) {
        fprintf(stderr,"Native J1979: --interface, --tx, --rx, --output "
            "and --confirm-physical-channel required; use --vin VIN "
            "or --discover-vin for a read-only scan (optional journal). "
            "Live requires --vin and --pid\n");
        return 2;
    }
    // The historical CLI accepted an optional CSV without a journal path.
    // Give that export an original native journal, not a second acquisition.
    std::string automatic_journal,automatic_projection,automatic_native;
    if(o.compatibility){
        if(!o.journal){automatic_journal=std::string(o.output)+".scj";o.journal=automatic_journal.c_str();}
        if(!o.raw_only&&!o.projection){
            automatic_projection=std::string(o.output)+".values.json";o.projection=automatic_projection.c_str();
        }
        // Preserve the original --output contract for historical callers.
        // An explicitly separate historical destination selects the native
        // report as --output instead, as in the modern CLI.
        if(!o.historical){
            o.historical=o.output;
            automatic_native=std::string(o.output)+".native.json";
            o.output=automatic_native.c_str();
        }
        const std::array<const char*,5> paths{o.output,o.journal,o.projection,o.csv,o.historical};
        for(std::size_t i=0;i<paths.size();++i)for(std::size_t j=i+1;j<paths.size();++j)
            if(paths[i]&&paths[j]&&!strcmp(paths[i],paths[j])){
                fprintf(stderr,"Native J1979: generated journal or projection destination aliases export\n");return 2;
            }
        if(!journal_plan(o).valid()){
            fprintf(stderr,"Native J1979: invalid original journal scope\n");return 2;
        }
    }
    if (!isatty(STDIN_FILENO)) {
        fprintf(stderr,"Native J1979: interactive local physical operator approval required\n");
        return 2;
    }
    fprintf(stderr,
        "SAE J1979 read-only, selected ECU, vehicle stationary, "
        "correct interface and protocol? Type yes: ");
    char confirmation[16]={0};
    if (!fgets(confirmation,sizeof(confirmation),stdin) ||
        strcmp(confirmation,"yes\n")) {
        fprintf(stderr,"Native J1979: authorization not granted\n");
        return 2;
    }
    /* Reserve output before opening any ECU-capable transport. Preserve
     * evidence if the physical link fails or the user cancels mid-session. */
    int fd=open(o.output,O_RDWR|O_CREAT|O_EXCL|O_NOFOLLOW|O_CLOEXEC,0600);
    if (fd<0) {
        fprintf(stderr,"Native J1979: output already exists or is not safe\n");
        return 2;
    }
    FILE *stream=fdopen(fd,"w");
    if (!stream) {close(fd);return 2;}
    std::unique_ptr<cd::liveexport::Destination> projection,csv,historical;
    try{
        cd::liveexport::validate_reservation(fd,o.output);
        projection=std::make_unique<cd::liveexport::Destination>(o.projection);
        csv=std::make_unique<cd::liveexport::Destination>(o.csv);
        historical=std::make_unique<cd::liveexport::Destination>(o.historical);
    }catch(const std::exception& e){
        fprintf(stderr,"Native J1979: %s\n",e.what());
        fclose(stream);return 2;
    }
    JournalFd journal_fd;
    std::unique_ptr<cd::socketcampaign::Writer> journal;
    cd::socketcampaign::Plan scope{};
    if(o.journal){
        try{
            scope=journal_plan(o);
            if(!scope.valid())throw std::invalid_argument("Invalid journal campaign scope");
            journal_fd.value=open(o.journal,O_RDWR|O_CREAT|O_EXCL|O_NOFOLLOW|O_CLOEXEC,0600);
            cd::liveexport::validate_reservation(journal_fd.value,o.journal);
            journal=std::make_unique<cd::socketcampaign::Writer>(journal_fd.value,scope);
        }catch(const std::exception& e){
            fprintf(stderr,"SocketCAN journal unavailable: %s\n",e.what());
            fclose(stream);return 2;
        }
    }
    std::string scan_started;
    if(compat_scan){
        try{scan_started=cd::evidenceio::utc_timestamp();}catch(const std::exception& e){
            fprintf(stderr,"Native J1979: %s\n",e.what());fclose(stream);return 2;
        }
    }
    cancel_requested=0;
    struct sigaction handler{},old_int{},old_term{};
    handler.sa_handler=cancel_handler;
    sigemptyset(&handler.sa_mask);
    bool restored_handlers=false;
    if (sigaction(SIGINT,&handler,&old_int)==0) {
        if (sigaction(SIGTERM,&handler,&old_term)==0) restored_handlers=true;
        else sigaction(SIGINT,&old_int,NULL);
    }
    j1979_isotp_link link{};
    link.socket_fd=-1;
    bool opened=restored_handlers &&
        j1979_isotp_open(&link,o.interface_name,o.tx,o.rx,&cancel_requested);
    if(journal){
        // The journal header exists before opening a physical channel.
        // A failure leaves a prefix; never invent a terminal or retry.
        bool complete=false;
        std::optional<cd::json::Value> completion;
        if(o.compatibility){
            using V=cd::json::Value;
            const auto zero=V{cd::json::Integer{"0"}};
            // No sealed capture yet. A transport startup failure still
            // produces a negative summary, never a fabricated measurement.
            completion=V{V::Object{{"completed",V{false}},{"cycles",zero},{"observations",zero},
                {"stop_reason",V{std::string(opened?"CAMPAIGN_FAILED":"TRANSPORT_UNAVAILABLE")}},
                {"native_report",V{}},{"capture",V{std::string(o.journal)}},{"capture_terminal",V{false}},
                {"numeric_projection",V{}},{"export_completed",V{false}},
                {"historical_report",V{}},{"historical_completed",V{false}}}};
        }
        try{
            if(!opened){
                if(o.compatibility&&historical->requested()){
                    cd::network::history::HistoricalLive failure{};
                    failure.vin=o.vin;failure.pair={o.tx,o.rx};failure.raw_only=o.raw_only;
                    failure.cycles=o.cycles;failure.interval=o.interval_ms;failure.budget=o.budget_ms;
                    failure.pids.assign(o.pids,o.pids+o.pid_count);
                    failure.stop=cancel_requested?"CANCELLED":"TRANSPORT_UNAVAILABLE";
                    const auto report=cd::network::history::historical_live_startup_failure(failure,o.interface_name);
                    const auto text=cd::json::serialize(report)+"\n";
                    const auto table=csv->requested()?cd::network::history::historical_live_csv(report,std::string(o.vin)):std::string{};
                    historical->persist(text);csv->persist(table);
                    auto fields=completion->object();
                    fields["stop_reason"]=cd::json::Value{failure.stop};
                    fields["historical_report"]=cd::json::Value{std::string(o.historical)};
                    fields["csv"]=o.csv?cd::json::Value{std::string(o.csv)}:cd::json::Value{};
                    completion=cd::json::Value{std::move(fields)};
                }
                throw std::runtime_error("Selected SocketCAN ISO-TP unavailable");
            }
            const cd::socketcampaign::Link physical{j1979_isotp_exchange,journal_clock,j1979_isotp_current,journal_wait,&link};
            const auto result=cd::socketcampaign::record(scope,physical,*journal,
                o.live&&!o.quiet?cd::liveoptions::show_sample:nullptr);
            // The observed exchanges remain in the journal. If the local
            // descriptor cannot be retired, do not seal a successful report.
            if(!j1979_isotp_close_checked(&link)){
                if(completion){
                    auto fields=completion->object();
                    fields["stop_reason"]=cd::json::Value{std::string("TRANSPORT_CLOSE_FAILED")};
                    completion=cd::json::Value{std::move(fields)};
                }
                throw std::runtime_error("SocketCAN local close failed; journal prefix retained");
            }
            if(fwrite(result.report.data(),1,result.report.size(),stream)!=result.report.size()||
                fflush(stream)||fsync(fd))
                throw std::runtime_error("SocketCAN report persistence failed");
            // The terminal binds the exact report only after durable output.
            cd::socketcampaign::finish(*journal,result);
            complete=result.completed;
            if(o.compatibility){
                using V=cd::json::Value;
                const auto report=cd::json::parse_report(result.report,64u*1024u*1024u);
                const auto samples=report.at("raw_samples").unsigned_integer()+report.at("missing_samples").unsigned_integer();
                completion=V{V::Object{{"completed",V{complete}},{"cycles",report.at("completed_cycles")},
                    {"observations",V{cd::json::Integer{std::to_string(samples)}}},{"stop_reason",report.at("stop_reason")},
                    {"native_report",V{std::string(o.output)}},{"capture",V{std::string(o.journal)}},{"capture_terminal",V{true}},
                    {"numeric_projection",V{}},{"export_completed",V{!projection->requested()&&!csv->requested()}},
                    {"historical_report",V{}},{"historical_completed",V{false}}}};
            }
            if(projection->requested()||(!o.compatibility&&csv->requested())){
                cd::liveexport::Destination none(nullptr);
                const auto exported=cd::liveexport::publish_recorded(journal_fd.value,o.journal,
                    cd::network::history::LiveEvidenceKind::socket_journal,{},fd,o.output,result.report,
                    {o.tx,o.rx},o.vin,0,*projection,o.compatibility?none:*csv,o.raw_only);
                complete=complete&&exported.complete;
                if(completion){
                    auto fields=completion->object();
                    fields["numeric_projection"]=o.projection?cd::json::Value{std::string(o.projection)}:cd::json::Value{};
                    fields["export_completed"]=cd::json::Value{exported.complete};
                    completion=cd::json::Value{std::move(fields)};
                }
                fprintf(stderr,"J1979 live export: %zu samples, source SHA-256 %s, %s\n",
                    exported.samples,exported.source_sha256.c_str(),exported.complete?"complete":"incomplete");
            }
            if(historical->requested()){
                const auto exported=cd::liveexport::publish_historical_socket(journal_fd.value,o.journal,
                    fd,o.output,result.report,{o.tx,o.rx},o.vin,*historical,o.compatibility?csv.get():nullptr);
                complete=complete&&exported.complete;
                if(completion){
                    auto fields=completion->object();
                    fields["historical_report"]=cd::json::Value{std::string(o.historical)};
                    fields["historical_completed"]=cd::json::Value{exported.complete};
                    fields["csv"]=o.csv?cd::json::Value{std::string(o.csv)}:cd::json::Value{};
                    if(!projection->requested())fields["export_completed"]=cd::json::Value{exported.complete};
                    completion=cd::json::Value{std::move(fields)};
                }
            }
        }catch(const std::exception& e){
            complete=false;
            fprintf(stderr,"SocketCAN journal retained without confirmed completion: %s\n",e.what());
            j1979_isotp_close(&link);
        }
        if(restored_handlers){sigaction(SIGINT,&old_int,NULL);sigaction(SIGTERM,&old_term,NULL);}
        if(fclose(stream))complete=false;
        if(completion){
            auto fields=completion->object();fields["completed"]=cd::json::Value{complete};
            if(!complete&&fields.at("stop_reason").null())fields["stop_reason"]=cd::json::Value{std::string("NATIVE_EXPORT_INCOMPLETE")};
            const auto summary=cd::json::serialize(cd::json::Value{std::move(fields)})+"\n";
            if(fwrite(summary.data(),1,summary.size(),stdout)!=summary.size()||fflush(stdout)!=0)complete=false;
        }
        return complete?0:2;
    }
    j1979_can_plan plan{};
    plan.exchange=j1979_isotp_exchange;
    plan.clock=nullptr; /* CLOCK_MONOTONIC in the native C++ campaign engine */
    plan.current=j1979_isotp_current;
    plan.context=&link;
    plan.tx=o.tx;plan.rx=o.rx;
    plan.budget_ms=o.budget_ms;
    plan.expected_vin=o.vin;
    j1979_can_result result{};
    j1979_live_result live_result{};
    j1979_live_plan live_plan{};
    live_plan.channel=plan;
    live_plan.pid_count=o.pid_count;
    live_plan.cycles=o.cycles;
    live_plan.interval_ms=o.interval_ms;
    live_plan.raw_recording_only=o.raw_only;
    live_plan.selected_inventory_only=o.selected_inventory;
    std::copy_n(o.pids,o.pid_count,live_plan.pids);
    int scan_status=opened ?
        (o.live ? j1979_live_record_observed(&live_plan,&live_result,
            o.quiet?nullptr:cd::liveoptions::show_sample,nullptr) :
                  j1979_can_scan(&plan,&result)) : -1;
    if (!opened) fprintf(stderr,"Native J1979: selected SocketCAN ISO-TP unavailable\n");
    /* Do not rewrite the engine's terminal evidence after a signal. A
     * signal during an exchange withdraws current(); a signal after a
     * completed exchange cannot retroactively invalidate its response. */
    if (cancel_requested && !o.live && !result.completed &&
        !strcmp(result.stop_reason,"CONTEXT_CHANGED")) result.cancelled=true;
    if (scan_status || !opened) {
        if (o.live) {
            live_result.completed=false;
            snprintf(live_result.stop_reason,sizeof(live_result.stop_reason),"%s",
                     !opened ? "TRANSPORT_UNAVAILABLE":"CAMPAIGN_FAILED");
        } else {
            result.completed=false;
            snprintf(result.stop_reason,sizeof(result.stop_reason),"%s",
                     !opened ? "TRANSPORT_UNAVAILABLE":"CAMPAIGN_FAILED");
        }
    }
    const bool closed=j1979_isotp_close_checked(&link);
    if (opened&&!closed){
        if(!o.live)j1979_can_note_transport_close_failure(&result);
        // Keep the historical live payload unchanged: its completed flag
        // describes the read recipe, not local descriptor retirement.
        fputs("Native J1979: closing SocketCAN failed; retaining observations, command unsuccessful\n",stderr);
    }
    if (restored_handlers) {
        sigaction(SIGINT,&old_int,NULL);
        sigaction(SIGTERM,&old_term,NULL);
    }
    bool saved=false,compatibility_complete=true;
    if (o.live && live_result.steps) {
        saved=j1979_live_write_json(stream,&live_plan,&live_result,o.interface_name);
    } else if (!o.live) {
        if(!result.steps)
            j1979_can_startup_failure(&result,plan.expected_vin!=nullptr,!opened);
        try{
            saved=compat_scan?write_compat_scan(stream,plan,result,o.interface_name,scan_started,compatibility_complete):
                j1979_can_write_json(stream,&plan,&result,o.interface_name);
        }catch(const std::exception& e){fprintf(stderr,"Native J1979 compatibility report: %s\n",e.what());}
    } else {
        saved=fputs(
            "{\"schema\":\"camarodiag-j1979-live-linux-c-v1\","
            "\"protocol\":\"SAE-J1979\",\"completed\":false,"
            "\"physical_vehicle_verified\":false,"
            "\"permits_programming\":false,"
            "\"stop_reason\":\"TRANSPORT_UNAVAILABLE\",\"steps\":[]}\n",stream)!=EOF;
    }
    if (saved) saved=fflush(stream)==0 && fsync(fd)==0;
    if (fclose(stream)!=0) saved=false;
    int status=opened && closed && scan_status==0 && saved && compatibility_complete &&
        (o.live ? live_result.completed : result.completed) ? 0:2;
    if(o.scan_command&&historical->requested()&&saved){
        try{
            historical->persist(scan_projection(plan,result));
        }catch(const std::exception& e){
            fprintf(stderr,"Native J1979 historical projection: %s\n",e.what());
            status=2;
        }
    }
    if (!saved) fprintf(stderr,"Native J1979: output was not persisted completely\n");
    if(o.scan_command&&saved){
        // Machine-readable status follows durable publication. The native
        // report remains the authority for the observations and identities.
        using V=cd::json::Value;
        const auto summary=cd::json::serialize(V{V::Object{
            {"completed",V{status==0}},
            {"stop_reason",result.stop_reason[0]?V{std::string(result.stop_reason)}:
                !compatibility_complete?V{std::string("NATIVE_EXPORT_INCOMPLETE")}:V{}},
            {"steps",V{cd::json::Integer{std::to_string(result.step_count)}}}}})+"\n";
        if(fwrite(summary.data(),1,summary.size(),stdout)!=summary.size()||fflush(stdout)!=0)status=2;
    }
    j1979_can_result_free(&result);
    j1979_live_free(&live_result);
    return status;
}
