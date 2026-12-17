#include "flexfuel_cross_os.hpp"
#include <cassert>
#include <vector>

int main() {
    using namespace cd::flexfuel_cross_os;
    std::vector<unsigned char> a(size), b(size);
    const auto put=[](auto& data,int offset,std::string_view text){
        std::copy(text.begin(),text.end(),data.begin()+offset);
    };
    put(a,0x20010,"12639121");put(a,0x24010,"12649183");put(a,0x27810,"12645286");
    put(a,0x28010,"12655337");put(a,0x38010,"12650588");put(a,0xCB010,"12648907");
    put(b,0x28010,"12655334");put(b,0x38010,"12656648");put(b,0xCB010,"12655008");
    for(int i=1;i<=64;++i){
        a[0x48310-i]=static_cast<unsigned char>(i+1);
        a[0x48310+26+i-1]=static_cast<unsigned char>(i+101);
    }
    std::copy_n(a.begin()+0x48310-64,154,b.begin()+0x49000-64);
    const auto r=compare(Bytes(b).subspan(missing_prefix),a);
    assert(r&&!r->reference_first&&r->os==12655008);
    const auto& engine=r->windows[0];
    assert(engine.fields.size()==6&&engine.offset==0x49000-missing_prefix&&engine.equal==26);
    assert((engine.counts==std::array<int,3>{1,1,1}));
    int total=0;for(const auto& f:engine.fields)total+=f.equal_bytes;
    assert(total==14&&!r->windows[1].offset);
    assert(json(*r).find("\"matchedFieldCount\":6")!=std::string::npos);
    assert(json(*r).find("\"executionAuthorized\":false")!=std::string::npos);
    b[0x49000]=1;
    const auto changed=compare(a,b);
    assert(changed&&changed->windows[0].equal==25);
    std::copy_n(a.begin()+0x48310-64,154,b.begin()+0x4A000-64);
    const auto ambiguous=compare(a,b);
    assert((ambiguous&&ambiguous->windows[0].counts==std::array<int,3>{2,2,2}));
    assert(ambiguous->windows[0].fields.empty());
    put(b,0x28010,"12655333");
    assert(!compare(a,b));
    assert(!compare(a,a));
    assert(!compare(Bytes(a).first(100),b));
    return 0;
}
