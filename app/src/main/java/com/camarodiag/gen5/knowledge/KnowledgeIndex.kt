package com.camarodiag.gen5.knowledge

import java.text.Normalizer
import java.util.Locale

/** Read-only documentary retrieval. No connection to ECU commands or model tools. */
internal data class KnowledgeSource(val id: String, val publisher: String, val title: String, val url: String, val verification: String? = null)
internal data class KnowledgeReference(val source: KnowledgeSource, val locator: String, val locatorRecorded:Boolean = locator.isNotBlank() && locator!="—")
internal data class KnowledgeText(val fr: String, val en: String) {
    fun localized(french: Boolean) = if (french) fr else en
}
/** Original ordered documentary controls, not a command or inferred procedure. */
internal data class KnowledgeDocumentedChecks(val fr:List<String>,val en:List<String>){
    init { require(listOf(fr,en).all{rows->rows.size<=64&&rows.all{it.isNotBlank()&&it.length<=512}}) }
    fun localized(french:Boolean)=if(french)fr else en
}
internal data class KnowledgeEntry(
    val id: String, val topic: String, val scope: Map<String, String>,
    val keywords: List<String>, val summary: KnowledgeText, val limitations: KnowledgeText,
    val references: List<KnowledgeReference>,
    val minimumMatchingDtcs: Int = 1, val requiredDtcs: Set<String> = emptySet(),
    val variants: List<Map<String,String>> = listOf(scope), val safetyCritical: Boolean = false,
    val recordVerification:String? = null,
    val documentedChecks:KnowledgeDocumentedChecks?=null,
    val dtcDetail:KnowledgeDtcDetail?=null, val dtcMonitor:KnowledgeDtcMonitor?=null
)
internal data class KnowledgeCorpus(val revision: Int, val entries: List<KnowledgeEntry>, val unresolvedCommunityCount: Int = 0, val assets: KnowledgeAssetCatalog = KnowledgeAssetCatalog(),
    val community: List<KnowledgeCommunityRecord> = emptyList(),
    val sourceIndex: Map<String,KnowledgeReference> = entries.flatMap { it.references }.associateBy { it.source.id })
internal data class KnowledgeContext(
    val make: String = "", val model: String = "", val year: Int? = null,
    val engine: String = "", val market: String = "", val module: String = "",
    val transmission: String = "", val other: Map<String, String> = emptyMap()
)
internal enum class KnowledgeApplicability { MATCH, UNKNOWN, ANALOGY, CONFLICT }
internal data class KnowledgeHit(val entry: KnowledgeEntry, val applicability: KnowledgeApplicability, val score: Int,
    val matchedDtcs: Set<String> = emptySet(), val conditionMet: Boolean = true,
    val qualification:KnowledgeQualification?=null)

/** Traceability, not a probability of a successful repair. A review claim
 * describes corpus metadata only; even signed documents are not vehicle proof. */
internal data class KnowledgeTraceability(
    val uniqueSources:Int,val sourcesWithLocator:Int,val sourcesWithReviewDeclared:Int,
    val recordVerification:String?,val vehicleVerified:Boolean=false
)
internal fun KnowledgeEntry.traceability():KnowledgeTraceability {
    val grouped=references.groupBy{it.source.id}
    return KnowledgeTraceability(grouped.size,
        grouped.values.count{refs->refs.any{it.locatorRecorded}},
        grouped.values.count{refs->refs.all{it.source.verification=="document_reviewed"}},
        recordVerification)
}
internal data class KnowledgeScopeOption(val status:KnowledgeApplicability,
    val missing:List<String>,val conflicting:List<String>)
internal data class KnowledgeQualification(val scopeOptions:List<KnowledgeScopeOption>,val scopeOptionCount:Int,
    val prerequisites:List<String>)
