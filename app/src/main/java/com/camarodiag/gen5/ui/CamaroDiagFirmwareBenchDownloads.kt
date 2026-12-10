package com.camarodiag.gen5.ui

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Bench-only firmware distribution. HTTPS GitHub release digests protect transport
 * integrity, NOT publisher authenticity or an ESP32-S3 USB device identity.
 * No device writes or flash operations are exposed by this class.
 */
internal data class CamaroDiagBenchFirmwareImage(
    val tag: String,
    val sourceSha: String,
    val assetName: String,
    val downloadUrl: String,
    val expectedSize: Long,
    val sha256: String
)

internal object CamaroDiagFirmwareBenchPolicy {
    const val ASCII_IMAGE = "CamaroDiagConnectors-esp32s3-0.1.0-firmware.bin"
    const val BINARY_IMAGE = "CamaroDiag-Connecteur-firmware.bin"
    const val LEGACY_BINARY_IMAGE = "CamaroDiagConnectors-esp32s3-binary-discovery-0.1.0-firmware.bin"
    const val MAX_IMAGE_BYTES = 16L * 1024 * 1024
    private const val downloadPrefix =
        "https://github.com/Hellorheaven/CamaroDiag/releases/download/"
    private val tagPattern = Regex("""connector-prototype-v0\.1\.0-[0-9a-f]{10}""")
    private val releaseTagPattern = Regex("""v(?:[2-9]|[1-9][0-9]+)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)""")
    private val shaPattern = Regex("[0-9a-f]{40}")
    private val digestPattern = Regex("sha256:[0-9a-f]{64}")

    fun select(
        tag: String, sourceSha: String, prerelease: Boolean, draft: Boolean,
        assetName: String, url: String, size: Long, digest: String
    ): CamaroDiagBenchFirmwareImage? {
        val historical = prerelease && tagPattern.matches(tag) &&
            tag.endsWith(sourceSha.take(10)) && assetName in setOf(ASCII_IMAGE, BINARY_IMAGE, LEGACY_BINARY_IMAGE)
        val unified = !prerelease && releaseTagPattern.matches(tag) && assetName == BINARY_IMAGE
        if (draft || !(historical || unified) || !shaPattern.matches(sourceSha) ||
            size !in 1..MAX_IMAGE_BYTES || !digestPattern.matches(digest) ||
            url != downloadPrefix + tag + "/" + assetName
        ) return null
        return CamaroDiagBenchFirmwareImage(
            tag, sourceSha, assetName, url, size, digest.removePrefix("sha256:")
        )
    }

    /**
     * Reject empty, truncated, oversized or corrupted images.
     * The caller must delete partially written output when validation throws.
     */
    fun verifyCopy(input: InputStream, output: OutputStream, image: CamaroDiagBenchFirmwareImage): Long {
        require(image.expectedSize in 1..MAX_IMAGE_BYTES)
        require(Regex("[0-9a-f]{64}").matches(image.sha256))
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(32 * 1024)
        var count = 0L
        while (true) {
            val bytes = input.read(buffer)
            if (bytes == -1) break
            if (bytes <= 0) throw IOException("Firmware download stalled")
            if (bytes.toLong() > image.expectedSize - count)
                throw IOException("Firmware image exceeds declared size")
            digest.update(buffer, 0, bytes)
            output.write(buffer, 0, bytes)
            count += bytes
        }
        if (count != image.expectedSize) throw IOException("Incomplete firmware image")
        val hex = "0123456789abcdef"
        val calculated = buildString(64) {
            for (byte in digest.digest()) {
                append(hex[(byte.toInt() ushr 4) and 15])
                append(hex[byte.toInt() and 15])
            }
        }
        if (!MessageDigest.isEqual(calculated.toByteArray(Charsets.US_ASCII),
                image.sha256.toByteArray(Charsets.US_ASCII)))
            throw IOException("Firmware SHA-256 mismatch")
        return count
    }
}

internal object CamaroDiagFirmwareBenchDownloads {
    private const val RELEASES_API =
        "https://api.github.com/repos/Hellorheaven/CamaroDiag/releases?per_page=20"
    private const val METADATA_MAX = 1024L * 1024L

