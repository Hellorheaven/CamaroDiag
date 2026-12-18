package com.camarodiag.gen5.knowledge

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class E39FlexFuelCandidateInventoryTest {
    @Test fun sevenAlreadyObservedFieldsSpanExactlyFifteenDistinctFilePositions() {
        val fields=E39FlexFuelCandidateInventory.fields
        assertEquals(7,fields.size)
        val counts=E39FlexFuelCandidateInventory.referenceLoadCounts
        assertEquals(fields.map { it.fileStart }.toSet(),counts.keys)
        assertEquals(24,counts.values.sum())
        assertEquals(7,fields.map{it.key}.distinct().size)
        val positions=fields.flatMap{it.bytePositions}
        assertEquals(15,positions.size)
        assertEquals(15,positions.distinct().size)
        assertEquals(setOf(0x48328,0x48329,0x29B3E,
            0x4831E,0x4831F,0x4831C,0x4831D,
            0x48310,0x48311,0x48312,0x48313,0x48314,0x48315,0x48316,0x48317),
            positions.toSet())
        assertTrue(fields.all{ !it.relationshipToGds2Validated &&
            !it.relationshipToTuningLabelValidated })
        val original=File("src/main/java/com/camarodiag/gen5/knowledge/E39FlexFuelBinaryEvidence.kt")
            .readText()
        for (start in listOf("0x48328","0x48329","0x29B3E",
            "0x4831E","0x4831C","0x48310","0x48314"))
            assertTrue(original.contains(start))
    }

    @Test fun referenceOsScopeDoesNotPretendPhysicalActivation() {
        assertNull(E39FlexFuelCandidateInventory.scope(2013,"LFX",null))
        assertNull(E39FlexFuelCandidateInventory.scope(2012,"LS3",null))
        val unknown=requireNotNull(E39FlexFuelCandidateInventory.scope(2012,"LFX",null))
        assertNull(unknown.physicalOsIdMatched)
        assertFalse(unknown.namesToBytesCorroborated)
        assertFalse(unknown.checksumAndRecoveryVerified)
        assertFalse(unknown.ecuProgrammingAuthorized)
        val match=requireNotNull(E39FlexFuelCandidateInventory.scope(
            2012,"LFX",E39FlexFuelBinaryEvidence.OS))
        assertEquals(true,match.physicalOsIdMatched)
        assertFalse(match.namesToBytesCorroborated)
        val mismatch=requireNotNull(E39FlexFuelCandidateInventory.scope(2012,"LFX",12644447L))
        assertEquals(false,mismatch.physicalOsIdMatched)
        assertFalse(mismatch.ecuProgrammingAuthorized)
    }

    @Test fun gds2DiagnosticAndTuningLabelsAreDistinctFromTheCandidateByteWindows() {
        assertEquals(listOf("B0178","B0184","B0185","B0186"),
            E39FlexFuelCandidateInventory.tuningParameterLabels)
        assertEquals(4,E39FlexFuelCandidateInventory.gds2DiagnosticLabels.size)
        assertTrue(E39FlexFuelCandidateInventory.gds2DiagnosticLabels.contains(
            "Fuel Composition Reset"))
        val source=File("src/main/java/com/camarodiag/gen5/knowledge/E39FlexFuelCandidateInventoryPanel.kt")
            .readText()
        assertTrue(source.contains("E39FlexFuelCandidateInventory.scope("))
        assertTrue(source.contains("R.string.flexfuel_candidate_evidence_warning"))
        assertTrue(source.contains("scope.physicalOsIdMatched"))
        assertFalse(source.contains("writeEcu("))
        assertFalse(source.contains("flash("))
        for(locale in listOf("values","values-fr")) {
            val xml=File("src/main/res/$locale/flexfuel_candidate_research_strings.xml").readText()
            assertTrue(xml.contains("name=\"flexfuel_candidate_os_differs\""))
            assertTrue(xml.contains("name=\"flexfuel_candidate_offsets_not_acts\""))
        }
        val host=File("src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt")
            .readText()
        assertTrue(host.contains("E39FlexFuelCandidateInventoryPanel("))
        assertTrue(host.contains("observedOsId = state.gmlanIdentity"))
        assertTrue(host.contains("physicalMatch && !state.gmlanIdentityFailed && it.vin == selected"))
        assertTrue(source.contains("referenceLoadCounts.getValue(field.fileStart)"))
    }
}
