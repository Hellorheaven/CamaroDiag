package com.camarodiag.gen5.knowledge

import com.camarodiag.gen5.data.obd.VatStringTableReview
import com.camarodiag.gen5.data.obd.VatObjectGraphReview
import org.junit.Assert.*
import org.junit.Test

class VatSourceChatEvidenceTest {
    private fun report()=VatStringTableReview.Report(2,3,100,
        VatStringTableReview.Topic.entries.associateWith {
            if(it==VatStringTableReview.Topic.ODOMETER) VatStringTableReview.Count(1,1)
            else VatStringTableReview.Count(0,0)
        })
    @Test fun detachesOnlyAggregateEvidence() {
        val original=report()
        val evidence=KnowledgeAssetChatEvidence.vatSource(original)
        assertTrue(evidence.sourceIds.isEmpty())
        assertEquals(original,evidence.report)
        assertFalse(evidence.report.permitsProgramming)
    }
    @Test fun claimedArchiveEditionStaysOnScreenAndOutsideLocalAiEvidence() {
        val original = report().copy(declaredEdition = "GM Global v2026.06.06",
            sourceVatSha256 = "a".repeat(64), sourceVatBytes = 1024L)
        val evidence = KnowledgeAssetChatEvidence.vatSource(original)
        assertEquals("GM Global v2026.06.06", original.declaredEdition)
        assertNull(evidence.report.declaredEdition)
        assertNull(evidence.report.sourceVatSha256)
        assertNull(evidence.report.sourceVatBytes)
        assertTrue(evidence.sourceIds.isEmpty())
        assertFalse(evidence.report.permitsProgramming)
    }

    @Test fun exactVehicleDirectoryPositionsStayOutsideAiEvidence() {
        val positions = com.camarodiag.gen5.data.obd.VatVehicleDirectoryReview.LocalPositions(
            listOf(com.camarodiag.gen5.data.obd.VatVehicleDirectoryReview.VehiclePosition(
                1044, 1400, emptyList())), false)
        val directory = com.camarodiag.gen5.data.obd.VatVehicleDirectoryReview.Report(
            1, 1, 1, 1, listOf(com.camarodiag.gen5.data.obd.VatVehicleDirectoryReview.Options(
                com.camarodiag.gen5.data.obd.VatVehicleDirectoryReview.Market.GLOBAL,
                0, 0, emptySet(), 0, false, false)), positions)
        val original = report().copy(directory=directory)
        val projected = requireNotNull(KnowledgeAssetChatEvidence.vatSource(original).report.directory)
        assertEquals(directory.camaro2012, projected.camaro2012)
        assertNull(projected.localPositions)
        assertEquals(positions, original.directory?.localPositions)
    }

    @Test fun exactFamilyAndSelectionPathsRemainLocal() {
        val reference = com.camarodiag.gen5.data.obd.VatNavigationReview.SourceReference(100,156,200)
        val families = VatObjectGraphReview.LocalFamilyEvidence(listOf(
            VatObjectGraphReview.FamilySource(VatObjectGraphReview.EcmFamily.E39,reference,220,240,260)),false)
        val selections = VatObjectGraphReview.LocalSelectionEvidence(listOf(
            VatObjectGraphReview.SelectionSource(VatObjectGraphReview.SelectionKind.ZETA_E39,
                280,300,listOf(320),listOf(reference))),false)
        val graph = VatObjectGraphReview.Report(2,7,2,2,0,0,0,0,1,
            VatObjectGraphReview.topicKeys.associateWith { VatObjectGraphReview.ModuleCount(0,0) },0,0,0,
            localSelectionEvidence=selections,localFamilyEvidence=families)
        val projected = requireNotNull(KnowledgeAssetChatEvidence.vatSource(report().copy(graph=graph)).report.graph)
        assertNull(projected.localSelectionEvidence)
        assertNull(projected.localFamilyEvidence)
        assertEquals(families,graph.localFamilyEvidence)
        assertEquals(selections,graph.localSelectionEvidence)
        assertFalse(projected.permitsProgramming)
    }

    @Test fun rejectsImpossibleCounts() {
        val original=report()
        val invalid=listOf(original.copy(records=1), original.copy(tableBytes=1),
            original.copy(topics=emptyMap()),
            original.copy(topics=original.topics.mapValues{VatStringTableReview.Count(2,2)}))
        invalid.forEach {
            try { KnowledgeAssetChatEvidence.vatSource(it); fail("Invalid aggregate accepted") }
            catch (_: IllegalArgumentException) { }
        }
    }

