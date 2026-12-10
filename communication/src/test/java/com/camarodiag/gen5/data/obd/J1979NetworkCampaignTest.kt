package com.camarodiag.gen5.data.obd

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CancellationException
import org.junit.Assert.*
import org.junit.Test

class J1979NetworkCampaignTest {
    private val vin="1G1FF3D36C9104199"
    private val plan=J1979NetworkPlan(6,vin,listOf(0x7E8,0x7E9))
    private fun bytes(hex:String)=hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    private fun reply(raw:String,protocol:String="6")=J1979NetworkCampaign.DiscoveryReply(raw,protocol)
    private val two="7E8 06 41 00 08 00 00 00 CC\r7E9 06 41 00 08 00 00 00 CC"

    @Test fun translatedPythonPhysicalScan()=runBlocking {
        val sent=mutableListOf<String>()
        val result=J1979NetworkCampaign.runPhysicalRecipe(0x7E0,0x7E8,vin,{request,timeout->
            val q=ElmJ1979EvapTest.hex(request)
            sent+=q
            assertTrue(timeout in 1..2500)
            when(q){
                "0902"->bytes("490201")+vin.toByteArray()
                "03"->bytes("43010301")
                "07"->bytes("4700")
                "0A"->bytes("7F0A11")
                "0100"->bytes("410008000001")
                "0120"->bytes("412080000000")
                "0105"->bytes("41055A")
                "0121"->bytes("41210001")
                "020200"->bytes("4202000000")
                "0600"->bytes("460080000000")
                "0601"->bytes("460101240064000000C8")
                "0800"->bytes("480080000000")
                "0900"->bytes("490050000000")
                "0904"->bytes("490401")+"CALID-123".padEnd(16,'\u0000').toByteArray()
                else->error("Unexpected request $q")
            }
        },{})
        assertTrue(result.completed)
        assertEquals("MATCH",result.vinMatch)
        assertEquals(listOf("0902","03","07","0A","0100","0120","0105","0121","020200",
            "0600","0601","0800","0900","0904"),sent)
        assertEquals(listOf(5,33),result.summary.inventory.first().advertisedIds)
        assertEquals("NOT_APPLICABLE",result.summary.inventory[1].state)
        assertEquals(listOf("P0301"),result.summary.dtcModes[0].codes)
        assertEquals(emptyList<String>(),result.summary.dtcModes[1].codes)
        assertNull(result.summary.dtcModes[2].codes)
        assertEquals("NEGATIVE",result.summary.dtcModes[2].status)
        val rejected=result.steps.single { it.requestHex=="0A" }
        assertEquals("NEGATIVE",rejected.status)
        assertEquals("7F0A11",rejected.responseHex)
        assertEquals("NRC_11",rejected.detail)
        assertEquals(0x11,rejected.application?.negativeResponseCode())
        for(state in listOf("NEGATIVE","NOT_TESTED")){
            val proof=J1979DerivedEvidenceJson.application(rejected.copy(status=state)) as org.json.JSONObject
            assertEquals("NEGATIVE",proof.getString("shape"))
            assertEquals(0x11,proof.getInt("negative_response_code"))
        }
        assertEquals(org.json.JSONObject.NULL,
            J1979DerivedEvidenceJson.application(rejected.copy(responseHex="7F0A12")))
        assertEquals(org.json.JSONObject.NULL,
            J1979DerivedEvidenceJson.application(rejected.copy(status="TIMEOUT")))
        assertEquals(listOf(50.0,1.0),result.summary.measurements.map{it.number})
        assertEquals(listOf(1),result.advertisedControlTests)
        assertEquals(1,result.scaledMonitorRecords.size)
        assertFalse(result.physicalVehicleVerified)
        assertFalse("04" in sent||"0801" in sent)
    }

    @Test fun physicalDerivedRecordsRequireMatchingRetainedDecodeAndRawBytes() {
        val multiHex="4167035A28"
        val infoHex="490810"+"0001".repeat(16)
        val multi=J1979NetworkStep("0167",multiHex,null,"RAW",null,1,null,
            multiSignalRecord=ObdJ1979MultiSignal.tryRecord("0167",multiHex,"RAW"))
        val info=J1979NetworkStep("0908",infoHex,null,"RAW",null,1,null,
            extendedVehicleInfo=ObdJ1979ExtendedVehicleInfo.tryRaw("0908",infoHex,"RAW"))
        assertNotNull(multi.multiSignalRecord)
        assertNotNull(info.extendedVehicleInfo)
        fun report(vararg rows:J1979NetworkStep)=J1979PhysicalScanResult(
            0x7E0,0x7E8,vin,vin,rows.toList(),false,null,2)
        val admitted=report(multi,info)
        assertEquals(listOf(multi.multiSignalRecord),admitted.multiSignalRecords)
        assertEquals(listOf(info.extendedVehicleInfo),admitted.extendedVehicleInfo)
        val target=J1979LiveTarget(6,0x7E8,vin)
        fun json(r:J1979PhysicalScanResult)=J1979DerivedEvidenceJson.physicalScan(
            r,target,"test","2026-12-06T00:00:00Z","2026-12-06T00:00:01Z")
        assertEquals(1,json(admitted).getJSONArray("multi_signal_records").length())
        assertEquals(1,json(admitted).getJSONArray("extended_vehicle_info").length())
        val changedMulti=listOf(multi.copy(status="FAILED"),multi.copy(status="TIMEOUT"),
            multi.copy(requestHex="0168"),multi.copy(responseHex=null),
            multi.copy(responseHex="4167035B28"),multi.copy(multiSignalRecord=null),
            multi.copy(multiSignalRecord=multi.multiSignalRecord!!.copy(signals=emptyList())))
        val changedInfo=listOf(info.copy(status="FAILED"),info.copy(status="PASSED"),
            info.copy(requestHex="090B"),info.copy(responseHex=null),
            info.copy(responseHex="4908100002"+"0001".repeat(15)),
            info.copy(extendedVehicleInfo=null),
            info.copy(extendedVehicleInfo=info.extendedVehicleInfo!!.copy(ignitionCycles=999)))
        for(row in changedMulti){
            val rejected=report(row,info)
            assertTrue(rejected.multiSignalRecords.isEmpty())
            assertEquals(1,rejected.extendedVehicleInfo.size)
            assertEquals(0,json(rejected).getJSONArray("multi_signal_records").length())
            assertEquals(row.responseHex,rejected.steps[0].responseHex)
        }
        for(row in changedInfo){
            val rejected=report(multi,row)
            assertTrue(rejected.extendedVehicleInfo.isEmpty())
            assertEquals(1,rejected.multiSignalRecords.size)
            assertEquals(0,json(rejected).getJSONArray("extended_vehicle_info").length())
            assertEquals(row.responseHex,rejected.steps[1].responseHex)
        }
    }

