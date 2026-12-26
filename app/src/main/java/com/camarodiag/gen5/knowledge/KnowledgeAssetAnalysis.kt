package com.camarodiag.gen5.knowledge

import java.security.MessageDigest
import java.util.Locale
import org.json.JSONObject

/** Pure local catalogue lookup and aggregate reference-relative analysis.
 * No raw bytes, local digest, filename, address or ECU command in results. */
internal object KnowledgeAssetAnalysis {
    enum class Scope { MATCH, UNKNOWN, OTHER }
    data class Match(val bindingId:String,val reference:AssetReference,val scope:Scope)
    data class ComparisonCandidate(val bindingId:String,val referenceId:String,val kind:String,val sameSize:Boolean,val referenceSize:Int){
        val referenceBytesCompared get()=false
        val compatibilityConfirmed get()=false
        val executionAuthorized get()=false
    }
    data class Identification(val localSize:Int,val matches:List<Match>,val matchedReferenceCount:Int,
        val exactScopeSameSizeObjects:Int,val exactScopeOtherSizeObjects:Int,
        val comparisonCandidates:List<ComparisonCandidate> = emptyList(),val comparisonCandidateCount:Int=0){
        val digestMatched get()=matchedReferenceCount>0
        val physicalOriginVerified get()=false
        val compatibilityConfirmed get()=false
    }
    private fun eq(a:String,b:String)=a.trim().equals(b.trim(),ignoreCase=true)
    internal fun variantScope(v:AssetVariant,context:KnowledgeContext,fuel:String):Scope{
        if(!eq(v.make,context.make)||!eq(v.model,context.model)||context.year?.let{it in v.from..v.to}!=true)return Scope.OTHER
        val unspecified=setOf("","unknown","inconnu","all","all engines","all documented")
        fun known(value:String)=value.trim().lowercase(Locale.ROOT) !in unspecified
        val engines=v.engineCodes.ifEmpty{listOfNotNull(v.engine)}.filter(::known)
        val fuels=v.fuels.filter(::known)
        val engineKnown=known(context.engine)
        val fuelKnown=known(fuel)
        // Missing information in one dimension cannot erase an explicit
        // contradiction in another. Never promote placeholders to exact matches.
        if(engineKnown&&engines.isNotEmpty()&&engines.none{eq(it,context.engine)})return Scope.OTHER
        if(fuelKnown&&fuels.isNotEmpty()&&fuels.none{eq(it,fuel)})return Scope.OTHER
        if(!engineKnown||!fuelKnown||engines.isEmpty()||fuels.isEmpty()||v.scopeRestricted)return Scope.UNKNOWN
        return Scope.MATCH
    }
    fun identify(catalog:KnowledgeAssetCatalog,bytes:ByteArray,context:KnowledgeContext,fuel:String,
        guard:()->Unit={}):Identification=identifyFiltered(catalog,bytes,context,fuel,guard,{_,_,_,_->true})
    fun identifyFiltered(catalog:KnowledgeAssetCatalog,bytes:ByteArray,context:KnowledgeContext,fuel:String,
        guard:()->Unit,candidateFilter:(ComparisonCandidate,AssetBinding,AssetReference,AssetObject)->Boolean,
        candidateGroup:((ComparisonCandidate)->String)?=null):Identification{
        guard();require(bytes.size in 1..KnowledgeAssetDownload.MOBILE_MAX&&context.make.isNotBlank()&&context.model.isNotBlank()&&context.year?.let{it in 1886..2100}==true)
        val digest=MessageDigest.getInstance("SHA-256")
        var offset=0
        while(offset<bytes.size){guard();val n=minOf(8192,bytes.size-offset);digest.update(bytes,offset,n);offset+=n}
        val hash=digest.digest()
        val key=try{"object."+hash.joinToString(""){"%02x".format(Locale.ROOT,it.toInt() and 255)}}finally{hash.fill(0)}
        val objects=catalog.objects.associateBy{it.id}
        val refs=catalog.references.associateBy{it.id}
        val matched=mutableListOf<Match>();val matchedReferences=mutableSetOf<String>();val same=mutableSetOf<String>();val other=mutableSetOf<String>()
        val scopeByRef=mutableMapOf<String,Scope>()
        val order=compareBy<Match>{it.scope.ordinal}.thenBy{it.reference.id}.thenBy{it.bindingId}
        val candidates=mutableMapOf<String,ComparisonCandidate>()
        val groupByObject=mutableMapOf<String,String>();val conflictingObjects=mutableSetOf<String>()
        val candidateOrder=compareByDescending<ComparisonCandidate>{it.sameSize}.thenBy{it.kind}.thenBy{it.bindingId}.thenBy{it.referenceId}
        for(binding in catalog.bindings){
            guard()
            if(binding.kind !in setOf("firmware","calibration"))continue
            val obj=objects.getValue(binding.objectId)
            for(id in binding.references){
                val ref=refs.getValue(id)
                guard()
                val scope=scopeByRef.getOrPut(id){
                    val statuses=ref.variants.map{variantScope(it,context,fuel)}
                    when{
                        Scope.MATCH in statuses->Scope.MATCH
                        statuses.isEmpty()||Scope.UNKNOWN in statuses->Scope.UNKNOWN
                        else->Scope.OTHER
                    }
                }
                if(scope==Scope.MATCH)(if(obj.size==bytes.size)same else other).add(obj.id)
                if(scope==Scope.MATCH&&binding.format=="bin"&&obj.id!=key){
                    val lead=ComparisonCandidate(binding.id,ref.id,ref.kind,obj.size==bytes.size,obj.size)
                    if(candidateFilter(lead,binding,ref,obj)){
                        if(candidateGroup!=null){
                            val group=candidateGroup(lead);require(group.isNotEmpty())
                            val prior=groupByObject[obj.id]
                            if(prior!=null&&prior!=group){conflictingObjects.add(obj.id);candidates.remove(obj.id)}
                            else groupByObject[obj.id]=group
                        }
                        if(obj.id in conflictingObjects)continue
                        val previous=candidates[obj.id]
                        if(previous==null||candidateOrder.compare(lead,previous)<0)candidates[obj.id]=lead
                    }
                }
                if(obj.id==key&&obj.size==bytes.size){
                    matchedReferences.add(ref.id)
                    // Several bindings may point to the same reference.
                    // Count it once and retain the deterministic best binding.
                    val match=Match(binding.id,ref,scope)
                    val index=matched.indexOfFirst{it.reference.id==ref.id}
                    if(index<0)matched+=match
                    else if(order.compare(match,matched[index])<0)matched[index]=match
                    matched.sortWith(order)
                    if(matched.size>30)matched.removeAt(matched.lastIndex)
                }
            }
        }
        guard()
        val shortlist=if(matchedReferences.isNotEmpty())emptyList()else if(candidateGroup==null)candidates.values.sortedWith(candidateOrder).take(12)else{
            val groups=candidates.entries.groupBy({groupByObject.getValue(it.key)},{it.value}).map{(key,members)->key to members.sortedWith(candidateOrder)}
            groups.sortedWith(compareByDescending<Pair<String,List<ComparisonCandidate>>>{minOf(4,it.second.size)}
                .thenByDescending{minOf(4,it.second.count{lead->lead.sameSize})}.thenBy{it.first})
                .flatMap{it.second}.take(12)
        }
        return Identification(bytes.size,matched.toList(),matchedReferences.size,same.size,other.size,shortlist,if(matchedReferences.isEmpty())candidates.size else 0)
    }

