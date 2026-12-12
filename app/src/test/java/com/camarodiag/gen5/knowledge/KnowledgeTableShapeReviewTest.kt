package com.camarodiag.gen5.knowledge

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CancellationException

class KnowledgeTableShapeReviewTest {
    private val left="asset-ref."+"a".repeat(64)
    private val right="asset-ref."+"b".repeat(64)
    private val other="asset-ref."+"c".repeat(64)
    private fun enc(offset:Int,type:KnowledgeTableComparison.Type=KnowledgeTableComparison.Type.U16,little:Boolean=true)=
        KnowledgeTableComparison.Encoding(offset,type,little,1,0,1)
    private fun field(a:KnowledgeTableComparison.Encoding,b:KnowledgeTableComparison.Encoding)=KnowledgeTableComparison.Field("synthetic",a,b)
    private val signed=KnowledgeTableComparison.Type.S16
    private val grid=KnowledgeTableComparison.Table("fixture.grid",KnowledgeText("Matrice fictive","Synthetic grid"),8,4,
        field(enc(24),enc(24,signed,false)),field(enc(0),enc(16,signed,false)),field(enc(8),enc(0,signed,false)))
    private val pair=KnowledgeTableComparison.PairDefinition("fixture.pair",left,right,88,88,listOf("fixture.source"),listOf(grid))
    private fun catalog(pairs:List<KnowledgeTableComparison.PairDefinition> = listOf(pair))=
        KnowledgeAssetCatalog(bindings=listOf(left,right,other).map{AssetBinding(it,"fixture.object","calibration","bin","open_licensed",emptyList())},tablePairs=pairs)
    private fun words(values:List<Int>,be:Boolean=false):ByteArray {
        val bytes=ByteArray(values.size*2)
        for((i,v) in values.withIndex()){
            bytes[i*2+(if(be)1 else 0)]=v.toByte()
            bytes[i*2+(if(be)0 else 1)]=(v shr 8).toByte()
        }
        return bytes
    }
    private val values=List(32){it%5}
    private fun forward()=KnowledgeTableShapes.inspect(words(listOf(100,200,300,400,10,20,30,40,50,60,70,80)+values))
    private fun backward()=KnowledgeTableShapes.inspect(words(listOf(100,200,300,400,500,600,700,800,10,20,30,40)+values,true))
    @Test fun reviewedGeometryOverlapIsNotTableIdentity(){
        val r=KnowledgeTableShapeReview.review(forward(),catalog(),left)
        assertEquals(1,r.pairCount);assertEquals(1,r.reviewedTableCount);assertEquals(1,r.eligibleTableCount)
        assertEquals(1,r.overlapGeometryCount);assertEquals(1,r.reviewedGeometryCount)
        assertEquals(KnowledgeTableShapeReview.Geometry(KnowledgeTableShapeReview.Key("U16LE",4,8),1,listOf("fixture.source")),r.geometries.single())
        assertFalse(r.tableDefinitionsVerified);assertFalse(r.compatibilityConfirmed)
        assertFalse(r.executionAuthorized);assertFalse(r.publicationAuthorized)
    }
    @Test fun reverseLayoutUsesItsOwnEncodingAndAxisOrder(){
        val r=KnowledgeTableShapeReview.review(backward(),catalog(),right)
        assertEquals(KnowledgeTableShapeReview.Geometry(KnowledgeTableShapeReview.Key("S16BE",8,4),1,listOf("fixture.source")),r.geometries.single())
    }
    @Test fun excludesGapsAndMixedTypesAndDeduplicatesGeometry(){
        val gap=grid.copy(values=field(enc(26),enc(24,signed,false)))
        val mixed=grid.copy(xAxis=field(enc(0,KnowledgeTableComparison.Type.U8),enc(16,signed,false)))
        val p2=pair.copy(id="fixture.other",sourceIds=listOf("fixture.other"),tables=listOf(grid,gap,mixed))
        val r=KnowledgeTableShapeReview.review(forward(),catalog(listOf(pair,p2)),left)
        assertEquals(4,r.reviewedTableCount);assertEquals(2,r.eligibleTableCount);assertEquals(1,r.reviewedGeometryCount)
        assertEquals(listOf("fixture.other","fixture.source"),r.geometries.single().sourceIds)
        assertEquals(0,KnowledgeTableShapeReview.review(forward(),catalog(),other).pairCount)
        assertEquals(0,KnowledgeTableShapeReview.review(KnowledgeTableShapes.inspect(ByteArray(100)),catalog(),left).overlapGeometryCount)
    }
    @Test fun unknownBindingAndCancellation(){
        assertThrows(IllegalArgumentException::class.java){KnowledgeTableShapeReview.review(forward(),catalog(),"unknown")}
        assertThrows(CancellationException::class.java){KnowledgeTableShapeReview.review(forward(),catalog(),left){throw CancellationException("cancelled")}}
    }
}
