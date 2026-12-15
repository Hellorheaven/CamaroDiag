package com.camarodiag.gen5.data.obd

/**
 * Documentary index and state boundaries only. Never executes state instructions,
 * interprets control arguments or retains revision labels (which may be private).
 */
object VatNavigationReview {
    data class Report(val roots: Int, val states: Int, val directoryReferences: Int,
        val objectReferences: Int, val ecuIdReferences: Int, val e39References: Int,
        val e39aReferences: Int, val bothFamilyReferences: Int) {
        val vehicleApplicabilityVerified get() = false
        val permitsProgramming get() = false
    }

    internal class Index(private val roots: Int, private val states: Int,
        private val directoryReferences: Int, private val objectReferences: Int,
        private val ecuIdReferences: Int, private val pending: MutableSet<Int>,
        private val ecuTargets: Map<Int, Int>) {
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
        fun finish(): Report {
            require(pending.isEmpty()) { "Unresolved VAT navigation target" }
            return Report(roots,states,directoryReferences,objectReferences,ecuIdReferences,e39,e39a,both)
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
        var normal = 0
        val pending = HashSet<Int>()
        val directoryEnd = directoryStart+directoryRows*44L
        repeat(count) {
            guard()
            val root = word()
            val state = word()
            val target = word()
            if (root==0L && state==0L) {
                require(target in directoryStart until directoryEnd && (target-directoryStart)%44L==0L)
                directoryReferences++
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
        val ids=Array(roots){HashSet<Long>()}
        repeat(roots) { i ->
            repeat(stateCounts[i]) {
                guard()
                require(ids[i].add(word())) { "Duplicate state identifier in VAT root" }
                repeat(6){word()}
            }
        }
        require(position()==next)
        val ecuTargets=HashMap<Int,Int>()
        var ecuReferences=0
        repeat(normal) { i ->
            guard()
            val root=rootIndices[i]
            require(stateIds[i] in ids[root]) { "Unknown VAT navigation state" }
            if(ecuRoot[root]){
                val target=targets[i]
                ecuTargets[target]=(ecuTargets[target]?:0)+1
                ecuReferences++
            }
        }
        return Index(roots,states,directoryReferences,normal,ecuReferences,pending,ecuTargets)
    }
}
