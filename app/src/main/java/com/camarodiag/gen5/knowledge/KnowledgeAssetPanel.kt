package com.camarodiag.gen5.knowledge

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.camarodiag.gen5.data.obd.CalibrationVinCandidateScanner
import com.camarodiag.gen5.data.obd.CalibrationVinResidualComparer
import com.camarodiag.gen5.data.obd.Lfx2012SegmentEvidence
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

private data class AssetOperationResult(
    val identification:KnowledgeAssetAnalysis.Identification?=null,
    val comparison:AssetComparison?=null,
    val batch:KnowledgeAssetCandidates.Report?=null,
    val structure:KnowledgeBinaryStructure.Report?=null,
    val corroboration:KnowledgeTableCorroboration.Result?=null,
    val localVinCandidates:CalibrationVinCandidateScanner.Report?=null
)

/** Bibliographic browsing and explicitly selected local comparison only. */
@Composable
internal fun KnowledgeAssetDialog(corpus:KnowledgeCorpus,initial:KnowledgeContext,signed:Boolean,french:Boolean,onExplain:(KnowledgeAssetChatEvidence)->Unit={},close:()->Unit){
    fun tr(fr:String,en:String)=if(french)fr else en
    val context=LocalContext.current.applicationContext
    val uid=FirebaseAuth.getInstance().currentUser?.uid
    val client=remember(uid,context){uid?.let{KnowledgeSyncClient(IndependentKnowledgeReleaseAccess(it),RemoteKnowledgeStore(context,it))}}
    var make by remember{mutableStateOf(initial.make)}
    var model by remember{mutableStateOf(initial.model)}
    var year by remember{mutableStateOf(initial.year?.toString().orEmpty())}
    var fuel by remember{mutableStateOf(initial.other["fuel"].orEmpty())}
    var engine by remember{mutableStateOf(initial.engine)}
    var kind by remember{mutableStateOf<String?>(null)}
    var selected by remember{mutableStateOf<AssetBinding?>(null)}
    var result by remember{mutableStateOf<AssetComparison?>(null)}
    var identification by remember{mutableStateOf<KnowledgeAssetAnalysis.Identification?>(null)}
    var batch by remember{mutableStateOf<KnowledgeAssetCandidates.Report?>(null)}
    var pendingBatch by remember{mutableStateOf(false)}
    var pendingCorroboration by remember{mutableStateOf(false)}
    var corroboration by remember{mutableStateOf<KnowledgeTableCorroboration.Result?>(null)}
    var pendingInspect by remember{mutableStateOf(false)}
    var structure by remember{mutableStateOf<KnowledgeBinaryStructure.Report?>(null)}
    var localVinCandidates by remember{mutableStateOf<CalibrationVinCandidateScanner.Report?>(null)}
    var residualReport by remember{mutableStateOf<CalibrationVinResidualComparer.Report?>(null)}
    var segmentReport by remember{mutableStateOf<Lfx2012SegmentEvidence.Report?>(null)}
    var crossSegmentReport by remember{mutableStateOf<Lfx2012SegmentEvidence.CrossLengthReport?>(null)}
    var crossVinReport by remember{mutableStateOf<CalibrationVinResidualComparer.CrossLengthResidual?>(null)}
    var residualRejected by remember{mutableStateOf(false)}
    var showLocalVin by remember{mutableStateOf(false)}
    var shapeReview by remember{mutableStateOf<KnowledgeTableShapeReview.Report?>(null)}
    var failed by remember{mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)}
    var pending by remember{mutableStateOf(false)}
    var pendingIdentify by remember{mutableStateOf(false)}
    var job by remember{mutableStateOf<Job?>(null)}
    val scope=rememberCoroutineScope()
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        val binding=selected
        val identify=pendingIdentify
        val compareBatch=pendingBatch
        val corroborate=pendingCorroboration
        val inspect=pendingInspect
        val expected=pending
        pending=false;pendingIdentify=false;pendingBatch=false;pendingInspect=false;pendingCorroboration=false
        if(expected&&uri!=null&&!busy&&(inspect||signed&&uid!=null&&(identify||client!=null&&(compareBatch||corroborate||binding!=null)))){
            val criteria=KnowledgeContext(make,model,year.toIntOrNull(),engine)
            val requestedFuel=fuel
            busy=true;result=null;identification=null;batch=null;structure=null;localVinCandidates=null;showLocalVin=false;shapeReview=null;corroboration=null;failed=false
            job=scope.launch{
                try{
                    withContext(Dispatchers.IO){
                        val ioContext=currentCoroutineContext()
                        val guard:()->Unit={ioContext.ensureActive();if(!inspect)check(FirebaseAuth.getInstance().currentUser?.uid==uid)}
                        guard()
                        val observed=context.contentResolver.openInputStream(uri)?.use{KnowledgeAssetDownload.readLocal(it,guard)}?:error("File unavailable")
                        try{
                            if(inspect){
                                val report=KnowledgeBinaryStructure.inspect(observed,guard)
                                // Local only: never include VIN candidates in the
                                // Knowledge chat evidence or signed distribution.
                                val vinCandidates=CalibrationVinCandidateScanner.inspect(observed,guard)
                                return@withContext AssetOperationResult(
                                    structure=report,localVinCandidates=vinCandidates)
                            }
                            if(corroborate){
                                val report=requireNotNull(client).corroborateTablesForFamily(corpus,observed,criteria,requestedFuel,null,guard)
                                return@withContext AssetOperationResult(corroboration=report)
                            }
                            val id=if(identify||compareBatch)KnowledgeAssetAnalysis.identify(corpus.assets,observed,criteria,requestedFuel,guard)else null
                            val comparison=if(identify||compareBatch)null else requireNotNull(client).compareAssetDetailed(requireNotNull(binding).id,corpus,observed,guard)
                            val compared=if(compareBatch)requireNotNull(client).compareCandidates(corpus,requireNotNull(id),observed,guard)else null
                            guard()
                            AssetOperationResult(id,comparison,compared)
                        }finally{observed.fill(0)}
                    }.let{r->
                        identification=r.identification;result=r.comparison;batch=r.batch;structure=r.structure;corroboration=r.corroboration
                        localVinCandidates=r.localVinCandidates
                    }
                }catch(e:CancellationException){throw e}
                catch(_:Exception){failed=true}
                finally{busy=false;job=null}
            }
        }else selected=null
    }
    // Both files stay in volatile local memory for one offline comparison.
    // The full BIN bytes and candidate VIN strings never enter Compose state,
    // a Knowledge upload or the chat evidence model.
    val residualPicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()){uris->
        val expected=pending
        pending=false
        if(expected&&uris.size==2&&!busy){
            busy=true;failed=false;residualRejected=false
            residualReport=null;segmentReport=null;crossSegmentReport=null;crossVinReport=null
            job=scope.launch{
                try{
                    val compared=withContext(Dispatchers.IO){
                        val io=currentCoroutineContext()
                        val guard:()->Unit={io.ensureActive()}
                        guard()
                        val first=context.contentResolver.openInputStream(uris[0])?.use{
                            KnowledgeAssetDownload.readLocal(it,guard)
                        }?:error("First local BIN unavailable")
                        try{
                            val second=context.contentResolver.openInputStream(uris[1])?.use{
                                KnowledgeAssetDownload.readLocal(it,guard)
                            }?:error("Second local BIN unavailable")
                            try{
                                val vin = CalibrationVinResidualComparer.compare(first,second,guard)
                                val segments = if (vin != null) Lfx2012SegmentEvidence.compare(first,second,guard) else null
                                val cross = if (first.size != second.size)
                                    Lfx2012SegmentEvidence.compareCrossLength(first,second,guard) else null
                                val crossVin = if (cross != null)
                                    CalibrationVinResidualComparer.compareCrossLength2012(first,second,guard) else null
                                Triple(vin,segments,cross) to crossVin
                            }finally{second.fill(0)}
                        }finally{first.fill(0)}
                    }
                    val (pair, crossVin) = compared
                    if(pair.first==null && pair.third==null)residualRejected=true else {
                        residualReport=pair.first
                        segmentReport=pair.second
                        crossSegmentReport=pair.third
                        crossVinReport=crossVin
                    }
                }catch(e:CancellationException){throw e}
                catch(_:Exception){failed=true}
                finally{busy=false;job=null}
            }
        }else if(expected&&uris.isNotEmpty())residualRejected=true
    }
    val validYear=year.isBlank()||year.toIntOrNull()?.let{it in 1886..2100}==true
    val canIdentify=validYear&&year.isNotBlank()&&make.isNotBlank()&&model.isNotBlank()
    var vatBusy by remember { mutableStateOf(false) }
    var dpsBusy by remember { mutableStateOf(false) }
    val locked=busy||pending||vatBusy||dpsBusy
    val sameContext=make.trim().equals(initial.make.trim(),true)&&model.trim().equals(initial.model.trim(),true)&&
        year.toIntOrNull()==initial.year&&engine.trim().equals(initial.engine.trim(),true)&&fuel.trim().equals(initial.other["fuel"].orEmpty().trim(),true)
    fun clearResults(){selected=null;result=null;identification=null;batch=null;structure=null;localVinCandidates=null;residualReport=null;segmentReport=null;crossSegmentReport=null;crossVinReport=null;residualRejected=false;showLocalVin=false;shapeReview=null;corroboration=null;failed=false}
    val rows=remember(corpus,make,model,year,fuel,kind,engine){
        if(validYear)corpus.assets.browse(make,model,year.toIntOrNull(),fuel,kind,30,engine)else emptyList()
    }
    AlertDialog(onDismissRequest={if(!locked)close()},title={Text(tr("Bibliothèque et analyse ECU","ECU library and analysis"))},text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(6.dp)){
            Text(tr("Références documentaires uniquement : aucune compatibilité d’écriture garantie.",
                "Documentary references only: no write compatibility guarantee."),fontSize=12.sp)
            // The currently running local inspector must not disable itself:
            // disabled means loss of permission, which cancels its Job. Lock
            // competing inspectors and the parent dialog, not the owner of the
            // operation that raised its own busy flag.
            VatSourceReviewPanel(enabled = !(busy || pending || dpsBusy), accountScope = uid,
                onExplain = onExplain, onBusyChange = { vatBusy = it })
            // Account changes invalidate local documentary evidence even when
            // the library dialog stays open; active DPS work remains enabled
            // until it completes, loses permission or the screen is disposed.
            GmDpsSourceReviewPanel(enabled = !(busy || pending || vatBusy), accountScope = uid,
                onExplain = onExplain, onBusyChange = { dpsBusy = it })
            OutlinedTextField(make,{make=it.take(80);clearResults()},label={Text(tr("Marque","Make"))},singleLine=true,enabled=!locked)
            OutlinedTextField(model,{model=it.take(100);clearResults()},label={Text(tr("Modèle","Model"))},singleLine=true,enabled=!locked)
            OutlinedTextField(year,{year=it.take(4);clearResults()},label={Text(tr("Année (facultative)","Year (optional)"))},singleLine=true,enabled=!locked,isError=!validYear)
            OutlinedTextField(engine,{engine=it.take(80);clearResults()},label={Text(tr("Moteur","Engine"))},singleLine=true,enabled=!locked)
            OutlinedTextField(fuel,{fuel=it.take(60);clearResults()},label={Text(tr("Carburant (ex. gasoline)","Fuel (e.g. gasoline)"))},singleLine=true,enabled=!locked)
            OutlinedButton(enabled=!locked,onClick={
                clearResults();pendingInspect=true;pending=true
                picker.launch(arrayOf("application/octet-stream","*/*"))
            },modifier=Modifier.fillMaxWidth()){Text(tr("Inspecter la structure du fichier local","Inspect local binary structure"))}
            OutlinedButton(enabled=!locked,onClick={
                clearResults();pending=true
                residualPicker.launch(arrayOf("application/octet-stream","*/*"))
            },modifier=Modifier.fillMaxWidth()){
                Text(tr("Comparer deux BIN locaux, hors VIN","Compare two local BINs, excluding candidate VINs"))
            }
            Text(tr("Deux BIN de même taille : comparaison hors VIN. Pour LFX 2012 seulement, un BIN complet et un BIN court reconnus peuvent être comparés sur leur recouvrement, sans reconstruire 160 octets absents.",
                "Same-size BINs: candidate VIN residual comparison. For recognized 2012 LFX only, a full and short BIN may be compared over their overlap without rebuilding the missing 160 bytes."),
                fontSize=11.sp)
            OutlinedButton(enabled=signed&&uid!=null&&!locked&&canIdentify,onClick={
                clearResults();pendingIdentify=true;pending=true
                picker.launch(arrayOf("application/octet-stream","*/*"))
            },modifier=Modifier.fillMaxWidth()){Text(tr("Identifier un fichier local hors ligne","Identify a local file offline"))}
            OutlinedButton(enabled=signed&&uid!=null&&client!=null&&!locked&&canIdentify,onClick={
                clearResults();pendingBatch=true;pending=true
                picker.launch(arrayOf("application/octet-stream","*/*"))
            },modifier=Modifier.fillMaxWidth()){Text(tr("Comparer automatiquement les références","Compare candidate references automatically"))}
            Text(tr("Jusqu’à 12 références téléchargées successivement. La capture reste locale.","Up to 12 references downloaded sequentially. The capture remains local."),fontSize=11.sp)
            OutlinedButton(enabled=signed&&uid!=null&&client!=null&&!locked&&canIdentify&&engine.isNotBlank()&&fuel.isNotBlank(),onClick={
                clearResults();pendingCorroboration=true;pending=true
                picker.launch(arrayOf("application/octet-stream","*/*"))
            },modifier=Modifier.fillMaxWidth()){Text(tr("Recouper les tables entre références","Corroborate tables across references"))}
            Text(tr("Analyse locale approfondie de 4 cartographies documentées maximum.","Deep local analysis of up to 4 reviewed calibration references."),fontSize=11.sp)
            Text(tr("Recherche exacte dans le catalogue signé. Aucun fichier ni empreinte locale transmis. La taille seule n’établit pas une ressemblance.",
                "Exact lookup in the signed catalogue. No local file or digest sent. Size alone does not establish similarity."),fontSize=11.sp)
            if(!signed)Text(tr("Import privé : identification signée et comparaison distante désactivées.",
                "Private import: signed identification and remote comparison disabled."),fontSize=12.sp)
            if(busy){
                LinearProgressIndicator(Modifier.fillMaxWidth())
                TextButton(onClick={job?.cancel()}){Text(tr("Annuler l’analyse","Cancel analysis"))}
            }
            if(failed)Text(tr("Analyse indisponible : vérifiez la session, la version du corpus et la taille du fichier.",
                "Analysis unavailable: check session, corpus version and file size."),color=MaterialTheme.colorScheme.error)
            if(residualRejected)Text(tr(
                "Comparaison non disponible : fichiers de même taille requis pour le résidu hors VIN, ou paire complète/courte LFX 2012 reconnue par marqueurs pour l’analyse de la zone commune.",
                "Comparison unavailable: candidate VIN residuals require equal sizes, or a full/short LFX 2012 pair recognized by its markers for overlap analysis."),
                color=MaterialTheme.colorScheme.error,fontSize=11.sp)
            residualReport?.let{r->
                HorizontalDivider()
                Text(tr("Comparaison de deux BIN locaux","Local two-BIN comparison"),
                    fontWeight=FontWeight.Bold)
                Text(tr("Octets différents (bruts) : ","Different bytes (raw): ")+r.rawDifferentBytes,
                    fontSize=12.sp)
                Text(tr("Dans les fenêtres VIN candidates communes : ",
                    "Within shared candidate VIN windows: ")+r.candidateVinDifferentBytes,
                    fontSize=12.sp)
                Text(tr("Autres octets différents : ","Other differing bytes: ")+r.remainingDifferentBytes,
                    fontSize=12.sp)
                Text(tr("Fenêtres VIN candidates au même offset : ",
                    "Candidate VIN windows at identical offsets: ")+r.commonCandidateOffsets.size,
                    fontSize=11.sp)
                Text(tr("Observation hors ligne, pas une preuve d'identité des fichiers, de compatibilité flash ou d'adresse ECU. Aucun VIN exporté.",
                    "Offline observation, not proof of file identity, flash compatibility or ECU memory address. No VIN exported."),
                    fontSize=11.sp)
            }
            crossSegmentReport?.let { cross ->
                HorizontalDivider()
                Text(tr("LFX 2012 — comparaison des deux tailles sur la zone commune",
                    "2012 LFX — cross-length overlap comparison"), fontWeight=FontWeight.Bold)
                Text(tr("Tailles source : ", "Source sizes: ") +
                    cross.referenceSize + " / " + cross.candidateSize, fontSize=12.sp)
                Text(tr("Décalages manquants : ", "Missing prefixes: ") +
                    cross.referenceMissingPrefixBytes + " / " +
                    cross.candidateMissingPrefixBytes, fontSize=12.sp)
                Text(tr("Octets réellement comparés : ", "Actually compared bytes: ") +
                    cross.comparedLogicalBytes, fontSize=12.sp)
                Text(tr("Profils de marqueurs : ", "Marker sets: ") +
                    cross.referenceVariant + " / " + cross.candidateVariant, fontSize=12.sp)
                Text(tr("Différences avant calibration : ", "Pre-calibration differences: ") +
                    cross.precalibrationDifferentBytes, fontSize=12.sp)
                Text(tr("Octets des fenêtres expérimentales FlexFuel comparés : ",
                    "Compared bytes in experimental FlexFuel windows: ") +
                    cross.experimentalWindowComparedBytes, fontSize=12.sp)
                Text(tr("Octets distincts dans ces fenêtres : ",
                    "Different bytes in these windows: ") +
                    cross.experimentalWindowDifferentBytes, fontSize=12.sp)
                Text(tr("Ces fenêtres sont des candidats structuraux, pas des paramètres FlexFuel identifiés ni des adresses de programmation.",
                    "These are structural candidate windows, not identified FlexFuel controls or programming addresses."),
                    fontSize=11.sp)
                crossVinReport?.let { residual ->
                    Text(tr("Différences brutes dans la zone commune : ", "Raw differences in common overlap: ") +
                        residual.rawDifferentBytes, fontSize=12.sp)
                    Text(tr("Dans les fenêtres VIN GM candidates communes : ",
                        "Within shared candidate GM VIN windows: ") +
                        residual.candidateVinDifferentBytes, fontSize=12.sp)
                    Text(tr("Hors fenêtres VIN candidates : ", "Outside candidate VIN windows: ") +
                        residual.remainingDifferentBytes, fontSize=12.sp)
                    Text(tr("Fenêtres VIN candidates concordant par position : ",
                        "VIN candidate windows aligned by position: ") +
                        residual.commonCandidateLogicalOffsets.size, fontSize=11.sp)
                }
                cross.namedSegments.forEach { row ->
                    Text(row.segment + " : " + row.changedBytes + " " +
                        tr("octets différents", "different bytes"), fontSize=12.sp)
                }
                Text(tr("Les 160 octets absents ne sont pas comparés ni reconstitués. Même si les six segments concordent, les fichiers de tailles différentes ne sont jamais identiques. Aucune conclusion de VIN, compatibilité ECU, chronologie ou flashage.",
                    "The missing 160 bytes are neither compared nor reconstructed. Differently sized source files are never identical even if all six segments match. No VIN, ECU compatibility, chronology or flashing conclusion."),
                    fontSize=11.sp)
                if (sameContext && year.trim() == "2012" && engine.trim().equals("LFX",true))
                    OutlinedButton(enabled=!locked,onClick={
                        onExplain(KnowledgeAssetChatEvidence.crossLengthSegmentComparison(cross))
                    }) {
                        Text(tr("Expliquer le recouvrement dans l'assistant documentaire local",
                            "Explain the overlap in the local documentary assistant"))
                    }
            }
            segmentReport?.let { segment ->
                HorizontalDivider()
                Text(tr("Segments de calibration LFX 2012 (OS 12648907)",
                    "2012 LFX calibration segments (OS 12648907)"), fontWeight=FontWeight.Bold)
                Text(tr("Profils de références détectés : ", "Detected reference marker sets: ") +
                    segment.sourceVariantA + " / " + segment.sourceVariantB, fontSize=12.sp)
                Text(tr("Octets distincts avant les segments vérifiés : ",
                    "Differing bytes before verified segments: ") +
                    segment.precalibrationDifferentBytes, fontSize=12.sp)
                Text(tr("Fenêtres expérimentales comparées (octets) : ",
                    "Experimental candidate-window bytes compared: ") +
                    segment.experimentalWindowComparedBytes, fontSize=12.sp)
                Text(tr("Octets distincts dans ces fenêtres : ",
                    "Different bytes in candidate windows: ") +
                    segment.experimentalWindowDifferentBytes, fontSize=12.sp)
                Text(tr("Ces fenêtres ne constituent pas une identification vérifiée de l'activation FlexFuel.",
                    "These windows are not a verified identification of FlexFuel activation."),
                    fontSize=11.sp)
                segment.namedSegments.forEach { row ->
                    Text(row.segment + " : " + row.changedBytes + " " +
                        tr("octets différents", "different bytes"), fontSize=12.sp)
                }
                Text(if (segment.namedRegionsIdentical) tr(
                    "Les six segments concordent, mais le reste du BIN peut différer.",
                    "Six segments agree, but the rest of the BIN may differ.")
                    else tr("Les calibrations ne sont pas identiques.",
                        "Calibration segments are not identical."),
                    fontSize=12.sp)
                Text(tr("Lecture locale de deux fichiers de même taille ; offsets du fichier, pas adresses mémoire ECU. Aucun verdict sur la chronologie, les fonctions FlexFuel, l'interchangeabilité ou la programmation.",
                    "Local same-sized file comparison; file offsets are not ECU addresses. No verdict on chronology, FlexFuel semantics, interchangeability or programming."),
                    fontSize=11.sp)
                if (sameContext && year.trim() == "2012" && engine.trim().equals("LFX",true))
                    OutlinedButton(enabled=!locked,onClick={
                        onExplain(KnowledgeAssetChatEvidence.segmentComparison(segment))
                    }) {
                        Text(tr("Expliquer les segments dans l'assistant documentaire local",
                            "Explain segments in the local documentary assistant"))
                    }
            }
            corroboration?.let{report->
                HorizontalDivider()
                TableCorroborationSummary(report,french)
                if(sameContext)OutlinedButton(enabled=!locked,onClick={
                    onExplain(KnowledgeAssetChatEvidence.Corroboration(report))
                }){Text(tr("Expliquer le recoupement dans le chat local","Explain corroboration in local chat"))}
            }
            structure?.let{report->
                HorizontalDivider()
                Text(tr("Inspection statistique locale","Local statistical inspection"),fontWeight=FontWeight.Bold)
                BinaryStructureSummary(report,french)
                localVinCandidates?.let{local->
                    Text(tr("VIN ASCII candidats du BIN","Candidate ASCII VINs in local BIN"),
                        fontWeight=FontWeight.SemiBold,fontSize=12.sp)
                    Text(tr("Chiffre de contrôle ISO 3779 vérifié : ","ISO 3779 check digit matched: ")+
                        local.candidates.size+
                        (if(local.truncated)tr(" (limite atteinte)"," (limit reached)")else ""),
                        fontSize=11.sp)
                    if(local.candidates.isNotEmpty()){
                        OutlinedButton(onClick={showLocalVin=!showLocalVin},enabled=!locked,
                            modifier=Modifier.fillMaxWidth()){
                            Text(if(showLocalVin)tr("Masquer les VIN locaux","Hide local VINs")
                                 else tr("Afficher les VIN et offsets locaux","Show local VINs and offsets"))
                        }
                        if(showLocalVin){
                            local.candidates.take(20).forEach{candidate->
                                Text("BIN +0x"+candidate.sourceFileOffset.toString(16).uppercase(java.util.Locale.ROOT)+
                                    " : "+candidate.vin,fontSize=11.sp)
                            }
                            if(local.candidates.size>20)Text(tr(
                                "20 premières occurrences affichées ; le rapport local conserve au maximum 64.",
                                "First 20 occurrences shown; the local report retains at most 64."),
                                fontSize=11.sp)
                        }
                    }
                    Text(tr("Détection ASCII locale seulement : ni ECU installé, ni adresse mémoire, ni écriture validés. Les VIN ne sont pas envoyés au corpus ou au chat.",
                        "Local ASCII scan only: installed ECU, memory address and writing are not verified. VINs are not sent to the corpus or chat."),
                        fontSize=11.sp)
                }
                if(sameContext)OutlinedButton(enabled=!locked,onClick={
                    onExplain(KnowledgeAssetChatEvidence.Structure(report))
                }){Text(tr("Expliquer les statistiques dans le chat local","Explain statistics in local chat"))}
            }
            identification?.let{r->
                HorizontalDivider()
                Text(if(r.digestMatched)tr("Correspondance d’empreinte au catalogue","Catalogue digest match")
                    else tr("Fichier absent de l’index binaire","File not in binary index"),fontWeight=FontWeight.Bold)
                Text(tr("Taille locale : ","Local size: ")+r.localSize+" B")
                Text(tr("Objets du périmètre exact de même taille : ","Exact-scope objects of same size: ")+r.exactScopeSameSizeObjects,fontSize=12.sp)
                Text(tr("Objets du périmètre exact de taille différente : ","Exact-scope objects of other size: ")+r.exactScopeOtherSizeObjects,fontSize=12.sp)
                if(r.matchedReferenceCount>r.matches.size)Text(tr("Résultats affichés : ","Displayed matches: ")+r.matches.size+" / "+r.matchedReferenceCount,fontSize=12.sp)
                for(match in r.matches){
                    val label=when(match.scope){
                        KnowledgeAssetAnalysis.Scope.MATCH->tr("Périmètre documentaire exact","Exact documented scope")
                        KnowledgeAssetAnalysis.Scope.UNKNOWN->tr("Périmètre incomplet ou restrictions non vérifiées","Incomplete scope or unverified restrictions")
                        KnowledgeAssetAnalysis.Scope.OTHER->tr("Autre périmètre","Other scope")
                    }
                    Text(match.reference.family+" · "+match.reference.module+" · "+match.reference.kind,fontWeight=FontWeight.SemiBold,fontSize=12.sp)
                    Text(label,fontSize=12.sp)
                    Text("OS: "+(match.reference.os?:"?")+" · SW: "+(match.reference.software?:"?"),fontSize=11.sp)
                    for(id in match.reference.sourceIds){corpus.sourceIndex[id]?.let{ref->Text(ref.source.title,fontSize=11.sp);Text(ref.source.url,fontSize=10.sp)}}
                }
                if(!r.digestMatched&&r.comparisonCandidates.isNotEmpty()){
                    Text(tr("Références à comparer (non vérifiées)","References to compare (unverified)"),fontWeight=FontWeight.Bold)
                    Text(tr("Objets uniques affichés : ","Unique objects displayed: ")+r.comparisonCandidates.size+" / "+r.comparisonCandidateCount,fontSize=12.sp)
                    Text(tr("Périmètre documentaire exact, même taille en priorité. Aucune mesure de similarité avant comparaison.",
                        "Exact documentary scope, same size first. No similarity measurement before comparison."),fontSize=11.sp)
                    for(lead in r.comparisonCandidates){
                        val binding=corpus.assets.bindings.find{it.id==lead.bindingId}
                        val ref=corpus.assets.references.find{it.id==lead.referenceId}
                        if(binding!=null&&ref!=null){
                            Text(ref.family+" · "+ref.module+" · "+lead.kind+" · "+lead.referenceSize+" B",fontSize=12.sp)
                            Text(if(lead.sameSize)tr("Même taille","Same size")else tr("Taille différente","Different size"),fontSize=11.sp)
                            OutlinedButton(enabled=!locked&&signed&&uid!=null&&client!=null,onClick={
                                selected=binding;pendingIdentify=false;pending=true
                                picker.launch(arrayOf("application/octet-stream","*/*"))
                            }){Text(tr("Choisir un fichier à comparer","Choose file to compare"))}
                        }
                    }
                }
                if(sameContext)OutlinedButton(enabled=!locked,onClick={onExplain(KnowledgeAssetChatEvidence.identification(r))}){Text(tr("Expliquer dans le chat local","Explain in local chat"))}
                Text(tr("Une empreinte correspondante n’est pas une comparaison octet par octet avec le fichier distant. Origine physique, compatibilité et calibration active non établies.",
                    "A matching digest is not a byte-for-byte comparison with the remote file. Physical origin, compatibility and active calibration are unverified."),fontSize=11.sp)
            }
            batch?.let{report->
                HorizontalDivider()
                Text(tr("Comparaison multicandidat","Multi-candidate comparison"),fontWeight=FontWeight.Bold)
                Text(tr("Comparées / tentées / recensées : ","Compared / attempted / indexed: ")+report.comparedCount+" / "+report.attemptedCount+" / "+report.identification.comparisonCandidateCount)
                for(group in report.groups){
                    if(group.ranked.isEmpty()&&group.unranked.isEmpty())continue
                    Text(if(group.kind=="firmware")"Firmware" else tr("Cartographie","Calibration"),fontWeight=FontWeight.SemiBold)
                    if(group.closestCount>1)Text(tr("Égalité en tête : ","Closest-distance tie: ")+group.closestCount,fontSize=12.sp)
                    for(row in group.ranked+group.unranked){
                        val reference=corpus.assets.references.find{it.id==row.lead.referenceId}
                        Text(listOfNotNull(reference?.family,reference?.module,reference?.software,row.lead.bindingId.takeLast(12)).joinToString(" · "),fontSize=12.sp)
                        val compared=row.comparison
                        Text(if(compared==null)when(row.unavailableReason){
                            KnowledgeAssetCandidates.UnavailableReason.MOBILE_SIZE_LIMIT ->
                                tr("Taille supérieure à la limite mobile","Exceeds mobile size limit")
                            KnowledgeAssetCandidates.UnavailableReason.LOAD_FAILED ->
                                tr("Chargement impossible. Vérifiez la connexion et l’accès à la référence.",
                                    "Could not load. Check the connection and reference access.")
                            KnowledgeAssetCandidates.UnavailableReason.INVALID_COMPARISON ->
                                tr("Résultat de comparaison incohérent, classement refusé.",
                                    "Inconsistent comparison result, excluded from ranking.")
                            null -> tr("Comparaison indisponible","Comparison unavailable")
                        } else {
                            val detail=compared.changedBytes.toString()+" / "+minOf(compared.referenceSize,compared.observedSize)+" B"
                            if(row.lead.sameSize)detail else detail+" · "+tr("Taille différente, non classée","Different size, unranked")
                        },fontSize=11.sp)
                    }
                }
                Text(tr("Classement par distance binaire positionnelle seulement, à taille et type identiques. Aucune compatibilité ECU établie.","Positional byte distance only, within the same size and type. No ECU compatibility established."),fontSize=11.sp)
                if(sameContext)OutlinedButton(enabled=!locked,onClick={
                    onExplain(KnowledgeAssetChatEvidence.candidates(report,corpus.assets))
                }){Text(tr("Expliquer le classement dans le chat local","Explain candidate ranking in local chat"))}
            }
            result?.let{r->
                HorizontalDivider()
                Text(tr("Comparaison locale","Local comparison"),fontWeight=FontWeight.Bold)
                Text(selected?.id.orEmpty(),fontSize=10.sp)
                Text(tr("Référence : ","Reference: ")+r.referenceSize+" B · "+tr("Capture : ","Capture: ")+r.observedSize+" B")
                Text(tr("Octets différents sur la partie commune : ","Different bytes in common length: ")+r.changedBytes+
                    " · "+tr("plages : ","ranges: ")+r.changedRanges)
                Text(if(r.identical)tr("Identiques octet par octet.","Byte-for-byte identical.")else tr("Fichiers différents.","Different files."))
                val evidence=remember(r,selected,corpus){runCatching{
                    val refs=corpus.assets.references.filter{it.id in selected?.references.orEmpty()}.flatMap{it.sourceIds}
                    KnowledgeAssetChatEvidence.comparison(r,refs)
                }.getOrNull()}
                val insight=remember(evidence){evidence?.let{KnowledgeAssetInsights.analyze(it)}}
                if(insight!=null)AssetInsightsSummary(insight,french)
                else Text(tr("Rapport incohérent : interprétation refusée.","Inconsistent report: interpretation refused."),color=MaterialTheme.colorScheme.error)
                ReferenceRegionReport(r.referenceRegions,corpus,french)
                ReviewedTableReport(r.tableComparison,french)
                r.tableIdentity?.let{TableIdentityReport(it,french)}
                for(id in r.tableComparison.sourceIds)corpus.sourceIndex[id]?.let{Text(it.source.title,fontSize=11.sp);Text(it.source.url,fontSize=10.sp)}
                if(sameContext&&evidence!=null)OutlinedButton(enabled=!locked,onClick={onExplain(evidence)}){Text(tr("Expliquer dans le chat local","Explain in local chat"))}
            }
            HorizontalDivider()
            for((value,label) in listOf(null to tr("Tous","All"),"firmware" to "Firmware","calibration" to tr("Cartographie","Calibration"),"calibration_definition" to tr("Définitions de cartographie","Calibration definitions"),"diagnostic_definition" to tr("Définitions diagnostic","Diagnostic definitions"),"memory_layout" to tr("Organisation mémoire","Memory layout"))){
                FilterChip(selected=kind==value,onClick={kind=value;clearResults()},label={Text(label)},enabled=!locked)
            }
            if(rows.isEmpty())Text(tr("Aucune référence dans ce périmètre.","No reference in this scope."))
            if(rows.size==30)Text(tr("30 premiers résultats : affinez les filtres.","First 30 results: refine filters."),fontSize=12.sp)
            for(row in rows){val r=row.reference;val v=row.variant
                HorizontalDivider()
                Text(listOf(v.make,v.model,v.from.toString()+"–"+v.to,v.fuels.joinToString().ifBlank{tr("inconnu","unknown")}).joinToString(" / "),fontWeight=FontWeight.SemiBold)
                Text(r.manufacturer+" "+r.family+" · "+r.module+" · "+r.kind+" · "+r.format)
                val engineCodes=v.engineCodes.filter{it.isNotBlank()}
                if(engineCodes.isNotEmpty()){
                    Text(tr("Codes moteur (RPO) : ","Engine codes (RPO): ")+engineCodes.joinToString(),fontSize=12.sp)
                }else{
                    Text(tr("Motorisation documentaire : ","Documented engine: ")+
                        (v.engine?.takeIf{it.isNotBlank()}?:tr("inconnue","unknown")),fontSize=12.sp)
                }
                if(v.scopeRestricted)Text(tr("Périmètre restreint : vérifier les critères du véhicule.",
                    "Restricted scope: verify vehicle criteria."),fontSize=11.sp)
                Text("HW: "+(r.hardware?:"?")+" · SW: "+(r.software?:"?")+" · OS: "+(r.os?:"?"),fontSize=12.sp)
                Text(r.calibrations.joinToString(" · "){"CAL "+it.first+" / CVN "+(it.second?:"?")},fontSize=11.sp)
                Text(r.origin+" · "+r.sourceIds.joinToString(),fontSize=11.sp)
                if(row.bindings.isEmpty())Text(tr("Référence seule, aucun binaire disponible.","Reference only, no binary available."),fontSize=12.sp)
                for(b in row.bindings){
                    val obj=corpus.assets.objectFor(b.id)
                    Text(obj.size.toString()+" B · "+obj.sha256.take(16)+"…",fontSize=11.sp)
                    if(corpus.assets.tablePairs.any{it.referenceBindingId==b.id||it.candidateBindingId==b.id})Text(tr("Comparaisons de tables documentées disponibles","Reviewed table comparisons available"),fontSize=11.sp)
                    val inspected=structure
                    if(signed&&uid!=null&&inspected!=null&&b.kind=="calibration"&&b.format=="bin"&&corpus.assets.tablePairs.any{it.referenceBindingId==b.id||it.candidateBindingId==b.id}){
                        OutlinedButton(enabled=!locked,onClick={
                            busy=true;failed=false;shapeReview=null
                            job=scope.launch{
                                try{
                                    shapeReview=withContext(Dispatchers.IO){
                                        val io=currentCoroutineContext()
                                        KnowledgeTableShapeReview.review(inspected.tableShapes,corpus.assets,b.id){
                                            io.ensureActive();check(FirebaseAuth.getInstance().currentUser?.uid==uid)
                                        }
                                    }
                                }catch(e:CancellationException){throw e}
                                catch(_:Exception){failed=true}
                                finally{busy=false;job=null}
                            }
                        }){Text(tr("Rapprocher les formes des définitions de cette référence","Compare shapes with reviewed geometry for this reference"))}
                        shapeReview?.takeIf{it.bindingId==b.id}?.let{review->
                            Text(tr("Géométries documentées / présentes dans les hypothèses : ","Reviewed geometry / overlapping hints: ")+review.reviewedGeometryCount+" / "+review.overlapGeometryCount,fontSize=12.sp)
                            Text(tr("Tables admissibles / documentées : ","Eligible / reviewed tables: ")+review.eligibleTableCount+" / "+review.reviewedTableCount,fontSize=11.sp)
                            for(g in review.geometries.filter{it.localHintCount>0}){
                                Text(g.key.encoding+" · "+g.key.firstAxisWords+" × "+g.key.secondAxisWords+" · "+g.localHintCount,fontSize=11.sp)
                                for(id in g.sourceIds)corpus.sourceIndex[id]?.let{ref->Text(ref.source.title,fontSize=11.sp);Text(ref.source.url,fontSize=10.sp)}
                            }
                            if(review.partialScan)Text(tr("Analyse partielle : limite d’échantillonnage atteinte.","Partial scan: sampling limit reached."),fontSize=11.sp)
                            Text(tr("Dimensions communes seulement : ni table ni compatibilité identifiées.","Shared geometry only: no table identity or compatibility established."),fontSize=11.sp)
                        }
                    }
                    if(corpus.assets.layouts.any{it.bindingId==b.id})Text(tr("Zones de référence documentées disponibles","Reviewed reference regions available"),fontSize=11.sp)
                    OutlinedButton(enabled=signed&&client!=null&&!locked&&obj.size<=KnowledgeAssetDownload.MOBILE_MAX,onClick={
                        clearResults();selected=b;pending=true;pendingIdentify=false
                        picker.launch(arrayOf("application/octet-stream","application/zip","*/*"))
                    }){Text(tr("Comparer avec un fichier local","Compare with local file"))}
                    if(obj.size>KnowledgeAssetDownload.MOBILE_MAX)Text(tr("Fichier supérieur à 16 Mio : utiliser le client PC.","File exceeds 16 MiB: use the desktop client."),fontSize=12.sp)
                }
            }
        }
    },confirmButton={TextButton(enabled=!locked,onClick=close){Text(tr("Fermer","Close"))}})
}

