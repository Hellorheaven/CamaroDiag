package com.camarodiag.gen5.ui

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class DebugArchiveVerifierTest {
    @get:Rule val temp = TemporaryFolder()
    private val payload = byteArrayOf(1, 2, 3, 4, 5)

    private fun archive(vararg entries: Pair<String, ByteArray>): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            entries.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return output.toByteArray()
    }

    private fun sha(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(bytes).joinToString("") { "%02x".format(java.util.Locale.ROOT, it.toInt() and 255) }

    @Test fun verifiedSingleApkIsExtractedWithoutRetainingTheZip() {
        val bytes = archive(DebugArchiveVerifier.APK_NAME to payload)
        val zip = temp.newFile()
        val apk = temp.newFile()
        DebugArchiveVerifier.extract(bytes.inputStream(), sha(bytes), zip, apk)
        assertArrayEquals(payload, apk.readBytes())
        assertFalse(zip.exists())
    }

    @Test fun progressReportsActualBytesInEachPhase() {
        val bytes = archive(DebugArchiveVerifier.APK_NAME to payload)
        val zip = temp.newFile()
        val apk = temp.newFile()
        val progress = mutableListOf<DebugArchiveVerifier.Progress>()
        DebugArchiveVerifier.extract(bytes.inputStream(), sha(bytes), zip, apk,
            onProgress = { progress += it })
        val archiveProgress = progress.filter { it.phase == DebugArchiveVerifier.Phase.ARCHIVE }
        val apkProgress = progress.filter { it.phase == DebugArchiveVerifier.Phase.APK }
        assertTrue(archiveProgress.first().bytes == 0L)
        assertTrue(archiveProgress.last().bytes == bytes.size.toLong())
        assertTrue(apkProgress.first().bytes == 0L)
        assertTrue(apkProgress.last().bytes == payload.size.toLong())
        assertTrue(progress.indexOf(archiveProgress.last()) < progress.indexOf(apkProgress.first()))
        assertArrayEquals(payload, apk.readBytes())
        assertFalse(zip.exists())
    }

    @Test fun cancellationInEitherPhaseDeletesBothTemporaryFiles() {
        val bytes = archive(DebugArchiveVerifier.APK_NAME to payload)
        for (phase in DebugArchiveVerifier.Phase.entries) {
            val zip = temp.newFile()
            val apk = temp.newFile()
            val failure = runCatching {
                DebugArchiveVerifier.extract(bytes.inputStream(), sha(bytes), zip, apk,
                    onProgress = {
                        if (it.phase == phase && it.bytes > 0)
                            throw java.util.concurrent.CancellationException("test cancellation")
                    })
            }.exceptionOrNull()
            assertTrue(failure is java.util.concurrent.CancellationException)
            assertFalse(apk.exists())
            assertFalse(zip.exists())
        }
    }

    @Test fun changedArchiveNeverProducesAnApk() {
        val bytes = archive(DebugArchiveVerifier.APK_NAME to payload)
        assertRejected(bytes, "0".repeat(64))
    }

    @Test fun wrongNameAndPathTraversalAreRejectedEvenWithMatchingDigest() {
        for (name in listOf("CamaroDiag-release.apk", "../CamaroDiag-debug.apk",
            "nested/CamaroDiag-debug.apk", "other.apk")) {
            val bytes = archive(name to payload)
            assertRejected(bytes, sha(bytes))
        }
    }

    @Test fun multipleEntriesCannotBeInstalledEvenWithMatchingDigest() {
        val bytes = archive(DebugArchiveVerifier.APK_NAME to payload, "extra.txt" to payload)
        assertRejected(bytes, sha(bytes))
    }

    @Test fun decompressionLimitAppliesIndependentlyOfCompressedArchiveSize() {
        val bytes = archive(DebugArchiveVerifier.APK_NAME to ByteArray(4096))
        assertTrue(bytes.size < 1024)
        assertRejected(bytes, sha(bytes), max = 1024)
    }

    @Test fun compressedArchiveSizeIsBoundedAndTruncationFails() {
        val bytes = archive(DebugArchiveVerifier.APK_NAME to payload)
        assertRejected(bytes, sha(bytes), max = 16)
        val truncated = bytes.copyOf(bytes.size / 2)
        assertRejected(truncated, sha(truncated))
    }

    private fun assertRejected(bytes: ByteArray, digest: String,
        max: Long = DebugArchiveVerifier.MAX_ARCHIVE_BYTES) {
        val zip = temp.newFile()
        val apk = temp.newFile()
        assertTrue(runCatching {
            DebugArchiveVerifier.extract(bytes.inputStream(), digest, zip, apk, max)
        }.isFailure)
        assertFalse(apk.exists())
        assertFalse(zip.exists())
    }
}
