package com.camarodiag.gen5.knowledge

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.camarodiag.gen5.domain.model.VehicleProfile
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Separate free-text mode. Existing scan-derived dialogue remains available. */
@Composable
internal fun KnowledgeChatPanel(corpus:KnowledgeCorpus,context:KnowledgeContext,french:Boolean,identity:KnowledgeIdentityObservation?=null,fileEvidence:KnowledgeAssetChatEvidence?=null,signed:Boolean=false,accountUid:String?=null,initialQuestion:String="",autoSearchInitial:Boolean=false,legacyDtcVehicle:VehicleProfile?=null,observedOsId:Long?=null,close:()->Unit) {
    // Dispose the old coroutine scope and every exchange when evidence, vehicle,
    // authorization or attached file changes. Never render a stale model result.
    key(corpus,context,identity,fileEvidence,signed,accountUid,french,initialQuestion,autoSearchInitial,legacyDtcVehicle,observedOsId){
        KnowledgeChatSession(corpus,context,french,identity,fileEvidence,signed,accountUid,initialQuestion,autoSearchInitial,legacyDtcVehicle,observedOsId,close)
    }
}

@Composable
private fun KnowledgeChatSession(corpus:KnowledgeCorpus,context:KnowledgeContext,french:Boolean,identity:KnowledgeIdentityObservation?,fileEvidence:KnowledgeAssetChatEvidence?,signed:Boolean,accountUid:String?,initialQuestion:String,autoSearchInitial:Boolean,legacyDtcVehicle:VehicleProfile?,observedOsId:Long?,close:()->Unit) {
    fun tr(fr:String,en:String)=if(french)fr else en
    data class Exchange(val question:String,val answer:KnowledgeChat.Result,val model:AndroidKnowledgeModel.Result?=null,val ranking:AndroidKnowledgeModel.RankingResult?=null)
    var exchanges by remember(corpus,context){mutableStateOf<List<Exchange>>(emptyList())}
    var lastEvidence by remember(corpus,context){mutableStateOf<KnowledgeChat.Result?>(null)}
    var guidedStatuses by remember(corpus,context){mutableStateOf<Map<KnowledgeGuidedChecks.Step,KnowledgeGuidedChecks.Status>>(emptyMap())}
    var question by remember(corpus,context,fileEvidence){mutableStateOf(if(fileEvidence!=null)tr("Expliquer l’analyse du fichier","Explain file analysis")else initialQuestion.take(512))}
    var busy by remember(corpus,context){mutableStateOf(false)}
    var failed by remember(corpus,context){mutableStateOf(false)}
    var cancelled by remember(corpus,context){mutableStateOf(false)}
    var attachedFile by remember(corpus,context,fileEvidence){mutableStateOf(fileEvidence)}
    val scope=rememberCoroutineScope()
    var modelStatus by remember(signed,accountUid){mutableStateOf<AndroidKnowledgeModel.Availability?>(null)}
    var modelEnabled by remember(signed,accountUid){mutableStateOf(false)}
    var rankMode by remember(signed,accountUid){mutableStateOf(false)}
    var modelProgress by remember{mutableStateOf<Long?>(null)}
    var checkingModel by remember{mutableStateOf(false)}
    var activeJob by remember{mutableStateOf<Job?>(null)}
    val modelAllowed=signed&&accountUid!=null
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    val locked=busy||checkingModel
    DisposableEffect(accountUid){
        val auth=FirebaseAuth.getInstance()
        val listener=FirebaseAuth.AuthStateListener{current->
            if(accountUid!=null&&current.currentUser?.uid!=accountUid){
                activeJob?.cancel();exchanges=emptyList();lastEvidence=null;guidedStatuses=emptyMap();attachedFile=null;question="";modelEnabled=false;modelStatus=null;close()
            }
        }
        auth.addAuthStateListener(listener)
        onDispose{auth.removeAuthStateListener(listener)}
    }
    fun assertCurrent(){
        if(!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)||modelAllowed&&FirebaseAuth.getInstance().currentUser?.uid!=accountUid)
            throw CancellationException("Knowledge context changed")
    }
    fun checkModel(download:Boolean=false){
        if(!modelAllowed||busy||checkingModel)return
        checkingModel=true;modelProgress=null;modelEnabled=false;modelStatus=null;cancelled=false
        activeJob=scope.launch{
            try{
                assertCurrent()
                val status=if(download)AndroidKnowledgeModel.download(::assertCurrent){modelProgress=it}
                    else AndroidKnowledgeModel.status(::assertCurrent)
                assertCurrent()
                modelStatus=status
            }catch(e:CancellationException){throw e}
            finally{checkingModel=false;modelProgress=null;activeJob=null}
        }
    }
    var initialPending by remember{mutableStateOf(autoSearchInitial&&initialQuestion.isNotBlank()&&fileEvidence==null)}
    // An automatic documentary answer has priority over the optional model
    // status probe. Opening a DTC must not wait on the model service.
    var deferredModelProbe by remember { mutableStateOf(false) }
    // ON_START also fires when an observer is registered on a started lifecycle.
    // Probe only; downloading and inference still require explicit user actions.
    DisposableEffect(lifecycle,modelAllowed){
        val observer=LifecycleEventObserver{_,event->
            when(event){
                Lifecycle.Event.ON_START->if(modelAllowed&&modelStatus==null){
                    if(initialPending||busy)deferredModelProbe=true else checkModel()
                }
                Lifecycle.Event.ON_STOP->{activeJob?.cancel();modelEnabled=false;modelStatus=null}
                else->Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose{lifecycle.removeObserver(observer);activeJob?.cancel()}
    }
    val scroll=rememberScrollState()
    val parsed=remember(question){runCatching{KnowledgeChat.parse(question)}.getOrNull()}
    fun send(){
        val query=parsed?:return
        if(busy||checkingModel||exchanges.size>=KnowledgeDialogue.MAX_TURNS)return
        val asked=question
        val previous=lastEvidence
        val priorDiagnostic=exchanges.lastOrNull{it.answer.intent==KnowledgeChat.Intent.DIAGNOSE&&it.answer==previous}
        val useModel=modelAllowed&&modelEnabled&&modelStatus==AndroidKnowledgeModel.Availability.AVAILABLE&&fileEvidence==null
        val useRanking=useModel&&rankMode
        val attachment=attachedFile
        busy=true;failed=false;cancelled=false
        activeJob=scope.launch {
            try {
                assertCurrent()
                val answer=withContext(Dispatchers.Default){
                    // Additional codes explicitly typed by the user have no
                    // physical ECU attribution. Retrieve only generic local help
                    // for these codes, never a new confirmed vehicle-specific row.
                    val lookupCodes=if(query.refinePrevious)previous?.queryCodes.orEmpty() else query.queryCodes
                    val expanded=if(legacyDtcVehicle==null)corpus else
                        lookupCodes.sorted().fold(corpus){acc,code->
                            KnowledgeLegacyDtc.augment(acc,legacyDtcVehicle,"",code,false)
                        }
                    KnowledgeChat.answer(expanded,context,query,previous,identity,attachment,observedOsId)
                }
                assertCurrent()
                if(!answer.noPriorContext&&(answer.intent in setOf(KnowledgeChat.Intent.DIAGNOSE,KnowledgeChat.Intent.FIRMWARE,KnowledgeChat.Intent.CALIBRATION,KnowledgeChat.Intent.FILE_ANALYSIS,KnowledgeChat.Intent.FLEXFUEL_COVERAGE)||answer.intent==KnowledgeChat.Intent.IDENTITY&&!answer.requiresIdentity))
                    {
                        guidedStatuses=KnowledgeGuidedChecks.reconcile(guidedStatuses,previous?.queryCodes.orEmpty(),
                            answer.queryCodes,KnowledgeGuidedChecks.steps(answer.hits,french))
                        lastEvidence=answer
                    }
                if(answer.intent==KnowledgeChat.Intent.IDENTITY&&answer.requiresIdentity){lastEvidence=null;guidedStatuses=emptyMap()}
                val reused=answer.intent==KnowledgeChat.Intent.SUMMARY&&!answer.noPriorContext
                exchanges=exchanges+Exchange(asked,answer,
                    model=if(reused)priorDiagnostic?.model else null,
                    ranking=if(reused)priorDiagnostic?.ranking else null)
                question=""
                // Documentary results are visible immediately and retained even
                // if the optional model fails, times out or is cancelled.
                if(useRanking&&answer.intent==KnowledgeChat.Intent.DIAGNOSE&&!answer.noPriorContext&&!answer.fuelActivationUndetermined){
                    val ranking=AndroidKnowledgeModel.rank(answer,::assertCurrent)
                    assertCurrent()
                    val ranked=ranking.selection?.let{KnowledgeModelRanking.apply(answer,it)}?:answer
                    guidedStatuses=KnowledgeGuidedChecks.reconcile(guidedStatuses,answer.queryCodes,ranked.queryCodes,
                        KnowledgeGuidedChecks.steps(ranked.hits,french))
                    lastEvidence=ranked
                    exchanges=exchanges.dropLast(1)+Exchange(asked,ranked,ranking=ranking)
                    if(ranking.outcome==AndroidKnowledgeModel.Outcome.UNAVAILABLE){modelEnabled=false;modelStatus=null}
                }else if(useModel&&answer.intent==KnowledgeChat.Intent.DIAGNOSE&&!answer.noPriorContext&&!answer.fuelActivationUndetermined){
                    val draft=AndroidKnowledgeModel.draft(answer,french,::assertCurrent)
                    assertCurrent()
                    exchanges=exchanges.dropLast(1)+Exchange(asked,answer,draft)
                    if(draft.outcome==AndroidKnowledgeModel.Outcome.UNAVAILABLE){modelEnabled=false;modelStatus=null}
                }
            }catch(e:CancellationException){cancelled=true;throw e}
            catch(_:Exception){failed=true}
            finally{busy=false;activeJob=null}
        }
    }

    LaunchedEffect(initialPending,checkingModel,question){
        if(initialPending&&!checkingModel){
            initialPending=false
            // Only a local documentary lookup. The model stays opt-in.
            if(question==initialQuestion&&exchanges.isEmpty()&&!modelEnabled)send()
        }
    }
    LaunchedEffect(deferredModelProbe,initialPending,busy,checkingModel){
        if(deferredModelProbe&&!initialPending&&!busy&&!checkingModel&&
            lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)){
            deferredModelProbe=false
            if(modelAllowed&&modelStatus==null)checkModel()
        }
    }
    LaunchedEffect(exchanges.size,exchanges.lastOrNull()?.model,exchanges.lastOrNull()?.ranking){if(exchanges.isNotEmpty())scroll.animateScrollTo(scroll.maxValue)}
    AlertDialog(onDismissRequest={activeJob?.cancel();close()},title={Text(tr("Chat technique local","Local technical chat"))},text={
        Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text(listOf(context.make,context.model,context.year?.toString().orEmpty(),context.engine)
                .filter{it.isNotBlank()}.joinToString(" · "),fontWeight=FontWeight.Bold)
            Text(tr("Recherche documentaire locale. Modèle génératif facultatif sur appareil compatible, sans recours au cloud. Aucun historique enregistré.",
                "Local documentary search. Optional on-device model on compatible hardware, with no cloud fallback. No saved history."),fontSize=12.sp)
            if(modelAllowed&&fileEvidence==null){
                Row(horizontalArrangement=Arrangement.spacedBy(4.dp),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
                    Switch(checked=modelEnabled,onCheckedChange={modelEnabled=it},enabled=!locked&&modelStatus==AndroidKnowledgeModel.Availability.AVAILABLE)
                    Text(tr("Gemini Nano local","Local Gemini Nano"),fontSize=12.sp)
                }
                if(modelEnabled){
                    Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){
                        FilterChip(selected=!rankMode,onClick={rankMode=false},enabled=!locked,
                            label={Text(tr("Synthèse","Summary"))})
                        FilterChip(selected=rankMode,onClick={rankMode=true},enabled=!locked,
                            label={Text(tr("Classement","Ranking"))})
                    }
                    Text(if(rankMode)tr("Classe les pistes documentaires, sans supprimer les preuves ni les contrôles requis.","Ranks documentary leads without removing evidence or required checks.")
                        else tr("Reformulation non vérifiée des sources.","Unverified reformulation of sources."),fontSize=11.sp)
                }
                Text(when(modelStatus){
                    AndroidKnowledgeModel.Availability.AVAILABLE->tr("Gemini Nano disponible sur cet appareil.","Gemini Nano available on this device.")
                    AndroidKnowledgeModel.Availability.DOWNLOADABLE->tr("Modèle système à télécharger.","System model needs downloading.")
                    AndroidKnowledgeModel.Availability.DOWNLOADING->tr("Téléchargement système en cours.","System download in progress.")
                    AndroidKnowledgeModel.Availability.UNAVAILABLE->tr("Modèle non disponible sur cet appareil. Recherche documentaire maintenue.","Model unavailable on this device. Documentary search remains available.")
                    AndroidKnowledgeModel.Availability.ERROR->tr("Modèle temporairement indisponible.","Model temporarily unavailable.")
                    null->tr("Disponibilité du modèle non vérifiée.","Model availability not checked.")
                },fontSize=11.sp)
                TextButton(enabled=!locked,onClick={checkModel()}){Text(tr("Revérifier le modèle local","Recheck local model"))}
                if(modelStatus==AndroidKnowledgeModel.Availability.DOWNLOADABLE){
                    Text(tr("Le téléchargement du modèle système peut utiliser Internet et de l’espace disque. Aucune question n’est envoyée.","System model download may use Internet and storage. No question is sent."),fontSize=11.sp)
                    OutlinedButton(enabled=!locked,onClick={checkModel(true)}){Text(tr("Télécharger le modèle système","Download system model"))}
                }
            }else Text(if(fileEvidence!=null)tr("Analyse de fichier : mode documentaire local uniquement.","File analysis: local documentary mode only.") else tr("IA désactivée : corpus signé et session autorisée nécessaires.","AI disabled: signed corpus and authorized session required."),fontSize=11.sp)
            Column(Modifier.weight(1f,fill=false).heightIn(max=360.dp).verticalScroll(scroll),verticalArrangement=Arrangement.spacedBy(8.dp)){
                for((index,exchange) in exchanges.withIndex()){
                    HorizontalDivider()
                    Text(tr("Vous","You")+": "+exchange.question,fontWeight=FontWeight.SemiBold)
                    if(index==exchanges.lastIndex){
                        KnowledgeChatAnswer(exchange.answer,french,guidedStatuses,!locked){step,status->
                            val evidence=lastEvidence
                            if(!locked&&evidence!=null&&evidence.queryCodes.isNotEmpty()&&
                                step in KnowledgeGuidedChecks.steps(evidence.hits,french))
                                guidedStatuses=guidedStatuses+(step to status)
                        }
                        exchange.model?.let{ModelDraftAnswer(it,exchange.answer,french)}
                        exchange.ranking?.let{ModelRankingAnswer(it,french)}
                    }
                    else Text(tr("Réponse précédente — "+exchange.answer.intent.name,"Previous answer — "+exchange.answer.intent.name),fontSize=11.sp)
                }
                if(exchanges.isEmpty())Text(tr("Exemples : Que signifie P0300 ? Quels firmwares ? Quelles cartographies ? Sources.",
                    "Examples: What does P0300 mean? Which firmware files? Which calibrations? Sources."),fontSize=12.sp)
            }
            if(lastEvidence!=null&&exchanges.size<KnowledgeDialogue.MAX_TURNS)Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                AssistChip(onClick={question=tr("Sources","Sources")},enabled=!locked,label={Text(tr("Sources","Sources"))})
                AssistChip(onClick={question=tr("Que vérifier","What should I check")},enabled=!locked,label={Text(tr("Contrôles","Checks"))})
                if(lastEvidence?.intent in setOf(KnowledgeChat.Intent.DIAGNOSE,KnowledgeChat.Intent.IDENTITY)||
                    lastEvidence?.intent==KnowledgeChat.Intent.FILE_ANALYSIS&&lastEvidence?.fileEvidence!=null&&lastEvidence?.fileEvidence==attachedFile)AssistChip(onClick={question=tr("Résumé","Summary")},enabled=!locked,label={Text(tr("Résumé","Summary"))})
            }
            if(attachedFile is KnowledgeAssetChatEvidence.Comparison&&exchanges.size<KnowledgeDialogue.MAX_TURNS){
                Text(tr("Comparer les cartographies","Compare calibration maps"),fontSize=12.sp,fontWeight=FontWeight.SemiBold)
                Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    AssistChip(onClick={question=tr("Les tables essence ont-elles changé ?","Have the gasoline maps changed?")},
                        enabled=!locked,label={Text(tr("Essence","Gasoline"))})
                    AssistChip(onClick={question=tr("Les tables éthanol ont-elles changé ?","Have the ethanol maps changed?")},
                        enabled=!locked,label={Text(tr("Éthanol","Ethanol"))})
                }
                Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    AssistChip(onClick={question=tr("Les tables de couple ont-elles changé ?","Have the torque maps changed?")},
                        enabled=!locked,label={Text(tr("Couple","Torque"))})
                    AssistChip(onClick={question=tr("Les tables de puissance ont-elles changé ?","Have the power maps changed?")},
                        enabled=!locked,label={Text(tr("Puissance","Power"))})
                }
            }
            if(lastEvidence?.intent==KnowledgeChat.Intent.DIAGNOSE&&exchanges.size<KnowledgeDialogue.MAX_TURNS){
                AssistChip(onClick={question=tr("Couverture documentaire","Documentary coverage")},enabled=!locked,
                    label={Text(tr("Connaissances manquantes","Missing knowledge"))})
                if(lastEvidence?.queryCodes?.isNotEmpty()==true&&!lastEvidence!!.applicationHelpOnly){
                    AssistChip(onClick={question=tr("Symptôme ","Symptom ")},enabled=!locked,
                        label={Text(tr("Préciser un symptôme","Refine symptom"))})
                    Text(tr("DTC du contexte : ","Context DTCs: ")+lastEvidence!!.queryCodes.sorted().joinToString(),
                        fontSize=11.sp)
                }
            }
            OutlinedTextField(question,{question=it.replace('\n',' ').replace('\r',' ').take(512);failed=false;cancelled=false},
                label={Text(tr("Question technique","Technical question"))},enabled=!locked,
                modifier=Modifier.fillMaxWidth(),maxLines=3,
                isError=question.isNotBlank()&&parsed==null)
            if(question.isNotBlank()&&parsed==null)Text(tr("Question non admise : retirez les identifiants personnels et les liens.",
                "Question not admitted: remove personal identifiers and links."),fontSize=11.sp,color=MaterialTheme.colorScheme.error)
            if(failed)Text(tr("Recherche indisponible.","Search unavailable."),color=MaterialTheme.colorScheme.error)
            if(cancelled)Text(tr("Recherche annulée. Les résultats documentaires déjà affichés sont conservés.",
                "Search cancelled. Documentary results already shown are retained."),fontSize=11.sp)
            if(locked){
                LinearProgressIndicator(Modifier.fillMaxWidth())
                modelProgress?.let{Text(tr("Téléchargé : ","Downloaded: ")+(it/1048576)+" MiB",fontSize=11.sp)}
                TextButton(onClick={activeJob?.cancel()}){Text(tr("Annuler","Cancel"))}
            }
            Button(onClick=::send,enabled=!locked&&parsed!=null&&exchanges.size<KnowledgeDialogue.MAX_TURNS,
                modifier=Modifier.fillMaxWidth()){Text(tr("Envoyer","Send"))}
            if(exchanges.size==KnowledgeDialogue.MAX_TURNS)Text(tr("Limite atteinte : réinitialisez la session.","Limit reached: reset the session."),fontSize=12.sp)
        }
    },confirmButton={TextButton(onClick={activeJob?.cancel();close()}){Text(tr("Fermer","Close"))}},
    dismissButton={TextButton(enabled=!locked,onClick={exchanges=emptyList();lastEvidence=null;guidedStatuses=emptyMap();attachedFile=fileEvidence;modelEnabled=false;rankMode=false;question=if(fileEvidence!=null)tr("Expliquer l’analyse du fichier","Explain file analysis")else initialQuestion.take(512);failed=false;cancelled=false}){Text(tr("Réinitialiser","Reset"))}})
}

