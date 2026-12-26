package com.camarodiag.gen5.knowledge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class E39FlexFuelCalibrationCodecTest {
    private val codec = E39FlexFuelCalibrationCodec
    private val os = 12648907L

    @Test fun decodesObserved2012LfxE39RawSamplesWithoutCallingThemOemDefinitions() {
        assertEquals(90.0, codec.decode(os, codec.Field.FREQUENCY, byteArrayOf(0x02, 0xD0.toByte())), 0.0)
        assertEquals(100.0, codec.decode(os, codec.Field.FREQUENCY, byteArrayOf(0x03, 0x20)), 0.0)
        assertEquals(110.0, codec.decode(os, codec.Field.FREQUENCY, byteArrayOf(0x03, 0x70)), 0.0)
        assertEquals(0x051E / 655.36, codec.decode(os, codec.Field.COMPOSITION_THRESHOLD, byteArrayOf(0x05, 0x1E)), 0.0)
        assertEquals(0x0CCD / 655.36, codec.decode(os, codec.Field.COMPOSITION_THRESHOLD, byteArrayOf(0x0C, 0xCD.toByte())), 0.0)
        assertEquals(0x000CCCCDL / 4194304.0, codec.decode(os, codec.Field.DELAY_VOLUME,
            byteArrayOf(0x00, 0x0C, 0xCC.toByte(), 0xCD.toByte())), 0.0)
        assertEquals(0x0029999AL / 4194304.0, codec.decode(os, codec.Field.TRANSITION_VOLUME,
            byteArrayOf(0x00, 0x29, 0x99.toByte(), 0x9A.toByte())), 0.0)
    }

    @Test fun encodeDecodeRoundTripsAllSupportedFieldWidths() {
        val samples = listOf(
            codec.Field.FREQUENCY to 110.0,
            codec.Field.COMPOSITION_THRESHOLD to (0x0CCD / 655.36),
            codec.Field.DELAY_VOLUME to (0x00400000L / 4194304.0),
            codec.Field.TRANSITION_VOLUME to (0x00800000L / 4194304.0)
        )
        samples.forEach { (field, value) ->
            val encoded = codec.encode(os, field, value)
            assertEquals(field.width, encoded.size)
            assertEquals(value, codec.decode(os, field, encoded), 0.0)
        }
    }

    @Test fun rejectsWrongOsWidthAndUnsafeNumericInputs() {
        assertThrows(IllegalArgumentException::class.java) {
            codec.decode(12655008L, codec.Field.FREQUENCY, byteArrayOf(0x02, 0xD0.toByte()))
        }
        assertThrows(IllegalArgumentException::class.java) {
            codec.encode(12655008L, codec.Field.FREQUENCY, 90.0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            codec.decode(os, codec.Field.FREQUENCY, byteArrayOf(0x02))
        }
        listOf(Double.NaN, Double.POSITIVE_INFINITY, -0.01).forEach { value ->
            assertThrows(IllegalArgumentException::class.java) {
                codec.encode(os, codec.Field.FREQUENCY, value)
            }
        }
        assertThrows(IllegalArgumentException::class.java) {
            codec.encode(os, codec.Field.FREQUENCY, 100000.0)
        }
        // Values between raw steps must be rejected, not silently rounded
        // to a different calibration value.
        assertThrows(IllegalArgumentException::class.java) {
            codec.encode(os, codec.Field.FREQUENCY, 90.1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            codec.encode(os, codec.Field.COMPOSITION_THRESHOLD, 2.5)
        }
    }
}
