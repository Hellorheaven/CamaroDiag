package com.camarodiag.gen5.data.obd

/**
 * Local documentary intersection only. Never converts an editor number or BIN
 * position into a DID. The existing two VAT read candidates are the entire
 * comparison scope. An XML literal, even with an explicit radix, is not
 * evidence of a service, identity, calibration semantics or write access.
 */
object DpsFlexFuelCandidateReview {
    enum class Notation { EXPLICIT_HEX, BARE_HEX, POSSIBLE_DECIMAL, POSSIBLE_HEX }
    data class Match(
        val candidateDid: Int,
        val notation: Notation,
        val declaration: DpsConfigurationDocumentReview.NumericField,
        val sameParentLengths: List<DpsConfigurationDocumentReview.NumericField>,
        val lengthLiteralsTruncated: Boolean,
        val sameSectionAddresses: List<DpsConfigurationDocumentReview.NumericField> = emptyList(),
        val addressLiteralsTruncated: Boolean = false
    )
    data class Report(val sourceSha256: String, val matches: List<Match>,
        val truncated: Boolean) {
        val parameterSemanticsVerified get() = false
        val vehicleApplicabilityVerified get() = false
        val permitsTransmission get() = false
    }

    private const val MAX_MATCHES = 128
    private const val MAX_LENGTHS = 16
    private val literal = Regex("(?:0[xX][0-9A-Fa-f]{1,8}|[0-9A-Fa-f]{1,8})")

    fun inspect(document: DpsConfigurationDocumentReview.Report): Report? {
        // The 09.xx family is not evidence for the GM 01.xx DID grammar.
        if (document.family != DpsConfigurationDocumentReview.Family.GM_DID_CONFIGURATION ||
            document.root != DpsConfigurationDocumentReview.Root.CONFIGURATION_MODULE) return null
        require(document.numericFields.size <= 1024)
        val lengths = document.numericFields.filter { it.element == "DidLength" && it.parentOrdinal != null }
            .groupBy { it.parentOrdinal }
        val addresses = document.numericFields.filter { it.element == "DiagnosticAddress" }
            .flatMap { field -> field.sections.map { section -> section to field } }
            .groupBy({ it.first }, { it.second })
        val candidates = GmlanFlexFuelCandidateRead.readDids
        val matches = ArrayList<Match>()
        var truncated = document.numericFieldsTruncated
        for (field in document.numericFields) {
            if (field.element != "DidNo" || !literal.matches(field.literal)) continue
            val value = field.literal
            val interpretations = if (value.startsWith("0x", ignoreCase = true)) {
                listOf(Notation.EXPLICIT_HEX to value.drop(2).toLongOrNull(16))
            } else if (value.any { it in 'a'..'f' || it in 'A'..'F' }) {
                listOf(Notation.BARE_HEX to value.toLongOrNull(16))
            } else {
                // Both possible readings remain explicitly qualified. No radix
                // is silently assigned to an unprefixed sequence of digits.
                listOf(Notation.POSSIBLE_DECIMAL to value.toLongOrNull(10),
                    Notation.POSSIBLE_HEX to value.toLongOrNull(16))
            }
            for ((notation, number) in interpretations) {
                if (number == null || number !in 0L..0xffffL || number.toInt() !in candidates) continue
                if (matches.size >= MAX_MATCHES) {
                    truncated = true
                    break
                }
                val siblings = field.parentOrdinal?.let { lengths[it] }.orEmpty()
                // Join only within the innermost retained section/message.
                // A shared document or an outer section is not a route.
                val addressRows = field.sections.lastOrNull()?.let { addresses[it] }.orEmpty()
                    .filter { it.sections.lastOrNull() == field.sections.lastOrNull() }
                matches += Match(number.toInt(), notation, field, siblings.take(MAX_LENGTHS),
                    siblings.size > MAX_LENGTHS || document.numericFieldsTruncated,
                    addressRows.take(MAX_LENGTHS),addressRows.size > MAX_LENGTHS || document.numericFieldsTruncated)
                if (siblings.size > MAX_LENGTHS || addressRows.size > MAX_LENGTHS) truncated = true
            }
        }
        return Report(document.sourceSha256, matches.toList(), truncated)
    }
}
