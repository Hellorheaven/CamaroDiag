package com.camarodiag.gen5.data.obd

/**
 * Passive comparison with one reference image (E39 OS 12648907).
 * A matching envelope neither identifies an OS nor proves a physical unit.
 * See docs/WORKLOG_2026-12-18_E39_LOCAL_DIDS.md for file evidence.
 */
object E39DidTrace {
    enum class Source {
        SHARED_RUNTIME, RUNTIME_20A3, FLAGS, CONVERTED_SNAPSHOT,
        SIGNED_SAMPLE, COUNTER, SHIFTED_WORD, RAW_BYTE, INVALID_REFERENCE
    }

    data class Projection(
        val source: Source,
        val value: Int? = null,
        val possibleInput: LongRange? = null
    )

    // Invert the unsigned scaling helper, preserving the saturation tail.
    internal fun unsignedInput(code: Int, limit: Int): IntRange {
        require(code in 0..255 && limit in 1..65535)
        fun first(n: Int) = (n * limit + 255) / 256
        return first(code)..(if (code == 255) 65535 else first(code + 1) - 1)
    }

    /** Called only after direction, endpoints, timing and echo have been checked. */
    internal fun project(service: Int, id: Int, data: List<Int>): Projection? {
        val alias = service == 0x1A && id == 0x3B
        if (!alias && (service != 0x22 || (id !in 0x209B..0x20A3 &&
            id != 0x0052 && id != 0x2025))) return null
        val invalid = Projection(Source.INVALID_REFERENCE)
        val width = if (id == 0x20A0) 2 else 1
        if (data.size != width || data.any { it !in 0..255 }) return invalid
        val code = data.fold(0) { n, byte -> (n shl 8) or byte }
        fun scaled(source: Source, limit: Int): Projection {
            val r = unsignedInput(code, limit)
            return Projection(source, code, r.first.toLong()..r.last.toLong())
        }
        return when {
            alias || id == 0x0052 -> scaled(Source.SHARED_RUNTIME, 65535)
            id == 0x20A3 -> scaled(Source.RUNTIME_20A3, 2040)
            id == 0x2025 -> if (code > 3) invalid else Projection(Source.FLAGS, code)
            id in 0x209B..0x209D -> scaled(Source.CONVERTED_SNAPSHOT, 65535)
            id == 0x209E -> {
                // Signed halfword clamped to [-5120, 27648), step 128.
                val low = if (code == 0) -32768L else -5120L + 128L * code
                val high = if (code == 255) 32767L else -5120L + 128L * (code + 1) - 1
                Projection(Source.SIGNED_SAMPLE, code, low..high)
            }
            id == 0x209F || id == 0x20A2 -> scaled(Source.COUNTER, 255)
            id == 0x20A0 -> {
                val low = code.toLong() shl 12
                val high = if (code == 65535) 0xFFFFFFFFL else low + 4095
                Projection(Source.SHIFTED_WORD, code, low..high)
            }
            else -> Projection(Source.RAW_BYTE, code) // 20A1, no unit inferred
        }
    }
}
