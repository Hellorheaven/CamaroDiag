package com.camarodiag.gen5.knowledge

/** Descriptive comparison of already attributed, decoded Mode 06 results.
 * Changed limits and missing observations are not improvements or failures. */
internal object KnowledgeMonitorComparison {
    data class Key(val mid:Int,val tid:Int,val uasid:Int)
    enum class Status { COMPARABLE, LIMITS_CHANGED, DEFINITION_CHANGED, REFERENCE_ONLY, CURRENT_ONLY, INVALID_OR_AMBIGUOUS }
    data class Row(val responder:String,val key:Key,val before:KnowledgeMonitorMeasurement?,
        val after:KnowledgeMonitorMeasurement?,val status:Status){
        val delta:Double? get()=if(status==Status.COMPARABLE&&before!=null&&after!=null)
            (after.value-before.value).takeIf{it.isFinite()} else null
    }
    fun compare(responder:String,reference:KnowledgeMonitorContext,current:KnowledgeMonitorContext):List<Row>{
        fun index(context:KnowledgeMonitorContext)=context.measurements.groupBy{Key(it.mid,it.tid,it.uasid)}
        val before=index(reference)
        val after=index(current)
        return (before.keys+after.keys).sortedWith(compareBy<Key>{it.mid}.thenBy{it.tid}.thenBy{it.uasid}).map{key->
            val old=before[key]?.singleOrNull()
            val now=after[key]?.singleOrNull()
            fun valid(m:KnowledgeMonitorMeasurement)=m.value.isFinite()&&m.minimum.isFinite()&&m.maximum.isFinite()&&
                m.minimum<=m.maximum&&m.unit.isNotBlank()&&m.monitor.isNotBlank()&&m.test.isNotBlank()
            val status=when{
                before[key]?.size?.let{it!=1}==true||after[key]?.size?.let{it!=1}==true||
                    old!=null&&!valid(old)||now!=null&&!valid(now)->Status.INVALID_OR_AMBIGUOUS
                old==null->Status.CURRENT_ONLY
                now==null->Status.REFERENCE_ONLY
                old.unit!=now.unit||old.monitor!=now.monitor||old.test!=now.test->Status.DEFINITION_CHANGED
                old.minimum!=now.minimum||old.maximum!=now.maximum->Status.LIMITS_CHANGED
                else->Status.COMPARABLE
            }
            Row(responder,key,old,now,status)
        }
    }
}
