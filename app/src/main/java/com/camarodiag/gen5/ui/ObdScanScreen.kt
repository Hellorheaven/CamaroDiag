package com.camarodiag.gen5.ui

import androidx.core.content.edit
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.camarodiag.gen5.R
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.camarodiag.gen5.data.obd.ObdDtc
import com.camarodiag.gen5.data.obd.ObdScanReport
import com.camarodiag.gen5.data.obd.ObdMode08Definition
import com.camarodiag.gen5.knowledge.DtcCorpusDetails
import com.camarodiag.gen5.knowledge.KnowledgeDtcMonitor
import com.camarodiag.gen5.knowledge.KnowledgeCorpus
import com.camarodiag.gen5.knowledge.KnowledgeScanComparison
import com.camarodiag.gen5.knowledge.KnowledgeComparisonReview
import com.camarodiag.gen5.knowledge.KnowledgeRepairReviewPanel
import com.camarodiag.gen5.knowledge.KnowledgeMonitorComparisonPanel
import com.camarodiag.gen5.data.obd.ObdValue
import com.camarodiag.gen5.domain.model.CamaroDtcCatalog
import com.camarodiag.gen5.domain.model.DtcCatalogRegistry
import com.camarodiag.gen5.domain.model.GmEngineMonitorCatalog
import com.camarodiag.gen5.domain.model.VehicleProfile
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.camarodiag.gen5.ui.theme.CamaroAmber
import com.camarodiag.gen5.ui.theme.OkGreen
import com.camarodiag.gen5.ui.theme.SurfaceDark
import com.camarodiag.gen5.ui.theme.TextMuted
import com.camarodiag.gen5.ui.theme.TextPrimary
import com.camarodiag.gen5.ui.theme.WarnRed

