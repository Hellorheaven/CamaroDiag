package com.camarodiag.gen5.knowledge

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CancellationException

class KnowledgeAssetAnalysisTest {
    private val bytes=ByteArray(16){it.toByte()}
    private val source=KnowledgeSource("fixture.source","Fixture","Synthetic source","https://example.invalid/ref")
    private val context=KnowledgeContext("Fixture","Model",2013,"Engine")
    private val bindingId="asset-ref."+"a".repeat(64)
    private fun catalog():KnowledgeAssetCatalog {
        val hash=KnowledgeAssetCrypto.hash(bytes)
        val obj=AssetObject("object."+hash,hash,bytes.size,1,2,"object-"+"b".repeat(64)+".enc","c".repeat(64),bytes.size+29,"d".repeat(32))
        val variant=AssetVariant("Fixture","Model",2012,2013,listOf("gasoline"),"Engine",scopeRestricted=false)
        val ref=AssetReference("fixture.reference","calibration","bin","Fixture","ECU-A","ECM",null,null,null,emptyList(),
            listOf(variant),listOf(source.id),"open_licensed")
        return KnowledgeAssetCatalog(listOf(ref),listOf(obj),listOf(AssetBinding(bindingId,obj.id,"calibration","bin","open_licensed",listOf(ref.id))))
    }
    private fun layoutRoot():JSONObject{
        val body=JSONObject().put("schema","camarodiag-reference-layout-v1").put("bindingId",bindingId)
            .put("referenceSize",bytes.size).put("executionAuthorized",false)
            .put("sourceIds",JSONArray().put(source.id))
            .put("regions",JSONArray()
                .put(JSONObject().put("kind","program").put("offset",0).put("length",4))
                .put(JSONObject().put("kind","calibration").put("offset",4).put("length",4))
                .put(JSONObject().put("kind","metadata").put("offset",12).put("length",2)))
        body.put("id","layout."+KnowledgeAssetCrypto.hash(KnowledgeAssetParser.canonical(body).toByteArray(Charsets.UTF_8)))
        return JSONObject().put("ecu_comparison_layouts",JSONArray().put(body))
    }
    @Test fun exactLocalDigestIsNotPhysicalOriginOrCompatibility(){
        val c=catalog()
        val r=KnowledgeAssetAnalysis.identify(c,bytes,context,"gasoline")
        assertTrue(r.digestMatched)
        assertEquals(1,r.exactScopeSameSizeObjects)
        assertEquals(KnowledgeAssetAnalysis.Scope.MATCH,r.matches.single().scope)
        assertFalse(r.physicalOriginVerified)
        assertFalse(r.compatibilityConfirmed)
        assertEquals(KnowledgeAssetAnalysis.Scope.OTHER,KnowledgeAssetAnalysis.identify(c,bytes,context.copy(year=2014),"gasoline").matches.single().scope)
        assertEquals(KnowledgeAssetAnalysis.Scope.UNKNOWN,KnowledgeAssetAnalysis.identify(c,bytes,context,"").matches.single().scope)
        val restricted=c.copy(references=c.references.map{it.copy(variants=it.variants.map{v->v.copy(scopeRestricted=true)})})
        assertEquals(KnowledgeAssetAnalysis.Scope.UNKNOWN,KnowledgeAssetAnalysis.identify(restricted,bytes,context,"gasoline").matches.single().scope)
        val different=bytes.copyOf().also{it[5]=0}
        val unknown=KnowledgeAssetAnalysis.identify(c,different,context,"gasoline")
        assertFalse(unknown.digestMatched)
        assertEquals(1,unknown.exactScopeSameSizeObjects)
        assertFalse(unknown.toString().contains(KnowledgeAssetCrypto.hash(different)))
        assertEquals(0,r.comparisonCandidateCount)
        assertEquals(1,unknown.comparisonCandidateCount)
        assertEquals(bindingId,unknown.comparisonCandidates.single().bindingId)
        assertTrue(unknown.comparisonCandidates.single().sameSize)
        assertFalse(unknown.comparisonCandidates.single().compatibilityConfirmed)
        assertEquals(0,KnowledgeAssetAnalysis.identify(c,different,context.copy(year=2014),"gasoline").comparisonCandidateCount)
        assertEquals(0,KnowledgeAssetAnalysis.identify(c,different,context,"").comparisonCandidateCount)
        assertFalse(KnowledgeAssetAnalysis.identify(c,different.copyOf(15),context,"gasoline").comparisonCandidates.single().sameSize)
        val detached=KnowledgeAssetChatEvidence.identification(unknown)
        assertEquals(1,detached.comparisonCandidateCount)
        assertEquals(1,detached.sameSizeComparisonCandidates)
        assertFalse(detached.toString().contains(bindingId))
        val duplicate=c.copy(bindings=c.bindings+c.bindings.single().copy(id="asset-ref."+"e".repeat(64)))
        assertEquals(1,KnowledgeAssetAnalysis.identify(duplicate,different,context,"gasoline").comparisonCandidateCount)
    }

