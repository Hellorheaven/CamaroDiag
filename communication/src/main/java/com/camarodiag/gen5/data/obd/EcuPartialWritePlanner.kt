package com.camarodiag.gen5.data.obd

/**
 * Offline preview of changed bytes and affected flash erase sectors.
 *
 * It never writes to a controller. Sector geometry must be supplied from an
 * independently verified, ECU-specific memory map before ANY physical use.
 * A computed SHA-256 is not an OEM calibration checksum.
 */
object EcuPartialWritePlanner {
    data class Range(val start: Long, val endExclusive: Long)

    data class Layout(
        val regionStartAddress: Long,
        val regionSize: Long,
        val eraseBlockBytes: Int,
        val programBlockBytes: Int,
        val protectedRanges: List<Range> = emptyList(),
        val mapVerifiedForTargetEcu: Boolean = false
    )

    data class Sector(
        val absoluteAddress: Long,
        val changedBytes: Int,
        val originalSha256: String,
        val updatedSha256: String,
        /** Entire original sector, including neighboring bytes that must be preserved. */
        val originalBytes: ByteArray,
        /** Entire sector as it would appear after applying only the compared changes. */
        val patchedBytes: ByteArray
    )

    data class Preview(
        val changedBytes: Long,
        val affectedSectors: List<Sector>,
        val memoryMapVerified: Boolean,
        val hardwareWritePermitted: Boolean = false
    )

    fun preview(layout: Layout, original: ByteArray, modified: ByteArray, guard: () -> Unit = {}): Preview {
        require(original.isNotEmpty() && original.size == modified.size) {
            "Offline sector planning requires equal-size, nonempty original and modified images."
        }
        require(layout.regionSize == original.size.toLong()) {
            "Both files must match the declared memory region exactly."
        }
        require(layout.regionStartAddress >= 0 &&
            layout.regionStartAddress <= Long.MAX_VALUE - layout.regionSize
        ) { "Invalid or overflowing ECU memory range." }
        require(layout.eraseBlockBytes > 0 && layout.programBlockBytes > 0 &&
            layout.eraseBlockBytes % layout.programBlockBytes == 0
        ) { "Programming units must divide a positive erase-sector size." }
        require(layout.regionStartAddress % layout.eraseBlockBytes == 0L &&
            layout.regionSize % layout.eraseBlockBytes == 0L
        ) { "Region boundaries must align with complete erase sectors." }
        val protected = layout.protectedRanges
        require(protected.all {
            it.start >= layout.regionStartAddress &&
                it.endExclusive <= layout.regionStartAddress + layout.regionSize &&
                it.endExclusive > it.start
        }) { "Invalid protected-region bounds." }

        val changedBySector = sortedMapOf<Int, Int>()
        for (offset in original.indices) {
            if (offset % 8192 == 0) guard()
            if (original[offset] == modified[offset]) continue
            val address = layout.regionStartAddress + offset.toLong()
            require(protected.none { address >= it.start && address < it.endExclusive }) {
                "Patch would touch protected ECU memory."
            }
            val sector = offset / layout.eraseBlockBytes
            changedBySector[sector] = (changedBySector[sector] ?: 0) + 1
        }
        val sectors = mutableListOf<Sector>()
        try {
            changedBySector.forEach { (index, count) ->
                guard()
                val start = index * layout.eraseBlockBytes
                val finish = start + layout.eraseBlockBytes
                val eraseStart = layout.regionStartAddress + start.toLong()
                val eraseEnd = layout.regionStartAddress + finish.toLong()
                // A sector containing protected bytes must never be erased, even
                // when the changed byte itself is outside the protected interval.
                require(protected.none {
                    it.start < eraseEnd && it.endExclusive > eraseStart
                }) { "Erase-sector operation would affect protected ECU memory." }
                val before = original.copyOfRange(start, finish)
                val after = modified.copyOfRange(start, finish)
                try {
                    sectors += Sector(
                        absoluteAddress = layout.regionStartAddress + start.toLong(),
                        changedBytes = count,
                        originalSha256 = EcuBenchExpertPlan.sha256Hex(before),
                        updatedSha256 = EcuBenchExpertPlan.sha256Hex(after),
                        originalBytes = before,
                        patchedBytes = after
                    )
                } catch (error: Throwable) {
                    before.fill(0)
                    after.fill(0)
                    throw error
                }
            }
            guard()
            return Preview(
                changedBytes = changedBySector.values.sumOf(Int::toLong),
                affectedSectors = sectors.toList(),
                memoryMapVerified = layout.mapVerifiedForTargetEcu
            )
        } catch (error: Throwable) {
            // If planning aborts after constructing earlier sectors, erase
            // their private full-sector snapshots before propagating failure.
            sectors.forEach { sector ->
                sector.originalBytes.fill(0)
                sector.patchedBytes.fill(0)
            }
            throw error
        }
    }
}
