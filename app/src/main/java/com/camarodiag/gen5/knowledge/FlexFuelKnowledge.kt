package com.camarodiag.gen5.knowledge

/** Exact documentary topic selection for the FlexFuel workspace. No
 * inferred activation status, vehicle writes, raw measurements or VIN. */
internal object FlexFuelKnowledge {
    /** Count catalogue evidence by separate candidate controller family.
     * A vehicle/engine match is not a fuel, hardware, software or binary match. */
    data class FamilyCoverage(val family:String,val exactEngineReferences:Int,val unconfirmedEngineReferences:Int,
        val firmwareReferences:Int,val calibrationReferences:Int,val uniqueBinaryObjects:Int,
        val reviewedLayouts:Int,val reviewedTablePairs:Int){
        val compatibilityConfirmed get()=false
    }
    fun familyCoverage(catalog:KnowledgeAssetCatalog,context:KnowledgeContext):List<FamilyCoverage>{
        val year=context.year
        if(year==null||context.make.isBlank()||context.model.isBlank()||context.engine.isBlank())return emptyList()
        fun eq(a:String,b:String)=a.trim().equals(b.trim(),ignoreCase=true)
        fun variantEngine(v:AssetVariant):Int{
            if(!eq(v.make,context.make)||!eq(v.model,context.model)||year !in v.from..v.to)return 0
            val engines=v.engineCodes.ifEmpty{listOfNotNull(v.engine)}
                .filterNot{it.trim().lowercase(java.util.Locale.ROOT) in setOf("","all","all engines","all documented","unknown","inconnu")}
            return when{
                engines.isEmpty()->1
                engines.any{eq(it,context.engine)}->if(v.scopeRestricted)1 else 2
                else->0
            }
        }
        val objects=catalog.objects.map{it.id}.toSet()
        val families=listOf("E39","E39A")
        val scoped=families.associateWith{family->
            catalog.references.filter{r->eq(r.family,family)&&
                eq(r.manufacturer,"GM")&&eq(r.module,"ECM")&&r.kind in setOf("firmware","calibration")}.mapNotNull{r->
                val level=r.variants.maxOfOrNull(::variantEngine)?:0
                if(level==0)null else r to if(r.sourceIds.isEmpty())1 else level
            }.distinctBy{it.first.id}
        }
        val exactByFamily=scoped.mapValues{(_,rows)->rows.filter{it.second==2}.associate{it.first.id to it.first}}
        val exactById=exactByFamily.values.flatMap{it.values}.associateBy{it.id}
        val binaryLinks=catalog.bindings.filter{it.format=="bin"&&it.objectId in objects&&
            it.kind in setOf("firmware","calibration")}
        // Match archive identification: one binary cannot qualify as an
        // indexed object of both families through separate aliases.
        val familiesByObject=mutableMapOf<String,MutableSet<String>>()
        for(link in binaryLinks){
            for(id in link.references){
                val row=exactById[id]?:continue
                if(row.kind==link.kind&&row.format=="bin")
                    familiesByObject.getOrPut(link.objectId){mutableSetOf()}
                        .add(row.family.trim().uppercase(java.util.Locale.ROOT))
            }
        }
        val ambiguous=familiesByObject.filterValues{it.size>1}.keys
        return families.map{family->
            val candidates=scoped.getValue(family)
            val exact=exactByFamily.getValue(family)
            // All references associated with a binary binding must be scoped
            // consistently. A single matching reference cannot qualify a mixed binding.
            val links=binaryLinks.filter{it.objectId !in ambiguous&&
                it.references.isNotEmpty()&&it.references.all{ref->
                    exact[ref]?.let{r->r.kind==it.kind&&r.format=="bin"}==true
                }}
            val bindingIds=links.map{it.id}.toSet()
            FamilyCoverage(family,exact.size,candidates.size-exact.size,
                candidates.count{it.first.kind=="firmware"},candidates.count{it.first.kind=="calibration"},
                links.map{it.objectId}.distinct().size,
                catalog.layouts.count{it.bindingId in bindingIds},
                catalog.tablePairs.count{it.referenceBindingId in bindingIds&&it.candidateBindingId in bindingIds})
        }
    }

