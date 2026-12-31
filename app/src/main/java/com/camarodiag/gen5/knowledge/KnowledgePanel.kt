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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import com.camarodiag.gen5.BuildConfig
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
    val importFile: () -> Unit, val remove: () -> Unit,
    val syncing: Boolean, val syncError: Boolean, val remoteActive: Boolean,
    val refresh: () -> Unit, val autoSyncPaused: Boolean
)

/** Call only inside a real, confirmed owner session. Composition is keyed by account. */
@Composable
internal fun rememberPrivateKnowledge(uid: String): PrivateKnowledgeUi {
    val context = LocalContext.current.applicationContext
    val store = remember(uid,context) { PrivateKnowledgeStore(context,uid) }
    val remote = remember(uid,context) { RemoteKnowledgeStore(context,uid) }
    val access = remember(uid) { IndependentKnowledgeReleaseAccess(uid) }
    val client = remember(access,remote) { KnowledgeSyncClient(access,remote) }
    var manualCorpus by remember(uid) { mutableStateOf<KnowledgeCorpus?>(null) }
    var remoteCorpus by remember(uid) { mutableStateOf<KnowledgeCorpus?>(null) }
    var preferManual by remember(uid) { mutableStateOf(false) }
    var busy by remember(uid) { mutableStateOf(true) }
    var syncing by remember(uid) { mutableStateOf(false) }
    var error by remember(uid) { mutableStateOf(false) }
    var syncError by remember(uid) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var autoSyncPaused by remember(uid) { mutableStateOf(false) }
    var pickerPending by remember(uid) { mutableStateOf(false) }
    var consecutiveSyncFailures by remember(uid) { mutableIntStateOf(0) }
    fun requireAccount() { check(FirebaseAuth.getInstance().currentUser?.uid == uid) }
    suspend fun refreshNow(explicit: Boolean) {
        if (syncing || busy || pickerPending || (!explicit && autoSyncPaused)) return
        syncing = true
        syncError = false
        try {
            val loaded = withContext(Dispatchers.IO) {
                val ioContext=currentCoroutineContext()
                requireAccount(); client.refresh(restoreEvicted=explicit) { ioContext.ensureActive(); requireAccount() }
            }
            requireAccount()
            remoteCorpus = loaded.corpus
            consecutiveSyncFailures = 0
            autoSyncPaused = loaded.corpus == null
            if (explicit && loaded.corpus != null) preferManual = false
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { syncError = true; consecutiveSyncFailures = (consecutiveSyncFailures + 1).coerceAtMost(3) }
        finally { syncing = false }
    }
    fun refresh() { scope.launch { refreshNow(explicit = true) } }
    fun operation(block: suspend () -> KnowledgeCorpus?) {
        if (busy || syncing) return
        busy = true
        error = false
        scope.launch {
            try {
                val loaded = withContext(Dispatchers.IO) { requireAccount(); block() }
                requireAccount()
                manualCorpus = loaded
                preferManual = true
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = true }
            finally { busy = false }
        }
    }
    LaunchedEffect(uid,store,remote) {
        try {
            val loaded = withContext(Dispatchers.IO) { requireAccount(); store.load() }
            requireAccount()
            manualCorpus = loaded
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { error = true }
        try {
            val cached = withContext(Dispatchers.IO) { requireAccount(); remote.load() }
            requireAccount()
            remoteCorpus = cached?.corpus
            autoSyncPaused = cached != null && cached.corpus == null
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { syncError = true }
        finally { busy = false }
    }
    // Foreground-only catch-up. No permanent service, background resource or
    // remote diagnostic data. A manual import remains selected until explicit sync.
    LaunchedEffect(uid,lifecycle,busy) {
        if (!busy) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                refreshNow(explicit = false)
                delay(KnowledgeRefreshPolicy.intervalMillis(consecutiveSyncFailures))
            }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        pickerPending = false
        if (uri != null) operation {
            val ioContext=currentCoroutineContext()
            store.importDocument(uri) { ioContext.ensureActive(); requireAccount() }
        }
    }
    val remoteActive = !preferManual && remoteCorpus != null
    val activeCorpus = if (remoteActive) remoteCorpus else manualCorpus
    return PrivateKnowledgeUi(activeCorpus,busy,error,
        { if (!busy && !syncing && !pickerPending) {
            pickerPending = true
            try { picker.launch(arrayOf("application/json","text/plain","application/octet-stream")) }
            catch (_: Exception) { pickerPending = false; error = true }
        } },
        {
            if (!busy && !syncing) {
                if (remoteActive) {
                    busy = true
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) { requireAccount(); remote.evict() }
                            requireAccount()
                            remoteCorpus = null
                            autoSyncPaused = true
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) { error = true }
                        finally { busy = false }
                    }
                } else operation { store.deleteManual(); null }
            }
        },
        syncing,syncError,remoteActive,{ refresh() },autoSyncPaused)
}

