package com.camarodiag.gen5.knowledge

import org.junit.Assert.*
import org.junit.Test

class KnowledgeMonitorComparisonTest {
    private val measurement=KnowledgeMonitorMeasurement(1,2,3,"Monitor","Test",10.0,0.0,20.0,"unit","within")
    private fun context(vararg rows:KnowledgeMonitorMeasurement)=KnowledgeMonitorContext(rows.toList())
    private fun compare(before:KnowledgeMonitorMeasurement,after:KnowledgeMonitorMeasurement)=
        KnowledgeMonitorComparison.compare("7E8",context(before),context(after)).single()

    @Test fun comparesOnlyTheSameMonitorTestAndPreservesOriginalBounds(){
        val after=measurement.copy(value=12.0)
        val row=compare(measurement,after)
        assertEquals(KnowledgeMonitorComparison.Status.COMPARABLE,row.status)
        assertEquals(2.0,requireNotNull(row.delta),0.0)
        assertEquals(measurement,row.before)
        assertEquals(after,row.after)
        assertEquals("7E8",row.responder)
        assertEquals(KnowledgeMonitorComparison.Key(1,2,3),row.key)
    }

    @Test fun changedBoundsOrUnitsAreNotNumericImprovements(){
        for(after in listOf(measurement.copy(minimum=1.0),measurement.copy(maximum=30.0))){
            val row=compare(measurement,after)
            assertEquals(KnowledgeMonitorComparison.Status.LIMITS_CHANGED,row.status)
            assertNull(row.delta)
        }
        for(after in listOf(measurement.copy(unit="different"),measurement.copy(monitor="Other"),measurement.copy(test="Other"))){
            val row=compare(measurement,after)
            assertEquals(KnowledgeMonitorComparison.Status.DEFINITION_CHANGED,row.status)
            assertNull(row.delta)
        }
    }

    @Test fun differentIdentifiersAndMissingRowsDoNotBecomeZeroMeasurements(){
        for(after in listOf(measurement.copy(mid=4),measurement.copy(tid=4),measurement.copy(uasid=4))){
            val rows=KnowledgeMonitorComparison.compare("7E8",context(measurement),context(after))
            assertEquals(setOf(KnowledgeMonitorComparison.Status.REFERENCE_ONLY,
                KnowledgeMonitorComparison.Status.CURRENT_ONLY),rows.map{it.status}.toSet())
            assertTrue(rows.all{it.delta==null})
        }
        val missing=KnowledgeMonitorComparison.compare("7E8",context(measurement),context()).single()
        assertNull(missing.after)
        assertNull(missing.delta)
    }

    @Test fun rejectsAmbiguityAndInvalidMeasurements(){
        val duplicate=KnowledgeMonitorComparison.compare("7E8",context(measurement,measurement),context(measurement)).single()
        assertEquals(KnowledgeMonitorComparison.Status.INVALID_OR_AMBIGUOUS,duplicate.status)
        assertNull(duplicate.delta)
        for(after in listOf(measurement.copy(value=Double.NaN),measurement.copy(maximum=Double.POSITIVE_INFINITY),
            measurement.copy(minimum=30.0),measurement.copy(unit=""))){
            val row=compare(measurement,after)
            assertEquals(KnowledgeMonitorComparison.Status.INVALID_OR_AMBIGUOUS,row.status)
            assertNull(row.delta)
        }
    }
}
