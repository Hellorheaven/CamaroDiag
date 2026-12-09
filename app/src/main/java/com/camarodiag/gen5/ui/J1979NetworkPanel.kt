package com.camarodiag.gen5.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.sp
import com.camarodiag.gen5.R
import com.camarodiag.gen5.data.obd.J1979NetworkPlan
import com.camarodiag.gen5.domain.model.VehicleProfile
import java.util.Locale

@Composable
internal fun J1979NetworkPanel(protocol:Int?,state:FunctionalTestState,vehicle:VehicleProfile,
    epoch:Long,run:(J1979NetworkPlan,Long,VehicleProfile)->Unit,
    physicalScan:(com.camarodiag.gen5.data.obd.J1979LiveTarget,Long,Long,VehicleProfile)->Unit) {
    var expanded by remember { mutableStateOf(false) }
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    var portableReview by remember(vehicle,epoch) {
        mutableStateOf<J1979Mode09PortableReview.Review?>(null)
    }
    var portableDataReview by remember(vehicle,epoch) {
        mutableStateOf<J1979Mode09PhysicalDataPortableReview.Review?>(null)
    }
    var portableMode06Review by remember(vehicle,epoch) {
        mutableStateOf<J1979Mode06PortableReview.Review?>(null)
    }
    var portablePidReview by remember(vehicle,epoch) {
        mutableStateOf<J1979PidPortableEvidence.Review?>(null)
    }
    var portableMode09Campaign by remember(vehicle,epoch) {
        mutableStateOf<J1979Mode09CampaignPortableReview.Review?>(null)
    }
    var importedMode09Campaign by remember(vehicle,epoch) { mutableStateOf<ByteArray?>(null) }
    var campaignExtractType by remember(vehicle,epoch) { mutableStateOf("") }
    var importingEvidence by remember(vehicle,epoch) { mutableStateOf(false) }
    var importedCampaign by remember(vehicle,epoch) { mutableStateOf<ByteArray?>(null) }
    var campaignExtractMid by remember(vehicle,epoch) { mutableStateOf("") }
    var extractingCampaign by remember(vehicle,epoch) { mutableStateOf(false) }
    var reviewRejected by remember(vehicle,epoch) { mutableStateOf(false) }
    var reviewSaved by remember(vehicle,epoch) { mutableStateOf(false) }
    var pendingCanReport by remember(vehicle,epoch) { mutableStateOf<String?>(null) }
    var pendingReviewReport by remember(vehicle,epoch) { mutableStateOf<String?>(null) }
    var canReportSaved by remember(vehicle,epoch) { mutableStateOf(false) }
    var canReportFailed by remember(vehicle,epoch) { mutableStateOf(false) }
    val saveCanReport = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { destination ->
        // Consume the exact document selected at launch. A later ECU report
        // must not be substituted for an already opened system file picker.
        val snapshot = pendingCanReport
        pendingCanReport = null
        if (destination != null && snapshot != null) {
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        resolver.openOutputStream(destination, "w")?.use { stream ->
                            stream.write(snapshot.toByteArray(Charsets.UTF_8))
                            stream.flush()
                        } ?: throw IOException("No Mode 09 output stream")
                    }
                    canReportSaved = true
                    canReportFailed = false
                } catch (_: IOException) {
                    canReportSaved = false
                    canReportFailed = true
                } catch (_: SecurityException) {
                    canReportSaved = false
                    canReportFailed = true
                }
            }
        }
    }
    val writeReview = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { destination ->
        val snapshot = pendingReviewReport
        pendingReviewReport = null
        if (destination != null && snapshot != null) {
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        resolver.openOutputStream(destination, "w")?.use { stream ->
                            stream.write(snapshot.toByteArray(Charsets.UTF_8))
                            stream.flush()
                        } ?: throw IOException("No review output stream")
                    }
                    reviewSaved = true
                    reviewRejected = false
                } catch (_: IOException) {
                    reviewSaved = false
                    reviewRejected = true
                } catch (_: SecurityException) {
                    reviewSaved = false
                    reviewRejected = true
                }
            }
        }
    }
    val chooseEvidence = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { source ->
        if (source != null) {
            importedCampaign=null
            importedMode09Campaign=null
            campaignExtractType=""
            campaignExtractMid=""
            importingEvidence=true
            scope.launch {
                try {
                    val bytes = withContext(Dispatchers.IO) {
                        resolver.openInputStream(source)?.use { input ->
                            J1979Mode09BoundedInput.read(input,J1979Mode06PortableReview.MAX_CAMPAIGN_BYTES)
                        } ?: throw IOException("No evidence input stream")
                    }
                    val supportReview = withContext(Dispatchers.Default) {
                        runCatching { J1979Mode09PortableReview.review(bytes) }.getOrNull()
                    }
                    val dataReview = if (supportReview == null) withContext(Dispatchers.Default) {
                        runCatching { J1979Mode09PhysicalDataPortableReview.review(bytes) }.getOrNull()
                    } else null
                    val campaignReview = if (supportReview == null && dataReview == null)
                        withContext(Dispatchers.Default) {
                            runCatching { J1979Mode09CampaignPortableReview.review(bytes) }.getOrNull()
                        } else null
                    val pidReview=if(supportReview==null&&dataReview==null&&campaignReview==null)
                        withContext(Dispatchers.Default) {
                            runCatching { J1979PidPortableEvidence.review(bytes) }.getOrNull()
                        } else null
                    val mode06Review = if (supportReview == null && dataReview == null &&
                        campaignReview==null && pidReview==null)
                        withContext(Dispatchers.Default) { J1979Mode06PortableReview.review(bytes) }
                        else null
                    portableMode09Campaign=campaignReview
                    importedMode09Campaign=bytes.takeIf { campaignReview!=null }
                    campaignExtractType=campaignReview?.observedInfoTypes?.firstOrNull()
                        ?.let { "%02X".format(Locale.ROOT,it) }.orEmpty()
                    portablePidReview=pidReview
                    portableReview = supportReview
                    portableDataReview = dataReview
                    portableMode06Review = mode06Review
                    importedCampaign=bytes.takeIf{mode06Review?.campaignOnly==true}
                    campaignExtractMid=mode06Review?.supportedMids?.firstOrNull{it%32!=0}
                        ?.let{"%02X".format(Locale.ROOT,it)}.orEmpty()
                    reviewRejected = false
                    reviewSaved = false
                } catch (_: IllegalArgumentException) {
                    portableReview = null
                    portableDataReview = null
                    portableMode06Review = null
                    portablePidReview = null
                    portableMode09Campaign = null
                    importedMode09Campaign = null
                    reviewRejected = true
                } catch (_: IOException) {
                    portableReview = null
                    portableDataReview = null
                    portableMode06Review = null
                    portablePidReview = null
                    portableMode09Campaign = null
                    importedMode09Campaign = null
                    reviewRejected = true
                } catch (_: SecurityException) {
                    portableReview = null
                    portableDataReview = null
                    portableMode06Review = null
                    portablePidReview = null
                    portableMode09Campaign = null
                    importedMode09Campaign = null
                    reviewRejected = true
                } finally { importingEvidence=false }
            }
        }
    }
    var selectedMode06Mid by remember(protocol,vehicle,epoch) {
        mutableStateOf("")
    }
    var chosen by remember(protocol,vehicle,epoch) { mutableStateOf(setOf<Int>()) }
    var budget by remember { mutableStateOf("180") }
    var confirmed by remember(protocol,vehicle,epoch) { mutableStateOf(false) }
    val previous=state.networkReport?.takeIf { it.plan.protocol==protocol&&it.plan.vin==vehicle.vin }
    val eligible=previous?.discovery?.eligibleResponseIds.orEmpty()
    val discovery=J1979NetworkPlan(protocol?:0,vehicle.vin,budgetMs=(budget.toLongOrNull()?:0)*1000)
    val scan=discovery.copy(selectedResponseIds=chosen.sorted())
    val enabled=!state.running&&discovery.valid
    fun id(value:Int)="%X".format(Locale.ROOT,value)
    OutlinedButton(onClick={expanded=!expanded},modifier=Modifier.fillMaxWidth()){
        Text(stringResource(R.string.j1979_network_title))
    }
    if(expanded){
        Text(stringResource(R.string.j1979_network_scope),fontSize=11.sp)
        // Entirely offline import of Windows/Linux Mode 09 CAN evidence.
        // No ELM, J2534, SocketCAN or diagnostic command is invoked.
        OutlinedButton(
            onClick = { chooseEvidence.launch(arrayOf("application/json","text/plain")) },
            enabled = !state.running&&!extractingCampaign&&!importingEvidence,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(R.string.j1979_mode09_import_review))
        }
        portableReview?.let { review ->
            Text(stringResource(R.string.j1979_mode09_review_consistent,
                review.pageCount, review.supportedInfoTypes.size),fontSize=11.sp)
            Text(stringResource(R.string.j1979_mode09_review_scope),fontSize=11.sp)
            OutlinedButton(
                onClick = {
                    pendingReviewReport = review.json
                    writeReview.launch("CamaroDiag_J1979_Mode09_Replay.json")
                },
                enabled = !state.running,modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.j1979_mode09_export_review))
            }
        }
        portableDataReview?.let { review ->
            Text(stringResource(R.string.j1979_mode09_data_review_consistent,
                "%02X".format(Locale.ROOT,review.infoType),
                review.responseCanId.toString(16).uppercase(Locale.ROOT)),
                fontSize=11.sp)
            Text(stringResource(R.string.j1979_mode09_review_scope),fontSize=11.sp)
            OutlinedButton(
                onClick={
                    pendingReviewReport = review.json
                    writeReview.launch("CamaroDiag_J1979_Mode09_Data_Replay.json")
                },
                enabled=!state.running,modifier=Modifier.fillMaxWidth()
            ){
                Text(stringResource(R.string.j1979_mode09_export_review))
            }
        }
        portableMode09Campaign?.let { review ->
            Text(stringResource(R.string.j1979_mode09_campaign_consistent,
                review.pageCount,review.observedInfoTypes.size),fontSize=11.sp)
            if(review.unimplementedInfoTypes.isNotEmpty())
                Text(stringResource(R.string.j1979_mode09_campaign_unknown,
                    review.unimplementedInfoTypes.joinToString(" ") { "%02X".format(Locale.ROOT,it) }),
                    fontSize=11.sp)
            if(review.refusedInfoTypes.isNotEmpty())
                Text(stringResource(R.string.j1979_mode09_campaign_refused,
                    review.refusedInfoTypes.joinToString(" ") { "%02X".format(Locale.ROOT,it) }),
                    fontSize=11.sp)
            Text(stringResource(R.string.j1979_mode09_review_scope),fontSize=11.sp)
            val type=campaignExtractType.toIntOrNull(16)
            val valid=campaignExtractType.length==2&&type!=null&&type in review.observedInfoTypes
            OutlinedTextField(campaignExtractType,
                {campaignExtractType=it.uppercase(Locale.ROOT).take(2)},
                singleLine=true,label={Text(stringResource(R.string.j1979_mode09_campaign_type))},
                enabled=!state.running&&!extractingCampaign&&!importingEvidence,
                modifier=Modifier.fillMaxWidth())
            OutlinedButton(onClick={
                val bytes=importedMode09Campaign
                if(bytes!=null&&type!=null&&!extractingCampaign&&!importingEvidence){
                    extractingCampaign=true
                    scope.launch {
                        try {
                            val selected=withContext(Dispatchers.Default){
                                J1979Mode09CampaignPortableReview.extract(bytes,type)
                            }
                            if(importedMode09Campaign===bytes){
                                pendingCanReport=selected
                                canReportSaved=false
                                canReportFailed=false
                                saveCanReport.launch("CamaroDiag_Mode09_%02X_Extracted.json".format(Locale.ROOT,type))
                            }
                        } catch (_: IllegalArgumentException) { reviewRejected=true }
                        finally { extractingCampaign=false }
                    }
                }
            },enabled=valid&&!state.running&&!extractingCampaign&&!importingEvidence&&
                importedMode09Campaign!=null,modifier=Modifier.fillMaxWidth()){
                Text(stringResource(R.string.j1979_mode09_campaign_extract))
            }
            OutlinedButton(onClick={
                pendingReviewReport=review.json
                writeReview.launch("CamaroDiag_J1979_Mode09_Campaign_Replay.json")
            },enabled=!state.running&&!importingEvidence,modifier=Modifier.fillMaxWidth()){
                Text(stringResource(R.string.j1979_mode09_export_review))
            }
        }
        portableMode06Review?.let { review ->
            if(review.campaignOnly)
                Text(stringResource(R.string.j1979_mode06_campaign_consistent,review.monitorCount,review.recordCount),fontSize=11.sp)
            else if(review.inventoryOnly)
                Text(stringResource(R.string.j1979_mode06_inventory_consistent,
                    review.availabilityPages,review.supportedMids.size),fontSize=11.sp)
            else Text(stringResource(R.string.j1979_mode06_review_consistent,
                "%02X".format(Locale.ROOT,review.mid),review.recordCount,
                review.responseCanId.toString(16).uppercase(Locale.ROOT)),
                fontSize=11.sp)
            if(review.campaignOnly){
                val selected=campaignExtractMid.toIntOrNull(16)
                val valid=campaignExtractMid.length==2&&selected!=null&&selected%32!=0&&selected in review.supportedMids
                OutlinedTextField(campaignExtractMid,{campaignExtractMid=it.uppercase(Locale.ROOT).take(2)},
                    singleLine=true,label={Text(stringResource(R.string.j1979_mode06_selected_mid))},
                    enabled=!state.running&&!extractingCampaign,modifier=Modifier.fillMaxWidth())
                OutlinedButton(onClick={
                    val bytes=importedCampaign
                    val mid=selected
                    if(bytes!=null&&mid!=null&&!extractingCampaign){
                        extractingCampaign=true
                        scope.launch {
                            try{
                                val report=withContext(Dispatchers.Default){
                                    J1979Mode06PortableReview.extractCampaignMid(bytes,mid)
                                }
                                if(importedCampaign===bytes){
                                    pendingCanReport=report
                                    canReportSaved=false
                                    canReportFailed=false
                                    saveCanReport.launch("CamaroDiag_Mode06_%02X_Extracted.json".format(Locale.ROOT,mid))
                                }
                            }catch(_:IllegalArgumentException){reviewRejected=true}
                            finally{extractingCampaign=false}
                        }
                    }
                },enabled=valid&&!state.running&&!extractingCampaign&&importedCampaign!=null,
                    modifier=Modifier.fillMaxWidth()){
                    Text(stringResource(R.string.j1979_mode06_campaign_extract))
                }
            }
            Text(stringResource(R.string.j1979_mode09_review_scope),fontSize=11.sp)
            OutlinedButton(onClick={
                pendingReviewReport = review.json
                writeReview.launch("CamaroDiag_J1979_Mode06_Replay.json")
            },enabled=!state.running,modifier=Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.j1979_mode09_export_review))
            }
        }
        portablePidReview?.let { review ->
            Text(if(review.mode==8)stringResource(R.string.j1979_mode08_review_consistent,review.pages,review.supported.size)
                else stringResource(R.string.j1979_pid_review_consistent,review.mode,review.pages,review.supported.size),fontSize=11.sp)
            review.frame?.let { Text(stringResource(R.string.j1979_pid_review_frame,it),fontSize=11.sp) }
            Text(stringResource(R.string.j1979_mode09_review_scope),fontSize=11.sp)
            OutlinedButton(onClick={
                pendingReviewReport=review.json
                writeReview.launch("CamaroDiag_J1979_PID_Replay.json")
            },enabled=!state.running,modifier=Modifier.fillMaxWidth()){
                Text(stringResource(R.string.j1979_mode09_export_review))
            }
        }
        if(reviewRejected)
            Text(stringResource(R.string.j1979_mode09_review_rejected),fontSize=11.sp)
        if(reviewSaved)
            Text(stringResource(R.string.j1979_mode09_review_saved),fontSize=11.sp)
        if(canReportSaved)
            Text(stringResource(R.string.j1979_mode09_can_saved),fontSize=11.sp)
        if(canReportFailed)
            Text(stringResource(R.string.j1979_mode09_can_failed),fontSize=11.sp)
        OutlinedTextField(
            selectedMode06Mid,
            { selectedMode06Mid=it.uppercase(Locale.ROOT).take(2) },
            singleLine=true,
            label={Text(stringResource(R.string.j1979_mode06_selected_mid))},
            enabled=!state.running,
            modifier=Modifier.fillMaxWidth()
        )
        OutlinedTextField(budget,{budget=it.take(3);confirmed=false},singleLine=true,
            label={Text(stringResource(R.string.j1979_live_budget))},enabled=!state.running,modifier=Modifier.fillMaxWidth())
        Row(verticalAlignment=Alignment.CenterVertically){
            Checkbox(confirmed,{confirmed=it},enabled=enabled)
            Text(stringResource(R.string.j1979_network_confirm,vehicle.vin))
        }
        OutlinedButton(onClick={chosen=emptySet();run(discovery,epoch,vehicle);confirmed=false},
            enabled=enabled&&confirmed,modifier=Modifier.fillMaxWidth()){
            Text(stringResource(R.string.j1979_network_discover))
        }
        previous?.discovery?.responders?.forEach { responder->
            Row(verticalAlignment=Alignment.CenterVertically){
                Checkbox(responder.responseId in chosen,{checked->
                    chosen=if(checked)(chosen+responder.responseId).take(32).toSet()else chosen-responder.responseId
                    confirmed=false
                },enabled=enabled&&responder.responseId in eligible)
                Text("${id(responder.requestId)} → ${id(responder.responseId)} · ${responder.status}"+
                    (responder.detail?.let { " · $it" }?:""))
            }
            responder.supportedPids?.let { Text(it.joinToString(" ") { p->"%02X".format(Locale.ROOT,p) },fontSize=11.sp) }
        }
        OutlinedButton(onClick={run(scan,epoch,vehicle);confirmed=false},
            enabled=enabled&&confirmed&&scan.valid&&chosen.isNotEmpty()&&chosen.all { it in eligible },
            modifier=Modifier.fillMaxWidth()){
            Text(stringResource(R.string.j1979_network_scan))
        }
        val physicalTarget=chosen.singleOrNull()?.let {
            com.camarodiag.gen5.data.obd.J1979LiveTarget(protocol?:0,it,vehicle.vin)
        }
        val french=androidx.compose.ui.platform.LocalConfiguration.current.locales[0].language=="fr"
        OutlinedButton(onClick={
            physicalTarget?.let { physicalScan(it,discovery.budgetMs,epoch,vehicle) }
            confirmed=false
        },enabled=enabled&&confirmed&&physicalTarget?.valid==true&&chosen.all { it in eligible },
            modifier=Modifier.fillMaxWidth()){
            Text(if(french)"Scan CAN physique (un ECU, recette J1979 historique)"
                else "Physical CAN scan (one ECU, historical J1979 recipe)")
        }
        state.physicalScanEvidence?.let { raw->
            val receipt=remember(raw){runCatching { org.json.JSONObject(raw) }.getOrNull()}
            if(receipt!=null){
                Text("CAN "+receipt.optString("tx_can_id")+" → "+receipt.optString("rx_can_id")+
                    " · "+receipt.optString("stop_reason","COMPLETE"),fontSize=11.sp)
                Text(if(french)"Reçu natif : utiliser l'export des tests pour conserver les octets bruts."
                    else "Native receipt: use the test export to retain raw bytes.",fontSize=11.sp)
            }
        }
        previous?.let { r->
            Text(stringResource(if(r.completed)R.string.j1979_network_completed else R.string.j1979_network_incomplete))
            r.stopReason?.let { Text(it,fontSize=11.sp) }
            r.ecus.forEach { ecu->
                Text("${id(ecu.responseId)} · ${ecu.status} · ${ecu.observedVin.orEmpty()}")
                Text(stringResource(R.string.j1979_network_steps,ecu.steps.size),fontSize=11.sp)
                val infoTypes=ecu.mode09Availability
                val captureContext=state.context?.takeIf { context ->
                    context.selectedVin==vehicle.vin &&
                    context.connectionGeneration==epoch &&
                    state.networkPlan==r.plan
                }
                val transferable=captureContext?.adapterName?.let { adapter ->
                    J1979Mode09CanEvidenceExport.encode(r,ecu,adapter)
                }
                if(transferable!=null){
                    OutlinedButton(
                        onClick={
                            pendingCanReport=transferable.toString()+"\n"
                            canReportSaved=false
                            canReportFailed=false
                            saveCanReport.launch("CamaroDiag_Mode09_ECU_%X.json".format(
                                Locale.ROOT,ecu.responseId))
                        },
                        enabled=!state.running,
                        modifier=Modifier.fillMaxWidth()
                    ){
                        Text(stringResource(R.string.j1979_mode09_can_export,
                            id(ecu.responseId)))
                    }
                }
                if(captureContext!=null) {
                    for(mode in listOf(1,2,8)){
                        val pidEvidence=remember(r,ecu,captureContext.adapterName,mode){
                            J1979PidPortableEvidence.export(r,ecu,captureContext.adapterName,mode)
                        }
                        if(pidEvidence!=null) {
                            OutlinedButton(onClick={
                                pendingCanReport=pidEvidence.toString()+"\n"
                                canReportSaved=false
                                canReportFailed=false
                                saveCanReport.launch("CamaroDiag_PID_Mode%02X_ECU_%X.json".format(Locale.ROOT,mode,ecu.responseId))
                            },enabled=!state.running,modifier=Modifier.fillMaxWidth()){
                                Text(if(mode==8)stringResource(R.string.j1979_mode08_can_export,id(ecu.responseId))
                                    else stringResource(R.string.j1979_pid_can_export,mode,id(ecu.responseId)))
                            }
                        }
                    }
                    val inventory=J1979Mode06CanEvidenceExport.encodeInventory(r,ecu,captureContext.adapterName)
                    if(inventory!=null) {
                        OutlinedButton(onClick={
                            pendingCanReport=inventory.toString()+"\n"
                            canReportSaved=false
                            canReportFailed=false
                            saveCanReport.launch("CamaroDiag_Mode06_Inventory_ECU_%X.json".format(Locale.ROOT,ecu.responseId))
                        },enabled=!state.running,modifier=Modifier.fillMaxWidth()){
                            Text(stringResource(R.string.j1979_mode06_inventory_export,id(ecu.responseId)))
                        }
                    }
                    val campaign=remember(r,ecu,captureContext.adapterName){
                        J1979Mode06CanEvidenceExport.encodeCampaign(r,ecu,captureContext.adapterName)
                    }
                    if(campaign!=null){
                        OutlinedButton(onClick={
                            pendingCanReport=campaign.toString()+"\n"
                            canReportSaved=false
                            canReportFailed=false
                            saveCanReport.launch("CamaroDiag_Mode06_Campaign_ECU_%X.json".format(Locale.ROOT,ecu.responseId))
                        },enabled=!state.running,modifier=Modifier.fillMaxWidth()){
                            Text(stringResource(R.string.j1979_mode06_campaign_export,id(ecu.responseId)))
                        }
                    }
                    val mid=selectedMode06Mid.toIntOrNull(16)
                        ?.takeIf { it in 1..255 && it%32!=0 }
                    val mode06Evidence=mid?.let { selected ->
                        J1979Mode06CanEvidenceExport.encode(
                            r,ecu,captureContext.adapterName,selected)
                    }
                    if(mode06Evidence!=null) {
                        OutlinedButton(onClick={
                            pendingCanReport=mode06Evidence.toString()+"\n"
                            canReportSaved=false
                            canReportFailed=false
                            saveCanReport.launch(
                                "CamaroDiag_Mode06_%02X_ECU_%X.json".format(
                                    Locale.ROOT,mid,ecu.responseId))
                        },enabled=!state.running,modifier=Modifier.fillMaxWidth()){
                            Text(stringResource(R.string.j1979_mode06_can_export,
                                "%02X".format(Locale.ROOT,mid),
                                id(ecu.responseId)))
                        }
                    }
                }
                if(captureContext!=null && transferable!=null) {
                    val adapter = captureContext.adapterName
                    val campaign09=remember(r,ecu,adapter){
                        J1979Mode09DataEvidenceExport.encodeCampaign(r,ecu,adapter)
                    }
                    if(campaign09!=null){
                        OutlinedButton(onClick={
                            pendingCanReport=campaign09.toString()+"\n"
                            canReportSaved=false
                            canReportFailed=false
                            saveCanReport.launch("CamaroDiag_Mode09_Campaign_ECU_%X.json".format(Locale.ROOT,ecu.responseId))
                        },enabled=!state.running,modifier=Modifier.fillMaxWidth()){
                            Text(stringResource(R.string.j1979_mode09_campaign_export,id(ecu.responseId)))
                        }
                    }
                    ecu.mode09DataRecords.map { it.infoType }.distinct().forEach { type ->
                        val dataProof=J1979Mode09DataEvidenceExport.encode(r,ecu,adapter,type)
                        if(dataProof!=null) {
                            OutlinedButton(
                                onClick={
                                    pendingCanReport=dataProof.toString()+"\n"
                                    canReportSaved=false
                                    canReportFailed=false
                                    saveCanReport.launch(
                                        "CamaroDiag_Mode09_%02X_ECU_%X.json".format(
                                            Locale.ROOT,type,ecu.responseId))
                                },
                                enabled=!state.running,modifier=Modifier.fillMaxWidth()
                            ){
                                Text(stringResource(R.string.j1979_mode09_data_export,
                                    "%02X".format(Locale.ROOT,type),id(ecu.responseId)))
                            }
                        }
                    }
                }
                for (data in ecu.mode09DataRecords.distinctBy {
                    it.requestHex + it.responseHex
                }) {
                    Text(stringResource(R.string.j1979_mode09_data_value,
                        "%02X".format(Locale.ROOT,data.infoType),
                        data.values.joinToString(", ")),fontSize=11.sp)
                }
                if(infoTypes.status!="NOT_TESTED"){
                    Text(stringResource(R.string.j1979_mode09_status,infoTypes.status),fontSize=11.sp)
                    infoTypes.reason?.let { Text(it,fontSize=11.sp) }
                    for(page in infoTypes.pages){
                        Text(stringResource(R.string.j1979_mode09_page,
                            "%02X".format(Locale.ROOT,page.baseInfoType),
                            page.supportedInfoTypes.joinToString(" ") { id ->
                                "%02X".format(Locale.ROOT,id) }),fontSize=11.sp)
                    }
                    Text(stringResource(R.string.j1979_mode09_scope),fontSize=11.sp)
                }
                val operating=ecu.operatingContext
                val trims=operating.fuelTrims.associateBy { it.requestHex }
                val contextual=ecu.contextualMeasurements.records.associateBy { it.requestHex }
                val states=ecu.statusRecords.associateBy { it.requestHex }
                val monitorResults=ecu.scaledMonitorRecords.groupBy { it.requestHex }
                ecu.steps.forEach { step->
                    val trim=trims[step.requestHex]
                    trim?.signals?.forEach { signal ->
                        Text("${signal.name}: ${signal.number ?: "—"} ${signal.unit}",fontSize=11.sp)
                    }
                    if(step.requestHex=="0141")operating.driveCycle?.monitors?.forEach { monitor ->
                        Text("${monitor.name}: ${monitor.complete?.let { if(it) "✓" else "✗" } ?: "—"}",fontSize=11.sp)
                    }
                    val scaled=contextual[step.requestHex]
                    scaled?.signals?.forEach { signal ->
                        Text("${signal.name}: ${signal.number ?: "—"} ${signal.unit}",fontSize=11.sp)
                    }
                    step.extendedVehicleInfo?.let { J1979ExtendedVehicleInfoContent(it) }
                    if(scaled==null) step.multiSignalRecord?.signals?.forEach { signal ->
                        Text("${signal.name}: ${signal.number} ${signal.unit}",fontSize=11.sp)
                    }
                    states[step.requestHex]?.states?.forEach { state ->
                        Text("${state.name}: ${state.code}",fontSize=11.sp)
                    }
                    monitorResults[step.requestHex].orEmpty().forEach { monitor ->
                        Text(monitor.result.rawText(),fontSize=11.sp)
                    }
                    val value=if(scaled==null&&trim==null)step.application?.measurement()else null
                    val codes=step.application?.dtcCodes()
                    Text("${step.requestHex} · ${step.status}"+
                        (value?.let { " · ${it.number} ${it.unit}" }?:"")+
                        (codes?.let { " · ${it.joinToString(",")}" }?:""),fontSize=11.sp)
                }
            }
        }
    }
}