    /** Cross-model references are documentary leads only: matching hardware/OS
     * does not establish matching memory layout, torque maps or activation. */
    data class DonorLead(val reference:AssetReference,val variant:AssetVariant,
        val targetReferenceIds:List<String>,val binaryIndexed:Boolean){
        val compatibilityConfirmed get()=false
        val activationConfirmed get()=false
    }
    data class DonorReport(val targetReferenceCount:Int,val leads:List<DonorLead>,val totalLeads:Int)
    private data class DonorKey(val family:String,val module:String,val hardware:String,val os:Long)
    fun donorLeads(catalog:KnowledgeAssetCatalog,context:KnowledgeContext,observedOsId:Long?=null):DonorReport {
        fun norm(value:String?)=value.orEmpty().trim().lowercase(java.util.Locale.ROOT)
        fun key(r:AssetReference):DonorKey? {
            val family=norm(r.family);val hw=norm(r.hardware)
            if(norm(r.manufacturer)!="gm"||family !in setOf("e39","e39a")||
                norm(r.module)!="ecm"||r.kind!="calibration"||r.format!="bin"||r.sourceIds.isEmpty()||
                hw in setOf("","unknown","n/a","inconnu","none","all","generic"))return null
            val parsedOs=KnowledgeIdentityLookup.numericOs(r.os)?:return null
            return DonorKey(family,"ecm",hw,parsedOs)
        }
        if(context.year==null||norm(context.make).isBlank()||norm(context.model).isBlank()||
            norm(context.engine)!="lfx")return DonorReport(0,emptyList(),0)
        val gasoline=setOf("gasoline","petrol","essence")
        val flex=setOf("flexfuel","flex fuel","flex-fuel","e85","ethanol-flexfuel")
        val targets=catalog.references.mapNotNull{r->
            val k=key(r)?:return@mapNotNull null
            // Restrict the target search, not the independent conflict
            // inventory. Another OS associated with the same digest remains
            // contradictory even when the selected physical OS is known.
            if(observedOsId!=null&&k.os!=observedOsId)return@mapNotNull null
            if(r.variants.none{v->v.fuels.isNotEmpty()&&v.fuels.all{norm(it) in gasoline}&&
                v.fuels.any{f->KnowledgeAssetAnalysis.variantScope(v,context,f)==KnowledgeAssetAnalysis.Scope.MATCH}})null
            else k to r.id
        }.distinct()
        val targetsByKey=targets.groupBy({it.first},{it.second})
        val objects=catalog.objects.associateBy{it.id}
        val refs=catalog.references.associateBy{it.id}
        val binaryLinks=catalog.bindings.filter{b->
            val obj=objects[b.objectId]
            b.kind=="calibration"&&b.format=="bin"&&obj!=null&&obj.size>0
        }
        val keysByObject=mutableMapOf<String,MutableSet<DonorKey>>()
        for(link in binaryLinks)for(id in link.references){
            val association=refs[id]?.let(::key)?:continue
            keysByObject.getOrPut(link.objectId){mutableSetOf()}.add(association)
        }
        val indexed=binaryLinks.filter{b->
            val keys=b.references.map{refs[it]?.let(::key)}.distinct()
            keys.size==1&&keys.single()!=null&&keysByObject[b.objectId]?.size==1
        }.flatMap{it.references}.toSet()
        val leads=catalog.references.flatMap{r->
            val targetIds=targetsByKey[key(r)].orEmpty().filter{it!=r.id}.distinct().sorted()
            if(targetIds.isEmpty())emptyList() else r.variants.mapNotNull{v->
                val engine=v.engineCodes.ifEmpty{listOfNotNull(v.engine)}.map(::norm)
                val explicitFuel=v.fuels.any{norm(it) in flex}
                if(v.scopeRestricted||norm(v.make).isBlank()||norm(v.model).isBlank()||
                    v.from>v.to||"lfx" !in engine||!explicitFuel)null
                else DonorLead(r,v,targetIds.take(12),r.id in indexed)
            }
        }.distinctBy{it.reference.id to it.variant}
            .sortedWith(compareByDescending<DonorLead>{it.binaryIndexed}.thenBy{it.reference.id}
                .thenBy{it.variant.make}.thenBy{it.variant.model}.thenBy{it.variant.from})
        return DonorReport(targets.map{it.second}.distinct().size,leads.take(12),leads.size)
    }

