using System.Globalization;

namespace CamaroDiag.J2534Bridge;

/// <summary>Explicit historical SAE J1979DA multi-signal Mode 01 records.
/// The caller binds the physical source and advertised PID. No inference
/// of unsupported fields, bank layout, monitor verdict or OBDonUDS scope.</summary>
internal static class ObdJ1979MultiSignal
{
    private sealed record Field(string Name,string Unit,int Offset,int Width,
        int Multiplier,int Divisor,int Bias,int Bit,bool Signed,long? Unavailable);
    private sealed record Definition(int Width,int SupportMask,Field[] Fields);
    internal sealed record Signal(int Pid,string Name,string Unit,double Number,long RawEncoded);
    internal sealed record Record(string RequestHex,IReadOnlyList<Signal> Signals);

    private static readonly Dictionary<int,Definition> Definitions = new()
    {
        [0x14] = new(2,0x00,[
            new Field("o2-sensor-1-voltage", "V", 0, 1, 1, 200, 0, -1, false, null),
            new Field("o2-sensor-1-short-term-trim", "%", 1, 1, 100, 128, -100, -1, false, 255),
        ]),
        [0x15] = new(2,0x00,[
            new Field("o2-sensor-2-voltage", "V", 0, 1, 1, 200, 0, -1, false, null),
            new Field("o2-sensor-2-short-term-trim", "%", 1, 1, 100, 128, -100, -1, false, 255),
        ]),
        [0x16] = new(2,0x00,[
            new Field("o2-sensor-3-voltage", "V", 0, 1, 1, 200, 0, -1, false, null),
            new Field("o2-sensor-3-short-term-trim", "%", 1, 1, 100, 128, -100, -1, false, 255),
        ]),
        [0x17] = new(2,0x00,[
            new Field("o2-sensor-4-voltage", "V", 0, 1, 1, 200, 0, -1, false, null),
            new Field("o2-sensor-4-short-term-trim", "%", 1, 1, 100, 128, -100, -1, false, 255),
        ]),
        [0x18] = new(2,0x00,[
            new Field("o2-sensor-5-voltage", "V", 0, 1, 1, 200, 0, -1, false, null),
            new Field("o2-sensor-5-short-term-trim", "%", 1, 1, 100, 128, -100, -1, false, 255),
        ]),
        [0x19] = new(2,0x00,[
            new Field("o2-sensor-6-voltage", "V", 0, 1, 1, 200, 0, -1, false, null),
            new Field("o2-sensor-6-short-term-trim", "%", 1, 1, 100, 128, -100, -1, false, 255),
        ]),
        [0x1A] = new(2,0x00,[
            new Field("o2-sensor-7-voltage", "V", 0, 1, 1, 200, 0, -1, false, null),
            new Field("o2-sensor-7-short-term-trim", "%", 1, 1, 100, 128, -100, -1, false, 255),
        ]),
        [0x1B] = new(2,0x00,[
            new Field("o2-sensor-8-voltage", "V", 0, 1, 1, 200, 0, -1, false, null),
            new Field("o2-sensor-8-short-term-trim", "%", 1, 1, 100, 128, -100, -1, false, 255),
        ]),
        [0x24] = new(4,0x00,[
            new Field("wideband-o2-sensor-1-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, null),
            new Field("wideband-o2-sensor-1-voltage", "V", 2, 2, 1, 8192, 0, -1, false, null),
        ]),
        [0x25] = new(4,0x00,[
            new Field("wideband-o2-sensor-2-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, null),
            new Field("wideband-o2-sensor-2-voltage", "V", 2, 2, 1, 8192, 0, -1, false, null),
        ]),
        [0x26] = new(4,0x00,[
            new Field("wideband-o2-sensor-3-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, null),
            new Field("wideband-o2-sensor-3-voltage", "V", 2, 2, 1, 8192, 0, -1, false, null),
        ]),
        [0x27] = new(4,0x00,[
            new Field("wideband-o2-sensor-4-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, null),
            new Field("wideband-o2-sensor-4-voltage", "V", 2, 2, 1, 8192, 0, -1, false, null),
        ]),
        [0x28] = new(4,0x00,[
            new Field("wideband-o2-sensor-5-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, null),
            new Field("wideband-o2-sensor-5-voltage", "V", 2, 2, 1, 8192, 0, -1, false, null),
        ]),
        [0x29] = new(4,0x00,[
            new Field("wideband-o2-sensor-6-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, null),
            new Field("wideband-o2-sensor-6-voltage", "V", 2, 2, 1, 8192, 0, -1, false, null),
        ]),
        [0x2A] = new(4,0x00,[
            new Field("wideband-o2-sensor-7-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, null),
            new Field("wideband-o2-sensor-7-voltage", "V", 2, 2, 1, 8192, 0, -1, false, null),
        ]),
        [0x2B] = new(4,0x00,[
            new Field("wideband-o2-sensor-8-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, null),
            new Field("wideband-o2-sensor-8-voltage", "V", 2, 2, 1, 8192, 0, -1, false, null),
        ]),
        [0x34] = new(4,0x00,[
            new Field("wideband-o2-sensor-1-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, null),
            new Field("wideband-o2-sensor-1-current", "mA", 2, 2, 1, 256, -128, -1, false, null),
        ]),
        [0x35] = new(4,0x00,[
            new Field("wideband-o2-sensor-2-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, null),
            new Field("wideband-o2-sensor-2-current", "mA", 2, 2, 1, 256, -128, -1, false, null),
        ]),
        [0x36] = new(4,0x00,[
            new Field("wideband-o2-sensor-3-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, null),
            new Field("wideband-o2-sensor-3-current", "mA", 2, 2, 1, 256, -128, -1, false, null),
        ]),
        [0x37] = new(4,0x00,[
            new Field("wideband-o2-sensor-4-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, null),
            new Field("wideband-o2-sensor-4-current", "mA", 2, 2, 1, 256, -128, -1, false, null),
        ]),
        [0x38] = new(4,0x00,[
            new Field("wideband-o2-sensor-5-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, null),
            new Field("wideband-o2-sensor-5-current", "mA", 2, 2, 1, 256, -128, -1, false, null),
        ]),
        [0x39] = new(4,0x00,[
            new Field("wideband-o2-sensor-6-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, null),
            new Field("wideband-o2-sensor-6-current", "mA", 2, 2, 1, 256, -128, -1, false, null),
        ]),
        [0x3A] = new(4,0x00,[
            new Field("wideband-o2-sensor-7-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, null),
            new Field("wideband-o2-sensor-7-current", "mA", 2, 2, 1, 256, -128, -1, false, null),
        ]),
        [0x3B] = new(4,0x00,[
            new Field("wideband-o2-sensor-8-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, null),
            new Field("wideband-o2-sensor-8-current", "mA", 2, 2, 1, 256, -128, -1, false, null),
        ]),
        [0x64] = new(5,0x00,[
            new Field("engine-torque-idle", "%", 0, 1, 1, 1, -125, -1, false, null),
            new Field("engine-torque-point-2", "%", 1, 1, 1, 1, -125, -1, false, null),
            new Field("engine-torque-point-3", "%", 2, 1, 1, 1, -125, -1, false, null),
            new Field("engine-torque-point-4", "%", 3, 1, 1, 1, -125, -1, false, null),
            new Field("engine-torque-point-5", "%", 4, 1, 1, 1, -125, -1, false, null),
        ]),
        [0x66] = new(5,0x03,[
            new Field("maf-a", "g/s", 1, 2, 1, 32, 0, 0, false, null),
            new Field("maf-b", "g/s", 3, 2, 1, 32, 0, 1, false, null),
        ]),
        [0x67] = new(3,0x03,[
            new Field("coolant-1", "degC", 1, 1, 1, 1, -40, 0, false, null),
            new Field("coolant-2", "degC", 2, 1, 1, 1, -40, 1, false, null),
        ]),
        [0x68] = new(7,0x3F,[
            new Field("intake-temperature-bank-1-sensor-1", "degC", 1, 1, 1, 1, -40, 0, false, null),
            new Field("intake-temperature-bank-1-sensor-2", "degC", 2, 1, 1, 1, -40, 1, false, null),
            new Field("intake-temperature-bank-1-sensor-3", "degC", 3, 1, 1, 1, -40, 2, false, null),
            new Field("intake-temperature-bank-2-sensor-1", "degC", 4, 1, 1, 1, -40, 3, false, null),
            new Field("intake-temperature-bank-2-sensor-2", "degC", 5, 1, 1, 1, -40, 4, false, null),
            new Field("intake-temperature-bank-2-sensor-3", "degC", 6, 1, 1, 1, -40, 5, false, null),
        ]),
        [0x69] = new(7,0x3F,[
            new Field("egr-a-command", "%", 1, 1, 100, 255, 0, 0, false, null),
            new Field("egr-a-actual", "%", 2, 1, 100, 255, 0, 1, false, null),
            new Field("egr-a-error", "%", 3, 1, 100, 128, -100, 2, false, null),
            new Field("egr-b-command", "%", 4, 1, 100, 255, 0, 3, false, null),
            new Field("egr-b-actual", "%", 5, 1, 100, 255, 0, 4, false, null),
            new Field("egr-b-error", "%", 6, 1, 100, 128, -100, 5, false, null),
        ]),
        [0x6A] = new(5,0x0F,[
            new Field("diesel-intake-a-command", "%", 1, 1, 100, 255, 0, 0, false, null),
            new Field("diesel-intake-a-actual", "%", 2, 1, 100, 255, 0, 1, false, null),
            new Field("diesel-intake-b-command", "%", 3, 1, 100, 255, 0, 2, false, null),
            new Field("diesel-intake-b-actual", "%", 4, 1, 100, 255, 0, 3, false, null),
        ]),
        [0x6C] = new(5,0x0F,[
            new Field("throttle-a-command", "%", 1, 1, 100, 255, 0, 0, false, null),
            new Field("throttle-a-actual", "%", 2, 1, 100, 255, 0, 1, false, null),
            new Field("throttle-b-command", "%", 3, 1, 100, 255, 0, 2, false, null),
            new Field("throttle-b-actual", "%", 4, 1, 100, 255, 0, 3, false, null),
        ]),
        [0x6D] = new(11,0x3F,[
            new Field("fuel-rail-a-command", "kPa", 1, 2, 10, 1, 0, 0, false, null),
            new Field("fuel-rail-a-pressure", "kPa", 3, 2, 10, 1, 0, 1, false, null),
            new Field("fuel-rail-a-temperature", "degC", 5, 1, 1, 1, -40, 2, false, null),
            new Field("fuel-rail-b-command", "kPa", 6, 2, 10, 1, 0, 3, false, null),
            new Field("fuel-rail-b-pressure", "kPa", 8, 2, 10, 1, 0, 4, false, null),
            new Field("fuel-rail-b-temperature", "degC", 10, 1, 1, 1, -40, 5, false, null),
        ]),
        [0x6E] = new(9,0x0F,[
            new Field("injection-pressure-a-command", "kPa", 1, 2, 10, 1, 0, 0, false, null),
            new Field("injection-pressure-a-actual", "kPa", 3, 2, 10, 1, 0, 1, false, null),
            new Field("injection-pressure-b-command", "kPa", 5, 2, 10, 1, 0, 2, false, null),
            new Field("injection-pressure-b-actual", "kPa", 7, 2, 10, 1, 0, 3, false, null),
        ]),
        [0x70] = new(10,0x3F,[
            new Field("boost-a-command", "kPa", 1, 2, 1, 32, 0, 0, false, null),
            new Field("boost-a-actual", "kPa", 3, 2, 1, 32, 0, 1, false, null),
            new Field("boost-b-command", "kPa", 5, 2, 1, 32, 0, 3, false, null),
            new Field("boost-b-actual", "kPa", 7, 2, 1, 32, 0, 4, false, null),
        ]),
        [0x71] = new(6,0x3F,[
            new Field("vgt-a-command", "%", 1, 1, 100, 255, 0, 0, false, null),
            new Field("vgt-a-actual", "%", 2, 1, 100, 255, 0, 1, false, null),
            new Field("vgt-b-command", "%", 3, 1, 100, 255, 0, 3, false, null),
            new Field("vgt-b-actual", "%", 4, 1, 100, 255, 0, 4, false, null),
        ]),
        [0x72] = new(5,0x0F,[
            new Field("wastegate-a-command", "%", 1, 1, 100, 255, 0, 0, false, null),
            new Field("wastegate-a-actual", "%", 2, 1, 100, 255, 0, 1, false, null),
            new Field("wastegate-b-command", "%", 3, 1, 100, 255, 0, 2, false, null),
            new Field("wastegate-b-actual", "%", 4, 1, 100, 255, 0, 3, false, null),
        ]),
        [0x73] = new(5,0x03,[
            new Field("exhaust-pressure-bank-1", "kPa", 1, 2, 1, 100, 0, 0, false, null),
            new Field("exhaust-pressure-bank-2", "kPa", 3, 2, 1, 100, 0, 1, false, null),
        ]),
        [0x74] = new(5,0x03,[
            new Field("turbo-a-rpm", "rpm", 1, 2, 10, 1, 0, 0, false, null),
            new Field("turbo-b-rpm", "rpm", 3, 2, 10, 1, 0, 1, false, null),
        ]),
        [0x75] = new(7,0x0F,[
            new Field("turbo-a-compressor-inlet", "degC", 1, 1, 1, 1, -40, 0, false, null),
            new Field("turbo-a-compressor-outlet", "degC", 2, 1, 1, 1, -40, 1, false, null),
            new Field("turbo-a-turbine-inlet", "degC", 3, 2, 1, 10, -40, 2, false, null),
            new Field("turbo-a-turbine-outlet", "degC", 5, 2, 1, 10, -40, 3, false, null),
        ]),
        [0x76] = new(7,0x0F,[
            new Field("turbo-b-compressor-inlet", "degC", 1, 1, 1, 1, -40, 0, false, null),
            new Field("turbo-b-compressor-outlet", "degC", 2, 1, 1, 1, -40, 1, false, null),
            new Field("turbo-b-turbine-inlet", "degC", 3, 2, 1, 10, -40, 2, false, null),
            new Field("turbo-b-turbine-outlet", "degC", 5, 2, 1, 10, -40, 3, false, null),
        ]),
        [0x77] = new(5,0x0F,[
            new Field("charge-air-temperature-bank-1-sensor-1", "degC", 1, 1, 1, 1, -40, 0, false, null),
            new Field("charge-air-temperature-bank-1-sensor-2", "degC", 2, 1, 1, 1, -40, 1, false, null),
            new Field("charge-air-temperature-bank-2-sensor-1", "degC", 3, 1, 1, 1, -40, 2, false, null),
            new Field("charge-air-temperature-bank-2-sensor-2", "degC", 4, 1, 1, 1, -40, 3, false, null),
        ]),
        [0x78] = new(9,0x0F,[
            new Field("egt-bank-1-sensor-1", "degC", 1, 2, 1, 10, -40, 0, false, null),
            new Field("egt-bank-1-sensor-2", "degC", 3, 2, 1, 10, -40, 1, false, null),
            new Field("egt-bank-1-sensor-3", "degC", 5, 2, 1, 10, -40, 2, false, null),
            new Field("egt-bank-1-sensor-4", "degC", 7, 2, 1, 10, -40, 3, false, null),
        ]),
        [0x79] = new(9,0x0F,[
            new Field("egt-bank-2-sensor-1", "degC", 1, 2, 1, 10, -40, 0, false, null),
            new Field("egt-bank-2-sensor-2", "degC", 3, 2, 1, 10, -40, 1, false, null),
            new Field("egt-bank-2-sensor-3", "degC", 5, 2, 1, 10, -40, 2, false, null),
            new Field("egt-bank-2-sensor-4", "degC", 7, 2, 1, 10, -40, 3, false, null),
        ]),
        [0x7A] = new(7,0x07,[
            new Field("dpf-bank-1-delta", "kPa", 1, 2, 1, 100, 0, 0, true, null),
            new Field("dpf-bank-1-inlet", "kPa", 3, 2, 1, 100, 0, 1, false, null),
            new Field("dpf-bank-1-outlet", "kPa", 5, 2, 1, 100, 0, 2, false, null),
        ]),
        [0x7B] = new(7,0x07,[
            new Field("dpf-bank-2-delta", "kPa", 1, 2, 1, 100, 0, 0, true, null),
            new Field("dpf-bank-2-inlet", "kPa", 3, 2, 1, 100, 0, 1, false, null),
            new Field("dpf-bank-2-outlet", "kPa", 5, 2, 1, 100, 0, 2, false, null),
        ]),
        [0x7C] = new(9,0x0F,[
            new Field("dpf-bank-1-inlet-temperature", "degC", 1, 2, 1, 10, -40, 0, false, null),
            new Field("dpf-bank-1-outlet-temperature", "degC", 3, 2, 1, 10, -40, 1, false, null),
            new Field("dpf-bank-2-inlet-temperature", "degC", 5, 2, 1, 10, -40, 2, false, null),
            new Field("dpf-bank-2-outlet-temperature", "degC", 7, 2, 1, 10, -40, 3, false, null),
        ]),
        [0x7F] = new(13,0x07,[
            new Field("engine-total-runtime", "s", 1, 4, 1, 1, 0, 0, false, null),
            new Field("engine-idle-runtime", "s", 5, 4, 1, 1, 0, 1, false, null),
            new Field("engine-pto-runtime", "s", 9, 4, 1, 1, 0, 2, false, null),
        ]),
        [0x98] = new(9,0x0F,[
            new Field("egt-bank-1-sensor-5", "degC", 1, 2, 1, 10, -40, 0, false, null),
            new Field("egt-bank-1-sensor-6", "degC", 3, 2, 1, 10, -40, 1, false, null),
            new Field("egt-bank-1-sensor-7", "degC", 5, 2, 1, 10, -40, 2, false, null),
            new Field("egt-bank-1-sensor-8", "degC", 7, 2, 1, 10, -40, 3, false, null),
        ]),
        [0x99] = new(9,0x0F,[
            new Field("egt-bank-2-sensor-5", "degC", 1, 2, 1, 10, -40, 0, false, null),
            new Field("egt-bank-2-sensor-6", "degC", 3, 2, 1, 10, -40, 1, false, null),
            new Field("egt-bank-2-sensor-7", "degC", 5, 2, 1, 10, -40, 2, false, null),
            new Field("egt-bank-2-sensor-8", "degC", 7, 2, 1, 10, -40, 3, false, null),
        ]),
        [0x6B] = new(5,0xFF,[
            new Field("egr-temperature-a", "degC", 1, 1, 1, 1, -40, 0, false, null),
            new Field("egr-temperature-c", "degC", 2, 1, 1, 1, -40, 1, false, null),
            new Field("egr-temperature-b", "degC", 3, 1, 1, 1, -40, 2, false, null),
            new Field("egr-temperature-d", "degC", 4, 1, 1, 1, -40, 3, false, null),
        ]),
        [0x6F] = new(3,0x0F,[
            new Field("compressor-inlet-pressure-a", "kPa", 1, 1, 1, 1, 0, 0, false, null),
            new Field("compressor-inlet-pressure-b", "kPa", 2, 1, 1, 1, 0, 1, false, null),
        ]),
        [0x81] = new(41,0x1F,[
            new Field("aecd-1-timer-1", "s", 1, 4, 1, 1, 0, 0, false, null),
            new Field("aecd-1-timer-2", "s", 5, 4, 1, 1, 0, 0, false, null),
            new Field("aecd-2-timer-1", "s", 9, 4, 1, 1, 0, 1, false, null),
            new Field("aecd-2-timer-2", "s", 13, 4, 1, 1, 0, 1, false, null),
            new Field("aecd-3-timer-1", "s", 17, 4, 1, 1, 0, 2, false, null),
            new Field("aecd-3-timer-2", "s", 21, 4, 1, 1, 0, 2, false, null),
            new Field("aecd-4-timer-1", "s", 25, 4, 1, 1, 0, 3, false, null),
            new Field("aecd-4-timer-2", "s", 29, 4, 1, 1, 0, 3, false, null),
            new Field("aecd-5-timer-1", "s", 33, 4, 1, 1, 0, 4, false, null),
            new Field("aecd-5-timer-2", "s", 37, 4, 1, 1, 0, 4, false, null),
        ]),
        [0x82] = new(41,0x1F,[
            new Field("aecd-6-timer-1", "s", 1, 4, 1, 1, 0, 0, false, null),
            new Field("aecd-6-timer-2", "s", 5, 4, 1, 1, 0, 0, false, null),
            new Field("aecd-7-timer-1", "s", 9, 4, 1, 1, 0, 1, false, null),
            new Field("aecd-7-timer-2", "s", 13, 4, 1, 1, 0, 1, false, null),
            new Field("aecd-8-timer-1", "s", 17, 4, 1, 1, 0, 2, false, null),
            new Field("aecd-8-timer-2", "s", 21, 4, 1, 1, 0, 2, false, null),
            new Field("aecd-9-timer-1", "s", 25, 4, 1, 1, 0, 3, false, null),
            new Field("aecd-9-timer-2", "s", 29, 4, 1, 1, 0, 3, false, null),
            new Field("aecd-10-timer-1", "s", 33, 4, 1, 1, 0, 4, false, null),
            new Field("aecd-10-timer-2", "s", 37, 4, 1, 1, 0, 4, false, null),
        ]),
        [0x83] = new(9,0xFF,[
            new Field("nox-bank-1-sensor-1", "ppm", 1, 2, 1, 1, 0, 0, false, null),
            new Field("nox-bank-1-sensor-2", "ppm", 3, 2, 1, 1, 0, 1, false, null),
            new Field("nox-bank-2-sensor-1", "ppm", 5, 2, 1, 1, 0, 2, false, null),
            new Field("nox-bank-2-sensor-2", "ppm", 7, 2, 1, 1, 0, 3, false, null),
        ]),
        [0x84] = new(1,0x00,[
            new Field("intake-manifold-surface-temperature", "degC", 0, 1, 1, 1, -40, -1, false, null),
        ]),
        [0x85] = new(10,0x0F,[
            new Field("reagent-consumption", "L/h", 1, 2, 1, 200, 0, 0, false, null),
            new Field("reagent-demand", "L/h", 3, 2, 1, 200, 0, 1, false, null),
            new Field("reagent-level", "%", 5, 1, 100, 255, 0, 2, false, null),
            new Field("nox-warning-runtime", "s", 6, 4, 1, 1, 0, 3, false, null),
        ]),
        // J1979DA_201110 B113, independently supported PM mass concentration sensors.
        [0x86] = new(5,0x03,[
            new Field("pm-mass-concentration-bank-1-sensor-1", "mg/m3", 1, 2, 1, 80, 0, 0, false, null),
            new Field("pm-mass-concentration-bank-2-sensor-1", "mg/m3", 3, 2, 1, 80, 0, 1, false, null),
        ]),
        [0x87] = new(5,0x03,[
            new Field("manifold-pressure-a", "kPa", 1, 2, 1, 32, 0, 0, false, null),
            new Field("manifold-pressure-b", "kPa", 3, 2, 1, 32, 0, 1, false, null),
        ]),
        // J1979DA_201110 B115; rolling SCR history, not vehicle odometer.
        [0x88] = new(13,0x00,[
            new Field("scr-current-active-distance", "km", 3, 2, 1, 1, 0, -1, false, null),
            new Field("scr-current-total-distance", "km", 5, 2, 1, 1, 0, -1, false, null),
            new Field("scr-history-2-active-distance", "km", 7, 2, 1, 1, 0, -1, false, null),
            new Field("scr-history-3-active-distance", "km", 9, 2, 1, 1, 0, -1, false, null),
            new Field("scr-history-4-active-distance", "km", 11, 2, 1, 1, 0, -1, false, null),
        ]),
        [0x89] = new(41,0x1F,[
            new Field("aecd-11-timer-1", "s", 1, 4, 1, 1, 0, 0, false, null),
            new Field("aecd-11-timer-2", "s", 5, 4, 1, 1, 0, 0, false, null),
            new Field("aecd-12-timer-1", "s", 9, 4, 1, 1, 0, 1, false, null),
            new Field("aecd-12-timer-2", "s", 13, 4, 1, 1, 0, 1, false, null),
            new Field("aecd-13-timer-1", "s", 17, 4, 1, 1, 0, 2, false, null),
            new Field("aecd-13-timer-2", "s", 21, 4, 1, 1, 0, 2, false, null),
            new Field("aecd-14-timer-1", "s", 25, 4, 1, 1, 0, 3, false, null),
            new Field("aecd-14-timer-2", "s", 29, 4, 1, 1, 0, 3, false, null),
            new Field("aecd-15-timer-1", "s", 33, 4, 1, 1, 0, 4, false, null),
            new Field("aecd-15-timer-2", "s", 37, 4, 1, 1, 0, 4, false, null),
        ]),
        [0x8A] = new(41,0x1F,[
            new Field("aecd-16-timer-1", "s", 1, 4, 1, 1, 0, 0, false, null),
            new Field("aecd-16-timer-2", "s", 5, 4, 1, 1, 0, 0, false, null),
            new Field("aecd-17-timer-1", "s", 9, 4, 1, 1, 0, 1, false, null),
            new Field("aecd-17-timer-2", "s", 13, 4, 1, 1, 0, 1, false, null),
            new Field("aecd-18-timer-1", "s", 17, 4, 1, 1, 0, 2, false, null),
            new Field("aecd-18-timer-2", "s", 21, 4, 1, 1, 0, 2, false, null),
            new Field("aecd-19-timer-1", "s", 25, 4, 1, 1, 0, 3, false, null),
            new Field("aecd-19-timer-2", "s", 29, 4, 1, 1, 0, 3, false, null),
            new Field("aecd-20-timer-1", "s", 33, 4, 1, 1, 0, 4, false, null),
            new Field("aecd-20-timer-2", "s", 37, 4, 1, 1, 0, 4, false, null),
        ]),
        [0x8B] = new(7,0x7F,[
            new Field("dpf-regeneration-trigger", "%", 2, 1, 100, 255, 0, 4, false, null),
            new Field("dpf-regeneration-interval", "min", 3, 2, 1, 1, 0, 5, false, null),
            new Field("dpf-regeneration-distance", "km", 5, 2, 1, 1, 0, 6, false, null),
        ]),
        [0x8C] = new(17,0xFF,[
            new Field("oxygen-concentration-bank-1-sensor-1", "%", 1, 2, 1526, 1000000, 0, 0, false, null),
            new Field("oxygen-concentration-bank-1-sensor-2", "%", 3, 2, 1526, 1000000, 0, 1, false, null),
            new Field("oxygen-concentration-bank-2-sensor-1", "%", 5, 2, 1526, 1000000, 0, 2, false, null),
            new Field("oxygen-concentration-bank-2-sensor-2", "%", 7, 2, 1526, 1000000, 0, 3, false, null),
            new Field("oxygen-lambda-bank-1-sensor-1", "ratio", 9, 2, 122, 1000000, 0, 4, false, null),
            new Field("oxygen-lambda-bank-1-sensor-2", "ratio", 11, 2, 122, 1000000, 0, 5, false, null),
            new Field("oxygen-lambda-bank-2-sensor-1", "ratio", 13, 2, 122, 1000000, 0, 6, false, null),
            new Field("oxygen-lambda-bank-2-sensor-2", "ratio", 15, 2, 122, 1000000, 0, 7, false, null),
        ]),
        [0x8D] = new(1,0x00,[
            new Field("absolute-throttle-g", "%", 0, 1, 100, 255, 0, -1, false, null),
        ]),
        [0x8E] = new(1,0x00,[
            new Field("engine-friction-torque", "%", 0, 1, 1, 1, -125, -1, false, null),
        ]),
        [0x8F] = new(7,0x0F,[
            new Field("pm-sensor-bank-1-output", "%", 2, 2, 1, 100, 0, 1, true, null),
            new Field("pm-sensor-bank-2-output", "%", 5, 2, 1, 100, 0, 3, true, null),
        ]),
        [0x90] = new(3,0x00,[
            new Field("wwh-vehicle-continuous-mi-hours", "h", 1, 2, 1, 1, 0, -1, false, null),
        ]),
        [0x91] = new(5,0x00,[
            new Field("wwh-ecu-continuous-mi-hours", "h", 1, 2, 1, 1, 0, -1, false, null),
            new Field("wwh-ecu-highest-b1-hours", "h", 3, 2, 1, 1, 0, -1, false, null),
        ]),
        [0x93] = new(3,0x01,[
            new Field("cumulative-continuous-mi", "h", 1, 2, 1, 1, 0, 0, false, null),
        ]),
        [0x94] = new(12,0x3F,[
            new Field("reagent-quality-counter", "h", 2, 2, 1, 1, 0, 1, false, 65535),
            new Field("reagent-consumption-counter", "h", 4, 2, 1, 1, 0, 2, false, 65535),
            new Field("reagent-dosing-counter", "h", 6, 2, 1, 1, 0, 3, false, 65535),
            new Field("egr-valve-counter", "h", 8, 2, 1, 1, 0, 4, false, 65535),
            new Field("nox-monitoring-counter", "h", 10, 2, 1, 1, 0, 5, false, 65535),
        ]),
        [0x95] = new(9,0xF,[
            new Field("scr-catalyst-a-target-nh3-storage", "g/L", 1, 2, 1, 10000, 0, 0, false, null),
            new Field("scr-catalyst-a-actual-nh3-storage", "g/L", 3, 2, 1, 10000, 0, 1, false, null),
            new Field("scr-catalyst-b-target-nh3-storage", "g/L", 5, 2, 1, 10000, 0, 2, false, null),
            new Field("scr-catalyst-b-actual-nh3-storage", "g/L", 7, 2, 1, 10000, 0, 3, false, null),
        ]),
        [0x96] = new(6,0x7,[
            new Field("hydrocarbon-doser-flow-rate", "g/s", 1, 2, 1, 1200, 0, 0, false, null),
            new Field("hydrocarbon-doser-injector-duty-cycle", "%", 3, 1, 100, 255, 0, 1, false, null),
            new Field("aftertreatment-fuel-pressure", "kPa", 4, 2, 1, 10, 0, 2, false, null),
        ]),
        [0x97] = new(5,0x3,[
            new Field("engine-out-nox-mass-emission-rate", "g/s", 1, 2, 1, 10000, 0, 0, false, null),
            new Field("tailpipe-nox-mass-emission-rate", "g/s", 3, 2, 1, 10000, 0, 1, false, null),
        ]),
        [0x9C] = new(17,0xFF,[
            new Field("oxygen-concentration-bank-1-sensor-3", "%", 1, 2, 1526, 1000000, 0, 0, false, null),
            new Field("oxygen-concentration-bank-1-sensor-4", "%", 3, 2, 1526, 1000000, 0, 1, false, null),
            new Field("oxygen-concentration-bank-2-sensor-3", "%", 5, 2, 1526, 1000000, 0, 2, false, null),
            new Field("oxygen-concentration-bank-2-sensor-4", "%", 7, 2, 1526, 1000000, 0, 3, false, null),
            new Field("oxygen-lambda-bank-1-sensor-3", "ratio", 9, 2, 122, 1000000, 0, 4, false, null),
            new Field("oxygen-lambda-bank-1-sensor-4", "ratio", 11, 2, 122, 1000000, 0, 5, false, null),
            new Field("oxygen-lambda-bank-2-sensor-3", "ratio", 13, 2, 122, 1000000, 0, 6, false, null),
            new Field("oxygen-lambda-bank-2-sensor-4", "ratio", 15, 2, 122, 1000000, 0, 7, false, null),
        ]),
        [0x9D] = new(4,0x00,[
            new Field("engine-fuel-mass-rate", "g/s", 0, 2, 1, 50, 0, -1, false, null),
            new Field("vehicle-fuel-mass-rate", "g/s", 2, 2, 1, 50, 0, -1, false, null),
        ]),
        [0x9E] = new(2,0x00,[
            new Field("engine-exhaust-flow-rate", "kg/h", 0, 2, 1, 5, 0, -1, false, null),
        ]),
        [0x9F] = new(9,0xFF,[
            new Field("fuel-system-a-use-bank-1", "%", 1, 1, 100, 255, 0, 0, false, null),
            new Field("fuel-system-b-use-bank-1", "%", 2, 1, 100, 255, 0, 1, false, null),
            new Field("fuel-system-a-use-bank-2", "%", 3, 1, 100, 255, 0, 2, false, null),
            new Field("fuel-system-b-use-bank-2", "%", 4, 1, 100, 255, 0, 3, false, null),
            new Field("fuel-system-a-use-bank-3", "%", 5, 1, 100, 255, 0, 4, false, null),
            new Field("fuel-system-b-use-bank-3", "%", 6, 1, 100, 255, 0, 5, false, null),
            new Field("fuel-system-a-use-bank-4", "%", 7, 1, 100, 255, 0, 6, false, null),
            new Field("fuel-system-b-use-bank-4", "%", 8, 1, 100, 255, 0, 7, false, null),
        ]),
        [0xA2] = new(2,0x00,[
            new Field("cylinder-fuel-rate", "mg/stroke", 0, 2, 1, 32, 0, -1, false, null),
        ]),
        [0xA4] = new(4,0x03,[
            new Field("transmission-actual-gear-encoded", "count", 1, 1, 1, 1, 0, 0, false, null),
            new Field("transmission-actual-gear-ratio", "ratio", 2, 2, 1, 1000, 0, 1, false, null),
        ]),
        [0xA5] = new(4,0x03,[
            new Field("commanded-def-dosing", "%", 1, 1, 1, 2, 0, 0, false, null),
            new Field("def-used-current-driving-cycle", "L", 2, 2, 1, 2000, 0, 1, false, null),
        ]),
        [0x9B] = new(4,0xFF,[
            new Field("def-concentration", "%", 1, 1, 1, 4, 0, 1, false, null),
            new Field("def-tank-temperature", "°C", 2, 1, 1, 1, -40, 2, false, null),
            new Field("def-tank-level", "%", 3, 1, 100, 255, 0, 3, false, null),
        ]),
        [0xA3] = new(9,0x3F,[
            new Field("evap-vapor-pressure-a", "kPa", 1, 2, 1, 4000, 0, 0, true, null),
            new Field("evap-vapor-pressure-a-wide", "kPa", 3, 2, 1, 500, 0, 1, true, null),
            new Field("evap-vapor-pressure-b", "kPa", 5, 2, 1, 4000, 0, 2, true, null),
            new Field("evap-vapor-pressure-b-wide", "kPa", 7, 2, 1, 500, 0, 3, true, null),
        ]),
        [0xAB] = new(9,0x1F,[
            new Field("alternative-fuel-rail-pressure", "kPa", 1, 2, 1, 32, 0, 0, false, null),
            new Field("alternative-fuel-rail-temperature", "°C", 3, 1, 1, 1, -40, 1, false, null),
            new Field("alternative-fuel-tank-pressure", "kPa", 4, 2, 1, 8, 0, 2, false, null),
            new Field("alternative-fuel-tank-pressure-wide", "kPa", 6, 2, 1, 1, 0, 3, false, null),
            new Field("alternative-fuel-tank-temperature", "°C", 8, 1, 2, 1, -256, 4, false, null),
        ]),
        [0xAC] = new(4,0x03,[
            new Field("def-doser-a-maximum-rate", "kg/h", 2, 2, 3, 10000, 0, 1, false, null),
        ]),
        [0xB0] = new(5,0x03,[
            new Field("egr-mass-flow-a", "kg/h", 1, 2, 1, 20, 0, 0, false, null),
            new Field("egr-mass-flow-b", "kg/h", 3, 2, 1, 20, 0, 1, false, null),
        ]),
        [0xB2] = new(1,0x00,[
            new Field("traction-battery-state-of-health", "%", 0, 1, 100, 255, 0, -1, false, null),
        ]),
        [0xB3] = new(19,0xFF,[
            new Field("hv-battery-actual-charge-rate", "kW", 1, 2, 1, 20, 0, -1, false, null),
            new Field("hv-battery-pack-a-actual-charge-rate", "kW", 3, 2, 1, 20, 0, 0, false, null),
            new Field("hv-battery-pack-b-actual-charge-rate", "kW", 5, 2, 1, 20, 0, 1, false, null),
            new Field("hv-battery-pack-c-actual-charge-rate", "kW", 7, 2, 1, 20, 0, 2, false, null),
            new Field("hv-battery-pack-d-actual-charge-rate", "kW", 9, 2, 1, 20, 0, 3, false, null),
            new Field("hv-battery-pack-e-actual-charge-rate", "kW", 11, 2, 1, 20, 0, 4, false, null),
            new Field("hv-battery-pack-f-actual-charge-rate", "kW", 13, 2, 1, 20, 0, 5, false, null),
            new Field("hv-battery-pack-g-actual-charge-rate", "kW", 15, 2, 1, 20, 0, 6, false, null),
            new Field("hv-battery-pack-h-actual-charge-rate", "kW", 17, 2, 1, 20, 0, 7, false, null),
        ]),
        [0xB7] = new(7,0x3F,[
            new Field("hv-battery-minimum-cell-temperature", "°C", 1, 1, 1, 1, -40, 0, false, null),
            new Field("hv-battery-maximum-cell-temperature", "°C", 2, 1, 1, 1, -40, 1, false, null),
            new Field("hv-battery-average-cell-temperature", "°C", 3, 1, 1, 1, -40, 2, false, null),
            new Field("hv-battery-bus-bar-temperature", "°C", 4, 1, 1, 1, -40, 3, false, null),
            new Field("hv-battery-coolant-temperature", "°C", 5, 1, 1, 1, -40, 4, false, null),
        ]),
        [0xB8] = new(2,0x0,[
            new Field("hv-battery-active-time-since-balancing", "min", 0, 2, 1, 1, 0, -1, false, null),
        ]),
        [0xB9] = new(4,0x0,[
            new Field("hv-battery-minimum-cell-voltage", "V", 0, 2, 1, 1000, 0, -1, false, null),
            new Field("hv-battery-maximum-cell-voltage", "V", 2, 2, 1, 1000, 0, -1, false, null),
        ]),
        [0xBB] = new(37,0xFF,[
            new Field("hv-battery-cumulative-energy-in", "kWh", 1, 4, 1, 1, 0, -1, false, null),
            new Field("hv-battery-pack-a-cumulative-energy-in", "kWh", 5, 4, 1, 1, 0, 0, false, null),
            new Field("hv-battery-pack-b-cumulative-energy-in", "kWh", 9, 4, 1, 1, 0, 1, false, null),
            new Field("hv-battery-pack-c-cumulative-energy-in", "kWh", 13, 4, 1, 1, 0, 2, false, null),
            new Field("hv-battery-pack-d-cumulative-energy-in", "kWh", 17, 4, 1, 1, 0, 3, false, null),
            new Field("hv-battery-pack-e-cumulative-energy-in", "kWh", 21, 4, 1, 1, 0, 4, false, null),
            new Field("hv-battery-pack-f-cumulative-energy-in", "kWh", 25, 4, 1, 1, 0, 5, false, null),
            new Field("hv-battery-pack-g-cumulative-energy-in", "kWh", 29, 4, 1, 1, 0, 6, false, null),
            new Field("hv-battery-pack-h-cumulative-energy-in", "kWh", 33, 4, 1, 1, 0, 7, false, null),
        ]),
        [0xBC] = new(37,0xFF,[
            new Field("hv-battery-cumulative-energy-out", "kWh", 1, 4, 1, 1, 0, -1, false, null),
            new Field("hv-battery-pack-a-cumulative-energy-out", "kWh", 5, 4, 1, 1, 0, 0, false, null),
            new Field("hv-battery-pack-b-cumulative-energy-out", "kWh", 9, 4, 1, 1, 0, 1, false, null),
            new Field("hv-battery-pack-c-cumulative-energy-out", "kWh", 13, 4, 1, 1, 0, 2, false, null),
            new Field("hv-battery-pack-d-cumulative-energy-out", "kWh", 17, 4, 1, 1, 0, 3, false, null),
            new Field("hv-battery-pack-e-cumulative-energy-out", "kWh", 21, 4, 1, 1, 0, 4, false, null),
            new Field("hv-battery-pack-f-cumulative-energy-out", "kWh", 25, 4, 1, 1, 0, 5, false, null),
            new Field("hv-battery-pack-g-cumulative-energy-out", "kWh", 29, 4, 1, 1, 0, 6, false, null),
            new Field("hv-battery-pack-h-cumulative-energy-out", "kWh", 33, 4, 1, 1, 0, 7, false, null),
        ]),
        [0xBD] = new(37,0xFF,[
            new Field("hv-battery-total-energy-throughput", "kWh", 1, 4, 1, 10, 0, -1, false, null),
            new Field("hv-battery-pack-a-total-energy-throughput", "kWh", 5, 4, 1, 10, 0, 0, false, null),
            new Field("hv-battery-pack-b-total-energy-throughput", "kWh", 9, 4, 1, 10, 0, 1, false, null),
            new Field("hv-battery-pack-c-total-energy-throughput", "kWh", 13, 4, 1, 10, 0, 2, false, null),
            new Field("hv-battery-pack-d-total-energy-throughput", "kWh", 17, 4, 1, 10, 0, 3, false, null),
            new Field("hv-battery-pack-e-total-energy-throughput", "kWh", 21, 4, 1, 10, 0, 4, false, null),
            new Field("hv-battery-pack-f-total-energy-throughput", "kWh", 25, 4, 1, 10, 0, 5, false, null),
            new Field("hv-battery-pack-g-total-energy-throughput", "kWh", 29, 4, 1, 10, 0, 6, false, null),
            new Field("hv-battery-pack-h-total-energy-throughput", "kWh", 33, 4, 1, 10, 0, 7, false, null),
        ]),
        [0xBE] = new(10,0xFF,[
            new Field("hv-battery-state-of-health", "%", 1, 1, 2, 5, 0, -1, false, null),
            new Field("hv-battery-pack-a-state-of-health", "%", 2, 1, 2, 5, 0, 0, false, null),
            new Field("hv-battery-pack-b-state-of-health", "%", 3, 1, 2, 5, 0, 1, false, null),
            new Field("hv-battery-pack-c-state-of-health", "%", 4, 1, 2, 5, 0, 2, false, null),
            new Field("hv-battery-pack-d-state-of-health", "%", 5, 1, 2, 5, 0, 3, false, null),
            new Field("hv-battery-pack-e-state-of-health", "%", 6, 1, 2, 5, 0, 4, false, null),
            new Field("hv-battery-pack-f-state-of-health", "%", 7, 1, 2, 5, 0, 5, false, null),
            new Field("hv-battery-pack-g-state-of-health", "%", 8, 1, 2, 5, 0, 6, false, null),
            new Field("hv-battery-pack-h-state-of-health", "%", 9, 1, 2, 5, 0, 7, false, null),
        ]),
        [0xBF] = new(19,0xFF,[
            new Field("hv-battery-recommended-minimum-state-of-charge", "%", 1, 2, 1, 640, 0, -1, false, null),
            new Field("hv-battery-pack-a-recommended-minimum-state-of-charge", "%", 3, 2, 1, 640, 0, 0, false, null),
            new Field("hv-battery-pack-b-recommended-minimum-state-of-charge", "%", 5, 2, 1, 640, 0, 1, false, null),
            new Field("hv-battery-pack-c-recommended-minimum-state-of-charge", "%", 7, 2, 1, 640, 0, 2, false, null),
            new Field("hv-battery-pack-d-recommended-minimum-state-of-charge", "%", 9, 2, 1, 640, 0, 3, false, null),
            new Field("hv-battery-pack-e-recommended-minimum-state-of-charge", "%", 11, 2, 1, 640, 0, 4, false, null),
            new Field("hv-battery-pack-f-recommended-minimum-state-of-charge", "%", 13, 2, 1, 640, 0, 5, false, null),
            new Field("hv-battery-pack-g-recommended-minimum-state-of-charge", "%", 15, 2, 1, 640, 0, 6, false, null),
            new Field("hv-battery-pack-h-recommended-minimum-state-of-charge", "%", 17, 2, 1, 640, 0, 7, false, null),
        ]),
        [0xC1] = new(19,0xFF,[
            new Field("hv-battery-recommended-maximum-state-of-charge", "%", 1, 2, 1, 640, 0, -1, false, null),
            new Field("hv-battery-pack-a-recommended-maximum-state-of-charge", "%", 3, 2, 1, 640, 0, 0, false, null),
            new Field("hv-battery-pack-b-recommended-maximum-state-of-charge", "%", 5, 2, 1, 640, 0, 1, false, null),
            new Field("hv-battery-pack-c-recommended-maximum-state-of-charge", "%", 7, 2, 1, 640, 0, 2, false, null),
            new Field("hv-battery-pack-d-recommended-maximum-state-of-charge", "%", 9, 2, 1, 640, 0, 3, false, null),
            new Field("hv-battery-pack-e-recommended-maximum-state-of-charge", "%", 11, 2, 1, 640, 0, 4, false, null),
            new Field("hv-battery-pack-f-recommended-maximum-state-of-charge", "%", 13, 2, 1, 640, 0, 5, false, null),
            new Field("hv-battery-pack-g-recommended-maximum-state-of-charge", "%", 15, 2, 1, 640, 0, 6, false, null),
            new Field("hv-battery-pack-h-recommended-maximum-state-of-charge", "%", 17, 2, 1, 640, 0, 7, false, null),
        ]),
        [0xC2] = new(28,0xFF,[
            new Field("hv-battery-discharge-energy-capacity", "kWh", 1, 3, 1, 1000, 0, -1, false, null),
            new Field("hv-battery-pack-a-discharge-energy-capacity", "kWh", 4, 3, 1, 1000, 0, 0, false, null),
            new Field("hv-battery-pack-b-discharge-energy-capacity", "kWh", 7, 3, 1, 1000, 0, 1, false, null),
            new Field("hv-battery-pack-c-discharge-energy-capacity", "kWh", 10, 3, 1, 1000, 0, 2, false, null),
            new Field("hv-battery-pack-d-discharge-energy-capacity", "kWh", 13, 3, 1, 1000, 0, 3, false, null),
            new Field("hv-battery-pack-e-discharge-energy-capacity", "kWh", 16, 3, 1, 1000, 0, 4, false, null),
            new Field("hv-battery-pack-f-discharge-energy-capacity", "kWh", 19, 3, 1, 1000, 0, 5, false, null),
            new Field("hv-battery-pack-g-discharge-energy-capacity", "kWh", 22, 3, 1, 1000, 0, 6, false, null),
            new Field("hv-battery-pack-h-discharge-energy-capacity", "kWh", 25, 3, 1, 1000, 0, 7, false, null),
        ]),
        [0xBA] = new(5,0x0,[
            new Field("hv-battery-continuous-rated-power-available", "%", 0, 1, 100, 255, 0, -1, false, null),
            new Field("hv-battery-continuous-charge-current-limit", "A", 1, 2, 1, 10, 0, -1, true, null),
            new Field("hv-battery-continuous-discharge-current-limit", "A", 3, 2, 1, 10, 0, -1, true, null),
        ]),
        [0xC5] = new(5,0x3,[
            new Field("low-pressure-fuel-pressure-a", "kPa", 1, 2, 79, 1000, 0, 0, false, null),
            new Field("low-pressure-fuel-pressure-b", "kPa", 3, 2, 79, 1000, 0, 1, false, null),
        ]),
        [0xB4] = new(10,0xFF,[
            new Field("hv-battery-temperature", "°C", 1, 1, 1, 1, -40, -1, false, null),
            new Field("hv-battery-pack-a-temperature", "°C", 2, 1, 1, 1, -40, 0, false, null),
            new Field("hv-battery-pack-b-temperature", "°C", 3, 1, 1, 1, -40, 1, false, null),
            new Field("hv-battery-pack-c-temperature", "°C", 4, 1, 1, 1, -40, 2, false, null),
            new Field("hv-battery-pack-d-temperature", "°C", 5, 1, 1, 1, -40, 3, false, null),
            new Field("hv-battery-pack-e-temperature", "°C", 6, 1, 1, 1, -40, 4, false, null),
            new Field("hv-battery-pack-f-temperature", "°C", 7, 1, 1, 1, -40, 5, false, null),
            new Field("hv-battery-pack-g-temperature", "°C", 8, 1, 1, 1, -40, 6, false, null),
            new Field("hv-battery-pack-h-temperature", "°C", 9, 1, 1, 1, -40, 7, false, null),
        ]),
        [0xB5] = new(19,0xFF,[
            new Field("hv-battery-current", "A", 1, 2, 1, 20, -1600, -1, false, null),
            new Field("hv-battery-pack-a-current", "A", 3, 2, 1, 20, -1600, 0, false, null),
            new Field("hv-battery-pack-b-current", "A", 5, 2, 1, 20, -1600, 1, false, null),
            new Field("hv-battery-pack-c-current", "A", 7, 2, 1, 20, -1600, 2, false, null),
            new Field("hv-battery-pack-d-current", "A", 9, 2, 1, 20, -1600, 3, false, null),
            new Field("hv-battery-pack-e-current", "A", 11, 2, 1, 20, -1600, 4, false, null),
            new Field("hv-battery-pack-f-current", "A", 13, 2, 1, 20, -1600, 5, false, null),
            new Field("hv-battery-pack-g-current", "A", 15, 2, 1, 20, -1600, 6, false, null),
            new Field("hv-battery-pack-h-current", "A", 17, 2, 1, 20, -1600, 7, false, null),
        ]),
        [0xB6] = new(19,0xFF,[
            new Field("hv-battery-voltage", "V", 1, 2, 1, 20, 0, -1, false, null),
            new Field("hv-battery-pack-a-voltage", "V", 3, 2, 1, 20, 0, 0, false, null),
            new Field("hv-battery-pack-b-voltage", "V", 5, 2, 1, 20, 0, 1, false, null),
            new Field("hv-battery-pack-c-voltage", "V", 7, 2, 1, 20, 0, 2, false, null),
            new Field("hv-battery-pack-d-voltage", "V", 9, 2, 1, 20, 0, 3, false, null),
            new Field("hv-battery-pack-e-voltage", "V", 11, 2, 1, 20, 0, 4, false, null),
            new Field("hv-battery-pack-f-voltage", "V", 13, 2, 1, 20, 0, 5, false, null),
            new Field("hv-battery-pack-g-voltage", "V", 15, 2, 1, 20, 0, 6, false, null),
            new Field("hv-battery-pack-h-voltage", "V", 17, 2, 1, 20, 0, 7, false, null),
        ]),
        [0xAE] = new(5,0x3,[
            new Field("evap-purge-pressure", "kPa", 1, 2, 1, 4000, 0, 0, true, null),
            new Field("evap-purge-pressure-wide", "kPa", 3, 2, 1, 500, 0, 1, true, null),
        ]),
        [0xB1] = new(6,0x3F,[
            new Field("compression-ignition-bank-1-short-term-fuel-trim", "%", 2, 1, 100, 128, -100, 2, false, null),
            new Field("compression-ignition-bank-1-long-term-fuel-trim", "%", 3, 1, 100, 128, -100, 3, false, null),
            new Field("compression-ignition-bank-2-short-term-fuel-trim", "%", 4, 1, 100, 128, -100, 4, false, null),
            new Field("compression-ignition-bank-2-long-term-fuel-trim", "%", 5, 1, 100, 128, -100, 5, false, null),
        ]),
        [0xC3] = new(3,0x3,[
            new Field("fuel-level-input-a", "%", 1, 1, 100, 255, 0, 0, false, null),
            new Field("fuel-level-input-b", "%", 2, 1, 100, 255, 0, 1, false, null),
        ]),
        [0xC4] = new(8,0x0,[
            new Field("exhaust-particulate-control-diagnostic-time", "s", 0, 4, 1, 1, 0, -1, false, null),
            new Field("exhaust-particulate-control-diagnostic-count", "count", 4, 4, 1, 1, 0, -1, false, null),
        ]),
        [0xC6] = new(8,0xF,[
            new Field("dpf-removal-blocked-engine-hours", "h", 2, 2, 1, 1, 0, 1, false, null),
            new Field("liquid-reagent-injection-failure-engine-hours", "h", 4, 2, 1, 1, 0, 2, false, null),
            new Field("particulate-control-monitoring-fault-engine-hours", "h", 6, 2, 1, 1, 0, 3, false, null),
        ]),
        [0xCE] = new(9,0x0F,[
            new Field("evap-c-vapor-pressure", "kPa", 1, 2, 1, 4000, 0, 0, true, null),
            new Field("evap-c-vapor-pressure-wide", "kPa", 3, 2, 1, 500, 0, 1, true, null),
            new Field("evap-d-vapor-pressure", "kPa", 5, 2, 1, 4000, 0, 2, true, null),
            new Field("evap-d-vapor-pressure-wide", "kPa", 7, 2, 1, 500, 0, 3, true, null),
        ]),
        [0xCF] = new(9,0x0F,[
            new Field("catalyst-temperature-a", "°C", 1, 2, 1, 10, -40, 0, false, null),
            new Field("catalyst-temperature-b", "°C", 3, 2, 1, 10, -40, 1, false, null),
            new Field("catalyst-temperature-c", "°C", 5, 2, 1, 10, -40, 2, false, null),
            new Field("catalyst-temperature-d", "°C", 7, 2, 1, 10, -40, 3, false, null),
        ]),
        [0xD0] = new(7,0x07,[
            new Field("distance-since-battery-health-update", "km", 1, 2, 1, 1, 0, 0, false, null),
            new Field("battery-remaining-reserve-energy", "kWh", 3, 2, 1, 10, 0, 1, false, null),
            new Field("battery-initial-reserve-energy", "kWh", 5, 2, 1, 10, 0, 2, false, null),
        ]),
        [0xD1] = new(4,0x00,[
            new Field("battery-charging-power-limit", "kW", 0, 2, 1, 20, 0, -1, false, null),
            new Field("battery-actual-charging-power", "kW", 2, 2, 1, 20, 0, -1, false, null),
        ]),
        [0xD2] = new(3,0x03,[
            new Field("state-of-certified-energy", "%", 1, 1, 100, 255, 0, 0, false, null),
            new Field("state-of-certified-range", "%", 2, 1, 100, 255, 0, 1, false, null),
        ]),
        [0xD4] = new(4,0x00,[
            new Field("battery-average-power-last-second", "kW", 0, 4, 36, 10000000, 0, -1, true, null),
        ]),
        [0xD9] = new(4,0x00,[
            new Field("battery-calculated-usable-energy", "kWh", 0, 4, 1, 1000, 0, -1, false, null),
        ]),
        [0xDA] = new(4,0x00,[
            new Field("battery-average-current-last-second", "A", 0, 4, 36, 10000, 0, -1, true, null),
        ]),
        [0xD3] = new(4,0x00,[
            new Field("engine-distance", "km", 0, 4, 1, 10, 0, -1, false, null),
        ]),
        [0xD5] = new(11,0x0F,[
            new Field("fuel-cell-system-voltage", "V", 1, 2, 1, 20, 0, 0, false, null),
            new Field("fuel-cell-fuel-rate", "g/s", 3, 2, 1, 2000, 0, 1, false, null),
            new Field("fuel-cell-average-current-last-second", "A", 5, 2, 72, 1000, 0, 2, false, null),
            new Field("fuel-cell-average-power-last-second", "kW", 7, 4, 36, 100000, 0, 3, false, null),
        ]),
        [0xD6] = new(2,0x00,[
            new Field("propulsion-active-trips-since-dtc-clear", "count", 0, 2, 1, 1, 0, -1, false, null),
        ]),
        [0xD7] = new(5,0x07,[
            new Field("def-doser-b-commanded-dosing", "%", 1, 1, 1, 2, 0, 0, false, null),
            new Field("def-doser-b-maximum-dosing-rate", "kg/h", 3, 2, 3, 10000, 0, 2, false, null),
        ]),
        [0xDC] = new(41,0x1F,[
            new Field("aecd-21-timer-1", "s", 1, 4, 1, 1, 0, 0, false, null),
            new Field("aecd-21-timer-2", "s", 5, 4, 1, 1, 0, 0, false, null),
            new Field("aecd-22-timer-1", "s", 9, 4, 1, 1, 0, 1, false, null),
            new Field("aecd-22-timer-2", "s", 13, 4, 1, 1, 0, 1, false, null),
            new Field("aecd-23-timer-1", "s", 17, 4, 1, 1, 0, 2, false, null),
            new Field("aecd-23-timer-2", "s", 21, 4, 1, 1, 0, 2, false, null),
            new Field("aecd-24-timer-1", "s", 25, 4, 1, 1, 0, 3, false, null),
            new Field("aecd-24-timer-2", "s", 29, 4, 1, 1, 0, 3, false, null),
            new Field("aecd-25-timer-1", "s", 33, 4, 1, 1, 0, 4, false, null),
            new Field("aecd-25-timer-2", "s", 37, 4, 1, 1, 0, 4, false, null),
        ]),
        [0xC9] = new(17,0xFF,[
            new Field("oxygen-concentration-bank-1-sensor-5", "%", 1, 2, 100, 65535, 0, 0, false, null),
            new Field("oxygen-concentration-bank-1-sensor-6", "%", 3, 2, 100, 65535, 0, 1, false, null),
            new Field("oxygen-concentration-bank-2-sensor-5", "%", 5, 2, 100, 65535, 0, 2, false, null),
            new Field("oxygen-concentration-bank-2-sensor-6", "%", 7, 2, 100, 65535, 0, 3, false, null),
            new Field("oxygen-lambda-bank-1-sensor-5", "ratio", 9, 2, 1, 8192, 0, 4, false, null),
            new Field("oxygen-lambda-bank-1-sensor-6", "ratio", 11, 2, 1, 8192, 0, 5, false, null),
            new Field("oxygen-lambda-bank-2-sensor-5", "ratio", 13, 2, 1, 8192, 0, 6, false, null),
            new Field("oxygen-lambda-bank-2-sensor-6", "ratio", 15, 2, 1, 8192, 0, 7, false, null),
        ]),
        [0xCB] = new(5,0x03,[
            new Field("exhaust-pressure-bank-1-sensor-2", "kPa", 1, 2, 1, 100, 0, 0, false, null),
            new Field("exhaust-pressure-bank-2-sensor-2", "kPa", 3, 2, 1, 100, 0, 1, false, null),
        ]),
        [0xCC] = new(17,0xFF,[
            new Field("electric-motor-a-speed", "rpm", 1, 2, 1, 1, 0, 0, true, null),
            new Field("electric-motor-b-speed", "rpm", 3, 2, 1, 1, 0, 1, true, null),
            new Field("electric-motor-c-speed", "rpm", 5, 2, 1, 1, 0, 2, true, null),
            new Field("electric-motor-d-speed", "rpm", 7, 2, 1, 1, 0, 3, true, null),
            new Field("electric-motor-e-speed", "rpm", 9, 2, 1, 1, 0, 4, true, null),
            new Field("electric-motor-f-speed", "rpm", 11, 2, 1, 1, 0, 5, true, null),
            new Field("electric-motor-g-speed", "rpm", 13, 2, 1, 1, 0, 6, true, null),
            new Field("electric-motor-h-speed", "rpm", 15, 2, 1, 1, 0, 7, true, null),
        ]),
        [0xCD] = new(17,0xFF,[
            new Field("electric-motor-a-torque", "N·m", 1, 2, 1, 1, 0, 0, true, null),
            new Field("electric-motor-b-torque", "N·m", 3, 2, 1, 1, 0, 1, true, null),
            new Field("electric-motor-c-torque", "N·m", 5, 2, 1, 1, 0, 2, true, null),
            new Field("electric-motor-d-torque", "N·m", 7, 2, 1, 1, 0, 3, true, null),
            new Field("electric-motor-e-torque", "N·m", 9, 2, 1, 1, 0, 4, true, null),
            new Field("electric-motor-f-torque", "N·m", 11, 2, 1, 1, 0, 5, true, null),
            new Field("electric-motor-g-torque", "N·m", 13, 2, 1, 1, 0, 6, true, null),
            new Field("electric-motor-h-torque", "N·m", 15, 2, 1, 1, 0, 7, true, null),
        ]),
        [0xC7] = new(2,0x00,[
            new Field("distance-since-module-reflash-or-replacement", "km", 0, 2, 1, 1, 0, -1, false, null),
        ]),
        [0xAF] = new(2,0x00,[
            new Field("commanded-fresh-air-flow", "kg/h", 0, 2, 1, 20, 0, -1, false, null),
        ]),
        [0xAA] = new(1,0x00,[
            new Field("vehicle-current-speed-limit", "km/h", 0, 1, 1, 1, 0, -1, false, null),
        ]),
        [0x9A] = new(6,0x0F,[
            new Field("hybrid-ev-battery-system-voltage", "V", 2, 2, 1, 64, 0, 1, false, null),
            new Field("hybrid-ev-battery-system-current", "A", 4, 2, 1, 10, 0, 2, true, null),
        ]),
        [0xA1] = new(9,0xFF,[
            new Field("corrected-nox-concentration-bank-1-sensor-1", "ppm", 1, 2, 1, 1, 0, 0, false, null),
            new Field("corrected-nox-concentration-bank-1-sensor-2", "ppm", 3, 2, 1, 1, 0, 1, false, null),
            new Field("corrected-nox-concentration-bank-2-sensor-1", "ppm", 5, 2, 1, 1, 0, 2, false, null),
            new Field("corrected-nox-concentration-bank-2-sensor-2", "ppm", 7, 2, 1, 1, 0, 3, false, null),
        ]),
        [0xA7] = new(9,0xFF,[
            new Field("nox-concentration-bank-1-sensor-3", "ppm", 1, 2, 1, 1, 0, 0, false, null),
            new Field("nox-concentration-bank-1-sensor-4", "ppm", 3, 2, 1, 1, 0, 1, false, null),
            new Field("nox-concentration-bank-2-sensor-3", "ppm", 5, 2, 1, 1, 0, 2, false, null),
            new Field("nox-concentration-bank-2-sensor-4", "ppm", 7, 2, 1, 1, 0, 3, false, null),
        ]),
        [0xA8] = new(9,0xFF,[
            new Field("corrected-nox-concentration-bank-1-sensor-3", "ppm", 1, 2, 1, 1, 0, 0, false, null),
            new Field("corrected-nox-concentration-bank-1-sensor-4", "ppm", 3, 2, 1, 1, 0, 1, false, null),
            new Field("corrected-nox-concentration-bank-2-sensor-3", "ppm", 5, 2, 1, 1, 0, 2, false, null),
            new Field("corrected-nox-concentration-bank-2-sensor-4", "ppm", 7, 2, 1, 1, 0, 3, false, null),
        ]),
    };
    internal static int? Width(int pid)=>Definitions.TryGetValue(pid,out var definition)?definition.Width:null;
    internal static IReadOnlyList<Signal>? DecodeData(int pid,ReadOnlySpan<byte> data)
    {
        if(!Definitions.TryGetValue(pid,out var definition)||data.Length!=definition.Width)return null;
        if(definition.SupportMask!=0&&(data[0]&~definition.SupportMask)!=0)return null;
        // SAE J1979DA_201110 B121: friction torque cannot be negative.
        if(pid==0x8E&&data[0]<125)return null;
        if(pid==0x88&&((data[0]&0x70)!=0||((data[0]&0x80)==0&&(data[0]&0x0F)!=0)))return null;
        if((pid==0x90&&(data[0]&0x80)!=0)||(pid==0x91&&(data[0]&0xF0)!=0))return null;
        if(pid==0x8F&&((data[1]&0xFC)!=0||(data[4]&0xFC)!=0))return null;
        if((pid is 0x94 or 0xC6)&&(data[1]&0x80)!=0)return null;
        // Match categorical admission for mixed measurements and states.
        if((pid==0x70&&(data[9]&0xF0)!=0)||(pid==0x71&&(data[5]&0xF0)!=0)||
            (pid==0x8B&&(data[1]&0xF0)!=0))return null;
        int alternate=pid==0x6B?4:pid==0x6F?2:0;
        if(alternate!=0&&(data[0]&(data[0]>>alternate)&((1<<alternate)-1))!=0)return null;
        var result=new List<Signal>();
        foreach(var field in definition.Fields){
            int multiplier=field.Multiplier;
            if(alternate!=0){
                if((data[0]&(1<<(field.Bit+alternate)))!=0)multiplier=pid==0x6B?4:8;
                else if((data[0]&(1<<field.Bit))==0)continue;
            }else if(field.Bit>=0&&(data[0]&(1<<field.Bit))==0)continue;
            // No current result is not a measured zero or concentration.
            if((pid is 0x83 or 0xA1 or 0xA7 or 0xA8)&&(data[0]&(1<<(field.Bit+4)))!=0)continue;
            long raw=0;
            for(int i=field.Offset;i<field.Offset+field.Width;i++)raw=(raw<<8)|data[i];
            // A4 gear code is the upper nibble of B, not a directional indication.
            if(pid==0xA4&&field.Offset==1)raw>>=4;
            if(raw==field.Unavailable)continue;
            long encoded=field.Signed&&raw>=(1L<<(field.Width*8-1))?
                raw-(1L<<(field.Width*8)):raw;
            result.Add(new(pid,field.Name,field.Unit,(double)encoded*multiplier/field.Divisor+field.Bias,raw));
        }
        return result.AsReadOnly();
    }

    internal static IReadOnlyList<Signal>? DecodeResponse(ReadOnlySpan<byte> request,ReadOnlySpan<byte> response)
    {
        if(request.Length!=2||request[0]!=1||response.Length<2||response[0]!=0x41||response[1]!=request[1])return null;
        return DecodeData(request[1],response[2..]);
    }

    internal static IReadOnlyList<Signal>? TryRaw(string requestHex,string? responseHex,string status)
    {
        if(status is not ("RAW" or "PASSED")||requestHex.Length!=4||!requestHex.StartsWith("01",StringComparison.Ordinal)||
            !byte.TryParse(requestHex.AsSpan(2),NumberStyles.HexNumber,CultureInfo.InvariantCulture,out var pid)||
            Width(pid) is not int width||responseHex is null||responseHex.Length!=4+width*2)return null;
        try{return DecodeResponse(Convert.FromHexString(requestHex),Convert.FromHexString(responseHex));}
        catch(FormatException){return null;}
    }

    internal static Record? TryRecord(string requestHex,string? responseHex,string status)
    {
        var signals=TryRaw(requestHex,responseHex,status);
        return signals is null?null:new(requestHex,signals);
    }

    internal static object Evidence(Record record)=>new {request_hex=record.RequestHex,
        signals=record.Signals.Select(s=>new{pid=s.Pid,name=s.Name,unit=s.Unit,
            number=s.Number,raw_encoded=s.RawEncoded})};

    internal static string Format(IReadOnlyList<Signal> signals)=>signals.Count==0?"No supported signal in record":
        string.Join("; ",signals.Select(s=>$"{s.Name}={s.Number.ToString("0.######",CultureInfo.InvariantCulture)} {s.Unit}"));
}
