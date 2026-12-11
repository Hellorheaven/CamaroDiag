package com.camarodiag.gen5.knowledge

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

internal object KnowledgeParser {
    const val MAX_BYTES = 8 * 1024 * 1024
    private val idPattern = Regex("[a-z0-9][a-z0-9.-]{0,159}")
    private fun JSONObject.text(key: String, max: Int = 4096): String =
        (get(key) as? String)?.also { require(it.isNotBlank() && it.length <= max) }
            ?: error("Invalid text")
    private fun JSONObject.id() = text("id",160).also { require(idPattern.matches(it)) }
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
    fun parse(bytes: ByteArray): KnowledgeCorpus {
        require(bytes.size in 1..MAX_BYTES)
        val decoded = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
        val root = JSONObject(decoded)
        require(root.text("schema") == "camarodiag-knowledge-seed-v1")
        val revision = root.strictInt("revision")
        val sources = root.getJSONArray("sources").objects(5000).map { s ->
            val url = s.text("url",2048)
            val parsed = URI(url)
            require(parsed.scheme == "https" && !parsed.host.isNullOrBlank() && parsed.userInfo == null)
            KnowledgeSource(s.id(),s.text("publisher",256),s.text("title",512),url)
        }
        val byId = sources.associateBy { it.id }
        require(byId.size == sources.size)
        val entries = root.getJSONArray("entries").objects(10000).map { e ->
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
            val keywords = e.getJSONArray("keywords")
            require(keywords.length() in 1..64)
            val words = (0 until keywords.length()).map {
                (keywords.get(it) as? String)?.also { word -> require(word.isNotBlank() && word.length <= 160) }
                    ?: error("Invalid keyword")
            }
            val refs = e.getJSONArray("references").objects(32).map { r ->
                KnowledgeReference(byId[r.text("source_id",160)] ?: error("Unknown source"),r.text("locator",512))
            }
            KnowledgeEntry(e.id(), e.text("topic",160), values, words, e.bilingual("summary"),e.bilingual("limitations"),refs)
        }
        require(entries.map { it.id }.toSet().size == entries.size)
        return KnowledgeCorpus(revision,entries)
    }
}
