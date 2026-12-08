package com.camarodiag.gen5.data.obd

import org.junit.Assert.*
import org.junit.Test

class ObdJ1979StatusTest {
    @Test fun laterDoserAndBatteryCalculationStatesPreserveRawCodes() {
        for(raw in 0..255){
            val expected=when(raw){0->"OFF";254->"ERROR_NOT_DOSING";255->"UNAVAILABLE";else->"MANUFACTURER_SPECIFIC"}
            for(mask in 0..255){
                val state=ObdJ1979Status.decodeData(0xD7,listOf(mask,0,raw,0,0))
                if(mask>7)assertNull(state)
                else if(mask and 2==0)assertTrue(state!!.isEmpty())
                else {
                    assertEquals(expected,state!!.single().code)
                    assertEquals(raw,state.single().rawEncoded)
                }
            }
            val battery=ObdJ1979Status.decodeData(0xD8,listOf(raw))!!.single()
            assertEquals(when(raw){0->"NOT_READY";1->"READY";else->"UNKNOWN"},battery.code)
            assertEquals(raw,battery.rawEncoded)
        }
        assertNull(ObdJ1979Status.decodeData(0xD7,listOf(2,0,0,0)))
        assertNull(ObdJ1979Status.decodeData(0xD8,listOf(0,0)))
    }

    @Test fun absDisableSwitchReportsOnlySupportedState() {
        assertEquals(4,ObdJ1979Status.width(0xA9))
        for (a in 0..255) for (b in 0..255) {
            val states=ObdJ1979Status.decodeData(0xA9,listOf(a,b,0xFF,0xA5))!!
            assertEquals(if(a and 1==0) emptyList() else listOf(if(b and 1==0) "NO" else "YES"),states.map{it.code})
        }
        for(n in listOf(0,1,2,3,5))assertNull(ObdJ1979Status.decodeData(0xA9,List(n){0}))
    }

    @Test fun auxiliaryInputsRespectIndividualSupportBits() {
        assertEquals(2,ObdJ1979Status.width(0x65))
        val names = listOf("aux-power-take-off","automatic-transmission-gear-state",
            "manual-transmission-gear-state","glow-plug-lamp")
        val off = listOf("INACTIVE","PARK_OR_NEUTRAL","NEUTRAL","OFF")
        val on = listOf("ACTIVE","IN_GEAR","IN_GEAR","ON")
        for (mask in 0..15) for (bits in 0..15) {
            val fields = ObdJ1979Status.decodeData(0x65,listOf(mask,bits))!!
            val supported = (0..3).filter { mask and (1 shl it) != 0 }
            assertEquals(supported.map { names[it] },fields.map { it.name })
            assertEquals(supported.map { if(bits and (1 shl it) != 0) on[it] else off[it] },
                fields.map { it.code })
        }
        assertNull(ObdJ1979Status.decodeData(0x65,listOf(0x10,0)))
        assertNull(ObdJ1979Status.decodeData(0x65,listOf(1,0x10)))
        assertNull(ObdJ1979Status.decodeData(0x65,listOf(1)))
    }

    @Test fun historicalEmissionRequirementPreservesReservedCodes() {
        val known=mapOf(14 to "EURO_IV_B1",15 to "EURO_V_B2",16 to "EURO_EEV_C")
        for(raw in 0..255) {
            val state=ObdJ1979Status.decodeData(0x5F,listOf(raw))!!.single()
            assertEquals("declared-emission-requirement",state.name)
            assertEquals(raw,state.rawEncoded)
            assertEquals(known[raw] ?: "UNKNOWN",state.code)
        }
        assertNull(ObdJ1979Status.decodeData(0x5F,emptyList()))
        assertNull(ObdJ1979Status.decodeData(0x5F,listOf(14,15)))
        assertNull(ObdJ1979Status.decodeResponse(listOf(1,0x5F),listOf(0x41,0x1C,14)))
        val request=requireNotNull(SafeObdRequestPolicy.parse("015F"))
        assertTrue(SafeObdRequestPolicy.hasPositiveResponse(request,"415F0E"))
        assertFalse(SafeObdRequestPolicy.hasPositiveResponse(request,"415F0E00"))
    }

    @Test fun fuelStateRetainsUnknownEncoding() {
        val values = ObdJ1979Status.decodeData(3,listOf(2,3))!!
        assertEquals(listOf("CLOSED_FEEDBACK","UNKNOWN"),values.map { it.code })
        assertEquals(listOf(2,3),values.map { it.rawEncoded })
        assertEquals("DIESEL",ObdJ1979Status.decodeData(0x51,listOf(4))!!.single().code)
    }

    @Test fun mixedRecordDoesNotInventAnUnsupportedStatus() {
        val response = listOf(0x41,0x70,4,0,0,0,0,0,0,0,0,14)
        val values = ObdJ1979Status.decodeResponse(listOf(1,0x70),response)!!
        assertEquals(1,values.size)
        assertEquals("boost-control-a",values.single().name)
        assertEquals("CLOSED_LOOP",values.single().code)
        assertNull(ObdJ1979Status.decodeResponse(listOf(1,0x71),response))
        assertNull(ObdJ1979Status.decodeResponse(listOf(1,0x70),response.dropLast(1)+0xFE))
    }

    @Test fun regenerationAndInducementAreSeparateStates() {
        val states = ObdJ1979Status.decodeData(0x8B,listOf(7,7,0,0,0,0,0))!!
        assertEquals(listOf("ACTIVE","ACTIVE","ACTIVE"),states.map { it.code })
        assertTrue(ObdJ1979Status.decodeData(0x8B,listOf(0,15,0,0,0,0,0))!!.isEmpty())
        val nox = ObdJ1979Status.decodeData(0x94,listOf(1,0x73)+List(10){0})!!
        assertEquals(listOf("ACTIVE","ENABLED","ACTIVE","UNSUPPORTED"),nox.map { it.code })
    }

    @Test fun oxygenBanksAreNotInterchangeable() {
        assertEquals("oxygen-bank-2-sensor-1",ObdJ1979Status.decodeData(0x13,listOf(16))!!
            .single { it.code=="PRESENT" }.name)
        assertEquals("oxygen-bank-3-sensor-1",ObdJ1979Status.decodeData(0x1D,listOf(16))!!
            .single { it.code=="PRESENT" }.name)
        assertNull(ObdJ1979Status.decodeData(0x1E,listOf(2)))
        assertNull(ObdJ1979Status.decodeData(0x51,listOf(256)))
    }
}
