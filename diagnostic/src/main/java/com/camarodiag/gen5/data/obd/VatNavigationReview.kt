package com.camarodiag.gen5.data.obd

/**
 * Documentary index and state boundaries only. Never executes state instructions,
 * interprets control arguments or retains revision labels (which may be private).
 */
object VatNavigationReview {
    data class Report(val roots: Int, val states: Int, val directoryReferences: Int,
        val objectReferences: Int, val ecuIdReferences: Int, val e39References: Int,
        val e39aReferences: Int, val bothFamilyReferences: Int,
        val distinctGraphReferences: Int = objectReferences,
        val indexedStates: Int = 0) {
        val repeatedGraphReferences get() = objectReferences - distinctGraphReferences
        val unindexedStates get() = states - indexedStates
        val vehicleApplicabilityVerified get() = false
        val permitsProgramming get() = false
    }

    /** Exact index edge, not an evaluated vehicle selection or ECU address. */
    data class SourceReference(val rootPosition: Int, val statePosition: Int, val targetPosition: Int)
    internal data class SourceReferences(val rows: List<SourceReference>, val truncated: Boolean)
    /** The (0,0,target) entry has no navigation state. */
    data class DirectoryReference(val indexPosition: Int, val rowPosition: Int)
    internal data class DirectoryReferences(val rows: List<DirectoryReference>, val truncated: Boolean)

    internal class Index(private val roots: Int, private val states: Int,
        private val directoryReferences: Int, private val objectReferences: Int,
        private val ecuIdReferences: Int, private val distinctGraphReferences: Int,
        private val indexedStates: Int, private val pending: MutableSet<Int>,
        private val ecuTargets: Map<Int, Int>, private val targetStatePairs: LongArray,
        private val stateRoots: IntArray, private val statePositions: IntArray,
        private val directoryPairs: LongArray = LongArray(0),
        private val ecuRootPositions: Set<Int> = emptySet()) {
        private var e39 = 0
        private var e39a = 0
        private var both = 0
        private val classified = HashSet<Int>()

        fun markBoundary(offset: Int) { pending.remove(offset) }
        fun isEcuTarget(offset: Int): Boolean = ecuTargets.containsKey(offset)
        fun classifyFamily(offset: Int, mask: Int) {
            require(mask in 1..3 && classified.add(offset))
            val count = ecuTargets.getValue(offset)
            if (mask and 1 != 0) e39 += count
            if (mask and 2 != 0) e39a += count
            if (mask == 3) both += count
        }
        // Exact (target, state ordinal) pairs, sorted for bounded reverse lookup.
        // Membership only; callers may use this during parsing to decide
        // which edges to retain. No reference is exposed before resolution.
        fun hasIndexedTarget(target: Int): Boolean {
            if (target < 0) return false
            val i = firstTarget(target)
            return i < targetStatePairs.size && (targetStatePairs[i] ushr 32).toInt() == target
        }
        private fun firstTarget(target: Int): Int {
            val key = target.toLong() shl 32
            var lo = 0
            var hi = targetStatePairs.size
            while (lo < hi) {
                val mid = (lo + hi) ushr 1
                if (targetStatePairs[mid] < key) lo = mid + 1 else hi = mid
            }
            return lo
        }

        fun referencesTo(target: Int, limit: Int): SourceReferences = referencesTo(target, limit, false)

        fun ecuReferencesTo(target: Int, limit: Int): SourceReferences = referencesTo(target, limit, true)

        private fun referencesTo(target: Int, limit: Int, ecuOnly: Boolean): SourceReferences {
            require(target >= 0 && limit in 0..128)
            require(target !in pending) { "Unresolved VAT navigation target" }
            var lo = firstTarget(target)
            val rows = ArrayList<SourceReference>()
            var previous = -1
            while (lo < targetStatePairs.size && (targetStatePairs[lo] ushr 32).toInt() == target) {
                val state = targetStatePairs[lo++].toInt()
                if (state == previous) continue
                if (ecuOnly && stateRoots[state] !in ecuRootPositions) continue
                if (rows.size == limit) return SourceReferences(rows, true)
                previous = state
                rows.add(SourceReference(stateRoots[state], statePositions[state], target))
            }
            return SourceReferences(rows, false)
        }

        // Only exact (0,0,row) entries, never inferred links to a state.
        fun directoryReferencesTo(row: Int, limit: Int): DirectoryReferences {
            require(row >= 0 && limit in 0..128)
            val key = row.toLong() shl 32
            var lo = 0
            var hi = directoryPairs.size
            while (lo < hi) {
                val mid = (lo + hi) ushr 1
                if (directoryPairs[mid] < key) lo = mid + 1 else hi = mid
            }
            val result = ArrayList<DirectoryReference>()
            while (lo < directoryPairs.size && (directoryPairs[lo] ushr 32).toInt() == row) {
                if (result.size == limit) return DirectoryReferences(result, true)
                result.add(DirectoryReference(directoryPairs[lo++].toInt(), row))
            }
            return DirectoryReferences(result, false)
        }

        fun finish(): Report {
            require(pending.isEmpty()) { "Unresolved VAT navigation target" }
            return Report(roots,states,directoryReferences,objectReferences,ecuIdReferences,e39,e39a,both,
                distinctGraphReferences,indexedStates)
        }
    }

