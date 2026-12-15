package com.camarodiag.gen5.knowledge

import org.junit.Assert.*
import org.junit.Test

class FlexFuelArchiveKnowledgeTest {
    @Test fun exactDigestAndCandidateCountsRemainSeparate(){
        val bytes=byteArrayOf(1,2,3)
        val hash=KnowledgeAssetCrypto.hash(bytes)
        fun obj(h:String,size:Int)=AssetObject("object."+h,h,size,1,1,"fixture","0".repeat(64),size+29,"0".repeat(32))
        fun ref(id:String,family:String,engine:String?)=AssetReference(id,"calibration","bin","GM",family,"ECM",
            null,null,null,emptyList(),listOf(AssetVariant("Chevrolet","Camaro",2012,2012,emptyList(),engine,scopeRestricted=false)),listOf("source"),"manufacturer")
        val objects=listOf(obj(hash,3),obj("1".repeat(64),3),obj("2".repeat(64),4),obj("3".repeat(64),3))
        val refs=listOf(ref("exact","E39","LFX"),ref("other","E38","LS3"),ref("candidate","E39A","LFX"),ref("unknown","E39",null))
        fun link(n:Int,o:Int,vararg ids:String)=AssetBinding("link"+n,objects[o].id,"calibration","bin","manufacturer",ids.toList())
        val catalog=KnowledgeAssetCatalog(refs,objects,listOf(link(1,0,"exact","other"),link(2,1,"candidate"),
            link(3,1,"candidate"),link(4,2,"candidate"),link(5,3,"unknown")))
        val report=FlexFuelArchiveKnowledge.identify(catalog,bytes,KnowledgeContext("Chevrolet","Camaro",2012,"LFX"))
        assertEquals(2,report.totalMatches)
        assertEquals(FlexFuelArchiveKnowledge.Scope.ENGINE_MATCH,report.matches.first().scope)
        assertEquals(FlexFuelArchiveKnowledge.Scope.OTHER,report.matches.last().scope)
        assertEquals(1,report.sameSizeCandidates)
        assertEquals(1,report.otherSizeCandidates)
        assertFalse(report.compatibilityConfirmed)
        assertEquals(listOf("E39A"),report.families.map{it.family})
        val batch=report.batch("E39A")
        assertEquals(2,batch.comparisonCandidateCount)
        assertEquals(2,batch.comparisonCandidates.size)
        assertTrue(batch.comparisonCandidates.first().sameSize)
        assertFalse(batch.comparisonCandidates.last().sameSize)
        val lead=batch.comparisonCandidates.first()
        assertEquals(lead,report.detailedCandidate("E39A",lead.bindingId,lead.referenceId))
        assertNull(report.detailedCandidate("E39",lead.bindingId,lead.referenceId))
        assertNull(report.detailedCandidate("E39A",lead.bindingId,"different"))
    }
    @Test fun candidateBatchesCountOnlyTheirOwnFamilyAndExcludeMixedBindings(){
        val bytes=byteArrayOf(1,2,3)
        fun obj(h:String,size:Int)=AssetObject("object."+h,h,size,1,1,"fixture","0".repeat(64),size+29,"0".repeat(32))
        val objects=listOf(obj("1".repeat(64),3),obj("2".repeat(64),4),obj("3".repeat(64),3))
        val v=AssetVariant("Chevrolet","Camaro",2012,2012,listOf("gasoline"),"LFX",scopeRestricted=false)
        fun ref(id:String,family:String)=AssetReference(id,"calibration","bin","GM",family,"ECM",
            "HW","SW","12648907",emptyList(),listOf(v),listOf("source"),"manufacturer")
        val e39=ref("e39","E39");val e39a=ref("e39a","E39A")
        fun link(n:Int,vararg ids:String)=AssetBinding("link"+n,objects[n].id,"calibration","bin","manufacturer",ids.toList())
        val catalog=KnowledgeAssetCatalog(listOf(e39,e39a),objects,listOf(link(0,e39.id),link(1,e39a.id),link(2,e39.id,e39a.id)))
        val report=FlexFuelArchiveKnowledge.identify(catalog,bytes,KnowledgeContext("Chevrolet","Camaro",2012,"LFX"))
        assertEquals(1,report.sameSizeCandidates)
        assertEquals(1,report.otherSizeCandidates)
        assertEquals(listOf("E39","E39A"),report.families.map{it.family})
        val first=report.families.first();val second=report.families.last()
        assertEquals(1,first.sameSizeObjects);assertEquals(0,first.otherSizeObjects)
        assertEquals(0,second.sameSizeObjects);assertEquals(1,second.otherSizeObjects)
        assertEquals(listOf("link0"),report.batch("E39").comparisonCandidates.map{it.bindingId})
        assertEquals(listOf("link1"),report.batch("E39A").comparisonCandidates.map{it.bindingId})
        val unsourced=catalog.copy(references=listOf(e39.copy(sourceIds=emptyList()),e39a))
        assertEquals(listOf("E39A"),FlexFuelArchiveKnowledge.identify(unsourced,bytes,
            KnowledgeContext("Chevrolet","Camaro",2012,"LFX")).families.map{it.family})
    }

