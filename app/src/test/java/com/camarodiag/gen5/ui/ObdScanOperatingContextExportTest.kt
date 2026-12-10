package com.camarodiag.gen5.ui

import com.camarodiag.gen5.data.obd.ObdFreezeFrameRead
import com.camarodiag.gen5.data.obd.ObdMode01Observation
import com.camarodiag.gen5.data.obd.ObdMode01Read
import com.camarodiag.gen5.data.obd.ObdScanReport
import com.camarodiag.gen5.data.obd.ObdMode05Report
import com.camarodiag.gen5.data.obd.ObdMode05SensorInventory
import com.camarodiag.gen5.data.obd.ObdMode05Result
import com.camarodiag.gen5.data.obd.ObdMode08Inventory
import com.camarodiag.gen5.data.obd.ObdMode08Page
import com.camarodiag.gen5.data.obd.ObdVehicleInfoRead
import com.camarodiag.gen5.data.obd.ObdJ1979ExtendedVehicleInfo
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** The UI export consumes the same native, source-scoped scan data; no Python or ECU I/O. */
class ObdScanOperatingContextExportTest {
    private fun read(pid:Int,raw:String,source:String,data:List<Int>) =
        ObdMode01Read(pid,raw,listOf(ObdMode01Observation(source,data,true,1)))

    private fun report(reads:List<ObdMode01Read>,support:Map<String,Set<Int>>,
        freezeSource:String?=null, freezeReads:List<ObdFreezeFrameRead> = emptyList(),
        freezeSupported:Set<Int> = emptySet()) =
        ObdScanReport(
            supportedPids=support.values.flatten().toSet(),
            liveData=emptyList(),
            confirmedDtcs=emptyList(),
            pendingDtcs=emptyList(),
            permanentDtcs=emptyList(),
            vin=null,
            calibrationIds=emptyList(),
            calibrationVerificationNumbers=emptyList(),
            ecuNames=emptyList(),
            readiness=null,
            freezeFrame=emptyMap(),
            monitorTestRaw=null,
            adapterInfo=mapOf("IDENTIFICATION" to "ELM327 physical"),
            respondingEcuAddresses=support.keys.toList(),
            rawLog=listOf("> 0106"),
            supportedPidsByResponder=support,
            mode01Reads=reads,
            freezeFrameResponder=freezeSource,
            freezeFrameSupportedPids=freezeSupported,
            freezeFrameReads=freezeReads
        )

    @Test fun exportKeepsMode09SourceAndUnresolvedRecordsSeparateFromRawLimits() {
        val scan = report(emptyList(), mapOf("7EA" to emptySet(), "7EE" to emptySet())).copy(
            mode09IdentityEvidence = mapOf(
                4 to com.camarodiag.gen5.data.obd.ObdMode09IdentityEvidence(
                    recordsByResponder = mapOf("7EA" to listOf("CAL-TEST")),
                    unresolvedResponders = setOf("7EE"),
                    headerlessValues = listOf("ANONYMOUS"),
                    physicalResponse = "7EA1013490401",
                    headerlessResponse = "013\n0:490401414E4F",
                    physicalAttributionIncomplete = true,
                    rawAttempts = listOf("013\n0:490401414E4F","7EA1013490401","NO DATA")
                )
            ),
            liveData = listOf(
                com.camarodiag.gen5.data.obd.ObdValue(5, "Coolant", "215.00", "°C", listOf(255), "7EE"),
                com.camarodiag.gen5.data.obd.ObdValue(7, "Trim", "-100.0", "%", listOf(0), "7EA")
            )
        )
        val root = JSONObject(ObdScanJsonExport.encode(scan,42))
        val field = root.getJSONObject("mode09IdentityEvidence").getJSONObject("04")
        val mapped = field.getJSONObject("recordsByResponder")
        assertEquals("CAL-TEST", mapped.getJSONArray("7EA").getString(0))
        assertFalse(mapped.has("7EE"))
        assertEquals("7EE", field.getJSONArray("unresolvedResponders").getString(0))
        assertEquals("ANONYMOUS", field.getJSONArray("headerlessValues").getString(0))
        assertEquals("ANONYMOUS", field.getJSONArray("unattributedValues").getString(0))
        assertEquals("013\n0:490401414E4F", field.getString("headerlessResponse"))
        assertEquals("7EA1013490401", field.getString("physicalResponse"))
        val attempts = field.getJSONArray("rawAttempts")
        assertEquals(3, attempts.length())
        assertEquals("013\n0:490401414E4F", attempts.getString(0))
        assertEquals("7EA1013490401", attempts.getString(1))
        assertEquals("NO DATA", attempts.getString(2))
        assertTrue(field.getBoolean("physicalAttributionIncomplete"))
        assertFalse(field.getBoolean("oemIdentityVerified"))
        assertFalse(root.getBoolean("combustionParameterApplicabilityVerified"))
        assertTrue(root.getJSONArray("liveData").getJSONObject(0).getBoolean("temperatureAtEncodingLimit"))
        assertTrue(root.getJSONArray("liveData").getJSONObject(1).getBoolean("fuelTrimAtEncodingLimit"))
    }

    @Test fun exportKeepsExtendedMode09RejectedAttemptsInWireOrder() {
        val words = listOf(14,163,0,14,0,14,7,14,7,14,33,14,0,0,0,0)
        // Synthetic fixture: final denominator is deliberately zero here,
        // not a reconstruction of any missing field from a vehicle export.
        val bytes = listOf(0x49,8,16)+words.flatMap { listOf(it shr 8,it and 255) }
        val complete = bytes.joinToString("") { "%02X".format(it) }
        val incomplete = complete.dropLast(4)
        val decoded = requireNotNull(ObdJ1979ExtendedVehicleInfo.can(8,bytes))
        val scan = report(emptyList(),mapOf("7E8" to emptySet())).copy(
            vehicleInfoReads = listOf(ObdVehicleInfoRead(8,complete,listOf(bytes),
                extendedRecords=listOf(decoded),recordsByResponder=mapOf("7E8" to listOf(bytes)),
                expectedResponders=setOf("7E8"),responseComplete=true,
                rawAttempts=listOf(incomplete,complete))))
        val row = JSONObject(ObdScanJsonExport.encode(scan,42))
            .getJSONArray("vehicleInfoReads").getJSONObject(0)
        assertEquals(complete,row.getString("rawResponse"))
        assertEquals(incomplete,row.getJSONArray("rawAttempts").getString(0))
        assertEquals(complete,row.getJSONArray("rawAttempts").getString(1))
        assertTrue(row.getBoolean("responseComplete"))
        assertNull(ObdJ1979ExtendedVehicleInfo.can(8,bytes.dropLast(2)))
        assertNull(decoded.monitors.last().ratio)
    }

