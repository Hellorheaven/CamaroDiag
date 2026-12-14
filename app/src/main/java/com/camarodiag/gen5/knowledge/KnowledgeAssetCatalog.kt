package com.camarodiag.gen5.knowledge

import java.security.MessageDigest
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

internal data class AssetVariant(val make:String,val model:String,val from:Int,val to:Int,val fuels:List<String>,val engine:String?,val engineCodes:List<String> = emptyList(),val scopeRestricted:Boolean = true)
internal data class AssetReference(val id:String,val kind:String,val format:String,val manufacturer:String,val family:String,val module:String,
    val hardware:String?,val software:String?,val os:String?,val calibrations:List<Pair<String,String?>>,val variants:List<AssetVariant>,val sourceIds:List<String>,val origin:String,val variantIds:List<String> = emptyList())
internal data class AssetObject(val id:String,val sha256:String,val size:Int,val releaseId:Long,val assetId:Long,val name:String,val encryptedHash:String,val encryptedSize:Int,val keyId:String)
internal data class AssetBinding(val id:String,val objectId:String,val kind:String,val format:String,val origin:String,val references:List<String>)
internal data class AssetRow(val reference:AssetReference,val variant:AssetVariant,val bindings:List<AssetBinding>)
internal data class KnowledgeAssetCatalog(val references:List<AssetReference> = emptyList(),val objects:List<AssetObject> = emptyList(),val bindings:List<AssetBinding> = emptyList(),val layouts:List<KnowledgeAssetAnalysis.Layout> = emptyList(),val tablePairs:List<KnowledgeTableComparison.PairDefinition> = emptyList()) {
    fun browse(make:String,model:String,year:Int?,fuel:String,kind:String?,limit:Int=100,engine:String=""):List<AssetRow> {
        require(limit in 1..100)
        fun matches(query:String,value:String)=query.isBlank()||query.trim().equals(value.trim(),ignoreCase=true)
        val unspecified=setOf("","unknown","inconnu","all","all engines","all documented")
        fun known(value:String)=value.trim().lowercase(Locale.ROOT) !in unspecified
        fun engineMatches(v:AssetVariant):Boolean{
            if(!known(engine))return true
            // Explicit RPOs are authoritative over the descriptive label.
            // Retain unclassified catalogue entries as browsing leads only.
            val codes=v.engineCodes.ifEmpty{listOfNotNull(v.engine)}.filter(::known)
            return codes.isEmpty()||codes.any{matches(engine,it)}
        }
        fun fuelMatches(v:AssetVariant):Boolean{
            if(fuel.isBlank())return true
            val fuels=v.fuels.filter(::known)
            return if(!known(fuel))fuels.isEmpty() else fuels.any{matches(fuel,it)}
        }
        val links=bindings.flatMap { b->b.references.map { it to b } }.groupBy({it.first},{it.second})
        return references.asSequence().filter { kind==null||it.kind==kind }.flatMap { r->
            r.variants.asSequence().filter { v->matches(make,v.make)&&matches(model,v.model)&&(year==null||year in v.from..v.to)&&
                fuelMatches(v)&&engineMatches(v) }
                .map { AssetRow(r,it,links[r.id].orEmpty()) }
        }.take(limit).toList()
    }
    fun objectFor(bindingId:String):AssetObject {
        val binding=bindings.single{it.id==bindingId}
        return objects.single{it.id==binding.objectId}
    }
}
internal data class AssetComparison(val referenceSize:Int,val observedSize:Int,val changedBytes:Int,val changedRanges:Int,val identical:Boolean,
    val referenceRegions:KnowledgeAssetAnalysis.RegionComparison = KnowledgeAssetAnalysis.RegionComparison(KnowledgeAssetAnalysis.RegionStatus.NO_REVIEWED_LAYOUT),
    val tableComparison:KnowledgeTableComparison.Report = KnowledgeTableComparison.Report(KnowledgeTableComparison.Status.NO_REVIEWED_PAIR),
    val tableIdentity:KnowledgeTableIdentity.Report?=null)
/** Same wire format as ecu-asset-library.cjs. Only an authenticated catalogue
 * object may be passed by the trusted sync client. No ECU operations. */
internal object KnowledgeAssetCrypto {
    const val MAX=64*1024*1024
    private val domain="camarodiag-asset-object-v1".toByteArray(Charsets.UTF_8)
    fun hash(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){ "%02x".format(Locale.ROOT,it.toInt() and 255) }
    private fun hmac(key:ByteArray,data:ByteArray)=Mac.getInstance("HmacSHA256").run{init(SecretKeySpec(key,"HmacSHA256"));doFinal(data)}
    fun open(obj:AssetObject,encrypted:ByteArray,master:ByteArray,keyId:String):ByteArray {
        require(master.size==32&&keyId==obj.keyId&&obj.keyId.matches(Regex("[a-f0-9]{32}")))
        require(obj.sha256.matches(Regex("[a-f0-9]{64}"))&&obj.id=="object."+obj.sha256&&obj.size in 1..MAX)
        require(encrypted.size==obj.size+29&&encrypted.size==obj.encryptedSize&&encrypted[0]==1.toByte()&&hash(encrypted)==obj.encryptedHash)
        val salt=obj.sha256.chunked(2).map{it.toInt(16).toByte()}.toByteArray()
        val prk=hmac(salt,master)
        val key=try{hmac(prk,domain+byteArrayOf(1))}finally{prk.fill(0)}
        try {
            val cipher=Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE,SecretKeySpec(key,"AES"),GCMParameterSpec(128,encrypted.copyOfRange(1,13)))
            cipher.updateAAD("[\"camarodiag-asset-object-v1\",\"${obj.keyId}\",\"${obj.sha256}\",${obj.size}]".toByteArray(Charsets.UTF_8))
            val bytes=cipher.doFinal(encrypted,13,encrypted.size-13)
            try{require(bytes.size==obj.size&&hash(bytes)==obj.sha256);return bytes}catch(e:Exception){bytes.fill(0);throw e}
        }finally{key.fill(0)}
    }
    fun compare(reference:ByteArray,observed:ByteArray,guard:()->Unit={}):AssetComparison {
        guard();require(reference.size in 1..MAX&&observed.size in 1..MAX)
        var changed=0;var ranges=0;var active=false
        for(i in 0 until minOf(reference.size,observed.size)) {
            if(i%8192==0)guard()
            if(reference[i]!=observed[i]){changed++;if(!active)ranges++;active=true}else active=false
        }
        guard();return AssetComparison(reference.size,observed.size,changed,ranges,changed==0&&reference.size==observed.size)
    }
}
