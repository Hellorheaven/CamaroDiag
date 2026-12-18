package com.camarodiag.gen5.knowledge

import org.junit.Assert.*
import org.junit.Test

class FlexFuelKnowledgeTest {
    private val source=KnowledgeReference(KnowledgeSource("source","Fixture","Fixture","https://example.invalid","document_reviewed"),"page 1")
    private val context=KnowledgeContext("Chevrolet","Camaro",2012,"LFX")
    private val scope=mapOf("make" to "Chevrolet","model" to "Camaro","year_from" to "2012","year_to" to "2012","engine" to "LFX")
    private fun entry(id:String,topic:String,fields:Map<String,String> = scope,dtcs:Set<String> = emptySet())=
        KnowledgeEntry(id,topic,fields,emptyList(),KnowledgeText("Fixture","Fixture"),
            KnowledgeText("Limite","Limit"),listOf(source),requiredDtcs=dtcs)
    @Test fun exactTopicAndScopeOnly(){
        val corpus=KnowledgeCorpus(1,listOf(entry("ff","flexfuel"),entry("pid","pid:01:52"),
            entry("other","flexfuel",scope+("engine" to "LS3")),entry("unrelated","general"),
            entry("condition","flexfuel",dtcs=setOf("P0001"))))
        val r=FlexFuelKnowledge.find(corpus,context)
        assertEquals(setOf("ff","pid"),r.hits.map{it.entry.id}.toSet())
        assertEquals(2,r.total)
    }
    @Test fun bilingualFuelTopicsAreExplicitAndIncludeContextOnlyWhenRelevant(){
        assertEquals(setOf("flexfuel","pid:01:51","pid:01:52","pid:01:05","pid:01:03"),
            FlexFuelKnowledge.questionTopics("e85 liquide de refroidissement boucle fermee"))
        for(query in listOf("pid 01 0c","pid 010c","pid 0x0c","pid 0c"))
            assertEquals(setOf("pid:01:0c"),FlexFuelKnowledge.questionTopics(query))
        assertTrue(FlexFuelKnowledge.questionTopics("pid 01520").isEmpty())
        assertTrue(FlexFuelKnowledge.questionTopics("regime moteur").isEmpty())
        assertEquals(setOf("pid:01:06","pid:01:07","pid:01:08","pid:01:09"),
            FlexFuelKnowledge.questionTopics("fuel trims"))
    }
    @Test fun fuelTypeQuestionsAndSeparatedPidNotationRouteLocally(){
        for(query in listOf("type de carburant","fuel type","carburant declare","bi carburant"))
            assertEquals(setOf("flexfuel","pid:01:51"),FlexFuelKnowledge.questionTopics(query))
        for(query in listOf("pid 01:51","pid 01-51","pid 01  51","pid 0151"))
            assertEquals(setOf("pid:01:51"),FlexFuelKnowledge.questionTopics(query))
        assertTrue(FlexFuelKnowledge.questionTopics("pid 01:510").isEmpty())
    }