@Composable
internal fun ReferenceRegionReport(report:KnowledgeAssetAnalysis.RegionComparison,corpus:KnowledgeCorpus,french:Boolean){
    fun tr(fr:String,en:String)=if(french)fr else en
    when(report.status){
        KnowledgeAssetAnalysis.RegionStatus.NO_REVIEWED_LAYOUT->Text(tr("Aucune définition de zones vérifiée : pas de classification par zones.","No reviewed region layout: no region classification."),fontSize=12.sp)
        KnowledgeAssetAnalysis.RegionStatus.DIFFERENT_LENGTH->Text(tr("Longueurs différentes : attribution aux zones refusée.","Different lengths: region attribution unavailable."),fontSize=12.sp)
        KnowledgeAssetAnalysis.RegionStatus.REFERENCE_REGIONS_ONLY->{
            Text(tr("Différences par zones du fichier de référence","Differences by reference-file regions"),fontWeight=FontWeight.Bold)
            for(row in report.regions){
                val label=when(row.kind){
                    "program"->tr("Programme","Program")
                    "calibration"->tr("Calibration","Calibration")
                    "metadata"->tr("Métadonnées","Metadata")
                    "padding"->tr("Remplissage","Padding")
                    else->tr("Autre zone documentée","Other documented region")
                }
                Text(label+" : "+row.changedBytes+" / "+row.comparedBytes+" B · "+row.regionCount+" "+tr("zone(s)","region(s)"),fontSize=12.sp)
            }
            Text(tr("Non classifiés : ","Unclassified: ")+report.unclassifiedChangedBytes+" / "+report.unclassifiedComparedBytes+" B",fontSize=12.sp)
            for(id in report.sourceIds)corpus.sourceIndex[id]?.let{Text(it.source.title,fontSize=11.sp);Text(it.source.url,fontSize=10.sp)}
            Text(tr("Classification relative à la référence uniquement. Ce rapport de zones ne vérifie pas le plan du fichier local, les checksums ECU ni la compatibilité.",
                "Reference-relative classification only. This region report does not verify local layout, ECU checksums or compatibility."),fontSize=11.sp)
        }
    }
}


