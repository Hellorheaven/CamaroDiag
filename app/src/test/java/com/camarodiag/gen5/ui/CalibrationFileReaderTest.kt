package com.camarodiag.gen5.ui

import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CalibrationFileReaderTest {
    @Test
    fun rejectsEmptyCalibrationImageBeforeOpeningStream() {
        val file = File.createTempFile("calibration-reader-", ".bin")
        try {
            var checks = 0
            val error = runCatching {
                readBoundedCalibrationFile(file) { checks++ }
            }.exceptionOrNull()
            assertTrue(error is IllegalArgumentException)
            assertEquals(1, checks)
        } finally {
            file.delete()
        }
    }

    @Test
    fun readsExactImageAndChecksGuardForEachChunk() {
        val file = File.createTempFile("calibration-reader-", ".bin")
        try {
            val expected = ByteArray(20_000) { (it and 0xFF).toByte() }
            file.writeBytes(expected)
            var checks = 0
            val actual = readBoundedCalibrationFile(file) { checks++ }
            assertArrayEquals(expected, actual)
            assertTrue("Expected chunk-level guard checks", checks >= 4)
            actual.fill(0)
        } finally {
            file.delete()
        }
    }

    @Test
    fun rejectsFileGrownWhileReading() {
        val file = File.createTempFile("calibration-reader-", ".bin")
        try {
            file.writeBytes(ByteArray(20_000) { 0x5A.toByte() })
            var checks = 0
            val error = runCatching {
                readBoundedCalibrationFile(file) {
                    if (++checks == 2) {
                        java.io.FileOutputStream(file, true).use { it.write(0x01) }
                    }
                }
            }.exceptionOrNull()
            assertTrue(error is IllegalArgumentException)
        } finally {
            file.delete()
        }
    }

    @Test
    fun rejectsFileTruncatedWhileReading() {
        val file = File.createTempFile("calibration-reader-", ".bin")
        try {
            file.writeBytes(ByteArray(20_000) { 0x5A.toByte() })
            var checks = 0
            val error = runCatching {
                readBoundedCalibrationFile(file) {
                    if (++checks == 2) file.writeBytes(byteArrayOf(0x01))
                }
            }.exceptionOrNull()
            assertTrue(error is IllegalArgumentException)
        } finally {
            file.delete()
        }
    }

    @Test
    fun propagatesCancellationAndRejectsOversizedFiles() {
        val file = File.createTempFile("calibration-reader-", ".bin")
        try {
            file.writeBytes(ByteArray(20_000) { 0x5A.toByte() })
            var checks = 0
            val error = runCatching {
                readBoundedCalibrationFile(file) {
                    if (++checks == 3) throw java.util.concurrent.CancellationException("cancelled")
                }
            }.exceptionOrNull()
            assertTrue(error is java.util.concurrent.CancellationException)
            assertEquals(3, checks)
            assertTrue(runCatching {
                readBoundedCalibrationFile(file, maxBytes = 1024) {}
            }.isFailure)
        } finally {
            file.delete()
        }
    }
}