    /** Unified releases and historical bench releases share the verified download path. */
    suspend fun latestBenchImage(assetName: String? = null): CamaroDiagBenchFirmwareImage? = withContext(Dispatchers.IO) {
        require(assetName == null || assetName in setOf(CamaroDiagFirmwareBenchPolicy.ASCII_IMAGE,
            CamaroDiagFirmwareBenchPolicy.BINARY_IMAGE, CamaroDiagFirmwareBenchPolicy.LEGACY_BINARY_IMAGE))
        val conn = URL(RELEASES_API).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 15_000
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.setRequestProperty("User-Agent", "CamaroDiag-Firmware-Bench")
        try {
            if (conn.responseCode != HttpURLConnection.HTTP_OK)
                throw IOException("Cannot fetch official firmware releases")
            val data = java.io.ByteArrayOutputStream().use { out ->
                conn.inputStream.use { input ->
                    CamaroDiagReleaseAssetPolicy.copyBounded(input, out, METADATA_MAX)
                }
                out.toString(Charsets.UTF_8.name())
            }
            val releases = JSONArray(data)
            for (i in 0 until releases.length()) {
                val release = releases.optJSONObject(i) ?: continue
                val assets = release.optJSONArray("assets") ?: continue
                for (name in listOf(CamaroDiagFirmwareBenchPolicy.BINARY_IMAGE,
                                    CamaroDiagFirmwareBenchPolicy.LEGACY_BINARY_IMAGE,
                                    CamaroDiagFirmwareBenchPolicy.ASCII_IMAGE)) {
                    if (assetName != null && assetName != name &&
                        !(assetName == CamaroDiagFirmwareBenchPolicy.BINARY_IMAGE &&
                            name == CamaroDiagFirmwareBenchPolicy.LEGACY_BINARY_IMAGE)) continue
                    for (j in 0 until assets.length()) {
                        val asset = assets.optJSONObject(j) ?: continue
                        if (asset.optString("name") != name) continue
                        val candidate = CamaroDiagFirmwareBenchPolicy.select(
                            release.optString("tag_name"),
                            release.optString("target_commitish"),
                            release.optBoolean("prerelease"), release.optBoolean("draft"),
                            name, asset.optString("browser_download_url"),
                            asset.optLong("size"), asset.optString("digest")
                        )
                        if (candidate != null) return@withContext candidate
                    }
                }
            }
            null
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Verified SHA-256 and exact-size download to app-private cache ONLY.
     * The USB maintenance path rechecks this SHA-256 on its immutable image
     * snapshot, then verifies the bytes written to the ESP32-S3 OTA partition.
     */
    suspend fun stageBenchImage(context: Context, image: CamaroDiagBenchFirmwareImage): File =
        withContext(Dispatchers.IO) {
            require(CamaroDiagFirmwareBenchPolicy.select(
                image.tag, image.sourceSha, image.tag.startsWith("connector-prototype-"), false, image.assetName,
                image.downloadUrl, image.expectedSize, "sha256:" + image.sha256
            ) == image) { "Unsupported firmware release metadata" }
            val dir = File(context.cacheDir, "connector-firmware-bench")
            check(dir.isDirectory || dir.mkdirs()) { "Cannot allocate firmware cache" }
            val partial = File.createTempFile("firmware-", ".part", dir)
            val destination = File(dir, image.tag + "-" + image.assetName)
            val conn = URL(image.downloadUrl).openConnection() as HttpURLConnection
            conn.connectTimeout = 15_000
            conn.readTimeout = 20_000
            conn.setRequestProperty("User-Agent", "CamaroDiag-Firmware-Bench")
            try {
                if (conn.responseCode != HttpURLConnection.HTTP_OK)
                    throw IOException("Firmware image download failed")
                val declaredLength = conn.contentLengthLong
                if (declaredLength >= 0 && declaredLength != image.expectedSize)
                    throw IOException("Firmware image size differs from release metadata")
                conn.inputStream.use { input ->
                    partial.outputStream().use { out ->
                        CamaroDiagFirmwareBenchPolicy.verifyCopy(input, out, image)
                    }
                }
                // Never replace the last good file until the new one has been verified.
                java.nio.file.Files.move(partial.toPath(), destination.toPath(),
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
                destination
            } finally {
                partial.delete()
                conn.disconnect()
            }
        }
}