@Composable
internal fun ReviewedTableReport(report:KnowledgeTableComparison.Report,french:Boolean){
    fun tr(fr:String,en:String)=if(french)fr else en
    when(report.status){
        KnowledgeTableComparison.Status.NO_REVIEWED_PAIR->Text(tr("Aucune paire de cartographies documentée pour cette référence.","No reviewed calibration pair for this reference."),fontSize=12.sp)
        KnowledgeTableComparison.Status.UNKNOWN_CANDIDATE->Text(tr("Fichier local non reconnu dans les paires vérifiées : aucune interprétation des tables.","Local file not recognized in reviewed pairs: no table interpretation."),fontSize=12.sp)
        KnowledgeTableComparison.Status.AMBIGUOUS_CANDIDATE->Text(tr("Plusieurs définitions possibles : interprétation suspendue.","Multiple possible definitions: interpretation withheld."),fontSize=12.sp)
        KnowledgeTableComparison.Status.REVIEWED_PAIR->{
            Text(tr("Tables documentées des deux images","Reviewed tables of both images"),fontWeight=FontWeight.Bold)
            Text(tr("Tables alignées : ","Aligned tables: ")+report.tables.count{it.status==KnowledgeTableComparison.TableStatus.ALIGNED}+" / "+report.tables.size,fontSize=12.sp)
            remember(report){FlexFuelComparisonSummary.inspect(report)}?.let{summary->
                Text(tr("Bilan numérique des tables par carburant","Numerical table summary by fuel"),fontWeight=FontWeight.SemiBold)
                Text(tr("Tables documentées comparées ou recensées : ","Documented tables compared or listed: ")+summary.tableCount,fontSize=11.sp)
                for(row in summary.rows){
                    val label=when(row.group){
                        FlexFuelComparisonSummary.Group.ACTIVATION->tr("Activation candidate","Candidate activation")
                        FlexFuelComparisonSummary.Group.SENSOR->tr("Capteur","Sensor")
                        FlexFuelComparisonSummary.Group.ETHANOL->tr("Éthanol","Ethanol")
                        FlexFuelComparisonSummary.Group.GASOLINE->tr("Essence","Gasoline")
                        FlexFuelComparisonSummary.Group.AMBIGUOUS->tr("Carburant ambigu","Ambiguous fuel")
                        FlexFuelComparisonSummary.Group.UNCLASSIFIED->tr("Non classées","Unclassified")
                        FlexFuelComparisonSummary.Group.TORQUE_POWER->tr("Couple / puissance (recoupement)","Torque / power (overlap)")
                        FlexFuelComparisonSummary.Group.GASOLINE_TORQUE_POWER->tr("Couple / puissance essence","Gasoline torque / power")
                        FlexFuelComparisonSummary.Group.ETHANOL_TORQUE_POWER->tr("Couple / puissance éthanol","Ethanol torque / power")
                        FlexFuelComparisonSummary.Group.OTHER_TORQUE_POWER->tr("Couple / puissance sans attribution essence ou éthanol","Torque / power without gasoline or ethanol attribution")
                    }
                    Text(label+" : "+row.changed+tr(" modifiées, "," changed, ")+row.unchanged+
                        tr(" identiques numériquement, "," numerically equal, ")+row.notComparable+
                        tr(" non comparables"," not comparable"),fontSize=11.sp)
                }
                if(!summary.gasolineTablesDocumented)Text(tr("Aucune table essence identifiée dans cette comparaison.",
                    "No gasoline table identified in this comparison."),fontSize=11.sp)
                if(!summary.gasolineTorquePowerDocumented)Text(tr("Aucune table de couple ou puissance explicitement essence identifiée.",
                    "No explicitly gasoline torque or power table identified."),fontSize=11.sp)
                Text(tr("Les sous-groupes couple / puissance recoupent les catégories carburant et ne doivent pas être additionnés au total.",
                    "Torque / power subgroups overlap fuel categories and must not be added to the total."),fontSize=11.sp)
                Text(tr("Les tables non documentées restent inconnues. L’égalité numérique ne prouve ni l’intégrité de tous les réglages d’origine ni l’activation FlexFuel.",
                    "Undocumented tables remain unknown. Numerical equality proves neither full stock preservation nor FlexFuel activation."),fontSize=11.sp)
            }
            var filter by remember(report){mutableStateOf<FlexFuelComparisonSummary.State?>(null)}
            val counts=remember(report){report.tables.groupingBy{FlexFuelComparisonSummary.state(it)}.eachCount()}
            fun label(state:FlexFuelComparisonSummary.State?)=when(state){
                null->tr("Toutes","All")
                FlexFuelComparisonSummary.State.CHANGED->tr("Modifiées","Changed")
                FlexFuelComparisonSummary.State.UNCHANGED->tr("Identiques","Equal")
                FlexFuelComparisonSummary.State.NOT_COMPARABLE->tr("Non comparables","Not comparable")
            }
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(4.dp)){
                for(option in listOf(null,FlexFuelComparisonSummary.State.CHANGED,
                    FlexFuelComparisonSummary.State.UNCHANGED,FlexFuelComparisonSummary.State.NOT_COMPARABLE)){
                    FilterChip(selected=filter==option,onClick={filter=option},
                        label={Text(label(option)+" ("+(if(option==null)report.tables.size else counts[option]?:0)+")")})
                }
            }
            val visible=remember(report,filter){FlexFuelComparisonSummary.orderedTables(report,filter)}
            var showAll by remember(report,filter){mutableStateOf(false)}
            if(visible.isEmpty())Text(tr("Aucune table dans ce filtre.","No tables in this filter."),fontSize=12.sp)
            for(t in if(showAll)visible else visible.take(12)){
                Text(t.name.localized(french)+" · "+t.rows+" × "+t.columns,fontWeight=FontWeight.SemiBold,fontSize=12.sp)
                Text(label(FlexFuelComparisonSummary.state(t)),fontSize=11.sp)
                t.xAxis?.let{TableFieldReport("X",it,french)}
                t.yAxis?.let{TableFieldReport("Y",it,french)}
                when(t.status){
                    KnowledgeTableComparison.TableStatus.ALIGNED->t.values?.let{TableFieldReport(tr("Valeurs","Values"),it,french)}
                    KnowledgeTableComparison.TableStatus.AXES_UNALIGNED->Text(tr("Axes différents ou incomplets : comparaison des cellules non interprétable.","Different or incomplete axes: no cell-wise interpretation."),fontSize=11.sp)
                    KnowledgeTableComparison.TableStatus.INVALID_NUMERIC_DATA->Text(tr("Données numériques non valides.","Invalid numeric data."),fontSize=11.sp)
                }
            }
            if(visible.size>12)TextButton(onClick={showAll=!showAll}){
                Text(if(showAll)tr("Réduire","Show less")else tr("Afficher toutes les tables","Show all tables"))
            }
            Text(tr("Écarts numériques documentés uniquement. Aucune conclusion sur la stratégie moteur, la sécurité, les émissions ou la programmation.",
                "Documented numerical differences only. No conclusion about engine strategy, safety, emissions or programming."),fontSize=11.sp)
        }
    }
}