@Composable
private fun KnowledgeChatAnswer(answer:KnowledgeChat.Result,french:Boolean,
    guidedStatuses:Map<KnowledgeGuidedChecks.Step,KnowledgeGuidedChecks.Status>,
    guidedEditable:Boolean,
    onGuidedStatus:(KnowledgeGuidedChecks.Step,KnowledgeGuidedChecks.Status)->Unit) {
    fun tr(fr:String,en:String)=if(french)fr else en
    val displayIntent=when{
        answer.intent==KnowledgeChat.Intent.SUMMARY&&answer.familyAssessment!=null->KnowledgeChat.Intent.IDENTITY
        answer.intent==KnowledgeChat.Intent.SUMMARY&&answer.fileEvidence!=null->KnowledgeChat.Intent.FILE_ANALYSIS
        else->answer.intent
    }
    when(displayIntent){
        KnowledgeChat.Intent.FLEXFUEL_WRITE_METHOD->{
            val method=answer.flexFuelWriteMethod
            Text(tr("Écriture FlexFuel sur Camaro 2012 LFX/E39 : état des preuves",
                    "Camaro 2012 LFX/E39 FlexFuel writing: evidence status"),
                fontWeight=FontWeight.Bold)
            if(method==null){
                Text(tr("Cette fiche n'est pas applicable au véhicule sélectionné : Camaro 2012, moteur LFX requis.",
                    "This profile is not applicable to the selected vehicle: Camaro 2012 LFX required."),
                    fontSize=12.sp)
            }else{
                Text(tr(
                    "EFILive (Cal-Flash E39 millésime 2012), BitBox et MD Flasher documentent l'écriture de la zone de calibration par CAN/OBD. Il ne s'agit pas d'une réinjection complète des 3 Mio du firmware, ni d'une preuve d'écriture individuelle.",
                    "EFILive (2012 E39 Cal-Flash), BitBox and MD Flasher document CAN/OBD calibration-area programming. This is not a full 3 MiB firmware overwrite and does not prove individual parameter writes."
                ),fontSize=12.sp)
                Text(tr(
                    "GMLAN 0x3B permet en général une écriture sur identifiant constructeur de 1 octet, mais aucun DID FlexFuel du E39 OS 12648907 n'est qualifié. Ce n'est pas le service UDS 0x2E.",
                    "GMLAN 0x3B generally supports a 1-byte OEM write identifier, but no E39 OS 12648907 FlexFuel DID is qualified. This differs from UDS 0x2E."
                ),fontSize=12.sp)
                Text(tr(
                    "GDS2 : les références Fuel Composition Sensor, Learn, Reset et Alcohol Content sont des observations/fonctions diagnostiques cataloguées ; elles ne prouvent pas l'activation par paramètre ni un DID d'écriture.",
                    "GDS2: Fuel Composition Sensor, Learn, Reset and Alcohol Content are catalogued diagnostic functions/observations; they do not prove a writable activation parameter or DID."
                ),fontSize=12.sp)
                val pairs=method.candidateEditorIdsByRegion
                pairs.entries.sortedBy { it.key.name }.forEach { (region, ids) ->
                    Text("${region.name}: ECM ${ids.sorted().joinToString(", ")}",
                        fontSize=11.sp)
                }
                Text(tr(
                    "Il s'agit des régions du fichier BIN, pas des adresses d'effacement de l'ECU.",
                    "These are BIN file regions, not ECU erase addresses."
                ),fontSize=11.sp)
                when(method.targetOsMatchesReference){
                    true -> Text(tr(
                        "OS lu concordant avec la référence documentaire, pas une autorisation d'écriture.",
                        "Observed OS matches documentary reference, not permission to write."
                    ),fontSize=11.sp)
                    false -> Text(tr(
                        "OS physique différent : ces positions et hypothèses ne sont pas transposables.",
                        "Different physical OS: these positions and assumptions must not be transferred."
                    ),fontSize=11.sp)
                    null -> Text(tr(
                        "OS physique non corroboré : compatibilité réelle indéterminée.",
                        "Physical OS not corroborated: actual compatibility unknown."
                    ),fontSize=11.sp)
                }
                Text(tr(
                    "Écriture ECU désactivée : définition constructeur de la session/zone, checksums, sauvegarde et récupération non qualifiés. IA documentaire uniquement.",
                    "ECU writing disabled: OEM session/area definition, checksums, backup and recovery not qualified. Documentary AI only."
                ),fontSize=12.sp)
            }
            KnowledgeChatChecks(answer.checks,french)
        }
        KnowledgeChat.Intent.FLEXFUEL_COVERAGE->{
            answer.flexFuelCoverage?.let{FlexFuelReviewCoverageSummary(it,french)}
            KnowledgeChatChecks(answer.checks,french)
        }
        KnowledgeChat.Intent.FILE_ANALYSIS->{
            val report=answer.fileEvidence
            if(report==null)Text(tr("Effectuez une identification ou comparaison locale et transmettez explicitement son rapport au chat.","Run local identification or comparison and explicitly share its report with the chat."))
            else{
                if(answer.intent==KnowledgeChat.Intent.SUMMARY)Text(tr("Synthèse du rapport local partagé, sans nouvelle lecture.",
                    "Summary of the shared local report, without a new read."),fontSize=12.sp)
                answer.tableFocus?.let{focus->
                    val result=remember(report,focus){
                        (report as? KnowledgeAssetChatEvidence.Comparison)?.let{
                            runCatching{
                                KnowledgeAssetInsights.analyze(it)
                                FlexFuelComparisonSummary.focus(it.tables,focus)
                            }.getOrNull()
                        }
                    }
                    val label=stringResource(when(focus){
                        FlexFuelComparisonSummary.Focus.ALL->com.camarodiag.gen5.R.string.flexfuel_chat_focus_all
                        FlexFuelComparisonSummary.Focus.GASOLINE->com.camarodiag.gen5.R.string.flexfuel_chat_focus_gasoline
                        FlexFuelComparisonSummary.Focus.ETHANOL->com.camarodiag.gen5.R.string.flexfuel_chat_focus_ethanol
                        FlexFuelComparisonSummary.Focus.TORQUE->com.camarodiag.gen5.R.string.flexfuel_chat_focus_torque
                        FlexFuelComparisonSummary.Focus.POWER->com.camarodiag.gen5.R.string.flexfuel_chat_focus_power
                        FlexFuelComparisonSummary.Focus.GASOLINE_TORQUE->com.camarodiag.gen5.R.string.flexfuel_chat_focus_gasoline_torque
                        FlexFuelComparisonSummary.Focus.ETHANOL_TORQUE->com.camarodiag.gen5.R.string.flexfuel_chat_focus_ethanol_torque
                        FlexFuelComparisonSummary.Focus.GASOLINE_POWER->com.camarodiag.gen5.R.string.flexfuel_chat_focus_gasoline_power
                        FlexFuelComparisonSummary.Focus.ETHANOL_POWER->com.camarodiag.gen5.R.string.flexfuel_chat_focus_ethanol_power
                    })
                    Text(label,fontWeight=FontWeight.Bold)
                    if(result==null||result.documented==0)
                        Text(stringResource(com.camarodiag.gen5.R.string.flexfuel_chat_focus_missing),fontSize=12.sp)
                    else{
                        Text(stringResource(com.camarodiag.gen5.R.string.flexfuel_chat_focus_counts,
                            result.documented,result.changed,result.unchanged,result.notComparable),fontSize=12.sp)
                        result.details.forEach{row->
                            val status=stringResource(when(row.state){
                                FlexFuelComparisonSummary.State.CHANGED->com.camarodiag.gen5.R.string.flexfuel_chat_focus_changed
                                FlexFuelComparisonSummary.State.UNCHANGED->com.camarodiag.gen5.R.string.flexfuel_chat_focus_unchanged
                                FlexFuelComparisonSummary.State.NOT_COMPARABLE->com.camarodiag.gen5.R.string.flexfuel_chat_focus_not_comparable
                            })
                            Text(stringResource(com.camarodiag.gen5.R.string.flexfuel_chat_focus_detail,
                                row.name.localized(french),status),fontSize=11.sp)
                        }
                        if(result.documented>result.details.size)
                            Text(stringResource(com.camarodiag.gen5.R.string.flexfuel_chat_focus_more,
                                result.documented-result.details.size),fontSize=11.sp)
                    }
                    Text(stringResource(com.camarodiag.gen5.R.string.flexfuel_chat_focus_limit),fontSize=11.sp)
                }
                FileEvidenceAnswer(report,french)
            }
            if(report!=null)KnowledgeChatChecks(answer.checks,french)
        }
        KnowledgeChat.Intent.HELP->Text(tr("Décrivez un symptôme, un DTC ou une référence ECU à rechercher.","Describe a symptom, DTC or ECU reference to look up."))
        KnowledgeChat.Intent.EXECUTION_UNAVAILABLE->Text(tr("Ce chat ne peut pas envoyer de commande ECU, programmer ou activer une calibration.",
            "This chat cannot send ECU commands, program or activate a calibration."))
        KnowledgeChat.Intent.IDENTITY->{
            if(answer.intent==KnowledgeChat.Intent.SUMMARY)
                Text(tr("Synthèse du relevé précédent, sans nouvelle lecture.","Summary of the previous reading, without a new read."),fontSize=12.sp)
            if(answer.requiresIdentity)Text(tr("Effectuez une identification ECU physique en lecture seule dans FlexFuel.",
                "Perform physical read-only ECU identification in FlexFuel."))
            else{
                Text(tr("Comparaison des inventaires CALID et CVN indépendants. Aucun appariement par position, aucune preuve d’égalité binaire ni de compatibilité.",
                    "Independent CALID and CVN inventories. No positional pairing, byte equality or compatibility established."),fontSize=12.sp)
                answer.familyAssessment?.let{assessment->
                    Text(when(assessment.candidates.size){
                        0->tr("Famille non identifiée","Family not identified")
                        1->tr("Famille candidate : ","Candidate family: ")+assessment.candidates.single()
                        else->tr("Familles contradictoires ou ambiguës : ","Conflicting or ambiguous families: ")+assessment.candidates.joinToString()
                    },fontWeight=FontWeight.Bold)
                    for(row in assessment.rows){
                        val reported=if(row.reportedByEcu)tr("oui","yes") else tr("non","no")
                        Text(row.family+" · "+tr("nom ECU : ","ECU name: ")+reported+
                            " · OSID: "+row.osReferences+" · CALID/CVN: "+row.inventoryReferences,fontSize=11.sp)
                    }
                    answer.observedOsId?.let{Text("OSID: "+it,fontSize=12.sp)}
                    PublicOsReferenceSummary(assessment,french)
                    Text(tr("Matériel non confirmé. Les sources sont indépendantes ; aucune identité binaire n’est établie.",
                        "Hardware not confirmed. Sources are independent; binary identity is not established."),fontSize=11.sp)
                }
                if(answer.identityLeads.isEmpty()&&answer.familyAssessment?.sourceIds.orEmpty().isEmpty()&&
                    answer.familyAssessment?.publicOsReferences.orEmpty().isEmpty())Text(tr("Aucune correspondance documentaire dans ce périmètre.","No documentary match in this scope."))
                for(lead in answer.identityLeads){
                    Text(lead.reference.family+" · "+lead.reference.id,fontWeight=FontWeight.SemiBold,fontSize=12.sp)
                    Text("CALID: "+lead.matchingCalIds+" · CVN: "+lead.matchingCvns,fontSize=12.sp)
                    if(lead.reportedFamilyConflict)Text(tr("Famille différente du nom ECU : contradiction à vérifier.",
                        "Family differs from the ECU name: conflict requires review."),fontSize=11.sp)
                    if(lead.sameIndependentInventories)Text(tr("Inventaires indépendants identiques ; association CALID/CVN non établie.",
                        "Independent inventories match; CALID/CVN pairing not established."),fontSize=11.sp)
                }
                KnowledgeChatChecks(answer.checks,french)
            }
        }
        KnowledgeChat.Intent.SOURCES,KnowledgeChat.Intent.CHECKS->{
            if(answer.fuelActivationUndetermined){
                Text(tr("État FlexFuel : indéterminé","FlexFuel status: undetermined"),
                    fontWeight=FontWeight.Bold)
                Text(tr("Une référence de cartographie, le PID 51 ou une teneur en éthanol au PID 52 ne prouvent pas l’activation. Vérifiez l’identité physique du calculateur et les données de calibration correspondant à sa version exacte dans FlexFuel.",
                    "A calibration reference, PID 51 or ethanol content from PID 52 does not prove activation. Check the physical ECU identity and calibration evidence for its exact version in FlexFuel."),fontSize=12.sp)
                answer.fuelTableEvidence?.let{FlexFuelTableEvidenceSummary(it,french)}
            }

            if(answer.noPriorContext)Text(tr("Effectuez d’abord une recherche documentaire.","Run a documentary search first."))
            else if(answer.intent==KnowledgeChat.Intent.SOURCES){
                if(answer.sources.isEmpty()&&answer.familyAssessment?.publicOsReferences.orEmpty().isEmpty())
                    Text(tr("Aucune source associée au résultat précédent.","No sources attached to the previous result."))
                answer.familyAssessment?.let{PublicOsReferenceSummary(it,french)}
                for(ref in answer.sources){Text(ref.source.title+" — "+ref.locator,fontSize=12.sp);Text(ref.source.url,fontSize=11.sp)}
            }else{
                answer.familyAssessment?.let{assessment->
                    Text(tr("Contrôler la référence matérielle et l’OSID auprès du calculateur. Un rapprochement documentaire ne suffit pas à autoriser une programmation.",
                        "Verify hardware identification and OSID against the ECU. A documentary match does not establish programming compatibility."),fontSize=12.sp)
                    if(assessment.ambiguous)Text(tr("Résoudre les contradictions avant de sélectionner une calibration.",
                        "Resolve contradictory references before selecting a calibration."),fontSize=12.sp)
                }
                KnowledgeChatChecks(answer.checks,french)
                KnowledgeGuidedChecksPanel(answer.hits,french,guidedStatuses,onGuidedStatus,editable=guidedEditable)
                if(answer.hits.isNotEmpty()){
                    Text(tr("Contrôles et restrictions issus des références précédentes, à confirmer avant intervention.",
                        "Checks and limitations from previous references, to be verified before intervention."),fontSize=12.sp)
                    for(hit in answer.hits){
                        HorizontalDivider()
                        Text(hit.entry.id,fontWeight=FontWeight.SemiBold,fontSize=11.sp)
                        Text(hit.entry.limitations.localized(french),fontSize=12.sp)
                        hit.entry.references.forEach{ref->
                            Text(ref.source.title+" — "+ref.locator,fontSize=11.sp)
                        }
                    }
                }
            }
        }
        KnowledgeChat.Intent.COVERAGE->{
            val coverage=answer.coverage
            if(answer.noPriorContext||coverage==null)Text(tr("Effectuez d’abord une recherche documentaire.","Run a documentary search first."))
            else if(coverage.codes.isEmpty())Text(tr("Aucun DTC cité dans la recherche précédente.","No DTC mentioned in the previous search."))
            else KnowledgeCoverageResults(coverage,french)
        }
        KnowledgeChat.Intent.DIAGNOSE,KnowledgeChat.Intent.SUMMARY->{
            if(answer.intent==KnowledgeChat.Intent.DIAGNOSE&&answer.noPriorContext){
                Text(tr("Sélectionnez d’abord un DTC ou saisissez son code avant de préciser un symptôme.",
                    "Select a DTC or enter its code before refining a symptom."))
                return
            }
            if(answer.intent==KnowledgeChat.Intent.SUMMARY){
                if(answer.noPriorContext){
                    Text(tr("Effectuez d’abord une recherche documentaire.","Run a documentary search first."))
                    return
                }
                Text(tr("Synthèse des pistes précédentes, sans nouvelle lecture du véhicule.","Summary of previous leads, without a new vehicle reading."),fontSize=12.sp)
            }
            if(answer.fuelActivationUndetermined){
                Text(tr("État FlexFuel : indéterminé","FlexFuel status: undetermined"),
                    fontWeight=FontWeight.Bold)
                Text(tr("Une référence de cartographie, le PID 51 ou une teneur en éthanol au PID 52 ne prouvent pas l’activation. Vérifiez l’identité physique du calculateur et les données de calibration correspondant à sa version exacte dans FlexFuel.",
                    "A calibration reference, PID 51 or ethanol content from PID 52 does not prove activation. Check the physical ECU identity and calibration evidence for its exact version in FlexFuel."),fontSize=12.sp)
                answer.fuelTableEvidence?.let{FlexFuelTableEvidenceSummary(it,french)}
            }
            if(answer.applicationHelpOnly){
                Text(tr("Aide à l’utilisation — aucune mesure véhicule analysée.",
                    "Application guidance — no vehicle measurements analyzed."),fontSize=12.sp)
                if(answer.hits.isEmpty())Text(tr("Aucune aide correspondante.","No matching help."))
                for(hit in answer.hits){
                    HorizontalDivider()
                    Text(hit.entry.summary.localized(french))
                    Text(hit.entry.limitations.localized(french),fontSize=12.sp)
                    Text(tr("Source : ","Source: ")+hit.entry.references.joinToString{it.source.title+" — "+it.locator},fontSize=11.sp)
                }
                return
            }
            if(answer.queryCodes.isNotEmpty())Text(tr("Codes cités, non constatés par une lecture physique : ","Question codes, not physically observed: ")+answer.queryCodes.sorted().joinToString(),fontWeight=FontWeight.Bold)
            answer.coverage?.let{KnowledgeCoverageResults(it,french)}
            if(answer.queryCodes.isNotEmpty())
                KnowledgeGuidedChecksPanel(answer.hits,french,guidedStatuses,onGuidedStatus,
                    editable=guidedEditable,initiallyExpanded=false)
            if(answer.hits.isNotEmpty()||answer.communityQuestionLeads.isEmpty())KnowledgeResults(answer.hits,french)
            if(answer.communityQuestionLeads.isNotEmpty()){
                Text(tr("Correspondance avec les codes de la question uniquement ; aucune lecture physique confirmée.","Question-code match only; no physical read confirmed."),fontSize=12.sp)
                KnowledgeCommunityResults(answer.communityQuestionLeads,french)
            }
            KnowledgeChatChecks(answer.checks,french)
        }
        KnowledgeChat.Intent.FIRMWARE,KnowledgeChat.Intent.CALIBRATION->{
            Text(tr("Références disponibles, sans garantie de compatibilité ou d’activation.","Available references, without compatibility or activation guarantees."),fontSize=12.sp)
            if(answer.assets.isEmpty())Text(tr("Aucune référence pour le véhicule sélectionné.","No reference for the selected vehicle."))
            for(row in answer.assets){
                Text(row.reference.family+" · "+row.reference.module,fontWeight=FontWeight.SemiBold)
                Text(listOfNotNull(row.reference.hardware,row.reference.software,row.reference.os).joinToString(" · "),fontSize=12.sp)
                Text(tr("Fichiers référencés : ","Referenced files: ")+row.bindings.size,fontSize=11.sp)
            }
            Text(tr("Utilisez la bibliothèque ECU pour une comparaison locale explicite.","Use the ECU library for an explicit local comparison."),fontSize=11.sp)
        }
    }
}

