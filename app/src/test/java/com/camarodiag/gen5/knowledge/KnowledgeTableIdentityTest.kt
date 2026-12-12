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
    private fun axisFixture():Triple<ByteArray,KnowledgeTableIdentity.Definition,ByteArray>{
        val a=ByteArray(112){238.toByte()}
        for(i in 0 until 64)a[24+i]=(i+1).toByte()
        for(i in 0 until 8){a[4+i]=(100+i).toByte();a[96+i]=(150+i).toByte()}
        val d=KnowledgeTableIdentity.Definition(KnowledgeText("Grille fictive","Synthetic grid"),8,8,
            listOf(KnowledgeTableIdentity.Field(24,64),KnowledgeTableIdentity.Field(4,8),KnowledgeTableIdentity.Field(96,8)),true)
        val b=a.copyOf().also{it[30]=200.toByte();it[70]=201.toByte()}
        return Triple(a,d,b)
    }
    @Test fun unchangedAxesAndModifiedRegion(){
        val (a,d,b)=axisFixture()
        val shifted=ByteArray(130);b.copyInto(shifted,13)
        for((local,expected) in listOf(b to KnowledgeTableIdentity.Status.SAME_POSITION_UNIQUE,shifted to KnowledgeTableIdentity.Status.RELOCATED_UNIQUE)){
            val row=KnowledgeTableIdentity.inspect(a,local,listOf(d)).rows.single()
            assertEquals(KnowledgeTableIdentity.Status.NOT_FOUND,row.status)
            assertEquals(KnowledgeTableIdentity.AxisHint(expected,64,2),row.axisHint)
        }
        assertNull(KnowledgeTableIdentity.inspect(a,a,listOf(d)).rows.single().axisHint)
    }
    @Test fun ambiguousAndChangedAxesNeverReportCounts(){
        val (a,d,b)=axisFixture()
        fun hint(local:ByteArray,definition:KnowledgeTableIdentity.Definition=d)=KnowledgeTableIdentity.inspect(a,local,listOf(definition)).rows.single().axisHint
        assertEquals(KnowledgeTableIdentity.AxisHint(KnowledgeTableIdentity.Status.AMBIGUOUS),hint(b+b))
        val changed=b.copyOf().also{it[96]=0}
        assertEquals(KnowledgeTableIdentity.AxisHint(KnowledgeTableIdentity.Status.NOT_FOUND),hint(changed))
        val weak=d.copy(fields=listOf(d.fields[0],KnowledgeTableIdentity.Field(4,4),KnowledgeTableIdentity.Field(96,4)))
        assertNull(hint(b,weak))
    }
    @Test fun weakAnchorAndHitCap(){
        val (a,d,b)=axisFixture()
        val many=ByteArray(112*258);b.copyInto(many)
        for(i in 1 until 258)a.copyInto(many,i*112+4,4,12)
        val report=KnowledgeTableIdentity.inspect(a,many,listOf(d))
        assertEquals(KnowledgeTableIdentity.AxisHint(KnowledgeTableIdentity.Status.SEARCH_INCOMPLETE),report.rows.single().axisHint)
        assertTrue(report.truncated)
        a.fill(0,24,88)
        val row=KnowledgeTableIdentity.inspect(a,a,listOf(d)).rows.single()
        assertEquals(KnowledgeTableIdentity.Status.INSUFFICIENT_PATTERN,row.status)
        assertEquals(KnowledgeTableIdentity.AxisHint(KnowledgeTableIdentity.Status.SAME_POSITION_UNIQUE,64,0),row.axisHint)
    }
    @Test fun unchangedPayloadWithModifiedAxes(){
        val (a,d,_)=axisFixture()
        val b=a.copyOf().also{it[4]=(it[4].toInt() xor 1).toByte();it[97]=(it[97].toInt() xor 1).toByte();it[98]=(it[98].toInt() xor 1).toByte()}
        val shifted=ByteArray(130);b.copyInto(shifted,13)
        for((local,expected) in listOf(b to KnowledgeTableIdentity.Status.SAME_POSITION_UNIQUE,shifted to KnowledgeTableIdentity.Status.RELOCATED_UNIQUE)){
            val row=KnowledgeTableIdentity.inspect(a,local,listOf(d)).rows.single()
            assertEquals(KnowledgeTableIdentity.Status.NOT_FOUND,row.status)
            assertEquals(KnowledgeTableIdentity.AxisHint(KnowledgeTableIdentity.Status.NOT_FOUND),row.axisHint)
            assertEquals(KnowledgeTableIdentity.ValuesHint(expected,16,3,2,2),row.valuesHint)
        }
        assertNull(KnowledgeTableIdentity.inspect(a,a,listOf(d)).rows.single().valuesHint)
    }
    @Test fun duplicatePayloadAndBothChanged(){
        val (a,d,b)=axisFixture()
        val modified=a.copyOf().also{it[4]=0}
        assertEquals(KnowledgeTableIdentity.ValuesHint(KnowledgeTableIdentity.Status.AMBIGUOUS),
            KnowledgeTableIdentity.inspect(a,modified+modified,listOf(d)).rows.single().valuesHint)
        b[4]=0
        assertEquals(KnowledgeTableIdentity.ValuesHint(KnowledgeTableIdentity.Status.NOT_FOUND),
            KnowledgeTableIdentity.inspect(a,b,listOf(d)).rows.single().valuesHint)
    }
    @Test fun incompletePayloadSearchDoesNotProduceAxisCounts(){
        val (a,d,_)=axisFixture()
        val many=ByteArray(112*258)
        a.copyOf().also{it[4]=0}.copyInto(many)
        for(i in 1 until 258)a.copyInto(many,i*112+24,24,88)
        val r=KnowledgeTableIdentity.inspect(a,many,listOf(d))
        assertEquals(KnowledgeTableIdentity.Status.SEARCH_INCOMPLETE,r.rows.single().status)
        assertNull(r.rows.single().valuesHint);assertTrue(r.truncated)
    }
    @Test fun detachedCountsMustFitReviewedDimensionsAndBothImages(){
        val (a,d,_)=axisFixture()
        val b=a.copyOf().also{it[4]=0}
        val report=KnowledgeTableIdentity.inspect(a,b,listOf(d))
        KnowledgeTableIdentity.validateReport(report,a.size,b.size)
        val row=report.rows.single()
        val hint=row.valuesHint!!
        for(invalid in listOf(hint.copy(changedBytes=17),hint.copy(axisCount=1),
            hint.copy(changedFields=0),hint.copy(status=KnowledgeTableIdentity.Status.AMBIGUOUS))){
            assertThrows(IllegalArgumentException::class.java){
                KnowledgeTableIdentity.validateReport(report.copy(rows=listOf(row.copy(valuesHint=invalid))),a.size,b.size)
            }
        }
        assertThrows(IllegalArgumentException::class.java){
            KnowledgeTableIdentity.validateReport(report,a.size,32)
        }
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
