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
    private fun download(head:KnowledgeRelease):ByteArray{
        val c=URL(head.artifactUrl).openConnection() as HttpURLConnection
        c.instanceFollowRedirects=false;c.connectTimeout=10000;c.readTimeout=15000;c.useCaches=false
        try{require(c.responseCode==200);require(c.contentLengthLong==-1L||c.contentLengthLong==head.artifactSize.toLong())
            val bytes=ByteArray(head.artifactSize);c.inputStream.use{input->var total=0;while(total<bytes.size){val n=input.read(bytes,total,bytes.size-total);require(n>0);total+=n};require(input.read()==-1)}
            return bytes
        }finally{c.disconnect()}
    }
    fun refresh():RemoteKnowledgeStore.Cached{
        account();val previous=store.load()
        val head=KnowledgeReleaseVerifier.parseHead(call("getKnowledgeHead",emptyMap()))
        if(previous!=null){KnowledgeReleaseVerifier.checkProgress(head,previous.sequence,previous.manifestHash)
            if(head.sequence==previous.sequence&&previous.corpus!=null)return previous}
        val keyResponse=call("getKnowledgeReleaseKey",mapOf("sequence" to head.sequence,"contentKeyId" to head.keyId))
        require((keyResponse["sequence"] as? Number)?.toLong()==head.sequence&&keyResponse["contentKeyId"]==head.keyId)
        val key=KnowledgeReleaseVerifier.b64(keyResponse["key"] as? String?:error("Invalid key"),32)
        try{val artifact=download(head)
            val plain=try{KnowledgeReleaseVerifier.open(head,artifact,key){compressed,size->Zstd.decompress(compressed,size)}}finally{artifact.fill(0)}
            try{account();return store.install(head,plain)}finally{plain.fill(0)}
        }finally{key.fill(0)}
    }
    /** A local selection is resolved again in the currently authenticated cache.
     * Refuse a stale selection or key rotation instead of guessing compatibility. */
    fun compareAsset(bindingId:String,revision:Int,observed:ByteArray):AssetComparison {
        account();require(observed.size in 1..KnowledgeAssetDownload.MOBILE_MAX)
        val cached=store.load()?:error("No signed cache")
        val corpus=cached.corpus?:error("No signed corpus")
        require(corpus.revision==revision)
        val obj=corpus.assets.objectFor(bindingId)
        require(obj.size<=KnowledgeAssetDownload.MOBILE_MAX)
        val head=KnowledgeReleaseVerifier.parseHead(call("getKnowledgeHead",emptyMap()))
        KnowledgeReleaseVerifier.checkProgress(head,cached.sequence,cached.manifestHash)
        require(head.sequence==cached.sequence&&head.revision==revision&&head.keyId==obj.keyId)
        val keyResponse=call("getKnowledgeReleaseKey",mapOf("sequence" to head.sequence,"contentKeyId" to head.keyId))
        require((keyResponse["sequence"] as? Number)?.toLong()==head.sequence&&keyResponse["contentKeyId"]==head.keyId)
        val key=KnowledgeReleaseVerifier.b64(keyResponse["key"] as? String?:error("Invalid key"),32)
        try {
            val encrypted=KnowledgeAssetDownload.download(obj)
            val clear=try{KnowledgeAssetCrypto.open(obj,encrypted,key,head.keyId)}finally{encrypted.fill(0)}
            try{account();return KnowledgeAssetCrypto.compare(clear,observed)}finally{clear.fill(0)}
        }finally{key.fill(0)}
    }
}
