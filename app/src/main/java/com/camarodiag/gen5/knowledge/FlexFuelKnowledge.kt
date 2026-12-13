package com.camarodiag.gen5.knowledge

/** Exact documentary topic selection for the FlexFuel workspace. No
 * inferred activation status, vehicle writes, raw measurements or VIN. */
internal object FlexFuelKnowledge {
    private val topics = setOf("flexfuel","pid:01:06","pid:01:07","pid:01:08",
        "pid:01:09","pid:01:51","pid:01:52","pid:01:03","pid:01:04","pid:01:05","pid:01:0c")
    /** Bilingual documentary routing, never a physical PID observation. Input is normalized by KnowledgeChat. */
    fun questionTopics(normalized:String):Set<String> {
        val selected=linkedSetOf<String>()
        fun match(pattern:String)=Regex(pattern).containsMatchIn(normalized)
        if(match("""\b(flex ?fuel|e85|ethanol|bioethanol)\b"""))selected+=setOf("flexfuel","pid:01:51","pid:01:52")
        if(match("""\b(stft|ltft|fuel trims?|corrections? (d injection|de carburant|carburant))\b"""))
            selected+=setOf("pid:01:06","pid:01:07","pid:01:08","pid:01:09")
        Regex("""\bpid (?:01 )?(03|04|05|06|07|08|09|0c|51|52)\b""").findAll(normalized)
            .forEach{selected+="pid:01:"+it.groupValues[1]}
        if(selected.isNotEmpty()){
            if(match("""\b(rpm|regime moteur|engine speed)\b"""))selected+="pid:01:0c"
            if(match("""\b(coolant|liquide de refroidissement)\b"""))selected+="pid:01:05"
            if(match("""\b(engine load|charge moteur)\b"""))selected+="pid:01:04"
            if(match("""\b(closed loop|open loop|boucle ouverte|boucle fermee)\b"""))selected+="pid:01:03"
        }
        return selected
    }
    data class Result(val hits:List<KnowledgeHit>, val total:Int, val unknownCount:Int)
    fun find(corpus:KnowledgeCorpus,context:KnowledgeContext,limit:Int=12,selectedTopics:Set<String> = topics):Result {
        require(limit in 1..30 && selectedTopics.all{it in topics})
        val hits=corpus.entries.mapNotNull { entry ->
            if(entry.topic.lowercase(java.util.Locale.ROOT) !in selectedTopics || entry.requiredDtcs.isNotEmpty())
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
