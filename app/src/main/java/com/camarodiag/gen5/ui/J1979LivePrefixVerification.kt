package com.camarodiag.gen5.ui

import com.camarodiag.connectors.J1979LiveNativeReplay

/** A prefix receipt attests only the complete records before the interruption.
 * Both the recorded tail and the original report are bound by their full hashes. */
internal object J1979LivePrefixVerification {
    fun verify(original:ByteArray,candidate:ByteArray,vin:String):J1979ScalarVerification.Verified {
        require(J1979CatalogueProjection.validVin(vin))
        require(original.isNotEmpty()&&original.size<=J1979LiveNativeReplay.MAX_CAPTURE)
        require(candidate.isNotEmpty()&&candidate.size<=J1979NativePrefixFiles.MAX_LIVE_PREFIX_REPORT)
        val captureHash=J1979DocumentedCatalogue.sha(original)
        val reportHash=J1979DocumentedCatalogue.sha(candidate)
        require(captureHash!=reportHash)
        val expected=J1979LiveNativeReplay.inspectPrefix(original,vin).toMutableMap()
        expected["capture_sha256"]=captureHash
        val saved=J1979CatalogueJson.parse(candidate,J1979NativePrefixFiles.MAX_LIVE_PREFIX_REPORT)
        require(J1979ScalarVerification.matches(expected,saved)) { "CL/1 prefix differs from original replay" }
        val proof=proof(expected,captureHash,reportHash)
        return J1979ScalarVerification.Verified(J1979CatalogueJson.encode(proof),captureHash,reportHash)
    }

    private fun proof(expected:Map<String,Any?>,captureHash:String,reportHash:String):Map<String,Any?> {
        require(expected["prefix_integrity_verified"]==true&&expected["capture_integrity_verified"]==false&&
            expected["execution_completed"]==false&&expected["terminal_present"]==false)
        return linkedMapOf(
            "schema" to "camarodiag-j1979-native-live-prefix-verification-v1",
            "consistent" to true,"prefix_integrity_verified" to true,
            "capture_integrity_verified" to false,"execution_completed" to false,"terminal_present" to false,
            "physical_vehicle_verified" to false,"hardware_provenance_verified" to false,
            "evidence_authenticated" to false,"permits_programming" to false,
            "capture_sha256" to captureHash,"report_sha256" to reportHash,
            "complete_records" to expected.getValue("complete_records"),
            "discarded_tail_bytes" to expected.getValue("discarded_tail_bytes")
        )
    }
}
