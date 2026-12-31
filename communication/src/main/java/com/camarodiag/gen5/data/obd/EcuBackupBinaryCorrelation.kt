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
        val rows: List<Row>,
        val imageSha256: String,
        val journalSha256: String
    ) {
        val matched: Int get() = rows.count { it.status == Status.MATCH }
        val different: Int get() = rows.count { it.status == Status.DIFFERENT }
        val partial: Int get() = rows.count { it.status == Status.PARTIAL }
        val outside: Int get() = rows.count { it.status == Status.OUTSIDE_IMAGE }
        // Only complete sectors can be compared by their recorded digest.
        // Partial overlaps never count as verified or compared bytes.
        val matchedBytes: Long get() = rows.filter { it.status == Status.MATCH }.sumOf { it.sector.length }
        val differentBytes: Long get() = rows.filter { it.status == Status.DIFFERENT }.sumOf { it.sector.length }
        val comparedBytes: Long get() = matchedBytes + differentBytes
        val untestedImageBytes: Long get() = imageSize.toLong() - comparedBytes
        val allInspectedRegionSectorsMatch: Boolean get() = rows.isNotEmpty() && matched == rows.size
        val entireImageMatchesInspectedBytes: Boolean get() = comparedBytes == imageSize.toLong() &&
            differentBytes == 0L && matchedBytes == imageSize.toLong()
        // Byte coverage does not prove a complete ECU image or valid base address.
        val restoreAuthorized: Boolean get() = false
    }

    fun compare(image: ByteArray, baseAddress: Long, region: EcuBackupCoverage.Region,
        report: EcuPhysicalBackupInspection.Report, guard: () -> Unit = {}): Result {
        require(image.isNotEmpty() && image.size <= 32 * 1024 * 1024)
        require(baseAddress >= 0 && baseAddress <= Long.MAX_VALUE - image.size)
        val snapshot = requireNotNull(report.snapshotSha256)
        val journal = requireNotNull(report.journalSha256)
        val hash = Regex("[0-9a-fA-F]{64}")
        require(report.verified && hash.matches(snapshot) &&
            hash.matches(journal) &&
            report.expectedSectors == report.sectors.size)
        EcuPhysicalBackupInspection.validateRanges(report.sectors)
        require(report.sectors.all { hash.matches(it.sha256) })
        // Reconcile the inspector's recorded byte total with the complete
        // sector inventory before attributing any match.
        require(report.verifiedBytes > 0L && report.sectors.fold(0L) { total, sector ->
            require(sector.length <= Long.MAX_VALUE - total) { "Inspected byte total overflow" }
            total + sector.length
        } == report.verifiedBytes) { "Inspected byte total differs from sector inventory" }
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
        // Bind the receipt to the entire image, including bytes outside the
        // compared sectors, and to the exact inspected journal.
        val imageDigest = MessageDigest.getInstance("SHA-256")
        var imageOffset = 0
        while (imageOffset < image.size) {
            guard()
            val count = minOf(8192, image.size - imageOffset)
            imageDigest.update(image, imageOffset, count)
            imageOffset += count
        }
        val imageHash = imageDigest.digest().joinToString("") {
            "%02x".format(Locale.ROOT, it.toInt() and 255)
        }
        guard()
        return Result(region, baseAddress, image.size, snapshot, rows, imageHash, journal)
    }
}
