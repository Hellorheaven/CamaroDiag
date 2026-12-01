#include "programming_journal.hpp"
#include <sqlite3.h>
#include <array>
#include <cassert>
#include <cstdlib>
#include <fstream>
#include <stdexcept>
using namespace cd::programming_journal;
namespace {
const Metadata metadata{"synthetic ECU","synthetic HW revision 1",std::string(64,'a'),std::string(64,'b')};
constexpr std::array<State,8> sequence{State::prepared,State::erase_intent,State::program_intent,State::verify_intent,
    State::verified,State::restart_intent,State::postcheck,State::completed};
struct Temp{
    std::filesystem::path root;
    Temp(){char name[]="/tmp/cd-journal-XXXXXX";const char* p=mkdtemp(name);assert(p);root=p;}
    ~Temp(){std::error_code e;std::filesystem::remove_all(root,e);}
};
template<class F> void rejects(F operation){
    bool denied=false;try{operation();}catch(const std::exception&){denied=true;}assert(denied);
}
void execute_sql(const std::filesystem::path& path,const char* sql,bool create=false){
    sqlite3* db=nullptr;const auto flags=SQLITE_OPEN_READWRITE|(create?SQLITE_OPEN_CREATE:0);
    assert(sqlite3_open_v2(path.c_str(),&db,flags,nullptr)==SQLITE_OK);
    assert(sqlite3_exec(db,sql,nullptr,nullptr,nullptr)==SQLITE_OK);assert(sqlite3_close(db)==SQLITE_OK);
}
void complete(){
    Temp tmp;const auto path=tmp.root/"complete.sqlite";
    {
        auto journal=Journal::create(path,metadata);
        assert(journal.metadata()==metadata);
        for(std::size_t i=1;i<sequence.size();++i)journal.advance(sequence[i-1],sequence[i]);
        assert(journal.history()==std::vector<State>(sequence.begin(),sequence.end()));
    }
    auto reopened=Journal::reopen(path);
    assert(reopened.state()==State::completed);
    reopened.fault();assert(reopened.history()==std::vector<State>(sequence.begin(),sequence.end()));
    rejects([&]{reopened.advance(State::completed,State::prepared);});
}
void every_critical_phase(){
    Temp tmp;
    for(std::size_t stop=1;stop<sequence.size()-1;++stop){
        const auto path=tmp.root/(std::to_string(stop)+".sqlite");
        {
            auto journal=Journal::create(path,metadata);
            for(std::size_t i=1;i<=stop;++i)journal.advance(sequence[i-1],sequence[i]);
        }
        {
            auto reopened=Journal::reopen(path);
            assert(reopened.state()==State::recovery_required);
            auto history=std::vector<State>(sequence.begin(),sequence.begin()+static_cast<std::ptrdiff_t>(stop+1));
            history.push_back(State::recovery_required);
            assert(reopened.history()==history);
            rejects([&]{reopened.advance(sequence[stop],State::completed);});
            rejects([&]{reopened.advance(State::recovery_required,State::prepared);});
            reopened.fault();assert(reopened.history()==history);
        }
        auto again=Journal::reopen(path);assert(again.state()==State::recovery_required);
        assert(again.history().size()==stop+2);
    }
}
void refusal(){
    Temp tmp;const auto missing=tmp.root/"missing.sqlite";
    rejects([&]{(void)Journal::reopen(missing);});assert(!std::filesystem::exists(missing));
    auto bad=metadata;bad.original_sha256="bad";
    rejects([&]{(void)Journal::create(missing,bad);});assert(!std::filesystem::exists(missing));
    bad=metadata;bad.target=" ";rejects([&]{(void)Journal::create(missing,bad);});
    const auto path=tmp.root/"abort.sqlite";
    auto journal=Journal::create(path,metadata);
    rejects([&]{journal.advance(State::prepared,State::completed);});
    rejects([&]{(void)Journal::create(path,metadata);});
    assert(journal.history()==std::vector<State>{State::prepared});
    journal.fault();journal.fault();assert(journal.state()==State::aborted);
    const auto link=tmp.root/"link.sqlite";std::filesystem::create_symlink(path,link);
    rejects([&]{(void)Journal::reopen(link);});rejects([&]{(void)Journal::create(link,metadata);});
    auto restarted=Journal::reopen(path);assert(restarted.state()==State::aborted);
}
void stale_and_fault(){
    Temp tmp;const auto path=tmp.root/"stale.sqlite";
    auto first=Journal::create(path,metadata);
    auto second=Journal::reopen(path);
    first.advance(State::prepared,State::erase_intent);
    rejects([&]{second.advance(State::prepared,State::erase_intent);});
    second.fault();first.fault();
    assert((first.history()==std::vector<State>{State::prepared,State::erase_intent,State::recovery_required}));
}
void old_sqlite_and_corruption(){
    Temp tmp;const auto legacy=tmp.root/"python.sqlite";
    const std::string ddl="CREATE TABLE metadata (target TEXT NOT NULL, profile TEXT NOT NULL, original_sha256 TEXT NOT NULL, desired_sha256 TEXT NOT NULL);"
        "INSERT INTO metadata VALUES ('synthetic ECU','synthetic HW revision 1','"+metadata.original_sha256+"','"+metadata.desired_sha256+"');"
        "CREATE TABLE events (seq INTEGER PRIMARY KEY, state TEXT NOT NULL, stamp TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP);"
        "INSERT INTO events(state) VALUES ('prepared');INSERT INTO events(state) VALUES ('erase_intent');";
    execute_sql(legacy,ddl.c_str(),true);
    {auto journal=Journal::reopen(legacy);assert(journal.metadata()==metadata&&journal.state()==State::recovery_required);}
    for(const auto& [name,mutation]:std::array<std::pair<const char*,const char*>,5>{{
        {"skipped","UPDATE events SET state='completed' WHERE seq=2"},
        {"gap","UPDATE events SET seq=4 WHERE seq=2"},
        {"extra","INSERT INTO metadata SELECT * FROM metadata"},
        {"digest","UPDATE metadata SET desired_sha256='fake'"},
        {"trigger","CREATE TRIGGER forged AFTER INSERT ON events BEGIN UPDATE events SET state='completed' WHERE seq=NEW.seq; END"}
    }}){
        const auto path=tmp.root/(std::string(name)+".sqlite");
        execute_sql(path,ddl.c_str(),true);execute_sql(path,mutation);
        rejects([&]{(void)Journal::reopen(path);});
    }
}
}
int main(){complete();every_critical_phase();refusal();stale_and_fault();old_sqlite_and_corruption();}
