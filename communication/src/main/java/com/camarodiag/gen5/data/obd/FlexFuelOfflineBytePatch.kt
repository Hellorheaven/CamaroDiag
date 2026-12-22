package com.camarodiag.gen5.data.obd

import java.security.MessageDigest
import java.util.Locale

/**
 * Deterministic, OFFLINE calibration byte-difference preparation.
 *
 * This utility never sends a diagnostic request, modifies a file on disk or
 * grants permission to program an ECU. Candidate offsets must first be
 * independently verified against the exact OS/calibration and source dump.
 */
object FlexFuelOfflineBytePatch {
    const val MAX_FIELDS = 64
    const val MAX_PATCH_BYTES = 256
    data class Change(
        val field: String,
        val offset: Int,
        val expected: ByteArray,
        val replacement: ByteArray
    )

    data class Difference(
        val field: String,
        val offset: Int,
        val beforeHex: String,
        val afterHex: String
    )

    data class Preview(
        val sourceSha256: String,
        val resultSha256: String,
        val differences: List<Difference>,
        val result: ByteArray
    ) {
        /** Reject changes made to the mutable preview buffer after the hash was calculated. */
        fun verifiedResultCopy(): ByteArray {
            // Verify the exact bytes that will leave this method. Hashing the
            // mutable backing array before copying leaves a check/use gap.
            val snapshot = result.copyOf()
            try {
                require(sha256(snapshot) == resultSha256) {
                    "Preview result mutated after inspection"
                }
                return snapshot
            } catch (error: Throwable) {
                snapshot.fill(0)
                throw error
            }
        }
    }

    /**
     * Fail closed on a different source image, overlapping regions, unknown
     * previous bytes, size changes and no-op edits. No write permission follows.
     */
    fun prepare(
        original: ByteArray,
        expectedSourceSha256: String,
        changes: List<Change>
    ): Preview {
        require(original.isNotEmpty()) { "Empty firmware image" }
        val sourceHash = sha256(original)
        require(Regex("[0-9a-fA-F]{64}").matches(expectedSourceSha256)) {
            "Invalid source SHA-256"
        }
        require(sourceHash.equals(expectedSourceSha256, ignoreCase = true)) {
            "Source image checksum mismatch"
        }
        require(changes.isNotEmpty()) { "No changes provided" }
        // A FlexFuel candidate field editor must never be repurposed as an
        // arbitrary full-firmware rewriting or large calibration-map API.
        require(changes.size <= MAX_FIELDS) { "Too many candidate fields" }
        var totalPatchBytes = 0
        for (change in changes) {
            require(change.expected.size in 1..MAX_PATCH_BYTES &&
                change.replacement.size == change.expected.size) { "Invalid candidate field size" }
            totalPatchBytes += change.expected.size
            require(totalPatchBytes <= MAX_PATCH_BYTES) { "Candidate edits exceed byte budget" }
        }
        // Copy the bounded edit bytes before validating/applying them; the
        // caller must not be able to change a validated replacement in place.
        val sorted = changes.map {
            it.copy(expected = it.expected.copyOf(), replacement = it.replacement.copyOf())
        }.sortedBy { it.offset }
        try {
            var previousEnd = 0
            // Fully validate every requested window before cloning a multi-MB
            // source. Rejected edits must not allocate a disposable firmware copy.
            sorted.forEachIndexed { index, change ->
                require(change.field.isNotBlank()) { "Unnamed calibration field" }
                require(change.expected.isNotEmpty()) { "Empty field" }
                require(change.expected.size == change.replacement.size) {
                    "Field length must not change"
                }
                require(change.offset >= 0 &&
                    change.offset.toLong() + change.expected.size <= original.size.toLong()) {
                    "Field outside source image"
                }
                require(index == 0 || change.offset >= previousEnd) {
                    "Overlapping calibration fields"
                }
                require(!change.expected.contentEquals(change.replacement)) {
                    "Unchanged field"
                }
                for (i in change.expected.indices) {
                    require(original[change.offset + i] == change.expected[i]) {
                        "Unexpected original field bytes"
                    }
                }
                previousEnd = change.offset + change.expected.size
            }
            val output = original.copyOf()
            try {
                require(sha256(output) == sourceHash) { "Source image mutated after inspection" }
                val differences = ArrayList<Difference>(sorted.size)
                for (change in sorted) {
                    // Earlier validation was performed on the caller's array.
                    // Recheck the approved bytes on this authenticated snapshot.
                    for (i in change.expected.indices) {
                        require(output[change.offset + i] == change.expected[i]) {
                            "Unexpected original field bytes in snapshot"
                        }
                    }
                    change.replacement.copyInto(output, change.offset)
                    differences += Difference(
                        field = change.field,
                        offset = change.offset,
                        beforeHex = hex(change.expected),
                        afterHex = hex(change.replacement)
                    )
                }
                return Preview(sourceHash, sha256(output), differences, output)
            } catch (error: Throwable) {
                output.fill(0)
                throw error
            }
        } finally {
            sorted.forEach { change ->
                change.expected.fill(0)
                change.replacement.fill(0)
            }
        }
    }

    fun sha256(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return try {
            hex(digest)
        } finally {
            digest.fill(0)
        }
    }

    private fun hex(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(Locale.ROOT, it.toInt() and 0xff) }
}
