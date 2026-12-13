package com.camarodiag.gen5.knowledge

import org.junit.Assert.*
import org.junit.Test

class FlexFuelArchiveKnowledgeTest {
    @Test fun exactDigestAndCandidateCountsRemainSeparate(){
        val bytes=byteArrayOf(1,2,3)
        val hash=KnowledgeAssetCrypto.hash(bytes)
        fun obj(h:String,size:Int)=AssetObject("object."+h,h,size,1,1,"fixture","0".repeat(64),size+29,"0".repeat(32))
        fun ref(id:String,family:String,engine:String?)=AssetReference(id,"calibration","bin","GM",family,"ECM",
            null,null,null,emptyList(),listOf(AssetVariant("Chevrolet","Camaro",2012,2012,emptyList(),engine)),emptyList(),"manufacturer")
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
}
