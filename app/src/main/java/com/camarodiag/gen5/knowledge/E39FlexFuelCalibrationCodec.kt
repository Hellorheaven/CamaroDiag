package com.camarodiag.gen5.knowledge

import kotlin.math.roundToLong

/**
 * Offline calibration codec, OS 12648907 only.
 * Original BIN pairs rechecked 2026-12-18:
 * frequency 02D0/0320/0370 = 90/100/110 Hz;
 * threshold 051E/0CCD = 2/5 percent;
 * delay 000CCCCD/00400000 = 0.20/1 L;
 * transition 0029999A/00800000 = 0.65/2 L.
 * Delay experiment also changes threshold by one raw count.
 * Scaling is inferred from these samples, not an OEM diagnostic definition.
 * No physical write authority, DID or ECU address is implied.
 */
internal object E39FlexFuelCalibrationCodec {
    enum class Field(val width: Int, val scale: Double) {
        FREQUENCY(2, 8.0),
        COMPOSITION_THRESHOLD(2, 655.36),
        DELAY_VOLUME(4, 4194304.0),
        TRANSITION_VOLUME(4, 4194304.0)
    }

    fun decode(osId: Long, field: Field, bytes: ByteArray): Double {
        require(osId == 12648907L)
        require(bytes.size == field.width)
        val raw = bytes.fold(0L) { acc, byte ->
            (acc shl 8) or (byte.toLong() and 0xffL)
        }
        return raw / field.scale
    }

    fun encode(osId: Long, field: Field, value: Double): ByteArray {
        require(osId == 12648907L)
        require(value.isFinite() && value >= 0.0)
        val max = (1L shl (8 * field.width)) - 1L
        val scaled = value * field.scale
        require(scaled <= max.toDouble())
        // Never silently quantize a requested engineering value. The offline
        // codec is a research aid: only values exactly representable by the
        // observed raw scale may be encoded; no rounding into a different
        // calibration value is allowed.
        val raw = scaled.roundToLong()
        require(kotlin.math.abs(scaled - raw.toDouble()) <= 1e-9)
        return ByteArray(field.width) { index ->
            (raw ushr (8 * (field.width - index - 1))).toByte()
        }
    }
}
