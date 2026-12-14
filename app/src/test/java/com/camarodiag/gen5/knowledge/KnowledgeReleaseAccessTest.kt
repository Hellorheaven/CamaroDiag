package com.camarodiag.gen5.knowledge

import java.util.Base64
import org.junit.Assert.*
import org.junit.Test

class KnowledgeReleaseAccessTest {
    private val head=KnowledgeRelease(9,"a".repeat(64),"b".repeat(32),9,
        "https://example.invalid/fixture",32,"c".repeat(64),16,32,ByteArray(12),ByteArray(1))
    private val key=ByteArray(32){7}
    private fun response():Map<String,Any> = mapOf("sequence" to 9L,"contentKeyId" to head.keyId,
        "key" to Base64.getEncoder().encodeToString(key))

    @Test fun keyResponseMustMatchExactSignedRelease() {
        assertArrayEquals(key,KnowledgeReleaseKeyResponse.decode(head,response()))
        for (invalid in listOf(response()+("sequence" to 9.5),response()+("sequence" to 8),
            response()+("contentKeyId" to "d".repeat(32)),response()+("key" to "invalid"),
            response()+("extra" to "unexpected"),response()-"sequence")) {
            assertThrows(Exception::class.java){KnowledgeReleaseKeyResponse.decode(head,invalid)}
        }
    }

    @Test fun watermarkOnlyAndReplacedCorpusNeverQualifyAnInstalledSnapshot() {
        val expected=RemoteKnowledgeStore.Cached(9,head.manifestHash,KnowledgeCorpus(9,emptyList()))
        KnowledgeCacheSnapshot.requireInstalled(expected,expected.copy())
        for(invalid in listOf(null,expected.copy(corpus=null),expected.copy(sequence=10),
            expected.copy(manifestHash="c".repeat(64)),expected.copy(corpus=KnowledgeCorpus(10,emptyList())))) {
            assertThrows(IllegalArgumentException::class.java){
                KnowledgeCacheSnapshot.requireInstalled(expected,invalid)
            }
        }
        assertThrows(IllegalArgumentException::class.java) {
            KnowledgeCacheSnapshot.requireInstalled(expected.copy(corpus=null),expected.copy(corpus=null))
        }
    }

    @Test fun failedAutomaticRefreshUsesBoundedBackoffAndSuccessResetsInterval() {
        assertEquals(60_000L,KnowledgeRefreshPolicy.intervalMillis(0))
        assertEquals(120_000L,KnowledgeRefreshPolicy.intervalMillis(1))
        assertEquals(240_000L,KnowledgeRefreshPolicy.intervalMillis(2))
        assertEquals(300_000L,KnowledgeRefreshPolicy.intervalMillis(3))
        assertEquals(300_000L,KnowledgeRefreshPolicy.intervalMillis(Int.MAX_VALUE))
        assertThrows(IllegalArgumentException::class.java){KnowledgeRefreshPolicy.intervalMillis(-1)}
    }
}
