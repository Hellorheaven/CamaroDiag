package com.camarodiag.gen5.ui

import com.camarodiag.gen5.data.obd.ObdDtc
import com.camarodiag.gen5.data.obd.ObdDtcModeRead
import com.camarodiag.gen5.data.obd.ObdScanReport
import com.camarodiag.gen5.knowledge.KnowledgeScanComparison
import java.util.Locale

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
        if (!read.complete || read.anonymousRecords != null ||
            read.unresolvedResponders.any{it.equals("7E8",true)} ||
            read.recordsByResponder.keys.count{it.equals("7E8",true)}!=1) return false
        val sources = read.recordsByResponder.filterValues { codes -> codes.any { it == dtc } }.keys
        return sources == setOf("7E8")
    }

    /** A second responding ECU does not invalidate a directly corroborated
     * primary ECM. The flattened DTC row must still have unique origin in its
     * completed mode; a displayed VIN or discovery address alone is insufficient. */
    fun hasVerifiedEcmDtc(selectedVin:String,report:ObdScanReport,dtc:ObdDtc):Boolean {
        val mode=when(dtc.status){
            "confirmed"->3
            "pending"->7
            "permanent"->10
            else->return false
        }
        if(!hasEcmDtcEvidence(dtc,report.dtcModeReads))return false
        val code=dtc.code.uppercase(Locale.ROOT)
        return code in KnowledgeScanComparison.attributedInventory(report,selectedVin)[
            KnowledgeScanComparison.Key(mode,"7E8")].orEmpty()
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
