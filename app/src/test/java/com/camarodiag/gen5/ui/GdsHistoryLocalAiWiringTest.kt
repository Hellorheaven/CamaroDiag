package com.camarodiag.gen5.ui

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class GdsHistoryLocalAiWiringTest {
    @Test fun reviewedBuffersRequireExplicitMatchingOfflineComparison() {
        val history = File("src/main/java/com/camarodiag/gen5/ui/GdsCalibrationHistoryPanel.kt").readText()
        assertTrue(history.contains("comparison?.let { diff ->"))
        assertTrue(history.contains("secondPreview.payloadSha256 == diff.secondPayloadSha256"))
        assertTrue(history.contains("result.payloadSha256 == diff.firstPayloadSha256"))
        assertTrue(history.contains("GdsHistoryAiReviewPanel("))
        assertTrue(history.contains("authorizedAccountUid = localAiAccountUid"))
        assertTrue(history.contains("comparison = null"))
    }

    @Test fun reviewUsesLocalOptInWithAccountAndLifecycleCancellation() {
        val panel = File("src/main/java/com/camarodiag/gen5/knowledge/GdsHistoryAiReviewPanel.kt").readText()
        assertTrue(panel.contains("if (authorizedAccountUid.isNullOrBlank()) return"))
        assertTrue(panel.contains("AndroidKnowledgeModel.status(::assertCurrent)"))
        assertTrue(panel.contains("AndroidKnowledgeModel.reviewGdsHistory(first, second, ::assertCurrent)"))
        assertTrue(panel.contains("lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)"))
        assertTrue(panel.contains("activeJob?.cancel()"))
        assertTrue(panel.contains("Lifecycle.Event.ON_STOP"))
        val stopHandler = panel.substringAfter("if (event == Lifecycle.Event.ON_STOP")
            .substringBefore("lifecycle.addObserver(observer)")
        assertFalse(stopHandler.contains("checking = false"))
        assertTrue(panel.contains("activeJob?.cancel()"))
        assertTrue(panel.contains("lifecycle.addObserver(observer)"))
        assertTrue(panel.contains("lifecycle.removeObserver(observer)"))
        assertFalse(panel.contains("AndroidKnowledgeModel.download("))
        assertFalse(panel.contains("sendRawCanFrame("))
        assertFalse(panel.contains("sendAtCommand("))
        val app = File("src/main/java/com/camarodiag/gen5/ui/CamaroDiagApp.kt").readText()
        assertTrue(app.contains("gdsLocalAiAccountUid = if (ownerTestsAllowed && licenseConfirmed == true) accountUid else null"))
        assertTrue(app.contains("GmlanTraceReviewPanel(it, localAiAccountUid = gdsLocalAiAccountUid)"))
    }

    @Test fun commonCalRowsRemainGuardedByBothLocalRawFingerprints() {
        val history = File("src/main/java/com/camarodiag/gen5/ui/GdsCalibrationHistoryPanel.kt").readText()
        val comparison = history.substringAfter("comparison?.let { diff ->")
        val verified = comparison.substringAfter("secondPreview.payloadSha256 == diff.secondPayloadSha256")
            .substringAfter("result.payloadSha256 == diff.firstPayloadSha256")
        assertTrue(verified.contains("GdsCalibrationHistoryPreview.sharedReferences(result, secondPreview)"))
        assertTrue(verified.contains("reference.rawCvnsDiffer"))
        assertTrue(verified.contains("R.string.gds_history_shared_cvn_changed"))
        assertFalse(verified.contains("sendRawCanFrame("))
        assertFalse(verified.contains("sendAtCommand("))
    }

    @Test fun changingExplicitInterpretationInvalidatesLocalModelState() {
        val panel = File("src/main/java/com/camarodiag/gen5/knowledge/GdsHistoryAiReviewPanel.kt").readText().filterNot(Char::isWhitespace)
        assertTrue(panel.contains("key(authorizedAccountUid,first.payloadSha256,second.payloadSha256,first.layout,first.byteOrder,second.layout,second.byteOrder)"))
        assertTrue(panel.contains("DisposableEffect(uid,first.payloadSha256,second.payloadSha256,first.layout,first.byteOrder,second.layout,second.byteOrder,lifecycle)"))
    }

    @Test fun englishAndFrenchUiStringsArePresent() {
        val keys = listOf("gds_ai_warning","gds_ai_check","gds_ai_available",
            "gds_ai_not_checked","gds_ai_unavailable","gds_ai_review",
            "gds_ai_documentation","gds_ai_missing","gds_ai_conditions",
            "gds_history_shared_title","gds_history_shared_row","gds_history_shared_cvn_changed")
        for (locale in listOf("values", "values-fr")) {
            val strings = File("src/main/res/$locale/gds_history_strings.xml").readText()
            keys.forEach { assertTrue("$locale missing $it",strings.contains("name=\"$it\"")) }
        }
    }
}
