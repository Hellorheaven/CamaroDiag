package com.camarodiag.gen5.ui

import com.camarodiag.gen5.data.obd.EcuBackupBinaryCorrelation
import com.camarodiag.gen5.data.obd.EcuBackupCoverage
import com.camarodiag.gen5.data.obd.EcuPhysicalBackupInspection
import java.security.MessageDigest
import org.junit.Assert.*
import org.junit.Test

class FlexFuelRecoveryReceiptTest {
    @Test fun exportReinspectsOriginalSelectionAndRespectsCancellation() {
        val model = java.io.File("src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt").readText()
        val archive = model.substringAfter("internal fun runFlexFuelArchive(")
            .substringBefore("internal fun refreshFlexFuelArchive(")
        assertTrue(archive.contains("job.ensureActive()"))
        assertTrue(archive.contains("archiveContextCurrent(token)"))
        val compare = model.substringAfter("internal fun correlateFlexFuelArchive(")
            .substringBefore("internal fun deleteFlexFuelArchive(")
        assertTrue(compare.contains("_flexFuelArchive.value.recovery !== expectedReceipt"))
        val inspect = compare.indexOf("PhysicalRecoveryFolder.inspect(")
        val same = compare.indexOf("requireSameVerifiedEvidence(report, fresh)")
        val match = compare.indexOf("outcome.result == expectedReceipt.result")
        val write = compare.indexOf("CamaroDiagExportStorage.write(")
        assertTrue(inspect >= 0 && same > inspect && match > same && write > match)
        assertTrue(compare.contains("beforePublish = ::verifyCurrent"))
        val ui = java.io.File("src/main/java/com/camarodiag/gen5/ui/FlexFuelArchivePanel.kt").readText()
        assertTrue(ui.contains("R.string.flexfuel_recovery_receipt_saved"))
        assertTrue(ui.contains("expectedReceipt = outcome"))
    }

    @Test fun receiptDistinguishesComparedBytesFromAuthorizationAndExcludesPersonalFields() {
        val bytes = byteArrayOf(1, 2, 3)
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it.toInt() and 255) }
        val region = EcuBackupCoverage.Region.CALIBRATION
        val sector = EcuPhysicalBackupInspection.Sector(region, 100, 3, hash)
        val report = EcuPhysicalBackupInspection.Report(true, 1, listOf(sector), 3, "",
            snapshotSha256 = "a".repeat(64), journalSha256 = "b".repeat(64))
        val entry = FlexFuelArchiveStore.Entry(FlexFuelArchiveStore.Role.REFERENCE, hash, 3)
        val result = EcuBackupBinaryCorrelation.compare(bytes, 100, region, report)
        val outcome = FlexFuelArchiveOutcome.Recovery(entry, result)
        val json = FlexFuelRecoveryReceipt.encode(outcome, report, 123)
        assertEquals(hash, result.imageSha256)
        assertEquals(report.journalSha256, result.journalSha256)
        assertThrows(IllegalArgumentException::class.java) {
            FlexFuelRecoveryReceipt.encode(outcome.copy(entry = entry.copy(sha256 = "d".repeat(64))), report, 123)
        }
        assertThrows(IllegalArgumentException::class.java) {
            FlexFuelRecoveryReceipt.encode(outcome, report.copy(journalSha256 = "e".repeat(64)), 123)
        }
        assertEquals(hash, json.getString("imageSha256"))
        assertEquals(3L, json.getLong("matchedBytes"))
        assertEquals(0L, json.getLong("untestedImageBytes"))
        assertTrue(json.getBoolean("entireImageMatchesInspectedBytes"))
        for (key in listOf("restoreAuthorized", "oemMemoryMapVerified", "physicalProgrammingVerified",
            "flexFuelActivationVerified")) assertFalse(json.getBoolean(key))
        for (key in listOf("vin", "owner", "account", "sourcePath")) assertFalse(json.has(key))
        assertEquals("MATCH", json.getJSONArray("sectors").getJSONObject(0).getString("status"))
        assertThrows(IllegalArgumentException::class.java) {
            FlexFuelRecoveryReceipt.encode(outcome, report.copy(snapshotSha256 = "c".repeat(64)), 123)
        }
    }

    @Test fun refusesCoverageClaimsForPartialOrOutsideSectors() {
        val bytes = byteArrayOf(1, 2, 3)
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it.toInt() and 255) }
        val region = EcuBackupCoverage.Region.CALIBRATION
        val sector = EcuPhysicalBackupInspection.Sector(region, 100, 3, hash)
        val report = EcuPhysicalBackupInspection.Report(true, 1, listOf(sector), 3, "",
            snapshotSha256 = "a".repeat(64), journalSha256 = "b".repeat(64))
        val partial = EcuBackupBinaryCorrelation.compare(bytes, 101, region, report)
        val entry = FlexFuelArchiveStore.Entry(FlexFuelArchiveStore.Role.REFERENCE, partial.imageSha256, 3)
        val outcome = FlexFuelArchiveOutcome.Recovery(entry, partial)
        val json = FlexFuelRecoveryReceipt.encode(outcome, report, 123)
        assertEquals(0L, json.getLong("matchedBytes"))
        assertEquals(3L, json.getLong("untestedImageBytes"))
        assertFalse(json.getBoolean("entireImageMatchesInspectedBytes"))
        for (status in listOf(EcuBackupBinaryCorrelation.Status.MATCH,
            EcuBackupBinaryCorrelation.Status.DIFFERENT, EcuBackupBinaryCorrelation.Status.OUTSIDE_IMAGE)) {
            val forged = partial.copy(rows = listOf(EcuBackupBinaryCorrelation.Row(sector, status)))
            assertThrows(IllegalArgumentException::class.java) {
                FlexFuelRecoveryReceipt.encode(outcome.copy(result = forged), report, 123)
            }
        }
        assertThrows(IllegalArgumentException::class.java) {
            FlexFuelRecoveryReceipt.encode(outcome.copy(result = partial.copy(baseAddress = Long.MAX_VALUE)), report, 123)
        }
    }
}
