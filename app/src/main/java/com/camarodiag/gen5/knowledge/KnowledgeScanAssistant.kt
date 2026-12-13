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
import com.camarodiag.gen5.data.obd.ObdCanMonitorRecords
import com.camarodiag.gen5.data.obd.ObdFreezeTriggerStatus
import com.camarodiag.gen5.data.obd.ObdJ1979OperatingContext
import com.camarodiag.gen5.data.obd.CamaroUdsProtocol
import com.camarodiag.gen5.domain.model.VehicleProfile
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/** No merging between responders, modes, retries or headerless records. */
internal data class KnowledgeScanGroup(val mode:Int,val responder:String,val codes:Set<String>)
internal data class KnowledgeScanMeasurement(val pid:Int,val label:KnowledgeText,val value:Double,val unit:String,val encodingLimit:Boolean)
internal data class KnowledgeMonitorMeasurement(
    val mid:Int,val tid:Int,val uasid:Int,val monitor:String,val test:String,
    val value:Double,val minimum:Double,val maximum:Double,val unit:String,val numericRelation:String
)
internal data class KnowledgeMonitorContext(
    val measurements:List<KnowledgeMonitorMeasurement> = emptyList(),
    val missingAdvertisedMids:Set<Int> = emptySet(),
    val inventoryComplete:Boolean=false
)
internal data class KnowledgeScanContext(
    val freezeFrameMatched:Boolean,
    val freezeFramePids:Set<Int>,
    val fuelTrims:List<ObdJ1979OperatingContext.TrimSignal>,
    val liveMeasurements:List<KnowledgeScanMeasurement> = emptyList(),
    val frozenMeasurements:List<KnowledgeScanMeasurement> = emptyList(),
    val advertisedWithoutVerifiedMeasurement:Set<Int> = emptySet(),
    val monitors:KnowledgeMonitorContext = KnowledgeMonitorContext()
)
internal object KnowledgeScanEvidence {
    private val code=Regex("[PBCU][0-3][0-9A-F]{3}")
    private val address=Regex("(?:[0-7][0-9A-F]{2}|[01][0-9A-F]{7})")
    // Subset of the existing J1979 scalar decoder. Require exact width and
    // retain encoding extremes as observations, never as fault thresholds.
    private val contextPids=setOf(0x04,0x05,0x0B,0x0C,0x0D,0x0F,0x10,0x11,0x33,0x42,0x44,0x46,0x5C)
    private fun measurement(pid:Int,bytes:List<Int>):KnowledgeScanMeasurement? {
        val width=when(pid){0x04,0x05,0x0B,0x0D,0x0F,0x11,0x33,0x46,0x5C->1
            0x0C,0x10,0x42,0x44->2
            else->return null}
        if(bytes.size!=width||bytes.any{it !in 0..255})return null
        val a=bytes[0];val word=if(width==2)(a shl 8) or bytes[1] else a
        fun row(fr:String,en:String,value:Double,unit:String,limit:Boolean=false)=
            KnowledgeScanMeasurement(pid,KnowledgeText(fr,en),value,unit,limit)
        val extreme=a in setOf(0,255)
        return when(pid){
            0x04->row("Charge moteur calculée","Calculated engine load",a*100.0/255,"%")
            0x05->row("Température liquide de refroidissement","Coolant temperature",(a-40).toDouble(),"°C",extreme)
            0x0B->row("Pression collecteur admission","Intake manifold pressure",a.toDouble(),"kPa")
            0x0C->row("Régime moteur","Engine speed",word/4.0,"rpm")
            0x0D->row("Vitesse véhicule","Vehicle speed",a.toDouble(),"km/h")
            0x0F->row("Température air admission","Intake air temperature",(a-40).toDouble(),"°C",extreme)
            0x10->row("Débit massique air","Mass air flow",word/100.0,"g/s")
            0x11->row("Position papillon","Throttle position",a*100.0/255,"%")
            0x33->row("Pression barométrique","Barometric pressure",a.toDouble(),"kPa")
            0x42->row("Tension calculateur","Control module voltage",word/1000.0,"V")
            0x44->row("Rapport d’équivalence commandé","Commanded equivalence ratio",word/32768.0,"lambda")
            0x46->row("Température ambiante","Ambient air temperature",(a-40).toDouble(),"°C",extreme)
            0x5C->row("Température huile moteur","Engine oil temperature",(a-40).toDouble(),"°C",extreme)
            else->null
        }
    }
    fun liveMeasurements(report:ObdScanReport,source:String):List<KnowledgeScanMeasurement> =
        report.mode01Reads.groupBy{it.pid}.toSortedMap().mapNotNull{(pid,reads)->
            if(pid !in report.supportedPidsByResponder[source].orEmpty())return@mapNotNull null
            val read=reads.singleOrNull()?:return@mapNotNull null
            val row=read.observations.filter{it.responder==source}.singleOrNull()?:return@mapNotNull null
            if(!row.eligibleForDecode||row.decodedValueCount!=1||row.wireRecordCount!=1)return@mapNotNull null
            val raw=CamaroUdsProtocol.parsePidObservations(read.rawResponse,"%02X".format(Locale.ROOT,pid))
            val addressed=raw.any{it.responder!=null}
            if(report.physicalCanResponder!=null&&(report.physicalCanResponder!=source||raw.any{it.responder!=null&&it.responder!=source}))return@mapNotNull null
            val record=raw.filter{it.responder==source||it.responder==null&&!addressed&&report.physicalCanResponder==source}.singleOrNull()
                ?:return@mapNotNull null
            if(record.bytes!=row.bytes)return@mapNotNull null
            measurement(pid,row.bytes)
        }
    // Consume the scanner's attributed Mode 06 acquisition evidence, not
    // generic textual summaries or anonymous tests. Numeric relation is not
    // an OEM verdict: applicability and monitor execution conditions vary.
    fun monitors(report:ObdScanReport,source:String):KnowledgeMonitorContext {
        if(report.physicalCanResponder!=null&&report.physicalCanResponder!=source)return KnowledgeMonitorContext()
        val scan=report.canMode06?:return KnowledgeMonitorContext()
        val advertised=scan.supportedMidsByResponder[source].orEmpty().filter{it in 1..255&&it%32!=0}.toSet()
        val accepted=mutableSetOf<Int>()
        val measurements=scan.reads.groupBy{it.mid}.toSortedMap().flatMap{(mid,attempts)->
            val read=attempts.singleOrNull()?:return@flatMap emptyList()
            if(mid !in advertised||!read.queried||!read.complete||source !in read.expectedResponders||
                source in read.unexpectedResponders||source in read.unresolvedResponders)return@flatMap emptyList()
            if(read.recordsByResponder.keys.count{it.equals(source,true)}!=1||
                read.unresolvedResponders.any{it.equals(source,true)}||
                read.unexpectedResponders.any{it.equals(source,true)})return@flatMap emptyList()
            val records=read.recordsByResponder[source].orEmpty()
            if(records.isEmpty()||records.any{it.mid!=mid}||
                records.groupBy{it.tid to it.uasid}.values.any{it.size!=1})return@flatMap emptyList()
            accepted.add(mid)
            records.mapNotNull{row->
                val test=ObdCanMonitorRecords.testKey2011(row.mid,row.tid,row.uasid)?:return@mapNotNull null
                val monitor=ObdCanMonitorRecords.monitorKey2011(row.mid)?:return@mapNotNull null
                val scaled=row.scaled()?:row.additionalScaled2011()?:return@mapNotNull null
                KnowledgeMonitorMeasurement(row.mid,row.tid,row.uasid,monitor,test,
                    scaled.value,scaled.minimum,scaled.maximum,scaled.unit,scaled.numericRelation)
            }
        }
        return KnowledgeMonitorContext(measurements, (advertised-accepted).toSortedSet(),
            scan.complete && advertised.isNotEmpty() && advertised.all{it in accepted})
    }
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
        val live=liveMeasurements(report,group.responder)
        val missing=(report.supportedPidsByResponder[group.responder].orEmpty().intersect(contextPids)-
            live.map{it.pid}.toSet()).toSortedSet()
        return KnowledgeScanContext(matched,pids,trims,live,
            pids.mapNotNull{pid->report.freezeFrame[pid]?.let{measurement(pid,it)}},missing,monitors(report,group.responder))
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
internal fun KnowledgeScanAssistant(corpus:KnowledgeCorpus,report:ObdScanReport,vehicle:VehicleProfile,french:Boolean,signed:Boolean=false,accountUid:String?=null,focusedCode:String?=null,focusedResponder:String?=null) {
    fun tr(fr:String,en:String)=if(french)fr else en
    // Do not associate a retained or unattributed scan with a different vehicle.
    val vin=vehicle.vin.trim().uppercase(Locale.ROOT)
    val attributed=remember(report,vin){KnowledgeScanComparison.attributedInventory(report,vin)}
    val matchingVehicle=attributed.isNotEmpty()
    val groups=remember(attributed,focusedCode,focusedResponder){
        attributed.mapNotNull{(key,codes)->
            if(codes.isEmpty()||focusedCode!=null&&focusedCode !in codes||focusedResponder!=null&&key.responder!=focusedResponder)null
            else KnowledgeScanGroup(key.mode,key.responder,codes)
        }
    }
    // A single unambiguous group opens directly from its DTC. If several
    // responders/modes contain the same code, require an explicit choice.
    var selected by remember(report,vehicle,corpus,focusedCode,focusedResponder,accountUid) {
        mutableStateOf(if(focusedCode!=null)groups.singleOrNull() else null)
    }
    var result by remember(report,vehicle,corpus,selected) {
        mutableStateOf<Pair<KnowledgeCoverage.Result,KnowledgeScanContext>?>(null)
    }
    LaunchedEffect(report,vehicle,corpus,selected) {
        selected?.let { g ->
            result=withContext(Dispatchers.Default) {
                // Recover the existing help for every code in this verified
                // group, without carrying a different ECU's scoped help over.
                val records=report.dtcModeReads.singleOrNull{it.mode==g.mode}
                    ?.recordsByResponder?.get(g.responder).orEmpty()
                val verifiedCodes=if(g.responder=="7E8")records.filter{
                    com.camarodiag.gen5.ui.ObdDtcGuidancePolicy.hasVerifiedEcmDtc(vehicle.vin,report,it)
                }.map{it.code.uppercase(Locale.ROOT)}.toSet() else emptySet()
                // If one selected code is ambiguous, keep the documentary
                // context unconfirmed instead of promoting the whole group.
                val module=if(verifiedCodes.containsAll(g.codes))"ECM" else ""
                val combined=g.codes.sorted().fold(corpus){acc,code->
                    KnowledgeLegacyDtc.augment(acc,vehicle,if(code in verifiedCodes)"ECM" else "",code,code in verifiedCodes)
                }
                val context=knowledgeContext(vehicle,module)
                KnowledgeCoverage.evaluate(combined,context,g.codes) to KnowledgeScanEvidence.context(report,g)
            }
        }
    }
    val observed=result?.second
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
                    for((title,measurements) in listOf(
                        tr("Mesures actuelles attribuées","Attributed current measurements") to evidence.liveMeasurements,
                        tr("Mesures figées associées au défaut","Freeze-frame measurements associated with DTC") to evidence.frozenMeasurements)){
                        if(measurements.isNotEmpty()){
                            Text(title,fontWeight=FontWeight.SemiBold,fontSize=12.sp)
                            for(m in measurements)Text(m.label.localized(french)+" : "+
                                String.format(if(french)Locale.FRANCE else Locale.ROOT,"%.3f",m.value)+" "+m.unit+
                                if(m.encodingLimit)tr(" — limite d’encodage"," — encoding limit")else "",fontSize=12.sp)
                        }
                    }
                    if(evidence.fuelTrims.isNotEmpty()){
                        Text(tr("Corrections carburant actuelles (distinctes des données figées) :","Current fuel trims (separate from freeze-frame data):"),fontSize=12.sp)
                        for(signal in evidence.fuelTrims)Text(signal.name+" : "+
                            String.format(if(french)Locale.FRANCE else Locale.ROOT,"%.1f",signal.number)+" "+signal.unit,fontSize=12.sp)
                    }
                    if(evidence.advertisedWithoutVerifiedMeasurement.isNotEmpty())
                        Text(tr("PID annoncés sans mesure actuelle vérifiée : ","Advertised PIDs without verified current measurement: ")+
                            evidence.advertisedWithoutVerifiedMeasurement.joinToString{"%02X".format(Locale.ROOT,it)},fontSize=12.sp)
                    if(evidence.monitors.measurements.isNotEmpty()){
                        Text(tr("Mode 06 — résultats de moniteurs standard","Mode 06 — standard monitor results"),fontWeight=FontWeight.SemiBold)
                        for(m in evidence.monitors.measurements.take(32)){
                            Text(m.monitor+" / "+m.test+" : "+m.value+" "+m.unit+
                                " ["+m.minimum+" ; "+m.maximum+"] · "+m.numericRelation,fontSize=12.sp)
                        }
                        if(evidence.monitors.measurements.size>32)Text(tr("Affichage limité aux 32 premiers résultats.","Display limited to first 32 results."),fontSize=11.sp)
                        Text(tr("Comparaison numérique aux limites transmises, pas un verdict constructeur.","Numeric comparison to transmitted limits, not an OEM verdict."),fontSize=11.sp)
                    }
                    if(evidence.monitors.missingAdvertisedMids.isNotEmpty())
                        Text(tr("MID annoncés sans résultat vérifié : ","Advertised MIDs without verified result: ")+
                            evidence.monitors.missingAdvertisedMids.joinToString{"%02X".format(Locale.ROOT,it)},fontSize=12.sp)
                    Text(tr("Mesures descriptives, sans conclusion de panne ni seuil supposé.","Descriptive measurements, without inferred fault or assumed threshold."),fontSize=11.sp)
                }
                result?.let { analysis ->
                    KnowledgeCoverageResults(analysis.first.coverage,french)
                    KnowledgeResults(analysis.first.hits,french); KnowledgeCommunityResults(analysis.first.community,french)
                    val group=selected
                    if(signed&&accountUid!=null&&group!=null)key(report,vehicle,corpus,group,accountUid,french){
                        ScanModelReview(group,analysis.second,analysis.first.hits,accountUid,french)
                    }
                } ?: LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
    }
}

