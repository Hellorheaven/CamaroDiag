package com.camarodiag.gen5.knowledge

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

/** Local Gemini Nano ranking, with the same closed output vocabulary as desktop.
 * Candidate tokens are ephemeral. No raw question, identity, record ID, source
 * text, community data or file content is admitted to the model. */
internal object KnowledgeModelRanking {
    private val dtc=Regex("[PBCU][0-3][0-9A-F]{3}")
    private val checkTokens=linkedMapOf(
        "verify_vehicle_scope" to KnowledgeDialogue.Check.SCOPE,
        "confirm_dtc_conditions" to KnowledgeDialogue.Check.COMBINATION,
        "read_freeze_frame" to KnowledgeDialogue.Check.FREEZE_FRAME,
        "review_supported_live_data" to KnowledgeDialogue.Check.LIVE_DATA,
        "consult_documented_sources" to KnowledgeDialogue.Check.SOURCES
    )
    data class Candidate(val token:String,val index:Int,val status:String,val sourceCount:Int,val retrievalScore:Int)
    data class Packet(val candidates:List<Candidate>,val allowedChecks:List<String>){
        fun prompt():String{
            val rows=JSONArray()
            candidates.forEach{rows.put(JSONObject().put("token",it.token).put("status",it.status)
                .put("conditionMet",false).put("sourceCount",it.sourceCount).put("retrievalScore",it.retrievalScore))}
            val payload=JSONObject().put("schema","camarodiag-local-ranking-v1").put("operation","diagnose")
                .put("candidates",rows).put("allowedChecks",JSONArray(allowedChecks))
            return "Rank these documentary leads, not observed faults. Return exactly one JSON object "+
                "with selected (all candidate tokens exactly once) and checks (one to four distinct allowed check tokens). "+
                "Prefer stronger documentary scope, retrieval relevance and cited sources; scores are not probabilities. Never return text, repairs, commands, or claims of verification. Data: "+payload
        }
    }
    data class Selection(val orderedIndices:List<Int>,val suggestedChecks:List<KnowledgeDialogue.Check>){
        val executionAuthorized get()=false
        val publicationAuthorized get()=false
    }
    fun prepare(answer:KnowledgeChat.Result):Packet?{
        if(answer.intent!=KnowledgeChat.Intent.DIAGNOSE||answer.noPriorContext||answer.fileEvidence!=null||answer.hits.isEmpty()||
            answer.hits.any{it.entry.safetyCritical||it.matchedDtcs.isNotEmpty()||it.conditionMet||
                it.applicability !in setOf(KnowledgeApplicability.UNKNOWN,KnowledgeApplicability.ANALOGY)}||
            answer.queryCodes.any{!dtc.matches(it)}||
            answer.hits.map{it.entry.id}.distinct().size!=answer.hits.size)return null
        val candidates=answer.hits.take(12).mapIndexedNotNull{index,hit->
            if(hit.entry.references.isEmpty())null else Candidate("",index,
                if(hit.applicability==KnowledgeApplicability.ANALOGY)"analogy" else "scope_unconfirmed",
                hit.entry.traceability().uniqueSources.coerceAtMost(32),hit.score.coerceIn(0,1000))
        }.mapIndexed{n,c->c.copy(token="E"+(n+1))}
        if(candidates.isEmpty())return null
        val checks=checkTokens.filterValues{it in answer.checks}.keys.toList()
        if(checks.isEmpty())return null
        return Packet(candidates,checks)
    }
    fun validate(raw:String,packet:Packet):Selection{
        require(raw.length in 2..4096)
        val parser=JSONTokener(raw)
        val root=parser.nextValue() as? JSONObject?:error("Invalid ranking")
        require(parser.nextClean()=='\u0000'&&root.keys().asSequence().toSet()==setOf("selected","checks"))
        val selected=root.getJSONArray("selected")
        val checks=root.getJSONArray("checks")
        val byToken=packet.candidates.associateBy{it.token}
        require(selected.length()==byToken.size&&checks.length() in 1..4)
        val rows=(0 until selected.length()).map{byToken.getValue(selected.get(it) as? String?:error("Invalid candidate"))}
        require(rows.distinct().size==rows.size)
        val checkNames=(0 until checks.length()).map{checks.get(it) as? String?:error("Invalid check")}
        require(checkNames.distinct().size==checkNames.size&&checkNames.all{it in packet.allowedChecks})
        // Model ordering never promotes analogy above a documentary match.
        return Selection(rows.sortedBy{if(it.status=="analogy")1 else 0}.map{it.index},
            checkNames.map{checkTokens.getValue(it)})
    }
    fun apply(answer:KnowledgeChat.Result,selection:Selection):KnowledgeChat.Result{
        val packet=prepare(answer)?:return answer
        val indices=selection.orderedIndices
        val expected=packet.candidates.map{it.index}.toSet()
        require(indices.size==expected.size&&indices.toSet()==expected)
        require(selection.suggestedChecks.isNotEmpty()&&selection.suggestedChecks.distinct().size==selection.suggestedChecks.size&&
            selection.suggestedChecks.all{it in answer.checks})
        val ranked=indices.map{answer.hits[it]}
        val remaining=answer.hits.filterIndexed{index,_->index !in expected}
        // Retain every original hit and mandatory check, including those outside
        // the bounded model packet. Stable grouping preserves evidence strength.
        val hits=(ranked+remaining).sortedBy{it.applicability.ordinal}
        return answer.copy(hits=hits)
    }
}
