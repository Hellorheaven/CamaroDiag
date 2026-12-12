package com.camarodiag.gen5.knowledge

/** Raw correspondence only; no decoded values, offsets or candidate definitions. */
internal object KnowledgeTableIdentity {
    private const val MAX_SCAN=256L*1024*1024
    private const val MAX_DEFINITIONS=64
    private const val MAX_HITS=256
    enum class Status { SAME_POSITION_UNIQUE, RELOCATED_UNIQUE, AMBIGUOUS, NOT_FOUND, INSUFFICIENT_PATTERN, SCAN_BUDGET, SEARCH_INCOMPLETE }
    enum class MatchKind { EXACT, AXES, VALUES }
    data class Field(val offset:Int,val length:Int,val role:String?=null)
    data class Definition(val name:KnowledgeText,val rows:Int,val columns:Int,val fields:List<Field>,val complete:Boolean,val tableId:String="")
    data class AxisHint(val status:Status,val comparedBytes:Int?=null,val changedBytes:Int?=null)
    data class ValuesHint(val status:Status,val comparedBytes:Int?=null,val changedBytes:Int?=null,val axisCount:Int?=null,val changedFields:Int?=null)
    data class Row(val name:KnowledgeText,val rows:Int,val columns:Int,val status:Status,val axisHint:AxisHint?=null,val valuesHint:ValuesHint?=null)
    data class Report(val definitionCount:Int=0,val rows:List<Row> = emptyList()){
        val reportedCount get()=rows.size
        val truncated get()=definitionCount>rows.size||rows.any{limited(it.status)||limited(it.axisHint?.status)||limited(it.valuesHint?.status)}
        val tableDefinitionsVerified get()=false
        val compatibilityConfirmed get()=false
        val executionAuthorized get()=false
        val publicationAuthorized get()=false
    }
    private fun unique(status:Status?)=status==Status.SAME_POSITION_UNIQUE||status==Status.RELOCATED_UNIQUE
    fun validateReport(report:Report,referenceSize:Int,localSize:Int){
        require(referenceSize in 1..KnowledgeAssetCrypto.MAX&&localSize in 1..KnowledgeAssetCrypto.MAX)
        val common=minOf(referenceSize,localSize)
        require(report.definitionCount in 0..1280000&&report.rows.size==minOf(report.definitionCount,MAX_DEFINITIONS))
        for(row in report.rows){
            require(row.rows in 1..256&&row.columns in 1..256&&row.rows*row.columns<=4096)
            require(row.name.fr.length in 1..100&&row.name.en.length in 1..100)
            val cells=row.rows*row.columns
            row.axisHint?.let{h->
                require(row.status in setOf(Status.NOT_FOUND,Status.INSUFFICIENT_PATTERN)&&cells>1&&h.status!=Status.INSUFFICIENT_PATTERN)
                if(unique(h.status)){
                    val compared=requireNotNull(h.comparedBytes);val changed=requireNotNull(h.changedBytes)
                    require(compared in setOf(cells,2*cells,4*cells)&&compared+16<=common&&changed in 0..compared)
                    require(row.status!=Status.NOT_FOUND||changed>0)
                }else require(h.comparedBytes==null&&h.changedBytes==null)
            }
            row.valuesHint?.let{h->
                require(row.status==Status.NOT_FOUND&&(row.axisHint==null||row.axisHint.status==Status.NOT_FOUND)&&cells>1&&h.status!=Status.INSUFFICIENT_PATTERN)
                if(unique(h.status)){
                    val compared=requireNotNull(h.comparedBytes);val changed=requireNotNull(h.changedBytes)
                    val axes=requireNotNull(h.axisCount);val fields=requireNotNull(h.changedFields)
                    val minimum=(if(row.rows>1)1 else 0)+(if(row.columns>1)1 else 0)
                    require(axes in minimum..2&&fields in 1..axes&&changed in fields..compared)
                    require(compared in axes..4*(row.rows+row.columns)&&compared+maxOf(16,cells)<=common)
                }else require(h.comparedBytes==null&&h.changedBytes==null&&h.axisCount==null&&h.changedFields==null)
            }
        }
    }
    private fun limited(status:Status?)=status==Status.SCAN_BUDGET||status==Status.SEARCH_INCOMPLETE
    private data class Search(val status:Status,val displacement:Int?=null)
    private fun search(reference:ByteArray,local:ByteArray,anchor:Field,required:List<Field>,extent:List<Field>,guard:()->Unit):Search{
        val prefix=IntArray(anchor.length)
        fun pattern(i:Int)=reference[anchor.offset+i]
        try{
            var j=0
            for(i in 1 until anchor.length){
                while(j>0&&pattern(i)!=pattern(j))j=prefix[j-1]
                if(pattern(i)==pattern(j))j++
                prefix[i]=j
            }
            var hits=0;var matches=0;var displacement=0;j=0
            for(i in local.indices){
                if(i%8192==0)guard()
                while(j>0&&local[i]!=pattern(j))j=prefix[j-1]
                if(local[i]==pattern(j))j++
                if(j!=anchor.length)continue
                val delta=i-anchor.length+1-anchor.offset
                j=prefix[j-1]
                if(++hits>MAX_HITS)return Search(Status.SEARCH_INCOMPLETE)
                if(extent.any{it.offset+delta<0||it.offset.toLong()+delta+it.length>local.size})continue
                val aligned=required.all{f->(0 until f.length).all{k->reference[f.offset+k]==local[f.offset+delta+k]}}
                if(aligned){displacement=delta;if(++matches==2)return Search(Status.AMBIGUOUS)}
            }
            return if(matches==0)Search(Status.NOT_FOUND)else Search(if(displacement==0)Status.SAME_POSITION_UNIQUE else Status.RELOCATED_UNIQUE,displacement)
        }finally{prefix.fill(0)}
    }
    fun inspect(reference:ByteArray,local:ByteArray,definitions:List<Definition>,guard:()->Unit={}):Report =
        inspectObserved(reference,local,definitions,guard){_,_,_->}
    /** Positions are ephemeral trusted-host observations, never report fields. */
    fun inspectObserved(reference:ByteArray,local:ByteArray,definitions:List<Definition>,guard:()->Unit,
        observe:(Definition,MatchKind,List<Field>)->Unit):Report{
        require(reference.size in 1..KnowledgeAssetCrypto.MAX&&local.size in 1..KnowledgeAssetCrypto.MAX)
        var scanned=0L
        fun run(anchor:Field,required:List<Field>,extent:List<Field>):Search{
            if(scanned+local.size>MAX_SCAN)return Search(Status.SCAN_BUDGET)
            scanned+=local.size
            return search(reference,local,anchor,required,extent,guard)
        }
        fun distinct(field:Field):Int{
            val seen=BooleanArray(256)
            var count=0
            for(i in field.offset until field.offset+field.length){
                val v=reference[i].toInt() and 255
                if(!seen[v]){seen[v]=true;count++}
            }
            return count
        }
        val rows=definitions.take(MAX_DEFINITIONS).map{d->
            guard()
            val fields=d.fields
            require(fields.isNotEmpty()&&fields.all{it.offset>=0&&it.length>0&&it.offset.toLong()+it.length<=reference.size})
            val sorted=fields.sortedBy{it.offset};val anchor=fields.first()
            fun result(status:Status)=Row(d.name,d.rows,d.columns,status)
            if(!d.complete||sorted.zipWithNext().any{(a,b)->a.offset+a.length>b.offset})
                return@map result(Status.INSUFFICIENT_PATTERN)
            val exact=if(anchor.length>=16&&distinct(anchor)>=4)run(anchor,fields,fields)else Search(Status.INSUFFICIENT_PATTERN)
            val row=result(exact.status)
            fun record(match:Search,kind:MatchKind){match.displacement?.let{delta->observe(d,kind,fields.map{it.copy(offset=it.offset+delta)})}}
            record(exact,MatchKind.EXACT)
            if(exact.status!=Status.NOT_FOUND&&exact.status!=Status.INSUFFICIENT_PATTERN)return@map row
            val axes=fields.drop(1)
            val axis=axes.sortedWith(compareByDescending<Field>{it.length}.thenBy{it.offset}).firstOrNull()
            val minimumAxes=(if(d.columns>1)1 else 0)+(if(d.rows>1)1 else 0)
            var hint:AxisHint?=null
            if(minimumAxes>0&&axes.size>=minimumAxes&&axis!=null&&axis.length>=8&&distinct(axis)>=4&&axes.sumOf{it.length}>=16){
                val found=run(axis,axes,fields)
                val delta=found.displacement
                hint=if(delta==null)AxisHint(found.status)else{
                    var changed=0
                    for(i in 0 until anchor.length)if(reference[anchor.offset+i]!=local[anchor.offset+delta+i])changed++
                    record(found,MatchKind.AXES)
                    AxisHint(found.status,anchor.length,changed)
                }
            }
            var values:ValuesHint?=null
            if(exact.status==Status.NOT_FOUND&&minimumAxes>0&&axes.size>=minimumAxes&&(hint==null||hint.status==Status.NOT_FOUND)){
                val found=run(anchor,listOf(anchor),fields)
                val delta=found.displacement
                values=if(delta==null)ValuesHint(found.status)else{
                    var compared=0;var changed=0;var changedFields=0
                    for(field in axes){
                        var n=0
                        for(i in 0 until field.length)if(reference[field.offset+i]!=local[field.offset+delta+i])n++
                        compared+=field.length;changed+=n
                        if(n>0)changedFields++
                    }
                    record(found,MatchKind.VALUES)
                    ValuesHint(found.status,compared,changed,axes.size,changedFields)
                }
            }
            row.copy(axisHint=hint,valuesHint=values)
        }
        guard();return Report(definitions.size,rows)
    }
}