    @Test fun exportDoesNotProjectAnIdentifierMarkedUnresolvedAcrossRetries() {
        val pdu=listOf(0x49,13,1)+"SERIAL-0000000001".map(Char::code)
        val scan=report(emptyList(),mapOf("7E8" to emptySet())).copy(
            vehicleInfoReads=listOf(ObdVehicleInfoRead(13,"synthetic",listOf(pdu),
                recordsByResponder=mapOf("7E8" to listOf(pdu)),
                expectedResponders=setOf("7E8"),unresolvedResponders=setOf("7E8"),responseComplete=false)))
        val row=JSONObject(ObdScanJsonExport.encode(scan,42)).getJSONArray("vehicleInfoReads").getJSONObject(0)
        assertEquals(1,row.getJSONObject("recordsByResponder").getJSONArray("7E8").length())
        assertEquals(0,row.getJSONObject("extendedRecordsByResponder").getJSONArray("7E8").length())
        assertFalse(row.getBoolean("responseComplete"))
    }

    @Test fun exportDoesNotProjectConflictingCountersForOneAddress() {
        fun pdu(offset:Int) = listOf(0x49,8,16)+List(16){it+offset}.flatMap { listOf(it shr 8,it and 255) }
        val a=pdu(0);val b=pdu(1);val peer=pdu(2)
        val decoded=requireNotNull(ObdJ1979ExtendedVehicleInfo.can(8,peer))
        val scan=report(emptyList(),mapOf("7E8" to emptySet(),"7EB" to emptySet())).copy(
            vehicleInfoReads=listOf(ObdVehicleInfoRead(8,"synthetic",listOf(a,b,peer),
                extendedRecords=listOf(decoded),recordsByResponder=mapOf("7E8" to listOf(a,b),"7EB" to listOf(peer)),
                expectedResponders=setOf("7E8","7EB"),unresolvedResponders=setOf("7E8"),responseComplete=false)))
        val row=JSONObject(ObdScanJsonExport.encode(scan,42)).getJSONArray("vehicleInfoReads").getJSONObject(0)
        val raw=row.getJSONObject("recordsByResponder")
        val extended=row.getJSONObject("extendedRecordsByResponder")
        assertEquals(2,raw.getJSONArray("7E8").length())
        assertEquals(0,extended.getJSONArray("7E8").length())
        assertEquals(1,extended.getJSONArray("7EB").length())
        assertFalse(row.getBoolean("responseComplete"))
    }

    @Test fun exportKeepsNonstandardEcuNamesSeparateFromStandardIdentification() {
        val scan=report(emptyList(),mapOf("7EF" to emptySet())).copy(
            mode09IdentityEvidence=mapOf(10 to com.camarodiag.gen5.data.obd.ObdMode09IdentityEvidence(
                unresolvedResponders=setOf("7EF"),
                physicalAttributionIncomplete=true,
                nonstandardEcuNamesByResponder=mapOf("7EF" to listOf("TCRD1_MCBK3X04")),
                nonstandardHeaderlessEcuNames=listOf("RAW_NAME")
            )))
        val root=JSONObject(ObdScanJsonExport.encode(scan,42))
        val field=root.getJSONObject("mode09IdentityEvidence").getJSONObject("0A")
        assertFalse(field.getJSONObject("recordsByResponder").has("7EF"))
        assertEquals("TCRD1_MCBK3X04",field.getJSONObject("nonstandardEcuNamesByResponder")
            .getJSONArray("7EF").getString(0))
        assertEquals("RAW_NAME",field.getJSONArray("nonstandardHeaderlessEcuNames").getString(0))
        assertEquals(0,root.getJSONArray("ecuNames").length())
        assertFalse(field.getBoolean("oemIdentityVerified"))
    }

    @Test fun dpfComparisonRequiresAddressedVinAndCompleteInventoryInBothScans() {
        val d = com.camarodiag.gen5.data.obd.ObdMode08Definition
        val vin = "1G1FA1RXXR0123456"
        val source = "7E8"
        val bitmap = listOf(0x48,0,0x40,0,0,0)
        val identity = com.camarodiag.gen5.data.obd.ObdMode09IdentityEvidence(
            recordsByResponder=mapOf(source to listOf(vin)),
            physicalResponse="490201" + vin.map { "%02X".format(it.code) }.joinToString(""))
        fun scan(active:Boolean):ObdScanReport {
            val state=listOf(3,if(active)3 else 2,0,0,0,0,0)
            return report(listOf(
                read(0x51,"415104",source,listOf(4)),
                read(0x8B,"418B"+state.joinToString("") { "%02X".format(it) },source,state)
            ),mapOf(source to setOf(0x51,0x8B))).copy(
                vin=vin,physicalCanResponder=source,pidInventoryComplete=true,
                mode09IdentityEvidence=mapOf(2 to identity),
                mode08=ObdMode08Inventory(setOf(2),true,listOf(
                    ObdMode08Page(0,"0800","480040000000",listOf(bitmap),mapOf(source to bitmap))
                ),source,mapOf(source to setOf(2))))
        }
        val first=scan(false)
        val second=scan(true)
        val before=requireNotNull(d.comparisonSnapshot(first))
        val after=requireNotNull(d.comparisonSnapshot(second))
        assertEquals(mapOf(source to "OBSERVED_INACTIVE_TO_ACTIVE"),d.compareSnapshots(before,after))
        assertEquals(mapOf(source to "OBSERVED_ACTIVE_TO_INACTIVE"),d.compareSnapshots(after,before))
        assertTrue(d.compareSnapshots(before,after.copy(vin="2G1FA1RXXR0123456")).isEmpty())
        assertTrue(d.compareSnapshots(before,after.copy(transportScope="ELM:6")).isEmpty())
        assertTrue(d.compareSnapshots(before,after.copy(byResponder=mapOf("7E9" to after.byResponder.getValue(source)))).isEmpty())
        for(invalid in listOf(
            second.copy(vin=null),
            second.copy(pidInventoryComplete=false),
            second.copy(mode08=second.mode08!!.copy(complete=false)),
            second.copy(nativeUsbEvidence="{}"),
            second.copy(adapterInfo=mapOf("IDENTIFICATION" to "SIMULATED")),
            second.copy(mode09IdentityEvidence=emptyMap()),
            second.copy(mode09IdentityEvidence=mapOf(2 to identity.copy(recordsByResponder=emptyMap(),headerlessValues=listOf(vin)))),
            second.copy(mode09IdentityEvidence=mapOf(2 to identity.copy(unresolvedResponders=setOf(source)))),
            second.copy(mode09IdentityEvidence=mapOf(2 to identity.copy(headerlessValues=listOf("2G1FA1RXXR0123456")))),
            second.copy(mode09IdentityEvidence=mapOf(2 to identity.copy(recordsByResponder=mapOf("7E9" to listOf(vin)))))
        ))assertNull(d.comparisonSnapshot(invalid))
    }