    @Test fun restrictedOrNonEngineReferencesCannotBecomeComparisonCandidates(){
        val bytes=byteArrayOf(1,2,3)
        val hash=KnowledgeAssetCrypto.hash(bytes)
        fun obj(h:String)=AssetObject("object."+h,h,3,1,1,"fixture","0".repeat(64),32,"0".repeat(32))
        val exact=obj(hash);val alternative=obj("1".repeat(64))
        val variant=AssetVariant("Chevrolet","Camaro",2012,2012,listOf("gasoline"),"LFX",scopeRestricted=false)
        val base=AssetReference("base","calibration","bin","GM","E39","ECM",null,null,null,
            emptyList(),listOf(variant),emptyList(),"manufacturer")
        val refs=listOf(base.copy(id="restricted",variants=listOf(variant.copy(scopeRestricted=true))),
            base.copy(id="transmission",module="TCM"),base.copy(id="foreign",manufacturer="other"),
            base.copy(id="text",format="json"),base.copy(id="other-engine",variants=listOf(variant.copy(engine="LS3"))))
        val catalog=KnowledgeAssetCatalog(refs,listOf(exact,alternative),listOf(
            AssetBinding("exact",exact.id,"calibration","bin","manufacturer",listOf("restricted")),
            AssetBinding("alternative",alternative.id,"calibration","bin","manufacturer",refs.map{it.id})))
        val report=FlexFuelArchiveKnowledge.identify(catalog,bytes,KnowledgeContext("Chevrolet","Camaro",2012,"LFX"))
        assertEquals(FlexFuelArchiveKnowledge.Scope.ENGINE_UNCONFIRMED,report.matches.single().scope)
        assertTrue(report.families.isEmpty())
        assertEquals(0,report.sameSizeCandidates)
        assertFalse(report.compatibilityConfirmed)
    }

    @Test fun crossBindingFamilyConflictDoesNotInflateCandidateCoverage(){
        val bytes=byteArrayOf(1,2,3)
        val hash="1".repeat(64)
        val obj=AssetObject("object."+hash,hash,3,1,1,"fixture","0".repeat(64),32,"0".repeat(32))
        val variant=AssetVariant("Chevrolet","Camaro",2012,2012,listOf("gasoline"),"LFX",scopeRestricted=false)
        fun ref(id:String,family:String)=AssetReference(id,"calibration","bin","GM",family,"ECM",
            "HW","SW","12648907",emptyList(),listOf(variant),listOf("source"),"manufacturer")
        val a=ref("a","E39")
        val b=ref("b","E39A")
        fun binding(r:AssetReference)=AssetBinding("link-"+r.id,obj.id,"calibration","bin","manufacturer",listOf(r.id))
        val catalog=KnowledgeAssetCatalog(listOf(a,b),listOf(obj),listOf(binding(a),binding(b)))
        val report=FlexFuelArchiveKnowledge.identify(catalog,bytes,KnowledgeContext("Chevrolet","Camaro",2012,"LFX"))
        assertTrue(report.families.isEmpty())
        assertEquals(1,report.ambiguousFamilyObjects)
        assertEquals(0,report.sameSizeCandidates)
        assertEquals(0,report.otherSizeCandidates)
        val incomplete=catalog.copy(references=listOf(a,b.copy(sourceIds=emptyList(),
            variants=listOf(variant.copy(engine=null)))))
        val incompleteReport=FlexFuelArchiveKnowledge.identify(incomplete,bytes,KnowledgeContext("Chevrolet","Camaro",2012,"LFX"))
        assertTrue(incompleteReport.families.isEmpty())
        assertEquals(1,incompleteReport.ambiguousFamilyObjects)
        assertEquals(0,incompleteReport.sameSizeCandidates)
        val consistent=catalog.copy(references=listOf(a,b.copy(family="E39")))
        val qualified=FlexFuelArchiveKnowledge.identify(consistent,bytes,KnowledgeContext("Chevrolet","Camaro",2012,"LFX"))
        assertEquals(0,qualified.ambiguousFamilyObjects)
        assertEquals(1,qualified.sameSizeCandidates)
        assertEquals(1,qualified.families.single().leads.size)
    }

