package com.camarodiag.gen5.knowledge

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** Source-level checks only; exercise Compose lifecycle at grouped release. */
class VatSourceReviewLifecycleTest {
    private val source by lazy {
        File("src/main/java/com/camarodiag/gen5/knowledge/VatSourceReviewPanel.kt").readText()
    }

    @Test fun vatInspectionCancelsAndClearsOnAccountOrBackgroundChange() {
        assertTrue(source.contains("DisposableEffect(lifecycle, accountScope)"))
        assertTrue(source.contains("Lifecycle.Event.ON_STOP"))
        assertTrue(source.contains("Lifecycle.Event.ON_DESTROY"))
        assertTrue(source.contains("activeJob?.cancel()"))
        assertTrue(source.contains("report = null"))
        assertTrue(source.contains("pending = false"))
    }

    @Test fun systemPickerSurvivesTemporaryStopButIsRejectedForAnotherAccount() {
        assertTrue(source.contains("clearReview(clearPicker = false)"))
        assertTrue(source.contains("clearReview(clearPicker = true)"))
        assertTrue(source.contains("pickerAccount == accountScope"))
        assertTrue(source.contains("pickerAccount = accountScope"))
        assertTrue(source.contains("FirebaseAuth.getInstance().currentUser?.uid == accountScope"))
        assertTrue(source.contains("FirebaseAuth.getInstance().currentUser?.uid != accountScope"))
        assertTrue(source.contains("suspend fun guardSession()"))
        assertTrue(source.contains("report = inspected"))
        assertTrue(source.contains("val admitted = pending && enabled && pickerAccount == accountScope"))
        assertTrue(source.contains("if (uri == null || !admitted) onBusyChange(false)"))
    }

    @Test fun oldReadCannotReleaseTheNewReadAndParentSuppliesAccount() {
        assertTrue(source.contains("activeJob === currentCoroutineContext()[Job]"))
        val parent = File("src/main/java/com/camarodiag/gen5/knowledge/KnowledgeAssetPanel.kt").readText()
        assertTrue(parent.contains("VatSourceReviewPanel(enabled = !(busy || pending || dpsBusy), accountScope = uid,"))
    }
}
