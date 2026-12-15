package com.camarodiag.gen5.data.obd

import java.util.Arrays
import java.util.BitSet

/**
 * Independently observed VAT object/array framing. The reader does not interpret
 * diagnostic opcodes, execute conditions, or return OEM data. File positions are
 * local structural identities; the numeric record identifiers can repeat.
 */
object VatObjectGraphReview {
    data class ModuleCount(val engineRows: Int, val otherRows: Int)
    data class Report(
        val objects: Int, val objectFields: Int, val arrays: Int, val arrayValues: Int,
        val zeroStringFields: Int, val stringTaggedArrayReferences: Int,
        val zeroStringArrayValues: Int, val typedArrayMismatches: Int,
        val moduleRows: Int, val topics: Map<VatStringTableReview.Topic, ModuleCount>,
        val lfxT43Links: Int, val lfxFpcmLinks: Int, val zetaE39Conditions: Int
    ) {
        val permitsProgramming get() = false
        val vehicleApplicabilityVerified get() = false
    }

    private const val MAX_RECORDS = 2_000_000
    private const val MAX_TYPE = 50_000_000
    private const val MAX_FIELDS = 50_000_000
    private const val RULE = 7
    private const val ZETA_E39 = 8
    private const val ECM = 9
    private const val T43 = 10
    private const val FPCM = 11
    private const val LABEL_KEY = 12
    private val key = Regex("[0-9]+_[0-9]+(?:_[0-9]+)*")
    val topicKeys get() = VatStringTableReview.Topic.entries.filter { it != VatStringTableReview.Topic.LFX_2012_RULE }

    /** Only retain small classifications of the actual English string groups. */
    internal fun classify(text: String): Int = when (text) {
        "Fuel Composition Sensor" -> 1
        "Fuel Composition Learn" -> 2
        "Fuel Composition Reset" -> 3
        "Fuel Alcohol Content" -> 4
        "ECM Odometer" -> 5
        "Calibration History Buffer" -> 6
        "BCD(Model Year,2012,=)&&BCD(Engine Identifier,3.6L (LFX),=)" -> RULE
        "BCD(Vehicle Menu,Global Zeta - GMX521,=)&&BCD(Module Data Node,Engine Control Module\$E39 - 6cyl,=)" -> ZETA_E39
        "Engine Control Module" -> ECM
        "Transmission Control Module\$TCM - T43-6L" -> T43
        "Fuel Pump Control Module\$FPCM" -> FPCM
        else -> if (text.length <= 64 && text.firstOrNull()?.isDigit() == true && key.matches(text)) LABEL_KEY else 0
    }

