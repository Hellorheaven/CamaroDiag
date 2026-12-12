package com.camarodiag.gen5.knowledge

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CancellationException

class KnowledgeAssetCandidatesTest {
    private fun lead(id:String,kind:String="firmware",size:Int=16)=
        KnowledgeAssetAnalysis.ComparisonCandidate(id,id,kind,size==16,size)
    private fun identification(rows:List<KnowledgeAssetAnalysis.ComparisonCandidate>)=
        KnowledgeAssetAnalysis.Identification(16,emptyList(),0,rows.count{it.sameSize},rows.count{!it.sameSize},rows,rows.size)
    @Test fun ranksOnlyWithinKindAndEqualLengthAndPreservesTies(){
        val rows=listOf(lead("b"),lead("a"),lead("c"),lead("d","calibration"),lead("e",size=15),lead("f"))
        val report=KnowledgeAssetCandidates.compare(identification(rows),{}){
            if(it.bindingId=="f")error("Unavailable")
            val diff=if(it.bindingId in listOf("a","b"))1 else if(it.bindingId=="e")0 else 3
            AssetComparison(it.referenceSize,16,diff,if(diff==0)0 else 1,false)
        }
        assertEquals(6,report.attemptedCount)
        assertEquals(5,report.comparedCount)
        assertEquals(listOf("a","b","c"),report.groups[0].ranked.map{it.lead.bindingId})
        assertEquals(2,report.groups[0].closestCount)
        assertEquals(listOf("e","f"),report.groups[0].unranked.map{it.lead.bindingId})
        assertNull(report.groups[0].unranked.last().comparison)
        assertEquals("d",report.groups[1].ranked.single().lead.bindingId)
    }
    @Test fun cancellationIsNotAReferenceFailure(){
        assertThrows(CancellationException::class.java){
            KnowledgeAssetCandidates.compare(identification(listOf(lead("a"))),{}){
                throw CancellationException("cancelled")
            }
        }
    }
    @Test fun refusesUnboundedBatch(){
        assertThrows(IllegalArgumentException::class.java){
            KnowledgeAssetCandidates.compare(identification((1..13).map{lead(it.toString())}),{}){
                error("Must not compare")
            }
        }
    }
}
