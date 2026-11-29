package com.camarodiag.gen5.ui

import android.content.Intent
import android.content.ActivityNotFoundException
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
private suspend fun hasCurrentDebugOwner(): Boolean = suspendCancellableCoroutine { continuation ->
    val auth = FirebaseAuth.getInstance()
    val user = auth.currentUser
    if (user == null || !user.isEmailVerified) {
        continuation.resume(false)
    } else {
        user.getIdToken(true).addOnCompleteListener { task ->
            val allowed = task.isSuccessful && auth.currentUser === user &&
                OwnerFunctionalTestPolicy.isAllowed(
                    user.providerData.map { it.providerId }, task.result?.claims.orEmpty()
                )
            if (continuation.isActive) continuation.resume(allowed)
        }
    }
}

@Composable
internal fun DebugDownloadsScreen() {
    val errorText = stringResource(R.string.debug_builds_error)
    val browserError = stringResource(R.string.debug_builds_no_browser)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var listing by remember { mutableStateOf(DebugBuildListing()) }
    var error by remember { mutableStateOf<String?>(null) }

    suspend fun refresh() {
        loading = true
        error = null
        try {
            check(hasCurrentDebugOwner())
            val fetched = DebugBuildCatalog.fetchLatest(DebugBuildPlatform.ANDROID)
            check(hasCurrentDebugOwner())
            listing = fetched
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            listing = DebugBuildListing()
            error = errorText
        } finally {
            loading = false
        }
    }

    LaunchedEffect(Unit) { refresh() }

    fun openDownload(artifact: DebugBuildArtifact) = scope.launch {
        if (!hasCurrentDebugOwner() || listing.android != artifact ||
            !runCatching { java.time.Instant.parse(artifact.expiresAt).isAfter(java.time.Instant.now()) }.getOrDefault(false)) {
            listing = DebugBuildListing()
            error = errorText
            return@launch
        }
        // The selected link is constructed from validated numeric GitHub IDs;
        // never accept an arbitrary URL from remote JSON.
        try {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, artifact.downloadPage().toUri())
            )
        } catch (_: ActivityNotFoundException) {
            error = browserError
        } catch (_: SecurityException) {
            error = browserError
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.debug_builds_title), style = MaterialTheme.typography.titleLarge)
        OutlinedButton(onClick = { scope.launch { refresh() } }, enabled = !loading) {
            Text(stringResource(R.string.debug_builds_refresh))
        }
        if (loading) CircularProgressIndicator()
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        DebugArtifactCard(
            title = stringResource(R.string.tab_debug_builds),
            description = stringResource(R.string.debug_builds_android_archive),
            artifact = listing.android,
            enabled = !loading,
            onOpen = { openDownload(it) }
        )
        Text(stringResource(R.string.debug_builds_caution), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun DebugArtifactCard(
    title: String,
    description: String,
    artifact: DebugBuildArtifact?,
    enabled: Boolean,
    onOpen: (DebugBuildArtifact) -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(description, style = MaterialTheme.typography.bodySmall)
            if (artifact == null) {
                Text(
                    stringResource(R.string.debug_builds_unavailable),
                    style = MaterialTheme.typography.bodyMedium
                )
            } else {
                Text(
                    "Commit: " + artifact.headSha.take(12) +
                        " · " + stringResource(R.string.debug_builds_created) + ": " + artifact.createdAt,
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    stringResource(R.string.debug_builds_expires) + ": " + artifact.expiresAt,
                    style = MaterialTheme.typography.bodySmall
                )
                Button(onClick = { onOpen(artifact) }, enabled = enabled) {
                    Text(
                        stringResource(R.string.debug_builds_download)
                    )
                }
            }
        }
    }
}
