package com.camarodiag.gen5.knowledge

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import com.google.firebase.auth.FirebaseAuth
import java.io.DataInputStream
import java.nio.ByteBuffer
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Separate signed-release cache, account scoped and encrypted at rest. The
 * revision watermark and corpus are installed in the same AtomicFile write. */
internal class RemoteKnowledgeStore(context: Context, private val uid: String):KnowledgeSyncCache {
    private companion object { val LOCK=Any(); const val MAX=KnowledgeParser.MAX_BYTES+512 }
    private val app=context.applicationContext
    private val account=KnowledgeReleaseVerifier.hash(uid.toByteArray(Charsets.UTF_8))
    private val file=AtomicFile(File(app.noBackupFilesDir,"knowledge-remote-$account.enc"))
    private val alias="camarodiag.remote.knowledge.v1.$account"
    private val aad="camarodiag-remote-cache-v1:$account".toByteArray(Charsets.UTF_8)
    private fun requireAccount(){check(FirebaseAuth.getInstance().currentUser?.uid==uid)}
    private fun key(create:Boolean):SecretKey {
        val ks=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        (ks.getKey(alias,null) as? SecretKey)?.let{return it}
        check(create)
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setRandomizedEncryptionRequired(true).build());generateKey()
        }
    }
    data class Cached(val sequence:Long,val manifestHash:String,val corpus:KnowledgeCorpus?)
    override fun load():Cached?=synchronized(LOCK){
        requireAccount()
        val bytes=try {file.openRead().use { input ->
            KnowledgeAssetDownload.readBounded(input,MAX,::requireAccount)
        }}catch(_:java.io.FileNotFoundException){return@synchronized null}
        require(bytes.size>29&&bytes[0]==1.toByte())
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,key(false),GCMParameterSpec(128,bytes.copyOfRange(1,13)));cipher.updateAAD(aad)
        val clear=try{cipher.doFinal(bytes,13,bytes.size-13)}finally{bytes.fill(0)}
        try{DataInputStream(clear.inputStream()).use{input ->
            val sequence=input.readLong();val hash=input.readUTF();val length=input.readInt()
            require(sequence>0&&hash.matches(Regex("[a-f0-9]{64}"))&&length in 0..KnowledgeParser.MAX_BYTES&&input.available()==length)
            val data=ByteArray(length);input.readFully(data)
            try{val corpus=if(length==0)null else KnowledgeParser.parse(data);requireAccount();Cached(sequence,hash,corpus)}finally{data.fill(0)}
        }}finally{clear.fill(0)}
    }
    private fun write(sequence:Long,hash:String,bytes:ByteArray,guard:()->Unit={}){
        guard();requireAccount()
        require(sequence>0 && hash.matches(Regex("[a-f0-9]{64}")) && bytes.size<=KnowledgeParser.MAX_BYTES)
        // The digest is ASCII: writeUTF's two-byte length followed by 64
        // bytes is identical to this fixed layout, preserving existing caches.
        val clear=ByteBuffer.allocate(8+2+64+4+bytes.size)
            .putLong(sequence).putShort(64.toShort()).put(hash.toByteArray(Charsets.US_ASCII))
            .putInt(bytes.size).put(bytes).array()
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        val encrypted=try{cipher.init(Cipher.ENCRYPT_MODE,key(true));cipher.updateAAD(aad);cipher.doFinal(clear)}finally{clear.fill(0)}
        try{guard();requireAccount();require(cipher.iv.size==12);val stream=file.startWrite()
            try{stream.write(1);stream.write(cipher.iv);stream.write(encrypted);guard();requireAccount();file.finishWrite(stream)}catch(e:Exception){file.failWrite(stream);throw e}
        }finally{encrypted.fill(0)}
    }
    fun install(head:KnowledgeRelease,bytes:ByteArray,guard:()->Unit={}):Cached=synchronized(LOCK){
        guard();val old=load();if(old!=null)KnowledgeReleaseVerifier.checkProgress(head,old.sequence,old.manifestHash)
        val parsed=KnowledgeParser.parse(bytes);require(parsed.revision==head.revision)
        if(old?.corpus!=null)require(parsed.revision>=old.corpus.revision)
        write(head.sequence,head.manifestHash,bytes,guard);Cached(head.sequence,head.manifestHash,parsed)
    }
    override fun installIfUnchanged(head:KnowledgeRelease,bytes:ByteArray,
        expected:Cached?,guard:()->Unit):Cached=synchronized(LOCK){
        guard();requireAccount()
        require(load()==expected) { "Knowledge cache changed during synchronization" }
        install(head,bytes,guard)
    }
    // Explicit cache eviction preserves the rollback watermark.
    fun evict()=synchronized(LOCK){load()?.let{write(it.sequence,it.manifestHash,ByteArray(0))}}
    // Account deletion may run after sign-out. No shared or remote data deleted.
    fun delete()=synchronized(LOCK){file.delete();KeyStore.getInstance("AndroidKeyStore").apply{load(null);deleteEntry(alias)};Unit}
}
