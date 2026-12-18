package com.camarodiag.gen5.knowledge

import java.text.Normalizer

/** Trusted in-process aggregation; only detached geometry-agreement counts leave it. */
internal object KnowledgeTableCorroboration {
    const val MAX_REFERENCES=4
    private const val MAX_ROWS=64
    private val privatePattern=Regex("(?i)[\\p{C}\\p{Zl}\\p{Zp}]|@|https?://|\\b[A-HJ-NPR-Z0-9]{17}\\b|\\b[0-9]{6,}\\b")
    private fun validLabel(s:String)=s.length in 1..100&&s.trim()==s&&Normalizer.normalize(s,Normalizer.Form.NFC)==s&&!privatePattern.containsMatchIn(s)
    private fun validName(n:KnowledgeText)=validLabel(n.fr)&&validLabel(n.en)
    data class Scope(val manufacturer:String,val family:String,val module:String,val hardware:String,val os:String,val variants:List<String>)
    data class Observation(val tableId:String,val name:KnowledgeText,val rows:Int,val columns:Int,
        val kind:KnowledgeTableIdentity.MatchKind,val fields:List<KnowledgeTableIdentity.Field>)
    data class Reference(val objectId:String,val scope:Scope?,val observations:List<Observation> = emptyList(),
        val truncated:Boolean=false)
    enum class Status { SINGLE_REFERENCE, CONCORDANT, MULTIPLE_LOCATIONS }
    enum class SupportLevel { ISOLATED, CONCORDANT_GEOMETRY, COMPLEMENTARY_PARTIAL, REPEATED_FULL, COMPETING }
    data class Row(val name:KnowledgeText,val rows:Int,val columns:Int,val status:Status,val locationCount:Int,
        val referenceCount:Int,val bestLocationReferenceCount:Int,val exactCorroborated:Boolean,val complementaryPartial:Boolean=false){
        val supportLevel get()=when{
            status==Status.MULTIPLE_LOCATIONS->SupportLevel.COMPETING
            status==Status.SINGLE_REFERENCE->SupportLevel.ISOLATED
            exactCorroborated->SupportLevel.REPEATED_FULL
            complementaryPartial->SupportLevel.COMPLEMENTARY_PARTIAL
            else->SupportLevel.CONCORDANT_GEOMETRY
        }
    }
    data class Report(val analyzedReferenceCount:Int,val partialReferenceCount:Int,val unavailableReferenceCount:Int,val rows:List<Row>){
        val independentSourcesVerified get()=false
        val tableDefinitionsVerified get()=false
        val compatibilityConfirmed get()=false
        val executionAuthorized get()=false
        val publicationAuthorized get()=false
        val supportCounts get()=SupportLevel.entries.associateWith{level->rows.count{it.supportLevel==level}}
    }
    data class Result(val localSize:Int,val candidateCount:Int,val shortlistCount:Int,val eligibleShortlistCount:Int,
        val attemptedCount:Int,val summary:Report)
    fun validate(result:Result):Result{
        val s=result.summary
        require(result.localSize in 1..KnowledgeAssetDownload.MOBILE_MAX&&result.candidateCount>=0&&
            result.shortlistCount in 0..minOf(12,result.candidateCount)&&result.eligibleShortlistCount in 0..result.shortlistCount&&
            result.attemptedCount in 0..minOf(MAX_REFERENCES,result.eligibleShortlistCount))
        require(s.analyzedReferenceCount in 0..result.attemptedCount&&
            s.unavailableReferenceCount==result.attemptedCount-s.analyzedReferenceCount&&
            s.partialReferenceCount in 0..s.analyzedReferenceCount&&s.rows.size<=MAX_ROWS*s.analyzedReferenceCount)
        for(row in s.rows){
            require(validName(row.name)&&
                row.rows in 1..256&&row.columns in 1..256&&row.rows*row.columns<=4096)
            require(row.referenceCount in 1..s.analyzedReferenceCount&&row.locationCount in 1..MAX_ROWS*row.referenceCount&&
                row.bestLocationReferenceCount in 1..row.referenceCount&&
                row.locationCount*row.bestLocationReferenceCount>=row.referenceCount&&
                (row.locationCount!=1||row.bestLocationReferenceCount==row.referenceCount)&&
                (!(row.exactCorroborated||row.complementaryPartial)||row.bestLocationReferenceCount>=2))
            val expected=when{
                row.locationCount>1->Status.MULTIPLE_LOCATIONS
                row.bestLocationReferenceCount>1->Status.CONCORDANT
                else->Status.SINGLE_REFERENCE
            }
            require(row.status==expected)
        }
        return result.copy(summary=s.copy(rows=s.rows.toList()))
    }
    private data class Key(val scope:Scope,val tableId:String,val name:KnowledgeText,val rows:Int,val columns:Int)
    private class Group {
        val locations=linkedMapOf<List<KnowledgeTableIdentity.Field>,MutableMap<String,MutableSet<KnowledgeTableIdentity.MatchKind>>>()
        val references=linkedSetOf<String>()
    }
    fun scopeFor(ref:AssetReference?):Scope?{
        if(ref==null||ref.hardware.isNullOrBlank()||ref.os.isNullOrBlank()||ref.variantIds.isEmpty())return null
        val unknown=setOf("UNKNOWN","N/A","NONE","INCONNU","ALL","GENERIC","UNSPECIFIED","?")
        if(listOf(ref.manufacturer,ref.family,ref.module,ref.hardware,ref.os).any{
            it.isBlank()||it.trim().uppercase(java.util.Locale.ROOT) in unknown
        }||ref.variantIds.any{it.isBlank()}||ref.variantIds.distinct().size!=ref.variantIds.size)return null
        return Scope(ref.manufacturer,ref.family,ref.module,ref.hardware,ref.os,ref.variantIds.sorted())
    }
    /** Explicit selection of one family and a documented fuel scope.
     * Never infer fuel from a filename, an archive role or the connected car. */
    data class Selection(val family:String,val fuel:String,val uniqueObjects:Int)
    private fun matchesFamily(ref:AssetReference,family:String?)=
        family==null||ref.family.equals(family,ignoreCase=true)
    private fun eligibleBinding(binding:AssetBinding,ref:AssetReference,refs:Map<String,AssetReference>,
        reviewed:Set<String>,family:String?,size:Int):Boolean{
        val scope=scopeFor(ref)
        return binding.kind=="calibration"&&binding.format=="bin"&&ref.kind=="calibration"&&ref.format=="bin"&&
            ref.manufacturer.equals("GM",ignoreCase=true)&&ref.module.equals("ECM",ignoreCase=true)&&
            ref.family.uppercase(java.util.Locale.ROOT) in setOf("E39","E39A")&&
            binding.id in reviewed&&scope!=null&&matchesFamily(ref,family)&&
            size in 1..KnowledgeAssetDownload.MOBILE_MAX&&binding.references.isNotEmpty()&&
            binding.references.all{id->refs[id]?.let{alias->
                alias.kind==binding.kind&&alias.format==binding.format&&scopeFor(alias)==scope
            }==true}
    }
    fun selections(catalog:KnowledgeAssetCatalog,context:KnowledgeContext):List<Selection>{
        val refs=catalog.references.associateBy{it.id}
        val objects=catalog.objects.associateBy{it.id}
        val reviewed=catalog.tablePairs.flatMap{listOf(it.referenceBindingId,it.candidateBindingId)}.toSet()
        val groups=linkedMapOf<Pair<String,String>,MutableSet<String>>()
        for(binding in catalog.bindings){
            val obj=objects[binding.objectId]?:continue
            for(id in binding.references){
                val ref=refs[id]?:continue
                val family=ref.family.uppercase(java.util.Locale.ROOT)
                if(family !in setOf("E39","E39A")||!eligibleBinding(binding,ref,refs,reviewed,family,obj.size))continue
                for(variant in ref.variants)for(fuel in variant.fuels){
                    if(fuel.isBlank()||KnowledgeAssetAnalysis.variantScope(variant,context,fuel)!=KnowledgeAssetAnalysis.Scope.MATCH)continue
                    groups.getOrPut(family to fuel.trim().lowercase(java.util.Locale.ROOT)){mutableSetOf()}.add(obj.id)
                }
            }
        }
        return groups.map{(key,ids)->Selection(key.first,key.second,ids.size)}
            .sortedWith(compareBy<Selection>{it.family}.thenBy{it.fuel})
    }
    fun identifyEligible(catalog:KnowledgeAssetCatalog,bytes:ByteArray,context:KnowledgeContext,fuel:String,guard:()->Unit):KnowledgeAssetAnalysis.Identification=
        identifyEligibleForFamily(catalog,bytes,context,fuel,null,guard)
    fun identifyEligibleForFamily(catalog:KnowledgeAssetCatalog,bytes:ByteArray,context:KnowledgeContext,
        fuel:String,family:String?,guard:()->Unit):KnowledgeAssetAnalysis.Identification{
        require(family==null||family in setOf("E39","E39A"))
        val refs=catalog.references.associateBy{it.id}
        val reviewed=catalog.tablePairs.flatMap{listOf(it.referenceBindingId,it.candidateBindingId)}.toSet()
        return KnowledgeAssetAnalysis.identifyFiltered(catalog,bytes,context,fuel,guard,{lead,binding,ref,obj->
            lead.kind=="calibration"&&eligibleBinding(binding,ref,refs,reviewed,family,obj.size)
        },{lead->
            val scope=requireNotNull(scopeFor(refs[lead.referenceId]))
            // Length-prefixed strings avoid delimiter collisions.
            (listOf(scope.manufacturer,scope.family,scope.module,scope.hardware,scope.os)+scope.variants)
                .joinToString(""){it.length.toString()+":"+it}
        })
    }
    fun summarize(references:List<Reference>):Report{
        require(references.size<=MAX_REFERENCES&&references.map{it.objectId}.distinct().size==references.size)
        val groups=linkedMapOf<Key,Group>()
        var analyzed=0;var partial=0;var unavailable=0
        for(ref in references){
            val scope=ref.scope
            if(scope==null){require(ref.observations.isEmpty()&&!ref.truncated);unavailable++;continue}
            require(ref.observations.size<=MAX_ROWS)
            analyzed++;if(ref.truncated)partial++
            for(o in ref.observations){
                require(o.tableId.isNotBlank()&&validName(o.name)&&o.rows in 1..256&&o.columns in 1..256&&o.rows*o.columns<=4096)
                require(o.fields.size in 1..3&&o.fields.first().role=="values"&&o.fields.map{it.role}.distinct().size==o.fields.size)
                require(o.fields.all{it.role in setOf("values","x","y")&&it.offset>=0&&it.length>0&&it.offset.toLong()+it.length<=KnowledgeAssetDownload.MOBILE_MAX})
                val group=groups.getOrPut(Key(scope,o.tableId,o.name,o.rows,o.columns)){Group()}
                // Geometry is keyed by field role, not the order in which
                // a matcher supplied its two axes.
                val location=group.locations.getOrPut(o.fields.sortedBy{it.role}){linkedMapOf()}
                location.getOrPut(ref.objectId){linkedSetOf()}.add(o.kind)
                group.references.add(ref.objectId)
            }
        }
        val rows=groups.map{(key,group)->
            val locations=group.locations.values
            val best=locations.maxOf{it.size}
            val exact=locations.any{location->location.values.count{KnowledgeTableIdentity.MatchKind.EXACT in it}>=2}
            val complementary=locations.any{location->
                val axes=location.filterValues{KnowledgeTableIdentity.MatchKind.AXES in it}.keys
                val values=location.filterValues{KnowledgeTableIdentity.MatchKind.VALUES in it}.keys
                axes.any{a->values.any{b->a!=b}}
            }
            val status=when{
                locations.size>1->Status.MULTIPLE_LOCATIONS
                best>=2->Status.CONCORDANT
                else->Status.SINGLE_REFERENCE
            }
            Row(key.name,key.rows,key.columns,status,locations.size,group.references.size,best,exact,complementary)
        }.sortedWith(compareByDescending<Row>{it.bestLocationReferenceCount}.thenBy{it.name.en}.thenBy{it.rows}.thenBy{it.columns})
        return Report(analyzed,partial,unavailable,rows)
    }
}