    @Test fun duplicateBindingsDoNotInflateExactReferenceCount(){
        val base=catalog()
        val alias=base.bindings.single().copy(id="asset-ref."+"e".repeat(64))
        val r=KnowledgeAssetAnalysis.identify(base.copy(bindings=listOf(alias)+base.bindings),bytes,context,"gasoline")
        assertEquals(1,r.matchedReferenceCount)
        assertEquals(bindingId,r.matches.single().bindingId)
        val reversed=KnowledgeAssetAnalysis.identify(base.copy(bindings=base.bindings+alias),bytes,context,"gasoline")
        assertEquals(r.matches,reversed.matches)
    }

    @Test fun reviewedSelectionFiltersBeforeCapAndPrioritizesComparableGroups(){
        val base=catalog()
        val objects=(0 until 20).map{i->
            val id=i.toString().padStart(3,'0')
            base.objects.single().copy(id="fixture.object."+id,size=if(i<13)bytes.size else bytes.size+1)
        }
        val refs=(0 until 20).map{i->
            val id=i.toString().padStart(3,'0')
            base.references.single().copy(id="fixture.ref."+id,kind=if(i<13)"firmware" else "calibration",
                os=if(i>=15)"COMMON" else "OTHER-"+id)
        }
        val bindings=(0 until 20).map{i->
            val id=i.toString().padStart(3,'0')
            base.bindings.single().copy(id="fixture.binding."+id,objectId=objects[i].id,kind=refs[i].kind,references=listOf(refs[i].id))
        }
        val c=KnowledgeAssetCatalog(refs,objects,bindings)
        val local=bytes.copyOf().also{it[5]=0}
        val generic=KnowledgeAssetAnalysis.identify(c,local,context,"gasoline")
        assertEquals(20,generic.comparisonCandidateCount)
        assertTrue(generic.comparisonCandidates.all{it.kind=="firmware"})
        val reviewed=KnowledgeAssetAnalysis.identifyFiltered(c,local,context,"gasoline",{},
            {lead,_,_,_->lead.kind=="calibration"},
            {lead->requireNotNull(refs.single{it.id==lead.referenceId}.os)})
        assertEquals(7,reviewed.comparisonCandidateCount)
        assertEquals(listOf("fixture.ref.015","fixture.ref.016","fixture.ref.017","fixture.ref.018"),
            reviewed.comparisonCandidates.take(4).map{it.referenceId})
        val alias=bindings[15].copy(id="fixture.binding.000alias",kind="firmware",references=listOf(refs[0].id))
        val aliased=KnowledgeAssetAnalysis.identifyFiltered(c.copy(bindings=listOf(alias)+bindings),local,context,"gasoline",{},
            {lead,_,_,_->lead.kind=="calibration"})
        assertEquals(7,aliased.comparisonCandidateCount)
        assertTrue(aliased.comparisonCandidates.any{it.bindingId=="fixture.binding.015"})
    }

    @Test fun reviewedReferenceRegionsDoNotInterpretCandidateLayout(){
        val layout=KnowledgeAssetAnalysis.parseLayouts(layoutRoot(),catalog()).single()
        val changed=bytes.copyOf().also{for(i in listOf(0,5,9,13))it[i]=(it[i].toInt() xor 1).toByte()}
        val report=KnowledgeAssetAnalysis.compare(bytes,changed,layout)
        assertEquals(KnowledgeAssetAnalysis.RegionStatus.REFERENCE_REGIONS_ONLY,report.status)
        assertEquals(3,report.regions.sumOf{it.changedBytes})
        assertEquals(1,report.unclassifiedChangedBytes)
        assertEquals(6,report.unclassifiedComparedBytes)
        assertFalse(report.candidateLayoutVerified)
        assertFalse(report.executionAuthorized)
        assertEquals(KnowledgeAssetAnalysis.RegionStatus.DIFFERENT_LENGTH,KnowledgeAssetAnalysis.compare(bytes,changed.copyOf(15),layout).status)
        assertEquals(KnowledgeAssetAnalysis.RegionStatus.NO_REVIEWED_LAYOUT,KnowledgeAssetAnalysis.compare(bytes,changed,null).status)
        assertEquals(0,KnowledgeAssetAnalysis.compare(bytes,bytes,layout).regions.sumOf{it.changedBytes})
    }

    @Test fun tamperedOverlappingOrDetachedLayoutsReject(){
        for(root in listOf(
            layoutRoot().also{it.getJSONArray("ecu_comparison_layouts").getJSONObject(0).put("id","layout."+"0".repeat(64))},
            layoutRoot().also{it.getJSONArray("ecu_comparison_layouts").getJSONObject(0).getJSONArray("regions").getJSONObject(1).put("offset",1)},
            layoutRoot().also{it.getJSONArray("ecu_comparison_layouts").getJSONObject(0).put("sourceIds",JSONArray().put("unknown"))},
            layoutRoot().also{it.getJSONArray("ecu_comparison_layouts").getJSONObject(0).put("bindingId","asset-ref."+"0".repeat(64))},
            layoutRoot().also{it.getJSONArray("ecu_comparison_layouts").put(it.getJSONArray("ecu_comparison_layouts").getJSONObject(0))}
        )) assertThrows(Exception::class.java){KnowledgeAssetAnalysis.parseLayouts(root,catalog())}
    }

