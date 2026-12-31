#pragma once
#include "elm_session.hpp"
#include <deque>
#include <set>

namespace cd::sim {
// CDPT/1 is a private synthetic bench RPC, not a standardized J2534
// network protocol or native PassThru driver.
class CdptSession {
public:
    explicit CdptSession(unsigned fixed_protocol=0);
    std::string exchange(const std::string& raw,const Vehicle& vehicle);
private:
    const unsigned fixed_;
    bool opened_=false;
    unsigned protocol_=0;
    std::set<std::string> filters_;
    std::deque<std::string> queue_;
    std::string first_write_bench_value_="0000";
    bool legacy()const{return protocol_>=1&&protocol_<=5;}
    bool extended()const{return protocol_==7||protocol_==9;}
    std::string ecm()const{return extended()?"18DAF110":"000007E8";}
    std::string tcm()const{return extended()?"18DAF111":"000007E9";}
    void reset_channel();
    std::string process(const std::vector<std::string>& tokens,const Vehicle& vehicle);
    std::string write(const std::string& id,const std::string& pdu,const Vehicle& vehicle);
    std::string writeLegacy(const std::string& header,const std::string& pdu,const Vehicle& vehicle);
};
}
