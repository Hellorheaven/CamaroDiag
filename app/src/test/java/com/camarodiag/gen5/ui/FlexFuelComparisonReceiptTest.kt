package com.camarodiag.gen5.ui

import com.camarodiag.gen5.data.obd.CalibrationBinaryComparer
import com.camarodiag.gen5.data.obd.CalibrationCohortComparer
import org.junit.Assert.*
import org.junit.Test

class FlexFuelComparisonReceiptTest {
    @Test fun crossOsReceiptPreservesLocalPositionsButChatOnlyReceivesAggregateCounts() {
        val reader = com.camarodiag.gen5.knowledge.E39FlexFuelBinaryEvidence
        val stock = ByteArray(reader.SIZE)
        val candidate = stock.copyOf().apply { this[0] = 1 }
        val a = FlexFuelArchiveStore.Entry(FlexFuelArchiveStore.Role.REFERENCE, "a".repeat(64), stock.size.toLong())
        val b = FlexFuelArchiveStore.Entry(FlexFuelArchiveStore.Role.E85, "b".repeat(64), candidate.size.toLong())
        val fields = com.camarodiag.gen5.knowledge.E39FlexFuelCandidateInventory.fields
            .filter { it.key != "diagnostic" }.map {
                com.camarodiag.gen5.knowledge.E39FlexFuelBinaryEvidence.AnchorField(
                    it.key, 0x49000 + it.fileStart - 0x48310, it.length, it.length)
            }
        val report = com.camarodiag.gen5.knowledge.E39FlexFuelBinaryEvidence.CrossOsAnchorReport(
            12655008L, true, listOf(
                com.camarodiag.gen5.knowledge.E39FlexFuelBinaryEvidence.AnchorWindow(
                    "Engine", listOf(1,1,1), 0x49000, 26, 26, fields),
                com.camarodiag.gen5.knowledge.E39FlexFuelBinaryEvidence.AnchorWindow(
                    "EngineDiag", listOf(0,0,0), null, null, 1, emptyList())))
        val raw = CalibrationBinaryComparer.compare(stock, candidate)
        val compared = FlexFuelArchiveStore.Compared(a, b, raw, crossOsFlexFuel = report)
        val receipt = FlexFuelComparisonReceipt.encode(compared, 123).getJSONObject("crossOsFlexFuel")
        assertEquals(6, receipt.getInt("matchedFieldCount"))
        assertEquals(0x49000, receipt.getJSONArray("windows").getJSONObject(0).getInt("candidateFileOffset"))
        assertFalse(receipt.getBoolean("obdIdentifierVerified"))
        val detached = requireNotNull(com.camarodiag.gen5.knowledge.KnowledgeAssetChatEvidence
            .privateArchive(raw, report).crossOsFlexFuel)
        assertEquals(6, detached.matchedFields)
        assertEquals(14, detached.windows.first().equalFieldBytes)
        assertFalse(detached.windows.last().uniqueAnchor)
        assertFalse(detached.toString().contains("candidateFileOffset"))
        val invalid = report.copy(windows = listOf(report.windows.first().copy(matchCounts = listOf(2,1,1)),
            report.windows.last()))
        assertThrows(IllegalArgumentException::class.java) {
            FlexFuelComparisonReceipt.encode(compared.copy(crossOsFlexFuel = invalid), 123)
        }
        assertThrows(IllegalArgumentException::class.java) {
            com.camarodiag.gen5.knowledge.KnowledgeAssetChatEvidence.privateArchive(raw, invalid)
        }
    }

