package com.camarodiag.gen5.data.obd

import java.util.Locale

/** SAE J1979 CAN Mode 06: support pages and complete 9-byte test records.
 * Retain observed CAN responders; never invent an address for an anonymous channel. */
object ObdCanMonitorRecords {
    // ISO 15031-5:2006 Annex E, explicitly supported subset.
    // No legacy or OEM-specific scaling; no monitor verdict inferred.
    private data class Scale(val unit: String, val factor: Double, val signed: Boolean, val offset: Double)
    private val scales = mapOf(
        0x01 to Scale("1", 1.0, false, 0.0),
        0x02 to Scale("1", 0.1, false, 0.0),
        0x03 to Scale("1", 0.01, false, 0.0),
        0x04 to Scale("1", 0.001, false, 0.0),
        0x05 to Scale("1", 0.0000305, false, 0.0),
        0x06 to Scale("1", 0.000305, false, 0.0),
        0x07 to Scale("rpm", 0.25, false, 0.0),
        0x08 to Scale("km/h", 0.01, false, 0.0),
        0x09 to Scale("km/h", 1.0, false, 0.0),
        0x0A to Scale("mV", 0.122, false, 0.0),
        0x0B to Scale("V", 0.001, false, 0.0),
        0x0C to Scale("V", 0.01, false, 0.0),
        0x0D to Scale("mA", 0.00390625, false, 0.0),
        0x0E to Scale("A", 0.001, false, 0.0),
        0x0F to Scale("A", 0.01, false, 0.0),
        0x10 to Scale("ms", 1.0, false, 0.0),
        0x11 to Scale("ms", 100.0, false, 0.0),
        0x12 to Scale("s", 1.0, false, 0.0),
        0x13 to Scale("mOhm", 1.0, false, 0.0),
        0x14 to Scale("ohm", 1.0, false, 0.0),
        0x15 to Scale("kOhm", 1.0, false, 0.0),
        0x16 to Scale("degC", 0.1, false, -40.0),
        0x17 to Scale("kPa", 0.01, false, 0.0),
        0x18 to Scale("kPa", 0.0117, false, 0.0),
        0x19 to Scale("kPa", 0.079, false, 0.0),
        0x1A to Scale("kPa", 1.0, false, 0.0),
        0x1B to Scale("kPa", 10.0, false, 0.0),
        0x1C to Scale("deg", 0.01, false, 0.0),
        0x1D to Scale("deg", 0.5, false, 0.0),
        0x1E to Scale("ratio", 0.0000305, false, 0.0),
        0x1F to Scale("ratio", 0.05, false, 0.0),
        0x20 to Scale("ratio", 0.00390625, false, 0.0),
        0x21 to Scale("mHz", 1.0, false, 0.0),
        0x22 to Scale("Hz", 1.0, false, 0.0),
        0x23 to Scale("kHz", 1.0, false, 0.0),
        0x24 to Scale("count", 1.0, false, 0.0),
        0x25 to Scale("km", 1.0, false, 0.0),
        0x26 to Scale("mV/ms", 0.1, false, 0.0),
        0x27 to Scale("g/s", 0.01, false, 0.0),
        0x28 to Scale("g/s", 1.0, false, 0.0),
        0x29 to Scale("Pa/s", 0.25, false, 0.0),
        0x2A to Scale("kg/h", 0.001, false, 0.0),
        0x2B to Scale("count", 1.0, false, 0.0),
        0x2C to Scale("g/cyl", 0.01, false, 0.0),
        0x2D to Scale("mg/stroke", 0.01, false, 0.0),
        0x2E to Scale("bool", 1.0, false, 0.0),
        0x2F to Scale("%", 0.01, false, 0.0),
        0x30 to Scale("%", 0.001526, false, 0.0),
        0x31 to Scale("L", 0.001, false, 0.0),
        0x32 to Scale("in", 0.0000305, false, 0.0),
        0x33 to Scale("ratio", 0.00024414, false, 0.0),
        0x34 to Scale("min", 1.0, false, 0.0),
        0x35 to Scale("ms", 10.0, false, 0.0),
        0x36 to Scale("g", 0.01, false, 0.0),
        0x37 to Scale("g", 0.1, false, 0.0),
        0x38 to Scale("g", 1.0, false, 0.0),
        0x39 to Scale("%", 0.01, false, -327.68),
        0x81 to Scale("1", 1.0, true, 0.0),
        0x82 to Scale("1", 0.1, true, 0.0),
        0x83 to Scale("1", 0.01, true, 0.0),
        0x84 to Scale("1", 0.001, true, 0.0),
        0x85 to Scale("1", 0.0000305, true, 0.0),
        0x86 to Scale("1", 0.000305, true, 0.0),
        0x8A to Scale("mV", 0.122, true, 0.0),
        0x8B to Scale("V", 0.001, true, 0.0),
        0x8C to Scale("V", 0.01, true, 0.0),
        0x8D to Scale("mA", 0.00390625, true, 0.0),
        0x8E to Scale("A", 0.001, true, 0.0),
        0x90 to Scale("ms", 1.0, true, 0.0),
        0x96 to Scale("degC", 0.1, true, 0.0),
        0x9C to Scale("deg", 0.01, true, 0.0),
        0x9D to Scale("deg", 0.5, true, 0.0),
        0xA8 to Scale("g/s", 1.0, true, 0.0),
        0xA9 to Scale("Pa/s", 0.25, true, 0.0),
        0xAF to Scale("%", 0.01, true, 0.0),
        0xB0 to Scale("%", 0.003052, true, 0.0),
        0xB1 to Scale("mV/s", 2.0, true, 0.0),
        0xFD to Scale("kPa", 0.001, true, 0.0),
        0xFE to Scale("Pa", 0.25, true, 0.0),
    )
    // J1979-DA OCT2011 Annex E additions. Keep the 2006 projection
    // stable for version-one portable evidence and expose newer arithmetic separately.
    const val SCALE_2011_DEFINITION = "SAE-J1979DA:2011-ANNEX-E-ADDITIONS"
    private val additionalScales2011 = mapOf(
        0x3A to Scale("g", 0.001, false, 0.0),
        0x3B to Scale("g", 0.0001, false, 0.0),
        0x3C to Scale("us", 0.1, false, 0.0),
        0x3D to Scale("mA", 0.01, false, 0.0),
        0x3E to Scale("mm2", 0.00006103516, false, 0.0),
        0x3F to Scale("L", 0.01, false, 0.0),
        0x40 to Scale("ppm", 1.0, false, 0.0),
        0x41 to Scale("uA", 0.01, false, 0.0),
        0x87 to Scale("ppm", 1.0, true, 0.0),
        0x99 to Scale("kPa", 0.1, true, 0.0),
        0xAD to Scale("mg/stroke", 0.01, true, 0.0),
        0xAE to Scale("mg/stroke", 0.1, true, 0.0),
        0xFC to Scale("kPa", 0.01, true, 0.0),
    )
    /** Historical ISO 15031-5:2006 Annex D monitor identities. Unknown IDs
     * remain unnamed; a later edition or OEM profile may define them. */
    fun monitorKey(mid: Int): String? = when (mid) {
        in 0x01..0x10 -> "o2-b${(mid-1)/4+1}-s${(mid-1)%4+1}"
        in 0x21..0x24 -> "catalyst-b${mid-0x20}"
        in 0x31..0x34 -> "egr-b${mid-0x30}"
        0x39 -> "evap-cap-off"
        0x3A -> "evap-leak-090in"
        0x3B -> "evap-leak-040in"
        0x3C -> "evap-leak-020in"
        0x3D -> "evap-purge-flow"
        in 0x41..0x50 -> "o2-heater-b${(mid-0x41)/4+1}-s${(mid-0x41)%4+1}"
        in 0x61..0x64 -> "heated-catalyst-b${mid-0x60}"
        in 0x71..0x74 -> "secondary-air-${mid-0x70}"
        in 0x81..0x84 -> "fuel-system-b${mid-0x80}"
        0xA1 -> "misfire-general"
        in 0xA2..0xAD -> "misfire-cylinder-${mid-0xA1}"
        else -> null
    }

    // SAE J1979-DA OCT2011 Table D1, pages 105–107. Keep the 2006
    // identity function unchanged for persisted historical reports.
    const val MONITOR_2011_DEFINITION="SAE-J1979DA:2011-ANNEX-D"
    fun monitorKey2011(mid:Int):String? = when(mid){
        in 1..0x10 -> "exhaust-gas-b${(mid-1)/4+1}-s${(mid-1)%4+1}"
        in 0x41..0x50 -> "exhaust-gas-heater-b${(mid-0x41)/4+1}-s${(mid-0x41)%4+1}"
        0x39 -> "evap-cap-off-150in"
        0x35 -> "vvt-b1"
        0x36 -> "vvt-b2"
        0x37 -> "vvt-b3"
        0x38 -> "vvt-b4"
        0x85 -> "boost-pressure-control-b1"
        0x86 -> "boost-pressure-control-b2"
        0x90 -> "nox-adsorber-b1"
        0x91 -> "nox-adsorber-b2"
        0x98 -> "nox-scr-catalyst-b1"
        0x99 -> "nox-scr-catalyst-b2"
        0xAE -> "misfire-cylinder-13"
        0xAF -> "misfire-cylinder-14"
        0xB0 -> "misfire-cylinder-15"
        0xB1 -> "misfire-cylinder-16"
        0xB2 -> "pm-filter-b1"
        0xB3 -> "pm-filter-b2"
        else -> monitorKey(mid)
    }

    /** Strict Table C2 test identity. D1 defines cylinders 13–16, but C2
     * explicitly assigns the standard 0B/0C counter tests to A2–AD only. */
    fun testKey2011(mid:Int,tid:Int,uasid:Int):String? {
        if(mid in 1..0x10){
            val expected=when(tid){
                in 1..4,7,8 -> 0x0A
                5,6,9,10 -> 0x10
                else -> return null
            }
            if(uasid!=expected)return null
        }
        return testKey(mid,tid,uasid)
    }

    // Table C2 identification is a documentary match, never a monitor
    // verdict or proof of applicability to the selected vehicle.
    fun testIdentity2011(mid:Int,tid:Int,uasid:Int):String = when {
        mid !in 1..255 || mid%32==0 || tid !in 0..255 || uasid !in 0..255 -> "INVALID"
        tid in 1..12 -> if(testKey2011(mid,tid,uasid)!=null) "STANDARD_MATCHED" else "STANDARD_UNMATCHED"
        tid in 0x80..0xFE -> "MANUFACTURER_DEFINED"
        else -> "RESERVED"
    }

