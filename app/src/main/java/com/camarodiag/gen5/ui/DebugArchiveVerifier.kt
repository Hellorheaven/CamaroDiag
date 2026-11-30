package com.camarodiag.gen5.ui

import java.io.File
import java.io.InputStream
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.zip.ZipFile

/** Only the APK in a specific, verified GitHub Actions archive can be staged. */
internal object DebugArchiveVerifier {
    const val APK_NAME = "CamaroDiag-debug.apk"
    const val MAX_ARCHIVE_BYTES = 512L * 1024L * 1024L
    enum class Phase { ARCHIVE, APK }
    data class Progress(val phase: Phase, val bytes: Long)

    /**
     * The archive hash comes from the official GitHub artifact API, never from
     * the imported file. No archive entry is used as a filesystem path.
     * Caller owns the scratch archive and fresh output file.
     */
    fun extract(
        input: InputStream,
        expectedSha256: String,
        scratchZip: File,
        outputApk: File,
        maxBytes: Long = MAX_ARCHIVE_BYTES,
        onProgress: (Progress) -> Unit = {}
    ) {
        require(expectedSha256.matches(Regex("[0-9a-f]{64}")))
        require(maxBytes in 1..MAX_ARCHIVE_BYTES)
        require(scratchZip.canonicalFile != outputApk.canonicalFile)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            val measured = DigestInputStream(input, digest)
            scratchZip.outputStream().use { output ->
                CamaroDiagReleaseAssetPolicy.copyBounded(measured, output, maxBytes) {
                    onProgress(Progress(Phase.ARCHIVE, it))
                }
            }
            val expected = expectedSha256.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
            check(MessageDigest.isEqual(expected, digest.digest())) { "Debug archive digest mismatch" }
            ZipFile(scratchZip).use { zip ->
                check(zip.size() == 1) { "Expected exactly one Debug APK" }
                val apk = zip.entries().nextElement()
                check(!apk.isDirectory && apk.name == APK_NAME && apk.size in 1..maxBytes) {
                    "Unexpected Debug archive entry"
                }
                val count = zip.getInputStream(apk).use { source ->
                    outputApk.outputStream().use { destination ->
                        CamaroDiagReleaseAssetPolicy.copyBounded(source, destination, maxBytes) {
                            onProgress(Progress(Phase.APK, it))
                        }
                    }
                }
                check(count == apk.size) { "Debug APK length mismatch" }
            }
        } catch (failure: Throwable) {
            outputApk.delete()
            throw failure
        } finally {
            scratchZip.delete()
        }
    }
}
