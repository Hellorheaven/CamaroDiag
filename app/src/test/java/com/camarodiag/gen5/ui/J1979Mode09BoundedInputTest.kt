package com.camarodiag.gen5.ui

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream

class J1979Mode09BoundedInputTest {
    private fun rejected(input: InputStream) {
        try {
            J1979Mode09BoundedInput.read(input)
            fail("Untrusted Mode 09 evidence should not have been read")
        } catch (_: IOException) {
            // Failure occurs before downstream JSON replay or ECU access.
        }
    }

    @Test fun exactLimitAndRawBytes() {
        val exact = ByteArray(64 * 1024) { (it % 256).toByte() }
        assertArrayEquals(exact, J1979Mode09BoundedInput.read(
            ByteArrayInputStream(exact)))
        assertArrayEquals(byteArrayOf(0x7B, 0x7D),
            J1979Mode09BoundedInput.read(ByteArrayInputStream(
                byteArrayOf(0x7B, 0x7D))))
    }

    @Test fun mode06ExpandedEvidenceHasExplicitLargerBound() {
        val max=J1979Mode06PortableReview.MAX_REPORT_BYTES
        val raw=ByteArray(max){(it%256).toByte()}
        assertArrayEquals(raw,J1979Mode09BoundedInput.read(ByteArrayInputStream(raw),max))
        try{
            J1979Mode09BoundedInput.read(ByteArrayInputStream(ByteArray(max+1)),max)
            fail("Expanded evidence overflow accepted")
        }catch(_:IOException){}
    }

    @Test fun rejectsOversizedAndIncompleteDocuments() {
        rejected(ByteArrayInputStream(ByteArray(64 * 1024 + 1)))
        rejected(ByteArrayInputStream(ByteArray(1)))
        rejected(ByteArrayInputStream(ByteArray(0)))
    }

    @Test fun rejectsUnresponsiveProvider() {
        val frozen = object : InputStream() {
            override fun read(): Int = 0
            override fun read(bytes: ByteArray, offset: Int, length: Int): Int = 0
        }
        rejected(frozen)
    }

    @Test fun toleratesTransientEmptyReads() {
        val source = object : InputStream() {
            private val actual = ByteArrayInputStream(byteArrayOf(0x7B, 0x7D))
            private var emptyCount = 0
            override fun read(): Int = actual.read()
            override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
                if (emptyCount++ < 3) return 0
                return actual.read(bytes, offset, length)
            }
        }
        assertArrayEquals(byteArrayOf(0x7B, 0x7D),
            J1979Mode09BoundedInput.read(source))
    }

    @Test fun resetsStalledReadCounterAfterProgress() {
        val source = object : InputStream() {
            private var phase = 0
            override fun read(): Int = throw UnsupportedOperationException()
            override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
                return when (phase++) {
                    in 0..6 -> 0
                    7 -> { bytes[offset] = 0x7B; 1 }
                    in 8..14 -> 0
                    15 -> { bytes[offset] = 0x7D; 1 }
                    else -> -1
                }
            }
        }
        assertArrayEquals(byteArrayOf(0x7B, 0x7D),
            J1979Mode09BoundedInput.read(source))
    }
}
