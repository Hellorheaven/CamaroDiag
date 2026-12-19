package com.camarodiag.gen5.knowledge

import org.junit.Assert.*
import org.junit.Test

class FlexFuelTableEvidenceTest {
    private val context=KnowledgeContext("Chevrolet","Camaro",2012,"LFX")
    private fun table(id:String,name:String,rows:Int=1,cols:Int=1):KnowledgeTableComparison.Table{
        val enc=KnowledgeTableComparison.Encoding(0,KnowledgeTableComparison.Type.U8,true,1,0,1)
        return KnowledgeTableComparison.Table(id,KnowledgeText(name,name),rows,cols,
            KnowledgeTableComparison.Field("unit",enc,enc),null,null)
    }
    @Test fun onlyExplicitScalarFuelSwitchIsAnActivationCandidate(){
        val classify:(KnowledgeTableComparison.Table)->FlexFuelTableEvidence.Category?=FlexFuelTableEvidence::classify
        assertEquals(FlexFuelTableEvidence.Category.ACTIVATION_SCALAR,classify(table("flexfuel-enable","FlexFuel activation")))
        assertEquals(FlexFuelTableEvidence.Category.ACTIVATION_SCALAR,classify(table("flex-fuel-option","Flex Fuel Option")))
        assertEquals(FlexFuelTableEvidence.Category.SENSOR_PARAMETER,classify(table("flexfuel-sensor-enable","Flex Fuel Sensor Enable")))
        assertEquals(FlexFuelTableEvidence.Category.SENSOR_PARAMETER,classify(table("ethanol-frequency","Ethanol frequency",2,3)))
        assertEquals(FlexFuelTableEvidence.Category.ETHANOL_TABLE,classify(table("flexfuel-diagnostic-enable","FlexFuel diagnostic enable")))
        assertEquals(FlexFuelTableEvidence.Category.ETHANOL_TABLE,classify(table("e85","E85",2,3)))
        assertEquals(FlexFuelTableEvidence.Category.ETHANOL_TABLE,classify(table("e85-switch","E85 switch",2,3)))
        assertEquals(FlexFuelTableEvidence.Category.GASOLINE_TABLE,classify(table("essence","Essence")))
        assertEquals(FlexFuelTableEvidence.Category.AMBIGUOUS_FUEL_TABLE,classify(table("fuel","Essence et éthanol")))
        assertNull(classify(table("enable","Enable")))
        assertNull(classify(table("e850","Generic")))
    }
    @Test fun compactIdentifiersPreserveFuelSensorAndDiagnosticDistinctions(){
        val classify:(KnowledgeTableComparison.Table)->FlexFuelTableEvidence.Category?=FlexFuelTableEvidence::classify
        assertEquals(FlexFuelTableEvidence.Category.ACTIVATION_SCALAR,classify(table("FlexFuelEnable","Option")))
        assertEquals(FlexFuelTableEvidence.Category.SENSOR_PARAMETER,classify(table("flexFuelSensorEnable","Option")))
        assertEquals(FlexFuelTableEvidence.Category.ETHANOL_TABLE,classify(table("FlexFuelDiagnosticEnable","Option")))
        assertEquals(FlexFuelTableEvidence.Category.AMBIGUOUS_FUEL_TABLE,classify(table("GasolineEthanolBlend","Table")))
        assertNull(classify(table("E850Enable","Option")))
    }
    @Test fun reviewRequiresUnambiguousScopeAndNeverVerifiesActivation(){
        val v=AssetVariant("Chevrolet","Camaro",2012,2012,listOf("gasoline"),"LFX",scopeRestricted=false)
        fun ref(id:String,family:String="E39",os:String="12648907")=AssetReference(id,"calibration","bin","GM",
            family,"ECM","HW","SW",os,emptyList(),listOf(v),listOf("source"),"manufacturer",listOf("variant"))
        fun obj(id:String)=AssetObject(id,"0".repeat(64),128,1,1,"fixture","0".repeat(64),157,"0".repeat(32))
        val objects=listOf(obj("one"),obj("two"))
        val a=AssetBinding("a","one","calibration","bin","manufacturer",listOf("ra"))
        val b=AssetBinding("b","two","calibration","bin","manufacturer",listOf("rb"))
        val pair=KnowledgeTableComparison.PairDefinition("pair","a","b",128,128,listOf("source"),
            listOf(table("flexfuel-enable","FlexFuel enable"),table("ethanol","Ethanol",2,3),table("gasoline","Gasoline")))
        val catalog=KnowledgeAssetCatalog(listOf(ref("ra"),ref("rb")),objects,listOf(a,b),tablePairs=listOf(pair))
        val report=FlexFuelTableEvidence.inspect(catalog,context,12648907)
        assertEquals(3,report.rows.size)
        assertTrue(report.rows.all{it.family=="E39"&&it.hardware=="HW"&&it.osId==12648907L&&it.definitionCount==1&&it.pairCount==1})
        assertEquals(listOf("source"),report.sourceIds)
        assertEquals(3,report.definitionTotal)
        assertEquals(3,report.definitions.size)
        val definition=report.definitions.single{it.category==FlexFuelTableEvidence.Category.ACTIVATION_SCALAR}
        assertEquals("flexfuel-enable",definition.tableId)
        assertEquals("pair",definition.pairId)
        assertEquals("FlexFuel enable",definition.name.en)
        assertEquals(listOf("source"),definition.sourceIds)
        assertEquals(1,definition.rows)
        assertEquals(1,definition.columns)
        assertEquals(12648907L,definition.osId)
        assertFalse(report.activationVerified)
        assertFalse(report.gasolineUnchangedVerified)
        assertFalse(report.executionAuthorized)
        assertTrue(FlexFuelTableEvidence.inspect(catalog,context,12648908).rows.isEmpty())
        assertTrue(FlexFuelTableEvidence.inspect(catalog.copy(references=listOf(ref("ra"),ref("rb","E39A"))),context).rows.isEmpty())
        val restricted=catalog.copy(references=listOf(
            ref("ra"),ref("rb").copy(variants=listOf(v.copy(scopeRestricted=true)))))
        assertTrue(FlexFuelTableEvidence.inspect(restricted,context).rows.isEmpty())
        val wrongVariant=v.copy(model="Impala")
        val unrelatedCommon=catalog.copy(references=listOf(
            ref("ra").copy(variants=listOf(v,wrongVariant),variantIds=listOf("camaro-a","impala")),
            ref("rb").copy(variants=listOf(v,wrongVariant),variantIds=listOf("camaro-b","impala"))))
        assertTrue(FlexFuelTableEvidence.inspect(unrelatedCommon,context).rows.isEmpty())
        val alias=ref("alias").copy(sourceIds=listOf("other-source"))
        val mixedSources=catalog.copy(references=catalog.references+alias,
            bindings=listOf(a.copy(references=listOf("ra","alias")),b))
        assertTrue(FlexFuelTableEvidence.inspect(mixedSources,context).rows.isEmpty())
        val reverse=pair.copy(id="reverse",referenceBindingId="b",candidateBindingId="a")
        assertTrue(FlexFuelTableEvidence.inspect(catalog.copy(tablePairs=listOf(pair,reverse)),context).rows.isEmpty())
        val aliasA=a.copy(id="alias-a")
        val aliasB=b.copy(id="alias-b")
        val aliasPair=pair.copy(id="alias-pair",referenceBindingId=aliasA.id,candidateBindingId=aliasB.id)
        val conflictingAliases=catalog.copy(bindings=catalog.bindings+listOf(aliasA,aliasB),
            tablePairs=listOf(pair,aliasPair))
        val unresolved=FlexFuelTableEvidence.inspect(conflictingAliases,context)
        assertTrue(unresolved.rows.isEmpty())
        assertEquals(0,unresolved.definitionTotal)
        val generic=catalog.copy(references=catalog.references.map{it.copy(hardware="generic")})
        assertTrue(FlexFuelTableEvidence.inspect(generic,context).rows.isEmpty())
        val e39a=catalog.copy(references=listOf(ref("ra","E39A"),ref("rb","E39A")))
        assertTrue(FlexFuelTableEvidence.inspect(e39a,context).rows.all{it.family=="E39A"})
        assertEquals(3,FlexFuelTableEvidence.inspect(e39a,context).rows.size)
        val secondRefs=listOf(ref("rc",os="12648908"),ref("rd",os="12648908"))
        // Independent OS coverage requires independent binary objects.
        // Reusing the first pair via aliases is now deliberately ambiguous.
        val secondObjects=listOf(obj("three"),obj("four"))
        val secondBindings=listOf(a.copy(id="c",objectId="three",references=listOf("rc")),
            b.copy(id="d",objectId="four",references=listOf("rd")))
        val secondPair=pair.copy(id="pair2",referenceBindingId="c",candidateBindingId="d")
        val multi=catalog.copy(references=catalog.references+secondRefs,
            objects=catalog.objects+secondObjects,bindings=catalog.bindings+secondBindings,
            tablePairs=catalog.tablePairs+secondPair)
        val all=FlexFuelTableEvidence.inspect(multi,context)
        assertEquals(6,all.rows.size)
        assertEquals(setOf(12648907L,12648908L),all.rows.map{it.osId}.toSet())
        assertEquals(3,FlexFuelTableEvidence.inspect(multi,context,12648907L).rows.size)
    }
}