    @Test fun repeatedMode09RecordsCannotHideContradictoryEvidence() {
        fun row(q:String,r:String)=J1979NetworkStep(q,r,null,"RAW",null,1,null,
            extendedVehicleInfo=ObdJ1979ExtendedVehicleInfo.trySelectedRaw(q,r,"RAW"),
            mode09Data=ObdJ1979Mode09Data.decode(q,r))
        val first=row("0910","49100102")
        val other=row("0910","49100103")
        val independent=row("0912","4912010956")
        fun report(vararg rows:J1979NetworkStep)=J1979PhysicalScanResult(
            0x7E0,0x7E8,vin,vin,rows.toList(),false,null,2)
        val repeated=report(first,first,independent)
        assertEquals(listOf(16,18),repeated.mode09DataRecords.map { it.infoType })
        assertEquals(listOf(16,18),repeated.extendedVehicleInfo.map { it.infoType })
        for(bad in listOf(other,first.copy(status="FAILED"),first.copy(responseHex=null),
            first.copy(mode09Data=null),first.copy(mode09Data=other.mode09Data))){
            val rejected=report(first,bad,independent)
            assertEquals(listOf(18),rejected.mode09DataRecords.map { it.infoType })
            assertEquals(listOf(18),rejected.extendedVehicleInfo.map { it.infoType })
            assertEquals(3,rejected.steps.size)
            val ecu=J1979NetworkEcu(0x7E0,0x7E8,vin,"PASSED",null,true,rejected.steps,emptyList())
            assertEquals(listOf(18),ecu.mode09DataRecords.map { it.infoType })
        }
        val historical=row("0908","490810"+"0001".repeat(16))
        val modified=row("0908","490810"+"0002"+"0001".repeat(15))
        assertTrue(report(historical,modified).extendedVehicleInfo.isEmpty())
        assertEquals(1,report(historical,historical).extendedVehicleInfo.size)
    }

    @Test fun directPhysicalPid65RejectsMalformedStatusButKeepsRawEvidence()=runBlocking {
        suspend fun scan(payload:String)=J1979NetworkCampaign.runPhysicalRecipe(
            0x7E0,0x7E8,vin,{req,_->
                when(val q=ElmJ1979EvapTest.hex(req)){
                    "0902"->bytes("490201")+vin.toByteArray()
                    "03"->bytes("4300")
                    "07"->bytes("4700")
                    "0A"->bytes("4A00")
                    "0100"->bytes("410000000001")
                    "0120"->bytes("412000000001")
                    "0140"->bytes("414000000001")
                    "0160"->bytes("416008000000")
                    "0165"->bytes(payload)
                    "020200"->bytes("4202000000")
                    "0600"->bytes("460000000000")
                    "0800"->bytes("480000000000")
                    "0900"->bytes("490040000000")
                    else->error("Unexpected request $q")
                }
            },{})
        for(valid in listOf("41650000","41650F0F","41650100")){
            val report=scan(valid)
            val row=report.steps.single { it.requestHex=="0165" }
            assertEquals("RAW",row.status)
            assertNotNull(row.application)
            val decoded=report.statusRecords.single()
            assertEquals("0165",decoded.requestHex)
            assertEquals(ObdJ1979Status.tryRecord("0165",valid,"RAW"),decoded)
            val receipt=J1979DerivedEvidenceJson.physicalScan(report,J1979LiveTarget(6,0x7E8,vin),
                "test","2026-12-06T00:00:00Z","2026-12-06T00:00:01Z")
            val states=receipt.getJSONArray("status_records").getJSONObject(0)
            assertEquals("0165",states.getString("request_hex"))
            val fields=states.getJSONArray("states")
            val names=List(fields.length()){fields.getJSONObject(it).getString("name")}
            when(valid){
                "41650000"->assertTrue(names.isEmpty())
                "41650F0F"->assertEquals(listOf("aux-power-take-off",
                    "automatic-transmission-gear-state","manual-transmission-gear-state",
                    "glow-plug-lamp"),names)
                "41650100"->{
                    assertEquals(listOf("aux-power-take-off"),names)
                    assertEquals(0,fields.getJSONObject(0).getInt("raw_encoded"))
                }
            }
            assertEquals(valid,row.responseHex)
        }
        for(invalid in listOf("416501","4165010000","41651000","41650080")){
            val report=scan(invalid)
            val row=report.steps.single { it.requestHex=="0165" }
            assertEquals("FAILED",row.status)
            assertEquals("INVALID_CATEGORICAL_RECORD",row.detail)
            assertEquals(invalid,row.responseHex)
            assertNull(row.application)
            assertTrue(report.statusRecords.isEmpty())
            val receipt=J1979DerivedEvidenceJson.physicalScan(report,J1979LiveTarget(6,0x7E8,vin),
                "test","2026-12-06T00:00:00Z","2026-12-06T00:00:01Z")
            assertEquals(0,receipt.getJSONArray("status_records").length())
        }
    }

