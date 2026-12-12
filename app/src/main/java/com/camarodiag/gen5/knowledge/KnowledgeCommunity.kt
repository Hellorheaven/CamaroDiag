package com.camarodiag.gen5.knowledge

import org.json.JSONObject
import java.util.Locale

/** Published generalized metadata and optional independently reviewed definitions.
 * Missing definitions remain unresolved; none establish vehicle-specific repair. */
internal data class KnowledgeCommunityRecord(
    val id:String,val dtcs:Set<String>,val scopes:List<Map<String,String>>,
    val references:List<KnowledgeSource>,
    val finding:KnowledgeText?=null,val resolution:KnowledgeText?=null,
    val variantId:String?=null,val kind:String?=null,val alternativeOutcome:Boolean=false
) {
    val definitionsResolved get()=finding!=null&&resolution!=null
}

internal object KnowledgeCommunity {
    private val idPattern=Regex("[a-z0-9][a-z0-9.-]{0,159}")
    private val dtcPattern=Regex("[PBCU][0-3][0-9A-F]{3}")
    private val vinPattern=Regex("\\b[A-HJ-NPR-Z0-9]{17}\\b",RegexOption.IGNORE_CASE)
    private val kinds=setOf("diagnostic_observation","documentary_correction","usability_improvement",
        "repair_confirmed","technical_improvement")
    private val candidateKeys=listOf("schema","kind","variantId","dtcs","findingId","resolutionId",
        "referenceIds","evidenceStatus","executionAuthorized")
    private fun JSONObject.rows(key:String,max:Int):List<JSONObject>{
        if(!has(key))return emptyList()
        val a=getJSONArray(key);require(a.length()<=max)
        return (0 until a.length()).map { a.getJSONObject(it) }
    }
    private fun JSONObject.id(key:String):String=(get(key) as? String ?: error("Invalid identifier"))
        .also { require(idPattern.matches(it)&&!vinPattern.containsMatchIn(it)) }
    private fun JSONObject.codes(key:String,pattern:Regex,min:Int):List<String>{
        val a=getJSONArray(key);require(a.length() in min..8)
        return (0 until a.length()).map { (a.get(it) as? String ?: error("Invalid code"))
            .also { require(pattern.matches(it)&&!vinPattern.containsMatchIn(it)) } }.also { require(it==it.distinct().sorted()) }
    }
    private data class Definition(val id:String,val kind:String,val variant:String,val dtcs:List<String>,
        val refs:List<String>,val text:KnowledgeText)
    private val privateLabel=Regex("(?i)\\b[A-HJ-NPR-Z0-9]{17}\\b|@|https?://|(?:[0-9A-F]{2}[:-]){5}[0-9A-F]{2}|\\b(?:[0-9]{6,}|[0-9a-f]{24,})\\b|[\\p{C}\\p{Zl}\\p{Zp}]|\\b0x[0-9a-f]+\\b")
    private val operationLabel=Regex("(?i)\\b(flash|flasher|reprogrammer|reprogram|bypass|contourner|effacer|erase|write|ecrire|activer|activate|desactiver|deactivate|disable|neutraliser)\\b")
    private fun label(x:JSONObject,key:String):String {
        val s=x.get(key) as? String ?:error("Invalid definition text")
        require(s.length in 3..240&&s==s.trim()&&s==java.text.Normalizer.normalize(s,java.text.Normalizer.Form.NFC)&&
            !privateLabel.containsMatchIn(s)&&!operationLabel.containsMatchIn(java.text.Normalizer.normalize(s,java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}"),"")))
        return s
    }
    private fun definitions(root:JSONObject,sources:Map<String,KnowledgeSource>,variants:Set<String>):Map<String,Definition>{
        val rows=root.rows("community_definitions",20000).map { r->
            require(r.keys().asSequence().toSet()==setOf("id","schema","kind","variantId","dtcs","referenceIds","text","executionAuthorized"))
            require(r.get("schema")=="camarodiag-community-definition-v1"&&r.get("executionAuthorized")==false)
            val kind=r.get("kind") as? String ?:error("Invalid definition kind")
            require(kind in setOf("finding","resolution"))
            val variant=r.id("variantId");require(variant.matches(Regex("variant\\.[a-f0-9]{64}"))&&variant in variants)
            val dtcs=r.codes("dtcs",dtcPattern,1);val refs=r.codes("referenceIds",idPattern,1)
            require(refs.all { it in sources })
            val text=r.getJSONObject("text");require(text.keys().asSequence().toSet()==setOf("fr","en"))
            val localized=KnowledgeText(label(text,"fr"),label(text,"en"))
            val id=r.id("id");val body=JSONObject(r.toString()).also{it.remove("id")}
            require(id==kind+"."+KnowledgeAssetCrypto.hash(KnowledgeAssetParser.canonical(body).toByteArray(Charsets.UTF_8)))
            Definition(id,kind,variant,dtcs,refs,localized)
        }
        require(rows.map{it.id}.distinct().size==rows.size)
        return rows.associateBy{it.id}
    }
    fun parse(root:JSONObject,sources:Map<String,KnowledgeSource>,entries:List<KnowledgeEntry>):List<KnowledgeCommunityRecord>{
        val records=root.rows("community_entries",10000)
        if(records.isEmpty()){require(root.rows("community_definitions",20000).isEmpty());return emptyList()}
        val wantedVariants=records.map { it.id("variantId") }.toSet()
        val scopes=mutableMapOf<String,MutableList<Map<String,String>>>()
        val byEntry=entries.associateBy { it.id }
        for(raw in root.rows("entries",10000)){
            val entry=byEntry.getValue(raw.getString("id"))
            val standard=raw.optJSONObject("diagnostic_v2") ?: continue
            val app=standard.getJSONObject("applicability")
            val variants=app.rows("variants",128)
            require(variants.size==entry.variants.size)
            val diagnostic=standard.optJSONObject("diagnostic")
            val module=diagnostic?.optString("module_descriptor","").orEmpty()
            for((i,variant) in variants.withIndex()){
                if(variant.optString("scope_status")!="documented_scope"||variant.isNull("make")||variant.isNull("model"))continue
                val year=variant.getJSONObject("model_year")
                if(year.isNull("from")||year.isNull("to"))continue
                val key="variant."+KnowledgeAssetCrypto.hash(KnowledgeAssetParser.canonical(variant).toByteArray(Charsets.UTF_8))
                if(key !in wantedVariants)continue
                val scope=entry.variants[i].toMutableMap()
                if(module.isNotBlank()&&module!="null") {
                    if(scope["module"]!=null&&scope["module"]!=module) scope["unverified_scope"]="true"
                    scope["module"]=module
                }
                if(app.optBoolean("requires_individual_verification",true)||
                    diagnostic?.let { !it.isNull("protocol_status") || (it.optJSONArray("symptom_bytes")?.length() ?: 0)>0 }==true)
                    scope["unverified_scope"]="true"
                scopes.getOrPut(key){mutableListOf()}.add(scope)
            }
        }
        val definitions=definitions(root,sources,scopes.keys)
        val used=mutableSetOf<String>()
        val parsed=records.map { row->
            require(row.keys().asSequence().toSet()==(candidateKeys+"id").toSet())
            val kind=row.get("kind") as? String ?: error("Invalid community kind")
            require(row.get("schema")=="camarodiag-shared-technical-v1"&&row.get("executionAuthorized")==false&&
                row.get("evidenceStatus")=="community_observation"&&kind in kinds)
            val variant=row.id("variantId");val findingId=row.id("findingId");val resolutionId=row.id("resolutionId")
            val codes=row.codes("dtcs",dtcPattern,0)
            val refIds=row.codes("referenceIds",idPattern,1)
            val refs=refIds.map { sources.getValue(it) }
            val finding=definitions[findingId];val resolution=definitions[resolutionId]
            require((finding==null)==(resolution==null))
            if(finding==null)require(!findingId.matches(Regex("finding\\.[a-f0-9]{64}"))&&
                !resolutionId.matches(Regex("resolution\\.[a-f0-9]{64}")))
            if(finding!=null&&resolution!=null){
                require(finding.kind=="finding"&&resolution.kind=="resolution"&&listOf(finding,resolution).all { d->
                    d.variant==variant&&d.dtcs==codes&&d.refs==refIds })
                used.add(finding.id);used.add(resolution.id)
            }
            // Publisher hashes JSON.stringify(candidate) in this exact field order.
            val serialized=candidateKeys.joinToString(",","{","}") { key ->
                KnowledgeAssetParser.canonical(key)+":"+KnowledgeAssetParser.canonical(row.get(key))
            }
            val id=row.id("id")
            require(id=="community."+KnowledgeAssetCrypto.hash(serialized.toByteArray(Charsets.UTF_8)))
            KnowledgeCommunityRecord(id,codes.toSet(),scopes[variant].orEmpty().toList(),refs,finding?.text,resolution?.text,variant,kind)
        }
        require(parsed.map { it.id }.distinct().size==parsed.size&&used.size==definitions.size)
        return parsed
    }
    /** Only full code combinations and all exact linked scopes may be shown.
     * No analogies, model inference, executable instructions or claimed repair. */
    fun leads(corpus:KnowledgeCorpus,context:KnowledgeContext,codes:Set<String>,onCandidates:((List<KnowledgeCommunityRecord>)->Unit)?=null):List<KnowledgeCommunityRecord>{
        val observed=codes.map{it.uppercase(Locale.ROOT)}.toSet()
        require(observed.size<=32&&observed.all{dtcPattern.matches(it)})
        if(observed.isEmpty())return emptyList()
        val matched=corpus.community.filter { row ->
            row.dtcs.isNotEmpty()&&observed.containsAll(row.dtcs)&&row.scopes.isNotEmpty()&&
                row.scopes.all { KnowledgeIndex.scopeApplicability(it,context)==KnowledgeApplicability.MATCH }
        }
        // Multiple reviewed outcomes for the same finding and exact variant
        // are alternatives, not a vote, confirmed cause or proven contradiction.
        data class FindingKey(val variant:String,val kind:String,val dtcs:Set<String>,val finding:KnowledgeText)
        fun key(row:KnowledgeCommunityRecord):FindingKey?{
            if(!row.definitionsResolved)return null
            return FindingKey(row.variantId?:return null,row.kind?:return null,row.dtcs,row.finding?:return null)
        }
        val alternatives=matched.mapNotNull{row->key(row)?.let{it to row.resolution!!}}
            .groupBy({it.first},{it.second}).filterValues{it.toSet().size>1}.keys
        onCandidates?.invoke(matched)
        return matched.sortedBy{it.id}.take(30).map{row->
            if(key(row) in alternatives)row.copy(alternativeOutcome=true)else row
        }
    }
}
