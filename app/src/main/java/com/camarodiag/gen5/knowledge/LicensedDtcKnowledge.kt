package com.camarodiag.gen5.knowledge

import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import android.content.Context
import androidx.compose.ui.platform.LocalContext
import com.camarodiag.gen5.auth.AccountAccessSnapshot
import com.camarodiag.gen5.auth.AccountSimulationProfile
import com.camarodiag.gen5.auth.DtcDetailAccessPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Only the signed distribution's structured DTC records are exposed here.
 * Owner manual imports and the rest of the corpus never enter this view. */
internal object LicensedDtcKnowledgePolicy {
    private val id = Regex("""dtc-detail\.v1\.[a-z0-9]+\.\d{4}\.[pbcu][0-3][0-9a-f]{3}\.(explanation|monitor)""")
    fun permits(access: AccountAccessSnapshot, uid: String): Boolean =
        uid.isNotBlank() && access.uid == uid && DtcDetailAccessPolicy.permits(
            access.level, access.confirmed, uid, access.profile != AccountSimulationProfile.REAL
        )

    fun project(corpus: KnowledgeCorpus?): KnowledgeCorpus? {
        if (corpus == null) return null
        val rows = corpus.entries.filter { row ->
            id.matches(row.id) && row.recordVerification == "bundled_catalog" &&
                row.references.any { it.source.id == "camarodiag-dtc-catalog-v1" && it.locatorRecorded } &&
                ((row.id.endsWith(".explanation") && row.dtcDetail != null && row.documentedChecks != null) ||
                    (row.id.endsWith(".monitor") && row.dtcMonitor != null))
        }
        if (rows.isEmpty()) return null
        return KnowledgeCorpus(corpus.revision, rows)
    }
}

/** Read-only signed release cache. The caller must recheck the live account
 * entitlement during every IO step, including after a license change. */
@Composable
internal fun rememberLicensedDtcKnowledge(uid: String, isCurrent: () -> Boolean): KnowledgeCorpus? {
    val context: Context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val currentGuard by rememberUpdatedState(isCurrent)
    val store = remember(context, uid) { RemoteKnowledgeStore(context, uid) }
    val client = remember(uid, store) { KnowledgeSyncClient(IndependentKnowledgeReleaseAccess(uid), store) }
    var corpus by remember(uid, store) { mutableStateOf<KnowledgeCorpus?>(null) }
    LaunchedEffect(uid, store, client, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            fun guard() { check(currentGuard()) { "DTC license changed" } }
            var failures = 0
            try {
                guard()
                val cached = withContext(Dispatchers.IO) {
                    val ctx = currentCoroutineContext()
                    ctx.ensureActive(); guard()
                    LicensedDtcKnowledgePolicy.project(store.load()?.corpus).also { guard() }
                }
                guard()
                corpus = cached
                while (true) {
                    try {
                        val updated = withContext(Dispatchers.IO) {
                            val ctx = currentCoroutineContext()
                            fun checkAccess() { ctx.ensureActive(); guard() }
                            checkAccess()
                            LicensedDtcKnowledgePolicy.project(client.refresh(guard = ::checkAccess).corpus)
                                .also { checkAccess() }
                        }
                        guard()
                        corpus = updated
                        failures = 0
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) {
                        if (!currentGuard()) { corpus = null; return@repeatOnLifecycle }
                        failures = (failures + 1).coerceAtMost(3)
                    }
                    delay(KnowledgeRefreshPolicy.intervalMillis(failures))
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { corpus = null }
        }
    }
    return if (currentGuard()) corpus else null
}