    @Test fun selectedMode06ConflictStopsBothCampaignsAndPreservesRawResponse()=runBlocking {
        val first="0101240064000000C8"
        val response="46"+first+"0101240032000000C8"
        val repeated="46"+first+first
        val distinctScale="46"+first+"0101FF0032000000C8"
        val requestLog=mutableListOf<String>()
        fun replyFor(q:String,monitor:String):ByteArray {
            requestLog+=q
            return when(q){
                "0902"->bytes("490201")+vin.toByteArray()
                "03"->bytes("4300")
                "07"->bytes("4700")
                "0A"->bytes("4A00")
                "0100"->bytes("410008000000")
                "0105"->bytes("410564")
                "020200"->bytes("4202000000")
                "0600"->bytes("460080000000")
                "0601"->bytes(monitor)
                "0800"->bytes("480000000000")
                "0900"->bytes("490040000000")
                else->error("Unexpected request $q")
            }
        }
        val physical=J1979NetworkCampaign.runPhysicalRecipe(0x7E0,0x7E8,vin,
            {q,_->replyFor(ElmJ1979EvapTest.hex(q),response)},{})
        assertFalse(physical.completed)
        assertEquals("INVALID_MODE06_SELECTED_DATA",physical.stopReason)
        assertEquals("0601",requestLog.last())
        assertEquals("FAILED",physical.steps.last().status)
        assertEquals(response,physical.steps.last().responseHex)
        assertNull(physical.steps.last().application)
        assertTrue(physical.scaledMonitorRecords.isEmpty())
        requestLog.clear()
        val network=J1979NetworkCampaign.run(plan.copy(selectedResponseIds=listOf(0x7E8)),{
            reply("7E8 06 41 00 08 00 00 00 CC")
        },{_,_->},{_,q,_->
            val data=replyFor(ElmJ1979EvapTest.hex(q),response)
            J1979LiveRecorder.Reply(data,ElmJ1979EvapTest.hex(data))
        },{})
        assertFalse(network.completed)
        assertEquals("0601",requestLog.last())
        val ecu=network.ecus.single()
        assertEquals("FAILED",ecu.steps.last().status)
        assertEquals("INVALID_MODE06_SELECTED_DATA",ecu.steps.last().detail)
        assertEquals(response,ecu.steps.last().responseHex)
        assertNull(ecu.steps.last().application)
        assertTrue(ecu.scaledMonitorRecords.isEmpty())
        for(valid in listOf(repeated,distinctScale)){
            requestLog.clear()
            val scan=J1979NetworkCampaign.runPhysicalRecipe(0x7E0,0x7E8,vin,
                {q,_->replyFor(ElmJ1979EvapTest.hex(q),valid)},{})
            assertTrue(scan.completed)
            assertEquals(2,scan.scaledMonitorRecords.size)
            assertEquals(listOf(0,1),scan.scaledMonitorRecords.map { it.recordIndex })
        }
    }

    @Test fun translatedPhysicalScanStopsOnVinMismatchAndTransportFault()=runBlocking {
        val wrong=J1979NetworkCampaign.runPhysicalRecipe(0x18DA10F1,0x18DAF110,vin,
            {q,_->assertEquals("0902",ElmJ1979EvapTest.hex(q));bytes("490201")+"1G1FA1RXXR0123456".toByteArray()},{})
        assertEquals("VIN_MISMATCH",wrong.stopReason)
        assertEquals(1,wrong.steps.size)
        assertTrue(J1979NetworkCampaign.pythonPhysicalPair(0x18DAFDF1,0x18DAF1FD))
        assertFalse(J1979NetworkCampaign.pythonPhysicalPair(0x18DAF1F1,0x18DAF1F1))
        assertFalse(J1979NetworkCampaign.pythonPhysicalPair(0x18DAFEF1,0x18DAF1FE))
        assertFalse(J1979NetworkCampaign.pythonPhysicalPair(0x7DF,0x7E8))
        var calls=0
        val broken=J1979NetworkCampaign.runPhysicalRecipe(0x7E0,0x7E8,vin,
            {_,_->calls++;if(calls==1)bytes("490201")+vin.toByteArray() else throw java.io.IOException("offline")},{})
        assertEquals(2,calls)
        assertEquals("TRANSPORT_ERROR",broken.stopReason)
        assertEquals("FAILED",broken.steps.last().status)
        var now=0L
        val late=J1979NetworkCampaign.runPhysicalRecipe(0x7E0,0x7E8,vin,
            {_,timeout->now+=timeout;bytes("490201")+vin.toByteArray()},{},budgetMs=200,clock={now})
        assertEquals("BUDGET_EXHAUSTED",late.stopReason)
        assertEquals("LATE_RESPONSE",late.steps.single().detail)
        assertNull(late.observedVin)
    }

