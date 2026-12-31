package com.camarodiag.gen5.knowledge

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Explicit standing participation, then a single technical confirmation.
 * Nothing is uploaded simply by asking an AI question or scanning a car. */
@Composable
internal fun CommunityContributionPanel(client:CommunityContributionClient,corpus:KnowledgeCorpus?,
    context:KnowledgeContext,french:Boolean,initialCodes:List<String> = emptyList(),initialObservation:String = "",
    flexFuelReview:Boolean=false,initialReviewScope:KnowledgeTableReviewTargets.FuelScope?=null,
    reviewOnly:Boolean=false,close:()->Unit){
    // Replacing a vehicle, account or prefilled result replaces the form and
    // cancels its old UI scope. A normal corpus refresh retains an unfinished
    // form and its request ID but re-evaluates the available sources.
    key(client,context,initialCodes,initialObservation,flexFuelReview,initialReviewScope,reviewOnly){
        CommunityContributionPanelContent(client,corpus,context,french,initialCodes,initialObservation,
            flexFuelReview,initialReviewScope,reviewOnly,close)
    }
}

@Composable
private fun CommunityContributionPanelContent(client:CommunityContributionClient,corpus:KnowledgeCorpus?,
    context:KnowledgeContext,french:Boolean,initialCodes:List<String>,initialObservation:String,
    flexFuelReview:Boolean,initialReviewScope:KnowledgeTableReviewTargets.FuelScope?,
    reviewOnly:Boolean,close:()->Unit){
    fun tr(fr:String,en:String)=if(french)fr else en
    val scope=rememberCoroutineScope()
    var permission by remember{mutableStateOf<CommunityPermission?>(null)}
    var reviews by remember{mutableStateOf<List<CommunityReview>>(emptyList())}
    var nextOffset by remember{mutableStateOf<Int?>(null)}
    var detail by remember{mutableStateOf<CommunityReviewDetail?>(null)}
    var busy by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf(false)}
    var notice by remember{mutableStateOf("")}
    var codes by remember{mutableStateOf(initialCodes.joinToString(" "))}
    var observation by remember{mutableStateOf(initialObservation)}
    var comparisonConfirmed by remember{mutableStateOf(false)}
    var resolution by remember{mutableStateOf("")}
    var references by remember{mutableStateOf<Set<String>>(emptySet())}
    var requestId by remember{mutableStateOf(CommunityContributionContract.newRequestId())}
    var submitted by remember{mutableStateOf<CommunityReview?>(null)}
    var pendingChoice by remember{mutableStateOf<Boolean?>(null)}
    var pendingWithdraw by remember{mutableStateOf<CommunityReview?>(null)}
    var fuelScopes by remember(corpus,context,flexFuelReview){mutableStateOf<List<KnowledgeTableReviewTargets.FuelScope>?>(null)}
    var selectedFuelScope by remember(corpus,context,flexFuelReview){mutableStateOf<KnowledgeTableReviewTargets.FuelScope?>(null)}
    var scopeFailed by remember(corpus,context,flexFuelReview){mutableStateOf(false)}
    LaunchedEffect(corpus,context,flexFuelReview,initialReviewScope){
        if(flexFuelReview&&corpus!=null){
            try{
                val choices=withContext(Dispatchers.Default){KnowledgeTableReviewTargets.flexFuelScopes(corpus.assets,context)}
                fuelScopes=choices
                if(selectedFuelScope==null&&initialReviewScope in choices)selectedFuelScope=initialReviewScope
            }
            catch(e:CancellationException){throw e}
            catch(_:Exception){scopeFailed=true}
        }
    }
    var tableScan by remember(corpus,context,flexFuelReview,selectedFuelScope){mutableStateOf<KnowledgeTableReviewTargets.Selection?>(null)}
    var tableScanFailed by remember(corpus,context,flexFuelReview,selectedFuelScope){mutableStateOf(false)}
    LaunchedEffect(corpus,context,flexFuelReview,selectedFuelScope){
        val selected=selectedFuelScope
        if(!flexFuelReview||selected!=null){
            try{tableScan=corpus?.let{withContext(Dispatchers.Default){
                if(flexFuelReview)KnowledgeTableReviewTargets.selectFlexFuel(it.assets,context,requireNotNull(selected))
                else KnowledgeTableReviewTargets.select(it.assets,context)
            }}}
            catch(e:CancellationException){throw e}
            catch(_:Exception){tableScanFailed=true}
        }
    }
    val tableTargets=tableScan?.targets.orEmpty()
    var tableSelection by remember(tableTargets,selectedFuelScope){mutableStateOf<KnowledgeTableReviewTargets.Target?>(null)}
    var tableRequestId by remember(tableTargets,selectedFuelScope){mutableStateOf(CommunityContributionContract.newRequestId())}
    var tableSubmitted by remember(tableTargets,selectedFuelScope){mutableStateOf<CommunityReview?>(null)}
    var showTableTargets by remember{mutableStateOf(reviewOnly)}
    // A changed form receives a new request ID. A lost acknowledgement for
    // an unchanged form is retried using the original ID, not a second job.
    fun changed(){requestId=CommunityContributionContract.newRequestId();submitted=null;notice="";error=false;comparisonConfirmed=false}
    fun refresh(){
        if(busy)return
        busy=true;error=false
        scope.launch{
            try{
                permission=withContext(Dispatchers.IO){client.participation()}
                val page=withContext(Dispatchers.IO){client.reviews()}
                reviews=page.rows;nextOffset=page.nextOffset
            }catch(e:CancellationException){throw e}
            catch(_:Exception){error=true}
            finally{busy=false}
        }
    }
    fun perform(block:suspend ()->Unit){
        if(busy)return
        busy=true;error=false;notice=""
        scope.launch{
            try{block()}
            catch(e:CancellationException){throw e}
            catch(_:Exception){error=true}
            finally{busy=false}
        }
    }
    suspend fun reload(){
        permission=withContext(Dispatchers.IO){client.participation()}
        val page=withContext(Dispatchers.IO){client.reviews()}
        reviews=page.rows;nextOffset=page.nextOffset
    }
    LaunchedEffect(client){refresh()}
    val parsedCodes=remember(codes){runCatching{CommunityContributionContract.codes(codes)}.getOrNull()}
    // Offer only IDs of sources actually present in the selected documentary
    // result. A selected source is not proof of repair or independent review.
    var offered by remember(corpus,context,parsedCodes){mutableStateOf<List<KnowledgeReference>>(emptyList())}
    LaunchedEffect(corpus,context,parsedCodes){
        offered=emptyList()
        val current=parsedCodes
        if(corpus!=null&&!current.isNullOrEmpty()){
            val hits=withContext(Dispatchers.Default){KnowledgeIndex.diagnose(corpus,current.toSet(),context)}
            offered=hits.flatMap{it.entry.references}.distinctBy{it.source.id}
                .filter{CommunityContributionContract.admissibleReference(it.source.id)}.take(12)
        }
    }
    val valid=remember(corpus,context,requestId,parsedCodes,references,observation,resolution,offered){
        corpus!=null&&parsedCodes!=null&&references.all { id->offered.any{it.source.id==id} }&&runCatching{
            CommunityContributionContract.proposal(context,requestId,parsedCodes,references.toList(),observation,resolution)
        }.isSuccess
    }
    val p=permission
    AlertDialog(onDismissRequest={if(!busy)close()},title={Text(tr("Participation communautaire","Community participation"))},text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text(tr("L’IA reste accessible sans participer. Si vous participez, les résultats techniques que vous confirmez entrent dans un processus de validation indépendant.",
                "AI remains available without participation. If enabled, technical results you confirm enter an independent review process."),fontSize=12.sp)
            Text(tr("Aucun VIN, identifiant de compte, trace brute ni donnée personnelle dans Knowledge. Les propositions restent privées avant validation. Les données déjà publiées et anonymisées ne peuvent pas toujours être retirées.",
                "No VIN, account ID, raw trace or personal data in Knowledge. Proposals remain private until reviewed. Already published anonymous knowledge cannot always be recalled."),fontSize=12.sp)
            if(p==null)Text(tr("État de participation à vérifier.","Participation status not loaded."))
            else{
                Text(if(p.enabled)tr("Participation activée","Participation enabled") else tr("Participation désactivée","Participation disabled"),
                    fontWeight=FontWeight.Bold)
                if(p.cancellationPending>0)Text(tr("Annulation non encore confirmée : ","Cancellation not yet confirmed: ")+p.cancellationPending,
                    color=MaterialTheme.colorScheme.error,fontSize=12.sp)
                if(!p.enabled&&p.cancellationPending==0){
                    Button(onClick={pendingChoice=true},enabled=!busy,modifier=Modifier.fillMaxWidth()){
                        Text(tr("Participer","Participate"))
                    }
                    if(p.revision==0L)OutlinedButton(onClick={pendingChoice=false},enabled=!busy,modifier=Modifier.fillMaxWidth()){
                        Text(tr("Continuer sans participer","Continue without participating"))
                    }
                }else OutlinedButton(onClick={pendingChoice=false},enabled=!busy,modifier=Modifier.fillMaxWidth()){
                    Text(if(p.cancellationPending>0)tr("Reprendre l’annulation","Retry cancellation") else tr("Désactiver la participation","Disable participation"))
                }
            }
            if(p?.enabled==true&&p.cancellationPending==0&&corpus==null)Text(tr("Synchronisez un corpus signé pour proposer un résultat. Le retrait et les réglages restent accessibles.","Sync a signed corpus to submit an outcome. Withdrawal and settings remain available."),fontSize=12.sp)
            if(!reviewOnly&&p?.enabled==true&&p.cancellationPending==0&&corpus!=null){
                HorizontalDivider()
                Text(tr("Confirmer une résolution technique","Confirm a technical resolution"),fontWeight=FontWeight.Bold)
                Text(listOf(context.make,context.model,context.year?.toString().orEmpty(),context.engine).joinToString(" · "),fontSize=12.sp)
                Text(tr("Décrivez uniquement le constat et le résultat réellement vérifiés. Ne collez pas de rapport, de VIN, de coordonnées ni de conversation.",
                    "Describe only the verified observation and outcome. Do not paste reports, VINs, contact details or conversations."),fontSize=12.sp)
                if(initialObservation.isNotEmpty()){
                    Text(tr("Constat prérempli depuis la comparaison, sans preuve de réparation. Complétez la solution réellement appliquée et vérifiez le résultat.",
                        "Observation prefilled from comparison, without proof of repair. Enter the actual solution and verify its outcome."),fontSize=12.sp)
                }
                OutlinedTextField(codes,{codes=it.take(80);references=emptySet();changed()},label={Text(tr("DTC constatés (facultatifs)","Observed DTCs (optional)"))},
                    singleLine=true,isError=parsedCodes==null,enabled=!busy,modifier=Modifier.fillMaxWidth())
                if(references.any { id->offered.none{it.source.id==id} })TextButton(enabled=!busy,onClick={references=emptySet();changed()}){Text(tr("Effacer les références devenues indisponibles","Clear unavailable references"))}
                for(ref in offered){
                    Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){
                        Checkbox(checked=ref.source.id in references,
                            enabled=!busy&&(ref.source.id in references||references.size<8),
                            onCheckedChange={selected->references=if(selected)references+ref.source.id else references-ref.source.id;changed()})
                        Text(ref.source.title,fontSize=11.sp,modifier=Modifier.weight(1f))
                    }
                }
                OutlinedTextField(observation,{observation=it.replace('\n',' ').replace('\r',' ').take(600);changed()},
                    label={Text(tr("Constat technique","Technical observation"))},enabled=!busy,modifier=Modifier.fillMaxWidth())
                OutlinedTextField(resolution,{resolution=it.replace('\n',' ').replace('\r',' ').take(1000);changed()},
                    label={Text(tr("Solution et résultat vérifié","Solution and verified outcome"))},enabled=!busy,modifier=Modifier.fillMaxWidth())
                if(initialObservation.isNotEmpty()){
                    Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){
                        Checkbox(checked=comparisonConfirmed,onCheckedChange={comparisonConfirmed=it},enabled=!busy)
                        Text(tr("Je confirme avoir vérifié le résultat technique décrit et la solution appliquée.",
                            "I confirm that I verified the described technical outcome and the applied solution."),fontSize=12.sp,modifier=Modifier.weight(1f))
                    }
                }
                Button(enabled=!busy&&valid&&submitted==null&&(initialObservation.isEmpty()||comparisonConfirmed),onClick={
                    val dtcs=parsedCodes?:return@Button
                    val id=requestId;val refs=references.toList();val obs=observation;val sol=resolution
                    perform{
                        submitted=withContext(Dispatchers.IO){client.submit(context,id,dtcs,refs,obs,sol)}
                        notice=tr("Résultat transmis pour validation, pas encore publié.","Outcome submitted for review, not yet published.")
                        reload()
                    }
                },modifier=Modifier.fillMaxWidth()){
                    Text(tr("Confirmer le résultat et transmettre","Confirm outcome and submit"))
                }
                if(submitted!=null)TextButton(enabled=!busy,onClick={
                    observation="";resolution="";codes="";references=emptySet();changed()
                }){Text(tr("Nouveau résultat","New outcome"))}
            }
            if(p?.enabled==true&&p.cancellationPending==0&&corpus!=null){
                HorizontalDivider()
                Text(tr("Enrichir les définitions de cartographie","Improve calibration definitions"),fontWeight=FontWeight.Bold)
                Text(tr("Demandez une revue documentaire de deux références génériques du catalogue. Aucun fichier local, empreinte ou résultat binaire n’est transmis.",
                    "Request a documentary review of two generic catalogue references. No local file, fingerprint or binary result is submitted."),fontSize=12.sp)
                if(flexFuelReview){
                    Text(tr("Sélectionnez le carburant documenté et la famille des références, sans présumer du carburant actuel du véhicule.",
                        "Select the documented fuel and reference family, without assuming the vehicle's current fuel."),fontSize=11.sp)
                    when{
                        scopeFailed->Text(tr("Périmètres indisponibles.","Scopes unavailable."),fontSize=12.sp)
                        fuelScopes==null->Text(tr("Recherche des périmètres…","Finding scopes…"),fontSize=12.sp)
                        fuelScopes.orEmpty().isEmpty()->Text(tr("Aucun périmètre E39/E39A documenté dans le corpus.","No documented E39/E39A scope in the corpus."),fontSize=12.sp)
                    }
                    for(choice in fuelScopes.orEmpty()){
                        FilterChip(selected=selectedFuelScope==choice,enabled=!busy,onClick={
                            selectedFuelScope=choice;showTableTargets=false;notice="";error=false
                        },label={Text(choice.family+" · "+choice.fuel)})
                    }
                }
                if(flexFuelReview&&selectedFuelScope==null)Text(tr("Choisissez un périmètre pour rechercher les paires.","Choose a scope to find pairs."),fontSize=12.sp)
                else if(tableScanFailed)Text(tr("Sélection documentaire indisponible.","Documentary selection unavailable."),fontSize=12.sp)
                else if(tableScan==null)Text(tr("Recherche des références documentaires…","Finding documentary references…"),fontSize=12.sp)
                else{
                    val scan=requireNotNull(tableScan)
                    Text(tr("Références binaires distinctes / paires proposées : ","Distinct binary references / proposed pairs: ")+scan.eligibleObjectCount+" / "+scan.targets.size,fontSize=11.sp)
                    if(scan.truncated)Text(tr("Sélection limitée ; d’autres paires peuvent exister.","Bounded selection; other pairs may exist."),fontSize=11.sp)
                    if(scan.ambiguousPairCount>0)Text(tr("Paires contradictoires écartées : ","Conflicting pairs excluded: ")+scan.ambiguousPairCount,fontSize=11.sp)
                }
                if(tableScan!=null&&tableTargets.isEmpty())Text(tr("Aucune paire documentaire exacte disponible pour ce périmètre.","No exact documentary pair available for this scope."),fontSize=12.sp)
                else if(tableScan!=null) {
                    TextButton(enabled=!busy,onClick={showTableTargets=!showTableTargets}){
                        Text(if(showTableTargets)tr("Masquer les paires","Hide pairs")else tr("Choisir une paire documentaire","Choose documentary pair"))
                    }
                    if(showTableTargets)for(target in tableTargets){
                        Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){
                            RadioButton(selected=tableSelection?.key==target.key,enabled=!busy,onClick={
                                if(tableSelection?.key!=target.key){
                                    tableSelection=target;tableRequestId=CommunityContributionContract.newRequestId();tableSubmitted=null;notice="";error=false
                                }
                            })
                            Column(Modifier.weight(1f)){
                                Text(target.firstReference.family+" · "+target.firstReference.module+" · OS "+(target.firstReference.os?:"?"),fontSize=12.sp)
                                Text((target.firstReference.software?:"?")+" / "+(target.secondReference.software?:"?")+" · "+
                                    target.first.id.takeLast(8)+" / "+target.second.id.takeLast(8),fontSize=11.sp)
                                Text(tr("Tables déjà documentées : ","Already documented tables: ")+target.existingTableCount+" · "+tr("sources communes : ","shared sources: ")+target.sharedSourceCount,fontSize=11.sp)
                                if(target.intermediateObjectCount>0)Text(tr("Binaires intermédiaires documentés : ","Documented intermediary binaries: ")+target.intermediateObjectCount,fontSize=11.sp)
                            }
                        }
                    }
                    if(tableSelection!=null)Text(tr("Paire sélectionnée : ","Selected pair: ")+tableSelection!!.key.joinToString(" / "){it.takeLast(8)},fontSize=11.sp)
                    Button(enabled=!busy&&tableSelection!=null&&tableSubmitted==null,onClick={
                        val target=tableSelection?:return@Button
                        val id=tableRequestId
                        perform{
                            tableSubmitted=withContext(Dispatchers.IO){client.requestTableReview(id,target.first.id,target.second.id)}
                            notice=tr("Demande documentaire transmise. Une revue indépendante reste nécessaire.",
                                "Documentary request submitted. Independent review is still required.")
                            reload()
                        }
                    },modifier=Modifier.fillMaxWidth()){Text(tr("Demander la revue des cartographies","Request calibration review"))}
                }
            }
            HorizontalDivider()
            Text(tr("Mes contributions","My contributions"),fontWeight=FontWeight.Bold)
            if(reviews.isEmpty())Text(tr("Aucune contribution affichée.","No contributions displayed."),fontSize=12.sp)
            for(row in reviews){
                Text(communityReviewLabel(row.status,french),fontWeight=FontWeight.SemiBold,fontSize=12.sp)
                Text(row.id,fontSize=10.sp)
                if(row.status=="approval_required"){
                    Text(when(row.route){
                        "technical"->tr("Confirmation technique demandée.","Technical confirmation requested.")
                        "privacy_remediation"->tr("Confidentialité ou généralisation à vérifier indépendamment.","Privacy or generalization requires independent review.")
                        "rights_review"->tr("Droits de redistribution à vérifier.","Redistribution rights require review.")
                        "documentary_table_review"->tr("Revue indépendante de définitions de cartographie, sans fichier utilisateur.","Independent review of calibration definitions, without user files.")
                        else->tr("Évaluation indépendante nécessaire.","Independent evaluation required.")
                    },fontSize=11.sp)
                    if(row.canConfirm)OutlinedButton(enabled=!busy,onClick={perform{detail=withContext(Dispatchers.IO){client.detail(row.id)}}}){
                        Text(tr("Examiner le résultat à confirmer","Review outcome to confirm"))
                    }
                }
                if(row.status=="documentary_resolved"){
                    Text(tr("Nouvelles tables documentées : ","New documented tables: ")+row.addedTableCount+
                        " · "+tr("version signée : ","signed release: ")+row.coverageSequence,fontSize=11.sp)
                    Text(tr("Synchronisez Knowledge pour récupérer les définitions. Aucun fichier utilisateur publié.","Sync Knowledge to retrieve the definitions. No user file published."),fontSize=11.sp)
                }
                if(row.status !in setOf("published","documentary_resolved","withdrawn","rejected"))TextButton(enabled=!busy,onClick={pendingWithdraw=row}){
                    Text(tr("Retirer cette contribution","Withdraw contribution"))
                }
            }
            nextOffset?.let{offset->
                TextButton(enabled=!busy,onClick={perform{
                    val page=withContext(Dispatchers.IO){client.reviews(offset)}
                    reviews=(reviews+page.rows).distinctBy{it.id};nextOffset=page.nextOffset
                }}){Text(tr("Afficher la suite","Load more"))}
            }
            if(error)Text(tr("Opération non confirmée. Actualisez l’état avant de réessayer ; un résultat déjà transmis n’est pas renvoyé avec un nouvel identifiant.",
                "Operation not confirmed. Refresh status before retrying; an already submitted outcome is not resent with a new ID."),fontSize=12.sp,color=MaterialTheme.colorScheme.error)
            if(notice.isNotBlank())Text(notice,fontSize=12.sp)
            if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
            TextButton(enabled=!busy,onClick=::refresh){Text(tr("Actualiser","Refresh"))}
        }
    },confirmButton={TextButton(enabled=!busy,onClick=close){Text(tr("Fermer","Close"))}})
    pendingChoice?.let{choice->AlertDialog(onDismissRequest={pendingChoice=null},
        title={Text(if(choice)tr("Activer la participation ?","Enable participation?") else tr("Désactiver la participation ?","Disable participation?"))},
        text={Text(if(choice)tr("Une seule autorisation pour les futurs résultats techniques que vous confirmez. Vous pouvez la désactiver à tout moment.",
            "One standing authorization for future technical outcomes you confirm. You can disable it at any time.")
            else tr("Les publications non terminées seront annulées si elles n’ont pas déjà abouti. L’IA reste accessible.",
                "Unfinished publications will be cancelled if they have not already completed. AI remains available."))},
        confirmButton={TextButton(onClick={pendingChoice=null;perform{
            permission=withContext(Dispatchers.IO){client.setParticipation(choice)};reload()
        }}){Text(tr("Confirmer","Confirm"))}},
        dismissButton={TextButton(onClick={pendingChoice=null}){Text(tr("Annuler","Cancel"))}})}
    pendingWithdraw?.let{row->AlertDialog(onDismissRequest={pendingWithdraw=null},title={Text(tr("Retirer la contribution ?","Withdraw contribution?"))},
        text={Text(tr("Le retrait doit être confirmé par le service. Une publication déjà réalisée ne peut pas être rappelée.",
            "Withdrawal must be confirmed by the service. An already completed publication cannot be recalled."))},
        confirmButton={TextButton(onClick={pendingWithdraw=null;perform{
            withContext(Dispatchers.IO){client.withdraw(row.id,row.revision)};reload()
        }}){Text(tr("Retirer","Withdraw"))}},dismissButton={TextButton(onClick={pendingWithdraw=null}){Text(tr("Annuler","Cancel"))}})}
    detail?.let{d->AlertDialog(onDismissRequest={detail=null},title={Text(tr("Vérification du résultat exact","Review exact outcome"))},
        text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(6.dp)){
            Text(d.dtcs.joinToString(" · "))
            Text(d.observation);Text(d.resolution)
            Text(tr("Confirmer déclenche une nouvelle évaluation indépendante, pas une publication.","Confirmation triggers a new independent evaluation, not publication."),fontSize=12.sp)
        }},
        confirmButton={TextButton(enabled=d.review.canConfirm&&!busy,onClick={detail=null;perform{
            withContext(Dispatchers.IO){client.confirm(d.review.id,d.review.revision)};reload()
        }}){Text(tr("Confirmer le constat","Confirm observation"))}},
        dismissButton={TextButton(onClick={detail=null}){Text(tr("Annuler","Cancel"))}})}
}

private fun communityReviewLabel(status:String,french:Boolean):String=when(status){
    "pending_validation"->if(french)"En attente de validation" else "Pending evaluation"
    "auto_accepted"->if(french)"Validée, publication en attente" else "Accepted, awaiting publication"
    "approval_required"->if(french)"Vérification requise" else "Review required"
    "publication_review"->if(french)"Publication suspendue : vérification indépendante" else "Publication held for independent review"
    "rejected"->if(french)"Rejetée" else "Rejected"
    "withdrawal_pending"->if(french)"Retrait à confirmer" else "Withdrawal pending"
    "withdrawn"->if(french)"Retirée" else "Withdrawn"
    "published"->if(french)"Publiée" else "Published"
    "documentary_resolved"->if(french)"Couverture documentaire enrichie" else "Documentary coverage updated"
    else->if(french)"État non reconnu" else "Unknown status"
}
