package com.camarodiag.gen5.data.obd

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.security.DigestInputStream
import java.security.MessageDigest
import java.io.InputStream
import java.util.zip.ZipInputStream

/** Observed VAT string-table framing, not a decoder of ECU definitions. */
object VatStringTableReview {
    enum class Topic { SENSOR, LEARN, RESET, ETHANOL, ODOMETER, HISTORY, LFX_2012_RULE }
    data class Count(val groups: Int, val frenchGroups: Int)
    data class DtcReport(
        val lists: Int, val references: Int, val uniqueRecords: Int,
        val fiveCharCodes: Int, val fiveCharMismatches: Int,
        val sevenCharCodes: Int, val sevenCharMismatches: Int,
        val otherCodeShapes: Int, val frenchDescriptions: Int
    )
    data class FunctionCatalog(val entries: Int, val libraryReferences: Int,
        val distinctNameGroups: Int, val distinctLibraryGroups: Int)
    data class Report(val groups: Int, val records: Int, val tableBytes: Int, val topics: Map<Topic, Count>,
        val dtc: DtcReport? = null, val graph: VatObjectGraphReview.Report? = null,
        val functions: FunctionCatalog? = null, val directory: VatVehicleDirectoryReview.Report? = null,
        val navigation: VatNavigationReview.Report? = null,
        val declaredEdition: String? = null,
        val sourceVatSha256: String? = null, val sourceVatBytes: Long? = null) {
        val vehicleApplicabilityVerified get() = false
        val permitsProgramming get() = false
    }
    private const val MAX_FILE = 512 * 1024 * 1024
    private const val MAX_KEY_BYTES = 16 * 1024 * 1024
    /** Label in the FIRST English string group only: provenance hint, never a
     * cryptographic claim or license to execute any diagnostic definition. */
    private val declaredEditionPattern =
        Regex("""GM (?:Global|China) v20[0-9]{2}\.[0-9]{2}\.[0-9]{2}""")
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

    // Comparison with the conventional packed DTC representation only.
    // The source integer is not automatically a wire code.
    private fun packedCandidate(text: String): Pair<Int, Int>? {
        if (text.length != 5 && text.length != 7) return null
        val system = when (text[0]) { 'P' -> 0; 'C' -> 1; 'B' -> 2; 'U' -> 3; else -> return null }
        if (text[1] !in '0'..'3' || text.drop(2).any { it !in '0'..'9' && it !in 'A'..'F' }) return null
        val base = (system shl 14) or text.substring(1, 5).toInt(16)
        return if (text.length == 5) 5 to base else 7 to ((base shl 8) or text.substring(5).toInt(16))
    }

