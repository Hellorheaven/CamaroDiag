package com.camarodiag.gen5.knowledge

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CancellationException

class KnowledgeTableIdentityTest {
    private val reference=ByteArray(80){238.toByte()}.also{a->
        for(i in 0 until 32)a[16+i]=(i+1).toByte()
        for(i in 0 until 4){a[4+i]=(161+i).toByte();a[52+i]=(177+i).toByte()}
    }
    private val definition=KnowledgeTableIdentity.Definition(KnowledgeText("Grille fictive","Synthetic grid"),4,8,
        listOf(KnowledgeTableIdentity.Field(16,32),KnowledgeTableIdentity.Field(4,4),KnowledgeTableIdentity.Field(52,4)),true)
    private fun status(local:ByteArray,d:KnowledgeTableIdentity.Definition=definition,ref:ByteArray=reference)=
        KnowledgeTableIdentity.inspect(ref,local,listOf(d)).rows.single().status
    @Test fun uniqueOriginalAndRelocated(){
        val local=ByteArray(103);reference.copyInto(local,11)
        assertEquals(KnowledgeTableIdentity.Status.SAME_POSITION_UNIQUE,status(reference))
        assertEquals(KnowledgeTableIdentity.Status.RELOCATED_UNIQUE,status(local))
        val before=local.copyOf();val report=KnowledgeTableIdentity.inspect(reference,local,listOf(definition))
        assertArrayEquals(before,local);assertEquals(1,report.definitionCount);assertEquals(1,report.reportedCount)
        assertFalse(report.truncated);assertFalse(report.tableDefinitionsVerified)
        assertFalse(report.executionAuthorized);assertFalse(report.publicationAuthorized)
        assertFalse(report.toString().contains("offset="));assertFalse(report.toString().contains("fields="))
    }
    @Test fun changedAxisAndDuplicate(){
        val changed=reference.copyOf().also{it[4]=0}
        assertEquals(KnowledgeTableIdentity.Status.NOT_FOUND,status(changed))
        assertEquals(KnowledgeTableIdentity.Status.AMBIGUOUS,status(reference+reference))
        assertEquals(KnowledgeTableIdentity.Status.NOT_FOUND,status(ByteArray(10)))
    }
    @Test fun insufficientPatterns(){
        assertEquals(KnowledgeTableIdentity.Status.INSUFFICIENT_PATTERN,status(reference,definition.copy(complete=false)))
        assertEquals(KnowledgeTableIdentity.Status.INSUFFICIENT_PATTERN,status(reference,definition.copy(fields=definition.fields+KnowledgeTableIdentity.Field(17,3))))
        assertEquals(KnowledgeTableIdentity.Status.INSUFFICIENT_PATTERN,status(reference,definition.copy(fields=listOf(KnowledgeTableIdentity.Field(16,8)))))
        assertEquals(KnowledgeTableIdentity.Status.INSUFFICIENT_PATTERN,status(ByteArray(80){1},ref=ByteArray(80){1}))
    }
    @Test fun searchLimits(){
        val local=ByteArray(80*258);reference.copyInto(local)
        for(n in 1 until 258)reference.copyInto(local,n*80+16,16,48)
        val r=KnowledgeTableIdentity.inspect(reference,local,listOf(definition))
        assertEquals(KnowledgeTableIdentity.Status.SEARCH_INCOMPLETE,r.rows.single().status)
        assertTrue(r.truncated)
        val capped=KnowledgeTableIdentity.inspect(reference,reference,List(65){definition})
        assertEquals(65,capped.definitionCount);assertEquals(64,capped.reportedCount);assertTrue(capped.truncated)
    }
    @Test fun invalidInputAndCancellation(){
        assertThrows(IllegalArgumentException::class.java){status(ByteArray(0))}
        assertThrows(IllegalArgumentException::class.java){status(reference,definition.copy(fields=listOf(KnowledgeTableIdentity.Field(79,2))))}
        var calls=0
        assertThrows(CancellationException::class.java){
            KnowledgeTableIdentity.inspect(reference,ByteArray(100),listOf(definition)){if(++calls==2)throw CancellationException("cancelled")}
        }
    }
}
