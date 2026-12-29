package com.camarodiag.gen5.data.obd

/**
 * Session-local, read-only analysis of physically reported LFX fuel observations.
 *
 * No ECU commands, conversions, calibration activation or compatibility inference.
 * Snapshots must belong to the same explicitly identified vehicle and connection
 * session. Missing PID readings stay missing; a reported 0% remains a valid value.
 */
object Lfx2012FuelSessionHistory {
    const val MAX_SNAPSHOTS = 512

    data class SessionIdentity(
        val vin: String,
        val sessionId: String,
        val source: Lfx2012FuelReadOnly.Source,
        val responder: String? = null,
        /** Automatic J2534 profile proof captured from this exact physical connection. */
        val j2534Discovery: J2534ProfileDiscoveryEvidence? = null,
        val j2534TransportSessionEpoch: Long? = null
    ) {
        init {
            require(vin.matches(Regex("[A-HJ-NPR-Z0-9]{17}")))
            require(responder == null || responder in setOf("7E8", "18DAF110"))
            require(sessionId.isNotBlank() && sessionId.length <= 128 &&
                sessionId.none(Char::isISOControl)) {
                "Fuel session identifier is not a valid single-line value"
            }
            require((j2534Discovery == null) == (j2534TransportSessionEpoch == null)) {
                "J2534 discovery proof and its transport epoch must be captured together"
            }
            require(j2534TransportSessionEpoch == null ||
                (source == Lfx2012FuelReadOnly.Source.J2534 && j2534TransportSessionEpoch > 0L)) {
                "J2534 discovery metadata cannot be attached to another transport source"
            }
            j2534Discovery?.let { proof ->
                require(proof.protocolNumber in setOf(33, 35, 34, 36) &&
                    proof.requestPayloadHex == "0100" && proof.responsePayloadHex.startsWith("4100")) {
                    "Invalid automatic J2534 discovery proof in fuel session"
                }
            }
        }
    }

    data class Sample(
        val identity: SessionIdentity,
        val snapshot: Lfx2012FuelReadOnly.Snapshot
    ) {
        init {
            require(identity.source == snapshot.source) {
                "Fuel observation source must match its physical session"
            }
            require(snapshot.verifiedResponder == identity.responder) {
                "Fuel observation responder must match its physical session"
            }
            require(snapshot.verifiedVin == null || snapshot.verifiedVin == identity.vin) {
                "Fuel observation VIN must match its physical session"
            }
        }
        /** Raw inspections without physical VIN/responder attribution cannot
         * contribute to a vehicle's measured fuel history. */
        val physicallyVerified: Boolean get() = identity.responder != null &&
            snapshot.verifiedVin == identity.vin && snapshot.verifiedResponder == identity.responder
    }

    data class PidSummary(
        val pid: Int,
        val reportedCount: Int,
        val unsupportedCount: Int,
        val noResponseCount: Int,
        val firstReported: Double?,
        val lastReported: Double?,
        val minimum: Double?,
        val maximum: Double?,
        val delta: Double?,
        /** Null when the very last physical survey did not report this PID. */
        val currentSnapshotPercent: Double?,
        /** Timestamp of the last actual measurement, not the survey timestamp. */
        val lastReportedAtUtcMillis: Long?,
        val unverifiedCount: Int = 0
    )

    /** Exact endpoints, never substitute a stale measurement from the middle of the session. */
    data class EndpointReading(val pid:Int,val before:Lfx2012FuelReadOnly.Reading,
        val after:Lfx2012FuelReadOnly.Reading) {
        val deltaPercentagePoints:Double? get()=before.percent?.let { a->after.percent?.let { b->b-a } }
    }

    data class ContextEndpoint(val pid:Int,val before:Lfx2012FuelReadOnly.ContextReading?,
        val after:Lfx2012FuelReadOnly.ContextReading?) {
        val delta:Double? get()=before?.value?.let{a->after?.value?.let{b->b-a}}
        val rawEqual:Boolean? get()=before?.raw?.let{a->after?.raw?.let{b->a==b}}
    }

    data class EndpointComparison(val beforeAtUtcMillis:Long,val afterAtUtcMillis:Long,
        val readings:List<EndpointReading>,val beforeFuelType:Lfx2012FuelReadOnly.FuelTypeReading?,
        val afterFuelType:Lfx2012FuelReadOnly.FuelTypeReading?,
        val operatingContext:List<ContextEndpoint> = emptyList()) {
        val reportedFuelTypeChanged:Boolean? get()=beforeFuelType?.raw?.let { a->afterFuelType?.raw?.let { b->a!=b } }
        /** Even identical sequential context values are not proof of equal engine load over time. */
        val operatingConditionsEquivalent get()=false
        val activationVerified get()=false
    }

