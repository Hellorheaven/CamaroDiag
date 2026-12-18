package com.camarodiag.gen5.knowledge

/** Geometry overlap only. A matching dimension cannot identify a table or its function. */
internal object KnowledgeTableShapeReview {
    private val dimensions=setOf(4,8,12,16,24,32)
    private val encodings=listOf("U16LE","U16BE","S16LE","S16BE")
    data class Key(val encoding:String,val firstAxisWords:Int,val secondAxisWords:Int)
    data class Geometry(val key:Key,val localHintCount:Int,val sourceIds:List<String>)
    data class Report(val bindingId:String,val pairCount:Int,val reviewedTableCount:Int,val eligibleTableCount:Int,
        val geometries:List<Geometry>,val partialScan:Boolean){
        val reviewedGeometryCount get()=geometries.size
        val overlapGeometryCount get()=geometries.count{it.localHintCount>0}
        val tableDefinitionsVerified get()=false
        val compatibilityConfirmed get()=false
        val executionAuthorized get()=false
        val publicationAuthorized get()=false
    }
    fun review(report:KnowledgeTableShapes.Report,catalog:KnowledgeAssetCatalog,bindingId:String,guard:()->Unit={}):Report{
        require(catalog.bindings.any{it.id==bindingId&&it.kind=="calibration"&&it.format=="bin"})
        val known=mutableMapOf<Key,MutableSet<String>>()
        var pairCount=0;var reviewed=0;var eligible=0
        for(pair in catalog.tablePairs){
            guard()
            if(pair.referenceBindingId!=bindingId&&pair.candidateBindingId!=bindingId)continue
            pairCount++
            val reverse=pair.candidateBindingId==bindingId
            fun field(f:KnowledgeTableComparison.Field)=if(reverse)f.candidate else f.reference
            for(t in pair.tables){
                reviewed++
                if(t.columns !in dimensions||t.rows !in dimensions)continue
                val x=field(t.xAxis?:continue);val y=field(t.yAxis?:continue);val v=field(t.values)
                fun encoding(e:KnowledgeTableComparison.Encoding)=e.type.name+(if(e.little)"LE" else "BE")
                val e=encoding(x)
                if(e !in encodings||encoding(y)!=e||encoding(v)!=e)continue
                val key=when{
                    x.offset+t.columns*2==y.offset&&y.offset+t.rows*2==v.offset->Key(e,t.columns,t.rows)
                    y.offset+t.rows*2==x.offset&&x.offset+t.columns*2==v.offset->Key(e,t.rows,t.columns)
                    else->continue
                }
                eligible++
                val sources=known.getOrPut(key){linkedSetOf()}
                for(id in pair.sourceIds)if(sources.size<8)sources.add(id)
            }
        }
        val hints=report.rows.flatMap{r->r.shapes.map{s->Key(r.encoding,s.firstAxisWords,s.secondAxisWords) to s.count}}.toMap()
        val geometries=known.entries.sortedWith(compareBy<Map.Entry<Key,MutableSet<String>>>{encodings.indexOf(it.key.encoding)}
            .thenBy{it.key.firstAxisWords}.thenBy{it.key.secondAxisWords}).map{(key,sources)->
                Geometry(key,hints[key]?:0,sources.sorted())
            }
        guard()
        return Report(bindingId,pairCount,reviewed,eligible,geometries,report.rows.any{it.truncated})
    }
}
