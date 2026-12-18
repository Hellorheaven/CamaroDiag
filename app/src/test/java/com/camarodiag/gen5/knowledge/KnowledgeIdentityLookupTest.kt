package com.camarodiag.gen5.knowledge

import com.camarodiag.gen5.data.obd.Lfx2012IdentityComparison
import com.camarodiag.gen5.data.obd.ObdEcuIdentification
import com.camarodiag.gen5.data.obd.ObdMode09IdentityEvidence
import org.junit.Assert.*
import org.junit.Test

class KnowledgeIdentityLookupTest {
    private val vin="2G1FA1E3XC0000001"
    private val context=KnowledgeContext("Chevrolet","Camaro",2012,"LFX")
    private val source=KnowledgeSource("fixture","Fixture","Fixture","https://example.invalid/ref")
    private val ids=listOf("12612345","12612346")
    private val cvns=listOf("1234ABCD","5678ABCD")
    private fun capture(name:String="ECM E39"):Lfx2012IdentityComparison.Capture {
        fun record(values:List<String>)=ObdMode09IdentityEvidence(recordsByResponder=mapOf("7E8" to values))
        val observed=ObdEcuIdentification(vin,ids,cvns,listOf(name),listOf("7E8"),
            mapOf(2 to record(listOf(vin)),4 to record(ids),6 to record(cvns),10 to record(listOf(name))))
        val candidate=Lfx2012IdentityComparison.capture(observed,vin,Lfx2012IdentityComparison.Source.ELM,false,1L)
        return requireNotNull(Lfx2012IdentityComparison.confirmStableCapture(candidate,vin,"7E8",vin,"7E8"))
    }
    private fun reference(id:String,calibrations:List<Pair<String,String?>>,engine:String="LFX",family:String="E39")=
        AssetReference(id,"firmware","bin","GM",family,"ECM",null,null,null,calibrations,
            listOf(AssetVariant("Chevrolet","Camaro",2012,2012,emptyList(),engine,scopeRestricted=false)),listOf(source.id),"manufacturer")
    @Test fun independentInventoryMatchNeverBecomesPairedIdentityOrBinaryMatch(){
        val observed=requireNotNull(KnowledgeIdentityObservation.fromCapture(capture(),vin,true))
        val swapped=reference("fixture.swapped",listOf(ids[0] to cvns[1],ids[1] to cvns[0]))
        val partial=reference("fixture.partial",listOf(ids[0] to "11111111"))
        val unrelated=reference("fixture.unrelated",listOf(ids[0] to cvns[0]),engine="LS3")
        val other=reference("fixture.family",listOf(ids[0] to cvns[0]),family="E39A")
        val c=KnowledgeCorpus(1,emptyList(),assets=KnowledgeAssetCatalog(references=listOf(partial,swapped,unrelated,other)),
            sourceIndex=mapOf(source.id to KnowledgeReference(source,"Fixture")))
        val results=KnowledgeIdentityLookup.find(c,context,observed)
        assertEquals(listOf(swapped.id,partial.id),results.map{it.reference.id})
        assertTrue(results.first().sameIndependentInventories)
        assertFalse(results.first().pairedIdentityVerified)
        assertFalse(results.first().binaryIdentical)
        assertFalse(results.first().flashAuthorized)
        assertFalse(results.last().sameIndependentInventories)
        assertTrue(KnowledgeIdentityLookup.find(c,context.copy(year=2013),observed).isEmpty())
        val chat=KnowledgeChat.answer(c,context,KnowledgeChat.parse("CALID connu ?"),null,observed)
        assertEquals(results,chat.identityLeads)
        assertFalse(chat.requiresIdentity)
        assertEquals(source,chat.sources.single().source)
        assertFalse(observed.toString().contains(vin))
    }
    @Test fun inventoryLookupRejectsUnscopedReferencesAndKeepsCompleteContradictions(){
        val observed=requireNotNull(KnowledgeIdentityObservation.fromCapture(capture(),vin,true))
        val exact=reference("exact",ids.zip(cvns))
        val conflict=reference("conflict",ids.zip(cvns),family="E39A")
        val unrelated=exact.copy(id="other-module",module="TCM")
        val restricted=exact.copy(id="restricted",variants=exact.variants.map{it.copy(scopeRestricted=true)})
        val foreign=exact.copy(id="foreign",manufacturer="Other")
        val unsourced=exact.copy(id="no-source",sourceIds=emptyList())
        val engineCodes=exact.copy(id="engine-codes",variants=exact.variants.map{
            it.copy(engine=null,engineCodes=listOf("LFX"))
        })
        val wrongFamily=exact.copy(id="other-family",family="E38")
        val data=KnowledgeCorpus(1,emptyList(),assets=KnowledgeAssetCatalog(references=listOf(
            exact,conflict,unrelated,restricted,foreign,unsourced,engineCodes,wrongFamily)))
        val rows=KnowledgeIdentityLookup.find(data,context,observed)
        assertEquals(setOf("exact","conflict","engine-codes"),rows.map{it.reference.id}.toSet())
        assertEquals(listOf("conflict"),rows.filter{it.reportedFamilyConflict}.map{it.reference.id})
        assertTrue(rows.all{it.sameIndependentInventories&&!it.flashAuthorized})
    }

