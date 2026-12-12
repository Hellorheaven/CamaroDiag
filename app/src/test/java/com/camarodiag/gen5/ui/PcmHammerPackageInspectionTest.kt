package com.camarodiag.gen5.ui

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.concurrent.CancellationException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class PcmHammerPackageInspectionTest {
    private val payload = byteArrayOf(1,2,3,4)
    private fun hash(bytes: ByteArray) = MessageDigest.getInstance("SHA-256")
        .digest(bytes).joinToString("") { "%02x".format(it.toInt() and 255) }
    private fun image() = JSONObject().put("target","main").put("file","main.bin")
        .put("size",payload.size).put("sha256",hash(payload)).put("osid",12612345)
    private fun reference() = JSONObject().put("target","slave-calibration")
        .put("file","12654321.bin").put("partNumber",12654321)
    private fun manifest(vararg images: JSONObject): JSONObject = JSONObject()
        .put("format","pcmhammer/package").put("formatVersion",1)
        .put("vehicle",JSONObject().put("vin","2G1FA1E3XC0000001"))
        .put("controllers",JSONArray().put(JSONObject().put("id",1)
            .put("moduleType","E39").put("images",JSONArray(images.toList()))))
    private fun zip(manifest: JSONObject, members: Map<String,ByteArray>): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { archive ->
            // The manifest is intentionally not the first member.
            for ((name,data) in members + ("manifest.json" to manifest.toString().toByteArray())) {
                archive.putNextEntry(ZipEntry(name))
                archive.write(data)
                archive.closeEntry()
            }
        }
        return output.toByteArray()
    }

    @Test fun distinguishesEmbeddedImagesFromUnresolvedReferences() {
        val report = PcmHammerPackageInspection.inspect(zip(manifest(image(), reference()),
            mapOf("1/main.bin" to payload,"readme.txt" to byteArrayOf(65))))
        assertEquals("2G1FA1E3XC0000001",report.declaredVin)
        assertEquals(1,report.embeddedCount)
        assertEquals(1,report.unresolvedReferences)
        assertEquals(4L,report.verifiedBytes)
        assertEquals(12612345L,report.images.first().osid)
        assertEquals("E39",report.images.first().moduleType)
        assertEquals(12654321L,report.images.last().partNumber)
        assertFalse(report.hardwareProvenanceVerified)
        assertFalse(report.restoreAuthorized)
    }

    @Test fun rejectsAlteredOrMissingEmbeddedImagesAndUnlistedFiles() {
        for (members in listOf(
            emptyMap(),
            mapOf("1/main.bin" to byteArrayOf(4,3,2,1)),
            mapOf("1/main.bin" to byteArrayOf(1,2)),
            mapOf("1/main.bin" to payload,"1/extra.bin" to payload),
            mapOf("1/main.bin" to payload,"../escape.bin" to payload),
            mapOf("1/main.bin" to payload,"1/MAIN.BIN" to payload)
        )) {
            assertThrows(IllegalArgumentException::class.java) {
                PcmHammerPackageInspection.inspect(zip(manifest(image()),members))
            }
        }
    }

    @Test fun refusesInvalidManifestFieldsAndReferencesWithUndeclaredContent() {
        val cases = listOf(
            manifest(image()).put("formatVersion",2),
            manifest(image()).put("formatVersion","1"),
            manifest(image().put("size","4")),
            manifest(image().put("sha256","bad")),
            manifest(image(),image()),
            manifest(image().put("file","../main.bin")),
            manifest(image(),reference().put("file","main.bin"))
        )
        for (case in cases) assertThrows(IllegalArgumentException::class.java) {
            PcmHammerPackageInspection.inspect(zip(case,mapOf("1/main.bin" to payload)))
        }
        assertThrows(IllegalArgumentException::class.java) {
            PcmHammerPackageInspection.inspect(zip(manifest(reference()),
                mapOf("1/12654321.bin" to payload)))
        }
    }

    @Test fun extractsAndArchivesOnlyUniqueMatchingE39MainImage() {
        val vin = "2G1FA1E3XC0000001"
        val bytes = zip(manifest(image(), reference()), mapOf("1/main.bin" to payload))
        val extracted = PcmHammerPackageInspection.extractLfxMain(bytes, vin)
        assertArrayEquals(payload, extracted.bytes)
        assertEquals(hash(payload), extracted.image.sha256)
        val root = java.nio.file.Files.createTempDirectory("flexfuel-phz-test").toFile()
        try {
            val store = FlexFuelArchiveStore(root)
            val scope = FlexFuelArchiveStore.Scope("test-owner", "test-vehicle")
            val entry = store.importPhzMain(scope, FlexFuelArchiveStore.Role.REFERENCE,
                vin, bytes.inputStream()) {}
            assertEquals(hash(payload), entry.sha256)
            assertEquals(payload.size.toLong(), entry.size)
            assertEquals(listOf(entry), store.list(scope))
            assertThrows(IllegalArgumentException::class.java) {
                store.importPhzMain(scope, FlexFuelArchiveStore.Role.E85,
                    "2G1FA1E3XC0000002", bytes.inputStream()) {}
            }
            assertEquals(listOf(entry), store.list(scope))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun rejectsMissingForeignOrAmbiguousMainImages() {
        val vin = "2G1FA1E3XC0000001"
        val file = mapOf("1/main.bin" to payload)
        val missingVin = manifest(image()).also { it.remove("vehicle") }
        val foreignModule = manifest(image()).also {
            it.getJSONArray("controllers").getJSONObject(0).put("moduleType", "E38")
        }
        val ambiguous = manifest(image()).also {
            it.getJSONArray("controllers").put(JSONObject().put("id",2)
                .put("moduleType","E39A").put("images",JSONArray().put(image())))
        }
        val unresolved = manifest(reference().put("target","main"))
        for ((description, members) in listOf(
            missingVin to file, foreignModule to file,
            ambiguous to (file + ("2/main.bin" to payload)), unresolved to emptyMap()
        )) assertThrows(IllegalArgumentException::class.java) {
            PcmHammerPackageInspection.extractLfxMain(zip(description, members), vin)
        }
    }

    @Test fun rejectsNonCamaroEvenWhenManifestVinMatches() {
        val otherVin = "1HGFA1E3XC0000001"
        val description = manifest(image()).put("vehicle",JSONObject().put("vin",otherVin))
        val bytes = zip(description,mapOf("1/main.bin" to payload))
        assertEquals(otherVin,PcmHammerPackageInspection.inspect(bytes).declaredVin)
        assertThrows(IllegalArgumentException::class.java) {
            PcmHammerPackageInspection.extractLfxMain(bytes,otherVin)
        }
    }

    @Test fun cancellationInterruptsReadOnlyInspection() {
        var calls = 0
        assertThrows(CancellationException::class.java) {
            PcmHammerPackageInspection.inspect(zip(manifest(image()),mapOf("1/main.bin" to payload))) {
                if (++calls == 3) throw CancellationException("Import superseded")
            }
        }
    }
}
