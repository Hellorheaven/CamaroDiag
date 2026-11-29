package com.camarodiag.gen5.ui

import java.time.Instant

internal data class PrivateDebugBuild(
    val version: String, val versionCode: Long, val commit: String,
    val size: Long, val sha256: String, val generation: String,
    val createdAt: Long, val expiresAt: Long
) {
    fun isCurrent(now: Long = Instant.now().epochSecond) = now in createdAt until expiresAt
}

internal object PrivateDebugPolicy {
    const val CHUNK_BYTES = 512 * 1024
    const val NAME = "CamaroDiag-debug.apk"
    private val hex40 = Regex("[a-f0-9]{40}")
    private val hex64 = Regex("[a-f0-9]{64}")
    private val version = Regex("(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})")
    private val generation = Regex("[1-9][0-9]{0,19}")
    private fun integral(value: Any?): Long = when (value) {
        is Int -> value.toLong()
        is Long -> value
        is Double -> value.takeIf { it.isFinite() && it >= 0 && it <= 9_007_199_254_740_991.0 &&
            it == it.toLong().toDouble() }?.toLong()
        else -> null
    } ?: error("Invalid integer field.")

    fun parse(response: Map<*, *>, now: Long): PrivateDebugBuild? {
        if (response["status"] == "empty") {
            require(response.keys == setOf("status"))
            return null
        }
        require(response["status"] == "available" && integral(response["chunkBytes"]) == CHUNK_BYTES.toLong())
        require(response.keys == setOf("status", "chunkBytes", "build"))
        val m = response["build"] as? Map<*, *> ?: error("Missing build.")
        require(m.keys == setOf("schema","channel","platform","architecture","version","versionCode",
            "commit","name","size","sha256","generation","createdAt","expiresAt"))
        require(m["schema"] == "CD-DEBUG-1" && m["channel"] == "debug" &&
            m["platform"] == "android" && m["architecture"] == "universal" && m["name"] == NAME)
        val v = m["version"] as? String ?: error("Missing version.")
        val c = m["commit"] as? String ?: error("Missing commit.")
        val hash = m["sha256"] as? String ?: error("Missing digest.")
        val g = m["generation"] as? String ?: error("Missing generation.")
        val size = integral(m["size"])
        val code = integral(m["versionCode"])
        val created = integral(m["createdAt"])
        val expires = integral(m["expiresAt"])
        require(version.matches(v) && hex40.matches(c) && hex64.matches(hash) && generation.matches(g))
        require(size in 1..CamaroDiagReleaseAssetPolicy.MAX_APK_BYTES && code in 1..2_100_000_000L)
        require(created > 0 && created <= now && expires > now &&
            expires - created in 1..(30L * 86400))
        return PrivateDebugBuild(v,code,c,size,hash,g,created,expires)
    }

    fun chunk(response: Map<*, *>, build: PrivateDebugBuild, offset: Long): String {
        require(offset >= 0 && offset < build.size && offset % CHUNK_BYTES == 0L)
        val count = minOf(CHUNK_BYTES.toLong(), build.size - offset)
        require(response.keys == setOf("offset","length","generation","data","complete"))
        require(integral(response["offset"]) == offset && integral(response["length"]) == count &&
            response["generation"] == build.generation && response["complete"] == (offset + count == build.size))
        val data = response["data"] as? String ?: error("Missing private chunk.")
        require(data.length.toLong() == ((count + 2) / 3) * 4)
        return data
    }
}
