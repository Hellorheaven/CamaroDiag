package com.camarodiag.gen5.data.obd

import java.io.BufferedInputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

/** Observed VAT string-table framing, not a decoder of ECU definitions. */
object VatStringTableReview {
    enum class Topic { SENSOR, LEARN, RESET, ETHANOL, ODOMETER, HISTORY, LFX_2012_RULE }
    data class Count(val groups: Int, val frenchGroups: Int)
    data class Report(val groups: Int, val records: Int, val tableBytes: Int, val topics: Map<Topic, Count>) {
        val vehicleApplicabilityVerified get() = false
        val permitsProgramming get() = false
    }
    private const val MAX_FILE = 512 * 1024 * 1024
    private val languages = setOf(1, 5, 7, 8, 10, 15, 16, 17, 18, 23, 26, 28, 29, 30, 31)
    private fun topic(text: String): Topic? = when (text) {
        "Fuel Composition Sensor" -> Topic.SENSOR
        "Fuel Composition Learn" -> Topic.LEARN
        "Fuel Composition Reset" -> Topic.RESET
        "Fuel Alcohol Content", "Estimated Fuel Alcohol Content", "Initialized Fuel Alcohol Content" -> Topic.ETHANOL
        "Odometer", "ECM Odometer", "Engine/Powertrain Control Module Odometer", "Redundant Odometer Memory" -> Topic.ODOMETER
        "Calibration History", "Calibration History Buffer", "Number of Calibration History Events Stored" -> Topic.HISTORY
        "BCD(Model Year,2012,=)&&BCD(Engine Identifier,3.6L (LFX),=)" -> Topic.LFX_2012_RULE
        else -> null
    }

    /** Caller owns the stream. Consume the full declared file; retain only counts. */
    fun inspect(input: InputStream, guard: () -> Unit = {}): Report {
        val stream = BufferedInputStream(input, 65536)
        val header = ByteArray(84)
        var filled = 0
        while (filled < header.size) {
            guard()
            val n = stream.read(header, filled, header.size - filled)
            require(n > 0) { "Truncated VAT header" }
            filled += n
        }
        fun u32(offset: Int): Long {
            var n = 0L
            for (i in 0..3) n = n or ((header[offset + i].toLong() and 255L) shl (i * 8))
            return n
        }
        require(u32(0) == 0x4FFL && u32(4) == 0L && u32(16) == 2L)
        val size = u32(8) + 20L
        val expected = u32(32)
        val begin = u32(36)
        val end = u32(40)
        require(size in 84L..MAX_FILE.toLong())
        require(u32(24) == languages.size.toLong() && u32(28) == 96L)
        require(begin >= 84 && begin < end && end <= size)
        require(begin % 2L == 0L && end % 2L == 0L && expected in 1L..2_000_000L)
        var pos = 84L
        val scratch = ByteArray(65536)
        fun advance(target: Long) {
            require(target in pos..size)
            while (pos < target) {
                guard()
                val n = stream.read(scratch, 0, minOf(scratch.size.toLong(), target - pos).toInt())
                require(n > 0) { "Truncated VAT file" }
                pos += n
            }
        }
        fun byte(): Int {
            require(pos < end) { "VAT record crosses table boundary" }
            if (pos % 8192L == 0L) guard()
            val value = stream.read()
            require(value >= 0) { "Truncated VAT table" }
            pos++
            return value
        }
        fun short(): Int = byte() or (byte() shl 8)
        fun word(): Long = short().toLong() or (short().toLong() shl 16)

        advance(begin)
        var groups = 0
        var records = 0
        val seen = mutableSetOf<Int>()
        val counts = IntArray(Topic.entries.size)
        val french = IntArray(Topic.entries.size)
        var current: Topic? = null
        while (pos < end) {
            guard()
            val language = word()
            val flag = short()
            require(language in 1L..31L && language.toInt() in languages && flag in 0..1)
            val id = language.toInt()
            if (id == 1) {
                groups++
                require(groups.toLong() <= expected)
                seen.clear()
                current = null
            }
            require(groups > 0 && seen.add(id)) { "Invalid VAT language group" }
            val text = if (id == 1) StringBuilder() else null
            var length = 0
            while (true) {
                val c = short()
                if (c == 0) break
                require(++length <= 4096) { "VAT string exceeds bound" }
                text?.append(c.toChar())
            }
            if (id == 1) {
                current = topic(requireNotNull(text).toString())
                current?.let { counts[it.ordinal]++ }
            } else if (id == 10) {
                current?.let { french[it.ordinal]++ }
            }
            records++
        }
        require(pos == end && groups.toLong() == expected)
        advance(size)
        require(stream.read() == -1) { "Unexpected VAT suffix" }
        guard()
        return Report(groups, records, (end - begin).toInt(),
            Topic.entries.associateWith { Count(counts[it.ordinal], french[it.ordinal]) })
    }

    /** Bound decompression of ignored members; never extract to disk. */
    fun inspectPackage(input: InputStream, guard: () -> Unit = {}): Report =
        ZipInputStream(BufferedInputStream(input)).use { zip ->
            val scratch = ByteArray(65536)
            var report: Report? = null
            var entries = 0
            var otherBytes = 0L
            while (true) {
                guard()
                val entry = zip.nextEntry ?: break
                require(++entries <= 16)
                if (entry.name == "BinaryFile/vatbin.bin" && !entry.isDirectory) {
                    require(report == null)
                    report = inspect(zip, guard)
                } else {
                    while (true) {
                        guard()
                        val n = zip.read(scratch)
                        if (n < 0) break
                        require(n > 0)
                        otherBytes += n
                        require(otherBytes <= 32L * 1024 * 1024)
                    }
                }
                zip.closeEntry()
            }
            requireNotNull(report) { "VAT member missing" }
        }
}