    /** ISO 15031-5:2006 tables 161–162. Apply labels only to the
     * historical monitor family; preserve unknown and OEM TIDs as raw. */
    fun testKey(mid:Int,tid:Int,uasid:Int):String? = when {
        mid in 1..0x10 -> when(tid) {
            1 -> "rich-lean-threshold"
            2 -> "lean-rich-threshold"
            3 -> "switch-voltage-low"
            4 -> "switch-voltage-high"
            5 -> "rich-lean-time"
            6 -> "lean-rich-time"
            7 -> "cycle-voltage-min"
            8 -> "cycle-voltage-max"
            9 -> "transition-interval"
            10 -> "sensor-period"
            else -> null
        }
        mid in 0xA2..0xAD && uasid==0x24 -> when(tid) {
            0x0B -> "misfire-ewma"
            0x0C -> "misfire-cycle-count"
            else -> null
        }
        else -> null
    }
    fun testNamespace(tid:Int):String = when(tid) {
        in 1..12 -> "STANDARD_2006"
        in 0x80..0xFE -> "MANUFACTURER_DEFINED_2006"
        in 0..255 -> "RESERVED_2006"
        else -> "INVALID"
    }

    // GM GMLAN rev4, pp. 1, 14–18. Exact triples only. A candidate is
    // not proof of OEM applicability; consult the original vehicle footnotes.
    const val GM_MODE06_REFERENCE = "GM-GMLAN-MODE06-REV4"
    data class GmCandidate(val key:String,val footnote:Int?)