    @Test fun archivedDpfReportsReplayInventoriesAndRawVinWithoutTrustingDerivedState() {
        val vin="1G1FA1RXXR0123456"
        val source="7E8"
        val other="2G1FA1RXXR0123456"
        val codec=ObdDpfArchiveJson
        fun hex(bytes:List<Int>)=bytes.joinToString("") { "%02X".format(it) }
        fun framed(bytes:List<Int>,address:String=source):String {
            val frames=if(bytes.size<=7)listOf(listOf(bytes.size)+bytes) else
                listOf(listOf(0x10,bytes.size)+bytes.take(6))+
                    bytes.drop(6).chunked(7).mapIndexed { index,part -> listOf(0x21+index)+part }
            return frames.joinToString("\n") { frame ->
                "$address "+frame.size+" "+frame.joinToString(" ") { "%02X".format(it) }
            }
        }
        fun fixture(active:Boolean,elm:Boolean=false,ecu:String=source):ObdScanReport {
            fun raw(bytes:List<Int>)=if(elm)framed(bytes,ecu)else hex(bytes)
            val vinPdu=listOf(0x49,2,1)+vin.map { it.code }
            val vinRaw=raw(vinPdu)
            val state=listOf(3,if(active)3 else 2,0,0,0,0,0)
            val fuelRaw=raw(listOf(0x41,0x51,4))
            val stateRaw=raw(listOf(0x41,0x8B)+state)
            val bitmap=listOf(0x48,0,0x40,0,0,0)
            val modeRaw=raw(bitmap)
            val pages=listOf(
                listOf(0x41,0,0,0,0,1),listOf(0x41,0x20,0,0,0,1),
                listOf(0x41,0x40,0,0,0x80,1),listOf(0x41,0x60,0,0,0,1),
                listOf(0x41,0x80,0,0x20,0,0))
            val log=mutableListOf<String>()
            if(elm){
                log+="> 0100 -> "+raw(pages.first())
                log+="> ATDPN -> A6"
            }
            pages.forEach { log+="> 01%02X -> ".format(it[1])+raw(it) }
            log+="> 0151 -> $fuelRaw"
            log+="> 018B -> $stateRaw"
            if(elm)log+="> 0902 -> "+hex(vinPdu)
            log+="> 0800 -> $modeRaw"
            log+="> 0902 -> $vinRaw"
            return report(listOf(read(0x51,fuelRaw,ecu,listOf(4)),read(0x8B,stateRaw,ecu,state)),
                mapOf(ecu to setOf(0x51,0x8B))).copy(
                vin=vin,physicalCanResponder=ecu.takeUnless { elm },
                negotiatedElmProtocol=6.takeIf { elm },pidInventoryComplete=true,rawLog=log,
                mode09IdentityEvidence=mapOf(2 to com.camarodiag.gen5.data.obd.ObdMode09IdentityEvidence(
                    recordsByResponder=mapOf(ecu to listOf(vin)),physicalResponse=vinRaw,
                    headerlessValues=if(elm)listOf(vin)else emptyList(),
                    headerlessResponse=hex(vinPdu).takeIf { elm })),
                mode08=ObdMode08Inventory(setOf(2),true,listOf(
                    ObdMode08Page(0,"0800",modeRaw,listOf(bitmap),mapOf(ecu to bitmap))
                ),ecu.takeUnless { elm },mapOf(ecu to setOf(2))))
        }
        fun bytes(scan:ObdScanReport,time:Long=42)=ObdScanJsonExport.encode(scan,time).toByteArray()
        fun replay(scan:ObdScanReport)=codec.replay(bytes(scan),vin)
        fun rejects(block:()->Unit){
            var rejected=false
            try{block()}catch(_:Exception){rejected=true}
            assertTrue("Inconsistent historical archive must be rejected",rejected)
        }
        for(elm in listOf(false,true)){
            val before=fixture(false,elm)
            val after=fixture(true,elm)
            val a=replay(before);val b=replay(after)
            for(linux in listOf(false,true)){
                val desktop=codec.replay(DpfDesktopArchiveFixture.archive(linux,true).toString().toByteArray(),vin)
                assertEquals("OBSERVED_INACTIVE_TO_ACTIVE",codec.compare(a,desktop).changes[source])
                assertEquals("OBSERVED_ACTIVE_TO_INACTIVE",codec.compare(desktop,a).changes[source])
                val mixed=JSONObject(codec.encode(codec.compare(a,desktop)))
                assertEquals("camarodiag-obd-scan-v1",mixed.getString("firstSourceSchema"))
                assertFalse(mixed.getBoolean("canRateVerified"))
                assertTrue(mixed.isNull("firstRequestCanId"))
            }
            if(elm){
                val incompatible=codec.replay(DpfDesktopArchiveFixture.archive(false,true,35).toString().toByteArray(),vin)
                rejects { codec.compare(a,incompatible) }
            }
            val result=codec.compare(a,b)
            assertEquals("OBSERVED_INACTIVE_TO_ACTIVE",result.changes[source])
            assertEquals("OBSERVED_ACTIVE_TO_INACTIVE",codec.compare(b,a).changes[source])
            val exported=JSONObject(codec.encode(result))
            assertEquals(a.sha256,exported.getString("firstSha256"))
            assertEquals(b.sha256,exported.getString("secondSha256"))
            assertFalse(exported.getBoolean("activationAuthorized"))
            assertFalse(exported.getBoolean("physicalVehicleVerified"))
            assertFalse(exported.getBoolean("chronologyVerified"))
            assertFalse(exported.getBoolean("regenerationCompletionVerified"))
            val forged=JSONObject(String(bytes(after),Charsets.UTF_8))
            forged.getJSONObject("mode08").getJSONObject("dpfAssessmentByResponder")
                .getJSONObject(source).put("regeneration","NOT_IN_PROGRESS")
            val reprojection=codec.replay(forged.toString().toByteArray(),vin)
            assertEquals("IN_PROGRESS",reprojection.snapshot.byResponder.getValue(source).regeneration)
            rejects { codec.compare(a,codec.replay(bytes(before,43),vin)) }
            rejects { codec.replay(bytes(after),other) }
            rejects { replay(after.copy(pidInventoryComplete=false)) }
            rejects { replay(after.copy(pidAttributionIncomplete=true)) }
            rejects { replay(after.copy(rawLog=after.rawLog.filterNot { it.startsWith("> 0140") })) }
            rejects { replay(after.copy(rawLog=after.rawLog+"> 0802 -> 4802")) }
            val conflictingVin=if(elm)framed(listOf(0x49,2,1)+other.map { it.code })else hex(listOf(0x49,2,1)+other.map { it.code })
            rejects { replay(after.copy(rawLog=after.rawLog+("> 0902 -> "+conflictingVin))) }
            rejects { replay(after.copy(mode01Reads=after.mode01Reads.filterNot { it.pid==0x8B })) }
            rejects { replay(after.copy(mode08=after.mode08!!.copy(pages=emptyList()))) }
            rejects { replay(after.copy(mode09IdentityEvidence=emptyMap())) }
            rejects { replay(after.copy(supportedPidsByResponder=mapOf(source to setOf(0x51)))) }
            rejects { codec.compare(a,replay(fixture(true,elm,"7E9"))) }
        }
        val elm=fixture(true,true)
        rejects { replay(elm.copy(negotiatedElmProtocol=7)) }
        rejects { replay(elm.copy(negotiatedElmProtocol=7,
            rawLog=elm.rawLog.map { if(it=="> ATDPN -> A6")"> ATDPN -> A7" else it })) }
        rejects { replay(fixture(true,false,"18DAF1FF")) }
        rejects { replay(fixture(true,false,"18DAF1FE")) }
        rejects { replay(fixture(true,false,"18DAF1F1")) }
        val wide=fixture(true,false,"18DAF110")
        assertEquals("IN_PROGRESS",replay(wide).snapshot.byResponder.getValue("18DAF110").regeneration)
        rejects { codec.compare(replay(fixture(false)),replay(fixture(true,true))) }
        rejects { codec.readBounded(java.io.ByteArrayInputStream(ByteArray(codec.MAX_BYTES+1))) }
    }

