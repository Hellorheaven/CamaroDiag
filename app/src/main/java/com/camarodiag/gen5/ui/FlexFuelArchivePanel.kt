package com.camarodiag.gen5.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.camarodiag.gen5.R
import com.camarodiag.gen5.data.obd.EcuBackupBinaryCorrelation
import com.camarodiag.gen5.data.obd.EcuBackupCoverage
import com.camarodiag.gen5.ui.theme.*

@Composable
private fun archiveRoleLabel(role: FlexFuelArchiveStore.Role): String = stringResource(when (role) {
    FlexFuelArchiveStore.Role.REFERENCE -> R.string.flexfuel_archive_reference
    FlexFuelArchiveStore.Role.GASOLINE -> R.string.flexfuel_archive_gasoline
    FlexFuelArchiveStore.Role.E85 -> R.string.flexfuel_archive_e85
    FlexFuelArchiveStore.Role.INTERMEDIATE -> R.string.flexfuel_archive_intermediate
    FlexFuelArchiveStore.Role.OTHER -> R.string.flexfuel_archive_other
})

/** Local file selection is deliberately distinct from active ECU calibration. */
@Composable
internal fun FlexFuelArchivePanel(viewModel: MainViewModel, token: FlexFuelArchiveContext?,
    withExportFolder: (() -> Unit) -> Unit,
    corpus:com.camarodiag.gen5.knowledge.KnowledgeCorpus?=null,
    french:Boolean=false,signedCorpus:Boolean=false,
    identity:com.camarodiag.gen5.knowledge.KnowledgeIdentityObservation?=null, observedOsId:Long?=null) {
    val observed by viewModel.flexFuelArchive.collectAsState()
    val workspace by viewModel.calibrationWorkspace.collectAsState()
    val state = observed.takeIf { it.context == token } ?: FlexFuelArchiveState()
    var role by remember(token) { mutableStateOf(FlexFuelArchiveStore.Role.REFERENCE) }
    var menu by remember(token) { mutableStateOf(false) }
    var reference by remember(token) { mutableStateOf<FlexFuelArchiveStore.Entry?>(null) }
    var candidate by remember(token) { mutableStateOf<FlexFuelArchiveStore.Entry?>(null) }
    var cohortCandidates by remember(token,reference){mutableStateOf<List<FlexFuelArchiveStore.Entry>>(emptyList())}
    var explainCohort by remember(token,corpus,state.cohort,reference,cohortCandidates){mutableStateOf(false)}
    var explain by remember(token,corpus,state.comparison,state.busy){mutableStateOf(false)}
    var explainCatalogue by remember(token,corpus,state.catalogueComparison,signedCorpus){mutableStateOf(false)}
    var explainDetail by remember(token,corpus,state.catalogueDetail,signedCorpus){mutableStateOf(false)}
    var explainStructure by remember(token,corpus,state.structure){mutableStateOf(false)}
    var showStructure by remember(token,state.structure){mutableStateOf(false)}
    val corroborationSelections=remember(token,corpus,signedCorpus){
        if(token!=null&&corpus!=null&&signedCorpus)
            com.camarodiag.gen5.knowledge.KnowledgeTableCorroboration.selections(corpus.assets,
                com.camarodiag.gen5.knowledge.knowledgeContext(token.vehicle))
        else emptyList()
    }
    var corroborationEntry by remember(token,corpus,signedCorpus){mutableStateOf<FlexFuelArchiveStore.Entry?>(null)}
    var explainCorroboration by remember(token,corpus,state.corroboration,signedCorpus){mutableStateOf(false)}
    var reviewCorroboration by remember(token,corpus,state.corroboration,signedCorpus){mutableStateOf(false)}
    val canReview=signedCorpus&&token!=null&&corpus!=null&&
        com.camarodiag.gen5.BuildConfig.COMMUNITY_ORIGIN.isNotBlank()&&
        com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid==token.scope.owner
    var pendingDelete by remember(token) { mutableStateOf<FlexFuelArchiveStore.Entry?>(null) }
    // Preserve the actual originating account/vehicle, never rebind a returned URI.
    var pendingImport by remember { mutableStateOf<Pair<FlexFuelArchiveContext, FlexFuelArchiveStore.Role>?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val request = pendingImport
        pendingImport = null
        if (uri != null && request != null && request.first == token)
            viewModel.importFlexFuelArchive(request.first, request.second, uri)
    }
    LaunchedEffect(token) {
        token?.let(viewModel::refreshFlexFuelArchive)
    }
    LaunchedEffect(state.entries) {
        if (reference !in state.entries) reference = null
        if (candidate !in state.entries) candidate = null
        if (pendingDelete !in state.entries) pendingDelete = null
        cohortCandidates=cohortCandidates.filter{it in state.entries}
    }
    Card(colors = CardDefaults.cardColors(containerColor = SurfaceDark)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.flexfuel_archive_title), color = CamaroAmber, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.flexfuel_archive_notice), color = TextMuted, fontSize = 12.sp)
            Text(stringResource(R.string.flexfuel_archive_phz_notice), color = TextMuted, fontSize = 12.sp)
            if (token == null) {
                Text(stringResource(R.string.flexfuel_archive_vin_required), color = CamaroAmber)
                return@Column
            }
            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (state.canCancel && state.busy) OutlinedButton(onClick={viewModel.cancelFlexFuelArchiveComparison(token)},modifier=Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.functional_evap_cancel))
            }
            if (state.cancelled) Text(stringResource(R.string.flexfuel_archive_comparison_cancelled),color=TextMuted)
            if (state.failed) Text(stringResource(R.string.flexfuel_archive_failed), color = WarnRed)
            Text(stringResource(R.string.flexfuel_archive_count, state.entries.size, FlexFuelArchiveStore.MAX_ENTRIES))
            Text(stringResource(R.string.flexfuel_archive_working_notice), color = TextMuted, fontSize = 12.sp)
            val working = state.workingSelection
            Text(stringResource(R.string.flexfuel_archive_working_current,
                working?.let { archiveRoleLabel(it.role) + " · " + it.sha256.take(12) }
                    ?: stringResource(R.string.obd_not_available)), color = CamaroAmber, fontSize = 12.sp)
            if (working != null) OutlinedButton(onClick = { viewModel.selectFlexFuelArchive(token, null) },
                enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.flexfuel_archive_working_clear))
            }
            state.exportedPath?.let {
                Text(stringResource(if(state.comparison!=null||state.cohort!=null)
                    R.string.flexfuel_archive_report_exported else R.string.flexfuel_archive_exported, it),
                    color = OkGreen, fontSize = 12.sp)
            }
            Box {
                OutlinedButton(onClick = { menu = true }, enabled = !state.busy && pendingImport == null,
                    modifier = Modifier.fillMaxWidth()) { Text(archiveRoleLabel(role)) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    FlexFuelArchiveStore.Role.entries.forEach { option ->
                        DropdownMenuItem(text = { Text(archiveRoleLabel(option)) },
                            onClick = { role = option; menu = false })
                    }
                }
            }
            Button(onClick = {
                pendingImport = token to role
                picker.launch(arrayOf("*/*"))
            }, enabled = !state.busy && pendingImport == null && state.entries.size < FlexFuelArchiveStore.MAX_ENTRIES,
                modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.flexfuel_archive_import))
            }
            OutlinedButton(onClick = { viewModel.refreshFlexFuelArchive(token) }, enabled = !state.busy,
                modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.flexfuel_archive_refresh)) }
            OutlinedButton(onClick={viewModel.auditFlexFuelArchive(token)},enabled=!state.busy && state.entries.isNotEmpty(),
                modifier=Modifier.fillMaxWidth()) { Text(stringResource(R.string.flexfuel_archive_integrity_check)) }
            val audit=state.integrityAudit
            if(audit!=null) {
                Text(stringResource(R.string.flexfuel_archive_integrity_summary,audit.verifiedCount,audit.rows.size),
                    color=if(audit.verifiedCount==audit.rows.size)OkGreen else CamaroAmber,fontSize=12.sp)
                Text(stringResource(R.string.flexfuel_archive_integrity_notice),color=TextMuted,fontSize=11.sp)
                audit.duplicateGroups.forEach { group ->
                    Text(stringResource(R.string.flexfuel_archive_duplicate_roles,group.joinToString(" / ") { it.role.name }),
                        color=CamaroAmber,fontSize=12.sp)
                }
            }
            for (entry in state.entries) {
                HorizontalDivider()
                Text(archiveRoleLabel(entry.role), fontWeight = FontWeight.SemiBold)
                Text("${entry.size} B", fontSize = 12.sp)
                Text(stringResource(when (entry.origin) {
                    FlexFuelArchiveStore.Origin.RAW_IMPORT -> R.string.flexfuel_archive_origin_raw
                    FlexFuelArchiveStore.Origin.PHZ_MAIN_IMPORT -> R.string.flexfuel_archive_origin_phz
                    FlexFuelArchiveStore.Origin.LEGACY_UNKNOWN -> R.string.flexfuel_archive_origin_unknown
                }), fontSize = 11.sp, color = TextMuted)
                Text("SHA-256: ${entry.sha256}", fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                val integrity=audit?.rows?.singleOrNull { it.entry==entry }?.status
                if(integrity!=null) Text(stringResource(when(integrity) {
                    FlexFuelArchiveStore.Integrity.VERIFIED_BYTES -> R.string.flexfuel_archive_integrity_verified
                    FlexFuelArchiveStore.Integrity.INVALID_SIZE -> R.string.flexfuel_archive_integrity_size
                    FlexFuelArchiveStore.Integrity.CHANGED_BYTES -> R.string.flexfuel_archive_integrity_changed
                    FlexFuelArchiveStore.Integrity.UNREADABLE -> R.string.flexfuel_archive_integrity_unreadable
                }),color=if(integrity==FlexFuelArchiveStore.Integrity.VERIFIED_BYTES)OkGreen else WarnRed,fontSize=12.sp)
                val usable=entry.validSize && (integrity==null || integrity==FlexFuelArchiveStore.Integrity.VERIFIED_BYTES)
                if (!entry.validSize) Text(stringResource(R.string.flexfuel_archive_failed), color = WarnRed)
                FilterChip(selected = reference == entry, onClick = { reference = entry },
                    enabled = !state.busy && usable, label = { Text(stringResource(R.string.flexfuel_archive_select_reference)) })
                FilterChip(selected = candidate == entry, onClick = { candidate = entry },
                    enabled = !state.busy && usable, label = { Text(stringResource(R.string.flexfuel_archive_select_candidate)) })
                val baseline=reference
                if(baseline!=null&&entry.sha256!=baseline.sha256&&entry.size==baseline.size&&
                    entry.size<=com.camarodiag.gen5.data.obd.CalibrationCohortComparer.MAX_FILE_BYTES){
                    val selected=entry in cohortCandidates
                    FilterChip(selected=selected,onClick={
                        cohortCandidates=if(selected)cohortCandidates-entry else cohortCandidates+entry
                    },enabled=!state.busy&&usable&&(selected||cohortCandidates.size<3&&
                        cohortCandidates.none{it.sha256==entry.sha256}),
                        label={Text(stringResource(R.string.flexfuel_archive_cohort_candidate))})
                }
                FilterChip(selected = state.workingSelection == entry,
                    onClick = { viewModel.selectFlexFuelArchive(token, entry) },
                    enabled = !state.busy && usable,
                    label = { Text(stringResource(R.string.flexfuel_archive_working_select)) })
                OutlinedButton(onClick = { withExportFolder { viewModel.exportFlexFuelArchive(token, entry) } },
                    enabled = !state.busy && usable, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.flexfuel_archive_export_copy))
                }
                OutlinedButton(onClick={viewModel.inspectFlexFuelStructure(token,entry)},
                    enabled=!state.busy&&usable&&entry.size<=com.camarodiag.gen5.knowledge.KnowledgeAssetDownload.MOBILE_MAX,
                    modifier=Modifier.fillMaxWidth()){
                    Text(stringResource(R.string.flexfuel_archive_structure))
                }
                state.structure?.takeIf{it.entry==entry&&!state.busy}?.let{inspected->
                    Text(stringResource(R.string.flexfuel_archive_structure_summary,inspected.report.localSizeBytes,
                        inspected.report.blockCount),fontSize=12.sp)
                    OutlinedButton(onClick={showStructure=!showStructure},modifier=Modifier.fillMaxWidth()){
                        Text(stringResource(if(showStructure)R.string.flexfuel_knowledge_hide else R.string.flexfuel_knowledge_show))
                    }
                    if(showStructure)com.camarodiag.gen5.knowledge.BinaryStructureSummary(inspected.report,french)
                    if(corpus!=null)OutlinedButton(onClick={explainStructure=true},modifier=Modifier.fillMaxWidth()){
                        Text(stringResource(R.string.flexfuel_archive_explain_local))
                    }
                }
                if(corpus!=null){
                    OutlinedButton(onClick={viewModel.identifyFlexFuelArchive(token,entry,corpus)},
                        enabled=!state.busy&&usable,modifier=Modifier.fillMaxWidth()){
                        Text(stringResource(R.string.flexfuel_archive_identify))
                    }
                    state.identification?.takeIf{it.entry==entry&&it.corpus===corpus&&!state.busy}?.report?.let{report->
                        Text(stringResource(R.string.flexfuel_archive_identify_matches,report.totalMatches),fontSize=12.sp)
                        report.embeddedEngine?.let { observation ->
                            Text(if (french) "Motorisation du VIN interne candidat : ${observation.engineRpo} (${observation.repeatedRecords} occurrences concordantes)."
                                else "Embedded candidate VIN engine: ${observation.engineRpo} (${observation.repeatedRecords} matching records).",
                                fontSize=12.sp)
                            if (observation.selectedEngineConflict == true)
                                Text(if (french) "Motorisation différente du véhicule sélectionné. Les références du catalogue concernent le profil sélectionné, pas nécessairement ce fichier."
                                    else "Engine differs from the selected vehicle. Catalogue references relate to the selected profile, not necessarily this file.",
                                    color=CamaroAmber,fontSize=12.sp)
                            Text(if (french) "Indice de personnalisation uniquement : ne prouve pas la compatibilité du firmware."
                                else "Personalization evidence only: does not prove firmware compatibility.", color=TextMuted,fontSize=11.sp)
                        }
                        for(match in report.matches){
                            Text(match.reference.family+" · "+match.reference.kind+" · "+match.reference.id,
                                fontSize=11.sp)
                            val ref=match.reference
                            val unknown=stringResource(R.string.obd_not_available)
                            Text(stringResource(R.string.flexfuel_archive_match_identity,
                                ref.hardware?.takeIf{it.isNotBlank()}?:unknown,
                                ref.os?.takeIf{it.isNotBlank()}?:unknown,
                                ref.software?.takeIf{it.isNotBlank()}?:unknown),fontSize=11.sp)
                            val alignment=remember(match,identity,observedOsId){
                                com.camarodiag.gen5.knowledge.KnowledgeIdentityLookup.alignArchiveReference(
                                    match,identity,observedOsId)
                            }
                            alignment?.let{ArchivePhysicalIdentityAlignment(it)}
                            Text(stringResource(when(match.scope){
                                com.camarodiag.gen5.knowledge.FlexFuelArchiveKnowledge.Scope.ENGINE_MATCH->R.string.flexfuel_archive_scope_match
                                com.camarodiag.gen5.knowledge.FlexFuelArchiveKnowledge.Scope.ENGINE_UNCONFIRMED->R.string.flexfuel_archive_scope_unknown
                                else->R.string.flexfuel_archive_scope_other
                            }),fontSize=11.sp)
                        }
                        Text(stringResource(R.string.flexfuel_archive_identify_candidates,report.sameSizeCandidates,report.otherSizeCandidates),fontSize=11.sp)
                        if(report.ambiguousFamilyObjects>0)
                            Text(stringResource(R.string.flexfuel_archive_ambiguous_objects,
                                report.ambiguousFamilyObjects),color=CamaroAmber,fontSize=11.sp)
                        Text(stringResource(R.string.flexfuel_archive_identify_notice),color=TextMuted,fontSize=11.sp)
                        if(signedCorpus&&entry.size<=com.camarodiag.gen5.knowledge.KnowledgeAssetDownload.MOBILE_MAX){
                            report.families.filter{it.leads.isNotEmpty()}.forEach{group->
                                Text(group.family+" · "+stringResource(R.string.flexfuel_archive_identify_candidates,
                                    group.sameSizeObjects,group.otherSizeObjects),fontSize=11.sp)
                                OutlinedButton(onClick={viewModel.compareFlexFuelCatalogue(token,entry,corpus,group.family)},
                                    enabled=!state.busy,modifier=Modifier.fillMaxWidth()){
                                    Text(stringResource(R.string.flexfuel_archive_compare_catalogue,group.family,group.leads.size))
                                }
                            }
                        }
                    }
                }
                state.catalogueComparison?.takeIf{it.entry==entry&&it.corpus===corpus&&signedCorpus&&!state.busy}?.let{batch->
                    val report=batch.report
                    Text(stringResource(R.string.flexfuel_archive_catalogue_result,batch.family,report.comparedCount,report.attemptedCount,
                        report.identification.comparisonCandidateCount),fontSize=12.sp)
                    report.groups.forEach{group->
                        Text(group.kind,fontWeight=FontWeight.SemiBold,fontSize=11.sp)
                        group.ranked.take(4).forEach{row->
                            Text(stringResource(R.string.flexfuel_archive_catalogue_distance,row.lead.referenceId,
                                requireNotNull(row.comparison).changedBytes),fontSize=11.sp)
                            OutlinedButton(onClick={viewModel.detailFlexFuelCatalogue(token,batch,row.lead)},
                                enabled=!state.busy,modifier=Modifier.fillMaxWidth()){
                                Text(stringResource(R.string.flexfuel_archive_catalogue_detail))
                            }
                        }
                        Text(stringResource(R.string.flexfuel_archive_catalogue_unranked,group.unranked.size),fontSize=11.sp)
                    }
                    Text(stringResource(R.string.flexfuel_archive_catalogue_notice),color=TextMuted,fontSize=11.sp)
                    if(report.comparedCount>0)OutlinedButton(onClick={explainCatalogue=true},modifier=Modifier.fillMaxWidth()){
                        Text(stringResource(R.string.flexfuel_archive_explain_local))
                    }
                }
                state.catalogueDetail?.takeIf{it.batch.entry==entry&&it.batch.corpus===corpus&&signedCorpus&&!state.busy}?.let{detail->
                    HorizontalDivider()
                    Text(detail.lead.referenceId,fontWeight=FontWeight.Bold,fontSize=12.sp)
                    val insight=remember(detail){com.camarodiag.gen5.knowledge.KnowledgeAssetInsights.analyze(detail.evidence)}
                    com.camarodiag.gen5.knowledge.AssetInsightsSummary(insight,french)
                    com.camarodiag.gen5.knowledge.ReviewedTableReport(detail.evidence.tables,french)
                    detail.evidence.tableIdentity?.let{com.camarodiag.gen5.knowledge.TableIdentityReport(it,french)}
                    OutlinedButton(onClick={explainDetail=true},modifier=Modifier.fillMaxWidth()){
                        Text(stringResource(R.string.flexfuel_archive_explain_local))
                    }
                }
                if(corpus!=null&&signedCorpus&&usable&&entry.size<=com.camarodiag.gen5.knowledge.KnowledgeAssetDownload.MOBILE_MAX){
                    OutlinedButton(onClick={corroborationEntry=entry},enabled=!state.busy&&corroborationSelections.isNotEmpty(),
                        modifier=Modifier.fillMaxWidth()){
                        Text(stringResource(R.string.flexfuel_archive_corroborate))
                    }
                    if(corroborationSelections.isEmpty())Text(stringResource(R.string.flexfuel_archive_corroborate_unavailable),
                        fontSize=11.sp,color=TextMuted)
                }
                state.corroboration?.takeIf{it.entry==entry&&it.corpus===corpus&&signedCorpus&&!state.busy}?.let{result->
                    HorizontalDivider()
                    Text(result.selection.family+" · "+result.selection.fuel,fontWeight=FontWeight.Bold)
                    com.camarodiag.gen5.knowledge.TableCorroborationSummary(result.result,french)
                    OutlinedButton(onClick={explainCorroboration=true},modifier=Modifier.fillMaxWidth()){
                        Text(stringResource(R.string.flexfuel_archive_explain_local))
                    }
                    if(canReview)OutlinedButton(onClick={reviewCorroboration=true},modifier=Modifier.fillMaxWidth()){
                        Text(stringResource(R.string.flexfuel_archive_request_documentary_review))
                    }
                }
                TextButton(onClick = { pendingDelete = entry }, enabled = !state.busy) {
                    Text(stringResource(R.string.flexfuel_archive_delete), color = WarnRed)
                }
            }
            val first = reference
            val second = candidate
            val rejected=audit?.rows.orEmpty().filter { it.status!=FlexFuelArchiveStore.Integrity.VERIFIED_BYTES }.map { it.entry }.toSet()
            Button(onClick = {
                if (first != null && second != null && first != second && first !in rejected && second !in rejected)
                    viewModel.compareFlexFuelArchive(token, first, second)
            }, enabled = !state.busy && first != null && second != null && first != second && first !in rejected && second !in rejected,
                modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.flexfuel_archive_compare))
            }
            Text(stringResource(R.string.flexfuel_archive_cohort_notice),fontSize=11.sp,color=TextMuted)
            OutlinedButton(onClick={
                if(first!=null)viewModel.compareFlexFuelCohort(token,first,cohortCandidates)
            },enabled=!state.busy&&first!=null&&first in state.entries&&first !in rejected&&
                cohortCandidates.size in 2..3&&cohortCandidates.all{it in state.entries&&it !in rejected},
                modifier=Modifier.fillMaxWidth()){
                Text(stringResource(R.string.flexfuel_archive_cohort_compare,cohortCandidates.size))
            }
            state.cohort?.takeIf{it.reference==first&&it.candidates==cohortCandidates&&!state.busy}?.let{cohort->
                com.camarodiag.gen5.knowledge.CalibrationCohortSummary(cohort.result,french)
                if(cohort.experimentalLayouts.any { it!=null }) {
                    Text(if(french) "Paramètres expérimentaux par fichier (même référence)" else
                        "Experimental parameters by file (same reference)", fontWeight=FontWeight.Bold)
                    cohort.experimentalLayouts.forEachIndexed { index,report ->
                        Text("${index+1}. ${archiveRoleLabel(cohort.candidates[index].role)} · ${cohort.candidates[index].sha256.take(12)}",
                            fontSize=12.sp,color=CamaroAmber)
                        if(report==null) Text(if(french) "Structure non reconnue : aucune interprétation E39." else
                            "Layout not recognized: no E39 interpretation.",color=TextMuted,fontSize=11.sp)
                        else ExperimentalE39Comparison(report,french,changedOnly=true)
                    }
                }
                if(!state.failed&&!state.cancelled) OutlinedButton(
                    onClick={withExportFolder { viewModel.exportFlexFuelCohort(token,cohort) }},
                    modifier=Modifier.fillMaxWidth()){
                    Text(stringResource(R.string.flexfuel_export_cohort_report))
                }
                if(corpus!=null)OutlinedButton(onClick={explainCohort=true},modifier=Modifier.fillMaxWidth()){
                    Text(stringResource(R.string.flexfuel_archive_explain_local))
                }
            }
            state.comparison?.takeIf { it.reference == first && it.candidate == second }?.let { comparison ->
                val result = comparison.result
                Text(stringResource(if (result.identical) R.string.cal_comparison_identical
                    else R.string.flexfuel_archive_difference), color = CamaroAmber)
                if (comparison.reference.size != comparison.candidate.size) {
                    Text(if (french) "Comparaison brute aux mêmes positions de fichier : un préfixe manquant peut décaler tous les octets."
                        else "Raw comparison at equal file positions: a missing prefix can shift all bytes.",
                        color = CamaroAmber, fontSize = 12.sp)
                }
                Text(stringResource(R.string.flexfuel_archive_counts, result.changedBytes,
                    result.appendedBytes, result.missingBytes))
                result.distribution?.let{d->
                    Text(stringResource(R.string.flexfuel_archive_distribution,d.changedBlocks,d.comparedBlocks,
                        d.longestChangedRun,d.maxChangedBytesInBlock),fontSize=12.sp)
                    Text(stringResource(R.string.flexfuel_archive_distribution_notice),color=TextMuted,fontSize=11.sp)
                }
                for (range in result.changedRanges.take(20)) {
                    Text("0x${range.startOffset.toString(16)} – 0x${range.endOffsetInclusive.toString(16)}",
                        fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                }
                val more = result.omittedRangeCount + (result.changedRanges.size - 20).coerceAtLeast(0)
                if (more > 0) Text(stringResource(R.string.cal_comparison_more_ranges, more))
                Text(stringResource(R.string.flexfuel_archive_comparison_notice), color = TextMuted, fontSize = 12.sp)
                if (!state.busy && !state.failed && !state.cancelled &&
                    comparison.reference in state.entries && comparison.candidate in state.entries) {
                    comparison.experimentalLayout?.let { ExperimentalE39Comparison(it, french) }
                    comparison.crossOsFlexFuel?.let { report ->
                        HorizontalDivider()
                        Text(if (french) "Correspondances FlexFuel inter-OS" else "Cross-OS FlexFuel matches",
                            fontWeight = FontWeight.Bold)
                        Text("12648907 → ${report.candidateOs} : ${report.matchedFieldCount}/7",
                            fontSize = 12.sp)
                        Text(if (report.referenceIsFirst) {
                            if (french) "Le premier fichier est la référence 2012." else "First file is the 2012 reference."
                        } else {
                            if (french) "Le second fichier est la référence 2012." else "Second file is the 2012 reference."
                        }, fontSize = 11.sp)
                        for (window in report.windows) {
                            Text("${window.region} · 16/32/64 : ${window.matchCounts.joinToString("/")}",
                                fontSize = 11.sp)
                            if (window.candidateWindowOffset == null) {
                                Text(if (french) "Aucune localisation unique corroborée." else "No corroborated unique location.",
                                    color = TextMuted, fontSize = 11.sp)
                            } else {
                                Text("${window.equalWindowBytes}/${window.windowBytes} " +
                                    if (french) "octets de fenêtre égaux" else "equal window bytes", fontSize = 11.sp)
                                for (field in window.fields) {
                                    Text("${field.key} · 0x${field.candidateFileOffset.toString(16).uppercase(java.util.Locale.ROOT)} · " +
                                        "${field.equalBytes}/${field.length}", fontSize = 11.sp)
                                }
                            }
                        }
                        Text(if (french) "Positions de fichier uniquement. Ni définition OBD ni identité sémantique prouvée."
                            else "File offsets only. No OBD definition or proven semantic identity.",
                            color = CamaroAmber, fontSize = 11.sp)
                    }
                    comparison.sameLengthLfx2012?.let { segments ->
                        HorizontalDivider()
                        Text(if (french) "Comparaison par segment LFX 2012 (même taille)"
                            else "LFX 2012 segment comparison (same size)", fontWeight = FontWeight.Bold)
                        Text("${segments.sourceVariantA} → ${segments.sourceVariantB}", fontSize = 12.sp)
                        Text(if (french) "Octets présents comparés : ${segments.fileSize} ; préfixe absent dans chaque fichier : ${segments.sourcePrefixMissingBytes}."
                            else "Present bytes compared: ${segments.fileSize}; missing prefix per file: ${segments.sourcePrefixMissingBytes}.", fontSize = 12.sp)
                        segments.namedSegments.forEach { row ->
                            Text("${row.segment}: ${row.changedBytes}", fontSize = 12.sp)
                        }
                        Text(if (french) "Différences avant calibration : ${segments.precalibrationDifferentBytes}"
                            else "Precalibration differences: ${segments.precalibrationDifferentBytes}", fontSize = 12.sp)
                        Text(if (french) "Octets expérimentaux FlexFuel différents : ${segments.experimentalWindowDifferentBytes} / ${segments.experimentalWindowComparedBytes}"
                            else "Different experimental FlexFuel bytes: ${segments.experimentalWindowDifferentBytes} / ${segments.experimentalWindowComparedBytes}", fontSize = 12.sp)
                        Text(if (french) "Une calibration identique ne prouve ni l’identité complète du firmware, ni une activation, ni la compatibilité ECU."
                            else "Identical calibration regions prove neither full firmware identity, activation nor ECU compatibility.", color = CamaroAmber, fontSize = 11.sp)
                    }
                    comparison.alignedLfx2012?.let { aligned ->
                        HorizontalDivider()
                        Text(if (french) "Comparaison LFX 2012 alignée sur la partie commune"
                            else "LFX 2012 comparison aligned over the common source bytes",
                            fontWeight = FontWeight.Bold)
                        Text(if (french)
                            "${aligned.comparedLogicalBytes} octets comparés ; préfixes absents : ${aligned.referenceMissingPrefixBytes} / ${aligned.candidateMissingPrefixBytes}."
                            else "${aligned.comparedLogicalBytes} bytes compared; missing prefixes: ${aligned.referenceMissingPrefixBytes} / ${aligned.candidateMissingPrefixBytes}.",
                            fontSize = 12.sp)
                        Text("${aligned.referenceVariant} → ${aligned.candidateVariant}", fontSize = 12.sp)
                        aligned.namedSegments.forEach { row ->
                            Text("${row.segment}: ${row.changedBytes}", fontSize = 12.sp)
                        }
                        Text(if (french) "Différences avant calibration : ${aligned.precalibrationDifferentBytes}"
                            else "Precalibration differences: ${aligned.precalibrationDifferentBytes}", fontSize = 12.sp)
                        Text(if (french) "Octets expérimentaux FlexFuel différents : ${aligned.experimentalWindowDifferentBytes} / ${aligned.experimentalWindowComparedBytes}"
                            else "Different experimental FlexFuel bytes: ${aligned.experimentalWindowDifferentBytes} / ${aligned.experimentalWindowComparedBytes}",
                            fontSize = 12.sp)
                        Text(if (french) "Les 160 octets absents ne sont ni comparés ni reconstruits. Aucune activation, compatibilité ECU ou programmation validée."
                            else "The missing 160 bytes are neither compared nor reconstructed. No activation, ECU compatibility or programming is verified.",
                            color = CamaroAmber, fontSize = 11.sp)
                    }
                    OutlinedButton(onClick={withExportFolder { viewModel.exportFlexFuelComparison(token,comparison) }},
                        modifier=Modifier.fillMaxWidth()){
                        Text(stringResource(R.string.flexfuel_export_binary_report))
                    }
                }
                if(corpus!=null && !state.busy && !state.failed && !state.cancelled &&
                    comparison.reference in state.entries && comparison.candidate in state.entries){
                    OutlinedButton(onClick={explain=true},modifier=Modifier.fillMaxWidth()){
                        Text(stringResource(R.string.flexfuel_archive_explain_local))
                    }
                }
            }
            HorizontalDivider()
            FlexFuelRecoveryCorrelationPanel(viewModel, token, state, workspace, reference, withExportFolder)

        }
    }
    val attached=state.comparison?.takeIf{it.reference==reference&&it.candidate==candidate&&
        it.reference in state.entries&&it.candidate in state.entries&&!state.busy&&!state.failed&&!state.cancelled}
    if(explain&&token!=null&&corpus!=null&&attached!=null&&
        com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid==token.scope.owner){
        val evidence=remember(attached){runCatching{
            val aligned = attached.alignedLfx2012
            val segments = attached.sameLengthLfx2012
            when {
                aligned != null -> com.camarodiag.gen5.knowledge.KnowledgeAssetChatEvidence.crossLengthSegmentComparison(aligned)
                segments != null -> com.camarodiag.gen5.knowledge.KnowledgeAssetChatEvidence.segmentComparison(segments)
                else -> com.camarodiag.gen5.knowledge.KnowledgeAssetChatEvidence.privateArchive(attached.result, attached.crossOsFlexFuel)
            }
        }.getOrNull()}
        if(evidence!=null){
            com.camarodiag.gen5.knowledge.KnowledgeChatPanel(corpus,
                com.camarodiag.gen5.knowledge.knowledgeContext(token.vehicle),french,
                fileEvidence=evidence,signed=false,accountUid=token.scope.owner){explain=false}
        }else AlertDialog(onDismissRequest={explain=false},
            title={Text(stringResource(R.string.flexfuel_archive_failed))},
            confirmButton={TextButton(onClick={explain=false}){Text(stringResource(R.string.functional_evap_cancel))}})
    }
    val batch=state.catalogueComparison?.takeIf{it.corpus===corpus&&it.entry in state.entries&&signedCorpus&&!state.busy}
    if(explainCatalogue&&token!=null&&corpus!=null&&batch!=null&&
        com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid==token.scope.owner){
        val evidence=remember(batch){com.camarodiag.gen5.knowledge.KnowledgeAssetChatEvidence.candidates(batch.report,corpus.assets)}
        com.camarodiag.gen5.knowledge.KnowledgeChatPanel(corpus,
            com.camarodiag.gen5.knowledge.knowledgeContext(token.vehicle),french,
            fileEvidence=evidence,signed=false,accountUid=token.scope.owner){explainCatalogue=false}
    }
    val detail=state.catalogueDetail?.takeIf{it.batch.corpus===corpus&&it.batch.entry in state.entries&&signedCorpus&&!state.busy}
    if(explainDetail&&token!=null&&corpus!=null&&detail!=null&&
        com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid==token.scope.owner){
        com.camarodiag.gen5.knowledge.KnowledgeChatPanel(corpus,
            com.camarodiag.gen5.knowledge.knowledgeContext(token.vehicle),french,
            fileEvidence=detail.evidence,signed=false,accountUid=token.scope.owner){explainDetail=false}
    }
    val structure=state.structure?.takeIf{it.entry in state.entries&&!state.busy}
    if(explainStructure&&token!=null&&corpus!=null&&structure!=null&&
        com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid==token.scope.owner){
        com.camarodiag.gen5.knowledge.KnowledgeChatPanel(corpus,
            com.camarodiag.gen5.knowledge.knowledgeContext(token.vehicle),french,
            fileEvidence=com.camarodiag.gen5.knowledge.KnowledgeAssetChatEvidence.Structure(structure.report),
            signed=false,accountUid=token.scope.owner){explainStructure=false}
    }
    val selectedForCorroboration=corroborationEntry
    if(selectedForCorroboration!=null&&token!=null&&corpus!=null&&signedCorpus&&
        selectedForCorroboration in state.entries&&!state.busy){
        AlertDialog(onDismissRequest={corroborationEntry=null},
            title={Text(stringResource(R.string.flexfuel_archive_corroborate))},
            text={Column(verticalArrangement=Arrangement.spacedBy(6.dp)){
                Text(stringResource(R.string.flexfuel_archive_corroborate_notice),fontSize=12.sp)
                for(selection in corroborationSelections){
                    OutlinedButton(onClick={
                        corroborationEntry=null
                        viewModel.corroborateFlexFuelArchive(token,selectedForCorroboration,corpus,selection)
                    },modifier=Modifier.fillMaxWidth()){
                        Text(stringResource(R.string.flexfuel_archive_corroborate_selection,
                            selection.family,selection.fuel,selection.uniqueObjects))
                    }
                }
            }},
            confirmButton={TextButton(onClick={corroborationEntry=null}){Text(stringResource(R.string.functional_evap_cancel))}})
    }
    val corroboration=state.corroboration?.takeIf{it.corpus===corpus&&it.entry in state.entries&&signedCorpus&&!state.busy}
    if(explainCorroboration&&token!=null&&corpus!=null&&corroboration!=null&&
        com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid==token.scope.owner){
        com.camarodiag.gen5.knowledge.KnowledgeChatPanel(corpus,
            com.camarodiag.gen5.knowledge.knowledgeContext(token.vehicle),french,
            fileEvidence=com.camarodiag.gen5.knowledge.KnowledgeAssetChatEvidence.Corroboration(corroboration.result),
            signed=false,accountUid=token.scope.owner){explainCorroboration=false}
    }
    if(reviewCorroboration&&canReview&&token!=null&&corpus!=null&&corroboration!=null){
        val client=remember(token.scope.owner){
            com.camarodiag.gen5.knowledge.CommunityContributionClient(
                com.camarodiag.gen5.BuildConfig.COMMUNITY_ORIGIN,token.scope.owner)
        }
        // Only a generic catalogue scope is passed, not the local report or entry.
        val selection=corroboration.selection
        key(client,token,corpus,selection){
            com.camarodiag.gen5.knowledge.CommunityContributionPanel(client,corpus,
                com.camarodiag.gen5.knowledge.knowledgeContext(token.vehicle),french,
                flexFuelReview=true,
                initialReviewScope=com.camarodiag.gen5.knowledge.KnowledgeTableReviewTargets.FuelScope(selection.family,selection.fuel),
                reviewOnly=true){reviewCorroboration=false}
        }
    }
    val cohort=state.cohort?.takeIf{it.reference==reference&&it.candidates==cohortCandidates&&
        it.reference in state.entries&&it.candidates.all{entry->entry in state.entries}&&!state.busy}
    if(explainCohort&&token!=null&&corpus!=null&&cohort!=null&&
        com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid==token.scope.owner){
        com.camarodiag.gen5.knowledge.KnowledgeChatPanel(corpus,
            com.camarodiag.gen5.knowledge.knowledgeContext(token.vehicle),french,
            fileEvidence=com.camarodiag.gen5.knowledge.KnowledgeAssetChatEvidence.Cohort(cohort.result),
            signed=false,accountUid=token.scope.owner){explainCohort=false}
    }
    pendingDelete?.let { entry ->
        if (token != null) AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.flexfuel_archive_delete)) },
            text = { Text(stringResource(R.string.flexfuel_archive_delete_confirm, entry.sha256.take(12))) },
            confirmButton = { TextButton(onClick = {
                pendingDelete = null
                viewModel.deleteFlexFuelArchive(token, entry)
            }, enabled = !state.busy) { Text(stringResource(R.string.flexfuel_archive_delete)) } },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) {
                Text(stringResource(R.string.functional_evap_cancel))
            } }
        )
    }
}


