package com.camarodiag.gen5.ui

import com.camarodiag.connectors.J1979MaintenanceJournal
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Offline verification of the portable CM/1 journal or interrupted prefix.
 * Neither the terminal nor the report authenticates the operator or vehicle.
 * The legacy Linux schema identifier is retained for cross-host compatibility. */
internal object J1979MaintenanceVerification {
    const val MAX_REPORT_BYTES=1024*1024
    suspend fun verify(capture:ByteArray,report:ByteArray,vin:String,prefix:Boolean):J1979ScalarVerification.Verified {
        require(capture.isNotEmpty()&&capture.size<=J1979MaintenanceJournal.MAX_JOURNAL)
        require(report.isNotEmpty()&&report.size<=MAX_REPORT_BYTES)
        require(J1979CatalogueProjection.validVin(vin))
        currentCoroutineContext().ensureActive()
        val captureSha=J1979DocumentedCatalogue.sha(capture)
        val reportSha=J1979DocumentedCatalogue.sha(report)
        val replay=(if(prefix)J1979MaintenanceJournal.inspectPrefix(capture,vin)
            else J1979MaintenanceJournal.inspect(capture,vin)).toMutableMap()
        replay["journal_sha256"]=captureSha
        // Exact types and fields; CM/1 has no continuous numerical fields.
        val supplied=J1979CatalogueJson.parse(report,MAX_REPORT_BYTES)
        require(J1979ScalarVerification.matches(replay,supplied)) { "CM/1 differs from independent replay" }
        currentCoroutineContext().ensureActive()
        val proof=J1979CatalogueJson.encode(linkedMapOf(
            "schema" to "camarodiag-j1979-native-maintenance-verification-linux-v1",
            "consistent" to true,"verification_scope" to "CANONICAL_OFFLINE_CM1",
            "journal_sha256" to captureSha,"report_sha256" to reportSha,
            "recovery_required" to replay["recovery_required"],
            "physical_vehicle_verified" to false,"permits_automatic_retry" to false,
            "replayed" to replay
        ))
        require(proof.size<=MAX_REPORT_BYTES)
        return J1979ScalarVerification.Verified(proof,captureSha,reportSha)
    }
}
