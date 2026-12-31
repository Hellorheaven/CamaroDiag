package com.camarodiag.gen5.knowledge

/** Maximal strict monotone runs; overlapping interpretations are not additive evidence. */
internal object KnowledgeNumericRuns {
    const val MIN_WORDS=16
    private val encodings=listOf("U8","S8","U16LE","U16BE","S16LE","S16BE","U32LE","U32BE","S32LE","S32BE")
    data class Row(val encoding:String,val width:Int,val alignments:Int,val increasing:Int,
        val decreasing:Int,val constantStep:Int,val variableStep:Int,val longestWords:Int)
    data class Report(val minimumWords:Int,val rows:List<Row>){
        val axisDefinitionsVerified get()=false
    }
    fun inspect(bytes:ByteArray,guard:()->Unit={}):Report {
        require(bytes.size in 1..KnowledgeAssetDownload.MOBILE_MAX)
        val rows=encodings.map{encoding->
            val width=when{encoding.contains("32")->4;encoding.contains("16")->2;else->1}
            val signed=encoding.startsWith("S");val le=encoding.endsWith("LE")
            val mod=1L shl (width*8)
            fun read(offset:Int):Long{
                var n=0L
                for(j in 0 until width)n=n*256+(bytes[offset+(if(le)width-1-j else j)].toInt() and 255)
                return if(signed&&n>=mod/2)n-mod else n
            }
            var up=0;var down=0;var fixed=0;var variable=0;var longest=0
            for(offset in 0 until width){
                guard()
                var previous=0L;var length=0;var direction=0;var firstStep=0L;var constant=true
                fun flush(){
                    if(length<MIN_WORDS)return
                    if(direction>0)up++ else down++
                    if(constant)fixed++ else variable++
                    longest=maxOf(longest,length)
                }
                var p=offset;var index=0
                while(p+width<=bytes.size){
                    if(index%4096==0)guard()
                    val current=read(p)
                    if(length==0){previous=current;length=1}
                    else{
                        val step=current-previous;val sign=step.compareTo(0L)
                        when{
                            sign==0->{flush();length=1;direction=0;constant=true}
                            sign==direction->{length++;if(step!=firstStep)constant=false}
                            else->{flush();length=2;direction=sign;firstStep=step;constant=true}
                        }
                        previous=current
                    }
                    p+=width;index++
                }
                flush()
            }
            Row(encoding,width,width,up,down,fixed,variable,longest)
        }
        guard()
        return Report(MIN_WORDS,rows)
    }
}
