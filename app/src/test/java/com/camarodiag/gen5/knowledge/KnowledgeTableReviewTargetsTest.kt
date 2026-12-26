package com.camarodiag.gen5.knowledge

import org.junit.Assert.*
import org.junit.Test

class KnowledgeTableReviewTargetsTest {
    private val variant=AssetVariant("Fixture","Model",2012,2013,listOf("gasoline"),"Engine",scopeRestricted=false)
    private val context=KnowledgeContext("Fixture","Model",2013,"Engine",other=mapOf("fuel" to "gasoline"))
    private fun catalog():KnowledgeAssetCatalog{
        val objects=(0..4).map{i->AssetObject("object."+i,"a".repeat(64),32,1,2,"fixture","b".repeat(64),61,"c".repeat(32))}
        val refs=(0..4).map{i->AssetReference("fixture.ref."+i,if(i==4)"firmware" else "calibration","bin","Fixture","Family","ECM",
            if(i==2)"OTHER" else "HW","SW","OS",emptyList(),listOf(variant),listOf(if(i==3)"fixture.other" else "fixture.source"),
            "open_licensed",listOf("variant.fixture"))}
        val bindings=(0..4).map{i->AssetBinding("asset-ref."+('a'+i).toString().repeat(64),objects[i].id,refs[i].kind,"bin","open_licensed",listOf(refs[i].id))}
        return KnowledgeAssetCatalog(refs,objects,bindings)
    }
    @Test fun requiresCommonDocumentedVariantHardwareAndSource(){
        val c=catalog()
        val result=KnowledgeTableReviewTargets.select(c,context)
        assertEquals(4,result.eligibleBindingCount)
        assertEquals(1,result.targets.size)
        assertEquals(listOf(c.bindings[0].id,c.bindings[1].id),result.targets.single().key)
        assertEquals(1,result.targets.single().sharedSourceCount)
        assertTrue(KnowledgeTableReviewTargets.select(c,context.copy(engine="")).targets.isEmpty())
        assertTrue(KnowledgeTableReviewTargets.select(c,context.copy(other=mapOf("fuel" to "diesel"))).targets.isEmpty())
        val restricted=c.copy(references=c.references.map{it.copy(variants=listOf(variant.copy(scopeRestricted=true)))})
        assertTrue(KnowledgeTableReviewTargets.select(restricted,context).targets.isEmpty())
        val differentVariant=c.copy(references=c.references.mapIndexed{i,r->if(i==1)r.copy(variantIds=listOf("variant.other"))else r})
        assertTrue(KnowledgeTableReviewTargets.select(differentVariant,context).targets.isEmpty())
    }
    @Test fun flexFuelReviewCanFindUnreviewedPairsWithoutAssumingFuelOrController(){
        val c=catalog()
        val lfx=variant.copy(make="Chevrolet",model="Camaro",engine="LFX")
        val revised=c.copy(references=c.references.mapIndexed{i,r->
            r.copy(manufacturer="GM",family=if(i==2)"E39A" else "E39",os="12648907",variants=listOf(lfx))
        })
        val ctx=KnowledgeContext("Chevrolet","Camaro",2013,"LFX")
        assertTrue(KnowledgeTableReviewTargets.select(revised,ctx).targets.isEmpty())
        val choices=KnowledgeTableReviewTargets.flexFuelScopes(revised,ctx)
        assertEquals(listOf(KnowledgeTableReviewTargets.FuelScope("E39","gasoline"),
            KnowledgeTableReviewTargets.FuelScope("E39A","gasoline")),choices)
        val chosen=KnowledgeTableReviewTargets.selectFlexFuel(revised,ctx,choices.first())
        assertEquals(1,chosen.targets.size)
        assertEquals(0,chosen.targets.single().existingTableCount)
        assertTrue(KnowledgeTableReviewTargets.selectFlexFuel(revised,ctx,choices.last()).targets.isEmpty())
        assertThrows(IllegalArgumentException::class.java){
            KnowledgeTableReviewTargets.selectFlexFuel(revised,ctx,KnowledgeTableReviewTargets.FuelScope("E39","e85"))
        }
    }

