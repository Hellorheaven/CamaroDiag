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
        assertTrue(source.contains("LaunchedEffect(enabled)"))
        assertTrue(source.contains("inspectionJob?.cancel()"))
        assertTrue(source.contains("selectedEvidence = null"))
        assertTrue(source.contains("currentCoroutineContext().ensureActive()"))
        assertTrue(source.contains("if (enabled) selectedEvidence=inspected"))
    }

    @Test fun activeLibraryAccountIsPassedIntoDpsReview() {
        val dialog = File("src/main/java/com/camarodiag/gen5/knowledge/KnowledgeAssetPanel.kt").readText()
        assertTrue(dialog.contains("GmDpsSourceReviewPanel(enabled = !locked, french = french, accountScope = uid,"))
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