@Composable
private fun TableFieldReport(label:String,row:KnowledgeTableComparison.FieldReport,french:Boolean){
    val locale=if(french)java.util.Locale.FRANCE else java.util.Locale.ROOT
    fun number(n:Double)=String.format(locale,"%.6g",n)
    Text(label+" : "+row.changedCount+" / "+row.count+" · "+(if(french)"écarts" else "deltas")+
        " ["+number(row.minDelta)+" ; "+number(row.maxDelta)+"] "+row.unit,fontSize=11.sp)
    Text((if(french)"Référence " else "Reference ")+"["+number(row.referenceMin)+" ; "+number(row.referenceMax)+"] · "+
        (if(french)"Fichier local " else "Local file ")+"["+number(row.candidateMin)+" ; "+number(row.candidateMax)+"] "+row.unit,fontSize=11.sp)
}

@Composable
internal fun BinaryStructureSummary(report:KnowledgeBinaryStructure.Report,french:Boolean){
    fun tr(fr:String,en:String)=if(french)fr else en
    Text(report.localSizeBytes.toString()+" B · "+report.blockCount+tr(" blocs de 4 Kio maximum"," blocks up to 4 KiB"),fontSize=12.sp)
    Text(tr("Octets 00 / FF : ","00 / FF bytes: ")+report.zeroBytes+" / "+report.ffBytes,fontSize=12.sp)
    val counts=report.counts
    for((label,n) in listOf(tr("Uniformes 00","Uniform 00") to counts.uniformZero,
        tr("Uniformes FF","Uniform FF") to counts.uniformFF,tr("Autres uniformes","Other uniform") to counts.uniformOther,
        tr("Entropie faible","Low entropy") to counts.lowEntropy,tr("Entropie moyenne","Medium entropy") to counts.mediumEntropy,
        tr("Entropie élevée","High entropy") to counts.highEntropy,tr("Fin trop courte","Short tail") to counts.shortTail)){
        Text(label+" : "+n,fontSize=12.sp)
    }
    val patterns=report.numericPatterns
    Text(tr("Motifs numériques (16 mots alignés)","Numeric motifs (16 aligned words)"),fontWeight=FontWeight.SemiBold,fontSize=12.sp)
    Text(tr("Fenêtres examinées : ","Windows inspected: ")+patterns.windowCount+" · "+tr("octets restants : ","tail bytes: ")+patterns.tailBytes,fontSize=11.sp)
    for(row in patterns.rows){
        Text(row.encoding+" · "+tr("croissantes / décroissantes : ","increasing / decreasing: ")+row.increasing+" / "+row.decreasing,fontSize=12.sp)
        Text(tr("Pas constant / variable : ","Constant / variable step: ")+row.constantStep+" / "+row.variableStep,fontSize=11.sp)
    }
    Text(tr("Les encodages interprètent les mêmes octets. Ne pas additionner les résultats : aucun axe ni unité vérifiés.",
        "Encodings interpret the same bytes. Do not sum results: no verified axis or unit."),fontSize=11.sp)
    val runs=report.numericRuns
    Text(tr("Suites monotones maximales (tous alignements)","Maximal monotone runs (all alignments)"),fontWeight=FontWeight.SemiBold,fontSize=12.sp)
    Text(tr("Longueur minimale : ","Minimum length: ")+runs.minimumWords,fontSize=11.sp)
    for(row in runs.rows){
        Text(row.encoding+" · "+tr("croissantes / décroissantes : ","increasing / decreasing: ")+row.increasing+" / "+row.decreasing,fontSize=12.sp)
        Text(tr("Pas constant / variable : ","Constant / variable step: ")+row.constantStep+" / "+row.variableStep+
            " · "+tr("plus longue : ","longest: ")+row.longestWords,fontSize=11.sp)
    }
    Text(tr("Les alignements et encodages peuvent se recouvrir. Aucun axe ni dimension de table validés.",
        "Alignments and encodings may overlap. No verified axis or table dimensions."),fontSize=11.sp)
    Text(tr("Hypothèses de grilles à deux axes","Two-axis grid hypotheses"),fontWeight=FontWeight.SemiBold,fontSize=12.sp)
    for(row in report.tableShapes.rows){
        Text(row.encoding+" · "+tr("candidats examinés / recensés : ","candidates evaluated / eligible: ")+row.evaluated+" / "+row.eligible,fontSize=12.sp)
        val top=row.shapes.sortedWith(compareByDescending<KnowledgeTableShapes.Shape>{it.count}.thenBy{it.firstAxisWords}.thenBy{it.secondAxisWords})
        for(s in top.take(8))Text(s.firstAxisWords.toString()+" × "+s.secondAxisWords+" : "+s.count,fontSize=11.sp)
        if(top.size>8)Text(tr("Autres dimensions dans le rapport local.","Other dimensions in the local report."),fontSize=11.sp)
        if(row.truncated)Text(tr("Échantillonnage limité : résultats partiels.","Sampling limit reached: partial results."),fontSize=11.sp)
    }
    Text(tr("Les dimensions sont des indices statistiques, sans fonction ni unité validées.",
        "Dimensions are statistical hints, with no verified function or unit."),fontSize=11.sp)
    Text(tr("Statistiques seulement : ni compression, ni chiffrement, ni tables, ni organisation ECU ne sont établis.",
        "Statistics only: compression, encryption, tables and ECU layout are not established."),fontSize=11.sp)
}