    /** Documentary restrictions only; never apply arithmetic or identify a vehicle here. */
    data class GmNote(val scope:String,val effect:String)
    fun gmNote(number:Int):GmNote? = when(number){
        1 -> GmNote("2004_CADILLAC_XLR_SRX_4.6_VIN_A","ALTERNATIVE_TID")
        2 -> GmNote("2004_CADILLAC_XLR_SRX_4.6_VIN_A","TEST_UNSUPPORTED_VALUES_INVALID")
        3 -> GmNote("2005_EQUINOX_3.4_F_MALIBU_GRAND_AM_3.5_8","LIMITS_AND_VALUE_DIVIDE_1000")
        4 -> GmNote("2005_EQUINOX_3.4_F_MALIBU_GRAND_AM_3.5_8","VALUE_MULTIPLY_10")
        5 -> GmNote("2007_BUICK_LUCERNE_3.8_VIN_2","TABLE_C6_NOTE_TEXT_6C_MISMATCH_REVIEW_DTC_P0446")
        6 -> GmNote("2006_LUCERNE_4.6_Y_DTS_4.6_Y_OR_9","LIMITS_AND_VALUE_MULTIPLY_4_CLAMP_KPA")
        7 -> GmNote("2007_SOLSTICE_SKY_2.0_VIN_X","CYLINDER_MAPPING_A3_3_A4_4_A5_2")
        8 -> GmNote("2010_LISTED_GM_2.0_OR_3.6_VIN_X","EQUALITY_MAY_BE_FAILURE")
        9 -> GmNote("2010_LISTED_GM_3.6_VIN_X","EQUALITY_MAY_BE_FAILURE")
        10 -> GmNote("2011_CRUZE_1.8_VIN_H","VALUES_MAY_BE_UNAVAILABLE")
        11 -> GmNote("2011_CRUZE_1.8_VIN_H","TEST_UNSUPPORTED_VALUES_INVALID")
        12 -> GmNote("EXACT_3A_C0_31_RESPONSE","EQUALITY_MAY_BE_FAILURE")
        13 -> GmNote("HYBRID_ELECTRIC_THROUGH_2013","VARIANT_SCOPE")
        14 -> GmNote("THROUGH_2016_EXCEPT_2016_COLORADO_CANYON_LKH_LWN","VARIANT_SCOPE")
        15 -> GmNote("2016_COLORADO_CANYON_LKH_LWN","VARIANT_SCOPE")
        16 -> GmNote("2017_AND_LATER","VARIANT_SCOPE")
        17 -> GmNote("2018_AND_LATER","VARIANT_SCOPE")
        18 -> GmNote("2019_AND_LATER","VARIANT_SCOPE")
        19 -> GmNote("2020_AND_LATER","VARIANT_SCOPE")
        20 -> GmNote("2021_AND_LATER","VARIANT_SCOPE")
        21 -> GmNote("2022_AND_LATER","VARIANT_SCOPE")
        else -> null
    }
    /** Pair-only documentary evidence, never a fallback for an exact triple. */
    data class GmPairWarning(val footnote:Int,val issue:String)
    fun gmPairWarning(mid:Int,tid:Int):GmPairWarning? = when {
        mid == 0x39 && tid == 0x3B -> GmPairWarning(2,"UASID_NOT_PUBLISHED")
        mid == 0x3D && tid == 0x6C -> GmPairWarning(5,"NOTE_TID_MISMATCH")
        else -> null
    }
    private val gmCandidates=mapOf(
        // Exact standard tests explicitly listed in the GM reference; no SAE override.
        0x01010A to GmCandidate("lambda-rich-to-lean-threshold",null),
        0x01020A to GmCandidate("lambda-lean-to-rich-threshold",null),
        0x01030A to GmCandidate("lambda-switch-low-voltage",null),
        0x01040A to GmCandidate("lambda-switch-high-voltage",null),
        0x010510 to GmCandidate("lambda-rich-to-lean-switch-time",null),
        0x010610 to GmCandidate("lambda-lean-to-rich-switch-time",null),
        0x01070A to GmCandidate("lambda-cycle-min-voltage",null),
        0x01080A to GmCandidate("lambda-cycle-max-voltage",null),
        0x010A10 to GmCandidate("lambda-sensor-period",null),
        0x05010A to GmCandidate("lambda-rich-to-lean-threshold",null),
        0x05020A to GmCandidate("lambda-lean-to-rich-threshold",null),
        0x05030A to GmCandidate("lambda-switch-low-voltage",null),
        0x05040A to GmCandidate("lambda-switch-high-voltage",null),
        0x050510 to GmCandidate("lambda-rich-to-lean-switch-time",null),
        0x050610 to GmCandidate("lambda-lean-to-rich-switch-time",null),
        0x05070A to GmCandidate("lambda-cycle-min-voltage",null),
        0x05080A to GmCandidate("lambda-cycle-max-voltage",null),
        0x050A10 to GmCandidate("lambda-sensor-period",null),
        0x020510 to GmCandidate("post-catalyst-rich-to-lean-gradient-time",null),
        0x02070A to GmCandidate("lambda-cycle-min-voltage",null),
        0x02080A to GmCandidate("lambda-cycle-max-voltage",null),
        0x060510 to GmCandidate("post-catalyst-rich-to-lean-gradient-time",null),
        0x06070A to GmCandidate("lambda-cycle-min-voltage",null),
        0x06080A to GmCandidate("lambda-cycle-max-voltage",null),
        0x018220 to GmCandidate("lambda-transition-ratio",null),
        0x018305 to GmCandidate("lambda-dynamic-response",null),
        0x01830A to GmCandidate("lambda-half-period-low-threshold",null),
        0x01840A to GmCandidate("lambda-half-period-high-threshold",null),
        0x018485 to GmCandidate("lambda-secondary-trim",null),
        0x018510 to GmCandidate("lambda-half-period-rich-to-lean",null),
        0x018610 to GmCandidate("lambda-half-period-lean-to-rich",null),
        0x018710 to GmCandidate("lambda-half-period-sum",null),
        0x018890 to GmCandidate("lambda-transition-asymmetry",3),
        0x018906 to GmCandidate("wideband-slow-response",null),
        0x018EB1 to GmCandidate("lambda-average-slope",null),
        0x011006 to GmCandidate("wideband-slow-response",1),
        0x018016 to GmCandidate("pm-temperature-plausibility",null),
        0x01802B to GmCandidate("lambda-rich-to-lean-switch-count",10),
        0x018124 to GmCandidate("pm-temperature-performance-count",16),
        0x01812B to GmCandidate("lambda-lean-to-rich-switch-count",10),
        0x018241 to GmCandidate("pm-shunt-current",16),
        0x018341 to GmCandidate("pm-regeneration-electrode-current",16),
        0x018404 to GmCandidate("pm-regeneration-electrode-difference",16),
        0x01850C to GmCandidate("pm-protection-tube-voltage",16),
        0x018724 to GmCandidate("pm-sensitivity-count",16),
        0x018941 to GmCandidate("pm-circuit-low-current",21),
        0x018FB1 to GmCandidate("lambda-positive-slope",null),
        0x0190B1 to GmCandidate("lambda-negative-slope",null),
        0x019190 to GmCandidate("lambda-delayed-rich-to-lean",11),
        0x019290 to GmCandidate("lambda-delayed-lean-to-rich",11),
        0x019310 to GmCandidate("lambda-dynamic-period",16),
        0x019490 to GmCandidate("lambda-dynamic-symmetry",16),
        0x019583 to GmCandidate("pm-protection-tube-signed-performance",21),
        0x019641 to GmCandidate("pm-processor-current",21),
        0x01981E to GmCandidate("lambda-stuck-lean-ratio",null),
        0x01990A to GmCandidate("lambda-stuck-lean-voltage",null),
        0x019A10 to GmCandidate("lambda-stuck-lean-time",null),
        0x019B10 to GmCandidate("lambda-stuck-rich-time",null),
        0x01D024 to GmCandidate("lambda-overrun-plausibility-count",null),
        0x01D124 to GmCandidate("lambda-dynamic-signal-count",null),
        0x01D210 to GmCandidate("nox-high-to-low-time",null),
        0x01D211 to GmCandidate("nox-dynamic-response-time",null),
        0x01D386 to GmCandidate("nox-high-signal",null),
        0x01D424 to GmCandidate("nox-signal-debounce-count",null),
        0x01D486 to GmCandidate("nox-low-signal",null),
        0x01D5AF to GmCandidate("nox-signal-ewma",null),
        0x01D5B0 to GmCandidate("nox-signal-ewma",null),
        0x01E010 to GmCandidate("lambda-increasing-low-time",null),
        0x01E090 to GmCandidate("lambda-increasing-signed-time",16),
        0x01E110 to GmCandidate("lambda-increasing-high-time",null),
        0x01E210 to GmCandidate("lambda-decreasing-low-time",null),
        0x01E290 to GmCandidate("lambda-decreasing-signed-time",16),
        0x01E310 to GmCandidate("lambda-decreasing-high-time",14),
        0x01E320 to GmCandidate("lambda-decreasing-high-ratio",15),
        0x01E430 to GmCandidate("oxygen-part-load-high",null),
        0x01E530 to GmCandidate("oxygen-part-load-low",null),
        0x01E610 to GmCandidate("nox-low-to-high-delay",15),
        0x01E611 to GmCandidate("nox-low-to-high-time",14),
        0x01E720 to GmCandidate("nox-low-to-high-ratio",null),
        0x01E8B0 to GmCandidate("oxygen-overrun-plausibility-percent",null),
        0x01E824 to GmCandidate("oxygen-overrun-plausibility-count",17),
        0x01E9B0 to GmCandidate("oxygen-load-plausibility-percent",null),
        0x01E924 to GmCandidate("oxygen-load-plausibility-count",17),
        0x01EA24 to GmCandidate("nox-heater-sense-count",null),
        0x01D624 to GmCandidate("nox-high-to-low-count",16),
        0x01ED24 to GmCandidate("oxygen-load-plausibility-count",17),
        0x01EDB0 to GmCandidate("oxygen-overrun-plausibility-percent",16),
        0x01EE24 to GmCandidate("oxygen-load-plausibility-count",17),
        0x01EEB0 to GmCandidate("oxygen-load-plausibility-percent",16),
        0x01EF20 to GmCandidate("nox-self-diagnostic-ratio",16),
        0x01F010 to GmCandidate("lambda-increasing-low-time",16),
        0x01F090 to GmCandidate("lambda-sensor2-increasing-signed-time",16),
        0x01F110 to GmCandidate("lambda-increasing-high-time",16),
        0x01F210 to GmCandidate("lambda-decreasing-low-time",16),
        0x01F290 to GmCandidate("lambda-sensor2-decreasing-signed-time",16),
        0x01F320 to GmCandidate("lambda-decreasing-high-ratio",16),
        0x01F482 to GmCandidate("nox-sensor1-min-offset",16),
        0x01F582 to GmCandidate("nox-sensor2-min-offset",16),
        0x01F604 to GmCandidate("nox-sensor2-slow-response",16),
        0x01F782 to GmCandidate("nox-sensor3-min-offset",16),
        0x01F820 to GmCandidate("nox-sensor3-self-diagnostic-ratio",16),
        0x01F990 to GmCandidate("lambda-sensor3-increasing-time",16),
        0x01FA90 to GmCandidate("lambda-sensor3-decreasing-time",16),
        0x01FB24 to GmCandidate("oxygen-sensor3-overrun-count",17),
        0x01FBB0 to GmCandidate("oxygen-sensor3-overrun-percent",16),
        0x01FC24 to GmCandidate("oxygen-sensor3-load-count",17),
        0x01FCB0 to GmCandidate("oxygen-sensor3-load-percent",16),
        0x020520 to GmCandidate("post-catalyst-fuel-cut-transition",null),
        0x028016 to GmCandidate("pm-temperature-plausibility",16),
        0x028124 to GmCandidate("pm-temperature-performance-count",16),
        0x02810A to GmCandidate("lambda-functional-max-voltage",8),
        0x028241 to GmCandidate("pm-shunt-current",16),
        0x02820A to GmCandidate("lambda-functional-min-voltage",8),
        0x028341 to GmCandidate("pm-regeneration-electrode-current",16),
        0x028404 to GmCandidate("pm-regeneration-electrode-difference",16),
        0x02850C to GmCandidate("pm-protection-tube-voltage",16),
        0x028610 to GmCandidate("post-catalyst-rich-to-lean-delay",null),
        0x028635 to GmCandidate("post-catalyst-rich-to-lean-delay",null),
        0x028724 to GmCandidate("pm-sensitivity-count",16),
        0x028941 to GmCandidate("pm-circuit-low-current",21),
        0x028A24 to GmCandidate("post-catalyst-open-test",null),
        0x028B0A to GmCandidate("post-catalyst-rich-test",null),
        0x028C0A to GmCandidate("post-catalyst-lean-test",null),
        0x02910A to GmCandidate("post-catalyst-initial-rich-to-lean-delay",null),
        0x02920A to GmCandidate("post-catalyst-initial-lean-to-rich-delay",null),
        0x029303 to GmCandidate("post-catalyst-slow-rich-to-lean",null),
        0x029311 to GmCandidate("post-catalyst-rich-to-lean-gradient-time",16),
        0x029403 to GmCandidate("post-catalyst-slow-lean-to-rich",null),
        0x029583 to GmCandidate("pm-protection-tube-signed-performance",21),
        0x029641 to GmCandidate("pm-processor-current",21),
        0x02D024 to GmCandidate("lambda-overrun-plausibility-count",16),
        0x02D030 to GmCandidate("lambda-overrun-plausibility-percent",16),
        0x02D124 to GmCandidate("lambda-dynamic-signal-count",16),
        0x02D210 to GmCandidate("nox-high-to-low-time",16),
        0x02D424 to GmCandidate("nox-signal-debounce-count",16),
        0x02D501 to GmCandidate("nox-insufficient-peak",null),
        0x02D5AF to GmCandidate("nox-signal-ewma",null),
        0x02D5B0 to GmCandidate("nox-signal-ewma",16),
        0x02D601 to GmCandidate("nox-performance",14),
        0x02D730 to GmCandidate("oxygen-part-load-high",null),
        0x02D830 to GmCandidate("oxygen-part-load-low",null),
        0x02E010 to GmCandidate("lambda-increasing-low-time",16),
        0x02E020 to GmCandidate("nox-self-diagnostic-ratio",15),
        0x02E081 to GmCandidate("nox-self-diagnostic-signed",14),
        0x02E090 to GmCandidate("lambda-sensor1-increasing-signed-time",16),
        0x02E0AF to GmCandidate("nox-self-diagnostic-signed",16),
        0x02E110 to GmCandidate("lambda-increasing-high-time",16),
        0x02E181 to GmCandidate("nox-stuck-in-range",null),
        0x02E1AF to GmCandidate("nox-stuck-in-range",16),
        0x02E210 to GmCandidate("lambda-decreasing-low-time",16),
        0x02E281 to GmCandidate("nox-self-diagnostic-abort",null),
        0x02E290 to GmCandidate("lambda-sensor1-decreasing-signed-time",16),
        0x02E320 to GmCandidate("lambda-decreasing-high-ratio",16),
        0x02E610 to GmCandidate("nox-low-to-high-delay",16),
        0x02E720 to GmCandidate("nox-low-to-high-ratio",16),
        0x02E824 to GmCandidate("oxygen-overrun-plausibility-count",17),
        0x02E8B0 to GmCandidate("oxygen-overrun-plausibility-percent",null),
        0x02E924 to GmCandidate("oxygen-load-plausibility-count",17),
        0x02E9B0 to GmCandidate("oxygen-load-plausibility-percent",null),
        0x02EA24 to GmCandidate("nox-heater-sense-count",null),
        0x02ED24 to GmCandidate("oxygen-overrun-plausibility-count",17),
        0x02EDB0 to GmCandidate("oxygen-overrun-plausibility-percent",16),
        0x02EE24 to GmCandidate("oxygen-load-plausibility-count",17),
        0x02EEB0 to GmCandidate("oxygen-load-plausibility-percent",16),
        0x02EF20 to GmCandidate("nox-self-diagnostic-ratio",16),
        0x02F010 to GmCandidate("lambda-increasing-low-time",null),
        0x02F090 to GmCandidate("lambda-increasing-signed-time",16),
        0x02F110 to GmCandidate("lambda-increasing-high-time",null),
        0x02F210 to GmCandidate("lambda-decreasing-low-time",null),
        0x02F290 to GmCandidate("lambda-decreasing-signed-time",16),
        0x02F320 to GmCandidate("lambda-decreasing-high-ratio",null),
        0x02F482 to GmCandidate("nox-sensor1-min-offset",16),
        0x02F582 to GmCandidate("nox-sensor2-min-offset",16),
        0x02F604 to GmCandidate("nox-sensor2-slow-response",16),
        0x02F782 to GmCandidate("nox-sensor3-min-offset",16),
        0x02F820 to GmCandidate("nox-sensor3-self-diagnostic-ratio",16),
        0x02F990 to GmCandidate("lambda-sensor3-increasing-time",16),
        0x02FA90 to GmCandidate("lambda-sensor3-decreasing-time",16),
        0x02FB24 to GmCandidate("oxygen-sensor3-overrun-count",17),
        0x02FBB0 to GmCandidate("oxygen-sensor3-overrun-percent",16),
        0x02FC24 to GmCandidate("oxygen-sensor3-load-count",17),
        0x02FCB0 to GmCandidate("oxygen-sensor3-load-percent",16),
        0x038016 to GmCandidate("pm-temperature-plausibility",null),
        0x038124 to GmCandidate("pm-temperature-performance-count",null),
        0x038241 to GmCandidate("pm-shunt-current",null),
        0x038341 to GmCandidate("pm-regeneration-electrode-current",null),
        0x038404 to GmCandidate("pm-regeneration-electrode-difference",null),
        0x03850C to GmCandidate("pm-protection-tube-voltage",null),
        0x038724 to GmCandidate("pm-sensitivity-count",null),
        0x038941 to GmCandidate("pm-circuit-low-current",21),
        0x038A24 to GmCandidate("post-catalyst-open-test",null),
        0x038B0A to GmCandidate("post-catalyst-rich-test",null),
        0x038C0A to GmCandidate("post-catalyst-lean-test",null),
        0x03910A to GmCandidate("post-catalyst-initial-rich-to-lean-delay",null),
        0x03920A to GmCandidate("post-catalyst-initial-lean-to-rich-delay",null),
        0x039303 to GmCandidate("post-catalyst-slow-rich-to-lean",null),
        0x039403 to GmCandidate("post-catalyst-slow-lean-to-rich",null),
        0x039583 to GmCandidate("pm-protection-tube-signed-performance",21),
        0x039641 to GmCandidate("pm-processor-current",21),
        0x03D024 to GmCandidate("lambda-overrun-plausibility-count",16),
        0x03D124 to GmCandidate("lambda-dynamic-signal-count",16),
        0x03D210 to GmCandidate("nox-high-to-low-time",16),
        0x03D424 to GmCandidate("nox-signal-debounce-count",16),
        0x03D5AF to GmCandidate("nox-signal-ewma",16),
        0x03D5B0 to GmCandidate("nox-signal-ewma",16),
        0x03D601 to GmCandidate("nox-performance",16),
        0x03D624 to GmCandidate("nox-high-to-low-count",16),
        0x03E090 to GmCandidate("lambda-sensor1-increasing-signed-time",16),
        0x03E010 to GmCandidate("lambda-increasing-low-time",16),
        0x03E0AF to GmCandidate("nox-self-diagnostic-signed",16),
        0x03E110 to GmCandidate("lambda-increasing-high-time",16),
        0x03E210 to GmCandidate("lambda-decreasing-low-time",16),
        0x03E281 to GmCandidate("nox-self-diagnostic-abort",16),
        0x03E290 to GmCandidate("lambda-sensor1-decreasing-signed-time",16),
        0x03E320 to GmCandidate("lambda-decreasing-high-ratio",16),
        0x03E610 to GmCandidate("nox-low-to-high-delay",16),
        0x03E720 to GmCandidate("nox-low-to-high-ratio",16),
        0x03E824 to GmCandidate("oxygen-overrun-plausibility-count",17),
        0x03E8B0 to GmCandidate("oxygen-overrun-plausibility-percent",16),
        0x03E924 to GmCandidate("oxygen-load-plausibility-count",17),
        0x03E9B0 to GmCandidate("oxygen-load-plausibility-percent",16),
        0x03ED24 to GmCandidate("oxygen-overrun-plausibility-count",17),
        0x03EDB0 to GmCandidate("oxygen-overrun-plausibility-percent",16),
        0x03EE24 to GmCandidate("oxygen-load-plausibility-count",17),
        0x03EEB0 to GmCandidate("oxygen-load-plausibility-percent",16),
        0x03EF20 to GmCandidate("nox-self-diagnostic-ratio",16),
        0x03F010 to GmCandidate("lambda-increasing-low-time",16),
        0x03F090 to GmCandidate("lambda-sensor2-increasing-signed-time",16),
        0x03F110 to GmCandidate("lambda-increasing-high-time",16),
        0x03F210 to GmCandidate("lambda-decreasing-low-time",16),
        0x03F290 to GmCandidate("lambda-sensor2-decreasing-signed-time",16),
        0x03F320 to GmCandidate("lambda-decreasing-high-ratio",16),
        0x03F482 to GmCandidate("nox-sensor1-min-offset",16),
        0x03F582 to GmCandidate("nox-sensor2-min-offset",16),
        0x03F604 to GmCandidate("nox-sensor2-slow-response",16),
        0x03F782 to GmCandidate("nox-sensor3-min-offset",16),
        0x03F820 to GmCandidate("nox-sensor3-self-diagnostic-ratio",16),
        0x03F92F to GmCandidate("pm-sensitivity-percent",16),
        0x03F990 to GmCandidate("lambda-sensor3-increasing-time",16),
        0x03FA90 to GmCandidate("lambda-sensor3-decreasing-time",16),
        0x03FB24 to GmCandidate("oxygen-sensor3-overrun-count",17),
        0x03FBB0 to GmCandidate("oxygen-sensor3-overrun-percent",16),
        0x03FC24 to GmCandidate("oxygen-sensor3-load-count",17),
        0x03FCB0 to GmCandidate("oxygen-sensor3-load-percent",16),
        0x03FD41 to GmCandidate("pm-shunt-current",16),
        0x03FE2F to GmCandidate("pm-protection-tube-integrated-voltage-percent",16),
        0x048016 to GmCandidate("pm-temperature-plausibility",16),
        0x048124 to GmCandidate("pm-temperature-performance-count",16),
        0x048241 to GmCandidate("pm-shunt-current",16),
        0x048341 to GmCandidate("pm-regeneration-electrode-current",16),
        0x048404 to GmCandidate("pm-regeneration-electrode-difference",16),
        0x04850C to GmCandidate("pm-protection-tube-voltage",16),
        0x048941 to GmCandidate("pm-circuit-low-current",21),
        0x048724 to GmCandidate("pm-sensitivity-count",16),
        0x049583 to GmCandidate("pm-protection-tube-signed-performance",21),
        0x049641 to GmCandidate("pm-processor-current",21),
        0x04D024 to GmCandidate("lambda-overrun-plausibility-count",16),
        0x04D124 to GmCandidate("lambda-dynamic-signal-count",16),
        0x04D210 to GmCandidate("nox-high-to-low-time",16),
        0x04D424 to GmCandidate("nox-signal-debounce-count",16),
        0x04D5AF to GmCandidate("nox-signal-ewma",16),
        0x04D5B0 to GmCandidate("nox-signal-ewma",16),
        0x04D624 to GmCandidate("nox-high-to-low-count",16),
        0x04E010 to GmCandidate("lambda-increasing-low-time",16),
        0x04E090 to GmCandidate("lambda-sensor1-increasing-signed-time",16),
        0x04E110 to GmCandidate("lambda-increasing-high-time",16),
        0x04E210 to GmCandidate("lambda-decreasing-low-time",16),
        0x04E290 to GmCandidate("lambda-sensor1-decreasing-signed-time",16),
        0x04E320 to GmCandidate("lambda-decreasing-high-ratio",16),
        0x04E610 to GmCandidate("nox-low-to-high-delay",16),
        0x04E720 to GmCandidate("nox-low-to-high-ratio",16),
        0x04E824 to GmCandidate("oxygen-overrun-plausibility-count",17),
        0x04E8B0 to GmCandidate("oxygen-overrun-plausibility-percent",16),
        0x04E924 to GmCandidate("oxygen-load-plausibility-count",17),
        0x04E9B0 to GmCandidate("oxygen-load-plausibility-percent",16),
        0x04ED24 to GmCandidate("oxygen-overrun-plausibility-count",17),
        0x04EDB0 to GmCandidate("oxygen-overrun-plausibility-percent",16),
        0x04EE24 to GmCandidate("oxygen-load-plausibility-count",17),
        0x04EEB0 to GmCandidate("oxygen-load-plausibility-percent",16),
        0x04EF20 to GmCandidate("nox-self-diagnostic-ratio",16),
        0x04F010 to GmCandidate("lambda-increasing-low-time",16),
        0x04F090 to GmCandidate("lambda-sensor2-increasing-signed-time",16),
        0x04F110 to GmCandidate("lambda-increasing-high-time",16),
        0x04F210 to GmCandidate("lambda-decreasing-low-time",16),
        0x04F290 to GmCandidate("lambda-sensor2-decreasing-signed-time",16),
        0x04F320 to GmCandidate("lambda-decreasing-high-ratio",16),
        0x04F482 to GmCandidate("nox-sensor1-min-offset",16),
        0x04F582 to GmCandidate("nox-sensor2-min-offset",16),
        0x04F604 to GmCandidate("nox-sensor2-slow-response",16),
        0x04F782 to GmCandidate("nox-sensor3-min-offset",16),
        0x04F820 to GmCandidate("nox-sensor3-self-diagnostic-ratio",16),
        0x04F990 to GmCandidate("lambda-sensor3-increasing-time",16),
        0x04FA90 to GmCandidate("lambda-sensor3-decreasing-time",16),
        0x04FB24 to GmCandidate("oxygen-sensor4-overrun-count",17),
        0x04FBB0 to GmCandidate("oxygen-sensor3-overrun-percent",16),
        0x04FC24 to GmCandidate("oxygen-sensor4-load-count",17),
        0x04FCB0 to GmCandidate("oxygen-sensor3-load-percent",16),
        0x078A24 to GmCandidate("post-catalyst-open-test",null),
        0x078B0A to GmCandidate("post-catalyst-rich-test",null),
        0x078C0A to GmCandidate("post-catalyst-lean-test",null),
        0x07910A to GmCandidate("post-catalyst-initial-rich-to-lean-delay",null),
        0x07920A to GmCandidate("post-catalyst-initial-lean-to-rich-delay",null),
        0x079303 to GmCandidate("post-catalyst-slow-rich-to-lean",null),
        0x079403 to GmCandidate("post-catalyst-slow-lean-to-rich",null),
        0x21A206 to GmCandidate("oxidation-catalyst-passive-efficiency",null),
        0x21A239 to GmCandidate("oxidation-catalyst-passive-efficiency",16),
        0x21A384 to GmCandidate("main-catalyst-efficiency",16),
        0x21A484 to GmCandidate("pre-catalyst-efficiency",16),
        0x21A511 to GmCandidate("doc2-dpf-regeneration-efficiency",16),
        0x21A684 to GmCandidate("nox-no2-feed-gas-monitor",18),
        0x21A783 to GmCandidate("catalyst-system-low-efficiency",20),
        0x31A02F to GmCandidate("egr-slow-increasing-flow",15),
        0x31A082 to GmCandidate("egr-slow-increasing-flow",14),
        0x31A12F to GmCandidate("egr-slow-decreasing-flow",15),
        0x31A182 to GmCandidate("egr-slow-decreasing-flow",14),
        0x31A205 to GmCandidate("egr-cooler-efficiency",16),
        0x31A206 to GmCandidate("egr-cooler-efficiency",null),
        0x31A382 to GmCandidate("egr-excessive-flow",null),
        0x31A482 to GmCandidate("egr-insufficient-flow",null),
        0x31A52F to GmCandidate("egr-b-slow-increasing-flow",16),
        0x31A62F to GmCandidate("egr-b-slow-decreasing-flow",16),
        0x31A705 to GmCandidate("egr-low-pressure-cooler-efficiency",null),
        0x31A8FD to GmCandidate("egrf-deceleration-service-test",null),
        0x31A9FD to GmCandidate("egrf-quick-test",6),
        0x31AA24 to GmCandidate("oxygen-positive-rationality-count",null),
        0x31AB24 to GmCandidate("oxygen-negative-rationality-count",null),
        0x31AC24 to GmCandidate("throttle-airflow-positive-deviation",null),
        0x31AD24 to GmCandidate("throttle-airflow-negative-deviation",null),
        0x31AE24 to GmCandidate("airflow-positive-egr-excessive-variant-unresolved",null),
        0x31AF24 to GmCandidate("airflow-negative-egr-insufficient-variant-unresolved",null),
        0x31B024 to GmCandidate("egr-low-pressure-insufficient-flow",17),
        0x31B182 to GmCandidate("egr-high-pressure-model-insufficient-flow",19),
        0x31B282 to GmCandidate("egr-low-pressure-model-insufficient-flow",19),
        0x31B382 to GmCandidate("egr-high-pressure-model-excessive-flow",19),
        0x31B482 to GmCandidate("egr-low-pressure-model-excessive-flow",19),
        0x35B2AF to GmCandidate("vvlr-oil-valve1-stuck-high",16),
        0x35B3AF to GmCandidate("vvlr-oil-valve1-stuck-low",16),
        0x35B4AF to GmCandidate("vvlr-oil-valve2-stuck-high",16),
        0x35B5AF to GmCandidate("vvlr-oil-valve2-stuck-low",16),
        0x35C024 to GmCandidate("sliding-cam-a-actuator-a-profile-performance",16),
        0x35C124 to GmCandidate("sliding-cam-a-actuator-b-profile-performance",16),
        0x35C224 to GmCandidate("sliding-cam-a-actuator-c-profile-performance",16),
        0x35C324 to GmCandidate("sliding-cam-a-actuator-d-profile-performance",16),
        0x35C424 to GmCandidate("sliding-cam-a-actuator-e-profile-performance",16),
        0x35C524 to GmCandidate("sliding-cam-a-actuator-f-profile-performance",16),
        0x35C624 to GmCandidate("sliding-cam-a-actuator-g-profile-performance",16),
        0x35C724 to GmCandidate("sliding-cam-a-actuator-h-profile-performance",16),
        0x35CA24 to GmCandidate("sliding-cam-a-position-sensor-a-performance",16),
        0x35CB24 to GmCandidate("sliding-cam-a-position-sensor-b-performance",16),
        0x35CC24 to GmCandidate("sliding-cam-a-position-sensor-c-performance",16),
        0x35CD24 to GmCandidate("sliding-cam-a-position-sensor-d-performance",16),
        0x35CE24 to GmCandidate("sliding-cam-a-position-sensor-e-performance",16),
        0x35CF24 to GmCandidate("sliding-cam-a-position-sensor-f-performance",16),
        0x35D024 to GmCandidate("sliding-cam-a-sleeve-sensor-a-performance",16),
        0x35D124 to GmCandidate("sliding-cam-a-sleeve-sensor-b-performance",16),
        0x35D224 to GmCandidate("sliding-cam-a-actuator-a-pin-stuck",16),
        0x35D324 to GmCandidate("sliding-cam-a-actuator-b-pin-stuck",16),
        0x35D424 to GmCandidate("sliding-cam-a-actuator-c-pin-stuck",16),
        0x35D524 to GmCandidate("sliding-cam-a-actuator-d-pin-stuck",16),
        0x35D624 to GmCandidate("sliding-cam-a-actuator-e-pin-stuck",16),
        0x35D724 to GmCandidate("sliding-cam-a-actuator-f-pin-stuck",16),
        0x35D824 to GmCandidate("sliding-cam-a-actuator-g-pin-stuck",16),
        0x35D924 to GmCandidate("sliding-cam-a-actuator-h-pin-stuck",16),
        0x35DA24 to GmCandidate("sliding-cam-a-sleeve-sensor-a-unintended-shift",16),
        0x35DB24 to GmCandidate("sliding-cam-a-sleeve-sensor-b-unintended-shift",16),
        0x36C024 to GmCandidate("sliding-cam-b-actuator-a-profile-performance",16),
        0x36C124 to GmCandidate("sliding-cam-b-actuator-b-profile-performance",16),
        0x36C224 to GmCandidate("sliding-cam-b-actuator-c-profile-performance",16),
        0x36C324 to GmCandidate("sliding-cam-b-actuator-d-profile-performance",16),
        0x36C424 to GmCandidate("sliding-cam-b-sleeve-sensor-a-performance",16),
        0x36C524 to GmCandidate("sliding-cam-b-sleeve-sensor-b-performance",16),
        0x36C624 to GmCandidate("sliding-cam-b-actuator-a-pin-stuck",16),
        0x36C724 to GmCandidate("sliding-cam-b-actuator-b-pin-stuck",16),
        0x36C824 to GmCandidate("sliding-cam-b-actuator-c-pin-stuck",16),
        0x36C924 to GmCandidate("sliding-cam-b-actuator-d-pin-stuck",16),
        0x36CA24 to GmCandidate("sliding-cam-b-sleeve-sensor-a-unintended-shift",16),
        0x36CB24 to GmCandidate("sliding-cam-b-sleeve-sensor-b-unintended-shift",16),
        0x3AEC0A to GmCandidate("evap-large-leak-erev-test1",null),
        0x3AED0A to GmCandidate("evap-large-leak-erev-test2",null),
        0x3AEEFD to GmCandidate("evap-large-leak-erev-test3",null),
        0x3CC332 to GmCandidate("evap-small-leak-diameter",null),
        0x3CC3B0 to GmCandidate("evap-small-leak-slope",null),
        0x3CC805 to GmCandidate("evap-natural-vacuum-small-leak",null),
        0x3CC820 to GmCandidate("evap-natural-vacuum-small-leak",null),
        0x3CC8FD to GmCandidate("evap-natural-vacuum-small-leak",null),
        0x3CC920 to GmCandidate("evap-natural-vacuum-rezero",null),
        0x3CC9FE to GmCandidate("evap-canister-vent-valve-stuck-closed",null),
        0x3CCA24 to GmCandidate("evap-fuel-level-plausibility",null),
        0x3CCB24 to GmCandidate("evap-natural-vacuum-plausibility",null),
        0x3CCBFE to GmCandidate("evap-canister-purge-valve-stuck-open",null),
        0x3CE00A to GmCandidate("evap-small-leak-test1-variant-unresolved",null),
        0x3CE10A to GmCandidate("evap-small-leak-test2-variant-unresolved",null),
        0x3CE2FD to GmCandidate("evap-small-leak-pressure-variant-unresolved",null),
        0x3CE3FD to GmCandidate("evap-dcv-ldp-leak-pressure-variant-unresolved",null),
        0x3CE42E to GmCandidate("evap-vent-stuck-open-boolean-variant-unresolved",null),
        0x3CE5FE to GmCandidate("evap-vent-valve-stuck-open-pressure",null),
        0x3CE62E to GmCandidate("evap-vent-valve-stuck-closed-boolean",null),
        0x3CE7FE to GmCandidate("evap-vent-valve-stuck-closed-pressure",null),
        0x3CE8FD to GmCandidate("evap-vent-valve-stuck-closed-kpa",null),
        0x3CE9FD to GmCandidate("evap-pump-tank-restriction-pressure",16),
        0x41EA24 to GmCandidate("nox-heater-sense-sensor1",null),
        0x41EC24 to GmCandidate("nox-heater-sense-sensor1",16),
        0x41ED24 to GmCandidate("nox-heater-sense-sensor3",21),
        0x42EA24 to GmCandidate("nox-heater-sense-sensor2",null),
        0x42EC24 to GmCandidate("nox-heater-sense-sensor2",16),
        0x42ED24 to GmCandidate("nox-heater-sense-sensor3",21),
        0x43D011 to GmCandidate("heater-activation-duration",null),
        0x43D10F to GmCandidate("heater-current-feedback",null),
        0x43D224 to GmCandidate("heater-feedback-sample-count",null),
        0x43D384 to GmCandidate("heater-resistance-deviation",null),
        0x43EA24 to GmCandidate("nox-heater-sense-sensor3",16),
        0x43EC24 to GmCandidate("nox-heater-sense-sensor3",16),
        0x43ED24 to GmCandidate("nox-heater-sense-sensor3",21),
        0x44EA24 to GmCandidate("nox-heater-sense-sensor4",16),
        0x44EC24 to GmCandidate("nox-heater-sense-sensor4",16),
        0x051006 to GmCandidate("wideband-slow-response",1),
        0x05802B to GmCandidate("lambda-rich-to-lean-switch-count",null),
        0x05812B to GmCandidate("lambda-lean-to-rich-switch-count",null),
        0x058220 to GmCandidate("lambda-transition-ratio",null),
        0x05830A to GmCandidate("lambda-half-period-low-threshold",null),
        0x05840A to GmCandidate("lambda-half-period-high-threshold",null),
        0x058510 to GmCandidate("lambda-half-period-rich-to-lean",null),
        0x058610 to GmCandidate("lambda-half-period-lean-to-rich",null),
        0x058710 to GmCandidate("lambda-half-period-sum",null),
        0x058890 to GmCandidate("lambda-transition-asymmetry",null),
        0x058906 to GmCandidate("wideband-slow-response",null),
        0x058EB1 to GmCandidate("lambda-average-slope",null),
        0x058FB1 to GmCandidate("lambda-positive-slope",null),
        0x0590B1 to GmCandidate("lambda-negative-slope",null),
        0x059190 to GmCandidate("lambda-delayed-rich-to-lean",null),
        0x059290 to GmCandidate("lambda-delayed-lean-to-rich",null),
        0x059310 to GmCandidate("lambda-dynamic-period",16),
        0x059490 to GmCandidate("lambda-dynamic-symmetry",16),
        0x05981E to GmCandidate("lambda-stuck-lean-ratio",null),
        0x05990A to GmCandidate("lambda-stuck-lean-voltage",null),
        0x059A10 to GmCandidate("lambda-stuck-lean-time",null),
        0x059B10 to GmCandidate("lambda-stuck-rich-time",null),
        0x060520 to GmCandidate("post-catalyst-fuel-cut-transition",null),
        0x06810A to GmCandidate("post-catalyst-below-target-voltage",9),
        0x06820A to GmCandidate("post-catalyst-above-target-voltage",null),
        0x068610 to GmCandidate("post-catalyst-rich-to-lean-delay",null),
        0x068A24 to GmCandidate("post-catalyst-open-test",null),
        0x068B0A to GmCandidate("post-catalyst-rich-test",null),
        0x068C0A to GmCandidate("post-catalyst-lean-test",null),
        0x06910A to GmCandidate("post-catalyst-initial-rich-to-lean-delay",null),
        0x06920A to GmCandidate("post-catalyst-initial-lean-to-rich-delay",null),
        0x069303 to GmCandidate("post-catalyst-slow-rich-to-lean",null),
        0x069403 to GmCandidate("post-catalyst-slow-lean-to-rich",null),
        0x218405 to GmCandidate("catalyst-normalized-ewma",8),
        0x21A001 to GmCandidate("catalyst-fuel-cut-exit",null),
        0x21A005 to GmCandidate("catalyst-normalized-diagnostic",null),
        0x21A086 to GmCandidate("catalyst-signed-osc-ratio",null),
        0x21A090 to GmCandidate("catalyst-osc-time-compensation",null),
        0x21A101 to GmCandidate("catalyst-fuel-cut-exit",null),
        0x228405 to GmCandidate("catalyst-normalized-ewma",9),
        0x22A001 to GmCandidate("catalyst-fuel-cut-exit",null),
        0x22A005 to GmCandidate("catalyst-normalized-diagnostic",null),
        0x22A086 to GmCandidate("catalyst-signed-osc-ratio",null),
        0x22A090 to GmCandidate("catalyst-osc-time-compensation",null),
        0x22A101 to GmCandidate("catalyst-fuel-cut-exit",16),
        0x359A9C to GmCandidate("vvt-exhaust-response",8),
        0x359B9C to GmCandidate("vvt-exhaust-angle-error",8),
        0x359D9C to GmCandidate("vvt-intake-response",8),
        0x359E9C to GmCandidate("vvt-intake-angle-error",8),
        0x35B024 to GmCandidate("vvt-intake-phaser-plausibility",null),
        0x35B124 to GmCandidate("vvt-exhaust-phaser-plausibility",null),
        0x369A9C to GmCandidate("vvt-exhaust-response",9),
        0x369B9C to GmCandidate("vvt-exhaust-angle-error",9),
        0x369D9C to GmCandidate("vvt-intake-response",9),
        0x369E9C to GmCandidate("vvt-intake-angle-error",9),
        0x36B024 to GmCandidate("vvt-intake-phaser-plausibility",null),
        0x36B124 to GmCandidate("vvt-exhaust-phaser-plausibility",null),
        0x398081 to GmCandidate("evap-tank-gross-leak",null),
        0x39B0FE to GmCandidate("evap-gross-leak-pressure",null),
        0x39B132 to GmCandidate("evap-gross-leak-diameter",null),
        0x3AC031 to GmCandidate("evap-weak-vacuum-volume",12),
        0x3AC03F to GmCandidate("evap-weak-vacuum-volume",null),
        0x3AC0FD to GmCandidate("evap-weak-vacuum-pressure",null),
        0x3AC111 to GmCandidate("evap-weak-vacuum-followup",null),
        0x3BC232 to GmCandidate("evap-small-leak-diameter",null),
        0x3BC2B0 to GmCandidate("evap-small-leak-slope",null),
        0x3C8005 to GmCandidate("evap-natural-vacuum-ewma",null),
        0x3CEA2E to GmCandidate("evap-pump-tank-restriction",17),
        0x3D8881 to GmCandidate("purge-valve-leak",null),
        0x3D8C81 to GmCandidate("canister-vent-restriction",null),
        0x3DC411 to GmCandidate("evap-purge-natural-vacuum-duration",null),
        0x3DC5FE to GmCandidate("purge-vacuum-pressure",null),
        0x3DC611 to GmCandidate("vent-restriction-duration",5),
        0x3DC7FD to GmCandidate("vent-restriction-pressure",null),
        0x3DC731 to GmCandidate("vent-restriction-volume",null),
        0x3DEAFE to GmCandidate("erev-vent-pressure",null),
        0x3DEBFD to GmCandidate("erev-purge-flow-pressure",null),
        0x3DEC24 to GmCandidate("erev-vent-performance-count",null),
        0x3DED24 to GmCandidate("purge-pump-off-speed",16),
        0x3DEE24 to GmCandidate("purge-pump-on-speed",16),
        0x3DEFFD to GmCandidate("purge-pump-system-pressure",16),
        0x3DF0FD to GmCandidate("purge-pump-assembly-pressure",16),
        0x3DF120 to GmCandidate("purge-pump-pressure-ratio",16),
        0x41D011 to GmCandidate("heater-activation-duration",null),
        0x41D10F to GmCandidate("heater-current-feedback",null),
        0x41D224 to GmCandidate("heater-feedback-sample-count",null),
        0x41D384 to GmCandidate("heater-resistance-deviation",null),
        0x42D011 to GmCandidate("heater-activation-duration",null),
        0x42D10F to GmCandidate("heater-current-feedback",null),
        0x42D224 to GmCandidate("heater-feedback-sample-count",null),
        0x42D384 to GmCandidate("heater-resistance-deviation",null),
        0x45D011 to GmCandidate("heater-activation-duration",null),
        0x45D10F to GmCandidate("heater-current-feedback",null),
        0x45D224 to GmCandidate("heater-feedback-sample-count",null),
        0x45D384 to GmCandidate("heater-resistance-deviation",null),
        0x46D011 to GmCandidate("heater-activation-duration",null),
        0x46D10F to GmCandidate("heater-current-feedback",null),
        0x46D224 to GmCandidate("heater-feedback-sample-count",null),
        0x46D384 to GmCandidate("heater-resistance-deviation",null),
        0x47D011 to GmCandidate("heater-activation-duration",null),
        0x47D10F to GmCandidate("heater-current-feedback",null),
        0x47D224 to GmCandidate("heater-feedback-sample-count",null),
        0x47D384 to GmCandidate("heater-resistance-deviation",null),
        0x418114 to GmCandidate("sensor-impedance",9),
        0x428114 to GmCandidate("sensor-impedance",8),
        0x458114 to GmCandidate("sensor-impedance",9),
        0x468114 to GmCandidate("sensor-impedance",9),
        0x41D311 to GmCandidate("heater-readiness-duration",null),
        0x41D496 to GmCandidate("sensor-tip-temperature",null),
        0x45D311 to GmCandidate("heater-readiness-duration",null),
        0x45D496 to GmCandidate("sensor-tip-temperature",null),
        0x42D514 to GmCandidate("heater-resistance-range",null),
        0x46D514 to GmCandidate("heater-resistance-range",null),
        0x418516 to GmCandidate("heater-temperature",null),
        0x418610 to GmCandidate("pm-heater-duration",16),
        0x428610 to GmCandidate("pm-heater-duration",16),
        0x438610 to GmCandidate("pm-heater-duration",null),
        0x448610 to GmCandidate("pm-heater-duration",16),
        0x41D424 to GmCandidate("uego-heater-temperature-count",null),
        0x42D496 to GmCandidate("uego-heater-temperature",16),
        0x44D313 to GmCandidate("heater-resistance",16),
        0x41D924 to GmCandidate("uego-heater-temperature-count",16),
        0x42D924 to GmCandidate("uego-heater-temperature-count",16),
        0x43D924 to GmCandidate("uego-heater-temperature-count",16),
        0x44D924 to GmCandidate("uego-heater-temperature-count",16),
        0x41FA11 to GmCandidate("pm-heater-regeneration-duration",16),
        0x42FA11 to GmCandidate("pm-heater-regeneration-duration",16),
        0x43FA11 to GmCandidate("pm-heater-regeneration-duration",16),
        0x44FA11 to GmCandidate("pm-heater-regeneration-duration",16),
        0x43E011 to GmCandidate("pm-heater-regeneration-duration",null),
        0x43E02F to GmCandidate("pm-regeneration-percentage",16),
        0x71E024 to GmCandidate("secondary-air-test-count",null),
        0x71E1FD to GmCandidate("secondary-air-on-pressure-error",null),
        0x71E2FD to GmCandidate("secondary-air-closed-valve-pressure-error",null),
        0x71E3FD to GmCandidate("secondary-air-off-pressure-error",null),
        0x71E502 to GmCandidate("secondary-air-pressure-variation",null),
        0x72E024 to GmCandidate("secondary-air-test-count",null),
        0x72E1FD to GmCandidate("secondary-air-on-pressure-error",null),
        0x72E2FD to GmCandidate("secondary-air-closed-valve-pressure-error",null),
        0x72E3FD to GmCandidate("secondary-air-off-pressure-error",null),
        0x72E502 to GmCandidate("secondary-air-pressure-variation",null),
        0x72E4FD to GmCandidate("secondary-air-interbank-pressure-difference",null),
        0x72E605 to GmCandidate("secondary-air-interbank-variation-ratio",16),
        0x81909C to GmCandidate("cylinder1-injection-retard",21),
        0x81919C to GmCandidate("cylinder1-injection-advance",21),
        0x81929C to GmCandidate("cylinder2-injection-retard",21),
        0x81939C to GmCandidate("cylinder2-injection-advance",21),
        0x81949C to GmCandidate("cylinder3-injection-retard",21),
        0x81959C to GmCandidate("cylinder3-injection-advance",21),
        0x81969C to GmCandidate("cylinder4-injection-retard",21),
        0x81979C to GmCandidate("cylinder4-injection-advance",21),
        0x81989C to GmCandidate("cylinder5-injection-retard",21),
        0x81999C to GmCandidate("cylinder5-injection-advance",21),
        0x819A9C to GmCandidate("cylinder6-injection-retard",21),
        0x819B9C to GmCandidate("cylinder6-injection-advance",21),
        0x819C9C to GmCandidate("cylinder7-injection-retard",21),
        0x819D9C to GmCandidate("cylinder7-injection-advance",21),
        0x819E9C to GmCandidate("cylinder8-injection-retard",21),
        0x819F9C to GmCandidate("cylinder8-injection-advance",21),
        0x81A13C to GmCandidate("cylinder1-injection-advance-time",14),
        0x81A18F to GmCandidate("cylinder1-injection-advance-time",15),
        0x81D13C to GmCandidate("cylinder1-injection-retard-time",14),
        0x81D18F to GmCandidate("cylinder1-injection-retard-time",15),
        0x81C024 to GmCandidate("cylinder1-injection-timing-count",20),
        0x81A23C to GmCandidate("cylinder2-injection-advance-time",14),
        0x81A28F to GmCandidate("cylinder2-injection-advance-time",15),
        0x81D23C to GmCandidate("cylinder2-injection-retard-time",14),
        0x81D28F to GmCandidate("cylinder2-injection-retard-time",15),
        0x81C124 to GmCandidate("cylinder2-injection-timing-count",20),
        0x81A33C to GmCandidate("cylinder3-injection-advance-time",14),
        0x81A38F to GmCandidate("cylinder3-injection-advance-time",15),
        0x81D33C to GmCandidate("cylinder3-injection-retard-time",14),
        0x81D38F to GmCandidate("cylinder3-injection-retard-time",15),
        0x81C224 to GmCandidate("cylinder3-injection-timing-count",20),
        0x81A43C to GmCandidate("cylinder4-injection-advance-time",14),
        0x81A48F to GmCandidate("cylinder4-injection-advance-time",15),
        0x81D43C to GmCandidate("cylinder4-injection-retard-time",14),
        0x81D48F to GmCandidate("cylinder4-injection-retard-time",15),
        0x81C324 to GmCandidate("cylinder4-injection-timing-count",20),
        0x81A53C to GmCandidate("cylinder5-injection-advance-time",14),
        0x81A58F to GmCandidate("cylinder5-injection-advance-time",15),
        0x81D53C to GmCandidate("cylinder5-injection-retard-time",14),
        0x81D58F to GmCandidate("cylinder5-injection-retard-time",15),
        0x81C424 to GmCandidate("cylinder5-injection-timing-count",20),
        0x81A63C to GmCandidate("cylinder6-injection-advance-time",14),
        0x81A68F to GmCandidate("cylinder6-injection-advance-time",15),
        0x81D63C to GmCandidate("cylinder6-injection-retard-time",14),
        0x81D68F to GmCandidate("cylinder6-injection-retard-time",15),
        0x81C524 to GmCandidate("cylinder6-injection-timing-count",20),
        0x81A73C to GmCandidate("cylinder7-injection-advance-time",14),
        0x81A78F to GmCandidate("cylinder7-injection-advance-time",15),
        0x81D73C to GmCandidate("cylinder7-injection-retard-time",14),
        0x81D78F to GmCandidate("cylinder7-injection-retard-time",15),
        0x81C624 to GmCandidate("cylinder7-injection-timing-count",20),
        0x81A83C to GmCandidate("cylinder8-injection-advance-time",14),
        0x81A88F to GmCandidate("cylinder8-injection-advance-time",15),
        0x81D83C to GmCandidate("cylinder8-injection-retard-time",14),
        0x81D88F to GmCandidate("cylinder8-injection-retard-time",15),
        0x81C724 to GmCandidate("cylinder8-injection-timing-count",20),
        0x81B184 to GmCandidate("fuel-imbalance-normal-ewma",16),
        0x81B284 to GmCandidate("fuel-imbalance-optional-ewma",16),
        0x82B184 to GmCandidate("fuel-imbalance-normal-ewma",16),
        0x82B284 to GmCandidate("fuel-imbalance-optional-ewma",16),
        0x81E024 to GmCandidate("fuel-ratio-max-deviation",15),
        0x81E083 to GmCandidate("fuel-ratio-max-deviation",14),
        0x81E124 to GmCandidate("fuel-ratio-min-deviation",15),
        0x81E183 to GmCandidate("fuel-ratio-min-deviation",14),
        0x81F0FB to GmCandidate("rail-pressure-positive-deviation",16),
        0x81F1FB to GmCandidate("rail-pressure-negative-deviation",16),
        0x81F224 to GmCandidate("fuel-regulator-1-pressure-low",16),
        0x81F324 to GmCandidate("fuel-regulator-1-pressure-high",16),
        0x81F424 to GmCandidate("fuel-regulator-2-pressure-low",16),
        0x81F524 to GmCandidate("fuel-regulator-2-pressure-high",16),
        0x85B030 to GmCandidate("turbo-vane-increasing-response",null),
        0x85B130 to GmCandidate("turbo-vane-decreasing-response",null),
        0x85B205 to GmCandidate("charge-cooler-efficiency",15),
        0x85B206 to GmCandidate("charge-cooler-efficiency",14),
        0x85B324 to GmCandidate("underboost-count",16),
        0x85B3FC to GmCandidate("underboost-pressure",null),
        0x85B424 to GmCandidate("overboost-count",16),
        0x85B4FC to GmCandidate("overboost-pressure",null),
        0x85B5AF to GmCandidate("turbo-vane-low-position",null),
        0x85B6AF to GmCandidate("turbo-vane-high-position",null),
        0x85B717 to GmCandidate("boost-increasing-response",null),
        0x85B817 to GmCandidate("boost-decreasing-response",null),
        0x85B924 to GmCandidate("excessive-boost-count",16),
        0x85BAFC to GmCandidate("engine-underboost",null),
        0x85BBFC to GmCandidate("engine-overboost",null),
        0x908039 to GmCandidate("nox-trap-efficiency",16),
        0x989184 to GmCandidate("def-quality",null),
        0x989203 to GmCandidate("reductant-flow-low",null),
        0x989303 to GmCandidate("reductant-flow-high",null),
        0x989417 to GmCandidate("reductant-delivery-pressure",null),
        0x98942F to GmCandidate("reductant-delivery-percentage",16),
        0x9894FC to GmCandidate("reductant-delivery-signed-pressure",16),
        0x989584 to GmCandidate("scr-catalyst-2",17),
        0x989624 to GmCandidate("reductant-authority-count",18),
        0x989806 to GmCandidate("reductant-compensation-1",21),
        0x989906 to GmCandidate("reductant-compensation-2",21),
        0x989A84 to GmCandidate("nox-catalyst-regeneration-efficiency",null),
        0xA5A524 to GmCandidate("cylinder4-misfire-ewma-oem",null),
        0xA6A524 to GmCandidate("cylinder5-misfire-ewma-oem",null),
        0xA7A524 to GmCandidate("cylinder6-misfire-ewma-oem",null),
        0xA8A524 to GmCandidate("cylinder7-misfire-ewma-oem",null),
        0xA9A524 to GmCandidate("cylinder8-misfire-ewma-oem",null),
        0xAA0B24 to GmCandidate("cylinder9-misfire-ewma-calculated",16),
        0xAA0C24 to GmCandidate("cylinder9-misfire-cycle-count-calculated",16),
        0xAB0B24 to GmCandidate("cylinder10-misfire-ewma-calculated",16),
        0xAB0C24 to GmCandidate("cylinder10-misfire-cycle-count-calculated",16),
        0xAC0B24 to GmCandidate("cylinder11-misfire-ewma-calculated",16),
        0xAC0C24 to GmCandidate("cylinder11-misfire-cycle-count-calculated",16),
        0xAD0B24 to GmCandidate("cylinder12-misfire-ewma-calculated",16),
        0xAD0C24 to GmCandidate("cylinder12-misfire-cycle-count-calculated",16),
        0x989084 to GmCandidate("scr-nox-efficiency-variant-unresolved",null),
        0x989784 to GmCandidate("scr-nox-bank1-variant-unresolved",19),
        0xA20B24 to GmCandidate("cylinder1-misfire-ewma-variant-unresolved",null),
        0xA20C24 to GmCandidate("cylinder1-misfire-cycle-count-variant-unresolved",null),
        0xA30B24 to GmCandidate("cylinder2-misfire-ewma-variant-unresolved",null),
        0xA30C24 to GmCandidate("cylinder2-misfire-cycle-count-variant-unresolved",null),
        0xA40B24 to GmCandidate("cylinder3-misfire-ewma-variant-unresolved",null),
        0xA40C24 to GmCandidate("cylinder3-misfire-cycle-count-variant-unresolved",null),
        0xA50B24 to GmCandidate("cylinder4-misfire-ewma-variant-unresolved",null),
        0xA50C24 to GmCandidate("cylinder4-misfire-cycle-count-variant-unresolved",null),
        0xA60B24 to GmCandidate("cylinder5-misfire-ewma-variant-unresolved",null),
        0xA60C24 to GmCandidate("cylinder5-misfire-cycle-count-variant-unresolved",null),
        0xA70B24 to GmCandidate("cylinder6-misfire-ewma-variant-unresolved",null),
        0xA70C24 to GmCandidate("cylinder6-misfire-cycle-count-variant-unresolved",null),
        0xA80B24 to GmCandidate("cylinder7-misfire-ewma-variant-unresolved",null),
        0xA80C24 to GmCandidate("cylinder7-misfire-cycle-count-variant-unresolved",null),
        0xA90B24 to GmCandidate("cylinder8-misfire-ewma-variant-unresolved",null),
        0xA90C24 to GmCandidate("cylinder8-misfire-cycle-count-variant-unresolved",null),
        0xB2E024 to GmCandidate("dpf-post-injection-temperature-low-count",null),
        0xB2E124 to GmCandidate("dpf-post-injection-temperature-high-count",null),
        0xB2E224 to GmCandidate("dpf-hci-injection-temperature-low-count",null),
        0xB2E324 to GmCandidate("dpf-hci-injection-temperature-high-count",null),
        0xB2E424 to GmCandidate("dpf-after-injection-temperature-low-count",null),
        0xB2E524 to GmCandidate("dpf-after-injection-temperature-high-count",null),
        0xB2F004 to GmCandidate("dpf-efficiency-normalized",16),
        0xB2F017 to GmCandidate("dpf-efficiency-pressure",null),
        0xB2F120 to GmCandidate("dpf-regeneration-frequency-ratio",15),
        0xB2F136 to GmCandidate("dpf-regeneration-frequency-mass",14),
        0xB2F296 to GmCandidate("dpf-injector-regeneration-temperature-low",null),
        0xB2F396 to GmCandidate("dpf-injector-regeneration-temperature-high",null),
        0xB2F496 to GmCandidate("dpf-stage1-regeneration-temperature-low",null),
        0xB2F596 to GmCandidate("dpf-stage1-regeneration-temperature-high",null),
        0xB2F606 to GmCandidate("dpf-efficiency-monitor-ratio",16),
        0xB2F683 to GmCandidate("dpf-efficiency-monitor-signed",null),
        0xB2F724 to GmCandidate("dpf-nonfunctional-count",null),
        0xB2F817 to GmCandidate("dpf-differential-pressure-high",16),
        0xB2F981 to GmCandidate("dpf-bank1-substrate-missing",21),
        0xB2FA83 to GmCandidate("dpf-bank1-substrate-degraded",21),
        0xB3F981 to GmCandidate("dpf-bank2-substrate-missing",21),
        0xB3FA83 to GmCandidate("dpf-bank2-substrate-degraded",21),
    )
    fun gmCandidate(mid:Int,tid:Int,uasid:Int):GmCandidate? {
        if(mid !in 0..255||tid !in 0..255||uasid !in 0..255)return null
        return gmCandidates[(mid shl 16) or (tid shl 8) or uasid]
    }

