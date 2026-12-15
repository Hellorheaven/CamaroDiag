package com.camarodiag.gen5.ui

import com.camarodiag.gen5.data.obd.CalibrationBinaryComparer
import com.camarodiag.gen5.data.obd.CalibrationCohortComparer
import org.junit.Assert.*
import org.junit.Test

class FlexFuelComparisonReceiptTest {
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
        val source=java.io.File("src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt").readText()
            .substringAfter("private fun runFlexFuelArchive(").substringBefore("internal fun refreshFlexFuelArchive(")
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
            "12655337".toByteArray().copyInto(this,0x28010)
            "12650588".toByteArray().copyInto(this,0x38010)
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
            "12655337".toByteArray().copyInto(this,0x28010-prefix)
            "12650588".toByteArray().copyInto(this,0x38010-prefix)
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

    @Test fun delayedExportRevalidatesExperimentalInterpretationAsWellAsBinaryStatistics(){
        val source=java.io.File("src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt").readText()
        val pair=source.substringAfter("internal fun exportFlexFuelComparison(")
            .substringBefore("internal fun exportFlexFuelCohort(")
        assertTrue(pair.contains("actual.experimentalLayout==expected.experimentalLayout"))
        val cohort=source.substringAfter("internal fun exportFlexFuelCohort(")
            .substringBefore("internal fun cancelFlexFuelArchiveComparison(")
        assertTrue(cohort.contains("actual.experimentalLayouts==expected.experimentalLayouts"))
    }
}