/** Model work is scoped to the current report, ECU group and account. */
@Composable
private fun ScanModelReview(group:KnowledgeScanGroup,context:KnowledgeScanContext,hits:List<KnowledgeHit>,accountUid:String,french:Boolean){
    fun tr(fr:String,en:String)=if(french)fr else en
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    val auth=remember{FirebaseAuth.getInstance()}
    var requested by remember{mutableStateOf(false)}
    var outcome by remember{mutableStateOf<AndroidKnowledgeModel.ScanReviewResult?>(null)}
    fun invalidate(){requested=false;outcome=null}
    fun guard(){
        if(!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)||auth.currentUser?.uid!=accountUid)
            throw CancellationException("Scan review context changed")
    }
    DisposableEffect(lifecycle,accountUid){
        val observer=LifecycleEventObserver{_,event->if(event==Lifecycle.Event.ON_STOP)invalidate()}
        val listener=FirebaseAuth.AuthStateListener{if(it.currentUser?.uid!=accountUid)invalidate()}
        lifecycle.addObserver(observer);auth.addAuthStateListener(listener)
        onDispose{lifecycle.removeObserver(observer);auth.removeAuthStateListener(listener)}
    }
    LaunchedEffect(requested){
        if(requested){
            try{
                guard()
                val response=AndroidKnowledgeModel.reviewScan(group,context,hits,::guard)
                guard()
                outcome=response
            }catch(e:CancellationException){throw e}
            finally{requested=false}
        }
    }
    val eligible=remember(group,context,hits){runCatching{KnowledgeScanModel.prepare(group,context,hits)!=null}.getOrDefault(false)}
    if(!eligible)return
    HorizontalDivider()
    Text(tr("Priorisation IA des vérifications (Gemini Nano local)","AI review prioritization (local Gemini Nano)"),fontWeight=FontWeight.SemiBold)
    Text(tr("Aucune donnée envoyée au cloud. Les mesures et les pistes d’origine restent visibles.",
        "No cloud upload. Original measurements and leads remain visible."),fontSize=11.sp)
    OutlinedButton(enabled=!requested,onClick={outcome=null;requested=true}){Text(tr("Prioriser les vérifications","Prioritize checks"))}
    if(requested){
        LinearProgressIndicator(Modifier.fillMaxWidth())
        TextButton(onClick={invalidate()}){Text(tr("Annuler","Cancel"))}
    }
    outcome?.let{result->
        when(result.outcome){
            AndroidKnowledgeModel.Outcome.GENERATED->{
                Text(tr("Ordre suggéré par l’IA, à vérifier :","AI-suggested order, to be verified:"),fontSize=12.sp)
                result.checks.forEachIndexed{index,check->
                    Text((index+1).toString()+". "+scanReviewCheckLabel(check,french),fontSize=12.sp)
                }
            }
            AndroidKnowledgeModel.Outcome.UNAVAILABLE->Text(tr("Gemini Nano indisponible sur cet appareil ; analyse documentaire conservée.","Gemini Nano unavailable on this device; documentary analysis retained."),fontSize=12.sp)
            else->Text(tr("Priorisation IA indisponible ; analyse documentaire conservée.","AI prioritization unavailable; documentary analysis retained."),fontSize=12.sp)
        }
    }
}

