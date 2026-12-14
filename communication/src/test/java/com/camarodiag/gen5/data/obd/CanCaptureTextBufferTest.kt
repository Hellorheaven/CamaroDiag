package com.camarodiag.gen5.data.obd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CanCaptureTextBufferTest {
    @Test fun retainsOrderedChunksUntilFull() {
        val buffer = CanCaptureTextBuffer(maxChars = 8)
        buffer.append("AA")
        buffer.append("BB")
        assertEquals("AABB", buffer.snapshot())
        buffer.append("CCDD")
        assertEquals("AABBCCDD", buffer.snapshot())
    }

    @Test fun longCaptureKeepsRecentTailInsteadOfStopping() {
        val buffer = CanCaptureTextBuffer(maxChars = 8)
        buffer.append("12345678")
        buffer.append("90")
        buffer.append("ABC")
        assertEquals("67890ABC", buffer.snapshot())
    }

    @Test fun oversizedChunkKeepsTail() {
        val buffer = CanCaptureTextBuffer(maxChars = 5)
        buffer.append("abc")
        buffer.append("0123456789")
        assertEquals("56789", buffer.snapshot())
    }

    @Test fun zeroCapacityIsRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            CanCaptureTextBuffer(maxChars = 0)
        }
    }

    @Test fun ringMatchesReferenceTailAcrossManyWrapsAndResets() {
        val random = kotlin.random.Random(8417)
        for (capacity in listOf(1, 2, 7, 32, 127)) {
            val buffer = CanCaptureTextBuffer(capacity)
            var expected = ""
            repeat(400) { index ->
                if (index % 53 == 0) {
                    buffer.clear()
                    expected = ""
                }
                val chunk = buildString {
                    repeat(random.nextInt(0, capacity * 2 + 1)) {
                        append("0123456789ABCDEF\r\n"[random.nextInt(18)])
                    }
                }
                buffer.append(chunk)
                expected = (expected + chunk).takeLast(capacity)
                assertEquals(expected, buffer.snapshot())
                assertEquals(expected.isEmpty(), buffer.isEmpty())
            }
        }
    }

    @Test fun clearDoesNotExposePreviousCaptureWhenReused() {
        val buffer = CanCaptureTextBuffer(5)
        buffer.append("123456789")
        buffer.clear()
        assertEquals("", buffer.snapshot())
        buffer.append("AB")
        assertEquals("AB", buffer.snapshot())
    }
}
