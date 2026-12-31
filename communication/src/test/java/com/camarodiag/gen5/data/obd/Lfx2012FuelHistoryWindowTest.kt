package com.camarodiag.gen5.data.obd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Lfx2012FuelHistoryWindowTest {
    private val vin = "1G1FA1RXXR0123456"
    private val source = Lfx2012FuelReadOnly.Source.ELM
    private val identity = Lfx2012FuelSessionHistory.SessionIdentity(vin, "session-1", source, "7E8")

    private fun observation(time: Long, rawEthanol: Int?): Lfx2012FuelReadOnly.Snapshot {
        val pids = Lfx2012FuelReadOnly.PIDS
        val survey = Lfx2012FuelReadOnly.Survey(
            source, pids.toSet(), pids.associateWith { "reported" }
        )
        val bytes = pids.associateWith { pid ->
            if (pid == Lfx2012FuelReadOnly.ETHANOL) rawEthanol?.let { intArrayOf(it) }
            else intArrayOf(128)
        }
        return Lfx2012FuelReadOnly.inspect(survey, bytes, time).copy(verifiedVin = vin, verifiedResponder = "7E8")
    }

    @Test fun preservesRealZeroAndMissingPidWithoutInventingAZero() {
        val window = Lfx2012FuelHistoryWindow()
        window.append(identity, observation(1L, 0))
        window.append(identity, observation(2L, null))
        val summary = window.reportOrNull()!!
            .readings.first { it.pid == Lfx2012FuelReadOnly.ETHANOL }
        assertEquals(1, summary.reportedCount)
        assertEquals(1, summary.noResponseCount)
        assertEquals(0.0, summary.minimum!!, 0.0)
        assertNull(summary.delta)
    }

    @Test fun changeOfSessionAndTimestampReversalCannotCombineReadings() {
        val window = Lfx2012FuelHistoryWindow()
        window.append(identity, observation(100L, 0))
        val changed = identity.copy(sessionId = "session-2")
        assertEquals(1, window.append(changed, observation(101L, 255)).count)
        assertEquals(changed, window.reportOrNull()!!.session)
        assertEquals(1, window.append(changed, observation(99L, 128)).count)
        assertEquals(99L, window.reportOrNull()!!.startedAtUtcMillis)
        window.clear()
        assertNull(window.reportOrNull())
        assertTrue(window.copySamples().isEmpty())
    }

    @Test fun boundedWindowDropsOldestWithoutForgettingTheCurrentSession() {
        val window = Lfx2012FuelHistoryWindow()
        for (time in 1L..513L) {
            window.append(identity, observation(time, 128))
        }
        val report = window.reportOrNull()!!
        assertEquals(512, report.count)
        assertEquals(2L, report.startedAtUtcMillis)
        assertEquals(513L, report.endedAtUtcMillis)
        assertEquals(512, window.copySamples().size)
        assertEquals(identity, report.session)
    }

    @Test fun returnedSampleListDoesNotExposeTheInternalQueue() {
        val window = Lfx2012FuelHistoryWindow()
        window.append(identity, observation(1L, 0))
        val snapshot = window.copySamples()
        assertEquals(1, snapshot.size)
        window.clear()
        assertEquals(1, snapshot.size)
        assertTrue(window.copySamples().isEmpty())
    }
    @Test fun mutableAcquisitionAndExportBuffersCannotRewriteRetainedMeasurements() {
        val window = Lfx2012FuelHistoryWindow()
        val original = observation(1L, 0)
        val mutableReadings = original.readings.toMutableList()
        window.append(identity, original.copy(readings = mutableReadings))
        mutableReadings[0] = observation(2L, 255).readings[0]
        val exported = window.copySamples().single().snapshot.readings
        (exported as? MutableList<Lfx2012FuelReadOnly.Reading>)?.let {
            it[0] = observation(3L, 128).readings[0]
        }
        assertEquals(0.0, window.copySamples().single().snapshot.ethanolPercent!!, 0.0)
        assertEquals(0.0, window.reportOrNull()!!.readings.first {
            it.pid == Lfx2012FuelReadOnly.ETHANOL
        }.currentSnapshotPercent!!, 0.0)
    }

    @Test fun invalidatedAcquisitionBufferIsRejectedBeforeReplacingHistory() {
        val window = Lfx2012FuelHistoryWindow()
        window.append(identity, observation(1L, 0))
        val readings = observation(2L, 255).readings.toMutableList()
        val invalidated = observation(2L, 255).copy(readings = readings)
        readings.clear()
        assertTrue(runCatching {
            window.append(identity.copy(sessionId = "new-session"), invalidated)
        }.isFailure)
        assertEquals(identity, window.reportOrNull()!!.session)
        assertEquals(0.0, window.copySamples().single().snapshot.ethanolPercent!!, 0.0)
    }

    @Test fun differentAdapterSourceIsRejectedWithoutCorruptingPriorHistory() {
        val window = Lfx2012FuelHistoryWindow()
        window.append(identity, observation(1L, 0))
        val wrongSource = identity.copy(source = Lfx2012FuelReadOnly.Source.J2534)
        assertTrue(runCatching {
            window.append(wrongSource, observation(2L, 128))
        }.isFailure)
        assertEquals(1, window.reportOrNull()!!.count)
        assertEquals(identity, window.reportOrNull()!!.session)
    }

    @Test fun repeatedTimestampStartsNewSeriesRatherThanMergingSamples() {
        val window = Lfx2012FuelHistoryWindow()
        window.append(identity, observation(100L, 0))
        val report = window.append(identity, observation(100L, 255))
        assertEquals(1, report.count)
        assertEquals(100.0, report.readings.first {
            it.pid == Lfx2012FuelReadOnly.ETHANOL
        }.maximum!!, 0.0)
        assertEquals(1, window.copySamples().size)
    }


    private val verifiedIdentity=identity.copy(responder="7E8")
    private fun verified(time:Long,ethanol:Int?)=observation(time,ethanol).copy(
        verifiedVin=vin,verifiedResponder="7E8")

    @Test fun explicitBaselineSurvivesRollingEvictionWithoutChangingTheExportWindow(){
        val window=Lfx2012FuelHistoryWindow()
        window.append(verifiedIdentity,verified(1,0))
        val pinned=requireNotNull(window.pinLatest(verifiedIdentity,1))
        assertEquals(1L,pinned.pinnedReferenceAtUtcMillis)
        assertNull(pinned.pinnedEndpoints)
        for(time in 2L..513L)window.append(verifiedIdentity,verified(time,255))
        val report=requireNotNull(window.reportOrNull())
        assertEquals(2L,report.startedAtUtcMillis)
        assertEquals(1L,report.pinnedReferenceAtUtcMillis)
        val endpoint=requireNotNull(report.pinnedEndpoints)
        assertEquals(1L,endpoint.beforeAtUtcMillis)
        assertEquals(513L,endpoint.afterAtUtcMillis)
        assertEquals(100.0,requireNotNull(endpoint.readings.first().deltaPercentagePoints),0.0)
        assertEquals(512,window.copySamples().size)
        assertEquals(2L,window.copySamples().first().snapshot.observedAtUtcMillis)
        val pair=window.copyPinnedPair()
        assertEquals(listOf(1L,513L),pair.map{it.snapshot.observedAtUtcMillis})
        val csv=java.io.StringWriter()
        Lfx2012FuelHistoryCsv.exportDetailed(pair,csv)
        assertTrue(csv.toString().startsWith("schema,vin,session_id,source,utc_millis"))
        assertEquals(11,csv.toString().trimEnd().lines().size)
        assertTrue(Lfx2012FuelHistoryExportPolicy.canPublish(pair,window.copyPinnedPair(),false))
        assertFalsePairPublication(window,pair)
        assertNull(window.clearReference()?.pinnedReferenceAtUtcMillis)
        assertNull(window.reportOrNull()?.pinnedEndpoints)
    }

    private fun assertFalsePairPublication(window:Lfx2012FuelHistoryWindow,pair:List<Lfx2012FuelSessionHistory.Sample>){
        assertTrue(!Lfx2012FuelHistoryExportPolicy.canPublish(pair,window.copyPinnedPair(),true))
        val exposed=pair.first().snapshot.readings
        (exposed as? MutableList<Lfx2012FuelReadOnly.Reading>)?.let{
            it[0]=verified(1,128).readings[0]
        }
        assertEquals(0.0,window.copyPinnedPair().first().snapshot.ethanolPercent!!,0.0)
        val captured=window.copyPinnedPair()
        window.pinLatest(verifiedIdentity,513)
        assertTrue(window.copyPinnedPair().isEmpty())
        assertTrue(!Lfx2012FuelHistoryExportPolicy.canPublish(captured,window.copyPinnedPair(),false))
    }

    @Test fun exportSnapshotKeepsEvictedReferenceAndDetectsHistoryOrPinChanges() {
        val window=Lfx2012FuelHistoryWindow()
        window.append(verifiedIdentity,verified(1,0))
        window.pinLatest(verifiedIdentity,1)
        for(time in 2L..513L)window.append(verifiedIdentity,verified(time,255))

        val captured=window.snapshotForExport(pinnedComparison=true)
        assertEquals(listOf(1L,513L),captured.samples.map{it.snapshot.observedAtUtcMillis})
        assertEquals(512,captured.evidenceSamples.size)
        assertEquals(2L,captured.evidenceSamples.first().snapshot.observedAtUtcMillis)
        assertEquals(513L,captured.evidenceSamples.last().snapshot.observedAtUtcMillis)
        assertEquals(1L,captured.pinnedReferenceAtUtcMillis)
        assertTrue(window.matchesExportSnapshot(captured,pinnedComparison=true))

        window.append(verifiedIdentity,verified(514,128))
        assertTrue(!window.matchesExportSnapshot(captured,pinnedComparison=true))

        val latest=window.snapshotForExport(pinnedComparison=true)
        assertTrue(window.matchesExportSnapshot(latest,pinnedComparison=true))
        window.pinLatest(verifiedIdentity,514)
        assertTrue(!window.matchesExportSnapshot(latest,pinnedComparison=true))
    }

    @Test fun staleUnverifiedAndEmptySurveysCannotPinOrOverwriteReference(){
        val window=Lfx2012FuelHistoryWindow()
        val unverified = identity.copy(responder = null)
        window.append(unverified, observation(1,0).copy(verifiedVin = null, verifiedResponder = null))
        assertNull(window.pinLatest(unverified,1))
        window.append(verifiedIdentity,verified(2,0))
        assertNull(window.pinLatest(verifiedIdentity,1))
        assertNull(window.pinLatest(verifiedIdentity.copy(sessionId="other"),2))
        assertEquals(2L,window.pinLatest(verifiedIdentity,2)?.pinnedReferenceAtUtcMillis)
        val unavailable=verified(3,null).copy(readings=Lfx2012FuelReadOnly.PIDS.map{
            Lfx2012FuelReadOnly.Reading(it,Lfx2012FuelReadOnly.Availability.NO_VALID_RESPONSE)
        })
        window.append(verifiedIdentity,unavailable)
        assertNull(window.pinLatest(verifiedIdentity,3))
        assertEquals(2L,window.reportOrNull()?.pinnedReferenceAtUtcMillis)
        assertNull(window.reportOrNull()?.pinnedEndpoints?.readings?.first()?.deltaPercentagePoints)
    }

    @Test fun fuelTypeOnlySurveyCanBePinnedAndComparedWithoutInventingEthanol(){
        val window=Lfx2012FuelHistoryWindow()
        fun typeOnly(time:Long,raw:Int)=verified(time,null).copy(
            readings=Lfx2012FuelReadOnly.PIDS.map{
                Lfx2012FuelReadOnly.Reading(it,Lfx2012FuelReadOnly.Availability.NO_VALID_RESPONSE)
            },
            fuelType=Lfx2012FuelReadOnly.FuelTypeReading(Lfx2012FuelReadOnly.Availability.REPORTED,raw)
        )
        val before=typeOnly(1,1)
        assertTrue(before.hasReportedFuelData)
        window.append(verifiedIdentity,before)
        assertEquals(1L,window.pinLatest(verifiedIdentity,1)?.pinnedReferenceAtUtcMillis)
        val after=typeOnly(2,11)
        val comparison=requireNotNull(window.append(verifiedIdentity,after).pinnedEndpoints)
        assertEquals(true,comparison.reportedFuelTypeChanged)
        assertTrue(comparison.readings.all{it.deltaPercentagePoints==null})
        assertTrue(!comparison.activationVerified)
        assertEquals(2,window.copyPinnedPair().size)
        val missing=after.copy(observedAtUtcMillis=3,
            fuelType=Lfx2012FuelReadOnly.FuelTypeReading(Lfx2012FuelReadOnly.Availability.NO_VALID_RESPONSE))
        assertTrue(!missing.hasReportedFuelData)
        window.append(verifiedIdentity,missing)
        assertNull(window.pinLatest(verifiedIdentity,3))
        assertEquals(1L,window.reportOrNull()?.pinnedReferenceAtUtcMillis)
    }

    @Test fun referenceIsRevokedForNewConnectionResponderOrTimestampReversal(){
        val window=Lfx2012FuelHistoryWindow()
        window.append(verifiedIdentity,verified(10,0))
        window.pinLatest(verifiedIdentity,10)
        val changed=verifiedIdentity.copy(sessionId="session-2")
        assertNull(window.append(changed,verified(11,255)).pinnedReferenceAtUtcMillis)
        window.pinLatest(changed,11)
        assertNull(window.append(changed,verified(9,128)).pinnedReferenceAtUtcMillis)
        window.pinLatest(changed,9)
        val other=changed.copy(responder="18DAF110")
        assertNull(window.append(other,verified(12,128).copy(verifiedResponder="18DAF110")).pinnedReferenceAtUtcMillis)
        window.pinLatest(other,12)
        window.clear()
        assertNull(window.reportOrNull())
    }
}
