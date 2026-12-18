package com.camarodiag.gen5.ui

import com.camarodiag.gen5.data.obd.EcuBackupBinaryCorrelation
import com.camarodiag.gen5.data.obd.EcuPhysicalBackupInspection
import org.json.JSONArray
import org.json.JSONObject

/** Local comparison receipt, not a backup, signature, or restore authorization.
 * Deliberately excludes VIN, account identifiers, filenames and source paths. */
internal object FlexFuelRecoveryReceipt {
    fun encode(outcome: FlexFuelArchiveOutcome.Recovery, report: EcuPhysicalBackupInspection.Report,
        capturedAtMillis: Long): JSONObject {
        val entry = outcome.entry
        val result = outcome.result
        require(capturedAtMillis > 0 && report.verified &&
            report.snapshotSha256 == result.snapshotSha256 &&
            report.journalSha256 == result.journalSha256 &&
            entry.sha256 == result.imageSha256 &&
            report.journalSha256?.matches(Regex("[a-fA-F0-9]{64}")) == true &&
            result.imageSize.toLong() == entry.size &&
            result.rows.map { it.sector } == report.sectors.filter { it.region == result.region }.sortedBy { it.address })
        // Reconcile geometry before exporting byte coverage. A malformed
        // result must never turn a partial sector into a complete match.
        require(result.imageSize in 1..32 * 1024 * 1024 &&
            result.baseAddress in 0L..(Long.MAX_VALUE - result.imageSize) &&
            result.rows.isNotEmpty())
        val hash = Regex("[a-fA-F0-9]{64}")
        require(hash.matches(result.snapshotSha256) && hash.matches(result.imageSha256))
        val end = result.baseAddress + result.imageSize
        var previousEnd = 0L
        for (row in result.rows) {
            val sector = row.sector
            require(sector.address >= previousEnd && sector.length > 0 &&
                sector.address <= Long.MAX_VALUE - sector.length && hash.matches(sector.sha256))
            val sectorEnd = sector.address + sector.length
            previousEnd = sectorEnd
            val outside = sectorEnd <= result.baseAddress || sector.address >= end
            val complete = !outside && sector.address >= result.baseAddress && sectorEnd <= end
            require(when (row.status) {
                EcuBackupBinaryCorrelation.Status.OUTSIDE_IMAGE -> outside
                EcuBackupBinaryCorrelation.Status.PARTIAL -> !outside && !complete
                EcuBackupBinaryCorrelation.Status.MATCH, EcuBackupBinaryCorrelation.Status.DIFFERENT -> complete
            })
        }
        require(result.comparedBytes in 0L..result.imageSize.toLong())
        return JSONObject()
            .put("schema", "camarodiag-flexfuel-recovery-comparison-v1")
            .put("capturedAtMillis", capturedAtMillis)
            .put("scope", "OFFLINE_DECLARED_ADDRESS_ONLY")
            .put("imageSha256", result.imageSha256)
            .put("imageSize", entry.size)
            .put("declaredRole", entry.role.name)
            .put("importMethod", entry.origin.name)
            .put("snapshotSha256", result.snapshotSha256)
            .put("journalSha256", result.journalSha256)
            .put("region", result.region.name)
            .put("declaredBaseAddress", result.baseAddress)
            .put("matchedBytes", result.matchedBytes)
            .put("differentBytes", result.differentBytes)
            .put("untestedImageBytes", result.untestedImageBytes)
            .put("entireImageMatchesInspectedBytes", result.entireImageMatchesInspectedBytes)
            .put("restoreAuthorized", false)
            .put("oemMemoryMapVerified", false)
            .put("physicalProgrammingVerified", false)
            .put("flexFuelActivationVerified", false)
            .put("sectors", JSONArray().apply {
                result.rows.forEach { row ->
                    put(JSONObject().put("address", row.sector.address)
                        .put("length", row.sector.length)
                        .put("sha256", row.sector.sha256)
                        .put("status", row.status.name))
                }
            })
    }
}
