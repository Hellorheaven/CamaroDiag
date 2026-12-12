package com.camarodiag.gen5.ui

import com.camarodiag.gen5.data.obd.CanConsoleDisplayFilter
import com.camarodiag.gen5.data.obd.ObservedCanId
import com.camarodiag.gen5.data.obd.ParsedCanConsoleRecord

/** Bounded UI-only batching. The physical archive and complete event journal
 * are written separately before append(). Never use this buffer for export
 * completeness or diagnostic correlation. All drains serialize with append(). */
internal class CanConsolePreviewAccumulator(private val maxChars:Int=131_072,
    private val maxEvents:Int=300) {
    init { require(maxChars>0 && maxEvents>0) }
    data class Batch(val rawText:String,val events:List<CanConsoleHistoryEntry>,
        val received:Long,val observedIds:Set<ObservedCanId>)
    private val raw=StringBuilder()
    private val events=ArrayDeque<CanConsoleHistoryEntry>()
    private var received=0L
    private var observedIds=emptySet<ObservedCanId>()
    private var closed=false

    @Synchronized
    fun append(chunk:String,records:List<CanConsoleHistoryEntry>) {
        if(closed)return
        if(chunk.length>=maxChars) {
            raw.clear();raw.append(chunk.takeLast(maxChars))
        }else {
            val excess=raw.length+chunk.length-maxChars
            if(excess>0)raw.delete(0,excess)
            raw.append(chunk)
        }
        for(event in records) {
            if(events.size>=maxEvents)events.removeFirst()
            events.addLast(event)
            if(event.direction=="RX")received++
        }
        observedIds=CanConsoleDisplayFilter.accumulateObserved(observedIds,
            records.map { ParsedCanConsoleRecord(it.direction,it.content,it.succeeded) })
    }

    /** Publish under the same lock so a periodic drain cannot overtake the
     * final drain or a transport setup/restoration journal event. */
    @Synchronized
    fun drain(publish:(Batch)->Unit) {
        if(raw.isEmpty()&&events.isEmpty()&&received==0L)return
        val batch=Batch(raw.toString(),events.toList(),received,observedIds)
        raw.clear();events.clear();received=0L;observedIds=emptySet()
        publish(batch)
    }

    @Synchronized
    fun close(publish:(Batch)->Unit) {
        closed=true
        drain(publish)
    }
}
