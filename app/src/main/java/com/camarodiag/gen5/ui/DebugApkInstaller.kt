package com.camarodiag.gen5.ui

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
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
        check(archive.packageName == DEBUG_PACKAGE) { "Wrong Debug application ID" }
        check(archive.longVersionCode > 0) { "Invalid Debug version" }
        check(archive.applicationInfo?.flags?.and(ApplicationInfo.FLAG_DEBUGGABLE) != null &&
            archive.applicationInfo?.flags?.and(ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            "APK is not debuggable"
        }
        val signers = archive.signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet()
        check(!signers.isNullOrEmpty()) { "No APK signer" }
        installedDebug(context)?.let { installed ->
            val previous = installed.signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet()
            check(!previous.isNullOrEmpty() && previous == signers) { "Incompatible Debug signature" }
            check(archive.longVersionCode >= installed.longVersionCode) { "Debug downgrade refused" }
        }
    }

    suspend fun stage(context: Context, uri: Uri, artifact: DebugBuildArtifact): File =
        withContext(Dispatchers.IO) {
            val digest = requireNotNull(artifact.archiveSha256) { "No official artifact digest" }
            require(uri.scheme == "content")
            val directory = File(context.cacheDir, "camarodiag-install-apks")
            check(directory.isDirectory || directory.mkdirs()) { "No private installer cache" }
            val apk = File.createTempFile("debug-", ".apk", directory)
            try {
                val scratch = File.createTempFile("debug-", ".zip", context.cacheDir)
                try {
                    context.contentResolver.openInputStream(uri).use { source ->
                        requireNotNull(source) { "Cannot open Debug archive" }
                        DebugArchiveVerifier.extract(source, digest, scratch, apk)
                    }
                } finally {
                    scratch.delete()
                }
                verifyApk(context, apk)
                apk
            } catch (failure: Throwable) {
                apk.delete()
                throw failure
            }
        }

    /** Android's system installer still asks the user and enforces signature compatibility. */
    fun launch(context: Context, apk: File) {
        check(context.packageManager.canRequestPackageInstalls()) { "Install permission not granted" }
        val directory = File(context.cacheDir, "camarodiag-install-apks").canonicalFile
        check(apk.isFile && apk.canonicalFile.parentFile == directory)
        verifyApk(context, apk)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        context.startActivity(Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
