package com.camarodiag.gen5.ui

import com.camarodiag.gen5.data.obd.CalibrationBinaryComparer
import com.camarodiag.gen5.data.obd.CalibrationCohortComparer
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

    @Test fun cohortExportPreservesCandidateOrderAndRejectsDuplicateContent(){
        val a=FlexFuelArchiveStore.Entry(FlexFuelArchiveStore.Role.REFERENCE,"a".repeat(64),3)
        val b=FlexFuelArchiveStore.Entry(FlexFuelArchiveStore.Role.E85,"b".repeat(64),3)
        val c=FlexFuelArchiveStore.Entry(FlexFuelArchiveStore.Role.INTERMEDIATE,"c".repeat(64),3)
        val r=CalibrationCohortComparer.compare(byteArrayOf(0,0,0),listOf(byteArrayOf(1,1,0),byteArrayOf(1,0,0)))
        val compared=FlexFuelArchiveStore.ComparedCohort(a,listOf(b,c),r)
        val json=FlexFuelComparisonReceipt.encodeCohort(compared,123)
        val rows=json.getJSONArray("candidates")
        assertEquals(b.sha256,rows.getJSONObject(0).getString("sha256"))
        assertEquals(2,rows.getJSONObject(0).getInt("changedBytes"))
        assertEquals(c.sha256,rows.getJSONObject(1).getString("sha256"))
        assertEquals(1,rows.getJSONObject(1).getInt("changedBytes"))
        assertFalse(json.getBoolean("tableDefinitionsVerified"))
        assertThrows(IllegalArgumentException::class.java){
            FlexFuelComparisonReceipt.encodeCohort(compared.copy(candidates=listOf(b,b)),123)
        }
    }

    @Test fun failedArchiveOperationRefreshesInventoryInsteadOfReusingOldSelection(){
        val source=java.io.File("src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt").readText()
            .substringAfter("private fun runFlexFuelArchive(").substringBefore("internal fun refreshFlexFuelArchive(")
        val failure=source.substringAfter("A failed operation may have exposed")
        assertTrue(failure.contains("flexFuelArchiveStore.list(token.scope)"))
        assertTrue(failure.contains("flexFuelArchiveStore.selected(token.scope,::guard)"))
        assertTrue(failure.contains("workingSelection=refreshed?.second"))
        assertFalse(failure.contains("workingSelection = previous?.workingSelection"))
        assertTrue(failure.contains("archiveContextCurrent(token)"))
    }
}
