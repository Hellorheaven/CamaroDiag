package com.camarodiag.gen5.knowledge

import java.text.Normalizer
import java.util.Locale

/** Documentary inventory of reviewed table definitions, not an activation detector.
 * Only explicitly named tables in scoped calibration pairs are counted.
 * A scalar called an enable switch does not establish its actual semantics,
 * encoding, installed value or permission to write. */
internal object FlexFuelTableEvidence {
    enum class Category { ACTIVATION_SCALAR, SENSOR_PARAMETER, ETHANOL_TABLE, GASOLINE_TABLE, AMBIGUOUS_FUEL_TABLE }
    data class Row(val family:String,val hardware:String,val osId:Long,val category:Category,
        val definitionCount:Int,val pairCount:Int)
    data class Definition(val family:String,val hardware:String,val osId:Long,
        val category:Category,val name:KnowledgeText,val tableId:String,val pairId:String,
        val rows:Int,val columns:Int,val sourceIds:List<String>)
    const val MAX_VISIBLE_DEFINITIONS=64
    data class Report(val rows:List<Row>,val observedOsId:Long?,val sourceIds:List<String>,
        val definitions:List<Definition> = emptyList(),val definitionTotal:Int=rows.sumOf{it.definitionCount}){
        val activationVerified get()=false
        val gasolineUnchangedVerified get()=false
        val executionAuthorized get()=false
    }

