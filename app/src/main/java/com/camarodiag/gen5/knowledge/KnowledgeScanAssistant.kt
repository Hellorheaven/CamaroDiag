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
import com.camarodiag.gen5.domain.model.VehicleProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/** No merging between responders, modes, retries or headerless records. */
internal data class KnowledgeScanGroup(val mode:Int,val responder:String,val codes:Set<String>)
internal object KnowledgeScanEvidence {
    private val code=Regex("[PBCU][0-3][0-9A-F]{3}")
    private val address=Regex("(?:[0-7][0-9A-F]{2}|[01][0-9A-F]{7})")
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
    var result by remember(report,vehicle,corpus,selected) { mutableStateOf<Pair<List<KnowledgeHit>,List<KnowledgeCommunityRecord>>?>(null) }
    LaunchedEffect(report,vehicle,corpus,selected) {
        selected?.let { g ->
            result=withContext(Dispatchers.Default) {
                val context=knowledgeContext(vehicle)
                KnowledgeIndex.diagnose(corpus,g.codes,context) to KnowledgeCommunity.leads(corpus,context,g.codes)
            }
        }
    }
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
                result?.let { KnowledgeResults(it.first,french); KnowledgeCommunityResults(it.second,french) } ?: LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
    }
}
