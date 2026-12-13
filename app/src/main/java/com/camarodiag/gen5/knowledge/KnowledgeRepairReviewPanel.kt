package com.camarodiag.gen5.knowledge

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import java.util.Locale

@Composable
internal fun KnowledgeRepairReviewPanel(rows:List<KnowledgeRepairReview.Row>,french:Boolean){
    if(rows.isEmpty())return
    fun tr(fr:String,en:String)=if(french)fr else en
    HorizontalDivider()
    Text(tr("Suivi après intervention","Post-intervention review"),fontWeight=FontWeight.Bold)
    Text(tr("Analyse locale des deux scans sélectionnés. Aucune réparation n’est certifiée et aucun effacement n’est effectué.",
        "Local analysis of the two selected scans. No repair is certified and no codes are cleared."),fontSize=12.sp)
    for(row in rows){
        HorizontalDivider()
        Text(row.responder+" · "+row.referenceCodes.sorted().joinToString(),fontWeight=FontWeight.SemiBold)
        Text(when(row.status){
            KnowledgeRepairReview.Status.STILL_CONFIRMED->tr("Défaut initial toujours confirmé","Original fault still confirmed")
            KnowledgeRepairReview.Status.TARGET_PENDING_OR_PERMANENT->tr("Défaut initial encore présent en attente ou permanent","Original fault still pending or permanent")
            KnowledgeRepairReview.Status.OTHER_CODES_OBSERVED->tr("Autres défauts observés : diagnostic à poursuivre","Other faults observed: further diagnosis needed")
            KnowledgeRepairReview.Status.EVIDENCE_INCOMPLETE->tr("Données incomplètes : conclusion impossible","Incomplete evidence: no conclusion")
            KnowledgeRepairReview.Status.MIL_OR_MONITORS_REQUIRE_REVIEW->tr("Voyant, compteur DTC ou moniteurs à vérifier","MIL, DTC count or monitors require review")
            KnowledgeRepairReview.Status.TARGET_NOT_REOBSERVED->tr("Défauts initiaux non retrouvés ; stabilité à confirmer","Original faults not reobserved; stability remains to be confirmed")
        },fontWeight=FontWeight.SemiBold)
        for(mode in listOf(3,7,10)){
            val codes=row.currentByMode[mode]
            val name=when(mode){
                3->tr("Confirmés","Confirmed")
                7->tr("En attente","Pending")
                else->tr("Permanents","Permanent")
            }
            Text("OBD %02X".format(Locale.ROOT,mode)+" · "+name+" : "+
                (codes?.sorted()?.joinToString()?.ifBlank{tr("Réponse vide vérifiée","Verified empty response")}
                    ?:tr("Non vérifié","Unverified")),fontSize=12.sp)
        }
        val monitors=row.monitors
        if(monitors==null)Text(tr("PID 01 : état du voyant et des moniteurs non vérifié pour ce calculateur.",
            "PID 01: MIL and readiness not verified for this ECU."),fontSize=12.sp)
        else{
            val readiness=when(monitors.readiness){
                KnowledgeRepairReview.Readiness.UNKNOWN->tr("inconnu ou incohérent","unknown or inconsistent")
                KnowledgeRepairReview.Readiness.NO_SUPPORTED_MONITORS->tr("aucun moniteur déclaré pris en charge","no supported monitors reported")
                KnowledgeRepairReview.Readiness.INCOMPLETE->tr("incomplet","incomplete")
                KnowledgeRepairReview.Readiness.COMPLETE->tr("moniteurs déclarés prêts","reported monitors ready")
            }
            Text(tr("Voyant : ","MIL: ")+(if(monitors.milOn)tr("allumé","on")else tr("éteint","off"))+
                " · "+tr("Compteur DTC : ","DTC count: ")+monitors.reportedDtcCount,fontSize=12.sp)
            Text(tr("État des moniteurs : ","Monitor readiness: ")+readiness,fontSize=12.sp)
        }
        if(row.missingModes.isNotEmpty())
            Text(tr("Modes non vérifiés : ","Unverified modes: ")+row.missingModes.sorted().joinToString{"%02X".format(Locale.ROOT,it)},fontSize=11.sp)
    }
    Text(tr("Un nouveau scan ne démontre ni les conditions de roulage, ni la cause initiale, ni une réparation durable.",
        "A new scan does not establish driving conditions, the original cause, or a lasting repair."),fontSize=11.sp)
}
