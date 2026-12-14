package com.camarodiag.gen5.ui

import com.camarodiag.gen5.data.obd.CalibrationBinaryComparer
import org.junit.Assert.*
import org.junit.Test

class FlexFuelComparisonReceiptTest {
    @Test fun reportContainsOffsetsAndSizeChangesWithoutClaimingActivation() {
        val a=FlexFuelArchiveStore.Entry(FlexFuelArchiveStore.Role.REFERENCE,"a".repeat(64),4)
        val b=FlexFuelArchiveStore.Entry(FlexFuelArchiveStore.Role.E85,"b".repeat(64),5)
        val r=CalibrationBinaryComparer.compare(byteArrayOf(1,2,3,4),byteArrayOf(1,9,3,8,7))
        val compared=FlexFuelArchiveStore.Compared(a,b,r)
        val json=FlexFuelComparisonReceipt.encode(compared,123)
        assertEquals(2L,json.getLong("changedBytes"))
        assertEquals(1L,json.getLong("appendedBytes"))
        assertEquals(2,json.getJSONArray("changedRanges").length())
        assertFalse(json.getBoolean("activationVerified"))
        assertFalse(json.getBoolean("programmingAuthorized"))
        assertFalse(json.has("vin"))
        assertFalse(json.has("sourcePath"))
        assertThrows(IllegalArgumentException::class.java){
            FlexFuelComparisonReceipt.encode(compared.copy(result=r.copy(changedBytes=0)),123)
        }
    }
}
