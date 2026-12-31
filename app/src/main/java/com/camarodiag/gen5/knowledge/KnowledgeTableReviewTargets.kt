package com.camarodiag.gen5.knowledge

/** Bounded catalogue-only documentary selection, not vehicle compatibility.
 * Reuses the same exact variant checks as local binary identification. */
internal object KnowledgeTableReviewTargets {
    private const val MAX_BINDINGS=24
    private const val MAX_TARGETS=12
    data class Target(val first:AssetBinding,val second:AssetBinding,val firstReference:AssetReference,
        val secondReference:AssetReference,val existingTableCount:Int,val sharedSourceCount:Int,
        val intermediateObjectCount:Int=0){
        val key get()=listOf(first.id,second.id).sorted()
    }
    data class Selection(val targets:List<Target> = emptyList(),val eligibleBindingCount:Int=0,
        val eligibleObjectCount:Int=0,val scannedBindingCount:Int=0,val ambiguousPairCount:Int=0,
        val distinctTargetCount:Int=0,val truncated:Boolean=false)
    private data class Scope(val manufacturer:String,val family:String,val module:String,val hardware:String,
        val os:String,val variant:String,val source:String)
    private data class Eligible(val binding:AssetBinding,val scopes:Map<Scope,AssetReference>)
    private val order=compareByDescending<Target>{it.intermediateObjectCount}.thenByDescending{it.existingTableCount>0}.thenByDescending{it.sharedSourceCount}
        .thenBy{it.first.id}.thenBy{it.second.id}
    fun options(catalog:KnowledgeAssetCatalog,context:KnowledgeContext):List<Target> = select(catalog,context).targets
    data class FuelScope(val family:String,val fuel:String)
    /** Unlike corroboration, a documentary review can start with two
     * known generic binaries that have no reviewed table definitions yet. */
    private fun validFlexReference(r:AssetReference,family:String):Boolean =
        r.manufacturer=="GM"&&r.module=="ECM"&&r.family==family&&
            r.kind=="calibration"&&r.format=="bin"&&
            r.hardware?.trim()?.lowercase(java.util.Locale.ROOT).orEmpty() !in
                setOf("","unknown","n/a","none","inconnu","all","generic")&&
            KnowledgeIdentityLookup.numericOs(r.os)!=null&&r.sourceIds.isNotEmpty()&&
            r.variantIds.size==r.variants.size&&r.variantIds.isNotEmpty()

    /** All aliases on a FlexFuel binding must support at least one common
     * documented controller, variant and source for the requested fuel. Keep
     * raw identifiers here because the reviewed-pair schema uses exact strings. */
    private fun flexBindingScopes(binding:AssetBinding,refs:Map<String,AssetReference>,
        context:KnowledgeContext,family:String,fuel:String):Map<Scope,AssetReference>{
        if(binding.references.isEmpty())return emptyMap()
        val maps=binding.references.map{id->
            val r=refs[id]?:return emptyMap()
            if(!validFlexReference(r,family))return emptyMap()
            val scopes=linkedMapOf<Scope,AssetReference>()
            for((v,variant) in r.variants.zip(r.variantIds)){
                if(variant.isBlank()||KnowledgeAssetAnalysis.variantScope(v,context,fuel)!=KnowledgeAssetAnalysis.Scope.MATCH)continue
                for(source in r.sourceIds)scopes[Scope(r.manufacturer,r.family,r.module,
                    requireNotNull(r.hardware),requireNotNull(r.os),variant,source)]=r
            }
            scopes
        }
        val common=maps.drop(1).fold(maps.first().keys.toSet()){keys,map->keys.intersect(map.keys)}
        return maps.first().filterKeys{it in common}
    }

