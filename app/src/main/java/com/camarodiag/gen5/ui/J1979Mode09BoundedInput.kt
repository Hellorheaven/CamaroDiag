package com.camarodiag.gen5.ui

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

/**
 * Bounded byte-for-byte SAF evidence import. ContentResolver streams are
 * untrusted providers: repeated zero-byte reads must not hang the UI forever,
 * and evidence larger than 64 KiB must never be buffered or verified.
 */
internal object J1979Mode09BoundedInput {
    private const val MAX_BYTES = 64 * 1024
    private const val MAX_EMPTY_READS = 8

    fun read(source: InputStream): ByteArray {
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
            if (length > MAX_BYTES - result.size())
                throw IOException("Mode 09 evidence exceeds the 64 KiB bound")
            result.write(buffer, 0, length)
        }
        if (result.size() < 2)
            throw IOException("Incomplete Mode 09 evidence document")
        return result.toByteArray()
    }
}
