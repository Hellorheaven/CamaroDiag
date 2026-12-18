package com.camarodiag.gen5.data.obd

import java.security.MessageDigest
import java.util.concurrent.CancellationException
import org.junit.Assert.*
import org.junit.Test

class EcuBackupBinaryCorrelationTest {
    private val region = EcuBackupCoverage.Region.CALIBRATION
    private fun hash(bytes: ByteArray) = MessageDigest.getInstance("SHA-256")
        .digest(bytes).joinToString("") { "%02x".format(it.toInt() and 255) }
    private fun sector(address: Long, bytes: ByteArray, region: EcuBackupCoverage.Region = this.region) =
        EcuPhysicalBackupInspection.Sector(region, address, bytes.size.toLong(), hash(bytes))
    private fun report(vararg sectors: EcuPhysicalBackupInspection.Sector) =
        EcuPhysicalBackupInspection.Report(true, sectors.size, sectors.toList(), sectors.sumOf { it.length },
            "", snapshotSha256 = "a".repeat(64), journalSha256 = "b".repeat(64))

    @Test fun reportsEachSectorAndNeverAuthorizesRestore() {
        val image = byteArrayOf(1,2,3,4,5,6)
        val evidence = report(
            sector(98, byteArrayOf(0,0)),
            sector(100, byteArrayOf(1,2)),
            sector(102, byteArrayOf(0,0)),
            sector(104, byteArrayOf(5,6,7)),
            sector(110, byteArrayOf(9)),
            sector(100, byteArrayOf(9,9), EcuBackupCoverage.Region.DATA_FLASH))
        val result = EcuBackupBinaryCorrelation.compare(image,100,region,evidence)
        assertEquals(listOf(
            EcuBackupBinaryCorrelation.Status.OUTSIDE_IMAGE,
            EcuBackupBinaryCorrelation.Status.MATCH,
            EcuBackupBinaryCorrelation.Status.DIFFERENT,
            EcuBackupBinaryCorrelation.Status.PARTIAL,
            EcuBackupBinaryCorrelation.Status.OUTSIDE_IMAGE),result.rows.map { it.status })
        assertEquals(1,result.matched)
        assertEquals(1,result.different)
        assertEquals(1,result.partial)
        assertEquals(2,result.outside)
        assertEquals(2L,result.matchedBytes)
        assertEquals(2L,result.differentBytes)
        assertEquals(4L,result.comparedBytes)
        assertEquals(2L,result.untestedImageBytes)
        assertFalse(result.entireImageMatchesInspectedBytes)
        assertFalse(result.allInspectedRegionSectorsMatch)
        assertFalse(result.restoreAuthorized)
    }

    @Test fun matchingSparseSectorsDoNotProveEntireImageOrMemoryMap() {
        val evidence = report(sector(100,byteArrayOf(1)),sector(103,byteArrayOf(4)))
        val result = EcuBackupBinaryCorrelation.compare(byteArrayOf(1,2,3,4),100,region,evidence)
        assertTrue(result.allInspectedRegionSectorsMatch)
        assertFalse(result.restoreAuthorized)
        assertEquals(2,result.matched)
        assertEquals(2L,result.untestedImageBytes)
        assertFalse(result.entireImageMatchesInspectedBytes)
    }

    @Test fun wholeImageAndJournalDigestsDistinguishOtherwiseIdenticalSectorResults() {
        val evidence = report(sector(100, byteArrayOf(1)))
        val original = EcuBackupBinaryCorrelation.compare(byteArrayOf(1,2),100,region,evidence)
        val changed = EcuBackupBinaryCorrelation.compare(byteArrayOf(1,3),100,region,evidence)
        assertEquals(original.rows, changed.rows)
        assertEquals(hash(byteArrayOf(1,2)), original.imageSha256)
        assertEquals(hash(byteArrayOf(1,3)), changed.imageSha256)
        assertNotEquals(original, changed)
        val newJournal = EcuBackupBinaryCorrelation.compare(byteArrayOf(1,2),100,region,
            evidence.copy(journalSha256 = "c".repeat(64)))
        assertEquals(original.rows, newJournal.rows)
        assertNotEquals(original, newJournal)
        assertFalse(newJournal.restoreAuthorized)
    }

    @Test fun fullByteMatchStillDoesNotAuthorizeRecovery() {
        val image = byteArrayOf(1,2,3,4)
        val result = EcuBackupBinaryCorrelation.compare(image,100,region,
            report(sector(100,byteArrayOf(1,2)),sector(102,byteArrayOf(3,4))))
        assertTrue(result.entireImageMatchesInspectedBytes)
        assertEquals(4L,result.matchedBytes)
        assertEquals(0L,result.untestedImageBytes)
        assertFalse(result.restoreAuthorized)
    }

    @Test fun rejectsUnverifiedIncompleteOrMalformedEvidenceAndInvalidAddress() {
        val original = report(sector(100,byteArrayOf(1)))
        for (invalid in listOf(original.copy(verified=false),original.copy(snapshotSha256=null),
            original.copy(journalSha256="bad"),original.copy(expectedSectors=2),
            original.copy(verifiedBytes=2),original.copy(verifiedBytes=0),
            original.copy(sectors=listOf(sector(100,byteArrayOf(1)).copy(sha256="invalid"))))) {
            assertThrows(IllegalArgumentException::class.java) {
                EcuBackupBinaryCorrelation.compare(byteArrayOf(1),100,region,invalid)
            }
        }
        assertThrows(IllegalStateException::class.java) {
            EcuBackupBinaryCorrelation.compare(byteArrayOf(1),100,region,
                report(sector(100,byteArrayOf(1,2)),sector(101,byteArrayOf(2))))
        }
        assertThrows(IllegalArgumentException::class.java) {
            EcuBackupBinaryCorrelation.compare(byteArrayOf(1),Long.MAX_VALUE,region,original)
        }
        assertThrows(IllegalArgumentException::class.java) {
            EcuBackupBinaryCorrelation.compare(byteArrayOf(1),100,EcuBackupCoverage.Region.OTHER,original)
        }
    }

    @Test fun cancellationInterruptsHashingBeforePublishingResult() {
        val image = ByteArray(32768)
        val evidence = report(sector(100,image))
        var calls = 0
        assertThrows(CancellationException::class.java) {
            EcuBackupBinaryCorrelation.compare(image,100,region,evidence) {
                if (++calls == 3) throw CancellationException("Scope changed")
            }
        }
    }
}
