#include "offline_memory.hpp"
#include <cassert>
#include <limits>
#include <stdexcept>
using namespace cd::offline_memory;
namespace {
template<class F> void rejects(F operation){
    bool denied=false;try{operation();}catch(const std::invalid_argument&){denied=true;}assert(denied);
}
const Geometry eeprom{"24LC32",Technology::i2c_eeprom,128,16,{},{}};
const Geometry nor{"test-NOR",Technology::spi_nor,128,8,32,{}};
const std::vector<std::uint8_t> image(128,0xaa);
Plan plan(const Geometry& g,std::initializer_list<Patch> patches){
    return plan_patches(g,image,{patches.begin(),patches.size()});
}
void geometry(){
    for(const auto name:{"i2c_eeprom","spi_eeprom","microwire_eeprom","spi_nor"})
        assert(technology_name(technology(name))==name);
    rejects([]{(void)technology("unknown");});
    for(auto g:{Geometry{"",Technology::i2c_eeprom,128,16,{},{}},
        Geometry{"chip",Technology::i2c_eeprom,0,16,{},{}},
        Geometry{"chip",Technology::i2c_eeprom,128,0,{},{}},
        Geometry{"chip",Technology::i2c_eeprom,128,17,{},{}},
        Geometry{"chip",Technology::i2c_eeprom,128,16,32,{}},
        Geometry{"chip",Technology::spi_nor,128,8,20,{}},
        Geometry{"chip",Technology::spi_nor,128,8,{},{}},
        Geometry{"chip",Technology::spi_nor,128,8,0,{}},
        Geometry{"chip",Technology::i2c_eeprom,128,16,{},{{1,9},{8,12}}},
        Geometry{"chip",Technology::i2c_eeprom,128,16,{},{{9,8}}},
        Geometry{"chip",Technology::i2c_eeprom,128,16,{},{{127,129}}}})
        rejects([&]{g.validate();});
}
void planned(){
    auto p=plan(eeprom,{{4,{0xbb}}});
    assert(p.changed_bytes==1&&p.operations.size()==1&&!p.write_authorized);
    assert((p.operations[0].region==Region{0,16}));
    assert(p.operations[0].method=="page-update");
    assert(p.proposed_image[4]==0xbb&&p.proposed_image[5]==0xaa&&p.proposed_image[127]==0xaa);
    assert(p.before_sha256.size()==64&&p.after_sha256.size()==64&&p.before_sha256!=p.after_sha256);
    assert(p.operations[0].original_sha256!=p.operations[0].proposed_sha256);
    p=plan(eeprom,{{15,{0}},{0,{0}}});
    assert(p.operations.size()==1&&p.changed_bytes==2&&p.operations[0].changed_bytes==2);
    p=plan(eeprom,{{15,{0,0}}});
    assert(p.operations.size()==2&&p.operations[0].changed_bytes==1&&p.operations[1].changed_bytes==1);
    p=plan(eeprom,{{7,{0xaa}}});
    assert(p.operations.empty()&&p.changed_bytes==0&&p.before_sha256==p.after_sha256);
    p=plan(nor,{{5,{0}}});
    assert((p.operations[0].region==Region{0,32}));
    assert(p.operations[0].method=="sector-read-erase-rewrite"&&p.proposed_image[6]==0xaa);
    p=plan(nor,{{31,{0,0}}});
    assert(p.operations.size()==2&&p.changed_bytes==2);
    assert((p.operations[1].region==Region{32,64}));
    assert(p.proposed_image[30]==0xaa&&p.proposed_image[33]==0xaa);
    for(const auto type:{Technology::spi_eeprom,Technology::microwire_eeprom}){
        auto g=eeprom;g.type=type;p=plan(g,{{127,{0}}});
        assert(p.operations.size()==1&&p.operations[0].method=="page-update");
    }
}
void boundaries(){
    auto locked=eeprom;locked.protected_regions={{8,9}};
    rejects([&]{(void)plan(locked,{{8,{0}}});});
    rejects([&]{(void)plan(locked,{{1,{0}}});});
    rejects([&]{(void)plan(locked,{{8,{0xaa}}});});
    auto p=plan(locked,{{1,{0xaa}}});assert(p.operations.empty());
    locked=nor;locked.protected_regions={{20,22}};
    rejects([&]{(void)plan(locked,{{1,{0}}});});
    rejects([]{(void)plan(eeprom,{{127,{0,0x11}}});});
    rejects([]{(void)plan(eeprom,{{3,{0,1}},{4,{2}}});});
    rejects([]{(void)plan(eeprom,{{0,{}}});});
    rejects([]{(void)plan(eeprom,{});});
    rejects([]{(void)plan(eeprom,{{std::numeric_limits<std::size_t>::max(),{0}}});});
    const Patch patch{0,{1}};
    rejects([&]{(void)plan_patches(eeprom,std::span<const std::uint8_t>(image).first(1),{&patch,1});});
    assert(image[0]==0xaa);
}
}
int main(){geometry();planned();boundaries();}
