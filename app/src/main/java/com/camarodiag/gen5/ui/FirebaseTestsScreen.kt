package com.camarodiag.gen5.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.camarodiag.gen5.auth.*
import com.google.android.gms.tasks.Task
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import java.util.concurrent.TimeUnit

private suspend fun <T> Task<T>.awaitProbe(): T = suspendCancellableCoroutine { continuation ->
    addOnCompleteListener { task ->
        if (continuation.isActive) {
            when {
                task.isCanceled -> continuation.cancel()
                task.isSuccessful -> continuation.resume(task.result)
                else -> continuation.resumeWithException(task.exception ?: IllegalStateException("Firebase task failed"))
            }
        }
    }
}

private fun probeError(error: Throwable): String = when (error) {
    is FirebaseFunctionsException -> error.code.name
    is FirebaseNetworkException -> "NETWORK"
    else -> "UNKNOWN"
}

/** No automatic calls on navigation. Closing this screen or changing profile
 * cancels the local sequence; no later request may use a different account. */
@Composable
internal fun FirebaseTestsScreen(accountUid: String?, canRun: (String) -> Boolean) {
    val context = LocalContext.current
    val french = LocalConfiguration.current.locales[0].language == "fr"
    val auth = remember { FirebaseAuth.getInstance() }
    val project = remember { FirebaseApp.getInstance().options.projectId ?: "?" }
    val functions = remember { FirebaseFunctions.getInstance("europe-west1") }
    val scope = rememberCoroutineScope()
    val currentCanRun by rememberUpdatedState(canRun)
    var results by remember(accountUid) { mutableStateOf<Map<FirebaseProbe,FirebaseProbeResult>>(emptyMap()) }
    var running by remember(accountUid) { mutableStateOf(false) }
    var job by remember(accountUid) { mutableStateOf<Job?>(null) }
    var copied by remember(accountUid) { mutableStateOf(false) }
    fun statusText(status: FirebaseProbeStatus): String = when(status) {
        FirebaseProbeStatus.PASS -> if(french) "RÉUSSI" else "PASSED"
        FirebaseProbeStatus.FAIL -> if(french) "ÉCHEC" else "FAILED"
        FirebaseProbeStatus.EXPECTED_DENIAL -> if(french) "REFUS ATTENDU" else "EXPECTED DENIAL"
        FirebaseProbeStatus.SKIPPED -> if(french) "NON TESTÉ" else "NOT TESTED"
    }
    fun summary(): String = buildString {
        appendLine("Firebase — $project / europe-west1")
        for (probe in FirebaseProbe.entries) {
            val result = results[probe]
            appendLine(probe.endpoint + ": " + (result?.let { statusText(it.status) } ?: "—"))
            if (result != null) appendLine((if (french) result.detailFr else result.detailEn) +
                (result.code?.let { " [$it]" } ?: "") + (result.elapsedMs?.let { " — ${it} ms" } ?: ""))
        }
    }
    fun start(selected: Set<FirebaseProbe>) {
        val user = auth.currentUser ?: return
        if (running || accountUid != user.uid || !currentCanRun(user.uid)) return
        results = emptyMap()
        copied = false
        running = true
        job = scope.launch {
            fun current() = auth.currentUser === user && accountUid == user.uid && currentCanRun(user.uid)
            fun publish(row: FirebaseProbeResult) {
                if (current()) results = results + (row.probe to row)
            }
            fun skipRemaining() {
                val required = selected + (if (FirebaseProbe.LICENSE in selected)
                    setOf(FirebaseProbe.GET_ACCOUNT) else emptySet())
                for (probe in required.filter { it != FirebaseProbe.AUTH && it !in results }) {
                    publish(FirebaseProbePolicy.skipped(probe,"Authentification propriétaire non confirmée.",
                        "Owner authentication not confirmed."))
                }
            }
            val started = SystemClock.elapsedRealtime()
            try {
                val token = withTimeout(15_000L) { user.getIdToken(true).awaitProbe() }
                if (!current()) return@launch
                val identity = FirebaseProbePolicy.identity(user.uid,user.email,token.claims,
                    user.providerData.map { it.providerId }, token.expirationTimestamp,
                    System.currentTimeMillis()/1000L)
                publish(FirebaseProbeResult(FirebaseProbe.AUTH,
                    if (identity != null) FirebaseProbeStatus.PASS else FirebaseProbeStatus.FAIL,
                    if (identity != null) "Jeton actualisé, rôle administrateur/propriétaire confirmé."
                    else "Jeton expiré, e-mail ou rôle non confirmé.",
                    if (identity != null) "Refreshed token confirms administrator/owner role."
                    else "Expired token, email or role not confirmed.",
                    elapsedMs=SystemClock.elapsedRealtime()-started))
                if (identity == null) { skipRemaining(); return@launch }
                FirebaseProbePolicy.run(identity, ::current, { probe, payload ->
                    try {
                        val response = withTimeout(25_000L) {
                            functions.getHttpsCallable(probe.endpoint)
                                .withTimeout(20L,TimeUnit.SECONDS).call(payload).awaitProbe()
                        }
                        FirebaseProbeReply(data=response.data)
                    } catch (_: kotlinx.coroutines.TimeoutCancellationException) {
                        FirebaseProbeReply(errorCode="DEADLINE_EXCEEDED")
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        FirebaseProbeReply(errorCode=probeError(error))
                    }
                }, SystemClock::elapsedRealtime, ::publish, selected)
            } catch (timeout: kotlinx.coroutines.TimeoutCancellationException) {
                publish(FirebaseProbeResult(FirebaseProbe.AUTH,FirebaseProbeStatus.FAIL,
                    "Délai de validation dépassé.","Authentication timed out.","DEADLINE_EXCEEDED"))
                skipRemaining()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                publish(FirebaseProbeResult(FirebaseProbe.AUTH,FirebaseProbeStatus.FAIL,
                    "Impossible de vérifier la session Firebase.","Could not verify Firebase session.",probeError(error)))
                skipRemaining()
            } finally {
                running = false
            }
        }
    }
    LazyColumn(verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item {
            Text(if(french) "Tests Firebase" else "Firebase tests",style=MaterialTheme.typography.titleLarge)
            Text("$project • europe-west1",style=MaterialTheme.typography.bodyMedium)
            Text(if(french)
                "Appels réels au serveur depuis ce téléphone. Internet nécessaire, OBD inutile. Aucun compte cible ni action de modification envoyé ; la vérification de licence est précédée d’un contrôle du rôle réel."
                else "Live server calls from this phone. Internet required, OBD not needed. No mutation action or target account sent; license lookup is preceded by a real-role check.",
                style=MaterialTheme.typography.bodySmall)
            Text(if(french)
                "Lancez tous les tests ou un seul service. Chaque lancement produit un nouveau rapport. Un succès confirme le comportement observé, pas la version déployée. Le test de modification vérifie seulement le refus d'une requête vide."
                else "Run all tests or one service. Each run produces a new report. A pass confirms observed behavior, not the deployed revision. The update test checks only rejection of an empty request.",
                style=MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(8.dp))
            Button(onClick={ start(FirebaseProbe.entries.toSet()) },enabled=!running && accountUid?.let(currentCanRun)==true,
                modifier=Modifier.fillMaxWidth()) {
                Text(if(french) "Tester toutes les fonctions Firebase" else "Test all Firebase functions")
            }
            if(running) {
                LinearProgressIndicator(modifier=Modifier.fillMaxWidth())
                OutlinedButton(onClick={ job?.cancel() },modifier=Modifier.fillMaxWidth()) {
                    Text(if(french) "Arrêter les prochains appels" else "Stop subsequent calls")
                }
            }
            if(results.isNotEmpty() && !running) {
                OutlinedButton(onClick={
                    val clipboard=context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("Firebase tests",summary()))
                    copied=true
                },modifier=Modifier.fillMaxWidth()) {
                    Text(if(copied) (if(french) "Rapport copié" else "Report copied")
                        else (if(french) "Copier le rapport (sans données personnelles)" else "Copy report (no personal data)"))
                }
            }
        }
        items(FirebaseProbe.entries,key={it.name}) { probe ->
            val result=results[probe]
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
                        Text(probe.endpoint,modifier=Modifier.weight(1f),style=MaterialTheme.typography.titleSmall)
                        TextButton(onClick={ start(setOf(probe)) },
                            enabled=!running && accountUid?.let(currentCanRun)==true) {
                            Text(if(french) "Tester" else "Test")
                        }
                    }
                    Text(result?.let { statusText(it.status) } ?: (if(french) "NON TESTÉ" else "NOT TESTED"),
                        color=if(result?.status==FirebaseProbeStatus.FAIL) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurface)
                    if(result!=null) {
                        Text(if(french) result.detailFr else result.detailEn,style=MaterialTheme.typography.bodySmall)
                        Text(listOfNotNull(result.code,result.elapsedMs?.let { "${it} ms" }).joinToString(" • "),
                            style=MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}