    fun compareEndpoints(before:Sample,after:Sample):EndpointComparison? {
        if(before.identity!=after.identity || before.identity.responder==null ||
            before.snapshot.verifiedVin!=before.identity.vin || after.snapshot.verifiedVin!=after.identity.vin ||
            before.snapshot.observedAtUtcMillis>=after.snapshot.observedAtUtcMillis)return null
        return EndpointComparison(before.snapshot.observedAtUtcMillis,after.snapshot.observedAtUtcMillis,
            Lfx2012FuelReadOnly.PIDS.map { pid->EndpointReading(pid,before.snapshot.reading(pid),after.snapshot.reading(pid)) },
            before.snapshot.fuelType,after.snapshot.fuelType,
            if(before.snapshot.operatingContext.isEmpty()&&after.snapshot.operatingContext.isEmpty())emptyList()
            else LfxFuelOperatingContext.PIDS.map{pid->ContextEndpoint(pid,
                before.snapshot.operatingContext.firstOrNull{it.pid==pid},after.snapshot.operatingContext.firstOrNull{it.pid==pid})})
    }

    data class Report(
        val session: SessionIdentity,
        val count: Int,
        val startedAtUtcMillis: Long,
        val endedAtUtcMillis: Long,
        val readings: List<PidSummary>,
        val endpoints: EndpointComparison? = null,
        val pairedEvidence: Lfx2012FuelEvidence.Report? = null,
        /** Explicit reference kept independently of the bounded rolling history. */
        val pinnedReferenceAtUtcMillis: Long? = null,
        val pinnedEndpoints: EndpointComparison? = null
    ) {
        /** PID readings alone cannot verify a physical sensor or E85 calibration. */
        val sensorOrFlexFuelCalibrationVerified: Boolean get() = false
    }

    fun summarize(samples: List<Sample>): Report {
        require(samples.isNotEmpty() && samples.size <= MAX_SNAPSHOTS) {
            "A fuel history requires a bounded, nonempty physical session"
        }
        val first = samples.first()
        require(samples.all { it.identity == first.identity }) {
            "Fuel history cannot combine different vehicles or connection sessions"
        }
        require(samples.zipWithNext().all { (a, b) ->
            a.snapshot.observedAtUtcMillis < b.snapshot.observedAtUtcMillis
        }) { "Fuel history timestamps must increase strictly" }

        val readings = Lfx2012FuelReadOnly.PIDS.map { pid ->
            val values = samples.map { if (it.physicallyVerified) it.snapshot.reading(pid) else null }
            val reported = values.filter {
                it?.availability == Lfx2012FuelReadOnly.Availability.REPORTED
            }.map { checkNotNull(it?.percent) }
            val mostRecentReportedIndex = values.indexOfLast {
                it?.availability == Lfx2012FuelReadOnly.Availability.REPORTED
            }
            PidSummary(
                pid = pid,
                reportedCount = reported.size,
                unsupportedCount = values.count {
                    it?.availability == Lfx2012FuelReadOnly.Availability.UNSUPPORTED
                },
                noResponseCount = values.count {
                    it?.availability == Lfx2012FuelReadOnly.Availability.NO_VALID_RESPONSE
                },
                firstReported = reported.firstOrNull(),
                lastReported = reported.lastOrNull(),
                minimum = reported.minOrNull(),
                maximum = reported.maxOrNull(),
                delta = if (reported.size >= 2) reported.last() - reported.first() else null,
                currentSnapshotPercent = values.last()?.takeIf {
                    it.availability == Lfx2012FuelReadOnly.Availability.REPORTED
                }?.percent,
                lastReportedAtUtcMillis = if (mostRecentReportedIndex >= 0)
                    samples[mostRecentReportedIndex].snapshot.observedAtUtcMillis else null,
                unverifiedCount = values.count { it == null }
            )
        }
        return Report(
            first.identity, samples.size,
            first.snapshot.observedAtUtcMillis,
            samples.last().snapshot.observedAtUtcMillis,
            readings,compareEndpoints(first,samples.last()),Lfx2012FuelEvidence.summarize(samples)
        )
    }
}
