#pragma once
#include <cstddef>
#include <cstdint>
#include <optional>
#include <span>
#include <string>
#include <string_view>
#include <vector>

namespace cd::offline_memory {
// Offline image planning only: this API exposes no bus or programming driver.
enum class Technology {i2c_eeprom,spi_eeprom,microwire_eeprom,spi_nor};
Technology technology(std::string_view);
std::string_view technology_name(Technology);
struct Region {
    std::size_t start{},end{}; // exclusive
    bool valid()const noexcept{return start<end;}
    bool overlaps(Region r)const noexcept{return start<r.end&&r.start<end;}
    bool operator==(const Region&)const=default;
};
struct Geometry {
    std::string name;
    Technology type;
    std::size_t capacity{},page_size{};
    std::optional<std::size_t> erase_size;
    std::vector<Region> protected_regions;
    void validate()const;
};
struct Patch {
    std::size_t offset{};
    std::vector<std::uint8_t> data;
    Region region()const;
};
struct Operation {
    Region region;
    std::string method;
    std::size_t changed_bytes{};
    std::string original_sha256,proposed_sha256;
};
struct Plan {
    std::string chip,before_sha256,after_sha256;
    std::size_t changed_bytes{};
    std::vector<Operation> operations;
    std::vector<std::uint8_t> proposed_image;
    // Not a mutable authorization field. Every plan is read-only.
    static constexpr bool write_authorized=false;
};
Plan plan_patches(const Geometry&,std::span<const std::uint8_t>,std::span<const Patch>);
}
