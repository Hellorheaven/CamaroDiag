package com.camarodiag.gen5.ui

import com.camarodiag.gen5.data.obd.EcuBackupBinaryCorrelation
import com.camarodiag.gen5.data.obd.EcuBackupCoverage
import com.camarodiag.gen5.data.obd.EcuPhysicalBackupInspection
import java.security.MessageDigest
import org.junit.Assert.*
import org.junit.Test

class FlexFuelRecoveryReceiptTest {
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
}
