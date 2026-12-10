package com.camarodiag.gen5.data.obd

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ObdCanMonitorRecordsTest {
    @Test fun standardTestIdentityIsExplicitEvenWhenMonitorOrScaleDoesNotMatch() {
        for(mid in 1..255 step 1) {
            if(mid%32==0)continue
            for(tid in 0..255)for(uasid in listOf(0x0A,0x10,0x24,0xFF)){
                val expected=when{
                    tid in 1..12->if((mid in 1..16&&
                        ((tid in listOf(1,2,3,4,7,8)&&uasid==0x0A)||
                            (tid in listOf(5,6,9,10)&&uasid==0x10)))||
                        (mid in 0xA2..0xAD&&tid in 11..12&&uasid==0x24))
                        "STANDARD_MATCHED" else "STANDARD_UNMATCHED"
                    tid in 0x80..0xFE->"MANUFACTURER_DEFINED"
                    else->"RESERVED"
                }
                assertEquals(expected,ObdCanMonitorRecords.testIdentity2011(mid,tid,uasid))
            }
        }
        for(mid in listOf(-1,0,32,256))
            assertEquals("INVALID",ObdCanMonitorRecords.testIdentity2011(mid,1,0x0A))
        assertEquals("INVALID",ObdCanMonitorRecords.testIdentity2011(1,256,0x0A))
        assertEquals("INVALID",ObdCanMonitorRecords.testIdentity2011(1,1,-1))
        val mismatch=ObdCanMonitorRecords.Result(0xAE,0x0B,0x24,2,0,10)
        assertTrue(mismatch.rawText().contains("TEST_IDENTITY_2011=STANDARD_UNMATCHED"))
        assertTrue(mismatch.rawText().contains("TEST_2011=UNMATCHED"))
        assertEquals(2.0,mismatch.scaled()!!.value,0.0)
        assertTrue(ObdCanMonitorRecords.Result(1,0x80,0x24,2,0,10).rawText()
            .contains("TEST_IDENTITY_2011=MANUFACTURER_DEFINED"))
        assertTrue(ObdCanMonitorRecords.Result(1,0xFF,0xFF,2,0,10).rawText()
            .contains("TEST_IDENTITY_2011=RESERVED"))
    }

    @Test fun additional2011ScalesAreVersionedAndPreserveHistoricalReplay() {
        val known=(0..255).filter { ObdCanMonitorRecords.Result(1,1,it,1,0,2).additionalScaled2011()!=null }
        assertEquals(listOf(0x3A,0x3B,0x3C,0x3D,0x3E,0x3F,0x40,0x41,0x87,0x99,0xAD,0xAE,0xFC),known)
        for(id in known)assertNull(ObdCanMonitorRecords.Result(1,1,id,1,0,2).scaled())
        val timing=ObdCanMonitorRecords.Result(0x81,0xA1,0x3C,60000,0,65535)
        assertEquals(6000.0,timing.additionalScaled2011()!!.value,0.000001)
        assertTrue(timing.rawText().contains("DEFINITION="+ObdCanMonitorRecords.SCALE_2011_DEFINITION))
        val pressure=ObdCanMonitorRecords.Result(0x85,0xB4,0xFC,65535,32768,32767)
        assertEquals(-0.01,pressure.additionalScaled2011()!!.value,0.000001)
        assertEquals(-327.68,pressure.additionalScaled2011()!!.minimum,0.000001)
        assertEquals("WITHIN",pressure.additionalScaled2011()!!.numericRelation)
        assertNull(ObdCanMonitorRecords.Result(1,1,0xFF,1,0,2).additionalScaled2011())
    }

    @Test fun gmFootnotesAreDocumentaryAndNeverChangeTheRawMeasurement() {
        val expected=listOf(
            "2004_CADILLAC_XLR_SRX_4.6_VIN_A" to "ALTERNATIVE_TID",
            "2004_CADILLAC_XLR_SRX_4.6_VIN_A" to "TEST_UNSUPPORTED_VALUES_INVALID",
            "2005_EQUINOX_3.4_F_MALIBU_GRAND_AM_3.5_8" to "LIMITS_AND_VALUE_DIVIDE_1000",
            "2005_EQUINOX_3.4_F_MALIBU_GRAND_AM_3.5_8" to "VALUE_MULTIPLY_10",
            "2007_BUICK_LUCERNE_3.8_VIN_2" to "TABLE_C6_NOTE_TEXT_6C_MISMATCH_REVIEW_DTC_P0446",
            "2006_LUCERNE_4.6_Y_DTS_4.6_Y_OR_9" to "LIMITS_AND_VALUE_MULTIPLY_4_CLAMP_KPA",
            "2007_SOLSTICE_SKY_2.0_VIN_X" to "CYLINDER_MAPPING_A3_3_A4_4_A5_2",
            "2010_LISTED_GM_2.0_OR_3.6_VIN_X" to "EQUALITY_MAY_BE_FAILURE",
            "2010_LISTED_GM_3.6_VIN_X" to "EQUALITY_MAY_BE_FAILURE",
            "2011_CRUZE_1.8_VIN_H" to "VALUES_MAY_BE_UNAVAILABLE",
            "2011_CRUZE_1.8_VIN_H" to "TEST_UNSUPPORTED_VALUES_INVALID",
            "EXACT_3A_C0_31_RESPONSE" to "EQUALITY_MAY_BE_FAILURE",
            "HYBRID_ELECTRIC_THROUGH_2013" to "VARIANT_SCOPE",
            "THROUGH_2016_EXCEPT_2016_COLORADO_CANYON_LKH_LWN" to "VARIANT_SCOPE",
            "2016_COLORADO_CANYON_LKH_LWN" to "VARIANT_SCOPE",
            "2017_AND_LATER" to "VARIANT_SCOPE",
            "2018_AND_LATER" to "VARIANT_SCOPE",
            "2019_AND_LATER" to "VARIANT_SCOPE",
            "2020_AND_LATER" to "VARIANT_SCOPE",
            "2021_AND_LATER" to "VARIANT_SCOPE",
            "2022_AND_LATER" to "VARIANT_SCOPE",
        )
        for((index,item) in expected.withIndex()){
            val note=ObdCanMonitorRecords.gmNote(index+1)!!
            assertEquals(item.first,note.scope)
            assertEquals(item.second,note.effect)
        }
        for(number in listOf(-1,0,22,255))assertNull(ObdCanMonitorRecords.gmNote(number))
        val record=ObdCanMonitorRecords.Result(0x3A,0xC0,0x31,100,0,100)
        assertEquals(12,ObdCanMonitorRecords.gmCandidate(record.mid,record.tid,record.uasid)?.footnote)
        assertEquals("WITHIN",record.scaled()!!.numericRelation)
        assertTrue(record.rawText().contains("GM_NOTE_EFFECT=EQUALITY_MAY_BE_FAILURE"))
        assertTrue(record.rawText().contains("GM_APPLICABILITY=UNVERIFIED"))
        assertFalse(record.copy(uasid=0xFF).rawText().contains("GM_NOTE_EFFECT"))
    }

    @Test fun gmPairWarningsNeverInventMissingTriplesOrChangeSaeValues() {
        for ((mid,tid,note) in listOf(Triple(0x39,0x3B,2),Triple(0x3D,0x6C,5))) {
            val issue = if(note==2) "UASID_NOT_PUBLISHED" else "NOTE_TID_MISMATCH"
            val warning = ObdCanMonitorRecords.gmPairWarning(mid,tid)
            assertEquals(note,warning?.footnote)
            assertEquals(issue,warning?.issue)
            for(uasid in 0..255) {
                assertNull(ObdCanMonitorRecords.gmCandidate(mid,tid,uasid))
                assertNull(ObdCanMonitorRecords.Result(mid,tid,uasid,1,0,2).gmReferenceScaled())
            }
            val record=ObdCanMonitorRecords.Result(mid,tid,0x11,1,0,2)
            assertEquals("WITHIN",record.scaled()?.numericRelation)
            val text=record.rawText()
            assertTrue(text.contains("GM_PAIR_WARNING=$issue"))
            assertTrue(text.contains("GM_FOOTNOTE=$note"))
            assertTrue(text.contains("GM_APPLICABILITY=UNVERIFIED"))
            assertFalse(text.contains("GM_CANDIDATE="))
            assertFalse(text.contains("GM_VALUE="))
        }
        assertNull(ObdCanMonitorRecords.gmPairWarning(0x39,0x3A))
        assertNull(ObdCanMonitorRecords.gmPairWarning(0x3D,0xC6))
        assertNull(ObdCanMonitorRecords.gmPairWarning(0x139,0x3B))
        assertEquals(5,ObdCanMonitorRecords.gmCandidate(0x3D,0xC6,0x11)?.footnote)
    }

    @Test fun gmHeaterPurgeAndAirCandidatesRetainExactScalingAndRestrictions() {
        val lookup=ObdCanMonitorRecords::gmCandidate
        assertEquals("vent-restriction-pressure",lookup(0x3D,0xC7,0xFD)?.key)
        assertEquals("vent-restriction-volume",lookup(0x3D,0xC7,0x31)?.key)
        assertEquals(5,lookup(0x3D,0xC6,0x11)?.footnote)
        assertEquals(16,lookup(0x3D,0xF1,0x20)?.footnote)
        assertEquals("heater-resistance-deviation",lookup(0x45,0xD3,0x84)?.key)
        assertEquals("heater-readiness-duration",lookup(0x45,0xD3,0x11)?.key)
        assertEquals(8,lookup(0x42,0x81,0x14)?.footnote)
        assertEquals("secondary-air-interbank-pressure-difference",lookup(0x72,0xE4,0xFD)?.key)
        assertEquals(21,lookup(0x81,0x90,0x9C)?.footnote)
        assertNull(lookup(0x71,0xE4,0xFD))
        assertNull(lookup(0x48,0xD3,0x84))
        assertNull(lookup(0x3D,0xC7,0x32))
    }

    @Test fun gmNoxReferenceUsesExactTripleWithoutOverwritingSaeScaling() {
        for(mid in 1..4) for(tid in listOf(0xF4,0xF5,0xF7)){
            val r=ObdCanMonitorRecords.Result(mid,tid,0x82,65535,32768,32767)
            val gm=r.gmReferenceScaled()!!
            assertEquals("ppm",gm.unit)
            assertEquals(-0.1,gm.value,1e-12)
            assertEquals(-3276.8,gm.minimum,1e-9)
            assertEquals(3276.7,gm.maximum,1e-9)
            assertEquals("1",r.scaled()!!.unit)
        }
        val af=listOf(
            Triple(1,0xD5,0.003052),Triple(2,0xD5,1.0),Triple(3,0xD5,1.0),
            Triple(4,0xD5,1.0),Triple(2,0xE1,1.0),Triple(2,0xE0,1.0),Triple(3,0xE0,1.0))
        for((mid,tid,factor) in af){
            val r=ObdCanMonitorRecords.Result(mid,tid,0xAF,65535,32768,32767)
            val gm=r.gmReferenceScaled()!!
            assertEquals(if(tid==0xE0) "1" else "%",gm.unit)
            assertEquals(-factor,gm.value,1e-12)
            assertEquals(-32768*factor,gm.minimum,1e-9)
            assertEquals(32767*factor,gm.maximum,1e-9)
            assertEquals(-0.01,r.scaled()!!.value,1e-12)
            assertTrue(r.rawText().contains("GM_APPLICABILITY=UNVERIFIED"))
        }
        for(r in listOf(
            ObdCanMonitorRecords.Result(0x35,0xB2,0xAF,0,0,1),
            ObdCanMonitorRecords.Result(0x31,0xA0,0x82,0,0,1),
            ObdCanMonitorRecords.Result(4,0xE0,0xAF,0,0,1),
            ObdCanMonitorRecords.Result(5,0xF4,0x82,0,0,1)
        )) assertNull(r.gmReferenceScaled())
    }

    @Test fun gmHeaterResistanceUsesExactSignedOhmProjection() {
        for(mid in listOf(0x41,0x42,0x43,0x45,0x46,0x47)){
            val record=ObdCanMonitorRecords.Result(mid,0xD3,0x84,65535,32768,32767)
            val projected=record.gmReferenceScaled()!!
            assertEquals("ohm",projected.unit)
            assertEquals(-0.001,projected.value,1e-12)
            assertEquals(-32.768,projected.minimum,1e-12)
            assertEquals(32.767,projected.maximum,1e-12)
            assertEquals("1",record.scaled()!!.unit)
            assertTrue(record.rawText().contains("GM_UNIT=ohm"))
            assertTrue(record.rawText().contains("GM_APPLICABILITY=UNVERIFIED"))
        }
        assertNull(ObdCanMonitorRecords.Result(0x44,0xD3,0x84,0,0,1).gmReferenceScaled())
        assertNull(ObdCanMonitorRecords.Result(0x81,0xB1,0x84,0,0,1).gmReferenceScaled())
        assertNull(ObdCanMonitorRecords.Result(0x44,0xD3,0x13,0,0,1).gmReferenceScaled())
    }

    @Test fun gmReferenceScalingRequiresTheDocumentedTriple() {
        val timing=ObdCanMonitorRecords.Result(0x81,0xA1,0x8F,65535,32768,32767)
        assertEquals(-1.0,timing.gmReferenceScaled()!!.value,0.0)
        assertEquals("us",timing.gmReferenceScaled()!!.unit)
        assertNull(timing.scaled())
        assertNull(timing.additionalScaled2011())
        assertNull(timing.copy(mid=0x82).gmReferenceScaled())
        val rail=ObdCanMonitorRecords.Result(0x81,0xF1,0xFB,65535,32768,32767)
        assertEquals(-10.0,rail.gmReferenceScaled()!!.value,0.0)
        assertEquals(-327680.0,rail.gmReferenceScaled()!!.minimum,0.0)
        assertNull(rail.copy(tid=0xF2).gmReferenceScaled())
        val text = timing.rawText()
        assertTrue(text.contains("RAW=FFFF"))
        assertTrue(text.contains("GM_CANDIDATE=cylinder1-injection-advance-time"))
        assertTrue(text.contains("GM_REFERENCE=GM-GMLAN-MODE06-REV4"))
        assertTrue(text.contains("GM_FOOTNOTE=15"))
        assertTrue(text.contains("GM_APPLICABILITY=UNVERIFIED"))
        assertTrue(text.contains("GM_VALUE=-1.0"))
        assertTrue(text.contains("GM_UNIT=us"))
        assertFalse(timing.copy(mid=0x82).rawText().contains("GM_CANDIDATE="))
        assertTrue(rail.rawText().contains("GM_VALUE=-10.0"))
        assertTrue(rail.rawText().contains("GM_UNIT=kPa"))
        val standard = ObdCanMonitorRecords.Result(1,0x82,0x20,2,1,3).rawText()
        assertTrue(standard.contains("UNIT=ratio"))
        assertTrue(standard.contains("GM_CANDIDATE=lambda-transition-ratio"))
        assertFalse(standard.contains("GM_FOOTNOTE="))
        assertFalse(standard.contains("GM_VALUE="))
    }

    @Test fun gmFuelAndBoostDefinitionsPreserveCylinderAndScaleVariants() {
        val lookup=ObdCanMonitorRecords::gmCandidate
        for(cylinder in 1..8){
            assertEquals("cylinder${cylinder}-injection-retard",lookup(0x81,0x90+(cylinder-1)*2,0x9C)?.key)
            assertEquals("cylinder${cylinder}-injection-advance",lookup(0x81,0x91+(cylinder-1)*2,0x9C)?.key)
            for((scale,note) in listOf(0x3C to 14,0x8F to 15)){
                assertEquals("cylinder${cylinder}-injection-advance-time",lookup(0x81,0xA0+cylinder,scale)?.key)
                assertEquals(note,lookup(0x81,0xD0+cylinder,scale)?.footnote)
            }
            assertEquals(20,lookup(0x81,0xBF+cylinder,0x24)?.footnote)
        }
        assertEquals("rail-pressure-negative-deviation",lookup(0x81,0xF1,0xFB)?.key)
        assertEquals("underboost-count",lookup(0x85,0xB3,0x24)?.key)
        assertEquals("underboost-pressure",lookup(0x85,0xB3,0xFC)?.key)
        assertEquals(17,lookup(0x98,0x95,0x84)?.footnote)
        assertNull(lookup(0x81,0xA9,0x3C))
        assertNull(lookup(0x85,0xB3,0xFB))
        assertNull(lookup(0x98,0x90,0x83))
        assertNull(lookup(0x98,0x97,0x83))
        assertNull(lookup(0xA2,0x0B,0x23))
    }

    @Test fun gmStandardLambdaReferenceUsesExactTripletsWithoutChangingSaeKeys() {
        val expected=listOf(
            0x01010A to "lambda-rich-to-lean-threshold",
            0x01020A to "lambda-lean-to-rich-threshold",
            0x01030A to "lambda-switch-low-voltage",
            0x01040A to "lambda-switch-high-voltage",
            0x010510 to "lambda-rich-to-lean-switch-time",
            0x010610 to "lambda-lean-to-rich-switch-time",
            0x01070A to "lambda-cycle-min-voltage",
            0x01080A to "lambda-cycle-max-voltage",
            0x010A10 to "lambda-sensor-period",
            0x05010A to "lambda-rich-to-lean-threshold",
            0x05020A to "lambda-lean-to-rich-threshold",
            0x05030A to "lambda-switch-low-voltage",
            0x05040A to "lambda-switch-high-voltage",
            0x050510 to "lambda-rich-to-lean-switch-time",
            0x050610 to "lambda-lean-to-rich-switch-time",
            0x05070A to "lambda-cycle-min-voltage",
            0x05080A to "lambda-cycle-max-voltage",
            0x050A10 to "lambda-sensor-period",
            0x020510 to "post-catalyst-rich-to-lean-gradient-time",
            0x02070A to "lambda-cycle-min-voltage",
            0x02080A to "lambda-cycle-max-voltage",
            0x060510 to "post-catalyst-rich-to-lean-gradient-time",
            0x06070A to "lambda-cycle-min-voltage",
            0x06080A to "lambda-cycle-max-voltage",
        )
        for ((id,key) in expected) {
            val mid=id shr 16; val tid=(id shr 8) and 255; val uasid=id and 255
            assertEquals(key,ObdCanMonitorRecords.gmCandidate(mid,tid,uasid)?.key)
            assertNull(ObdCanMonitorRecords.gmCandidate(mid,tid,0xFF))
            assertNotNull(ObdCanMonitorRecords.testKey(mid,tid,uasid))
        }
        assertNull(ObdCanMonitorRecords.gmCandidate(0x03,0x01,0x0A))
        assertNull(ObdCanMonitorRecords.gmCandidate(0x02,0x06,0x10))
        assertEquals("rich-lean-time",ObdCanMonitorRecords.testKey(0x02,0x05,0x10))
    }

    @Test fun gmMisfireAndDpfCandidatesAreExact() {
        val lookup=ObdCanMonitorRecords::gmCandidate
        val expected=listOf(
            Triple(0x31AE24,"airflow-positive-egr-excessive-variant-unresolved",null),
            Triple(0x31AF24,"airflow-negative-egr-insufficient-variant-unresolved",null),
            Triple(0x3CE00A,"evap-small-leak-test1-variant-unresolved",null),
            Triple(0x3CE10A,"evap-small-leak-test2-variant-unresolved",null),
            Triple(0x3CE2FD,"evap-small-leak-pressure-variant-unresolved",null),
            Triple(0x3CE3FD,"evap-dcv-ldp-leak-pressure-variant-unresolved",null),
            Triple(0x3CE42E,"evap-vent-stuck-open-boolean-variant-unresolved",null),
            Triple(0xA5A524,"cylinder4-misfire-ewma-oem",null),
            Triple(0xA6A524,"cylinder5-misfire-ewma-oem",null),
            Triple(0xA7A524,"cylinder6-misfire-ewma-oem",null),
            Triple(0xA8A524,"cylinder7-misfire-ewma-oem",null),
            Triple(0xA9A524,"cylinder8-misfire-ewma-oem",null),
            Triple(0xAA0B24,"cylinder9-misfire-ewma-calculated",16),
            Triple(0xAA0C24,"cylinder9-misfire-cycle-count-calculated",16),
            Triple(0xAB0B24,"cylinder10-misfire-ewma-calculated",16),
            Triple(0xAB0C24,"cylinder10-misfire-cycle-count-calculated",16),
            Triple(0xAC0B24,"cylinder11-misfire-ewma-calculated",16),
            Triple(0xAC0C24,"cylinder11-misfire-cycle-count-calculated",16),
            Triple(0xAD0B24,"cylinder12-misfire-ewma-calculated",16),
            Triple(0xAD0C24,"cylinder12-misfire-cycle-count-calculated",16),
            Triple(0x989084,"scr-nox-efficiency-variant-unresolved",null),
            Triple(0x989784,"scr-nox-bank1-variant-unresolved",19),
            Triple(0xA20B24,"cylinder1-misfire-ewma-variant-unresolved",null),
            Triple(0xA20C24,"cylinder1-misfire-cycle-count-variant-unresolved",null),
            Triple(0xA30B24,"cylinder2-misfire-ewma-variant-unresolved",null),
            Triple(0xA30C24,"cylinder2-misfire-cycle-count-variant-unresolved",null),
            Triple(0xA40B24,"cylinder3-misfire-ewma-variant-unresolved",null),
            Triple(0xA40C24,"cylinder3-misfire-cycle-count-variant-unresolved",null),
            Triple(0xA50B24,"cylinder4-misfire-ewma-variant-unresolved",null),
            Triple(0xA50C24,"cylinder4-misfire-cycle-count-variant-unresolved",null),
            Triple(0xA60B24,"cylinder5-misfire-ewma-variant-unresolved",null),
            Triple(0xA60C24,"cylinder5-misfire-cycle-count-variant-unresolved",null),
            Triple(0xA70B24,"cylinder6-misfire-ewma-variant-unresolved",null),
            Triple(0xA70C24,"cylinder6-misfire-cycle-count-variant-unresolved",null),
            Triple(0xA80B24,"cylinder7-misfire-ewma-variant-unresolved",null),
            Triple(0xA80C24,"cylinder7-misfire-cycle-count-variant-unresolved",null),
            Triple(0xA90B24,"cylinder8-misfire-ewma-variant-unresolved",null),
            Triple(0xA90C24,"cylinder8-misfire-cycle-count-variant-unresolved",null),
            Triple(0xB2E024,"dpf-post-injection-temperature-low-count",null),
            Triple(0xB2E124,"dpf-post-injection-temperature-high-count",null),
            Triple(0xB2E224,"dpf-hci-injection-temperature-low-count",null),
            Triple(0xB2E324,"dpf-hci-injection-temperature-high-count",null),
            Triple(0xB2E424,"dpf-after-injection-temperature-low-count",null),
            Triple(0xB2E524,"dpf-after-injection-temperature-high-count",null),
            Triple(0xB2F004,"dpf-efficiency-normalized",16),
            Triple(0xB2F017,"dpf-efficiency-pressure",null),
            Triple(0xB2F120,"dpf-regeneration-frequency-ratio",15),
            Triple(0xB2F136,"dpf-regeneration-frequency-mass",14),
            Triple(0xB2F296,"dpf-injector-regeneration-temperature-low",null),
            Triple(0xB2F396,"dpf-injector-regeneration-temperature-high",null),
            Triple(0xB2F496,"dpf-stage1-regeneration-temperature-low",null),
            Triple(0xB2F596,"dpf-stage1-regeneration-temperature-high",null),
            Triple(0xB2F606,"dpf-efficiency-monitor-ratio",16),
            Triple(0xB2F683,"dpf-efficiency-monitor-signed",null),
            Triple(0xB2F724,"dpf-nonfunctional-count",null),
            Triple(0xB2F817,"dpf-differential-pressure-high",16),
            Triple(0xB2F981,"dpf-bank1-substrate-missing",21),
            Triple(0xB2FA83,"dpf-bank1-substrate-degraded",21),
            Triple(0xB3F981,"dpf-bank2-substrate-missing",21),
            Triple(0xB3FA83,"dpf-bank2-substrate-degraded",21),
        )
        for((id,key,note) in expected){
            val result=lookup(id shr 16,(id shr 8) and 255,id and 255)
            assertEquals(key,result?.key)
            assertEquals(note,result?.footnote)
        }
        assertNull(lookup(0xA4,0xA5,0x24))
        assertNull(lookup(0xAA,0xA5,0x24))
        assertNull(lookup(0xA5,0xA5,0x25))
        assertNull(lookup(0xB3,0xF8,0x17))
        assertNull(lookup(0xB2,0xF9,0x83))
    }

    @Test fun gmBankTwoLambdaCandidatesAreExact() {
        val lookup=ObdCanMonitorRecords::gmCandidate
        val expected=listOf(
            Triple(0x051006,"wideband-slow-response",1),
            Triple(0x05802B,"lambda-rich-to-lean-switch-count",null),
            Triple(0x05812B,"lambda-lean-to-rich-switch-count",null),
            Triple(0x058220,"lambda-transition-ratio",null),
            Triple(0x05830A,"lambda-half-period-low-threshold",null),
            Triple(0x05840A,"lambda-half-period-high-threshold",null),
            Triple(0x058510,"lambda-half-period-rich-to-lean",null),
            Triple(0x058610,"lambda-half-period-lean-to-rich",null),
            Triple(0x058710,"lambda-half-period-sum",null),
            Triple(0x058890,"lambda-transition-asymmetry",null),
            Triple(0x058906,"wideband-slow-response",null),
            Triple(0x058EB1,"lambda-average-slope",null),
            Triple(0x058FB1,"lambda-positive-slope",null),
            Triple(0x0590B1,"lambda-negative-slope",null),
            Triple(0x059190,"lambda-delayed-rich-to-lean",null),
            Triple(0x059290,"lambda-delayed-lean-to-rich",null),
            Triple(0x059310,"lambda-dynamic-period",16),
            Triple(0x059490,"lambda-dynamic-symmetry",16),
            Triple(0x05981E,"lambda-stuck-lean-ratio",null),
            Triple(0x05990A,"lambda-stuck-lean-voltage",null),
            Triple(0x059A10,"lambda-stuck-lean-time",null),
            Triple(0x059B10,"lambda-stuck-rich-time",null),
            Triple(0x060520,"post-catalyst-fuel-cut-transition",null),
            Triple(0x06810A,"post-catalyst-below-target-voltage",9),
            Triple(0x06820A,"post-catalyst-above-target-voltage",null),
            Triple(0x068610,"post-catalyst-rich-to-lean-delay",null),
            Triple(0x068A24,"post-catalyst-open-test",null),
            Triple(0x068B0A,"post-catalyst-rich-test",null),
            Triple(0x068C0A,"post-catalyst-lean-test",null),
            Triple(0x06910A,"post-catalyst-initial-rich-to-lean-delay",null),
            Triple(0x06920A,"post-catalyst-initial-lean-to-rich-delay",null),
            Triple(0x069303,"post-catalyst-slow-rich-to-lean",null),
            Triple(0x069403,"post-catalyst-slow-lean-to-rich",null),
        )
        for((id,key,note) in expected){
            val result=lookup(id shr 16,(id shr 8) and 255,id and 255)
            assertEquals(key,result?.key)
            assertEquals(note,result?.footnote)
        }
        assertNull(lookup(0x05,0x93,0x90))
        assertNull(lookup(0x06,0x81,0x24))
        assertNull(lookup(0x07,0x81,0x0A))
        assertNull(lookup(0x06,0x93,0x10))
    }

    @Test fun gmBankOneLambdaNoxAndPmCandidatesAreExact() {
        val lookup=ObdCanMonitorRecords::gmCandidate
        val expected=listOf(
            Triple(0x011006,"wideband-slow-response",1),
            Triple(0x018016,"pm-temperature-plausibility",null),
            Triple(0x01802B,"lambda-rich-to-lean-switch-count",10),
            Triple(0x018124,"pm-temperature-performance-count",16),
            Triple(0x01812B,"lambda-lean-to-rich-switch-count",10),
            Triple(0x018241,"pm-shunt-current",16),
            Triple(0x018341,"pm-regeneration-electrode-current",16),
            Triple(0x018404,"pm-regeneration-electrode-difference",16),
            Triple(0x01850C,"pm-protection-tube-voltage",16),
            Triple(0x018724,"pm-sensitivity-count",16),
            Triple(0x018941,"pm-circuit-low-current",21),
            Triple(0x018FB1,"lambda-positive-slope",null),
            Triple(0x0190B1,"lambda-negative-slope",null),
            Triple(0x019190,"lambda-delayed-rich-to-lean",11),
            Triple(0x019290,"lambda-delayed-lean-to-rich",11),
            Triple(0x019310,"lambda-dynamic-period",16),
            Triple(0x019490,"lambda-dynamic-symmetry",16),
            Triple(0x019583,"pm-protection-tube-signed-performance",21),
            Triple(0x019641,"pm-processor-current",21),
            Triple(0x01981E,"lambda-stuck-lean-ratio",null),
            Triple(0x01990A,"lambda-stuck-lean-voltage",null),
            Triple(0x019A10,"lambda-stuck-lean-time",null),
            Triple(0x019B10,"lambda-stuck-rich-time",null),
            Triple(0x01D024,"lambda-overrun-plausibility-count",null),
            Triple(0x01D124,"lambda-dynamic-signal-count",null),
            Triple(0x01D210,"nox-high-to-low-time",null),
            Triple(0x01D211,"nox-dynamic-response-time",null),
            Triple(0x01D386,"nox-high-signal",null),
            Triple(0x01D424,"nox-signal-debounce-count",null),
            Triple(0x01D486,"nox-low-signal",null),
            Triple(0x01D5AF,"nox-signal-ewma",null),
            Triple(0x01D5B0,"nox-signal-ewma",null),
            Triple(0x01E010,"lambda-increasing-low-time",null),
            Triple(0x01E090,"lambda-increasing-signed-time",16),
            Triple(0x01E110,"lambda-increasing-high-time",null),
            Triple(0x01E210,"lambda-decreasing-low-time",null),
            Triple(0x01E290,"lambda-decreasing-signed-time",16),
            Triple(0x01E310,"lambda-decreasing-high-time",14),
            Triple(0x01E320,"lambda-decreasing-high-ratio",15),
            Triple(0x01E430,"oxygen-part-load-high",null),
            Triple(0x01E530,"oxygen-part-load-low",null),
            Triple(0x01E610,"nox-low-to-high-delay",15),
            Triple(0x01E611,"nox-low-to-high-time",14),
            Triple(0x01E720,"nox-low-to-high-ratio",null),
            Triple(0x01E8B0,"oxygen-overrun-plausibility-percent",null),
            Triple(0x01E824,"oxygen-overrun-plausibility-count",17),
            Triple(0x01E9B0,"oxygen-load-plausibility-percent",null),
            Triple(0x01E924,"oxygen-load-plausibility-count",17),
            Triple(0x01EA24,"nox-heater-sense-count",null),
            Triple(0x01D624,"nox-high-to-low-count",16),
            Triple(0x01ED24,"oxygen-load-plausibility-count",17),
            Triple(0x01EDB0,"oxygen-overrun-plausibility-percent",16),
            Triple(0x01EE24,"oxygen-load-plausibility-count",17),
            Triple(0x01EEB0,"oxygen-load-plausibility-percent",16),
            Triple(0x01EF20,"nox-self-diagnostic-ratio",16),
            Triple(0x01F010,"lambda-increasing-low-time",16),
            Triple(0x01F090,"lambda-sensor2-increasing-signed-time",16),
            Triple(0x01F110,"lambda-increasing-high-time",16),
            Triple(0x01F210,"lambda-decreasing-low-time",16),
            Triple(0x01F290,"lambda-sensor2-decreasing-signed-time",16),
            Triple(0x01F320,"lambda-decreasing-high-ratio",16),
            Triple(0x01F482,"nox-sensor1-min-offset",16),
            Triple(0x01F582,"nox-sensor2-min-offset",16),
            Triple(0x01F604,"nox-sensor2-slow-response",16),
            Triple(0x01F782,"nox-sensor3-min-offset",16),
            Triple(0x01F820,"nox-sensor3-self-diagnostic-ratio",16),
        )
        for((id,key,note) in expected){
            val result=lookup(id shr 16,(id shr 8) and 255,id and 255)
            assertEquals(key,result?.key)
            assertEquals(note,result?.footnote)
        }
        assertNull(lookup(0x01,0x82,0x24))
        assertNull(lookup(0x01,0xF4,0x83))
        assertNull(lookup(0x01,0xE3,0x90))
    }

    @Test fun gmBankOneDownstreamAndSensorThreeCandidatesAreExact() {
        val lookup=ObdCanMonitorRecords::gmCandidate
        val expected=listOf(
            Triple(0x01F990,"lambda-sensor3-increasing-time",16),
            Triple(0x01FA90,"lambda-sensor3-decreasing-time",16),
            Triple(0x01FB24,"oxygen-sensor3-overrun-count",17),
            Triple(0x01FBB0,"oxygen-sensor3-overrun-percent",16),
            Triple(0x01FC24,"oxygen-sensor3-load-count",17),
            Triple(0x01FCB0,"oxygen-sensor3-load-percent",16),
            Triple(0x020520,"post-catalyst-fuel-cut-transition",null),
            Triple(0x028016,"pm-temperature-plausibility",16),
            Triple(0x028124,"pm-temperature-performance-count",16),
            Triple(0x02810A,"lambda-functional-max-voltage",8),
            Triple(0x028241,"pm-shunt-current",16),
            Triple(0x02820A,"lambda-functional-min-voltage",8),
            Triple(0x028341,"pm-regeneration-electrode-current",16),
            Triple(0x028404,"pm-regeneration-electrode-difference",16),
            Triple(0x02850C,"pm-protection-tube-voltage",16),
            Triple(0x028610,"post-catalyst-rich-to-lean-delay",null),
            Triple(0x028635,"post-catalyst-rich-to-lean-delay",null),
            Triple(0x028724,"pm-sensitivity-count",16),
            Triple(0x028941,"pm-circuit-low-current",21),
            Triple(0x028A24,"post-catalyst-open-test",null),
            Triple(0x028B0A,"post-catalyst-rich-test",null),
            Triple(0x028C0A,"post-catalyst-lean-test",null),
            Triple(0x02910A,"post-catalyst-initial-rich-to-lean-delay",null),
            Triple(0x02920A,"post-catalyst-initial-lean-to-rich-delay",null),
            Triple(0x029303,"post-catalyst-slow-rich-to-lean",null),
            Triple(0x029311,"post-catalyst-rich-to-lean-gradient-time",16),
            Triple(0x029403,"post-catalyst-slow-lean-to-rich",null),
            Triple(0x029583,"pm-protection-tube-signed-performance",21),
            Triple(0x029641,"pm-processor-current",21),
            Triple(0x02D024,"lambda-overrun-plausibility-count",16),
            Triple(0x02D030,"lambda-overrun-plausibility-percent",16),
            Triple(0x02D124,"lambda-dynamic-signal-count",16),
            Triple(0x02D210,"nox-high-to-low-time",16),
            Triple(0x02D424,"nox-signal-debounce-count",16),
            Triple(0x02D501,"nox-insufficient-peak",null),
            Triple(0x02D5AF,"nox-signal-ewma",null),
            Triple(0x02D5B0,"nox-signal-ewma",16),
            Triple(0x02D601,"nox-performance",14),
            Triple(0x02D730,"oxygen-part-load-high",null),
            Triple(0x02D830,"oxygen-part-load-low",null),
            Triple(0x02E010,"lambda-increasing-low-time",16),
            Triple(0x02E020,"nox-self-diagnostic-ratio",15),
            Triple(0x02E081,"nox-self-diagnostic-signed",14),
            Triple(0x02E090,"lambda-sensor1-increasing-signed-time",16),
            Triple(0x02E0AF,"nox-self-diagnostic-signed",16),
            Triple(0x02E110,"lambda-increasing-high-time",16),
            Triple(0x02E181,"nox-stuck-in-range",null),
            Triple(0x02E1AF,"nox-stuck-in-range",16),
            Triple(0x02E210,"lambda-decreasing-low-time",16),
            Triple(0x02E281,"nox-self-diagnostic-abort",null),
            Triple(0x02E290,"lambda-sensor1-decreasing-signed-time",16),
            Triple(0x02E320,"lambda-decreasing-high-ratio",16),
            Triple(0x02E610,"nox-low-to-high-delay",16),
            Triple(0x02E720,"nox-low-to-high-ratio",16),
            Triple(0x02E824,"oxygen-overrun-plausibility-count",17),
            Triple(0x02E8B0,"oxygen-overrun-plausibility-percent",null),
            Triple(0x02E924,"oxygen-load-plausibility-count",17),
            Triple(0x02E9B0,"oxygen-load-plausibility-percent",null),
            Triple(0x02EA24,"nox-heater-sense-count",null),
            Triple(0x02ED24,"oxygen-overrun-plausibility-count",17),
            Triple(0x02EDB0,"oxygen-overrun-plausibility-percent",16),
            Triple(0x02EE24,"oxygen-load-plausibility-count",17),
            Triple(0x02EEB0,"oxygen-load-plausibility-percent",16),
            Triple(0x02EF20,"nox-self-diagnostic-ratio",16),
            Triple(0x02F010,"lambda-increasing-low-time",null),
            Triple(0x02F090,"lambda-increasing-signed-time",16),
            Triple(0x02F110,"lambda-increasing-high-time",null),
            Triple(0x02F210,"lambda-decreasing-low-time",null),
            Triple(0x02F290,"lambda-decreasing-signed-time",16),
            Triple(0x02F320,"lambda-decreasing-high-ratio",null),
            Triple(0x02F482,"nox-sensor1-min-offset",16),
            Triple(0x02F582,"nox-sensor2-min-offset",16),
            Triple(0x02F604,"nox-sensor2-slow-response",16),
            Triple(0x02F782,"nox-sensor3-min-offset",16),
            Triple(0x02F820,"nox-sensor3-self-diagnostic-ratio",16),
            Triple(0x02F990,"lambda-sensor3-increasing-time",16),
            Triple(0x02FA90,"lambda-sensor3-decreasing-time",16),
            Triple(0x02FB24,"oxygen-sensor3-overrun-count",17),
            Triple(0x02FBB0,"oxygen-sensor3-overrun-percent",16),
            Triple(0x02FC24,"oxygen-sensor3-load-count",17),
            Triple(0x02FCB0,"oxygen-sensor3-load-percent",16),
        )
        for((id,key,note) in expected){
            val result=lookup(id shr 16,(id shr 8) and 255,id and 255)
            assertEquals(key,result?.key)
            assertEquals(note,result?.footnote)
        }
        assertNull(lookup(0x02,0x86,0x24))
        assertNull(lookup(0x02,0xE0,0x24))
        assertNull(lookup(0x01,0xFC,0x81))
    }

    @Test fun gmBankOneAdditionalSensorCandidatesAreExact() {
        val lookup=ObdCanMonitorRecords::gmCandidate
        val expected=listOf(
            Triple(0x038016,"pm-temperature-plausibility",null),
            Triple(0x038124,"pm-temperature-performance-count",null),
            Triple(0x038241,"pm-shunt-current",null),
            Triple(0x038341,"pm-regeneration-electrode-current",null),
            Triple(0x038404,"pm-regeneration-electrode-difference",null),
            Triple(0x03850C,"pm-protection-tube-voltage",null),
            Triple(0x038724,"pm-sensitivity-count",null),
            Triple(0x038941,"pm-circuit-low-current",21),
            Triple(0x038A24,"post-catalyst-open-test",null),
            Triple(0x038B0A,"post-catalyst-rich-test",null),
            Triple(0x038C0A,"post-catalyst-lean-test",null),
            Triple(0x03910A,"post-catalyst-initial-rich-to-lean-delay",null),
            Triple(0x03920A,"post-catalyst-initial-lean-to-rich-delay",null),
            Triple(0x039303,"post-catalyst-slow-rich-to-lean",null),
            Triple(0x039403,"post-catalyst-slow-lean-to-rich",null),
            Triple(0x039583,"pm-protection-tube-signed-performance",21),
            Triple(0x039641,"pm-processor-current",21),
            Triple(0x03D024,"lambda-overrun-plausibility-count",16),
            Triple(0x03D124,"lambda-dynamic-signal-count",16),
            Triple(0x03D210,"nox-high-to-low-time",16),
            Triple(0x03D424,"nox-signal-debounce-count",16),
            Triple(0x03D5AF,"nox-signal-ewma",16),
            Triple(0x03D5B0,"nox-signal-ewma",16),
            Triple(0x03D601,"nox-performance",16),
            Triple(0x03D624,"nox-high-to-low-count",16),
            Triple(0x03E090,"lambda-sensor1-increasing-signed-time",16),
            Triple(0x03E010,"lambda-increasing-low-time",16),
            Triple(0x03E0AF,"nox-self-diagnostic-signed",16),
            Triple(0x03E110,"lambda-increasing-high-time",16),
            Triple(0x03E210,"lambda-decreasing-low-time",16),
            Triple(0x03E281,"nox-self-diagnostic-abort",16),
            Triple(0x03E290,"lambda-sensor1-decreasing-signed-time",16),
            Triple(0x03E320,"lambda-decreasing-high-ratio",16),
            Triple(0x03E610,"nox-low-to-high-delay",16),
            Triple(0x03E720,"nox-low-to-high-ratio",16),
            Triple(0x03E824,"oxygen-overrun-plausibility-count",17),
            Triple(0x03E8B0,"oxygen-overrun-plausibility-percent",16),
            Triple(0x03E924,"oxygen-load-plausibility-count",17),
            Triple(0x03E9B0,"oxygen-load-plausibility-percent",16),
            Triple(0x03ED24,"oxygen-overrun-plausibility-count",17),
            Triple(0x03EDB0,"oxygen-overrun-plausibility-percent",16),
            Triple(0x03EE24,"oxygen-load-plausibility-count",17),
            Triple(0x03EEB0,"oxygen-load-plausibility-percent",16),
            Triple(0x03EF20,"nox-self-diagnostic-ratio",16),
            Triple(0x03F010,"lambda-increasing-low-time",16),
            Triple(0x03F090,"lambda-sensor2-increasing-signed-time",16),
            Triple(0x03F110,"lambda-increasing-high-time",16),
            Triple(0x03F210,"lambda-decreasing-low-time",16),
            Triple(0x03F290,"lambda-sensor2-decreasing-signed-time",16),
            Triple(0x03F320,"lambda-decreasing-high-ratio",16),
            Triple(0x03F482,"nox-sensor1-min-offset",16),
            Triple(0x03F582,"nox-sensor2-min-offset",16),
            Triple(0x03F604,"nox-sensor2-slow-response",16),
            Triple(0x03F782,"nox-sensor3-min-offset",16),
            Triple(0x03F820,"nox-sensor3-self-diagnostic-ratio",16),
            Triple(0x03F92F,"pm-sensitivity-percent",16),
            Triple(0x03F990,"lambda-sensor3-increasing-time",16),
            Triple(0x03FA90,"lambda-sensor3-decreasing-time",16),
            Triple(0x03FB24,"oxygen-sensor3-overrun-count",17),
            Triple(0x03FBB0,"oxygen-sensor3-overrun-percent",16),
            Triple(0x03FC24,"oxygen-sensor3-load-count",17),
            Triple(0x03FCB0,"oxygen-sensor3-load-percent",16),
            Triple(0x03FD41,"pm-shunt-current",16),
            Triple(0x03FE2F,"pm-protection-tube-integrated-voltage-percent",16),
            Triple(0x048016,"pm-temperature-plausibility",16),
            Triple(0x048124,"pm-temperature-performance-count",16),
            Triple(0x048241,"pm-shunt-current",16),
            Triple(0x048341,"pm-regeneration-electrode-current",16),
            Triple(0x048404,"pm-regeneration-electrode-difference",16),
            Triple(0x04850C,"pm-protection-tube-voltage",16),
            Triple(0x048941,"pm-circuit-low-current",21),
            Triple(0x048724,"pm-sensitivity-count",16),
            Triple(0x049583,"pm-protection-tube-signed-performance",21),
            Triple(0x049641,"pm-processor-current",21),
            Triple(0x04D024,"lambda-overrun-plausibility-count",16),
            Triple(0x04D124,"lambda-dynamic-signal-count",16),
            Triple(0x04D210,"nox-high-to-low-time",16),
            Triple(0x04D424,"nox-signal-debounce-count",16),
            Triple(0x04D5AF,"nox-signal-ewma",16),
            Triple(0x04D5B0,"nox-signal-ewma",16),
            Triple(0x04D624,"nox-high-to-low-count",16),
            Triple(0x04E010,"lambda-increasing-low-time",16),
            Triple(0x04E090,"lambda-sensor1-increasing-signed-time",16),
            Triple(0x04E110,"lambda-increasing-high-time",16),
            Triple(0x04E210,"lambda-decreasing-low-time",16),
            Triple(0x04E290,"lambda-sensor1-decreasing-signed-time",16),
            Triple(0x04E320,"lambda-decreasing-high-ratio",16),
            Triple(0x04E610,"nox-low-to-high-delay",16),
            Triple(0x04E720,"nox-low-to-high-ratio",16),
            Triple(0x04E824,"oxygen-overrun-plausibility-count",17),
            Triple(0x04E8B0,"oxygen-overrun-plausibility-percent",16),
            Triple(0x04E924,"oxygen-load-plausibility-count",17),
            Triple(0x04E9B0,"oxygen-load-plausibility-percent",16),
            Triple(0x04ED24,"oxygen-overrun-plausibility-count",17),
            Triple(0x04EDB0,"oxygen-overrun-plausibility-percent",16),
            Triple(0x04EE24,"oxygen-load-plausibility-count",17),
            Triple(0x04EEB0,"oxygen-load-plausibility-percent",16),
            Triple(0x04EF20,"nox-self-diagnostic-ratio",16),
            Triple(0x04F010,"lambda-increasing-low-time",16),
            Triple(0x04F090,"lambda-sensor2-increasing-signed-time",16),
            Triple(0x04F110,"lambda-increasing-high-time",16),
            Triple(0x04F210,"lambda-decreasing-low-time",16),
            Triple(0x04F290,"lambda-sensor2-decreasing-signed-time",16),
            Triple(0x04F320,"lambda-decreasing-high-ratio",16),
            Triple(0x04F482,"nox-sensor1-min-offset",16),
            Triple(0x04F582,"nox-sensor2-min-offset",16),
            Triple(0x04F604,"nox-sensor2-slow-response",16),
            Triple(0x04F782,"nox-sensor3-min-offset",16),
            Triple(0x04F820,"nox-sensor3-self-diagnostic-ratio",16),
            Triple(0x04F990,"lambda-sensor3-increasing-time",16),
            Triple(0x04FA90,"lambda-sensor3-decreasing-time",16),
            Triple(0x04FB24,"oxygen-sensor4-overrun-count",17),
            Triple(0x04FBB0,"oxygen-sensor3-overrun-percent",16),
            Triple(0x04FC24,"oxygen-sensor4-load-count",17),
            Triple(0x04FCB0,"oxygen-sensor3-load-percent",16),
            Triple(0x078A24,"post-catalyst-open-test",null),
            Triple(0x078B0A,"post-catalyst-rich-test",null),
            Triple(0x078C0A,"post-catalyst-lean-test",null),
            Triple(0x07910A,"post-catalyst-initial-rich-to-lean-delay",null),
            Triple(0x07920A,"post-catalyst-initial-lean-to-rich-delay",null),
            Triple(0x079303,"post-catalyst-slow-rich-to-lean",null),
            Triple(0x079403,"post-catalyst-slow-lean-to-rich",null),
            Triple(0x21A206,"oxidation-catalyst-passive-efficiency",null),
            Triple(0x21A239,"oxidation-catalyst-passive-efficiency",16),
            Triple(0x21A384,"main-catalyst-efficiency",16),
            Triple(0x21A484,"pre-catalyst-efficiency",16),
            Triple(0x21A511,"doc2-dpf-regeneration-efficiency",16),
            Triple(0x21A684,"nox-no2-feed-gas-monitor",18),
            Triple(0x21A783,"catalyst-system-low-efficiency",20),
            Triple(0x31A02F,"egr-slow-increasing-flow",15),
            Triple(0x31A082,"egr-slow-increasing-flow",14),
            Triple(0x31A12F,"egr-slow-decreasing-flow",15),
            Triple(0x31A182,"egr-slow-decreasing-flow",14),
            Triple(0x31A205,"egr-cooler-efficiency",16),
            Triple(0x31A206,"egr-cooler-efficiency",null),
            Triple(0x31A382,"egr-excessive-flow",null),
            Triple(0x31A482,"egr-insufficient-flow",null),
            Triple(0x31A52F,"egr-b-slow-increasing-flow",16),
            Triple(0x31A62F,"egr-b-slow-decreasing-flow",16),
            Triple(0x31A705,"egr-low-pressure-cooler-efficiency",null),
            Triple(0x31A8FD,"egrf-deceleration-service-test",null),
            Triple(0x31A9FD,"egrf-quick-test",6),
            Triple(0x31AA24,"oxygen-positive-rationality-count",null),
            Triple(0x31AB24,"oxygen-negative-rationality-count",null),
            Triple(0x31AC24,"throttle-airflow-positive-deviation",null),
            Triple(0x31AD24,"throttle-airflow-negative-deviation",null),
            Triple(0x31B024,"egr-low-pressure-insufficient-flow",17),
            Triple(0x31B182,"egr-high-pressure-model-insufficient-flow",19),
            Triple(0x31B282,"egr-low-pressure-model-insufficient-flow",19),
            Triple(0x31B382,"egr-high-pressure-model-excessive-flow",19),
            Triple(0x31B482,"egr-low-pressure-model-excessive-flow",19),
            Triple(0x35B2AF,"vvlr-oil-valve1-stuck-high",16),
            Triple(0x35B3AF,"vvlr-oil-valve1-stuck-low",16),
            Triple(0x35B4AF,"vvlr-oil-valve2-stuck-high",16),
            Triple(0x35B5AF,"vvlr-oil-valve2-stuck-low",16),
            Triple(0x35C024,"sliding-cam-a-actuator-a-profile-performance",16),
            Triple(0x35C124,"sliding-cam-a-actuator-b-profile-performance",16),
            Triple(0x35C224,"sliding-cam-a-actuator-c-profile-performance",16),
            Triple(0x35C324,"sliding-cam-a-actuator-d-profile-performance",16),
            Triple(0x35C424,"sliding-cam-a-actuator-e-profile-performance",16),
            Triple(0x35C524,"sliding-cam-a-actuator-f-profile-performance",16),
            Triple(0x35C624,"sliding-cam-a-actuator-g-profile-performance",16),
            Triple(0x35C724,"sliding-cam-a-actuator-h-profile-performance",16),
            Triple(0x35CA24,"sliding-cam-a-position-sensor-a-performance",16),
            Triple(0x35CB24,"sliding-cam-a-position-sensor-b-performance",16),
            Triple(0x35CC24,"sliding-cam-a-position-sensor-c-performance",16),
            Triple(0x35CD24,"sliding-cam-a-position-sensor-d-performance",16),
            Triple(0x35CE24,"sliding-cam-a-position-sensor-e-performance",16),
            Triple(0x35CF24,"sliding-cam-a-position-sensor-f-performance",16),
            Triple(0x35D024,"sliding-cam-a-sleeve-sensor-a-performance",16),
            Triple(0x35D124,"sliding-cam-a-sleeve-sensor-b-performance",16),
            Triple(0x35D224,"sliding-cam-a-actuator-a-pin-stuck",16),
            Triple(0x35D324,"sliding-cam-a-actuator-b-pin-stuck",16),
            Triple(0x35D424,"sliding-cam-a-actuator-c-pin-stuck",16),
            Triple(0x35D524,"sliding-cam-a-actuator-d-pin-stuck",16),
            Triple(0x35D624,"sliding-cam-a-actuator-e-pin-stuck",16),
            Triple(0x35D724,"sliding-cam-a-actuator-f-pin-stuck",16),
            Triple(0x35D824,"sliding-cam-a-actuator-g-pin-stuck",16),
            Triple(0x35D924,"sliding-cam-a-actuator-h-pin-stuck",16),
            Triple(0x35DA24,"sliding-cam-a-sleeve-sensor-a-unintended-shift",16),
            Triple(0x35DB24,"sliding-cam-a-sleeve-sensor-b-unintended-shift",16),
            Triple(0x36C024,"sliding-cam-b-actuator-a-profile-performance",16),
            Triple(0x36C124,"sliding-cam-b-actuator-b-profile-performance",16),
            Triple(0x36C224,"sliding-cam-b-actuator-c-profile-performance",16),
            Triple(0x36C324,"sliding-cam-b-actuator-d-profile-performance",16),
            Triple(0x36C424,"sliding-cam-b-sleeve-sensor-a-performance",16),
            Triple(0x36C524,"sliding-cam-b-sleeve-sensor-b-performance",16),
            Triple(0x36C624,"sliding-cam-b-actuator-a-pin-stuck",16),
            Triple(0x36C724,"sliding-cam-b-actuator-b-pin-stuck",16),
            Triple(0x36C824,"sliding-cam-b-actuator-c-pin-stuck",16),
            Triple(0x36C924,"sliding-cam-b-actuator-d-pin-stuck",16),
            Triple(0x36CA24,"sliding-cam-b-sleeve-sensor-a-unintended-shift",16),
            Triple(0x36CB24,"sliding-cam-b-sleeve-sensor-b-unintended-shift",16),
            Triple(0x3AEC0A,"evap-large-leak-erev-test1",null),
            Triple(0x3AED0A,"evap-large-leak-erev-test2",null),
            Triple(0x3AEEFD,"evap-large-leak-erev-test3",null),
            Triple(0x3CC332,"evap-small-leak-diameter",null),
            Triple(0x3CC3B0,"evap-small-leak-slope",null),
            Triple(0x3CC805,"evap-natural-vacuum-small-leak",null),
            Triple(0x3CC820,"evap-natural-vacuum-small-leak",null),
            Triple(0x3CC8FD,"evap-natural-vacuum-small-leak",null),
            Triple(0x3CC920,"evap-natural-vacuum-rezero",null),
            Triple(0x3CC9FE,"evap-canister-vent-valve-stuck-closed",null),
            Triple(0x3CCA24,"evap-fuel-level-plausibility",null),
            Triple(0x3CCB24,"evap-natural-vacuum-plausibility",null),
            Triple(0x3CCBFE,"evap-canister-purge-valve-stuck-open",null),
            Triple(0x3CE5FE,"evap-vent-valve-stuck-open-pressure",null),
            Triple(0x3CE62E,"evap-vent-valve-stuck-closed-boolean",null),
            Triple(0x3CE7FE,"evap-vent-valve-stuck-closed-pressure",null),
            Triple(0x3CE8FD,"evap-vent-valve-stuck-closed-kpa",null),
            Triple(0x3CE9FD,"evap-pump-tank-restriction-pressure",16),
            Triple(0x41EA24,"nox-heater-sense-sensor1",null),
            Triple(0x41EC24,"nox-heater-sense-sensor1",16),
            Triple(0x41ED24,"nox-heater-sense-sensor3",21),
            Triple(0x42EA24,"nox-heater-sense-sensor2",null),
            Triple(0x42EC24,"nox-heater-sense-sensor2",16),
            Triple(0x42ED24,"nox-heater-sense-sensor3",21),
            Triple(0x43D011,"heater-activation-duration",null),
            Triple(0x43D10F,"heater-current-feedback",null),
            Triple(0x43D224,"heater-feedback-sample-count",null),
            Triple(0x43D384,"heater-resistance-deviation",null),
            Triple(0x43EA24,"nox-heater-sense-sensor3",16),
            Triple(0x43EC24,"nox-heater-sense-sensor3",16),
            Triple(0x43ED24,"nox-heater-sense-sensor3",21),
            Triple(0x44EA24,"nox-heater-sense-sensor4",16),
            Triple(0x44EC24,"nox-heater-sense-sensor4",16),
        )
        for((id,key,note) in expected){
            val result=lookup(id shr 16,(id shr 8) and 255,id and 255)
            assertEquals(key,result?.key)
            assertEquals(note,result?.footnote)
        }
        assertNull(lookup(0x04,0xF9,0x2F))
        assertNull(lookup(0x03,0xFC,0x81))
        assertNull(lookup(0x04,0xE2,0x81))
        assertNull(lookup(0x31,0xAF,0x23))
        assertNull(lookup(0x07,0x8B,0x24))
        assertNull(lookup(0x22,0xA7,0x83))
        assertNull(lookup(0x36,0xCC,0x24))
        assertNull(lookup(0x35,0xB2,0xB0))
        assertNull(lookup(0x3C,0xE9,0x2E))
        assertNull(lookup(0x44,0xED,0x24))
        assertNull(lookup(0x45,0xEA,0x24))
        assertNull(lookup(0x43,0xD3,0x13))
        assertNull(lookup(0xAA,0x0B,0x23))
        assertNull(lookup(0xAE,0x0C,0x24))
        assertNull(lookup(0xAA,0xA5,0x24))
    }

    @Test fun gmReferenceRequiresExactTripleAndPreservesApplicabilityNote() {
        val lookup=ObdCanMonitorRecords::gmCandidate
        assertEquals("vvt-intake-angle-error",lookup(0x35,0x9E,0x9C)?.key)
        assertEquals(8,lookup(0x35,0x9E,0x9C)?.footnote)
        assertEquals(9,lookup(0x36,0x9E,0x9C)?.footnote)
        assertEquals(16,lookup(0x22,0xA1,1)?.footnote)
        assertEquals("lambda-dynamic-response",lookup(1,0x83,5)?.key)
        assertEquals("lambda-half-period-low-threshold",lookup(1,0x83,0x0A)?.key)
        assertEquals("evap-weak-vacuum-volume",lookup(0x3A,0xC0,0x3F)?.key)
        assertNull(lookup(0x35,0x9E,0x24))
        assertNull(lookup(0x37,0x9E,0x9C))
        assertNull(lookup(0x135,0x9E,0x9C))
        assertNull(lookup(0x31,0xAE,0x23)) // undocumented exact triplet
        assertNull(ObdCanMonitorRecords.testKey(0x35,0x9E,0x9C))
    }

    @Test fun historicalTestIdentifiersAreScopedAndManufacturerTestsRemainRaw() {
        val lookup=ObdCanMonitorRecords::testKey
        assertEquals(10,(0..255).count { lookup(1,it,0x0B)!=null })
        assertEquals("rich-lean-threshold",lookup(1,1,0x0B))
        assertEquals("sensor-period",lookup(0x10,0x0A,0x10))
        assertEquals("misfire-ewma",lookup(0xA2,0x0B,0x24))
        assertEquals("misfire-cycle-count",lookup(0xAD,0x0C,0x24))
        assertNull(lookup(0x21,1,0x0B))
        assertNull(lookup(0xA1,0x0B,0x24))
        assertNull(lookup(0xA2,0x0C,0xFF))
        assertNull(lookup(1,0x80,0x0B))
        assertEquals("MANUFACTURER_DEFINED_2006",ObdCanMonitorRecords.testNamespace(0xFE))
        assertEquals("RESERVED_2006",ObdCanMonitorRecords.testNamespace(0xFF))
        assertEquals("STANDARD_2006",ObdCanMonitorRecords.testNamespace(0x0C))
        assertTrue(ObdCanMonitorRecords.Result(0xA2,0x0C,0x24,3,0,65535)
            .rawText().contains("TEST=misfire-cycle-count"))
    }

    @Test fun monitor2011CatalogueAndTestScalingStayVersioned() {
        assertEquals(86,(0..255).count { ObdCanMonitorRecords.monitorKey2011(it)!=null })
        val additions=mapOf(
            0x35 to "vvt-b1",
            0x36 to "vvt-b2",
            0x37 to "vvt-b3",
            0x38 to "vvt-b4",
            0x85 to "boost-pressure-control-b1",
            0x86 to "boost-pressure-control-b2",
            0x90 to "nox-adsorber-b1",
            0x91 to "nox-adsorber-b2",
            0x98 to "nox-scr-catalyst-b1",
            0x99 to "nox-scr-catalyst-b2",
            0xAE to "misfire-cylinder-13",
            0xAF to "misfire-cylinder-14",
            0xB0 to "misfire-cylinder-15",
            0xB1 to "misfire-cylinder-16",
            0xB2 to "pm-filter-b1",
            0xB3 to "pm-filter-b2",
        )
        for((mid,key) in additions){
            assertNull(ObdCanMonitorRecords.monitorKey(mid))
            assertEquals(key,ObdCanMonitorRecords.monitorKey2011(mid))
        }
        assertEquals("exhaust-gas-b4-s4",ObdCanMonitorRecords.monitorKey2011(0x10))
        assertEquals("exhaust-gas-heater-b4-s4",ObdCanMonitorRecords.monitorKey2011(0x50))
        assertNull(ObdCanMonitorRecords.monitorKey2011(0xE1))
        for(mid in 0xAE..0xB1)for(tid in listOf(0x0B,0x0C))
            assertNull(ObdCanMonitorRecords.testKey2011(mid,tid,0x24))
        assertEquals("rich-lean-threshold",ObdCanMonitorRecords.testKey2011(1,1,0x0A))
        assertNull(ObdCanMonitorRecords.testKey2011(1,1,0x10))
        assertNull(ObdCanMonitorRecords.testKey2011(1,5,0x0A))
        assertEquals("rich-lean-time",ObdCanMonitorRecords.testKey2011(1,5,0x10))
        val raw=ObdCanMonitorRecords.Result(0xB1,0x0B,0x24,2,0,10).rawText()
        assertTrue(raw.contains("MONITOR_2011=misfire-cylinder-16"))
        assertFalse(raw.contains("TEST=misfire-ewma"))
    }

    @Test fun historicalMonitorIdentityCoversDefinedGroupsWithoutGuessing() {
        val lookup=ObdCanMonitorRecords::monitorKey
        assertEquals(70,(0..255).count { lookup(it)!=null })
        for((mid,key) in mapOf(1 to "o2-b1-s1",0x10 to "o2-b4-s4",
            0x21 to "catalyst-b1",0x3C to "evap-leak-020in",
            0x50 to "o2-heater-b4-s4",0x74 to "secondary-air-4",
            0xA1 to "misfire-general",0xAD to "misfire-cylinder-12"))
            assertEquals(key,lookup(mid))
        for(mid in listOf(-1,0,0x20,0x40,0xAE,0xE1,0xFF,256))
            assertNull(lookup(mid))
        assertTrue(ObdCanMonitorRecords.Result(0xA2,1,0xFF,1,0,2)
            .rawText().contains("MONITOR=misfire-cylinder-1"))
    }

    @Test fun bitmapAndResultsAreSeparateNamespaces() = runBlocking {
        val commands = mutableListOf<String>()
        val engine = Obd2FeatureEngine(ObdCommandChannel { cmd, _ ->
            commands += cmd
            when (cmd) {
                "0600" -> "460080000001"
                "0620" -> "462080000000"
                "0601" -> "00A\r0: 460101240064\r1: 000000C8"
                "0621" -> "46218024000100000002"
                else -> "NO DATA"
            }
        })
        val report = requireNotNull(engine.readMonitorTests())
        assertEquals(listOf("0600","0620","0601","0621"), commands)
        assertTrue(report.contains("MID=01 TID=01 UASID=24 RAW=0064"))
        assertTrue(report.contains("MID=21 TID=80 UASID=24 RAW=0001"))
        assertFalse(report.contains("PARTIAL"))
    }

    @Test fun knownMonitorScalingKeepsRawDataAndDecodesSignedLimits() {
        val signed = requireNotNull(ObdCanMonitorRecords.results("46010190FFFF80000000", 1)).single()
        val value = requireNotNull(signed.scaled())
        assertEquals("ms", value.unit)
        assertEquals(-1.0, value.value, 0.0)
        assertEquals(-32768.0, value.minimum, 0.0)
        assertEquals(0.0, value.maximum, 0.0)
        assertEquals("WITHIN", value.numericRelation)
        assertTrue(signed.rawText().contains("RAW=FFFF"))
        assertTrue(signed.rawText().contains("UNIT=ms"))
        val unknown = requireNotNull(ObdCanMonitorRecords.results("460101FF000100000002", 1)).single()
        assertNull(unknown.scaled())
        assertFalse(unknown.rawText().contains("UNIT="))
        val inverted = ObdCanMonitorRecords.Result(1, 1, 0x24, 2, 3, 1)
        assertEquals("INVERTED_LIMITS", inverted.scaled()?.numericRelation)
        val voltage = ObdCanMonitorRecords.Result(1, 1, 0x0A, 1000, 0, 2000)
        assertEquals(122.0, requireNotNull(voltage.scaled()).value, 1e-10)
    }

    @Test fun historicalScalingCatalogueAndOffsets() {
        val defined=(0..255).filter { ObdCanMonitorRecords.Result(1,1,it,0,0,1).scaled()!=null }
        assertEquals(79,defined.size)
        assertFalse(defined.contains(0x99))
        val temperature=ObdCanMonitorRecords.Result(1,1,0x16,400,0,1000).scaled()!!
        assertEquals(0.0,temperature.value,1e-9)
        assertEquals(-40.0,temperature.minimum,1e-9)
        assertEquals(60.0,temperature.maximum,1e-9)
        val percentage=ObdCanMonitorRecords.Result(1,1,0x39,32768,0,65535).scaled()!!
        assertEquals(0.0,percentage.value,1e-9)
        assertNull(ObdCanMonitorRecords.Result(1,1,0x2E,2,0,1).scaled())
    }

    @Test fun malformedOrUnavailableResultsNeverBecomeMeasurements() {
        assertNull(ObdCanMonitorRecords.support("7F0611", 0))
        assertNull(ObdCanMonitorRecords.support("46008000", 0))
        assertNull(ObdCanMonitorRecords.results("4621802400010000", 0x21))
        assertNull(ObdCanMonitorRecords.results("46228024000100000002", 0x21))
        assertEquals(2, ObdCanMonitorRecords.results(
            "46218024000100000002218124000200000003", 0x21)?.size)
    }

    @Test fun physicalSupportAndResultsRejectForeignHeadersAndMixedRecords() {
        val own = "7E9 06 46 00 80 00 00 00"
        val foreign = "7E8 06 46 00 40 00 00 00"
        assertEquals(setOf(1),ObdCanMonitorRecords.support(own,0,"7E9")?.mids)
        assertEquals(setOf(1),ObdCanMonitorRecords.support("460080000000",0,"7E9")?.mids)
        assertNull(ObdCanMonitorRecords.support(foreign,0,"7E9"))
        assertNull(ObdCanMonitorRecords.support("$own\n$foreign",0,"7E9"))
        assertNull(ObdCanMonitorRecords.support("$own\n7E9 06 46 00 40 00 00 00",0,"7E9"))
        assertNull(ObdCanMonitorRecords.support("460080000000\nCAN ERROR",0,"7E9"))
        assertEquals(setOf(1,2),ObdCanMonitorRecords.support("$own\n$foreign",0)?.mids)
        val frames = "7E9 10 0A 46 01 01 24 00 64\n7E9 21 00 00 00 C8"
        assertEquals(100,ObdCanMonitorRecords.results(frames,1,"7E9")?.single()?.value)
        assertNull(ObdCanMonitorRecords.results(frames.replace("7E9","7E8"),1,"7E9"))
        assertNull(ObdCanMonitorRecords.results(frames+"\n7E8 03 7F 06 22",1,"7E9"))
        assertNull(ObdCanMonitorRecords.results("460101240064000000C8\n7F0622",1,"7E9"))
        assertEquals(100,ObdCanMonitorRecords.results(frames.replace("7E9","18DAF110"),1,"18DAF110")?.single()?.value)
        assertNull(ObdCanMonitorRecords.results(frames.replace("7E9","18DAF111"),1,"18DAF110"))
    }

    @Test fun functionalCanMonitorsKeepResponderHeadersAndCorrelateSupportAndResults() = runBlocking {
        suspend fun scan(next: String, measurement: String): Pair<String, List<String>> {
            val commands = mutableListOf<String>()
            val engine = Obd2FeatureEngine(ObdCommandChannel { cmd, _ ->
                commands += cmd
                when (cmd) {
                    "0600" -> "7E8 06 46 00 80 00 00 01\n7E9 06 46 00 80 00 00 00"
                    "0620" -> next
                    "0601" -> measurement
                    "0621" -> "7E8 10 0A 46 21 01 24 00 05\n7E8 21 00 00 00 C8"
                    else -> error("Unexpected command $cmd")
                }
            }, physicalElmHeaders = true)
            return requireNotNull(engine.readMonitorTests()) to commands
        }
        val ecm = "7E8 10 0A 46 01 01 24 00 64\n7E8 21 00 00 00 C8"
        val tcm = "7E9 10 0A 46 01 01 24 00 32\n7E9 21 00 00 00 C8"
        val valid = scan("7E8 06 46 20 80 00 00 00", "$ecm\n$tcm")
        assertEquals(listOf("0600","0620","0601","0621"), valid.second)
        assertTrue(valid.first.lines().any { "RAW=0064" in it && it.endsWith("ECU=7E8") })
        assertTrue(valid.first.lines().any { "RAW=0032" in it && it.endsWith("ECU=7E9") })
        assertFalse("PARTIAL" in valid.first)
        val partial = scan("7E9 06 46 20 80 00 00 00", ecm)
        assertEquals(listOf("0600","0620","0601"), partial.second)
        assertTrue("MID=01: N/A ECU=7E9" in partial.first)
        assertTrue(partial.first.endsWith("PARTIAL"))
        val anonymous = scan("462080000000", "460101240064000000C8")
        assertFalse("RAW=" in anonymous.first)
        assertTrue(anonymous.first.endsWith("PARTIAL"))
        val foreign = scan("7E8 06 46 20 80 00 00 00",
            ecm + "\n" + tcm.replace("7E9","7EA"))
        assertFalse("ECU=7EA" in foreign.first)
        assertTrue(foreign.first.endsWith("PARTIAL"))
    }

    @Test fun malformedPeerDoesNotStopIndependentMode06Continuation() = runBlocking {
        val commands = mutableListOf<String>()
        val engine = Obd2FeatureEngine(ObdCommandChannel { cmd,_ ->
            commands += cmd
            when (cmd) {
                "0600" -> "7E8 06 46 00 80 00 00 01\n7E9 06 46 00 80 00"
                "0620" -> "7E8 06 46 20 80 00 00 01\n7E9 06 46 20 40 00 00 00"
                "0640" -> "7E8 06 46 40 80 00 00 00"
                "0601","0621","0641" -> {
                    val mid = cmd.takeLast(2)
                    "7E8 10 0A 46 $mid 01 24 00 64\n7E8 21 00 00 00 C8"
                }
                else -> error("Unexpected $cmd")
            }
        }, physicalElmHeaders = true)
        val report = requireNotNull(engine.readMonitorTests())
        assertEquals(listOf("0600","0620","0640","0601","0621","0641"),commands)
        assertTrue(report.endsWith("PARTIAL"))
        assertEquals(3,report.lines().count { it.endsWith("ECU=7E8") })
        assertFalse("ECU=7E9" in report)
    }

    @Test fun mode06RejectsForeignOrRepeatedCommandEchoes() {
        val bitmap="460080000000"
        val data="460101240064000000C8"
        assertNotNull(ObdCanMonitorRecords.support("06 00\n$bitmap\n>",0))
        assertEquals(100,ObdCanMonitorRecords.results("06 01\n$data\n>",1)?.single()?.value)
        for(echo in listOf("0902","09 04","0906","090A","0100","0621")){
            assertNull(ObdCanMonitorRecords.support("$echo\n$bitmap",0))
            assertNull(ObdCanMonitorRecords.results("$echo\n$data",1))
            assertNull(ObdCanMonitorRecords.support("$echo\n7E8 $bitmap",0,"7E8"))
            assertNull(ObdCanMonitorRecords.results("$echo\n7E8 $data",1,"7E8"))
            assertNull(ObdCanMonitorRecords.addressedSupport("$echo\n7E8 $bitmap",0))
            assertNull(ObdCanMonitorRecords.addressedResults("$echo\n7E8 $data",1))
        }
        for(response in listOf("0601\n0601\n$data","$data\n0601\n$data")){
            assertNull(ObdCanMonitorRecords.results(response,1))
        }
        assertNull(ObdCanMonitorRecords.addressedResults("0601\n7E8 $data\n0601\n7E8 $data",1))
        assertEquals(100,ObdCanMonitorRecords.addressedResults("0601\n7E8 $data",1)?.get("7E8")?.single()?.value)
    }

    @Test fun mode06LiveAndOfflineShareClassicPduBound() {
        val row="0101240064000000C8"
        val largest="46"+row.repeat(454)
        val oversized="46"+row.repeat(455)
        assertEquals(454,ObdCanMonitorRecords.results(largest,1)?.size)
        assertEquals(454,ObdCanMonitorRecords.project("0601",largest,"PASSED").size)
        assertNull(ObdCanMonitorRecords.results(oversized,1))
        assertTrue(ObdCanMonitorRecords.project("0601",oversized,"PASSED").isEmpty())
    }

    @Test fun selectedProjectionRejectsConflictsButPreservesEvidenceIndices() {
        val a="2180240064000000C8"
        val b="2180240032000000C8"
        val c="2180FF0032000000C8"
        val repeated=ObdCanMonitorRecords.projectSelected("0621","46"+a+a,"PASSED")
        assertEquals(listOf(0,1),repeated.map { it.recordIndex })
        assertEquals(2,ObdCanMonitorRecords.projectSelected("0621","46"+a+c,"PASSED").size)
        assertTrue(ObdCanMonitorRecords.projectSelected("0621","46"+a+b,"PASSED").isEmpty())
        assertEquals(2,ObdCanMonitorRecords.project("0621","46"+a+b,"PASSED").size)
    }

    @Test fun currentMode06AcceptsAddressedApplicationPdusWithoutPci() = runBlocking {
        val bitmap = "460080000000"
        val data = "460101240064000000C8"
        val selected = ObdCanMonitorRecords.support("7E8 $bitmap",0,"7E8")
        assertEquals(setOf(1),selected?.mids)
        assertEquals(100,ObdCanMonitorRecords.results("7E8 $data",1,"7E8")?.single()?.value)
        val responses = ObdCanMonitorRecords.addressedResults(
            "7E8 $data\n7E9 10 0A 46 01 01 24 00 32\n7E9 21 00 00 00 C8",1)
        assertEquals(100,responses?.get("7E8")?.single()?.value)
        assertEquals(50,responses?.get("7E9")?.single()?.value)
        assertNull(ObdCanMonitorRecords.results("7E8 $data\n7E8 7F0622",1,"7E8"))
        assertNull(ObdCanMonitorRecords.results("7E8 $data\n7E9 $data",1,"7E8"))
        assertNull(ObdCanMonitorRecords.results("7E8 10 0A 46 01 01 24 00 64\n7E8 21 00 00 00 C8 FF",1,"7E8"))
        assertNull(ObdCanMonitorRecords.support("7E8 06 46 00 80 00 00 00\n7E8 $bitmap",0,"7E8"))
        val engine = Obd2FeatureEngine(ObdCommandChannel { cmd,_ ->
            when(cmd) {
                "0600" -> "7E8 $bitmap 7E9 06 46 00 80 00 00 00"
                "0601" -> "7E8 $data\n7E9 10 0A 46 01 01 24 00 32\n7E9 21 00 00 00 C8"
                else -> error("Unexpected $cmd")
            }
        },physicalElmHeaders=true)
        val report = requireNotNull(engine.readCanMonitorEvidence())
        assertTrue(report.complete)
        assertEquals(mapOf("7E8" to 100,"7E9" to 50),
            report.reads.single().recordsByResponder.mapValues { it.value.single().value })
    }

    @Test fun selectedMonitorMeasurementsShareSingleSourceConflictPolicy() {
        val first = "7E8 10 0A 46 01 01 24 00 64\n7E8 21 00 00 00 C8"
        val conflict = first.replace("00 64", "00 32")
        val alternateScale = first.replace("01 01 24", "01 01 FF")
        val lookup: (String, Int, String?) -> List<ObdCanMonitorRecords.Result>? = ObdCanMonitorRecords::results
        assertNull(lookup("$first\n$conflict", 1, "7E8"))
        assertEquals(1, lookup("$first\n$first", 1, "7E8")?.size)
        val both = lookup("$first\n$alternateScale", 1, "7E8")!!
        assertEquals(listOf(0x24, 0xFF), both.map { it.uasid })
        assertEquals(2, lookup("$first\n$conflict", 1, null)?.size)
        // The same constraint applies when a selected transport strips headers.
        val bare = "460101240064000000C8"
        val bareConflict = "460101240032000000C8"
        assertNull(lookup("$bare\n$bareConflict", 1, "7E8"))
        assertEquals(1, lookup("$bare\n$bare", 1, "7E8")?.size)
        assertEquals(2, lookup("$bare\n$bareConflict", 1, null)?.size)
    }

    @Test fun addressedMonitorMeasurementsRejectConflictingValuesForSameTest() {
        val first = "7E8 10 0A 46 01 01 24 00 64\n7E8 21 00 00 00 C8"
        val conflict = first.replace("00 64","00 32")
        assertNull(ObdCanMonitorRecords.addressedResults("$first\n$conflict",1)?.get("7E8"))
        assertEquals(1, ObdCanMonitorRecords.addressedResults("$first\n$first",1)?.get("7E8")?.size)
        assertNull(ObdCanMonitorRecords.addressedSupport("7E8 06 46 00 80 00 00 00\n460080000000",0))
    }

    @Test fun structuredEvidenceDistinguishesAnonymousBudgetAndAddressedResults() = runBlocking {
        var clock = 0L
        val engine = Obd2FeatureEngine(ObdCommandChannel { cmd, timeout ->
            clock += minOf(60L, timeout)
            when(cmd) {
                "0600" -> "4600C0000000"
                "0601" -> "460101240064000000C8"
                else -> error("Unexpected $cmd")
            }
        })
        val anonymous = requireNotNull(engine.readCanMonitorEvidence(100L,null) { clock })
        assertTrue(anonymous.supportComplete)
        assertFalse(anonymous.complete)
        assertEquals(setOf(1,2),anonymous.supportedMids)
        assertTrue(anonymous.supportedMidsByResponder.isEmpty())
        assertEquals(setOf(2),anonymous.unqueriedMids)
        assertTrue(anonymous.reads.first().anonymousRecords.isEmpty())
        assertEquals("460101240064000000C8",anonymous.reads.first().rawResponse)
        assertFalse(anonymous.reads.first().complete)
        assertTrue(anonymous.reads.first().recordsByResponder.isEmpty())
        assertFalse(anonymous.reads.last().queried)
        val addressed = Obd2FeatureEngine(ObdCommandChannel { cmd,_ ->
            when(cmd) {
                "0600" -> "7E8 06 46 00 80 00 00 00\n7E9 06 46 00 80 00 00 00"
                "0601" -> "7E8 10 0A 46 01 01 24 00 64\n7E8 21 00 00 00 C8"
                else -> error("Unexpected $cmd")
            }
        }, physicalElmHeaders=true)
        val report = requireNotNull(addressed.readCanMonitorEvidence())
        assertEquals(mapOf("7E8" to setOf(1),"7E9" to setOf(1)),report.supportedMidsByResponder)
        val read = report.reads.single()
        assertTrue(read.queried)
        assertFalse(read.complete)
        assertEquals(setOf("7E9"),read.unresolvedResponders)
        assertEquals(setOf("7E8"),read.recordsByResponder.keys)
        assertTrue(read.anonymousRecords.isEmpty())
        assertTrue(report.supportComplete)
        assertFalse(report.complete)
    }

    @Test fun requestBudgetKeepsVerifiedResultsWithoutQueryingRemainingMids() = runBlocking {
        var clock = 0L
        val commands = mutableListOf<Pair<String, Long>>()
        val engine = Obd2FeatureEngine(ObdCommandChannel { cmd, timeout ->
            commands += cmd to timeout
            clock += minOf(60L, timeout)
            when (cmd) {
                "0600" -> "4600C0000000"
                "0601" -> "460101240064000000C8"
                else -> error("Unexpected command $cmd")
            }
        })
        val report = requireNotNull(engine.readMonitorTests(100L) { clock })
        assertEquals(listOf("0600" to 100L, "0601" to 40L), commands)
        assertTrue(report.contains("MID=01: N/A"))
        assertFalse(report.contains("RAW=0064"))
        assertTrue(report.contains("UNQUERIED_MIDS=02"))
        assertTrue(report.endsWith("PARTIAL"))
    }

    @Test fun emptyBitmapIsDistinctFromUnavailableOrIncompleteDiscovery() = runBlocking {
        suspend fun scan(first: String): String? = Obd2FeatureEngine(ObdCommandChannel { cmd, _ ->
            if (cmd == "0600") first else "NO DATA"
        }).readMonitorTests(100L) { 0L }
        assertEquals("DISCOVERED_MIDS=0", scan("460000000000"))
        assertEquals("DISCOVERED_MIDS=0\nPARTIAL", scan("460000000001"))
        assertNull(scan("NO DATA"))
        assertNull(ObdCanMonitorRecords.support("46E000000001", 0xE0))
        assertNotNull(ObdCanMonitorRecords.support("46E000000000", 0xE0))
    }

    @Test fun addressedLateMonitorResponseRetainsRawButNoDecodedRecord() = runBlocking {
        var clock=0L
        val calls=mutableListOf<String>()
        val reply="7E8 10 0A 46 01 01 24 00 64\n7E8 21 00 00 00 C8"
        val engine=Obd2FeatureEngine(ObdCommandChannel { cmd,_ ->
            calls+=cmd
            if(cmd=="0600") "7E8 06 46 00 C0 00 00 00" else {
                clock=100L
                reply
            }
        },physicalElmHeaders=true)
        val report=requireNotNull(engine.readCanMonitorEvidence(100L,null){clock})
        assertEquals(listOf("0600","0601"),calls)
        assertEquals(setOf(2),report.unqueriedMids)
        assertEquals(reply,report.reads.first().rawResponse)
        assertTrue(report.reads.first().recordsByResponder.isEmpty())
        assertEquals(setOf("7E8"),report.reads.first().unresolvedResponders)
        assertFalse(report.complete)
    }

    @Test fun repeatedBitmapFromSelectedResponderIsNotOneCorrelatedPdu() {
        val pdu = "460080000000"
        val frame = "7E8 06 46 00 80 00 00 00"
        assertNull(ObdCanMonitorRecords.support("$pdu\n$pdu",0,"7E8"))
        assertNull(ObdCanMonitorRecords.support("$frame\n$frame",0,"7E8"))
        val other = "7E9 06 46 00 40 00 00 00"
        val addressed = requireNotNull(ObdCanMonitorRecords.addressedSupport("$frame\n$frame\n$other",0))
        assertTrue(addressed.containsKey("7E8"))
        assertNull(addressed["7E8"])
        assertEquals(setOf(2),addressed["7E9"]?.mids)
    }

    @Test fun anonymousMode06ContinuationRequiresOnePduPerPage() = runBlocking {
        suspend fun scan(first: String, continuation: String?): Pair<ObdCanMode06Report,List<String>> {
            val commands = mutableListOf<String>()
            val engine = Obd2FeatureEngine(ObdCommandChannel { cmd,_ ->
                commands += cmd
                when(cmd) {
                    "0600" -> first
                    "0620" -> requireNotNull(continuation)
                    "0601","0602" -> "46"+cmd.takeLast(2)+"01240064000000C8"
                    else -> error("Unexpected $cmd")
                }
            })
            return requireNotNull(engine.readCanMonitorEvidence(20_000L,null) { 0L }) to commands
        }
        val (mixed,firstCommands) = scan("460080000001\n460040000000",null)
        assertEquals(listOf("0600","0601","0602"),firstCommands)
        assertEquals(setOf(1,2),mixed.supportedMids)
        assertFalse(mixed.pages.single().complete)
        assertFalse(mixed.supportComplete)
        assertTrue(mixed.supportedMidsByResponder.isEmpty())

        val (later,laterCommands) = scan("460080000001","462080000000\n462040000000")
        assertEquals(listOf("0600","0620","0601"),laterCommands)
        assertEquals(setOf(1),later.supportedMids)
        assertFalse(later.pages.last().complete)
        assertEquals("462080000000\n462040000000",later.pages.last().rawResponse)
        assertFalse(later.supportComplete)

        val (terminal,terminalCommands) = scan("460080000000\n460040000000",null)
        assertEquals(listOf("0600","0601","0602"),terminalCommands)
        assertTrue(terminal.supportComplete)
        assertTrue(terminal.supportedMidsByResponder.isEmpty())
    }

    @Test fun finalMode06DeadlinePreservesAdmittedEvidenceWithoutCompletion() = runBlocking {
        for (addressed in listOf(false,true)) for (regressed in listOf(false,true)) {
            val requests = mutableListOf<String>()
            var samples = 0
            val engine = Obd2FeatureEngine(ObdCommandChannel { cmd, _ ->
                requests += cmd
                when (cmd) {
                    "0600" -> if (addressed) "7E8 06 46 00 80 00 00 00" else "460080000000"
                    "0601" -> if (addressed) "7E8 10 0A 46 01 01 24 00 64\n7E8 21 00 00 00 C8"
                        else "460101240064000000C8"
                    else -> error("Unexpected request $cmd")
                }
            }, physicalElmHeaders = addressed)
            val report = requireNotNull(engine.readCanMonitorEvidence(100L,null) {
                if (++samples >= 6) (if (regressed) -1L else 100L) else 0L
            })
            assertEquals(listOf("0600","0601"),requests)
            assertEquals(6,samples)
            assertTrue(report.supportComplete)
            assertTrue(report.reads.single().complete)
            assertTrue(report.campaignDeadlineExpired)
            assertFalse(report.complete)
            assertTrue(report.summary.orEmpty().contains("RAW=0064"))
            assertTrue(report.summary.orEmpty().endsWith("PARTIAL"))
        }
    }

    @Test fun budgetExhaustedDuringDiscoveryDoesNotStartAnotherPage() = runBlocking {
        var clock = 0L
        val commands = mutableListOf<String>()
        val engine = Obd2FeatureEngine(ObdCommandChannel { cmd, timeout ->
            commands += cmd
            clock += timeout
            "460080000001"
        })
        val report = requireNotNull(engine.readCanMonitorEvidence(25L,null) { clock })
        assertEquals(listOf("0600"), commands)
        assertFalse(report.supportComplete)
        assertTrue(report.supportedMids.isEmpty())
        assertEquals("460080000001",report.pages.single().rawResponse)
        assertFalse(report.pages.single().complete)
    }

}