    @Test fun newCanInfoTypesReachBothAcquisitionPathsAndRejectMalformedRecords()=runBlocking {
        val expected=mapOf(0x10 to "2",0x11 to "GTR_001.002",0x12 to "2390",0x14 to "123 km")
        fun answer(q:String,bad:String?):ByteArray=when(q){
            "0100"->bytes("410008000000")
            "0902"->bytes("490201")+vin.toByteArray()
            "03"->bytes("4300")
            "07"->bytes("4700")
            "0A"->bytes("4A00")
            "0105"->bytes("410564")
            "020200"->bytes("4202000000")
            "0600"->bytes("460000000000")
            "0800"->bytes("480000000000")
            "0900"->bytes("49004001D000")
            "0910"->bytes(if(bad==q)"49100202" else "49100102")
            "0911"->bytes("491101")+(if(bad==q)"GTR_00X.002" else "GTR_001.002").toByteArray()
            "0912"->bytes(if(bad==q)"49120109" else "4912010956")
            "0914"->bytes(if(bad==q)"491402007B" else "491401007B")
            else->error("Unexpected request $q")
        }
        for(bad in listOf(null,"0910","0911","0912","0914")){
            val direct=J1979NetworkCampaign.runPhysicalRecipe(0x7E0,0x7E8,vin,
                {req,_->answer(ElmJ1979EvapTest.hex(req),bad)}, {},requireFinalIdentity=true)
            val scoped=plan.copy(selectedResponseIds=listOf(0x7E8))
            val network=J1979NetworkCampaign.run(scoped,{reply(two)},{_,_->},{_,req,_->
                val payload=answer(ElmJ1979EvapTest.hex(req),bad)
                J1979LiveRecorder.Reply(payload,ElmJ1979EvapTest.hex(payload))
            },{})
            val ecu=network.ecus.single()
            if(bad==null){
                assertTrue(direct.completed&&direct.identityVerified&&network.completed)
                for(records in listOf(direct.mode09DataRecords,ecu.mode09DataRecords)){
                    assertEquals(expected,records.filter { it.infoType in expected }
                        .associate { it.infoType to it.values.single() })
                }
                assertEquals(expected,direct.extendedVehicleInfo.filter { it.infoType in expected }
                    .associate { it.infoType to it.values.single() })
            }else{
                assertFalse(direct.completed||network.completed)
                assertEquals("INVALID_MODE09_DATA",direct.stopReason)
                assertEquals("INVALID_MODE09_DATA",network.stopReason)
                for(steps in listOf(direct.steps,ecu.steps)){
                    assertEquals(bad,steps.last().requestHex)
                    assertEquals("FAILED",steps.last().status)
                    assertNull(steps.last().mode09Data)
                }
            }
        }
    }

    @Test fun directPhysicalMode09UsesSameRecordBoundsAsNetworkCampaign()=runBlocking {
        suspend fun scan(cal:ByteArray):J1979PhysicalScanResult =
            J1979NetworkCampaign.runPhysicalRecipe(0x7E0,0x7E8,vin,{req,_->
                when(val q=ElmJ1979EvapTest.hex(req)){
                    "0902"->bytes("490201")+vin.toByteArray()
                    "03"->bytes("4300")
                    "07"->bytes("4700")
                    "0A"->bytes("4A00")
                    "0100"->bytes("410000000000")
                    "020200"->bytes("4202000000")
                    "0600"->bytes("460000000000")
                    "0800"->bytes("480000000000")
                    "0900"->bytes("490050000000")
                    "0904"->cal
                    else->error("Unexpected request $q")
                }
            },{},requireFinalIdentity=true)
        val valid=scan(bytes("490401")+"CALID".padEnd(16,'\u0000').toByteArray())
        assertTrue(valid.identityVerified)
        assertEquals(listOf("CALID"),valid.steps.single { it.requestHex=="0904" }.mode09Data?.values)
        assertEquals("COMPLETE",valid.mode09Availability.status)
        assertEquals(listOf(2,4),valid.mode09Availability.supportedInfoTypes)
        val receipt=J1979DerivedEvidenceJson.physicalScan(valid,J1979LiveTarget(6,0x7E8,vin),
            "test","start","end")
        val records=receipt.getJSONArray("mode09_data_records")
        assertEquals(3,records.length())
        val calibration=records.getJSONObject(1)
        assertEquals(4,calibration.getInt("info_type"))
        assertEquals("CALID",calibration.getJSONArray("values").getString(0))
        assertTrue(calibration.getBoolean("advertised_by_ecu"))
        assertFalse(calibration.getBoolean("ecu_identity_verified"))
        assertEquals("COMPLETE",receipt.getJSONObject("mode09_availability").getString("status"))
        val altered=valid.copy(steps=valid.steps.map { step ->
            if(step.requestHex=="0904")step.copy(mode09Data=step.mode09Data?.copy(values=listOf("INVENTED")))
            else step
        })
        assertTrue(altered.mode09DataRecords.none { it.infoType==4 })
        val ecu=J1979NetworkEcu(0x7E0,0x7E8,vin,"PASSED",null,true,altered.steps,emptyList())
        assertTrue(ecu.mode09DataRecords.none { it.infoType==4 })
        val full=scan(bytes("4904FF")+ByteArray(255*16){65})
        assertTrue(full.completed&&full.identityVerified)
        assertEquals(List(255) { "A".repeat(16) },
            full.mode09DataRecords.single { it.infoType==4 }.values)
        val fullReceipt=J1979DerivedEvidenceJson.physicalScan(full,
            J1979LiveTarget(6,0x7E8,vin),"test","start","end")
        assertEquals(255,fullReceipt.getJSONArray("mode09_data_records")
            .getJSONObject(1).getJSONArray("values").length())
        val invalid=scan(bytes("4904FF")+ByteArray(255*16-1){65})
        assertFalse(invalid.completed||invalid.identityVerified)
        assertEquals("INVALID_MODE09_DATA",invalid.stopReason)
        assertEquals("0904",invalid.steps.last().requestHex)
        assertEquals("FAILED",invalid.steps.last().status)
        assertNull(invalid.steps.last().mode09Data)
    }

