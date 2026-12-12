package com.camarodiag.gen5.knowledge

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.camarodiag.gen5.data.obd.ObdDtcModeRead
import com.camarodiag.gen5.data.obd.ObdScanReport
import com.camarodiag.gen5.data.obd.ObdFreezeTriggerStatus
import com.camarodiag.gen5.data.obd.ObdJ1979OperatingContext
import com.camarodiag.gen5.domain.model.VehicleProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/** No merging between responders, modes, retries or headerless records. */
internal data class KnowledgeScanGroup(val mode:Int,val responder:String,val codes:Set<String>)
internal data class KnowledgeScanContext(
    val freezeFrameMatched:Boolean,
    val freezeFramePids:Set<Int>,
    val fuelTrims:List<ObdJ1979OperatingContext.TrimSignal>
)
internal object KnowledgeScanEvidence {
    private val code=Regex("[PBCU][0-3][0-9A-F]{3}")
    private val address=Regex("(?:[0-7][0-9A-F]{2}|[01][0-9A-F]{7})")
    /** Relate existing measurements to a selected attributed group only.
     * Live measurements are not freeze-frame data or proof of a fault. */
    fun context(report:ObdScanReport,group:KnowledgeScanGroup):KnowledgeScanContext {
        if(group !in groups(report.dtcModeReads,report.verifiedDtcModes-report.unavailableDtcModes))
            return KnowledgeScanContext(false,emptySet(),emptyList())
        val trigger=report.freezeFrameTriggerEvidence
        val matched=trigger!=null && trigger.status==ObdFreezeTriggerStatus.PRESENT &&
            trigger.selectedResponder==group.responder &&
            report.freezeFrameResponder==group.responder &&
            report.freezeFrameDtc?.code?.uppercase(Locale.ROOT)?.let{it in group.codes}==true
        val pids=if(matched)report.freezeFrameReads.groupBy{it.pid}.mapNotNull{(pid,reads)->
            val bytes=reads.singleOrNull()?.verifiedBytes
            if(pid in 1..255 && bytes!=null && bytes.isNotEmpty() &&
                bytes.all{it in 0..255} && report.freezeFrame[pid]==bytes)pid else null
        }.toSortedSet() else emptySet()
        val trims=report.operatingContextsByResponder[group.responder]?.fuelTrims.orEmpty()
            .filter{it.frame==null}.groupBy{it.requestHex}.values.mapNotNull{it.singleOrNull()}
            .flatMap{it.signals}.filter{it.attribution=="DEFINED"&&it.number?.isFinite()==true}
        return KnowledgeScanContext(matched,pids,trims)
    }
    fun groups(reads:List<ObdDtcModeRead>,verifiedModes:Set<Int>):List<KnowledgeScanGroup> {
        return reads.groupBy { it.mode }.toSortedMap().flatMap { (mode,attempts) ->
            if(mode !in setOf(3,7,10) || mode !in verifiedModes || attempts.size!=1) return@flatMap emptyList()
            val read=attempts.single()
            if(!read.complete) return@flatMap emptyList()
            read.recordsByResponder.toSortedMap().mapNotNull { (responder,records) ->
                val key=responder.uppercase(Locale.ROOT)
                val codes=records.map { it.code.uppercase(Locale.ROOT) }.toSet()
                if(!address.matches(key) || read.unresolvedResponders.any { it.equals(responder,true) } ||
                    codes.isEmpty() || codes.size>32 || codes.any { !code.matches(it) }) null
                else KnowledgeScanGroup(mode,key,codes)
            }.let { groups -> groups.filter { g -> groups.count { it.responder==g.responder }==1 } }
        }
    }
}

