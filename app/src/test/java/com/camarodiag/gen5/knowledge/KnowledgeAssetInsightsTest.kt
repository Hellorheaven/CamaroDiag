package com.camarodiag.gen5.knowledge

import org.junit.Assert.*
import org.junit.Test

class KnowledgeAssetInsightsTest {
    private val base=KnowledgeAssetChatEvidence.Comparison(100,100,5,3,false,
        KnowledgeAssetAnalysis.RegionComparison(KnowledgeAssetAnalysis.RegionStatus.NO_REVIEWED_LAYOUT),emptyList())
    @Test fun lengthAndBinaryDifferencesAreSeparate(){
        val longer=KnowledgeAssetInsights.analyze(base.copy(localSize=110))
        assertEquals(KnowledgeAssetInsights.Status.DIFFERENT_LENGTH,longer.status)
        assertEquals(100,longer.commonBytes);assertEquals(10,longer.appendedBytes);assertEquals(0,longer.missingBytes)
        assertEquals(5.0,longer.differencePercent,0.00001)
        val shorter=KnowledgeAssetInsights.analyze(base.copy(localSize=80))
        assertEquals(20,shorter.missingBytes);assertEquals(80,shorter.commonBytes)
        val identical=KnowledgeAssetInsights.analyze(base.copy(changedBytes=0,changedRanges=0,identical=true))
        assertEquals(KnowledgeAssetInsights.Status.IDENTICAL,identical.status)
        val suffix=KnowledgeAssetInsights.analyze(base.copy(localSize=101,changedBytes=0,changedRanges=0))
        assertEquals(KnowledgeAssetInsights.Status.DIFFERENT_LENGTH,suffix.status)
        assertEquals(KnowledgeAssetInsights.Distribution.NO_CHANGES,identical.distribution)
        assertEquals(KnowledgeAssetInsights.Distribution.NO_CHANGES,suffix.distribution)
        assertEquals(1,suffix.appendedBytes)
        assertEquals(KnowledgeAssetInsights.Distribution.UNCLASSIFIED,longer.distribution)
        assertNull(identical.coverage)
        assertNull(suffix.coverage)
        assertFalse(longer.compatibilityConfirmed);assertFalse(longer.executionAuthorized)
    }
    @Test fun coverageAndUnclassifiedDifferencesStayDistinct(){
        val region=KnowledgeAssetAnalysis.RegionComparison(KnowledgeAssetAnalysis.RegionStatus.REFERENCE_REGIONS_ONLY,listOf(
            KnowledgeAssetAnalysis.RegionCount("program",1,30,0),
            KnowledgeAssetAnalysis.RegionCount("calibration",2,40,3)),30,2)
        val report=KnowledgeAssetInsights.analyze(base.copy(regions=region))
        assertEquals(KnowledgeAssetInsights.Coverage(70,100,3,2),report.coverage)
        assertEquals(KnowledgeAssetInsights.Distribution.PARTIALLY_CLASSIFIED,report.distribution)
        assertEquals(listOf("calibration"),report.affectedRegions)
    }
    @Test fun tableInterpretationCountsOnlyAlignedValues(){
        fun field(n:Int)=KnowledgeTableComparison.FieldReport("unit",4,n,0.0,1.0,0.0,1.0,0.0,if(n==0)0.0 else 1.0)
        val axis=KnowledgeTableComparison.FieldReport("unit",2,0,0.0,1.0,0.0,1.0,0.0,0.0)
        fun table(id:String,status:KnowledgeTableComparison.TableStatus,values:KnowledgeTableComparison.FieldReport?)=
            KnowledgeTableComparison.TableReport(id,KnowledgeText("Fixture","Fixture"),2,2,status,
                if(status==KnowledgeTableComparison.TableStatus.ALIGNED)axis else null,
                if(status==KnowledgeTableComparison.TableStatus.ALIGNED)axis else null,values)
        val t=KnowledgeTableComparison.Report(KnowledgeTableComparison.Status.REVIEWED_PAIR,listOf(
            table("a",KnowledgeTableComparison.TableStatus.ALIGNED,field(1)),
            table("b",KnowledgeTableComparison.TableStatus.ALIGNED,field(0)),
            table("c",KnowledgeTableComparison.TableStatus.AXES_UNALIGNED,null),
            table("d",KnowledgeTableComparison.TableStatus.INVALID_NUMERIC_DATA,null)))
        val report=KnowledgeAssetInsights.analyze(base.copy(tables=t))
        assertEquals(KnowledgeAssetInsights.TableCounts(1,1,1,1),report.tables)
        assertFalse(report.publicationAuthorized)
    }
    @Test fun inconsistentEvidenceIsRejected(){
        val badRegion=KnowledgeAssetAnalysis.RegionComparison(KnowledgeAssetAnalysis.RegionStatus.REFERENCE_REGIONS_ONLY,
            listOf(KnowledgeAssetAnalysis.RegionCount("program",1,30,1)),70,0)
        for(bad in listOf(base.copy(changedBytes=101),base.copy(changedBytes=0),base.copy(identical=true),
            base.copy(changedRanges=6),base.copy(changedBytes=99,changedRanges=3),base.copy(regions=badRegion),
            base.copy(regions=KnowledgeAssetAnalysis.RegionComparison(KnowledgeAssetAnalysis.RegionStatus.DIFFERENT_LENGTH)))){
            assertTrue(runCatching{KnowledgeAssetInsights.analyze(bad)}.isFailure)
        }
    }

    @Test fun malformedAlignedRowsNeverInflateUnchangedOrChangedCounts(){
        val good=KnowledgeTableComparison.FieldReport("unit",1,0,1.0,1.0,1.0,1.0,0.0,0.0)
        val row=KnowledgeTableComparison.TableReport("a",KnowledgeText("Essence","Gasoline"),
            1,1,KnowledgeTableComparison.TableStatus.ALIGNED,null,null,good)
        val bad=listOf(row.copy(id="bad-delta",values=good.copy(maxDelta=1.0)),
            row.copy(id="bad-count",rows=2),
            row.copy(id="missing-values",values=null))
        val t=KnowledgeTableComparison.Report(KnowledgeTableComparison.Status.REVIEWED_PAIR,listOf(row)+bad)
        val report=KnowledgeAssetInsights.analyze(base.copy(tables=t))
        assertEquals(KnowledgeAssetInsights.TableCounts(0,1,0,3),report.tables)
        assertThrows(IllegalArgumentException::class.java){
            KnowledgeAssetInsights.analyze(base.copy(tables=t.copy(tables=listOf(row,row))))
        }
    }
}