    @Test fun reportContainsOffsetsAndSizeChangesWithoutClaimingActivation() {
        val a=FlexFuelArchiveStore.Entry(FlexFuelArchiveStore.Role.REFERENCE,"a".repeat(64),4)
        val b=FlexFuelArchiveStore.Entry(FlexFuelArchiveStore.Role.E85,"b".repeat(64),5)
        val r=CalibrationBinaryComparer.compare(byteArrayOf(1,2,3,4),byteArrayOf(1,9,3,8,7))
        val compared=FlexFuelArchiveStore.Compared(a,b,r)
        val json=FlexFuelComparisonReceipt.encode(compared,123)
        assertEquals(2L,json.getLong("changedBytes"))
        assertEquals(1L,json.getLong("appendedBytes"))
        assertEquals(2,json.getJSONArray("changedRanges").length())
        assertFalse(json.getBoolean("activationVerified"))
        assertFalse(json.getBoolean("programmingAuthorized"))
        assertFalse(json.has("vin"))
        assertFalse(json.has("sourcePath"))
        assertThrows(IllegalArgumentException::class.java){
            FlexFuelComparisonReceipt.encode(compared.copy(result=r.copy(changedBytes=0)),123)
        }
    }

    @Test fun exportRejectsContradictoryStatisticsAndDigestIdentity(){
        val a=FlexFuelArchiveStore.Entry(FlexFuelArchiveStore.Role.REFERENCE,"a".repeat(64),6)
        val b=FlexFuelArchiveStore.Entry(FlexFuelArchiveStore.Role.E85,"b".repeat(64),6)
        val r=CalibrationBinaryComparer.compare(byteArrayOf(0,0,0,0,0,0),byteArrayOf(1,1,0,0,0,0))
        val pair=FlexFuelArchiveStore.Compared(a,b,r)
        val distribution=requireNotNull(r.distribution)
        assertEquals(2L,FlexFuelComparisonReceipt.encode(pair,123).getLong("changedBytes"))
        for(bad in listOf(
            r.copy(distribution=distribution.copy(changedBlocks=0)),
            r.copy(distribution=distribution.copy(longestChangedRun=1)),
            r.copy(distribution=distribution.copy(maxChangedBytesInBlock=1)),
            r.copy(changedRanges=emptyList(),omittedRangeCount=1)
        )){
            assertThrows(IllegalArgumentException::class.java){
                FlexFuelComparisonReceipt.encode(pair.copy(result=bad),123)
            }
        }
        assertThrows(IllegalArgumentException::class.java){
            FlexFuelComparisonReceipt.encode(pair.copy(candidate=b.copy(sha256=a.sha256)),123)
        }
        val identical=CalibrationBinaryComparer.compare(ByteArray(6),ByteArray(6))
        assertThrows(IllegalArgumentException::class.java){
            FlexFuelComparisonReceipt.encode(pair.copy(result=identical),123)
        }
        assertTrue(FlexFuelComparisonReceipt.encode(pair.copy(candidate=b.copy(sha256=a.sha256),
            result=identical),123).getBoolean("identical"))
    }

    @Test fun exportAcceptsTruncatedRangeListOnlyWhenRemainingRunsCanFit(){
        val a=FlexFuelArchiveStore.Entry(FlexFuelArchiveStore.Role.REFERENCE,"a".repeat(64),1200)
        val b=FlexFuelArchiveStore.Entry(FlexFuelArchiveStore.Role.E85,"b".repeat(64),1200)
        val r=CalibrationBinaryComparer.compare(ByteArray(1200),ByteArray(1200){if(it%2==0)1 else 0})
        val pair=FlexFuelArchiveStore.Compared(a,b,r)
        assertEquals(100,FlexFuelComparisonReceipt.encode(pair,123).getInt("omittedRangeCount"))
        val shifted=r.changedRanges.map{it.copy(startOffset=it.startOffset+200,
            endOffsetInclusive=it.endOffsetInclusive+200)}
        assertThrows(IllegalArgumentException::class.java){
            FlexFuelComparisonReceipt.encode(pair.copy(result=r.copy(changedRanges=shifted)),123)
        }
    }

