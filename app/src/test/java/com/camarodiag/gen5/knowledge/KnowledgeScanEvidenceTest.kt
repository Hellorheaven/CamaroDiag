package com.camarodiag.gen5.knowledge

import com.camarodiag.gen5.data.obd.ObdDtc
import com.camarodiag.gen5.data.obd.ObdDtcModeRead
import org.junit.Assert.*
import org.junit.Test

class KnowledgeScanEvidenceTest {
    private fun read(mode:Int=3,complete:Boolean=true,unresolved:Set<String> = emptySet()) =
        ObdDtcModeRead(mode,"synthetic",mapOf(
            "7E8" to listOf(ObdDtc("P0300","confirmed")),
            "7E9" to listOf(ObdDtc("P0301","confirmed"))),
            unresolved,complete,anonymousRecords=listOf(ObdDtc("P0302","anonymous")))

    @Test fun neverCombinesDifferentRespondersModesOrAnonymousCodes() {
        val groups=KnowledgeScanEvidence.groups(listOf(read(),read(7)),setOf(3,7))
        assertEquals(4,groups.size)
        assertTrue(groups.all { it.codes.size==1 })
        assertEquals(setOf("7E8","7E9"),groups.map { it.responder }.toSet())
        assertFalse(groups.any { "P0302" in it.codes })
        assertEquals(setOf(3,7),groups.map { it.mode }.toSet())
    }

    @Test fun incompleteUnverifiedOrRepeatedModesCannotSupplyCombinedEvidence() {
        assertTrue(KnowledgeScanEvidence.groups(listOf(read(complete=false)),setOf(3)).isEmpty())
        assertTrue(KnowledgeScanEvidence.groups(listOf(read()),emptySet()).isEmpty())
        assertTrue(KnowledgeScanEvidence.groups(listOf(read(),read()),setOf(3)).isEmpty())
        assertEquals(listOf("7E9"),KnowledgeScanEvidence.groups(listOf(read(unresolved=setOf("7E8"))),setOf(3)).map { it.responder })
    }

    @Test fun malformedCodesAndAmbiguousAddressesAreNotAdmitted() {
        val original=read()
        val invalid=original.copy(recordsByResponder=mapOf("7E8" to listOf(ObdDtc("INVALID","confirmed"))))
        assertTrue(KnowledgeScanEvidence.groups(listOf(invalid),setOf(3)).isEmpty())
        val duplicate=original.copy(recordsByResponder=mapOf(
            "7E8" to listOf(ObdDtc("P0300","confirmed")),
            "7e8" to listOf(ObdDtc("P0301","confirmed"))))
        assertTrue(KnowledgeScanEvidence.groups(listOf(duplicate),setOf(3)).isEmpty())
    }
}
