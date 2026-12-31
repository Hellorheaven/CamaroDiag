package com.camarodiag.gen5.data.obd

import java.io.StringWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Lfx2012FuelHistoryCsvTest {
    private val pids = Lfx2012FuelReadOnly.PIDS
    private val identity = Lfx2012FuelSessionHistory.SessionIdentity(
        "1G1FA1RXXR0123456", "session-1", Lfx2012FuelReadOnly.Source.J2534, "7E8"
    )

    private fun sample(
        time: Long, ethanol: Int?,
        identity: Lfx2012FuelSessionHistory.SessionIdentity = this.identity
    ): Lfx2012FuelSessionHistory.Sample {
        val survey = Lfx2012FuelReadOnly.Survey(
            Lfx2012FuelReadOnly.Source.J2534, pids.toSet(),
            pids.associateWith { "raw" }
        )
        val bytes = pids.associateWith { pid ->
            when (pid) {
                Lfx2012FuelReadOnly.ETHANOL -> ethanol?.let { intArrayOf(it) }
                else -> intArrayOf(128)
            }
        }
        return Lfx2012FuelSessionHistory.Sample(
            identity, Lfx2012FuelReadOnly.inspect(survey, bytes, time).copy(
                verifiedVin = identity.vin, verifiedResponder = identity.responder)
        )
    }

    @Test fun csvKeepsZeroAndUnavailableEthanolDistinct() {
        val output = StringWriter()
        Lfx2012FuelHistoryCsv.export(
            listOf(sample(100, 0), sample(200, null)), output
        )
        val lines = output.toString().trimEnd().lines()
        assertEquals(11, lines.size)
        assertTrue(lines[0].contains("availability,reported_percent,raw_byte"))
        assertTrue(lines[1].contains(",52,REPORTED,0.00000000,0"))
        assertTrue(lines[6].endsWith(",52,NO_VALID_RESPONSE,,"))
        assertFalse(lines[6].contains(",0.00000000,"))
    }

    @Test fun detailedEndpointRowsUseTheirOwnObservationTimestamp() {
        val output = StringWriter()
        Lfx2012FuelHistoryCsv.exportDetailed(
            listOf(sample(100, 0), sample(200, 128)), output,
            pinnedReferenceAtUtcMillis = 100L,
            evidenceSamples = listOf(sample(100, 0), sample(200, 128))
        )
        val endpointRows = output.toString().trimEnd().lines()
            .drop(1)
            .map { it.split(',') }
            .filter { it.size >= 18 && it[15] == "ENDPOINT_COMPARISON" }
        val before = endpointRows.single { it[16] == "pid_52.before_availability" }
        val after = endpointRows.single { it[16] == "pid_52.after_availability" }
        assertEquals("100", before[4])
        assertEquals("200", after[4])
        val delta = endpointRows.single { it[16] == "pid_52.delta" }
        assertEquals("200", delta[4])
    }

    @Test fun csvEscapesSessionIdentifierAndNeutralizesSpreadsheetFormulas() {
        val output = StringWriter()
        val risky = identity.copy(sessionId = "=SUM(1,2)\"injected")
        Lfx2012FuelHistoryCsv.export(listOf(sample(100, 128, risky)), output)
        assertTrue(output.toString().contains("\"'=SUM(1,2)\"\"injected\""))
    }

    @Test fun invalidMixedSessionHistoryWritesNoPartialCsv() {
        val output = StringWriter()
        val other = identity.copy(sessionId = "different")
        assertTrue(runCatching {
            Lfx2012FuelHistoryCsv.export(
                listOf(sample(100, 0), sample(200, 128, other)), output
            )
        }.isFailure)
        assertEquals("", output.toString())
    }
    @Test fun leadingSpacesCannotHideCsvFormulaPrefix() {
        val output = StringWriter()
        val risky = identity.copy(sessionId = "  =1+1")
        Lfx2012FuelHistoryCsv.export(listOf(sample(100, 0, risky)), output)
        assertTrue(output.toString().contains("\"'  =1+1\""))
    }

    @Test fun sessionIdsWithLineBreaksOrTabsAreRejectedBeforeExport() {
        assertTrue(runCatching {
            identity.copy(sessionId = "session\nsecond")
        }.isFailure)
        assertTrue(runCatching {
            identity.copy(sessionId = "session\tsecond")
        }.isFailure)
        assertTrue(runCatching {
            identity.copy(sessionId = "a".repeat(129))
        }.isFailure)
    }


    @Test fun csvRejectsOversizedHistoryBeforeReadingAnySampleOrWritingHeader() {
        val oversized = object : AbstractList<Lfx2012FuelSessionHistory.Sample>() {
            override val size = Lfx2012FuelSessionHistory.MAX_SNAPSHOTS + 1
            override fun get(index: Int): Lfx2012FuelSessionHistory.Sample =
                error("Oversized history must not be accessed")
        }
        val output = StringWriter()
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            Lfx2012FuelHistoryCsv.export(oversized, output)
        }
        assertEquals("", output.toString())
    }

    @Test fun csvExportsValidatedSnapshotWhenCallerClearsOrMutatesHistoryDuringWrite() {
        val mutableReadings = sample(100, 0).snapshot.readings.toMutableList()
        val first = sample(100, 0).let {
            it.copy(snapshot = it.snapshot.copy(readings = mutableReadings))
        }
        val observations = mutableListOf(first, sample(200, 128))
        val output = object : StringWriter() {
            override fun write(str: String) {
                super.write(str)
                if (str.startsWith("vin,session_id")) {
                    observations.clear()
                    mutableReadings[0] = Lfx2012FuelReadOnly.Reading(
                        Lfx2012FuelReadOnly.ETHANOL,
                        Lfx2012FuelReadOnly.Availability.NO_VALID_RESPONSE
                    )
                }
            }
        }
        Lfx2012FuelHistoryCsv.export(observations, output)
        assertTrue(observations.isEmpty())
        val lines = output.toString().trimEnd().lines()
        assertEquals(11, lines.size)
        assertTrue(lines[1].contains(",52,REPORTED,0.00000000,0"))
        assertTrue(lines[6].contains(",52,REPORTED,"))
    }
}