internal object KnowledgeIndex {
    private fun normalized(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), " ").trim()
    private fun words(s: String) = normalized(s).split(' ').filter { it.length >= 2 }.toSet()
    private fun compare(required: String, actual: String): KnowledgeApplicability {
        if (actual.isBlank()) return KnowledgeApplicability.UNKNOWN
        return if (normalized(required) == normalized(actual)) KnowledgeApplicability.MATCH else KnowledgeApplicability.CONFLICT
    }
    private fun engine(required: String, actual: String): KnowledgeApplicability {
        if (normalized(required) in setOf("all", "all engines")) return KnowledgeApplicability.MATCH
        if (actual.isBlank() || normalized(required) == "all documented") return KnowledgeApplicability.UNKNOWN
        if (normalized(required) == normalized(actual)) return KnowledgeApplicability.MATCH
        val known = setOf("LLT","LFX","LS3","L99","LSA","LS7","LTG","LGX","LT1","LT4")
        fun rpos(value: String) = value.uppercase(Locale.ROOT).split(Regex("[^A-Z0-9]+")).filter { it in known }.toSet()
        val requiredRpos = rpos(required); val actualRpos = rpos(actual)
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
        val region = normalized(actual); val wanted = normalized(required)
        if (region == "us canada" && wanted == "north america") return KnowledgeApplicability.MATCH
        if (region == "north america" && wanted == "us canada") return KnowledgeApplicability.UNKNOWN
        if (region in setOf("us canada","north america") && wanted in setOf("us","canada")) return KnowledgeApplicability.UNKNOWN
        if (region in setOf("us","canada") && wanted in setOf("us canada","north america")) return KnowledgeApplicability.MATCH
        return KnowledgeApplicability.CONFLICT
    }
    internal fun scopeApplicability(scope: Map<String,String>, context: KnowledgeContext): KnowledgeApplicability {
        val checks = mutableListOf<KnowledgeApplicability>()
        val from = scope["year_from"]?.toIntOrNull(); val to = scope["year_to"]?.toIntOrNull()
        if ("year_from" in scope || "year_to" in scope) checks += when {
            from == null || to == null || from > to || context.year == null -> KnowledgeApplicability.UNKNOWN
            context.year in from..to -> KnowledgeApplicability.MATCH
            else -> KnowledgeApplicability.CONFLICT
        }
        for ((key,value) in scope) checks += when(key) {
            "year_from","year_to" -> continue
            "make" -> compare(value,context.make)
            "model" -> compare(value,context.model)
            "engine" -> engine(value,context.engine)
            "market" -> market(value,context.market)
            "module" -> compare(value,context.module)
            "transmission" -> compare(value,context.transmission)
            "generation" -> {
                val gen = if (normalized(context.make) == "chevrolet" && normalized(context.model) == "camaro") {
                    when (context.year) { in 2010..2015 -> "5"; in 2016..2024 -> "6"; else -> null }
                } else null
                val allowed = value.split('/').map { it.trim() }
                when { gen == null || allowed.any { it !in setOf("5","6") } -> KnowledgeApplicability.UNKNOWN
                    gen in allowed -> KnowledgeApplicability.MATCH
                    else -> KnowledgeApplicability.CONFLICT }
            }
            // Restrictions that cannot be established from the connected profile stay unknown.
            "unverified_scope","restrictions","equipment","option_codes","build_until","symptom_bytes","protocol_status" -> KnowledgeApplicability.UNKNOWN
            else -> compare(value,context.other[key].orEmpty())
        }
        return when {
            KnowledgeApplicability.CONFLICT in checks -> KnowledgeApplicability.CONFLICT
            checks.isEmpty() || KnowledgeApplicability.UNKNOWN in checks -> KnowledgeApplicability.UNKNOWN
            else -> KnowledgeApplicability.MATCH
        }
    }
    fun applicability(entry: KnowledgeEntry, context: KnowledgeContext): KnowledgeApplicability {
        val matches = entry.variants.map { scopeApplicability(it,context) }
        return when { KnowledgeApplicability.MATCH in matches -> KnowledgeApplicability.MATCH
            KnowledgeApplicability.UNKNOWN in matches || matches.isEmpty() -> KnowledgeApplicability.UNKNOWN
            else -> KnowledgeApplicability.CONFLICT }
    }
    private fun qualification(hit:KnowledgeHit,context:KnowledgeContext):KnowledgeQualification {
        val options=hit.entry.variants.map{variant->
            val fields=linkedMapOf<String,KnowledgeApplicability>()
            if("year_from" in variant||"year_to" in variant)
                fields["model_year"]=scopeApplicability(variant.filterKeys{it=="year_from"||it=="year_to"},context)
            for((key,value) in variant){
                if(key=="year_from"||key=="year_to")continue
                fields[key]=scopeApplicability(mapOf(key to value),context)
            }
            KnowledgeScopeOption(scopeApplicability(variant,context),
                fields.filterValues{it==KnowledgeApplicability.UNKNOWN}.keys.sorted(),
                fields.filterValues{it==KnowledgeApplicability.CONFLICT}.keys.sorted())
        }
        val best=when{
            options.any{it.status==KnowledgeApplicability.MATCH}->KnowledgeApplicability.MATCH
            options.any{it.status==KnowledgeApplicability.UNKNOWN}->KnowledgeApplicability.UNKNOWN
            else->KnowledgeApplicability.CONFLICT
        }
        val relevant=options.filter{it.status==best}.distinct()
        val prerequisites=buildList{
            if(!hit.conditionMet)add("required_dtc_combination")
            if(hit.matchedDtcs.isNotEmpty()){
                val principal=dtcPattern.findAll(hit.entry.topic).map{it.value.uppercase(Locale.ROOT)}.toSet()+
                    hit.entry.requiredDtcs.map{it.uppercase(Locale.ROOT)}
                if(principal.isNotEmpty()&&hit.matchedDtcs.none{it in principal})add("primary_dtc_unconfirmed")
            }
        }
        return KnowledgeQualification(relevant.take(8),relevant.size,prerequisites)
    }
    private val dtcPattern=Regex("\\b[PBCU][0-3][0-9A-F]{3}\\b",RegexOption.IGNORE_CASE)
    /** Exact DTC tokens are mandatory when a code is supplied. No invented cause or repair. */
    fun search(corpus: KnowledgeCorpus, query: String, context: KnowledgeContext,
               dtcOnly: Boolean = false, includeUnknown: Boolean = false, limit: Int = 12,
               includeAnalogy: Boolean = false, observedInventory: Boolean = false,
               symptomRanking: String = "", onCandidates:((List<KnowledgeHit>)->Unit)?=null): List<KnowledgeHit> {
        val q = query.trim().take(256); val tokens = words(q)
        if (tokens.isEmpty()) return emptyList()
        val codes = dtcPattern.findAll(q).map { it.value.uppercase(Locale.ROOT) }.toSet()
        if (dtcOnly && codes.isEmpty()) return emptyList()
        // Symptoms can rank documented matches, but cannot add DTCs or satisfy
        // a documented combination of codes from free text.
        val symptomTokens=words(dtcPattern.replace(symptomRanking.take(256)," "))
        val candidates=corpus.entries.mapNotNull { entry ->
            val keyText = entry.keywords.joinToString(" ") + " " + entry.topic
            val text = keyText + " " + entry.summary.fr + " " + entry.summary.en
            val entryCodes = dtcPattern.findAll(keyText).map { it.value.uppercase(Locale.ROOT) }.toSet() +
                entry.requiredDtcs.map { it.uppercase(Locale.ROOT) }
            val matchedCodes = codes.intersect(entryCodes)
            if (codes.isNotEmpty() && (matchedCodes.isEmpty() || !observedInventory && !entryCodes.containsAll(codes))) return@mapNotNull null
            val primaryCodes=dtcPattern.findAll(entry.topic).map { it.value.uppercase(Locale.ROOT) }.toSet()
            val principalCodes=primaryCodes + entry.requiredDtcs.map { it.uppercase(Locale.ROOT) }
            val relatedOnly=codes.isNotEmpty() && principalCodes.isNotEmpty() && matchedCodes.none { it in principalCodes }
            val score = tokens.intersect(words(keyText)).size * 4 + tokens.intersect(words(text)).size + matchedCodes.size * 5 + symptomTokens.intersect(words(text)).size
            if (score == 0) return@mapNotNull null
            val requiredCodes = entry.requiredDtcs.map { it.uppercase(Locale.ROOT) }.toSet()
            val fullCondition = requiredCodes.isEmpty() || codes.intersect(requiredCodes).size >= entry.minimumMatchingDtcs
            val scope = applicability(entry,context)
            val applies = if (scope == KnowledgeApplicability.MATCH && (!fullCondition || relatedOnly)) KnowledgeApplicability.UNKNOWN else scope
            if (applies == KnowledgeApplicability.MATCH || (applies == KnowledgeApplicability.UNKNOWN && includeUnknown)) return@mapNotNull KnowledgeHit(entry,applies,score,matchedCodes,fullCondition)
            // Only generic powertrain DTCs or exact same explicitly named engine +
            // a meaningful symptom match. Never transfer manufacturer-specific codes,
            // safety critical procedures, firmware IDs, pinouts or flash operations.
            if (!includeAnalogy || entry.safetyCritical || !fullCondition || relatedOnly || codes.any { !it.matches(Regex("P0[0-9A-F]{3}")) }) return@mapNotNull null
            if (!entry.topic.startsWith("dtc:",ignoreCase=true) && entry.requiredDtcs.isEmpty()) return@mapNotNull null
            val sameEngine=entry.variants.any { v -> v["engine"]?.let { normalized(it) !in setOf("all","all engines","all documented") && engine(it,context.engine)==KnowledgeApplicability.MATCH } == true && v["make"]?.let { compare(it,context.make)==KnowledgeApplicability.MATCH } == true }
            val sameModule=entry.variants.any { v -> v["module"]?.let { compare(it,context.module)==KnowledgeApplicability.MATCH }==true }
            if (codes.isEmpty() && (!sameEngine || tokens.intersect(words(text)).size<2)) return@mapNotNull null
            KnowledgeHit(entry,KnowledgeApplicability.ANALOGY,score+(if(sameEngine) 8 else 0)+(if(sameModule) 4 else 0),matchedCodes,fullCondition)
        }
        // Exact or uncertain documented matches first. For multi-code scans,
        // a documented match for one code must not hide an analogy for a
        // different code that has no exact match.
        val exact=candidates.filter{it.applicability==KnowledgeApplicability.MATCH}
        val exactCodes=exact.flatMap{it.matchedDtcs}.toSet()
        val selected=candidates.filter{hit->
            hit.applicability!=KnowledgeApplicability.ANALOGY||
                if(codes.isEmpty())exact.isEmpty() else hit.matchedDtcs.any{it !in exactCodes}
        }
        onCandidates?.invoke(selected)
        return selected.sortedWith(compareBy<KnowledgeHit> { it.applicability.ordinal }.thenByDescending { it.score }.thenBy { it.entry.id })
            .take(limit.coerceIn(1,30)).map{it.copy(qualification=qualification(it,context))}
    }
    /** A scan may contain unrelated DTCs. Match each documented record against
     * the inventory, preserving multi-code prerequisites and scope per hit. */
    fun diagnose(corpus: KnowledgeCorpus, observedCodes: Set<String>, context: KnowledgeContext,
        symptoms: String = "",onCandidates:((List<KnowledgeHit>)->Unit)?=null): List<KnowledgeHit> {
        require(observedCodes.size in 1..32 && observedCodes.all { dtcPattern.matches(it) })
        return search(corpus,observedCodes.sorted().joinToString(" "),context,dtcOnly=true,
            includeUnknown=true,includeAnalogy=true,limit=30,observedInventory=true,symptomRanking=symptoms,onCandidates=onCandidates)
    }
}
