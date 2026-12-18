package com.camarodiag.gen5.knowledge

import java.util.Locale

/** Coverage of the available local corpus, not evidence that a fault occurred.
 * Compute before the UI and model candidate limits. No network or publication. */
internal object KnowledgeCoverage {
    enum class Status { DOCUMENTED_SCOPE, SCOPE_UNCONFIRMED, ANALOGY, COMMUNITY_ONLY, NO_MATCHING_REFERENCE }
    data class Code(val code:String,val documentaryMatches:Int,val communityMatches:Int,
        val status:Status,val metadataIncomplete:Boolean)
    data class Report(val codes:List<Code>,val totalDocumentaryMatches:Int,val totalCommunityMatches:Int,
        val questionOnly:Boolean=false){
        val vehicleVerified get()=false
    }
    data class Result(val hits:List<KnowledgeHit>,val community:List<KnowledgeCommunityRecord>,val coverage:Report)
    fun evaluate(corpus:KnowledgeCorpus,context:KnowledgeContext,codes:Set<String>,symptoms:String="",
        questionOnly:Boolean=false):Result {
        val normalized=codes.map{it.uppercase(Locale.ROOT)}.toSortedSet()
        require(normalized.size<=32&&normalized.all{Regex("[PBCU][0-3][0-9A-F]{3}").matches(it)})
        var allHits:List<KnowledgeHit> = emptyList()
        var allCommunity:List<KnowledgeCommunityRecord> = emptyList()
        val hits=if(normalized.isNotEmpty())KnowledgeIndex.diagnose(corpus,normalized,context,symptoms){allHits=it}
            else KnowledgeIndex.search(corpus,symptoms,context,includeUnknown=true,includeAnalogy=true,onCandidates={allHits=it})
        val community=KnowledgeCommunity.leads(corpus,context,normalized){allCommunity=it}
        val byCode=mutableMapOf<String,MutableList<KnowledgeHit>>()
        for(hit in allHits)for(code in hit.matchedDtcs)byCode.getOrPut(code){mutableListOf()}.add(hit)
        val communityCounts=mutableMapOf<String,Int>()
        for(lead in allCommunity)for(code in lead.dtcs)communityCounts[code]=(communityCounts[code]?:0)+1
        val rows=normalized.map{code->
            val candidates=byCode[code].orEmpty()
            val n=communityCounts[code]?:0
            val status=when{
                candidates.any{it.applicability==KnowledgeApplicability.MATCH}->Status.DOCUMENTED_SCOPE
                candidates.any{it.applicability==KnowledgeApplicability.UNKNOWN}->Status.SCOPE_UNCONFIRMED
                candidates.any{it.applicability==KnowledgeApplicability.ANALOGY}->Status.ANALOGY
                n>0->Status.COMMUNITY_ONLY
                else->Status.NO_MATCHING_REFERENCE
            }
            val incomplete=candidates.any{hit->
                val t=hit.entry.traceability()
                t.uniqueSources==0||t.sourcesWithLocator<t.uniqueSources||t.sourcesWithReviewDeclared<t.uniqueSources
            }
            Code(code,candidates.size,n,status,incomplete)
        }
        return Result(hits,community,Report(rows,allHits.size,allCommunity.size,questionOnly))
    }
}
