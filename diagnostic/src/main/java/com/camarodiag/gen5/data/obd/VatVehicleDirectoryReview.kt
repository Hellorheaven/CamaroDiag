package com.camarodiag.gen5.data.obd

/** Observed vehicle directory framing, restricted to a documentary inventory.
 * Numeric row identifiers are not unique; only aligned record positions are used.
 * This reader never evaluates vehicle selection conditions or changes a profile.
 */
object VatVehicleDirectoryReview {
    enum class Market { GLOBAL, CHINA }
    enum class Engine { LFX, L99, LS3, LSA }
    data class Options(
        val market: Market, val questionGroups: Int,
        val engineChoices: Int, val engines: Set<Engine>,
        val transmissionChoices: Int, val automatic: Boolean, val manual: Boolean
    )
    /** Exact local directory positions, not evaluated options or CAN addresses. */
    data class ChoicePosition(val label: String, val rowPosition: Int)
    data class QuestionPosition(val groupPosition: Int, val choices: List<ChoicePosition>)
    data class VehiclePosition(val rowPosition: Int, val rootGroupPosition: Int,
        val questions: List<QuestionPosition>)
    data class LocalPositions(val vehicles: List<VehiclePosition>, val truncated: Boolean)
    data class Report(
        val rows: Int, val namedRows: Int, val propertyPairs: Int,
        val childGroups: Int, val camaro2012: List<Options>, val localPositions: LocalPositions? = null
    )
    private const val GLOBAL = 1
    private const val CHINA = 2
    private const val ENGINE_QUESTION = 3
    private const val TRANSMISSION_QUESTION = 4
    private const val LFX = 5
    private const val L99 = 6
    private const val LS3 = 7
    private const val LSA = 8
    private const val AUTOMATIC = 9
    private const val MANUAL = 10

    internal fun classify(text: String): Int = when (text) {
        "2012 Chevrolet Camaro (Global)" -> GLOBAL
        "2012 Chevrolet Camaro (China)" -> CHINA
        "Engine Identifier" -> ENGINE_QUESTION
        "Transmission Type" -> TRANSMISSION_QUESTION
        "3.6L (LFX)" -> LFX
        "6.2L (L99)" -> L99
        "6.2L (LS3)" -> LS3
        "6.2L (LSA)" -> LSA
        "Automatic" -> AUTOMATIC
        "Manual" -> MANUAL
        else -> 0
    }

