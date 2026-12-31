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
    @Test fun validatesSelectedLeadsAndRejectsDuplicateObjectAliases(){
        val r=AssetReference("a","firmware","bin","GM","E39","ECM",null,null,null,
            emptyList(),emptyList(),emptyList(),"manufacturer")
        val h="a".repeat(64)
        val obj=AssetObject("object."+h,h,16,1,1,"fixture","0".repeat(64),45,"0".repeat(32))
        val b=AssetBinding("a",obj.id,"firmware","bin","manufacturer",listOf(r.id))
        val catalog=KnowledgeAssetCatalog(listOf(r),listOf(obj),listOf(b,b.copy(id="alias")))
        val valid=lead("a")
        KnowledgeAssetCandidates.requireCatalogueCandidates(catalog,identification(listOf(valid)))
        for(rows in listOf(listOf(valid,valid.copy(bindingId="alias")),listOf(valid.copy(kind="calibration")),
            listOf(valid.copy(referenceSize=15)),listOf(valid.copy(sameSize=false)))){
            assertThrows(IllegalArgumentException::class.java){
                KnowledgeAssetCandidates.requireCatalogueCandidates(catalog,identification(rows))
            }
        }
    }
    @Test fun inconsistentComparisonCannotBecomeClosestCandidate(){
        val rows=listOf(lead("bad-ranges"),lead("bad-identity"),lead("bad-zero"),lead("valid"))
        val report=KnowledgeAssetCandidates.compare(identification(rows),{}){
            when(it.bindingId){
                "bad-ranges"->AssetComparison(16,16,15,3,false)
                "bad-identity"->AssetComparison(16,16,0,0,false)
                "bad-zero"->AssetComparison(16,16,1,0,false)
                else->AssetComparison(16,16,2,1,false)
            }
        }
        assertEquals(4,report.attemptedCount)
        assertEquals(1,report.comparedCount)
        assertEquals("valid",report.groups.first().ranked.single().lead.bindingId)
        assertEquals(3,report.groups.first().unranked.count{it.comparison==null})
    }
    @Test fun unavailableReferencesKeepSafeDistinctReasons(){
        val rows=listOf(lead("large",size=KnowledgeAssetDownload.MOBILE_MAX+1),lead("offline"),lead("invalid"))
        val report=KnowledgeAssetCandidates.compare(identification(rows),{}){
            when(it.bindingId){
                "large"->error("Oversized reference must not be loaded")
                "offline"->error("Private transport details must not be retained")
                else->AssetComparison(16,16,0,1,false)
            }
        }
        val reasons=report.groups.first().unranked.associate{it.lead.bindingId to it.unavailableReason}
        assertEquals(KnowledgeAssetCandidates.UnavailableReason.MOBILE_SIZE_LIMIT,reasons["large"])
        assertEquals(KnowledgeAssetCandidates.UnavailableReason.LOAD_FAILED,reasons["offline"])
        assertEquals(KnowledgeAssetCandidates.UnavailableReason.INVALID_COMPARISON,reasons["invalid"])
        assertEquals(0,report.comparedCount)
    }

    @Test fun invalidLeadsAreRejectedBeforeLoadingAndSelectionIsFrozen(){
        val a=lead("a")
        for(rows in listOf(listOf(a,a),listOf(a.copy(kind="unknown")),
            listOf(a.copy(sameSize=false)),listOf(a.copy(referenceSize=0)))){
            assertThrows(IllegalArgumentException::class.java){
                KnowledgeAssetCandidates.compare(identification(rows),{}){
                    error("Invalid lead must not be loaded")
                }
            }
        }
        val selection=mutableListOf(a,lead("b"))
        val report=KnowledgeAssetCandidates.compare(identification(selection),{}){
            selection.clear()
            AssetComparison(16,16,1,1,false)
        }
        assertEquals(listOf("a","b"),report.identification.comparisonCandidates.map{it.bindingId})
        assertEquals(2,report.comparedCount)
    }

    @Test fun detachedCandidateCoverageDoesNotTreatUnexaminedReferencesAsCompared(){
        val firmware=KnowledgeAssetChatEvidence.CandidateGroup("firmware",2,1,1,1,1)
        val calibration=KnowledgeAssetChatEvidence.CandidateGroup("calibration",0,0,null,0,0)
        val report=KnowledgeAssetChatEvidence.Candidates(16,10,4,3,listOf(firmware,calibration),emptyList())
        val validated=KnowledgeAssetChatEvidence.validateCandidates(report)
        assertEquals(6,validated.unattemptedCount)
        assertEquals(3,validated.comparedCount)
        for(bad in listOf(report.copy(comparedCount=4),report.copy(attemptedCount=3),
            report.copy(candidateCount=3),report.copy(groups=listOf(firmware,firmware)),
            report.copy(groups=listOf(firmware.copy(minimumChangedBytes=17),calibration)),
            report.copy(groups=listOf(firmware.copy(closestCount=0),calibration)),
            report.copy(groups=listOf(firmware,calibration.copy(minimumChangedBytes=0))))){
            assertThrows(IllegalArgumentException::class.java){
                KnowledgeAssetChatEvidence.validateCandidates(bad)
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