@Composable
internal fun TableIdentityReport(report:KnowledgeTableIdentity.Report,french:Boolean){
    fun tr(fr:String,en:String)=if(french)fr else en
    Text(tr("Correspondances binaires des champs documentés","Raw matches of reviewed fields"),fontWeight=FontWeight.Bold,fontSize=12.sp)
    Text(tr("Définitions présentées / recensées : ","Definitions shown / indexed: ")+report.reportedCount+" / "+report.definitionCount,fontSize=11.sp)
    var showAll by remember(report){mutableStateOf(false)}
    fun unique(status:KnowledgeTableIdentity.Status?)=status==KnowledgeTableIdentity.Status.SAME_POSITION_UNIQUE||status==KnowledgeTableIdentity.Status.RELOCATED_UNIQUE
    val priority=report.rows.sortedBy{when{
        unique(it.status)->0
        unique(it.axisHint?.status)||unique(it.valuesHint?.status)->1
        it.status==KnowledgeTableIdentity.Status.AMBIGUOUS||it.axisHint?.status==KnowledgeTableIdentity.Status.AMBIGUOUS||it.valuesHint?.status==KnowledgeTableIdentity.Status.AMBIGUOUS->2
        else->3
    }}
    fun statusLabel(status:KnowledgeTableIdentity.Status)=when(status){
            KnowledgeTableIdentity.Status.SAME_POSITION_UNIQUE->tr("Correspondance unique à la position de référence","Unique match at reference position")
            KnowledgeTableIdentity.Status.RELOCATED_UNIQUE->tr("Correspondance unique déplacée","Unique relocated match")
            KnowledgeTableIdentity.Status.AMBIGUOUS->tr("Plusieurs correspondances","Multiple matches")
            KnowledgeTableIdentity.Status.NOT_FOUND->tr("Aucune correspondance exacte","No exact match")
            KnowledgeTableIdentity.Status.INSUFFICIENT_PATTERN->tr("Motif insuffisamment distinctif","Insufficiently distinctive pattern")
            KnowledgeTableIdentity.Status.SCAN_BUDGET->tr("Budget de recherche atteint","Search budget reached")
            KnowledgeTableIdentity.Status.SEARCH_INCOMPLETE->tr("Recherche incomplète","Incomplete search")
        }
    for(row in if(showAll)priority else priority.take(12)){
        Text(row.name.localized(french)+" · "+row.rows+" × "+row.columns,fontWeight=FontWeight.SemiBold,fontSize=12.sp)
        Text(statusLabel(row.status),fontSize=11.sp)
        row.axisHint?.let{hint->
            Text(tr("Recherche distincte des axes : ","Separate axis search: ")+statusLabel(hint.status),fontSize=11.sp)
            if(unique(hint.status))Text(tr("Octets différents dans la zone présumée : ","Different bytes in hypothesized region: ")+hint.changedBytes+" / "+hint.comparedBytes,fontSize=11.sp)
        }
        row.valuesHint?.let{hint->
            Text(tr("Recherche distincte des données brutes : ","Separate raw payload search: ")+statusLabel(hint.status),fontSize=11.sp)
            if(unique(hint.status)){
                Text(tr("Octets différents dans les axes présumés : ","Different bytes in hypothesized axes: ")+hint.changedBytes+" / "+hint.comparedBytes,fontSize=11.sp)
                Text(tr("Champs d’axe différents : ","Different axis fields: ")+hint.changedFields+" / "+hint.axisCount,fontSize=11.sp)
            }
        }
    }
    if(priority.size>12)TextButton(onClick={showAll=!showAll}){Text(if(showAll)tr("Réduire","Show less")else tr("Afficher toutes les correspondances","Show all matches"))}
    if(report.truncated)Text(tr("Résultats partiels : aucune conclusion pour les recherches limitées.","Partial results: no conclusion for bounded searches."),fontSize=11.sp)
    Text(tr("Des axes ou des données identiques ne valident pas les autres champs. Écarts en octets, pas en valeurs physiques. Ni définition locale ni fonction moteur validées.",
        "Identical axes or payload do not validate other fields. Differences are bytes, not engineering values. No verified local definition or engine function."),fontSize=11.sp)
}

