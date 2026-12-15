package com.camarodiag.gen5.data.obd

import org.junit.Assert.*
import org.junit.Test

class Lfx2012FuelOperatingSnapshotTest {
    @Test fun detailedCsvSeparatesUnitsAndKeepsMissingContextEmpty(){
        val vin="2G1FA1XX0C0000001"
        val pids=Lfx2012FuelReadOnly.PIDS
        val survey=Lfx2012FuelReadOnly.Survey(Lfx2012FuelReadOnly.Source.ELM,setOf(3,5,12,82),
            pids.associateWith{if(it==82)"415200" else null},verifiedVin=vin,verifiedResponder="7E8",
            verifiedBytes=mapOf(82 to 0),contextRequested=true,
            contextResponses=mapOf(3 to "41030200",4 to null,5 to null,12 to "410C1AF8"),
            verifiedContextBytes=mapOf(3 to listOf(2,0),12 to listOf(0x1A,0xF8)))
        val snapshot=Lfx2012FuelReadOnly.inspectVerified(survey,vin,1)
        val sample=Lfx2012FuelSessionHistory.Sample(Lfx2012FuelSessionHistory.SessionIdentity(vin,"fixture",snapshot.source,"7E8"),snapshot)
        val output=java.io.StringWriter()
        Lfx2012FuelHistoryCsv.exportDetailed(listOf(sample),output)
        val text=output.toString()
        assertTrue(text.contains(",52,REPORTED,0.00000000,percent,00,,"))
        assertTrue(text.contains(",0C,REPORTED,1726.00000000,rpm,1AF8,,"))
        assertTrue(text.contains(",03,REPORTED,,enum,0200,CLOSED_FEEDBACK,NOT_REPORTED"))
        assertTrue(text.contains(",05,NO_VALID_RESPONSE,,degC,,,"))
    }
    @Test fun endpointContextUsesOnlyExactFirstAndLastSurveys(){
        val vin="2G1FA1XX0C0000001"
        val identity=Lfx2012FuelSessionHistory.SessionIdentity(vin,"fixture",Lfx2012FuelReadOnly.Source.J2534,"7E8")
        fun sample(time:Long,rpm:Int?):Lfx2012FuelSessionHistory.Sample{
            val survey=Lfx2012FuelReadOnly.Survey(identity.source,setOf(12),Lfx2012FuelReadOnly.PIDS.associateWith{null},
                verifiedVin=vin,verifiedResponder="7E8",contextRequested=true,
                contextResponses=LfxFuelOperatingContext.PIDS.associateWith{if(it==12&&rpm!=null)"reported" else null},
                verifiedContextBytes=if(rpm==null)emptyMap() else mapOf(12 to listOf(rpm shr 8,rpm and 255)))
            return Lfx2012FuelSessionHistory.Sample(identity,Lfx2012FuelReadOnly.inspectVerified(survey,vin,time))
        }
        val first=sample(1,4000);val middle=sample(2,6000);val last=sample(3,null)
        val report=Lfx2012FuelSessionHistory.summarize(listOf(first,middle,last)).endpoints!!
        val rpm=report.operatingContext.single{it.pid==12}
        assertEquals(1000.0,rpm.before!!.value!!,0.0)
        assertNull(rpm.after!!.value)
        assertNull(rpm.delta)
        assertNull(rpm.rawEqual)
        assertFalse(report.operatingConditionsEquivalent)
        val compared=Lfx2012FuelSessionHistory.compareEndpoints(first,middle)!!
        assertEquals(500.0,compared.operatingContext.single{it.pid==12}.delta!!,0.0)
    }
    @Test fun optionalContextNeverInventsZeroAndUsesExactRawWidth(){
        val vin="2G1FA1XX0C0000001"
        val supported=setOf(3,5,12)
        val survey=Lfx2012FuelReadOnly.Survey(Lfx2012FuelReadOnly.Source.J2534,supported,
            Lfx2012FuelReadOnly.PIDS.associateWith{null},verifiedVin=vin,verifiedResponder="7E8",
            contextRequested=true,contextResponses=mapOf(3 to "41030200",4 to null,5 to null,12 to "410C1AF8"),
            verifiedContextBytes=mapOf(3 to listOf(2,0),12 to listOf(0x1A,0xF8)))
        val snapshot=Lfx2012FuelReadOnly.inspectVerified(survey,vin,1)
        val byPid=snapshot.operatingContext.associateBy{it.pid}
        assertEquals(LfxFuelOperatingContext.Loop.CLOSED_FEEDBACK,byPid[3]?.fuelSystem1)
        assertEquals(LfxFuelOperatingContext.Loop.NOT_REPORTED,byPid[3]?.fuelSystem2)
        assertEquals(Lfx2012FuelReadOnly.Availability.UNSUPPORTED,byPid[4]?.availability)
        assertEquals(Lfx2012FuelReadOnly.Availability.NO_VALID_RESPONSE,byPid[5]?.availability)
        assertNull(byPid[5]?.value)
        assertEquals(1726.0,byPid[12]!!.value!!,0.0)
        assertFalse(snapshot.flexFuelCalibratedOrSensorVerified)
        assertThrows(IllegalArgumentException::class.java){
            survey.copy(verifiedContextBytes=mapOf(12 to listOf(1)))
        }
    }

    @Test fun incompleteInventoryRetainsOnlyIndependentlyVerifiedPositiveMeasurements(){
        val vin="2G1FA1XX0C0000001"
        val survey=Lfx2012FuelReadOnly.Survey(Lfx2012FuelReadOnly.Source.ELM,setOf(6,7,12,81,82),
            Lfx2012FuelReadOnly.PIDS.associateWith{if(it in setOf(6,7,82))"reported" else null},
            firstUnresolvedPid=1,verifiedVin=vin,verifiedResponder="7E8",
            verifiedBytes=mapOf(6 to 128,82 to 0),
            fuelTypeRequested=true,fuelTypeResponse="415101",verifiedFuelTypeByte=1,
            contextRequested=true,contextResponses=LfxFuelOperatingContext.PIDS.associateWith{if(it==12)"410C1AF8" else null},
            verifiedContextBytes=mapOf(12 to listOf(0x1A,0xF8)))
        val snapshot=Lfx2012FuelReadOnly.inspectVerified(survey,vin,1)
        assertEquals(0.0,snapshot.ethanolPercent!!,0.0)
        assertEquals(0.0,snapshot.reading(6).percent!!,0.0)
        assertEquals(Lfx2012FuelReadOnly.Availability.NO_VALID_RESPONSE,snapshot.reading(7).availability)
        assertEquals(Lfx2012FuelReadOnly.Availability.NO_VALID_RESPONSE,snapshot.reading(8).availability)
        assertEquals("GAS",snapshot.fuelType?.mnemonic)
        assertEquals(1726.0,snapshot.operatingContext.single{it.pid==12}.value!!,0.0)
        assertEquals(Lfx2012FuelReadOnly.Availability.NO_VALID_RESPONSE,
            snapshot.operatingContext.single{it.pid==5}.availability)
        // The same reply text without a verified byte cannot become a reading.
        val unverified=Lfx2012FuelReadOnly.inspectVerified(survey.copy(verifiedBytes=emptyMap(),
            verifiedFuelTypeByte=null,verifiedContextBytes=emptyMap()),vin,1)
        assertFalse(unverified.hasReportedFuelData)
        assertTrue(unverified.operatingContext.all{it.value==null})
    }
}
