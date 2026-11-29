package com.camarodiag.gen5.ui

import org.junit.Assert.*
import org.junit.Test

class PrivateDebugPolicyTest {
    private val now = 1795980000L
    private val manifest = mapOf("schema" to "CD-DEBUG-1", "channel" to "debug", "platform" to "android",
        "architecture" to "universal", "version" to "2.0.48", "versionCode" to 65,
        "commit" to "a".repeat(40), "name" to PrivateDebugPolicy.NAME, "size" to 524289,
        "sha256" to "b".repeat(64), "generation" to "1234567890123456", "createdAt" to now-60,
        "expiresAt" to now+60)
    private fun parse(m: Map<String, Any>) = PrivateDebugPolicy.parse(mapOf(
        "status" to "available", "chunkBytes" to PrivateDebugPolicy.CHUNK_BYTES, "build" to m),now)
    @Test fun validManifestAndEmptyCatalogue() {
        assertEquals(65L, parse(manifest)?.versionCode)
        assertNull(PrivateDebugPolicy.parse(mapOf("status" to "empty"),now))
    }
    @Test fun rejectsWrongProductAndInvalidMetadata() {
        for (patch in listOf(mapOf("channel" to "release"),mapOf("name" to "../bad.apk"),
            mapOf("platform" to "windows"),mapOf("size" to 0),mapOf("expiresAt" to now),
            mapOf("generation" to "bad"),mapOf("sha256" to "bad"),mapOf("versionCode" to 1.5)))
            assertTrue(runCatching { parse(manifest + patch) }.isFailure)
    }
    @Test fun chunkBoundToGenerationAndOffset() {
        val build = checkNotNull(parse(manifest))
        val offset = 524288L
        val data = mapOf("offset" to offset,"length" to 1,"generation" to build.generation,
            "data" to "AA==","complete" to true)
        assertEquals("AA==", PrivateDebugPolicy.chunk(data, build, offset))
        assertTrue(runCatching { PrivateDebugPolicy.chunk(data + ("generation" to "1"),build,offset) }.isFailure)
        assertTrue(runCatching { PrivateDebugPolicy.chunk(data,build,0) }.isFailure)
        assertTrue(runCatching { PrivateDebugPolicy.chunk(data + ("data" to "AAAAAA=="),build,offset) }.isFailure)
    }
}
