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
    enum class Family { LEGACY, UDS }

    data class Member(val name: String, val sizeBytes: Int, val sha256: String)

    /**
     * Framing evidence only. GM DPS User Guide Rev 1.9, Appendix D:
     * 24-byte header and 16-byte numbered interpreter instructions;
     * the remainder may contain ECU-specific routine data.
     * This never decodes opcodes, action fields, targets, secrets or routines.
     */
    data class UtilityFraming(
        val headerBytes: Int,
        val sequentialNumberedInstructions: Int,
        val bytesPerInstruction: Int,
        val remainingUninterpretedBytes: Int
    ) {
        val instructionsSemanticallyVerified get() = false
        val permitsExecution get() = false
    }

    /** Read-only shape check for standalone 143-byte GM DPS utility candidates,
     * including renamed files. This is deliberately not an interpreter,
     * opcode decoder, signature check or proof of GM provenance. */
    fun inspectBinaryFraming(bytes: ByteArray): UtilityFraming? {
        // This cohort has 143-byte utility records. No other lengths are
        // assigned a speculative instruction count by this source audit.
        if (bytes.size != 143) return null
        val header = 24
        val slotSize = 16
        val slots = 7
        if ((0 until slots).any { slot ->
            (bytes[header + slot * slotSize].toInt() and 0xff) != slot + 1
        }) return null
        return UtilityFraming(header, slots, slotSize,
            bytes.size - header - slots * slotSize)
    }

    data class Report(
        val binary: Member,
        val table: Member,
        val tableClaimsDpsStandard425: Boolean,
        val tableHasReadableTitle: Boolean,
        val tableHasUtilityFileMarker: Boolean,
        val moduleNameMismatch: Boolean,
        val family: Family = Family.LEGACY,
        val utilityFraming: UtilityFraming? = null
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
    private val legacyBinaryName = Regex("""[A-Za-z0-9_]{1,60}_MecToZero\.bin""")
    private val legacyTableName = Regex("""Set_MEC_to_zero_[A-Za-z0-9_]{1,60}\.tbl""")
    private val udsBinaryName = Regex("""SetMecToZero_[A-Za-z0-9_-]{1,60}\.bin""")
    private val udsTableName = Regex("""UDS_SetMecToZero_[A-Za-z0-9_]{1,60}\.tbl""")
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
     * stream. All utility bytes are discarded after bounded structural checks.
     */
    fun inspectPackage(input: InputStream, guard: () -> Unit = {}): Report =
        ZipInputStream(BufferedInputStream(input)).use { zip ->
            var binary: Member? = null
            var table: Member? = null
            var binaryFamily: Family? = null
            var tableFamily: Family? = null
            var utilityFraming: UtilityFraming? = null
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
                val identifiedFamily = when {
                    legacyBinaryName.matches(entry.name) -> Family.LEGACY
                    legacyTableName.matches(entry.name) -> Family.LEGACY
                    udsBinaryName.matches(entry.name) -> Family.UDS
                    udsTableName.matches(entry.name) -> Family.UDS
                    else -> null
                }
                requireNotNull(identifiedFamily) { "Unsupported DPS member name" }
                val isBin = legacyBinaryName.matches(entry.name) ||
                    udsBinaryName.matches(entry.name)
                val isTable = legacyTableName.matches(entry.name) ||
                    udsTableName.matches(entry.name)
                require(isBin != isTable) { "Unsupported DPS member type" }
                require((isBin && binary == null) || (isTable && table == null)) {
                    "Duplicate DPS archive member"
                }
                val max = if (isBin) MAX_BIN_BYTES else MAX_TABLE_BYTES
                val digest = MessageDigest.getInstance("SHA-256")
                val memberBuffer = ByteArrayOutputStream()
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
                    memberBuffer.write(scratch, 0, n)
                }
                require(size > 0) { "Empty DPS member" }
                zip.closeEntry() // includes ZIP CRC validation
                val member = Member(entry.name, size, sha256Hex(digest))
                if (isBin) {
                    binary = member
                    binaryFamily = identifiedFamily
                    utilityFraming = inspectBinaryFraming(memberBuffer.toByteArray())
                } else {
                    table = member
                    tableFamily = identifiedFamily
                    val bytes = memberBuffer.toByteArray()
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
            require(binaryFamily == tableFamily) { "Mixed DPS archive families" }
            val family = requireNotNull(binaryFamily)
            val binaryLabel = when (family) {
                Family.LEGACY -> bin.name.removeSuffix("_MecToZero.bin")
                Family.UDS -> bin.name.removePrefix("SetMecToZero_").removeSuffix(".bin")
            }
            val tableLabel = when (family) {
                Family.LEGACY ->
                    tbl.name.removePrefix("Set_MEC_to_zero_").removeSuffix(".tbl")
                Family.UDS ->
                    tbl.name.removePrefix("UDS_SetMecToZero_").removeSuffix(".tbl")
            }
            Report(bin, tbl, dpsMarker, title, utilityMarker,
                binaryLabel != tableLabel, family, utilityFraming)
        }
}
