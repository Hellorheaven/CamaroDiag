package com.camarodiag.gen5.ui

import com.camarodiag.gen5.data.obd.ObdDtc
import com.camarodiag.gen5.data.obd.ObdDtcModeRead

/** Conservative gate for attributing generic OBD DTCs to the selected Camaro ECM. */
internal object ObdDtcGuidancePolicy {
    private val vinPattern = Regex("[A-HJ-NPR-Z0-9]{17}")

    /** A discovery address is not proof of the origin of a particular code.
     * Require an actual addressed DTC record in the correct service. */
    fun hasEcmDtcEvidence(dtc: ObdDtc, reads: List<ObdDtcModeRead>): Boolean {
        val mode = when(dtc.status) {
            "confirmed" -> 3
            "pending" -> 7
            "permanent" -> 10
            else -> return false
        }
        val read = reads.singleOrNull { it.mode == mode } ?: return false
        if (read.anonymousRecords != null || "7E8" in read.unresolvedResponders) return false
        val sources = read.recordsByResponder.filterValues { codes -> codes.any { it == dtc } }.keys
        return sources == setOf("7E8")
    }

    fun hasMatchedEcm(
        selectedVin: String?,
        reportedVin: String?,
        responderAddresses: Collection<String>,
        simulation: Boolean
    ): Boolean {
        if (simulation) return false
        val expected = selectedVin?.trim()?.uppercase() ?: return false
        val observed = reportedVin?.trim()?.uppercase() ?: return false
        if (!vinPattern.matches(expected) || observed != expected) return false
        // 7E8 is the standard 11-bit physical engine-controller reply address.
        // Ambiguous responder sets cannot establish which ECU originated a DTC.
        if (responderAddresses.size != 1) return false
        val response = responderAddresses.single().trim()
            .removePrefix("0x").removePrefix("0X").uppercase()
        return response == "7E8"
    }
}
