package com.camarodiag.gen5.data.obd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.BufferedReader
import java.io.StringReader

class J2534BridgeProtocolTest {
    @Test
    fun bridgeIdentityRequiresExactJsonTypesAndExplicitNullVin() {
        fun data()=org.json.JSONObject()
            .put("vin",org.json.JSONObject.NULL)
            .put("responseCanId","7EB")
            .put("calibrationIds",org.json.JSONArray(listOf("0812686","92239738")))
            .put("cvns",org.json.JSONArray(listOf("00008E74","0000B766","0000900E")))
            .put("ecuNames",org.json.JSONArray(listOf("PCM-FuelPumpCtrl")))
        val valid=J2534BridgeProtocol.decodeIdentity(data(),"7EB")
        assertNull(valid.vin)
        assertEquals(listOf("0812686","92239738"),valid.calibrationIds)
        assertEquals(listOf("7EB"),valid.respondingEcuAddresses)
        val missing=data().also { it.remove("vin") }
        val bad=listOf(missing,data().put("vin",123),data().put("responseCanId",2027),
            data().put("calibrationIds",org.json.JSONArray(listOf(812686))),
            data().put("calibrationIds",org.json.JSONArray(listOf(org.json.JSONObject.NULL))),
            data().put("cvns","00008E74"),
            data().put("ecuNames",org.json.JSONArray(listOf("ECM","TCM"))),
            data().put("cvns",org.json.JSONArray(List(256){"00008E74"})))
        for (invalid in bad) assertThrows(IllegalArgumentException::class.java){
            J2534BridgeProtocol.decodeIdentity(invalid,"7EB")
        }
        assertThrows(IllegalArgumentException::class.java){
            J2534BridgeProtocol.decodeIdentity(data(),"7E8")
        }
    }

    @Test
    fun physicalReadScopeCannotSurviveReconnectEvenWithTheSameAddress() {
        val session=Any()
        val scope=J2534PhysicalReadScope(session,"7E8")
        scope.requireCurrent(session,"7E8",true)
        for ((connection,address,enabled) in listOf(
            Triple(Any(),"7E8",true),Triple(session,"7EB",true),
            Triple(session,"7E8",false),Triple(null,null,false)
        )) assertThrows(IllegalStateException::class.java) {
            scope.requireCurrent(connection,address,enabled)
        }
    }

    @Test
    fun onlyLiteralBooleanTrueRevokesAnAuthenticatedJ2534Session() {
        org.junit.Assert.assertTrue(J2534BridgeProtocol.isTerminalFailureFlag(true))
        for (other in listOf<Any?>(false, null, "true", 1)) {
            org.junit.Assert.assertFalse(J2534BridgeProtocol.isTerminalFailureFlag(other))
        }
    }

    @Test
    fun readsOneJsonLineAndLeavesFollowingResponseAvailable() {
        val input = BufferedReader(StringReader("{\"ok\":true}\n{\"ok\":false}\n"))

        assertEquals("{\"ok\":true}", J2534BridgeProtocol.readBoundedLine(input))
        assertEquals("{\"ok\":false}", J2534BridgeProtocol.readBoundedLine(input))
        assertNull(J2534BridgeProtocol.readBoundedLine(input))
    }

    @Test
    fun rejectsFinalLineWhenPeerClosesWithoutNewline() {
        val input = BufferedReader(StringReader("{\"ok\":true}"))

        assertThrows(java.io.EOFException::class.java) {
            J2534BridgeProtocol.readBoundedLine(input)
        }
        assertNull(J2534BridgeProtocol.readBoundedLine(input))
    }

    @Test
    fun rejectsOversizedBridgeResponseLine() {
        val input = BufferedReader(StringReader("x".repeat(32 * 1024 + 1) + "\n"))

        assertThrows(IllegalStateException::class.java) {
            J2534BridgeProtocol.readBoundedLine(input)
        }
    }

    @Test
    fun acceptsMaximumAllowedResponseLineAndHandlesCrLf() {
        val maximum = "x".repeat(32 * 1024)
        val input = BufferedReader(StringReader(maximum + "\r\nnext\r\n"))

        assertEquals(maximum, J2534BridgeProtocol.readBoundedLine(input))
        assertEquals("next", J2534BridgeProtocol.readBoundedLine(input))
        assertNull(J2534BridgeProtocol.readBoundedLine(input))
    }


    @Test
    fun observationPreservesShortApplicationBytesAndRejectsMalformedBridgeField() {
        val protocol=J2534BridgeProtocol
        org.junit.Assert.assertArrayEquals(byteArrayOf(0x62,0x12),protocol.decodeObservedPayload("6212"))
        org.junit.Assert.assertArrayEquals(byteArrayOf(0x7F,0x22,0x78),protocol.decodeObservedPayload("7f2278"))
        for (invalid in listOf<Any?>(null,123,"","621","AA".repeat(4092),"token=private")) {
            val error=assertThrows(com.camarodiag.gen5.domain.model.DiagnosticWireRejectedException::class.java) {
                protocol.decodeObservedPayload(invalid)
            }
            assertEquals("J2534_PAYLOAD",error.evidence.transport)
            org.junit.Assert.assertFalse(error.evidence.text.contains("private"))
        }
        val odd=assertThrows(com.camarodiag.gen5.domain.model.DiagnosticWireRejectedException::class.java) {
            protocol.decodeObservedPayload("621")
        }
        assertEquals("621",odd.evidence.text)
    }