    data class Scaled(val unit: String, val value: Double, val minimum: Double,
        val maximum: Double, val numericRelation: String)
    data class Support(val mids: Set<Int>, val more: Boolean)
    data class Result(val mid: Int, val tid: Int, val uasid: Int,
        val value: Int, val minimum: Int, val maximum: Int) {
        fun scaled(): Scaled? = scales[uasid]?.let(::projectScale)
        fun additionalScaled2011(): Scaled? = additionalScales2011[uasid]?.let(::projectScale)
        /** Only reference-matched triples, not a universal UASID definition. */
        fun gmReferenceScaled(): Scaled? {
            if(gmCandidate(mid,tid,uasid)==null)return null
            return when(uasid){
                0x8F -> projectScale(Scale("us",1.0,true,0.0))
                0xFB -> projectScale(Scale("kPa",10.0,true,0.0))
                // GM reference projections are not replacements for the SAE UASID table.
                0x82 -> if(mid in 1..4 && (tid==0xF4 || tid==0xF5 || tid==0xF7))
                    projectScale(Scale("ppm",0.1,true,0.0)) else null
                0xAF -> when {
                    mid==1 && tid==0xD5 -> projectScale(Scale("%",0.003052,true,0.0))
                    mid in 2..4 && tid==0xD5 || mid==2 && tid==0xE1 ->
                        projectScale(Scale("%",1.0,true,0.0))
                    mid in 2..3 && tid==0xE0 -> projectScale(Scale("1",1.0,true,0.0))
                    else -> null
                }
                0x84 -> if(tid==0xD3 && mid in setOf(0x41,0x42,0x43,0x45,0x46,0x47))
                    projectScale(Scale("ohm",0.001,true,0.0)) else null
                else -> null
            }
        }
        private fun projectScale(scale: Scale): Scaled? {
            if (listOf(value, minimum, maximum).any { it !in 0..65535 }) return null
            if (uasid == 0x2E && listOf(value, minimum, maximum).any { it !in 0..1 }) return null
            fun decode(raw: Int): Double =
                (if (scale.signed && raw >= 32768) raw - 65536 else raw) * scale.factor + scale.offset
            val observed = decode(value)
            val low = decode(minimum)
            val high = decode(maximum)
            val relation = when {
                low > high -> "INVERTED_LIMITS"
                observed < low -> "BELOW"
                observed > high -> "ABOVE"
                else -> "WITHIN"
            }
            return Scaled(scale.unit, observed, low, high, relation)
        }
        fun rawText(): String {
            val encoded = "MID=%02X TID=%02X UASID=%02X RAW=%04X MIN_RAW=%04X MAX_RAW=%04X"
                .format(Locale.ROOT, mid, tid, uasid, value, minimum, maximum)
            val historic = monitorKey(mid)?.let { "$encoded MONITOR=$it" } ?: encoded
            val monitor = monitorKey2011(mid)?.let {
                "$historic MONITOR_2011=$it MONITOR_DEFINITION=$MONITOR_2011_DEFINITION"
            } ?: historic
            val identity=testIdentity2011(mid,tid,uasid)
            val identified = (testKey2011(mid,tid,uasid)?.let { "$monitor TEST=$it" }
                ?: if(identity=="STANDARD_UNMATCHED") "$monitor TEST_2011=UNMATCHED" else monitor) +
                " TEST_IDENTITY_2011=$identity"
            val original = scaled()
            val decoded = original ?: additionalScaled2011()
            val suffix = if(original==null) " DEFINITION=$SCALE_2011_DEFINITION" else ""
            val standard = if(decoded==null) identified else identified + " VALUE=%s MIN=%s MAX=%s UNIT=%s"
                .format(Locale.ROOT, decoded.value, decoded.minimum, decoded.maximum, decoded.unit) + suffix
            // The console must not lose documented manufacturer candidates
            // or treat their arithmetic as standard or vehicle-qualified.
            val candidate = gmCandidate(mid,tid,uasid) ?: run {
                val warning = gmPairWarning(mid,tid) ?: return standard
                val note = gmNote(warning.footnote) ?: return standard
                return standard + " GM_PAIR_WARNING=${warning.issue} GM_REFERENCE=$GM_MODE06_REFERENCE" +
                    " GM_FOOTNOTE=${warning.footnote} GM_NOTE_SCOPE=${note.scope}" +
                    " GM_NOTE_EFFECT=${note.effect} GM_APPLICABILITY=UNVERIFIED"
            }
            val reference = " GM_CANDIDATE=${candidate.key} GM_REFERENCE=$GM_MODE06_REFERENCE" +
                (candidate.footnote?.let { number ->
                    " GM_FOOTNOTE=$number" + (gmNote(number)?.let {
                        " GM_NOTE_SCOPE=${it.scope} GM_NOTE_EFFECT=${it.effect}"
                    } ?: "")
                } ?: "") +
                " GM_APPLICABILITY=UNVERIFIED"
            val gm = gmReferenceScaled() ?: return standard + reference
            return standard + reference + " GM_VALUE=%s GM_MIN=%s GM_MAX=%s GM_UNIT=%s"
                .format(Locale.ROOT, gm.value, gm.minimum, gm.maximum, gm.unit)
        }
    }

