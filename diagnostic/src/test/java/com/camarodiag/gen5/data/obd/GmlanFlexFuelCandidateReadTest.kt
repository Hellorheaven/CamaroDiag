package com.camarodiag.gen5.data.obd

import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.runBlocking

class GmlanFlexFuelCandidateReadTest {
    private val vin = "2G1FA1E3XC0000001"

    private class VinOnlyWire(private val vin: String) : UdsPayloadTransport {
        override val physicalRequestCanId: Int? = 0x7E0
        override val physicalResponseCanId: Int? = 0x7E8
        override val physicalCanIdExtended: Boolean? = false
        val requests = mutableListOf<String>()

        override suspend fun exchange(payload: ByteArray, timeoutMs: Long): ByteArray {
            val request = payload.joinToString("") { "%02X".format(it.toInt() and 0xFF) }
            requests += request
            check(request == "1A90") {
                "No OS-specific VAT or boot-part request is permitted without a verified E39/E39A OS mapping."
            }
            return byteArrayOf(0x5A, 0x90.toByte()) + vin.toByteArray(Charsets.US_ASCII)
        }

        override suspend fun observeRead(payload: ByteArray, timeoutMs: Long): ByteArray =
            exchange(payload, timeoutMs)

        override suspend fun sendOnly(payload: ByteArray, timeoutMs: Long) {
            error("VAT identity qualification is read-only and must not send unacknowledged requests.")
        }
    }

    @Test fun candidateReadStopsBeforeOsSpecificDidsWithoutVerifiedOemMapping() = runBlocking {
        val wire = VinOnlyWire(vin)
        val error = runCatching {
            GmlanFlexFuelCandidateRead.acquire(
                UdsClient(wire, UdsAccessPolicy.readOnly(GmlanFlexFuelCandidateRead.readDids)),
                vin,
                requireCurrent = {}
            )
        }.exceptionOrNull()

        assertNotNull(error)
        assertTrue(error!!.message.orEmpty().contains("No E39/E39A OEM module-to-DID definition"))
        assertEquals(listOf("1A90", "1A90"), wire.requests)
        assertTrue(wire.requests.none { it.startsWith("2220A3") || it.startsWith("224D04") })
        assertTrue(wire.requests.none { it == "1AC1" || it == "1AC9" || it == "1AC0" })
    }
}
