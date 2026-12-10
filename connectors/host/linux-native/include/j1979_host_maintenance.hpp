#pragma once
#include "j1979_maintenance_campaign.h"
#include "j1979_maintenance_journal.h"
#include "j1979_elm_can.hpp"
#include <cstdint>
#include <functional>
#include <utility>
#include <string>
#include <string_view>
#include <signal.h>
namespace cd::hostmaint {
using Campaign=J1979MaintenanceCampaign;
using Scope=Campaign::Scope;
using Journal=J1979MaintenanceJournal;
using Current=std::function<bool()>;
// Host clocks are 64-bit monotonic milliseconds. No wrap or failed clock
// sample can authorize another transmission or a successful reply.
inline bool within_exchange(std::uint64_t start,std::uint64_t now,unsigned timeout) noexcept {
    return start!=0&&now>=start&&timeout!=0&&now-start<timeout;
}
inline bool valid_exchange_end(std::uint64_t start,std::uint64_t now,unsigned timeout,bool timed_out) noexcept {
    return within_exchange(start,now,timeout)||
        (timed_out&&start!=0&&now>=start&&timeout!=0&&now-start==timeout);
}
struct Result{
    Campaign::Evidence evidence;
    bool journal_created{},recovery_latched{},local_socket_closed{},local_serial_closed{},elm_transport{};
    std::string error;
};
// Optional independent export of the exact pre-command evidence. The sink
// must return true only after durable publication and readback. A failure
// blocks the operation before CM/1 baseline/intent can authorize transmission.
using BaselineSink=std::function<bool(const Campaign::Evidence&)>;
class ExportingStore final:public Campaign::Store {
    Journal& journal_;
    BaselineSink sink_;
public:
    ExportingStore(Journal& journal,BaselineSink sink):journal_(journal),sink_(std::move(sink)){}
    bool begin(const Scope& s)override{return journal_.begin(s);}
    bool baseline(const Campaign::Evidence& e)override{
        try{if(sink_&&!sink_(e))return false;}catch(...){return false;}
        return journal_.baseline(e);
    }
    bool intent(const Campaign::Evidence& e)override{return journal_.intent(e);}
    bool finish(const Campaign::Evidence& e)override{return journal_.finish(e);}
    void uncertain()override{journal_.uncertain();}
};
Result run_socket(const Scope&,const char* interface,const char* directory,const char* journal_name,
    bool warning,bool approved,const volatile sig_atomic_t* cancel,BaselineSink={});
struct ElmResult{Result result;std::vector<elmcan::Observation> observations;};
ElmResult run_elm(const Scope&,elmcan::Scope,legacy::Link&,Current,const char* directory,const char* journal_name,bool warning,bool approved,elmcan::EvidenceSink={},BaselineSink={});
std::string baseline_report(const Campaign::Evidence&);
std::string report(const Result&,std::string_view digest,std::string_view independent_journal_report);
class FileStorage final:public Journal::Storage{
    int dir_{-1},fd_{-1},marker_{-1};
    std::string journal_name_;
    bool failed_{},latched_{};
    bool same_file()const;
    bool same_marker()const;
public:
    FileStorage(const char* directory,const char* journal_name);
    ~FileStorage()override;
    FileStorage(const FileStorage&)=delete;
    FileStorage& operator=(const FileStorage&)=delete;
    bool ready()override;
    bool size(size_t&)override;
    bool append(const uint8_t*,size_t)override;
    bool flush()override;
    bool read(size_t,uint8_t*,size_t)override;
    void latchRecovery()override;
    bool latched()const{return latched_;}
};
}
