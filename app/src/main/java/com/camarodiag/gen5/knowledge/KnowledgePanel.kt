package com.camarodiag.gen5.knowledge

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.camarodiag.gen5.R
import com.camarodiag.gen5.domain.model.VehicleProfile
import com.camarodiag.gen5.domain.model.MarketRegion
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun knowledgeContext(vehicle: VehicleProfile, module: String = "") = KnowledgeContext(
    make = "Chevrolet",model = "Camaro",year = vehicle.modelYear,engine = vehicle.engine.name,
    market = if (vehicle.market == MarketRegion.US_CA) "US/Canada" else "Europe",
    module = module
)

internal class PrivateKnowledgeUi(
    val corpus: KnowledgeCorpus?, val busy: Boolean, val error: Boolean,
    val importFile: () -> Unit, val remove: () -> Unit
)

/** Call only inside a real, confirmed owner session. Composition is keyed by account. */
@Composable
internal fun rememberPrivateKnowledge(uid: String): PrivateKnowledgeUi {
    val context = LocalContext.current.applicationContext
    val store = remember(uid,context) { PrivateKnowledgeStore(context,uid) }
    var corpus by remember(uid) { mutableStateOf<KnowledgeCorpus?>(null) }
    var busy by remember(uid) { mutableStateOf(true) }
    var error by remember(uid) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun requireAccount() { check(FirebaseAuth.getInstance().currentUser?.uid == uid) }
    fun operation(block: suspend () -> KnowledgeCorpus?) {
        if (busy) return
        busy = true
        error = false
        scope.launch {
            try {
                val loaded = withContext(Dispatchers.IO) { requireAccount(); block() }
                requireAccount()
                corpus = loaded
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = true }
            finally { busy = false }
        }
    }
    LaunchedEffect(uid,store) {
        try {
            val loaded = withContext(Dispatchers.IO) { requireAccount(); store.load() }
            requireAccount()
            corpus = loaded
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { error = true }
        finally { busy = false }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) operation { store.importDocument(uri) }
    }
    return PrivateKnowledgeUi(corpus,busy,error,
        { if (!busy) picker.launch(arrayOf("application/json","text/plain","application/octet-stream")) },
        { operation { store.delete(); null } })
}

@Composable
internal fun KnowledgeResults(hits: List<KnowledgeHit>, french: Boolean) {
    if (hits.isEmpty()) Text(stringResource(R.string.knowledge_no_match),fontSize = 12.sp)
    hits.forEach { hit ->
        HorizontalDivider()
        Text(hit.entry.id,fontWeight = FontWeight.SemiBold,fontSize = 12.sp)
        if (hit.applicability != KnowledgeApplicability.MATCH)
            Text(stringResource(R.string.knowledge_scope_unknown),fontWeight = FontWeight.Bold)
        Text(hit.entry.summary.localized(french))
        Text(stringResource(R.string.knowledge_limitations,hit.entry.limitations.localized(french)),fontSize = 12.sp)
        Text(hit.entry.scope.entries.joinToString(" · ") { it.key + ": " + it.value },fontSize = 11.sp)
        hit.entry.references.forEach { ref ->
            Text(ref.source.publisher + " — " + ref.source.title + " — " + ref.locator,fontSize = 11.sp)
            Text(ref.source.url,fontSize = 10.sp)
        }
    }
}

@Composable
internal fun KnowledgePanel(ui: PrivateKnowledgeUi, vehicle: VehicleProfile, french: Boolean) {
    var searchOpen by remember { mutableStateOf(false) }
    var confirmReplace by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    Card {
        Column(Modifier.padding(12.dp),verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.knowledge_title),fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.knowledge_private_notice),fontSize = 12.sp)
            val corpus = ui.corpus
            if (ui.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (ui.error) Text(stringResource(R.string.knowledge_import_error),color = MaterialTheme.colorScheme.error)
            Text(if (corpus == null) stringResource(R.string.knowledge_no_corpus)
                else stringResource(R.string.knowledge_loaded,corpus.entries.size,corpus.revision))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(enabled = !ui.busy,onClick = {
                    if (corpus == null) ui.importFile() else confirmReplace = true
                }) { Text(stringResource(R.string.knowledge_import)) }
                OutlinedButton(enabled = !ui.busy && corpus != null,onClick = { searchOpen = true }) {
                    Text(stringResource(R.string.knowledge_search))
                }
            }
            if (corpus != null) TextButton(enabled = !ui.busy,onClick = { confirmDelete = true }) {
                Text(stringResource(R.string.knowledge_remove))
            }
        }
    }
    if (confirmReplace || confirmDelete) AlertDialog(
        onDismissRequest = { confirmReplace = false; confirmDelete = false },
        title = { Text(stringResource(if (confirmDelete) R.string.knowledge_remove else R.string.knowledge_replace)) },
        text = { Text(stringResource(if (confirmDelete) R.string.knowledge_remove_confirm else R.string.knowledge_replace_confirm)) },
        confirmButton = { TextButton(onClick = {
            if (confirmDelete) ui.remove() else ui.importFile()
            confirmReplace = false; confirmDelete = false
        }) { Text(stringResource(android.R.string.ok)) } },
        dismissButton = { TextButton(onClick = { confirmReplace = false; confirmDelete = false }) {
            Text(stringResource(android.R.string.cancel))
        } }
    )
    if (searchOpen) ui.corpus?.let { KnowledgeSearchDialog(it,vehicle,french) { searchOpen = false } }
}