    @Test fun measuredPidCoveragePreservesUnconfirmedAndMissingReferences(){
        val corpus=KnowledgeCorpus(1,listOf(entry("exact","pid:01:52"),
            entry("unknown","pid:01:52",scope+("market" to "US")),
            entry("conditional","pid:01:52",dtcs=setOf("P0001")),
            entry("unrelated","flexfuel")))
        val rows=FlexFuelKnowledge.observedPidCoverage(corpus,context,setOf(0x52,0x05))
        assertEquals(listOf(0x05,0x52),rows.map{it.pid})
        assertEquals(0,rows.first().total)
        assertEquals(1,rows.last().scopedReferences)
        assertEquals(1,rows.last().unconfirmedReferences)
        assertTrue(FlexFuelKnowledge.observedPidCoverage(corpus,context,emptySet()).isEmpty())
        assertThrows(IllegalArgumentException::class.java){
            FlexFuelKnowledge.observedPidCoverage(corpus,context,setOf(0xff))
        }
    }
    @Test fun familyCoverageDoesNotMixControllersOrUnknownEngineBinaryObjects(){
        fun reference(id:String,family:String,engine:String?,kind:String="firmware")=
            AssetReference(id,kind,"bin","GM",family,"ECM",null,null,null,emptyList(),
                listOf(AssetVariant("Chevrolet","Camaro",2012,2012,listOf("gasoline"),engine,scopeRestricted=false)),listOf("source"),"manufacturer")
        val refs=listOf(reference("a","E39","LFX"),reference("b","E39","LFX","calibration"),
            reference("c","E39",null),reference("d","E39A","LFX"),
            reference("e","E39","LS3"),reference("f","E38","LFX"))
        fun obj(id:String)=AssetObject(id,"0".repeat(64),100,1,1,"fixture","0".repeat(64),129,"0".repeat(32))
        fun link(id:String,obj:String,ref:String)=AssetBinding(id,obj,"firmware","bin","manufacturer",listOf(ref))
        val catalog=KnowledgeAssetCatalog(refs,listOf(obj("one"),obj("two"),obj("three")),
            listOf(link("la","one","a"),link("lb","one","b"),link("lc","two","c"),link("ld","three","d")),
            layouts=listOf(KnowledgeAssetAnalysis.Layout("layout","la",100,emptyList(),emptyList())))
        val rows=FlexFuelKnowledge.familyCoverage(catalog,context)
        val e39=rows.first()
        assertEquals("E39",e39.family)
        assertEquals(2,e39.exactEngineReferences)
        assertEquals(1,e39.unconfirmedEngineReferences)
        assertEquals(1,e39.uniqueBinaryObjects)
        assertEquals(1,e39.reviewedLayouts)
        assertEquals(0,e39.reviewedTablePairs)
        assertEquals(1,rows.last().uniqueBinaryObjects)
        assertFalse(e39.compatibilityConfirmed)
    }

    @Test fun coverageDoesNotQualifyRestrictedUnsourcedOrMixedControllerBindings(){
        val v=AssetVariant("Chevrolet","Camaro",2012,2012,listOf("gasoline"),"LFX",scopeRestricted=false)
        fun ref(id:String,family:String="E39")=AssetReference(id,"calibration","bin","GM",family,"ECM",
            "HW","SW","12648907",emptyList(),listOf(v),listOf("source"),"manufacturer")
        val exact=ref("exact")
        val restricted=ref("restricted").copy(variants=listOf(v.copy(scopeRestricted=true)))
        val unsourced=ref("unsourced").copy(sourceIds=emptyList())
        val other=ref("other","E39A")
        val transmission=ref("tcm").copy(module="TCM")
        val foreign=ref("foreign").copy(manufacturer="Other")
        val json=ref("json").copy(format="json")
        val obj=AssetObject("object","0".repeat(64),128,1,1,"fixture","0".repeat(64),157,"0".repeat(32))
        val mixed=AssetBinding("mixed",obj.id,"calibration","bin","manufacturer",listOf(exact.id,other.id))
        val bad=AssetBinding("bad",obj.id,"calibration","bin","manufacturer",listOf(json.id))
        val catalog=KnowledgeAssetCatalog(references=listOf(exact,restricted,unsourced,other,transmission,foreign,json),
            objects=listOf(obj),bindings=listOf(mixed,bad))
        val e39=FlexFuelKnowledge.familyCoverage(catalog,context).first()
        assertEquals(2,e39.exactEngineReferences)
        assertEquals(2,e39.unconfirmedEngineReferences)
        assertEquals(0,e39.uniqueBinaryObjects)
        assertEquals(0,FlexFuelKnowledge.familyCoverage(catalog,context).last().uniqueBinaryObjects)
        val valid=catalog.copy(bindings=listOf(mixed.copy(references=listOf(exact.id))))
        assertEquals(1,FlexFuelKnowledge.familyCoverage(valid,context).first().uniqueBinaryObjects)
        val crossBinding=valid.copy(bindings=valid.bindings+mixed.copy(id="alias",references=listOf(other.id)))
        val conflicted=FlexFuelKnowledge.familyCoverage(crossBinding,context)
        assertTrue(conflicted.all{it.uniqueBinaryObjects==0})
        assertEquals(2,conflicted.first().exactEngineReferences)
        assertEquals(1,conflicted.last().exactEngineReferences)
    }

