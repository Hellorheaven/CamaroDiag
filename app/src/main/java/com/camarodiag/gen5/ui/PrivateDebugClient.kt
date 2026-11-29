package com.camarodiag.gen5.ui

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Base64
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.functions.FirebaseFunctions
import com.google.android.gms.tasks.Task
import com.camarodiag.gen5.auth.OwnerFunctionalTestPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.time.Instant
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal object PrivateDebugClient {
    private val target = mapOf("platform" to "android", "architecture" to "universal")
    private val functions get() = FirebaseFunctions.getInstance("europe-west1")

    private suspend fun <T> Task<T>.awaitPrivate(): T = suspendCancellableCoroutine { continuation ->
        addOnCompleteListener { task ->
            if (!continuation.isActive) return@addOnCompleteListener
            if (task.isSuccessful) continuation.resume(task.result)
            else continuation.resumeWithException(task.exception ?: IllegalStateException("Firebase request failed."))
        }
    }

    private fun sameUser(user: FirebaseUser) {
        check(FirebaseAuth.getInstance().currentUser === user && user.isEmailVerified)
    }

    private suspend fun owner(): FirebaseUser {
        val user = checkNotNull(FirebaseAuth.getInstance().currentUser)
        sameUser(user)
        val claims = user.getIdToken(true).awaitPrivate().claims
        sameUser(user)
        check(OwnerFunctionalTestPolicy.isAllowed(user.providerData.map { it.providerId }, claims))
        return user
    }

    private suspend fun call(name: String, fields: Map<String, Any>, user: FirebaseUser): Map<*, *> {
        sameUser(user)
        val response = functions.getHttpsCallable(name).call(fields).awaitPrivate().data
        sameUser(user)
        return response as? Map<*, *> ?: error("Malformed private Debug response.")
    }

    suspend fun latest(): PrivateDebugBuild? {
        val user = owner()
        return PrivateDebugPolicy.parse(call("getPrivateDebugBuild", target, user), Instant.now().epochSecond)
    }

    /** The package remains in private cache. No public GitHub or Storage URL is used. */
    suspend fun download(context: Context, selected: PrivateDebugBuild, progress: (Long) -> Unit): File =
        withContext(Dispatchers.IO) {
            val user = owner()
            check(PrivateDebugPolicy.parse(call("getPrivateDebugBuild", target, user), Instant.now().epochSecond) == selected)
            val dir = File(context.cacheDir, "camarodiag-install-apks")
            check(dir.isDirectory || dir.mkdirs())
            val file = File.createTempFile("private-debug-", ".apk", dir)
            try {
                val digest = MessageDigest.getInstance("SHA-256")
                var offset = 0L
                FileOutputStream(file).use { output ->
                    while (offset < selected.size) {
                        currentCoroutineContext().ensureActive()
                        sameUser(user)
                        check(selected.isCurrent())
                        val response = call("readPrivateDebugChunk", target + mapOf(
                            "commit" to selected.commit, "generation" to selected.generation,
                            "offset" to offset
                        ), user)
                        val encoded = PrivateDebugPolicy.chunk(response, selected, offset)
                        val bytes = Base64.decode(encoded, Base64.NO_WRAP)
                        val expected = minOf(PrivateDebugPolicy.CHUNK_BYTES.toLong(), selected.size - offset)
                        check(bytes.size.toLong() == expected)
                        digest.update(bytes)
                        output.write(bytes)
                        offset += bytes.size
                        withContext(Dispatchers.Main) { progress(offset) }
                    }
                    output.fd.sync()
                }
                val hash = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
                check(file.length() == selected.size && hash == selected.sha256)
                sameUser(user)
                check(PrivateDebugPolicy.parse(call("getPrivateDebugBuild", target, user), Instant.now().epochSecond) == selected)
                val pm = context.packageManager
                val info = pm.getPackageArchiveInfo(file.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
                    ?: error("Invalid Android APK.")
                check(info.packageName == "com.camarodiag.gen5.debug" && info.longVersionCode == selected.versionCode)
                check(!info.signingInfo?.apkContentsSigners.isNullOrEmpty())
                file
            } catch (e: Throwable) {
                file.delete()
                throw e
            }
        }

    /** Only a known signer can be installed via this app; first install with a different
     * debug signing key requires explicit export and independent owner verification. */
    fun signerMatches(context: Context, file: File, build: PrivateDebugBuild): Boolean {
        val pm = context.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val archive = pm.getPackageArchiveInfo(file.absolutePath, flags) ?: return false
        if (archive.packageName != "com.camarodiag.gen5.debug" || archive.longVersionCode != build.versionCode) return false
        val installed = if (Build.VERSION.SDK_INT >= 33) pm.getPackageInfo(context.packageName,
            PackageManager.PackageInfoFlags.of(flags.toLong()))
        else @Suppress("DEPRECATION") pm.getPackageInfo(context.packageName, flags)
        if (context.packageName.endsWith(".debug") && archive.longVersionCode <= installed.longVersionCode) return false
        val a = archive.signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet()
        val b = installed.signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet()
        return !a.isNullOrEmpty() && a == b
    }
}