    @Test fun inducementExportKeepsStatesButNeverGrantsReinitialization() {
        val source="7E8"
        val bitmap=listOf(0x48,0,0x20,0,0,0)
        val scan=report(listOf(read(0xC8,"41C824",source,listOf(0x24))),
            mapOf(source to setOf(0xC8))).copy(
            physicalCanResponder=source,pidInventoryComplete=true,
            mode08=ObdMode08Inventory(setOf(3),true,listOf(
                ObdMode08Page(0,"0800","480020000000",listOf(bitmap),mapOf(source to bitmap))),
                source,mapOf(source to setOf(3))))
        val mode=JSONObject(ObdScanJsonExport.encode(scan,42)).getJSONObject("mode08")
        val evidence=mode.getJSONObject("inducementAssessmentByResponder").getJSONObject(source)
        assertEquals("ADVERTISED",evidence.getString("support"))
        assertEquals(3,evidence.getJSONArray("states").length())
        assertFalse(evidence.getBoolean("activationAuthorized"))
        assertFalse(evidence.getBoolean("reinitializationVerified"))
        assertFalse(mode.getBoolean("actuationPerformed"))
    }

    @Test fun dpfAssessmentKeepsRawInventoryAndOperatingEvidenceOnSameResponder() {
        val bitmap = listOf(0x48,0,0x40,0,0,0)
        val other = listOf(0x48,0,0x80,0,0,0)
        val scan = report(listOf(
            read(0x51,"7E8 03 41 51 04","7E8",listOf(4)),
            read(0x0D,"7E9 03 41 0D 00","7E9",listOf(0)),
            read(0x0C,"7E8 04 41 0C 0C 80","7E8",listOf(0x0C,0x80))
        ),mapOf("7E8" to setOf(0x51,0x0C),"7E9" to setOf(0x0D))).copy(
            mode08=ObdMode08Inventory(setOf(1,2),true,listOf(
                ObdMode08Page(0,"0800","7E8 06 48 00 40 00 00 00\n7E9 06 48 00 80 00 00 00",
                    listOf(bitmap,other),mapOf("7E8" to bitmap,"7E9" to other))),
                supportedTestsByResponder=mapOf("7E8" to setOf(2),"7E9" to setOf(1))))
        val dpf=scan.dpfAssessmentByResponder
        assertEquals("ADVERTISED",dpf.getValue("7E8").support)
        assertEquals(4,dpf.getValue("7E8").fuelType)
        assertEquals(800.0,dpf.getValue("7E8").rpm!!,0.0)
        assertNull(dpf.getValue("7E8").speedKmh)
        assertEquals("NOT_ADVERTISED",dpf.getValue("7E9").support)
        assertNull(dpf.getValue("7E9").fuelType)
        val json=JSONObject(ObdScanJsonExport.encode(scan,42)).getJSONObject("mode08")
            .getJSONObject("dpfAssessmentByResponder").getJSONObject("7E8")
        assertFalse(json.getBoolean("activationAuthorized"))
        assertTrue(json.isNull("speedKmh"))
        assertEquals("OPERATING_EVIDENCE_INCOMPLETE",json.getString("reason"))
        val bad=scan.copy(mode08=scan.mode08!!.copy(pages=scan.mode08!!.pages.map {
            it.copy(rawResponse="480040000000")
        }))
        assertEquals("UNVERIFIED",bad.dpfAssessmentByResponder.getValue("7E8").support)
        val duplicate=scan.copy(mode01Reads=scan.mode01Reads+scan.mode01Reads.first())
        assertNull(duplicate.dpfAssessmentByResponder.getValue("7E8").fuelType)
        val forged=scan.copy(mode01Reads=scan.mode01Reads.map {
            if(it.pid!=0x51)it else it.copy(observations=it.observations.map { row -> row.copy(bytes=listOf(1)) })
        })
        assertNull(forged.dpfAssessmentByResponder.getValue("7E8").fuelType)
        // The display parser may ignore unrelated rows; DPF evidence must not.
        for (badRaw in listOf(
            "7E8 03 41 51 04\n7E8 03 7F 01 22",
            "7E8 03 41 51 04\n7E8 03 41 05 64",
            "7E8 03 41 51 04\n7E8 10 09 41 8B 03 00 00 00",
            "7E8 03 41 51 04\n415104"
        )) {
            val mixed=scan.copy(mode01Reads=scan.mode01Reads.map {
                if(it.pid!=0x51)it else it.copy(rawResponse=badRaw)
            })
            assertNull(mixed.dpfAssessmentByResponder.getValue("7E8").fuelType)
        }
        // A selected physical link cannot borrow a headerless record from
        // a response envelope containing any foreign source.
        val selected=scan.copy(physicalCanResponder="7E8",
            mode08=scan.mode08!!.copy(physicalResponder="7E8",pages=scan.mode08!!.pages.map {
                it.copy(rawResponse="480040000000",recordsByResponder=mapOf("7E8" to bitmap))
            }),mode01Reads=listOf(read(0x51,"415104","7E8",listOf(4))))
        assertEquals(4,selected.dpfAssessmentByResponder.getValue("7E8").fuelType)
        val mixedPhysical=selected.copy(mode01Reads=listOf(
            read(0x51,"7E8 03 41 51 04\n7E9 03 7F 01 22","7E8",listOf(4))))
        assertNull(mixedPhysical.dpfAssessmentByResponder.getValue("7E8").fuelType)
        val withPressure=selected.copy(
            supportedPidsByResponder=mapOf("7E8" to setOf(0x51,0x7A)),
            mode01Reads=selected.mode01Reads+read(0x7A,"417A01FF9C00000000",
                "7E8",listOf(1,0xFF,0x9C,0,0,0,0)))
        val exported=JSONObject(ObdScanJsonExport.encode(withPressure,42)).getJSONObject("mode08")
            .getJSONObject("dpfAssessmentByResponder").getJSONObject("7E8")
        val signal=exported.getJSONArray("measurements").getJSONObject(0)
        assertEquals(0x7A,signal.getInt("pid"))
        assertEquals("dpf-bank-1-delta",signal.getString("name"))
        assertEquals(-1.0,signal.getDouble("number"),0.0)
        assertFalse(exported.getBoolean("regenerationCompletionVerified"))
        val foreignPressure=withPressure.copy(mode01Reads=withPressure.mode01Reads.map {
            if(it.pid!=0x7A)it else it.copy(rawResponse="7E9 10 09 41 7A 01 FF 9C 00\n7E9 21 00 00 00")
        })
        assertTrue(foreignPressure.dpfAssessmentByResponder.getValue("7E8").measurements.isEmpty())
    }