    data class EngineeringRecord(val requestHex:String,val recordIndex:Int,val result:Result)

    /** Original correlated CAN payload, not an adapter-formatted legacy reply. */
    fun project(requestHex:String,responseHex:String?,status:String):List<EngineeringRecord> {
        if(status!="PASSED"||!requestHex.matches(Regex("06[0-9A-Fa-f]{2}"))||
            responseHex==null||responseHex.length>8190||responseHex.length%2!=0||
            !responseHex.matches(Regex("[0-9A-Fa-f]+")))return emptyList()
        val mid=requestHex.takeLast(2).toInt(16)
        if(mid%32==0)return emptyList()
        val bytes=responseHex.chunked(2).map { it.toInt(16) }
        if(bytes.size<10||bytes[0]!=0x46||(bytes.size-1)%9!=0)return emptyList()
        val data=bytes.drop(1).chunked(9)
        if(data.any { it[0]!=mid })return emptyList()
        return data.mapIndexed { index,row->
            fun word(offset:Int)=(row[offset] shl 8) or row[offset+1]
            EngineeringRecord(requestHex.uppercase(Locale.ROOT),index,
                Result(mid,row[1],row[2],word(3),word(5),word(7)))
        }
    }

    /** Correlated physical proof: reject conflicting measurements, but retain
     * every original record and index (including identical repeats). */
    fun projectSelected(requestHex:String,responseHex:String?,status:String):List<EngineeringRecord> {
        val records=project(requestHex,responseHex,status)
        return if(coherentSingleSource(records.map { it.result })!=null) records else emptyList()
    }

