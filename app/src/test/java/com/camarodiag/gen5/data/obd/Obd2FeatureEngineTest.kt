package com.camarodiag.gen5.data.obd

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.fail
import org.junit.Test

class Obd2FeatureEngineTest {

    @Test fun advertisedDpfUsesOneAddressedVinConfirmationWithoutBorrowingOtherEcus() = runBlocking {
        val vin = "1G1FA1RXXR0123456"
        val other = "2G1FA1RXXR0123456"
        suspend fun scan(confirmation:String, advertised:Boolean=true): Pair<ObdScanReport,Int> {
            var headers = true
            var vinReads = 0
            val engine = Obd2FeatureEngine(ObdCommandChannel { command,_ ->
                when(command) {
                    "ATH0" -> { headers=false; "OK" }
                    "ATH1" -> { headers=true; "OK" }
                    "ATS0","ATS1" -> "OK"
                    "ATDPN" -> "A6"
                    "0100" -> "7E8 06 41 00 00 00 00 00"
                    "0902" -> {
                        vinReads++
                        if(vinReads==1) {
                            assertFalse(headers)
                            "490201"+vin.map { "%02X".format(it.code) }.joinToString("")
                        } else {
                            assertTrue(headers)
                            confirmation
                        }
                    }
                    "0800" -> "7E8 06 48 00 " + (if(advertised) "40" else "80") + " 00 00 00"
                    else -> "NO DATA"
                }
            },physicalElmHeaders=true)
            return engine.fullReadOnlyScan() to vinReads
        }
        val (valid,count)=scan(physicalVinFrames(vin,"7E8").joinToString("\n"))
        assertEquals(2,count)
        assertEquals(vin,valid.vin)
        assertEquals(listOf(vin),valid.mode09IdentityEvidence[2]?.recordsByResponder?.get("7E8"))
        assertNotNull(ObdMode08Definition.comparisonSnapshot(valid))
        val (foreign,foreignCount)=scan(physicalVinFrames(vin,"7E9").joinToString("\n"))
        assertEquals(2,foreignCount)
        assertNull(ObdMode08Definition.comparisonSnapshot(foreign))
        val (conflict,conflictCount)=scan(physicalVinFrames(other,"7E8").joinToString("\n"))
        assertEquals(2,conflictCount)
        assertNull(conflict.vin)
        assertNull(ObdMode08Definition.comparisonSnapshot(conflict))
        val (missing,missingCount)=scan("NO DATA")
        assertEquals(2,missingCount)
        assertNull(ObdMode08Definition.comparisonSnapshot(missing))
        val (unsupported,unsupportedCount)=scan("NO DATA",false)
        assertEquals(1,unsupportedCount)
        assertNull(ObdMode08Definition.comparisonSnapshot(unsupported))
    }