    @Test
    fun responseLineChecksAbsoluteDeadlineBeforeEachByteAndCrLf() {
        val input=BufferedReader(StringReader("abc\r\n"))
        var now=0L
        val deadline=DiagnosticReadDeadline(4){now}
        assertThrows(java.util.concurrent.TimeoutException::class.java) {
            J2534BridgeProtocol.readBoundedLine(input) {
                deadline.remainingMs()
                now+=1_000_000L
            }
        }
        // CR has been consumed, but the LF cannot extend the read deadline.
        assertEquals('\n'.code,input.read())
    }

    @Test
    fun onlyExplicitNonTerminalObservationTimeoutIsClassifiedAsTimeout() {
        org.junit.Assert.assertTrue(J2534BridgeProtocol.isObservationTimeout(true,false))
        for (pair in listOf(true to true,true to null,"true" to false,false to false,true to "false"))
            org.junit.Assert.assertFalse(J2534BridgeProtocol.isObservationTimeout(pair.first,pair.second))
    }

    @Test
    fun observationOperationRequiresNegotiatedBridgeCapability() {
        assertEquals("exchange",J2534BridgeProtocol.mileageObservationOperation(false))
        assertEquals("observeMileageRead",J2534BridgeProtocol.mileageObservationOperation(true))
    }

    @Test
    fun e39ReadCapabilitiesRequireExactClassicEcmRouteAndLiteralTrue() {
        val admitted = J2534BridgeProtocol.supportsE39ReferenceRead(
            false, 0x7E0, 0x7E8, 33, true
        )
        org.junit.Assert.assertTrue(admitted)
        val rejected = listOf(
            J2534BridgeProtocol.supportsE39ReferenceRead(true, 0x7E0, 0x7E8, 33, true),
            J2534BridgeProtocol.supportsE39ReferenceRead(false, 0x7E0, 0x7E9, 33, true),
            J2534BridgeProtocol.supportsE39ReferenceRead(false, 0x7E1, 0x7E8, 33, true),
            J2534BridgeProtocol.supportsE39ReferenceRead(false, 0x7E0, 0x7E8, 34, true),
            J2534BridgeProtocol.supportsE39ReferenceRead(false, 0x7E0, 0x7E8, 63, true),
            J2534BridgeProtocol.supportsE39ReferenceRead(false, 0x7E0, 0x7E8, 33, false),
            J2534BridgeProtocol.supportsE39ReferenceRead(false, 0x7E0, 0x7E8, 33, "true"),
            J2534BridgeProtocol.supportsE39ReferenceRead(false, 0x7E0, 0x7E8, 33, 1),
            J2534BridgeProtocol.supportsE39ReferenceRead(false, 0x7E0, 0x7E8, 33, null)
        )
        org.junit.Assert.assertTrue(rejected.none { it })
    }

    @Test
    fun clampsBridgeOperationTimeoutToSafeBounds() {
        assertEquals(100, J2534BridgeProtocol.boundedTimeoutMs(0))
        assertEquals(100, J2534BridgeProtocol.boundedTimeoutMs(25))
        assertEquals(750, J2534BridgeProtocol.boundedTimeoutMs(750))
        assertEquals(10_000, J2534BridgeProtocol.boundedTimeoutMs(30_000))
    }


    @Test
    fun automaticProfileEvidenceIsProjectedIntoExportableAdapterMetadataOnlyWhenPresent() {
        val evidence = J2534ProfileDiscoveryEvidence(
            requestCanId = "7E0", responseCanId = "7E8", protocolNumber = 33,
            requestPayloadHex = "0100", responsePayloadHex = "4100BE3EA813"
        )
        val metadata = J2534BridgeProtocol.discoveryEvidenceMetadata(evidence)
        assertEquals("AUTOMATIC_ECU_RESPONSE_CONFIRMED", metadata["J2534_PROFILE_SELECTION"])
        assertEquals("7E0", metadata["J2534_DISCOVERY_REQUEST_CAN_ID"])
        assertEquals("7E8", metadata["J2534_DISCOVERY_RESPONSE_CAN_ID"])
        assertEquals("33", metadata["J2534_DISCOVERY_PROTOCOL_NUMBER"])
        assertEquals("0100", metadata["J2534_DISCOVERY_REQUEST_PAYLOAD_HEX"])
        assertEquals("4100BE3EA813", metadata["J2534_DISCOVERY_RESPONSE_PAYLOAD_HEX"])
        assertEquals("CAPTURED_AT_CURRENT_CONNECTION", metadata["J2534_DISCOVERY_EVIDENCE_SCOPE"])
        assertEquals(emptyMap<String, String>(), J2534BridgeProtocol.discoveryEvidenceMetadata(null))
    }
}
