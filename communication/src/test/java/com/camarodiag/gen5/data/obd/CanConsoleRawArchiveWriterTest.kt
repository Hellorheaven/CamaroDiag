package com.camarodiag.gen5.data.obd

import java.io.IOException
import java.io.StringWriter
import java.io.Writer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CanConsoleRawArchiveWriterTest {
    @Test fun archivedCanBytesAreUnmodified() {
        val sink = StringWriter()
        CanConsoleRawArchiveWriter(sink).use { archive ->
            archive.append("7E8 03 41 0C 1A\r")
            archive.append("\n7E9 03 41 0D 1B")
        }
        assertEquals("7E8 03 41 0C 1A\r\n7E9 03 41 0D 1B", sink.toString())
    }

    @Test fun writeErrorIsNotAnAdapterDisconnect() {
        val sink = object : Writer() {
            override fun write(cbuf: CharArray, off: Int, len: Int) {
                throw IOException("disk full")
            }
            override fun flush() = Unit
            override fun close() = Unit
        }
        val error = assertThrows(CanCaptureArchiveWriteException::class.java) {
            CanConsoleRawArchiveWriter(sink).use { it.append("7E8 03 41 0C 1A") }
        }
        assertEquals("disk full", error.cause?.message)
        assertEquals(false, ObdTransportFailurePolicy.isConnectionLoss(error))
    }

    @Test fun closeErrorIsNotAnAdapterDisconnect() {
        val sink = object : Writer() {
            override fun write(cbuf: CharArray, off: Int, len: Int) = Unit
            override fun flush() = Unit
            override fun close() { throw IOException("failed to sync archive") }
        }
        val error = assertThrows(CanCaptureArchiveWriteException::class.java) {
            CanConsoleRawArchiveWriter(sink).use { it.append("7E8 03 41 0C 1A") }
        }
        assertEquals("failed to sync archive", error.cause?.message)
        assertEquals(false, ObdTransportFailurePolicy.isConnectionLoss(error))
    }
    @Test fun completedArchiveReportsSuccessAndRejectsLateAppends() {
        val sink = StringWriter()
        val archive = CanConsoleRawArchiveWriter(sink)
        archive.append("7E8 01 41")
        archive.flush()
        assertEquals(false, archive.isComplete)
        archive.close()
        assertEquals(true, archive.isComplete)
        archive.close()
        assertThrows(IllegalStateException::class.java) {
            archive.append("7E8 01 42")
        }
        assertEquals("7E8 01 41", sink.toString())
    }

    @Test fun failedWriteMakesArchivePermanentlyIncomplete() {
        var writes = 0
        val sink = object : Writer() {
            override fun write(cbuf: CharArray, off: Int, len: Int) {
                writes++
                throw IOException("storage exhausted")
            }
            override fun flush() = Unit
            override fun close() = Unit
        }
        val archive = CanConsoleRawArchiveWriter(sink)
        assertThrows(CanCaptureArchiveWriteException::class.java) {
            archive.append("7E8 01 41")
        }
        assertEquals(true, archive.hasFailed)
        assertThrows(IllegalStateException::class.java) {
            archive.append("7E8 01 42")
        }
        archive.close()
        assertEquals(false, archive.isComplete)
        assertEquals(1, writes)
    }

    @Test fun failedFlushMakesArchivePermanentlyIncomplete() {
        var actualCloses = 0
        var actualFlushes = 0
        val sink = object : Writer() {
            override fun write(cbuf: CharArray, off: Int, len: Int) = Unit
            override fun flush() {
                actualFlushes++
                throw IOException("failed to flush")
            }
            override fun close() { actualCloses++ }
        }
        val archive = CanConsoleRawArchiveWriter(sink)
        archive.append("7E8 01 41")
        assertThrows(CanCaptureArchiveWriteException::class.java) {
            archive.flush()
        }
        assertThrows(IllegalStateException::class.java) {
            archive.append("7E8 01 42")
        }
        archive.close()
        assertEquals(true, archive.hasFailed)
        assertEquals(false, archive.isComplete)
        assertEquals(1, actualFlushes)
        assertEquals(1, actualCloses)
    }

    @Test fun flushFailureDuringCloseStillClosesSinkAndReportsIncomplete() {
        var actualCloses = 0
        val sink = object : Writer() {
            override fun write(cbuf: CharArray, off: Int, len: Int) = Unit
            override fun flush() { throw IOException("flush failed on close") }
            override fun close() { actualCloses++ }
        }
        val archive = CanConsoleRawArchiveWriter(sink)
        archive.append("7E8 01 41")
        val error = assertThrows(CanCaptureArchiveWriteException::class.java) {
            archive.close()
        }
        assertEquals("flush failed on close", error.cause?.message)
        assertEquals(1, actualCloses)
        assertEquals(true, archive.hasFailed)
        assertEquals(false, archive.isComplete)
    }

    @Test fun simultaneousFlushAndCloseFailuresRetainBothStorageCauses() {
        var closeCalls = 0
        val sink = object : Writer() {
            override fun write(cbuf: CharArray, off: Int, len: Int) = Unit
            override fun flush(): Unit = throw IOException("flush refused")
            override fun close() {
                closeCalls++
                throw IOException("close refused")
            }
        }
        val archive = CanConsoleRawArchiveWriter(sink)
        archive.append("7E8 01 41")
        val error = assertThrows(CanCaptureArchiveWriteException::class.java) {
            archive.close()
        }
        assertEquals("flush refused", error.cause?.message)
        assertEquals(1, error.cause?.suppressed?.size)
        assertEquals("close refused", error.cause?.suppressed?.single()?.message)
        assertEquals(1, closeCalls)
        assertEquals(true, archive.hasFailed)
        assertEquals(false, archive.isComplete)
    }

    @Test fun longCaptureKeepsOriginalChunkBoundariesAndAllRawText() {
        val sink = StringWriter()
        val frame = "7E8 08 41 0C 1A F8 00 00 00 00\r\n"
        val repeatCount = 6000
        val writer = CanConsoleRawArchiveWriter(sink)
        repeat(repeatCount) {
            // Simulate BLE / USB fragments, never a complete line in one call.
            writer.append(frame.substring(0, 7))
            writer.append(frame.substring(7, 21))
            writer.append(frame.substring(21))
        }
        writer.close()
        assertEquals(frame.repeat(repeatCount), sink.toString())
        assertEquals(true, writer.isComplete)
        assertTrue(sink.toString().length > 131_072)
    }


    @Test fun runtimeWriteFailureAlsoPermanentlyMarksArchiveIncomplete() {
        val sink = object : Writer() {
            override fun write(cbuf: CharArray, off: Int, len: Int) {
                throw SecurityException("storage access revoked")
            }
            override fun flush() = Unit
            override fun close() = Unit
        }
        val archive = CanConsoleRawArchiveWriter(sink)
        val error = assertThrows(CanCaptureArchiveWriteException::class.java) {
            archive.append("7E8 01 41")
        }
        assertTrue(error.cause is SecurityException)
        assertTrue(archive.hasFailed)
        archive.close()
        assertEquals(false, archive.isComplete)
        assertEquals(false, ObdTransportFailurePolicy.isConnectionLoss(error))
    }


    @Test fun runtimeFlushFailurePermanentlyInvalidatesArchiveAndStillClosesSink() {
        var flushCalls = 0
        var closeCalls = 0
        val sink = object : Writer() {
            override fun write(cbuf: CharArray, off: Int, len: Int) = Unit
            override fun flush() {
                flushCalls++
                throw SecurityException("storage flush permission revoked")
            }
            override fun close() { closeCalls++ }
        }
        val archive = CanConsoleRawArchiveWriter(sink)
        archive.append("7E8 01 41")
        val error = assertThrows(CanCaptureArchiveWriteException::class.java) {
            archive.flush()
        }
        assertTrue(error.cause is SecurityException)
        assertTrue(archive.hasFailed)
        assertThrows(IllegalStateException::class.java) {
            archive.append("7E8 01 42")
        }
        archive.close()
        assertEquals(1, flushCalls)
        assertEquals(1, closeCalls)
        assertEquals(false, archive.isComplete)
        assertFalse(ObdTransportFailurePolicy.isConnectionLoss(error))
    }

    @Test fun runtimeCloseFailureCannotReportACompleteArchive() {
        var closeCalls = 0
        val sink = object : Writer() {
            override fun write(cbuf: CharArray, off: Int, len: Int) = Unit
            override fun flush() = Unit
            override fun close() {
                closeCalls++
                throw SecurityException("storage close denied")
            }
        }
        val archive = CanConsoleRawArchiveWriter(sink)
        archive.append("7E8 01 41")
        val error = assertThrows(CanCaptureArchiveWriteException::class.java) {
            archive.close()
        }
        assertTrue(error.cause is SecurityException)
        assertEquals(1, closeCalls)
        assertTrue(archive.hasFailed)
        assertEquals(false, archive.isComplete)
        assertFalse(ObdTransportFailurePolicy.isConnectionLoss(error))
    }

}