    // Definition IDs sometimes use camelCase/PascalCase instead of words.
    // Split boundaries before lowercasing so FlexFuelEnable and
    // FlexFuelDiagnosticEnable are classified by the same rules as labels.
    private fun norm(s:String)=Normalizer.normalize(
        s.replace(Regex("([a-z0-9])([A-Z])"), "$1 $2")
            .replace(Regex("([A-Z])([A-Z][a-z])"), "$1 $2"), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"),"").lowercase(Locale.ROOT)
        .replace(Regex("[^a-z0-9]+")," ").trim()
    private fun same(a:String,b:String)=a.trim().equals(b.trim(),true)
    private val ethanol=Regex("""\b(ethanol|bioethanol|e85|flex ?fuel|alcohol|alcool)\b""")
    private val gasoline=Regex("""\b(gasoline|petrol|essence)\b""")
    private val activation=Regex("""\b(enable|enabled|disable|disabled|activation|enablement|switch|activer|desactiver|interrupteur|option)\b""")
    private val sensor=Regex("""\b(sensor|capteur|frequency|frequence|hertz)\b""")
    private val qualifier=Regex("""\b(diagnostic|diagnostics|dtc|fault|defaut|learning|learn|apprentissage|reset|purge|fallback|threshold|seuil)\b""")

    internal fun classify(table:KnowledgeTableComparison.Table):Category? =
        classify(table.id,table.name,table.rows,table.columns,table.xAxis!=null||table.yAxis!=null)

    internal fun classify(id:String,name:KnowledgeText,rows:Int,columns:Int,hasAxes:Boolean):Category? {
        val label=norm(id+" "+name.fr+" "+name.en)
        val e=ethanol.containsMatchIn(label)
        val g=gasoline.containsMatchIn(label)
        if(e&&g)return Category.AMBIGUOUS_FUEL_TABLE
        if(e&&sensor.containsMatchIn(label))return Category.SENSOR_PARAMETER
        if(e&&activation.containsMatchIn(label)&&!qualifier.containsMatchIn(label)&&
            rows==1&&columns==1&&!hasAxes)
            return Category.ACTIVATION_SCALAR
        return when { e->Category.ETHANOL_TABLE;g->Category.GASOLINE_TABLE;else->null }
    }

    private data class Controller(val family:String,val hardware:String,val os:Long)
    fun inspect(catalog:KnowledgeAssetCatalog,context:KnowledgeContext,observedOsId:Long?=null):Report {
        val year=context.year
        if(year==null||context.make.isBlank()||context.model.isBlank()||context.engine.isBlank())
            return Report(emptyList(),observedOsId,emptyList())
        val refs=catalog.references.associateBy{it.id}
        val bindings=catalog.bindings.associateBy{it.id}
        val objects=catalog.objects.associateBy{it.id}
        fun scopedVariants(r:AssetReference):Set<String>{
            if(r.variants.size!=r.variantIds.size)return emptySet()
            return r.variants.zip(r.variantIds).filter{(v,id)->
                id.isNotBlank()&&!v.scopeRestricted&&same(v.make,context.make)&&same(v.model,context.model)&&
                    year in v.from..v.to&&v.engineCodes.ifEmpty{listOfNotNull(v.engine)}.any{same(it,context.engine)}
            }.map{it.second}.toSet()
        }
        fun controller(r:AssetReference):Controller?{
            val family=r.family.trim().uppercase(Locale.ROOT)
            val hardware=r.hardware.orEmpty().trim().uppercase(Locale.ROOT)
            val os=KnowledgeIdentityLookup.numericOs(r.os)?:return null
            if(!same(r.manufacturer,"GM")||!same(r.module,"ECM")||family !in setOf("E39","E39A")||
                r.kind!="calibration"||r.format!="bin"||hardware in setOf("","UNKNOWN","N/A","NONE","INCONNU","ALL","GENERIC")||
                r.sourceIds.isEmpty()||observedOsId!=null&&os!=observedOsId)return null
            if(scopedVariants(r).isEmpty())return null
            return Controller(family,hardware,os)
        }
        fun bound(id:String,size:Int):Pair<AssetObject,List<AssetReference>>?{
            val b=bindings[id]?:return null
            val obj=objects[b.objectId]?:return null
            if(b.kind!="calibration"||b.format!="bin"||obj.size!=size||b.references.isEmpty())return null
            val list=b.references.map{refs[it]?:return null}
            return obj to list
        }
        val definitions=linkedMapOf<Pair<Controller,Category>,MutableSet<Pair<String,String>>>()
        val pairs=linkedMapOf<Pair<Controller,Category>,MutableSet<String>>()
        val sources=linkedSetOf<String>()
        val details=linkedMapOf<Triple<Controller,String,String>,Definition>()
        // Key by binary objects, not aliases. Competing definitions for
        // the same pair must remain unresolved in the documentary inventory.
        val uniquePairs=catalog.tablePairs.mapNotNull{pair->
            val a=bindings[pair.referenceBindingId]?.objectId?:return@mapNotNull null
            val b=bindings[pair.candidateBindingId]?.objectId?:return@mapNotNull null
            if(a==b)null else listOf(a,b).sorted() to pair
        }.groupBy({it.first},{it.second}).values.mapNotNull{it.singleOrNull()}
        for(pair in uniquePairs){
            val (leftObj,left)=bound(pair.referenceBindingId,pair.referenceSize)?:continue
            val (rightObj,right)=bound(pair.candidateBindingId,pair.candidateSize)?:continue
            if(leftObj.id==rightObj.id||pair.sourceIds.isEmpty())continue
            val all=left+right
            val keys=all.map{controller(it)}
            val key=keys.distinct().singleOrNull()?:continue
            // All aliases must share a variant applicable to the selected
            // vehicle, rather than a variant only applicable to another model.
            val common=all.map(::scopedVariants).reduce{a,b->a.intersect(b)}
            if(common.isEmpty()||all.any{r->!r.sourceIds.containsAll(pair.sourceIds)})continue
            for(table in pair.tables){
                val category=classify(table)?:continue
                val group=key to category
                definitions.getOrPut(group){linkedSetOf()}.add(pair.id to table.id)
                pairs.getOrPut(group){linkedSetOf()}.add(pair.id)
                sources.addAll(pair.sourceIds)
                val detailKey=Triple(key,pair.id,table.id)
                details.putIfAbsent(detailKey,Definition(key.family,key.hardware,key.os,category,
                    table.name,table.id,pair.id,table.rows,table.columns,pair.sourceIds.distinct().sorted()))
            }
        }
        val rows=definitions.map{(key,ids)->
            Row(key.first.family,key.first.hardware,key.first.os,key.second,ids.size,pairs.getValue(key).size)
        }.sortedWith(compareBy<Row>{it.family}.thenBy{it.osId}.thenBy{it.hardware}.thenBy{it.category.ordinal})
        val ordered=details.values.sortedWith(compareBy<Definition>{it.family}.thenBy{it.osId}
            .thenBy{it.hardware}.thenBy{it.category.ordinal}.thenBy{it.tableId}.thenBy{it.pairId})
        return Report(rows,observedOsId,sources.sorted().take(64),
            ordered.take(MAX_VISIBLE_DEFINITIONS),ordered.size)
    }
}