@Composable
private fun KnowledgeChatChecks(checks:List<KnowledgeDialogue.Check>,french:Boolean){
    fun tr(fr:String,en:String)=if(french)fr else en
    for(check in checks)Text(when(check){
        KnowledgeDialogue.Check.SCOPE->tr("Vérifier le périmètre du véhicule.","Verify vehicle scope.")
        KnowledgeDialogue.Check.COMBINATION->tr("Confirmer les DTC réellement relevés et leurs conditions.","Confirm physically observed DTCs and their conditions.")
        KnowledgeDialogue.Check.FREEZE_FRAME->tr("Examiner les données figées disponibles.","Review available freeze-frame data.")
        KnowledgeDialogue.Check.LIVE_DATA->tr("Examiner les mesures disponibles.","Review available measurements.")
        KnowledgeDialogue.Check.SOURCES->tr("Vérifier la documentation avant toute intervention.","Verify documentation before intervention.")
        KnowledgeDialogue.Check.INSUFFICIENT->tr("Éléments documentaires insuffisants.","Insufficient documentary evidence.")
    },fontSize=12.sp)
}


@Composable
private fun FileEvidenceAnswer(report:KnowledgeAssetChatEvidence,french:Boolean){
    fun tr(fr:String,en:String)=if(french)fr else en
    when(report){
        is KnowledgeAssetChatEvidence.Identification->{
            Text(if(report.matchedCount>0)tr("Le fichier correspond à une empreinte générique indexée.","The file matches an indexed generic digest.")
                else tr("Le fichier n’est pas identifié dans l’index. Cela ne prouve pas qu’il soit modifié.","The file is not identified in the index. This does not prove that it is modified."))
            Text(tr("Références : ","References: ")+report.matchedCount+" · "+tr("affichées : ","shown: ")+report.shownCount)
            Text(tr("Périmètre exact / incomplet / autre : ","Exact / incomplete / other scope: ")+
                report.matchingScope+" / "+report.incompleteScope+" / "+report.otherScope)
            if(report.comparisonCandidateCount>0)Text(tr("Références binaires à comparer, sans mesure de similitude : ","Binary references to compare, without similarity measurement: ")+
                report.displayedComparisonCandidates+" / "+report.comparisonCandidateCount+" · "+tr("même taille : ","same size: ")+report.sameSizeComparisonCandidates,fontSize=12.sp)
            Text(tr("Le nombre de fichiers de même taille n’est pas une mesure de similarité.","The number of same-size files is not a similarity measure."),fontSize=12.sp)
        }
        is KnowledgeAssetChatEvidence.Corroboration->{
            val checked=remember(report){runCatching{KnowledgeTableCorroboration.validate(report.report)}.getOrNull()}
            if(checked==null)Text(tr("Rapport incohérent : interprétation refusée.","Inconsistent report: interpretation refused."),color=MaterialTheme.colorScheme.error)
            else TableCorroborationSummary(checked,french)
        }
        is KnowledgeAssetChatEvidence.GmDpsSource -> {
            val kind=report.kind
            Text(tr("Source GM DPS analysée localement : " + kind.name,
                "Locally reviewed GM DPS source: " + kind.name),
                fontWeight=FontWeight.Bold)
            if(kind==KnowledgeAssetChatEvidence.GmDpsSource.Kind.CONFIGURATION_DOCUMENT){
                Text(tr("Document de configuration candidat, non validé par le schéma.",
                    "Candidate configuration document, not schema validated."),fontSize=12.sp)
                Text(tr("Éléments XML : ","XML elements: ")+report.configurationElements+
                    tr(" · Champs numériques observés : "," · Observed numeric fields: ")+report.configurationNumericFields)
                Text(tr("Mentions documentaires des thèmes recherchés : ","Documentary topic mentions: ")+report.configurationTopicMatches)
                if(report.configurationNumericFieldsTruncated)Text(tr("Inventaire numérique tronqué.","Numeric inventory truncated."))
            }
            if(report.schemaVersion!=null) {
                Text(tr("Version de grammaire XML : ", "XML grammar revision: ") +
                    report.schemaVersion)
                if(report.psaEcoreMarked) Text(tr(
                    "Famille de schémas portant les métadonnées Ecore Psa ; compatibilité Camaro non établie.",
                    "Ecore Psa-marked schema family; Camaro compatibility not established."),
                    fontSize=12.sp)
                if(report.didWriteScopeChoices>0) Text(tr(
                    "Catégories documentaires de portée DID : ",
                    "Documentary DID write-scope categories: ") +
                    report.didWriteScopeChoices)
                if(report.parameterSourceChoices>0) Text(tr(
                    "Sources de paramètres XML définies : ",
                    "XML parameter-source choices: ") +
                    report.parameterSourceChoices)
            }
            if(report.numberedInstructionRecords>0) Text(tr(
                "Enregistrements d’instructions numérotés (non exécutés) : ",
                "Numbered instruction records (not executed): ") +
                report.numberedInstructionRecords)
            if(report.templateCount>0) Text(tr(
                "Modèles de gabarits : ","Archive layout templates: ") +
                report.templateCount + tr(" · Emplacements de calibration décrits : ",
                    " · Described calibration slots: ") + report.calibrationDescriptionCount)
            if(report.moduleLabelMismatch) Text(tr(
                "Les noms des modules BIN/TBL diffèrent ; aucune correction automatique.",
                "The BIN/TBL module labels differ; no automatic normalization."),
                fontSize=12.sp)
            if(report.identicalToSuppliedSample) Text(tr(
                "Empreinte identique à l’exemplaire privé, sans authentification GM.",
                "Fingerprint matches the private sample, not GM authentication."),
                fontSize=12.sp)
            Text(tr("Analyse locale documentaire seulement. Aucun DID, champ E39, commande de programmation, droit de sécurité ou lecture kilométrique physique n’est démontré.",
                "Local documentary review only. No ECU DID, E39 parameter, programming command, security permission or physical mileage is proven."),
                fontSize=12.sp)
        }
        is KnowledgeAssetChatEvidence.VatSource->{
            val checked=remember(report){runCatching{KnowledgeAssetChatEvidence.vatSource(report.report).report}.getOrNull()}
            if(checked==null)Text(tr("Agrégats VAT incohérents.","Inconsistent VAT aggregates."))
            else {
                Text(tr("Source VAT locale : ${checked.groups} groupes et ${checked.records} enregistrements.",
                    "Local VAT source: ${checked.groups} groups and ${checked.records} records."))
                checked.dtc?.let { d ->
                    Text(tr("DTC : ${d.lists} listes et ${d.uniqueRecords} enregistrements distincts, pas nécessairement des codes uniques.",
                        "DTCs: ${d.lists} lists and ${d.uniqueRecords} distinct records, not necessarily unique codes."))
                    if(d.fiveCharMismatches+d.sevenCharMismatches>0)
                        Text(tr("Des champs numériques divergent de la représentation textuelle : les conserver séparément, sans les convertir en commandes.",
                            "Some numeric fields disagree with their text representation: retain them separately, never convert them into commands."))
                }
                checked.directory?.let { d ->
                    if(d.camaro2012.isEmpty())
                        Text(tr("Aucune entrée Camaro 2012 dans le répertoire examiné.","No 2012 Camaro entry in the reviewed directory."))
                    else d.camaro2012.forEach { o ->
                        Text(tr("Répertoire Camaro 2012 (${o.market}) : ${o.engineChoices} choix moteur, ${o.transmissionChoices} choix de boîte. Ce ne sont pas les équipements détectés sur le véhicule.",
                            "2012 Camaro directory (${o.market}): ${o.engineChoices} engine choices, ${o.transmissionChoices} transmission choices. These are not detected vehicle equipment."))
                    }
                }
                checked.navigation?.let { n ->
                    Text(tr("Graphe de navigation : ${n.distinctGraphReferences} relations distinctes, ${n.repeatedGraphReferences} entrées répétées ; ${n.indexedStates} états indexés sur ${n.states}. Ces relations ne prouvent pas des opérations distinctes.",
                        "Navigation graph: ${n.distinctGraphReferences} distinct relations, ${n.repeatedGraphReferences} repeated entries; ${n.indexedStates} indexed states out of ${n.states}. These relations do not establish distinct operations."))
                    Text(tr("Navigation ECU : ${n.ecuIdReferences} références, dont E39 ${n.e39References}, E39A ${n.e39aReferences} (communes ${n.bothFamilyReferences}). Choix documentaires, pas une identification du calculateur connecté.",
                        "ECU navigation: ${n.ecuIdReferences} references, including E39 ${n.e39References}, E39A ${n.e39aReferences} (shared ${n.bothFamilyReferences}). Documentary choices, not identification of the connected controller."))
                }
                checked.functions?.let { f ->
                    Text(tr("Catalogue : ${f.entries} références de fonctions. Les identifiants de catalogue ne sont ni des DID ni des commandes CAN.",
                        "Catalogue: ${f.entries} function references. Catalogue identifiers are neither DIDs nor CAN commands."))
                }
                checked.graph?.let { g ->
                    Text(tr("Graphe VAT : ${g.objects} objets et ${g.arrays} tableaux de références. Les identifiants locaux peuvent se répéter.",
                        "VAT graph: ${g.objects} objects and ${g.arrays} reference arrays. Local identifiers may repeat."))
                    if(g.typedArrayMismatches>0 || g.stringTaggedArrayReferences>0)
                        Text(tr("Les types et références atypiques sont conservés sans réparation. Ils ne constituent pas une définition de communication vérifiée.",
                            "Atypical types and references are retained without repair. They are not verified communication definitions."))
                    Text(tr("Associations documentaires avec le calculateur moteur : ${g.topics.values.sumOf{it.engineRows}} lignes ciblées, pas des capacités uniques.",
                        "Documentary engine-controller associations: ${g.topics.values.sumOf{it.engineRows}} targeted rows, not unique capabilities."))
                    g.definitionAudit?.let { a ->
                        val t=com.camarodiag.gen5.data.obd.VatObjectGraphReview.DefinitionTopic.entries
                        val bcm=a.topics.getValue(t[6]).matchingDefinitions
                        val ipc=a.topics.getValue(t[7]).matchingDefinitions
                        val ecm=a.topics.getValue(t[8]).matchingDefinitions
                        Text(tr("Jointure documentaire Odomètre (sans préfixe ECM) : BCM ${bcm}, IPC ${ipc}, ECM ${ecm} définitions. Des clés peuvent être partagées ; ces comptes ne prouvent ni stockage indépendant ni lecture réelle.",
                            "Documentary Odometer join (without ECM prefix): BCM ${bcm}, IPC ${ipc}, ECM ${ecm} definitions. Keys may be shared; counts prove neither independent storage nor actual reads."))
                        a.odometerAliases?.let { alias ->
                            Text(tr(
                                "Déduplication par position exacte de définition source : ${alias.uniqueDefinitionPositions} objets distincts ; communes BCM/IPC ${alias.sharedBcmIpc}, BCM/ECM ${alias.sharedBcmEcm}, IPC/ECM ${alias.sharedIpcEcm}, aux trois ${alias.sharedAllThree}. Une jointure n’est pas une mesure ECU.",
                                "De-duplicated by exact source definition position: ${alias.uniqueDefinitionPositions} distinct objects; shared BCM/IPC ${alias.sharedBcmIpc}, BCM/ECM ${alias.sharedBcmEcm}, IPC/ECM ${alias.sharedIpcEcm}, all three ${alias.sharedAllThree}. A catalogue join is not an ECU reading."),
                                fontSize=12.sp)
                        }
                        Text(tr("Les définitions FlexFuel correspondent à des libellés, pas à une identification de calibration ni à un droit d’activation.",
                            "FlexFuel definitions match labels, not calibration identity or activation authority."))
                    }
                    g.parentAudit?.let { a ->
                        val odo=a.topics.getValue(com.camarodiag.gen5.data.obd.VatStringTableReview.Topic.ODOMETER)
                        val reset=a.topics.getValue(com.camarodiag.gen5.data.obd.VatStringTableReview.Topic.RESET)
                        if(odo.dataLists>0 && odo.dataLists==odo.freezeFrameLists && odo.controlParameters==0 && odo.otherParents==0)
                            Text(tr("Le libellé exact ECM Odometer est lié uniquement à ${odo.freezeFrameLists} listes de données figées/historique de défauts dans les formes de parents examinées. Ce n’est pas une preuve de lecture en direct.",
                                "The exact ECM Odometer label links only to ${odo.freezeFrameLists} freeze-frame/failure-record lists in the reviewed parent shapes. This is not proof of a live read."))
                        if(reset.controlParameters>0 && reset.dataLists==0 && reset.otherParents==0)
                            Text(tr("La réinitialisation de composition est liée à ${reset.controlParameters} objets de contrôle, pas à une lecture de PID ni à une activation de calibration.",
                                "Composition reset links to ${reset.controlParameters} control objects, not a PID read or calibration activation."))
                    }
                    g.hvacAudit?.let { audit ->
                        val controls=audit.topics.filterKeys { it.ordinal <= com.camarodiag.gen5.data.obd.VatObjectGraphReview.HvacTopic.REAR_DEFOG.ordinal }
                        val linked=controls.count { (_,c) -> c.controlParentsWithDefinition>0 }
                        Text(tr("HVAC : ${linked}/6 familles de commandes avec un parent de pilotage et une définition liés par la même clé et le même libellé. Cela ne prouve pas que le véhicule les accepte.",
                            "HVAC: ${linked}/6 control families with a control parent and definition linked by the same key and label. This does not establish vehicle support."))
                        Text(tr("Les voyants, états de boutons et routines d'apprentissage restent distincts des actions physiques. Aucune commande ECU n'est déduite.",
                            "Indicators, switch states and learning routines remain separate from physical actions. No ECU command is inferred."))
                    }
                    if(g.lfxT43Links+g.lfxFpcmLinks>0)
                        Text(tr("La règle LFX 2012 est reliée aux sélections T43 (${g.lfxT43Links}) et FPCM (${g.lfxFpcmLinks}) ; elle ne prouve pas une activation FlexFuel dans l’ECM.",
                            "The 2012 LFX rule links to T43 (${g.lfxT43Links}) and FPCM (${g.lfxFpcmLinks}) selections; it is not proof of ECM FlexFuel activation."))
                    if(g.zetaE39Conditions>0)
                        Text(tr("Condition Zeta/E39 six cylindres présente dans ${g.zetaE39Conditions} objets. Vérifier séparément le véhicule et la définition de donnée.",
                            "Zeta/six-cylinder E39 condition present in ${g.zetaE39Conditions} objects. Verify the vehicle and data definition separately."))
                }
                val counts=checked.topics
                val flex=listOf(com.camarodiag.gen5.data.obd.VatStringTableReview.Topic.SENSOR,
                    com.camarodiag.gen5.data.obd.VatStringTableReview.Topic.LEARN,
                    com.camarodiag.gen5.data.obd.VatStringTableReview.Topic.RESET,
                    com.camarodiag.gen5.data.obd.VatStringTableReview.Topic.ETHANOL).sumOf{counts.getValue(it).groups}
                if(flex>0)Text(tr("FlexFuel : libellés de diagnostic repérés. Il faut relier leurs définitions aux variantes ECU et distinguer apprentissage et activation de calibration.",
                    "FlexFuel: diagnostic labels found. Link their definitions to ECU variants and distinguish learning from calibration activation."))
                if(counts.getValue(com.camarodiag.gen5.data.obd.VatStringTableReview.Topic.ODOMETER).groups>0)
                    Text(tr("Odomètre : rechercher la définition exacte de lecture, son ECU et son échelle avant toute interprétation.",
                        "Odometer: establish the exact read definition, ECU and scaling before interpretation."))
                if(counts.getValue(com.camarodiag.gen5.data.obd.VatStringTableReview.Topic.HISTORY).groups>0)
                    Text(tr("Historique : relier la définition de donnée à une réponse diagnostique attribuée ; aucune chronologie de flash déduite.",
                        "History: link the data definition to an attributed diagnostic response; no flash chronology inferred."))
                if(counts.getValue(com.camarodiag.gen5.data.obd.VatStringTableReview.Topic.LFX_2012_RULE).groups>0)
                    Text(tr("Règle LFX 2012 présente, mais son lien avec ces fonctions n’est pas établi.",
                        "2012 LFX rule present, but not linked to these functions."))
                Text(tr("Ces indices ne prouvent ni support du véhicule sélectionné, ni disponibilité d’un DID, ni possibilité d’écriture. Aucune commande générée.",
                    "These leads do not prove selected-vehicle support, DID availability or writing capability. No command generated."))
            }
        }
        is KnowledgeAssetChatEvidence.Cohort->CalibrationCohortSummary(report.report,french)
        is KnowledgeAssetChatEvidence.CrossLengthSegmentComparison->{
            val checked=remember(report){
                runCatching { KnowledgeAssetChatEvidence.crossLengthSegmentComparison(report.report).report }
                    .getOrNull()
            }
            if (checked == null)
                Text(tr("Rapport de recouvrement LFX incohérent : interprétation refusée.",
                    "Inconsistent LFX overlap report: interpretation refused."),
                    color=MaterialTheme.colorScheme.error)
            else {
                Text(tr("LFX 2012 E39 — recouvrement entre BIN complet et court",
                    "2012 LFX E39 — full/short BIN overlap"),fontWeight=FontWeight.Bold)
                Text(tr("Tailles réellement lues : ", "Actual source sizes: ")+
                    checked.referenceSize+" / "+checked.candidateSize,fontSize=12.sp)
                Text(tr("Octets comparés dans la zone commune : ", "Bytes compared in overlap: ")+
                    checked.comparedLogicalBytes,fontSize=12.sp)
                Text(tr("Préfixes absents par source : ", "Missing prefixes per source: ")+
                    checked.referenceMissingPrefixBytes+" / "+
                    checked.candidateMissingPrefixBytes,fontSize=12.sp)
                Text(tr("Profils de marqueurs : ", "Marker sets: ")+
                    checked.referenceVariant+" / "+checked.candidateVariant,fontSize=12.sp)
                Text(tr("Différences hors segments : ", "Differences outside segments: ")+
                    checked.precalibrationDifferentBytes,fontSize=12.sp)
                Text(tr("Fenêtres expérimentales comparées (octets) : ",
                    "Experimental candidate-window bytes compared: ")+
                    checked.experimentalWindowComparedBytes,fontSize=12.sp)
                Text(tr("Différences dans ces fenêtres : ",
                    "Differences inside candidate windows: ")+
                    checked.experimentalWindowDifferentBytes,fontSize=12.sp)
                Text(tr("Une égalité des octets candidats ne démontre ni l'activation E85 ni leur sémantique.",
                    "Equal candidate bytes establish neither E85 activation nor field semantics."),
                    fontSize=11.sp)
                for(row in checked.namedSegments)
                    Text(row.segment+": "+row.changedBytes+
                        tr(" octets différents"," differing bytes"),fontSize=12.sp)
                Text(tr("Les 160 octets absents ne sont pas reconstruits. Des régions de calibration concordantes ne prouvent pas des dumps identiques, une version plus récente, un VIN ni une compatibilité ECU ou FlexFuel. Rapport local sans octets sources et sans modèle génératif.",
                    "The missing 160 bytes are not rebuilt. Matching calibration regions do not prove equal raw dumps, newer software, VIN, ECU compatibility or FlexFuel behavior. Local aggregate without source bytes or generative model."),
                    fontSize=11.sp)
            }
        }
        is KnowledgeAssetChatEvidence.SegmentComparison->{
            val checked=remember(report){
                runCatching { KnowledgeAssetChatEvidence.segmentComparison(report.report).report }.getOrNull()
            }
            if (checked == null)
                Text(tr("Rapport de segments incohérent : interprétation refusée.",
                    "Inconsistent segment report: interpretation refused."),
                    color=MaterialTheme.colorScheme.error)
            else {
                Text(tr("2012 LFX E39 : comparaison des six segments observés",
                    "2012 LFX E39: comparison of six observed segments"),fontWeight=FontWeight.Bold)
                Text(tr("Profil documentaire : ", "Documentary marker sets: ")+
                    checked.sourceVariantA+" / "+checked.sourceVariantB,fontSize=12.sp)
                Text(tr("Différences hors segments : ", "Differences outside segments: ")+
                    checked.precalibrationDifferentBytes,fontSize=12.sp)
                Text(tr("Octets candidats comparés / différents : ",
                    "Candidate bytes compared / changed: ")+
                    checked.experimentalWindowComparedBytes+" / "+
                    checked.experimentalWindowDifferentBytes,fontSize=12.sp)
                Text(tr("Les octets candidats ne prouvent pas l'état FlexFuel du véhicule.",
                    "Candidate bytes do not establish the vehicle's FlexFuel state."),fontSize=11.sp)
                for(row in checked.namedSegments)
                    Text(row.segment+": "+row.changedBytes+
                        tr(" octets différents"," differing bytes"),fontSize=12.sp)
                Text(if(checked.namedRegionsIdentical) tr(
                    "Les segments concordent ; les fichiers complets peuvent différer.",
                    "Segments agree; complete files may still differ.")
                    else tr("Les segments de calibration ne sont pas identiques.",
                        "Calibration segments are not identical."),
                    fontSize=12.sp)
                Text(tr("Rapport local borné sans VIN, sans octets ECU ni appel au modèle génératif. Ne prouve ni la fonction FlexFuel des octets, ni la version la plus récente, ni une compatibilité ou autorisation de programmation.",
                    "Bounded local report without VIN, ECU bytes or generative model call. It proves neither FlexFuel byte semantics, newest firmware, nor compatibility or programming authorization."),
                    fontSize=11.sp)
            }
        }
        is KnowledgeAssetChatEvidence.Structure->{
            BinaryStructureSummary(report.report,french)
            Text(tr("Analyse locale sans source documentaire associée.","Local inspection without associated documentary sources."),fontSize=12.sp)
        }
        is KnowledgeAssetChatEvidence.Candidates->{
            val checked=remember(report){runCatching{KnowledgeAssetChatEvidence.validateCandidates(report)}.getOrNull()}
            if(checked==null){
                Text(tr("Rapport incohérent : interprétation refusée.","Inconsistent report: interpretation refused."),color=MaterialTheme.colorScheme.error)
                return
            }
            Text(tr("Références comparées / tentées / recensées : ","References compared / attempted / indexed: ")+
                checked.comparedCount+" / "+checked.attemptedCount+" / "+checked.candidateCount)
            if(checked.unattemptedCount>0)Text(tr("Références non examinées : ","References not examined: ")+checked.unattemptedCount+
                tr(" — le classement ne porte que sur la sélection comparée."," — ranking covers the compared selection only."),fontSize=12.sp)
            for(g in checked.groups){
                Text(if(g.kind=="firmware")"Firmware" else tr("Cartographie","Calibration"),fontWeight=FontWeight.Bold)
                Text(g.rankedCount.toString()+tr(" classées, "," ranked, ")+g.differentSizeCount+
                    tr(" de taille différente, "," of different size, ")+g.unavailableCount+tr(" indisponibles."," unavailable."))
                g.minimumChangedBytes?.let{minimum->
                    val percent=100.0*minimum/checked.localSize
                    Text(tr("Distance minimale : ","Minimum distance: ")+minimum+" / "+checked.localSize+
                        " B ("+String.format(if(french)java.util.Locale.FRANCE else java.util.Locale.ROOT,"%.2f",percent)+
                        " %) · "+tr("références ex æquo : ","tied references: ")+g.closestCount,fontSize=12.sp)
                }
            }
            Text(tr("Distance positionnelle entre fichiers de même type et taille, sans interprétation des zones inconnues.",
                "Positional distance between equal-kind and equal-size files, without interpreting unknown regions."),fontSize=12.sp)
        }
        is KnowledgeAssetChatEvidence.Comparison->{
            val insight=remember(report){runCatching{KnowledgeAssetInsights.analyze(report)}.getOrNull()}
            if(insight==null){
                Text(tr("Rapport incohérent : interprétation refusée.","Inconsistent report: interpretation refused."),color=MaterialTheme.colorScheme.error)
                return
            }
            Text(if(report.identical)tr("Les deux fichiers comparés sont identiques octet par octet.","Both compared files are byte-for-byte identical.")
                else tr("Les deux fichiers comparés présentent des différences.","The compared files differ."))
            Text(tr("Octets modifiés dans la partie commune : ","Changed bytes in common length: ")+report.changedBytes+" · "+tr("plages : ","ranges: ")+report.changedRanges)
            if(report.referenceSize!=report.localSize)Text(tr("Longueurs différentes : une attribution aux zones serait trompeuse.","Different lengths: attributing differences to reference regions would be misleading."))
            else if(report.regions.status==KnowledgeAssetAnalysis.RegionStatus.REFERENCE_REGIONS_ONLY){
                for(row in report.regions.regions)Text(row.kind+" : "+row.changedBytes+" / "+row.comparedBytes+" B")
                Text(tr("Octets différents non classifiés : ","Unclassified changed bytes: ")+report.regions.unclassifiedChangedBytes)
                Text(tr("Ces catégories décrivent la référence, pas la structure validée du fichier local.","These categories describe the reference, not a validated local file layout."),fontSize=12.sp)
            }else Text(tr("Aucune définition de zones vérifiée : pas de classification par zones.","No verified region definition: no region classification."),fontSize=12.sp)
            report.privateDistribution?.let{d->
                Text(stringResource(com.camarodiag.gen5.R.string.flexfuel_archive_distribution,
                    d.changedBlocks,d.comparedBlocks,d.longestChangedRun,d.maxChangedBytesInBlock),fontSize=12.sp)
                Text(stringResource(com.camarodiag.gen5.R.string.flexfuel_archive_distribution_notice),fontSize=11.sp)
            }
            report.crossOsFlexFuel?.let { cross ->
                Text(tr("FlexFuel inter-OS : correspondances structurelles", "Cross-OS FlexFuel: structural matches"),
                    fontWeight=FontWeight.Bold)
                Text("12648907 → ${cross.candidateOs} : ${cross.matchedFields}/7",fontSize=12.sp)
                cross.windows.forEach { window ->
                    Text(window.region + " : " + if (window.uniqueAnchor)
                        "${window.matchedFields} " + tr("champs ; ", "fields; ") +
                        "${window.equalFieldBytes}/${window.comparedFieldBytes} " + tr("octets égaux", "equal bytes")
                    else tr("aucun ancrage unique corroboré", "no corroborated unique anchor"),fontSize=12.sp)
                }
                Text(tr("Ce résultat ne prouve ni le sens des paramètres ni une écriture OBD.",
                    "This does not prove parameter semantics or an OBD write."),fontSize=11.sp)
            }
            AssetInsightsSummary(insight,french)
            ReviewedTableReport(report.tables,french)
            report.tableIdentity?.let{TableIdentityReport(it,french)}
        }
    }
    Text(tr("Ce rapport ne prouve ni l’origine physique, ni une activation E85, ni la compatibilité ou la sûreté d’une programmation.","This report does not establish physical origin, E85 activation, compatibility or programming safety."),fontSize=12.sp)
}


