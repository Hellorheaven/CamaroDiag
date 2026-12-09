#include "j1979_multi.hpp"
#include <array>
#include <algorithm>
#include <iomanip>

namespace cd::j1979 {
namespace {
struct Field {
    std::string_view name,unit;
    unsigned offset,width;
    int multiplier,divisor,bias,bit;
    bool signed_value;
    std::int64_t unavailable;
};
struct Definition {
    unsigned pid,width,support_mask;
    std::span<const Field> fields;
};
// Port of the repository's existing selected definitions, not an assertion
// of complete J1979DA coverage. Names, field widths and scale constants are
// kept in one immutable C++ table. No Python runtime or generated build step.
constexpr Field fields_14[]{
    {"o2-sensor-1-voltage", "V", 0, 1, 1, 200, 0, -1, false, -1},
    {"o2-sensor-1-short-term-trim", "%", 1, 1, 100, 128, -100, -1, false, 255}
};
constexpr Field fields_15[]{
    {"o2-sensor-2-voltage", "V", 0, 1, 1, 200, 0, -1, false, -1},
    {"o2-sensor-2-short-term-trim", "%", 1, 1, 100, 128, -100, -1, false, 255}
};
constexpr Field fields_16[]{
    {"o2-sensor-3-voltage", "V", 0, 1, 1, 200, 0, -1, false, -1},
    {"o2-sensor-3-short-term-trim", "%", 1, 1, 100, 128, -100, -1, false, 255}
};
constexpr Field fields_17[]{
    {"o2-sensor-4-voltage", "V", 0, 1, 1, 200, 0, -1, false, -1},
    {"o2-sensor-4-short-term-trim", "%", 1, 1, 100, 128, -100, -1, false, 255}
};
constexpr Field fields_18[]{
    {"o2-sensor-5-voltage", "V", 0, 1, 1, 200, 0, -1, false, -1},
    {"o2-sensor-5-short-term-trim", "%", 1, 1, 100, 128, -100, -1, false, 255}
};
constexpr Field fields_19[]{
    {"o2-sensor-6-voltage", "V", 0, 1, 1, 200, 0, -1, false, -1},
    {"o2-sensor-6-short-term-trim", "%", 1, 1, 100, 128, -100, -1, false, 255}
};
constexpr Field fields_1A[]{
    {"o2-sensor-7-voltage", "V", 0, 1, 1, 200, 0, -1, false, -1},
    {"o2-sensor-7-short-term-trim", "%", 1, 1, 100, 128, -100, -1, false, 255}
};
constexpr Field fields_1B[]{
    {"o2-sensor-8-voltage", "V", 0, 1, 1, 200, 0, -1, false, -1},
    {"o2-sensor-8-short-term-trim", "%", 1, 1, 100, 128, -100, -1, false, 255}
};
constexpr Field fields_24[]{
    {"wideband-o2-sensor-1-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, -1},
    {"wideband-o2-sensor-1-voltage", "V", 2, 2, 1, 8192, 0, -1, false, -1}
};
constexpr Field fields_25[]{
    {"wideband-o2-sensor-2-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, -1},
    {"wideband-o2-sensor-2-voltage", "V", 2, 2, 1, 8192, 0, -1, false, -1}
};
constexpr Field fields_26[]{
    {"wideband-o2-sensor-3-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, -1},
    {"wideband-o2-sensor-3-voltage", "V", 2, 2, 1, 8192, 0, -1, false, -1}
};
constexpr Field fields_27[]{
    {"wideband-o2-sensor-4-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, -1},
    {"wideband-o2-sensor-4-voltage", "V", 2, 2, 1, 8192, 0, -1, false, -1}
};
constexpr Field fields_28[]{
    {"wideband-o2-sensor-5-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, -1},
    {"wideband-o2-sensor-5-voltage", "V", 2, 2, 1, 8192, 0, -1, false, -1}
};
constexpr Field fields_29[]{
    {"wideband-o2-sensor-6-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, -1},
    {"wideband-o2-sensor-6-voltage", "V", 2, 2, 1, 8192, 0, -1, false, -1}
};
constexpr Field fields_2A[]{
    {"wideband-o2-sensor-7-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, -1},
    {"wideband-o2-sensor-7-voltage", "V", 2, 2, 1, 8192, 0, -1, false, -1}
};
constexpr Field fields_2B[]{
    {"wideband-o2-sensor-8-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, -1},
    {"wideband-o2-sensor-8-voltage", "V", 2, 2, 1, 8192, 0, -1, false, -1}
};
constexpr Field fields_34[]{
    {"wideband-o2-sensor-1-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, -1},
    {"wideband-o2-sensor-1-current", "mA", 2, 2, 1, 256, -128, -1, false, -1}
};
constexpr Field fields_35[]{
    {"wideband-o2-sensor-2-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, -1},
    {"wideband-o2-sensor-2-current", "mA", 2, 2, 1, 256, -128, -1, false, -1}
};
constexpr Field fields_36[]{
    {"wideband-o2-sensor-3-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, -1},
    {"wideband-o2-sensor-3-current", "mA", 2, 2, 1, 256, -128, -1, false, -1}
};
constexpr Field fields_37[]{
    {"wideband-o2-sensor-4-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, -1},
    {"wideband-o2-sensor-4-current", "mA", 2, 2, 1, 256, -128, -1, false, -1}
};
constexpr Field fields_38[]{
    {"wideband-o2-sensor-5-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, -1},
    {"wideband-o2-sensor-5-current", "mA", 2, 2, 1, 256, -128, -1, false, -1}
};
constexpr Field fields_39[]{
    {"wideband-o2-sensor-6-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, -1},
    {"wideband-o2-sensor-6-current", "mA", 2, 2, 1, 256, -128, -1, false, -1}
};
constexpr Field fields_3A[]{
    {"wideband-o2-sensor-7-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, -1},
    {"wideband-o2-sensor-7-current", "mA", 2, 2, 1, 256, -128, -1, false, -1}
};
constexpr Field fields_3B[]{
    {"wideband-o2-sensor-8-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, -1},
    {"wideband-o2-sensor-8-current", "mA", 2, 2, 1, 256, -128, -1, false, -1}
};
constexpr Field fields_64[]{
    {"engine-torque-idle", "%", 0, 1, 1, 1, -125, -1, false, -1},
    {"engine-torque-point-2", "%", 1, 1, 1, 1, -125, -1, false, -1},
    {"engine-torque-point-3", "%", 2, 1, 1, 1, -125, -1, false, -1},
    {"engine-torque-point-4", "%", 3, 1, 1, 1, -125, -1, false, -1},
    {"engine-torque-point-5", "%", 4, 1, 1, 1, -125, -1, false, -1}
};
constexpr Field fields_66[]{
    {"maf-a", "g/s", 1, 2, 1, 32, 0, 0, false, -1},
    {"maf-b", "g/s", 3, 2, 1, 32, 0, 1, false, -1}
};
constexpr Field fields_67[]{
    {"coolant-1", "degC", 1, 1, 1, 1, -40, 0, false, -1},
    {"coolant-2", "degC", 2, 1, 1, 1, -40, 1, false, -1}
};
constexpr Field fields_68[]{
    {"intake-temperature-bank-1-sensor-1", "degC", 1, 1, 1, 1, -40, 0, false, -1},
    {"intake-temperature-bank-1-sensor-2", "degC", 2, 1, 1, 1, -40, 1, false, -1},
    {"intake-temperature-bank-1-sensor-3", "degC", 3, 1, 1, 1, -40, 2, false, -1},
    {"intake-temperature-bank-2-sensor-1", "degC", 4, 1, 1, 1, -40, 3, false, -1},
    {"intake-temperature-bank-2-sensor-2", "degC", 5, 1, 1, 1, -40, 4, false, -1},
    {"intake-temperature-bank-2-sensor-3", "degC", 6, 1, 1, 1, -40, 5, false, -1}
};
constexpr Field fields_69[]{
    {"egr-a-command", "%", 1, 1, 100, 255, 0, 0, false, -1},
    {"egr-a-actual", "%", 2, 1, 100, 255, 0, 1, false, -1},
    {"egr-a-error", "%", 3, 1, 100, 128, -100, 2, false, -1},
    {"egr-b-command", "%", 4, 1, 100, 255, 0, 3, false, -1},
    {"egr-b-actual", "%", 5, 1, 100, 255, 0, 4, false, -1},
    {"egr-b-error", "%", 6, 1, 100, 128, -100, 5, false, -1}
};
constexpr Field fields_6A[]{
    {"diesel-intake-a-command", "%", 1, 1, 100, 255, 0, 0, false, -1},
    {"diesel-intake-a-actual", "%", 2, 1, 100, 255, 0, 1, false, -1},
    {"diesel-intake-b-command", "%", 3, 1, 100, 255, 0, 2, false, -1},
    {"diesel-intake-b-actual", "%", 4, 1, 100, 255, 0, 3, false, -1}
};
constexpr Field fields_6C[]{
    {"throttle-a-command", "%", 1, 1, 100, 255, 0, 0, false, -1},
    {"throttle-a-actual", "%", 2, 1, 100, 255, 0, 1, false, -1},
    {"throttle-b-command", "%", 3, 1, 100, 255, 0, 2, false, -1},
    {"throttle-b-actual", "%", 4, 1, 100, 255, 0, 3, false, -1}
};
constexpr Field fields_6D[]{
    {"fuel-rail-a-command", "kPa", 1, 2, 10, 1, 0, 0, false, -1},
    {"fuel-rail-a-pressure", "kPa", 3, 2, 10, 1, 0, 1, false, -1},
    {"fuel-rail-a-temperature", "degC", 5, 1, 1, 1, -40, 2, false, -1},
    {"fuel-rail-b-command", "kPa", 6, 2, 10, 1, 0, 3, false, -1},
    {"fuel-rail-b-pressure", "kPa", 8, 2, 10, 1, 0, 4, false, -1},
    {"fuel-rail-b-temperature", "degC", 10, 1, 1, 1, -40, 5, false, -1}
};
constexpr Field fields_6E[]{
    {"injection-pressure-a-command", "kPa", 1, 2, 10, 1, 0, 0, false, -1},
    {"injection-pressure-a-actual", "kPa", 3, 2, 10, 1, 0, 1, false, -1},
    {"injection-pressure-b-command", "kPa", 5, 2, 10, 1, 0, 2, false, -1},
    {"injection-pressure-b-actual", "kPa", 7, 2, 10, 1, 0, 3, false, -1}
};
constexpr Field fields_70[]{
    {"boost-a-command", "kPa", 1, 2, 1, 32, 0, 0, false, -1},
    {"boost-a-actual", "kPa", 3, 2, 1, 32, 0, 1, false, -1},
    {"boost-b-command", "kPa", 5, 2, 1, 32, 0, 3, false, -1},
    {"boost-b-actual", "kPa", 7, 2, 1, 32, 0, 4, false, -1}
};
constexpr Field fields_71[]{
    {"vgt-a-command", "%", 1, 1, 100, 255, 0, 0, false, -1},
    {"vgt-a-actual", "%", 2, 1, 100, 255, 0, 1, false, -1},
    {"vgt-b-command", "%", 3, 1, 100, 255, 0, 3, false, -1},
    {"vgt-b-actual", "%", 4, 1, 100, 255, 0, 4, false, -1}
};
constexpr Field fields_72[]{
    {"wastegate-a-command", "%", 1, 1, 100, 255, 0, 0, false, -1},
    {"wastegate-a-actual", "%", 2, 1, 100, 255, 0, 1, false, -1},
    {"wastegate-b-command", "%", 3, 1, 100, 255, 0, 2, false, -1},
    {"wastegate-b-actual", "%", 4, 1, 100, 255, 0, 3, false, -1}
};
constexpr Field fields_73[]{
    {"exhaust-pressure-bank-1", "kPa", 1, 2, 1, 100, 0, 0, false, -1},
    {"exhaust-pressure-bank-2", "kPa", 3, 2, 1, 100, 0, 1, false, -1}
};
constexpr Field fields_74[]{
    {"turbo-a-rpm", "rpm", 1, 2, 10, 1, 0, 0, false, -1},
    {"turbo-b-rpm", "rpm", 3, 2, 10, 1, 0, 1, false, -1}
};
constexpr Field fields_75[]{
    {"turbo-a-compressor-inlet", "degC", 1, 1, 1, 1, -40, 0, false, -1},
    {"turbo-a-compressor-outlet", "degC", 2, 1, 1, 1, -40, 1, false, -1},
    {"turbo-a-turbine-inlet", "degC", 3, 2, 1, 10, -40, 2, false, -1},
    {"turbo-a-turbine-outlet", "degC", 5, 2, 1, 10, -40, 3, false, -1}
};
constexpr Field fields_76[]{
    {"turbo-b-compressor-inlet", "degC", 1, 1, 1, 1, -40, 0, false, -1},
    {"turbo-b-compressor-outlet", "degC", 2, 1, 1, 1, -40, 1, false, -1},
    {"turbo-b-turbine-inlet", "degC", 3, 2, 1, 10, -40, 2, false, -1},
    {"turbo-b-turbine-outlet", "degC", 5, 2, 1, 10, -40, 3, false, -1}
};
constexpr Field fields_77[]{
    {"charge-air-temperature-bank-1-sensor-1", "degC", 1, 1, 1, 1, -40, 0, false, -1},
    {"charge-air-temperature-bank-1-sensor-2", "degC", 2, 1, 1, 1, -40, 1, false, -1},
    {"charge-air-temperature-bank-2-sensor-1", "degC", 3, 1, 1, 1, -40, 2, false, -1},
    {"charge-air-temperature-bank-2-sensor-2", "degC", 4, 1, 1, 1, -40, 3, false, -1}
};
constexpr Field fields_78[]{
    {"egt-bank-1-sensor-1", "degC", 1, 2, 1, 10, -40, 0, false, -1},
    {"egt-bank-1-sensor-2", "degC", 3, 2, 1, 10, -40, 1, false, -1},
    {"egt-bank-1-sensor-3", "degC", 5, 2, 1, 10, -40, 2, false, -1},
    {"egt-bank-1-sensor-4", "degC", 7, 2, 1, 10, -40, 3, false, -1}
};
constexpr Field fields_79[]{
    {"egt-bank-2-sensor-1", "degC", 1, 2, 1, 10, -40, 0, false, -1},
    {"egt-bank-2-sensor-2", "degC", 3, 2, 1, 10, -40, 1, false, -1},
    {"egt-bank-2-sensor-3", "degC", 5, 2, 1, 10, -40, 2, false, -1},
    {"egt-bank-2-sensor-4", "degC", 7, 2, 1, 10, -40, 3, false, -1}
};
constexpr Field fields_7A[]{
    {"dpf-bank-1-delta", "kPa", 1, 2, 1, 100, 0, 0, true, -1},
    {"dpf-bank-1-inlet", "kPa", 3, 2, 1, 100, 0, 1, false, -1},
    {"dpf-bank-1-outlet", "kPa", 5, 2, 1, 100, 0, 2, false, -1}
};
constexpr Field fields_7B[]{
    {"dpf-bank-2-delta", "kPa", 1, 2, 1, 100, 0, 0, true, -1},
    {"dpf-bank-2-inlet", "kPa", 3, 2, 1, 100, 0, 1, false, -1},
    {"dpf-bank-2-outlet", "kPa", 5, 2, 1, 100, 0, 2, false, -1}
};
constexpr Field fields_7C[]{
    {"dpf-bank-1-inlet-temperature", "degC", 1, 2, 1, 10, -40, 0, false, -1},
    {"dpf-bank-1-outlet-temperature", "degC", 3, 2, 1, 10, -40, 1, false, -1},
    {"dpf-bank-2-inlet-temperature", "degC", 5, 2, 1, 10, -40, 2, false, -1},
    {"dpf-bank-2-outlet-temperature", "degC", 7, 2, 1, 10, -40, 3, false, -1}
};
constexpr Field fields_7F[]{
    {"engine-total-runtime", "s", 1, 4, 1, 1, 0, 0, false, -1},
    {"engine-idle-runtime", "s", 5, 4, 1, 1, 0, 1, false, -1},
    {"engine-pto-runtime", "s", 9, 4, 1, 1, 0, 2, false, -1}
};
constexpr Field fields_98[]{
    {"egt-bank-1-sensor-5", "degC", 1, 2, 1, 10, -40, 0, false, -1},
    {"egt-bank-1-sensor-6", "degC", 3, 2, 1, 10, -40, 1, false, -1},
    {"egt-bank-1-sensor-7", "degC", 5, 2, 1, 10, -40, 2, false, -1},
    {"egt-bank-1-sensor-8", "degC", 7, 2, 1, 10, -40, 3, false, -1}
};
constexpr Field fields_99[]{
    {"egt-bank-2-sensor-5", "degC", 1, 2, 1, 10, -40, 0, false, -1},
    {"egt-bank-2-sensor-6", "degC", 3, 2, 1, 10, -40, 1, false, -1},
    {"egt-bank-2-sensor-7", "degC", 5, 2, 1, 10, -40, 2, false, -1},
    {"egt-bank-2-sensor-8", "degC", 7, 2, 1, 10, -40, 3, false, -1}
};
constexpr Field fields_6B[]{
    {"egr-temperature-a", "degC", 1, 1, 1, 1, -40, 0, false, -1},
    {"egr-temperature-c", "degC", 2, 1, 1, 1, -40, 1, false, -1},
    {"egr-temperature-b", "degC", 3, 1, 1, 1, -40, 2, false, -1},
    {"egr-temperature-d", "degC", 4, 1, 1, 1, -40, 3, false, -1}
};
constexpr Field fields_6F[]{
    {"compressor-inlet-pressure-a", "kPa", 1, 1, 1, 1, 0, 0, false, -1},
    {"compressor-inlet-pressure-b", "kPa", 2, 1, 1, 1, 0, 1, false, -1}
};
constexpr Field fields_81[]{
    {"aecd-1-timer-1", "s", 1, 4, 1, 1, 0, 0, false, -1},
    {"aecd-1-timer-2", "s", 5, 4, 1, 1, 0, 0, false, -1},
    {"aecd-2-timer-1", "s", 9, 4, 1, 1, 0, 1, false, -1},
    {"aecd-2-timer-2", "s", 13, 4, 1, 1, 0, 1, false, -1},
    {"aecd-3-timer-1", "s", 17, 4, 1, 1, 0, 2, false, -1},
    {"aecd-3-timer-2", "s", 21, 4, 1, 1, 0, 2, false, -1},
    {"aecd-4-timer-1", "s", 25, 4, 1, 1, 0, 3, false, -1},
    {"aecd-4-timer-2", "s", 29, 4, 1, 1, 0, 3, false, -1},
    {"aecd-5-timer-1", "s", 33, 4, 1, 1, 0, 4, false, -1},
    {"aecd-5-timer-2", "s", 37, 4, 1, 1, 0, 4, false, -1}
};
constexpr Field fields_82[]{
    {"aecd-6-timer-1", "s", 1, 4, 1, 1, 0, 0, false, -1},
    {"aecd-6-timer-2", "s", 5, 4, 1, 1, 0, 0, false, -1},
    {"aecd-7-timer-1", "s", 9, 4, 1, 1, 0, 1, false, -1},
    {"aecd-7-timer-2", "s", 13, 4, 1, 1, 0, 1, false, -1},
    {"aecd-8-timer-1", "s", 17, 4, 1, 1, 0, 2, false, -1},
    {"aecd-8-timer-2", "s", 21, 4, 1, 1, 0, 2, false, -1},
    {"aecd-9-timer-1", "s", 25, 4, 1, 1, 0, 3, false, -1},
    {"aecd-9-timer-2", "s", 29, 4, 1, 1, 0, 3, false, -1},
    {"aecd-10-timer-1", "s", 33, 4, 1, 1, 0, 4, false, -1},
    {"aecd-10-timer-2", "s", 37, 4, 1, 1, 0, 4, false, -1}
};
constexpr Field fields_83[]{
    {"nox-bank-1-sensor-1", "ppm", 1, 2, 1, 1, 0, 0, false, -1},
    {"nox-bank-1-sensor-2", "ppm", 3, 2, 1, 1, 0, 1, false, -1},
    {"nox-bank-2-sensor-1", "ppm", 5, 2, 1, 1, 0, 2, false, -1},
    {"nox-bank-2-sensor-2", "ppm", 7, 2, 1, 1, 0, 3, false, -1}
};
constexpr Field fields_84[]{
    {"intake-manifold-surface-temperature", "degC", 0, 1, 1, 1, -40, -1, false, -1}
};
constexpr Field fields_85[]{
    {"reagent-consumption", "L/h", 1, 2, 1, 200, 0, 0, false, -1},
    {"reagent-demand", "L/h", 3, 2, 1, 200, 0, 1, false, -1},
    {"reagent-level", "%", 5, 1, 100, 255, 0, 2, false, -1},
    {"nox-warning-runtime", "s", 6, 4, 1, 1, 0, 3, false, -1}
};
// J1979DA_201110 B113.
constexpr Field fields_86[]{
    {"pm-mass-concentration-bank-1-sensor-1", "mg/m3", 1, 2, 1, 80, 0, 0, false, -1},
    {"pm-mass-concentration-bank-2-sensor-1", "mg/m3", 3, 2, 1, 80, 0, 1, false, -1}
};
constexpr Field fields_87[]{
    {"manifold-pressure-a", "kPa", 1, 2, 1, 32, 0, 0, false, -1},
    {"manifold-pressure-b", "kPa", 3, 2, 1, 32, 0, 1, false, -1}
};
// J1979DA_201110 B115; rolling SCR history, not vehicle odometer.
constexpr Field fields_88[]{
    {"scr-current-active-distance", "km", 3, 2, 1, 1, 0, -1, false, -1},
    {"scr-current-total-distance", "km", 5, 2, 1, 1, 0, -1, false, -1},
    {"scr-history-2-active-distance", "km", 7, 2, 1, 1, 0, -1, false, -1},
    {"scr-history-3-active-distance", "km", 9, 2, 1, 1, 0, -1, false, -1},
    {"scr-history-4-active-distance", "km", 11, 2, 1, 1, 0, -1, false, -1},
};
constexpr Field fields_89[]{
    {"aecd-11-timer-1", "s", 1, 4, 1, 1, 0, 0, false, -1},
    {"aecd-11-timer-2", "s", 5, 4, 1, 1, 0, 0, false, -1},
    {"aecd-12-timer-1", "s", 9, 4, 1, 1, 0, 1, false, -1},
    {"aecd-12-timer-2", "s", 13, 4, 1, 1, 0, 1, false, -1},
    {"aecd-13-timer-1", "s", 17, 4, 1, 1, 0, 2, false, -1},
    {"aecd-13-timer-2", "s", 21, 4, 1, 1, 0, 2, false, -1},
    {"aecd-14-timer-1", "s", 25, 4, 1, 1, 0, 3, false, -1},
    {"aecd-14-timer-2", "s", 29, 4, 1, 1, 0, 3, false, -1},
    {"aecd-15-timer-1", "s", 33, 4, 1, 1, 0, 4, false, -1},
    {"aecd-15-timer-2", "s", 37, 4, 1, 1, 0, 4, false, -1}
};
constexpr Field fields_8A[]{
    {"aecd-16-timer-1", "s", 1, 4, 1, 1, 0, 0, false, -1},
    {"aecd-16-timer-2", "s", 5, 4, 1, 1, 0, 0, false, -1},
    {"aecd-17-timer-1", "s", 9, 4, 1, 1, 0, 1, false, -1},
    {"aecd-17-timer-2", "s", 13, 4, 1, 1, 0, 1, false, -1},
    {"aecd-18-timer-1", "s", 17, 4, 1, 1, 0, 2, false, -1},
    {"aecd-18-timer-2", "s", 21, 4, 1, 1, 0, 2, false, -1},
    {"aecd-19-timer-1", "s", 25, 4, 1, 1, 0, 3, false, -1},
    {"aecd-19-timer-2", "s", 29, 4, 1, 1, 0, 3, false, -1},
    {"aecd-20-timer-1", "s", 33, 4, 1, 1, 0, 4, false, -1},
    {"aecd-20-timer-2", "s", 37, 4, 1, 1, 0, 4, false, -1}
};
constexpr Field fields_8B[]{
    {"dpf-regeneration-trigger", "%", 2, 1, 100, 255, 0, 4, false, -1},
    {"dpf-regeneration-interval", "min", 3, 2, 1, 1, 0, 5, false, -1},
    {"dpf-regeneration-distance", "km", 5, 2, 1, 1, 0, 6, false, -1}
};
constexpr Field fields_8C[]{
    {"oxygen-concentration-bank-1-sensor-1", "%", 1, 2, 1526, 1000000, 0, 0, false, -1},
    {"oxygen-concentration-bank-1-sensor-2", "%", 3, 2, 1526, 1000000, 0, 1, false, -1},
    {"oxygen-concentration-bank-2-sensor-1", "%", 5, 2, 1526, 1000000, 0, 2, false, -1},
    {"oxygen-concentration-bank-2-sensor-2", "%", 7, 2, 1526, 1000000, 0, 3, false, -1},
    {"oxygen-lambda-bank-1-sensor-1", "ratio", 9, 2, 122, 1000000, 0, 4, false, -1},
    {"oxygen-lambda-bank-1-sensor-2", "ratio", 11, 2, 122, 1000000, 0, 5, false, -1},
    {"oxygen-lambda-bank-2-sensor-1", "ratio", 13, 2, 122, 1000000, 0, 6, false, -1},
    {"oxygen-lambda-bank-2-sensor-2", "ratio", 15, 2, 122, 1000000, 0, 7, false, -1}
};
constexpr Field fields_8D[]{
    {"absolute-throttle-g", "%", 0, 1, 100, 255, 0, -1, false, -1}
};
constexpr Field fields_8E[]{
    {"engine-friction-torque", "%", 0, 1, 1, 1, -125, -1, false, -1}
};
constexpr Field fields_8F[]{
    {"pm-sensor-bank-1-output", "%", 2, 2, 1, 100, 0, 1, true, -1},
    {"pm-sensor-bank-2-output", "%", 5, 2, 1, 100, 0, 3, true, -1}
};
constexpr Field fields_90[]{
    {"wwh-vehicle-continuous-mi-hours", "h", 1, 2, 1, 1, 0, -1, false, -1},
};
constexpr Field fields_91[]{
    {"wwh-ecu-continuous-mi-hours", "h", 1, 2, 1, 1, 0, -1, false, -1},
    {"wwh-ecu-highest-b1-hours", "h", 3, 2, 1, 1, 0, -1, false, -1},
};
constexpr Field fields_93[]{
    {"cumulative-continuous-mi", "h", 1, 2, 1, 1, 0, 0, false, -1}
};
constexpr Field fields_94[]{
    {"reagent-quality-counter", "h", 2, 2, 1, 1, 0, 1, false, 65535},
    {"reagent-consumption-counter", "h", 4, 2, 1, 1, 0, 2, false, 65535},
    {"reagent-dosing-counter", "h", 6, 2, 1, 1, 0, 3, false, 65535},
    {"egr-valve-counter", "h", 8, 2, 1, 1, 0, 4, false, 65535},
    {"nox-monitoring-counter", "h", 10, 2, 1, 1, 0, 5, false, 65535}
};
constexpr Field fields_95[]{
    {"scr-catalyst-a-target-nh3-storage", "g/L", 1, 2, 1, 10000, 0, 0, false, -1},
    {"scr-catalyst-a-actual-nh3-storage", "g/L", 3, 2, 1, 10000, 0, 1, false, -1},
    {"scr-catalyst-b-target-nh3-storage", "g/L", 5, 2, 1, 10000, 0, 2, false, -1},
    {"scr-catalyst-b-actual-nh3-storage", "g/L", 7, 2, 1, 10000, 0, 3, false, -1},
};
constexpr Field fields_96[]{
    {"hydrocarbon-doser-flow-rate", "g/s", 1, 2, 1, 1200, 0, 0, false, -1},
    {"hydrocarbon-doser-injector-duty-cycle", "%", 3, 1, 100, 255, 0, 1, false, -1},
    {"aftertreatment-fuel-pressure", "kPa", 4, 2, 1, 10, 0, 2, false, -1},
};
constexpr Field fields_97[]{
    {"engine-out-nox-mass-emission-rate", "g/s", 1, 2, 1, 10000, 0, 0, false, -1},
    {"tailpipe-nox-mass-emission-rate", "g/s", 3, 2, 1, 10000, 0, 1, false, -1},
};
constexpr Field fields_9C[]{
    {"oxygen-concentration-bank-1-sensor-3", "%", 1, 2, 1526, 1000000, 0, 0, false, -1},
    {"oxygen-concentration-bank-1-sensor-4", "%", 3, 2, 1526, 1000000, 0, 1, false, -1},
    {"oxygen-concentration-bank-2-sensor-3", "%", 5, 2, 1526, 1000000, 0, 2, false, -1},
    {"oxygen-concentration-bank-2-sensor-4", "%", 7, 2, 1526, 1000000, 0, 3, false, -1},
    {"oxygen-lambda-bank-1-sensor-3", "ratio", 9, 2, 122, 1000000, 0, 4, false, -1},
    {"oxygen-lambda-bank-1-sensor-4", "ratio", 11, 2, 122, 1000000, 0, 5, false, -1},
    {"oxygen-lambda-bank-2-sensor-3", "ratio", 13, 2, 122, 1000000, 0, 6, false, -1},
    {"oxygen-lambda-bank-2-sensor-4", "ratio", 15, 2, 122, 1000000, 0, 7, false, -1}
};
constexpr Field fields_9D[]{
    {"engine-fuel-mass-rate", "g/s", 0, 2, 1, 50, 0, -1, false, -1},
    {"vehicle-fuel-mass-rate", "g/s", 2, 2, 1, 50, 0, -1, false, -1}
};
constexpr Field fields_9E[]{
    {"engine-exhaust-flow-rate", "kg/h", 0, 2, 1, 5, 0, -1, false, -1}
};
constexpr Field fields_9F[]{
    {"fuel-system-a-use-bank-1", "%", 1, 1, 100, 255, 0, 0, false, -1},
    {"fuel-system-b-use-bank-1", "%", 2, 1, 100, 255, 0, 1, false, -1},
    {"fuel-system-a-use-bank-2", "%", 3, 1, 100, 255, 0, 2, false, -1},
    {"fuel-system-b-use-bank-2", "%", 4, 1, 100, 255, 0, 3, false, -1},
    {"fuel-system-a-use-bank-3", "%", 5, 1, 100, 255, 0, 4, false, -1},
    {"fuel-system-b-use-bank-3", "%", 6, 1, 100, 255, 0, 5, false, -1},
    {"fuel-system-a-use-bank-4", "%", 7, 1, 100, 255, 0, 6, false, -1},
    {"fuel-system-b-use-bank-4", "%", 8, 1, 100, 255, 0, 7, false, -1}
};
constexpr Field fields_A2[]{
    {"cylinder-fuel-rate", "mg/stroke", 0, 2, 1, 32, 0, -1, false, -1}
};
constexpr Field fields_A4[]{
    {"transmission-actual-gear-encoded", "count", 1, 1, 1, 1, 0, 0, false, -1},
    {"transmission-actual-gear-ratio", "ratio", 2, 2, 1, 1000, 0, 1, false, -1}
};
constexpr Field fields_A5[]{
    {"commanded-def-dosing", "%", 1, 1, 1, 2, 0, 0, false, -1},
    {"def-used-current-driving-cycle", "L", 2, 2, 1, 2000, 0, 1, false, -1}
};
constexpr Field fields_9A[]{
    {"hybrid-ev-battery-system-voltage", "V", 2, 2, 1, 64, 0, 1, false, -1},
    {"hybrid-ev-battery-system-current", "A", 4, 2, 1, 10, 0, 2, true, -1}
};
constexpr Field fields_A1[]{
    {"corrected-nox-concentration-bank-1-sensor-1", "ppm", 1, 2, 1, 1, 0, 0, false, -1},
    {"corrected-nox-concentration-bank-1-sensor-2", "ppm", 3, 2, 1, 1, 0, 1, false, -1},
    {"corrected-nox-concentration-bank-2-sensor-1", "ppm", 5, 2, 1, 1, 0, 2, false, -1},
    {"corrected-nox-concentration-bank-2-sensor-2", "ppm", 7, 2, 1, 1, 0, 3, false, -1}
};
constexpr Field fields_A7[]{
    {"nox-concentration-bank-1-sensor-3", "ppm", 1, 2, 1, 1, 0, 0, false, -1},
    {"nox-concentration-bank-1-sensor-4", "ppm", 3, 2, 1, 1, 0, 1, false, -1},
    {"nox-concentration-bank-2-sensor-3", "ppm", 5, 2, 1, 1, 0, 2, false, -1},
    {"nox-concentration-bank-2-sensor-4", "ppm", 7, 2, 1, 1, 0, 3, false, -1}
};
constexpr Field fields_A8[]{
    {"corrected-nox-concentration-bank-1-sensor-3", "ppm", 1, 2, 1, 1, 0, 0, false, -1},
    {"corrected-nox-concentration-bank-1-sensor-4", "ppm", 3, 2, 1, 1, 0, 1, false, -1},
    {"corrected-nox-concentration-bank-2-sensor-3", "ppm", 5, 2, 1, 1, 0, 2, false, -1},
    {"corrected-nox-concentration-bank-2-sensor-4", "ppm", 7, 2, 1, 1, 0, 3, false, -1}
};
constexpr Field fields_9B[]{
    {"def-concentration", "%", 1, 1, 1, 4, 0, 1, false, -1},
    {"def-tank-temperature", "°C", 2, 1, 1, 1, -40, 2, false, -1},
    {"def-tank-level", "%", 3, 1, 100, 255, 0, 3, false, -1}
};
constexpr Field fields_A3[]{
    {"evap-vapor-pressure-a", "kPa", 1, 2, 1, 4000, 0, 0, true, -1},
    {"evap-vapor-pressure-a-wide", "kPa", 3, 2, 1, 500, 0, 1, true, -1},
    {"evap-vapor-pressure-b", "kPa", 5, 2, 1, 4000, 0, 2, true, -1},
    {"evap-vapor-pressure-b-wide", "kPa", 7, 2, 1, 500, 0, 3, true, -1}
};
constexpr Field fields_AA[]{
    {"vehicle-current-speed-limit", "km/h", 0, 1, 1, 1, 0, -1, false, -1}
};
constexpr Field fields_AB[]{
    {"alternative-fuel-rail-pressure", "kPa", 1, 2, 1, 32, 0, 0, false, -1},
    {"alternative-fuel-rail-temperature", "°C", 3, 1, 1, 1, -40, 1, false, -1},
    {"alternative-fuel-tank-pressure", "kPa", 4, 2, 1, 8, 0, 2, false, -1},
    {"alternative-fuel-tank-pressure-wide", "kPa", 6, 2, 1, 1, 0, 3, false, -1},
    {"alternative-fuel-tank-temperature", "°C", 8, 1, 2, 1, -256, 4, false, -1}
};
constexpr Field fields_AC[]{
    {"def-doser-a-maximum-rate", "kg/h", 2, 2, 3, 10000, 0, 1, false, -1}
};
constexpr Field fields_AF[]{
    {"commanded-fresh-air-flow", "kg/h", 0, 2, 1, 20, 0, -1, false, -1}
};
constexpr Field fields_B0[]{
    {"egr-mass-flow-a", "kg/h", 1, 2, 1, 20, 0, 0, false, -1},
    {"egr-mass-flow-b", "kg/h", 3, 2, 1, 20, 0, 1, false, -1}
};
constexpr Field fields_B2[]{
    {"traction-battery-state-of-health", "%", 0, 1, 100, 255, 0, -1, false, -1}
};
constexpr Field fields_B4[]{
    {"hv-battery-temperature", "°C", 1, 1, 1, 1, -40, -1, false, -1},
    {"hv-battery-pack-a-temperature", "°C", 2, 1, 1, 1, -40, 0, false, -1},
    {"hv-battery-pack-b-temperature", "°C", 3, 1, 1, 1, -40, 1, false, -1},
    {"hv-battery-pack-c-temperature", "°C", 4, 1, 1, 1, -40, 2, false, -1},
    {"hv-battery-pack-d-temperature", "°C", 5, 1, 1, 1, -40, 3, false, -1},
    {"hv-battery-pack-e-temperature", "°C", 6, 1, 1, 1, -40, 4, false, -1},
    {"hv-battery-pack-f-temperature", "°C", 7, 1, 1, 1, -40, 5, false, -1},
    {"hv-battery-pack-g-temperature", "°C", 8, 1, 1, 1, -40, 6, false, -1},
    {"hv-battery-pack-h-temperature", "°C", 9, 1, 1, 1, -40, 7, false, -1}
};
constexpr Field fields_B5[]{
    {"hv-battery-current", "A", 1, 2, 1, 20, -1600, -1, false, -1},
    {"hv-battery-pack-a-current", "A", 3, 2, 1, 20, -1600, 0, false, -1},
    {"hv-battery-pack-b-current", "A", 5, 2, 1, 20, -1600, 1, false, -1},
    {"hv-battery-pack-c-current", "A", 7, 2, 1, 20, -1600, 2, false, -1},
    {"hv-battery-pack-d-current", "A", 9, 2, 1, 20, -1600, 3, false, -1},
    {"hv-battery-pack-e-current", "A", 11, 2, 1, 20, -1600, 4, false, -1},
    {"hv-battery-pack-f-current", "A", 13, 2, 1, 20, -1600, 5, false, -1},
    {"hv-battery-pack-g-current", "A", 15, 2, 1, 20, -1600, 6, false, -1},
    {"hv-battery-pack-h-current", "A", 17, 2, 1, 20, -1600, 7, false, -1}
};
constexpr Field fields_B6[]{
    {"hv-battery-voltage", "V", 1, 2, 1, 20, 0, -1, false, -1},
    {"hv-battery-pack-a-voltage", "V", 3, 2, 1, 20, 0, 0, false, -1},
    {"hv-battery-pack-b-voltage", "V", 5, 2, 1, 20, 0, 1, false, -1},
    {"hv-battery-pack-c-voltage", "V", 7, 2, 1, 20, 0, 2, false, -1},
    {"hv-battery-pack-d-voltage", "V", 9, 2, 1, 20, 0, 3, false, -1},
    {"hv-battery-pack-e-voltage", "V", 11, 2, 1, 20, 0, 4, false, -1},
    {"hv-battery-pack-f-voltage", "V", 13, 2, 1, 20, 0, 5, false, -1},
    {"hv-battery-pack-g-voltage", "V", 15, 2, 1, 20, 0, 6, false, -1},
    {"hv-battery-pack-h-voltage", "V", 17, 2, 1, 20, 0, 7, false, -1}
};
constexpr Field fields_B3[]{
    {"hv-battery-actual-charge-rate", "kW", 1, 2, 1, 20, 0, -1, false, -1},
    {"hv-battery-pack-a-actual-charge-rate", "kW", 3, 2, 1, 20, 0, 0, false, -1},
    {"hv-battery-pack-b-actual-charge-rate", "kW", 5, 2, 1, 20, 0, 1, false, -1},
    {"hv-battery-pack-c-actual-charge-rate", "kW", 7, 2, 1, 20, 0, 2, false, -1},
    {"hv-battery-pack-d-actual-charge-rate", "kW", 9, 2, 1, 20, 0, 3, false, -1},
    {"hv-battery-pack-e-actual-charge-rate", "kW", 11, 2, 1, 20, 0, 4, false, -1},
    {"hv-battery-pack-f-actual-charge-rate", "kW", 13, 2, 1, 20, 0, 5, false, -1},
    {"hv-battery-pack-g-actual-charge-rate", "kW", 15, 2, 1, 20, 0, 6, false, -1},
    {"hv-battery-pack-h-actual-charge-rate", "kW", 17, 2, 1, 20, 0, 7, false, -1}
};
constexpr Field fields_B7[]{
    {"hv-battery-minimum-cell-temperature", "°C", 1, 1, 1, 1, -40, 0, false, -1},
    {"hv-battery-maximum-cell-temperature", "°C", 2, 1, 1, 1, -40, 1, false, -1},
    {"hv-battery-average-cell-temperature", "°C", 3, 1, 1, 1, -40, 2, false, -1},
    {"hv-battery-bus-bar-temperature", "°C", 4, 1, 1, 1, -40, 3, false, -1},
    {"hv-battery-coolant-temperature", "°C", 5, 1, 1, 1, -40, 4, false, -1}
};
constexpr Field fields_B8[]{
    {"hv-battery-active-time-since-balancing", "min", 0, 2, 1, 1, 0, -1, false, -1}
};
constexpr Field fields_B9[]{
    {"hv-battery-minimum-cell-voltage", "V", 0, 2, 1, 1000, 0, -1, false, -1},
    {"hv-battery-maximum-cell-voltage", "V", 2, 2, 1, 1000, 0, -1, false, -1}
};
constexpr Field fields_BB[]{
    {"hv-battery-cumulative-energy-in", "kWh", 1, 4, 1, 1, 0, -1, false, -1},
    {"hv-battery-pack-a-cumulative-energy-in", "kWh", 5, 4, 1, 1, 0, 0, false, -1},
    {"hv-battery-pack-b-cumulative-energy-in", "kWh", 9, 4, 1, 1, 0, 1, false, -1},
    {"hv-battery-pack-c-cumulative-energy-in", "kWh", 13, 4, 1, 1, 0, 2, false, -1},
    {"hv-battery-pack-d-cumulative-energy-in", "kWh", 17, 4, 1, 1, 0, 3, false, -1},
    {"hv-battery-pack-e-cumulative-energy-in", "kWh", 21, 4, 1, 1, 0, 4, false, -1},
    {"hv-battery-pack-f-cumulative-energy-in", "kWh", 25, 4, 1, 1, 0, 5, false, -1},
    {"hv-battery-pack-g-cumulative-energy-in", "kWh", 29, 4, 1, 1, 0, 6, false, -1},
    {"hv-battery-pack-h-cumulative-energy-in", "kWh", 33, 4, 1, 1, 0, 7, false, -1}
};
constexpr Field fields_BC[]{
    {"hv-battery-cumulative-energy-out", "kWh", 1, 4, 1, 1, 0, -1, false, -1},
    {"hv-battery-pack-a-cumulative-energy-out", "kWh", 5, 4, 1, 1, 0, 0, false, -1},
    {"hv-battery-pack-b-cumulative-energy-out", "kWh", 9, 4, 1, 1, 0, 1, false, -1},
    {"hv-battery-pack-c-cumulative-energy-out", "kWh", 13, 4, 1, 1, 0, 2, false, -1},
    {"hv-battery-pack-d-cumulative-energy-out", "kWh", 17, 4, 1, 1, 0, 3, false, -1},
    {"hv-battery-pack-e-cumulative-energy-out", "kWh", 21, 4, 1, 1, 0, 4, false, -1},
    {"hv-battery-pack-f-cumulative-energy-out", "kWh", 25, 4, 1, 1, 0, 5, false, -1},
    {"hv-battery-pack-g-cumulative-energy-out", "kWh", 29, 4, 1, 1, 0, 6, false, -1},
    {"hv-battery-pack-h-cumulative-energy-out", "kWh", 33, 4, 1, 1, 0, 7, false, -1}
};
constexpr Field fields_BD[]{
    {"hv-battery-total-energy-throughput", "kWh", 1, 4, 1, 10, 0, -1, false, -1},
    {"hv-battery-pack-a-total-energy-throughput", "kWh", 5, 4, 1, 10, 0, 0, false, -1},
    {"hv-battery-pack-b-total-energy-throughput", "kWh", 9, 4, 1, 10, 0, 1, false, -1},
    {"hv-battery-pack-c-total-energy-throughput", "kWh", 13, 4, 1, 10, 0, 2, false, -1},
    {"hv-battery-pack-d-total-energy-throughput", "kWh", 17, 4, 1, 10, 0, 3, false, -1},
    {"hv-battery-pack-e-total-energy-throughput", "kWh", 21, 4, 1, 10, 0, 4, false, -1},
    {"hv-battery-pack-f-total-energy-throughput", "kWh", 25, 4, 1, 10, 0, 5, false, -1},
    {"hv-battery-pack-g-total-energy-throughput", "kWh", 29, 4, 1, 10, 0, 6, false, -1},
    {"hv-battery-pack-h-total-energy-throughput", "kWh", 33, 4, 1, 10, 0, 7, false, -1}
};
constexpr Field fields_BE[]{
    {"hv-battery-state-of-health", "%", 1, 1, 2, 5, 0, -1, false, -1},
    {"hv-battery-pack-a-state-of-health", "%", 2, 1, 2, 5, 0, 0, false, -1},
    {"hv-battery-pack-b-state-of-health", "%", 3, 1, 2, 5, 0, 1, false, -1},
    {"hv-battery-pack-c-state-of-health", "%", 4, 1, 2, 5, 0, 2, false, -1},
    {"hv-battery-pack-d-state-of-health", "%", 5, 1, 2, 5, 0, 3, false, -1},
    {"hv-battery-pack-e-state-of-health", "%", 6, 1, 2, 5, 0, 4, false, -1},
    {"hv-battery-pack-f-state-of-health", "%", 7, 1, 2, 5, 0, 5, false, -1},
    {"hv-battery-pack-g-state-of-health", "%", 8, 1, 2, 5, 0, 6, false, -1},
    {"hv-battery-pack-h-state-of-health", "%", 9, 1, 2, 5, 0, 7, false, -1}
};
constexpr Field fields_BF[]{
    {"hv-battery-recommended-minimum-state-of-charge", "%", 1, 2, 1, 640, 0, -1, false, -1},
    {"hv-battery-pack-a-recommended-minimum-state-of-charge", "%", 3, 2, 1, 640, 0, 0, false, -1},
    {"hv-battery-pack-b-recommended-minimum-state-of-charge", "%", 5, 2, 1, 640, 0, 1, false, -1},
    {"hv-battery-pack-c-recommended-minimum-state-of-charge", "%", 7, 2, 1, 640, 0, 2, false, -1},
    {"hv-battery-pack-d-recommended-minimum-state-of-charge", "%", 9, 2, 1, 640, 0, 3, false, -1},
    {"hv-battery-pack-e-recommended-minimum-state-of-charge", "%", 11, 2, 1, 640, 0, 4, false, -1},
    {"hv-battery-pack-f-recommended-minimum-state-of-charge", "%", 13, 2, 1, 640, 0, 5, false, -1},
    {"hv-battery-pack-g-recommended-minimum-state-of-charge", "%", 15, 2, 1, 640, 0, 6, false, -1},
    {"hv-battery-pack-h-recommended-minimum-state-of-charge", "%", 17, 2, 1, 640, 0, 7, false, -1}
};
constexpr Field fields_C1[]{
    {"hv-battery-recommended-maximum-state-of-charge", "%", 1, 2, 1, 640, 0, -1, false, -1},
    {"hv-battery-pack-a-recommended-maximum-state-of-charge", "%", 3, 2, 1, 640, 0, 0, false, -1},
    {"hv-battery-pack-b-recommended-maximum-state-of-charge", "%", 5, 2, 1, 640, 0, 1, false, -1},
    {"hv-battery-pack-c-recommended-maximum-state-of-charge", "%", 7, 2, 1, 640, 0, 2, false, -1},
    {"hv-battery-pack-d-recommended-maximum-state-of-charge", "%", 9, 2, 1, 640, 0, 3, false, -1},
    {"hv-battery-pack-e-recommended-maximum-state-of-charge", "%", 11, 2, 1, 640, 0, 4, false, -1},
    {"hv-battery-pack-f-recommended-maximum-state-of-charge", "%", 13, 2, 1, 640, 0, 5, false, -1},
    {"hv-battery-pack-g-recommended-maximum-state-of-charge", "%", 15, 2, 1, 640, 0, 6, false, -1},
    {"hv-battery-pack-h-recommended-maximum-state-of-charge", "%", 17, 2, 1, 640, 0, 7, false, -1}
};
constexpr Field fields_C2[]{
    {"hv-battery-discharge-energy-capacity", "kWh", 1, 3, 1, 1000, 0, -1, false, -1},
    {"hv-battery-pack-a-discharge-energy-capacity", "kWh", 4, 3, 1, 1000, 0, 0, false, -1},
    {"hv-battery-pack-b-discharge-energy-capacity", "kWh", 7, 3, 1, 1000, 0, 1, false, -1},
    {"hv-battery-pack-c-discharge-energy-capacity", "kWh", 10, 3, 1, 1000, 0, 2, false, -1},
    {"hv-battery-pack-d-discharge-energy-capacity", "kWh", 13, 3, 1, 1000, 0, 3, false, -1},
    {"hv-battery-pack-e-discharge-energy-capacity", "kWh", 16, 3, 1, 1000, 0, 4, false, -1},
    {"hv-battery-pack-f-discharge-energy-capacity", "kWh", 19, 3, 1, 1000, 0, 5, false, -1},
    {"hv-battery-pack-g-discharge-energy-capacity", "kWh", 22, 3, 1, 1000, 0, 6, false, -1},
    {"hv-battery-pack-h-discharge-energy-capacity", "kWh", 25, 3, 1, 1000, 0, 7, false, -1}
};
constexpr Field fields_BA[]{
    {"hv-battery-continuous-rated-power-available", "%", 0, 1, 100, 255, 0, -1, false, -1},
    {"hv-battery-continuous-charge-current-limit", "A", 1, 2, 1, 10, 0, -1, true, -1},
    {"hv-battery-continuous-discharge-current-limit", "A", 3, 2, 1, 10, 0, -1, true, -1}
};
constexpr Field fields_C5[]{
    {"low-pressure-fuel-pressure-a", "kPa", 1, 2, 79, 1000, 0, 0, false, -1},
    {"low-pressure-fuel-pressure-b", "kPa", 3, 2, 79, 1000, 0, 1, false, -1}
};
constexpr Field fields_AE[]{
    {"evap-purge-pressure", "kPa", 1, 2, 1, 4000, 0, 0, true, -1},
    {"evap-purge-pressure-wide", "kPa", 3, 2, 1, 500, 0, 1, true, -1}
};
constexpr Field fields_B1[]{
    {"compression-ignition-bank-1-short-term-fuel-trim", "%", 2, 1, 100, 128, -100, 2, false, -1},
    {"compression-ignition-bank-1-long-term-fuel-trim", "%", 3, 1, 100, 128, -100, 3, false, -1},
    {"compression-ignition-bank-2-short-term-fuel-trim", "%", 4, 1, 100, 128, -100, 4, false, -1},
    {"compression-ignition-bank-2-long-term-fuel-trim", "%", 5, 1, 100, 128, -100, 5, false, -1}
};
constexpr Field fields_C3[]{
    {"fuel-level-input-a", "%", 1, 1, 100, 255, 0, 0, false, -1},
    {"fuel-level-input-b", "%", 2, 1, 100, 255, 0, 1, false, -1}
};
constexpr Field fields_C4[]{
    {"exhaust-particulate-control-diagnostic-time", "s", 0, 4, 1, 1, 0, -1, false, -1},
    {"exhaust-particulate-control-diagnostic-count", "count", 4, 4, 1, 1, 0, -1, false, -1}
};
constexpr Field fields_CE[]{
    {"evap-c-vapor-pressure", "kPa", 1, 2, 1, 4000, 0, 0, true, -1},
    {"evap-c-vapor-pressure-wide", "kPa", 3, 2, 1, 500, 0, 1, true, -1},
    {"evap-d-vapor-pressure", "kPa", 5, 2, 1, 4000, 0, 2, true, -1},
    {"evap-d-vapor-pressure-wide", "kPa", 7, 2, 1, 500, 0, 3, true, -1},
};
constexpr Field fields_CF[]{
    {"catalyst-temperature-a", "°C", 1, 2, 1, 10, -40, 0, false, -1},
    {"catalyst-temperature-b", "°C", 3, 2, 1, 10, -40, 1, false, -1},
    {"catalyst-temperature-c", "°C", 5, 2, 1, 10, -40, 2, false, -1},
    {"catalyst-temperature-d", "°C", 7, 2, 1, 10, -40, 3, false, -1},
};
constexpr Field fields_D0[]{
    {"distance-since-battery-health-update", "km", 1, 2, 1, 1, 0, 0, false, -1},
    {"battery-remaining-reserve-energy", "kWh", 3, 2, 1, 10, 0, 1, false, -1},
    {"battery-initial-reserve-energy", "kWh", 5, 2, 1, 10, 0, 2, false, -1},
};
constexpr Field fields_D1[]{
    {"battery-charging-power-limit", "kW", 0, 2, 1, 20, 0, -1, false, -1},
    {"battery-actual-charging-power", "kW", 2, 2, 1, 20, 0, -1, false, -1},
};
constexpr Field fields_D2[]{
    {"state-of-certified-energy", "%", 1, 1, 100, 255, 0, 0, false, -1},
    {"state-of-certified-range", "%", 2, 1, 100, 255, 0, 1, false, -1},
};
constexpr Field fields_D4[]{
    {"battery-average-power-last-second", "kW", 0, 4, 36, 10000000, 0, -1, true, -1},
};
constexpr Field fields_D9[]{
    {"battery-calculated-usable-energy", "kWh", 0, 4, 1, 1000, 0, -1, false, -1},
};
constexpr Field fields_DA[]{
    {"battery-average-current-last-second", "A", 0, 4, 36, 10000, 0, -1, true, -1},
};
constexpr Field fields_D3[]{
    {"engine-distance", "km", 0, 4, 1, 10, 0, -1, false, -1},
};
constexpr Field fields_D5[]{
    {"fuel-cell-system-voltage", "V", 1, 2, 1, 20, 0, 0, false, -1},
    {"fuel-cell-fuel-rate", "g/s", 3, 2, 1, 2000, 0, 1, false, -1},
    {"fuel-cell-average-current-last-second", "A", 5, 2, 72, 1000, 0, 2, false, -1},
    {"fuel-cell-average-power-last-second", "kW", 7, 4, 36, 100000, 0, 3, false, -1},
};
constexpr Field fields_D6[]{
    {"propulsion-active-trips-since-dtc-clear", "count", 0, 2, 1, 1, 0, -1, false, -1},
};
constexpr Field fields_D7[]{
    {"def-doser-b-commanded-dosing", "%", 1, 1, 1, 2, 0, 0, false, -1},
    {"def-doser-b-maximum-dosing-rate", "kg/h", 3, 2, 3, 10000, 0, 2, false, -1},
};
constexpr Field fields_DC[]{
    {"aecd-21-timer-1", "s", 1, 4, 1, 1, 0, 0, false, -1},
    {"aecd-21-timer-2", "s", 5, 4, 1, 1, 0, 0, false, -1},
    {"aecd-22-timer-1", "s", 9, 4, 1, 1, 0, 1, false, -1},
    {"aecd-22-timer-2", "s", 13, 4, 1, 1, 0, 1, false, -1},
    {"aecd-23-timer-1", "s", 17, 4, 1, 1, 0, 2, false, -1},
    {"aecd-23-timer-2", "s", 21, 4, 1, 1, 0, 2, false, -1},
    {"aecd-24-timer-1", "s", 25, 4, 1, 1, 0, 3, false, -1},
    {"aecd-24-timer-2", "s", 29, 4, 1, 1, 0, 3, false, -1},
    {"aecd-25-timer-1", "s", 33, 4, 1, 1, 0, 4, false, -1},
    {"aecd-25-timer-2", "s", 37, 4, 1, 1, 0, 4, false, -1},
};
constexpr Field fields_C9[]{
    {"oxygen-concentration-bank-1-sensor-5", "%", 1, 2, 100, 65535, 0, 0, false, -1},
    {"oxygen-concentration-bank-1-sensor-6", "%", 3, 2, 100, 65535, 0, 1, false, -1},
    {"oxygen-concentration-bank-2-sensor-5", "%", 5, 2, 100, 65535, 0, 2, false, -1},
    {"oxygen-concentration-bank-2-sensor-6", "%", 7, 2, 100, 65535, 0, 3, false, -1},
    {"oxygen-lambda-bank-1-sensor-5", "ratio", 9, 2, 1, 8192, 0, 4, false, -1},
    {"oxygen-lambda-bank-1-sensor-6", "ratio", 11, 2, 1, 8192, 0, 5, false, -1},
    {"oxygen-lambda-bank-2-sensor-5", "ratio", 13, 2, 1, 8192, 0, 6, false, -1},
    {"oxygen-lambda-bank-2-sensor-6", "ratio", 15, 2, 1, 8192, 0, 7, false, -1},
};
constexpr Field fields_CB[]{
    {"exhaust-pressure-bank-1-sensor-2", "kPa", 1, 2, 1, 100, 0, 0, false, -1},
    {"exhaust-pressure-bank-2-sensor-2", "kPa", 3, 2, 1, 100, 0, 1, false, -1},
};
constexpr Field fields_CC[]{
    {"electric-motor-a-speed", "rpm", 1, 2, 1, 1, 0, 0, true, -1},
    {"electric-motor-b-speed", "rpm", 3, 2, 1, 1, 0, 1, true, -1},
    {"electric-motor-c-speed", "rpm", 5, 2, 1, 1, 0, 2, true, -1},
    {"electric-motor-d-speed", "rpm", 7, 2, 1, 1, 0, 3, true, -1},
    {"electric-motor-e-speed", "rpm", 9, 2, 1, 1, 0, 4, true, -1},
    {"electric-motor-f-speed", "rpm", 11, 2, 1, 1, 0, 5, true, -1},
    {"electric-motor-g-speed", "rpm", 13, 2, 1, 1, 0, 6, true, -1},
    {"electric-motor-h-speed", "rpm", 15, 2, 1, 1, 0, 7, true, -1},
};
constexpr Field fields_CD[]{
    {"electric-motor-a-torque", "N·m", 1, 2, 1, 1, 0, 0, true, -1},
    {"electric-motor-b-torque", "N·m", 3, 2, 1, 1, 0, 1, true, -1},
    {"electric-motor-c-torque", "N·m", 5, 2, 1, 1, 0, 2, true, -1},
    {"electric-motor-d-torque", "N·m", 7, 2, 1, 1, 0, 3, true, -1},
    {"electric-motor-e-torque", "N·m", 9, 2, 1, 1, 0, 4, true, -1},
    {"electric-motor-f-torque", "N·m", 11, 2, 1, 1, 0, 5, true, -1},
    {"electric-motor-g-torque", "N·m", 13, 2, 1, 1, 0, 6, true, -1},
    {"electric-motor-h-torque", "N·m", 15, 2, 1, 1, 0, 7, true, -1},
};
constexpr Field fields_C7[]{
    {"distance-since-module-reflash-or-replacement", "km", 0, 2, 1, 1, 0, -1, false, -1}
};
constexpr Field fields_C6[]{
    {"dpf-removal-blocked-engine-hours", "h", 2, 2, 1, 1, 0, 1, false, -1},
    {"liquid-reagent-injection-failure-engine-hours", "h", 4, 2, 1, 1, 0, 2, false, -1},
    {"particulate-control-monitoring-fault-engine-hours", "h", 6, 2, 1, 1, 0, 3, false, -1}
};
constexpr Definition definitions[]{
    {0x14, 2, 0x00, fields_14},
    {0x15, 2, 0x00, fields_15},
    {0x16, 2, 0x00, fields_16},
    {0x17, 2, 0x00, fields_17},
    {0x18, 2, 0x00, fields_18},
    {0x19, 2, 0x00, fields_19},
    {0x1A, 2, 0x00, fields_1A},
    {0x1B, 2, 0x00, fields_1B},
    {0x24, 4, 0x00, fields_24},
    {0x25, 4, 0x00, fields_25},
    {0x26, 4, 0x00, fields_26},
    {0x27, 4, 0x00, fields_27},
    {0x28, 4, 0x00, fields_28},
    {0x29, 4, 0x00, fields_29},
    {0x2A, 4, 0x00, fields_2A},
    {0x2B, 4, 0x00, fields_2B},
    {0x34, 4, 0x00, fields_34},
    {0x35, 4, 0x00, fields_35},
    {0x36, 4, 0x00, fields_36},
    {0x37, 4, 0x00, fields_37},
    {0x38, 4, 0x00, fields_38},
    {0x39, 4, 0x00, fields_39},
    {0x3A, 4, 0x00, fields_3A},
    {0x3B, 4, 0x00, fields_3B},
    {0x64, 5, 0x00, fields_64},
    {0x66, 5, 0x03, fields_66},
    {0x67, 3, 0x03, fields_67},
    {0x68, 7, 0x3F, fields_68},
    {0x69, 7, 0x3F, fields_69},
    {0x6A, 5, 0x0F, fields_6A},
    {0x6C, 5, 0x0F, fields_6C},
    {0x6D, 11, 0x3F, fields_6D},
    {0x6E, 9, 0x0F, fields_6E},
    {0x70, 10, 0x3F, fields_70},
    {0x71, 6, 0x3F, fields_71},
    {0x72, 5, 0x0F, fields_72},
    {0x73, 5, 0x03, fields_73},
    {0x74, 5, 0x03, fields_74},
    {0x75, 7, 0x0F, fields_75},
    {0x76, 7, 0x0F, fields_76},
    {0x77, 5, 0x0F, fields_77},
    {0x78, 9, 0x0F, fields_78},
    {0x79, 9, 0x0F, fields_79},
    {0x7A, 7, 0x07, fields_7A},
    {0x7B, 7, 0x07, fields_7B},
    {0x7C, 9, 0x0F, fields_7C},
    {0x7F, 13, 0x07, fields_7F},
    {0x98, 9, 0x0F, fields_98},
    {0x99, 9, 0x0F, fields_99},
    {0x6B, 5, 0xFF, fields_6B},
    {0x6F, 3, 0x0F, fields_6F},
    {0x81, 41, 0x1F, fields_81},
    {0x82, 41, 0x1F, fields_82},
    {0x83, 9, 0xFF, fields_83},
    {0x84, 1, 0x00, fields_84},
    {0x85, 10, 0x0F, fields_85},
    {0x86, 5, 0x03, fields_86},
    {0x87, 5, 0x03, fields_87},
    {0x88, 13, 0x00, fields_88},
    {0x89, 41, 0x1F, fields_89},
    {0x8A, 41, 0x1F, fields_8A},
    {0x8B, 7, 0x7F, fields_8B},
    {0x8C, 17, 0xFF, fields_8C},
    {0x8D, 1, 0x00, fields_8D},
    {0x8E, 1, 0x00, fields_8E},
    {0x8F, 7, 0x0F, fields_8F},
    {0x90, 3, 0x00, fields_90},
    {0x91, 5, 0x00, fields_91},
    {0x93, 3, 0x01, fields_93},
    {0x94, 12, 0x3F, fields_94},
    {0x95, 9, 0xF, fields_95},
    {0x96, 6, 0x7, fields_96},
    {0x97, 5, 0x3, fields_97},
    {0x9C, 17, 0xFF, fields_9C},
    {0x9D, 4, 0x00, fields_9D},
    {0x9E, 2, 0x00, fields_9E},
    {0x9F, 9, 0xFF, fields_9F},
    {0xA2, 2, 0x00, fields_A2},
    {0xA4, 4, 0x03, fields_A4},
    {0xA5, 4, 0x03, fields_A5},
    {0x9B, 4, 0xFF, fields_9B},
    {0xA3, 9, 0x3F, fields_A3},
    {0xAB, 9, 0x1F, fields_AB},
    {0xAC, 4, 0x03, fields_AC},
    {0xB0, 5, 0x03, fields_B0},
    {0xB2, 1, 0x00, fields_B2},
    {0xB3, 19, 0xFF, fields_B3},
    {0xB7, 7, 0x3F, fields_B7},
    {0xB8, 2, 0x0, fields_B8},
    {0xB9, 4, 0x0, fields_B9},
    {0xBB, 37, 0xFF, fields_BB},
    {0xBC, 37, 0xFF, fields_BC},
    {0xBD, 37, 0xFF, fields_BD},
    {0xBE, 10, 0xFF, fields_BE},
    {0xBF, 19, 0xFF, fields_BF},
    {0xC1, 19, 0xFF, fields_C1},
    {0xC2, 28, 0xFF, fields_C2},
    {0xBA, 5, 0x0, fields_BA},
    {0xAE, 5, 0x3, fields_AE},
    {0xB1, 6, 0x3F, fields_B1},
    {0xC3, 3, 0x3, fields_C3},
    {0xC4, 8, 0x0, fields_C4},
    {0xC6, 8, 0xF, fields_C6},
    {0xCE, 9, 0x0F, fields_CE},
    {0xCF, 9, 0x0F, fields_CF},
    {0xD0, 7, 0x07, fields_D0},
    {0xD1, 4, 0x00, fields_D1},
    {0xD2, 3, 0x03, fields_D2},
    {0xD4, 4, 0x00, fields_D4},
    {0xD9, 4, 0x00, fields_D9},
    {0xDA, 4, 0x00, fields_DA},
    {0xD3, 4, 0x00, fields_D3},
    {0xD5, 11, 0x0F, fields_D5},
    {0xD6, 2, 0x00, fields_D6},
    {0xD7, 5, 0x07, fields_D7},
    {0xDC, 41, 0x1F, fields_DC},
    {0xC9, 17, 0xFF, fields_C9},
    {0xCB, 5, 0x03, fields_CB},
    {0xCC, 17, 0xFF, fields_CC},
    {0xCD, 17, 0xFF, fields_CD},
    {0xC7, 2, 0x00, fields_C7},
    {0xC5, 5, 0x3, fields_C5},
    {0xB4, 10, 0xFF, fields_B4},
    {0xB5, 19, 0xFF, fields_B5},
    {0xB6, 19, 0xFF, fields_B6},
    {0xAF, 2, 0x00, fields_AF},
    {0xAA, 1, 0x00, fields_AA},
    {0x9A, 6, 0x0F, fields_9A},
    {0xA1, 9, 0xFF, fields_A1},
    {0xA7, 9, 0xFF, fields_A7},
    {0xA8, 9, 0xFF, fields_A8}
};
consteval bool valid_definitions() {
    std::array<bool,256> seen{};
    for(const auto& d:definitions){
        if(d.pid>255||seen[d.pid]||!d.width||d.fields.empty())return false;
        seen[d.pid]=true;
        for(const auto& f:d.fields){
            if(f.name.empty()||f.unit.empty()||f.width<1||f.width>4||
               f.offset+f.width>d.width||f.divisor<=0||f.bit < -1||f.bit>7||
               (f.bit>=0 && !(d.support_mask&(1u<<f.bit))))return false;
        }
    }
    return true;
}
static_assert(valid_definitions());
const Definition* find(unsigned pid) {
    for(const auto& d:definitions)if(d.pid==pid)return &d;
    return nullptr;
}
std::uint64_t raw_value(Bytes data,unsigned offset,unsigned width) {
    std::uint64_t result=0;
    for(unsigned i=0;i<width;++i)result=(result<<8)|data[offset+i];
    return result;
}
void quote(std::ostream& out,std::string_view value) {
    out<<'"';
    for(const char c:value){if(c=='"'||c=='\\')out<<'\\';out<<c;}
    out<<'"';
}
void hex(std::ostream& out,Bytes data) {
    constexpr std::string_view digits="0123456789ABCDEF";
    out<<'"';for(auto v:data)out<<digits[v>>4]<<digits[v&15];out<<'"';
}
}
std::optional<unsigned> multi_width(unsigned pid) {
    const auto* d=find(pid);return d?std::optional<unsigned>{d->width}:std::nullopt;
}
static std::optional<MultiRecord> decode_multi(const Observation& row,const ScalingContext* context,bool historical) {
    if(row.request.size()!=2||row.request[0]!=1)return {};
    const auto data=payload(row);
    const unsigned pid=row.request[1];
    const auto* d=find(pid);
    if(!d||!data||data->size()!=d->width)return {};
    const unsigned support=(*data)[0];
    if(d->support_mask&&(support&~d->support_mask))return {};
    // SAE J1979DA_201110 B121: friction torque cannot be negative.
    if(pid==0x8e&&support<125)return {};
    if(pid==0x88&&((support&0x70)||(!(support&0x80)&&(support&0x0f))))return {};
    if((pid==0x90&&(support&0x80))||(pid==0x91&&(support&0xf0)))return {};
    if(pid==0x8f&&(((*data)[1]&0xfc)||((*data)[4]&0xfc)))return {};
    if((pid==0x94||pid==0xc6)&&((*data)[1]&0x80))return {};
    // Match categorical admission for mixed measurements and states.
    if((pid==0x70&&((*data)[9]&0xf0))||(pid==0x71&&((*data)[5]&0xf0))||
        (pid==0x8b&&((*data)[1]&0xf0)))return {};
    const unsigned alternate=pid==0x6b?4:pid==0x6f?2:0;
    if(alternate&&(support&(support>>alternate)&((1u<<alternate)-1)))return {};
    const bool contextual=dependency(pid).has_value();
    const auto decoded=contextual&&context?scale(row,*context):std::optional<ScalingRecord>{};
    MultiRecord result{pid,{}};
    for(const auto& field:d->fields){
        int multiplier=field.multiplier;
        if(alternate){
            if(support&(1u<<(field.bit+alternate)))multiplier=pid==0x6b?4:8;
            else if(!(support&(1u<<field.bit)))continue;
        }else if(field.bit>=0&&!(support&(1u<<field.bit)))continue;
        // Suppress unavailable results even if the sensor is supported.
        if((pid==0x83||pid==0xa1||pid==0xa7||pid==0xa8)&&(support&(1u<<(field.bit+4))))continue;
        auto raw=raw_value(*data,field.offset,field.width);
        // A4 gear code is the upper nibble of B; do not infer direction.
        if(pid==0xa4&&field.offset==1)raw>>=4;
        if(field.unavailable>=0&&raw==static_cast<std::uint64_t>(field.unavailable))continue;
        std::int64_t encoded=static_cast<std::int64_t>(raw);
        if(field.signed_value&&raw>=(std::uint64_t{1}<<(8*field.width-1)))
            encoded-=std::int64_t{1}<<(8*field.width);
        std::optional<double> number;
        if(contextual&&!historical){
            if(decoded){
                const auto it=std::find_if(decoded->signals.begin(),decoded->signals.end(),
                    [&](const Signal& value){return value.name==field.name&&value.raw==raw;});
                if(it!=decoded->signals.end())number=it->number;
            }
        }else number=static_cast<double>(encoded)*multiplier/field.divisor+field.bias;
        result.signals.push_back({field.name,field.unit,raw,number,contextual});
    }
    return result;
}
std::optional<MultiRecord> multi_signal(const Observation& row,const ScalingContext* context) {
    return decode_multi(row,context,false);
}
std::optional<MultiRecord> historical_multi_signal(const Observation& row) {
    return decode_multi(row,nullptr,true);
}
void write_multi_json(std::ostream& out,std::span<const Observation> rows,const ScalingContext* context) {
    out<<'[';
    bool first=true;
    for(const auto& row:rows){
        const auto decoded=multi_signal(row,context);
        if(!decoded)continue;
        if(!first)out<<',';
        first=false;
        out<<"{\"request_hex\":";hex(out,row.request);out<<",\"signals\":[";
        bool first_signal=true;
        for(const auto& value:decoded->signals){
            if(!first_signal)out<<',';
            first_signal=false;
            out<<"{\"pid\":"<<decoded->pid<<",\"name\":";quote(out,value.name);
            out<<",\"unit\":";quote(out,value.unit);out<<",\"raw_encoded\":"<<value.raw
                <<",\"context_required\":"<<(value.context_required?"true":"false")<<",\"number\":";
            if(value.number)out<<std::setprecision(15)<<*value.number;else out<<"null";
            out<<'}';
        }
        out<<"]}";
    }
    out<<']';
}
}
