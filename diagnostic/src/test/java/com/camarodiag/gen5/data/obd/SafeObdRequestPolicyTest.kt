package com.camarodiag.gen5.data.obd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SafeObdRequestPolicyTest {
    @Test fun october2011Mode01DataIdentifiersHaveDeclaredWidths() {
        // J1979DA_201110 Appendix B, excluding the Mode 02 trigger and
        // availability pages (Appendix A). B131 reserves 95..97, 9A/9B, 9D..FF.
        val historical=(1..0x94).filter { it!=2&&it%32!=0 }+listOf(0x98,0x99,0x9C)
        assertEquals(146,historical.size)
        historical.forEach { pid ->
            val command="01%02X".format(java.util.Locale.ROOT,pid)
            val width=SafeObdRequestPolicy.expectedMode01DataBytes(pid)
            assertEquals(command,true,width!=null&&width>0)
            assertEquals(command,command,SafeObdRequestPolicy.parse(command)?.elmCommand)
        }
        assertNull(SafeObdRequestPolicy.parse("0102"))
        // Later, explicitly implemented editions (e.g. odometer A6) are
        // intentionally not removed by this historical regression.
    }

    @Test fun applicationDataValidationPreservesUnknownAndAbsentSignals() {
        assertTrue(SafeObdRequestPolicy.acceptsMode01Data(0x65,listOf(0,0)))
        assertFalse(SafeObdRequestPolicy.acceptsMode01Data(0x65,listOf(0,16)))
        assertTrue(SafeObdRequestPolicy.acceptsMode01Data(0xB1,List(6){0}))
        assertFalse(SafeObdRequestPolicy.acceptsMode01Data(0xB1,listOf(64,0,0,0,0,0)))
        assertTrue(SafeObdRequestPolicy.acceptsMode01Data(0xFF,listOf(0,255)))
        assertFalse(SafeObdRequestPolicy.acceptsMode01Data(0xFF,listOf(256)))
        assertFalse(SafeObdRequestPolicy.acceptsMode01Data(0xFF,emptyList()))
        assertFalse(SafeObdRequestPolicy.acceptsMode01Data(0xAE,List(4){0}))
        assertTrue(SafeObdRequestPolicy.acceptsMode01Data(0xAE,List(5){0}))
    }

    @Test fun consoleAdmissionFollowsAllKnownMultiSignalAndStatusDecoders() {
        for(pid in 1..255){
            val multiWidth = ObdJ1979MultiSignal.width(pid)
            val statusWidth = ObdJ1979Status.width(pid)
            val width = multiWidth ?: statusWidth ?: continue
            if (multiWidth != null && statusWidth != null) assertEquals(multiWidth,statusWidth)
            val command = "01%02X".format(java.util.Locale.ROOT,pid)
            val request = requireNotNull(SafeObdRequestPolicy.parse(command))
            for(first in 0..255){
                val data = List(width){ if(it==0) first else 0 }
                val accepted = (multiWidth==null || ObdJ1979MultiSignal.decodeData(pid,data)!=null) &&
                    (statusWidth==null || ObdJ1979Status.decodeData(pid,data)!=null)
                val pdu = "41%02X".format(java.util.Locale.ROOT,pid)+data.joinToString("") {
                    "%02X".format(java.util.Locale.ROOT,it)
                }
                assertEquals(pdu,accepted,SafeObdRequestPolicy.hasPositiveResponse(request,pdu))
            }
        }
    }

    @Test fun consoleRejectsMalformedStatusAndMixedRecordsWithoutRejectingAbsentSensors() {
        val fixtures = listOf(
            Triple("0165","41650101","41650110"),
            Triple("0170","417000000000000000000000","4170000000000000000000F0"),
            Triple("011E","411E00","411E02"),
            Triple("018F","418F00000000000000","418F00040000000000"),
            Triple("01C5","41C50000000000","41C50400000000")
        )
        for((command,valid,invalid) in fixtures){
            val request = requireNotNull(SafeObdRequestPolicy.parse(command))
            assertEquals(valid,true,SafeObdRequestPolicy.hasPositiveResponse(request,valid))
            assertEquals(invalid,false,SafeObdRequestPolicy.hasPositiveResponse(request,invalid))
        }
    }

    @Test fun consoleRejectsPhysicallyImpossibleFrictionTorque() {
        val request=SafeObdRequestPolicy.parse("018E")!!
        for(raw in 0..255){
            val pdu="418E%02X".format(java.util.Locale.ROOT,raw)
            assertEquals(pdu,raw>=125,SafeObdRequestPolicy.hasPositiveResponse(request,pdu))
        }
        assertEquals(false,SafeObdRequestPolicy.hasPositiveResponse(request,"418E7D00"))
    }

    @Test
    fun acceptsWhitelistedMode01RequestsAndNormalizesSpacing() {
        val request = SafeObdRequestPolicy.parse("01 0C")
        assertEquals(0x01, request?.service)
        assertEquals(0x0C, request?.parameter)
        assertEquals("010C", request?.elmCommand)
    }

    @Test
    fun acceptsWhitelistedMode09VehicleInformationRequests() {
        assertEquals("0902", SafeObdRequestPolicy.parse("0x09 0x02")?.elmCommand)
        assertEquals("0904", SafeObdRequestPolicy.parse("0904")?.elmCommand)
        assertEquals("0906", SafeObdRequestPolicy.parse("09 06")?.elmCommand)
        assertEquals("090A", SafeObdRequestPolicy.parse("09 0A")?.elmCommand)
    }

    @Test
    fun acceptsOnlyParameterlessReadOnlyDtcServices() {
        listOf("03", "07", "0A").forEach { command ->
            val request = SafeObdRequestPolicy.parse(command)
            assertEquals(command.toInt(16), request?.service)
            assertEquals(null, request?.parameter)
            assertEquals(command, request?.elmCommand)
        }
        assertEquals("03", SafeObdRequestPolicy.parse("0x03")?.elmCommand)
    }

    @Test
    fun rejectsParameterizedDtcCommandsAndClearCodesService() {
        assertNull(SafeObdRequestPolicy.parse("03 01"))
        assertNull(SafeObdRequestPolicy.parse("04"))
        assertNull(SafeObdRequestPolicy.parse("04 00"))
    }

    @Test
    fun rejectsUdsWriteSecurityAndRoutineServices() {
        assertNull(SafeObdRequestPolicy.parse("2E F190"))
        assertNull(SafeObdRequestPolicy.parse("27 01"))
        assertNull(SafeObdRequestPolicy.parse("31 01"))
        assertNull(SafeObdRequestPolicy.parse("34 00"))
    }

    @Test
    fun rejectsUnknownPidsAndArbitraryCanFrames() {
        assertNull(SafeObdRequestPolicy.parse("01 FF"))
        assertNull(SafeObdRequestPolicy.parse("7E0 01 0C"))
        assertNull(SafeObdRequestPolicy.parse("7E0"))
        assertNull(SafeObdRequestPolicy.parse("01 0C 00"))
    }

    @Test
    fun rejectsOversizedInputBeforeParsing() {
        assertNull(SafeObdRequestPolicy.parse("01" + " ".repeat(31) + "0C"))
    }

    @Test
    fun rejectsMalformedAndEmptyInput() {
        assertNull(SafeObdRequestPolicy.parse(""))
        assertNull(SafeObdRequestPolicy.parse("hello"))
        assertNull(SafeObdRequestPolicy.parse("0xGG 0x0C"))
    }

    @Test
    fun rejectsMisplacedOrRepeatedHexPrefixes() {
        assertNull(SafeObdRequestPolicy.parse("0x0x010C"))
        assertNull(SafeObdRequestPolicy.parse("010xC"))
        assertNull(SafeObdRequestPolicy.parse("0x01 0x0x0C"))
        assertNull(SafeObdRequestPolicy.parse("01:0C"))
    }

    @Test
    fun rejectsNonAsciiHexDigits() {
        assertNull(SafeObdRequestPolicy.parse("０１ ０Ｃ"))
        assertNull(SafeObdRequestPolicy.parse("٠١ ٠C"))
    }

    @Test
    fun acceptsOnlyOnePairRegardlessOfWhitespace() {
        assertEquals("010C", SafeObdRequestPolicy.parse("  01   0c  ")?.elmCommand)
        assertNull(SafeObdRequestPolicy.parse("01\t0C extra"))
    }
    @Test
    fun acceptsReadOnlyPidsExposedByLiveVehicleTelemetryIncludingEthanol() {
        val livePids = listOf(
            0x04, 0x05, 0x06, 0x07, 0x08, 0x09, 0x0A, 0x0B,
            0x0C, 0x0D, 0x0E, 0x0F, 0x10, 0x11,
            0x14, 0x15, 0x16, 0x17, 0x24, 0x25, 0x34, 0x35,
            0x42, 0x43, 0x44, 0x45, 0x46, 0x47, 0x48, 0x49,
            0x4A, 0x4B, 0x4C, 0x52
        )
        for (pid in livePids) {
            val command = "01%02X".format(java.util.Locale.ROOT, pid)
            assertEquals(command, SafeObdRequestPolicy.parse(command)?.elmCommand)
            assertEquals(pid, SafeObdRequestPolicy.parse(command)?.parameter)
        }
    }

    @Test
    fun allowingEthanolReadingDoesNotPermitDestructiveServices() {
        assertEquals("0152", SafeObdRequestPolicy.parse("01 52")?.elmCommand)
        for (command in listOf("04", "14", "2E", "27", "31", "34", "36", "3D", "85", "10 03")) {
            assertNull(SafeObdRequestPolicy.parse(command))
        }
    }

    @Test
    fun positiveResponsesAcceptCompactSpacedAndPhysicalHeaderFormats() {
        val request = requireNotNull(SafeObdRequestPolicy.parse("0152"))
        for (response in listOf("41 52 80", "415280", "7E8 41 52 80",
            "7E8 03 41 52 80", "7E8 03 41 52 80 00 00", "18DAF110 41 52 80")) {
            assertEquals(response, true, SafeObdRequestPolicy.hasPositiveResponse(request, response))
        }
        val dtc = requireNotNull(SafeObdRequestPolicy.parse("03"))
        assertEquals(true, SafeObdRequestPolicy.hasPositiveResponse(dtc, "43 00"))
        assertEquals(true, SafeObdRequestPolicy.hasPositiveResponse(dtc, "4300"))
        assertEquals(true, SafeObdRequestPolicy.hasPositiveResponse(dtc, "43 01 03 00"))
        assertEquals(true, SafeObdRequestPolicy.hasPositiveResponse(dtc, "43 01 71 00 00"))
        assertEquals(false, SafeObdRequestPolicy.hasPositiveResponse(dtc, "43 01 71"))
        for (invalid in listOf("43 FF", "43 01 03", "43 01 00 00", "43 00 03 00")) {
            assertEquals(invalid, false, SafeObdRequestPolicy.hasPositiveResponse(dtc, invalid))
        }
        val vin = requireNotNull(SafeObdRequestPolicy.parse("0902"))
        val completeVin = "49 02 01 " +
            "1G1FA1RXXR0123456".toByteArray(Charsets.US_ASCII).joinToString(" ") {
                "%02X".format(java.util.Locale.ROOT, it.toInt() and 0xFF)
            }
        assertEquals(true, SafeObdRequestPolicy.hasPositiveResponse(vin, completeVin))
        assertEquals(false, SafeObdRequestPolicy.hasPositiveResponse(vin, "49 02 01 31"))
    }

    @Test
    fun commandEchoAdapterAcknowledgementAndNegativeReplyNeverCountAsSuccess() {
        val request = requireNotNull(SafeObdRequestPolicy.parse("0152"))
        for (response in listOf("0152", "OK", "NO DATA", "7F 01 11",
            "41 53 80", "41 52", "41 52 80 00",
            "7E8 05 41 52 80", "7E8 02 41 52 80",
            "SEARCHING...", "7E0 41 52 80",
            "41 52 80 0", "")) {
            assertEquals(response, false, SafeObdRequestPolicy.hasPositiveResponse(request, response))
        }
    }

    @Test
    fun aMatchingNegativeEcuReplyRemainsReceivedTrafficButNotSuccess() {
        val request = requireNotNull(SafeObdRequestPolicy.parse("0152"))
        for (reply in listOf("7F 01 11", "7F0111", "7E8 7F 01 11",
            "7E8 03 7F 01 11", "7E8 03 7F 01 11 00 00", "18DAF110 7F0111")) {
            assertEquals(reply, true, SafeObdRequestPolicy.hasNegativeResponse(request, reply))
            assertEquals(reply, false, SafeObdRequestPolicy.hasPositiveResponse(request, reply))
        }
    }

    @Test
    fun unrelatedNegativeAndAdapterErrorsAreNotAttributedToEcu() {
        val request = requireNotNull(SafeObdRequestPolicy.parse("0152"))
        for (reply in listOf("7F 09 11", "7F 01", "7F 01 00", "7F 01 78", "7F 01 11 00",
            "7E0 7F 01 11", "7E8 03 7F 01 11 FF", "NO DATA", "OK", "41 52 80")) {
            assertEquals(reply, false, SafeObdRequestPolicy.hasNegativeResponse(request, reply))
        }
    }

    @Test
    fun conflictingPositiveAndNegativeLinesCannotConfirmConsoleSuccess() {
        val request = requireNotNull(SafeObdRequestPolicy.parse("0152"))
        val mixed = "41 52 80\n7F 01 11"
        assertEquals(true, SafeObdRequestPolicy.hasPositiveResponse(request, mixed))
        assertEquals(true, SafeObdRequestPolicy.hasNegativeResponse(request, mixed))
        assertEquals(false, SafeObdRequestPolicy.hasUnambiguousPositiveResponse(request, mixed))
        assertEquals(true, SafeObdRequestPolicy.hasUnambiguousPositiveResponse(request, "41 52 80"))
    }

    @Test
    fun fuelTrimAcceptsOneOrTwoBytesButNeverPromotesExtraOrTruncatedRecords() {
        for (pid in listOf(0x06, 0x07, 0x08, 0x09, 0x55, 0x56, 0x57, 0x58)) {
            val command = "01%02X".format(java.util.Locale.ROOT, pid)
            val echo = "41%02X".format(java.util.Locale.ROOT, pid)
            val request = SafeObdRequestPolicy.parse(command)
            if (request != null) {
                assertEquals(command, true,
                    SafeObdRequestPolicy.hasPositiveResponse(request, echo + "80"))
                assertEquals(command, true,
                    SafeObdRequestPolicy.hasPositiveResponse(request, echo + "8090"))
                assertEquals(command, false,
                    SafeObdRequestPolicy.hasPositiveResponse(request, echo + "809001"))
                assertEquals(command, false,
                    SafeObdRequestPolicy.hasPositiveResponse(request, echo))
            }
            assertEquals(command, true, SafeObdRequestPolicy.validMode01DataWidth(pid, 1))
            assertEquals(command, true, SafeObdRequestPolicy.validMode01DataWidth(pid, 2))
            assertEquals(command, false, SafeObdRequestPolicy.validMode01DataWidth(pid, 3))
        }
        assertEquals(false, SafeObdRequestPolicy.validMode01DataWidth(0x0C, 1))
        assertEquals(true, SafeObdRequestPolicy.validMode01DataWidth(0x0C, 2))
        assertEquals(false, SafeObdRequestPolicy.validMode01DataWidth(0x0C, 3))
    }

    @Test
    fun configurationAndEvapPressureReadsRequireTheirDocumentedWidths() {
        for ((pid, count) in listOf(0x4F to 4,0x50 to 4,0x53 to 2,0x54 to 2)) {
            val request = requireNotNull(SafeObdRequestPolicy.parse("01%02X".format(pid)))
            val echo = "41%02X".format(pid)
            assertEquals(true, SafeObdRequestPolicy.hasPositiveResponse(request,echo+"00".repeat(count)))
            for (invalid in listOf(count-1,count+1)) {
                assertEquals(false,SafeObdRequestPolicy.acceptsMode01DataWidth(pid,invalid))
                assertEquals(false,SafeObdRequestPolicy.hasPositiveResponse(request,echo+"00".repeat(invalid)))
            }
        }
        assertNull(SafeObdRequestPolicy.parse("0801"))
        assertNull(SafeObdRequestPolicy.parse("04"))
    }

    @Test
    fun liveMode01ReadRequiresTheExactSaePayloadLength() {
        val cases = listOf(
            Triple("010C", "41 0C 1A F8", "41 0C 1A"),
            Triple("0110", "41 10 00 64", "41 10 64"),
            Triple("0105", "41 05 5B", "41 05 5B 00"),
            Triple("0152", "41 52 80", "41 52 80 00"),
            Triple("0140", "41 40 00 00 40 00", "41 40 00 00 40"),
            Triple("0124", "41 24 00 01 02 03", "41 24 00 01"),
            Triple("0144", "41 44 80 00", "41 44 80"),
            Triple("0114", "41 14 80 80", "41 14 80")
        )
        for ((command, valid, invalid) in cases) {
            val request = requireNotNull(SafeObdRequestPolicy.parse(command))
            assertEquals(command, true, SafeObdRequestPolicy.hasPositiveResponse(request, valid))
            assertEquals(command, false, SafeObdRequestPolicy.hasPositiveResponse(request, invalid))
        }
    }

    @Test
    fun allNativeCategoricalJ1979DefinitionsAreReachableFromReadOnlyConsole() {
        val categorical=listOf(
            0x03,0x12,0x13,0x1C,0x1D,0x1E,0x51,0x70,0x71,
            0x7D,0x7E,0x8B,0x8F,0x90,0x91,0x92,0x94
        )
        for (pid in categorical) {
            val command="01%02X".format(java.util.Locale.ROOT,pid)
            val request=SafeObdRequestPolicy.parse(command)
            assertEquals(command,command,request?.elmCommand)
            assertEquals(command,ObdJ1979Status.width(pid),
                SafeObdRequestPolicy.expectedMode01DataBytes(pid))
        }
        // Already native decoded, now a positive console read can be verified.
        val obd=requireNotNull(SafeObdRequestPolicy.parse("011C"))
        assertEquals(true,SafeObdRequestPolicy.hasPositiveResponse(obd,"41 1C 03"))
        assertEquals(false,SafeObdRequestPolicy.hasPositiveResponse(obd,"41 1C 03 04"))
        val fuel=requireNotNull(SafeObdRequestPolicy.parse("0103"))
        assertEquals(true,SafeObdRequestPolicy.hasPositiveResponse(fuel,"41 03 02 04"))
        assertEquals(false,SafeObdRequestPolicy.hasPositiveResponse(fuel,"41 03 02"))
        assertNull(SafeObdRequestPolicy.parse("04"))
        assertNull(SafeObdRequestPolicy.parse("08"))
        assertNull(SafeObdRequestPolicy.parse("2E F190"))
    }

    @Test
    fun secondaryFuelTrimsAreAccessibleButNeverAuthorizeMutatingServices() {
        for (pid in 0x55..0x58) {
            val request=requireNotNull(SafeObdRequestPolicy.parse("01%02X".format(java.util.Locale.ROOT,pid)))
            val echo="41%02X".format(java.util.Locale.ROOT,pid)
            assertEquals(true,SafeObdRequestPolicy.hasPositiveResponse(request,echo+"80"))
            assertEquals(true,SafeObdRequestPolicy.hasPositiveResponse(request,echo+"8090"))
            assertEquals(false,SafeObdRequestPolicy.hasPositiveResponse(request,echo+"8090FF"))
        }
        assertNull(SafeObdRequestPolicy.parse("04"))
    }

    @Test
    fun allNativeMode01WidthsAreReachableWithoutAllowingUnknownOrMutatingRequests() {
        for (pid in 0..255) {
            val command = "01%02X".format(java.util.Locale.ROOT,pid)
            val width = SafeObdRequestPolicy.expectedMode01DataBytes(pid)
            val request = SafeObdRequestPolicy.parse(command)
            assertEquals(command,width != null,request != null)
            if (request != null && width != null) {
                val echo = "41%02X".format(java.util.Locale.ROOT,pid)
                // An exact width is necessary but does not guarantee that
                // all-zero content satisfies the native semantic decoder.
                val zeroData=List(width){0}
                assertEquals(command,SafeObdRequestPolicy.acceptsMode01Data(pid,zeroData),
                    SafeObdRequestPolicy.hasPositiveResponse(request,echo+"00".repeat(width)))
                assertEquals(command,false,SafeObdRequestPolicy.hasPositiveResponse(request,echo+"00".repeat(width+2)))
            }
        }
        for (command in listOf("01FF","04","0801","2EF190","3101"))
            assertNull(SafeObdRequestPolicy.parse(command))
    }

    @Test
    fun segmentedMode01RepliesAreReassembledWithoutBorrowingOtherEcuFrames() {
        val request = requireNotNull(SafeObdRequestPolicy.parse("0170"))
        val first = "7E8 10 0C 41 70 01 00 20 00"
        val last = "7E8 21 00 00 00 00 00 00"
        val complete = "$first\n$last"
        assertEquals(true,SafeObdRequestPolicy.hasPositiveResponse(request,complete))
        assertEquals(true,SafeObdRequestPolicy.hasPositiveResponse(request,complete,"7E8"))
        assertEquals(false,SafeObdRequestPolicy.hasPositiveResponse(request,complete,"7E9"))
        for (invalid in listOf(first, "$first\n"+last.replace("7E8","7E9"),
            "$first\n"+last.replace("21","22"), "$first\n"+last.dropLast(3))) {
            assertEquals(invalid,false,SafeObdRequestPolicy.hasPositiveResponse(request,invalid))
        }
        val numbered = "00C\n0: 417001002000\n1: 000000000000"
        assertEquals(true,SafeObdRequestPolicy.hasPositiveResponse(request,numbered))
        assertEquals(false,SafeObdRequestPolicy.hasPositiveResponse(request,numbered,"7E8"))
        assertEquals(false,SafeObdRequestPolicy.hasPositiveResponse(request,numbered.dropLast(2)))
    }

    @Test
    fun segmentedDtcConsoleRequiresCompleteCountedRecordsFromSelectedEcu() {
        for (service in listOf(3,7,10)) {
            val request = requireNotNull(SafeObdRequestPolicy.parse("%02X".format(service)))
            val positive = "%02X".format(service+0x40)
            val first = "7E8 10 08 $positive 03 01 71 03 00"
            val last = "7E8 21 01 33"
            val complete = "$first\n$last"
            assertEquals(true,SafeObdRequestPolicy.hasPositiveResponse(request,complete))
            assertEquals(true,SafeObdRequestPolicy.hasPositiveResponse(request,complete,"7E8"))
            assertEquals(false,SafeObdRequestPolicy.hasPositiveResponse(request,complete,"7E9"))
            for (invalid in listOf(first,"$first\n"+last.replace("7E8","7E9"),
                "$first\n"+last.replace("21","22"),
                complete.replace("$positive 03","$positive 04"),
                "$complete\n7E9 03 7F %02X 11".format(service))) {
                assertEquals(invalid,false,SafeObdRequestPolicy.hasPositiveResponse(request,invalid))
            }
        }
    }

    @Test fun addressedDtcNegativeResponsesRetainIndependentTerminalEvidence() {
        for(service in listOf(3,7,10)) {
            val request=requireNotNull(SafeObdRequestPolicy.parse("%02X".format(service)))
            val hex="%02X".format(service)
            val positive="%02X".format(service+0x40)
            for(source in listOf("7E8","18DAF110")) {
                val nrc="$source 7F $hex 11"
                for(raw in listOf(nrc,"$nrc>","$source 03 7F $hex 11",
                    "$source 04 03 7F $hex 11",
                    "$source 4 03 7F $hex 11",
                    "$source 3 7F $hex 11",
                    "$source 03 7F $hex 11 00 00 00 00",
                    "$source ${positive}00 $nrc",
                    "$source ${positive}00\r$nrc")) {
                    assertTrue(raw,SafeObdRequestPolicy.hasNegativeResponse(request,raw,source))
                    assertEquals(SafeObdRequestPolicy.ReadResponseKind.NEGATIVE_ECU,
                        SafeObdRequestPolicy.classifyResponse(request,raw))
                    assertFalse(SafeObdRequestPolicy.hasUnambiguousPositiveResponse(request,raw))
                    assertFalse(SafeObdRequestPolicy.hasNegativeResponse(request,raw,"7E9"))
                }
                for(raw in listOf("$source 7F $hex 00","$source 7F $hex 78",
                    "$source 7F 09 11","$source 7F $hex",
                    "$source 03 7F $hex 11 FF",
                    "$source 7F $hex 11 00")) {
                    assertFalse(raw,SafeObdRequestPolicy.hasNegativeResponse(request,raw,source))
                }
            }
        }
    }

    @Test fun addressedDtcConsoleNeverUsesLegacyFallbackOrHidesConflicts() {
        for(service in listOf(3,7,10)) {
            val request=requireNotNull(SafeObdRequestPolicy.parse("%02X".format(service)))
            val positive="%02X".format(service+0x40)
            for(source in listOf("7E8","18DAF110")) {
                val zero="$source ${positive}00"
                val one="$source ${positive}010171"
                val pci="$source 04 $positive 01 01 71"
                val nrc="$source 03 7F %02X 11".format(service)
                for(valid in listOf(zero,one,pci,"$one\n$pci", "$one\r>"))
                    assertTrue(valid,SafeObdRequestPolicy.hasPositiveResponse(request,valid,source))
                for(invalid in listOf("$source ${positive}01710000",
                    "$source ${positive}020171", "$source ${positive}010000",
                    "$zero\n$one", "$one\n$nrc", "$one\n$source ${positive}01",
                    "$source 04 $positive 01 01 71 FF"))
                    assertFalse(invalid,SafeObdRequestPolicy.hasPositiveResponse(request,invalid,source))
            }
            val mixed="7E8 ${positive}010171\n7E9 ${positive}00"
            assertTrue(SafeObdRequestPolicy.hasPositiveResponse(request,mixed))
            val partial=mixed.replace("7E9 ${positive}00","7E9 ${positive}01")
            assertFalse(SafeObdRequestPolicy.hasPositiveResponse(request,partial))
            assertTrue(SafeObdRequestPolicy.hasPositiveResponse(request,partial,"7E8"))
            assertFalse(SafeObdRequestPolicy.hasPositiveResponse(request,partial,"7E9"))
        }
        // Anonymous historical ELM legacy compatibility is unchanged.
        assertTrue(SafeObdRequestPolicy.hasPositiveResponse(
            requireNotNull(SafeObdRequestPolicy.parse("03")),"43 01 71 00 00"))
    }

    @Test fun addressedMode01ShortRecordsCannotHideMalformedSameSourceEvidence() {
        val request=requireNotNull(SafeObdRequestPolicy.parse("010C"))
        for(source in listOf("7E8","18DAF110")){
            val good="$source 04 41 0C 0C 80"
            val next="$source 04 41 0C 0C 84"
            val direct="$source 41 0C 0C 80"
            for(raw in listOf(good,direct,"$good>","010C\r$good\r>",
                "$good\n$next","$direct\n$good")){
                assertTrue(raw,SafeObdRequestPolicy.hasPositiveResponse(request,raw,source))
            }
            for(bad in listOf("$source 03 41 0C 0C",
                "$source 04 41 0D 00 00","$source 03 7F 01 11",
                "$source 03 7F 01 78","$source 04 41 0C 0C 80 FF")){
                for(raw in listOf("$good\n$bad","$bad\n$good")){
                    assertFalse(raw,SafeObdRequestPolicy.hasPositiveResponse(request,raw,source))
                    assertFalse(raw,SafeObdRequestPolicy.hasPositiveResponse(request,raw))
                    assertTrue(raw,SafeObdRequestPolicy.hasPositiveResponse(request,
                        "$raw\n7E9 04 41 0C 0C 80"))
                    assertFalse(raw,SafeObdRequestPolicy.hasPositiveResponse(request,
                        "$raw\n7E9 04 41 0C 0C 80",source))
                }
            }
        }
        assertFalse(SafeObdRequestPolicy.hasPositiveResponse(request,
            "7E8 04 41 0C 0C 80\n410C0C80","7E8"))
        assertTrue(SafeObdRequestPolicy.hasNegativeResponse(request,"7E8 03 7F 01 11>","7E8"))
    }

    @Test fun mixedPhysicalConsoleFramesRespectLengthPaddingAndSource() {
        val request=requireNotNull(SafeObdRequestPolicy.parse("0194"))
        val direct="4194"+"00".repeat(12)
        val first="7E8 10 0E 41 94 00 00 00 00"
        val middle="7E8 21 00 00 00 00 00 00 00"
        val last="7E8 22 00"
        val good="$first\n$middle\n$last"
        for (tail in listOf(last,"$last 00","$last FF FF FF FF FF FF")) {
            assertTrue(tail,SafeObdRequestPolicy.hasPositiveResponse(request,"$first\n$middle\n$tail","7E8"))
        }
        for (tail in listOf("$last FF","$last 00 FF","7E8 23 00")) {
            assertFalse(tail,SafeObdRequestPolicy.hasPositiveResponse(request,"$first\n$middle\n$tail","7E8"))
        }
        assertTrue(SafeObdRequestPolicy.hasPositiveResponse(request,"$good\n7E9 $direct","7E9"))
        assertTrue(SafeObdRequestPolicy.hasPositiveResponse(request,"$good\n7E8 $direct","7E8"))
        assertFalse(SafeObdRequestPolicy.hasPositiveResponse(request,"$first\n7E8 $direct\n$middle\n$last","7E8"))
        assertFalse(SafeObdRequestPolicy.hasPositiveResponse(request,"$good\n7E8 7F 01 11","7E8"))
        assertTrue(SafeObdRequestPolicy.hasPositiveResponse(request,"$first $middle $last","7E8"))
        val short=requireNotNull(SafeObdRequestPolicy.parse("010C"))
        assertTrue(SafeObdRequestPolicy.hasPositiveResponse(short,
            "7E8 04 41 0C 0C 80 7E9 04 41 0C 0C 84","7E8"))
        assertFalse(SafeObdRequestPolicy.hasPositiveResponse(short,
            "7E8 04 41 0C 0C 80 7E8 03 7F 01 11","7E8"))
        val info=requireNotNull(SafeObdRequestPolicy.parse("0910"))
        assertTrue(SafeObdRequestPolicy.hasPositiveResponse(info,
            "7E8 49 10 01 01 7E9 49 10 01 02","7E8"))
        assertFalse(SafeObdRequestPolicy.hasPositiveResponse(info,
            "7E8 49 10 01 01 7E8 49 10 01 02","7E8"))
    }

    @Test fun mode01ReadinessAdmissionPreservesMilAndDtcCount() {
        val request = requireNotNull(SafeObdRequestPolicy.parse("0101"))
        fun check(data: List<Int>, expected: Boolean) {
            assertEquals(expected,ObdJ1979OperatingContext.validReadiness(data))
            assertEquals(expected,SafeObdRequestPolicy.acceptsMode01Data(0x01,data))
            val pdu = "4101" + data.joinToString(""){ "%02X".format(it) }
            assertEquals(pdu,expected,SafeObdRequestPolicy.hasPositiveResponse(request,pdu))
        }
        for (value in 0..255) {
            check(listOf(value,0,0,0),true)
            check(listOf(0,value,0,0),value and 0x80 == 0)
            for (b in listOf(0,8)) {
                val reserved = if(b==8) 0x14 else 0x10
                check(listOf(0,b,value,0),value and reserved == 0)
                check(listOf(0,b,0,value),value and reserved == 0)
            }
        }
        assertFalse(ObdJ1979OperatingContext.validReadiness(listOf(0,0,0)))
        assertFalse(ObdJ1979OperatingContext.validReadiness(listOf(256,0,0,0)))
    }

    @Test fun mode01CurrentCycleAdmissionRespectsReservedBits() {
        val request = requireNotNull(SafeObdRequestPolicy.parse("0141"))
        fun check(data: List<Int>, expected: Boolean) {
            assertEquals(expected,SafeObdRequestPolicy.acceptsMode01Data(0x41,data))
            val pdu = "4141" + data.joinToString(""){ "%02X".format(it) }
            assertEquals(pdu,expected,SafeObdRequestPolicy.hasPositiveResponse(request,pdu))
        }
        for (value in 0..255) {
            check(listOf(value,0,0,0),value==0)
            check(listOf(0,value,0,0),value and 0x80 == 0)
            for (compression in listOf(false,true)) {
                val b = if(compression) 8 else 0
                val reserved = if(compression) 0x14 else 0x10
                check(listOf(0,b,value,0),value and reserved == 0)
                check(listOf(0,b,0,value),value and reserved == 0)
            }
        }
        assertFalse(requireNotNull(ObdJ1979OperatingContext.decodeCycle(listOf(0,0,0,0),null)).supportVerified)
    }

    @Test fun mode01ScalingConfigurationUsesSharedSemanticAdmission() {
        val request50 = requireNotNull(SafeObdRequestPolicy.parse("0150"))
        val request4f = requireNotNull(SafeObdRequestPolicy.parse("014F"))
        for (value in 0..255) {
            assertTrue(SafeObdRequestPolicy.acceptsMode01Data(0x50,listOf(value,0,0,0)))
            assertTrue(SafeObdRequestPolicy.hasPositiveResponse(request50,"4150%02X000000".format(value)))
            for (position in 1..3) {
                val data = MutableList(4){0}.apply { this[position]=value }
                val hex = data.joinToString(""){ "%02X".format(it) }
                assertEquals(value==0,SafeObdRequestPolicy.acceptsMode01Data(0x50,data))
                assertEquals(value==0,SafeObdRequestPolicy.hasPositiveResponse(request50,"4150"+hex))
                assertTrue(SafeObdRequestPolicy.acceptsMode01Data(0x4F,data))
                assertTrue(SafeObdRequestPolicy.hasPositiveResponse(request4f,"414F"+hex))
            }
        }
    }

    @Test fun mode01TerminalPageAdmissionIsShared() {
        for (base in 0..0xE0 step 0x20) {
            val request = requireNotNull(SafeObdRequestPolicy.parse("01%02X".format(base)))
            for (last in 0..255) {
                val expected = base != 0xE0 || last and 1 == 0
                val data = listOf(0x80, 0, 0, last)
                assertEquals(expected, SafeObdRequestPolicy.acceptsMode01Data(base,data))
                assertEquals(expected, SafeObdRequestPolicy.hasPositiveResponse(request,
                    "41%02X800000%02X".format(base,last)))
            }
        }
        assertFalse(SafeObdRequestPolicy.acceptsMode01Data(0xE0,emptyList()))
    }

    @Test
    fun mode09SupportPagesRequireExactWidthAndTerminalPage() {
        for (base in 0..0xE0 step 0x20) {
            val request = requireNotNull(SafeObdRequestPolicy.parse("09%02X".format(base)))
            val echo = "49%02X".format(base)
            assertEquals(true,SafeObdRequestPolicy.hasPositiveResponse(request,echo+"00000000"))
            assertEquals(false,SafeObdRequestPolicy.hasPositiveResponse(request,echo+"000000"))
            assertEquals(base!=0xE0,SafeObdRequestPolicy.hasPositiveResponse(request,echo+"00000001"))
        }
        val terminal = requireNotNull(SafeObdRequestPolicy.parse("01E0"))
        assertEquals(false,SafeObdRequestPolicy.hasPositiveResponse(terminal,"41E000000001"))
    }

    @Test
    fun allWhitelistedMode01PidsHaveAnExplicitPayloadLength() {
        for (pid in 0..255) {
            val command = "01%02X".format(java.util.Locale.ROOT, pid)
            val request = SafeObdRequestPolicy.parse(command) ?: continue
            assertEquals(command, 0x01, request.service)
            assertEquals(command, true, SafeObdRequestPolicy.expectedMode01DataBytes(pid) != null)
        }
    }

    @Test
    fun physicalEcuNameReadRequiresMatchingMode09Pid() {
        val name = requireNotNull(SafeObdRequestPolicy.parse("090A"))
        val encodedName = ("ECM1-" + "Powertrain".padEnd(15, '\u0000')).toByteArray(Charsets.US_ASCII)
            .joinToString(" ") { "%02X".format(java.util.Locale.ROOT, it.toInt() and 0xFF) }
        assertEquals(true, SafeObdRequestPolicy.hasPositiveResponse(
            name, "49 0A 01 $encodedName"))
        assertEquals(false, SafeObdRequestPolicy.hasPositiveResponse(name, "49 0A 01 45 43 4D"))
        assertEquals(false, SafeObdRequestPolicy.hasPositiveResponse(name, "49 04 01 45 43 4D"))
        assertEquals(false, SafeObdRequestPolicy.hasPositiveResponse(name, "7F 09 12"))
        assertEquals(true, SafeObdRequestPolicy.hasNegativeResponse(name, "7F 09 12"))
    }

    @Test
    fun extendedMode09ReadOnlyInfoTypesUseNativeBoundedDecoder() {
        val allowed=listOf(0x08,0x0B,0x0D,0x0F)
        for (type in allowed) {
            assertEquals("09%02X".format(java.util.Locale.ROOT,type),
                SafeObdRequestPolicy.parse("09%02X".format(java.util.Locale.ROOT,type))?.elmCommand)
        }
        fun hex(data:List<Int>)=data.joinToString("") { "%02X".format(java.util.Locale.ROOT,it) }
        fun vector(type:Int,count:Int)=listOf(0x49,type,count)+List(count*2){0}
        val spark=requireNotNull(SafeObdRequestPolicy.parse("0908"))
        val diesel=requireNotNull(SafeObdRequestPolicy.parse("090B"))
        assertEquals(true,SafeObdRequestPolicy.hasPositiveResponse(
            spark,hex(vector(8,16))))
        assertEquals(true,SafeObdRequestPolicy.hasPositiveResponse(
            diesel,hex(vector(11,18))))
        assertEquals(false,SafeObdRequestPolicy.hasPositiveResponse(
            spark,hex(vector(8,18))))
        assertEquals(false,SafeObdRequestPolicy.hasPositiveResponse(
            diesel,hex(vector(11,20))))
        assertEquals(false,SafeObdRequestPolicy.hasPositiveResponse(
            spark,hex(vector(8,16).dropLast(1))))
        assertEquals(false,SafeObdRequestPolicy.hasPositiveResponse(
            spark,hex(vector(11,16))))

        val id=listOf(0x49,0x0D,1)+List(11){0}+"SER123".map(Char::code)
        val serial=requireNotNull(SafeObdRequestPolicy.parse("090D"))
        val other=requireNotNull(SafeObdRequestPolicy.parse("090F"))
        assertEquals(true,SafeObdRequestPolicy.hasPositiveResponse(serial,hex(id)))
        assertEquals(true,SafeObdRequestPolicy.hasPositiveResponse(
            other,hex(id.toMutableList().also { it[1]=0x0F })))
        assertEquals(false,SafeObdRequestPolicy.hasPositiveResponse(
            serial,hex(id.dropLast(1))))
        assertEquals(false,SafeObdRequestPolicy.hasPositiveResponse(
            serial,hex(id.toMutableList().also { it[2]=2 })))
        assertEquals(false,SafeObdRequestPolicy.hasPositiveResponse(
            serial,hex(id.toMutableList().also { it[4]=0x1F })))
        assertNull(SafeObdRequestPolicy.parse("0909"))
        assertNull(SafeObdRequestPolicy.parse("04"))
        assertNull(SafeObdRequestPolicy.parse("08"))
    }

    @Test
    fun consoleUsesStrictMode09IdentityDecoder() {
        fun hex(text: String) = text.encodeToByteArray().joinToString("") {
            "%02X".format(java.util.Locale.ROOT,it.toInt() and 255)
        }
        val name = requireNotNull(SafeObdRequestPolicy.parse("090A"))
        val good = hex("ECM\u0000-" + "Powertrain".padEnd(15,'\u0000'))
        assertEquals(true, SafeObdRequestPolicy.hasPositiveResponse(name,"490A01"+good))
        for (invalid in listOf(
            "490A02"+good+good,
            "490A01"+hex("ECM1/"+"Powertrain".padEnd(15,'\u0000')),
            "490A01"+hex("ECM1-"+" ".repeat(15))
        )) assertEquals(invalid,false,SafeObdRequestPolicy.hasPositiveResponse(name,invalid))
        val calid=requireNotNull(SafeObdRequestPolicy.parse("0904"))
        assertEquals(false,SafeObdRequestPolicy.hasPositiveResponse(calid,
            "490401"+hex("\u0000"+"CALID".padEnd(15,'\u0000'))))
        val cvn=requireNotNull(SafeObdRequestPolicy.parse("0906"))
        assertEquals(true,SafeObdRequestPolicy.hasPositiveResponse(cvn,"4906FF"+"00".repeat(255*4)))
        val numbered="007\r0: 490601010203\r1: 04"
        assertEquals(true,SafeObdRequestPolicy.hasPositiveResponse(cvn,numbered))
        assertEquals(false,SafeObdRequestPolicy.hasPositiveResponse(cvn,numbered+"\r7F0911"))
        assertEquals(false,SafeObdRequestPolicy.hasPositiveResponse(cvn,numbered+"\r490600"))
    }

    @Test
    fun mode09ConsoleRequiresAgreementOfAllUnscopedPhysicalVins() {
        val request=requireNotNull(SafeObdRequestPolicy.parse("0902"))
        val vin="1G1FA1RXXR0123456"
        val different="1G1FA1RXXR0123457"
        fun bytes(value:String)=listOf(0x49,2,1)+value.map(Char::code)
        fun hex(data:List<Int>)=data.joinToString(" ") { "%02X".format(it) }
        fun direct(address:String,value:String)=listOf(address+" "+hex(bytes(value)))
        fun segmented(address:String,value:String):List<String>{
            val data=bytes(value)
            return (listOf(listOf(0x10,data.size)+data.take(6))+
                data.drop(6).chunked(7).mapIndexed { i,part -> listOf(0x21+i)+part })
                .map { address+" "+hex(it) }
        }
        for (make in listOf(::direct,::segmented)) {
            for ((a,b) in listOf("7E8" to "7EB","18DAF110" to "18DAF111")) {
                val first=make(a,vin)
                val same=make(b,vin)
                val other=make(b,different)
                val broken=if(same.size>1)same.dropLast(1) else listOf(same.single().dropLast(3))
                assertTrue(SafeObdRequestPolicy.hasPositiveResponse(request,(first+same).joinToString("\n")))
                for (peer in listOf(other,broken)) {
                    val raw=(first+peer).joinToString("\n")
                    assertFalse(SafeObdRequestPolicy.hasPositiveResponse(request,raw))
                    assertTrue(SafeObdRequestPolicy.hasPositiveResponse(request,raw,a))
                }
            }
        }
    }

    @Test
    fun mode09ConsoleValidatesEveryAnonymousRecordAndVinAgreement() {
        val cvn=requireNotNull(SafeObdRequestPolicy.parse("0906"))
        val a="49060101020304"
        val b="49060105060708"
        assertTrue(SafeObdRequestPolicy.hasPositiveResponse(cvn,"09 06\r"+a+"\r"+b+"\r>"))
        for(bad in listOf("490600","49060201020304","4904013132","7F0911","GARBAGE"))
            assertFalse(bad,SafeObdRequestPolicy.hasPositiveResponse(cvn,a+"\n"+bad))
        val vin=requireNotNull(SafeObdRequestPolicy.parse("0902"))
        fun pdu(value:String)="490201"+value.map { "%02X".format(it.code) }.joinToString("")
        fun numbered(pdu:String)="014\r0:"+pdu.take(12)+"\r1:"+pdu.drop(12).take(14)+"\r2:"+pdu.drop(26)
        val v1=pdu("1G1FA1RXXR0123456");val v2=pdu("1G1FA1RXXR0123457")
        for (pair in listOf(v1 to v2,numbered(v1) to numbered(v2),numbered(v1) to v2)){
            assertFalse(SafeObdRequestPolicy.hasPositiveResponse(vin,pair.first+"\r"+pair.second))
            assertTrue(SafeObdRequestPolicy.hasPositiveResponse(vin,pair.first+"\r"+pair.first))
        }
    }

    @Test
    fun mode09ConsoleRejectsContradictoryVectorsForTheSelectedSource() {
        val cvn=requireNotNull(SafeObdRequestPolicy.parse("0906"))
        val a="7E8 07 49 06 01 01 02 03 04"
        val b="7E8 07 49 06 01 05 06 07 08"
        val peer=b.replace("7E8","7EB")
        for (invalid in listOf(b,"7E8 03 49 06 00","7E8 03 7F 09 11")) {
            val mixed=listOf(a,invalid,peer).joinToString("\n")
            assertFalse(SafeObdRequestPolicy.hasPositiveResponse(cvn,mixed,"7E8"))
            assertTrue(SafeObdRequestPolicy.hasPositiveResponse(cvn,mixed,"7EB"))
            assertFalse(SafeObdRequestPolicy.hasPositiveResponse(cvn,listOf(a,invalid).joinToString("\n")))
        }
        assertTrue(SafeObdRequestPolicy.hasPositiveResponse(cvn,a+"\n"+a,"7E8"))
        val first="7E8 10 0B 49 06 02 01 02 03\n7E8 21 04 05 06 07 08"
        val second=first.replace("04 05 06 07 08","04 05 06 07 09")
        assertTrue(SafeObdRequestPolicy.hasPositiveResponse(cvn,first+"\n"+first,"7E8"))
        assertFalse(SafeObdRequestPolicy.hasPositiveResponse(cvn,first+"\n"+second,"7E8"))
        assertTrue(SafeObdRequestPolicy.hasPositiveResponse(cvn,first+"\n"+second+"\n"+peer,"7EB"))
    }

    @Test
    fun mode09CalibrationAndCvnRequireFullDeclaredRecords() {
        val calibration = requireNotNull(SafeObdRequestPolicy.parse("0904"))
        val cvn = requireNotNull(SafeObdRequestPolicy.parse("0906"))
        val calText = "12612345".padEnd(16, ' ').toByteArray(Charsets.US_ASCII)
            .joinToString(" ") { "%02X".format(java.util.Locale.ROOT, it.toInt() and 0xFF) }
        assertEquals(true, SafeObdRequestPolicy.hasPositiveResponse(
            calibration, "49 04 01 $calText"))
        assertEquals(false, SafeObdRequestPolicy.hasPositiveResponse(
            calibration, "49 04 01 31 32"))
        assertEquals(true, SafeObdRequestPolicy.hasPositiveResponse(
            cvn, "49 06 01 01 02 03 04"))
        assertEquals(true, SafeObdRequestPolicy.hasPositiveResponse(
            cvn, "49 06 02 01 02 03 04 05 06 07 08"))
        for (invalid in listOf("49 06 01 01 02 03", "49 06 00",
            "49 06 02 01 02 03 04", "49 06 01 01 02 03 04 00")) {
            assertEquals(invalid, false, SafeObdRequestPolicy.hasPositiveResponse(cvn, invalid))
        }
    }

    @Test
    fun mode09VinRejectsForbiddenCharactersAndWrongRecordCount() {
        val request = requireNotNull(SafeObdRequestPolicy.parse("0902"))
        fun response(vin: String, count: Int = 1): String =
            "49 02 %02X ".format(java.util.Locale.ROOT, count) +
                vin.toByteArray(Charsets.US_ASCII).joinToString(" ") {
                    "%02X".format(java.util.Locale.ROOT, it.toInt() and 0xFF)
                }
        assertEquals(true, SafeObdRequestPolicy.hasPositiveResponse(
            request, response("1G1FA1RXXR0123456")))
        for (invalid in listOf("1G1IA1RXXR0123456", "1G1OA1RXXR0123456",
            "1G1QA1RXXR0123456", "1G1FA1RXXR012345", "1G1FA1RXXR01234567")) {
            assertEquals(invalid, false, SafeObdRequestPolicy.hasPositiveResponse(
                request, response(invalid)))
        }
        assertEquals(false, SafeObdRequestPolicy.hasPositiveResponse(
            request, response("1G1FA1RXXR0123456", count = 2)))
    }

    @Test
    fun readResponseClassificationPreservesSentVsAcceptedMeaning() {
        val request = requireNotNull(SafeObdRequestPolicy.parse("0152"))
        assertEquals(SafeObdRequestPolicy.ReadResponseKind.POSITIVE_ECU,
            SafeObdRequestPolicy.classifyResponse(request, "41 52 80"))
        assertEquals(SafeObdRequestPolicy.ReadResponseKind.NEGATIVE_ECU,
            SafeObdRequestPolicy.classifyResponse(request, "7F 01 11"))
        assertEquals(SafeObdRequestPolicy.ReadResponseKind.NEGATIVE_ECU,
            SafeObdRequestPolicy.classifyResponse(request, "41 52 80\n7F 01 11"))
        for (invalid in listOf("OK", "NO DATA", "41 52", "41 53 80", "")) {
            assertEquals(invalid, SafeObdRequestPolicy.ReadResponseKind.UNMATCHED_OR_ADAPTER,
                SafeObdRequestPolicy.classifyResponse(request, invalid))
        }
    }

    @Test
    fun genericTwentyNineBitResponderIsAcceptedButPhysicalIdentityRequiresExactAddress() {
        val ethanol = requireNotNull(SafeObdRequestPolicy.parse("0152"))
        val vin = requireNotNull(SafeObdRequestPolicy.parse("0902"))
        val payload = "49 02 01 " + "1G1FA1RXXR0123456"
            .toByteArray(Charsets.US_ASCII).joinToString(" ") {
                "%02X".format(java.util.Locale.ROOT, it.toInt() and 0xFF)
            }
        assertEquals(true, SafeObdRequestPolicy.hasPositiveResponse(
            ethanol, "18DAF110 41 52 80"))
        assertEquals(true, SafeObdRequestPolicy.hasPositiveResponse(
            ethanol, "18DAF111 41 52 80"))
        assertEquals(true, SafeObdRequestPolicy.hasNegativeResponse(
            ethanol, "18DAF111 7F 01 11"))
        assertEquals(true, SafeObdRequestPolicy.hasPositiveResponse(
            vin, "18DAF111 $payload"))
        assertEquals(false, SafeObdRequestPolicy.hasPositiveResponse(
            vin, "18DAF111 $payload", expectedResponder = "18DAF110"))
        assertEquals(false, SafeObdRequestPolicy.hasPositiveResponse(
            vin, payload, expectedResponder = "18DAF110"))
        assertEquals(false, SafeObdRequestPolicy.hasNegativeResponse(
            ethanol, "18DAF111 7F 01 11", expectedResponder = "18DAF110"))
        assertEquals(true, SafeObdRequestPolicy.hasPositiveResponse(
            vin, "18DAF110 $payload"))
    }

    @Test
    fun secondaryCanConsoleAcceptsExplicitDlcAndCompletePhysicalPadding() {
        val request = requireNotNull(SafeObdRequestPolicy.parse("015B"))
        for (reply in listOf("18DAF111 8 03 41 5B 80 AA AA AA AA",
            "7E9 08 03 41 5B 80 00 00 00 00", "18DAF11103415B80AAAAAAAA")) {
            assertEquals(reply, true, SafeObdRequestPolicy.hasPositiveResponse(request, reply))
        }
        assertEquals(false, SafeObdRequestPolicy.hasPositiveResponse(request,
            "18DAF111 7 03 41 5B 80 AA AA AA AA"))
        assertEquals(true, SafeObdRequestPolicy.hasNegativeResponse(request,
            "18DAF111 08 03 7F 01 11 AA AA AA AA"))
        assertEquals(false, SafeObdRequestPolicy.hasPositiveResponse(request,
            "18DB33F1 03 41 5B 80"))
    }

    @Test
    fun consoleAcceptsOnlyCompleteNumberedElmVinFrames() {
        val request = requireNotNull(SafeObdRequestPolicy.parse("0902"))
        val complete = "014\r0: 490201314731\r1: 46413152585852\r2: 30313233343536"
        assertEquals(true, SafeObdRequestPolicy.hasPositiveResponse(request, complete))
        assertEquals(false, SafeObdRequestPolicy.hasPositiveResponse(request,
            complete.replace("1:", "2:")))
        assertEquals(false, SafeObdRequestPolicy.hasPositiveResponse(request,
            complete.dropLast(2)))
        assertEquals(false, SafeObdRequestPolicy.hasPositiveResponse(request,
            complete.replace("014", "013")))
        assertEquals(false, SafeObdRequestPolicy.hasPositiveResponse(request,
            complete.replace("490201", "490401")))
    }


    @Test
    fun adapterFaultOverridesApparentlyValidObdEcuResponse() {
        val ethanol = requireNotNull(SafeObdRequestPolicy.parse("0152"))
        for (fault in listOf("CAN ERROR", "BUS ERROR", "BUFFER FULL",
            "NO DATA", "UNABLE TO CONNECT", "STOPPED", "ERROR", "?")) {
            val positiveAndFault = "41 52 80\r\n" + fault
            val negativeAndFault = "7F 01 11\r\n" + fault
            assertEquals(fault, false,
                SafeObdRequestPolicy.hasPositiveResponse(ethanol, positiveAndFault))
            assertEquals(fault, false,
                SafeObdRequestPolicy.hasNegativeResponse(ethanol, negativeAndFault))
            assertEquals(fault, false,
                SafeObdRequestPolicy.hasUnambiguousPositiveResponse(ethanol, positiveAndFault))
            assertEquals(fault, SafeObdRequestPolicy.ReadResponseKind.UNMATCHED_OR_ADAPTER,
                SafeObdRequestPolicy.classifyResponse(ethanol, positiveAndFault))
            assertEquals(fault, SafeObdRequestPolicy.ReadResponseKind.UNMATCHED_OR_ADAPTER,
                SafeObdRequestPolicy.classifyResponse(ethanol, negativeAndFault))
        }
        assertEquals(SafeObdRequestPolicy.ReadResponseKind.POSITIVE_ECU,
            SafeObdRequestPolicy.classifyResponse(ethanol, "41 52 80\r\nOK"))
    }
}