@Composable
internal fun ObdScanScreen(
    report: ObdScanReport?,
    isScanning: Boolean,
    message: String?,
    isConnected: Boolean,
    vehicle: VehicleProfile,
    accountUid: String?,
    savedVehicleId: String?,
    onRunScan: () -> Unit,
    onExport: ((ObdScanReport) -> Unit)? = null,
    nativeUsbPanel: (@Composable () -> Unit)? = null,
    onStopNativeScan: (() -> Unit)? = null,
    onStopStandardScan: (() -> Unit)? = null,
    knowledgeAssistant: (@Composable (ObdScanReport) -> Unit)? = null,
    knowledgeModelAllowed:Boolean=false,
    knowledgeContribution:(@Composable (List<String>,String,()->Unit)->Unit)?=null,
    dtcAssistant:(@Composable (ObdDtc,Boolean)->Unit)?=null,
    pidAssistant:(@Composable (Int)->Unit)?=null,
    referenceReport:ObdScanReport?=null,
    onReferenceChange:((ObdScanReport?)->Unit)?=null,
    comparisonAllowed:Boolean=true,
    dtcDetailsAllowed:Boolean=false, dtcCorpus:KnowledgeCorpus?=null
) {
    val frenchComparison=LocalConfiguration.current.locales[0].language=="fr"
    var localReference by remember(accountUid,savedVehicleId,vehicle,comparisonAllowed) {
        mutableStateOf<ObdScanReport?>(null,referentialEqualityPolicy())
    }
    val diagnosticReference=if(!comparisonAllowed)null else
        if(onReferenceChange!=null)referenceReport else localReference
    fun retainReference(value:ObdScanReport?){
        if(!comparisonAllowed&&value!=null)return
        if(onReferenceChange!=null)onReferenceChange(value)else localReference=value
    }
    val comparisonEligible=remember(report,vehicle.vin,comparisonAllowed){
        comparisonAllowed&&report?.let{KnowledgeScanComparison.eligible(it,vehicle.vin)}==true
    }
    val diagnosticComparison=remember(diagnosticReference,report,vehicle.vin){
        val before=diagnosticReference
        if(before!=null&&report!=null)KnowledgeScanComparison.compare(before,report,vehicle.vin)else null
    }
    var contributionDraft by remember(accountUid,savedVehicleId,vehicle.vin,diagnosticReference,report){
        mutableStateOf<KnowledgeScanComparison.ContributionDraft?>(null)
    }
    if(!isScanning&&knowledgeContribution!=null)contributionDraft?.let{draft->
        androidx.compose.runtime.key(draft){
            knowledgeContribution(draft.codes,draft.observation.localized(frenchComparison)){contributionDraft=null}
        }
    }
    val unavailable = stringResource(R.string.obd_not_available)
    val nativeSnapshot=report?.nativeUsbEvidence!=null
    val nativeValues=remember(report?.nativeUsbEvidence) {
        report?.nativeUsbEvidence?.let { runCatching { NativeUsbFunctionalEvidence.scanValues(org.json.JSONObject(it)) }.getOrNull() }
    }
    // A reference lives only in this screen/account/garage scope; no disk
    // persistence or OBD connection required to compare retained readings.
    var dpfReferenceReport by remember(accountUid,savedVehicleId) { mutableStateOf<ObdScanReport?>(null,referentialEqualityPolicy()) }
    val dpfSnapshot = remember(report) { report?.let(ObdMode08Definition::comparisonSnapshot) }
    val dpfReference = remember(dpfReferenceReport) {
        dpfReferenceReport?.let(ObdMode08Definition::comparisonSnapshot)
    }
    val dpfChanges = remember(dpfReference,dpfSnapshot) {
        if (dpfReference == null || dpfSnapshot == null) emptyMap()
        else ObdMode08Definition.compareSnapshots(dpfReference,dpfSnapshot)
    }
    var showGmDpfPreflight by remember(accountUid,savedVehicleId) { mutableStateOf(false) }
    if(showGmDpfPreflight) androidx.compose.runtime.key(accountUid,savedVehicleId) {
        ObdGmDpfPreflightDialog(onClose={showGmDpfPreflight=false})
    }
    var showDpfArchive by remember(accountUid,savedVehicleId) { mutableStateOf(false) }
    if(showDpfArchive) androidx.compose.runtime.key(accountUid,savedVehicleId) {
        ObdDpfArchiveComparisonDialog(onClose={showDpfArchive=false})
    }
    var showScrHistoryReview by remember(accountUid,savedVehicleId) { mutableStateOf(false) }
    if(showScrHistoryReview) androidx.compose.runtime.key(accountUid,savedVehicleId) {
        ObdScrHistoryReviewDialog(onClose={showScrHistoryReview=false})
    }
    val sensorSelectionAvailable=isConnected||nativeSnapshot

    val context = LocalContext.current
    val preferences = remember(context) {
        context.getSharedPreferences("obd_sensor_selection", android.content.Context.MODE_PRIVATE)
    }
    val simulatedReport = report?.adapterInfo?.get("IDENTIFICATION").orEmpty()
        .contains("SIMULATED", ignoreCase = true)
    val vehicleKey = report?.vin?.trim()?.uppercase(java.util.Locale.ROOT)
        ?.takeIf { it.matches(Regex("[A-HJ-NPR-Z0-9]{17}")) && !simulatedReport }
    // Only the physically observed VIN identifies a persistent selection.
    // The selected garage vehicle may differ from the connected vehicle.
    val vehicleIdentity = vehicleKey?.takeUnless { nativeSnapshot }?.let { "vin_$it" }
    val preferenceKey = SensorSelectionScope.key(accountUid, vehicleIdentity)
    val storedPids = remember(preferenceKey, preferences) {
        preferenceKey?.let { preferences.getString(it, null)?.split(",")?.mapNotNull(String::toIntOrNull) }
    }
    val catalogPids = report?.liveData.orEmpty().map { it.pid }.distinct().sorted()
    val sensorNames = catalogPids.associateWith { localizedObdPidName(it) }
    val measuredPids = report?.liveData.orEmpty().map { it.pid }.toSet()
    // When no physical VIN is known, keep the selection in this report only.
    val transientReport = report.takeIf { preferenceKey == null }
    var choosingSensors by remember(preferenceKey, transientReport) { mutableStateOf(false) }
    var sensorQuery by remember(preferenceKey, transientReport) { mutableStateOf("") }
    var chosenPids by remember(preferenceKey, transientReport) { mutableStateOf(storedPids.orEmpty()) }
    var selectionApplied by remember(preferenceKey, transientReport) { mutableStateOf(storedPids != null) }
    LaunchedEffect(sensorSelectionAvailable, isScanning, measuredPids) {
        if (!sensorSelectionAvailable || isScanning || measuredPids.isEmpty()) choosingSensors = false
    }
    if (choosingSensors && report != null && sensorSelectionAvailable && !isScanning && measuredPids.isNotEmpty()) {
        var pendingPids by remember(preferenceKey, choosingSensors, measuredPids) {
            mutableStateOf((if (selectionApplied) chosenPids else report.liveData.map { it.pid })
                .filter { it in measuredPids }.distinct())
        }
        AlertDialog(
            onDismissRequest = { choosingSensors = false },
            title = { Text(stringResource(R.string.obd_choose_sensors)) },
            text = {
                Column {
                    OutlinedTextField(
                        value = sensorQuery,
                        onValueChange = { sensorQuery = it },
                        label = { Text(stringResource(R.string.obd_filter_sensors)) },
                        singleLine = true
                    )
                    LazyColumn(modifier = Modifier.heightIn(max = 340.dp)) {
                        items(catalogPids.filter { pid ->
                            pid.toString(16).contains(sensorQuery, ignoreCase = true) ||
                                sensorNames[pid].orEmpty().contains(sensorQuery, ignoreCase = true)
                        }, key = { it }) { pid ->
                            Row(
                                modifier = Modifier.fillMaxWidth().toggleable(
                                    value = pid in pendingPids,
                                    enabled = pid in measuredPids,
                                    role = Role.Checkbox,
                                    onValueChange = { checked ->
                                        pendingPids = if (checked) (pendingPids + pid).distinct()
                                            else pendingPids - pid
                                    }
                                ),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // One toggle target for the entire row, including
                                // the checkbox; no competing nested click handlers.
                                Checkbox(
                                    checked = pid in pendingPids,
                                    enabled = pid in measuredPids,
                                    onCheckedChange = null
                                )
                                Column {
                                    Text(sensorNames[pid] ?: stringResource(R.string.obd_pid_generic, pid))
                                    if (pid !in measuredPids) {
                                        Text(stringResource(R.string.obd_sensor_not_measured), color = TextMuted, fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    chosenPids = pendingPids.filter { it in measuredPids }.distinct()
                    selectionApplied = true
                    preferenceKey?.let { key ->
                        preferences.edit { putString(key, chosenPids.joinToString(",")) }
                    }
                    choosingSensors = false
                }) { Text(stringResource(R.string.obd_sensor_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { choosingSensors = false }) {
                    Text(stringResource(R.string.obd_sensor_cancel))
                }
            }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.obd_scan_title),
                    color = CamaroAmber, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
                // Text(
                    // stringResource(R.string.obd_scan_description),
                    // color = TextMuted, fontSize = 12.sp
                // )
                Button(
                    onClick = onRunScan,
                    enabled = isConnected && !isScanning,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isScanning) CircularProgressIndicator()
                    else Text(stringResource(R.string.obd_run_full_scan))
                }
                Button(onClick={showDpfArchive=true},enabled=!isScanning,
                    modifier=Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.obd_dpf_archive_title))
                }
                Button(onClick={showGmDpfPreflight=true},enabled=!isScanning,
                    modifier=Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.obd_gm_dpf_title))
                }
                Button(onClick={showScrHistoryReview=true},enabled=!isScanning,
                    modifier=Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.obd_scr_history_title))
                }
                if (report != null && onExport != null) {
                    Button(onClick = { onExport(report) }, enabled = !isScanning,
                        modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.obd_export_full_scan))
                    }
                }
                if (isScanning && onStopNativeScan!=null) {
                    Button(onClick=onStopNativeScan,modifier=Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.functional_native_usb_scan_stop))
                    }
                } else if (isScanning && onStopStandardScan != null) {
                    OutlinedButton(onClick = onStopStandardScan, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.can_sniffer_stop))
                    }
                }
                if (!isConnected && nativeUsbPanel==null && !nativeSnapshot) Text(
                    stringResource(R.string.obd_connect_adapter_notice),
                    color = CamaroAmber, fontSize = 12.sp
                )
                message?.takeIf(String::isNotBlank)?.let {
                    Text(it, color = CamaroAmber, fontSize = 12.sp)
                }
            }
        }

        nativeUsbPanel?.let { panel -> item { panel() } }
        if (report != null) {
            if(nativeSnapshot) item {
                Text(stringResource(R.string.functional_native_usb_scan_scope),color=CamaroAmber,fontWeight=FontWeight.Bold)
            }
            val isSimulated = report.adapterInfo["IDENTIFICATION"].orEmpty()
                .contains("SIMULATED", ignoreCase = true)
            if (isSimulated) {
                item {
                    Text(
                        stringResource(R.string.obd_offline_simulation_notice),
                        color = CamaroAmber,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
            }
            item {
                InfoCard(title = stringResource(R.string.obd_vehicle_ecu_identification)) {
                    InfoLine(stringResource(R.string.obd_vin), report.vin ?: unavailable)
                    val identityFields = report.mode09IdentityEvidence
                    val fieldLabels = listOf(0x02 to stringResource(R.string.obd_vin),
                        0x0A to stringResource(R.string.obd_ecu_name),
                        0x04 to stringResource(R.string.obd_cal_id), 0x06 to stringResource(R.string.obd_cvn))
                    if (identityFields.isEmpty()) {
                        InfoLine(stringResource(R.string.obd_cal_id), report.calibrationIds.joinToString(" | ").ifBlank { unavailable })
                        InfoLine(stringResource(R.string.obd_cvn), report.calibrationVerificationNumbers.joinToString(" | ").ifBlank { unavailable })
                        InfoLine(stringResource(R.string.obd_ecu_name), report.ecuNames.joinToString(" | ").ifBlank { unavailable })
                    } else {
                        Text(stringResource(R.string.obd_mode09_addressed_notice), color = TextMuted, fontSize = 11.sp)
                        val addresses = identityFields.values.flatMap {
                            it.recordsByResponder.keys + it.unresolvedResponders
                        }.distinct().sorted()
                        addresses.forEach { address ->
                            fieldLabels.forEach { (type, label) ->
                                identityFields[type]?.let { field ->
                                    field.recordsByResponder[address]?.let { records ->
                                        InfoLine("$address · $label", records.joinToString(" | "))
                                    }
                                    field.nonstandardEcuNamesByResponder[address]?.let { records ->
                                        InfoLine("$address · $label · RAW", records.joinToString(" | "))
                                    }
                                    if (address in field.unresolvedResponders) {
                                        Text("$label: " + stringResource(R.string.obd_mode09_addressed_partial, address),
                                            color = CamaroAmber, fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                        // A field can have a recorded attempt but no parseable responder at all.
                        // Do not let the presence of other Mode 09 fields hide that gap.
                        fieldLabels.forEach { (type, label) ->
                            identityFields[type]?.let { field ->
                                val hasFieldEvidence =
                                    field.recordsByResponder.values.any { it.isNotEmpty() } ||
                                    field.nonstandardEcuNamesByResponder.values.any { it.isNotEmpty() } ||
                                    field.unresolvedResponders.isNotEmpty() ||
                                    field.headerlessValues.isNotEmpty() ||
                                    field.nonstandardHeaderlessEcuNames.isNotEmpty()
                                if (!hasFieldEvidence) {
                                    val status = if (field.physicalAttributionIncomplete)
                                        R.string.obd_mode09_field_unattributed
                                    else R.string.obd_mode09_field_no_record
                                    Text("$label: " + stringResource(status),
                                        color = if (field.physicalAttributionIncomplete) CamaroAmber else TextMuted,
                                        fontSize = 11.sp)
                                }
                            }
                        }
                        if (identityFields.values.any { it.headerlessValues.isNotEmpty() || it.nonstandardHeaderlessEcuNames.isNotEmpty() }) {
                            Text(stringResource(R.string.obd_mode09_headerless_notice), color = TextMuted, fontSize = 11.sp)
                            fieldLabels.forEach { (type, label) ->
                                val values = identityFields[type]?.headerlessValues.orEmpty()
                                if (values.isNotEmpty()) InfoLine(label, values.joinToString(" | "))
                                val candidates=identityFields[type]?.nonstandardHeaderlessEcuNames.orEmpty()
                                if(candidates.isNotEmpty()) InfoLine("$label · RAW", candidates.joinToString(" | "))
                            }
                        }
                    }
                        // Show each Mode 09 identity exchange next to its field.
                        // rawAttempts is already in acquisition order; do not merge retries.
                        fieldLabels.forEach { (type, _) ->
                            val attempts = identityFields[type]?.rawAttempts.orEmpty()
                            if (attempts.isNotEmpty()) {
                                Text(stringResource(R.string.obd_mode09_raw, type),
                                    color = TextMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                attempts.forEachIndexed { index, raw ->
                                    val visible = raw.take(1024) + if (raw.length > 1024) " …" else ""
                                    Text("${index + 1}/${attempts.size}: $visible",
                                        color = TextMuted, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
                                }
                            }
                        }
                    if (report.liveData.any { it.pid == 0x5B }) {
                        Text(stringResource(R.string.obd_combustion_applicability_notice),
                            color = CamaroAmber, fontSize = 11.sp)
                    }
                    if (report.vehicleInfoSupportComplete != null) {
                        InfoLine(stringResource(R.string.obd_mode09_types),
                            report.vehicleInfoSupportedTypes.sorted().joinToString(" ") { "%02X".format(it) }.ifBlank { unavailable })
                        if (report.vehicleInfoSupportComplete == false)
                            Text(stringResource(R.string.obd_mode09_partial), color = CamaroAmber, fontSize = 11.sp)
                        report.vehicleInfoSupportedTypesByResponder.toSortedMap().forEach { (source, types) ->
                            InfoLine(source, types.sorted().joinToString(" ") { "%02X".format(it) }.ifBlank { "—" })
                        }
                        report.vehicleInfoReads.filter { it.infoType % 32 != 0 }.forEach { read ->
                            Text(stringResource(R.string.obd_mode09_raw, read.infoType), fontSize = 11.sp)
                            if (read.responseComplete == false) {
                                Text(stringResource(R.string.obd_mode09_partial), color = CamaroAmber, fontSize = 11.sp)
                            }
                            if (read.unresolvedResponders.isNotEmpty())
                                Text(stringResource(R.string.obd_data_unavailable) + ": " +
                                    read.unresolvedResponders.sorted().joinToString(", "),
                                    color = CamaroAmber, fontSize = 11.sp)
                            if (read.unexpectedResponders.isNotEmpty())
                                Text(stringResource(R.string.obd_pid_attribution_incomplete) + ": " +
                                    read.unexpectedResponders.sorted().joinToString(", "),
                                    color = CamaroAmber, fontSize = 11.sp)
                            Text(read.rawResponse.take(1024), fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                            if (read.recordsByResponder.isEmpty()) {
                                read.extendedRecords.forEach { J1979ExtendedVehicleInfoContent(it) }
                            } else {
                                read.recordsByResponder.toSortedMap().forEach { (source, records) ->
                                    Text(source, color = TextMuted, fontSize = 11.sp)
                                    records.forEach { bytes ->
                                        Text(bytes.joinToString(" ") { "%02X".format(it) },
                                            fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                                    }
                                    if (source !in read.unresolvedResponders)
                                        com.camarodiag.gen5.data.obd.ObdJ1979ExtendedVehicleInfo
                                            .canFromSource(read.infoType, records)?.let { J1979ExtendedVehicleInfoContent(it) }
                                }
                            }
                        }
                    }
                    InfoLine(stringResource(R.string.obd_supported_pids),
                        if (report.pidInventoryComplete == null || report.firstUnresolvedPid == 1)
                            unavailable else report.supportedPids.size.toString())
                    report.supportedPidsByResponder.toSortedMap().forEach { (address, pids) ->
                        InfoLine(stringResource(R.string.obd_pid_count_by_ecu, address), pids.size.toString())
                    }
                    if (report.pidAttributionIncomplete)
                        Text(stringResource(R.string.obd_pid_attribution_incomplete), color = CamaroAmber, fontSize = 11.sp)
                    report.firstUnresolvedPid?.let { pid ->
                        Text(stringResource(R.string.obd_pid_discovery_partial, pid), color = CamaroAmber, fontSize = 11.sp)
                    }
                    InfoLine(
                        stringResource(R.string.obd_responding_can_ids),
                        report.respondingEcuAddresses.joinToString(", ").ifBlank { stringResource(R.string.obd_none_identified) }
                    )
                    InfoLine(stringResource(R.string.obd_adapter_voltage), report.adapterInfo["VOLTAGE"] ?: "—")
                    InfoLine(stringResource(R.string.obd_protocol), report.adapterInfo["PROTOCOL"] ?: "—")
                }
            }

            item {
                val physical = report.physicalCanResponder
                Text(
                    if (physical != null) {
                        stringResource(R.string.obd_physical_can_scope, physical)
                    } else stringResource(R.string.obd_can_id_limit_explanation),
                    color = TextMuted,
                    fontSize = 11.sp
                )
            }

            item {
                InfoCard(title = stringResource(R.string.obd_readiness)) {
                    val readiness=nativeValues?.readiness
                    if(readiness!=null) NativeUsbReadinessContent(readiness)
                    else Text(report.readiness ?: stringResource(R.string.obd_data_unavailable),
                        color = TextPrimary, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                }
            }

            item {
                SectionTitle(stringResource(R.string.obd_returned_live_data))
            }
            item {
                Button(onClick = { choosingSensors = true }, enabled = measuredPids.isNotEmpty() && sensorSelectionAvailable && !isScanning, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.obd_choose_sensors))
                }
            }
            if (report.liveData.isEmpty()) {
                item { Text(stringResource(R.string.obd_no_live_data), color = TextMuted) }
            } else {
                items(report.liveData.filter { !selectionApplied || it.pid in chosenPids }, key = {
                    "${it.responder.orEmpty()}:${it.pid}:${it.name}:${it.unit}"
                }) { value ->
                    ObdValueCard(value,pidAssistant)
                }
            }

            // A successful reply from one ECU must not hide another ECU
            // that advertised the same PID but supplied no eligible record.
            fun missingResponders(read: com.camarodiag.gen5.data.obd.ObdMode01Read): Set<String> =
                report.supportedPidsByResponder.filterValues { read.pid in it }.keys -
                    read.observations.filter { it.eligibleForDecode }.mapNotNull { it.responder }.toSet()
            val unresolvedReads = report.mode01Reads.filter { read ->
                read.observations.isEmpty() || read.observations.any { it.decodedValueCount == 0 } ||
                    missingResponders(read).isNotEmpty()
            }
            if (unresolvedReads.isNotEmpty()) {
                item {
                    SectionTitle(stringResource(R.string.obd_raw_pid_title))
                    Text(stringResource(R.string.obd_raw_pid_notice), color = TextMuted, fontSize = 12.sp)
                }
                items(unresolvedReads, key = { "mode01-raw-${it.pid}" }) { read ->
                    InfoCard(title = stringResource(R.string.obd_pid_generic, read.pid)) {
                        val missing = missingResponders(read)
                        if (missing.isNotEmpty())
                            Text(stringResource(R.string.obd_data_unavailable) + ": " +
                                missing.sorted().joinToString(", "), color = CamaroAmber, fontSize = 11.sp)
                        if (read.observations.isEmpty()) {
                            Text(stringResource(R.string.obd_raw_pid_no_value), color = CamaroAmber)
                            Text(read.rawResponse.take(1024), fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                        } else read.observations.filter { it.decodedValueCount == 0 }.forEach { observation ->
                            observation.responder?.let { Text(stringResource(R.string.obd_value_source, it), color = TextMuted) }
                            Text(stringResource(if (observation.eligibleForDecode) R.string.obd_raw_pid_undecoded
                                else R.string.obd_raw_pid_unattributed), color = CamaroAmber)
                            Text(observation.bytes.joinToString(" ") { "%02X".format(it) },
                                fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                        }
                    }
                }
            }

            item {
                SectionTitle(stringResource(R.string.obd_dtc_title))
            }
            if (knowledgeAssistant != null && !isScanning) {
                item { knowledgeAssistant(report) }
                if(comparisonAllowed)item {
                    Card {
                        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                            fun tr(fr:String,en:String)=if(frenchComparison)fr else en
                            Text(tr("Comparaison de diagnostics","Diagnostic comparison"),fontWeight=FontWeight.Bold)
                            Text(tr("Conservez le scan de référence, puis effectuez un nouveau scan. Comparaison locale, non enregistrée.",
                                "Retain a reference scan, then run a new scan. Local, unsaved comparison."),fontSize=12.sp)
                            Button(enabled=comparisonEligible,onClick={retainReference(report)}){
                                Text(tr("Retenir comme référence","Retain as reference"))
                            }
                            if(diagnosticReference!=null){
                                TextButton(onClick={retainReference(null)}){Text(tr("Oublier la référence","Discard reference"))}
                                val comparison=diagnosticComparison
                                if(diagnosticReference===report)Text(tr("Référence retenue. Effectuez un autre scan.","Reference retained. Run another scan."))
                                else if(comparison==null)Text(tr("Comparaison indisponible : identité ou transport non concordant, ou données incomplètes.",
                                    "Comparison unavailable: identity or transport mismatch, or incomplete data."),fontSize=12.sp)
                                else{
                                    for(change in comparison.changes){
                                        Text("OBD %02X · %s".format(java.util.Locale.ROOT,change.key.mode,change.key.responder),fontWeight=FontWeight.SemiBold)
                                        Text(tr("Persistants : ","Persistent: ")+change.persistent.sorted().joinToString().ifEmpty{"—"},fontSize=12.sp)
                                        Text(tr("Nouvellement observés : ","Newly observed: ")+change.newlyObserved.sorted().joinToString().ifEmpty{"—"},fontSize=12.sp)
                                        Text(tr("Non retrouvés : ","No longer observed: ")+change.noLongerObserved.sorted().joinToString().ifEmpty{"—"},fontSize=12.sp)
                                    }
                                    for(k in comparison.unavailable)Text(tr("Comparaison non disponible : ","Comparison unavailable: ")+
                                        "OBD %02X · %s".format(java.util.Locale.ROOT,k.mode,k.responder),fontSize=12.sp)
                                    if(comparison.measurements.isNotEmpty()){
                                        Text(tr("Écarts des PID actuels","Current PID differences"),fontWeight=FontWeight.SemiBold)
                                        val locale=if(frenchComparison)java.util.Locale.FRANCE else java.util.Locale.ROOT
                                        for(m in comparison.measurements){
                                            Text(m.responder+" · "+m.label.localized(frenchComparison)+" : "+
                                                String.format(locale,"%.3f → %.3f %s (%+.3f)",m.reference,m.current,m.unit,m.delta),fontSize=12.sp)
                                        }
                                        Text(tr("Les mesures ne sont pas nécessairement prises dans les mêmes conditions. Une différence n’indique pas une amélioration.",
                                            "Measurements may have been taken under different conditions. A difference does not indicate improvement."),fontSize=11.sp)
                                    }
                                    KnowledgeRepairReviewPanel(comparison.repairReview,frenchComparison)
                                    KnowledgeMonitorComparisonPanel(comparison.monitorChanges,frenchComparison)
                                    if(knowledgeContribution!=null){
                                        for(draft in KnowledgeScanComparison.contributionDrafts(comparison)){
                                            TextButton(onClick={contributionDraft=draft}){
                                                Text(tr("Préparer une contribution : ","Prepare a contribution: ")+draft.codes.joinToString())
                                            }
                                        }
                                    }
                                    if(knowledgeModelAllowed&&accountUid!=null)androidx.compose.runtime.key(diagnosticReference,report,vehicle.vin,accountUid){
                                        KnowledgeComparisonReview(comparison,accountUid,frenchComparison)
                                    }
                                    Text(tr("Un code non retrouvé ne prouve pas une réparation. Les conditions de mesure et la chronologie ne sont pas établies.",
                                        "A code no longer observed does not prove a repair. Measurement conditions and chronology are not established."),fontSize=11.sp)
                                }
                            }
                        }
                    }
                }
            }
            val allCodes = report.confirmedDtcs + report.pendingDtcs + report.permanentDtcs
            val unknownDtcModes = report.unverifiedDtcModes
            if (unknownDtcModes.isNotEmpty()) {
                item {
                    Text(stringResource(R.string.obd_data_unavailable) + ": OBD " +
                        unknownDtcModes.sorted().joinToString(" / ") { mode -> "%02X".format(java.util.Locale.ROOT, mode) },
                        color = CamaroAmber, fontSize = 11.sp)
                }
            }
            report.dtcModeReads.filter { it.recordsByResponder.isNotEmpty() ||
                it.unresolvedResponders.isNotEmpty() || it.anonymousRecords != null }
                .forEach { read ->
                    item {
                        val mode = "%02X".format(java.util.Locale.ROOT, read.mode)
                        read.recordsByResponder.toSortedMap().forEach { (source, codes) ->
                            InfoLine("OBD $mode — $source", codes.joinToString(", ") { it.code }
                                .ifBlank { stringResource(R.string.obd_no_dtcs) })
                        }
                        read.anonymousRecords?.let { codes ->
                            Text("OBD $mode — " + stringResource(R.string.obd_mode06_anonymous),
                                color = TextMuted, fontSize = 11.sp)
                            Text(codes.joinToString(", ") { it.code }
                                .ifBlank { stringResource(R.string.obd_no_dtcs) },
                                color = TextPrimary, fontSize = 11.sp)
                        }
                        if (read.unresolvedResponders.isNotEmpty())
                            Text("OBD $mode — " + stringResource(R.string.obd_data_unavailable) +
                                ": " + read.unresolvedResponders.sorted().joinToString(", "),
                                color = CamaroAmber, fontSize = 11.sp)
                    }
                }
            if (allCodes.isEmpty()) {
                if (unknownDtcModes.isEmpty()) {
                    item { Text(stringResource(R.string.obd_no_dtcs), color = OkGreen) }
                }
            } else {
                val physicalGuidanceAllowed = !nativeSnapshot && !isSimulated
                items(allCodes.distinctBy { it.code to it.status }, key = { "${it.code}-${it.status}" }) { dtc ->
                    androidx.compose.runtime.key(report,vehicle,accountUid){
                        DtcResultCard(dtc, vehicle, physicalGuidanceAllowed &&
                            ObdDtcGuidancePolicy.hasVerifiedEcmDtc(vehicle.vin,report,dtc),dtcAssistant,dtcDetailsAllowed,dtcCorpus)
                    }
                }
            }

            item {
                InfoCard(title = stringResource(R.string.obd_freeze_frame)) {
                    InfoLine(
                        stringResource(R.string.obd_trigger_dtc),
                        report.freezeFrameDtc?.code ?: if(nativeSnapshot&&nativeValues?.freeze?.present==false)
                            stringResource(R.string.functional_native_usb_freeze_absent) else unavailable
                    )
                    report.freezeFrameTriggerEvidence?.let { trigger ->
                        val status=when(trigger.status){
                            com.camarodiag.gen5.data.obd.ObdFreezeTriggerStatus.PRESENT->R.string.obd_freeze_trigger_present
                            com.camarodiag.gen5.data.obd.ObdFreezeTriggerStatus.ABSENT->R.string.obd_freeze_trigger_absent
                            com.camarodiag.gen5.data.obd.ObdFreezeTriggerStatus.UNVERIFIED->R.string.obd_freeze_trigger_unknown
                            com.camarodiag.gen5.data.obd.ObdFreezeTriggerStatus.CONFLICTING->R.string.obd_freeze_trigger_conflict
                        }
                        Text(stringResource(status),fontSize=12.sp,color=TextMuted)
                        Text(trigger.rawResponse.take(1024),fontFamily=FontFamily.Monospace,fontSize=11.sp)
                    }
                    report.freezeFrameResponder?.let { InfoLine(stringResource(R.string.obd_value_source, it), it) }
                    if (report.freezeFrameSupportComplete == false)
                        Text(stringResource(R.string.obd_freeze_partial), color = CamaroAmber, fontSize = 11.sp)
                    if (report.freezeFrame.isEmpty()) {
                        Text(stringResource(if(nativeSnapshot) when(nativeValues?.freeze?.present) {
                            null->R.string.functional_native_usb_freeze_missing
                            true->R.string.functional_native_usb_freeze_values_missing
                            false->R.string.functional_native_usb_freeze_absent
                        } else when(report.freezeFrameTriggerEvidence?.status){
                            com.camarodiag.gen5.data.obd.ObdFreezeTriggerStatus.ABSENT->R.string.obd_freeze_trigger_absent
                            com.camarodiag.gen5.data.obd.ObdFreezeTriggerStatus.PRESENT->R.string.functional_native_usb_freeze_values_missing
                            else->R.string.obd_freeze_trigger_unknown
                        }), color = TextMuted, fontSize = 12.sp)
                    } else {
                        report.freezeFrame.forEach { (pid, bytes) ->
                            InfoLine("PID %02X".format(pid), bytes.joinToString(" ") { "%02X".format(it) })
                        }
                    }
                    if(report.freezeFrameSupportReads.isNotEmpty()){
                        Text(stringResource(R.string.obd_freeze_support_pages),fontSize=12.sp,fontWeight=FontWeight.Bold)
                        report.freezeFrameSupportReads.forEach { read ->
                            InfoLine("02%02X00".format(read.pid),read.verifiedBytes?.joinToString(" ") { "%02X".format(it) }
                                ?: unavailable)
                            if(read.verifiedBytes==null)Text(read.rawResponse.take(1024),
                                fontFamily=FontFamily.Monospace,fontSize=11.sp)
                        }
                    }
                    report.freezeFrameReads.filter { it.verifiedBytes == null }.forEach { read ->
                        Text(stringResource(R.string.obd_freeze_unresolved, read.pid), color = CamaroAmber, fontSize = 11.sp)
                        Text(read.rawResponse.take(1024), fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                    }
                }
            }

            report.mode05?.let { mode ->
                item {
                    InfoCard(title = stringResource(R.string.obd_mode05_results)) {
                        if (!mode.complete)
                            Text(stringResource(R.string.obd_mode05_partial), color = CamaroAmber, fontSize = 11.sp)
                        Text(stringResource(R.string.obd_mode05_raw_notice), color = TextMuted, fontSize = 11.sp)
                        fun hexList(values: Set<Int>) = values.sorted()
                            .joinToString(", ") { "%02X".format(it) }.ifBlank { "—" }
                        mode.presenceByPid.toSortedMap().forEach { (pid, masks) ->
                            Text(stringResource(R.string.obd_mode05_presence_layout, pid, hexList(masks)),
                                color = TextMuted, fontSize = 11.sp)
                        }
                        mode.sensorInventories.forEach { sensor ->
                            Text(stringResource(R.string.obd_mode05_sensor_inventory, sensor.sensorMask,
                                hexList(sensor.advertisedTids), hexList(sensor.queriedTids)), fontSize = 11.sp)
                            if (!sensor.complete)
                                Text(stringResource(R.string.obd_mode05_sensor_missing,
                                    hexList(sensor.unqueriedTids), hexList(sensor.unresolvedTids),
                                    hexList(sensor.incompleteResponseTids)), color = CamaroAmber, fontSize = 11.sp)
                            sensor.results.forEach { result ->
                                result.decoded?.let { decoded ->
                                    InfoLine("TID %02X".format(result.tid),
                                        com.camarodiag.gen5.data.obd.ObdLegacyMonitorValues.format(decoded))
                                }
                            }
                        }
                        mode.reads.forEach { read ->
                            InfoLine(read.command, read.positiveRecords.takeIf { it.isNotEmpty() }
                                ?.joinToString("\n") { record -> record.joinToString(" ") { "%02X".format(it) } }
                                ?: stringResource(R.string.obd_not_available))
                        }
                    }
                }
            }

            item {
                InfoCard(title = stringResource(R.string.obd_mode06_results)) {
                    if(nativeValues?.monitors?.isNotEmpty()==true) {
                        Text(stringResource(R.string.functional_native_usb_monitor_encoded_scope),color=TextMuted,fontSize=11.sp)
                        nativeValues.monitors.forEach { monitor -> NativeUsbMonitorContent(monitor) }
                    }
                    report.canMode06?.let { mode ->
                        Text(stringResource(R.string.obd_mode06_inventory,mode.supportedMids.size),
                            color = TextPrimary, fontSize = 11.sp)
                        if (!mode.complete)
                            Text(stringResource(R.string.obd_mode06_partial),color = CamaroAmber,fontSize = 11.sp)
                        Text(stringResource(R.string.obd_mode06_no_verdict),color = TextMuted,fontSize = 11.sp)
                        mode.supportedMidsByResponder.toSortedMap().forEach { (source,mids) ->
                            InfoLine(source,mids.sorted().joinToString(" ") { "%02X".format(it) }.ifBlank { "—" })
                        }
                        mode.reads.forEach { read ->
                            Text("MID %02X".format(read.mid),color = TextPrimary,fontSize = 11.sp)
                            if (!read.queried)
                                Text(stringResource(R.string.obd_mode06_unqueried),color = CamaroAmber,fontSize = 11.sp)
                            else if (!read.complete)
                                Text(stringResource(R.string.obd_mode06_partial),color = CamaroAmber,fontSize = 11.sp)
                            if (read.unresolvedResponders.isNotEmpty())
                                InfoLine(stringResource(R.string.obd_mode06_missing_sources),
                                    read.unresolvedResponders.sorted().joinToString(", "))
                            if (read.unexpectedResponders.isNotEmpty())
                                InfoLine(stringResource(R.string.obd_mode06_unexpected_sources),
                                    read.unexpectedResponders.sorted().joinToString(", "))
                            read.recordsByResponder.toSortedMap().forEach { (source,records) ->
                                Text(source,color = TextMuted,fontSize = 11.sp)
                                records.forEach { Mode06ScanRecord(it) }
                            }
                            if (read.anonymousRecords.isNotEmpty()) {
                                Text(stringResource(R.string.obd_mode06_anonymous),color = TextMuted,fontSize = 11.sp)
                                read.anonymousRecords.forEach { Mode06ScanRecord(it) }
                            }
                        }
                    } ?: report.legacyMode06?.let { mode ->
                        Text(stringResource(R.string.obd_mode06_anonymous),color = TextMuted,fontSize = 11.sp)
                        Text(stringResource(R.string.obd_mode06_no_verdict),color = TextMuted,fontSize = 11.sp)
                        if (!mode.complete)
                            Text(stringResource(R.string.obd_mode06_partial),color = CamaroAmber,fontSize = 11.sp)
                        InfoLine("TID",mode.supportedTids.sorted().joinToString(" ") { "%02X".format(it) }
                            .ifBlank { "—" })
                        mode.reads.forEach { read ->
                            Text("TID %02X".format(read.tid),color = TextPrimary,fontSize = 11.sp)
                            if (!read.queried)
                                Text(stringResource(R.string.obd_mode06_unqueried),color = CamaroAmber,fontSize = 11.sp)
                            else if (!read.complete)
                                Text(stringResource(R.string.obd_mode06_partial),color = CamaroAmber,fontSize = 11.sp)
                            read.decoded.forEach { record ->
                                Text(com.camarodiag.gen5.data.obd.ObdLegacyMonitorValues.format(record),
                                    color = TextPrimary,fontFamily = FontFamily.Monospace,fontSize = 11.sp)
                            }
                        }
                    } ?: Text(report.monitorTestRaw ?: stringResource(R.string.obd_not_available),
                        color = TextPrimary, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                }
            }

            report.mode08?.let { mode ->
                item {
                    InfoCard(title = stringResource(R.string.obd_mode08_inventory)) {
                        if (!mode.complete)
                            Text(stringResource(R.string.obd_mode08_partial), color = CamaroAmber, fontSize = 11.sp)
                        Text(mode.supportedTests.sorted().joinToString(", ") { tid ->
                            val key = ObdMode08Definition.documentaryKey(tid)
                            "TID %02X".format(tid) + (key?.let { " — $it" } ?: "")
                        }.ifBlank { stringResource(R.string.obd_not_available) }, color = TextPrimary)
                        mode.supportedTestsByResponder.toSortedMap().forEach { (source, tests) ->
                            Text("$source: " + tests.sorted().joinToString(", ") { "TID %02X".format(it) }
                                .ifBlank { "—" }, color = TextMuted, fontSize = 11.sp)
                        }
                        ObdMode08Definition.inventoryEvents(mode).forEach { event ->
                            val detail=when(event.status){
                                ObdMode08Definition.TidStatus.SUPPORTED_VERIFIED -> R.string.obd_mode08_status_verified
                                ObdMode08Definition.TidStatus.PROVISIONAL_UNVERIFIED,
                                ObdMode08Definition.TidStatus.SPEC_INCOMPLETE -> R.string.obd_mode08_status_provisional
                                ObdMode08Definition.TidStatus.UNSUPPORTED -> R.string.obd_mode08_status_unsupported
                                else -> R.string.obd_mode08_status_unknown
                            }
                            Text(listOfNotNull(event.responder,"TID %02X".format(event.tid),
                                stringResource(detail)).joinToString(" — "),color=TextMuted,fontSize=11.sp)
                        }
                        report.dpfAssessmentByResponder.forEach { (source, dpf) ->
                            Text("DPF — $source",color = TextPrimary,fontSize = 11.sp)
                            InfoLine("TID 02",dpf.support)
                            InfoLine("PID 51",dpf.fuelType?.let { "%02X".format(it) } ?: "—")
                            InfoLine("PID 8B",dpf.regeneration + " / " + dpf.regenerationType)
                            InfoLine("PID 0D",dpf.speedKmh?.let { "$it km/h" } ?: "—")
                            InfoLine("PID 0C",dpf.rpm?.let { "$it rpm" } ?: "—")
                            dpf.measurements.forEach { signal ->
                                InfoLine(signal.name, "%.3f %s".format(signal.number,signal.unit))
                            }
                            Text(dpf.reason,color = CamaroAmber,fontSize = 11.sp)
                        }
                        report.inducementAssessmentByResponder.forEach { (source,assessment) ->
                            HorizontalDivider()
                            Text("TID 03 — $source",color=TextPrimary,fontSize=11.sp)
                            InfoLine("TID 03",assessment.support)
                            assessment.states.forEach { state ->
                                InfoLine(state.name,state.code)
                            }
                            assessment.measurements.forEach { signal ->
                                InfoLine(signal.name,"%.3f %s".format(signal.number,signal.unit))
                            }
                            assessment.scrHistoryPduHex?.let { hex ->
                                Text(stringResource(R.string.obd_scr_history_pdu),color=TextMuted,fontSize=11.sp)
                                androidx.compose.foundation.text.selection.SelectionContainer {
                                    Text(hex,color=TextPrimary,fontSize=12.sp)
                                }
                            }
                            Text(assessment.reason,color=CamaroAmber,fontSize=11.sp)
                        }
                        if (dpfSnapshot != null || dpfReferenceReport != null) {
                            HorizontalDivider()
                            Text(stringResource(R.string.obd_dpf_compare_title),fontWeight=FontWeight.Bold,color=TextPrimary)
                            Text(stringResource(R.string.obd_dpf_compare_scope),color=TextMuted,fontSize=11.sp)
                            if (dpfReferenceReport != null) {
                                if (report === dpfReferenceReport)
                                    Text(stringResource(R.string.obd_dpf_compare_wait),color=TextMuted)
                                else if (dpfChanges.isEmpty())
                                    Text(stringResource(R.string.obd_dpf_compare_unavailable),color=CamaroAmber)
                                else dpfChanges.forEach { (source,change) ->
                                    Text("$source — " + stringResource(when(change) {
                                        "OBSERVED_INACTIVE_TO_ACTIVE" -> R.string.obd_dpf_compare_started
                                        "OBSERVED_ACTIVE_TO_INACTIVE" -> R.string.obd_dpf_compare_stopped
                                        "NO_OBSERVED_STATE_CHANGE" -> R.string.obd_dpf_compare_same
                                        "FUEL_TYPE_CHANGED" -> R.string.obd_dpf_compare_fuel_changed
                                        else -> R.string.obd_dpf_compare_insufficient
                                    }),color=TextPrimary)
                                }
                            }
                            Button(onClick={ dpfReferenceReport=report }, enabled=!isScanning && dpfSnapshot!=null &&
                                report !== dpfReferenceReport,modifier=Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.obd_dpf_compare_reference))
                            }
                            if (dpfReferenceReport!=null) TextButton(onClick={dpfReferenceReport=null},
                                modifier=Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.obd_dpf_compare_clear))
                            }
                        }
                        Text(stringResource(R.string.obd_mode08_no_execution), color = TextMuted, fontSize = 11.sp)
                    }
                }
            }

            item {
                InfoCard(title = stringResource(R.string.obd_raw_scan_log)) {
                    report.rawLog.forEach { line ->
                        Text(line, color = TextMuted, fontFamily = FontFamily.Monospace, fontSize = 9.sp)
                    }
                }
            }

            item {
                Text(
                    if (isSimulated) {
                        stringResource(R.string.obd_simulation_scope)
                    } else {
                        stringResource(R.string.obd_real_scan_scope)
                    },
                    color = TextMuted, fontSize = 11.sp
                )
            }
        }
    }
}

@Composable
private fun InfoCard(title: String, content: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = SurfaceDark)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(title, color = CamaroAmber, fontWeight = FontWeight.Bold)
            HorizontalDivider(color = TextMuted.copy(alpha = .25f))
            content()
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
        Text(label, color = TextMuted, fontSize = 11.sp, modifier = Modifier.weight(0.32f))
        Text(value, color = TextPrimary, fontSize = 11.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(0.68f))
    }
}

@Composable
private fun localizedObdPidName(value: ObdValue): String = localizedObdPidName(value.pid)

@Composable
private fun localizedObdPidName(pid: Int): String =
    obdPidLabelResource(pid)?.let{stringResource(it)}?:stringResource(R.string.obd_pid_generic,pid)

private fun obdPidLabelResource(pid:Int):Int? = when(pid){
    0x03 -> R.string.live_pid_fuel_system_status
    0x04 -> R.string.live_pid_load
    0x05 -> R.string.live_pid_ect
    0x06 -> R.string.live_pid_stft
    0x07 -> R.string.live_pid_ltft
    0x0B -> R.string.live_pid_map
    0x0C -> R.string.live_pid_rpm
    0x0D -> R.string.live_pid_speed
    0x0F -> R.string.live_pid_iat
    0x10 -> R.string.live_pid_maf
    0x11 -> R.string.live_pid_throttle
    0x1C -> R.string.obd_pid_standard
    0x1F -> R.string.obd_pid_runtime
    0x21 -> R.string.obd_pid_mil_distance
    0x30 -> R.string.obd_pid_warmups
    0x31 -> R.string.obd_pid_clear_distance
    0x42 -> R.string.live_pid_bat
    0x43 -> R.string.live_pid_abs_load
    0x44 -> R.string.live_pid_eq_ratio
    0x46 -> R.string.live_pid_ambient
    0x49 -> R.string.live_pid_app_d
    0x4A -> R.string.live_pid_app_e
    0xA6 -> R.string.obd_pid_odometer
    0x5B -> R.string.live_pid_hybrid_bat_life
    0x52 -> R.string.live_pid_ethanol
    else -> null
}

@Composable
private fun ObdValueCard(value: ObdValue,pidAssistant:(@Composable (Int)->Unit)?=null) {
    Card(colors = CardDefaults.cardColors(containerColor = SurfaceDark)) {
        Column {
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(stringResource(R.string.obd_pid_generic, value.pid), color = CamaroAmber, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                Text(localizedObdPidName(value), color = TextMuted, fontSize = 12.sp)
                value.responder?.let { Text(stringResource(R.string.obd_value_source, it),
                    color = TextMuted, fontSize = 11.sp) }
                if (value.temperatureAtEncodingLimit) {
                    Text(stringResource(R.string.obd_temperature_encoding_limit,
                        value.raw.joinToString(" ") { "%02X".format(it) }),
                        color = CamaroAmber, fontSize = 11.sp)
                }
                if (value.fuelTrimAtEncodingLimit) {
                    Text(stringResource(R.string.obd_fuel_trim_encoding_limit,
                        value.raw.joinToString(" ") { "%02X".format(it) }),
                        color = CamaroAmber, fontSize = 11.sp)
                }
            }
            Text("${value.value} ${value.unit}",
                color = if (value.temperatureAtEncodingLimit || value.fuelTrimAtEncodingLimit) CamaroAmber else TextPrimary,
                fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
        }
        // Only a known label is passed; no measured values, VIN or capture.
        obdPidLabelResource(value.pid)?.let{pidAssistant?.invoke(it)}
        }
    }
}

@Composable
private fun DtcResultCard(
    dtc: ObdDtc,
    vehicle: VehicleProfile,
    vehicleEcuIdentityConfirmed: Boolean,
    dtcAssistant:(@Composable (ObdDtc,Boolean)->Unit)?=null,
    detailsAllowed:Boolean=false, corpus:KnowledgeCorpus?=null
) {
    val isFrench = LocalConfiguration.current.locales[0].language.equals("fr", ignoreCase = true)
    val normalizedCode = dtc.code.substringBefore('-')
    val generic = DtcCatalogRegistry.genericDescription(normalizedCode)
    val specific = if (detailsAllowed && vehicleEcuIdentityConfirmed) {
        DtcCorpusDetails.explanation(corpus, vehicle, "ECM", normalizedCode)
            ?: CamaroDtcCatalog.find(normalizedCode, vehicle)
    } else null
    val monitor = if (detailsAllowed && vehicleEcuIdentityConfirmed) {
        DtcCorpusDetails.monitor(corpus, vehicle, "ECM", normalizedCode)
            ?: GmEngineMonitorCatalog.find(normalizedCode, vehicle)?.let {
                KnowledgeDtcMonitor.from(it, GmEngineMonitorCatalog.sourceLabel(vehicle) ?: "GM")
            }
    } else null
    val gmSource = monitor?.sourceLabel ?: "GM"
    var showHelp by remember(dtc.code, dtc.status, vehicle, vehicleEcuIdentityConfirmed, detailsAllowed) { mutableStateOf(false) }
    if (detailsAllowed && showHelp) {
        AlertDialog(
            onDismissRequest = { showHelp = false },
            title = { Text(dtc.code) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!vehicleEcuIdentityConfirmed) {
                        Text(stringResource(R.string.dtc_vehicle_identity_required),
                            color = WarnRed, fontSize = 12.sp)
                    }
                    if (specific != null) {
                        Text(if (isFrench) specific.meaningFr else specific.meaningEn)
                        Text(stringResource(R.string.dtc_severity), fontWeight = FontWeight.Bold)
                        Text(if (isFrench) specific.severityFr else specific.severityEn)
                        Text(stringResource(R.string.dtc_possible_causes), fontWeight = FontWeight.Bold)
                        (if (isFrench) specific.causesFr else specific.causesEn).forEach {
                            Text("• $it")
                        }
                        Text(stringResource(R.string.dtc_recommended_checks), fontWeight = FontWeight.Bold)
                        (if (isFrench) specific.checksFr else specific.checksEn).forEachIndexed { index, check ->
                            Text("${index + 1}. $check")
                        }
                    } else if (monitor != null) {
                        Text(if (isFrench) monitor.componentFr else monitor.componentEn, fontWeight = FontWeight.SemiBold)
                        Text(if (isFrench) monitor.strategyFr else monitor.strategyEn)
                        Text(stringResource(R.string.dtc_gm_monitor_criteria,
                            if (isFrench) monitor.malfunctionCriteriaFr else monitor.malfunctionCriteriaEn))
                    } else if (generic != null) {
                        Text(if (isFrench) generic.second else generic.first)
                    } else {
                        Text(stringResource(R.string.obd_dtc_help_unavailable))
                    }
                    if (monitor != null) {
                        var showMonitor by remember(dtc, vehicle, vehicleEcuIdentityConfirmed) { mutableStateOf(false) }
                        OutlinedButton(onClick = { showMonitor = !showMonitor }) {
                            Text(stringResource(R.string.dtc_gm_monitor_title, gmSource))
                        }
                        if (showMonitor) {
                            if (specific != null) {
                                Text(if (isFrench) monitor.componentFr else monitor.componentEn)
                                Text(if (isFrench) monitor.strategyFr else monitor.strategyEn)
                                Text(stringResource(R.string.dtc_gm_monitor_criteria,
                                    if (isFrench) monitor.malfunctionCriteriaFr else monitor.malfunctionCriteriaEn))
                            }
                            Text(stringResource(R.string.dtc_gm_monitor_enable,
                                if (isFrench) monitor.enableConditionsFr else monitor.enableConditionsEn))
                            Text(stringResource(R.string.dtc_gm_monitor_failure,
                                if (isFrench) monitor.failureCriteriaFr else monitor.failureCriteriaEn))
                            Text(stringResource(R.string.dtc_gm_monitor_source, gmSource, monitor.sourcePage),
                                color = TextMuted, fontSize = 11.sp)
                        }
                    }
                    if (dtcAssistant != null) {
                        var showDocumentation by remember(dtc, vehicle, vehicleEcuIdentityConfirmed) { mutableStateOf(false) }
                        OutlinedButton(onClick = { showDocumentation = !showDocumentation }) {
                            Text(stringResource(R.string.dtc_documentation_assistant))
                        }
                        if (showDocumentation) dtcAssistant.invoke(dtc, vehicleEcuIdentityConfirmed)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showHelp = false }) {
                    Text(stringResource(R.string.obd_dtc_help_close))
                }
            }
        )
    }
    val status = when (dtc.status) {
        "pending" -> stringResource(R.string.obd_pending)
        "permanent" -> stringResource(R.string.obd_permanent)
        else -> stringResource(R.string.obd_confirmed)
    }
    val statusColor = if (dtc.status == "confirmed") WarnRed else CamaroAmber
    Card(modifier = if (detailsAllowed) Modifier.clickable { showHelp = true } else Modifier,
        colors = CardDefaults.cardColors(containerColor = SurfaceDark)) {
        Row(Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(dtc.code, color = statusColor, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                val summary = generic?.let { if (isFrench) it.second else it.first }
                    ?: stringResource(R.string.dtc_short_unavailable)
                Text(summary, fontSize = 13.sp)
            }
            Text(status, color = statusColor, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
        }
    }
}


// Structured standard CAN Mode 06 evidence; a numerical comparison is not
// a verified on-board monitor outcome. GM-specific reference matches remain candidates.
@Composable
private fun Mode06ScanRecord(record: com.camarodiag.gen5.data.obd.ObdCanMonitorRecords.Result) {
    val scaled = record.scaled() ?: record.additionalScaled2011()
    Text("TID %02X / UASID %02X".format(record.tid,record.uasid),fontSize = 11.sp)
    Text("%04X / %04X / %04X".format(record.value,record.minimum,record.maximum),
        fontFamily = FontFamily.Monospace,color = TextMuted,fontSize = 11.sp)
    if (scaled != null) {
        Text(stringResource(R.string.obd_mode06_scaled,
            scaled.value.toString(),scaled.minimum.toString(),scaled.maximum.toString(),scaled.unit),
            fontSize = 11.sp)
        if (record.scaled() == null)
            Text(com.camarodiag.gen5.data.obd.ObdCanMonitorRecords.SCALE_2011_DEFINITION,
                color = TextMuted,fontSize = 10.sp)
    }
    com.camarodiag.gen5.data.obd.ObdCanMonitorRecords.gmCandidate(record.mid,record.tid,record.uasid)?.let { candidate ->
        Text(stringResource(R.string.obd_mode06_gm_candidate,candidate.key),color = CamaroAmber,fontSize = 11.sp)
    }
}
