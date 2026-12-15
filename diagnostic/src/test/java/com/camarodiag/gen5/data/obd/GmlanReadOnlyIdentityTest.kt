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
    private fun data(did: Int, vararg body: Int): ByteArray =
        byteArrayOf(0x5A, did.toByte()) + body.map(Int::toByte).toByteArray()
    private fun vinReply(): ByteArray =
        byteArrayOf(0x5A, 0x90.toByte()) + vin.toByteArray(Charsets.US_ASCII)
    private fun osReply(did: Int, id: Int = 12648907): ByteArray =
        data(did, (id ushr 24) and 255, (id ushr 16) and 255, (id ushr 8) and 255, id and 255)
    private fun unsupported() = byteArrayOf(0x7F, 0x1A, 0x31)

    @Test fun stableReadUsesOnlyExplicitGMIdentityDids() = runBlocking {
        val fake = Fake(listOf(vinReply(), osReply(0xC1), vinReply(), osReply(0xC1)))
        val result = GmlanReadOnlyIdentity.readStable(UdsClient(fake), vin)
        assertEquals(vin, result.vin)
        assertEquals(12648907L, result.osid)
        assertEquals(0xC1, result.osDid)
        assertFalse(result.hardwareFamilyVerified)
        assertFalse(result.gdsHistoryLayoutVerified)
        assertFalse(result.programmingAuthorized)
        assertEquals(listOf("1A90","1AC1","1A90","1AC1"),fake.requests)
    }

    @Test fun unsupportedC1FallsBackOnlyToC9AndRechecksBothPasses() = runBlocking {
        val fake = Fake(listOf(vinReply(),unsupported(),osReply(0xC9),
            vinReply(),unsupported(),osReply(0xC9)))
        val result = GmlanReadOnlyIdentity.readStable(UdsClient(fake), vin)
        assertEquals(0xC9,result.osDid)
        assertEquals(listOf("1A90","1AC1","1AC9","1A90","1AC1","1AC9"),fake.requests)
    }

    @Test fun staleOrMalformedECUIdentityIsNotAccepted() = runBlocking {
        val badOs = Fake(listOf(vinReply(),osReply(0xC1),vinReply(),osReply(0xC1,12644447)))
        assertTrue(runCatching { GmlanReadOnlyIdentity.readStable(UdsClient(badOs),vin) }.isFailure)
        val mismatched = Fake(listOf(vinReply().also { it[2] = '2'.code.toByte() }))
        assertTrue(runCatching {
            GmlanReadOnlyIdentity.readStable(UdsClient(mismatched),vin)
        }.isFailure)
        assertEquals(1,mismatched.count)
        val unrelatedNrc = Fake(listOf(byteArrayOf(0x7F,0x22,0x31)))
        assertTrue(runCatching {
            GmlanReadOnlyIdentity.readStable(UdsClient(unrelatedNrc),vin)
        }.isFailure)
        assertEquals(listOf("1A90"),unrelatedNrc.requests)
        val trailingNrc = Fake(listOf(byteArrayOf(0x7F,0x1A,0x31,0x00)))
        assertTrue(runCatching {
            GmlanReadOnlyIdentity.readStable(UdsClient(trailingNrc),vin)
        }.isFailure)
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
        assertEquals(listOf("1A90"),fake.requests)
    }
}