@Composable
private fun FlexFuelRecoveryCorrelationPanel(viewModel: MainViewModel, token: FlexFuelArchiveContext,
    state: FlexFuelArchiveState, workspace: CalibrationWorkspaceState, reference: FlexFuelArchiveStore.Entry?,
    withExportFolder: (() -> Unit) -> Unit) {
    val identity = workspace.physicalRecoveryIdentity
    val report = workspace.physicalRecoveryResult
    val vin = token.vehicle.vin.trim().uppercase(java.util.Locale.ROOT)
    val available = report?.verified == true && workspace.physicalRecoveryFolderUri != null &&
        identity != null && identity.vin == vin && identity.family.uppercase(java.util.Locale.ROOT) in setOf("E39", "E39A")
    Text(stringResource(R.string.flexfuel_recovery_title), color = CamaroAmber, fontWeight = FontWeight.Bold)
    Text(stringResource(R.string.flexfuel_recovery_notice), color = TextMuted, fontSize = 12.sp)
    if (!available || report == null) {
        Text(stringResource(R.string.flexfuel_recovery_required), color = TextMuted)
        return
    }
    val regions = report.sectors.map { it.region }.distinct().sortedBy { it.ordinal }
    var selected by remember(token, report.snapshotSha256) { mutableStateOf<EcuBackupCoverage.Region?>(null) }
    var expanded by remember(token, report.snapshotSha256) { mutableStateOf(false) }
    var base by remember(token, report.snapshotSha256, reference, selected) { mutableStateOf("") }
    val address = base.trim().removePrefix("0x").removePrefix("0X")
        .takeIf { it.matches(Regex("[0-9a-fA-F]{1,16}")) }?.toLongOrNull(16)
    val activeRegion = selected
    Text(stringResource(R.string.flexfuel_recovery_identity, identity?.family.orEmpty(),
        identity?.controller.orEmpty(), identity?.firmware.orEmpty()), fontSize = 12.sp)
    Box {
        OutlinedButton(onClick = { expanded = true }, enabled = !state.busy,
            modifier = Modifier.fillMaxWidth()) {
            Text(activeRegion?.name ?: stringResource(R.string.flexfuel_recovery_region))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            regions.forEach { region ->
                DropdownMenuItem(text = { Text(region.name) }, onClick = { selected = region; expanded = false })
            }
        }
    }
    OutlinedTextField(value = base, onValueChange = { base = it.take(18) },
        label = { Text(stringResource(R.string.flexfuel_recovery_base)) },
        enabled = !state.busy, singleLine = true, modifier = Modifier.fillMaxWidth())
    Button(onClick = {
        if (reference != null && address != null && activeRegion != null)
            viewModel.correlateFlexFuelArchive(token, reference, address, activeRegion)
    }, enabled = !state.busy && !workspace.physicalRecoveryReading && reference?.validSize == true &&
        address != null && activeRegion != null && activeRegion in regions, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.flexfuel_recovery_compare))
    }
    state.recovery?.takeIf {
        it.entry == reference && it.result.region == activeRegion && it.result.baseAddress == address &&
            it.result.snapshotSha256 == report.snapshotSha256
    }?.let { outcome ->
        val result = outcome.result
        outcome.receiptPath?.let {
            Text(stringResource(R.string.flexfuel_recovery_receipt_saved, it), color = OkGreen, fontSize = 12.sp)
        }
        Text(stringResource(R.string.flexfuel_recovery_count, result.matched, result.rows.size))
        Text(stringResource(R.string.flexfuel_recovery_sector_counts,
            result.different, result.partial, result.outside), fontSize = 12.sp)
        Text(stringResource(R.string.flexfuel_recovery_byte_counts,
            result.matchedBytes, result.differentBytes, result.untestedImageBytes), fontSize = 12.sp)
        Text(stringResource(if (result.entireImageMatchesInspectedBytes)
            R.string.flexfuel_recovery_image_match else R.string.flexfuel_recovery_image_unconfirmed),
            color = if (result.entireImageMatchesInspectedBytes) OkGreen else CamaroAmber, fontSize = 12.sp)
        Text(stringResource(R.string.flexfuel_recovery_no_restore), color = CamaroAmber, fontSize = 12.sp)
        for (row in result.rows.take(40)) {
            val label = when (row.status) {
                EcuBackupBinaryCorrelation.Status.MATCH -> R.string.flexfuel_recovery_match
                EcuBackupBinaryCorrelation.Status.DIFFERENT -> R.string.flexfuel_recovery_different
                EcuBackupBinaryCorrelation.Status.PARTIAL -> R.string.flexfuel_recovery_partial
                EcuBackupBinaryCorrelation.Status.OUTSIDE_IMAGE -> R.string.flexfuel_recovery_outside
            }
            Text("0x${row.sector.address.toString(16)} · ${row.sector.length} B · " + stringResource(label),
                color = if (row.status == EcuBackupBinaryCorrelation.Status.MATCH) OkGreen else TextMuted, fontSize = 12.sp)
        }
        if (result.rows.size > 40) Text(stringResource(R.string.cal_comparison_more_ranges, result.rows.size - 40))
        OutlinedButton(onClick = {
            withExportFolder {
                viewModel.correlateFlexFuelArchive(token, outcome.entry, result.baseAddress,
                    result.region, expectedReceipt = outcome)
            }
        }, enabled = !state.busy && !workspace.physicalRecoveryReading,
            modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.flexfuel_recovery_export_receipt))
        }
        Text(stringResource(R.string.flexfuel_recovery_notice), color = TextMuted, fontSize = 12.sp)
    }
}


