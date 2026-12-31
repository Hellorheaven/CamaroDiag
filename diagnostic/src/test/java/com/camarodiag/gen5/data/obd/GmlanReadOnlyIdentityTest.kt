package com.camarodiag.gen5.data.obd

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class GmlanReadOnlyIdentityTest {
    private val vin = "1G1FA1RXXR0123456"

    private class Fake(private val replies: List<ByteArray>) : UdsPayloadTransport {
        var count = 0
        val requests = mutableListOf<String>()
        override suspend fun exchange(payload: ByteArray, timeoutMs: Long): ByteArray {
            requests += payload.joinToString("") { "%02X".format(it.toInt() and 0xFF) }
            return replies[count++]
        }
        override suspend fun sendOnly(payload: ByteArray, timeoutMs: Long) =
            error("Read-only GM identity may not send a no-response request.")
    }

    private fun vinReply(value: String = vin): ByteArray =
        byteArrayOf(0x5A, 0x90.toByte()) + value.toByteArray(Charsets.US_ASCII)

    @Test fun stableReadConfirmsVinWithoutPromotingC1OrC9ToOsid() = runBlocking {
        val fake = Fake(listOf(vinReply(), vinReply()))
        val result = GmlanReadOnlyIdentity.readStable(UdsClient(fake), vin)

        assertEquals(vin, result.vin)
        assertNull(result.osid)
        assertNull(result.osDid)
        assertFalse(result.hardwareFamilyVerified)
        assertFalse(result.gdsHistoryLayoutVerified)
        assertFalse(result.programmingAuthorized)
        // No 0x1AC1 / 0x1AC9 request is sent without an E39/E39A OEM mapping.
        assertEquals(listOf("1A90", "1A90"), fake.requests)
    }

    @Test fun mismatchedVinIsRejectedBeforeASecondIdentityPass() = runBlocking {
        val fake = Fake(listOf(vinReply(), vinReply(vin.dropLast(1) + "2")))
        assertTrue(runCatching {
            GmlanReadOnlyIdentity.readStable(UdsClient(fake), vin)
        }.isFailure)
        assertEquals(listOf("1A90", "1A90"), fake.requests)
    }

    @Test fun invalidIdentifierAndCancelledContextNeverSendAdditionalECUCommands() = runBlocking {
        val fake = Fake(listOf(vinReply()))
        val client = UdsClient(fake)
        assertTrue(runCatching { client.readGmlanIdentityIdentifier(0x29) }.isFailure)
        assertTrue(fake.requests.isEmpty())
        var checks = 0
        try {
            GmlanReadOnlyIdentity.readStable(client, vin) {
                if (++checks > 2) throw CancellationException("Adapter replaced")
            }
            fail("Expected cancelled physical context")
        } catch (_: CancellationException) {}
        assertEquals(listOf("1A90"), fake.requests)
    }
}