@Composable
private fun ModelDraftAnswer(result:AndroidKnowledgeModel.Result,evidence:KnowledgeChat.Result,french:Boolean){
    fun tr(fr:String,en:String)=if(french)fr else en
    when(result.outcome){
        AndroidKnowledgeModel.Outcome.NO_EVIDENCE->Text(tr("Aucune source admissible pour une synthèse générative.","No admissible source for generative synthesis."),fontSize=11.sp)
        AndroidKnowledgeModel.Outcome.UNAVAILABLE,AndroidKnowledgeModel.Outcome.FAILED->Text(tr("Synthèse locale indisponible ; résultat documentaire conservé.","Local synthesis unavailable; documentary result retained."),fontSize=11.sp)
        AndroidKnowledgeModel.Outcome.GENERATED->{
            val draft=result.draft?:return
            HorizontalDivider()
            Text(tr("Brouillon IA non vérifié","Unverified AI draft"),fontWeight=FontWeight.Bold)
            Text(tr("Hypothèses reformulées à partir des sources, à vérifier indépendamment. Les références ne garantissent pas la justesse de la reformulation.",
                "Hypotheses reformulated from sources, requiring independent verification. References do not guarantee the accuracy of the reformulation."),fontSize=11.sp)
            for(claim in draft.claims){
                Text(claim.text,fontSize=12.sp)
                val refs=evidence.hits.filter{it.entry.id in claim.recordIds}.flatMap{it.entry.references}.distinct()
                for(ref in refs.take(8)){
                    Text(ref.source.title+" — "+ref.locator,fontSize=11.sp)
                }
            }
        }
    }
}