    @Test fun exportPreservesLegacyTestsAndAddressedMode08And09Inventories() {
        val pdu = listOf(0x49,8,16) + List(32) { 0 }
        val mode08Pdu = listOf(0x48,0,0x80,0,0,0)
        val mode08Other = listOf(0x48,0,0x40,0,0,0)
        val scan = report(emptyList(),emptyMap()).copy(
            mode05 = ObdMode05Report(3,false,setOf(1),emptyList(),
                mapOf(0x13 to setOf(1)),listOf(ObdMode05SensorInventory(
                    1,setOf(1,5,6),true,setOf(1,5),listOf(ObdMode05Result(1,1,listOf(90))),setOf(5)))),
            mode08 = ObdMode08Inventory(setOf(1,2),true,listOf(
                ObdMode08Page(0,"0800","raw",listOf(mode08Pdu,mode08Other),
                    mapOf("7E8" to mode08Pdu,"7E9" to mode08Other))),
                supportedTestsByResponder = mapOf("7E8" to setOf(1),"7E9" to setOf(2))),
            vehicleInfoSupportedTypesByResponder = mapOf("7E8" to setOf(8),"7E9" to setOf(8)),
            vehicleInfoReads = listOf(ObdVehicleInfoRead(8,"raw",listOf(pdu),
                listOf(requireNotNull(ObdJ1979ExtendedVehicleInfo.can(8,pdu))),
                mapOf("7E8" to listOf(pdu)),setOf("7E8","7E9"),setOf("7E9"),setOf("7EA"),false))
        )
        val root = JSONObject(ObdScanJsonExport.encode(scan,42))
        val legacy = root.getJSONObject("mode05")
        assertEquals("ANONYMOUS",legacy.getString("responderAttribution"))
        assertEquals(1,legacy.getJSONObject("presenceByPid").getJSONArray("13").getInt(0))
        val sensor = legacy.getJSONArray("sensorInventories").getJSONObject(0)
        assertFalse(sensor.getBoolean("complete"))
        assertEquals(6,sensor.getJSONArray("unqueriedTids").getInt(0))
        assertEquals(5,sensor.getJSONArray("incompleteResponseTids").getInt(0))
        assertEquals(2,sensor.getJSONArray("unresolvedTids").length())
        val result = sensor.getJSONArray("results").getJSONObject(0)
        assertEquals(90,result.getJSONArray("encodedData").getInt(0))
        assertEquals("V",result.getJSONObject("scaled").getString("unit"))
        assertEquals(0.45,result.getJSONObject("scaled").getDouble("value"),0.000001)
        assertTrue(result.getJSONObject("scaled").isNull("minimum"))
        assertFalse(result.getBoolean("monitorVerdictVerified"))
        val control = root.getJSONObject("mode08")
        assertFalse(control.getBoolean("actuationPerformed"))
        assertEquals(2,control.getJSONObject("supportedTestsByResponder").getJSONArray("7E9").getInt(0))
        assertEquals(0x80,control.getJSONArray("pages").getJSONObject(0)
            .getJSONObject("recordsByResponder").getJSONArray("7E8").getInt(2))
        val info = root.getJSONArray("vehicleInfoReads").getJSONObject(0)
        assertEquals(35,info.getJSONObject("recordsByResponder").getJSONArray("7E8").getJSONArray(0).length())
        assertEquals(1,info.getJSONObject("extendedRecordsByResponder").getJSONArray("7E8").length())
        assertFalse(info.getJSONObject("extendedRecordsByResponder").has("7E9"))
        assertEquals(8,root.getJSONObject("vehicleInfoSupportedTypesByResponder").getJSONArray("7E9").getInt(0))
        assertEquals(2,info.getJSONArray("expectedResponders").length())
        assertEquals("7E9",info.getJSONArray("unresolvedResponders").getString(0))
        assertEquals("7EA",info.getJSONArray("unexpectedResponders").getString(0))
        assertFalse(info.getBoolean("responseComplete"))
        val absent = JSONObject(ObdScanJsonExport.encode(report(emptyList(),emptyMap()),42))
        assertTrue(absent.isNull("mode05"))
        assertTrue(absent.isNull("mode08"))
    }

