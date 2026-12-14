package com.camarodiag.gen5.knowledge

/** Distribution entitlement boundary only. No diagnostic, chat, corpus or
 * model input can be supplied to this interface. The returned key belongs to
 * the caller and must be cleared after use. */
internal interface KnowledgeReleaseAccess {
    fun assertAccount()
    fun readHead(): KnowledgeRelease
    fun readKey(head: KnowledgeRelease): ByteArray
}

internal object KnowledgeReleaseKeyResponse {
    fun decode(head: KnowledgeRelease, response: Map<*,*>): ByteArray {
        require(response.keys == setOf("sequence","contentKeyId","key"))
        val seq = response["sequence"] as? Number ?: error("Invalid release sequence")
        require(seq.toDouble() == head.sequence.toDouble() && seq.toLong() == head.sequence)
        require(response["contentKeyId"] == head.keyId)
        return KnowledgeReleaseVerifier.b64(response["key"] as? String ?: error("Invalid key"),32)
    }
}

/** Foreground-only polling policy; errors do not generate immediate retries.
 * Manual synchronization is independent of this interval. */
internal object KnowledgeRefreshPolicy {
    fun intervalMillis(consecutiveFailures: Int): Long {
        require(consecutiveFailures >= 0)
        return when(consecutiveFailures) {
            0 -> 60_000L
            1 -> 120_000L
            2 -> 240_000L
            else -> 300_000L
        }
    }
}

/** A watermark alone survives explicit eviction and is not an installed
 * knowledge snapshot. The caller must reload the cache under account guards. */
internal object KnowledgeCacheSnapshot {
    fun requireInstalled(expected:RemoteKnowledgeStore.Cached,current:RemoteKnowledgeStore.Cached?) {
        require(expected.corpus!=null && current?.corpus!=null &&
            expected.sequence==current.sequence && expected.manifestHash==current.manifestHash &&
            expected.corpus==current.corpus) { "Signed knowledge cache changed or was evicted" }
    }
}

/** A sync may install only against the cache state it actually observed.
 * Implementations must compare and write under the same exclusive lock. */
internal interface KnowledgeSyncCache {
    fun load():RemoteKnowledgeStore.Cached?
    fun installIfUnchanged(head:KnowledgeRelease,bytes:ByteArray,
        expected:RemoteKnowledgeStore.Cached?,guard:()->Unit):RemoteKnowledgeStore.Cached
}