    /** The shared identity parser tolerates Mode 09 echoes. For Mode 06
     * only one leading echo of this exact request belongs to this exchange.
     * A different command or another echo after data makes it ambiguous. */
    private fun cleanMode06Response(response:String,mid:Int):String? {
        val command="06%02X".format(Locale.ROOT,mid)
        val lines=mutableListOf<String>()
        var echoSeen=false
        var dataSeen=false
        for(line in response.lineSequence().map { it.trim().uppercase(Locale.ROOT) }){
            val compact=line.removeSuffix(">").filterNot(Char::isWhitespace)
            if(compact==command){
                if(echoSeen||dataSeen)return null
                echoSeen=true
                continue
            }
            // In particular, 0902/0904/0906/090A must not be silently
            // swallowed by a parser intended for Mode 09 identity replies.
            if(compact.matches(Regex("[0-9A-F]{4}")))return null
            if(compact.isNotEmpty()&&compact!="SEARCHING...")dataSeen=true
            lines+=line
        }
        return lines.joinToString("\n")
    }

    private fun messages(response: String, mid: Int, physicalResponder: String?): List<List<Int>>? {
        if (SafeObdRequestPolicy.hasDiagnosticAdapterFailure(response)) return null
        // Remove only the exact command echo, not a prefix of a response.
        val clean = cleanMode06Response(response,mid) ?: return null
        val records = if (physicalResponder != null && ObdNumberedIdentityFrames.hasPhysicalHeaders(clean)) {
            val groups = ObdNumberedIdentityFrames.parsePhysicalByResponder(clean, strictConsole = true) ?: return null
            if (groups.keys != setOf(physicalResponder)) return null
            groups[physicalResponder]?.map { it.bytes } ?: return null
        } else ObdNumberedIdentityFrames.parseAll(clean) ?: return null
        return records.takeIf { it.isNotEmpty() && it.all { record ->
            record.firstOrNull() == 0x46
        } }
    }

