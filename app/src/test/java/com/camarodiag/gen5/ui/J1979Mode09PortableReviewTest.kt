package com.camarodiag.gen5.ui

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.nio.charset.StandardCharsets

class J1979Mode09PortableReviewTest {
    private val fixture = """
        {
          "schema":"camarodiag-j1979-mode09-availability-can-v1",
          "protocol":"SAE-J1979",
          "transport":"ISO-15765-4-CLASSIC-CAN",
          "adapter":"SIMULATED_J2534",
          "requested_baud":500000,
          "ecu_tx_can_id":2016,
          "ecu_rx_can_id":2024,
          "source":"J2534_PHYSICAL_CAN_LINK",
          "result":"OBSERVED_SUPPORT_PAGES",
          "page_count":2,
          "supported_info_types":[1,32,33],
          "exchanges":[
            {"page_base":0,"request_hex":"0900","response_hex":"490080000001"},
            {"page_base":32,"request_hex":"0920","response_hex":"492080000000"}
          ],
          "vin_observed":null,
          "physical_vehicle_verified":false,
          "ecu_identity_verified":false,
          "permits_programming":false,
          "writes_executed":false
        }
    """.trimIndent()

    private fun reject(source: String) {
        try {
            J1979Mode09PortableReview.review(source.toByteArray(StandardCharsets.UTF_8))
            fail("Fabricated Mode 09 CAN report unexpectedly accepted")
        } catch (_: IllegalArgumentException) {}
    }

    private fun changed(before: String, after: String): String {
        require(fixture.contains(before))
        return fixture.replace(before, after)
    }

    @Test fun windowsReportReplaysWithoutHardwareAndPreservesByteDigest() {
        val bytes = fixture.toByteArray(StandardCharsets.UTF_8)
        val review = J1979Mode09PortableReview.review(bytes)
        assertEquals(2, review.pageCount)
        assertEquals(2016L, review.requestCanId)
        assertEquals(2024L, review.responseCanId)
        assertEquals(listOf(1,32,33), review.supportedInfoTypes)
        assertEquals(64, review.sourceSha256.length)
        val output = JSONObject(review.json)
        assertEquals(J1979Mode09PortableReview.REVIEW_SCHEMA, output.getString("schema"))
        assertEquals(review.sourceSha256, output.getString("source_sha256"))
        assertEquals(3, output.getInt("info_type_count"))
        assertFalse(output.getBoolean("physical_vehicle_verified"))
        assertFalse(output.getBoolean("authenticity_verified"))
        assertFalse(output.getBoolean("permits_programming"))
    }

    @Test fun linuxSocketCanReportUsesSamePortableSchema() {
        val socket = changed("J2534_PHYSICAL_CAN_LINK", "SOCKETCAN_PHYSICAL_LINK")
            .replace("SIMULATED_J2534", "SocketCAN:can0")
        val review = J1979Mode09PortableReview.review(socket.toByteArray())
        assertEquals("SOCKETCAN_PHYSICAL_LINK", review.source)
        assertEquals(listOf(1,32,33), review.supportedInfoTypes)
        val elm = changed("J2534_PHYSICAL_CAN_LINK", "ELM327_PHYSICAL_CAN_LINK")
        assertEquals("ELM327_PHYSICAL_CAN_LINK",
            J1979Mode09PortableReview.review(elm.toByteArray()).source)
        val extended = changed("\"ecu_tx_can_id\":2016", "\"ecu_tx_can_id\":416944369")
            .replace("\"ecu_rx_can_id\":2024", "\"ecu_rx_can_id\":417001744")
        assertEquals(2,J1979Mode09PortableReview.review(extended.toByteArray()).pageCount)
    }

    @Test fun adapterLabelUsesPortableUtf16BoundsAndUnicodeWhitespace() {
        for(label in listOf("é".repeat(256),"\uD83D\uDE00".repeat(128))){
            assertEquals(2,J1979Mode09PortableReview.review(
                changed("SIMULATED_J2534",label).toByteArray()).pageCount)
            reject(changed("SIMULATED_J2534",label+"A"))
        }
        reject(changed("SIMULATED_J2534"," \u0085\u3000"))
    }

    @Test fun rejectsInconsistentAdapterScope() {
        val socket = changed("J2534_PHYSICAL_CAN_LINK", "SOCKETCAN_PHYSICAL_LINK")
        reject(socket)
        reject(socket.replace("SIMULATED_J2534", "SocketCAN:../can0"))
        val elm = changed("J2534_PHYSICAL_CAN_LINK", "ELM327_PHYSICAL_CAN_LINK")
            .replace("SIMULATED_J2534", "ELM327:profile=6")
        assertEquals(2, J1979Mode09PortableReview.review(elm.toByteArray()).pageCount)
        reject(elm.replace("profile=6", "profile=7"))
        reject(elm.replace("profile=6", "profile=8"))
        reject(elm.replace("profile=6", "profile=06"))
    }

    @Test fun hexadecimalFieldsMustBeStringsWithoutPlatformCoercion() {
        // Both replies contain only decimal digits and therefore could
        // previously be converted by Android JSONObject.getString.
        reject(changed("\"response_hex\":\"490080000001\"",
            "\"response_hex\":490080000001"))
        reject(changed("\"response_hex\":\"492080000000\"",
            "\"response_hex\":492080000000"))
        reject(changed("\"adapter\":\"SIMULATED_J2534\"",
            "\"adapter\":12345"))
        assertEquals(2,J1979Mode09PortableReview.review(fixture.toByteArray()).pageCount)
    }