    /** Root revision strings are classified during string scan, never retained here. */
    internal fun inspect(indexStart: Long, rootStart: Long, rootCount: Long, graphStart: Long,
        graphEnd: Long, directoryStart: Long, directoryRows: Int, position: () -> Long,
        word: () -> Long, stringKind: (Int) -> Int?, guard: () -> Unit): Index {
        require(position() == indexStart && rootCount in 1L..128L &&
            indexStart <= rootStart && rootStart < graphStart && graphStart < graphEnd)
        require((rootStart-indexStart)%12L==0L && (rootStart-indexStart)/12L in 1L..500_000L)
        val count = ((rootStart-indexStart)/12L).toInt()
        val rootIndices = IntArray(count)
        val stateIds = LongArray(count)
        val targets = IntArray(count)
        var directoryReferences = 0
        val directoryPairs = LongArray(count)
        var normal = 0
        val pending = HashSet<Int>()
        val directoryEnd = directoryStart+directoryRows*44L
        repeat(count) {
            guard()
            val entryPosition = position()
            val root = word()
            val state = word()
            val target = word()
            if (root==0L && state==0L) {
                require(target in directoryStart until directoryEnd && (target-directoryStart)%44L==0L)
                directoryPairs[directoryReferences++] = (target shl 32) or entryPosition
            } else {
                require(root in rootStart until rootStart+rootCount*56L && (root-rootStart)%56L==0L)
                require(target in graphStart until graphEnd && (target-graphStart)%4L==0L)
                rootIndices[normal]=((root-rootStart)/56L).toInt()
                stateIds[normal]=state
                targets[normal++]=target.toInt()
                pending.add(target.toInt())
            }
        }
        require(position()==rootStart)
        val roots = rootCount.toInt()
        val ecuRoot = BooleanArray(roots)
        val stateCounts = IntArray(roots)
        var next = rootStart+rootCount*56L
        var states = 0
        require(next<=graphStart)
        repeat(roots) { i ->
            guard()
            word() // Local numeric field; no semantics assumed.
            val label=word()
            require(label in 1L..Int.MAX_VALUE.toLong())
            ecuRoot[i]=requireNotNull(stringKind(label.toInt()))==1
            repeat(4) { word() }
            val n=word()
            val pointer=word()
            repeat(6) { word() } // Opaque revision bytes, discarded.
            require(pointer==next && n in 1L..100_000L && states+n<=500_000L)
            stateCounts[i]=n.toInt()
            states+=n.toInt()
            next+=n*28L
            require(next<=graphStart)
        }
        require(position()==rootStart+rootCount*56L)
        // Assign a compact ordinal to each actual (root, state ID) pair.
        // State IDs can repeat in different roots; never deduplicate across roots.
        val ids=Array(roots){HashMap<Long,Int>()}
        var ordinal=0
        val stateRoots=IntArray(states)
        val statePositions=IntArray(states)
        repeat(roots) { i ->
            repeat(stateCounts[i]) {
                guard()
                stateRoots[ordinal]=(rootStart+i*56L).toInt()
                statePositions[ordinal]=position().toInt()
                require(ids[i].put(word(),ordinal++)==null) { "Duplicate state identifier in VAT root" }
                repeat(6){word()}
            }
        }
        require(position()==next)
        val ecuTargets=HashMap<Int,Int>()
        var ecuReferences=0
        val indexed=BooleanArray(states)
        val triples=LongArray(normal)
        repeat(normal) { i ->
            guard()
            val root=rootIndices[i]
            val stateOrdinal=requireNotNull(ids[root][stateIds[i]]) { "Unknown VAT navigation state" }
            indexed[stateOrdinal]=true
            triples[i]=(stateOrdinal.toLong() shl 32) or (targets[i].toLong() and 0xffffffffL)
            if(ecuRoot[root]){
                val target=targets[i]
                ecuTargets[target]=(ecuTargets[target]?:0)+1
                ecuReferences++
            }
        }
        // A sorted primitive array keeps the deduplication bounded even for the
        // largest accepted index. Repeated entries remain counted as raw references.
        guard()
        triples.sort()
        guard()
        var distinct=0
        for(i in triples.indices) {
            if(i%4096==0)guard()
            val pair = triples[i]
            if(distinct==0 || pair!=triples[distinct-1]) triples[distinct++]=pair
        }
        // Compact repeated edges before reversing: a lookup never scans
        // repeated copies of the same (root,state,target) record.
        val reverse = triples.copyOf(distinct)
        for (i in reverse.indices) {
            if (i%4096==0) guard()
            val pair=reverse[i]
            reverse[i]=(pair shl 32) or (pair ushr 32)
        }
        reverse.sort()
        guard()
        val directoryIndex = directoryPairs.copyOf(directoryReferences)
        directoryIndex.sort()
        guard()
        return Index(roots,states,directoryReferences,normal,ecuReferences,distinct,
            indexed.count{it},pending,ecuTargets,reverse,stateRoots,statePositions,directoryIndex,
            ecuRoot.indices.filter { ecuRoot[it] }.map { (rootStart+it*56L).toInt() }.toSet())
    }
}
