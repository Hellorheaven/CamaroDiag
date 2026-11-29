package com.camarodiag.gen5.ui

import android.content.Intent
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.camarodiag.gen5.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant

/** Private callable-only distribution. Never falls back to public Actions artifacts. */
@Composable
internal fun DebugDownloadsScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val failure = stringResource(R.string.private_debug_error)
    val saved = stringResource(R.string.private_debug_saved)
    var loading by remember { mutableStateOf(false) }
    var build by remember { mutableStateOf<PrivateDebugBuild?>(null) }
    var file by remember { mutableStateOf<File?>(null) }
    var progress by remember { mutableLongStateOf(0L) }
    var message by remember { mutableStateOf<String?>(null) }
    var signerKnown by remember { mutableStateOf(false) }
    val latestFile by rememberUpdatedState(file)
    DisposableEffect(Unit) { onDispose { latestFile?.delete() } }

    suspend fun refresh() {
        loading = true
        file?.delete()
        file = null
        build = null
        signerKnown = false
        progress = 0
        message = null
        try { build = PrivateDebugClient.latest() }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { message = failure }
        finally { loading = false }
    }
    LaunchedEffect(Unit) { refresh() }

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.android.package-archive")) { uri ->
        val current = build
        val cached = file
        if (uri != null && current != null && cached != null) {
            scope.launch {
                loading = true
                try {
                    check(PrivateDebugClient.latest() == current)
                    withContext(Dispatchers.IO) {
                        val output = checkNotNull(context.contentResolver.openOutputStream(uri, "w"))
                        output.use { dest -> cached.inputStream().use { src -> src.copyTo(dest) } }
                    }
                    message = saved
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { message = failure }
                finally { loading = false }
            }
        }
    }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.debug_builds_title), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.private_debug_intro))
            OutlinedButton(onClick = { scope.launch { refresh() } }, enabled = !loading) {
                Text(stringResource(R.string.debug_builds_refresh))
            }
            val selected = build
            if (selected == null && !loading) Text(stringResource(R.string.debug_builds_unavailable))
            if (selected != null) {
                Text(stringResource(R.string.about_version, selected.version))
                Text("Commit: " + selected.commit.take(12))
                Text(stringResource(R.string.debug_builds_expires) + ": " + Instant.ofEpochSecond(selected.expiresAt))
                Button(enabled = !loading, onClick = {
                    scope.launch {
                        loading = true; progress = 0; message = null
                        file?.delete(); file = null; signerKnown = false
                        try {
                            val staged = PrivateDebugClient.download(context, selected) { progress = it }
                            file = staged
                            signerKnown = PrivateDebugClient.signerMatches(context, staged, selected)
                        } catch (cancelled: CancellationException) { throw cancelled }
                        catch (_: Exception) { file?.delete(); file = null; message = failure }
                        finally { loading = false }
                    }
                }) { Text(stringResource(R.string.private_debug_download)) }
                if (loading) LinearProgressIndicator(progress = { (progress.toDouble() / selected.size).toFloat().coerceIn(0f, 1f) })
                if (file != null) {
                    Text(stringResource(if (signerKnown) R.string.private_debug_verified else R.string.private_debug_unknown_signer))
                    OutlinedButton(enabled = !loading, onClick = { export.launch("CamaroDiag-debug-${selected.version}.apk") }) {
                        Text(stringResource(R.string.private_debug_export))
                    }
                    if (signerKnown) Button(enabled = !loading, onClick = {
                        scope.launch {
                            loading = true
                            try {
                                val cached = checkNotNull(file)
                                check(PrivateDebugClient.latest() == selected && PrivateDebugClient.signerMatches(context, cached, selected))
                                if (!context.packageManager.canRequestPackageInstalls()) {
                                    context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri()))
                                } else {
                                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", cached)
                                    context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                                }
                            } catch (cancelled: CancellationException) { throw cancelled }
                            catch (_: Exception) { message = failure }
                            finally { loading = false }
                        }
                    }) { Text(stringResource(R.string.private_debug_install)) }
                }
            }
            message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}
