package com.camarodiag.gen5.data.obd

import org.junit.Assert.*
import org.junit.Test

class Lfx2012FuelEvidenceTest {
    private val vin = "2G1FF3D36C9100000"
    private val identity = Lfx2012FuelSessionHistory.SessionIdentity(vin,"fixture",Lfx2012FuelReadOnly.Source.ELM,"7E8")
    private fun sample(time:Long, values:Map<Int,Int>, verified:Boolean=true): Lfx2012FuelSessionHistory.Sample {
        val actual = if(verified) identity else identity.copy(responder=null)
        val readings = Lfx2012FuelReadOnly.PIDS.map { pid ->
            val raw=values[pid]
            if(raw==null) Lfx2012FuelReadOnly.Reading(pid,Lfx2012FuelReadOnly.Availability.NO_VALID_RESPONSE)
            else Lfx2012FuelReadOnly.Reading(pid,Lfx2012FuelReadOnly.Availability.REPORTED,
                if(pid==Lfx2012FuelReadOnly.ETHANOL) raw*100.0/255 else raw*100.0/128-100,raw)
        }
        return Lfx2012FuelSessionHistory.Sample(actual,Lfx2012FuelReadOnly.Snapshot(actual.source,time,readings,
            if(verified) vin else null,actual.responder))
    }

    @Test fun pairsOnlyWithinTheSameVerifiedSurvey() {
        val r=Lfx2012FuelEvidence.summarize(listOf(
            sample(1,mapOf(6 to 128,8 to 144,7 to 128,9 to 128,82 to 0)),
            sample(2,mapOf(6 to 144,8 to 128)),
            sample(3,mapOf(6 to 144,9 to 128))))
        assertEquals(2,r.shortTerm.count)
        assertEquals(-12.5,r.shortTerm.minimumDifference!!,0.0)
        assertEquals(12.5,r.shortTerm.maximumDifference!!,0.0)
        assertEquals(0.0,r.shortTerm.meanDifference!!,0.0)
        assertNull(r.shortTerm.current)
        assertEquals(2L,r.shortTerm.lastPairAtUtcMillis)
        assertEquals(1,r.longTerm.count)
        assertEquals(1,r.ethanolReportedCount)
        assertFalse(r.activationVerified)
    }

    @Test fun operatingContextCoverageSeparatesMissingUnsupportedAndReported(){
        val complete=sample(1,mapOf(6 to 128,7 to 128,8 to 128,9 to 128,82 to 0))
        val context=LfxFuelOperatingContext.PIDS.map{pid->
            Lfx2012FuelReadOnly.ContextReading(pid,Lfx2012FuelReadOnly.Availability.REPORTED,0)
        }
        val first=complete.copy(snapshot=complete.snapshot.copy(operatingContext=context))
        val second=sample(2,mapOf(82 to 0))
        val third=sample(3,mapOf(82 to 0)).let{s->
            s.copy(snapshot=s.snapshot.copy(operatingContext=LfxFuelOperatingContext.PIDS.map{pid->
                Lfx2012FuelReadOnly.ContextReading(pid,
                    if(pid==LfxFuelOperatingContext.RPM)Lfx2012FuelReadOnly.Availability.UNSUPPORTED
                    else Lfx2012FuelReadOnly.Availability.NO_VALID_RESPONSE)
            }))
        }
        val result=Lfx2012FuelEvidence.summarize(listOf(first,second,third))
        assertEquals(1,result.contextualFuelSurveyCount)
        val rpm=result.contextCoverage.single{it.pid==LfxFuelOperatingContext.RPM}
        assertEquals(1,rpm.reported)
        assertEquals(1,rpm.unsupported)
        assertEquals(0,rpm.noResponse)
        assertEquals(1,rpm.notRequested)
        assertTrue(result.contextCoverage.all{it.total==3})
        assertFalse(result.activationVerified)
    }

