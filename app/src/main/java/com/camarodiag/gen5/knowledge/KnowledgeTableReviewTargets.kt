package com.camarodiag.gen5.knowledge

/** Select documentary targets only from signed catalogue metadata.
 * This is a convenience shortlist, never a compatibility decision. */
internal object KnowledgeTableReviewTargets {
    data class Target(val first:AssetBinding,val second:AssetBinding,val firstReference:AssetReference,
        val secondReference:AssetReference,val existingTableCount:Int){
        val key get()=listOf(first.id,second.id).sorted()
    }
    private fun compatible(a:AssetReference,b:AssetReference)=
        a.kind=="calibration"&&b.kind=="calibration"&&a.hardware?.isNotBlank()==true&&a.os?.isNotBlank()==true&&
        a.manufacturer==b.manufacturer&&a.family==b.family&&a.module==b.module&&a.hardware==b.hardware&&a.os==b.os&&
        a.variantIds.any{it in b.variantIds}&&a.sourceIds.any{it in b.sourceIds}
    fun options(catalog:KnowledgeAssetCatalog,context:KnowledgeContext):List<Target>{
        if(context.make.isBlank()||context.model.isBlank()||context.year==null)return emptyList()
        val refs=catalog.references.associateBy{it.id}
        val visible=catalog.browse(context.make,context.model,context.year,context.other["fuel"].orEmpty(),"calibration",30,context.engine)
        val bindings=visible.asSequence().flatMap{it.bindings.asSequence()}.filter{it.kind=="calibration"&&it.format=="bin"}
            .distinctBy{it.id}.take(24).sortedBy{it.id}.toList()
        val reviewed=catalog.tablePairs.groupBy{listOf(it.referenceBindingId,it.candidateBindingId).sorted()}
        val result=mutableListOf<Target>()
        for(i in bindings.indices)for(j in i+1 until bindings.size){
            val a=bindings[i];val b=bindings[j]
            if(a.objectId==b.objectId)continue
            val key=listOf(a.id,b.id)
            val pairs=reviewed[key].orEmpty()
            if(pairs.size>1)continue
            val candidates=a.references.mapNotNull{refs[it]}.flatMap{left->
                b.references.mapNotNull{refs[it]}.filter{right->compatible(left,right)}.map{left to it}
            }
            val (left,right)=candidates.firstOrNull()?:continue
            result.add(Target(a,b,left,right,pairs.singleOrNull()?.tables?.size?:0))
        }
        // Prefer extending already documented pairs; stable ordering for retry.
        return result.sortedWith(compareByDescending<Target>{it.existingTableCount>0}
            .thenBy{it.first.id}.thenBy{it.second.id}).take(12)
    }
}