    fun flexFuelScopes(catalog:KnowledgeAssetCatalog,context:KnowledgeContext):List<FuelScope>{
        val refs=catalog.references.associateBy{it.id}
        val objects=catalog.objects.map{it.id}.toSet()
        val scopes=linkedSetOf<FuelScope>()
        for(binding in catalog.bindings){
            if(binding.kind!="calibration"||binding.format!="bin"||binding.objectId !in objects)continue
            for(id in binding.references){
                val ref=refs[id]?:continue
                val family=ref.family
                if(family !in setOf("E39","E39A")||!validFlexReference(ref,family))continue
                for(variant in ref.variants)for(rawFuel in variant.fuels){
                    val fuel=rawFuel.trim().lowercase(java.util.Locale.ROOT)
                    val scope=FuelScope(family,fuel)
                    if(fuel.isNotBlank()&&scope !in scopes&&flexBindingScopes(binding,refs,context,family,fuel).isNotEmpty())
                        scopes.add(scope)
                }
            }
        }
        return scopes.sortedWith(compareBy<FuelScope>{it.family}.thenBy{it.fuel})
    }
    fun selectFlexFuel(catalog:KnowledgeAssetCatalog,context:KnowledgeContext,scope:FuelScope):Selection{
        require(scope in flexFuelScopes(catalog,context))
        return select(catalog,context.copy(other=context.other+("fuel" to scope.fuel)),scope.family)
    }
    fun select(catalog:KnowledgeAssetCatalog,context:KnowledgeContext,family:String?=null):Selection{
        if(context.make.isBlank()||context.model.isBlank()||context.year?.let{it in 1886..2100}!=true)return Selection()
        val fuel=context.other["fuel"].orEmpty()
        val refs=catalog.references.associateBy{it.id}
        val objects=catalog.objects.associateBy{it.id}
        val reviewed=catalog.tablePairs.groupBy{listOf(it.referenceBindingId,it.candidateBindingId).sorted()}
        val reviewedIds=reviewed.keys.flatten().toSet()
        val eligible=catalog.bindings.asSequence().filter{it.kind=="calibration"&&it.format=="bin"}.mapNotNull{b->
            if(b.objectId !in objects)return@mapNotNull null
            if(family in setOf("E39","E39A")){
                val scopes=flexBindingScopes(b,refs,context,requireNotNull(family),fuel)
                return@mapNotNull if(scopes.isEmpty())null else Eligible(b,scopes)
            }
            val scopes=linkedMapOf<Scope,AssetReference>()
            for(id in b.references){
                val r=refs[id]?:continue
                val hw=r.hardware?.takeIf{it.isNotBlank()}?:continue
                val os=r.os?.takeIf{it.isNotBlank()}?:continue
                if(r.kind!="calibration"||r.variants.size!=r.variantIds.size||
                    family!=null&&!r.family.equals(family,ignoreCase=true))continue
                for((v,variant) in r.variants.zip(r.variantIds)){
                    if(KnowledgeAssetAnalysis.variantScope(v,context,fuel)!=KnowledgeAssetAnalysis.Scope.MATCH)continue
                    for(source in r.sourceIds)scopes.putIfAbsent(Scope(r.manufacturer,r.family,r.module,hw,os,variant,source),r)
                }
            }
            if(scopes.isEmpty())null else Eligible(b,scopes)
        }.sortedWith(compareByDescending<Eligible>{it.binding.id in reviewedIds}.thenBy{it.binding.id}).toList()
        val objectIds=mutableSetOf<String>();val first=mutableListOf<Eligible>();val aliases=mutableListOf<Eligible>()
        for(e in eligible){if(objectIds.add(e.binding.objectId))first.add(e)else aliases.add(e)}
        val shortlist=(first+aliases).take(MAX_BINDINGS)
        val byId=eligible.associateBy{it.binding.id}
        // Count conflicting definitions by content, not just by catalogue alias.
        // Only definitions with eligible endpoints and a shared documented scope
        // participate; unrelated controller families must not block each other.
        val reviewedByObject=catalog.tablePairs.mapNotNull{p->
            val a=byId[p.referenceBindingId]?:return@mapNotNull null
            val b=byId[p.candidateBindingId]?:return@mapNotNull null
            if(a.binding.objectId==b.binding.objectId||
                a.scopes.keys.intersect(b.scopes.keys).none{it.source in p.sourceIds})return@mapNotNull null
            listOf(a.binding.objectId,b.binding.objectId).sorted() to p
        }.groupBy({it.first},{it.second})
        val ambiguousObjects=reviewedByObject.filterValues{it.size>1}.keys
        val graph=mutableMapOf<String,MutableMap<String,KnowledgeTableComparison.PairDefinition>>()
        for((_,pairs) in reviewed){
            val pair=pairs.singleOrNull()?:continue
            val a=pair.referenceBindingId;val b=pair.candidateBindingId
            if(a !in byId||b !in byId||pair.tables.isEmpty())continue
            val objectKey=listOf(byId.getValue(a).binding.objectId,byId.getValue(b).binding.objectId).sorted()
            if(objectKey in ambiguousObjects)continue
            graph.getOrPut(a){mutableMapOf()}[b]=pair
            graph.getOrPut(b){mutableMapOf()}[a]=pair
        }
        fun intermediates(a:Eligible,b:Eligible,common:Set<Scope>):Int{
            val left=graph[a.binding.id].orEmpty();val right=graph[b.binding.id].orEmpty()
            val found=mutableSetOf<String>()
            for((via,p) in left){
                val q=right[via]?:continue
                val middle=byId[via]?:continue
                if(middle.binding.objectId==a.binding.objectId||middle.binding.objectId==b.binding.objectId)continue
                if(common.any{it in middle.scopes&&it.source in p.sourceIds&&it.source in q.sourceIds})
                    found.add(middle.binding.objectId)
            }
            return found.size
        }
        val results=mutableMapOf<List<String>,Target>()
        val ambiguous=mutableSetOf<List<String>>()
        for(i in shortlist.indices)for(j in i+1 until shortlist.size){
            val a=shortlist[i];val b=shortlist[j]
            if(a.binding.objectId==b.binding.objectId)continue
            val common=a.scopes.keys.intersect(b.scopes.keys)
            if(common.isEmpty())continue
            val key=listOf(a.binding.id,b.binding.id).sorted()
            val objectKey=listOf(a.binding.objectId,b.binding.objectId).sorted()
            val pairs=reviewed[key].orEmpty()
            if(pairs.size>1||objectKey in ambiguousObjects){ambiguous.add(objectKey);continue}
            // If one reviewed definition already exists for these objects,
            // prefer its actual binding pair instead of offering a new alias.
            if(reviewedByObject[objectKey].orEmpty().isNotEmpty()&&pairs.isEmpty())continue
            val p=pairs.singleOrNull()
            val firstId=p?.referenceBindingId?:key[0]
            val (left,right)=if(a.binding.id==firstId)a to b else b to a
            val shared=common.sortedWith(compareBy<Scope>{it.manufacturer}.thenBy{it.family}.thenBy{it.module}
                .thenBy{it.hardware}.thenBy{it.os}.thenBy{it.variant}.thenBy{it.source}).first()
            val target=Target(left.binding,right.binding,left.scopes.getValue(shared),right.scopes.getValue(shared),
                p?.tables?.size?:0,common.map{it.source}.distinct().size,intermediates(a,b,common))
            val prior=results[objectKey]
            if(prior==null||order.compare(target,prior)<0)results[objectKey]=target
        }
        val ordered=results.values.sortedWith(order)
        return Selection(ordered.take(MAX_TARGETS),eligible.size,objectIds.size,shortlist.size,ambiguous.size,ordered.size,
            eligible.size>shortlist.size||ordered.size>MAX_TARGETS)
    }
}
