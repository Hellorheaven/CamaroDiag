package com.camarodiag.gen5.ui

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

/**
 * Bounded byte-for-byte SAF evidence import. ContentResolver streams are
 * untrusted providers: repeated zero-byte reads must not hang the UI forever,
 * and each caller chooses a bounded report size (64 KiB by default).
 */
internal object J1979Mode09BoundedInput {
    private const val MAX_BYTES = 64 * 1024
    private const val MAX_EMPTY_READS = 8

    fun read(source: InputStream, maximumBytes:Int=MAX_BYTES): ByteArray {
        require(maximumBytes in 2..J1979Mode06PortableReview.MAX_CAMPAIGN_BYTES)
        val result = ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        var emptyReads = 0
        while (true) {
            val length = source.read(buffer)
            if (length < 0) break
            if (length == 0) {
                if (++emptyReads >= MAX_EMPTY_READS)
                    throw IOException("Mode 09 evidence provider made no progress")
                continue
            }
            emptyReads = 0
            if (length > maximumBytes - result.size())
                throw IOException("Evidence exceeds the configured byte bound")
            result.write(buffer, 0, length)
        }
        if (result.size() < 2)
            throw IOException("Incomplete Mode 09 evidence document")
        return result.toByteArray()
    }
}
