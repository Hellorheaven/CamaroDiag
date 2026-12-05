package com.camarodiag.gen5.ui

import android.content.Context
import android.util.AtomicFile
import com.camarodiag.gen5.auth.AccountStorageKeys
import com.camarodiag.gen5.mileageaudit.MileageAuditEngine
import com.camarodiag.gen5.mileageaudit.MileageHistoryCodec
import java.io.File

/**
 * Private on-device storage, excluded from Android backup. Neither Firebase
 * nor the selected report export directory receives these local captures.
 * Read/write/delete are serialized and never cross UID or VIN boundaries.
 */
internal class MileageHistoryStore(context: Context) {
    private val root = File(context.noBackupFilesDir, "mileage-history-v1")

    private fun directory(owner: String): File {
        require(owner.isNotBlank())
        return File(root, AccountStorageKeys.garageName(owner))
    }

    private fun file(owner: String, vin: String): AtomicFile {
        require(vin.matches(Regex("[A-HJ-NPR-Z0-9]{17}")))
        return AtomicFile(File(directory(owner), "$vin.bin"))
    }

    @Synchronized
    fun load(owner: String, vin: String): List<MileageAuditEngine.Exploration> {
        val history = file(owner, vin)
        if (!history.baseFile.exists() && !File(history.baseFile.path + ".bak").exists())
            return emptyList()
        val bytes = history.openRead().use { input ->
            val size = input.channel.size()
            require(size in 1L..MileageHistoryCodec.MAX_BYTES.toLong()) { "Invalid mileage history size" }
            val buffer = ByteArray(size.toInt())
            var offset = 0
            while (offset < buffer.size) {
                val n = input.read(buffer, offset, buffer.size - offset)
                check(n > 0) { "Truncated mileage history" }
                offset += n
            }
            check(input.read() == -1) { "Unexpected mileage history bytes" }
            buffer
        }
        return MileageHistoryCodec.decode(vin, bytes)
    }

    @Synchronized
    fun append(owner: String, report: MileageAuditEngine.Exploration,
        retained: List<MileageAuditEngine.Exploration>, requireCurrent: () -> Unit): List<MileageAuditEngine.Exploration> {
        requireCurrent()
        val vin = report.plan.vin
        val previous = load(owner, vin)
        // Retry any memory-only captures from an earlier failed local save.
        // Never overwrite a corrupt existing file with an incomplete history.
        val merged = (retained + previous).distinctBy { it.startedAtMs to it.plan.route }
            .sortedBy { it.startedAtMs }.takeLast(MileageHistoryCodec.MAX_PASSES)
        val next = MileageHistoryCodec.append(vin, merged, report)
        val bytes = MileageHistoryCodec.encode(vin, next)
        requireCurrent()
        val folder = directory(owner)
        check(folder.isDirectory || folder.mkdirs()) { "Cannot create private mileage history" }
        val destination = file(owner, vin)
        val stream = destination.startWrite()
        try {
            stream.write(bytes)
            // Do not publish a result for a superseded vehicle or account.
            requireCurrent()
            destination.finishWrite(stream)
        } catch (failure: Exception) {
            destination.failWrite(stream)
            throw failure
        }
        return next
    }

    @Synchronized
    fun deleteOwner(owner: String) {
        val folder = directory(owner)
        check(!folder.exists() || folder.deleteRecursively()) { "Cannot remove private mileage history" }
    }
}
