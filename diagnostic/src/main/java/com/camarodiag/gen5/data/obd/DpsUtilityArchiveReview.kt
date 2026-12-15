package com.camarodiag.gen5.data.obd

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * Metadata-only intake of small, user-supplied DPS utility ZIPs.
 *
 * Not a diagnostic protocol interpreter: never returns binary payloads,
 * formats vehicle requests, contacts an ECU, or enables MEC modification.
 * A filename or an archive description cannot establish GM authenticity,
 * controller compatibility, legal authorization or flash safety.
 */
object DpsUtilityArchiveReview {
    data class Member(val name: String, val sizeBytes: Int, val sha256: String)

    data class Report(
        val binary: Member,
        val table: Member,
        val tableClaimsDpsStandard425: Boolean,
        val tableHasReadableTitle: Boolean,
        val tableHasUtilityFileMarker: Boolean,
        val moduleNameMismatch: Boolean
    ) {
        val vehicleApplicabilityVerified get() = false
        val manufacturerAuthenticityVerified get() = false
        val permitsVehicleExecution get() = false
        val permitsSecurityModification get() = false
        val permitsFirmwareProgramming get() = false
    }

    private const val MAX_ZIP_ENTRIES = 2
    private const val MAX_BIN_BYTES = 4096
    private const val MAX_TABLE_BYTES = 16 * 1024
    private const val MAX_TOTAL_BYTES = 20 * 1024
    private val binaryName = Regex("""[A-Za-z0-9_]{1,60}_MecToZero\.bin""")
    private val tableName = Regex("""Set_MEC_to_zero_[A-Za-z0-9_]{1,60}\.tbl""")
    private val hexChars = "0123456789abcdef".toCharArray()

    private fun sha256Hex(digest: MessageDigest): String {
        val bytes = digest.digest()
        return buildString(bytes.size * 2) {
            for (byte in bytes) {
                val n = byte.toInt() and 0xff
                append(hexChars[n ushr 4])
                append(hexChars[n and 0x0f])
            }
        }
    }

    /**
     * Caller owns input. Exactly two small flat members, read in a bounded
     * stream. All OEM and utility bytes are discarded once checks are done.
     */
    fun inspectPackage(input: InputStream, guard: () -> Unit = {}): Report =
        ZipInputStream(BufferedInputStream(input)).use { zip ->
            var binary: Member? = null
            var table: Member? = null
            var dpsMarker = false
            var title = false
            var utilityMarker = false
            var entries = 0
            var total = 0
            val scratch = ByteArray(4096)
            while (true) {
                guard()
                val entry = zip.nextEntry ?: break
                require(++entries <= MAX_ZIP_ENTRIES) { "Unexpected DPS utility archive member" }
                require(!entry.isDirectory && '/' !in entry.name &&
                    '\\' !in entry.name && ".." !in entry.name) {
                    "DPS archive must contain flat file names"
                }
                val isBin = binaryName.matches(entry.name)
                val isTable = tableName.matches(entry.name)
                require(isBin != isTable) { "Unsupported DPS member type" }
                require((isBin && binary == null) || (isTable && table == null)) {
                    "Duplicate DPS archive member"
                }
                val max = if (isBin) MAX_BIN_BYTES else MAX_TABLE_BYTES
                val digest = MessageDigest.getInstance("SHA-256")
                val tableBuffer = if (isTable) ByteArrayOutputStream() else null
                var size = 0
                while (true) {
                    guard()
                    val n = zip.read(scratch)
                    if (n < 0) break
                    require(n > 0) { "DPS archive read stalled" }
                    size += n
                    total += n
                    require(size <= max && total <= MAX_TOTAL_BYTES) {
                        "DPS archive member exceeds read-only evidence bounds"
                    }
                    digest.update(scratch, 0, n)
                    tableBuffer?.write(scratch, 0, n)
                }
                require(size > 0) { "Empty DPS member" }
                zip.closeEntry() // includes ZIP CRC validation
                val member = Member(entry.name, size, sha256Hex(digest))
                if (isBin) binary = member else {
                    table = member
                    val bytes = requireNotNull(tableBuffer).toByteArray()
                    // Only classify a small known metadata signature; never
                    // return raw TBL text, hidden operation steps or contents.
                    val labels = String(bytes, Charsets.ISO_8859_1)
                    dpsMarker = "DPS Standard Archive (4.25.0.0)" in labels
                    utilityMarker = "Utility File" in labels
                    title = bytes.size > 64 && bytes.copyOfRange(2, 64).any {
                        val v = it.toInt() and 0xff
                        v in 'A'.code..'Z'.code || v in 'a'.code..'z'.code
                    }
                }
            }
            val bin = requireNotNull(binary) { "Missing DPS binary utility member" }
            val tbl = requireNotNull(table) { "Missing DPS descriptive table member" }
            require(entries == 2) { "Incomplete DPS utility package" }
            Report(bin, tbl, dpsMarker, title, utilityMarker,
                bin.name.removeSuffix("_MecToZero.bin") !=
                    tbl.name.removePrefix("Set_MEC_to_zero_").removeSuffix(".tbl"))
        }
}
