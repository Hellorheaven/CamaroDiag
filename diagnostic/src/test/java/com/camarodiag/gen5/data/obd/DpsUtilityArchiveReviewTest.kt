package com.camarodiag.gen5.data.obd

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Test

class DpsUtilityArchiveReviewTest {
    private fun archive(
        binaryName: String = "BCM_MecToZero.bin",
        tableName: String = "Set_MEC_to_zero_BCM.tbl",
        binarySize: Int = 143,
        tableSize: Int = 3286,
        marker: Boolean = true,
        title: Boolean = true,
        thirdMember: Boolean = false
    ): ByteArray {
        val binary = ByteArray(binarySize) { if (it == 26) 7 else 0 }
        if (binarySize == 143) repeat(7) { slot ->
            binary[24 + slot * 16] = (slot + 1).toByte()
        }
        val table = ByteArray(tableSize)
        fun put(bytes: ByteArray, offset: Int, text: String) {
            val label = text.toByteArray(Charsets.ISO_8859_1)
            require(offset + label.size <= bytes.size)
            label.copyInto(bytes, offset)
        }
        if (title) put(table, 2, "Maintenance utility")
        if (marker) put(table, 156, "DPS Standard Archive (4.25.0.0)")
        put(table, 360, "Utility File")
        return ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { zip ->
                fun add(name: String, data: ByteArray) {
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(data)
                    zip.closeEntry()
                }
                add(binaryName, binary)
                add(tableName, table)
                if (thirdMember) add("unexpected.txt", byteArrayOf(1))
            }
        }.toByteArray()
    }

    private fun rejects(archive: ByteArray) {
        try {
            DpsUtilityArchiveReview.inspectPackage(ByteArrayInputStream(archive))
            fail("Invalid or oversized DPS archive was admitted")
        } catch (_: IllegalArgumentException) {
            // Expected only documentary read failure; no vehicle I/O exists.
        }
    }

    @Test fun recognizesMetadataWithoutClaimingAnyVehicleCapability() {
        val r = DpsUtilityArchiveReview.inspectPackage(ByteArrayInputStream(archive()))
        assertEquals(143, r.binary.sizeBytes)
        assertEquals(3286, r.table.sizeBytes)
        val shape = requireNotNull(r.utilityFraming)
        assertEquals(24,shape.headerBytes)
        assertEquals(7,shape.sequentialNumberedInstructions)
        assertEquals(16,shape.bytesPerInstruction)
        assertEquals(7,shape.remainingUninterpretedBytes)
        assertFalse(shape.instructionsSemanticallyVerified)
        assertFalse(shape.permitsExecution)
        assertEquals(64, r.binary.sha256.length)
        assertEquals(64, r.table.sha256.length)
        assertTrue(r.tableClaimsDpsStandard425)
        assertTrue(r.tableHasReadableTitle)
        assertTrue(r.tableHasUtilityFileMarker)
        assertFalse(r.moduleNameMismatch)
        assertFalse(r.vehicleApplicabilityVerified)
        assertFalse(r.manufacturerAuthenticityVerified)
        assertFalse(r.permitsVehicleExecution)
        assertFalse(r.permitsSecurityModification)
        assertFalse(r.permitsFirmwareProgramming)
    }

    @Test fun retainsVcimVersusVicmNameDifferenceWithoutCorrectingIt() {
        val r = DpsUtilityArchiveReview.inspectPackage(ByteArrayInputStream(
            archive(binaryName = "BSM_VICM_MecToZero.bin",
                tableName = "Set_MEC_to_zero_BSM_VCIM.tbl",
                title = false, marker = false)))
        assertTrue(r.moduleNameMismatch)
        assertFalse(r.tableHasReadableTitle)
        assertFalse(r.tableClaimsDpsStandard425)
        assertTrue(r.tableHasUtilityFileMarker)
        assertFalse(r.permitsVehicleExecution)
    }

    @Test fun admitsUdsFamilyAsReadOnlyMetadataNotAsVehicleService() {
        val archive = archive(
            binaryName = "SetMecToZero_ECM.bin",
            tableName = "UDS_SetMecToZero_ECM.tbl",
            tableSize = 5206, marker = false)
        val r = DpsUtilityArchiveReview.inspectPackage(ByteArrayInputStream(archive))
        assertEquals(DpsUtilityArchiveReview.Family.UDS, r.family)
        assertEquals(143, r.binary.sizeBytes)
        assertEquals(5206, r.table.sizeBytes)
        assertEquals(7,requireNotNull(r.utilityFraming).sequentialNumberedInstructions)
        assertTrue(r.tableHasUtilityFileMarker)
        assertFalse(r.tableClaimsDpsStandard425)
        assertFalse(r.moduleNameMismatch)
        assertFalse(r.manufacturerAuthenticityVerified)
        assertFalse(r.permitsVehicleExecution)
        assertFalse(r.permitsSecurityModification)
    }

    @Test fun keepsUdsMemberNameDiscrepanciesWithoutNormalizingPhysicalModules() {
        val archive = archive(
            binaryName = "SetMecToZero_EOCMHCP1_64.bin",
            tableName = "UDS_SetMecToZero_EOCM_HCP1_64.tbl",
            tableSize = 5206, marker = false)
        val r = DpsUtilityArchiveReview.inspectPackage(ByteArrayInputStream(archive))
        assertTrue(r.moduleNameMismatch)
        assertEquals(DpsUtilityArchiveReview.Family.UDS,r.family)
        assertFalse(r.permitsVehicleExecution)
    }

    @Test fun acceptsRealTcpDashInUdsBinaryNameWithoutHidingDiscrepancy() {
        val r = DpsUtilityArchiveReview.inspectPackage(ByteArrayInputStream(
            archive(binaryName = "SetMecToZero_TCP-96.bin",
                tableName = "UDS_SetMecToZero_TCP96.tbl",
                tableSize = 5206, marker = false)))
        assertEquals(DpsUtilityArchiveReview.Family.UDS,r.family)
        assertTrue(r.moduleNameMismatch)
        assertEquals(7,requireNotNull(r.utilityFraming).sequentialNumberedInstructions)
        assertFalse(r.permitsVehicleExecution)
    }

    @Test fun doesNotClaimStructuralInstructionsWhenNumberingIsAbsent() {
        val output=ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            fun add(name: String, data: ByteArray) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(data)
                zip.closeEntry()
            }
            add("SetMecToZero_ECM.bin",ByteArray(143))
            add("UDS_SetMecToZero_ECM.tbl",ByteArray(5206))
        }
        val r=DpsUtilityArchiveReview.inspectPackage(ByteArrayInputStream(output.toByteArray()))
        assertNull(r.utilityFraming)
        assertFalse(r.permitsVehicleExecution)
    }

    @Test fun rejectsMixOfLegacyAndUdsPayloadFamilies() {
        rejects(archive(
            binaryName = "BCM_MecToZero.bin",
            tableName = "UDS_SetMecToZero_BCM.tbl", tableSize = 5206))
        rejects(archive(
            binaryName = "SetMecToZero_BCM.bin",
            tableName = "Set_MEC_to_zero_BCM.tbl"))
        rejects(archive(
            binaryName = "UDS_SetMecToZero_BCM.bin",
            tableName = "UDS_SetMecToZero_BCM.tbl", tableSize = 5206))
    }

    @Test fun rejectsExtraMissingTraversingOrOversizedMembers() {
        rejects(archive(thirdMember = true))
        rejects(archive(binaryName = "../BCM_MecToZero.bin"))
        rejects(archive(binaryName = "utility.class"))
        rejects(archive(binarySize = 4097))
        rejects(archive(tableSize = 16 * 1024 + 1))
        rejects(archive(tableName = "invalid.tbl"))
    }
}
