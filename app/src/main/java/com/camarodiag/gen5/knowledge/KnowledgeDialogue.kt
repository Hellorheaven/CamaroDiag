package com.camarodiag.gen5.knowledge

import java.util.Locale

/** Structured local follow-up. This is documentary retrieval, not a remote LLM.
 * The caller supplies one fixed vehicle scope; nothing is persisted or shared. */
internal object KnowledgeDialogue {
    const val MAX_TURNS = 16
    private val code = Regex("[PBCU][0-3][0-9A-F]{3}")
    private val separators = Regex("[\\s,;]+")
    private val privateText = Regex("(?i)\\b[A-HJ-NPR-Z0-9]{17}\\b|@|https?://|[\\p{Cntrl}]")
    data class Observation(val codes: Set<String>, val symptoms: String)
    data class Turn(val number: Int, val observation: Observation, val hits: List<KnowledgeHit>,
        val checks: List<Check>, val corpusRevision: Int,
        val communityLeads: List<KnowledgeCommunityRecord> = emptyList())
    enum class Check { SCOPE, COMBINATION, FREEZE_FRAME, LIVE_DATA, SOURCES, INSUFFICIENT }

    fun parse(codes: String, symptoms: String): Observation {
        val normalized = codes.trim().takeIf { it.isNotEmpty() }?.split(separators)
            ?.map { it.uppercase(Locale.ROOT) }?.toSet().orEmpty()
        require(codes.length <= 256 && normalized.size <= 32 && normalized.all { code.matches(it) })
        require(symptoms.length <= 256 && !privateText.containsMatchIn(symptoms))
        // A DTC written in prose is not proof of an observed diagnostic code.
        require(!Regex("\\b[PBCU][0-3][0-9A-F]{3}\\b",RegexOption.IGNORE_CASE).containsMatchIn(symptoms))
        require(normalized.isNotEmpty() || symptoms.trim().isNotEmpty())
        return Observation(normalized, symptoms.trim())
    }

    /** Each turn is a replacement observation. Never silently union prior scans. */
    fun evaluate(corpus: KnowledgeCorpus, context: KnowledgeContext, previous: Turn?,
        observation: Observation): Turn {
        require(previous == null || previous.corpusRevision == corpus.revision)
        val n=(previous?.number ?: 0)+1
        require(n in 1..MAX_TURNS)
        val clean=parse(observation.codes.joinToString(" "),observation.symptoms)
        val hits=if(clean.codes.isNotEmpty()) KnowledgeIndex.diagnose(corpus,clean.codes,context,clean.symptoms)
            else KnowledgeIndex.search(corpus,clean.symptoms,context,includeUnknown=true,includeAnalogy=true)
        val checks=if(hits.isEmpty()) listOf(Check.INSUFFICIENT,Check.SCOPE)
            else buildList {
                add(Check.SCOPE)
                if(hits.any { !it.conditionMet }) add(Check.COMBINATION)
                if(clean.codes.isNotEmpty()) add(Check.FREEZE_FRAME)
                add(Check.LIVE_DATA)
                add(Check.SOURCES)
            }
        return Turn(n,clean,hits,checks,corpus.revision,KnowledgeCommunity.leads(corpus,context,clean.codes))
    }
}