/** This preview is local and documentary: layout matches alone do not identify
 * a physical controller, authenticate an OS, or validate an ECU calibration. */
@Composable
private fun ExperimentalE39Comparison(
    report: com.camarodiag.gen5.knowledge.E39FlexFuelBinaryEvidence.Comparison,
    french: Boolean,
    changedOnly: Boolean = false
) {
    val before = report.before
    val after = report.after
    val locale = if (french) java.util.Locale.FRANCE else java.util.Locale.ENGLISH
    fun number(value: Double, digits: Int) = String.format(locale, "%.${digits}f", value)
    HorizontalDivider()
    Text(if (french) "Lecture expérimentale des paramètres FlexFuel" else "Experimental FlexFuel parameter reading",
        fontWeight = FontWeight.Bold, color = CamaroAmber)
    if (report.candidateMissingPrefixBytes > 0) {
        Text(if (french)
            "Format candidat : préfixe de ${report.candidateMissingPrefixBytes} octets absent. Seuls les octets présents sont comparés ; aucun octet manquant n’est reconstruit."
        else "Candidate format: ${report.candidateMissingPrefixBytes}-byte prefix absent. Only present bytes are compared; no missing bytes are reconstructed.",
            color = CamaroAmber, fontSize = 11.sp)
    }
    Text(if (french) "Structure candidate E39 / OS 12648907 ; identification du fichier et compatibilité non confirmées."
        else "Candidate E39 / OS 12648907 layout; file identity and compatibility unconfirmed.",
        color = TextMuted, fontSize = 11.sp)
    Text(if (french) "Référence → fichier comparé (valeurs dans les fichiers uniquement)"
        else "Reference → compared file (file values only)", fontSize = 11.sp)
    val rows = listOf(
        Triple(if (french) "Activation déclarée" else "Activation flag", before.activation.name, after.activation.name),
        Triple(if (french) "Type de capteur" else "Sensor type", before.sensor.name, after.sensor.name),
        Triple(if (french) "Indicateur diagnostic" else "Diagnostic flag", before.diagnostic.name, after.diagnostic.name),
        Triple(if (french) "Fréquence par défaut" else "Default frequency",
            number(before.defaultFrequencyHz, 3) + " Hz", number(after.defaultFrequencyHz, 3) + " Hz"),
        Triple(if (french) "Seuil de composition" else "Composition threshold",
            number(before.compositionThresholdPercent, 4) + " %", number(after.compositionThresholdPercent, 4) + " %"),
        Triple(if (french) "Volume de délai" else "Delay volume",
            number(before.delayVolumeLiters, 6) + " L", number(after.delayVolumeLiters, 6) + " L"),
        Triple(if (french) "Volume de transition" else "Transition volume",
            number(before.transitionVolumeLiters, 6) + " L", number(after.transitionVolumeLiters, 6) + " L")
    )
    fun translate(value: String): String = if (!french) value else when (value) {
        "DISABLED" -> "Désactivé"
        "ENABLED" -> "Activé"
        "UNKNOWN" -> "Inconnu"
        "VIRTUAL" -> "Virtuel"
        "PHYSICAL" -> "Physique"
        else -> value
    }
    val displayedRows = if(changedOnly) rows.filter { it.second!=it.third } else rows
    if(displayedRows.isEmpty()) Text(if(french) "Aucun changement de valeur décodé." else
        "No decoded value change.",color=TextMuted,fontSize=12.sp)
    for ((label, first, second) in displayedRows) {
        Text("$label : ${translate(first)} → ${translate(second)}",
            fontSize = 12.sp, color = if (first != second) CamaroAmber else TextMuted)
    }
    Text(if (french)
        "Octets différents : paramètres ${report.parameterChanges.size} · contrôle ${report.controlChanges.size} · autres ${report.unexpectedChangeCount}"
        else "Changed bytes: parameters ${report.parameterChanges.size} · control ${report.controlChanges.size} · other ${report.unexpectedChangeCount}",
        color = if (report.expectedOffsetsOnly) CamaroAmber else WarnRed, fontSize = 12.sp)
    for (region in report.additiveRegions) {
        fun status(matches: Boolean) = if (matches) {
            if (french) "concordante" else "matches"
        } else {
            if (french) "non concordante" else "does not match"
        }
        Text(if (french)
            "Zone ${region.region} : référence ${status(region.originalMatches)} · fichier comparé ${status(region.candidateMatches)}"
            else "Region ${region.region}: reference ${status(region.originalMatches)} · compared file ${status(region.candidateMatches)}",
            fontSize = 11.sp, color = if (region.originalMatches && region.candidateMatches) TextMuted else WarnRed)
    }
    Text(if (report.additiveChecksumsValid) {
        if (french) "Sommes additives expérimentales concordantes (deux zones, deux fichiers)."
        else "Experimental additive sums agree (two regions, both files)."
    } else {
        if (french) "Au moins une somme additive expérimentale ne concorde pas."
        else "At least one experimental additive sum does not agree."
    }, color = if (report.additiveChecksumsValid) CamaroAmber else WarnRed, fontSize = 12.sp)
    Text(if (french) "Aucune certification du checksum complet, de la cartographie essence, ni de l’activation réelle. Aucune écriture autorisée."
        else "No certification of complete checksums, gasoline calibration, or actual activation. No write authorized.",
        color = TextMuted, fontSize = 11.sp)
}

