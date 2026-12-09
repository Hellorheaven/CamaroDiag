package com.camarodiag.gen5.data.obd

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ElmJ1979LegacyReadTest {
    private val vin="1G1FA1RXXR0123456"
    private fun frame(protocol:Int,source:Int,payload:List<Int>):String {
        val head=if(protocol>=4) listOf(0x80 or payload.size,0xF1,source)
            else listOf(if(protocol==1)0x41 else 0x48,0x6B,source)
        val bytes=head+payload
        return (bytes+ElmLegacyResponseFrames.checksum(protocol,bytes)).joinToString("",transform=ElmLegacyResponseFrames::hex)
    }
    private fun fixture(protocol:Int):MutableMap<String,String> {
        fun row(source:Int,value:String)=frame(protocol,source,value.chunked(2).map { it.toInt(16) })
        val fragments=(listOf(0,0,0)+vin.map(Char::code)).chunked(4).mapIndexed { i,bytes ->
            frame(protocol,0x10,listOf(0x49,2,i+1)+bytes)
        }
        return mutableMapOf(
            "0100" to listOf(row(0x10,"410088100000"),row(0x11,"410000080000")).joinToString("\n"),
            "0900" to row(0x10,"490001C0000000"),"0901" to row(0x10,"490105"),
            "0902" to (fragments+row(0x11,"49020100000041")).joinToString("\n"),
            "03" to listOf(row(0x10,"43012300000000"),row(0x11,"43045600000000")).joinToString("\n"),
            "07" to row(0x10,"47000000000000"),"0A" to row(0x10,"7F0A11"),
            "0101" to row(0x10,"410100000000"),"0105" to row(0x10,"41055A"),
            "010C" to row(0x10,"410C0FA0"),"020200" to row(0x10,"4202000000"),
            "0600" to row(0x10,"4600FF80000000"),"0601" to row(0x10,"46018100010002"),
            "08000000000000" to row(0x10,"48000080000000"))
    }

    @Test fun legacyMode08AvailabilityIsScopedToSelectedResponseHeader()=runBlocking {
        val protocol=2
        val data=fixture(protocol)
        val command="08000000000000"
        data[command]=listOf(
            frame(protocol,0x10,listOf(0x48,0,0,0x60,0,0,0)),
            frame(protocol,0x11,listOf(0x48,0,0,0,0,0,0))
        ).joinToString("\n")
        val report=ElmJ1979LegacyRead.run(LegacyReadTarget(protocol,0x10,vin),
            exchange={request,_->data.getValue(request)},
            protocolCheck={ "2" }, requireCurrent={})
        assertEquals(mapOf(2 to "ADVERTISED",3 to "ADVERTISED"),report.mode08Availability)
        val altered=report.copy(steps=report.steps.map { step ->
            if(step.requestHex==command)step.copy(acceptedRecords=listOf("48000000000000"))
            else step
        })
        assertEquals(mapOf(2 to "UNVERIFIED",3 to "UNVERIFIED"),altered.mode08Availability)
        assertEquals(mapOf(2 to "UNVERIFIED",3 to "UNVERIFIED"),
            report.copy(observedProtocol=null).mode08Availability)
        assertTrue(report.notExecuted.contains("MODE_08_CONTROL"))
    }

    @Test fun legacyDpfAssessmentAndExportRequireSelectedAdvertisedPidChain()=runBlocking {
        for(protocol in 1..5){
            val data=fixture(protocol)
            fun row(value:String)=frame(protocol,0x10,value.chunked(2).map { it.toInt(16) })
            data["0100"]=row("410088180001")
            data["0120"]=row("412000000001")
            data["0140"]=row("414000008000")
            data["010D"]=row("410D00")
            data["0151"]=row("415104")
            data["08000000000000"]=row("480000E0000000")
            val report=ElmJ1979LegacyRead.run(LegacyReadTarget(protocol,0x10,vin),
                exchange={request,_->data.getValue(request)},protocolCheck={protocol.toString()},requireCurrent={})
            assertEquals("ADVERTISED",report.dpfAssessment.support)
            assertEquals(4,report.dpfAssessment.fuelType)
            assertEquals(0,report.dpfAssessment.speedKmh)
            assertEquals(1000.0,report.dpfAssessment.rpm)
            assertEquals("UNVERIFIED",report.dpfAssessment.regeneration)
            assertFalse(report.dpfAssessment.activationAuthorized)
            assertEquals("ADVERTISED",report.inducementAssessment.support)
            val exported=LegacyMode08EvidenceJson.append(org.json.JSONObject(),report)
            assertEquals(4,exported.getJSONObject("dpf_assessment").getInt("fuel_type"))
            assertFalse(exported.getJSONObject("inducement_assessment").getBoolean("activation_authorized"))
            val missing=report.copy(steps=report.steps.filter { it.requestHex!="0120" })
            assertNull(missing.dpfAssessment.fuelType)
            assertEquals(1000.0,missing.dpfAssessment.rpm)
            val rpm=report.steps.single { it.requestHex=="010C" }
            assertNull(report.copy(steps=report.steps+rpm).dpfAssessment.rpm)
            val altered=report.copy(steps=report.steps.map {
                if(it==rpm)it.copy(rawResponse=row("410C0000"))else it
            })
            assertNull(altered.dpfAssessment.rpm)
        }
    }

    private class PythonSerialFixture(val protocol:Int): ElmLegacyResponseFrames.SerialWire {
        val sent=mutableListOf<String>()
        var resetCount=0
        var closeCount=0
        var now=0L
        var shortWrite=false
        var responseOverride: String?=null
        private val input=ArrayDeque<Int>()
        override suspend fun resetInput(){resetCount++;input.clear()}
        override suspend fun write(bytes:ByteArray,timeoutMs:Long):Int {
            check(timeoutMs in 1..1000)
            val cmd=String(bytes,Charsets.US_ASCII)
            check(cmd.endsWith("\r"))
            val request=cmd.dropLast(1)
            sent+=request
            if(shortWrite)return bytes.size-1
            val reply=responseOverride ?: when(request){
                "ATZ"->"ELM327 v1.5\r>"
                "ATDPN"->"$protocol\r>"
                "0100"->"41 00 80 00 00 00\r>"
                else->"$request\rOK\r>"
            }
            input.addAll(reply.map(Char::code))
            return bytes.size
        }
        override suspend fun readByte(timeoutMs:Long):Int {
            check(timeoutMs in 1..100)
            if(input.isEmpty()){now+=timeoutMs;return -1}
            return input.removeFirst()
        }
        override fun close(){closeCount++}
    }

    @Test fun translatedChunkSerialDoesNotLoseBytesOrAcceptStaleReply()=runBlocking {
        var purges=0;var releases=0;var reads=0;var writes=0
        val chunks=ArrayDeque<ByteArray>()
        val wire=ElmLegacyResponseFrames.BufferedSerialWire(
            purge={purges++;chunks.clear()},
            transmit={bytes,timeout->
                writes++;assertTrue(timeout in 1..1000)
                assertEquals("0100\r",String(bytes,Charsets.US_ASCII))
                chunks.addLast("410080".toByteArray())
                chunks.addLast("000000>\r\n".toByteArray())
            },
            receive={buffer,timeout->
                reads++;assertTrue(timeout in 1..100)
                if(chunks.isEmpty())0 else chunks.removeFirst().let {
                    it.copyInto(buffer);it.size
                }
            },
            release={releases++})
        wire.resetInput()
        assertEquals(1,purges)
        assertEquals(5,wire.write("0100\r".toByteArray(),100))
        val response=StringBuilder()
        while(true){
            val value=wire.readByte(100)
            if(value==62)break
            response.append(value.toChar())
        }
        assertEquals("410080000000",response.toString())
        assertEquals(2,reads)
        assertEquals(5,wire.write("0100\r".toByteArray(),100))
        assertEquals(2,writes)
        wire.close();wire.close()
        assertEquals(1,releases)
        val stale=ElmLegacyResponseFrames.BufferedSerialWire({}, {_,_->},
            {buffer,_->"OK>STALE".toByteArray().let{it.copyInto(buffer);it.size}}, {})
        repeat(3){stale.readByte(100)}
        try{stale.write("0100\r".toByteArray(),100);fail("stale reply accepted")}catch(_:java.io.IOException){}
        stale.close()
        val broken=ElmLegacyResponseFrames.BufferedSerialWire({}, {_,_->},{buffer,_->buffer.size+1},{})
        try{broken.readByte(100);fail("invalid read count accepted")}catch(_:java.io.IOException){}
        broken.close()
    }

    @Test fun nativePortableLegacyCliTranslation()=runBlocking {
        val dir=java.nio.file.Files.createTempDirectory("legacy-portable-").toFile()
        try{
            val dest=dir.resolve("discovery.json").toPath()
            val args=listOf("--port","usb:7","--protocol","2","--output",dest.toString(),
                "--source","discover","--budget","1.25","--confirm-dedicated-adapter")
            val options=ElmJ1979LegacyRead.parsePortableOptions(args)
            val alias=args.map { when(it){ "--budget"->"--budget-ms";"1.25"->"1250";
                "--confirm-dedicated-adapter"->"--confirm-physical-channel";else->it } }
            assertEquals(options,ElmJ1979LegacyRead.parsePortableOptions(alias))
            assertTrue(runCatching { ElmJ1979LegacyRead.parsePortableOptions(args+listOf("--budget-ms","1250")) }.isFailure)
            assertTrue(runCatching { ElmJ1979LegacyRead.parsePortableOptions(args+"--confirm-physical-channel") }.isFailure)
            assertEquals(1250L,options.budgetMs)
            assertEquals(38400,options.baud)
            assertTrue(options.discovery&&options.headered)
            assertTrue(runCatching { ElmJ1979LegacyRead.parsePortableOptions(args+listOf("--vin","1G1FA1RXXR0123456")) }.isFailure)
            assertTrue(runCatching { ElmJ1979LegacyRead.parsePortableOptions(args+listOf("--budget","2")) }.isFailure)
            assertTrue(runCatching { ElmJ1979LegacyRead.parsePortableOptions(args.map { if(it=="1.25")"NaN" else it }) }.isFailure)
            assertTrue(runCatching { ElmJ1979LegacyRead.parsePortableOptions(args.filter { it!="--confirm-dedicated-adapter" }) }.isFailure)
            val wire=PythonSerialFixture(2)
            var opens=0
            fun open(o:ElmJ1979LegacyRead.PortableOptions):ElmLegacyResponseFrames.SerialSession{
                opens++
                assertTrue(java.nio.file.Files.exists(o.output))
                return ElmLegacyResponseFrames.SerialSession(wire,o.protocol,o.baud,o.headered,{wire.now})
            }
            val report=ElmJ1979LegacyRead.executePortable(options,"test",::open,clock={wire.now})
            assertFalse(report.getBoolean("completed"))
            assertEquals("INVALID_RESPONSE_OR_PROTOCOL",report.getString("stop_reason"))
            assertEquals(1,wire.closeCount)
            assertEquals(1,opens)
            val bytes=java.nio.file.Files.readAllBytes(dest)
            val stored=org.json.JSONObject(String(bytes,Charsets.UTF_8))
            assertEquals("camarodiag-functional-j1979-legacy-discovery-v1",stored.getString("schema"))
            assertEquals("ELM_SERIAL_LEGACY_HEADERED",stored.getString("transport"))
            assertEquals(1,stored.getJSONArray("steps").length())
            assertEquals(0,stored.getJSONArray("responders").length())
            assertTrue(stored.isNull("selected_response_source"))
            assertFalse(stored.getBoolean("physical_vehicle_verified"))
            assertTrue(runCatching {
                ElmJ1979LegacyRead.executePortable(options,"test",::open,clock={wire.now})
            }.isFailure)
            assertEquals(1,opens)
            assertArrayEquals(bytes,java.nio.file.Files.readAllBytes(dest))
            val anonymous=options.copy(discovery=false,output=dir.resolve("anonymous.json").toPath())
            val second=PythonSerialFixture(2)
            val anonymousReport=ElmJ1979LegacyRead.executePortable(anonymous,"test",{o->
                ElmLegacyResponseFrames.SerialSession(second,o.protocol,o.baud,o.headered,{second.now})
            },clock={second.now})
            assertEquals("FUNCTIONAL_ANONYMOUS",anonymousReport.getString("scope"))
            assertTrue(anonymousReport.isNull("observed_vin"))
            assertTrue(anonymousReport.isNull("selected_response_source"))
            assertEquals(1,anonymousReport.getJSONArray("inventory").getJSONObject(0)
                .getJSONArray("advertised_ids").getInt(0))
            assertEquals(0,anonymousReport.getJSONArray("identification").length())
            val offline=options.copy(output=dir.resolve("offline.json").toPath())
            val failed=ElmJ1979LegacyRead.executePortable(offline,"test",{throw java.io.IOException("offline")})
            assertFalse(failed.getBoolean("completed"))
            assertEquals("IOException",failed.getString("transport_error"))
            val cancelled=options.copy(output=dir.resolve("cancelled.json").toPath())
            try{
                ElmJ1979LegacyRead.executePortable(cancelled,"test",{error("unexpected open")},
                    requireCurrent={throw kotlinx.coroutines.CancellationException("ended")})
                fail("cancellation swallowed")
            }catch(_:kotlinx.coroutines.CancellationException){}
            val interrupted=org.json.JSONObject(String(java.nio.file.Files.readAllBytes(cancelled.output),Charsets.UTF_8))
            assertTrue(interrupted.getBoolean("cancelled"))
            assertEquals("CANCELLED",interrupted.getString("stop_reason"))
        }finally{dir.deleteRecursively()}
    }

    @Test fun nativeSerialTranslation()=runBlocking {
        for(protocol in 1..5)for(headered in listOf(false,true)){
            val wire=PythonSerialFixture(protocol)
            val session=ElmLegacyResponseFrames.SerialSession(wire,protocol,38400,headered,{wire.now})
            session.configure()
            val config=mutableListOf("ATZ","ATE0","ATL0","ATS1",if(headered)"ATH1" else "ATH0","ATSP$protocol")
            if(headered)config+="ATSH"+when(protocol){1->"616AF1";4,5->"C033F1";else->"686AF1"}
            assertEquals(config,wire.sent)
            assertEquals(1,wire.resetCount)
            assertEquals("41 00 80 00 00 00\r",session.exchange("0100",1000))
            assertEquals(protocol,session.observedProtocol())
            val count=wire.sent.size
            try {session.exchange("04",1000);fail("Mutation admitted")}catch(_:IllegalArgumentException){}
            assertEquals(count,wire.sent.size)
            session.close();session.close()
            assertEquals(1,wire.closeCount)
        }
        val short=PythonSerialFixture(2)
        val shortSession=ElmLegacyResponseFrames.SerialSession(short,2,9600,clock={short.now})
        shortSession.configure()
        short.shortWrite=true
        try{shortSession.exchange("0100",100);fail("Partial write accepted")}catch(_:java.io.IOException){}
        val count=short.sent.size
        try{shortSession.exchange("0100",100);fail("Retired session reused")}catch(_:IllegalArgumentException){}
        assertEquals(count,short.sent.size)
        shortSession.close()
        val missing=PythonSerialFixture(2)
        val timeoutSession=ElmLegacyResponseFrames.SerialSession(missing,2,115200,clock={missing.now})
        timeoutSession.configure()
        missing.responseOverride="410080000000"
        try{timeoutSession.exchange("0100",200);fail("Missing prompt accepted")}catch(_:java.io.IOException){}
        assertEquals(200L,missing.now)
        timeoutSession.close()
        val invalid=PythonSerialFixture(2)
        invalid.responseOverride="UNKNOWN>"
        val invalidSession=ElmLegacyResponseFrames.SerialSession(invalid,2,38400,clock={invalid.now})
        try{invalidSession.configure();fail("Invalid adapter admitted")}catch(_:IllegalArgumentException){}
        assertEquals(1,invalid.closeCount)
    }

    @Test fun anonymousPythonCampaignParity()=runBlocking {
        for(protocol in 1..5){
            val sent=mutableListOf<String>()
            val rows=mutableMapOf(
                "0100" to "410008000000\n410000100000",
                "0105" to "41055A\n410564", "010C" to "410C0FA0\n410C1AF8",
                "03" to "43030100000000\n43420700000000","07" to "47000000000000",
                "020200" to "4202000000\n4202000301",
                "020000" to "42000008000000","020500" to "42050050",
                "0600" to "4600FF80000000","0601" to "46018100010002",
                "08000000000000" to "48000080000000","0900" to "490001C0000000",
                "0901" to "490105")
            rows["0902"]=(listOf(0,0,0)+vin.map(Char::code)).chunked(4)
                .mapIndexed{i,data->(listOf(0x49,2,i+1)+data).joinToString("",transform=ElmLegacyResponseFrames::hex)}
                .joinToString("\n")
            val report=ElmJ1979LegacyRead.runAnonymous(protocol,{req,_->
                sent+=req;assertTrue(ElmJ1979LegacyRead.allowsRead(req));rows[req]?:"NO DATA"
            },{protocol.toString()},{})
            assertTrue(report.completed)
            assertEquals(protocol,report.observedProtocol)
            assertEquals(vin,report.anonymousVinCandidate)
            assertNull(report.observedVin)
            assertNull(report.selectedResponseSource)
            assertNull(report.readiness)
            assertEquals(listOf("0100","03","07","0A","0105","010C"),sent.take(6))
            assertEquals(listOf("0900","0901","0902"),sent.takeLast(3))
            assertEquals(listOf(listOf("P0301"),listOf("C0207")),report.dtcModes.first().anonymousRecords)
            assertEquals(listOf(50.0,60.0,1000.0,1726.0,40.0),report.measurements.map{it.value.number})
            assertEquals(listOf(0,1,0,1,0),report.measurements.map{it.responseIndex})
            assertEquals(listOf(false,true),report.freezeTriggers!!.map{it.value.present})
            assertEquals(listOf(1),report.advertisedControlTests)
            assertEquals(1,report.legacyMonitorResults.size)
            assertFalse(report.wholeVehicleCoverageVerified)
            assertFalse("04" in sent||"08010000000000" in sent)
            assertTrue(report.steps.all{it.frames.isEmpty()})
        }
    }

    @Test fun anonymousMode08CannotMergeAmbiguousContinuationPages()=runBlocking {
        for(protocol in 1..5)for(kind in 0..3){
            val sent=mutableListOf<String>()
            val report=ElmJ1979LegacyRead.runAnonymous(protocol,{request,_->
                sent+=request
                when(request){
                    "0100"->"410000000000"
                    "08000000000000"->when(kind){
                        0->"48000080000001\n48000040000000"
                        3->"48000080000000\n48000040000000"
                        else->"48000080000001"
                    }
                    "08200000000000"->if(kind==1)"48200080000000\n48200040000000" else "48200080000000"
                    else->"NO DATA"
                }
            },{protocol.toString()},{})
            val inventory=report.inventory.single{it.mode==8}
            assertEquals(if(kind in 0..1)"PARTIAL" else "COMPLETE",inventory.state)
            assertEquals(kind in 1..2,"08200000000000" in sent)
            assertEquals(when(kind){0,3->listOf(1,2);1->listOf(1);else->listOf(1,33)},
                report.advertisedControlTests)
            if(kind==1){
                val page=report.steps.single{it.requestHex=="08200000000000"}
                assertEquals("FAILED",page.status)
                assertTrue(page.acceptedRecords.isEmpty())
            }
        }
    }

    @Test fun anonymousMixedResponseCannotSupplyPartialMeasurements()=runBlocking {
        val report=ElmJ1979LegacyRead.runAnonymous(2,{req,_->when(req){
            "0100"->"410008000000"
            "0105"->"41055A\n410D20"
            else->"NO DATA"
        }},{"2"},{})
        assertTrue(report.measurements.isEmpty())
        assertEquals("FAILED",report.steps.single{it.requestHex=="0105"}.status)
        assertTrue(report.steps.single{it.requestHex=="0105"}.acceptedRecords.isEmpty())
        val noResponse=ElmJ1979LegacyRead.runAnonymous(2,{_,_->"NO DATA"},
            {fail("Must not probe protocol");"2"},{})
        assertEquals("NO_POSITIVE_PID00",noResponse.stopReason)
        assertEquals(1,noResponse.steps.size)
    }

    @Test fun pythonDiscoveryWorkflowParity()=runBlocking {
        for(protocol in 1..5) {
            val good=frame(protocol,0x10,listOf(0x41,0,0x80,0,0,1))
            var calls=0
            var checks=0
            var now=0L
            val evidence=ElmLegacyResponseFrames.discoverEvidence(protocol,
                { req, timeout -> assertEquals("0100",req);assertEquals(4000L,timeout);calls++;good },
                { checks++;protocol },clock={now})
            assertTrue(evidence.completed)
            assertEquals(1,calls)
            assertEquals(1,checks)
            assertEquals(protocol,evidence.observedProtocol)
            assertEquals("PASSED",evidence.stepStatus)
            assertFalse(evidence.wholeVehicleCoverageVerified)
            assertNull(evidence.observedVin)
            val late=ElmLegacyResponseFrames.discoverEvidence(protocol,
                { _,timeout -> now+=timeout;good },{ fail("Late response must not confirm protocol");protocol },
                budgetMs=200,clock={now})
            assertEquals("BUDGET_EXHAUSTED",late.stopReason)
            assertEquals("NOT_TESTED",late.stepStatus)
            assertTrue(late.frames.isEmpty())
            assertNull(late.observedProtocol)
            val empty=ElmLegacyResponseFrames.discoverEvidence(protocol,{_,_->"NO DATA"},
                {fail("No response must not confirm protocol");protocol},clock={now})
            assertEquals("NO_RESPONSE",empty.stopReason)
            val conflict=ElmLegacyResponseFrames.discoverEvidence(protocol,{_,_->"$good\n$good"},
                {protocol},clock={now})
            assertEquals("NO_VERIFIED_SOURCE",conflict.stopReason)
            assertEquals(2,conflict.responders.single().frames.size)
            val mismatch=ElmLegacyResponseFrames.discoverEvidence(protocol,{_,_->good},{0},clock={now})
            assertEquals("PROTOCOL_MISMATCH",mismatch.stopReason)
            assertTrue(mismatch.responders.isEmpty())
        }
    }

    @Test fun pythonPid00ClassifierParity() {
        for (protocol in 1..5) {
            val good = frame(protocol,0x10,listOf(0x41,0,0x80,0,0,1))
            val negative = frame(protocol,0x12,listOf(0x7F,1,0x11))
            val pending = frame(protocol,0x13,listOf(0x7F,1,0x78))
            val duplicate = frame(protocol,0x11,listOf(0x41,0,0,0,0,0))
            val raw = listOf(good,negative,pending,duplicate,duplicate).joinToString("\n")
            val rows = ElmLegacyResponseFrames.decode(protocol,"0100",raw)
            val classified = ElmLegacyResponseFrames.classifyPid00(rows)
            assertEquals(listOf("10","11","12","13"),classified.map { it.source })
            assertEquals(listOf("PASSED","FAILED","NOT_TESTED","FAILED"),classified.map { it.status })
            assertEquals(listOf(1),classified[0].supportedPids)
            assertEquals(true,classified[0].hasNextPage)
            assertEquals(2,classified[1].frames.size)
            assertEquals("NRC_11",classified[2].detail)
            assertNull(classified[3].supportedPids)
        }
    }

    @Test fun fiveVariantsAreScopedToSelectedHeader()=runBlocking {
        for(protocol in 1..5) {
            val sent=mutableListOf<String>()
            val replies=fixture(protocol)
            val result=ElmJ1979LegacyRead.run(LegacyReadTarget(protocol,0x10,vin),
                exchange={req,_ -> sent+=req;assertTrue(ElmJ1979LegacyRead.allowsRead(req));replies[req]?:"NO DATA"},
                protocolCheck={protocol.toString()},requireCurrent={})
            assertTrue(result.completed)
            assertEquals(vin,result.observedVin)
            assertEquals("MATCH",result.vinMatch)
            assertEquals(listOf("11"),result.otherSources)
            assertEquals(listOf("0100","0900","0901","0902"),sent.take(4))
            assertEquals(listOf("P0123"),result.dtcModes.first().codes)
            assertEquals(emptyList<String>(),result.dtcModes[1].codes)
            assertNull(result.dtcModes[2].codes)
            assertEquals(50.0,result.measurements.single { it.pid==5 }.number,0.0)
            assertEquals(1000.0,result.measurements.single { it.pid==12 }.number,0.0)
            assertFalse(result.readiness!!.milOn)
            assertFalse(result.freezeTrigger!!.present)
            assertEquals(1,result.monitors.single().valueEncoded)
            assertFalse(result.wholeVehicleCoverageVerified)
            assertFalse(result.physicalVehicleVerified)
            assertFalse("04" in sent)
            assertFalse("08010000000000" in sent)
            assertFalse("010D" in sent)
            assertEquals(2,result.steps.single { it.requestHex=="03" }.frames.size)
        }
    }
    @Test fun mismatchingVinStopsBeforeOtherServices()=runBlocking {
        val sent=mutableListOf<String>()
        val replies=fixture(2)
        val report=ElmJ1979LegacyRead.run(LegacyReadTarget(2,0x10,"1FA6P8TH0L5100000"),
            {req,_->sent+=req;replies.getValue(req)},{ "2" },{})
        assertEquals("VIN_MISMATCH",report.stopReason)
        assertEquals(listOf("0100","0900","0901","0902"),sent)
        assertTrue(report.measurements.isEmpty())
    }
    @Test fun incompleteSelectedVinCannotUseOtherSource()=runBlocking {
        val replies=fixture(2)
        replies["0902"]=replies.getValue("0902").lines().drop(1).joinToString("\n")
        val report=ElmJ1979LegacyRead.run(LegacyReadTarget(2,0x10,vin),
            {req,_->replies.getValue(req)},{"2"},{})
        assertEquals("VIN_UNVERIFIED",report.stopReason)
        assertNull(report.observedVin)
    }
    @Test fun latePid00NeverEstablishesProtocol()=runBlocking {
        var now=0L
        val report=ElmJ1979LegacyRead.run(LegacyReadTarget(2,0x10,vin),
            {_,timeout->now+=timeout;fixture(2).getValue("0100")},
            {fail("Late result must not advance");"2"},{},100,{now})
        assertEquals("BUDGET_EXHAUSTED",report.stopReason)
        assertEquals("LATE_RESPONSE",report.steps.single().detail)
        assertNull(report.observedProtocol)
    }
    @Test fun selectedSourceDuplicateAndChecksumFailureAreRejected()=runBlocking {
        for(raw in listOf(fixture(2).getValue("0100").lines().first().let { "$it\n$it" },
            fixture(2).getValue("0100").lines().first().let { it.dropLast(2)+"00" })) {
            val report=ElmJ1979LegacyRead.run(LegacyReadTarget(2,0x10,vin),
                {_,_->raw},{fail("Invalid initial source");"2"},{})
            assertFalse(report.completed)
            assertEquals("FAILED",report.steps.single().status)
        }
    }
    @Test fun allowlistDoesNotAdmitMutationsOrAdapterCommands() {
        for(command in listOf("04","08010000000000","ATZ","2E0101","020201","050103","08000100000000"))
            assertFalse(command,ElmJ1979LegacyRead.allowsRead(command))
        for(command in listOf("0100","020200","03","050001","0600","0700".take(2),"08000000000000","0902","0A"))
            assertTrue(command,ElmJ1979LegacyRead.allowsRead(command))
    }
}