    data class ReviewCoverage(val family:String,val fuel:String,val eligibleObjects:Int,
        val reviewedObjects:Int,val proposedPairs:Int,val proposedNewPairs:Int,val proposedExtensions:Int,
        val ambiguousPairs:Int,val searchLimited:Boolean){
        val compatibilityConfirmed get()=false
        val publicationAuthorized get()=false
    }
    data class ReviewCoverageReport(val rows:List<ReviewCoverage>,val scopeCount:Int){
        val scopeListLimited get()=scopeCount>rows.size
    }
    /** Catalogue-only coverage; no claim about the fuel actually used.
     * Bounded pair selection counts are kept separate from indexed objects. */
    fun reviewCoverage(catalog:KnowledgeAssetCatalog,context:KnowledgeContext):ReviewCoverageReport{
        val reviewed=KnowledgeTableCorroboration.selections(catalog,context)
            .associateBy{it.family to it.fuel}
        val scopes=KnowledgeTableReviewTargets.flexFuelScopes(catalog,context)
        val rows=scopes.take(16).map{scope->
            val selection=KnowledgeTableReviewTargets.select(catalog,
                context.copy(other=context.other+("fuel" to scope.fuel)),scope.family)
            ReviewCoverage(scope.family,scope.fuel,selection.eligibleObjectCount,
                reviewed[scope.family to scope.fuel]?.uniqueObjects?:0,
                selection.targets.size,selection.targets.count{it.existingTableCount==0},
                selection.targets.count{it.existingTableCount>0},selection.ambiguousPairCount,selection.truncated)
        }
        return ReviewCoverageReport(rows,scopes.size)
    }
    fun coverageQuestion(normalized:String):Boolean{
        val fuel=Regex("""\b(flex ?fuel|e85|ethanol|e39a?)\b""").containsMatchIn(normalized)
        val coverage=Regex("""\b(couverture|coverage|connaissances manquantes|missing knowledge|tables? documentees?|documented tables?)\b""").containsMatchIn(normalized)
        return fuel&&coverage
    }
    data class PidCoverage(val pid:Int,val scopedReferences:Int,val unconfirmedReferences:Int){
        val total:Int get()=scopedReferences+unconfirmedReferences
    }
    /** Local catalogue coverage only. No raw reading, VIN, timestamps, account or model input. */
    fun observedPidCoverage(corpus:KnowledgeCorpus,context:KnowledgeContext,reportedPids:Set<Int>):List<PidCoverage>{
        require(reportedPids.size<=10)
        val byTopic=reportedPids.associateBy{pid->"pid:01:"+pid.toString(16).padStart(2,'0')}
        require(byTopic.keys.all{it in topics})
        val counts=mutableMapOf<Int,Pair<Int,Int>>()
        corpus.entries.forEach{entry->
            val pid=byTopic[entry.topic.lowercase(java.util.Locale.ROOT)]?:return@forEach
            if(entry.requiredDtcs.isNotEmpty())return@forEach
            val previous=counts[pid]?: (0 to 0)
            when(KnowledgeIndex.applicability(entry,context)){
                KnowledgeApplicability.MATCH->counts[pid]=(previous.first+1) to previous.second
                KnowledgeApplicability.UNKNOWN->counts[pid]=previous.first to (previous.second+1)
                else->Unit
            }
        }
        return reportedPids.sorted().map{pid->
            val (matched,unknown)=counts[pid]?: (0 to 0)
            PidCoverage(pid,matched,unknown)
        }
    }

    private val topics = setOf("flexfuel","pid:01:06","pid:01:07","pid:01:08",
        "pid:01:09","pid:01:51","pid:01:52","pid:01:03","pid:01:04","pid:01:05","pid:01:0c")
    /** Bilingual documentary routing, never a physical PID observation. Input is normalized by KnowledgeChat. */
    fun questionTopics(normalized:String):Set<String> {
        val selected=linkedSetOf<String>()
        fun match(pattern:String)=Regex(pattern).containsMatchIn(normalized)
        if(match("""\b(flex ?fuel|e85|ethanol|bioethanol)\b"""))selected+=setOf("flexfuel","pid:01:51","pid:01:52")
        if(match("""\b(fuel type|type de carburant|carburant reconnu|carburant declare|bi ?carburant|bi ?fuel)\b"""))
            selected+=setOf("flexfuel","pid:01:51")
        if(match("""\b(stft|ltft|fuel trims?|corrections? (d injection|de carburant|carburant))\b"""))
            selected+=setOf("pid:01:06","pid:01:07","pid:01:08","pid:01:09")
        Regex("""\bpid\s+(?:01[\s:_-]*|0x)?(03|04|05|06|07|08|09|0c|51|52)\b""").findAll(normalized)
            .forEach{selected+="pid:01:"+it.groupValues[1]}
        if(selected.isNotEmpty()){
            if(match("""\b(rpm|regime moteur|engine speed)\b"""))selected+="pid:01:0c"
            if(match("""\b(coolant|liquide de refroidissement)\b"""))selected+="pid:01:05"
            if(match("""\b(engine load|charge moteur)\b"""))selected+="pid:01:04"
            if(match("""\b(closed loop|open loop|boucle ouverte|boucle fermee)\b"""))selected+="pid:01:03"
        }
        return selected
    }
    data class Result(val hits:List<KnowledgeHit>, val total:Int, val unknownCount:Int)
    fun find(corpus:KnowledgeCorpus,context:KnowledgeContext,limit:Int=12,selectedTopics:Set<String> = topics):Result {
        require(limit in 1..30 && selectedTopics.all{it in topics})
        val hits=corpus.entries.mapNotNull { entry ->
            if(entry.topic.lowercase(java.util.Locale.ROOT) !in selectedTopics || entry.requiredDtcs.isNotEmpty())
                return@mapNotNull null
            val scope=KnowledgeIndex.applicability(entry,context)
            if(scope !in setOf(KnowledgeApplicability.MATCH,KnowledgeApplicability.UNKNOWN))
                return@mapNotNull null
            KnowledgeHit(entry,scope,if(scope==KnowledgeApplicability.MATCH) 2 else 1)
        }.sortedWith(compareByDescending<KnowledgeHit>{it.score}
            .thenByDescending{it.entry.traceability().sourcesWithReviewDeclared}
            .thenBy{it.entry.id})
        return Result(hits.take(limit),hits.size,hits.count{it.applicability==KnowledgeApplicability.UNKNOWN})
    }
}
