package com.camarodiag.gen5.data.obd

data class CalibrationDiffRange(
    val startOffset: Long,
    val endOffsetInclusive: Long
) {
    val changedBytes: Long get() = endOffsetInclusive - startOffset + 1
}

/** Fixed-size positional statistics, not an ECU memory map or table definition. */
data class CalibrationDifferenceDistribution(
    val comparedBlocks: Int,
    val changedBlocks: Int,
    val longestChangedRun: Long,
    val maxChangedBytesInBlock: Int
) {
    companion object { const val BLOCK_BYTES = 4096 }
}

data class CalibrationComparison(
    val referenceSize: Long,
    val modifiedSize: Long,
    val comparedBytes: Long,
    val changedBytes: Long,
    val appendedBytes: Long,
    val missingBytes: Long,
    val changedRanges: List<CalibrationDiffRange>,
    val omittedRangeCount: Int,
    val distribution: CalibrationDifferenceDistribution? = null
) {
    val identical: Boolean get() = changedBytes == 0L && appendedBytes == 0L && missingBytes == 0L
}

/**
 * Compares two local binary images. It reports byte offsets only and never
 * modifies either file or claims that a changed image is safe to flash.
 */
object CalibrationBinaryComparer {

    private const val MAX_REPORTED_RANGES = 500

    fun compare(reference: ByteArray, modified: ByteArray, guard: () -> Unit = {}): CalibrationComparison {
        guard()
        val compared = minOf(reference.size, modified.size)
        var changedBytes = 0L
        val ranges = mutableListOf<CalibrationDiffRange>()
        var activeStart = -1
        var omittedRanges = 0
        var longestRun=0L
        var changedBlocks=0
        var changedInBlock=0
        var maxChangedInBlock=0
        val blockSize=CalibrationDifferenceDistribution.BLOCK_BYTES
        fun closeBlock(){
            if(changedInBlock>0)changedBlocks++
            maxChangedInBlock=maxOf(maxChangedInBlock,changedInBlock)
            changedInBlock=0
        }
        fun closeRange(end: Int) {
            longestRun=maxOf(longestRun,end.toLong()-activeStart+1)
            if (ranges.size < MAX_REPORTED_RANGES) {
                ranges += CalibrationDiffRange(activeStart.toLong(), end.toLong())
            } else {
                omittedRanges++
            }
            activeStart = -1
        }

        for (index in 0 until compared) {
            if (index % 8192 == 0) guard()
            if(index>0&&index%blockSize==0)closeBlock()
            val changed = reference[index] != modified[index]
            if (changed) {
                changedBytes++
                changedInBlock++
                if (activeStart < 0) activeStart = index
            } else if (activeStart >= 0) {
                closeRange(index - 1)
            }
        }
        if (activeStart >= 0) {
            closeRange(compared - 1)
        }

        if(compared>0)closeBlock()
        val comparedBlocks=if(compared==0)0 else (compared-1)/blockSize+1
        val appended = (modified.size - compared).coerceAtLeast(0).toLong()
        val missing = (reference.size - compared).coerceAtLeast(0).toLong()
        guard()
        return CalibrationComparison(
            referenceSize = reference.size.toLong(),
            modifiedSize = modified.size.toLong(),
            comparedBytes = compared.toLong(),
            changedBytes = changedBytes,
            appendedBytes = appended,
            missingBytes = missing,
            changedRanges = ranges.toList(),
            omittedRangeCount = omittedRanges,
            distribution = CalibrationDifferenceDistribution(comparedBlocks,changedBlocks,longestRun,maxChangedInBlock)
        )
    }
}