    @Test fun donorLeadsRequireExplicitFuelAndExactHardwareOsWithoutClaimingCompatibility(){
        val target=AssetVariant("Chevrolet","Camaro",2012,2012,listOf("gasoline"),"LFX",scopeRestricted=false)
        val donor=AssetVariant("Chevrolet","Impala",2012,2013,listOf("e85"),"LFX",scopeRestricted=false)
        fun ref(id:String,v:AssetVariant,family:String="E39",hw:String="HW",os:String="12648907")=
            AssetReference(id,"calibration","bin","GM",family,"ECM",hw,"SW",os,
                emptyList(),listOf(v),listOf("source"),"manufacturer")
        val refs=listOf(ref("target",target),ref("donor",donor),ref("wrong-os",donor,os="OTHER"),
            ref("wrong-hw",donor,hw="OTHER"),ref("wrong-family",donor,family="E39A"),
            ref("wrong-engine",donor.copy(engine="LS3")),ref("uncertain",donor.copy(scopeRestricted=true)),
            ref("gasoline",donor.copy(fuels=listOf("gasoline"))),ref("unknown",donor,hw="unknown"))
        val report=FlexFuelKnowledge.donorLeads(KnowledgeAssetCatalog(references=refs),context)
        assertEquals(1,report.targetReferenceCount)
        assertEquals(1,report.totalLeads)
        val lead=report.leads.single()
        assertEquals("donor",lead.reference.id)
        assertEquals(listOf("target"),lead.targetReferenceIds)
        assertFalse(lead.binaryIndexed)
        assertFalse(lead.compatibilityConfirmed)
        assertFalse(lead.activationConfirmed)
        assertTrue(FlexFuelKnowledge.donorLeads(KnowledgeAssetCatalog(references=refs.drop(1)),context).leads.isEmpty())
        assertTrue(FlexFuelKnowledge.donorLeads(KnowledgeAssetCatalog(references=refs),context.copy(year=2014)).leads.isEmpty())
    }

    @Test fun donorLookupRejectsPlaceholderOsMixedFuelTargetsAndAmbiguousBinaryBindings(){
        val target=AssetVariant("Chevrolet","Camaro",2012,2012,listOf("gasoline"),"LFX",scopeRestricted=false)
        val donor=target.copy(model="Impala",fuels=listOf("gasoline","e85"))
        fun ref(id:String,v:AssetVariant,os:String="12648907",family:String="E39")=
            AssetReference(id,"calibration","bin","GM",family,"ECM","HW","SW",os,emptyList(),
                listOf(v),listOf("source"),"manufacturer")
        val t=ref("target",target);val d=ref("donor",donor);val other=ref("other",donor,family="E39A")
        val obj=AssetObject("object","0".repeat(64),128,1,1,"fixture","0".repeat(64),157,"0".repeat(32))
        val link=AssetBinding("link",obj.id,"calibration","bin","manufacturer",listOf(d.id,other.id))
        val catalog=KnowledgeAssetCatalog(references=listOf(t,d,other),objects=listOf(obj),bindings=listOf(link))
        assertFalse(FlexFuelKnowledge.donorLeads(catalog,context).leads.single().binaryIndexed)
        val scoped=catalog.copy(bindings=listOf(link.copy(references=listOf(d.id))))
        assertTrue(FlexFuelKnowledge.donorLeads(scoped,context).leads.single().binaryIndexed)
        val crossBinding=scoped.copy(bindings=scoped.bindings+link.copy(id="alias",references=listOf(other.id)))
        assertFalse(FlexFuelKnowledge.donorLeads(crossBinding,context).leads.single().binaryIndexed)
        val otherOs=other.copy(os="12648908")
        val crossOs=crossBinding.copy(references=listOf(t,d,otherOs))
        assertFalse(FlexFuelKnowledge.donorLeads(crossOs,context,12648907L).leads.single().binaryIndexed)
        val unknown=KnowledgeAssetCatalog(references=listOf(t.copy(os="OS"),d.copy(os="OS")))
        assertTrue(FlexFuelKnowledge.donorLeads(unknown,context).leads.isEmpty())
        val mixed=KnowledgeAssetCatalog(references=listOf(t.copy(variants=listOf(target.copy(
            fuels=listOf("gasoline","e85")))),d))
        assertEquals(0,FlexFuelKnowledge.donorLeads(mixed,context).targetReferenceCount)
        val wrongFormat=KnowledgeAssetCatalog(references=listOf(t,d.copy(format="json")))
        assertTrue(FlexFuelKnowledge.donorLeads(wrongFormat,context).leads.isEmpty())
    }

