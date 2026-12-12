package com.camarodiag.gen5.knowledge

import android.content.Context
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import com.google.firebase.auth.FirebaseAuth
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Owner-only private manual imports. Caller checks real account entitlement
 * before invoking. No network or public export; separate from signed releases.
 */
internal class PrivateKnowledgeStore(context: Context, private val uid: String) {
    // Serialize across instances, including concurrent account deletion and activity recreation.
    private companion object { val LOCK = Any() }
    private fun requireAccount() { check(FirebaseAuth.getInstance().currentUser?.uid == uid) }
    private val app = context.applicationContext
    private val accountHash = MessageDigest.getInstance("SHA-256")
        .digest(uid.also { require(it.isNotBlank()) }.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }
    private val alias = "camarodiag.private.knowledge.v1." + accountHash
    private val file = AtomicFile(File(app.noBackupFilesDir, "knowledge-" + accountHash + ".enc"))
    private val aad = ("camarodiag-private-import-v1:" + accountHash).toByteArray(Charsets.UTF_8)
    private fun key(create: Boolean): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias,null) as? SecretKey)?.let { return it }
        check(create) { "Private knowledge key unavailable" }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true).build())
            generateKey()
        }
    }
    private fun bounded(input: InputStream, limit: Int): ByteArray = input.use {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        try {
            var total = 0
            while (true) {
                val n = it.read(buffer)
                if (n < 0) break
                if (n == 0) continue
                total += n
                require(total <= limit)
                output.write(buffer,0,n)
            }
            output.toByteArray()
        } finally { buffer.fill(0) }
    }
    /** Validate before replacing an older working import. Source file remains the user's responsibility. */
    fun importDocument(uri: Uri): KnowledgeCorpus = synchronized(LOCK) {
        requireAccount()
        require(uri.scheme == "content")
        val bytes = bounded(app.contentResolver.openInputStream(uri) ?: error("No document"),KnowledgeParser.MAX_BYTES)
        try {
            val parsed = KnowledgeParser.parse(bytes)
            requireAccount()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE,key(true))
            cipher.updateAAD(aad)
            val nonce = cipher.iv
            require(nonce.size == 12)
            val encrypted = cipher.doFinal(bytes)
            requireAccount()
            val stream = file.startWrite()
            try {
                stream.write(1)
                stream.write(nonce)
                stream.write(encrypted)
                file.finishWrite(stream)
            } catch (e: Exception) {
                file.failWrite(stream)
                throw e
            } finally { encrypted.fill(0) }
            parsed.copy(community=emptyList())
        } finally { bytes.fill(0) }
    }
    fun load(): KnowledgeCorpus? = synchronized(LOCK) {
        requireAccount()
        val stored = try { bounded(file.openRead(),KnowledgeParser.MAX_BYTES + 29) }
            catch (_: java.io.FileNotFoundException) { return@synchronized null }
        require(stored.size > 29 && stored[0] == 1.toByte())
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,key(false),GCMParameterSpec(128,stored.copyOfRange(1,13)))
        cipher.updateAAD(aad)
        val clear = cipher.doFinal(stored,13,stored.size-13)
        try { KnowledgeParser.parse(clear).copy(community=emptyList()).also { requireAccount() } } finally { clear.fill(0);stored.fill(0) }
    }
    // Remote account deletion also calls this after invalidating the session.
    fun deleteManual() = synchronized(LOCK) {
        file.delete()
        KeyStore.getInstance("AndroidKeyStore").apply { load(null); deleteEntry(alias) }
    }
    fun delete() {
        deleteManual()
        RemoteKnowledgeStore(app,uid).delete()
    }
}
