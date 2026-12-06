#include "offline_memory.hpp"
#include "native_evidence_io.hpp"
#include <algorithm>
#include <limits>
#include <stdexcept>

namespace cd::offline_memory {
namespace {
void require(bool ok,const char* why){if(!ok)throw std::invalid_argument(why);}
std::string hash(std::span<const std::uint8_t> data){
    char digest[65]{};
    if(!cd::evidenceio::sha256(data,digest))throw std::runtime_error("Offline image SHA-256 failed");
    return digest;
}
bool protected_overlap(const Geometry& g,Region r){
    return std::any_of(g.protected_regions.begin(),g.protected_regions.end(),[&](Region p){return p.overlaps(r);});
}
}
Technology technology(std::string_view name){
    if(name=="i2c_eeprom")return Technology::i2c_eeprom;
    if(name=="spi_eeprom")return Technology::spi_eeprom;
    if(name=="microwire_eeprom")return Technology::microwire_eeprom;
    if(name=="spi_nor")return Technology::spi_nor;
    throw std::invalid_argument("Unsupported memory technology");
}
std::string_view technology_name(Technology type){
    switch(type){
        case Technology::i2c_eeprom:return "i2c_eeprom";
        case Technology::spi_eeprom:return "spi_eeprom";
        case Technology::microwire_eeprom:return "microwire_eeprom";
        case Technology::spi_nor:return "spi_nor";
    }
    throw std::invalid_argument("Unsupported memory technology");
}
void Geometry::validate()const{
    (void)technology_name(type);
    require(name.find_first_not_of(" \t\r\n\v\f")!=std::string::npos&&capacity&&page_size,
        "Invalid chip name/capacity/page size");
    require(page_size<=capacity&&capacity%page_size==0,"Chip capacity must consist of whole pages");
    if(type==Technology::spi_nor){
        require(erase_size&&*erase_size&&*erase_size%page_size==0&&capacity%*erase_size==0,
            "NOR erase sectors must be aligned");
    }else require(!erase_size,"Erase size only applies to NOR");
    for(std::size_t i=0;i<protected_regions.size();++i){
        const auto r=protected_regions[i];
        require(r.valid()&&r.end<=capacity,"Invalid protected region");
        for(std::size_t j=0;j<i;++j)require(!r.overlaps(protected_regions[j]),"Protected regions overlap");
    }
}
Region Patch::region()const{
    require(!data.empty()&&data.size()<=std::numeric_limits<std::size_t>::max()-offset,
        "Patch needs a valid offset and nonempty bytes");
    return {offset,offset+data.size()};
}
Plan plan_patches(const Geometry& g,std::span<const std::uint8_t> original,std::span<const Patch> patches){
    g.validate();
    require(original.size()==g.capacity,"Require a complete original offline image");
    require(!patches.empty(),"At least one patch is required");
    // Sort references rather than duplicate all input payloads. Validate all
    // ranges before producing any modified image.
    std::vector<const Patch*> ordered;
    ordered.reserve(patches.size());
    for(const auto& patch:patches){
        const auto r=patch.region();
        require(r.end<=g.capacity,"Patch exceeds chip bounds");
        require(!protected_overlap(g,r),"Patch touches protected memory");
        ordered.push_back(&patch);
    }
    std::sort(ordered.begin(),ordered.end(),[](auto a,auto b){return a->offset<b->offset;});
    for(std::size_t i=1;i<ordered.size();++i)
        require(!ordered[i-1]->region().overlaps(ordered[i]->region()),"Patches overlap");
    Plan plan;
    plan.chip=g.name;plan.before_sha256=hash(original);
    plan.proposed_image.assign(original.begin(),original.end());
    for(const auto* patch:ordered)
        std::copy(patch->data.begin(),patch->data.end(),plan.proposed_image.begin()+static_cast<std::ptrdiff_t>(patch->offset));
    const auto proposed=std::span<const std::uint8_t>(plan.proposed_image);
    const auto unit=g.type==Technology::spi_nor?*g.erase_size:g.page_size;
    const auto method=g.type==Technology::spi_nor?"sector-read-erase-rewrite":"page-update";
    // Scan complete aligned units, avoiding one allocation per changed byte.
    // A changed physical unit may never overlap a protected neighboring byte.
    for(std::size_t start=0;start<g.capacity;start+=unit){
        const Region region{start,start+unit};
        const auto before=original.subspan(start,unit),after=proposed.subspan(start,unit);
        std::size_t changed=0;
        for(std::size_t i=0;i<unit;++i)if(before[i]!=after[i])++changed;
        if(!changed)continue;
        require(!protected_overlap(g,region),"Physical unit overlaps a protected neighbor");
        plan.changed_bytes+=changed;
        plan.operations.push_back({region,method,changed,hash(before),hash(after)});
    }
    plan.after_sha256=hash(proposed);
    return plan;
}
}
