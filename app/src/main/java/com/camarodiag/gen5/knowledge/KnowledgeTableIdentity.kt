package com.camarodiag.gen5.knowledge

/** Exact raw correspondence only; no decoded values, offsets or candidate definitions. */
internal object KnowledgeTableIdentity {
    private const val MAX_SCAN=256L*1024*1024
    private const val MAX_DEFINITIONS=64
    private const val MAX_HITS=256
    enum class Status { SAME_POSITION_UNIQUE, RELOCATED_UNIQUE, AMBIGUOUS, NOT_FOUND, INSUFFICIENT_PATTERN, SCAN_BUDGET, SEARCH_INCOMPLETE }
    data class Field(val offset:Int,val length:Int)
    data class Definition(val name:KnowledgeText,val rows:Int,val columns:Int,val fields:List<Field>,val complete:Boolean)
    data class Row(val name:KnowledgeText,val rows:Int,val columns:Int,val status:Status)
    data class Report(val definitionCount:Int=0,val rows:List<Row> = emptyList()){
        val reportedCount get()=rows.size
        val truncated get()=definitionCount>rows.size||rows.any{it.status==Status.SCAN_BUDGET||it.status==Status.SEARCH_INCOMPLETE}
        val tableDefinitionsVerified get()=false
        val compatibilityConfirmed get()=false
        val executionAuthorized get()=false
        val publicationAuthorized get()=false
    }
    fun inspect(reference:ByteArray,local:ByteArray,definitions:List<Definition>,guard:()->Unit={}):Report{
        require(reference.size in 1..KnowledgeAssetCrypto.MAX&&local.size in 1..KnowledgeAssetCrypto.MAX)
        var scanned=0L
        val rows=definitions.take(MAX_DEFINITIONS).map{d->
            guard()
            val fields=d.fields
            require(fields.isNotEmpty()&&fields.all{it.offset>=0&&it.length>0&&it.offset.toLong()+it.length<=reference.size})
            val sorted=fields.sortedBy{it.offset};val anchor=fields.first()
            val seen=BooleanArray(256)
            var distinct=0
            for(i in anchor.offset until anchor.offset+anchor.length){
                val value=reference[i].toInt() and 255
                if(!seen[value]){seen[value]=true;distinct++}
            }
            fun result(status:Status)=Row(d.name,d.rows,d.columns,status)
            if(!d.complete||anchor.length<16||distinct<4||sorted.zipWithNext().any{(a,b)->a.offset+a.length>b.offset})
                return@map result(Status.INSUFFICIENT_PATTERN)
            if(scanned+local.size>MAX_SCAN)return@map result(Status.SCAN_BUDGET)
            scanned+=local.size
            val prefix=IntArray(anchor.length)
            fun pattern(i:Int)=reference[anchor.offset+i]
            try{
                var j=0
                for(i in 1 until anchor.length){
                    while(j>0&&pattern(i)!=pattern(j))j=prefix[j-1]
                    if(pattern(i)==pattern(j))j++
                    prefix[i]=j
                }
                var hits=0;var matches=0;var same=false;var incomplete=false;j=0
                for(i in local.indices){
                    if(i%8192==0)guard()
                    while(j>0&&local[i]!=pattern(j))j=prefix[j-1]
                    if(local[i]==pattern(j))j++
                    if(j!=anchor.length)continue
                    val delta=i-anchor.length+1-anchor.offset
                    j=prefix[j-1]
                    if(++hits>MAX_HITS){incomplete=true;break}
                    val aligned=fields.all{f->
                        val start=f.offset+delta
                        start>=0&&start.toLong()+f.length<=local.size&&
                            (0 until f.length).all{k->reference[f.offset+k]==local[start+k]}
                    }
                    if(aligned){matches++;same=delta==0;if(matches==2)break}
                }
                result(when{
                    matches>=2->Status.AMBIGUOUS
                    incomplete->Status.SEARCH_INCOMPLETE
                    matches==0->Status.NOT_FOUND
                    same->Status.SAME_POSITION_UNIQUE
                    else->Status.RELOCATED_UNIQUE
                })
            }finally{prefix.fill(0)}
        }
        guard();return Report(definitions.size,rows)
    }
}
