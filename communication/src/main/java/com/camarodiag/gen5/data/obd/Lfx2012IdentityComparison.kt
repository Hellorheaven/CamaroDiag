package com.camarodiag.gen5.data.obd

/**
 * Two independently captured Mode 09 fingerprints can reveal changed reported
 * identifiers. They cannot establish the binary calibration contents, a
 * successful flash, the actual ethanol configuration or a safe recovery path.
 */
object Lfx2012IdentityComparison {
    enum class Source { ELM, J2534 }
    enum class Status { MATCHED_IDENTIFIERS, DIFFERENT_IDENTIFIERS, INCOMPARABLE }
    data class Capture internal constructor(
        val vin: String,
        val responder: String,
        val source: Source,
        val capturedAtUtcMillis: Long,
        val calibrationIds: List<String>,
        val cvns: List<String>,
        val ecuName: String?
    )

    data class Report(
        val status: Status,
        val calibrationIdsChanged: Boolean? = null,
        val cvnsChanged: Boolean? = null,
        val ecuNameChanged: Boolean? = null
    ) {
        val flexFuelActivationVerified: Boolean get() = false
        val physicalProgrammingVerified: Boolean get() = false
    }

    /** Require actual addressed Mode 09 records for ELM. The authenticated
     * J2534 identity transport validates the pinned single physical channel. */
    fun capture(identity: ObdEcuIdentification, expectedVin: String, source: Source,
        simulated: Boolean, capturedAtUtcMillis: Long): Capture? {
        if (simulated || capturedAtUtcMillis <= 0 ||
            !expectedVin.matches(Regex("[A-HJ-NPR-Z0-9]{17}")) ||
            expectedVin[9] != 'C' || identity.vin != expectedVin) return null
        val primary = setOf("7E8", "18DAF110")
        val responder: String
        val ids: List<String>
        val cvns: List<String>
        val name: String?
        when (source) {
            Source.ELM -> {
                val fields = identity.mode09IdentityEvidence
                fun complete(type: Int): ObdMode09IdentityEvidence? =
                    fields[type]?.takeIf { !it.physicalAttributionIncomplete &&
                        it.unresolvedResponders.isEmpty() && it.unattributedValues.isEmpty() }
                val vin = complete(2) ?: return null
                responder = vin.recordsByResponder.keys.intersect(primary).singleOrNull() ?: return null
                if (vin.recordsByResponder[responder] != listOf(expectedVin)) return null
                ids = complete(4)?.recordsByResponder?.get(responder) ?: return null
                cvns = complete(6)?.recordsByResponder?.get(responder) ?: return null
                name = complete(10)?.recordsByResponder?.get(responder)?.singleOrNull()
            }
            Source.J2534 -> {
                responder = identity.respondingEcuAddresses.singleOrNull()?.takeIf { it in primary } ?: return null
                ids = identity.calibrationIds
                cvns = identity.calibrationVerificationNumbers
                name = identity.ecuNames.singleOrNull()
            }
        }
        // Each entry must be meaningful independently. Avoid positional
        // CALID/CVN association if the inventories are incomplete.
        if (ids.isEmpty() || ids.size != cvns.size || ids.size > 255 ||
            ids.any { it.length !in 1..16 || it.any { c -> c !in ' '..'~' } ||
                !Lfx2012ControllerReferences.isMeaningfulIdentifier(it) } ||
            cvns.any { !it.matches(Regex("[0-9A-F]{8}")) || it == "00000000" || it == "FFFFFFFF" }) return null
        val meaningfulName = name?.takeIf {
            it.length in 1..20 && it.all { c -> c in ' '..'~' } &&
                Lfx2012ControllerReferences.isMeaningfulIdentifier(it)
        }
        return Capture(expectedVin, responder, source, capturedAtUtcMillis, ids.toList(), cvns.toList(), meaningfulName)
    }

    /** Independent physical VIN checks bracket the complete identifier read.
     * A partial generic identity is still displayable, but it is not a
     * reference fingerprint if either check is missing or disagrees. */
    fun confirmStableCapture(candidate: Capture?, beforeVin: String?, beforeResponder: String?,
        afterVin: String?, afterResponder: String?): Capture? =
        candidate?.takeIf {
            beforeVin == it.vin && afterVin == it.vin &&
                beforeResponder == it.responder && afterResponder == it.responder
        }

    data class Acquisition(val identity: ObdEcuIdentification, val fingerprint: Capture?)

    /** GMLAN OSID is a separate, dated read, never merged into a Mode 09
     * fingerprint as though both values were captured simultaneously. */
    data class OperatingSystemCapture internal constructor(
        val identity: GmlanIdentityEvidence,
        val capturedAtUtcMillis: Long
    )

    fun captureOperatingSystem(evidence: GmlanIdentityEvidence, expectedVin: String,
        capturedAtUtcMillis: Long): OperatingSystemCapture? =
        if (capturedAtUtcMillis > 0L && evidence.vin == expectedVin &&
            Lfx2012FuelReadOnly.isTargetProfile(2012, "LFX", expectedVin) &&
            evidence.responseCanId in setOf("7E8", "18DAF110") && !evidence.flashQualified)
            OperatingSystemCapture(evidence, capturedAtUtcMillis) else null

    fun compareOperatingSystem(before: OperatingSystemCapture, after: OperatingSystemCapture): Status {
        val first = before.identity
        val second = after.identity
        if (before.capturedAtUtcMillis >= after.capturedAtUtcMillis ||
            first.vin != second.vin || first.responseCanId != second.responseCanId ||
            first.osDid != second.osDid) return Status.INCOMPARABLE
        return if (first.operatingSystemId == second.operatingSystemId)
            Status.MATCHED_IDENTIFIERS else Status.DIFFERENT_IDENTIFIERS
    }

    fun compare(before: Capture, after: Capture): Report {
        if (before.vin != after.vin || before.responder != after.responder ||
            before.source != after.source || before.capturedAtUtcMillis >= after.capturedAtUtcMillis)
            return Report(Status.INCOMPARABLE)
        val idsChanged = before.calibrationIds != after.calibrationIds
        val cvnsChanged = before.cvns != after.cvns
        val nameChanged = if (before.ecuName != null && after.ecuName != null)
            before.ecuName != after.ecuName else null
        return Report(if (idsChanged || cvnsChanged || nameChanged == true) Status.DIFFERENT_IDENTIFIERS
            else Status.MATCHED_IDENTIFIERS, idsChanged, cvnsChanged, nameChanged)
    }
}
