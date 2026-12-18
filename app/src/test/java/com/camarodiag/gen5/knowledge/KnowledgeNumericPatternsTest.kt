package com.camarodiag.gen5.knowledge

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CancellationException

class KnowledgeNumericPatternsTest {
    private fun words(values:List<Int>,be:Boolean=false):ByteArray {
        val bytes=ByteArray(values.size*2)
        for((i,v) in values.withIndex()){
            bytes[i*2+(if(be)1 else 0)]=v.toByte()
            bytes[i*2+(if(be)0 else 1)]=(v shr 8).toByte()
        }
        return bytes
    }
    @Test fun constantVariableDecreasingAndTail(){
        val bytes=words(List(16){100+it*2})+words(List(16){100+it*it})+
            words(List(16){100-it})+ByteArray(32){42}+ByteArray(7)
        val before=bytes.copyOf()
        val r=KnowledgeNumericPatterns.inspect(bytes)
        assertEquals(4,r.windowCount);assertEquals(7,r.tailBytes)
        assertEquals(KnowledgeNumericPatterns.Row("U16LE",2,1,2,1),r.rows[0])
        assertArrayEquals(before,bytes);assertFalse(r.axisDefinitionsVerified)
    }
    @Test fun signednessAndByteOrder(){
        val r=KnowledgeNumericPatterns.inspect(words(List(16){it-8},true))
        assertEquals(0,r.rows[1].increasing+r.rows[1].decreasing)
        assertEquals(1,r.rows[3].increasing);assertEquals(1,r.rows[3].constantStep)
    }
    @Test fun invalidInputsAndCancellation(){
        assertEquals(0,KnowledgeNumericPatterns.inspect(ByteArray(31)).windowCount)
        assertTrue(KnowledgeNumericPatterns.inspect(ByteArray(64)).rows.all{it.increasing+it.decreasing==0})
        assertThrows(IllegalArgumentException::class.java){KnowledgeNumericPatterns.inspect(ByteArray(0))}
        var calls=0
        assertThrows(CancellationException::class.java){
            KnowledgeNumericPatterns.inspect(ByteArray(8192)){if(++calls==2)throw CancellationException("cancelled")}
        }
    }
}
