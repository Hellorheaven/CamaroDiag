package com.camarodiag.gen5.knowledge

/** Four interpretations of the same words, not independent evidence of axes. */
internal object KnowledgeNumericPatterns {
    const val WORDS=16
    private const val WINDOW=WORDS*2
    private val encodings=listOf("U16LE","U16BE","S16LE","S16BE")
    data class Row(val encoding:String,val increasing:Int,val decreasing:Int,val constantStep:Int,val variableStep:Int)
    data class Report(val windowWords:Int,val windowCount:Int,val tailBytes:Int,val rows:List<Row>){
        val axisDefinitionsVerified get()=false
    }
    fun inspect(bytes:ByteArray,guard:()->Unit={}):Report {
        require(bytes.size in 1..KnowledgeAssetDownload.MOBILE_MAX)
        val windows=bytes.size/WINDOW
        val counts=Array(encodings.size){IntArray(4)}
        fun word(offset:Int,encoding:Int):Int{
            val a=bytes[offset].toInt() and 255
            val b=bytes[offset+1].toInt() and 255
            val raw=if(encoding%2==0)a+256*b else 256*a+b
            return if(encoding>=2&&raw>=32768)raw-65536 else raw
        }
        try{
            for(i in 0 until windows){
                if(i%128==0)guard()
                val start=i*WINDOW
                for(encoding in encodings.indices){
                    var previous=word(start,encoding)
                    var firstStep=0;var constant=true;var up=true;var down=true
                    for(j in 1 until WORDS){
                        val current=word(start+j*2,encoding);val step=current-previous
                        if(j==1)firstStep=step else if(step!=firstStep)constant=false
                        if(step<=0)up=false
                        if(step>=0)down=false
                        if(!up&&!down)break
                        previous=current
                    }
                    if(up||down){
                        counts[encoding][if(up)0 else 1]++
                        counts[encoding][if(constant)2 else 3]++
                    }
                }
            }
            guard()
            return Report(WORDS,windows,bytes.size%WINDOW,encodings.mapIndexed{i,e->
                Row(e,counts[i][0],counts[i][1],counts[i][2],counts[i][3])
            })
        }finally{counts.forEach{it.fill(0)}}
    }
}