@Composable
private fun ArchivePhysicalIdentityAlignment(report:com.camarodiag.gen5.knowledge.KnowledgeIdentityLookup.ReferenceAlignment){
    fun label(value:com.camarodiag.gen5.knowledge.KnowledgeIdentityLookup.Alignment):Int=when(value){
        com.camarodiag.gen5.knowledge.KnowledgeIdentityLookup.Alignment.UNKNOWN->R.string.flexfuel_alignment_unknown
        com.camarodiag.gen5.knowledge.KnowledgeIdentityLookup.Alignment.MATCH->R.string.flexfuel_alignment_match
        com.camarodiag.gen5.knowledge.KnowledgeIdentityLookup.Alignment.PARTIAL->R.string.flexfuel_alignment_partial
        com.camarodiag.gen5.knowledge.KnowledgeIdentityLookup.Alignment.DIFFERENT->R.string.flexfuel_alignment_different
        com.camarodiag.gen5.knowledge.KnowledgeIdentityLookup.Alignment.AMBIGUOUS->R.string.flexfuel_alignment_ambiguous
    }
    Text(stringResource(R.string.flexfuel_alignment_title),fontSize=11.sp,fontWeight=FontWeight.SemiBold)
    Text(stringResource(R.string.flexfuel_alignment_values,stringResource(label(report.family)),
        stringResource(label(report.os)),stringResource(label(report.calibrationIds)),
        stringResource(label(report.cvns))),fontSize=11.sp)
    Text(stringResource(R.string.flexfuel_alignment_limit),fontSize=11.sp,color=TextMuted)
}