internal fun scanReviewCheckLabel(check:KnowledgeScanModel.Check,french:Boolean):String {
    fun tr(fr:String,en:String)=if(french)fr else en
    return when(check){
                    KnowledgeScanModel.Check.DOCUMENTATION->tr("Consulter les références documentaires des DTC","Consult documentary DTC references")
                    KnowledgeScanModel.Check.OPERATING_CONDITIONS->tr("Examiner les conditions des mesures actuelles","Review current measurement conditions")
                    KnowledgeScanModel.Check.SENSOR_PLAUSIBILITY->tr("Vérifier la plausibilité des valeurs aux limites d’encodage","Check plausibility of encoding-limit readings")
                    KnowledgeScanModel.Check.FREEZE_FRAME->tr("Examiner le contexte historique du défaut","Review historical fault context")
                    KnowledgeScanModel.Check.FUEL_TRIMS->tr("Examiner les corrections carburant par banc","Review fuel trims by bank")
                    KnowledgeScanModel.Check.MONITOR_RESULTS->tr("Examiner les résultats des moniteurs Mode 06","Review Mode 06 monitor results")
                    KnowledgeScanModel.Check.MISSING_MEASUREMENTS->tr("Vérifier les mesures annoncées mais manquantes","Review advertised but missing measurements")
                    KnowledgeScanModel.Check.PERSISTENT_CODES->tr("Examiner les défauts persistants","Review persistent codes")
                    KnowledgeScanModel.Check.NEW_CODES->tr("Examiner les nouveaux défauts observés","Review newly observed codes")
                    KnowledgeScanModel.Check.NON_REOBSERVED_CODES->tr("Confirmer les défauts non retrouvés lors de contrôles ultérieurs","Confirm non-reobserved codes during subsequent checks")
                    KnowledgeScanModel.Check.COMPARE_CONDITIONS->tr("Comparer les conditions de fonctionnement des deux scans","Compare operating conditions across both scans")
                }
}
