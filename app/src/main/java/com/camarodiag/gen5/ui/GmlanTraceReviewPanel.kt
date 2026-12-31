package com.camarodiag.gen5.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.camarodiag.gen5.R
import com.camarodiag.gen5.data.obd.CanTraceAnalysisReport
import com.camarodiag.gen5.data.obd.E39DidTrace
import com.camarodiag.gen5.data.obd.GmlanTraceReview
import com.camarodiag.gen5.ui.theme.CamaroAmber
import com.camarodiag.gen5.ui.theme.TextMuted
import com.camarodiag.gen5.ui.theme.TextPrimary
import java.util.Locale

@Composable
internal fun GmlanTraceReviewPanel(report: CanTraceAnalysisReport, localAiAccountUid: String? = null) {
    var expanded by remember(report) { mutableStateOf(false) }
    val observations = remember(report) { GmlanTraceReview.inspect(report) }
    var selectedKind by remember(report) { mutableStateOf<GmlanTraceReview.Kind?>(null) }
    var selectedEndpoint by remember(report) { mutableStateOf<GmlanTraceReview.Endpoint?>(null) }
    var selectedHistory by remember(report) { mutableStateOf<Int?>(null) }
    var selectedRequest by remember(report) { mutableStateOf<Int?>(null) }
    var selectedReply by remember(report) { mutableStateOf<Int?>(null) }
    val messageIndices = remember(report) {
        java.util.IdentityHashMap<com.camarodiag.gen5.data.obd.UdsTraceMessage,Int>().apply {
            report.messages.forEachIndexed { index,message -> put(message,index) }
        }
    }
    val comparison = remember(report,selectedRequest,selectedReply) {
        val tx = selectedRequest
        val rx = selectedReply
        if(tx!=null&&rx!=null) GmlanTraceReview.compareSelected(report,tx,rx) else null
    }
    val cleanup = remember(report,selectedRequest,selectedReply,comparison) {
        val tx=selectedRequest
        val rx=selectedReply
        if(tx!=null&&rx!=null&&comparison?.let{it.service==0xAE&&it.identifier!=null&&it.identifier!=0}==true)
            GmlanTraceReview.reviewControlCleanup(report,tx,rx) else null
    }
    var page by remember(report, selectedKind, selectedEndpoint) { mutableStateOf(0) }
    var kindMenu by remember { mutableStateOf(false) }
    var endpointMenu by remember { mutableStateOf(false) }
    var showIdentityInventory by remember(report) { mutableStateOf(false) }
    val identityInventory = remember(report) {
        com.camarodiag.gen5.data.obd.GmlanIdentityTrace.inventory(report.messages)
    }
    fun hex(value: Int, digits: Int) = value.toString(16).uppercase(Locale.ROOT).padStart(digits, '0')
    fun endpointLabel(endpoint: GmlanTraceReview.Endpoint) =
        "CAN " + hex(endpoint.canId, if (endpoint.extended == true) 8 else 3) +
            " • bus " + (endpoint.bus ?: "?") + " • " +
            (when (endpoint.extended) { true -> "29-bit"; false -> "11-bit"; null -> "?" })
    fun kindLabel(kind: GmlanTraceReview.Kind?): Int = when (kind) {
        null -> R.string.gm_trace_all
        GmlanTraceReview.Kind.READ_1A_REQUEST -> R.string.gm_trace_1a
        GmlanTraceReview.Kind.READ_5A_REPLY -> R.string.gm_trace_5a
        GmlanTraceReview.Kind.DTC_REQUEST -> R.string.gm_trace_a9
        GmlanTraceReview.Kind.DTC_REPLY_CANDIDATE -> R.string.gm_trace_e9
        GmlanTraceReview.Kind.CONTROL_AE_REQUEST -> R.string.gm_trace_ae
        GmlanTraceReview.Kind.CONTROL_EE_REPLY_CANDIDATE -> R.string.gm_trace_ee
        GmlanTraceReview.Kind.DYNAMIC_2C_REQUEST -> R.string.gm_trace_2c
        GmlanTraceReview.Kind.DYNAMIC_6C_REPLY_CANDIDATE -> R.string.gm_trace_6c
        GmlanTraceReview.Kind.FAILURE_INDEX_REQUEST -> R.string.gm_trace_failure_index_request
        GmlanTraceReview.Kind.FAILURE_RECORD_REQUEST -> R.string.gm_trace_failure_record_request
        GmlanTraceReview.Kind.FAILURE_INDEX_REPLY_CANDIDATE -> R.string.gm_trace_failure_index_reply
        GmlanTraceReview.Kind.FAILURE_RECORD_REPLY_CANDIDATE -> R.string.gm_trace_failure_record_reply
        GmlanTraceReview.Kind.PARAMETER_22_REQUEST -> R.string.gm_trace_22
        GmlanTraceReview.Kind.PARAMETER_62_REPLY -> R.string.gm_trace_62
        GmlanTraceReview.Kind.PARAMETER_3B_REQUEST -> R.string.gm_trace_3b
        GmlanTraceReview.Kind.PARAMETER_7B_ACK -> R.string.gm_trace_7b
        GmlanTraceReview.Kind.PARAMETER_2E_REQUEST -> R.string.gm_trace_2e
        GmlanTraceReview.Kind.PARAMETER_6E_ACK -> R.string.gm_trace_6e
        GmlanTraceReview.Kind.NORMAL_20_REQUEST -> R.string.gm_trace_20
        GmlanTraceReview.Kind.NORMAL_60_ACK -> R.string.gm_trace_60
        GmlanTraceReview.Kind.MEMORY_23_REFERENCE_REQUEST -> R.string.gm_trace_e39_memory_23
        GmlanTraceReview.Kind.MEMORY_63_REFERENCE_REPLY -> R.string.gm_trace_e39_memory_63
        GmlanTraceReview.Kind.BOOT_34_REFERENCE_REQUEST -> R.string.gm_trace_e39_boot_34
        GmlanTraceReview.Kind.BOOT_74_REFERENCE_REPLY -> R.string.gm_trace_e39_boot_74
        GmlanTraceReview.Kind.BOOT_36_REFERENCE_TRANSFER -> R.string.gm_trace_e39_boot_36
        GmlanTraceReview.Kind.BOOT_76_REFERENCE_REPLY -> R.string.gm_trace_e39_boot_76
        GmlanTraceReview.Kind.NEGATIVE_REPLY -> R.string.gm_trace_negative
        GmlanTraceReview.Kind.HISTORY_BUFFER_CANDIDATE -> R.string.gm_trace_history
    }
    GmlanRawEndpointPanel(report, ::endpointLabel)
    OutlinedButton(onClick = {
        expanded = !expanded
        if (!expanded) { selectedHistory = null; selectedRequest = null; selectedReply = null }
    }, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.gm_trace_title, observations.size))
    }
    if (!expanded) return
    val endpoints = remember(observations) { observations.map { it.endpoint }.distinct() }
    val filtered = remember(observations, selectedKind, selectedEndpoint) {
        observations.withIndex().filter {
            (selectedKind == null || it.value.kind == selectedKind) &&
                (selectedEndpoint == null || it.value.endpoint == selectedEndpoint)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(report.sourceName, color = TextPrimary, fontSize = 12.sp)
        Text(stringResource(R.string.gm_trace_warning), color = CamaroAmber, fontSize = 12.sp)
        if (identityInventory.isNotEmpty()) {
            val fr = LocalConfiguration.current.locales[0].language == "fr"
            OutlinedButton(onClick = { showIdentityInventory = !showIdentityInventory },
                modifier = Modifier.fillMaxWidth()) {
                Text((if (fr) "Inventaire des identifiants reçus" else "Received identifier inventory") +
                    " · " + identityInventory.size)
            }
            if (showIdentityInventory) {
                Text(if (fr) "Réponses non appariées. Les valeurs sont des candidats documentaires."
                    else "Unpaired responses. Values are documentary candidates.", color = TextMuted, fontSize = 11.sp)
                identityInventory.take(64).forEach { row ->
                    val maskedVin = row.candidate?.maskedVin
                    val osId = row.candidate?.osId
                    val value = when {
                        row.conflicting -> if (fr) "Valeurs contradictoires" else "Conflicting values"
                        maskedVin != null -> maskedVin
                        osId != null -> osId.toString(16).uppercase(Locale.ROOT).padStart(8, '0')
                        else -> "—"
                    }
                    Text(endpointLabel(row.endpoint) + " · 1A " + hex(row.identifier, 2) +
                        " · " + value + " · ×" + row.observations,
                        color = if (row.conflicting) CamaroAmber else TextMuted, fontSize = 11.sp)
                }
                if (identityInventory.size > 64) Text(
                    if (fr) "Affichage limité à 64 groupes." else "Display limited to 64 groups.",
                    color = TextMuted, fontSize = 11.sp)
            }
        }
        Text(stringResource(R.string.gm_trace_observed_kinds_title), color = TextPrimary, fontSize = 12.sp)
        val countsByKind = remember(observations) { observations.groupingBy { it.kind }.eachCount() }
        GmlanTraceReview.Kind.entries.forEach { kind ->
            val count = countsByKind[kind] ?: 0
            if (count > 0) Text(
                stringResource(R.string.gm_trace_observed_kind_row, stringResource(kindLabel(kind)), count),
                color = TextMuted, fontSize = 11.sp
            )
        }
        OutlinedButton(onClick = { kindMenu = true }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(kindLabel(selectedKind)))
        }
        DropdownMenu(expanded = kindMenu, onDismissRequest = { kindMenu = false }) {
            (listOf<GmlanTraceReview.Kind?>(null) + GmlanTraceReview.Kind.entries).forEach { kind ->
                DropdownMenuItem(text = { Text(stringResource(kindLabel(kind))) }, onClick = {
                    selectedKind = kind
                    selectedHistory = null
                    kindMenu = false
                })
            }
        }
        OutlinedButton(onClick = { endpointMenu = true }, modifier = Modifier.fillMaxWidth()) {
            Text(selectedEndpoint?.let(::endpointLabel) ?: stringResource(R.string.gm_trace_all_endpoints))
        }
        DropdownMenu(expanded = endpointMenu, onDismissRequest = { endpointMenu = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.gm_trace_all_endpoints)) }, onClick = {
                selectedEndpoint = null
                selectedHistory = null
                endpointMenu = false
            })
            endpoints.forEach { endpoint ->
                DropdownMenuItem(text = { Text(endpointLabel(endpoint)) }, onClick = {
                    selectedEndpoint = endpoint
                    selectedHistory = null
                    endpointMenu = false
                })
            }
        }
        if (selectedRequest != null || selectedReply != null) {
            Text(stringResource(R.string.gm_trace_pair_selection,
                selectedRequest?.let { (it+1).toString() } ?: "—",
                selectedReply?.let { (it+1).toString() } ?: "—"),color=TextPrimary)
            comparison?.let { evidence ->
                val label=when(evidence.status){
                    GmlanTraceReview.PairStatus.POSITIVE_SHAPE -> R.string.gm_trace_pair_positive
                    GmlanTraceReview.PairStatus.NEGATIVE -> R.string.gm_trace_pair_negative
                    GmlanTraceReview.PairStatus.PENDING -> R.string.gm_trace_pair_pending
                    GmlanTraceReview.PairStatus.MISMATCH -> R.string.gm_trace_pair_mismatch
                    GmlanTraceReview.PairStatus.UNSUPPORTED -> R.string.gm_trace_pair_unsupported
                    GmlanTraceReview.PairStatus.CONTEXT_MISSING -> R.string.gm_trace_pair_context
                }
                Text(stringResource(label),color=CamaroAmber,fontSize=12.sp)
                evidence.elapsedMs?.let { Text(String.format(Locale.ROOT,"%.3f ms",it),fontSize=11.sp,color=TextMuted) }
                Text(stringResource(R.string.gm_trace_pair_warning),color=TextMuted,fontSize=11.sp)
                cleanup?.let { review ->
                    val fr = LocalConfiguration.current.locales[0].language == "fr"
                    val detail = when (review.status) {
                        GmlanTraceReview.ControlCleanupStatus.ACTIVATION_UNQUALIFIED ->
                            if(fr) "Activation non qualifiée" else "Activation unqualified"
                        GmlanTraceReview.ControlCleanupStatus.STOP_NOT_OBSERVED ->
                            if(fr) "Arrêt AE 00 non observé ou ambigu" else "AE 00 stop missing or ambiguous"
                        GmlanTraceReview.ControlCleanupStatus.NORMAL_NOT_OBSERVED ->
                            if(fr) "Retour normal 20 non observé ou ambigu" else "20 return to normal missing or ambiguous"
                        GmlanTraceReview.ControlCleanupStatus.RESTORATION_SHAPES_OBSERVED ->
                            if(fr) "Séquence AE 00 / EE 00 puis 20 / 60 observée" else "AE 00 / EE 00 then 20 / 60 observed"
                    }
                    Text(detail,color=CamaroAmber,fontSize=12.sp)
                    Text(if(fr) "La trace ne prouve pas le retour physique à l'état normal."
                        else "The trace does not prove physical restoration.",color=TextMuted,fontSize=11.sp)
                }
                evidence.e39CalibrationRead?.let { read ->
                    Text(stringResource(R.string.gm_trace_e39_memory_value,read.field.editorNumber,
                        hex(read.field.address,8),read.unsignedRaw.toString()),color=TextMuted,fontSize=11.sp)
                    Text(stringResource(R.string.gm_trace_e39_memory_warning),color=TextMuted,fontSize=11.sp)
                }
                evidence.identityCandidate?.let { candidate ->
                    val fr = LocalConfiguration.current.locales[0].language == "fr"
                    candidate.maskedVin?.let { vin ->
                        Text((if (fr) "VIN candidat masqué" else "Masked VIN candidate") + " · " + vin,
                            color=TextMuted,fontSize=11.sp)
                    }
                    candidate.osId?.let { os ->
                        Text((if (fr) "OSID candidat" else "OSID candidate") +
                            " · " + os.toString(16).uppercase(Locale.ROOT).padStart(8, '0'),color=TextMuted,fontSize=11.sp)
                    }
                    Text(if (fr) "Format de réponse compatible. Identité physique et OS non confirmés."
                        else "Compatible response format. Physical identity and OS are unconfirmed.",
                        color=TextMuted,fontSize=11.sp)
                }
                evidence.e39BootPart?.let { part ->
                    Text(stringResource(R.string.gm_trace_e39_boot_part,part.partNumber.toString()),color=TextMuted,fontSize=11.sp)
                    Text(stringResource(if(part.matchesReference)R.string.gm_trace_e39_boot_part_match
                        else R.string.gm_trace_e39_boot_part_other),color=TextMuted,fontSize=11.sp)
                }
                evidence.e39BootProgramming?.let { boot ->
                    val fr=LocalConfiguration.current.locales[0].language=="fr"
                    Text(stringResource(R.string.gm_trace_e39_boot_warning),color=TextMuted,fontSize=11.sp)
                    boot.dataBytes?.let { n ->
                        Text(stringResource(R.string.gm_trace_e39_boot_length,n),color=TextMuted,fontSize=11.sp)
                        val destination=when(boot.numericDestination) {
                            com.camarodiag.gen5.data.obd.E39BootProgrammingTrace.NumericDestination.BOOT_BUFFER_BASE ->
                                if(fr) "Base du tampon de démarrage (référence numérique)" else "Boot buffer base (numeric reference)"
                            com.camarodiag.gen5.data.obd.E39BootProgrammingTrace.NumericDestination.CALIBRATION_FILE_POSITION ->
                                if(fr) "Position numérique dans une région du BIN" else "Numeric position in a BIN region"
                            else -> if(fr) "Autre destination numérique" else "Other numeric destination"
                        }
                        Text(destination,color=TextMuted,fontSize=11.sp)
                        if(boot.overlappingEditorNumbers.isNotEmpty())
                            Text(stringResource(R.string.gm_trace_e39_boot_overlap,
                                boot.overlappingEditorNumbers.joinToString(", "),
                                boot.fullyCoveredEditorNumbers.joinToString(", ").ifEmpty { "—" }),
                                color=TextMuted,fontSize=11.sp)
                    }
                }
                evidence.e39Reference?.let { reference ->
                    val french=LocalConfiguration.current.locales[0].language=="fr"
                    fun tr(fr:String,en:String)=if(french)fr else en
                    val description=when(reference.source){
                        E39DidTrace.Source.SHARED_RUNTIME -> tr("Source commune à 1A 3B et 22 0052","Shared source for 1A 3B and 22 0052")
                        E39DidTrace.Source.RUNTIME_20A3 -> tr("Variable interne 20A3","20A3 runtime variable")
                        E39DidTrace.Source.FLAGS -> tr("Deux indicateurs internes","Two internal flags")
                        E39DidTrace.Source.CONVERTED_SNAPSHOT -> tr("Échantillon converti","Converted sample")
                        E39DidTrace.Source.SIGNED_SAMPLE -> tr("Échantillon signé","Signed sample")
                        E39DidTrace.Source.COUNTER -> tr("Compteur interne","Internal counter")
                        E39DidTrace.Source.SHIFTED_WORD -> tr("Mot interne réduit","Reduced internal word")
                        E39DidTrace.Source.RAW_BYTE -> tr("Octet de fonctionnement","Runtime byte")
                        E39DidTrace.Source.INVALID_REFERENCE -> tr("Réponse incompatible avec la référence","Response inconsistent with reference")
                    }
                    Text("E39 / 12648907 · "+description,color=TextMuted,fontSize=11.sp)
                    reference.possibleInput?.let { range ->
                        Text(tr("Intervalle brut compatible","Compatible raw interval")+" : "+
                            "${range.first}–${range.last}",fontSize=11.sp)
                    }
                    Text(tr("Comparaison documentaire. OS du véhicule et unité non confirmés.",
                        "Reference comparison. Vehicle OS and unit unconfirmed."),color=TextMuted,fontSize=11.sp)
                }
            }
            OutlinedButton(onClick={selectedRequest=null;selectedReply=null},modifier=Modifier.fillMaxWidth()){
                Text(stringResource(R.string.gm_trace_pair_reset))
            }
        }
        if (filtered.isEmpty()) Text(stringResource(R.string.gm_trace_empty), color = TextMuted)
        filtered.drop(page * 30).take(30).forEach { (index, item) ->
            val m = item.message
            val raw = if(GmlanTraceReview.hideTransferPayload(m.payload))
                stringResource(R.string.gm_trace_e39_boot_payload_hidden,m.payload.size)
            else m.payload.take(32).joinToString(" ") { hex(it, 2) } +
                if (m.payload.size > 32) " …" else ""
            Text("${m.direction.name} • ${endpointLabel(item.endpoint)} • " +
                stringResource(kindLabel(item.kind)), color = TextPrimary, fontSize = 12.sp)
            m.timestampSeconds?.let {
                Text(String.format(Locale.ROOT, "%.6f s", it), color = TextMuted, fontSize = 11.sp)
            }
            Text(raw, color = TextMuted, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
            val messageIndex=messageIndices[m]
            val requestCandidate=(item.kind==GmlanTraceReview.Kind.READ_1A_REQUEST &&
                (m.payload==listOf(0x1A,0x3B)||m.payload==listOf(0x1A,0xC0))) || item.kind in setOf(GmlanTraceReview.Kind.PARAMETER_22_REQUEST,
                GmlanTraceReview.Kind.PARAMETER_3B_REQUEST,GmlanTraceReview.Kind.PARAMETER_2E_REQUEST,
                GmlanTraceReview.Kind.MEMORY_23_REFERENCE_REQUEST,
                GmlanTraceReview.Kind.BOOT_34_REFERENCE_REQUEST,GmlanTraceReview.Kind.BOOT_36_REFERENCE_TRANSFER,
                GmlanTraceReview.Kind.CONTROL_AE_REQUEST,GmlanTraceReview.Kind.NORMAL_20_REQUEST)
            val replyCandidate=(item.kind==GmlanTraceReview.Kind.READ_5A_REPLY &&
                m.payload.getOrNull(1) in setOf(0x3B,0xC0)) || item.kind in setOf(GmlanTraceReview.Kind.PARAMETER_62_REPLY,
                GmlanTraceReview.Kind.PARAMETER_7B_ACK,GmlanTraceReview.Kind.PARAMETER_6E_ACK,
                GmlanTraceReview.Kind.MEMORY_63_REFERENCE_REPLY,
                GmlanTraceReview.Kind.BOOT_74_REFERENCE_REPLY,GmlanTraceReview.Kind.BOOT_76_REFERENCE_REPLY,
                GmlanTraceReview.Kind.CONTROL_EE_REPLY_CANDIDATE,GmlanTraceReview.Kind.NORMAL_60_ACK,
                GmlanTraceReview.Kind.NEGATIVE_REPLY)
            if(messageIndex!=null&&(requestCandidate||replyCandidate)){
                val chosen=if(requestCandidate)selectedRequest==messageIndex else selectedReply==messageIndex
                OutlinedButton(onClick={
                    if(requestCandidate){selectedRequest=if(chosen)null else messageIndex;selectedReply=null}
                    else selectedReply=if(chosen)null else messageIndex
                },modifier=Modifier.fillMaxWidth()){
                    Text((if(chosen)"✓ " else "")+stringResource(
                        if(requestCandidate)R.string.gm_trace_pair_choose_tx else R.string.gm_trace_pair_choose_rx))
                }
            }
            if (item.kind == GmlanTraceReview.Kind.HISTORY_BUFFER_CANDIDATE) {
                val body = item.historyBody()
                if (body != null) {
                    OutlinedButton(onClick = { selectedHistory = if (selectedHistory == index) null else index },
                        modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.gm_trace_preview)) }
                    if (selectedHistory == index) key(index) {
                        // Only the unique OTHER candidate from this exact
                        // captured bus/CAN ID/width may be offered. This is
                        // explicit offline prefill, not request/reply pairing.
                        val companion = remember(observations, index) {
                            GmlanTraceReview.uniqueOtherHistoryFromSameEndpoint(observations, index)
                        }
                        var useCompanion by remember(index) { mutableStateOf(false) }
                        if (companion != null) {
                            OutlinedButton(onClick = { useCompanion = !useCompanion },
                                modifier = Modifier.fillMaxWidth()) {
                                Text((if (useCompanion) "✓ " else "") +
                                    stringResource(R.string.gm_trace_prefill_same_endpoint))
                            }
                        }
                        GdsCalibrationHistoryPanel(
                            initialHex = body.joinToString("") { hex(it.toInt() and 0xFF, 2) },
                            initialComparisonHex = if (useCompanion) companion?.joinToString("") {
                                hex(it.toInt() and 0xFF, 2)
                            } else null,
                            localAiAccountUid = localAiAccountUid
                        )
                    }
                }
            }
        }
        if (filtered.size > 30) {
            val pages = (filtered.size - 1) / 30 + 1
            Text(stringResource(R.string.gm_trace_page, page + 1, pages), color = TextMuted, fontSize = 11.sp)
            OutlinedButton(onClick = { selectedHistory = null; page-- }, enabled = page > 0,
                modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.gm_trace_previous)) }
            OutlinedButton(onClick = { selectedHistory = null; page++ }, enabled = page + 1 < pages,
                modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.gm_trace_next)) }
        }
    }
}