    @Test fun cohortExportPreservesCandidateOrderAndRejectsDuplicateContent(){
        val a=FlexFuelArchiveStore.Entry(FlexFuelArchiveStore.Role.REFERENCE,"a".repeat(64),3)
        val b=FlexFuelArchiveStore.Entry(FlexFuelArchiveStore.Role.E85,"b".repeat(64),3)
        val c=FlexFuelArchiveStore.Entry(FlexFuelArchiveStore.Role.INTERMEDIATE,"c".repeat(64),3)
        val r=CalibrationCohortComparer.compare(byteArrayOf(0,0,0),listOf(byteArrayOf(1,1,0),byteArrayOf(1,0,0)))
        val compared=FlexFuelArchiveStore.ComparedCohort(a,listOf(b,c),r)
        val json=FlexFuelComparisonReceipt.encodeCohort(compared,123)
        val rows=json.getJSONArray("candidates")
        assertEquals(b.sha256,rows.getJSONObject(0).getString("sha256"))
        assertEquals(2,rows.getJSONObject(0).getInt("changedBytes"))
        assertEquals(c.sha256,rows.getJSONObject(1).getString("sha256"))
        assertEquals(1,rows.getJSONObject(1).getInt("changedBytes"))
        assertFalse(json.getBoolean("tableDefinitionsVerified"))
        assertThrows(IllegalArgumentException::class.java){
            FlexFuelComparisonReceipt.encodeCohort(compared.copy(candidates=listOf(b,b)),123)
        }
    }

    @Test fun failedArchiveOperationRefreshesInventoryInsteadOfReusingOldSelection(){
        val source=java.io.File("src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt").readText()
            .substringAfter("internal fun runFlexFuelArchive(").substringBefore("internal fun refreshFlexFuelArchive(")
        val failure=source.substringAfter("A failed operation may have exposed")
        assertTrue(failure.contains("flexFuelArchiveStore.list(token.scope)"))
        assertTrue(failure.contains("flexFuelArchiveStore.selected(token.scope,::guard)"))
        assertTrue(failure.contains("workingSelection=refreshed?.second"))
        assertFalse(failure.contains("workingSelection = previous?.workingSelection"))
        assertTrue(failure.contains("archiveContextCurrent(token)"))
    }

    @Test fun experimentalLayoutExportPreservesDecodedParametersAndIndependentRegionChecks(){
        val reader=com.camarodiag.gen5.knowledge.E39FlexFuelBinaryEvidence
        val stock=ByteArray(reader.SIZE).apply{
            "12639121".toByteArray().copyInto(this,0x20010)
            "12649183".toByteArray().copyInto(this,0x24010)
            "12645286".toByteArray().copyInto(this,0x27810)
            "12655337".toByteArray().copyInto(this,0x28010)
            "12650588".toByteArray().copyInto(this,0x38010)
            "12648907".toByteArray().copyInto(this,0xCB010)
        }
        val converted=stock.copyOf().apply{this[0x48328]=1;this[0x48329]=1}
        val other=stock.copyOf().apply{this[0x80000]=1}
        val a=FlexFuelArchiveStore.Entry(FlexFuelArchiveStore.Role.REFERENCE,"a".repeat(64),stock.size.toLong())
        val b=FlexFuelArchiveStore.Entry(FlexFuelArchiveStore.Role.E85,"b".repeat(64),stock.size.toLong())
        val c=FlexFuelArchiveStore.Entry(FlexFuelArchiveStore.Role.INTERMEDIATE,"c".repeat(64),stock.size.toLong())
        val layout=requireNotNull(reader.compareCandidateLayout(stock,converted))
        val pair=FlexFuelArchiveStore.Compared(a,b,CalibrationBinaryComparer.compare(stock,converted),layout)
        val evidence=FlexFuelComparisonReceipt.encode(pair,123).getJSONObject("experimentalE39Layout")
        assertEquals("DISABLED",evidence.getJSONObject("referenceParameters").getString("activationParameter"))
        assertEquals("ENABLED",evidence.getJSONObject("candidateParameters").getString("activationParameter"))
        assertEquals("PHYSICAL",evidence.getJSONObject("candidateParameters").getString("sensorParameter"))
        assertEquals(2,evidence.getInt("changedParameterBytes"))
        assertEquals(2,evidence.getJSONArray("additiveRegions").length())
        assertFalse(evidence.getBoolean("checksumVerified"))
        assertFalse(evidence.getBoolean("activationVerified"))
        assertFalse(evidence.getBoolean("programmingAuthorized"))
        assertThrows(IllegalArgumentException::class.java){
            FlexFuelComparisonReceipt.encode(pair.copy(experimentalLayout=layout.copy(unexpectedChangeCount=1)),123)
        }
        assertTrue(FlexFuelComparisonReceipt.encode(pair.copy(experimentalLayout=null),123).isNull("experimentalE39Layout"))
        val cohort=FlexFuelArchiveStore.ComparedCohort(a,listOf(b,c),
            CalibrationCohortComparer.compare(stock,listOf(converted,other)),
            listOf(layout,reader.compareCandidateLayout(stock,other)))
        val rows=FlexFuelComparisonReceipt.encodeCohort(cohort,123).getJSONArray("candidates")
        assertEquals(2,rows.getJSONObject(0).getJSONObject("experimentalE39Layout").getInt("changedParameterBytes"))
        assertEquals(1,rows.getJSONObject(1).getJSONObject("experimentalE39Layout").getInt("otherChangedBytes"))
    }

