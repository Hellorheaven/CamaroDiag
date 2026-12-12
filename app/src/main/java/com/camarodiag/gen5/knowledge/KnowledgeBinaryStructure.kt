package com.camarodiag.gen5.knowledge

import kotlin.math.log2

/** Descriptive byte statistics, never a verified layout or table definition. */
internal object KnowledgeBinaryStructure {
    const val BLOCK=4096
    const val MIN_SAMPLE=256
    data class Counts(val uniformZero:Int,val uniformFF:Int,val uniformOther:Int,
        val lowEntropy:Int,val mediumEntropy:Int,val highEntropy:Int,val shortTail:Int)
    data class Report(val localSizeBytes:Int,val blockCount:Int,val zeroBytes:Int,val ffBytes:Int,val counts:Counts,val numericPatterns:KnowledgeNumericPatterns.Report,val numericRuns:KnowledgeNumericRuns.Report,val tableShapes:KnowledgeTableShapes.Report) {
        val layoutVerified get()=false
        val tableDefinitionsVerified get()=false
        val compatibilityConfirmed get()=false
        val executionAuthorized get()=false
        val publicationAuthorized get()=false
    }
    fun inspect(bytes:ByteArray,guard:()->Unit={}):Report {
        require(bytes.size in 1..KnowledgeAssetDownload.MOBILE_MAX)
        val histogram=IntArray(256)
        var blocks=0;var zeros=0;var ff=0
        var uniformZero=0;var uniformFF=0;var uniformOther=0
        var low=0;var medium=0;var high=0;var tail=0
        try {
            for(start in bytes.indices step BLOCK){
                guard();histogram.fill(0)
                val length=minOf(BLOCK,bytes.size-start)
                for(i in start until start+length)histogram[bytes[i].toInt() and 255]++
                zeros+=histogram[0];ff+=histogram[255];blocks++
                when {
                    length<MIN_SAMPLE->tail++
                    histogram[0]==length->uniformZero++
                    histogram[255]==length->uniformFF++
                    histogram.any{it==length}->uniformOther++
                    else->{
                        var entropy=0.0
                        for(n in histogram)if(n>0){val p=n.toDouble()/length;entropy-=p*log2(p)}
                        when {entropy<3.0->low++;entropy<7.0->medium++;else->high++}
                    }
                }
            }
            guard()
            return Report(bytes.size,blocks,zeros,ff,Counts(uniformZero,uniformFF,uniformOther,low,medium,high,tail),
                KnowledgeNumericPatterns.inspect(bytes,guard),KnowledgeNumericRuns.inspect(bytes,guard),KnowledgeTableShapes.inspect(bytes,guard))
        }finally{histogram.fill(0)}
    }
}
