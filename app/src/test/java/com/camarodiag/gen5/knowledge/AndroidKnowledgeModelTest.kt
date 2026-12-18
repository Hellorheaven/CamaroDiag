package com.camarodiag.gen5.knowledge

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class AndroidKnowledgeModelTest {
    private val source=KnowledgeReference(KnowledgeSource("fixture","Fixture","Fixture","https://example.invalid"),"Fixture")
    private val hit=KnowledgeHit(KnowledgeEntry("fixture.record","dtc:P0300",emptyMap(),emptyList(),
        KnowledgeText("Hypothèse documentaire","Documentary hypothesis"),KnowledgeText("Fixture","Fixture"),listOf(source)),
        KnowledgeApplicability.UNKNOWN,1,conditionMet=false)
    private val evidence=KnowledgeChat.Result(KnowledgeChat.Intent.DIAGNOSE,listOf(hit))
    private class Fake:AndroidKnowledgeModel.Backend{
        var generated=0;var downloaded=0;var checked=0
        var output:String?="""{"claims":[{"text":"A documentary hypothesis.","references":["E1"]}]}"""
        var availability=AndroidKnowledgeModel.Availability.AVAILABLE
        var operation:suspend ()->Unit={}
        var downloadOperation:()->Unit={}
        var guardAfterGeneration=true
        var lastPrompt=""
        override suspend fun status(guard:suspend ()->Unit):AndroidKnowledgeModel.Availability{
            guard();checked++;return availability
        }
        override suspend fun download(guard:suspend ()->Unit,onProgress:(Long?)->Unit):AndroidKnowledgeModel.Availability{
            guard();downloaded++;downloadOperation();onProgress(1024);guard();return availability
        }
        override suspend fun generate(prompt:String,guard:suspend ()->Unit):String?{
            guard();generated++;lastPrompt=prompt;operation();if(guardAfterGeneration)guard();return output
        }
    }
    @Test fun staleUnavailableInferenceNeverReturnsToReplacementContext()=runBlocking{
        val fake=Fake()
        val runner=AndroidKnowledgeModel.Runner(fake)
        fake.output=null
        fake.guardAfterGeneration=false
        var current=true
        fake.operation={current=false}
        val assertCurrent={if(!current)throw CancellationException("Replacement context")}
        val ranked=evidence.copy(checks=listOf(KnowledgeDialogue.Check.SOURCES))
        val group=KnowledgeScanGroup(3,"7E8",setOf("P0300"))
        val context=KnowledgeScanContext(false,emptySet(),emptyList(),advertisedWithoutVerifiedMeasurement=setOf(12))
        val operations:List<suspend ()->Unit> = listOf(
            {runner.draft(evidence,false,assertCurrent);Unit},
            {runner.rank(ranked,assertCurrent);Unit},
            {runner.reviewScan(group,context,listOf(hit),assertCurrent);Unit}
        )
        for(operation in operations){
            current=true
            try{operation();fail("Expected cancellation for obsolete unavailable result")}
            catch(_:CancellationException){}
        }
        assertEquals(3,fake.generated)
    }

    @Test fun gdsHistoryReviewIsLocalMinimizedAndCancelledWithSession()=runBlocking{
        val fake=Fake()
        val runner=AndroidKnowledgeModel.Runner(fake)
        val first=ByteArray(92)
        val second=first.copyOf()
        first[2]=0x21
        second[2]=0x31
        val layout=com.camarodiag.gen5.data.obd.GdsCalibrationHistoryPreview.Layout.PER_SLOT_COUNTER
        val order=com.camarodiag.gen5.data.obd.GdsCalibrationHistoryPreview.ByteOrder.BIG_ENDIAN
        val a=com.camarodiag.gen5.data.obd.GdsCalibrationHistoryPreview.decode(first,layout,order)!!
        val b=com.camarodiag.gen5.data.obd.GdsCalibrationHistoryPreview.decode(second,layout,order)!!
        fake.output="""{"checks":["COMPARE_CONDITIONS","DOCUMENTATION","MISSING_MEASUREMENTS"]}"""
        val result=runner.reviewGdsHistory(a,b){}
        assertEquals(AndroidKnowledgeModel.Outcome.GENERATED,result.outcome)
        assertEquals(3,result.checks.size)
        assertTrue(fake.lastPrompt.contains("camarodiag-local-gds-history-review-v1"))
        assertFalse(fake.lastPrompt.contains(a.payloadSha256))
        assertFalse(fake.lastPrompt.contains(b.payloadSha256))
        assertFalse(fake.lastPrompt.contains(a.slots.first().rawBytesHex))
        assertFalse(fake.lastPrompt.contains(b.slots.first().rawBytesHex))
        val before=fake.generated
        assertEquals(AndroidKnowledgeModel.Outcome.NO_EVIDENCE,runner.reviewGdsHistory(a,a){}.outcome)
        assertEquals(before,fake.generated)
        var current=true
        fake.operation={current=false}
        try{
            runner.reviewGdsHistory(a,b){if(!current)throw CancellationException("GDS context replaced")}
            fail("Expected stale GDS model review to be cancelled")
        }catch(_:CancellationException){}
    }

    @Test fun downloadProgressIsNotPublishedAfterAccountContextChanges()=runBlocking{
        val fake=Fake()
        val runner=AndroidKnowledgeModel.Runner(fake)
        var current=true
        fake.downloadOperation={current=false}
        val progress=mutableListOf<Long?>()
        try{
            runner.download({if(!current)throw CancellationException("Account changed")}){progress.add(it)}
            fail("Expected cancellation")
        }catch(_:CancellationException){}
        assertTrue(progress.isEmpty())
    }

    @Test fun contextBudgetReservesOutputAndRejectsInvalidCounts(){
        assertTrue(AndroidKnowledgeModel.fitsContext(3488,4000))
        assertFalse(AndroidKnowledgeModel.fitsContext(3489,4000))
        assertFalse(AndroidKnowledgeModel.fitsContext(0,4000))
        assertFalse(AndroidKnowledgeModel.fitsContext(-1,4000))
        assertFalse(AndroidKnowledgeModel.fitsContext(1,512))
        assertFalse(AndroidKnowledgeModel.fitsContext(Int.MAX_VALUE,4000))
        assertFalse(AndroidKnowledgeModel.fitsContext(1,Int.MIN_VALUE))
    }
    @Test fun explicitStatusAndDownloadNeverGenerateAndNoEvidenceNeverCallsModel()=runBlocking{
        val fake=Fake();val runner=AndroidKnowledgeModel.Runner(fake)
        assertEquals(AndroidKnowledgeModel.Availability.AVAILABLE,runner.status{})
        assertEquals(1,fake.checked);assertEquals(0,fake.downloaded)
        val progress=mutableListOf<Long?>()
        runner.download({}){progress.add(it)}
        assertEquals(listOf(1024L),progress)
        assertEquals(1,fake.downloaded);assertEquals(0,fake.generated)
        val empty=runner.draft(evidence.copy(hits=emptyList()),false){}
        assertEquals(AndroidKnowledgeModel.Outcome.NO_EVIDENCE,empty.outcome)
        assertEquals(0,fake.generated)
    }
    @Test fun validDraftAndInvalidModelFailuresPreserveDocumentaryResult()=runBlocking{
        val fake=Fake();val runner=AndroidKnowledgeModel.Runner(fake)
        val generated=runner.draft(evidence,false){}
        assertEquals(AndroidKnowledgeModel.Outcome.GENERATED,generated.outcome)
        assertEquals(listOf("fixture.record"),generated.draft!!.claims.single().recordIds)
        assertFalse(fake.lastPrompt.contains("fixture.record"))
        fake.output="""{"claims":[{"text":"Invented","references":["E9"]}]}"""
        assertEquals(AndroidKnowledgeModel.Outcome.FAILED,runner.draft(evidence,false){}.outcome)
        fake.output=null
        assertEquals(AndroidKnowledgeModel.Outcome.UNAVAILABLE,runner.draft(evidence,false){}.outcome)
        fake.operation={error("Backend failure")}
        assertEquals(AndroidKnowledgeModel.Outcome.FAILED,runner.draft(evidence,false){}.outcome)
        assertEquals(listOf(hit),evidence.hits)
    }
    @Test fun rankingUsesClosedOutputAndPreservesFallback()=runBlocking{
        val fake=Fake()
        val runner=AndroidKnowledgeModel.Runner(fake)
        val a=evidence.copy(checks=listOf(KnowledgeDialogue.Check.SOURCES))
        fake.output="""{"selected":["E1"],"checks":["consult_documented_sources"]}"""
        val r=runner.rank(a){}
        assertEquals(AndroidKnowledgeModel.Outcome.GENERATED,r.outcome)
        assertEquals(listOf(0),r.selection!!.orderedIndices)
        assertEquals(a.hits,KnowledgeModelRanking.apply(a,r.selection!!).hits)
        assertFalse(fake.lastPrompt.contains("fixture.record"))
        assertFalse(fake.lastPrompt.contains("Documentary hypothesis"))
        fake.output="""{"selected":["E9"],"checks":["consult_documented_sources"]}"""
        assertEquals(AndroidKnowledgeModel.Outcome.FAILED,runner.rank(a){}.outcome)
        fake.output=null
        assertEquals(AndroidKnowledgeModel.Outcome.UNAVAILABLE,runner.rank(a){}.outcome)
        val n=fake.generated
        assertEquals(AndroidKnowledgeModel.Outcome.NO_EVIDENCE,runner.rank(a.copy(hits=emptyList())){}.outcome)
        assertEquals(n,fake.generated)
    }
    @Test fun rankingCancellationAndTimeoutNeverReturnSelection()=runBlocking{
        val fake=Fake()
        val a=evidence.copy(checks=listOf(KnowledgeDialogue.Check.SOURCES))
        fake.output="""{"selected":["E1"],"checks":["consult_documented_sources"]}"""
        fake.operation={delay(500)}
        assertEquals(AndroidKnowledgeModel.Outcome.FAILED,AndroidKnowledgeModel.Runner(fake,20).rank(a){}.outcome)
        var current=true
        fake.operation={current=false}
        try{
            AndroidKnowledgeModel.Runner(fake).rank(a){if(!current)throw CancellationException("Context changed")}
            fail("Expected cancellation")
        }catch(_:CancellationException){}
    }
    @Test fun timeoutAndChangedContextNeverReturnDraft()=runBlocking{
        val fake=Fake();val runner=AndroidKnowledgeModel.Runner(fake,generationTimeoutMs=20)
        fake.operation={delay(500)}
        assertEquals(AndroidKnowledgeModel.Outcome.FAILED,runner.draft(evidence,false){}.outcome)
        val normal=AndroidKnowledgeModel.Runner(fake)
        var current=true
        fake.operation={current=false}
        try{
            normal.draft(evidence,false){if(!current)throw CancellationException("Account changed")}
            fail("Expected cancellation")
        }catch(_:CancellationException){}
        current=true;fake.operation={}
        assertEquals(AndroidKnowledgeModel.Outcome.GENERATED,normal.draft(evidence,false){}.outcome)
    }
    @Test fun scanReviewUsesMeasurementsButNotVehicleIdentifiersAndRetainsAllChecks()=runBlocking{
        val fake=Fake()
        val runner=AndroidKnowledgeModel.Runner(fake)
        val group=KnowledgeScanGroup(3,"7E8",setOf("P0300"))
        val context=KnowledgeScanContext(false,emptySet(),emptyList(),
            liveMeasurements=listOf(KnowledgeScanMeasurement(5,KnowledgeText("Private label","Private label"),90.0,"°C",false)),
            advertisedWithoutVerifiedMeasurement=setOf(12))
        fake.output="""{"checks":["MISSING_MEASUREMENTS","OPERATING_CONDITIONS","DOCUMENTATION"]}"""
        val result=runner.reviewScan(group,context,listOf(hit)){}
        assertEquals(AndroidKnowledgeModel.Outcome.GENERATED,result.outcome)
        assertEquals(listOf(KnowledgeScanModel.Check.MISSING_MEASUREMENTS,KnowledgeScanModel.Check.OPERATING_CONDITIONS,KnowledgeScanModel.Check.DOCUMENTATION),result.checks)
        assertTrue(fake.lastPrompt.contains("P0300"))
        assertTrue(fake.lastPrompt.contains("90"))
        for(value in listOf("7E8","Private label","fixture.record","Documentary hypothesis"))assertFalse(fake.lastPrompt.contains(value))
        for(invalid in listOf("""{"checks":["DOCUMENTATION"]}""",
            """{"checks":["DOCUMENTATION","DOCUMENTATION","OPERATING_CONDITIONS"]}""",
            """{"checks":["DOCUMENTATION","OPERATING_CONDITIONS","FREEZE_FRAME"]}""")){
            fake.output=invalid
            assertEquals(AndroidKnowledgeModel.Outcome.FAILED,runner.reviewScan(group,context,listOf(hit)){}.outcome)
        }
        val count=fake.generated
        val empty=KnowledgeScanContext(false,emptySet(),emptyList())
        assertEquals(AndroidKnowledgeModel.Outcome.NO_EVIDENCE,runner.reviewScan(group,empty,listOf(hit)){}.outcome)
        assertEquals(AndroidKnowledgeModel.Outcome.NO_EVIDENCE,runner.reviewScan(group,context,listOf(hit.copy(entry=hit.entry.copy(safetyCritical=true)))){}.outcome)
        assertEquals(count,fake.generated)
    }

    @Test fun scanReviewCannotReturnResultsAfterContextChange()=runBlocking{
        val fake=Fake()
        val group=KnowledgeScanGroup(3,"7E8",setOf("P0300"))
        val context=KnowledgeScanContext(false,emptySet(),emptyList(),advertisedWithoutVerifiedMeasurement=setOf(12))
        fake.output="""{"checks":["MISSING_MEASUREMENTS","DOCUMENTATION"]}"""
        var current=true
        fake.operation={current=false}
        try{
            AndroidKnowledgeModel.Runner(fake).reviewScan(group,context,listOf(hit)){if(!current)throw CancellationException("Context changed")}
            fail("Expected cancellation")
        }catch(_:CancellationException){}
    }

    @Test fun scanReviewIncludesMode06AndPrioritizesOutlyingNumericRelationsInBoundedPacket()=runBlocking{
        val fake=Fake()
        val group=KnowledgeScanGroup(3,"7E8",setOf("P0300"))
        val row=KnowledgeMonitorMeasurement(0xA2,12,0x24,"misfire-cylinder-1","misfire-cycle-count",
            12.0,0.0,10.0,"count","ABOVE")
        val context=KnowledgeScanContext(false,emptySet(),emptyList(),monitors=KnowledgeMonitorContext(
            List(20){row.copy(value=5.0,numericRelation="WITHIN")}+row,setOf(1),false))
        val packet=requireNotNull(KnowledgeScanModel.prepare(group,context,listOf(hit)))
        val payload=org.json.JSONObject(packet.payload)
        assertEquals(21,payload.getInt("monitorResultCount"))
        assertEquals(16,payload.getJSONArray("monitorResults").length())
        assertEquals("ABOVE",payload.getJSONArray("monitorResults").getJSONObject(0).getString("numericRelation"))
        assertFalse(payload.getBoolean("monitorInventoryComplete"))
        assertFalse(packet.payload.contains("7E8"))
        fake.output="""{"checks":["MONITOR_RESULTS","MISSING_MEASUREMENTS","DOCUMENTATION"]}"""
        val result=AndroidKnowledgeModel.Runner(fake).reviewScan(group,context,listOf(hit)){}
        assertEquals(AndroidKnowledgeModel.Outcome.GENERATED,result.outcome)
        assertEquals(KnowledgeScanModel.Check.MONITOR_RESULTS,result.checks.first())
        fake.output="""{"checks":["MONITOR_RESULTS","DOCUMENTATION"]}"""
        assertEquals(AndroidKnowledgeModel.Outcome.FAILED,AndroidKnowledgeModel.Runner(fake).reviewScan(group,context,listOf(hit)){}.outcome)
    }

    @Test fun comparisonReviewKeepsSourceAliasesAndRequiresEveryReviewCategory()=runBlocking{
        val fake=Fake()
        val key=KnowledgeScanComparison.Key(3,"7E8")
        val result=KnowledgeScanComparison.Result(
            listOf(KnowledgeScanComparison.Change(key,setOf("P0300"),setOf("P0301"),setOf("P0302"))),
            setOf(KnowledgeScanComparison.Key(7,"7E9")),
            listOf(KnowledgeScanComparison.MeasurementChange("7E8",12,KnowledgeText("Private label","Private label"),800.0,750.0,"rpm")))
        fake.output="""{"checks":["COMPARE_CONDITIONS","NEW_CODES","PERSISTENT_CODES","NON_REOBSERVED_CODES","MISSING_MEASUREMENTS","DOCUMENTATION"]}"""
        val runner=AndroidKnowledgeModel.Runner(fake)
        val answer=runner.reviewComparison(result){}
        assertEquals(AndroidKnowledgeModel.Outcome.GENERATED,answer.outcome)
        assertEquals(6,answer.checks.size)
        assertEquals(KnowledgeScanModel.Check.COMPARE_CONDITIONS,answer.checks.first())
        assertTrue(fake.lastPrompt.contains("S1"))
        assertTrue(fake.lastPrompt.contains("P0302"))
        for(value in listOf("7E8","7E9","Private label"))assertFalse(fake.lastPrompt.contains(value))
        fake.output="""{"checks":["DOCUMENTATION"]}"""
        assertEquals(AndroidKnowledgeModel.Outcome.FAILED,runner.reviewComparison(result){}.outcome)
        val count=fake.generated
        assertEquals(AndroidKnowledgeModel.Outcome.NO_EVIDENCE,runner.reviewComparison(KnowledgeScanComparison.Result(emptyList(),emptySet())){}.outcome)
        assertEquals(count,fake.generated)
    }

}
