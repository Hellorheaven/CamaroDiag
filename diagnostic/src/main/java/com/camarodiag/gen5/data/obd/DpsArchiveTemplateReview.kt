package com.camarodiag.gen5.data.obd

import java.nio.charset.StandardCharsets

/**
 * Structural, non-executable review of the three supplied GM DPS calfil DTM
 * examples. Source grounding: DPS User Guide Rev 1.9, SPAT Create New Archive
 * (pages 24-26). A template is neither an ECU image nor a programming event.
 *
 * The structural evidence deliberately omits module IDs, requests, opcodes,
 * VIN, cryptographic seeds and all original bytes.
 */
object DpsArchiveTemplateReview {
    data class Report(
        val fileSizeBytes: Int,
        val declaredArchiveEntries: Int,
        val utilityFileDescriptionCount: Int,
        val calibrationDescriptionCount: Int
    ) {
        val templateApplicabilityVerified get() = false
        val permitsProgramming get() = false
        val containsVerifiedFirmware get() = false
    }

    private const val OBSERVED_FILE_BYTES = 2159
    private val sourceName = Regex("""calfil[0-9]{2}\.DTM""", RegexOption.IGNORE_CASE)

    private fun occurrenceCount(source: String, term: String): Int {
        var count = 0
        var position = 0
        while (true) {
            val next = source.indexOf(term, position)
            if (next < 0) return count
            count++
            position = next + term.length
        }
    }

    /** Unknown or modified DTM layouts are left uninterpreted. */
    fun inspect(fileName: String, content: ByteArray): Report? {
        val name = fileName.substringAfterLast('/').substringAfterLast('\\')
        if (!sourceName.matches(name) || content.size != OBSERVED_FILE_BYTES) return null
        val declared = content[0].toInt() and 0xff
        // Only the three provided examples are qualified structurally.
        // Do not silently interpret additional calfilNN variants.
        val knownIndex = name.substring(6, 8).toIntOrNull() ?: return null
        if (knownIndex !in 0..2 || declared != knownIndex + 1) return null
        val rendered = String(content, StandardCharsets.ISO_8859_1)
        val utilityCount = occurrenceCount(rendered, "Utility File")
        val calibrationCount = occurrenceCount(rendered, "Description of Cal")
        if (utilityCount != 1 || calibrationCount != declared - 1) return null
        return Report(content.size, declared, utilityCount, calibrationCount)
    }
}
