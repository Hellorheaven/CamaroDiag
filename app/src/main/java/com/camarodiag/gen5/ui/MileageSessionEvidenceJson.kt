package com.camarodiag.gen5.ui

import com.camarodiag.gen5.domain.model.MileageAuditReport
import com.camarodiag.gen5.mileageaudit.MileageAuditEngine
import org.json.JSONArray
import org.json.JSONObject

/** Local diagnostic-session export: preserve source observations, not just
 * the localized summary. Raw/unverified values are not usable mileage. */
internal object MileageSessionEvidenceJson {
    fun encode(selectedVin: String, report: MileageAuditReport): JSONObject {
        val status = MileageAuditEngine.standardVinStatus(selectedVin, report.vin)
        return JSONObject()
            .put("schema", "camarodiag-mileage-session-evidence-v1")
            .put("observedAtMs", report.timestamp)
            .put("observedVin", report.vin.ifBlank { null } ?: JSONObject.NULL)
            .put("vinStatus", status.name)
            .put("sources", JSONArray().apply {
                for (row in report.readings) put(JSONObject()
                    .put("moduleId", row.moduleId)
                    .put("sourceEn", row.moduleNameEn)
                    .put("sourceFr", row.moduleNameFr)
                    .put("observation", row.didInfo)
                    .put("rawKm", row.kmValue?.takeIf { it.isFinite() } ?: JSONObject.NULL)
                    .put("usableKm", row.usableKmValue?.takeIf {
                        status == MileageAuditEngine.StandardVinStatus.MATCHED
                    } ?: JSONObject.NULL)
                    // Keep original evidence confidence distinct from confidence
                    // usable for the selected vehicle.
                    .put("confidence", row.confidence.name)
                    .put("usableConfidence", if (status == MileageAuditEngine.StandardVinStatus.MATCHED &&
                        row.usableKmValue != null) row.confidence.name else "UNAVAILABLE")
                    .put("caveatEn", row.caveatEn)
                    .put("caveatFr", row.caveatFr)
                    .put("profileEvidenceReference", row.profileEvidenceReference ?: JSONObject.NULL))
            })
    }
}
