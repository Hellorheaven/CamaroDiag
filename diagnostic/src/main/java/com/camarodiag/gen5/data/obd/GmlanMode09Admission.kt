package com.camarodiag.gen5.data.obd

import java.util.Locale

/** Physical source qualification for one GM ECU identity pass.
 *
 * A functional PID00 response from 7E8 and a VIN from another ECU are not
 * evidence of the VIN of the actual ECM. Require an addressed Mode09 PID02
 * record attributed specifically to 7E8 before sending GM 1A probes there.
 * This only permits a later, operator-scoped read-only attempt, not a feature,
 * hardware identity, address-space assumption or programming permission.
 */
object GmlanMode09Admission {
    fun physicallyAttributedEcmVin(
        identity: ObdEcuIdentification,
        expectedVin: String,
        physicalRead: Boolean
    ): Boolean {
        if (!physicalRead) return false
        val expected = expectedVin.trim().uppercase(Locale.ROOT)
        if (!expected.matches(Regex("[A-HJ-NPR-Z0-9]{17}"))) return false
        if (!identity.vin.orEmpty().equals(expected, ignoreCase = true)) return false
        val evidence = identity.mode09IdentityEvidence[0x02] ?: return false
        if (evidence.unresolvedResponders.any { it.equals("7E8",ignoreCase=true) })
            return false
        return evidence.recordsByResponder.any { (responder, records) ->
            responder.equals("7E8", ignoreCase = true) &&
                records.any { it.trim().equals(expected, ignoreCase = true) }
        }
    }
}
