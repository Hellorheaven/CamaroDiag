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
        pinnedReferenceAtUtcMillis:Long?=null) {
        require(samples.size in 1..MAX_ROWS)
        val frozen=samples.map{s->s.copy(snapshot=s.snapshot.copy(
            readings=s.snapshot.readings.toList(),operatingContext=s.snapshot.operatingContext.toList(),
            rawResponses=s.snapshot.rawResponses.toMap(),rawContextResponses=s.snapshot.rawContextResponses.toMap()))}
        require(frozen.all { it.physicallyVerified }) { "Fuel export requires verified physical identity." }
        Lfx2012FuelSessionHistory.summarize(frozen)
        require(pinnedReferenceAtUtcMillis == null || pinnedReferenceAtUtcMillis > 0L)
        output.write("schema,vin,session_id,source,utc_millis,verified_responder,pid_hex,availability,value,unit,raw_hex,raw_response,fuel_system_1,fuel_system_2,sample_role\n")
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
                val fields=listOf("lfx-fuel-v4",csv(s.identity.vin),csv(s.identity.sessionId),s.identity.source.name,
                    s.snapshot.observedAtUtcMillis.toString(),s.identity.responder.orEmpty(),
                    String.format(Locale.ROOT,"%02X",pid),availability.name,
                    value?.let{String.format(Locale.ROOT,"%.8f",it)}.orEmpty(),unit,
                    raw?.let{String.format(Locale.ROOT,if(width==2)"%04X" else "%02X",it)}.orEmpty(),
                    csv(rawReply),loop1,loop2,sampleRole)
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
            frozen.none { it.snapshot.observedAtUtcMillis == pinnedReferenceAtUtcMillis }) {
            val identity = frozen.first().identity
            val fields = listOf("lfx-fuel-v4-reference", csv(identity.vin), csv(identity.sessionId),
                identity.source.name, pinnedReferenceAtUtcMillis.toString(), identity.responder.orEmpty(),
                "", "NOT_INCLUDED_IN_ROLLING_WINDOW", "", "", "", "", "", "",
                "PINNED_REFERENCE_NOT_INCLUDED")
            output.write(fields.joinToString(",")+"\n")
        }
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
