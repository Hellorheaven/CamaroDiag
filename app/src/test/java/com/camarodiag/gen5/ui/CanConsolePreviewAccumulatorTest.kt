package com.camarodiag.gen5.ui

import com.camarodiag.gen5.data.obd.ObservedCanId
import org.junit.Assert.*
import org.junit.Test

class CanConsolePreviewAccumulatorTest {
    private fun rx(id:Long,canId:String)=CanConsoleHistoryEntry(id,"RX",id,"CAN ID=$canId DLC=1 DATA=00")
    private fun system(id:Long)=CanConsoleHistoryEntry(id,"SYSTEM",id,"Adapter status")
    @Test fun boundedPreviewDoesNotLoseCountsOrEarlierObservedIds(){
        val preview=CanConsolePreviewAccumulator(maxChars=8,maxEvents=2)
        preview.append("012345",listOf(rx(1,"7E8"),rx(2,"000007E8")))
        preview.append("6789",listOf(system(3),rx(4,"7E9")))
        var result:CanConsolePreviewAccumulator.Batch?=null
        preview.drain{result=it}
        val batch=requireNotNull(result)
        assertEquals("23456789",batch.rawText)
        assertEquals(listOf(3L,4L),batch.events.map{it.id})
        assertEquals(3L,batch.received)
        assertEquals(setOf(ObservedCanId(0x7E8,false),ObservedCanId(0x7E8,true),ObservedCanId(0x7E9,false)),batch.observedIds)
        preview.drain{fail("empty preview emitted")}
    }
    @Test fun drainThenClosePublishesOnlyRemainingRowsAndRejectsLateCallbacks(){
        val preview=CanConsolePreviewAccumulator(maxChars=3,maxEvents=1)
        val rows=mutableListOf<CanConsolePreviewAccumulator.Batch>()
        preview.append("abcdef",listOf(rx(1,"7E8")))
        preview.drain{rows.add(it)}
        preview.append("xyz",listOf(rx(2,"7E9"),rx(3,"7EA")))
        preview.close{rows.add(it)}
        preview.append("late",listOf(rx(4,"7EB")))
        preview.close{rows.add(it)}
        assertEquals(listOf("def","xyz"),rows.map{it.rawText})
        assertEquals(3L,rows.sumOf{it.received})
        assertEquals(listOf(1L,3L),rows.flatMap{it.events}.map{it.id})
    }
}
