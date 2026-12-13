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

    @Test fun unverifiedSurveyIsNotEvidenceAndNoMissingBankIsFilled() {
        val r=Lfx2012FuelEvidence.summarize(listOf(sample(1,mapOf(6 to 128,8 to 128,82 to 0),false)))
        assertEquals(0,r.identityVerifiedCount)
        assertEquals(0,r.shortTerm.count)
        assertNull(r.shortTerm.meanDifference)
        assertFalse(r.latestSurveyVerified)
        assertFalse(r.sensorVerified)
    }
}
