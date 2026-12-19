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
    enum class DefinitionTopic {
        ECM_SENSOR, ECM_LEARN, ECM_RESET, ECM_ALCOHOL, ECM_FREEZE_ODOMETER,
        ECM_HISTORY, BCM_ODOMETER, IPC_ODOMETER, ECM_GENERIC_ODOMETER
    }
    data class DefinitionCount(val labelRows: Int, val distinctKeys: Int, val matchingDefinitions: Int)
    /** Shared source OBJECT POSITIONS between module-labelled Odometer menus.
     * A shared definition is NOT a shared physical ECU, address, storage or
     * independent measured total-odometer value. */
    data class OdometerAliasAudit(
        val uniqueDefinitionPositions: Int,
        val sharedBcmIpc: Int,
        val sharedBcmEcm: Int,
        val sharedIpcEcm: Int,
        val sharedAllThree: Int
    ) {
        val independentVehicleStorageVerified get() = false
        val permitsOdometerRead get() = false
    }
    data class DefinitionAudit(
        val topics: Map<DefinitionTopic, DefinitionCount>,
        val odometerAliases: OdometerAliasAudit? = null
    ) {
        val vehicleApplicabilityVerified get() = false
        val permitsProgramming get() = false
    }
    enum class HvacTopic {
        BLOWER_SWITCH, AC_SWITCH, AIR_INLET, AIR_MODE, TEMPERATURE_DOOR,
        REAR_DEFOG, INDICATOR, LEARN_OR_CONFIGURATION, OBSERVATION
    }
    data class HvacCount(val moduleRows: Int, val distinctKeys: Int, val matchingDefinitions: Int,
        val dataParents: Int, val controlParents: Int, val otherParents: Int,
        val controlParentsWithDefinition: Int = 0)
    /** Local structural field candidates, never a service ID or an executable profile.
     * Seven positions are kept independently because the original tag sequence
     * does not by itself identify which field is an identifier or a width. */
    data class ScalarField(val index: Int, val tag: Int, val value: Double)
    data class ObjectCandidate(val position: Int, val scalarFields: List<ScalarField>)
    /** Exact structural navigation -> optional parent -> typed array -> label row.
     * The final key/label join is documentary, not an evaluated vehicle selection. */
    data class MenuNavigationPath(val reference: VatNavigationReview.SourceReference,
        val arrayPosition: Int, val labelRowPosition: Int, val parentCategory: Int?)
    data class NumericFieldCandidate(
        val topic: String, val linkedControlParent: Boolean,
        val numericFields: List<Double>, val conversionArrayCounts: List<Int?>,
        val definitionPosition: Int, val keyStringPosition: Int, val labelStringPosition: Int,
        val numericArrayPosition: Int, val numericObjectPosition: Int,
        val conversionArrayPositions: List<Int>, val definitionKey: String? = null,
        val controlParentPositions: List<Int> = emptyList(),
        val conversionObjects: List<ObjectCandidate?> = emptyList(),
        val controlParents: List<ObjectCandidate> = emptyList(),
        val moduleStringPosition: Int? = null, val moduleLabel: String? = null,
        val exactLabel: String? = null,
        val navigationReferences: List<VatNavigationReview.SourceReference> = emptyList(),
        val menuNavigationPaths: List<MenuNavigationPath> = emptyList(),
        val moduleNavigationReferences: List<VatNavigationReview.SourceReference> = emptyList(),
        val sharedFamilySourceIndices: List<Int> = emptyList(),
        val sharedSelectionSourceIndices: List<Int> = emptyList()
    )
    data class LocalNumericEvidence(val rows: List<NumericFieldCandidate>,
        val unresolvedDefinitions: Int, val truncated: Boolean) {
        val permitsTransmission get() = false
    }
    data class HvacAudit(val topics: Map<HvacTopic, HvacCount>) {
        val vehicleApplicabilityVerified get() = false
        val permitsActuation get() = false
    }
    data class ParentCount(val dataLists: Int, val freezeFrameLists: Int,
        val controlParameters: Int, val otherParents: Int)
    data class ParentAudit(val distinctParents: Int,
        val topics: Map<VatStringTableReview.Topic, ParentCount>)
    enum class SelectionKind { LFX_T43, LFX_FPCM, ZETA_E39 }
    data class SelectionSource(val kind: SelectionKind, val objectPosition: Int,
        val conditionStringPosition: Int, val arrayPositions: List<Int>,
        val navigationReferences: List<VatNavigationReview.SourceReference> = emptyList())
    data class LocalSelectionEvidence(val rows: List<SelectionSource>, val truncated: Boolean)
    enum class EcmFamily { E39, E39A }
    data class FamilySource(val family: EcmFamily, val reference: VatNavigationReview.SourceReference,
        val moduleNodePosition: Int, val choiceArrayPosition: Int, val choicePosition: Int)
    data class LocalFamilyEvidence(val rows: List<FamilySource>, val truncated: Boolean)
    data class Report(
        val objects: Int, val objectFields: Int, val arrays: Int, val arrayValues: Int,
        val zeroStringFields: Int, val stringTaggedArrayReferences: Int,
        val zeroStringArrayValues: Int, val typedArrayMismatches: Int,
        val moduleRows: Int, val topics: Map<VatStringTableReview.Topic, ModuleCount>,
        val lfxT43Links: Int, val lfxFpcmLinks: Int, val zetaE39Conditions: Int,
        val parentAudit: ParentAudit? = null, val definitionAudit: DefinitionAudit? = null,
        val hvacAudit: HvacAudit? = null,
        val localNumericEvidence: LocalNumericEvidence? = null,
        val localSelectionEvidence: LocalSelectionEvidence? = null,
        val localFamilyEvidence: LocalFamilyEvidence? = null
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
    private const val FREEZE_LIST = 13
    private const val BCM = 14
    private const val IPC = 15
    private const val GENERIC_ODOMETER = 16
    private const val E39_CHOICE = 17
    private const val E39A_CHOICE = 18
    private const val MODULE_NODE = 19
    private const val HVAC = 20
    private const val HVAC_LABEL_BASE = 21
    // Exact candidate menu labels, not a wire definition. A label may occur
    // both in data and control menus; retain their parent counts separately.
    private fun hvacTopic(text: String): HvacTopic? = when (text) {
        "Blower Motor Switch" -> HvacTopic.BLOWER_SWITCH
        "A/C Switch" -> HvacTopic.AC_SWITCH
        "Air Recirculation Mode Switch", "Air Recirculation Door Motor Direction",
        "Recirculation Door" -> HvacTopic.AIR_INLET
        "Mode Door Motor Command", "Mode Door Position" -> HvacTopic.AIR_MODE
        "Left Temperature Door Motor Direction", "Left Temperature Door Position" -> HvacTopic.TEMPERATURE_DOOR
        "Rear Defog" -> HvacTopic.REAR_DEFOG
        "A/C Indicator", "Air Recirculation LED", "Front Defrost Indicator",
        "Rear Defog Indicator", "Rear Defogger Indicator", "Blower Speed Indicator 1-6" -> HvacTopic.INDICATOR
        "HVAC Actuators", "HVAC Afterblow Configuration" -> HvacTopic.LEARN_OR_CONFIGURATION
        "A/C Compressor Clutch Status", "A/C Request Signal", "Blower Motor Speed",
        "Desired Left Temperature", "Desired Left Temperature Motor Door Position",
        "Front Defrost Switch", "Floor Mode Switch", "Bi-level Switch",
        "Instrument Panel Vents switch", "Rear Defogger Switch",
        "Recirculation Door Motor Direction" -> HvacTopic.OBSERVATION
        else -> null
    }
    private fun isHvacLabel(kind: Int) = kind in HVAC_LABEL_BASE until HVAC_LABEL_BASE + HvacTopic.entries.size
    private fun hasFamily(text: String, family: String): Boolean {
        val prefix = "Engine Control Module\$" + family
        return text.startsWith(prefix) && (text.length == prefix.length ||
            !text[prefix.length].let { it.isLetterOrDigit() || it == '_' })
    }
    private val key = Regex("[0-9]+_[0-9]+(?:_[0-9]+)*")
    val topicKeys get() = VatStringTableReview.Topic.entries.filter { it != VatStringTableReview.Topic.LFX_2012_RULE }

    internal fun isDefinitionKey(text: String): Boolean = text.length <= 64 && key.matches(text)

    internal fun isNumericContextLabel(text: String): Boolean {
        val kind = classify(text)
        return kind == ECM || kind == HVAC || kind in 1..6 || isHvacLabel(kind)
    }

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
        "Body Control Module" -> BCM
        "Instrument Cluster" -> IPC
        "HVAC Control Module", "Heating, Ventilation and Air Conditioning Control Module",
        "Heating Ventilation and Air Conditioning Control Module",
        "Remote Heater and Air Conditioning Control Module" -> HVAC
        "Odometer" -> GENERIC_ODOMETER
        "Module Data Node" -> MODULE_NODE
        "Freeze Frame/Failure Records" -> FREEZE_LIST
        "Transmission Control Module\$TCM - T43-6L" -> T43
        "Fuel Pump Control Module\$FPCM" -> FPCM
        else -> when {
            hasFamily(text,"E39") -> E39_CHOICE
            hasFamily(text,"E39A") -> E39A_CHOICE
            hvacTopic(text) != null -> HVAC_LABEL_BASE + requireNotNull(hvacTopic(text)).ordinal
            isDefinitionKey(text) -> LABEL_KEY
            else -> 0
        }
    }

    /** Read exactly the graph section through the caller's bounded little-endian stream. */
    internal fun inspect(
        start: Long, end: Long, position: () -> Long, word: () -> Long,
        stringKind: (Int) -> Int?, guard: () -> Unit,
        navigation: VatNavigationReview.Index? = null,
        definitionKeyAt: ((Int) -> String?)? = null,
        contextLabelAt: ((Int) -> String?)? = null
    ): Report {
        require(position() == start && start >= 0 && end > start && end <= 512L * 1024 * 1024)
        require((end - start) % 4L == 0L)
        val capacity = minOf(MAX_RECORDS.toLong(), (end - start) / 12).toInt()
        val offsets = IntArray(capacity)
        val types = IntArray(capacity)
        // One bit per aligned candidate array position, not a graph-sized
        // hash map of millions of boxed edges. No raw bytes are retained.
        val expectedArrays = BitSet()
        // 2026 nine-field definitions add a tag-6 pointer. In the exact GM
        // Global 2026.06.06 source all these targets are empty type-5 arrays;
        // never infer that they contain a parameter, service or action.
        val expectedEmptyDefinitionArrays = BitSet()
        val deferred = ArrayList<Long>()
        data class Selection(var t43: Int = 0, var fpcm: Int = 0)
        val selections = HashMap<Int, Selection>()
        data class SelectionOwner(val kind: SelectionKind, val position: Int)
        val selectionOwners = HashMap<Int, MutableList<SelectionOwner>>()
        val selectionSources = ArrayList<SelectionSource>()
        var retainedSelectionOwners = 0
        var selectionTruncated = false
        fun retainSelection(source: SelectionSource) {
            if (selectionSources.size < 4096) selectionSources.add(source)
            else selectionTruncated = true
        }
        // Only retain edges for the four observed immediate-parent shapes.
        // Entries are grouped by owner in stream order, allowing exact deduplication
        // without retaining the complete OEM graph.
        data class ParentEdge(val owner: Int, val array: Int, val category: Int)
        val parentEdges = ArrayList<ParentEdge>()
        val targetTopics = HashMap<Int, Int>()
        val targetArrays = HashMap<Int, Int>()
        val hvacTargetRows = HashMap<Int, Int>()
        val hvacTargetArrays = HashMap<Int, Int>()
        val hvacRowKeys = HashMap<Int, Long>()
        val hvacMatchedArrays = HashMap<Int, Int>()
        val hvacKeys = HashMap<Long, Int>()
        val hvacDefinitions = HashMap<Long, Int>()
        val hvacRows = IntArray(HvacTopic.entries.size)
        data class CandidateDefinition(val position: Int, val key: Long, val labelKind: Int, val numericArray: Int,
            val conversionA: Int, val conversionB: Int)
        val candidateDefinitions = ArrayList<CandidateDefinition>()
        val numericObjects = HashMap<Int, List<Double>>()
        val numericArrays = HashMap<Int, Int>()
        val conversionArrays = HashMap<Int, Int>()
        // Primitive arrays retain just scalar fields, not complete OEM objects.
        data class PackedScalars(val indicesAndTags: IntArray, val numbers: DoubleArray)
        fun unpack(position: Int, data: PackedScalars) = ObjectCandidate(position,
            data.indicesAndTags.indices.map { i ->
                ScalarField(data.indicesAndTags[i] ushr 8, data.indicesAndTags[i] and 255, data.numbers[i])
            })
        val conversionObjects = HashMap<Int, PackedScalars>()
        val conversionObjectByArray = HashMap<Int, Int>()
        val controlObjects = HashMap<Int, PackedScalars>()
        // A shared definition is not a shared control path. Keep the exact
        // module string-group position as part of the documentary binding.
        data class ModuleBinding(val key: Long, val modulePosition: Int)
        val bindingsByRow = HashMap<Int, ModuleBinding>()
        val modulesByKey = HashMap<Long, MutableSet<Int>>()
        val controlKeys = HashSet<ModuleBinding>()
        val controlPositions = HashMap<ModuleBinding, MutableSet<Int>>()
        var retainedControlPositions = 0
        val ecmExactKeys = HashSet<Long>()
        val ecmRowKeys = HashMap<Int, Long>()
        val ecmDefinitionKeys = HashSet<Long>()
        val conversionTags = intArrayOf(2,5,4,4,5,5,6,6)
        var numericTruncated = false
        // Join exact string group pointers, not the broad topic classification.
        fun hvacKey(key: Double, label: Double): Long =
            (key.toLong() shl 32) or label.toLong()
        val familyChoices = HashMap<Int,Int>()
        val moduleNodes = HashMap<Int,Int>()
        val familyArrays = HashMap<Int,Int>()
        val indexedModuleArrays = HashMap<Int,IntArray>()
        val choiceRowsByArray = HashMap<Int, MutableSet<Int>>()
        var retainedChoiceRows = 0
        var familyTruncated = false
        var indexedValues = 0
        // Join exact documentary key + label, never numeric request identifiers.
        // Count each definition once per module/label even when several label
        // records refer to the same key. Definitions can precede their labels.
        val definitionKeyCounts = HashMap<Long, Int>()
        val definitionTargets = HashMap<Long, Int>()
        val definitionLabelRows = IntArray(DefinitionTopic.entries.size)
        fun joinKey(pointer: Double, label: Int): Long {
            require(pointer in 1.0..Int.MAX_VALUE.toDouble() && pointer == pointer.toInt().toDouble())
            return (pointer.toLong() shl 8) or label.toLong()
        }
        fun definitionTopic(module: Int, label: Int): Int = when {
            module == ECM && label in 1..6 -> label - 1
            module == BCM && label == GENERIC_ODOMETER -> DefinitionTopic.BCM_ODOMETER.ordinal
            module == IPC && label == GENERIC_ODOMETER -> DefinitionTopic.IPC_ODOMETER.ordinal
            module == ECM && label == GENERIC_ODOMETER -> DefinitionTopic.ECM_GENERIC_ODOMETER.ordinal
            else -> -1
        }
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
            navigation?.markBoundary(at.toInt())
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
                if ((kinds[2] == ECM && kinds[3] in 1..6) ||
                    (kinds[2] == HVAC && isHvacLabel(kinds[3]))) {
                    require(bindingsByRow.size < 100_000)
                    val key = hvacKey(values[1], values[3])
                    val module = values[2].toInt()
                    bindingsByRow[at.toInt()] = ModuleBinding(key, module)
                    modulesByKey.getOrPut(key) { linkedSetOf() }.add(module)
                }
                val definitionTopic = definitionTopic(kinds[2], kinds[3])
                if (definitionTopic >= 0) {
                    definitionLabelRows[definitionTopic]++
                    val key = joinKey(values[1], kinds[3])
                    require(definitionTargets.size < 100_000 || definitionTargets.containsKey(key))
                    definitionTargets[key] = (definitionTargets[key] ?: 0) or (1 shl definitionTopic)
                }
                if (kinds[2] == HVAC && isHvacLabel(kinds[3])) {
                    val topic = kinds[3] - HVAC_LABEL_BASE
                    hvacRows[topic]++
                    require(hvacTargetRows.size < 100_000)
                    hvacTargetRows[at.toInt()] = 1 shl topic
                    val key = hvacKey(values[1], values[3])
                    hvacKeys[key] = topic
                    hvacRowKeys[at.toInt()] = key
                }
                val topic = kinds[3] - 1
                if (topic in engines.indices) {
                    if (kinds[2] == ECM) {
                        engines[topic]++
                        val exactKey = hvacKey(values[1], values[3])
                        ecmExactKeys.add(exactKey)
                        ecmRowKeys[at.toInt()] = exactKey
                        require(targetTopics.size < 100_000)
                        targetTopics[at.toInt()] = 1 shl topic
                    } else others[topic]++
                }
            }
            // The original 2024 definition has eight fields. GM Global
            // 2026.06.06 contains the same first eight tags followed by one
            // extra array reference (tag 6). Its meaning remains opaque: the
            // graph parser must prove it points to an EMPTY type-5 array,
            // as independently observed on all 76,450 such 2026 records.
            // This join uses ONLY the common key/label fields.
            if (marker == 17297 && n == 9 && tags[0] == 5 && tags[1] == 6 &&
                tags[2] == 6 && tags[3] == 3 && tags[4] == 6 && tags[5] == 5 &&
                tags[6] == 5 && tags[7] == 5) {
                require(tags[8] == 6) { "Unsupported nine-field VAT definition tag" }
                expectedEmptyDefinitionArrays.set(bit(reference(values[8])))
            }
            if (marker == 17297 && (n == 8 || (n == 9 && tags[8] == 6)) &&
                tags[0] == 5 && tags[1] == 6 && tags[2] == 6 && tags[3] == 3 &&
                tags[4] == 6 && tags[5] == 5 && tags[6] == 5 && tags[7] == 5 &&
                kinds[0] == LABEL_KEY && (kinds[5] in 1..6 || kinds[5] == GENERIC_ODOMETER || isHvacLabel(kinds[5]))) {
                if (candidateDefinitions.size < 100_000) {
                    candidateDefinitions.add(CandidateDefinition(
                        at.toInt(), hvacKey(values[0], values[5]),
                        kinds[5], reference(values[1]), reference(values[2]), reference(values[4])))
                } else numericTruncated = true
                val isHvac = isHvacLabel(kinds[5])
                if (!isHvac && kinds[5] in 1..6) ecmDefinitionKeys.add(hvacKey(values[0], values[5]))
                val key = if (isHvac) hvacKey(values[0], values[5]) else joinKey(values[0], kinds[5])
                val counts = if (isHvac) hvacDefinitions else definitionKeyCounts
                require(counts.size < 100_000 || counts.containsKey(key))
                counts[key] = (counts[key] ?: 0) + 1
            }
            if (marker == 17283 && n == 8 && (0..6).all { tags[it] == 3 } && tags[7] == 5) {
                if (numericObjects.size < 100_000) numericObjects[at.toInt()] = (0..6).map { values[it] }
                else numericTruncated = true
            }
            fun packedScalars(): PackedScalars {
                val count = (0 until n).count { tags[it] <= 4 }
                val fields = IntArray(count)
                val numbers = DoubleArray(count)
                var j = 0
                for (i in 0 until n) if (tags[i] <= 4) {
                    fields[j] = (i shl 8) or tags[i]
                    numbers[j++] = values[i]
                }
                return PackedScalars(fields, numbers)
            }
            if (marker == 17276 && n == 8 && (0..7).all { tags[it] == conversionTags[it] }) {
                if (conversionObjects.size < 100_000) conversionObjects[at.toInt()] = packedScalars()
                else numericTruncated = true
            }
            if (marker == 16982) {
                if (controlObjects.size < 100_000) controlObjects[at.toInt()] = packedScalars()
                else numericTruncated = true
            }
            val parentCategory = when (marker) {
                17355 -> if (n == 5 && tags[3] == 5 && kinds[3] == FREEZE_LIST) 1 else 0
                16982 -> 2
                17319, 10601131 -> 3
                else -> -1
            }
            if (parentCategory >= 0) repeat(n) { i ->
                if (tags[i] == 6) {
                    require(parentEdges.size < 500_000)
                    parentEdges.add(ParentEdge(at.toInt(), reference(values[i]), parentCategory))
                }
            }
            if (navigation != null && n == 3 && tags[0] == 3 && tags[1] == 5 && tags[2] == 6) {
                if (marker == 17157 && kinds[1] in E39_CHOICE..E39A_CHOICE) {
                    require(familyChoices.size < 100_000)
                    familyChoices[at.toInt()] = if(kinds[1]==E39_CHOICE)1 else 2
                }
                if (marker == 17160 && kinds[1] == MODULE_NODE) {
                    require(moduleNodes.size < 100_000)
                    moduleNodes[at.toInt()] = reference(values[2])
                }
            }
            if (marker == 17157 && n == 3 && tags[0] == 3 && tags[1] == 5 && tags[2] == 6 &&
                kinds[1] in T43..FPCM) {
                val offset = reference(values[2])
                require(selections.size < 100_000 || selections.containsKey(offset))
                val selection = selections.getOrPut(offset) { Selection() }
                if (kinds[1] == T43) selection.t43++ else selection.fpcm++
                if (retainedSelectionOwners < 4096) {
                    selectionOwners.getOrPut(offset) { arrayListOf() }.add(SelectionOwner(
                        if (kinds[1] == T43) SelectionKind.LFX_T43 else SelectionKind.LFX_FPCM, at.toInt()))
                    retainedSelectionOwners++
                } else selectionTruncated = true
            }
            if (marker == 17423 && n == 4 && tags[0] == 3 && tags[1] == 5 &&
                tags[2] == 6 && tags[3] == 6 && kinds[1] == ZETA_E39) {
                zeta++
                retainSelection(SelectionSource(SelectionKind.ZETA_E39, at.toInt(), values[1].toInt(),
                    listOf(reference(values[2]), reference(values[3]))))
            }
        }
        require(objectCount > 0)
        // All explicitly typed references in the first region must resolve
        // to an object boundary of the advertised type.
        for (pair in deferred) {
            guard()
            val i = objectIndex((pair ushr 32).toInt())
            require(types[i] == pair.toInt())
        }
        // Keep only arrays referenced by matched candidate definitions, not
        // millions of other arrays. Numeric objects can precede their definitions.
        val familyArrayTargets = moduleNodes.values.toHashSet()
        val numericTargets = candidateDefinitions.mapTo(HashSet()) { it.numericArray }
        val conversionTargets = HashSet<Int>()
        candidateDefinitions.forEach { conversionTargets.add(it.conversionA); conversionTargets.add(it.conversionB) }
        val hvacKeysByArray = HashMap<Int, Set<ModuleBinding>>()
        var retainedHvacArrayKeys = 0
        // Retain exact typed label rows only for arrays directly indexed by
        // navigation or owned by a directly indexed known menu parent.
        val indexedParentsByArray = HashMap<Int, MutableSet<Pair<Int, Int>>>()
        if (navigation != null) for (edge in parentEdges) {
            guard()
            if (navigation.hasIndexedTarget(edge.owner)) {
                indexedParentsByArray.getOrPut(edge.array) { linkedSetOf() }.add(edge.owner to edge.category)
            }
        }
        data class MenuEdge(val target: Int, val array: Int, val row: Int, val category: Int?)
        val menuEdgesByBinding = HashMap<ModuleBinding, MutableSet<MenuEdge>>()
        var retainedMenuEdges = 0
        while (true) {
            guard()
            val at = position() - 4 // The marker was already read.
            require(marker == 6 && arrayCount < MAX_RECORDS && end - position() >= 12)
            expectedArrays.clear(bit(at.toInt()))
            navigation?.markBoundary(at.toInt())
            integerWord()
            val type = integerWord()
            val n = integerWord()
            require((type == 1 || type == 3 || type == 4 || type == 5 || type in 16_000..MAX_TYPE) &&
                n in 0..100_000 && n.toLong() * 8 <= end - position())
            if (expectedEmptyDefinitionArrays.get(bit(at.toInt()))) {
                require(type == 5 && n == 0) { "Unsupported nine-field VAT definition extension" }
                expectedEmptyDefinitionArrays.clear(bit(at.toInt()))
            }
            require(arrayValues <= MAX_FIELDS - n)
            arrayCount++
            arrayValues += n
            var hasRule = false
            val ruleStrings = linkedSetOf<Int>()
            var targetMask = 0
            var hvacMask = 0
            var hvacMatchedMask = 0
            val matchedKeysInArray = if (type == 16924) HashSet<ModuleBinding>() else null
            val indexedMenuArray = type == 16924 && navigation?.hasIndexedTarget(at.toInt()) == true
            val indexedMenuParents = if (type == 16924) indexedParentsByArray[at.toInt()] else null
            val numericTarget = at.toInt() in numericTargets && type == 17283 && n == 1
            val conversionTarget = at.toInt() in conversionTargets && type == 17276 && n in 0..1
            var conversionShapeValid = conversionTarget
            var familyMask = 0
            val indexed = if (type==17160 && navigation?.isEcuTarget(at.toInt())==true) {
                require(indexedValues<=1_000_000-n)
                indexedValues+=n
                IntArray(n){-1}
            } else null
            repeat(n) { index ->
                val value = doubleWord()
                when (type) {
                    1, 3, 4 -> Unit
                    5 -> {
                        val k = string(value)
                        if (k == null) {
                            require(value == 0.0)
                            zeroValues++
                        } else if (k == RULE) {
                            hasRule = true
                            if (at.toInt() in selectionOwners) {
                                if (ruleStrings.size < 128) ruleStrings.add(value.toInt())
                                else if (value.toInt() !in ruleStrings) selectionTruncated = true
                            }
                        }
                    }
                    else -> {
                        val offset = reference(value)
                        val i = objectIndex(offset)
                        if (type == 17157 && types[i] == type) {
                            val family = familyChoices[offset] ?: 0
                            familyMask = familyMask or family
                            if (family != 0 && at.toInt() in familyArrayTargets) {
                                val existing = choiceRowsByArray[at.toInt()]
                                if (existing?.contains(offset) != true) {
                                    if (retainedChoiceRows >= 1_000_000) familyTruncated = true
                                    else {
                                        choiceRowsByArray.getOrPut(at.toInt()) { linkedSetOf() }.add(offset)
                                        retainedChoiceRows++
                                    }
                                }
                            }
                        }
                        if (indexed != null && types[i] == type) indexed[index] = offset
                        if (type == 16924 && types[i] == type) {
                            targetMask = targetMask or (targetTopics[offset] ?: 0)
                            val hvacTopicMask = hvacTargetRows[offset] ?: 0
                            hvacMask = hvacMask or hvacTopicMask
                            val ecmKey = ecmRowKeys[offset]
                            if (ecmKey != null && ecmKey in ecmDefinitionKeys)
                                bindingsByRow[offset]?.let { matchedKeysInArray?.add(it) }
                            val exactKey = hvacRowKeys[offset]
                            if (exactKey != null && (hvacDefinitions[exactKey] ?: 0) > 0) {
                                hvacMatchedMask = hvacMatchedMask or hvacTopicMask
                                bindingsByRow[offset]?.let { matchedKeysInArray?.add(it) }
                            }
                            if (indexedMenuArray || indexedMenuParents != null) {
                                val binding = bindingsByRow[offset]
                                if (binding != null && binding in requireNotNull(matchedKeysInArray)) {
                                    fun retainMenuEdge(target: Int, category: Int?) {
                                        val edge = MenuEdge(target, at.toInt(), offset, category)
                                        val existing = menuEdgesByBinding[binding]
                                        if (existing?.contains(edge) == true) return
                                        if ((existing?.size ?: 0) >= 128 || retainedMenuEdges >= 100_000) {
                                            numericTruncated = true
                                            return
                                        }
                                        menuEdgesByBinding.getOrPut(binding) { linkedSetOf() }.add(edge)
                                        retainedMenuEdges++
                                    }
                                    if (indexedMenuArray) retainMenuEdge(at.toInt(), null)
                                    // Bound even the fan-out from one array. An
                                    // omitted path is explicitly marked incomplete.
                                    indexedMenuParents?.let { parents ->
                                        for ((parent, category) in parents) {
                                            guard()
                                            if ((menuEdgesByBinding[binding]?.size ?: 0) >= 128 ||
                                                retainedMenuEdges >= 100_000) {
                                                numericTruncated = true
                                                break
                                            }
                                            retainMenuEdge(parent, category)
                                        }
                                    }
                                }
                            }
                        }
                        // Original GM sources contain two such disagreements.
                        // Preserve the count; do not silently repair the type.
                        if (types[i] != type) mismatches++
                        if (numericTarget && types[i] == 17283 && numericObjects.containsKey(offset))
                            numericArrays[at.toInt()] = offset
                        if (conversionTarget) {
                            if (types[i] != 17276 || offset !in conversionObjects)
                                conversionShapeValid = false
                            else conversionObjectByArray[at.toInt()] = offset
                        }
                    }
                }
            }
            if (conversionShapeValid) conversionArrays[at.toInt()] = n
            if (matchedKeysInArray != null && matchedKeysInArray.isNotEmpty()) {
                if (retainedHvacArrayKeys <= 500_000 - matchedKeysInArray.size) {
                    retainedHvacArrayKeys += matchedKeysInArray.size
                    hvacKeysByArray[at.toInt()] = matchedKeysInArray
                } else numericTruncated = true
            }
            if (hvacMask != 0) {
                require(hvacTargetArrays.size < 100_000)
                hvacTargetArrays[at.toInt()] = hvacMask
                if (hvacMatchedMask != 0) hvacMatchedArrays[at.toInt()] = hvacMatchedMask
            }
            if (familyMask != 0) familyArrays[at.toInt()] = familyMask
            if (indexed != null) indexedModuleArrays[at.toInt()] = indexed
            if (targetMask != 0) {
                require(targetArrays.size < 100_000)
                targetArrays[at.toInt()] = targetMask
            }
            if (hasRule) selections[at.toInt()]?.let {
                t43Links += it.t43
                fpcmLinks += it.fpcm
                for (owner in selectionOwners[at.toInt()].orEmpty()) {
                    guard()
                    for (rule in ruleStrings) {
                        if (selectionSources.size >= 4096) { selectionTruncated = true; break }
                        retainSelection(SelectionSource(owner.kind, owner.position, rule, listOf(at.toInt())))
                    }
                }
            }
            if (position() == end) break
            require(end - position() >= 4)
            marker = integerWord()
        }
        require(arrayCount > 0 && expectedArrays.isEmpty() &&
            expectedEmptyDefinitionArrays.isEmpty())
        val familySources = LinkedHashSet<FamilySource>()
        var familyVisits = 0
        if (navigation != null) for ((offset, members) in indexedModuleArrays.toSortedMap()) {
            guard()
            var mask=0
            for (member in members) mask=mask or (moduleNodes[member]?.let { familyArrays[it] } ?: 0)
            if(mask==0) continue
            navigation.classifyFamily(offset,mask)
            if (familySources.size >= 4096 || familyVisits >= 1_000_000) {
                familyTruncated = true
                continue
            }
            val refs = navigation.ecuReferencesTo(offset,128)
            if (refs.truncated) familyTruncated = true
            membersLoop@ for (member in members.distinct()) {
                guard()
                val choiceArray = moduleNodes[member] ?: continue
                for (choice in choiceRowsByArray[choiceArray].orEmpty()) {
                    for (ref in refs.rows) {
                        if (familySources.size >= 4096 || familyVisits >= 1_000_000) {
                            familyTruncated = true
                            break@membersLoop
                        }
                        guard()
                        familyVisits++
                        val family = if (familyChoices.getValue(choice)==1) EcmFamily.E39 else EcmFamily.E39A
                        familySources.add(FamilySource(family,ref,member,choiceArray,choice))
                    }
                }
            }
        }
        val familyEvidence = familySources.toList()
        var emittedSelectionRefs = 0
        val selectionEvidence = selectionSources.map { source ->
            guard()
            val refs = ArrayList<VatNavigationReview.SourceReference>()
            if (navigation != null) for (target in (listOf(source.objectPosition)+source.arrayPositions).distinct()) {
                val found = navigation.referencesTo(target,minOf(128-refs.size,4096-emittedSelectionRefs))
                refs.addAll(found.rows)
                emittedSelectionRefs += found.rows.size
                if (found.truncated) { selectionTruncated = true; break }
            }
            source.copy(navigationReferences=refs)
        }
        // Only exact root/state co-occurrence, never a selection evaluation.
        fun stateKey(ref: VatNavigationReview.SourceReference) =
            (ref.rootPosition.toLong() shl 32) or ref.statePosition.toLong()
        val familyByState = HashMap<Long, MutableList<Int>>()
        familyEvidence.forEachIndexed { index, source ->
            familyByState.getOrPut(stateKey(source.reference)) { arrayListOf() }.add(index)
        }
        val selectionByState = HashMap<Long, MutableSet<Int>>()
        selectionEvidence.forEachIndexed { index, source ->
            for (ref in source.navigationReferences)
                selectionByState.getOrPut(stateKey(ref)) { linkedSetOf() }.add(index)
        }
        val parentCounts = Array(6) { IntArray(4) }
        val hvacParents = Array(HvacTopic.entries.size) { IntArray(4) }
        var hvacParentMask = 0
        var hvacMatchedParentMask = 0
        val hvacMatchedControlParents = IntArray(HvacTopic.entries.size)
        var distinctParents = 0
        var owner = -1
        var category = -1
        var mask = 0
        fun flushParent() {
            if (hvacParentMask != 0) for (i in HvacTopic.entries.indices)
                if (hvacParentMask and (1 shl i) != 0) hvacParents[i][category]++
            if (category == 2 && hvacMatchedParentMask != 0) for (i in HvacTopic.entries.indices)
                if (hvacMatchedParentMask and (1 shl i) != 0) hvacMatchedControlParents[i]++
            if (mask == 0) return
            distinctParents++
            for (i in 0 until 6) if (mask and (1 shl i) != 0) parentCounts[i][category]++
        }
        for (edge in parentEdges) {
            guard()
            if (edge.owner != owner) {
                flushParent()
                owner = edge.owner
                category = edge.category
                mask = 0
                hvacParentMask = 0
                hvacMatchedParentMask = 0
            }
            mask = mask or (targetArrays[edge.array] ?: 0)
            hvacParentMask = hvacParentMask or (hvacTargetArrays[edge.array] ?: 0)
            hvacMatchedParentMask = hvacMatchedParentMask or (hvacMatchedArrays[edge.array] ?: 0)
            if (edge.category == 2) hvacKeysByArray[edge.array]?.let { keys ->
                for (key in keys) {
                    controlKeys.add(key)
                    val existing = controlPositions[key]
                    if (existing?.contains(edge.owner) == true) continue
                    if ((existing?.size ?: 0) >= 256 || retainedControlPositions >= 500_000) {
                        numericTruncated = true
                        continue
                    }
                    controlPositions.getOrPut(key) { linkedSetOf() }.add(edge.owner)
                    retainedControlPositions++
                }
            }
        }
        flushParent()
        val parentAudit = ParentAudit(distinctParents, topicKeys.mapIndexed { i, topic ->
            val c = parentCounts[i]
            topic to ParentCount(c[0] + c[1], c[1], c[2], c[3])
        }.toMap())
        val matchedKeys = IntArray(DefinitionTopic.entries.size)
        val matchingDefinitions = IntArray(DefinitionTopic.entries.size)
        for ((key, mask) in definitionTargets) {
            guard()
            val n = definitionKeyCounts[key] ?: 0
            for (i in DefinitionTopic.entries.indices) if (mask and (1 shl i) != 0) {
                matchedKeys[i]++
                matchingDefinitions[i] += n
            }
        }
        // Multiple module-labelled menus can refer to the SAME absolute
        // definition object positions through the same key/label. Only
        // count source positions, not independent BCM/IPC/ECM measurements.
        val bcmMask = 1 shl DefinitionTopic.BCM_ODOMETER.ordinal
        val ipcMask = 1 shl DefinitionTopic.IPC_ODOMETER.ordinal
        val ecmMask = 1 shl DefinitionTopic.ECM_GENERIC_ODOMETER.ordinal
        var uniqueOdometerDefinitions = 0
        var sharedBcmIpc = 0
        var sharedBcmEcm = 0
        var sharedIpcEcm = 0
        var sharedAllThree = 0
        for ((key, mask) in definitionTargets) {
            guard()
            val n = definitionKeyCounts[key] ?: 0
            if (n == 0) continue
            val bcm = mask and bcmMask != 0
            val ipc = mask and ipcMask != 0
            val ecm = mask and ecmMask != 0
            if (bcm || ipc || ecm) uniqueOdometerDefinitions += n
            if (bcm && ipc) sharedBcmIpc += n
            if (bcm && ecm) sharedBcmEcm += n
            if (ipc && ecm) sharedIpcEcm += n
            if (bcm && ipc && ecm) sharedAllThree += n
        }
        val odometerAliases = OdometerAliasAudit(
            uniqueOdometerDefinitions, sharedBcmIpc, sharedBcmEcm,
            sharedIpcEcm, sharedAllThree
        )
        val definitionAudit = DefinitionAudit(DefinitionTopic.entries.associateWith { topic ->
            val i = topic.ordinal
            DefinitionCount(definitionLabelRows[i], matchedKeys[i], matchingDefinitions[i])
        }, odometerAliases)
        val hvacDistinct = IntArray(HvacTopic.entries.size)
        val hvacMatches = IntArray(HvacTopic.entries.size)
        for ((key, index) in hvacKeys) {
            guard()
            hvacDistinct[index]++
            hvacMatches[index] += hvacDefinitions[key] ?: 0
        }
        val hvacAudit = HvacAudit(HvacTopic.entries.associateWith { topic ->
            val i = topic.ordinal
            val p = hvacParents[i]
            HvacCount(hvacRows[i], hvacDistinct[i], hvacMatches[i], p[0] + p[1], p[2], p[3], hvacMatchedControlParents[i])
        })
        val labelRowsByBinding = HashMap<ModuleBinding, MutableList<Int>>()
        if (navigation != null) for ((position, binding) in bindingsByRow) {
            guard()
            labelRowsByBinding.getOrPut(binding) { arrayListOf() }.add(position)
        }
        val localRows = LinkedHashSet<NumericFieldCandidate>()
        var unresolved = 0
        var emittedControlPositions = 0
        var emittedNavigationReferences = 0
        var emittedMenuPaths = 0
        var emittedModuleReferences = 0
        var emittedFamilyLinks = 0
        var emittedSelectionLinks = 0
        fun conversionAt(array: Int): ObjectCandidate? {
            if (conversionArrays[array] != 1) return null
            val position = conversionObjectByArray[array] ?: return null
            return conversionObjects[position]?.let { unpack(position, it) }
        }
        for (def in candidateDefinitions) {
            guard()
            val topic = if (isHvacLabel(def.labelKind)) {
                val index = hvacKeys[def.key] ?: continue
                "HVAC_" + HvacTopic.entries[index].name
            } else {
                if (def.key !in ecmExactKeys) continue
                if (def.labelKind !in 1..6) continue
                "ECM_" + topicKeys[def.labelKind-1].name
            }
            val numericPosition = numericArrays[def.numericArray]
            val numeric = numericPosition?.let { numericObjects[it] }
            if (numericPosition == null || numeric == null) { unresolved++; continue }
            // Source positions are part of row identity: equal scalar values do not
            // make two different source definitions interchangeable.
            val keyPosition = (def.key ushr 32).toInt()
            val exactKey = definitionKeyAt?.invoke(keyPosition)?.takeIf(::isDefinitionKey)
            if (definitionKeyAt != null && exactKey == null) numericTruncated = true
            for (module in modulesByKey[def.key].orEmpty().sorted()) {
                guard()
                if (localRows.size >= 2048) { numericTruncated = true; break }
                val binding = ModuleBinding(def.key, module)
                val moduleLabel = contextLabelAt?.invoke(module)?.takeIf {
                    classify(it) == if (isHvacLabel(def.labelKind)) HVAC else ECM
                }
                val exactLabel = contextLabelAt?.invoke(def.key.toInt())?.takeIf {
                    classify(it) == def.labelKind
                }
                if (contextLabelAt != null && (moduleLabel == null || exactLabel == null)) numericTruncated = true
                val parents = controlPositions[binding]?.sorted().orEmpty()
                val retained = parents.take(4096 - emittedControlPositions)
                if (retained.size < parents.size) numericTruncated = true
                emittedControlPositions += retained.size
                val parentDetails = retained.mapNotNull { p -> controlObjects[p]?.let { unpack(p, it) } }
                if (parentDetails.size != retained.size) numericTruncated = true
                val navRefs = ArrayList<VatNavigationReview.SourceReference>()
                if (navigation != null) {
                    // Exact graph boundaries only, not evaluated vehicle/module selection.
                    val targets = linkedSetOf(def.position, def.numericArray, numericPosition,
                        def.conversionA, def.conversionB)
                    for (target in targets) {
                        guard()
                        val allowance = minOf(128-navRefs.size, 4096-emittedNavigationReferences)
                        val found = navigation.referencesTo(target, allowance)
                        navRefs.addAll(found.rows)
                        emittedNavigationReferences += found.rows.size
                        if (found.truncated) {
                            numericTruncated = true
                            break
                        }
                    }
                }
                val moduleRefs = ArrayList<VatNavigationReview.SourceReference>()
                if (navigation != null) {
                    val moduleTargets = linkedSetOf<Int>()
                    moduleTargets.addAll(labelRowsByBinding[binding].orEmpty().sorted())
                    moduleTargets.addAll(retained)
                    for (target in moduleTargets) {
                        guard()
                        val found = navigation.referencesTo(target,minOf(128-moduleRefs.size,4096-emittedModuleReferences))
                        moduleRefs.addAll(found.rows)
                        emittedModuleReferences += found.rows.size
                        if (found.truncated) { numericTruncated = true; break }
                    }
                }
                val menuPaths = ArrayList<MenuNavigationPath>()
                if (navigation != null) {
                    for (edge in menuEdgesByBinding[binding].orEmpty()) {
                        guard()
                        val allowance = minOf(128-menuPaths.size, 4096-emittedMenuPaths)
                        val found = navigation.referencesTo(edge.target, allowance)
                        for (reference in found.rows) {
                            menuPaths.add(MenuNavigationPath(reference, edge.array, edge.row, edge.category))
                        }
                        emittedMenuPaths += found.rows.size
                        if (found.truncated) {
                            numericTruncated = true
                            break
                        }
                    }
                }
                val states = (moduleRefs.asSequence() + menuPaths.asSequence().map { it.reference })
                    .map(::stateKey).toSet()
                fun sharedIndices(index: Map<Long, Collection<Int>>, allowance: Int): List<Int> {
                    val out = linkedSetOf<Int>()
                    for (state in states) for (source in index[state].orEmpty()) {
                        guard()
                        if (source in out) continue
                        if (out.size >= allowance) { numericTruncated = true; return out.sorted() }
                        out.add(source)
                    }
                    return out.sorted()
                }
                val familyLinks = sharedIndices(familyByState,minOf(128,4096-emittedFamilyLinks))
                val selectionLinks = sharedIndices(selectionByState,minOf(128,4096-emittedSelectionLinks))
                emittedFamilyLinks += familyLinks.size
                emittedSelectionLinks += selectionLinks.size
                val row = NumericFieldCandidate(topic, binding in controlKeys, numeric.toList(),
                    listOf(conversionArrays[def.conversionA], conversionArrays[def.conversionB]),
                    def.position, keyPosition, def.key.toInt(),
                    def.numericArray, numericPosition, listOf(def.conversionA, def.conversionB), exactKey, retained,
                    listOf(conversionAt(def.conversionA), conversionAt(def.conversionB)), parentDetails,
                    module, moduleLabel, exactLabel, navRefs, menuPaths, moduleRefs, familyLinks, selectionLinks)
                localRows.add(row)
            }
        }
        val numericEvidence = LocalNumericEvidence(localRows.toList(), unresolved, numericTruncated)
        guard()
        return Report(objectCount, objectFields, arrayCount, arrayValues, zeroFields,
            taggedArrays, zeroValues, mismatches, moduleRows,
            topicKeys.mapIndexed { i, topic -> topic to ModuleCount(engines[i], others[i]) }.toMap(),
            t43Links, fpcmLinks, zeta, parentAudit, definitionAudit, hvacAudit, numericEvidence,
            LocalSelectionEvidence(selectionEvidence,selectionTruncated).takeIf { it.rows.isNotEmpty() || it.truncated },
            LocalFamilyEvidence(familyEvidence,familyTruncated).takeIf { it.rows.isNotEmpty() || it.truncated })
    }
}