    @Test fun shortLayoutExportReportsOnlyPresentBytes() {
        val reader=com.camarodiag.gen5.knowledge.E39FlexFuelBinaryEvidence
        val prefix=reader.CANDIDATE_MISSING_PREFIX
        val stock=ByteArray(reader.SHORT_SIZE).apply{
            "12639121".toByteArray().copyInto(this,0x20010-prefix)
            "12649183".toByteArray().copyInto(this,0x24010-prefix)
            "12645286".toByteArray().copyInto(this,0x27810-prefix)
            "12655337".toByteArray().copyInto(this,0x28010-prefix)
            "12650588".toByteArray().copyInto(this,0x38010-prefix)
            "12648907".toByteArray().copyInto(this,0xCB010-prefix)
        }
        val converted=stock.copyOf().apply{this[0x48328-prefix]=1}
        val a=FlexFuelArchiveStore.Entry(FlexFuelArchiveStore.Role.REFERENCE,"a".repeat(64),stock.size.toLong())
        val b=FlexFuelArchiveStore.Entry(FlexFuelArchiveStore.Role.E85,"b".repeat(64),stock.size.toLong())
        val layout=requireNotNull(reader.compareCandidateLayout(stock,converted))
        val pair=FlexFuelArchiveStore.Compared(a,b,CalibrationBinaryComparer.compare(stock,converted),layout)
        val evidence=FlexFuelComparisonReceipt.encode(pair,123).getJSONObject("experimentalE39Layout")
        assertEquals(prefix,evidence.getInt("candidateMissingPrefixBytes"))
        assertEquals(stock.size.toLong(),evidence.getLong("comparedPresentFileBytes"))
        assertFalse(evidence.getBoolean("missingPrefixCompared"))
        assertEquals(1,evidence.getInt("changedParameterBytes"))
        assertFalse(evidence.getBoolean("programmingAuthorized"))
        assertThrows(IllegalArgumentException::class.java){
            FlexFuelComparisonReceipt.encode(pair.copy(experimentalLayout=layout.copy(candidateMissingPrefixBytes=0)),123)
        }
    }

    @Test fun mixedSizeReceiptKeepsRawAndAlignedEvidenceSeparate() {
        val stock = ByteArray(3_145_728).apply {
            "12639121".toByteArray().copyInto(this, 0x20010)
            "12649183".toByteArray().copyInto(this, 0x24010)
            "12645286".toByteArray().copyInto(this, 0x27810)
            "12655337".toByteArray().copyInto(this, 0x28010)
            "12650588".toByteArray().copyInto(this, 0x38010)
            "12648907".toByteArray().copyInto(this, 0xCB010)
        }
        val short = stock.copyOfRange(160, stock.size).apply { this[0x48328-160] = 1 }
        val a = FlexFuelArchiveStore.Entry(FlexFuelArchiveStore.Role.REFERENCE,"a".repeat(64),stock.size.toLong())
        val b = FlexFuelArchiveStore.Entry(FlexFuelArchiveStore.Role.OTHER,"b".repeat(64),short.size.toLong())
        val aligned = requireNotNull(com.camarodiag.gen5.data.obd.Lfx2012SegmentEvidence.compareCrossLength(stock,short))
        val pair = FlexFuelArchiveStore.Compared(a,b,CalibrationBinaryComparer.compare(stock,short),alignedLfx2012=aligned)
        val json = FlexFuelComparisonReceipt.encode(pair,123)
        assertEquals("EQUAL_PHYSICAL_FILE_OFFSETS",json.getString("comparisonCoordinates"))
        val overlap = json.getJSONObject("alignedLfx2012")
        assertEquals(160,overlap.getInt("candidateMissingPrefixBytes"))
        assertEquals(1,overlap.getInt("experimentalWindowDifferentBytes"))
        assertFalse(overlap.getBoolean("rawFilesIdentical"))
        assertFalse(overlap.getBoolean("programmingAuthorized"))
        assertTrue(json.isNull("experimentalE39Layout"))
        assertThrows(IllegalArgumentException::class.java){
            FlexFuelComparisonReceipt.encode(pair.copy(alignedLfx2012=aligned.copy(referenceSize=short.size)),123)
        }
    }