    data class Region(val kind:String,val offset:Int,val length:Int)
    data class Layout(val id:String,val bindingId:String,val referenceSize:Int,val regions:List<Region>,val sourceIds:List<String>)
    enum class RegionStatus { NO_REVIEWED_LAYOUT, DIFFERENT_LENGTH, REFERENCE_REGIONS_ONLY }
    data class RegionCount(val kind:String,val regionCount:Int,val comparedBytes:Int,val changedBytes:Int)
    data class RegionComparison(val status:RegionStatus,val regions:List<RegionCount> = emptyList(),
        val unclassifiedComparedBytes:Int?=null,val unclassifiedChangedBytes:Int?=null,
        val sourceIds:List<String> = emptyList()){
        val candidateLayoutVerified get()=false
        val executionAuthorized get()=false
    }
    private val kinds=setOf("program","calibration","metadata","padding","other")
    private fun JSONObject.exact(vararg names:String){require(keys().asSequence().toSet()==names.toSet())}
    private fun JSONObject.integer(key:String,min:Int,max:Int):Int{
        val n=get(key);require(n is Int||n is Long)
        return (n as Number).toLong().also{require(it in min.toLong()..max.toLong())}.toInt()
    }
    fun parseLayouts(root:JSONObject,catalog:KnowledgeAssetCatalog):List<Layout>{
        if(!root.has("ecu_comparison_layouts"))return emptyList()
        val rows=root.getJSONArray("ecu_comparison_layouts");require(rows.length()<=10000)
        val bindings=catalog.bindings.associateBy{it.id};val objects=catalog.objects.associateBy{it.id}
        val refs=catalog.references.associateBy{it.id}
        return (0 until rows.length()).map{i->
            val row=rows.getJSONObject(i)
            row.exact("id","schema","bindingId","referenceSize","regions","sourceIds","executionAuthorized")
            require(row.get("schema")=="camarodiag-reference-layout-v1"&&row.get("executionAuthorized")==false)
            val bindingId=row.get("bindingId") as? String?:error("Invalid binding")
            val b=bindings.getValue(bindingId)
            require(b.kind in setOf("firmware","calibration")&&b.format=="bin")
            val size=row.integer("referenceSize",1,KnowledgeAssetCrypto.MAX)
            require(objects.getValue(b.objectId).size==size)
            val allowed=b.references.flatMap{refs.getValue(it).sourceIds}.toSet()
            val sourceRows=row.getJSONArray("sourceIds");require(sourceRows.length() in 1..8)
            val sources=(0 until sourceRows.length()).map{sourceRows.get(it) as? String?:error("Invalid source")}
            require(sources==sources.distinct().sorted()&&sources.all{it in allowed&&it.matches(Regex("[a-z0-9][a-z0-9.-]{0,159}"))&&
                !Regex("\\b[A-HJ-NPR-Z0-9]{17}\\b",RegexOption.IGNORE_CASE).containsMatchIn(it)})
            val regions=row.getJSONArray("regions");require(regions.length() in 1..256)
            var end=0
            val parsed=(0 until regions.length()).map{j->
                val r=regions.getJSONObject(j);r.exact("kind","offset","length")
                val kind=r.get("kind") as? String?:error("Invalid region kind")
                val offset=r.integer("offset",0,size-1);val length=r.integer("length",1,size)
                require(kind in kinds&&offset>=end&&offset+length<=size)
                end=offset+length;Region(kind,offset,length)
            }
            val body=JSONObject(row.toString()).also{it.remove("id")}
            val id="layout."+KnowledgeAssetCrypto.hash(KnowledgeAssetParser.canonical(body).toByteArray(Charsets.UTF_8))
            require(row.get("id")==id)
            Layout(id,bindingId,size,parsed,sources)
        }.also{require(it.map{r->r.bindingId}.distinct().size==it.size)}
    }
    fun compare(reference:ByteArray,observed:ByteArray,layout:Layout?,guard:()->Unit={}):RegionComparison{
        guard();require(reference.size in 1..KnowledgeAssetCrypto.MAX&&observed.size in 1..KnowledgeAssetCrypto.MAX)
        if(layout==null)return RegionComparison(RegionStatus.NO_REVIEWED_LAYOUT)
        require(layout.referenceSize==reference.size)
        if(reference.size!=observed.size)return RegionComparison(RegionStatus.DIFFERENT_LENGTH)
        val counts=linkedMapOf<String,RegionCount>()
        var covered=0;var priorEnd=0
        require(layout.regions.size in 1..256)
        for(r in layout.regions){
            require(r.kind in kinds&&r.offset>=priorEnd&&r.length>0&&r.offset.toLong()+r.length<=reference.size.toLong())
            priorEnd=r.offset+r.length;covered+=r.length
            val c=counts[r.kind]?:RegionCount(r.kind,0,0,0)
            counts[r.kind]=c.copy(regionCount=c.regionCount+1,comparedBytes=c.comparedBytes+r.length)
        }
        val changedByKind=mutableMapOf<String,Int>();var unclassified=0;var index=0
        for(i in reference.indices){
            if(i%8192==0)guard()
            while(index<layout.regions.size&&i>=layout.regions[index].offset+layout.regions[index].length)index++
            if(reference[i]==observed[i])continue
            val r=layout.regions.getOrNull(index)
            if(r!=null&&i>=r.offset)changedByKind[r.kind]=(changedByKind[r.kind]?:0)+1 else unclassified++
        }
        guard()
        return RegionComparison(RegionStatus.REFERENCE_REGIONS_ONLY,counts.values.sortedBy{it.kind}.map{it.copy(changedBytes=changedByKind[it.kind]?:0)},
            reference.size-covered,unclassified,layout.sourceIds.toList())
    }
}
