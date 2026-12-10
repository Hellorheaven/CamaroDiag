package com.camarodiag.gen5.ui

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
    private val tag = "connector-prototype-v0.1.0-b48e4143b5"
    private val name = CamaroDiagFirmwareBenchPolicy.ASCII_IMAGE
    private val url = "https://github.com/Hellorheaven/CamaroDiag/releases/download/$tag/$name"
    private val bytes = "bench-only".toByteArray()
    private val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        .joinToString("") { "%02x".format(it.toInt() and 255) }
    private fun image() = CamaroDiagFirmwareBenchPolicy.select(
        tag, sourceSha, true, false, name, url, bytes.size.toLong(), "sha256:$digest"
    )!!

    @Test fun acceptsOnlyExpectedOfficialImage() {
        assertNotNull(image())
        assertEquals(sourceSha, image().sourceSha)
        assertNull(CamaroDiagFirmwareBenchPolicy.select(
            tag, sourceSha, false, false, name, url, 10, "sha256:$digest"))
        assertNull(CamaroDiagFirmwareBenchPolicy.select(
            tag, sourceSha, true, true, name, url, 10, "sha256:$digest"))
        assertNull(CamaroDiagFirmwareBenchPolicy.select(
            tag, "0".repeat(40), true, false, name, url, 10, "sha256:$digest"))
        assertNull(CamaroDiagFirmwareBenchPolicy.select(
            tag, sourceSha, true, false, name, url.replace("github.com", "evil.example"),
            10, "sha256:$digest"))
        assertNull(CamaroDiagFirmwareBenchPolicy.select(
            tag, sourceSha, true, false, "ecu-flash.bin", url, 10, "sha256:$digest"))
        assertNull(CamaroDiagFirmwareBenchPolicy.select(
            tag, sourceSha, true, false, name, url,
            CamaroDiagFirmwareBenchPolicy.MAX_IMAGE_BYTES + 1, "sha256:$digest"))
        assertNull(CamaroDiagFirmwareBenchPolicy.select(
            tag, sourceSha, true, false, name, url, 10, "sha256:0"))
    }

    @Test fun binaryVariantMustMatchExactOfficialAssetAndRelease() {
        val binary = CamaroDiagFirmwareBenchPolicy.BINARY_IMAGE
        val binaryUrl = "https://github.com/Hellorheaven/CamaroDiag/releases/download/$tag/$binary"
        val selected = CamaroDiagFirmwareBenchPolicy.select(
            tag, sourceSha, true, false, binary, binaryUrl, bytes.size.toLong(), "sha256:$digest"
        )
        assertNotNull(selected)
        assertEquals(binary, selected!!.assetName)
        assertNull(CamaroDiagFirmwareBenchPolicy.select(
            tag, sourceSha, true, false, binary, url, bytes.size.toLong(), "sha256:$digest"
        ))
        assertNull(CamaroDiagFirmwareBenchPolicy.select(
            tag, sourceSha, true, false, binary, binaryUrl + "?other", bytes.size.toLong(), "sha256:$digest"
        ))
        assertEquals(bytes.size.toLong(), CamaroDiagFirmwareBenchPolicy.verifyCopy(
            bytes.inputStream(), ByteArrayOutputStream(), selected
        ))
    }

    @Test fun historicalBinaryRemainsVerifiableButCannotUseNewAssetUrl() {
        val old = CamaroDiagFirmwareBenchPolicy.LEGACY_BINARY_IMAGE
        val oldUrl = "https://github.com/Hellorheaven/CamaroDiag/releases/download/$tag/$old"
        assertNotNull(CamaroDiagFirmwareBenchPolicy.select(
            tag, sourceSha, true, false, old, oldUrl, bytes.size.toLong(), "sha256:$digest"))
        assertNull(CamaroDiagFirmwareBenchPolicy.select(
            tag, sourceSha, true, false, CamaroDiagFirmwareBenchPolicy.BINARY_IMAGE,
            oldUrl, bytes.size.toLong(), "sha256:$digest"))
    }

    @Test fun unifiedReleaseAcceptsOnlyOfficialBinary() {
        val unified = "v2.1.0"
        val binary = CamaroDiagFirmwareBenchPolicy.BINARY_IMAGE
        val official = "https://github.com/Hellorheaven/CamaroDiag/releases/download/$unified/$binary"
        assertNotNull(CamaroDiagFirmwareBenchPolicy.select(
            unified, sourceSha, false, false, binary, official, 2000, "sha256:$digest"))
        assertNull(CamaroDiagFirmwareBenchPolicy.select(
            unified, sourceSha, true, false, binary, official, 2000, "sha256:$digest"))
        assertNull(CamaroDiagFirmwareBenchPolicy.select(
            unified, sourceSha, false, true, binary, official, 2000, "sha256:$digest"))
        assertNull(CamaroDiagFirmwareBenchPolicy.select(
            unified, sourceSha, false, false, name,
            "https://github.com/Hellorheaven/CamaroDiag/releases/download/$unified/$name", 2000, "sha256:$digest"))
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