    @Test fun explicitChatAttachmentKeepsOnlyAggregateEvidenceAndReferences(){
        val c=catalog()
        val corpus=KnowledgeCorpus(1,emptyList(),assets=c,sourceIndex=mapOf(source.id to KnowledgeReference(source,"Fixture")))
        val report=KnowledgeAssetAnalysis.identify(c,bytes,context,"gasoline")
        val detached=KnowledgeAssetChatEvidence.identification(report)
        assertEquals(1,detached.matchingScope)
        assertFalse(detached.toString().contains(KnowledgeAssetCrypto.hash(bytes)))
        val question=KnowledgeChat.parse("Expliquer l’analyse du fichier")
        assertNull(KnowledgeChat.answer(corpus,context,question,null).fileEvidence)
        val answer=KnowledgeChat.answer(corpus,context,question,null,fileEvidence=detached)
        assertEquals(detached,answer.fileEvidence)
        assertEquals(source,answer.sources.single().source)
        assertTrue(answer.hits.isEmpty())
        assertTrue(answer.queryCodes.isEmpty())
        assertEquals(KnowledgeChat.Intent.EXECUTION_UNAVAILABLE,KnowledgeChat.parse("Flasher ce fichier").intent)
    }
    @Test fun cancellationProducesNoIdentificationOrRegionResult(){
        var calls=0
        assertThrows(CancellationException::class.java){
            KnowledgeAssetAnalysis.identify(catalog(),ByteArray(32768),context,"gasoline"){
                if(++calls==3)throw CancellationException("Test cancelled")
            }
        }
        val layout=KnowledgeAssetAnalysis.Layout("synthetic",bindingId,32768,listOf(KnowledgeAssetAnalysis.Region("program",0,32768)),listOf(source.id))
        calls=0
        assertThrows(CancellationException::class.java){
            KnowledgeAssetAnalysis.compare(ByteArray(32768),ByteArray(32768){1},layout){
                if(++calls==3)throw CancellationException("Test cancelled")
            }
        }
    }

    @Test fun missingFuelOrEngineDoesNotHideAnExplicitVariantMismatch(){
        val v=catalog().references.single().variants.single()
        fun scope(engine:String,fuel:String,variant:AssetVariant=v)=
            KnowledgeAssetAnalysis.variantScope(variant,context.copy(engine=engine),fuel)
        assertEquals(KnowledgeAssetAnalysis.Scope.OTHER,scope("Other engine",""))
        assertEquals(KnowledgeAssetAnalysis.Scope.OTHER,scope(" unknown ","diesel"))
        assertEquals(KnowledgeAssetAnalysis.Scope.OTHER,scope("Other engine"," inconnu "))
        assertEquals(KnowledgeAssetAnalysis.Scope.UNKNOWN,scope("Engine"," unknown "))
        assertEquals(KnowledgeAssetAnalysis.Scope.UNKNOWN,scope(" inconnu ","gasoline"))
        assertEquals(KnowledgeAssetAnalysis.Scope.UNKNOWN,
            scope("Engine","gasoline",v.copy(engine=" inconnu ")))
        assertEquals(KnowledgeAssetAnalysis.Scope.UNKNOWN,
            scope("Engine","gasoline",v.copy(fuels=listOf(" unknown "))))
        assertEquals(KnowledgeAssetAnalysis.Scope.MATCH,scope(" Engine "," gasoline "))
        val exact=KnowledgeAssetAnalysis.identify(catalog(),bytes,context.copy(engine="Other engine"),"")
        assertTrue(exact.digestMatched)
        assertEquals(KnowledgeAssetAnalysis.Scope.OTHER,exact.matches.single().scope)
        assertEquals(0,exact.exactScopeSameSizeObjects)
    }

    @Test fun catalogueBrowserUsesExplicitEngineCodesInsteadOfDescriptiveLabel(){
        val base=catalog()
        val r=base.references.single()
        val v=r.variants.single()
        val refs=listOf(
            r.copy(id="matched",variants=listOf(v.copy(engine="3.6 litre V6",engineCodes=listOf("LFX")))),
            r.copy(id="other",variants=listOf(v.copy(engine=null,engineCodes=listOf("LS3")))),
            r.copy(id="unknown",variants=listOf(v.copy(engine=" unknown "))),
            r.copy(id="fallback",variants=listOf(v.copy(engine="LFX"))),
            r.copy(id="unknown-fuel",variants=listOf(v.copy(engine="LFX",fuels=listOf(" inconnu "))))
        )
        val c=base.copy(references=refs,bindings=emptyList())
        fun browse(fuel:String,engine:String)=c.browse("Fixture","Model",2013,fuel,null,engine=engine)
            .map{it.reference.id}
        assertEquals(listOf("matched","unknown","fallback"),browse("gasoline","LFX"))
        assertEquals(listOf("other","unknown"),browse("gasoline","LS3"))
        assertEquals(listOf("matched","other","unknown","fallback"),browse("gasoline",""))
        assertEquals(listOf("unknown-fuel"),browse(" unknown ","LFX"))
    }
}
