package com.camarodiag.gen5.data.obd

/** Multi-signal classic Mode 01, explicit historical J1979DA definitions.
 * Unsupported sensor slots and unknown revisions do not become measurements.
 * Field identities deliberately avoid inferring bank layout for narrow/wideband
 * oxygen sensor ordinals. No Mode 02 or J1979-2 applicability is inferred. */
object ObdJ1979MultiSignal {
    private data class Field(val name:String,val unit:String,val offset:Int,
        val width:Int,val multiplier:Int,val divisor:Int,val bias:Int,val bit:Int,
        val signed:Boolean,val unavailable:Long?)
    private data class Definition(val width:Int,val supportMask:Int,val fields:List<Field>)
    data class Signal(val pid:Int,val name:String,val unit:String,val number:Double,val rawEncoded:Long)

    private val definitions = mapOf(
        0x14 to Definition(2,0x00,listOf(
            Field("o2-sensor-1-voltage", "V", 0, 1, 1, 200, 0, -1, false, null),
            Field("o2-sensor-1-short-term-trim", "%", 1, 1, 100, 128, -100, -1, false, 255L),
        )),
        0x15 to Definition(2,0x00,listOf(
            Field("o2-sensor-2-voltage", "V", 0, 1, 1, 200, 0, -1, false, null),
            Field("o2-sensor-2-short-term-trim", "%", 1, 1, 100, 128, -100, -1, false, 255L),
        )),
        0x16 to Definition(2,0x00,listOf(
            Field("o2-sensor-3-voltage", "V", 0, 1, 1, 200, 0, -1, false, null),
            Field("o2-sensor-3-short-term-trim", "%", 1, 1, 100, 128, -100, -1, false, 255L),
        )),
        0x17 to Definition(2,0x00,listOf(
            Field("o2-sensor-4-voltage", "V", 0, 1, 1, 200, 0, -1, false, null),
            Field("o2-sensor-4-short-term-trim", "%", 1, 1, 100, 128, -100, -1, false, 255L),
        )),
        0x18 to Definition(2,0x00,listOf(
            Field("o2-sensor-5-voltage", "V", 0, 1, 1, 200, 0, -1, false, null),
            Field("o2-sensor-5-short-term-trim", "%", 1, 1, 100, 128, -100, -1, false, 255L),
        )),
        0x19 to Definition(2,0x00,listOf(
            Field("o2-sensor-6-voltage", "V", 0, 1, 1, 200, 0, -1, false, null),
            Field("o2-sensor-6-short-term-trim", "%", 1, 1, 100, 128, -100, -1, false, 255L),
        )),
        0x1A to Definition(2,0x00,listOf(
            Field("o2-sensor-7-voltage", "V", 0, 1, 1, 200, 0, -1, false, null),
            Field("o2-sensor-7-short-term-trim", "%", 1, 1, 100, 128, -100, -1, false, 255L),
        )),
        0x1B to Definition(2,0x00,listOf(
            Field("o2-sensor-8-voltage", "V", 0, 1, 1, 200, 0, -1, false, null),
            Field("o2-sensor-8-short-term-trim", "%", 1, 1, 100, 128, -100, -1, false, 255L),
        )),
        0x24 to Definition(4,0x00,listOf(
            Field("wideband-o2-sensor-1-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, null),
            Field("wideband-o2-sensor-1-voltage", "V", 2, 2, 1, 8192, 0, -1, false, null),
        )),
        0x25 to Definition(4,0x00,listOf(
            Field("wideband-o2-sensor-2-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, null),
            Field("wideband-o2-sensor-2-voltage", "V", 2, 2, 1, 8192, 0, -1, false, null),
        )),
        0x26 to Definition(4,0x00,listOf(
            Field("wideband-o2-sensor-3-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, null),
            Field("wideband-o2-sensor-3-voltage", "V", 2, 2, 1, 8192, 0, -1, false, null),
        )),
        0x27 to Definition(4,0x00,listOf(
            Field("wideband-o2-sensor-4-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, null),
            Field("wideband-o2-sensor-4-voltage", "V", 2, 2, 1, 8192, 0, -1, false, null),
        )),
        0x28 to Definition(4,0x00,listOf(
            Field("wideband-o2-sensor-5-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, null),
            Field("wideband-o2-sensor-5-voltage", "V", 2, 2, 1, 8192, 0, -1, false, null),
        )),
        0x29 to Definition(4,0x00,listOf(
            Field("wideband-o2-sensor-6-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, null),
            Field("wideband-o2-sensor-6-voltage", "V", 2, 2, 1, 8192, 0, -1, false, null),
        )),
        0x2A to Definition(4,0x00,listOf(
            Field("wideband-o2-sensor-7-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, null),
            Field("wideband-o2-sensor-7-voltage", "V", 2, 2, 1, 8192, 0, -1, false, null),
        )),
        0x2B to Definition(4,0x00,listOf(
            Field("wideband-o2-sensor-8-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, null),
            Field("wideband-o2-sensor-8-voltage", "V", 2, 2, 1, 8192, 0, -1, false, null),
        )),
        0x34 to Definition(4,0x00,listOf(
            Field("wideband-o2-sensor-1-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, null),
            Field("wideband-o2-sensor-1-current", "mA", 2, 2, 1, 256, -128, -1, false, null),
        )),
        0x35 to Definition(4,0x00,listOf(
            Field("wideband-o2-sensor-2-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, null),
            Field("wideband-o2-sensor-2-current", "mA", 2, 2, 1, 256, -128, -1, false, null),
        )),
        0x36 to Definition(4,0x00,listOf(
            Field("wideband-o2-sensor-3-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, null),
            Field("wideband-o2-sensor-3-current", "mA", 2, 2, 1, 256, -128, -1, false, null),
        )),
        0x37 to Definition(4,0x00,listOf(
            Field("wideband-o2-sensor-4-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, null),
            Field("wideband-o2-sensor-4-current", "mA", 2, 2, 1, 256, -128, -1, false, null),
        )),
        0x38 to Definition(4,0x00,listOf(
            Field("wideband-o2-sensor-5-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, null),
            Field("wideband-o2-sensor-5-current", "mA", 2, 2, 1, 256, -128, -1, false, null),
        )),
        0x39 to Definition(4,0x00,listOf(
            Field("wideband-o2-sensor-6-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, null),
            Field("wideband-o2-sensor-6-current", "mA", 2, 2, 1, 256, -128, -1, false, null),
        )),
        0x3A to Definition(4,0x00,listOf(
            Field("wideband-o2-sensor-7-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, null),
            Field("wideband-o2-sensor-7-current", "mA", 2, 2, 1, 256, -128, -1, false, null),
        )),
        0x3B to Definition(4,0x00,listOf(
            Field("wideband-o2-sensor-8-equivalence-ratio", "ratio", 0, 2, 1, 32768, 0, -1, false, null),
            Field("wideband-o2-sensor-8-current", "mA", 2, 2, 1, 256, -128, -1, false, null),
        )),
        0x64 to Definition(5,0x00,listOf(
            Field("engine-torque-idle", "%", 0, 1, 1, 1, -125, -1, false, null),
            Field("engine-torque-point-2", "%", 1, 1, 1, 1, -125, -1, false, null),
            Field("engine-torque-point-3", "%", 2, 1, 1, 1, -125, -1, false, null),
            Field("engine-torque-point-4", "%", 3, 1, 1, 1, -125, -1, false, null),
            Field("engine-torque-point-5", "%", 4, 1, 1, 1, -125, -1, false, null),
        )),
        0x66 to Definition(5,0x03,listOf(
            Field("maf-a", "g/s", 1, 2, 1, 32, 0, 0, false, null),
            Field("maf-b", "g/s", 3, 2, 1, 32, 0, 1, false, null),
        )),
        0x67 to Definition(3,0x03,listOf(
            Field("coolant-1", "degC", 1, 1, 1, 1, -40, 0, false, null),
            Field("coolant-2", "degC", 2, 1, 1, 1, -40, 1, false, null),
        )),
        0x68 to Definition(7,0x3F,listOf(
            Field("intake-temperature-bank-1-sensor-1", "degC", 1, 1, 1, 1, -40, 0, false, null),
            Field("intake-temperature-bank-1-sensor-2", "degC", 2, 1, 1, 1, -40, 1, false, null),
            Field("intake-temperature-bank-1-sensor-3", "degC", 3, 1, 1, 1, -40, 2, false, null),
            Field("intake-temperature-bank-2-sensor-1", "degC", 4, 1, 1, 1, -40, 3, false, null),
            Field("intake-temperature-bank-2-sensor-2", "degC", 5, 1, 1, 1, -40, 4, false, null),
            Field("intake-temperature-bank-2-sensor-3", "degC", 6, 1, 1, 1, -40, 5, false, null),
        )),
        0x69 to Definition(7,0x3F,listOf(
            Field("egr-a-command", "%", 1, 1, 100, 255, 0, 0, false, null),
            Field("egr-a-actual", "%", 2, 1, 100, 255, 0, 1, false, null),
            Field("egr-a-error", "%", 3, 1, 100, 128, -100, 2, false, null),
            Field("egr-b-command", "%", 4, 1, 100, 255, 0, 3, false, null),
            Field("egr-b-actual", "%", 5, 1, 100, 255, 0, 4, false, null),
            Field("egr-b-error", "%", 6, 1, 100, 128, -100, 5, false, null),
        )),
        0x6A to Definition(5,0x0F,listOf(
            Field("diesel-intake-a-command", "%", 1, 1, 100, 255, 0, 0, false, null),
            Field("diesel-intake-a-actual", "%", 2, 1, 100, 255, 0, 1, false, null),
            Field("diesel-intake-b-command", "%", 3, 1, 100, 255, 0, 2, false, null),
            Field("diesel-intake-b-actual", "%", 4, 1, 100, 255, 0, 3, false, null),
        )),
        0x6C to Definition(5,0x0F,listOf(
            Field("throttle-a-command", "%", 1, 1, 100, 255, 0, 0, false, null),
            Field("throttle-a-actual", "%", 2, 1, 100, 255, 0, 1, false, null),
            Field("throttle-b-command", "%", 3, 1, 100, 255, 0, 2, false, null),
            Field("throttle-b-actual", "%", 4, 1, 100, 255, 0, 3, false, null),
        )),
        0x6D to Definition(11,0x3F,listOf(
            Field("fuel-rail-a-command", "kPa", 1, 2, 10, 1, 0, 0, false, null),
            Field("fuel-rail-a-pressure", "kPa", 3, 2, 10, 1, 0, 1, false, null),
            Field("fuel-rail-a-temperature", "degC", 5, 1, 1, 1, -40, 2, false, null),
            Field("fuel-rail-b-command", "kPa", 6, 2, 10, 1, 0, 3, false, null),
            Field("fuel-rail-b-pressure", "kPa", 8, 2, 10, 1, 0, 4, false, null),
            Field("fuel-rail-b-temperature", "degC", 10, 1, 1, 1, -40, 5, false, null),
        )),
        0x6E to Definition(9,0x0F,listOf(
            Field("injection-pressure-a-command", "kPa", 1, 2, 10, 1, 0, 0, false, null),
            Field("injection-pressure-a-actual", "kPa", 3, 2, 10, 1, 0, 1, false, null),
            Field("injection-pressure-b-command", "kPa", 5, 2, 10, 1, 0, 2, false, null),
            Field("injection-pressure-b-actual", "kPa", 7, 2, 10, 1, 0, 3, false, null),
        )),
        0x70 to Definition(10,0x3F,listOf(
            Field("boost-a-command", "kPa", 1, 2, 1, 32, 0, 0, false, null),
            Field("boost-a-actual", "kPa", 3, 2, 1, 32, 0, 1, false, null),
            Field("boost-b-command", "kPa", 5, 2, 1, 32, 0, 3, false, null),
            Field("boost-b-actual", "kPa", 7, 2, 1, 32, 0, 4, false, null),
        )),
        0x71 to Definition(6,0x3F,listOf(
            Field("vgt-a-command", "%", 1, 1, 100, 255, 0, 0, false, null),
            Field("vgt-a-actual", "%", 2, 1, 100, 255, 0, 1, false, null),
            Field("vgt-b-command", "%", 3, 1, 100, 255, 0, 3, false, null),
            Field("vgt-b-actual", "%", 4, 1, 100, 255, 0, 4, false, null),
        )),
        0x72 to Definition(5,0x0F,listOf(
            Field("wastegate-a-command", "%", 1, 1, 100, 255, 0, 0, false, null),
            Field("wastegate-a-actual", "%", 2, 1, 100, 255, 0, 1, false, null),
            Field("wastegate-b-command", "%", 3, 1, 100, 255, 0, 2, false, null),
            Field("wastegate-b-actual", "%", 4, 1, 100, 255, 0, 3, false, null),
        )),
        0x73 to Definition(5,0x03,listOf(
            Field("exhaust-pressure-bank-1", "kPa", 1, 2, 1, 100, 0, 0, false, null),
            Field("exhaust-pressure-bank-2", "kPa", 3, 2, 1, 100, 0, 1, false, null),
        )),
        0x74 to Definition(5,0x03,listOf(
            Field("turbo-a-rpm", "rpm", 1, 2, 10, 1, 0, 0, false, null),
            Field("turbo-b-rpm", "rpm", 3, 2, 10, 1, 0, 1, false, null),
        )),
        0x75 to Definition(7,0x0F,listOf(
            Field("turbo-a-compressor-inlet", "degC", 1, 1, 1, 1, -40, 0, false, null),
            Field("turbo-a-compressor-outlet", "degC", 2, 1, 1, 1, -40, 1, false, null),
            Field("turbo-a-turbine-inlet", "degC", 3, 2, 1, 10, -40, 2, false, null),
            Field("turbo-a-turbine-outlet", "degC", 5, 2, 1, 10, -40, 3, false, null),
        )),
        0x76 to Definition(7,0x0F,listOf(
            Field("turbo-b-compressor-inlet", "degC", 1, 1, 1, 1, -40, 0, false, null),
            Field("turbo-b-compressor-outlet", "degC", 2, 1, 1, 1, -40, 1, false, null),
            Field("turbo-b-turbine-inlet", "degC", 3, 2, 1, 10, -40, 2, false, null),
            Field("turbo-b-turbine-outlet", "degC", 5, 2, 1, 10, -40, 3, false, null),
        )),
        0x77 to Definition(5,0x0F,listOf(
            Field("charge-air-temperature-bank-1-sensor-1", "degC", 1, 1, 1, 1, -40, 0, false, null),
            Field("charge-air-temperature-bank-1-sensor-2", "degC", 2, 1, 1, 1, -40, 1, false, null),
            Field("charge-air-temperature-bank-2-sensor-1", "degC", 3, 1, 1, 1, -40, 2, false, null),
            Field("charge-air-temperature-bank-2-sensor-2", "degC", 4, 1, 1, 1, -40, 3, false, null),
        )),
        0x78 to Definition(9,0x0F,listOf(
            Field("egt-bank-1-sensor-1", "degC", 1, 2, 1, 10, -40, 0, false, null),
            Field("egt-bank-1-sensor-2", "degC", 3, 2, 1, 10, -40, 1, false, null),
            Field("egt-bank-1-sensor-3", "degC", 5, 2, 1, 10, -40, 2, false, null),
            Field("egt-bank-1-sensor-4", "degC", 7, 2, 1, 10, -40, 3, false, null),
        )),
        0x79 to Definition(9,0x0F,listOf(
            Field("egt-bank-2-sensor-1", "degC", 1, 2, 1, 10, -40, 0, false, null),
            Field("egt-bank-2-sensor-2", "degC", 3, 2, 1, 10, -40, 1, false, null),
            Field("egt-bank-2-sensor-3", "degC", 5, 2, 1, 10, -40, 2, false, null),
            Field("egt-bank-2-sensor-4", "degC", 7, 2, 1, 10, -40, 3, false, null),
        )),
        0x7A to Definition(7,0x07,listOf(
            Field("dpf-bank-1-delta", "kPa", 1, 2, 1, 100, 0, 0, true, null),
            Field("dpf-bank-1-inlet", "kPa", 3, 2, 1, 100, 0, 1, false, null),
            Field("dpf-bank-1-outlet", "kPa", 5, 2, 1, 100, 0, 2, false, null),
        )),
        0x7B to Definition(7,0x07,listOf(
            Field("dpf-bank-2-delta", "kPa", 1, 2, 1, 100, 0, 0, true, null),
            Field("dpf-bank-2-inlet", "kPa", 3, 2, 1, 100, 0, 1, false, null),
            Field("dpf-bank-2-outlet", "kPa", 5, 2, 1, 100, 0, 2, false, null),
        )),
        0x7C to Definition(9,0x0F,listOf(
            Field("dpf-bank-1-inlet-temperature", "degC", 1, 2, 1, 10, -40, 0, false, null),
            Field("dpf-bank-1-outlet-temperature", "degC", 3, 2, 1, 10, -40, 1, false, null),
            Field("dpf-bank-2-inlet-temperature", "degC", 5, 2, 1, 10, -40, 2, false, null),
            Field("dpf-bank-2-outlet-temperature", "degC", 7, 2, 1, 10, -40, 3, false, null),
        )),
        0x7F to Definition(13,0x07,listOf(
            Field("engine-total-runtime", "s", 1, 4, 1, 1, 0, 0, false, null),
            Field("engine-idle-runtime", "s", 5, 4, 1, 1, 0, 1, false, null),
            Field("engine-pto-runtime", "s", 9, 4, 1, 1, 0, 2, false, null),
        )),
        0x98 to Definition(9,0x0F,listOf(
            Field("egt-bank-1-sensor-5", "degC", 1, 2, 1, 10, -40, 0, false, null),
            Field("egt-bank-1-sensor-6", "degC", 3, 2, 1, 10, -40, 1, false, null),
            Field("egt-bank-1-sensor-7", "degC", 5, 2, 1, 10, -40, 2, false, null),
            Field("egt-bank-1-sensor-8", "degC", 7, 2, 1, 10, -40, 3, false, null),
        )),
        0x99 to Definition(9,0x0F,listOf(
            Field("egt-bank-2-sensor-5", "degC", 1, 2, 1, 10, -40, 0, false, null),
            Field("egt-bank-2-sensor-6", "degC", 3, 2, 1, 10, -40, 1, false, null),
            Field("egt-bank-2-sensor-7", "degC", 5, 2, 1, 10, -40, 2, false, null),
            Field("egt-bank-2-sensor-8", "degC", 7, 2, 1, 10, -40, 3, false, null),
        )),
        0x6B to Definition(5,0xFF,listOf(
            Field("egr-temperature-a", "degC", 1, 1, 1, 1, -40, 0, false, null),
            Field("egr-temperature-c", "degC", 2, 1, 1, 1, -40, 1, false, null),
            Field("egr-temperature-b", "degC", 3, 1, 1, 1, -40, 2, false, null),
            Field("egr-temperature-d", "degC", 4, 1, 1, 1, -40, 3, false, null),
        )),
        0x6F to Definition(3,0x0F,listOf(
            Field("compressor-inlet-pressure-a", "kPa", 1, 1, 1, 1, 0, 0, false, null),
            Field("compressor-inlet-pressure-b", "kPa", 2, 1, 1, 1, 0, 1, false, null),
        )),
        0x81 to Definition(41,0x1F,listOf(
            Field("aecd-1-timer-1", "s", 1, 4, 1, 1, 0, 0, false, null),
            Field("aecd-1-timer-2", "s", 5, 4, 1, 1, 0, 0, false, null),
            Field("aecd-2-timer-1", "s", 9, 4, 1, 1, 0, 1, false, null),
            Field("aecd-2-timer-2", "s", 13, 4, 1, 1, 0, 1, false, null),
            Field("aecd-3-timer-1", "s", 17, 4, 1, 1, 0, 2, false, null),
            Field("aecd-3-timer-2", "s", 21, 4, 1, 1, 0, 2, false, null),
            Field("aecd-4-timer-1", "s", 25, 4, 1, 1, 0, 3, false, null),
            Field("aecd-4-timer-2", "s", 29, 4, 1, 1, 0, 3, false, null),
            Field("aecd-5-timer-1", "s", 33, 4, 1, 1, 0, 4, false, null),
            Field("aecd-5-timer-2", "s", 37, 4, 1, 1, 0, 4, false, null),
        )),
        0x82 to Definition(41,0x1F,listOf(
            Field("aecd-6-timer-1", "s", 1, 4, 1, 1, 0, 0, false, null),
            Field("aecd-6-timer-2", "s", 5, 4, 1, 1, 0, 0, false, null),
            Field("aecd-7-timer-1", "s", 9, 4, 1, 1, 0, 1, false, null),
            Field("aecd-7-timer-2", "s", 13, 4, 1, 1, 0, 1, false, null),
            Field("aecd-8-timer-1", "s", 17, 4, 1, 1, 0, 2, false, null),
            Field("aecd-8-timer-2", "s", 21, 4, 1, 1, 0, 2, false, null),
            Field("aecd-9-timer-1", "s", 25, 4, 1, 1, 0, 3, false, null),
            Field("aecd-9-timer-2", "s", 29, 4, 1, 1, 0, 3, false, null),
            Field("aecd-10-timer-1", "s", 33, 4, 1, 1, 0, 4, false, null),
            Field("aecd-10-timer-2", "s", 37, 4, 1, 1, 0, 4, false, null),
        )),
        0x83 to Definition(9,0xFF,listOf(
            Field("nox-bank-1-sensor-1", "ppm", 1, 2, 1, 1, 0, 0, false, null),
            Field("nox-bank-1-sensor-2", "ppm", 3, 2, 1, 1, 0, 1, false, null),
            Field("nox-bank-2-sensor-1", "ppm", 5, 2, 1, 1, 0, 2, false, null),
            Field("nox-bank-2-sensor-2", "ppm", 7, 2, 1, 1, 0, 3, false, null),
        )),
        0x84 to Definition(1,0x00,listOf(
            Field("intake-manifold-surface-temperature", "degC", 0, 1, 1, 1, -40, -1, false, null),
        )),
        0x85 to Definition(10,0x0F,listOf(
            Field("reagent-consumption", "L/h", 1, 2, 1, 200, 0, 0, false, null),
            Field("reagent-demand", "L/h", 3, 2, 1, 200, 0, 1, false, null),
            Field("reagent-level", "%", 5, 1, 100, 255, 0, 2, false, null),
            Field("nox-warning-runtime", "s", 6, 4, 1, 1, 0, 3, false, null),
        )),
        // J1979DA_201110 B113, independently supported PM mass concentration sensors.
        0x86 to Definition(5,0x03,listOf(
            Field("pm-mass-concentration-bank-1-sensor-1", "mg/m3", 1, 2, 1, 80, 0, 0, false, null),
            Field("pm-mass-concentration-bank-2-sensor-1", "mg/m3", 3, 2, 1, 80, 0, 1, false, null),
        )),
        0x87 to Definition(5,0x03,listOf(
            Field("manifold-pressure-a", "kPa", 1, 2, 1, 32, 0, 0, false, null),
            Field("manifold-pressure-b", "kPa", 3, 2, 1, 32, 0, 1, false, null),
        )),
        // J1979DA_201110 B115; rolling SCR history, not vehicle odometer.
        0x88 to Definition(13,0x00,listOf(
            Field("scr-current-active-distance", "km", 3, 2, 1, 1, 0, -1, false, null),
            Field("scr-current-total-distance", "km", 5, 2, 1, 1, 0, -1, false, null),
            Field("scr-history-2-active-distance", "km", 7, 2, 1, 1, 0, -1, false, null),
            Field("scr-history-3-active-distance", "km", 9, 2, 1, 1, 0, -1, false, null),
            Field("scr-history-4-active-distance", "km", 11, 2, 1, 1, 0, -1, false, null),
        )),
        0x89 to Definition(41,0x1F,listOf(
            Field("aecd-11-timer-1", "s", 1, 4, 1, 1, 0, 0, false, null),
            Field("aecd-11-timer-2", "s", 5, 4, 1, 1, 0, 0, false, null),
            Field("aecd-12-timer-1", "s", 9, 4, 1, 1, 0, 1, false, null),
            Field("aecd-12-timer-2", "s", 13, 4, 1, 1, 0, 1, false, null),
            Field("aecd-13-timer-1", "s", 17, 4, 1, 1, 0, 2, false, null),
            Field("aecd-13-timer-2", "s", 21, 4, 1, 1, 0, 2, false, null),
            Field("aecd-14-timer-1", "s", 25, 4, 1, 1, 0, 3, false, null),
            Field("aecd-14-timer-2", "s", 29, 4, 1, 1, 0, 3, false, null),
            Field("aecd-15-timer-1", "s", 33, 4, 1, 1, 0, 4, false, null),
            Field("aecd-15-timer-2", "s", 37, 4, 1, 1, 0, 4, false, null),
        )),
        0x8A to Definition(41,0x1F,listOf(
            Field("aecd-16-timer-1", "s", 1, 4, 1, 1, 0, 0, false, null),
            Field("aecd-16-timer-2", "s", 5, 4, 1, 1, 0, 0, false, null),
            Field("aecd-17-timer-1", "s", 9, 4, 1, 1, 0, 1, false, null),
            Field("aecd-17-timer-2", "s", 13, 4, 1, 1, 0, 1, false, null),
            Field("aecd-18-timer-1", "s", 17, 4, 1, 1, 0, 2, false, null),
            Field("aecd-18-timer-2", "s", 21, 4, 1, 1, 0, 2, false, null),
            Field("aecd-19-timer-1", "s", 25, 4, 1, 1, 0, 3, false, null),
            Field("aecd-19-timer-2", "s", 29, 4, 1, 1, 0, 3, false, null),
            Field("aecd-20-timer-1", "s", 33, 4, 1, 1, 0, 4, false, null),
            Field("aecd-20-timer-2", "s", 37, 4, 1, 1, 0, 4, false, null),
        )),
        0x8B to Definition(7,0x7F,listOf(
            Field("dpf-regeneration-trigger", "%", 2, 1, 100, 255, 0, 4, false, null),
            Field("dpf-regeneration-interval", "min", 3, 2, 1, 1, 0, 5, false, null),
            Field("dpf-regeneration-distance", "km", 5, 2, 1, 1, 0, 6, false, null),
        )),
        0x8C to Definition(17,0xFF,listOf(
            Field("oxygen-concentration-bank-1-sensor-1", "%", 1, 2, 1526, 1000000, 0, 0, false, null),
            Field("oxygen-concentration-bank-1-sensor-2", "%", 3, 2, 1526, 1000000, 0, 1, false, null),
            Field("oxygen-concentration-bank-2-sensor-1", "%", 5, 2, 1526, 1000000, 0, 2, false, null),
            Field("oxygen-concentration-bank-2-sensor-2", "%", 7, 2, 1526, 1000000, 0, 3, false, null),
            Field("oxygen-lambda-bank-1-sensor-1", "ratio", 9, 2, 122, 1000000, 0, 4, false, null),
            Field("oxygen-lambda-bank-1-sensor-2", "ratio", 11, 2, 122, 1000000, 0, 5, false, null),
            Field("oxygen-lambda-bank-2-sensor-1", "ratio", 13, 2, 122, 1000000, 0, 6, false, null),
            Field("oxygen-lambda-bank-2-sensor-2", "ratio", 15, 2, 122, 1000000, 0, 7, false, null),
        )),
        0x8D to Definition(1,0x00,listOf(
            Field("absolute-throttle-g", "%", 0, 1, 100, 255, 0, -1, false, null),
        )),
        0x8E to Definition(1,0x00,listOf(
            Field("engine-friction-torque", "%", 0, 1, 1, 1, -125, -1, false, null),
        )),
        0x8F to Definition(7,0x0F,listOf(
            Field("pm-sensor-bank-1-output", "%", 2, 2, 1, 100, 0, 1, true, null),
            Field("pm-sensor-bank-2-output", "%", 5, 2, 1, 100, 0, 3, true, null),
        )),
        0x90 to Definition(3,0x00,listOf(
            Field("wwh-vehicle-continuous-mi-hours", "h", 1, 2, 1, 1, 0, -1, false, null),
        )),
        0x91 to Definition(5,0x00,listOf(
            Field("wwh-ecu-continuous-mi-hours", "h", 1, 2, 1, 1, 0, -1, false, null),
            Field("wwh-ecu-highest-b1-hours", "h", 3, 2, 1, 1, 0, -1, false, null),
        )),
        0x93 to Definition(3,0x01,listOf(
            Field("cumulative-continuous-mi", "h", 1, 2, 1, 1, 0, 0, false, null),
        )),
        0x94 to Definition(12,0x3F,listOf(
            Field("reagent-quality-counter", "h", 2, 2, 1, 1, 0, 1, false, 65535),
            Field("reagent-consumption-counter", "h", 4, 2, 1, 1, 0, 2, false, 65535),
            Field("reagent-dosing-counter", "h", 6, 2, 1, 1, 0, 3, false, 65535),
            Field("egr-valve-counter", "h", 8, 2, 1, 1, 0, 4, false, 65535),
            Field("nox-monitoring-counter", "h", 10, 2, 1, 1, 0, 5, false, 65535),
        )),
        0x95 to Definition(9,0xF,listOf(
            Field("scr-catalyst-a-target-nh3-storage", "g/L", 1, 2, 1, 10000, 0, 0, false, null),
            Field("scr-catalyst-a-actual-nh3-storage", "g/L", 3, 2, 1, 10000, 0, 1, false, null),
            Field("scr-catalyst-b-target-nh3-storage", "g/L", 5, 2, 1, 10000, 0, 2, false, null),
            Field("scr-catalyst-b-actual-nh3-storage", "g/L", 7, 2, 1, 10000, 0, 3, false, null),
        )),
        0x96 to Definition(6,0x7,listOf(
            Field("hydrocarbon-doser-flow-rate", "g/s", 1, 2, 1, 1200, 0, 0, false, null),
            Field("hydrocarbon-doser-injector-duty-cycle", "%", 3, 1, 100, 255, 0, 1, false, null),
            Field("aftertreatment-fuel-pressure", "kPa", 4, 2, 1, 10, 0, 2, false, null),
        )),
        0x97 to Definition(5,0x3,listOf(
            Field("engine-out-nox-mass-emission-rate", "g/s", 1, 2, 1, 10000, 0, 0, false, null),
            Field("tailpipe-nox-mass-emission-rate", "g/s", 3, 2, 1, 10000, 0, 1, false, null),
        )),
        0x9C to Definition(17,0xFF,listOf(
            Field("oxygen-concentration-bank-1-sensor-3", "%", 1, 2, 1526, 1000000, 0, 0, false, null),
            Field("oxygen-concentration-bank-1-sensor-4", "%", 3, 2, 1526, 1000000, 0, 1, false, null),
            Field("oxygen-concentration-bank-2-sensor-3", "%", 5, 2, 1526, 1000000, 0, 2, false, null),
            Field("oxygen-concentration-bank-2-sensor-4", "%", 7, 2, 1526, 1000000, 0, 3, false, null),
            Field("oxygen-lambda-bank-1-sensor-3", "ratio", 9, 2, 122, 1000000, 0, 4, false, null),
            Field("oxygen-lambda-bank-1-sensor-4", "ratio", 11, 2, 122, 1000000, 0, 5, false, null),
            Field("oxygen-lambda-bank-2-sensor-3", "ratio", 13, 2, 122, 1000000, 0, 6, false, null),
            Field("oxygen-lambda-bank-2-sensor-4", "ratio", 15, 2, 122, 1000000, 0, 7, false, null),
        )),
        0x9D to Definition(4,0x00,listOf(
            Field("engine-fuel-mass-rate", "g/s", 0, 2, 1, 50, 0, -1, false, null),
            Field("vehicle-fuel-mass-rate", "g/s", 2, 2, 1, 50, 0, -1, false, null),
        )),
        0x9E to Definition(2,0x00,listOf(
            Field("engine-exhaust-flow-rate", "kg/h", 0, 2, 1, 5, 0, -1, false, null),
        )),
        0x9F to Definition(9,0xFF,listOf(
            Field("fuel-system-a-use-bank-1", "%", 1, 1, 100, 255, 0, 0, false, null),
            Field("fuel-system-b-use-bank-1", "%", 2, 1, 100, 255, 0, 1, false, null),
            Field("fuel-system-a-use-bank-2", "%", 3, 1, 100, 255, 0, 2, false, null),
            Field("fuel-system-b-use-bank-2", "%", 4, 1, 100, 255, 0, 3, false, null),
            Field("fuel-system-a-use-bank-3", "%", 5, 1, 100, 255, 0, 4, false, null),
            Field("fuel-system-b-use-bank-3", "%", 6, 1, 100, 255, 0, 5, false, null),
            Field("fuel-system-a-use-bank-4", "%", 7, 1, 100, 255, 0, 6, false, null),
            Field("fuel-system-b-use-bank-4", "%", 8, 1, 100, 255, 0, 7, false, null),
        )),
        0xA2 to Definition(2,0x00,listOf(
            Field("cylinder-fuel-rate", "mg/stroke", 0, 2, 1, 32, 0, -1, false, null),
        )),
        0xA4 to Definition(4,0x03,listOf(
            Field("transmission-actual-gear-encoded", "count", 1, 1, 1, 1, 0, 0, false, null),
            Field("transmission-actual-gear-ratio", "ratio", 2, 2, 1, 1000, 0, 1, false, null),
        )),
        0xA5 to Definition(4,0x03,listOf(
            Field("commanded-def-dosing", "%", 1, 1, 1, 2, 0, 0, false, null),
            Field("def-used-current-driving-cycle", "L", 2, 2, 1, 2000, 0, 1, false, null),
        )),
        0x9B to Definition(4,0xFF,listOf(
            Field("def-concentration", "%", 1, 1, 1, 4, 0, 1, false, null),
            Field("def-tank-temperature", "°C", 2, 1, 1, 1, -40, 2, false, null),
            Field("def-tank-level", "%", 3, 1, 100, 255, 0, 3, false, null),
        )),
        0xA3 to Definition(9,0x3F,listOf(
            Field("evap-vapor-pressure-a", "kPa", 1, 2, 1, 4000, 0, 0, true, null),
            Field("evap-vapor-pressure-a-wide", "kPa", 3, 2, 1, 500, 0, 1, true, null),
            Field("evap-vapor-pressure-b", "kPa", 5, 2, 1, 4000, 0, 2, true, null),
            Field("evap-vapor-pressure-b-wide", "kPa", 7, 2, 1, 500, 0, 3, true, null),
        )),
        0xAB to Definition(9,0x1F,listOf(
            Field("alternative-fuel-rail-pressure", "kPa", 1, 2, 1, 32, 0, 0, false, null),
            Field("alternative-fuel-rail-temperature", "°C", 3, 1, 1, 1, -40, 1, false, null),
            Field("alternative-fuel-tank-pressure", "kPa", 4, 2, 1, 8, 0, 2, false, null),
            Field("alternative-fuel-tank-pressure-wide", "kPa", 6, 2, 1, 1, 0, 3, false, null),
            Field("alternative-fuel-tank-temperature", "°C", 8, 1, 2, 1, -256, 4, false, null),
        )),
        0xAC to Definition(4,0x03,listOf(
            Field("def-doser-a-maximum-rate", "kg/h", 2, 2, 3, 10000, 0, 1, false, null),
        )),
        0xB0 to Definition(5,0x03,listOf(
            Field("egr-mass-flow-a", "kg/h", 1, 2, 1, 20, 0, 0, false, null),
            Field("egr-mass-flow-b", "kg/h", 3, 2, 1, 20, 0, 1, false, null),
        )),
        0xB2 to Definition(1,0x00,listOf(
            Field("traction-battery-state-of-health", "%", 0, 1, 100, 255, 0, -1, false, null),
        )),
        0xB3 to Definition(19,0xFF,listOf(
            Field("hv-battery-actual-charge-rate", "kW", 1, 2, 1, 20, 0, -1, false, null),
            Field("hv-battery-pack-a-actual-charge-rate", "kW", 3, 2, 1, 20, 0, 0, false, null),
            Field("hv-battery-pack-b-actual-charge-rate", "kW", 5, 2, 1, 20, 0, 1, false, null),
            Field("hv-battery-pack-c-actual-charge-rate", "kW", 7, 2, 1, 20, 0, 2, false, null),
            Field("hv-battery-pack-d-actual-charge-rate", "kW", 9, 2, 1, 20, 0, 3, false, null),
            Field("hv-battery-pack-e-actual-charge-rate", "kW", 11, 2, 1, 20, 0, 4, false, null),
            Field("hv-battery-pack-f-actual-charge-rate", "kW", 13, 2, 1, 20, 0, 5, false, null),
            Field("hv-battery-pack-g-actual-charge-rate", "kW", 15, 2, 1, 20, 0, 6, false, null),
            Field("hv-battery-pack-h-actual-charge-rate", "kW", 17, 2, 1, 20, 0, 7, false, null),
        )),
        0xB7 to Definition(7,0x3F,listOf(
            Field("hv-battery-minimum-cell-temperature", "°C", 1, 1, 1, 1, -40, 0, false, null),
            Field("hv-battery-maximum-cell-temperature", "°C", 2, 1, 1, 1, -40, 1, false, null),
            Field("hv-battery-average-cell-temperature", "°C", 3, 1, 1, 1, -40, 2, false, null),
            Field("hv-battery-bus-bar-temperature", "°C", 4, 1, 1, 1, -40, 3, false, null),
            Field("hv-battery-coolant-temperature", "°C", 5, 1, 1, 1, -40, 4, false, null),
        )),
        0xB8 to Definition(2,0x0,listOf(
            Field("hv-battery-active-time-since-balancing", "min", 0, 2, 1, 1, 0, -1, false, null),
        )),
        0xB9 to Definition(4,0x0,listOf(
            Field("hv-battery-minimum-cell-voltage", "V", 0, 2, 1, 1000, 0, -1, false, null),
            Field("hv-battery-maximum-cell-voltage", "V", 2, 2, 1, 1000, 0, -1, false, null),
        )),
        0xBB to Definition(37,0xFF,listOf(
            Field("hv-battery-cumulative-energy-in", "kWh", 1, 4, 1, 1, 0, -1, false, null),
            Field("hv-battery-pack-a-cumulative-energy-in", "kWh", 5, 4, 1, 1, 0, 0, false, null),
            Field("hv-battery-pack-b-cumulative-energy-in", "kWh", 9, 4, 1, 1, 0, 1, false, null),
            Field("hv-battery-pack-c-cumulative-energy-in", "kWh", 13, 4, 1, 1, 0, 2, false, null),
            Field("hv-battery-pack-d-cumulative-energy-in", "kWh", 17, 4, 1, 1, 0, 3, false, null),
            Field("hv-battery-pack-e-cumulative-energy-in", "kWh", 21, 4, 1, 1, 0, 4, false, null),
            Field("hv-battery-pack-f-cumulative-energy-in", "kWh", 25, 4, 1, 1, 0, 5, false, null),
            Field("hv-battery-pack-g-cumulative-energy-in", "kWh", 29, 4, 1, 1, 0, 6, false, null),
            Field("hv-battery-pack-h-cumulative-energy-in", "kWh", 33, 4, 1, 1, 0, 7, false, null),
        )),
        0xBC to Definition(37,0xFF,listOf(
            Field("hv-battery-cumulative-energy-out", "kWh", 1, 4, 1, 1, 0, -1, false, null),
            Field("hv-battery-pack-a-cumulative-energy-out", "kWh", 5, 4, 1, 1, 0, 0, false, null),
            Field("hv-battery-pack-b-cumulative-energy-out", "kWh", 9, 4, 1, 1, 0, 1, false, null),
            Field("hv-battery-pack-c-cumulative-energy-out", "kWh", 13, 4, 1, 1, 0, 2, false, null),
            Field("hv-battery-pack-d-cumulative-energy-out", "kWh", 17, 4, 1, 1, 0, 3, false, null),
            Field("hv-battery-pack-e-cumulative-energy-out", "kWh", 21, 4, 1, 1, 0, 4, false, null),
            Field("hv-battery-pack-f-cumulative-energy-out", "kWh", 25, 4, 1, 1, 0, 5, false, null),
            Field("hv-battery-pack-g-cumulative-energy-out", "kWh", 29, 4, 1, 1, 0, 6, false, null),
            Field("hv-battery-pack-h-cumulative-energy-out", "kWh", 33, 4, 1, 1, 0, 7, false, null),
        )),
        0xBD to Definition(37,0xFF,listOf(
            Field("hv-battery-total-energy-throughput", "kWh", 1, 4, 1, 10, 0, -1, false, null),
            Field("hv-battery-pack-a-total-energy-throughput", "kWh", 5, 4, 1, 10, 0, 0, false, null),
            Field("hv-battery-pack-b-total-energy-throughput", "kWh", 9, 4, 1, 10, 0, 1, false, null),
            Field("hv-battery-pack-c-total-energy-throughput", "kWh", 13, 4, 1, 10, 0, 2, false, null),
            Field("hv-battery-pack-d-total-energy-throughput", "kWh", 17, 4, 1, 10, 0, 3, false, null),
            Field("hv-battery-pack-e-total-energy-throughput", "kWh", 21, 4, 1, 10, 0, 4, false, null),
            Field("hv-battery-pack-f-total-energy-throughput", "kWh", 25, 4, 1, 10, 0, 5, false, null),
            Field("hv-battery-pack-g-total-energy-throughput", "kWh", 29, 4, 1, 10, 0, 6, false, null),
            Field("hv-battery-pack-h-total-energy-throughput", "kWh", 33, 4, 1, 10, 0, 7, false, null),
        )),
        0xBE to Definition(10,0xFF,listOf(
            Field("hv-battery-state-of-health", "%", 1, 1, 2, 5, 0, -1, false, null),
            Field("hv-battery-pack-a-state-of-health", "%", 2, 1, 2, 5, 0, 0, false, null),
            Field("hv-battery-pack-b-state-of-health", "%", 3, 1, 2, 5, 0, 1, false, null),
            Field("hv-battery-pack-c-state-of-health", "%", 4, 1, 2, 5, 0, 2, false, null),
            Field("hv-battery-pack-d-state-of-health", "%", 5, 1, 2, 5, 0, 3, false, null),
            Field("hv-battery-pack-e-state-of-health", "%", 6, 1, 2, 5, 0, 4, false, null),
            Field("hv-battery-pack-f-state-of-health", "%", 7, 1, 2, 5, 0, 5, false, null),
            Field("hv-battery-pack-g-state-of-health", "%", 8, 1, 2, 5, 0, 6, false, null),
            Field("hv-battery-pack-h-state-of-health", "%", 9, 1, 2, 5, 0, 7, false, null),
        )),
        0xBF to Definition(19,0xFF,listOf(
            Field("hv-battery-recommended-minimum-state-of-charge", "%", 1, 2, 1, 640, 0, -1, false, null),
            Field("hv-battery-pack-a-recommended-minimum-state-of-charge", "%", 3, 2, 1, 640, 0, 0, false, null),
            Field("hv-battery-pack-b-recommended-minimum-state-of-charge", "%", 5, 2, 1, 640, 0, 1, false, null),
            Field("hv-battery-pack-c-recommended-minimum-state-of-charge", "%", 7, 2, 1, 640, 0, 2, false, null),
            Field("hv-battery-pack-d-recommended-minimum-state-of-charge", "%", 9, 2, 1, 640, 0, 3, false, null),
            Field("hv-battery-pack-e-recommended-minimum-state-of-charge", "%", 11, 2, 1, 640, 0, 4, false, null),
            Field("hv-battery-pack-f-recommended-minimum-state-of-charge", "%", 13, 2, 1, 640, 0, 5, false, null),
            Field("hv-battery-pack-g-recommended-minimum-state-of-charge", "%", 15, 2, 1, 640, 0, 6, false, null),
            Field("hv-battery-pack-h-recommended-minimum-state-of-charge", "%", 17, 2, 1, 640, 0, 7, false, null),
        )),
        0xC1 to Definition(19,0xFF,listOf(
            Field("hv-battery-recommended-maximum-state-of-charge", "%", 1, 2, 1, 640, 0, -1, false, null),
            Field("hv-battery-pack-a-recommended-maximum-state-of-charge", "%", 3, 2, 1, 640, 0, 0, false, null),
            Field("hv-battery-pack-b-recommended-maximum-state-of-charge", "%", 5, 2, 1, 640, 0, 1, false, null),
            Field("hv-battery-pack-c-recommended-maximum-state-of-charge", "%", 7, 2, 1, 640, 0, 2, false, null),
            Field("hv-battery-pack-d-recommended-maximum-state-of-charge", "%", 9, 2, 1, 640, 0, 3, false, null),
            Field("hv-battery-pack-e-recommended-maximum-state-of-charge", "%", 11, 2, 1, 640, 0, 4, false, null),
            Field("hv-battery-pack-f-recommended-maximum-state-of-charge", "%", 13, 2, 1, 640, 0, 5, false, null),
            Field("hv-battery-pack-g-recommended-maximum-state-of-charge", "%", 15, 2, 1, 640, 0, 6, false, null),
            Field("hv-battery-pack-h-recommended-maximum-state-of-charge", "%", 17, 2, 1, 640, 0, 7, false, null),
        )),
        0xC2 to Definition(28,0xFF,listOf(
            Field("hv-battery-discharge-energy-capacity", "kWh", 1, 3, 1, 1000, 0, -1, false, null),
            Field("hv-battery-pack-a-discharge-energy-capacity", "kWh", 4, 3, 1, 1000, 0, 0, false, null),
            Field("hv-battery-pack-b-discharge-energy-capacity", "kWh", 7, 3, 1, 1000, 0, 1, false, null),
            Field("hv-battery-pack-c-discharge-energy-capacity", "kWh", 10, 3, 1, 1000, 0, 2, false, null),
            Field("hv-battery-pack-d-discharge-energy-capacity", "kWh", 13, 3, 1, 1000, 0, 3, false, null),
            Field("hv-battery-pack-e-discharge-energy-capacity", "kWh", 16, 3, 1, 1000, 0, 4, false, null),
            Field("hv-battery-pack-f-discharge-energy-capacity", "kWh", 19, 3, 1, 1000, 0, 5, false, null),
            Field("hv-battery-pack-g-discharge-energy-capacity", "kWh", 22, 3, 1, 1000, 0, 6, false, null),
            Field("hv-battery-pack-h-discharge-energy-capacity", "kWh", 25, 3, 1, 1000, 0, 7, false, null),
        )),
        0xBA to Definition(5,0x0,listOf(
            Field("hv-battery-continuous-rated-power-available", "%", 0, 1, 100, 255, 0, -1, false, null),
            Field("hv-battery-continuous-charge-current-limit", "A", 1, 2, 1, 10, 0, -1, true, null),
            Field("hv-battery-continuous-discharge-current-limit", "A", 3, 2, 1, 10, 0, -1, true, null),
        )),
        0xC5 to Definition(5,0x3,listOf(
            Field("low-pressure-fuel-pressure-a", "kPa", 1, 2, 79, 1000, 0, 0, false, null),
            Field("low-pressure-fuel-pressure-b", "kPa", 3, 2, 79, 1000, 0, 1, false, null),
        )),
        0xB4 to Definition(10,0xFF,listOf(
            Field("hv-battery-temperature", "°C", 1, 1, 1, 1, -40, -1, false, null),
            Field("hv-battery-pack-a-temperature", "°C", 2, 1, 1, 1, -40, 0, false, null),
            Field("hv-battery-pack-b-temperature", "°C", 3, 1, 1, 1, -40, 1, false, null),
            Field("hv-battery-pack-c-temperature", "°C", 4, 1, 1, 1, -40, 2, false, null),
            Field("hv-battery-pack-d-temperature", "°C", 5, 1, 1, 1, -40, 3, false, null),
            Field("hv-battery-pack-e-temperature", "°C", 6, 1, 1, 1, -40, 4, false, null),
            Field("hv-battery-pack-f-temperature", "°C", 7, 1, 1, 1, -40, 5, false, null),
            Field("hv-battery-pack-g-temperature", "°C", 8, 1, 1, 1, -40, 6, false, null),
            Field("hv-battery-pack-h-temperature", "°C", 9, 1, 1, 1, -40, 7, false, null),
        )),
        0xB5 to Definition(19,0xFF,listOf(
            Field("hv-battery-current", "A", 1, 2, 1, 20, -1600, -1, false, null),
            Field("hv-battery-pack-a-current", "A", 3, 2, 1, 20, -1600, 0, false, null),
            Field("hv-battery-pack-b-current", "A", 5, 2, 1, 20, -1600, 1, false, null),
            Field("hv-battery-pack-c-current", "A", 7, 2, 1, 20, -1600, 2, false, null),
            Field("hv-battery-pack-d-current", "A", 9, 2, 1, 20, -1600, 3, false, null),
            Field("hv-battery-pack-e-current", "A", 11, 2, 1, 20, -1600, 4, false, null),
            Field("hv-battery-pack-f-current", "A", 13, 2, 1, 20, -1600, 5, false, null),
            Field("hv-battery-pack-g-current", "A", 15, 2, 1, 20, -1600, 6, false, null),
            Field("hv-battery-pack-h-current", "A", 17, 2, 1, 20, -1600, 7, false, null),
        )),
        0xB6 to Definition(19,0xFF,listOf(
            Field("hv-battery-voltage", "V", 1, 2, 1, 20, 0, -1, false, null),
            Field("hv-battery-pack-a-voltage", "V", 3, 2, 1, 20, 0, 0, false, null),
            Field("hv-battery-pack-b-voltage", "V", 5, 2, 1, 20, 0, 1, false, null),
            Field("hv-battery-pack-c-voltage", "V", 7, 2, 1, 20, 0, 2, false, null),
            Field("hv-battery-pack-d-voltage", "V", 9, 2, 1, 20, 0, 3, false, null),
            Field("hv-battery-pack-e-voltage", "V", 11, 2, 1, 20, 0, 4, false, null),
            Field("hv-battery-pack-f-voltage", "V", 13, 2, 1, 20, 0, 5, false, null),
            Field("hv-battery-pack-g-voltage", "V", 15, 2, 1, 20, 0, 6, false, null),
            Field("hv-battery-pack-h-voltage", "V", 17, 2, 1, 20, 0, 7, false, null),
        )),
        0xAE to Definition(5,0x3,listOf(
            Field("evap-purge-pressure", "kPa", 1, 2, 1, 4000, 0, 0, true, null),
            Field("evap-purge-pressure-wide", "kPa", 3, 2, 1, 500, 0, 1, true, null),
        )),
        0xB1 to Definition(6,0x3F,listOf(
            Field("compression-ignition-bank-1-short-term-fuel-trim", "%", 2, 1, 100, 128, -100, 2, false, null),
            Field("compression-ignition-bank-1-long-term-fuel-trim", "%", 3, 1, 100, 128, -100, 3, false, null),
            Field("compression-ignition-bank-2-short-term-fuel-trim", "%", 4, 1, 100, 128, -100, 4, false, null),
            Field("compression-ignition-bank-2-long-term-fuel-trim", "%", 5, 1, 100, 128, -100, 5, false, null),
        )),
        0xC3 to Definition(3,0x3,listOf(
            Field("fuel-level-input-a", "%", 1, 1, 100, 255, 0, 0, false, null),
            Field("fuel-level-input-b", "%", 2, 1, 100, 255, 0, 1, false, null),
        )),
        0xC4 to Definition(8,0x0,listOf(
            Field("exhaust-particulate-control-diagnostic-time", "s", 0, 4, 1, 1, 0, -1, false, null),
            Field("exhaust-particulate-control-diagnostic-count", "count", 4, 4, 1, 1, 0, -1, false, null),
        )),
        0xC6 to Definition(8,0xF,listOf(
            Field("dpf-removal-blocked-engine-hours", "h", 2, 2, 1, 1, 0, 1, false, null),
            Field("liquid-reagent-injection-failure-engine-hours", "h", 4, 2, 1, 1, 0, 2, false, null),
            Field("particulate-control-monitoring-fault-engine-hours", "h", 6, 2, 1, 1, 0, 3, false, null),
        )),
        0xCE to Definition(9,0x0F,listOf(
            Field("evap-c-vapor-pressure", "kPa", 1, 2, 1, 4000, 0, 0, true, null),
            Field("evap-c-vapor-pressure-wide", "kPa", 3, 2, 1, 500, 0, 1, true, null),
            Field("evap-d-vapor-pressure", "kPa", 5, 2, 1, 4000, 0, 2, true, null),
            Field("evap-d-vapor-pressure-wide", "kPa", 7, 2, 1, 500, 0, 3, true, null),
        )),
        0xCF to Definition(9,0x0F,listOf(
            Field("catalyst-temperature-a", "°C", 1, 2, 1, 10, -40, 0, false, null),
            Field("catalyst-temperature-b", "°C", 3, 2, 1, 10, -40, 1, false, null),
            Field("catalyst-temperature-c", "°C", 5, 2, 1, 10, -40, 2, false, null),
            Field("catalyst-temperature-d", "°C", 7, 2, 1, 10, -40, 3, false, null),
        )),
        0xD0 to Definition(7,0x07,listOf(
            Field("distance-since-battery-health-update", "km", 1, 2, 1, 1, 0, 0, false, null),
            Field("battery-remaining-reserve-energy", "kWh", 3, 2, 1, 10, 0, 1, false, null),
            Field("battery-initial-reserve-energy", "kWh", 5, 2, 1, 10, 0, 2, false, null),
        )),
        0xD1 to Definition(4,0x00,listOf(
            Field("battery-charging-power-limit", "kW", 0, 2, 1, 20, 0, -1, false, null),
            Field("battery-actual-charging-power", "kW", 2, 2, 1, 20, 0, -1, false, null),
        )),
        0xD2 to Definition(3,0x03,listOf(
            Field("state-of-certified-energy", "%", 1, 1, 100, 255, 0, 0, false, null),
            Field("state-of-certified-range", "%", 2, 1, 100, 255, 0, 1, false, null),
        )),
        0xD4 to Definition(4,0x00,listOf(
            Field("battery-average-power-last-second", "kW", 0, 4, 36, 10000000, 0, -1, true, null),
        )),
        0xD9 to Definition(4,0x00,listOf(
            Field("battery-calculated-usable-energy", "kWh", 0, 4, 1, 1000, 0, -1, false, null),
        )),
        0xDA to Definition(4,0x00,listOf(
            Field("battery-average-current-last-second", "A", 0, 4, 36, 10000, 0, -1, true, null),
        )),
        0xD3 to Definition(4,0x00,listOf(
            Field("engine-distance", "km", 0, 4, 1, 10, 0, -1, false, null),
        )),
        0xD5 to Definition(11,0x0F,listOf(
            Field("fuel-cell-system-voltage", "V", 1, 2, 1, 20, 0, 0, false, null),
            Field("fuel-cell-fuel-rate", "g/s", 3, 2, 1, 2000, 0, 1, false, null),
            Field("fuel-cell-average-current-last-second", "A", 5, 2, 72, 1000, 0, 2, false, null),
            Field("fuel-cell-average-power-last-second", "kW", 7, 4, 36, 100000, 0, 3, false, null),
        )),
        0xD6 to Definition(2,0x00,listOf(
            Field("propulsion-active-trips-since-dtc-clear", "count", 0, 2, 1, 1, 0, -1, false, null),
        )),
        0xD7 to Definition(5,0x07,listOf(
            Field("def-doser-b-commanded-dosing", "%", 1, 1, 1, 2, 0, 0, false, null),
            Field("def-doser-b-maximum-dosing-rate", "kg/h", 3, 2, 3, 10000, 0, 2, false, null),
        )),
        0xDC to Definition(41,0x1F,listOf(
            Field("aecd-21-timer-1", "s", 1, 4, 1, 1, 0, 0, false, null),
            Field("aecd-21-timer-2", "s", 5, 4, 1, 1, 0, 0, false, null),
            Field("aecd-22-timer-1", "s", 9, 4, 1, 1, 0, 1, false, null),
            Field("aecd-22-timer-2", "s", 13, 4, 1, 1, 0, 1, false, null),
            Field("aecd-23-timer-1", "s", 17, 4, 1, 1, 0, 2, false, null),
            Field("aecd-23-timer-2", "s", 21, 4, 1, 1, 0, 2, false, null),
            Field("aecd-24-timer-1", "s", 25, 4, 1, 1, 0, 3, false, null),
            Field("aecd-24-timer-2", "s", 29, 4, 1, 1, 0, 3, false, null),
            Field("aecd-25-timer-1", "s", 33, 4, 1, 1, 0, 4, false, null),
            Field("aecd-25-timer-2", "s", 37, 4, 1, 1, 0, 4, false, null),
        )),
        0xC9 to Definition(17,0xFF,listOf(
            Field("oxygen-concentration-bank-1-sensor-5", "%", 1, 2, 100, 65535, 0, 0, false, null),
            Field("oxygen-concentration-bank-1-sensor-6", "%", 3, 2, 100, 65535, 0, 1, false, null),
            Field("oxygen-concentration-bank-2-sensor-5", "%", 5, 2, 100, 65535, 0, 2, false, null),
            Field("oxygen-concentration-bank-2-sensor-6", "%", 7, 2, 100, 65535, 0, 3, false, null),
            Field("oxygen-lambda-bank-1-sensor-5", "ratio", 9, 2, 1, 8192, 0, 4, false, null),
            Field("oxygen-lambda-bank-1-sensor-6", "ratio", 11, 2, 1, 8192, 0, 5, false, null),
            Field("oxygen-lambda-bank-2-sensor-5", "ratio", 13, 2, 1, 8192, 0, 6, false, null),
            Field("oxygen-lambda-bank-2-sensor-6", "ratio", 15, 2, 1, 8192, 0, 7, false, null),
        )),
        0xCB to Definition(5,0x03,listOf(
            Field("exhaust-pressure-bank-1-sensor-2", "kPa", 1, 2, 1, 100, 0, 0, false, null),
            Field("exhaust-pressure-bank-2-sensor-2", "kPa", 3, 2, 1, 100, 0, 1, false, null),
        )),
        0xCC to Definition(17,0xFF,listOf(
            Field("electric-motor-a-speed", "rpm", 1, 2, 1, 1, 0, 0, true, null),
            Field("electric-motor-b-speed", "rpm", 3, 2, 1, 1, 0, 1, true, null),
            Field("electric-motor-c-speed", "rpm", 5, 2, 1, 1, 0, 2, true, null),
            Field("electric-motor-d-speed", "rpm", 7, 2, 1, 1, 0, 3, true, null),
            Field("electric-motor-e-speed", "rpm", 9, 2, 1, 1, 0, 4, true, null),
            Field("electric-motor-f-speed", "rpm", 11, 2, 1, 1, 0, 5, true, null),
            Field("electric-motor-g-speed", "rpm", 13, 2, 1, 1, 0, 6, true, null),
            Field("electric-motor-h-speed", "rpm", 15, 2, 1, 1, 0, 7, true, null),
        )),
        0xCD to Definition(17,0xFF,listOf(
            Field("electric-motor-a-torque", "N·m", 1, 2, 1, 1, 0, 0, true, null),
            Field("electric-motor-b-torque", "N·m", 3, 2, 1, 1, 0, 1, true, null),
            Field("electric-motor-c-torque", "N·m", 5, 2, 1, 1, 0, 2, true, null),
            Field("electric-motor-d-torque", "N·m", 7, 2, 1, 1, 0, 3, true, null),
            Field("electric-motor-e-torque", "N·m", 9, 2, 1, 1, 0, 4, true, null),
            Field("electric-motor-f-torque", "N·m", 11, 2, 1, 1, 0, 5, true, null),
            Field("electric-motor-g-torque", "N·m", 13, 2, 1, 1, 0, 6, true, null),
            Field("electric-motor-h-torque", "N·m", 15, 2, 1, 1, 0, 7, true, null),
        )),
        0xC7 to Definition(2,0x00,listOf(
            Field("distance-since-module-reflash-or-replacement", "km", 0, 2, 1, 1, 0, -1, false, null),
        )),
        0xAF to Definition(2,0x00,listOf(
            Field("commanded-fresh-air-flow", "kg/h", 0, 2, 1, 20, 0, -1, false, null),
        )),
        0xAA to Definition(1,0x00,listOf(
            Field("vehicle-current-speed-limit", "km/h", 0, 1, 1, 1, 0, -1, false, null),
        )),
        0x9A to Definition(6,0x0F,listOf(
            Field("hybrid-ev-battery-system-voltage", "V", 2, 2, 1, 64, 0, 1, false, null),
            Field("hybrid-ev-battery-system-current", "A", 4, 2, 1, 10, 0, 2, true, null),
        )),
        0xA1 to Definition(9,0xFF,listOf(
            Field("corrected-nox-concentration-bank-1-sensor-1", "ppm", 1, 2, 1, 1, 0, 0, false, null),
            Field("corrected-nox-concentration-bank-1-sensor-2", "ppm", 3, 2, 1, 1, 0, 1, false, null),
            Field("corrected-nox-concentration-bank-2-sensor-1", "ppm", 5, 2, 1, 1, 0, 2, false, null),
            Field("corrected-nox-concentration-bank-2-sensor-2", "ppm", 7, 2, 1, 1, 0, 3, false, null),
        )),
        0xA7 to Definition(9,0xFF,listOf(
            Field("nox-concentration-bank-1-sensor-3", "ppm", 1, 2, 1, 1, 0, 0, false, null),
            Field("nox-concentration-bank-1-sensor-4", "ppm", 3, 2, 1, 1, 0, 1, false, null),
            Field("nox-concentration-bank-2-sensor-3", "ppm", 5, 2, 1, 1, 0, 2, false, null),
            Field("nox-concentration-bank-2-sensor-4", "ppm", 7, 2, 1, 1, 0, 3, false, null),
        )),
        0xA8 to Definition(9,0xFF,listOf(
            Field("corrected-nox-concentration-bank-1-sensor-3", "ppm", 1, 2, 1, 1, 0, 0, false, null),
            Field("corrected-nox-concentration-bank-1-sensor-4", "ppm", 3, 2, 1, 1, 0, 1, false, null),
            Field("corrected-nox-concentration-bank-2-sensor-3", "ppm", 5, 2, 1, 1, 0, 2, false, null),
            Field("corrected-nox-concentration-bank-2-sensor-4", "ppm", 7, 2, 1, 1, 0, 3, false, null),
        )),
    )
    fun width(pid:Int):Int?=definitions[pid]?.width
    fun decodeData(pid:Int,data:List<Int>):List<Signal>? {
        val definition=definitions[pid]?:return null
        if(data.size!=definition.width||data.any { it !in 0..255 })return null
        if(definition.supportMask!=0&&data[0] and definition.supportMask.inv()!=0)return null
        // SAE J1979DA_201110 B121: friction torque cannot be negative.
        if(pid==0x8E&&data[0]<125)return null
        if(pid==0x88 && (data[0] and 0x70 != 0 || data[0] and 0x80 == 0 && data[0] and 0x0F != 0))return null
        if(pid==0x90 && data[0] and 0x80 != 0 || pid==0x91 && data[0] and 0xF0 != 0)return null
        if(pid==0x8F && (data[1] and 0xFC != 0 || data[4] and 0xFC != 0))return null
        if(pid in setOf(0x94,0xC6) && data[1] and 0x80 != 0)return null
        // Mixed numerical/categorical replies must satisfy the same reserved-bit contract.
        if(pid==0x70 && data[9] and 0xF0 != 0 ||
            pid==0x71 && data[5] and 0xF0 != 0 ||
            pid==0x8B && data[1] and 0xF0 != 0)return null
        val alternate=when(pid){0x6B->4;0x6F->2;else->0}
        if(alternate!=0 && (data[0] and (data[0] shr alternate) and ((1 shl alternate)-1))!=0)return null
        return buildList {
            for(field in definition.fields){
                var multiplier=field.multiplier
                if(alternate!=0){
                    if(data[0] and (1 shl (field.bit+alternate))!=0)multiplier=if(pid==0x6B)4 else 8
                    else if(data[0] and (1 shl field.bit)==0)continue
                }else if(field.bit>=0&&data[0] and (1 shl field.bit)==0)continue
                // NOx records distinguish installed sensors from a current result.
                if(pid in setOf(0x83,0xA1,0xA7,0xA8)&&data[0] and (1 shl (field.bit+4))!=0)continue
                var raw=0L
                for(i in field.offset until field.offset+field.width)raw=(raw shl 8) or data[i].toLong()
                // A4 gear code is the upper nibble of byte B. Code 1 is ambiguous (first/reverse).
                if(pid==0xA4&&field.offset==1)raw=raw shr 4
                if(raw==field.unavailable)continue
                val encoded=if(field.signed&&raw>=(1L shl (field.width*8-1)))
                    raw-(1L shl (field.width*8)) else raw
                add(Signal(pid,field.name,field.unit,encoded.toDouble()*multiplier/field.divisor+field.bias,raw))
            }
        }
    }
    data class Record(val requestHex:String,val signals:List<Signal>)
    fun tryRecord(request:String,response:String?,status:String):Record? {
        if(status !in setOf("RAW","PASSED"))return null
        return decodeResponse(request,response)?.let { Record(request,it) }
    }
    fun decodeResponse(request:String,response:String?):List<Signal>? {
        if(!request.matches(Regex("01[0-9A-F]{2}"))||response==null)return null
        val pid=request.takeLast(2).toInt(16)
        val width=width(pid)?:return null
        if(response.length!=4+2*width||!response.startsWith("41"+request.takeLast(2))||
            !response.matches(Regex("[0-9A-F]+")))return null
        return decodeData(pid,response.drop(4).chunked(2).map { it.toInt(16) })
    }
}
