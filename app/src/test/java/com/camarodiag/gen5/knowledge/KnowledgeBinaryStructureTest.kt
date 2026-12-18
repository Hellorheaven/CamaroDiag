package com.camarodiag.gen5.knowledge

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CancellationException

class KnowledgeBinaryStructureTest {
    @Test fun syntheticImageExercisesEveryClass(){
        val bytes=ByteArray(4096)+ByteArray(4096){255.toByte()}+ByteArray(4096){42}+
            ByteArray(4096){(it%2).toByte()}+ByteArray(4096){(it%32).toByte()}+
            ByteArray(4096){it.toByte()}+ByteArray(17){255.toByte()}
        val original=bytes.copyOf()
        val r=KnowledgeBinaryStructure.inspect(bytes)
        assertEquals(KnowledgeBinaryStructure.Counts(1,1,1,1,1,1,1),r.counts)
        assertEquals(7,r.blockCount)
        assertEquals(24593,r.localSizeBytes)
        assertEquals(4096+2048+128+16,r.zeroBytes)
        assertEquals(4096+16+17,r.ffBytes)
        assertFalse(r.layoutVerified);assertFalse(r.tableDefinitionsVerified)
        assertFalse(r.executionAuthorized);assertFalse(r.publicationAuthorized)
        assertArrayEquals(original,bytes)
    }
    @Test fun boundariesAndShortTail(){
        assertEquals(1,KnowledgeBinaryStructure.inspect(ByteArray(256){(it%8).toByte()}).counts.mediumEntropy)
        assertEquals(1,KnowledgeBinaryStructure.inspect(ByteArray(256){(it%128).toByte()}).counts.highEntropy)
        assertEquals(1,KnowledgeBinaryStructure.inspect(ByteArray(255)).counts.shortTail)
        assertEquals(1,KnowledgeBinaryStructure.inspect(ByteArray(256)).counts.uniformZero)
    }
    @Test fun invalidInputAndCancellation(){
        assertThrows(IllegalArgumentException::class.java){KnowledgeBinaryStructure.inspect(ByteArray(0))}
        var calls=0
        assertThrows(CancellationException::class.java){
            KnowledgeBinaryStructure.inspect(ByteArray(8192)){if(++calls==2)throw CancellationException("cancelled")}
        }
    }
}
