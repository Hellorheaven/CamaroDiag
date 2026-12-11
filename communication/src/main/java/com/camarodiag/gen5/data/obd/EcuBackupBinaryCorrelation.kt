package com.camarodiag.gen5.data.obd

import java.security.MessageDigest
import java.util.Locale

/**
 * Offline comparison of a user-declared image address range with independently
 * inspected original sector bytes. Matching hashes do not validate the declared
 * base address, the ECU memory map, image completeness or a restore procedure.
 */
object EcuBackupBinaryCorrelation {
    enum class Status { MATCH, DIFFERENT, PARTIAL, OUTSIDE_IMAGE }
    data class Row(val sector: EcuPhysicalBackupInspection.Sector, val status: Status)
    data class Result(
        val region: EcuBackupCoverage.Region,
        val baseAddress: Long,
        val imageSize: Int,
        val snapshotSha256: String,
        val rows: List<Row>
    ) {
        val matched: Int get() = rows.count { it.status == Status.MATCH }
        val allInspectedRegionSectorsMatch: Boolean get() = rows.isNotEmpty() && matched == rows.size
        val restoreAuthorized: Boolean get() = false
    }

    fun compare(image: ByteArray, baseAddress: Long, region: EcuBackupCoverage.Region,
        report: EcuPhysicalBackupInspection.Report, guard: () -> Unit = {}): Result {
        require(image.isNotEmpty() && image.size <= 32 * 1024 * 1024)
        require(baseAddress >= 0 && baseAddress <= Long.MAX_VALUE - image.size)
        val snapshot = requireNotNull(report.snapshotSha256)
        val hash = Regex("[0-9a-fA-F]{64}")
        require(report.verified && hash.matches(snapshot) &&
            report.journalSha256?.let(hash::matches) == true &&
            report.expectedSectors == report.sectors.size)
        EcuPhysicalBackupInspection.validateRanges(report.sectors)
        require(report.sectors.all { hash.matches(it.sha256) })
        val end = baseAddress + image.size
        val sectors = report.sectors.filter { it.region == region }.sortedBy { it.address }
        require(sectors.isNotEmpty()) { "No inspected sectors in selected region" }
        val rows = sectors.map { sector ->
            guard()
            val sectorEnd = sector.address + sector.length
            val status = when {
                sectorEnd <= baseAddress || sector.address >= end -> Status.OUTSIDE_IMAGE
                sector.address < baseAddress || sectorEnd > end -> Status.PARTIAL
                else -> {
                    val digest = MessageDigest.getInstance("SHA-256")
                    var offset = (sector.address - baseAddress).toInt()
                    var remaining = sector.length.toInt()
                    while (remaining > 0) {
                        guard()
                        val size = minOf(remaining, 8192)
                        digest.update(image, offset, size)
                        offset += size
                        remaining -= size
                    }
                    val actual = digest.digest().joinToString("") {
                        "%02x".format(Locale.ROOT, it.toInt() and 255)
                    }
                    if (actual.equals(sector.sha256, true)) Status.MATCH else Status.DIFFERENT
                }
            }
            Row(sector, status)
        }
        guard()
        return Result(region, baseAddress, image.size, snapshot, rows)
    }
}
