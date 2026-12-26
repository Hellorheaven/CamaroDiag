package com.camarodiag.gen5.ui

import com.camarodiag.gen5.BuildConfig
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CamaroDiagFirmwareBenchDownloadsTest {
    private val sourceSha = "b48e4143b58cb2a3f0d8015589601aa400c8f9a2"
    private val tag = "v" + BuildConfig.VERSION_NAME
    private val name = CamaroDiagFirmwareBenchPolicy.BINARY_IMAGE
    private val url = "https://github.com/Hellorheaven/CamaroDiag/releases/download/$tag/$name"
    private val bytes = "bench-only".toByteArray()
    private val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        .joinToString("") { "%02x".format(it.toInt() and 255) }
    private fun image() = CamaroDiagFirmwareBenchPolicy.select(
        tag, sourceSha, false, false, name, url, bytes.size.toLong(), "sha256:$digest"
    )!!

    @Test fun acceptsOnlyTheExactInstalledProductReleaseAndOfficialImage() {
        assertNotNull(image())
        assertEquals(sourceSha, image().sourceSha)
        assertNull(CamaroDiagFirmwareBenchPolicy.select(
            tag, sourceSha, true, false, name, url, 10, "sha256:$digest"))
        assertNull(CamaroDiagFirmwareBenchPolicy.select(
            tag, sourceSha, false, true, name, url, 10, "sha256:$digest"))
        assertNull(CamaroDiagFirmwareBenchPolicy.select(
            "v2.1.3", sourceSha, false, false, name,
            url.replace(tag, "v2.1.3"), 10, "sha256:$digest"))
        assertNull(CamaroDiagFirmwareBenchPolicy.select(
            tag, "0".repeat(40), false, false, name, url, 10, "sha256:$digest"))
        assertNull(CamaroDiagFirmwareBenchPolicy.select(
            tag, sourceSha, false, false, name, url.replace("github.com", "evil.example"),
            10, "sha256:$digest"))
        assertNull(CamaroDiagFirmwareBenchPolicy.select(
            tag, sourceSha, false, false, "ecu-flash.bin", url, 10, "sha256:$digest"))
        assertNull(CamaroDiagFirmwareBenchPolicy.select(
            tag, sourceSha, false, false, name, url,
            CamaroDiagFirmwareBenchPolicy.MAX_IMAGE_BYTES + 1, "sha256:$digest"))
        assertNull(CamaroDiagFirmwareBenchPolicy.select(
            tag, sourceSha, false, false, name, url, 10, "sha256:0"))
    }

    @Test fun legacyFirmwareNamesAndPrototypeTagsAreNotSelectableForThisProductVersion() {
        val oldTag = "connector-prototype-v0.1.0-b48e4143b5"
        val oldName = "CamaroDiagConnectors-esp32s3-binary-discovery-0.1.0-firmware.bin"
        val oldUrl = "https://github.com/Hellorheaven/CamaroDiag/releases/download/$oldTag/$oldName"
        assertNull(CamaroDiagFirmwareBenchPolicy.select(
            oldTag, sourceSha, true, false, oldName, oldUrl, bytes.size.toLong(), "sha256:$digest"))
        assertNull(CamaroDiagFirmwareBenchPolicy.select(
            tag, sourceSha, false, false, oldName,
            "https://github.com/Hellorheaven/CamaroDiag/releases/download/$tag/$oldName",
            bytes.size.toLong(), "sha256:$digest"))
    }

    @Test fun copyAcceptsOnlyExactContentSizeAndDigest() {
        val out = ByteArrayOutputStream()
        assertEquals(bytes.size.toLong(),
            CamaroDiagFirmwareBenchPolicy.verifyCopy(bytes.inputStream(), out, image()))
        assertTrue(out.toByteArray().contentEquals(bytes))
        assertTrue(runCatching {
            CamaroDiagFirmwareBenchPolicy.verifyCopy(
                (bytes + byteArrayOf(1)).inputStream(), ByteArrayOutputStream(), image()
            )
        }.isFailure)
        assertTrue(runCatching {
            CamaroDiagFirmwareBenchPolicy.verifyCopy(
                bytes.dropLast(1).toByteArray().inputStream(), ByteArrayOutputStream(), image()
            )
        }.isFailure)
        val different = bytes.clone()
        different[0] = (different[0] + 1).toByte()
        assertFalse(different.contentEquals(bytes))
        assertTrue(runCatching {
            CamaroDiagFirmwareBenchPolicy.verifyCopy(
                different.inputStream(), ByteArrayOutputStream(), image()
            )
        }.isFailure)
    }
}