/** Raw frames are not necessarily ISO-TP. Do not lose periodic candidates
 * simply because no reassembled diagnostic PDU could be decoded. */
@Composable
private fun GmlanRawEndpointPanel(
    report: CanTraceAnalysisReport,
    endpointLabel: (GmlanTraceReview.Endpoint) -> String
) {
    var expanded by remember(report) { mutableStateOf(false) }
    var page by remember(report) { mutableStateOf(0) }
    OutlinedButton(onClick = { expanded = !expanded; page = 0 },
        modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.gm_raw_frames_title, report.frames.size))
    }
    if (!expanded) return
    val inventory = remember(report) { GmlanTraceReview.rawEndpointInventory(report) }
    fun ms(value: Double) = String.format(Locale.ROOT, "%.3f", value)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.gm_raw_frames_warning), color = CamaroAmber, fontSize = 12.sp)
        if (inventory.isEmpty()) Text(stringResource(R.string.gm_raw_frames_empty), color = TextMuted)
        inventory.drop(page * 30).take(30).forEach { item ->
            Text("${item.direction.name} • ${endpointLabel(item.endpoint)}",
                color = TextPrimary, fontSize = 12.sp)
            Text(stringResource(R.string.gm_raw_frames_count, item.frameCount,
                item.timestampedFrameCount, item.dataLengths.joinToString()),
                color = TextMuted, fontSize = 11.sp)
            Text(stringResource(R.string.gm_raw_frames_outside_isotp_prefix,
                item.outsideIsoTpPciPrefixCount), color = TextMuted, fontSize = 11.sp)
            item.variabilityByLength.forEach { length ->
                val offsets = length.changedByteOffsets.takeIf { it.isNotEmpty() }
                    ?.joinToString(", ") ?: stringResource(R.string.gm_raw_frames_unchanged)
                Text(stringResource(R.string.gm_raw_frames_variability,
                    length.dataLength, length.frameCount, offsets),
                    color = TextMuted, fontSize = 11.sp)
                if (length.changedBitMasksByOffset.isNotEmpty()) {
                    val masks = length.changedBitMasksByOffset.entries.take(12)
                        .joinToString(", ") { (offset, mask) ->
                            "$offset:0x" + mask.toString(16).uppercase(Locale.ROOT).padStart(2, '0')
                        } + if (length.changedBitMasksByOffset.size > 12) ", …" else ""
                    Text(stringResource(R.string.gm_raw_frames_bit_masks, masks),
                        color = TextMuted, fontSize = 11.sp)
                }
                if (length.byteTransitionCountsByOffset.isNotEmpty()) {
                    val changes = length.byteTransitionCountsByOffset.entries.take(12)
                        .joinToString(", ") { (offset, transitions) -> "$offset:$transitions" } +
                        if (length.byteTransitionCountsByOffset.size > 12) ", …" else ""
                    Text(stringResource(R.string.gm_raw_frames_transitions, changes),
                        color = TextMuted, fontSize = 11.sp)
                }
            }
            val mean = item.meanIntervalMs
            val min = item.minIntervalMs
            val max = item.maxIntervalMs
            Text(if (mean != null && min != null && max != null)
                stringResource(R.string.gm_raw_frames_intervals, ms(mean), ms(min), ms(max))
                else stringResource(R.string.gm_raw_frames_timing_missing),
                color = TextMuted, fontSize = 11.sp)
        }
        if (inventory.size > 30) {
            val pages = (inventory.size - 1) / 30 + 1
            Text(stringResource(R.string.gm_trace_page, page + 1, pages), color = TextMuted)
            OutlinedButton(onClick = { page-- }, enabled = page > 0,
                modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.gm_trace_previous)) }
            OutlinedButton(onClick = { page++ }, enabled = page + 1 < pages,
                modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.gm_trace_next)) }
        }
    }
}