@Composable
internal fun TableCorroborationSummary(result:KnowledgeTableCorroboration.Result,french:Boolean){
    fun tr(fr:String,en:String)=if(french)fr else en
    val summary=result.summary
    Text(tr("Recoupement multiréférence","Cross-reference corroboration"),fontWeight=FontWeight.Bold)
    Text(tr("Références analysées / tentées / éligibles dans la sélection : ","References analyzed / attempted / eligible in shortlist: ")+
        summary.analyzedReferenceCount+" / "+result.attemptedCount+" / "+result.eligibleShortlistCount,fontSize=12.sp)
    Text(tr("Sélection / cartographies documentées éligibles : ","Shortlisted / eligible reviewed calibration objects: ")+result.shortlistCount+" / "+result.candidateCount,fontSize=11.sp)
    Text(tr("Analyses partielles / références indisponibles : ","Partial analyses / unavailable references: ")+
        summary.partialReferenceCount+" / "+summary.unavailableReferenceCount,fontSize=11.sp)
    if(summary.rows.isEmpty())Text(tr("Aucune correspondance unique exploitable dans les références analysées.","No usable unique match in analyzed references."),fontSize=12.sp)
    else{
        val counts=summary.supportCounts
        Text(tr("Correspondances complètes / partielles complémentaires / géométriques : ","Full / complementary partial / geometry matches: ")+
            counts.getValue(KnowledgeTableCorroboration.SupportLevel.REPEATED_FULL)+" / "+
            counts.getValue(KnowledgeTableCorroboration.SupportLevel.COMPLEMENTARY_PARTIAL)+" / "+
            counts.getValue(KnowledgeTableCorroboration.SupportLevel.CONCORDANT_GEOMETRY),fontSize=11.sp)
        Text(tr("Hypothèses isolées / concurrentes : ","Isolated / competing hypotheses: ")+
            counts.getValue(KnowledgeTableCorroboration.SupportLevel.ISOLATED)+" / "+
            counts.getValue(KnowledgeTableCorroboration.SupportLevel.COMPETING),fontSize=11.sp)
    }
    var showAll by remember(result){mutableStateOf(false)}
    for(row in if(showAll)summary.rows else summary.rows.take(12)){
        Text(row.name.localized(french)+" · "+row.rows+" × "+row.columns,fontWeight=FontWeight.SemiBold,fontSize=12.sp)
        val label=when(row.status){
            KnowledgeTableCorroboration.Status.SINGLE_REFERENCE->tr("Une seule référence","Single reference")
            KnowledgeTableCorroboration.Status.CONCORDANT->tr("Positions et géométrie concordantes","Concordant positions and geometry")
            KnowledgeTableCorroboration.Status.MULTIPLE_LOCATIONS->tr("Plusieurs emplacements proposés","Multiple proposed locations")
        }
        Text(label+" · "+tr("références : ","references: ")+row.referenceCount+" · "+tr("emplacements : ","locations: ")+row.locationCount,fontSize=11.sp)
        Text(tr("Soutien maximal d’un emplacement : ","Highest support for one location: ")+row.bestLocationReferenceCount,fontSize=11.sp)
        if(row.exactCorroborated)Text(tr("Identité brute complète retrouvée par plusieurs références.","Full raw identity found by multiple references."),fontSize=11.sp)
        if(row.complementaryPartial)Text(tr("Axes et données retrouvés séparément par des binaires distincts au même emplacement.",
            "Axes and payload found separately by distinct binaries at the same location."),fontSize=11.sp)
        if(row.supportLevel==KnowledgeTableCorroboration.SupportLevel.COMPETING)
            Text(tr("Les emplacements concurrents empêchent de retenir une hypothèse unique.",
                "Competing locations prevent choosing a single hypothesis."),fontSize=11.sp)
    }
    if(summary.rows.size>12)TextButton(onClick={showAll=!showAll}){Text(if(showAll)tr("Réduire","Show less")else tr("Afficher toutes les observations","Show all observations"))}
    Text(tr("Des fichiers distincts ne constituent pas forcément des sources indépendantes. Ni définition locale ni compatibilité validées.",
        "Distinct binaries are not necessarily independent sources. No verified local definition or compatibility."),fontSize=11.sp)
}
