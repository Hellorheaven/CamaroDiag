package com.camarodiag.gen5.knowledge

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The ordered checks are source text, never generated actions. Manual
 * annotations do not establish ECU evidence or a confirmed repair. */
internal object KnowledgeGuidedChecks {
    enum class Status { NOT_CHECKED, REPORTED_NORMAL, REPORTED_ABNORMAL, NOT_APPLICABLE }
    data class Step(val recordId:String,val ordinal:Int,val text:String,
        val references:List<KnowledgeReference>,val scope:KnowledgeApplicability)
    fun steps(hits:List<KnowledgeHit>,french:Boolean):List<Step> =
        hits.filter{it.applicability in setOf(KnowledgeApplicability.MATCH,KnowledgeApplicability.UNKNOWN)&&
            it.entry.references.isNotEmpty()}
            .distinctBy{it.entry.id}.flatMap{hit->
                hit.entry.documentedChecks?.localized(french).orEmpty().mapIndexed{index,text->
                    Step(hit.entry.id,index,text,hit.entry.references,hit.applicability)
                }
            }.take(128)

    /** Annotations survive documentary follow-ups only for identical steps
     * and an unchanged question code set. They are never diagnostic evidence. */
    fun reconcile(previous:Map<Step,Status>,previousCodes:Set<String>,nextCodes:Set<String>,
        nextSteps:List<Step>):Map<Step,Status> =
        if(previousCodes!=nextCodes||nextCodes.isEmpty())emptyMap()
        else previous.filterKeys{it in nextSteps}

    fun counts(steps:List<Step>,annotations:Map<Step,Status>):Map<Status,Int> =
        steps.groupingBy{annotations[it]?:Status.NOT_CHECKED}.eachCount()

    fun nextUnchecked(steps:List<Step>,annotations:Map<Step,Status>,after:Int=-1):Int? {
        if(steps.isEmpty())return null
        require(after in -1..steps.lastIndex)
        return ((after+1..steps.lastIndex).asSequence()+(0..after).asSequence())
            .firstOrNull{(annotations[steps[it]]?:Status.NOT_CHECKED)==Status.NOT_CHECKED}
    }
}

@Composable
internal fun KnowledgeGuidedChecksPanel(hits:List<KnowledgeHit>,french:Boolean,
    statuses:Map<KnowledgeGuidedChecks.Step,KnowledgeGuidedChecks.Status>,
    onStatusChange:(KnowledgeGuidedChecks.Step,KnowledgeGuidedChecks.Status)->Unit,
    editable:Boolean=true,initiallyExpanded:Boolean=true){
    fun tr(fr:String,en:String)=if(french)fr else en
    val steps=remember(hits,french){KnowledgeGuidedChecks.steps(hits,french)}
    if(steps.isEmpty())return
    var expanded by remember(steps,initiallyExpanded){mutableStateOf(initiallyExpanded)}
    val completed=steps.count{(statuses[it]?:KnowledgeGuidedChecks.Status.NOT_CHECKED)!=KnowledgeGuidedChecks.Status.NOT_CHECKED}
    OutlinedButton(onClick={expanded=!expanded},modifier=Modifier.fillMaxWidth()){
        Text((if(expanded)tr("Masquer les contrôles documentés","Hide documented checks")
            else tr("Ouvrir les contrôles guidés","Open guided checks"))+" · "+completed+"/"+steps.size)
    }
    if(!expanded)return
    var index by remember(steps){mutableIntStateOf(KnowledgeGuidedChecks.nextUnchecked(steps,statuses)?:0)}
    val step=steps[index]
    val status=statuses[step]?:KnowledgeGuidedChecks.Status.NOT_CHECKED
    HorizontalDivider()
    Text(tr("Contrôles documentés — suivi local","Documented checks — local tracking"),fontWeight=FontWeight.Bold)
    Text(tr("Les résultats sont déclarés manuellement. Vérifiez le périmètre et les précautions de la source avant toute intervention. Aucune commande, mesure ou validation de réparation automatique.",
        "Outcomes are entered manually. Verify the source scope and precautions before work. No automatic command, measurement or repair validation."),fontSize=12.sp)
    Text(tr("Contrôle ","Check ")+(index+1)+"/"+steps.size+" · "+
        tr("renseignés : ","annotated: ")+completed,fontSize=12.sp)
    LinearProgressIndicator(progress={completed.toFloat()/steps.size},modifier=Modifier.fillMaxWidth())
    Text(step.text)
    Text(step.recordId,fontSize=11.sp)
    step.references.forEach{ref->Text(ref.source.title+" — "+ref.locator,fontSize=11.sp)}
    if(step.scope!=KnowledgeApplicability.MATCH)
        Text(tr("Applicabilité à confirmer pour ce véhicule.","Applicability to this vehicle must be confirmed."),fontSize=12.sp)
    for(option in KnowledgeGuidedChecks.Status.entries){
        val label=when(option){
            KnowledgeGuidedChecks.Status.NOT_CHECKED->tr("Non contrôlé","Not checked")
            KnowledgeGuidedChecks.Status.REPORTED_NORMAL->tr("Conforme déclaré","Reported normal")
            KnowledgeGuidedChecks.Status.REPORTED_ABNORMAL->tr("Anomalie déclarée","Reported abnormal")
            KnowledgeGuidedChecks.Status.NOT_APPLICABLE->tr("Non applicable déclaré","Reported not applicable")
        }
        Row(horizontalArrangement=Arrangement.spacedBy(4.dp),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
            RadioButton(selected=status==option,onClick={onStatusChange(step,option)},enabled=editable)
            Text(label,fontSize=12.sp)
        }
    }
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
        OutlinedButton(onClick={index--},enabled=index>0){Text(tr("Précédent","Previous"))}
        OutlinedButton(onClick={index++},enabled=index<steps.lastIndex){Text(tr("Suivant","Next"))}
    }
    val next=KnowledgeGuidedChecks.nextUnchecked(steps,statuses,index)
    if(next!=null)TextButton(onClick={index=next}){
        Text(tr("Prochain contrôle non renseigné","Next unannotated check"))
    }else Text(tr("Tous les contrôles ont une annotation. Aucune réparation n’est certifiée.",
        "All checks have annotations. No repair is certified."),fontSize=12.sp)
    val counts=KnowledgeGuidedChecks.counts(steps,statuses)
    Text(tr("Conformes déclarés : ","Reported normal: ")+(counts[KnowledgeGuidedChecks.Status.REPORTED_NORMAL]?:0)+
        " · "+tr("Anomalies déclarées : ","Reported abnormal: ")+(counts[KnowledgeGuidedChecks.Status.REPORTED_ABNORMAL]?:0)+
        " · "+tr("Non applicables : ","Not applicable: ")+(counts[KnowledgeGuidedChecks.Status.NOT_APPLICABLE]?:0),fontSize=12.sp)
    Text(tr("Annotations temporaires, conservées pendant les échanges sur ces mêmes défauts. Non enregistrées ni partagées.",
        "Temporary annotations retained during follow-ups on the same faults. Not saved or shared."),fontSize=11.sp)
}
