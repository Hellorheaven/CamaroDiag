package com.camarodiag.gen5.knowledge

import com.camarodiag.gen5.BuildConfig
import com.google.firebase.auth.FirebaseAuth
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** The build envelope hides the content key from source and casual inspection.
 * Both parts ship with the application; it is not protection against reverse
 * engineering. No server, Firebase callable or signing private key is involved. */
internal object BuildKnowledgeKey {
    fun open(expectedId:String,configuredId:String,wrapping:String,envelope:String):ByteArray {
        require(expectedId.matches(Regex("[a-f0-9]{32}")) && expectedId==configuredId)
        val wrap=KnowledgeReleaseVerifier.b64(wrapping,32)
        try {
            val sealed=KnowledgeReleaseVerifier.b64(envelope,60)
            try {
                val cipher=Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE,SecretKeySpec(wrap,"AES"),
                    GCMParameterSpec(128,sealed,0,12))
                cipher.updateAAD(configuredId.toByteArray(Charsets.UTF_8))
                return cipher.doFinal(sealed,12,48).also{require(it.size==32)}
            } finally {sealed.fill(0)}
        } finally {wrap.fill(0)}
    }
}

/** Existing account session only. Signed public metadata comes directly
 * from GitHub; the content key is generated into the application at build. */
internal class IndependentKnowledgeReleaseAccess(private val uid:String):KnowledgeReleaseAccess {
    override fun assertAccount() {
        check(FirebaseAuth.getInstance().currentUser?.uid==uid)
    }
    private fun read(url:String,limit:Int):ByteArray {
        assertAccount()
        val connection=URL(url).openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects=false
            connection.connectTimeout=10000;connection.readTimeout=15000
            connection.useCaches=false
            connection.setRequestProperty("Accept",if(url.startsWith("https://api.github.com/")) "application/vnd.github+json" else "application/octet-stream")
            require(connection.responseCode==200 && connection.contentLengthLong<=limit.toLong())
            val bytes=connection.inputStream.use{KnowledgeAssetDownload.readBounded(it,limit,::assertAccount)}
            require(connection.contentLengthLong==-1L || bytes.size.toLong()==connection.contentLengthLong)
            assertAccount()
            return bytes
        } finally {connection.disconnect()}
    }
    override fun readHead():KnowledgeRelease {
        assertAccount()
        val repository="Hellorheaven/CamaroDiag-Knowledge"
        val ref=JSONObject(read("https://api.github.com/repos/$repository/git/ref/heads/main",65536).toString(Charsets.UTF_8))
            .getJSONObject("object")
        val commit=ref.getString("sha")
        require(ref.getString("type")=="commit" && commit.matches(Regex("[a-f0-9]{40}")))
        val root="https://raw.githubusercontent.com/$repository/$commit/"
        val manifest=read(root+"manifest.json",65536)
        val signature=read(root+"manifest.sig",256).toString(Charsets.UTF_8).trim()
        val m=JSONObject(manifest.toString(Charsets.UTF_8))
        val artifact=m.getJSONObject("artifact")
        val head=KnowledgeReleaseVerifier.parseHead(mapOf(
            "commit" to commit,"sequence" to m.getLong("sequence"),
            "contentKeyId" to m.getString("content_key_id"),
            "manifestBase64" to Base64.getEncoder().encodeToString(manifest),
            "signature" to signature,"manifestSha256" to KnowledgeReleaseVerifier.hash(manifest),
            "artifactUrl" to root+"knowledge.enc","artifactSize" to artifact.getInt("size_bytes"),
            "artifactSha256" to artifact.getString("sha256")))
        assertAccount()
        return head
    }
    override fun readKey(head:KnowledgeRelease):ByteArray {
        assertAccount()
        val key=BuildKnowledgeKey.open(head.keyId,BuildConfig.KNOWLEDGE_KEY_ID,
            BuildConfig.KNOWLEDGE_KEY_WRAP,BuildConfig.KNOWLEDGE_KEY_ENVELOPE)
        try {assertAccount();return key} catch(e:Exception){key.fill(0);throw e}
    }
}
