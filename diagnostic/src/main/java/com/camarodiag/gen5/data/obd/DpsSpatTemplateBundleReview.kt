package com.camarodiag.gen5.data.obd

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * Read-only inventory of the 51 SPAT archive-layout templates directly
 * supplied with the GM DPS sources. They are descriptive DTM templates,
 * not ECU routines, firmware, security access material or programming rights.
 */
object DpsSpatTemplateBundleReview {
    data class Report(
        val templates: Int,
        val minimumDeclaredItems: Int,
        val maximumDeclaredItems: Int,
        val totalDeclaredItems: Int,
        val totalCalibrationDescriptions: Int,
        val totalUncompressedBytes: Long
    ) {
        val permitsProgramming get() = false
        val containsVerifiedFirmware get() = false
        val targetVehicleVerified get() = false
    }

    private const val EXPECTED_COUNT = 51
    private const val DTM_LENGTH = 2159
    private const val MAX_ENTRIES = 52
    private const val MAX_UNCOMPRESSED = EXPECTED_COUNT * DTM_LENGTH
    private val knownName = Regex("""SPAT/calfil(?:[0-4][0-9]|50)\.DTM""", RegexOption.IGNORE_CASE)

    /** No extraction to disk and no actual programming/parser actions. Fail
     * closed on unknown members, duplicate indices and changed DTM layouts. */
    fun inspectPackage(input: InputStream, guard: () -> Unit = {}): Report =
        ZipInputStream(BufferedInputStream(input)).use { zip ->
            val seen = BooleanArray(EXPECTED_COUNT)
            var directorySeen = false
            var entries = 0
            var templates = 0
            var total = 0
            var declaredTotal = 0
            var calibrationDescriptions = 0
            val buffer = ByteArray(4096)
            while (true) {
                guard()
                val entry = zip.nextEntry ?: break
                require(++entries <= MAX_ENTRIES) { "Unexpected SPAT bundle entries" }
                if (entry.isDirectory) {
                    require(entry.name == "SPAT/" && !directorySeen) {
                        "Unexpected SPAT bundle directory"
                    }
                    directorySeen = true
                    zip.closeEntry()
                    continue
                }
                require(knownName.matches(entry.name)) { "Unknown SPAT template member" }
                val name = entry.name.substringAfterLast('/')
                val index = name.substring(6, 8).toInt()
                require(index in 0 until EXPECTED_COUNT && !seen[index]) {
                    "Duplicate SPAT template"
                }
                val bytes = ByteArrayOutputStream(DTM_LENGTH)
                var size = 0
                while (true) {
                    guard()
                    val n = zip.read(buffer)
                    if (n < 0) break
                    if (n == 0) continue
                    size += n
                    total += n
                    require(size <= DTM_LENGTH && total <= MAX_UNCOMPRESSED) {
                        "Oversized SPAT template bundle"
                    }
                    bytes.write(buffer, 0, n)
                }
                zip.closeEntry() // checks the member CRC
                require(size == DTM_LENGTH) { "Invalid SPAT template size" }
                val report = requireNotNull(DpsArchiveTemplateReview.inspect(name, bytes.toByteArray())) {
                    "Unknown SPAT template format"
                }
                seen[index] = true
                templates++
                declaredTotal += report.declaredArchiveEntries
                calibrationDescriptions += report.calibrationDescriptionCount
            }
            require(templates == EXPECTED_COUNT && seen.all { it } &&
                total == MAX_UNCOMPRESSED) { "Incomplete SPAT template bundle" }
            Report(templates, 1, EXPECTED_COUNT, declaredTotal,
                calibrationDescriptions, total.toLong())
        }
}
