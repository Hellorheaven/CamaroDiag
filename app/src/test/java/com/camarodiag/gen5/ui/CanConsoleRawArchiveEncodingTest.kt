package com.camarodiag.gen5.ui

import com.camarodiag.gen5.data.obd.CanConsoleRawArchiveWriter
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Test

class CanConsoleRawArchiveEncodingTest {
    @Test fun archiveRoundTripsAdapterTextWithoutAsciiReplacement() {
        val file = Files.createTempFile("camarodiag-can-utf8-", ".log").toFile()
        try {
            val original = "ELM提示\r\n7E8 03 41 0C 1A\r\n"
            CanConsoleRawArchiveWriter(file.bufferedWriter(StandardCharsets.UTF_8)).use {
                it.append(original)
            }
            assertEquals(original, file.readText(StandardCharsets.UTF_8))
        } finally {
            file.delete()
        }
    }
}
