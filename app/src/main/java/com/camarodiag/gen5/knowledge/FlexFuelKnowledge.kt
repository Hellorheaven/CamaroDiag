package com.camarodiag.gen5.knowledge

/** Exact documentary topic selection for the FlexFuel workspace. No
 * inferred activation status, vehicle writes, raw measurements or VIN. */
internal object FlexFuelKnowledge {
    private val topics = setOf("flexfuel","pid:01:06","pid:01:07","pid:01:08",
        "pid:01:09","pid:01:51","pid:01:52")
    data class Result(val hits:List<KnowledgeHit>, val total:Int, val unknownCount:Int)
    fun find(corpus:KnowledgeCorpus,context:KnowledgeContext,limit:Int=12):Result {
        require(limit in 1..30)
        val hits=corpus.entries.mapNotNull { entry ->
            if(entry.topic.lowercase(java.util.Locale.ROOT) !in topics || entry.requiredDtcs.isNotEmpty())
                return@mapNotNull null
            val scope=KnowledgeIndex.applicability(entry,context)
            if(scope !in setOf(KnowledgeApplicability.MATCH,KnowledgeApplicability.UNKNOWN))
                return@mapNotNull null
            KnowledgeHit(entry,scope,if(scope==KnowledgeApplicability.MATCH) 2 else 1)
        }.sortedWith(compareByDescending<KnowledgeHit>{it.score}
            .thenByDescending{it.entry.traceability().sourcesWithReviewDeclared}
            .thenBy{it.entry.id})
        return Result(hits.take(limit),hits.size,hits.count{it.applicability==KnowledgeApplicability.UNKNOWN})
    }
}
