package com.camarodiag.gen5.knowledge

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Source guard only. Functional Gemini Nano and Compose lifecycle tests
 * remain part of the one grouped v2.1.2 release campaign.
 */
class GdsHistoryAiScopeRegressionTest {
    private val source by lazy {
        File("src/main/java/com/camarodiag/gen5/knowledge/GdsHistoryAiReviewPanel.kt").readText()
    }

    @Test fun changingEitherHistoryInterpretationMustInvalidateAiReview() {
        assertTrue(source.contains(
            "first.layout, first.byteOrder, second.layout, second.byteOrder)"
        ))
        assertTrue(source.contains(
            "first.layout, first.byteOrder, second.layout, second.byteOrder, lifecycle)"
        ))
    }

    @Test fun lifecycleAndAccountChecksRemainRequired() {
        assertTrue(source.contains("authorizedAccountUid.isNullOrBlank()"))
        assertTrue(source.contains("FirebaseAuth.getInstance().currentUser?.uid != uid"))
        assertTrue(source.contains("Lifecycle.Event.ON_STOP"))
        assertTrue(source.contains("activeJob?.cancel()"))
    }
}
