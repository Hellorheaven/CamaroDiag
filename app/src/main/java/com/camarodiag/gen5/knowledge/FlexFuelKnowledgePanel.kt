package com.camarodiag.gen5.knowledge

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.camarodiag.gen5.R
import com.camarodiag.gen5.domain.model.VehicleProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive

private data class FlexFuelDocumentaryOverview(
    val result:FlexFuelKnowledge.Result,
    val families:List<FlexFuelKnowledge.FamilyCoverage>,
    val familyAssessment:KnowledgeIdentityLookup.FamilyAssessment,
    val donors:FlexFuelKnowledge.DonorReport,
    val tableEvidence:FlexFuelTableEvidence.Report,
    val leads:List<KnowledgeIdentityLookup.Lead>
)

/** Reuse the already loaded private corpus and shared technical chat.
 * Never automatically submit fuel readings, VIN or calibration bytes. */
@Composable
internal fun FlexFuelKnowledgePanel(ui:PrivateKnowledgeUi,vehicle:VehicleProfile,
    french:Boolean,identity:KnowledgeIdentityObservation?,reportedPids:Set<Int> = emptySet(),observedOsId:Long? = null) {
    val context=remember(vehicle){knowledgeContext(vehicle)}
    val corpus=ui.corpus
    var expanded by remember(vehicle,corpus,ui.remoteActive){mutableStateOf(false)}
    // Corpus scans can traverse thousands of references. Do not execute them
    // in composition, or repeat them when the latest measured PID set changes.
    var overviewRetry by remember(corpus,context,identity,observedOsId){mutableIntStateOf(0)}
    var overview by remember(corpus,context,identity,observedOsId,overviewRetry){
        mutableStateOf<FlexFuelDocumentaryOverview?>(null)
    }
    var overviewFailed by remember(corpus,context,identity,observedOsId,overviewRetry){mutableStateOf(false)}
    LaunchedEffect(corpus,context,identity,observedOsId,overviewRetry){
        if(corpus!=null){
            try{
                overview=withContext(Dispatchers.Default){
                    val result=FlexFuelKnowledge.find(corpus,context)
                    ensureActive()
                    val families=FlexFuelKnowledge.familyCoverage(corpus.assets,context)
                    ensureActive()
                    val family=KnowledgeIdentityLookup.assessFamilies(corpus.assets,context,identity,observedOsId)
                    ensureActive()
                    val donors=FlexFuelKnowledge.donorLeads(corpus.assets,context,observedOsId)
                    ensureActive()
                    val tables=FlexFuelTableEvidence.inspect(corpus.assets,context,observedOsId)
                    ensureActive()
                    val leads=if(identity!=null)KnowledgeIdentityLookup.find(corpus,context,identity)else emptyList()
                    ensureActive()
                    FlexFuelDocumentaryOverview(result,families,family,donors,tables,leads)
                }
            }catch(e:CancellationException){throw e}
            catch(_:Exception){overviewFailed=true}
        }
    }
    var coverageRetry by remember(corpus,context,reportedPids){mutableIntStateOf(0)}
    var coverage by remember(corpus,context,reportedPids,coverageRetry){
        mutableStateOf<List<FlexFuelKnowledge.PidCoverage>?>(null)
    }
    var coverageFailed by remember(corpus,context,reportedPids,coverageRetry){mutableStateOf(false)}
    LaunchedEffect(corpus,context,reportedPids,coverageRetry){
        if(corpus!=null&&reportedPids.isNotEmpty()){
            try{coverage=withContext(Dispatchers.Default){
                FlexFuelKnowledge.observedPidCoverage(corpus,context,reportedPids)
            }}
            catch(e:CancellationException){throw e}
            catch(_:Exception){coverageFailed=true}
        }
    }
    val result=overview?.result
    val families=overview?.families.orEmpty()
    val familyAssessment=overview?.familyAssessment
    val donors=overview?.donors
    val tableEvidence=overview?.tableEvidence
    var showReviewCoverage by remember(corpus,context,ui.remoteActive){mutableStateOf(false)}
    var reviewReport by remember(corpus,context,ui.remoteActive){mutableStateOf<FlexFuelKnowledge.ReviewCoverageReport?>(null)}
    var reviewFailed by remember(corpus,context,ui.remoteActive){mutableStateOf(false)}
    LaunchedEffect(corpus,context,showReviewCoverage,ui.remoteActive){
        if(showReviewCoverage&&corpus!=null&&reviewReport==null){
            reviewFailed=false
            try{reviewReport=withContext(Dispatchers.Default){FlexFuelKnowledge.reviewCoverage(corpus.assets,context)}}
            catch(e:CancellationException){throw e}
            catch(_:Exception){reviewFailed=true}
        }
    }
    val leads=overview?.leads.orEmpty()
    Card {
        Column(Modifier.fillMaxWidth().padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
            Text(stringResource(R.string.flexfuel_knowledge_title),fontWeight=FontWeight.Bold)
            Text(stringResource(R.string.flexfuel_knowledge_notice),fontSize=12.sp)
            // The seven HPT/BIN candidate pairs are shown once in the
            // always-available FlexFuelIdentityAuditPanel. Keep this panel
            // focused on the optionally loaded corpus/AI documentary leads;
            // it must not duplicate the experimental editor inventory.
            if(corpus==null)Text(stringResource(R.string.knowledge_no_corpus))
            else if(overviewFailed){
                Text(stringResource(R.string.flexfuel_documentary_overview_failed),fontSize=12.sp)
                OutlinedButton(onClick={overviewRetry++},modifier=Modifier.fillMaxWidth()){
                    Text(if(french)"Relancer l’analyse documentaire" else "Retry documentary analysis")
                }
            }
            else if(overview==null){
                Text(stringResource(R.string.flexfuel_documentary_overview_loading),fontSize=12.sp)
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            else {
                Text(stringResource(R.string.flexfuel_knowledge_coverage,result?.total?:0,result?.unknownCount?:0),fontSize=12.sp)
                Text(stringResource(R.string.flexfuel_knowledge_identity_count,leads.size),fontSize=12.sp)
                if(observedOsId!=null)Text("OSID: "+observedOsId,fontWeight=FontWeight.SemiBold,fontSize=12.sp)
                if(observedOsId!=null||identity!=null)familyAssessment?.let{assessment->
                    Text(when(assessment.candidates.size){
                        0->if(french)"Aucune famille identifiée." else "No family identified."
                        1->if(french)"Famille candidate : "+assessment.candidates.single() else "Candidate family: "+assessment.candidates.single()
                        else->if(french)"Identification ambiguë : "+assessment.candidates.joinToString() else "Ambiguous identity: "+assessment.candidates.joinToString()
                    },fontWeight=FontWeight.SemiBold,fontSize=12.sp)
                    for(row in assessment.rows){
                        val name=if(row.reportedByEcu) if(french)"oui" else "yes" else if(french)"non" else "no"
                        Text(row.family+" · "+(if(french)"nom ECU : " else "ECU name: ")+name+
                            " · OSID: "+row.osReferences+" · CALID/CVN: "+row.inventoryReferences,fontSize=11.sp)
                    }
                    PublicOsReferenceSummary(assessment,french)
                    Text(if(french)"Indices indépendants, matériel non confirmé. Les inventaires CALID/CVN ne sont pas appariés."
                        else "Independent evidence, hardware not confirmed. CALID/CVN inventories are not paired.",fontSize=11.sp)
                }
                if(coverageFailed){
                    Text(stringResource(R.string.flexfuel_documentary_pid_coverage_failed),fontSize=11.sp)
                    OutlinedButton(onClick={coverageRetry++},modifier=Modifier.fillMaxWidth()){
                        Text(if(french)"Relancer l’analyse des PID" else "Retry PID analysis")
                    }
                }else if(coverage==null&&reportedPids.isNotEmpty()){
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                val currentCoverage=coverage
                if(!currentCoverage.isNullOrEmpty()){
                    HorizontalDivider()
                    Text(stringResource(R.string.flexfuel_knowledge_observed_title),fontWeight=FontWeight.SemiBold)
                    Text(stringResource(R.string.flexfuel_knowledge_observed_notice),fontSize=11.sp)
                    currentCoverage.forEach{row->
                        Text(stringResource(R.string.flexfuel_knowledge_observed_row,
                            "01 "+row.pid.toString(16).uppercase(java.util.Locale.ROOT).padStart(2,'0'),
                            row.scopedReferences,row.unconfirmedReferences),fontSize=11.sp)
                        if(row.total==0)Text(stringResource(R.string.flexfuel_knowledge_observed_missing),fontSize=11.sp)
                    }
                }
                if(families.isNotEmpty()){
                    HorizontalDivider()
                    Text(stringResource(R.string.flexfuel_family_coverage_title),fontWeight=FontWeight.SemiBold)
                    for(family in families){
                        Text(family.family,fontWeight=FontWeight.SemiBold,fontSize=12.sp)
                        Text(stringResource(R.string.flexfuel_family_coverage_references,family.exactEngineReferences,
                            family.unconfirmedEngineReferences,family.firmwareReferences,family.calibrationReferences),fontSize=11.sp)
                        Text(stringResource(R.string.flexfuel_family_coverage_assets,family.uniqueBinaryObjects,
                            family.reviewedLayouts,family.reviewedTablePairs),fontSize=11.sp)
                    }
                    Text(stringResource(R.string.flexfuel_family_coverage_notice),fontSize=11.sp)
                }
                tableEvidence?.let{report->
                    HorizontalDivider()
                    FlexFuelTableEvidenceSummary(report,french)
                }
                donors?.let { report ->
                    HorizontalDivider()
                    Text(stringResource(R.string.flexfuel_donor_title),fontWeight=FontWeight.SemiBold)
                    Text(stringResource(R.string.flexfuel_donor_count,report.targetReferenceCount,report.totalLeads),fontSize=11.sp)
                    if(observedOsId!=null)Text(if(french)"Recherche limitée à l’OSID lu : "+observedOsId
                        else "Search limited to the observed OSID: "+observedOsId,fontSize=11.sp)
                    else Text(if(french)"Recherche par profil véhicule, aucun OSID physique confirmé."
                        else "Vehicle-profile search; no confirmed physical OSID.",fontSize=11.sp)
                    Text(stringResource(R.string.flexfuel_donor_notice),fontSize=11.sp)
                    if(report.leads.isEmpty())Text(stringResource(R.string.flexfuel_donor_empty),fontSize=11.sp)
                    for(lead in report.leads){
                        Text(lead.variant.make+" "+lead.variant.model+" · "+lead.variant.from+"–"+lead.variant.to+
                            " · "+lead.reference.family,fontWeight=FontWeight.SemiBold,fontSize=12.sp)
                        Text(lead.reference.id+" · HW "+lead.reference.hardware+" · OS "+lead.reference.os,fontSize=11.sp)
                        Text(stringResource(if(lead.binaryIndexed)R.string.flexfuel_donor_indexed
                            else R.string.flexfuel_donor_reference_only),fontSize=11.sp)
                    }
                }
                OutlinedButton(onClick={showReviewCoverage=!showReviewCoverage},modifier=Modifier.fillMaxWidth()){
                    Text(if(showReviewCoverage){
                        if(french)"Masquer les besoins documentaires" else "Hide documentary gaps"
                    }else if(french)"Analyser les connaissances manquantes" else "Analyze missing knowledge")
                }
                if(showReviewCoverage){
                    when{
                        reviewFailed->Text(if(french)"Analyse documentaire indisponible." else "Documentary analysis unavailable.",fontSize=12.sp)
                        reviewReport==null->LinearProgressIndicator(Modifier.fillMaxWidth())
                        else->FlexFuelReviewCoverageSummary(requireNotNull(reviewReport),french)
                    }
                }
                if(!ui.remoteActive)Text(stringResource(R.string.flexfuel_knowledge_local_notice),fontSize=11.sp)
                OutlinedButton(onClick={expanded=!expanded},modifier=Modifier.fillMaxWidth()){
                    Text(stringResource(if(expanded)R.string.flexfuel_knowledge_hide else R.string.flexfuel_knowledge_show))
                }
                if(expanded){
                    result?.hits?.forEach { hit ->
                        HorizontalDivider()
                        Text(hit.entry.topic,fontWeight=FontWeight.SemiBold)
                        Text(stringResource(if(hit.applicability==KnowledgeApplicability.MATCH)
                            R.string.flexfuel_knowledge_scope_match else R.string.flexfuel_knowledge_scope_unknown),fontSize=11.sp)
                        Text(hit.entry.summary.localized(french),fontSize=12.sp)
                        Text(hit.entry.limitations.localized(french),fontSize=11.sp)
                        hit.entry.references.take(8).forEach{ref->
                            Text(ref.source.title+" · "+ref.locator,fontSize=11.sp)
                            Text(ref.source.url,fontSize=10.sp)
                        }
                    }
                    leads.take(6).forEach{lead->
                        Text(lead.reference.family+" · "+lead.reference.module,fontWeight=FontWeight.SemiBold)
                        Text(stringResource(R.string.flexfuel_knowledge_identity_overlap,lead.matchingCalIds,lead.matchingCvns),fontSize=11.sp)
                        if(lead.reportedFamilyConflict)Text(if(french)"Contradiction avec le nom ECU."
                            else "Conflict with reported ECU name.",fontSize=11.sp)
                    }
                }
            }
        }
    }
    // Shared local chat, asset tools and community controls remain subject
    // to the existing owner/account boundary rather than a second service.
    KnowledgePanel(ui,vehicle,french,identity,flexFuelReview=true,observedOsId=observedOsId)
}

/** Shared documentary view for the FlexFuel screen and technical chat. */
@Composable
internal fun FlexFuelTableEvidenceSummary(report:FlexFuelTableEvidence.Report,french:Boolean){
    Text(if(french)"Définitions FlexFuel documentées" else "Documented FlexFuel definitions",
        fontWeight=FontWeight.SemiBold)
    if(report.rows.isEmpty())Text(if(french)"Aucune définition de table qualifiée dans ce périmètre."
        else "No qualified table definition in this scope.",fontSize=11.sp)
    for(row in report.rows){
        val label=when(row.category){
            FlexFuelTableEvidence.Category.ACTIVATION_SCALAR->if(french)"Paramètre d’activation candidat" else "Candidate activation parameter"
            FlexFuelTableEvidence.Category.SENSOR_PARAMETER->if(french)"Paramètre du capteur éthanol" else "Ethanol sensor parameter"
            FlexFuelTableEvidence.Category.ETHANOL_TABLE->if(french)"Table éthanol" else "Ethanol table"
            FlexFuelTableEvidence.Category.GASOLINE_TABLE->if(french)"Table essence" else "Gasoline table"
            FlexFuelTableEvidence.Category.AMBIGUOUS_FUEL_TABLE->if(french)"Table carburant ambiguë" else "Ambiguous fuel table"
        }
        Text(row.family+" · HW "+row.hardware+" · OS "+row.osId+" · "+label+" : "+row.definitionCount+" / "+row.pairCount+
            (if(french)" paires" else " pairs"),fontSize=11.sp)
    }
    if(report.definitions.isNotEmpty()){
        var expanded by remember(report){mutableStateOf(false)}
        OutlinedButton(onClick={expanded=!expanded},modifier=Modifier.fillMaxWidth()){
            Text(stringResource(if(expanded)R.string.flexfuel_definition_details_hide
                else R.string.flexfuel_definition_details_show,report.definitions.size,report.definitionTotal))
        }
        if(expanded)report.definitions.forEach{definition->
            HorizontalDivider()
            Text(definition.name.localized(french),fontWeight=FontWeight.SemiBold,fontSize=12.sp)
            Text(stringResource(R.string.flexfuel_definition_details_scope,definition.family,
                definition.hardware,definition.osId,definition.rows,definition.columns),fontSize=11.sp)
            Text(stringResource(R.string.flexfuel_definition_details_sources,
                definition.sourceIds.joinToString()),fontSize=11.sp)
            Text(definition.tableId,fontSize=10.sp)
        }
    }
    Text(if(french)"Classement par libellé documentaire. Ni l’activation réelle ni la préservation des tables essence ne sont prouvées."
        else "Documentary label classification. Neither actual activation nor unchanged gasoline tables is proven.",fontSize=11.sp)
    Text(if(report.observedOsId==null){
        if(french)"Périmètre du véhicule sélectionné ; OSID physique non disponible ici." else "Selected vehicle scope; no physical OSID available here."
    }else "OSID: "+report.observedOsId,fontSize=11.sp)
}

/** Public OS references do not establish applicability to the selected car. */
@Composable
internal fun PublicOsReferenceSummary(assessment:KnowledgeIdentityLookup.FamilyAssessment,french:Boolean){
    if(assessment.publicOsReferences.isNotEmpty()){
        Text(if(french)"Références OS publiques (hors périmètre véhicule confirmé)"
            else "Public OS references (vehicle applicability unconfirmed)",fontWeight=FontWeight.SemiBold,fontSize=11.sp)
        for(reference in assessment.publicOsReferences){
            Text(reference.family+" · EFILive "+reference.release+" · "+reference.url,fontSize=10.sp)
        }
    }
}
