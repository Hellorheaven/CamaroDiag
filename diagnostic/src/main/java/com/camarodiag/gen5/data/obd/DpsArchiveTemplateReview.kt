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
    private const val MAX_CALIBRATION_SLOTS = 50
    private val sourceName = Regex("""calfil[0-9]{2}\.DTM""", RegexOption.IGNORE_CASE)

    /** Only the 51 unmodified SPAT templates supplied by the user have this
     * known layout. Reject edited/unknown ones instead of treating arbitrary
     * template bytes as executable input or a confirmed firmware target. */
    fun inspect(fileName: String, content: ByteArray): Report? {
        val name = fileName.substringAfterLast('/').substringAfterLast('\\')
        if (!sourceName.matches(name) || content.size != OBSERVED_FILE_BYTES) return null
        val index = name.substring(6, 8).toIntOrNull() ?: return null
        if (index !in 0..MAX_CALIBRATION_SLOTS) return null
        val declared = content[0].toInt() and 0xff
        if (declared != index + 1) return null

        // Complete byte-for-byte structure observed independently on all 51
        // files in the original SPAT.zip: 1-byte item count, indices in
        // 2-byte slots from offset 19, and fixed 40-byte display-label slots.
        // No instructions, calibration bytes, requests or ECU data involved.
        val expected = ByteArray(OBSERVED_FILE_BYTES)
        expected[0] = declared.toByte()
        for (i in 0 until index) expected[19 + 2 * i] = (i + 1).toByte()
        fun addLabel(position: Int, label: String) {
            val encoded = label.toByteArray(Charsets.ISO_8859_1)
            encoded.copyInto(expected, destinationOffset = position)
        }
        addLabel(119, "Utility File")
        for (i in 0 until index) addLabel(159 + i * 40, "Description of Cal")
        if (!content.contentEquals(expected)) return null
        return Report(content.size, declared, 1, index)
    }
}
