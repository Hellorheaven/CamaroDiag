package com.camarodiag.gen5.ui

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

/** Debug is a separate application ID; never install a release APK through this path. */
internal object DebugApkInstaller {
    const val DEBUG_PACKAGE = "com.camarodiag.gen5.debug"

    @Suppress("DEPRECATION")
    private fun installedDebug(context: Context) = try {
        val manager = context.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        if (Build.VERSION.SDK_INT >= 33) {
            manager.getPackageInfo(DEBUG_PACKAGE, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else manager.getPackageInfo(DEBUG_PACKAGE, flags)
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }

    @Suppress("DEPRECATION")
    private fun verifyApk(context: Context, apk: File) {
        val archive = context.packageManager.getPackageArchiveInfo(
            apk.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES
        ) ?: error("Invalid APK")
        val signers = archive.signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet().orEmpty()
        val installed = installedDebug(context)
        val previous = installed?.signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet().orEmpty()
        check(DebugInstallPolicy.accepts(
            packageName = archive.packageName,
            debuggable = (archive.applicationInfo?.flags ?: 0) and ApplicationInfo.FLAG_DEBUGGABLE != 0,
            version = archive.longVersionCode,
            signers = signers,
            installedVersion = installed?.longVersionCode,
            installedSigners = previous
        )) { "Incompatible Debug APK, version or signer" }
    }

    // Only our own transient files may be removed. Release installer files
    // and newly handed-off APKs must survive system installer activity.
    private const val STALE_MILLIS = 24L * 60 * 60 * 1000
    private fun cleanup(directory: File, now: Long) {
        directory.listFiles()?.forEach { file ->
            if (file.isFile && file.canonicalFile.parentFile == directory.canonicalFile &&
                DebugInstallPolicy.isStaleTemporary(file.name, file.lastModified(), now, STALE_MILLIS)) {
                file.delete()
            }
        }
    }

    suspend fun stage(context: Context, uri: Uri, artifact: DebugBuildArtifact,
                      onProgress: (DebugArchiveVerifier.Progress) -> Unit = {}): File {
        // The outer finally also covers cancellation at the dispatcher handoff:
        // withContext can discard a completed result before returning to Main.
        val pending = java.util.concurrent.atomic.AtomicReference<File?>()
        try {
            val result = stageOnIo(context, uri, artifact, pending, onProgress)
            pending.set(null)
            return result
        } finally {
            pending.getAndSet(null)?.delete()
        }
    }

    private suspend fun stageOnIo(context: Context, uri: Uri, artifact: DebugBuildArtifact,
                                  pending: java.util.concurrent.atomic.AtomicReference<File?>,
                                  onProgress: (DebugArchiveVerifier.Progress) -> Unit): File =
        withContext(Dispatchers.IO) {
            val operation = currentCoroutineContext()
            operation.ensureActive()
            val digest = requireNotNull(artifact.archiveSha256) { "No official artifact digest" }
            require(uri.scheme == "content")
            val directory = File(context.cacheDir, "camarodiag-install-apks")
            check(directory.isDirectory || directory.mkdirs()) { "No private installer cache" }
            cleanup(directory, System.currentTimeMillis())
            cleanup(context.cacheDir, System.currentTimeMillis())
            val apk = File.createTempFile("debug-", ".apk", directory)
            pending.set(apk)
            try {
                val scratch = File.createTempFile("debug-", ".zip", context.cacheDir)
                try {
                    context.contentResolver.openInputStream(uri).use { source ->
                        requireNotNull(source) { "Cannot open Debug archive" }
                        DebugArchiveVerifier.extract(source, digest, scratch, apk) { progress ->
                            operation.ensureActive()
                            onProgress(progress)
                        }
                    }
                } finally {
                    scratch.delete()
                }
                operation.ensureActive()
                verifyApk(context, apk)
                operation.ensureActive()
                apk
            } catch (failure: Throwable) {
                apk.delete()
                throw failure
            }
        }

    /** Recheck package compatibility on IO, then reauthorize the owner on Main
     * immediately before handing the verified private file to Android. */
    suspend fun launch(context: Context, apk: File, authorize: suspend () -> Boolean) {
        check(context.packageManager.canRequestPackageInstalls()) { "Install permission not granted" }
        val directory = File(context.cacheDir, "camarodiag-install-apks").canonicalFile
        check(apk.isFile && apk.canonicalFile.parentFile == directory)
        withContext(Dispatchers.IO) { verifyApk(context, apk) }
        check(authorize()) { "Debug owner authorization lost" }
        check(context.packageManager.canRequestPackageInstalls() && apk.isFile) { "Installer unavailable" }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        context.startActivity(Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** Pure policy: a first install trusts the previously verified official archive;
 * an update additionally requires the exact existing signing certificate set. */
internal object DebugInstallPolicy {
    fun isStaleTemporary(name: String, modified: Long, now: Long, retention: Long): Boolean =
        name.matches(Regex("debug-[0-9]+\\.(apk|zip)")) &&
            modified > 0 && now >= modified && retention > 0 && now - modified >= retention


    fun accepts(packageName: String?, debuggable: Boolean, version: Long, signers: Set<String>,
                installedVersion: Long?, installedSigners: Set<String>): Boolean =
        packageName == DebugApkInstaller.DEBUG_PACKAGE && debuggable && version > 0 &&
            signers.isNotEmpty() &&
            (if (installedVersion == null) installedSigners.isEmpty()
             else installedVersion > 0 && version >= installedVersion &&
                 installedSigners.isNotEmpty() && signers == installedSigners)
}