/** Manual context can also describe a non-Camaro GM vehicle; never changes the connected profile. */
@Composable
private fun KnowledgeSearchDialog(corpus: KnowledgeCorpus, vehicle: VehicleProfile, french: Boolean, close: () -> Unit) {
    val initial = remember(vehicle) { knowledgeContext(vehicle) }
    var make by remember { mutableStateOf(initial.make) }
    var model by remember { mutableStateOf(initial.model) }
    var year by remember { mutableStateOf(initial.year.toString()) }
    var engine by remember { mutableStateOf(initial.engine) }
    var market by remember { mutableStateOf(initial.market) }
    var module by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var hits by remember { mutableStateOf<List<KnowledgeHit>?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val reset = { hits = null }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(stringResource(R.string.knowledge_search)) },
        text = { Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.knowledge_manual_context),fontSize = 12.sp)
            OutlinedTextField(make,{make=it.take(80);reset()},label={Text(stringResource(R.string.knowledge_make))},singleLine=true)
            OutlinedTextField(model,{model=it.take(100);reset()},label={Text(stringResource(R.string.knowledge_model))},singleLine=true)
            OutlinedTextField(year,{year=it.take(4);reset()},label={Text(stringResource(R.string.knowledge_year))},singleLine=true)
            OutlinedTextField(engine,{engine=it.take(100);reset()},label={Text(stringResource(R.string.knowledge_engine))},singleLine=true)
            OutlinedTextField(market,{market=it.take(80);reset()},label={Text(stringResource(R.string.knowledge_market))},singleLine=true)
            OutlinedTextField(module,{module=it.take(50);reset()},label={Text(stringResource(R.string.knowledge_module))},singleLine=true)
            OutlinedTextField(query,{query=it.take(256);reset()},label={Text(stringResource(R.string.knowledge_query))})
            Button(enabled=!busy && query.isNotBlank() && (year.toIntOrNull()?.let { it in 1886..2100 } == true),onClick={
                val criteria=KnowledgeContext(make,model,year.toIntOrNull(),engine,market,module)
                val requested=query
                busy=true
                scope.launch {
                    try {
                        val found=withContext(Dispatchers.Default) { KnowledgeIndex.search(corpus,requested,criteria,includeUnknown=true) }
                        if (criteria == KnowledgeContext(make,model,year.toIntOrNull(),engine,market,module) && requested==query) hits=found
                    } finally { busy=false }
                }
            }) { Text(stringResource(R.string.knowledge_search)) }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            hits?.let { KnowledgeResults(it,french) }
        } },
        confirmButton = { TextButton(onClick=close) { Text(stringResource(android.R.string.ok)) } }
    )
}

@Composable
internal fun ContextualKnowledge(corpus: KnowledgeCorpus, vehicle: VehicleProfile, module: String, code: String, french: Boolean) {
    val criteria=remember(vehicle,module) { knowledgeContext(vehicle,module) }
    var hits by remember(corpus,criteria,code) { mutableStateOf<List<KnowledgeHit>?>(null) }
    LaunchedEffect(corpus,criteria,code) {
        hits=withContext(Dispatchers.Default) {
            KnowledgeIndex.search(corpus,code.substringBefore('-'),criteria,dtcOnly=true)
        }
    }
    HorizontalDivider()
    Text(stringResource(R.string.knowledge_title),fontWeight=FontWeight.Bold)
    Text(stringResource(R.string.knowledge_private_notice),fontSize=12.sp)
    hits?.let { KnowledgeResults(it,french) } ?: LinearProgressIndicator(Modifier.fillMaxWidth())
}
