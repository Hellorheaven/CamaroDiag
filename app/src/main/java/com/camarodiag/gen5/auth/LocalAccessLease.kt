package com.camarodiag.gen5.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Previously verified LOCAL permissions only. Never used as a Firebase
 * credential, for payments, remote account changes or first firmware flash.
 * Offline revocation cannot be observed: the existing seven-day grace is
 * measured from the original server evidence, never from a cached read.
 */
internal data class LocalAccessLease(
    val uid: String,
    val email: String,
    val roleCheckedAt: Long,
    val owner: Boolean,
    val administrator: Boolean,
    val licenseCheckedAt: Long = 0L,
    val licensed: Boolean = false,
    val licenseSource: String? = null
) {
    fun matches(uid: String, email: String?, now: Long): Boolean =
        this.uid == uid && email != null && this.email == LicenseAccessPolicy.normalizeEmail(email) &&
            OfflineSessionPolicy.allowsOfflineAccess(roleCheckedAt, now)

    fun verifiedLicense(now: Long): Boolean =
        OfflineSessionPolicy.allowsOfflineAccess(licenseCheckedAt, now)

    fun level(now: Long, licensingEnabled: Boolean): LicenseLevel =
        when {
            owner -> LicenseLevel.OWNER
            !licensingEnabled -> LicenseLevel.PREMIUM
            licensed && verifiedLicense(now) -> LicenseLevel.PREMIUM
            else -> LicenseLevel.FREE
        }

    fun withLicense(confirmed: Boolean, source: String?, checkedAt: Long): LocalAccessLease =
        copy(licenseCheckedAt = checkedAt, licensed = confirmed, licenseSource = source)

    fun withRole(checkedAt: Long, owner: Boolean, administrator: Boolean): LocalAccessLease =
        copy(roleCheckedAt = checkedAt, owner = owner, administrator = administrator)
}

/** The device Keystore authenticates/encrypts the cache; no editable role flag
 * or token is stored in preferences. Compromised devices are not a trust boundary.
 * Errors fail closed, allowing the ordinary SDK token path to continue.
 */
internal class LocalAccessLeaseStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        "camarodiag_local_access_v1", Context.MODE_PRIVATE)

    private fun key(create: Boolean): SecretKey? {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        if (!create) return null
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true).build())
            generateKey()
        }
    }

    @Synchronized fun read(uid: String, email: String?, now: Long = System.currentTimeMillis()): LocalAccessLease? =
        runCatching {
            val encoded = prefs.getString("lease_$uid", null) ?: return null
            if (encoded.length > 8192) return null
            val blob = Base64.decode(encoded, Base64.NO_WRAP)
            if (blob.size !in 29..4096) return null
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(false) ?: return null,
                GCMParameterSpec(128, blob.copyOfRange(0,12)))
            cipher.updateAAD(uid.toByteArray(Charsets.UTF_8))
            val json = JSONObject(String(cipher.doFinal(blob.copyOfRange(12,blob.size)), Charsets.UTF_8))
            if (json.getInt("version") != 1) return null
            LocalAccessLease(json.getString("uid"),json.getString("email"),json.getLong("roleAt"),
                json.getBoolean("owner"),json.getBoolean("admin"),json.getLong("licenseAt"),
                json.getBoolean("licensed"),if(json.isNull("source"))null else json.getString("source"))
                .takeIf { it.matches(uid,email,now) }
        }.getOrNull()

    @Synchronized fun write(lease: LocalAccessLease): Boolean = runCatching {
        if (!lease.matches(lease.uid,lease.email,System.currentTimeMillis())) return false
        val json = JSONObject().put("version",1).put("uid",lease.uid).put("email",lease.email)
            .put("roleAt",lease.roleCheckedAt).put("owner",lease.owner).put("admin",lease.administrator)
            .put("licenseAt",lease.licenseCheckedAt).put("licensed",lease.licensed)
            .put("source",lease.licenseSource ?: JSONObject.NULL)
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,key(true) ?: return false)
        if(cipher.iv.size!=12)return false
        cipher.updateAAD(lease.uid.toByteArray(Charsets.UTF_8))
        val encrypted=cipher.iv+cipher.doFinal(json.toString().toByteArray(Charsets.UTF_8))
        prefs.edit().putString("lease_${lease.uid}",Base64.encodeToString(encrypted,Base64.NO_WRAP)).commit()
    }.getOrDefault(false)

    @Synchronized fun clear(uid: String) {
        prefs.edit().remove("lease_$uid").commit()
    }

    companion object {
        private const val KEY_ALIAS="camarodiag_local_access_v1"
    }
}