    @Test fun fuelTypeEvidenceSeparatesRecognizedReservedMissingAndLatest() {
        val A=Lfx2012FuelReadOnly.Availability.REPORTED
        fun withType(time:Long,reading:Lfx2012FuelReadOnly.FuelTypeReading?)=
            sample(time,mapOf(82 to 0)).let{it.copy(snapshot=it.snapshot.copy(fuelType=reading))}
        fun reported(code:Int)=Lfx2012FuelReadOnly.FuelTypeReading(A,code)
        val rows=listOf(withType(1,reported(1)),withType(2,reported(1)),
            withType(3,reported(3)),withType(4,reported(0)),withType(5,reported(255)),
            withType(6,Lfx2012FuelReadOnly.FuelTypeReading(Lfx2012FuelReadOnly.Availability.UNSUPPORTED)),
            withType(7,null),
            withType(8,Lfx2012FuelReadOnly.FuelTypeReading(Lfx2012FuelReadOnly.Availability.NO_VALID_RESPONSE)))
        val report=Lfx2012FuelEvidence.summarize(rows)
        val types=requireNotNull(report.fuelTypeEvidence)
        assertEquals(8,types.total)
        assertEquals(5,types.reported)
        assertEquals(3,types.recognized)
        assertEquals(2,types.distinctRecognizedTypes)
        assertEquals(listOf(0,1,3,255),types.counts.map{it.raw})
        assertEquals(listOf(1,2,1,1),types.counts.map{it.count})
        assertEquals(1,types.unsupported)
        assertEquals(1,types.notRequested)
        assertEquals(1,types.noResponse)
        assertNull(types.latest?.raw)
        assertFalse(report.activationVerified)
    }

    @Test fun unverifiedFuelTypeNeverContributesToCoverage(){
        val original=sample(1,mapOf(82 to 0),false)
        val withType=original.copy(snapshot=original.snapshot.copy(fuelType=
            Lfx2012FuelReadOnly.FuelTypeReading(Lfx2012FuelReadOnly.Availability.REPORTED,3)))
        val types=requireNotNull(Lfx2012FuelEvidence.summarize(listOf(withType)).fuelTypeEvidence)
        assertEquals(0,types.total)
        assertNull(types.latest)
        assertTrue(types.counts.isEmpty())
    }

    @Test fun unverifiedSurveyIsNotEvidenceAndNoMissingBankIsFilled() {
        val r=Lfx2012FuelEvidence.summarize(listOf(sample(1,mapOf(6 to 128,8 to 128,82 to 0),false)))
        assertEquals(0,r.identityVerifiedCount)
        assertEquals(0,r.shortTerm.count)
        assertNull(r.shortTerm.meanDifference)
        assertFalse(r.latestSurveyVerified)
        assertFalse(r.sensorVerified)
    }

    @Test fun ethanolCoverageKeepsMissingLatestAndDoesNotCombineDifferentSurveys(){
        val zero=sample(1,mapOf(82 to 0,6 to 128,8 to 128,7 to 128,9 to 128))
        val full=sample(2,mapOf(82 to 255)).let{s->s.copy(snapshot=s.snapshot.copy(
            fuelType=Lfx2012FuelReadOnly.FuelTypeReading(Lfx2012FuelReadOnly.Availability.REPORTED,3),
            operatingContext=LfxFuelOperatingContext.PIDS.map{pid->
                Lfx2012FuelReadOnly.ContextReading(pid,Lfx2012FuelReadOnly.Availability.REPORTED,0)
            }))}
        val noEthanol=sample(3,mapOf(6 to 128,8 to 128,7 to 128,9 to 128))
        val evidence=requireNotNull(Lfx2012FuelEvidence.summarize(listOf(zero,full,noEthanol)).ethanolEvidence)
        assertEquals(2,evidence.reported)
        assertEquals(1,evidence.zeroRaw)
        assertEquals(1,evidence.fullScaleRaw)
        assertEquals(1,evidence.withFuelType)
        assertEquals(1,evidence.withBothTrimPairs)
        assertEquals(1,evidence.withOperatingContext)
        assertEquals(0.0,evidence.minimum!!,0.0)
        assertEquals(100.0,evidence.maximum!!,0.0)
        assertNull(evidence.latest)
        val unverified=requireNotNull(Lfx2012FuelEvidence.summarize(
            listOf(sample(1,mapOf(82 to 255),false))).ethanolEvidence)
        assertEquals(0,unverified.reported)
        assertNull(unverified.maximum)
    }
}
