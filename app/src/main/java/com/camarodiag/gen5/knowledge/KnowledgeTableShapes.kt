package com.camarodiag.gen5.knowledge

/** Statistical shape hints only, never a verified calibration map. */
internal object KnowledgeTableShapes {
    private const val LIMIT=4096
    private val dimensions=listOf(4,8,12,16,24,32)
    private val encodings=listOf("U16LE","U16BE","S16LE","S16BE")
    data class Shape(val firstAxisWords:Int,val secondAxisWords:Int,val count:Int)
    data class Row(val encoding:String,val eligible:Int,val evaluated:Int,val truncated:Boolean,val shapes:List<Shape>)
    data class Report(val minimumAxisWords:Int,val maximumAxisWords:Int,val candidateLimitPerEncoding:Int,val rows:List<Row>){
        val tableDefinitionsVerified get()=false
    }
    fun inspect(bytes:ByteArray,guard:()->Unit={}):Report {
        require(bytes.size in 1..KnowledgeAssetDownload.MOBILE_MAX)
        val rows=encodings.map{encoding->
            val le=encoding.endsWith("LE");val signed=encoding.startsWith("S")
            fun read(p:Int):Int{
                val a=bytes[p].toInt() and 255;val b=bytes[p+1].toInt() and 255
                val n=if(le)a+256*b else 256*a+b
                return if(signed&&n>=32768)n-65536 else n
            }
            val counts=Array(dimensions.size){IntArray(dimensions.size)}
            var evaluated=0;var eligible=0
            for(offset in 0..1)for(direction in listOf(1,-1)){
                guard();var priorLength=0;var length=0;var previous=0
                var p=offset;var index=0
                while(p+1<bytes.size){
                    if(index%4096==0)guard()
                    val current=read(p)
                    when{
                        length==0->length=1
                        (current-previous)*direction>0->length++
                        else->{
                            val firstIndex=dimensions.indexOf(priorLength)
                            val secondIndex=dimensions.indexOf(length)
                            if(firstIndex>=0&&secondIndex>=0){
                                val cells=priorLength*length
                                if(p+cells*2<=bytes.size){
                                    eligible++
                                    if(evaluated<LIMIT){
                                        evaluated++
                                        var varied=false
                                        for(j in 1..7)if(read(p+2*(j*(cells-1)/7))!=current){varied=true;break}
                                        if(varied)counts[firstIndex][secondIndex]++
                                    }
                                }
                            }
                            priorLength=length;length=1
                        }
                    }
                    previous=current;p+=2;index++
                }
            }
            val shapes=dimensions.flatMapIndexed{i,first->dimensions.mapIndexedNotNull{j,second->
                counts[i][j].takeIf{it>0}?.let{Shape(first,second,it)}
            }}
            Row(encoding,eligible,evaluated,eligible>evaluated,shapes)
        }
        guard()
        return Report(4,32,LIMIT,rows)
    }
}