    fun support(response: String, base: Int): Support? = support(response, base, null)

    fun support(response: String, base: Int, physicalResponder: String?): Support? {
        if (base !in 0..0xE0 || base % 32 != 0) return null
        val records = messages(response, base, physicalResponder) ?: return null
        return supportRecords(records, base, physicalResponder != null)
    }

    /** Headerless functional observations may be aggregated on page zero,
     * but multiple PDUs cannot establish a responder-continuation chain.
     * The second value is whether this page is complete. */
    internal fun anonymousSupport(response: String, base: Int): Pair<Support, Boolean>? {
        if (base !in 0..0xE0 || base % 32 != 0) return null
        val records = messages(response, base, null) ?: return null
        val support = supportRecords(records, base, false) ?: return null
        if (base != 0 && records.size != 1) return null
        return support to !(records.size > 1 && support.more)
    }

    private fun supportRecords(records: List<List<Int>>, base: Int, singleSource: Boolean): Support? {
        if (records.isEmpty() || records.any { it.size != 6 || it[0] != 0x46 || it[1] != base }) return null
        // A selected ECU must supply exactly one bitmap PDU for this exchange.
        if (singleSource && records.size != 1) return null
        // E0 is the last representable page: continuation would require MID 0x100.
        if (base == 0xE0 && records.any { it[5] and 1 != 0 }) return null
        val mids = linkedSetOf<Int>()
        for (r in records) for (bit in 0 until 31) {
            if ((r[2 + bit / 8] and (1 shl (7 - bit % 8))) != 0)
                mids += base + bit + 1
        }
        return Support(mids, records.any { it[5] and 1 != 0 })
    }

