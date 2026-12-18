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

    private class SyncFixture {
        private val plaintext="""{"schema":"camarodiag-knowledge-seed-v1","revision":9,"sources":[{"id":"fixture.source","url":"https://example.invalid/ref"}],"entries":[{"id":"fixture.entry","make":"Fixture","model":"Model","year":2012,"engine":"LFX","topic":"dtc:P0300","text":"Synthetic hypothesis","source_ids":["fixture.source"],"execution_authorized":false}]}""".toByteArray()
        private val key=ByteArray(32){7}
        private val nonce=ByteArray(12){4}
        private val aad="fixture".toByteArray()
        private val compressed=com.github.luben.zstd.Zstd.compress(plaintext)
        val encrypted=javax.crypto.Cipher.getInstance("AES/GCM/NoPadding").run{
            init(javax.crypto.Cipher.ENCRYPT_MODE,javax.crypto.spec.SecretKeySpec(key,"AES"),
                javax.crypto.spec.GCMParameterSpec(128,nonce));updateAAD(aad);doFinal(compressed)
        }
        val head=KnowledgeRelease(9,"a".repeat(64),"b".repeat(32),9,
            "https://example.invalid/fixture",encrypted.size,KnowledgeReleaseVerifier.hash(encrypted),
            compressed.size,plaintext.size,nonce,aad)
        val corpus=KnowledgeParser.parse(plaintext)
        var currentHead=head
        var state:RemoteKnowledgeStore.Cached?=null
        var reads=0
        var downloads=0
        var installs=0
        var duringDownload:()->Unit={}
        var lastKey:ByteArray?=null
        var lastArtifact:ByteArray?=null
        val access=object:KnowledgeReleaseAccess{
            override fun assertAccount(){}
            override fun readHead()=currentHead
            override fun readKey(head:KnowledgeRelease):ByteArray {
                reads++
                return key.copyOf().also{lastKey=it}
            }
        }
        val cache=object:KnowledgeSyncCache{
            override fun load()=state
            override fun installIfUnchanged(head:KnowledgeRelease,bytes:ByteArray,expected:RemoteKnowledgeStore.Cached?,
                guard:()->Unit):RemoteKnowledgeStore.Cached {
                guard();require(expected==state)
                val parsed=KnowledgeParser.parse(bytes)
                installs++
                return RemoteKnowledgeStore.Cached(head.sequence,head.manifestHash,parsed).also{state=it}
            }
        }
        val client=KnowledgeSyncClient(access,cache){_,guard->
            guard();downloads++;duringDownload();guard()
            encrypted.copyOf().also{lastArtifact=it}
        }
        val evicted get()=RemoteKnowledgeStore.Cached(head.sequence,head.manifestHash,null)
        fun assertWiped(){
            assertTrue(requireNotNull(lastKey).all{it==0.toByte()})
            assertTrue(requireNotNull(lastArtifact).all{it==0.toByte()})
        }
    }

    @Test fun automaticSyncDoesNotRestoreEvictedCacheEvenForNewerHead(){
        val x=SyncFixture();x.state=x.evicted
        x.currentHead=x.head.copy(sequence=10,manifestHash="c".repeat(64),revision=10)
        assertEquals(x.evicted,x.client.refresh())
        assertEquals(0,x.reads);assertEquals(0,x.downloads);assertEquals(0,x.installs)
    }
    @Test fun explicitSyncRestoresCacheAndUnchangedRefreshDoesNotDownload(){
        val x=SyncFixture();x.state=x.evicted
        val installed=x.client.refresh(restoreEvicted=true)
        assertEquals(x.corpus,installed.corpus)
        assertEquals(installed,x.client.refresh())
        assertEquals(1,x.reads);assertEquals(1,x.downloads);assertEquals(1,x.installs)
        x.assertWiped()
    }
    @Test fun signedHeadRotationCannotInstallObsoleteRelease(){
        val x=SyncFixture()
        x.duringDownload={x.currentHead=x.head.copy(sequence=10,manifestHash="c".repeat(64),revision=10)}
        assertThrows(IllegalArgumentException::class.java){x.client.refresh()}
        assertNull(x.state);assertEquals(0,x.installs);x.assertWiped()
    }
    @Test fun concurrentEvictionCannotBeOverwrittenByInFlightSync(){
        val x=SyncFixture()
        val previous=RemoteKnowledgeStore.Cached(8,"d".repeat(64),x.corpus.copy(revision=8))
        x.state=previous
        val evicted=previous.copy(corpus=null)
        x.duringDownload={x.state=evicted}
        assertThrows(IllegalArgumentException::class.java){x.client.refresh()}
        assertEquals(evicted,x.state);assertEquals(0,x.installs);x.assertWiped()
    }
    @Test fun buildEnvelopeOpensOnlyMatchingContentKey() {
        val id="a".repeat(32)
        val key=ByteArray(32){(it+1).toByte()}
        val wrap=ByteArray(32){(it+33).toByte()}
        val nonce=ByteArray(12){(it+66).toByte()}
        val cipher=javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(javax.crypto.Cipher.ENCRYPT_MODE,javax.crypto.spec.SecretKeySpec(wrap,"AES"),
            javax.crypto.spec.GCMParameterSpec(128,nonce))
        cipher.updateAAD(id.toByteArray(Charsets.UTF_8))
        val sealed=nonce+cipher.doFinal(key)
        val encoder=java.util.Base64.getEncoder()
        val wrapping=encoder.encodeToString(wrap)
        val envelope=encoder.encodeToString(sealed)
        assertArrayEquals(key,BuildKnowledgeKey.open(id,id,wrapping,envelope))
        assertThrows(IllegalArgumentException::class.java){
            BuildKnowledgeKey.open("b".repeat(32),id,wrapping,envelope)
        }
        sealed[sealed.lastIndex]=(sealed.last().toInt() xor 1).toByte()
        assertThrows(javax.crypto.AEADBadTagException::class.java){
            BuildKnowledgeKey.open(id,id,wrapping,encoder.encodeToString(sealed))
        }
        assertThrows(IllegalArgumentException::class.java){BuildKnowledgeKey.open(id,"","","")}
    }

}
