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

    /** Independent list deltas. Duplicate values retain their multiplicity;
     * never pair CALID and CVN by index to infer a memory segment. */
    data class InventoryDelta(
        val added: List<String>, val removed: List<String>, val orderOnly: Boolean
    )

    data class Report(
        val status: Status,
        val calibrationIdsChanged: Boolean? = null,
        val cvnsChanged: Boolean? = null,
        val ecuNameChanged: Boolean? = null,
        val calibrationDelta: InventoryDelta? = null,
        val cvnDelta: InventoryDelta? = null
    ) {
        /** True only when a reported list order changed and no known value changed.
         * An unavailable ECU name remains unknown, not equal. */
        val inventoryOrderOnly: Boolean get() = status == Status.DIFFERENT_IDENTIFIERS &&
            calibrationDelta != null && cvnDelta != null &&
            (calibrationDelta.orderOnly || cvnDelta.orderOnly) &&
            listOfNotNull(calibrationDelta,cvnDelta).all { it.added.isEmpty() && it.removed.isEmpty() } &&
            ecuNameChanged != true
        /** CAL ID inventory is unchanged, but at least one reported CVN value changed.
         * Order-only changes do not count. This does not identify a segment or cause. */
        val unchangedCalInventoryDifferentCvn: Boolean get() =
            status == Status.DIFFERENT_IDENTIFIERS && calibrationDelta != null && cvnDelta != null &&
                calibrationDelta.added.isEmpty() && calibrationDelta.removed.isEmpty() &&
                (cvnDelta.added.isNotEmpty() || cvnDelta.removed.isNotEmpty())
        val flexFuelActivationVerified: Boolean get() = false
        val physicalProgrammingVerified: Boolean get() = false
    }

    /** Require actual addressed Mode 09 records for ELM. The authenticated
     * J2534 identity transport validates the pinned single physical channel. */
    fun capture(identity: ObdEcuIdentification, expectedVin: String, source: Source,
        simulated: Boolean, capturedAtUtcMillis: Long): Capture? {
        if (simulated || capturedAtUtcMillis <= 0 ||
            !expectedVin.matches(Regex("[A-HJ-NPR-Z0-9]{17}")) ||
            !Lfx2012FuelReadOnly.isTargetProfile(2012, "LFX", expectedVin) || identity.vin != expectedVin) return null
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

    /** Transport source for a partial, read-only GMLAN OS identity capture. */
    enum class OperatingSystemTransport { BLUETOOTH_OBD, J2534_BRIDGE }

    /**
     * GMLAN OSID is a separate, dated partial capture, never merged into a
     * Mode 09 fingerprint or promoted to the complete profiled UDS identity.
     * Application generations bind this observation to its physical session;
     * they do not represent the adapter's private transport epoch.
     */
    data class OperatingSystemCapture internal constructor(
        val identity: GmlanIdentityEvidence,
        val capturedAtUtcMillis: Long,
        val connectionGeneration: Long,
        val acquisitionGeneration: Long,
        val transport: OperatingSystemTransport,
        val routeMetadata: GmlanIdentityRouteMetadata
    )

    fun captureOperatingSystem(
        evidence: GmlanIdentityEvidence,
        expectedVin: String,
        capturedAtUtcMillis: Long,
        connectionGeneration: Long,
        acquisitionGeneration: Long,
        transport: OperatingSystemTransport,
        routeMetadata: GmlanIdentityRouteMetadata,
        modelYear: Int = 2012,
        engineRpo: String = "LFX"
    ): OperatingSystemCapture? {
        val normalizedVin = expectedVin.trim().uppercase(java.util.Locale.ROOT)
        val validVehicleIdentity = modelYear in 2012..2015 &&
            engineRpo.trim().equals("LFX", ignoreCase = true) &&
            normalizedVin.matches(Regex("[A-HJ-NPR-Z0-9]{17}")) &&
            com.camarodiag.gen5.domain.model.VehicleVinMatcher.isCamaroCandidate(normalizedVin) &&
            com.camarodiag.gen5.domain.model.VehicleVinMatcher.modelYearFromVin(normalizedVin) == modelYear
        val routeResponse = String.format(
            java.util.Locale.ROOT,
            if (routeMetadata.extendedCanId) "%08X" else "%03X",
            routeMetadata.responseCanId
        )
        val routeMatchesIdentity = routeResponse == evidence.responseCanId &&
            ((transport == OperatingSystemTransport.J2534_BRIDGE) ==
                (routeMetadata.transportKind == "J2534_BRIDGE"))
        return if (capturedAtUtcMillis > 0L && connectionGeneration >= 0L &&
            acquisitionGeneration > 0L && validVehicleIdentity && routeMatchesIdentity &&
            evidence.vin == normalizedVin &&
            evidence.responseCanId in setOf("7E8", "18DAF110") && !evidence.flashQualified)
            OperatingSystemCapture(evidence, capturedAtUtcMillis, connectionGeneration,
                acquisitionGeneration, transport, routeMetadata) else null
    }

    fun compareOperatingSystem(before: OperatingSystemCapture, after: OperatingSystemCapture): Status {
        val first = before.identity
        val second = after.identity
        if (before.capturedAtUtcMillis >= after.capturedAtUtcMillis ||
            first.vin != second.vin || first.responseCanId != second.responseCanId ||
            first.osDid != second.osDid) return Status.INCOMPARABLE
        return if (first.operatingSystemId == second.operatingSystemId)
            Status.MATCHED_IDENTIFIERS else Status.DIFFERENT_IDENTIFIERS
    }

    private fun inventoryDelta(before: List<String>, after: List<String>): InventoryDelta {
        fun excess(values: List<String>, other: List<String>): List<String> {
            val remaining = other.groupingBy { it }.eachCount().toMutableMap()
            return values.filter { value ->
                val available = remaining[value] ?: 0
                if (available == 0) true else {
                    remaining[value] = available - 1
                    false
                }
            }
        }
        val added = excess(after, before)
        val removed = excess(before, after)
        return InventoryDelta(added, removed, before != after && added.isEmpty() && removed.isEmpty())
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
            else Status.MATCHED_IDENTIFIERS, idsChanged, cvnsChanged, nameChanged,
            inventoryDelta(before.calibrationIds, after.calibrationIds),
            inventoryDelta(before.cvns, after.cvns))
    }
}
