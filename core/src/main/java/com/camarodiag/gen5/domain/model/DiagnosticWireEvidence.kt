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
    }
}

class DiagnosticWireRejectedException(
    val evidence: DiagnosticWireEvidence,
    cause: Exception
) : IllegalStateException("Rejected diagnostic wire response", cause)