    @Test fun canMode08ScanPreservesHeadersAndRejectsUnattributedContinuation() = runBlocking {
        suspend fun scan(continuation: String): ObdMode08Inventory {
            var headers = true
            val inventoryHeaders = mutableListOf<Boolean>()
            val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
                when (command) {
                    "ATH0" -> { headers = false; "OK" }
                    "ATH1" -> { headers = true; "OK" }
                    "ATS0", "ATS1" -> "OK"
                    "ATDPN" -> "A6"
                    "0100" -> "7E8 06 41 00 00 00 00 00"
                    "0800" -> {
                        inventoryHeaders += headers
                        if (headers) "7E8 06 48 00 80 00 00 01\r7E9 06 48 00 40 00 00 00"
                        else "480080000001\r480040000000"
                    }
                    "0820" -> {
                        inventoryHeaders += headers
                        continuation
                    }
                    else -> "NO DATA"
                }
            }, physicalElmHeaders = true)
            val report = engine.fullReadOnlyScan()
            assertEquals(listOf(true, true), inventoryHeaders)
            assertTrue(headers)
            return requireNotNull(report.mode08)
        }
        val valid = scan("7E8 06 48 20 80 00 00 00")
        assertTrue(valid.complete)
        assertEquals(setOf(1, 2, 33), valid.supportedTests)
        for (invalid in listOf("482080000000", "7E9 06 48 20 80 00 00 00")) {
            val partial = scan(invalid)
            assertFalse(partial.complete)
            assertEquals(setOf(1, 2), partial.supportedTests)
            assertEquals(invalid, partial.pages.last().rawResponse)
        }
    }

    private fun mileageVinFrames(responder: String, vin: String): String {
        val payload = listOf(0x49, 2, 1) + vin.map(Char::code)
        val frames = listOf(listOf(0x10, payload.size) + payload.take(6)) +
            payload.drop(6).chunked(7).mapIndexed { index, bytes -> listOf(0x21 + index) + bytes }
        return frames.joinToString("\r") { frame ->
            responder + " " + frame.joinToString(" ") { "%02X".format(java.util.Locale.ROOT,it) }
        }
    }

    @Test fun fuelIdentityAndPidMustBelongToOnePrimaryPhysicalResponder() = runBlocking {
        val vin = "1G1FA1RXXR0123456"
        val primary = mileageVinFrames("7E8", vin)
        val otherPrimary = mileageVinFrames("18DAF110", vin)
        suspend fun identity(raw: String): Obd2FeatureEngine.PrimaryFuelIdentity? =
            Obd2FeatureEngine(ObdCommandChannel { _, _ -> raw }, physicalElmHeaders = true)
                .readPrimaryFuelIdentity()
        assertEquals(Obd2FeatureEngine.PrimaryFuelIdentity(vin, "7E8"), identity(primary))
        assertNull(identity(mileageVinFrames("7E9", vin)))
        assertNull(identity(primary + "\r" + otherPrimary))
        val engine = Obd2FeatureEngine(ObdCommandChannel { _, _ -> error("no exchange") },
            physicalElmHeaders = true)
        val selected = requireNotNull(identity(primary))
        assertEquals(128, engine.verifiedFuelPidByte("7E8 03 41 52 80", 0x52, selected))
        assertEquals(0, engine.verifiedFuelPidByte("7E803415200", 0x52, selected))
        for (invalid in listOf(
            "41 52 80", "7E9 03 41 52 80", "18DAF110 03 41 52 80",
            "7E8 03 41 52 80\r18DAF110 03 41 52 80",
            "7E8 03 41 52 80\r7E8 03 7F 01 22",
            "7E8 03 41 52 80\r7E8 03 41 52 81",
            "7E8 03 41 52 80\rBUFFER FULL"
        )) assertNull(invalid, engine.verifiedFuelPidByte(invalid, 0x52, selected))
    }

    @Test fun odometerRequiresSamePhysicalResponderAcrossVinSupportAndData() = runBlocking {
        val vin = "1G1FA1RXXR0123456"
        suspend fun acquire(before: String, after: String, advertisedBy: String,
            a6: String): Obd2FeatureEngine.StandardOdometerObservation {
            var vinReads = 0
            val requests = mutableListOf<String>()
            val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
                requests += command
                when (command) {
                    "0902" -> if (++vinReads == 1) before else after
                    "0100", "0120", "0140", "0160", "0180" ->
                        "$advertisedBy 06 41 ${command.takeLast(2)} 00 00 00 01"
                    "01A0" -> "$advertisedBy 06 41 A0 04 00 00 00"
                    "01A6" -> a6
                    else -> error("Unexpected command $command")
                }
            }, physicalElmHeaders = true)
            val observation = engine.readStandardOdometerObservation()
            assertEquals(listOf("0902","0100","0120","0140","0160","0180","01A0","01A6","0902"),requests)
            assertEquals(a6, observation.a6)
            return observation
        }
        val ecmVin = mileageVinFrames("7E8",vin)
        val tcmVin = mileageVinFrames("7E9",vin)
        val ecmData = "7E8 06 41 A6 00 12 D6 87"
        val tcmData = "7E9 06 41 A6 00 01 00 00"
        val valid = acquire(ecmVin,ecmVin,"7E8",ecmData + "\r" + tcmData)
        assertEquals(vin,valid.verifiedVin)
        assertEquals(123456.7,requireNotNull(valid.a6Km),0.01)
        assertEquals(setOf("7E8"),valid.a6Responders)
        assertEquals(Obd2FeatureEngine.OdometerEvidenceStatus.VERIFIED,valid.a6Status)
        assertEquals(setOf("7E8"),valid.advertisedA6Responders)

        for (invalid in listOf(
            acquire(ecmVin,ecmVin,"7E9",tcmData),
            acquire(ecmVin,ecmVin,"7E9",ecmData),
            acquire(ecmVin,tcmVin,"7E8",ecmData),
            acquire(ecmVin,ecmVin,"7E8","41 A6 00 12 D6 87"),
            acquire(ecmVin,ecmVin,"7E8",ecmData + "\r7E8 06 41 A6 00 01 00 00"),
            acquire(ecmVin,ecmVin,"7E8",ecmData + "\r7E8 03 7F 01 22"),
            acquire(ecmVin,ecmVin,"7E8",ecmData + "\r7E8 03 41 0D 00"),
            acquire(ecmVin,ecmVin,"7E8",ecmData + "\r7E8 10 0A 41 A6 00 12 D6 87"),
            acquire(ecmVin,ecmVin,"7E8",ecmData + "\rCAN ERROR"),
            acquire(ecmVin,ecmVin,"7E8",ecmData + "\rBUFFER FULL"),
            acquire(ecmVin,ecmVin,"7E8",ecmData + "\r7E9 03 7F 01 22")
        )) {
            assertNull(invalid.a6Km)
            assertTrue(invalid.a6Responders.isEmpty())
        }
    }

    @Test
    fun odometerDoesNotPublishConsensusWhenAnAdvertisedCorroboratedEcuIsMissing() = runBlocking {
        val vin = "1G1FA1RXXR0123456"
        val bothVins = mileageVinFrames("7E8", vin) + "\r" + mileageVinFrames("7E9", vin)
        suspend fun acquire(a6: String): Obd2FeatureEngine.StandardOdometerObservation {
            val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
                when (command) {
                    "0902" -> bothVins
                    "0100", "0120", "0140", "0160", "0180" ->
                        listOf("7E8", "7E9").joinToString("\r") {
                            "$it 06 41 ${command.takeLast(2)} 00 00 00 01"
                        }
                    "01A0" -> "7E8 06 41 A0 04 00 00 00\r7E9 06 41 A0 04 00 00 00"
                    "01A6" -> a6
                    else -> error("Unexpected command $command")
                }
            }, physicalElmHeaders = true)
            return engine.readStandardOdometerObservation()
        }
        val ecm = "7E8 06 41 A6 00 12 D6 87"
        val tcm = "7E9 06 41 A6 00 12 D6 87"
        val partial = acquire(ecm)
        assertEquals(vin, partial.verifiedVin)
        assertEquals(ecm, partial.a6)
        assertNull(partial.a6Km)
        assertTrue(partial.a6Responders.isEmpty())
        val complete = acquire(ecm + "\r" + tcm)
        assertEquals(123456.7, requireNotNull(complete.a6Km), 0.01)
        assertEquals(setOf("7E8", "7E9"), complete.a6Responders)
        assertNull(acquire(ecm + "\r7E9 06 41 A6 00 12 D6 88").a6Km)
    }

    @Test
    fun pidDiscoveryRejectsLatePageAfterDiagnosticScopeChange() = runBlocking {
        var current = true
        val requests = mutableListOf<String>()
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            requests += command
            current = false
            "7E8 06 41 00 80 00 00 01"
        })
        try {
            engine.discoverSupportedPids { check(current) }
            fail("Stale support page accepted")
        } catch (_: IllegalStateException) {
            assertEquals(listOf("0100"), requests)
        }
    }

    @Test
    fun duplicatedPid1dCannotAuthorizeASecondFuelTrimBank() = runBlocking {
        val engine=Obd2FeatureEngine(ObdCommandChannel { command,_ ->
            when(command) {
                "011D" -> "7E8 03 41 1D 30\r7E8 03 41 1D 30"
                "0106" -> "7E8 04 41 06 80 90"
                else -> "NO DATA"
            }
        })
        val values=engine.readLiveData(setOf(0x1D,0x06),
            mapOf("7E8" to setOf(0x1D,0x06)))
        val trims=values.filter { it.pid==0x06 }
        assertEquals(1,trims.size)
        assertEquals("short-term-fuel-trim-bank-1",trims.single().name)
        assertEquals("0.0",trims.single().value)
    }

    @Test
    fun secondaryOxygenFuelTrimsStayScopedToTheirOwnEcuLayout() = runBlocking {
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            when(command) {
                // 7E8 advertises upper bank 3 for bank 1, not upper bank 4
                // for bank 2. A different ECU's bitmap cannot change that.
                "011D" -> "7E8 03 41 1D 30\r7E9 03 41 1D C0"
                "0155" -> "7E8 04 41 55 80 90"
                "0157" -> "7E8 04 41 57 80 90"
                else -> "NO DATA"
            }
        })
        val values = engine.readLiveData(
            setOf(0x1D, 0x55, 0x57),
            mapOf("7E8" to setOf(0x1D, 0x55, 0x57), "7E9" to setOf(0x1D))
        )
        val first = values.filter { it.pid == 0x55 }
        assertEquals(listOf("short-term-secondary-o2-fuel-trim-bank-1",
            "short-term-secondary-o2-fuel-trim-bank-3"), first.map { it.name })
        assertEquals(listOf("0.0", "12.5"), first.map { it.value })
        assertTrue(first.all { it.responder == "7E8" })
        val second = values.filter { it.pid == 0x57 }
        assertEquals(listOf("short-term-secondary-o2-fuel-trim-bank-2"),
            second.map { it.name })
        assertEquals("0.0", second.single().value)
        assertTrue(values.none { it.name.endsWith("-bank-4") })
    }

    @Test
    fun disabledCycleMonitorIsNotReportedAsComplete() = runBlocking {
        val engine=Obd2FeatureEngine(ObdCommandChannel { command,_ ->
            when(command) {
                "0101" -> "7E8 06 41 01 80 01 01 00"
                "0141" -> "7E8 06 41 41 00 00 01 00"
                else -> "NO DATA"
            }
        })
        val values=engine.readLiveData(setOf(0x01,0x41),
            mapOf("7E8" to setOf(0x01,0x41)))
        val monitor=values.single { it.pid==0x41&&it.name=="misfire" }
        assertEquals("NOT_ENABLED",monitor.value)
        assertEquals("7E8",monitor.responder)
    }

    @Test
    fun machEPartialCalibrationKeepsOnlyCompletePhysicalResponders() = runBlocking {
        val physical = """
            7EE1023490402504847
            7EA10134904014C4A39
            7EF10234904024D4848
            7EC10134904014E4A39
            7EE2153392D30424139
            7EF2153312D39333330
            7EA21382D3134463437
            7EC21382D3134433139
            7EA22372D48430000
            7EE220000000000003F
            7EC22372D41500000
            7EF220000000000003F
            7EF233F3F3F3F3F3F3F
            7EE233F3F3F3F3F3F3F
            7EF243F3F3F3F3F3F3F
            7EE243F3F3F3F3F3F3F
        """.trimIndent()
        var reads = 0
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            when (command) {
                "0904" -> if (++reads == 1) "013\n0:4904014C4A39" else physical
                else -> "OK"
            }
        }, physicalElmHeaders = true)
        assertEquals(listOf("LJ98-14F477-HC", "NJ98-14C197-AP"), engine.readCalibrationIds())
        assertEquals(2, reads)
        val evidence = engine.mode09IdentityEvidenceSnapshot().getValue(4)
        assertEquals(mapOf("7EA" to listOf("LJ98-14F477-HC"), "7EC" to listOf("NJ98-14C197-AP")),
            evidence.recordsByResponder)
        assertEquals(setOf("7EE", "7EF"), evidence.unresolvedResponders)
        assertTrue(engine.rawExchangeLog().any {
            it.contains("partial physical calibration response") &&
                it.contains("7EE") && it.contains("7EF")
        })
    }

    @Test
    fun interleavedPhysicalEcuNamesAndCvnsRetainActualResponders() = runBlocking {
        // Minimal replay of real multi-responder wire shapes. No vehicle VIN,
        // personal identifier or captured timestamps are included.
        val names = """
            7EC1017490A01424543
            7EE1017490A01485043
            7EA1017490A01424343
            7EF1017490A01544352
            7EE214D2D4879627269
            7EC214D2D422B456E65
            7EF2144315F4D43424B
            7EA214D2D422B436861
            7EE226450744374726C
            7EA2272676572437472
            7EC227267794374726C
            7EA236C0000
            7EF2233583034000000
            7EC23000000
            7EE23000000
            7EF23000000
        """.trimIndent()
        val cvns = """
            7EA07490601B6FB74D0
            7EE100B4906027B167A
            7EF100B49060240B7BB
            7EC074906015F570718
            7EE21F800000000
            7EF219700000000
        """.trimIndent()
        val calls = mutableMapOf<String,Int>()
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            when (command) {
                "090A", "0906" -> {
                    val count = calls.getOrDefault(command, 0) + 1
                    calls[command] = count
                    if (count == 1) "NO DATA" else if (command == "090A") names else cvns
                }
                else -> "OK"
            }
        }, physicalElmHeaders = true)
        assertEquals(3, engine.readEcuName().size)
        assertEquals(6, engine.readCalibrationVerificationNumbers().size)
        val evidence = engine.mode09IdentityEvidenceSnapshot()
        assertEquals(mapOf(
            "7EA" to listOf("BCCM-B+ChargerCtrl"),
            "7EC" to listOf("BECM-B+EnergyCtrl"),
            "7EE" to listOf("HPCM-HybridPtCtrl")
        ), evidence.getValue(10).recordsByResponder)
        assertEquals(mapOf(
            "7EA" to listOf("B6FB74D0"), "7EC" to listOf("5F570718"),
            "7EE" to listOf("7B167AF8", "00000000"),
            "7EF" to listOf("40B7BB97", "00000000")
        ), evidence.getValue(6).recordsByResponder)
        assertEquals(setOf("7EF"),evidence.getValue(10).unresolvedResponders)
        assertEquals(mapOf("7EF" to listOf("TCRD1_MCBK3X04")),evidence.getValue(10).nonstandardEcuNamesByResponder)
        assertTrue(evidence.getValue(10).physicalAttributionIncomplete)
        assertTrue(evidence.getValue(6).unresolvedResponders.isEmpty())
        assertTrue(evidence.values.all { it.headerlessValues.isEmpty() })

        // Missing final ECU-name frame invalidates only that address.
        var reads = 0
        val partial = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            if (command == "090A") {
                if (++reads == 1) "NO DATA"
                else names.lineSequence().filterNot { it == "7EE23000000" }.joinToString("\n")
            } else "OK"
        }, physicalElmHeaders = true)
        assertEquals(2, partial.readEcuName().size)
        val missing = partial.mode09IdentityEvidenceSnapshot().getValue(10)
        assertEquals(setOf("7EE","7EF"), missing.unresolvedResponders)
        assertEquals(mapOf("7EF" to listOf("TCRD1_MCBK3X04")),missing.nonstandardEcuNamesByResponder)
        assertFalse(missing.recordsByResponder.containsKey("7EE"))
        assertEquals(listOf("BCCM-B+ChargerCtrl"), missing.recordsByResponder["7EA"])
    }

    @Test
    fun fullScanRetriesTruncatedExtendedInfoWithoutSplicingAttempts() = runBlocking {
        // Synthetic Mode 09 type 08, 16 two-byte counters, 35-byte PDU.
        val frames = listOf("7E81023490810000100","7E82101000100010001","7E82200010001000100","7E82301000100010001","7E82400010001000100","7E82501")
        for (complete in listOf(false,true)) {
            var reads = 0
            val engine = Obd2FeatureEngine(ObdCommandChannel { command,_ ->
                when(command) {
                    "0100" -> "7E806410000000000"
                    "0900" -> "7E806490001000000"
                    "0908" -> if (++reads == 1) frames.dropLast(1).joinToString("\n")
                        else if(complete) frames.joinToString("\n") else frames.last()
                    "ATDPN" -> "6"
                    "ATH0", "ATH1", "ATS0", "ATS1" -> "OK"
                    else -> "NO DATA"
                }
            },physicalElmHeaders=true)
            val report = engine.fullReadOnlyScan()
            val info = report.vehicleInfoReads.single { it.infoType==8 }
            assertEquals(2,reads)
            val first = frames.dropLast(1).joinToString("\n")
            val second = if (complete) frames.joinToString("\n") else frames.last()
            assertEquals(listOf(first,second),info.rawAttempts)
            assertEquals(if(complete) second else first,info.rawResponse)
            assertEquals(complete,info.responseComplete)
            assertEquals(if(complete) 1 else 0,info.extendedRecords.size)
            assertEquals(if(complete) emptySet<String>() else setOf("7E8"),info.unresolvedResponders)
        }
    }

    @Test
    fun fullScanDoesNotRetryExtendedInfoRefusalOrPendingEvenWithIncompletePeer() = runBlocking {
        for(nrc in listOf(0x11,0x12,0x13,0x22,0x31,0x33,0x78)){
            for(addressed in listOf(true,false)){
                val negative=if(addressed)"7E8 7F09%02X".format(nrc)
                    else "7E8 03 7F 09 %02X".format(nrc)
                val partial="$negative\n7EB1023490810000100"
                var reads=0
                val engine=Obd2FeatureEngine(ObdCommandChannel { q,_ ->
                    when(q){
                        "0100" -> "7E806410000000000\n7EB06410000000000"
                        "0900" -> "7E806490001000000\n7EB06490001000000"
                        "0908" -> { reads++;partial }
                        "ATDPN" -> "6"
                        "ATH0","ATH1","ATS0","ATS1" -> "OK"
                        else -> "NO DATA"
                    }
                },physicalElmHeaders=true)
                val result=engine.fullReadOnlyScan().vehicleInfoReads.single { it.infoType==8 }
                assertEquals(1,reads)
                assertEquals(listOf(partial),result.rawAttempts)
                assertEquals(partial,result.rawResponse)
                assertEquals(false,result.responseComplete)
                assertEquals(setOf("7E8","7EB"),result.unresolvedResponders)
                assertTrue(result.extendedRecords.isEmpty())
            }
        }
    }

    @Test
    fun fullScanRejectsChangedExtendedIdentifiersAcrossIndependentRetries() = runBlocking {
        fun frames(source:String,type:Int,value:String): List<String> {
            val pdu = listOf(0x49,type,1)+value.map(Char::code)
            require(pdu.size==20)
            val rows = listOf(listOf(0x10,pdu.size)+pdu.take(6))+
                pdu.drop(6).chunked(7).mapIndexed { i, part -> listOf(0x21+i)+part }
            return rows.map { frame -> source+" "+frame.joinToString(" ") { "%02X".format(it) } }
        }
        for(type in listOf(13,15))for(changed in listOf(false,true)){
            val first = frames("7E8",type,"SERIAL-0000000001")
            val other = frames("7EB",type,"SERIAL-0000000002")
            val second = if(changed)frames("7E8",type,"SERIAL-0000000003") else first
            val partial=(first+other.dropLast(1)).joinToString("\n")
            val retry=(second+other).joinToString("\n")
            val bitmap=if(type==13)"00080000" else "00020000"
            val command="09%02X".format(type)
            var reads=0
            val engine=Obd2FeatureEngine(ObdCommandChannel { q,_ ->
                when(q){
                    "0100" -> "7E806410000000000\n7EB06410000000000"
                    "0900" -> "7E8064900$bitmap\n7EB064900$bitmap"
                    command -> if(++reads==1) partial else retry
                    "ATDPN" -> "6"
                    "ATH0","ATH1","ATS0","ATS1" -> "OK"
                    else -> "NO DATA"
                }
            },physicalElmHeaders=true)
            val result=engine.fullReadOnlyScan().vehicleInfoReads.single { it.infoType==type }
            assertEquals(2,reads)
            assertEquals(listOf(partial,retry),result.rawAttempts)
            assertEquals(!changed,result.responseComplete)
            assertEquals(if(changed)setOf("7E8","7EB") else emptySet<String>(),result.unresolvedResponders)
            assertEquals(if(changed)0 else 2,result.extendedRecords.size)
            assertEquals(if(changed)partial else retry,result.rawResponse)
        }
    }

    @Test
    fun fullScanPreservesConflictingExtendedRecordsWithoutRetryingThemAway() = runBlocking {
        fun frames(source:String, words:List<Int>): List<String> {
            val pdu = listOf(0x49,8,words.size)+words.flatMap { listOf(it shr 8,it and 255) }
            val rows = listOf(listOf(0x10,pdu.size)+pdu.take(6))+
                pdu.drop(6).chunked(7).mapIndexed { i, part -> listOf(0x21+i)+part }
            return rows.map { frame -> source+" "+frame.joinToString(" ") { "%02X".format(it) } }
        }
        val a = List(16){it}
        val b = List(16){it+1}
        val peer = List(16){it+2}
        val first = frames("7E8",a)
        val second = frames("7E8",b)
        val good = frames("7EB",peer)
        for (conflicting in listOf(false,true)) {
            val raw = (first+(if(conflicting) second else first)+good).joinToString("\n")
            var reads = 0
            val engine = Obd2FeatureEngine(ObdCommandChannel { command,_ ->
                when(command) {
                    "0100" -> "7E806410000000000\n7EB06410000000000"
                    "0900" -> "7E806490001000000\n7EB06490001000000"
                    "0908" -> { ++reads; raw }
                    "ATDPN" -> "6"
                    "ATH0", "ATH1", "ATS0", "ATS1" -> "OK"
                    else -> "NO DATA"
                }
            },physicalElmHeaders=true)
            val read = engine.fullReadOnlyScan().vehicleInfoReads.single { it.infoType==8 }
            assertEquals(1,reads)
            assertEquals(listOf(raw),read.rawAttempts)
            assertEquals(!conflicting,read.responseComplete)
            assertEquals(if(conflicting) setOf("7E8") else emptySet<String>(),read.unresolvedResponders)
            assertEquals(if(conflicting) 1 else 2,read.extendedRecords.size)
            assertEquals(if(conflicting) 2 else 1,read.recordsByResponder.getValue("7E8").size)
            assertEquals(peer[0],read.extendedRecords.last().generalDenominator)
        }
    }

    @Test
    fun fullScanVinRequiresCoverageOfEveryAdvertisedAddressedResponder() = runBlocking {
        val vin = "1G1FA1RXXR0123456"
        val anonymous = "490201" + vin.map { "%02X".format(it.code) }.joinToString("")
        val engineFrames = physicalVinFrames(vin,"7E8")
        val pumpFrames = physicalVinFrames(vin,"7EB")
        for (physical in listOf(
            (engineFrames + pumpFrames).joinToString("\n"),
            (engineFrames.dropLast(1) + pumpFrames).joinToString("\n"),
            pumpFrames.joinToString("\n"),
            "NO DATA"
        )) {
            var reads = 0
            val engine = Obd2FeatureEngine(ObdCommandChannel { command,_ ->
                when(command) {
                    "0100" -> "7E806410000000000\n7EB06410000000000"
                    "0900" -> "7E806490040000000\n7EB06490040000000"
                    "0902" -> if(++reads==1) anonymous else physical
                    "ATDPN" -> "6"
                    "ATH0", "ATH1", "ATS0", "ATS1" -> "OK"
                    else -> "NO DATA"
                }
            },physicalElmHeaders=true)
            val report = engine.fullReadOnlyScan()
            val evidence = report.mode09IdentityEvidence.getValue(2)
            assertEquals(2,reads)
            assertEquals(listOf(anonymous,physical),evidence.rawAttempts)
            assertEquals(listOf(vin),evidence.headerlessValues)
            val complete = physical == (engineFrames + pumpFrames).joinToString("\n")
            assertEquals(if(complete) vin else null,report.vin)
            assertEquals(if(complete) emptySet<String>() else if(physical=="NO DATA")
                setOf("7E8","7EB") else setOf("7E8"),evidence.unresolvedResponders)
            assertEquals(!complete,evidence.physicalAttributionIncomplete)
            if(physical!="NO DATA")assertEquals(listOf(vin),evidence.recordsByResponder["7EB"])
            if(!complete)assertFalse(evidence.recordsByResponder.containsKey("7E8"))
        }
    }

    @Test
    fun fullScanDoesNotRetryAnonymousIdentityRefusalOrPending() = runBlocking {
        for (negative in listOf("7F0922", "0906\n7F 09 31", "7F0933>", "7F0978", "0906\n7F 09 78>")) {
            var reads = 0
            val engine = Obd2FeatureEngine(ObdCommandChannel { command,_ ->
                when(command) {
                    "0100" -> "7E806410080000000"
                    "0101" -> "7E80641010027E524"
                    "0900" -> "7E806490004000000"
                    "0906" -> { reads++; negative }
                    "ATDPN" -> "6"
                    "ATH0", "ATH1", "ATS0", "ATS1" -> "OK"
                    else -> "NO DATA"
                }
            },physicalElmHeaders=true)
            val field = engine.fullReadOnlyScan().mode09IdentityEvidence.getValue(6)
            assertEquals(1,reads)
            assertEquals(listOf(negative),field.rawAttempts)
            assertEquals(negative,field.headerlessResponse)
            assertTrue(field.headerlessValues.isEmpty())
            assertEquals(setOf("7E8"),field.unresolvedResponders)
            assertTrue(field.physicalAttributionIncomplete)
        }
    }

    @Test
    fun fullScanDoesNotRetryMode09AdapterFailure() = runBlocking {
        for (error in listOf("CAN ERROR","BUS ERROR","BUFFER FULL","NO DATA\n7F0922")) {
            val requests = mutableListOf<String>()
            val engine = Obd2FeatureEngine(ObdCommandChannel { command,_ ->
                requests += command
                when(command) {
                    "0100" -> "7E806410080000000"
                    "0101" -> "7E80641010027E524"
                    "0900" -> "7E806490005000000" // CVN and IPT
                    "0906","0908" -> error
                    "ATDPN" -> "6"
                    "ATH0","ATH1","ATS0","ATS1" -> "OK"
                    else -> "NO DATA"
                }
            },physicalElmHeaders=true)
            val report = engine.fullReadOnlyScan()
            assertEquals(1,requests.count { it=="0906" })
            assertEquals(1,requests.count { it=="0908" })
            assertEquals(listOf(error),report.mode09IdentityEvidence.getValue(6).rawAttempts)
            assertEquals(listOf(error),report.vehicleInfoReads.single { it.infoType==8 }.rawAttempts)
            assertTrue(report.calibrationVerificationNumbers.isEmpty())
            assertEquals(false,report.vehicleInfoReads.single { it.infoType==8 }.responseComplete)
        }
    }

    @Test
    fun fullScanPreservesIdentityRefusalOrPendingWithoutRetry() = runBlocking {
        for (negative in listOf("7E8 7F 09 22", "7E8 03 7F 09 31", "7E8 4 03 7F 09 33", "7E8 03 7F 09 78")) {
            val physical = "$negative\n7EB0749060101020304"
            var reads = 0
            val engine = Obd2FeatureEngine(ObdCommandChannel { command,_ ->
                when(command) {
                    "0100" -> "7E806410080000000\n7EB06410080000000"
                    "0101" -> "7E80641010027E524\n7EB06410100040000"
                    "0900" -> "7E806490004000000\n7EB06490004000000"
                    "0906" -> if (++reads == 1) "NO DATA" else physical
                    "ATDPN" -> "6"
                    "ATH0", "ATH1", "ATS0", "ATS1" -> "OK"
                    else -> "NO DATA"
                }
            },physicalElmHeaders=true)
            val field = engine.fullReadOnlyScan().mode09IdentityEvidence.getValue(6)
            assertEquals(2,reads)
            assertEquals(listOf("NO DATA",physical),field.rawAttempts)
            assertEquals(physical,field.physicalResponse)
            assertEquals(mapOf("7EB" to listOf("01020304")),field.recordsByResponder)
            assertEquals(setOf("7E8"),field.unresolvedResponders)
            assertTrue(field.physicalAttributionIncomplete)
        }
    }

    @Test
    fun fullScanRetriesTruncatedIdentityWithoutCombiningFragmentsAcrossAttempts() = runBlocking {
        val partial = "7E8100B490602112233\n7EB0749060101020304"
        val recovered = partial + "\n7E8214455667788"
        for (retry in listOf(recovered, "7E8214455667788", recovered.replace("01020304","05060708"))) {
            var cvnReads = 0
            val engine = Obd2FeatureEngine(ObdCommandChannel { command,_ ->
                when(command) {
                    "0100" -> "7E806410080000000\n7EB06410080000000"
                    "0101" -> "7E80641010027E524\n7EB06410100040000"
                    "0900" -> "7E806490004000000\n7EB06490004000000"
                    "0906" -> when(++cvnReads){1 -> "NO DATA"; 2 -> partial; else -> retry}
                    "ATDPN" -> "6"
                    "ATH0", "ATH1", "ATS0", "ATS1" -> "OK"
                    else -> "NO DATA"
                }
            },physicalElmHeaders=true)
            val report = engine.fullReadOnlyScan()
            val field = report.mode09IdentityEvidence.getValue(6)
            assertEquals(3,cvnReads)
            assertEquals(listOf("NO DATA",partial,retry),field.rawAttempts)
            assertEquals(if(retry==recovered) recovered else partial,field.physicalResponse)
            when(retry){
                recovered -> {
                    assertEquals(mapOf("7E8" to listOf("11223344","55667788"),
                        "7EB" to listOf("01020304")),field.recordsByResponder)
                    assertFalse(field.physicalAttributionIncomplete)
                }
                "7E8214455667788" -> {
                    assertEquals(mapOf("7EB" to listOf("01020304")),field.recordsByResponder)
                    assertEquals(setOf("7E8"),field.unresolvedResponders)
                }
                else -> {
                    assertTrue(field.recordsByResponder.isEmpty())
                    assertEquals(setOf("7E8","7EB"),field.unresolvedResponders)
                }
            }
        }
    }

    @Test
    fun failedVinExchangeRetainsAdvertisedSourcesAsUnresolved() = runBlocking {
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            when (command) {
                "0100" -> "7E806410080000000\n7EB06410080000000"
                "0900" -> "7E806490040000000\n7EB06490040000000"
                "0902" -> throw IllegalStateException("synthetic VIN exchange failure")
                "ATH0", "ATH1", "ATS0", "ATS1" -> "OK"
                else -> "NO DATA"
            }
        }, physicalElmHeaders = true)
        val report = engine.readEcuIdentification()
        assertNull(report.vin)
        val evidence = report.mode09IdentityEvidence.getValue(2)
        assertEquals(setOf("7E8","7EB"), evidence.unresolvedResponders)
        assertTrue(evidence.recordsByResponder.isEmpty())
        assertTrue(evidence.physicalAttributionIncomplete)
    }

    @Test
    fun failedOptionalIdentityRecoveryRetainsOnlyCurrentCompleteResponderEvidence() = runBlocking {
        val partial = "7E8100B490602112233\n7EB0749060101020304"
        var reads = 0
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            when (command) {
                "0100" -> "7E806410080000000\n7EB06410080000000"
                "0900" -> "7E806490004000000\n7EB06490004000000"
                "0906" -> when (++reads) {
                    1 -> "NO DATA"
                    2 -> partial
                    else -> throw IllegalStateException("synthetic transport failure")
                }
                "ATH0", "ATH1", "ATS0", "ATS1" -> "OK"
                else -> "NO DATA"
            }
        }, physicalElmHeaders = true)
        val identity = engine.readEcuIdentification()
        assertEquals(3, reads)
        assertEquals(listOf("01020304"), identity.calibrationVerificationNumbers)
        val evidence = identity.mode09IdentityEvidence.getValue(6)
        assertEquals(mapOf("7EB" to listOf("01020304")), evidence.recordsByResponder)
        assertEquals(setOf("7E8"), evidence.unresolvedResponders)
        assertEquals(listOf("NO DATA", partial), evidence.rawAttempts)
        assertEquals(partial, evidence.physicalResponse)
        assertTrue(evidence.physicalAttributionIncomplete)
        assertTrue(engine.rawExchangeLog().any { it.contains("0906 -> [EXCHANGE_FAILED:IllegalStateException]") })
    }

    @Test
    fun successfulHeaderlessIdentityDoesNotBecomeAResponderGuess() = runBlocking {
        var reads = 0
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            if (command == "0906") {
                if (++reads == 1) "49060101020304"
                else "7EA0749060101020304"
            } else "OK"
        }, physicalElmHeaders = true)
        assertEquals(listOf("01020304"), engine.readCalibrationVerificationNumbers())
        val field = engine.mode09IdentityEvidenceSnapshot().getValue(6)
        assertEquals(listOf("01020304"), field.headerlessValues)
        assertEquals(mapOf("7EA" to listOf("01020304")), field.recordsByResponder)
        assertTrue(field.unattributedValues.isEmpty())
        assertEquals(2, reads)
    }

    @Test
    fun unmatchedAnonymousMode09ValuesSurvivePartialPhysicalAttribution() = runBlocking {
        var reads = 0
        val anonymous = "49060101020304\n49060111223344"
        val physical = "7EA0749060101020304\n7EC100B490602112233"
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            if (command == "0906") {
                if (++reads == 1) anonymous else physical
            } else "OK"
        }, physicalElmHeaders = true)
        assertEquals(listOf("01020304", "11223344"), engine.readCalibrationVerificationNumbers())
        val field = engine.mode09IdentityEvidenceSnapshot().getValue(6)
        assertEquals(mapOf("7EA" to listOf("01020304")), field.recordsByResponder)
        assertEquals(setOf("7EC"), field.unresolvedResponders)
        assertEquals(listOf("11223344"), field.unattributedValues)
        assertEquals(anonymous, field.headerlessResponse)
        assertEquals(physical, field.physicalResponse)
    }

    @Test
    fun explicitOneNibbleDlcCannotMasqueradeAsSingleFramePci() = runBlocking {
        val raw = "7EA 7 49 06 01 01 02 03 04\n7EC 8 07 49 06 01 11 22 33 44"
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            if (command == "0906") raw else "OK"
        }, physicalElmHeaders = true)
        assertEquals(listOf("11223344"), engine.readCalibrationVerificationNumbers())
        val field = engine.mode09IdentityEvidenceSnapshot().getValue(6)
        assertEquals(setOf("7EA"), field.unresolvedResponders)
        assertEquals(mapOf("7EC" to listOf("11223344")), field.recordsByResponder)
        assertTrue(field.physicalAttributionIncomplete)
    }

    @Test
    fun unclassifiedPhysicalLineNeverProducesCompleteAttribution() = runBlocking {
        val raw = "7EA0749060101020304\nBUFFER FULL"
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            if (command == "0906") raw else "OK"
        }, physicalElmHeaders = true)
        assertTrue(engine.readCalibrationVerificationNumbers().isEmpty())
        val field = engine.mode09IdentityEvidenceSnapshot().getValue(6)
        assertTrue(field.physicalAttributionIncomplete)
        assertEquals(raw, field.physicalResponse)
    }

    @Test
    fun failedFreshIdentityReadDoesNotRetainPreviousField() = runBlocking {
        var shouldFail = false
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            if (command == "0906") {
                if (shouldFail) throw IllegalStateException("transport unavailable")
                "49060101020304"
            } else "OK"
        })
        assertEquals(listOf("01020304"), engine.readCalibrationVerificationNumbers())
        shouldFail = true
        try {
            engine.readCalibrationVerificationNumbers()
            fail("Expected the transport failure to propagate")
        } catch (_: IllegalStateException) {
            assertFalse(engine.mode09IdentityEvidenceSnapshot().containsKey(6))
        }
    }

    @Test
    fun realOdometerAndEvEncodingLimitsRemainRawEvidence() = runBlocking {
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            when (command) {
                "0105" -> "7EF034105FF\n7EC03410500\n7E803410537"
                "0107" -> "7E803410700"
                "01A6" -> "7E80641A6000BF7D8"
                else -> "NO DATA"
            }
        })
        val readings = engine.readLiveData(setOf(5, 7, 0xA6))
        assertEquals("78434.40", readings.single { it.pid == 0xA6 }.value)
        assertTrue(readings.single { it.pid == 7 }.fuelTrimAtEncodingLimit)
        assertTrue(readings.single { it.pid == 5 && it.responder == "7EF" }.temperatureAtEncodingLimit)
        assertTrue(readings.single { it.pid == 5 && it.responder == "7EC" }.temperatureAtEncodingLimit)
        assertFalse(readings.single { it.pid == 5 && it.responder == "7E8" }.temperatureAtEncodingLimit)
    }

    @Test
    fun pid01ExposesMilAndCountWithoutCombiningResponders() = runBlocking {
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            if (command == "0101") "7E806410182278000\n7EC06410100040000" else "NO DATA"
        })
        val values = engine.readLiveData(setOf(1))
        assertEquals("ON", values.single { it.responder == "7E8" && it.name == "MIL" }.value)
        assertEquals("2", values.single { it.responder == "7E8" && it.name == "DTC count" }.value)
        assertEquals("OFF", values.single { it.responder == "7EC" && it.name == "MIL" }.value)
        assertEquals("0", values.single { it.responder == "7EC" && it.name == "DTC count" }.value)
    }


    @Test
    fun readinessRejectsMixedAdapterFailuresAndConflictingAddressedStates() = runBlocking {
        suspend fun read(raw: String): String? =
            Obd2FeatureEngine(ObdCommandChannel { _, _ -> raw }).readReadiness()
        val on = "7E8 06 41 01 82 27 80 00"
        val off = "7E8 06 41 01 00 04 00 00"
        assertNull(read(on + "\rCAN ERROR"))
        assertNull(read(on + "\r" + off))
        assertEquals(1, read(on + "\r" + on)?.lines()?.size)
        val validOther = read(on + "\r" + off + "\r7E9 06 41 01 00 04 00 00")
        assertTrue(requireNotNull(validOther).startsWith("CAN 7E9: MIL=OFF"))
        assertFalse(validOther.orEmpty().contains("7E8"))
        assertEquals(2, read("410182278000\r410100040000")?.lines()?.size)
    }

    @Test
    fun standaloneFunctionalDtcReadUsesKnownRespondersAndRetainsAnonymousCodes() = runBlocking {
        val commands = mutableListOf<String>()
        val snapshot = Obd2FeatureEngine(ObdCommandChannel { command,_ ->
            commands += command
            when(command) {
                "ATDPN" -> "A6"
                "03" -> "7E8024300\n7EB024300"
                "07" -> "7EB024700"
                "0A" -> "00A\n0:4A0400970113\n4A00\n1:11C22228"
                else -> error("Unexpected command $command")
            }
        },physicalElmHeaders=true).readFunctionalDtcSnapshot(setOf("7E8","7EB"))
        assertEquals(listOf("ATDPN","03","07","0A"),commands)
        assertEquals(setOf(7,10),snapshot.unavailableModes)
        assertEquals(setOf("P0097","P0113","P11C2","P2228"),snapshot.permanent?.map { it.code }?.toSet())
        assertEquals(setOf("7E8"),snapshot.reads.single { it.mode==7 }.unresolvedResponders)
        assertTrue(snapshot.reads.single { it.mode==10 }.recordsByResponder.isEmpty())
    }

    @Test
    fun functionalDtcReadDoesNotCertifyZeroWhenKnownResponderIsMissing() = runBlocking {
        for (complete in listOf(false,true)) {
            val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
                when(command) {
                    "0100" -> "7E806410080000000\n7EB06410080000000"
                    "0101" -> "7E80641010027E524\n7EB06410100040000"
                    "03" -> "7E8024300\n7EB024300"
                    "07" -> "7E8024700\n7EB024700"
                    "0A" -> if (complete) "7EB024A00\n7E8100A4A0400970113\n7E82111C22228" else "7EB024A00"
                    "ATDPN" -> "6"
                    "ATH0", "ATH1", "ATS0", "ATS1" -> "OK"
                    else -> "NO DATA"
                }
            }, physicalElmHeaders = true)
            val report = engine.fullReadOnlyScan()
            val row = report.dtcModeReads.single { it.mode == 10 }
            assertEquals(complete,row.complete)
            assertEquals(if(complete) emptySet<String>() else setOf("7E8"),row.unresolvedResponders)
            assertEquals(complete,10 in report.verifiedDtcModes)
            assertEquals(!complete,10 in report.unavailableDtcModes)
            assertEquals(emptyList<ObdDtc>(),row.recordsByResponder["7EB"])
            if(complete) assertEquals(setOf("P0097","P0113","P11C2","P2228"),
                report.permanentDtcs.map { it.code }.toSet())
        }
    }

    @Test fun fullScanRetriesAdvertisedContinuationOnlyOnExplicitNoData() = runBlocking {
        for (first in listOf("NO DATA", "CAN ERROR", "7E8037F0131")) {
            var continuationReads = 0
            val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
                when (command) {
                    "0100" -> "7E806410080000001"
                    "0120" -> if (++continuationReads == 1) first else "7E806412080000000"
                    "0101" -> "7E80641010027E524"
                    "0121" -> "7E80441210000"
                    "ATDPN" -> "6"
                    "ATH0", "ATH1", "ATS0", "ATS1" -> "OK"
                    else -> "NO DATA"
                }
            }, physicalElmHeaders = true)
            val report = engine.fullReadOnlyScan()
            assertEquals(if (first == "NO DATA") 2 else 1, continuationReads)
            assertEquals(first == "NO DATA", 0x21 in report.supportedPids)
            assertEquals(first == "NO DATA", report.firstUnresolvedPid == null)
        }
    }

    @Test
    fun successfulPidInventoryRecoversRespondersMissingFromInitialProbe() = runBlocking {
        var probes = 0
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            when(command) {
                "0100" -> if (++probes == 1) "NO DATA" else
                    "7E806410080000000\n7EB06410080000000"
                "0101" -> "7E80641010027E524\n7EB06410100040000"
                "ATDPN" -> "6"
                "ATH0", "ATH1", "ATS0", "ATS1" -> "OK"
                else -> "NO DATA"
            }
        }, physicalElmHeaders = true)
        val report = engine.fullReadOnlyScan()
        assertEquals(listOf("7E8", "7EB"),report.respondingEcuAddresses)
        assertEquals(mapOf("7E8" to setOf(1),"7EB" to setOf(1)),report.supportedPidsByResponder)
        assertTrue(report.ecuNames.isEmpty()) // address alone is not OEM identity
    }

    @Test
    fun fullScanRetriesMode06NoDataWithinSameInventoryAndPreservesBothAttempts() = runBlocking {
        val calls = mutableMapOf<String,Int>()
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            val count = calls.getOrDefault(command,0)+1
            calls[command]=count
            when(command) {
                "0100" -> "7E806410000000000"
                "0600" -> if(count==1) "NO DATA" else "7E8064600E0000000"
                "0601" -> if(count==1) "NO DATA" else "7E8100A460101240064\n7E821000000C8"
                "0602" -> "CAN ERROR"
                "0603" -> "7E8037F0611"
                "ATDPN" -> "6"
                "ATH0", "ATH1", "ATS0", "ATS1" -> "OK"
                else -> "NO DATA"
            }
        },physicalElmHeaders=true)
        val mode = requireNotNull(engine.fullReadOnlyScan().canMode06)
        assertTrue(mode.supportComplete)
        assertFalse(mode.complete)
        assertEquals(setOf(1,2,3),mode.supportedMids)
        assertEquals(listOf("NO DATA","7E8064600E0000000"),mode.pages.single().rawAttempts)
        assertEquals(2,mode.reads.single { it.mid==1 }.rawAttempts.size)
        assertTrue(mode.reads.single { it.mid==1 }.complete)
        assertEquals(1,calls["0602"])
        assertEquals(1,calls["0603"])
        assertFalse("0604" in calls)
    }

    @Test fun fullScanRetriesSingleSourceIncompleteMode06WithoutSplicingFrames() = runBlocking {
        val partial = "7E810134635B0240000"
        val complete = partial + "\n7E8210000003235B124\n7E822000000000064"
        for (retry in listOf(complete, complete.replace("7E8", "7EB"),
            "7E8210000003235B124\n7E822000000000064", "7E8037F0631")) {
            var reads = 0
            val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
                when (command) {
                    "0100" -> "7E806410000000000"
                    "0600" -> "7E806460000000001"
                    "0620" -> "7E806462000000800"
                    "0635" -> if (++reads == 1) partial else retry
                    "ATDPN" -> "6"
                    "ATH0", "ATH1", "ATS0", "ATS1" -> "OK"
                    else -> "NO DATA"
                }
            }, physicalElmHeaders = true)
            val mode = requireNotNull(engine.fullReadOnlyScan().canMode06)
            val record = mode.reads.single { it.mid == 0x35 }
            assertEquals(2, reads)
            assertEquals(listOf(partial, retry), record.rawAttempts)
            assertEquals(if (retry == complete) complete else partial, record.rawResponse)
            assertEquals(retry == complete, record.complete)
        }
    }

    @Test
    fun fullScanRetriesOnlyExplicitNoDataForAdvertisedCanPids() = runBlocking {
        val calls = mutableMapOf<String,Int>()
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            val count = calls.getOrDefault(command,0)+1
            calls[command]=count
            when(command) {
                "0100" -> "7E806410086600000"
                "0101" -> "7E80641010027E524"
                "0106" -> if(count==1) "NO DATA" else "7E803410680"
                "0107" -> "CAN ERROR"
                "010A" -> "7F0111"
                "010B" -> if(count==1) "NO DATA" else "7E803410B18"
                "ATDPN" -> "6"
                "ATH0", "ATH1", "ATS0", "ATS1" -> "OK"
                else -> "NO DATA"
            }
        },physicalElmHeaders=true)
        val report = engine.fullReadOnlyScan()
        for (pid in listOf(6,11)) {
            val read = report.mode01Reads.single { it.pid==pid }
            assertEquals(2,read.rawAttempts.size)
            assertEquals("NO DATA",read.rawAttempts.first())
            assertEquals(read.rawResponse,read.rawAttempts.last())
            assertTrue(read.observations.single().eligibleForDecode)
        }
        assertEquals(1,calls["0107"])
        assertEquals(1,calls["010A"])
        assertFalse("0108" in calls)
    }

    @Test
    fun scanReusesValidatedReadinessFromTheSameAcquisition() = runBlocking {
        var reads = 0
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            when(command) {
                "0100" -> "7E806410080000000\n7EB06410080000000"
                "ATDPN" -> "6"
                "0101" -> if (++reads == 1) "7EB06410100040000\n7E80641010027E524" else "NO DATA"
                "ATH0", "ATH1", "ATS0", "ATS1" -> "OK"
                else -> "NO DATA"
            }
        }, physicalElmHeaders = true)
        val report = engine.fullReadOnlyScan()
        assertEquals(1, reads)
        assertTrue(report.readiness.orEmpty().contains("CAN 7E8: MIL=OFF; DTC_COUNT=0"))
        assertTrue(report.readiness.orEmpty().contains("CAN 7EB: MIL=OFF; DTC_COUNT=0"))
        assertEquals(2, report.mode01Reads.single { it.pid == 1 }.observations.count { it.eligibleForDecode })
    }

    @Test
    fun physicalReadinessUsesPinnedEcuForAssembledPayloadAndRejectsForeignHeaders() = runBlocking {
        suspend fun scan(raw: String): ObdScanReport =
            Obd2FeatureEngine(ObdCommandChannel { command, _ ->
                when (command) {
                    "0100" -> "410000000000"
                    "0101" -> raw
                    else -> "NO DATA"
                }
            }).fullPhysicalCanScan("7E9", emptyMap()) { _, _ -> null }
        val valid = scan("410182278000")
        assertTrue(requireNotNull(valid.readiness).startsWith("CAN 7E9: MIL=ON; DTC_COUNT=2"))
        val foreign = scan("7E8 06 41 01 82 27 80 00")
        assertNull(foreign.readiness)
        assertTrue(foreign.rawLog.any { it.contains("7E8 06 41 01 82 27 80 00") })
    }

    @Test
    fun physicalMode06DoesNotAuthorizeForeignSupportOrMeasurements() = runBlocking {
        suspend fun scan(bitmap:String, continuation:String, value:String): Pair<ObdScanReport,List<String>> {
            val commands=mutableListOf<String>()
            val engine=Obd2FeatureEngine(ObdCommandChannel { command,_ ->
                commands+=command
                when(command) {
                    "0100" -> "410000000000"
                    "0600" -> bitmap
                    "0620" -> continuation
                    "0601" -> value
                    else -> "NO DATA"
                }
            })
            return engine.fullPhysicalCanScan("7E9",emptyMap()){_,_->null} to commands
        }
        val foreign = scan("7E8 06 46 00 80 00 00 00","NO DATA","460101240064000000C8")
        assertNull(foreign.first.monitorTestRaw)
        assertFalse("0601" in foreign.second)
        val partial=scan("460080000001","7E8 06 46 20 80 00 00 00","460101240064000000C8")
        assertTrue(partial.first.monitorTestRaw.orEmpty().contains("RAW=0064"))
        assertTrue(partial.first.monitorTestRaw.orEmpty().endsWith("PARTIAL"))
        assertFalse("0621" in partial.second)
        val wrongValue=scan("460080000000","NO DATA",
            "7E8 10 0A 46 01 01 24 00 64\n7E8 21 00 00 00 C8")
        assertEquals("MID=01: N/A\nPARTIAL",wrongValue.first.monitorTestRaw)
        assertTrue(wrongValue.first.rawLog.any { it.contains("7E8 10 0A") })
        val valid=scan("460080000000","NO DATA","460101240064000000C8")
        assertTrue(valid.first.monitorTestRaw.orEmpty().contains("RAW=0064"))
        assertFalse(valid.first.monitorTestRaw.orEmpty().contains("PARTIAL"))
    }

    @Test
    fun physicalScanNeverIssuesElmOrFunctionalDiscoveryCommands() = runBlocking {
        val commands = mutableListOf<String>()
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            commands += command
            when(command) {
                "0100" -> "410000100000"
                "010C" -> "410C1AF8"
                "03" -> "43010300"
                "07" -> "4700"
                "0A" -> "4A00"
                "020200" -> "4202000000"
                "0600" -> "7F0611"
                else -> "NO DATA"
            }
        })
        val decodedModes = mutableListOf<Int>()
        val report = engine.fullPhysicalCanScan("7E8", mapOf("PROTOCOL" to "J2534 / ISO 15765-4")) { mode, raw ->
            decodedModes += mode
            when(mode) {
                3 -> { assertEquals("43010300",raw); listOf(ObdDtc("P0300","confirmed")) }
                7 -> { assertEquals("4700",raw); emptyList() }
                else -> { assertEquals("4A00",raw); emptyList() }
            }
        }
        assertEquals(listOf(3,7,10),decodedModes)
        assertEquals("7E8",report.physicalCanResponder)
        assertEquals(listOf("7E8"),report.respondingEcuAddresses)
        assertEquals("P0300",report.confirmedDtcs.single().code)
        assertEquals("1726.00",report.liveData.single { it.pid == 0x0C }.value)
        assertNull(report.monitorTestRaw)
        assertTrue(commands.none { it.startsWith("AT") || it == "04" })
        assertEquals(1,commands.count { it == "0100" })
        assertTrue(report.rawLog.any { it.contains("0600 -> 7F0611") })
    }

    @Test
    fun doesNotQueryMode01PidThatTheEcuDidNotAdvertise() = runBlocking {
        val commands = mutableListOf<String>()
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            commands += command
            "NO DATA"
        })

        assertEquals(null, engine.readMode01PidIfSupported(0xA6, setOf(0x0C)))
        assertTrue(commands.isEmpty())
    }

    @Test
    fun readsMode01PidOnlyAfterSupportBitmapConfirmsIt() = runBlocking {
        val commands = mutableListOf<String>()
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            commands += command
            if (command == "01A6") "41A6000012D687" else "NO DATA"
        })

        val response = engine.readMode01PidIfSupported(0xA6, setOf(0xA6))

        assertEquals("41A6000012D687", response)
        assertEquals(listOf("01A6"), commands)
    }

    @Test
    fun fullScanUsesOnlyReadOnlyServicesAndAdapterSetupCommands() = runBlocking {
        val commands = mutableListOf<String>()
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            commands += command
            when (command) {
                "ATDPN" -> "6"
                "0100", "0101" -> if (command == "0101") "NO DATA" else "4100000000"
                else -> "NO DATA"
            }
        })

        val report = engine.fullReadOnlyScan()

        assertTrue(report.supportedPids.isEmpty())
        assertTrue(commands.containsAll(listOf("ATI", "AT@1", "03", "07", "0A", "0902", "0904", "0906", "090A", "0600")))
        assertTrue(commands.none { it == "ATZ" || it.startsWith("ATSP") || it.startsWith("ATTP") })
        assertEquals(setOf(3, 7, 10), report.unavailableDtcModes)
        assertTrue(commands.none { command ->
            command == "04" || command.startsWith("2E") || command.startsWith("31") ||
                command.startsWith("34") || command.startsWith("36") || command.startsWith("11")
        })
    }

    @Test
    fun fullScanKeepsPartialDtcEvidenceAndExistingProtocol() = runBlocking {
        val commands = mutableListOf<String>()
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            commands += command
            when (command) {
                "ATDP" -> "ISO 15765-4 CAN (29 bit ID, 250 kbaud)"
                "0100" -> "410000000000"
                "03" -> "NO DATA"
                "07" -> "47010100"
                "0A" -> "4A00"
                else -> "NO DATA"
            }
        })
        val report = engine.fullReadOnlyScan()
        assertEquals(setOf(3), report.unavailableDtcModes)
        assertEquals(listOf(ObdDtc("P0100", "pending")), report.pendingDtcs)
        assertTrue(report.confirmedDtcs.isEmpty())
        assertTrue(report.adapterInfo.getValue("PROTOCOL").contains("29 bit"))
        assertTrue(commands.none { it == "ATZ" || it.startsWith("ATSP") })
    }

    @Test
    fun physicalScanKeepsOtherModesWhenConfirmedIsExplicitlyUnavailable() = runBlocking {
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            when (command) {
                "0100" -> "410000000000"
                "07" -> "47010100"
                "0A" -> "4A00"
                else -> "NO DATA"
            }
        })
        val report = engine.fullPhysicalCanScan("7E8", emptyMap()) { mode, pdu ->
            when (mode) {
                7 -> {
                    assertEquals("47010100",pdu)
                    listOf(ObdDtc("P0100", "pending"))
                }
                10 -> {
                    assertEquals("4A00",pdu)
                    emptyList()
                }
                else -> error("Unavailable response must not reach the decoder")
            }
        }
        assertEquals(setOf(3), report.unavailableDtcModes)
        assertEquals(setOf(7,10), report.verifiedDtcModes)
        assertEquals(true, report.pidInventoryComplete)
        assertEquals("P0100", report.pendingDtcs.single().code)
    }

    @Test
    fun decodesFreezeFrameDtcAndKeepsOnlyTheFrameNumberOutOfSensorData() = runBlocking {
        val commands = mutableListOf<String>()
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            commands += command
            when (command) {
                "020200" -> "4202000171"
                "020000" -> "42000008100000"
                "020500" -> "4205007F"
                "020C00" -> "420C001AF8"
                else -> "NO DATA"
            }
        })

        val triggerDtc = engine.readFreezeFrameDtc()
        val supported = engine.discoverFreezeFrameSupportedPids()
        val values = engine.readFreezeFrame(supported)

        assertEquals("P0171", triggerDtc?.code)
        assertEquals("freeze-frame", triggerDtc?.status)
        assertEquals(setOf(0x05, 0x0C), supported)
        assertEquals(listOf(0x7F), values[0x05])
        assertEquals(listOf(0x1A, 0xF8), values[0x0C])
        assertEquals(setOf(0x05, 0x0C), values.keys)
        assertEquals(listOf("020200", "020000", "020500", "020C00"), commands)
    }

    @Test
    fun discoversMode02PidsWithoutCountingBitmapContinuationMarkers() = runBlocking {
        val commands = mutableListOf<String>()
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            commands += command
            when (command) {
                "020000" -> "42000000000001"
                "022000" -> "42200000000001"
                "024000" -> "42400080000000"
                else -> "NO DATA"
            }
        })

        assertEquals(setOf(0x41), engine.discoverFreezeFrameSupportedPids())
        assertEquals(listOf("020000", "022000", "024000"), commands)
    }

    @Test
    fun fullScanPreservesUnknownAdvertisedFreezeFrameAndPartialDiscovery() = runBlocking {
        val commands = mutableListOf<String>()
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            commands += command
            when (command) {
                "0100" -> "410000000000"
                "020200" -> "4202000171"
                "020000" -> "42000008000001"
                "022000" -> "42200000000001"
                "024000" -> "42400080000001"
                "026000" -> "NO DATA"
                "020500" -> "4205007F"
                "024100" -> "42410001020304"
                else -> "NO DATA"
            }
        })
        val report = engine.fullReadOnlyScan()
        assertEquals(setOf(5, 0x41), report.freezeFrameSupportedPids)
        assertEquals(false, report.freezeFrameSupportComplete)
        assertTrue("024100" in commands)
        assertEquals(listOf(0x7F), report.freezeFrame[5])
        assertEquals("42410001020304", report.freezeFrameReads.single { it.pid == 0x41 }.rawResponse)
        assertTrue("020C00" !in commands)
        Unit
    }

    @Test
    fun freezeFrameTriggerDistinguishesAbsenceFromUnverifiedOrConflictingReplies() = runBlocking {
        suspend fun scan(trigger:String):Pair<ObdScanReport,List<String>> {
            val commands=mutableListOf<String>()
            val engine=Obd2FeatureEngine(ObdCommandChannel { command,_ ->
                commands+=command
                when(command) {
                    "0100"->"410000000000"
                    "020200"->trigger
                    "020000"->"7E8 07 42 00 00 08 00 00 00"
                    "020500"->"7E8 04 42 05 00 7F"
                    else->"NO DATA"
                }
            })
            return engine.fullReadOnlyScan() to commands
        }
        val cases=listOf(
            "4202000000" to ObdFreezeTriggerStatus.ABSENT,
            "NO DATA" to ObdFreezeTriggerStatus.UNVERIFIED,
            "7F0211" to ObdFreezeTriggerStatus.UNVERIFIED,
            "4202010171" to ObdFreezeTriggerStatus.UNVERIFIED,
            "42020001" to ObdFreezeTriggerStatus.UNVERIFIED,
            "7E8 05 42 02 00 01 71\rCAN ERROR" to ObdFreezeTriggerStatus.UNVERIFIED,
            "7E8 05 42 02 00 01 71\r7E8 05 42 02 00 01 72" to ObdFreezeTriggerStatus.CONFLICTING,
            "7E8 05 42 02 00 00 00\r4202000171" to ObdFreezeTriggerStatus.ABSENT
        )
        for((raw,expected) in cases) {
            val (report,commands)=scan(raw)
            assertEquals(expected,report.freezeFrameTriggerEvidence?.status)
            assertEquals(raw,report.freezeFrameTriggerEvidence?.rawResponse)
            assertNull(report.freezeFrameDtc)
            assertTrue(report.freezeFrameSupportReads.isEmpty())
            assertEquals(listOf("020200"),commands.filter { it.startsWith("02") })
        }
        val (report,commands)=scan("7E8 05 42 02 00 01 71")
        assertEquals(ObdFreezeTriggerStatus.PRESENT,report.freezeFrameTriggerEvidence?.status)
        assertEquals("7E8",report.freezeFrameTriggerEvidence?.selectedResponder)
        assertEquals("P0171",report.freezeFrameDtc?.code)
        assertEquals(listOf(0x08,0,0,0),report.freezeFrameSupportReads.single().verifiedBytes)
        assertEquals(listOf(0x7F),report.freezeFrame[5])
        assertEquals(listOf("020200","020000","020500"),commands.filter { it.startsWith("02") })
    }

    @Test
    fun physicalMode02EvidenceKeepsNegotiatedResponderForAssembledPayloads() = runBlocking {
        val engine=Obd2FeatureEngine(ObdCommandChannel { command,_ ->
            when(command) {
                "0100"->"410000000000"
                "020200"->"4202000171"
                "020000"->"42000008000000"
                "020500"->"4205007F"
                else->"NO DATA"
            }
        })
        val report=engine.fullPhysicalCanScan("7E9",emptyMap()){_,_->null}
        assertEquals("7E9",report.freezeFrameResponder)
        val evidence=requireNotNull(report.freezeFrameTriggerEvidence)
        assertEquals(ObdFreezeTriggerStatus.PRESENT,evidence.status)
        assertEquals("7E9",evidence.selectedResponder)
        assertEquals("7E9",evidence.observations.single().responder)
        assertEquals("4202000171",evidence.rawResponse)
    }

    @Test
    fun physicalMode02RejectsForeignTriggerAndForeignMeasurement() = runBlocking {
        suspend fun scan(trigger: String, bitmap: String, value: String): ObdScanReport {
            val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
                when (command) {
                    "0100" -> "410000000000"
                    "020200" -> trigger
                    "020000" -> bitmap
                    "020500" -> value
                    else -> "NO DATA"
                }
            })
            return engine.fullPhysicalCanScan("7E9", emptyMap()) { _, _ -> null }
        }
        val foreign = scan("7E8 05 42 02 00 01 71", "42000008000000", "4205007F")
        assertEquals(ObdFreezeTriggerStatus.UNVERIFIED, foreign.freezeFrameTriggerEvidence?.status)
        assertNull(foreign.freezeFrameTriggerEvidence?.selectedResponder)
        assertNull(foreign.freezeFrameDtc)
        assertTrue(foreign.freezeFrameSupportReads.isEmpty())

        val foreignBitmap = scan("4202000171", "7E8 07 42 00 00 08 00 00 00", "4205007F")
        assertEquals(false, foreignBitmap.freezeFrameSupportComplete)
        assertNull(foreignBitmap.freezeFrameSupportReads.single().verifiedBytes)

        val foreignValue = scan("7E9 05 42 02 00 01 71", "42000008000000",
            "7E8 04 42 05 00 7F")
        assertEquals("7E9", foreignValue.freezeFrameResponder)
        assertEquals(true, foreignValue.freezeFrameSupportComplete)
        assertTrue(foreignValue.freezeFrame.isEmpty())
        assertNull(foreignValue.freezeFrameReads.single().verifiedBytes)
    }

    @Test
    fun physicalMode02RejectsInvalidEnvelopeEvenBesideValidPositive() = runBlocking {
        suspend fun scan(trigger: String, bitmap: String = "42000008000000",
            value: String = "4205007F"): ObdScanReport {
            val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
                when (command) {
                    "0100" -> "410000000000"
                    "020200" -> trigger
                    "020000" -> bitmap
                    "020500" -> value
                    else -> "NO DATA"
                }
            })
            return engine.fullPhysicalCanScan("7E9", emptyMap()) { _, _ -> null }
        }
        val own = "7E9 05 42 02 00 01 71"
        for (invalid in listOf(
            "$own\n7E8 03 7F 02 11",
            "$own\n7E8 04 42 05 00 7F",
            "$own\n7E8 05 42 02 00 01",
            "$own\n4202000171",
            "4202000171\n7F0211",
            "7E9 7 06 05 42 02 00 01 71",
            "4202000000\n4202010171"
        )) {
            val report = scan(invalid)
            assertEquals(ObdFreezeTriggerStatus.UNVERIFIED, report.freezeFrameTriggerEvidence?.status)
            assertEquals(invalid, report.freezeFrameTriggerEvidence?.rawResponse)
            assertNull(report.freezeFrameDtc)
            assertTrue(report.freezeFrameSupportReads.isEmpty())
        }
        val badBitmap = scan(own, "7E9 07 42 00 00 08 00 00 00\n7E8 03 7F 02 11")
        assertEquals(false, badBitmap.freezeFrameSupportComplete)
        assertTrue(badBitmap.freezeFrameSupportedPids.isEmpty())
        val badValue = scan(own, value = "4205007F\n4205017E")
        assertEquals(true, badValue.freezeFrameSupportComplete)
        assertTrue(badValue.freezeFrame.isEmpty())
        assertNull(badValue.freezeFrameReads.single().verifiedBytes)
        val valid = scan(own, "7E9 07 42 00 00 08 00 00 00", "7E9 04 42 05 00 7F")
        assertEquals("P0171", valid.freezeFrameDtc?.code)
        assertEquals(listOf(0x7F), valid.freezeFrame[5])
        val duplicate = scan("4202000171\n4202000171")
        assertEquals("P0171", duplicate.freezeFrameDtc?.code)
    }

    @Test
    fun functionalElmMode02RequiresAttributionAndNeverSwitchesFreezeFrameSource() = runBlocking {
        suspend fun scan(trigger: String, bitmap: String = "7E8 07 42 00 00 08 00 00 00",
            value: String = "7E8 04 42 05 00 7F"): ObdScanReport {
            val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
                when (command) {
                    "ATH0", "ATH1", "ATS0", "ATS1" -> "OK"
                    "ATDPN" -> "A6"
                    "0100" -> "7E8 06 41 00 00 00 00 00"
                    "020200" -> trigger
                    "020000" -> bitmap
                    "020500" -> value
                    else -> "NO DATA"
                }
            }, physicalElmHeaders = true)
            return engine.fullReadOnlyScan()
        }
        val own = "7E8 05 42 02 00 01 71"
        val negative = "7E9 03 7F 02 11"
        val valid = scan("$own\n$negative")
        assertEquals("P0171", valid.freezeFrameDtc?.code)
        assertEquals("7E8", valid.freezeFrameResponder)
        assertEquals(listOf(0x7F), valid.freezeFrame[5])
        for (invalid in listOf("4202000171", "$own\n4202000171",
            "7E8 05 42 02 00 00 00\n$negative")) {
            assertEquals(ObdFreezeTriggerStatus.UNVERIFIED, scan(invalid).freezeFrameTriggerEvidence?.status)
        }
        val absent = scan("020200\n7E8 05 42 02 00 00 00")
        assertEquals(ObdFreezeTriggerStatus.ABSENT, absent.freezeFrameTriggerEvidence?.status)
        assertTrue(scan(own, bitmap = "42000008000000").freezeFrameSupportedPids.isEmpty())
        assertTrue(scan(own, value = "7E9 04 42 05 00 7F").freezeFrame.isEmpty())
        assertTrue(scan(own, value = "7E8 04 42 05 00 7F\n7E8 03 7F 02 11").freezeFrame.isEmpty())
    }

    @Test
    fun mode02RejectsContinuationBeyondTerminalSupportPage() = runBlocking {
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            when (command) {
                "0100" -> "410000000000"
                "020200" -> "4202000171"
                "02E000" -> "42E00080000001"
                in listOf("020000", "022000", "024000", "026000", "028000", "02A000", "02C000") ->
                    "42" + command.substring(2) + "00000001"
                else -> "NO DATA"
            }
        })
        val report = engine.fullReadOnlyScan()
        assertEquals(false, report.freezeFrameSupportComplete)
        assertEquals(8, report.freezeFrameSupportReads.size)
        assertEquals(0xE0, report.freezeFrameSupportReads.last().pid)
        assertNull(report.freezeFrameSupportReads.last().verifiedBytes)
        assertTrue(report.freezeFrameSupportedPids.isEmpty())
    }

    @Test
    fun physicalMode01InventoryRejectsForeignPagesAndDoesNotAuthorizeTheirPids() = runBlocking {
        suspend fun scan(bitmap: String, value: String): Pair<ObdScanReport, List<String>> {
            val commands = mutableListOf<String>()
            val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
                commands += command
                when (command) {
                    "0100" -> bitmap
                    "0105" -> value
                    else -> "NO DATA"
                }
            })
            return engine.fullPhysicalCanScan("7E9", emptyMap()) { _, _ -> null } to commands
        }
        val (foreign, commands) = scan("7E8 06 41 00 08 00 00 00", "41057F")
        assertTrue(foreign.supportedPids.isEmpty())
        assertEquals(1, foreign.firstUnresolvedPid)
        assertTrue("0105" !in commands)

        val (valid, _) = scan("410008000000", "41057F")
        assertEquals(setOf(5), valid.supportedPidsByResponder["7E9"])
        assertEquals(true, valid.pidInventoryComplete)
        assertTrue(valid.liveData.any { it.pid == 5 && it.responder == "7E9" })

        val (mixed, _) = scan("410008000000", "7E9 03 41 05 7F\n7E8 03 41 05 7E")
        assertTrue(mixed.liveData.none { it.pid == 5 })
        assertTrue(mixed.mode01Reads.single { it.pid == 5 }.observations.none { it.eligibleForDecode })
    }

    @Test
    fun mode01PhysicalEnvelopeRejectsHiddenForeignOrWrongPidRecords() = runBlocking {
        suspend fun scan(bitmap: String, value: String): ObdScanReport =
            Obd2FeatureEngine(ObdCommandChannel { command, _ ->
                when (command) {
                    "0100" -> bitmap
                    "0105" -> value
                    "0101" -> "410100040000"
                    else -> "NO DATA"
                }
            }).fullPhysicalCanScan("7E9", emptyMap()) { _, _ -> null }
        val own = "7E9 06 41 00 08 00 00 00"
        for (invalid in listOf(
            "$own\n7E8 03 7F 01 11",
            "$own\n7E9 03 41 05 7F",
            "$own\n410008000000",
            "410008000000\n41057F"
        )) {
            val report = scan(invalid, "41057F")
            assertEquals(1, report.firstUnresolvedPid)
            assertTrue(report.supportedPids.isEmpty())
        }
        val badValue = scan(own, "7E9 03 41 05 7F\n7E8 03 7F 01 11")
        assertTrue(badValue.liveData.isEmpty())
        val valid = scan(own, "41057F")
        assertTrue(valid.liveData.any { it.pid == 5 && it.responder == "7E9" })
    }

    @Test
    fun mode01FunctionalBitmapKeepsValidSourceButMarksMalformedPeerIncomplete() = runBlocking {
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            when (command) {
                "0100" -> "7E8 06 41 00 08 00 00 00\n7E9 06 41 00 00"
                "0105" -> "7E8 03 41 05 7F\n7E9 03 41 05 80"
                else -> "NO DATA"
            }
        })
        val discovery = engine.discoverPidAvailability()
        assertEquals(setOf(5), discovery.supported)
        assertEquals(1, discovery.firstUnresolvedPid)
        assertTrue(discovery.attributionIncomplete)
        assertEquals(mapOf("7E8" to setOf(5)), discovery.byResponder)
        val values = engine.readLiveData(discovery.supported, discovery.byResponder)
        assertTrue(values.isNotEmpty())
        assertTrue(values.all { it.responder == "7E8" })
    }

    @Test
    fun mode01RepeatedBitmapCannotCertifyAnAddressedResponder() = runBlocking {
        val commands = mutableListOf<String>()
        val duplicate = "7E8 06 41 00 08 00 00 01"
        val engine = Obd2FeatureEngine(ObdCommandChannel { command,_ ->
            commands += command
            when (command) {
                "0100" -> "$duplicate\n$duplicate\n7E9 06 41 00 00 10 00 01"
                "0120" -> "7E9 06 41 20 80 00 00 00"
                else -> "NO DATA"
            }
        })
        val result = engine.discoverPidAvailability()
        assertEquals(setOf(12,33),result.supported)
        assertEquals(mapOf("7E9" to setOf(12,33)),result.byResponder)
        assertEquals(1,result.firstUnresolvedPid)
        assertTrue(result.attributionIncomplete)
        assertEquals(listOf("0100","0120"),commands)

        for (raw in listOf("$duplicate\n$duplicate","410008000001\n410008000001")) {
            val physicalCommands = mutableListOf<String>()
            val physical = Obd2FeatureEngine(ObdCommandChannel { command,_ ->
                physicalCommands += command
                if (command == "0100") raw else "NO DATA"
            }).fullPhysicalCanScan("7E8",emptyMap()) { _,_ -> null }
            assertTrue(physical.supportedPids.isEmpty())
            assertEquals(1,physical.firstUnresolvedPid)
            assertFalse("0120" in physicalCommands || "0105" in physicalCommands)
        }
    }

    @Test
    fun mode01TerminalInvalidPeerCannotDisappearFromInventory() = runBlocking {
        val engine = Obd2FeatureEngine(ObdCommandChannel { command,_ ->
            when (command) {
                "01E0" -> "7E8 06 41 E0 80 00 00 01\n7E9 06 41 E0 40 00 00 00"
                in listOf("0100","0120","0140","0160","0180","01A0","01C0") -> {
                    val payload = "41"+command.drop(2)+"00000001"
                    "7E8 06 $payload\n7E9 06 $payload"
                }
                else -> "NO DATA"
            }
        })
        val result = engine.discoverPidAvailability()
        assertEquals(setOf(0xE2),result.supported)
        assertEquals(emptySet<Int>(),result.byResponder["7E8"])
        assertEquals(setOf(0xE2),result.byResponder["7E9"])
        assertEquals(0xE1,result.firstUnresolvedPid)
        assertTrue(result.attributionIncomplete)
    }

    @Test
    fun mode02RejectsRepeatedOrMixedSupportPagesAndKeepsRawEvidence() = runBlocking {
        suspend fun scan(first: String, continuation: String?, physical: Boolean): Pair<ObdScanReport,List<String>> {
            val commands = mutableListOf<String>()
            val engine = Obd2FeatureEngine(ObdCommandChannel { command,_ ->
                commands += command
                when (command) {
                    "0100" -> "410000000000"
                    "020200" -> "4202000171"
                    "020000" -> first
                    "022000" -> requireNotNull(continuation)
                    "020500" -> "4205007F"
                    else -> "NO DATA"
                }
            })
            val report = if (physical) engine.fullPhysicalCanScan("7E8",emptyMap()) { _,_ -> null }
                else engine.fullReadOnlyScan()
            return report to commands
        }
        val first = "42000008000001"
        val next = "42200080000000"
        for (physical in listOf(false,true)) {
            for (bad in listOf("$first\n$first","$first\n4205007F","$first\n7F0211")) {
                val (report,commands) = scan(bad,null,physical)
                assertEquals(false,report.freezeFrameSupportComplete)
                assertTrue(report.freezeFrameSupportedPids.isEmpty())
                assertEquals(bad,report.freezeFrameSupportReads.single().rawResponse)
                assertNull(report.freezeFrameSupportReads.single().verifiedBytes)
                assertFalse("022000" in commands || "020500" in commands)
            }
            val (partial,commands) = scan(first,"$next\n$next",physical)
            assertEquals(setOf(5),partial.freezeFrameSupportedPids)
            assertEquals(false,partial.freezeFrameSupportComplete)
            assertNull(partial.freezeFrameSupportReads.last().verifiedBytes)
            assertEquals("$next\n$next",partial.freezeFrameSupportReads.last().rawResponse)
            assertFalse("022100" in commands)
            assertEquals(listOf(0x7F),partial.freezeFrame[5])

            val (valid,_) = scan(first,next,physical)
            assertEquals(setOf(5,33),valid.freezeFrameSupportedPids)
            assertEquals(true,valid.freezeFrameSupportComplete)
        }
        val addressed = "7E8 07 42 00 00 08 00 00 01"
        val (duplicate,commands) = scan("$addressed\n$addressed",null,true)
        assertTrue(duplicate.freezeFrameSupportedPids.isEmpty())
        assertFalse("022000" in commands)
    }

    @Test
    fun mode01MixedAdapterErrorCannotAuthorizePidsOrDecodedValues() = runBlocking {
        val commands=mutableListOf<String>()
        val engine=Obd2FeatureEngine(ObdCommandChannel { command,_ ->
            commands+=command
            when(command) {
                "0100"->"410008000000\rBUFFER FULL"
                "0105"->"41057F\rCAN ERROR"
                else->"NO DATA"
            }
        })
        val discovery=engine.discoverPidAvailability()
        assertTrue(discovery.supported.isEmpty())
        assertEquals(1,discovery.firstUnresolvedPid)
        assertEquals(emptyList<ObdValue>(),engine.readLiveData(setOf(5)))
        assertEquals(listOf("0100","0105"),commands)
    }

    @Test
    fun doesNotQueryFreezeFrameValuesWhenNoTriggerDtcIsStored() = runBlocking {
        val commands = mutableListOf<String>()
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            commands += command
            when (command) {
                "0100" -> "410000000000"
                "020200" -> "4202000000"
                else -> "NO DATA"
            }
        })

        val report = engine.fullReadOnlyScan()

        assertNull(report.freezeFrameDtc)
        assertTrue(report.freezeFrame.isEmpty())
        assertEquals(listOf("020200"), commands.filter { it.startsWith("02") })
    }

    @Test
    fun fullScanRunsMode05OnlyOnNegotiatedLegacyProtocol() = runBlocking {
        suspend fun scan(protocol: String): Pair<ObdScanReport, List<String>> {
            val commands = mutableListOf<String>()
            val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
                commands += command
                when (command) {
                    "ATDPN" -> protocol
                    "0100" -> "410000002000"
                    "0113" -> "411301"
                    "050001" -> "45000180000000"
                    "050101" -> "4501015A"
                    "0600" -> if (protocol == "A3") "4600FF80000000" else "460080000000"
                    "0601" -> if (protocol == "A3") "46018400100000" else "460101240064000000C8"
                    else -> "NO DATA"
                }
            })
            return engine.fullReadOnlyScan() to commands
        }
        val (legacy, legacyCommands) = scan("A3")
        assertEquals(3, legacy.mode05?.protocolNumber)
        assertTrue(legacy.mode05?.hasTestResults == true)
        assertTrue(legacy.mode05?.complete == true)
        assertTrue(legacyCommands.containsAll(listOf("050001", "050101")))
        assertTrue("0600" in legacyCommands)
        assertTrue(legacy.monitorTestRaw?.contains("CID=04 LIMIT_TYPE=MIN") == true)
        val (can, canCommands) = scan("A6")
        assertNull(can.mode05)
        assertFalse(canCommands.any { it.startsWith("05") })
        assertTrue("0600" in canCommands)
        val (unknown, unknownCommands) = scan("NO DATA")
        assertNull(unknown.mode05)
        assertFalse(unknownCommands.any { it.startsWith("05") })
        Unit
    }

    @Test
    fun mode09InventoryReadsOnlyAdvertisedExtraInformationTypes() = runBlocking {
        val commands = mutableListOf<String>()
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            commands += command
            when (command) {
                "0100" -> "410000000000"
                "0900" -> "490041000000"
                "0908" -> "49080100010002"
                else -> "NO DATA"
            }
        })
        val report = engine.fullReadOnlyScan()
        assertEquals(setOf(2,8), report.vehicleInfoSupportedTypes)
        assertEquals(true, report.vehicleInfoSupportComplete)
        assertEquals(listOf(0x49,8,1,0,1,0,2), report.vehicleInfoReads.single { it.infoType == 8 }.positiveRecords.single())
        assertFalse("090B" in commands)
        assertEquals(1, commands.count { it == "0902" })
        Unit
    }

    @Test
    fun mode09AnonymousExtendedReplyCannotHideUnrelatedOrNegativeRecord() = runBlocking {
        val positive = "490810" + "0001".repeat(16)
        for (extra in listOf("7F0922", "7F0978", "49060101020304")) {
            val reply = "$positive\n$extra"
            val report = Obd2FeatureEngine(ObdCommandChannel { command,_ ->
                when(command) {
                    "0100" -> "410000000000"
                    "0900" -> "490001000000"
                    "0908" -> reply
                    else -> "NO DATA"
                }
            }).fullReadOnlyScan()
            val read = report.vehicleInfoReads.single { it.infoType==8 }
            assertEquals(reply,read.rawResponse)
            assertEquals(1,read.positiveRecords.size)
            assertEquals(1,read.extendedRecords.size)
            assertEquals(false,read.responseComplete)
            assertTrue(read.recordsByResponder.isEmpty())
        }
    }

    @Test
    fun mode09InventoryAcceptsExactEchoAndPreservesRawEvidence() = runBlocking {
        val report = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            when (command) {
                "0100" -> "410000000000"
                "0900" -> "09 00\r490001000000\r>"
                "0908" -> "0908\r49080100010002\r>"
                else -> "NO DATA"
            }
        }).fullReadOnlyScan()
        assertEquals(setOf(8), report.vehicleInfoSupportedTypes)
        assertEquals(true, report.vehicleInfoSupportComplete)
        val read = report.vehicleInfoReads.single { it.infoType == 8 }
        assertEquals(listOf(0x49, 8, 1, 0, 1, 0, 2), read.positiveRecords.single())
        assertTrue(read.rawResponse.startsWith("0908"))
    }

    @Test
    fun mode09MixedMalformedResponderCannotCertifyCompleteInventory() = runBlocking {
        val report = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            when (command) {
                "0100" -> "410000000000"
                "0900" -> "490001000000\r490080"
                "0908" -> "49080100010002"
                else -> "NO DATA"
            }
        }).fullReadOnlyScan()
        assertEquals(setOf(8), report.vehicleInfoSupportedTypes)
        assertEquals(false, report.vehicleInfoSupportComplete)
        assertEquals(1, report.vehicleInfoReads.first().positiveRecords.size)
    }

    @Test
    fun mode09AddressedContinuationCannotBeSuppliedByDifferentEcu() = runBlocking {
        suspend fun scan(next: String): ObdScanReport =
            Obd2FeatureEngine(ObdCommandChannel { command, _ ->
                when (command) {
                    "0100" -> "410000000000"
                    "0900" -> "7E8 06 49 00 01 00 00 01\r7E9 06 49 00 00 00 00 00"
                    "0920" -> next
                    else -> "NO DATA"
                }
            }).fullReadOnlyScan()
        val foreign = scan("7E9 06 49 20 80 00 00 00")
        assertEquals(setOf(8), foreign.vehicleInfoSupportedTypes)
        assertFalse(foreign.vehicleInfoSupportComplete == true)
        assertTrue(foreign.vehicleInfoReads.single { it.infoType == 0x20 }.positiveRecords.isEmpty())
        val anonymous = scan("492080000000")
        assertEquals(setOf(8), anonymous.vehicleInfoSupportedTypes)
        assertFalse(anonymous.vehicleInfoSupportComplete == true)
        val valid = scan("7E8 06 49 20 80 00 00 00")
        assertEquals(setOf(8, 0x21), valid.vehicleInfoSupportedTypes)
        assertEquals(true, valid.vehicleInfoSupportComplete)
        val mixed = scan("7E8 06 49 20 80 00 00 00\r7E9 06 49 20 40 00 00 00")
        assertEquals(setOf(8, 0x21), mixed.vehicleInfoSupportedTypes)
        assertFalse(mixed.vehicleInfoSupportComplete == true)
    }

    @Test
    fun mode09PartialAddressedPageStillFollowsVerifiedResponderWithoutCertifyingUnion() = runBlocking {
        val commands = mutableListOf<String>()
        val report = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            commands += command
            when (command) {
                "0100" -> "410000000000"
                "0900" -> "7E8 06 49 00 00 00 00 01\n7E9 03 49 00 80"
                "0920" -> "7E8 06 49 20 80 00 00 01\n7E9 06 49 20 40 00 00 00"
                "0940" -> "7E8 06 49 40 80 00 00 00"
                "0921" -> "7E8 04 49 21 01 12"
                "0941" -> "7E8 04 49 41 01 34"
                else -> "NO DATA"
            }
        }).fullReadOnlyScan()
        assertEquals(setOf(0x21,0x41),report.vehicleInfoSupportedTypes)
        assertEquals(mapOf("7E8" to setOf(0x21,0x41)),report.vehicleInfoSupportedTypesByResponder)
        assertEquals(false,report.vehicleInfoSupportComplete)
        val pages = report.vehicleInfoReads.filter { it.infoType % 32 == 0 }
        assertEquals(listOf(0,0x20,0x40),pages.map { it.infoType })
        assertEquals(setOf("7E9"),pages[0].unresolvedResponders)
        assertEquals(setOf("7E9"),pages[1].unexpectedResponders)
        assertEquals(listOf(false,false,true),pages.map { it.responseComplete })
        assertTrue("0921" in commands && "0941" in commands)
        assertFalse("0922" in commands)
    }

    @Test
    fun mode09FunctionalCanInventoryKeepsHeadersAndCorrelatesExtraInformation() = runBlocking {
        suspend fun scan(next: String, extra: String): Pair<ObdScanReport, List<Boolean>> {
            var headers = true
            val observed = mutableListOf<Boolean>()
            val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
                when (command) {
                    "ATH0" -> { headers = false; "OK" }
                    "ATH1" -> { headers = true; "OK" }
                    "ATS0", "ATS1" -> "OK"
                    "ATDPN" -> "A6"
                    "0100" -> "7E8 06 41 00 00 00 00 00"
                    "0900" -> { observed += headers; "7E8 06 49 00 00 00 00 01\n7E9 06 49 00 00 00 00 00" }
                    "0920" -> { observed += headers; next }
                    "0921" -> { observed += headers; extra }
                    else -> "NO DATA"
                }
            }, physicalElmHeaders = true)
            return engine.fullReadOnlyScan() to observed
        }
        val valid = scan("7E8 06 49 20 80 00 00 00", "7E8 04 49 21 01 12\n7E9 04 49 21 01 34")
        assertEquals(listOf(true,true,true), valid.second)
        assertEquals(true, valid.first.vehicleInfoSupportComplete)
        assertEquals(setOf(0x21), valid.first.vehicleInfoSupportedTypes)
        val read = valid.first.vehicleInfoReads.single { it.infoType == 0x21 }
        assertEquals(listOf(listOf(0x49,0x21,1,0x12)), read.positiveRecords)
        assertEquals(mapOf("7E8" to read.positiveRecords), read.recordsByResponder)
        assertEquals(setOf("7E8"),read.expectedResponders)
        assertEquals(setOf("7E9"),read.unexpectedResponders)
        assertEquals(false,read.responseComplete)
        assertEquals(mapOf("7E8" to setOf(0x21),"7E9" to emptySet<Int>()),
            valid.first.vehicleInfoSupportedTypesByResponder)
        val complete = scan("7E8 06 49 20 80 00 00 00", "7E8 04 49 21 01 12")
        assertEquals(true,complete.first.vehicleInfoReads.single { it.infoType == 0x21 }.responseComplete)
        val direct = scan("7E8 49 20 80 00 00 00", "7E8 49210112")
        assertEquals(true,direct.first.vehicleInfoSupportComplete)
        assertEquals(true,direct.first.vehicleInfoReads.single { it.infoType==0x21 }.responseComplete)
        val shortPadding = scan("7E8 06 49 20 80 00 00 00",
            "7E8 04 49 21 01 12 FF")
        assertTrue(shortPadding.first.vehicleInfoReads.single { it.infoType==0x21 }.positiveRecords.isEmpty())
        val foreign = scan("7E9 06 49 20 80 00 00 00", "7E9 04 49 21 01 34")
        assertEquals(listOf(true,true), foreign.second)
        assertFalse(foreign.first.vehicleInfoSupportComplete == true)
        val anonymous = scan("7E8 06 49 20 80 00 00 00", "49210112")
        val missing = anonymous.first.vehicleInfoReads.single { it.infoType == 0x21 }
        assertTrue(missing.positiveRecords.isEmpty())
        assertEquals(setOf("7E8"),missing.unresolvedResponders)
        assertEquals(false,missing.responseComplete)
        val mixed = scan("7E8 06 49 20 80 00 00 00", "7E8 04 49 21 01 12\n49210134")
        assertTrue(mixed.first.vehicleInfoReads.single { it.infoType == 0x21 }.positiveRecords.isEmpty())
    }

    @Test
    fun mode09PhysicalInventoryRejectsForeignHeadersButSupportsAssembledPayload() = runBlocking {
        suspend fun scan(raw: String): ObdScanReport =
            Obd2FeatureEngine(ObdCommandChannel { command, _ ->
                when (command) {
                    "0100" -> "410000000000"
                    "0900" -> raw
                    else -> "NO DATA"
                }
            }).fullPhysicalCanScan("7E9", emptyMap()) { _, _ -> null }
        val foreign = scan("7E8 06 49 00 01 00 00 00")
        assertTrue(foreign.vehicleInfoSupportedTypes.isEmpty())
        assertFalse(foreign.vehicleInfoSupportComplete == true)
        val valid = scan("490001000000")
        assertEquals(setOf(8), valid.vehicleInfoSupportedTypes)
        assertEquals(true, valid.vehicleInfoSupportComplete)
    }

    @Test
    fun physicalMode09IdentityAndExtendedRecordsKeepPinnedResponder() = runBlocking {
        val vin = "1G1FA1RXXR0123456"
        fun ascii(value: String) = value.map { "%02X".format(it.code) }.joinToString("")
        val replies = mapOf(
            "0900" to "490055400000",
            "0902" to "490201" + ascii(vin),
            "0904" to "490401" + ascii("CALIBRATION12345"),
            "0906" to "49060101020304",
            "0908" to "490810" + "0001".repeat(16),
            "090A" to "490A01" + ascii("ECU\u0000-TEST".padEnd(20)),
            "0100" to "410000000000"
        )
        suspend fun scan(overrides: Map<String, String> = emptyMap(), responder: String = "7E9"): ObdScanReport =
            Obd2FeatureEngine(ObdCommandChannel { command, _ ->
                overrides[command] ?: replies[command] ?: "NO DATA"
            }).fullPhysicalCanScan(responder, emptyMap()) { _, _ -> null }
        val valid = scan()
        assertEquals(vin, valid.vin)
        assertEquals(mapOf("7E9" to listOf(vin)),valid.mode09IdentityEvidence.getValue(2).recordsByResponder)
        assertEquals(listOf(replies.getValue("0902")),valid.mode09IdentityEvidence.getValue(2).rawAttempts)
        assertEquals(listOf("CALIBRATION12345"), valid.calibrationIds)
        assertEquals(listOf("01020304"), valid.calibrationVerificationNumbers)
        assertEquals(listOf("ECU-TEST"), valid.ecuNames)
        for (type in listOf(4,6,10)) {
            val evidence = valid.mode09IdentityEvidence.getValue(type)
            assertEquals(setOf("7E9"), evidence.recordsByResponder.keys)
            assertEquals(listOf(replies.getValue("09%02X".format(type))),evidence.rawAttempts)
            assertFalse(evidence.physicalAttributionIncomplete)
            assertTrue(evidence.headerlessValues.isEmpty())
        }
        assertEquals(1, valid.vehicleInfoReads.single { it.infoType == 8 }.extendedRecords.size)
        assertEquals(true,valid.vehicleInfoReads.single { it.infoType == 8 }.responseComplete)
        val malformedExtended = scan(mapOf("0908" to "4908100001"))
            .vehicleInfoReads.single { it.infoType == 8 }
        assertTrue(malformedExtended.positiveRecords.isNotEmpty())
        assertTrue(malformedExtended.extendedRecords.isEmpty())
        assertEquals(setOf("7E9"),malformedExtended.unresolvedResponders)
        assertEquals(false,malformedExtended.responseComplete)

        // Complete VIN from an explicitly different ECU is not the selected ECU.
        val foreignVin = physicalVinFrames(vin, "7E8").joinToString("\n")
        val mixedCvn = "7E9 07 49 06 01 01 02 03 04\n7E8 07 49 06 01 11 22 33 44"
        val invalid = scan(mapOf("0902" to foreignVin, "0906" to mixedCvn,
            "0904" to replies.getValue("0904") + "\nCAN ERROR",
            "0908" to replies.getValue("0908") + "\n7F0922",
            "090A" to replies.getValue("090A") + "\n7F0922"))
        assertNull(invalid.vin)
        assertEquals(setOf("7E9"),invalid.mode09IdentityEvidence.getValue(2).unresolvedResponders)
        assertTrue(invalid.calibrationIds.isEmpty())
        assertTrue(invalid.calibrationVerificationNumbers.isEmpty())
        assertTrue(invalid.ecuNames.isEmpty())
        assertTrue(invalid.vehicleInfoReads.single { it.infoType == 8 }.positiveRecords.isEmpty())
        assertTrue(invalid.vehicleInfoReads.single { it.infoType == 8 }.extendedRecords.isEmpty())
        for (type in listOf(4,6,10)) {
            val evidence = invalid.mode09IdentityEvidence.getValue(type)
            assertEquals(setOf("7E9"), evidence.unresolvedResponders)
            assertTrue(evidence.recordsByResponder.isEmpty())
            assertTrue(evidence.physicalAttributionIncomplete)
        }
        assertTrue(invalid.rawLog.any { it.contains(foreignVin) })
        assertEquals(mixedCvn, invalid.mode09IdentityEvidence.getValue(6).physicalResponse)

        val addressed = scan(mapOf("0902" to physicalVinFrames(vin, "7E9").joinToString("\n"),
            "0906" to "7E9 07 49 06 01 01 02 03 04"))
        assertEquals(vin, addressed.vin)
        assertEquals(listOf("01020304"), addressed.mode09IdentityEvidence.getValue(6).recordsByResponder["7E9"])
        val direct = scan(replies.mapValues { (_,pdu) -> "7E9 $pdu" })
        assertEquals(vin,direct.vin)
        assertEquals(valid.calibrationIds,direct.calibrationIds)
        assertEquals(valid.calibrationVerificationNumbers,direct.calibrationVerificationNumbers)
        assertEquals(valid.ecuNames,direct.ecuNames)
        assertEquals(true,direct.vehicleInfoReads.single { it.infoType==8 }.responseComplete)
        val conflicting = scan(mapOf("0906" to "7E9 49060101020304\n7E9 7F0922"))
        assertTrue(conflicting.calibrationVerificationNumbers.isEmpty())
        assertEquals(setOf("7E9"),conflicting.mode09IdentityEvidence.getValue(6).unresolvedResponders)
        val extendedCan = scan(mapOf("0906" to "18DAF110 07 49 06 01 01 02 03 04"), "18DAF110")
        assertEquals(listOf("01020304"),
            extendedCan.mode09IdentityEvidence.getValue(6).recordsByResponder["18DAF110"])
        val foreignExtendedCan = scan(mapOf("0906" to "18DAF111 07 49 06 01 01 02 03 04"), "18DAF110")
        assertTrue(foreignExtendedCan.calibrationVerificationNumbers.isEmpty())
        assertEquals(setOf("18DAF110"), foreignExtendedCan.mode09IdentityEvidence.getValue(6).unresolvedResponders)
    }

    @Test
    fun mode09AnonymousBitmapContinuationCannotCombineMultipleResponders() = runBlocking {
        suspend fun scan(first: String, continuation: String?, legacy: Boolean): Pair<ObdScanReport,List<String>> {
            val commands = mutableListOf<String>()
            val report = Obd2FeatureEngine(ObdCommandChannel { command,_ ->
                commands += command
                when (command) {
                    "ATDPN" -> if (legacy) "A3" else "A6"
                    "0100" -> "410000000000"
                    "0900" -> first
                    "0920" -> requireNotNull(continuation)
                    else -> "NO DATA"
                }
            }).fullReadOnlyScan()
            return report to commands
        }
        for (legacy in listOf(false,true)) {
            fun page(base: String, bits: String) = "49" + base + (if (legacy) "01" else "") + bits
            val first = page("00","01000001")
            val other = page("00","00200000")
            val (mixed,commands) = scan(first+"\n"+other,null,legacy)
            assertEquals(setOf(8,11),mixed.vehicleInfoSupportedTypes)
            assertFalse(mixed.vehicleInfoSupportComplete == true)
            assertFalse("0920" in commands)
            assertFalse(mixed.vehicleInfoReads.first().responseComplete == true)
            assertTrue(mixed.vehicleInfoSupportedTypesByResponder.isEmpty())

            val (duplicate,duplicateCommands) = scan(first+"\n"+first,null,legacy)
            assertFalse(duplicate.vehicleInfoSupportComplete == true)
            assertFalse("0920" in duplicateCommands)

            val continuation = page("20","80000000")+"\n"+page("20","40000000")
            val (later,laterCommands) = scan(first,continuation,legacy)
            assertEquals(setOf(8),later.vehicleInfoSupportedTypes)
            assertFalse(later.vehicleInfoSupportComplete == true)
            val rejected = later.vehicleInfoReads.single { it.infoType == 0x20 }
            assertEquals(continuation,rejected.rawResponse)
            assertTrue(rejected.positiveRecords.isEmpty())
            assertFalse("0921" in laterCommands || "0922" in laterCommands)

            val (terminal,_) = scan(page("00","01000000")+"\n"+other,null,legacy)
            assertEquals(setOf(8,11),terminal.vehicleInfoSupportedTypes)
            assertEquals(true,terminal.vehicleInfoSupportComplete)
            assertTrue(terminal.vehicleInfoSupportedTypesByResponder.isEmpty())

            val (valid,_) = scan(first,page("20","80000000"),legacy)
            assertEquals(setOf(8,0x21),valid.vehicleInfoSupportedTypes)
            assertEquals(true,valid.vehicleInfoSupportComplete)
        }
    }

    @Test
    fun mode09RepeatedAddressedBitmapDoesNotCertifyAnEcu() = runBlocking {
        val commands = mutableListOf<String>()
        val report = Obd2FeatureEngine(ObdCommandChannel { command,_ ->
            commands += command
            when (command) {
                "0100" -> "410000000000"
                "0900" -> "7E8 06 49 00 01 00 00 01\n7E8 06 49 00 01 00 00 01\n7E9 06 49 00 00 20 00 01"
                "0920" -> "7E9 06 49 20 80 00 00 00"
                else -> "NO DATA"
            }
        }).fullReadOnlyScan()
        assertEquals(setOf(11,0x21),report.vehicleInfoSupportedTypes)
        assertEquals(mapOf("7E9" to setOf(11,0x21)),report.vehicleInfoSupportedTypesByResponder)
        assertEquals(setOf("7E8"),report.vehicleInfoReads.first().unresolvedResponders)
        assertFalse(report.vehicleInfoSupportComplete == true)
        assertTrue("0920" in commands)
        assertFalse("0908" in commands)
    }

    @Test
    fun mode09RepeatedSelectedBitmapRemainsRawEvidence() = runBlocking {
        val commands = mutableListOf<String>()
        val raw = "490001000001\n490001000001"
        val report = Obd2FeatureEngine(ObdCommandChannel { command,_ ->
            commands += command
            when (command) {
                "0100" -> "410000000000"
                "0900" -> raw
                else -> "NO DATA"
            }
        }).fullPhysicalCanScan("7E9",emptyMap()) { _,_ -> null }
        assertTrue(report.vehicleInfoSupportedTypes.isEmpty())
        assertFalse(report.vehicleInfoSupportComplete == true)
        assertEquals(raw,report.vehicleInfoReads.first().rawResponse)
        assertTrue(report.vehicleInfoReads.first().positiveRecords.isEmpty())
        assertFalse("0920" in commands || "0908" in commands)
    }

    @Test
    fun mode09MissingContinuationIsNotACompleteInventory() = runBlocking {
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            when (command) {
                "0100" -> "410000000000"
                "0900" -> "490000000001"
                else -> "NO DATA"
            }
        })
        val report = engine.fullReadOnlyScan()
        assertEquals(false, report.vehicleInfoSupportComplete)
        assertTrue(report.vehicleInfoSupportedTypes.isEmpty())
        assertEquals(listOf(0,0x20), report.vehicleInfoReads.map { it.infoType })
        Unit
    }

    @Test
    fun decodesMode09CalibrationIdAndCvnRecords() = runBlocking {
        val commands = mutableListOf<String>()
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            commands += command
            when (command) {
                "0904" -> "49040141424344454647483132333435363738"
                "0906" -> "4906019F3E61C2"
                else -> "NO DATA"
            }
        })

        assertEquals(listOf("ABCDEFGH12345678"), engine.readCalibrationIds())
        assertEquals(listOf("9F3E61C2"), engine.readCalibrationVerificationNumbers())
        assertTrue(commands.containsAll(listOf("0904", "0906")))
    }

    @Test
    fun machEObservedPidValuesAndOdometerRemainSeparate() = runBlocking {
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            when (command) {
                "0105" -> "7E8 03 41 05 FF 7EA 03 41 05 00 7EC 03 41 05 37"
                "0131" -> "7E8 04 41 31 39 3D"
                "01A6" -> "41A6000BD967"
                "011C" -> "411C03 411C03"
                "0101" -> "410100040000 410100278000"
                else -> "NO DATA"
            }
        })
        val rows = engine.readLiveData(setOf(5, 0x31, 0xA6, 0x1C))
        assertEquals(setOf("7E8", "7EA", "7EC"), rows.filter { it.pid == 5 }.map { it.responder }.toSet())
        val temperatures = rows.filter { it.pid == 5 }.associateBy { it.responder }
        assertEquals("215.00", temperatures["7E8"]?.value)
        assertEquals(true, temperatures["7E8"]?.temperatureAtEncodingLimit)
        assertEquals("-40.00", temperatures["7EA"]?.value)
        assertEquals(true, temperatures["7EA"]?.temperatureAtEncodingLimit)
        assertEquals("15.00", temperatures["7EC"]?.value)
        assertEquals(false, temperatures["7EC"]?.temperatureAtEncodingLimit)
        assertEquals(false, rows.single { it.pid == 0xA6 }.temperatureAtEncodingLimit)
        assertEquals("77655.10", rows.single { it.pid == 0xA6 }.value)
        assertEquals("14653.00", rows.single { it.pid == 0x31 }.value)
        assertEquals(listOf(3), rows.single { it.pid == 0x1C }.raw)
        assertEquals(2, engine.readReadiness()?.lines()?.size)
        assertEquals(77655.1, CamaroUdsProtocol.parseOdometerPidA6("41A6000BD967") ?: -1.0, 0.0001)
        assertNull(CamaroUdsProtocol.parseOdometerPidA6("41A6000BD967\\r41A600000001".replace("\\r", "\r")))
    }

    @Test
    fun readsAndDecodesEngineRpmFromSupportedPid() = runBlocking {
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            when (command) {
                "0100" -> "410000100000"
                "010C" -> "410C1AF8"
                else -> "NO DATA"
            }
        })

        val supported = engine.discoverSupportedPids()
        assertTrue(0x0C in supported)
        val rpm = engine.readLiveData(supported).single { it.pid == 0x0C }
        assertEquals("1726.00", rpm.value)
        assertEquals("rpm", rpm.unit)
    }

    @Test
    fun discoversObservedFunctionalObdCanResponseIdsAndRestoresElmFormatting() = runBlocking {
        val commands = mutableListOf<String>()
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            commands += command
            when (command) {
                "0100" -> "7E0 06 41 00 FF FF FF FF 7DF 06 41 00 FF FF FF FF 7E8 06 41 00 FF FF FF FF 7E9 06 41 00 80 00 00 00"
                else -> "OK"
            }
        })

        assertEquals(listOf("7E8", "7E9"), engine.discoverFunctionalObdResponders())
        assertTrue(commands.containsAll(listOf("ATS1", "ATH1", "0100", "ATH0", "ATS0")))
    }

    @Test
    fun functionalDiscoveryRejectsDuplicatedMalformedAndNegativeResponders() = runBlocking {
        suspend fun discover(raw: String): Pair<List<String>,List<String>> {
            val commands = mutableListOf<String>()
            val engine = Obd2FeatureEngine(ObdCommandChannel { command,_ ->
                commands += command
                if (command == "0100") raw else "OK"
            })
            return engine.discoverFunctionalObdResponders() to commands
        }
        val good = "7E8 06 41 00 08 00 00 00"
        val peer = "7E9 06 41 00 00 00 00 00"
        for (bad in listOf(good,"7E8 06 41 00 08","7E8 03 7F 01 11","7E8 03 41 05 7F")) {
            val (ids,commands) = discover("$good\n$bad\n$peer")
            assertEquals(listOf("7E9"),ids)
            assertEquals(listOf("ATS1","ATH1","0100","ATH0","ATS0"),commands)
        }
        assertEquals(emptyList<String>(),discover("$good\nCAN ERROR").first)
        assertEquals(listOf("7E8","18DAF110"),
            discover("7E806410008000000 18DAF11006410000000000").first.sortedDescending())
        assertEquals(listOf("7E9"),discover("410008000000\n$peer").first)
    }

    @Test
    fun extendedHeadersPrintedAsBytesKeepTheirPhysicalResponderIdentity() = runBlocking {
        val raw = "18 DA F1 10 06 41 00 80 00 00 00"
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            if (command == "0100") raw else "OK"
        }, physicalElmHeaders = true)
        assertEquals(listOf("18DAF110"), engine.discoverFunctionalObdResponders())
        val inventory = engine.discoverPidAvailability()
        assertEquals(setOf(1), inventory.byResponder["18DAF110"])
        assertFalse(inventory.attributionIncomplete)
        val invalid = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            if (command == "0100") "41 00 18 DA F1 10" else "OK"
        }, physicalElmHeaders = true)
        assertTrue(invalid.discoverFunctionalObdResponders().isEmpty())
    }

    @Test
    fun physicalElmRecordsRestoreHeadersAndRetainIndependentReplies() = runBlocking {
        val commands = mutableListOf<String>()
        val vin = "3FMTK3SU0PMA00001"
        var vinReads = 0
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            commands += command
            when (command) {
                "0902" -> if (++vinReads == 1) "490201" + vin.toByteArray().joinToString("") { "%02X".format(it) }
                    else physicalVinFrames(vin, "7E8").joinToString("\n")
                "03" -> "43 01 03 00\r43 01 01 00"
                "07" -> "47 00"
                "0A" -> "NO DATA"
                "010C" -> "7E8 04 41 0C 1A F8\r7E9 04 41 0C 00 00"
                else -> "OK"
            }
        }, physicalElmHeaders = true)
        assertEquals(vin, engine.readVinForVerification())
        assertEquals(listOf("ATH0", "ATS0", "0902", "ATH1", "ATS0", "0902"), commands)
        commands.clear()
        val modes = engine.readDtcModeEvidence()
        assertEquals(setOf("P0300", "P0100"), modes[3]?.map { it.code }?.toSet())
        assertEquals(emptyList<ObdDtc>(), modes[7])
        assertNull(modes[10])
        assertEquals(listOf("ATH0", "ATS0", "03", "07", "0A", "ATH1", "ATS0"), commands)
        val rpm = engine.readLiveData(setOf(0x0C)).associateBy { it.responder }
        assertEquals("1726.00", rpm["7E8"]?.value)
        assertEquals("0.00", rpm["7E9"]?.value)
    }

    @Test
    fun failedFormattingRestorationCannotBeReportedAsSuccessfulIdentity() = runBlocking {
        val commands = mutableListOf<String>()
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            commands += command
            if (command == "ATH1") "?" else "OK"
        }, physicalElmHeaders = true)
        var failed = false
        try { engine.readVinForVerification() }
        catch (_: ObdElmFormattingException) { failed = true }
        assertTrue(failed)
        assertEquals(listOf("ATH1", "ATS0"), commands.takeLast(2))
    }

    @Test
    fun vinRefusalPendingAndAdapterFailuresAreNotRetriedAcrossHeaderModes() = runBlocking {
        for (physical in listOf(false, true)) {
            for (refusal in listOf("7F0922", "7F 09 31", "7E8 03 7F 09 33",
                "0902\n7E8 7F0922", "7E8 03 7F 09 22\n7EB10244902013147",
                "7F0978", "7E8 03 7F 09 78", "CAN ERROR", "BUS ERROR", "BUFFER FULL",
                "NO DATA\n7F0922")) {
                var reads = 0
                val engine = Obd2FeatureEngine(ObdCommandChannel { command,_ ->
                    if (command == "0902") { reads++; refusal } else "OK"
                },physicalElmHeaders=physical)
                assertNull(engine.readVinForVerification())
                assertEquals(1,reads)
            }
        }
    }

    @Test
    fun echoedVinReplyRetainsPhysicalVerification() = runBlocking {
        val vin = "1G1FA1RXXR0123456"
        val response = "0902\n" + physicalVinFrames(vin,"7E8").joinToString("\n")
        var reads = 0
        val engine = Obd2FeatureEngine(ObdCommandChannel { command,_ ->
            if(command=="0902"){reads++;response}else "OK"
        },physicalElmHeaders=true)
        assertEquals(vin,engine.readVinForVerification())
        assertEquals(1,reads)
    }

    @Test
    fun verifiesFreshVinWithBoundedRetryAndNoSavedFallback() = runBlocking {
        val commands = mutableListOf<String>()
        val vin = "3FMTK3SU0PMA00001"
        var reads = 0
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            commands += command
            when (command) {
                "0902" -> if (++reads == 1) "NO DATA" else "490201" + vin.toByteArray().joinToString("") { "%02X".format(it) }
                else -> "OK"
            }
        })
        assertEquals(vin, engine.readVinForVerification())
        assertEquals(listOf("ATH0", "ATS0", "0902", "0902"), commands)
    }

    @Test
    fun distinguishesZeroPidBitmapAndZeroDtcResponseFromNoResponse() = runBlocking {
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            when (command) {
                "0100" -> "410000000000"
                "03" -> "4300"
                "07" -> "NO DATA"
                "0A" -> "4A00"
                else -> "NO DATA"
            }
        })
        val bitmap = engine.discoverPidAvailability()
        assertTrue(bitmap.supported.isEmpty())
        assertNull(bitmap.firstUnresolvedPid)
        val modes = engine.readDtcModeEvidence()
        assertEquals(emptyList<ObdDtc>(), modes[3])
        assertNull(modes[7])
        assertEquals(emptyList<ObdDtc>(), modes[10])
    }

    @Test
    fun terminalBitmapContinuationRemainsUnresolved() = runBlocking {
        val requested = mutableListOf<String>()
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            requested += command
            "41" + command.substring(2) + "00000001"
        })
        val result = engine.discoverPidAvailability()
        assertEquals(listOf("0100","0120","0140","0160","0180","01A0","01C0","01E0"),requested)
        assertEquals(0xE1,result.firstUnresolvedPid)
        assertTrue(result.supported.isEmpty())
    }

    @Test
    fun doesNotTreatFunctionalObdRequestIdAsAnEcuResponse() = runBlocking {
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            if (command == "0100") "7DF 06 41 00 FF FF FF FF" else "OK"
        })

        assertTrue(engine.discoverFunctionalObdResponders().isEmpty())
    }

    @Test
    fun machEHeaderlessBitmapsRemainAUnionNotOneEcu() = runBlocking {
        val replies = mapOf(
            "0100" to "410098180013 410000000000 410098180003 410098180003 4100AA082013",
            "0120" to "412080018001 412080018001 412080018001 41208003A001",
            "0140" to "4140D4C08001 414040800000 414040800000 414040800020",
            "0160" to "416002000001",
            "0180" to "418000000049",
            "01A0" to "41A004000000",
            "01A6" to "41A6000BD967",
            "0105" to "4105FF 410500 410537 4105FF"
        )
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ -> replies[command] ?: "NO DATA" })
        val result = engine.discoverPidAvailability()
        assertTrue(result.attributionIncomplete)
        assertTrue(result.byResponder.isEmpty())
        assertTrue(0xA6 in result.supported)
        assertNull(result.firstUnresolvedPid)
        val measured = engine.readLiveData(result.supported)
        assertEquals("77655.10", measured.single { it.pid == 0xA6 }.value)
        assertTrue(measured.none { it.pid == 5 }) // anonymous conflicting values
        assertTrue(engine.discoverPidAvailability(primaryPowertrainResponderOnly = true).supported.isEmpty())
    }

    @Test
    fun taggedBitmapsKeepEmptyResponderAndRejectAnonymousMeasurement() = runBlocking {
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            when (command) {
                "0100" -> "7E8 06 41 00 08 00 00 00\r7EA 06 41 00 00 00 00 00"
                "0105" -> "410537"
                else -> "NO DATA"
            }
        })
        val result = engine.discoverPidAvailability()
        assertEquals(setOf(5), result.byResponder["7E8"])
        assertEquals(emptySet<Int>(), result.byResponder["7EA"])
        assertFalse(result.attributionIncomplete)
        assertTrue(engine.readLiveData(result.supported, result.byResponder).isEmpty())
    }

    @Test
    fun followsContinuationPagesWithoutReportingTheirMarkerAsADataPid() = runBlocking {
        val requested = mutableListOf<String>()
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            requested += command
            when (command) {
                // Only the continuation flag (bit 31) is set on the first two pages.
                "0100" -> "410000000001"
                "0120" -> "412000000001"
                // PID 0x41 is supported; no further page is advertised.
                "0140" -> "414080000000"
                else -> "NO DATA"
            }
        })

        assertEquals(setOf(0x41), engine.discoverSupportedPids())
        assertEquals(listOf("0100", "0120", "0140"), requested)
    }

    @Test
    fun stopsPidDiscoveryWhenTheAdapterDoesNotReturnAValidBitmap() = runBlocking {
        val requested = mutableListOf<String>()
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            requested += command
            "NO DATA"
        })

        assertTrue(engine.discoverSupportedPids().isEmpty())
        assertEquals(listOf("0100"), requested)
    }

    @Test
    fun decodesConfirmedPendingAndPermanentDiagnosticCodes() = runBlocking {
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            when (command) {
                "03" -> "4301710000"
                "07" -> "4701330000"
                "0A" -> "4A01020000"
                else -> "NO DATA"
            }
        })

        val (confirmed, pending, permanent) = engine.readDtcs()
        assertEquals("P0171", confirmed.single().code)
        assertEquals("P0133", pending.single().code)
        assertEquals("P0102", permanent.single().code)
    }

    @Test
    fun verifiesElmMultilineVinAcrossTransportFraming() = runBlocking {
        val reply = "014\r0: 490201314731\r1: 46413152585852\r2: 30313233343536"
        suspend fun vin(raw: String) =
            Obd2FeatureEngine(ObdCommandChannel { _, _ -> raw }).readVin()
        assertEquals("1G1FA1RXXR0123456", vin(reply))
        assertEquals("1G1FA1RXXR0123456", vin(reply.replace('\r', ' ')))
        assertNull(vin(reply.replace("1:", "2:")))
        assertNull(vin(reply.dropLast(2)))
        assertNull(vin(reply.replace("014", "013")))
    }

    @Test
    fun retriesTruncatedPhysicalElmVinAsIndependentRead() = runBlocking {
        val full = "014\n0:490201314731\n1:46413152585852\n2:30313233343536"
        val commands = mutableListOf<String>()
        val timeouts = mutableListOf<Long>()
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, timeout ->
            commands += command
            when (command) {
                "0902" -> {
                    timeouts += timeout
                    if (timeouts.size == 1) full.substringBeforeLast("\n") else full
                }
                else -> "OK"
            }
        }, physicalElmHeaders = true)
        assertEquals("1G1FA1RXXR0123456", engine.readVin())
        assertEquals(listOf(3500L, 5000L), timeouts)
        assertEquals(listOf("ATH0", "ATS0", "0902", "0902", "ATH1", "ATS0"), commands)
    }

    private fun physicalVinFrames(vin: String, responder: String): List<String> {
        require(vin.length == 17 && responder.matches(Regex("7E[8-F]")))
        val bytes = listOf(0x49, 0x02, 0x01) + vin.map { it.code }
        val frames = listOf(
            listOf(0x10, bytes.size) + bytes.take(6),
            listOf(0x21) + bytes.drop(6).take(7),
            listOf(0x22) + bytes.drop(13)
        )
        return frames.map { frame ->
            "$responder 8 " + frame.joinToString(" ") { "%02X".format(it) }
        }
    }

    @Test
    fun mode09VinFallsBackToIndependentPhysicalRespondersAfterTwoIncompleteElmReads() = runBlocking {
        val vin = "1G1FA1RXXR0123456"
        val response = physicalVinFrames(vin, "7E8")
            .zip(physicalVinFrames(vin, "7EA")).flatMap { (first, second) -> listOf(first, second) }
            .joinToString("\n")
        val commands = mutableListOf<String>()
        val timeouts = mutableListOf<Long>()
        var attempts = 0
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, timeout ->
            commands += command
            when (command) {
                "0902" -> {
                    timeouts += timeout
                    if (++attempts < 3) "014\n0:490201314731" else response
                }
                else -> "OK"
            }
        }, physicalElmHeaders = true)
        assertEquals(vin, engine.readVin())
        assertEquals(listOf(3500L, 5000L, 5000L), timeouts)
        assertEquals(listOf("ATH0", "ATS0", "0902", "0902", "ATH1", "ATS0", "0902"), commands)
    }

    @Test
    fun vinEvidenceSeparatesPhysicalSourcesFromAnonymousAndConflictingReads() = runBlocking {
        val vin = "1G1FA1RXXR0123456"
        val other = "3FMTK3SU0PMA00001"
        val anonymous = "490201" + vin.map { "%02X".format(it.code) }.joinToString("")
        var response = anonymous
        val engine = Obd2FeatureEngine(ObdCommandChannel { command,_ ->
            if (command == "0902") response else "OK"
        })
        assertEquals(vin,engine.readVin())
        assertEquals(listOf(vin),engine.mode09IdentityEvidenceSnapshot().getValue(2).headerlessValues)
        response = (physicalVinFrames(vin,"7E8") + physicalVinFrames(vin,"7E9")).joinToString("\n")
        assertEquals(vin,engine.readVin())
        val valid = engine.mode09IdentityEvidenceSnapshot().getValue(2)
        assertEquals(mapOf("7E8" to listOf(vin),"7E9" to listOf(vin)),valid.recordsByResponder)
        assertTrue(valid.headerlessValues.isEmpty())
        assertFalse(valid.physicalAttributionIncomplete)
        response = "7E8 $anonymous\n"+physicalVinFrames(vin,"7E9").joinToString("\n")
        assertEquals(vin,engine.readVin())
        assertEquals(mapOf("7E8" to listOf(vin),"7E9" to listOf(vin)),
            engine.mode09IdentityEvidenceSnapshot().getValue(2).recordsByResponder)
        response = "7E8 $anonymous\n7E8 7F0922"
        assertNull(engine.readVin())
        assertTrue(engine.mode09IdentityEvidenceSnapshot().getValue(2).recordsByResponder.isEmpty())
        response = (physicalVinFrames(vin,"7E8") + physicalVinFrames(other,"7E9")).joinToString("\n")
        assertNull(engine.readVin())
        val conflict = engine.mode09IdentityEvidenceSnapshot().getValue(2)
        assertEquals(mapOf("7E8" to listOf(vin),"7E9" to listOf(other)),conflict.recordsByResponder)
        assertTrue(conflict.physicalAttributionIncomplete)
        response = "NO DATA"
        assertNull(engine.readVin())
        assertTrue(engine.mode09IdentityEvidenceSnapshot().getValue(2).recordsByResponder.isEmpty())
    }

    @Test
    fun mode09PhysicalVinFallbackRejectsConflictingOrIncompleteResponders() = runBlocking {
        val firstVin = "1G1FA1RXXR0123456"
        val secondVin = "3FMTK3SU0PMA00001"
        val complete = physicalVinFrames(firstVin, "7E8")
        val other = physicalVinFrames(secondVin, "7EA")
        for (physical in listOf(
            (complete + other).joinToString("\n"),
            (complete + other.take(2)).joinToString("\n")
        )) {
            var attempts = 0
            val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
                if (command == "0902") {
                    if (++attempts < 3) "NO DATA" else physical
                } else "OK"
            }, physicalElmHeaders = true)
            assertNull(engine.readVin())
            assertEquals(3, attempts)
        }
    }

    @Test
    fun freshVinVerificationUsesTheSamePhysicalResponderIntegrityChecks() = runBlocking {
        val expected = "1G1FA1RXXR0123456"
        val conflicting = "3FMTK3SU0PMA00001"
        for ((response, accepted) in listOf(
            physicalVinFrames(expected, "7E8").joinToString("\n") to true,
            (physicalVinFrames(expected, "7E8") + physicalVinFrames(conflicting, "7EA"))
                .joinToString("\n") to false
        )) {
            var reads = 0
            val commands = mutableListOf<String>()
            val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
                commands += command
                if (command == "0902") {
                    if (++reads < 3) "NO DATA" else response
                } else "OK"
            }, physicalElmHeaders = true)
            assertEquals(if (accepted) expected else null, engine.readVinForVerification())
            assertEquals(3, reads)
            assertEquals(listOf("ATH0", "ATS0", "0902", "0902", "ATH1", "ATS0", "0902"), commands)
        }
    }

    @Test fun adapterIgnoringHeaderlessModeCannotReplaceIncompleteVinWithForeignSource() = runBlocking {
        val expected = "1G1FA1RXXR0123456"
        val prefix = physicalVinFrames(expected, "7E8").take(2).joinToString("\n")
        for (responder in listOf("7E8", "7E9")) {
            var reads = 0
            val complete = physicalVinFrames(expected, responder).joinToString("\n")
            val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
                if (command != "0902") "OK" else if (++reads == 1) prefix else complete
            }, physicalElmHeaders = true)
            assertEquals(expected.takeIf { responder == "7E8" }, engine.readVinForVerification())
            assertEquals(2, reads)
            val evidence = engine.mode09IdentityEvidenceSnapshot().getValue(2)
            assertEquals(listOf(prefix, complete), evidence.rawAttempts)
            if (responder != "7E8") {
                assertTrue(evidence.physicalAttributionIncomplete)
                assertTrue("7E8" in evidence.unresolvedResponders)
                assertTrue(evidence.recordsByResponder.isEmpty())
            }
        }
    }

    @Test fun physicalVinConfirmationRetriesOnlyAnIncompleteSingleSource() = runBlocking {
        val expected = "1G1FA1RXXR0123456"
        val anonymous = "490201" + expected.map { "%02X".format(it.code) }.joinToString("")
        val partial = physicalVinFrames(expected, "7E8").take(2).joinToString("\n")
        for (responder in listOf("7E8", "7E9")) {
            var reads = 0
            val complete = physicalVinFrames(expected, responder).joinToString("\n")
            val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
                if (command != "0902") "OK" else when (++reads) {
                    1 -> anonymous
                    2 -> partial
                    else -> complete
                }
            }, physicalElmHeaders = true)
            assertEquals(expected.takeIf { responder == "7E8" }, engine.readVinForVerification())
            assertEquals(3, reads)
            assertEquals(listOf(anonymous, partial, complete),
                engine.mode09IdentityEvidenceSnapshot().getValue(2).rawAttempts)
        }
    }

    @Test fun odometerReportDistinguishesUnsupportedIncompleteAndConflictingSources() = runBlocking {
        val vin="1G1FA1RXXR0123456"
        suspend fun read(bitmap:String, data:String=""):Obd2FeatureEngine.StandardOdometerObservation {
            val engine=Obd2FeatureEngine(ObdCommandChannel { command,_ ->
                when(command) {
                    "0902"->mileageVinFrames("7E8",vin)
                    "0100"->bitmap
                    "0120","0140","0160","0180"->"7E8 06 41 ${command.takeLast(2)} 00 00 00 01"
                    "01A0"->"7E8 06 41 A0 04 00 00 00"
                    "01A6"->data
                    else->error("Unexpected $command")
                }
            },physicalElmHeaders=true)
            return engine.readStandardOdometerObservation()
        }
        val absent=read("7E8 06 41 00 00 00 00 00")
        assertEquals(Obd2FeatureEngine.OdometerEvidenceStatus.NOT_ADVERTISED,absent.a6Status)
        assertNull(absent.a6)
        assertTrue(absent.inventoryComplete)
        val incomplete=read("NO DATA")
        assertEquals(Obd2FeatureEngine.OdometerEvidenceStatus.INVENTORY_INCOMPLETE,incomplete.a6Status)
        assertFalse(incomplete.inventoryComplete)
        assertEquals(1,incomplete.firstUnresolvedPid)
        val conflict=read("7E8 06 41 00 00 00 00 01",
            "7E8 06 41 A6 00 12 D6 87\r7E8 06 41 A6 00 01 00 00")
        assertEquals(Obd2FeatureEngine.OdometerEvidenceStatus.CONFLICTING_VALUES,conflict.a6Status)
        assertNull(conflict.a6Km)
        assertNotNull(conflict.rawPidAttempts[0xA6])
    }

    @Test fun odometerRetriesOnlyExplicitNoDataFromAdvertisedPid() = runBlocking {
        val vin = "1G1FA1RXXR0123456"
        for (first in listOf("NO DATA", "CAN ERROR", "7E8037F0131")) {
            var a6Reads = 0
            val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
                when (command) {
                    "0902" -> mileageVinFrames("7E8", vin)
                    "0100", "0120", "0140", "0160", "0180" ->
                        "7E80641${command.takeLast(2)}00000001"
                    "01A0" -> "7E80641A004000000"
                    "01A6" -> if (++a6Reads == 1) first else "7E80641A60012D687"
                    else -> error("Unexpected command $command")
                }
            }, physicalElmHeaders = true)
            val observation = engine.readStandardOdometerObservation()
            assertEquals(if (first == "NO DATA") 2 else 1, a6Reads)
            assertEquals(if (first == "NO DATA") listOf(first, "7E80641A60012D687")
                else listOf(first), observation.rawPidAttempts[0xA6])
            assertEquals(vin, observation.verifiedVin)
            if (first == "NO DATA")
                assertEquals(123456.7, requireNotNull(observation.a6Km), 0.01)
            else assertNull(observation.a6Km)
        }
    }

    @Test fun odometerRecoversVinSilenceWithoutRetryingRefusal() = runBlocking {
        val vin = "1G1FA1RXXR0123456"
        for (first in listOf("NO DATA", "7E8037F0922", "CAN ERROR")) {
            var reads = 0
            val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
                when (command) {
                    "0902" -> if (++reads == 1) first else mileageVinFrames("7E8", vin)
                    "0100", "0120", "0140", "0160", "0180" ->
                        "7E80641${command.takeLast(2)}00000001"
                    "01A0" -> "7E80641A004000000"
                    "01A6" -> "7E80641A60012D687"
                    else -> error("Unexpected command $command")
                }
            }, physicalElmHeaders = true)
            val observation = engine.readStandardOdometerObservation()
            assertEquals(if (first == "NO DATA") 3 else 2, reads)
            assertEquals(vin.takeIf { first == "NO DATA" }, observation.verifiedVin)
            if (first == "NO DATA")
                assertEquals(123456.7, requireNotNull(observation.a6Km), 0.01)
            else assertNull(observation.a6Km)
        }
    }

    @Test fun mileageRetriesAnIncompleteVinWithoutBorrowingAnotherSource() = runBlocking {
        val vin = "1G1FA1RXXR0123456"
        val complete = mileageVinFrames("7E8", vin)
        var reads = 0
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            when (command) {
                "0902" -> if (++reads == 1) complete.substringBeforeLast("\r") else complete
                "0100", "0120", "0140", "0160", "0180" ->
                    "7E8 06 41 ${command.takeLast(2)} 00 00 00 01"
                "01A0" -> "7E8 06 41 A0 04 00 00 00"
                "01A6" -> "7E8 06 41 A6 00 12 D6 87"
                else -> error("Unexpected command $command")
            }
        }, physicalElmHeaders = true)
        val observation = engine.readStandardOdometerObservation()
        assertEquals(3, reads)
        assertEquals(vin, observation.verifiedVin)
        assertEquals(123456.7, requireNotNull(observation.a6Km), 0.01)
    }

    @Test
    fun mode09CompleteButConflictingHeaderlessVinsDoNotTriggerARetry() = runBlocking {
        val first = "1G1FA1RXXR0123456"
        val second = "3FMTK3SU0PMA00001"
        val response = listOf(first, second).joinToString("\n") { vin ->
            "490201" + vin.toByteArray(Charsets.US_ASCII).joinToString("") { "%02X".format(it) }
        }
        var attempts = 0
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            if (command == "0902") {
                attempts++
                response
            } else "OK"
        }, physicalElmHeaders = true)
        assertNull(engine.readVin())
        assertEquals(1, attempts)
    }

    @Test
    fun verificationRequiresAgreementBetweenAnonymousAndPhysicalVin() = runBlocking {
        val expected = "1G1FA1RXXR0123456"
        val conflicting = "3FMTK3SU0PMA00001"
        val anonymous = "490201" + expected.map { "%02X".format(it.code) }.joinToString("")
        val cases = listOf(
            physicalVinFrames(expected, "7E8").joinToString("\n") to expected,
            physicalVinFrames(conflicting, "7E8").joinToString("\n") to null,
            anonymous to null,
            "NO DATA" to null,
            (physicalVinFrames(expected, "7E8") + "7EA 8 03 7F 09 11 00 00 00 00")
                .joinToString("\n") to null
        )
        for ((confirmation, result) in cases) {
            var reads = 0
            val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
                if (command == "0902") {
                    if (++reads == 1) anonymous else confirmation
                } else "OK"
            }, physicalElmHeaders = true)
            assertEquals(result, engine.readVinForVerification())
            assertEquals(2, reads)
        }
    }

    @Test
    fun headerlessVerificationDoesNotRetryAwayConflictingCompleteVinRecords() = runBlocking {
        val expected = "1G1FA1RXXR0123456"
        val conflicting = "3FMTK3SU0PMA00001"
        fun encode(vin: String) = "490201" + vin.map { "%02X".format(it.code) }.joinToString("")
        for (first in listOf(
            encode(expected) + "\n" + encode(conflicting),
            encode(expected) + "\n490201",
            encode(expected) + "\n7F0911"
        )) {
            var reads = 0
            val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
                if (command == "0902") {
                    if (++reads == 1) first else encode(expected)
                } else "OK"
            })
            assertNull(engine.readVinForVerification())
            assertEquals(1, reads)
        }
    }

    @Test
    fun parsesMode09VinWithCountByte() = runBlocking {
        val vin = "1G1FA1RXXR0123456"
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            if (command == "0902") "490201${vin.toByteArray().joinToString("") { "%02X".format(it) }}" else "NO DATA"
        })
        assertEquals(vin, engine.readVin())
    }
    @Test
    fun decodesWidebandOxygenRatioAndVoltage() = runBlocking {
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            if (command == "0124") "4124 80 00 40 00" else "NO DATA"
        })

        val values = engine.readLiveData(setOf(0x24))

        assertEquals(2, values.size)
        assertEquals("wideband-o2-sensor-1-equivalence-ratio", values[0].name)
        assertEquals("1", values[0].value)
        assertEquals("ratio", values[0].unit)
        assertEquals("wideband-o2-sensor-1-voltage", values[1].name)
        assertEquals("2", values[1].value)
        assertEquals("V", values[1].unit)
    }

    @Test
    fun decodesWidebandOxygenCurrent() = runBlocking {
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            if (command == "0134") "4134 80 00 80 00" else "NO DATA"
        })

        val values = engine.readLiveData(setOf(0x34))

        assertEquals(2, values.size)
        assertEquals("wideband-o2-sensor-1-equivalence-ratio", values[0].name)
        assertEquals("1", values[0].value)
        assertEquals("wideband-o2-sensor-1-current", values[1].name)
        assertEquals("0", values[1].value)
        assertEquals("mA", values[1].unit)
    }

    @Test
    fun labelsWidebandOxygenSensorsByStandardOrdinal() = runBlocking {
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            if (command == "0128") "4128 80 00 40 00" else "NO DATA"
        })

        val values = engine.readLiveData(setOf(0x28))

        assertEquals("wideband-o2-sensor-5-equivalence-ratio", values[0].name)
        assertEquals("wideband-o2-sensor-5-voltage", values[1].name)
    }

    @Test
    fun duplicateEquipmentConfigurationCannotAuthorizeCustomScale() = runBlocking {
        suspend fun read(configuration: String): List<ObdValue> {
            val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
                when (command) {
                    "0150" -> configuration
                    "0110" -> "7E8 04 41 10 FF FF"
                    else -> "NO DATA"
                }
            })
            return engine.readLiveData(setOf(0x50,0x10),
                mapOf("7E8" to setOf(0x50,0x10)))
        }
        val config = "7E8 06 41 50 64 00 00 00"
        val valid = read(config).single()
        assertEquals("1000",valid.value)
        assertEquals("g/s",valid.unit)
        for (invalid in listOf("$config\n$config", "7E8 05 41 50 64 00 00",
            "7E8 06 41 50 64 01 00 00", "7E9 06 41 50 64 00 00 00")) {
            val value = read(invalid).single()
            assertEquals("raw",value.unit)
            assertEquals("FF FF",value.value)
        }
    }

    @Test
    fun decodesAbsoluteAndOffsetEncodedEvapPressureWithExactWidth() = runBlocking {
        suspend fun read(pid: Int, raw: String): List<ObdValue> {
            val command = "01%02X".format(pid)
            val echo = "41%02X".format(pid)
            return Obd2FeatureEngine(ObdCommandChannel { requested, _ ->
                if (requested == command) echo + raw else "NO DATA"
            }).readLiveData(setOf(pid))
        }
        for ((raw,expected) in listOf("0000" to "0.000", "0001" to "0.005",
            "00C8" to "1.000", "FFFF" to "327.675")) {
            val value = read(0x53,raw).single()
            assertEquals(expected,value.value)
            assertEquals("kPa",value.unit)
        }
        for ((raw,expected) in listOf("0000" to "-32767.00", "7FFE" to "-1.00",
            "7FFF" to "0.00", "8000" to "1.00", "FFFF" to "32768.00")) {
            val value = read(0x54,raw).single()
            assertEquals(expected,value.value)
            assertEquals("Pa",value.unit)
        }
        for (pid in listOf(0x53,0x54)) {
            assertTrue(read(pid,"80").isEmpty())
            assertTrue(read(pid,"800000").isEmpty())
        }
    }

    @Test
    fun decodesSignedEvaporativeVapourPressureWithoutUnsignedBias() = runBlocking {
        for ((raw, expected) in listOf(
            "0000" to "0.00", "0004" to "1.00", "FFFC" to "-1.00",
            "8000" to "-8192.00", "7FFF" to "8191.75"
        )) {
            val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
                if (command == "0132") "4132 $raw" else "NO DATA"
            })
            val value = engine.readLiveData(setOf(0x32)).single()
            assertEquals(expected, value.value)
            assertEquals("Pa", value.unit)
        }
        for (raw in listOf("80", "800000")) {
            val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
                if (command == "0132") "4132 $raw" else "NO DATA"
            })
            assertTrue(engine.readLiveData(setOf(0x32)).isEmpty())
        }
    }

    @Test
    fun decodesFuelRailPressureRelativeToManifoldVacuum() = runBlocking {
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            if (command == "0122") "4122 03E8" else "NO DATA"
        })

        val value = engine.readLiveData(setOf(0x22)).single()

        assertEquals("Fuel rail pressure relative to manifold vacuum", value.name)
        assertEquals("79.00", value.value)
        assertEquals("kPa", value.unit)
    }

    @Test
    fun decodesDirectInjectionFuelRailAbsolutePressure() = runBlocking {
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            if (command == "0159") "4159 03E8" else "NO DATA"
        })

        val value = engine.readLiveData(setOf(0x59)).single()

        assertEquals("Fuel rail absolute pressure", value.name)
        assertEquals("10000.00", value.value)
        assertEquals("kPa", value.unit)
    }

    @Test
    fun decodesRelativeAcceleratorPedalPosition() = runBlocking {
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            if (command == "015A") "415A 80" else "NO DATA"
        })

        val value = engine.readLiveData(setOf(0x5A)).single()

        assertEquals("Relative accelerator pedal position", value.name)
        assertEquals("50.20", value.value)
        assertEquals("%", value.unit)
    }

    @Test
    fun decodesHistoricalEmissionRequirementAndRetainsRawValue() = runBlocking {
        for ((raw, expected) in listOf(0x0E to "EURO_IV_B1", 0x0F to "EURO_V_B2",
            0x10 to "EURO_EEV_C", 0xFF to "UNKNOWN")) {
            val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
                if (command == "015F") "415F%02X".format(java.util.Locale.ROOT,raw) else "NO DATA"
            })
            val value = engine.readLiveData(setOf(0x5F)).single()
            assertEquals("declared-emission-requirement", value.name)
            assertEquals(expected, value.value)
            assertEquals("", value.unit)
            assertEquals(listOf(raw), value.raw)
        }
    }

    @Test
    fun liveScrHistoryExposesFlagsAndDistancesWithoutOdometerInference() = runBlocking {
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            if (command == "0188") "418881128400010002000300040005" else "NO DATA"
        })
        val values = engine.readLiveData(setOf(0x88))
        assertEquals(26, values.size)
        assertEquals("ACTIVE", values.single { it.name=="scr-inducement-active" }.value)
        val distances=values.filter { it.unit=="km" }
        assertEquals(listOf("1","2","3","4","5"), distances.map { it.value })
        assertTrue(distances.all { it.name.startsWith("scr-") })
    }

    @Test
    fun decodesCatalystTemperature() = runBlocking {
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            if (command == "013C") "413C 0320" else "NO DATA"
        })

        val value = engine.readLiveData(setOf(0x3C)).single()

        assertEquals("Bank 1 sensor 1 catalyst temperature", value.name)
        assertEquals("40.00", value.value)
        assertEquals("°C", value.unit)
    }

    @Test
    fun ignoresElmBufferFullTextInsteadOfParsingItAsHexBytes() = runBlocking {
        val engine = Obd2FeatureEngine(ObdCommandChannel { _, _ -> "BUFFER FULL" })

        assertTrue(engine.readLiveData(setOf(0x22)).isEmpty())
    }

    @Test
    fun identifiesElmAdapterAndReturnsAdapterDescription() = runBlocking {
        val commands = mutableListOf<String>()
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            commands += command
            when (command) {
                "ATI" -> "ELM327 v1.5"
                "AT@1" -> "OBDII to RS232 Interpreter"
                "ATDP" -> "ISO 15765-4 CAN (11 bit ID, 500 kbaud)"
                "ATRV" -> "12.4V"
                else -> "OK"
            }
        })

        val info = engine.initialize()

        assertEquals("ELM327 v1.5", info["IDENTIFICATION"])
        assertEquals("OBDII to RS232 Interpreter", info["DESCRIPTION"])
        assertTrue(commands.containsAll(listOf("ATZ", "ATSP6", "ATI", "AT@1", "ATDP", "ATRV")))
    }

    @Test
    fun readsStandardEcuIdentityAndKeepsResponderAddressesUnmapped() = runBlocking {
        val vin = "1G1FA1RXXR0123456"
        val calId = "ABCDEFGH12345678"
        val ecuName = "GM\u0000\u0000-ECM MODULE".padEnd(20, ' ')
        val commands = mutableListOf<String>()
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            commands += command
            when (command) {
                "0100" -> "7E8 06 41 00 FF FF FF FF"
                "0902" -> "490201" + vin.toByteArray().joinToString("") { "%02X".format(it) }
                "0904" -> "490401" + calId.toByteArray().joinToString("") { "%02X".format(it) }
                "0906" -> "4906019F3E61C2"
                "090A" -> "490A01" + ecuName.toByteArray().joinToString("") { "%02X".format(it) }
                else -> "OK"
            }
        })

        val identity = engine.readEcuIdentification()

        assertEquals(vin, identity.vin)
        assertEquals(listOf(calId), identity.calibrationIds)
        assertEquals(listOf("9F3E61C2"), identity.calibrationVerificationNumbers)
        assertEquals(listOf("GM-ECM MODULE"), identity.ecuNames)
        assertEquals(listOf("7E8"), identity.respondingEcuAddresses)
        assertTrue(commands.containsAll(listOf("0100", "0902", "0904", "0906", "090A")))
        assertTrue(commands.containsAll(listOf("ATH0", "ATS0")))
    }

    @Test fun standaloneIdentityKeepsInitialCalibrationWhenPhysicalConfirmationThrows() = runBlocking {
        val anonymous = "49040141424344454647483132333435363738"
        var reads = 0
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            when (command) {
                "0100" -> "7E806410080000000"
                "0900" -> "7E806490010000000"
                "0904" -> if (++reads == 1) anonymous else throw IllegalStateException("test failure")
                "ATH0", "ATH1", "ATS0", "ATS1" -> "OK"
                else -> "NO DATA"
            }
        }, physicalElmHeaders = true)
        val identity = engine.readEcuIdentification()
        val field = engine.mode09IdentityEvidenceSnapshot().getValue(4)
        assertEquals(2, reads)
        assertEquals(listOf(anonymous), field.rawAttempts)
        assertEquals(listOf("ABCDEFGH12345678"), identity.calibrationIds)
        assertEquals(setOf("7E8"), field.unresolvedResponders)
        assertTrue(field.physicalAttributionIncomplete)
    }

    @Test fun mode09AdvertisedContinuationRetriesSilenceButNotRefusalOrForeignSource() = runBlocking {
        for (first in listOf("NO DATA", "7E8 03 7F 09 22")) {
            for (source in listOf("7E8", "7EB")) {
                var reads = 0
                val page = "${source}06492000000000"
                val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
                    when (command) {
                        "0100" -> "7E806410080000000"
                        "0101" -> "7E80641010027E524"
                        "0900" -> "7E806490000000001"
                        "0920" -> if (++reads == 1) first else page
                        "ATDPN" -> "6"
                        "ATH0", "ATH1", "ATS0", "ATS1" -> "OK"
                        else -> "NO DATA"
                    }
                }, physicalElmHeaders = true)
                val report = engine.fullReadOnlyScan()
                val observed = report.vehicleInfoReads.single { it.infoType == 0x20 }
                val retried = first == "NO DATA"
                assertEquals(if (retried) 2 else 1, reads)
                assertEquals(if (retried) listOf(first, page) else listOf(first), observed.rawAttempts)
                assertEquals(retried && source == "7E8", report.vehicleInfoSupportComplete)
                if (retried && source == "7EB") assertEquals(setOf("7EB"), observed.unexpectedResponders)
            }
        }
    }

    @Test fun standaloneIdentityRecoversTruncatedAddressedCalibrationWithoutSplicing() = runBlocking {
        val calId = "ABCDEFGH12345678"
        val payload = listOf(0x49, 0x04, 0x01) + calId.map(Char::code)
        val frames = listOf(listOf(0x10, payload.size) + payload.take(6)) +
            payload.drop(6).chunked(7).mapIndexed { index, bytes -> listOf(0x21 + index) + bytes }
        val complete = frames.joinToString("\r") { frame ->
            "7E8 " + frame.joinToString(" ") { "%02X".format(java.util.Locale.ROOT, it) }
        }
        val partial = complete.substringBeforeLast("\r")
        var calReads = 0
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            when (command) {
                "0100" -> "7E806410080000000"
                "0900" -> "7E806490010000000"
                "0904" -> when (++calReads) {
                    1 -> "NO DATA"
                    2 -> partial
                    else -> complete
                }
                "ATH0", "ATH1", "ATS0", "ATS1" -> "OK"
                else -> "NO DATA"
            }
        }, physicalElmHeaders = true)
        val identity = engine.readEcuIdentification()
        assertEquals(3, calReads)
        assertEquals(listOf(calId), identity.calibrationIds)
        val evidence = engine.mode09IdentityEvidenceSnapshot().getValue(4)
        assertEquals(mapOf("7E8" to listOf(calId)), evidence.recordsByResponder)
        assertEquals(listOf("NO DATA", partial, complete), evidence.rawAttempts)
    }

    @Test
    fun retainsAvailableIdentityFieldsWhenOptionalMode09EcuNameIsUnsupported() = runBlocking {
        val vin = "1G1FA1RXXR0123456"
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            when (command) {
                "0902" -> "490201" + vin.toByteArray().joinToString("") { "%02X".format(it) }
                "0904" -> "49040141424344454647483132333435363738"
                "0906" -> "4906019F3E61C2"
                "090A" -> "NO DATA"
                else -> "NO DATA"
            }
        })

        val identity = engine.readEcuIdentification()

        assertEquals(vin, identity.vin)
        assertEquals(listOf("ABCDEFGH12345678"), identity.calibrationIds)
        assertEquals(listOf("9F3E61C2"), identity.calibrationVerificationNumbers)
        assertTrue(identity.ecuNames.isEmpty())
    }

    @Test
    fun discoversAndReadsEthanolPidOnlyWhenEcuAdvertisesIt() = runBlocking {
        val commands = mutableListOf<String>()
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            commands += command
            when (command) {
                "0100" -> "410000000001"
                "0120" -> "412000000001"
                "0140" -> "414000004000"
                "0152" -> "415280"
                else -> "NO DATA"
            }
        })
        val supported = engine.discoverSupportedPids()
        assertTrue(0x52 in supported)
        val response = engine.readMode01PidIfSupported(0x52, supported)
        assertEquals("415280", response)
        assertEquals(listOf("0100", "0120", "0140", "0152"), commands)
    }

    @Test
    fun absentEthanolBitmapBitNeverSendsPid52() = runBlocking {
        val commands = mutableListOf<String>()
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            commands += command
            when (command) {
                "0100" -> "410000000001"
                "0120" -> "412000000001"
                "0140" -> "414000000000"
                else -> "NO DATA"
            }
        })
        val supported = engine.discoverSupportedPids()
        assertTrue(0x52 !in supported)
        assertNull(engine.readMode01PidIfSupported(0x52, supported))
        assertTrue("0152" !in commands)
    }

    @Test
    fun fullScanEthanolValueRequiresExactlyOneRealPayloadByte() = runBlocking {
        val valid = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            if (command == "0152") "415280" else "NO DATA"
        })
        val actual = valid.readLiveData(setOf(0x52))
        assertEquals(1, actual.size)
        assertEquals(0x52, actual.single().pid)
        assertEquals("50.20", actual.single().value)

        val malformed = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            if (command == "0152") "41528000" else "NO DATA"
        })
        assertTrue(malformed.readLiveData(setOf(0x52)).isEmpty())
    }

    @Test
    fun mode09IdentityCountCannotIgnoreTrailingOrMissingCalibrationBytes() = runBlocking {
        suspend fun calibrations(reply: String): List<String> =
            Obd2FeatureEngine(ObdCommandChannel { command, _ ->
                if (command == "0904") reply else "NO DATA"
            }).readCalibrationIds()
        val bytes = "ABCDEFGH12345678".toByteArray(Charsets.US_ASCII)
            .joinToString("") { "%02X".format(java.util.Locale.ROOT, it.toInt() and 0xFF) }
        assertEquals(listOf("ABCDEFGH12345678"), calibrations("490401" + bytes))
        assertTrue(calibrations("490401" + bytes + "00").isEmpty())
        assertTrue(calibrations("490401" + bytes.dropLast(2)).isEmpty())
        // Even when the overall byte length looks like two records, a
        // declared count of one must not fall through to count-less parsing.
        assertTrue(calibrations("490401" + bytes + "00".repeat(15)).isEmpty())
    }

    @Test
    fun physicalVinReaderRejectsForbiddenLettersAndNonPrintableIdentityBytes() = runBlocking {
        suspend fun vin(response: String) =
            Obd2FeatureEngine(ObdCommandChannel { command, _ ->
                if (command == "0902") response else "NO DATA"
            }).readVin()
        fun encode(text: String) = "490201" + text.toByteArray(Charsets.US_ASCII)
            .joinToString("") { "%02X".format(java.util.Locale.ROOT, it.toInt() and 0xFF) }
        assertEquals("1G1FA1RXXR0123456", vin(encode("1G1FA1RXXR0123456")))
        for (invalid in listOf("1G1IA1RXXR0123456", "1G1OA1RXXR0123456",
            "1G1QA1RXXR0123456", "1G1FA1RXXR012345" + '\u0001')) {
            assertNull(vin(encode(invalid)))
        }
    }

    @Test
    fun mode09CountedRecordsBeyondThirtyTwoAndPhysicalCountlessRejection() = runBlocking {
        suspend fun cvns(reply: String): List<String> =
            Obd2FeatureEngine(ObdCommandChannel { command, _ ->
                if(command=="0906")reply else "OK"
            }).readCalibrationVerificationNumbers()
        val words=(1..33).map { "%08X".format(java.util.Locale.ROOT,it) }
        assertEquals(words,cvns("490621"+words.joinToString("")))
        assertTrue(cvns("490621"+words.dropLast(1).joinToString("")).isEmpty())
        assertTrue(cvns("490600").isEmpty())
        // An anonymous adapter's count-less compatibility must never
        // become a positively attributed CAN identity record.
        assertEquals(listOf("41424344"),cvns("490641424344"))
        assertTrue(cvns("7E8 06 49 06 41 42 43 44 00").isEmpty())
        assertTrue(cvns("7E8 07 49 06 21 41 42 43 44").isEmpty())
    }

    @Test
    fun ecuNameRequiresSeparatePrintableFieldsWithLocalPadding() = runBlocking {
        suspend fun name(value: String): List<String> {
            val reply = "490A01" + value.toByteArray(Charsets.US_ASCII)
                .joinToString("") { "%02X".format(java.util.Locale.ROOT,it.toInt() and 0xFF) }
            return Obd2FeatureEngine(ObdCommandChannel { command, _ ->
                if(command=="090A")reply else "OK"
            }).readEcuName()
        }
        assertEquals(listOf("ECM-EngineControl"),name("ECM\u0000-EngineControl".padEnd(20,'\u0000')))
        assertEquals(listOf("ECM1-EngineControl"),name("ECM1-EngineControl".padEnd(20,'\u0000')))
        for(invalid in listOf("ECM1/EngineControl","E\u0000CM-EngineControl","ECM1-En\u0000gineControl",
            "\u0000\u0000\u0000\u0000-EngineControl","ECM1-")){
            assertTrue(name(invalid.padEnd(20,'\u0000')).isEmpty())
        }
    }

    @Test
    fun mode09AsciiDecoderRejectsEmbeddedControlBytesRatherThanRemovingThem() = runBlocking {
        val corruptId = "AB" + '\u0001' + "DEFGH12345678"
        val reply = "490401" + corruptId.toByteArray(Charsets.US_ASCII).joinToString("") {
            "%02X".format(java.util.Locale.ROOT, it.toInt() and 0xFF)
        }
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            if (command == "0904") reply else "NO DATA"
        })
        assertTrue(engine.readCalibrationIds().isEmpty())
    }

    @Test
    fun acceptsCountedAndLegacyPaddedDtcRepliesWithoutInventingCodes() = runBlocking {
        suspend fun result(raw: String) =
            Obd2FeatureEngine(ObdCommandChannel { command, _ ->
                if (command == "03") raw else "NO DATA"
            }).readDtcsWithPositiveResponseProof()
        val counted = result("43010300")
        assertEquals("P0300", counted.first.first.single().code)
        assertTrue(counted.second)
        val legacy = result("4301710000")
        assertEquals("P0171", legacy.first.first.single().code)
        assertTrue(legacy.second)
        val clean = result("4300")
        assertTrue(clean.first.first.isEmpty())
        assertTrue(clean.second)
        for (invalid in listOf("43", "4301", "430103", "NO DATA", "7F0311")) {
            val parsed = result(invalid)
            assertTrue(invalid, parsed.first.first.isEmpty())
            assertFalse(invalid, parsed.second)
        }
    }

    @Test
    fun physicalObdScanAndLiveDisplayAgreeOnAbsoluteLoadPid43Scaling() = runBlocking {
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            if (command == "0143") "414301FE" else "NO DATA"
        })
        val values = engine.readLiveData(setOf(0x43))
        assertEquals("200.00", values.single().value)
        assertEquals(200.0, requireNotNull(CamaroUdsProtocol.decodeAbsoluteLoadPercent(
            intArrayOf(1, 254))), 0.001)
        assertEquals("%", values.single().unit)
    }

    @Test
    fun physicalDtcRepliesAreDecodedSeparatelyForMultipleCanResponders() = runBlocking {
        val commands = mutableListOf<String>()
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            commands += command
            when (command) {
                "03" -> "7E8 04 43 01 03 00\r7E9 04 43 01 01 71"
                "07" -> "18DAF110 04 47 01 01 33\r18DAF111 02 47 00"
                "0A" -> "NO DATA"
                else -> "NO DATA"
            }
        })
        val (codes, proved) = engine.readDtcsWithPositiveResponseProof()
        assertTrue(proved)
        assertEquals(setOf("P0300", "P0171"), codes.first.map { it.code }.toSet())
        assertEquals(listOf("P0133"), codes.second.map { it.code })
        assertTrue(codes.third.isEmpty())
        assertEquals(listOf("03", "07", "0A"), commands)
    }

    @Test
    fun malformedInterleavedDtcFramesCannotInventAdditionalCodes() = runBlocking {
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            if (command == "03") {
                "7E8 04 43 01 03 00\n7E9 03 43 02 01\nSEARCHING..."
            } else "NO DATA"
        })
        val (codes, proved) = engine.readDtcsWithPositiveResponseProof()
        assertTrue(proved)
        assertEquals(listOf("P0300"), codes.first.map { it.code })
    }

    @Test
    fun canDtcReadRejectsLegacyFallbackAndUnresolvedZeroCount() = runBlocking {
        suspend fun evidence(raw: String): List<ObdDtc>? =
            Obd2FeatureEngine(ObdCommandChannel { command, _ ->
                if (command == "03") raw else "NO DATA"
            }).readDtcModeEvidence()[3]
        val zero = "7E8 02 43 00"
        val valid = "7E8 04 43 01 03 00"
        assertEquals(emptyList<ObdDtc>(), evidence(zero))
        for (raw in listOf(
            "7E8 05 43 02 01 71 00",
            "7E8 05 43 01 71 00 00",
            "7E8 04 43 01 00 00",
            "$zero\n7E9 03 43 02 01",
            "$zero\n7E9 03 7F 03 11",
            "$zero\n7E8 04 43 01 03 00",
            "$valid\n43010171",
            "$valid\nCAN ERROR"
        )) assertNull(raw, evidence(raw))
        assertEquals(listOf("P0300"), evidence("$valid\n7E9 03 43 02 01")?.map { it.code })
        val multiframe = "7E8 10 08 43 03 01 71 03 00\n7E8 21 01 33"
        assertEquals(setOf("P0171","P0300","P0133"), evidence(multiframe)?.map { it.code }?.toSet())
        assertNull(evidence(multiframe.substringBeforeLast("\n")))
    }

    @Test
    fun physicalCanDtcEvidenceRequiresExactCountAndSelectedResponder() = runBlocking {
        suspend fun scan(confirmed: String): Pair<ObdScanReport,List<Pair<Int,String>>> {
            val decoded = mutableListOf<Pair<Int,String>>()
            val engine = Obd2FeatureEngine(ObdCommandChannel { command,_ ->
                when (command) {
                    "0100" -> "410000000000"
                    "03" -> confirmed
                    "07" -> "4700"
                    "0A" -> "7E9 02 4A 00"
                    else -> "NO DATA"
                }
            })
            val report = engine.fullPhysicalCanScan("7E9",emptyMap()) { mode,pdu ->
                decoded += mode to pdu
                if (mode == 3) listOf(ObdDtc("P0300","confirmed")) else emptyList()
            }
            return report to decoded
        }
        for (raw in listOf("43010300","7E9 04 43 01 03 00","03\n004\n0:43010300\n>", "7E9 43010300")) {
            val (report,decoded) = scan(raw)
            assertEquals(listOf(3 to "43010300",7 to "4700",10 to "4A00"),decoded)
            assertEquals(setOf(3,7,10),report.verifiedDtcModes)
            assertEquals(3,report.dtcModeReads.size)
            assertEquals(mapOf("7E9" to report.confirmedDtcs),report.dtcModeReads.first().recordsByResponder)
            assertEquals(mapOf("7E9" to emptyList<ObdDtc>()),report.dtcModeReads.last().recordsByResponder)
        }
        for (raw in listOf("43020300","43010000","430000","7F0311","NO DATA",
            "7E8 04 43 01 03 00","7E9 04 43 01 03 00\n7E8 02 43 00",
            "7E9 04 43 01 03 00\n43010000", "004\n0:43010300\n4300",
            "004\n0:43010300\n7F0322")) {
            val (report,decoded) = scan(raw)
            assertEquals(listOf(7,10),decoded.map { it.first })
            assertTrue(report.confirmedDtcs.isEmpty())
            assertEquals(setOf(7,10),report.verifiedDtcModes)
            val read = report.dtcModeReads.first()
            assertFalse(read.complete)
            assertEquals(raw,read.rawResponse)
            assertEquals(setOf("7E9"),read.unresolvedResponders)
        }
    }

    @Test
    fun partialAddressedDtcModeRetainsCodesButCannotClaimCompleteRead() = runBlocking {
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            when (command) {
                "ATDPN" -> "A6"
                "0100" -> "7E8 06 41 00 00 00 00 00"
                "03" -> "7E8 04 43 01 03 00\n7E9 03 43 02 01"
                "07" -> "7E8 02 47 00"
                "0A" -> "7E8 02 4A 00"
                else -> "NO DATA"
            }
        })
        val report = engine.fullReadOnlyScan()
        assertEquals(listOf(ObdDtc("P0300","confirmed")), report.confirmedDtcs)
        assertEquals(setOf(7,10), report.verifiedDtcModes)
        assertTrue(3 in report.unverifiedDtcModes)
        val evidence = report.dtcModeReads.single { it.mode == 3 }
        assertFalse(evidence.complete)
        assertEquals(setOf("7E9"), evidence.unresolvedResponders)
        assertEquals(report.confirmedDtcs, evidence.recordsByResponder["7E8"])
        assertFalse("7E9" in evidence.recordsByResponder)
    }

    @Test
    fun negotiatedCanAnonymousDtcScanNeverFallsBackToLegacyPairs() = runBlocking {
        suspend fun scan(raw: String) = Obd2FeatureEngine(ObdCommandChannel { command,_ ->
            when (command) {
                "ATDPN" -> "A6"
                "0100" -> "410000000000"
                "03" -> raw
                "07" -> "4700"
                "0A" -> "4A00"
                else -> "NO DATA"
            }
        }).fullReadOnlyScan()
        val valid = scan("43010300")
        assertEquals(listOf("P0300"),valid.confirmedDtcs.map { it.code })
        assertEquals(valid.confirmedDtcs,valid.dtcModeReads.first().anonymousRecords)
        assertEquals(emptyList<ObdDtc>(),valid.dtcModeReads[1].anonymousRecords)
        for (invalid in listOf("4301710000","43010300\n4302","4300\n7F0311","43010000")) {
            val report = scan(invalid)
            assertTrue(invalid,3 in report.unavailableDtcModes)
            assertNull(invalid,report.dtcModeReads.first().anonymousRecords)
        }
    }

    @Test
    fun legacyDtcScanPreservesAnonymousPositiveZeroAndUnavailableEvidence() = runBlocking {
        val report = Obd2FeatureEngine(ObdCommandChannel { command,_ ->
            when (command) {
                "ATDPN" -> "A3"
                "0100" -> "410000000000"
                "03" -> "43017100000000"
                "07" -> "47000000000000"
                else -> "NO DATA"
            }
        }).fullReadOnlyScan()
        assertEquals(setOf(3,7),report.verifiedDtcModes)
        assertEquals(setOf(10),report.unavailableDtcModes)
        assertEquals(listOf("P0171"),report.dtcModeReads[0].anonymousRecords?.map { it.code })
        assertEquals(emptyList<ObdDtc>(),report.dtcModeReads[1].anonymousRecords)
        assertNull(report.dtcModeReads[2].anonymousRecords)
        assertEquals("NO DATA",report.dtcModeReads[2].rawResponse)
        assertTrue(report.dtcModeReads.all { it.recordsByResponder.isEmpty() })
    }

    @Test
    fun negotiatedCanFullScanKeepsDtcHeadersWithoutCertifyingAnonymousMode() = runBlocking {
        val headersAtReads = mutableListOf<Boolean>()
        var headers = true
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            when (command) {
                "ATH0" -> { headers = false; "OK" }
                "ATH1" -> { headers = true; "OK" }
                "ATS0", "ATS1" -> "OK"
                "ATDPN" -> "A6"
                "0100" -> "7E8 06 41 00 00 00 00 00"
                "03" -> { headersAtReads += headers; "7E8 04 43 01 03 00" }
                "07" -> { headersAtReads += headers; "7E8 02 47 00" }
                "0A" -> { headersAtReads += headers; "4A00" }
                else -> "NO DATA"
            }
        }, physicalElmHeaders = true)
        val report = engine.fullReadOnlyScan()
        assertEquals(listOf(true,true,true), headersAtReads)
        assertEquals(listOf("P0300"), report.confirmedDtcs.map { it.code })
        assertEquals(setOf(3,7), report.verifiedDtcModes)
        assertTrue(10 in report.unavailableDtcModes)
        assertTrue(report.rawLog.any { it.contains("0A -> 4A00") })
        assertEquals(emptyList<ObdDtc>(),report.dtcModeReads.last().anonymousRecords)
        assertEquals(setOf("7E8"),report.dtcModeReads.last().unresolvedResponders)
        assertFalse(report.dtcModeReads.last().complete)
    }

    @Test
    fun fullScanRetainsAnonymousPermanentCodesWithoutAssigningThemToKnownEcus() = runBlocking {
        val raw = "00A\n0:4A0400970113\n4A00\n1:11C22228"
        for (complete in listOf(false,true)) {
            val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
                when(command) {
                    "0100" -> "7E806410000000000\n7EB06410000000000"
                    "0A" -> if(complete) raw else raw.substringBeforeLast("\n")
                    "ATDPN" -> "6"
                    "ATH0", "ATH1", "ATS0", "ATS1" -> "OK"
                    else -> "NO DATA"
                }
            },physicalElmHeaders=true)
            val report = engine.fullReadOnlyScan()
            val evidence = report.dtcModeReads.single { it.mode == 10 }
            assertFalse(evidence.complete)
            assertTrue(evidence.recordsByResponder.isEmpty())
            assertEquals(setOf("7E8","7EB"),evidence.unresolvedResponders)
            assertTrue(10 in report.unavailableDtcModes)
            assertFalse(10 in report.verifiedDtcModes)
            if(complete) {
                assertEquals(setOf("P0097","P0113","P11C2","P2228"),
                    report.permanentDtcs.map { it.code }.toSet())
                assertEquals(report.permanentDtcs,evidence.anonymousRecords)
            } else {
                assertTrue(report.permanentDtcs.isEmpty())
                assertNull(evidence.anonymousRecords)
            }
        }
    }

    @Test
    fun compactCanResponderHeadersCannotBeDecodedAsFaultData() = runBlocking {
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            when (command) {
                "03" -> "7E80443010300\r18DAF1100443010171"
                else -> "NO DATA"
            }
        })
        val (confirmed, _, _) = engine.readDtcs()
        assertEquals(setOf("P0300", "P0171"), confirmed.map { it.code }.toSet())
    }

    @Test
    fun singleDigitCanDlcStillDecodesExactDtcPayloadAndRejectsMismatch() = runBlocking {
        suspend fun confirmed(response: String): List<ObdDtc> =
            Obd2FeatureEngine(ObdCommandChannel { command, _ ->
                if (command == "03") response else "NO DATA"
            }).readDtcs().first
        assertEquals(listOf("P0300"), confirmed("7E8 4 43 01 03 00").map { it.code })
        assertEquals(listOf("P0171"), confirmed("18DAF110 4 43 01 01 71").map { it.code })
        assertTrue(confirmed("7E8 3 43 01 03 00").isEmpty())
        assertTrue(confirmed("18DAF110 5 43 01 01 71").isEmpty())
    }

    @Test
    fun physicalScannerKeepsWidebandVoltageAndCurrentOrdinalsDistinct() = runBlocking {
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            when (command) {
                "0128" -> "412880008000"
                "0134" -> "413480008000"
                "0138" -> "413880008000"
                else -> "NO DATA"
            }
        })
        val values = engine.readLiveData(setOf(0x28, 0x34, 0x38))
        val sensorFiveVoltage = values.filter { it.pid == 0x28 }
        assertEquals(setOf("ratio", "V"), sensorFiveVoltage.map { it.unit }.toSet())
        assertTrue(sensorFiveVoltage.all { it.name.contains("wideband-o2-sensor-5-") })
        val sensorOneCurrent = values.filter { it.pid == 0x34 }
        assertEquals(setOf("ratio", "mA"), sensorOneCurrent.map { it.unit }.toSet())
        assertTrue(sensorOneCurrent.all { it.name.contains("wideband-o2-sensor-1-") })
        val sensorFiveCurrent = values.filter { it.pid == 0x38 }
        assertEquals(setOf("ratio", "mA"), sensorFiveCurrent.map { it.unit }.toSet())
        assertTrue(sensorFiveCurrent.all { it.name.contains("wideband-o2-sensor-5-") })
        assertEquals("0", sensorFiveCurrent.single { it.unit == "mA" }.value)
    }

    @Test
    fun physicalScannerNeverAcceptsExtraWidebandSensorBytes() = runBlocking {
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            when (command) {
                "0128" -> "41288000800000"
                "0138" -> "4138800080"
                else -> "NO DATA"
            }
        })
        assertTrue(engine.readLiveData(setOf(0x28, 0x38)).isEmpty())
    }

    @Test
    fun functionalAnonymousBitmapUnionDoesNotInventEcuAttribution() = runBlocking {
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            when (command) {
                "0100" -> "410008000000\r410000100000"
                else -> "NO DATA"
            }
        })
        val result = engine.discoverPidAvailability()
        assertEquals(setOf(5, 12), result.supported)
        assertTrue(result.byResponder.isEmpty())
        val primary = engine.discoverPidAvailability(primaryPowertrainResponderOnly = true)
        assertTrue(primary.supported.isEmpty())
        assertEquals(1, primary.firstUnresolvedPid)
    }


    @Test
    fun attributedPidInventoryRejectsAnonymousAndUnadvertisedMeasurements() = runBlocking {
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            when (command) {
                "0100" -> "7E8 06 41 00 00 10 00 00\r7E9 06 41 00 00 00 00 00"
                "010C" -> "410C1AF8"
                else -> "NO DATA"
            }
        })
        val result = engine.discoverPidAvailability()
        assertEquals(setOf(12), result.byResponder["7E8"])
        assertEquals(emptySet<Int>(), result.byResponder["7E9"])
        assertTrue(engine.readLiveData(result.supported, result.byResponder).isEmpty())
    }


    @Test
    fun physicalMode02LongAecdFrameUsesStrictAddressedReassembly() = runBlocking {
        val payload = listOf(0x42, 0xDC, 0, 0x1F) +
            (1..10).flatMap { listOf(0, 0, 0, it) }
        fun hex(bytes: List<Int>) = bytes.joinToString(" ") { "%02X".format(it) }
        val direct = "7E9 " + hex(payload)
        val frames = listOf("7E9 " + hex(listOf(0x10, payload.size) + payload.take(6))) +
            payload.drop(6).chunked(7).mapIndexed { i, part ->
                "7E9 " + hex(listOf(0x20 + ((i + 1) and 15)) + part)
            }
        suspend fun scan(raw: String): ObdScanReport =
            Obd2FeatureEngine(ObdCommandChannel { command, _ ->
                when (command) {
                    "0100" -> "410000000000"
                    "020200" -> "7E9 42 02 00 01 71"
                    "020000", "022000", "024000", "026000", "028000", "02A000" ->
                        "7E9 42 " + command.substring(2, 4) + " 00 00 00 00 01"
                    "02C000" -> "7E9 42 C0 00 00 00 00 10"
                    "02DC00" -> raw
                    else -> "NO DATA"
                }
            }).fullPhysicalCanScan("7E9", emptyMap()) { _, _ -> null }
        for (raw in listOf(direct, frames.joinToString("\n"), frames.joinToString(" "))) {
            val report = scan(raw)
            assertEquals("P0171", report.freezeFrameDtc?.code)
            assertEquals(setOf(0xDC), report.freezeFrameSupportedPids)
            assertEquals(payload.drop(3), report.freezeFrame[0xDC])
        }
        // 44-byte PDU: final CF contains three data bytes, so an extra
        // nonzero byte in a short frame is not permitted padding.
        for (raw in listOf(
            frames.dropLast(1).joinToString("\n"),
            (frames.dropLast(1) + (frames.last() + " FF")).joinToString("\n"),
            (frames.dropLast(1) + frames.last().replace("7E9", "7E8")).joinToString("\n"),
            (frames + "7E9 03 7F 02 11").joinToString("\n"),
            (frames.take(1) + direct + frames.drop(1)).joinToString("\n"),
            direct.replace("42 DC 00", "42 DC 01")
        )) {
            val report = scan(raw)
            assertEquals(raw, report.freezeFrameReads.single { it.pid == 0xDC }.rawResponse)
            assertNull(raw, report.freezeFrame[0xDC])
        }
        Unit
    }

    @Test
    fun longMode01AecdScanKeepsCompleteAddressedRecordsAndRejectsBadTail() = runBlocking {
        val payload=listOf(0x41,0xDC,0x1F)+
            (1..10).flatMap { listOf(0,0,0,it) }
        fun hex(bytes:List<Int>)=bytes.joinToString(" ") { "%02X".format(it) }
        fun frames(source:String):List<String> =
            listOf("$source "+hex(listOf(0x10,payload.size)+payload.take(6)))+
                payload.drop(6).chunked(7).mapIndexed { i,part ->
                    "$source "+hex(listOf(0x20+((i+1) and 15))+part)
                }
        suspend fun scan(raw:String):ObdScanReport =
            Obd2FeatureEngine(ObdCommandChannel { command,_ ->
                when(command){
                    "0100","0120","0140","0160","0180","01A0" ->
                        "7E8 41 "+command.takeLast(2)+" 00 00 00 01"
                    "01C0" -> "7E8 41 C0 00 00 00 10"
                    "01DC" -> raw
                    else -> "NO DATA"
                }
            }).fullReadOnlyScan()
        val sequence=frames("7E8")
        val direct="7E8 "+hex(payload)
        for(raw in listOf(direct,sequence.joinToString("\n"),sequence.joinToString(" "),
            (sequence.dropLast(1)+ (sequence.last()+" 00")).joinToString("\n"))){
            val report=scan(raw)
            val read=report.mode01Reads.single { it.pid==0xDC }
            val observation=read.observations.single()
            assertEquals("7E8",observation.responder)
            assertEquals(payload.drop(2),observation.bytes)
            assertTrue(observation.eligibleForDecode)
            assertEquals(10,observation.decodedValueCount)
            assertEquals(10,report.liveData.count { it.pid==0xDC })
        }
        for(raw in listOf(sequence.dropLast(1).joinToString("\n"),
            (sequence.dropLast(1)+(sequence.last()+" FF")).joinToString("\n"),
            (sequence.dropLast(1)+sequence.last().replace("7E8","7E9")).joinToString("\n"),
            (sequence+ "7E8 03 7F 01 11").joinToString("\n"),
            (sequence.take(1)+direct+sequence.drop(1)).joinToString("\n"))){
            val report=scan(raw)
            assertTrue(raw,report.mode01Reads.single { it.pid==0xDC }.observations.none { it.eligibleForDecode })
            assertTrue(raw,report.liveData.none { it.pid==0xDC })
        }
        Unit
    }

    @Test
    fun malformedStatusIsRetainedButNotEligibleForDecoding() = runBlocking {
        suspend fun scan(data:String):ObdScanReport =
            Obd2FeatureEngine(ObdCommandChannel { command,_ ->
                when(command){
                    "0100" -> "7E8 06 41 00 00 00 00 01"
                    "0120" -> "7E8 06 41 20 00 00 00 01"
                    "0140" -> "7E8 06 41 40 00 00 00 01"
                    "0160" -> "7E8 06 41 60 08 00 00 00"
                    "0165" -> "7E8 04 41 65 $data"
                    else -> "NO DATA"
                }
            }).fullReadOnlyScan()
        val invalid=scan("01 10")
        val evidence=invalid.mode01Reads.single { it.pid==0x65 }.observations.single()
        assertEquals(listOf(1,16),evidence.bytes)
        assertFalse(evidence.eligibleForDecode)
        assertEquals(0,evidence.decodedValueCount)
        assertTrue(invalid.liveData.none { it.pid==0x65 })
        val absent=scan("00 00")
        assertTrue(absent.mode01Reads.single { it.pid==0x65 }.observations.single().eligibleForDecode)
        assertTrue(absent.liveData.none { it.pid==0x65 })
        Unit
    }

    @Test
    fun fullScanReadsAdvertisedUnknownPidsAndPreservesEvidence() = runBlocking {
        val commands = mutableListOf<String>()
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            commands += command
            when (command) {
                "0100" -> "7E8 06 41 00 00 00 00 01"
                "0120" -> "7E8 06 41 20 00 00 00 01"
                // 0x41, 0x42 and 0x51 advertised; PID 41 has an invalid reserved byte.
                "0140" -> "7E8 06 41 40 C0 00 80 00"
                "0141" -> "7E8 06 41 41 01 02 03 04"
                "0142" -> "7E8 04 41 42 36 B0"
                "0151" -> "NO DATA"
                else -> "NO DATA"
            }
        })
        val report = engine.fullReadOnlyScan()
        assertEquals(setOf(0x41, 0x42, 0x51), report.mode01Reads.map { it.pid }.toSet())
        val unknown = report.mode01Reads.single { it.pid == 0x41 }.observations.single()
        assertEquals("7E8", unknown.responder)
        assertEquals(listOf(1, 2, 3, 4), unknown.bytes)
        assertFalse(unknown.eligibleForDecode)
        assertEquals(0, unknown.decodedValueCount)
        assertTrue(report.liveData.none { it.pid == 0x41 })
        assertEquals(1, report.mode01Reads.single { it.pid == 0x42 }.observations.single().decodedValueCount)
        assertTrue(report.mode01Reads.single { it.pid == 0x51 }.observations.isEmpty())
        assertFalse("0143" in commands)
        Unit
    }

    @Test
    fun multiFramePidEvidenceKeepsRespondersAndRejectsIncompleteSequences() {
        assertTrue(CamaroUdsProtocol.parsePidObservations("41650102030405060708", "65").isEmpty())
        // A1 carries one status byte and four 16-bit NOx readings: nine data bytes.
        val first = "7E8 10 0B 41 A1 01 02 03 04"
        val second = "7EA 10 0B 41 A1 11 12 13 14"
        val tailA = "7E8 21 05 06 07 08 09"
        val tailB = "7EA 21 15 16 17 18 19"
        val observations = CamaroUdsProtocol.parsePidObservations(
            listOf(first, second, tailB, tailA).joinToString("\r"), "A1")
        assertEquals((1..9).toList(), observations.single { it.responder == "7E8" }.bytes)
        assertEquals((17..25).toList(), observations.single { it.responder == "7EA" }.bytes)
        assertTrue(CamaroUdsProtocol.parsePidObservations("$first\r$second\r$tailA", "A1").isEmpty())
        assertTrue(CamaroUdsProtocol.parsePidObservations("$first\r7E8 22 05 06 07 08 09", "A1").isEmpty())
        assertEquals((1..9).toList(),
            CamaroUdsProtocol.parsePidObservations("41A1010203040506070809", "A1").single().bytes)
        assertTrue(CamaroUdsProtocol.parsePidObservations("41A10102030405060708", "A1").isEmpty())
        val anonymous = CamaroUdsProtocol.parsePidObservations(
            "00B\r0: 41 A1 01 02 03 04\r1: 05 06 07 08 09", "A1").single()
        assertNull(anonymous.responder)
        assertEquals((1..9).toList(), anonymous.bytes)
        assertTrue(CamaroUdsProtocol.parsePidObservations("00B\r0: 41 A1 01 02 03 04", "A1").isEmpty())
    }

    @Test
    fun duplicatedContextRowsRemainEvidenceButCannotBecomeMeasurements() = runBlocking {
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            when (command) {
                "0100" -> "7E8 06 41 00 04 00 00 00"
                "0106" -> "7E8 04 41 06 80 90\r7E8 04 41 06 80 90"
                else -> "NO DATA"
            }
        })
        val report = engine.fullReadOnlyScan()
        val rows = report.mode01Reads.single { it.pid == 0x06 }.observations
        assertEquals(1, rows.size)
        assertEquals("7E8", rows.single().responder)
        assertEquals(listOf(0x80, 0x90), rows.single().bytes)
        assertFalse(rows.single().eligibleForDecode)
        assertEquals(0, rows.single().decodedValueCount)
        assertEquals(2, rows.single().wireRecordCount)
        assertTrue(report.liveData.none { it.pid == 0x06 })
        assertTrue(report.operatingContextsByResponder["7E8"]?.fuelTrims.orEmpty().isEmpty())
    }

    @Test
    fun conflictingRawResponsesRemainSeparateAndNeverBecomeValues() = runBlocking {
        val engine = Obd2FeatureEngine(ObdCommandChannel { command, _ ->
            when (command) {
                "0100" -> "7E8 06 41 00 08 00 00 00"
                "0105" -> "7E8 03 41 05 37\r7E8 03 41 05 FF"
                else -> "NO DATA"
            }
        })
        val report = engine.fullReadOnlyScan()
        val evidence = report.mode01Reads.single { it.pid == 5 }.observations
        assertEquals(setOf(listOf(0x37), listOf(0xFF)), evidence.map { it.bytes }.toSet())
        assertTrue(evidence.none { it.eligibleForDecode })
        assertTrue(report.liveData.none { it.pid == 5 })
        Unit
    }

    @Test fun fuelDiscoveryStopsAtTheLastRelevantSupportPage() = runBlocking {
        for (nextPage in listOf("00","01")) {
            val requests = mutableListOf<String>()
            val engine = Obd2FeatureEngine(ObdCommandChannel { command,_ ->
                requests += command
                when(command) {
                    "0100" -> "7E8 06 41 00 04 00 00 01"
                    "0120" -> "7E8 06 41 20 00 00 00 01"
                    "0140" -> "7E8 06 41 40 00 00 C0 $nextPage"
                    else -> error("Unnecessary fuel support page: $command")
                }
            },physicalElmHeaders=true)
            val result=engine.discoverFuelPidAvailability()
            assertEquals(listOf("0100","0120","0140"),requests)
            assertEquals(setOf(6,0x51,0x52),result.supported)
            assertEquals(result.supported,result.byResponder["7E8"])
            assertFalse(result.attributionIncomplete)
            assertEquals(if(nextPage=="01")0x61 else null,result.firstUnresolvedPid)
        }
    }

    @Test fun fuelDiscoveryPreservesEarlierPagesWhenTheRelevantContinuationFails() = runBlocking {
        val requests=mutableListOf<String>()
        val engine=Obd2FeatureEngine(ObdCommandChannel { command,_ ->
            requests += command
            when(command){
                "0100" -> "7E8 06 41 00 04 00 00 01"
                "0120" -> "7E8 03 7F 01 31"
                else -> error("Unexpected request $command")
            }
        },physicalElmHeaders=true)
        val result=engine.discoverFuelPidAvailability()
        assertEquals(listOf("0100","0120"),requests)
        assertEquals(setOf(6),result.supported)
        assertEquals(0x21,result.firstUnresolvedPid)
    }
}
