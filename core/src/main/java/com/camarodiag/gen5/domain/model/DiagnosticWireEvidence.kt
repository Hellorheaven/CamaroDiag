package com.camarodiag.gen5.domain.model

/** Rejected transport text is forensic evidence, never a reconstructed ECU PDU.
 * Keep a bounded prefix and its original character count. */
class DiagnosticWireEvidence private constructor(
    val transport: String,
    val text: String,
    val originalCharacters: Int
) {
    val truncated: Boolean get() = originalCharacters > text.length

    companion object {
        const val MAX_CHARACTERS = 32768
        fun capture(transport: String, raw: String): DiagnosticWireEvidence =
            DiagnosticWireEvidence(transport, raw.take(MAX_CHARACTERS), raw.length)

        /** Restore only an already bounded local record, without inventing the
         * characters omitted when the original transport reply was captured. */
        fun restore(transport: String, text: String, originalCharacters: Int): DiagnosticWireEvidence {
            require(text.length <= MAX_CHARACTERS && originalCharacters >= text.length &&
                (originalCharacters == text.length || text.length == MAX_CHARACTERS))
            return DiagnosticWireEvidence(transport, text, originalCharacters)
        }
    }
}

class DiagnosticWireRejectedException(
    val evidence: DiagnosticWireEvidence,
    cause: Exception
) : IllegalStateException("Rejected diagnostic wire response", cause)