    @Test fun physicalOsRestrictsDonorLeadsWithoutMixingE39AndE39A(){
        val target=AssetVariant("Chevrolet","Camaro",2012,2012,listOf("gasoline"),"LFX",scopeRestricted=false)
        val donor=target.copy(model="Impala",fuels=listOf("e85"))
        fun ref(id:String,v:AssetVariant,family:String,os:String)=
            AssetReference(id,"calibration","bin","GM",family,"ECM","HW","SW",os,
                emptyList(),listOf(v),listOf("source"),"manufacturer")
        val refs=listOf(ref("t39",target,"E39","12648907"),
            ref("d39",donor,"E39","0x"+12648907.toString(16)),
            ref("ta",target,"E39A","12648908"),ref("da",donor,"E39A","12648908"),
            ref("wrong-family",donor,"E39A","12648907"))
        val catalog=KnowledgeAssetCatalog(references=refs)
        assertEquals(setOf("d39","da"),FlexFuelKnowledge.donorLeads(catalog,context).leads.map{it.reference.id}.toSet())
        val e39=FlexFuelKnowledge.donorLeads(catalog,context,12648907L)
        assertEquals(1,e39.targetReferenceCount)
        assertEquals(listOf("d39"),e39.leads.map{it.reference.id})
        assertEquals(listOf("da"),FlexFuelKnowledge.donorLeads(catalog,context,12648908L).leads.map{it.reference.id})
        assertTrue(FlexFuelKnowledge.donorLeads(catalog,context,12648909L).leads.isEmpty())
        assertFalse(e39.leads.single().compatibilityConfirmed)
    }

    @Test fun reviewCoverageReportsUnreviewedPairWithoutAssumingFuel(){
        val v=AssetVariant("Chevrolet","Camaro",2012,2012,listOf("gasoline"),"LFX",scopeRestricted=false)
        val refs=listOf("a","b").map{id->AssetReference(id,"calibration","bin","GM","E39","ECM",
            "HW","SW","12648907",emptyList(),listOf(v),listOf("source"),"manufacturer",listOf("variant.fixture"))}
        val objects=refs.mapIndexed{i,_->val h=(i+1).toString().repeat(64)
            AssetObject("object."+h,h,128,1,1,"fixture","0".repeat(64),157,"0".repeat(32))}
        val links=refs.mapIndexed{i,r->AssetBinding("link"+i,objects[i].id,"calibration","bin","manufacturer",listOf(r.id))}
        val report=FlexFuelKnowledge.reviewCoverage(KnowledgeAssetCatalog(refs,objects,links),context)
        assertEquals(1,report.scopeCount)
        assertFalse(report.scopeListLimited)
        val row=report.rows.single()
        assertEquals("gasoline",row.fuel);assertEquals("E39",row.family)
        assertEquals(2,row.eligibleObjects);assertEquals(0,row.reviewedObjects)
        assertEquals(1,row.proposedNewPairs);assertEquals(0,row.proposedExtensions)
        assertFalse(row.compatibilityConfirmed)
    }

    @Test fun unknownScopeRemainsUnknownAndCountIsBeforeLimit(){
        val corpus=KnowledgeCorpus(1,listOf(entry("one","flexfuel"),entry("two","pid:01:51",scope+("market" to "US"))))
        val r=FlexFuelKnowledge.find(corpus,context,1)
        assertEquals(2,r.total)
        assertEquals(1,r.unknownCount)
        assertEquals("one",r.hits.single().entry.id)
    }
}