    @Test fun exportPreservesLegacyMode06WithoutInventingEcuOrUnits() {
        val evidence = com.camarodiag.gen5.data.obd.ObdLegacyMode06Report(
            setOf(1,2),true,emptyList(),listOf(
                com.camarodiag.gen5.data.obd.ObdLegacyMode06Read(1,"46018400100020",
                    listOf(listOf(0x46,1,0x84,0,16,0,32)),true),
                com.camarodiag.gen5.data.obd.ObdLegacyMode06Read(2,null,emptyList(),false)), "PARTIAL")
        val scan = report(emptyList(),emptyMap()).copy(legacyMode06=evidence)
        val root = JSONObject(ObdScanJsonExport.encode(scan,42))
        val mode = root.getJSONObject("legacyMode06")
        assertEquals("ANONYMOUS",mode.getString("responderAttribution"))
        assertTrue(mode.getBoolean("supportComplete"))
        assertFalse(mode.getBoolean("complete"))
        assertEquals(2,mode.getJSONArray("unqueriedTids").getInt(0))
        val record = mode.getJSONArray("reads").getJSONObject(0).getJSONArray("records").getJSONObject(0)
        assertEquals(4,record.getInt("componentId"))
        assertEquals("MINIMUM",record.getString("limitType"))
        assertEquals(16,record.getInt("valueEncoded"))
        assertEquals(32,record.getInt("limitEncoded"))
        assertTrue(record.isNull("scaled"))
        assertFalse(record.getBoolean("monitorVerdictVerified"))
        assertTrue(root.isNull("canMode06"))
    }

    @Test fun exportDistinguishesFinalMonitorDeadlineFromIndividualCompleteRead() {
        val record = com.camarodiag.gen5.data.obd.ObdCanMonitorRecords.Result(1,1,0x24,100,0,200)
        val can = com.camarodiag.gen5.data.obd.ObdCanMode06Report(
            setOf(1),mapOf("7E8" to setOf(1)),true,emptyList(),
            listOf(com.camarodiag.gen5.data.obd.ObdCanMode06Read(1,"460101240064000000C8",
                setOf("7E8"),mapOf("7E8" to listOf(record)),emptyList(),emptySet(),true)),
            "PARTIAL",campaignDeadlineExpired=true)
        val legacy = com.camarodiag.gen5.data.obd.ObdLegacyMode06Report(
            setOf(1),true,emptyList(),listOf(
                com.camarodiag.gen5.data.obd.ObdLegacyMode06Read(1,"46018400100020",
                    listOf(listOf(0x46,1,0x84,0,16,0,32)),true)),
            "PARTIAL",campaignDeadlineExpired=true)
        val original=report(emptyList(),emptyMap())
        for ((key,scan) in listOf(
            "canMode06" to original.copy(canMode06=can),
            "legacyMode06" to original.copy(legacyMode06=legacy))) {
            val mode=JSONObject(ObdScanJsonExport.encode(scan,42)).getJSONObject(key)
            assertTrue(mode.getBoolean("campaignDeadlineExpired"))
            assertTrue(mode.getBoolean("supportComplete"))
            assertFalse(mode.getBoolean("complete"))
            assertTrue(mode.getJSONArray("reads").getJSONObject(0).getBoolean("complete"))
        }
    }

    @Test fun exportRetainsMode08RetryHistoryWithoutActuationEvidence() {
        val raw = "7E8 06 48 00 C0 00 00 00"
        val bytes = listOf(0x48,0,0xC0,0,0,0)
        val mode = com.camarodiag.gen5.data.obd.ObdMode08Inventory(setOf(1,2),true,
            listOf(com.camarodiag.gen5.data.obd.ObdMode08Page(0,"0800",raw,
                listOf(bytes),mapOf("7E8" to bytes),listOf("NO DATA",raw))),
            supportedTestsByResponder=mapOf("7E8" to setOf(1,2)))
        val root = JSONObject(ObdScanJsonExport.encode(report(emptyList(),emptyMap()).copy(mode08=mode),42))
        val exported = root.getJSONObject("mode08")
        assertTrue(exported.getBoolean("complete"))
        assertFalse(exported.getBoolean("actuationPerformed"))
        val page = exported.getJSONArray("pages").getJSONObject(0)
        assertEquals("NO DATA",page.getJSONArray("rawAttempts").getString(0))
        assertEquals(raw,page.getJSONArray("rawAttempts").getString(1))
        assertEquals(raw,page.getString("rawResponse"))
        assertEquals("0800",page.getString("command"))
    }

    @Test fun exportPreservesRetryAttemptsWithoutPromotingAnonymousDtcCoverage() {
        val raw = "7E803410680"
        val pid = ObdMode01Read(6,raw,listOf(ObdMode01Observation("7E8",listOf(128),true,1)),
            listOf("NO DATA",raw))
        val code = com.camarodiag.gen5.data.obd.ObdDtc("P0097","permanent")
        val scan = report(listOf(pid),mapOf("7E8" to setOf(6),"7EB" to emptySet())).copy(
            permanentDtcs=listOf(code),unavailableDtcModes=setOf(10),
            dtcModeReads=listOf(com.camarodiag.gen5.data.obd.ObdDtcModeRead(
                10,"4A010097",emptyMap(),setOf("7E8","7EB"),false,listOf(code))))
        val root = JSONObject(ObdScanJsonExport.encode(scan,42))
        val read = root.getJSONArray("mode01Reads").getJSONObject(0)
        assertEquals(raw,read.getString("rawResponse"))
        assertEquals("NO DATA",read.getJSONArray("rawAttempts").getString(0))
        assertEquals(raw,read.getJSONArray("rawAttempts").getString(1))
        val dtc = root.getJSONArray("dtcModeReads").getJSONObject(0)
        assertFalse(dtc.getBoolean("complete"))
        assertEquals("P0097",dtc.getJSONArray("anonymousRecords").getJSONObject(0).getString("code"))
        assertEquals(2,dtc.getJSONArray("unresolvedResponders").length())
        assertEquals(0,dtc.getJSONObject("recordsByResponder").length())
    }

