package com.camarodiag.gen5.data.obd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Test

class CalibrationFileInspectorTest {

    @Test
    fun detectsTextDumpPrefixesAfterAsciiWhitespaceWithoutDecodingWholeFile() {
        val hex = CalibrationFileInspector.inspect(
            "renamed.data", " \t\r\n:0100000001FE\n:00000001FF\n".toByteArray()
        )
        assertEquals(CalibrationFileFormat.INTEL_HEX, hex.format)
        assertTrue(hex.valid)

        val srec = CalibrationFileInspector.inspect(
            "renamed.data", "\t\rS1061000010203E3\rS9031000EC\r".toByteArray()
        )
        assertEquals(CalibrationFileFormat.MOTOROLA_S_RECORD, srec.format)
        assertTrue(srec.valid)
    }

    @Test
    fun leavesLargeUnknownBinaryUnclassified() {
        val content = ByteArray(3 * 1024 * 1024) { 0x7F }
        val result = CalibrationFileInspector.inspect("opaque.data", content)
        assertEquals(CalibrationFileFormat.UNKNOWN, result.format)
        assertFalse(result.valid)
        assertEquals(content.size.toLong(), result.payloadBytes)
    }

    @Test
    fun checksCancellationWhileSkippingUnknownFileWhitespacePrefix() {
        // Larger than the XML document-review cap so this exercises the
        // generic unknown-file prefix scanner rather than the XML pre-scan.
        val content = ByteArray(3 * 1024 * 1024) { 0x20 }
        var checks = 0
        val error = runCatching {
            CalibrationFileInspector.inspect("opaque.data", content) {
                checks++
                if (checks == 3) throw IllegalStateException("cancelled")
            }
        }.exceptionOrNull()
        assertTrue(error is IllegalStateException)
        assertEquals(3, checks)
    }

    @Test
    fun acceptsMaximumLengthIntelHexAndMotorolaS3Records() {
        val hexData = ByteArray(255) { it.toByte() }
        val hexBytes = byteArrayOf(255.toByte(), 0, 0, 0) + hexData
        val hexChecksum = (-hexBytes.sumOf { it.toInt() and 0xFF }) and 0xFF
        val hexRecord = ":" + (hexBytes + byteArrayOf(hexChecksum.toByte()))
            .joinToString("") { "%02X".format(it.toInt() and 0xFF) }
        assertEquals(521, hexRecord.length)
        val hex = CalibrationFileInspector.inspect(
            "max.hex", (hexRecord + "\n:00000001FF\n").toByteArray()
        )
        assertTrue(hex.summary, hex.valid)
        assertEquals(255L, hex.payloadBytes)

        val s3Data = ByteArray(250) { it.toByte() }
        val s3Body = byteArrayOf(255.toByte(), 0, 0, 0x10, 0) + s3Data
        val s3Checksum = (s3Body.sumOf { it.toInt() and 0xFF }.inv()) and 0xFF
        val s3Record = "S3" + (s3Body + byteArrayOf(s3Checksum.toByte()))
            .joinToString("") { "%02X".format(it.toInt() and 0xFF) }
        assertEquals(514, s3Record.length)
        val s3 = CalibrationFileInspector.inspect(
            "max.srec", (s3Record + "\nS70500001000EA\n").toByteArray()
        )
        assertTrue(s3.summary, s3.valid)
        assertEquals(250L, s3.payloadBytes)
    }

    @Test
    fun rejectsOversizedSingleLineTextRecordsWithoutBuildingUnboundedStrings() {
        val oversizedHex = ":" + "A".repeat(2_000_000)
        var guardCalls = 0
        val hex = CalibrationFileInspector.inspect("oversized.hex", oversizedHex.toByteArray()) {
            guardCalls++
        }
        assertFalse(hex.valid)
        assertTrue(hex.summary.contains("longueur maximale"))
        // Initial inspection, XML sniff, byte scanner and parser checkpoints;
        // the remaining 2 MB of the line are never traversed.
        assertEquals(4, guardCalls)

        val oversizedSrec = "S1" + "A".repeat(2_000_000)
        val srec = CalibrationFileInspector.inspect("oversized.s19", oversizedSrec.toByteArray())
        assertFalse(srec.valid)
        assertTrue(srec.summary.contains("longueur maximale"))
    }

