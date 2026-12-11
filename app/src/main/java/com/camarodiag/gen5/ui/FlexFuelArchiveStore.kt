package com.camarodiag.gen5.ui

import com.camarodiag.gen5.auth.AccountStorageKeys
import com.camarodiag.gen5.domain.model.VehicleProfile
import com.camarodiag.gen5.data.obd.CalibrationBinaryComparer
import com.camarodiag.gen5.data.obd.CalibrationComparison
import com.camarodiag.gen5.data.obd.CalibrationFileFormat
import com.camarodiag.gen5.data.obd.CalibrationFileInspector
import com.camarodiag.gen5.data.obd.EcuBackupBinaryCorrelation
import com.camarodiag.gen5.data.obd.EcuBackupCoverage
import com.camarodiag.gen5.data.obd.EcuPhysicalBackupInspection
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale

/**
 * Private, offline catalogue of unqualified user-imported binary files.
 * Labels are declarations, not ECU activation evidence. No ECU operations,
 * knowledge publication, network synchronization or automatic backup.
 */
internal class FlexFuelArchiveStore(private val root: File) {
    enum class Role { REFERENCE, GASOLINE, E85, INTERMEDIATE, OTHER }

    data class Scope(val owner: String, val vehicleKey: String) {
        init {
            require(owner.isNotBlank())
            require(vehicleKey.length in 1..256)
        }
    }

    data class Entry(val role: Role, val sha256: String, val size: Long) {
        init {
            require(sha256.matches(Regex("[a-f0-9]{64}")))
            require(size >= 0L)
        }
        val validSize: Boolean get() = size in 1L..MAX_FILE_BYTES.toLong()
        val id: String get() = "${role.name}_$sha256"
    }

    data class Compared(val reference: Entry, val candidate: Entry, val result: CalibrationComparison)

    companion object {
        const val MAX_FILE_BYTES = 32 * 1024 * 1024
        const val MAX_ENTRIES = 12
        private val filename = Regex("([A-Z]+)_([a-f0-9]{64})\\.bin")
        private fun sha(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
            .digest(bytes).joinToString("") { "%02x".format(Locale.ROOT, it.toInt() and 0xFF) }
    }

    private fun ownerFolder(owner: String) = File(root, AccountStorageKeys.garageName(owner))
    private fun folder(scope: Scope) = File(ownerFolder(scope.owner), sha(scope.vehicleKey.toByteArray(Charsets.UTF_8)))
    private fun file(scope: Scope, entry: Entry) = File(folder(scope), entry.id + ".bin")

    @Synchronized
    fun list(scope: Scope): List<Entry> {
        val dir = folder(scope)
        if (!dir.exists()) return emptyList()
        check(dir.isDirectory)
        return checkNotNull(dir.listFiles()).mapNotNull { item ->
            val match = filename.matchEntire(item.name) ?: return@mapNotNull null
            check(item.isFile)
            val role = Role.entries.firstOrNull { it.name == match.groupValues[1] } ?: return@mapNotNull null
            Entry(role, match.groupValues[2], item.length())
        }.sortedWith(compareBy({ it.role.ordinal }, { it.sha256 })).also {
            check(it.size <= MAX_ENTRIES) { "Archive entry limit exceeded" }
        }
    }

    private fun readBounded(input: InputStream, guard: () -> Unit): ByteArray {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            guard()
            val n = input.read(buffer)
            if (n < 0) break
            check(n > 0) { "Invalid binary stream" }
            require(output.size() <= MAX_FILE_BYTES - n) { "File exceeds 32 MiB" }
            output.write(buffer, 0, n)
        }
        guard()
        return output.toByteArray().also { require(it.isNotEmpty()) { "Empty binary" } }
    }

    private fun readVerified(scope: Scope, entry: Entry, guard: () -> Unit): ByteArray {
        val source = file(scope, entry)
        check(entry.validSize && source.isFile && source.length() == entry.size) { "Archived file missing or changed" }
        val bytes = ByteArray(entry.size.toInt())
        source.inputStream().use { input ->
            var offset = 0
            while (offset < bytes.size) {
                guard()
                val n = input.read(bytes, offset, minOf(8192, bytes.size - offset))
                check(n > 0) { "Truncated archived file" }
                offset += n
            }
            check(input.read() == -1) { "Archived file grew during read" }
        }
        check(sha(bytes) == entry.sha256) { "Archived file integrity mismatch" }
        guard()
        return bytes
    }

