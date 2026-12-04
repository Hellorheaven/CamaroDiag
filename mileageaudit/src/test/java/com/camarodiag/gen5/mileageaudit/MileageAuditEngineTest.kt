package com.camarodiag.gen5.mileageaudit

import com.camarodiag.gen5.domain.model.ConfidenceLevel
import com.camarodiag.gen5.domain.model.MileageSourceReading
import org.junit.Assert.*
import org.junit.Test

class MileageAuditEngineTest {
    private fun reading(
        id: String,
        km: Double?,
        confidence: ConfidenceLevel,
        profileEvidenceReference: String? = null
    ) = MileageSourceReading(
        id, id, id, "test response", km, confidence, "test", "test", profileEvidenceReference
    )

    @Test fun twoVerifiedIndependentModulesFlagLargeDifference() {
        val report = MileageAuditEngine.evaluate("VIN", listOf(
            reading("BCM", 100000.0, ConfidenceLevel.HIGH, profileEvidenceReference = "GM-SI-verified-profile"),
            reading("IPC", 120000.0, ConfidenceLevel.HIGH, profileEvidenceReference = "GM-SI-verified-profile")
        ))
        assertTrue(report.hasDiscrepancy)
        assertEquals(20000.0, report.maxDeltaKm, 0.01)
    }

    @Test fun highConfidenceWithoutVerifiedVehicleProfileDoesNotCountAsIndependent() {
        val report = MileageAuditEngine.evaluate("VIN", listOf(
            reading("BCM", 100000.0, ConfidenceLevel.HIGH),
            reading("IPC", 120000.0, ConfidenceLevel.HIGH)
        ))
        assertFalse(report.hasDiscrepancy)
    }

    @Test fun multipleReadingsFromTheSameModuleCountAsOneSource() {
        val report = MileageAuditEngine.evaluate("VIN", listOf(
            reading("BCM", 100000.0, ConfidenceLevel.HIGH, profileEvidenceReference = "GM-SI-verified-profile"),
            reading("BCM", 120000.0, ConfidenceLevel.HIGH, profileEvidenceReference = "GM-SI-verified-profile")
        ))
        assertFalse(report.hasDiscrepancy)
        assertEquals(20000.0, report.maxDeltaKm, 0.01)
    }

    @Test fun twoPidsFromPowertrainDoNotCountAsIndependentProof() {
        val report = MileageAuditEngine.evaluate("VIN", listOf(
            reading("ECM_A6", 100000.0, ConfidenceLevel.MODERATE),
            reading("ECM_D3", 120000.0, ConfidenceLevel.MODERATE)
        ))
        assertFalse(report.hasDiscrepancy)
    }

    @Test fun nonFiniteOdometerValuesAreIgnored() {
        val report = MileageAuditEngine.evaluate("VIN", listOf(
            reading("BCM", Double.POSITIVE_INFINITY, ConfidenceLevel.HIGH, profileEvidenceReference = "GM-SI-verified-profile"),
            reading("IPC", 120000.0, ConfidenceLevel.HIGH, profileEvidenceReference = "GM-SI-verified-profile")
        ))
        assertFalse(report.hasDiscrepancy)
        assertEquals(0.0, report.maxDeltaKm, 0.0)
    }

    @Test fun globalAReferenceRoutesDoNotConfuseSingleWireAndHighSpeed() {
        val bcm=MileageAuditEngine.Route.BCM
        val ipc=MileageAuditEngine.Route.IPC
        assertEquals(0x241,bcm.tx)
        assertEquals(0x641,bcm.rx)
        assertEquals(33,bcm.stnProtocol)
        assertEquals(0x24C,ipc.tx)
        assertEquals(0x64C,ipc.rx)
        assertEquals(63,ipc.stnProtocol)
    }

    private val bcm=MileageAuditEngine.Route.BCM
    private val ipc=MileageAuditEngine.Route.IPC
    private fun row(route:MileageAuditEngine.Route,did:Int,raw:Long,width:Int=4)=
        MileageAuditEngine.ParameterObservation(route,route.bus,route.tx,route.rx,did,
            "62"+did.toString(16).padStart(4,'0')+raw.toString(16).padStart(width*2,'0'))
    private fun capture(ms:Long,km:Double,vararg rows:MileageAuditEngine.ParameterObservation)=
        MileageAuditEngine.OdometerCapture("1G1FF3D36C9104199",ms,km,rows.toList())

    @Test fun repeatedDistanceCorrelatesButDoesNotProveIndependentStorage() {
        val before=capture(1,100000.0,row(bcm,0x1234,1000000,3),row(ipc,0x1234,6400000))
        val after=capture(2,100003.0,row(bcm,0x1234,1000030,3),row(ipc,0x1234,6400192))
        val candidates=MileageAuditEngine.correlateOdometer(before,after)
        assertEquals(2,candidates.size)
        assertEquals(setOf(MileageAuditEngine.CandidateScale.TENTH_KM,
            MileageAuditEngine.CandidateScale.KM_DIV_64),candidates.map { it.scale }.toSet())
        assertTrue(candidates.all { !it.independentStorageVerified&&it.confidence!=ConfidenceLevel.HIGH })
    }

    @Test fun rejectWrongResponderBusEchoDuplicateAndUnchangedCounter() {
        val first=row(bcm,0x1234,1000000)
        val next=row(bcm,0x1234,1000030)
        val before=capture(1,100000.0,first)
        val invalid=listOf(next.copy(responseId=ipc.rx),next.copy(bus=ipc.bus),
            next.copy(requestId=ipc.tx),next.copy(responseHex="621235"+next.responseHex.substring(6)),
            next.copy(responseHex="7F2231"),first,next.copy(responseHex=next.responseHex+"00"))
        invalid.forEach { bad ->
            assertTrue(MileageAuditEngine.correlateOdometer(before,capture(2,100003.0,bad)).isEmpty())
        }
        assertTrue(MileageAuditEngine.correlateOdometer(before,capture(2,100003.0,next,next)).isEmpty())
        assertTrue(MileageAuditEngine.correlateOdometer(before,capture(2,100001.0,next)).isEmpty())
        assertTrue(runCatching {
            MileageAuditEngine.correlateOdometer(before,
                capture(2,100003.0,next).copy(vin="1G1FA1RXXR0123456"))
        }.isFailure)
    }

    @Test fun noDataDoesNotInventMileage() {
        val report = MileageAuditEngine.evaluate("VIN", listOf(reading("BCM", null, ConfidenceLevel.UNAVAILABLE)))
        assertFalse(report.hasDiscrepancy)
        assertEquals(0.0, report.maxDeltaKm, 0.0)
    }
}
