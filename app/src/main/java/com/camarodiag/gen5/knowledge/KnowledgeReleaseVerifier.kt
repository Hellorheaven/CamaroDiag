package com.camarodiag.gen5.knowledge

import org.bouncycastle.math.ec.rfc8032.Ed25519
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

internal data class KnowledgeRelease(val sequence: Long, val manifestHash: String, val keyId: String,
    val revision: Int, val artifactUrl: String, val artifactSize: Int, val artifactHash: String,
    val compressedSize: Int, val plainSize: Int, val nonce: ByteArray, val aad: ByteArray)

/** Pinned trust, immutable URL, authenticated decryption, bounded decompression.
 * Does not store server keys, accept an unsigned manifest, or invoke ECU tools. */
internal object KnowledgeReleaseVerifier {
    private const val MAX_CIPHER=16*1024*1024
    private val fields="schema sequence release_tag published_at signing_key_id content_key_id corpus_schema corpus_revision compression cipher nonce plaintext_size_bytes compressed_size_bytes".split(' ')
    private val pub=Base64.getDecoder().decode("MCowBQYDK2VwAyEA0aSwn2Hi2ukB2kWvivAzP/aBSLsROzbcwtYZEzuTOwY=").takeLast(32).toByteArray()
    private val hex=Regex("[a-f0-9]{64}")
    fun hash(b: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(b).joinToString(""){ "%02x".format(it.toInt() and 255) }
    fun b64(value: String, expected: Int): ByteArray = Base64.getDecoder().decode(value).also {
        require(it.size==expected && Base64.getEncoder().encodeToString(it)==value)
    }
    private fun JSONObject.number(k:String,max:Long):Long {
        val n=get(k); require(n is Int || n is Long);return (n as Number).toLong().also { require(it in 1..max) }
    }
    fun parseHead(head: Map<*,*>): KnowledgeRelease {
        fun s(k:String)=(head[k] as? String) ?: error("Invalid head")
        val encoded=s("manifestBase64");require(encoded.length in 4..87384)
        val bytes=Base64.getDecoder().decode(encoded);require(bytes.size in 1..65536 && Base64.getEncoder().encodeToString(bytes)==encoded)
        val signature=b64(s("signature"),64)
        require(Ed25519.verify(signature,0,pub,0,bytes,0,bytes.size))
        val hash=hash(bytes);require(hash==s("manifestSha256"))
        val m=JSONObject(bytes.toString(Charsets.UTF_8)); val a=m.getJSONObject("artifact")
        require(m.getString("schema")=="camarodiag-knowledge-encrypted-manifest-v1" && m.getString("corpus_schema")=="camarodiag-knowledge-seed-v1")
        require(m.getString("signing_key_id")=="seed-01" && m.getString("compression")=="zstd" && m.getString("cipher")=="aes-256-gcm")
        val seq=m.number("sequence",9007199254740991L);val rev=m.number("corpus_revision",Int.MAX_VALUE.toLong()).toInt()
        require((head["sequence"] as? Number)?.toLong()==seq)
        val key=m.getString("content_key_id");require(key.matches(Regex("[a-f0-9]{32}")) && key==s("contentKeyId"))
        val compressed=m.number("compressed_size_bytes",(MAX_CIPHER-16).toLong()).toInt()
        val plain=m.number("plaintext_size_bytes",KnowledgeParser.MAX_BYTES.toLong()).toInt()
        val size=a.number("size_bytes",MAX_CIPHER.toLong()).toInt(); val digest=a.getString("sha256")
        require(a.getString("name")=="knowledge.enc" && size==compressed+16 && hex.matches(digest) && digest==s("artifactSha256"))
        require((head["artifactSize"] as? Number)?.toInt()==size)
        val commit=s("commit"); require(commit.matches(Regex("[a-f0-9]{40}")))
        val url="https://raw.githubusercontent.com/Hellorheaven/CamaroDiag-Knowledge/$commit/knowledge.enc"
        require(s("artifactUrl")==url)
        val nonce=b64(m.getString("nonce"),12)
        // JSONObject's escaping can differ from Node's JSON.stringify (notably '/').
        // Signed header strings in this protocol are ASCII tokens; reject any future
        // variant that cannot be reproduced without ambiguity.
        val aad=fields.joinToString(",","[","]") { k -> when(val x=m.get(k)) {
            is String -> { require(x.matches(Regex("[A-Za-z0-9_.:+/=-]+"))); "\"$x\"" }
            is Int,is Long -> x.toString()
            else -> error("Invalid header")
        }}.toByteArray(Charsets.UTF_8)
        return KnowledgeRelease(seq,hash,key,rev,url,size,digest,compressed,plain,nonce,aad)
    }
    fun checkProgress(head: KnowledgeRelease, previousSequence: Long, previousHash: String) {
        require(head.sequence>=previousSequence)
        if(head.sequence==previousSequence) require(head.manifestHash==previousHash)
    }
    fun open(head:KnowledgeRelease,artifact:ByteArray,key:ByteArray,decompress:(ByteArray,Int)->ByteArray):ByteArray {
        require(key.size==32 && artifact.size==head.artifactSize && hash(artifact)==head.artifactHash)
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,SecretKeySpec(key,"AES"),GCMParameterSpec(128,head.nonce));cipher.updateAAD(head.aad)
        val compressed=cipher.doFinal(artifact)
        try { require(compressed.size==head.compressedSize)
            val plain=decompress(compressed,head.plainSize)
            try { require(plain.size==head.plainSize && KnowledgeParser.parse(plain).revision==head.revision);return plain }
            catch(e:Exception){plain.fill(0);throw e}
        } finally { compressed.fill(0) }
    }
}