    @Synchronized
    fun importBinary(scope: Scope, role: Role, displayName: String, input: InputStream, guard: () -> Unit): Entry {
        guard()
        val bytes = readBounded(input, guard)
        val inspection = CalibrationFileInspector.inspect(displayName, bytes)
        require(inspection.valid && inspection.format == CalibrationFileFormat.RAW_BINARY) {
            "Only raw binary files are accepted in this archive"
        }
        return publish(scope, role, bytes, guard)
    }

    /** Explicit import of an external E39/E39A main image only. No addresses,
     * programming permission or physical origin are inferred from the PHZ. */
    @Synchronized
    fun importPhzMain(scope: Scope, role: Role, expectedVin: String, input: InputStream,
        guard: () -> Unit): Entry {
        guard()
        val packageBytes = readBounded(input, guard)
        val extracted = PcmHammerPackageInspection.extractLfxMain(packageBytes, expectedVin, guard)
        return publish(scope, role, extracted.bytes, guard)
    }

    private fun publish(scope: Scope, role: Role, bytes: ByteArray, guard: () -> Unit): Entry {
        guard()
        require(bytes.isNotEmpty() && bytes.size <= MAX_FILE_BYTES)
        val entry = Entry(role, sha(bytes), bytes.size.toLong())
        val existing = list(scope)
        val duplicate = existing.firstOrNull { it.id == entry.id }
        if (duplicate != null) {
            check(duplicate == entry) { "Archived duplicate has changed size" }
            readVerified(scope, duplicate, guard)
            return duplicate
        }
        require(existing.size < MAX_ENTRIES) { "Archive is full" }
        val dir = folder(scope)
        check(dir.isDirectory || dir.mkdirs())
        val destination = file(scope, entry)
        check(!destination.exists()) { "Archive file collision or corruption" }
        val staged = File.createTempFile("staged_", ".tmp", dir)
        try {
            staged.outputStream().use { output ->
                output.write(bytes)
                output.fd.sync()
            }
            guard()
            check(staged.renameTo(destination)) { "Cannot publish local archive file" }
        } finally {
            staged.delete()
        }
        return entry
    }

    @Synchronized
    fun compare(scope: Scope, reference: Entry, candidate: Entry, guard: () -> Unit): Compared {
        require(reference != candidate) { "Select two different archive entries" }
        guard()
        val entries = list(scope)
        require(reference in entries && candidate in entries)
        val first = readVerified(scope, reference, guard)
        val second = readVerified(scope, candidate, guard)
        val result = CalibrationBinaryComparer.compare(first, second)
        guard()
        return Compared(reference, candidate, result)
    }

    @Synchronized
    fun correlate(scope: Scope, entry: Entry, baseAddress: Long, region: EcuBackupCoverage.Region,
        report: EcuPhysicalBackupInspection.Report, guard: () -> Unit): FlexFuelArchiveOutcome.Recovery {
        guard()
        require(entry in list(scope))
        val image = readVerified(scope, entry, guard)
        val result = EcuBackupBinaryCorrelation.compare(image, baseAddress, region, report, guard)
        return FlexFuelArchiveOutcome.Recovery(entry, result)
    }

    @Synchronized
    fun delete(scope: Scope, entry: Entry, guard: () -> Unit) {
        guard()
        require(entry in list(scope))
        guard()
        check(file(scope, entry).delete()) { "Cannot delete local archive file" }
    }

    @Synchronized
    fun deleteOwner(owner: String) {
        require(owner.isNotBlank())
        val dir = ownerFolder(owner)
        check(!dir.exists() || dir.deleteRecursively()) { "Cannot delete private calibration archive" }
    }
}


/** UI token, never serialized or shared. The picker may outlive its originating screen. */
internal data class FlexFuelArchiveContext(
    val scope: FlexFuelArchiveStore.Scope,
    val accountGeneration: Long,
    val contextGeneration: Long,
    val vehicle: VehicleProfile
)

internal data class FlexFuelArchiveState(
    val context: FlexFuelArchiveContext? = null,
    val busy: Boolean = false,
    val entries: List<FlexFuelArchiveStore.Entry> = emptyList(),
    val comparison: FlexFuelArchiveStore.Compared? = null,
    val failed: Boolean = false,
    val recovery: FlexFuelArchiveOutcome.Recovery? = null
)

internal sealed interface FlexFuelArchiveOutcome {
    data class Binary(val comparison: FlexFuelArchiveStore.Compared) : FlexFuelArchiveOutcome
    data class Recovery(val entry: FlexFuelArchiveStore.Entry,
        val result: EcuBackupBinaryCorrelation.Result) : FlexFuelArchiveOutcome
}
