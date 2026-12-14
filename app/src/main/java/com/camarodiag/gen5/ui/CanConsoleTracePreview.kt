package com.camarodiag.gen5.ui

import com.camarodiag.gen5.data.obd.CanConsoleStreamFramer
import com.camarodiag.gen5.data.obd.RawCanFrameParser
import java.util.Locale

/** The UI retains a bounded character tail, not necessarily a record-aligned
 * capture. Never let a clipped first line masquerade as an observed CAN frame.
 * The original raw archive and event journal are deliberately unaffected. */
internal object CanConsoleTracePreview {
    const val MAX_CHARS = 131_072

    fun analysisText(raw: String, maxChars: Int = MAX_CHARS): String {
        require(maxChars > 0)
        val tail = raw.takeLast(maxChars)
        // At capacity the start may be clipped; even exactly full input is
        // conservatively treated as ambiguous. Discard only the first line.
        val aligned = if (raw.length >= maxChars) {
            val boundary = tail.indexOfFirst { it == '\r' || it == '\n' }
            if (boundary < 0) return ""
            tail.substring(boundary + 1)
        } else tail
        val framer = CanConsoleStreamFramer()
        val batch = framer.append(aligned)
        val last = framer.drainTrailing()
        return batch.completeLines + last.completeLines
    }

    /** Feed the offline analyzer the exact same validated frames as the
     * live RX counter, including compact and split-header ELM/STN output.
     * Canonicalizing here does not modify the raw archive or its journal. */
    fun canonicalText(raw: String, maxChars: Int = MAX_CHARS): String =
        RawCanFrameParser.parseReceivedFrames(analysisText(raw, maxChars))
            .joinToString("\n") { frame ->
                val id = frame.canId.toString(16).uppercase(Locale.ROOT)
                    .padStart(if (frame.isExtended) 8 else 3, '0')
                val payload = frame.data.joinToString(" ") {
                    "%02X".format(Locale.ROOT, it.toInt() and 0xFF)
                }
                "$id ${frame.data.size} $payload"
            }
}
