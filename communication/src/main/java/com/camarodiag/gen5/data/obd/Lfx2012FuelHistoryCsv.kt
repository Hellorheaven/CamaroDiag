package com.camarodiag.gen5.data.obd

import java.io.Writer
import java.util.Locale

/**
 * Machine-readable, read-only export of one previously validated physical
 * LFX fuel observation session. No ECU communication or calibration action.
 *
 * Empty numeric cells mean "no measurement", never 0%. Availability is
 * exported separately to distinguish unsupported from invalid responses.
 */
object Lfx2012FuelHistoryCsv {
    private const val MAX_ROWS = Lfx2012FuelSessionHistory.MAX_SNAPSHOTS

    fun export(
        samples: List<Lfx2012FuelSessionHistory.Sample>,
        output: Writer
    ) {
        // Enforce the input bound before allocating a detached history.
        require(samples.size in 1..MAX_ROWS) { "Invalid fuel history size" }
        // Freeze both the sample list and each nested readings list before
        // validation. The UI may append/clear observations while a slow Writer
        // is exporting; never mix validated rows with later mutations.
        val frozen = samples.map { sample ->
            sample.copy(snapshot = sample.snapshot.copy(
                readings = sample.snapshot.readings.toList(), operatingContext = sample.snapshot.operatingContext.toList(),
                rawResponses = sample.snapshot.rawResponses.toMap(),
                rawContextResponses = sample.snapshot.rawContextResponses.toMap()
            ))
        }
        // Validates VIN/session/source, strict chronology and size before
        // streaming any bytes into a destination file.
        require(frozen.all { it.physicallyVerified }) { "Fuel export requires verified physical identity." }
        Lfx2012FuelSessionHistory.summarize(frozen)
        require(frozen.size <= MAX_ROWS)
        output.write(
            "vin,session_id,source,utc_millis,verified_responder,pid_hex,availability,reported_percent,raw_byte\n"
        )
        for (sample in frozen) {
            val identity = sample.identity
            fun writeRow(pid: Int, availability: Lfx2012FuelReadOnly.Availability,
                percent: Double?, raw: Int?) {
                output.write(csv(identity.vin))
                output.write(','.code)
                output.write(csv(identity.sessionId))
                output.write(','.code)
                output.write(identity.source.name)
                output.write(','.code)
                output.write(sample.snapshot.observedAtUtcMillis.toString())
                output.write(','.code)
                output.write(identity.responder.orEmpty())
                output.write(','.code)
                output.write(String.format(Locale.ROOT, "%02X", pid))
                output.write(','.code)
                output.write(availability.name)
                output.write(','.code)
                if (percent != null) {
                    output.write(String.format(Locale.ROOT, "%.8f", percent))
                }
                output.write(','.code)
                if (raw != null) output.write(raw.toString())
                output.write('\n'.code)
            }
            for (reading in sample.snapshot.readings) {
                writeRow(reading.pid, reading.availability, reading.percent, reading.raw)
            }
            // PID 51 is an enumeration, never an ethanol percentage.
            sample.snapshot.fuelType?.let { type ->
                writeRow(Lfx2012FuelReadOnly.FUEL_TYPE, type.availability, null, type.raw)
            }
        }
        output.flush()
    }