    fun results(response: String, mid: Int): List<Result>? = results(response, mid, null)

    fun results(response: String, mid: Int, physicalResponder: String?): List<Result>? {
        if (mid !in 1..255 || mid % 32 == 0) return null
        val messages = messages(response, mid, physicalResponder) ?: return null
        val rows = resultRecords(messages, mid) ?: return null
        // A selected responder is a single measurement source, whether the
        // adapter supplies physical headers or strips them in selected mode.
        return if (physicalResponder != null) coherentSingleSource(rows) else rows
    }

    private fun coherentSingleSource(rows: List<Result>): List<Result>? =
        rows.distinct().takeIf { unique ->
            unique.groupBy { it.tid to it.uasid }.values.all { it.size == 1 }
        }

    private fun resultRecords(messages: List<List<Int>>, mid: Int): List<Result>? {
        if (messages.isEmpty()) return null
        val result = mutableListOf<Result>()
        for (message in messages) {
            // Enforce the application PDU contract at the service boundary,
            // even if an upstream console parser changes its size limits.
            if (message.size !in 10..4095 || message.firstOrNull() != 0x46 ||
                message.any { it !in 0..255 }) return null
            val data = message.drop(1)
            if (data.isEmpty() || data.size % 9 != 0) return null
            for (r in data.chunked(9)) {
                if (r[0] != mid) return null
                fun word(i: Int) = (r[i] shl 8) or r[i + 1]
                result += Result(mid, r[1], r[2], word(3), word(5), word(7))
            }
        }
        return result
    }

    private fun addressedMessages(response: String, mid: Int): Map<String, List<List<Int>>?>? {
        if (SafeObdRequestPolicy.hasDiagnosticAdapterFailure(response)) return null
        val clean = cleanMode06Response(response,mid) ?: return null
        return ObdNumberedIdentityFrames.parsePhysicalByResponder(clean, strictConsole = true)?.mapValues { (_, rows) ->
            rows?.map { it.bytes }
        }
    }

    /** Null map means attribution is impossible; a null row means that ECU
     * did not supply a coherent positive response for this request. */
    internal fun addressedSupport(response: String, base: Int): Map<String, Support?>? {
        if (base !in 0..0xE0 || base % 32 != 0) return null
        return addressedMessages(response, base)?.mapValues { (_, records) ->
            records?.let { supportRecords(it, base, true) }
        }
    }

    internal fun addressedResults(response: String, mid: Int): Map<String, List<Result>?>? {
        if (mid !in 1..255 || mid % 32 == 0) return null
        return addressedMessages(response, mid)?.mapValues { (_, records) ->
            records?.let { resultRecords(it, mid) }?.let(::coherentSingleSource)
        }
    }
}