@Composable
private fun ModelRankingAnswer(result:AndroidKnowledgeModel.RankingResult,french:Boolean){
    fun tr(fr:String,en:String)=if(french)fr else en
    when(result.outcome){
        AndroidKnowledgeModel.Outcome.GENERATED->{
            Text(tr("Classement Gemini Nano — non vérifié","Gemini Nano ranking — unverified"),fontWeight=FontWeight.Bold,fontSize=12.sp)
            Text(tr("Les pistes et contrôles d’origine restent disponibles. Les suggestions ne prouvent pas le diagnostic.","Original leads and checks remain available. Suggestions do not establish a diagnosis."),fontSize=11.sp)
            result.selection?.let{
                Text(tr("Contrôles suggérés par le modèle :","Model-suggested checks:"),fontSize=11.sp)
                KnowledgeChatChecks(it.suggestedChecks,french)
            }
        }
        AndroidKnowledgeModel.Outcome.NO_EVIDENCE->Text(tr("Aucune piste admissible au classement IA.","No lead eligible for AI ranking."),fontSize=11.sp)
        else->Text(tr("Classement IA indisponible ; résultat documentaire conservé.","AI ranking unavailable; documentary result retained."),fontSize=11.sp)
    }
}

@Composable
internal fun AssetInsightsSummary(insight:KnowledgeAssetInsights.Report,french:Boolean){
    fun tr(fr:String,en:String)=if(french)fr else en
    Text(tr("Partie commune : ","Common length: ")+insight.commonBytes+" B · "+
        tr("écarts : ","differences: ")+String.format(if(french)java.util.Locale.FRANCE else java.util.Locale.ROOT,"%.2f",insight.differencePercent)+" %",fontSize=12.sp)
    if(insight.appendedBytes>0||insight.missingBytes>0)Text(tr("Octets supplémentaires / manquants : ","Appended / missing bytes: ")+
        insight.appendedBytes+" / "+insight.missingBytes,fontSize=12.sp)
    insight.coverage?.let{coverage->
        Text(tr("Couverture des zones de référence : ","Reference region coverage: ")+coverage.classifiedBytes+"/"+coverage.totalBytes+" B",fontSize=12.sp)
        Text(tr("Écarts classifiés : ","Classified differences: ")+coverage.classifiedChangedBytes+"/"+insight.changedBytes,fontSize=12.sp)
        if(coverage.unclassifiedChangedBytes>0)Text(tr("Une partie des écarts reste sans interprétation documentaire.","Some differences lack documentary interpretation."),fontSize=11.sp)
        if(insight.affectedRegions.isNotEmpty())Text(tr("Zones de référence touchées : ","Affected reference regions: ")+insight.affectedRegions.joinToString(),fontSize=12.sp)
    }
    if(insight.tableStatus==KnowledgeTableComparison.Status.REVIEWED_PAIR){
        val t=insight.tables
        Text(tr("Tables alignées modifiées / inchangées : ","Aligned changed / unchanged tables: ")+t.alignedChanged+" / "+t.alignedUnchanged,fontSize=12.sp)
        Text(tr("Axes non alignés / données invalides : ","Unaligned axes / invalid data: ")+t.axesUnaligned+" / "+t.invalidNumeric,fontSize=12.sp)
    }
    Text(tr("Le pourcentage d’écarts binaires ne mesure ni la compatibilité ni un changement de comportement.","Binary difference percentage measures neither compatibility nor behavioral change."),fontSize=11.sp)
}