    @Test fun physicalTimeoutIsDistinctFromNegativeAndUntested()=runBlocking {
        val result=J1979NetworkCampaign.runPhysicalRecipe(0x7E0,0x7E8,vin,{req,_->
            when(ElmJ1979EvapTest.hex(req)){
                "0902"->bytes("490201")+vin.toByteArray()
                "03"->throw java.net.SocketTimeoutException()
                "07"->throw java.util.concurrent.TimeoutException()
                "0A"->bytes("7F0A11")
                "020200"->bytes("4202000000")
                else->byteArrayOf((req[0]+64).toByte(),req[1],0,0,0,0)
            }
        },{},requireFinalIdentity=true)
        assertTrue(result.identityVerified)
        assertEquals(listOf("TIMEOUT","TIMEOUT","NEGATIVE"),result.summary.dtcModes.map{it.status})
        assertTrue(result.steps.filter{it.status=="TIMEOUT"}.all{
            it.responseHex==null&&it.application==null&&it.detail=="TIMEOUT"
        })
    }

    @Test fun applicationPhysicalScanRequiresFinalIndependentVin()=runBlocking {
        suspend fun scan(finalVin:String):J1979PhysicalScanResult{
            var vins=0
            return J1979NetworkCampaign.runPhysicalRecipe(0x7E0,0x7E8,vin,{request,_->
                when(val q=ElmJ1979EvapTest.hex(request)){
                    "0902"->bytes("490201")+(if(++vins==1)vin else finalVin).toByteArray()
                    "03"->bytes("4300")
                    "07"->bytes("4700")
                    "0A"->bytes("4A00")
                    "0100"->bytes("410000000000")
                    "020200"->bytes("4202000000")
                    "0600"->bytes("460000000000")
                    "0800"->bytes("480000000000")
                    "0900"->bytes("490000000000")
                    else->error("Unexpected request $q")
                }
            },{},requireFinalIdentity=true)
        }
        val valid=scan(vin)
        assertTrue(valid.completed&&valid.identityVerified&&valid.finalVinChecked)
        assertEquals(vin,valid.finalVin)
        assertEquals("0902",valid.steps.last().requestHex)
        val mismatch=scan("1G1FA1RXXR0123456")
        assertFalse(mismatch.completed||mismatch.identityVerified)
        assertEquals("FINAL_VIN_MISMATCH",mismatch.stopReason)
        assertEquals(vin,mismatch.observedVin)
        assertTrue(mismatch.finalVinChecked)
    }

    @Test fun physicalReceiptIsExclusiveAndRetainsFailureEvidence()=runBlocking {
        val folder=java.nio.file.Files.createTempDirectory("physical-receipt").toFile()
        val target=J1979LiveTarget(6,0x7E8,vin)
        val request=bytes("0902")
        val response=bytes("490201")+vin.toByteArray()
        val step=J1979NetworkStep("0902",ElmJ1979EvapTest.hex(response),null,"PASSED",null,1,
            com.camarodiag.connectors.J1979CampaignSemantics.decodeObservation(request,response))
        val retained=J1979PhysicalScanResult(0x7E0,0x7E8,vin,vin,listOf(step),false,"TRANSPORT_ERROR",1)
        try{
            val path=folder.resolve("scan.json").toPath()
            var calls=0
            try{
                J1979NetworkCampaign.persistPhysicalScan(target,path,"test"){ retain->
                    calls++;assertTrue(java.nio.file.Files.exists(path));retain(retained)
                    throw java.io.IOException("closed")
                }
                fail("Failure swallowed")
            }catch(_:java.io.IOException){}
            val prior=java.nio.file.Files.readAllBytes(path)
            val receipt=org.json.JSONObject(String(prior,Charsets.UTF_8))
            assertFalse(receipt.getBoolean("completed"))
            assertFalse(receipt.getBoolean("physical_vehicle_verified"))
            assertEquals("IOException",receipt.getString("transport_error"))
            assertEquals(vin,receipt.getJSONArray("steps").getJSONObject(0)
                .getJSONObject("application_evidence").getString("observed_vin"))
            assertTrue(runCatching {
                J1979NetworkCampaign.persistPhysicalScan(target,path,"test"){ calls++;retained }
            }.isFailure)
            assertEquals(1,calls)
            assertArrayEquals(prior,java.nio.file.Files.readAllBytes(path))
        }finally{folder.deleteRecursively()}
    }