    /** Caller owns the stream. Consume the full declared file; keep bounded local evidence. */
    fun inspect(input: InputStream, guard: () -> Unit = {}): Report {
        val digest = MessageDigest.getInstance("SHA-256")
        val stream = BufferedInputStream(DigestInputStream(input, digest), 65536)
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
        val navigationRoots = u32(44)
        val directoryLimit = u32(48)
        val graphStart = u32(52)
        val dtcLists = u32(56)
        val dtcStart = u32(60)
        val dtcEnd = u32(64)
        val functionCount = u32(72)
        val functionStart = u32(76)
        val functionEnd = u32(80)
        require(dtcLists in 1L..10_000L && dtcStart >= end && dtcStart < dtcEnd && dtcEnd <= size)
        require(dtcStart + dtcLists * 12 <= dtcEnd)
        require(graphStart == 0L || graphStart in end until dtcStart)
        require(directoryLimit == 0L || (graphStart != 0L && directoryLimit in (end+44)..graphStart))
        val hasFunctions = functionCount != 0L || functionStart != 0L || functionEnd != 0L
        if (hasFunctions) require(functionCount in 1L..10_000L &&
            functionStart >= dtcEnd && functionEnd <= size &&
            functionEnd - functionStart == functionCount * 12)
        var readLimit = end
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
            require(pos < readLimit) { "VAT record crosses section boundary" }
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
        val offsets = IntArray(expected.toInt())
        val codeKinds = ByteArray(expected.toInt())
        val packedCodes = IntArray(expected.toInt())
        val hasFrench = BooleanArray(expected.toInt())
        val graphKinds = ByteArray(expected.toInt())
        // Compact ASCII keys: one offset per group, zero means unavailable.
        // Store only documentary keys, not arbitrary archive strings.
        val keyOffsets = if (graphStart != 0L) IntArray(expected.toInt()) else IntArray(0)
        val keyBytes = ByteArrayOutputStream()
        val contextLabels = HashMap<Int, String>()
        val canonicalContextLabels = HashMap<String, String>()
        val directoryKinds = ByteArray(expected.toInt())
        val navigationKinds = ByteArray(expected.toInt())
        val seen = mutableSetOf<Int>()
        val counts = IntArray(Topic.entries.size)
        val french = IntArray(Topic.entries.size)
        var current: Topic? = null
        var declaredEdition: String? = null
        while (pos < end) {
            guard()
            val recordStart = pos
            val language = word()
            val flag = short()
            require(language in 1L..31L && language.toInt() in languages && flag in 0..1)
            val id = language.toInt()
            if (id == 1) {
                groups++
                require(groups.toLong() <= expected)
                offsets[groups - 1] = recordStart.toInt()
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
                val english = requireNotNull(text).toString()
                if (groups == 1 && declaredEditionPattern.matches(english))
                    declaredEdition = english
                graphKinds[groups - 1] = VatObjectGraphReview.classify(english).toByte()
                if (graphStart != 0L && VatObjectGraphReview.isDefinitionKey(english) &&
                    keyBytes.size() <= MAX_KEY_BYTES - english.length - 1) {
                    keyOffsets[groups - 1] = keyBytes.size() + 1
                    keyBytes.write(english.length)
                    keyBytes.write(english.toByteArray(Charsets.US_ASCII))
                }
                directoryKinds[groups - 1] = VatVehicleDirectoryReview.classify(english).toByte()
                if (english.substringBefore('/') == "Navigation ECU ID") navigationKinds[groups - 1] = 1
                if (graphStart != 0L && VatObjectGraphReview.isNumericContextLabel(english) &&
                    contextLabels.size < 100_000) {
                    // Only exact allowlisted module/parameter labels are retained.
                    contextLabels[recordStart.toInt()] = canonicalContextLabels.getOrPut(english) { english }
                }
                current = topic(english)
                current?.let { counts[it.ordinal]++ }
                packedCandidate(english)?.let { (kind, raw) ->
                    codeKinds[groups - 1] = kind.toByte()
                    packedCodes[groups - 1] = raw
                }
            } else if (id == 10 && length > 0) {
                hasFrench[groups - 1] = true
                current?.let { french[it.ordinal]++ }
            }
            records++
        }
        require(pos == end && groups.toLong() == expected)

        // Directly observed in the five original archives: 12-byte list
        // headers, contiguous 4-byte pointer arrays, contiguous 28-byte rows.
        // Every title and each of the six row text fields must resolve to an
        // actual English group boundary. No raw text or offsets are exported.
        fun groupAt(pointer: Long): Int {
            require(pointer in begin until end)
            return offsets.binarySearch(pointer.toInt()).also { require(it >= 0) }
        }
        val directory = if (directoryLimit != 0L) {
            readLimit = directoryLimit
            VatVehicleDirectoryReview.inspect(end,directoryLimit,{pos},::word,{ pointer ->
                val i=offsets.binarySearch(pointer)
                if(i<0) null else directoryKinds[i].toInt()
            },guard)
        } else null
        val navigation = if (directory != null && navigationRoots != 0L) {
            readLimit = graphStart
            VatNavigationReview.inspect(pos,directoryLimit,navigationRoots,graphStart,dtcStart,
                end+44,directory.rows,{pos},::word,{ pointer ->
                    val i=offsets.binarySearch(pointer)
                    if(i<0) null else navigationKinds[i].toInt()
                },guard)
        } else null
        val graph = if (graphStart != 0L) {
            advance(graphStart)
            readLimit = dtcStart
            val packedKeys = keyBytes.toByteArray()
            VatObjectGraphReview.inspect(graphStart, dtcStart, { pos }, ::word, { pointer ->
                val i = offsets.binarySearch(pointer)
                if (i < 0) null else graphKinds[i].toInt()
            }, guard, navigation, definitionKeyAt = { pointer ->
                val i = offsets.binarySearch(pointer)
                val at = if (i < 0) -1 else keyOffsets[i] - 1
                if (at < 0) null else String(packedKeys, at + 1, packedKeys[at].toInt() and 255, Charsets.US_ASCII)
            }, contextLabelAt = { contextLabels[it] })
        } else null
        advance(dtcStart)
        readLimit = dtcEnd
        val headersEnd = dtcStart + dtcLists * 12
        var nextPointer = headersEnd
        var references = 0L
        repeat(dtcLists.toInt()) {
            guard()
            groupAt(word())
            val count = word()
            val pointer = word()
            require(pointer == nextPointer && count <= 2_000_000L - references)
            references += count
            nextPointer += count * 4
            require(nextPointer <= dtcEnd)
        }
        require(pos == headersEnd)
        val rowsStart = nextPointer
        require((dtcEnd - rowsStart) % 28L == 0L)
        val rows = (dtcEnd - rowsStart) / 28
        require(rows in 1L..minOf(references, 1_000_000L))
        val referenced = BooleanArray(rows.toInt())
        repeat(references.toInt()) {
            guard()
            val pointer = word()
            require(pointer in rowsStart until dtcEnd && (pointer - rowsStart) % 28L == 0L)
            referenced[((pointer - rowsStart) / 28L).toInt()] = true
        }
        require(pos == rowsStart && referenced.all { it })
        var five = 0
        var fiveMismatch = 0
        var seven = 0
        var sevenMismatch = 0
        var other = 0
        var frenchDescriptions = 0
        repeat(rows.toInt()) {
            guard()
            val raw = word()
            val code = groupAt(word())
            groupAt(word()) // additional text field
            val description = groupAt(word())
            groupAt(word())
            groupAt(word())
            groupAt(word())
            if (hasFrench[description]) frenchDescriptions++
            when (codeKinds[code].toInt()) {
                5 -> { five++; if (raw != packedCodes[code].toLong()) fiveMismatch++ }
                7 -> { seven++; if (raw != packedCodes[code].toLong()) sevenMismatch++ }
                else -> other++
            }
        }
        require(pos == dtcEnd)
        val functions = if (hasFunctions) {
            advance(functionStart)
            readLimit = functionEnd
            val ids = HashSet<Long>()
            val names = HashSet<Int>()
            val libraries = HashSet<Int>()
            var libraryReferences = 0
            repeat(functionCount.toInt()) {
                guard()
                val identifier = word()
                require(identifier != 0L && ids.add(identifier))
                val library = word()
                if (library != 0L) {
                    libraries.add(groupAt(library))
                    libraryReferences++
                }
                names.add(groupAt(word()))
            }
            require(pos == functionEnd)
            FunctionCatalog(ids.size, libraryReferences, names.size, libraries.size)
        } else null
        advance(size)
        require(stream.read() == -1) { "Unexpected VAT suffix" }
        guard()
        return Report(groups, records, (end - begin).toInt(),
            Topic.entries.associateWith { Count(counts[it.ordinal], french[it.ordinal]) },
            DtcReport(dtcLists.toInt(), references.toInt(), rows.toInt(), five, fiveMismatch,
                seven, sevenMismatch, other, frenchDescriptions), graph, functions,
                if (directory != null && navigation != null)
                    VatVehicleDirectoryReview.withDirectoryReferences(directory,navigation,guard) else directory,
                navigation?.finish(), declaredEdition,
                digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }, size)
    }

    /** Same local input formats as Windows/Linux. Detect by actual bytes,
     * not the extension or the untrusted MIME type of a document provider. */
    fun inspectInput(input: InputStream, guard: () -> Unit = {}): Report {
        val stream = java.io.PushbackInputStream(BufferedInputStream(input, 65536), 4)
        val header = ByteArray(4)
        var filled = 0
        while (filled < header.size) {
            guard()
            val n = stream.read(header, filled, header.size - filled)
            require(n > 0) { "Truncated VAT input" }
            filled += n
        }
        stream.unread(header)
        return when {
            header.contentEquals(byteArrayOf(0x50, 0x4B, 0x03, 0x04)) -> inspectPackage(stream, guard)
            header.contentEquals(byteArrayOf(0xFF.toByte(), 0x04, 0x00, 0x00)) -> inspect(stream, guard)
            else -> throw IllegalArgumentException("Unrecognized VAT input format")
        }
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
