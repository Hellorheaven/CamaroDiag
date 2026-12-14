package com.camarodiag.gen5.knowledge

import com.github.luben.zstd.Zstd
import java.net.HttpURLConnection
import java.net.URL

/** Called on Dispatchers.IO only. No account data or diagnostic capture sent to GitHub. */
internal class KnowledgeSyncClient(private val access:KnowledgeReleaseAccess,private val store:KnowledgeSyncCache,
    private val fetchArtifact:((KnowledgeRelease,()->Unit)->ByteArray)?=null) {
    private fun account()=access.assertAccount()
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
    fun refresh(restoreEvicted:Boolean=false,guard:()->Unit={}):RemoteKnowledgeStore.Cached{
        guard();account()
        val head=access.readHead()
        guard();account()
        // Re-read the current watermark after the network round trip, not a
        // stale decrypted snapshot from before an eviction or another install.
        val previous=store.load()
        guard();account()
        if(previous!=null){
            KnowledgeReleaseVerifier.checkProgress(head,previous.sequence,previous.manifestHash)
            if(previous.corpus==null&&!restoreEvicted){
                guard();account();require(store.load()==previous);guard();account()
                return previous
            }
            if(head.sequence==previous.sequence&&previous.corpus!=null){
                KnowledgeCacheSnapshot.requireInstalled(previous,store.load())
                guard();account()
                return previous
            }
        }
        val key=access.readKey(head)
        try{guard();account();val artifact=(fetchArtifact?: ::download)(head){guard();account()}
            val plain=try{KnowledgeReleaseVerifier.open(head,artifact,key){compressed,size->Zstd.decompress(compressed,size)}}finally{artifact.fill(0)}
            try{
                guard();account()
                // Do not install an obsolete release if its signed head changed
                // while downloading or decrypting. Also compare the local
                // cache in the store's exclusive transaction before commit.
                val current=access.readHead()
                guard();account()
                KnowledgeReleaseVerifier.checkProgress(current,head.sequence,head.manifestHash)
                require(current.sequence==head.sequence&&current.revision==head.revision&&current.keyId==head.keyId)
                val installed=store.installIfUnchanged(head,plain,previous){guard();account()}
                guard();account()
                KnowledgeCacheSnapshot.requireInstalled(installed,store.load())
                guard();account()
                return installed
            }finally{plain.fill(0)}
        }finally{key.fill(0)}
    }
    /** A local selection is resolved again in the currently authenticated cache.
     * Refuse a stale selection or key rotation instead of guessing compatibility. */
    fun compareAsset(bindingId:String,revision:Int,observed:ByteArray,guard:()->Unit={}):AssetComparison =
        compareAssetInternal(bindingId,revision,observed,false,guard)
    fun compareAssetDetailed(bindingId:String,revision:Int,observed:ByteArray,guard:()->Unit={}):AssetComparison =
        compareAssetInternal(bindingId,revision,observed,true,guard)
    private fun requireSnapshot(corpus:KnowledgeCorpus,guard:()->Unit):RemoteKnowledgeStore.Cached{
        guard();account()
        val cached=store.load()?:error("No signed cache")
        val verified=requireNotNull(cached.corpus)
        require(verified.revision==corpus.revision&&verified.assets==corpus.assets)
        checkSnapshot(cached,corpus.revision,guard)
        return cached
    }
    private fun checkSnapshot(cached:RemoteKnowledgeStore.Cached,revision:Int,guard:()->Unit){
        guard();account()
        val head=access.readHead()
        guard();KnowledgeReleaseVerifier.checkProgress(head,cached.sequence,cached.manifestHash)
        require(head.sequence==cached.sequence&&head.revision==revision)
        KnowledgeCacheSnapshot.requireInstalled(cached,store.load())
        guard();account()
    }
    fun compareAssetDetailed(bindingId:String,corpus:KnowledgeCorpus,observed:ByteArray,guard:()->Unit={}):AssetComparison{
        val cached=requireSnapshot(corpus,guard)
        val result=compareAssetInternal(bindingId,corpus.revision,observed,true,guard,cached.sequence)
        checkSnapshot(cached,corpus.revision,guard)
        return result
    }
    private fun compareAssetInternal(bindingId:String,revision:Int,observed:ByteArray,discoverTables:Boolean,guard:()->Unit,
        expectedSequence:Long?=null):AssetComparison {
        require(observed.size in 1..KnowledgeAssetDownload.MOBILE_MAX)
        return withVerifiedAsset(bindingId,revision,guard,expectedSequence){catalog,clear->
            val result=KnowledgeAssetCrypto.compare(clear,observed,guard)
            val regions=KnowledgeAssetAnalysis.compare(clear,observed,catalog.layouts.singleOrNull{it.bindingId==bindingId},guard)
            val tables=KnowledgeTableComparison.compare(catalog,bindingId,clear,observed,guard)
            val identity=if(discoverTables&&tables.status==KnowledgeTableComparison.Status.UNKNOWN_CANDIDATE)
                KnowledgeTableComparison.identityHints(catalog,bindingId,clear,observed,guard)else null
            result.copy(referenceRegions=regions,tableComparison=tables,tableIdentity=identity)
        }
    }
    /** All candidate comparisons use one authenticated release. A sync or
     * release rotation invalidates the batch instead of mixing distances. */
    fun compareCandidates(corpus:KnowledgeCorpus,identification:KnowledgeAssetAnalysis.Identification,
        observed:ByteArray,guard:()->Unit={}):KnowledgeAssetCandidates.Report{
        guard();account()
        require(observed.size==identification.localSize)
        val cached=requireSnapshot(corpus,guard)
        KnowledgeAssetCandidates.requireCatalogueCandidates(requireNotNull(cached.corpus).assets,identification)
        val snapshot=observed.copyOf()
        try{
            val result=KnowledgeAssetCandidates.compare(identification,guard){lead->
                compareAssetInternal(lead.bindingId,corpus.revision,snapshot,false,guard,cached.sequence.toLong())
            }
            checkSnapshot(cached,corpus.revision,guard)
            return result
        }finally{snapshot.fill(0)}
    }

    private fun <T> withVerifiedAsset(bindingId:String,revision:Int,guard:()->Unit,expectedSequence:Long?=null,
        consume:(KnowledgeAssetCatalog,ByteArray)->T):T {
        guard();account()
        val cached=store.load()?:error("No signed cache")
        val corpus=cached.corpus?:error("No signed corpus")
        require(corpus.revision==revision&&(expectedSequence==null||cached.sequence.toLong()==expectedSequence))
        val obj=corpus.assets.objectFor(bindingId)
        require(obj.size<=KnowledgeAssetDownload.MOBILE_MAX)
        val head=access.readHead()
        guard();KnowledgeReleaseVerifier.checkProgress(head,cached.sequence,cached.manifestHash)
        require(head.sequence==cached.sequence&&head.revision==revision&&head.keyId==obj.keyId)
        val key=access.readKey(head)
        try {
            guard();account()
            val encrypted=KnowledgeAssetDownload.download(obj){guard();account()}
            val clear=try{KnowledgeAssetCrypto.open(obj,encrypted,key,head.keyId)}finally{encrypted.fill(0)}
            try{
                guard();account()
                KnowledgeCacheSnapshot.requireInstalled(cached,store.load())
                guard();account()
                val result=consume(corpus.assets,clear)
                guard();account()
                // For single-file calls also verify the remote head again.
                // Batches do this once at their end and check the local
                // installed snapshot at every candidate boundary.
                if(expectedSequence==null)checkSnapshot(cached,revision,guard)
                else KnowledgeCacheSnapshot.requireInstalled(cached,store.load())
                guard();account()
                return result
            }finally{clear.fill(0)}
        }finally{key.fill(0)}
    }

    /** One explicit local snapshot; never called by background sync or ranking. */
    fun corroborateTables(revision:Int,observed:ByteArray,context:KnowledgeContext,fuel:String,guard:()->Unit={}):KnowledgeTableCorroboration.Result=
        corroborateTablesForFamily(revision,observed,context,fuel,null,guard)
    fun corroborateTablesForFamily(corpus:KnowledgeCorpus,observed:ByteArray,context:KnowledgeContext,fuel:String,
        family:String?,guard:()->Unit={}):KnowledgeTableCorroboration.Result=
        corroborateTablesInternal(corpus.revision,observed,context,fuel,family,guard,requireSnapshot(corpus,guard))
    fun corroborateTablesForFamily(revision:Int,observed:ByteArray,context:KnowledgeContext,fuel:String,
        family:String?,guard:()->Unit={}):KnowledgeTableCorroboration.Result=
        corroborateTablesInternal(revision,observed,context,fuel,family,guard,null)
    private fun corroborateTablesInternal(revision:Int,observed:ByteArray,context:KnowledgeContext,fuel:String,
        family:String?,guard:()->Unit,expected:RemoteKnowledgeStore.Cached?):KnowledgeTableCorroboration.Result{
        guard();account();require(observed.size in 1..KnowledgeAssetDownload.MOBILE_MAX)
        val snapshot=observed.copyOf()
        val results=mutableListOf<KnowledgeTableCorroboration.Reference>()
        try{
            val cached=expected?:store.load()?:error("No signed cache")
            val corpus=cached.corpus?:error("No signed corpus")
            require(corpus.revision==revision)
            val initialHead=access.readHead()
            KnowledgeReleaseVerifier.checkProgress(initialHead,cached.sequence,cached.manifestHash)
            require(initialHead.sequence==cached.sequence&&initialHead.revision==revision)
            val catalog=corpus.assets
            if(family!=null)require(KnowledgeTableCorroboration.selections(catalog,context).any{
                it.family==family&&it.fuel.equals(fuel,ignoreCase=true)
            })
            val identification=KnowledgeTableCorroboration.identifyEligibleForFamily(catalog,snapshot,context,fuel,family,guard)
            val eligible=identification.comparisonCandidates
            val seen=mutableSetOf<String>()
            for(lead in eligible.take(KnowledgeTableCorroboration.MAX_REFERENCES)){
                guard();account()
                val obj=catalog.objectFor(lead.bindingId)
                if(!seen.add(obj.id))continue
                val scope=requireNotNull(KnowledgeTableCorroboration.scopeFor(catalog.references.single{it.id==lead.referenceId}))
                val observations=mutableListOf<KnowledgeTableCorroboration.Observation>()
                try{
                    val report=withVerifiedAsset(lead.bindingId,revision,guard,cached.sequence.toLong()){verified,clear->
                        KnowledgeTableComparison.identityObservations(verified,lead.bindingId,clear,snapshot,guard){d,kind,fields->
                            observations.add(KnowledgeTableCorroboration.Observation(d.tableId,d.name,d.rows,d.columns,kind,fields))
                        }
                    }
                    guard();account()
                    results.add(KnowledgeTableCorroboration.Reference(obj.id,scope,observations.toList(),report.truncated))
                }catch(e:kotlinx.coroutines.CancellationException){throw e}
                catch(_:Exception){guard();account();results.add(KnowledgeTableCorroboration.Reference(obj.id,null))}
                finally{observations.clear()}
            }
            guard();account()
            checkSnapshot(cached,revision,guard)
            return KnowledgeTableCorroboration.validate(KnowledgeTableCorroboration.Result(snapshot.size,identification.comparisonCandidateCount,
                identification.comparisonCandidates.size,eligible.size,results.size,KnowledgeTableCorroboration.summarize(results)))
        }finally{snapshot.fill(0);results.clear()}
    }
}