    /** Detailed V3 export preserves raw transport replies separately from
     * decoded bytes and keeps physical dimensions in explicit units. */
    fun exportDetailed(samples:List<Lfx2012FuelSessionHistory.Sample>,output:Writer,
        pinnedReferenceAtUtcMillis:Long?=null,
        evidenceSamples:List<Lfx2012FuelSessionHistory.Sample> = samples) {
        require(samples.size in 1..MAX_ROWS)
        val frozen=samples.map{s->s.copy(snapshot=s.snapshot.copy(
            readings=s.snapshot.readings.toList(),operatingContext=s.snapshot.operatingContext.toList(),
            rawResponses=s.snapshot.rawResponses.toMap(),rawContextResponses=s.snapshot.rawContextResponses.toMap()))}
        require(frozen.all { it.physicallyVerified }) { "Fuel export requires verified physical identity." }
        val frozenEvidence=evidenceSamples.map{s->s.copy(snapshot=s.snapshot.copy(
            readings=s.snapshot.readings.toList(),operatingContext=s.snapshot.operatingContext.toList(),
            rawResponses=s.snapshot.rawResponses.toMap(),rawContextResponses=s.snapshot.rawContextResponses.toMap()))}
        require(frozenEvidence.isNotEmpty() && frozenEvidence.size<=MAX_ROWS)
        require(frozenEvidence.all { it.identity==frozen.first().identity }) {
            "Fuel evidence summary must use the same physical session identity."
        }
        val evidence=Lfx2012FuelEvidence.summarize(frozenEvidence)
        require(pinnedReferenceAtUtcMillis == null || pinnedReferenceAtUtcMillis > 0L)
        output.write("schema,vin,session_id,source,utc_millis,verified_responder,pid_hex,availability,value,unit,raw_hex,raw_response,fuel_system_1,fuel_system_2,sample_role,record_type,evidence_key,evidence_value\n")
        for((sampleIndex,s) in frozen.withIndex()){
            val isPinnedReference = s.snapshot.observedAtUtcMillis == pinnedReferenceAtUtcMillis
            val isLatest = sampleIndex == frozen.lastIndex
            val sampleRole = when {
                isPinnedReference && isLatest -> "PINNED_REFERENCE_AND_LATEST"
                isPinnedReference -> "PINNED_REFERENCE"
                isLatest -> "LATEST"
                else -> "HISTORY"
            }
            fun row(pid:Int,availability:Lfx2012FuelReadOnly.Availability,value:Double?,unit:String,raw:Int?,width:Int,
                loop1:String="",loop2:String=""){
                val rawReply = when (pid) {
                    Lfx2012FuelReadOnly.FUEL_TYPE -> s.snapshot.rawFuelTypeResponse
                    in LfxFuelOperatingContext.PIDS -> s.snapshot.rawContextResponses[pid]
                    else -> s.snapshot.rawResponses[pid]
                }.orEmpty()
                val fields=listOf("lfx-fuel-v6",csv(s.identity.vin),csv(s.identity.sessionId),s.identity.source.name,
                    s.snapshot.observedAtUtcMillis.toString(),s.identity.responder.orEmpty(),
                    String.format(Locale.ROOT,"%02X",pid),availability.name,
                    value?.let{String.format(Locale.ROOT,"%.8f",it)}.orEmpty(),unit,
                    raw?.let{String.format(Locale.ROOT,if(width==2)"%04X" else "%02X",it)}.orEmpty(),
                    csv(rawReply),loop1,loop2,sampleRole,"OBSERVATION","","")
                output.write(fields.joinToString(",")+"\n")
            }
            for(r in s.snapshot.readings)row(r.pid,r.availability,r.percent,"percent",r.raw,1)
            s.snapshot.fuelType?.let{row(Lfx2012FuelReadOnly.FUEL_TYPE,it.availability,null,"enum",it.raw,1)}
            for(r in s.snapshot.operatingContext){
                val unit=when(r.pid){
                    LfxFuelOperatingContext.FUEL_SYSTEM->"enum"
                    LfxFuelOperatingContext.LOAD->"percent"
                    LfxFuelOperatingContext.COOLANT->"degC"
                    else->"rpm"
                }
                row(r.pid,r.availability,r.value,unit,r.raw,requireNotNull(LfxFuelOperatingContext.width(r.pid)),
                    r.fuelSystem1?.name.orEmpty(),r.fuelSystem2?.name.orEmpty())
            }
        }
        // A pinned reference can outlive the 512-sample rolling window.
        if (pinnedReferenceAtUtcMillis != null &&
            frozenEvidence.none { it.snapshot.observedAtUtcMillis == pinnedReferenceAtUtcMillis }) {
            val identity = frozen.first().identity
            val fields = listOf("lfx-fuel-v6", csv(identity.vin), csv(identity.sessionId),
                identity.source.name, pinnedReferenceAtUtcMillis.toString(), identity.responder.orEmpty(),
                "", "NOT_INCLUDED_IN_ROLLING_WINDOW", "", "", "", "", "", "",
                "PINNED_REFERENCE_NOT_INCLUDED","REFERENCE_METADATA",
                "pinned_reference_status","PINNED_REFERENCE_NOT_INCLUDED")
            output.write(fields.joinToString(",")+"\n")
        }
        // Export the exact endpoint comparison using the same model consumed by
        // the history UI. Availability is retained independently for each end;
        // a delta is emitted only when both endpoints contain qualified values.
        val endpointIdentity=frozen.first().identity
        val endpointComparison=if(frozen.size>=2)
            Lfx2012FuelSessionHistory.compareEndpoints(frozen.first(),frozen.last()) else null
        fun endpointRow(pid:Int?,key:String,value:String,unit:String="label",atUtcMillis:Long?=null) {
            val fields=listOf("lfx-fuel-v6",csv(endpointIdentity.vin),csv(endpointIdentity.sessionId),
                endpointIdentity.source.name,atUtcMillis?.toString() ?: endpointComparison?.afterAtUtcMillis?.toString()
                    ?: frozen.last().snapshot.observedAtUtcMillis.toString(),
                endpointIdentity.responder.orEmpty(),pid?.let{String.format(Locale.ROOT,"%02X",it)}.orEmpty(),
                "DERIVED_EVIDENCE","",unit,"","","","","",
                "ENDPOINT_COMPARISON",key,value)
            output.write(fields.joinToString(",")+"\n")
        }
        if(endpointComparison!=null) {
            endpointRow(null,"before.utc_millis",endpointComparison.beforeAtUtcMillis.toString(),"utc_millis",endpointComparison.beforeAtUtcMillis)
            endpointRow(null,"after.utc_millis",endpointComparison.afterAtUtcMillis.toString(),"utc_millis",endpointComparison.afterAtUtcMillis)
            endpointRow(null,"scope","FIRST_TO_LATEST_ENDPOINTS")
            endpointComparison.readings.forEach { endpoint ->
                val prefix="pid_"+endpoint.pid.toString(16).uppercase(Locale.ROOT).padStart(2,'0')
                endpointRow(endpoint.pid,"$prefix.before_availability",endpoint.before.availability.name,atUtcMillis=endpointComparison.beforeAtUtcMillis)
                endpointRow(endpoint.pid,"$prefix.after_availability",endpoint.after.availability.name,atUtcMillis=endpointComparison.afterAtUtcMillis)
                endpoint.deltaPercentagePoints?.let {
                    endpointRow(endpoint.pid,"$prefix.delta",it.toString(),"percentage_points")
                }
            }
            endpointComparison.beforeFuelType?.let {
                endpointRow(Lfx2012FuelReadOnly.FUEL_TYPE,"fuel_type.before_availability",it.availability.name,atUtcMillis=endpointComparison.beforeAtUtcMillis)
                it.raw?.let{raw->endpointRow(Lfx2012FuelReadOnly.FUEL_TYPE,"fuel_type.before_raw",raw.toString(16).uppercase(Locale.ROOT),"enum_hex",endpointComparison.beforeAtUtcMillis)}
            } ?: endpointRow(Lfx2012FuelReadOnly.FUEL_TYPE,"fuel_type.before_availability","NOT_CAPTURED",atUtcMillis=endpointComparison.beforeAtUtcMillis)
            endpointComparison.afterFuelType?.let {
                endpointRow(Lfx2012FuelReadOnly.FUEL_TYPE,"fuel_type.after_availability",it.availability.name,atUtcMillis=endpointComparison.afterAtUtcMillis)
                it.raw?.let{raw->endpointRow(Lfx2012FuelReadOnly.FUEL_TYPE,"fuel_type.after_raw",raw.toString(16).uppercase(Locale.ROOT),"enum_hex",endpointComparison.afterAtUtcMillis)}
            } ?: endpointRow(Lfx2012FuelReadOnly.FUEL_TYPE,"fuel_type.after_availability","NOT_CAPTURED",atUtcMillis=endpointComparison.afterAtUtcMillis)
            endpointComparison.reportedFuelTypeChanged?.let {
                endpointRow(Lfx2012FuelReadOnly.FUEL_TYPE,"fuel_type.reported_raw_changed",it.toString(),"boolean")
            }
            endpointComparison.operatingContext.forEach { endpoint ->
                val prefix="context_pid_"+endpoint.pid.toString(16).uppercase(Locale.ROOT).padStart(2,'0')
                val before=endpoint.before
                val after=endpoint.after
                endpointRow(endpoint.pid,"$prefix.before_availability",before?.availability?.name ?: "NOT_CAPTURED",atUtcMillis=endpointComparison.beforeAtUtcMillis)
                endpointRow(endpoint.pid,"$prefix.after_availability",after?.availability?.name ?: "NOT_CAPTURED",atUtcMillis=endpointComparison.afterAtUtcMillis)
                val unit=when(endpoint.pid) {
                    LfxFuelOperatingContext.FUEL_SYSTEM -> "enum"
                    LfxFuelOperatingContext.LOAD -> "percent"
                    LfxFuelOperatingContext.COOLANT -> "degC"
                    else -> "rpm"
                }
                endpoint.delta?.let { endpointRow(endpoint.pid,"$prefix.delta",it.toString(),
                    if(endpoint.pid==LfxFuelOperatingContext.LOAD) "percentage_points" else unit) }
                endpoint.rawEqual?.let { endpointRow(endpoint.pid,"$prefix.raw_equal",it.toString(),"boolean") }
            }
        } else {
            endpointRow(null,"comparison.status","NOT_ENOUGH_ENDPOINTS")
        }
        // Mirror the evidence panel's aggregate scope explicitly. For a pinned
        // comparison export, observation rows contain only the two endpoints,
        // while these derived rows still describe the complete rolling window.
        val identity=frozen.first().identity
        fun evidenceRow(key:String,value:String,unit:String="count") {
            val fields=listOf("lfx-fuel-v6",csv(identity.vin),csv(identity.sessionId),
                identity.source.name,frozenEvidence.last().snapshot.observedAtUtcMillis.toString(),
                identity.responder.orEmpty(),"","DERIVED_EVIDENCE","",unit,"","","","","",
                "EVIDENCE_SUMMARY",key,value)
            output.write(fields.joinToString(",")+"\n")
        }
        val discovery = identity.j2534Discovery
        evidenceRow("transport.j2534_automatic_discovery.status",
            if (discovery != null) "CURRENT_SESSION_PROFILE_CONFIRMED"
            else if (identity.source == Lfx2012FuelReadOnly.Source.J2534) "J2534_MANUAL_OR_UNAVAILABLE"
            else "NOT_APPLICABLE_NON_J2534","label")
        evidenceRow("transport.j2534_automatic_discovery.ecu_identity_established","false","boolean")
        if (discovery != null) {
            evidenceRow("transport.j2534_automatic_discovery.source","WINDOWS_J2534_MODE01_PID00","label")
            evidenceRow("transport.j2534_automatic_discovery.session_epoch",
                checkNotNull(identity.j2534TransportSessionEpoch).toString())
            evidenceRow("transport.j2534_automatic_discovery.request_can_id",discovery.requestCanId,"hex")
            evidenceRow("transport.j2534_automatic_discovery.response_can_id",discovery.responseCanId,"hex")
            evidenceRow("transport.j2534_automatic_discovery.protocol_number",discovery.protocolNumber.toString())
            evidenceRow("transport.j2534_automatic_discovery.request_payload",discovery.requestPayloadHex,"hex")
            evidenceRow("transport.j2534_automatic_discovery.response_payload",discovery.responsePayloadHex,"hex")
        }
        evidenceRow("scope","ROLLING_HISTORY","label")
        evidenceRow("window.started_at_utc_millis",frozenEvidence.first().snapshot.observedAtUtcMillis.toString(),"utc_millis")
        evidenceRow("window.ended_at_utc_millis",frozenEvidence.last().snapshot.observedAtUtcMillis.toString(),"utc_millis")
        evidenceRow("latest_survey_verified",evidence.latestSurveyVerified.toString(),"boolean")
        evidenceRow("survey_count",evidence.surveyCount.toString())
        evidenceRow("identity_verified_count",evidence.identityVerifiedCount.toString())
        evidenceRow("ethanol_reported_count",evidence.ethanolReportedCount.toString())
        evidenceRow("fuel_type_reported_count",evidence.fuelTypeReportedCount.toString())
        evidenceRow("contextual_fuel_survey_count",evidence.contextualFuelSurveyCount.toString())
        evidence.ethanolEvidence?.let { e ->
            evidenceRow("ethanol.reported",e.reported.toString())
            evidenceRow("ethanol.zero_raw",e.zeroRaw.toString())
            evidenceRow("ethanol.full_scale_raw",e.fullScaleRaw.toString())
            evidenceRow("ethanol.with_fuel_type",e.withFuelType.toString())
            evidenceRow("ethanol.with_both_trim_pairs",e.withBothTrimPairs.toString())
            evidenceRow("ethanol.with_operating_context",e.withOperatingContext.toString())
            e.minimum?.let{evidenceRow("ethanol.minimum",it.toString(),"percent")}
            e.maximum?.let{evidenceRow("ethanol.maximum",it.toString(),"percent")}
            e.latest?.let{evidenceRow("ethanol.latest",it.toString(),"percent")}
        }
        evidence.fuelTypeEvidence?.let { e ->
            evidenceRow("fuel_type.reported",e.reported.toString())
            evidenceRow("fuel_type.recognized",e.recognized.toString())
            evidenceRow("fuel_type.distinct_recognized_types",e.distinctRecognizedTypes.toString())
            evidenceRow("fuel_type.unsupported",e.unsupported.toString())
            evidenceRow("fuel_type.no_response",e.noResponse.toString())
            evidenceRow("fuel_type.not_requested",e.notRequested.toString())
            e.counts.forEach { row ->
                val code=row.raw.toString(16).uppercase(Locale.ROOT).padStart(2,'0')
                evidenceRow("fuel_type.raw_"+code+".count",row.count.toString())
            }
        }
        for ((key,pair) in listOf("short_term" to evidence.shortTerm,"long_term" to evidence.longTerm)) {
            evidenceRow("$key.count",pair.count.toString())
            pair.minimumDifference?.let{evidenceRow("$key.minimum_difference",it.toString(),"percentage_points")}
            pair.maximumDifference?.let{evidenceRow("$key.maximum_difference",it.toString(),"percentage_points")}
            pair.meanDifference?.let{evidenceRow("$key.mean_difference",it.toString(),"percentage_points")}
            pair.current?.let {
                evidenceRow("$key.current.bank1",it.bank1.toString(),"percent")
                evidenceRow("$key.current.bank2",it.bank2.toString(),"percent")
                evidenceRow("$key.current.difference",it.differencePercentagePoints.toString(),"percentage_points")
            }
            pair.lastPairAtUtcMillis?.let{evidenceRow("$key.last_pair_utc_millis",it.toString(),"utc_millis")}
        }
        evidence.contextCoverage.forEach { row ->
            val prefix="context.pid_"+row.pid.toString(16).uppercase(Locale.ROOT).padStart(2,'0')
            evidenceRow("$prefix.reported",row.reported.toString())
            evidenceRow("$prefix.unsupported",row.unsupported.toString())
            evidenceRow("$prefix.no_response",row.noResponse.toString())
            evidenceRow("$prefix.not_requested",row.notRequested.toString())
        }
        evidenceRow("comparison.pinned_reference_utc_millis",
            pinnedReferenceAtUtcMillis?.toString().orEmpty(),"utc_millis")
        evidenceRow("comparison.latest_endpoint_utc_millis",
            frozen.last().snapshot.observedAtUtcMillis.toString(),"utc_millis")
        evidenceRow("comparison.endpoint_scope",if(pinnedReferenceAtUtcMillis!=null)
            "PINNED_REFERENCE_TO_LATEST" else "SELECTED_HISTORY_WINDOW","label")
        output.flush()
    }

    private fun csv(value: String): String {
        // Prevent CSV formulas in arbitrary session IDs without altering the
        // underlying stored identity. Double-quote escaping is standard CSV.
        val firstNonSpace = value.trimStart()
        val unsafeFormula = firstNonSpace.startsWith('=') ||
            firstNonSpace.startsWith('+') || firstNonSpace.startsWith('-') ||
            firstNonSpace.startsWith('@')
        val sanitized = if (unsafeFormula) "'$value" else value
        return "\"" + sanitized.replace("\"", "\"\"") + "\""
    }
}