    /** Read exactly the graph section through the caller's bounded little-endian stream. */
    internal fun inspect(
        start: Long, end: Long, position: () -> Long, word: () -> Long,
        stringKind: (Int) -> Int?, guard: () -> Unit
    ): Report {
        require(position() == start && start >= 0 && end > start && end <= 512L * 1024 * 1024)
        require((end - start) % 4L == 0L)
        val capacity = minOf(MAX_RECORDS.toLong(), (end - start) / 12).toInt()
        val offsets = IntArray(capacity)
        val types = IntArray(capacity)
        // One bit per aligned candidate array position, not a graph-sized
        // hash map of millions of boxed edges. No raw bytes are retained.
        val expectedArrays = BitSet()
        val deferred = ArrayList<Long>()
        data class Selection(var t43: Int = 0, var fpcm: Int = 0)
        val selections = HashMap<Int, Selection>()
        val engines = IntArray(6)
        val others = IntArray(6)
        val tags = IntArray(24)
        val values = DoubleArray(24)
        val kinds = IntArray(24)
        var objectCount = 0
        var objectFields = 0
        var arrayCount = 0
        var arrayValues = 0
        var zeroFields = 0
        var taggedArrays = 0
        var zeroValues = 0
        var mismatches = 0
        var moduleRows = 0
        var t43Links = 0
        var fpcmLinks = 0
        var zeta = 0

        fun integerWord(): Int = word().also { require(it in 0..Int.MAX_VALUE.toLong()) }.toInt()
        fun doubleWord(): Double {
            val low = word()
            val high = word()
            return Double.fromBits(low or (high shl 32)).also { require(it.isFinite()) }
        }
        fun reference(value: Double): Int {
            require(value >= start.toDouble() && value < end.toDouble() &&
                value == value.toInt().toDouble())
            val offset = value.toInt()
            require((offset.toLong() - start) % 4L == 0L)
            return offset
        }
        fun string(value: Double): Int? =
            if (value >= 0 && value <= Int.MAX_VALUE && value == value.toInt().toDouble())
                stringKind(value.toInt()) else null
        fun bit(offset: Int): Int = ((offset.toLong() - start) / 4).toInt()
        fun arrayRef(value: Double): Int = reference(value).also { expectedArrays.set(bit(it)) }
        fun typedRef(value: Double, tag: Int) {
            require(deferred.size < 100_000 && tag in 16_000..MAX_TYPE)
            val offset = reference(value)
            deferred.add((offset.toLong() shl 32) or tag.toLong())
        }
        fun objectIndex(offset: Int): Int =
            Arrays.binarySearch(offsets, 0, objectCount, offset).also { require(it >= 0) }

        var marker: Int
        while (true) {
            guard()
            val at = position()
            require(end - at >= 4)
            marker = integerWord()
            if (marker == 6) break
            require(marker in 16_000..MAX_TYPE && objectCount < capacity && end - position() >= 8)
            integerWord() // Local record identifier is not assumed unique.
            val n = integerWord()
            require(n in 0..tags.size && n.toLong() * 12 <= end - position())
            require(objectFields <= MAX_FIELDS - n)
            offsets[objectCount] = at.toInt()
            types[objectCount++] = marker
            objectFields += n
            repeat(n) { i ->
                val t = integerWord()
                val v = doubleWord()
                tags[i] = t
                values[i] = v
                kinds[i] = 0
                when (t) {
                    in 0..4 -> Unit
                    5 -> {
                        val k = string(v)
                        if (k != null) kinds[i] = k
                        else if (v == 0.0) zeroFields++
                        else { arrayRef(v); taggedArrays++ }
                    }
                    6 -> arrayRef(v)
                    else -> typedRef(v, t)
                }
            }
            if (marker == 16924 && n == 4 && tags[0] == 3 && tags[1] == 5 &&
                tags[2] == 5 && tags[3] == 5 && kinds[1] == LABEL_KEY &&
                string(values[2]) != null && string(values[3]) != null) {
                moduleRows++
                val topic = kinds[3] - 1
                if (topic in engines.indices) {
                    if (kinds[2] == ECM) engines[topic]++ else others[topic]++
                }
            }
            if (marker == 17157 && n == 3 && tags[0] == 3 && tags[1] == 5 && tags[2] == 6 &&
                kinds[1] in T43..FPCM) {
                val offset = reference(values[2])
                require(selections.size < 100_000 || selections.containsKey(offset))
                val selection = selections.getOrPut(offset) { Selection() }
                if (kinds[1] == T43) selection.t43++ else selection.fpcm++
            }
            if (marker == 17423 && n == 4 && tags[0] == 3 && tags[1] == 5 &&
                tags[2] == 6 && tags[3] == 6 && kinds[1] == ZETA_E39) zeta++
        }
        require(objectCount > 0)
        // All explicitly typed references in the first region must resolve
        // to an object boundary of the advertised type.
        for (pair in deferred) {
            guard()
            val i = objectIndex((pair ushr 32).toInt())
            require(types[i] == pair.toInt())
        }
        while (true) {
            guard()
            val at = position() - 4 // The marker was already read.
            require(marker == 6 && arrayCount < MAX_RECORDS && end - position() >= 12)
            expectedArrays.clear(bit(at.toInt()))
            integerWord()
            val type = integerWord()
            val n = integerWord()
            require((type == 1 || type == 3 || type == 4 || type == 5 || type in 16_000..MAX_TYPE) &&
                n in 0..100_000 && n.toLong() * 8 <= end - position())
            require(arrayValues <= MAX_FIELDS - n)
            arrayCount++
            arrayValues += n
            var hasRule = false
            repeat(n) {
                val value = doubleWord()
                when (type) {
                    1, 3, 4 -> Unit
                    5 -> {
                        val k = string(value)
                        if (k == null) {
                            require(value == 0.0)
                            zeroValues++
                        } else if (k == RULE) hasRule = true
                    }
                    else -> {
                        val i = objectIndex(reference(value))
                        // Original GM sources contain two such disagreements.
                        // Preserve the count; do not silently repair the type.
                        if (types[i] != type) mismatches++
                    }
                }
            }
            if (hasRule) selections[at.toInt()]?.let {
                t43Links += it.t43
                fpcmLinks += it.fpcm
            }
            if (position() == end) break
            require(end - position() >= 4)
            marker = integerWord()
        }
        require(arrayCount > 0 && expectedArrays.isEmpty())
        guard()
        return Report(objectCount, objectFields, arrayCount, arrayValues, zeroFields,
            taggedArrays, zeroValues, mismatches, moduleRows,
            topicKeys.mapIndexed { i, topic -> topic to ModuleCount(engines[i], others[i]) }.toMap(),
            t43Links, fpcmLinks, zeta)
    }
}
