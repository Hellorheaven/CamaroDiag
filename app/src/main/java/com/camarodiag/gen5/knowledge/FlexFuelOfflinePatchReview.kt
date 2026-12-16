package com.camarodiag.gen5.knowledge

import com.camarodiag.gen5.data.obd.FlexFuelOfflineBytePatch

/**
 * Read-only review of a locally prepared E39 candidate byte edit.
 *
 * The existing E39FlexFuelBinaryEvidence identifies structural positions only:
 * these are NOT qualified FlexFuel controls or verified ECU programming addresses.
 * This class never connects to a vehicle or grants execution permission.
 */
internal object FlexFuelOfflinePatchReview {
    data class Report(
        val sourceSha256: String,
        val candidateSha256: String,
        val changes: List<FlexFuelOfflineBytePatch.Difference>,
        val candidateRegionDifferences: Int,
        val unexpectedDifferences: Int,
        val referenceAdditiveRegionsValid: Boolean,
        val candidateAdditiveRegionsValid: Boolean
    ) {
        val parameterMeaningVerified get() = false
        val completeChecksumVerified get() = false
        val ecuProgrammingAuthorized get() = false
        val vehicleCompatibilityVerified get() = false
        val needsExpertReview get() = true
    }

    /**
     * Accept only exact full-size, structurally recognized 2012 E39 OS 12648907
     * images. Check every declared edit against an independently computed byte
     * comparison; never treat 160-byte-short images as identical to full dumps.
     */
    fun inspect(
        original: ByteArray,
        expectedSourceSha256: String,
        changes: List<FlexFuelOfflineBytePatch.Change>,
        guard: () -> Unit = {}
    ): Report? {
        guard()
        if (original.size != E39FlexFuelBinaryEvidence.SIZE) return null
        if (E39FlexFuelBinaryEvidence.inspect(original, E39FlexFuelBinaryEvidence.OS, "E39") == null)
            return null
        // Every proposed edit, including unchanged bytes inside that edit,
        // must fit entirely within ONE previously recorded candidate field.
        // The global set of fifteen offsets alone is insufficient: contiguous
        // regions can belong to distinct parameter candidates. This is purely
        // structural and does not establish a FlexFuel parameter definition.
        val candidateFields = E39FlexFuelCandidateInventory.fields
        if (changes.any { change ->
                change.offset < 0 || change.expected.isEmpty() ||
                    candidateFields.none { field ->
                        change.offset >= field.fileStart &&
                            change.offset.toLong() + change.expected.size.toLong() <=
                                field.fileStart.toLong() + field.length.toLong()
                    }
            }) return null
        val prepared = FlexFuelOfflineBytePatch.prepare(original, expectedSourceSha256, changes)
        var verifiedCopy: ByteArray? = null
        try {
            guard()
            val copy = prepared.verifiedResultCopy()
            verifiedCopy = copy
            val comparison = E39FlexFuelBinaryEvidence.compare(
                original, copy, E39FlexFuelBinaryEvidence.OS, "E39", guard
            ) ?: return null
            // Evaluate ONLY the immutable hex differences captured from the
            // authenticated prepared snapshot. The caller-owned Change arrays
            // remain mutable after prepare(); re-reading those arrays here
            // introduces an avoidable check/use race in the final review.
            // A multi-byte candidate can still have only one byte changed.
            val changedOffsets = prepared.differences.flatMap { difference ->
                difference.beforeHex.chunked(2).zip(difference.afterHex.chunked(2))
                    .mapIndexedNotNull { index, (before, after) ->
                        if (before != after) difference.offset + index else null
                    }
            }.toSet()
            val independentlyObservedOffsets =
                (comparison.parameterChanges + comparison.controlChanges).map { it.offset }.toSet()
            // Refuse control-area edits and anything outside candidate parameter
            // positions. Structural matching cannot prove field semantics.
            if (comparison.controlChanges.isNotEmpty() || comparison.unexpectedChangeCount != 0 ||
                changedOffsets != independentlyObservedOffsets ||
                comparison.parameterChanges.size != changedOffsets.size) return null
            return Report(
                sourceSha256 = prepared.sourceSha256,
                candidateSha256 = prepared.resultSha256,
                // The caller can supply any display name. Reports must use the
                // structural candidate key inferred from the admitted file
                // position, never a user-supplied "activation" or "sensor" claim.
                changes = prepared.differences.map { difference ->
                    val field = candidateFields.single { candidate ->
                        difference.offset >= candidate.fileStart &&
                            difference.offset.toLong() + difference.beforeHex.length / 2 <=
                                candidate.fileStart.toLong() + candidate.length
                    }
                    difference.copy(field = "candidate:" + field.key)
                },
                candidateRegionDifferences = comparison.parameterChanges.size,
                unexpectedDifferences = comparison.unexpectedChangeCount,
                referenceAdditiveRegionsValid = comparison.additiveRegions.all { it.originalMatches },
                candidateAdditiveRegionsValid = comparison.additiveRegions.all { it.candidateMatches }
            )
        } finally {
            // Neither full modified image should survive the read-only review.
            // Never mutate the caller's original source buffer.
            verifiedCopy?.fill(0)
            prepared.result.fill(0)
        }
    }
}