    @Test
    fun checksCancellationWhileScanningOneLongRecordLine() {
        val content = ByteArray(3 * 1024 * 1024) { 0x20 }
        var checks = 0
        val error = runCatching {
            CalibrationFileInspector.inspect("long.hex", content) {
                checks++
                if (checks == 3) throw IllegalStateException("cancelled")
            }
        }.exceptionOrNull()
        assertTrue(error is IllegalStateException)
        assertEquals(3, checks)
    }

    @Test
    fun acceptsValidRecordsWithLongWhitespacePaddingAroundLines() {
        val input = " ".repeat(20_000) + ":0100000001FE" + " ".repeat(20_000) +
            "\r\n" + "\t:00000001FF\t\r"
        val result = CalibrationFileInspector.inspect("padded.hex", input.toByteArray())
        assertTrue(result.summary, result.valid)
        assertEquals(1L, result.payloadBytes)
    }

    @Test
    fun recognizesRawBinaryWithoutClaimingEcuCompatibility() {
        val result = CalibrationFileInspector.inspect("stock.bin", byteArrayOf(0x01, 0x02, 0x03))
        assertEquals(CalibrationFileFormat.RAW_BINARY, result.format)
        assertTrue(result.valid)
        assertEquals(3L, result.payloadBytes)
        assertTrue(result.warnings.any { it.contains("compatibilité ECU") })
    }

    @Test
    fun validatesIntelHexChecksumsAndEof() {
        val input = ":0100000001FE\n:00000001FF\n".toByteArray()
        val result = CalibrationFileInspector.inspect("stock.hex", input)
        assertEquals(CalibrationFileFormat.INTEL_HEX, result.format)
        assertTrue(result.valid)
        assertEquals(1L, result.payloadBytes)
        assertEquals(2, result.recordCount)
        assertEquals(0L, result.addressRanges.single().start)
    }

    @Test
    fun rejectsIntelHexExtendedAddressRecordsWithNonZeroRecordAddress() {
        val input = ":020001040001F8\n:00000001FF\n".toByteArray()
        val result = CalibrationFileInspector.inspect("bad-extended-address.hex", input)
        assertFalse(result.valid)
        assertTrue(result.summary.contains("segment étendu") || result.summary.contains("adresse linéaire étendue"))
    }

    @Test
    fun rejectsIntelHexStartAddressRecordWithNonZeroRecordAddress() {
        val input = ":0400010500000000F6\n:00000001FF\n".toByteArray()
        val result = CalibrationFileInspector.inspect("bad-start-address.hex", input)
        assertFalse(result.valid)
        assertTrue(result.summary.contains("adresse de départ"))
    }

    @Test
    fun rejectsMultipleIntelHexStartAddressRecords() {
        val data = ":0100000001FE\n"
        val startSegment = ":0400000300000000F9\n"
        val startLinear = ":0400000500000000F7\n"
        val eof = ":00000001FF\n"
        for (starts in listOf(startSegment + startSegment, startSegment + startLinear)) {
            val result = CalibrationFileInspector.inspect("multiple-start.hex", (data + starts + eof).toByteArray())
            assertFalse(result.valid)
            assertTrue(result.summary.contains("Plusieurs enregistrements"))
        }
    }

    @Test
    fun acceptsIntelHexWithClassicCarriageReturnLineEndings() {
        val input = ":0100000001FE\r:00000001FF\r".toByteArray()
        val result = CalibrationFileInspector.inspect("classic.hex", input)
        assertTrue(result.valid)
        assertEquals(1L, result.payloadBytes)
    }

    @Test
    fun appliesExtendedLinearAddressRecordsToSubsequentData() {
        val input = listOf(
            ":020000040001F9",
            ":01000000AA55",
            ":020000040002F8",
            ":01000000BB44",
            ":00000001FF"
        ).joinToString("\n")
        val result = CalibrationFileInspector.inspect("extended.hex", input.toByteArray())
        assertTrue(result.valid)
        assertEquals(2L, result.payloadBytes)
        assertEquals(listOf(0x10000L, 0x20000L), result.addressRanges.map { it.start })
    }