@Composable
internal fun KnowledgeResults(hits: List<KnowledgeHit>, french: Boolean) {
    if (hits.isEmpty()) Text(stringResource(R.string.knowledge_no_match),fontSize = 12.sp)
    hits.forEach { hit ->
        HorizontalDivider()
        Text(hit.entry.id,fontWeight = FontWeight.SemiBold,fontSize = 12.sp)
        if (hit.applicability == KnowledgeApplicability.ANALOGY)
            Text(if (french) "Piste par analogie : autre application. Ne pas transposer les valeurs, procédures ou compatibilités." else "Analogous lead: different application. Do not transfer values, procedures or compatibility.",fontWeight = FontWeight.Bold)
        else if (hit.applicability != KnowledgeApplicability.MATCH)
            Text(stringResource(R.string.knowledge_scope_unknown),fontWeight = FontWeight.Bold)
        if (hit.matchedDtcs.isNotEmpty()) Text((if(french) "Codes documentés : " else "Documented codes: ")+hit.matchedDtcs.sorted().joinToString(),fontSize=12.sp)
        if (!hit.conditionMet) Text(if(french) "Combinaison de codes requise non établie." else "Required code combination not established.",fontWeight=FontWeight.Bold,fontSize=12.sp)
        hit.qualification?.let{KnowledgeQualificationResults(it,french)}
        val trace=hit.entry.traceability()
        Text(if(french)
            "Traçabilité : ${trace.uniqueSources} source(s), ${trace.sourcesWithLocator} avec localisation, ${trace.sourcesWithReviewDeclared} avec revue documentaire déclarée."
            else "Traceability: ${trace.uniqueSources} source(s), ${trace.sourcesWithLocator} with locator, ${trace.sourcesWithReviewDeclared} with declared document review.",fontSize=12.sp)
        if(trace.sourcesWithLocator<trace.uniqueSources||trace.sourcesWithReviewDeclared<trace.uniqueSources)
            Text(if(french) "Métadonnées documentaires incomplètes ; vérifier les références originales."
                else "Incomplete documentary metadata; check the original references.",fontSize=11.sp)
        Text(if(french) "Ces indicateurs ne mesurent pas la probabilité d’une panne." else "These indicators do not measure fault probability.",fontSize=11.sp)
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
internal fun KnowledgeQualificationResults(qualification:KnowledgeQualification,french:Boolean){
    fun tr(fr:String,en:String)=if(french)fr else en
    val labels=mapOf(
        "make" to KnowledgeText("marque","make"),"model" to KnowledgeText("modèle","model"),
        "market" to KnowledgeText("marché","market"),"module" to KnowledgeText("calculateur","module"),
        "generation" to KnowledgeText("génération","generation"),"model_year" to KnowledgeText("année modèle","model year"),
        "engine" to KnowledgeText("motorisation","engine"),"transmission" to KnowledgeText("transmission","transmission"),
        "propulsion" to KnowledgeText("propulsion","propulsion"),"injection_type" to KnowledgeText("injection","injection"),
        "fuel_system" to KnowledgeText("système carburant","fuel system"),"aspiration" to KnowledgeText("admission","aspiration"),
        "fuels" to KnowledgeText("carburants","fuels"),"unverified_scope" to KnowledgeText("périmètre à vérifier","scope requires verification"),
        "body_descriptor" to KnowledgeText("carrosserie","body"),"body_scope" to KnowledgeText("carrosserie","body"),
        "vehicle_category" to KnowledgeText("catégorie véhicule","vehicle category"),"build_until" to KnowledgeText("date de fabrication","build date"),
        "equipment" to KnowledgeText("équipements","equipment"),"option_codes" to KnowledgeText("codes options","option codes"),
        "restrictions" to KnowledgeText("restrictions","restrictions"),"flex_fuel" to KnowledgeText("FlexFuel","FlexFuel"),
        "ethanol_max_percent" to KnowledgeText("teneur en éthanol","ethanol content"),"displacement_cm3" to KnowledgeText("cylindrée","displacement"),
        "cylinders" to KnowledgeText("cylindres","cylinders"),"conversion_status" to KnowledgeText("conversion","conversion"),
        "transmission_type" to KnowledgeText("type de transmission","transmission type"),"transmission_codes" to KnowledgeText("codes transmission","transmission codes"),
        "required_dtc_combination" to KnowledgeText("combinaison DTC requise","required DTC combination"),
        "primary_dtc_unconfirmed" to KnowledgeText("DTC principal à confirmer","primary DTC unconfirmed"),
        "symptom_bytes" to KnowledgeText("octets de symptôme","symptom bytes"),"protocol_status" to KnowledgeText("état du protocole","protocol status"),
        "physical_observation_unconfirmed" to KnowledgeText("observation physique non confirmée","physical observation unconfirmed"))
    fun describe(keys:List<String>)=keys.map{labels[it]?.localized(french)?:tr("autre restriction","other restriction")}.distinct().joinToString()
    for((index,option) in qualification.scopeOptions.take(3).withIndex()){
        if(option.missing.isEmpty()&&option.conflicting.isEmpty())continue
        val parts=buildList{
            if(option.missing.isNotEmpty())add(tr("à vérifier : ","verify: ")+describe(option.missing))
            if(option.conflicting.isNotEmpty())add(tr("différences : ","differences: ")+describe(option.conflicting))
        }
        Text(tr("Variante possible ","Scope option ")+(index+1)+": "+parts.joinToString(" ; "),fontSize=12.sp)
    }
    if(qualification.scopeOptionCount>3)Text(tr("Autres variantes non affichées.","Additional scope options not displayed."),fontSize=11.sp)
    if(qualification.prerequisites.isNotEmpty())Text(tr("Conditions à confirmer : ","Prerequisites to confirm: ")+
        describe(qualification.prerequisites),fontSize=12.sp)
}

@Composable
internal fun KnowledgeCoverageResults(report:KnowledgeCoverage.Report,french:Boolean){
    if(report.codes.isEmpty())return
    fun tr(fr:String,en:String)=if(french)fr else en
    Text(tr("Couverture du corpus local","Local corpus coverage"),fontWeight=FontWeight.Bold)
    for(row in report.codes){
        val status=when(row.status){
            KnowledgeCoverage.Status.DOCUMENTED_SCOPE->tr("Périmètre documentaire correspondant","Matching documentary scope")
            KnowledgeCoverage.Status.SCOPE_UNCONFIRMED->tr("Périmètre à confirmer","Scope requires verification")
            KnowledgeCoverage.Status.ANALOGY->tr("Analogie uniquement","Analogy only")
            KnowledgeCoverage.Status.COMMUNITY_ONLY->tr("Piste communautaire uniquement","Community lead only")
            KnowledgeCoverage.Status.NO_MATCHING_REFERENCE->tr("Aucune référence correspondante","No matching reference")
        }
        Text(row.code+" — "+status+" ("+row.documentaryMatches+tr(" fiche(s), "," record(s), ")+
            row.communityMatches+tr(" piste(s) communautaire(s))"," community lead(s))")+
            if(row.metadataIncomplete)tr(" ; métadonnées incomplètes"," ; incomplete metadata")else "",fontSize=12.sp)
    }
    Text(tr("La couverture n’est ni une mesure physique ni une preuve de panne.",
        "Coverage is neither a physical observation nor proof of a fault."),fontSize=11.sp)
}

@Composable
internal fun KnowledgeCommunityResults(leads:List<KnowledgeCommunityRecord>,french:Boolean) {
    if(leads.isEmpty())return
    HorizontalDivider()
    Text(if(french) "Références communautaires associées" else "Related community references",fontWeight=FontWeight.Bold)
    Text(if(french) "Observations communautaires : pistes à vérifier sur ce véhicule, aucune réparation ni compatibilité confirmée." else "Community observations: leads to verify on this vehicle, no confirmed compatibility or repair.",fontSize=12.sp)
    if(leads.any{it.alternativeOutcome})Text(if(french)
        "Plusieurs résolutions sont rapportées pour un même constat et périmètre. Il s’agit de pistes alternatives, pas d’un consensus ni d’une contradiction établie."
        else "Several outcomes are reported for the same finding and scope. They are alternatives, not a consensus or an established contradiction.",fontSize=12.sp)
    for(lead in leads) {
        Text(lead.dtcs.sorted().joinToString(" · "),fontWeight=FontWeight.SemiBold)
        if(lead.definitionsResolved){
            Text((if(french) "Constat : " else "Finding: ")+lead.finding!!.localized(french),fontSize=12.sp)
            Text((if(french) "Résolution rapportée : " else "Reported outcome: ")+lead.resolution!!.localized(french),fontSize=12.sp)
        }else Text(if(french) "Constat et résolution non définis dans ce corpus." else "Finding and resolution undefined in this corpus.",fontSize=11.sp)
        for(ref in lead.references){Text(ref.publisher+" — "+ref.title,fontSize=11.sp);Text(ref.url,fontSize=10.sp)}
    }
}

@Composable
internal fun KnowledgePanel(ui: PrivateKnowledgeUi, vehicle: VehicleProfile, french: Boolean,
    identity:KnowledgeIdentityObservation?=null,flexFuelReview:Boolean=false,observedOsId:Long?=null) {
    val communityUid=FirebaseAuth.getInstance().currentUser?.uid
    val communityClient=remember(communityUid) {
        if(communityUid!=null&&BuildConfig.COMMUNITY_ORIGIN.isNotBlank())
            CommunityContributionClient(BuildConfig.COMMUNITY_ORIGIN,communityUid) else null
    }
    var communityOpen by remember(vehicle,communityUid) { mutableStateOf(false) }
    var searchOpen by remember { mutableStateOf(false) }
    var dialogueOpen by remember(vehicle) { mutableStateOf(false) }
    var chatOpen by remember(vehicle,ui.corpus,ui.remoteActive,identity) { mutableStateOf(false) }
    var fileEvidence by remember(vehicle,communityUid,ui.corpus,ui.remoteActive){mutableStateOf<KnowledgeAssetChatEvidence?>(null)}
    var assetOpen by remember(vehicle,communityUid,ui.corpus,ui.remoteActive) { mutableStateOf(false) }
    var confirmReplace by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    Card {
        Column(Modifier.padding(12.dp),verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.knowledge_title),fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.knowledge_private_notice),fontSize = 12.sp)
            val corpus = ui.corpus
            if (ui.busy || ui.syncing) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (ui.syncError) Text(if (french) "Synchronisation indisponible : les données locales restent utilisables." else "Sync unavailable: local data remains usable.",fontSize=12.sp)
            Text(if(ui.autoSyncPaused) { if(french) "Synchronisation automatique suspendue. Utilisez le bouton Synchroniser." else "Automatic sync paused. Use the Sync button." }
                else if(french) "Vérification automatique au premier plan (1 min, jusqu’à 5 min en cas d’échec)." else "Automatic foreground check (1 min, up to 5 min on failure).",fontSize=11.sp)
            if (ui.remoteActive) Text(if (french) "Corpus signé synchronisé" else "Synced signed corpus",fontSize=12.sp)
            OutlinedButton(enabled = !ui.busy && !ui.syncing,onClick = ui.refresh) { Text(if (french) "Synchroniser Knowledge" else "Sync Knowledge") }
            if (ui.error) Text(stringResource(R.string.knowledge_import_error),color = MaterialTheme.colorScheme.error)
            Text(if (corpus == null) stringResource(R.string.knowledge_no_corpus)
                else stringResource(R.string.knowledge_loaded,corpus.entries.size,corpus.revision))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(enabled = !ui.busy && !ui.syncing,onClick = {
                    if (corpus == null) ui.importFile() else confirmReplace = true
                }) { Text(stringResource(R.string.knowledge_import)) }
                OutlinedButton(enabled = !ui.busy && corpus != null,onClick = { searchOpen = true }) {
                    Text(stringResource(R.string.knowledge_search))
                }
            }
            if (corpus != null) {
                if(corpus.unresolvedCommunityCount>0) Text(if(french) "${corpus.unresolvedCommunityCount} observations communautaires : constats et solutions à interpréter." else "${corpus.unresolvedCommunityCount} community observations: findings and resolutions unresolved.",fontSize=12.sp)
                OutlinedButton(enabled = !ui.busy,onClick = { chatOpen = true },modifier=Modifier.fillMaxWidth()) {
                    Text(if (french) "Chat technique local" else "Local technical chat")
                }
                OutlinedButton(enabled = !ui.busy,onClick = { dialogueOpen = true }) {
                    Text(if (french) "Dialogue diagnostic" else "Diagnostic dialogue")
                }
                OutlinedButton(enabled = !ui.busy && !ui.syncing,onClick = { fileEvidence=null;assetOpen = true }) {
                    Text(if (french) "Firmwares et cartographies" else "Firmware and calibrations")
                }
                Text(if(french) "${corpus.assets.references.size} références ECU · ${corpus.assets.objects.size} fichiers uniques" else "${corpus.assets.references.size} ECU references · ${corpus.assets.objects.size} unique files",fontSize=12.sp)
            }
            if(communityClient!=null) OutlinedButton(onClick={communityOpen=true},modifier=Modifier.fillMaxWidth()) {
                Text(if(french) "Participation et contributions" else "Participation and contributions")
            }
            if (corpus != null) TextButton(enabled = !ui.busy && !ui.syncing,onClick = { confirmDelete = true }) {
                Text(stringResource(R.string.knowledge_remove))
            }
        }
    }
    if(communityOpen&&communityClient!=null) key(communityClient,vehicle,ui.corpus,ui.remoteActive,flexFuelReview) {
        CommunityContributionPanel(communityClient,if(ui.remoteActive)ui.corpus else null,knowledgeContext(vehicle),french,
            flexFuelReview=flexFuelReview) { communityOpen=false }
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
    if (searchOpen) ui.corpus?.let { corpus ->
        key(corpus.revision, ui.remoteActive) {
            KnowledgeSearchDialog(corpus,vehicle,french) { searchOpen = false }
        }
    }
    if (chatOpen) ui.corpus?.let { corpus ->
        key(corpus,ui.remoteActive,vehicle,communityUid,fileEvidence,observedOsId) {
            KnowledgeChatPanel(corpus,knowledgeContext(vehicle),french,identity,fileEvidence,signed=ui.remoteActive,accountUid=communityUid,observedOsId=observedOsId) { chatOpen=false;fileEvidence=null }
        }
    }
    if (dialogueOpen) ui.corpus?.let { corpus ->
        key(corpus,ui.remoteActive,vehicle) {
            KnowledgeDialoguePanel(corpus,knowledgeContext(vehicle),french) { dialogueOpen = false }
        }
    }
    if (assetOpen) ui.corpus?.let { corpus ->
        key(corpus,ui.remoteActive,vehicle,communityUid) {
            KnowledgeAssetDialog(corpus,knowledgeContext(vehicle),ui.remoteActive,french,onExplain={report->
                fileEvidence=report;assetOpen=false;chatOpen=true
            }) { assetOpen = false }
        }
    }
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
    var inventoryMode by remember { mutableStateOf(false) }
    var hits by remember { mutableStateOf<List<KnowledgeHit>?>(null) }
    var communityLeads by remember { mutableStateOf<List<KnowledgeCommunityRecord>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val reset = { hits = null; communityLeads=emptyList() }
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
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Checkbox(checked=inventoryMode,onCheckedChange={inventoryMode=it;reset()},enabled=!busy)
                Text(if(french) "Assistant diagnostic : plusieurs codes relevés" else "Diagnostic assistant: multiple observed codes")
            }
            Text(if(french) "Analyse documentaire locale, sans IA distante ni intervention ECU." else "Local documentary analysis, no remote AI or ECU operation.",fontSize=12.sp)
            OutlinedTextField(query,{query=it.take(256);reset()},label={Text(stringResource(R.string.knowledge_query))},enabled=!busy)
            val observed=query.trim().split(Regex("[\\s,;]+" )).map { it.uppercase(java.util.Locale.ROOT) }.toSet()
            val inventoryValid=observed.size in 1..32 && observed.all { it.matches(Regex("[PBCU][0-3][0-9A-F]{3}")) }
            if(inventoryMode && query.isNotBlank() && !inventoryValid) Text(if(french) "Saisir uniquement les codes séparés par des espaces ou virgules." else "Enter only codes separated by spaces or commas.",fontSize=12.sp)
            Button(enabled=!busy && query.isNotBlank() && (!inventoryMode || inventoryValid) && (year.toIntOrNull()?.let { it in 1886..2100 } == true),onClick={
                val criteria=KnowledgeContext(make,model,year.toIntOrNull(),engine,market,module)
                val requested=query
                val requestedInventory=inventoryMode
                busy=true
                scope.launch {
                    try {
                        val found=withContext(Dispatchers.Default) {
                            if(requestedInventory) KnowledgeIndex.diagnose(corpus,observed,criteria) to KnowledgeCommunity.leads(corpus,criteria,observed)
                            else KnowledgeIndex.search(corpus,requested,criteria,includeUnknown=true,includeAnalogy=true) to emptyList<KnowledgeCommunityRecord>()
                        }
                        if (criteria == KnowledgeContext(make,model,year.toIntOrNull(),engine,market,module) && requested==query && requestedInventory==inventoryMode) { hits=found.first; communityLeads=found.second }
                    } finally { busy=false }
                }
            }) { Text(stringResource(R.string.knowledge_search)) }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            hits?.let {
                if(inventoryMode) Text(if(french) "Vérifier le périmètre, la combinaison des codes, les données figées et les références avant toute intervention." else "Verify scope, code combination, freeze-frame data and references before any intervention.",fontSize=12.sp)
                KnowledgeResults(it,french)
                KnowledgeCommunityResults(communityLeads,french)
            }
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
            KnowledgeIndex.search(corpus,code.substringBefore('-'),criteria,dtcOnly=true,includeUnknown=true,includeAnalogy=true)
        }
    }
    HorizontalDivider()
    Text(stringResource(R.string.knowledge_title),fontWeight=FontWeight.Bold)
    Text(stringResource(R.string.knowledge_private_notice),fontSize=12.sp)
    hits?.let { KnowledgeResults(it,french) } ?: LinearProgressIndicator(Modifier.fillMaxWidth())
}
