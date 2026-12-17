package com.camarodiag.gen5.data.obd

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Test

class VatNavigationReviewTest {
    private fun index(badState:Boolean=false, duplicate:Boolean=false, ecuRoot:Boolean=true):VatNavigationReview.Index {
        val start=1000
        val root=start+if(duplicate)36 else 24
        val state=root+56
        val graph=state+if(duplicate)56 else 28
        val b=ByteBuffer.allocate(graph-start).order(ByteOrder.LITTLE_ENDIAN)
        b.putInt(0).putInt(0).putInt(500)
        b.putInt(root).putInt(if(badState)8 else 7).putInt(graph)
        if(duplicate)b.putInt(root).putInt(7).putInt(graph)
        b.putInt(1).putInt(100)
        repeat(4){b.putInt(0)}
        b.putInt(if(duplicate)2 else 1).putInt(state)
        repeat(6){b.putInt(0)}
        b.putInt(7)
        repeat(6){b.putInt(0)}
        if(duplicate){b.putInt(8);repeat(6){b.putInt(0)}}
        b.flip()
        return VatNavigationReview.inspect(start.toLong(),root.toLong(),1,graph.toLong(),
            graph.toLong()+100,500,1,{start.toLong()+b.position()},
            {b.int.toLong() and 0xffffffffL},{if(it==100) (if(ecuRoot) 1 else 0) else null},{})
    }
    @Test fun resolvesOnlyActualStateAndGraphBoundary() {
        val i=index()
        assertTrue(i.isEcuTarget(1108))
        i.markBoundary(1108)
        i.classifyFamily(1108,3)
        assertEquals(listOf(VatNavigationReview.DirectoryReference(1000,500)),i.directoryReferencesTo(500,1).rows)
        assertFalse(i.directoryReferencesTo(500,1).truncated)
        assertTrue(i.directoryReferencesTo(500,0).truncated)
        assertTrue(i.directoryReferencesTo(544,128).rows.isEmpty())
        val refs=i.referencesTo(1108,128)
        assertEquals(listOf(VatNavigationReview.SourceReference(1024,1080,1108)),refs.rows)
        assertFalse(refs.truncated)
        assertEquals(refs,i.ecuReferencesTo(1108,128))
        val other=index(ecuRoot=false)
        other.markBoundary(1108)
        assertEquals(refs,other.referencesTo(1108,128))
        assertTrue(other.ecuReferencesTo(1108,128).rows.isEmpty())
        assertFalse(other.ecuReferencesTo(1108,0).truncated)
        assertTrue(i.referencesTo(1108,0).truncated)
        assertFalse(i.referencesTo(1112,0).truncated)
        val r=i.finish()
        assertEquals(VatNavigationReview.Report(1,1,1,1,1,1,1,1,1,1),r)
        assertFalse(r.vehicleApplicabilityVerified)
    }
    @Test fun duplicateEdgesDoNotInflateDistinctReferencesOrStateCoverage() {
        val i=index(duplicate=true)
        val target=1148
        assertTrue(i.isEcuTarget(target))
        i.markBoundary(target)
        i.classifyFamily(target,3)
        val r=i.finish()
        assertEquals(listOf(VatNavigationReview.SourceReference(1036,1092,target)),i.referencesTo(target,1).rows)
        assertFalse(i.referencesTo(target,1).truncated)
        assertEquals(2,r.objectReferences)
        assertEquals(1,r.distinctGraphReferences)
        assertEquals(1,r.repeatedGraphReferences)
        assertEquals(1,r.indexedStates)
        assertEquals(1,r.unindexedStates)
        assertEquals(2,r.e39References) // Raw family references still count occurrences.
    }
    @Test fun directoryJoinUsesOnlyRetainedExactRowPositions() {
        val i=index()
        val local=VatVehicleDirectoryReview.LocalPositions(listOf(
            VatVehicleDirectoryReview.VehiclePosition(500,900,listOf(
                VatVehicleDirectoryReview.QuestionPosition(916,listOf(
                    VatVehicleDirectoryReview.ChoicePosition("LFX",544)),listOf(500))
            ))),false)
        val report=VatVehicleDirectoryReview.Report(2,2,2,2,emptyList(),local)
        val joined=requireNotNull(VatVehicleDirectoryReview.withDirectoryReferences(report,i,{}).localPositions)
        assertEquals(listOf(VatNavigationReview.DirectoryReference(1000,500)),joined.indexReferences)
        assertFalse(joined.indexReferencesTruncated)
        assertTrue(VatVehicleDirectoryReview.withDirectoryReferences(report.copy(localPositions=local.copy(truncated=true)),i,{})
            .localPositions!!.indexReferencesTruncated)
        assertEquals(local.vehicles,joined.vehicles)
    }
    @Test fun rejectsUnknownStateOrUnresolvedTarget() {
        try{index(true);fail("Unknown state accepted")}catch(_:IllegalArgumentException){}
        try{index().finish();fail("Unresolved target accepted")}catch(_:IllegalArgumentException){}
        try{index().referencesTo(1108,1);fail("Unresolved reference exposed")}catch(_:IllegalArgumentException){}
    }
}