    @Test
    fun appliesExtendedSegmentAddressRecordsToSubsequentData() {
        val input = ":020000020010EC\n:01001000AA45\n:00000001FF\n".toByteArray()
        val result = CalibrationFileInspector.inspect("segment.hex", input)
        assertTrue(result.valid)
        assertEquals(1L, result.payloadBytes)
        assertEquals(0x110L, result.addressRanges.single().start)
    }

    @Test
    fun rejectsOverlappingIntelHexDataAddresses() {
        val input = ":020000000102FB\n:0100010003FB\n:00000001FF\n".toByteArray()
        val result = CalibrationFileInspector.inspect("overlap.hex", input)
        assertFalse(result.valid)
        assertTrue(result.summary.contains("Chevauchement"))
    }

    @Test
    fun rejectsIntelHexDataRecordCrossing64KiBBoundary() {
        val input = ":02FFFF000102FD\n:00000001FF\n".toByteArray()
        val result = CalibrationFileInspector.inspect("cross-boundary.hex", input)
        assertFalse(result.valid)
        assertTrue(result.summary.contains("64 Kio"))
    }

    @Test
    fun checksCancellationEvenWhenCalibrationFileContainsOnlyBlankLines() {
        for (name in listOf("blank.hex", "blank.s19")) {
            var checks = 0
            val error = runCatching {
                CalibrationFileInspector.inspect(name, "\n".repeat(600).toByteArray()) {
                    checks++
                    if (checks == 5) throw IllegalStateException("cancelled")
                }
            }.exceptionOrNull()
            assertTrue(error is IllegalStateException)
            assertEquals(5, checks)
        }
    }

    @Test
    fun checksCancellationDuringIntelHexRecordParsing() {
        val records = buildString {
            repeat(600) { append(":0100000001FE\n") }
            append(":00000001FF\n")
        }.toByteArray()
        var checks = 0
        val error = runCatching {
            CalibrationFileInspector.inspect("large.hex", records) {
                checks++
                if (checks == 5) throw IllegalStateException("cancelled")
            }
        }.exceptionOrNull()
        assertTrue(error is IllegalStateException)
        assertEquals(5, checks)
    }

    @Test
    fun rejectsIntelHexWithBadChecksum() {
        val input = ":0100000001FF\n:00000001FF\n".toByteArray()
        val result = CalibrationFileInspector.inspect("bad.hex", input)
        assertFalse(result.valid)
        assertTrue(result.summary.contains("Checksum"))
    }

    @Test
    fun rejectsIntelHexWithoutEofRecord() {
        val result = CalibrationFileInspector.inspect("missing.hex", ":0100000001FE\n".toByteArray())
        assertFalse(result.valid)
        assertTrue(result.summary.contains("EOF"))
    }

    @Test
    fun validatesMotorolaSRecordChecksumsAndTermination() {
        val input = "S1061000010203E3\nS9031000EC\n".toByteArray()
        val result = CalibrationFileInspector.inspect("stock.s19", input)
        assertEquals(CalibrationFileFormat.MOTOROLA_S_RECORD, result.format)
        assertTrue(result.valid)
        assertEquals(3L, result.payloadBytes)
        assertEquals(2, result.recordCount)
    }

    @Test
    fun validatesMotorolaSRecordCountRecordsAndRejectsMismatches() {
        val valid = "S1061000010203E3\nS5030001FB\nS9031000EC\n".toByteArray()
        val accepted = CalibrationFileInspector.inspect("counted.s19", valid)
        assertTrue(accepted.valid)
        assertEquals(3, accepted.recordCount)

        val invalid = "S1061000010203E3\nS5030002FA\nS9031000EC\n".toByteArray()
        val rejected = CalibrationFileInspector.inspect("bad-count.s19", invalid)
        assertFalse(rejected.valid)
        assertTrue(rejected.summary.contains("comptage S5/S6"))
    }

    @Test
    fun rejectsMotorolaSRecordDataAfterCountRecord() {
        val input = "S1061000010203E3\nS5030001FB\nS1061010010203D3\nS9031000EC\n".toByteArray()
        val result = CalibrationFileInspector.inspect("late-data.s19", input)
        assertFalse(result.valid)
        assertTrue(result.summary.contains("après l'enregistrement de comptage"))
    }

