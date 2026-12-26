package com.camarodiag.gen5.knowledge

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CancellationException
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class KnowledgeTableComparisonTest {
    private val source="fixture.source"
    private val leftId="asset-ref."+"a".repeat(64)
    private val rightId="asset-ref."+"b".repeat(64)
    private val variantId="variant."+"c".repeat(64)
    private data class Fixture(val a:ByteArray,val b:ByteArray,val catalog:KnowledgeAssetCatalog,val root:JSONObject)
    private fun fixture(changedAxis:Boolean=false,invalidAxis:Boolean=false,invalidValue:Boolean=false,missingAxis:Boolean=false):Fixture{
        // Synthetic numbers, not data from any vehicle.
        val a=ByteArray(24);val b=ByteArray(28)
        val left=ByteBuffer.wrap(a).order(ByteOrder.LITTLE_ENDIAN)
        val right=ByteBuffer.wrap(b).order(ByteOrder.BIG_ENDIAN)
        listOf(10,20,30,40).forEachIndexed{i,v->left.putShort(i*2,v.toShort())}
        listOf(22,40,64,80).forEachIndexed{i,v->right.putShort(2+i*2,v.toShort())}
        a[10]=1;a[11]=2;b[12]=1;b[13]=if(invalidAxis)1 else if(changedAxis)3 else 2
        a[14]=3;a[15]=4;b[16]=3;b[17]=4
        left.putFloat(20,1.5f);right.putFloat(24,if(invalidValue)Float.NaN else 2.5f)
        fun obj(bytes:ByteArray,id:Long):AssetObject{
            val hash=KnowledgeAssetCrypto.hash(bytes)
            return AssetObject("object."+hash,hash,bytes.size,1,id,"object-"+hash+".enc","0".repeat(64),bytes.size+29,"a".repeat(32))
        }
        val ao=obj(a,1);val bo=obj(b,2)
        val variant=AssetVariant("Fixture","Model",2013,2013,listOf("gasoline"),"Engine",scopeRestricted=false)
        val ref=AssetReference("fixture.ref","calibration","bin","Fixture","ECU-A","ECM","HW","SW","OS",
            emptyList(),listOf(variant),listOf(source),"open_licensed",listOf(variantId))
        val catalog=KnowledgeAssetCatalog(listOf(ref),listOf(ao,bo),listOf(
            AssetBinding(leftId,ao.id,"calibration","bin","open_licensed",listOf(ref.id)),
            AssetBinding(rightId,bo.id,"calibration","bin","open_licensed",listOf(ref.id))))
        fun encoding(offset:Int,type:String="U8",endian:String="LE",scale:Int=1,bias:Int=0,denominator:Int=1)=JSONObject()
            .put("offset",offset).put("type",type).put("endian",endian).put("scaleNumerator",scale)
            .put("biasNumerator",bias).put("denominator",denominator)
        fun field(unit:String,a:JSONObject,b:JSONObject)=JSONObject().put("unit",unit).put("reference",a).put("candidate",b)
        val grid=JSONObject().put("id","fixture.grid").put("name",JSONObject().put("fr","Matrice fictive").put("en","Synthetic grid"))
            .put("rows",2).put("columns",2).put("values",field("unit",encoding(0,"U16"),encoding(2,"U16","BE",denominator=2)))
            .put("xAxis",if(missingAxis)JSONObject.NULL else field("x",encoding(10),encoding(12)))
            .put("yAxis",field("y",encoding(14),encoding(16)))
        val scalar=JSONObject().put("id","fixture.scalar").put("name",JSONObject().put("fr","Scalaire fictif").put("en","Synthetic scalar"))
            .put("rows",1).put("columns",1).put("values",field("unit",encoding(20,"F32"),encoding(24,"F32","BE")))
            .put("xAxis",JSONObject.NULL).put("yAxis",JSONObject.NULL)
        val body=JSONObject().put("schema","camarodiag-reviewed-table-pair-v1").put("referenceBindingId",leftId)
            .put("candidateBindingId",rightId).put("referenceSize",a.size).put("candidateSize",b.size)
            .put("sourceIds",JSONArray().put(source)).put("tables",JSONArray().put(grid).put(scalar)).put("executionAuthorized",false)
        body.put("id","table-pair."+KnowledgeAssetCrypto.hash(KnowledgeAssetParser.canonical(body).toByteArray(Charsets.UTF_8)))
        val root=JSONObject().put("ecu_table_pairs",JSONArray().put(body))
        return Fixture(a,b,catalog.copy(tablePairs=KnowledgeTableComparison.parse(root,catalog)),root)
    }
    private fun compare(f:Fixture)=KnowledgeTableComparison.compare(f.catalog,leftId,f.a,f.b)
    @Test fun exactReviewedPairSupportsDifferentOffsetsEncodingsAndLengths(){
        val f=fixture();val a=f.a.copyOf();val b=f.b.copyOf()
        val r=compare(f)
        assertEquals(KnowledgeTableComparison.Status.REVIEWED_PAIR,r.status)
        assertTrue(r.candidateDigestMatched);assertFalse(r.physicalOriginVerified);assertFalse(r.executionAuthorized)
        val grid=r.tables[0];assertEquals(KnowledgeTableComparison.TableStatus.ALIGNED,grid.status)
        assertEquals(0,grid.xAxis!!.changedCount);assertEquals(0,grid.yAxis!!.changedCount)
        val v=grid.values!!
        assertEquals(2,v.changedCount);assertEquals(10.0,v.referenceMin,0.0);assertEquals(40.0,v.referenceMax,0.0);assertEquals(11.0,v.candidateMin,0.0);assertEquals(40.0,v.candidateMax,0.0)
        assertEquals(0.0,v.minDelta,0.0);assertEquals(2.0,v.maxDelta,0.0)
        assertEquals(1.0,r.tables[1].values!!.maxDelta,0.0)
        assertArrayEquals(a,f.a);assertArrayEquals(b,f.b)
        val unknown=b.copyOf().also{it[0]=1}
        assertEquals(KnowledgeTableComparison.Status.UNKNOWN_CANDIDATE,KnowledgeTableComparison.compare(f.catalog,leftId,a,unknown).status)
        assertEquals(KnowledgeTableComparison.Status.NO_REVIEWED_PAIR,KnowledgeTableComparison.compare(f.catalog.copy(tablePairs=emptyList()),leftId,a,b).status)
    }
    @Test fun reverseComparisonReorientsReviewedFieldsAndRejectsAmbiguousPairs(){
        val f=fixture()
        val r=KnowledgeTableComparison.compare(f.catalog,rightId,f.b,f.a)
        assertEquals(KnowledgeTableComparison.Status.REVIEWED_PAIR,r.status)
        val v=r.tables[0].values!!
        assertEquals(2,v.changedCount);assertEquals(11.0,v.referenceMin,0.0)
        assertEquals(10.0,v.candidateMin,0.0)
        assertEquals(-2.0,v.minDelta,0.0);assertEquals(0.0,v.maxDelta,0.0)
        assertEquals(-1.0,r.tables[1].values!!.minDelta,0.0)
        assertEquals(listOf(source),r.sourceIds)
        val unknown=f.a.copyOf().also{it[0]=0}
        assertEquals(KnowledgeTableComparison.Status.UNKNOWN_CANDIDATE,
            KnowledgeTableComparison.compare(f.catalog,rightId,f.b,unknown).status)
        val forward=f.catalog.tablePairs.single()
        fun swap(field:KnowledgeTableComparison.Field)=field.copy(reference=field.candidate,candidate=field.reference)
        val reverse=forward.copy(id="reverse-fixture",referenceBindingId=rightId,candidateBindingId=leftId,
            referenceSize=f.b.size,candidateSize=f.a.size,tables=forward.tables.map{t->
                t.copy(values=swap(t.values),xAxis=t.xAxis?.let{swap(it)},yAxis=t.yAxis?.let{swap(it)})
            })
        val both=f.catalog.copy(tablePairs=listOf(forward,reverse))
        assertEquals(KnowledgeTableComparison.Status.AMBIGUOUS_CANDIDATE,
            KnowledgeTableComparison.compare(both,rightId,f.b,f.a).status)
    }
    @Test fun differentOrMissingAxesNeverProduceCellDeltas(){
        for(f in listOf(fixture(changedAxis=true),fixture(missingAxis=true))){
            val grid=compare(f).tables[0]
            assertEquals(KnowledgeTableComparison.TableStatus.AXES_UNALIGNED,grid.status);assertNull(grid.values)
        }
        assertEquals(KnowledgeTableComparison.TableStatus.INVALID_NUMERIC_DATA,compare(fixture(invalidAxis=true)).tables[0].status)
        assertEquals(KnowledgeTableComparison.TableStatus.INVALID_NUMERIC_DATA,compare(fixture(invalidValue=true)).tables[1].status)
    }
    @Test fun rejectDetachedMalformedAndTamperedDefinitions(){
        val f=fixture()
        val body=f.root.getJSONArray("ecu_table_pairs").getJSONObject(0)
        val mutations=listOf<(JSONObject)->Unit>(
            {it.put("candidateBindingId",leftId)},
            {it.put("sourceIds",JSONArray().put("unknown"))},
            {it.getJSONArray("tables").getJSONObject(0).getJSONObject("values").getJSONObject("reference").put("denominator",0)},
            {it.getJSONArray("tables").getJSONObject(0).getJSONObject("name").put("fr","Changed")},
            {it.put("executionAuthorized",true)}
        )
        for(m in mutations){
            val changed=JSONObject(body.toString());m(changed)
            val root=JSONObject().put("ecu_table_pairs",JSONArray().put(changed))
            assertThrows(Exception::class.java){KnowledgeTableComparison.parse(root,f.catalog)}
        }
        assertThrows(Exception::class.java){
            KnowledgeTableComparison.parse(f.root,f.catalog.copy(references=f.catalog.references.map{it.copy(variantIds=emptyList())}))
        }
        val altered=f.a.copyOf().also{it[0]=0}
        assertThrows(IllegalArgumentException::class.java){KnowledgeTableComparison.compare(f.catalog,leftId,altered,f.b)}
    }
    @Test fun unknownImageIdentityHintsRemainSeparateFromEngineeringDefinitions(){
        val f=fixture();val unknown=f.a.copyOf().also{it[0]=0}
        val table=KnowledgeTableComparison.compare(f.catalog,leftId,f.a,unknown)
        assertEquals(KnowledgeTableComparison.Status.UNKNOWN_CANDIDATE,table.status)
        val identity=KnowledgeTableComparison.identityHints(f.catalog,leftId,f.a,unknown)
        assertEquals(2,identity.definitionCount)
        assertTrue(identity.rows.all{it.status==KnowledgeTableIdentity.Status.INSUFFICIENT_PATTERN})
        val report=KnowledgeAssetCrypto.compare(f.a,unknown).copy(tableComparison=table,tableIdentity=identity)
        val evidence=KnowledgeAssetChatEvidence.comparison(report,listOf(source))
        assertEquals(identity,evidence.tableIdentity)
        assertFalse(evidence.tableIdentity!!.tableDefinitionsVerified)
        assertFalse(evidence.toString().contains("offset="))
        assertFalse(evidence.toString().contains(KnowledgeAssetCrypto.hash(unknown)))
        assertThrows(IllegalArgumentException::class.java){
            KnowledgeTableComparison.identityHints(f.catalog,leftId,unknown,f.b)
        }
    }
    @Test fun detachedChatReportContainsNoImageOrOffsetsAndCancellationEscapes(){
        val f=fixture()
        val report=KnowledgeAssetCrypto.compare(f.a,f.b).copy(tableComparison=compare(f))
        val evidence=KnowledgeAssetChatEvidence.comparison(report,listOf(source))
        assertEquals(KnowledgeTableComparison.Status.REVIEWED_PAIR,evidence.tables.status)
        assertFalse(evidence.toString().contains(KnowledgeAssetCrypto.hash(f.b)))
        assertFalse(evidence.toString().contains("offset="))
        assertEquals(listOf(source),evidence.sourceIds)
        var calls=0
        assertThrows(CancellationException::class.java){
            KnowledgeTableComparison.compare(f.catalog,leftId,f.a,f.b){if(++calls==4)throw CancellationException("Test cancelled")}
        }
    }

    @Test fun conflictingReviewsUnderDifferentAliasesAreAmbiguous(){
        val f=fixture()
        val a=f.catalog.bindings.single{it.id==leftId}
        val b=f.catalog.bindings.single{it.id==rightId}
        val aliasA=a.copy(id="alias-a")
        val aliasB=b.copy(id="alias-b")
        val original=f.catalog.tablePairs.single()
        val aliasReview=original.copy(id="alias-review",referenceBindingId=aliasA.id,candidateBindingId=aliasB.id)
        val catalog=f.catalog.copy(bindings=f.catalog.bindings+listOf(aliasA,aliasB),
            tablePairs=listOf(original,aliasReview))
        assertEquals(KnowledgeTableComparison.Status.AMBIGUOUS_CANDIDATE,
            KnowledgeTableComparison.compare(catalog,leftId,f.a,f.b).status)
        assertEquals(KnowledgeTableComparison.Status.AMBIGUOUS_CANDIDATE,
            KnowledgeTableComparison.compare(catalog,aliasA.id,f.a,f.b).status)
        assertEquals(KnowledgeTableComparison.Status.REVIEWED_PAIR,
            KnowledgeTableComparison.compare(catalog.copy(tablePairs=listOf(original)),leftId,f.a,f.b).status)
    }
}