    @Test fun discoveryPreservesAllAndRejectsConflicts(){
        val r=J1979NetworkCampaign.decodeDiscovery(plan,reply(two+"\r7E8 03 7F 01 11 00 00 00 00"))
        assertEquals(listOf(0x7E9),r.eligibleResponseIds)
        assertEquals("CONFLICTING_RESPONSES",r.responders.first().detail)
        assertEquals(3,r.frames.size)
        assertEquals(listOf(5),r.responders.last().supportedPids)
    }
    @Test fun extendedHeaderAndPendingResponse(){
        val r=J1979NetworkCampaign.decodeDiscovery(J1979NetworkPlan(7,vin),reply(
            "18 DA F1 10 03 7F 01 78 CC CC CC CC\r18DAF110 06 41 00 08 00 00 00 CC","7"))
        assertEquals(listOf(0x18DAF110),r.eligibleResponseIds)
        assertEquals(0x18DA10F1,r.responders.single().requestId)
        assertEquals(2,r.frames.size)
    }
    @Test fun wrongProtocolAndAdapterErrorAreNotEligible(){
        assertTrue(J1979NetworkCampaign.decodeDiscovery(plan,reply(two,"A6")).eligibleResponseIds.isEmpty())
        assertTrue(J1979NetworkCampaign.decodeDiscovery(plan,reply(two+"\rBUFFER FULL")).eligibleResponseIds.isEmpty())
        assertFalse(J1979NetworkCampaign.decodeDiscovery(plan,reply("NO DATA")).completed)
    }
    @Test fun explicitSelectionAndIndependentPhysicalReads()=runBlocking {
        val opened=mutableListOf<Int>()
        val reads=mutableListOf<Pair<Int,String>>()
        val report=J1979NetworkCampaign.run(plan,{reply(two)},
            {t,_->opened+=t.responseId},
            {t,request,_->
                val command=ElmJ1979EvapTest.hex(request)
                reads+=t.responseId to command
                val data=when(command){
                    "0100"->bytes("410008000000")
                    "0902"->bytes("490201")+vin.toByteArray()
                    "0105"->bytes(if(t.responseId==0x7E8)"410564" else "410550")
                    "03"->bytes("4300")
                    "07"->bytes("4700")
                    "0A"->bytes("4A00")
                    "020200"->bytes("4202000000")
                    "0600"->bytes("460000000000")
                    "0800"->bytes("480080000000")
                    "0900"->bytes("490050000000")
                    "0904"->bytes("490401")+("CALID-123".padEnd(16,'\u0000')).toByteArray()
                    else->error("Unexpected request $command")
                }
                J1979LiveRecorder.Reply(data,ElmJ1979EvapTest.hex(data))
            },{})
        assertTrue(report.completed)
        assertEquals(listOf(0x7E8,0x7E9),opened)
        assertEquals(listOf(60.0,40.0),report.ecus.map { ecu->ecu.steps.single { it.requestHex=="0105" }.application!!.measurement()!!.number })
        assertEquals(2,report.ecus.first().steps.count { it.requestHex=="0902" })
        assertFalse(reads.any { it.second=="0801" || it.second=="04" })
        for(ecu in report.ecus) {
            val data=ecu.mode09DataRecords
            assertTrue(data.any { it.infoType==2 && it.values==listOf(vin) })
            assertTrue(data.any { it.infoType==4 && it.values==listOf("CALID-123") })
            assertEquals("COMPLETE",ecu.mode09Availability.status)
            assertTrue(ecu.mode09Availability.supportedInfoTypes.containsAll(listOf(2,4)))
        }
    }
    @Test fun continuationPagesAreReadExactlyOnceAndNotAsData()=runBlocking {
        val scoped=plan.copy(selectedResponseIds=listOf(0x7E8))
        val sent=mutableListOf<String>()
        val result=J1979NetworkCampaign.run(scoped,{
            reply("7E8 06 41 00 08 00 00 00 CC")
        },{_,_->},{_,request,_->
            val command=ElmJ1979EvapTest.hex(request)
            sent+=command
            val response=when(command) {
                "0100"->bytes("410008000001") // PID 05 and page 20
                "0105"->bytes("410564")
                "0120"->bytes("412000000000")
                "0902"->bytes("490201")+vin.toByteArray()
                "03"->bytes("4300")
                "07"->bytes("4700")
                "0A"->bytes("4A00")
                "020200"->bytes("4202000000")
                "0600"->bytes("460080000001") // MID 01 and continuation 20
                "0601"->bytes("460101240064000000C8")
                "0620"->bytes("462080000000") // MID 21
                "0621"->bytes("462180240064000000C8")
                "0800"->bytes("480000000000")
                "0900"->bytes("490050000001") // InfoTypes 02,04 and page 20
                "0904"->bytes("490401")+
                    "CALID-123".padEnd(16,'\u0000').toByteArray()
                "0920"->bytes("492000000000")
                else->error("Unrelated or duplicate physical request: $command")
            }
            J1979LiveRecorder.Reply(response,ElmJ1979EvapTest.hex(response))
        },{})
        assertTrue(result.completed)
        assertEquals(1,sent.count { it=="0120" })
        assertEquals(1,sent.count { it=="0620" })
        assertEquals(1,sent.count { it=="0920" })
        assertEquals(1,sent.count { it=="0621" })
        assertEquals(1,sent.count { it=="0904" })
        val ecu=result.ecus.single()
        assertEquals("COMPLETE",ecu.mode09Availability.status)
        assertEquals(listOf(2,4,32),ecu.mode09Availability.supportedInfoTypes)
        val monitors=ecu.inventories.single { it.mode==6 }
        assertEquals("COMPLETE",monitors.status)
        // The campaign inventory describes actual data MIDs only; the
        // support-page marker is represented by the second verified page.
        assertEquals(listOf(1,33),monitors.advertised)
        assertEquals(2,monitors.pages)
        assertEquals(2,ecu.steps.count { it.requestHex=="0902" })
        assertEquals(1,ecu.steps.count { it.requestHex=="0620" })
    }
    @Test fun unverifiedSelectionDoesNotOpenAnyEcu()=runBlocking {
        val report=J1979NetworkCampaign.run(plan.copy(selectedResponseIds=listOf(0x7EA)),{reply(two)},
            {_,_->error("Must not open")},{_,_,_->error("Must not query")},{})
        assertEquals("SELECTED_RESPONDER_UNVERIFIED",report.stopReason)
        assertEquals("NOT_TESTED",report.ecus.single().status)
    }
    @Test fun mismatchedVinStopsLaterEcus()=runBlocking {
        val opened=mutableListOf<Int>()
        val r=J1979NetworkCampaign.run(plan,{reply(two)},{t,_->opened+=t.responseId},{_,req,_->
            J1979LiveRecorder.Reply(if(ElmJ1979EvapTest.hex(req)=="0100")bytes("410008000000")
                else bytes("490201")+"1G1FF3D36C9104198".toByteArray(),null)
        },{})
        assertEquals("VIN_MISMATCH",r.stopReason)
        assertEquals(listOf(0x7E8),opened)
        assertEquals("NOT_TESTED",r.ecus.last().status)
    }
    @Test fun cancellationRetainsPrefixAndNoNewChannels()=runBlocking {
        val opened=mutableListOf<Int>()
        val r=J1979NetworkCampaign.run(plan,{reply(two)},{t,_->opened+=t.responseId},{_,req,_->
            if(ElmJ1979EvapTest.hex(req)=="0100")J1979LiveRecorder.Reply(bytes("410008000000"),null)
            else throw CancellationException("stop")
        },{})
        assertEquals("CANCELLED",r.stopReason)
        assertEquals(2,r.ecus.first().steps.size)
        assertEquals(listOf(0x7E8),opened)
    }
    @Test fun discoveryOnlyDoesNotOpenOrRead()=runBlocking {
        val r=J1979NetworkCampaign.run(plan.copy(selectedResponseIds=emptyList()),{reply(two)},
            {_,_->error("Must not open")},{_,_,_->error("Must not read")},{})
        assertTrue(r.completed)
        assertTrue(r.ecus.isEmpty())
        assertEquals(2,r.discovery.eligibleResponseIds.size)
    }

