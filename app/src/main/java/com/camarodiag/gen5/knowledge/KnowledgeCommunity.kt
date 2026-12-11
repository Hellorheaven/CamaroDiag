package com.camarodiag.gen5.knowledge

import org.json.JSONObject
import java.util.Locale

/** Published generalized metadata only. Finding and resolution codes remain
 * uninterpreted until an independently reviewed catalogue is installed. */
internal data class KnowledgeCommunityRecord(
    val id:String,val dtcs:Set<String>,val scopes:List<Map<String,String>>,
    val references:List<KnowledgeSource>
)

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
    fun parse(root:JSONObject,sources:Map<String,KnowledgeSource>,entries:List<KnowledgeEntry>):List<KnowledgeCommunityRecord>{
        val records=root.rows("community_entries",10000)
        if(records.isEmpty())return emptyList()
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
        val parsed=records.map { row->
            require(row.keys().asSequence().toSet()==(candidateKeys+"id").toSet())
            val kind=row.get("kind") as? String ?: error("Invalid community kind")
            require(row.get("schema")=="camarodiag-shared-technical-v1"&&row.get("executionAuthorized")==false&&
                row.get("evidenceStatus")=="community_observation"&&kind in kinds)
            val variant=row.id("variantId");row.id("findingId");row.id("resolutionId")
            val codes=row.codes("dtcs",dtcPattern,0)
            val refs=row.codes("referenceIds",idPattern,1).map { sources.getValue(it) }
            // Publisher hashes JSON.stringify(candidate) in this exact field order.
            val serialized=candidateKeys.joinToString(",","{","}") { key ->
                KnowledgeAssetParser.canonical(key)+":"+KnowledgeAssetParser.canonical(row.get(key))
            }
            val id=row.id("id")
            require(id=="community."+KnowledgeAssetCrypto.hash(serialized.toByteArray(Charsets.UTF_8)))
            KnowledgeCommunityRecord(id,codes.toSet(),scopes[variant].orEmpty().toList(),refs)
        }
        require(parsed.map { it.id }.distinct().size==parsed.size)
        return parsed
    }
    /** Only full code combinations and all exact linked scopes may be shown.
     * No analogies, model inference, instructions or claimed repair. */
    fun leads(corpus:KnowledgeCorpus,context:KnowledgeContext,codes:Set<String>):List<KnowledgeCommunityRecord>{
        val observed=codes.map{it.uppercase(Locale.ROOT)}.toSet()
        require(observed.size<=32&&observed.all{dtcPattern.matches(it)})
        if(observed.isEmpty())return emptyList()
        return corpus.community.filter { row ->
            row.dtcs.isNotEmpty()&&observed.containsAll(row.dtcs)&&row.scopes.isNotEmpty()&&
                row.scopes.all { KnowledgeIndex.scopeApplicability(it,context)==KnowledgeApplicability.MATCH }
        }.sortedBy{it.id}.take(30)
    }
}
