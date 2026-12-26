package com.camarodiag.gen5.data.obd

/**
 * Bounded, in-memory history of read-only fuel observations.
 *
 * A new vehicle, connection generation, physical source, or non-increasing
 * timestamp starts a fresh history. No transport or ECU operation is performed.
 */
class Lfx2012FuelHistoryWindow {
    private val samples = ArrayDeque<Lfx2012FuelSessionHistory.Sample>()
    private var reference: Lfx2012FuelSessionHistory.Sample? = null

    /** One coherent, detached view of both the selected export and its evidence window. */
    data class ExportSnapshot(
        val samples: List<Lfx2012FuelSessionHistory.Sample>,
        val evidenceSamples: List<Lfx2012FuelSessionHistory.Sample>,
        val pinnedReferenceAtUtcMillis: Long?
    )

    @Synchronized
    fun clear() {
        samples.clear()
        reference = null
    }

    @Synchronized
    fun append(
        identity: Lfx2012FuelSessionHistory.SessionIdentity,
        snapshot: Lfx2012FuelReadOnly.Snapshot
    ): Lfx2012FuelSessionHistory.Report {
        // Detach nested readings before admission; callers may reuse their
        // mutable acquisition buffer. Snapshot.copy also revalidates PID order.
        val sample = Lfx2012FuelSessionHistory.Sample(identity, snapshot.copy(
            readings = snapshot.readings.toList(), operatingContext = snapshot.operatingContext.toList(),
            rawResponses = snapshot.rawResponses.toMap(), rawContextResponses = snapshot.rawContextResponses.toMap()
        ))
        if (samples.isNotEmpty() &&
            (samples.last().identity != identity ||
                samples.last().snapshot.observedAtUtcMillis >= snapshot.observedAtUtcMillis)
        ) {
            samples.clear()
            reference = null
        }
        if (samples.size == Lfx2012FuelSessionHistory.MAX_SNAPSHOTS) {
            samples.removeFirst()
        }
        samples.addLast(sample)
        return requireNotNull(reportOrNull())
    }

    private fun detached(sample:Lfx2012FuelSessionHistory.Sample)=sample.copy(
        snapshot=sample.snapshot.copy(readings=sample.snapshot.readings.toList(),
            operatingContext=sample.snapshot.operatingContext.toList(),
            rawResponses=sample.snapshot.rawResponses.toMap(),
            rawContextResponses=sample.snapshot.rawContextResponses.toMap()))

    @Synchronized
    fun copySamples(): List<Lfx2012FuelSessionHistory.Sample> = samples.map(::detached)

    /** Separate export of the exact selected reference and latest verified
     * survey. Does not insert an evicted reference into the rolling history. */
    private fun pinnedPairOrEmpty():List<Lfx2012FuelSessionHistory.Sample> {
        val before=reference?:return emptyList()
        val after=samples.lastOrNull()?:return emptyList()
        if(Lfx2012FuelSessionHistory.compareEndpoints(before,after)==null)return emptyList()
        return listOf(detached(before),detached(after))
    }

    @Synchronized
    fun copyPinnedPair():List<Lfx2012FuelSessionHistory.Sample> = pinnedPairOrEmpty()

    /**
     * Capture export rows, aggregate evidence rows and the pinned-reference marker
     * under one lock so a concurrent append/pin cannot mix different generations.
     */
    @Synchronized
    fun snapshotForExport(pinnedComparison:Boolean):ExportSnapshot = ExportSnapshot(
        samples=if(pinnedComparison)pinnedPairOrEmpty() else samples.map(::detached),
        evidenceSamples=samples.map(::detached),
        pinnedReferenceAtUtcMillis=reference?.snapshot?.observedAtUtcMillis
    )

    /** Re-check the exact snapshot atomically immediately before file publication. */
    @Synchronized
    fun matchesExportSnapshot(snapshot:ExportSnapshot,pinnedComparison:Boolean):Boolean =
        (if(pinnedComparison)pinnedPairOrEmpty() else samples.map(::detached))==snapshot.samples &&
            samples.map(::detached)==snapshot.evidenceSamples &&
            reference?.snapshot?.observedAtUtcMillis==snapshot.pinnedReferenceAtUtcMillis

    /** Pin exactly the displayed, latest, physically verified survey. A
     * missing or stale observation cannot replace a previously pinned one. */
    @Synchronized
    fun pinLatest(expectedIdentity:Lfx2012FuelSessionHistory.SessionIdentity,
        expectedTimestamp:Long):Lfx2012FuelSessionHistory.Report? {
        val latest=samples.lastOrNull()?:return null
        if(latest.identity!=expectedIdentity||latest.snapshot.observedAtUtcMillis!=expectedTimestamp||
            expectedIdentity.responder==null||latest.snapshot.verifiedVin!=expectedIdentity.vin||
            latest.snapshot.verifiedResponder!=expectedIdentity.responder||
            !latest.snapshot.hasReportedFuelData)return null
        reference=latest
        return reportOrNull()
    }

    @Synchronized
    fun clearReference():Lfx2012FuelSessionHistory.Report? {
        reference=null
        return reportOrNull()
    }

    /** Clear only the reference belonging to the exact observation still
     * displayed by the caller. A delayed UI action must not clear a reference
     * created by a newer sample/session after the action was enabled. */
    @Synchronized
    fun clearReference(
        expectedIdentity: Lfx2012FuelSessionHistory.SessionIdentity,
        expectedTimestamp: Long
    ): Lfx2012FuelSessionHistory.Report? {
        val latest = samples.lastOrNull() ?: return null
        if (latest.identity != expectedIdentity ||
            latest.snapshot.observedAtUtcMillis != expectedTimestamp) return null
        reference = null
        return reportOrNull()
    }

    @Synchronized
    fun reportOrNull(): Lfx2012FuelSessionHistory.Report? {
        val latest=samples.lastOrNull()?:return null
        val report=Lfx2012FuelSessionHistory.summarize(samples.toList())
        val pinned=reference?:return report
        return report.copy(pinnedReferenceAtUtcMillis=pinned.snapshot.observedAtUtcMillis,
            pinnedEndpoints=Lfx2012FuelSessionHistory.compareEndpoints(pinned,latest))
    }
}
