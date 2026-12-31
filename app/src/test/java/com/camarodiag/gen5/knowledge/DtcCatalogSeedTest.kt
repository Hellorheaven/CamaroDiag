package com.camarodiag.gen5.knowledge

import com.camarodiag.gen5.domain.model.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.security.SecureRandom
import java.util.Base64
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Trusted, opt-in migration utility. The normal test run writes no files.
 * Export requires an explicit new path outside the checkout and the existing
 * KNOWLEDGE_QUEUE_KEY. Only an authenticated encrypted seed is written.
 */
internal object DtcCatalogSeed {
    private const val sourceId = "camarodiag-dtc-catalog-v1"
    private const val sourceUrl = "https://github.com/Hellorheaven/CamaroDiag/blob/main/core/src/main/java/com/camarodiag/gen5/domain/model/"

    private fun bi(fr: String, en: String) = JSONObject().put("fr", fr).put("en", en)
    private fun source() = JSONObject().put("id", sourceId).put("publisher", "CamaroDiag")
        .put("title", "CamaroDiag bundled DTC catalog")
        .put("url", sourceUrl.removeSuffix("/") + "/CamaroDtcCatalog.kt")
        .put("verification", "bundled_catalog")

    fun rows(vehicle: VehicleProfile, code: String): List<JSONObject> {
        fun row(kind: String, summary: JSONObject, locator: String): JSONObject {
            val scope = JSONObject().put("make", "Chevrolet").put("model", "Camaro")
                .put("year_from", vehicle.modelYear).put("year_to", vehicle.modelYear)
                .put("engine", vehicle.engine.rpo).put("module", "ECM")
            return JSONObject().put("id", DtcCorpusDetails.id(vehicle, code, kind))
                .put("topic", "dtc:$code").put("scope", scope).put("keywords", JSONArray(listOf(code)))
                .put("summary", summary)
                .put("limitations", bi("Pistes documentaires à confirmer par les mesures.",
                    "Documentary guidance requiring measurement confirmation."))
                .put("references", JSONArray().put(JSONObject().put("source_id", sourceId).put("locator", locator)))
                .put("evidence_status", "documented_reference").put("verification", "bundled_catalog")
                .put("vehicle_verified", false).put("execution_authorized", false)
        }
        val result = mutableListOf<JSONObject>()
        CamaroDtcCatalog.find(code, vehicle)?.let { d ->
            val detail = JSONObject().put("schema", "dtc-detail-v1")
                .put("causes_fr", JSONArray(d.causesFr)).put("causes_en", JSONArray(d.causesEn))
                .put("severity", bi(d.severityFr, d.severityEn))
            if (!d.applicabilityFr.isNullOrBlank() && !d.applicabilityEn.isNullOrBlank())
                detail.put("applicability", bi(d.applicabilityFr!!, d.applicabilityEn!!))
            result += row("explanation", bi(d.meaningFr, d.meaningEn), "CamaroDtcCatalog.kt $code")
                .put("dtc_detail", detail)
                .put("documented_checks", JSONObject().put("fr", JSONArray(d.checksFr)).put("en", JSONArray(d.checksEn)))
        }
        GmEngineMonitorCatalog.find(code, vehicle)?.let { m ->
            val label = GmEngineMonitorCatalog.sourceLabel(vehicle) ?: "GM"
            val monitor = JSONObject().put("schema", "dtc-monitor-v1")
                .put("component_fr", m.componentFr).put("component_en", m.componentEn)
                .put("strategy_fr", m.strategyFr).put("strategy_en", m.strategyEn)
                .put("malfunction_fr", m.malfunctionCriteriaFr).put("malfunction_en", m.malfunctionCriteriaEn)
                .put("enable_fr", m.enableConditionsFr).put("enable_en", m.enableConditionsEn)
                .put("failure_fr", m.failureCriteriaFr).put("failure_en", m.failureCriteriaEn)
                .put("mil", m.milClassification).put("source_page", m.sourcePage).put("source_label", label)
            result += row("monitor", bi(m.componentFr, m.componentEn), "$label, p. ${m.sourcePage}, $code")
                .put("dtc_monitor", monitor)
        }
        return result
    }

    fun seed(rows: List<JSONObject>) = JSONObject().put("schema", "camarodiag-knowledge-seed-v1")
        .put("revision", 1).put("sources", JSONArray().put(source())).put("entries", JSONArray(rows))