    @Test fun osFamilyLookupUsesExactOsAndDoesNotHideAmbiguousFamilies(){
        fun osRef(id:String,family:String,os:String?,engine:String="LFX",restricted:Boolean=false)=
            reference(id,listOf("12648907" to null),engine,family).copy(os=os,
                variants=listOf(AssetVariant("Chevrolet","Camaro",2012,2012,emptyList(),engine,scopeRestricted=restricted)))
        val a=osRef("a","E39","12648907")
        val b=osRef("b","E39A","0x"+12648907.toString(16))
        val refs=listOf(a,b,osRef("wrong-os","E39A","12648908"),osRef("calid-only","E39A",null),
            osRef("wrong-engine","E39A","12648907","LS3"),osRef("restricted","E39A","12648907",restricted=true))
        val result=KnowledgeIdentityLookup.osFamilies(KnowledgeAssetCatalog(references=refs),context,12648907L)
        assertEquals(listOf("E39","E39A"),result.map{it.family})
        assertEquals(listOf(1,1),result.map{it.referenceCount})
        assertEquals(listOf("E39"),KnowledgeIdentityLookup.osFamilies(KnowledgeAssetCatalog(references=listOf(a)),context,12648907L).map{it.family})
        assertTrue(KnowledgeIdentityLookup.osFamilies(KnowledgeAssetCatalog(references=refs),context.copy(year=2013),12648907L).isEmpty())
        assertNull(KnowledgeIdentityLookup.currentOsId(null,vin,true))
    }
    @Test fun independentFamilyEvidenceShowsContradictionsAndRejectsPartialMatches(){
        val observed=requireNotNull(KnowledgeIdentityObservation.fromCapture(capture(),vin,true))
        fun unrestricted(r:AssetReference)=r.copy(variants=r.variants.map{it.copy(scopeRestricted=false)})
        val exact=unrestricted(reference("exact",ids.zip(cvns),family="E39A"))
        val os=unrestricted(reference("os",emptyList(),family="E39").copy(os="12648907"))
        val partial=unrestricted(reference("partial",listOf(ids[0] to cvns[0]),family="E39"))
        val restricted=exact.copy(id="restricted",variants=exact.variants.map{it.copy(scopeRestricted=true)})
        val report=KnowledgeIdentityLookup.assessFamilies(
            KnowledgeAssetCatalog(references=listOf(exact,os,partial,restricted)),context,observed,12648907L)
        assertEquals(listOf("E39","E39A"),report.candidates)
        assertTrue(report.ambiguous)
        assertFalse(report.hardwareConfirmed)
        assertEquals(KnowledgeIdentityLookup.FamilyEvidence("E39",true,1,0),report.rows[0])
        assertEquals(KnowledgeIdentityLookup.FamilyEvidence("E39A",false,0,1),report.rows[1])
    }
    @Test fun mixedReportedNamesRemainAmbiguousWithoutCatalogueMatches(){
        val observed=requireNotNull(KnowledgeIdentityObservation.fromCapture(capture("ECM E39/E39A"),vin,true))
        assertNull(observed.familyHint)
        val result=KnowledgeIdentityLookup.assessFamilies(KnowledgeAssetCatalog(),context,observed,null)
        assertTrue(result.ambiguous)
        assertEquals(listOf("E39","E39A"),result.candidates)
        assertFalse(result.hardwareConfirmed)
    }
    @Test fun staleOrWrongVehicleCaptureNeverReachesChat(){
        assertNull(KnowledgeIdentityObservation.fromCapture(null,vin,true))
        assertNull(KnowledgeIdentityObservation.fromCapture(capture(),vin,false))
        assertNull(KnowledgeIdentityObservation.fromCapture(capture(),vin.dropLast(1)+"2",true))
    }

    @Test fun exactArchiveReferenceStillRequiresIndependentPhysicalIdentityAgreement(){
        val observed=requireNotNull(KnowledgeIdentityObservation.fromCapture(capture(),vin,true))
        val exact=reference("exact",ids.zip(cvns.reversed())).copy(os="12648907")
        fun align(r:AssetReference,os:Long?=12648907)=requireNotNull(KnowledgeIdentityLookup.alignArchiveReference(
            FlexFuelArchiveKnowledge.Match(r,FlexFuelArchiveKnowledge.Scope.ENGINE_MATCH),observed,os))
        val yes=align(exact)
        assertEquals(KnowledgeIdentityLookup.Alignment.MATCH,yes.family)
        assertEquals(KnowledgeIdentityLookup.Alignment.MATCH,yes.os)
        assertEquals(KnowledgeIdentityLookup.Alignment.MATCH,yes.calibrationIds)
        assertEquals(KnowledgeIdentityLookup.Alignment.MATCH,yes.cvns)
        assertFalse(yes.installedBinaryVerified)
        assertFalse(yes.activationVerified)
        val other=align(exact.copy(family="E39A",calibrations=listOf(ids[0] to null)),12648908)
        assertEquals(KnowledgeIdentityLookup.Alignment.DIFFERENT,other.family)
        assertEquals(KnowledgeIdentityLookup.Alignment.DIFFERENT,other.os)
        assertEquals(KnowledgeIdentityLookup.Alignment.PARTIAL,other.calibrationIds)
        assertEquals(KnowledgeIdentityLookup.Alignment.UNKNOWN,other.cvns)
        assertNull(KnowledgeIdentityLookup.alignArchiveReference(
            FlexFuelArchiveKnowledge.Match(exact,FlexFuelArchiveKnowledge.Scope.ENGINE_UNCONFIRMED),observed,12648907))
        assertNull(KnowledgeIdentityLookup.alignArchiveReference(
            FlexFuelArchiveKnowledge.Match(exact,FlexFuelArchiveKnowledge.Scope.ENGINE_MATCH),null,null))
    }
}
