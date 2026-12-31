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
    /** Import method only, never proof of ECU origin or calibration authenticity. */
    enum class Origin { RAW_IMPORT, PHZ_MAIN_IMPORT, LEGACY_UNKNOWN }

    data class Scope(val owner: String, val vehicleKey: String) {
        init {
            require(owner.isNotBlank())
            require(vehicleKey.length in 1..256)
        }
    }

    data class Entry(val role: Role, val sha256: String, val size: Long,
        val origin: Origin = Origin.LEGACY_UNKNOWN) {
        init {
            require(sha256.matches(Regex("[a-f0-9]{64}")))
            require(size >= 0L)
        }
        val validSize: Boolean get() = size in 1L..MAX_FILE_BYTES.toLong()
        val id: String get() = "${role.name}_$sha256"
    }

    data class Compared(val reference: Entry, val candidate: Entry, val result: CalibrationComparison,
        val experimentalLayout: com.camarodiag.gen5.knowledge.E39FlexFuelBinaryEvidence.Comparison? = null,
        val alignedLfx2012: com.camarodiag.gen5.data.obd.Lfx2012SegmentEvidence.CrossLengthReport? = null,
        val sameLengthLfx2012: com.camarodiag.gen5.data.obd.Lfx2012SegmentEvidence.Report? = null,
        val crossOsFlexFuel: com.camarodiag.gen5.knowledge.E39FlexFuelBinaryEvidence.CrossOsAnchorReport? = null)
    data class ComparedCohort(val reference:Entry,val candidates:List<Entry>,
        val result:com.camarodiag.gen5.data.obd.CalibrationCohortComparer.Report,
        val experimentalLayouts:List<com.camarodiag.gen5.knowledge.E39FlexFuelBinaryEvidence.Comparison?> =
            List(candidates.size){null}) {
        init { require(experimentalLayouts.size==candidates.size) }
    }
    enum class Integrity { VERIFIED_BYTES, INVALID_SIZE, CHANGED_BYTES, UNREADABLE }
    data class IntegrityRow(val entry:Entry,val status:Integrity)
    data class Audit(val rows:List<IntegrityRow>) {
        val verifiedCount get()=rows.count { it.status==Integrity.VERIFIED_BYTES }
        // Equal content may have multiple operator-assigned roles; never delete automatically.
        val duplicateGroups get()=rows.filter { it.status==Integrity.VERIFIED_BYTES }
            .groupBy { it.entry.sha256 }.values.filter { it.size>1 }.map { group->group.map { it.entry } }
    }

    companion object {
        const val MAX_FILE_BYTES = 32 * 1024 * 1024
        const val MAX_ENTRIES = 12
        private val filename = Regex("([A-Z0-9]+)_([a-f0-9]{64})\\.bin")
        private fun sha(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
            .digest(bytes).joinToString("") { "%02x".format(Locale.ROOT, it.toInt() and 0xFF) }
    }

    private fun ownerFolder(owner: String) = File(root, AccountStorageKeys.garageName(owner))
    private fun folder(scope: Scope) = File(ownerFolder(scope.owner), sha(scope.vehicleKey.toByteArray(Charsets.UTF_8)))
    private fun file(scope: Scope, entry: Entry) = File(folder(scope), entry.id + ".bin")
    private fun originFile(scope: Scope, entry: Entry) = File(folder(scope), entry.id + ".origin")

    private fun readOrigin(scope: Scope, entry: Entry): Origin {
        val marker = originFile(scope, entry)
        if (!marker.isFile || marker.length() !in 1L..32L) return Origin.LEGACY_UNKNOWN
        val value = runCatching { marker.readText(Charsets.UTF_8) }.getOrNull()
        return Origin.entries.firstOrNull { it.name == value } ?: Origin.LEGACY_UNKNOWN
    }

    @Synchronized
    fun list(scope: Scope): List<Entry> {
        val dir = folder(scope)
        if (!dir.exists()) return emptyList()
        check(dir.isDirectory)
        return checkNotNull(dir.listFiles()).mapNotNull { item ->
            val match = filename.matchEntire(item.name) ?: return@mapNotNull null
            check(item.isFile)
            val role = Role.entries.firstOrNull { it.name == match.groupValues[1] } ?: return@mapNotNull null
            val entry = Entry(role, match.groupValues[2], item.length())
            entry.copy(origin = readOrigin(scope, entry))
        }.sortedWith(compareBy({ it.role.ordinal }, { it.sha256 })).also {
            check(it.size <= MAX_ENTRIES) { "Archive entry limit exceeded" }
        }
    }

    private fun readBounded(input: InputStream, guard: () -> Unit): ByteArray =
        com.camarodiag.gen5.knowledge.KnowledgeAssetDownload.readBounded(input,MAX_FILE_BYTES,guard)

    private fun readVerified(scope: Scope, entry: Entry, guard: () -> Unit): ByteArray {
        val source = file(scope, entry)
        check(entry.validSize && source.isFile && source.length() == entry.size) { "Archived file missing or changed" }
        val bytes = ByteArray(entry.size.toInt())
        try {
        val digest=MessageDigest.getInstance("SHA-256")
        source.inputStream().use { input ->
            var offset = 0
            while (offset < bytes.size) {
                guard()
                val n = input.read(bytes, offset, minOf(8192, bytes.size - offset))
                check(n > 0) { "Truncated archived file" }
                digest.update(bytes,offset,n)
                offset += n
            }
            guard()
            check(input.read() == -1) { "Archived file grew during read" }
        }
        guard()
        val actual=digest.digest().joinToString("") { "%02x".format(Locale.ROOT,it.toInt() and 0xFF) }
        check(source.isFile && source.length()==entry.size && actual == entry.sha256) { "Archived file integrity mismatch" }
        guard()
        return bytes
        } catch (e: Throwable) { bytes.fill(0); throw e }
    }

    /** Selection and duplicate admission only need integrity, not a full
     * binary copy. Keep the memory footprint bounded even for 32 MiB images. */
    private fun verifyWithoutCopy(scope: Scope, entry: Entry, guard: () -> Unit) {
        guard()
        val source = file(scope, entry)
        check(entry.validSize && source.isFile && source.length() == entry.size) {
            "Archived file missing or changed"
        }
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(8192)
        try {
            source.inputStream().use { input ->
                var remaining = entry.size
                while (remaining > 0) {
                    guard()
                    val n = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                    check(n > 0) { "Truncated archived file" }
                    digest.update(buffer, 0, n)
                    remaining -= n.toLong()
                }
                check(input.read() == -1) { "Archived file grew during read" }
            }
            guard()
            val hash = digest.digest().joinToString("") {
                "%02x".format(Locale.ROOT, it.toInt() and 0xFF)
            }
            check(source.isFile && source.length() == entry.size && hash == entry.sha256) {
                "Archived file integrity mismatch"
            }
            guard()
        } finally {
            buffer.fill(0)
        }
    }

    @Synchronized
    fun importBinary(scope: Scope, role: Role, displayName: String, input: InputStream, guard: () -> Unit): Entry {
        guard()
        val bytes = readBounded(input, guard)
        try {
            val inspection = CalibrationFileInspector.inspect(displayName, bytes)
            require(inspection.valid && inspection.format == CalibrationFileFormat.RAW_BINARY) {
                "Only raw binary files are accepted in this archive"
            }
            return publish(scope, role, bytes, Origin.RAW_IMPORT, guard)
        } finally { bytes.fill(0) }
    }

    /** Explicit import of an external E39/E39A main image only. No addresses,
     * programming permission or physical origin are inferred from the PHZ. */
    @Synchronized
    fun importPhzMain(scope: Scope, role: Role, expectedVin: String, input: InputStream,
        guard: () -> Unit): Entry {
        guard()
        val packageBytes = readBounded(input, guard)
        try {
            val extracted = PcmHammerPackageInspection.extractLfxMain(packageBytes, expectedVin, guard)
            try { return publish(scope, role, extracted.bytes, Origin.PHZ_MAIN_IMPORT, guard) }
            finally { extracted.bytes.fill(0) }
        } finally { packageBytes.fill(0) }
    }

    private fun publish(scope: Scope, role: Role, bytes: ByteArray, origin: Origin, guard: () -> Unit): Entry {
        guard()
        require(bytes.isNotEmpty() && bytes.size <= MAX_FILE_BYTES)
        val entry = Entry(role, sha(bytes), bytes.size.toLong(), origin)
        val existing = list(scope)
        val duplicate = existing.firstOrNull { it.id == entry.id }
        if (duplicate != null) {
            // Keep the first known import method. A later duplicate cannot
            // retroactively give a legacy file an asserted provenance.
            check(duplicate.size == entry.size) { "Archived duplicate has changed size" }
            verifyWithoutCopy(scope, duplicate, guard)
            return duplicate
        }
        require(existing.size < MAX_ENTRIES) { "Archive is full" }
        val dir = folder(scope)
        check(dir.isDirectory || dir.mkdirs())
        val destination = file(scope, entry)
        check(!destination.exists()) { "Archive file collision or corruption" }
        val staged = File.createTempFile("staged_", ".tmp", dir)
        val marker = originFile(scope, entry)
        var published = false
        try {
            staged.outputStream().use { output ->
                var offset=0
                while(offset<bytes.size) {
                    guard()
                    val count=minOf(8192,bytes.size-offset)
                    output.write(bytes,offset,count)
                    offset+=count
                }
                output.fd.sync()
            }
            guard()
            // Write the small import-method marker first. A crash before binary
            // publication leaves only an ignored sidecar, replaced on next import.
            marker.outputStream().use { output ->
                output.write(origin.name.toByteArray(Charsets.UTF_8))
                output.fd.sync()
            }
            guard()
            // A file removed outside the archive may leave its selection
            // marker behind. Reimporting its bytes is not a new selection.
            if (selectedId(scope) == entry.id) select(scope, null, guard)
            check(staged.renameTo(destination)) { "Cannot publish local archive file" }
            published = true
        } finally {
            staged.delete()
            if (!published) marker.delete()
        }
        return entry
    }

    /** Read-only audit: hash each file with a fixed-size buffer and never
     * infer ECU authenticity from matching local bytes. Cancellation escapes
     * the audit; no partially verified report or file mutation is returned. */
    @Synchronized
    fun audit(scope:Scope,guard:()->Unit):Audit {
        guard()
        val entries=list(scope)
        val rows=entries.map { entry ->
            guard()
            val status=if(!entry.validSize) Integrity.INVALID_SIZE else {
                val source=file(scope,entry)
                val digest=MessageDigest.getInstance("SHA-256")
                val buffer=ByteArray(8192)
                try {
                    var total=0L
                    source.inputStream().use { input ->
                        while(true) {
                            guard()
                            val n=input.read(buffer)
                            if(n<0)break
                            check(n>0) {"Invalid archive stream"}
                            total+=n
                            if(total>entry.size)break
                            digest.update(buffer,0,n)
                        }
                    }
                    guard()
                    val hash=digest.digest().joinToString("") { "%02x".format(Locale.ROOT,it.toInt() and 0xff) }
                    if(total==entry.size && source.isFile && source.length()==entry.size &&
                        hash==entry.sha256) Integrity.VERIFIED_BYTES else Integrity.CHANGED_BYTES
                } catch (_:java.io.IOException) { Integrity.UNREADABLE }
                catch (_:SecurityException) { Integrity.UNREADABLE }
                finally { buffer.fill(0) }
            }
            IntegrityRow(entry,status)
        }
        guard()
        check(list(scope)==entries) {"Archive inventory changed during audit"}
        return Audit(rows)
    }

    data class ExperimentalLayoutRow(val entry:Entry,
        val observation:com.camarodiag.gen5.knowledge.E39FlexFuelBinaryEvidence.LayoutObservation?)
    /** Inspect only unique, size-compatible local files, verified against their
     * archived digest. Unknown layouts are not failures and are never decoded. */
    @Synchronized
    fun auditExperimentalLayouts(scope:Scope,guard:()->Unit):List<ExperimentalLayoutRow> {
        guard()
        val engine=com.camarodiag.gen5.knowledge.E39FlexFuelBinaryEvidence
        val entries=list(scope)
        val rows=entries.filter{it.size==engine.SIZE.toLong()||it.size==engine.SHORT_SIZE.toLong()}
            .distinctBy{it.sha256}.map { entry ->
            guard()
            val bytes=readVerified(scope,entry,guard)
            try {
                ExperimentalLayoutRow(entry,engine.inspectCandidateLayout(bytes,guard))
            } finally { bytes.fill(0) }
        }
        guard()
        check(list(scope)==entries) { "Archive inventory changed during layout audit" }
        return rows
    }

    private fun selectionFile(scope: Scope) = File(folder(scope), "working-selection.txt")

    /** A local work preference only. The ECU is never consulted or changed.
     * An absent/deleted file cannot remain selected. Integrity is checked again
     * before selection, export, comparison or recovery correlation. */
    private fun selectedId(scope: Scope): String? {
        val marker = selectionFile(scope)
        if (!marker.isFile || marker.length() !in 1L..128L) return null
        return runCatching { marker.readText(Charsets.UTF_8) }.getOrNull()
    }

    @Synchronized
    fun selected(scope: Scope, guard:()->Unit = {}): Entry? {
        guard()
        val id = selectedId(scope) ?: return null
        val entry = list(scope).singleOrNull { it.id == id && it.validSize } ?: return null
        // A persisted work preference is not evidence that the file is intact.
        // Leave damaged entries visible for explicit deletion, but do not
        // restore their selection after a restart or archive refresh.
        return try {
            verifyWithoutCopy(scope, entry, guard)
            entry
        } catch (cancelled: java.util.concurrent.CancellationException) {
            throw cancelled
        } catch (_: java.io.IOException) {
            null
        } catch (_: IllegalStateException) {
            null
        }
    }

    @Synchronized
    fun select(scope: Scope, entry: Entry?, guard: () -> Unit) {
        guard()
        val marker = selectionFile(scope)
        if (entry == null) {
            check(!marker.exists() || marker.delete()) { "Cannot clear local selection" }
            return
        }
        require(entry in list(scope))
        verifyWithoutCopy(scope, entry, guard)
        val staged = File.createTempFile("selection_", ".tmp", folder(scope))
        try {
            staged.outputStream().use { output ->
                output.write(entry.id.toByteArray(Charsets.UTF_8))
                output.fd.sync()
            }
            guard()
            java.nio.file.Files.move(staged.toPath(), marker.toPath(),
                java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        } finally {
            staged.delete()
        }
    }

    /** Return a detached, hash-verified copy; callers stage the destination
     * and recheck the account/vehicle scope before publishing it. */
    @Synchronized
    fun exportBytes(scope: Scope, entry: Entry, guard: () -> Unit): ByteArray {
        guard()
        require(entry in list(scope))
        return readVerified(scope, entry, guard)
    }

    @Synchronized
    fun inspectStructure(scope:Scope,entry:Entry,guard:()->Unit):com.camarodiag.gen5.knowledge.KnowledgeBinaryStructure.Report{
        require(entry.size in 1L..com.camarodiag.gen5.knowledge.KnowledgeAssetDownload.MOBILE_MAX.toLong())
        val bytes=exportBytes(scope,entry,guard)
        try{
            return com.camarodiag.gen5.knowledge.KnowledgeBinaryStructure.inspect(bytes,guard)
        }finally{bytes.fill(0)}
    }

    @Synchronized
    fun compareCohort(scope:Scope,reference:Entry,candidates:List<Entry>,guard:()->Unit):ComparedCohort{
        guard()
        val engine=com.camarodiag.gen5.data.obd.CalibrationCohortComparer
        // Freeze the selection before invoking callbacks. A mutable caller
        // list must not change the labels of the binaries actually compared.
        val requested=candidates.toList()
        require(requested.size in engine.MIN_CANDIDATES..engine.MAX_CANDIDATES)
        val selected=listOf(reference)+requested
        require(selected.map{it.sha256}.distinct().size==selected.size)
        require(reference.size in 1L..engine.MAX_FILE_BYTES.toLong()&&selected.all{it.size==reference.size})
        val entries=list(scope)
        require(selected.all{it in entries})
        val buffers=mutableListOf<ByteArray>()
        try{
            for(entry in selected){guard();buffers.add(exportBytes(scope,entry,guard))}
            val result=engine.compare(buffers.first(),buffers.drop(1),guard)
            val experimental=buffers.drop(1).map { candidate ->
                guard()
                com.camarodiag.gen5.knowledge.E39FlexFuelBinaryEvidence
                    .compareCandidateLayout(buffers.first(),candidate,guard)
            }
            guard()
            return ComparedCohort(reference,requested,result,experimental)
        }finally{buffers.forEach{it.fill(0)}}
    }

    @Synchronized
    fun compare(scope: Scope, reference: Entry, candidate: Entry, guard: () -> Unit): Compared {
        require(reference != candidate) { "Select two different archive entries" }
        guard()
        val entries = list(scope)
        require(reference in entries && candidate in entries)
        val first = readVerified(scope, reference, guard)
        try {
            val second = readVerified(scope, candidate, guard)
            try {
                val result = CalibrationBinaryComparer.compare(first, second, guard)
                val experimental = com.camarodiag.gen5.knowledge.E39FlexFuelBinaryEvidence
                    .compareCandidateLayout(first, second, guard)
                guard()
                val aligned = com.camarodiag.gen5.data.obd.Lfx2012SegmentEvidence
                    .compareCrossLength(first, second, guard)
                guard()
                val sameLength = com.camarodiag.gen5.data.obd.Lfx2012SegmentEvidence
                    .compare(first, second, guard)
                if (sameLength != null) {
                    check(sameLength.precalibrationDifferentBytes.toLong() +
                        sameLength.namedSegments.sumOf { it.changedBytes } == result.changedBytes)
                    check(experimental != null &&
                        sameLength.experimentalWindowDifferentBytes == experimental.parameterChanges.size)
                }
                guard()
                val crossOs = com.camarodiag.gen5.knowledge.E39FlexFuelBinaryEvidence
                    .compareCrossOsAnchors(first, second, guard)
                guard()
                return Compared(reference, candidate, result, experimental, aligned, sameLength, crossOs)
            } finally { second.fill(0) }
        } finally { first.fill(0) }
    }

    @Synchronized
    fun correlate(scope: Scope, entry: Entry, baseAddress: Long, region: EcuBackupCoverage.Region,
        report: EcuPhysicalBackupInspection.Report, guard: () -> Unit): FlexFuelArchiveOutcome.Recovery {
        guard()
        require(entry in list(scope))
        val image = readVerified(scope, entry, guard)
        try {
            val result = EcuBackupBinaryCorrelation.compare(image, baseAddress, region, report, guard)
            guard()
            return FlexFuelArchiveOutcome.Recovery(entry, result)
        } finally { image.fill(0) }
    }

    @Synchronized
    fun delete(scope: Scope, entry: Entry, guard: () -> Unit) {
        guard()
        require(entry in list(scope))
        guard()
        // Clear the preference before deleting its target. A failed deletion
        // leaves an unselected file, never a dangling active work selection.
        if (selectedId(scope) == entry.id) select(scope, null, guard)
        // Clearing the persisted work selection is itself a mutation. If the
        // account/vehicle context is invalidated while it is being cleared,
        // leave the archived bytes intact and unselected rather than allowing
        // the stale delete request to continue.
        guard()
        check(file(scope, entry).delete()) { "Cannot delete local archive file" }
        // Once the binary is removed, finish sidecar cleanup even if the
        // caller is cancelled; otherwise an orphaned provenance marker remains.
        originFile(scope, entry).delete()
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
    val recovery: FlexFuelArchiveOutcome.Recovery? = null,
    val workingSelection: FlexFuelArchiveStore.Entry? = null,
    val exportedPath: String? = null,
    val canCancel: Boolean = false,
    val cancelled: Boolean = false,
    val integrityAudit: FlexFuelArchiveStore.Audit? = null,
    val identification:FlexFuelArchiveOutcome.Identification?=null,
    val catalogueComparison:FlexFuelArchiveOutcome.CatalogueComparison?=null,
    val catalogueDetail:FlexFuelArchiveOutcome.CatalogueDetail?=null,
    val structure:FlexFuelArchiveOutcome.Structure?=null,
    val corroboration:FlexFuelArchiveOutcome.Corroboration?=null,
    val cohort:FlexFuelArchiveStore.ComparedCohort?=null
)

internal sealed interface FlexFuelArchiveOutcome {
    data class Binary(val comparison: FlexFuelArchiveStore.Compared, val receiptPath: String? = null) : FlexFuelArchiveOutcome
    data class Identification(val entry:FlexFuelArchiveStore.Entry,
        val corpus:com.camarodiag.gen5.knowledge.KnowledgeCorpus,
        val report:com.camarodiag.gen5.knowledge.FlexFuelArchiveKnowledge.Report):FlexFuelArchiveOutcome
    data class CatalogueComparison(val entry:FlexFuelArchiveStore.Entry,
        val corpus:com.camarodiag.gen5.knowledge.KnowledgeCorpus,val family:String,
        val report:com.camarodiag.gen5.knowledge.KnowledgeAssetCandidates.Report):FlexFuelArchiveOutcome
    data class CatalogueDetail(val batch:CatalogueComparison,
        val lead:com.camarodiag.gen5.knowledge.KnowledgeAssetAnalysis.ComparisonCandidate,
        val evidence:com.camarodiag.gen5.knowledge.KnowledgeAssetChatEvidence.Comparison):FlexFuelArchiveOutcome
    data class Structure(val entry:FlexFuelArchiveStore.Entry,
        val report:com.camarodiag.gen5.knowledge.KnowledgeBinaryStructure.Report):FlexFuelArchiveOutcome
    data class Corroboration(val entry:FlexFuelArchiveStore.Entry,
        val corpus:com.camarodiag.gen5.knowledge.KnowledgeCorpus,
        val selection:com.camarodiag.gen5.knowledge.KnowledgeTableCorroboration.Selection,
        val result:com.camarodiag.gen5.knowledge.KnowledgeTableCorroboration.Result):FlexFuelArchiveOutcome
    data class Cohort(val comparison:FlexFuelArchiveStore.ComparedCohort,val receiptPath:String?=null):FlexFuelArchiveOutcome
    data class Integrity(val audit: FlexFuelArchiveStore.Audit) : FlexFuelArchiveOutcome
    data class Exported(val path: String) : FlexFuelArchiveOutcome
    data class Recovery(val entry: FlexFuelArchiveStore.Entry,
        val result: EcuBackupBinaryCorrelation.Result, val receiptPath: String? = null) : FlexFuelArchiveOutcome
}
