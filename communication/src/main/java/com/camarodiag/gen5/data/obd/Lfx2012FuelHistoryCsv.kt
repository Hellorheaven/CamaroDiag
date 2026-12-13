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
                readings = sample.snapshot.readings.toList(), operatingContext = sample.snapshot.operatingContext.toList()
            ))
        }
        // Validates VIN/session/source, strict chronology and size before
        // streaming any bytes into a destination file.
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
