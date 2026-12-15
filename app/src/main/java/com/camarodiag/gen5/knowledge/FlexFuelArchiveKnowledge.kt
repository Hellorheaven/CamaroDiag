package com.camarodiag.gen5.knowledge

/** Private archive identification. Matching bytes to a catalogue digest is
 * distinct from verifying a physical ECU or a compatible fuel calibration. */
internal object FlexFuelArchiveKnowledge {
    enum class Scope { ENGINE_MATCH, ENGINE_UNCONFIRMED, OTHER }
    data class Match(val reference:AssetReference,val scope:Scope)
    data class FamilyCandidates(val family:String,val total:Int,val leads:List<KnowledgeAssetAnalysis.ComparisonCandidate>,
        val sameSizeObjects:Int,val otherSizeObjects:Int)
    data class EmbeddedEngineObservation(val engineRpo: String, val repeatedRecords: Int,
        val selectedEngineConflict: Boolean?) {
        val calibrationApplicationVerified get() = false
    }
    data class Report(val size:Int,val totalMatches:Int,val matches:List<Match>,
        val sameSizeCandidates:Int,val otherSizeCandidates:Int,val families:List<FamilyCandidates> = emptyList(),
        val ambiguousFamilyObjects:Int=0,
        val embeddedEngine:EmbeddedEngineObservation?=null){
        fun detailedCandidate(family:String,bindingId:String,referenceId:String):KnowledgeAssetAnalysis.ComparisonCandidate?=
            families.singleOrNull{it.family==family}?.leads?.singleOrNull{
                it.bindingId==bindingId&&it.referenceId==referenceId
            }
        fun batch(family:String):KnowledgeAssetAnalysis.Identification{
            val group=families.single{it.family==family}
            return KnowledgeAssetAnalysis.Identification(size,emptyList(),0,
                group.sameSizeObjects,group.otherSizeObjects,group.leads,group.total)
        }
        val physicalOriginVerified get()=false
        val compatibilityConfirmed get()=false
    }
    private fun eq(a:String,b:String)=a.trim().equals(b.trim(),true)
    private fun scope(reference:AssetReference,context:KnowledgeContext):Scope{
        if(reference.family.trim().uppercase(java.util.Locale.ROOT) !in setOf("E39","E39A")||
            !eq(reference.manufacturer,"GM")||!eq(reference.module,"ECM"))return Scope.OTHER
        val year=context.year?:return Scope.OTHER
        val unspecified=setOf("","all","all engines","all documented","unknown","inconnu")
        fun known(value:String)=value.trim().lowercase(java.util.Locale.ROOT) !in unspecified
        val levels=reference.variants.filter{eq(it.make,context.make)&&eq(it.model,context.model)&&year in it.from..it.to}.map{v->
            val engines=v.engineCodes.ifEmpty{listOfNotNull(v.engine)}.filter(::known)
            when{
                !known(context.engine)||engines.isEmpty()->Scope.ENGINE_UNCONFIRMED
                engines.any{eq(it,context.engine)}->if(v.scopeRestricted)Scope.ENGINE_UNCONFIRMED else Scope.ENGINE_MATCH
                else->Scope.OTHER
            }
        }
        return levels.minByOrNull{it.ordinal}?:Scope.OTHER
    }
    fun identify(catalog:KnowledgeAssetCatalog,bytes:ByteArray,context:KnowledgeContext,guard:()->Unit={}):Report{
        require(bytes.size in 1..KnowledgeAssetCrypto.MAX)
        guard()
        val key="object."+KnowledgeAssetCrypto.hash(bytes)
        guard()
        val refs=catalog.references.associateBy{it.id}
        val objects=catalog.objects.associateBy{it.id}
        val matches=linkedMapOf<String,Match>()
        val same=mutableSetOf<String>();val other=mutableSetOf<String>()
        val scopes=mutableMapOf<String,Scope>()
        val grouped=mutableMapOf<String,MutableMap<String,KnowledgeAssetAnalysis.ComparisonCandidate>>()
        // A digest may have several independent catalogue bindings. Collect
        // all scoped family associations before shortlisting, so aliases
        // cannot present the same object as two different controllers.
        val familiesByObject=mutableMapOf<String,MutableSet<String>>()
        val order=compareByDescending<KnowledgeAssetAnalysis.ComparisonCandidate>{it.sameSize}
            .thenBy{it.kind}.thenBy{it.bindingId}.thenBy{it.referenceId}
        for(binding in catalog.bindings){
            guard()
            if(binding.format!="bin"||binding.kind !in setOf("firmware","calibration"))continue
            val obj=objects[binding.objectId]?:continue
            val exact=obj.id==key&&obj.size==bytes.size&&obj.sha256==key.removePrefix("object.")
            val bound=binding.references.map{refs[it]}
            // Exact digest observations can show all documentary associations.
            // A proposed comparison, however, must not inherit a conflicting
            // family or an unsupported association from the same binding.
            val candidateFamilies=bound.map{r->
                if(r==null||r.kind!=binding.kind||r.format!="bin"||r.sourceIds.isEmpty()||
                    scopes.getOrPut(r.id){scope(r,context)}!=Scope.ENGINE_MATCH)null
                else r.family.trim().uppercase(java.util.Locale.ROOT)
            }.distinct()
            val candidateFamily=candidateFamilies.singleOrNull()
            if(!exact && obj.id!=key){
                val families=familiesByObject.getOrPut(obj.id){mutableSetOf()}
                // Family identity is independent of scope or source completeness.
                // A contradictory GM ECM association must not disappear merely
                // because its vehicle metadata is incomplete.
                families.addAll(bound.filterNotNull().filter { r ->
                    eq(r.manufacturer,"GM") && eq(r.module,"ECM") &&
                        r.format=="bin" && r.kind==binding.kind
                }.map { it.family.trim().uppercase(java.util.Locale.ROOT) }
                    .filter { it.isNotEmpty() && it !in setOf("UNKNOWN","INCONNU") })
            }
            for(id in binding.references){
                val ref=refs[id]?:continue
                if(ref.kind!=binding.kind||ref.format!="bin")continue
                val level=scopes.getOrPut(id){scope(ref,context)}
                if(exact)matches[id]=Match(ref,level)
                else if(level==Scope.ENGINE_MATCH&&candidateFamily!=null&&obj.id!=key){
                    if(obj.size==bytes.size)same.add(obj.id)else other.add(obj.id)
                    val family=ref.family.trim().uppercase(java.util.Locale.ROOT)
                    val group=grouped.getOrPut(family){mutableMapOf()}
                    val lead=KnowledgeAssetAnalysis.ComparisonCandidate(binding.id,ref.id,ref.kind,obj.size==bytes.size,obj.size)
                    // Same content is one candidate per kind and controller family.
                    val groupKey=ref.kind+":"+obj.id
                    val prior=group[groupKey]
                    if(prior==null||order.compare(lead,prior)<0)group[groupKey]=lead
                }
            }
        }
        val ambiguousObjects=familiesByObject.filterValues{it.size>1}.keys
        for(items in grouped.values)items.keys.removeAll{it.substringAfter(':') in ambiguousObjects}
        same.removeAll(ambiguousObjects)
        other.removeAll(ambiguousObjects)
        grouped.entries.removeAll{it.value.isEmpty()}
        val embedded = if (eq(context.make,"Chevrolet") && eq(context.model,"Camaro") &&
            context.year == 2014 && bytes.size <= com.camarodiag.gen5.data.obd.CalibrationVinCandidateScanner.MAX_FILE_BYTES) {
            com.camarodiag.gen5.data.obd.CalibrationVinCandidateScanner.inspectCamaro2014Engine(bytes, guard)?.let {
                val knownEngine = context.engine.trim().uppercase(java.util.Locale.ROOT)
                    .takeIf { rpo -> rpo in setOf("LFX","L99","LS3","LSA","LS7") }
                EmbeddedEngineObservation(it.engineRpo, it.candidateRecordCount,
                    knownEngine?.let { rpo -> rpo != it.engineRpo })
            }
        } else null
        guard()
        return Report(bytes.size,matches.size,matches.values.sortedWith(
            compareBy<Match>{it.scope.ordinal}.thenBy{it.reference.id}).take(30),same.size,other.size,
            grouped.entries.sortedBy{it.key}.map{(family,items)->
                val leads=items.values.sortedWith(order)
                // Bound each explicit network operation and preserve both kinds.
                val chosen=listOf("firmware","calibration").flatMap{kind->
                    leads.filter{it.kind==kind&&it.referenceSize<=KnowledgeAssetDownload.MOBILE_MAX}.take(4)
                }
                val sameObjects=items.filterValues{it.sameSize}.keys.map{it.substringAfter(':')}.distinct().size
                val otherObjects=items.filterValues{!it.sameSize}.keys.map{it.substringAfter(':')}.distinct().size
                FamilyCandidates(family,leads.size,chosen,sameObjects,otherObjects)
            },ambiguousObjects.size,embedded)
    }
}