    @Test fun rejectsMalformedPhysicalAddressPairAndUnqualifiedClaims() {
        reject(changed("\"ecu_rx_can_id\":2024", "\"ecu_rx_can_id\":2025"))
        reject(changed("\"ecu_tx_can_id\":2016", "\"ecu_tx_can_id\":2015"))
        reject(changed("\"ecu_tx_can_id\":2016",
            "\"ecu_tx_can_id\":4294969312"))
        reject(changed("\"ecu_rx_can_id\":2024", "\"ecu_rx_can_id\":2016"))
        reject(changed("\"requested_baud\":500000", "\"requested_baud\":125000"))
        reject(changed("\"permits_programming\":false", "\"permits_programming\":true"))
        reject(changed("\"physical_vehicle_verified\":false", "\"physical_vehicle_verified\":true"))
        reject(changed("\"ecu_identity_verified\":false", "\"ecu_identity_verified\":true"))
        reject(changed("\"writes_executed\":false", "\"writes_executed\":\"false\""))
        reject(changed("\"vin_observed\":null", "\"vin_observed\":\"UNKNOWN\""))
    }

    @Test fun rejectsTamperedPageOrderingAndInfoTypeClaims() {
        reject(changed("\"page_count\":2", "\"page_count\":3"))
        reject(changed("\"page_count\":2", "\"page_count\":4294967298"))
        reject(changed("\"supported_info_types\":[1,32,33]",
            "\"supported_info_types\":[4294967297,32,33]"))
        reject(changed("\"supported_info_types\":[1,32,33]",
            "\"supported_info_types\":[1,32,34]"))
        reject(changed("\"request_hex\":\"0920\"", "\"request_hex\":\"0900\""))
        reject(changed("\"response_hex\":\"492080000000\"",
            "\"response_hex\":\"492000000000\""))
        reject(changed("\"response_hex\":\"490080000001\"",
            "\"response_hex\":\"7F0912000000\""))
        reject(changed("\"page_base\":32", "\"page_base\":64"))
        reject(changed("\"source\":\"J2534_PHYSICAL_CAN_LINK\"",
            "\"source\":\"UNKNOWN_PROVIDER\""))
        reject(changed("\"result\":\"OBSERVED_SUPPORT_PAGES\"",
            "\"result\":\"PARTIAL\""))
    }

    @Test fun rejectsAmbiguousExtraDuplicateAndEscapedKeys() {
        reject(changed("\"protocol\":\"SAE-J1979\",",
            "\"protocol\":\"SAE-J1979\",\"protocol\":\"SAE-J1979\","))
        reject(changed("\"protocol\":\"SAE-J1979\",",
            "\"protocol\":\"SAE-J1979\",\"protoc\\u006Fl\":\"SAE-J1979\","))
        reject(changed("\"result\":\"OBSERVED_SUPPORT_PAGES\",",
            "\"result\":\"OBSERVED_SUPPORT_PAGES\",\"unexpected\":\"x\","))
        reject(changed("\"page_base\":32",
            "\"page_base\":32,\"page_base\":32"))
        reject(changed("\"response_hex\":\"492080000000\"",
            "\"response_hex\":\"492080000000\",\"response_hex\":\"492080000000\""))
        reject(changed("\"response_hex\":\"492080000000\"",
            "\"response_hex\":\"49208000000g\""))
    }

    @Test fun rejectsPlatformJsonExtensionsAndExcessiveDepth() {
        reject(changed("\"page_count\":2", "\"page_count\":02"))
        reject(changed("\"page_count\":2", "\"page_count\":+2"))
        reject(changed("\"page_count\":2", "\"page_count\":0x2"))
        reject(changed("\"page_count\":2", "\"page_count\":2,"))
        reject(changed("\"protocol\":\"SAE-J1979\"", "'protocol':'SAE-J1979'"))
        reject(changed("\"protocol\":\"SAE-J1979\"", "protocol:\"SAE-J1979\""))
        reject(changed("\"protocol\":\"SAE-J1979\"", "\"protocol\":/*comment*/\"SAE-J1979\""))
        reject(changed("\"protocol\":\"SAE-J1979\"", "\"protocol\"=\"SAE-J1979\""))
        reject(changed("\"protocol\":\"SAE-J1979\"", "\"protocol\":\"SAE-J1979\";"))
        reject(changed("\"supported_info_types\":[1,32,33]", "\"supported_info_types\":[1,32,33,]"))
        reject(changed("SIMULATED_J2534", "\\uD800"))
        reject(changed("SIMULATED_J2534", "\\uDC00"))
        reject(changed("SIMULATED_J2534", "\\q"))
        reject(fixture + "\u00a0")
        reject("{\"nested\":" + "[".repeat(33) + "0" + "]".repeat(33) + "}")
        val valid = changed("SIMULATED_J2534", "VCI\\uD83D\\uDE80")
        assertEquals(2, J1979Mode09PortableReview.review(valid.toByteArray()).pageCount)
    }

    @Test fun rejectsExcessiveOrMalformedUtf8Evidence() {
        try {
            J1979Mode09PortableReview.review(ByteArray(64 * 1024 + 1))
            fail("Oversized report accepted")
        } catch (_: IllegalArgumentException) {}
        try {
            J1979Mode09PortableReview.review(byteArrayOf(0xC3.toByte(), 0x28))
            fail("Malformed UTF-8 accepted")
        } catch (_: IllegalArgumentException) {}
        reject("{}")
        reject("null")
        reject(fixture + " {\"protocol\":\"SAE-J1979\"}")
        reject(fixture + " trailing-text")
    }
}