/** Same detached statistics in archive and technical chat. */
@Composable
internal fun CalibrationCohortSummary(report:com.camarodiag.gen5.data.obd.CalibrationCohortComparer.Report,french:Boolean){
    fun tr(fr:String,en:String)=if(french)fr else en
    val checked=remember(report){runCatching{com.camarodiag.gen5.data.obd.CalibrationCohortComparer.validate(report)}.getOrNull()}
    if(checked==null){
        Text(tr("Rapport incohérent : interprétation refusée.","Inconsistent report: interpretation refused."),color=MaterialTheme.colorScheme.error)
        return
    }
    Text(tr("Comparaison collective locale","Local collective comparison"),fontWeight=FontWeight.Bold)
    Text(tr("Variantes distinctes : ","Distinct alternatives: ")+checked.candidateCount+" · "+
        tr("octets comparés : ","bytes compared: ")+checked.commonBytes,fontSize=12.sp)
    Text(tr("Inchangés dans toutes les variantes : ","Unchanged in all alternatives: ")+checked.unchangedBytes,fontSize=12.sp)
    Text(tr("Modifiés dans certaines variantes : ","Changed in some alternatives: ")+checked.partialChangedBytes,fontSize=12.sp)
    Text(tr("Modifiés partout, même valeur : ","Changed everywhere, same value: ")+checked.unanimousChangedBytes,fontSize=12.sp)
    Text(tr("Modifiés partout, valeurs divergentes : ","Changed everywhere, divergent values: ")+checked.conflictingChangedBytes,fontSize=12.sp)
    for((n,count) in checked.changedByExactly.withIndex()){
        Text(tr("Nombre de variantes modifiées : ","Number of changed alternatives: ")+n+" · "+count+" B",fontSize=11.sp)
    }
    Text(tr("Accord binaire positionnel seulement. Aucune fonction moteur, table ou compatibilité établie.",
        "Positional binary agreement only. No engine function, table or compatibility established."),fontSize=11.sp)
}