@Composable
internal fun KnowledgeScanAssistant(corpus:KnowledgeCorpus,report:ObdScanReport,vehicle:VehicleProfile,french:Boolean) {
    fun tr(fr:String,en:String)=if(french)fr else en
    // Do not associate a retained or unattributed scan with a different vehicle.
    val vin=vehicle.vin.trim().uppercase(Locale.ROOT)
    val matchingVehicle=vin.matches(Regex("[A-HJ-NPR-Z0-9]{17}")) &&
        report.vin?.trim()?.uppercase(Locale.ROOT)==vin
    val groups=remember(report,matchingVehicle) {
        if(matchingVehicle) KnowledgeScanEvidence.groups(report.dtcModeReads,report.verifiedDtcModes-report.unavailableDtcModes)
        else emptyList()
    }
    var selected by remember(report,vehicle,corpus) { mutableStateOf<KnowledgeScanGroup?>(null) }
    var result by remember(report,vehicle,corpus,selected) {
        mutableStateOf<Triple<List<KnowledgeHit>,List<KnowledgeCommunityRecord>,KnowledgeScanContext>?>(null)
    }
    LaunchedEffect(report,vehicle,corpus,selected) {
        selected?.let { g ->
            result=withContext(Dispatchers.Default) {
                val context=knowledgeContext(vehicle)
                Triple(KnowledgeIndex.diagnose(corpus,g.codes,context),
                    KnowledgeCommunity.leads(corpus,context,g.codes),KnowledgeScanEvidence.context(report,g))
            }
        }
    }
    val observed=result?.third
    Card {
        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Text(tr("Assistant documentaire Knowledge","Knowledge diagnostic assistant"),fontWeight=FontWeight.Bold)
            Text(tr("Analyse locale des codes attribués. Aucune commande ECU, aucun envoi de données.",
                "Local analysis of attributed codes. No ECU command or data upload."),fontSize=12.sp)
            if(!matchingVehicle) Text(tr("Identité du véhicule non confirmée pour ce rapport. Utilisez la recherche manuelle.",
                "Vehicle identity is not confirmed for this report. Use manual search."),fontSize=12.sp)
            else if(groups.isEmpty()) Text(tr("Aucun groupe de codes attribués et vérifiés exploitable. Ce n’est pas une preuve d’absence de défaut.",
                "No usable verified and attributed code group. This does not prove there are no faults."),fontSize=12.sp)
            for(g in groups) {
                val label="OBD %02X · %s · %s".format(Locale.ROOT,g.mode,g.responder,g.codes.sorted().joinToString())
                FilterChip(selected=selected==g,onClick={selected=if(selected==g)null else g},label={Text(label)})
            }
            if(selected!=null) {
                Text(tr("Vérifiez les conditions d’apparition, les données figées et la documentation. Les codes ne prouvent pas une panne.",
                    "Verify occurrence conditions, freeze-frame data and documentation. Codes do not prove a fault."),fontSize=12.sp)
                observed?.let { evidence ->
                    Text(tr("Contexte de mesure du calculateur sélectionné","Measurement context of selected ECU"),fontWeight=FontWeight.SemiBold)
                    Text(if(evidence.freezeFrameMatched)
                        tr("Déclencheur de données figées correspondant au groupe de codes.","Freeze-frame trigger matches the code group.")
                        else tr("Aucun déclencheur de données figées attribué à ce groupe.","No freeze-frame trigger attributed to this group."),fontSize=12.sp)
                    if(evidence.freezeFramePids.isNotEmpty())
                        Text(tr("PID figés vérifiés : ","Verified freeze-frame PIDs: ")+
                            evidence.freezeFramePids.joinToString{ "%02X".format(Locale.ROOT,it) },fontSize=12.sp)
                    if(evidence.fuelTrims.isNotEmpty()){
                        Text(tr("Corrections carburant actuelles (distinctes des données figées) :","Current fuel trims (separate from freeze-frame data):"),fontSize=12.sp)
                        for(signal in evidence.fuelTrims)Text(signal.name+" : "+
                            String.format(if(french)Locale.FRANCE else Locale.ROOT,"%.1f",signal.number)+" "+signal.unit,fontSize=12.sp)
                    }
                    Text(tr("Mesures descriptives, sans conclusion de panne ni seuil supposé.","Descriptive measurements, without inferred fault or assumed threshold."),fontSize=11.sp)
                }
                result?.let { KnowledgeResults(it.first,french); KnowledgeCommunityResults(it.second,french) } ?: LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
    }
}
