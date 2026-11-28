package com.camarodiag.gen5.ui

import org.junit.Assert.*
import org.junit.Test

class J1979ScalarVerificationTest {
    private fun parse(s:String)=J1979CatalogueJson.parse(s.toByteArray(),4096)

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

    @Test fun duplicatesAndNonJsonRejected() {
        for(bad in listOf("""{"count":2,"count":2}""","""{"number":NaN}""","{}x")) {
            assertTrue(runCatching { parse(bad) }.isFailure)
        }
    }
}
