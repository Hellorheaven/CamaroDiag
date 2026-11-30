package com.camarodiag.gen5.ui

import android.content.Intent
import android.content.ActivityNotFoundException
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.net.toUri
import com.camarodiag.gen5.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import com.google.firebase.auth.FirebaseAuth
import com.camarodiag.gen5.auth.OwnerFunctionalTestPolicy

/**
 * Owner-only entry point. The parent navigates here only after the Firebase
 * ID-token claim "owner_functional_tests" has been verified by CamaroAuthGate.
 * GitHub Actions requires its OWN GitHub account session to download ZIP files.
 */
internal suspend fun currentDebugOwnerUid(): String? = suspendCancellableCoroutine { continuation ->
    val auth = FirebaseAuth.getInstance()
    val user = auth.currentUser
    if (user == null || !user.isEmailVerified) {
        continuation.resume(null)
    } else {
        user.getIdToken(true).addOnCompleteListener { task ->
            val allowed = task.isSuccessful && auth.currentUser === user && user.isEmailVerified &&
                OwnerFunctionalTestPolicy.isAllowed(
                    user.providerData.map { it.providerId }, task.result?.claims.orEmpty()
                )
            if (continuation.isActive) continuation.resume(if (allowed) user.uid else null)
        }
    }
}

/** A verified account and its generation must match at every asynchronous boundary. */
internal data class DebugOwnerSession(val uid: String?, val generation: Long = 0) {
    fun withAccount(nextUid: String?): DebugOwnerSession =
        if (uid == nextUid) this else DebugOwnerSession(nextUid, generation + 1)

    fun permits(current: DebugOwnerSession, verifiedUid: String?, liveUid: String?): Boolean =
        uid != null && this == current && verifiedUid == uid && liveUid == uid
}

