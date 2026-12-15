package com.camarodiag.gen5.ui

import com.camarodiag.gen5.data.obd.CanConsoleEventJournalWriter
import java.io.File
import java.security.MessageDigest

/**
 * Private, per-console-session on-disk event journal.
 *
 * A new journal is created lazily on the first event. Snapshot is valid only
 * while the generation/count remain unchanged; the export worker must recheck
 * both before publishing an output. Clear/account/vehicle changes discard it.
 */
internal class CanConsoleEventJournalStore(private val directory: File) {
    data class Snapshot(
        val file: File,
        val generation: Long,
        val eventCount: Long,
        val sizeBytes: Long,
        val sha256: String
    )

    private var archive: File? = null
    private var writer: CanConsoleEventJournalWriter? = null
    private var failed = false
    private var disposed = false
    private var generation = 0L
    // Unlike the export revision, this token changes only when the
    // journal is discarded. Old transport callbacks cannot append to a
    // new account/vehicle journal after reset.
    private var sessionGeneration = 0L
    private var committedSizeBytes = 0L

    @Synchronized
    fun sessionToken():Long = sessionGeneration

    @Synchronized
    fun appendForSession(token:Long,events:List<CanConsoleHistoryEntry>):Boolean {
        if(disposed||token!=sessionGeneration)return false
        append(events)
        return true
    }

    @Synchronized
    fun append(events: List<CanConsoleHistoryEntry>) {
        if (events.isEmpty()) return
        check(!disposed) { "Console event journal already disposed" }
        check(!failed) { "Console event journal previously failed" }
        try {
            // A deleted/renamed file can still accept writes through an open
            // descriptor on some filesystems; never keep an unexportable journal.
            if (writer != null) {
                check(archive?.isFile == true &&
                    archive?.length() == committedSizeBytes) {
                    "Console event journal file changed during capture"
                }
            }
            if (writer == null) {
                val file = File.createTempFile("camarodiag-console-events-", ".csv", directory)
                try {
                    writer = CanConsoleEventJournalWriter(file.bufferedWriter(Charsets.UTF_8))
                    archive = file
                } catch (error: Exception) {
                    file.delete()
                    throw error
                }
            }
            val target = checkNotNull(writer)
            for (event in events) {
                val direction = CanConsoleEventJournalWriter.Direction.valueOf(event.direction)
                target.append(event.timestampMillis, direction, event.succeeded, event.content)
            }
            // Do not retain the only event copy in a volatile in-memory writer buffer.
            target.flush()
            committedSizeBytes = checkNotNull(archive).length()
            check(committedSizeBytes > 0L) { "Console journal flush produced an empty file" }
            generation++
        } catch (error: Exception) {
            failed = true
            throw error
        }
    }

    // Capture only metadata under the journal lock. Hashing a long capture
    // must not hold up append(), reset(), stop or cheap UI capability checks.
    fun snapshot(): Snapshot? {
        val candidate = synchronized(this) {
            if (failed || disposed) return null
            val target = writer ?: return null
            try {
                target.flush()
            } catch (_: Exception) {
                failed = true
                return null
            }
            val file = archive ?: return null
            val metadata = Snapshot(file, generation, target.eventCount, committedSizeBytes, "")
            if (!matchesLocked(metadata)) return null
            metadata
        }
        val digest = digestOrInvalidate(candidate) ?: return null
        return synchronized(this) {
            if (matchesLocked(candidate)) candidate.copy(sha256 = digest) else null
        }
    }

    /** Must be called under the lock. A stale snapshot is not a failure of
     * the replacement session; corruption within the current revision is. */
    private fun matchesLocked(snapshot: Snapshot): Boolean {
        if (failed || disposed || archive != snapshot.file ||
            generation != snapshot.generation ||
            writer?.eventCount != snapshot.eventCount
        ) return false
        if (!snapshot.file.isFile || snapshot.sizeBytes <= 0L ||
            snapshot.sizeBytes != committedSizeBytes ||
            snapshot.file.length() != snapshot.sizeBytes
        ) {
            failed = true
            return false
        }
        return true
    }

    private fun digestOrInvalidate(snapshot: Snapshot): String? =
        try {
            sha256(snapshot.file)
        } catch (_: Exception) {
            synchronized(this) {
                // A concurrent reset or append may have invalidated this
                // revision while IO was running. Never poison its successor.
                if (matchesLocked(snapshot)) failed = true
            }
            null
        }

    /** Check the exact bytes without retaining the journal lock during IO.
     * A concurrent append/reset makes this export stale, not current. */
    fun isCurrent(snapshot: Snapshot): Boolean {
        synchronized(this) {
            if (!matchesLocked(snapshot)) return false
        }
        val digest = digestOrInvalidate(snapshot) ?: return false
        return synchronized(this) {
            if (!matchesLocked(snapshot)) false
            else (digest == snapshot.sha256).also { valid ->
                if (!valid) failed = true
            }
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (count > 0) digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    /**
     * Cheap, lock-protected revision marker captured by the UI before it queues
     * an export. SHA-256 of a multi-hour journal is computed on Dispatchers.IO,
     * then checked against this marker so the export cannot silently pick up
     * events written after the user pressed Export.
     */
    @Synchronized
    fun revision(): Long = generation

    /** Cheap UI capability check; snapshot() performs the final file flush. */
    @Synchronized
    fun isAvailable(): Boolean =
        !failed && !disposed && writer != null && committedSizeBytes > 0L &&
            archive?.isFile == true && archive?.length() == committedSizeBytes

    @Synchronized
    fun hasFailed(): Boolean = failed || disposed

    @Synchronized
    fun reset() {
        if (disposed) return
        releaseFile()
    }

    /** Irreversible on ViewModel destruction: canceled workers cannot resurrect a file. */
    @Synchronized
    fun dispose() {
        if (disposed) return
        disposed = true
        releaseFile()
    }

    private fun releaseFile() {
        val old = archive
        try {
            writer?.close()
        } catch (_: Exception) {
            // Teardown must always discard the prior session even if the
            // wrapped writer fails during flush or close.
        } finally {
            writer = null
            archive = null
            committedSizeBytes = 0L
            failed = false
            generation++
            sessionGeneration++
            old?.delete()
        }
    }
}