    @Test fun exportPreservesStructuredCanMode06AndUnverifiedGmCandidates() {
        val result = com.camarodiag.gen5.data.obd.ObdCanMonitorRecords.Result(0x21,0x84,0x05,100,0,200)
        val evidence = com.camarodiag.gen5.data.obd.ObdCanMode06Report(
            setOf(0x21,0x22),mapOf("7E8" to setOf(0x21,0x22),"7E9" to setOf(0x21)),true,
            emptyList(),listOf(
                com.camarodiag.gen5.data.obd.ObdCanMode06Read(0x21,"raw",setOf("7E8","7E9"),
                    mapOf("7E8" to listOf(result)),emptyList(),setOf("7EA"),false,listOf("NO DATA","raw")),
                com.camarodiag.gen5.data.obd.ObdCanMode06Read(0x22,null,setOf("7E8"),
                    emptyMap(),emptyList(),emptySet(),false)), "PARTIAL")
        val scan = report(emptyList(),emptyMap()).copy(canMode06=evidence,monitorTestRaw="PARTIAL")
        val root = JSONObject(ObdScanJsonExport.encode(scan,42))
        val mode = root.getJSONObject("canMode06")
        assertTrue(mode.getBoolean("supportComplete"))
        assertFalse(mode.getBoolean("complete"))
        assertEquals(0x22,mode.getJSONArray("unqueriedMids").getInt(0))
        val read = mode.getJSONArray("reads").getJSONObject(0)
        assertEquals("NO DATA",read.getJSONArray("rawAttempts").getString(0))
        assertEquals("raw",read.getJSONArray("rawAttempts").getString(1))
        assertEquals(0,mode.getJSONArray("reads").getJSONObject(1).getJSONArray("rawAttempts").length())
        assertEquals("7E9",read.getJSONArray("unresolvedResponders").getString(0))
        assertEquals("7EA",read.getJSONArray("unexpectedResponders").getString(0))
        val record = read.getJSONObject("recordsByResponder").getJSONArray("7E8").getJSONObject(0)
        assertEquals(100,record.getInt("valueEncoded"))
        assertFalse(record.getBoolean("monitorVerdictVerified"))
        val gm = record.getJSONObject("gmCandidate")
        assertEquals("catalyst-normalized-ewma",gm.getString("key"))
        assertFalse(gm.getBoolean("applicabilityVerified"))
        assertFalse(mode.getJSONArray("reads").getJSONObject(1).getBoolean("queried"))
        assertTrue(JSONObject(ObdScanJsonExport.encode(report(emptyList(),emptyMap()),42)).isNull("canMode06"))
    }

    @Test fun exportDistinguishesAnonymousZeroFromUnavailableDtcEvidence() {
        val scan = report(emptyList(),emptyMap()).copy(
            dtcModeReads = listOf(
                com.camarodiag.gen5.data.obd.ObdDtcModeRead(3,"43017100000000",
                    emptyMap(),emptySet(),true,listOf(com.camarodiag.gen5.data.obd.ObdDtc("P0171","confirmed"))),
                com.camarodiag.gen5.data.obd.ObdDtcModeRead(7,"47000000000000",
                    emptyMap(),emptySet(),true,emptyList()),
                com.camarodiag.gen5.data.obd.ObdDtcModeRead(10,"NO DATA",
                    emptyMap(),emptySet(),false)))
        val rows = JSONObject(ObdScanJsonExport.encode(scan,42)).getJSONArray("dtcModeReads")
        assertEquals("P0171",rows.getJSONObject(0).getJSONArray("anonymousRecords").getJSONObject(0).getString("code"))
        assertEquals(0,rows.getJSONObject(1).getJSONArray("anonymousRecords").length())
        assertTrue(rows.getJSONObject(2).isNull("anonymousRecords"))
        assertEquals(0,rows.getJSONObject(0).getJSONObject("recordsByResponder").length())
    }

    @Test fun exportRetainsPartialDtcEvidenceWithoutCertifyingMissingResponders() {
        val code = com.camarodiag.gen5.data.obd.ObdDtc("P0300","confirmed")
        val scan = report(emptyList(),emptyMap()).copy(
            confirmedDtcs = listOf(code),
            verifiedDtcModes = setOf(7,10),
            unavailableDtcModes = setOf(3),
            dtcModeReads = listOf(com.camarodiag.gen5.data.obd.ObdDtcModeRead(
                3,"7E8 04 43 01 03 00\n7E9 03 43 02 01",
                mapOf("7E8" to listOf(code),"7EA" to emptyList()),setOf("7E9"),false))
        )
        val root = JSONObject(ObdScanJsonExport.encode(scan,42))
        assertEquals(3,root.getJSONArray("unavailableDtcModes").getInt(0))
        assertEquals(2,root.getJSONArray("verifiedDtcModes").length())
        val evidence = root.getJSONArray("dtcModeReads").getJSONObject(0)
        assertFalse(evidence.getBoolean("complete"))
        assertEquals("7E9",evidence.getJSONArray("unresolvedResponders").getString(0))
        val sources = evidence.getJSONObject("recordsByResponder")
        assertEquals("P0300",sources.getJSONArray("7E8").getJSONObject(0).getString("code"))
        assertEquals(0,sources.getJSONArray("7EA").length())
        assertFalse(sources.has("7E9"))
    }

    @Test fun exportRetainsSourceScopedCycleAndUnverifiedUpperBank() {
        val reads=listOf(
            read(0x01,"7E8 06 41 01 80 07 01 00","7E8",listOf(128,7,1,0)),
            read(0x41,"7E8 06 41 41 00 11 01 01","7E8",listOf(0,17,1,1)),
            read(0x06,"7E8 04 41 06 80 90","7E8",listOf(128,144)),
            read(0x1D,"7E8 03 41 1D 30","7E8",listOf(48))
        )
        val support=mapOf("7E8" to setOf(0x01,0x06,0x1D,0x41))
        val root=JSONObject(ObdScanJsonExport.encode(report(reads,support),42))
        assertEquals("camarodiag-obd-scan-v1",root.getString("schema"))
        assertEquals(42L,root.getLong("exportedAtMillis"))
        assertEquals(4,root.getJSONArray("mode01Reads").length())
        val context=root.getJSONObject("operatingContextsByResponder").getJSONObject("7E8")
        val cycle=context.getJSONObject("drive_cycle")
        assertTrue(cycle.getBoolean("support_verified"))
        assertEquals("0141",cycle.getString("request_hex"))
        assertEquals("misfire",cycle.getJSONArray("monitors").getJSONObject(0).getString("name"))
        val trim=context.getJSONArray("fuel_trims").getJSONObject(0)
        assertTrue(trim.getBoolean("upper_bank_verified"))
        assertEquals(12.5,trim.getJSONArray("signals").getJSONObject(1).getDouble("number"),0.0)

        // Same raw PID 1D cannot authorize an upper bank without same-ECU support.
        val unsupported=JSONObject(ObdScanJsonExport.encode(
            report(reads,mapOf("7E8" to setOf(0x01,0x06,0x41))),42
        )).getJSONObject("operatingContextsByResponder").getJSONObject("7E8")
            .getJSONArray("fuel_trims").getJSONObject(0)
        assertTrue(unsupported.isNull("layout_1d"))
        assertTrue(unsupported.getJSONArray("signals").getJSONObject(1).isNull("number"))
    }

