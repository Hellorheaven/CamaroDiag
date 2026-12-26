package com.camarodiag.gen5.knowledge

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CancellationException

class KnowledgeNumericRunsTest {
    private fun words(values:List<Long>,width:Int,be:Boolean=false,prefix:Int=0):ByteArray {
        val b=ByteArray(prefix+width*values.size)
        for((i,v) in values.withIndex())for(j in 0 until width)
            b[prefix+i*width+(if(be)width-1-j else j)]=(v shr (8*j)).toByte()
        return b
    }
    private fun find(bytes:ByteArray,encoding:String)=KnowledgeNumericRuns.inspect(bytes).rows.single{it.encoding==encoding}
    @Test fun maximalRunsShareTurningWord(){
        val b=ByteArray(20){it.toByte()}+ByteArray(19){(18-it).toByte()}
        val r=find(b,"U8")
        assertEquals(1,r.increasing);assertEquals(1,r.decreasing)
        assertEquals(20,r.longestWords);assertEquals(2,r.constantStep);assertEquals(0,r.variableStep)
    }
    @Test fun unalignedUnsigned32Bit(){
        val b=words(List(20){0x80000000L+it*257L},4,true,1)
        val before=b.copyOf();val r=find(b,"U32BE")
        assertEquals(4,r.width);assertEquals(4,r.alignments)
        assertTrue(r.increasing>=1);assertTrue(r.constantStep>=1);assertEquals(20,r.longestWords)
        assertArrayEquals(before,b)
    }
    @Test fun signedVariableSpacing(){
        val r=find(words(List(16){it.toLong()*it-80},2),"S16LE")
        assertTrue(r.increasing>=1);assertTrue(r.variableStep>=1);assertEquals(16,r.longestWords)
    }
    @Test fun flatShortInvalidAndCancelled(){
        assertTrue(KnowledgeNumericRuns.inspect(ByteArray(100)).rows.all{it.longestWords==0})
        assertTrue(KnowledgeNumericRuns.inspect(ByteArray(15)).rows.all{it.longestWords==0})
        assertThrows(IllegalArgumentException::class.java){KnowledgeNumericRuns.inspect(ByteArray(0))}
        var calls=0
        assertThrows(CancellationException::class.java){
            KnowledgeNumericRuns.inspect(ByteArray(100)){if(++calls==2)throw CancellationException("cancelled")}
        }
    }
}
