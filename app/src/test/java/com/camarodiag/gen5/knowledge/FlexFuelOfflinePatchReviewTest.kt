package com.camarodiag.gen5.knowledge

import com.camarodiag.gen5.data.obd.FlexFuelOfflineBytePatch
import org.junit.Assert.*
import org.junit.Test

class FlexFuelOfflinePatchReviewTest {
    @Test fun nonMatchingCorpusBytesCannotBePromotedToFlexFuelEvidence() {
        val image = ByteArray(E39FlexFuelBinaryEvidence.SIZE)
        val hash = FlexFuelOfflineBytePatch.sha256(image)
        val changes = listOf(FlexFuelOfflineBytePatch.Change(
            "unverified", 0x48328, byteArrayOf(0), byteArrayOf(1)
        ))
        assertNull(FlexFuelOfflinePatchReview.inspect(image, hash, changes))
        assertEquals(0, image[0x48328].toInt())
    }

    @Test fun shorterAndUnidentifiedImagesAreRejected() {
        val short = ByteArray(E39FlexFuelBinaryEvidence.SHORT_SIZE)
        assertNull(FlexFuelOfflinePatchReview.inspect(
            short, FlexFuelOfflineBytePatch.sha256(short), emptyList()
        ))
    }

    @Test fun candidateNeverBecomesExecutionOrChecksumAuthority() {
        // Source-level invariant: a review report is explicitly non-executable.
        val source = java.io.File(
            "src/main/java/com/camarodiag/gen5/knowledge/FlexFuelOfflinePatchReview.kt"
        ).readText()
        assertTrue(source.contains("val ecuProgrammingAuthorized get() = false"))
        assertTrue(source.contains("val completeChecksumVerified get() = false"))
        assertTrue(source.contains("comparison.controlChanges.isNotEmpty()"))
    }
}