    @Test fun malformedMode09DataCannotBeSilentlyReportedAsSuccessful()=runBlocking {
        val scoped=J1979NetworkPlan(6,vin,listOf(0x7E8))
        val one="7E8 06 41 00 08 00 00 00 CC"
        val emitted=mutableListOf<String>()
        val result=J1979NetworkCampaign.run(scoped,{reply(one)},
            {_,_->},{_,req,_->
                val command=ElmJ1979EvapTest.hex(req)
                emitted+=command
                val body=when(command) {
                    "0100"->bytes("410008000000")
                    "0902"->bytes("490201")+vin.toByteArray()
                    "03"->bytes("4300")
                    "07"->bytes("4700")
                    "0A"->bytes("4A00")
                    "0105"->bytes("410564")
                    "020200"->bytes("4202000000")
                    "0600"->bytes("460000000000")
                    "0800"->bytes("480080000000")
                    "0900"->bytes("490050000000")
                    "0904"->bytes("490401")+("A\u0000B".padEnd(16,'\u0000')).toByteArray()
                    else->error("Unexpected request $command")
                }
                J1979LiveRecorder.Reply(body,ElmJ1979EvapTest.hex(body))
            },{})
        assertFalse(result.completed)
        assertEquals("INVALID_MODE09_DATA",result.stopReason)
        assertTrue(emitted.contains("0904"))
        assertEquals(0,result.ecus.first().mode09DataRecords.count { it.infoType==4 })
        assertFalse(result.ecus.first().steps.last { it.requestHex=="0904" }.status=="PASSED")
    }

    @Test fun clockRegressionAfterDiscoveryPreventsOpeningAnyEcu()=runBlocking {
        val scoped=plan.copy(selectedResponseIds=listOf(0x7E8))
        var clock=100L
        var opened=0
        val report=J1979NetworkCampaign.run(scoped,
            { clock=99L; reply(two) },
            {_,_-> opened++ },
            {_,_,_-> error("Clock regression must prevent all ECU requests") },
            {},clock={ clock })
        assertFalse(report.completed)
        assertEquals("CLOCK_REGRESSED",report.stopReason)
        assertEquals(0,opened)
        assertEquals("NOT_TESTED",report.ecus.single().status)
        assertTrue(report.ecus.single().steps.isEmpty())
    }

    @Test fun clockRegressionDuringEcuOpenPreventsFirstPhysicalRequest()=runBlocking {
        val scoped=plan.copy(selectedResponseIds=listOf(0x7E8))
        var clock=100L
        var opened=0
        var sent=0
        val report=J1979NetworkCampaign.run(scoped,
            { reply(two) },
            {_,_-> opened++;clock=98L },
            {_,_,_-> sent++;error("No physical request after a clock reset") },
            {},clock={ clock })
        assertEquals(1,opened)
        assertEquals(0,sent)
        assertFalse(report.completed)
        assertEquals("CLOCK_REGRESSED",report.stopReason)
        assertTrue(report.ecus.single().steps.isEmpty())
    }

    @Test fun latePhysicalResponseCannotBecomeQualifiedEvidence()=runBlocking {
        val scoped=plan.copy(selectedResponseIds=listOf(0x7E8),budgetMs=1000)
        var clock=100L
        var sent=0
        val report=J1979NetworkCampaign.run(scoped,{reply(two)},
            {_,_->},
            {_,request,_->
                sent++
                clock=1200L
                J1979LiveRecorder.Reply(bytes("410008000000"),"410008000000")
            },{},clock={clock})
        assertFalse(report.completed)
        assertEquals("BUDGET_EXHAUSTED",report.stopReason)
        assertEquals(1,sent)
        assertTrue(report.ecus.single().steps.none { it.status=="PASSED" })
        assertTrue(report.ecus.single().steps.first().detail=="LATE_RESPONSE")
    }

    @Test fun emptyNetworkApplicationIsRejectedWithAdapterEvidenceRetained()=runBlocking {
        var sent=0
        val report=J1979NetworkCampaign.run(plan.copy(selectedResponseIds=listOf(0x7E8)),
            {reply(two)},{_,_->},{_,_,_->
                sent++
                J1979LiveRecorder.Reply(byteArrayOf(),"EMPTY")
            },{})
        assertEquals(1,sent)
        assertFalse(report.completed)
        assertEquals("INVALID_APPLICATION_RESPONSE",report.stopReason)
        val step=report.ecus.single().steps.single()
        assertEquals("FAILED",step.status)
        assertNull(step.responseHex)
        assertEquals("EMPTY",step.rawResponse)
        assertNull(step.application)
    }

