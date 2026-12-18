package com.camarodiag.gen5.data.obd

import org.junit.Assert.*
import org.junit.Test

class Lfx2012OperatingSystemReferencesTest {
    @Test fun explicitReleaseNotesRetainBothLabelsWhenTheyDisagree(){
        val e39=Lfx2012OperatingSystemReferences.lookup(12648907L)
        assertEquals(listOf("E39"),e39.candidates)
        assertEquals(2,e39.references.size)
        assertFalse(e39.hardwareConfirmed)
        assertFalse(e39.vehicleApplicabilityConfirmed)
        assertFalse(e39.calibrationCompatible)
        assertEquals(listOf("E39A"),Lfx2012OperatingSystemReferences.lookup(12650249L).candidates)
        for(os in listOf(12655860L,12654753L)){
            val conflict=Lfx2012OperatingSystemReferences.lookup(os)
            assertTrue(conflict.ambiguous)
            assertEquals(listOf("E39","E39A"),conflict.candidates)
        }
    }
    @Test fun serviceNumberOrNearbyIdentifierNeverMatchesByApproximation(){
        for(os in listOf(0L,0xFFFFFFFFL,12651994L,12648906L,12648908L)){
            val result=Lfx2012OperatingSystemReferences.lookup(os)
            assertTrue(result.references.isEmpty())
            assertFalse(result.hardwareConfirmed)
        }
    }
}
