package com.camarodiag.gen5.data.obd

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Test

class VatNavigationReviewTest {
    private fun index(badState:Boolean=false):VatNavigationReview.Index {
        val start=1000
        val root=start+24
        val state=root+56
        val graph=state+28
        val b=ByteBuffer.allocate(graph-start).order(ByteOrder.LITTLE_ENDIAN)
        b.putInt(0).putInt(0).putInt(500)
        b.putInt(root).putInt(if(badState)8 else 7).putInt(graph)
        b.putInt(1).putInt(100)
        repeat(4){b.putInt(0)}
        b.putInt(1).putInt(state)
        repeat(6){b.putInt(0)}
        b.putInt(7)
        repeat(6){b.putInt(0)}
        b.flip()
        return VatNavigationReview.inspect(start.toLong(),root.toLong(),1,graph.toLong(),
            graph.toLong()+100,500,1,{start.toLong()+b.position()},
            {b.int.toLong() and 0xffffffffL},{if(it==100)1 else null},{})
    }
    @Test fun resolvesOnlyActualStateAndGraphBoundary() {
        val i=index()
        assertTrue(i.isEcuTarget(1108))
        i.markBoundary(1108)
        i.classifyFamily(1108,3)
        val r=i.finish()
        assertEquals(VatNavigationReview.Report(1,1,1,1,1,1,1,1),r)
        assertFalse(r.vehicleApplicabilityVerified)
    }
    @Test fun rejectsUnknownStateOrUnresolvedTarget() {
        try{index(true);fail("Unknown state accepted")}catch(_:IllegalArgumentException){}
        try{index().finish();fail("Unresolved target accepted")}catch(_:IllegalArgumentException){}
    }
}
