#include "programming_journal.hpp"
#include <sqlite3.h>
#include <algorithm>
#include <array>
#include <cstdint>
#include <fcntl.h>
#include <memory>
#include <stdexcept>
#include <sys/stat.h>
#include <unistd.h>
#include <utility>
namespace cd::programming_journal {
namespace {
constexpr std::array<std::string_view,10> names{
    "prepared","erase_intent","program_intent","verify_intent","verified",
    "restart_intent","postcheck","completed","aborted","recovery_required"};
void require(bool ok,const char* why){if(!ok)throw std::invalid_argument(why);}
bool digest(std::string_view s){
    return s.size()==64&&std::all_of(s.begin(),s.end(),[](char c){return(c>='0'&&c<='9')||(c>='a'&&c<='f');});
}
bool nonblank(std::string_view s){
    return s.size()<=65536&&s.find('\0')==std::string_view::npos&&s.find_first_not_of(" \t\r\n\v\f")!=std::string_view::npos;
}
bool critical(State s){return s>=State::erase_intent&&s<=State::postcheck;}
bool forward(State a,State b){return a>=State::prepared&&a<State::completed&&static_cast<int>(b)==static_cast<int>(a)+1;}
bool successor(State a,State b){
    return forward(a,b)||(a==State::prepared&&b==State::aborted)||(critical(a)&&b==State::recovery_required);
}
[[noreturn]] void sql_error(sqlite3* db,const char* operation){
    throw std::runtime_error(std::string(operation)+": "+(db?sqlite3_errmsg(db):"SQLite unavailable"));
}
void sql(sqlite3* db,const char* command){
    if(!db)throw std::logic_error("Closed programming journal");
    if(sqlite3_exec(db,command,nullptr,nullptr,nullptr)!=SQLITE_OK)sql_error(db,"Programming journal SQL failed");
}
class Statement{
    sqlite3* db_;
    sqlite3_stmt* statement_{};
public:
    Statement(sqlite3* db,const char* command):db_(db){
        if(!db_)throw std::logic_error("Closed programming journal");
        const auto result=sqlite3_prepare_v2(db_,command,-1,&statement_,nullptr);
        if(result!=SQLITE_OK){
            if(statement_)sqlite3_finalize(statement_);
            sql_error(db_,"Programming journal statement failed");
        }
    }
    ~Statement(){if(statement_)sqlite3_finalize(statement_);}
    Statement(const Statement&)=delete;
    Statement& operator=(const Statement&)=delete;
    void bind(int index,std::string_view text){
        if(sqlite3_bind_text64(statement_,index,text.data(),text.size(),SQLITE_TRANSIENT,SQLITE_UTF8)!=SQLITE_OK)
            sql_error(db_,"Programming journal parameter failed");
    }
    bool row(){
        const int result=sqlite3_step(statement_);
        if(result==SQLITE_ROW)return true;
        if(result==SQLITE_DONE)return false;
        sql_error(db_,"Programming journal read/write failed");
    }
    std::string text(int column)const{
        require(sqlite3_column_type(statement_,column)==SQLITE_TEXT,"Invalid journal text field");
        const auto* p=sqlite3_column_text(statement_,column);
        const auto len=sqlite3_column_bytes(statement_,column);
        require(p&&len>=0&&len<=65536,"Invalid journal text length");
        return {reinterpret_cast<const char*>(p),static_cast<std::size_t>(len)};
    }
    std::int64_t integer(int column)const{
        require(sqlite3_column_type(statement_,column)==SQLITE_INTEGER,"Invalid journal integer field");
        return sqlite3_column_int64(statement_,column);
    }
};
class Transaction{
    sqlite3* db_;bool committed_{};
public:
    explicit Transaction(sqlite3* db):db_(db){sql(db_,"BEGIN IMMEDIATE");}
    ~Transaction(){if(!committed_)(void)sqlite3_exec(db_,"ROLLBACK",nullptr,nullptr,nullptr);}
    Transaction(const Transaction&)=delete;
    Transaction& operator=(const Transaction&)=delete;
    void commit(){sql(db_,"COMMIT");committed_=true;}
};
void defensive_schema(sqlite3* db){
    sql(db,"PRAGMA trusted_schema=OFF");
    int defensive=0;
    if(sqlite3_db_config(db,SQLITE_DBCONFIG_DEFENSIVE,1,&defensive)!=SQLITE_OK||!defensive)
        sql_error(db,"Programming journal defensive mode");
}
void configure(sqlite3* db){
    if(sqlite3_busy_timeout(db,5000)!=SQLITE_OK)sql_error(db,"Programming journal busy timeout");
    defensive_schema(db);
    {
        Statement mode(db,"PRAGMA journal_mode=DELETE");
        require(mode.row()&&mode.text(0)=="delete"&&!mode.row(),"DELETE rollback journal required");
    }
    sql(db,"PRAGMA synchronous=FULL");
    Statement sync(db,"PRAGMA synchronous");
    require(sync.row()&&sync.integer(0)==2&&!sync.row(),"FULL synchronous journal required");
}
bool regular(const std::filesystem::path& path,struct stat& state){
    return !path.empty()&&path.native().find('\0')==std::string::npos&&
        lstat(path.c_str(),&state)==0&&S_ISREG(state.st_mode)&&state.st_nlink==1&&state.st_uid==geteuid();
}
void parent_sync(const std::filesystem::path& path){
    const auto parent=path.parent_path().empty()?std::filesystem::path("."):path.parent_path();
    const int fd=open(parent.c_str(),O_RDONLY|O_DIRECTORY|O_CLOEXEC);
    if(fd<0)throw std::runtime_error("Cannot open programming journal parent directory");
    const bool flushed=fsync(fd)==0;const bool closed=close(fd)==0;
    if(!flushed||!closed)throw std::runtime_error("Programming journal directory persistence failed");
}
}
std::string_view state_name(State s){
    const auto n=static_cast<int>(s);
    require(n>=0&&static_cast<std::size_t>(n)<names.size(),"Invalid journal state");
    return names[static_cast<std::size_t>(n)];
}
State parse_state(std::string_view s){
    const auto it=std::find(names.begin(),names.end(),s);
    require(it!=names.end(),"Invalid journal state");
    return static_cast<State>(it-names.begin());
}
void Metadata::validate()const{
    require(nonblank(target)&&nonblank(profile),"Exact target and profile are required");
    require(digest(original_sha256)&&digest(desired_sha256),"Invalid SHA-256");
}
Journal::Journal(sqlite3* db):db_(db){}
Journal::~Journal(){if(db_)sqlite3_close_v2(db_);}
Journal::Journal(Journal&& other)noexcept:db_(std::exchange(other.db_,nullptr)){}
Journal Journal::open_existing(const std::filesystem::path& path){
    struct stat before{},after{};
    require(regular(path,before),"Existing local regular journal required");
    sqlite3* db=nullptr;
    const auto result=sqlite3_open_v2(path.c_str(),&db,SQLITE_OPEN_READWRITE|SQLITE_OPEN_FULLMUTEX|SQLITE_OPEN_NOFOLLOW,nullptr);
    Journal journal(db);
    if(result!=SQLITE_OK)sql_error(db,"Cannot open existing programming journal");
    require(regular(path,after)&&before.st_dev==after.st_dev&&before.st_ino==after.st_ino,
        "Programming journal path changed");
    configure(db);return journal;
}
Journal Journal::create(const std::filesystem::path& path,const Metadata& metadata){
    metadata.validate();
    require(!path.empty()&&path.native().find('\0')==std::string::npos,"Invalid programming journal path");
    const int fd=open(path.c_str(),O_CREAT|O_EXCL|O_WRONLY|O_NOFOLLOW|O_CLOEXEC,0600);
    if(fd<0)throw std::runtime_error("Cannot exclusively create programming journal");
    if(close(fd)!=0)throw std::runtime_error("Programming journal reservation close failed");
    // Preserve a failed reservation for inspection. Never overwrite or
    // delete an unknown file in a recovery workflow.
    auto journal=open_existing(path);
    {
        Transaction transaction(journal.db_);
        sql(journal.db_,"CREATE TABLE metadata (target TEXT NOT NULL, profile TEXT NOT NULL, original_sha256 TEXT NOT NULL, desired_sha256 TEXT NOT NULL)");
        {
            Statement insert(journal.db_,"INSERT INTO metadata VALUES (?,?,?,?)");
            insert.bind(1,metadata.target);insert.bind(2,metadata.profile);
            insert.bind(3,metadata.original_sha256);insert.bind(4,metadata.desired_sha256);
            require(!insert.row(),"Unexpected metadata insertion result");
        }
        sql(journal.db_,"CREATE TABLE events (seq INTEGER PRIMARY KEY, state TEXT NOT NULL, stamp TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP)");
        journal.append(State::prepared);
        journal.validate();
        transaction.commit();
    }
    parent_sync(path);return journal;
}
Journal Journal::reopen(const std::filesystem::path& path){
    auto journal=open_existing(path);
    Transaction transaction(journal.db_);
    journal.validate();
    if(critical(journal.state())){
        journal.append(State::recovery_required);
        require(journal.state()==State::recovery_required,"Recovery state was not persisted");
    }
    transaction.commit();return journal;
}
Snapshot Journal::inspect(std::span<const unsigned char> snapshot){
    constexpr std::string_view header("SQLite format 3\0",16);
    require(snapshot.size()>=100&&snapshot.size()<=max_snapshot_bytes&&
        std::equal(header.begin(),header.end(),snapshot.begin())&&snapshot[18]==1&&snapshot[19]==1,
        "Closed rollback-mode programming journal snapshot required");
    // SQLite's deserialize API accepts writable pointer types. Keep a
    // private copy and explicitly prohibit writes and extensions.
    std::vector<unsigned char> bytes(snapshot.begin(),snapshot.end());
    sqlite3* db=nullptr;
    const int opened=sqlite3_open_v2(":memory:",&db,SQLITE_OPEN_READWRITE|SQLITE_OPEN_CREATE|SQLITE_OPEN_FULLMUTEX,nullptr);
    Journal journal(db);
    if(opened!=SQLITE_OK)sql_error(db,"Cannot open private journal inspection");
    defensive_schema(db);
    const auto length=static_cast<sqlite3_int64>(bytes.size());
    if(sqlite3_deserialize(db,"main",bytes.data(),length,length,SQLITE_DESERIALIZE_READONLY)!=SQLITE_OK)
        sql_error(db,"Cannot load private journal snapshot");
    sql(db,"PRAGMA query_only=ON");
    journal.validate();
    auto metadata=journal.metadata();
    auto history=journal.history();
    const bool blocked=critical(history.back())||history.back()==State::recovery_required;
    return {std::move(metadata),std::move(history),blocked};
}
Metadata Journal::metadata()const{
    Statement query(db_,"SELECT target,profile,original_sha256,desired_sha256 FROM metadata LIMIT 2");
    require(query.row(),"Missing programming journal metadata");
    Metadata m{query.text(0),query.text(1),query.text(2),query.text(3)};
    require(!query.row(),"Duplicate programming journal metadata");
    m.validate();return m;
}
std::vector<State> Journal::history()const{
    Statement query(db_,"SELECT seq,state FROM events ORDER BY seq LIMIT 9");
    std::vector<State> states;
    while(query.row()){
        require(states.size()<8&&query.integer(0)==static_cast<std::int64_t>(states.size()+1),
            "Invalid programming journal sequence");
        const auto state=parse_state(query.text(1));
        require(states.empty()?state==State::prepared:successor(states.back(),state),"Invalid programming journal history");
        states.push_back(state);
    }
    require(!states.empty(),"Missing programming journal history");
    return states;
}
State Journal::state()const{return history().back();}
void Journal::validate()const{
    // Only the two historical ordinary tables are admitted. A forged view
    // or trigger must not intercept an apparently durable state transition.
    Statement schema(db_,"SELECT type,name,sql FROM sqlite_schema ORDER BY name");
    require(schema.row()&&schema.text(0)=="table"&&schema.text(1)=="events"&&
        schema.text(2)=="CREATE TABLE events (seq INTEGER PRIMARY KEY, state TEXT NOT NULL, stamp TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP)",
        "Unsupported programming event schema");
    require(schema.row()&&schema.text(0)=="table"&&schema.text(1)=="metadata"&&
        schema.text(2)=="CREATE TABLE metadata (target TEXT NOT NULL, profile TEXT NOT NULL, original_sha256 TEXT NOT NULL, desired_sha256 TEXT NOT NULL)"&&
        !schema.row(),"Unsupported programming metadata schema");
    (void)metadata();(void)history();
}
void Journal::append(State state){
    Statement insert(db_,"INSERT INTO events(state) VALUES (?)");
    insert.bind(1,state_name(state));
    require(!insert.row(),"Unexpected journal insertion result");
}
void Journal::advance(State expected,State following){
    Transaction transaction(db_);validate();
    require(state()==expected&&forward(expected,following),"Stale or forbidden programming transition");
    append(following);
    require(state()==following,"Programming journal transition was not persisted");
    transaction.commit();
}
void Journal::fault(){
    Transaction transaction(db_);validate();
    const auto current=state();
    if(current==State::prepared){append(State::aborted);require(state()==State::aborted,"Abort state was not persisted");}
    else if(critical(current)){append(State::recovery_required);require(state()==State::recovery_required,"Recovery state was not persisted");}
    // Terminal states are immutable, even after repeated failure.
    transaction.commit();
}
}
