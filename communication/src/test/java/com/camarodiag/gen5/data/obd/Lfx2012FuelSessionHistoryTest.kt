package com.camarodiag.gen5.data.obd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Lfx2012FuelSessionHistoryTest {
    private val vin = "1G1FA1RXXR0123456"
    private val source = Lfx2012FuelReadOnly.Source.ELM
    private val identity = Lfx2012FuelSessionHistory.SessionIdentity(vin, "session-1", source, "7E8")

    private fun sample(
        time: Long,
        ethanol: Int?,
        trims: Int? = 128,
        target: Lfx2012FuelSessionHistory.SessionIdentity = identity
    ): Lfx2012FuelSessionHistory.Sample {
        val supported = Lfx2012FuelReadOnly.PIDS.toSet()
        val survey = Lfx2012FuelReadOnly.Survey(
            source, supported,
            Lfx2012FuelReadOnly.PIDS.associateWith { "reported" }
        )
        val raw = Lfx2012FuelReadOnly.PIDS.associateWith { pid ->
            val data = if (pid == Lfx2012FuelReadOnly.ETHANOL) ethanol else trims
            data?.let { intArrayOf(it) }
        }
        return Lfx2012FuelSessionHistory.Sample(
            target, Lfx2012FuelReadOnly.inspect(survey, raw, time).copy(
                verifiedVin = target.vin, verifiedResponder = target.responder)
        )
    }

    @Test fun reportedZeroIsPreservedAndUnavailableReadingIsNotConvertedToZero() {
        val report = Lfx2012FuelSessionHistory.summarize(
            listOf(sample(100L, 0), sample(200L, null), sample(300L, 128))
        )
        val ethanol = report.readings.first { it.pid == Lfx2012FuelReadOnly.ETHANOL }
        assertEquals(2, ethanol.reportedCount)
        assertEquals(1, ethanol.noResponseCount)
        assertEquals(0.0, ethanol.firstReported!!, 0.0)
        assertTrue(ethanol.lastReported!! > 0.0)
        assertEquals(300L, ethanol.lastReportedAtUtcMillis)
        assertEquals(ethanol.lastReported, ethanol.currentSnapshotPercent)
        assertEquals(0.0, ethanol.minimum!!, 0.0)
        assertEquals(0L, report.startedAtUtcMillis - 100L)
        assertFalse(report.sensorOrFlexFuelCalibrationVerified)
    }

    @Test fun absentMeasurementsDoNotProduceInventedDeltas() {
        val report = Lfx2012FuelSessionHistory.summarize(
            listOf(sample(1L, null, null), sample(2L, 200, null))
        )
        val trim = report.readings.first { it.pid == Lfx2012FuelReadOnly.STFT_BANK_1 }
        assertEquals(0, trim.reportedCount)
        assertEquals(2, trim.noResponseCount)
        assertNull(trim.minimum)
        assertNull(trim.delta)
        val ethanol = report.readings.first { it.pid == Lfx2012FuelReadOnly.ETHANOL }
        assertEquals(1, ethanol.reportedCount)
        assertEquals(2L, ethanol.lastReportedAtUtcMillis)
        assertEquals(ethanol.lastReported, ethanol.currentSnapshotPercent)
        assertNull(ethanol.delta)
    }

    @Test fun previousFuelObservationIsNotReportedAsCurrentAfterLostPidReply() {
        val report = Lfx2012FuelSessionHistory.summarize(
            listOf(sample(100L, 128), sample(200L, null), sample(300L, null))
        )
        val ethanol = report.readings.first { it.pid == Lfx2012FuelReadOnly.ETHANOL }
        assertEquals(1, ethanol.reportedCount)
        assertEquals(2, ethanol.noResponseCount)
        assertEquals(100L, ethanol.lastReportedAtUtcMillis)
        assertTrue(ethanol.lastReported != null)
        assertNull(ethanol.currentSnapshotPercent)
        val trim = report.readings.first { it.pid == Lfx2012FuelReadOnly.STFT_BANK_1 }
        assertEquals(300L, trim.lastReportedAtUtcMillis)
        assertTrue(trim.currentSnapshotPercent != null)
    }

    @Test fun aHistoryCannotMixSessionsOrOutOfOrderSnapshots() {
        val another = identity.copy(sessionId = "different")
        assertTrue(runCatching {
            Lfx2012FuelSessionHistory.summarize(
                listOf(sample(1L, 0), sample(2L, 128, target = another))
            )
        }.isFailure)
        assertTrue(runCatching {
            Lfx2012FuelSessionHistory.summarize(listOf(sample(2L, 0), sample(1L, 0)))
        }.isFailure)
        assertTrue(runCatching {
            Lfx2012FuelSessionHistory.summarize(listOf(sample(1L, 0), sample(1L, 0)))
        }.isFailure)
    }

    @Test fun emptyAndOversizedHistoryAreRejected() {
        assertTrue(runCatching {
            Lfx2012FuelSessionHistory.summarize(emptyList())
        }.isFailure)
        val repeated = (1L..513L).map { sample(it, 0) }
        assertTrue(runCatching {
            Lfx2012FuelSessionHistory.summarize(repeated)
        }.isFailure)
    }
    @Test fun endpointComparisonRequiresPhysicalIdentityAndNeverSubstitutesMissingValues() {
        val scope=identity.copy(responder="7E8")
        fun physical(time:Long,ethanol:Int?):Lfx2012FuelSessionHistory.Sample {
            val s=sample(time,ethanol)
            return Lfx2012FuelSessionHistory.Sample(scope,s.snapshot.copy(
                verifiedVin=vin,verifiedResponder="7E8"))
        }
        val first=physical(100L,0)
        val middle=physical(200L,128)
        val last=physical(300L,null)
        val report=Lfx2012FuelSessionHistory.summarize(listOf(first,middle,last))
        val endpoints=requireNotNull(report.endpoints)
        val ethanol=endpoints.readings.single { it.pid==Lfx2012FuelReadOnly.ETHANOL }
        assertEquals(0.0,requireNotNull(ethanol.before.percent),0.0)
        assertNull(ethanol.after.percent)
        assertNull(ethanol.deltaPercentagePoints)
        assertEquals(100L,endpoints.beforeAtUtcMillis)
        assertEquals(300L,endpoints.afterAtUtcMillis)
        assertFalse(endpoints.activationVerified)
        val changed=requireNotNull(Lfx2012FuelSessionHistory.compareEndpoints(first,middle))
        assertTrue(requireNotNull(changed.readings.single { it.pid==0x52 }.deltaPercentagePoints)>0)
        assertNull(Lfx2012FuelSessionHistory.compareEndpoints(middle,first))
        assertNull(Lfx2012FuelSessionHistory.compareEndpoints(first,last.copy(identity=scope.copy(sessionId="different"))))
        val unverified = identity.copy(responder = null)
        assertNull(Lfx2012FuelSessionHistory.compareEndpoints(
            sample(1L, 0).copy(identity = unverified, snapshot = sample(1L, 0).snapshot.copy(verifiedVin = null, verifiedResponder = null)),
            sample(2L, 128).copy(identity = unverified, snapshot = sample(2L, 128).snapshot.copy(verifiedVin = null, verifiedResponder = null))))
    }
    @Test fun unverifiedRawReadingsCannotEnterVehicleStatisticsOrExport() {
        val raw = sample(100, 255)
        val unverified = raw.copy(identity = identity.copy(responder = null),
            snapshot = raw.snapshot.copy(verifiedVin = null, verifiedResponder = null))
        val row = Lfx2012FuelSessionHistory.summarize(listOf(unverified))
            .readings.first { it.pid == Lfx2012FuelReadOnly.ETHANOL }
        assertEquals(0, row.reportedCount)
        assertEquals(1, row.unverifiedCount)
        assertEquals(0, row.noResponseCount)
        assertNull(row.currentSnapshotPercent)
        val writer = java.io.StringWriter()
        assertTrue(runCatching { Lfx2012FuelHistoryCsv.export(listOf(unverified), writer) }.isFailure)
        assertEquals("", writer.toString())
        assertFalse(Lfx2012FuelHistoryExportPolicy.canPublish(listOf(unverified), listOf(unverified), false))
    }

}
