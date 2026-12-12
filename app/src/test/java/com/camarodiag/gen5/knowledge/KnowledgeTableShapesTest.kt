package com.camarodiag.gen5.knowledge

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CancellationException

class KnowledgeTableShapesTest {
    private val axes=listOf(100,200,300,400,10,20,30,40,50,60,70,80)
    private val grid=List(32){it%5}
    private fun words(values:List<Int>,be:Boolean=false,prefix:Int=0):ByteArray {
        val bytes=ByteArray(prefix+values.size*2)
        for((i,v) in values.withIndex()){
            bytes[prefix+i*2+(if(be)1 else 0)]=v.toByte()
            bytes[prefix+i*2+(if(be)0 else 1)]=(v shr 8).toByte()
        }
        return bytes
    }
    private fun row(bytes:ByteArray,encoding:String="U16LE")=KnowledgeTableShapes.inspect(bytes).rows.single{it.encoding==encoding}
    private fun hasShape(r:KnowledgeTableShapes.Row)=r.shapes.any{it.firstAxisWords==4&&it.secondAxisWords==8}
    @Test fun shiftedGridShapeDoesNotEstablishDefinition(){
        val bytes=words(axes+grid,true,1);val before=bytes.copyOf()
        val r=KnowledgeTableShapes.inspect(bytes)
        assertTrue(hasShape(r.rows.single{it.encoding=="U16BE"}))
        assertFalse(r.tableDefinitionsVerified)
        assertArrayEquals(before,bytes)
    }
    @Test fun flatOrShortPayload(){
        for(bytes in listOf(words(axes+List(32){0}),words(axes+grid.dropLast(1)),ByteArray(100)))
            assertFalse(hasShape(row(bytes)))
    }
    @Test fun descendingAxesAndSamplingLimit(){
        assertTrue(hasShape(row(words(listOf(400,300,200,100,800,700,600,500,400,300,200,100)+grid.map{it+900}))))
        val one=words(axes+grid.dropLast(1)+65535)
        val many=ByteArray(one.size*4100)
        repeat(4100){one.copyInto(many,it*one.size)}
        val r=row(many)
        assertEquals(4100,r.eligible);assertEquals(4096,r.evaluated);assertTrue(r.truncated)
    }
    @Test fun invalidInputAndCancellation(){
        assertThrows(IllegalArgumentException::class.java){KnowledgeTableShapes.inspect(ByteArray(0))}
        var calls=0
        assertThrows(CancellationException::class.java){
            KnowledgeTableShapes.inspect(ByteArray(100)){if(++calls==2)throw CancellationException("cancelled")}
        }
    }
}
