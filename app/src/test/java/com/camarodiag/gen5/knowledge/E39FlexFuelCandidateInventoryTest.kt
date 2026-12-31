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

    @Test fun sevenEditorLabelsRemainDistinctFromDiagnosticIdentifiersAndFileOffsets() {
        assertEquals(listOf(201, 20220, 330, 3145, 3146, 3147, 3148),
            E39FlexFuelCandidateInventory.hptLfx2012FlexFuelEditorParameters.map { it.ecmNumber })
        assertEquals(7, E39FlexFuelCandidateInventory.experimentalHptBinPairs.size)
        assertTrue(E39FlexFuelCandidateInventory.experimentalHptBinPairs.all {
            !it.diagnosticWriteIdentifierKnown && !it.permitsEcuWrite
        })
        assertEquals(listOf(3132, 3133), E39FlexFuelCandidateInventory.hptEditorParametersAbsentFromStudiedLfx)
    }

    @Test fun eachEditorParameterMapsToExactlyOneExperimentalFieldLabel() {
        val pairs = E39FlexFuelCandidateInventory.experimentalHptBinPairs.associate {
            it.editorNumber to it.candidateKey
        }
        assertEquals(mapOf(
            201 to "activation",
            20220 to "sensor",
            330 to "diagnostic",
            3145 to "frequency",
            3146 to "composition-threshold",
            3147 to "delay-volume",
            3148 to "transition-volume"
        ), pairs)
        assertEquals(7, pairs.values.distinct().size)
        assertTrue(E39FlexFuelCandidateInventory.experimentalHptBinPairs
            .single { it.editorNumber == 3147 }.newValueReported.contains("threshold also +1 raw count"))
    }

    @Test fun documentedGmlanWriteServiceIsNotMistakenForUdsAndHasNoInventedFlexFuelDid() {
        val evidence = E39FlexFuelCandidateInventory.gmlanWriteEvidence
        assertEquals(0x3B, evidence.service)
        assertEquals(0x7B, evidence.positiveReply)
        assertEquals(1, evidence.diagnosticIdentifierBytes)
        assertTrue(evidence.requiresEcuCtsDefinition)
        assertNull(evidence.verifiedFlexFuelDid)
        assertFalse(evidence.physicalServiceSupportVerified)
        assertFalse(evidence.permitsEcuWrite)
        assertFalse(E39FlexFuelCandidateInventory.bootProgrammingEvidence.targetUtilityResolved)
        assertFalse(E39FlexFuelCandidateInventory.bootProgrammingEvidence.ecuProgrammingVerified)
    }

    @Test fun writeMethodEvidenceOnlyDescribesFileRegionsAndNeverBecomesExecutable() {
        val evidence = requireNotNull(E39FlexFuelCandidateInventory.writeMethodEvidence(2012, "LFX", 12648907L))
        assertEquals(setOf(330), evidence.candidateEditorIdsByRegion[
            E39FlexFuelCandidateInventory.CalibrationFileRegion.ENGINE_DIAGNOSTICS])
        assertEquals(setOf(201, 20220, 3145, 3146, 3147, 3148), evidence.candidateEditorIdsByRegion[
            E39FlexFuelCandidateInventory.CalibrationFileRegion.ENGINE])
        assertTrue(evidence.documentedExternalObdCalibrationAreaMethod)
        assertEquals(true, evidence.targetOsMatchesReference)
        assertFalse(evidence.singleParameterObdWriteVerified)
        assertFalse(evidence.targetOsProgrammingTransportVerified)
        assertFalse(evidence.checksumAndRecoveryVerified)
        assertFalse(evidence.physicalEcuWriteEnabled)
        assertFalse(evidence.isExecutableObdWritePlan)
        assertNull(E39FlexFuelCandidateInventory.writeMethodEvidence(2012, "LLT", 12648907L))
        assertNull(E39FlexFuelCandidateInventory.writeMethodEvidence(2013, "LFX", 12648907L))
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