    @Test fun directPhysicalRecipeStopsOnEmptyOrPendingAfterVerifiedVin()=runBlocking {
        for((payload,reason) in listOf(
            byteArrayOf() to "INVALID_APPLICATION_RESPONSE",
            bytes("7F0378") to "PENDING_WITHOUT_FINAL_RESPONSE"
        )){
            val sent=mutableListOf<String>()
            val result=J1979NetworkCampaign.runPhysicalRecipe(0x7E0,0x7E8,vin,{req,_->
                sent+=ElmJ1979EvapTest.hex(req)
                if(sent.size==1)bytes("490201")+vin.toByteArray() else payload
            },{},requireFinalIdentity=true)
            assertEquals(listOf("0902","03"),sent)
            assertEquals(reason,result.stopReason)
            assertFalse(result.completed||result.identityVerified)
            assertNull(result.steps.last().application)
            assertEquals(if(payload.isEmpty())null else "7F0378",result.steps.last().responseHex)
            assertEquals(if(payload.isEmpty())"FAILED" else "NOT_TESTED",result.steps.last().status)
        }
    }

    @Test fun oversizedPhysicalApplicationIsNeverCopiedIntoEvidence()=runBlocking {
        val scoped=plan.copy(selectedResponseIds=listOf(0x7E8))
        var transmitted=0
        val report=J1979NetworkCampaign.run(scoped,{reply(two)},
            {_,_->},
            {_,_,_->
                transmitted++
                J1979LiveRecorder.Reply(ByteArray(4096) { 0x41.toByte() }, "bounded")
            },{})
        assertEquals("ECU_RESPONSE_LIMIT",report.stopReason)
        assertFalse(report.completed)
        assertEquals(1,transmitted)
        assertEquals(1,report.ecus.single().steps.size)
        val step=report.ecus.single().steps.single()
        assertEquals("FAILED",step.status)
        assertNull(step.responseHex)
        assertNull(step.rawResponse)
        assertNull(step.application)
    }

    @Test fun oversizedPhysicalTextCannotExhaustEvidenceMemory()=runBlocking {
        val scoped=plan.copy(selectedResponseIds=listOf(0x7E8))
        val report=J1979NetworkCampaign.run(scoped,{reply(two)},
            {_,_->},
            {_,_,_->
                J1979LiveRecorder.Reply(bytes("410008000000"),"A".repeat(16*1024+1))
            },{})
        assertEquals("ECU_RESPONSE_LIMIT",report.stopReason)
        assertEquals("FAILED",report.ecus.single().steps.single().status)
        assertNull(report.ecus.single().steps.single().rawResponse)
        assertNull(report.ecus.single().steps.single().responseHex)
    }

    @Test fun pendingMode09ResponseCannotLeakIntoNextEcuRequest()=runBlocking {
        val scoped=plan.copy(selectedResponseIds=listOf(0x7E8))
        val emitted=mutableListOf<String>()
        val report=J1979NetworkCampaign.run(scoped,{reply(two)},
            {_,_->},
            {_,request,_->
                val command=ElmJ1979EvapTest.hex(request)
                emitted+=command
                val payload=if(command=="0100")bytes("410008000000")
                    else bytes("7F0978")
                J1979LiveRecorder.Reply(payload,ElmJ1979EvapTest.hex(payload))
            },{})
        assertEquals(listOf("0100","0902"),emitted)
        assertFalse(report.completed)
        assertEquals("PENDING_WITHOUT_FINAL_RESPONSE",report.stopReason)
        val ecu=report.ecus.single()
        assertEquals("NOT_TESTED",ecu.steps.last().status)
        assertNull(ecu.steps.last().application)
        assertTrue(ecu.mode09DataRecords.isEmpty())
    }

    @Test fun unboundedProtocolNegotiationTextIsRejectedBeforeOpeningEcu()=runBlocking {
        val scoped=plan.copy(selectedResponseIds=listOf(0x7E8))
        var opened=0
        val oversized=J1979NetworkCampaign.run(scoped,{
            J1979NetworkCampaign.DiscoveryReply(two,"6".repeat(4097))
        },{_,_->opened++},{_,_,_->error("No ECU transport expected")},{})
        assertEquals("PROTOCOL_RESPONSE_LIMIT",oversized.stopReason)
        assertFalse(oversized.completed)
        assertEquals(0,opened)
        assertEquals(4096,oversized.discovery.rawProtocol?.length)
        assertEquals("NOT_TESTED",oversized.ecus.single().status)
    }

    @Test fun perEcuMode09AvailabilityCannotMergeResponders() {
        fun step(request:String,response:String)=J1979NetworkStep(
            request,response,null,"PASSED",null,0,null)
        val first=J1979NetworkEcu(0x7E0,0x7E8,null,"PASSED",null,true,
            listOf(step("0900","490080000001"),step("0920","492080000000")),
            emptyList())
        val second=J1979NetworkEcu(0x7E1,0x7E9,null,"PASSED",null,true,
            listOf(step("0900","490000000000")),emptyList())
        assertEquals("COMPLETE",first.mode09Availability.status)
        assertEquals(listOf(1,32,33),first.mode09Availability.supportedInfoTypes)
        assertEquals("COMPLETE",second.mode09Availability.status)
        assertTrue(second.mode09Availability.supportedInfoTypes.isEmpty())
        assertFalse(first.mode09Availability.physicalVehicleVerified)
    }
}