    @Test
    fun rejectsMotorolaTerminationTypeThatDoesNotMatchDataAddressWidth() {
        val input = "S1061000010203E3\nS8041000EB\n".toByteArray()
        val result = CalibrationFileInspector.inspect("wrong-termination.s19", input)
        assertFalse(result.valid)
        assertTrue(result.summary.contains("terminaison S8"))
    }

    @Test
    fun rejectsMixedMotorolaDataRecordAddressWidths() {
        val input = "S1061000010203E3\nS20500100001E9\nS9031000EC\n".toByteArray()
        val result = CalibrationFileInspector.inspect("mixed-width.s19", input)
        assertFalse(result.valid)
        assertTrue(result.summary.contains("mélangés"))
    }

    @Test
    fun rejectsEmptyMotorolaDataRecordInsteadOfIgnoringItsAddressWidth() {
        val input = "S1031000EC\nS20500100001E9\nS8041000EB\n".toByteArray()
        val result = CalibrationFileInspector.inspect("empty-data-record.s19", input)
        assertFalse(result.valid)
        assertTrue(result.summary.contains("au moins un octet"))
    }

    @Test
    fun rejectsMotorolaSRecordTerminationContainingDataBytes() {
        val input = "S1061000010203E3\nS904100001EA\n".toByteArray()
        val result = CalibrationFileInspector.inspect("termination-data.s19", input)
        assertFalse(result.valid)
        assertTrue(result.summary.contains("ne doit pas contenir de données"))
    }

    @Test
    fun requiresMotorolaS0HeaderToBeUniqueAndFirst() {
        val validData = "S1061000010203E3\nS9031000EC\n"
        val misplaced = "S1061000010203E3\nS0030000FC\nS9031000EC\n"
        val duplicate = "S0030000FC\nS0030000FC\nS1061000010203E3\nS9031000EC\n"
        val nonZeroAddress = "S0030001FB\nS1061000010203E3\nS9031000EC\n"
        for (input in listOf(misplaced, duplicate, nonZeroAddress)) {
            val result = CalibrationFileInspector.inspect("bad-header.s19", input.toByteArray())
            assertFalse(result.valid)
            assertTrue(result.summary.contains("S0"))
        }
        assertTrue(CalibrationFileInspector.inspect("without-header.s19", validData.toByteArray()).valid)
        val withHeader = "S0030000FC\n" + validData
        assertTrue(CalibrationFileInspector.inspect("with-header.s19", withHeader.toByteArray()).valid)
    }

    @Test
    fun acceptsMotorolaSRecordWithClassicCarriageReturnLineEndings() {
        val input = "S1061000010203E3\rS9031000EC\r".toByteArray()
        val result = CalibrationFileInspector.inspect("classic.s19", input)
        assertTrue(result.valid)
        assertEquals(3L, result.payloadBytes)
    }

    @Test
    fun acceptsValidMotorolaS2AndS3AddressWidths() {
        val cases = listOf(
            "S2060010000102E6\nS804001000EB\n",
            "S307000010000102E5\nS70500001000EA\n"
        )
        for (input in cases) {
            val result = CalibrationFileInspector.inspect("wide-address.srec", input.toByteArray())
            assertTrue(result.summary, result.valid)
            assertEquals(2L, result.payloadBytes)
        }
    }

    @Test
    fun rejectsMotorolaDataRecordsThatOverflowTheirAddressWidth() {
        val cases = listOf(
            "S105FFFF0102F9\nS9030000FC\n",
            "S206FFFFFF0102F9\nS804000000FB\n",
            "S306FFFFFFFF01FC\nS70500000000FA\n"
        )
        for (input in cases) {
            val result = CalibrationFileInspector.inspect("address-overflow.srec", input.toByteArray())
            assertFalse(result.valid)
            assertTrue(result.summary.contains("hors limite"))
        }
    }

    @Test
    fun checksCancellationDuringMotorolaRecordParsing() {
        val records = buildString {
            repeat(300) { append("S1061000010203E3\n") }
            append("S9031000EC\n")
        }.toByteArray()
        var checks = 0
        val error = runCatching {
            CalibrationFileInspector.inspect("large.s19", records) {
                checks++
                if (checks == 2) throw IllegalStateException("cancelled")
            }
        }.exceptionOrNull()
        assertTrue(error is IllegalStateException)
        assertEquals(2, checks)
    }

