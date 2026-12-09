package com.camarodiag.gen5.ui

import com.camarodiag.gen5.data.obd.ObdGmDpfServicePreflight
import org.junit.Assert.*
import org.junit.Test

class ObdGmDpfWorksheetTest {
    private val fields=mapOf(
        "before_vin" to "1g1fa1rxxr0123456", "before_ecu" to "ECU-A",
        "before_calibration" to "CAL-A", "before_captured_at" to "2026-12-09T10:00:00Z",
        "before_count" to "5", "after_vin" to "1G1FA1RXXR0123456",
        "after_ecu" to "ECU-A", "after_calibration" to "CAL-A",
        "after_captured_at" to "2026-12-09T11:00:00Z", "after_count" to "6"
    )
    private fun evaluate(input:Map<String,String>)=
        ObdGmDpfServicePreflight.assessCompletion(
            ObdGmDpfServicePreflight.CompletionEvidence(
                gmDpfCompletionSample(input,"before"),
                gmDpfCompletionSample(input,"after"),true,true,true,
                java.time.Instant.parse("2026-12-09T10:50:00Z").toEpochMilli(),
                java.time.Instant.parse("2026-12-09T10:55:00Z").toEpochMilli(),
                java.time.Instant.parse("2026-12-09T10:51:00Z").toEpochMilli(),
                java.time.Instant.parse("2026-12-09T10:52:30Z").toEpochMilli()
            )
        )
    @Test fun explicitSamplesCompareWithoutPhysicalAuthorization(){
        val result=evaluate(fields)
        assertEquals("INCREASED_BY_ONE",result.counterState)
        assertTrue(result.documentaryChecksSatisfied)
        assertFalse(result.physicalCompletionVerified)
        assertFalse(result.mode08BindingVerified)
    }
    @Test fun noSyntheticTimestampCounterOrIdentity(){
        assertNull(gmDpfCompletionSample(fields-"after_captured_at","after"))
        assertNull(gmDpfCompletionSample(fields+("after_captured_at" to "invalid"),"after"))
        assertNull(gmDpfCompletionSample(fields+("after_count" to "6.5"),"after"))
        assertNull(gmDpfCompletionSample(fields+("after_count" to "9223372036854775808"),"after"))
        assertFalse(evaluate(fields-"after_ecu").documentaryChecksSatisfied)
        assertFalse(evaluate(fields+("after_count" to "-1")).documentaryChecksSatisfied)
        assertEquals("SCOPE_MISMATCH",evaluate(fields+("after_calibration" to "CAL-B")).counterState)
        assertEquals("ORDER_UNVERIFIED",evaluate(fields+("after_captured_at" to "2026-12-09T09:00:00Z")).counterState)
    }
}