    @Test fun sameLengthSegmentReceiptReconcilesTotalsAndExperimentalWindow() {
        val reader = com.camarodiag.gen5.knowledge.E39FlexFuelBinaryEvidence
        val stock = ByteArray(reader.SIZE).apply {
            "12639121".toByteArray().copyInto(this, 0x20010)
            "12649183".toByteArray().copyInto(this, 0x24010)
            "12645286".toByteArray().copyInto(this, 0x27810)
            "12655337".toByteArray().copyInto(this, 0x28010)
            "12650588".toByteArray().copyInto(this, 0x38010)
            "12648907".toByteArray().copyInto(this, 0xCB010)
        }
        val other = stock.copyOf().apply { this[0x48328] = 1; this[1000] = 1 }
        val a = FlexFuelArchiveStore.Entry(FlexFuelArchiveStore.Role.REFERENCE,"a".repeat(64),stock.size.toLong())
        val b = FlexFuelArchiveStore.Entry(FlexFuelArchiveStore.Role.OTHER,"b".repeat(64),other.size.toLong())
        val segment = requireNotNull(com.camarodiag.gen5.data.obd.Lfx2012SegmentEvidence.compare(stock,other))
        val pair = FlexFuelArchiveStore.Compared(a,b,CalibrationBinaryComparer.compare(stock,other),
            reader.compareCandidateLayout(stock,other),sameLengthLfx2012=segment)
        val json = FlexFuelComparisonReceipt.encode(pair,123).getJSONObject("sameLengthLfx2012")
        assertEquals(1,json.getInt("precalibrationDifferentBytes"))
        assertEquals(1,json.getInt("experimentalWindowDifferentBytes"))
        assertFalse(json.getBoolean("rawFilesIdentical"))
        assertFalse(json.getBoolean("programmingAuthorized"))
        assertThrows(IllegalArgumentException::class.java){
            FlexFuelComparisonReceipt.encode(pair.copy(sameLengthLfx2012=segment.copy(precalibrationDifferentBytes=0)),123)
        }
        assertThrows(IllegalArgumentException::class.java){
            FlexFuelComparisonReceipt.encode(pair.copy(sameLengthLfx2012=segment.copy(experimentalWindowDifferentBytes=0)),123)
        }
    }

    @Test fun delayedExportRevalidatesExperimentalInterpretationAsWellAsBinaryStatistics(){
        val source=java.io.File("src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt").readText()
        val pair=source.substringAfter("internal fun exportFlexFuelComparison(")
            .substringBefore("internal fun exportFlexFuelCohort(")
        assertTrue(pair.contains("actual.experimentalLayout==expected.experimentalLayout"))
        assertTrue(pair.contains("actual.alignedLfx2012==expected.alignedLfx2012"))
        assertTrue(pair.contains("actual.sameLengthLfx2012==expected.sameLengthLfx2012"))
        val cohort=source.substringAfter("internal fun exportFlexFuelCohort(")
            .substringBefore("internal fun cancelFlexFuelArchiveComparison(")
        assertTrue(cohort.contains("actual.experimentalLayouts==expected.experimentalLayouts"))
    }
}
