package com.camarodiag.gen5.ui

import org.junit.Assert.*
import org.junit.Test

class J1979ScalarVerificationTest {
    private fun parse(s:String)=J1979CatalogueJson.parse(s.toByteArray(),4096)

    @Test fun androidSupportsTheSameBoundedComparisonSizeAsDesktop() {
        for(size in listOf(-1,0,1,17,Int.MAX_VALUE))
            assertFalse(J1979ScalarComparisonFiles.validCount(size))
        for(size in 2..16)assertTrue(J1979ScalarComparisonFiles.validCount(size))
        assertEquals(16,J1979ScalarComparisonFiles.MAX_RECORDINGS)
        assertEquals(64*1024*1024,com.camarodiag.connectors.J1979ScalarComparison.MAX_TOTAL_BYTES)
    }

    @Test fun strictFieldsAndPortableNumericRepresentation() {
        val expected=linkedMapOf("count" to 2,"number" to 1726.0,"physical_vehicle_verified" to false,
            "samples" to listOf(mapOf("pid" to 12,"number" to 1726.0)))
        val reordered="""{"samples":[{"number":1726,"pid":12}],"physical_vehicle_verified":false,"number":1.726e3,"count":2}"""
        assertTrue(J1979ScalarVerification.matches(expected,parse(reordered)))
        for(bad in listOf(reordered.replace("\"count\":2","\"count\":2.0"),
            reordered.replace("\"pid\":12","\"pid\":13"),reordered.replace("1726","1727"),
            reordered.replace("false","true"),reordered.replace("\"count\":2","\"count\":2,\"extra\":false"))) {
            assertFalse(J1979ScalarVerification.matches(expected,parse(bad)))
        }
    }

    @Test fun scalarCsvPortableNumbersOnly() {
        val canonical="cycle,pid_hex,elapsed_ms,source_status,interpretation,name,number,unit,response_hex,vin,tx_can_id,rx_can_id,capture_sha256\r\n"+
            "1,0C,10,RAW,DOCUMENTED_SCALAR,\"engine,rpm\",1726.0,\"rpm\",410C1AF8,1G1FA1RXXR0123456,7E0,7E8,"+"a".repeat(64)+"\r\n"
        val alternate=canonical.replace(",1726.0,",",1.726e3,")
        J1979ScalarVerification.verifyCsv(canonical.toByteArray(),alternate.toByteArray())
        val zero=canonical.replace(",1726.0,",",0.0,")
        J1979ScalarVerification.verifyCsv(zero.toByteArray(),zero.replace(",0.0,",",-0.0e+10,").toByteArray())
        for(nonzero in listOf("1e-999","-1e-999","0.001e-999")) {
            assertTrue(runCatching { J1979ScalarVerification.verifyCsv(zero.toByteArray(),zero.replace(",0.0,",",$nonzero,").toByteArray()) }.isFailure)
        }
        for(bad in listOf(alternate.replace("1.726e3","1727"),alternate.replace("1.726e3","NaN"),
            alternate.replace(",10,",",10.0,"),alternate.replace("410C1AF8","410C1AF9"),
            alternate.replace("\r\n","\n"),alternate+"\r\n",alternate.dropLast(1))) {
            assertTrue(runCatching { J1979ScalarVerification.verifyCsv(canonical.toByteArray(),bad.toByteArray()) }.isFailure)
        }
    }

    @Test fun comparisonRangeAndSourceOrderAreVerified() {
        val hashes=listOf("a".repeat(64),"b".repeat(64))
        val expected=linkedMapOf<String,Any?>("all_identities_rechecked" to false,
            "all_numeric_complete" to false,"recordings" to hashes.map { mapOf("capture_sha256" to it) },
            "mean_range" to 0.0,"physical_vehicle_verified" to false)
        val json=J1979CatalogueJson.encodeReport(expected).toString(Charsets.UTF_8)
        val proof=J1979ScalarComparisonFiles.verify(expected,json.toByteArray(),hashes)
        val parsed=J1979CatalogueJson.parse(proof,4096) as Map<*,*>
        assertEquals(true,parsed["consistent"])
        assertEquals(hashes,parsed["capture_sha256"])
        assertEquals(false,parsed["all_identities_rechecked"])
        assertEquals(false,parsed["permits_programming"])
        val alternate=json.replace("\"mean_range\":0.0","\"mean_range\":0e+4")
        J1979ScalarComparisonFiles.verify(expected,alternate.toByteArray(),hashes)
        for(bad in listOf(json.replace(hashes[0],"c".repeat(64)),
            json.replace("\"mean_range\":0.0","\"mean_range\":1e-999"),
            json.replace("\"mean_range\":0.0","\"mean_range\":1.0"),
            json.replace("\"physical_vehicle_verified\":false","\"physical_vehicle_verified\":true"))) {
            assertTrue(runCatching { J1979ScalarComparisonFiles.verify(expected,bad.toByteArray(),hashes) }.isFailure)
        }
    }

    @Test fun duplicatesAndNonJsonRejected() {
        for(bad in listOf("""{"count":2,"count":2}""","""{"number":NaN}""","{}x")) {
            assertTrue(runCatching { parse(bad) }.isFailure)
        }
    }
}