@Composable
internal fun FlexFuelReviewCoverageSummary(report:FlexFuelKnowledge.ReviewCoverageReport,french:Boolean){
    val rows=report.rows
    fun tr(fr:String,en:String)=if(french)fr else en
    Text(tr("Couverture documentaire FlexFuel","FlexFuel documentary coverage"),fontWeight=FontWeight.Bold)
    if(rows.isEmpty())Text(tr("Aucun périmètre exact E39/E39A documenté pour ce moteur et cette année.",
        "No exact documented E39/E39A scope for this engine and year."))
    for(row in rows){
        Text(row.family+" · "+row.fuel,fontWeight=FontWeight.SemiBold)
        Text(tr("Objets éligibles / recoupables sur mobile : ","Eligible objects / eligible for mobile corroboration: ")+
            row.eligibleObjects+" / "+row.reviewedObjects,fontSize=12.sp)
        Text(tr("Paires proposées (nouvelles / extensions) : ","Suggested pairs (new / extensions): ")+
            row.proposedNewPairs+" / "+row.proposedExtensions,fontSize=12.sp)
        if(row.ambiguousPairs>0)Text(tr("Paires ambiguës écartées : ","Ambiguous pairs excluded: ")+row.ambiguousPairs,fontSize=11.sp)
        if(row.searchLimited)Text(tr("Sélection limitée, couverture non exhaustive.","Bounded selection, not exhaustive coverage."),fontSize=11.sp)
    }
    if(report.scopeListLimited)Text(tr("Périmètres affichés / recensés : ","Displayed / indexed scopes: ")+rows.size+" / "+report.scopeCount,fontSize=11.sp)
    Text(tr("Périmètre de références génériques uniquement. Aucune compatibilité ou activation confirmée.",
        "Generic reference scope only. No compatibility or activation confirmed."),fontSize=11.sp)
}
