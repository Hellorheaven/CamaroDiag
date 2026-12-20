package com.camarodiag.gen5.knowledge

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

internal object KnowledgeParser {
    const val MAX_BYTES = 32 * 1024 * 1024
    private val idPattern = Regex("[a-z0-9][a-z0-9.-]{0,159}")
    private val legacyId = Regex("[A-Za-z0-9][A-Za-z0-9 ._-]{0,159}")
    private fun JSONObject.text(key: String, max: Int = 4096): String =
        (get(key) as? String)?.also { require(it.isNotBlank() && it.length <= max) }
            ?: error("Invalid text")
    private fun JSONObject.id(legacy: Boolean = false) = text("id",160).also {
        require((if (legacy) legacyId else idPattern).matches(it))
    }
    private fun JSONArray.objects(max: Int): List<JSONObject> {
        require(length() in 1..max)
        return (0 until length()).map { getJSONObject(it) }
    }
    private fun JSONObject.bilingual(key: String): KnowledgeText =
        getJSONObject(key).let { KnowledgeText(it.text("fr"),it.text("en")) }
    private fun JSONObject.strictInt(key: String): Int {
        val n = get(key)
        require(n is Int || n is Long)
        return (n as Number).toLong().also { require(it in 1..Int.MAX_VALUE.toLong()) }.toInt()
    }
    private fun JSONObject.strings(key: String, max: Int = 64): List<String> {
        if (!has(key)) return emptyList()
        val arr = getJSONArray(key)
        require(arr.length() <= max)
        return (0 until arr.length()).map { (arr.get(it) as? String)?.also { v ->
            require(v.isNotBlank() && v.length <= 512)
        } ?: error("Invalid list") }
    }
    private fun source(s: JSONObject): KnowledgeSource {
        val url = s.text("url",2048)
        val parsed = URI(url)
        require(parsed.scheme == "https" && !parsed.host.isNullOrBlank() && parsed.userInfo == null)
        // Missing publisher/title are not fabricated; preserve the historical source identifier.
        val legacy = !s.has("publisher") && !s.has("title")
        val id = s.id(legacy)
        val verification=if(s.has("verification")&&!s.isNull("verification"))s.text("verification",160)else null
        return if (legacy) KnowledgeSource(id,parsed.host,id,url,verification) else
            KnowledgeSource(id,s.text("publisher",256),s.text("title",512),url,verification)
    }
    private fun legacyEntry(e: JSONObject, byId: Map<String, KnowledgeSource>, rawSources: Map<String, JSONObject>): KnowledgeEntry {
        require(e.get("execution_authorized") == false)
        if (e.has("vehicle_verified")) require(e.get("vehicle_verified") == false)
        if (e.has("evidence_status")) require(e.text("evidence_status") == "documented_reference")
        val scope = linkedMapOf<String,String>()
        for (k in listOf("make","model","engine","market","module","transmission","body_scope","equipment","build_until","applicability","protocol_status"))
            if (e.has(k)) scope[k] = e.text(k,512)
        require(scope.containsKey("make") && scope.containsKey("model"))
        val bounds = mutableListOf<Pair<Int,Int>>()
        for ((lo,hi) in listOf("year_from" to "year_to","year_min" to "year_max")) {
            if (e.has(lo) || e.has(hi)) bounds += e.strictInt(lo) to e.strictInt(hi)
        }
        if (e.has("year")) {
            val year = e.strictInt("year")
            require(year in 1886..2100)
            if (bounds.isEmpty()) bounds += year to year
            else require(bounds.all { year in it.first..it.second })
        }
        require(bounds.isNotEmpty() && bounds.all { it.first in 1886..2100 && it.second in it.first..2100 })
        val from = bounds.maxOf { it.first }; val to = bounds.minOf { it.second }
        require(from <= to)
        scope["year_from"] = from.toString(); scope["year_to"] = to.toString()
        val rpos = e.strings("engine_rpo_any")
        if (rpos.isNotEmpty()) scope["engine"] = rpos.joinToString(" / ")
        // The current context cannot establish these conditions. Keep them visible and
        // UNKNOWN (manual search only) rather than silently broadening applicability.
        for (k in listOf("rpo","applications","applicable_makes","symptom_bytes")) if (e.has(k)) {
            val v = e.get(k).toString(); require(v.isNotBlank() && v.length <= 16384)
            scope[k] = v
        }
        // Generation is derivable from Camaro model year; retain the explicit qualifier.
        if (e.has("generation")) {
            val v = e.get("generation").toString(); require(v.length in 1..32)
            scope["generation"] = v
        }
        val topic = e.text("topic",160)
        val text = e.text("text")
        val ids = e.strings("source_ids",32)
        require(ids.isNotEmpty() && ids.distinct().size == ids.size)
        val refs = ids.map { id ->
            val s = rawSources[id] ?: error("Unknown source")
            val locator = if (s.has("locator")) s.text("locator",512) else "—"
            val verification = if (s.has("verification")) s.text("verification",160) else "not_recorded"
            KnowledgeReference(byId.getValue(id),"$locator [$verification]",locatorRecorded=locator!="—"&&locator.isNotBlank())
        }
        val dtcs = e.strings("dtcs")
        val related = e.strings("related_dtc")
        val min = if (e.has("minimum_matching_dtcs")) e.strictInt("minimum_matching_dtcs") else 1
        require(min == 1 || (dtcs.distinct().size >= min && dtcs.all { Regex("[PBCU][0-3][0-9A-F]{3}",RegexOption.IGNORE_CASE).matches(it) }))
        val verification = if (e.has("verification")&&!e.isNull("verification")) e.text("verification",160) else if(e.has("evidence_status"))e.text("evidence_status",160)else "not_recorded"
        val details = listOf("values","bulletin","safety_critical").filter { e.has(it) }.joinToString(" · ") { k ->
            val value=e.get(k).toString(); require(value.length <= 16384); "$k: $value"
        }
        val limit = KnowledgeText(
            "Référence documentaire non vérifiée sur véhicule. Texte original ; niveau de vérification : $verification. Vérifier les restrictions avant toute intervention. $details",
            "Documentary reference, not vehicle-verified. Original-language text; verification: $verification. Check restrictions before any intervention. $details")
        val standardized = e.optJSONObject("diagnostic_v2")
        val variants = if (standardized == null) listOf(scope) else standardizedVariants(standardized,e,scope)
        return KnowledgeEntry(e.id(true),topic,scope,(dtcs+related+listOf(topic)).distinct(),
            KnowledgeText(text,text),limit,refs,minimumMatchingDtcs=min,requiredDtcs=dtcs.toSet(),
            variants=variants,safetyCritical=e.optBoolean("safety_critical",false),recordVerification=verification.takeUnless{it=="not_recorded"})
    }
    // Keep every original restriction; structured variants are OR alternatives,
    // never flatten different year ranges or engines into a wider scope.
    private fun standardizedVariants(v: JSONObject, original: JSONObject, legacy: Map<String,String>): List<Map<String,String>> {
        require(v.text("schema") == "camarodiag-diagnostic-record-v2" && v.text("record_id",160) == original.text("id",160))
        require(v.getJSONObject("evidence").get("execution_authorized") == false)
        val app = v.getJSONObject("applicability")
        val rows=app.getJSONArray("variants").objects(128)
        val hasAlternatives=original.has("applications")
        if (hasAlternatives) require(rows.size==original.getJSONArray("applications").length())
        else require(rows.size==1)
        return rows.map { row ->
            val values=linkedMapOf<String,String>()
            fun copyText(from: JSONObject,key: String,target: String=key) {
                if (from.has(key) && !from.isNull(key)) values[target]=from.text(key,512)
            }
            for (key in listOf("make","model","market","generation","vehicle_category","body_descriptor","build_until")) copyText(row,key)
            val years=row.getJSONObject("model_year")
            if (!years.isNull("from") || !years.isNull("to")) {
                val lo=years.strictInt("from"); val hi=years.strictInt("to")
                require(lo in 1886..2100 && hi in lo..2100)
                values["year_from"]=lo.toString(); values["year_to"]=hi.toString()
            }
            val power=row.getJSONObject("powertrain")
            copyText(power,"engine_descriptor","engine"); copyText(power,"transmission_descriptor","transmission")
            val engineCodes=power.strings("engine_codes")
            if (engineCodes.isNotEmpty()) values["engine"]=engineCodes.joinToString(" / ")
            for (k in listOf("propulsion","fuel_system","injection_type","aspiration","transmission_type","conversion_status")) copyText(power,k)
            val fuels=power.strings("fuels"); if (fuels.isNotEmpty()) values["fuels"]=fuels.joinToString(" / ")
            // No connected-profile evidence for these qualifiers. Preserve them
            // even when a boolean is false or the numeric limit is zero.
            for (k in listOf("flex_fuel","displacement_cm3","cylinders","ethanol_max_percent")) {
                if (power.has(k) && !power.isNull(k)) {
                    val raw=power.get(k)
                    require(if (k == "flex_fuel") raw is Boolean else raw is Number)
                    values[k]=raw.toString()
                    values["unverified_scope"]="true"
                }
            }
            val transmissionCodes=power.strings("transmission_codes")
            if (transmissionCodes.isNotEmpty()) {
                values["transmission_codes"]=transmissionCodes.joinToString(" / ")
                values["unverified_scope"]="true"
            }
            for(k in listOf("equipment","option_codes","restrictions")) {
                val parts=row.strings(k); if(parts.isNotEmpty()) values[k]=parts.joinToString(" · ")
            }
            if (row.text("scope_status")!="documented_scope" || app.getBoolean("requires_individual_verification") ||
                !values.containsKey("make") || !values.containsKey("model") || !values.containsKey("year_from")) values["unverified_scope"]="true"
            // Legacy conditions remain visible and conservative, except variant-specific fields.
            for ((k,value) in legacy) {
                if (k in setOf("applications","make","model","year_from","year_to","engine","market","generation","transmission")) {
                    if (!hasAlternatives && k != "applications" && !values.containsKey(k)) values[k]=value
                } else if (!values.containsKey(k)) values[k]=value
            }
            // A projection never establishes a confirmed match on its own if it
            // changes a single documented legacy vehicle constraint.
            if (!hasAlternatives && listOf("make","model","year_from","year_to","engine","market","transmission").any { k -> legacy[k]!=null && values[k]!=legacy[k] })
                values["unverified_scope"]="true"
            values
        }
    }
    fun parse(bytes: ByteArray): KnowledgeCorpus {
        require(bytes.size in 1..MAX_BYTES)
        val decoded = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
        val root = JSONObject(decoded)
        require(root.text("schema") == "camarodiag-knowledge-seed-v1")
        val revision = root.strictInt("revision")
        val rawSources = root.getJSONArray("sources").objects(5000)
        val sources = rawSources.map(::source)
        val byId = sources.associateBy { it.id }
        require(byId.size == sources.size)
        val sourceRows = rawSources.associateBy { it.text("id",160) }
        val entries = root.getJSONArray("entries").objects(10000).map { e ->
            if (e.has("text") || e.has("source_ids")) {
                require(!e.has("scope") && !e.has("summary") && !e.has("references"))
                return@map legacyEntry(e,byId,sourceRows)
            }
            require(e.text("evidence_status") == "documented_reference")
            require(e.get("vehicle_verified") == false && e.get("execution_authorized") == false)
            val scope = e.getJSONObject("scope")
            val scopeKeys = scope.keys().asSequence().toList()
            require(scopeKeys.size in 1..24)
            val values = scopeKeys.associateWith { key ->
                require(key.matches(Regex("[a-z_][a-z0-9_]{0,63}")))
                if (key == "year_from" || key == "year_to")
                    scope.strictInt(key).also { require(it in 1886..2100) }.toString()
                else scope.text(key,256)
            }
            if ("year_from" in values || "year_to" in values) {
                val from = values["year_from"]?.toIntOrNull() ?: error("Missing year_from")
                val to = values["year_to"]?.toIntOrNull() ?: error("Missing year_to")
                require(from <= to)
            }
            val words = e.strings("keywords")
            require(words.isNotEmpty())
            val refs = e.getJSONArray("references").objects(32).map { r ->
                KnowledgeReference(byId[r.text("source_id",160)] ?: error("Unknown source"),r.text("locator",512))
            }
            if(e.has("safety_critical"))require(e.get("safety_critical") is Boolean)
            val documentedChecks=if(e.has("documented_checks")){
                val checks=e.getJSONObject("documented_checks")
                require(checks.keys().asSequence().toSet()==setOf("fr","en"))
                KnowledgeDocumentedChecks(checks.strings("fr"),checks.strings("en"))
            }else null
            KnowledgeEntry(e.id(), e.text("topic",160), values, words, e.bilingual("summary"),e.bilingual("limitations"),refs,
                safetyCritical=e.optBoolean("safety_critical",false),
                recordVerification=if(e.has("verification")&&!e.isNull("verification"))e.text("verification",160)else e.text("evidence_status",160),
                documentedChecks=documentedChecks,
                dtcDetail=if(e.has("dtc_detail"))KnowledgeDtcFields.detail(e.getJSONObject("dtc_detail")) else null,
                dtcMonitor=if(e.has("dtc_monitor"))KnowledgeDtcFields.monitor(e.getJSONObject("dtc_monitor")) else null)
        }
        require(entries.map { it.id }.toSet().size == entries.size)
        // Community findings remain unresolved; only independently linked scope
        // and source metadata may be retrieved by the local assistant.
        val community=KnowledgeCommunity.parse(root,byId,entries)
        val sourceIndex=byId.mapValues { (id,source)->
            val row=sourceRows.getValue(id)
            KnowledgeReference(source,if(row.has("locator"))row.text("locator",512) else "—")
        }
        return KnowledgeCorpus(revision,entries,community.count{!it.definitionsResolved},KnowledgeAssetParser.parse(root,byId.keys),community,sourceIndex)
    }
}