    @Test fun freezeFrameFuelTrimKeepsMode02IdentityAndRequiresSameEcuLayout() {
        val layout=read(0x1D,"7E8 03 41 1D 30","7E8",listOf(48))
        val frozen=ObdFreezeFrameRead(0x06,
            "7E8 05 42 06 00 80 90",listOf(128,144))
        val report=report(listOf(layout),mapOf("7E8" to setOf(0x1D,0x06)),
            freezeSource="7E8",freezeReads=listOf(frozen),freezeSupported=setOf(0x06))
        val json=JSONObject(ObdScanJsonExport.encode(report,42))
        val trim=json.getJSONArray("freezeFrameFuelTrims").getJSONObject(0)
        assertEquals("020600",trim.getString("request_hex"))
        assertEquals(0,trim.getInt("frame"))
        assertTrue(trim.getBoolean("upper_bank_verified"))
        assertEquals(12.5,trim.getJSONArray("signals").getJSONObject(1).getDouble("number"),0.0)

        val unsupported=report.copy(supportedPidsByResponder=mapOf("7E8" to setOf(0x06)))
        val incomplete=JSONObject(ObdScanJsonExport.encode(unsupported,42))
            .getJSONArray("freezeFrameFuelTrims").getJSONObject(0)
        assertTrue(incomplete.getJSONArray("signals").getJSONObject(1).isNull("number"))
        assertTrue(incomplete.isNull("layout_1d"))
        assertEquals(0,report.copy(freezeFrameResponder=null).freezeFrameFuelTrims.size)
        assertEquals(0,report.copy(freezeFrameSupportedPids=emptySet()).freezeFrameFuelTrims.size)

        // A physically pinned USB/J2534 ECU may emit headerless records.
        // Its Mode 01 layout and Mode 02 freeze data must correlate to that
        // selected transport, not be silently discarded or borrowed.
        val physical=report.copy(
            physicalCanResponder="7E8",
            mode01Reads=listOf(read(0x1D,"411D30","7E8",listOf(48))),
            freezeFrameReads=listOf(ObdFreezeFrameRead(0x06,"4206008090",listOf(128,144)))
        )
        val physicalTrim=JSONObject(ObdScanJsonExport.encode(physical,43))
            .getJSONArray("freezeFrameFuelTrims").getJSONObject(0)
        assertTrue(physicalTrim.getBoolean("upper_bank_verified"))
        assertEquals(12.5,physicalTrim.getJSONArray("signals")
            .getJSONObject(1).getDouble("number"),0.0)
    }

    @Test fun unrelatedOrConflictingFreezeResponsesAreNeverAccepted() {
        val layout=read(0x1D,"7E8 03 41 1D 30","7E8",listOf(48))
        val support=mapOf("7E8" to setOf(0x1D,0x06))
        fun scan(raw:String,data:List<Int> = listOf(128,144))=report(listOf(layout),support,
            freezeSource="7E8",freezeReads=listOf(ObdFreezeFrameRead(0x06,raw,data)),
            freezeSupported=setOf(0x06))
        assertTrue(scan("7E9 05 42 06 00 80 90").freezeFrameFuelTrims.isEmpty())
        assertTrue(scan("7E8 05 42 06 00 80 90\r7E8 05 42 06 00 80 90")
            .freezeFrameFuelTrims.isEmpty())
        assertTrue(scan("7E8 05 42 06 00 80 90",listOf(128,145))
            .freezeFrameFuelTrims.isEmpty())
        assertTrue(scan("7E8 05 42 06 01 80 90").freezeFrameFuelTrims.isEmpty())
    }

    @Test fun pinnedPhysicalUsbProviderExportsHeaderlessJ1979Context() {
        val records=listOf(
            read(0x01,"410180070100","7E8",listOf(128,7,1,0)),
            read(0x1D,"411D30","7E8",listOf(48)),
            read(0x41,"414100110101","7E8",listOf(0,17,1,1)),
            read(0x06,"41068090","7E8",listOf(128,144))
        )
        val support=mapOf("7E8" to setOf(0x01,0x1D,0x41,0x06))
        // Functional anonymous responses cannot be assigned a physical ECU;
        // J2534/USB can only when its transport has selected a physical ECU.
        val ordinary=JSONObject(ObdScanJsonExport.encode(report(records,support),42))
        assertEquals(0,ordinary.getJSONObject("operatingContextsByResponder").length())
        val pinned=report(records,support).copy(physicalCanResponder="7E8")
        val json=JSONObject(ObdScanJsonExport.encode(pinned,42))
            .getJSONObject("operatingContextsByResponder").getJSONObject("7E8")
        assertTrue(json.getJSONObject("drive_cycle").getBoolean("support_verified"))
        val trim=json.getJSONArray("fuel_trims").getJSONObject(0)
        assertEquals("0106",trim.getString("request_hex"))
        assertEquals(12.5,trim.getJSONArray("signals").getJSONObject(1).getDouble("number"),0.0)
    }

    @Test fun unaddressedOrUnverifiedEvidenceNeverCreatesAnEcuProjection() {
        val anonymous=ObdMode01Read(0x06,"41 06 80 90",
            listOf(ObdMode01Observation(null,listOf(128,144),true,1)))
        val invalid=read(0x06,"7E9 04 41 06 80 90","7E9",listOf(128,144))
            .copy(observations=listOf(ObdMode01Observation("7E9",listOf(128,144),false,0)))
        val root=JSONObject(ObdScanJsonExport.encode(
            report(listOf(anonymous,invalid),mapOf("7E9" to setOf(0x06))),42
        ))
        assertEquals(0,root.getJSONObject("operatingContextsByResponder").length())
        assertEquals(2,root.getJSONArray("mode01Reads").length())
        assertEquals(1,root.getJSONArray("rawLog").length())
    }
}
