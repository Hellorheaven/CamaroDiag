package com.camarodiag.gen5.knowledge

import com.camarodiag.gen5.data.obd.Lfx2012FuelReadOnly
import com.camarodiag.gen5.data.obd.Lfx2012FuelSessionHistory
import com.camarodiag.gen5.data.obd.LfxFuelOperatingContext
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class KnowledgeFuelComparisonModelTest {
    private val vin="2G1FF3D36C9100000"
    private val identity=Lfx2012FuelSessionHistory.SessionIdentity(
        vin,"private-fixture-session",Lfx2012FuelReadOnly.Source.ELM,"7E8")

    private fun sample(time:Long,ethanol:Int?,trim:Int)=Lfx2012FuelSessionHistory.Sample(
        identity,Lfx2012FuelReadOnly.Snapshot(identity.source,time,Lfx2012FuelReadOnly.PIDS.map{pid->
            val raw=if(pid==Lfx2012FuelReadOnly.ETHANOL)ethanol else trim
            if(raw==null)Lfx2012FuelReadOnly.Reading(pid,Lfx2012FuelReadOnly.Availability.NO_VALID_RESPONSE)
            else Lfx2012FuelReadOnly.Reading(pid,Lfx2012FuelReadOnly.Availability.REPORTED,
                if(pid==Lfx2012FuelReadOnly.ETHANOL)raw*100.0/255.0 else raw*100.0/128.0-100.0,raw)
        },vin,identity.responder))

    @Test fun packetPreservesZeroAndMissingSeparatelyAndNeverContainsIdentity(){
        val pair=requireNotNull(Lfx2012FuelSessionHistory.compareEndpoints(sample(1799999900001L,0,128),
            sample(1799999900002L,null,144)))
        val packet=requireNotNull(KnowledgeScanModel.prepareFuelComparison(pair))
        assertTrue(packet.fuelComparison)
        for(privateValue in listOf(vin,identity.sessionId,"7E8","1799999900001","1799999900002")){
            assertFalse(packet.payload.contains(privateValue))
        }
        val root=JSONObject(packet.payload)
        val rows=root.getJSONArray("fuelReadings")
        assertEquals(5,rows.length())
        val ethanol=rows.getJSONObject(0)
        assertEquals(0.0,ethanol.getJSONObject("before").getDouble("percent"),0.0)
        assertFalse(ethanol.getJSONObject("after").has("percent"))
        assertEquals("NO_VALID_RESPONSE",ethanol.getJSONObject("after").getString("availability"))
        assertFalse(root.getBoolean("activationVerified"))
        assertFalse(root.getBoolean("operatingConditionsEquivalent"))
        assertTrue(KnowledgeScanModel.Check.MISSING_MEASUREMENTS in packet.checks)
        assertTrue(KnowledgeScanModel.Check.FUEL_TRIMS in packet.checks)
        assertTrue(KnowledgeScanModel.Check.COMPARE_CONDITIONS in packet.checks)
        val ordered=packet.checks.reversed()
        val accepted=JSONObject().put("checks",JSONArray(ordered.map{it.name})).toString()
        assertEquals(ordered,KnowledgeScanModel.validate(accepted,packet))
        assertThrows(IllegalArgumentException::class.java){
            KnowledgeScanModel.validate(JSONObject(accepted).put("repairConfirmed",true).toString(),packet)
        }
    }

    @Test fun rejectsMismatchedEndpointsAndIncompletePidInventory(){
        val pair=requireNotNull(Lfx2012FuelSessionHistory.compareEndpoints(sample(1,0,128),sample(2,255,128)))
        assertNull(KnowledgeScanModel.prepareFuelComparison(pair.copy(afterAtUtcMillis=1)))
        assertNull(KnowledgeScanModel.prepareFuelComparison(pair.copy(readings=pair.readings.drop(1))))
        assertNull(KnowledgeScanModel.prepareFuelComparison(pair.copy(readings=pair.readings.map{
            it.copy(before=Lfx2012FuelReadOnly.Reading(it.pid,Lfx2012FuelReadOnly.Availability.UNSUPPORTED),
                after=Lfx2012FuelReadOnly.Reading(it.pid,Lfx2012FuelReadOnly.Availability.NO_VALID_RESPONSE))
        })))
    }

    @Test fun onlyEnumAndNumericOperatingContextEntersPacket(){
        val before=sample(1,0,128)
        val after=sample(2,255,128)
        val context=LfxFuelOperatingContext.PIDS.map{pid->
            Lfx2012FuelReadOnly.ContextReading(pid,Lfx2012FuelReadOnly.Availability.REPORTED,0)
        }
        val pair=requireNotNull(Lfx2012FuelSessionHistory.compareEndpoints(
            before.copy(snapshot=before.snapshot.copy(operatingContext=context)),
            after.copy(snapshot=after.snapshot.copy(operatingContext=context))))
        val packet=requireNotNull(KnowledgeScanModel.prepareFuelComparison(pair))
        assertTrue(KnowledgeScanModel.Check.OPERATING_CONDITIONS in packet.checks)
        assertEquals(context.size,JSONObject(packet.payload).getJSONArray("operatingContext").length())
    }
}