    @Test fun camaro2014LocalIdentificationDisclosesEmbeddedEngineConflictWithoutVin(){
        val bytes = ByteArray(640) { 0xFF.toByte() }
        val synthetic = "2G1FJ1EJ5E9000001"
        synthetic.toByteArray(Charsets.US_ASCII).copyInto(bytes, 17)
        synthetic.toByteArray(Charsets.US_ASCII).copyInto(bytes, 411)
        val catalog = KnowledgeAssetCatalog(emptyList(),emptyList(),emptyList())
        val context = KnowledgeContext("Chevrolet","Camaro",2014,"LFX")
        val evidence = requireNotNull(FlexFuelArchiveKnowledge.identify(catalog,bytes,context).embeddedEngine)
        assertEquals("L99",evidence.engineRpo)
        assertEquals(2,evidence.repeatedRecords)
        assertEquals(true,evidence.selectedEngineConflict)
        assertFalse(evidence.calibrationApplicationVerified)
        assertFalse(evidence.toString().contains(synthetic))
        assertEquals(false,FlexFuelArchiveKnowledge.identify(catalog,bytes,context.copy(engine="L99")).embeddedEngine?.selectedEngineConflict)
        assertNull(FlexFuelArchiveKnowledge.identify(catalog,bytes,context.copy(engine="unknown")).embeddedEngine?.selectedEngineConflict)
        assertNull(FlexFuelArchiveKnowledge.identify(catalog,bytes,context.copy(year=2012)).embeddedEngine)
    }

    @Test fun unknownEngineRetainsDigestObservationButCannotShortlistDonors(){
        val bytes=byteArrayOf(1,2,3)
        val hash=KnowledgeAssetCrypto.hash(bytes)
        fun obj(h:String)=AssetObject("object."+h,h,3,1,1,"fixture","0".repeat(64),32,"0".repeat(32))
        val exact=obj(hash);val alternative=obj("1".repeat(64))
        val variant=AssetVariant("Chevrolet","Camaro",2012,2012,listOf("gasoline"),"LFX",scopeRestricted=false)
        val ref=AssetReference("base","calibration","bin","GM","E39","ECM",null,null,null,
            emptyList(),listOf(variant),listOf("source"),"manufacturer")
        val catalog=KnowledgeAssetCatalog(listOf(ref),listOf(exact,alternative),listOf(
            AssetBinding("exact",exact.id,"calibration","bin","manufacturer",listOf(ref.id)),
            AssetBinding("other",alternative.id,"calibration","bin","manufacturer",listOf(ref.id))))
        val context=KnowledgeContext("Chevrolet","Camaro",2012,"LFX")
        for(engine in listOf("","unknown"," inconnu ","all engines")){
            val report=FlexFuelArchiveKnowledge.identify(catalog,bytes,context.copy(engine=engine))
            assertEquals(1,report.totalMatches)
            assertEquals(FlexFuelArchiveKnowledge.Scope.ENGINE_UNCONFIRMED,report.matches.single().scope)
            assertEquals(0,report.sameSizeCandidates)
            assertTrue(report.families.isEmpty())
        }
        val incompatible=FlexFuelArchiveKnowledge.identify(catalog,bytes,context.copy(engine="LS3"))
        assertEquals(FlexFuelArchiveKnowledge.Scope.OTHER,incompatible.matches.single().scope)
        val known=FlexFuelArchiveKnowledge.identify(catalog,bytes,context)
        assertEquals(FlexFuelArchiveKnowledge.Scope.ENGINE_MATCH,known.matches.single().scope)
        assertEquals(1,known.sameSizeCandidates)
    }
}