    @Test
    fun rejectsMotorolaSRecordWithBadChecksum() {
        val input = "S1061000010203E4\nS9031000EC\n".toByteArray()
        val result = CalibrationFileInspector.inspect("bad.s19", input)
        assertFalse(result.valid)
        assertTrue(result.summary.contains("Checksum"))
    }

    @Test
    fun propagatesCancellationDuringZipArchiveInspection() {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry("large.bin"))
            zip.write(ByteArray(32_768) { 0x5a })
            zip.closeEntry()
        }
        var checks = 0
        val error = runCatching {
            CalibrationFileInspector.inspect("archive.zip", output.toByteArray()) {
                checks++
                if (checks == 2) throw java.util.concurrent.CancellationException("cancelled")
            }
        }.exceptionOrNull()
        assertTrue(error is java.util.concurrent.CancellationException)
        assertEquals(2, checks)
    }

    @Test
    fun acceptsZipTuneArchiveWithoutClaimingToDecodeItsContents() {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry("read/stock.bin"))
            zip.write(byteArrayOf(1, 2, 3, 4))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("definitions/table.xdf"))
            zip.write("<XDF/>".toByteArray())
            zip.closeEntry()
        }

        val result = CalibrationFileInspector.inspect("external-calibration.zip", output.toByteArray())

        assertEquals(CalibrationFileFormat.ZIP_ARCHIVE, result.format)
        assertTrue(result.valid)
        assertEquals(2, result.recordCount)
        assertTrue(result.warnings.any { it.contains("stock.bin") })
        assertTrue(result.warnings.any { it.contains("aucune cartographie interne") })
    }

    @Test
    fun dpsMecAndSbatFilesAreNeverAcceptedAsFirmwareOrCalibration() {
        for (name in listOf(
            "BCM_MecToZero.bin",
            "SetMecToZero_ECM.bin",
            "ClearSBAT_DID_FFdata.bin",
            "ClearSBAT_DID_FFdata_F0F8.bin"
        )) {
            val result = CalibrationFileInspector.inspect(name, ByteArray(143) { 0x7f })
            assertEquals(CalibrationFileFormat.GM_DPS_UTILITY, result.format)
            assertTrue(result.maintenanceUtilityNotCalibration)
            assertFalse(result.valid)
            assertTrue(result.summary.contains("utilitaire"))
            assertTrue(result.warnings.any { it.contains("cartographie") })
        }
    }

    @Test
    fun recognizesDpsUtilityNamesRegardlessOfCase() {
        for (name in listOf(
            "set_mec_to_zero_ecm.bin",
            "uds_setmectozero_ecm.tbl",
            "clearsbat_did_ffdata.bin",
            "bcm_mectozero.bin"
        )) {
            val result = CalibrationFileInspector.inspect(name, ByteArray(143))
            assertEquals(CalibrationFileFormat.GM_DPS_UTILITY, result.format)
            assertFalse(result.valid)
            assertTrue(result.maintenanceUtilityNotCalibration)
        }
    }

    @Test
    fun recognizesUserSuppliedGmDpsCalfilDescriptionsNotAsUnknownMap() {
        for (name in listOf("calfil00.DTM", "calfil01.DTM", "calfil02.DTM")) {
            val result=CalibrationFileInspector.inspect(name, ByteArray(2159))
            assertEquals(CalibrationFileFormat.GM_DPS_UTILITY,result.format)
            assertFalse(result.valid)
            assertTrue(result.maintenanceUtilityNotCalibration)
        }
    }

    @Test
    fun gmDpsTemplateCountsAreVisibleWithoutTreatingDtmAsProgramming() {
        for (index in 0..2) {
            val bytes=ByteArray(2159)
            bytes[0]=(index+1).toByte()
            for (i in 0 until index) bytes[19 + 2 * i] = (i + 1).toByte()
            fun write(at: Int, label: String) {
                label.toByteArray(Charsets.ISO_8859_1).copyInto(bytes,at)
            }
            write(119,"Utility File")
            if(index>=1)write(159,"Description of Cal")
            if(index>=2)write(199,"Description of Cal")
            val result=CalibrationFileInspector.inspect("calfil0$index.DTM",bytes)
            assertEquals(CalibrationFileFormat.GM_DPS_UTILITY,result.format)
            assertFalse(result.valid)
            assertTrue(result.maintenanceUtilityNotCalibration)
            val layout=requireNotNull(result.gmDpsTemplateEvidence)
            assertEquals(index+1,layout.declaredArchiveEntries)
            assertEquals(index,layout.calibrationDescriptionCount)
            assertFalse(layout.permitsProgramming)
            assertFalse(layout.containsVerifiedFirmware)
        }
    }

    @Test
    fun renamedDpsUtilityBinaryCannotMasqueradeAsFlexfuelCalibration() {
        val script = ByteArray(143) { 0 }
        repeat(7) { index -> script[24 + index * 16] = (index + 1).toByte() }
        script[26] = 4
        for (name in listOf("engine.bin", "unknown-firmware.bin", "2012-flexfuel.bin")) {
            val result = CalibrationFileInspector.inspect(name, script)
            assertEquals(CalibrationFileFormat.GM_DPS_UTILITY,result.format)
            assertFalse(result.valid)
            assertTrue(result.maintenanceUtilityNotCalibration)
            val shape = requireNotNull(result.gmDpsStandaloneBinaryFraming)
            assertEquals(24,shape.headerBytes)
            assertEquals(7,shape.sequentialNumberedInstructions)
            assertEquals(16,shape.bytesPerInstruction)
            assertEquals(7,shape.remainingUninterpretedBytes)
            assertFalse(shape.permitsExecution)
            assertFalse(result.warnings.any { it.contains("autoris") })
        }
        // A 143-byte object with no instruction sequence remains opaque raw
        // data; the inspector never invents a GM DPS program from length alone.
        val ordinary = ByteArray(143) { 0 }
        val fallback = CalibrationFileInspector.inspect("test.bin",ordinary)
        assertEquals(CalibrationFileFormat.RAW_BINARY,fallback.format)
        assertNull(fallback.gmDpsStandaloneBinaryFraming)
    }

    @Test
    fun renamedLegacyAndUdsUtilityZipCannotMasqueradeAsCalibration() {
        val members = listOf(
            "BCM_MecToZero.bin" to "Set_MEC_to_zero_BCM.tbl",
            "SetMecToZero_ECM.bin" to "UDS_SetMecToZero_ECM.tbl"
        )
        for ((bin, tbl) in members) {
            val output = ByteArrayOutputStream()
            ZipOutputStream(output).use { zip ->
                zip.putNextEntry(ZipEntry(bin))
                zip.write(ByteArray(143))
                zip.closeEntry()
                zip.putNextEntry(ZipEntry(tbl))
                zip.write(ByteArray(3286))
                zip.closeEntry()
            }
            for (fileName in listOf("renamed-source.zip", "Set_MEC_to_zero_test.zip")) {
                val result = CalibrationFileInspector.inspect(fileName, output.toByteArray())
                assertEquals(CalibrationFileFormat.GM_DPS_UTILITY, result.format)
            assertTrue(result.maintenanceUtilityNotCalibration)
                assertFalse(result.valid)
                assertEquals(2, result.recordCount)
                assertTrue(result.summary.contains("utilitaire"))
                assertFalse(result.summary.contains("cartographie importable"))
            }
        }
    }

    @Test
    fun recognizedGmDpsZipCarriesGuideFramingButNoExecutableAuthority() {
        val output=ByteArrayOutputStream()
        val utility=ByteArray(143).also { content ->
            repeat(7) { slot -> content[24 + slot * 16]=(slot+1).toByte() }
        }
        ZipOutputStream(output).use { zip ->
            fun addMember(name: String, data: ByteArray) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(data)
                zip.closeEntry()
            }
            addMember("SetMecToZero_TCP-96.bin",utility)
            addMember("UDS_SetMecToZero_TCP96.tbl",ByteArray(5206))
        }
        val result=CalibrationFileInspector.inspect("renamed-opaque.zip",output.toByteArray())
        assertEquals(CalibrationFileFormat.GM_DPS_UTILITY,result.format)
        assertFalse(result.valid)
        assertTrue(result.maintenanceUtilityNotCalibration)
        val evidence=requireNotNull(result.gmDpsArchiveEvidence)
        assertTrue(evidence.moduleNameMismatch)
        assertEquals(7,requireNotNull(evidence.utilityFraming).sequentialNumberedInstructions)
        assertFalse(evidence.permitsVehicleExecution)
        assertFalse(evidence.permitsSecurityModification)
    }

    @Test
    fun identifiesRenamedSpatBundleAsGmDpsTemplatesNotCalibration() {
        val output=ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry("SPAT/"))
            zip.closeEntry()
            for (index in 0..50) {
                val dtm=ByteArray(2159)
                dtm[0]=(index+1).toByte()
                for (i in 0 until index) dtm[19 + 2*i]=(i+1).toByte()
                fun write(offset: Int, label: String) {
                    label.toByteArray(Charsets.ISO_8859_1).copyInto(dtm,offset)
                }
                write(119,"Utility File")
                for (i in 0 until index) write(159 + 40*i,"Description of Cal")
                zip.putNextEntry(ZipEntry("SPAT/calfil%02d.DTM".format(index)))
                zip.write(dtm)
                zip.closeEntry()
            }
        }
        val report=CalibrationFileInspector.inspect("renamed-archive.zip",output.toByteArray())
        assertEquals(CalibrationFileFormat.GM_DPS_UTILITY,report.format)
        assertFalse(report.valid)
        assertTrue(report.maintenanceUtilityNotCalibration)
        assertEquals(51, requireNotNull(report.gmDpsTemplateBundleEvidence).templates)
        assertEquals(1275,requireNotNull(report.gmDpsTemplateBundleEvidence)
            .totalCalibrationDescriptions)
    }

    @Test
    fun userSuppliedConfigurationXsdIsRecognizedOnlyAsSchemaMetadata() {
        val xml=("""
            <xs:schema xmlns:xs="http://www.w3.org/2001/XMLSchema">
                <xs:element name="ConfigurationModule"/>
                <xs:complexType name="ConfigurationModuleType">
                    <xs:sequence><xs:element name="DidList"/></xs:sequence>
                    <xs:attribute name="ECU-CONFIG-SCHEMA-VERSION" fixed="01.02.00"/>
                </xs:complexType>
                <xs:simpleType name="DidWriteScopeType">
                    <xs:restriction base="xs:string">
                        <xs:enumeration value="All"/>
                        <xs:enumeration value="Service only"/>
                        <xs:enumeration value="Manufacturing only"/>
                    </xs:restriction>
                </xs:simpleType>
            </xs:schema>
        """).trimIndent().toByteArray()
        val result=CalibrationFileInspector.inspect("01.02.00.xsd",xml)
        assertEquals(CalibrationFileFormat.GM_DPS_CONFIG_SCHEMA,result.format)
        assertFalse(result.valid)
        assertFalse(result.maintenanceUtilityNotCalibration)
        val schema=requireNotNull(result.gmDpsSchemaEvidence)
        assertEquals(3,schema.didWriteScopeChoices)
        assertFalse(schema.permitsProgramming)
        assertFalse(schema.verifiedWriteService)
    }

    @Test
    fun acceptsExternalMapDefinitionFilesAsAttachmentsWithoutApplyingGuessedTables() {
        val result = CalibrationFileInspector.inspect("engine-map.xdf", "<XDF/>".toByteArray())

        assertEquals(CalibrationFileFormat.EXTERNAL_DEFINITION, result.format)
        assertFalse(result.valid)
        assertTrue(result.summary.contains("non encore converti"))
        assertTrue(result.warnings.any { it.contains("offset") })
    }


    @Test
    fun recognizesExternalTuneProjectPackagesWithoutDecodingThem() {
        listOf("project.olsx", "calibration.ptx").forEach { name ->
            val result = CalibrationFileInspector.inspect(name, byteArrayOf(0x01, 0x23, 0x45, 0x67))
            assertEquals(CalibrationFileFormat.EXTERNAL_TUNE_PROJECT, result.format)
            assertFalse(result.valid)
            assertTrue(result.summary.contains("non décodé"))
            assertTrue(result.warnings.any { it.contains("conservé octet par octet") })
        }
    }

    @Test
    fun keepsUnrecognizedCalibrationContainersOpaque() {
        val result = CalibrationFileInspector.inspect("vendor-map.opaque", byteArrayOf(1, 2, 3, 4))
        assertEquals(CalibrationFileFormat.UNKNOWN, result.format)
        assertFalse(result.valid)
        assertTrue(result.summary.contains("non reconnu"))
    }
}