    private fun seal(plain: ByteArray, master: ByteArray): ByteArray {
        require(master.size == 32)
        fun hmac(key: ByteArray, data: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(key, "HmacSHA256")); doFinal(data)
        }
        val prk = hmac(ByteArray(32), master)
        val key = try { hmac(prk, "camarodiag-dtc-catalog-export-v1\u0001".toByteArray(Charsets.UTF_8)) }
            finally { prk.fill(0) }
        val header = "CDDT1".toByteArray(Charsets.US_ASCII)
        val nonce = ByteArray(12).also { SecureRandom().nextBytes(it) }
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
            cipher.updateAAD(header)
            return header + nonce + cipher.doFinal(plain)
        } finally { key.fill(0) }
    }

    fun allRows(): List<JSONObject> {
        val candidates = sequence {
            for (family in "PBCU") for (prefix in 0..3) for (suffix in 0..4095)
                yield(String.format(Locale.ROOT, "%c%04X", family, (prefix shl 12) or suffix))
        }.toList()
        val rows = mutableListOf<JSONObject>()
        for (engine in CamaroEngine.entries) for (year in engine.years) {
            val vehicle = VehicleProfile(modelYear = year, engine = engine)
            for (code in candidates) {
                rows.addAll(DtcCatalogSeed.rows(vehicle, code))
                require(rows.size <= 10000) { "Catalog exceeds the corpus record limit" }
            }
        }
        require(rows.isNotEmpty())
        require(rows.map { it.getString("id") }.distinct().size == rows.size)
        return rows
    }

    /** Validate the serialized seed through the same parser and lookup used by
     * the application before creating an encrypted export. */
    fun validate(plain: ByteArray) {
        val corpus = KnowledgeParser.parse(plain)
        require(corpus.entries.isNotEmpty())
        for (row in corpus.entries) {
            val parts = row.id.split('.')
            require(parts.size == 6 && parts[0] == "dtc-detail" && parts[1] == "v1")
            val engine = CamaroEngine.entries.single { it.rpo.equals(parts[2], ignoreCase = true) }
            val vehicle = VehicleProfile(modelYear = parts[3].toInt(), engine = engine)
            val code = parts[4].uppercase(Locale.ROOT)
            val single = corpus.copy(entries = listOf(row))
            when (parts[5]) {
                "explanation" -> require(DtcCorpusDetails.explanation(single, vehicle, "ECM", code) ==
                    requireNotNull(CamaroDtcCatalog.find(code, vehicle)))
                "monitor" -> {
                    val original = requireNotNull(GmEngineMonitorCatalog.find(code, vehicle))
                    val label = GmEngineMonitorCatalog.sourceLabel(vehicle) ?: "GM"
                    require(DtcCorpusDetails.monitor(single, vehicle, "ECM", code) ==
                        KnowledgeDtcMonitor.from(original, label))
                }
                else -> error("Unknown DTC record kind")
            }
        }
    }

    fun exportIfRequested() {
        val target = System.getenv("CAMARODIAG_DTC_EXPORT") ?: return
        val path = Path.of(target)
        require(path.isAbsolute && !Files.exists(path))
        val parent = path.parent.toRealPath()
        val cwd = Path.of("").toRealPath()
        val root = if (cwd.fileName.toString() == "app") cwd.parent else cwd
        require(!parent.startsWith(root))
        val encoded = System.getenv("KNOWLEDGE_QUEUE_KEY") ?: error("Missing export key")
        val master = Base64.getDecoder().decode(encoded)
        require(master.size == 32 && Base64.getEncoder().encodeToString(master) == encoded)
        try {
            val plain = seed(allRows()).toString().toByteArray(Charsets.UTF_8)
            try {
                require(plain.size <= KnowledgeParser.MAX_BYTES)
                validate(plain)
                val sealed = seal(plain, master)
                try { Files.write(path, sealed, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE) }
                finally { sealed.fill(0) }
            } finally { plain.fill(0) }
        } finally { master.fill(0) }
    }
}

class DtcCatalogSeedTest {
    @Test fun exportedRecordsRoundTripWithExactScope() {
        val vehicle = VehicleProfile(modelYear = 2012, engine = CamaroEngine.LFX)
        val rows = DtcCatalogSeed.rows(vehicle, "P0010")
        assertTrue(rows.isNotEmpty())
        val corpus = KnowledgeParser.parse(DtcCatalogSeed.seed(rows).toString().toByteArray())
        val expected = CamaroDtcCatalog.find("P0010", vehicle)!!
        assertEquals(expected.causesFr, DtcCorpusDetails.explanation(corpus, vehicle, "ECM", "P0010")!!.causesFr)
        assertNull(DtcCorpusDetails.explanation(corpus, vehicle.copy(modelYear = 2013), "ECM", "P0010"))
        assertNull(DtcCorpusDetails.explanation(corpus, vehicle, "TCM", "P0010"))
        assertNull(DtcCorpusDetails.explanation(corpus, vehicle, "ECM", "P0011"))
    }

    @Test fun completeCatalogRoundTripsThroughProductionParser() {
        val plain = DtcCatalogSeed.seed(DtcCatalogSeed.allRows()).toString().toByteArray(Charsets.UTF_8)
        try { DtcCatalogSeed.validate(plain) } finally { plain.fill(0) }
    }

    @Test fun optionalEncryptedExport() = DtcCatalogSeed.exportIfRequested()
}