    @Test fun flexFuelTargetsRejectMixedAliasesUnknownOsAndNonGmReferences(){
        val original=catalog()
        val lfx=variant.copy(make="Chevrolet",model="Camaro",engine="LFX")
        val ctx=KnowledgeContext("Chevrolet","Camaro",2013,"LFX")
        val c=original.copy(references=original.references.mapIndexed{i,r->
            r.copy(manufacturer="GM",family=if(i==2)"E39A" else "E39",os="12648907",variants=listOf(lfx))
        })
        val scope=KnowledgeTableReviewTargets.FuelScope("E39","gasoline")
        val mixed=c.copy(bindings=c.bindings.mapIndexed{i,b->
            if(i==0)b.copy(references=b.references+c.references[2].id)else b
        })
        assertTrue(KnowledgeTableReviewTargets.selectFlexFuel(mixed,ctx,scope).targets.isEmpty())
        val placeholder=c.copy(references=c.references.map{it.copy(os="OS")})
        assertTrue(KnowledgeTableReviewTargets.flexFuelScopes(placeholder,ctx).isEmpty())
        val foreign=c.copy(references=c.references.map{it.copy(manufacturer="Other")})
        assertTrue(KnowledgeTableReviewTargets.flexFuelScopes(foreign,ctx).isEmpty())
        val conflicting=c.copy(bindings=c.bindings.mapIndexed{i,b->
            if(i==0)b.copy(references=b.references+c.references[3].id)else b
        })
        assertTrue(KnowledgeTableReviewTargets.selectFlexFuel(conflicting,ctx,scope).targets.isEmpty())
    }

    @Test fun prioritizesNewPairWithCommonDocumentedIntermediateObject(){
        val original=catalog()
        val c=original.copy(references=original.references.mapIndexed{i,r->
            if(i==2)r.copy(hardware="HW")else r
        })
        val table=KnowledgeTableComparison.Table("fixture.scalar",KnowledgeText("Scalaire","Scalar"),1,1,
            KnowledgeTableComparison.Field("unit",KnowledgeTableComparison.Encoding(0,KnowledgeTableComparison.Type.U8,true,1,0,1),
                KnowledgeTableComparison.Encoding(0,KnowledgeTableComparison.Type.U8,true,1,0,1)),null,null)
        fun pair(i:Int,j:Int)=KnowledgeTableComparison.PairDefinition("pair.$i.$j",c.bindings[i].id,c.bindings[j].id,
            32,32,listOf("fixture.source"),listOf(table))
        val report=KnowledgeTableReviewTargets.select(c.copy(tablePairs=listOf(pair(0,2),pair(1,2))),context)
        assertEquals(listOf(c.bindings[0].id,c.bindings[1].id),report.targets.first().key)
        assertEquals(1,report.targets.first().intermediateObjectCount)
        assertEquals(0,report.targets.first().existingTableCount)
    }

    @Test fun aliasesAndExistingOrientationRemainDeterministic(){
        val c=catalog()
        val alias=c.bindings[0].copy(id="asset-ref."+"f".repeat(64))
        val table=KnowledgeTableComparison.Table("fixture.scalar",KnowledgeText("Scalaire","Scalar"),1,1,
            KnowledgeTableComparison.Field("unit",KnowledgeTableComparison.Encoding(0,KnowledgeTableComparison.Type.U8,true,1,0,1),
                KnowledgeTableComparison.Encoding(0,KnowledgeTableComparison.Type.U8,true,1,0,1)),null,null)
        val pair=KnowledgeTableComparison.PairDefinition("fixture.pair",c.bindings[1].id,c.bindings[0].id,32,32,listOf("fixture.source"),listOf(table))
        val reviewed=c.copy(bindings=c.bindings+alias,tablePairs=listOf(pair))
        val result=KnowledgeTableReviewTargets.select(reviewed,context)
        assertEquals(1,result.targets.size);assertEquals(4,result.eligibleObjectCount)
        assertEquals(pair.referenceBindingId,result.targets.single().first.id)
        assertEquals(1,result.targets.single().existingTableCount)
        val reverse=pair.copy(id="fixture.reverse",referenceBindingId=pair.candidateBindingId,candidateBindingId=pair.referenceBindingId)
        val ambiguous=KnowledgeTableReviewTargets.select(reviewed.copy(tablePairs=listOf(pair,reverse)),context)
        assertEquals(1,ambiguous.ambiguousPairCount)
        assertTrue(ambiguous.targets.isEmpty())
        val aliasPair=pair.copy(id="fixture.alias",candidateBindingId=alias.id)
        val aliasConflict=KnowledgeTableReviewTargets.select(reviewed.copy(tablePairs=listOf(pair,aliasPair)),context)
        assertEquals(1,aliasConflict.ambiguousPairCount)
        assertTrue(aliasConflict.targets.isEmpty())
    }
}
