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

/** Reuse the already loaded private corpus and shared technical chat.
 * Never automatically submit fuel readings, VIN or calibration bytes. */
@Composable
internal fun FlexFuelKnowledgePanel(ui:PrivateKnowledgeUi,vehicle:VehicleProfile,
    french:Boolean,identity:KnowledgeIdentityObservation?,reportedPids:Set<Int> = emptySet(),observedOsId:Long? = null) {
    val context=remember(vehicle){knowledgeContext(vehicle)}
    val corpus=ui.corpus
    var expanded by remember(vehicle,corpus,ui.remoteActive){mutableStateOf(false)}
    val result=remember(corpus,context){corpus?.let{FlexFuelKnowledge.find(it,context)}}
    val coverage=remember(corpus,context,reportedPids){
        corpus?.let{FlexFuelKnowledge.observedPidCoverage(it,context,reportedPids)}
    }
    val families=remember(corpus,context){corpus?.let{FlexFuelKnowledge.familyCoverage(it.assets,context)}.orEmpty()}
    val osFamilies=remember(corpus,context,observedOsId){
        if(corpus!=null&&observedOsId!=null)KnowledgeIdentityLookup.osFamilies(corpus.assets,context,observedOsId)
        else emptyList()
    }
    val donors=remember(corpus,context,observedOsId){corpus?.let{FlexFuelKnowledge.donorLeads(it.assets,context,observedOsId)}}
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
    val leads=remember(corpus,context,identity){
        if(corpus!=null&&identity!=null)KnowledgeIdentityLookup.find(corpus,context,identity) else emptyList()
    }
    Card {
        Column(Modifier.fillMaxWidth().padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
            Text(stringResource(R.string.flexfuel_knowledge_title),fontWeight=FontWeight.Bold)
            Text(stringResource(R.string.flexfuel_knowledge_notice),fontSize=12.sp)
            if(corpus==null)Text(stringResource(R.string.knowledge_no_corpus))
            else {
                Text(stringResource(R.string.flexfuel_knowledge_coverage,result?.total?:0,result?.unknownCount?:0),fontSize=12.sp)
                Text(stringResource(R.string.flexfuel_knowledge_identity_count,leads.size),fontSize=12.sp)
                if(observedOsId!=null){
                    Text("OSID: "+observedOsId,fontWeight=FontWeight.SemiBold,fontSize=12.sp)
                    Text(when(osFamilies.size){
                        0->if(french)"Aucune famille documentée pour cet OSID." else "No documented family for this OSID."
                        1->if(french)"Famille candidate : "+osFamilies.single().family else "Candidate family: "+osFamilies.single().family
                        else->if(french)"Familles ambiguës : "+osFamilies.joinToString{it.family} else "Ambiguous families: "+osFamilies.joinToString{it.family}
                    },fontSize=12.sp)
                    Text(if(french)"Correspondance documentaire uniquement, matériel non confirmé."
                        else "Catalogue match only; hardware not confirmed.",fontSize=11.sp)
                }
                if(!coverage.isNullOrEmpty()){
                    HorizontalDivider()
                    Text(stringResource(R.string.flexfuel_knowledge_observed_title),fontWeight=FontWeight.SemiBold)
                    Text(stringResource(R.string.flexfuel_knowledge_observed_notice),fontSize=11.sp)
                    coverage.forEach{row->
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
                    }
                }
            }
        }
    }
    // Shared local chat, asset tools and community controls remain subject
    // to the existing owner/account boundary rather than a second service.
    KnowledgePanel(ui,vehicle,french,identity,flexFuelReview=true)
}
