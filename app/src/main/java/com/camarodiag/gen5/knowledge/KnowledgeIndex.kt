package com.camarodiag.gen5.knowledge

import java.text.Normalizer
import java.util.Locale

/** Read-only documentary retrieval. No connection to ECU commands or model tools. */
internal data class KnowledgeSource(val id: String, val publisher: String, val title: String, val url: String)
internal data class KnowledgeReference(val source: KnowledgeSource, val locator: String)
internal data class KnowledgeText(val fr: String, val en: String) {
    fun localized(french: Boolean) = if (french) fr else en
}
internal data class KnowledgeEntry(
    val id: String, val topic: String, val scope: Map<String, String>,
    val keywords: List<String>, val summary: KnowledgeText, val limitations: KnowledgeText,
    val references: List<KnowledgeReference>
)
internal data class KnowledgeCorpus(val revision: Int, val entries: List<KnowledgeEntry>)
internal data class KnowledgeContext(
    val make: String = "", val model: String = "", val year: Int? = null,
    val engine: String = "", val market: String = "", val module: String = "",
    val transmission: String = "", val other: Map<String, String> = emptyMap()
)
internal enum class KnowledgeApplicability { MATCH, UNKNOWN, CONFLICT }
internal data class KnowledgeHit(val entry: KnowledgeEntry, val applicability: KnowledgeApplicability, val score: Int)

internal object KnowledgeIndex {
    private fun normalized(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
            .lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), " ").trim()
    private fun words(s: String) = normalized(s).split(' ').filter { it.length >= 2 }.toSet()
    private fun compare(required: String, actual: String): KnowledgeApplicability {
        if (actual.isBlank()) return KnowledgeApplicability.UNKNOWN
        return if (normalized(required) == normalized(actual)) KnowledgeApplicability.MATCH else KnowledgeApplicability.CONFLICT
    }
    private fun engine(required: String, actual: String): KnowledgeApplicability {
        if (actual.isBlank()) return KnowledgeApplicability.UNKNOWN
        if (normalized(required) == normalized(actual)) return KnowledgeApplicability.MATCH
        // Explicit RPO tokens only: don't infer compatibility from displacement or cylinder count.
        val known = setOf("LLT","LFX","LS3","L99","LSA","LS7","LTG","LGX","LT1","LT4")
        fun rpos(value: String) = value.uppercase(Locale.ROOT).split(Regex("[^A-Z0-9]+")).filter { it in known }.toSet()
        val requiredRpos = rpos(required)
        val actualRpos = rpos(actual)
        return when {
            requiredRpos.isNotEmpty() && actualRpos.size == 1 ->
                if (actualRpos.single() in requiredRpos) KnowledgeApplicability.MATCH else KnowledgeApplicability.CONFLICT
            else -> KnowledgeApplicability.UNKNOWN
        }
    }
    private fun market(required: String, actual: String): KnowledgeApplicability {
        if (normalized(required) == "general") return KnowledgeApplicability.MATCH
        if (actual.isBlank()) return KnowledgeApplicability.UNKNOWN
        if (normalized(required) == normalized(actual)) return KnowledgeApplicability.MATCH
        // The application's US_CA profile doesn't establish a US-only or Canadian-only market.
        val region = normalized(actual)
        val wanted = normalized(required)
        if (region == "us canada" && wanted == "north america") return KnowledgeApplicability.MATCH
        if (region == "north america" && wanted == "us canada") return KnowledgeApplicability.UNKNOWN
        if (region in setOf("us canada","north america") && wanted in setOf("us","canada")) return KnowledgeApplicability.UNKNOWN
        if (region in setOf("us","canada") && wanted in setOf("us canada","north america")) return KnowledgeApplicability.MATCH
        return KnowledgeApplicability.CONFLICT
    }
    fun applicability(entry: KnowledgeEntry, context: KnowledgeContext): KnowledgeApplicability {
        val scope = entry.scope
        val checks = mutableListOf<KnowledgeApplicability>()
        val from = scope["year_from"]?.toIntOrNull()
        val to = scope["year_to"]?.toIntOrNull()
        if ("year_from" in scope || "year_to" in scope) {
            checks += when {
                from == null || to == null || from > to -> KnowledgeApplicability.UNKNOWN
                context.year == null -> KnowledgeApplicability.UNKNOWN
                context.year in from..to -> KnowledgeApplicability.MATCH
                else -> KnowledgeApplicability.CONFLICT
            }
        }
        for ((key,value) in scope) {
            checks += when(key) {
                "year_from","year_to" -> continue
                "make" -> compare(value,context.make)
                "model" -> compare(value,context.model)
                "engine" -> engine(value,context.engine)
                "market" -> market(value,context.market)
                "module" -> compare(value,context.module)
                "transmission" -> compare(value,context.transmission)
                else -> compare(value,context.other[key].orEmpty())
            }
        }
        return when {
            KnowledgeApplicability.CONFLICT in checks -> KnowledgeApplicability.CONFLICT
            checks.isEmpty() || KnowledgeApplicability.UNKNOWN in checks -> KnowledgeApplicability.UNKNOWN
            else -> KnowledgeApplicability.MATCH
        }
    }
    /** Exact DTC tokens are mandatory when a code is supplied. No invented cause or repair. */
    fun search(corpus: KnowledgeCorpus, query: String, context: KnowledgeContext,
               dtcOnly: Boolean = false, includeUnknown: Boolean = false, limit: Int = 12): List<KnowledgeHit> {
        val q = query.trim().take(256)
        val tokens = words(q)
        if (tokens.isEmpty()) return emptyList()
        val dtcPattern = Regex("\\b[PBCU][0-3][0-9A-F]{3}\\b", RegexOption.IGNORE_CASE)
        val codes = dtcPattern.findAll(q).map { it.value.uppercase(Locale.ROOT) }.toSet()
        if (dtcOnly && codes.isEmpty()) return emptyList()
        return corpus.entries.asSequence().mapNotNull { entry ->
            val applies = applicability(entry,context)
            if (applies == KnowledgeApplicability.CONFLICT || (!includeUnknown && applies != KnowledgeApplicability.MATCH)) return@mapNotNull null
            val keyText = entry.keywords.joinToString(" ") + " " + entry.topic
            val text = keyText + " " + entry.summary.fr + " " + entry.summary.en
            val entryCodes = dtcPattern.findAll(text).map { it.value.uppercase(Locale.ROOT) }.toSet()
            if (codes.isNotEmpty() && !entryCodes.containsAll(codes)) return@mapNotNull null
            val score = tokens.intersect(words(keyText)).size * 4 + tokens.intersect(words(text)).size
            if (score == 0) null else KnowledgeHit(entry,applies,score)
        }.sortedWith(compareBy<KnowledgeHit> { it.applicability != KnowledgeApplicability.MATCH }
            .thenByDescending { it.score }.thenBy { it.entry.id })
            .take(limit.coerceIn(1,30)).toList()
    }
}