@Composable
internal fun DebugDownloadsScreen() {
    val errorText = stringResource(R.string.debug_builds_error)
    val browserError = stringResource(R.string.debug_builds_no_browser)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val auth = remember { FirebaseAuth.getInstance() }
    var session by remember { mutableStateOf(DebugOwnerSession(auth.currentUser?.uid)) }
    var refreshRequest by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var opening by remember { mutableStateOf(false) }
    var importRequest by remember { mutableStateOf<Pair<DebugOwnerSession, DebugBuildArtifact>?>(null) }
    var pickingArchive by remember { mutableStateOf(false) }
    var installError by remember { mutableStateOf<String?>(null) }
    var listing by remember { mutableStateOf(DebugBuildListing()) }
    var error by remember { mutableStateOf<String?>(null) }
    var installJob by remember { mutableStateOf<Job?>(null) }
    val installProgress = remember { MutableStateFlow<DebugArchiveVerifier.Progress?>(null) }
    val progress by installProgress.collectAsState()
    var installing by remember { mutableStateOf(false) }

    // Do not retain a previous account's catalogue or pending download.
    DisposableEffect(auth) {
        val listener = FirebaseAuth.AuthStateListener { updated ->
            val next = session.withAccount(updated.currentUser?.uid)
            if (next != session) {
                installJob?.cancel()
                installProgress.value = null
                installing = false
                session = next
                listing = DebugBuildListing()
                error = null
                opening = false
                importRequest = null
                installError = null
                loading = true
            }
        }
        auth.addAuthStateListener(listener)
        onDispose { installJob?.cancel(); auth.removeAuthStateListener(listener) }
    }

    fun stillCurrent(captured: DebugOwnerSession, verifiedUid: String?): Boolean =
        captured.permits(session, verifiedUid, auth.currentUser?.uid)

    LaunchedEffect(session, refreshRequest) {
        val captured = session
        loading = true
        listing = DebugBuildListing()
        error = null
        try {
            check(stillCurrent(captured, currentDebugOwnerUid()))
            val fetched = DebugBuildCatalog.fetchLatest(DebugBuildPlatform.ANDROID)
            check(stillCurrent(captured, currentDebugOwnerUid()))
            listing = fetched
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            if (session == captured) {
                listing = DebugBuildListing()
                error = errorText
            }
        } finally {
            if (session == captured) loading = false
        }
    }

    fun openDownload(artifact: DebugBuildArtifact) {
        if (loading || opening || artifact !in listing.androidHistory) return
        val captured = session
        opening = true
        scope.launch {
            try {
                val owner = currentDebugOwnerUid()
                if (!stillCurrent(captured, owner) || artifact !in listing.androidHistory ||
                    !runCatching { java.time.Instant.parse(artifact.expiresAt).isAfter(java.time.Instant.now()) }.getOrDefault(false)) {
                    if (session == captured) {
                        listing = DebugBuildListing()
                        error = errorText
                    }
                    return@launch
                }
                // GitHub enforces its own download permissions. Never forward a Firebase token.
                context.startActivity(Intent(Intent.ACTION_VIEW, artifact.downloadPage().toUri()))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: ActivityNotFoundException) {
                if (session == captured) error = browserError
            } catch (_: SecurityException) {
                if (session == captured) error = browserError
            } catch (_: Exception) {
                if (session == captured) {
                    listing = DebugBuildListing()
                    error = errorText
                }
            } finally {
                if (session == captured) opening = false
            }
        }
    }

    val archivePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val request = importRequest
        importRequest = null
        pickingArchive = false
        if (uri != null && request != null) {
            val (captured, artifact) = request
            opening = true
            installing = true
            installProgress.value = null
            installJob = scope.launch {
                var staged: java.io.File? = null
                var launched = false
                try {
                    fun validArtifact(): Boolean = artifact in listing.androidHistory &&
                        runCatching { java.time.Instant.parse(artifact.expiresAt).isAfter(java.time.Instant.now()) }
                            .getOrDefault(false)
                    check(stillCurrent(captured, currentDebugOwnerUid()) && validArtifact())
                    val apk = DebugApkInstaller.stage(context, uri, artifact) { installProgress.value = it }
                    staged = apk
                    check(stillCurrent(captured, currentDebugOwnerUid()) && validArtifact())
                    DebugApkInstaller.launch(context, apk) {
                        stillCurrent(captured, currentDebugOwnerUid()) && validArtifact()
                    }
                    launched = true
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    if (session == captured) installError = context.getString(R.string.debug_builds_install_failed)
                } finally {
                    if (!launched) staged?.delete()
                    if (session == captured) {
                        opening = false
                        installing = false
                        installProgress.value = null
                        installJob = null
                    }
                }
            }
        }
    }

    fun importArchive(artifact: DebugBuildArtifact) {
        if (loading || opening || pickingArchive || artifact !in listing.androidHistory ||
            artifact.archiveSha256 == null) return
        val captured = session
        opening = true
        installError = null
        scope.launch {
            try {
                check(stillCurrent(captured, currentDebugOwnerUid()) &&
                    artifact in listing.androidHistory &&
                    java.time.Instant.parse(artifact.expiresAt).isAfter(java.time.Instant.now()))
                if (!context.packageManager.canRequestPackageInstalls()) {
                    context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        "package:${context.packageName}".toUri()))
                    installError = context.getString(R.string.debug_builds_install_permission)
                } else {
                    importRequest = captured to artifact
                    pickingArchive = true
                    archivePicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                importRequest = null
                pickingArchive = false
                if (session == captured) installError = context.getString(R.string.debug_builds_install_failed)
            } finally {
                if (session == captured) opening = false
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.debug_builds_title), style = MaterialTheme.typography.titleLarge)
        OutlinedButton(onClick = { refreshRequest++ }, enabled = !loading && !opening && !pickingArchive) {
            Text(stringResource(R.string.debug_builds_refresh))
        }
        if (loading) CircularProgressIndicator()
        if (installing) {
            CircularProgressIndicator()
            val current = progress
            Text(if (current == null) stringResource(R.string.debug_install_preparing)
                else stringResource(if (current.phase == DebugArchiveVerifier.Phase.ARCHIVE)
                    R.string.debug_install_verifying_bytes else R.string.debug_install_extracting_bytes,
                    current.bytes / 1024L), style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(onClick = { installJob?.cancel() }, enabled = installJob?.isActive == true) {
                Text(stringResource(R.string.debug_install_cancel))
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        installError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (!loading && error == null) {
            if (!listing.scanComplete) {
                Text(stringResource(R.string.debug_builds_scan_incomplete),
                    style = MaterialTheme.typography.bodySmall)
            }
            if (listing.androidHistory.isEmpty()) {
                if (listing.scanComplete) {
                    Text(stringResource(R.string.debug_builds_unavailable))
                }
            } else {
                Text(stringResource(R.string.debug_builds_intro),
                    style = MaterialTheme.typography.bodySmall)
                listing.androidHistory.forEach { artifact ->
                    androidx.compose.runtime.key(artifact.id) {
                        DebugArtifactCard(
                            title = stringResource(R.string.tab_debug_builds),
                            description = stringResource(R.string.debug_builds_android_archive),
                            artifact = artifact,
                            enabled = !opening && !pickingArchive,
                            onOpen = { openDownload(it) },
                            onInstall = { importArchive(it) }
                        )
                    }
                }
            }
        }
        Text(stringResource(R.string.debug_builds_caution), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun DebugArtifactCard(
    title: String,
    description: String,
    artifact: DebugBuildArtifact,
    enabled: Boolean,
    onOpen: (DebugBuildArtifact) -> Unit,
    onInstall: (DebugBuildArtifact) -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(description, style = MaterialTheme.typography.bodySmall)
            Text(
                stringResource(R.string.debug_builds_commit, artifact.headSha.take(12)),
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                stringResource(R.string.debug_builds_created) + ": " + artifact.createdAt,
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                stringResource(R.string.debug_builds_expires) + ": " + artifact.expiresAt,
                style = MaterialTheme.typography.bodySmall
            )
            Button(onClick = { onOpen(artifact) }, enabled = enabled) {
                Text(stringResource(R.string.debug_builds_download))
            }
            if (artifact.archiveSha256 != null) {
                OutlinedButton(onClick = { onInstall(artifact) }, enabled = enabled) {
                    Text(stringResource(R.string.debug_builds_install_archive))
                }
            } else {
                Text(stringResource(R.string.debug_builds_digest_missing),
                    style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