    @Test fun navigationCoverageMustBeConsistentBeforeDocumentaryChat() {
        val g=com.camarodiag.gen5.data.obd.VatObjectGraphReview.Report(
            2,7,2,2,0,0,0,0,1,
            com.camarodiag.gen5.data.obd.VatObjectGraphReview.topicKeys.associateWith {
                com.camarodiag.gen5.data.obd.VatObjectGraphReview.ModuleCount(0,0)
            },0,0,0)
        val directory=com.camarodiag.gen5.data.obd.VatVehicleDirectoryReview.Report(1,0,1,1,emptyList())
        val nav=com.camarodiag.gen5.data.obd.VatNavigationReview.Report(1,2,1,2,1,1,0,0,1,1)
        val source=report().copy(graph=g,directory=directory,navigation=nav)
        assertEquals(nav,KnowledgeAssetChatEvidence.vatSource(source).report.navigation)
        listOf(nav.copy(distinctGraphReferences=3),nav.copy(indexedStates=2),
            nav.copy(indexedStates=0),nav.copy(distinctGraphReferences=0)).forEach {
            try { KnowledgeAssetChatEvidence.vatSource(source.copy(navigation=it)); fail("Invalid navigation coverage accepted") }
            catch (_: IllegalArgumentException) {}
        }
    }

    @Test fun localAiExplainsExactSourceAliasesWithoutClaimingLiveMileage() {
        val ui=java.io.File("src/main/java/com/camarodiag/gen5/knowledge/KnowledgeChatPanel.kt")
            .readText()
        assertTrue(ui.contains("a.odometerAliases?.let { alias ->"))
        assertTrue(ui.contains("alias.uniqueDefinitionPositions"))
        assertTrue(ui.contains("alias.sharedBcmIpc"))
        assertTrue(ui.contains("alias.sharedBcmEcm"))
        assertTrue(ui.contains("alias.sharedIpcEcm"))
        assertTrue(ui.contains("alias.sharedAllThree"))
        assertTrue(ui.contains("Une jointure n’est pas une mesure ECU."))
        assertFalse(ui.contains("writeOdometer("))
    }

    @Test fun odometerDefinitionOverlapCannotBeForgedIntoIndependentMeasurements() {
        val zeroRows=com.camarodiag.gen5.data.obd.VatObjectGraphReview.DefinitionTopic.entries
            .associateWith { com.camarodiag.gen5.data.obd.VatObjectGraphReview.DefinitionCount(0,0,0) }
        val valid=VatObjectGraphReview.DefinitionAudit(zeroRows,
            VatObjectGraphReview.OdometerAliasAudit(0,0,0,0,0))
        val graph=VatObjectGraphReview.Report(2,7,2,2,0,0,0,0,1,
            VatObjectGraphReview.topicKeys.associateWith { VatObjectGraphReview.ModuleCount(0,0) },0,0,0,
            definitionAudit=valid)
        assertFalse(requireNotNull(KnowledgeAssetChatEvidence.vatSource(
            report().copy(graph=graph)).report.graph).vehicleApplicabilityVerified)
        val fraudulent=graph.copy(definitionAudit=valid.copy(
            odometerAliases=VatObjectGraphReview.OdometerAliasAudit(1,1,1,1,1)))
        try {
            KnowledgeAssetChatEvidence.vatSource(report().copy(graph=fraudulent))
            fail("Forged multi-module odometer alias counts accepted")
        } catch (_: IllegalArgumentException) {
            // A document label is never a measured odometer reading.
        }
    }

    @Test fun odometerOverlapExplanationExistsInBothLanguagesAndRemainsOffline() {
        val ui=java.io.File("src/main/java/com/camarodiag/gen5/knowledge/VatSourceReviewPanel.kt").readText()
        assertTrue(ui.contains("R.string.vat_odometer_alias_summary"))
        assertTrue(ui.contains("aliases.sharedBcmIpc"))
        assertTrue(ui.contains("R.string.vat_ecm_odometer_freeze_only"))
        assertTrue(ui.contains("R.string.vat_flexfuel_reset_control_warning"))
        for (locale in listOf("values","values-fr")) {
            val xml=java.io.File("src/main/res/$locale/vat_review_strings.xml").readText()
            for (name in listOf("vat_odometer_alias_summary",
                "vat_ecm_odometer_freeze_only","vat_flexfuel_reset_control_warning")) {
                assertTrue("$locale missing $name",xml.contains("name=\"$name\""))
            }
        }
        assertFalse(ui.contains("sendRawCanFrame("))
        assertFalse(ui.contains("sendAtCommand("))
    }

    @Test fun graphCountsCannotInventSelectionLinksOrTooManyModuleRows() {
        val original=report()
        val g=com.camarodiag.gen5.data.obd.VatObjectGraphReview.Report(
            2,7,2,2,0,0,0,0,1,
            com.camarodiag.gen5.data.obd.VatObjectGraphReview.topicKeys.associateWith {
                com.camarodiag.gen5.data.obd.VatObjectGraphReview.ModuleCount(0,0)
            },0,0,0)
        assertEquals(g,KnowledgeAssetChatEvidence.vatSource(original.copy(graph=g)).report.graph)
        listOf(g.copy(lfxT43Links=1),g.copy(moduleRows=3),g.copy(typedArrayMismatches=3)).forEach {
            try { KnowledgeAssetChatEvidence.vatSource(original.copy(graph=it)); fail("Invalid graph accepted") }
            catch (_: IllegalArgumentException) {}
        }
    }
}
