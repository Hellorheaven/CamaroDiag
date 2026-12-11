package com.camarodiag.gen5.knowledge

import com.github.luben.zstd.Zstd
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.functions.FirebaseFunctions
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

/** Called on Dispatchers.IO only. No account data or diagnostic capture sent to GitHub. */
internal class KnowledgeSyncClient(private val uid:String,private val store:RemoteKnowledgeStore) {
    private fun account(){check(FirebaseAuth.getInstance().currentUser?.uid==uid)}
    private fun call(name:String,data:Map<String,Any>):Map<*,*>{
        account();val result=Tasks.await(FirebaseFunctions.getInstance("europe-west1").getHttpsCallable(name).call(data),35,TimeUnit.SECONDS)
        account();return result.data as? Map<*,*> ?: error("Invalid response")
    }
    private fun download(head:KnowledgeRelease,guard:()->Unit):ByteArray{
        guard()
        val c=URL(head.artifactUrl).openConnection() as HttpURLConnection
        c.instanceFollowRedirects=false;c.connectTimeout=10000;c.readTimeout=15000;c.useCaches=false
        try{require(c.responseCode==200);require(c.contentLengthLong==-1L||c.contentLengthLong==head.artifactSize.toLong())
            val bytes=ByteArray(head.artifactSize)
            try{c.inputStream.use{input->var total=0;while(total<bytes.size){guard();val n=input.read(bytes,total,minOf(8192,bytes.size-total));require(n>0);total+=n};require(input.read()==-1)}
                guard();return bytes
            }catch(e:Exception){bytes.fill(0);throw e}
        }finally{c.disconnect()}
    }
    fun refresh(guard:()->Unit={}):RemoteKnowledgeStore.Cached{
        guard();account();val previous=store.load()
        val head=KnowledgeReleaseVerifier.parseHead(call("getKnowledgeHead",emptyMap()))
        guard()
        if(previous!=null){KnowledgeReleaseVerifier.checkProgress(head,previous.sequence,previous.manifestHash)
            if(head.sequence==previous.sequence&&previous.corpus!=null)return previous}
        val keyResponse=call("getKnowledgeReleaseKey",mapOf("sequence" to head.sequence,"contentKeyId" to head.keyId))
        require((keyResponse["sequence"] as? Number)?.toLong()==head.sequence&&keyResponse["contentKeyId"]==head.keyId)
        val key=KnowledgeReleaseVerifier.b64(keyResponse["key"] as? String?:error("Invalid key"),32)
        try{guard();val artifact=download(head,guard)
            val plain=try{KnowledgeReleaseVerifier.open(head,artifact,key){compressed,size->Zstd.decompress(compressed,size)}}finally{artifact.fill(0)}
            try{guard();account();return store.install(head,plain,guard)}finally{plain.fill(0)}
        }finally{key.fill(0)}
    }
    /** A local selection is resolved again in the currently authenticated cache.
     * Refuse a stale selection or key rotation instead of guessing compatibility. */
    fun compareAsset(bindingId:String,revision:Int,observed:ByteArray,guard:()->Unit={}):AssetComparison {
        guard();account();require(observed.size in 1..KnowledgeAssetDownload.MOBILE_MAX)
        val cached=store.load()?:error("No signed cache")
        val corpus=cached.corpus?:error("No signed corpus")
        require(corpus.revision==revision)
        val obj=corpus.assets.objectFor(bindingId)
        require(obj.size<=KnowledgeAssetDownload.MOBILE_MAX)
        val head=KnowledgeReleaseVerifier.parseHead(call("getKnowledgeHead",emptyMap()))
        guard();KnowledgeReleaseVerifier.checkProgress(head,cached.sequence,cached.manifestHash)
        require(head.sequence==cached.sequence&&head.revision==revision&&head.keyId==obj.keyId)
        val keyResponse=call("getKnowledgeReleaseKey",mapOf("sequence" to head.sequence,"contentKeyId" to head.keyId))
        require((keyResponse["sequence"] as? Number)?.toLong()==head.sequence&&keyResponse["contentKeyId"]==head.keyId)
        val key=KnowledgeReleaseVerifier.b64(keyResponse["key"] as? String?:error("Invalid key"),32)
        try {
            guard();val encrypted=KnowledgeAssetDownload.download(obj,guard)
            val clear=try{KnowledgeAssetCrypto.open(obj,encrypted,key,head.keyId)}finally{encrypted.fill(0)}
            try{guard();account();return KnowledgeAssetCrypto.compare(clear,observed,guard)}finally{clear.fill(0)}
        }finally{key.fill(0)}
    }
}
