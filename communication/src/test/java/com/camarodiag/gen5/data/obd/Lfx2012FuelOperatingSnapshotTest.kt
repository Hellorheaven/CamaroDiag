package com.camarodiag.gen5.data.obd

import org.junit.Assert.*
import org.junit.Test

class Lfx2012FuelOperatingSnapshotTest {
    @Test fun optionalContextNeverInventsZeroAndUsesExactRawWidth(){
        val vin="2G1FA1XX0C0000001"
        val supported=setOf(3,5,12)
        val survey=Lfx2012FuelReadOnly.Survey(Lfx2012FuelReadOnly.Source.J2534,supported,
            Lfx2012FuelReadOnly.PIDS.associateWith{null},verifiedVin=vin,verifiedResponder="7E8",
            contextRequested=true,contextResponses=mapOf(3 to "41030200",4 to null,5 to null,12 to "410C1AF8"),
            verifiedContextBytes=mapOf(3 to listOf(2,0),12 to listOf(0x1A,0xF8)))
        val snapshot=Lfx2012FuelReadOnly.inspectVerified(survey,vin,1)
        val byPid=snapshot.operatingContext.associateBy{it.pid}
        assertEquals(LfxFuelOperatingContext.Loop.CLOSED_FEEDBACK,byPid[3]?.fuelSystem1)
        assertEquals(LfxFuelOperatingContext.Loop.NOT_REPORTED,byPid[3]?.fuelSystem2)
        assertEquals(Lfx2012FuelReadOnly.Availability.UNSUPPORTED,byPid[4]?.availability)
        assertEquals(Lfx2012FuelReadOnly.Availability.NO_VALID_RESPONSE,byPid[5]?.availability)
        assertNull(byPid[5]?.value)
        assertEquals(1726.0,byPid[12]!!.value!!,0.0)
        assertFalse(snapshot.flexFuelCalibratedOrSensorVerified)
        assertThrows(IllegalArgumentException::class.java){
            survey.copy(verifiedContextBytes=mapOf(12 to listOf(1)))
        }
    }
}
