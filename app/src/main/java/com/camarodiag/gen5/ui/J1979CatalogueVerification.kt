package com.camarodiag.gen5.ui

/** Recompute the catalogue projection from original evidence before comparing.
 * JSON ordering and whitespace are irrelevant; exact rational strings,
 * integer types, field sets, and all observation sequences must match. */
internal object J1979CatalogueVerification {
    const val MAX_BYTES=32*1024*1024
    fun verify(result:J1979CatalogueProjection.Result, candidate:ByteArray, vin:String, csv:Boolean=false):ByteArray {
        require(J1979CatalogueProjection.validVin(vin) && result.document["declared_vin"]==vin)
        require(candidate.isNotEmpty()&&candidate.size<=MAX_BYTES)
        if(csv){
            require(J1979CatalogueCsv.encode(result).contentEquals(candidate)) {
                "Saved catalogue CSV differs from independent replay"
            }
        }else{
            val expected=J1979CatalogueJson.encode(result.document)
            val canonical=J1979CatalogueJson.parse(expected,MAX_BYTES)
            val supplied=J1979CatalogueJson.parse(candidate,MAX_BYTES)
            require(canonical==supplied) { "Saved catalogue projection differs from independent replay" }
        }
        val proof=linkedMapOf<String,Any?>(
            "schema" to "camarodiag-j1979-catalogue-local-verification-v1",
            "consistent" to true, "vin" to vin,
            "projection_format" to (if(csv)"CSV" else "JSON"),
            "catalogue_sha256" to result.catalogueSha,
            "reference_sha256" to result.referenceSha,
            "source_sha256" to result.reportSha,
            "projection_sha256" to J1979DocumentedCatalogue.sha(candidate),
            "source_replay_verified" to (result.document["source_replay_verified"]==true),
            "source_application_replay_verified" to (result.document["source_application_replay_verified"]==true),
            "native_capture_replayed" to (result.document["native_capture_replayed"]==true),
            "reference_authenticity_verified" to false,
            "normative_compliance_verified" to false,
            "physical_vehicle_verified" to false,
            "authenticated" to false,
            "permits_programming" to false
        )
        return J1979CatalogueJson.encode(proof)
    }
}