    /** Consume the three structural regions, not the opaque suffix. */
    internal fun inspect(start: Long, limit: Long, position: () -> Long,
        word: () -> Long, stringKind: (Int) -> Int?, guard: () -> Unit): Report {
        require(position() == start && start >= 0 && limit - start >= 44 &&
            limit <= 512L * 1024 * 1024)
        val root = LongArray(11) { word() }
        val recordStart = start + 44
        val propertyStart = root[9]
        val childStart = root[10]
        val childEnd = root[5]
        require(recordStart < propertyStart && propertyStart < childStart &&
            childStart < childEnd && childEnd <= limit)
        require((propertyStart-recordStart)%44L==0L &&
            (childStart-propertyStart)%8L==0L && (childEnd-childStart)%16L==0L)
        val rowCount = ((propertyStart-recordStart)/44L).toInt()
        val properties = ((childStart-propertyStart)/8L).toInt()
        val groups = ((childEnd-childStart)/16L).toInt()
        require(rowCount in 1..500_000 && properties in 1..2_000_000 && groups in 1..500_000)

        fun kind(pointer: Long, optional: Boolean): Int {
            if (optional && pointer == 0L) return 0
            require(pointer in 1L..Int.MAX_VALUE.toLong())
            return requireNotNull(stringKind(pointer.toInt())) { "Unknown VAT directory string" }
        }
        fun checkProperties(count: Long, pointer: Long) {
            require(count in 1L..128L && pointer in propertyStart until childStart &&
                (pointer-propertyStart)%8L==0L && pointer+count*8L<=childStart)
        }
        fun childIndex(pointer: Long): Int {
            if (pointer==0L) return -1
            require(pointer in childStart until childEnd && (pointer-childStart)%16L==0L)
            return ((pointer-childStart)/16L).toInt()
        }
        fun recordIndex(pointer: Long, count: Long): Int {
            require(count in 1L..rowCount.toLong() && pointer in recordStart until propertyStart &&
                (pointer-recordStart)%44L==0L && pointer+count*44L<=propertyStart)
            return ((pointer-recordStart)/44L).toInt()
        }
        checkProperties(root[8],root[9])
        require(childIndex(root[10])==0)
        val names = ByteArray(rowCount)
        val children = IntArray(rowCount)
        val targets = ArrayList<Int>()
        var named = 0
        repeat(rowCount) { i ->
            guard()
            word() // Identifier can repeat.
            val name = word()
            if (name!=0L) named++
            val k = kind(name,true)
            names[i]=k.toByte()
            if (k==GLOBAL || k==CHINA) {
                require(targets.size<128)
                targets.add(i)
            }
            repeat(6) { word() } // Semantics not yet established.
            val count = word()
            checkProperties(count,word())
            children[i]=childIndex(word())
        }
        require(position()==propertyStart)
        repeat(properties) {
            guard()
            kind(word(),false)
            kind(word(),false)
        }
        require(position()==childStart)
        val question = ByteArray(groups)
        val first = IntArray(groups)
        val count = IntArray(groups)
        repeat(groups) { i ->
            guard()
            question[i]=kind(word(),true).toByte()
            kind(word(),true) // Prompt, not an instruction to execute.
            val n=word()
            first[i]=recordIndex(word(),n)
            count[i]=n.toInt()
        }
        require(position()==childEnd)

        val localVehicles = ArrayList<VehiclePosition>()
        var retained = 0
        var truncated = false
        fun rowPosition(row: Int) = (recordStart + row * 44L).toInt()
        fun groupPosition(group: Int) = (childStart + group * 16L).toInt()
        val selections=targets.map { target ->
            guard()
            val rootGroup=children[target]
            require(rootGroup>=0)
            val groupIndices=LinkedHashSet<Int>()
            // Only the directly observed question layer of this vehicle entry.
            // No recursive traversal or evaluation of opaque conditions.
            repeat(count[rootGroup]) { i ->
                val row=first[rootGroup]+i
                if (children[row]>=0) groupIndices.add(children[row])
            }
            val localQuestions = ArrayList<QuestionPosition>()
            val engines=linkedSetOf<Engine>()
            var engineCount=0
            var transmissionCount=0
            var automatic=false
            var manual=false
            for (g in groupIndices) {
                guard()
                val q = question[g].toInt()
                if (q == ENGINE_QUESTION || q == TRANSMISSION_QUESTION) {
                    val localChoices = ArrayList<ChoicePosition>()
                    // Retain only recognized choices, without reconstructing a
                    // combination of engine and transmission across groups.
                    repeat(count[g]) { j ->
                        if (j % 4096 == 0) guard()
                        val row = first[g] + j
                        val label = when (q) {
                            ENGINE_QUESTION -> when (names[row].toInt()) {
                                LFX -> "LFX"
                                L99 -> "L99"
                                LS3 -> "LS3"
                                LSA -> "LSA"
                                else -> null
                            }
                            else -> when (names[row].toInt()) {
                                AUTOMATIC -> "Automatic"
                                MANUAL -> "Manual"
                                else -> null
                            }
                        }
                        if (label != null) {
                            if (retained < 4096 && localChoices.size < 128) {
                                localChoices.add(ChoicePosition(label, rowPosition(row)))
                                retained++
                            } else truncated = true
                        }
                    }
                    if (retained < 4096 && localQuestions.size < 128) {
                        localQuestions.add(QuestionPosition(groupPosition(g), localChoices))
                        retained++
                    } else truncated = true
                }
                when(q) {
                    ENGINE_QUESTION -> {
                        engineCount+=count[g]
                        repeat(count[g]) { j ->
                            when(names[first[g]+j].toInt()) {
                                LFX -> engines.add(Engine.LFX)
                                L99 -> engines.add(Engine.L99)
                                LS3 -> engines.add(Engine.LS3)
                                LSA -> engines.add(Engine.LSA)
                            }
                        }
                    }
                    TRANSMISSION_QUESTION -> {
                        transmissionCount+=count[g]
                        repeat(count[g]) { j ->
                            when(names[first[g]+j].toInt()) {
                                AUTOMATIC -> automatic=true
                                MANUAL -> manual=true
                            }
                        }
                    }
                }
            }
            localVehicles.add(VehiclePosition(rowPosition(target), groupPosition(rootGroup), localQuestions))
            Options(if(names[target].toInt()==GLOBAL) Market.GLOBAL else Market.CHINA,
                groupIndices.size,engineCount,engines.toSet(),transmissionCount,automatic,manual)
        }
        return Report(rowCount,named,properties,groups,selections,LocalPositions(localVehicles,truncated))
    }
}
