#include "native_evidence_io.hpp"
#include <cassert>
#include <cstdlib>
#include <filesystem>
#include <fstream>
#include <string>
#include <stdexcept>
#include <fcntl.h>
#include <sys/stat.h>
#include <unistd.h>

using namespace cd::evidenceio;
namespace {
std::span<const unsigned char> bytes(std::string_view s){
    return {reinterpret_cast<const unsigned char*>(s.data()),s.size()};
}
struct Temp {
    std::filesystem::path path;
    Temp(){char name[]="/tmp/camarodiag-evidence-XXXXXX";assert(mkdtemp(name));path=name;}
    ~Temp(){std::error_code ec;std::filesystem::remove_all(path,ec);}
    std::string file(std::string_view name)const{return (path/name).string();}
};
}
int main(){
    Temp t;
    const auto original=t.file("original"),copy=t.file("copy"),hard=t.file("hard"),soft=t.file("soft");
    const auto empty=t.file("empty"),fifo=t.file("fifo"),moved=t.file("moved");
    const std::string content="abc";
    assert(create_new(original.c_str(),bytes(content)));
    assert(create_new(copy.c_str(),bytes(content)));
    assert(!create_new(original.c_str(),bytes("replacement")));
    Snapshot first,second,other;
    assert(read_snapshot(original.c_str(),3,first)&&read_snapshot(original.c_str(),3,second));
    assert(first.length==3&&same_snapshot(first,second));
    assert(std::string_view(first.digest)=="ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    assert(read_snapshot(copy.c_str(),3,other)&&separate(first,other)&&!same_snapshot(first,other));
    struct stat permissions{};
    assert(!stat(original.c_str(),&permissions)&&!(permissions.st_mode&077));
    assert(!link(original.c_str(),hard.c_str()));
    assert(read_snapshot(hard.c_str(),3,other)&&!separate(first,other));
    assert(!symlink(original.c_str(),soft.c_str()));
    assert(!read_snapshot(soft.c_str(),3,other)&&!other.bytes);
    assert(!create_new(soft.c_str(),bytes(content)));
    assert(!create_new(hard.c_str(),bytes(content)));
    {std::ofstream f(empty);}
    assert(!read_snapshot(empty.c_str(),3,other));
    {
        Snapshot empty_a,empty_b;
        assert(read_snapshot(empty.c_str(),3,empty_a,true));
        assert(read_snapshot(empty.c_str(),3,empty_b,true));
        assert(empty_a.length==0&&same_snapshot(empty_a,empty_b));
        assert(std::string_view(empty_a.digest)=="e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855");
        {std::ofstream f(empty);f<<"unexpected";}
        assert(!read_snapshot(empty.c_str(),3,empty_b,true));
        assert(read_snapshot(empty.c_str(),32,empty_b,true)&&!same_snapshot(empty_a,empty_b));
        {std::ofstream f(empty,std::ios::trunc);}
        assert(!read_snapshot(empty.c_str(),3,other));
    }
    assert(!mkfifo(fifo.c_str(),0600));
    assert(!read_snapshot(fifo.c_str(),3,other));
    assert(!read_snapshot(t.path.c_str(),1024,other));
    assert(!read_snapshot(original.c_str(),2,second)&&!second.bytes);
    assert(read_snapshot(original.c_str(),3,second));
    timespec times[2]{{100,0},{100,0}};
    assert(!utimensat(AT_FDCWD,original.c_str(),times,0));
    assert(read_snapshot(original.c_str(),3,other));
    assert(!same_snapshot(second,other));
    assert(!rename(original.c_str(),moved.c_str()));
    assert(create_new(original.c_str(),bytes(content)));
    assert(read_snapshot(original.c_str(),3,other)&&separate(second,other));
    assert(!same_snapshot(second,other));
    const auto binary=t.file("binary");
    const std::string payload("a\0b\n",4);
    assert(create_new(binary.c_str(),bytes(payload)));
    assert(read_snapshot(binary.c_str(),4,other)&&other.length==4&&other.bytes[1]==0);
    assert(!create_new(t.file("zero").c_str(),{}));
    assert(!create_new(t.file("missing/sub").c_str(),bytes(content)));
    assert(!read_snapshot(nullptr,4,other)&&!other.bytes);
    const auto reserved=t.file("reserved");
    {
        ReservedOutput destination(reserved.c_str());
        assert(destination.empty());
        bool rejected=false;
        try{ReservedOutput duplicate(reserved.c_str());}
        catch(const std::runtime_error&){rejected=true;}
        assert(rejected&&destination.empty());
        assert(destination.persist(bytes(content)));
        assert(!destination.empty()&&destination.preserved(bytes(content)));
        assert(!destination.persist(bytes("different")));
        assert(!destination.preserved(bytes("different")));
        assert(read_snapshot(reserved.c_str(),3,other));
        assert(other.length==3);
    }
    const auto altered=t.file("altered");
    {
        ReservedOutput destination(altered.c_str());
        assert(destination.empty());
        {std::ofstream writer(altered);writer<<"not ours";}
        assert(!destination.empty());
        assert(!destination.persist(bytes(content)));
    }
    const auto displaced=t.file("displaced"),replacement=t.file("replacement");
    {
        ReservedOutput destination(displaced.c_str());
        assert(!rename(displaced.c_str(),replacement.c_str()));
        assert(create_new(displaced.c_str(),bytes("other")));
        assert(!destination.empty()&&!destination.persist(bytes(content)));
        assert(read_snapshot(displaced.c_str(),5,other)&&other.length==5);
    }
    const auto linked=t.file("linked"),alias=t.file("alias");
    {
        ReservedOutput destination(linked.c_str());
        assert(!link(linked.c_str(),alias.c_str()));
        assert(!destination.empty()&&!destination.persist(bytes(content)));
    }
    // Cooperative cancellation must not leave a partial snapshot or digest.
    const auto large=t.file("large");
    const std::string blocks(3u*1024u*1024u,'x');
    assert(create_new(large.c_str(),bytes(blocks)));
    unsigned checks=0;
    assert(!read_snapshot(large.c_str(),blocks.size(),other,false,[&]{return ++checks<4;}));
    assert(checks==4&&!other.bytes&&other.length==0);
    DigestSnapshot cancelled_digest{};
    checks=0;
    assert(!digest_snapshot(large.c_str(),blocks.size(),cancelled_digest,[&]{return ++checks<5;}));
    assert(checks==5&&cancelled_digest.length==0&&cancelled_digest.digest[0]==0);
    assert(!read_snapshot(large.c_str(),blocks.size(),other,false,[]{throw std::runtime_error("stop");return true;}));
    assert(!other.bytes);
    assert(read_snapshot(large.c_str(),blocks.size(),other)&&other.length==blocks.size());
    assert(digest_snapshot(large.c_str(),blocks.size(),cancelled_digest)&&
        std::string_view(cancelled_digest.digest)==other.digest);
    char digest[65]{};
    assert(sha256({},digest));
    assert(std::string_view(digest)=="e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855");
}
