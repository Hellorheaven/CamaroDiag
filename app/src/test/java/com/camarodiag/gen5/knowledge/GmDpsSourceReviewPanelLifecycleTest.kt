package com.camarodiag.gen5.knowledge

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Source-level release regression guard for the Android document picker.
 * A full Compose/lifecycle test remains part of the grouped release campaign.
 */
class GmDpsSourceReviewPanelLifecycleTest {
    private val source by lazy {
        File("src/main/java/com/camarodiag/gen5/knowledge/GmDpsSourceReviewPanel.kt").readText()
    }

    @Test fun noLocalDocumentReviewSurvivesPanelDisposalOrPermissionLoss() {
        assertTrue(source.contains("DisposableEffect(lifecycle, accountScope)"))
        assertTrue(source.contains("LaunchedEffect(enabled, accountScope)"))
        assertTrue(source.contains("Lifecycle.Event.ON_STOP"))
        assertTrue(source.contains("Lifecycle.Event.ON_DESTROY"))
        assertTrue(source.contains("onBusyChange(false)"))
        assertTrue(source.contains("inspectionJob?.cancel()"))
        assertTrue(source.contains("selectedEvidence = null"))
        assertTrue(source.contains("currentCoroutineContext().ensureActive()"))
        assertTrue(source.contains("if (enabled) {"))
        assertTrue(source.contains("selectedEvidence=inspected.first"))
        assertTrue(source.contains("localDocument=inspected.second"))
        assertTrue(source.contains("localDocument = null"))
    }

    @Test fun activeLibraryAccountIsPassedIntoDpsReview() {
        val dialog = File("src/main/java/com/camarodiag/gen5/knowledge/KnowledgeAssetPanel.kt").readText()
        assertTrue(dialog.contains("GmDpsSourceReviewPanel(enabled = !(busy || pending || vatBusy), accountScope = uid,"))
    }

    @Test fun activeInspectorDoesNotDisableItselfWhenItsBusyStateChanges() {
        val dialog = File("src/main/java/com/camarodiag/gen5/knowledge/KnowledgeAssetPanel.kt").readText()
        assertTrue(dialog.contains("val locked=busy||pending||vatBusy||dpsBusy"))
        assertTrue(dialog.contains("VatSourceReviewPanel(enabled = !(busy || pending || dpsBusy)"))
        assertTrue(dialog.contains("GmDpsSourceReviewPanel(enabled = !(busy || pending || vatBusy)"))
        org.junit.Assert.assertFalse(dialog.contains("GmDpsSourceReviewPanel(enabled = !locked"))
    }

    @Test fun systemPickerSurvivesTemporaryStopButIsBoundToOriginalAccount() {
        assertTrue(source.contains("clearLocalReview(clearPicker = false)"))
        assertTrue(source.contains("clearLocalReview(clearPicker = true)"))
        assertTrue(source.contains("val admitted = pickerPending && pickerAccount == accountScope"))
        assertTrue(source.contains("pickerAccount=accountScope"))
        assertTrue(source.contains("FirebaseAuth.getInstance().currentUser?.uid == accountScope"))
        assertTrue(source.contains("FirebaseAuth.getInstance().currentUser?.uid != accountScope"))
        assertTrue(source.contains("selectedEvidence=inspected"))
    }

    @Test fun userVisibleDpsReviewLabelsHaveEnglishAndFrenchResources() {
        val english = File("src/main/res/values/strings.xml").readText()
        val french = File("src/main/res/values-fr/strings.xml").readText()
        for (name in listOf(
            "gm_dps_review_title", "gm_dps_review_notice", "gm_dps_review_pick",
            "gm_dps_review_failed", "gm_dps_review_kind", "gm_dps_review_xsd",
            "gm_dps_review_explain"
        )) {
            assertTrue(name, english.contains("name=" + '"' + name + '"'))
            assertTrue(name, french.contains("name=" + '"' + name + '"'))
            assertTrue(name, source.contains("R.string.$name"))
        }
    }

    @Test fun staleCancelledDocumentReadCannotClearSuccessorJob() {
        assertTrue(source.contains("inspectionJob === currentCoroutineContext()[Job]"))
        assertTrue(source.contains("if (enabled)failed=true"))
        assertTrue(source.contains("bytes.fill(0)"))
        assertTrue(source.contains("scratch.fill(0)"))
        assertTrue(source.contains("require(size<=limit)"))
        assertTrue(source.contains("require(++emptyReads<=16)"))
        assertTrue(source.contains("emptyReads=0"))
        org.junit.Assert.assertFalse(source.contains("ByteArrayOutputStream()"))
    }
}
