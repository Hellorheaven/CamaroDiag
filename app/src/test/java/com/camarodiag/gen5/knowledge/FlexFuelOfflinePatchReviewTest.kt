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

    /** A synthetic marker-matching image qualifies the structural path only.
     * It is NOT an OEM checksum fixture or a vehicle calibration. */
    private fun syntheticCandidateImage(): ByteArray =
        ByteArray(E39FlexFuelBinaryEvidence.SIZE).apply {
            for ((offset, label) in listOf(
                0x20010 to "12639121",
                0x24010 to "12649183",
                0xCB010 to "12648907",
                0x27810 to "12645286",
                0x28010 to "12655337",
                0x38010 to "12650588"
            )) {
                label.toByteArray(Charsets.US_ASCII).copyInto(this, offset)
            }
        }

    @Test fun onlyAnExplicitCandidateParameterByteCanPassStructuralReview() {
        val image = syntheticCandidateImage()
        val sha = FlexFuelOfflineBytePatch.sha256(image)
        val change = FlexFuelOfflineBytePatch.Change(
            "candidate_activation_unknown", 0x48328, byteArrayOf(0), byteArrayOf(1)
        )
        val report = FlexFuelOfflinePatchReview.inspect(image,sha,listOf(change))
        assertNotNull(report)
        assertEquals(1,report!!.candidateRegionDifferences)
        assertEquals("candidate:activation", report.changes.single().field)
        assertEquals(0,report.unexpectedDifferences)
        assertFalse(report.parameterMeaningVerified)
        assertFalse(report.completeChecksumVerified)
        assertFalse(report.ecuProgrammingAuthorized)
        assertEquals(0,image[0x48328].toInt())

        // Changes to the neighboring unclassified byte must be rejected.
        val outside = change.copy(offset=0x4832A)
        assertNull(FlexFuelOfflinePatchReview.inspect(image,sha,listOf(outside)))
        // Changes in candidate checksum/control regions are not permitted.
        val control = change.copy(offset=0x28000)
        assertNull(FlexFuelOfflinePatchReview.inspect(image,sha,listOf(control)))
    }

    @Test fun multiByteCandidateFieldMayChangeOnlyOneByte() {
        val image = syntheticCandidateImage()
        val sha = FlexFuelOfflineBytePatch.sha256(image)
        // The 2-byte candidate window is structurally known; a one-byte
        // change must not be mistaken for an unexpected additional offset.
        val field = FlexFuelOfflineBytePatch.Change(
            "unverified_frequency_field", 0x4831E,
            byteArrayOf(0, 0), byteArrayOf(0, 8)
        )
        val report = FlexFuelOfflinePatchReview.inspect(image, sha, listOf(field))
        assertNotNull(report)
        assertEquals(1, report!!.candidateRegionDifferences)
        assertEquals("candidate:frequency", report.changes.single().field)
        assertEquals(0, report.unexpectedDifferences)
        assertFalse(report.parameterMeaningVerified)
        assertFalse(report.ecuProgrammingAuthorized)
        assertEquals(0, image[0x4831F].toInt())
    }

    @Test fun candidateEditCannotSpanTwoAdjacentStructurallyDifferentFields() {
        val image = syntheticCandidateImage()
        val sha = FlexFuelOfflineBytePatch.sha256(image)
        // 0x4831D is the last candidate threshold byte; 0x4831E belongs
        // to the distinct adjacent frequency candidate field.
        val crossing = FlexFuelOfflineBytePatch.Change(
            "unverified_cross_field", 0x4831D,
            byteArrayOf(0, 0), byteArrayOf(1, 1)
        )
        assertNull(FlexFuelOfflinePatchReview.inspect(image, sha, listOf(crossing)))
        assertEquals(0, image[0x4831D].toInt())
        assertEquals(0, image[0x4831E].toInt())
    }

    @Test fun singleByteSubsetOfARecordedCandidateFieldRemainsReviewable() {
        val image = syntheticCandidateImage()
        val sha = FlexFuelOfflineBytePatch.sha256(image)
        val change = FlexFuelOfflineBytePatch.Change(
            "unverified_frequency_subfield", 0x4831F,
            byteArrayOf(0), byteArrayOf(8)
        )
        val report = FlexFuelOfflinePatchReview.inspect(image, sha, listOf(change))
        assertNotNull(report)
        assertFalse(report!!.parameterMeaningVerified)
        assertFalse(report.ecuProgrammingAuthorized)
    }

    @Test fun candidateNeverBecomesExecutionOrChecksumAuthority() {
        // Source-level invariant: a review report is explicitly non-executable.
        val source = java.io.File(
            "src/main/java/com/camarodiag/gen5/knowledge/FlexFuelOfflinePatchReview.kt"
        ).readText()
        assertTrue(source.contains("val ecuProgrammingAuthorized get() = false"))
        assertTrue(source.contains("val completeChecksumVerified get() = false"))
        assertTrue(source.contains("prepared.differences.flatMap"))
        assertTrue(source.contains("difference.beforeHex.chunked(2)"))
        assertFalse(source.contains("changes.flatMap { change ->"))
        assertTrue(source.contains("comparison.controlChanges.isNotEmpty()"))
        assertTrue(source.contains("verifiedCopy?.fill(0)"))
        assertTrue(source.contains("prepared.result.fill(0)"))
        assertTrue(source.contains("finally {"))
    }
}
