package com.camarodiag.gen5.knowledge

import com.camarodiag.gen5.domain.model.DtcVehicleExplanation
import com.camarodiag.gen5.domain.model.GmDtcMonitorEvidence
import com.camarodiag.gen5.domain.model.VehicleProfile
import org.json.JSONObject
import java.util.Locale

internal data class KnowledgeDtcDetail(
    val causesFr: List<String>, val causesEn: List<String>,
    val severity: KnowledgeText, val applicability: KnowledgeText?
)

internal data class KnowledgeDtcMonitor(
    val componentFr: String, val componentEn: String,
    val strategyFr: String, val strategyEn: String,
    val malfunctionCriteriaFr: String, val malfunctionCriteriaEn: String,
    val enableConditionsFr: String, val enableConditionsEn: String,
    val failureCriteriaFr: String, val failureCriteriaEn: String,
    val milClassification: String, val sourcePage: Int, val sourceLabel: String
) {
    companion object {
        fun from(m: GmDtcMonitorEvidence, label: String) = KnowledgeDtcMonitor(
            m.componentFr, m.componentEn, m.strategyFr, m.strategyEn,
            m.malfunctionCriteriaFr, m.malfunctionCriteriaEn, m.enableConditionsFr,
            m.enableConditionsEn, m.failureCriteriaFr, m.failureCriteriaEn,
            m.milClassification, m.sourcePage, label
        )
    }
}

/** Structured, versioned fields for a documentary DTC record. */
internal object KnowledgeDtcFields {
    private fun text(o: JSONObject, key: String, max: Int = 4096): String =
        (o.get(key) as? String)?.also { require(it.isNotBlank() && it.length <= max) }
            ?: error("Invalid DTC field")
    private fun bilingual(o: JSONObject, key: String): KnowledgeText =
        o.getJSONObject(key).let { KnowledgeText(text(it, "fr"), text(it, "en")) }
    private fun list(o: JSONObject, key: String): List<String> {
        val a = o.getJSONArray(key)
        require(a.length() in 1..64)
        return (0 until a.length()).map {
            (a.get(it) as? String)?.also { s -> require(s.isNotBlank() && s.length <= 512) }
                ?: error("Invalid DTC list")
        }
    }
    fun detail(o: JSONObject): KnowledgeDtcDetail {
        require(text(o, "schema") == "dtc-detail-v1")
        val applicability = if (o.has("applicability")) bilingual(o, "applicability") else null
        return KnowledgeDtcDetail(list(o, "causes_fr"), list(o, "causes_en"),
            bilingual(o, "severity"), applicability)
    }
    fun monitor(o: JSONObject): KnowledgeDtcMonitor {
        require(text(o, "schema") == "dtc-monitor-v1")
        fun t(key: String) = text(o, key)
        val page = o.get("source_page")
        require((page is Int || page is Long) && (page as Number).toLong() in 1..100000)
        return KnowledgeDtcMonitor(t("component_fr"), t("component_en"),
            t("strategy_fr"), t("strategy_en"), t("malfunction_fr"), t("malfunction_en"),
            t("enable_fr"), t("enable_en"), t("failure_fr"), t("failure_en"),
            t("mil"), (page as Number).toInt(), text(o, "source_label", 256))
    }
}

/** Exact record IDs and explicit scope prevent cross-engine or cross-year matches. */
internal object DtcCorpusDetails {
    fun id(vehicle: VehicleProfile, code: String, kind: String): String? {
        val normalized = KnowledgeLegacyDtc.normalize(code) ?: return null
        if (kind !in setOf("explanation", "monitor")) return null
        return "dtc-detail.v1.${vehicle.engine.rpo.lowercase(Locale.ROOT)}.${vehicle.modelYear}." +
            "${normalized.lowercase(Locale.ROOT)}.$kind"
    }

    private fun entry(corpus: KnowledgeCorpus?, vehicle: VehicleProfile, module: String,
        code: String, kind: String): KnowledgeEntry? {
        if (!module.equals("ECM", true) || vehicle.modelYear !in vehicle.engine.years) return null
        val normalized = KnowledgeLegacyDtc.normalize(code) ?: return null
        val expected = id(vehicle, normalized, kind) ?: return null
        return corpus?.entries?.singleOrNull { row ->
            val scope = row.scope
            row.id == expected && row.topic == "dtc:$normalized" &&
                row.recordVerification == "bundled_catalog" &&
                row.references.any { it.source.id == "camarodiag-dtc-catalog-v1" && it.locatorRecorded } &&
                scope["make"].equals("Chevrolet", true) && scope["model"].equals("Camaro", true) &&
                scope["engine"].equals(vehicle.engine.rpo, true) && scope["module"].equals("ECM", true) &&
                scope["year_from"] == vehicle.modelYear.toString() &&
                scope["year_to"] == vehicle.modelYear.toString() &&
                KnowledgeIndex.applicability(row, knowledgeContext(vehicle, module)) == KnowledgeApplicability.MATCH
        }
    }

    fun explanation(corpus: KnowledgeCorpus?, vehicle: VehicleProfile, module: String, code: String): DtcVehicleExplanation? {
        val row = entry(corpus, vehicle, module, code, "explanation") ?: return null
        val d = row.dtcDetail ?: return null
        return DtcVehicleExplanation(row.summary.fr, row.summary.en, d.causesFr, d.causesEn,
            row.documentedChecks?.fr ?: return null, row.documentedChecks.en,
            d.severity.fr, d.severity.en, d.applicability?.fr, d.applicability?.en)
    }

    fun monitor(corpus: KnowledgeCorpus?, vehicle: VehicleProfile, module: String, code: String): KnowledgeDtcMonitor? =
        entry(corpus, vehicle, module, code, "monitor")?.dtcMonitor
}
