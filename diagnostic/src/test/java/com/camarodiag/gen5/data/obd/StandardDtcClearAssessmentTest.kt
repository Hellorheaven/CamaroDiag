package com.camarodiag.gen5.data.obd

import org.junit.Assert.assertEquals
import org.junit.Test

class StandardDtcClearAssessmentTest {
    private val code = listOf(ObdDtc("P0300", "confirmed"))

    @Test fun activeCodesRemainEvenWhenOtherModesAreMissing() {
        assertEquals(StandardDtcClearAssessment.Outcome.ACTIVE_CODES_REMAIN,
            StandardDtcClearAssessment.evaluate(PhysicalObdDtcSnapshot(code, null, null)))
        assertEquals(StandardDtcClearAssessment.Outcome.ACTIVE_CODES_REMAIN,
            StandardDtcClearAssessment.evaluate(PhysicalObdDtcSnapshot(emptyList(), code, emptyList())))
    }

    @Test fun permanentCodesAreSeparateFromActiveCodes() {
        assertEquals(StandardDtcClearAssessment.Outcome.PERMANENT_ONLY,
            StandardDtcClearAssessment.evaluate(PhysicalObdDtcSnapshot(emptyList(), emptyList(), code)))
    }

    @Test fun missingOrIncompleteResponsesNeverProveAnEmptyInventory() {
        val partial = ObdDtcModeRead(3, "", emptyMap(), setOf("7E9"), false)
        for (snapshot in listOf(
            PhysicalObdDtcSnapshot(null, null, null),
            PhysicalObdDtcSnapshot(emptyList(), null, emptyList()),
            PhysicalObdDtcSnapshot(emptyList(), emptyList(), emptyList(), listOf(partial))
        )) assertEquals(StandardDtcClearAssessment.Outcome.INCOMPLETE,
            StandardDtcClearAssessment.evaluate(snapshot))
        assertEquals(StandardDtcClearAssessment.Outcome.NO_CODES_REPORTED,
            StandardDtcClearAssessment.evaluate(PhysicalObdDtcSnapshot(emptyList(), emptyList(), emptyList())))
    }
}
