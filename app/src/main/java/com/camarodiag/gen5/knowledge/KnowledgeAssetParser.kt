package com.camarodiag.gen5.knowledge

import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal

/** Derive technical links from the exact published variant JSON, not from
 * guessed vehicle names. Reject detached, duplicate or unsafe records. */
internal object KnowledgeAssetParser {
    private val hex=Regex("[a-f0-9]{64}")
    private val kinds=setOf("firmware","calibration","calibration_definition","diagnostic_definition","memory_layout")
    private val formats=setOf("bin","intel_hex","srecord","a2l","odx","cdf","xdf","other")
    private fun JSONObject.rows(key:String,max:Int):List<JSONObject>{
        if(!has(key))return emptyList();val a=getJSONArray(key);require(a.length()<=max);return (0 until a.length()).map{a.getJSONObject(it)}
    }
    private fun JSONObject.str(key:String,max:Int=512):String=(get(key) as? String ?: error("Invalid string")).also{require(it.isNotBlank()&&it.length<=max)}
    private fun JSONObject.optional(key:String):String?=if(isNull(key))null else str(key)
    private fun JSONObject.num(key:String,max:Long=9007199254740991L):Long {val n=get(key);require(n is Int||n is Long);return (n as Number).toLong().also{require(it in 1..max)}}
    private fun JSONObject.list(key:String,max:Int):List<String>{val a=getJSONArray(key);require(a.length()<=max);return (0 until a.length()).map{(a.get(it) as? String ?: error("Invalid string")).also{v->require(v.isNotBlank()&&v.length<=512)}}.also{require(it.distinct().size==it.size)}}
    private fun JSONObject.exact(vararg keys:String){require(this.keys().asSequence().toSet()==keys.toSet())}
    private fun quoted(s:String):String=buildString {append('"');for(c in s)when(c){'"'->append("\\\"");'\\'->append("\\\\");'\b'->append("\\b");'\u000c'->append("\\f");'\n'->append("\\n");'\r'->append("\\r");'\t'->append("\\t");else->if(c.code<32)append("\\u"+c.code.toString(16).padStart(4,'0'))else append(c)};append('"')}
    internal fun canonical(x:Any?):String=when {
        x==null||x===JSONObject.NULL->"null"
        x is String->quoted(x)
        x is Boolean->x.toString()
        x is Number->BigDecimal(x.toString()).stripTrailingZeros().let{require(it.scale() in -20..20&&it.precision()<=24);it.toPlainString()}
        x is JSONArray->(0 until x.length()).joinToString(",","[","]"){canonical(x.get(it))}
        x is JSONObject->x.keys().asSequence().sorted().joinToString(",","{","}"){quoted(it)+":"+canonical(x.get(it))}
        else->error("Invalid canonical JSON")
    }
    private fun id(x:JSONObject,prefix:String):String {
        val copy=JSONObject(x.toString());copy.remove("id")
        return (prefix+KnowledgeAssetCrypto.hash(canonical(copy).toByteArray(Charsets.UTF_8))).also{require(it==x.str("id"))}
    }
    fun parse(root:JSONObject,sourceIds:Set<String>):KnowledgeAssetCatalog {
        val refs=root.rows("ecu_references",100000);val objects=root.rows("ecu_binary_objects",100000);val bindings=root.rows("ecu_asset_bindings",200000)
        if(refs.isEmpty()&&objects.isEmpty()&&bindings.isEmpty())return KnowledgeAssetCatalog().also { KnowledgeAssetAnalysis.parseLayouts(root,it);KnowledgeTableComparison.parse(root,it) }
        val variants=mutableMapOf<String,AssetVariant>()
        for(e in root.rows("entries",10000))for(v in e.optJSONObject("diagnostic_v2")?.getJSONObject("applicability")?.rows("variants",128).orEmpty()){
            if(v.str("scope_status")!="documented_scope"||v.isNull("make")||v.isNull("model"))continue
            val y=v.getJSONObject("model_year");if(y.isNull("from")||y.isNull("to"))continue
            val from=y.num("from",2100).toInt();val to=y.num("to",2100).toInt();require(from in 1886..to)
            val p=v.getJSONObject("powertrain")
            val std=e.getJSONObject("diagnostic_v2");val app=std.getJSONObject("applicability");val diag=std.optJSONObject("diagnostic")
            val id="variant."+KnowledgeAssetCrypto.hash(canonical(v).toByteArray(Charsets.UTF_8))
            val restricted=app.optBoolean("requires_individual_verification",true)||
                diag?.let{!it.isNull("protocol_status")||(it.optJSONArray("symptom_bytes")?.length()?:0)>0}==true||
                listOf("market","generation","vehicle_category","body_descriptor","build_until").any{!v.isNull(it)}||
                listOf("option_codes","equipment","restrictions").any{(v.optJSONArray(it)?.length()?:0)>0}||
                listOf("transmission_descriptor","transmission_type","flex_fuel","conversion_status","ethanol_max_percent","displacement_cm3","cylinders","fuel_system","injection_type","aspiration").any{!p.isNull(it)}||
                (p.optJSONArray("transmission_codes")?.length()?:0)>0||(!p.isNull("propulsion")&&p.optString("propulsion")!="combustion")||
                variants[id]?.scopeRestricted==true
            val engines=if(p.has("engine_codes"))p.list("engine_codes",128)else emptyList()
            variants[id]=AssetVariant(v.str("make"),v.str("model"),from,to,p.list("fuels",64),p.optional("engine_descriptor"),engines,restricted)
        }
        val referenceRows=refs.map { r->
            r.exact("id","schema","kind","format","controller","software","variantIds","sourceIds","origin","executionAuthorized")
            require(r.str("schema")=="camarodiag-ecu-reference-v1"&&r.get("executionAuthorized")==false)
            val kind=r.str("kind");val format=r.str("format");val origin=r.str("origin");require(kind in kinds&&format in formats&&origin in setOf("manufacturer","open_licensed","community_observation","unknown"))
            val c=r.getJSONObject("controller");c.exact("manufacturer","family","module","hardwarePartNumber");val s=r.getJSONObject("software");s.exact("softwareId","osId","calibrations")
            val cal=s.rows("calibrations",64).map{it.exact("calId","cvn");it.str("calId",96) to it.optional("cvn").also{v->require(v==null||v.matches(Regex("[0-9A-F]{8}")))}}
            require(cal.map{it.first}.distinct().size==cal.size)
            val sources=r.list("sourceIds",128);require(sources.isNotEmpty()&&sources.all{it in sourceIds})
            AssetReference(id(r,"ecu-ref."),kind,format,c.str("manufacturer",96),c.str("family",96),c.str("module",96),c.optional("hardwarePartNumber"),s.optional("softwareId"),s.optional("osId"),cal,r.list("variantIds",128).map{variants.getValue(it)},sources,origin,r.list("variantIds",128))
        }
        val byRef=referenceRows.associateBy{it.id};require(byRef.size==referenceRows.size)
        val objectRows=objects.map { o->
            o.exact("id","sha256","sizeBytes","storage");val hash=o.str("sha256");val size=o.num("sizeBytes",KnowledgeAssetCrypto.MAX.toLong()).toInt();require(hex.matches(hash)&&o.str("id")=="object."+hash)
            val s=o.getJSONObject("storage");s.exact("schema","releaseId","assetId","name","encryptedSha256","encryptedSize","keyId")
            val name=s.str("name");val encryptedHash=s.str("encryptedSha256");val key=s.str("keyId");val encryptedSize=s.num("encryptedSize",KnowledgeAssetCrypto.MAX.toLong()+29).toInt()
            require(s.str("schema")=="camarodiag-release-object-v1"&&name.matches(Regex("object-[a-f0-9]{64}\\.enc"))&&hex.matches(encryptedHash)&&key.matches(Regex("[a-f0-9]{32}"))&&encryptedSize==size+29)
            AssetObject(o.str("id"),hash,size,s.num("releaseId"),s.num("assetId"),name,encryptedHash,encryptedSize,key)
        }
        val byObject=objectRows.associateBy{it.id};require(byObject.size==objectRows.size&&objectRows.map{it.assetId}.distinct().size==objectRows.size&&objectRows.map{it.name}.distinct().size==objectRows.size)
        val bindingRows=bindings.map{b->
            b.exact("id","objectId","kind","format","origin","regionClass","referenceIds","executionAuthorized");require(b.get("executionAuthorized")==false)
            val kind=b.str("kind");val format=b.str("format");val origin=b.str("origin");val region=b.str("regionClass");val objectId=b.str("objectId");require(objectId in byObject&&kind in kinds&&format in formats&&origin in setOf("manufacturer","open_licensed"))
            require(region==when(kind){"firmware"->"generic_program";"calibration"->"generic_calibration";else->"technical_definition"})
            val ids=b.list("referenceIds",128);require(ids.isNotEmpty()&&ids.all{byRef[it]?.let{r->r.kind==kind&&r.format==format&&r.variants.isNotEmpty()}==true})
            AssetBinding(id(b,"asset-ref."),objectId,kind,format,origin,ids)
        }
        require(bindingRows.map{it.id}.distinct().size==bindingRows.size&&bindingRows.map{it.objectId}.toSet()==byObject.keys)
        val catalog=KnowledgeAssetCatalog(referenceRows,objectRows,bindingRows)
        return catalog.copy(layouts=KnowledgeAssetAnalysis.parseLayouts(root,catalog),tablePairs=KnowledgeTableComparison.parse(root,catalog))
    }
}
