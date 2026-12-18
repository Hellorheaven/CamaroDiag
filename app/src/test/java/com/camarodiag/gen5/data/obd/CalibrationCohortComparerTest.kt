package com.camarodiag.gen5.data.obd

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CancellationException

class CalibrationCohortComparerTest {
    @Test fun distinguishesUnanimousConflictingPartialAndUnchangedPositions(){
        val baseline=byteArrayOf(0,0,0,0,0)
        val a=byteArrayOf(1,2,3,0,0)
        val b=byteArrayOf(1,4,0,0,5)
        val r=CalibrationCohortComparer.compare(baseline,listOf(a,b))
        assertEquals(listOf(1,2,2),r.changedByExactly)
        assertEquals(listOf(3,3),r.candidateChangedBytes)
        assertEquals(1,r.unanimousChangedBytes)
        assertEquals(1,r.conflictingChangedBytes)
        assertEquals(2,r.partialChangedBytes)
        assertFalse(r.compatibilityConfirmed)
        assertArrayEquals(byteArrayOf(0,0,0,0,0),baseline)
    }
    @Test fun threeAlternativesRetainExactSupportHistogram(){
        val r=CalibrationCohortComparer.compare(ByteArray(4),listOf(
            byteArrayOf(1,1,1,0),byteArrayOf(1,2,0,0),byteArrayOf(1,0,0,0)))
        assertEquals(listOf(1,1,1,1),r.changedByExactly)
        assertEquals(1,r.unanimousChangedBytes)
        assertEquals(0,r.conflictingChangedBytes)
        assertEquals(listOf(3,2,1),r.candidateChangedBytes)
    }
    @Test fun rejectsDuplicateFilesUnequalLengthsAndImpossibleSummaries(){
        val reference=byteArrayOf(0,0)
        val a=byteArrayOf(1,0);val b=byteArrayOf(0,1)
        for(candidates in listOf(listOf(a,a.copyOf()),listOf(a,reference.copyOf()),listOf(a,byteArrayOf(1)))){
            assertThrows(IllegalArgumentException::class.java){CalibrationCohortComparer.compare(reference,candidates)}
        }
        val r=CalibrationCohortComparer.compare(reference,listOf(a,b))
        assertThrows(IllegalArgumentException::class.java){
            CalibrationCohortComparer.validate(r.copy(candidateChangedBytes=listOf(2,2)))
        }
        assertThrows(CancellationException::class.java){
            CalibrationCohortComparer.compare(reference,listOf(a,b)){throw CancellationException("fixture")}
        }
    }
}
